package com.example.memoapp

import com.example.memoapp.ai.SpeechTextSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextSanitizerTest {
    @Test
    fun `strips markdown syntax and preserves speakable structure`() {
        val raw = """
            # 周五发布清单
            > 注意回滚窗口

            请先核对 **版本号** 与 *发布说明*，忽略 ~~旧草稿~~，运行 `adb devices`。
            参考 [发布手册](https://example.com/guide) 以及 https://example.com/status
            ---
            - [ ] 核对签章
            - [x] 准备安装包
            - 收尾复盘

            ```kotlin
            println("hello")
            ```
        """.trimIndent()

        val spoken = SpeechTextSanitizer.toSpeakableText(raw)

        assertTrue(spoken.contains("周五发布清单"))
        assertTrue(spoken.contains("注意回滚窗口"))
        assertTrue(spoken.contains("请先核对 版本号 与 发布说明，忽略 旧草稿，运行 adb devices。"))
        assertTrue(spoken.contains("参考 发布手册 以及  链接"))
        assertTrue(spoken.contains("待办：核对签章"))
        assertTrue(spoken.contains("已完成：准备安装包"))
        assertTrue(spoken.contains("收尾复盘"))
        assertTrue(spoken.contains("（代码片段）"))
        assertFalse(spoken.contains("**"))
        assertFalse(spoken.contains("```"))
        assertFalse(spoken.contains("https://"))
        assertFalse(spoken.contains("---"))
    }

    @Test
    fun `handles blank input and truncates cleanly to maxChars`() {
        assertEquals("", SpeechTextSanitizer.toSpeakableText("   \n\t  "))
        assertEquals("", SpeechTextSanitizer.toSpeakableText("有内容", maxChars = 0))

        val truncated = SpeechTextSanitizer.toSpeakableText("第一句内容   第二句内容", maxChars = 6)
        assertEquals("第一句内容", truncated)
    }
}
