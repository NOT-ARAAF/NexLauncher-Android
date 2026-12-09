package com.nexlauncher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.nexlauncher.ui.theme.NexColors

/** Compact overflow hub used by the phone layout, where the bottom bar only fits five tabs. */
@Composable
fun MoreScreen(
    onOpenMarketplace: () -> Unit,
    onOpenWardrobe: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenSettings: () -> Unit
) {
    data class Entry(val title: String, val subtitle: String, val icon: ImageVector, val accent: Color, val onClick: () -> Unit)

    val entries = listOf(
        Entry("Marketplace", "Free skins and capes", Icons.Default.ShoppingCart, NexColors.Violet, onOpenMarketplace),
        Entry("Wardrobe", "Equipped cosmetics and inventory", Icons.Default.Face, NexColors.Emerald, onOpenWardrobe),
        Entry("Downloads", "Active and finished transfers", Icons.Default.KeyboardArrowDown, NexColors.Amber, onOpenDownloads),
        Entry("Accounts", "Microsoft sign-in and profiles", Icons.Default.AccountCircle, NexColors.Teal, onOpenAccounts),
        Entry("Settings", "Launcher preferences", Icons.Default.Settings, NexColors.Blue, onOpenSettings)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Navigate",
                title = "More",
                subtitle = "Everything the bottom bar does not show"
            )
        }
        items(entries.size) { index ->
            val entry = entries[index]
            NexCard(onClick = entry.onClick, contentPadding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(entry.icon, entry.accent, size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            entry.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            entry.subtitle,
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
    }
}
