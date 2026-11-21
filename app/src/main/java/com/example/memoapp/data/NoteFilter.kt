package com.example.memoapp.data

data class NoteFilter(
    val type: NoteFilterType = NoteFilterType.ALL,
    val tagId: Long? = null,
    val title: String = type.title,
) {
    companion object {
        val All = NoteFilter(NoteFilterType.ALL)
        val Pinned = NoteFilter(NoteFilterType.PINNED)
        val Reminders = NoteFilter(NoteFilterType.REMINDERS)
        val Untagged = NoteFilter(NoteFilterType.UNTAGGED)
        val Archived = NoteFilter(NoteFilterType.ARCHIVED)
        val Trash = NoteFilter(NoteFilterType.TRASH)

        fun tag(tag: TagEntity): NoteFilter =
            NoteFilter(
                type = NoteFilterType.TAG,
                tagId = tag.id,
                title = tag.name,
            )
    }
}

enum class NoteFilterType(val daoValue: Int, val title: String) {
    ALL(0, "全部"),
    PINNED(1, "已置顶"),
    REMINDERS(2, "有提醒"),
    UNTAGGED(3, "未分类"),
    ARCHIVED(4, "已归档"),
    TAG(5, "标签"),
    TRASH(6, "最近删除"),
}
