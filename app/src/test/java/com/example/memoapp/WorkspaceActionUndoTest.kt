package com.example.memoapp

import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceActionUndoTest {

    private class NoOpScheduler : ReminderScheduler {
        override fun schedule(note: NoteEntity) = Unit
        override fun cancel(noteId: Long) = Unit
    }

    @Test
    fun undoRestoresUpdatedNotesTodosTagsAndRemovesCreatedNotes() = runTest {
        val dao = FakeNoteDao()
        val repo = MemoRepository(dao = dao, reminderScheduler = NoOpScheduler())

        val origId = repo.createNoteWithContent("原标题", "原正文")
        repo.addTodosToNote(origId, listOf("原有待办"))
        repo.addTagNamesToNote(origId, listOf("工作"))

        val actions = listOf(
            WorkspaceAiAction(
                type = WorkspaceAiActionType.UPDATE_NOTE,
                noteId = origId,
                title = "AI改后标题",
                body = "AI改后正文",
                todos = listOf("AI新增待办"),
            ),
            WorkspaceAiAction(
                type = WorkspaceAiActionType.SET_PINNED,
                noteId = origId,
                flagValue = true,
            ),
            WorkspaceAiAction(
                type = WorkspaceAiActionType.REPLACE_TAGS,
                noteId = origId,
                tags = listOf("新标签"),
            ),
            WorkspaceAiAction(
                type = WorkspaceAiActionType.CREATE_NOTE,
                title = "AI新建笔记",
                body = "临时内容",
            ),
        )

        val (result, snapshot) = repo.executeWorkspaceAiActionsWithSnapshot(messageId = 10L, actions = actions)
        assertEquals(4, result.appliedCount)
        assertNotNull(snapshot)
        assertEquals(1, result.createdNoteIds.size)
        val createdId = result.createdNoteIds.first()
        assertEquals("AI改后标题", dao.getNote(origId)?.title)
        assertTrue(dao.getNote(origId)?.isPinned == true)
        assertNotNull(dao.getNote(createdId))

        val reverted = repo.undoWorkspaceAiActions(snapshot!!)
        assertTrue(reverted >= 2)
        assertNull("Created note should be deleted on undo", dao.getNote(createdId))
        val restored = dao.getNoteWithTodos(origId)!!
        assertEquals("原标题", restored.note.title)
        assertEquals("原正文", restored.note.body)
        assertFalse(restored.note.isPinned)
        assertEquals(listOf("原有待办"), restored.todos.map { it.text })
        assertEquals(listOf("工作"), restored.tags.map { it.name })
    }

    @Test
    fun permanentDeleteActionProducesNullUndoSnapshot() = runTest {
        val dao = FakeNoteDao()
        val repo = MemoRepository(dao = dao, reminderScheduler = NoOpScheduler())
        val noteId = repo.createNoteWithContent("待删", "内容")

        val (result, snapshot) = repo.executeWorkspaceAiActionsWithSnapshot(
            messageId = 11L,
            actions = listOf(
                WorkspaceAiAction(
                    type = WorkspaceAiActionType.DELETE_PERMANENTLY,
                    noteId = noteId,
                ),
            ),
        )
        assertEquals(1, result.appliedCount)
        assertNull(snapshot)
        assertNull(dao.getNote(noteId))
    }
}
