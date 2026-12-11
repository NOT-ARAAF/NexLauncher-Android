package com.nexlauncher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Nex
import com.nexlauncher.data.CosmeticKind
import com.nexlauncher.data.DownloadState
import com.nexlauncher.data.DownloadTask
import com.nexlauncher.data.Instance
import com.nexlauncher.data.NewsItem
import com.nexlauncher.ui.theme.NexArt
import com.nexlauncher.ui.theme.NexColors
import com.nexlauncher.ui.theme.NexDimens
import com.nexlauncher.ui.theme.NexPoster
import com.nexlauncher.ui.theme.deepOf
import com.nexlauncher.ui.theme.diagonalStreaks
import com.nexlauncher.ui.theme.glowOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Home is the client's landing screen: one poster hero with the selected version and a big
 * Play button, featured art, the player's instances, the content store and Minecraft news.
 */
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
    val activeDownloads = tasks.filter {
        it.state == DownloadState.DOWNLOADING || it.state == DownloadState.QUEUED ||
            it.state == DownloadState.PAUSED
    }
    val skin = wardrobe.avatarSkin
    val cape = wardrobe.equippedIn(CosmeticKind.CAPE)
    val accountSkin = activeAccount?.skinUrl
    val heroPoster = remember(selected?.id) {
        selected?.let { NexArt.posterFor(it.id + it.mcVersion) } ?: NexArt.hero
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            HomeHeader(
                username = activeAccount?.username,
                skinUrl = accountSkin ?: skin?.assetUrl,
                downloadCount = activeDownloads.size,
                onOpenAccounts = onOpenAccounts,
                onOpenDownloads = onOpenDownloads
            )
        }

        item {
            HeroCard(
                instance = selected,
                poster = heroPoster,
                username = activeAccount?.username,
                skinUrl = accountSkin ?: skin?.assetUrl,
                capeUrl = cape?.assetUrl,
                model = skin?.model ?: "steve",
                signedIn = activeAccount != null,
                onPlay = {
                    val instance = selected
                    when {
                        instance == null -> onOpenVersions()
                        !instance.installed -> bridge.installOnly(instance)
                        else -> bridge.start(instance, activeAccount)
                    }
                },
                onChooseVersion = {
                    if (installed.size > 1) showSwitcher = true else onOpenVersions()
                }
            )
        }

        item {
            QuickActions(
                onOpenVersions = onOpenVersions,
                onOpenMods = onOpenMods,
                onOpenWardrobe = onOpenWardrobe,
                onOpenSettings = onOpenSettings
            )
        }

        if (activeDownloads.isNotEmpty()) {
            item {
                DownloadStrip(
                    tasks = activeDownloads,
                    onOpenDownloads = onOpenDownloads
                )
            }
        }

        if (installed.isEmpty() || !runtime.jvmReady || !runtime.lwjglReady) {
            item {
                SetupNotice(
                    title = "Finish setup",
                    detail = when {
                        installed.isEmpty() -> "Install a Minecraft version to start playing."
                        !runtime.jvmReady -> "The Java runtime is bundled with the app and unpacks on first play."
                        else -> "LWJGL for Android downloads on first play."
                    },
                    onClick = onOpenSetup
                )
            }
        }

        item {
            HomeSectionTitle(
                title = "Featured",
                action = "Browse",
                onAction = onOpenVersions
            )
        }
        item {
            FeaturedRow(
                onOpenVersions = onOpenVersions,
                onOpenMods = onOpenMods,
                onOpenWardrobe = onOpenWardrobe
            )
        }

        item {
            HomeSectionTitle(
                title = "Your instances",
                action = "Library",
                onAction = onOpenVersions
            )
        }
        item {
            if (instances.isEmpty()) {
                EmptyHero(
                    title = "No instance yet",
                    subtitle = "Pick a Minecraft version. Files download from Mojang inside NexLauncher.",
                    actionLabel = "Browse versions",
                    onAction = onOpenVersions
                )
            } else {
                InstanceCarousel(
                    instances = instances.sortedByDescending { it.lastPlayed },
                    selectedId = selected?.id,
                    onOpenInstance = onOpenInstance,
                    onNew = onOpenVersions
                )
            }
        }

        item { HomeSectionTitle(title = "Discover content") }
        item { DiscoverGrid(onOpenMods = onOpenMods, onOpenWardrobe = onOpenWardrobe) }

        item { HomeSectionTitle(title = "Minecraft news") }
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
            items(news.take(3), key = { it.title + it.date }) { item -> NewsRow(item) }
        }
    }

    if (showSwitcher) {
        AlertDialog(
            onDismissRequest = { showSwitcher = false },
            title = { Text("Selected version") },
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
                                .padding(vertical = 2.dp)
                        ) {
                            RadioButton(
                                selected = instance.id == selected?.id,
                                onClick = {
                                    Nex.settings.update { it.copy(selectedInstanceId = instance.id) }
                                    showSwitcher = false
                                }
                            )
                            Column {
                                Text(
                                    instance.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    "${instance.mcVersion} · ${instance.loader.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { showSwitcher = false; onOpenVersions() }) { Text("Manage") }
                    TextButton(onClick = { showSwitcher = false }) { Text("Close") }
                }
            }
        )
    }

    LaunchDialogHost(bridge)
}

