package com.example.memoapp

import com.example.memoapp.ai.WorkspaceChatCodec
import com.example.memoapp.ai.WorkspaceChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceChatCodecTest {

    @Test
    fun roundTripsMessagesAndClearsSessionUndoFlags() {
        val input = listOf(
            WorkspaceChatMessage(id = 1L, role = "user", content = "帮我置顶工作日志"),
            WorkspaceChatMessage(
                id = 2L,
                role = "assistant",
                content = "好的，已准备操作\"工作\"。\n包含换行与\\引号。",
                referencedNoteIds = listOf(12L, 15L),
                actionsApplied = true,
                executionSummary = "已置顶「工作」",
                canUndoActions = true,
                actionsUndone = false,
            ),
        )

        val json = WorkspaceChatCodec.encode(input)
        val restored = WorkspaceChatCodec.decode(json)

        assertEquals(2, restored.size)
        assertEquals("user", restored[0].role)
        assertEquals("帮我置顶工作日志", restored[0].content)
        assertEquals(listOf(12L, 15L), restored[1].referencedNoteIds)
        assertTrue(restored[1].actionsApplied)
        assertEquals("已置顶「工作」", restored[1].executionSummary)
        assertFalse("Cold-restored messages cannot replay in-memory undo", restored[1].canUndoActions)
        assertFalse(restored[1].actionsUndone)
    }

    @Test
    fun handlesEmptyAndCorruptJsonGracefully() {
        assertTrue(WorkspaceChatCodec.decode("").isEmpty())
        assertTrue(WorkspaceChatCodec.decode("{not-json").isEmpty())
    }
}
