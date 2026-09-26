package com.example.memoapp.ui

import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity

object NoteShareText {
    fun format(
        title: String,
        body: String,
        todos: List<TodoItemEntity>,
        tags: List<TagEntity>,
        reminderText: String?,
    ): String {
        val sections = mutableListOf<String>()
        sections += title.trim().ifBlank { "无标题备忘录" }
        if (body.isNotBlank()) {
            sections += body.trim()
        }
        val todoLines = todos
            .sortedBy { it.position }
            .filter { it.text.isNotBlank() }
            .map { todo ->
                val mark = if (todo.isDone) "[x]" else "[ ]"
                "$mark ${todo.text.trim()}"
            }
        if (todoLines.isNotEmpty()) {
            sections += (listOf("待办") + todoLines).joinToString("\n")
        }
        if (tags.isNotEmpty()) {
            sections += "标签：" + tags.joinToString("  ") { "${it.icon} ${it.name}" }
        }
        if (!reminderText.isNullOrBlank()) {
            sections += "提醒：$reminderText"
        }
        return sections.joinToString("\n\n")
    }
}
