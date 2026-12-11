package com.nexlauncher.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws a Minecraft player from a 64x64 skin.
 *
 * The body is assembled from the skin's own texture regions (head, body, arms, legs) and drawn as
 * boxes that turn around the vertical axis. It is a real textured preview of the skin file, not a
 * picture of somebody else's character, and it works for imported skins too.
 *
 * Textures are drawn with nearest-neighbour filtering so the pixels stay sharp when scaled.
 */
@Composable
fun PlayerPreview(
    skinUrl: String?,
    modifier: Modifier = Modifier,
    capeUrl: String? = null,
    yawDegrees: Float = -22f,
    model: String = "steve",
    showFloor: Boolean = true
) {
    val skin = rememberSkinBitmap(skinUrl)
    val cape = rememberSkinBitmap(capeUrl)
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary

    Canvas(modifier = modifier) {
        val unit = minOf(size.width / 26f, size.height / 38f)
        val centerX = size.width / 2f
        val floorY = size.height - unit * 1.6f
        val topY = floorY - unit * 32f
        val yaw = Math.toRadians(yawDegrees.toDouble())

        if (showFloor) {
            val rx = unit * 10f
            val ry = unit * 2.4f
            drawOval(
                color = Color.Black.copy(alpha = 0.35f),
                topLeft = Offset(centerX - rx, floorY - ry * 0.35f),
                size = Size(rx * 2f, ry)
            )
            drawOval(
                color = accent.copy(alpha = 0.16f),
                topLeft = Offset(centerX - rx, floorY - ry * 0.35f),
                size = Size(rx * 2f, ry),
                style = Stroke(width = unit * 0.18f)
            )
        }

        if (skin == null) {
            // No texture yet: show a neutral silhouette so the layout never jumps.
            drawRoundRect(
                color = Color.White.copy(alpha = 0.10f),
                topLeft = Offset(centerX - unit * 4f, topY),
                size = Size(unit * 8f, unit * 32f)
            )
            return@Canvas
        }

        val armWidth = if (model == "alex") 3f else 4f

        // Cape hangs behind the body, so it is drawn first.
        if (cape != null) {
            val capeW = unit * 10f * abs(cos(yaw).toFloat()).coerceAtLeast(0.25f)
            drawSkin(cape, 1, 1, 10, 16, centerX - capeW / 2f, topY + unit * 8.4f, capeW, unit * 16f)
        }

        // Legs
        part(skin, 4, 20, 8, 20, 4, 12, 4f, -4f, topY + unit * 20f, unit, yaw, centerX, flip = false)
        part(skin, 20, 52, 24, 52, 4, 12, 4f, 0f, topY + unit * 20f, unit, yaw, centerX, flip = false)

        // Body
        part(skin, 20, 20, 16, 20, 8, 12, 8f, -4f, topY + unit * 8f, unit, yaw, centerX, flip = false)

        // Arms sit slightly behind the body edge
        part(skin, 44, 20, 48, 20, armWidth.toInt(), 12, armWidth, -4f - armWidth, topY + unit * 8f, unit, yaw, centerX, flip = true)
        part(skin, 36, 52, 40, 52, armWidth.toInt(), 12, armWidth, 4f, topY + unit * 8f, unit, yaw, centerX, flip = false)

        // Head last so it overlaps the torso neatly
        part(skin, 8, 8, 0, 8, 8, 8, 8f, -4f, topY, unit, yaw, centerX, flip = false)
    }
}

/**
 * One box-shaped body part: the front face plus the side face that is currently visible.
 * [sideX]/[sideY] point at the right-side region of the skin; [flip] uses the mirrored region
 * when the part is on the left of the model.
 */
private fun DrawScope.part(
    skin: ImageBitmap,
    frontX: Int,
    frontY: Int,
    sideX: Int,
    sideY: Int,
    w: Int,
    h: Int,
    modelWidth: Float,
    modelX: Float,
    top: Float,
    unit: Float,
    yaw: Double,
    centerX: Float,
    flip: Boolean
) {
    val c = cos(yaw).toFloat()
    val s = sin(yaw).toFloat()
    val frontW = (modelWidth * abs(c)).coerceAtLeast(0.12f) * unit
    val left = centerX + modelX * unit

    // Side face: visible on the right when sin > 0, on the left when sin < 0.
    val sideW = (modelWidth * abs(s)).coerceAtLeast(0f) * unit
    if (sideW > 0.4f) {
        val srcSideX = if (flip) sideX - w else sideX
        if (s >= 0f) {
            drawSkin(skin, srcSideX, sideY, w, h, left + frontW, top, sideW, unit * h)
        } else {
            drawSkin(skin, srcSideX, sideY, w, h, left - sideW, top, sideW, unit * h)
        }
    }
    drawSkin(skin, frontX, frontY, w, h, left, top, frontW, unit * h)
}

private fun DrawScope.drawSkin(
    image: ImageBitmap,
    srcX: Int,
    srcY: Int,
    srcW: Int,
    srcH: Int,
    dstX: Float,
    dstY: Float,
    dstW: Float,
    dstH: Float
) {
    if (srcX < 0 || srcY < 0 || srcW <= 0 || srcH <= 0) return
    if (srcX + srcW > image.width || srcY + srcH > image.height) return
    if (dstW < 0.5f || dstH < 0.5f) return
    drawImage(
        image = image,
        srcOffset = IntOffset(srcX, srcY),
        srcSize = IntSize(srcW, srcH),
        dstOffset = IntOffset(dstX.toInt(), dstY.toInt()),
        dstSize = IntSize(dstW.toInt().coerceAtLeast(1), dstH.toInt().coerceAtLeast(1)),
        filterQuality = FilterQuality.None
    )
}

/** Loads a texture (asset URL or file URL) into a bitmap, off the main thread. */
@Composable
fun rememberSkinBitmap(url: String?): ImageBitmap? {
    val context = LocalContext.current
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        if (url == null) {
            bitmap = null
            return@LaunchedEffect
        }
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .allowHardware(false)
                    .size(64)
                    .build()
                context.imageLoader.execute(request).drawable?.toBitmap()?.asImageBitmap()
            }.getOrNull()
        }
    }
    return bitmap
}

/**
 * The wardrobe's large preview: the same renderer with drag-to-turn and an optional slow spin.
 */
@Composable
fun RotatingPlayerPreview(
    skinUrl: String?,
    capeUrl: String?,
    modifier: Modifier = Modifier,
    model: String = "steve",
    autoSpin: Boolean = true
) {
    var manualYaw by remember { mutableFloatStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "skin-spin")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (autoSpin) 14000 else 1, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "skin-angle"
    )
    val yaw = if (autoSpin) spin + manualYaw else -22f + manualYaw

    Box(modifier = modifier) {
        PlayerPreview(
            skinUrl = skinUrl,
            capeUrl = capeUrl,
            yawDegrees = yaw,
            model = model,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { _, drag ->
                        manualYaw += drag.x * 0.7f
                    }
                }
        )
    }
}
