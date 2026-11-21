package com.example.memoapp

import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteImageStorage
import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoRepositoryTest {
    private class RecordingScheduler : ReminderScheduler {
        val scheduled = mutableListOf<NoteEntity>()
        val canceled = mutableListOf<Long>()
        override fun schedule(note: NoteEntity) {
            scheduled += note
        }

        override fun cancel(noteId: Long) {
            canceled += noteId
        }
    }

    private class RecordingImageStorage : NoteImageStorage {
        val deletedFiles = mutableListOf<String>()
        val duplicatedFiles = mutableListOf<Pair<Long, String>>()
        override suspend fun copyFromUri(noteId: Long, sourceUri: String): String =
            "file:///app/note_images/copied_$noteId.image"

        override suspend fun duplicateForNote(noteId: Long, sourceUri: String): String {
            duplicatedFiles += noteId to sourceUri
            return "file:///app/note_images/duplicated_$noteId.image"
        }

        override suspend fun deleteFile(uriString: String) {
            deletedFiles += uriString
        }

        override suspend fun deleteFiles(uriStrings: List<String>) {
            deletedFiles += uriStrings
        }
    }

    @Test
    fun escapeLikeQueryEscapesWildcardsAndTrimsWhitespace() {
        assertEquals("", MemoRepository.escapeLikeQuery("   "))
        assertEquals("100\\%", MemoRepository.escapeLikeQuery(" 100% "))
        assertEquals("a\\_b\\\\c", MemoRepository.escapeLikeQuery("a_b\\c"))
    }

    @Test
    fun deleteNoteRemovesAssociatedLocalImagesAndCancelsReminder() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        val storage = RecordingImageStorage()
        val repository = MemoRepository(dao, scheduler, storage)

        val noteId = repository.createNote()
        repository.addImage(noteId, "file:///app/note_images/a.image")
        repository.addImage(noteId, "file:///app/note_images/b.image")

        repository.deleteNote(noteId)

        assertNull(dao.getNote(noteId))
        assertEquals(listOf(noteId), scheduler.canceled)
        assertEquals(
            listOf("file:///app/note_images/a.image", "file:///app/note_images/b.image"),
            storage.deletedFiles,
        )
    }

    @Test
    fun moveToTrashRestoreAndEmptyTrashManageLifecycleAndImages() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        val storage = RecordingImageStorage()
        val repository = MemoRepository(dao, scheduler, storage)

        val noteA = repository.createNote()
        repository.updateNoteContent(noteA, "待恢复笔记", "正文 A")
        repository.setPinned(noteA, true)
        repository.setReminder(noteA, System.currentTimeMillis() + 3_600_000L)
        repository.addImage(noteA, "file:///app/note_images/keep.image")

        val noteB = repository.createNote()
        repository.updateNoteContent(noteB, "待清空笔记", "正文 B")
        repository.addImage(noteB, "file:///app/note_images/purge.image")

        // 移入回收站：取消置顶与提醒，保留图片文件，排除在全部列表之外
        repository.moveNoteToTrash(noteA)
        val trashedA = requireNotNull(dao.getNote(noteA))
        assertTrue(trashedA.isTrashed)
        assertFalse(trashedA.isPinned)
        assertNull(trashedA.reminderAt)
        assertTrue(scheduler.canceled.contains(noteA))
        assertTrue(storage.deletedFiles.isEmpty())

        assertEquals(listOf(noteB), repository.observeNotes("", NoteFilter.All).first().map { it.note.id })
        assertEquals(listOf(noteA), repository.observeNotes("", NoteFilter.Trash).first().map { it.note.id })
        assertEquals(1, repository.observeNoteCounts().first().trashCount)

        // 恢复笔记 A
        repository.restoreNoteFromTrash(noteA)
        assertFalse(requireNotNull(dao.getNote(noteA)).isTrashed)
        assertEquals(0, repository.observeNoteCounts().first().trashCount)

        // 将笔记 B 移入回收站后一键清空，验证磁盘图片同步删除
        repository.moveNoteToTrash(noteB)
        val emptiedCount = repository.emptyTrash()
        assertEquals(1, emptiedCount)
        assertNull(dao.getNote(noteB))
        assertNotNull(dao.getNote(noteA))
        assertEquals(listOf("file:///app/note_images/purge.image"), storage.deletedFiles)
    }

    @Test
    fun deleteImageDeletesBothRecordAndLocalFile() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        val storage = RecordingImageStorage()
        val repository = MemoRepository(dao, scheduler, storage)

        val noteId = repository.createNote()
        repository.addImage(noteId, "file:///app/note_images/single.image")
        val image = dao.getImagesForNote(noteId).single()

        repository.deleteImage(image)

        assertTrue(dao.getImagesForNote(noteId).isEmpty())
        assertEquals(listOf("file:///app/note_images/single.image"), storage.deletedFiles)
    }

    @Test
    fun deleteIfBlankDraftDeletesEmptyNoteAndKeepsPopulatedNotes() = runTest {
        val dao = FakeNoteDao()
        val repository = MemoRepository(dao, RecordingScheduler(), RecordingImageStorage())

        val emptyId = repository.createNote()
        assertTrue(repository.deleteIfBlankDraft(emptyId))
        assertNull(dao.getNote(emptyId))

        val withTitleId = repository.createNote()
        repository.updateNoteContent(withTitleId, "有标题", "")
        assertFalse(repository.deleteIfBlankDraft(withTitleId))

        val withImageId = repository.createNote()
        repository.addImage(withImageId, "file:///app/note_images/img.image")
        assertFalse(repository.deleteIfBlankDraft(withImageId))

        val withTodoId = repository.createNote()
        repository.addTodo(withTodoId)
        assertFalse(repository.deleteIfBlankDraft(withTodoId))
    }

    @Test
    fun setReminderSchedulesOrCancelsAccordingly() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        val repository = MemoRepository(dao, scheduler, RecordingImageStorage())

        val noteId = repository.createNote()
        val future = System.currentTimeMillis() + 3_600_000L
        repository.setReminder(noteId, future)

        assertEquals(1, scheduler.scheduled.size)
        assertEquals(future, scheduler.scheduled.single().reminderAt)

        repository.setReminder(noteId, null)
        assertEquals(listOf(noteId), scheduler.canceled)
    }

    @Test
    fun searchMatchesTodoContentAndCountsAreAccurate() = runTest {
        val dao = FakeNoteDao()
        val repository = MemoRepository(dao, RecordingScheduler(), RecordingImageStorage())

        val noteId = repository.createNote()
        repository.updateNoteContent(noteId, "周末安排", "待规划")
        repository.addTodo(noteId)
        val todo = requireNotNull(dao.getNoteWithTodos(noteId)).todos.single()
        repository.updateTodo(todo, text = "买咖啡豆")

        val matched = repository.observeNotes("咖啡豆", NoteFilter.All).first()
        assertEquals(listOf(noteId), matched.map { it.note.id })

        val counts = repository.observeNoteCounts().first()
        assertEquals(1, counts.allCount)
        assertEquals(1, counts.untaggedCount)
    }
}
