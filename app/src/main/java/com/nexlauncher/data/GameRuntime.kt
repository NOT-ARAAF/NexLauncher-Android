package com.nexlauncher.data

import android.content.Context
import android.os.Build
import com.nexlauncher.core.Files2
import com.nexlauncher.core.Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

@Serializable
data class RuntimePackage(
    val id: String,
    val label: String,
    val url: String,
    val approxMb: Int,
    val kind: String
)

/**
 * Publicly downloadable Android ARM64 runtime components.
 *
 * - JVM packs: OpenJDK mobile builds (GPLv2 + Classpath Exception) published by the
 *   android-openjdk-build-multiarch project. Each zip carries `universal.tar.xz` plus
 *   per-architecture `bin-<abi>.tar.xz` with `bin/java` and `lib/server/libjvm.so`.
 * - LWJGL: the Android "unilwjgl3" build (LWJGL is BSD-3-Clause) with per-module jars and
 *   `*-natives-linux-arm64` native jars.
 *
 * No GLFW native is published for arm64, which is why a separate GLFW/EGL glue pack is
 * required before Minecraft can open a window (see docs/NATIVE_RUNTIME.md).
 */
object GameRuntimeCatalog {

    private const val JRE_BASE =
        "https://github.com/MojoLauncher/android-openjdk-build-multiarch/releases/download/rolling"

    val jvmPackages: List<RuntimePackage> = listOf(
        RuntimePackage("jre8", "Java 8", "$JRE_BASE/jre8-pojav.zip", 28, "jvm"),
        RuntimePackage("jre17", "Java 17", "$JRE_BASE/jre17-pojav.zip", 40, "jvm"),
        RuntimePackage("jre21", "Java 21", "$JRE_BASE/jre21-pojav.zip", 43, "jvm"),
        RuntimePackage("jre25", "Java 25", "$JRE_BASE/jre25-pojav.zip", 38, "jvm")
    )

    const val LWJGL_VERSION = "3.4.3"
    private const val LWJGL_BASE =
        "https://github.com/MojoLauncher/unilwjgl3-builder/releases/download/v3.4.3-r6"

    val lwjglModules = listOf("lwjgl", "lwjgl-glfw", "lwjgl-opengl", "lwjgl-stb", "lwjgl-tinyfd")

    /** Modules that publish arm64 natives in this build. */
    val lwjglNativeModules = listOf("lwjgl", "lwjgl-opengl", "lwjgl-opengles", "lwjgl-stb", "lwjgl-tinyfd")

    fun moduleUrl(module: String) = "$LWJGL_BASE/$module-$LWJGL_VERSION.jar"
    fun nativesUrl(module: String) = "$LWJGL_BASE/$module-natives-linux-arm64-$LWJGL_VERSION.jar"
    fun jvmPackage(id: String) = jvmPackages.firstOrNull { it.id == id }

    /**
     * Package that can run [major]: the exact version first, then a newer one, then the newest.
     * A Java 20 request gets Java 21; never a runtime older than asked for.
     */
    fun pickJvmPackage(major: Int): RuntimePackage? {
        if (major <= 8) return jvmPackage("jre8")
        val order = listOf(major, 21, 17, 25).distinct()
        for (candidate in order) {
            if (candidate < major) continue
            jvmPackage("jre$candidate")?.let { return it }
        }
        return jvmPackages.maxByOrNull { it.approxMb }
    }
}

data class ElfInfo(val bits: Int, val machine: Int, val arch: String, val objectType: Int)

@Serializable
data class RuntimeStatus(
    val jvmVersion: Int? = null,
    val jvmHealthy: Boolean = false,
    val jvmProblems: List<String> = emptyList(),
    val lwjglJars: Int = 0,
    val lwjglNatives: Int = 0,
    val glueJars: Int = 0,
    val glueLibs: List<String> = emptyList(),
    val rendererLibs: List<String> = emptyList(),
    val missing: List<String> = emptyList()
) {
    val jvmReady: Boolean get() = jvmHealthy && jvmVersion != null
    val lwjglReady: Boolean get() = lwjglJars > 0 && lwjglNatives > 0
    val glueReady: Boolean get() = glueJars > 0 && glueLibs.isNotEmpty()
    val rendererReady: Boolean get() = rendererLibs.isNotEmpty()
    val launchable: Boolean get() = jvmReady && lwjglReady && glueReady

    fun summary(): String = when {
        launchable -> "Runtime ready (Java $jvmVersion, LWJGL $lwjglJars jars, glue + renderer present)"
        jvmReady && lwjglReady -> "JVM and LWJGL ready; GLFW/EGL glue and/or renderer missing"
        else -> "Runtime incomplete"
    }
}

