package com.example.memoapp

import androidx.compose.ui.graphics.Color
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.ui.theme.resolveMemoColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ThemeContrastTest {

    private fun relativeLuminance(color: Color): Double {
        fun channel(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun pairedContainerTextTokensMeetWcagAaAcrossAllPresetsAndModes() {
        val schemes = buildList {
            for (darkTheme in listOf(false, true)) {
                add("DEFAULT(dark=$darkTheme)" to resolveMemoColorScheme(BackgroundPreset.DEFAULT, darkTheme, animeAccentEnabled = false))
                for (preset in BackgroundPreset.entries.filter { it != BackgroundPreset.DEFAULT }) {
                    add("$preset(dark=$darkTheme)" to resolveMemoColorScheme(preset, darkTheme, animeAccentEnabled = true))
                }
                add(
                    "CUSTOM_DYNAMIC(dark=$darkTheme)" to resolveMemoColorScheme(
                        preset = BackgroundPreset.CUSTOM_IMAGE,
                        darkTheme = darkTheme,
                        animeAccentEnabled = true,
                        customAccentArgb = 0xFFD96B90.toInt(),
                        customSecondaryArgb = 0xFF6A84D6.toInt(),
                    ),
                )
            }
        }

        schemes.forEach { (label, scheme) ->
            val primaryContainerRatio = contrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer)
            val errorContainerRatio = contrastRatio(scheme.onErrorContainer, scheme.errorContainer)
            val secondaryContainerRatio = contrastRatio(scheme.onSecondaryContainer, scheme.secondaryContainer)
            val surfaceRatio = contrastRatio(scheme.onSurface, scheme.surface)

            assertTrue(
                "$label onPrimaryContainer/primaryContainer contrast too low: $primaryContainerRatio",
                primaryContainerRatio >= 4.5,
            )
            assertTrue(
                "$label onErrorContainer/errorContainer contrast too low: $errorContainerRatio",
                errorContainerRatio >= 4.5,
            )
            assertTrue(
                "$label onSecondaryContainer/secondaryContainer contrast too low: $secondaryContainerRatio",
                secondaryContainerRatio >= 4.5,
            )
            assertTrue(
                "$label onSurface/surface contrast too low: $surfaceRatio",
                surfaceRatio >= 4.5,
            )
        }
    }

    @Test
    fun defaultThemesRequireOnPrimaryContainerInsteadOfPrimaryOnPrimaryContainer() {
        // 回归守卫：默认浅色/深色主题中 primary 与 primaryContainer 同色（对比度 1.0:1），
        // AiSettingsDialog 等容器必须配对使用 onPrimaryContainer 而非 primary。
        val light = resolveMemoColorScheme(BackgroundPreset.DEFAULT, darkTheme = false, animeAccentEnabled = false)
        val dark = resolveMemoColorScheme(BackgroundPreset.DEFAULT, darkTheme = true, animeAccentEnabled = false)

        assertEquals(light.primary, light.primaryContainer)
        assertEquals(dark.primary, dark.primaryContainer)
        assertTrue(contrastRatio(light.onPrimaryContainer, light.primaryContainer) >= 12.0)
        assertTrue(contrastRatio(dark.onPrimaryContainer, dark.primaryContainer) >= 12.0)
    }
}
