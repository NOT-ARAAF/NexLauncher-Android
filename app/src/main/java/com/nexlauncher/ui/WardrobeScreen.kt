package com.nexlauncher.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nexlauncher.core.Nex
import com.nexlauncher.data.Cosmetic
import com.nexlauncher.data.CosmeticCatalogue
import com.nexlauncher.data.CosmeticKind
import com.nexlauncher.ui.theme.NexColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The cosmetics library: every bundled skin and cape, plus the ones the user imported.
 *
 * Ownership is local. A skin can be applied to the Minecraft profile (that is how it becomes
 * visible in game); a cape is a local preview because Java Edition has no public cape API.
 */
@Composable
fun WardrobeScreen(onOpenMarketplace: () -> Unit) {
    val state by Nex.wardrobe.state.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<Cosmetic?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val tabs = listOf("All", "Skins", "Capes", "Favorites")
    val kind = when (tab) {
        1 -> CosmeticKind.SKIN
        2 -> CosmeticKind.CAPE
        else -> null
    }
    val all = state.all()
    val results = all
        .filter { kind == null || it.kind == kind }
        .filter { tag == null || it.tags.contains(tag) }
        .filter {
            query.isBlank() ||
                it.name.contains(query.trim(), ignoreCase = true) ||
                it.description.contains(query.trim(), ignoreCase = true) ||
                it.tags.any { t -> t.contains(query.trim(), ignoreCase = true) }
        }
        .filter { tab != 3 || state.isFavorite(it.id) }
    val filters = CosmeticCatalogue.tags(kind)
    val recent = state.recent.mapNotNull { id -> all.firstOrNull { it.id == id } }.take(8)
    val equippedSkin = state.equippedIn(CosmeticKind.SKIN)
    val equippedCape = state.equippedIn(CosmeticKind.CAPE)

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Could not read that file")
                    val name = queryOrName(context, uri)
                    Nex.wardrobe.importSkin(name, bytes).getOrThrow()
                }
            }
            result.onSuccess {
                message = "${it.name} imported. It is in your Skins tab."
                tab = 1
            }.onFailure { message = it.message ?: "Import failed" }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 100.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "COSMETICS",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Wardrobe",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "${all.size} free items · ${state.owned.size} owned on this device",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                CircleIconButton(Icons.Default.Add, "Import a skin", onClick = { importPicker.launch(arrayOf("image/png", "image/jpeg")) })
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            EquippedStrip(
                skinName = equippedSkin?.name,
                capeName = equippedCape?.name,
                skinUrl = equippedSkin?.assetUrl,
                capeUrl = equippedCape?.assetUrl,
                model = equippedSkin?.model ?: "steve",
                onRemoveSkin = { Nex.wardrobe.unequip(CosmeticKind.SKIN) },
                onRemoveCape = { Nex.wardrobe.unequip(CosmeticKind.CAPE) }
            )
        }

        if (message != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NexColors.Emerald.copy(alpha = 0.10f))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = NexColors.Emerald, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        message!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Dismiss",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(14.dp)
                            .clickable { message = null }
                    )
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            SearchField(query, { query = it }, "Search skins and capes")
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEachIndexed { index, label ->
                    FilterChipCompact(label, tab == index) { tab = index }
                }
                Spacer(Modifier.width(4.dp))
                filters.take(12).forEach { filterTag ->
                    FilterChipCompact(CosmeticCatalogue.tagLabel(filterTag), tag == filterTag) {
                        tag = if (tag == filterTag) null else filterTag
                    }
                }
            }
        }

        if (recent.isNotEmpty() && query.isBlank() && tag == null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    SectionLabel("Recently used")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(recent, key = { "recent-" + it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.White.copy(alpha = 0.04f))
                                    .clickable { detail = item }
                                    .padding(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CosmeticThumb(item, Modifier.size(30.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    item.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Text(
                    "${results.size} items",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "All free",
                    style = MaterialTheme.typography.labelSmall,
                    color = NexColors.Emerald
                )
            }
        }

        items(results, key = { it.id }) { item ->
            CosmeticTile(
                item = item,
                owned = state.isOwned(item.id),
                equipped = state.equipped[item.kind] == item.id,
                favorite = state.isFavorite(item.id),
                onFavorite = { Nex.wardrobe.toggleFavorite(item.id) },
                onClick = {
                    Nex.wardrobe.touchRecent(item.id)
                    detail = item
                }
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(Modifier.height(6.dp))
            InlineNotice(
                "Skins apply to your Minecraft profile and show up in game. Java Edition has no " +
                    "public cape API, so capes are a local preview until a server or mod provides them.",
                tint = NexColors.Blue,
                icon = Icons.Default.Info
            )
        }
    }

    detail?.let { item ->
        CosmeticDetailDialog(
            item = item,
            owned = state.isOwned(item.id),
            equipped = state.equipped[item.kind] == item.id,
            favorite = state.isFavorite(item.id),
            skinUrl = if (item.kind == CosmeticKind.CAPE) equippedSkin?.assetUrl else item.assetUrl,
            capeUrl = if (item.kind == CosmeticKind.CAPE) item.assetUrl else equippedCape?.assetUrl,
            onDismiss = { detail = null },
            onFavorite = { Nex.wardrobe.toggleFavorite(item.id) },
            onAction = {
                val result = if (state.equipped[item.kind] == item.id) {
                    Nex.wardrobe.unequip(item.kind)
                    message = "${item.name} removed"
                    null
                } else {
                    Nex.wardrobe.install(item.id)
                    Nex.wardrobe.equip(item.id)
                }
                result?.onSuccess { message = "${item.name} equipped" }
                    ?.onFailure { message = it.message }
                detail = null
            },
            onDelete = if (item.imported) ({
                Nex.wardrobe.removeImported(item.id)
                message = "${item.name} deleted"
                detail = null
            }) else null
        )
    }
}

private fun queryOrName(context: android.content.Context, uri: Uri): String {
    val cursor = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
    val name = cursor?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    return (name ?: "Imported skin").substringBeforeLast('.').take(40)
}

/** Head-and-shoulders crop of a skin texture, or the cape panel, drawn crisply. */
@Composable
fun CosmeticThumb(item: Cosmetic, modifier: Modifier = Modifier) {
    val bitmap = rememberSkinBitmap(item.assetUrl)
    Canvas(modifier = modifier) {
        val image = bitmap ?: return@Canvas
        if (item.kind == CosmeticKind.CAPE) {
            drawImage(
                image = image,
                srcOffset = IntOffset(1, 1),
                srcSize = IntSize(10, 16),
                dstOffset = IntOffset(0, 0),
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.None
            )
            return@Canvas
        }
        val head = size.width * 0.62f
        val headX = (size.width - head) / 2f
        drawImage(
            image = image,
            srcOffset = IntOffset(8, 8),
            srcSize = IntSize(8, 8),
            dstOffset = IntOffset(headX.toInt(), (size.height * 0.08f).toInt()),
            dstSize = IntSize(head.toInt(), head.toInt()),
            filterQuality = FilterQuality.None
        )
        val bodyW = size.width * 0.72f
        val bodyH = size.height * 0.42f
        drawImage(
            image = image,
            srcOffset = IntOffset(20, 20),
            srcSize = IntSize(8, 12),
            dstOffset = IntOffset(((size.width - bodyW) / 2f).toInt(), (size.height * 0.58f).toInt()),
            dstSize = IntSize(bodyW.toInt(), bodyH.toInt()),
            filterQuality = FilterQuality.None
        )
    }
}

@Composable
private fun CosmeticTile(
    item: Cosmetic,
    owned: Boolean,
    equipped: Boolean,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onClick: () -> Unit
) {
    val accent = Color(item.palette.first())
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .border(
                1.dp,
                if (equipped) accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.06f),
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(accent.copy(alpha = 0.10f))
        ) {
            CosmeticThumb(item, Modifier.fillMaxSize())
            Icon(
                if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (favorite) "Remove favourite" else "Add favourite",
                tint = if (favorite) NexColors.Pink else Color.White.copy(alpha = 0.35f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(14.dp)
                    .clickable(onClick = onFavorite)
            )
            if (equipped) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(accent.copy(alpha = 0.9f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text("WORN", fontSize = 7.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF07120C))
                }
            } else if (!owned && !item.imported) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text("FREE", fontSize = 7.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            item.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            item.tags.firstOrNull()?.let { CosmeticCatalogue.tagLabel(it) } ?: item.kind.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun EquippedStrip(
    skinName: String?,
    capeName: String?,
    skinUrl: String?,
    capeUrl: String?,
    model: String,
    onRemoveSkin: () -> Unit,
    onRemoveCape: () -> Unit
) {
    NexCard(contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlayerPreview(
                skinUrl = skinUrl,
                capeUrl = capeUrl,
                model = model,
                modifier = Modifier.size(width = 70.dp, height = 92.dp),
                showFloor = false
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "EQUIPPED",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.3.sp),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    skinName ?: "No skin equipped",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    capeName ?: "No cape equipped",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (skinName != null) FilterChipCompact("Remove skin", false, onClick = onRemoveSkin)
                    if (capeName != null) FilterChipCompact("Remove cape", false, onClick = onRemoveCape)
                }
            }
        }
    }
}

@Composable
private fun CosmeticDetailDialog(
    item: Cosmetic,
    owned: Boolean,
    equipped: Boolean,
    favorite: Boolean,
    skinUrl: String?,
    capeUrl: String?,
    onDismiss: () -> Unit,
    onFavorite: () -> Unit,
    onAction: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0E131B))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "${item.kind.label.dropLast(1)} · ${item.modelLabel} model · free",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favourite",
                    tint = if (favorite) NexColors.Pink else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(19.dp)
                        .clickable(onClick = onFavorite)
                )
                Spacer(Modifier.width(10.dp))
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(19.dp)
                        .clickable(onClick = onDismiss)
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(
                                Color(item.palette.last()).copy(alpha = 0.22f),
                                Color(0xFF0B0F15)
                            )
                        )
                    )
            ) {
                RotatingPlayerPreview(
                    skinUrl = skinUrl,
                    capeUrl = capeUrl,
                    model = item.model,
                    modifier = Modifier.fillMaxSize()
                )
                Text(
                    "Drag to turn",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                item.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (item.tags.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    item.tags.joinToString("  ·  ") { CosmeticCatalogue.tagLabel(it) },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryAction(
                    text = when {
                        equipped -> "Remove"
                        owned -> "Equip"
                        else -> "Get and equip"
                    },
                    icon = if (equipped) Icons.Default.Face else Icons.Default.Check,
                    modifier = Modifier.weight(1f),
                    onClick = onAction
                )
                if (onDelete != null) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NexColors.Red.copy(alpha = 0.14f))
                            .clickable(onClick = onDelete),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = NexColors.Red, modifier = Modifier.size(19.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (item.kind == CosmeticKind.SKIN) {
                    "Applied to your selected Minecraft profile. Sign in with Microsoft to change the skin on your account."
                } else {
                    "Local preview only: Java Edition capes are not editable through Mojang's API."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
    }
}
