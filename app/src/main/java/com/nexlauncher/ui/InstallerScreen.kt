package com.nexlauncher.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Files2
import com.nexlauncher.core.Nex
import com.nexlauncher.data.ContentProject
import com.nexlauncher.data.ContentVersion
import com.nexlauncher.data.DownloadState
import com.nexlauncher.data.InstalledContent
import com.nexlauncher.data.Instance
import com.nexlauncher.data.WorldInfo
import com.nexlauncher.data.LoaderType
import com.nexlauncher.ui.theme.NexColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class InstallerTab(val label: String, val type: String, val icon: ImageVector) {
    MODS("Mods", "mod", Icons.Default.Build),
    MODPACKS("Modpacks", "modpack", Icons.Default.List),
    PACKS("Packs", "resourcepack", Icons.Default.Star),
    SHADERS("Shaders", "shader", Icons.Default.PlayArrow),
    WORLDS("Worlds", "world", Icons.Default.Place)
}

private val sortOptions = listOf("Popular" to "popular", "Updated" to "updated", "Newest" to "newest")
private val loaderOptions = listOf("fabric", "forge", "neoforge", "quilt")

/**
 * The single Installer destination. Five categories live inside this page; each one is wired
 * to the real backend (Modrinth search, verified downloads, world zip import).
 */
