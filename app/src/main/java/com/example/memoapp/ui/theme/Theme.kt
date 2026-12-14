package com.example.memoapp.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.memoapp.R
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.FontScaleMode
import com.example.memoapp.data.ThemeMode

data class AnimeStyleTokens(
    val enabled: Boolean = false,
    val preset: BackgroundPreset = BackgroundPreset.DEFAULT,
    val gradientStart: Color = Color(0xFFD45D86),
    val gradientEnd: Color = Color(0xFF9F7AEA),
    val glowColor: Color = Color(0xFFD45D86),
)

val LocalHasAppBackground = compositionLocalOf { false }
val LocalAnimeStyle = compositionLocalOf { AnimeStyleTokens() }

/**
 * 极简素笺配色（浅色模式）：温润宣纸底色 + 纯净纸面 + 松烟墨黑主强调，克制留白。
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF1E1D1B),
    onPrimary = Color(0xFFFAF8F4),
    primaryContainer = Color(0xFF1E1D1B),
    onPrimaryContainer = Color(0xFFFAF8F4),
    secondary = Color(0xFF5D5952),
    onSecondary = Color(0xFFFAF8F4),
    secondaryContainer = Color(0xFFE9E5DD),
    onSecondaryContainer = Color(0xFF1E1D1B),
    tertiary = Color(0xFF3E6359),
    onTertiary = Color(0xFFF6F8F7),
    tertiaryContainer = Color(0xFFE2ECE8),
    onTertiaryContainer = Color(0xFF213C35),
    background = Color(0xFFF6F4EF),
    onBackground = Color(0xFF1A1917),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1917),
    surfaceVariant = Color(0xFFECE9E2),
    onSurfaceVariant = Color(0xFF59554F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF8F3),
    surfaceContainer = Color(0xFFF1EEE8),
    surfaceContainerHigh = Color(0xFFE8E4DB),
    surfaceContainerHighest = Color(0xFFE3DFD6),
    outline = Color(0xFFC8C3B9),
    outlineVariant = Color(0xFFD7D1C6),
    error = Color(0xFF933F39),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF3E3DF),
    onErrorContainer = Color(0xFF793831),
)

/**
 * 极简玄墨配色（深色模式）：低饱和暖炭黑底色 + 层次分明的卡片面 + 象牙白主强调。
 */
private val DarkColors = darkColorScheme(
    primary = Color(0xFFEDEAE3),
    onPrimary = Color(0xFF151513),
    primaryContainer = Color(0xFFEDEAE3),
    onPrimaryContainer = Color(0xFF151513),
    secondary = Color(0xFFA7A299),
    onSecondary = Color(0xFF1A1A18),
    secondaryContainer = Color(0xFF2A2926),
    onSecondaryContainer = Color(0xFFF0EDE6),
    tertiary = Color(0xFF8AB3A6),
    onTertiary = Color(0xFF13241F),
    tertiaryContainer = Color(0xFF233630),
    onTertiaryContainer = Color(0xFFCBE3DA),
    background = Color(0xFF111110),
    onBackground = Color(0xFFF0EDE6),
    surface = Color(0xFF1A1A18),
    onSurface = Color(0xFFF0EDE6),
    surfaceVariant = Color(0xFF2C2A26),
    onSurfaceVariant = Color(0xFFB4AEA4),
    surfaceContainerLowest = Color(0xFF121210),
    surfaceContainerLow = Color(0xFF1C1B19),
    surfaceContainer = Color(0xFF1E1E1B),
    surfaceContainerHigh = Color(0xFF2C2A26),
    surfaceContainerHighest = Color(0xFF2F2E2A),
    outline = Color(0xFF47443E),
    outlineVariant = Color(0xFF403D37),
    error = Color(0xFFF0A39A),
    onError = Color(0xFF2B1110),
    errorContainer = Color(0xFF452D29),
    onErrorContainer = Color(0xFFF2B9AF),
)

private val EditorialFontFamily = FontFamily(
    Font(R.font.lxgw_wenkai_regular, FontWeight.Normal),
)

private val DefaultTypography = Typography()

