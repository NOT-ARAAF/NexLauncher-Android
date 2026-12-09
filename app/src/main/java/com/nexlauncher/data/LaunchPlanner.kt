package com.nexlauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.concurrent.thread

enum class LaunchMode { SUBPROCESS, IN_PROCESS }

data class LaunchPlan(
    val instanceId: String,
    val mcVersion: String,
    val launchMode: LaunchMode,
    val runtime: JavaRuntime?,
    val javaHome: String?,
    val mainClass: String,
    val classpath: List<String>,
    val jvmArgs: List<String>,
    val gameArgs: List<String>,
    val missing: List<String>,
    val notes: List<String>,
    val workDir: String,
    val nativesDir: String,
    val requiredJava: Int
) {
    val canLaunch: Boolean
        get() = missing.isEmpty() && (launchMode == LaunchMode.IN_PROCESS || runtime != null)

    fun command(): List<String> {
        val java = runtime?.let { File(it.path, "bin/java").absolutePath } ?: "java"
        return listOf(java) + jvmArgs + listOf(mainClass) + gameArgs
    }
}

/**
 * Resolves everything Minecraft needs to start: classpath, natives, JVM arguments,
 * game arguments and account substitution.
 *
 * Two launch modes are modelled:
 *  - [LaunchMode.SUBPROCESS]: an imported Android runtime is executed with ProcessBuilder
 *    (works only where the OS still permits exec from app storage).
 *  - [LaunchMode.IN_PROCESS]: the bundled JNI bridge boots libjvm.so inside the app process
 *    (the only viable route on modern Android). Enabled when a validated JVM pack and the
 *    native bridge are present.
 *
 * Anything missing is reported in [LaunchPlan.missing] - the planner never fakes readiness.
 */
