package com.nexlauncher.data

import android.content.Context
import com.nexlauncher.core.Files2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.UUID

// ------------------------------------------------------------------ version JSON

@Serializable
data class MavenFile(val sha1: String = "", val size: Long = 0, val url: String = "")

@Serializable
data class AssetIndex(val id: String = "", val sha1: String = "", val size: Long = 0, val totalSize: Long = 0, val url: String = "")

@Serializable
data class VersionDownloads(val client: MavenFile? = null, val server: MavenFile? = null)

@Serializable
data class JavaVersion(val component: String = "", val majorVersion: Int = 8)

@Serializable
data class OsRule(val name: String = "", val arch: String? = null, val version: String? = null)

@Serializable
data class Rule(val action: String = "allow", val os: OsRule? = null)

@Serializable
data class Extract(val exclude: List<String> = emptyList())

@Serializable
data class LibraryDownloads(
    val artifact: MavenFile? = null,
    val classifiers: Map<String, MavenFile> = emptyMap()
)

@Serializable
data class Library(
    val name: String = "",
    val downloads: LibraryDownloads? = null,
    val natives: Map<String, String> = emptyMap(),
    val rules: List<Rule> = emptyList(),
    val extract: Extract? = null
)

@Serializable
data class Arguments(
    val game: List<JsonElement> = emptyList(),
    val jvm: List<JsonElement> = emptyList()
)

@Serializable
data class VersionDetail(
    val id: String = "",
    val type: String = "release",
    val mainClass: String = "",
    val assets: String = "",
    val assetIndex: AssetIndex? = null,
    val downloads: VersionDownloads? = null,
    val javaVersion: JavaVersion? = null,
    val libraries: List<Library> = emptyList(),
    val arguments: Arguments? = null,
    val minecraftArguments: String? = null,
    val releaseTime: String = "",
    val minimumLauncherVersion: Int = 0,
    val inheritedFrom: String? = null
)

@Serializable
data class AssetObject(val hash: String = "", val size: Long = 0)

@Serializable
data class AssetIndexDetail(
    val objects: Map<String, AssetObject> = emptyMap(),
    val virtual: Boolean = false,
    val mapToResources: Boolean = false
)

/** Canonical directory layout for the launcher's private Minecraft storage. */
class MinecraftPaths(val root: File) {
    val versions = File(root, "versions")
    val libraries = File(root, "libraries")
    val assets = File(root, "assets")
    val instances = File(root, "instances")

    fun versionDir(mcVersion: String) = File(versions, mcVersion)
    fun versionJson(mcVersion: String) = File(versionDir(mcVersion), "$mcVersion.json")
    fun versionJar(mcVersion: String) = File(versionDir(mcVersion), "$mcVersion.jar")
    fun instanceDir(instanceId: String) = File(instances, instanceId)
    fun modsDir(instanceId: String) = File(instanceDir(instanceId), "mods")
    fun resourcePacksDir(instanceId: String) = File(instanceDir(instanceId), "resourcepacks")
    fun shaderPacksDir(instanceId: String) = File(instanceId.let { instanceDir(it) }, "shaderpacks")
    fun savesDir(instanceId: String) = File(instanceDir(instanceId), "saves")
    fun logsDir(instanceId: String) = File(instanceDir(instanceId), "logs")
    fun nativesDir(instanceId: String) = File(instanceDir(instanceId), "natives")
    fun profileFile(instanceId: String) = File(instanceDir(instanceId), "profile.json")
    fun assetsObjects() = File(assets, "objects")
    fun assetsIndexes() = File(assets, "indexes")

    fun prepare() {
        listOf(versions, libraries, assets, instances).forEach { Files2.ensureDir(it) }
    }
}