private val MemoTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(
        fontFamily = EditorialFontFamily,
        letterSpacing = (-0.2).sp,
    ),
    displayMedium = DefaultTypography.displayMedium.copy(
        fontFamily = EditorialFontFamily,
        letterSpacing = (-0.2).sp,
    ),
    displaySmall = DefaultTypography.displaySmall.copy(
        fontFamily = EditorialFontFamily,
    ),
    headlineLarge = DefaultTypography.headlineLarge.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 30.sp,
        lineHeight = 38.sp,
        letterSpacing = 0.2.sp,
    ),
    headlineMedium = DefaultTypography.headlineMedium.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 25.sp,
        lineHeight = 33.sp,
        letterSpacing = 0.2.sp,
    ),
    headlineSmall = DefaultTypography.headlineSmall.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 21.sp,
        lineHeight = 29.sp,
        letterSpacing = 0.15.sp,
    ),
    titleLarge = DefaultTypography.titleLarge.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 19.sp,
        lineHeight = 27.sp,
        letterSpacing = 0.15.sp,
    ),
    titleMedium = DefaultTypography.titleMedium.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.15.sp,
    ),
    titleSmall = DefaultTypography.titleSmall.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp,
    ),
    bodyLarge = DefaultTypography.bodyLarge.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 16.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.2.sp,
    ),
    bodyMedium = DefaultTypography.bodyMedium.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.2.sp,
    ),
    bodySmall = DefaultTypography.bodySmall.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.25.sp,
    ),
    labelLarge = DefaultTypography.labelLarge.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp,
    ),
    labelMedium = DefaultTypography.labelMedium.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.35.sp,
    ),
    labelSmall = DefaultTypography.labelSmall.copy(
        fontFamily = EditorialFontFamily,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.5.sp,
    ),
)

private fun TextStyle.scaled(factor: Float): TextStyle {
    if (factor == 1.0f) return this
    return copy(
        fontSize = if (fontSize != TextUnit.Unspecified) fontSize * factor else fontSize,
        lineHeight = if (lineHeight != TextUnit.Unspecified) lineHeight * factor else lineHeight,
    )
}

private fun buildScaledTypography(scale: Float): Typography {
    if (scale == 1.0f) return MemoTypography
    return MemoTypography.copy(
        displayLarge = MemoTypography.displayLarge.scaled(scale),
        displayMedium = MemoTypography.displayMedium.scaled(scale),
        displaySmall = MemoTypography.displaySmall.scaled(scale),
        headlineLarge = MemoTypography.headlineLarge.scaled(scale),
        headlineMedium = MemoTypography.headlineMedium.scaled(scale),
        headlineSmall = MemoTypography.headlineSmall.scaled(scale),
        titleLarge = MemoTypography.titleLarge.scaled(scale),
        titleMedium = MemoTypography.titleMedium.scaled(scale),
        titleSmall = MemoTypography.titleSmall.scaled(scale),
        bodyLarge = MemoTypography.bodyLarge.scaled(scale),
        bodyMedium = MemoTypography.bodyMedium.scaled(scale),
        bodySmall = MemoTypography.bodySmall.scaled(scale),
        labelLarge = MemoTypography.labelLarge.scaled(scale),
        labelMedium = MemoTypography.labelMedium.scaled(scale),
        labelSmall = MemoTypography.labelSmall.scaled(scale),
    )
}

