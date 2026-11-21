package com.example.memoapp.data

import android.content.Context

/**
 * 轻量偏好设置抽象，用于持久化列表排序方式等用户选项，
 * 并便于在 JVM 单元测试中使用内存实现验证恢复行为。
 */
interface MemoPreferences {
    fun getSortOrder(): NoteSortOrder
    fun setSortOrder(order: NoteSortOrder)
}

class InMemoryMemoPreferences(
    private var sortOrder: NoteSortOrder = NoteSortOrder.UPDATED_DESC,
) : MemoPreferences {
    override fun getSortOrder(): NoteSortOrder = sortOrder
    override fun setSortOrder(order: NoteSortOrder) {
        sortOrder = order
    }
}

class AndroidMemoPreferences(
    context: Context,
) : MemoPreferences {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getSortOrder(): NoteSortOrder {
        val raw = prefs.getString(KEY_SORT_ORDER, null) ?: return NoteSortOrder.UPDATED_DESC
        return NoteSortOrder.entries.firstOrNull { it.name == raw } ?: NoteSortOrder.UPDATED_DESC
    }

    override fun setSortOrder(order: NoteSortOrder) {
        prefs.edit().putString(KEY_SORT_ORDER, order.name).apply()
    }

    companion object {
        private const val PREFS_NAME = "memo_preferences"
        private const val KEY_SORT_ORDER = "note_sort_order"
    }
}
