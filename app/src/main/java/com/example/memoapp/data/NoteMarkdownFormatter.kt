package com.example.memoapp.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 将单条备忘录格式化为易读的 Markdown 文本，用于系统分享或外部导出。
 */
object NoteMarkdownFormatter {
    fun format(
        title: String,
        body: String,
        tags: List<TagEntity> = emptyList(),
        todos: List<TodoItemEntity> = emptyList(),
        reminderAt: Long? = null,
        reminderDone: Boolean = false,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val sections = mutableListOf<String>()
        val cleanTitle = title.trim().ifBlank { "无标题备忘录" }
        sections += "# $cleanTitle"

        if (tags.isNotEmpty()) {
            val tagLine = tags.joinToString(" ") { "${it.icon} ${it.name}" }
            sections += "标签：$tagLine"
        }

        if (reminderAt != null) {
            val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).apply {
                this.timeZone = timeZone
            }
            val status = if (reminderDone) "已提醒" else "提醒"
            sections += "$status：${formatter.format(Date(reminderAt))}"
        }

        val cleanBody = body.trim()
        if (cleanBody.isNotEmpty()) {
            sections += cleanBody
        }

        val orderedTodos = todos
            .sortedBy { it.position }
            .filter { it.text.isNotBlank() }
        if (orderedTodos.isNotEmpty()) {
            val todoLines = orderedTodos.joinToString("\n") { item ->
                val mark = if (item.isDone) "x" else " "
                "- [$mark] ${item.text.trim()}"
            }
            sections += "## 待办清单\n$todoLines"
        }

        return sections.joinToString("\n\n")
    }
}
