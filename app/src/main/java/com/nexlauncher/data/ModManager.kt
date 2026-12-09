package com.nexlauncher.data

import com.nexlauncher.core.Files2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.zip.ZipFile

/**
 * Reads and manages mod files, resource packs and shader packs inside an instance.
 * Metadata is read from the jar/zip itself (fabric.mod.json, quilt.mod.json,
 * mods.toml, neoforge.mods.toml, mcmod.info, pack.mcmeta) - never invented.
 */
class ModManager(private val paths: MinecraftPaths) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun mods(instance: Instance): List<ModEntry> {
        val dir = paths.modsDir(instance.id)
        Files2.ensureDir(dir)
        val entries = dir.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".jar") || it.name.endsWith(".jar.disabled")) }
            ?.map { parseMod(it, instance) }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
        return detectIssues(entries, instance)
    }

    fun resourcePacks(instance: Instance): List<InstalledFile> =
        listFiles(paths.resourcePacksDir(instance.id))

    fun shaderPacks(instance: Instance): List<InstalledFile> =
        listFiles(paths.shaderPacksDir(instance.id))

    private fun listFiles(dir: File): List<InstalledFile> {
        Files2.ensureDir(dir)
        return dir.listFiles()
            ?.filter { it.isFile && !it.name.startsWith(".") }
            ?.map {
                InstalledFile(
                    name = it.name.removeSuffix(".disabled"),
                    path = it.absolutePath,
                    size = it.length(),
                    enabled = !it.name.endsWith(".disabled")
                )
            }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    }

    fun parseMod(file: File, instance: Instance): ModEntry {
        val enabled = !file.name.endsWith(".disabled")
        val baseName = file.name.removeSuffix(".disabled")
        var name = baseName.removeSuffix(".jar")
        var modId = ""
        var version = ""
        var description = ""
        var loader = "unknown"
        var mcVersions: List<String> = emptyList()
        var dependencies: List<String> = emptyList()

        runCatching {
            ZipFile(file).use { zip ->
                zip.getEntry("fabric.mod.json")?.let { entry ->
                    loader = "fabric"
                    val text = zip.getInputStream(entry).bufferedReader().readText()
                    val obj = json.parseToJsonElement(text).jsonObject
                    modId = obj["id"]?.jsonPrimitive?.content ?: ""
                    version = obj["version"]?.jsonPrimitive?.content ?: ""
                    name = obj["name"]?.jsonPrimitive?.content ?: name
                    description = obj["description"]?.jsonPrimitive?.content ?: description
                    obj["depends"]?.jsonObject?.let { depends ->
                        mcVersions = depends["minecraft"]?.jsonPrimitive?.content
                            ?.split(',', ' ')?.filter { it.isNotBlank() } ?: emptyList()
                        dependencies = depends.keys.filterNot {
                            it in setOf("minecraft", "fabricloader", "fabric-loader", "java", "quilt_loader")
                        }
                    }
                }
                if (modId.isBlank()) zip.getEntry("quilt.mod.json")?.let { entry ->
                    loader = "quilt"
                    val text = zip.getInputStream(entry).bufferedReader().readText()
                    val root = json.parseToJsonElement(text).jsonObject
                    val quilt = root["quilt_loader"]?.jsonObject ?: root
                    modId = quilt["id"]?.jsonPrimitive?.content ?: ""
                    version = quilt["version"]?.jsonPrimitive?.content ?: ""
                    val metadata = quilt["metadata"]?.jsonObject
                    name = metadata?.get("name")?.jsonPrimitive?.content ?: name
                    description = metadata?.get("description")?.jsonPrimitive?.content ?: description
                    dependencies = quilt["depends"]?.jsonArray?.mapNotNull {
                        runCatching { it.jsonObject["id"]?.jsonPrimitive?.content }.getOrNull()
                    }?.filterNot {
                        it in setOf("minecraft", "quilt_loader", "quilt_loader_plugin", "java")
                    } ?: emptyList()
                }
                if (modId.isBlank()) {
                    val tomlEntry = zip.getEntry("META-INF/neoforge.mods.toml") ?: zip.getEntry("META-INF/mods.toml")
                    if (tomlEntry != null) {
                        loader = if (zip.getEntry("META-INF/neoforge.mods.toml") != null) "neoforge" else "forge"
                        val text = zip.getInputStream(tomlEntry).bufferedReader().readText()
                        modId = Regex("(?m)^\\s*modId\\s*=\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1) ?: ""
                        version = Regex("(?m)^\\s*version\\s*=\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1) ?: ""
                        name = Regex("(?m)^\\s*displayName\\s*=\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1) ?: name
                        description = Regex("(?m)^\\s*description\\s*=\\s*\"([^\"]*)\"").find(text)?.groupValues?.get(1) ?: ""
                        val depBlock = text.substringAfter("[[dependencies", "")
                        dependencies = Regex("(?m)^\\s*modId\\s*=\\s*\"([^\"]+)\"").findAll(if (depBlock.isBlank()) "" else depBlock)
                            .map { it.groupValues[1] }
                            .filterNot { it == modId || it in setOf("minecraft", "forge", "neoforge") }
                            .toList()
                        mcVersions = Regex("(?m)^\\s*versionRange\\s*=\\s*\"\\[([0-9][^\"]*)\"").findAll(text)
                            .mapNotNull { it.groupValues.getOrNull(1)?.split(',')?.firstOrNull()?.trim() }
                            .toList()
                    }
                }
                if (modId.isBlank()) zip.getEntry("mcmod.info")?.let { entry ->
                    loader = "forge"
                    val text = zip.getInputStream(entry).bufferedReader().readText()
                    val parsed = runCatching { json.parseToJsonElement(text).jsonArray }.getOrNull()
                    val first = parsed?.firstOrNull()?.jsonObject
                    if (first != null) {
                        modId = first["modid"]?.jsonPrimitive?.content ?: ""
                        name = first["name"]?.jsonPrimitive?.content ?: name
                        version = first["version"]?.jsonPrimitive?.content ?: version
                        description = first["description"]?.jsonPrimitive?.content ?: description
                        mcVersions = listOfNotNull(first["mcversion"]?.jsonPrimitive?.content)
                    }
                }
            }
        }

        return ModEntry(
            fileName = file.name,
            path = file.absolutePath,
            name = name,
            modId = modId,
            version = version,
            loader = loader,
            enabled = enabled,
            size = file.length(),
            description = description.take(600),
            mcVersions = mcVersions,
            dependencies = dependencies
        )
    }

    /** Cross-checks loader, Minecraft version, duplicates and dependencies. */
    private fun detectIssues(entries: List<ModEntry>, instance: Instance): List<ModEntry> {
        val byId = entries.groupBy { it.modId.ifBlank { it.fileName } }
        val presentIds = entries.map { it.modId }.filter { it.isNotBlank() }.toSet()
        return entries.map { entry ->
            val issues = mutableListOf<String>()
            if (entry.loader != "unknown" && !loaderCompatible(entry.loader, instance.loader)) {
                issues.add("Built for ${entry.loader}, instance uses ${instance.loader.label}")
            }
            if (entry.mcVersions.isNotEmpty() && !entry.mcVersions.any { versionMatches(it, instance.mcVersion) }) {
                issues.add("Targets Minecraft ${entry.mcVersions.take(3).joinToString(", ")}")
            }
            if (entry.modId.isNotBlank() && (byId[entry.modId]?.size ?: 0) > 1) {
                issues.add("Duplicate mod id '${entry.modId}'")
            }
            val missing = entry.dependencies.filterNot { dep ->
                presentIds.contains(dep) || dep in setOf(
                    "forge", "neoforge", "fabricloader", "fabric-loader", "quilt_loader", "java"
                )
            }
            if (missing.isNotEmpty()) issues.add("Missing dependency: ${missing.joinToString(", ")}")
            entry.copy(issues = issues)
        }
    }

    private fun loaderCompatible(modLoader: String, instanceLoader: LoaderType): Boolean = when (instanceLoader) {
        LoaderType.FABRIC -> modLoader == "fabric"
        LoaderType.QUILT -> modLoader == "fabric" || modLoader == "quilt"
        LoaderType.FORGE -> modLoader == "forge"
        LoaderType.NEOFORGE -> modLoader == "neoforge" || modLoader == "forge"
        LoaderType.VANILLA -> false
    }

    private fun versionMatches(target: String, actual: String): Boolean {
        if (target.isBlank() || actual.isBlank()) return true
        val cleaned = target.trim().removePrefix("=").removePrefix(">=").removePrefix("<=")
            .removePrefix(">").removePrefix("<").removePrefix("~").removePrefix("^")
            .substringBefore(' ').trim()
        return actual == cleaned || actual.startsWith("$cleaned.") || cleaned.startsWith("$actual.")
    }

    fun toggle(entry: ModEntry): Boolean {
        val file = File(entry.path)
        if (!file.exists()) return false
        val target = if (entry.enabled) {
            File(file.parentFile, file.name + ".disabled")
        } else {
            File(file.parentFile, file.name.removeSuffix(".disabled"))
        }
        return file.renameTo(target)
    }

    fun toggleInstalledFile(file: InstalledFile): Boolean = toggle(
        ModEntry(fileName = file.name, path = file.path, name = file.name, enabled = file.enabled, size = file.size)
    )

    fun delete(path: String): Boolean {
        val file = File(path)
        return file.exists() && file.delete()
    }

    suspend fun importJar(source: File, instance: Instance, kind: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!source.exists()) throw IllegalArgumentException("File not found")
            val targetDir = when (kind) {
                "resourcepack" -> paths.resourcePacksDir(instance.id)
                "shader" -> paths.shaderPacksDir(instance.id)
                else -> paths.modsDir(instance.id)
            }
            Files2.ensureDir(targetDir)
            val name = Files2.safeName(source.name)
            if (!name.endsWith(".jar") && !name.endsWith(".zip")) {
                throw IllegalArgumentException("Expected a .jar or .zip file")
            }
            if (kind == "mod" && !name.endsWith(".jar")) {
                throw IllegalArgumentException("Mods must be .jar files")
            }
            val dest = File(targetDir, name)
            source.inputStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
            dest.name
        }
    }

    fun installedIds(instance: Instance): Set<String> =
        mods(instance).map { it.modId }.filter { it.isNotBlank() }.toSet()

    companion object {
        fun formatSize(size: Long): String = com.nexlauncher.core.Fmt.bytes(size)
    }
}
