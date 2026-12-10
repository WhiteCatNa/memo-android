package com.example.memoapp

import androidx.compose.material3.lightColorScheme
import com.example.memoapp.ui.theme.WallpaperPaletteExtractor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperPaletteExtractorTest {

    @Test
    fun extractsVibrantHueFromBlueWallpaperPixels() {
        val pixels = IntArray(64) { 0xFF2896E8.toInt() }
        val palette = WallpaperPaletteExtractor.extractPaletteFromArgbPixels(pixels)
        val r = (palette.accentArgb ushr 16) and 0xFF
        val g = (palette.accentArgb ushr 8) and 0xFF
        val b = palette.accentArgb and 0xFF
        assertTrue("Expected blue-dominant accent, got r=$r g=$g b=$b", b > r && b >= g)
        assertNotEquals(palette.accentArgb, palette.secondaryArgb)
    }

    @Test
    fun detectsDarkImageLuminanceAndFallsBackCleanlyOnMonochrome() {
        val darkGray = IntArray(36) { 0xFF1A1A1A.toInt() }
        val palette = WallpaperPaletteExtractor.extractPaletteFromArgbPixels(darkGray)
        assertTrue(palette.isDarkImage)
        assertNotEquals(0, palette.accentArgb)

        val lightWhite = IntArray(36) { 0xFFF7F7F7.toInt() }
        val lightPalette = WallpaperPaletteExtractor.extractPaletteFromArgbPixels(lightWhite)
        assertFalse(lightPalette.isDarkImage)
    }

    @Test
    fun buildsDistinctLightAndDarkMaterialSchemesWithLegibleContrast() {
        val base = lightColorScheme()
        val accent = 0xFFE86A92.toInt()
        val secondary = 0xFF9F7AEA.toInt()

        val light = WallpaperPaletteExtractor.buildDynamicAnimeColorScheme(accent, secondary, darkTheme = false, base)
        val dark = WallpaperPaletteExtractor.buildDynamicAnimeColorScheme(accent, secondary, darkTheme = true, base)

        assertNotEquals(light.primary, dark.primary)
        assertNotEquals(light.surface, dark.surface)
        assertTrue("Light surface should stay bright", light.surface.red > 0.85f && light.surface.green > 0.85f)
        assertTrue("Dark surface should stay deep", dark.surface.red < 0.25f && dark.surface.green < 0.25f)
    }
}
