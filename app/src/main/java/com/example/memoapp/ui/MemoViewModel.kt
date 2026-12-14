package com.example.memoapp.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.memoapp.MemoApplication
import com.example.memoapp.ai.AiConnectionTestResult
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.AiSettingsSaveResult
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.HttpAiMemoService
import com.example.memoapp.ai.NoteAiAction
import com.example.memoapp.ai.NoteAiResult
import com.example.memoapp.ai.WorkspaceActionExecutionResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.BackupExportResult
import com.example.memoapp.data.BackupImportResult
import com.example.memoapp.data.AiDraftSaveResult
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.FontScaleMode
import com.example.memoapp.data.ImageOptimizationResult
import com.example.memoapp.data.ImageStorageStats
import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.MemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteCounts
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.data.NoteSortOrder
import com.example.memoapp.data.NoteTemplate
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.data.ReminderRepeatRule
import com.example.memoapp.data.SearchHighlightHelper
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TagWithCount
import com.example.memoapp.data.ThemeMode
import com.example.memoapp.data.TodoItemEntity
import com.example.memoapp.data.suspendRunCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

internal data class PendingNoteDraft(
    val noteId: Long,
    val title: String,
    val body: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MemoViewModel(
    private val repository: MemoRepository,
    private val saveDebounceMs: Long = DEFAULT_SAVE_DEBOUNCE_MS,
    private val preferences: MemoPreferences = InMemoryMemoPreferences(),
    private val aiMemoService: AiMemoService = HttpAiMemoService(),
    private val persistenceScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : ViewModel() {
    private class QueuedNoteWrite(
        val draft: PendingNoteDraft,
        val completion: CompletableDeferred<Unit> = CompletableDeferred(),
    )

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(NoteFilter.All)
    private val sortOrderState = MutableStateFlow(preferences.getSortOrder())
    private val layoutModeState = MutableStateFlow(preferences.getLayoutMode())
    private val searchHistoryState = MutableStateFlow(preferences.getSearchHistory())
    private val themeModeState = MutableStateFlow(preferences.getThemeMode())
    private val fontScaleModeState = MutableStateFlow(preferences.getFontScaleMode())
    private val backgroundSettingsState = MutableStateFlow(preferences.getBackgroundSettings())
    private val aiSettingsState = MutableStateFlow(preferences.getAiSettings())

    private val draftStateLock = Any()
    private val contentPersistenceMutex = Mutex()
    private val writeQueue = ArrayDeque<QueuedNoteWrite>()
    private var pendingDraft: PendingNoteDraft? = null
    private var debounceJob: Job? = null
    private var debounceGeneration = 0L
    private var activeWrite: QueuedNoteWrite? = null
    private var drainJob: Job? = null
    private var isDraining = false
    private var activeDraftSaveJob: Job? = null
    private val activeSideEffectRetryJobs = mutableMapOf<Long, Job>()

    private fun collectInFlightWaitersLocked(noteIds: Set<Long>?): List<CompletableDeferred<Unit>> {
        val waiters = mutableListOf<CompletableDeferred<Unit>>()
        val currentActive = activeWrite
        if (currentActive != null && (noteIds == null || currentActive.draft.noteId in noteIds)) {
            waiters += currentActive.completion
        }
        writeQueue.forEach { queued ->
            if (noteIds == null || queued.draft.noteId in noteIds) {
                waiters += queued.completion
            }
        }
        return waiters
    }

    private fun enqueueAndCollectContentSaveWaiters(
        noteIds: Set<Long>? = null,
    ): List<CompletableDeferred<Unit>> {
        val shouldStartDrainer: Boolean
        val waiters: List<CompletableDeferred<Unit>>
        synchronized(draftStateLock) {
            val current = pendingDraft
            if (current != null && (noteIds == null || current.noteId in noteIds)) {
                debounceJob?.cancel()
                debounceJob = null
                debounceGeneration++
                pendingDraft = null
                writeQueue.addLast(QueuedNoteWrite(current))
            }
            waiters = collectInFlightWaitersLocked(noteIds)
            shouldStartDrainer = writeQueue.isNotEmpty()
        }
        if (shouldStartDrainer) {
            launchWriteDrainerIfNeeded()
        }
        return waiters
    }

    private fun discardPendingDraftAndCollectInFlightWaiters(
        noteIds: Set<Long>,
    ): List<CompletableDeferred<Unit>> {
        val shouldStartDrainer: Boolean
        val waiters: List<CompletableDeferred<Unit>>
        synchronized(draftStateLock) {
            if (pendingDraft?.noteId in noteIds) {
                debounceJob?.cancel()
                debounceJob = null
                debounceGeneration++
                pendingDraft = null
            }
            waiters = collectInFlightWaitersLocked(noteIds)
            shouldStartDrainer = writeQueue.isNotEmpty()
        }
        if (shouldStartDrainer) {
            launchWriteDrainerIfNeeded()
        }
        return waiters
    }

    private fun launchWriteDrainerIfNeeded() {
        val jobToStart = synchronized(draftStateLock) {
            if (isDraining || writeQueue.isEmpty()) return
            if (!persistenceScope.isActive) {
                while (writeQueue.isNotEmpty()) {
                    writeQueue.removeFirst().completion.complete(Unit)
                }
                return
            }
            isDraining = true
            persistenceScope.launch(start = CoroutineStart.LAZY) {
                drainWriteQueue()
            }.also { drainJob = it }
        }
        jobToStart.invokeOnCompletion {
            val shouldRestart = synchronized(draftStateLock) {
                if (drainJob === jobToStart) {
                    drainJob = null
                    isDraining = false
                    if (!persistenceScope.isActive) {
                        activeWrite?.completion?.complete(Unit)
                        activeWrite = null
                        while (writeQueue.isNotEmpty()) {
                            writeQueue.removeFirst().completion.complete(Unit)
                        }
                        false
                    } else {
                        writeQueue.isNotEmpty()
                    }
                } else {
                    false
                }
            }
            if (shouldRestart) {
                launchWriteDrainerIfNeeded()
            }
        }
        jobToStart.start()
    }

    private suspend fun drainWriteQueue() {
        while (true) {
            val next = synchronized(draftStateLock) {
                val item = writeQueue.removeFirstOrNull()
                if (item == null) {
                    isDraining = false
                    drainJob = null
                    return
                }
                activeWrite = item
                item
            }
            try {
                contentPersistenceMutex.withLock {
                    withContext(NonCancellable) {
                        suspendRunCatching {
                            repository.updateNoteContent(
                                next.draft.noteId,
                                next.draft.title,
                                next.draft.body,
                            )
                        }
                    }
                }
            } finally {
                synchronized(draftStateLock) {
                    if (activeWrite === next) {
                        activeWrite = null
                    }
                }
                next.completion.complete(Unit)
            }
        }
    }

    private suspend fun flushAndAwaitPendingDrafts(noteIds: Set<Long>? = null) {
        val waiters = enqueueAndCollectContentSaveWaiters(noteIds)
        waiters.forEach { it.await() }
    }

    private fun launchAfterFlushingDraftsUnit(
        noteIds: Set<Long>? = null,
        action: () -> Unit,
    ) {
        val waiters = enqueueAndCollectContentSaveWaiters(noteIds)
        if (waiters.isEmpty()) {
            action()
            return
        }
        viewModelScope.launch {
            waiters.forEach { it.await() }
            action()
        }
    }

    private fun launchAfterFlushingDrafts(
        noteIds: Set<Long>? = null,
        startAction: () -> Job,
    ): Job {
        val waiters = enqueueAndCollectContentSaveWaiters(noteIds)
        if (waiters.isEmpty()) {
            return startAction()
        }
        return viewModelScope.launch {
            waiters.forEach { it.await() }
            val childJob = startAction()
            try {
                childJob.join()
            } catch (c: CancellationException) {
                childJob.cancel(c)
                throw c
            }
        }
    }

    override fun onCleared() {
        // viewModelScope 在 onCleared 之前已被取消；此处必须投递到独立的 persistenceScope 完成落盘。
        enqueueAndCollectContentSaveWaiters(noteIds = null)
        super.onCleared()
    }

    private fun launchSingleFlightDraftSave(block: suspend () -> Unit): Job {
        activeDraftSaveJob?.takeIf { it.isActive }?.let { return it }
        lateinit var job: Job
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            block()
        }
        activeDraftSaveJob = job
        job.invokeOnCompletion {
            if (activeDraftSaveJob === job) {
                activeDraftSaveJob = null
            }
        }
        job.start()
        return job
    }

    private val workspaceCoordinator = MemoWorkspaceCoordinator(
        scope = viewModelScope,
        repository = repository,
        preferences = preferences,
        aiMemoService = aiMemoService,
        getAiSettings = { aiSettingsState.value },
        flushPendingDrafts = { flushAndAwaitPendingDrafts(null) },
    )

    val searchQuery: StateFlow<String> = query
    val sortOrder: StateFlow<NoteSortOrder> = sortOrderState
    val layoutMode: StateFlow<NoteLayoutMode> = layoutModeState
    val searchHistory: StateFlow<List<String>> = searchHistoryState
    val themeMode: StateFlow<ThemeMode> = themeModeState
    val fontScaleMode: StateFlow<FontScaleMode> = fontScaleModeState
    val backgroundSettings: StateFlow<BackgroundSettings> = backgroundSettingsState
    val aiSettings: StateFlow<AiSettings> = aiSettingsState
    val workspaceChatMessages: StateFlow<List<WorkspaceChatMessage>> = workspaceCoordinator.workspaceChatMessages

    val tags: StateFlow<List<TagEntity>> = repository.observeTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val backupAndMediaCoordinator = MemoBackupAndMediaCoordinator(
        scope = viewModelScope,
        repository = repository,
        aiMemoService = aiMemoService,
        getAiSettings = { aiSettingsState.value },
        getTags = { tags.value },
        getBackgroundSettings = { backgroundSettingsState.value },
        getThemeMode = { themeModeState.value },
        getFontScaleMode = { fontScaleModeState.value },
        // 草稿已在 MemoViewModel 的非取消串行持久化管线中完成落盘，此处返回 null 避免在可取消任务内重复写库。
        takeCurrentPendingDraft = { null },
        applyRestoredTheme = ::setThemeMode,
        applyRestoredFontScale = ::setFontScaleMode,
        applyRestoredBackground = ::updateBackgroundSettings,
    )

    private val noteAiCoordinator = MemoNoteAiCoordinator(
        scope = viewModelScope,
        repository = repository,
        aiMemoService = aiMemoService,
        getAiSettings = { aiSettingsState.value },
        getTags = { tags.value },
    )

    val noteCounts: StateFlow<NoteCounts> = repository.observeNoteCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NoteCounts())

    val tagsWithCount: StateFlow<List<TagWithCount>> = repository.observeTagsWithCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 全部在册（非回收站）备忘录，保证全局 AI 问答引用与简报不受列表当前筛选条件影响。
     */
    val allActiveNotes: StateFlow<List<NoteWithTags>> = combine(
        repository.observeNotes("", NoteFilter.All),
        repository.observeNotes("", NoteFilter.Archived),
    ) { regular, archived ->
        (regular + archived).sortedByDescending { it.note.updatedAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 全部备忘录（包含在册、归档与最近删除），供 AI 工作台精准选定与操作任意笔记。
     */
    val allNotesForAi: StateFlow<List<NoteWithTags>> = combine(
        repository.observeNotes("", NoteFilter.All),
        repository.observeNotes("", NoteFilter.Archived),
        repository.observeNotes("", NoteFilter.Trash),
    ) { regular, archived, trashed ->
        (regular + archived + trashed).sortedByDescending { it.note.updatedAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 当当前筛选条件为某个标签时，自动与最新标签列表同步名称，
     * 避免编辑标签后顶部标题和抽屉高亮仍显示旧名称。
     */
    val selectedFilter: StateFlow<NoteFilter> = combine(filter, tags) { currentFilter, tagList ->
        if (currentFilter.type == NoteFilterType.TAG) {
            val latestTag = tagList.firstOrNull { it.id == currentFilter.tagId }
            if (latestTag != null) NoteFilter.tag(latestTag) else currentFilter
        } else {
            currentFilter
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NoteFilter.All)

    val notes: StateFlow<List<NoteWithTags>> = query
        .combine(filter) { queryValue, filterValue -> queryValue to filterValue }
        .flatMapLatest { (queryValue, filterValue) ->
            repository.observeNotes(queryValue, filterValue)
        }
        .combine(combine(filter, sortOrderState) { f, s -> f to s }) { items, (currentFilter, order) ->
            if (currentFilter.type == NoteFilterType.TRASH) {
                items.sortedByDescending { it.note.deletedAt ?: it.note.updatedAt }
            } else {
                order.sort(items)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setSearchQuery(value: String) {
        query.value = value
    }

    fun recordSearchQuery(rawQuery: String) {
        val next = SearchHighlightHelper.normalizeSearchHistory(searchHistoryState.value, rawQuery)
        if (next != searchHistoryState.value) {
            searchHistoryState.value = next
            preferences.setSearchHistory(next)
        }
    }

    fun removeSearchHistoryItem(item: String) {
        val next = searchHistoryState.value.filterNot { it == item }
        if (next != searchHistoryState.value) {
            searchHistoryState.value = next
            preferences.setSearchHistory(next)
        }
    }

    fun clearSearchHistory() {
        if (searchHistoryState.value.isNotEmpty()) {
            searchHistoryState.value = emptyList()
            preferences.setSearchHistory(emptyList())
        }
    }

    fun setFilter(value: NoteFilter) {
        filter.value = value
    }

    fun setSortOrder(order: NoteSortOrder) {
        sortOrderState.value = order
        preferences.setSortOrder(order)
    }

    fun setLayoutMode(mode: NoteLayoutMode) {
        layoutModeState.value = mode
        preferences.setLayoutMode(mode)
    }

    fun toggleLayoutMode() {
        setLayoutMode(layoutModeState.value.toggled())
    }

    fun setThemeMode(mode: ThemeMode) {
        themeModeState.value = mode
        preferences.setThemeMode(mode)
    }

    fun setFontScaleMode(mode: FontScaleMode) {
        fontScaleModeState.value = mode
        preferences.setFontScaleMode(mode)
    }

    fun setBackgroundPreset(preset: BackgroundPreset) {
        updateBackgroundSettings(backgroundSettingsState.value.copy(preset = preset))
    }

    fun setCustomBackgroundPath(
        path: String,
        customAccentArgb: Int? = null,
        customSecondaryArgb: Int? = null,
    ) {
        updateBackgroundSettings(
            backgroundSettingsState.value.copy(
                preset = BackgroundPreset.CUSTOM_IMAGE,
                customImagePath = path.trim(),
                customAccentArgb = customAccentArgb,
                customSecondaryArgb = customSecondaryArgb,
            ),
        )
    }

    fun setBackgroundScrimAlpha(alpha: Float) {
        updateBackgroundSettings(backgroundSettingsState.value.copy(scrimAlpha = alpha))
    }

    fun setAnimeAccentEnabled(enabled: Boolean) {
        updateBackgroundSettings(backgroundSettingsState.value.copy(animeAccentEnabled = enabled))
    }

    private fun updateBackgroundSettings(next: BackgroundSettings) {
        val normalized = next.copy(
            customImagePath = next.customImagePath.trim(),
            scrimAlpha = next.scrimAlpha.coerceIn(
                BackgroundSettings.MIN_SCRIM_ALPHA,
                BackgroundSettings.MAX_SCRIM_ALPHA,
            ),
        )
        backgroundSettingsState.value = normalized
        preferences.setBackgroundSettings(normalized)
    }

    fun observeNote(noteId: Long): Flow<NoteWithTodos?> = repository.observeNoteWithTodos(noteId)

    fun createNote(onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            onCreated(repository.createNote())
        }
    }

    fun createNoteWithContent(title: String, body: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            onCreated(repository.createNoteWithContent(title, body))
        }
    }

    fun createNoteWithImages(
        title: String,
        body: String,
        imageUris: List<String>,
        onCompleted: (noteId: Long?, importedCount: Int, failedCount: Int) -> Unit,
    ) {
        viewModelScope.launch {
            val noteId = repository.createNoteWithContent(title, body)
            var imported = 0
            var failed = 0
            for (uri in imageUris) {
                suspendRunCatching { repository.importAndAddImage(noteId, uri) }
                    .onSuccess { imported += 1 }
                    .onFailure { failed += 1 }
            }
            if (imported == 0 && title.isBlank() && body.isBlank()) {
                suspendRunCatching { repository.deleteIfBlankDraft(noteId) }
                onCompleted(null, 0, failed)
            } else {
                onCompleted(noteId, imported, failed)
            }
        }
    }

    fun createNoteFromTemplate(
        template: NoteTemplate,
        onError: ((Throwable) -> Unit)? = null,
        onCreated: (Long) -> Unit,
    ): Job = launchSingleFlightDraftSave {
        suspendRunCatching { repository.createNoteFromTemplate(template) }
            .onSuccess { onCreated(it) }
            .onFailure { onError?.invoke(it) }
    }

    fun duplicateNote(noteId: Long, onDuplicated: (Long) -> Unit) {
        val waiters = enqueueAndCollectContentSaveWaiters(setOf(noteId))
        viewModelScope.launch {
            waiters.forEach { it.await() }
            repository.duplicateNote(noteId)?.let(onDuplicated)
        }
    }

    /**
     * 立即保存标题与正文（保留以兼容直接保存与已有测试调用）。
     */
    fun updateNoteContent(noteId: Long, title: String, body: String) {
        synchronized(draftStateLock) {
            if (pendingDraft?.noteId == noteId) {
                debounceJob?.cancel()
                debounceJob = null
                debounceGeneration++
                pendingDraft = null
            }
            writeQueue.addLast(
                QueuedNoteWrite(PendingNoteDraft(noteId = noteId, title = title, body = body)),
            )
        }
        launchWriteDrainerIfNeeded()
    }

    /**
     * 防抖自动保存：合并短时间内的连续按键输入，避免每次击键并发写库造成乱序覆盖。
     * 防抖计时器与串行非取消写库管线严格分离，取消计时器绝不会中断已开始的数据库写入。
     */
    fun scheduleNoteContentSave(noteId: Long, title: String, body: String) {
        val shouldStartDrainer: Boolean
        val token: Long
        synchronized(draftStateLock) {
            val previous = pendingDraft
            if (previous != null && previous.noteId != noteId) {
                writeQueue.addLast(QueuedNoteWrite(previous))
                shouldStartDrainer = true
            } else {
                shouldStartDrainer = false
            }
            pendingDraft = PendingNoteDraft(noteId = noteId, title = title, body = body)
            debounceJob?.cancel()
            debounceJob = null
            token = ++debounceGeneration
        }
        if (shouldStartDrainer) {
            launchWriteDrainerIfNeeded()
        }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            delay(saveDebounceMs)
            val enqueued = synchronized(draftStateLock) {
                if (debounceGeneration == token && pendingDraft?.noteId == noteId) {
                    val ready = pendingDraft
                    pendingDraft = null
                    debounceJob = null
                    if (ready != null) {
                        writeQueue.addLast(QueuedNoteWrite(ready))
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            }
            if (enqueued) {
                launchWriteDrainerIfNeeded()
            }
        }
        val shouldStartTimer = synchronized(draftStateLock) {
            if (debounceGeneration == token) {
                debounceJob = job
                true
            } else {
                false
            }
        }
        if (shouldStartTimer) {
            job.start()
        } else {
            job.cancel()
        }
    }

    /**
     * 立即将挂起中的未落盘草稿写入数据库，并等待进行中的内容写入落盘后再触发回调。
     */
    fun flushPendingNoteSave(noteId: Long? = null, onFlushed: (() -> Unit)? = null) {
        val waiters = enqueueAndCollectContentSaveWaiters(noteId?.let { setOf(it) })
        if (waiters.isEmpty()) {
            onFlushed?.invoke()
            return
        }
        viewModelScope.launch {
            waiters.forEach { it.await() }
            onFlushed?.invoke()
        }
    }

    /**
     * 退出编辑页时的收尾动作：先刷入并等待挂起/进行中的内容修改落盘；若是刚新建且完全空白的笔记则自动清理。
     */
    fun finishEditingNote(noteId: Long, cleanupBlankDraft: Boolean, onFinished: () -> Unit) {
        val waiters = enqueueAndCollectContentSaveWaiters(setOf(noteId))
        viewModelScope.launch {
            waiters.forEach { it.await() }
            if (cleanupBlankDraft) {
                repository.deleteIfBlankDraft(noteId)
            }
            onFinished()
        }
    }

    fun setPinned(noteId: Long, pinned: Boolean) {
        viewModelScope.launch {
            repository.setPinned(noteId, pinned)
        }
    }

    fun setPinnedBatch(noteIds: List<Long>, pinned: Boolean, onCompleted: ((Int) -> Unit)? = null) {
        val targetIds = noteIds.distinct()
        if (targetIds.isEmpty()) {
            onCompleted?.invoke(0)
            return
        }
        val waiters = enqueueAndCollectContentSaveWaiters(targetIds.toSet())
        viewModelScope.launch {
            waiters.forEach { it.await() }
            val count = repository.setPinnedBatch(targetIds, pinned)
            onCompleted?.invoke(count)
        }
    }

    fun setArchived(noteId: Long, archived: Boolean, onArchived: (() -> Unit)? = null) {
        val waiters = enqueueAndCollectContentSaveWaiters(setOf(noteId))
        viewModelScope.launch {
            waiters.forEach { it.await() }
            repository.setArchived(noteId, archived)
            if (archived) onArchived?.invoke()
        }
    }

    fun setArchivedBatch(noteIds: List<Long>, archived: Boolean, onCompleted: ((Int) -> Unit)? = null) {
        val targetIds = noteIds.distinct()
        if (targetIds.isEmpty()) {
            onCompleted?.invoke(0)
            return
        }
        val waiters = enqueueAndCollectContentSaveWaiters(targetIds.toSet())
        viewModelScope.launch {
            waiters.forEach { it.await() }
            val count = repository.setArchivedBatch(targetIds, archived)
            onCompleted?.invoke(count)
        }
    }

    fun setReminder(
        noteId: Long,
        reminderAt: Long?,
        repeatRule: ReminderRepeatRule = ReminderRepeatRule.NONE,
    ) {
        viewModelScope.launch {
            repository.setReminder(noteId, reminderAt, repeatRule)
        }
    }

    /**
     * 移入“最近删除”回收站：先刷入并等待挂起/进行中的草稿落盘，确保恢复后内容完整不丢失。
     */
    fun moveNoteToTrash(noteId: Long, onMoved: (() -> Unit)? = null) {
        val waiters = enqueueAndCollectContentSaveWaiters(setOf(noteId))
        viewModelScope.launch {
            waiters.forEach { it.await() }
            repository.moveNoteToTrash(noteId)
            onMoved?.invoke()
        }
    }

    fun moveNotesToTrash(noteIds: List<Long>, onMoved: ((Int) -> Unit)? = null) {
        val targetIds = noteIds.distinct()
        if (targetIds.isEmpty()) {
            onMoved?.invoke(0)
            return
        }
        val waiters = enqueueAndCollectContentSaveWaiters(targetIds.toSet())
        viewModelScope.launch {
            waiters.forEach { it.await() }
            val count = repository.moveNotesToTrash(targetIds)
            onMoved?.invoke(count)
        }
    }

    /**
     * 从“最近删除”回收站恢复指定备忘录。
     */
    fun restoreNote(noteId: Long, onRestored: (() -> Unit)? = null) {
        viewModelScope.launch {
            repository.restoreNoteFromTrash(noteId)
            onRestored?.invoke()
        }
    }

    fun restoreNotes(noteIds: List<Long>, onRestored: ((Int) -> Unit)? = null) {
        val targetIds = noteIds.distinct()
        if (targetIds.isEmpty()) {
            onRestored?.invoke(0)
            return
        }
        viewModelScope.launch {
            val count = repository.restoreNotesFromTrash(targetIds)
            onRestored?.invoke(count)
        }
    }

    /**
     * 永久删除单条备忘录（不可恢复）：丢弃未开始的防抖草稿，并等待已在进行中的写入结束后再删库。
     */
    fun deleteNote(noteId: Long, onDeleted: () -> Unit) {
        val waiters = discardPendingDraftAndCollectInFlightWaiters(setOf(noteId))
        viewModelScope.launch {
            waiters.forEach { it.await() }
            repository.deleteNote(noteId)
            onDeleted()
        }
    }

    fun deleteNotesPermanently(noteIds: List<Long>, onDeleted: ((Int) -> Unit)? = null) {
        val targetIds = noteIds.distinct()
        if (targetIds.isEmpty()) {
            onDeleted?.invoke(0)
            return
        }
        val waiters = discardPendingDraftAndCollectInFlightWaiters(targetIds.toSet())
        viewModelScope.launch {
            waiters.forEach { it.await() }
            val count = repository.deleteNotesPermanently(targetIds)
            onDeleted?.invoke(count)
        }
    }

    /**
     * 一键清空“最近删除”回收站。
     */
    fun emptyTrash(onEmptied: ((Int) -> Unit)? = null) {
        viewModelScope.launch {
            val count = repository.emptyTrash()
            onEmptied?.invoke(count)
        }
    }

    fun addTodo(noteId: Long) {
        viewModelScope.launch {
            repository.addTodo(noteId)
        }
    }

    fun updateTodo(todo: TodoItemEntity, text: String = todo.text, isDone: Boolean = todo.isDone) {
        viewModelScope.launch {
            repository.updateTodo(todo, text, isDone)
        }
    }

    fun deleteTodo(todo: TodoItemEntity) {
        viewModelScope.launch {
            repository.deleteTodo(todo)
        }
    }

    fun deleteCompletedTodos(noteId: Long, onRemoved: ((Int) -> Unit)? = null) {
        viewModelScope.launch {
            val count = repository.deleteCompletedTodos(noteId)
            onRemoved?.invoke(count)
        }
    }

    fun setAllTodosDone(noteId: Long, isDone: Boolean, onCompleted: ((Int) -> Unit)? = null) {
        viewModelScope.launch {
            val count = repository.setAllTodosDone(noteId, isDone)
            onCompleted?.invoke(count)
        }
    }

    fun moveTodo(noteId: Long, todoId: Long, moveUp: Boolean) {
        viewModelScope.launch {
            repository.moveTodo(noteId, todoId, moveUp)
        }
    }

    fun addImage(noteId: Long, uri: String) {
        viewModelScope.launch {
            repository.addImage(noteId, uri)
        }
    }

    fun importAndAddImage(noteId: Long, sourceUri: String, onError: ((Throwable) -> Unit)? = null) {
        viewModelScope.launch {
            suspendRunCatching { repository.importAndAddImage(noteId, sourceUri) }
                .onFailure { onError?.invoke(it) }
        }
    }

    fun deleteImage(image: NoteImageEntity) {
        viewModelScope.launch {
            repository.deleteImage(image)
        }
    }

    fun createTag(name: String, icon: String = TagEntity.DEFAULT_ICON, onCreated: ((Long) -> Unit)? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            onCreated?.invoke(repository.createTag(name, icon))
        }
    }

    fun updateTag(tag: TagEntity, name: String, icon: String = TagEntity.DEFAULT_ICON) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateTag(tag, name, icon)
        }
    }

    fun deleteTag(tag: TagEntity) {
        viewModelScope.launch {
            repository.deleteTag(tag)
            if (filter.value.tagId == tag.id) {
                filter.value = NoteFilter.All
            }
        }
    }

    fun replaceTagsForNote(noteId: Long, tagIds: List<Long>) {
        viewModelScope.launch {
            repository.replaceTagsForNote(noteId, tagIds)
        }
    }

    fun addTagToNotesBatch(noteIds: List<Long>, tagId: Long, onCompleted: ((Int) -> Unit)? = null) {
        val targetIds = noteIds.distinct()
        if (targetIds.isEmpty()) {
            onCompleted?.invoke(0)
            return
        }
        val waiters = enqueueAndCollectContentSaveWaiters(targetIds.toSet())
        viewModelScope.launch {
            waiters.forEach { it.await() }
            val count = repository.addTagToNotesBatch(targetIds, tagId)
            onCompleted?.invoke(count)
        }
    }

    fun exportBackupJson(
        onSuccess: (String) -> Unit,
        onError: (Throwable) -> Unit,
    ) = launchAfterFlushingDraftsUnit {
        backupAndMediaCoordinator.exportBackupJson(onSuccess, onError)
    }

    fun importBackupJson(
        json: String,
        onSuccess: (BackupImportResult) -> Unit,
        onError: (Throwable) -> Unit,
    ) = launchAfterFlushingDraftsUnit {
        backupAndMediaCoordinator.importBackupJson(json, onSuccess, onError)
    }

    fun inspectImageStorageStats(onResult: (ImageStorageStats) -> Unit) {
        viewModelScope.launch {
            onResult(repository.inspectImageStorageStats())
        }
    }

    fun optimizeImageStorage(
        onCompleted: (ImageOptimizationResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = viewModelScope.launch {
        suspendRunCatching { repository.optimizeImageStorage() }
            .onSuccess(onCompleted)
            .onFailure(onError)
    }

    fun exportBackupArchive(
        openOutputStream: () -> OutputStream?,
        onSuccess: (BackupExportResult) -> Unit,
        onError: (Throwable) -> Unit,
    ) = launchAfterFlushingDraftsUnit {
        backupAndMediaCoordinator.exportBackupArchive(openOutputStream, onSuccess, onError)
    }

    fun importBackupStream(
        openInputStream: () -> InputStream?,
        wallpaperSaver: (suspend (ByteArray) -> String)? = null,
        onSuccess: (BackupImportResult) -> Unit,
        onError: (Throwable) -> Unit,
    ) = launchAfterFlushingDraftsUnit {
        backupAndMediaCoordinator.importBackupStream(openInputStream, wallpaperSaver, onSuccess, onError)
    }

    fun updateAiSettings(settings: AiSettings): AiSettingsSaveResult {
        val normalized = settings.copy(
            deepSeekApiKey = settings.deepSeekApiKey.trim(),
            deepSeekBaseUrl = settings.deepSeekBaseUrl.trim().ifEmpty { AiSettings.DEFAULT_DEEPSEEK_BASE_URL },
            deepSeekModel = settings.deepSeekModel.trim().ifEmpty { AiSettings.DEFAULT_DEEPSEEK_MODEL },
            sttBaseUrl = settings.sttBaseUrl.trim().ifEmpty { AiSettings.DEFAULT_STT_BASE_URL },
            sttApiKey = settings.sttApiKey.trim(),
            sttModel = settings.sttModel.trim().ifEmpty { AiSettings.DEFAULT_STT_MODEL },
            visionBaseUrl = settings.visionBaseUrl.trim().ifEmpty { AiSettings.DEFAULT_VISION_BASE_URL },
            visionApiKey = settings.visionApiKey.trim(),
            visionModel = settings.visionModel.trim().ifEmpty { AiSettings.DEFAULT_VISION_MODEL },
        )
        val result = preferences.saveAiSettings(normalized)
        aiSettingsState.value = result.savedSettings
        return result
    }

    fun reloadAiSettings(): AiSettings {
        val reloaded = preferences.getAiSettings()
        aiSettingsState.value = reloaded
        return reloaded
    }

    fun testDeepSeekConnection(
        settings: AiSettings = aiSettingsState.value,
        onSuccess: (AiConnectionTestResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = noteAiCoordinator.testDeepSeekConnection(settings, onSuccess, onError)

    fun transcribeVoiceAudio(
        audioFile: File,
        onSuccess: (String) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = noteAiCoordinator.transcribeVoiceAudio(audioFile, onSuccess, onError)

    fun generateAiMemoDraft(
        transcript: String,
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = noteAiCoordinator.generateAiMemoDraft(transcript, onSuccess, onError)

    fun saveAiMemoDraft(
        draft: AiMemoDraft,
        onPartialSuccess: ((AiDraftSaveResult) -> Unit)? = null,
        onError: ((Throwable) -> Unit)? = null,
        onCreated: (Long) -> Unit,
    ): Job = launchSingleFlightDraftSave {
        suspendRunCatching { repository.createNoteFromAiDraftDetailed(draft) }
            .onSuccess { result ->
                if (result.isFullySucceeded || onPartialSuccess == null) {
                    onCreated(result.noteId)
                } else {
                    onPartialSuccess(result)
                }
            }
            .onFailure { onError?.invoke(it) }
    }

    fun runNoteAiAction(
        action: NoteAiAction,
        title: String,
        body: String,
        existingTodos: List<String>,
        existingNoteTags: List<String>,
        customPrompt: String = "",
        onStreamUpdate: ((String, Boolean) -> Unit)? = null,
        onSuccess: (NoteAiResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = noteAiCoordinator.runNoteAiAction(
        action = action,
        title = title,
        body = body,
        existingTodos = existingTodos,
        existingNoteTags = existingNoteTags,
        customPrompt = customPrompt,
        onStreamUpdate = onStreamUpdate,
        onSuccess = onSuccess,
        onError = onError,
    )

    fun appendTodosToNote(
        noteId: Long,
        texts: List<String>,
        onCompleted: (Int) -> Unit = {},
    ) {
        viewModelScope.launch {
            val added = repository.addTodosToNote(noteId, texts)
            onCompleted(added)
        }
    }

    fun addTagNamesToNote(
        noteId: Long,
        tagNames: List<String>,
        onCompleted: (Int) -> Unit = {},
    ) {
        viewModelScope.launch {
            val added = repository.addTagNamesToNote(noteId, tagNames)
            onCompleted(added)
        }
    }

    fun clearWorkspaceChatHistory() = workspaceCoordinator.clearWorkspaceChatHistory()

    fun executeWorkspaceAiActions(
        messageId: Long,
        actions: List<WorkspaceAiAction>,
        onCompleted: (WorkspaceActionExecutionResult) -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ): Job = workspaceCoordinator.executeWorkspaceAiActions(messageId, actions, onCompleted, onError)

    fun undoWorkspaceAiActions(
        messageId: Long,
        onCompleted: (Int) -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ): Job = workspaceCoordinator.undoWorkspaceAiActions(messageId, onCompleted, onError)

    fun askWorkspaceAi(
        question: String,
        focusedNoteIds: Set<Long> = emptySet(),
        onStreamUpdate: ((String, Boolean) -> Unit)? = null,
        onSuccess: (WorkspaceQaResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = workspaceCoordinator.askWorkspaceAi(question, focusedNoteIds, onStreamUpdate, onSuccess, onError)

    fun generateDailyBriefAi(
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = launchAfterFlushingDrafts(noteIds = null) {
        noteAiCoordinator.generateDailyBriefAi(onSuccess, onError)
    }

    fun summarizeNotesBatchAi(
        noteIds: List<Long>,
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = launchAfterFlushingDrafts(noteIds = noteIds.toSet()) {
        noteAiCoordinator.summarizeNotesBatchAi(noteIds, onSuccess, onError)
    }

    fun suggestBatchTagsAi(
        noteIds: List<Long>,
        onSuccess: (List<BatchTagSuggestion>) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = launchAfterFlushingDrafts(noteIds = noteIds.toSet()) {
        noteAiCoordinator.suggestBatchTagsAi(noteIds, onSuccess, onError)
    }

    fun applyBatchTagSuggestions(
        suggestions: List<BatchTagSuggestion>,
        onCompleted: (Int) -> Unit = {},
    ) {
        viewModelScope.launch {
            val affected = repository.applyBatchTagSuggestions(suggestions)
            onCompleted(affected)
        }
    }

    fun extractMemoDraftFromImageUri(
        context: Context,
        imageUri: Uri,
        hint: String = "",
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = backupAndMediaCoordinator.extractMemoDraftFromImageUri(context, imageUri, hint, onSuccess, onError)

    fun saveVisionMemoDraft(
        draft: AiMemoDraft,
        attachImageUri: Uri?,
        onPartialSuccess: ((AiDraftSaveResult) -> Unit)? = null,
        onError: ((Throwable) -> Unit)? = null,
        onCreated: (Long) -> Unit,
    ): Job = saveVisionMemoDraftWithUriString(
        draft = draft,
        attachImageUriString = attachImageUri?.toString(),
        onPartialSuccess = onPartialSuccess,
        onError = onError,
        onCreated = onCreated,
    )

    internal fun saveVisionMemoDraftWithUriString(
        draft: AiMemoDraft,
        attachImageUriString: String?,
        onPartialSuccess: ((AiDraftSaveResult) -> Unit)? = null,
        onError: ((Throwable) -> Unit)? = null,
        onCreated: (Long) -> Unit,
    ): Job = launchSingleFlightDraftSave {
        suspendRunCatching { repository.createNoteFromAiDraftDetailed(draft) }
            .onSuccess { baseResult ->
                var imageError: Throwable? = null
                if (!attachImageUriString.isNullOrBlank()) {
                    suspendRunCatching {
                        repository.importAndAddImage(baseResult.noteId, attachImageUriString)
                    }.onFailure { imageError = it }
                }
                val finalResult = baseResult.copy(imageAttachError = imageError)
                if (finalResult.isFullySucceeded || onPartialSuccess == null) {
                    onCreated(finalResult.noteId)
                } else {
                    onPartialSuccess(finalResult)
                }
            }
            .onFailure { onError?.invoke(it) }
    }

    /**
     * 仅对已提交的同一 noteId 重试失败的后置副作用（提醒调度 / 附加原图），绝不重建笔记，
     * 并按 noteId 防重入，避免快速连点导致重复附图。
     */
    fun retryDraftPostCommitSideEffects(
        noteId: Long,
        retryReminder: Boolean,
        attachImageUri: String? = null,
        onCompleted: (AiDraftSaveResult) -> Unit,
    ): Job {
        activeSideEffectRetryJobs[noteId]?.takeIf { it.isActive }?.let { return it }
        lateinit var job: Job
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            var reminderError: Throwable? = null
            var imageError: Throwable? = null
            if (retryReminder) {
                suspendRunCatching { repository.retryScheduleNoteReminder(noteId) }
                    .onSuccess { scheduled ->
                        if (!scheduled) {
                            reminderError = IllegalStateException("原提醒已过期或已取消，未重新设置")
                        }
                    }
                    .onFailure { reminderError = it }
            }
            if (!attachImageUri.isNullOrBlank()) {
                suspendRunCatching { repository.importAndAddImage(noteId, attachImageUri) }
                    .onFailure { imageError = it }
            }
            onCompleted(
                AiDraftSaveResult(
                    noteId = noteId,
                    reminderScheduleError = reminderError,
                    imageAttachError = imageError,
                ),
            )
        }
        activeSideEffectRetryJobs[noteId] = job
        job.invokeOnCompletion {
            if (activeSideEffectRetryJobs[noteId] === job) {
                activeSideEffectRetryJobs.remove(noteId)
            }
        }
        job.start()
        return job
    }

    fun analyzeNoteImageAi(
        imageUri: String,
        prompt: String = "",
        onSuccess: (String) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = backupAndMediaCoordinator.analyzeNoteImageAi(imageUri, prompt, onSuccess, onError)

    companion object {
        const val DEFAULT_SAVE_DEBOUNCE_MS = 350L
    }
}

class MemoViewModelFactory(
    private val application: MemoApplication,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        MemoViewModel(
            repository = application.repository,
            preferences = application.preferences,
            aiMemoService = application.aiMemoService,
        ) as T
}
