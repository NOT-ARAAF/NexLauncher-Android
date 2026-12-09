package com.nexlauncher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ShoppingCart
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nexlauncher.core.Nex
import com.nexlauncher.data.Cosmetic
import com.nexlauncher.data.CosmeticCatalogue
import com.nexlauncher.data.CosmeticKind
import com.nexlauncher.ui.theme.LocalDarkTheme
import com.nexlauncher.ui.theme.NexColors

/**
 * Wardrobe: the equipped outfit on top, then the locally owned catalogue.
 *
 * Everything shown here is stored on this device and rendered from textures bundled with the
 * APK. NexLauncher does not claim account-wide ownership, so items are labelled local.
 */
@Composable
fun WardrobeScreen(onOpenMarketplace: () -> Unit) {
    val state by Nex.wardrobe.state.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }

    val tabs = listOf("All", "Capes", "Skins")
    val kindFilter = when (tab) {
        1 -> CosmeticKind.CAPE
        2 -> CosmeticKind.SKIN
        else -> null
    }
    val owned = CosmeticCatalogue.items.filter { state.isOwned(it.id) }
    val listed = CosmeticCatalogue.search("", kindFilter).filter { !state.isOwned(it.id) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            ScreenHeader(
                eyebrow = "Cosmetics",
                title = "Wardrobe",
                subtitle = "${owned.size} owned · stored on this device",
                trailing = {
                    CircleIconButton(Icons.Default.ShoppingCart, "Open marketplace", onClick = onOpenMarketplace)
                }
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            EquippedPanel(
                state = state,
                onUnequip = { kind ->
                    Nex.wardrobe.unequip(kind)
                    message = "Removed ${kind.label.dropLast(1).lowercase()}"
                }
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            InlineNotice(
                "Cosmetics are local previews. Minecraft only renders a cape or skin for other players " +
                    "through a server or mod, so NexLauncher never pretends these are synced to your account.",
                tint = NexColors.Blue,
                icon = Icons.Default.Info
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Spacer(Modifier.height(4.dp))
                SegmentedTabs(labels = tabs, selectedIndex = tab, onSelect = { tab = it })
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                SectionTitle("Owned")
                if (owned.isEmpty()) {
                    Text(
                        "Nothing installed yet. Everything in the marketplace is free.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(owned, key = { "owned-" + it.id }) { item ->
            CosmeticCard(
                item = item,
                owned = true,
                equipped = state.equipped[item.kind] == item.id,
                onAction = {
                    if (state.equipped[item.kind] == item.id) {
                        Nex.wardrobe.unequip(item.kind)
                        message = "Removed ${item.name}"
                    } else {
                        Nex.wardrobe.equip(item.id).onFailure { message = it.message }
                            .onSuccess { message = "Equipped ${item.name}" }
                    }
                }
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                SectionTitle("Available", "Marketplace", onOpenMarketplace)
            }
        }

        items(listed, key = { "free-" + it.id }) { item ->
            CosmeticCard(
                item = item,
                owned = false,
                equipped = false,
                onAction = {
                    Nex.wardrobe.install(item.id)
                    Nex.wardrobe.equip(item.id)
                    message = "Installed and equipped ${item.name}"
                }
            )
        }

        if (message != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Spacer(Modifier.height(6.dp))
                    InlineNotice(message!!, tint = NexColors.Emerald, icon = Icons.Default.Check)
                }
            }
        }
    }
}

@Composable
private fun EquippedPanel(
    state: com.nexlauncher.data.WardrobeStore.State,
    onUnequip: (CosmeticKind) -> Unit
) {
    val skin = state.equippedIn(CosmeticKind.SKIN)
    val cape = state.equippedIn(CosmeticKind.CAPE)
    val accent = MaterialTheme.colorScheme.primary

    NexCard(contentPadding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.06f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (skin != null) {
                    AsyncImage(
                        model = skin.assetUrl,
                        contentDescription = skin.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.Face, contentDescription = null, tint = accent, modifier = Modifier.size(34.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("EQUIPPED", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp), color = accent)
                Spacer(Modifier.height(2.dp))
                Text(
                    skin?.name ?: "No skin equipped",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    cape?.name ?: "No cape equipped",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (cape != null) {
                AsyncImage(
                    model = cape.assetUrl,
                    contentDescription = cape.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .width(66.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            }
        }
        if (skin != null || cape != null) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (skin != null) {
                    TinyAction("Remove skin") { onUnequip(CosmeticKind.SKIN) }
                }
                if (cape != null) {
                    TinyAction("Remove cape") { onUnequip(CosmeticKind.CAPE) }
                }
            }
        }
    }
}

@Composable
private fun TinyAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = if (LocalDarkTheme.current) 0.05f else 0.7f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

@Composable
internal fun CosmeticCard(
    item: Cosmetic,
    owned: Boolean,
    equipped: Boolean,
    onAction: () -> Unit
) {
    val accent = Color(item.palette.first())
    val shape = RoundedCornerShape(20.dp)
    val lift by animateFloatAsState(if (owned) 1f else 0.985f, tween(200), label = "cosmetic-lift")
    val frame by animateColorAsState(
        if (equipped) accent.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.08f),
        tween(220),
        label = "cosmetic-frame"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (LocalDarkTheme.current) NexColors.Card.copy(alpha = 0.94f) else MaterialTheme.colorScheme.surface)
            .border(1.dp, frame, shape)
            .clickable(onClick = onAction)
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (item.kind == CosmeticKind.CAPE) 1.6f else 1f)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.05f)))),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = item.assetUrl,
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(if (item.kind == CosmeticKind.CAPE) 2f else 1f)
            )
            if (equipped) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.9f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF08120C), modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Worn", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF08120C))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            item.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            if (owned) (if (equipped) "Tap to remove" else "Tap to wear") else "Free · tap to get",
            style = MaterialTheme.typography.labelSmall,
            color = if (owned) MaterialTheme.colorScheme.onSurfaceVariant else accent,
            maxLines = 1
        )
    }
}