/** Talks to Mojang's piston endpoints, resolves libraries/assets and installs versions. */
class MinecraftRepository(
    private val context: Context,
    private val paths: MinecraftPaths,
    private val downloads: DownloadManager
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true }

    private val _manifest = MutableStateFlow<VersionManifest?>(null)
    val manifest: StateFlow<VersionManifest?> = _manifest

    private val _manifestError = MutableStateFlow<String?>(null)
    val manifestError: StateFlow<String?> = _manifestError

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    private val _progress = MutableStateFlow<InstallProgress?>(null)
    val progress: StateFlow<InstallProgress?> = _progress

    private val manifestFile = File(context.filesDir, "version_manifest_v2.json")

    suspend fun refreshManifest(force: Boolean = false): VersionManifest? = withContext(Dispatchers.IO) {
        if (!force && _manifest.value != null) return@withContext _manifest.value
        _loading.value = true
        try {
            val cached = if (manifestFile.exists()) runCatching { manifestFile.readText() }.getOrNull() else null
            if (!force && cached != null) {
                runCatching { json.decodeFromString<VersionManifest>(cached) }.getOrNull()?.let {
                    _manifest.value = it
                    _manifestError.value = null
                }
            }
            val body = Http.get(MANIFEST_URL)
            val parsed = json.decodeFromString<VersionManifest>(body)
            _manifest.value = parsed
            _manifestError.value = null
            manifestFile.writeText(body)
            parsed
        } catch (t: Throwable) {
            val cached = if (manifestFile.exists()) {
                runCatching { json.decodeFromString<VersionManifest>(manifestFile.readText()) }.getOrNull()
            } else null
            if (cached != null) {
                _manifest.value = cached
                _manifestError.value = "Offline: showing cached version list (${t.message?.take(120)})"
                cached
            } else {
                _manifestError.value = "Could not load Minecraft versions: ${t.message?.take(180)}"
                null
            }
        } finally {
            _loading.value = false
        }
    }

    suspend fun versionSummary(id: String): VersionSummary? {
        refreshManifest()
        return _manifest.value?.versions?.firstOrNull { it.id == id }
    }

    /** Downloads and caches a version's metadata JSON. */
    suspend fun fetchVersionDetail(id: String): VersionDetail = withContext(Dispatchers.IO) {
        val summary = versionSummary(id) ?: throw IllegalStateException("Version $id is not in the Mojang manifest")
        val target = paths.versionJson(id)
        if (target.exists()) {
            val cached = runCatching { json.decodeFromString<VersionDetail>(target.readText()) }.getOrNull()
            if (cached != null && cached.libraries.isNotEmpty()) return@withContext cached
        }
        val body = Http.get(summary.url)
        val detail = json.decodeFromString<VersionDetail>(body)
        Files2.ensureDir(target.parentFile!!)
        target.writeText(body)
        detail
    }

    suspend fun detailForInstance(instance: Instance): VersionDetail {
        val profile = paths.profileFile(instance.id)
        if (profile.exists()) {
            runCatching { json.decodeFromString<VersionDetail>(profile.readText()) }.getOrNull()?.let { return it }
        }
        return fetchVersionDetail(instance.mcVersion)
    }

    /**
     * Installs (or repairs) the base Minecraft version for [instance].
     * All files are content-addressed and verified, so re-running this repairs corruption.
     */
    suspend fun install(instance: Instance, onStep: (String) -> Unit = {}): InstallResult =
        withContext(Dispatchers.IO) {
            paths.prepare()
            val group = "install-${instance.id}-${System.currentTimeMillis()}"
            _progress.value = InstallProgress(instance.id, "Reading version manifest", 0f)
            try {
                val detail = fetchVersionDetail(instance.mcVersion)
                onStep("Resolving Minecraft ${detail.id}")

                val tasks = mutableListOf<DownloadTask>()
                detail.downloads?.client?.url?.takeIf { it.isNotBlank() }?.let { url ->
                    tasks.add(
                        taskFor(
                            title = "Minecraft ${instance.mcVersion} client",
                            url = url,
                            dest = paths.versionJar(instance.mcVersion),
                            sha1 = detail.downloads?.client?.sha1,
                            size = detail.downloads?.client?.size ?: 0,
                            kind = "VERSION",
                            group = group,
                            instanceId = instance.id
                        )
                    )
                }

                // Libraries + Linux natives (Android reports itself as Linux/aarch64 here).
                var index = 0
                for (library in detail.libraries) {
                    index++
                    if (!rulesAllow(library.rules)) continue
                    val artifact = library.downloads?.artifact
                    if (artifact != null && artifact.url.isNotBlank()) {
                        tasks.add(
                            taskFor(
                                title = library.name.substringBeforeLast(':'),
                                url = artifact.url,
                                dest = File(paths.libraries, mavenPath(library.name)),
                                sha1 = artifact.sha1,
                                size = artifact.size,
                                kind = "LIBRARY",
                                group = group,
                                instanceId = instance.id
                            )
                        )
                    }
                    // Legacy native classifier entries (MC <= 1.18).
                    val nativeKey = library.natives["linux"] ?: library.natives["linux-arm64"] ?: library.natives["linux-arm32"]
                    if (nativeKey != null) {
                        val classifier = nativeKey.replace("\${arch}", "64")
                        val file = library.downloads?.classifiers?.get(classifier)
                            ?: library.downloads?.classifiers?.get("natives-linux")
                        if (file != null && file.url.isNotBlank()) {
                            tasks.add(
                                taskFor(
                                    title = "Natives ${library.name.substringBeforeLast(':')}",
                                    url = file.url,
                                    dest = File(paths.libraries, mavenPath(library.name, classifier)),
                                    sha1 = file.sha1,
                                    size = file.size,
                                    kind = "NATIVE",
                                    group = group,
                                    instanceId = instance.id
                                )
                            )
                        }
                    }
                }
                onStep("Queued ${tasks.size} libraries")

                // Asset index + objects.
                var assetCount = 0
                detail.assetIndex?.takeIf { it.url.isNotBlank() }?.let { assetIndex ->
                    val indexFile = File(paths.assetsIndexes(), "${assetIndex.id}.json")
                    Files2.ensureDir(paths.assetsIndexes())
                    val validIndex = indexFile.exists() && Files2.sha1Matches(indexFile, assetIndex.sha1)
                    if (!validIndex) {
                        val body = Http.get(assetIndex.url)
                        indexFile.writeText(body)
                    }
                    val parsed = runCatching {
                        json.decodeFromString<AssetIndexDetail>(indexFile.readText())
                    }.getOrNull()
                    if (parsed != null) {
                        for ((name, obj) in parsed.objects) {
                            if (obj.hash.length < 4) continue
                            val dest = File(paths.assetsObjects(), "${obj.hash.substring(0, 2)}/${obj.hash}")
                            if (dest.exists() && dest.length() == obj.size) continue
                            tasks.add(
                                DownloadTask(
                                    id = UUID.randomUUID().toString(),
                                    title = name,
                                    url = "$RESOURCES_URL/${obj.hash.substring(0, 2)}/${obj.hash}",
                                    destPath = dest.absolutePath,
                                    kind = "ASSET",
                                    sha1 = obj.hash,
                                    expectedSize = obj.size,
                                    group = group,
                                    instanceId = instance.id
                                )
                            )
                            assetCount++
                            if (assetCount >= MAX_ASSET_TASKS) break
                        }
                        if (parsed.virtual || parsed.mapToResources) {
                            virtualizeLegacyAssets(parsed, assetIndex.id)
                        }
                    }
                }

                _progress.value = InstallProgress(instance.id, "Downloading ${tasks.size} files", 0.02f)
                val added = downloads.enqueue(tasks)
                onStep("Downloading ${tasks.size} files")

                // Track completion for the progress bar (bounded: never wait forever).
                val totalToFetch = added.size
                val deadline = System.currentTimeMillis() + 45 * 60_000L
                while (added.isNotEmpty() && System.currentTimeMillis() < deadline) {
                    val groupTasks = downloads.tasks.value.filter { it.group == group }
                    if (groupTasks.isNotEmpty() && groupTasks.all { it.isTerminal }) break
                    val done = groupTasks.count { it.state == DownloadState.COMPLETED }
                    val fraction = if (totalToFetch > 0) done.toFloat() / totalToFetch else 0f
                    _progress.value = InstallProgress(
                        instance.id,
                        "Downloading files ($done/${totalToFetch.coerceAtLeast(groupTasks.size)})",
                        fraction.coerceIn(0f, 0.98f)
                    )
                    kotlinx.coroutines.delay(300)
                }

                val groupTasks = downloads.tasks.value.filter { it.group == group }
                val ok = groupTasks.all { it.state == DownloadState.COMPLETED } &&
                    System.currentTimeMillis() < deadline
                if (!ok) {
                    val reason = downloads.groupFailedReason(group) ?: "Some files failed to download"
                    _progress.value = null
                    return@withContext InstallResult(false, "Install failed: $reason")
                }

                // Extract Linux natives into the instance natives folder.
                _progress.value = InstallProgress(instance.id, "Extracting native libraries", 0.99f)
                extractNatives(detail, instance)

                // Cache a merged launch profile (loader profiles override the base).
                val profileTarget = paths.profileFile(instance.id)
                if (!profileTarget.exists()) {
                    Files2.ensureDir(profileTarget.parentFile!!)
                    profileTarget.writeText(json.encodeToString(VersionDetail.serializer(), detail))
                }

                Files2.ensureDir(paths.instanceDir(instance.id))
                listOf("mods", "resourcepacks", "shaderpacks", "saves", "logs", "natives", "config").forEach {
                    Files2.ensureDir(File(paths.instanceDir(instance.id), it))
                }
                _progress.value = InstallProgress(instance.id, "Installation complete", 1f)
                InstallResult(true, "Minecraft ${instance.mcVersion} installed")
            } catch (t: Throwable) {
                _progress.value = null
                InstallResult(false, "Install failed: ${t.message?.take(200) ?: t.javaClass.simpleName}")
            }
        }

    fun clearProgress() {
        _progress.value = null
    }

    /** Verifies every installed file and re-downloads anything corrupted. */
    suspend fun verify(instance: Instance): InstallResult {
        val profile = paths.profileFile(instance.id)
        if (profile.exists()) profile.delete()
        return install(instance)
    }

    suspend fun deleteVersionFiles(mcVersion: String) {
        withContext(Dispatchers.IO) { Files2.deleteRecursive(paths.versionDir(mcVersion)) }
    }

    fun isVersionInstalled(mcVersion: String): Boolean {
        val jar = paths.versionJar(mcVersion)
        return jar.exists() && jar.length() > 1024
    }

    // ------------------------------------------------------------------ helpers

    fun rulesAllow(rules: List<Rule>): Boolean {
        if (rules.isEmpty()) return true
        var allowed = false
        for (rule in rules) {
            if (rule.action != "allow" && rule.action != "disallow") continue
            if (ruleMatches(rule)) allowed = rule.action == "allow"
        }
        return allowed
    }

    private fun ruleMatches(rule: Rule): Boolean {
        val os = rule.os ?: return true
        val matchesOs = os.name.isBlank() || os.name.equals("linux", true)
        val arch = os.arch
        val matchesArch = arch.isNullOrBlank() ||
            arch.equals("aarch64", true) || arch.equals("arm64", true) ||
            arch.equals("x86_64", true) || arch.equals("64", true)
        return matchesOs && matchesArch
    }

    /** Minecraft asset indices with virtual=true need loose files under assets/virtual/<id>. */
    private fun virtualizeLegacyAssets(index: AssetIndexDetail, indexId: String) {
        val virtualDir = File(paths.assets, "virtual/$indexId")
        Files2.ensureDir(virtualDir)
        for ((name, obj) in index.objects) {
            val source = File(paths.assetsObjects(), "${obj.hash.substring(0, 2)}/${obj.hash}")
            if (!source.exists()) continue
            val target = File(virtualDir, name)
            if (!target.exists()) {
                target.parentFile?.mkdirs()
                runCatching { source.copyTo(target) }
            }
        }
    }

    private fun extractNatives(detail: VersionDetail, instance: Instance) {
        val nativesDir = paths.nativesDir(instance.id)
        Files2.ensureDir(nativesDir)
        detail.libraries.filter { rulesAllow(it.rules) }.forEach { library ->
            val nativeKey = library.natives["linux"] ?: library.natives["linux-arm64"]
            val classifier = nativeKey?.replace("\${arch}", "64") ?: "natives-linux"
            val candidates = mutableListOf<File>()
            if (library.downloads?.classifiers?.containsKey(classifier) == true) {
                candidates.add(File(paths.libraries, mavenPath(library.name, classifier)))
            }
            if (library.name.contains("natives")) {
                candidates.add(File(paths.libraries, mavenPath(library.name)))
            }
            val jarFile = candidates.firstOrNull { it.exists() } ?: return@forEach
            val exclusions = mutableListOf("META-INF/", "META-INF")
            library.extract?.exclude?.let { exclusions += it }
            runCatching { Files2.unzipFiltered(jarFile, nativesDir, exclusions) }
        }
    }

    fun mavenPath(name: String, classifier: String? = null): String {
        val extension = if (name.contains("@")) name.substringAfterLast('@') else "jar"
        val coordinates = name.substringBefore('@').split(':')
        if (coordinates.size < 3) return name.replace(':', '/') + ".jar"
        val group = coordinates[0]
        val artifact = coordinates[1]
        val version = coordinates[2]
        val resolvedClassifier = classifier ?: coordinates.getOrNull(3)
        val fileName = buildString {
            append(artifact)
            append('-')
            append(version)
            if (!resolvedClassifier.isNullOrBlank()) append("-$resolvedClassifier")
            append('.')
            append(extension)
        }
        return "${group.replace('.', '/')}/$artifact/$version/$fileName"
    }

    private fun taskFor(
        title: String,
        url: String,
        dest: File,
        sha1: String?,
        size: Long,
        kind: String,
        group: String,
        instanceId: String
    ) = DownloadTask(
        id = UUID.randomUUID().toString(),
        title = title,
        url = url,
        destPath = dest.absolutePath,
        kind = kind,
        sha1 = sha1?.takeIf { it.isNotBlank() },
        expectedSize = size,
        group = group,
        instanceId = instanceId
    )

    companion object {
        const val MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
        const val RESOURCES_URL = "https://resources.download.minecraft.net"
        const val MAX_ASSET_TASKS = 9000
    }
}

@Serializable
data class InstallProgress(val instanceId: String, val step: String, val fraction: Float)

data class InstallResult(val success: Boolean, val message: String)

@Serializable
data class InstanceSettingsDoc(val note: String = "")
