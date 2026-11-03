package com.example.memoapp.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Transaction
    @Query(
        """
        SELECT * FROM notes
        WHERE (
                (:filterType = 4 AND isArchived = 1)
                OR (:filterType != 4 AND isArchived = 0)
            )
            AND (
                :query = ''
                OR title LIKE '%' || :query || '%'
                OR body LIKE '%' || :query || '%'
            )
            AND (
                :filterType = 0
                OR (:filterType = 1 AND isPinned = 1)
                OR (:filterType = 2 AND reminderAt IS NOT NULL)
                OR (
                    :filterType = 3
                    AND NOT EXISTS (
                        SELECT 1 FROM note_tags
                        WHERE note_tags.noteId = notes.id
                    )
                )
                OR :filterType = 4
                OR (
                    :filterType = 5
                    AND EXISTS (
                        SELECT 1 FROM note_tags
                        WHERE note_tags.noteId = notes.id
                            AND note_tags.tagId = :tagId
                    )
                )
            )
        ORDER BY isPinned DESC, updatedAt DESC
        """
    )
    fun observeNotes(query: String, filterType: Int, tagId: Long?): Flow<List<NoteWithTags>>

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :noteId")
    fun observeNoteWithTodos(noteId: Long): Flow<NoteWithTodos?>

    @Query("SELECT * FROM notes WHERE id = :noteId")
    suspend fun getNote(noteId: Long): NoteEntity?

    @Insert
    suspend fun insertNote(note: NoteEntity): Long

    @Delete
    suspend fun deleteNote(note: NoteEntity)

    @Query(
        """
        UPDATE notes
        SET title = :title,
            body = :body,
            updatedAt = :updatedAt
        WHERE id = :noteId
        """
    )
    suspend fun updateNoteContent(noteId: Long, title: String, body: String, updatedAt: Long)

    @Query("UPDATE notes SET isPinned = :isPinned, updatedAt = :updatedAt WHERE id = :noteId")
    suspend fun updatePinned(noteId: Long, isPinned: Boolean, updatedAt: Long)

    @Query("UPDATE notes SET isArchived = :isArchived, updatedAt = :updatedAt WHERE id = :noteId")
    suspend fun updateArchived(noteId: Long, isArchived: Boolean, updatedAt: Long)

    @Query("UPDATE notes SET updatedAt = :updatedAt WHERE id = :noteId")
    suspend fun touchNote(noteId: Long, updatedAt: Long)

    @Query(
        """
        UPDATE notes
        SET reminderAt = :reminderAt,
            reminderDone = :reminderDone,
            updatedAt = :updatedAt
        WHERE id = :noteId
        """
    )
    suspend fun updateReminder(
        noteId: Long,
        reminderAt: Long?,
        reminderDone: Boolean,
        updatedAt: Long,
    )

    @Query("UPDATE notes SET reminderDone = :done WHERE id = :noteId")
    suspend fun updateReminderDone(noteId: Long, done: Boolean)

    @Query("SELECT COALESCE(MAX(position), -1) FROM todo_items WHERE noteId = :noteId")
    suspend fun maxTodoPosition(noteId: Long): Int

    @Insert
    suspend fun insertTodo(todo: TodoItemEntity): Long

    @Update
    suspend fun updateTodo(todo: TodoItemEntity)

    @Delete
    suspend fun deleteTodo(todo: TodoItemEntity)

    @Query("SELECT COALESCE(MAX(position), -1) FROM note_images WHERE noteId = :noteId")
    suspend fun maxImagePosition(noteId: Long): Int

    @Insert
    suspend fun insertImage(image: NoteImageEntity): Long

    @Delete
    suspend fun deleteImage(image: NoteImageEntity)

    @Query("SELECT * FROM tags ORDER BY updatedAt DESC")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags WHERE id = :tagId")
    suspend fun getTag(tagId: Long): TagEntity?

    @Insert
    suspend fun insertTag(tag: TagEntity): Long

    @Update
    suspend fun updateTag(tag: TagEntity)

    @Delete
    suspend fun deleteTag(tag: TagEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNoteTag(crossRef: NoteTagCrossRef)

    @Query("DELETE FROM note_tags WHERE noteId = :noteId")
    suspend fun deleteTagsForNote(noteId: Long)

    @Transaction
    suspend fun replaceTagsForNote(noteId: Long, tagIds: List<Long>) {
        deleteTagsForNote(noteId)
        tagIds.distinct().forEach { tagId ->
            if (getTag(tagId) != null) {
                insertNoteTag(NoteTagCrossRef(noteId = noteId, tagId = tagId))
            }
        }
    }

    @Query("UPDATE todo_items SET text = :text, updatedAt = :updatedAt WHERE id = :todoId")
    suspend fun updateTodoText(todoId: Long, text: String, updatedAt: Long)

    @Query("UPDATE todo_items SET isDone = :done, updatedAt = :updatedAt WHERE id = :todoId")
    suspend fun updateTodoDone(todoId: Long, done: Boolean, updatedAt: Long)

    @Query("SELECT * FROM todo_items WHERE noteId = :noteId ORDER BY position")
    suspend fun getTodosForNote(noteId: Long): List<TodoItemEntity>

    @Query("SELECT * FROM tags WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findTagByName(name: String): TagEntity?

    @Transaction
    suspend fun insertTodoAtEnd(noteId: Long, text: String = "") {
        val now = System.currentTimeMillis()
        insertTodo(TodoItemEntity(
            noteId = noteId,
            text = text,
            position = maxTodoPosition(noteId) + 1,
            createdAt = now,
            updatedAt = now,
        ))
        touchNote(noteId, now)
    }

    @Transaction
    suspend fun applyAssistantChanges(
        noteId: Long,
        expectedTitle: String,
        expectedBody: String,
        replacementTitle: String?,
        replacementBody: String?,
        todoTexts: List<String>,
        tagNames: List<String>,
    ): Boolean {
        val current = getNote(noteId) ?: return false
        if (current.title != expectedTitle || current.body != expectedBody) return false
        val now = System.currentTimeMillis()
        if (replacementTitle != null && replacementBody != null) {
            updateNoteContent(noteId, replacementTitle, replacementBody, now)
        }
        val existingTodos = getTodosForNote(noteId).map { it.text.trim() }.toSet()
        todoTexts.map { it.trim() }.filter { it.isNotEmpty() && it !in existingTodos }
            .distinct().forEach { insertTodoAtEnd(noteId, it) }
        tagNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { name ->
            val tagId = findTagByName(name)?.id ?: insertTag(TagEntity(
                name = name,
                icon = TagEntity.DEFAULT_ICON,
                createdAt = now,
                updatedAt = now,
            ))
            insertNoteTag(NoteTagCrossRef(noteId = noteId, tagId = tagId))
        }
        touchNote(noteId, System.currentTimeMillis())
        return true
    }
}
