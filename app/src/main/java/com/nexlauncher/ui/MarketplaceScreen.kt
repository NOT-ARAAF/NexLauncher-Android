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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
 * Free marketplace for the bundled cosmetics.
 *
 * There is no checkout and no server inventory: every item is free, is already inside the app
 * and becomes owned on this device when installed. Mods, modpacks and shaders live in the
 * Content/Mods screen, which is backed by Modrinth and CurseForge.
 */
@Composable
fun MarketplaceScreen(onOpenWardrobe: () -> Unit) {
    val state by Nex.wardrobe.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var category by remember { mutableIntStateOf(0) }
    var banner by remember { mutableStateOf<String?>(null) }

    val categories = listOf("All", "Capes", "Skins")
    val kind = when (category) {
        1 -> CosmeticKind.CAPE
        2 -> CosmeticKind.SKIN
        else -> null
    }
    val results = CosmeticCatalogue.search(query, kind)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Free",
                title = "Marketplace",
                subtitle = "Skins and capes bundled with NexLauncher · no payments, ever",
                trailing = {
                    CircleIconButton(Icons.Default.Face, "Open wardrobe", onClick = onOpenWardrobe)
                }
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text("Search skins and capes") },
                shape = RoundedCornerShape(16.dp)
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { label ->
                    val index = categories.indexOf(label)
                    SelectPill(label, category == index) { category = index }
                }
            }
        }

        if (banner != null) {
            item { InlineNotice(banner!!, tint = NexColors.Emerald, icon = Icons.Default.Check) }
        }

        item {
            Text(
                "${results.size} free items",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (results.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.Search,
                    title = "Nothing matches",
                    subtitle = "Try another word, or clear the category filter."
                )
            }
        }

        items(results, key = { it.id }) { item ->
            MarketplaceRow(
                item = item,
                owned = state.isOwned(item.id),
                equipped = state.equipped[item.kind] == item.id,
                onInstall = {
                    Nex.wardrobe.install(item.id)
                    banner = "${item.name} added to your wardrobe (stored on this device)."
                },
                onEquip = {
                    Nex.wardrobe.install(item.id)
                    Nex.wardrobe.equip(item.id).onSuccess {
                        banner = "${item.name} equipped. Open the wardrobe to manage it."
                    }.onFailure { banner = it.message }
                }
            )
        }

        item {
            InlineNotice(
                "Cosmetics are rendered from textures that ship with the app, so they work offline. " +
                    "Other players only see a skin or cape when a server or mod provides it — NexLauncher " +
                    "does not fake account-wide ownership or sync.",
                tint = NexColors.Blue
            )
        }
    }
}

@Composable
private fun MarketplaceRow(
    item: Cosmetic,
    owned: Boolean,
    equipped: Boolean,
    onInstall: () -> Unit,
    onEquip: () -> Unit
) {
    val accent = Color(item.palette.first())
    NexCard(contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(width = 74.dp, height = 74.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.06f)))),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = item.assetUrl,
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().padding(6.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "FREE",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = 0.15f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                Text(
                    item.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!owned) {
                        MarketButton("Install", accent, onInstall)
                    } else if (!equipped) {
                        MarketButton("Equip", accent, onEquip)
                    } else {
                        Text(
                            "Equipped",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent
                        )
                    }
                    Text(
                        item.kind.label.dropLast(1),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MarketButton(label: String, accent: Color, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = Color(0xFF08120C),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    )
}
