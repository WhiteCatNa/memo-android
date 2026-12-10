package com.example.memoapp

import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteTemplates
import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTemplateTest {
    @Test
    fun builtInTemplatesCreatePopulatedNotesWithOrderedTodos() = runTest {
        val dao = FakeNoteDao()
        val repository = MemoRepository(
            dao = dao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
        )

        assertEquals(4, NoteTemplates.builtIn.size)
        for (template in NoteTemplates.builtIn) {
            val noteId = repository.createNoteFromTemplate(template)
            val full = requireNotNull(dao.getNoteWithTodos(noteId))
            assertEquals(template.title, full.note.title)
            assertEquals(template.body, full.note.body)
            assertEquals(template.todos, full.todos.sortedBy { it.position }.map { it.text })
            assertTrue(full.todos.none { it.isDone })
        }
    }
}
