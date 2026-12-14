package com.example.memoapp.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.memoapp.R
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.ImageTransformHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 全局背景渲染层：
 * 支持素笺纯色、4 套内置轻二次元插画壁纸、用户相册壁纸、自适应可读性柔化遮罩与轻二次元星光/花瓣角落点缀。
 */
@Composable
fun AppBackgroundLayer(
    backgroundSettings: BackgroundSettings,
    modifier: Modifier = Modifier,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var customBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(backgroundSettings.preset, backgroundSettings.customImagePath) {
        customBitmap = if (backgroundSettings.preset == BackgroundPreset.CUSTOM_IMAGE &&
            backgroundSettings.customImagePath.isNotBlank()
        ) {
            decodeCustomWallpaperBitmap(backgroundSettings.customImagePath)
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Crossfade(
            targetState = backgroundSettings.preset to backgroundSettings.customImagePath,
            animationSpec = tween(durationMillis = 320),
            label = "app_background_crossfade",
        ) { (preset, _) ->
            val drawableRes = preset.drawableResOrNull()
            val loadedCustomBitmap = customBitmap
            when {
                drawableRes != null -> {
                    Image(
                        painter = painterResource(id = drawableRes),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                preset == BackgroundPreset.CUSTOM_IMAGE && loadedCustomBitmap != null -> {
                    Image(
                        bitmap = loadedCustomBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        if (backgroundSettings.hasActiveWallpaper) {
            val baseAlpha = backgroundSettings.scrimAlpha.coerceIn(
                BackgroundSettings.MIN_SCRIM_ALPHA,
                BackgroundSettings.MAX_SCRIM_ALPHA,
            )
            val effectiveAlpha = if (isDark) {
                (baseAlpha + 0.16f).coerceIn(0.28f, 0.86f)
            } else {
                baseAlpha
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = effectiveAlpha)),
            )

            if (backgroundSettings.animeAccentEnabled) {
                AnimeSparkleOverlay(
                    preset = backgroundSettings.preset,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

internal fun BackgroundPreset.drawableResOrNull(): Int? = when (this) {
    BackgroundPreset.ANIME_SAKURA -> R.drawable.bg_anime_sakura
    BackgroundPreset.ANIME_STARLIGHT -> R.drawable.bg_anime_starlight
    BackgroundPreset.ANIME_SEASIDE -> R.drawable.bg_anime_seaside
    BackgroundPreset.ANIME_COZY -> R.drawable.bg_anime_cozy
    BackgroundPreset.DEFAULT, BackgroundPreset.CUSTOM_IMAGE -> null
}

@Composable
private fun AnimeSparkleOverlay(
    preset: BackgroundPreset,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val auraColor = when (preset) {
        BackgroundPreset.ANIME_SAKURA -> Color(0xFFF3B3C7)
        BackgroundPreset.ANIME_STARLIGHT -> Color(0xFF9FB4FF)
        BackgroundPreset.ANIME_SEASIDE -> Color(0xFF9EE0FA)
        BackgroundPreset.ANIME_COZY -> Color(0xFFF5CA8E)
        else -> accentColor
    }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // 顶部轻柔二次元氛围晕染光斑
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    auraColor.copy(alpha = 0.16f),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = h * 0.28f,
            ),
        )
        // 散景微光圆斑
        val bokeh = listOf(
            Triple(w * 0.12f, h * 0.16f, 26f),
            Triple(w * 0.89f, h * 0.22f, 34f),
            Triple(w * 0.10f, h * 0.82f, 28f),
            Triple(w * 0.86f, h * 0.79f, 22f),
        )
        bokeh.forEach { (cx, cy, r) ->
            drawCircle(
                color = auraColor.copy(alpha = 0.14f),
                radius = r,
                center = Offset(cx, cy),
            )
        }
        // 精致四角星芒（✦）
        val stars = listOf(
            Triple(w * 0.14f, h * 0.13f, 12f),
            Triple(w * 0.87f, h * 0.11f, 15f),
            Triple(w * 0.80f, h * 0.18f, 8f),
            Triple(w * 0.16f, h * 0.77f, 12f),
            Triple(w * 0.91f, h * 0.85f, 10f),
        )
        stars.forEach { (cx, cy, r) ->
            val path = Path().apply {
                moveTo(cx, cy - r)
                quadraticTo(cx, cy, cx + r, cy)
                quadraticTo(cx, cy, cx, cy + r)
                quadraticTo(cx, cy, cx - r, cy)
                quadraticTo(cx, cy, cx, cy - r)
                close()
            }
            drawPath(path = path, color = accentColor.copy(alpha = 0.30f))
        }
    }
}

private suspend fun decodeCustomWallpaperBitmap(path: String): ImageBitmap? =
    withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists() || !file.isFile) return@withContext null
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val sampleSize = ImageTransformHelper.calculateInSampleSize(
                width = bounds.outWidth,
                height = bounds.outHeight,
                maxDimension = 1600,
            )
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
        }.getOrNull()
    }