@Composable
fun MemoAppTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    fontScaleMode: FontScaleMode = FontScaleMode.NORMAL,
    backgroundSettings: BackgroundSettings = BackgroundSettings(preset = BackgroundPreset.DEFAULT),
    darkTheme: Boolean = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    },
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            // 随当前主题模式同步切换状态栏与导航栏前景图标色，保持界面整体通透统一
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val baseScheme = if (darkTheme) DarkColors else LightColors
    val animeEnabled = backgroundSettings.animeAccentEnabled && backgroundSettings.hasActiveWallpaper
    var extractedPalette by remember(
        backgroundSettings.preset,
        backgroundSettings.customImagePath,
        backgroundSettings.customAccentArgb,
        backgroundSettings.customSecondaryArgb,
    ) {
        mutableStateOf(
            if (backgroundSettings.customAccentArgb != null && backgroundSettings.customSecondaryArgb != null) {
                ExtractedWallpaperPalette(
                    accentArgb = backgroundSettings.customAccentArgb,
                    secondaryArgb = backgroundSettings.customSecondaryArgb,
                    isDarkImage = darkTheme,
                )
            } else {
                null
            },
        )
    }

    LaunchedEffect(
        animeEnabled,
        backgroundSettings.preset,
        backgroundSettings.customImagePath,
        backgroundSettings.customAccentArgb,
    ) {
        if (
            animeEnabled &&
            backgroundSettings.preset == BackgroundPreset.CUSTOM_IMAGE &&
            backgroundSettings.customAccentArgb == null &&
            backgroundSettings.customImagePath.isNotBlank()
        ) {
            extractedPalette = withContext(Dispatchers.IO) {
                WallpaperPaletteExtractor.extractPaletteFromFile(backgroundSettings.customImagePath)
            }
        }
    }

    val effectiveAccentArgb = backgroundSettings.customAccentArgb ?: extractedPalette?.accentArgb
    val effectiveSecondaryArgb = backgroundSettings.customSecondaryArgb ?: extractedPalette?.secondaryArgb

    val animeTokens = remember(
        animeEnabled,
        backgroundSettings.preset,
        darkTheme,
        effectiveAccentArgb,
        effectiveSecondaryArgb,
    ) {
        if (!animeEnabled) {
            AnimeStyleTokens()
        } else {
            when (backgroundSettings.preset) {
                BackgroundPreset.ANIME_SAKURA -> AnimeStyleTokens(
                    enabled = true,
                    preset = BackgroundPreset.ANIME_SAKURA,
                    gradientStart = Color(0xFFEC79A0),
                    gradientEnd = Color(0xFF9E7EE6),
                    glowColor = Color(0xFFD45D86),
                )
                BackgroundPreset.ANIME_STARLIGHT -> AnimeStyleTokens(
                    enabled = true,
                    preset = BackgroundPreset.ANIME_STARLIGHT,
                    gradientStart = Color(0xFF6376E6),
                    gradientEnd = Color(0xFFA774E8),
                    glowColor = Color(0xFF6376E6),
                )
                BackgroundPreset.ANIME_SEASIDE -> AnimeStyleTokens(
                    enabled = true,
                    preset = BackgroundPreset.ANIME_SEASIDE,
                    gradientStart = Color(0xFF3EA5E0),
                    gradientEnd = Color(0xFF45C2B8),
                    glowColor = Color(0xFF2B8EC7),
                )
                BackgroundPreset.ANIME_COZY -> AnimeStyleTokens(
                    enabled = true,
                    preset = BackgroundPreset.ANIME_COZY,
                    gradientStart = Color(0xFFDF9252),
                    gradientEnd = Color(0xFFE4899A),
                    glowColor = Color(0xFFC77B3E),
                )
                BackgroundPreset.CUSTOM_IMAGE -> {
                    val accent = effectiveAccentArgb?.let { Color(it) } ?: Color(0xFF8B76DC)
                    val secondary = effectiveSecondaryArgb?.let { Color(it) } ?: Color(0xFFD978A8)
                    AnimeStyleTokens(
                        enabled = true,
                        preset = BackgroundPreset.CUSTOM_IMAGE,
                        gradientStart = accent,
                        gradientEnd = secondary,
                        glowColor = accent,
                    )
                }
                BackgroundPreset.DEFAULT -> AnimeStyleTokens()
            }
        }
    }

    val activeScheme = remember(
        baseScheme,
        animeEnabled,
        backgroundSettings.preset,
        darkTheme,
        effectiveAccentArgb,
        effectiveSecondaryArgb,
    ) {
        resolveMemoColorScheme(
            preset = backgroundSettings.preset,
            darkTheme = darkTheme,
            animeAccentEnabled = animeEnabled,
            customAccentArgb = effectiveAccentArgb,
            customSecondaryArgb = effectiveSecondaryArgb,
        )
    }
    val typography = remember(fontScaleMode) { buildScaledTypography(fontScaleMode.scale) }

    CompositionLocalProvider(
        LocalHasAppBackground provides backgroundSettings.hasActiveWallpaper,
        LocalAnimeStyle provides animeTokens,
    ) {
        MaterialTheme(
            colorScheme = activeScheme,
            typography = typography,
            content = content,
        )
    }
}

internal fun resolveMemoColorScheme(
    preset: BackgroundPreset,
    darkTheme: Boolean,
    animeAccentEnabled: Boolean = preset != BackgroundPreset.DEFAULT,
    customAccentArgb: Int? = null,
    customSecondaryArgb: Int? = null,
): androidx.compose.material3.ColorScheme {
    val fallback = if (darkTheme) DarkColors else LightColors
    return if (!animeAccentEnabled) {
        fallback
    } else {
        buildAnimeColorScheme(
            preset = preset,
            darkTheme = darkTheme,
            fallback = fallback,
            customAccentArgb = customAccentArgb,
            customSecondaryArgb = customSecondaryArgb,
        )
    }
}

