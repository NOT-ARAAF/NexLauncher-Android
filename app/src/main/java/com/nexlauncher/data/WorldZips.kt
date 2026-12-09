package com.nexlauncher.data

import com.nexlauncher.core.Files2
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * World zip handling shared by the installer and its unit tests.
 *
 * The rules are the same on Android and PC: a zip must contain `level.dat`, entries can
 * never escape the target folder, and an existing world is never overwritten unless the
 * caller asks for it.
 */
object WorldZips {

    /** Extracts [zip] into a new folder under [saves]. Returns the created world folder. */
    fun importZip(zip: File, saves: File, name: String? = null, overwrite: Boolean = false): Result<File> =
        runCatching {
            if (!zip.exists() || zip.length() == 0L) {
                throw IllegalStateException("That file is empty or missing")
            }
            saves.mkdirs()
            ZipFile(zip).use { archive ->
                val entries = archive.entries().asSequence().toList()
                val level = entries.firstOrNull { it.name.endsWith("level.dat") }
                    ?: throw IllegalStateException(
                        "This zip has no level.dat, so it is not a Minecraft world."
                    )
                val prefix = level.name.removeSuffix("level.dat")
                val suggested = name?.takeIf { it.isNotBlank() }
                    ?: prefix.trimEnd('/').substringAfterLast('/').ifBlank { zip.nameWithoutExtension }
                val target = uniqueDir(saves, Files2.safeName(suggested), overwrite)
                entries.forEach { entry ->
                    if (entry.isDirectory) return@forEach
                    val relative = entry.name.removePrefix(prefix)
                    if (relative.isBlank() || relative.startsWith("__MACOSX/")) return@forEach
                    val destination = File(target, relative)
                    if (!destination.canonicalPath.startsWith(target.canonicalPath + File.separator)) {
                        throw IllegalStateException("Unsafe path in zip: ${entry.name}")
                    }
                    destination.parentFile?.mkdirs()
                    archive.getInputStream(entry).use { input ->
                        destination.outputStream().use { input.copyTo(it) }
                    }
                }
                if (!File(target, "level.dat").exists()) {
                    Files2.deleteRecursive(target)
                    throw IllegalStateException("The world zip is incomplete: level.dat did not extract.")
                }
                target
            }
        }

    /** Zips [worldDir] into [target] under a top folder named after the world. */
    fun export(worldDir: File, target: File): Result<File> = runCatching {
        if (!worldDir.isDirectory) throw IllegalStateException("World folder is missing")
        target.parentFile?.mkdirs()
        ZipOutputStream(target.outputStream()).use { zip ->
            worldDir.walkTopDown().filter { it.isFile }.forEach { file ->
                val relative = file.relativeTo(worldDir).path.replace('\\', '/')
                zip.putNextEntry(java.util.zip.ZipEntry("${worldDir.name}/$relative"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        target
    }

    fun uniqueDir(saves: File, base: String, overwrite: Boolean): File {
        val direct = File(saves, base)
        if (!direct.exists()) {
            direct.mkdirs()
            return direct
        }
        if (overwrite) {
            Files2.deleteRecursive(direct)
            direct.mkdirs()
            return direct
        }
        var counter = 2
        while (true) {
            val candidate = File(saves, "$base ($counter)")
            if (!candidate.exists()) {
                candidate.mkdirs()
                return candidate
            }
            counter++
        }
    }
}
