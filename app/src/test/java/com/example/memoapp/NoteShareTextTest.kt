package com.example.memoapp

import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import com.example.memoapp.ui.NoteShareText
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteShareTextTest {
    @Test
    fun blankNoteUsesPlaceholderTitle() {
        assertEquals(
            "无标题备忘录",
            NoteShareText.format(
                title = "   ",
                body = "  ",
                todos = emptyList(),
                tags = emptyList(),
                reminderText = null,
            ),
        )
    }

    @Test
    fun formatIncludesBodyTodosTagsAndReminder() {
        val text = NoteShareText.format(
            title = "周末计划",
            body = "买牛奶",
            todos = listOf(
                TodoItemEntity(noteId = 1, text = "  遛狗  ", isDone = false, position = 2),
                TodoItemEntity(noteId = 1, text = "买面包", isDone = true, position = 1),
                TodoItemEntity(noteId = 1, text = "   ", isDone = false, position = 0),
            ),
            tags = listOf(TagEntity(name = "生活", icon = "🏠")),
            reminderText = "2026-08-16 18:00",
        )

        assertEquals(
            """
            周末计划

            买牛奶

            待办
            [x] 买面包
            [ ] 遛狗

            标签：🏠 生活

            提醒：2026-08-16 18:00
            """.trimIndent(),
            text,
        )
    }
}