package com.nexlauncher.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import androidx.compose.ui.unit.dp
import com.nexlauncher.core.Files2
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Nex
import com.nexlauncher.data.GameRuntimeCatalog
import com.nexlauncher.data.JavaRuntime
import com.nexlauncher.data.LauncherSettings
import com.nexlauncher.data.RendererInfo
import com.nexlauncher.data.StorageArea
import com.nexlauncher.ui.theme.BG_AURORA
import com.nexlauncher.ui.theme.BG_PLAIN
import com.nexlauncher.ui.theme.BG_POSTER
import com.nexlauncher.ui.theme.LocalDarkTheme
import com.nexlauncher.ui.theme.NexArt
import com.nexlauncher.ui.theme.NexColors
import com.nexlauncher.ui.theme.glowOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val accentOptions = listOf(
    0xFF8A7CFF, 0xFF9B6BFF, 0xFF5B8CFF, 0xFF3BE8F0, 0xFF2EE6C0,
    0xFF3CE07A, 0xFFB4F461, 0xFFFFB23C, 0xFFFF7A3C, 0xFFFF5FA8
)

private val backgroundStyles = listOf(
    BG_POSTER to "Poster",
    BG_AURORA to "Aurora",
    BG_PLAIN to "Plain"
)

private val themeModes = listOf("dark" to "Dark", "light" to "Light")

