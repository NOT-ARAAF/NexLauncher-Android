package com.nexlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Nex
import com.nexlauncher.data.DownloadState
import com.nexlauncher.data.DownloadTask
import com.nexlauncher.ui.theme.NexColors

private val downloadTabs = listOf("Active", "History")

@Composable
fun DownloadsScreen() {
    val tasks by Nex.downloads.tasks.collectAsState()
    var tab by remember { mutableStateOf(0) }

    val inFlight = tasks.filter { !it.isTerminal }
    val finished = tasks.filter { it.isTerminal }.sortedByDescending { it.completedAt }
    val downloading = tasks.filter { it.state == DownloadState.DOWNLOADING }
    val queued = tasks.filter { it.state == DownloadState.QUEUED }
    val paused = tasks.filter { it.state == DownloadState.PAUSED }
    val failed = tasks.filter { it.state == DownloadState.FAILED || it.state == DownloadState.CANCELLED }
    val totalSpeed = downloading.sumOf { it.speed }
    val remaining = downloading.sumOf { (it.total - it.bytes).coerceAtLeast(0) }
    val shown = if (tab == 0) inFlight else finished

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Transfer centre",
                title = "Downloads",
                subtitle = "Resumable, hash-verified transfers from Mojang and loader servers",
                trailing = {
                    if (finished.isNotEmpty()) {
                        CircleIconButton(
                            icon = Icons.Default.Delete,
                            contentDescription = "Clear finished",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        ) { Nex.downloads.clearFinished() }
                    }
                }
            )
        }

        item {
            SummaryPanel(
                downloading = downloading.size,
                queued = queued.size,
                paused = paused.size,
                failed = failed.size,
                speed = totalSpeed,
                eta = if (totalSpeed > 0) remaining / totalSpeed else 0
            )
        }

        if (inFlight.isNotEmpty() || finished.isNotEmpty()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionPill("Pause all", NexColors.Amber) { Nex.downloads.pauseAll() }
                    ActionPill("Resume all", NexColors.Emerald) { Nex.downloads.resumeAll() }
                    if (failed.isNotEmpty()) {
                        ActionPill("Retry failed", NexColors.Blue) { Nex.downloads.retryAllFailed() }
                    }
                }
            }
        }

        item {
            SegmentedTabs(
                labels = listOf("Active (${inFlight.size})", "History (${finished.size})"),
                selectedIndex = tab,
                onSelect = { tab = it }
            )
        }

        if (shown.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.KeyboardArrowDown,
                    title = if (tab == 0) "Nothing downloading" else "No finished transfers",
                    subtitle = if (tab == 0) {
                        "Installs and repairs from the Versions screen appear here with live progress."
                    } else {
                        "Completed, failed and cancelled transfers are listed here for reference."
                    }
                )
            }
        }

        items(shown, key = { it.id }, contentType = { "task" }) { task ->
            DownloadCard(task)
        }
    }
}

@Composable
private fun SummaryPanel(
    downloading: Int,
    queued: Int,
    paused: Int,
    failed: Int,
    speed: Long,
    eta: Long
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.22f), NexColors.Card.copy(alpha = 0.95f))
                )
            )
            .padding(18.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        when {
                            downloading > 0 -> "Downloading $downloading file${if (downloading == 1) "" else "s"}"
                            queued > 0 -> "$queued queued"
                            paused > 0 -> "$paused paused"
                            else -> "All caught up"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        when {
                            downloading > 0 -> "${Fmt.speed(speed)}${if (eta > 0) "  -  ${Fmt.eta(eta)} left" else ""}"
                            failed > 0 -> "$failed transfer${if (failed == 1) "" else "s"} need attention"
                            else -> "Nothing is transferring right now"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Active", "$downloading", NexColors.Emerald, Modifier.weight(1f))
                StatTile("Queued", "$queued", NexColors.Blue, Modifier.weight(1f))
                StatTile("Failed", "$failed", if (failed > 0) NexColors.Red else NexColors.TextFaint, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ActionPill(text: String, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(13.dp))
            .background(accent.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp)
    ) {
        Text(text, color = accent, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun DownloadCard(task: DownloadTask) {
    val accent = when (task.state) {
        DownloadState.COMPLETED -> NexColors.Emerald
        DownloadState.FAILED, DownloadState.CANCELLED -> NexColors.Red
        DownloadState.PAUSED -> NexColors.Amber
        DownloadState.VERIFYING -> NexColors.Blue
        else -> MaterialTheme.colorScheme.primary
    }
    NexCard(contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(
                        task.kind.ifBlank { "File" },
                        task.subtitle
                    ).filter { it.isNotBlank() }.joinToString("  -  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusBadge(task.state.label(), accent)
        }
        if (!task.isTerminal) {
            Spacer(Modifier.height(10.dp))
            ProgressBar(
                progress = task.progress,
                detail = when (task.state) {
                    DownloadState.DOWNLOADING -> "${Fmt.speed(task.speed)}  -  ${(task.progress * 100).toInt()}%"
                    DownloadState.QUEUED -> "Waiting"
                    DownloadState.PAUSED -> "Paused at ${(task.progress * 100).toInt()}%"
                    DownloadState.VERIFYING -> "Verifying"
                    else -> "${(task.progress * 100).toInt()}%"
                },
                accent = accent
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "${Fmt.bytes(task.bytes)} / ${if (task.total > 0) Fmt.bytes(task.total) else "unknown size"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Spacer(Modifier.height(4.dp))
            Text(
                task.error ?: if (task.state == DownloadState.COMPLETED) {
                    "${Fmt.bytes(task.bytes)} - ${task.completedAt.takeIf { it > 0 }?.let { Fmt.relative(it) } ?: "done"}"
                } else {
                    task.state.label()
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (task.state == DownloadState.COMPLETED) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            when (task.state) {
                DownloadState.DOWNLOADING, DownloadState.QUEUED ->
                    ActionPill("Pause", NexColors.Amber) { Nex.downloads.pause(task.id) }
                DownloadState.PAUSED ->
                    ActionPill("Resume", NexColors.Emerald) { Nex.downloads.resume(task.id) }
                DownloadState.FAILED, DownloadState.CANCELLED ->
                    ActionPill("Retry", NexColors.Blue) { Nex.downloads.retry(task.id) }
                DownloadState.COMPLETED -> Unit
                else -> Unit
            }
            if (!task.isTerminal) {
                ActionPill("Cancel", NexColors.Red) { Nex.downloads.cancel(task.id) }
            } else {
                ActionPill("Remove", MaterialTheme.colorScheme.onSurfaceVariant) {
                    Nex.downloads.removeFromHistory(task.id)
                }
            }
        }
    }
}

private fun DownloadState.label(): String = when (this) {
    DownloadState.QUEUED -> "Queued"
    DownloadState.DOWNLOADING -> "Downloading"
    DownloadState.PAUSED -> "Paused"
    DownloadState.VERIFYING -> "Verifying"
    DownloadState.COMPLETED -> "Completed"
    DownloadState.FAILED -> "Failed"
    DownloadState.CANCELLED -> "Cancelled"
}
