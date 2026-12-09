package com.nexlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Nex
import com.nexlauncher.data.DownloadState
import com.nexlauncher.data.Instance
import com.nexlauncher.data.NewsItem
import com.nexlauncher.data.LauncherSettings
import com.nexlauncher.ui.theme.LocalDarkTheme
import com.nexlauncher.ui.theme.NexColors
import com.nexlauncher.ui.theme.glowOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    onOpenVersions: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMods: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenInstance: (String) -> Unit,
    onOpenWardrobe: () -> Unit,
    onOpenMarketplace: () -> Unit,
    onOpenSetup: () -> Unit
) {
    val settings by Nex.settings.settings.collectAsState()
    val wardrobe by Nex.wardrobe.state.collectAsState()
    val instances by Nex.instances.instances.collectAsState()
    val activeAccount by Nex.accounts.active.collectAsState()
    val news by Nex.news.news.collectAsState()
    val tasks by Nex.downloads.tasks.collectAsState()
    val runtime by Nex.gameRuntime.status.collectAsState()
    val scope = rememberCoroutineScope()
    val bridge = remember { LaunchBridge(scope) }
    var showSwitcher by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            Nex.news.refresh()
            Nex.minecraft.refreshManifest()
            Nex.refreshAll()
        }
    }

    val installed = instances.filter { it.installed }
    val selected = installed.firstOrNull { it.id == settings.selectedInstanceId }
        ?: installed.maxByOrNull { it.lastPlayed }
        ?: installed.firstOrNull()
    val recent = instances.filter { it.lastPlayed > 0 }.sortedByDescending { it.lastPlayed }.take(6)
    val activeDownloads = tasks.filter {
        it.state == DownloadState.DOWNLOADING || it.state == DownloadState.QUEUED || it.state == DownloadState.PAUSED
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = 28.dp
        )
    ) {
        item {
            HomeTopBar(
                username = activeAccount?.username,
                skinUrl = activeAccount?.skinUrl ?: wardrobe.avatarSkin?.assetUrl,
                onOpenAccounts = onOpenAccounts,
                onOpenSettings = onOpenSettings
            )
        }

        item {
            HeroPanel(
                instance = selected,
                settings = settings,
                onPlay = {
                    val instance = selected
                    if (instance == null) onOpenVersions()
                    else if (!instance.installed) bridge.installOnly(instance)
                    else bridge.start(instance, activeAccount)
                },
                onSecondary = onOpenVersions,
                onSwitch = if (installed.size > 1) ({ showSwitcher = true }) else null
            )
        }

        item { Spacer(Modifier.height(18.dp)) }

        if (installed.isEmpty() || !runtime.jvmReady || !runtime.lwjglReady) {
            item {
                NexCard(onClick = onOpenSetup, contentPadding = 15.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Default.Warning, NexColors.Amber, size = 40.dp)
                        Spacer(Modifier.width(11.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Finish setup",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                when {
                                    installed.isEmpty() -> "Download a Minecraft version, Java and LWJGL in one place"
                                    !runtime.jvmReady -> "Android Java runtime is missing"
                                    else -> "LWJGL for Android is missing"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            Icons.Default.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction(
                    icon = Icons.Default.List,
                    title = "Versions",
                    subtitle = if (installed.isEmpty()) "Install Minecraft" else "${installed.size} installed",
                    accent = NexColors.Blue,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenVersions
                )
                QuickAction(
                    icon = Icons.Default.Build,
                    title = "Installer",
                    subtitle = "Mods, packs, worlds",
                    accent = NexColors.Violet,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenMods
                )
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction(
                    icon = Icons.Default.Face,
                    title = "Wardrobe",
                    subtitle = wardrobe.equippedIn(com.nexlauncher.data.CosmeticKind.CAPE)?.name ?: "Skins & capes",
                    accent = NexColors.Pink,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenWardrobe
                )
                QuickAction(
                    icon = Icons.Default.ShoppingCart,
                    title = "Marketplace",
                    subtitle = "Free cosmetics",
                    accent = NexColors.Violet,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenMarketplace
                )
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction(
                    icon = Icons.Default.KeyboardArrowDown,
                    title = "Downloads",
                    subtitle = if (activeDownloads.isEmpty()) "Queue is empty" else "${activeDownloads.size} active",
                    accent = NexColors.Amber,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenDownloads
                )
                QuickAction(
                    icon = Icons.Default.AccountCircle,
                    title = "Accounts",
                    subtitle = activeAccount?.username ?: "Sign in",
                    accent = NexColors.Teal,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenAccounts
                )
            }
        }

        if (activeDownloads.isNotEmpty()) {
            item {
                Spacer(Modifier.height(20.dp))
                SectionTitle("In progress", "View all", onOpenDownloads)
            }
            items(activeDownloads.take(2), key = { "dl-" + it.id }) { task ->
                NexCard(contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Default.KeyboardArrowDown, NexColors.Amber, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            ProgressBar(
                                progress = task.progress,
                                label = task.title,
                                detail = when (task.state) {
                                    DownloadState.PAUSED -> "Paused"
                                    DownloadState.QUEUED -> "Queued"
                                    else -> "${(task.progress * 100).toInt()}%"
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        if (recent.isNotEmpty()) {
            item {
                Spacer(Modifier.height(14.dp))
                SectionTitle("Recently played")
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(recent, key = { it.id }) { instance ->
                        RecentCard(instance) { onOpenInstance(instance.id) }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(16.dp))
            SectionTitle(if (installed.isEmpty()) "Launcher news" else "From Mojang")
        }
        if (news.isEmpty()) {
            item {
                NexCard {
                    Text(
                        "News could not be loaded right now. Check your connection and reopen Home.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(news.take(4), key = { it.title + it.date }) { item -> NewsCard(item) }
        }

        if (installed.isEmpty()) {
            item {
                Spacer(Modifier.height(10.dp))
                InlineNotice(
                    "No Minecraft version is installed yet. Open Versions to install one - files come " +
                        "directly from Mojang's official servers and are SHA-1 verified.",
                    tint = NexColors.Blue,
                    icon = Icons.Default.Warning
                )
            }
        }
    }

    if (showSwitcher) {
        AlertDialog(
            onDismissRequest = { showSwitcher = false },
            title = { Text("Selected instance") },
            text = {
                Column {
                    installed.forEach { instance ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    Nex.settings.update { it.copy(selectedInstanceId = instance.id) }
                                    showSwitcher = false
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(
                                selected = instance.id == selected?.id,
                                onClick = {
                                    Nex.settings.update { it.copy(selectedInstanceId = instance.id) }
                                    showSwitcher = false
                                }
                            )
                            Column {
                                Text(instance.name, color = MaterialTheme.colorScheme.onBackground)
                                Text(
                                    "${instance.mcVersion} - ${instance.loader.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSwitcher = false }) { Text("Close") }
            }
        )
    }

    LaunchDialogHost(bridge)
}

@Composable
private fun HomeTopBar(
    username: String?,
    skinUrl: String?,
    onOpenAccounts: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onOpenAccounts)) {
            Avatar(name = username ?: "?", skinUrl = skinUrl, size = 44.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "WELCOME BACK",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                username ?: "Guest profile",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        CircleIconButton(Icons.Default.Settings, contentDescription = "Settings", onClick = onOpenSettings)
    }
}

@Composable
private fun HeroPanel(
    instance: Instance?,
    settings: LauncherSettings,
    onPlay: () -> Unit,
    onSecondary: () -> Unit,
    onSwitch: (() -> Unit)?
) {
    val accent = MaterialTheme.colorScheme.primary
    val deep = remember(accent) { lerp(accent, NexColors.InkDeep, 0.74f) }
    val mid = remember(accent) { lerp(accent, NexColors.InkElevated, 0.45f) }
    val shape = RoundedCornerShape(30.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(deep, mid, NexColors.InkElevated)))
            .drawWithCache {
                val block = size.width / 16f
                val paint = Color.White.copy(alpha = 0.045f)
                onDrawBehind {
                    for (row in 0..5) {
                        for (col in 0..5) {
                            if ((row + col) % 3 == 0) {
                                drawRoundRect(
                                    color = paint,
                                    topLeft = Offset(size.width - block * (col + 2), block * (row + 0.6f)),
                                    size = Size(block * 0.72f, block * 0.72f),
                                    cornerRadius = CornerRadius(block * 0.16f)
                                )
                            }
                        }
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.28f), Color.Transparent),
                            center = Offset(size.width * 0.85f, size.height * 0.1f),
                            radius = size.width * 0.7f
                        ),
                        radius = size.width * 0.7f,
                        center = Offset(size.width * 0.85f, size.height * 0.1f)
                    )
                }
            }
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (instance != null) NexColors.Emerald else NexColors.Amber)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    if (instance == null) "GET STARTED" else if (instance.installed) "READY TO PLAY" else "FILES MISSING",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                    color = Color.White.copy(alpha = 0.72f)
                )
                Spacer(Modifier.weight(1f))
                if (onSwitch != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable(onClick = onSwitch)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("Switch", color = Color.White.copy(alpha = 0.9f), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                instance?.name ?: "Minecraft: Java Edition",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (instance == null) {
                    "Install an official Mojang version to start playing."
                } else {
                    "Minecraft ${instance.mcVersion}  /  ${instance.loader.label}${instance.loaderVersion?.let { " $it" } ?: ""}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.66f)
            )

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroStat("RAM", "${instance?.ramMb?.takeIf { it > 0 } ?: settings.ramMb} MB", Modifier.weight(1f))
                HeroStat("FPS", "${settings.maxFps}", Modifier.weight(1f))
                HeroStat("CHUNKS", "${settings.renderDistance}", Modifier.weight(1f))
            }

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryAction(
                    text = when {
                        instance == null -> "Install version"
                        !instance.installed -> "Install files"
                        else -> "Play"
                    },
                    icon = Icons.Default.PlayArrow,
                    modifier = Modifier.weight(1f),
                    onClick = onPlay
                )
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onSecondary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.List, contentDescription = "Versions", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(value, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(
            label,
            color = Color.White.copy(alpha = 0.55f),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
            maxLines = 1
        )
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    NexCard(modifier = modifier, onClick = onClick, contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, accent, size = 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.Default.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun RecentCard(instance: Instance, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .width(196.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.20f), NexColors.Card.copy(alpha = 0.95f))
                )
            )
            .clickable(onClick = onClick)
            .padding(15.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    instance.mcVersion,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                instance.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "${instance.loader.label} - ${Fmt.relative(instance.lastPlayed)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun NewsCard(item: NewsItem) {
    val dark = LocalDarkTheme.current
    NexCard(contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.imageUrl != null) {
                AsyncImage(
                    model = item.imageUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.width(12.dp))
            } else {
                IconTile(Icons.Default.List, MaterialTheme.colorScheme.primary, size = 50.dp)
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    listOf(item.category, item.date.take(10)).filter { it.isNotBlank() }.joinToString("  -  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (dark) NexColors.TextFaint else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (item.text.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        item.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(9.dp))
}
