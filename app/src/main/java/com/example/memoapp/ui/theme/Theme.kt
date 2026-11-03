package com.example.memoapp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF426653),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE4EDE5),
    onPrimaryContainer = Color(0xFF243B2D),
    secondary = Color(0xFF60685F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEAEDE7),
    onSecondaryContainer = Color(0xFF343C33),
    tertiary = Color(0xFF806B48),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3EAD9),
    onTertiaryContainer = Color(0xFF4E4028),
    background = Color(0xFFF7F8F5),
    onBackground = Color(0xFF222823),
    surface = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE5E9E1),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F8F5),
    surfaceContainer = Color(0xFFF0F2ED),
    surfaceContainerHigh = Color(0xFFEAEDE7),
    surfaceContainerHighest = Color(0xFFE5E9E1),
    onSurface = Color(0xFF222823),
    surfaceVariant = Color(0xFFF0F2ED),
    onSurfaceVariant = Color(0xFF616A61),
    surfaceTint = Color(0xFF426653),
    outline = Color(0xFF858D83),
    outlineVariant = Color(0xFFDFE4DB),
    error = Color(0xFFB23D3D),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE9E7),
    onErrorContainer = Color(0xFF782828),
    inverseSurface = Color(0xFF29302A),
    inverseOnSurface = Color(0xFFF1F4ED),
    inversePrimary = Color(0xFFA8CDB0),
    scrim = Color(0xFF131A14),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA8CDB0),
    onPrimary = Color(0xFF183523),
    primaryContainer = Color(0xFF2B4633),
    onPrimaryContainer = Color(0xFFD1E7D3),
    secondary = Color(0xFFC1CABC),
    onSecondary = Color(0xFF293326),
    secondaryContainer = Color(0xFF343E31),
    onSecondaryContainer = Color(0xFFDEE6D8),
    tertiary = Color(0xFFDBC49C),
    onTertiary = Color(0xFF3D2F17),
    tertiaryContainer = Color(0xFF504127),
    onTertiaryContainer = Color(0xFFF3E0BF),
    background = Color(0xFF141815),
    onBackground = Color(0xFFE5EAE2),
    surface = Color(0xFF1D231E),
    surfaceDim = Color(0xFF141815),
    surfaceBright = Color(0xFF343D35),
    surfaceContainerLowest = Color(0xFF0F1310),
    surfaceContainerLow = Color(0xFF1D231E),
    surfaceContainer = Color(0xFF232A24),
    surfaceContainerHigh = Color(0xFF2A322B),
    surfaceContainerHighest = Color(0xFF343D35),
    onSurface = Color(0xFFE5EAE2),
    surfaceVariant = Color(0xFF272E28),
    onSurfaceVariant = Color(0xFFB5BEB2),
    surfaceTint = Color(0xFFA8CDB0),
    outline = Color(0xFF859080),
    outlineVariant = Color(0xFF394239),
    error = Color(0xFFF3AAA5),
    onError = Color(0xFF5E1D1D),
    errorContainer = Color(0xFF652C29),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE5EAE2),
    inverseOnSurface = Color(0xFF29302A),
    inversePrimary = Color(0xFF426653),
    scrim = Color(0xFF000000),
)

private fun memoTextStyle(
    size: Int,
    lineHeight: Int,
    weight: FontWeight = FontWeight.Normal,
) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = 0.sp,
)

private val MemoTypography = Typography(
    displayLarge = memoTextStyle(52, 60),
    displayMedium = memoTextStyle(42, 50),
    displaySmall = memoTextStyle(36, 44),
    headlineLarge = memoTextStyle(32, 42, FontWeight.SemiBold),
    headlineMedium = memoTextStyle(28, 38, FontWeight.SemiBold),
    headlineSmall = memoTextStyle(24, 34, FontWeight.SemiBold),
    titleLarge = memoTextStyle(20, 30, FontWeight.SemiBold),
    titleMedium = memoTextStyle(16, 24, FontWeight.Medium),
    titleSmall = memoTextStyle(14, 22, FontWeight.Medium),
    bodyLarge = memoTextStyle(16, 28),
    bodyMedium = memoTextStyle(14, 24),
    bodySmall = memoTextStyle(12, 20),
    labelLarge = memoTextStyle(14, 20, FontWeight.Medium),
    labelMedium = memoTextStyle(12, 18, FontWeight.Medium),
    labelSmall = memoTextStyle(11, 16, FontWeight.Medium),
)

private val MemoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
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
