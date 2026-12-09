package com.nexlauncher.data

import com.nexlauncher.core.Files2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

@Serializable
data class PackProgress(val name: String, val step: String, val fraction: Float)

@Serializable
data class MrpackFile(
    val path: String = "",
    val hashes: Map<String, String> = emptyMap(),
    val downloads: List<String> = emptyList(),
    val fileSize: Long = 0,
    val env: Map<String, String> = emptyMap()
)

@Serializable
data class MrpackIndex(
    val formatVersion: Int = 1,
    val game: String = "minecraft",
    val versionId: String = "",
    val name: String = "",
    val summary: String = "",
    val files: List<MrpackFile> = emptyList(),
    val dependencies: Map<String, String> = emptyMap()
)

@Serializable
data class CfManifest(
    val minecraft: CfMinecraft = CfMinecraft(),
    val name: String = "",
    val version: String = "",
    val files: List<CfFileRef> = emptyList(),
    val overrides: String = "overrides"
)

@Serializable
data class CfMinecraft(val version: String = "", val modLoaders: List<CfLoader> = emptyList())

@Serializable
data class CfLoader(val id: String = "", val primary: Boolean = false)

@Serializable
data class CfFileRef(val projectID: Long = 0, val fileID: Long = 0, val required: Boolean = true)

/**
 * Downloads and installs remote content into a game instance.
 * Modpacks create a dedicated instance with the correct loader and Minecraft version.
 */
