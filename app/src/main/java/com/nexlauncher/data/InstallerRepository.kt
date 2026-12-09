package com.nexlauncher.data

import android.content.Context
import com.nexlauncher.core.Files2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

/** One project the installer put into an instance. Stored locally; no server owns this. */
@Serializable
data class InstalledContent(
    val projectId: String,
    val slug: String,
    val title: String,
    val kind: String,
    val versionId: String,
    val versionNumber: String,
    val fileName: String,
    val instanceId: String,
    val iconUrl: String? = null,
    val sha1: String? = null,
    val installedAt: Long = 0L
)

/** A world folder inside an instance `saves/` directory. */
data class WorldInfo(
    val name: String,
    val dir: File,
    val sizeBytes: Long,
    val modified: Long,
    val icon: File?
)

data class InstallOutcome(val installed: List<InstalledContent>, val dependencies: Int, val message: String)

/**
 * Backend for the Installer page.
 *
 * Browsing uses Modrinth only (see [ContentApi]). Installs go through [DownloadManager], so
 * bytes are written to `.part` files and checked against the published SHA-1 before the file
 * is moved into place. Every install is recorded in [InstalledContent] so update and
 * uninstall act on the exact file we wrote, never on a guess.
 *
 * Worlds are local by design: Modrinth has no world project type. Worlds are imported from
 * a zip, exported, renamed and deleted here, and never overwrite an existing save.
 */