@Composable
private fun HomeHeader(
    username: String?,
    skinUrl: String?,
    downloadCount: Int,
    onOpenAccounts: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            NexColors.NeonViolet,
                            NexColors.NeonPink.copy(alpha = 0.85f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("N", fontWeight = FontWeight.Black, color = Color.White, fontSize = 18.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "NEXLAUNCHER",
                style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.4.sp),
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                "Minecraft Java Edition",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            CircleIconButton(
                icon = Icons.Default.KeyboardArrowDown,
                contentDescription = "Downloads",
                tint = MaterialTheme.colorScheme.onBackground,
                onClick = onOpenDownloads
            )
            if (downloadCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(17.dp)
                        .clip(CircleShape)
                        .background(NexColors.NeonGreen),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        downloadCount.toString(),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF07130C)
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                .clickable(onClick = onOpenAccounts)
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(name = username ?: "?", skinUrl = skinUrl, size = 30.dp)
        }
    }
}

/** Big landing panel: poster art, version information, player render and the Play button. */
@Composable
private fun HeroCard(
    instance: Instance?,
    poster: NexPoster,
    username: String?,
    skinUrl: String?,
    capeUrl: String?,
    model: String,
    signedIn: Boolean,
    onPlay: () -> Unit,
    onChooseVersion: () -> Unit
) {
    val accent = poster.accent
    val shape = RoundedCornerShape(NexDimens.cardRadius + 2.dp)
    val pulse = rememberInfiniteTransition(label = "hero-glow")
    val glow by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(2800), repeatMode = RepeatMode.Reverse),
        label = "hero-glow-value"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(272.dp)
            .clip(shape)
            .background(NexColors.Card)
    ) {
        AsyncImage(
            model = NexArt.uri(poster.file),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // Readability scrim: dark on the left, colour on the right.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xF20A0714),
                            Color(0xC40A0714),
                            accent.copy(alpha = 0.22f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0x99100614), Color(0xF20A0714))
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    diagonalStreaks(accent, 0.16f)
                    val r = size.width * 0.62f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glowOf(accent).copy(alpha = 0.22f * glow), Color.Transparent),
                            center = Offset(size.width * 0.82f, size.height * 0.36f),
                            radius = r
                        ),
                        radius = r,
                        center = Offset(size.width * 0.82f, size.height * 0.36f)
                    )
                }
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
        )

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 2.dp)
                .width(168.dp)
                .height(238.dp)
        ) {
            RotatingPlayerPreview(
                skinUrl = skinUrl,
                capeUrl = capeUrl,
                model = model,
                modifier = Modifier.fillMaxSize(),
                autoSpin = true
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    poster.tagline.uppercase(),
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                    color = Color.White.copy(alpha = 0.82f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                instance?.mcVersion ?: "No version",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeroChip(instance?.loader?.label ?: "Vanilla", tint = accent)
                Spacer(Modifier.width(6.dp))
                HeroChip(
                    if (instance?.installed == true) "Installed" else "Not installed",
                    tint = if (instance?.installed == true) NexColors.NeonGreen else NexColors.NeonAmber
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onChooseVersion)
                    .padding(end = 8.dp, top = 2.dp, bottom = 2.dp)
            ) {
                Text(
                    username?.takeIf { it.isNotBlank() } ?: "Offline profile",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (signedIn) {
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Signed in",
                        tint = NexColors.NeonGreen,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = "Change version",
                    tint = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(16.dp)
                )
            }

            Spacer(Modifier.weight(1f))

            PlayButton(
                label = when {
                    instance == null -> "Choose version"
                    !instance.installed -> "Install"
                    else -> "Play"
                },
                modifier = Modifier.width(190.dp),
                onClick = onPlay
            )
        }
    }
}

