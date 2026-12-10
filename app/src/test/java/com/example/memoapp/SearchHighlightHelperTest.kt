package com.example.memoapp

import com.example.memoapp.data.SearchHighlightHelper
import com.example.memoapp.data.TodoItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchHighlightHelperTest {
    @Test
    fun findMatchRangesHandlesCaseInsensitiveAndRepeatedMatches() {
        assertEquals(emptyList<IntRange>(), SearchHighlightHelper.findMatchRanges("Memo Note", "   "))
        assertEquals(emptyList<IntRange>(), SearchHighlightHelper.findMatchRanges("", "memo"))
        assertEquals(
            listOf(0..3, 10..13),
            SearchHighlightHelper.findMatchRanges("Memo plan memo", " MEMO "),
        )
        assertEquals(
            listOf(2..3),
            SearchHighlightHelper.findMatchRanges("今日灵感记录", "灵感"),
        )
    }

    @Test
    fun findMatchingTodoSnippetReturnsFirstMatchByOrder() {
        val todos = listOf(
            TodoItemEntity(id = 1L, noteId = 1L, text = "买牛奶", position = 1),
            TodoItemEntity(id = 2L, noteId = 1L, text = "  买咖啡豆  ", position = 0),
            TodoItemEntity(id = 3L, noteId = 1L, text = "买咖啡机", position = 2),
        )
        assertEquals("买咖啡豆", SearchHighlightHelper.findMatchingTodoSnippet(todos, "咖啡"))
        assertNull(SearchHighlightHelper.findMatchingTodoSnippet(todos, "不存在"))
        assertNull(SearchHighlightHelper.findMatchingTodoSnippet(todos, " "))
    }

    @Test
    fun normalizeSearchHistoryDeduplicatesCaseInsensitivelyAndCapsSize() {
        var history = emptyList<String>()
        listOf("One", "two", "THREE", "four", "five", "six", "seven", "eight", "nine", "TWO").forEach {
            history = SearchHighlightHelper.normalizeSearchHistory(history, " $it ")
        }
        assertEquals(SearchHighlightHelper.MAX_HISTORY_SIZE, history.size)
        assertEquals("TWO", history.first())
        assertEquals(listOf("TWO", "nine", "eight", "seven", "six", "five", "four", "THREE"), history)

        val unchanged = SearchHighlightHelper.normalizeSearchHistory(history, "   ")
        assertEquals(history, unchanged)
    }
}
