package com.example.memoapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    // 保留列以兼容历史数据库结构，界面层采用极简矢量图标与纯文字，不再展示 Emoji
    val icon: String = DEFAULT_ICON,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val DEFAULT_ICON = ""
    }
}