@Composable
private fun HeroChip(text: String, tint: Color = Color.White) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.35f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(tint)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1
        )
    }
}

/** The one call to action: bright green gradient, gloss line, springs when pressed. */
@Composable
private fun PlayButton(
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = NexColors.NeonGreen,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.955f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "play-press"
    )
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(Brush.linearGradient(listOf(glowOf(tint), tint, deepOf(tint))))
            .border(1.dp, Color.White.copy(alpha = 0.25f), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .height(56.dp),
        contentAlignment = Alignment.Center
    ) {
        // Gloss on the top half, like the Lunar play button.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(26.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = null,
                tint = Color(0xFF06140B),
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                label.uppercase(),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.4.sp,
                    fontSize = 16.sp
                ),
                color = Color(0xFF06140B)
            )
        }
    }
}

/** Poster row: each card is art plus a coloured tag and a title. */
@Composable
private fun FeaturedRow(
    onOpenVersions: () -> Unit,
    onOpenMods: () -> Unit,
    onOpenWardrobe: () -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 2.dp)
    ) {
        items(NexArt.posters, key = { it.id }) { poster ->
            PosterCard(poster) {
                when (poster.route) {
                    "installer" -> onOpenMods()
                    "wardrobe" -> onOpenWardrobe()
                    else -> onOpenVersions()
                }
            }
        }
    }
}

@Composable
private fun PosterCard(poster: NexPoster, width: Dp = 214.dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .width(width)
            .height(124.dp)
            .clip(shape)
            .background(NexColors.Card)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = NexArt.uri(poster.file),
            contentDescription = poster.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0x66100612), Color(0xEE0A0714))
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(poster.accent.copy(alpha = 0.22f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(1.dp, poster.accent.copy(alpha = 0.22f), shape)
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
        ) {
            Text(
                poster.tagline.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = poster.accent
            )
            Spacer(Modifier.height(3.dp))
            Text(
                poster.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f))
                .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun QuickActions(
    onOpenVersions: () -> Unit,
    onOpenMods: () -> Unit,
    onOpenWardrobe: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        QuickAction(Icons.Default.List, "Versions", NexColors.NeonViolet, Modifier.weight(1f), onOpenVersions)
        QuickAction(Icons.Default.Build, "Installer", NexColors.NeonCyan, Modifier.weight(1f), onOpenMods)
        QuickAction(Icons.Default.Face, "Cosmetics", NexColors.NeonPink, Modifier.weight(1f), onOpenWardrobe)
        QuickAction(Icons.Default.Settings, "Settings", NexColors.NeonAmber, Modifier.weight(1f), onOpenSettings)
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(NexDimens.innerRadius)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(tint.copy(alpha = 0.26f), NexColors.Card)
                )
            )
            .border(1.dp, tint.copy(alpha = 0.26f), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun DownloadStrip(tasks: List<DownloadTask>, onOpenDownloads: () -> Unit) {
    val active = tasks.firstOrNull { it.state == DownloadState.DOWNLOADING } ?: tasks.first()
    val speed = tasks.filter { it.state == DownloadState.DOWNLOADING }.sumOf { it.speed }
    NexCard(onClick = onOpenDownloads, contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (active.state == DownloadState.PAUSED) "Paused" else "Downloading",
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.weight(1f))
            Text(
                buildString {
                    if (speed > 0) append(Fmt.speed(speed))
                    if (tasks.size > 1) {
                        if (isNotEmpty()) append(" · ")
                        append("${tasks.size} items")
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(7.dp))
        ProgressBar(
            progress = active.progress,
            label = active.title,
            detail = "${(active.progress * 100).toInt()}%"
        )
    }
}

@Composable
private fun HomeSectionTitle(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(18.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(MaterialTheme.colorScheme.primary, NexColors.NeonPink)
                    )
                )
        )
        Spacer(Modifier.width(9.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        if (action != null && onAction != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    action,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    Icons.Default.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun InstanceCarousel(
    instances: List<Instance>,
    selectedId: String?,
    onOpenInstance: (String) -> Unit,
    onNew: () -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 2.dp)
    ) {
        items(instances, key = { it.id }) { instance ->
            InstanceCard(
                instance = instance,
                selected = instance.id == selectedId
            ) { onOpenInstance(instance.id) }
        }
        item {
            Column(
                modifier = Modifier
                    .width(152.dp)
                    .height(138.dp)
                    .clip(RoundedCornerShape(NexDimens.innerRadius))
                    .background(Color.White.copy(alpha = 0.03f))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                        RoundedCornerShape(NexDimens.innerRadius)
                    )
                    .clickable(onClick = onNew),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "New instance",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "New",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun InstanceCard(instance: Instance, selected: Boolean, onClick: () -> Unit) {
    val poster = remember(instance.id) { NexArt.posterFor(instance.id + instance.mcVersion) }
    val accent = poster.accent
    val border by animateColorAsState(
        if (selected) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.08f),
        tween(220),
        label = "instance-border"
    )
    Box(
        modifier = Modifier
            .width(182.dp)
            .height(138.dp)
            .clip(RoundedCornerShape(NexDimens.innerRadius))
            .background(NexColors.Card)
            .border(1.dp, border, RoundedCornerShape(NexDimens.innerRadius))
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = NexArt.uri(poster.file),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xAA0A0714), Color(0xCC100A1E), Color(0xF20A0714))
                    )
                )
        )
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.linearGradient(listOf(glowOf(accent), deepOf(accent)))),
                    contentAlignment = Alignment.Center
                ) {
                    Text("MC", fontSize = 8.5.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    instance.loader.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                instance.mcVersion,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                instance.name,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                when {
                    !instance.installed -> "Not installed"
                    instance.lastPlayed > 0 -> Fmt.relative(instance.lastPlayed)
                    else -> "Ready"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (instance.installed) NexColors.NeonGreen else NexColors.NeonAmber
            )
        }
    }
}

