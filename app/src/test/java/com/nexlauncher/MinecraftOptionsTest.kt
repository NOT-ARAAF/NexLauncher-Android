package com.nexlauncher

import com.nexlauncher.core.MinecraftOptions
import com.nexlauncher.data.LauncherSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MinecraftOptionsTest {

    private fun gameDir(): File = File.createTempFile("nex-options", "").let {
        it.delete()
        it.mkdirs()
        it
    }

    @Test
    fun writesSettingsIntoNewOptionsFile() {
        val dir = gameDir()
        val settings = LauncherSettings(
            renderDistance = 6,
            simulationDistance = 4,
            maxFps = 45,
            fov = 85,
            guiScale = 2,
            mouseSensitivity = 1.0f,
            masterVolume = 50,
            musicVolume = 0,
            particles = "minimal",
            graphicsPreset = "performance",
            vsync = true
        )
        val result = MinecraftOptions.write(dir, settings)
        assertTrue(File(result.path).exists())
        val read = MinecraftOptions.read(dir)
        assertEquals("6", read["renderDistance"])
        assertEquals("4", read["simulationDistance"])
        assertEquals("45", read["maxFps"])
        assertEquals("85.0", read["fov"])
        assertEquals("2", read["guiScale"])
        assertEquals("0.5", read["mouseSensitivity"])
        assertEquals("0.5", read["soundCategory_master"])
        assertEquals("0.0", read["soundCategory_music"])
        assertEquals("minimal", read["particles"])
        assertEquals("fast", read["graphics"])
        assertEquals("true", read["enableVsync"])
        assertEquals("false", read["pauseOnLostFocus"])
    }

    @Test
    fun preservesKeybindsAndUnknownKeys() {
        val dir = gameDir()
        File(dir, "options.txt").writeText(
            """
            version:3955
            key_key.jump:57
            resourcePacks:["vanilla"]
            renderDistance:12
            lang:en_us
            """.trimIndent()
        )
        MinecraftOptions.write(dir, LauncherSettings(renderDistance = 8))
        val text = File(dir, "options.txt").readText()
        assertTrue(text.contains("key_key.jump:57"))
        assertTrue(text.contains("resourcePacks:[\"vanilla\"]"))
        assertTrue(text.contains("lang:en_us"))
        assertTrue(text.contains("version:3955"))
        assertTrue(text.contains("renderDistance:8"))
        // The old render distance must be replaced, not duplicated.
        assertEquals(1, Regex("(?m)^renderDistance:").findAll(text).count())
    }

    @Test
    fun clampsOutOfRangeValues() {
        val dir = gameDir()
        MinecraftOptions.write(
            dir,
            LauncherSettings(
                renderDistance = 500,
                simulationDistance = -3,
                maxFps = 9999,
                fov = 10,
                guiScale = 99,
                masterVolume = 500,
                particles = "bogus"
            )
        )
        val read = MinecraftOptions.read(dir)
        assertEquals("32", read["renderDistance"])
        assertEquals("2", read["simulationDistance"])
        assertEquals("260", read["maxFps"])
        assertEquals("30.0", read["fov"])
        assertEquals("4", read["guiScale"])
        assertEquals("1.0", read["soundCategory_master"])
        assertEquals("all", read["particles"])
    }

    @Test
    fun isIdempotent() {
        val dir = gameDir()
        val settings = LauncherSettings(renderDistance = 10, maxFps = 90)
        MinecraftOptions.write(dir, settings)
        val first = File(dir, "options.txt").readText()
        MinecraftOptions.write(dir, settings)
        assertEquals(first, File(dir, "options.txt").readText())
    }
}