class ContentInstaller(
    private val paths: MinecraftPaths,
    private val downloads: DownloadManager,
    private val instances: InstanceManager,
    private val content: ContentApi,
    private val settings: SettingsStore,
    private val repository: MinecraftRepository,
    private val loaders: LoaderManager
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status

    private val _packProgress = MutableStateFlow<PackProgress?>(null)
    val packProgress: StateFlow<PackProgress?> = _packProgress

    fun clearStatus() {
        _status.value = null
    }

    fun defaultTarget(): Instance? =
        instances.installed().maxByOrNull { it.lastPlayed } ?: instances.installed().firstOrNull()

    fun fileNameFor(project: ContentProject, version: ContentVersion): String {
        val raw = version.fileName.ifBlank { "${project.title}-${version.versionNumber}" }
        val extension = raw.substringAfterLast('.', "jar")
        val base = raw.removeSuffix(".$extension")
        return "${Files2.safeName(base).take(80)}.${extension.lowercase()}"
    }

    /** Installs a single project version, plus required dependencies when enabled. */
    suspend fun install(
        project: ContentProject,
        version: ContentVersion,
        instanceId: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (project.projectType == "modpack") {
                return@withContext installModpackDownload(project, version)
            }
            val target = instanceId?.let { instances.get(it) } ?: defaultTarget()
                ?: return@withContext Result.failure(
                    IllegalStateException("Install a Minecraft version first - there is no instance to install into.")
                )
            val dir = when (project.projectType) {
                "resourcepack" -> paths.resourcePacksDir(target.id)
                "shader" -> paths.shaderPacksDir(target.id)
                else -> paths.modsDir(target.id)
            }
            Files2.ensureDir(dir)
            val fileName = fileNameFor(project, version)
            val dest = File(dir, fileName)
            if (dest.exists()) {
                return@withContext Result.failure(
                    IllegalStateException("$fileName is already installed in ${target.name}")
                )
            }
            val kind = when (project.projectType) {
                "resourcepack" -> "RESOURCEPACK"
                "shader" -> "SHADER"
                else -> "MOD"
            }
            enqueueFile(project, version, dest, kind, target.id)

            var dependencyCount = 0
            if (settings.current().autoInstallDependencies && project.projectType == "mod") {
                val loader = content.loaderLabelFor(target.loader).takeIf { target.loader != LoaderType.VANILLA }
                val deps = content.resolveRequiredDependencies(
                    source = project.source,
                    projectId = project.id,
                    gameVersion = target.mcVersion,
                    loader = loader
                )
                for (dep in deps) {
                    val projectInfo = content.project(dep.source, dep.projectId).getOrNull() ?: continue
                    val depFile = File(dir, fileNameFor(projectInfo, dep))
                    if (depFile.exists()) continue
                    enqueueFile(projectInfo, dep, depFile, "MOD", target.id)
                    dependencyCount++
                }
            }
            val suffix = if (dependencyCount > 0) " (+$dependencyCount dependencies)" else ""
            _status.value = "Queued ${project.title} for ${target.name}$suffix"
            Result.success("Downloading ${project.title}$suffix")
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun enqueueFile(
        project: ContentProject,
        version: ContentVersion,
        dest: File,
        kind: String,
        instanceId: String
    ) {
        downloads.enqueueSingle(
            title = project.title,
            url = version.downloadUrl,
            dest = dest,
            kind = kind,
            subtitle = version.versionNumber.ifBlank { version.name },
            sha1 = version.sha1,
            size = version.fileSize,
            iconUrl = project.iconUrl,
            group = "content-${UUID.randomUUID().toString().take(6)}",
            instanceId = instanceId,
            projectType = project.projectType
        )
    }

    /** Downloads the modpack archive then unpacks it into a fresh instance. */
    private suspend fun installModpackDownload(
        project: ContentProject,
        version: ContentVersion
    ): Result<String> {
        val cacheDir = File(paths.root, ".cache/modpacks").apply { mkdirs() }
        val fileName = Files2.safeName("${project.title}-${version.versionNumber.ifBlank { version.id }}") +
            if (version.fileName.endsWith(".mrpack")) ".mrpack" else ".zip"
        val dest = File(cacheDir, fileName)
        val group = "modpack-${UUID.randomUUID().toString().take(6)}"
        downloads.enqueueSingle(
            title = project.title,
            url = version.downloadUrl,
            dest = dest,
            kind = "MODPACK",
            subtitle = "Modpack ${version.versionNumber}",
            sha1 = version.sha1,
            size = version.fileSize,
            iconUrl = project.iconUrl,
            group = group,
            projectType = "modpack"
        )
        _status.value = "Downloading modpack ${project.title}"
        if (!downloads.awaitGroup(group, 30 * 60_000L)) {
            return Result.failure(
                IllegalStateException(
                    "Modpack download failed: " + (downloads.groupFailedReason(group) ?: "network error")
                )
            )
        }
        val unpacked = unpackModpack(dest, project)
        unpacked.onSuccess { _status.value = "Modpack ${it.name} installed" }
        return unpacked.map { "Modpack ${it.name} installed" }
    }

    /** Unpacks a Modrinth .mrpack or CurseForge modpack zip into a new installed instance. */
    suspend fun unpackModpack(zipFile: File, project: ContentProject?): Result<Instance> =
        withContext(Dispatchers.IO) {
            try {
                if (!zipFile.exists()) return@withContext Result.failure(IllegalStateException("Modpack file missing"))
                val isMrpack = zipFile.name.endsWith(".mrpack") || hasEntry(zipFile, "modrinth.index.json")
                if (isMrpack) unpackMrpack(zipFile, project) else unpackCurseForge(zipFile, project)
            } catch (t: Throwable) {
                _packProgress.value = null
                Result.failure(t)
            }
        }

    private suspend fun unpackMrpack(zipFile: File, project: ContentProject?): Result<Instance> {
        val indexText = readEntry(zipFile, "modrinth.index.json")
            ?: return Result.failure(IllegalStateException("Not a valid Modrinth modpack (modrinth.index.json missing)"))
        val index = json.decodeFromString(MrpackIndex.serializer(), indexText)
        val mcVersion = index.dependencies["minecraft"]
            ?: return Result.failure(IllegalStateException("Modpack does not declare a Minecraft version"))
        val (loader, loaderVersion) = resolveMrpackLoader(index.dependencies)
        val name = index.name.ifBlank { project?.title ?: "Modpack" }

        _packProgress.value = PackProgress(name, "Creating instance", 0.05f)
        val instance = instances.create(
            name = name,
            mcVersion = mcVersion,
            loader = loader,
            loaderVersion = loaderVersion,
            modpackSource = project?.source,
            modpackProjectId = project?.id,
            iconUrl = project?.iconUrl
        )

        _packProgress.value = PackProgress(name, "Installing Minecraft $mcVersion", 0.1f)
        val base = repository.install(instance) { step ->
            _packProgress.value = PackProgress(name, step, 0.2f)
        }
        if (!base.success) {
            _packProgress.value = null
            return Result.failure(IllegalStateException(base.message))
        }

        if (loader == LoaderType.FABRIC || loader == LoaderType.QUILT) {
            _packProgress.value = PackProgress(name, "Installing ${loader.label}", 0.45f)
            val loaderResult = loaders.installFabricLike(instance.copy(loaderVersion = loaderVersion))
            if (!loaderResult.success) {
                _packProgress.value = null
                return Result.failure(IllegalStateException(loaderResult.message))
            }
        }

        val group = "modpack-files-${instance.id}"
        val tasks = index.files.mapNotNull { file ->
            if (file.env["client"] == "unsupported") return@mapNotNull null
            if (file.downloads.isEmpty() || file.path.isBlank()) return@mapNotNull null
            val target = File(paths.instanceDir(instance.id), file.path)
            val canonical = target.canonicalPath
            if (!canonical.startsWith(paths.instanceDir(instance.id).canonicalPath + File.separator)) return@mapNotNull null
            DownloadTask(
                id = UUID.randomUUID().toString(),
                title = file.path.substringAfterLast('/'),
                url = file.downloads.first(),
                destPath = target.absolutePath,
                kind = if (file.path.contains("resourcepacks/")) "RESOURCEPACK" else "MOD",
                subtitle = "Pack file",
                sha1 = file.hashes["sha1"],
                expectedSize = file.fileSize,
                group = group,
                instanceId = instance.id
            )
        }
        if (tasks.isNotEmpty()) {
            downloads.enqueue(tasks)
            _packProgress.value = PackProgress(name, "Downloading ${tasks.size} pack files", 0.5f)
            if (!downloads.awaitGroup(group, 60 * 60_000L)) {
                _packProgress.value = null
                return Result.failure(
                    IllegalStateException(
                        "Pack files failed: " + (downloads.groupFailedReason(group) ?: "download error")
                    )
                )
            }
        }

        _packProgress.value = PackProgress(name, "Extracting overrides", 0.9f)
        extractOverrides(zipFile, instance, listOf("overrides/", "client-overrides/"))
        instances.update(instance.copy(installed = true, status = "Ready"))
        _packProgress.value = PackProgress(name, "Installed", 1f)
        return Result.success(instances.get(instance.id) ?: instance)
    }

    private suspend fun unpackCurseForge(zipFile: File, project: ContentProject?): Result<Instance> {
        val manifestText = readEntry(zipFile, "manifest.json")
            ?: return Result.failure(IllegalStateException("Not a valid CurseForge modpack (manifest.json missing)"))
        val manifest = json.decodeFromString(CfManifest.serializer(), manifestText)
        if (manifest.minecraft.version.isBlank()) {
            return Result.failure(IllegalStateException("Modpack manifest has no Minecraft version"))
        }
        if (!content.hasCurseForgeKey()) {
            return Result.failure(
                IllegalStateException(
                    "This modpack lists its files by CurseForge ID, which requires a CurseForge API key. " +
                        "Add one in Settings > Integrations, then retry."
                )
            )
        }
        val loaderRef = manifest.minecraft.modLoaders.firstOrNull { it.primary }
            ?: manifest.minecraft.modLoaders.firstOrNull()
        val loaderId = loaderRef?.id ?: ""
        val loader = when {
            loaderId.startsWith("fabric", true) -> LoaderType.FABRIC
            loaderId.startsWith("quilt", true) -> LoaderType.QUILT
            loaderId.startsWith("neoforge", true) -> LoaderType.NEOFORGE
            loaderId.startsWith("forge", true) -> LoaderType.FORGE
            else -> LoaderType.VANILLA
        }
        val loaderVersion = loaderId.substringAfter('-', "").ifBlank { null }
        val name = manifest.name.ifBlank { project?.title ?: zipFile.nameWithoutExtension }

        _packProgress.value = PackProgress(name, "Creating instance", 0.05f)
        val instance = instances.create(
            name = name,
            mcVersion = manifest.minecraft.version,
            loader = loader,
            loaderVersion = loaderVersion,
            modpackSource = project?.source,
            modpackProjectId = project?.id,
            iconUrl = project?.iconUrl
        )
        _packProgress.value = PackProgress(name, "Installing Minecraft ${manifest.minecraft.version}", 0.15f)
        val base = repository.install(instance)
        if (!base.success) {
            _packProgress.value = null
            return Result.failure(IllegalStateException(base.message))
        }
        if (loader == LoaderType.FABRIC || loader == LoaderType.QUILT) {
            val loaderResult = loaders.installFabricLike(instance)
            if (!loaderResult.success) {
                _packProgress.value = null
                return Result.failure(IllegalStateException(loaderResult.message))
            }
        }

        val group = "cf-pack-${instance.id}"
        val tasks = mutableListOf<DownloadTask>()
        manifest.files.forEachIndexed { i, ref ->
            _packProgress.value = PackProgress(name, "Resolving file ${i + 1}/${manifest.files.size}", 0.4f + i * 0.01f)
            val versions = content.versions("curseforge", ref.projectID.toString(), manifest.minecraft.version, null)
                .getOrNull().orEmpty()
            val file = versions.firstOrNull { it.id == ref.fileID.toString() }
                ?: versions.firstOrNull() ?: return@forEachIndexed
            val dest = File(paths.modsDir(instance.id), Files2.safeName(file.fileName))
            tasks.add(
                DownloadTask(
                    id = UUID.randomUUID().toString(),
                    title = file.fileName,
                    url = file.downloadUrl,
                    destPath = dest.absolutePath,
                    kind = "MOD",
                    sha1 = file.sha1,
                    expectedSize = file.fileSize,
                    group = group,
                    instanceId = instance.id
                )
            )
        }
        if (tasks.isNotEmpty()) {
            downloads.enqueue(tasks)
            _packProgress.value = PackProgress(name, "Downloading ${tasks.size} files", 0.6f)
            if (!downloads.awaitGroup(group, 60 * 60_000L)) {
                _packProgress.value = null
                return Result.failure(
                    IllegalStateException(
                        "Pack files failed: " + (downloads.groupFailedReason(group) ?: "download error")
                    )
                )
            }
        }
        _packProgress.value = PackProgress(name, "Extracting overrides", 0.92f)
        extractOverrides(zipFile, instance, listOf(manifest.overrides.trimEnd('/') + "/"))
        instances.update(instance.copy(installed = true, status = "Ready"))
        _packProgress.value = PackProgress(name, "Installed", 1f)
        return Result.success(instances.get(instance.id) ?: instance)
    }

    private fun resolveMrpackLoader(dependencies: Map<String, String>): Pair<LoaderType, String?> {
        dependencies["fabric-loader"]?.let { return LoaderType.FABRIC to it }
        dependencies["quilt-loader"]?.let { return LoaderType.QUILT to it }
        dependencies["neoforge"]?.let { return LoaderType.NEOFORGE to it }
        dependencies["forge"]?.let { return LoaderType.FORGE to it }
        return LoaderType.VANILLA to null
    }

    private fun extractOverrides(zipFile: File, instance: Instance, prefixes: List<String>) {
        ZipFile(zipFile).use { zip ->
            val targetRoot = paths.instanceDir(instance.id).canonicalFile
            zip.entries().asSequence().forEach { entry ->
                val prefix = prefixes.firstOrNull { entry.name.startsWith(it) } ?: return@forEach
                val relative = entry.name.removePrefix(prefix)
                if (relative.isBlank() || entry.isDirectory) return@forEach
                val target = File(targetRoot, relative)
                if (!target.canonicalPath.startsWith(targetRoot.path + File.separator)) return@forEach
                target.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input -> target.outputStream().use { input.copyTo(it) } }
            }
        }
    }

    private fun readEntry(zipFile: File, name: String): String? = runCatching {
        ZipFile(zipFile).use { zip ->
            zip.getEntry(name)?.let { entry ->
                zip.getInputStream(entry).bufferedReader().readText()
            }
        }
    }.getOrNull()

    private fun hasEntry(zipFile: File, name: String): Boolean = runCatching {
        ZipFile(zipFile).use { it.getEntry(name) != null }
    }.getOrDefault(false)

    fun clearPackProgress() {
        _packProgress.value = null
    }
}
