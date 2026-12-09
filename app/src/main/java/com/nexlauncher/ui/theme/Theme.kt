package com.nexlauncher.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object NexColors {
    // Dark canvas
    val Ink = Color(0xFF070A0F)
    val InkDeep = Color(0xFF04060A)
    val InkElevated = Color(0xFF0B0F16)
    val Card = Color(0xFF11161F)
    val CardHigh = Color(0xFF171E2A)
    val Stroke = Color(0x16FFFFFF)
    val Text = Color(0xFFF1F5FC)
    val TextDim = Color(0xFF97A5BA)
    val TextFaint = Color(0xFF63718A)

    // Accents
    val Emerald = Color(0xFF3BE08A)
    val Mint = Color(0xFF8BFFD0)
    val Teal = Color(0xFF2BD4C8)
    val Blue = Color(0xFF6FA8FF)
    val Violet = Color(0xFFB08CFF)
    val Amber = Color(0xFFFFC65C)
    val Red = Color(0xFFFF7070)
    val Pink = Color(0xFFFF8FC7)

    // Light canvas
    val LightBackground = Color(0xFFF2F5FA)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceHigh = Color(0xFFE9EEF7)
    val LightOutline = Color(0xFFDCE3EE)
    val LightText = Color(0xFF0C1220)
    val LightTextDim = Color(0xFF5A677D)
}

/** Whether the active palette is dark; used by backgrounds and the shell. */
val LocalDarkTheme = staticCompositionLocalOf { true }

/** Accent color in use, so nested components can tint glows without a parameter. */
val LocalAccent = staticCompositionLocalOf { NexColors.Emerald }

/** Shared spacing/radius tokens so screens stay visually consistent. */
object NexDimens {
    val pagePadding = 18.dp
    val cardRadius = 24.dp
    val innerRadius = 18.dp
    val controlRadius = 16.dp
    val sectionGap = 18.dp
}

private val AppTypography = Typography(
    displayLarge = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.2).sp),
    displaySmall = TextStyle(fontSize = 33.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontSize = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontSize = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp)
)

/** Bright leading stop for accent gradients. */
fun glowOf(accent: Color): Color = lerp(accent, Color.White, 0.3f)

@Composable
fun NexTheme(
    accent: Long,
    dark: Boolean = true,
    uiScale: Float = 1f,
    content: @Composable () -> Unit
) {
    val accentColor = Color(accent)
    val colorScheme = if (dark) {
        darkColorScheme(
            primary = accentColor,
            onPrimary = Color(0xFF04120A),
            primaryContainer = accentColor.copy(alpha = 0.18f),
            onPrimaryContainer = accentColor,
            secondary = NexColors.Teal,
            onSecondary = Color(0xFF04201E),
            background = NexColors.Ink,
            onBackground = NexColors.Text,
            surface = NexColors.Card,
            onSurface = NexColors.Text,
            surfaceVariant = NexColors.CardHigh,
            onSurfaceVariant = NexColors.TextDim,
            outline = Color(0xFF2A3444),
            error = NexColors.Red
        )
    } else {
        lightColorScheme(
            primary = lerp(accentColor, Color(0xFF0B3D28), 0.28f),
            onPrimary = Color.White,
            primaryContainer = accentColor.copy(alpha = 0.16f),
            onPrimaryContainer = Color(0xFF07200F),
            secondary = Color(0xFF1E8F86),
            onSecondary = Color.White,
            background = NexColors.LightBackground,
            onBackground = NexColors.LightText,
            surface = NexColors.LightSurface,
            onSurface = NexColors.LightText,
            surfaceVariant = NexColors.LightSurfaceHigh,
            onSurfaceVariant = NexColors.LightTextDim,
            outline = NexColors.LightOutline,
            error = Color(0xFFD64545)
        )
    }

    val density = LocalDensity.current
    val scale = uiScale.coerceIn(0.8f, 1.35f)
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale, density.fontScale * scale),
        LocalDarkTheme provides dark,
        LocalAccent provides accentColor
    ) {
        MaterialTheme(colorScheme = colorScheme, typography = AppTypography, content = content)
    }
}

/**
 * Static, layered gradient background: a deep base gradient, an accent aurora in the
 * top corner and a cool glow at the bottom. Brushes are cached, so scrolling never
 * re-creates them and nothing animates per frame.
 */
@Composable
fun LauncherBackground(dark: Boolean = LocalDarkTheme.current, content: @Composable () -> Unit) {
    val accent = LocalAccent.current
    val base = if (dark) NexColors.Ink else NexColors.LightBackground
    val top = if (dark) Color(0xFF0C121C) else Color(0xFFFFFFFF)
    val bottom = if (dark) NexColors.InkDeep else Color(0xFFE7ECF5)
    val auroraA = if (dark) accent.copy(alpha = 0.20f) else Color(0xFFB9F2D3).copy(alpha = 0.55f)
    val auroraB = if (dark) NexColors.Teal.copy(alpha = 0.10f) else Color(0xFFBFDDFF).copy(alpha = 0.45f)

    val vertical = remember(base, top, bottom) { Brush.verticalGradient(listOf(top, base, bottom)) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(base)
            .drawBehind {
                drawRect(brush = vertical)
                val radiusA = size.width * 1.15f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(auroraA, Color.Transparent),
                        center = Offset(size.width * 1.02f, -size.height * 0.08f),
                        radius = radiusA
                    ),
                    radius = radiusA,
                    center = Offset(size.width * 1.02f, -size.height * 0.08f)
                )
                val centerB = Offset(-size.width * 0.15f, size.height * 0.72f)
                val radiusB = size.width * 0.95f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(auroraB, Color.Transparent),
                        center = centerB,
                        radius = radiusB
                    ),
                    radius = radiusB,
                    center = centerB
                )
            }
    ) {
        content()
    }
}
