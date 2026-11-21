package com.example.memoapp.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.memoapp.R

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
    onSurfaceVariant = Color(0xFF6F6B64),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF9F6),
    surfaceContainer = Color(0xFFF1EEE8),
    surfaceContainerHigh = Color(0xFFEAE6DE),
    surfaceContainerHighest = Color(0xFFE3DFD6),
    outline = Color(0xFFC8C3B9),
    outlineVariant = Color(0xFFE3DFD6),
    error = Color(0xFFB33A3A),
    onError = Color(0xFFFFFFFF),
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
    surfaceVariant = Color(0xFF262522),
    onSurfaceVariant = Color(0xFF948F86),
    surfaceContainerLowest = Color(0xFF141412),
    surfaceContainerLow = Color(0xFF181816),
    surfaceContainer = Color(0xFF1E1E1B),
    surfaceContainerHigh = Color(0xFF262522),
    surfaceContainerHighest = Color(0xFF2F2E2A),
    outline = Color(0xFF47443E),
    outlineVariant = Color(0xFF2C2B27),
    error = Color(0xFFE07A74),
    onError = Color(0xFF2B1110),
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

@Composable
fun MemoAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            // 随系统深浅主题同步切换状态栏与导航栏前景图标色，保持界面整体通透统一
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = MemoTypography,
        content = content,
    )
}
