package com.nexlauncher.data

import android.content.Context
import com.nexlauncher.core.Files2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Manages Java runtimes kept inside the app's private storage.
 *
 * Android cannot run desktop JREs: a runtime must be built for Android/arm64
 * (for example the Android OpenJDK builds used by PojavLauncher). NexLauncher detects
 * such runtimes, validates them, and selects the right one per Minecraft version.
 */
class JavaManager(private val context: Context) {

    val root = File(context.filesDir, "runtimes").apply { mkdirs() }

    private val _runtimes = MutableStateFlow<List<JavaRuntime>>(emptyList())
    val runtimes: StateFlow<List<JavaRuntime>> = _runtimes

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy

    init {
        refresh()
    }

    fun refresh() {
        val found = mutableListOf<JavaRuntime>()
        root.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            runtimeAt(dir)?.let { found.add(it) }
        }
        _runtimes.value = found.sortedBy { it.version }
    }

    /** Inspects a directory and returns a runtime if it contains bin/java plus a release file. */
    fun runtimeAt(dir: File): JavaRuntime? {
        val javaBin = File(dir, "bin/java")
        val release = File(dir, "release")
        if (!javaBin.exists()) {
            return null
        }
        var version = 0
        var arch = "unknown"
        var vendor = "unknown"
        if (release.exists()) {
            runCatching {
                release.readLines().forEach { line ->
                    val key = line.substringBefore('=').trim()
                    val value = line.substringAfter('=', "").trim().trim('"')
                    when (key) {
                        "JAVA_VERSION" -> version = normalizeJavaVersion(value)
                        "OS_ARCH" -> arch = value
                        "IMPLEMENTOR" -> vendor = value
                        "JAVA_VENDOR" -> if (vendor == "unknown") vendor = value
                    }
                }
            }
        } else {
            // Fall back to parsing the version out of the path/name.
            version = Regex("(?:jre|jdk|java)[- _]?(\\d+)", RegexOption.IGNORE_CASE)
                .find(dir.name)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        }
        if (arch == "unknown") {
            arch = when {
                dir.name.contains("aarch64", true) || dir.name.contains("arm64", true) -> "aarch64"
                dir.name.contains("x86", true) -> "x86_64"
                else -> "aarch64"
            }
        }
        val executable = javaBin.canExecute() || javaBin.setExecutable(true)
        val problem = when {
            !executable -> "bin/java is not executable (make sure the runtime is extracted with permissions)"
            version == 0 -> "Could not determine the Java version from the release file"
            else -> null
        }
        return JavaRuntime(
            id = dir.name,
            name = dir.name,
            path = dir.absolutePath,
            version = version,
            arch = arch,
            vendor = vendor,
            source = "imported",
            usable = problem == null,
            problem = problem
        )
    }

    private fun normalizeJavaVersion(raw: String): Int {
        val cleaned = raw.removePrefix("1.").substringBefore('.').substringBefore('_').filter { it.isDigit() }
        return cleaned.toIntOrNull() ?: 0
    }

    /** Imports a runtime from a zip archive (bin/, lib/, release at the root or one level down). */
    suspend fun importZip(zipFile: File, displayName: String? = null): Result<JavaRuntime> =
        withContext(Dispatchers.IO) {
            _busy.value = "Extracting runtime"
            try {
                val staging = File(context.cacheDir, "runtime-import-${System.currentTimeMillis()}")
                Files2.ensureDir(staging)
                Files2.unzip(zipFile, staging)
                val javaHome = findJavaHome(staging)
                    ?: return@withContext Result.failure(
                        IllegalArgumentException(
                            "No Android Java runtime found in this archive (expected bin/java and release). " +
                                "Desktop JREs cannot run on Android."
                        )
                    )
                val targetName = Files2.safeName(
                    displayName?.takeIf { it.isNotBlank() } ?: "jre-${readVersionLabel(javaHome)}"
                )
                val target = File(root, targetName)
                if (target.exists()) Files2.deleteRecursive(target)
                if (!javaHome.renameTo(target)) {
                    javaHome.copyRecursively(target, overwrite = true)
                    Files2.deleteRecursive(javaHome)
                }
                val runtime = runtimeAt(target)
                Files2.deleteRecursive(staging)
                if (runtime == null) {
                    Result.failure(IllegalStateException("Imported runtime is missing bin/java"))
                } else {
                    refresh()
                    Result.success(runtime)
                }
            } catch (t: Throwable) {
                Result.failure(t)
            } finally {
                _busy.value = null
            }
        }

    /** Imports a runtime that was extracted to a directory by the user. */
    suspend fun importDirectory(dir: File, displayName: String? = null): Result<JavaRuntime> =
        withContext(Dispatchers.IO) {
            try {
                val javaHome = findJavaHome(dir)
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("Selected folder does not contain bin/java")
                    )
                val targetName = Files2.safeName(
                    displayName?.takeIf { it.isNotBlank() } ?: "jre-${readVersionLabel(javaHome)}"
                )
                val target = File(root, targetName)
                if (target.exists()) Files2.deleteRecursive(target)
                if (!javaHome.copyRecursively(target, overwrite = true)) {
                    return@withContext Result.failure(IllegalStateException("Could not copy runtime into launcher storage"))
                }
                val runtime = runtimeAt(target)
                refresh()
                if (runtime == null) Result.failure(IllegalStateException("runtime is missing bin/java"))
                else Result.success(runtime)
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    fun delete(id: String): Boolean {
        val dir = File(root, id)
        val removed = Files2.deleteRecursive(dir)
        refresh()
        return removed
    }

    fun requirementFor(mcVersion: String, javaMajorFromVersionJson: Int? = null): Int {
        javaMajorFromVersionJson?.takeIf { it > 0 }?.let { return it }
        val parsed = mcVersion.split('.', '-').mapNotNull { it.toIntOrNull() }
        val major = parsed.getOrNull(0) ?: 1
        val minor = parsed.getOrNull(1) ?: 20
        if (major >= 25) return 21
        return when {
            minor >= 20 -> 21
            minor >= 18 -> 17
            else -> 8
        }
    }

    /** Picks the best runtime for a required Java major, honouring a manual selection. */
    fun select(requiredMajor: Int, requestedId: String, extraRuntimes: List<JavaRuntime> = emptyList()): JavaRuntime? {
        val all = (_runtimes.value + extraRuntimes).filter { it.usable }
        if (all.isEmpty()) return null
        if (requestedId != "auto") {
            val manual = all.firstOrNull { it.id == requestedId }
            if (manual != null) return manual
        }
        return all.filter { it.version == requiredMajor }.minByOrNull { it.version }
            ?: all.filter { it.version >= requiredMajor }.minByOrNull { it.version }
            ?: all.maxByOrNull { it.version }
    }

    private fun findJavaHome(dir: File): File? {
        if (File(dir, "bin/java").exists()) return dir
        val children = dir.listFiles()?.filter { it.isDirectory } ?: return null
        if (children.size == 1) {
            val nested = findJavaHome(children.first())
            if (nested != null) return nested
        }
        for (child in children) {
            val nested = findJavaHome(child)
            if (nested != null) return nested
        }
        return null
    }

    private fun readVersionLabel(javaHome: File): String {
        val release = File(javaHome, "release")
        val version = if (release.exists()) {
            release.readLines().firstOrNull { it.startsWith("JAVA_VERSION") }
                ?.substringAfter('=')?.trim()?.trim('"') ?: "custom"
        } else "custom"
        val arch = if (javaHome.name.contains("64", true)) "arm64" else "arm64"
        return "$version-$arch-${System.currentTimeMillis() % 1000}"
    }
}
