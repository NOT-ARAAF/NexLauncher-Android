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
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.draw.shadow
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexlauncher.core.Nex
import com.nexlauncher.ui.theme.LauncherBackground
import com.nexlauncher.ui.theme.LocalDarkTheme

private data class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val destinations = listOf(
    Destination("home", "Home", Icons.Default.Home),
    Destination("versions", "Library", Icons.Default.List),
    Destination("installer", "Installer", Icons.Default.Build),
    Destination("wardrobe", "Cosmetics", Icons.Default.Face),
    Destination("downloads", "Downloads", Icons.Default.KeyboardArrowDown),
    Destination("accounts", "Accounts", Icons.Default.AccountCircle),
    Destination("settings", "Settings", Icons.Default.Settings)
)

/** Phone dock: four primary tabs plus the overflow hub. */
private val dockDestinations = listOf(
    Destination("home", "Home", Icons.Default.Home),
    Destination("versions", "Library", Icons.Default.List),
    Destination("installer", "Installer", Icons.Default.Build),
    Destination("wardrobe", "Cosmetics", Icons.Default.Face),
    Destination("more", "More", Icons.Default.MoreVert)
)

@Composable
fun NexRoot() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = destinations.any { it.route == route } || route == "more" ||
        route == "mods" || route == "setup"
    val settings by Nex.settings.settings.collectAsState()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val expanded = maxWidth >= 840.dp
        LauncherBackground(
            style = settings.backgroundStyle,
            posterId = settings.backgroundPoster
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (expanded) {
                    SideRail(
                        route = route,
                        modifier = Modifier
                            .width(104.dp)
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
                    Box(
                        modifier = Modifier.widthIn(max = 1040.dp).fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NexNavHost(
                            nav = nav,
                            modifier = Modifier.padding(
                                bottom = if (!expanded && showBar) 92.dp else 0.dp
                            )
                        )
                    }
                }
            }

            if (!expanded && showBar) {
                Dock(
                    route = route,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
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

/** Floating dock with a soft border, a blurred-looking shadow and a moving accent pill. */
@Composable
private fun Dock(
    route: String?,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit
) {
    val dark = LocalDarkTheme.current
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = 22.dp, shape = shape, clip = false)
            .clip(shape)
            .background(if (dark) Color(0xFF0C0B14).copy(alpha = 0.98f) else Color.White)
            .border(
                1.dp,
                if (dark) Color.White.copy(alpha = 0.07f) else MaterialTheme.colorScheme.outline,
                shape
            )
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        dockDestinations.forEach { destination ->
            DockItem(
                destination = destination,
                selected = route == destination.route,
                modifier = Modifier.weight(1f)
            ) { onSelect(destination.route) }
        }
    }
}

@Composable
private fun DockItem(
    destination: Destination,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val tint by animateColorAsState(
        if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        tween(180),
        label = "dock-tint"
    )
    val lift by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "dock-lift"
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .height(30.dp)
                .width(46.dp)
                .graphicsLayer { scaleX = 0.92f + 0.08f * lift; scaleY = 0.92f + 0.08f * lift }
                .clip(RoundedCornerShape(13.dp))
                .background(
                    if (selected) {
                        Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.62f)))
                    } else {
                        Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                destination.icon,
                contentDescription = destination.label,
                tint = tint,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            destination.label,
            fontSize = 9.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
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
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp)
            .clip(shape)
            .background(if (dark) Color(0xFF0C0B14).copy(alpha = 0.94f) else Color.White)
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
                        listOf(glowOfLocal(), MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("N", fontWeight = FontWeight.Black, color = Color(0xFF0B0716), fontSize = 18.sp)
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
                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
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
private fun glowOfLocal(): Color = com.nexlauncher.ui.theme.glowOf(MaterialTheme.colorScheme.primary)

@Composable
private fun NexNavHost(nav: NavHostController, modifier: Modifier = Modifier) {
    NavHost(
        navController = nav,
        startDestination = "home",
        modifier = modifier,
        enterTransition = {
            fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 }
        },
        exitTransition = { fadeOut(tween(150)) },
        popEnterTransition = { fadeIn(tween(200)) },
        popExitTransition = {
            fadeOut(tween(150)) + slideOutHorizontally(tween(220)) { it / 12 }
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
        // The old marketplace route now opens the single cosmetics library.
        composable("marketplace") {
            WardrobeScreen(onOpenMarketplace = { nav.navigate("wardrobe") })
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
