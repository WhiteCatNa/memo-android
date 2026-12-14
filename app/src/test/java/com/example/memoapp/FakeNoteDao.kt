package com.example.memoapp

import com.example.memoapp.data.NoteCounts
import com.example.memoapp.data.NoteDao
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteTagCrossRef
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.data.ReminderRepeatRule
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TagWithCount
import com.example.memoapp.data.TodoItemEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * 纯内存 NoteDao 实现，用于快速 JVM 单元测试（不依赖 Android SQLite/模拟器）。
 */
internal class FakeNoteDao : NoteDao {
    private var nextNoteId = 1L
    private var nextTodoId = 1L
    private var nextImageId = 1L
    private var nextTagId = 1L
    private var inTransaction = false

    private val state = MutableStateFlow(DbState())

    private data class DbState(
        val notes: List<NoteEntity> = emptyList(),
        val todos: List<TodoItemEntity> = emptyList(),
        val images: List<NoteImageEntity> = emptyList(),
        val tags: List<TagEntity> = emptyList(),
        val crossRefs: Set<NoteTagCrossRef> = emptySet(),
    )

    override fun observeNotes(query: String, filterType: Int, tagId: Long?): Flow<List<NoteWithTags>> =
        state.map { db ->
            val unescaped = unescapeLike(query)
            db.notes
                .filter { note ->
                    val lifecycleOk = when (filterType) {
                        6 -> note.deletedAt != null
                        4 -> note.deletedAt == null && note.isArchived
                        else -> note.deletedAt == null && !note.isArchived
                    }
                    val noteTags = db.crossRefs.filter { it.noteId == note.id }.map { it.tagId }.toSet()
                    val noteTodos = db.todos.filter { it.noteId == note.id }
                    val queryOk = unescaped.isEmpty() ||
                        note.title.contains(unescaped, ignoreCase = true) ||
                        note.body.contains(unescaped, ignoreCase = true) ||
                        noteTodos.any { it.text.contains(unescaped, ignoreCase = true) }
                    val filterOk = when (filterType) {
                        0 -> true
                        1 -> note.isPinned
                        2 -> note.reminderAt != null
                        3 -> noteTags.isEmpty()
                        4 -> true
                        5 -> tagId != null && noteTags.contains(tagId)
                        6 -> true
                        else -> false
                    }
                    lifecycleOk && queryOk && filterOk
                }
                .sortedWith(
                    compareByDescending<NoteEntity> { it.isPinned }
                        .thenByDescending { it.deletedAt ?: it.updatedAt },
                )
                .map { note ->
                    val tagIds = db.crossRefs.filter { it.noteId == note.id }.map { it.tagId }.toSet()
                    NoteWithTags(
                        note = note,
                        tags = db.tags.filter { it.id in tagIds },
                        todos = db.todos.filter { it.noteId == note.id },
                        images = db.images.filter { it.noteId == note.id },
                    )
                }
        }

    override fun observeNoteWithTodos(noteId: Long): Flow<NoteWithTodos?> =
        state.map { db -> buildNoteWithTodos(db, noteId) }

    override suspend fun getNoteWithTodos(noteId: Long): NoteWithTodos? =
        buildNoteWithTodos(state.value, noteId)

    override suspend fun getAllNotesWithTodos(): List<NoteWithTodos> =
        state.value.notes
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
            .mapNotNull { buildNoteWithTodos(state.value, it.id) }

    override suspend fun getAllTags(): List<TagEntity> =
        state.value.tags.sortedWith(compareBy({ it.createdAt }, { it.id }))

    override fun observeNoteCounts(): Flow<NoteCounts> =
        state.map { db ->
            val active = db.notes.filter { it.deletedAt == null && !it.isArchived }
            NoteCounts(
                allCount = active.size,
                pinnedCount = active.count { it.isPinned },
                remindersCount = active.count { it.reminderAt != null },
                untaggedCount = active.count { note -> db.crossRefs.none { it.noteId == note.id } },
                archivedCount = db.notes.count { it.deletedAt == null && it.isArchived },
                trashCount = db.notes.count { it.deletedAt != null },
            )
        }

