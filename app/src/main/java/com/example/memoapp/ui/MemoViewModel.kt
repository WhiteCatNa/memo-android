package com.example.memoapp.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.memoapp.MemoApplication
import com.example.memoapp.ai.AiConnectionTestResult
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.HttpAiMemoService
import com.example.memoapp.ai.NoteAiAction
import com.example.memoapp.ai.NoteAiResult
import com.example.memoapp.ai.WorkspaceActionExecutionResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceChatCodec
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.WorkspaceUndoSnapshot
import com.example.memoapp.data.BackupAppearance
import com.example.memoapp.data.BackupExportResult
import com.example.memoapp.data.BackupImportResult
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.FontScaleMode
import com.example.memoapp.data.ImageOptimizationResult
import com.example.memoapp.data.ImageStorageStats
import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.MemoBackupArchive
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

private data class PendingNoteDraft(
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
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(NoteFilter.All)
    private val sortOrderState = MutableStateFlow(preferences.getSortOrder())
    private val layoutModeState = MutableStateFlow(preferences.getLayoutMode())
    private val searchHistoryState = MutableStateFlow(preferences.getSearchHistory())
    private val themeModeState = MutableStateFlow(preferences.getThemeMode())
    private val fontScaleModeState = MutableStateFlow(preferences.getFontScaleMode())
    private val backgroundSettingsState = MutableStateFlow(preferences.getBackgroundSettings())
    private val aiSettingsState = MutableStateFlow(preferences.getAiSettings())
    private val workspaceChatMessagesState = MutableStateFlow(
        WorkspaceChatCodec.decode(preferences.getWorkspaceChatHistoryJson()),
    )
    private val workspaceUndoSnapshots = LinkedHashMap<Long, WorkspaceUndoSnapshot>()
    private var nextChatMessageId = (workspaceChatMessagesState.value.maxOfOrNull { it.id } ?: 0L) + 1L

    private var pendingDraft: PendingNoteDraft? = null
    private var pendingSaveJob: Job? = null

    val searchQuery: StateFlow<String> = query
    val sortOrder: StateFlow<NoteSortOrder> = sortOrderState
    val layoutMode: StateFlow<NoteLayoutMode> = layoutModeState
    val searchHistory: StateFlow<List<String>> = searchHistoryState
    val themeMode: StateFlow<ThemeMode> = themeModeState
    val fontScaleMode: StateFlow<FontScaleMode> = fontScaleModeState
    val backgroundSettings: StateFlow<BackgroundSettings> = backgroundSettingsState
    val aiSettings: StateFlow<AiSettings> = aiSettingsState
    val workspaceChatMessages: StateFlow<List<WorkspaceChatMessage>> = workspaceChatMessagesState

    val tags: StateFlow<List<TagEntity>> = repository.observeTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    fun createNoteFromTemplate(template: NoteTemplate, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            onCreated(repository.createNoteFromTemplate(template))
        }
    }

    fun duplicateNote(noteId: Long, onDuplicated: (Long) -> Unit) {
        val draft = pendingDraft?.takeIf { it.noteId == noteId }
        if (draft != null) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        viewModelScope.launch {
            if (draft != null) {
                repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            }
            repository.duplicateNote(noteId)?.let(onDuplicated)
        }
    }

    /**
     * 立即保存标题与正文（保留以兼容直接保存与已有测试调用）。
     */
    fun updateNoteContent(noteId: Long, title: String, body: String) {
        if (pendingDraft?.noteId == noteId) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        viewModelScope.launch {
            repository.updateNoteContent(noteId, title, body)
        }
    }

    /**
     * 防抖自动保存：合并短时间内的连续按键输入，避免每次击键并发写库造成乱序覆盖。
     */
    fun scheduleNoteContentSave(noteId: Long, title: String, body: String) {
        val previous = pendingDraft
        if (previous != null && previous.noteId != noteId) {
            flushDraftInternal(previous)
        }
        pendingDraft = PendingNoteDraft(noteId = noteId, title = title, body = body)
        pendingSaveJob?.cancel()
        pendingSaveJob = viewModelScope.launch {
            delay(saveDebounceMs)
            val draft = pendingDraft ?: return@launch
            if (draft.noteId == noteId) {
                pendingDraft = null
                repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            }
        }
    }

    /**
     * 立即将挂起中的未落盘草稿写入数据库，常用于返回列表、归档或界面销毁前。
     */
    fun flushPendingNoteSave(noteId: Long? = null, onFlushed: (() -> Unit)? = null) {
        val draft = pendingDraft
        if (draft == null || (noteId != null && draft.noteId != noteId)) {
            onFlushed?.invoke()
            return
        }
        pendingSaveJob?.cancel()
        pendingSaveJob = null
        pendingDraft = null
        viewModelScope.launch {
            repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            onFlushed?.invoke()
        }
    }

    /**
     * 退出编辑页时的收尾动作：先刷入挂起修改；若是刚新建且完全空白的笔记则自动清理。
     */
    fun finishEditingNote(noteId: Long, cleanupBlankDraft: Boolean, onFinished: () -> Unit) {
        val draft = pendingDraft?.takeIf { it.noteId == noteId }
        if (draft != null) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        viewModelScope.launch {
            if (draft != null) {
                repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            }
            if (cleanupBlankDraft) {
                repository.deleteIfBlankDraft(noteId)
            }
            onFinished()
        }
    }

    private fun flushDraftInternal(draft: PendingNoteDraft) {
        pendingSaveJob?.cancel()
        pendingSaveJob = null
        pendingDraft = null
        viewModelScope.launch {
            repository.updateNoteContent(draft.noteId, draft.title, draft.body)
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
        val draft = takePendingDraftIfIn(targetIds)
        viewModelScope.launch {
            if (draft != null) {
                repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            }
            val count = repository.setPinnedBatch(targetIds, pinned)
            onCompleted?.invoke(count)
        }
    }

    fun setArchived(noteId: Long, archived: Boolean, onArchived: (() -> Unit)? = null) {
        val draft = pendingDraft?.takeIf { it.noteId == noteId }
        if (draft != null) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        viewModelScope.launch {
            if (draft != null) {
                repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            }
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
        val draft = takePendingDraftIfIn(targetIds)
        viewModelScope.launch {
            if (draft != null) {
                repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            }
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
     * 移入“最近删除”回收站：先刷入挂起草稿，确保恢复后内容完整不丢失。
     */
    fun moveNoteToTrash(noteId: Long, onMoved: (() -> Unit)? = null) {
        val draft = pendingDraft?.takeIf { it.noteId == noteId }
        if (draft != null) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        viewModelScope.launch {
            if (draft != null) {
                repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            }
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
        val draft = takePendingDraftIfIn(targetIds)
        viewModelScope.launch {
            if (draft != null) {
                repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            }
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
     * 永久删除单条备忘录（不可恢复）。
     */
    fun deleteNote(noteId: Long, onDeleted: () -> Unit) {
        if (pendingDraft?.noteId == noteId) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        viewModelScope.launch {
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
        takePendingDraftIfIn(targetIds)
        viewModelScope.launch {
            val count = repository.deleteNotesPermanently(targetIds)
            onDeleted?.invoke(count)
        }
    }

    private fun takePendingDraftIfIn(noteIds: List<Long>): PendingNoteDraft? {
        val draft = pendingDraft?.takeIf { it.noteId in noteIds } ?: return null
        pendingSaveJob?.cancel()
        pendingSaveJob = null
        pendingDraft = null
        return draft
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
            runCatching { repository.importAndAddImage(noteId, sourceUri) }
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
        val draft = takePendingDraftIfIn(targetIds)
        viewModelScope.launch {
            if (draft != null) {
                repository.updateNoteContent(draft.noteId, draft.title, draft.body)
            }
            val count = repository.addTagToNotesBatch(targetIds, tagId)
            onCompleted?.invoke(count)
        }
    }

    fun exportBackupJson(
        onSuccess: (String) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        val draft = pendingDraft
        if (draft != null) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        viewModelScope.launch {
            runCatching {
                if (draft != null) {
                    repository.updateNoteContent(draft.noteId, draft.title, draft.body)
                }
                withContext(Dispatchers.IO) {
                    repository.exportBackupJson()
                }
            }
                .onSuccess(onSuccess)
                .onFailure(onError)
        }
    }

    fun importBackupJson(
        json: String,
        onSuccess: (BackupImportResult) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        val draft = pendingDraft
        if (draft != null) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        viewModelScope.launch {
            runCatching {
                if (draft != null) {
                    repository.updateNoteContent(draft.noteId, draft.title, draft.body)
                }
                withContext(Dispatchers.IO) {
                    repository.importBackupJson(json)
                }
            }
                .onSuccess(onSuccess)
                .onFailure(onError)
        }
    }

    fun inspectImageStorageStats(onResult: (ImageStorageStats) -> Unit) {
        viewModelScope.launch {
            onResult(repository.inspectImageStorageStats())
        }
    }

    fun optimizeImageStorage(
        onCompleted: (ImageOptimizationResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = launchAiRequest(
        block = { repository.optimizeImageStorage() },
        onSuccess = onCompleted,
        onError = onError,
    )

    fun exportBackupArchive(
        openOutputStream: () -> OutputStream?,
        onSuccess: (BackupExportResult) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        val draft = pendingDraft
        if (draft != null) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        val bg = backgroundSettingsState.value
        val theme = themeModeState.value
        val scale = fontScaleModeState.value
        viewModelScope.launch {
            runCatching {
                if (draft != null) {
                    repository.updateNoteContent(draft.noteId, draft.title, draft.body)
                }
                withContext(Dispatchers.IO) {
                    val customWallpaperBytes = if (
                        bg.preset == BackgroundPreset.CUSTOM_IMAGE &&
                        bg.customImagePath.isNotBlank()
                    ) {
                        runCatching {
                            val file = File(bg.customImagePath)
                            if (file.isFile && file.length() in 1L..MemoBackupArchive.MAX_SINGLE_IMAGE_BYTES) {
                                file.readBytes()
                            } else {
                                null
                            }
                        }.getOrNull()
                    } else {
                        null
                    }
                    val backupAppearance = BackupAppearance(
                        themeMode = theme.name,
                        fontScaleMode = scale.name,
                        preset = bg.preset.name,
                        scrimAlpha = bg.scrimAlpha,
                        animeAccentEnabled = bg.animeAccentEnabled,
                        customAccentArgb = bg.customAccentArgb,
                        customSecondaryArgb = bg.customSecondaryArgb,
                        customWallpaperArchivePath = if (customWallpaperBytes != null) MemoBackupArchive.WALLPAPER_ENTRY else null,
                    )
                    val stream = openOutputStream() ?: error("无法写入目标文件")
                    stream.use { output ->
                        repository.exportBackupArchive(
                            output = output,
                            appearance = backupAppearance,
                            customWallpaperBytes = customWallpaperBytes,
                        )
                    }
                }
            }
                .onSuccess(onSuccess)
                .onFailure(onError)
        }
    }

    fun importBackupStream(
        openInputStream: () -> InputStream?,
        wallpaperSaver: (suspend (ByteArray) -> String)? = null,
        onSuccess: (BackupImportResult) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        val draft = pendingDraft
        if (draft != null) {
            pendingSaveJob?.cancel()
            pendingSaveJob = null
            pendingDraft = null
        }
        viewModelScope.launch {
            runCatching {
                if (draft != null) {
                    repository.updateNoteContent(draft.noteId, draft.title, draft.body)
                }
                withContext(Dispatchers.IO) {
                    val stream = openInputStream() ?: error("无法打开所选备份文件")
                    stream.use { input ->
                        repository.importBackupStream(input) { app, wallpaperBytes ->
                            val restoredTheme = ThemeMode.entries.firstOrNull { it.name == app.themeMode }
                            val restoredScale = FontScaleMode.entries.firstOrNull { it.name == app.fontScaleMode }
                            val restoredPreset = BackgroundPreset.entries.firstOrNull { it.name == app.preset }
                            val savedWallpaperPath = if (wallpaperBytes != null && wallpaperSaver != null) {
                                runCatching { wallpaperSaver(wallpaperBytes) }.getOrNull().orEmpty()
                            } else {
                                ""
                            }
                            withContext(Dispatchers.Main.immediate) {
                                if (restoredTheme != null) setThemeMode(restoredTheme)
                                if (restoredScale != null) setFontScaleMode(restoredScale)
                                if (restoredPreset != null) {
                                    val finalPreset = if (
                                        restoredPreset == BackgroundPreset.CUSTOM_IMAGE &&
                                        savedWallpaperPath.isBlank()
                                    ) {
                                        BackgroundPreset.ANIME_SAKURA
                                    } else {
                                        restoredPreset
                                    }
                                    updateBackgroundSettings(
                                        backgroundSettingsState.value.copy(
                                            preset = finalPreset,
                                            customImagePath = savedWallpaperPath.ifBlank {
                                                if (finalPreset == BackgroundPreset.CUSTOM_IMAGE) {
                                                    backgroundSettingsState.value.customImagePath
                                                } else {
                                                    ""
                                                }
                                            },
                                            scrimAlpha = app.scrimAlpha,
                                            animeAccentEnabled = app.animeAccentEnabled,
                                            customAccentArgb = app.customAccentArgb,
                                            customSecondaryArgb = app.customSecondaryArgb,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
                .onSuccess(onSuccess)
                .onFailure(onError)
        }
    }

    fun updateAiSettings(settings: AiSettings) {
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
        aiSettingsState.value = normalized
        preferences.setAiSettings(normalized)
    }

    private fun <T> launchAiRequest(
        block: suspend () -> T,
        onSuccess: (T) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = viewModelScope.launch {
        try {
            val result = block()
            onSuccess(result)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            onError(t)
        }
    }

    fun testDeepSeekConnection(
        settings: AiSettings = aiSettingsState.value,
        onSuccess: (AiConnectionTestResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = launchAiRequest(
        block = { aiMemoService.testDeepSeekConnection(settings) },
        onSuccess = onSuccess,
        onError = onError,
    )

    fun transcribeVoiceAudio(
        audioFile: File,
        onSuccess: (String) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = aiSettingsState.value
        return viewModelScope.launch {
            try {
                val text = aiMemoService.transcribeAudio(audioFile, currentSettings)
                onSuccess(text)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                onError(t)
            } finally {
                audioFile.delete()
            }
        }
    }

    fun generateAiMemoDraft(
        transcript: String,
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = aiSettingsState.value
        val existingTagNames = tags.value.map { it.name }
        return launchAiRequest(
            block = {
                aiMemoService.generateMemoDraft(
                    transcript = transcript,
                    existingTagNames = existingTagNames,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    fun saveAiMemoDraft(
        draft: AiMemoDraft,
        onCreated: (Long) -> Unit,
    ) {
        viewModelScope.launch {
            val id = repository.createNoteFromAiDraft(draft)
            onCreated(id)
        }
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
    ): Job {
        val currentSettings = aiSettingsState.value
        val allTagNames = tags.value.map { it.name }
        return launchAiRequest(
            block = {
                val callerScope = viewModelScope
                val requestJob = currentCoroutineContext()[Job]
                aiMemoService.runNoteAction(
                    action = action,
                    title = title,
                    body = body,
                    existingTodos = existingTodos,
                    existingNoteTags = existingNoteTags,
                    allTagNames = allTagNames,
                    customPrompt = customPrompt,
                    settings = currentSettings,
                    onStreamUpdate = if (onStreamUpdate != null) {
                        { textSoFar, thinking ->
                            if (requestJob?.isCancelled == false) {
                                callerScope.launch(Dispatchers.Main.immediate) {
                                    if (!requestJob.isCancelled) {
                                        onStreamUpdate(textSoFar, thinking)
                                    }
                                }
                            }
                        }
                    } else {
                        null
                    },
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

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

    private fun persistWorkspaceChatHistory() {
        preferences.setWorkspaceChatHistoryJson(
            WorkspaceChatCodec.encode(workspaceChatMessagesState.value),
        )
    }

    fun clearWorkspaceChatHistory() {
        workspaceUndoSnapshots.clear()
        workspaceChatMessagesState.value = emptyList()
        preferences.setWorkspaceChatHistoryJson("")
    }

    fun executeWorkspaceAiActions(
        messageId: Long,
        actions: List<WorkspaceAiAction>,
        onCompleted: (WorkspaceActionExecutionResult) -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ): Job = launchAiRequest(
        block = {
            withContext(Dispatchers.IO) {
                repository.executeWorkspaceAiActionsWithSnapshot(messageId, actions)
            }
        },
        onSuccess = { (result, snapshot) ->
            if (snapshot != null) {
                workspaceUndoSnapshots[messageId] = snapshot
            } else {
                workspaceUndoSnapshots.remove(messageId)
            }
            val summaryText = if (result.summaryLines.isNotEmpty()) {
                result.summaryLines.joinToString("；")
            } else {
                "已执行 ${result.appliedCount} 项操作"
            }
            workspaceChatMessagesState.value = workspaceChatMessagesState.value.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(
                        actionsApplied = true,
                        executionSummary = summaryText,
                        canUndoActions = snapshot != null,
                        actionsUndone = false,
                    )
                } else {
                    msg
                }
            }
            persistWorkspaceChatHistory()
            onCompleted(result)
        },
        onError = onError,
    )

    fun undoWorkspaceAiActions(
        messageId: Long,
        onCompleted: (Int) -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ): Job {
        val snapshot = workspaceUndoSnapshots[messageId]
        if (snapshot == null) {
            onError(IllegalStateException("当前会话暂无可撤销的操作快照"))
            return Job().apply { complete() }
        }
        return launchAiRequest(
            block = {
                withContext(Dispatchers.IO) {
                    repository.undoWorkspaceAiActions(snapshot)
                }
            },
            onSuccess = { reverted ->
                workspaceUndoSnapshots.remove(messageId)
                workspaceChatMessagesState.value = workspaceChatMessagesState.value.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(
                            canUndoActions = false,
                            actionsUndone = true,
                            executionSummary = "已撤销本轮 AI 改动",
                        )
                    } else {
                        msg
                    }
                }
                persistWorkspaceChatHistory()
                onCompleted(reverted)
            },
            onError = onError,
        )
    }

    fun askWorkspaceAi(
        question: String,
        focusedNoteIds: Set<Long> = emptySet(),
        onStreamUpdate: ((String, Boolean) -> Unit)? = null,
        onSuccess: (WorkspaceQaResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = aiSettingsState.value
        val cleanQuestion = question.trim()
        val priorHistory = workspaceChatMessagesState.value
        if (cleanQuestion.isNotEmpty()) {
            val userMsg = WorkspaceChatMessage(
                id = nextChatMessageId++,
                role = "user",
                content = cleanQuestion,
            )
            workspaceChatMessagesState.value = priorHistory + userMsg
            persistWorkspaceChatHistory()
        }
        return launchAiRequest(
            block = {
                val allNotes = withContext(Dispatchers.IO) {
                    repository.getAllNotesWithTodosForAi()
                }
                val callerScope = viewModelScope
                val requestJob = currentCoroutineContext()[Job]
                aiMemoService.askWorkspace(
                    question = question,
                    notes = allNotes,
                    settings = currentSettings,
                    history = priorHistory,
                    focusedNoteIds = focusedNoteIds,
                    onStreamUpdate = if (onStreamUpdate != null) {
                        { textSoFar, thinking ->
                            if (requestJob?.isCancelled == false) {
                                callerScope.launch(Dispatchers.Main.immediate) {
                                    if (!requestJob.isCancelled) {
                                        onStreamUpdate(textSoFar, thinking)
                                    }
                                }
                            }
                        }
                    } else {
                        null
                    },
                )
            },
            onSuccess = { result ->
                val assistantMsg = WorkspaceChatMessage(
                    id = nextChatMessageId++,
                    role = "assistant",
                    content = result.answer,
                    referencedNoteIds = result.referencedNoteIds,
                    actions = result.actions,
                )
                workspaceChatMessagesState.value = workspaceChatMessagesState.value + assistantMsg
                persistWorkspaceChatHistory()
                onSuccess(result)
            },
            onError = onError,
        )
    }

    fun generateDailyBriefAi(
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = aiSettingsState.value
        return launchAiRequest(
            block = {
                val activeNotes = withContext(Dispatchers.IO) {
                    repository.getActiveNotesWithTodos()
                }
                aiMemoService.generateDailyBrief(
                    notes = activeNotes,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    fun summarizeNotesBatchAi(
        noteIds: List<Long>,
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = aiSettingsState.value
        val allTagNames = tags.value.map { it.name }
        return launchAiRequest(
            block = {
                val selectedNotes = withContext(Dispatchers.IO) {
                    repository.getNotesWithTodosByIds(noteIds)
                }
                aiMemoService.summarizeSelectedNotes(
                    notes = selectedNotes,
                    allTagNames = allTagNames,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    fun suggestBatchTagsAi(
        noteIds: List<Long>,
        onSuccess: (List<BatchTagSuggestion>) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = aiSettingsState.value
        val allTagNames = tags.value.map { it.name }
        return launchAiRequest(
            block = {
                val selectedNotes = withContext(Dispatchers.IO) {
                    repository.getNotesWithTodosByIds(noteIds)
                }
                aiMemoService.suggestBatchTags(
                    notes = selectedNotes,
                    allTagNames = allTagNames,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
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
    ): Job {
        val currentSettings = aiSettingsState.value
        val existingTagNames = tags.value.map { it.name }
        val appContext = context.applicationContext
        return launchAiRequest(
            block = {
                val rawBytes = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                } ?: error("无法读取所选图片")
                val (preparedBytes, mimeType) = withContext(Dispatchers.Default) {
                    prepareImageForVision(rawBytes)
                }
                aiMemoService.extractMemoDraftFromImage(
                    imageBytes = preparedBytes,
                    mimeType = mimeType,
                    hint = hint,
                    existingTagNames = existingTagNames,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    fun saveVisionMemoDraft(
        draft: AiMemoDraft,
        attachImageUri: Uri?,
        onCreated: (Long) -> Unit,
    ) {
        viewModelScope.launch {
            val id = repository.createNoteFromAiDraft(draft)
            if (attachImageUri != null) {
                runCatching { repository.addImage(id, attachImageUri.toString()) }
            }
            onCreated(id)
        }
    }

    fun analyzeNoteImageAi(
        imageUri: String,
        prompt: String = "",
        onSuccess: (String) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = aiSettingsState.value
        return launchAiRequest(
            block = {
                val rawBytes = withContext(Dispatchers.IO) {
                    repository.readNoteImageBytes(imageUri)
                } ?: error("无法读取该图片文件")
                val (preparedBytes, mimeType) = withContext(Dispatchers.Default) {
                    prepareImageForVision(rawBytes)
                }
                aiMemoService.analyzeImageBytes(
                    imageBytes = preparedBytes,
                    mimeType = mimeType,
                    prompt = prompt,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    private fun prepareImageForVision(rawBytes: ByteArray): Pair<ByteArray, String> {
        val isPng = rawBytes.size >= 4 &&
            rawBytes[0] == 0x89.toByte() &&
            rawBytes[1] == 0x50.toByte() &&
            rawBytes[2] == 0x4E.toByte() &&
            rawBytes[3] == 0x47.toByte()
        val defaultMime = if (isPng) "image/png" else "image/jpeg"
        if (rawBytes.size <= MAX_DIRECT_VISION_BYTES) {
            return rawBytes to defaultMime
        }

        val compressed = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            var sampleSize = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sampleSize > MAX_VISION_IMAGE_DIMENSION) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@runCatching null
            try {
                ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    out.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()

        return if (compressed != null && compressed.isNotEmpty()) {
            compressed to "image/jpeg"
        } else {
            rawBytes to defaultMime
        }
    }

    companion object {
        const val DEFAULT_SAVE_DEBOUNCE_MS = 350L
        private const val MAX_DIRECT_VISION_BYTES = 2 * 1024 * 1024
        private const val MAX_VISION_IMAGE_DIMENSION = 1600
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
