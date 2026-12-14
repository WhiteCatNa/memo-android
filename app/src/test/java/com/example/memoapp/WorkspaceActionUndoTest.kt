package com.example.memoapp

import com.example.memoapp.ai.AiConnectionTestResult
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.NoteAiAction
import com.example.memoapp.ai.NoteAiResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.reminder.ReminderScheduler
import com.example.memoapp.ui.MemoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class WorkspaceActionUndoTest {

    private class NoOpScheduler : ReminderScheduler {
        override fun schedule(note: NoteEntity) = Unit
        override fun cancel(noteId: Long) = Unit
    }

    @Test
    fun undoRestoresUpdatedNotesTodosTagsAndRemovesCreatedNotes() = runTest {
        val dao = FakeNoteDao()
        val repo = MemoRepository(dao = dao, reminderScheduler = NoOpScheduler())

        val origId = repo.createNoteWithContent("原标题", "原正文")
        repo.addTodosToNote(origId, listOf("原有待办"))
        repo.addTagNamesToNote(origId, listOf("工作"))

        val actions = listOf(
            WorkspaceAiAction(
                type = WorkspaceAiActionType.UPDATE_NOTE,
                noteId = origId,
                title = "AI改后标题",
                body = "AI改后正文",
                todos = listOf("AI新增待办"),
            ),
            WorkspaceAiAction(
                type = WorkspaceAiActionType.SET_PINNED,
                noteId = origId,
                flagValue = true,
            ),
            WorkspaceAiAction(
                type = WorkspaceAiActionType.REPLACE_TAGS,
                noteId = origId,
                tags = listOf("新标签"),
            ),
            WorkspaceAiAction(
                type = WorkspaceAiActionType.CREATE_NOTE,
                title = "AI新建笔记",
                body = "临时内容",
            ),
        )

        val (result, snapshot) = repo.executeWorkspaceAiActionsWithSnapshot(messageId = 10L, actions = actions)
        assertEquals(4, result.appliedCount)
        assertNotNull(snapshot)
        assertEquals(1, result.createdNoteIds.size)
        val createdId = result.createdNoteIds.first()
        assertEquals("AI改后标题", dao.getNote(origId)?.title)
        assertTrue(dao.getNote(origId)?.isPinned == true)
        assertNotNull(dao.getNote(createdId))

        val reverted = repo.undoWorkspaceAiActions(snapshot!!)
        assertTrue(reverted >= 2)
        assertNull("Created note should be deleted on undo", dao.getNote(createdId))
        val restored = dao.getNoteWithTodos(origId)!!
        assertEquals("原标题", restored.note.title)
        assertEquals("原正文", restored.note.body)
        assertFalse(restored.note.isPinned)
        assertEquals(listOf("原有待办"), restored.todos.map { it.text })
        assertEquals(listOf("工作"), restored.tags.map { it.name })
    }

    @Test
    fun permanentDeleteActionProducesNullUndoSnapshot() = runTest {
        val dao = FakeNoteDao()
        val repo = MemoRepository(dao = dao, reminderScheduler = NoOpScheduler())
        val noteId = repo.createNoteWithContent("待删", "内容")

        val (result, snapshot) = repo.executeWorkspaceAiActionsWithSnapshot(
            messageId = 11L,
            actions = listOf(
                WorkspaceAiAction(
                    type = WorkspaceAiActionType.DELETE_PERMANENTLY,
                    noteId = noteId,
                ),
            ),
        )
        assertEquals(1, result.appliedCount)
        assertNull(snapshot)
        assertNull(dao.getNote(noteId))
    }

    @Test
    fun undoFiltersDeletedTagIdsAndRestoresManuallyDeletedNote() = runTest {
        val dao = FakeNoteDao()
        val repo = MemoRepository(dao = dao, reminderScheduler = NoOpScheduler())

        val noteId = repo.createNoteWithContent("原笔记", "原内容")
        repo.addTodosToNote(noteId, listOf("待办1"))
        repo.addTagNamesToNote(noteId, listOf("保留标签", "稍后删掉的标签"))

        val deletedTag = dao.getAllTags().first { it.name == "稍后删掉的标签" }

        val (result, snapshot) = repo.executeWorkspaceAiActionsWithSnapshot(
            messageId = 20L,
            actions = listOf(
                WorkspaceAiAction(
                    type = WorkspaceAiActionType.UPDATE_NOTE,
                    noteId = noteId,
                    title = "AI 改写后",
                ),
            ),
        )
        assertEquals(1, result.appliedCount)
        assertNotNull(snapshot)

        // 用户在撤销前删除了其中一个标签，并手动彻底删除了该笔记
        repo.deleteTag(deletedTag)
        repo.deleteNote(noteId)
        assertNull(dao.getNote(noteId))

        // 撤销应安全恢复笔记，并仅挂载仍存在的标签（不触发外键约束崩溃）
        val reverted = repo.undoWorkspaceAiActions(snapshot!!)
        assertEquals(1, reverted)
        val restored = dao.getNoteWithTodos(noteId)
        assertNotNull(restored)
        assertEquals("原笔记", restored!!.note.title)
        assertEquals("原内容", restored.note.body)
        assertEquals(listOf("待办1"), restored.todos.map { it.text })
        assertEquals(listOf("保留标签"), restored.tags.map { it.name })
    }

    @Test
    fun executeWorkspaceAiActionsSkipsArchivedAndPastReminders() = runTest {
        val dao = FakeNoteDao()
        val scheduled = mutableListOf<NoteEntity>()
        val repo = MemoRepository(
            dao = dao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) {
                    scheduled += note
                }

                override fun cancel(noteId: Long) = Unit
            },
        )
        val archivedId = repo.createNoteWithContent("归档笔记", "正文")
        repo.setArchived(archivedId, true)
        val activeId = repo.createNoteWithContent("活跃笔记", "正文")
        val now = System.currentTimeMillis()

        val result = repo.executeWorkspaceAiActions(
            listOf(
                WorkspaceAiAction(
                    type = WorkspaceAiActionType.SET_REMINDER,
                    noteId = archivedId,
                    reminderAt = now + 3_600_000L,
                ),
                WorkspaceAiAction(
                    type = WorkspaceAiActionType.SET_REMINDER,
                    noteId = activeId,
                    reminderAt = now - 60_000L,
                ),
            ),
        )
        assertEquals(0, result.appliedCount)
        assertTrue(scheduled.isEmpty())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun viewModelRollsBackOrphanUserMessageOnAiErrorAndBlocksDuplicateExecuteAndUndo() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val dao = FakeNoteDao()
            val repo = MemoRepository(dao = dao, reminderScheduler = NoOpScheduler())
            val noteId = repo.createNoteWithContent("初始标题", "初始正文")

            var shouldFailQa = true
            val stubService = object : AiMemoService {
                override suspend fun testDeepSeekConnection(settings: AiSettings) =
                    AiConnectionTestResult("mock", 10L)
                override suspend fun transcribeAudio(audioFile: File, settings: AiSettings) = ""
                override suspend fun generateMemoDraft(transcript: String, existingTagNames: List<String>, settings: AiSettings, nowMillis: Long) =
                    AiMemoDraft("t", "b")
                override suspend fun runNoteAction(
                    action: NoteAiAction,
                    title: String,
                    body: String,
                    existingTodos: List<String>,
                    existingNoteTags: List<String>,
                    allTagNames: List<String>,
                    customPrompt: String,
                    settings: AiSettings,
                    nowMillis: Long,
                    onStreamUpdate: ((String, Boolean) -> Unit)?,
                ) = NoteAiResult(action)
                override suspend fun askWorkspace(
                    question: String,
                    notes: List<NoteWithTodos>,
                    settings: AiSettings,
                    nowMillis: Long,
                    history: List<WorkspaceChatMessage>,
                    focusedNoteIds: Set<Long>,
                    onStreamUpdate: ((String, Boolean) -> Unit)?,
                ): WorkspaceQaResult {
                    if (shouldFailQa) throw IllegalStateException("未配置 API Key")
                    return WorkspaceQaResult(
                        answer = "已准备修改",
                        actions = listOf(
                            WorkspaceAiAction(
                                type = WorkspaceAiActionType.UPDATE_NOTE,
                                noteId = noteId,
                                title = "AI 修改标题",
                            ),
                        ),
                    )
                }
                override suspend fun generateDailyBrief(notes: List<NoteWithTodos>, settings: AiSettings, nowMillis: Long) =
                    AiMemoDraft("t", "b")
                override suspend fun summarizeSelectedNotes(notes: List<NoteWithTodos>, allTagNames: List<String>, settings: AiSettings, nowMillis: Long) =
                    AiMemoDraft("t", "b")
                override suspend fun suggestBatchTags(notes: List<NoteWithTodos>, allTagNames: List<String>, settings: AiSettings) =
                    emptyList<BatchTagSuggestion>()
                override suspend fun analyzeImageBytes(imageBytes: ByteArray, mimeType: String, prompt: String, settings: AiSettings) = ""
            }

            val vm = MemoViewModel(
                repository = repo,
                saveDebounceMs = 500L,
                preferences = InMemoryMemoPreferences(),
                aiMemoService = stubService,
            )

            fun awaitCallback(trigger: (() -> Unit) -> Unit) {
                val latch = CountDownLatch(1)
                trigger { latch.countDown() }
                val deadline = System.currentTimeMillis() + 5_000L
                while (latch.count > 0 && System.currentTimeMillis() < deadline) {
                    advanceUntilIdle()
                    if (latch.count > 0) Thread.sleep(10)
                }
                assertTrue("回调超时", latch.await(100, TimeUnit.MILLISECONDS))
            }

            // 1. 请求失败时应回滚孤儿 user 消息，不污染后续多轮对话
            var failedErr: Throwable? = null
            awaitCallback { done ->
                vm.askWorkspaceAi(
                    question = "帮我改标题",
                    onSuccess = { done() },
                    onError = {
                        failedErr = it
                        done()
                    },
                )
            }
            assertNotNull(failedErr)
            assertTrue("失败后不应残留孤儿 user 消息", vm.workspaceChatMessages.value.isEmpty())

            // 2. 请求成功 + 挂起草稿应在执行前刷盘，不被防抖任务覆盖
            shouldFailQa = false
            awaitCallback { done ->
                vm.askWorkspaceAi(
                    question = "帮我改标题",
                    onSuccess = { done() },
                    onError = { throw it },
                )
            }
            val msg = vm.workspaceChatMessages.value.last()
            vm.scheduleNoteContentSave(noteId, "未落盘旧草稿", "未落盘正文")

            awaitCallback { done ->
                vm.executeWorkspaceAiActions(
                    messageId = msg.id,
                    actions = msg.actions,
                    onCompleted = { done() },
                    onError = { throw it },
                )
            }
            advanceUntilIdle()
            assertEquals("AI 修改标题", dao.getNote(noteId)?.title)

            // 3. 重复执行同一 messageId 应被拦截
            var dupExecError: Throwable? = null
            vm.executeWorkspaceAiActions(
                messageId = msg.id,
                actions = msg.actions,
                onError = { dupExecError = it },
            )
            assertNotNull(dupExecError)

            // 4. 首次撤销成功，再次撤销被拦截
            awaitCallback { done ->
                vm.undoWorkspaceAiActions(
                    messageId = msg.id,
                    onCompleted = { done() },
                    onError = { throw it },
                )
            }
            assertEquals("未落盘旧草稿", dao.getNote(noteId)?.title)

            var dupUndoError: Throwable? = null
            vm.undoWorkspaceAiActions(
                messageId = msg.id,
                onError = { dupUndoError = it },
            )
            assertNotNull(dupUndoError)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