    override fun observeTagsWithCount(): Flow<List<TagWithCount>> =
        state.map { db ->
            val activeNoteIds = db.notes.filter { it.deletedAt == null && !it.isArchived }.map { it.id }.toSet()
            db.tags
                .sortedByDescending { it.updatedAt }
                .map { tag ->
                    val count = db.crossRefs.count { it.tagId == tag.id && it.noteId in activeNoteIds }
                    TagWithCount(tag = tag, noteCount = count)
                }
        }

    override suspend fun getNote(noteId: Long): NoteEntity? =
        state.value.notes.firstOrNull { it.id == noteId }

    override suspend fun insertNote(note: NoteEntity): Long {
        val id = if (note.id > 0) note.id else nextNoteId++
        val saved = note.copy(id = id)
        state.value = state.value.copy(notes = state.value.notes + saved)
        return id
    }

    override suspend fun updateNoteEntity(note: NoteEntity) {
        state.value = state.value.copy(
            notes = state.value.notes.map { if (it.id == note.id) note else it },
        )
    }

    override suspend fun deleteNote(note: NoteEntity) {
        val current = state.value
        state.value = current.copy(
            notes = current.notes.filterNot { it.id == note.id },
            todos = current.todos.filterNot { it.noteId == note.id },
            images = current.images.filterNot { it.noteId == note.id },
            crossRefs = current.crossRefs.filterNot { it.noteId == note.id }.toSet(),
        )
    }

    override suspend fun updateNoteContent(noteId: Long, title: String, body: String, updatedAt: Long) {
        updateNote(noteId) { it.copy(title = title, body = body, updatedAt = updatedAt) }
    }

    override suspend fun updatePinned(noteId: Long, isPinned: Boolean, updatedAt: Long) {
        updateNote(noteId) { it.copy(isPinned = isPinned, updatedAt = updatedAt) }
    }

    override suspend fun updatePinnedBatch(noteIds: List<Long>, isPinned: Boolean, updatedAt: Long) {
        val targetIds = noteIds.toSet()
        updateNotes(targetIds) { it.copy(isPinned = isPinned, updatedAt = updatedAt) }
    }

    override suspend fun updateArchived(noteId: Long, isArchived: Boolean, updatedAt: Long) {
        updateNote(noteId) { it.copy(isArchived = isArchived, updatedAt = updatedAt) }
    }

    override suspend fun updateArchivedBatch(noteIds: List<Long>, isArchived: Boolean, updatedAt: Long) {
        val targetIds = noteIds.toSet()
        updateNotes(targetIds) { it.copy(isArchived = isArchived, updatedAt = updatedAt) }
    }

    override suspend fun moveToTrash(noteId: Long, deletedAt: Long, updatedAt: Long) {
        updateNote(noteId) {
            it.copy(
                deletedAt = deletedAt,
                isPinned = false,
                reminderAt = null,
                reminderDone = false,
                reminderRepeat = ReminderRepeatRule.NONE.name,
                updatedAt = updatedAt,
            )
        }
    }

    override suspend fun moveToTrashBatch(noteIds: List<Long>, deletedAt: Long, updatedAt: Long) {
        val targetIds = noteIds.toSet()
        updateNotes(targetIds) {
            it.copy(
                deletedAt = deletedAt,
                isPinned = false,
                reminderAt = null,
                reminderDone = false,
                reminderRepeat = ReminderRepeatRule.NONE.name,
                updatedAt = updatedAt,
            )
        }
    }

    override suspend fun restoreFromTrash(noteId: Long, updatedAt: Long) {
        updateNote(noteId) { it.copy(deletedAt = null, updatedAt = updatedAt) }
    }

    override suspend fun restoreFromTrashBatch(noteIds: List<Long>, updatedAt: Long) {
        val targetIds = noteIds.toSet()
        updateNotes(targetIds) { it.copy(deletedAt = null, updatedAt = updatedAt) }
    }

    override suspend fun deleteNotesByIds(noteIds: List<Long>) {
        val targetIds = noteIds.toSet()
        val current = state.value
        state.value = current.copy(
            notes = current.notes.filterNot { it.id in targetIds },
            todos = current.todos.filterNot { it.noteId in targetIds },
            images = current.images.filterNot { it.noteId in targetIds },
            crossRefs = current.crossRefs.filterNot { it.noteId in targetIds }.toSet(),
        )
    }

