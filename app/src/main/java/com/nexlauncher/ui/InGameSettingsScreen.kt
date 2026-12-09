package com.nexlauncher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexlauncher.core.MinecraftOptions
import com.nexlauncher.core.Nex
import com.nexlauncher.ui.theme.NexColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Game-side settings for one instance.
 *
 * These are the values the launcher seeds into the instance's `options.txt` before launching:
 * Minecraft owns them, and the in-game Options screen remains the authoritative place to change
 * them (values edited in game survive, because only the keys listed here are rewritten).
 * Launcher-only preferences live in Settings instead.
 */
@Composable
fun InGameSettingsScreen(instanceId: String, onBack: () -> Unit) {
    val settings by Nex.settings.settings.collectAsState()
    val instance = Nex.instances.get(instanceId)
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }

    fun update(transform: (com.nexlauncher.data.LauncherSettings) -> com.nexlauncher.data.LauncherSettings) =
        Nex.settings.update(transform)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "In-game",
                title = "Game settings",
                subtitle = instance?.let { "${it.name} · ${it.mcVersion}" } ?: "This instance",
                trailing = { CircleIconButton(Icons.Default.ArrowBack, "Back", onClick = onBack) }
            )
        }

        item {
            InlineNotice(
                "These values are written to options.txt, which Minecraft reads at startup. Anything you " +
                    "change inside the game's own Options menu stays in effect for the keys this launcher " +
                    "does not manage.",
                tint = NexColors.Blue,
                icon = Icons.Default.Info
            )
        }

        item { SectionTitle("Video") }
        item {
            NexCard {
                SliderRow(
                    label = "Field of view",
                    value = settings.fov.toFloat(),
                    valueText = "${settings.fov}°",
                    range = 30f..110f,
                    steps = 15
                ) { value -> update { it.copy(fov = value.toInt()) } }
                SliderRow(
                    label = "Render distance",
                    value = settings.renderDistance.toFloat(),
                    valueText = "${settings.renderDistance} chunks",
                    range = 2f..32f,
                    steps = 29
                ) { value -> update { it.copy(renderDistance = value.toInt()) } }
                SliderRow(
                    label = "Simulation distance",
                    value = settings.simulationDistance.toFloat(),
                    valueText = "${settings.simulationDistance} chunks",
                    range = 2f..32f,
                    steps = 29
                ) { value -> update { it.copy(simulationDistance = value.toInt()) } }
                SliderRow(
                    label = "FPS limit",
                    value = settings.maxFps.toFloat(),
                    valueText = "${settings.maxFps} FPS",
                    range = 30f..240f,
                    steps = 13
                ) { value -> update { it.copy(maxFps = value.toInt()) } }
                ToggleRow("VSync", settings.vsync) { value -> update { it.copy(vsync = value) } }
                SliderRow(
                    label = "Resolution scale",
                    value = settings.resolutionScale,
                    valueText = "${(settings.resolutionScale * 100).toInt()}%",
                    range = 0.5f..1f,
                    steps = 9
                ) { value -> update { it.copy(resolutionScale = value) } }
                Spacer(Modifier.height(6.dp))
                Text("GUI scale", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Auto", 1 to "1", 2 to "2", 3 to "3", 4 to "4").forEach { (value, label) ->
                        SelectPill(label, settings.guiScale == value) { update { it.copy(guiScale = value) } }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Particles", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("all" to "All", "decreased" to "Less", "minimal" to "Minimal").forEach { (value, label) ->
                        SelectPill(label, settings.particles == value) { update { it.copy(particles = value) } }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Graphics", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("balanced" to "Fancy", "performance" to "Fast").forEach { (value, label) ->
                        SelectPill(label, settings.graphicsPreset == value) { update { it.copy(graphicsPreset = value) } }
                    }
                }
            }
        }

        item { SectionTitle("Audio") }
        item {
            NexCard {
                SliderRow(
                    label = "Master volume",
                    value = settings.masterVolume.toFloat(),
                    valueText = "${settings.masterVolume}%",
                    range = 0f..100f,
                    steps = 9
                ) { value -> update { it.copy(masterVolume = value.toInt()) } }
                SliderRow(
                    label = "Music volume",
                    value = settings.musicVolume.toFloat(),
                    valueText = "${settings.musicVolume}%",
                    range = 0f..100f,
                    steps = 9
                ) { value -> update { it.copy(musicVolume = value.toInt()) } }
            }
        }

        item { SectionTitle("Controls") }
        item {
            NexCard {
                ToggleRow("Touchscreen controls", settings.touchControls) { value -> update { it.copy(touchControls = value) } }
                ToggleRow("Virtual mouse", settings.virtualMouse) { value -> update { it.copy(virtualMouse = value) } }
                ToggleRow("Controller support", settings.controllerSupport) { value -> update { it.copy(controllerSupport = value) } }
                SliderRow(
                    label = "Mouse sensitivity",
                    value = settings.mouseSensitivity,
                    valueText = "${(settings.mouseSensitivity * 100).toInt()}%",
                    range = 0.2f..2.5f,
                    steps = 22
                ) { value -> update { it.copy(mouseSensitivity = value) } }
            }
        }

        item { SectionTitle("Apply") }
        item {
            NexCard {
                Text(
                    "The launcher writes these values every time this instance starts. You can also write " +
                        "them now, without launching.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostAction(
                        text = "Write options.txt",
                        onClick = {
                            val current = Nex.settings.current()
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        MinecraftOptions.write(Nex.paths.instanceDir(instanceId), current)
                                    }
                                }
                                status = result.fold(
                                    { "Wrote ${it.written.size} keys to ${it.path} (${it.preservedKeys} existing kept)" },
                                    { it.message ?: "Could not write options.txt" }
                                )
                            }
                        }
                    )
                }
                if (status != null) {
                    Spacer(Modifier.height(10.dp))
                    InlineNotice(status!!, tint = NexColors.Emerald)
                }
            }
        }
    }
}
