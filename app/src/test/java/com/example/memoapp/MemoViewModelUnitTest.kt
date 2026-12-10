package com.example.memoapp

import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.BackupImportResult
import com.example.memoapp.data.FontScaleMode
import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.data.NoteTemplates
import com.example.memoapp.data.ThemeMode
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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

    @Test
    fun searchHistoryRecordsDeduplicatesRemovesAndClears() = runTest(testDispatcher) {
        viewModel.recordSearchQuery("  Kotlin ")
        viewModel.recordSearchQuery("Compose")
        viewModel.recordSearchQuery("kotlin")
        assertEquals(listOf("kotlin", "Compose"), viewModel.searchHistory.value)
        assertEquals(listOf("kotlin", "Compose"), preferences.getSearchHistory())

        viewModel.removeSearchHistoryItem("Compose")
        assertEquals(listOf("kotlin"), viewModel.searchHistory.value)

        viewModel.clearSearchHistory()
        assertTrue(viewModel.searchHistory.value.isEmpty())
    }

    @Test
    fun batchTrashFlushesDraftAndBatchRestoreRecoversNotes() = runTest(testDispatcher) {
        val n1 = repository.createNote()
        val n2 = repository.createNote()
        viewModel.scheduleNoteContentSave(n1, "草稿标题", "草稿内容")

        var trashedCount = 0
        viewModel.moveNotesToTrash(listOf(n1, n2)) { trashedCount = it }
        advanceUntilIdle()

        assertEquals(2, trashedCount)
        assertTrue(requireNotNull(dao.getNote(n1)).isTrashed)
        assertEquals("草稿标题", requireNotNull(dao.getNote(n1)).title)
        assertTrue(requireNotNull(dao.getNote(n2)).isTrashed)

        var restoredCount = 0
        viewModel.restoreNotes(listOf(n1, n2)) { restoredCount = it }
        advanceUntilIdle()
        assertEquals(2, restoredCount)
        assertFalse(requireNotNull(dao.getNote(n1)).isTrashed)
        assertFalse(requireNotNull(dao.getNote(n2)).isTrashed)

        var deletedCount = 0
        viewModel.deleteNotesPermanently(listOf(n1, n2)) { deletedCount = it }
        advanceUntilIdle()
        assertEquals(2, deletedCount)
        assertNull(dao.getNote(n1))
        assertNull(dao.getNote(n2))
    }

    @Test
    fun setAllTodosDoneAndBackupExportImportWorkEndToEnd() = runTest(testDispatcher) {
        val noteId = repository.createNote()
        viewModel.scheduleNoteContentSave(noteId, "备份测试", "待导出正文")
        repository.addTodo(noteId)
        repository.addTodo(noteId)

        var updatedTodos = 0
        viewModel.setAllTodosDone(noteId, true) { updatedTodos = it }
        advanceUntilIdle()
        assertEquals(2, updatedTodos)
        assertTrue(dao.getTodosForNote(noteId).all { it.isDone })

        val exportLatch = CountDownLatch(1)
        var exportedJson: String? = null
        var exportError: Throwable? = null
        viewModel.exportBackupJson(
            onSuccess = {
                exportedJson = it
                exportLatch.countDown()
            },
            onError = {
                exportError = it
                exportLatch.countDown()
            },
        )
        val deadlineExport = System.currentTimeMillis() + 5_000L
        while (exportLatch.count > 0 && System.currentTimeMillis() < deadlineExport) {
            advanceUntilIdle()
            Thread.sleep(10)
        }
        assertTrue("导出超时", exportLatch.await(100, TimeUnit.MILLISECONDS))
        assertNull(exportError)
        val json = requireNotNull(exportedJson)
        assertTrue(json.contains("备份测试"))

        // 在全新仓库中验证导入回调
        val targetDao = FakeNoteDao()
        val targetRepo = MemoRepository(
            dao = targetDao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
        )
        val targetVm = MemoViewModel(repository = targetRepo, preferences = InMemoryMemoPreferences())
        val importLatch = CountDownLatch(1)
        var importResult: BackupImportResult? = null
        var importError: Throwable? = null
        targetVm.importBackupJson(
            json = json,
            onSuccess = {
                importResult = it
                importLatch.countDown()
            },
            onError = {
                importError = it
                importLatch.countDown()
            },
        )
        val deadlineImport = System.currentTimeMillis() + 5_000L
        while (importLatch.count > 0 && System.currentTimeMillis() < deadlineImport) {
            advanceUntilIdle()
            Thread.sleep(10)
        }
        assertTrue("导入超时", importLatch.await(100, TimeUnit.MILLISECONDS))
        assertNull(importError)
        assertEquals(1, importResult?.importedNotes)
    }

    @Test
    fun appearancePreferencesTemplatesAndBatchTaggingPersistAndApply() = runTest(testDispatcher) {
        assertEquals(ThemeMode.SYSTEM, viewModel.themeMode.value)
        assertEquals(FontScaleMode.NORMAL, viewModel.fontScaleMode.value)

        viewModel.setThemeMode(ThemeMode.DARK)
        viewModel.setFontScaleMode(FontScaleMode.LARGE)

        val restored = MemoViewModel(repository = repository, preferences = preferences)
        assertEquals(ThemeMode.DARK, restored.themeMode.value)
        assertEquals(FontScaleMode.LARGE, restored.fontScaleMode.value)

        var templateNoteId = 0L
        viewModel.createNoteFromTemplate(NoteTemplates.builtIn.first()) { templateNoteId = it }
        var sharedNoteId = 0L
        viewModel.createNoteWithContent("外部分享", "分享内容") { sharedNoteId = it }
        val tagId = repository.createTag("重要")
        advanceUntilIdle()

        assertTrue(templateNoteId > 0L)
        assertTrue(sharedNoteId > 0L)

        var taggedCount = 0
        viewModel.addTagToNotesBatch(listOf(templateNoteId, sharedNoteId), tagId) { taggedCount = it }
        advanceUntilIdle()
        assertEquals(2, taggedCount)
        assertEquals(listOf("重要"), requireNotNull(dao.getNoteWithTodos(templateNoteId)).tags.map { it.name })
        assertEquals(listOf("重要"), requireNotNull(dao.getNoteWithTodos(sharedNoteId)).tags.map { it.name })
    }

    @Test
    fun backgroundSettingsPersistClampScrimAndSwitchCustomWallpaper() = runTest(testDispatcher) {
        assertEquals(BackgroundPreset.DEFAULT, viewModel.backgroundSettings.value.preset)
        assertFalse(viewModel.backgroundSettings.value.hasActiveWallpaper)

        viewModel.setBackgroundPreset(BackgroundPreset.ANIME_SAKURA)
        assertEquals(BackgroundPreset.ANIME_SAKURA, viewModel.backgroundSettings.value.preset)
        assertTrue(viewModel.backgroundSettings.value.hasActiveWallpaper)

        viewModel.setBackgroundScrimAlpha(0.01f)
        assertEquals(BackgroundSettings.MIN_SCRIM_ALPHA, viewModel.backgroundSettings.value.scrimAlpha, 0.001f)
        viewModel.setBackgroundScrimAlpha(0.99f)
        assertEquals(BackgroundSettings.MAX_SCRIM_ALPHA, viewModel.backgroundSettings.value.scrimAlpha, 0.001f)

        viewModel.setAnimeAccentEnabled(false)
        assertFalse(viewModel.backgroundSettings.value.animeAccentEnabled)

        viewModel.setCustomBackgroundPath("  /data/user/0/app/files/backgrounds/bg_1.jpg  ")
        assertEquals(BackgroundPreset.CUSTOM_IMAGE, viewModel.backgroundSettings.value.preset)
        assertEquals("/data/user/0/app/files/backgrounds/bg_1.jpg", viewModel.backgroundSettings.value.customImagePath)

        val restored = MemoViewModel(repository = repository, preferences = preferences)
        assertEquals(BackgroundPreset.CUSTOM_IMAGE, restored.backgroundSettings.value.preset)
        assertEquals("/data/user/0/app/files/backgrounds/bg_1.jpg", restored.backgroundSettings.value.customImagePath)
        assertEquals(BackgroundSettings.MAX_SCRIM_ALPHA, restored.backgroundSettings.value.scrimAlpha, 0.001f)
        assertFalse(restored.backgroundSettings.value.animeAccentEnabled)
    }
}
