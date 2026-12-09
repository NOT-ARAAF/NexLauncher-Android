package com.nexlauncher.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Nex
import com.nexlauncher.data.Instance
import com.nexlauncher.data.LoaderType
import com.nexlauncher.data.LoaderVersion
import com.nexlauncher.data.VersionSummary
import com.nexlauncher.ui.theme.LocalDarkTheme
import com.nexlauncher.ui.theme.NexColors
import kotlinx.coroutines.launch

@Composable
fun VersionsScreen(
    onOpenInstance: (String) -> Unit,
    onOpenMods: () -> Unit
) {
    val manifest by Nex.minecraft.manifest.collectAsState()
    val manifestError by Nex.minecraft.manifestError.collectAsState()
    val loading by Nex.minecraft.loading.collectAsState()
    val instances by Nex.instances.instances.collectAsState()
    val progress by Nex.minecraft.progress.collectAsState()
    val scope = rememberCoroutineScope()

    var filter by remember { mutableStateOf("release") }
    var query by remember { mutableStateOf("") }
    var pendingVersion by remember { mutableStateOf<String?>(null) }
    var pendingLoader by remember { mutableStateOf(LoaderType.VANILLA) }
    var loaderVersions by remember { mutableStateOf<List<LoaderVersion>>(emptyList()) }
    var loaderVersion by remember { mutableStateOf<String?>(null) }
    var loaderLoading by remember { mutableStateOf(false) }
    var loaderError by remember { mutableStateOf<String?>(null) }
    var installMessage by remember { mutableStateOf<String?>(null) }
    var installing by remember { mutableStateOf(false) }
    var repairTarget by remember { mutableStateOf<Instance?>(null) }
    var deleteTarget by remember { mutableStateOf<Instance?>(null) }

    LaunchedEffect(Unit) {
        Nex.minecraft.refreshManifest()
    }

    LaunchedEffect(pendingVersion, pendingLoader) {
        val version = pendingVersion ?: return@LaunchedEffect
        if (pendingLoader == LoaderType.VANILLA) {
            loaderVersions = emptyList()
            loaderVersion = null
            loaderError = null
            return@LaunchedEffect
        }
        loaderLoading = true
        loaderError = null
        val result = Nex.loaders.versionsFor(pendingLoader, version)
        loaderVersions = result.getOrDefault(emptyList())
        loaderVersion = loaderVersions.firstOrNull { it.stable }?.version ?: loaderVersions.firstOrNull()?.version
        loaderError = result.exceptionOrNull()?.message ?: if (loaderVersions.isEmpty()) {
            "No ${pendingLoader.label} build found for Minecraft $version"
        } else null
        loaderLoading = false
    }

    fun beginInstall() {
        val version = pendingVersion ?: return
        val loader = pendingLoader
        val chosenLoaderVersion = loaderVersion
        pendingVersion = null
        installing = true
        installMessage = null
        scope.launch {
            try {
                val instanceName = if (loader == LoaderType.VANILLA) version else "$version ${loader.label}"
                val instance = Nex.instances.create(
                    name = instanceName,
                    mcVersion = version,
                    loader = loader,
                    loaderVersion = chosenLoaderVersion
                )
                val result = Nex.minecraft.install(instance)
                if (!result.success) {
                    installMessage = result.message
                    return@launch
                }
                if (loader != LoaderType.VANILLA) {
                    val loaderResult = when (loader) {
                        LoaderType.FABRIC, LoaderType.QUILT -> Nex.loaders.installFabricLike(
                            instance.copy(loaderVersion = chosenLoaderVersion)
                        )
                        else -> Nex.loaders.installForge(instance)
                    }
                    Nex.instances.update(
                        instance.copy(
                            installed = true,
                            status = if (loaderResult.success) "Ready" else loaderResult.message
                        )
                    )
                    installMessage = loaderResult.message
                } else {
                    Nex.instances.update(instance.copy(installed = true, status = "Ready"))
                    installMessage = result.message
                }
            } finally {
                installing = false
                Nex.minecraft.clearProgress()
                Nex.instances.refreshInstalledFlags()
            }
        }
    }

    val installed = instances.filter { it.installed }
    val versions = manifest?.versions.orEmpty().filter { summary ->
        val typeOk = when (filter) {
            "release" -> summary.type == "release"
            "snapshot" -> summary.type == "snapshot"
            else -> true
        }
        typeOk && (query.isBlank() || summary.id.contains(query, true))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Game library",
                title = "Versions",
                subtitle = manifest?.latest?.release?.let { "Latest release $it - ${manifest?.versions?.size ?: 0} versions available" }
                    ?: "Official Mojang version manifest",
                trailing = {
                    CircleIconButton(
                        icon = Icons.Default.Refresh,
                        contentDescription = "Refresh manifest",
                        tint = MaterialTheme.colorScheme.primary
                    ) { scope.launch { Nex.minecraft.refreshManifest(force = true) } }
                }
            )
        }

        if (installing) {
            item {
                val p = progress
                NexCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Installing...",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    if (p != null) {
                        Spacer(Modifier.height(10.dp))
                        ProgressBar(progress = p.fraction, label = p.step, detail = "${(p.fraction * 100).toInt()}%")
                    }
                }
            }
        }

        if (installMessage != null) {
            item { InlineNotice(installMessage!!, tint = NexColors.Blue) }
        }

        if (installed.isNotEmpty()) {
            item { SectionTitle("Installed", "Installer", onOpenMods) }
            items(installed, key = { it.id }, contentType = { "instance" }) { instance ->
                InstalledCard(
                    instance = instance,
                    onOpen = { onOpenInstance(instance.id) },
                    onRepair = { repairTarget = instance },
                    onDelete = { deleteTarget = instance }
                )
            }
            item { Spacer(Modifier.height(6.dp)) }
        } else {
            item {
                EmptyState(
                    icon = Icons.Default.PlayArrow,
                    title = "Nothing installed yet",
                    subtitle = "Pick a Minecraft version below. Files are downloaded from Mojang and verified before use."
                )
            }
        }

        item { SectionTitle("Add a version") }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search versions, e.g. 1.20.1") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.04f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f)
                )
            )
        }

        item {
            SegmentedTabs(
                labels = listOf("Releases", "Snapshots", "All"),
                selectedIndex = when (filter) {
                    "snapshot" -> 1
                    "all" -> 2
                    else -> 0
                },
                onSelect = { index ->
                    filter = when (index) {
                        1 -> "snapshot"
                        2 -> "all"
                        else -> "release"
                    }
                }
            )
        }

        if (manifestError != null) {
            item { InlineNotice(manifestError!!, tint = NexColors.Red) }
        }

        if (versions.isEmpty() && !loading) {
            item {
                EmptyState(
                    icon = Icons.Default.Search,
                    title = "No versions match",
                    subtitle = "Try a different filter or search term."
                )
            }
        }

        items(versions, key = { it.id }, contentType = { "version" }) { summary ->
            VersionCard(summary) {
                pendingVersion = summary.id
                pendingLoader = LoaderType.VANILLA
                loaderVersion = null
                loaderVersions = emptyList()
            }
        }
    }

    val version = pendingVersion
    if (version != null) {
        AlertDialog(
            onDismissRequest = { if (!installing) pendingVersion = null },
            shape = RoundedCornerShape(26.dp),
            title = {
                Column {
                    Text(
                        "INSTALL",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Minecraft $version", style = MaterialTheme.typography.headlineSmall)
                }
            },
            text = {
                Column(modifier = Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                    Text("Mod loader", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(LoaderType.VANILLA, LoaderType.FABRIC, LoaderType.QUILT, LoaderType.FORGE, LoaderType.NEOFORGE)
                            .forEach { loader ->
                                FilterChip(
                                    selected = pendingLoader == loader,
                                    onClick = {
                                        pendingLoader = loader
                                        loaderVersion = null
                                    },
                                    label = { Text(loader.label) }
                                )
                            }
                    }
                    Spacer(Modifier.height(14.dp))
                    when {
                        loaderLoading -> LoadingRow("Loading ${pendingLoader.label} versions...")
                        loaderError != null -> InlineNotice(loaderError!!, tint = NexColors.Amber)
                        loaderVersions.isNotEmpty() -> {
                            Text("Loader build", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 210.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                loaderVersions.take(25).forEach { lv ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (loaderVersion == lv.version) {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                                } else {
                                                    Color.Transparent
                                                }
                                            )
                                            .clickable { loaderVersion = lv.version }
                                            .padding(horizontal = 10.dp, vertical = 11.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            lv.version,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            when {
                                                lv.version == loaderVersion -> "Selected"
                                                lv.stable -> "Stable"
                                                else -> "Beta"
                                            },
                                            color = if (lv.version == loaderVersion) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Files come from Mojang, Fabric, Quilt, Forge or NeoForge and are checked against their " +
                            "official SHA-1 hashes where published.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { beginInstall() },
                    enabled = !installing && (pendingLoader == LoaderType.VANILLA || loaderVersion != null ||
                        pendingLoader == LoaderType.FORGE || pendingLoader == LoaderType.NEOFORGE)
                ) { Text(if (installing) "Installing..." else "Install", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingVersion = null }) { Text("Cancel") }
            }
        )
    }

    val repair = repairTarget
    if (repair != null) {
        AlertDialog(
            onDismissRequest = { repairTarget = null },
            shape = RoundedCornerShape(26.dp),
            title = { Text("Repair ${repair.name}") },
            text = {
                Text(
                    "Every file is re-hashed and anything corrupt or missing is downloaded again. " +
                        "Your worlds, mods and settings are not touched."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    repairTarget = null
                    installing = true
                    scope.launch {
                        val result = Nex.minecraft.verify(repair)
                        installMessage = result.message
                        installing = false
                        Nex.instances.refreshInstalledFlags()
                    }
                }) { Text("Repair now") }
            },
            dismissButton = { TextButton(onClick = { repairTarget = null }) { Text("Cancel") } }
        )
    }

    val delete = deleteTarget
    if (delete != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(26.dp),
            title = { Text("Delete ${delete.name}") },
            text = {
                Text(
                    "This removes the instance folder (mods, configs, saves in this instance) and, when no other " +
                        "instance uses it, the shared Minecraft ${delete.mcVersion} client files."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        Nex.instances.delete(delete)
                        val stillUsed = Nex.instances.instances.value.any { it.mcVersion == delete.mcVersion }
                        if (!stillUsed) Nex.minecraft.deleteVersionFiles(delete.mcVersion)
                        installMessage = "${delete.name} deleted"
                    }
                }) { Text("Delete", color = NexColors.Red) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun InstalledCard(
    instance: Instance,
    onOpen: () -> Unit,
    onRepair: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.16f), NexColors.Card.copy(alpha = 0.95f))
                )
            )
            .clickable(onClick = onOpen)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Color.White.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    instance.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge(instance.mcVersion, NexColors.Blue)
                    StatusBadge(instance.loader.label, NexColors.Amber)
                    if (instance.status == "Ready") StatusBadge("Ready", NexColors.Emerald)
                }
            }
            IconButton(onClick = onRepair) {
                Icon(Icons.Default.Refresh, contentDescription = "Repair", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun VersionCard(summary: VersionSummary, onInstall: () -> Unit) {
    val release = summary.type == "release"
    val accent = if (release) NexColors.Emerald else NexColors.Amber
    NexCard(contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.08f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (release) "R" else "S",
                    color = accent,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    summary.id,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    listOf(
                        if (release) "Release" else "Snapshot",
                        Fmt.isoToMillis(summary.releaseTime).let { if (it > 0) Fmt.date(it) else "" }
                    ).filter { it.isNotBlank() }.joinToString("  -  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(13.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .clickable(onClick = onInstall)
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Text("Install", color = accent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
