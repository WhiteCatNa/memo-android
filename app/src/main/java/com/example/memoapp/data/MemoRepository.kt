package com.example.memoapp.data

import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.flow.Flow

class MemoRepository(
    private val dao: NoteDao,
    private val reminderScheduler: ReminderScheduler,
    private val imageStorage: NoteImageStorage = NoOpNoteImageStorage,
) {
    fun observeNotes(query: String, filter: NoteFilter): Flow<List<NoteWithTags>> =
        dao.observeNotes(
            query = escapeLikeQuery(query),
            filterType = filter.type.daoValue,
            tagId = filter.tagId,
        )

    fun observeNoteWithTodos(noteId: Long): Flow<NoteWithTodos?> = dao.observeNoteWithTodos(noteId)

    fun observeTags(): Flow<List<TagEntity>> = dao.observeTags()

    fun observeNoteCounts(): Flow<NoteCounts> = dao.observeNoteCounts()

    fun observeTagsWithCount(): Flow<List<TagWithCount>> = dao.observeTagsWithCount()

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
        // 先收集关联图片路径，删库后再异步清理磁盘孤儿文件，避免文件泄漏
        val imageUris = dao.getImagesForNote(noteId).map { it.uri }
        dao.getNote(noteId)?.let { dao.deleteNote(it) }
        reminderScheduler.cancel(noteId)
        imageStorage.deleteFiles(imageUris)
    }

    /**
     * 当新建笔记完全为空（无标题、无正文、无待办、无图片、无标签、无提醒、未置顶未归档）时自动清理，
     * 避免用户误点新建后直接返回在列表残留大量空白条目。
     */
    suspend fun deleteIfBlankDraft(noteId: Long): Boolean {
        val fullNote = dao.getNoteWithTodos(noteId) ?: return false
        val note = fullNote.note
        val isBlank = note.title.isBlank() &&
            note.body.isBlank() &&
            !note.isPinned &&
            !note.isArchived &&
            note.reminderAt == null &&
            fullNote.todos.isEmpty() &&
            fullNote.images.isEmpty() &&
            fullNote.tags.isEmpty()
        if (!isBlank) return false
        deleteNote(noteId)
        return true
    }

    suspend fun addTodo(noteId: Long) {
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

    suspend fun updateTodo(todo: TodoItemEntity, text: String = todo.text, isDone: Boolean = todo.isDone) {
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

    suspend fun importAndAddImage(noteId: Long, sourceUri: String): String {
        val copiedUri = imageStorage.copyFromUri(noteId, sourceUri)
        addImage(noteId, copiedUri)
        return copiedUri
    }

    suspend fun deleteImage(image: NoteImageEntity) {
        dao.deleteImage(image)
        dao.touchNote(image.noteId, System.currentTimeMillis())
        imageStorage.deleteFile(image.uri)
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
        dao.touchNote(noteId, System.currentTimeMillis())
    }

    companion object {
        /**
         * 转义 SQLite LIKE 通配符（\、%、_），防止搜索含特殊符号时误匹配全部笔记。
         */
        fun escapeLikeQuery(rawQuery: String): String {
            val trimmed = rawQuery.trim()
            if (trimmed.isEmpty()) return ""
            return buildString(trimmed.length) {
                for (ch in trimmed) {
                    if (ch == '\\' || ch == '%' || ch == '_') {
                        append('\\')
                    }
                    append(ch)
                }
            }
        }
    }
}
