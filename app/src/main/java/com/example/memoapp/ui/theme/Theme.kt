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
import androidx.core.view.WindowCompat
import com.example.memoapp.R

private val LightColors = lightColorScheme(
    primary = Color(0xFF2D5BFF),
    secondary = Color(0xFF596172),
    tertiary = Color(0xFF006D77),
    background = Color(0xFFF8F9FD),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE6EAF3),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAFC2FF),
    secondary = Color(0xFFC2C7D6),
    tertiary = Color(0xFF8DDAE2),
    background = Color(0xFF121317),
    surface = Color(0xFF1C1D22),
    surfaceVariant = Color(0xFF343743),
)

private val HandwritingFontFamily = FontFamily(
    Font(R.font.lxgw_wenkai_regular, FontWeight.Normal),
)

private val DefaultTypography = Typography()

private val MemoTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(fontFamily = HandwritingFontFamily),
    displayMedium = DefaultTypography.displayMedium.copy(fontFamily = HandwritingFontFamily),
    displaySmall = DefaultTypography.displaySmall.copy(fontFamily = HandwritingFontFamily),
    headlineLarge = DefaultTypography.headlineLarge.copy(fontFamily = HandwritingFontFamily),
    headlineMedium = DefaultTypography.headlineMedium.copy(fontFamily = HandwritingFontFamily),
    headlineSmall = DefaultTypography.headlineSmall.copy(fontFamily = HandwritingFontFamily),
    titleLarge = DefaultTypography.titleLarge.copy(fontFamily = HandwritingFontFamily),
    titleMedium = DefaultTypography.titleMedium.copy(fontFamily = HandwritingFontFamily),
    titleSmall = DefaultTypography.titleSmall.copy(fontFamily = HandwritingFontFamily),
    bodyLarge = DefaultTypography.bodyLarge.copy(fontFamily = HandwritingFontFamily),
    bodyMedium = DefaultTypography.bodyMedium.copy(fontFamily = HandwritingFontFamily),
    bodySmall = DefaultTypography.bodySmall.copy(fontFamily = HandwritingFontFamily),
    labelLarge = DefaultTypography.labelLarge.copy(fontFamily = HandwritingFontFamily),
    labelMedium = DefaultTypography.labelMedium.copy(fontFamily = HandwritingFontFamily),
    labelSmall = DefaultTypography.labelSmall.copy(fontFamily = HandwritingFontFamily),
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
            // 随系统深浅主题切换状态栏前景图标色，避免深色模式下图标变暗不可见
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = MemoTypography,
        content = content,
    )
}
