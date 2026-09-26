package com.example.memoapp.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.memoapp.MemoApplication
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.data.RestorableNote
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MemoViewModel(
    private val repository: MemoRepository,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(NoteFilter.All)

    val searchQuery: StateFlow<String> = query
    val selectedFilter: StateFlow<NoteFilter> = filter
    private val pendingDeleteState = MutableStateFlow<PendingDelete?>(null)
    val pendingDelete: StateFlow<PendingDelete?> = pendingDeleteState

    val tags: StateFlow<List<TagEntity>> = repository.observeTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val notes: StateFlow<List<NoteWithTags>> = query
        .combine(filter) { queryValue, filterValue -> queryValue to filterValue }
        .flatMapLatest { (queryValue, filterValue) ->
            repository.observeNotes(queryValue, filterValue)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setSearchQuery(value: String) {
        query.value = value
    }

    fun setFilter(value: NoteFilter) {
        filter.value = value
    }

    fun observeNote(noteId: Long): Flow<NoteWithTodos?> = repository.observeNoteWithTodos(noteId)

    fun createNote(onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            onCreated(repository.createNote())
        }
    }

    fun updateNoteContent(noteId: Long, title: String, body: String) {
        viewModelScope.launch {
            repository.updateNoteContent(noteId, title, body)
        }
    }

    fun setPinned(noteId: Long, pinned: Boolean) {
        viewModelScope.launch {
            repository.setPinned(noteId, pinned)
        }
    }

    fun setArchived(noteId: Long, archived: Boolean, onArchived: (() -> Unit)? = null) {
        viewModelScope.launch {
            repository.setArchived(noteId, archived)
            if (archived) onArchived?.invoke()
        }
    }

    fun setReminder(noteId: Long, reminderAt: Long?) {
        viewModelScope.launch {
            repository.setReminder(noteId, reminderAt)
        }
    }

    fun deleteNote(noteId: Long, onDeleted: () -> Unit) {
        viewModelScope.launch {
            pendingDeleteState.value?.let { repository.discardDeletedImages(it.snapshot) }
            val snapshot = repository.deleteNote(noteId)
            pendingDeleteState.value = snapshot?.let {
                PendingDelete(token = System.nanoTime(), snapshot = it)
            }
            onDeleted()
        }
    }

    fun undoPendingDelete(token: Long) {
        viewModelScope.launch {
            val pending = pendingDeleteState.value ?: return@launch
            if (pending.token != token) return@launch
            pendingDeleteState.value = null
            repository.restoreNote(pending.snapshot)
        }
    }

    fun commitPendingDelete(token: Long) {
        viewModelScope.launch {
            val pending = pendingDeleteState.value ?: return@launch
            if (pending.token != token) return@launch
            pendingDeleteState.value = null
            repository.discardDeletedImages(pending.snapshot)
        }
    }

    fun duplicateNote(noteId: Long, onDuplicated: (Long) -> Unit) {
        viewModelScope.launch {
            repository.duplicateNote(noteId)?.let(onDuplicated)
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

    fun addImage(noteId: Long, uri: String) {
        viewModelScope.launch {
            repository.addImage(noteId, uri)
        }
    }

    fun deleteImage(image: NoteImageEntity) {
        viewModelScope.launch {
            repository.deleteImage(image)
        }
    }

    fun createTag(name: String, icon: String, onCreated: ((Long) -> Unit)? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            onCreated?.invoke(repository.createTag(name, icon))
        }
    }

    fun updateTag(tag: TagEntity, name: String, icon: String) {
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
}

data class PendingDelete(
    val token: Long,
    val snapshot: RestorableNote,
)

class MemoViewModelFactory(
    private val application: MemoApplication,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        MemoViewModel(application.repository) as T
}
