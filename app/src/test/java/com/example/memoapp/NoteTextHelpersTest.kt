package com.example.memoapp

import com.example.memoapp.data.MarkdownInsertHelper
import com.example.memoapp.data.MarkdownSnippet
import com.example.memoapp.data.NoteStatsCalculator
import com.example.memoapp.data.TodoItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class NoteTextHelpersTest {
    @Test
    fun noteStatsCalculatorComputesCharsLinesAndReadTime() {
        val emptyStats = NoteStatsCalculator.calculate("", "", emptyList())
        assertEquals(0, emptyStats.charCount)
        assertEquals(0, emptyStats.lineCount)
        assertEquals(0, emptyStats.estimatedReadMinutes)

        val todos = listOf(
            TodoItemEntity(id = 1L, noteId = 1L, text = "A", isDone = true),
            TodoItemEntity(id = 2L, noteId = 1L, text = "B", isDone = false),
        )
        val stats = NoteStatsCalculator.calculate(
            title = "今日 摘要",
            body = "第一行\n第二行 内容",
            todos = todos,
        )
        assertEquals(12, stats.charCount)
        assertEquals(2, stats.lineCount)
        assertEquals(1, stats.estimatedReadMinutes)
        assertEquals(1, stats.completedTodos)
        assertEquals(2, stats.totalTodos)

        val longBody = "字".repeat(701)
        assertEquals(3, NoteStatsCalculator.calculate("", longBody).estimatedReadMinutes)
    }

    @Test
    fun markdownInsertHelperAppendsCleanlyAcrossSnippets() {
        assertEquals("## ", MarkdownInsertHelper.insert("", MarkdownSnippet.HEADING))
        assertEquals("已有内容\n- ", MarkdownInsertHelper.insert("已有内容", MarkdownSnippet.BULLET))
        assertEquals("已有内容\n> ", MarkdownInsertHelper.insert("已有内容\n", MarkdownSnippet.QUOTE))
        assertEquals("段落\n---\n", MarkdownInsertHelper.insert("段落", MarkdownSnippet.DIVIDER))

        val stamped = MarkdownInsertHelper.insert(
            body = "记录",
            snippet = MarkdownSnippet.TIMESTAMP,
            nowMillis = 1_760_000_000_000L,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertTrue(stamped.startsWith("记录\n2025-"))
    }
}
