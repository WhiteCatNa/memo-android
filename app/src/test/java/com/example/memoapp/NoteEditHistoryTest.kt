package com.example.memoapp

import com.example.memoapp.ui.NoteEditHistory
import com.example.memoapp.ui.NoteTextSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteEditHistoryTest {
    @Test
    fun undoRedoAndBranchTruncationBehaveCorrectly() {
        val history = NoteEditHistory(maxEntries = 10)
        history.reset("标题1", "正文1")
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)

        // 相同快照不重复压栈
        history.record("标题1", "正文1")
        assertFalse(history.canUndo)

        history.record("标题1", "正文2")
        history.record("标题2", "正文2")
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)

        assertEquals(NoteTextSnapshot("标题1", "正文2"), history.undo())
        assertTrue(history.canRedo)
        assertEquals(NoteTextSnapshot("标题1", "正文1"), history.undo())
        assertFalse(history.canUndo)
        assertNull(history.undo())

        assertEquals(NoteTextSnapshot("标题1", "正文2"), history.redo())
        // 回退后发生新编辑，清空 redo 分支
        history.record("标题1", "正文3")
        assertFalse(history.canRedo)
        assertNull(history.redo())
        assertEquals(NoteTextSnapshot("标题1", "正文2"), history.undo())
    }

    @Test
    fun respectsMaxEntriesCap() {
        val history = NoteEditHistory(maxEntries = 3)
        history.reset("0", "0")
        history.record("1", "1")
        history.record("2", "2")
        history.record("3", "3")

        assertEquals(NoteTextSnapshot("2", "2"), history.undo())
        assertEquals(NoteTextSnapshot("1", "1"), history.undo())
        assertFalse(history.canUndo)
    }

    @Test
    fun coalescesRapidSingleLineTypingWithinWindowAndSplitsOnPauseOrNewline() {
        var now = 1_000L
        val history = NoteEditHistory(maxEntries = 20, coalesceWindowMs = 800L, clock = { now })
        history.reset("标题", "")

        // 在 800ms 内连续打字应合并为同一个撤销点
        now = 1_100L
        history.record("标题", "你")
        now = 1_300L
        history.record("标题", "你好")
        now = 1_500L
        history.record("标题", "你好世")
        now = 1_700L
        history.record("标题", "你好世界")

        // 超过时间窗口后输入应新建独立检查点
        now = 3_000L
        history.record("标题", "你好世界！")

        // 换行也应独立建点
        now = 3_100L
        history.record("标题", "你好世界！\n第二行")

        assertEquals(NoteTextSnapshot("标题", "你好世界！"), history.undo())
        assertEquals(NoteTextSnapshot("标题", "你好世界"), history.undo())
        assertEquals(NoteTextSnapshot("标题", ""), history.undo())
        assertFalse(history.canUndo)
    }
}
