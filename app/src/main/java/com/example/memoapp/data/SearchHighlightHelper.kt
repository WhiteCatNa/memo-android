package com.example.memoapp.data

/**
 * 纯 Kotlin 搜索辅助工具：负责计算关键词高亮区间、提取命中的待办摘要，
 * 以及维护去重且有上限的最近搜索记录。
 */
object SearchHighlightHelper {
    const val MAX_HISTORY_SIZE = 8

    fun findMatchRanges(text: String, query: String): List<IntRange> {
        val needle = query.trim()
        if (needle.isEmpty() || text.isEmpty()) return emptyList()

        val ranges = mutableListOf<IntRange>()
        var searchStart = 0
        while (searchStart <= text.length - needle.length) {
            val index = text.indexOf(needle, startIndex = searchStart, ignoreCase = true)
            if (index < 0) break
            val endExclusive = index + needle.length
            ranges += index until endExclusive
            searchStart = endExclusive
        }
        return ranges
    }

    fun findMatchingTodoSnippet(todos: List<TodoItemEntity>, query: String): String? {
        val needle = query.trim()
        if (needle.isEmpty() || todos.isEmpty()) return null

        return todos
            .sortedWith(compareBy({ it.position }, { it.id }))
            .firstOrNull { it.text.contains(needle, ignoreCase = true) }
            ?.text
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    fun normalizeSearchHistory(
        existing: List<String>,
        newQuery: String,
        maxSize: Int = MAX_HISTORY_SIZE,
    ): List<String> {
        val cleaned = newQuery.trim()
        if (cleaned.isEmpty() || maxSize <= 0) return existing.take(maxSize.coerceAtLeast(0))

        val deduplicated = existing.filterNot { it.equals(cleaned, ignoreCase = true) }
        return (listOf(cleaned) + deduplicated).take(maxSize)
    }
}
