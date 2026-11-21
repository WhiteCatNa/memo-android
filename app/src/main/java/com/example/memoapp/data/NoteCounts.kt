package com.example.memoapp.data

import androidx.room.Embedded

/**
 * 侧边抽屉固定分类的笔记数量汇总。
 */
data class NoteCounts(
    val allCount: Int = 0,
    val pinnedCount: Int = 0,
    val remindersCount: Int = 0,
    val untaggedCount: Int = 0,
    val archivedCount: Int = 0,
    val trashCount: Int = 0,
)

/**
 * 标签及其关联的活跃（未归档且未删除）笔记数量。
 */
data class TagWithCount(
    @Embedded val tag: TagEntity,
    val noteCount: Int = 0,
)