@Composable
fun InstallerScreen(onOpenVersions: () -> Unit) {
    val allInstances by Nex.instances.instances.collectAsState()
    val playable = allInstances.filter { it.installed }
    var selectedId by remember { mutableStateOf<String?>(null) }
    val target = playable.firstOrNull { it.id == selectedId } ?: playable.firstOrNull()

    var tabIndex by remember { mutableStateOf(0) }
    val tab = InstallerTab.entries[tabIndex]
    var query by remember { mutableStateOf("") }
    var mcFilter by remember(target?.id) { mutableStateOf(target?.mcVersion) }
    var loaderFilter by remember(target?.id) { mutableStateOf<String?>(null) }
    val current = target
    var sort by remember { mutableStateOf("popular") }
    var results by remember { mutableStateOf<List<ContentProject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var page by remember { mutableStateOf(0) }
    var detail by remember { mutableStateOf<ContentProject?>(null) }
    val scope = rememberCoroutineScope()
    val tasks by Nex.downloads.tasks.collectAsState()
    val manifest by Nex.minecraft.manifest.collectAsState()
    val context = LocalContext.current

    if (current == null) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            ScreenHeader(eyebrow = "NexLauncher", title = "Installer", subtitle = "Install Minecraft first")
            EmptyState(
                icon = Icons.Default.Build,
                title = "No installed instance",
                subtitle = "The installer adds content to an installed Minecraft version or modpack.",
                actionLabel = "Open versions",
                onAction = onOpenVersions
            )
        }
        return
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = "Importing world…"
            val result = withContext(Dispatchers.IO) {
                val tmp = File(context.cacheDir, "world-${System.currentTimeMillis()}.zip")
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    } ?: error("Could not read that file")
                }.mapCatching { Nex.installerRepo.importWorld(current.id, tmp).getOrThrow() }
                    .also { tmp.delete() }
            }
            message = result.fold({ "Imported world ${it.name}" }, { it.message ?: "Import failed" })
            refresh++
        }
    }

    LaunchedEffect(Unit) { Nex.minecraft.refreshManifest() }

    // Reset the list when the category or a filter changes; debounce typing.
    LaunchedEffect(tab, query, mcFilter, loaderFilter, sort, refresh, current.id) {
        if (tab == InstallerTab.WORLDS) return@LaunchedEffect
        page = 0
        loading = true
        error = null
        delay(if (query.isBlank()) 0 else 350)
        val loader = loaderFilter.takeIf { tab == InstallerTab.MODS || tab == InstallerTab.MODPACKS }
        val result = Nex.content.search(
            source = "modrinth",
            projectType = tab.type,
            query = query.trim(),
            gameVersion = mcFilter,
            loader = loader,
            sort = sort,
            offset = 0,
            limit = PAGE_SIZE
        )
        result.onSuccess { results = it }
            .onFailure {
                results = emptyList()
                error = it.message ?: "Could not reach Modrinth"
            }
        loading = false
    }

    fun loadMore() {
        if (loadingMore || loading) return
        loadingMore = true
        scope.launch {
            val next = page + 1
            val loader = loaderFilter.takeIf { tab == InstallerTab.MODS || tab == InstallerTab.MODPACKS }
            Nex.content.search(
                source = "modrinth",
                projectType = tab.type,
                query = query.trim(),
                gameVersion = mcFilter,
                loader = loader,
                sort = sort,
                offset = next * PAGE_SIZE,
                limit = PAGE_SIZE
            ).onSuccess { more ->
                results = (results + more).distinctBy { it.id }
                page = next
            }.onFailure { error = it.message }
            loadingMore = false
        }
    }

    val versions = remember(manifest) {
        manifest?.versions?.filter { it.type == "release" }?.take(14)?.map { it.id } ?: emptyList()
    }
    val installedItems = remember(current.id, tab, refresh) {
        if (tab == InstallerTab.MODPACKS) emptyList()
        else Nex.installerRepo.installed(current.id, tab.type)
    }
    val modpackInstances = remember(allInstances, refresh) {
        allInstances.filter { it.installed && !it.modpackProjectId.isNullOrBlank() }
    }
    val manualFiles = remember(current.id, tab, refresh) {
        Nex.installerRepo.untracked(current.id, tab.type)
    }
    var worldRename by remember { mutableStateOf<String?>(null) }
    var worldDelete by remember { mutableStateOf<String?>(null) }
    // Listed once per instance change instead of on every recomposition.
    val worldList = remember(current.id, refresh, tab) {
        if (tab == InstallerTab.WORLDS) Nex.installerRepo.worlds(current.id) else emptyList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "NexLauncher",
                title = "Installer",
                        subtitle = "${current.name} · Minecraft ${current.mcVersion} · ${current.loader.label}"
            )
        }

        if (playable.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(playable, key = { "inst-" + it.id }) { item ->
                        SelectPill(item.name, item.id == current.id) {
                            selectedId = item.id
                            refresh++
                        }
                    }
                }
            }
        }

        item {
            SegmentedTabs(
                labels = InstallerTab.entries.map { it.label },
                selectedIndex = tabIndex,
                onSelect = { tabIndex = it }
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = {
                    Text(
                        when (tab) {
                            InstallerTab.WORLDS -> "Search installed worlds"
                            else -> "Search ${tab.label.lowercase()} on Modrinth"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
            )
        }

        if (message != null) {
            item { InlineNotice(message!!, tint = NexColors.Blue) }
        }
        if (error != null) {
            item {
                InlineNotice(
                    error!!,
                    tint = NexColors.Amber,
                    icon = Icons.Default.Info
                )
            }
        }

        if (tab == InstallerTab.WORLDS) {
            worldsTabEntry(
                target = current,
                query = query,
                refresh = refresh,
                message = { message = it },
                onChanged = { refresh++ },
                scope = scope,
                picker = { importPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                renameTarget = worldRename,
                onRename = { worldRename = it },
                deleteTarget = worldDelete,
                onDelete = { worldDelete = it },
                worlds = worldList
            )
            return@LazyColumn
        }

        // ------------------------------------------------------------ filters
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SelectPill("Any version", mcFilter == null) { mcFilter = null }
                    (listOf(current.mcVersion) + versions).distinct().forEach { version ->
                        SelectPill(version, mcFilter == version) { mcFilter = version }
                    }
                }
                if (tab == InstallerTab.MODS || tab == InstallerTab.MODPACKS) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SelectPill("Any loader", loaderFilter == null) { loaderFilter = null }
                        loaderOptions.forEach { loader ->
                            SelectPill(loader.replaceFirstChar { it.uppercase() }, loaderFilter == loader) {
                                loaderFilter = loader
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sortOptions.forEach { (label, value) ->
                        SelectPill(label, sort == value) { sort = value }
                    }
                }
            }
        }

        // ------------------------------------------------------------ installed
        if (tab == InstallerTab.MODPACKS && modpackInstances.isNotEmpty()) {
            item { SectionTitle("Installed modpacks") }
            items(modpackInstances, key = { "mp-" + it.id }) { instance ->
                InstalledRow(
                    title = instance.name,
                    subtitle = "Minecraft ${instance.mcVersion} · ${instance.loader.label} · separate instance",
                    accent = NexColors.Violet,
                    onDelete = {
                        scope.launch {
                            val deleted = withContext(Dispatchers.IO) { Nex.instances.delete(instance) }
                            message = if (deleted) "Deleted ${instance.name}" else "Could not delete ${instance.name}"
                            refresh++
                        }
                    }
                )
            }
        }

        if (installedItems.isNotEmpty()) {
            item { SectionTitle("Installed here (${installedItems.size})") }
            items(installedItems, key = { "in-" + it.projectId + it.kind }) { item ->
                InstalledRow(
                    title = item.title,
                    subtitle = "${item.versionNumber} · ${item.fileName}",
                    accent = MaterialTheme.colorScheme.primary,
                    onUpdate = {
                        scope.launch {
                            message = "Checking ${item.title}…"
                            val result = Nex.installerRepo.update(current, item)
                            message = result.fold({ it }, { it.message ?: "Update failed" })
                            refresh++
                        }
                    },
                    onDelete = {
                        scope.launch {
                            val result = Nex.installerRepo.uninstall(current, item)
                            message = result.fold({ it }, { it.message ?: "Uninstall failed" })
                            refresh++
                        }
                    }
                )
            }
        }

        if (manualFiles.isNotEmpty()) {
            item { SectionTitle("Added by hand") }
            items(manualFiles, key = { "manual-" + it.absolutePath }) { file ->
                InstalledRow(
                    title = file.name,
                    subtitle = Fmt.bytes(file.length()) + " · not installed by the installer",
                    accent = NexColors.Amber,
                    onDelete = {
                        scope.launch {
                            val deleted = withContext(Dispatchers.IO) { file.delete() }
                            message = if (deleted) "Deleted ${file.name}" else "Could not delete ${file.name}"
                            refresh++
                        }
                    }
                )
            }
        }

        // ------------------------------------------------------------ browse
        item {
            SectionTitle(
                when (tab) {
                    InstallerTab.MODS -> "Browse mods"
                    InstallerTab.MODPACKS -> "Browse modpacks"
                    InstallerTab.PACKS -> "Browse resource packs"
                    InstallerTab.SHADERS -> "Browse shaders"
                    InstallerTab.WORLDS -> "Worlds"
                }
            )
        }

        if (loading && results.isEmpty()) {
            repeat(3) {
                item { LoadingCard() }
            }
        }

        if (!loading && results.isEmpty() && error == null) {
            item {
                EmptyState(
                    icon = Icons.Default.Search,
                    title = "No results",
                    subtitle = "Try another search, or clear the version and loader filters."
                )
            }
        }

        items(results, key = { "proj-" + it.id }) { project ->
            val installed = Nex.installerRepo.isInstalled(current.id, project.id)
            val active = tasks.firstOrNull {
                it.instanceId == current.id && it.title == project.title && !it.isTerminal
            }
            ProjectCard(
                project = project,
                installed = installed != null,
                progress = active?.progress,
                onClick = { detail = project }
            )
        }

        if (results.isNotEmpty()) {
            item {
                TextButton(
                    onClick = { loadMore() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loadingMore
                ) {
                    Text(if (loadingMore) "Loading…" else "Load more")
                }
            }
        }
    }

    if (detail != null) {
        ProjectSheet(
            project = detail!!,
            target = current,
            onDismiss = { detail = null },
            onChanged = { text ->
                message = text
                refresh++
            }
        )
    }
}

private const val PAGE_SIZE = 30

// ---------------------------------------------------------------- cards

@Composable
private fun ProjectCard(
    project: ContentProject,
    installed: Boolean,
    progress: Float?,
    onClick: () -> Unit
) {
    NexCard(onClick = onClick, contentPadding = 13.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProjectIcon(project.iconUrl, project.title)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        project.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (installed) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Installed",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    project.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append(countLabel(project.downloads)).append(" downloads")
                        if (project.author.isNotBlank()) append(" · ").append(project.author)
                        if (project.versions.isNotEmpty()) append(" · ").append(project.versions.take(3).joinToString(", "))
                        if (project.loaders.isNotEmpty()) append(" · ").append(project.loaders.joinToString(", "))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = NexColors.TextFaint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (progress != null) {
            Spacer(Modifier.height(9.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(3.dp))
            )
            Text(
                "Installing… ${(progress * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ProjectIcon(url: String?, title: String) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f)),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = title,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                title.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun InstalledRow(
    title: String,
    subtitle: String,
    accent: Color,
    onUpdate: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    NexCard(contentPadding = 13.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.CheckCircle, accent, size = 38.dp)
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onUpdate != null) {
                IconButton(onClick = onUpdate, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Update",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Uninstall",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun LoadingCard() {
    NexCard(contentPadding = 13.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.05f))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth(0.55f)
                        .height(11.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                )
            }
        }
    }
}

// ---------------------------------------------------------------- worlds

/**
 * Worlds category: Modrinth publishes no world project type, so this tab manages real world
 * folders (import zips, export, rename, delete). Nothing here is simulated.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.worldsTabEntry(
    target: Instance,
    query: String,
    refresh: Int,
    message: (String) -> Unit,
    onChanged: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    picker: () -> Unit,
    renameTarget: String?,
    onRename: (String?) -> Unit,
    deleteTarget: String?,
    onDelete: (String?) -> Unit,
    worlds: List<WorldInfo>
) {
    @Suppress("UNUSED_PARAMETER")
    val unusedRefresh = refresh
    val filtered = if (query.isBlank()) worlds else worlds.filter { it.name.contains(query, true) }

    item {
        NexCard(contentPadding = 15.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Default.Place, NexColors.Teal, size = 40.dp)
                Spacer(Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "${worlds.size} world${if (worlds.size == 1) "" else "s"} in ${target.name}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "Import a world zip. Existing worlds are never overwritten.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryAction(
                text = "Import world zip",
                icon = Icons.Default.Add,
                modifier = Modifier.fillMaxWidth(),
                onClick = picker
            )
        }
    }

    item {
        InlineNotice(
            "Modrinth has no world project type, so worlds cannot be browsed there. " +
                "Import a world zip you downloaded, or export and move worlds between instances.",
            tint = NexColors.Blue,
            icon = Icons.Default.Info
        )
    }

    if (filtered.isEmpty()) {
        item {
            EmptyState(
                icon = Icons.Default.Place,
                title = if (worlds.isEmpty()) "No worlds yet" else "No world matches",
                subtitle = if (worlds.isEmpty()) "Play Minecraft once, or import a world zip to get started."
                else "Clear the search to see every world in this instance."
            )
        }
    }

    items(filtered, key = { "world-" + it.dir.absolutePath }) { world ->
        NexCard(contentPadding = 13.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (world.icon != null) {
                        AsyncImage(
                            model = world.icon,
                            contentDescription = world.name,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Default.Place,
                            contentDescription = null,
                            tint = NexColors.Teal,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        world.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        Fmt.bytes(world.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    scope.launch {
                        val out = File(Nex.installerRepo.exportDir(), "${Files2.safeName(world.name)}.zip")
                        val result = withContext(Dispatchers.IO) {
                            Nex.installerRepo.exportWorld(target.id, world.name, out)
                        }
                        message(
                            result.fold(
                                { "Exported to ${it.absolutePath}" },
                                { "Export failed: ${it.message}" }
                            )
                        )
                    }
                }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = "Export",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = { onRename(world.name) }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.List,
                        contentDescription = "Rename",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(onClick = { onDelete(world.name) }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }

    item {
        Text(
            Nex.paths.savesDir(target.id).absolutePath,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }

    item {
    if (renameTarget != null) {
        val renaming = renameTarget!!
        var name by remember(renaming) { mutableStateOf(renaming) }
        AlertDialog(
            onDismissRequest = { onRename(null) },
            title = { Text("Rename world") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("World folder name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                Nex.installerRepo.renameWorld(target.id, renaming, name)
                            }
                            message(
                                result.fold(
                                    { "Renamed $renaming to ${it.name}" },
                                    { it.message ?: "Could not rename $renaming" }
                                )
                            )
                            onRename(null)
                            onChanged()
                        }
                    }
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { onRename(null) }) { Text("Cancel") } }
        )
    }
    }

    item {
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { onDelete(null) },
            title = { Text("Delete world?") },
            text = { Text("This deletes the whole folder «${deleteTarget}» from ${target.name}. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    val name = deleteTarget!!
                    scope.launch {
                        val removed = withContext(Dispatchers.IO) {
                            Nex.installerRepo.deleteWorld(target.id, name)
                        }
                        message(if (removed) "Deleted world $name" else "Could not delete $name")
                        onDelete(null)
                        onChanged()
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { onDelete(null) }) { Text("Cancel") } }
        )
    }
    }
}

// ---------------------------------------------------------------- detail

@Composable
private fun ProjectSheet(
    project: ContentProject,
    target: Instance,
    onDismiss: () -> Unit,
    onChanged: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var full by remember(project.id) { mutableStateOf<ContentProject?>(null) }
    var versions by remember(project.id) { mutableStateOf<List<ContentVersion>>(emptyList()) }
    var selected by remember(project.id) { mutableStateOf<ContentVersion?>(null) }
    var loading by remember(project.id) { mutableStateOf(true) }
    var error by remember(project.id) { mutableStateOf<String?>(null) }
    var busy by remember(project.id) { mutableStateOf(false) }
    var installed by remember(project.id) { mutableStateOf(Nex.installerRepo.isInstalled(target.id, project.id)) }
    val tasks by Nex.downloads.tasks.collectAsState()
    val active = tasks.firstOrNull {
        it.instanceId == target.id && it.title == project.title && !it.isTerminal &&
            it.state != DownloadState.COMPLETED
    }

    LaunchedEffect(project.id) {
        loading = true
        val detail = Nex.content.project("modrinth", project.id)
        full = detail.getOrNull()
        val loader = if (project.projectType == "mod") {
            Nex.content.loaderLabelFor(target.loader).takeIf { target.loader != LoaderType.VANILLA }
        } else null
        val list = Nex.content.versions("modrinth", project.id, target.mcVersion, loader)
            .getOrElse { emptyList() }
        versions = list
        selected = list.firstOrNull()
            ?: Nex.content.pickVersion("modrinth", project.id, target.mcVersion, loader)
        if (list.isEmpty()) {
            error = "No file of ${project.title} supports Minecraft ${target.mcVersion}" +
                if (loader != null) " on $loader" else ""
        }
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
                Text(
                    project.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProjectIcon((full ?: project).iconUrl, project.title)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            project.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            countLabel(project.downloads) + " downloads" +
                                if (project.author.isNotBlank()) " · by ${project.author}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = NexColors.TextFaint
                        )
                    }
                }

                val info = full
                if (info != null) {
                    if (info.categories.isNotEmpty()) {
                        Text(
                            info.categories.take(8).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (info.versions.isNotEmpty()) {
                        Text(
                            "Minecraft: " + info.versions.take(10).joinToString(", ") +
                                if (info.versions.size > 10) "…" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (info.loaders.isNotEmpty()) {
                        Text(
                            "Loaders: " + info.loaders.joinToString(", "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (info.gallery.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(info.gallery.take(6), key = { "shot-" + it }) { url ->
                                AsyncImage(
                                    model = url,
                                    contentDescription = "Screenshot",
                                    modifier = Modifier
                                        .size(width = 240.dp, height = 135.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }
                        }
                    }
                    if (info.body.isNotBlank()) {
                        Text(
                            stripMarkdown(info.body).take(4000),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (installed != null) {
                    InlineNotice(
                        "${installed!!.title} ${installed!!.versionNumber} is installed in ${target.name}.",
                        tint = MaterialTheme.colorScheme.primary,
                        icon = Icons.Default.CheckCircle
                    )
                }

                Text(
                    "Version for Minecraft ${target.mcVersion}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (loading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Loading versions…", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (error != null) {
                    InlineNotice(error!!, tint = NexColors.Amber)
                }
                versions.take(20).forEach { version ->
                    val isSelected = selected?.id == version.id
                    NexCard(
                        onClick = { selected = version },
                        contentPadding = 12.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                version.versionNumber.ifBlank { version.name },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${version.gameVersions.lastOrNull() ?: ""} · ${Fmt.bytes(version.fileSize)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = NexColors.TextFaint
                            )
                            if (isSelected) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
                if (versions.isEmpty() && !loading) {
                    Text(
                        "This project has no downloadable file for this instance. Try another Minecraft version or loader.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(modifier = Modifier.padding(16.dp)) {
                if (active != null) {
                    LinearProgressIndicator(
                        progress = { active.progress },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Installing ${active.title}… ${(active.progress * 100).toInt()}% " +
                            "(${Fmt.bytes(active.bytes)} / ${Fmt.bytes(active.total)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                }
                PrimaryAction(
                    text = when {
                        busy -> "Installing…"
                        installed != null -> "Reinstall"
                        else -> "Install to ${target.name}"
                    },
                    icon = Icons.Default.Add,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = selected != null && !loading && !busy,
                    loading = busy,
                    onClick = {
                        val version = selected ?: return@PrimaryAction
                        busy = true
                        scope.launch {
                            val result = Nex.installerRepo.install(target, project, version, withDependencies = true)
                            onChanged(result.fold({ it.message }, { it.message ?: "Install failed" }))
                            installed = Nex.installerRepo.isInstalled(target.id, project.id)
                            busy = false
                        }
                    }
                )
                if (installed != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                val item = installed ?: return@TextButton
                                scope.launch {
                                    val result = Nex.installerRepo.update(target, item)
                                    onChanged(result.fold({ it }, { it.message ?: "Update failed" }))
                                    installed = Nex.installerRepo.isInstalled(target.id, project.id)
                                }
                            }
                        ) { Text("Update") }
                        TextButton(
                            onClick = {
                                val item = installed ?: return@TextButton
                                scope.launch {
                                    val result = Nex.installerRepo.uninstall(target, item)
                                    onChanged(result.fold({ it }, { it.message ?: "Uninstall failed" }))
                                    installed = null
                                }
                            }
                        ) { Text("Uninstall") }
                    }
                }
            }
        }
    }
}

private fun countLabel(value: Long): String = when {
    value >= 1_000_000_000 -> String.format("%.1fB", value / 1_000_000_000.0)
    value >= 1_000_000 -> String.format("%.1fM", value / 1_000_000.0)
    value >= 1_000 -> String.format("%.1fK", value / 1_000.0)
    else -> value.toString()
}

private fun stripMarkdown(body: String): String = body
    .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
    .replace(Regex("<[^>]+>"), "")
    .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
    .replace(Regex("[#*_>`|]"), "")
    .replace(Regex("\\n{3,}"), "\n\n")
    .trim()
