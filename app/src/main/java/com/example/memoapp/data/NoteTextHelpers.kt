package com.example.memoapp.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil

data class NoteStats(
    val charCount: Int,
    val lineCount: Int,
    val estimatedReadMinutes: Int,
    val completedTodos: Int,
    val totalTodos: Int,
)

/**
 * 计算备忘录实时统计信息：非空白字符数、行数、约略阅读时长与待办完成数。
 */
object NoteStatsCalculator {
    private const val CHARS_PER_MINUTE = 350.0

    fun calculate(
        title: String,
        body: String,
        todos: List<TodoItemEntity> = emptyList(),
    ): NoteStats {
        val charCount = title.count { !it.isWhitespace() } + body.count { !it.isWhitespace() }
        val lineCount = if (body.isEmpty()) 0 else body.count { it == '\n' } + 1
        val estimatedReadMinutes = if (charCount == 0) {
            0
        } else {
            ceil(charCount / CHARS_PER_MINUTE).toInt().coerceAtLeast(1)
        }
        val completedTodos = todos.count { it.isDone }
        return NoteStats(
            charCount = charCount,
            lineCount = lineCount,
            estimatedReadMinutes = estimatedReadMinutes,
            completedTodos = completedTodos,
            totalTodos = todos.size,
        )
    }
}

enum class MarkdownSnippet(val label: String) {
    HEADING("标题"),
    BULLET("列表"),
    QUOTE("引用"),
    DIVIDER("分割线"),
    TIMESTAMP("时间"),
}

/**
 * 编辑页极简写作工具条插入助手：保证在非空文本后自动换行插入，避免破坏现有段落。
 */
object MarkdownInsertHelper {
    fun insert(
        body: String,
        snippet: MarkdownSnippet,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val token = when (snippet) {
            MarkdownSnippet.HEADING -> "## "
            MarkdownSnippet.BULLET -> "- "
            MarkdownSnippet.QUOTE -> "> "
            MarkdownSnippet.DIVIDER -> "---\n"
            MarkdownSnippet.TIMESTAMP -> {
                val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).apply {
                    this.timeZone = timeZone
                }
                formatter.format(Date(nowMillis))
            }
        }
        return when {
            body.isEmpty() -> token
            body.endsWith("\n") -> body + token
            else -> "$body\n$token"
        }
    }
}
