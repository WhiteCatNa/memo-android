package com.example.memoapp.data

import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.flow.Flow

class MemoRepository(
    private val dao: NoteDao,
    private val reminderScheduler: ReminderScheduler,
) {
    fun observeNotes(query: String, filter: NoteFilter): Flow<List<NoteWithTags>> =
        dao.observeNotes(
            query = query.trim(),
            filterType = filter.type.daoValue,
            tagId = filter.tagId,
        )

    fun observeNoteWithTodos(noteId: Long): Flow<NoteWithTodos?> = dao.observeNoteWithTodos(noteId)

    fun observeTags(): Flow<List<TagEntity>> = dao.observeTags()

    suspend fun createNote(): Long {
        val now = System.currentTimeMillis()
        return dao.insertNote(NoteEntity(createdAt = now, updatedAt = now))
    }

    suspend fun updateNoteContent(noteId: Long, title: String, body: String) {
        dao.updateNoteContent(noteId, title, body, System.currentTimeMillis())
    }

    suspend fun setPinned(noteId: Long, pinned: Boolean) {
        dao.updatePinned(noteId, pinned, System.currentTimeMillis())
    }

    suspend fun setArchived(noteId: Long, archived: Boolean) {
        dao.updateArchived(noteId, archived, System.currentTimeMillis())
    }

    suspend fun setReminder(noteId: Long, reminderAt: Long?) {
        val now = System.currentTimeMillis()
        dao.updateReminder(
            noteId = noteId,
            reminderAt = reminderAt,
            reminderDone = reminderAt == null,
            updatedAt = now,
        )

        val note = dao.getNote(noteId)
        if (reminderAt == null || note == null) {
            reminderScheduler.cancel(noteId)
        } else {
            reminderScheduler.schedule(note.copy(reminderAt = reminderAt, reminderDone = false))
        }
    }

    suspend fun deleteNote(noteId: Long) {
        dao.getNote(noteId)?.let { dao.deleteNote(it) }
        reminderScheduler.cancel(noteId)
    }

    suspend fun addTodo(noteId: Long) {
        dao.insertTodoAtEnd(noteId)
    }

    suspend fun applyAssistantChanges(
        noteId: Long,
        expectedTitle: String,
        expectedBody: String,
        replacementTitle: String?,
        replacementBody: String?,
        todoTexts: List<String>,
        tagNames: List<String>,
    ): Boolean = dao.applyAssistantChanges(
        noteId, expectedTitle, expectedBody, replacementTitle, replacementBody, todoTexts, tagNames,
    )

    suspend fun updateTodo(todo: TodoItemEntity, text: String = todo.text, isDone: Boolean = todo.isDone) {
        dao.updateTodo(
            todo.copy(
                text = text,
                isDone = isDone,
                updatedAt = System.currentTimeMillis(),
            )
        )
        dao.touchNote(todo.noteId, System.currentTimeMillis())
    }

    suspend fun updateTodoText(todo: TodoItemEntity, text: String) {
        val now = System.currentTimeMillis()
        dao.updateTodoText(todo.id, text, now)
        dao.touchNote(todo.noteId, now)
    }

    suspend fun setTodoDone(todo: TodoItemEntity, done: Boolean) {
        val now = System.currentTimeMillis()
        dao.updateTodoDone(todo.id, done, now)
        dao.touchNote(todo.noteId, now)
    }

    suspend fun deleteTodo(todo: TodoItemEntity) {
        dao.deleteTodo(todo)
        dao.touchNote(todo.noteId, System.currentTimeMillis())
    }

    suspend fun addImage(noteId: Long, uri: String) {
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

    suspend fun deleteImage(image: NoteImageEntity) {
        dao.deleteImage(image)
        dao.touchNote(image.noteId, System.currentTimeMillis())
    }

    suspend fun createTag(name: String, icon: String): Long {
        val now = System.currentTimeMillis()
        return dao.insertTag(
            TagEntity(
                name = name.trim(),
                icon = icon.trim().ifBlank { TagEntity.DEFAULT_ICON },
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    suspend fun updateTag(tag: TagEntity, name: String, icon: String) {
        dao.updateTag(
            tag.copy(
                name = name.trim(),
                icon = icon.trim().ifBlank { TagEntity.DEFAULT_ICON },
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteTag(tag: TagEntity) {
        dao.deleteTag(tag)
    }

    suspend fun replaceTagsForNote(noteId: Long, tagIds: List<Long>) {
        dao.replaceTagsForNote(noteId, tagIds.distinct())
    }
}
