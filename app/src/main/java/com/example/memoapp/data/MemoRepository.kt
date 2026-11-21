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

    /**
     * 软删除：将备忘录移入“最近删除”回收站，并同步取消其未触发提醒，
     * 图片与待办数据均保留，便于用户在回收站内随时一键恢复。
     */
    suspend fun moveNoteToTrash(noteId: Long) {
        val now = System.currentTimeMillis()
        dao.moveToTrash(noteId = noteId, deletedAt = now, updatedAt = now)
        reminderScheduler.cancel(noteId)
    }

    /**
     * 从“最近删除”回收站恢复指定备忘录，保留其原有的正文、待办、图片与标签关联。
     */
    suspend fun restoreNoteFromTrash(noteId: Long) {
        dao.restoreFromTrash(noteId = noteId, updatedAt = System.currentTimeMillis())
    }

    /**
     * 永久删除单条备忘录并清理关联的本地图片与提醒任务。
     */
    suspend fun deleteNote(noteId: Long) {
        // 先收集关联图片路径，删库后再清理磁盘孤儿文件，避免文件泄漏
        val imageUris = dao.getImagesForNote(noteId).map { it.uri }
        dao.getNote(noteId)?.let { dao.deleteNote(it) }
        reminderScheduler.cancel(noteId)
        imageStorage.deleteFiles(imageUris)
    }

    /**
     * 一键清空“最近删除”回收站，同步清理所有关联提醒与本地磁盘图片，返回清除的笔记数。
     */
    suspend fun emptyTrash(): Int {
        val trashedIds = dao.getTrashedNoteIds()
        if (trashedIds.isEmpty()) return 0
        val imageUris = trashedIds.flatMap { noteId ->
            dao.getImagesForNote(noteId).map { it.uri }
        }
        dao.deleteAllTrashedNotes()
        trashedIds.forEach { reminderScheduler.cancel(it) }
        if (imageUris.isNotEmpty()) {
            imageStorage.deleteFiles(imageUris)
        }
        return trashedIds.size
    }

    /**
     * 当新建笔记完全为空（无标题、无正文、无待办、无图片、无标签、无提醒、未置顶未归档未删除）时自动清理，
     * 避免用户误点新建后直接返回在列表残留大量空白条目。
     */
    suspend fun deleteIfBlankDraft(noteId: Long): Boolean {
        val fullNote = dao.getNoteWithTodos(noteId) ?: return false
        val note = fullNote.note
        val isBlank = note.title.isBlank() &&
            note.body.isBlank() &&
            !note.isPinned &&
            !note.isArchived &&
            !note.isTrashed &&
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

    /**
     * 一键清除指定笔记中所有已完成待办项，返回清除条数。
     */
    suspend fun deleteCompletedTodos(noteId: Long): Int {
        val removed = dao.deleteCompletedTodos(noteId)
        if (removed > 0) {
            dao.touchNote(noteId, System.currentTimeMillis())
        }
        return removed
    }

    /**
     * 调整待办项上下顺序：重新规范化所有待办的连续 position 并交换目标与相邻项，
     * 避免历史数据存在重复或跳号 position 时交换失效。
     */
    suspend fun moveTodo(noteId: Long, todoId: Long, moveUp: Boolean): Boolean {
        val ordered = dao.getTodosForNote(noteId).toMutableList()
        val index = ordered.indexOfFirst { it.id == todoId }
        if (index < 0) return false
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in ordered.indices) return false

        val moved = ordered.removeAt(index)
        ordered.add(targetIndex, moved)

        val now = System.currentTimeMillis()
        val reindexed = ordered.mapIndexed { pos, item ->
            if (item.position != pos) item.copy(position = pos, updatedAt = now) else item
        }
        dao.updateTodos(reindexed)
        dao.touchNote(noteId, now)
        return true
    }

    /**
     * 复制一条完整备忘录（包含标题、正文、待办清单、标签及独立拷贝的图片副本），
     * 副本默认取消置顶、不归档、不继承旧提醒，适合将常用模板一键复用。
     */
    suspend fun duplicateNote(noteId: Long): Long? {
        val source = dao.getNoteWithTodos(noteId) ?: return null
        val now = System.currentTimeMillis()
        val newTitle = if (source.note.title.isBlank()) {
            ""
        } else {
            "${source.note.title.trim()}（副本）"
        }
        val newNoteId = dao.insertNote(
            NoteEntity(
                title = newTitle,
                body = source.note.body,
                isPinned = false,
                isArchived = false,
                deletedAt = null,
                createdAt = now,
                updatedAt = now,
                reminderAt = null,
                reminderDone = false,
            ),
        )

        source.todos.sortedBy { it.position }.forEachIndexed { index, todo ->
            dao.insertTodo(
                TodoItemEntity(
                    noteId = newNoteId,
                    text = todo.text,
                    isDone = todo.isDone,
                    position = index,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }

        if (source.tags.isNotEmpty()) {
            dao.replaceTagsForNote(newNoteId, source.tags.map { it.id }.distinct())
        }

        source.images.sortedBy { it.position }.forEachIndexed { index, image ->
            val copiedUri = runCatching {
                imageStorage.duplicateForNote(newNoteId, image.uri)
            }.getOrNull()
            if (copiedUri != null) {
                dao.insertImage(
                    NoteImageEntity(
                        noteId = newNoteId,
                        uri = copiedUri,
                        position = index,
                        createdAt = now,
                    ),
                )
            }
        }

        return newNoteId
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

    suspend fun createTag(name: String, icon: String = TagEntity.DEFAULT_ICON): Long {
        val now = System.currentTimeMillis()
        return dao.insertTag(
            TagEntity(
                name = name.trim(),
                icon = icon.trim(),
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    suspend fun updateTag(tag: TagEntity, name: String, icon: String = TagEntity.DEFAULT_ICON) {
        dao.updateTag(
            tag.copy(
                name = name.trim(),
                icon = icon.trim(),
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
