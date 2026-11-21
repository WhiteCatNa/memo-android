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
                OR title LIKE '%' || :query || '%' ESCAPE '\'
                OR body LIKE '%' || :query || '%' ESCAPE '\'
                OR EXISTS (
                    SELECT 1 FROM todo_items
                    WHERE todo_items.noteId = notes.id
                        AND todo_items.text LIKE '%' || :query || '%' ESCAPE '\'
                )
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

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :noteId")
    suspend fun getNoteWithTodos(noteId: Long): NoteWithTodos?

    @Query(
        """
        SELECT
            COALESCE(SUM(CASE WHEN isArchived = 0 THEN 1 ELSE 0 END), 0) AS allCount,
            COALESCE(SUM(CASE WHEN isArchived = 0 AND isPinned = 1 THEN 1 ELSE 0 END), 0) AS pinnedCount,
            COALESCE(SUM(CASE WHEN isArchived = 0 AND reminderAt IS NOT NULL THEN 1 ELSE 0 END), 0) AS remindersCount,
            COALESCE(
                SUM(
                    CASE WHEN isArchived = 0 AND NOT EXISTS (
                        SELECT 1 FROM note_tags WHERE note_tags.noteId = notes.id
                    ) THEN 1 ELSE 0 END
                ),
                0
            ) AS untaggedCount,
            COALESCE(SUM(CASE WHEN isArchived = 1 THEN 1 ELSE 0 END), 0) AS archivedCount
        FROM notes
        """
    )
    fun observeNoteCounts(): Flow<NoteCounts>

    @Query(
        """
        SELECT
            tags.*,
            COUNT(notes.id) AS noteCount
        FROM tags
        LEFT JOIN note_tags ON tags.id = note_tags.tagId
        LEFT JOIN notes ON note_tags.noteId = notes.id AND notes.isArchived = 0
        GROUP BY tags.id
        ORDER BY tags.updatedAt DESC
        """
    )
    fun observeTagsWithCount(): Flow<List<TagWithCount>>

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

    @Query("SELECT * FROM todo_items WHERE noteId = :noteId ORDER BY position ASC, id ASC")
    suspend fun getTodosForNote(noteId: Long): List<TodoItemEntity>

    @Insert
    suspend fun insertTodo(todo: TodoItemEntity): Long

    @Update
    suspend fun updateTodo(todo: TodoItemEntity)

    @Update
    suspend fun updateTodos(todos: List<TodoItemEntity>)

    @Delete
    suspend fun deleteTodo(todo: TodoItemEntity)

    @Query("DELETE FROM todo_items WHERE noteId = :noteId AND isDone = 1")
    suspend fun deleteCompletedTodos(noteId: Long): Int

    @Query("SELECT COALESCE(MAX(position), -1) FROM note_images WHERE noteId = :noteId")
    suspend fun maxImagePosition(noteId: Long): Int

    @Query("SELECT * FROM note_images WHERE noteId = :noteId ORDER BY position ASC")
    suspend fun getImagesForNote(noteId: Long): List<NoteImageEntity>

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
        tagIds.forEach { tagId ->
            insertNoteTag(NoteTagCrossRef(noteId = noteId, tagId = tagId))
        }
    }
}