class LaunchPlanner(
    private val paths: MinecraftPaths,
    private val repository: MinecraftRepository,
    private val settings: SettingsStore,
    private val javaManager: JavaManager,
    private val gameRuntime: GameRuntimeManager
) {
    suspend fun plan(instance: Instance, account: Account?): Result<LaunchPlan> = withContext(Dispatchers.IO) {
        runCatching {
            val detail = repository.detailForInstance(instance)
            val config = settings.current()
            val requiredJava = detail.javaVersion?.majorVersion?.takeIf { it > 0 }
                ?: javaManager.requirementFor(instance.mcVersion)
            val runtime = javaManager.select(requiredJava, config.javaRuntimeId)
            val pack = gameRuntime.currentStatus()
            val bridgeReady = NativeBridge.isAvailable
            val inProcess = bridgeReady && pack.jvmReady
            val missing = mutableListOf<String>()
            val notes = mutableListOf<String>()

            val clientJar = paths.versionJar(instance.mcVersion)
            if (!clientJar.exists()) missing.add("Minecraft ${instance.mcVersion} client jar (install the version)")

            val classpath = mutableListOf<String>()
            if (inProcess) {
                gameRuntime.layout.lwjglJarFiles().forEach { classpath.add(it.absolutePath) }
                gameRuntime.layout.glueJarFiles().forEach { classpath.add(it.absolutePath) }
            }
            if (clientJar.exists()) classpath.add(clientJar.absolutePath)

            val allowedLibraries = detail.libraries.filter { repository.rulesAllow(it.rules) }
            var missingLibraries = 0
            for (library in allowedLibraries) {
                val artifact = library.downloads?.artifact ?: continue
                if (artifact.url.isBlank()) continue
                // The Android LWJGL build replaces the desktop LWJGL artifacts.
                if (inProcess && library.name.startsWith("org.lwjgl")) continue
                val file = File(paths.libraries, repository.mavenPath(library.name))
                if (file.exists()) classpath.add(file.absolutePath) else missingLibraries++
            }
            if (missingLibraries > 0) missing.add("$missingLibraries library file(s) - run Repair")

            val assetIndexName = detail.assetIndex?.id ?: detail.assets
            val assetIndexFile = File(paths.assetsIndexes(), "$assetIndexName.json")
            if (!assetIndexFile.exists()) missing.add("Asset index $assetIndexName (reinstall the version)")

            // Native library search path: instance natives + runtime pack natives.
            val nativeDirs = mutableListOf(paths.nativesDir(instance.id).absolutePath)
            if (inProcess) {
                nativeDirs.add(gameRuntime.layout.lwjglNatives.absolutePath)
                nativeDirs.add(gameRuntime.layout.glueLibs.absolutePath)
                nativeDirs.add(gameRuntime.layout.rendererDir.absolutePath)
            }
            val javaLibraryPath = nativeDirs.joinToString(File.pathSeparator)

            if (inProcess) {
                if (!pack.lwjglReady) missing.add("LWJGL for Android (download in Settings > Game runtime)")
                if (!pack.glueReady) {
                    missing.add(
                        "GLFW/EGL glue pack (Android window + surface bridge). Without it Minecraft " +
                            "starts but cannot create a window."
                    )
                }
                if (!pack.rendererReady) missing.add("Renderer native library (GL4ES/Zink/VirGL)")
                if (!bridgeReady) notes.add("Native bridge unavailable: ${NativeBridge.unavailableReason()}")
            } else {
                if (runtime == null) {
                    missing.add(
                        "Android Java runtime: download one in Settings > Game runtime (in-process JVM), " +
                            "or import a JRE zip for the legacy subprocess mode"
                    )
                }
                if (!bridgeReady) {
                    notes.add(
                        "Native bridge library is not packaged for this ABI (${NativeBridge.unavailableReason()})"
                    )
                }
            }

            if (account == null) missing.add("Signed-in account")

            val gameDir = paths.instanceDir(instance.id)

            // Apply launcher settings to the instance's options.txt so Minecraft itself uses
            // these values (render distance, FPS cap, FOV, volumes, ...).
            val optionsResult = runCatching {
                com.nexlauncher.core.MinecraftOptions.write(gameDir, config)
            }.getOrNull()
            optionsResult?.let {
                notes.add(
                    "options.txt updated: render ${config.renderDistance}, simulation " +
                        "${config.simulationDistance}, FPS cap ${config.maxFps}, FOV ${config.fov} " +
                        "(${it.preservedKeys} existing settings kept)"
                )
            }
            val substitutions = buildMap {
                put("auth_player_name", account?.username ?: "Player")
                put("version_name", instance.id)
                put("game_directory", gameDir.absolutePath)
                put("assets_root", paths.assets.absolutePath)
                put("assets_index_name", assetIndexName)
                put("auth_uuid", account?.uuid?.replace("-", "") ?: "0")
                put("auth_access_token", account?.accessToken ?: "0")
                put("user_type", if (account?.isMicrosoft == true) "msa" else "legacy")
                put("version_type", instance.loader.label)
                put("natives_directory", paths.nativesDir(instance.id).absolutePath)
                put("launcher_name", "NexLauncher")
                put("launcher_version", "1.0.0")
                put("classpath", classpath.joinToString(File.pathSeparator))
                put("classpath_separator", File.pathSeparator)
                put("library_directory", paths.libraries.absolutePath)
                put("auth_xuid", account?.xuid ?: "0")
                put("clientid", "")
                put("resolution_width", "1280")
                put("resolution_height", "720")
            }

            val jvmArgs = mutableListOf<String>()
            val ram = (instance.ramMb.takeIf { it > 0 } ?: config.ramMb).coerceIn(512, 8192)
            jvmArgs.add("-Xmx${ram}M")
            jvmArgs.add("-Xms${(ram / 2).coerceAtLeast(512)}M")
            jvmArgs.add("-Dfile.encoding=UTF-8")
            jvmArgs.add("-Dminecraft.launcher.brand=NexLauncher")
            jvmArgs.add("-Dminecraft.launcher.version=1.0.0")
            jvmArgs.add("-Djava.library.path=$javaLibraryPath")
            jvmArgs.add("-Dorg.lwjgl.librarypath=$javaLibraryPath")

            val profileJvm = collectArguments(detail.arguments?.jvm ?: emptyList(), substitutions)
            val cleanedProfileJvm = stripClasspathArguments(profileJvm)
            jvmArgs.addAll(cleanedProfileJvm)
            if (!inProcess && !cleanedProfileJvm.contains("-cp") && !cleanedProfileJvm.contains("-classpath")) {
                jvmArgs.add("-cp")
                jvmArgs.add(classpath.joinToString(File.pathSeparator))
            }
            if (config.jvmArgs.isNotBlank()) {
                jvmArgs.addAll(
                    config.jvmArgs.split(' ').filter { it.isNotBlank() }.map { substitute(it, substitutions) }
                )
            }

            val gameArgs = if (!detail.arguments?.game.isNullOrEmpty()) {
                collectArguments(detail.arguments?.game ?: emptyList(), substitutions)
            } else {
                val legacy = detail.minecraftArguments
                    ?: "--username \${auth_player_name} --version \${version_name} " +
                    "--gameDir \${game_directory} --assetsDir \${assets_root} " +
                    "--assetIndex \${assets_index_name} --uuid \${auth_uuid} " +
                    "--accessToken \${auth_access_token} --userType \${user_type} " +
                    "--versionType \${version_type}"
                legacy.split(' ').filter { it.isNotBlank() }.map { substitute(it, substitutions) }
            }

            if (inProcess && pack.rendererReady && !pack.glueReady) {
                notes.add(
                    "Renderer libraries were found but the GLFW/EGL glue that binds them to ANativeWindow " +
                        "is still missing."
                )
            }
            if (instance.loader == LoaderType.FORGE || instance.loader == LoaderType.NEOFORGE) {
                notes.add("${instance.loader.label} installers must have run their processors before launch.")
            }
            if (inProcess) {
                notes.add(
                    "In-process launch via libnexlauncher_jni: Java ${pack.jvmVersion}, " +
                        "${pack.lwjglJars} LWJGL jars, ${pack.lwjglNatives} natives, " +
                        "glue ${if (pack.glueReady) "present" else "missing"}."
                )
            }

            LaunchPlan(
                instanceId = instance.id,
                mcVersion = instance.mcVersion,
                launchMode = if (inProcess) LaunchMode.IN_PROCESS else LaunchMode.SUBPROCESS,
                runtime = runtime,
                javaHome = if (inProcess) gameRuntime.javaHome()?.absolutePath else runtime?.path,
                mainClass = detail.mainClass.ifBlank { "net.minecraft.client.main.Main" },
                classpath = classpath,
                jvmArgs = jvmArgs,
                gameArgs = gameArgs,
                missing = missing,
                notes = notes,
                workDir = gameDir.absolutePath,
                nativesDir = paths.nativesDir(instance.id).absolutePath,
                requiredJava = requiredJava
            )
        }
    }

    private fun collectArguments(elements: List<JsonElement>, substitutions: Map<String, String>): List<String> {
        val out = mutableListOf<String>()
        for (element in elements) {
            when (element) {
                is JsonPrimitive -> out.add(substitute(element.content, substitutions))
                is JsonObject -> {
                    if (!rulesPass(element)) continue
                    val value = element["value"] ?: continue
                    when (value) {
                        is JsonArray -> value.forEach {
                            runCatching { out.add(substitute(it.jsonPrimitive.content, substitutions)) }
                        }
                        is JsonPrimitive -> out.add(substitute(value.content, substitutions))
                        else -> Unit
                    }
                }
                else -> Unit
            }
        }
        return out
    }

    /** Removes `-cp X` / `-classpath X` because the bridge passes the classpath separately. */
    private fun stripClasspathArguments(args: List<String>): List<String> {
        val out = mutableListOf<String>()
        var index = 0
        while (index < args.size) {
            val arg = args[index]
            if (arg == "-cp" || arg == "-classpath") {
                index += 2
                continue
            }
            if (arg.startsWith("-cp=") || arg.startsWith("-classpath=")) {
                index++
                continue
            }
            out.add(arg)
            index++
        }
        return out
    }

    private fun rulesPass(element: JsonObject): Boolean {
        val rules = element["rules"]?.jsonArray ?: return true
        var allowed = false
        for (rule in rules) {
            val obj = rule.jsonObject
            val action = obj["action"]?.jsonPrimitive?.content ?: continue
            val os = obj["os"]?.jsonObject
            var matches = true
            if (os != null) {
                val name = os["name"]?.jsonPrimitive?.content
                val arch = os["arch"]?.jsonPrimitive?.content
                if (name != null && !name.equals("linux", true)) matches = false
                if (arch != null && !(arch.equals("aarch64", true) || arch.equals("arm64", true))) matches = false
            }
            if (obj["features"]?.jsonObject != null) matches = false
            if (matches) allowed = action == "allow"
        }
        return allowed
    }

    private fun substitute(value: String, substitutions: Map<String, String>): String {
        var result = value
        for ((key, replacement) in substitutions) {
            result = result.replace("\${$key}", replacement)
        }
        return result
    }
}

