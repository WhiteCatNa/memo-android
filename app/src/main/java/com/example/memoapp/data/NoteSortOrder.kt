package com.example.memoapp.data

/**
 * 备忘录列表排序规则；所有模式下均保持“置顶笔记优先”。
 */
enum class NoteSortOrder(val label: String) {
    UPDATED_DESC("最近编辑"),
    CREATED_DESC("最近创建"),
    TITLE_ASC("按标题"),
    ;

    fun sort(items: List<NoteWithTags>): List<NoteWithTags> {
        val comparator = when (this) {
            UPDATED_DESC -> compareByDescending<NoteWithTags> { it.note.isPinned }
                .thenByDescending { it.note.updatedAt }
                .thenByDescending { it.note.id }

            CREATED_DESC -> compareByDescending<NoteWithTags> { it.note.isPinned }
                .thenByDescending { it.note.createdAt }
                .thenByDescending { it.note.id }

            TITLE_ASC -> compareByDescending<NoteWithTags> { it.note.isPinned }
                .thenBy { it.note.title.trim().ifBlank { "\uFFFF" }.lowercase() }
                .thenByDescending { it.note.updatedAt }
        }
        return items.sortedWith(comparator)
    }
}