private fun buildAnimeColorScheme(
    preset: BackgroundPreset,
    darkTheme: Boolean,
    fallback: androidx.compose.material3.ColorScheme,
    customAccentArgb: Int? = null,
    customSecondaryArgb: Int? = null,
): androidx.compose.material3.ColorScheme = when (preset) {
    BackgroundPreset.ANIME_SAKURA -> if (darkTheme) {
        fallback.copy(
            primary = Color(0xFFFF9EC0),
            onPrimary = Color(0xFF4C1129),
            primaryContainer = Color(0xFF6A2240),
            onPrimaryContainer = Color(0xFFFFDCE8),
            secondary = Color(0xFFD8B4E2),
            onSecondary = Color(0xFF2F1838),
            secondaryContainer = Color(0xFF3E2434),
            onSecondaryContainer = Color(0xFFFFD8E6),
            tertiary = Color(0xFFB0C0FF),
            onTertiary = Color(0xFF1A2552),
            tertiaryContainer = Color(0xFF273056),
            onTertiaryContainer = Color(0xFFE2E8FF),
            background = Color(0xFF150F14),
            onBackground = Color(0xFFFFF0F5),
            surface = Color(0xFF1F161D),
            onSurface = Color(0xFFFFF0F5),
            surfaceVariant = Color(0xFF33232D),
            onSurfaceVariant = Color(0xFFCDB4C0),
            surfaceContainerLowest = Color(0xFF150F14),
            surfaceContainerLow = Color(0xFF241921),
            surfaceContainer = Color(0xFF2B1E28),
            surfaceContainerHigh = Color(0xFF382734),
            surfaceContainerHighest = Color(0xFF422E3D),
            outline = Color(0xFF704B5F),
            outlineVariant = Color(0xFF523646),
        )
    } else {
        fallback.copy(
            primary = Color(0xFFD45D86),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFD9E5),
            onPrimaryContainer = Color(0xFF5A1632),
            secondary = Color(0xFF8B6399),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFFCE7F0),
            onSecondaryContainer = Color(0xFF6B2846),
            tertiary = Color(0xFF6E7FC8),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFE7ECFF),
            onTertiaryContainer = Color(0xFF283770),
            background = Color(0xFFFFF7FA),
            onBackground = Color(0xFF35232C),
            surface = Color(0xFFFFFBFD),
            onSurface = Color(0xFF35232C),
            surfaceVariant = Color(0xFFFBEAF1),
            onSurfaceVariant = Color(0xFF7B5D6B),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFFFF4F8),
            surfaceContainer = Color(0xFFFCEBF2),
            surfaceContainerHigh = Color(0xFFF7DFEA),
            surfaceContainerHighest = Color(0xFFF3D4E3),
            outline = Color(0xFFE5B8C9),
            outlineVariant = Color(0xFFF0CEDB),
        )
    }
    BackgroundPreset.ANIME_STARLIGHT -> if (darkTheme) {
        fallback.copy(
            primary = Color(0xFFA6B4FF),
            onPrimary = Color(0xFF16205E),
            primaryContainer = Color(0xFF2D3A82),
            onPrimaryContainer = Color(0xFFE2E6FF),
            secondary = Color(0xFFCBB2F2),
            onSecondary = Color(0xFF261847),
            secondaryContainer = Color(0xFF242A4A),
            onSecondaryContainer = Color(0xFFDCE2FF),
            tertiary = Color(0xFFD3B3FF),
            onTertiary = Color(0xFF321659),
            tertiaryContainer = Color(0xFF3B285C),
            onTertiaryContainer = Color(0xFFF1E5FF),
            background = Color(0xFF0D101D),
            onBackground = Color(0xFFEEF1FF),
            surface = Color(0xFF141829),
            onSurface = Color(0xFFEEF1FF),
            surfaceVariant = Color(0xFF222842),
            onSurfaceVariant = Color(0xFFB0B7D6),
            surfaceContainerLowest = Color(0xFF0D101D),
            surfaceContainerLow = Color(0xFF181D30),
            surfaceContainer = Color(0xFF1E243B),
            surfaceContainerHigh = Color(0xFF28304D),
            surfaceContainerHighest = Color(0xFF313B5E),
            outline = Color(0xFF4E598C),
            outlineVariant = Color(0xFF39426B),
        )
    } else {
        fallback.copy(
            primary = Color(0xFF5B6CD6),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE0E5FF),
            onPrimaryContainer = Color(0xFF1B2466),
            secondary = Color(0xFF8B62C4),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFEAEEFF),
            onSecondaryContainer = Color(0xFF2E3A85),
            tertiary = Color(0xFFA06CD5),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFF1E5FF),
            onTertiaryContainer = Color(0xFF421F6B),
            background = Color(0xFFF7F8FF),
            onBackground = Color(0xFF1F233D),
            surface = Color(0xFFFAFBFF),
            onSurface = Color(0xFF1F233D),
            surfaceVariant = Color(0xFFEAEFFF),
            onSurfaceVariant = Color(0xFF5D6387),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF3F5FF),
            surfaceContainer = Color(0xFFECEFFF),
            surfaceContainerHigh = Color(0xFFE2E6FA),
            surfaceContainerHighest = Color(0xFFD8DDF7),
            outline = Color(0xFFB8C1ED),
            outlineVariant = Color(0xFFCFD6F5),
        )
    }
    BackgroundPreset.ANIME_SEASIDE -> if (darkTheme) {
        fallback.copy(
            primary = Color(0xFF7FD0FF),
            onPrimary = Color(0xFF06324D),
            primaryContainer = Color(0xFF154E70),
            onPrimaryContainer = Color(0xFFD8F1FF),
            secondary = Color(0xFF85D6D4),
            onSecondary = Color(0xFF0A3837),
            secondaryContainer = Color(0xFF1B3345),
            onSecondaryContainer = Color(0xFFD3EEFF),
            tertiary = Color(0xFF7CE0D3),
            onTertiary = Color(0xFF063832),
            tertiaryContainer = Color(0xFF154640),
            onTertiaryContainer = Color(0xFFD5FAF5),
            background = Color(0xFF0C141A),
            onBackground = Color(0xFFEBF7FF),
            surface = Color(0xFF121E26),
            onSurface = Color(0xFFEBF7FF),
            surfaceVariant = Color(0xFF1E303D),
            onSurfaceVariant = Color(0xFFA4C0D1),
            surfaceContainerLowest = Color(0xFF0C141A),
            surfaceContainerLow = Color(0xFF16242E),
            surfaceContainer = Color(0xFF1C2C38),
            surfaceContainerHigh = Color(0xFF243847),
            surfaceContainerHighest = Color(0xFF2C4557),
            outline = Color(0xFF3F657E),
            outlineVariant = Color(0xFF2D4B5E),
        )
    } else {
        fallback.copy(
            primary = Color(0xFF2B8EC7),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD5F0FF),
            onPrimaryContainer = Color(0xFF0B3F60),
            secondary = Color(0xFF39989B),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE3F5FF),
            onSecondaryContainer = Color(0xFF185478),
            tertiary = Color(0xFF3BA89C),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFD9F6F2),
            onTertiaryContainer = Color(0xFF124D47),
            background = Color(0xFFF4FAFF),
            onBackground = Color(0xFF1A2F3D),
            surface = Color(0xFFFAFDFF),
            onSurface = Color(0xFF1A2F3D),
            surfaceVariant = Color(0xFFE3F3FC),
            onSurfaceVariant = Color(0xFF527285),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF1F9FF),
            surfaceContainer = Color(0xFFE8F5FD),
            surfaceContainerHigh = Color(0xFFDCEFF9),
            surfaceContainerHighest = Color(0xFFD0E9F7),
            outline = Color(0xFFA5D2EA),
            outlineVariant = Color(0xFFBEE0F2),
        )
    }
    BackgroundPreset.ANIME_COZY -> if (darkTheme) {
        fallback.copy(
            primary = Color(0xFFFFBD82),
            onPrimary = Color(0xFF4A2506),
            primaryContainer = Color(0xFF693B14),
            onPrimaryContainer = Color(0xFFFFE6CE),
            secondary = Color(0xFFE0A8A8),
            onSecondary = Color(0xFF421C1C),
            secondaryContainer = Color(0xFF3B281A),
            onSecondaryContainer = Color(0xFFFFE4CC),
            tertiary = Color(0xFFFFB2C0),
            onTertiary = Color(0xFF4F1320),
            tertiaryContainer = Color(0xFF52232D),
            onTertiaryContainer = Color(0xFFFFDFE5),
            background = Color(0xFF16110D),
            onBackground = Color(0xFFFFF3E8),
            surface = Color(0xFF211914),
            onSurface = Color(0xFFFFF3E8),
            surfaceVariant = Color(0xFF33271E),
            onSurfaceVariant = Color(0xFFCBB4A1),
            surfaceContainerLowest = Color(0xFF16110D),
            surfaceContainerLow = Color(0xFF261D17),
            surfaceContainer = Color(0xFF2E231B),
            surfaceContainerHigh = Color(0xFF3A2C22),
            surfaceContainerHighest = Color(0xFF47362A),
            outline = Color(0xFF735641),
            outlineVariant = Color(0xFF574030),
        )
    } else {
        fallback.copy(
            primary = Color(0xFFC77B3E),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFE5CC),
            onPrimaryContainer = Color(0xFF542C0A),
            secondary = Color(0xFFA66B6B),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFFFF0E0),
            onSecondaryContainer = Color(0xFF6B3F19),
            tertiary = Color(0xFFD47A8A),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFEE5EA),
            onTertiaryContainer = Color(0xFF5E2230),
            background = Color(0xFFFFFAF4),
            onBackground = Color(0xFF332419),
            surface = Color(0xFFFFFBF7),
            onSurface = Color(0xFF332419),
            surfaceVariant = Color(0xFFFAECE0),
            onSurfaceVariant = Color(0xFF7A5F4B),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFFFF5EC),
            surfaceContainer = Color(0xFFFBEEE2),
            surfaceContainerHigh = Color(0xFFF6E3D2),
            surfaceContainerHighest = Color(0xFFF0D7C0),
            outline = Color(0xFFE0BFA2),
            outlineVariant = Color(0xFFECD2BA),
        )
    }
    BackgroundPreset.CUSTOM_IMAGE -> if (customAccentArgb != null) {
        WallpaperPaletteExtractor.buildDynamicAnimeColorScheme(
            accentArgb = customAccentArgb,
            secondaryArgb = customSecondaryArgb ?: customAccentArgb,
            darkTheme = darkTheme,
            fallback = fallback,
        )
    } else if (darkTheme) {
        fallback.copy(
            primary = Color(0xFFBEB0FF),
            onPrimary = Color(0xFF251A54),
            primaryContainer = Color(0xFF3C2E73),
            onPrimaryContainer = Color(0xFFEAE3FF),
            secondary = Color(0xFFECAAC9),
            onSecondary = Color(0xFF471832),
            secondaryContainer = Color(0xFF2B2445),
            onSecondaryContainer = Color(0xFFEAE3FF),
            tertiary = Color(0xFFF5B2CE),
            onTertiary = Color(0xFF4A1830),
            tertiaryContainer = Color(0xFF4A253A),
            onTertiaryContainer = Color(0xFFFFE0EE),
            background = Color(0xFF100E18),
            onBackground = Color(0xFFF2EEFF),
            surface = Color(0xFF171422),
            onSurface = Color(0xFFF2EEFF),
            surfaceVariant = Color(0xFF272138),
            onSurfaceVariant = Color(0xFFB9B0D4),
            surfaceContainerLowest = Color(0xFF100E18),
            surfaceContainerLow = Color(0xFF1C1829),
            surfaceContainer = Color(0xFF221D33),
            surfaceContainerHigh = Color(0xFF2D2742),
            surfaceContainerHighest = Color(0xFF373050),
            outline = Color(0xFF5A4E85),
            outlineVariant = Color(0xFF463B6B),
        )
    } else {
        fallback.copy(
            primary = Color(0xFF7B68C8),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFEAE3FF),
            onPrimaryContainer = Color(0xFF2A1C61),
            secondary = Color(0xFFB36C97),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFF2EEFF),
            onSecondaryContainer = Color(0xFF392B6E),
            tertiary = Color(0xFFC86E9E),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFFE4F2),
            onTertiaryContainer = Color(0xFF541C3A),
            background = Color(0xFFFAF8FF),
            onBackground = Color(0xFF262038),
            surface = Color(0xFFFDFBFF),
            onSurface = Color(0xFF262038),
            surfaceVariant = Color(0xFFEEEAF9),
            onSurfaceVariant = Color(0xFF635A80),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF6F3FF),
            surfaceContainer = Color(0xFFEFEAFF),
            surfaceContainerHigh = Color(0xFFE7E0FA),
            surfaceContainerHighest = Color(0xFFDDD4F6),
            outline = Color(0xFFC5BBE8),
            outlineVariant = Color(0xFFDAD2F2),
        )
    }
    BackgroundPreset.DEFAULT -> fallback
}