/** Pure filesystem layout + validation for the runtime pack (no Android dependencies). */
class RuntimeLayout(val root: File) {

    val jvmRoot = File(root, "jvm")
    val lwjglJars = File(root, "lwjgl/jars")
    val lwjglNatives = File(root, "lwjgl/natives")
    val glueJars = File(root, "glue/jars")
    val glueLibs = File(root, "glue/libs")
    val rendererDir = File(root, "renderer")

    fun jvmHome(major: Int) = File(jvmRoot, "jre$major")

    fun prepare() {
        listOf(jvmRoot, lwjglJars, lwjglNatives, glueJars, glueLibs, rendererDir).forEach { Files2.ensureDir(it) }
    }

    fun installedJvmMajors(): List<Int> =
        jvmRoot.listFiles()?.filter { it.isDirectory }?.mapNotNull { dir ->
            Regex("jre(\\d+)").find(dir.name)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }?.sorted() ?: emptyList()

    /** Newest installed JVM that passes validation. */
    fun healthyJvm(): Pair<Int, File>? = installedJvmMajors().asReversed().firstNotNullOfOrNull { major ->
        val home = jvmHome(major)
        if (validateJvm(home).isEmpty()) major to home else null
    }

    fun validateJvm(home: File): List<String> {
        val problems = mutableListOf<String>()
        val javaBin = File(home, "bin/java")
        val libjvm = File(home, "lib/server/libjvm.so")
        val modules = File(home, "lib/modules")
        if (!javaBin.exists()) problems.add("bin/java missing")
        if (!libjvm.exists()) problems.add("lib/server/libjvm.so missing")
        if (!modules.exists()) problems.add("lib/modules missing")
        if (libjvm.exists()) {
            val info = readElf(libjvm)
            when {
                info == null -> problems.add("libjvm.so is not a valid ELF file")
                info.machine != EM_AARCH64 && info.machine != EM_X86_64 ->
                    problems.add("libjvm.so architecture ${info.arch} cannot run on this device")
            }
        }
        if (javaBin.exists()) {
            javaBin.setExecutable(true)
            if (!javaBin.canExecute()) problems.add("bin/java is not executable")
        }
        return problems
    }

    fun lwjglJarFiles(): List<File> =
        lwjglJars.listFiles()?.filter { it.name.endsWith(".jar") }?.sortedBy { it.name } ?: emptyList()

    fun nativeLibs(): List<File> =
        lwjglNatives.listFiles()?.filter { it.name.endsWith(".so") } ?: emptyList()

    fun glueJarFiles(): List<File> =
        glueJars.listFiles()?.filter { it.name.endsWith(".jar") } ?: emptyList()

    fun glueLibFiles(): List<File> =
        glueLibs.listFiles()?.filter { it.name.endsWith(".so") } ?: emptyList()

    fun rendererLibFiles(): List<File> =
        rendererDir.listFiles()?.filter { it.name.endsWith(".so") } ?: emptyList()

