package com.example.memoapp

import com.example.memoapp.data.NoteMarkdownFormatter
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class NoteMarkdownFormatterTest {
    @Test
    fun formatsCompleteNoteAsReadableMarkdown() {
        val utc = TimeZone.getTimeZone("UTC")
        val reminderMillis = Calendar.getInstance(utc).apply {
            clear()
            set(2026, Calendar.NOVEMBER, 22, 9, 30, 0)
        }.timeInMillis

        val output = NoteMarkdownFormatter.format(
            title = "周末采购",
            body = "顺路去超市买日用品。",
            tags = listOf(
                TagEntity(id = 1, name = "生活", icon = "🏠"),
                TagEntity(id = 2, name = "清单", icon = "📝"),
            ),
            todos = listOf(
                TodoItemEntity(id = 2, noteId = 1, text = "牛奶", isDone = false, position = 1),
                TodoItemEntity(id = 1, noteId = 1, text = "咖啡豆", isDone = true, position = 0),
                TodoItemEntity(id = 3, noteId = 1, text = "   ", isDone = false, position = 2),
            ),
            reminderAt = reminderMillis,
            reminderDone = false,
            timeZone = utc,
        )

        val expected = """
            # 周末采购

            标签：🏠 生活 📝 清单

            提醒：2026-11-22 09:30

            顺路去超市买日用品。

            ## 待办清单
            - [x] 咖啡豆
            - [ ] 牛奶
        """.trimIndent()

        assertEquals(expected, output)
    }

    @Test
    fun usesFallbackTitleWhenTitleIsBlank() {
        val output = NoteMarkdownFormatter.format(title = "   ", body = "仅正文内容")
        assertEquals("# 无标题备忘录\n\n仅正文内容", output)
    }
}
