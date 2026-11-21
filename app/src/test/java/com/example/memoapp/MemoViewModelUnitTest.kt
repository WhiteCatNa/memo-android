package com.example.memoapp

import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoViewModelUnitTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var dao: FakeNoteDao
    private lateinit var repository: MemoRepository
    private lateinit var viewModel: MemoViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        dao = FakeNoteDao()
        repository = MemoRepository(
            dao = dao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
        )
        viewModel = MemoViewModel(repository = repository, saveDebounceMs = 300L)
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

        val tagId = repository.createTag("旧标签", "🏷")
        val tag = requireNotNull(dao.getTag(tagId))
        viewModel.setFilter(NoteFilter.tag(tag))
        advanceUntilIdle()
        assertEquals("🏷 旧标签", viewModel.selectedFilter.value.title)

        viewModel.updateTag(tag, "新标签", "✨")
        advanceUntilIdle()
        assertEquals("✨ 新标签", viewModel.selectedFilter.value.title)

        val updatedTag = requireNotNull(dao.getTag(tagId))
        viewModel.deleteTag(updatedTag)
        advanceUntilIdle()
        assertEquals(NoteFilterType.ALL, viewModel.selectedFilter.value.type)

        collector.cancel()
    }
}
