package com.example.memoapp

import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteDao
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteImageStorage
import com.example.memoapp.data.NoteTagCrossRef
import com.example.memoapp.data.NoteTemplate
import com.example.memoapp.data.ReminderRepeatRule
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.CancellationException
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

    @Test
    fun archivingNoteCancelsReminderAndUnarchivingReschedulesFutureOrRepeatingReminder() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        var dataChanges = 0
        val repository = MemoRepository(
            dao = dao,
            reminderScheduler = scheduler,
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChanges++ },
        )

        val futureNoteId = repository.createNoteWithContent("未来提醒", "正文")
        val futureAt = System.currentTimeMillis() + 3_600_000L
        repository.setReminder(futureNoteId, futureAt)
        assertEquals(1, scheduler.scheduled.size)

        // 归档应立即取消提醒调度，防止后台泄漏
        repository.setArchived(futureNoteId, true)
        assertTrue(scheduler.canceled.contains(futureNoteId))

        // 取消归档后应重新调度未来提醒
        repository.setArchived(futureNoteId, false)
        assertEquals(2, scheduler.scheduled.size)

        // 已归档笔记上有已过期的每日重复提醒，取消归档时应自动推进到未来并重排
        val repeatNoteId = repository.createNoteWithContent("每日提醒", "正文")
        val pastAt = System.currentTimeMillis() - 86_400_000L
        dao.updateReminderWithRepeat(
            noteId = repeatNoteId,
            reminderAt = pastAt,
            reminderDone = false,
            reminderRepeat = com.example.memoapp.data.ReminderRepeatRule.DAILY.name,
            updatedAt = pastAt,
        )
        repository.setArchived(repeatNoteId, true)
        scheduler.scheduled.clear()

        repository.setArchived(repeatNoteId, false)
        assertEquals(1, scheduler.scheduled.size)
        assertTrue(scheduler.scheduled.single().reminderAt!! > System.currentTimeMillis())
        assertTrue(dataChanges > 0)
    }

    @Test
    fun moveToTrashSingleAndBatchClearReminderRepeatRule() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        val repository = MemoRepository(dao, scheduler, RecordingImageStorage())
        val future = System.currentTimeMillis() + 3_600_000L

        val n1 = repository.createNoteWithContent("每日例会", "正文 1")
        val n2 = repository.createNoteWithContent("每周复盘", "正文 2")
        val n3 = repository.createNoteWithContent("工作日打卡", "正文 3")
        repository.setReminder(n1, future, ReminderRepeatRule.DAILY)
        repository.setReminder(n2, future, ReminderRepeatRule.WEEKLY)
        repository.setReminder(n3, future, ReminderRepeatRule.WEEKDAYS)

        repository.moveNoteToTrash(n1)
        val trashed1 = requireNotNull(dao.getNote(n1))
        assertTrue(trashed1.isTrashed)
        assertNull(trashed1.reminderAt)
        assertEquals(ReminderRepeatRule.NONE.name, trashed1.reminderRepeat)
        assertEquals(ReminderRepeatRule.NONE, trashed1.repeatRule)

        assertEquals(2, repository.moveNotesToTrash(listOf(n2, n3)))
        listOf(n2, n3).forEach { id ->
            val trashed = requireNotNull(dao.getNote(id))
            assertTrue(trashed.isTrashed)
            assertNull(trashed.reminderAt)
            assertEquals(ReminderRepeatRule.NONE.name, trashed.reminderRepeat)
            assertEquals(ReminderRepeatRule.NONE, trashed.repeatRule)
        }

        // 恢复后不应残留旧的重复提醒规则
        repository.restoreNoteFromTrash(n1)
        val restored1 = requireNotNull(dao.getNote(n1))
        assertFalse(restored1.isTrashed)
        assertEquals(ReminderRepeatRule.NONE, restored1.repeatRule)
    }

    @Test
    fun importAndAddImageCleansUpCopiedFileWhenDbInsertFails() = runTest {
        val baseDao = FakeNoteDao()
        val failingDao = object : NoteDao by baseDao {
            override suspend fun insertImage(image: NoteImageEntity): Long {
                throw IllegalStateException("模拟数据库插入图片记录失败")
            }
        }
        val storage = RecordingImageStorage()
        var txCount = 0
        val repository = MemoRepository(
            dao = failingDao,
            reminderScheduler = RecordingScheduler(),
            imageStorage = storage,
            transactionRunner = { block ->
                txCount++
                block()
            },
        )

        val noteId = repository.createNoteWithContent("导入图片测试", "正文")
        var caught: IllegalStateException? = null
        try {
            repository.importAndAddImage(noteId, "content://media/external/images/1")
        } catch (e: IllegalStateException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals(1, txCount)
        assertEquals(
            listOf("file:///app/note_images/copied_$noteId.image"),
            storage.deletedFiles,
        )
        assertTrue(baseDao.getImagesForNote(noteId).isEmpty())
    }

    @Test
    fun duplicateNoteUsesTransactionRunnerAndRollsBackCopiedImagesOnFailure() = runTest {
        val baseDao = FakeNoteDao()
        var insertImageAttempts = 0
        var shouldFailSecondDuplicateImage = false
        val failingDao = object : NoteDao by baseDao {
            override suspend fun insertImage(image: NoteImageEntity): Long {
                if (shouldFailSecondDuplicateImage) {
                    insertImageAttempts++
                    if (insertImageAttempts == 2) {
                        throw IllegalStateException("模拟复制第二张图片入库失败")
                    }
                }
                return baseDao.insertImage(image)
            }
        }

        val uniqueStorage = object : NoteImageStorage {
            private var seq = 0
            val copied = mutableListOf<String>()
            val deleted = mutableListOf<String>()
            override suspend fun copyFromUri(noteId: Long, sourceUri: String): String = sourceUri
            override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String {
                val next = "file:///app/note_images/dup_${targetNoteId}_${++seq}.image"
                copied += next
                return next
            }
            override suspend fun deleteFile(uriString: String) {
                deleted += uriString
            }
            override suspend fun deleteFiles(uriStrings: List<String>) {
                deleted += uriStrings
            }
        }

        var transactionCount = 0
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = failingDao,
            reminderScheduler = RecordingScheduler(),
            imageStorage = uniqueStorage,
            onDataChanged = { dataChangedCount++ },
            transactionRunner = { block ->
                transactionCount++
                block()
            },
        )

        val sourceId = repository.createNoteWithContent("模板笔记", "正文内容")
        repository.addImage(sourceId, "file:///app/note_images/src_1.image")
        repository.addImage(sourceId, "file:///app/note_images/src_2.image")
        dataChangedCount = 0

        // 正常复制走事务并触发刷新
        val okCopyId = repository.duplicateNote(sourceId)
        assertNotNull(okCopyId)
        assertEquals(1, transactionCount)
        assertEquals(1, dataChangedCount)
        assertEquals(2, baseDao.getImagesForNote(okCopyId!!).size)
        assertTrue(uniqueStorage.deleted.isEmpty())

        // 失败路径：第二张图片入库失败时，已复制的新图片全部回滚删除，源图片不受影响
        uniqueStorage.copied.clear()
        shouldFailSecondDuplicateImage = true
        dataChangedCount = 0
        var caught: IllegalStateException? = null
        try {
            repository.duplicateNote(sourceId)
        } catch (e: IllegalStateException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals(2, transactionCount)
        assertEquals(0, dataChangedCount)
        assertEquals(2, uniqueStorage.copied.size)
        assertEquals(uniqueStorage.copied, uniqueStorage.deleted)
        assertFalse(uniqueStorage.deleted.contains("file:///app/note_images/src_1.image"))
        assertFalse(uniqueStorage.deleted.contains("file:///app/note_images/src_2.image"))
    }

    @Test
    fun executeWorkspaceAiActionsRollsBackAllDbChangesAndSideEffectsOnMidBatchFailure() = runTest {
        val baseDao = FakeNoteDao()
        var failOnPinned = false
        val failingDao = object : NoteDao by baseDao {
            override suspend fun updatePinned(noteId: Long, isPinned: Boolean, updatedAt: Long) {
                if (failOnPinned) {
                    throw IllegalStateException("模拟批量操作中途失败")
                }
                baseDao.updatePinned(noteId, isPinned, updatedAt)
            }
        }
        val scheduler = RecordingScheduler()
        val storage = RecordingImageStorage()
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = failingDao,
            reminderScheduler = scheduler,
            imageStorage = storage,
            onDataChanged = { dataChangedCount++ },
        )

        val updateTargetId = repository.createNoteWithContent("原标题", "原正文")
        val deleteTargetId = repository.createNoteWithContent("待永久删除笔记", "不能丢失")
        repository.addImage(deleteTargetId, "file:///app/note_images/protected.image")
        scheduler.scheduled.clear()
        scheduler.canceled.clear()
        storage.deletedFiles.clear()
        dataChangedCount = 0

        failOnPinned = true
        val futureReminder = System.currentTimeMillis() + 3_600_000L
        var caught: IllegalStateException? = null
        try {
            repository.executeWorkspaceAiActions(
                listOf(
                    WorkspaceAiAction(
                        type = WorkspaceAiActionType.CREATE_NOTE,
                        title = "事务中途新建的笔记",
                        body = "应当被回滚",
                        reminderAt = futureReminder,
                    ),
                    WorkspaceAiAction(
                        type = WorkspaceAiActionType.UPDATE_NOTE,
                        noteId = updateTargetId,
                        title = "应当回滚的标题",
                        body = "应当回滚的正文",
                    ),
                    WorkspaceAiAction(
                        type = WorkspaceAiActionType.DELETE_PERMANENTLY,
                        noteId = deleteTargetId,
                    ),
                    WorkspaceAiAction(
                        type = WorkspaceAiActionType.SET_PINNED,
                        noteId = updateTargetId,
                        flagValue = true,
                    ),
                ),
            )
        } catch (e: IllegalStateException) {
            caught = e
        }

        assertNotNull(caught)
        val allNotes = baseDao.getAllNotesWithTodos()
        assertEquals(2, allNotes.size)
        assertEquals("原标题", baseDao.getNote(updateTargetId)?.title)
        assertEquals("原正文", baseDao.getNote(updateTargetId)?.body)
        assertFalse(baseDao.getNote(updateTargetId)?.isPinned ?: true)
        assertNotNull(baseDao.getNote(deleteTargetId))
        assertEquals(1, baseDao.getImagesForNote(deleteTargetId).size)
        assertTrue("事务回滚后不得调度新提醒", scheduler.scheduled.isEmpty())
        assertTrue("事务回滚后不得取消已有提醒", scheduler.canceled.isEmpty())
        assertTrue("事务回滚后不得删除本地图片", storage.deletedFiles.isEmpty())
        assertEquals(0, dataChangedCount)
    }

    @Test
    fun executeWorkspaceAiActionsRollsBackDuplicatedImagesWhenLaterActionFails() = runTest {
        val baseDao = FakeNoteDao()
        var failOnContentUpdate = false
        val failingDao = object : NoteDao by baseDao {
            override suspend fun updateNoteContent(noteId: Long, title: String, body: String, updatedAt: Long) {
                if (failOnContentUpdate) {
                    throw IllegalStateException("模拟后续步骤失败")
                }
                baseDao.updateNoteContent(noteId, title, body, updatedAt)
            }
        }
        val storage = RecordingImageStorage()
        val repository = MemoRepository(failingDao, RecordingScheduler(), storage)

        val srcId = repository.createNoteWithContent("源模板", "正文")
        repository.addImage(srcId, "file:///app/note_images/source.image")

        failOnContentUpdate = true
        var caught: IllegalStateException? = null
        try {
            repository.executeWorkspaceAiActions(
                listOf(
                    WorkspaceAiAction(
                        type = WorkspaceAiActionType.DUPLICATE_NOTE,
                        noteId = srcId,
                        title = "新标题触发失败",
                    ),
                ),
            )
        } catch (e: IllegalStateException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals(1, baseDao.getAllNotesWithTodos().size)
        assertEquals(1, storage.duplicatedFiles.size)
        assertEquals(1, storage.deletedFiles.size)
        assertFalse(storage.deletedFiles.contains("file:///app/note_images/source.image"))
    }

    @Test
    fun executeWorkspaceAiActionsCoversDecomposedMergeTextTodoTagAndLifecycleActions() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        val repository = MemoRepository(dao, scheduler, RecordingImageStorage())

        val n1 = repository.createNoteWithContent("项目Alpha", "初版方案")
        val n2 = repository.createNoteWithContent("项目Beta", "补充细节")
        repository.addTodosToNote(n1, listOf("确认需求", "编写文档"))
        repository.addTagNamesToNote(n1, listOf("工作", "旧标签"))

        val result = repository.executeWorkspaceAiActions(
            listOf(
                WorkspaceAiAction(type = WorkspaceAiActionType.APPEND_NOTE, noteId = n1, body = "末尾补充"),
                WorkspaceAiAction(type = WorkspaceAiActionType.PREPEND_NOTE, noteId = n1, body = "开头提示"),
                WorkspaceAiAction(type = WorkspaceAiActionType.REPLACE_TEXT, noteId = n1, findText = "初版", replaceText = "终版"),
                WorkspaceAiAction(type = WorkspaceAiActionType.TOGGLE_TODO, noteId = n1, todoText = "确认需求", todoDone = true),
                WorkspaceAiAction(type = WorkspaceAiActionType.UPDATE_TODO, noteId = n1, todoText = "编写文档", newTodoText = "编写技术文档", todoDoneSpecified = true, todoDone = false),
                WorkspaceAiAction(type = WorkspaceAiActionType.REMOVE_TAGS, noteId = n1, tags = listOf("旧标签")),
                WorkspaceAiAction(type = WorkspaceAiActionType.ADD_TAGS, noteId = n1, tags = listOf("重点")),
                WorkspaceAiAction(type = WorkspaceAiActionType.MERGE_NOTES, sourceNoteIds = listOf(n1, n2), noteId = n1, flagValue = true),
            ),
        )

        assertEquals(8, result.appliedCount)
        val merged = requireNotNull(dao.getNoteWithTodos(n1))
        val expectedMergedBody = """
            ## 项目Alpha
            开头提示

            终版方案

            末尾补充

            ## 项目Beta
            补充细节
        """.trimIndent()
        assertEquals("项目Alpha", merged.note.title)
        assertEquals(expectedMergedBody, merged.note.body)
        assertTrue(merged.note.body.contains("开头提示\n\n终版方案\n\n末尾补充"))
        assertFalse(merged.note.body.contains("初版方案"))
        assertEquals(listOf("工作", "重点"), merged.tags.map { it.name })
        assertTrue(merged.todos.any { it.text == "确认需求" && it.isDone })
        assertTrue(merged.todos.any { it.text == "编写技术文档" && !it.isDone })
        assertFalse(merged.note.isArchived)
        assertTrue(requireNotNull(dao.getNote(n2)).isArchived)
    }

    @Test
    fun observeNotesWithSpecialLikeCharactersMatchesLiteralsAcrossTitleBodyAndTodos() = runTest {
        val dao = FakeNoteDao()
        val repository = MemoRepository(dao, RecordingScheduler(), RecordingImageStorage())

        val percentId = repository.createNoteWithContent("折扣 100% 活动", "普通正文")
        val underscoreId = repository.createNoteWithContent("配置", "字段 user_id 说明")
        val backslashId = repository.createNoteWithContent("路径", "正文")
        repository.addTodosToNote(backslashId, listOf("检查 C:\\temp\\log"))
        repository.createNoteWithContent("普通 100 元", "字段 userXid 无斜杠")

        assertEquals(listOf(percentId), repository.observeNotes("100%", NoteFilter.All).first().map { it.note.id })
        assertEquals(listOf(underscoreId), repository.observeNotes("user_id", NoteFilter.All).first().map { it.note.id })
        assertEquals(listOf(backslashId), repository.observeNotes("C:\\temp", NoteFilter.All).first().map { it.note.id })
        assertEquals(listOf(backslashId), repository.observeNotes("\\", NoteFilter.All).first().map { it.note.id })
    }

    @Test
    fun executeWorkspaceAiActionsHandlesLifecycleTodosAndRemindersCleanly() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        val repository = MemoRepository(dao, scheduler, RecordingImageStorage())

        val noteId = repository.createNoteWithContent("提醒与待办", "正文")
        repository.addTodosToNote(noteId, listOf("已完成项", "保留项"))
        val doneTodo = dao.getTodosForNote(noteId).first { it.text == "已完成项" }
        repository.updateTodo(doneTodo, isDone = true)

        val futureAt = System.currentTimeMillis() + 7_200_000L
        val res1 = repository.executeWorkspaceAiActions(
            listOf(
                WorkspaceAiAction(type = WorkspaceAiActionType.DELETE_TODO, noteId = noteId, flagValue = true),
                WorkspaceAiAction(type = WorkspaceAiActionType.SET_ALL_TODOS_DONE, noteId = noteId, flagValue = true),
                WorkspaceAiAction(type = WorkspaceAiActionType.SET_REMINDER, noteId = noteId, reminderAt = futureAt),
                WorkspaceAiAction(type = WorkspaceAiActionType.SET_ARCHIVED, noteId = noteId, flagValue = true),
            ),
        )
        assertEquals(4, res1.appliedCount)
        assertEquals(listOf("保留项"), dao.getTodosForNote(noteId).map { it.text })
        assertTrue(dao.getTodosForNote(noteId).single().isDone)
        assertTrue(requireNotNull(dao.getNote(noteId)).isArchived)
        // 归档覆盖了同批次的提醒调度：最终只取消而不残留调度
        assertTrue(scheduler.scheduled.isEmpty())
        assertEquals(listOf(noteId), scheduler.canceled)

        scheduler.canceled.clear()
        val res2 = repository.executeWorkspaceAiActions(
            listOf(
                WorkspaceAiAction(type = WorkspaceAiActionType.SET_ARCHIVED, noteId = noteId, flagValue = false),
                WorkspaceAiAction(type = WorkspaceAiActionType.MOVE_TO_TRASH, noteId = noteId),
                WorkspaceAiAction(type = WorkspaceAiActionType.RESTORE_NOTE, noteId = noteId),
            ),
        )
        assertEquals(3, res2.appliedCount)
        assertFalse(requireNotNull(dao.getNote(noteId)).isArchived)
        assertFalse(requireNotNull(dao.getNote(noteId)).isTrashed)
        assertTrue(scheduler.scheduled.isEmpty())
        assertEquals(listOf(noteId), scheduler.canceled)
    }

    @Test
    fun executeWorkspaceAiActionsWithSnapshotRestoresMergedAndArchivedSourcesOnUndo() = runTest {
        val dao = FakeNoteDao()
        val repository = MemoRepository(dao, RecordingScheduler(), RecordingImageStorage())

        val n1 = repository.createNoteWithContent("方案一", "内容一")
        val n2 = repository.createNoteWithContent("方案二", "内容二")

        val (result, snapshot) = repository.executeWorkspaceAiActionsWithSnapshot(
            messageId = 88L,
            actions = listOf(
                WorkspaceAiAction(
                    type = WorkspaceAiActionType.MERGE_NOTES,
                    sourceNoteIds = listOf(n1, n2),
                    title = "合并后总方案",
                    flagValue = true,
                ),
            ),
        )
        assertEquals(1, result.appliedCount)
        assertEquals(1, result.createdNoteIds.size)
        assertNotNull(snapshot)
        assertTrue(requireNotNull(dao.getNote(n1)).isArchived)
        assertTrue(requireNotNull(dao.getNote(n2)).isArchived)

        val reverted = repository.undoWorkspaceAiActions(snapshot!!)
        assertTrue(reverted >= 3)
        assertNull(dao.getNote(result.createdNoteIds.single()))
        assertFalse(requireNotNull(dao.getNote(n1)).isArchived)
        assertFalse(requireNotNull(dao.getNote(n2)).isArchived)
    }

    @Test
    fun createNoteFromTemplateRollsBackOnSecondTodoFailureAndSucceedsOnRetry() = runTest {
        val baseDao = FakeNoteDao()
        var failSecondTodo = true
        var todoInserts = 0
        val failingDao = object : NoteDao by baseDao {
            override suspend fun insertTodo(todo: TodoItemEntity): Long {
                todoInserts++
                if (failSecondTodo && todoInserts == 2) {
                    throw IllegalStateException("模拟模板第 2 条待办写入失败")
                }
                return baseDao.insertTodo(todo)
            }
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = failingDao,
            reminderScheduler = RecordingScheduler(),
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChangedCount++ },
        )

        val existingNoteId = repository.createNoteWithContent("既有旧笔记", "原正文内容")
        repository.addTagNamesToNote(existingNoteId, listOf("已有标签"))
        dataChangedCount = 0

        val fakeTemplate = NoteTemplate(
            id = "fake_tpl_atomic",
            name = "假数据测试模板",
            description = "用于复现中途故障回滚",
            title = "模板新笔记",
            body = "模板正文",
            todos = listOf("模板待办一", "模板待办二", "模板待办三"),
        )

        var caught: IllegalStateException? = null
        try {
            repository.createNoteFromTemplate(fakeTemplate)
        } catch (e: IllegalStateException) {
            caught = e
        }

        assertNotNull("第 2 条待办故障应向上抛出以提示失败", caught)
        assertEquals("失败后不得残留半条模板笔记", listOf(existingNoteId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertEquals("原有笔记正文不得受影响", "原正文内容", baseDao.getNote(existingNoteId)?.body)
        assertEquals("原有标签不得受影响", listOf("已有标签"), baseDao.getAllTags().map { it.name })
        assertEquals("回滚后不得触发数据变更通知", 0, dataChangedCount)

        // 故障解除后重试：生成且仅生成 1 条完整笔记，无副本
        failSecondTodo = false
        val createdId = repository.createNoteFromTemplate(fakeTemplate)
        val allNotes = baseDao.getAllNotesWithTodos()
        assertEquals(2, allNotes.size)
        val created = requireNotNull(baseDao.getNoteWithTodos(createdId))
        assertEquals("模板新笔记", created.note.title)
        assertEquals(listOf("模板待办一", "模板待办二", "模板待办三"), created.todos.map { it.text })
        assertEquals(1, dataChangedCount)
    }

    @Test
    fun createNoteFromAiDraftRollsBackOnNewTagCreationFailureAndSucceedsOnRetry() = runTest {
        val baseDao = FakeNoteDao()
        var failNewTagB = true
        val failingDao = object : NoteDao by baseDao {
            override suspend fun insertTag(tag: TagEntity): Long {
                if (failNewTagB && tag.name == "新标签B") {
                    throw IllegalStateException("模拟 AI 草稿新建标签失败")
                }
                return baseDao.insertTag(tag)
            }
        }
        val scheduler = RecordingScheduler()
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = failingDao,
            reminderScheduler = scheduler,
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChangedCount++ },
        )

        val existingNoteId = repository.createNoteWithContent("旧笔记A", "保持不变")
        repository.addTagNamesToNote(existingNoteId, listOf("已有标签"))
        dataChangedCount = 0

        val futureReminder = System.currentTimeMillis() + 3_600_000L
        val fakeDraft = AiMemoDraft(
            title = "AI 假草稿-标签失败",
            body = "AI 整理正文",
            todos = listOf("核对清单1", "核对清单2"),
            tagNames = listOf("已有标签", "新标签A", "新标签B"),
            reminderAt = futureReminder,
        )

        var caught: IllegalStateException? = null
        try {
            repository.createNoteFromAiDraft(fakeDraft)
        } catch (e: IllegalStateException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals("新建标签中途失败后不得残留半成品笔记", listOf(existingNoteId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertEquals("先前已插的新标签A必须随事务回滚，不能残留", listOf("已有标签"), baseDao.getAllTags().map { it.name })
        assertEquals("原有笔记及标签不受影响", listOf("已有标签"), baseDao.getNoteWithTodos(existingNoteId)?.tags?.map { it.name })
        assertTrue("未提交事务绝不能调度提醒", scheduler.scheduled.isEmpty())
        assertEquals(0, dataChangedCount)

        // 重试成功：1 条完整笔记、无副本、提醒仅在提交后调度一次
        failNewTagB = false
        val createdId = repository.createNoteFromAiDraft(fakeDraft)
        assertEquals(2, baseDao.getAllNotesWithTodos().size)
        val created = requireNotNull(baseDao.getNoteWithTodos(createdId))
        assertEquals("AI 假草稿-标签失败", created.note.title)
        assertEquals(listOf("核对清单1", "核对清单2"), created.todos.map { it.text })
        assertEquals(listOf("已有标签", "新标签A", "新标签B"), created.tags.map { it.name })
        assertEquals("提醒仅在事务提交后调度一次", 1, scheduler.scheduled.size)
        assertEquals(createdId, scheduler.scheduled.single().id)
        assertEquals(1, dataChangedCount)
    }

    @Test
    fun createNoteFromAiDraftRollsBackOnFinalTagLinkFailureWithoutOrphanTagsOrDuplicateReminder() = runTest {
        val baseDao = FakeNoteDao()
        var failTagLink = true
        val failingDao = object : NoteDao by baseDao {
            override suspend fun replaceTagsForNote(noteId: Long, tagIds: List<Long>) {
                if (failTagLink) {
                    throw IllegalStateException("模拟最后关联标签写入失败")
                }
                baseDao.replaceTagsForNote(noteId, tagIds)
            }
        }
        val scheduler = RecordingScheduler()
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = failingDao,
            reminderScheduler = scheduler,
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChangedCount++ },
        )

        val existingNoteId = repository.createNoteWithContent("旧笔记B", "原始数据")
        repository.addTagNamesToNote(existingNoteId, listOf("已有标签"))
        dataChangedCount = 0

        val futureReminder = System.currentTimeMillis() + 7_200_000L
        val fakeDraft = AiMemoDraft(
            title = "AI 假草稿-关联失败",
            body = "汇总内容",
            todos = listOf("草稿待办A"),
            tagNames = listOf("已有标签", "孤立测试标签"),
            reminderAt = futureReminder,
        )

        var caught: IllegalStateException? = null
        try {
            repository.createNoteFromAiDraft(fakeDraft)
        } catch (e: IllegalStateException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals("最后关联失败不得留下半成品笔记", listOf(existingNoteId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertEquals("新创建的孤立测试标签必须随事务一并回滚", listOf("已有标签"), baseDao.getAllTags().map { it.name })
        assertEquals("旧笔记与旧标签必须完整无损", listOf("已有标签"), baseDao.getNoteWithTodos(existingNoteId)?.tags?.map { it.name })
        assertTrue("回滚后不得调度任何提醒", scheduler.scheduled.isEmpty())
        assertEquals(0, dataChangedCount)

        // 故障恢复后重试一次即成功，无重复笔记、无重复提醒
        failTagLink = false
        val createdId = repository.createNoteFromAiDraft(fakeDraft)
        assertEquals(2, baseDao.getAllNotesWithTodos().size)
        val created = requireNotNull(baseDao.getNoteWithTodos(createdId))
        assertEquals(listOf("已有标签", "孤立测试标签"), created.tags.map { it.name })
        assertEquals(listOf("草稿待办A"), created.todos.map { it.text })
        assertEquals(1, scheduler.scheduled.size)
        assertEquals(createdId, scheduler.scheduled.single().id)
        assertEquals(1, dataChangedCount)
    }

    @Test
    fun cancellingTemplateAndAiDraftCreationRollsBackWithoutPartialNoteOrReminder() = runTest {
        val baseDao = FakeNoteDao()
        var cancelMode = "template_todo"
        var todoCount = 0
        val cancellingDao = object : NoteDao by baseDao {
            override suspend fun insertTodo(todo: TodoItemEntity): Long {
                todoCount++
                if (cancelMode == "template_todo" && todoCount == 2) {
                    throw CancellationException("模拟模板创建中途协程取消")
                }
                return baseDao.insertTodo(todo)
            }

            override suspend fun replaceTagsForNote(noteId: Long, tagIds: List<Long>) {
                if (cancelMode == "draft_link") {
                    throw CancellationException("模拟 AI 草稿关联标签时协程取消")
                }
                baseDao.replaceTagsForNote(noteId, tagIds)
            }
        }
        val scheduler = RecordingScheduler()
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = cancellingDao,
            reminderScheduler = scheduler,
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChangedCount++ },
        )

        val existingNoteId = repository.createNoteWithContent("原笔记", "原内容")
        repository.addTagNamesToNote(existingNoteId, listOf("原标签"))
        dataChangedCount = 0

        // 1. 模板创建中途取消：必须保留 CancellationException 语义且回滚半成品
        var templateCancelled = false
        try {
            repository.createNoteFromTemplate(
                NoteTemplate(
                    id = "fake_cancel_tpl",
                    name = "取消模板",
                    description = "测试取消回滚",
                    title = "取消模板标题",
                    body = "正文",
                    todos = listOf("待办1", "待办2"),
                ),
            )
        } catch (_: CancellationException) {
            templateCancelled = true
        }
        assertTrue("模板取消应保留 CancellationException 语义", templateCancelled)
        assertEquals(listOf(existingNoteId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertEquals(0, dataChangedCount)

        // 2. AI 草稿关联标签中途取消：必须保留 CancellationException 语义、无孤立标签、无提醒调度
        cancelMode = "draft_link"
        var draftCancelled = false
        try {
            repository.createNoteFromAiDraft(
                AiMemoDraft(
                    title = "取消草稿标题",
                    body = "草稿正文",
                    todos = listOf("待办X"),
                    tagNames = listOf("原标签", "取消残留新标签"),
                    reminderAt = System.currentTimeMillis() + 5_000_000L,
                ),
            )
        } catch (_: CancellationException) {
            draftCancelled = true
        }
        assertTrue("AI 草稿取消应保留 CancellationException 语义", draftCancelled)
        assertEquals(listOf(existingNoteId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertEquals(listOf("原标签"), baseDao.getAllTags().map { it.name })
        assertTrue(scheduler.scheduled.isEmpty())
        assertEquals(0, dataChangedCount)
    }

    @Test
    fun workspaceAiActionsKeepsSingleOuterTransactionWhenCreatingDraftNote() = runTest {
        val baseDao = FakeNoteDao()
        var txEnterCount = 0
        var failSecondAction = true
        val trackingDao = object : NoteDao by baseDao {
            override suspend fun runInTransaction(block: suspend () -> Unit) {
                txEnterCount++
                baseDao.runInTransaction(block)
            }

            override suspend fun updatePinned(noteId: Long, isPinned: Boolean, updatedAt: Long) {
                if (failSecondAction) {
                    throw IllegalStateException("模拟工作区第 2 步置顶失败")
                }
                baseDao.updatePinned(noteId, isPinned, updatedAt)
            }
        }
        val scheduler = RecordingScheduler()
        val repository = MemoRepository(trackingDao, scheduler, RecordingImageStorage())
        val existingId = repository.createNoteWithContent("旧工作区笔记", "旧内容")
        txEnterCount = 0

        var caught: IllegalStateException? = null
        try {
            repository.executeWorkspaceAiActions(
                listOf(
                    WorkspaceAiAction(
                        type = WorkspaceAiActionType.CREATE_NOTE,
                        title = "工作区新建草稿",
                        body = "正文",
                        todos = listOf("步骤1"),
                        tags = listOf("工作区新标签"),
                        reminderAt = System.currentTimeMillis() + 3_600_000L,
                    ),
                    WorkspaceAiAction(
                        type = WorkspaceAiActionType.SET_PINNED,
                        noteId = existingId,
                        flagValue = true,
                    ),
                ),
            )
        } catch (e: IllegalStateException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals("工作区 AI 批处理应保持单一外层事务，不重复嵌套", 1, txEnterCount)
        assertEquals(listOf(existingId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertTrue("外层回滚后新标签不得残留", baseDao.getAllTags().isEmpty())
        assertTrue("外层回滚后不得调度提醒", scheduler.scheduled.isEmpty())
    }

    @Test
    fun createNoteFromAiDraftPostCommitReminderFailurePreservesSingleNoteAndRetriesSameId() = runTest {
        val baseDao = FakeNoteDao()
        var failScheduleOnce = true
        val scheduled = mutableListOf<NoteEntity>()
        val flakyScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) {
                if (failScheduleOnce) {
                    failScheduleOnce = false
                    throw SecurityException("模拟提交后闹钟调度抛错")
                }
                scheduled += note
            }

            override fun cancel(noteId: Long) = Unit
        }
        var onDataChangedCalls = 0
        val repository = MemoRepository(
            dao = baseDao,
            reminderScheduler = flakyScheduler,
            imageStorage = RecordingImageStorage(),
            onDataChanged = {
                onDataChangedCalls++
                throw IllegalStateException("模拟提交后小组件通知回调抛错")
            },
        )

        val futureAt = System.currentTimeMillis() + 3_600_000L
        val draft = AiMemoDraft(
            title = "提交后提醒失败假草稿",
            body = "草稿正文内容",
            todos = listOf("假待办1"),
            tagNames = listOf("假标签1"),
            reminderAt = futureAt,
        )

        val saveResult = repository.createNoteFromAiDraftDetailed(draft)
        assertTrue(saveResult.noteId > 0L)
        assertEquals("提交后 onDataChanged 已被调用且抛错不会冲掉已提交结果", 1, onDataChangedCalls)
        assertFalse(saveResult.isFullySucceeded)
        assertTrue(saveResult.hasReminderFailure)
        assertFalse(saveResult.hasImageAttachFailure)
        assertEquals("笔记已保存，提醒设置失败", saveResult.formatPartialSuccessMessage())
        assertEquals("事务已提交，应持久化且仅有 1 条笔记", 1, baseDao.getAllNotesWithTodos().size)
        assertEquals(listOf("假待办1"), baseDao.getNoteWithTodos(saveResult.noteId)?.todos?.map { it.text })
        assertEquals(listOf("假标签1"), baseDao.getNoteWithTodos(saveResult.noteId)?.tags?.map { it.name })
        assertTrue(scheduled.isEmpty())

        // 仅对同一个 noteId 重试提醒调度，绝不新建第二条笔记
        val retried = repository.retryScheduleNoteReminder(saveResult.noteId)
        assertTrue(retried)
        assertEquals("重试后最终仍只有一个笔记 ID", listOf(saveResult.noteId), baseDao.getAllNotesWithTodos().map { it.note.id })
        assertEquals(1, scheduled.size)
        assertEquals(saveResult.noteId, scheduled.single().id)
    }

    @Test
    fun noteDaoBatchDefaultMethodsHandleOver1000IdsWithoutUnboundedInClauses() = runTest {
        val baseDao = FakeNoteDao()
        var singlePinCalls = 0
        var singleArchiveCalls = 0
        var singleTrashCalls = 0
        var singleRestoreCalls = 0
        var singleDeleteCalls = 0

        val defaultBatchDao = object : NoteDao by baseDao {
            override suspend fun updatePinned(noteId: Long, isPinned: Boolean, updatedAt: Long) {
                singlePinCalls++
                baseDao.updatePinned(noteId, isPinned, updatedAt)
            }

            override suspend fun updateArchived(noteId: Long, isArchived: Boolean, updatedAt: Long) {
                singleArchiveCalls++
                baseDao.updateArchived(noteId, isArchived, updatedAt)
            }

            override suspend fun moveToTrash(noteId: Long, deletedAt: Long, updatedAt: Long) {
                singleTrashCalls++
                baseDao.moveToTrash(noteId, deletedAt, updatedAt)
            }

            override suspend fun restoreFromTrash(noteId: Long, updatedAt: Long) {
                singleRestoreCalls++
                baseDao.restoreFromTrash(noteId, updatedAt)
            }

            override suspend fun deleteNote(note: NoteEntity) {
                singleDeleteCalls++
                baseDao.deleteNote(note)
            }

            override suspend fun updatePinnedBatch(noteIds: List<Long>, isPinned: Boolean, updatedAt: Long) {
                super.updatePinnedBatch(noteIds, isPinned, updatedAt)
            }

            override suspend fun updateArchivedBatch(noteIds: List<Long>, isArchived: Boolean, updatedAt: Long) {
                super.updateArchivedBatch(noteIds, isArchived, updatedAt)
            }

            override suspend fun moveToTrashBatch(noteIds: List<Long>, deletedAt: Long, updatedAt: Long) {
                super.moveToTrashBatch(noteIds, deletedAt, updatedAt)
            }

            override suspend fun restoreFromTrashBatch(noteIds: List<Long>, updatedAt: Long) {
                super.restoreFromTrashBatch(noteIds, updatedAt)
            }

            override suspend fun deleteNotesByIds(noteIds: List<Long>) {
                super.deleteNotesByIds(noteIds)
            }
        }

        val totalNotes = 1_050
        val ids = (1..totalNotes).map { idx ->
            baseDao.insertNote(NoteEntity(title = "批量压测笔记_$idx", body = "假正文"))
        }
        val idsWithDup = ids + ids.first()

        // 空列表应安全无操作
        defaultBatchDao.updatePinnedBatch(emptyList(), true, 100L)
        defaultBatchDao.updateArchivedBatch(emptyList(), true, 100L)
        defaultBatchDao.moveToTrashBatch(emptyList(), 100L, 100L)
        defaultBatchDao.restoreFromTrashBatch(emptyList(), 100L)
        defaultBatchDao.deleteNotesByIds(emptyList())
        assertEquals(0, singlePinCalls)

        defaultBatchDao.updatePinnedBatch(idsWithDup, true, 200L)
        assertEquals(totalNotes, singlePinCalls)
        assertTrue(baseDao.getAllNotesWithTodos().all { it.note.isPinned })

        defaultBatchDao.updateArchivedBatch(idsWithDup, true, 300L)
        assertEquals(totalNotes, singleArchiveCalls)
        assertTrue(baseDao.getAllNotesWithTodos().all { it.note.isArchived })

        defaultBatchDao.moveToTrashBatch(idsWithDup, 400L, 400L)
        assertEquals(totalNotes, singleTrashCalls)
        assertEquals(totalNotes, baseDao.getTrashedNoteIds().size)

        defaultBatchDao.restoreFromTrashBatch(idsWithDup, 500L)
        assertEquals(totalNotes, singleRestoreCalls)
        assertTrue(baseDao.getTrashedNoteIds().isEmpty())

        defaultBatchDao.deleteNotesByIds(idsWithDup)
        assertEquals(totalNotes, singleDeleteCalls)
        assertTrue(baseDao.getAllNotesWithTodos().isEmpty())
    }

    @Test
    fun emptyTrashRunsAtomicallyInTransactionAndIsolatesPostCommitCleanupErrors() = runTest {
        val baseDao = FakeNoteDao()
        var txEnterCount = 0
        val trackingDao = object : NoteDao by baseDao {
            override suspend fun runInTransaction(block: suspend () -> Unit) {
                txEnterCount++
                baseDao.runInTransaction(block)
            }
        }
        val canceledIds = mutableListOf<Long>()
        val flakyScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) = Unit
            override fun cancel(noteId: Long) {
                canceledIds += noteId
                if (canceledIds.size == 1) {
                    throw SecurityException("模拟第一条提醒取消失败")
                }
            }
        }
        val deletedIndividually = mutableListOf<String>()
        val flakyStorage = object : NoteImageStorage {
            override suspend fun copyFromUri(noteId: Long, sourceUri: String): String = sourceUri
            override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
            override suspend fun deleteFile(uriString: String) {
                deletedIndividually += uriString
            }
            override suspend fun deleteFiles(uriStrings: List<String>) {
                throw IllegalStateException("模拟批量删文件异常，触发逐条回退")
            }
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = trackingDao,
            reminderScheduler = flakyScheduler,
            imageStorage = flakyStorage,
            onDataChanged = {
                dataChangedCount++
                throw IllegalStateException("模拟小组件刷新抛错")
            },
        )

        val liveId = repository.createNoteWithContent("活跃笔记", "必须保留")
        repository.addImage(liveId, "file:///app/note_images/live.image")

        val trashed1 = repository.createNoteWithContent("回收站1", "待清空1")
        repository.addImage(trashed1, "file:///app/note_images/trash_1.image")
        val trashed2 = repository.createNoteWithContent("回收站2", "待清空2")
        repository.addImage(trashed2, "file:///app/note_images/trash_2.image")
        repository.moveNotesToTrash(listOf(trashed1, trashed2))

        txEnterCount = 0
        canceledIds.clear()
        dataChangedCount = 0

        val emptied = repository.emptyTrash()
        assertEquals(2, emptied)
        assertEquals("emptyTrash 应在单一事务内快照并删库", 1, txEnterCount)
        assertNull(baseDao.getNote(trashed1))
        assertNull(baseDao.getNote(trashed2))
        assertNotNull("活跃笔记不得受影响", baseDao.getNote(liveId))
        assertEquals(listOf(trashed1, trashed2), canceledIds)
        assertEquals(
            listOf("file:///app/note_images/trash_1.image", "file:///app/note_images/trash_2.image"),
            deletedIndividually,
        )
        assertFalse(deletedIndividually.contains("file:///app/note_images/live.image"))
        assertEquals(1, dataChangedCount)
    }

    @Test
    fun deleteIfBlankDraftExecutesCheckAndDeleteAtomicallyInTransaction() = runTest {
        val baseDao = FakeNoteDao()
        var txEnterCount = 0
        val trackingDao = object : NoteDao by baseDao {
            override suspend fun runInTransaction(block: suspend () -> Unit) {
                txEnterCount++
                baseDao.runInTransaction(block)
            }
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = trackingDao,
            reminderScheduler = RecordingScheduler(),
            imageStorage = RecordingImageStorage(),
            onDataChanged = {
                dataChangedCount++
                throw IllegalStateException("模拟回调抛错")
            },
        )

        val blankId = repository.createNote()
        txEnterCount = 0
        dataChangedCount = 0
        assertTrue(repository.deleteIfBlankDraft(blankId))
        assertEquals("deleteIfBlankDraft 应在单一事务内原子判定并删除", 1, txEnterCount)
        assertNull(baseDao.getNote(blankId))
        assertEquals(1, dataChangedCount)

        // 并发写入内容后判定为非空，必须保留笔记
        val editedId = repository.createNote()
        baseDao.updateNoteContent(editedId, "刚保存的标题", "刚保存的正文", System.currentTimeMillis())
        txEnterCount = 0
        dataChangedCount = 0
        assertFalse(repository.deleteIfBlankDraft(editedId))
        assertEquals(1, txEnterCount)
        assertNotNull(baseDao.getNote(editedId))
        assertEquals(0, dataChangedCount)
    }

    @Test
    fun restoreFromTrashSingleAndBatchRescheduleRemindersAndRollBackOnBatchFailure() = runTest {
        val baseDao = FakeNoteDao()
        var failSecondChunk = false
        var restoreBatchCalls = 0
        var txEnterCount = 0
        val trackingDao = object : NoteDao by baseDao {
            override suspend fun runInTransaction(block: suspend () -> Unit) {
                txEnterCount++
                baseDao.runInTransaction(block)
            }

            override suspend fun restoreFromTrashBatch(noteIds: List<Long>, updatedAt: Long) {
                restoreBatchCalls++
                if (failSecondChunk && restoreBatchCalls == 2) {
                    throw IllegalStateException("模拟批量恢复第 2 分片失败")
                }
                baseDao.restoreFromTrashBatch(noteIds, updatedAt)
            }
        }
        val scheduled = mutableListOf<NoteEntity>()
        var failNoteId: Long? = null
        val flakyScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) {
                if (note.id == failNoteId) {
                    throw SecurityException("模拟单条恢复重排提醒异常")
                }
                scheduled += note
            }
            override fun cancel(noteId: Long) = Unit
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = trackingDao,
            reminderScheduler = flakyScheduler,
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChangedCount++ },
        )

        val now = System.currentTimeMillis()
        // 1. 单条恢复：带未来提醒的已删笔记（如来自旧版备份/迁移）恢复后必须重排闹钟
        val singleFutureId = baseDao.insertNote(
            NoteEntity(
                title = "回收站未来提醒",
                body = "假正文",
                deletedAt = now - 60_000L,
                reminderAt = now + 3_600_000L,
                reminderDone = false,
            ),
        )
        txEnterCount = 0
        dataChangedCount = 0
        repository.restoreNoteFromTrash(singleFutureId)
        assertEquals(1, txEnterCount)
        assertFalse(requireNotNull(baseDao.getNote(singleFutureId)).isTrashed)
        assertEquals(listOf(singleFutureId), scheduled.map { it.id })
        assertEquals(1, dataChangedCount)

        // 2. 批量恢复：首条提醒重排失败不得阻断后续过期重复提醒顺延重排与刷新回调
        val batchFutureId = baseDao.insertNote(
            NoteEntity(
                title = "批量恢复未来提醒",
                body = "正文",
                deletedAt = now - 60_000L,
                reminderAt = now + 7_200_000L,
                reminderDone = false,
            ),
        )
        val batchRepeatId = baseDao.insertNote(
            NoteEntity(
                title = "批量恢复过期每日提醒",
                body = "正文",
                deletedAt = now - 120_000L,
                reminderAt = now - 86_400_000L,
                reminderDone = false,
                reminderRepeat = ReminderRepeatRule.DAILY.name,
            ),
        )
        scheduled.clear()
        failNoteId = batchFutureId
        txEnterCount = 0
        dataChangedCount = 0

        val restoredCount = repository.restoreNotesFromTrash(listOf(batchFutureId, batchRepeatId))
        assertEquals(2, restoredCount)
        assertEquals(1, txEnterCount)
        assertFalse(requireNotNull(baseDao.getNote(batchFutureId)).isTrashed)
        val restoredRepeat = requireNotNull(baseDao.getNote(batchRepeatId))
        assertFalse(restoredRepeat.isTrashed)
        assertTrue("过期重复提醒恢复后必须顺延至未来", restoredRepeat.reminderAt!! > now)
        assertEquals(listOf(batchRepeatId), scheduled.map { it.id })
        assertEquals(1, dataChangedCount)

        // 3. 超过 500 条分片失败时必须整批回滚，不得提交前半批
        val bulkIds = (1..501).map { idx ->
            baseDao.insertNote(NoteEntity(title = "批量回滚_$idx", deletedAt = now - 10_000L))
        }
        failNoteId = null
        failSecondChunk = true
        restoreBatchCalls = 0
        dataChangedCount = 0
        scheduled.clear()

        val bulkFailure = runCatching { repository.restoreNotesFromTrash(bulkIds) }
        assertTrue(bulkFailure.isFailure)
        assertTrue("第 2 分片失败后全部 501 条笔记应回滚保持在回收站", bulkIds.all { requireNotNull(baseDao.getNote(it)).isTrashed })
        assertEquals(0, dataChangedCount)
    }

    @Test
    fun deleteNoteAndDeleteNotesPermanentlyRollBackPartialBatchAndIsolateCleanupErrors() = runTest {
        val baseDao = FakeNoteDao()
        var failSecondChunk = false
        var deleteChunkCalls = 0
        val trackingDao = object : NoteDao by baseDao {
            override suspend fun deleteNotesByIds(noteIds: List<Long>) {
                deleteChunkCalls++
                if (failSecondChunk && deleteChunkCalls == 2) {
                    throw IllegalStateException("模拟第 2 分片永久删除失败")
                }
                baseDao.deleteNotesByIds(noteIds)
            }
        }
        val canceled = mutableListOf<Long>()
        var failCancelId: Long? = null
        val flakyScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) = Unit
            override fun cancel(noteId: Long) {
                canceled += noteId
                if (noteId == failCancelId) {
                    throw SecurityException("模拟取消提醒抛错")
                }
            }
        }
        val deletedBySingle = mutableListOf<String>()
        var failBulkDeleteFiles = false
        val storage = object : NoteImageStorage {
            override suspend fun copyFromUri(noteId: Long, sourceUri: String): String = sourceUri
            override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
            override suspend fun deleteFile(uriString: String) {
                deletedBySingle += uriString
            }
            override suspend fun deleteFiles(uriStrings: List<String>) {
                if (failBulkDeleteFiles) {
                    throw IllegalStateException("模拟批量删文件失败")
                }
                deletedBySingle += uriStrings
            }
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = trackingDao,
            reminderScheduler = flakyScheduler,
            imageStorage = storage,
            onDataChanged = { dataChangedCount++ },
        )

        // 1. 501 条永久删除第 2 分片失败：第 1 分片必须回滚且不删文件/不取消提醒
        val ids501 = (1..501).map { idx ->
            baseDao.insertNote(NoteEntity(title = "批量删除_$idx"))
        }
        repository.addImage(ids501.first(), "file:///app/note_images/keep_on_rollback.image")
        failSecondChunk = true
        deleteChunkCalls = 0
        dataChangedCount = 0

        assertTrue(runCatching { repository.deleteNotesPermanently(ids501) }.isFailure)
        assertEquals(501, baseDao.getAllNotesWithTodos().size)
        assertTrue(canceled.isEmpty())
        assertTrue(deletedBySingle.isEmpty())
        assertEquals(0, dataChangedCount)

        // 2. 提交后提醒取消抛错 + 批量删文件抛错：仍应逐条回退删文件并取消后续提醒、触发刷新
        failSecondChunk = false
        val n1 = repository.createNoteWithContent("单删测试1", "正文")
        val n2 = repository.createNoteWithContent("单删测试2", "正文")
        repository.addImage(n1, "file:///app/note_images/del_1.image")
        repository.addImage(n2, "file:///app/note_images/del_2.image")
        failCancelId = n1
        failBulkDeleteFiles = true
        canceled.clear()
        deletedBySingle.clear()
        dataChangedCount = 0

        assertEquals(2, repository.deleteNotesPermanently(listOf(n1, n2)))
        assertNull(baseDao.getNote(n1))
        assertNull(baseDao.getNote(n2))
        assertEquals(listOf(n1, n2), canceled)
        assertEquals(
            listOf("file:///app/note_images/del_1.image", "file:///app/note_images/del_2.image"),
            deletedBySingle,
        )
        assertEquals(1, dataChangedCount)

        // 3. 单条 deleteNote 提交后清理异常隔离
        val singleId = repository.createNoteWithContent("单删测试3", "正文")
        repository.addImage(singleId, "file:///app/note_images/del_3.image")
        failCancelId = singleId
        canceled.clear()
        deletedBySingle.clear()
        dataChangedCount = 0

        repository.deleteNote(singleId)
        assertNull(baseDao.getNote(singleId))
        assertEquals(listOf(singleId), canceled)
        assertEquals(listOf("file:///app/note_images/del_3.image"), deletedBySingle)
        assertEquals(1, dataChangedCount)
    }

    @Test
    fun aiTodoAndTagHelpersRollBackAtomicallyInsideTransactionRunner() = runTest {
        val baseDao = FakeNoteDao()
        var failSecondTodo = false
        var todoInserts = 0
        var failSecondTagLink = false
        var tagLinkInserts = 0
        var txEnterCount = 0

        val failingDao = object : NoteDao by baseDao {
            override suspend fun runInTransaction(block: suspend () -> Unit) {
                txEnterCount++
                baseDao.runInTransaction(block)
            }

            override suspend fun insertTodo(todo: TodoItemEntity): Long {
                todoInserts++
                if (failSecondTodo && todoInserts == 2) {
                    throw IllegalStateException("模拟第 2 条 AI 待办插入失败")
                }
                return baseDao.insertTodo(todo)
            }

            override suspend fun insertNoteTag(crossRef: NoteTagCrossRef) {
                tagLinkInserts++
                if (failSecondTagLink && tagLinkInserts == 2) {
                    throw IllegalStateException("模拟第 2 条标签关联写入失败")
                }
                baseDao.insertNoteTag(crossRef)
            }
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = failingDao,
            reminderScheduler = RecordingScheduler(),
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChangedCount++ },
        )

        val n1 = repository.createNoteWithContent("AI 笔记1", "正文")
        val n2 = repository.createNoteWithContent("AI 笔记2", "正文")

        // 1. addTodosToNote 中途失败必须整批回滚
        failSecondTodo = true
        todoInserts = 0
        txEnterCount = 0
        dataChangedCount = 0
        assertTrue(runCatching { repository.addTodosToNote(n1, listOf("待办A", "待办B")) }.isFailure)
        assertEquals(1, txEnterCount)
        assertTrue("失败后不得残留第 1 条待办", baseDao.getTodosForNote(n1).isEmpty())
        assertEquals(0, dataChangedCount)

        // 2. addTagNamesToNote 中途失败必须回滚已新建的孤立标签
        failSecondTodo = false
        failSecondTagLink = true
        tagLinkInserts = 0
        txEnterCount = 0
        assertTrue(runCatching { repository.addTagNamesToNote(n1, listOf("新标签甲", "新标签乙")) }.isFailure)
        assertEquals(1, txEnterCount)
        assertTrue("事务回滚后不得残留孤立标签实体", baseDao.getAllTags().isEmpty())
        assertTrue(baseDao.getNoteWithTodos(n1)?.tags.orEmpty().isEmpty())

        // 3. applyBatchTagSuggestions 跨多篇笔记共用单一事务，第 2 篇失败时整批回滚
        tagLinkInserts = 0
        txEnterCount = 0
        dataChangedCount = 0
        val batchRes = runCatching {
            repository.applyBatchTagSuggestions(
                listOf(
                    BatchTagSuggestion(noteId = n1, tagNames = listOf("批标签1")),
                    BatchTagSuggestion(noteId = n2, tagNames = listOf("批标签2")),
                ),
            )
        }
        assertTrue(batchRes.isFailure)
        assertEquals("批量标签应用必须保持单一外层事务", 1, txEnterCount)
        assertTrue("批量失败后不得残留半提交标签实体", baseDao.getAllTags().isEmpty())
        assertTrue(baseDao.getNoteWithTodos(n1)?.tags.orEmpty().isEmpty())
        assertTrue(baseDao.getNoteWithTodos(n2)?.tags.orEmpty().isEmpty())
        assertEquals(0, dataChangedCount)
    }

    @Test
    fun moveTodoRunsInTransactionUpdatesOnlyChangedPositionsAndRollsBackOnTouchFailure() = runTest {
        val baseDao = FakeNoteDao()
        var txEnterCount = 0
        var failTouch = false
        val updatedBatches = mutableListOf<List<TodoItemEntity>>()
        val trackingDao = object : NoteDao by baseDao {
            override suspend fun runInTransaction(block: suspend () -> Unit) {
                txEnterCount++
                baseDao.runInTransaction(block)
            }

            override suspend fun updateTodos(todos: List<TodoItemEntity>) {
                updatedBatches += todos
                baseDao.updateTodos(todos)
            }

            override suspend fun touchNote(noteId: Long, updatedAt: Long) {
                if (failTouch) {
                    throw IllegalStateException("模拟 touchNote 失败")
                }
                baseDao.touchNote(noteId, updatedAt)
            }
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = trackingDao,
            reminderScheduler = RecordingScheduler(),
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChangedCount++ },
        )

        val noteId = repository.createNoteWithContent("清单排序", "正文")
        repository.addTodosToNote(noteId, listOf("第一项", "第二项", "第三项"))
        val initialTodos = baseDao.getTodosForNote(noteId)
        val firstTodo = initialTodos[0]
        val secondTodo = initialTodos[1]
        val thirdTodo = initialTodos[2]

        // 将第二项下移到第三项：第一项 position 未变，不得出现在 updateTodos 参数中
        txEnterCount = 0
        updatedBatches.clear()
        dataChangedCount = 0
        assertTrue(repository.moveTodo(noteId, secondTodo.id, moveUp = false))
        assertEquals(1, txEnterCount)
        assertEquals(1, updatedBatches.size)
        assertEquals(
            setOf(secondTodo.id, thirdTodo.id),
            updatedBatches.single().map { it.id }.toSet(),
        )
        assertFalse("未变化位置的待办不得被覆盖写入", updatedBatches.single().any { it.id == firstTodo.id })
        assertEquals(listOf("第一项", "第三项", "第二项"), baseDao.getTodosForNote(noteId).map { it.text })
        assertEquals(1, dataChangedCount)

        // touchNote 失败时必须整笔回滚待办顺序且不通知数据变更
        failTouch = true
        dataChangedCount = 0
        assertTrue(runCatching { repository.moveTodo(noteId, thirdTodo.id, moveUp = true) }.isFailure)
        assertEquals(listOf("第一项", "第三项", "第二项"), baseDao.getTodosForNote(noteId).map { it.text })
        assertEquals(0, dataChangedCount)
    }

    @Test
    fun setReminderCompensatesDbOnScheduleFailureAndUsesCommittedStateWithoutStaleCopy() = runTest {
        val baseDao = FakeNoteDao()
        var clearAfterUpdate = false
        val racingDao = object : NoteDao by baseDao {
            override suspend fun updateReminderWithRepeat(
                noteId: Long,
                reminderAt: Long?,
                reminderDone: Boolean,
                reminderRepeat: String,
                updatedAt: Long,
            ) {
                baseDao.updateReminderWithRepeat(noteId, reminderAt, reminderDone, reminderRepeat, updatedAt)
                if (clearAfterUpdate && reminderAt != null) {
                    clearAfterUpdate = false
                    // 模拟并发清除提醒在读回前落库
                    baseDao.updateReminderWithRepeat(noteId, null, true, ReminderRepeatRule.NONE.name, updatedAt + 1)
                }
            }
        }
        val scheduled = mutableListOf<NoteEntity>()
        val canceled = mutableListOf<Long>()
        var failSchedule = false
        var failCancel = false
        val flakyScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) {
                if (failSchedule) {
                    throw SecurityException("模拟精确闹钟权限异常")
                }
                scheduled += note
            }

            override fun cancel(noteId: Long) {
                canceled += noteId
                if (failCancel) {
                    throw IllegalStateException("模拟取消闹钟异常")
                }
            }
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = racingDao,
            reminderScheduler = flakyScheduler,
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChangedCount++ },
        )

        val noteId = repository.createNoteWithContent("提醒一致性测试", "正文")
        val futureTs = System.currentTimeMillis() + 3_600_000L

        // 1. schedule() 抛错时必须 CAS 回滚数据库提醒字段，同时触发 onDataChanged 刷新 UI
        failSchedule = true
        dataChangedCount = 0
        val err = runCatching { repository.setReminder(noteId, futureTs, ReminderRepeatRule.DAILY) }.exceptionOrNull()
        assertTrue(err is SecurityException)
        val rolledBack = requireNotNull(baseDao.getNote(noteId))
        assertNull("调度失败后数据库不得残留未调度提醒", rolledBack.reminderAt)
        assertEquals(ReminderRepeatRule.NONE.name, rolledBack.reminderRepeat)
        assertEquals(1, dataChangedCount)

        // 2. 并发清除竞态：以提交后的真实数据库快照为准，绝不以旧入参构造幽灵调度
        failSchedule = false
        clearAfterUpdate = true
        scheduled.clear()
        canceled.clear()
        repository.setReminder(noteId, futureTs)
        assertTrue("数据库已清除提醒时不得调度旧时间戳", scheduled.isEmpty())
        assertEquals(listOf(noteId), canceled)

        // 3. 清除提醒时 cancel() 抛错不影响数据库清除结果与刷新通知
        failCancel = true
        dataChangedCount = 0
        canceled.clear()
        repository.setReminder(noteId, null)
        assertNull(requireNotNull(baseDao.getNote(noteId)).reminderAt)
        assertEquals(listOf(noteId), canceled)
        assertEquals(1, dataChangedCount)
    }

    @Test
    fun setArchivedBatchAndMoveNotesToTrashRollBackPartialChunksAndIsolateSchedulerErrors() = runTest {
        val baseDao = FakeNoteDao()
        var failSecondArchiveChunk = false
        var archiveChunkCalls = 0
        var failSecondTrashChunk = false
        var trashChunkCalls = 0
        val trackingDao = object : NoteDao by baseDao {
            override suspend fun updateArchivedBatch(noteIds: List<Long>, isArchived: Boolean, updatedAt: Long) {
                archiveChunkCalls++
                if (failSecondArchiveChunk && archiveChunkCalls == 2) {
                    throw IllegalStateException("模拟归档第 2 分片失败")
                }
                baseDao.updateArchivedBatch(noteIds, isArchived, updatedAt)
            }

            override suspend fun moveToTrashBatch(noteIds: List<Long>, deletedAt: Long, updatedAt: Long) {
                trashChunkCalls++
                if (failSecondTrashChunk && trashChunkCalls == 2) {
                    throw IllegalStateException("模拟移入回收站第 2 分片失败")
                }
                baseDao.moveToTrashBatch(noteIds, deletedAt, updatedAt)
            }
        }
        val scheduled = mutableListOf<Long>()
        val canceled = mutableListOf<Long>()
        var failId: Long? = null
        val flakyScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) {
                if (note.id == failId) {
                    throw SecurityException("模拟单条重排异常")
                }
                scheduled += note.id
            }
            override fun cancel(noteId: Long) {
                canceled += noteId
                if (noteId == failId) {
                    throw SecurityException("模拟单条取消异常")
                }
            }
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = trackingDao,
            reminderScheduler = flakyScheduler,
            imageStorage = RecordingImageStorage(),
            onDataChanged = { dataChangedCount++ },
        )

        // 1. 超过 500 条分片失败：全部回滚，零调度副作用
        val ids501 = (1..501).map { idx -> baseDao.insertNote(NoteEntity(title = "批处理_$idx")) }
        failSecondArchiveChunk = true
        archiveChunkCalls = 0
        dataChangedCount = 0
        assertTrue(runCatching { repository.setArchivedBatch(ids501, true) }.isFailure)
        assertTrue(ids501.none { requireNotNull(baseDao.getNote(it)).isArchived })
        assertTrue(canceled.isEmpty())
        assertEquals(0, dataChangedCount)

        failSecondArchiveChunk = false
        failSecondTrashChunk = true
        trashChunkCalls = 0
        assertTrue(runCatching { repository.moveNotesToTrash(ids501) }.isFailure)
        assertTrue(ids501.none { requireNotNull(baseDao.getNote(it)).isTrashed })
        assertTrue(canceled.isEmpty())
        assertEquals(0, dataChangedCount)

        // 2. 提交后单条提醒调度/取消异常不得中断后续笔记的同步与 onDataChanged
        failSecondTrashChunk = false
        val now = System.currentTimeMillis()
        val a1 = baseDao.insertNote(NoteEntity(title = "A1", reminderAt = now + 3_600_000L))
        val a2 = baseDao.insertNote(NoteEntity(title = "A2", reminderAt = now - 86_400_000L, reminderRepeat = ReminderRepeatRule.DAILY.name))
        val a3 = baseDao.insertNote(NoteEntity(title = "A3", reminderAt = now + 7_200_000L))

        failId = a1
        canceled.clear()
        dataChangedCount = 0
        assertEquals(3, repository.setArchivedBatch(listOf(a1, a2, a3), true))
        assertEquals(listOf(a1, a2, a3), canceled)
        assertEquals(1, dataChangedCount)

        scheduled.clear()
        dataChangedCount = 0
        assertEquals(3, repository.setArchivedBatch(listOf(a1, a2, a3), false))
        assertEquals(listOf(a2, a3), scheduled)
        assertTrue("取消归档时过期重复提醒应顺延至未来", requireNotNull(baseDao.getNote(a2)).reminderAt!! > now)
        assertEquals(1, dataChangedCount)

        canceled.clear()
        dataChangedCount = 0
        assertEquals(3, repository.moveNotesToTrash(listOf(a1, a2, a3)))
        assertEquals(listOf(a1, a2, a3), canceled)
        assertEquals(1, dataChangedCount)
    }

    @Test
    fun deleteImageRollsBackOnTouchFailureAndToleratesPostCommitFileDeleteFailure() = runTest {
        val baseDao = FakeNoteDao()
        var failTouch = true
        var txEnterCount = 0
        val trackingDao = object : NoteDao by baseDao {
            override suspend fun runInTransaction(block: suspend () -> Unit) {
                txEnterCount++
                baseDao.runInTransaction(block)
            }

            override suspend fun touchNote(noteId: Long, updatedAt: Long) {
                if (failTouch) {
                    throw IllegalStateException("模拟 touchNote 失败")
                }
                baseDao.touchNote(noteId, updatedAt)
            }
        }
        val deleteAttempts = mutableListOf<String>()
        var failFileDelete = false
        val storage = object : NoteImageStorage {
            override suspend fun copyFromUri(noteId: Long, sourceUri: String): String = sourceUri
            override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
            override suspend fun deleteFile(uriString: String) {
                deleteAttempts += uriString
                if (failFileDelete) {
                    throw IllegalStateException("模拟磁盘删图异常")
                }
            }
            override suspend fun deleteFiles(uriStrings: List<String>) = Unit
        }
        var dataChangedCount = 0
        val repository = MemoRepository(
            dao = trackingDao,
            reminderScheduler = RecordingScheduler(),
            imageStorage = storage,
            onDataChanged = { dataChangedCount++ },
        )

        val noteId = repository.createNoteWithContent("删图事务测试", "正文")
        val uri = "file:///app/note_images/atomic_delete.image"
        baseDao.insertImage(NoteImageEntity(noteId = noteId, uri = uri, position = 0))
        val image = baseDao.getImagesForNote(noteId).single()

        // 1. touchNote 失败：数据库删图必须回滚，且不得删除磁盘文件
        txEnterCount = 0
        dataChangedCount = 0
        assertTrue(runCatching { repository.deleteImage(image) }.isFailure)
        assertEquals(1, txEnterCount)
        assertEquals(1, baseDao.getImagesForNote(noteId).size)
        assertTrue(deleteAttempts.isEmpty())
        assertEquals(0, dataChangedCount)

        // 2. 数据库提交后删磁盘文件抛错：不得把已提交删除误报失败，且应触发刷新回调
        failTouch = false
        failFileDelete = true
        txEnterCount = 0
        dataChangedCount = 0
        repository.deleteImage(image)
        assertEquals(1, txEnterCount)
        assertTrue(baseDao.getImagesForNote(noteId).isEmpty())
        assertEquals(listOf(uri), deleteAttempts)
        assertEquals(1, dataChangedCount)
    }
}