/**
 * Runs a prepared plan. In-process mode boots the JVM through [NativeBridge]; subprocess
 * mode executes the imported runtime and streams both stdout and stderr.
 */
class JavaLauncher(
    private val paths: MinecraftPaths,
    private val gameRuntime: GameRuntimeManager
) {
    data class Session(
        val running: Boolean = false,
        val exitCode: Int? = null,
        val lines: List<String> = emptyList(),
        val error: String? = null,
        val instanceId: String = "",
        val logPath: String = "",
        val mode: String = ""
    )

    private val _session = kotlinx.coroutines.flow.MutableStateFlow<Session?>(null)
    val session: kotlinx.coroutines.flow.StateFlow<Session?> = _session

    fun setMessage(message: String) {
        _session.value = Session(lines = listOf(message), error = message)
    }

    suspend fun launch(plan: LaunchPlan, instanceName: String = ""): Session {
        return if (plan.launchMode == LaunchMode.IN_PROCESS) launchInProcess(plan, instanceName)
        else launchSubprocess(plan, instanceName)
    }

    // ------------------------------------------------------------ in-process JVM

    private fun launchInProcess(plan: LaunchPlan, instanceName: String): Session {
        if (!NativeBridge.isAvailable) {
            return Session(error = "Native bridge unavailable: ${NativeBridge.unavailableReason()}")
        }
        val home = plan.javaHome ?: return Session(error = "No JVM pack selected")
        if (!File(home, "lib/server/libjvm.so").exists()) {
            return Session(error = "JVM pack is incomplete: lib/server/libjvm.so missing in $home")
        }
        val logDir = File(plan.workDir, "logs").apply { mkdirs() }
        val logFile = File(logDir, "nexlauncher-${System.currentTimeMillis()}.log")
        _session.value = Session(running = true, instanceId = plan.instanceId, mode = "in-process", logPath = logFile.absolutePath)
        logFile.appendText("# in-process launch of ${plan.mainClass}\n")

        val code = NativeBridge.createVm(
            javaHome = home,
            classpath = plan.classpath.joinToString(File.pathSeparator),
            jvmArgs = plan.jvmArgs.toTypedArray(),
            workingDir = plan.workDir,
            tmpDir = paths.root.absolutePath
        )
        if (code != 0) {
            val message = "JVM creation failed (${NativeBridge.lastError()})"
            logFile.appendText(message + "\n")
            return Session(error = message, exitCode = code, instanceId = plan.instanceId, mode = "in-process", logPath = logFile.absolutePath)
        }

        val collected = java.util.Collections.synchronizedList(mutableListOf<String>())
        fun publish(running: Boolean, exitCode: Int? = null, error: String? = null) {
            _session.value = Session(
                running = running,
                exitCode = exitCode,
                lines = synchronized(collected) { collected.toList() },
                error = error,
                instanceId = plan.instanceId,
                logPath = logFile.absolutePath,
                mode = "in-process"
            )
        }
        publish(true)

        NativeBridge.openLogStream()?.let { stream ->
            thread(name = "nex-jvm-log", isDaemon = true) {
                runCatching {
                    stream.bufferedReader().useLines { lines ->
                        lines.forEach { line ->
                            runCatching { logFile.appendText(line + "\n") }
                            synchronized(collected) {
                                collected.add(line)
                                if (collected.size > 400) collected.removeAt(0)
                            }
                            publish(true)
                        }
                    }
                }
            }
        }

        val result = NativeBridge.runMain(plan.mainClass, plan.gameArgs.toTypedArray())
        val error = if (result != 0) {
            NativeBridge.lastError().ifBlank { "Java main returned $result" }
        } else {
            null
        }
        if (result != 0) {
            logFile.appendText("ERROR: $error\n")
            NativeBridge.destroyVm()
            publish(false, result, error)
            return _session.value ?: Session(error = error)
        }
        // Minecraft keeps running after main() returns (game loop threads).
        publish(true, null, null)
        return _session.value ?: Session(running = true, mode = "in-process")
    }

    // -------------------------------------------------------------- subprocess

    private suspend fun launchSubprocess(plan: LaunchPlan, instanceName: String): Session {
        val runtime = plan.runtime ?: return Session(error = "No Java runtime selected", instanceId = plan.instanceId)
        val javaFile = File(runtime.path, "bin/java")
        if (!javaFile.exists()) {
            return Session(error = "Runtime binary missing: ${javaFile.absolutePath}", instanceId = plan.instanceId)
        }
        if (!javaFile.canExecute() && !javaFile.setExecutable(true)) {
            return Session(error = "Runtime binary is not executable", instanceId = plan.instanceId)
        }
        val logDir = File(plan.workDir, "logs").apply { mkdirs() }
        val logFile = File(logDir, "nexlauncher-${System.currentTimeMillis()}.log")
        _session.value = Session(running = true, instanceId = plan.instanceId, logPath = logFile.absolutePath, mode = "subprocess")
        return withContext(Dispatchers.IO) {
            try {
                val command = plan.command()
                logFile.appendText("# ${command.joinToString(" ")}\n")
                val process = ProcessBuilder(command)
                    .directory(File(plan.workDir))
                    .redirectErrorStream(true)
                    .start()
                val collected = mutableListOf<String>()
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        logFile.appendText(line + "\n")
                        synchronized(collected) {
                            collected.add(line)
                            if (collected.size > 250) collected.removeAt(0)
                        }
                        _session.value = Session(
                            running = true,
                            lines = synchronized(collected) { collected.toList() },
                            instanceId = plan.instanceId,
                            logPath = logFile.absolutePath,
                            mode = "subprocess"
                        )
                    }
                }
                val exit = process.waitFor()
                val result = Session(
                    running = false,
                    exitCode = exit,
                    lines = synchronized(collected) { collected.toList() },
                    error = if (exit != 0) "Minecraft exited with code $exit" else null,
                    instanceId = plan.instanceId,
                    logPath = logFile.absolutePath,
                    mode = "subprocess"
                )
                _session.value = result
                result
            } catch (t: Throwable) {
                val message = "Launch failed: ${t.message ?: t.javaClass.simpleName}"
                logFile.appendText(message + "\n")
                val result = Session(
                    error = message,
                    instanceId = plan.instanceId,
                    logPath = logFile.absolutePath,
                    mode = "subprocess"
                )
                _session.value = result
                result
            }
        }
    }

    /** Stops an in-process game (best effort). */
    fun stopInProcess() {
        runCatching { NativeBridge.destroyVm() }
        _session.value = _session.value?.copy(running = false)
    }

    fun clear() {
        _session.value = null
    }
}
