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

    @Test
    fun batchOperationsUpdateNotesCleanImagesAndCancelReminders() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        val storage = RecordingImageStorage()
        val repository = MemoRepository(dao, scheduler, storage)

        val n1 = repository.createNote()
        val n2 = repository.createNote()
        val n3 = repository.createNote()
        repository.setReminder(n1, System.currentTimeMillis() + 3_600_000L)
        repository.addImage(n1, "file:///app/note_images/b1.image")
        repository.addImage(n2, "file:///app/note_images/b2.image")

        assertEquals(2, repository.setPinnedBatch(listOf(n1, n2, n1), true))
        assertTrue(requireNotNull(dao.getNote(n1)).isPinned)
        assertTrue(requireNotNull(dao.getNote(n2)).isPinned)
        assertFalse(requireNotNull(dao.getNote(n3)).isPinned)

        assertEquals(2, repository.setArchivedBatch(listOf(n1, n2), true))
        assertTrue(requireNotNull(dao.getNote(n1)).isArchived)
        assertTrue(requireNotNull(dao.getNote(n2)).isArchived)

        assertEquals(2, repository.moveNotesToTrash(listOf(n1, n2)))
        assertTrue(requireNotNull(dao.getNote(n1)).isTrashed)
        assertFalse(requireNotNull(dao.getNote(n1)).isPinned)
        assertNull(requireNotNull(dao.getNote(n1)).reminderAt)
        assertTrue(scheduler.canceled.containsAll(listOf(n1, n2)))

        assertEquals(1, repository.restoreNotesFromTrash(listOf(n2)))
        assertFalse(requireNotNull(dao.getNote(n2)).isTrashed)

        assertEquals(2, repository.deleteNotesPermanently(listOf(n1, n2)))
        assertNull(dao.getNote(n1))
        assertNull(dao.getNote(n2))
        assertNotNull(dao.getNote(n3))
        assertEquals(
            listOf("file:///app/note_images/b1.image", "file:///app/note_images/b2.image"),
            storage.deletedFiles,
        )
    }

    @Test
    fun setAllTodosDoneTogglesEveryItemInNote() = runTest {
        val dao = FakeNoteDao()
        val repository = MemoRepository(dao, RecordingScheduler(), RecordingImageStorage())

        val noteId = repository.createNote()
        repository.addTodo(noteId)
        repository.addTodo(noteId)
        assertEquals(2, repository.setAllTodosDone(noteId, true))
        assertTrue(dao.getTodosForNote(noteId).all { it.isDone })

        assertEquals(2, repository.setAllTodosDone(noteId, false))
        assertTrue(dao.getTodosForNote(noteId).none { it.isDone })
    }

    @Test
    fun exportAndImportBackupJsonMergesTagsSkipsDuplicatesAndReschedulesFutureReminders() = runTest {
        val sourceDao = FakeNoteDao()
        val sourceRepo = MemoRepository(sourceDao, RecordingScheduler(), RecordingImageStorage())
        val now = 1_760_000_000_000L
        val futureReminder = now + 7_200_000L
        val pastReminder = now - 60_000L

        val tagId = sourceRepo.createTag("工作")
        val n1 = sourceRepo.createNote()
        sourceRepo.updateNoteContent(n1, "会议纪要", "重点事项")
        sourceRepo.setPinned(n1, true)
        sourceRepo.replaceTagsForNote(n1, listOf(tagId))
        sourceRepo.addTodo(n1)
        val t1 = sourceDao.getTodosForNote(n1).single()
        sourceRepo.updateTodo(t1, text = "整理纪要", isDone = true)
        sourceRepo.setReminder(n1, futureReminder)

        val n2 = sourceRepo.createNote()
        sourceRepo.updateNoteContent(n2, "已过期提醒", "无需调度")
        sourceRepo.setReminder(n2, pastReminder)

        val n3 = sourceRepo.createNote()
        sourceRepo.updateNoteContent(n3, "回收站笔记", "保留软删除状态")
        sourceRepo.moveNoteToTrash(n3)

        val exportedJson = sourceRepo.exportBackupJson(exportedAt = now)

        val targetDao = FakeNoteDao()
        val targetScheduler = RecordingScheduler()
        val targetRepo = MemoRepository(targetDao, targetScheduler, RecordingImageStorage())
        // 预先存在同名大小写不同的标签，验证自动合并而非重复创建
        targetRepo.createTag("工作")

        val firstImport = targetRepo.importBackupJson(exportedJson, now = now)
        assertEquals(3, firstImport.importedNotes)
        assertEquals(0, firstImport.skippedDuplicates)
        assertEquals(0, firstImport.createdTags)

        // 仅 n1 的未来有效提醒被重新调度
        assertEquals(1, targetScheduler.scheduled.size)
        assertEquals("会议纪要", targetScheduler.scheduled.single().title)
        assertEquals(futureReminder, targetScheduler.scheduled.single().reminderAt)

        // 再次导入同一份备份，应全部去重跳过
        val secondImport = targetRepo.importBackupJson(exportedJson, now = now)
        assertEquals(0, secondImport.importedNotes)
        assertEquals(3, secondImport.skippedDuplicates)
    }

    @Test
    fun addTagToNotesBatchAndCreateNoteWithContentWorkAsExpected() = runTest {
        val dao = FakeNoteDao()
        val repository = MemoRepository(dao, RecordingScheduler(), RecordingImageStorage())

        val n1 = repository.createNoteWithContent("  分享标题  ", "分享正文内容")
        val n2 = repository.createNoteWithContent("", "第二篇")
        val tagId = repository.createTag("收藏")

        assertEquals("分享标题", requireNotNull(dao.getNote(n1)).title)
        assertEquals(2, repository.addTagToNotesBatch(listOf(n1, n2, n1), tagId))
        // 重复调用应幂等不报错
        assertEquals(2, repository.addTagToNotesBatch(listOf(n1, n2), tagId))

        assertEquals(listOf("收藏"), requireNotNull(dao.getNoteWithTodos(n1)).tags.map { it.name })
        assertEquals(listOf("收藏"), requireNotNull(dao.getNoteWithTodos(n2)).tags.map { it.name })
    }
}
