package com.example.memoapp.ui.glass

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

val LocalHazeState = compositionLocalOf<HazeState?> { null }

@Composable
fun rememberMemoHazeState(): HazeState = remember { HazeState() }

@Composable
fun ProvideHazeState(state: HazeState, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHazeState provides state, content = content)
}

fun Modifier.memoHazeSource(state: HazeState): Modifier = hazeSource(state, zIndex = 0f)

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    tint: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.12f),
    blurRadius: Dp = 16.dp,
    captureBlur: Boolean = true,
    layerZIndex: Float = 1f,
    shadowElevation: Dp = 10.dp,
    pressedScale: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val hazeState = LocalHazeState.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressedScale && pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = GlassMotion.Damping, stiffness = Spring.StiffnessMedium),
        label = "glass-press",
    )
    val rim = if (pressed) 0.95f else 0.72f
    var glassModifier = modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
    if (shadowElevation > 0.dp) {
        glassModifier = glassModifier.lensDropShadow(shape, shadowElevation)
    }
    glassModifier = glassModifier.clip(shape)
    if (captureBlur && hazeState != null) {
        glassModifier = glassModifier
            .hazeSource(state = hazeState, zIndex = layerZIndex)
            .hazeEffect(
                state = hazeState,
                style = HazeDefaults.style(
                    backgroundColor = MaterialTheme.colorScheme.surface,
                    tint = HazeTint(tint),
                    blurRadius = blurRadius,
                    noiseFactor = 0.05f,
                ),
            )
    } else {
        glassModifier = glassModifier.background(tint)
    }
    glassModifier = glassModifier.border(
        width = 1.dp,
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0f to Color.White.copy(alpha = rim.coerceAtLeast(0.92f)),
                0.45f to Color.White.copy(alpha = 0.22f),
                1f to Color.Black.copy(alpha = 0.38f),
            ),
            start = if (pressed) Offset(40f, 0f) else Offset(0f, 0f),
            end = if (pressed) Offset(180f, 320f) else Offset(80f, 280f),
        ),
        shape = shape,
    )
    if (onClick != null) {
        glassModifier = glassModifier.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
        )
    }
    Box(modifier = glassModifier) {
        Box(modifier = Modifier.matchParentSize()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(if (pressed) 9.dp else 5.dp)
                    .graphicsLayer { translationX = if (pressed) 10.dp.toPx() else 0f }
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (pressed) 0.95f else 0.88f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.08f),
                            ),
                        ),
                    ),
            )
        }
        content()
    }
}

private fun Modifier.lensDropShadow(shape: Shape, elevation: Dp): Modifier = drawBehind {
    val blurPx = elevation.toPx().coerceAtLeast(1f)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(168, 20, 24, 38)
        maskFilter = BlurMaskFilter(blurPx * 0.5f, BlurMaskFilter.Blur.NORMAL)
    }
    val outline = shape.createOutline(size, layoutDirection, this)
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.save()
        canvas.nativeCanvas.translate(0f, 4.dp.toPx())
        when (outline) {
            is Outline.Rounded -> {
                val rect = outline.roundRect
                canvas.nativeCanvas.drawRoundRect(
                    rect.left,
                    rect.top,
                    rect.right,
                    rect.bottom,
                    rect.topLeftCornerRadius.x,
                    rect.topLeftCornerRadius.y,
                    paint,
                )
            }
            is Outline.Generic -> canvas.nativeCanvas.drawPath(outline.path.asAndroidPath(), paint)
            is Outline.Rectangle -> canvas.nativeCanvas.drawRect(
                outline.rect.left,
                outline.rect.top,
                outline.rect.right,
                outline.rect.bottom,
                paint,
            )
        }
        canvas.nativeCanvas.restore()
    }
}
