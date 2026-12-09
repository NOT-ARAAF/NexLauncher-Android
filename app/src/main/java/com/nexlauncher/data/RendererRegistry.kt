package com.nexlauncher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Rendering backends are only offered as selectable when their native libraries are
 * actually present in the installed app/instance. NexLauncher does not bundle a native
 * GL bridge, so on a stock build every backend is reported as unavailable together with
 * the reason. This is deliberate: no fake "available" renderers.
 */
class RendererRegistry(
    private val context: Context,
    private val paths: MinecraftPaths,
    private val gameRuntime: GameRuntimeManager? = null
) {
    private val _renderers = MutableStateFlow<List<RendererInfo>>(emptyList())
    val renderers: StateFlow<List<RendererInfo>> = _renderers

    init {
        refresh()
    }

    fun refresh() {
        _renderers.value = detect()
    }

    fun available(): List<RendererInfo> = _renderers.value.filter { it.available }

    fun byId(id: String): RendererInfo? = _renderers.value.firstOrNull { it.id == id }

    private fun detect(): List<RendererInfo> {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val instanceNativeJars = runCatching {
            paths.instances.listFiles()?.flatMap { dir ->
                File(dir, "natives").listFiles()?.toList() ?: emptyList()
            } ?: emptyList()
        }.getOrDefault(emptyList())
        // Renderer/glue libraries supplied through the game runtime pack also count.
        val packLibs = runCatching {
            (gameRuntime?.layout?.rendererLibFiles().orEmpty() + gameRuntime?.layout?.glueLibFiles().orEmpty())
        }.getOrDefault(emptyList())

        fun nativePresent(vararg names: String): Boolean =
            names.any { name ->
                File(nativeDir, name).exists() || instanceNativeJars.any { it.name == name } ||
                    packLibs.any { it.name == name }
            }

        val gl4es = nativePresent("libgl4es_114.so", "libgl4es_115.so", "libgl4es.so")
        val lwjgl = nativePresent("liblwjgl3.so", "liblwjgl.so") ||
            gameRuntime?.layout?.nativeLibs()?.any { it.name.contains("lwjgl") } == true
        val glfwGlue = gameRuntime?.layout?.glueLibFiles()?.any { it.name.contains("glfw") } == true
        val mesa = nativePresent("libOSMesa_8.so", "libOSMesa_81.so", "libglx.so")
        val zink = (mesa && nativePresent("libvulkan.so")) || nativePresent("libzink.so")
        val virgl = nativePresent("libvirglrenderer.so", "libvirgl_test_server.so")

        return listOf(
            RendererInfo(
                id = "auto",
                name = "Automatic",
                description = "Let the launcher pick the best available backend.",
                available = (gl4es || zink || virgl) && glfwGlue,
                detail = when {
                    (gl4es || zink || virgl) && glfwGlue -> "Uses the first available native backend."
                    (gl4es || zink || virgl) && !glfwGlue ->
                        "A renderer library was found, but the GLFW/EGL glue is missing."
                    else -> "No renderer native library is installed (Settings > Game runtime)."
                }
            ),
            RendererInfo(
                id = "gles",
                name = "System GLES",
                description = "Minecraft GL commands mapped to Android's GLES driver.",
                available = gl4es && lwjgl && glfwGlue,
                detail = when {
                    gl4es && lwjgl && glfwGlue -> "GL4ES, LWJGL Android and the GLFW glue are present."
                    else -> "Needs GL4ES + LWJGL Android natives + GLFW/EGL glue."
                }
            ),
            RendererInfo(
                id = "gl4es",
                name = "GL4ES",
                description = "OpenGL 1.x/2.x compatibility layer on top of GLES.",
                available = gl4es,
                detail = if (gl4es) "libgl4es found in the installed native libraries." else
                    "Not integrated: libgl4es_114.so is not part of this APK."
            ),
            RendererInfo(
                id = "zink",
                name = "Zink (Mesa / Vulkan)",
                description = "OpenGL over Vulkan through Mesa's Zink driver.",
                available = zink,
                detail = if (zink) "Mesa + Vulkan libraries detected." else
                    "Not integrated: Mesa/Zink native libraries are not part of this APK."
            ),
            RendererInfo(
                id = "virgl",
                name = "VirGL",
                description = "Virtual GPU rendering through virglrenderer.",
                available = virgl,
                detail = if (virgl) "virglrenderer detected." else
                    "Not integrated: virglrenderer is not part of this APK."
            )
        )
    }
}
