package com.nexlauncher.core

import com.nexlauncher.data.LauncherSettings
import java.io.File

/**
 * Applies launcher settings to the instance's `options.txt`.
 *
 * This is the one place where launcher-side settings genuinely change the game: Minecraft reads
 * `options.txt` at startup, so writing the file before launch makes render distance, simulation
 * distance, the FPS cap, FOV, GUI scale, sensitivity, volumes, particles and graphics mode take
 * effect without needing a mod.
 *
 * Unknown keys written by the game (keybinds, resource packs, accessibility flags, ...) are
 * preserved in their original order; only the keys we own are replaced or appended.
 */
object MinecraftOptions {

    data class Result(
        val path: String,
        val written: Map<String, String>,
        val preservedKeys: Int
    )

    fun fileFor(gameDir: File): File = File(gameDir, "options.txt")

    /** Values we manage, already clamped to what Minecraft accepts. */
    fun valuesFor(settings: LauncherSettings): Map<String, String> = linkedMapOf(
        "renderDistance" to settings.renderDistance.coerceIn(2, 32).toString(),
        "simulationDistance" to settings.simulationDistance.coerceIn(2, 32).toString(),
        "maxFps" to settings.maxFps.coerceIn(10, 260).toString(),
        "fov" to settings.fov.coerceIn(30, 110).toDouble().toString(),
        "guiScale" to settings.guiScale.coerceIn(0, 4).toString(),
        "mouseSensitivity" to ((settings.mouseSensitivity.coerceIn(0.2f, 2.5f)) * 0.5f).toString(),
        "soundCategory_master" to (settings.masterVolume.coerceIn(0, 100) / 100f).toString(),
        "soundCategory_music" to (settings.musicVolume.coerceIn(0, 100) / 100f).toString(),
        "particles" to when (settings.particles) {
            "minimal", "decreased", "all" -> settings.particles
            else -> "all"
        },
        "graphics" to when (settings.graphicsPreset) {
            "performance", "fast" -> "fast"
            else -> "fancy"
        },
        "enableVsync" to settings.vsync.toString(),
        // Keep the game running when Android steals focus (notifications, split screen).
        "pauseOnLostFocus" to "false"
    )

    /**
     * Merges [settings] into [gameDir]/options.txt.
     *
     * @return the applied values and how many foreign keys were preserved.
     */
    fun write(gameDir: File, settings: LauncherSettings): Result {
        val file = fileFor(gameDir)
        gameDir.mkdirs()
        val existing = if (file.exists()) file.readLines() else emptyList()
        val targets = valuesFor(settings)
        val remaining = targets.toMutableMap()
        val output = mutableListOf<String>()
        var preserved = 0

        for (line in existing) {
            if (line.isBlank()) continue
            val key = line.substringBefore(':', "")
            if (key.isNotEmpty() && targets.containsKey(key)) {
                output.add("$key:${targets[key]}")
                remaining.remove(key)
            } else {
                output.add(line)
                preserved++
            }
        }
        remaining.forEach { (key, value) -> output.add("$key:$value") }

        val tmp = File(gameDir, "options.txt.tmp")
        tmp.writeText(output.joinToString("\n", postfix = "\n"))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
        return Result(file.absolutePath, targets, preserved)
    }

    /** Reads an existing options.txt into a key/value map (used for diagnostics/tests). */
    fun read(gameDir: File): Map<String, String> {
        val file = fileFor(gameDir)
        if (!file.exists()) return emptyMap()
        return file.readLines().mapNotNull { line ->
            val key = line.substringBefore(':', "")
            if (key.isEmpty() || !line.contains(':')) null else key to line.substringAfter(':')
        }.toMap()
    }
}
