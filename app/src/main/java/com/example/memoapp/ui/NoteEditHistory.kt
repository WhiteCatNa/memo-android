package com.example.memoapp.ui

import kotlin.math.abs

data class NoteTextSnapshot(
    val title: String,
    val body: String,
)

/**
 * 编辑页单次会话内的标题与正文撤销/重做栈。
 * - 连续相同快照会被忽略；回退后产生新编辑时自动截断重做分支；
 * - 短时间窗口（默认 800ms）内同一字段的小步连续输入会自动合并为一个检查点，
 *   避免每敲一个字就占用一次撤销步数；换行、粘贴/大段增删或切换字段则独立建点。
 */
class NoteEditHistory(
    private val maxEntries: Int = 100,
    private val coalesceWindowMs: Long = 800L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val entries = mutableListOf<NoteTextSnapshot>()
    private var cursor = -1
    private var lastEditMillis = Long.MIN_VALUE
    private var lastEditedField: EditedField? = null
    private var canCoalesceLatest = false

    private enum class EditedField {
        TITLE,
        BODY,
    }

    val canUndo: Boolean
        get() = cursor > 0

    val canRedo: Boolean
        get() = cursor in 0 until entries.lastIndex

    fun reset(title: String, body: String) {
        entries.clear()
        entries += NoteTextSnapshot(title = title, body = body)
        cursor = 0
        lastEditMillis = Long.MIN_VALUE
        lastEditedField = null
        canCoalesceLatest = false
    }

    fun record(title: String, body: String) {
        val next = NoteTextSnapshot(title = title, body = body)
        val current = entries.getOrNull(cursor)
        if (current == next) return

        val now = clock()
        if (cursor < entries.lastIndex) {
            entries.subList(cursor + 1, entries.size).clear()
            canCoalesceLatest = false
        }

        val field = detectEditedField(current, next)
        val shouldCoalesce = canCoalesceLatest &&
            current != null &&
            field != null &&
            field == lastEditedField &&
            coalesceWindowMs > 0L &&
            (now - lastEditMillis) in 0L..coalesceWindowMs &&
            isSmallSingleLineDelta(current, next, field)

        if (shouldCoalesce) {
            entries[cursor] = next
        } else {
            entries += next
            val limit = maxEntries.coerceAtLeast(1)
            while (entries.size > limit) {
                entries.removeAt(0)
            }
            cursor = entries.lastIndex
        }

        lastEditMillis = now
        lastEditedField = field
        canCoalesceLatest = field != null
    }

    fun undo(): NoteTextSnapshot? {
        if (!canUndo) return null
        cursor--
        canCoalesceLatest = false
        lastEditedField = null
        return entries[cursor]
    }

    fun redo(): NoteTextSnapshot? {
        if (!canRedo) return null
        cursor++
        canCoalesceLatest = false
        lastEditedField = null
        return entries[cursor]
    }

    private fun detectEditedField(prev: NoteTextSnapshot?, next: NoteTextSnapshot): EditedField? {
        if (prev == null) return null
        val titleChanged = prev.title != next.title
        val bodyChanged = prev.body != next.body
        return when {
            titleChanged && !bodyChanged -> EditedField.TITLE
            bodyChanged && !titleChanged -> EditedField.BODY
            else -> null
        }
    }

    private fun isSmallSingleLineDelta(
        prev: NoteTextSnapshot,
        next: NoteTextSnapshot,
        field: EditedField,
    ): Boolean {
        val oldText = if (field == EditedField.TITLE) prev.title else prev.body
        val newText = if (field == EditedField.TITLE) next.title else next.body
        if (abs(newText.length - oldText.length) >= 8) return false
        if (oldText.count { it == '\n' } != newText.count { it == '\n' }) return false
        return true
    }
}
