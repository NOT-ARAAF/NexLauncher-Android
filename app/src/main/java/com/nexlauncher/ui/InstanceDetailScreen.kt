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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Nex
import com.nexlauncher.data.LoaderType
import com.nexlauncher.ui.theme.NexColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val HUD_JAR = "nexlauncher-hud-1.2.0.jar"

@Composable
fun InstanceDetailScreen(
    instanceId: String,
    onBack: () -> Unit,
    onOpenMods: () -> Unit,
    onOpenVersions: () -> Unit,
    onOpenGameSettings: () -> Unit
) {
    val instances by Nex.instances.instances.collectAsState()
    val settings by Nex.settings.settings.collectAsState()
    val activeAccount by Nex.accounts.active.collectAsState()
    val scope = rememberCoroutineScope()
    val bridge = remember { LaunchBridge(scope) }
    val instance = instances.firstOrNull { it.id == instanceId }

    var loaderBusy by remember { mutableStateOf(false) }
    var loaderLog by remember { mutableStateOf<String?>(null) }
    var logPreview by remember { mutableStateOf<Pair<String, String>?>(null) }
    var ram by remember(instance?.id) { mutableStateOf(instance?.ramMb?.takeIf { it > 0 } ?: settings.ramMb) }
    var hudPresent by remember(instance?.id) {
        mutableStateOf(
            instance != null && File(Nex.paths.modsDir(instance.id), HUD_JAR).exists()
        )
    }
    var hudBusy by remember { mutableStateOf(false) }

    LaunchedEffect(instanceId) {
        Nex.instances.refreshInstalledFlags()
    }

    if (instance == null) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            CircleIconButton(Icons.Default.ArrowBack, "Back", onClick = onBack)
            Spacer(Modifier.height(10.dp))
            EmptyState(
                icon = Icons.Default.Refresh,
                title = "Instance not found",
                subtitle = "It may have been deleted. Open Versions to install or select another instance.",
                actionLabel = "Open versions",
                onAction = onOpenVersions
            )
        }
        return
    }

    val mods = remember(instance.id, instance.installed) { Nex.mods.mods(instance) }
    val resourcePacks = remember(instance.id, instance.installed) { Nex.mods.resourcePacks(instance) }
    val shaderPacks = remember(instance.id, instance.installed) { Nex.mods.shaderPacks(instance) }
    val logFiles = remember(instance.id) {
        Nex.paths.logsDir(instance.id).listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }
    val accent = MaterialTheme.colorScheme.primary

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(Icons.Default.ArrowBack, "Back", onClick = onBack)
                Spacer(Modifier.width(12.dp))
                Text(
                    "INSTANCE",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.weight(1f))
                StatusBadge(
                    if (instance.installed) "Installed" else "Missing files",
                    if (instance.installed) NexColors.Emerald else NexColors.Amber
                )
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.28f), NexColors.Card.copy(alpha = 0.95f), NexColors.InkElevated)
                        )
                    )
                    .padding(18.dp)
            ) {
                Column {
                    Text(
                        instance.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "Minecraft ${instance.mcVersion}  /  ${instance.loader.label}${instance.loaderVersion?.let { " $it" } ?: ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("Mods", "${mods.size}", NexColors.Violet, Modifier.weight(1f))
                        StatTile("Packs", "${resourcePacks.size}", NexColors.Blue, Modifier.weight(1f))
                        StatTile("Shaders", "${shaderPacks.size}", NexColors.Teal, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryAction(
                            text = "Play",
                            icon = Icons.Default.PlayArrow,
                            modifier = Modifier.weight(1f),
                            onClick = { bridge.start(instance, activeAccount) }
                        )
                        GhostAction(
                            text = "Repair",
                            icon = Icons.Default.Refresh,
                            onClick = { bridge.installOnly(instance) }
                        )
                    }
                }
            }
        }

        item { SectionTitle("Details") }
        item {
            NexCard {
                KeyValueRow("Minecraft", instance.mcVersion)
                KeyValueRow("Loader", "${instance.loader.label} ${instance.loaderVersion ?: ""}".trim())
                KeyValueRow("Last played", Fmt.relative(instance.lastPlayed))
                KeyValueRow("Created", Fmt.date(instance.created))
                KeyValueRow("Folder", Nex.paths.instanceDir(instance.id).absolutePath)
            }
        }

        item { SectionTitle("Game settings") }
        item {
            NexCard(onClick = onOpenGameSettings) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Settings, NexColors.Blue, size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Video, audio and controls",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            "Writes this instance's options.txt — Minecraft's own menu stays authoritative",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Default.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        item { SectionTitle("Memory") }
        item {
            NexCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("RAM allocation", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                    Text("$ram MB", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = ram.toFloat(),
                    onValueChange = { ram = it.toInt() },
                    valueRange = 512f..8192f,
                    steps = 29,
                    onValueChangeFinished = { Nex.instances.update(instance.copy(ramMb = ram)) }
                )
            }
        }

        if (instance.loader != LoaderType.VANILLA) {
            item { SectionTitle("Mod loader") }
            item {
                NexCard {
                    val loaderInstalled = when (instance.loader) {
                        LoaderType.FABRIC, LoaderType.QUILT -> Nex.paths.profileFile(instance.id).exists() &&
                            runCatching { Nex.paths.profileFile(instance.id).readText().contains("fabric") }.getOrDefault(false)
                        else -> false
                    }
                    KeyValueRow(
                        "Loader profile",
                        if (loaderInstalled) "Installed" else "Not installed",
                        if (loaderInstalled) NexColors.Emerald else NexColors.Amber
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryAction(
                        text = if (loaderBusy) "Working..." else "Install ${instance.loader.label}",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !loaderBusy,
                        loading = loaderBusy,
                        onClick = {
                            loaderBusy = true
                            scope.launch {
                                loaderLog = "Installing ${instance.loader.label}..."
                                val result = when (instance.loader) {
                                    LoaderType.FABRIC, LoaderType.QUILT -> Nex.loaders.installFabricLike(instance)
                                    else -> Nex.loaders.installForge(instance) { line ->
                                        loaderLog = line.take(400)
                                    }
                                }
                                loaderLog = result.message
                                Nex.instances.update(
                                    instance.copy(installed = instance.installed, status = result.message)
                                )
                                loaderBusy = false
                            }
                        }
                    )
                    if (loaderLog != null) {
                        Spacer(Modifier.height(8.dp))
                        InlineNotice(loaderLog!!, tint = NexColors.Blue)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Forge and NeoForge require running the official installer; an imported Java 17+ runtime " +
                            "is used for that step and the installer output is shown here.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { SectionTitle("Content") }
        item {
            NexCard(onClick = onOpenMods) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Build, NexColors.Violet, size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Mods, resource packs & shaders",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            "${mods.size} mods  -  ${resourcePacks.size} packs  -  ${shaderPacks.size} shaders",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("Open", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        item { SectionTitle("Nex HUD") }
        item {
            val hudSupported = instance.loader == LoaderType.FABRIC &&
                instance.mcVersion.startsWith("1.20")
            NexCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Build, NexColors.Emerald, size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "In-game HUD",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            if (hudPresent) "Installed in this instance's mods folder"
                            else "FPS, CPS, keystrokes, coordinates and more",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                when {
                    !hudSupported -> Text(
                        "The HUD is built for Fabric on Minecraft 1.20.x. " +
                            "Create a Fabric 1.20.1 instance to use it.",
                        style = MaterialTheme.typography.labelSmall,
                        color = NexColors.Amber
                    )
                    hudPresent -> GhostAction(
                        text = "Remove HUD",
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        hudBusy = true
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                File(Nex.paths.modsDir(instance.id), HUD_JAR).delete()
                            }
                            hudPresent = false
                            hudBusy = false
                        }
                    }
                    else -> PrimaryAction(
                        text = if (hudBusy) "Installing..." else "Install HUD",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !hudBusy,
                        loading = hudBusy
                    ) {
                        hudBusy = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runCatching {
                                    val dir = Nex.paths.modsDir(instance.id).apply { mkdirs() }
                                    Nex.appContext.assets.open("hud/$HUD_JAR").use { input ->
                                        File(dir, HUD_JAR).outputStream().use { output ->
                                            input.copyTo(output)
                                        }
                                    }
                                    true
                                }.getOrDefault(false)
                            }
                            hudPresent = ok
                            hudBusy = false
                        }
                    }
                }
                if (hudSupported) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Needs Fabric API in the same instance. Right Shift opens the HUD editor in game.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { SectionTitle("Logs") }
        item {
            NexCard {
                if (logFiles.isEmpty()) {
                    Text(
                        "No log files yet. Logs are written the first time this instance is launched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    logFiles.take(8).forEach { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    scope.launch {
                                        val text = withContext(Dispatchers.IO) {
                                            runCatching { file.readLines().takeLast(250).joinToString("\n") }
                                                .getOrDefault("Could not read log")
                                        }
                                        logPreview = file.name to text
                                    }
                                }
                                .padding(vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.List,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(file.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground)
                            }
                            Text(Fmt.bytes(file.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostAction(text = "Manage versions", onClick = onOpenVersions)
                GhostAction(text = "Done", onClick = {
                    Nex.instances.update(instance.copy(status = "Ready"))
                    onBack()
                })
            }
        }
    }

    logPreview?.let { (name, content) ->
        AlertDialog(
            onDismissRequest = { logPreview = null },
            shape = RoundedCornerShape(26.dp),
            title = { Text(name) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        content,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { TextButton(onClick = { logPreview = null }) { Text("Close") } }
        )
    }

    LaunchDialogHost(bridge)
}
