package com.example.memoapp.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "",
    val body: String = "",
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val reminderAt: Long? = null,
    val reminderDone: Boolean = false,
    @ColumnInfo(defaultValue = "'NONE'") val reminderRepeat: String = ReminderRepeatRule.NONE.name,
    @ColumnInfo(defaultValue = "0") val isArchived: Boolean = false,
    // 软删除时间戳：非空表示该笔记位于“最近删除”回收站中，可恢复或彻底删除
    @ColumnInfo(defaultValue = "NULL") val deletedAt: Long? = null,
) {
    val isTrashed: Boolean
        get() = deletedAt != null

    val repeatRule: ReminderRepeatRule
        get() = ReminderRepeatRule.fromName(reminderRepeat)
}