@Composable
private fun DiscoverGrid(onOpenMods: () -> Unit, onOpenWardrobe: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            DiscoverTile(Icons.Default.Build, "Mods", "Modrinth", NexColors.NeonGreen, Modifier.weight(1f), onOpenMods)
            DiscoverTile(Icons.Default.List, "Modpacks", "Curated", NexColors.NeonCyan, Modifier.weight(1f), onOpenMods)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            DiscoverTile(Icons.Default.Star, "Resource packs", "Textures", NexColors.NeonAmber, Modifier.weight(1f), onOpenMods)
            DiscoverTile(Icons.Default.Search, "Shaders", "Visuals", NexColors.NeonViolet, Modifier.weight(1f), onOpenMods)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            DiscoverTile(Icons.Default.Face, "Cosmetics", "Skins and capes", NexColors.NeonPink, Modifier.weight(1f), onOpenWardrobe)
            DiscoverTile(Icons.Default.KeyboardArrowDown, "Downloads", "Transfers", NexColors.NeonBlue, Modifier.weight(1f), onOpenMods)
        }
    }
}

@Composable
private fun DiscoverTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(NexDimens.innerRadius)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(tint.copy(alpha = 0.20f), NexColors.Card)
                )
            )
            .border(1.dp, tint.copy(alpha = 0.20f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(9.dp))
        Column {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = tint.copy(alpha = 0.85f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EmptyHero(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    NexCard(contentPadding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        GhostAction(actionLabel, modifier = Modifier.fillMaxWidth(), onClick = onAction)
    }
}

@Composable
private fun SetupNotice(title: String, detail: String, onClick: () -> Unit) {
    NexCard(onClick = onClick, contentPadding = 13.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(NexColors.NeonAmber.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = NexColors.NeonAmber,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "SET UP",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun NewsRow(item: NewsItem) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NexDimens.innerRadius))
            .background(NexColors.Card.copy(alpha = 0.8f))
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(NexDimens.innerRadius))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (item.imageUrl != null) {
            AsyncImage(
                model = item.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(NexColors.NeonViolet.copy(alpha = 0.30f), NexColors.Card)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.List,
                    contentDescription = null,
                    tint = NexColors.NeonViolet,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                listOf(item.category, item.date.take(10)).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = NexColors.TextFaint,
                maxLines = 1
            )
        }
    }
}
