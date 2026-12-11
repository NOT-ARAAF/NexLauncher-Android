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
    // Canvas: near-black with a cool tint, like a game client rather than a tool app.
    val Ink = Color(0xFF06060A)
    val InkDeep = Color(0xFF030305)
    val InkElevated = Color(0xFF0B0B12)
    val Card = Color(0xFF101018)
    val CardHigh = Color(0xFF181822)
    val Stroke = Color(0x1AFFFFFF)
    val Text = Color(0xFFF5F5FA)
    val TextDim = Color(0xFF9C9CB0)
    val TextFaint = Color(0xFF5F6072)

    // Accents
    val Emerald = Color(0xFF4CE89A)
    val Mint = Color(0xFF9BFFD4)
    val Teal = Color(0xFF35E0D6)
    val Blue = Color(0xFF6E9BFF)
    val Violet = Color(0xFF8A7CFF)
    val Amber = Color(0xFFFFC65C)
    val Red = Color(0xFFFF6E7A)
    val Pink = Color(0xFFFF8FC7)

    // Light canvas
    val LightBackground = Color(0xFFF3F2F8)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceHigh = Color(0xFFEAE8F3)
    val LightOutline = Color(0xFFDCDAEA)
    val LightText = Color(0xFF0D0C16)
    val LightTextDim = Color(0xFF5B5A70)
}

/** Whether the active palette is dark; used by backgrounds and the shell. */
val LocalDarkTheme = staticCompositionLocalOf { true }

/** Accent color in use, so nested components can tint glows without a parameter. */
val LocalAccent = staticCompositionLocalOf { NexColors.Violet }

/**
 * Shared spacing/radius tokens.
 *
 * Client-like surfaces: generous 20 dp cards, 14 dp controls, 16 dp page gutters.
 */
object NexDimens {
    val pagePadding = 16.dp
    val cardRadius = 20.dp
    val innerRadius = 14.dp
    val controlRadius = 14.dp
    val sectionGap = 18.dp
}

private val AppTypography = Typography(
    displayLarge = TextStyle(fontSize = 38.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.1).sp),
    displaySmall = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontSize = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.35).sp),
    headlineSmall = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleMedium = TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
    labelSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
)

/** Bright leading stop for accent gradients. */
fun glowOf(accent: Color): Color = lerp(accent, Color.White, 0.34f)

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
            onPrimary = Color(0xFF0B0716),
            primaryContainer = accentColor.copy(alpha = 0.18f),
            onPrimaryContainer = accentColor,
            secondary = NexColors.Blue,
            onSecondary = Color(0xFF050A18),
            background = NexColors.Ink,
            onBackground = NexColors.Text,
            surface = NexColors.Card,
            onSurface = NexColors.Text,
            surfaceVariant = NexColors.CardHigh,
            onSurfaceVariant = NexColors.TextDim,
            outline = Color(0xFF2A2A38),
            error = NexColors.Red
        )
    } else {
        lightColorScheme(
            primary = lerp(accentColor, Color(0xFF231A55), 0.34f),
            onPrimary = Color.White,
            primaryContainer = accentColor.copy(alpha = 0.16f),
            onPrimaryContainer = Color(0xFF17104A),
            secondary = Color(0xFF3A5BD9),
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
 * Static, layered background: deep base gradient, one violet aurora in the top corner,
 * one cool glow at the bottom and a faint vignette. Drawn once, so scrolling stays cheap.
 */
@Composable
fun LauncherBackground(dark: Boolean = LocalDarkTheme.current, content: @Composable () -> Unit) {
    val accent = LocalAccent.current
    val base = if (dark) NexColors.Ink else NexColors.LightBackground
    val top = if (dark) Color(0xFF0B0A16) else Color(0xFFFFFFFF)
    val bottom = if (dark) NexColors.InkDeep else Color(0xFFE7E4F2)
    val auroraA = if (dark) accent.copy(alpha = 0.30f) else Color(0xFFD6CFFF).copy(alpha = 0.6f)
    val auroraB = if (dark) NexColors.Blue.copy(alpha = 0.14f) else Color(0xFFC9DBFF).copy(alpha = 0.5f)

    val vertical = remember(base, top, bottom) { Brush.verticalGradient(listOf(top, base, bottom)) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(base)
            .drawBehind {
                drawRect(brush = vertical)
                val radiusA = size.width * 1.25f
                val centerA = Offset(size.width * 0.95f, -size.height * 0.10f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(auroraA, Color.Transparent),
                        center = centerA,
                        radius = radiusA
                    ),
                    radius = radiusA,
                    center = centerA
                )
                val centerB = Offset(-size.width * 0.2f, size.height * 0.85f)
                val radiusB = size.width * 1.05f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(auroraB, Color.Transparent),
                        center = centerB,
                        radius = radiusB
                    ),
                    radius = radiusB,
                    center = centerB
                )
                // Vignette keeps the eye on the content, like a game menu.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f)),
                        center = Offset(size.width / 2f, size.height * 0.45f),
                        radius = size.maxDimension * 0.75f
                    )
                )
            }
    ) {
        content()
    }
}
