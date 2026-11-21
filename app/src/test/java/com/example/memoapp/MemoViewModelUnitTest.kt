package com.example.memoapp

import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.reminder.ReminderScheduler
import com.example.memoapp.ui.MemoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoViewModelUnitTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var dao: FakeNoteDao
    private lateinit var repository: MemoRepository
    private lateinit var preferences: InMemoryMemoPreferences
    private lateinit var viewModel: MemoViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        dao = FakeNoteDao()
        preferences = InMemoryMemoPreferences()
        repository = MemoRepository(
            dao = dao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
        )
        viewModel = MemoViewModel(
            repository = repository,
            saveDebounceMs = 300L,
            preferences = preferences,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun debouncedSaveCoalescesRapidEditsAndFlushesOnDemand() = runTest(testDispatcher) {
        val noteId = repository.createNote()

        viewModel.scheduleNoteContentSave(noteId, "草", "第1次")
        advanceTimeBy(100)
        viewModel.scheduleNoteContentSave(noteId, "草稿", "第2次完整内容")
        advanceTimeBy(100)

        // 尚未到 300ms 防抖时间，数据库仍是初始空内容
        assertEquals("", dao.getNote(noteId)?.title)

        // 主动 flush 立即落盘最新内容
        var flushed = false
        viewModel.flushPendingNoteSave(noteId) { flushed = true }
        advanceUntilIdle()

        assertEquals(true, flushed)
        assertEquals("草稿", dao.getNote(noteId)?.title)
        assertEquals("第2次完整内容", dao.getNote(noteId)?.body)
    }

    @Test
    fun finishEditingNoteDeletesBlankNewDraftAndKeepsEditedNote() = runTest(testDispatcher) {
        val blankId = repository.createNote()
        viewModel.finishEditingNote(blankId, cleanupBlankDraft = true) {}
        advanceUntilIdle()
        assertNull(dao.getNote(blankId))

        val editedId = repository.createNote()
        viewModel.scheduleNoteContentSave(editedId, "不为空", "保存下来")
        viewModel.finishEditingNote(editedId, cleanupBlankDraft = true) {}
        advanceUntilIdle()
        assertEquals("不为空", dao.getNote(editedId)?.title)
    }

    @Test
    fun selectedFilterTitleUpdatesWhenTagIsEditedAndResetsOnDelete() = runTest(testDispatcher) {
        val collector = backgroundScope.launch { viewModel.selectedFilter.collect() }

        val tagId = repository.createTag("旧标签")
        val tag = requireNotNull(dao.getTag(tagId))
        viewModel.setFilter(NoteFilter.tag(tag))
        advanceUntilIdle()
        assertEquals("旧标签", viewModel.selectedFilter.value.title)

        viewModel.updateTag(tag, "新标签")
        advanceUntilIdle()
        assertEquals("新标签", viewModel.selectedFilter.value.title)

        val updatedTag = requireNotNull(dao.getTag(tagId))
        viewModel.deleteTag(updatedTag)
        advanceUntilIdle()
        assertEquals(NoteFilterType.ALL, viewModel.selectedFilter.value.type)

        collector.cancel()
    }

    @Test
    fun moveNoteToTrashFlushesPendingDraftAndSupportsRestoreAndEmptyTrash() = runTest(testDispatcher) {
        val noteId = repository.createNote()
        viewModel.scheduleNoteContentSave(noteId, "未落盘标题", "未落盘正文")

        viewModel.moveNoteToTrash(noteId)
        advanceUntilIdle()

        val trashed = requireNotNull(dao.getNote(noteId))
        assertTrue(trashed.isTrashed)
        assertEquals("未落盘标题", trashed.title)
        assertEquals("未落盘正文", trashed.body)

        viewModel.restoreNote(noteId)
        advanceUntilIdle()
        assertFalse(requireNotNull(dao.getNote(noteId)).isTrashed)

        viewModel.moveNoteToTrash(noteId)
        advanceUntilIdle()

        var emptied = 0
        viewModel.emptyTrash { emptied = it }
        advanceUntilIdle()
        assertEquals(1, emptied)
        assertNull(dao.getNote(noteId))
    }

    @Test
    fun layoutModeTogglesAndPersistsInPreferences() = runTest(testDispatcher) {
        assertEquals(NoteLayoutMode.LIST, viewModel.layoutMode.value)

        viewModel.toggleLayoutMode()
        assertEquals(NoteLayoutMode.GRID, viewModel.layoutMode.value)
        assertEquals(NoteLayoutMode.GRID, preferences.getLayoutMode())

        val restoredViewModel = MemoViewModel(repository = repository, preferences = preferences)
        assertEquals(NoteLayoutMode.GRID, restoredViewModel.layoutMode.value)
    }
}
