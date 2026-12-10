package com.example.memoapp.ui.theme

import android.graphics.BitmapFactory
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.example.memoapp.data.ImageTransformHelper
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 从相册自定义壁纸中提取的主题色板，供二次元全局配色动态生成。
 */
data class ExtractedWallpaperPalette(
    val accentArgb: Int,
    val secondaryArgb: Int,
    val isDarkImage: Boolean,
)

/**
 * 零第三方库（无 Palette 依赖）的壁纸主色提取与动态 Material3 配色生成器：
 * - 支持纯 JVM 单元测试像素数组直接校验；
 * - 提取主色与伴生渐变色并按亮度区间钳位，保证浅色/深色模式下文字对比度清晰。
 */
object WallpaperPaletteExtractor {
    private const val HUE_BIN_COUNT = 18
    private const val DEFAULT_ACCENT_ARGB = 0xFF7B68C8.toInt()
    private const val DEFAULT_SECONDARY_ARGB = 0xFFD978A8.toInt()

    fun extractPaletteFromFile(path: String): ExtractedWallpaperPalette? {
        if (path.isBlank()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = ImageTransformHelper.calculateInSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            maxDimension = 64,
        )
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return null
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            extractPaletteFromArgbPixels(pixels)
        } finally {
            bitmap.recycle()
        }
    }

    fun extractPaletteFromArgbPixels(pixels: IntArray): ExtractedWallpaperPalette {
        if (pixels.isEmpty()) {
            return ExtractedWallpaperPalette(
                accentArgb = DEFAULT_ACCENT_ARGB,
                secondaryArgb = DEFAULT_SECONDARY_ARGB,
                isDarkImage = false,
            )
        }

        val binWeight = FloatArray(HUE_BIN_COUNT)
        val binHueSum = FloatArray(HUE_BIN_COUNT)
        val binSatSum = FloatArray(HUE_BIN_COUNT)
        val binValSum = FloatArray(HUE_BIN_COUNT)
        val hsv = FloatArray(3)
        var lumaSum = 0f
        var count = 0

        for (pixel in pixels) {
            val a = (pixel ushr 24) and 0xFF
            if (a < 128) continue
            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF
            count++
            lumaSum += (0.299f * r + 0.587f * g + 0.114f * b) / 255f

            rgbToHsv(r, g, b, hsv)
            val hue = hsv[0]
            val sat = hsv[1]
            val value = hsv[2]
            if (sat >= 0.18f && value in 0.15f..0.97f) {
                val bin = ((hue / 20f).toInt()).coerceIn(0, HUE_BIN_COUNT - 1)
                val weight = (sat * 1.4f + 0.3f) * (1f - abs(value - 0.58f) * 0.45f)
                binWeight[bin] += weight
                binHueSum[bin] += hue * weight
                binSatSum[bin] += sat * weight
                binValSum[bin] += value * weight
            }
        }

        val isDark = count > 0 && (lumaSum / count) < 0.42f
        var bestBin = -1
        var bestScore = 0f
        for (i in 0 until HUE_BIN_COUNT) {
            if (binWeight[i] > bestScore) {
                bestScore = binWeight[i]
                bestBin = i
            }
        }

        if (bestBin < 0 || bestScore <= 0f) {
            return ExtractedWallpaperPalette(
                accentArgb = DEFAULT_ACCENT_ARGB,
                secondaryArgb = DEFAULT_SECONDARY_ARGB,
                isDarkImage = isDark,
            )
        }

        val weight = binWeight[bestBin]
        val dominantHue = (binHueSum[bestBin] / weight).let { ((it % 360f) + 360f) % 360f }
        val dominantSat = (binSatSum[bestBin] / weight).coerceIn(0.45f, 0.82f)
        val dominantVal = (binValSum[bestBin] / weight).coerceIn(0.62f, 0.88f)
        val accentArgb = hsvToArgb(dominantHue, dominantSat, dominantVal)

        val secondaryHue = (dominantHue + 34f) % 360f
        val secondarySat = (dominantSat * 0.92f).coerceIn(0.40f, 0.78f)
        val secondaryVal = (dominantVal + 0.06f).coerceIn(0.68f, 0.92f)
        val secondaryArgb = hsvToArgb(secondaryHue, secondarySat, secondaryVal)

        return ExtractedWallpaperPalette(
            accentArgb = accentArgb,
            secondaryArgb = secondaryArgb,
            isDarkImage = isDark,
        )
    }

    fun buildDynamicAnimeColorScheme(
        accentArgb: Int,
        secondaryArgb: Int,
        darkTheme: Boolean,
        fallback: ColorScheme,
    ): ColorScheme {
        val hsv = FloatArray(3)
        rgbToHsv(
            (accentArgb ushr 16) and 0xFF,
            (accentArgb ushr 8) and 0xFF,
            accentArgb and 0xFF,
            hsv,
        )
        val h1 = hsv[0]
        val s1 = hsv[1].coerceIn(0.38f, 0.80f)

        val secHsv = FloatArray(3)
        rgbToHsv(
            (secondaryArgb ushr 16) and 0xFF,
            (secondaryArgb ushr 8) and 0xFF,
            secondaryArgb and 0xFF,
            secHsv,
        )
        val h2 = if (secHsv[1] >= 0.15f) secHsv[0] else (h1 + 34f) % 360f
        val h3 = (h1 + 64f) % 360f

        return if (darkTheme) {
            fallback.copy(
                primary = Color(hsvToArgb(h1, (s1 * 0.58f).coerceIn(0.32f, 0.62f), 0.96f)),
                onPrimary = Color(hsvToArgb(h1, (s1 * 0.85f).coerceIn(0.45f, 0.85f), 0.28f)),
                primaryContainer = Color(hsvToArgb(h1, (s1 * 0.78f).coerceIn(0.40f, 0.76f), 0.42f)),
                onPrimaryContainer = Color(hsvToArgb(h1, 0.20f, 0.98f)),
                secondary = Color(hsvToArgb(h2, (s1 * 0.48f).coerceIn(0.28f, 0.52f), 0.90f)),
                onSecondary = Color(hsvToArgb(h2, 0.65f, 0.26f)),
                secondaryContainer = Color(hsvToArgb(h1, 0.36f, 0.27f)),
                onSecondaryContainer = Color(hsvToArgb(h1, 0.22f, 0.96f)),
                tertiary = Color(hsvToArgb(h3, (s1 * 0.48f).coerceIn(0.28f, 0.54f), 0.92f)),
                onTertiary = Color(hsvToArgb(h3, 0.65f, 0.26f)),
                tertiaryContainer = Color(hsvToArgb(h3, 0.46f, 0.34f)),
                onTertiaryContainer = Color(hsvToArgb(h3, 0.20f, 0.97f)),
                background = Color(hsvToArgb(h1, 0.28f, 0.10f)),
                onBackground = Color(hsvToArgb(h1, 0.08f, 0.96f)),
                surface = Color(hsvToArgb(h1, 0.26f, 0.14f)),
                onSurface = Color(hsvToArgb(h1, 0.08f, 0.96f)),
                surfaceVariant = Color(hsvToArgb(h1, 0.28f, 0.22f)),
                onSurfaceVariant = Color(hsvToArgb(h1, 0.18f, 0.82f)),
                surfaceContainerLowest = Color(hsvToArgb(h1, 0.28f, 0.10f)),
                surfaceContainerLow = Color(hsvToArgb(h1, 0.26f, 0.16f)),
                surfaceContainer = Color(hsvToArgb(h1, 0.27f, 0.20f)),
                surfaceContainerHigh = Color(hsvToArgb(h1, 0.27f, 0.25f)),
                surfaceContainerHighest = Color(hsvToArgb(h1, 0.28f, 0.30f)),
                outline = Color(hsvToArgb(h1, 0.34f, 0.50f)),
                outlineVariant = Color(hsvToArgb(h1, 0.30f, 0.36f)),
            )
        } else {
            fallback.copy(
                primary = Color(hsvToArgb(h1, (s1 * 0.92f).coerceIn(0.45f, 0.78f), 0.76f)),
                onPrimary = Color.White,
                primaryContainer = Color(hsvToArgb(h1, (s1 * 0.28f).coerceIn(0.14f, 0.26f), 0.98f)),
                onPrimaryContainer = Color(hsvToArgb(h1, 0.78f, 0.34f)),
                secondary = Color(hsvToArgb(h2, (s1 * 0.75f).coerceIn(0.36f, 0.65f), 0.68f)),
                onSecondary = Color.White,
                secondaryContainer = Color(hsvToArgb(h1, 0.16f, 0.98f)),
                onSecondaryContainer = Color(hsvToArgb(h1, 0.65f, 0.42f)),
                tertiary = Color(hsvToArgb(h3, (s1 * 0.78f).coerceIn(0.38f, 0.68f), 0.76f)),
                onTertiary = Color.White,
                tertiaryContainer = Color(hsvToArgb(h3, 0.18f, 0.98f)),
                onTertiaryContainer = Color(hsvToArgb(h3, 0.70f, 0.36f)),
                background = Color(hsvToArgb(h1, 0.04f, 0.99f)),
                onBackground = Color(hsvToArgb(h1, 0.34f, 0.22f)),
                surface = Color(hsvToArgb(h1, 0.03f, 0.995f)),
                onSurface = Color(hsvToArgb(h1, 0.34f, 0.22f)),
                surfaceVariant = Color(hsvToArgb(h1, 0.11f, 0.97f)),
                onSurfaceVariant = Color(hsvToArgb(h1, 0.26f, 0.48f)),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = Color(hsvToArgb(h1, 0.07f, 0.99f)),
                surfaceContainer = Color(hsvToArgb(h1, 0.10f, 0.975f)),
                surfaceContainerHigh = Color(hsvToArgb(h1, 0.14f, 0.955f)),
                surfaceContainerHighest = Color(hsvToArgb(h1, 0.18f, 0.935f)),
                outline = Color(hsvToArgb(h1, 0.24f, 0.86f)),
                outlineVariant = Color(hsvToArgb(h1, 0.18f, 0.91f)),
            )
        }
    }

    internal fun rgbToHsv(rInt: Int, gInt: Int, bInt: Int, out: FloatArray) {
        val r = rInt / 255f
        val g = gInt / 255f
        val b = bInt / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min

        val hue = when {
            delta < 1e-5f -> 0f
            max == r -> 60f * (((g - b) / delta) % 6f)
            max == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val sat = if (max < 1e-5f) 0f else delta / max
        out[0] = hue
        out[1] = sat
        out[2] = max
    }

    internal fun hsvToArgb(hue: Float, sat: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = sat.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c

        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
