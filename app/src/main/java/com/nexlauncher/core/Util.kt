package com.nexlauncher.core

import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

/** Formatting helpers shared by the UI and the download engine. */
object Fmt {

    fun bytes(value: Long): String {
        if (value <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = value.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) {
            v /= 1024.0
            i++
        }
        return if (i == 0) "${value} B" else String.format(Locale.US, "%.1f %s", v, units[i])
    }

    fun speed(bytesPerSecond: Long): String = "${bytes(bytesPerSecond)}/s"

    fun eta(seconds: Long): String {
        if (seconds <= 0) return "--"
        if (seconds < 60) return "${seconds}s"
        val m = seconds / 60
        val s = seconds % 60
        if (m < 60) return "${m}m ${s}s"
        val h = m / 60
        return "${h}h ${m % 60}m"
    }

    fun count(value: Long): String = when {
        value >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", value / 1_000_000_000.0)
        value >= 1_000_000 -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
        value >= 1_000 -> String.format(Locale.US, "%.1fK", value / 1_000.0)
        else -> value.toString()
    }

    fun date(ms: Long): String {
        if (ms <= 0) return "-"
        return SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(ms))
    }

    fun relative(ms: Long): String {
        if (ms <= 0) return "never"
        val diff = System.currentTimeMillis() - ms
        val minutes = diff / 60_000
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "${minutes}m ago"
            minutes < 1440 -> "${minutes / 60}h ago"
            minutes < 10080 -> "${minutes / 1440}d ago"
            else -> date(ms)
        }
    }

    fun isoToMillis(iso: String): Long = try {
        val cleaned = if (iso.endsWith("Z")) iso else iso
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.parse(cleaned.substringBefore('.').substringBefore('+').trimEnd('Z'))?.time ?: 0L
    } catch (t: Throwable) {
        0L
    }
}

object Files2 {

    fun sha1(file: File): String? = try {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    } catch (t: Throwable) {
        null
    }

    fun sha1Matches(file: File, expected: String?): Boolean {
        if (expected.isNullOrBlank()) return file.exists() && file.length() > 0
        return sha1(file)?.equals(expected, ignoreCase = true) == true
    }

    fun deleteRecursive(file: File): Boolean {
        if (!file.exists()) return true
        if (file.isDirectory) file.listFiles()?.forEach { deleteRecursive(it) }
        return file.delete()
    }

    /** Extracts a zip into [target], guarding against path traversal. */
    fun unzip(zip: File, target: File, stripFirstDir: Boolean = false, overwrite: Boolean = true) {
        target.mkdirs()
        val canonicalTarget = target.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                var name = entry.name
                if (stripFirstDir) name = name.substringAfter('/', name)
                if (name.isNotBlank()) {
                    val outFile = File(target, name)
                    val canonical = outFile.canonicalPath
                    if (!canonical.startsWith(canonicalTarget)) {
                        throw SecurityException("Blocked zip entry outside target: $name")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        if (overwrite || !outFile.exists()) {
                            outFile.outputStream().use { out -> input.copyTo(out) }
                        }
                    }
                }
                input.closeEntry()
                entry = input.nextEntry
            }
        }
    }

    /** Extracts a zip while skipping entries matching [excludedPrefixes]. */
    fun unzipFiltered(zip: File, target: File, excludedPrefixes: List<String>) {
        target.mkdirs()
        val canonicalTarget = target.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                val name = entry.name
                val skipped = excludedPrefixes.any { name.startsWith(it) }
                if (!entry.isDirectory && !skipped) {
                    val outFile = File(target, name)
                    if (outFile.canonicalPath.startsWith(canonicalTarget)) {
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().use { out -> input.copyTo(out) }
                    }
                }
                input.closeEntry()
                entry = input.nextEntry
            }
        }
    }

    fun ensureDir(dir: File): File {
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun copyInto(source: File, targetDir: File): File {
        ensureDir(targetDir)
        val out = File(targetDir, source.name)
        source.inputStream().use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }

    fun safeName(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._ \\-]"), "_").trim().ifBlank { "unnamed" }
}
