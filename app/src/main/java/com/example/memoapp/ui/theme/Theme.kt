package com.example.memoapp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.memoapp.R
import com.example.memoapp.ui.MemoShapes

private val LightColors = lightColorScheme(
    primary = Color(0xFF3558D4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE1FF),
    onPrimaryContainer = Color(0xFF00174A),
    secondary = Color(0xFF585E72),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDE1F9),
    onSecondaryContainer = Color(0xFF151B2C),
    tertiary = Color(0xFF006A62),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF9CF1E6),
    onTertiaryContainer = Color(0xFF00201D),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    background = Color(0xFFF8F9FF),
    onBackground = Color(0xFF191B23),
    surface = Color(0xFFF8F9FF),
    onSurface = Color(0xFF191B23),
    surfaceVariant = Color(0xFFE1E2EC),
    onSurfaceVariant = Color(0xFF44464F),
    outline = Color(0xFF757780),
    outlineVariant = Color(0xFFC5C6D0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F3FA),
    surfaceContainer = Color(0xFFECEDF4),
    surfaceContainerHigh = Color(0xFFE6E8EF),
    surfaceContainerHighest = Color(0xFFE0E2E9),
    inverseSurface = Color(0xFF2E3038),
    inverseOnSurface = Color(0xFFF0F0F7),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB6C4FF),
    onPrimary = Color(0xFF002A78),
    primaryContainer = Color(0xFF123DBB),
    onPrimaryContainer = Color(0xFFDCE1FF),
    secondary = Color(0xFFC1C5DD),
    onSecondary = Color(0xFF2A3042),
    secondaryContainer = Color(0xFF414659),
    onSecondaryContainer = Color(0xFFDDE1F9),
    tertiary = Color(0xFF80D5CA),
    onTertiary = Color(0xFF003732),
    tertiaryContainer = Color(0xFF005049),
    onTertiaryContainer = Color(0xFF9CF1E6),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF44464F),
    onSurfaceVariant = Color(0xFFC5C6D0),
    outline = Color(0xFF8F909A),
    outlineVariant = Color(0xFF44464F),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191B23),
    surfaceContainer = Color(0xFF1D1F27),
    surfaceContainerHigh = Color(0xFF282A31),
    surfaceContainerHighest = Color(0xFF33343C),
    inverseSurface = Color(0xFFE2E2E9),
    inverseOnSurface = Color(0xFF2E3038),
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
    bodyLarge = DefaultTypography.bodyLarge,
    bodyMedium = DefaultTypography.bodyMedium,
    bodySmall = DefaultTypography.bodySmall,
    labelLarge = DefaultTypography.labelLarge,
    labelMedium = DefaultTypography.labelMedium,
    labelSmall = DefaultTypography.labelSmall,
)

@Composable
fun MemoAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = MemoTypography,
        shapes = MemoShapes,
        content = content,
    )
}
