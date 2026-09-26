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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
    tint: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.62f),
    blurRadius: Dp = 18.dp,
    captureBlur: Boolean = true,
    layerZIndex: Float = 1f,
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
    val highlight = if (pressed) 0.28f else 0.72f
    var glassModifier = modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
    if (captureBlur && hazeState != null) {
        glassModifier = glassModifier
            .hazeSource(state = hazeState, zIndex = layerZIndex)
            .hazeEffect(
                state = hazeState,
                style = HazeDefaults.style(
                    backgroundColor = MaterialTheme.colorScheme.surface,
                    tint = HazeTint(tint),
                    blurRadius = blurRadius,
                    noiseFactor = 0.08f,
                ),
            )
    } else {
        glassModifier = glassModifier.background(tint)
    }
    glassModifier = glassModifier.border(
        width = 1.dp,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = highlight),
                Color.White.copy(alpha = 0.08f),
            ),
            start = if (pressed) Offset(48f, 0f) else Offset.Zero,
            end = if (pressed) Offset(220f, 280f) else Offset(180f, 240f),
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
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (pressed) 0.22f else 0.10f),
                            Color.Transparent,
                        ),
                        start = if (pressed) Offset(36f, 12f) else Offset.Zero,
                        end = Offset(if (pressed) 240f else 180f, 260f),
                    ),
                ),
        )
        content()
    }
}
