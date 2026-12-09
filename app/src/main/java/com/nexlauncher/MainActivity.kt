package com.nexlauncher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.nexlauncher.core.Nex
import com.nexlauncher.ui.NexRoot
import com.nexlauncher.ui.theme.NexTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Nex.init(applicationContext)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            val settings by Nex.settings.settings.collectAsState()
            val view = LocalView.current
            // Status/navigation icons must stay legible in both palettes.
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !settings.darkTheme
                controller.isAppearanceLightNavigationBars = !settings.darkTheme
            }
            NexTheme(
                accent = settings.accentColor,
                dark = settings.darkTheme,
                uiScale = settings.uiScale
            ) {
                NexRoot()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        runCatching { Nex.refreshAll() }
    }
}