    fun status(): RuntimeStatus {
        val healthy = healthyJvm()
        val majors = installedJvmMajors()
        val problems = if (healthy == null && majors.isNotEmpty()) {
            validateJvm(jvmHome(majors.last()))
        } else {
            emptyList()
        }
        val missing = mutableListOf<String>()
        if (healthy == null) missing.add("Android JVM (download Java 8/17/21 under Settings > Game runtime)")
        if (lwjglJarFiles().isEmpty()) missing.add("LWJGL for Android (jars)")
        if (nativeLibs().isEmpty()) missing.add("LWJGL Android natives (arm64)")
        if (glueJarFiles().isEmpty() || glueLibFiles().isEmpty()) {
            missing.add("GLFW/EGL glue pack (jars + libglfw.so) - import under Settings > Game runtime")
        }
        if (rendererLibFiles().isEmpty()) missing.add("Renderer (GL4ES/Zink/VirGL) native library")
        return RuntimeStatus(
            jvmVersion = healthy?.first,
            jvmHealthy = healthy != null,
            jvmProblems = problems,
            lwjglJars = lwjglJarFiles().size,
            lwjglNatives = nativeLibs().size,
            glueJars = glueJarFiles().size,
            glueLibs = glueLibFiles().map { it.name },
            rendererLibs = rendererLibFiles().map { it.name },
            missing = missing
        )
    }

    companion object {
        const val EM_AARCH64 = 183
        const val EM_X86_64 = 62
        const val EM_ARM = 40

        /** Minimal ELF header reader: class, endianness, type and machine. */
        fun readElf(file: File): ElfInfo? {
            if (!file.exists() || file.length() < 20) return null
            return try {
                file.inputStream().use { input ->
                    val header = ByteArray(20)
                    var read = 0
                    while (read < 20) {
                        val count = input.read(header, read, 20 - read)
                        if (count <= 0) return null
                        read += count
                    }
                    if (header[0] != 0x7f.toByte() || header[1] != 'E'.code.toByte() ||
                        header[2] != 'L'.code.toByte() || header[3] != 'F'.code.toByte()
                    ) {
                        return null
                    }
                    val bits = if (header[4].toInt() == 2) 64 else 32
                    val littleEndian = header[5].toInt() == 1
                    fun u16(offset: Int): Int {
                        val a = header[offset].toInt() and 0xff
                        val b = header[offset + 1].toInt() and 0xff
                        return if (littleEndian) a or (b shl 8) else (a shl 8) or b
                    }
                    val type = u16(16)
                    val machine = u16(18)
                    val arch = when (machine) {
                        EM_AARCH64 -> "aarch64"
                        EM_X86_64 -> "x86_64"
                        EM_ARM -> "arm"
                        3 -> "x86"
                        243 -> "riscv64"
                        else -> "machine-$machine"
                    }
                    ElfInfo(bits = bits, machine = machine, arch = arch, objectType = type)
                }
            } catch (t: Throwable) {
                null
            }
        }
    }
}

/** Archive helpers kept free of Android types so they can be unit tested. */
object RuntimeArchives {

    fun extractXzTar(input: InputStream, target: File) {
        Files2.ensureDir(target)
        val canonical = target.canonicalPath + File.separator
        XZInputStream(input).use { xz ->
            TarArchiveInputStream(xz).use { tar ->
                var entry = tar.nextEntry
                while (entry != null) {
                    val name = entry.name.removePrefix("./").trimStart('/')
                    if (name.isNotBlank()) {
                        val out = File(target, name)
                        if (!out.canonicalPath.startsWith(canonical)) {
                            throw SecurityException("Blocked archive entry outside target: $name")
                        }
                        if (entry.isDirectory) {
                            out.mkdirs()
                        } else {
                            out.parentFile?.mkdirs()
                            out.outputStream().use { stream -> tar.copyTo(stream) }
                        }
                    }
                    entry = tar.nextEntry
                }
            }
        }
    }

    /** Extracts every `.so` from a natives jar into [targetDir], returning file names. */
    fun extractNativeJar(jar: File, targetDir: File): List<String> {
        Files2.ensureDir(targetDir)
        val extracted = mutableListOf<String>()
        ZipInputStream(jar.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.endsWith(".so")) {
                    val name = entry.name.substringAfterLast('/')
                    val out = File(targetDir, name)
                    out.outputStream().use { stream -> zip.copyTo(stream) }
                    out.setExecutable(true)
                    extracted.add(name)
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return extracted
    }

    /** Extracts jars and native libraries from an imported glue/renderer pack. */
    fun extractPack(zip: File, jarsDir: File, libsDir: File): List<String> {
        Files2.ensureDir(jarsDir)
        Files2.ensureDir(libsDir)
        val copied = mutableListOf<String>()
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                val name = entry.name.substringAfterLast('/')
                if (!entry.isDirectory && name.isNotBlank()) {
                    when {
                        name.endsWith(".jar") -> {
                            File(jarsDir, name).outputStream().use { input.copyTo(it) }
                            copied.add(name)
                        }
                        name.endsWith(".so") -> {
                            val out = File(libsDir, name)
                            out.outputStream().use { input.copyTo(it) }
                            out.setExecutable(true)
                            copied.add(name)
                        }
                    }
                }
                input.closeEntry()
                entry = input.nextEntry
            }
        }
        return copied
    }
}

