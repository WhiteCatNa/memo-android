package com.example.memoapp

import com.example.memoapp.data.MarkdownBlock
import com.example.memoapp.data.MarkdownParser
import com.example.memoapp.ui.components.NoteShareCardPalette
import com.example.memoapp.ui.components.NoteShareCardRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class NoteShareCardLayoutTest {

    private fun relativeLuminance(argb: Int): Double {
        fun linearize(channelByte: Int): Double {
            val srgb = (channelByte and 0xFF) / 255.0
            return if (srgb <= 0.03928) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
        }
        val r = linearize(argb ushr 16)
        val g = linearize(argb ushr 8)
        val b = linearize(argb)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrastRatio(foregroundArgb: Int, backgroundArgb: Int): Double {
        val l1 = relativeLuminance(foregroundArgb)
        val l2 = relativeLuminance(backgroundArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun defaultLightAndDarkPalettesMaintainStrongWcagContrastAndDistinctSurfaces() {
        val light = NoteShareCardRenderer.createDefaultPalette(isDark = false)
        val dark = NoteShareCardRenderer.createDefaultPalette(isDark = true)

        // 浅色宣纸卡片：高亮底色 + 高对比度深色正文
        assertTrue(relativeLuminance(light.cardColor) > 0.8)
        assertTrue(contrastRatio(light.textColor, light.cardColor) >= 12.0)
        assertTrue(contrastRatio(light.secondaryTextColor, light.cardColor) >= 4.5)
        assertTrue(contrastRatio(light.tagTextColor, light.tagBackgroundColor) >= 4.5)
        assertTrue(contrastRatio(light.onAccentColor, light.accentColor) >= 10.0)
        assertNotEquals(light.cardColor, light.quoteBackgroundColor)
        assertNotEquals(light.cardColor, light.codeBackgroundColor)

        // 深色玄墨卡片：低亮底色 + 高对比度浅色正文
        assertTrue(relativeLuminance(dark.cardColor) < 0.15)
        assertTrue(contrastRatio(dark.textColor, dark.cardColor) >= 12.0)
        assertTrue(contrastRatio(dark.secondaryTextColor, dark.cardColor) >= 4.5)
        assertTrue(contrastRatio(dark.tagTextColor, dark.tagBackgroundColor) >= 4.5)
        assertTrue(contrastRatio(dark.onAccentColor, dark.accentColor) >= 10.0)
        assertNotEquals(dark.cardColor, dark.quoteBackgroundColor)
        assertNotEquals(dark.cardColor, dark.codeBackgroundColor)
        assertNotEquals(light, dark)
    }

    @Test
    fun shareCardPaletteCopyAndFooterWordCountComputationRemainConsistent() {
        val base: NoteShareCardPalette = NoteShareCardRenderer.createDefaultPalette(isDark = false)
        val customized = base.copy(accentColor = 0xFF2B5B84.toInt())
        assertEquals(0xFF2B5B84.toInt(), customized.accentColor)
        assertEquals(base.cardColor, customized.cardColor)

        val stats = MarkdownParser.computeReadingStats(
            body = "今日完成手帐分享图渲染与长图分页截断测试。",
            title = "设计走查",
        )
        assertTrue(stats.wordCount > 10)
        assertEquals(1, stats.estimatedReadMinutes)
    }

    @Test
    fun emptyQuoteNormalizationAndClipOffsetGuardPreventEmptyRangeCrash() {
        val blocks = MarkdownParser.parseBlocks("> ")
        assertEquals(listOf(MarkdownBlock.Quote("")), blocks)

        assertEquals(" ", NoteShareCardRenderer.normalizeQuoteBlockText(""))
        assertEquals(" ", NoteShareCardRenderer.normalizeQuoteBlockText("   "))
        assertEquals("手帐引用正文", NoteShareCardRenderer.normalizeQuoteBlockText("手帐引用正文"))

        // 空文本在高度上限裁剪时不应因 coerceIn(1, 0) 抛出 IllegalArgumentException
        assertEquals(0, NoteShareCardRenderer.computeClippedEndOffset(lineEnd = 0, textLength = 0))
        assertEquals(1, NoteShareCardRenderer.computeClippedEndOffset(lineEnd = 0, textLength = 12))
        assertEquals(5, NoteShareCardRenderer.computeClippedEndOffset(lineEnd = 5, textLength = 12))
        assertEquals(12, NoteShareCardRenderer.computeClippedEndOffset(lineEnd = 30, textLength = 12))

        // 极小/负剩余高度与空行数安全收敛
        assertEquals(0, NoteShareCardRenderer.computeVisibleLineCount(36f, lineCount = 0, lineAtMaxHeight = 0) { 48 })
        assertEquals(1, NoteShareCardRenderer.computeVisibleLineCount(-10f, lineCount = 3, lineAtMaxHeight = 0) { (it + 1) * 48 })
        assertEquals(1, NoteShareCardRenderer.computeVisibleLineCount(36f, lineCount = 1, lineAtMaxHeight = 0) { 48 })
        assertEquals(2, NoteShareCardRenderer.computeVisibleLineCount(100f, lineCount = 4, lineAtMaxHeight = 3) { (it + 1) * 48 })
    }
}
