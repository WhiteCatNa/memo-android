package com.example.memoapp.data

/**
 * 备忘录列表排版模式：支持单列沉浸阅读与双列瀑布流卡片视图。
 */
enum class NoteLayoutMode(val label: String) {
    LIST("单列列表"),
    GRID("双列卡片"),
    ;

    fun toggled(): NoteLayoutMode = when (this) {
        LIST -> GRID
        GRID -> LIST
    }
}
