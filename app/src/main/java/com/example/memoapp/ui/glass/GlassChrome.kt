package com.example.memoapp.ui.glass

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.memoapp.ui.MemoDialogShape

class GlassScroll(
    val progress: Float,
    val fabExpanded: Boolean,
)

@Composable
fun rememberGlassScroll(listState: LazyListState): GlassScroll {
    val rangePx = with(LocalDensity.current) { 24.dp.toPx() }
    var progress by remember { mutableFloatStateOf(0f) }
    var fabExpanded by remember { mutableStateOf(true) }
    LaunchedEffect(listState, rangePx) {
        var previous = 0
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val current = index * 100_000 + offset
                fabExpanded = GlassMotion.fabExpanded(previous, current, fabExpanded)
                previous = current
                progress = if (index > 0) 1f else GlassMotion.scrollProgress(offset.toFloat(), rangePx)
            }
    }
    return GlassScroll(progress, fabExpanded)
}

@Composable
fun GlassTopBar(
    modifier: Modifier = Modifier,
    scrollProgress: Float = 1f,
    navigationIcon: @Composable () -> Unit,
    title: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val blur = lerpDp(4.dp, 8.dp, scrollProgress)
    val alpha = 0.04f + 0.05f * scrollProgress
    GlassSurface(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        tint = MaterialTheme.colorScheme.surface.copy(alpha = alpha),
        blurRadius = blur,
        shadowElevation = 16.dp,
        content = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                navigationIcon()
                Box(Modifier.weight(1f)) { title() }
                Row(content = actions)
            }
        },
    )
}

@Composable
fun GlassSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 88.dp,
) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        GlassSnackbar(data, bottomPadding)
    }
}

@Composable
private fun GlassSnackbar(data: SnackbarData, bottomPadding: Dp) {
    GlassSurface(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = bottomPadding)
            .fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.34f),
        blurRadius = 24.dp,
        shadowElevation = 18.dp,
        content = {
            Row(
                modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                val action = data.visuals.actionLabel
                if (action != null) {
                    GlassPill(label = action, emphasized = true, onClick = { data.performAction() })
                }
            }
        },
    )
}

@Composable
fun GlassPill(
    label: String,
    onClick: () -> Unit,
    emphasized: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    GlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        tint = if (emphasized) {
            scheme.primary.copy(alpha = 0.62f)
        } else {
            scheme.surface.copy(alpha = 0.16f)
        },
        captureBlur = false,
        shadowElevation = 0.dp,
        pressedScale = true,
        onClick = onClick,
        content = {
            Text(
                text = label,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                color = if (emphasized) scheme.onPrimary else scheme.onSurface,
            )
        },
    )
}

@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
) {
    BackHandler(onBack = onDismissRequest)
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val offset by animateFloatAsState(
        targetValue = if (entered) 0f else 24f,
        animationSpec = spring(dampingRatio = GlassMotion.Damping, stiffness = Spring.StiffnessMedium),
        label = "glass-dialog",
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest,
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
                .fillMaxWidth()
                .graphicsLayer { translationY = offset * density }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = MemoDialogShape,
                tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.46f),
                blurRadius = 28.dp,
                layerZIndex = 2f,
                shadowElevation = 24.dp,
                content = {
                    Column(modifier = Modifier.padding(24.dp)) {
                        title()
                        Box(Modifier.padding(top = 16.dp)) { text() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            dismissButton?.invoke()
                            confirmButton()
                        }
                    }
                },
            )
        }
    }
}

@Composable
fun GlassMenu(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val motion = spring<Float>(dampingRatio = GlassMotion.Damping, stiffness = Spring.StiffnessMedium)
    AnimatedVisibility(
        visible = expanded,
        modifier = modifier,
        enter = fadeIn(motion) +
            scaleIn(
                initialScale = 0.86f,
                transformOrigin = TransformOrigin(1f, 0f),
                animationSpec = motion,
            ) +
            slideInVertically(
                animationSpec = spring(dampingRatio = GlassMotion.Damping, stiffness = Spring.StiffnessMedium),
                initialOffsetY = { -12 },
            ),
        exit = fadeOut(motion) +
            scaleOut(
                targetScale = 0.86f,
                transformOrigin = TransformOrigin(1f, 0f),
                animationSpec = motion,
            ),
    ) {
        GlassSurface(
            modifier = Modifier.width(IntrinsicSize.Max),
            shape = RoundedCornerShape(28.dp),
            tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.38f),
            blurRadius = 24.dp,
            layerZIndex = 2f,
            shadowElevation = 18.dp,
            content = {
                Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                    content()
                }
            },
        )
    }
}

@Composable
fun GlassMenuItem(
    label: String,
    icon: @Composable () -> Unit,
    labelColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(min = 180.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Text(label, color = labelColor, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun lerpDp(start: Dp, stop: Dp, fraction: Float): Dp = start + (stop - start) * fraction