class InstallerRepository(
    private val context: Context,
    private val paths: MinecraftPaths,
    private val content: ContentApi,
    private val downloads: DownloadManager,
    private val instances: InstanceManager,
    private val contentInstaller: ContentInstaller
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefs = context.getSharedPreferences("nex_installer", Context.MODE_PRIVATE)
    private val lock = Any()

    // ------------------------------------------------------------ installed

    fun all(): List<InstalledContent> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(InstalledContent.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun installed(instanceId: String, kind: String? = null): List<InstalledContent> =
        all().filter { item ->
            item.instanceId == instanceId &&
                (kind == null || item.kind == kind) &&
                fileFor(item)?.exists() == true
        }

    fun isInstalled(instanceId: String, projectId: String): InstalledContent? =
        all().firstOrNull { it.instanceId == instanceId && it.projectId == projectId && fileFor(it)?.exists() == true }

    fun trackedIds(instanceId: String): Set<String> =
        installed(instanceId).map { it.projectId }.toSet()

    /** Files a user dropped into the folder by hand, so they stay visible and removable. */
    fun untracked(instanceId: String, kind: String): List<File> {
        val dir = dirFor(instanceId, kind) ?: return emptyList()
        Files2.ensureDir(dir)
        val tracked = installed(instanceId, kind).map { it.fileName }.toSet()
        return dir.listFiles()
            ?.filter { it.isFile && !it.name.startsWith(".") && it.name !in tracked }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    }

    // ------------------------------------------------------------ install

    suspend fun install(
        target: Instance,
        project: ContentProject,
        version: ContentVersion,
        withDependencies: Boolean = true
    ): Result<InstallOutcome> = withContext(Dispatchers.IO) {
        try {
            if (project.projectType == "modpack") {
                val result = contentInstaller.install(project, version, null)
                return@withContext result.map {
                    InstallOutcome(emptyList(), 0, "Modpack ${project.title} installed as a new instance")
                }
            }
            val kind = project.projectType
            val dir = dirFor(target.id, kind)
                ?: return@withContext Result.failure(IllegalStateException("Unknown content type $kind"))
            Files2.ensureDir(dir)
            val fileName = contentInstaller.fileNameFor(project, version)
            val dest = File(dir, fileName)
            val tracked = all().firstOrNull {
                it.instanceId == target.id && it.projectId == project.id && it.kind == kind
            }
            if (dest.exists()) {
                val ours = tracked != null && tracked.fileName == fileName
                if (!ours) {
                    return@withContext Result.failure(
                        IllegalStateException("$fileName already exists in ${target.name}. Remove it first.")
                    )
                }
                dest.delete()
            }
            val group = "installer-" + UUID.randomUUID().toString().take(8)
            downloads.enqueueSingle(
                title = project.title,
                url = version.downloadUrl,
                dest = dest,
                kind = kind.uppercase(),
                subtitle = version.versionNumber.ifBlank { version.name },
                sha1 = version.sha1,
                size = version.fileSize,
                iconUrl = project.iconUrl,
                group = group,
                instanceId = target.id,
                projectType = kind
            )

            var dependencyCount = 0
            val dependencies = mutableListOf<ContentVersion>()
            if (withDependencies && kind == "mod") {
                dependencies += content.resolveRequiredDependencies(
                    source = project.source,
                    projectId = project.id,
                    gameVersion = target.mcVersion,
                    loader = content.loaderLabelFor(target.loader).takeIf { target.loader != LoaderType.VANILLA }
                )
                dependencies.forEach { dep ->
                    val depProject = content.project(dep.source, dep.projectId).getOrNull() ?: return@forEach
                    if (isInstalled(target.id, depProject.id) != null) return@forEach
                    val depName = contentInstaller.fileNameFor(depProject, dep)
                    val depFile = File(dir, depName)
                    if (depFile.exists()) return@forEach
                    downloads.enqueueSingle(
                        title = depProject.title,
                        url = dep.downloadUrl,
                        dest = depFile,
                        kind = "MOD",
                        subtitle = "Required dependency",
                        sha1 = dep.sha1,
                        size = dep.fileSize,
                        iconUrl = depProject.iconUrl,
                        group = group,
                        instanceId = target.id,
                        projectType = "dependency"
                    )
                    dependencyCount++
                }
            }

            val ok = downloads.awaitGroup(group, 20 * 60_000L)
            if (!ok || !dest.exists()) {
                val reason = downloads.groupFailedReason(group) ?: "download did not finish"
                File(dest.absolutePath + ".part").delete()
                return@withContext Result.failure(IllegalStateException("Install failed: $reason"))
            }
            if (version.sha1 != null && !Files2.sha1Matches(dest, version.sha1)) {
                dest.delete()
                return@withContext Result.failure(
                    IllegalStateException("Checksum mismatch for $fileName. Nothing was installed.")
                )
            }
            if (version.fileSize > 0 && dest.length() != version.fileSize) {
                dest.delete()
                return@withContext Result.failure(
                    IllegalStateException("$fileName is incomplete. Nothing was installed.")
                )
            }
            if (tracked != null && tracked.fileName != fileName) {
                fileFor(tracked)?.delete()
                removeRecord(tracked)
            }
            val record = InstalledContent(
                projectId = project.id,
                slug = project.slug,
                title = project.title,
                kind = kind,
                versionId = version.id,
                versionNumber = version.versionNumber.ifBlank { version.name },
                fileName = fileName,
                instanceId = target.id,
                iconUrl = project.iconUrl,
                sha1 = version.sha1,
                installedAt = System.currentTimeMillis()
            )
            putRecord(record)
            // Record the dependencies that arrived with us so they can be updated too.
            dependencies.forEach { dep ->
                val depProject = content.project(dep.source, dep.projectId).getOrNull() ?: return@forEach
                val depFile = File(dir, contentInstaller.fileNameFor(depProject, dep))
                if (!depFile.exists()) return@forEach
                putRecord(
                    InstalledContent(
                        projectId = depProject.id,
                        slug = depProject.slug,
                        title = depProject.title,
                        kind = "mod",
                        versionId = dep.id,
                        versionNumber = dep.versionNumber.ifBlank { dep.name },
                        fileName = depFile.name,
                        instanceId = target.id,
                        iconUrl = depProject.iconUrl,
                        sha1 = dep.sha1,
                        installedAt = System.currentTimeMillis()
                    )
                )
            }
            val suffix = if (dependencyCount > 0) " with $dependencyCount required dependencies" else ""
            Result.success(InstallOutcome(listOf(record), dependencyCount, "Installed ${project.title}$suffix into ${target.name}"))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun uninstall(target: Instance, item: InstalledContent): Result<String> =
        withContext(Dispatchers.IO) {
            if (item.kind == "modpack") {
                val instance = instances.get(item.instanceId)
                    ?: return@withContext Result.failure(IllegalStateException("That modpack instance is gone"))
                instances.delete(instance)
                removeRecord(item)
                return@withContext Result.success("Deleted instance ${instance.name}")
            }
            val file = fileFor(item)
            if (file == null || !file.exists()) {
                removeRecord(item)
                return@withContext Result.success("${item.title} was not on disk; record removed")
            }
            val deleted = file.delete()
            if (deleted) removeRecord(item)
            if (deleted) Result.success("Removed ${item.title} from ${target.name}")
            else Result.failure(IllegalStateException("Could not delete ${item.fileName}"))
        }

    /** Installs the newest compatible version, replacing the tracked file. */
    suspend fun update(target: Instance, item: InstalledContent): Result<String> = withContext(Dispatchers.IO) {
        try {
            val project = content.project("modrinth", item.projectId).getOrThrow()
            val loader = if (project.projectType == "mod") {
                content.loaderLabelFor(target.loader).takeIf { target.loader != LoaderType.VANILLA }
            } else null
            val newest = content.pickVersion("modrinth", item.projectId, target.mcVersion, loader)
                ?: return@withContext Result.failure(
                    IllegalStateException("${item.title} has no build for Minecraft ${target.mcVersion}")
                )
            if (newest.id == item.versionId) {
                return@withContext Result.success("${item.title} is up to date (${item.versionNumber})")
            }
            val result = install(target, project, newest, withDependencies = false)
            result.map { "${item.title} updated to ${newest.versionNumber}" }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /** Newest release of a project for an instance, or null when nothing matches. */
    suspend fun newest(target: Instance, project: ContentProject): ContentVersion? {
        val loader = if (project.projectType == "mod") {
            content.loaderLabelFor(target.loader).takeIf { target.loader != LoaderType.VANILLA }
        } else null
        return content.pickVersion("modrinth", project.id, target.mcVersion, loader)
    }

    // ------------------------------------------------------------ worlds

    fun worlds(instanceId: String): List<WorldInfo> {
        val dir = paths.savesDir(instanceId)
        Files2.ensureDir(dir)
        return dir.listFiles()
            ?.filter { it.isDirectory && File(it, "level.dat").exists() }
            ?.map { world ->
                WorldInfo(
                    name = world.name,
                    dir = world,
                    sizeBytes = folderSize(world),
                    modified = world.lastModified(),
                    icon = File(world, "icon.png").takeIf { it.exists() }
                )
            }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    }

    suspend fun importWorld(
        instanceId: String,
        zip: File,
        name: String? = null,
        overwrite: Boolean = false
    ): Result<WorldInfo> = withContext(Dispatchers.IO) {
        WorldZips.importZip(zip, paths.savesDir(instanceId).apply { mkdirs() }, name, overwrite)
            .map { dir ->
                WorldInfo(
                    dir.name,
                    dir,
                    folderSize(dir),
                    dir.lastModified(),
                    File(dir, "icon.png").takeIf { it.exists() }
                )
            }
    }

    fun exportWorld(instanceId: String, world: String, target: File): Result<File> {
        val dir = worlds(instanceId).firstOrNull { it.name.equals(world, true) }
            ?: return Result.failure(IllegalStateException("No world named $world"))
        return WorldZips.export(dir.dir, target)
    }

    fun renameWorld(instanceId: String, world: String, newName: String): Result<WorldInfo> = runCatching {
        val dir = worlds(instanceId).firstOrNull { it.name.equals(world, true) }
            ?: throw IllegalStateException("No world named $world")
        val cleaned = Files2.safeName(newName)
        if (cleaned.isBlank()) throw IllegalStateException("The new name is empty")
        val target = File(dir.dir.parentFile, cleaned)
        if (target.exists()) throw IllegalStateException("A world named ${target.name} already exists")
        if (!dir.dir.renameTo(target)) throw IllegalStateException("Could not rename the world folder")
        WorldInfo(
            target.name,
            target,
            folderSize(target),
            target.lastModified(),
            File(target, "icon.png").takeIf { it.exists() }
        )
    }

    fun deleteWorld(instanceId: String, world: String): Boolean {
        val dir = worlds(instanceId).firstOrNull { it.name.equals(world, true) } ?: return false
        return Files2.deleteRecursive(dir.dir)
    }

    fun exportDir(): File = File(paths.root, "exports").apply { mkdirs() }

    // ------------------------------------------------------------ helpers

    private fun dirFor(instanceId: String, kind: String): File? = when (kind) {
        "mod" -> paths.modsDir(instanceId)
        "resourcepack" -> paths.resourcePacksDir(instanceId)
        "shader" -> paths.shaderPacksDir(instanceId)
        else -> null
    }

    fun fileFor(item: InstalledContent): File? =
        if (item.kind == "modpack" || item.fileName.isBlank()) null
        else dirFor(item.instanceId, item.kind)?.let { File(it, item.fileName) }

    private fun putRecord(record: InstalledContent) {
        synchronized(lock) {
            val list = all().filterNot {
                it.instanceId == record.instanceId && it.projectId == record.projectId && it.kind == record.kind
            } + record
            write(list)
        }
    }

    private fun removeRecord(record: InstalledContent) {
        synchronized(lock) {
            write(all().filterNot {
                it.instanceId == record.instanceId && it.projectId == record.projectId && it.kind == record.kind
            })
        }
    }

    private fun write(list: List<InstalledContent>) {
        prefs.edit()
            .putString(KEY, json.encodeToString(ListSerializer(InstalledContent.serializer()), list))
            .apply()
    }

    private fun folderSize(dir: File): Long {
        var total = 0L
        dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
        return total
    }

    companion object {
        private const val KEY = "installed"
    }
}