    override suspend fun getTrashedNoteIds(): List<Long> =
        state.value.notes.filter { it.deletedAt != null }.map { it.id }

    override suspend fun deleteAllTrashedNotes() {
        val current = state.value
        val trashedIds = current.notes.filter { it.deletedAt != null }.map { it.id }.toSet()
        state.value = current.copy(
            notes = current.notes.filterNot { it.id in trashedIds },
            todos = current.todos.filterNot { it.noteId in trashedIds },
            images = current.images.filterNot { it.noteId in trashedIds },
            crossRefs = current.crossRefs.filterNot { it.noteId in trashedIds }.toSet(),
        )
    }

    override suspend fun touchNote(noteId: Long, updatedAt: Long) {
        updateNote(noteId) { it.copy(updatedAt = updatedAt) }
    }

    override suspend fun updateReminder(noteId: Long, reminderAt: Long?, reminderDone: Boolean, updatedAt: Long) {
        updateNote(noteId) { it.copy(reminderAt = reminderAt, reminderDone = reminderDone, updatedAt = updatedAt) }
    }

    override suspend fun updateReminderWithRepeat(
        noteId: Long,
        reminderAt: Long?,
        reminderDone: Boolean,
        reminderRepeat: String,
        updatedAt: Long,
    ) {
        updateNote(noteId) {
            it.copy(
                reminderAt = reminderAt,
                reminderDone = reminderDone,
                reminderRepeat = reminderRepeat,
                updatedAt = updatedAt,
            )
        }
    }

    override suspend fun updateReminderDone(noteId: Long, done: Boolean) {
        updateNote(noteId) { it.copy(reminderDone = done) }
    }

    override suspend fun getPendingReminderNotes(): List<NoteEntity> =
        state.value.notes.filter { !it.isTrashed && !it.isArchived && it.reminderAt != null && !it.reminderDone }

    override suspend fun maxTodoPosition(noteId: Long): Int =
        state.value.todos.filter { it.noteId == noteId }.maxOfOrNull { it.position } ?: -1

    override suspend fun getTodosForNote(noteId: Long): List<TodoItemEntity> =
        state.value.todos
            .filter { it.noteId == noteId }
            .sortedWith(compareBy({ it.position }, { it.id }))

    override suspend fun insertTodo(todo: TodoItemEntity): Long {
        val id = if (todo.id > 0) todo.id else nextTodoId++
        state.value = state.value.copy(todos = state.value.todos + todo.copy(id = id))
        return id
    }

    override suspend fun updateTodo(todo: TodoItemEntity) {
        state.value = state.value.copy(
            todos = state.value.todos.map { if (it.id == todo.id) todo else it },
        )
    }

    override suspend fun updateTodos(todos: List<TodoItemEntity>) {
        val updatedById = todos.associateBy { it.id }
        state.value = state.value.copy(
            todos = state.value.todos.map { updatedById[it.id] ?: it },
        )
    }

    override suspend fun deleteTodo(todo: TodoItemEntity) {
        state.value = state.value.copy(todos = state.value.todos.filterNot { it.id == todo.id })
    }

    override suspend fun deleteTodosForNote(noteId: Long) {
        state.value = state.value.copy(todos = state.value.todos.filterNot { it.noteId == noteId })
    }

    override suspend fun deleteCompletedTodos(noteId: Long): Int {
        val current = state.value.todos
        val remaining = current.filterNot { it.noteId == noteId && it.isDone }
        val removed = current.size - remaining.size
        if (removed > 0) {
            state.value = state.value.copy(todos = remaining)
        }
        return removed
    }

    override suspend fun setAllTodosDone(noteId: Long, isDone: Boolean, updatedAt: Long): Int {
        var changed = 0
        val updatedTodos = state.value.todos.map { item ->
            if (item.noteId == noteId) {
                changed++
                item.copy(isDone = isDone, updatedAt = updatedAt)
            } else {
                item
            }
        }
        if (changed > 0) {
            state.value = state.value.copy(todos = updatedTodos)
        }
        return changed
    }