@Composable
fun SettingsScreen() {
    val settings by Nex.settings.settings.collectAsState()
    val runtimes by Nex.java.runtimes.collectAsState()
    val renderers by Nex.renderers.renderers.collectAsState()
    val accounts by Nex.accounts.accounts.collectAsState()
    val activeAccount by Nex.accounts.active.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var javaMessage by remember { mutableStateOf<String?>(null) }
    var showUrlImport by remember { mutableStateOf(false) }
    var runtimeUrl by remember { mutableStateOf("") }
    var runtimeFileName by remember { mutableStateOf("") }
    var jvmArgs by remember { mutableStateOf(settings.jvmArgs) }
    var storageAreas by remember { mutableStateOf<List<StorageArea>>(emptyList()) }
    var storageMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        storageAreas = withContext(Dispatchers.IO) { Nex.storage.areas() }
    }

    fun update(transform: (LauncherSettings) -> LauncherSettings) = Nex.settings.update(transform)

    val zipImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            javaMessage = "Importing runtime..."
            val result = withContext(Dispatchers.IO) {
                val name = displayName(context, uri) ?: "runtime.zip"
                val tmp = File(context.cacheDir, name)
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    }
                }.mapCatching { Nex.java.importZip(tmp).getOrThrow() }
            }
            javaMessage = result.fold(
                { "Imported ${it.label} (${it.arch})" },
                { it.message ?: "Could not import runtime" }
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Preferences",
                title = "Settings",
                subtitle = "Appearance, memory, runtime, downloads and storage"
            )
        }

        item {
            ProfileCard(
                name = activeAccount?.username,
                skinUrl = activeAccount?.skinUrl,
                accountCount = accounts.size
            )
        }

        item { SectionTitle("Appearance") }
        item {
            NexCard {
                Text("Accent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                accentOptions.chunked(5).forEach { rowColors ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowColors.forEach { colorValue ->
                            val selected = settings.accentColor == colorValue
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(colorValue))
                                    .border(
                                        width = if (selected) 2.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { update { it.copy(accentColor = colorValue) } },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color(0xFF07130C),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text("Theme", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                SegmentedTabs(
                    labels = themeModes.map { it.second },
                    selectedIndex = if (settings.darkTheme) 0 else 1,
                    onSelect = { index -> update { it.copy(darkTheme = index == 0) } }
                )
                Spacer(Modifier.height(14.dp))
                Text("Background", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                SegmentedTabs(
                    labels = backgroundStyles.map { it.second },
                    selectedIndex = backgroundStyles.indexOfFirst { it.first == settings.backgroundStyle }.coerceAtLeast(0),
                    onSelect = { index ->
                        update { it.copy(backgroundStyle = backgroundStyles[index].first) }
                    }
                )
                if (settings.backgroundStyle == BG_POSTER) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NexArt.posters.forEach { poster ->
                            val selected = settings.backgroundPoster == poster.id
                            Box(
                                modifier = Modifier
                                    .width(74.dp)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) poster.accent else Color.White.copy(alpha = 0.10f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { update { it.copy(backgroundPoster = poster.id) } }
                            ) {
                                AsyncImage(
                                    model = NexArt.uri(poster.file),
                                    contentDescription = poster.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp))
                                )
                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(3.dp)
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(poster.accent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = Color(0xFF07130C),
                                            modifier = Modifier.size(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SliderRow(
                    label = "Interface scale",
                    value = settings.uiScale,
                    valueText = "${(settings.uiScale * 100).toInt()}%",
                    range = 0.85f..1.3f,
                    steps = 8
                ) { value -> update { it.copy(uiScale = value) } }
            }
        }

        item { SectionTitle("Performance") }
        item {
            NexCard {
                SliderRow(
                    label = "RAM allocation",
                    value = settings.ramMb.toFloat(),
                    valueText = "${settings.ramMb} MB",
                    range = 512f..8192f,
                    steps = 29
                ) { value -> update { it.copy(ramMb = value.toInt()) } }
                ToggleRow("Fullscreen", settings.fullscreen) { value -> update { it.copy(fullscreen = value) } }
                ToggleRow(
                    "Performance mode",
                    settings.performanceMode,
                    description = "Tighter background limits while the game runs"
                ) { value -> update { it.copy(performanceMode = value) } }
                Spacer(Modifier.height(8.dp))
                InlineNotice(
                    "These values become launch arguments for the launcher's JVM (Xmx, GC, performance " +
                        "mode). Rendering options such as distances and FPS caps live with the instance's " +
                        "Game settings.",
                    tint = NexColors.Blue
                )
            }
        }

        item { SectionTitle("Storage") }
        item {
            NexCard {
                Text(
                    "Versions, libraries and assets are shared. A second version downloads only the files " +
                        "it does not have, and an interrupted download resumes where it stopped.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                storageAreas.forEach { area ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                area.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                area.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            Fmt.bytes(area.bytes),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                ActionPill("Clear cache", MaterialTheme.colorScheme.primary) {
                    scope.launch {
                        val freed = withContext(Dispatchers.IO) { Nex.storage.clearCaches() }
                        storageAreas = withContext(Dispatchers.IO) { Nex.storage.areas() }
                        storageMessage = "Freed ${Fmt.bytes(freed)}. Versions, worlds, mods and runtimes were not touched."
                    }
                }
                if (storageMessage != null) {
                    Spacer(Modifier.height(10.dp))
                    InlineNotice(storageMessage!!, tint = NexColors.Blue)
                }
            }
        }

        item { SectionTitle("In-game settings") }
        item {
            NexCard {
                Text(
                    "Video, audio and control options belong to Minecraft, not to the launcher. " +
                        "Open an instance and choose Game settings to seed that instance's options.txt; " +
                        "the in-game Options menu keeps working exactly as before.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { SectionTitle("Java runtime") }
        item {
            NexCard {
                Text(
                    "Minecraft needs Java 8, 17 or 21 depending on the release. Only aarch64 Android JRE " +
                        "archives can run here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                if (runtimes.isEmpty()) {
                    Text("No runtime imported yet.", style = MaterialTheme.typography.bodySmall, color = NexColors.Amber)
                }
                runtimes.forEach { runtime ->
                    RuntimeRow(runtime) {
                        Nex.java.delete(runtime.id)
                        javaMessage = "Removed ${runtime.name}"
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionPill("Import JRE zip", MaterialTheme.colorScheme.primary) {
                        zipImporter.launch(arrayOf("application/zip", "*/*"))
                    }
                    ActionPill("Download URL", NexColors.Blue) { showUrlImport = true }
                }
                Spacer(Modifier.height(12.dp))
                Text("Runtime selection", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SelectPill("Automatic", settings.javaRuntimeId == "auto") {
                        update { it.copy(javaRuntimeId = "auto") }
                    }
                    runtimes.forEach { runtime ->
                        SelectPill(
                            "${runtime.label} (${runtime.arch})",
                            settings.javaRuntimeId == runtime.id
                        ) { update { it.copy(javaRuntimeId = runtime.id) } }
                    }
                }
                if (javaMessage != null) {
                    Spacer(Modifier.height(10.dp))
                    InlineNotice(javaMessage!!, tint = NexColors.Blue)
                }
            }
        }

        item { SectionTitle("Renderer") }
        item {
            NexCard {
                Text(
                    "Only integrated backends can be selected. The native GL bridge Minecraft needs on " +
                        "Android is not bundled, so each backend reports its real status.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                renderers.forEach { renderer ->
                    RendererRow(renderer, selected = settings.rendererId == renderer.id) {
                        if (renderer.available) update { it.copy(rendererId = renderer.id) }
                    }
                }
                if (settings.rendererId != "auto" && renderers.none { it.id == settings.rendererId && it.available }) {
                    Spacer(Modifier.height(8.dp))
                    InlineNotice(
                        "The selected renderer is not available in this build; launches fall back to the default.",
                        tint = NexColors.Amber
                    )
                }
            }
        }

        item { SectionTitle("JVM arguments") }
        item {
            NexCard {
                OutlinedTextField(
                    value = jvmArgs,
                    onValueChange = { jvmArgs = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Extra arguments") },
                    placeholder = { Text("-XX:+UseG1GC -XX:MaxGCPauseMillis=50") },
                    minLines = 2,
                    shape = RoundedCornerShape(16.dp)
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionPill("Save", NexColors.Emerald) { update { it.copy(jvmArgs = jvmArgs) } }
                    ActionPill("Clear", MaterialTheme.colorScheme.onSurfaceVariant) {
                        jvmArgs = ""
                        update { it.copy(jvmArgs = "") }
                    }
                }
            }
        }

        item { SectionTitle("Downloads") }
        item {
            NexCard {
                SliderRow(
                    label = "Concurrent downloads",
                    value = settings.maxConcurrentDownloads.toFloat(),
                    valueText = "${settings.maxConcurrentDownloads}",
                    range = 1f..6f,
                    steps = 4
                ) { value -> update { it.copy(maxConcurrentDownloads = value.toInt()) } }
                ToggleRow("Auto-install required dependencies", settings.autoInstallDependencies) { value ->
                    update { it.copy(autoInstallDependencies = value) }
                }
                ToggleRow("Show snapshots in version list", settings.showSnapshots) { value ->
                    update { it.copy(showSnapshots = value) }
                }
            }
        }

        item { SectionTitle("Game runtime (on-device)") }
        item { GameRuntimeSection() }

        item { SectionTitle("Storage") }
        item {
            NexCard {
                KeyValueRow("Minecraft root", Nex.paths.root.absolutePath)
                KeyValueRow("Instances", Nex.paths.instances.absolutePath)
                KeyValueRow("Libraries", Nex.paths.libraries.absolutePath)
                KeyValueRow("Assets", Nex.paths.assets.absolutePath)
                KeyValueRow("Runtimes", Nex.java.root.absolutePath)
            }
        }

        item { SectionTitle("About") }
        item {
            NexCard {
                KeyValueRow("NexLauncher", "1.1.0")
                KeyValueRow("Minecraft data", "Mojang piston + resources CDN")
                KeyValueRow("Loaders", "Fabric, Quilt, Forge, NeoForge meta")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Minecraft is a trademark of Mojang Studios. NexLauncher is not affiliated with Mojang, " +
                        "Fabric, Quilt, Forge or NeoForge. Game files are downloaded from official servers " +
                        "at install time and never redistributed.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showUrlImport) {
        AlertDialog(
            onDismissRequest = { showUrlImport = false },
            shape = RoundedCornerShape(26.dp),
            title = { Text("Download Java runtime") },
            text = {
                Column {
                    Text(
                        "Paste a direct link to an Android aarch64 JRE zip (it must contain bin/java).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = runtimeUrl,
                        onValueChange = { runtimeUrl = it },
                        label = { Text("https://.../jre17-arm64.zip") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = runtimeFileName,
                        onValueChange = { runtimeFileName = it },
                        label = { Text("Save as (optional)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = runtimeUrl.startsWith("http"),
                    onClick = {
                        val name = runtimeFileName.ifBlank {
                            runtimeUrl.substringAfterLast('/').ifBlank { "runtime-${System.currentTimeMillis()}.zip" }
                        }
                        val dest = File(Nex.java.root.parentFile ?: Nex.java.root, "downloads/${Files2.safeName(name)}")
                        dest.parentFile?.mkdirs()
                        Nex.downloads.enqueueSingle(
                            title = "Java runtime $name",
                            url = runtimeUrl.trim(),
                            dest = dest,
                            kind = "JAVA",
                            subtitle = "Runtime archive - extracts automatically"
                        )
                        javaMessage = "Queued runtime download; track it on the Downloads screen"
                        showUrlImport = false
                    }
                ) { Text("Download") }
            },
            dismissButton = { TextButton(onClick = { showUrlImport = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ProfileCard(name: String?, skinUrl: String?, accountCount: Int) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.20f), NexColors.Card.copy(alpha = 0.95f))
                )
            )
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name = name ?: "?", skinUrl = skinUrl, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    name ?: "No account signed in",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (accountCount > 1) "$accountCount accounts saved" else "Account and sign-in options",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusBadge(
                if (name != null) "Signed in" else "Offline",
                if (name != null) NexColors.Emerald else NexColors.Amber
            )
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
            .padding(horizontal = 13.dp, vertical = 9.dp)
    ) {
        Text(text, color = accent, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun RuntimeRow(runtime: JavaRuntime, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircleIconButton(
            icon = Icons.Default.List,
            tint = if (runtime.usable) NexColors.Emerald else NexColors.Amber
        ) {}
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "${runtime.label} - ${runtime.arch}",
                style = MaterialTheme.typography.titleMedium,
                color = if (runtime.usable) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                runtime.problem ?: runtime.path,
                style = MaterialTheme.typography.labelSmall,
                color = if (runtime.usable) MaterialTheme.colorScheme.onSurfaceVariant else NexColors.Amber,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        StatusBadge(
            if (runtime.usable) "Ready" else "Problem",
            if (runtime.usable) NexColors.Emerald else NexColors.Amber
        )
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = "Delete runtime", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RendererRow(renderer: RendererInfo, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = renderer.available, onClick = onClick)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    renderer.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (renderer.available) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    StatusBadge("Selected", NexColors.Emerald)
                }
            }
            Text(
                renderer.detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        StatusBadge(
            if (renderer.available) "Available" else "Not integrated",
            if (renderer.available) NexColors.Emerald else NexColors.Amber
        )
    }
}

@Composable
private fun GameRuntimeSection() {
    val status by Nex.gameRuntime.status.collectAsState()
    val message by Nex.gameRuntime.message.collectAsState()
    val busy by Nex.gameRuntime.busy.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selfTest by remember { mutableStateOf<String?>(null) }
    var pendingKind by remember { mutableStateOf<String?>(null) }

    val packImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val kind = pendingKind
        if (uri == null || kind == null) return@rememberLauncherForActivityResult
        scope.launch {
            selfTest = "Importing pack..."
            val result = withContext(Dispatchers.IO) {
                val name = displayName(context, uri) ?: "pack.zip"
                val tmp = File(context.cacheDir, name)
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    }
                }.mapCatching { Nex.gameRuntime.importPack(tmp, kind).getOrThrow() }
            }
            selfTest = result.fold(
                { "Imported ${it.size} file(s): ${it.take(6).joinToString(", ")}" },
                { it.message ?: "Import failed" }
            )
        }
    }

    NexCard {
        Text(
            "The launcher downloads an Android JVM and the Android LWJGL build, then boots the JVM " +
                "in-process through its JNI bridge. A GLFW/EGL glue pack and a renderer library are " +
                "still required for Minecraft to open a window; see docs/NATIVE_RUNTIME.md.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        StatusBadge(
            status.summary(),
            if (status.launchable) NexColors.Emerald else NexColors.Amber
        )
        Spacer(Modifier.height(8.dp))
        KeyValueRow("JVM", status.jvmVersion?.let { "Java $it" } ?: "not installed", if (status.jvmReady) NexColors.Emerald else NexColors.Amber)
        KeyValueRow("LWJGL", "${status.lwjglJars} jars, ${status.lwjglNatives} natives", if (status.lwjglReady) NexColors.Emerald else NexColors.Amber)
        KeyValueRow(
            "GLFW/EGL glue",
            if (status.glueReady) "${status.glueJars} jars, ${status.glueLibs.size} libs" else "missing",
            if (status.glueReady) NexColors.Emerald else NexColors.Amber
        )
        KeyValueRow(
            "Renderer",
            status.rendererLibs.take(2).joinToString(", ").ifBlank { "missing" },
            if (status.rendererReady) NexColors.Emerald else NexColors.Amber
        )
        KeyValueRow("Size on disk", Nex.gameRuntime.totalSize())
        KeyValueRow(
            "Bridge",
            if (com.nexlauncher.data.NativeBridge.isAvailable) com.nexlauncher.data.NativeBridge.version else "not packaged",
            if (com.nexlauncher.data.NativeBridge.isAvailable) NexColors.Emerald else NexColors.Amber
        )

        if (status.missing.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            status.missing.forEach { item ->
                Text("- $item", style = MaterialTheme.typography.labelSmall, color = NexColors.Amber)
            }
        }
        status.jvmProblems.forEach { problem ->
            Text("- JVM: $problem", style = MaterialTheme.typography.labelSmall, color = NexColors.Red)
        }

        Spacer(Modifier.height(12.dp))
        Text("Java runtime", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GameRuntimeCatalog.jvmPackages.forEach { pkg ->
                ActionPill("${pkg.label} (${pkg.approxMb} MB)", MaterialTheme.colorScheme.primary) {
                    if (!busy) Nex.gameRuntime.downloadJvm(pkg.id)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ActionPill("Download LWJGL ${GameRuntimeCatalog.LWJGL_VERSION}", NexColors.Blue) {
            if (!busy) Nex.gameRuntime.downloadLwjgl()
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill("Import glue pack", NexColors.Violet) {
                pendingKind = "glue"
                packImporter.launch(arrayOf("application/zip", "*/*"))
            }
            ActionPill("Import renderer", NexColors.Amber) {
                pendingKind = "renderer"
                packImporter.launch(arrayOf("application/zip", "*/*"))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryAction(
                text = "Test JVM",
                enabled = status.jvmReady && !busy,
                modifier = Modifier.weight(1f)
            ) {
                scope.launch {
                    selfTest = "Booting JVM..."
                    selfTest = Nex.gameRuntime.selfTest().fold(
                        { it },
                        { "Self-test failed: ${it.message}" }
                    )
                }
            }
            ActionPill("Delete runtime", NexColors.Red) {
                Nex.gameRuntime.deleteAll()
                selfTest = "Runtime deleted"
            }
        }
        if (busy) {
            Spacer(Modifier.height(6.dp))
            LoadingRow("Working on the runtime pack...")
        }
        if (message != null) {
            Spacer(Modifier.height(8.dp))
            InlineNotice(message!!, tint = NexColors.Blue)
        }
        if (selfTest != null) {
            Spacer(Modifier.height(8.dp))
            InlineNotice(selfTest!!, tint = NexColors.Blue)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            Nex.gameRuntime.describeLayout(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun displayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }
}.getOrNull()
