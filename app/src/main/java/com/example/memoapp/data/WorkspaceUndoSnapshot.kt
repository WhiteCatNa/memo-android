package com.example.memoapp.data

/**
 * 单篇备忘录的完整状态快照（正文、属性、待办与关联标签），用于 AI 批量修改后的一键撤销。
 */
data class NoteFullSnapshot(
    val note: NoteEntity,
    val todos: List<TodoItemEntity>,
    val tagIds: List<Long>,
)

/**
 * 一次 AI 批量操作执行前的回滚快照，支持新建回滚删除与已修改笔记的完整还原。
 */
data class WorkspaceUndoSnapshot(
    val messageId: Long,
    val previousNotes: List<NoteFullSnapshot>,
    val createdNoteIds: List<Long>,
    val summary: String,
)
