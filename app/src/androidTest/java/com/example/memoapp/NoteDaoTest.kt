package com.example.memoapp

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteTagCrossRef
import com.example.memoapp.data.SearchQuery
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NoteDaoTest {
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun notesArePinnedThenSortedByUpdatedTime() = runTest {
        val dao = database.noteDao()
        val oldId = dao.insertNote(NoteEntity(title = "old", updatedAt = 1L))
        val pinnedId = dao.insertNote(NoteEntity(title = "pinned", isPinned = true, updatedAt = 2L))
        val newId = dao.insertNote(NoteEntity(title = "new", updatedAt = 3L))

        val notes = dao.observeNotes("", NoteFilter.All.type.daoValue, null).first()

        assertEquals(listOf(pinnedId, newId, oldId), notes.map { it.note.id })
    }

    @Test
    fun searchMatchesTitleAndBody() = runTest {
        val dao = database.noteDao()
        dao.insertNote(NoteEntity(title = "购物", body = "牛奶"))
        dao.insertNote(NoteEntity(title = "会议", body = "讨论旅行"))

        assertEquals("购物", dao.observeNotes("牛奶", NoteFilter.All.type.daoValue, null).first().single().note.title)
        assertEquals("会议", dao.observeNotes("旅行", NoteFilter.All.type.daoValue, null).first().single().note.title)
    }

    @Test
    fun searchMatchesTodoText() = runTest {
        val dao = database.noteDao()
        val noteId = dao.insertNote(NoteEntity(title = "周末", body = "待定"))
        dao.insertTodo(TodoItemEntity(noteId = noteId, text = "买面包"))
        dao.insertNote(NoteEntity(title = "其他", body = "没有待办"))

        val matches = dao.observeNotes("面包", NoteFilter.All.type.daoValue, null).first()

        assertEquals(listOf("周末"), matches.map { it.note.title })
        assertEquals(listOf("买面包"), matches.single().todos.map { it.text })
    }

    @Test
    fun searchTreatsPercentAndUnderscoreAsLiteral() = runTest {
        val dao = database.noteDao()
        dao.insertNote(NoteEntity(title = "100%_off", body = "促销"))
        dao.insertNote(NoteEntity(title = "普通笔记", body = "没有折扣"))

        val matches = dao.observeNotes(SearchQuery.escape("%_"), NoteFilter.All.type.daoValue, null).first()

        assertEquals(listOf("100%_off"), matches.map { it.note.title })
    }

    @Test
    fun deletingNoteCascadesTodos() = runTest {
        val dao = database.noteDao()
        val noteId = dao.insertNote(NoteEntity(title = "todo"))
        dao.insertTodo(TodoItemEntity(noteId = noteId, text = "first"))

        val note = requireNotNull(dao.getNote(noteId))
        dao.deleteNote(note)

        assertTrue(dao.observeNoteWithTodos(noteId).first() == null)
    }

    @Test
    fun imagesCanBeAddedDeletedAndCascadeWithNote() = runTest {
        val dao = database.noteDao()
        val noteId = dao.insertNote(NoteEntity(title = "图片"))
        val imageId = dao.insertImage(
            NoteImageEntity(
                noteId = noteId,
                uri = "file:///tmp/test.image",
                position = dao.maxImagePosition(noteId) + 1,
            )
        )

        val withImage = requireNotNull(dao.observeNoteWithTodos(noteId).first())
        assertEquals(listOf(imageId), withImage.images.map { it.id })
        assertEquals("file:///tmp/test.image", withImage.images.single().uri)

        dao.deleteImage(withImage.images.single())
        assertTrue(requireNotNull(dao.observeNoteWithTodos(noteId).first()).images.isEmpty())

        dao.insertImage(NoteImageEntity(noteId = noteId, uri = "file:///tmp/again.image"))
        dao.deleteNote(requireNotNull(dao.getNote(noteId)))

        assertTrue(dao.observeNoteWithTodos(noteId).first() == null)
    }

    @Test
    fun tagsCanBeAssignedAndFiltered() = runTest {
        val dao = database.noteDao()
        val workId = dao.insertNote(NoteEntity(title = "工作", updatedAt = 2L))
        val lifeId = dao.insertNote(NoteEntity(title = "生活", updatedAt = 1L))
        val tagId = dao.insertTag(TagEntity(name = "项目", icon = "📌"))

        dao.replaceTagsForNote(workId, listOf(tagId))

        val tagged = dao.observeNotes("", NoteFilter.tag(TagEntity(id = tagId, name = "项目")).type.daoValue, tagId).first()
        val untagged = dao.observeNotes("", NoteFilter.Untagged.type.daoValue, null).first()

        assertEquals(listOf(workId), tagged.map { it.note.id })
        assertEquals(listOf(lifeId), untagged.map { it.note.id })
        assertEquals("项目", tagged.single().tags.single().name)
    }

    @Test
    fun deleteTagKeepsNoteAndRemovesRelation() = runTest {
        val dao = database.noteDao()
        val noteId = dao.insertNote(NoteEntity(title = "保留"))
        val tagId = dao.insertTag(TagEntity(name = "临时"))
        dao.insertNoteTag(NoteTagCrossRef(noteId, tagId))

        dao.deleteTag(requireNotNull(dao.getTag(tagId)))

        val note = dao.observeNoteWithTodos(noteId).first()
        assertEquals("保留", note?.note?.title)
        assertTrue(note?.tags.orEmpty().isEmpty())
    }

    @Test
    fun filtersPinnedRemindersAndArchived() = runTest {
        val dao = database.noteDao()
        val pinnedId = dao.insertNote(NoteEntity(title = "置顶", isPinned = true, updatedAt = 3L))
        val reminderId = dao.insertNote(NoteEntity(title = "提醒", reminderAt = 99L, updatedAt = 2L))
        val archivedId = dao.insertNote(NoteEntity(title = "归档", isArchived = true, updatedAt = 1L))

        val pinned = dao.observeNotes("", NoteFilter.Pinned.type.daoValue, null).first()
        val reminders = dao.observeNotes("", NoteFilter.Reminders.type.daoValue, null).first()
        val archived = dao.observeNotes("", NoteFilter.Archived.type.daoValue, null).first()
        val all = dao.observeNotes("", NoteFilter.All.type.daoValue, null).first()

        assertEquals(listOf(pinnedId), pinned.map { it.note.id })
        assertEquals(listOf(reminderId), reminders.map { it.note.id })
        assertEquals(listOf(archivedId), archived.map { it.note.id })
        assertEquals(listOf(pinnedId, reminderId), all.map { it.note.id })
    }

    @Test
    fun migrationFromOneToLatestKeepsNotesAndCreatesManagementTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val databaseName = "migration-test.db"
        context.deleteDatabase(databaseName)
        context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null).use { oldDb ->
            oldDb.execSQL(
                """
                CREATE TABLE notes (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    title TEXT NOT NULL,
                    body TEXT NOT NULL,
                    isPinned INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    reminderAt INTEGER,
                    reminderDone INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            oldDb.execSQL(
                """
                CREATE TABLE todo_items (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    noteId INTEGER NOT NULL,
                    text TEXT NOT NULL,
                    isDone INTEGER NOT NULL,
                    position INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    FOREIGN KEY(noteId) REFERENCES notes(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            oldDb.execSQL("CREATE INDEX index_todo_items_noteId ON todo_items(noteId)")
            oldDb.execSQL(
                """
                INSERT INTO notes (id, title, body, isPinned, createdAt, updatedAt, reminderAt, reminderDone)
                VALUES (1, '旧笔记', '内容', 0, 1, 1, NULL, 0)
                """.trimIndent(),
            )
            oldDb.version = 1
        }

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = migratedDb.noteDao()
            val notes = dao.observeNotes("", NoteFilter.All.type.daoValue, null).first()
            assertEquals("旧笔记", notes.single().note.title)
            assertEquals(false, notes.single().note.isArchived)
            dao.insertImage(NoteImageEntity(noteId = notes.single().note.id, uri = "file:///tmp/migrated.image"))
            assertEquals("file:///tmp/migrated.image", requireNotNull(dao.observeNoteWithTodos(1).first()).images.single().uri)
        } finally {
            migratedDb.close()
        }
    }
}
