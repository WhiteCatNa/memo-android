package com.example.memoapp.data

import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MemoRepository(
    private val dao: NoteDao,
    private val reminderScheduler: ReminderScheduler,
) {
    private val writes = Mutex()

    fun observeNotes(query: String, filter: NoteFilter): Flow<List<NoteWithTags>> =
        dao.observeNotes(
            query = SearchQuery.escape(query),
            filterType = filter.type.daoValue,
            tagId = filter.tagId,
        )

    fun observeNoteWithTodos(noteId: Long): Flow<NoteWithTodos?> = dao.observeNoteWithTodos(noteId)

    fun observeTags(): Flow<List<TagEntity>> = dao.observeTags()

    suspend fun createNote(): Long = writes.withLock {
        val now = System.currentTimeMillis()
        dao.insertNote(NoteEntity(createdAt = now, updatedAt = now))
    }

    suspend fun updateNoteContent(noteId: Long, title: String, body: String) = writes.withLock {
        dao.updateNoteContent(noteId, title, body, System.currentTimeMillis())
    }

    suspend fun setPinned(noteId: Long, pinned: Boolean) = writes.withLock {
        dao.updatePinned(noteId, pinned, System.currentTimeMillis())
    }

    suspend fun setArchived(noteId: Long, archived: Boolean) = writes.withLock {
        dao.updateArchived(noteId, archived, System.currentTimeMillis())
    }

    suspend fun setReminder(noteId: Long, reminderAt: Long?) = writes.withLock {
        val now = System.currentTimeMillis()
        dao.updateReminder(
            noteId = noteId,
            reminderAt = reminderAt,
            reminderDone = false,
            updatedAt = now,
        )

        val note = dao.getNote(noteId)
        if (reminderAt == null || note == null) {
            reminderScheduler.cancel(noteId)
        } else {
            reminderScheduler.schedule(note.copy(reminderAt = reminderAt, reminderDone = false))
        }
    }

    suspend fun deleteNote(noteId: Long) = writes.withLock {
        dao.imagesForNote(noteId).forEach { NoteImageFiles.delete(it.uri) }
        dao.getNote(noteId)?.let { dao.deleteNote(it) }
        reminderScheduler.cancel(noteId)
    }

    suspend fun addTodo(noteId: Long) = writes.withLock {
        val now = System.currentTimeMillis()
        dao.insertTodo(
            TodoItemEntity(
                noteId = noteId,
                position = dao.maxTodoPosition(noteId) + 1,
                createdAt = now,
                updatedAt = now,
            )
        )
        dao.touchNote(noteId, now)
    }

    suspend fun updateTodo(todo: TodoItemEntity, text: String = todo.text, isDone: Boolean = todo.isDone) = writes.withLock {
        val now = System.currentTimeMillis()
        dao.updateTodo(
            todo.copy(
                text = text,
                isDone = isDone,
                updatedAt = now,
            )
        )
        dao.touchNote(todo.noteId, now)
    }

    suspend fun deleteTodo(todo: TodoItemEntity) = writes.withLock {
        dao.deleteTodo(todo)
        dao.touchNote(todo.noteId, System.currentTimeMillis())
    }

    suspend fun addImage(noteId: Long, uri: String) = writes.withLock {
        val now = System.currentTimeMillis()
        dao.insertImage(
            NoteImageEntity(
                noteId = noteId,
                uri = uri,
                position = dao.maxImagePosition(noteId) + 1,
                createdAt = now,
            )
        )
        dao.touchNote(noteId, now)
    }

    suspend fun deleteImage(image: NoteImageEntity) = writes.withLock {
        NoteImageFiles.delete(image.uri)
        dao.deleteImage(image)
        dao.touchNote(image.noteId, System.currentTimeMillis())
    }

    suspend fun createTag(name: String, icon: String): Long = writes.withLock {
        val now = System.currentTimeMillis()
        dao.insertTag(
            TagEntity(
                name = name.trim(),
                icon = icon.trim().ifBlank { TagEntity.DEFAULT_ICON },
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    suspend fun updateTag(tag: TagEntity, name: String, icon: String) = writes.withLock {
        dao.updateTag(
            tag.copy(
                name = name.trim(),
                icon = icon.trim().ifBlank { TagEntity.DEFAULT_ICON },
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteTag(tag: TagEntity) = writes.withLock {
        dao.deleteTag(tag)
    }

    suspend fun replaceTagsForNote(noteId: Long, tagIds: List<Long>) = writes.withLock {
        dao.replaceTagsForNote(noteId, tagIds.distinct())
        dao.touchNote(noteId, System.currentTimeMillis())
    }
}
