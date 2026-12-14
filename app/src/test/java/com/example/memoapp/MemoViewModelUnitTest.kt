package com.example.memoapp

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.example.memoapp.ai.AiConnectionTestResult
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.NoteAiAction
import com.example.memoapp.ai.NoteAiResult
import com.example.memoapp.ai.SecretKeyState
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.AiDraftSaveResult
import com.example.memoapp.data.AesGcmSecretCipher
import com.example.memoapp.data.AndroidMemoPreferences
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.BackupImportResult
import com.example.memoapp.data.FontScaleMode
import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.MemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteDao
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteImageStorage
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.data.NoteTemplate
import com.example.memoapp.data.NoteTemplates
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.data.SecretEnvelopeCodec
import com.example.memoapp.data.ThemeMode
import com.example.memoapp.data.TodoItemEntity
import com.example.memoapp.data.suspendRunCatching
import com.example.memoapp.reminder.ReminderScheduler
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.MemoWorkspaceCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class MemoViewModelUnitTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var testPersistenceScope: CoroutineScope
    private lateinit var dao: FakeNoteDao
    private lateinit var repository: MemoRepository
    private lateinit var preferences: InMemoryMemoPreferences
    private lateinit var viewModel: MemoViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        testPersistenceScope = CoroutineScope(SupervisorJob() + testDispatcher)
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
            persistenceScope = testPersistenceScope,
        )
    }

    @After
    fun tearDown() {
        testPersistenceScope.cancel()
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

    @Test
    fun createNoteWithImagesImportsAllImagesAndReturnsNoteId() = runTest(testDispatcher) {
        val storage = object : NoteImageStorage {
            var seq = 0
            override suspend fun copyFromUri(noteId: Long, sourceUri: String): String =
                "file:///app/note_images/note_${noteId}_${++seq}.image"
            override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
            override suspend fun deleteFile(uriString: String) = Unit
            override suspend fun deleteFiles(uriStrings: List<String>) = Unit
        }
        val repo = MemoRepository(
            dao = dao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
            imageStorage = storage,
        )
        val vm = MemoViewModel(repository = repo, preferences = preferences)

        var createdId: Long? = null
        var imported = -1
        var failed = -1
        vm.createNoteWithImages(
            title = "图文笔记",
            body = "包含两张图片",
            imageUris = listOf("content://img/1", "content://img/2"),
        ) { noteId, importedCount, failedCount ->
            createdId = noteId
            imported = importedCount
            failed = failedCount
        }
        advanceUntilIdle()

        assertTrue((createdId ?: 0L) > 0L)
        assertEquals(2, imported)
        assertEquals(0, failed)
        assertEquals(2, dao.getImagesForNote(createdId!!).size)
    }

    @Test
    fun createNoteWithImagesHandlesPartialFailureAndCleansUpBlankDraftOnTotalFailure() = runTest(testDispatcher) {
        val storage = object : NoteImageStorage {
            override suspend fun copyFromUri(noteId: Long, sourceUri: String): String {
                if (sourceUri.contains("bad")) {
                    throw IllegalStateException("模拟读取失败")
                }
                return "file:///app/note_images/ok_$noteId.image"
            }
            override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
            override suspend fun deleteFile(uriString: String) = Unit
            override suspend fun deleteFiles(uriStrings: List<String>) = Unit
        }
        val repo = MemoRepository(
            dao = dao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
            imageStorage = storage,
        )
        val vm = MemoViewModel(repository = repo, preferences = preferences)

        // 1. 部分失败：1 成功 1 失败 -> 保留笔记并返回 noteId
        var partialNoteId: Long? = null
        var partialImported = -1
        var partialFailed = -1
        vm.createNoteWithImages(
            title = "",
            body = "",
            imageUris = listOf("content://img/good1", "content://img/bad1"),
        ) { noteId, importedCount, failedCount ->
            partialNoteId = noteId
            partialImported = importedCount
            partialFailed = failedCount
        }
        advanceUntilIdle()
        assertTrue((partialNoteId ?: 0L) > 0L)
        assertEquals(1, partialImported)
        assertEquals(1, partialFailed)
        assertEquals(1, dao.getImagesForNote(partialNoteId!!).size)

        // 2. 全部失败且标题正文为空 -> 自动清理空白草稿并返回 noteId == null
        val beforeCount = dao.getAllNotesWithTodos().size
        var failedNoteId: Long? = -1L
        var failedImported = -1
        var failedCount = -1
        vm.createNoteWithImages(
            title = "   ",
            body = "\n",
            imageUris = listOf("content://img/bad1", "content://img/bad2"),
        ) { noteId, imported, failures ->
            failedNoteId = noteId
            failedImported = imported
            failedCount = failures
        }
        advanceUntilIdle()
        assertNull(failedNoteId)
        assertEquals(0, failedImported)
        assertEquals(2, failedCount)
        assertEquals(beforeCount, dao.getAllNotesWithTodos().size)

        // 3. 全部失败但有标题/正文 -> 保留文本笔记
        var textOnlyNoteId: Long? = null
        var textOnlyImported = -1
        var textOnlyFailed = -1
        vm.createNoteWithImages(
            title = "重要文字",
            body = "",
            imageUris = listOf("content://img/bad1"),
        ) { noteId, imported, failures ->
            textOnlyNoteId = noteId
            textOnlyImported = imported
            textOnlyFailed = failures
        }
        advanceUntilIdle()
        assertTrue((textOnlyNoteId ?: 0L) > 0L)
        assertEquals(0, textOnlyImported)
        assertEquals(1, textOnlyFailed)
        assertEquals("重要文字", dao.getNote(textOnlyNoteId!!)?.title)
    }

    @Test
    fun suspendRunCatchingPropagatesCancellationExceptionAndCapturesBusinessErrors() = runTest(testDispatcher) {
        val failure = suspendRunCatching<String> { throw IllegalStateException("业务异常") }
        assertTrue(failure.isFailure)
        assertEquals("业务异常", failure.exceptionOrNull()?.message)

        var cancellationPropagated = false
        try {
            suspendRunCatching { throw CancellationException("主动取消") }
        } catch (_: CancellationException) {
            cancellationPropagated = true
        }
        assertTrue("CancellationException 必须被重新抛出", cancellationPropagated)
    }

    @Test
    fun cancellingViewModelCoroutineDoesNotSwallowCancellationIntoOnErrorOrFailureCount() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        val cancellingStorage = object : NoteImageStorage {
            override suspend fun copyFromUri(noteId: Long, sourceUri: String): String {
                gate.await()
                return "file:///app/note_images/never.image"
            }
            override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
            override suspend fun deleteFile(uriString: String) = Unit
            override suspend fun deleteFiles(uriStrings: List<String>) = Unit
        }
        val repo = MemoRepository(
            dao = dao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
            imageStorage = cancellingStorage,
        )
        val vm = MemoViewModel(repository = repo, preferences = preferences)

        var completedCalled = false
        val noteId = repo.createNoteWithContent("取消测试", "正文")
        var importError: Throwable? = null
        vm.importAndAddImage(noteId, "content://img/slow") { importError = it }
        vm.createNoteWithImages(
            title = "",
            body = "",
            imageUris = listOf("content://img/slow"),
        ) { _, _, _ ->
            completedCalled = true
        }
        advanceUntilIdle()

        // 取消正在挂起的协程任务，验证 CancellationException 未被吞咽为业务失败回调
        gate.cancel(CancellationException("用户退出页面"))
        advanceUntilIdle()

        assertNull("取消异常不应触发 onError 回调", importError)
        assertFalse("取消异常不应伪造 createNoteWithImages 失败计数回调", completedCalled)
    }

    @Test
    fun updateAiSettingsAndReloadAiSettingsPreserveUnreadableCiphertextAndSurfaceEncryptionWarning() = runTest(testDispatcher) {
        val rawMap = linkedMapOf<String, Any?>()
        val fakePrefs = object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = LinkedHashMap(rawMap)
            override fun getString(key: String?, defValue: String?): String? = (rawMap[key] as? String) ?: defValue
            @Suppress("UNCHECKED_CAST")
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
                (rawMap[key] as? Set<String>)?.toMutableSet() ?: defValues
            override fun getInt(key: String?, defValue: Int): Int = (rawMap[key] as? Int) ?: defValue
            override fun getLong(key: String?, defValue: Long): Long = (rawMap[key] as? Long) ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float = (rawMap[key] as? Float) ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = (rawMap[key] as? Boolean) ?: defValue
            override fun contains(key: String?): Boolean = rawMap.containsKey(key)
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                private val pending = linkedMapOf<String, Any?>()
                override fun putString(k: String?, v: String?) = apply { if (k != null) pending[k] = v }
                override fun putStringSet(k: String?, v: MutableSet<String>?) = apply { if (k != null) pending[k] = v?.toSet() }
                override fun putInt(k: String?, v: Int) = apply { if (k != null) pending[k] = v }
                override fun putLong(k: String?, v: Long) = apply { if (k != null) pending[k] = v }
                override fun putFloat(k: String?, v: Float) = apply { if (k != null) pending[k] = v }
                override fun putBoolean(k: String?, v: Boolean) = apply { if (k != null) pending[k] = v }
                override fun remove(k: String?) = apply { if (k != null) pending[k] = null }
                override fun clear() = apply { rawMap.clear() }
                override fun commit(): Boolean { apply(); return true }
                override fun apply() { pending.forEach { (k, v) -> if (v == null) rawMap.remove(k) else rawMap[k] = v } }
            }
            override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
            override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        }

        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val keystoreDown = AtomicBoolean(false)
        val androidPrefs = AndroidMemoPreferences(fakePrefs, AesGcmSecretCipher { if (keystoreDown.get()) null else key })
        val vm = MemoViewModel(repository = repository, preferences = androidPrefs)

        val initSave = vm.updateAiSettings(AiSettings(deepSeekApiKey = "fake-vm-ds", sttApiKey = "fake-vm-stt", visionApiKey = "fake-vm-vision"))
        assertTrue(initSave.isSuccess)
        val savedCipher = rawMap["ai_deepseek_api_key"] as String
        assertTrue(SecretEnvelopeCodec.isEncrypted(savedCipher))

        // 故障期间重载 -> 标记 UNREADABLE；切换无关项 ttsAutoSpeak 不丢失旧密文
        keystoreDown.set(true)
        val duringOutage = vm.reloadAiSettings()
        assertEquals(SecretKeyState.UNREADABLE, duringOutage.deepSeekKeyState)
        val toggleTts = vm.updateAiSettings(duringOutage.copy(ttsAutoSpeak = true))
        assertTrue(toggleTts.isSuccess)
        assertTrue(vm.aiSettings.value.ttsAutoSpeak)
        assertEquals(savedCipher, rawMap["ai_deepseek_api_key"])

        // 故障期间尝试保存新密钥 -> 提示加密失败，绝不写明文且不伪造激活态
        val failedUpdate = vm.updateAiSettings(duringOutage.copy(deepSeekApiKey = "fake-vm-new-ds"))
        assertFalse(failedUpdate.isSuccess)
        assertNotNull(failedUpdate.warningMessage)
        assertEquals(savedCipher, rawMap["ai_deepseek_api_key"])
        assertEquals("", vm.aiSettings.value.deepSeekApiKey)

        // 故障恢复后重载 -> 完整恢复原始三类密钥
        keystoreDown.set(false)
        val recovered = vm.reloadAiSettings()
        assertEquals("fake-vm-ds", recovered.deepSeekApiKey)
        assertEquals("fake-vm-stt", recovered.sttApiKey)
        assertEquals("fake-vm-vision", recovered.visionApiKey)
        assertEquals(SecretKeyState.AVAILABLE, recovered.deepSeekKeyState)
    }

    @Test
    fun createNoteFromTemplateAndSaveAiMemoDraftSurfaceFailureAllowRetryAndPreserveCancellation() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        var failSecondTodo = true
        var failTagLink = true
        var cancelOnTodo = false
        var todoCount = 0
        val faultDao = object : NoteDao by baseDao {
            override suspend fun insertTodo(todo: TodoItemEntity): Long {
                todoCount++
                if (cancelOnTodo && todoCount == 2) {
                    throw CancellationException("模拟用户取消模板写入")
                }
                if (failSecondTodo && todoCount == 2) {
                    throw IllegalStateException("模拟模板第 2 条待办失败")
                }
                return baseDao.insertTodo(todo)
            }

            override suspend fun replaceTagsForNote(noteId: Long, tagIds: List<Long>) {
                if (failTagLink) {
                    throw IllegalStateException("模拟 AI 草稿最后关联失败")
                }
                baseDao.replaceTagsForNote(noteId, tagIds)
            }
        }
        val scheduled = mutableListOf<NoteEntity>()
        val repo = MemoRepository(
            dao = faultDao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) {
                    scheduled += note
                }
                override fun cancel(noteId: Long) = Unit
            },
            imageStorage = object : NoteImageStorage {
                override suspend fun copyFromUri(noteId: Long, sourceUri: String): String = sourceUri
                override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
                override suspend fun deleteFile(uriString: String) = Unit
                override suspend fun deleteFiles(uriStrings: List<String>) = Unit
            },
        )
        val vm = MemoViewModel(repository = repo, preferences = preferences)

        val oldNoteId = repo.createNoteWithContent("原笔记", "原正文")
        repo.addTagNamesToNote(oldNoteId, listOf("原标签"))

        val fakeTpl = NoteTemplate(
            id = "vm_fake_tpl",
            name = "VM测试模板",
            description = "验证失败可见与重试",
            title = "模板标题",
            body = "模板正文",
            todos = listOf("待办一", "待办二"),
        )
        var tplCreated: Long? = null
        var tplError: Throwable? = null
        vm.createNoteFromTemplate(
            template = fakeTpl,
            onCreated = { tplCreated = it },
            onError = { tplError = it },
        )
        advanceUntilIdle()
        assertNull("模板写入失败不应调用 onCreated", tplCreated)
        assertNotNull("模板写入失败必须通过 onError 可见，不得未捕获崩溃", tplError)
        assertEquals(listOf(oldNoteId), baseDao.getAllNotesWithTodos().map { it.note.id })

        // 故障解除后重试模板创建成功且无副本
        failSecondTodo = false
        tplError = null
        vm.createNoteFromTemplate(
            template = fakeTpl,
            onCreated = { tplCreated = it },
            onError = { tplError = it },
        )
        advanceUntilIdle()
        assertNotNull(tplCreated)
        assertNull(tplError)
        assertEquals(2, baseDao.getAllNotesWithTodos().size)

        // AI 草稿关联失败：无未捕获崩溃、无残余标签、无提醒调度；重试后成功且提醒仅一次
        val fakeDraft = AiMemoDraft(
            title = "VM测试AI草稿",
            body = "草稿正文",
            todos = listOf("任务甲"),
            tagNames = listOf("原标签", "VM草稿新标签"),
            reminderAt = System.currentTimeMillis() + 3_600_000L,
        )
        var draftCreated: Long? = null
        var draftError: Throwable? = null
        vm.saveAiMemoDraft(
            draft = fakeDraft,
            onCreated = { draftCreated = it },
            onError = { draftError = it },
        )
        advanceUntilIdle()
        assertNull(draftCreated)
        assertNotNull(draftError)
        assertEquals(2, baseDao.getAllNotesWithTodos().size)
        assertEquals(listOf("原标签"), baseDao.getAllTags().map { it.name })
        assertTrue(scheduled.isEmpty())

        failTagLink = false
        draftError = null
        vm.saveAiMemoDraft(
            draft = fakeDraft,
            onCreated = { draftCreated = it },
            onError = { draftError = it },
        )
        advanceUntilIdle()
        assertNotNull(draftCreated)
        assertNull(draftError)
        assertEquals(3, baseDao.getAllNotesWithTodos().size)
        assertEquals(listOf("原标签", "VM草稿新标签"), baseDao.getNoteWithTodos(draftCreated!!)?.tags?.map { it.name })
        assertEquals(1, scheduled.size)

        // 取消过程不触发 onError 误报、不保存半成品
        todoCount = 0
        cancelOnTodo = true
        var cancelCreated: Long? = null
        var cancelError: Throwable? = null
        vm.createNoteFromTemplate(
            template = fakeTpl,
            onCreated = { cancelCreated = it },
            onError = { cancelError = it },
        )
        advanceUntilIdle()
        assertNull(cancelCreated)
        assertNull("取消过程不得误报到 onError", cancelError)
        assertEquals(3, baseDao.getAllNotesWithTodos().size)
    }

    @Test
    fun saveVisionMemoDraftSurfacesCreateFailureWithoutCrashAndRetriesCleanly() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        var failTagLink = true
        val faultDao = object : NoteDao by baseDao {
            override suspend fun replaceTagsForNote(noteId: Long, tagIds: List<Long>) {
                if (failTagLink) throw IllegalStateException("模拟识图草稿落库关联失败")
                baseDao.replaceTagsForNote(noteId, tagIds)
            }
        }
        val repo = MemoRepository(
            dao = faultDao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
            imageStorage = object : NoteImageStorage {
                override suspend fun copyFromUri(noteId: Long, sourceUri: String): String = sourceUri
                override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
                override suspend fun deleteFile(uriString: String) = Unit
                override suspend fun deleteFiles(uriStrings: List<String>) = Unit
            },
        )
        val vm = MemoViewModel(repository = repo, preferences = preferences)
        val fakeDraft = AiMemoDraft(
            title = "识图假草稿",
            body = "识别正文",
            todos = listOf("核对单据"),
            tagNames = listOf("识图新标签"),
        )

        var createdId: Long? = null
        var saveErr: Throwable? = null
        vm.saveVisionMemoDraft(
            draft = fakeDraft,
            attachImageUri = null,
            onCreated = { createdId = it },
            onError = { saveErr = it },
        )
        advanceUntilIdle()
        assertNull(createdId)
        assertNotNull(saveErr)
        assertTrue(baseDao.getAllNotesWithTodos().isEmpty())
        assertTrue(baseDao.getAllTags().isEmpty())

        failTagLink = false
        saveErr = null
        vm.saveVisionMemoDraft(
            draft = fakeDraft,
            attachImageUri = null,
            onCreated = { createdId = it },
            onError = { saveErr = it },
        )
        advanceUntilIdle()
        assertNotNull(createdId)
        assertNull(saveErr)
        assertEquals(1, baseDao.getAllNotesWithTodos().size)
        assertEquals(listOf("识图新标签"), baseDao.getNoteWithTodos(createdId!!)?.tags?.map { it.name })
    }

    @Test
    fun saveAiMemoDraftPostCommitReminderFailureDistinguishesPartialSuccessAndRetriesSameNoteIdWithoutDuplicate() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        var failScheduleOnce = true
        val scheduled = mutableListOf<NoteEntity>()
        val flakyScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) {
                if (failScheduleOnce) {
                    failScheduleOnce = false
                    throw IllegalStateException("模拟系统闹钟服务短暂异常")
                }
                scheduled += note
            }

            override fun cancel(noteId: Long) = Unit
        }
        val repo = MemoRepository(
            dao = baseDao,
            reminderScheduler = flakyScheduler,
            imageStorage = object : NoteImageStorage {
                override suspend fun copyFromUri(noteId: Long, sourceUri: String): String = sourceUri
                override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
                override suspend fun deleteFile(uriString: String) = Unit
                override suspend fun deleteFiles(uriStrings: List<String>) = Unit
            },
        )
        val vm = MemoViewModel(repository = repo, preferences = preferences)

        val draft = AiMemoDraft(
            title = "提交后提醒抛错测试",
            body = "测试正文",
            todos = listOf("待办一"),
            tagNames = listOf("提醒标签"),
            reminderAt = System.currentTimeMillis() + 5_400_000L,
        )

        var createdCalled = false
        var partialResult: AiDraftSaveResult? = null
        var fullError: Throwable? = null
        vm.saveAiMemoDraft(
            draft = draft,
            onCreated = { createdCalled = true },
            onPartialSuccess = { partialResult = it },
            onError = { fullError = it },
        )
        advanceUntilIdle()

        assertFalse("提醒调度失败不得伪报完整成功", createdCalled)
        assertNull("笔记已提交时不得走 onError 误导整笔重创", fullError)
        assertNotNull(partialResult)
        assertTrue(partialResult!!.hasReminderFailure)
        assertEquals("笔记已保存，提醒设置失败", partialResult!!.formatPartialSuccessMessage())
        val savedId = partialResult!!.noteId
        assertEquals(listOf(savedId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertTrue(scheduled.isEmpty())

        // 只对同一个 savedId 重试提醒调度，最终仍只有一个笔记 ID
        var retryResult: AiDraftSaveResult? = null
        vm.retryDraftPostCommitSideEffects(
            noteId = savedId,
            retryReminder = true,
        ) { retryResult = it }
        advanceUntilIdle()

        assertNotNull(retryResult)
        assertTrue(retryResult!!.isFullySucceeded)
        assertEquals(savedId, retryResult!!.noteId)
        assertEquals("最终必须只有一个笔记 ID，禁止重复建笔记", listOf(savedId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertEquals(1, scheduled.size)
        assertEquals(savedId, scheduled.single().id)
    }

    @Test
    fun saveVisionMemoDraftAttachmentFailureReportsMissingPhotoPreservesNoteAndRetriesAttachOnSameId() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        var failCopyOnce = true
        val flakyImageStorage = object : NoteImageStorage {
            override suspend fun copyFromUri(noteId: Long, sourceUri: String): String {
                if (failCopyOnce) {
                    failCopyOnce = false
                    throw java.io.IOException("模拟假 URI 读图失败")
                }
                return "file:///app/note_images/fake_attached_${noteId}.image"
            }

            override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
            override suspend fun deleteFile(uriString: String) = Unit
            override suspend fun deleteFiles(uriStrings: List<String>) = Unit
        }
        val repo = MemoRepository(
            dao = baseDao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
            imageStorage = flakyImageStorage,
        )
        val vm = MemoViewModel(repository = repo, preferences = preferences)

        val draft = AiMemoDraft(
            title = "识图附原图测试",
            body = "识别出的黑板内容",
            todos = listOf("复习公式"),
            tagNames = listOf("识图"),
        )
        val fakeUri = "content://fake.provider/vision_photo_01.jpg"

        var createdCalled = false
        var partialResult: AiDraftSaveResult? = null
        var fullError: Throwable? = null
        vm.saveVisionMemoDraftWithUriString(
            draft = draft,
            attachImageUriString = fakeUri,
            onCreated = { createdCalled = true },
            onPartialSuccess = { partialResult = it },
            onError = { fullError = it },
        )
        advanceUntilIdle()

        assertFalse("原图未附上时不得静默吞错并伪报完整成功", createdCalled)
        assertNull("主笔记已落库时不得走 onError 触发重创整条笔记", fullError)
        assertNotNull(partialResult)
        assertTrue(partialResult!!.hasImageAttachFailure)
        assertFalse(partialResult!!.hasReminderFailure)
        assertEquals("笔记已保存，但原图未附上", partialResult!!.formatPartialSuccessMessage())
        val savedId = partialResult!!.noteId
        assertEquals(listOf(savedId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertEquals("识别出的黑板内容", baseDao.getNote(savedId)?.body)
        assertTrue("首次附原图失败后图片列表应为空", baseDao.getImagesForNote(savedId).isEmpty())

        // 只针对同一个 savedId 重试附加原图，绝不重建整条笔记
        var retryResult: AiDraftSaveResult? = null
        vm.retryDraftPostCommitSideEffects(
            noteId = savedId,
            retryReminder = false,
            attachImageUri = fakeUri,
        ) { retryResult = it }
        advanceUntilIdle()

        assertNotNull(retryResult)
        assertTrue(retryResult!!.isFullySucceeded)
        assertEquals(savedId, retryResult!!.noteId)
        assertEquals("重试附图后最终仍只有一个笔记 ID", listOf(savedId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertEquals(1, baseDao.getImagesForNote(savedId).size)
        assertEquals("file:///app/note_images/fake_attached_${savedId}.image", baseDao.getImagesForNote(savedId).single().uri)
    }

    @Test
    fun draftSaveAndSideEffectRetryDeduplicateConcurrentDoubleTapsAndReportExpiredReminderRetry() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        val insertGate = CompletableDeferred<Unit>()
        val imageGate = CompletableDeferred<Unit>()
        var insertNoteCalls = 0
        var copyImageCalls = 0
        val gatedDao = object : NoteDao by baseDao {
            override suspend fun insertNote(note: NoteEntity): Long {
                insertNoteCalls++
                insertGate.await()
                return baseDao.insertNote(note)
            }
        }
        val scheduled = mutableListOf<NoteEntity>()
        val repo = MemoRepository(
            dao = gatedDao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) {
                    scheduled += note
                }
                override fun cancel(noteId: Long) = Unit
            },
            imageStorage = object : NoteImageStorage {
                override suspend fun copyFromUri(noteId: Long, sourceUri: String): String {
                    copyImageCalls++
                    imageGate.await()
                    return "file:///app/note_images/dedup_${noteId}_${copyImageCalls}.image"
                }

                override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
                override suspend fun deleteFile(uriString: String) = Unit
                override suspend fun deleteFiles(uriStrings: List<String>) = Unit
            },
        )
        val vm = MemoViewModel(repository = repo, preferences = preferences)

        // 1. 保存窗口内双击 AI 草稿保存：防重入共享 in-flight 任务，只创建 1 条笔记
        val draft = AiMemoDraft(
            title = "防双击草稿",
            body = "正文内容",
            todos = listOf("待办1"),
            tagNames = listOf("防重"),
            reminderAt = System.currentTimeMillis() - 60_000L, // 已过期提醒，用于验证重试不误报成功
        )
        val createdIds = mutableListOf<Long>()
        val job1 = vm.saveAiMemoDraft(draft = draft, onCreated = { createdIds += it })
        val job2 = vm.saveAiMemoDraft(draft = draft, onCreated = { createdIds += it })
        assertTrue("双击应复用同一进行中保存任务", job1 === job2)
        testScheduler.runCurrent()
        assertEquals(1, insertNoteCalls)
        insertGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("防双击后最终只能有 1 条笔记", 1, baseDao.getAllNotesWithTodos().size)
        assertEquals(1, createdIds.size)
        val savedId = createdIds.single()

        // 2. 重试附图窗口内连点两次：按 noteId 防重入，只插入 1 张附件，不重复附图
        val retryResults = mutableListOf<AiDraftSaveResult>()
        val rJob1 = vm.retryDraftPostCommitSideEffects(
            noteId = savedId,
            retryReminder = false,
            attachImageUri = "content://fake.provider/double_tap.jpg",
        ) { retryResults += it }
        val rJob2 = vm.retryDraftPostCommitSideEffects(
            noteId = savedId,
            retryReminder = false,
            attachImageUri = "content://fake.provider/double_tap.jpg",
        ) { retryResults += it }
        assertTrue("同一 noteId 的副作用重试应防重入", rJob1 === rJob2)
        testScheduler.runCurrent()
        assertEquals(1, copyImageCalls)
        imageGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("连点重试附图后只能有 1 张附件", 1, baseDao.getImagesForNote(savedId).size)
        assertEquals(1, retryResults.size)
        assertTrue(retryResults.single().isFullySucceeded)

        // 3. 过期/已清除提醒调用 retryScheduleNoteReminder 返回 false 时，必须上报失败，绝不误报设置成功
        var expiredRetryResult: AiDraftSaveResult? = null
        vm.retryDraftPostCommitSideEffects(
            noteId = savedId,
            retryReminder = true,
        ) { expiredRetryResult = it }
        advanceUntilIdle()
        assertNotNull(expiredRetryResult)
        assertFalse("过期提醒重试返回 false 时不得误报成功", expiredRetryResult!!.isFullySucceeded)
        assertTrue(expiredRetryResult!!.hasReminderFailure)
        assertTrue(scheduled.isEmpty())
    }

    private open class StubAiService : AiMemoService {
        override suspend fun testDeepSeekConnection(settings: AiSettings): AiConnectionTestResult =
            AiConnectionTestResult(model = "fake-model", latencyMs = 10L)

        override suspend fun transcribeAudio(audioFile: File, settings: AiSettings): String = ""

        override suspend fun generateMemoDraft(
            transcript: String,
            existingTagNames: List<String>,
            settings: AiSettings,
            nowMillis: Long,
        ): AiMemoDraft = AiMemoDraft(title = "草稿", body = transcript)

        override suspend fun runNoteAction(
            action: NoteAiAction,
            title: String,
            body: String,
            existingTodos: List<String>,
            existingNoteTags: List<String>,
            allTagNames: List<String>,
            customPrompt: String,
            settings: AiSettings,
            nowMillis: Long,
            onStreamUpdate: ((contentSoFar: String, isThinking: Boolean) -> Unit)?,
        ): NoteAiResult = NoteAiResult(action = action)

        override suspend fun askWorkspace(
            question: String,
            notes: List<NoteWithTodos>,
            settings: AiSettings,
            nowMillis: Long,
            history: List<WorkspaceChatMessage>,
            focusedNoteIds: Set<Long>,
            onStreamUpdate: ((contentSoFar: String, isThinking: Boolean) -> Unit)?,
        ): WorkspaceQaResult = WorkspaceQaResult(answer = "收到：$question")

        override suspend fun generateDailyBrief(
            notes: List<NoteWithTodos>,
            settings: AiSettings,
            nowMillis: Long,
        ): AiMemoDraft = AiMemoDraft(title = "简报", body = notes.joinToString("\n") { "${it.note.title}:${it.note.body}" })

        override suspend fun summarizeSelectedNotes(
            notes: List<NoteWithTodos>,
            allTagNames: List<String>,
            settings: AiSettings,
            nowMillis: Long,
        ): AiMemoDraft = AiMemoDraft(title = "汇总", body = notes.joinToString("\n") { it.note.body })

        override suspend fun suggestBatchTags(
            notes: List<NoteWithTodos>,
            allTagNames: List<String>,
            settings: AiSettings,
        ): List<BatchTagSuggestion> = emptyList()

        override suspend fun analyzeImageBytes(
            imageBytes: ByteArray,
            mimeType: String,
            prompt: String,
            settings: AiSettings,
        ): String = ""
    }

    private fun noOpReminderScheduler(): ReminderScheduler = object : ReminderScheduler {
        override fun schedule(note: NoteEntity) = Unit
        override fun cancel(noteId: Long) = Unit
    }

    private fun clearViewModelViaStore(vm: MemoViewModel) {
        val store = ViewModelStore()
        val provider = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = vm as T
            },
        )
        provider.get(MemoViewModel::class.java)
        store.clear()
    }

    private suspend fun TestScope.awaitIoCondition(
        advanceClock: Boolean = true,
        timeoutMs: Long = 5_000L,
        message: String = "等待异步条件超时",
        condition: suspend () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            if (advanceClock) {
                advanceUntilIdle()
            } else {
                testScheduler.runCurrent()
            }
            if (!condition()) {
                Thread.sleep(10)
            }
        }
        assertTrue(message, condition())
    }

    @Test
    fun onClearedFlushesPendingDebouncedDraftAndPreservesInFlightSaveAfterViewModelClear() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        val inFlightGate = CompletableDeferred<Unit>()
        var blockNote2Write = false
        val gatedDao = object : NoteDao by baseDao {
            override suspend fun updateNoteContent(noteId: Long, title: String, body: String, updatedAt: Long) {
                if (blockNote2Write && title == "刷盘中标题") {
                    inFlightGate.await()
                }
                baseDao.updateNoteContent(noteId, title, body, updatedAt)
            }
        }
        val repo = MemoRepository(dao = gatedDao, reminderScheduler = noOpReminderScheduler())
        val note1 = repo.createNote()
        val note2 = repo.createNote()

        // 1. 仍在防抖窗口内的未落盘草稿：ViewModelStore.clear() 取消 viewModelScope 后，onCleared 仍通过 persistenceScope 落盘
        val vm1 = MemoViewModel(
            repository = repo,
            saveDebounceMs = 300L,
            preferences = InMemoryMemoPreferences(),
            persistenceScope = testPersistenceScope,
        )
        vm1.scheduleNoteContentSave(note1, "未落盘草稿", "退出前输入")
        advanceTimeBy(100)
        assertEquals("", baseDao.getNote(note1)?.body)

        clearViewModelViaStore(vm1)
        advanceUntilIdle()
        assertEquals("未落盘草稿", baseDao.getNote(note1)?.title)
        assertEquals("退出前输入", baseDao.getNote(note1)?.body)

        // 2. 已触发 flush 且正在写库的 save：clear() 取消 viewModelScope 后不得中断写库
        val vm2 = MemoViewModel(
            repository = repo,
            saveDebounceMs = 300L,
            preferences = InMemoryMemoPreferences(),
            persistenceScope = testPersistenceScope,
        )
        blockNote2Write = true
        vm2.scheduleNoteContentSave(note2, "刷盘中标题", "刷盘中正文")
        vm2.flushPendingNoteSave(note2)
        testScheduler.runCurrent()
        assertEquals("", baseDao.getNote(note2)?.body)

        clearViewModelViaStore(vm2)
        inFlightGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("刷盘中标题", baseDao.getNote(note2)?.title)
        assertEquals("刷盘中正文", baseDao.getNote(note2)?.body)

        // 3. 使用默认 persistenceScope（Dispatchers.IO）时，onCleared 也能独立落盘
        val note3 = repo.createNote()
        val defaultScopeVm = MemoViewModel(
            repository = repo,
            saveDebounceMs = 300L,
            preferences = InMemoryMemoPreferences(),
        )
        defaultScopeVm.scheduleNoteContentSave(note3, "默认作用域标题", "默认作用域正文")
        clearViewModelViaStore(defaultScopeVm)
        awaitIoCondition(message = "默认 persistenceScope 未在 onCleared 后落盘") {
            baseDao.getNote(note3)?.body == "默认作用域正文"
        }
        assertEquals("默认作用域标题", baseDao.getNote(note3)?.title)
    }

    @Test
    fun noteSwitchFinishEditingFlushAndDuplicateWaitForInFlightDebouncedSaveWithoutCancellingOrDeleting() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        val note1Gate = CompletableDeferred<Unit>()
        val note3Gate = CompletableDeferred<Unit>()
        var note1WriteEntered = false
        var note1WriteCancelled = false
        var note3WriteEntered = false
        var deleteNoteCalls = 0
        val gatedDao = object : NoteDao by baseDao {
            override suspend fun updateNoteContent(noteId: Long, title: String, body: String, updatedAt: Long) {
                if (title == "笔记一标题") {
                    note1WriteEntered = true
                    try {
                        note1Gate.await()
                    } catch (c: CancellationException) {
                        note1WriteCancelled = true
                        throw c
                    }
                } else if (title == "待复制最新标题") {
                    note3WriteEntered = true
                    note3Gate.await()
                }
                baseDao.updateNoteContent(noteId, title, body, updatedAt)
            }

            override suspend fun deleteNote(note: NoteEntity) {
                deleteNoteCalls++
                baseDao.deleteNote(note)
            }
        }
        val repo = MemoRepository(dao = gatedDao, reminderScheduler = noOpReminderScheduler())
        val vm = MemoViewModel(
            repository = repo,
            saveDebounceMs = 300L,
            preferences = InMemoryMemoPreferences(),
            persistenceScope = testPersistenceScope,
        )

        val note1 = repo.createNote()
        val note2 = repo.createNote()

        // 防抖到期后 note1 进入写库并挂起
        vm.scheduleNoteContentSave(note1, "笔记一标题", "笔记一正文")
        advanceTimeBy(300)
        testScheduler.runCurrent()
        assertTrue("note1 写库应已开始", note1WriteEntered)

        // (a) 此时切换到 note2，不得取消 note1 正在进行的写库
        vm.scheduleNoteContentSave(note2, "笔记二标题", "笔记二正文")
        testScheduler.runCurrent()
        assertFalse("切换笔记不得取消前一篇正在进行的数据库写入", note1WriteCancelled)

        // (b) 此时退出编辑页并开启空白清理，以及调用 flushPendingNoteSave，均必须等待 note1 写库提交后再执行
        var finishCalled = false
        var flushCalled = false
        vm.finishEditingNote(note1, cleanupBlankDraft = true) { finishCalled = true }
        vm.flushPendingNoteSave(note1) { flushCalled = true }
        testScheduler.runCurrent()
        assertFalse("写库未完成前不得提前回调 finishEditingNote", finishCalled)
        assertFalse("写库未完成前不得提前回调 onFlushed", flushCalled)
        assertEquals("写库未完成前不得误删新建非空笔记", 0, deleteNoteCalls)

        // 放行 note1 写库后，note1 保留完整内容，note2 随后防抖落盘
        note1Gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(finishCalled)
        assertTrue(flushCalled)
        assertEquals(0, deleteNoteCalls)
        assertEquals("笔记一标题", baseDao.getNote(note1)?.title)
        assertEquals("笔记一正文", baseDao.getNote(note1)?.body)
        assertEquals("笔记二标题", baseDao.getNote(note2)?.title)
        assertEquals("笔记二正文", baseDao.getNote(note2)?.body)

        // (c) duplicateNote 在写库进行中时也必须等待写库完成后再复制最新内容
        val note3 = repo.createNote()
        vm.scheduleNoteContentSave(note3, "待复制最新标题", "待复制最新正文")
        advanceTimeBy(300)
        testScheduler.runCurrent()
        assertTrue(note3WriteEntered)

        var duplicatedId: Long? = null
        vm.duplicateNote(note3) { duplicatedId = it }
        testScheduler.runCurrent()
        assertNull("写库未提交前不得复制旧内容", duplicatedId)

        note3Gate.complete(Unit)
        advanceUntilIdle()
        assertNotNull(duplicatedId)
        assertEquals("待复制最新标题（副本）", baseDao.getNote(duplicatedId!!)?.title)
        assertEquals("待复制最新正文", baseDao.getNote(duplicatedId!!)?.body)
    }

    @Test
    fun concurrentNoteContentWritesSerializeInStrictSubmissionOrderWithoutStaleOverwrite() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        val gates = linkedMapOf(
            "v1" to CompletableDeferred<Unit>(),
            "v2" to CompletableDeferred<Unit>(),
            "v3" to CompletableDeferred<Unit>(),
        )
        val startedBodies = mutableListOf<String>()
        val inFlight = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)

        val gatedDao = object : NoteDao by baseDao {
            override suspend fun updateNoteContent(noteId: Long, title: String, body: String, updatedAt: Long) {
                val active = inFlight.incrementAndGet()
                maxConcurrent.accumulateAndGet(active) { a, b -> maxOf(a, b) }
                startedBodies += body
                try {
                    gates[body]?.await()
                    baseDao.updateNoteContent(noteId, title, body, updatedAt)
                } finally {
                    inFlight.decrementAndGet()
                }
            }
        }
        val repo = MemoRepository(dao = gatedDao, reminderScheduler = noOpReminderScheduler())
        val vm = MemoViewModel(
            repository = repo,
            saveDebounceMs = 300L,
            preferences = InMemoryMemoPreferences(),
            persistenceScope = testPersistenceScope,
        )
        val noteId = repo.createNote()

        vm.scheduleNoteContentSave(noteId, "版本", "v1")
        vm.flushPendingNoteSave(noteId)
        testScheduler.runCurrent()
        assertEquals(listOf("v1"), startedBodies)

        // 在 v1 挂起期间连续触发 v2 与 v3，即使提前完成 v2/v3 的 gate 也必须严格按 v1 -> v2 -> v3 串行写入
        vm.updateNoteContent(noteId, "版本", "v2")
        vm.updateNoteContent(noteId, "版本", "v3")
        gates.getValue("v2").complete(Unit)
        gates.getValue("v3").complete(Unit)
        testScheduler.runCurrent()
        assertEquals("v1 未完成前 v2/v3 不得并发进入写库", listOf("v1"), startedBodies)

        gates.getValue("v1").complete(Unit)
        advanceUntilIdle()

        assertEquals(1, maxConcurrent.get())
        assertEquals(listOf("v1", "v2", "v3"), startedBodies)
        assertEquals("最终落盘内容不得被旧写回滚覆盖", "v3", baseDao.getNote(noteId)?.body)
    }

    @Test
    fun cancellingWorkspaceAiJobDoesNotLoseUnsavedDraftAndDailyBriefReadsFlushedDraft() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        val saveGate = CompletableDeferred<Unit>()
        var blockDraftWrite = true
        var writeEntered = false
        val gatedDao = object : NoteDao by baseDao {
            override suspend fun updateNoteContent(noteId: Long, title: String, body: String, updatedAt: Long) {
                if (blockDraftWrite && body == "取消AI后仍应保留的正文") {
                    writeEntered = true
                    saveGate.await()
                }
                baseDao.updateNoteContent(noteId, title, body, updatedAt)
            }
        }

        var askCalled = false
        var briefNotesCaptured: List<NoteWithTodos>? = null
        val aiService = object : StubAiService() {
            override suspend fun askWorkspace(
                question: String,
                notes: List<NoteWithTodos>,
                settings: AiSettings,
                nowMillis: Long,
                history: List<WorkspaceChatMessage>,
                focusedNoteIds: Set<Long>,
                onStreamUpdate: ((String, Boolean) -> Unit)?,
            ): WorkspaceQaResult {
                askCalled = true
                return WorkspaceQaResult(answer = "不应执行")
            }

            override suspend fun generateDailyBrief(
                notes: List<NoteWithTodos>,
                settings: AiSettings,
                nowMillis: Long,
            ): AiMemoDraft {
                briefNotesCaptured = notes
                return AiMemoDraft(title = "今日简报", body = "ok")
            }
        }
        val repo = MemoRepository(dao = gatedDao, reminderScheduler = noOpReminderScheduler())
        val vm = MemoViewModel(
            repository = repo,
            saveDebounceMs = 300L,
            preferences = InMemoryMemoPreferences(),
            aiMemoService = aiService,
            persistenceScope = testPersistenceScope,
        )

        val noteId = repo.createNote()
        vm.scheduleNoteContentSave(noteId, "重要草稿", "取消AI后仍应保留的正文")

        var askSucceeded = false
        var askErrored = false
        val askJob = vm.askWorkspaceAi(
            question = "帮我总结",
            onSuccess = { askSucceeded = true },
            onError = { askErrored = true },
        )
        testScheduler.runCurrent()
        assertTrue("触发 AI 问答应已启动挂起草稿落盘", writeEntered)

        // 在写库挂起期间取消 AI 问答任务：AI 任务取消且无孤儿消息，但草稿写入继续完成
        askJob.cancel()
        saveGate.complete(Unit)
        advanceUntilIdle()

        assertFalse(askCalled)
        assertFalse(askSucceeded)
        assertFalse(askErrored)
        assertTrue(vm.workspaceChatMessages.value.isEmpty())
        assertEquals("重要草稿", baseDao.getNote(noteId)?.title)
        assertEquals("取消AI后仍应保留的正文", baseDao.getNote(noteId)?.body)

        // 每日简报在读库前必须先刷入挂起草稿
        blockDraftWrite = false
        vm.scheduleNoteContentSave(noteId, "最新简报标题", "最新简报内容")
        var briefDone = false
        vm.generateDailyBriefAi(
            onSuccess = { briefDone = true },
            onError = { throw it },
        )
        awaitIoCondition(advanceClock = false, message = "generateDailyBriefAi 回调超时") { briefDone }
        val captured = requireNotNull(briefNotesCaptured).single { it.note.id == noteId }
        assertEquals("最新简报标题", captured.note.title)
        assertEquals("最新简报内容", captured.note.body)
    }

    @Test
    fun clearWorkspaceChatHistoryCancelsInFlightAskSuppressesGhostMessagesAndPreservesActionLock() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        val txEntered = AtomicBoolean(false)
        val txGate = CompletableDeferred<Unit>()
        var blockActionTx = false
        val gatedDao = object : NoteDao by baseDao {
            override suspend fun runInTransaction(block: suspend () -> Unit) {
                if (blockActionTx) {
                    txEntered.set(true)
                    txGate.await()
                }
                baseDao.runInTransaction(block)
            }
        }
        val repo = MemoRepository(dao = gatedDao, reminderScheduler = noOpReminderScheduler())
        val noteId = repo.createNoteWithContent("原标题", "原正文")

        val askEntered = AtomicBoolean(false)
        val askGate = CompletableDeferred<Unit>()
        var blockAskOnce = true
        val aiService = object : StubAiService() {
            override suspend fun askWorkspace(
                question: String,
                notes: List<NoteWithTodos>,
                settings: AiSettings,
                nowMillis: Long,
                history: List<WorkspaceChatMessage>,
                focusedNoteIds: Set<Long>,
                onStreamUpdate: ((String, Boolean) -> Unit)?,
            ): WorkspaceQaResult {
                if (blockAskOnce) {
                    blockAskOnce = false
                    askEntered.set(true)
                    try {
                        askGate.await()
                    } catch (_: CancellationException) {
                        // 模拟网络层在取消边界仍返回结果的场景，验证协调器同样阻断幽灵回复与迟到流
                    }
                    onStreamUpdate?.invoke("清空后的迟到流片段", false)
                    return WorkspaceQaResult(answer = "不应出现的幽灵回复")
                }
                return WorkspaceQaResult(
                    answer = "可执行的修改方案",
                    actions = listOf(
                        WorkspaceAiAction(
                            type = WorkspaceAiActionType.UPDATE_NOTE,
                            noteId = noteId,
                            title = "AI 改后标题",
                        ),
                    ),
                )
            }
        }
        val prefs = InMemoryMemoPreferences()
        val vm = MemoViewModel(
            repository = repo,
            saveDebounceMs = 300L,
            preferences = prefs,
            aiMemoService = aiService,
            persistenceScope = testPersistenceScope,
        )

        // 1. 清空历史应取消进行中的 askWorkspaceAi，阻断迟到流输出与幽灵 assistant 消息落盘
        val streamed = mutableListOf<String>()
        var ghostSuccess = false
        var ghostError: Throwable? = null
        vm.askWorkspaceAi(
            question = "第一轮提问",
            onStreamUpdate = { chunk, _ -> streamed += chunk },
            onSuccess = { ghostSuccess = true },
            onError = { ghostError = it },
        )
        awaitIoCondition(message = "askWorkspaceAi 未进入等待") { askEntered.get() }
        assertEquals(1, vm.workspaceChatMessages.value.size)

        vm.clearWorkspaceChatHistory()
        assertTrue(vm.workspaceChatMessages.value.isEmpty())
        assertEquals("", prefs.getWorkspaceChatHistoryJson())

        askGate.complete(Unit)
        advanceUntilIdle()
        assertTrue("清空后不得残留或复活幽灵消息", vm.workspaceChatMessages.value.isEmpty())
        assertEquals("", prefs.getWorkspaceChatHistoryJson())
        assertTrue("清空后不得继续向 UI 推送迟到流输出", streamed.isEmpty())
        assertFalse(ghostSuccess)
        assertNull(ghostError)

        // 2. 执行动作进行中清空历史：不得破坏同 messageId 的防重入锁，且完成后不得向已清空状态泄漏撤销快照
        var secondAskDone = false
        vm.askWorkspaceAi(
            question = "准备执行动作",
            onSuccess = { secondAskDone = true },
            onError = { throw it },
        )
        awaitIoCondition(message = "第二轮 askWorkspaceAi 超时") { secondAskDone }
        val actionMsg = vm.workspaceChatMessages.value.last()

        blockActionTx = true
        var firstExecDone = false
        vm.executeWorkspaceAiActions(
            messageId = actionMsg.id,
            actions = actionMsg.actions,
            onCompleted = { firstExecDone = true },
            onError = { throw it },
        )
        awaitIoCondition(message = "executeWorkspaceAiActions 未进入事务") { txEntered.get() }

        vm.clearWorkspaceChatHistory()

        var reentrantError: Throwable? = null
        vm.executeWorkspaceAiActions(
            messageId = actionMsg.id,
            actions = actionMsg.actions,
            onError = { reentrantError = it },
        )
        assertNotNull("清空历史不得解除进行中动作的防重入保护", reentrantError)

        blockActionTx = false
        txGate.complete(Unit)
        awaitIoCondition(message = "首个 executeWorkspaceAiActions 未完成") { firstExecDone }

        assertTrue("旧 epoch 动作完成后不得回写已清空的聊天记录", vm.workspaceChatMessages.value.isEmpty())
        var staleUndoError: Throwable? = null
        vm.undoWorkspaceAiActions(
            messageId = actionMsg.id,
            onError = { staleUndoError = it },
        )
        assertNotNull("旧 epoch 动作完成后不得泄漏不可达的撤销快照", staleUndoError)
    }

    @Test
    fun workspaceActionsAndQuestionsSerializeAndHandlePreStartCancelPostCommitCancelAndCallbackErrors() = runTest(testDispatcher) {
        val baseDao = FakeNoteDao()
        val concurrentTx = AtomicInteger(0)
        val maxConcurrentTx = AtomicInteger(0)
        val firstTxEntered = AtomicBoolean(false)
        val firstTxGate = CompletableDeferred<Unit>()
        var blockFirstTx = false
        var cancelJobAfterUndoCommit: (() -> Unit)? = null

        val instrumentDao = object : NoteDao by baseDao {
            override suspend fun runInTransaction(block: suspend () -> Unit) {
                val active = concurrentTx.incrementAndGet()
                maxConcurrentTx.accumulateAndGet(active) { a, b -> maxOf(a, b) }
                try {
                    if (blockFirstTx && firstTxEntered.compareAndSet(false, true)) {
                        firstTxGate.await()
                    }
                    baseDao.runInTransaction(block)
                    cancelJobAfterUndoCommit?.let { triggerCancel ->
                        cancelJobAfterUndoCommit = null
                        triggerCancel()
                    }
                } finally {
                    concurrentTx.decrementAndGet()
                }
            }
        }
        val repo = MemoRepository(dao = instrumentDao, reminderScheduler = noOpReminderScheduler())
        val noteId = repo.createNoteWithContent("原始标题", "原始正文")

        val ask1Entered = AtomicBoolean(false)
        val ask1Gate = CompletableDeferred<Unit>()
        val capturedHistories = mutableListOf<List<WorkspaceChatMessage>>()
        val aiService = object : StubAiService() {
            override suspend fun askWorkspace(
                question: String,
                notes: List<NoteWithTodos>,
                settings: AiSettings,
                nowMillis: Long,
                history: List<WorkspaceChatMessage>,
                focusedNoteIds: Set<Long>,
                onStreamUpdate: ((String, Boolean) -> Unit)?,
            ): WorkspaceQaResult {
                capturedHistories += history
                return when (question) {
                    "第一问" -> {
                        ask1Entered.set(true)
                        ask1Gate.await()
                        WorkspaceQaResult(
                            answer = "答1",
                            actions = listOf(
                                WorkspaceAiAction(
                                    type = WorkspaceAiActionType.UPDATE_NOTE,
                                    noteId = noteId,
                                    title = "动作A标题",
                                ),
                            ),
                        )
                    }
                    "第二问" -> WorkspaceQaResult(
                        answer = "答2",
                        actions = listOf(
                            WorkspaceAiAction(
                                type = WorkspaceAiActionType.UPDATE_NOTE,
                                noteId = noteId,
                                title = "动作B标题",
                            ),
                        ),
                    )
                    else -> WorkspaceQaResult(answer = "普通回复")
                }
            }
        }

        val prefs = InMemoryMemoPreferences()
        val vm = MemoViewModel(
            repository = repo,
            saveDebounceMs = 300L,
            preferences = prefs,
            aiMemoService = aiService,
            persistenceScope = testPersistenceScope,
        )

        // 1. 未进入协程前即取消 askWorkspaceAi，不得持久化孤儿 user 消息
        val preCancelAsk = vm.askWorkspaceAi(
            question = "未启动提问",
            onSuccess = { throw AssertionError("不应成功") },
            onError = { throw AssertionError("不应报错") },
        )
        preCancelAsk.cancel()
        advanceUntilIdle()
        assertTrue(vm.workspaceChatMessages.value.isEmpty())
        assertEquals("", prefs.getWorkspaceChatHistoryJson())

        // 2. 重叠发起两次 askWorkspaceAi：严格串行，history 不含未回答的 user 消息，顺序恒为 [U1, A1, U2, A2]
        var ask1Done = false
        var ask2Done = false
        vm.askWorkspaceAi(
            question = "第一问",
            onSuccess = { ask1Done = true },
            onError = { throw it },
        )
        vm.askWorkspaceAi(
            question = "第二问",
            onSuccess = { ask2Done = true },
            onError = { throw it },
        )
        awaitIoCondition(message = "第一问未进入挂起") { ask1Entered.get() }
        assertEquals(1, capturedHistories.size)
        ask1Gate.complete(Unit)
        awaitIoCondition(message = "两轮问答未按序完成") { ask1Done && ask2Done }

        assertEquals(2, capturedHistories.size)
        assertTrue(capturedHistories[0].isEmpty())
        assertEquals(listOf("user" to "第一问", "assistant" to "答1"), capturedHistories[1].map { it.role to it.content })
        assertEquals(
            listOf("user" to "第一问", "assistant" to "答1", "user" to "第二问", "assistant" to "答2"),
            vm.workspaceChatMessages.value.map { it.role to it.content },
        )

        val msgA = vm.workspaceChatMessages.value[1]
        val msgB = vm.workspaceChatMessages.value[3]

        // 3. 启动前立即取消 executeWorkspaceAiActions，不得永久卡死 inFlightWorkspaceActionMsgIds
        val preCancelExec = vm.executeWorkspaceAiActions(msgA.id, msgA.actions)
        preCancelExec.cancel()
        advanceUntilIdle()

        // 4. 不同 messageId 并发执行动作时必须全局串行（maxConcurrentTx == 1）
        blockFirstTx = true
        var execADone = false
        var execBDone = false
        vm.executeWorkspaceAiActions(msgA.id, msgA.actions, onCompleted = { execADone = true }, onError = { throw it })
        vm.executeWorkspaceAiActions(msgB.id, msgB.actions, onCompleted = { execBDone = true }, onError = { throw it })
        awaitIoCondition(message = "动作A未进入事务") { firstTxEntered.get() }
        assertEquals("动作A未提交前动作B不得并发进入事务", 1, concurrentTx.get())
        firstTxGate.complete(Unit)
        awaitIoCondition(message = "动作A/B未完成") { execADone && execBDone }
        assertEquals(1, maxConcurrentTx.get())
        assertEquals("动作B标题", baseDao.getNote(noteId)?.title)

        // 5. 启动前立即取消 undoWorkspaceAiActions，不得丢弃快照或卡死锁
        val preCancelUndo = vm.undoWorkspaceAiActions(msgB.id)
        preCancelUndo.cancel()
        advanceUntilIdle()

        // 6. undo 在 IO 事务已提交后、切回 Main 前被取消：必须消费快照并更新 canUndoActions=false，禁止二次撤销
        var undoCompletedCalled = false
        var undoErrorCalled = false
        lateinit var undoJob: Job
        cancelJobAfterUndoCommit = { undoJob.cancel() }
        undoJob = vm.undoWorkspaceAiActions(
            messageId = msgB.id,
            onCompleted = { undoCompletedCalled = true },
            onError = { undoErrorCalled = true },
        )
        awaitIoCondition(message = "被取消的 undoJob 未结束") { undoJob.isCompleted }
        assertFalse(undoCompletedCalled)
        assertFalse(undoErrorCalled)
        assertEquals("动作A标题", baseDao.getNote(noteId)?.title)
        val msgBAfterUndo = vm.workspaceChatMessages.value.first { it.id == msgB.id }
        assertFalse("已提交的撤销在取消后不得残留 canUndoActions=true", msgBAfterUndo.canUndoActions)
        assertTrue(msgBAfterUndo.actionsUndone)

        var doubleUndoErr: Throwable? = null
        vm.undoWorkspaceAiActions(msgB.id, onError = { doubleUndoErr = it })
        assertNotNull("已提交的撤销在取消后不得重新放回快照允许二次撤销", doubleUndoErr)

        // 7. onSuccess / onCompleted / persist 异常不得误触发 rollbackOrphanUserMessage、放回快照或误报 onError
        val uncaughtErrors = mutableListOf<Throwable>()
        val coordScope = CoroutineScope(
            SupervisorJob() + testDispatcher + CoroutineExceptionHandler { _, err -> uncaughtErrors += err },
        )
        try {
            val flakyPrefs = object : MemoPreferences by InMemoryMemoPreferences() {
                var failAllWrites = true
                override fun setWorkspaceChatHistoryJson(json: String) {
                    if (failAllWrites) {
                        throw IllegalStateException("模拟磁盘写入失败")
                    }
                }
            }
            val coordinator = MemoWorkspaceCoordinator(
                scope = coordScope,
                repository = repo,
                preferences = flakyPrefs,
                aiMemoService = object : StubAiService() {
                    override suspend fun askWorkspace(
                        question: String,
                        notes: List<NoteWithTodos>,
                        settings: AiSettings,
                        nowMillis: Long,
                        history: List<WorkspaceChatMessage>,
                        focusedNoteIds: Set<Long>,
                        onStreamUpdate: ((String, Boolean) -> Unit)?,
                    ): WorkspaceQaResult = WorkspaceQaResult(
                        answer = "收到：$question",
                        actions = listOf(
                            WorkspaceAiAction(
                                type = WorkspaceAiActionType.UPDATE_NOTE,
                                noteId = noteId,
                                title = "回调测试标题",
                            ),
                        ),
                    )
                },
                getAiSettings = { AiSettings() },
                flushPendingDrafts = {},
            )
            var onErrorAfterSuccessCalled = false
            val throwJob = coordinator.askWorkspaceAi(
                question = "回调抛错测试",
                onSuccess = { throw IllegalStateException("模拟 UI onSuccess 异常") },
                onError = { onErrorAfterSuccessCalled = true },
            )
            awaitIoCondition(message = "coordinator ask 未结束") { throwJob.isCompleted }
            assertFalse("onSuccess 抛错后绝不能再回调 onError", onErrorAfterSuccessCalled)
            assertEquals(1, uncaughtErrors.size)
            assertEquals(
                listOf("user" to "回调抛错测试", "assistant" to "收到：回调抛错测试"),
                coordinator.workspaceChatMessages.value.map { it.role to it.content },
            )

            // 执行动作后在 undo 的 onCompleted 中抛错：不得回调 onError，且不得把已消费快照重新放回
            val coordMsg = coordinator.workspaceChatMessages.value.last()
            var coordExecDone = false
            coordinator.executeWorkspaceAiActions(
                messageId = coordMsg.id,
                actions = coordMsg.actions,
                onCompleted = { coordExecDone = true },
                onError = { throw it },
            )
            awaitIoCondition(message = "coordinator execute 未完成") { coordExecDone }

            var onErrorAfterUndoCompletedCalled = false
            val undoThrowJob = coordinator.undoWorkspaceAiActions(
                messageId = coordMsg.id,
                onCompleted = { throw IllegalStateException("模拟 UI onCompleted 异常") },
                onError = { onErrorAfterUndoCompletedCalled = true },
            )
            awaitIoCondition(message = "coordinator undo 未结束") { undoThrowJob.isCompleted }
            assertFalse("undo onCompleted 抛错后绝不能再回调 onError", onErrorAfterUndoCompletedCalled)
            assertEquals(2, uncaughtErrors.size)
            assertFalse(coordinator.workspaceChatMessages.value.last().canUndoActions)

            var repeatUndoAfterCallbackThrowErr: Throwable? = null
            coordinator.undoWorkspaceAiActions(
                messageId = coordMsg.id,
                onError = { repeatUndoAfterCallbackThrowErr = it },
            )
            assertNotNull("undo onCompleted 抛错后不得重新放回快照允许二次撤销", repeatUndoAfterCallbackThrowErr)
        } finally {
            coordScope.cancel()
        }
    }
}
