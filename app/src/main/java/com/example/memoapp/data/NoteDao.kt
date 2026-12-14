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
                (:filterType = 6 AND deletedAt IS NOT NULL)
                OR (:filterType = 4 AND deletedAt IS NULL AND isArchived = 1)
                OR (:filterType != 4 AND :filterType != 6 AND deletedAt IS NULL AND isArchived = 0)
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
                OR :filterType = 6
                OR (
                    :filterType = 5
                    AND EXISTS (
                        SELECT 1 FROM note_tags
                        WHERE note_tags.noteId = notes.id
                            AND note_tags.tagId = :tagId
                    )
                )
            )
        ORDER BY isPinned DESC, COALESCE(deletedAt, updatedAt) DESC
        """
    )
    fun observeNotes(query: String, filterType: Int, tagId: Long?): Flow<List<NoteWithTags>>

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :noteId")
    fun observeNoteWithTodos(noteId: Long): Flow<NoteWithTodos?>

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :noteId")
    suspend fun getNoteWithTodos(noteId: Long): NoteWithTodos?

    @Transaction
    @Query("SELECT * FROM notes ORDER BY createdAt ASC, id ASC")
    suspend fun getAllNotesWithTodos(): List<NoteWithTodos>

    @Query("SELECT * FROM tags ORDER BY createdAt ASC, id ASC")
    suspend fun getAllTags(): List<TagEntity>

    @Query(
        """
        SELECT
            COALESCE(SUM(CASE WHEN deletedAt IS NULL AND isArchived = 0 THEN 1 ELSE 0 END), 0) AS allCount,
            COALESCE(SUM(CASE WHEN deletedAt IS NULL AND isArchived = 0 AND isPinned = 1 THEN 1 ELSE 0 END), 0) AS pinnedCount,
            COALESCE(SUM(CASE WHEN deletedAt IS NULL AND isArchived = 0 AND reminderAt IS NOT NULL THEN 1 ELSE 0 END), 0) AS remindersCount,
            COALESCE(
                SUM(
                    CASE WHEN deletedAt IS NULL AND isArchived = 0 AND NOT EXISTS (
                        SELECT 1 FROM note_tags WHERE note_tags.noteId = notes.id
                    ) THEN 1 ELSE 0 END
                ),
                0
            ) AS untaggedCount,
            COALESCE(SUM(CASE WHEN deletedAt IS NULL AND isArchived = 1 THEN 1 ELSE 0 END), 0) AS archivedCount,
            COALESCE(SUM(CASE WHEN deletedAt IS NOT NULL THEN 1 ELSE 0 END), 0) AS trashCount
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
        LEFT JOIN notes ON note_tags.noteId = notes.id AND notes.isArchived = 0 AND notes.deletedAt IS NULL
        GROUP BY tags.id
        ORDER BY tags.updatedAt DESC
        """
    )
    fun observeTagsWithCount(): Flow<List<TagWithCount>>

    @Query("SELECT * FROM notes WHERE id = :noteId")
    suspend fun getNote(noteId: Long): NoteEntity?

    @Insert
    suspend fun insertNote(note: NoteEntity): Long

    @Update
    suspend fun updateNoteEntity(note: NoteEntity)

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

    @Transaction
    suspend fun updatePinnedBatch(noteIds: List<Long>, isPinned: Boolean, updatedAt: Long) {
        if (noteIds.isEmpty()) return
        noteIds.distinct().forEach { noteId ->
            updatePinned(noteId = noteId, isPinned = isPinned, updatedAt = updatedAt)
        }
    }

    @Query("UPDATE notes SET isArchived = :isArchived, updatedAt = :updatedAt WHERE id = :noteId")
    suspend fun updateArchived(noteId: Long, isArchived: Boolean, updatedAt: Long)

    @Transaction
    suspend fun updateArchivedBatch(noteIds: List<Long>, isArchived: Boolean, updatedAt: Long) {
        if (noteIds.isEmpty()) return
        noteIds.distinct().forEach { noteId ->
            updateArchived(noteId = noteId, isArchived = isArchived, updatedAt = updatedAt)
        }
    }

    @Query(
        """
        UPDATE notes
        SET deletedAt = :deletedAt,
            isPinned = 0,
            reminderAt = NULL,
            reminderDone = 0,
            reminderRepeat = 'NONE',
            updatedAt = :updatedAt
        WHERE id = :noteId
        """
    )
    suspend fun moveToTrash(noteId: Long, deletedAt: Long, updatedAt: Long)

    @Transaction
    suspend fun moveToTrashBatch(noteIds: List<Long>, deletedAt: Long, updatedAt: Long) {
        if (noteIds.isEmpty()) return
        noteIds.distinct().forEach { noteId ->
            moveToTrash(noteId = noteId, deletedAt = deletedAt, updatedAt = updatedAt)
        }
    }

    @Query("UPDATE notes SET deletedAt = NULL, updatedAt = :updatedAt WHERE id = :noteId")
    suspend fun restoreFromTrash(noteId: Long, updatedAt: Long)

    @Transaction
    suspend fun restoreFromTrashBatch(noteIds: List<Long>, updatedAt: Long) {
        if (noteIds.isEmpty()) return
        noteIds.distinct().forEach { noteId ->
            restoreFromTrash(noteId = noteId, updatedAt = updatedAt)
        }
    }

    @Transaction
    suspend fun deleteNotesByIds(noteIds: List<Long>) {
        if (noteIds.isEmpty()) return
        noteIds.distinct().forEach { noteId ->
            getNote(noteId)?.let { deleteNote(it) }
        }
    }

    @Query("SELECT id FROM notes WHERE deletedAt IS NOT NULL")
    suspend fun getTrashedNoteIds(): List<Long>

    @Query("DELETE FROM notes WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedNotes()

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

    @Query(
        """
        UPDATE notes
        SET reminderAt = :reminderAt,
            reminderDone = :reminderDone,
            reminderRepeat = :reminderRepeat,
            updatedAt = :updatedAt
        WHERE id = :noteId
        """
    )
    suspend fun updateReminderWithRepeat(
        noteId: Long,
        reminderAt: Long?,
        reminderDone: Boolean,
        reminderRepeat: String,
        updatedAt: Long,
    )

    @Query("UPDATE notes SET reminderDone = :done WHERE id = :noteId")
    suspend fun updateReminderDone(noteId: Long, done: Boolean)

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isArchived = 0 AND reminderAt IS NOT NULL AND reminderDone = 0")
    suspend fun getPendingReminderNotes(): List<NoteEntity>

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

    @Query("DELETE FROM todo_items WHERE noteId = :noteId")
    suspend fun deleteTodosForNote(noteId: Long)

    @Query("DELETE FROM todo_items WHERE noteId = :noteId AND isDone = 1")
    suspend fun deleteCompletedTodos(noteId: Long): Int

    @Query("UPDATE todo_items SET isDone = :isDone, updatedAt = :updatedAt WHERE noteId = :noteId")
    suspend fun setAllTodosDone(noteId: Long, isDone: Boolean, updatedAt: Long): Int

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

    @Transaction
    suspend fun addTagToNotes(noteIds: List<Long>, tagId: Long) {
        noteIds.forEach { noteId ->
            insertNoteTag(NoteTagCrossRef(noteId = noteId, tagId = tagId))
        }
    }

    @Transaction
    suspend fun runInTransaction(block: suspend () -> Unit) {
        block()
    }
}
