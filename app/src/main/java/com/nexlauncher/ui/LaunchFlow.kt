package com.nexlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexlauncher.core.Nex
import com.nexlauncher.data.Account
import com.nexlauncher.data.Instance
import com.nexlauncher.data.JavaLauncher
import com.nexlauncher.data.LaunchPlan
import com.nexlauncher.ui.theme.NexColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

sealed interface LaunchDialogState {
    data class Working(val text: String) : LaunchDialogState
    data class Missing(
        val title: String,
        val items: List<String>,
        val notes: List<String>,
        val plan: LaunchPlan,
        val instance: Instance
    ) : LaunchDialogState

    data class Logs(val session: JavaLauncher.Session) : LaunchDialogState
    data class Message(val text: String, val isError: Boolean = false) : LaunchDialogState
}

/** Drives install -> preflight -> process launch and exposes the result to the UI. */
class LaunchBridge(private val scope: CoroutineScope) {

    var dialog by mutableStateOf<LaunchDialogState?>(null)
    var busy by mutableStateOf(false)
        private set

    fun dismiss() {
        dialog = null
    }

    fun start(instance: Instance, account: Account?, installFirst: Boolean = false) {
        scope.launch {
            busy = true
            try {
                dialog = LaunchDialogState.Working("Preparing ${instance.name}")
                if (installFirst) {
                    val result = Nex.minecraft.install(instance) { step ->
                        dialog = LaunchDialogState.Working(step)
                    }
                    if (!result.success) {
                        dialog = LaunchDialogState.Message(result.message, isError = true)
                        return@launch
                    }
                    Nex.instances.update(instance.copy(installed = true, status = "Ready"))
                }
                // The runtime is part of the launcher, not a manual step: fetch Java and LWJGL
                // if this device does not have them yet, then continue to the preflight.
                dialog = LaunchDialogState.Working("Checking the Android runtime")
                val detail = runCatching { Nex.minecraft.detailForInstance(instance) }.getOrNull()
                val javaMajor = detail?.javaVersion?.majorVersion ?: 17
                val runtime = Nex.gameRuntime.prepareForLaunch(javaMajor) { step ->
                    dialog = LaunchDialogState.Working(step)
                }
                if (runtime.isFailure) {
                    dialog = LaunchDialogState.Message(
                        "Could not prepare the game runtime: " +
                            (runtime.exceptionOrNull()?.message ?: "download failed") +
                            "\n\nOpen Setup to retry. Nothing was removed from your device.",
                        isError = true
                    )
                    return@launch
                }
                val resolvedAccount = account?.let { current ->
                    Nex.accounts.ensureValidToken(current).getOrNull() ?: current
                }
                val plan = Nex.planner.plan(instance, resolvedAccount).getOrElse { error ->
                    dialog = LaunchDialogState.Message(
                        "Could not build a launch plan: ${error.message ?: error.javaClass.simpleName}",
                        isError = true
                    )
                    return@launch
                }
                if (!plan.canLaunch) {
                    dialog = LaunchDialogState.Missing(
                        title = "Minecraft ${instance.mcVersion} is not ready",
                        items = plan.missing,
                        notes = plan.notes,
                        plan = plan,
                        instance = instance
                    )
                    return@launch
                }
                Nex.instances.markPlayed(instance.id)
                dialog = LaunchDialogState.Logs(
                    JavaLauncher.Session(running = true, instanceId = instance.id)
                )
                val session = Nex.launcher.launch(plan)
                dialog = LaunchDialogState.Logs(session)
            } catch (t: Throwable) {
                dialog = LaunchDialogState.Message(
                    t.message ?: t.javaClass.simpleName,
                    isError = true
                )
            } finally {
                busy = false
            }
        }
    }

    fun installOnly(instance: Instance) {
        scope.launch {
            busy = true
            dialog = LaunchDialogState.Working("Installing ${instance.name}")
            try {
                val result = Nex.minecraft.install(instance) { step ->
                    dialog = LaunchDialogState.Working(step)
                }
                if (result.success) {
                    Nex.instances.update(instance.copy(installed = true, status = "Ready"))
                }
                dialog = LaunchDialogState.Message(result.message, isError = !result.success)
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun LaunchDialogHost(bridge: LaunchBridge) {
    val state = bridge.dialog ?: return
    when (state) {
        is LaunchDialogState.Working -> AlertDialog(
            onDismissRequest = { },
            title = { Text("Working") },
            text = {
                Column {
                    Text(state.text)
                    Spacer(Modifier.height(8.dp))
                    ProgressBar(progress = progressFor(state.text), label = "Preparing files")
                }
            },
            confirmButton = {
                TextButton(onClick = { bridge.dismiss() }) { Text("Hide") }
            }
        )

        is LaunchDialogState.Missing -> AlertDialog(
            onDismissRequest = { bridge.dismiss() },
            title = { Text(state.title) },
            text = {
                Column(modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    Text("These checks failed:", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    state.items.forEach { item ->
                        Text("- $item", style = MaterialTheme.typography.bodySmall, color = NexColors.Amber)
                    }
                    if (state.notes.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Notes", style = MaterialTheme.typography.labelLarge)
                        state.notes.forEach { note ->
                            Text("- $note", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    bridge.dismiss()
                    bridge.installOnly(state.instance)
                }) { Text("Install / repair now") }
            },
            dismissButton = {
                TextButton(onClick = { bridge.dismiss() }) { Text("Close") }
            }
        )

        is LaunchDialogState.Logs -> AlertDialog(
            onDismissRequest = { bridge.dismiss() },
            title = {
                Text(
                    when {
                        state.session.running -> "Launching Minecraft"
                        state.session.exitCode == 0 -> "Minecraft exited normally"
                        else -> "Launch output"
                    }
                )
            },
            text = {
                Column {
                    if (state.session.error != null) {
                        Text(state.session.error, color = NexColors.Red, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(8.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        val lines = state.session.lines.takeLast(120)
                        if (lines.isEmpty()) {
                            Text(
                                "Waiting for output...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            lines.forEach { line ->
                                Text(
                                    line,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (state.session.logPath.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Full log: ${state.session.logPath}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    bridge.dismiss()
                    Nex.launcher.clear()
                }) { Text("Close") }
            }
        )

        is LaunchDialogState.Message -> AlertDialog(
            onDismissRequest = { bridge.dismiss() },
            title = { Text(if (state.isError) "Something went wrong" else "Done") },
            text = { Text(state.text) },
            confirmButton = { TextButton(onClick = { bridge.dismiss() }) { Text("OK") } }
        )
    }
}

private fun progressFor(step: String): Float = when {
    step.contains("complete", true) -> 1f
    step.contains("Extract", true) -> 0.98f
    step.contains("Downloading", true) -> 0.6f
    step.startsWith("Queued", true) -> 0.3f
    else -> 0.15f
}
