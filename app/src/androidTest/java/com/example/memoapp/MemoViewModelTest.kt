package com.example.memoapp

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.reminder.ReminderScheduler
import com.example.memoapp.ui.MemoViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class MemoViewModelTest {
    private lateinit var database: AppDatabase
    private lateinit var viewModel: MemoViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        viewModel = MemoViewModel(
            MemoRepository(
                database.noteDao(),
                object : ReminderScheduler {
                    override fun schedule(note: com.example.memoapp.data.NoteEntity) = Unit
                    override fun cancel(noteId: Long) = Unit
                },
            )
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun searchCanCombineWithTagFilter() = runBlocking {
        val dao = database.noteDao()
        val noteId = viewModelCreateNote("购物清单", "买牛奶和面包")
        val tagId = dao.insertTag(com.example.memoapp.data.TagEntity(name = "生活", icon = "🏠"))
        dao.replaceTagsForNote(noteId, listOf(tagId))

        viewModel.setFilter(NoteFilter.tag(com.example.memoapp.data.TagEntity(id = tagId, name = "生活", icon = "🏠")))
        viewModel.setSearchQuery("牛奶")

        val notes = withTimeout(2_000) {
            viewModel.notes.first { it.size == 1 && it.single().note.id == noteId }
        }

        assertEquals("购物清单", notes.single().note.title)
    }

    @Test
    fun archivingRemovesNoteFromAllAndShowsInArchive() = runBlocking {
        val noteId = viewModelCreateNote("旧想法", "先收起来")

        viewModel.setArchived(noteId, archived = true)

        withTimeout(2_000) {
            viewModel.notes.first { it.none { note -> note.note.id == noteId } }
        }

        viewModel.setFilter(NoteFilter.Archived)
        val archived = withTimeout(2_000) {
            viewModel.notes.first { it.any { note -> note.note.id == noteId } }
        }

        assertEquals("旧想法", archived.single { it.note.id == noteId }.note.title)
    }

    private suspend fun viewModelCreateNote(title: String, body: String): Long {
        val repository = MemoRepository(
            database.noteDao(),
            object : ReminderScheduler {
                override fun schedule(note: com.example.memoapp.data.NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
        )
        return repository.createNote().also {
            repository.updateNoteContent(it, title, body)
        }
    }
}
