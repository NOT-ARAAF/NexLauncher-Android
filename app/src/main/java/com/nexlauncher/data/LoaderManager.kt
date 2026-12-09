package com.nexlauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

data class LoaderVersion(
    val version: String,
    val stable: Boolean = true,
    val note: String = ""
)

/**
 * Resolves and installs mod loaders.
 *
 * Fabric and Quilt are installed from their official meta profiles (libraries are
 * downloaded and verified through the shared download queue). Forge and NeoForge publish
 * versions through Maven; their installer processors are invoked with an imported Java
 * runtime, and the result is reported exactly as the installer produces it.
 */
class LoaderManager(
    private val repository: MinecraftRepository,
    private val paths: MinecraftPaths,
    private val downloads: DownloadManager,
    private val javaManager: JavaManager
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    suspend fun versionsFor(loader: LoaderType, mcVersion: String): Result<List<LoaderVersion>> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (loader) {
                    LoaderType.FABRIC -> fabricVersions(mcVersion)
                    LoaderType.QUILT -> quiltVersions(mcVersion)
                    LoaderType.FORGE -> forgeVersions(mcVersion)
                    LoaderType.NEOFORGE -> neoforgeVersions(mcVersion)
                    LoaderType.VANILLA -> emptyList()
                }
            }
        }

    private suspend fun fabricVersions(mcVersion: String): List<LoaderVersion> {
        val body = Http.get("https://meta.fabricmc.net/v2/versions/loader/$mcVersion")
        return json.parseToJsonElement(body).jsonArray.mapNotNull { element ->
            runCatching {
                val loader = element.jsonObject["loader"]?.jsonObject ?: return@runCatching null
                LoaderVersion(
                    version = loader["version"]?.jsonPrimitive?.content ?: return@runCatching null,
                    stable = loader["stable"]?.jsonPrimitive?.content?.toBoolean() ?: true
                )
            }.getOrNull()
        }
    }

    private suspend fun quiltVersions(mcVersion: String): List<LoaderVersion> {
        val body = Http.get("https://meta.quiltmc.org/v3/versions/loader/$mcVersion")
        return json.parseToJsonElement(body).jsonArray.mapNotNull { element ->
            runCatching {
                val loader = element.jsonObject["loader"]?.jsonObject ?: return@runCatching null
                LoaderVersion(
                    version = loader["version"]?.jsonPrimitive?.content ?: return@runCatching null,
                    stable = !(loader["version"]?.jsonPrimitive?.content ?: "").contains("beta")
                )
            }.getOrNull()
        }
    }

    private suspend fun forgeVersions(mcVersion: String): List<LoaderVersion> {
        val promotions = Http.getOrNull("https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json")
        val result = mutableListOf<LoaderVersion>()
        if (promotions != null) {
            runCatching {
                val map = json.parseToJsonElement(promotions).jsonObject["promotions"]?.jsonObject
                val recommended = map?.get("$mcVersion-recommended")?.jsonPrimitive?.content
                val latest = map?.get("$mcVersion-latest")?.jsonPrimitive?.content
                if (recommended != null) result.add(LoaderVersion(recommended, true, "Recommended"))
                if (latest != null && latest != recommended) result.add(LoaderVersion(latest, true, "Latest"))
            }
        }
        if (result.isEmpty()) {
            val metadata = Http.getOrNull("https://maven.minecraftforge.net/net/minecraftforge/forge/maven-metadata.xml")
                ?: return emptyList()
            val versions = Regex("<version>([^<]+)</version>").findAll(metadata)
                .map { it.groupValues[1] }
                .filter { it.startsWith("$mcVersion-") }
                .map { it.removePrefix("$mcVersion-") }
                .toList()
                .reversed()
            versions.take(40).forEach { result.add(LoaderVersion(it)) }
        }
        return result
    }

    private suspend fun neoforgeVersions(mcVersion: String): List<LoaderVersion> {
        val metadata = Http.getOrNull("https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml")
            ?: return emptyList()
        val all = Regex("<version>([^<]+)</version>").findAll(metadata).map { it.groupValues[1] }.toList()
        // NeoForge versions are 20.4.x for MC 1.20.4, 21.1.x for MC 1.21.1.
        val prefix = mcVersion.removePrefix("1.")
        return all.filter { it.startsWith("$prefix.") }
            .reversed()
            .take(40)
            .map { LoaderVersion(it) }
    }

    /** Installs Fabric or Quilt into an existing instance and writes the merged profile. */
    suspend fun installFabricLike(instance: Instance): InstallResult = withContext(Dispatchers.IO) {
        try {
            val loader = instance.loader
            if (loader != LoaderType.FABRIC && loader != LoaderType.QUILT) {
                return@withContext InstallResult(false, "Not a Fabric/Quilt instance")
            }
            val loaderVersion = instance.loaderVersion
                ?: versionsFor(loader, instance.mcVersion).getOrNull()?.firstOrNull()?.version
                ?: return@withContext InstallResult(false, "No ${loader.label} loader available for ${instance.mcVersion}")

            val base = repository.fetchVersionDetail(instance.mcVersion)
            val profileUrl = if (loader == LoaderType.FABRIC) {
                "https://meta.fabricmc.net/v2/versions/loader/${instance.mcVersion}/$loaderVersion/profile/json"
            } else {
                "https://meta.quiltmc.org/v3/versions/loader/${instance.mcVersion}/$loaderVersion/profile/json"
            }
            val profileBody = Http.get(profileUrl)
            val profile = json.decodeFromString(VersionDetail.serializer(), profileBody)

            val group = "loader-${instance.id}-${UUID.randomUUID().toString().take(6)}"
            val tasks = profile.libraries.mapNotNull { library ->
                if (!repository.rulesAllow(library.rules)) return@mapNotNull null
                val artifact = library.downloads?.artifact ?: return@mapNotNull null
                if (artifact.url.isBlank()) return@mapNotNull null
                DownloadTask(
                    id = UUID.randomUUID().toString(),
                    title = library.name.substringAfter(':').substringBefore(':'),
                    url = artifact.url,
                    destPath = File(paths.libraries, repository.mavenPath(library.name)).absolutePath,
                    kind = "LIBRARY",
                    sha1 = artifact.sha1.takeIf { it.isNotBlank() },
                    expectedSize = artifact.size,
                    group = group,
                    instanceId = instance.id
                )
            }
            if (tasks.isNotEmpty()) {
                downloads.enqueue(tasks)
                if (!downloads.awaitGroup(group, 10 * 60_000L)) {
                    return@withContext InstallResult(
                        false,
                        "Loader libraries failed: " + (downloads.groupFailedReason(group) ?: "download error")
                    )
                }
            }

            val merged = base.copy(
                id = instance.id,
                mainClass = profile.mainClass.ifBlank { base.mainClass },
                libraries = base.libraries + profile.libraries,
                arguments = Arguments(
                    game = (base.arguments?.game ?: emptyList()) + (profile.arguments?.game ?: emptyList()),
                    jvm = (base.arguments?.jvm ?: emptyList()) + (profile.arguments?.jvm ?: emptyList())
                ),
                minecraftArguments = profile.minecraftArguments ?: base.minecraftArguments,
                type = loader.label
            )
            val target = paths.profileFile(instance.id)
            target.parentFile?.mkdirs()
            target.writeText(json.encodeToString(VersionDetail.serializer(), merged))
            InstallResult(true, "${loader.label} $loaderVersion installed")
        } catch (t: Throwable) {
            InstallResult(false, "Loader install failed: ${t.message?.take(200)}")
        }
    }

    /**
     * Forge/NeoForge installation. Downloads the official installer, then runs its
     * processors with an imported Java runtime (required: they deobfuscate and patch).
     */
    suspend fun installForge(instance: Instance, onLog: (String) -> Unit = {}): InstallResult =
        withContext(Dispatchers.IO) {
            val loader = instance.loader
            if (loader != LoaderType.FORGE && loader != LoaderType.NEOFORGE) {
                return@withContext InstallResult(false, "Not a Forge/NeoForge instance")
            }
            val loaderVersion = instance.loaderVersion
                ?: versionsFor(loader, instance.mcVersion).getOrNull()?.firstOrNull()?.version
                ?: return@withContext InstallResult(false, "No ${loader.label} version available")

            val fileName = if (loader == LoaderType.FORGE) {
                "forge-${instance.mcVersion}-$loaderVersion-installer.jar"
            } else {
                "neoforge-$loaderVersion-installer.jar"
            }
            val url = if (loader == LoaderType.FORGE) {
                "https://maven.minecraftforge.net/net/minecraftforge/forge/${instance.mcVersion}-$loaderVersion/forge-${instance.mcVersion}-$loaderVersion-installer.jar"
            } else {
                "https://maven.neoforged.net/releases/net/neoforged/neoforge/$loaderVersion/neoforge-$loaderVersion-installer.jar"
            }
            val installerFile = File(paths.versionDir(instance.mcVersion), fileName)
            installerFile.parentFile?.mkdirs()
            onLog("Downloading ${loader.label} installer...")
            val group = "forge-${instance.id}-${UUID.randomUUID().toString().take(6)}"
            downloads.enqueue(
                listOf(
                    DownloadTask(
                        id = UUID.randomUUID().toString(),
                        title = "${loader.label} $loaderVersion installer",
                        url = url,
                        destPath = installerFile.absolutePath,
                        kind = "LOADER",
                        group = group,
                        instanceId = instance.id
                    )
                )
            )
            if (!downloads.awaitGroup(group, 10 * 60_000L)) {
                return@withContext InstallResult(
                    false,
                    "Could not download the ${loader.label} installer: " +
                        (downloads.groupFailedReason(group) ?: "download error")
                )
            }

            val runtime = javaManager.select(17, "auto")
                ?: return@withContext InstallResult(
                    false,
                    "Forge/NeoForge require running the official installer, which needs an imported " +
                        "Android Java 17+ runtime. Import one under Settings > Java Runtime, then retry. " +
                        "The installer has been downloaded to ${installerFile.absolutePath}."
                )

            onLog("Running installer with ${runtime.label}...")
            val javaBinary = File(runtime.path, "bin/java")
            val output = StringBuilder()
            val process = try {
                ProcessBuilder(
                    javaBinary.absolutePath,
                    "-jar",
                    installerFile.absolutePath,
                    "--installClient",
                    paths.root.absolutePath
                ).directory(paths.root)
                    .redirectErrorStream(true)
                    .start()
            } catch (t: Throwable) {
                return@withContext InstallResult(false, "Could not start the installer: ${t.message}")
            }
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    if (output.length < 6000) output.appendLine(line)
                    onLog(line)
                }
            }
            val exit = process.waitFor()
            if (exit != 0) {
                return@withContext InstallResult(
                    false,
                    "The ${loader.label} installer exited with code $exit: " +
                        output.toString().takeLast(400)
                )
            }
            val installedJson = File(paths.root, "versions/${instance.mcVersion}-${loader.id}/profile.json")
            if (!installedJson.exists()) {
                return@withContext InstallResult(
                    false,
                    "Installer finished but no launch profile was produced. Output: " + output.toString().takeLast(300)
                )
            }
            InstallResult(true, "${loader.label} $loaderVersion installed")
        }

    private suspend fun waitForProcess(process: Process, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            try {
                process.exitValue()
                return true
            } catch (t: IllegalThreadStateException) {
                delay(500)
            }
        }
        process.destroy()
        return false
    }
}