/**
 * Downloads, installs and validates the Android runtime components the game needs.
 * All network work goes through the shared [DownloadManager] so it shows up in the
 * downloads screen with progress, pause/resume and retry.
 */
class GameRuntimeManager(
    private val context: Context,
    private val downloads: DownloadManager,
    private val scope: CoroutineScope
) {
    val layout = RuntimeLayout(File(context.filesDir, "game_runtime")).also { it.prepare() }

    private val _status = MutableStateFlow(layout.status())
    val status: StateFlow<RuntimeStatus> = _status

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val json = Json { ignoreUnknownKeys = true }
    private val jvmMutex = Mutex()

    /** Package id while an archive is being extracted, so callers can wait instead of racing. */
    private val _installingJvm = MutableStateFlow<String?>(null)
    val installingJvm: StateFlow<String?> = _installingJvm

    init {
        downloads.addCompletionListener { task ->
            when (task.kind) {
                "JVM_PACK" -> {
                    val packageId = task.projectType
                    val zip = File(task.destPath)
                    scope.launch {
                        _installingJvm.value = packageId
                        val result = installJvmArchive(zip, packageId)
                        _installingJvm.value = null
                        _message.value = result.fold(
                            { "Java runtime installed: ${it.name}" },
                            { "Java runtime install failed: ${it.message}" }
                        )
                        zip.delete()
                        refresh()
                    }
                }

                "LWJGL_NATIVE" -> {
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            RuntimeArchives.extractNativeJar(
                                File(task.destPath),
                                layout.lwjglNatives
                            )
                        }
                        refresh()
                    }
                }
            }
        }
    }

    fun refresh() {
        _status.value = layout.status()
    }

    fun currentStatus(): RuntimeStatus = layout.status()

    fun javaHome(): File? = layout.healthyJvm()?.second

    fun downloadJvm(packageId: String) {
        val pkg = GameRuntimeCatalog.jvmPackage(packageId) ?: return
        val cacheDir = File(context.cacheDir, "runtime-packs").apply { mkdirs() }
        downloads.enqueueSingle(
            title = "Android ${pkg.label} runtime",
            url = pkg.url,
            dest = File(cacheDir, "${pkg.id}-pojav.zip"),
            kind = "JVM_PACK",
            subtitle = "OpenJDK for Android (~${pkg.approxMb} MB)",
            projectType = pkg.id,
            group = "runtime-$packageId"
        )
        _message.value = "${pkg.label} download queued - see Downloads"
    }

    fun downloadLwjgl(): Int {
        val added = mutableListOf<String>()
        GameRuntimeCatalog.lwjglModules.forEach { module ->
            added.add(
                downloads.enqueueSingle(
                    title = "LWJGL $module",
                    url = GameRuntimeCatalog.moduleUrl(module),
                    dest = File(layout.lwjglJars, "$module-${GameRuntimeCatalog.LWJGL_VERSION}.jar"),
                    kind = "LWJGL",
                    subtitle = "Android build ${GameRuntimeCatalog.LWJGL_VERSION}",
                    group = "runtime-lwjgl"
                )
            )
        }
        GameRuntimeCatalog.lwjglNativeModules.forEach { module ->
            added.add(
                downloads.enqueueSingle(
                    title = "LWJGL $module natives (arm64)",
                    url = GameRuntimeCatalog.nativesUrl(module),
                    dest = File(context.cacheDir, "runtime-packs/natives/$module-natives-arm64.jar"),
                    kind = "LWJGL_NATIVE",
                    subtitle = "Native libraries",
                    group = "runtime-lwjgl"
                )
            )
        }
        _message.value = "LWJGL download queued (${added.size} files) - see Downloads"
        return added.size
    }

    // ---------------------------------------------------------------- provisioning

    /**
     * Makes Java [major] available, downloading and unpacking it when needed.
     * Safe to call on every launch: an installed and valid runtime returns at once.
     */
    suspend fun ensureJava(major: Int, onStep: (String) -> Unit = {}): Result<File> =
        withContext(Dispatchers.IO) {
            layout.healthyJvm()?.let { (installed, home) ->
                if (installed >= major) {
                    onStep("Java $installed is ready")
                    return@withContext Result.success(home)
                }
            }
            val exact = layout.jvmHome(major)
            if (exact.exists() && layout.validateJvm(exact).isEmpty()) {
                onStep("Java $major is ready")
                return@withContext Result.success(exact)
            }
            val pkg = pickJvmPackage(major)
                ?: return@withContext Result.failure(
                    IllegalStateException("No downloadable Android Java runtime for Java $major")
                )
            onStep("Downloading ${pkg.label} (${pkg.approxMb} MB)")
            // Java 17 and 21 ship inside the APK, so the first launch needs no upload:
            // the archive is copied once to cache and unpacked locally.
            val bundled = copyBundledArchive(pkg)
            if (bundled != null) {
                onStep("Unpacking ${pkg.label} from the app")
                val installed = installJvmArchive(bundled, pkg.id)
                if (installed.isSuccess && layout.healthyJvm() != null) {
                    onStep("${pkg.label} is ready")
                    return@withContext installed.map { it }
                }
            }
            val cacheDir = File(context.cacheDir, "runtime-packs").apply { mkdirs() }
            val zip = File(cacheDir, "${pkg.id}-pojav.zip")
            val group = "runtime-${pkg.id}"
            val inFlight = downloads.tasks.value.any {
                it.group == group && (it.state == com.nexlauncher.data.DownloadState.QUEUED ||
                    it.state == com.nexlauncher.data.DownloadState.DOWNLOADING ||
                    it.state == com.nexlauncher.data.DownloadState.PAUSED ||
                    it.state == com.nexlauncher.data.DownloadState.VERIFYING)
            }
            if (!inFlight) downloadJvm(pkg.id)
            onStep("Downloading ${pkg.label}")
            if (!downloads.awaitGroup(group, 30 * 60_000L)) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "${pkg.label} download failed: " +
                            (downloads.groupFailedReason(group) ?: "network error")
                    )
                )
            }
            onStep("Unpacking ${pkg.label}")
            val result = installJvmArchive(zip, pkg.id)
            if (result.isSuccess) zip.delete()
            result.onSuccess { refresh() }
            result.map { it }
        }

    /** Ensures the Android LWJGL jars and arm64 natives exist, downloading them when needed. */
    suspend fun ensureLwjgl(onStep: (String) -> Unit = {}): Result<Int> = withContext(Dispatchers.IO) {
        if (layout.lwjglJarFiles().isNotEmpty() && layout.nativeLibs().isNotEmpty()) {
            onStep("LWJGL for Android is ready")
            return@withContext Result.success(layout.lwjglJarFiles().size)
        }
        onStep("Downloading LWJGL for Android")
        val queued = downloadLwjgl()
        if (queued == 0) {
            val pending = downloads.tasks.value.count {
                it.group == "runtime-lwjgl" && !it.isTerminal
            }
            if (pending == 0) {
                return@withContext Result.failure(IllegalStateException("Could not queue the LWJGL download"))
            }
        }
        if (!downloads.awaitGroup("runtime-lwjgl", 20 * 60_000L)) {
            return@withContext Result.failure(
                IllegalStateException(
                    "LWJGL download failed: " + (downloads.groupFailedReason("runtime-lwjgl") ?: "network error")
                )
            )
        }
        var waited = 0
        while (layout.nativeLibs().isEmpty() && waited < 120) {
            delay(500)
            waited++
        }
        refresh()
        when {
            layout.lwjglJarFiles().isEmpty() -> Result.failure(
                IllegalStateException("LWJGL jars did not install")
            )
            layout.nativeLibs().isEmpty() -> Result.failure(
                IllegalStateException("LWJGL arm64 natives did not extract")
            )
            else -> Result.success(layout.lwjglJarFiles().size)
        }
    }

    /** Java and LWJGL in one call, used before a launch and by the setup screen. */
    suspend fun prepareForLaunch(javaMajor: Int, onStep: (String) -> Unit = {}): Result<Unit> {
        val java = ensureJava(javaMajor, onStep)
        if (java.isFailure) return Result.failure(java.exceptionOrNull()!!)
        val lwjgl = ensureLwjgl(onStep)
        if (lwjgl.isFailure) return Result.failure(lwjgl.exceptionOrNull()!!)
        onStep("Runtime ready")
        return Result.success(Unit)
    }

    /** Closest catalog package for [major]: exact first, then a newer runtime. */
    fun pickJvmPackage(major: Int): RuntimePackage? = GameRuntimeCatalog.pickJvmPackage(major)

    /** Extracts an `.pojav` JRE zip: universal.tar.xz + bin-<abi>.tar.xz. */
    suspend fun installJvmArchive(zip: File, packageId: String): Result<File> =
        jvmMutex.withLock { installJvmArchiveLocked(zip, packageId) }

    private suspend fun installJvmArchiveLocked(zip: File, packageId: String): Result<File> = withContext(Dispatchers.IO) {
        _busy.value = true
        try {
            if (!zip.exists()) return@withContext Result.failure(IllegalStateException("Archive missing"))
            val major = Regex("\\d+").find(packageId)?.value?.toIntOrNull()
                ?: return@withContext Result.failure(IllegalStateException("Unknown Java package $packageId"))
            val target = layout.jvmHome(major)
            if (target.exists() && layout.validateJvm(target).isEmpty()) {
                _status.value = layout.status()
                return@withContext Result.success(target)
            }
            val staging = File(context.cacheDir, "jvm-staging-$major").apply { Files2.ensureDir(this) }
            Files2.deleteRecursive(staging)
            Files2.ensureDir(staging)

            val abi = preferredAbi()
            ZipFile(zip).use { archive ->
                val universal = archive.getEntry("universal.tar.xz")
                    ?: return@withContext Result.failure(IllegalStateException("Missing universal.tar.xz in JRE pack"))
                archive.getInputStream(universal).use { input ->
                    RuntimeArchives.extractXzTar(input, staging)
                }
                val binEntry = archive.getEntry("bin-$abi.tar.xz")
                    ?: archive.getEntry("bin-arm64.tar.xz")
                    ?: return@withContext Result.failure(IllegalStateException("No bin-$abi.tar.xz in JRE pack"))
                archive.getInputStream(binEntry).use { input ->
                    RuntimeArchives.extractXzTar(input, staging)
                }
            }

            val problems = layout.let { RuntimeLayout.readElf(File(staging, "lib/server/libjvm.so")) }
            val jvmFile = File(staging, "lib/server/libjvm.so")
            if (!jvmFile.exists()) {
                Files2.deleteRecursive(staging)
                return@withContext Result.failure(
                    IllegalStateException("Archive did not contain lib/server/libjvm.so")
                )
            }
            if (problems == null) {
                Files2.deleteRecursive(staging)
                return@withContext Result.failure(IllegalStateException("libjvm.so is not a valid ELF file"))
            }
            if (problems.machine != RuntimeLayout.EM_AARCH64 && problems.machine != RuntimeLayout.EM_X86_64) {
                Files2.deleteRecursive(staging)
                return@withContext Result.failure(
                    IllegalStateException("JRE architecture ${problems.arch} does not match this device")
                )
            }
            File(staging, "bin/java").setExecutable(true)
            Files2.deleteRecursive(target)
            if (!staging.renameTo(target)) {
                staging.copyRecursively(target, overwrite = true)
                Files2.deleteRecursive(staging)
            }
            val validation = layout.validateJvm(target)
            _status.value = layout.status()
            if (validation.isNotEmpty()) {
                Result.failure(IllegalStateException("Runtime validation failed: ${validation.joinToString("; ")}"))
            } else {
                Result.success(target)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            _busy.value = false
        }
    }

    /** Imports a GLFW/EGL glue or renderer pack (jars + .so). */
    suspend fun importPack(zip: File, kind: String): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val jars = if (kind == "glue") layout.glueJars else File(layout.rendererDir, "jars")
            val libs = if (kind == "glue") layout.glueLibs else layout.rendererDir
            val extracted = RuntimeArchives.extractPack(zip, jars, libs)
            _status.value = layout.status()
            if (extracted.isEmpty()) {
                Result.failure(IllegalArgumentException("Archive contained no .jar or .so files"))
            } else {
                Result.success(extracted)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Boots the JVM in-process through the native bridge and reports the Java version.
     * This is the on-device proof that the JVM layer works; it does not start Minecraft.
     */
    suspend fun selfTest(): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!NativeBridge.isAvailable) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "Native bridge library is not packaged (libnexlauncher_jni.so missing for this ABI)"
                    )
                )
            }
            val home = javaHome()
                ?: return@withContext Result.failure(IllegalStateException("No validated JVM installed"))
            val code = NativeBridge.createVm(
                javaHome = home.absolutePath,
                classpath = "",
                jvmArgs = arrayOf("-Xmx256M", "-Djava.awt.headless=true"),
                workingDir = context.filesDir.absolutePath,
                tmpDir = context.cacheDir.absolutePath
            )
            if (code != 0) {
                return@withContext Result.failure(
                    IllegalStateException("JVM creation failed (${NativeBridge.lastError()})")
                )
            }
            val version = NativeBridge.systemProperty("java.version") ?: "unknown"
            val vmVendor = NativeBridge.systemProperty("java.vm.name") ?: "unknown"
            val arch = NativeBridge.systemProperty("os.arch") ?: "unknown"
            NativeBridge.destroyVm()
            NativeBridge.closeLogPipe()
            Result.success("JVM booted in-process: Java $version, $vmVendor, os.arch=$arch")
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun deleteAll() {
        Files2.deleteRecursive(layout.root)
        layout.prepare()
        refresh()
    }

    fun describeLayout(): String =
        "JVM: ${javaHome()?.absolutePath ?: "none"}\n" +
            "LWJGL jars: ${layout.lwjglJars.absolutePath} (${layout.lwjglJarFiles().size})\n" +
            "LWJGL natives: ${layout.lwjglNatives.absolutePath} (${layout.nativeLibs().size})\n" +
            "Glue: ${layout.glueLibs.absolutePath} (${layout.glueLibFiles().size} libs)\n" +
            "Renderer: ${layout.rendererDir.absolutePath} (${layout.rendererLibFiles().size} libs)"

    fun totalSize(): String {
        fun size(file: File): Long = if (file.isDirectory) {
            file.listFiles()?.sumOf { size(it) } ?: 0L
        } else file.length()
        return Fmt.bytes(size(layout.root))
    }

    /** Copies the packaged JRE archive (assets/runtime/<id>-pojav.zip) to cache, if present. */
    fun hasBundledJvm(packageId: String): Boolean = runCatching {
        context.assets.open("runtime/${packageId}-pojav.zip").close()
        true
    }.getOrDefault(false)

    private fun copyBundledArchive(pkg: RuntimePackage): File? = runCatching {
        val target = File(context.cacheDir, "bundled/${pkg.id}-pojav.zip")
        if (target.exists() && target.length() > 1_000_000) return@runCatching target
        context.assets.open("runtime/${pkg.id}-pojav.zip").use { input ->
            target.parentFile?.mkdirs()
            target.outputStream().use { output -> input.copyTo(output) }
        }
        target.takeIf { it.length() > 1_000_000 }
    }.getOrNull()

    private fun preferredAbi(): String {
        val abis = Build.SUPPORTED_ABIS
        return when {
            abis.contains("arm64-v8a") -> "arm64"
            abis.contains("armeabi-v7a") -> "arm"
            abis.contains("x86_64") -> "x86_64"
            abis.contains("x86") -> "x86"
            else -> "arm64"
        }
    }
}
