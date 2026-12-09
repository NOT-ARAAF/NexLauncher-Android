package com.nexlauncher.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Nex
import com.nexlauncher.data.Instance
import com.nexlauncher.data.InstalledFile
import com.nexlauncher.data.ModEntry
import com.nexlauncher.ui.theme.NexColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val contentTabs = listOf("Mods", "Packs", "Shaders")

@Composable
fun ModsScreen(onOpenVersions: () -> Unit) {
    val instances by Nex.instances.instances.collectAsState()
    val installed = instances.filter { it.installed }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableStateOf(0) }
    var refresh by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    val selected = installed.firstOrNull { it.id == selectedId } ?: installed.firstOrNull()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val instance = selected
        if (uri == null || instance == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = "Importing..."
            val result = withContext(Dispatchers.IO) {
                val displayName = displayName(context, uri) ?: "import-${System.currentTimeMillis()}.jar"
                val tmp = File(context.cacheDir, displayName)
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    }
                }.mapCatching {
                    val kind = when (tab) {
                        1 -> "resourcepack"
                        2 -> "shader"
                        else -> "mod"
                    }
                    Nex.mods.importJar(tmp, instance, kind).getOrThrow()
                }
            }
            message = result.fold(
                { "Imported $it into ${instance.name}" },
                { it.message ?: "Import failed" }
            )
            refresh++
        }
    }

    val instance = selected
    val mods = remember(instance?.id, refresh) { instance?.let { Nex.mods.mods(it) } ?: emptyList() }
    val packs = remember(instance?.id, refresh) {
        instance?.let { Nex.mods.resourcePacks(it) } ?: emptyList()
    }
    val shaders = remember(instance?.id, refresh) {
        instance?.let { Nex.mods.shaderPacks(it) } ?: emptyList()
    }
    val activeList = when (tab) {
        0 -> mods.size
        1 -> packs.size
        else -> shaders.size
    }
    val enabledCount = when (tab) {
        0 -> mods.count { it.enabled }
        1 -> packs.count { it.enabled }
        else -> shaders.count { it.enabled }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Instance content",
                title = "Mods",
                subtitle = instance?.let { "${it.name} - Minecraft ${it.mcVersion} - ${it.loader.label}" }
                    ?: "No installed instance yet"
            )
        }

        if (installed.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.Build,
                    title = "Install Minecraft first",
                    subtitle = "Mods, resource packs and shaders belong to an installed instance.",
                    actionLabel = "Open versions",
                    onAction = onOpenVersions
                )
            }
            return@LazyColumn
        }

        if (installed.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(installed, key = { "pick-" + it.id }) { item ->
                        val active = item.id == instance?.id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    else Color.White.copy(alpha = 0.05f)
                                )
                                .clickable {
                                    selectedId = item.id
                                    refresh++
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                item.name,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        item {
            NexCard(contentPadding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = when (tab) {
                            0 -> Icons.Default.Build
                            1 -> Icons.Default.List
                            else -> Icons.Default.List
                        },
                        accent = when (tab) {
                            0 -> NexColors.Violet
                            1 -> NexColors.Blue
                            else -> NexColors.Teal
                        },
                        size = 44.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            when (tab) {
                                0 -> "$enabledCount of $activeList mods active"
                                1 -> "$enabledCount of $activeList packs active"
                                else -> "$enabledCount of $activeList shaders active"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            "Imported files live in app-private storage for this instance.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                PrimaryAction(
                    text = when (tab) {
                        0 -> "Import mod jar"
                        1 -> "Import resource pack"
                        else -> "Import shader pack"
                    },
                    icon = Icons.Default.Add,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        importer.launch(
                            when (tab) {
                                1 -> arrayOf("application/zip", "*/*")
                                2 -> arrayOf("application/zip", "*/*")
                                else -> arrayOf("application/java-archive", "*/*")
                            }
                        )
                    }
                )
            }
        }

        item {
            SegmentedTabs(
                labels = contentTabs,
                selectedIndex = tab,
                onSelect = {
                    tab = it
                    refresh++
                }
            )
        }

        if (message != null) {
            item { InlineNotice(message!!, tint = NexColors.Blue) }
        }

        if (activeList == 0) {
            item {
                EmptyState(
                    icon = Icons.Default.Build,
                    title = when (tab) {
                        0 -> "No mods yet"
                        1 -> "No resource packs"
                        else -> "No shader packs"
                    },
                    subtitle = "Use the import button above to bring in a file from your device."
                )
            }
        }

        when (tab) {
            0 -> items(mods, key = { "mod-" + it.path }, contentType = { "mod" }) { mod ->
                ModCard(
                    mod = mod,
                    onToggle = {
                        if (Nex.mods.toggle(mod)) {
                            message = "${mod.name} ${if (mod.enabled) "disabled" else "enabled"}"
                        } else {
                            message = "Could not rename ${mod.fileName}"
                        }
                        refresh++
                    },
                    onDelete = {
                        message = if (Nex.mods.delete(mod.path)) "${mod.name} deleted" else "Could not delete ${mod.fileName}"
                        refresh++
                    }
                )
            }
            else -> items(
                if (tab == 1) packs else shaders,
                key = { "pack-" + it.path },
                contentType = { "pack" }
            ) { file ->
                PackCard(
                    file = file,
                    onToggle = {
                        if (Nex.mods.toggleInstalledFile(file)) {
                            message = "${file.name} ${if (file.enabled) "disabled" else "enabled"}"
                        } else {
                            message = "Could not rename ${file.name}"
                        }
                        refresh++
                    },
                    onDelete = {
                        message = if (Nex.mods.delete(file.path)) "${file.name} deleted" else "Could not delete ${file.name}"
                        refresh++
                    }
                )
            }
        }

        item {
            val folder = when (tab) {
                0 -> Nex.paths.modsDir(instance?.id ?: "")
                1 -> Nex.paths.resourcePacksDir(instance?.id ?: "")
                else -> Nex.paths.shaderPacksDir(instance?.id ?: "")
            }
            Text(
                folder.absolutePath,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@Composable
private fun ModCard(mod: ModEntry, onToggle: () -> Unit, onDelete: () -> Unit) {
    val accent = if (mod.enabled) MaterialTheme.colorScheme.primary else NexColors.TextFaint
    NexCard(contentPadding = 13.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.26f), accent.copy(alpha = 0.06f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    mod.name.take(1).uppercase(),
                    color = accent,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    mod.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (mod.enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(
                        mod.loader,
                        if (mod.version.isNotBlank()) "v${mod.version}" else "",
                        Fmt.bytes(mod.size)
                    ).filter { it.isNotBlank() }.joinToString("  -  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (mod.issues.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        mod.issues.first(),
                        style = MaterialTheme.typography.labelSmall,
                        color = NexColors.Amber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Switch(checked = mod.enabled, onCheckedChange = { onToggle() })
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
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

@Composable
private fun PackCard(file: InstalledFile, onToggle: () -> Unit, onDelete: () -> Unit) {
    val accent = if (file.enabled) MaterialTheme.colorScheme.primary else NexColors.TextFaint
    NexCard(contentPadding = 13.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.List, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    file.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (file.enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    Fmt.bytes(file.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = file.enabled, onCheckedChange = { onToggle() })
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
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

private fun displayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()
}