    override suspend fun maxImagePosition(noteId: Long): Int =
        state.value.images.filter { it.noteId == noteId }.maxOfOrNull { it.position } ?: -1

    override suspend fun getImagesForNote(noteId: Long): List<NoteImageEntity> =
        state.value.images.filter { it.noteId == noteId }.sortedBy { it.position }

    override suspend fun insertImage(image: NoteImageEntity): Long {
        val id = if (image.id > 0) image.id else nextImageId++
        state.value = state.value.copy(images = state.value.images + image.copy(id = id))
        return id
    }

    override suspend fun deleteImage(image: NoteImageEntity) {
        state.value = state.value.copy(images = state.value.images.filterNot { it.id == image.id })
    }

    override fun observeTags(): Flow<List<TagEntity>> =
        state.map { db -> db.tags.sortedByDescending { it.updatedAt } }

    override suspend fun getTag(tagId: Long): TagEntity? =
        state.value.tags.firstOrNull { it.id == tagId }

    override suspend fun insertTag(tag: TagEntity): Long {
        val id = if (tag.id > 0) tag.id else nextTagId++
        state.value = state.value.copy(tags = state.value.tags + tag.copy(id = id))
        return id
    }

    override suspend fun updateTag(tag: TagEntity) {
        state.value = state.value.copy(
            tags = state.value.tags.map { if (it.id == tag.id) tag else it },
        )
    }

    override suspend fun deleteTag(tag: TagEntity) {
        val current = state.value
        state.value = current.copy(
            tags = current.tags.filterNot { it.id == tag.id },
            crossRefs = current.crossRefs.filterNot { it.tagId == tag.id }.toSet(),
        )
    }

    override suspend fun insertNoteTag(crossRef: NoteTagCrossRef) {
        state.value = state.value.copy(crossRefs = state.value.crossRefs + crossRef)
    }

    override suspend fun deleteTagsForNote(noteId: Long) {
        state.value = state.value.copy(
            crossRefs = state.value.crossRefs.filterNot { it.noteId == noteId }.toSet(),
        )
    }

    override suspend fun addTagToNotes(noteIds: List<Long>, tagId: Long) {
        val additions = noteIds.map { noteId -> NoteTagCrossRef(noteId = noteId, tagId = tagId) }
        state.value = state.value.copy(crossRefs = state.value.crossRefs + additions)
    }

    override suspend fun runInTransaction(block: suspend () -> Unit) {
        if (inTransaction) {
            block()
            return
        }
        val snapshot = state.value
        val prevNoteId = nextNoteId
        val prevTodoId = nextTodoId
        val prevImageId = nextImageId
        val prevTagId = nextTagId
        inTransaction = true
        try {
            block()
        } catch (t: Throwable) {
            state.value = snapshot
            nextNoteId = prevNoteId
            nextTodoId = prevTodoId
            nextImageId = prevImageId
            nextTagId = prevTagId
            throw t
        } finally {
            inTransaction = false
        }
    }

    private fun updateNote(noteId: Long, transform: (NoteEntity) -> NoteEntity) {
        state.value = state.value.copy(
            notes = state.value.notes.map { if (it.id == noteId) transform(it) else it },
        )
    }

    private fun updateNotes(noteIds: Set<Long>, transform: (NoteEntity) -> NoteEntity) {
        if (noteIds.isEmpty()) return
        state.value = state.value.copy(
            notes = state.value.notes.map { if (it.id in noteIds) transform(it) else it },
        )
    }

    private fun buildNoteWithTodos(db: DbState, noteId: Long): NoteWithTodos? {
        val note = db.notes.firstOrNull { it.id == noteId } ?: return null
        val tagIds = db.crossRefs.filter { it.noteId == noteId }.map { it.tagId }.toSet()
        return NoteWithTodos(
            note = note,
            todos = db.todos.filter { it.noteId == noteId },
            images = db.images.filter { it.noteId == noteId },
            tags = db.tags.filter { it.id in tagIds },
        )
    }

    private fun unescapeLike(escaped: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < escaped.length) {
            if (escaped[i] == '\\' && i + 1 < escaped.length) {
                sb.append(escaped[i + 1])
                i += 2
            } else {
                sb.append(escaped[i])
                i++
            }
        }
        return sb.toString()
    }
}
