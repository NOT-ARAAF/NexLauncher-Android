package com.nexlauncher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexlauncher.ui.theme.LauncherBackground
import com.nexlauncher.ui.theme.LocalDarkTheme

private data class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val destinations = listOf(
    Destination("home", "Home", Icons.Default.Home),
    Destination("versions", "Versions", Icons.Default.List),
    Destination("installer", "Installer", Icons.Default.Build),
    Destination("wardrobe", "Wardrobe", Icons.Default.Face),
    Destination("marketplace", "Market", Icons.Default.ShoppingCart),
    Destination("downloads", "Downloads", Icons.Default.KeyboardArrowDown),
    Destination("accounts", "Accounts", Icons.Default.AccountCircle),
    Destination("settings", "Settings", Icons.Default.Settings)
)

/** Phone bottom bar: five primary tabs plus an overflow hub for the rest. */
private val phoneDestinations = listOf(
    Destination("home", "Home", Icons.Default.Home),
    Destination("versions", "Versions", Icons.Default.List),
    Destination("installer", "Installer", Icons.Default.Build),
    Destination("wardrobe", "Wardrobe", Icons.Default.Face),
    Destination("more", "More", Icons.Default.MoreVert)
)

@Composable
fun NexRoot() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = destinations.any { it.route == route } || route == "more" || route == "mods" ||
        route == "setup"

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val expanded = maxWidth >= 840.dp
        LauncherBackground {
            Row(modifier = Modifier.fillMaxSize()) {
                if (expanded) {
                    SideRail(
                        route = route,
                        modifier = Modifier
                            .width(102.dp)
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.systemBars)
                    ) { target -> navigate(nav, route, target) }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.systemBars)
                ) {
                    Box(modifier = Modifier.widthIn(max = 1040.dp).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        NexNavHost(
                            nav = nav,
                            modifier = Modifier.padding(
                                bottom = if (!expanded && showBar) 88.dp else 0.dp
                            )
                        )
                    }
                }
            }

            if (!expanded && showBar) {
                FloatingBar(
                    route = route,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) { target -> navigate(nav, route, target) }
            }
        }
    }
}

private fun navigate(nav: NavHostController, current: String?, target: String) {
    if (current == target) return
    nav.navigate(target) {
        popUpTo("home") { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun FloatingBar(
    route: String?,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit
) {
    val dark = LocalDarkTheme.current
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (dark) Color(0xFF0E131C).copy(alpha = 0.97f) else Color.White)
            .border(1.dp, if (dark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outline, shape)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        phoneDestinations.forEach { destination ->
            BarItem(
                destination = destination,
                selected = route == destination.route,
                modifier = Modifier.weight(1f)
            ) { onSelect(destination.route) }
        }
    }
}

@Composable
private fun BarItem(
    destination: Destination,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val tint by animateColorAsState(
        if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        tween(200),
        label = "nav-tint"
    )
    val pill by animateColorAsState(
        if (selected) accent.copy(alpha = 0.14f) else Color.Transparent,
        tween(200),
        label = "nav-pill"
    )
    val lift by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
        label = "nav-scale"
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .height(28.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(pill)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                destination.icon,
                contentDescription = destination.label,
                tint = tint,
                modifier = Modifier.size(19.dp).graphicsLayer { scaleX = lift; scaleY = lift }
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            destination.label,
            fontSize = 9.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
    }
}

@Composable
private fun SideRail(
    route: String?,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit
) {
    val dark = LocalDarkTheme.current
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp)
            .clip(shape)
            .background(if (dark) Color(0xFF0E131C).copy(alpha = 0.9f) else Color.White)
            .border(1.dp, if (dark) Color.White.copy(alpha = 0.07f) else MaterialTheme.colorScheme.outline, shape)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("N", fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onPrimary, fontSize = 17.sp)
        }
        Spacer(Modifier.height(18.dp))
        destinations.forEach { destination ->
            val selected = route == destination.route
            val tint by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                tween(200),
                label = "rail-tint"
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f) else Color.Transparent)
                    .clickable { onSelect(destination.route) }
                    .padding(vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    destination.icon,
                    contentDescription = destination.label,
                    tint = tint,
                    modifier = Modifier.size(21.dp)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    destination.label,
                    fontSize = 9.5.sp,
                    color = tint,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun NexNavHost(nav: NavHostController, modifier: Modifier = Modifier) {
    NavHost(
        navController = nav,
        startDestination = "home",
        modifier = modifier,
        enterTransition = {
            fadeIn(tween(240)) + slideInHorizontally(tween(260)) { it / 14 }
        },
        exitTransition = { fadeOut(tween(160)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = {
            fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 14 }
        }
    ) {
        composable("home") {
            HomeScreen(
                onOpenVersions = { nav.navigate("versions") },
                onOpenAccounts = { nav.navigate("accounts") },
                onOpenSettings = { nav.navigate("settings") },
                onOpenMods = { nav.navigate("installer") },
                onOpenDownloads = { nav.navigate("downloads") },
                onOpenInstance = { id -> nav.navigate("instance/$id") },
                onOpenWardrobe = { nav.navigate("wardrobe") },
                onOpenMarketplace = { nav.navigate("marketplace") },
                onOpenSetup = { nav.navigate("setup") }
            )
        }
        composable("setup") {
            SetupScreen(
                onOpenAccounts = { nav.navigate("accounts") },
                onOpenVersions = { nav.navigate("versions") },
                onOpenInstance = { id -> nav.navigate("instance/$id") }
            )
        }
        composable("versions") {
            VersionsScreen(
                onOpenInstance = { id -> nav.navigate("instance/$id") },
                onOpenMods = { nav.navigate("installer") }
            )
        }
        composable("installer") {
            InstallerScreen(onOpenVersions = { nav.navigate("versions") })
        }
        // Per-instance file manager (import a jar, toggle a mod, delete a file).
        composable("mods") {
            ModsScreen(onOpenVersions = { nav.navigate("versions") })
        }
        composable("downloads") { DownloadsScreen() }
        composable("wardrobe") {
            WardrobeScreen(onOpenMarketplace = { nav.navigate("marketplace") })
        }
        composable("marketplace") {
            MarketplaceScreen(onOpenWardrobe = { nav.navigate("wardrobe") })
        }
        composable("more") {
            MoreScreen(
                onOpenMarketplace = { nav.navigate("marketplace") },
                onOpenWardrobe = { nav.navigate("wardrobe") },
                onOpenDownloads = { nav.navigate("downloads") },
                onOpenAccounts = { nav.navigate("accounts") },
                onOpenSettings = { nav.navigate("settings") }
            )
        }
        composable("accounts") { AccountsScreen() }
        composable("settings") { SettingsScreen() }
        composable(
            route = "instance/{id}",
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { entry ->
            val id = entry.arguments?.getString("id") ?: ""
            InstanceDetailScreen(
                instanceId = id,
                onBack = { nav.popBackStack() },
                onOpenMods = { nav.navigate("mods") },
                onOpenVersions = { nav.navigate("versions") },
                onOpenGameSettings = { nav.navigate("instance/$id/gamesettings") }
            )
        }
        composable(
            route = "instance/{id}/gamesettings",
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { entry ->
            val id = entry.arguments?.getString("id") ?: ""
            InGameSettingsScreen(instanceId = id, onBack = { nav.popBackStack() })
        }
    }
}
