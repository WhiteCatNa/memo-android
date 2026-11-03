package com.example.memoapp

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.NoteDao
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteTagCrossRef
import com.example.memoapp.data.TagEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantChangesTest {
    private lateinit var database: AppDatabase
    private lateinit var dao: NoteDao

    @Before fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), AppDatabase::class.java,
        ).build()
        dao = database.noteDao()
    }

    @After fun tearDown() { database.close() }

    @Test fun staleResultsCannotChangeContentOrImportItems() = runBlocking {
        val id = dao.insertNote(NoteEntity(title = "最新标题", body = "最新正文"))
        assertFalse(dao.applyAssistantChanges(
            id, "旧标题", "旧正文", "AI 标题", "AI 正文",
            listOf("不应插入"), listOf("不应创建"),
        ))
        assertEquals("最新正文", dao.getNote(id)!!.body)
        assertTrue(dao.getTodosForNote(id).isEmpty())
        assertNull(dao.findTagByName("不应创建"))
    }

    @Test fun importsAreDeduplicatedAndExistingTagsArePreserved() = runBlocking {
        val id = dao.insertNote(NoteEntity(title = "标题", body = "正文"))
        val existing = dao.insertTag(TagEntity(name = "已有", icon = "📎"))
        dao.insertNoteTag(NoteTagCrossRef(noteId = id, tagId = existing))
        dao.insertTodoAtEnd(id, "已有待办")
        assertTrue(dao.applyAssistantChanges(
            id, "标题", "正文", null, null,
            listOf("已有待办", "新增待办", "新增待办"), listOf("已有", "Work", "work"),
        ))
        assertEquals(listOf("已有待办", "新增待办"), dao.getTodosForNote(id).map { it.text })
        val tags = dao.observeNoteWithTodos(id).first()!!.tags
        assertEquals(setOf("已有", "Work"), tags.map { it.name }.toSet())
    }

    @Test fun undoCannotOverwriteNewerTyping() = runBlocking {
        val id = dao.insertNote(NoteEntity(title = "原标题", body = "原正文"))
        assertTrue(dao.applyAssistantChanges(id, "原标题", "原正文", "新标题", "新正文", emptyList(), emptyList()))
        dao.updateNoteContent(id, "用户继续写", "用户新正文", System.currentTimeMillis())
        assertFalse(dao.applyAssistantChanges(
            id, "新标题", "新正文", "原标题", "原正文", emptyList(), emptyList(),
        ))
        assertEquals("用户新正文", dao.getNote(id)!!.body)
    }

    @Test fun todoTextAndCompletionUpdatesDoNotOverwriteEachOther() = runBlocking {
        val id = dao.insertNote(NoteEntity())
        dao.insertTodoAtEnd(id)
        val todo = dao.getTodosForNote(id).single()
        dao.updateTodoDone(todo.id, true, System.currentTimeMillis())
        dao.updateTodoText(todo.id, "完整内容", System.currentTimeMillis())
        val updated = dao.getTodosForNote(id).single()
        assertTrue(updated.isDone)
        assertEquals("完整内容", updated.text)
    }

    @Test fun tagSelectionUsesDatabaseStateInsteadOfStaleUiLists() = runBlocking {
        val id = dao.insertNote(NoteEntity())
        val created = dao.insertTag(TagEntity(name = "刚创建"))
        dao.replaceTagsForNote(id, listOf(created, Long.MAX_VALUE))
        assertEquals(listOf(created), dao.observeNoteWithTodos(id).first()!!.tags.map { it.id })
    }
}
