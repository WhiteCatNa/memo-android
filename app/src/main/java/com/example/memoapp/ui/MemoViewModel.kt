package com.example.memoapp.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.memoapp.MemoApplication
import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.MemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteCounts
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.data.NoteSortOrder
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TagWithCount
import com.example.memoapp.data.TodoItemEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(NoteFilter.All)
    private val sortOrderState = MutableStateFlow(preferences.getSortOrder())
    private val layoutModeState = MutableStateFlow(preferences.getLayoutMode())

    private var pendingDraft: PendingNoteDraft? = null
    private var pendingSaveJob: Job? = null

    val searchQuery: StateFlow<String> = query
    val sortOrder: StateFlow<NoteSortOrder> = sortOrderState
    val layoutMode: StateFlow<NoteLayoutMode> = layoutModeState

    val tags: StateFlow<List<TagEntity>> = repository.observeTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val noteCounts: StateFlow<NoteCounts> = repository.observeNoteCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NoteCounts())

    val tagsWithCount: StateFlow<List<TagWithCount>> = repository.observeTagsWithCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    fun observeNote(noteId: Long): Flow<NoteWithTodos?> = repository.observeNoteWithTodos(noteId)

    fun createNote(onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            onCreated(repository.createNote())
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

    fun setReminder(noteId: Long, reminderAt: Long?) {
        viewModelScope.launch {
            repository.setReminder(noteId, reminderAt)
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

    /**
     * 从“最近删除”回收站恢复指定备忘录。
     */
    fun restoreNote(noteId: Long, onRestored: (() -> Unit)? = null) {
        viewModelScope.launch {
            repository.restoreNoteFromTrash(noteId)
            onRestored?.invoke()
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
        ) as T
}
