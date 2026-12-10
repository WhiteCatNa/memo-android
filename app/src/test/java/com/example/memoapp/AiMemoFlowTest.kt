package com.example.memoapp

import com.example.memoapp.ai.AiConnectionTestResult
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.NoteAiAction
import com.example.memoapp.ai.NoteAiResult
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.data.TagEntity
import com.example.memoapp.reminder.ReminderScheduler
import com.example.memoapp.ui.MemoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class AiMemoFlowTest {
    private val testDispatcher = StandardTestDispatcher()

    private class RecordingScheduler : ReminderScheduler {
        val scheduled = mutableListOf<NoteEntity>()
        override fun schedule(note: NoteEntity) {
            scheduled += note
        }

        override fun cancel(noteId: Long) = Unit
    }

    private open class StubAiService : AiMemoService {
        override suspend fun testDeepSeekConnection(settings: AiSettings): AiConnectionTestResult =
            AiConnectionTestResult(model = settings.deepSeekModel, latencyMs = 120L)

        override suspend fun transcribeAudio(audioFile: File, settings: AiSettings): String =
            "明天九点去拿快递，记得买牛奶"

        override suspend fun generateMemoDraft(
            transcript: String,
            existingTagNames: List<String>,
            settings: AiSettings,
            nowMillis: Long,
        ): AiMemoDraft = AiMemoDraft(
            title = "快递与采购",
            body = transcript,
            todos = listOf("拿快递", "买牛奶"),
            tagNames = listOf("生活"),
            reminderAt = nowMillis + 7_200_000L,
        )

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
        ): NoteAiResult {
            onStreamUpdate?.invoke("思考中", true)
            onStreamUpdate?.invoke("润色片段", false)
            return when (action) {
                NoteAiAction.POLISH -> NoteAiResult(action = action, text = "润色：$body")
                NoteAiAction.EXTRACT_TODOS -> NoteAiResult(action = action, suggestedTodos = listOf("整理周报", "发邮件"))
                NoteAiAction.SUGGEST_TAGS -> NoteAiResult(action = action, suggestedTags = listOf("工作", "周报"))
                else -> NoteAiResult(action = action, text = "结果：$title")
            }
        }

        override suspend fun askWorkspace(
            question: String,
            notes: List<NoteWithTodos>,
            settings: AiSettings,
            nowMillis: Long,
            history: List<WorkspaceChatMessage>,
            focusedNoteIds: Set<Long>,
            onStreamUpdate: ((String, Boolean) -> Unit)?,
        ): WorkspaceQaResult {
            val activeCount = notes.count { !it.note.isTrashed }
            onStreamUpdate?.invoke("共有 $activeCount 篇有效备忘录", false)
            return WorkspaceQaResult(
                answer = "共有 $activeCount 篇有效备忘录",
                referencedNoteIds = notes.firstOrNull { !it.note.isTrashed }?.let { listOf(it.note.id) } ?: emptyList(),
            )
        }

        override suspend fun generateDailyBrief(
            notes: List<NoteWithTodos>,
            settings: AiSettings,
            nowMillis: Long,
        ): AiMemoDraft = AiMemoDraft(
            title = "今日行动简报",
            body = "共汇总 ${notes.size} 篇记录",
            todos = listOf("完成优先事项"),
            tagNames = listOf("简报"),
        )

        override suspend fun summarizeSelectedNotes(
            notes: List<NoteWithTodos>,
            allTagNames: List<String>,
            settings: AiSettings,
            nowMillis: Long,
        ): AiMemoDraft = AiMemoDraft(
            title = "合并汇总（${notes.size} 篇）",
            body = notes.joinToString("\n") { it.note.title },
            todos = listOf("核对细节"),
            tagNames = listOf("汇总"),
        )

        override suspend fun suggestBatchTags(
            notes: List<NoteWithTodos>,
            allTagNames: List<String>,
            settings: AiSettings,
        ): List<BatchTagSuggestion> = notes.map {
            BatchTagSuggestion(noteId = it.note.id, tagNames = listOf("工作"))
        }

        override suspend fun analyzeImageBytes(
            imageBytes: ByteArray,
            mimeType: String,
            prompt: String,
            settings: AiSettings,
        ): String = "OCR 识别内容"
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun createNoteFromAiDraftReusesExistingTagsCreatesNewAndSchedulesFutureReminder() = runTest {
        val dao = FakeNoteDao()
        val existingTagId = dao.insertTag(TagEntity(name = "工作"))
        val scheduler = RecordingScheduler()
        val repository = MemoRepository(dao = dao, reminderScheduler = scheduler)
        val futureReminder = System.currentTimeMillis() + 3_600_000L

        val noteId = repository.createNoteFromAiDraft(
            AiMemoDraft(
                title = "语音速记测试",
                body = "下午沟通需求细节",
                todos = listOf("整理原型图", "发会议纪要"),
                tagNames = listOf("工作", "紧急"),
                reminderAt = futureReminder,
            ),
        )

        val saved = dao.getAllNotesWithTodos().single { it.note.id == noteId }
        assertEquals("语音速记测试", saved.note.title)
        assertEquals(listOf("整理原型图", "发会议纪要"), saved.todos.map { it.text })
        assertEquals(setOf("工作", "紧急"), saved.tags.map { it.name }.toSet())
        assertTrue(saved.tags.any { it.id == existingTagId && it.name == "工作" })
        assertEquals(listOf(noteId), scheduler.scheduled.map { it.id })
    }

    @Test
    fun createNoteFromAiDraftDropsPastReminderAndRepositoryMergesTodosAndTags() = runTest {
        val dao = FakeNoteDao()
        val scheduler = RecordingScheduler()
        val repository = MemoRepository(dao = dao, reminderScheduler = scheduler)
        val pastReminder = System.currentTimeMillis() - 60_000L

        val noteId = repository.createNoteFromAiDraft(
            AiMemoDraft(
                title = "过期提醒测试",
                body = "仅记录正文",
                todos = listOf("已有任务"),
                tagNames = listOf("生活"),
                reminderAt = pastReminder,
            ),
        )
        val saved = requireNotNull(dao.getNote(noteId))
        assertNull(saved.reminderAt)
        assertTrue(saved.reminderDone)
        assertTrue(scheduler.scheduled.isEmpty())

        val addedTodos = repository.addTodosToNote(noteId, listOf("已有任务", "新增任务"))
        assertEquals(1, addedTodos)
        assertEquals(listOf("已有任务", "新增任务"), dao.getTodosForNote(noteId).map { it.text })

        val addedTags = repository.addTagNamesToNote(noteId, listOf("生活", "工作"))
        assertEquals(1, addedTags)
        val noteWithTags = requireNotNull(dao.getNoteWithTodos(noteId))
        assertEquals(setOf("生活", "工作"), noteWithTags.tags.map { it.name }.toSet())
    }

    @Test
    fun viewModelExecutesVoiceSingleNoteWorkspaceAndBatchAiFlows() = runTest(testDispatcher) {
        val dao = FakeNoteDao()
        val prefs = InMemoryMemoPreferences()
        val repository = MemoRepository(dao = dao, reminderScheduler = RecordingScheduler())
        val viewModel = MemoViewModel(
            repository = repository,
            saveDebounceMs = 50L,
            preferences = prefs,
            aiMemoService = StubAiService(),
        )

        viewModel.updateAiSettings(
            AiSettings(
                deepSeekApiKey = "  sk-ds-123  ",
                deepSeekBaseUrl = "   ",
                deepSeekModel = "  deepseek-chat ",
                sttApiKey = " sk-stt-456 ",
                visionApiKey = " sk-vis-789 ",
            ),
        )
        assertEquals("sk-ds-123", viewModel.aiSettings.value.deepSeekApiKey)
        assertEquals("sk-vis-789", prefs.getAiSettings().visionApiKey)

        var connResult: AiConnectionTestResult? = null
        viewModel.testDeepSeekConnection(onSuccess = { connResult = it }, onError = { throw it })
        advanceUntilIdle()
        assertEquals(120L, requireNotNull(connResult).latencyMs)

        val tempAudio = File.createTempFile("voice_test_", ".m4a").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        var transcribed = ""
        viewModel.transcribeVoiceAudio(tempAudio, onSuccess = { transcribed = it }, onError = { throw it })
        advanceUntilIdle()
        assertEquals("明天九点去拿快递，记得买牛奶", transcribed)
        assertFalse(tempAudio.exists())

        var generatedDraft: AiMemoDraft? = null
        viewModel.generateAiMemoDraft(transcribed, onSuccess = { generatedDraft = it }, onError = { throw it })
        advanceUntilIdle()
        var createdId1 = 0L
        viewModel.saveAiMemoDraft(requireNotNull(generatedDraft)) { createdId1 = it }
        advanceUntilIdle()

        val activeCollectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.allActiveNotes.collect()
        }

        val createdId2 = repository.createNoteWithContent("项目周会", "讨论进展")
        val archivedId = repository.createNoteWithContent("归档参考", "历史资料")
        repository.setArchived(archivedId, archived = true)
        advanceUntilIdle()
        assertEquals(3, viewModel.allActiveNotes.value.size)

        repository.moveNoteToTrash(archivedId)
        advanceUntilIdle()
        assertEquals(2, viewModel.allActiveNotes.value.size)

        fun awaitAsync(trigger: (() -> Unit) -> Unit) {
            val latch = CountDownLatch(1)
            trigger { latch.countDown() }
            val deadline = System.currentTimeMillis() + 5_000L
            while (latch.count > 0 && System.currentTimeMillis() < deadline) {
                advanceUntilIdle()
                Thread.sleep(10)
            }
            assertTrue("异步回调超时", latch.await(100, TimeUnit.MILLISECONDS))
        }

        val streamedChunks = mutableListOf<String>()
        var qaResult: WorkspaceQaResult? = null
        awaitAsync { done ->
            viewModel.askWorkspaceAi(
                question = "汇总",
                onStreamUpdate = { text, _ -> if (text.isNotEmpty()) streamedChunks += text },
                onSuccess = {
                    qaResult = it
                    done()
                },
                onError = { throw it },
            )
        }
        assertEquals("共有 2 篇有效备忘录", requireNotNull(qaResult).answer)
        assertTrue(streamedChunks.contains("共有 2 篇有效备忘录"))
        activeCollectJob.cancel()

        var briefDraft: AiMemoDraft? = null
        awaitAsync { done ->
            viewModel.generateDailyBriefAi(
                onSuccess = {
                    briefDraft = it
                    done()
                },
                onError = { throw it },
            )
        }
        assertEquals("今日行动简报", requireNotNull(briefDraft).title)

        var batchSummary: AiMemoDraft? = null
        awaitAsync { done ->
            viewModel.summarizeNotesBatchAi(
                noteIds = listOf(createdId1, createdId2),
                onSuccess = {
                    batchSummary = it
                    done()
                },
                onError = { throw it },
            )
        }
        assertEquals("合并汇总（2 篇）", requireNotNull(batchSummary).title)

        var suggestions: List<BatchTagSuggestion> = emptyList()
        awaitAsync { done ->
            viewModel.suggestBatchTagsAi(
                noteIds = listOf(createdId1, createdId2),
                onSuccess = {
                    suggestions = it
                    done()
                },
                onError = { throw it },
            )
        }
        var taggedCount = 0
        viewModel.applyBatchTagSuggestions(suggestions) { taggedCount = it }
        advanceUntilIdle()
        assertEquals(2, taggedCount)
    }

    @Test
    fun cancellingNoteAiJobSuppressesLateStreamUpdatesAndErrors() = runTest(testDispatcher) {
        val lateEmissionGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var lateCallbackAttempted = false
        val slowStub = object : StubAiService() {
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
            ): NoteAiResult {
                onStreamUpdate?.invoke("首段输出", false)
                try {
                    lateEmissionGate.await()
                } finally {
                    lateCallbackAttempted = true
                    onStreamUpdate?.invoke("取消后迟到片段", false)
                }
                return NoteAiResult(action = action, text = "完整输出")
            }
        }
        val viewModel = MemoViewModel(
            repository = MemoRepository(dao = FakeNoteDao(), reminderScheduler = RecordingScheduler()),
            preferences = InMemoryMemoPreferences(),
            aiMemoService = slowStub,
        )
        val receivedChunks = mutableListOf<String>()
        var successCalled = false
        var errorCalled = false

        val job = viewModel.runNoteAiAction(
            action = NoteAiAction.POLISH,
            title = "标题",
            body = "正文",
            existingTodos = emptyList(),
            existingNoteTags = emptyList(),
            onStreamUpdate = { chunk, _ -> receivedChunks += chunk },
            onSuccess = { successCalled = true },
            onError = { errorCalled = true },
        )
        advanceUntilIdle()
        assertEquals(listOf("首段输出"), receivedChunks)

        job.cancel()
        advanceUntilIdle()
        assertTrue(lateCallbackAttempted)
        assertEquals(listOf("首段输出"), receivedChunks)
        assertFalse(successCalled)
        assertFalse(errorCalled)
    }

    @Test
    fun multiTurnWorkspaceChatIncludesHistoryAndTrashedNotes() = runTest(testDispatcher) {
        val dao = FakeNoteDao()
        val repository = MemoRepository(dao = dao, reminderScheduler = RecordingScheduler())
        val activeId = repository.createNoteWithContent("发布会准备", "核对文档")
        val trashedId = repository.createNoteWithContent("旧版方案", "回收站待恢复")
        repository.moveNoteToTrash(trashedId)

        val capturedNotesPerTurn = mutableListOf<List<com.example.memoapp.data.NoteWithTodos>>()
        val capturedHistories = mutableListOf<List<com.example.memoapp.ai.WorkspaceChatMessage>>()
        val multiTurnStub = object : StubAiService() {
            override suspend fun askWorkspace(
                question: String,
                notes: List<com.example.memoapp.data.NoteWithTodos>,
                settings: AiSettings,
                nowMillis: Long,
                history: List<com.example.memoapp.ai.WorkspaceChatMessage>,
                focusedNoteIds: Set<Long>,
                onStreamUpdate: ((String, Boolean) -> Unit)?,
            ): WorkspaceQaResult {
                capturedNotesPerTurn += notes
                capturedHistories += history
                return WorkspaceQaResult(
                    answer = "收到：$question",
                    referencedNoteIds = listOf(activeId, trashedId),
                )
            }
        }

        val viewModel = MemoViewModel(
            repository = repository,
            preferences = InMemoryMemoPreferences(),
            aiMemoService = multiTurnStub,
        )

        fun awaitIoCall(trigger: (done: () -> Unit) -> Unit) {
            val latch = CountDownLatch(1)
            trigger { latch.countDown() }
            val deadline = System.currentTimeMillis() + 5_000L
            while (latch.count > 0 && System.currentTimeMillis() < deadline) {
                advanceUntilIdle()
                if (latch.count > 0) Thread.sleep(10)
            }
            assertEquals("Timed out waiting for async ViewModel call", 0L, latch.count)
        }

        awaitIoCall { done ->
            viewModel.askWorkspaceAi(
                question = "查一下全部笔记",
                onSuccess = { done() },
                onError = { throw it },
            )
        }

        assertEquals(1, capturedNotesPerTurn.size)
        assertTrue(capturedNotesPerTurn[0].any { it.note.id == trashedId && it.note.isTrashed })
        assertTrue(capturedHistories[0].isEmpty())
        assertEquals(2, viewModel.workspaceChatMessages.value.size)

        awaitIoCall { done ->
            viewModel.askWorkspaceAi(
                question = "继续整理",
                onSuccess = { done() },
                onError = { throw it },
            )
        }

        assertEquals(2, capturedHistories[1].size)
        assertEquals("查一下全部笔记", capturedHistories[1][0].content)
        assertEquals(4, viewModel.workspaceChatMessages.value.size)

        viewModel.clearWorkspaceChatHistory()
        assertTrue(viewModel.workspaceChatMessages.value.isEmpty())
    }

    @Test
    fun executeWorkspaceAiActionsAppliesAllTwelveOperationsAndSpeechSettings() = runTest(testDispatcher) {
        val dao = FakeNoteDao()
        val repository = MemoRepository(dao = dao, reminderScheduler = RecordingScheduler())
        val editTargetId = repository.createNoteWithContent("初始标题", "初始正文")
        repository.addTodosToNote(editTargetId, listOf("确认场地"))
        repository.addTagNamesToNote(editTargetId, listOf("旧标签"))

        val archiveTargetId = repository.createNoteWithContent("归档测试", "内容")
        val trashTargetId = repository.createNoteWithContent("删除测试", "内容")
        val restoreTargetId = repository.createNoteWithContent("恢复测试", "内容")
        repository.moveNoteToTrash(restoreTargetId)

        val plannedActions = listOf(
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.CREATE_NOTE,
                title = "AI 新建笔记",
                body = "由对话自动创建",
                todos = listOf("首条待办"),
                tags = listOf("项目"),
                summary = "创建新笔记",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.UPDATE_NOTE,
                noteId = editTargetId,
                title = "更新后标题",
                body = "更新后正文",
                summary = "更新正文",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.APPEND_NOTE,
                noteId = editTargetId,
                body = "追加补充段",
                summary = "追加正文",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.ADD_TODOS,
                noteId = editTargetId,
                todos = listOf("新增待办"),
                summary = "添加待办",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.TOGGLE_TODO,
                noteId = editTargetId,
                todoText = "确认场地",
                todoDone = true,
                summary = "完成确认场地待办",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.ADD_TAGS,
                noteId = editTargetId,
                tags = listOf("高优"),
                summary = "添加高优标签",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.REMOVE_TAGS,
                noteId = editTargetId,
                tags = listOf("旧标签"),
                summary = "移除旧标签",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.SET_PINNED,
                noteId = editTargetId,
                flagValue = true,
                summary = "置顶",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.SET_REMINDER,
                noteId = editTargetId,
                reminderAt = 1_900_000_000_000L,
                summary = "设置提醒",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.SET_ARCHIVED,
                noteId = archiveTargetId,
                flagValue = true,
                summary = "归档",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.MOVE_TO_TRASH,
                noteId = trashTargetId,
                summary = "移入回收站",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.RESTORE_NOTE,
                noteId = restoreTargetId,
                summary = "恢复笔记",
            ),
        )

        val actionStub = object : StubAiService() {
            override suspend fun askWorkspace(
                question: String,
                notes: List<com.example.memoapp.data.NoteWithTodos>,
                settings: AiSettings,
                nowMillis: Long,
                history: List<com.example.memoapp.ai.WorkspaceChatMessage>,
                focusedNoteIds: Set<Long>,
                onStreamUpdate: ((String, Boolean) -> Unit)?,
            ): WorkspaceQaResult = WorkspaceQaResult(
                answer = "请确认执行全部操作。",
                referencedNoteIds = listOf(editTargetId),
                actions = plannedActions,
            )
        }

        val viewModel = MemoViewModel(
            repository = repository,
            preferences = InMemoryMemoPreferences(),
            aiMemoService = actionStub,
        )

        viewModel.updateAiSettings(
            AiSettings(ttsAutoSpeak = true, ttsSpeechRate = 1.25f),
        )
        assertTrue(viewModel.aiSettings.value.ttsAutoSpeak)
        assertEquals(1.25f, viewModel.aiSettings.value.ttsSpeechRate, 0.001f)

        fun awaitIoCall(trigger: (done: () -> Unit) -> Unit) {
            val latch = CountDownLatch(1)
            trigger { latch.countDown() }
            val deadline = System.currentTimeMillis() + 5_000L
            while (latch.count > 0 && System.currentTimeMillis() < deadline) {
                advanceUntilIdle()
                if (latch.count > 0) Thread.sleep(10)
            }
            assertEquals("Timed out waiting for async ViewModel call", 0L, latch.count)
        }

        awaitIoCall { done ->
            viewModel.askWorkspaceAi(
                question = "批量整理这些备忘录",
                onSuccess = { done() },
                onError = { throw it },
            )
        }

        val assistantMessage = viewModel.workspaceChatMessages.value.last()
        var execResult: com.example.memoapp.ai.WorkspaceActionExecutionResult? = null
        awaitIoCall { done ->
            viewModel.executeWorkspaceAiActions(
                messageId = assistantMessage.id,
                actions = assistantMessage.actions,
                onCompleted = {
                    execResult = it
                    done()
                },
                onError = { throw it },
            )
        }

        assertEquals(12, execResult?.appliedCount)
        assertEquals(1, execResult?.createdNoteIds?.size)
        val updatedMessage = viewModel.workspaceChatMessages.value.last()
        assertTrue(updatedMessage.actionsApplied)
        assertFalse(updatedMessage.executionSummary.isNullOrBlank())

        val updatedNote = dao.getNoteWithTodos(editTargetId)!!
        assertEquals("更新后标题", updatedNote.note.title)
        assertTrue(updatedNote.note.body.contains("更新后正文"))
        assertTrue(updatedNote.note.body.contains("追加补充段"))
        assertTrue(updatedNote.note.isPinned)
        assertEquals(1_900_000_000_000L, updatedNote.note.reminderAt)
        assertTrue(updatedNote.todos.any { it.text == "确认场地" && it.isDone })
        assertTrue(updatedNote.todos.any { it.text == "新增待办" && !it.isDone })

        val activeTags = dao.observeNotes("", 0, null).first()
            .first { it.note.id == editTargetId }
            .tags.map { it.name }
        assertTrue("高优" in activeTags)
        assertFalse("旧标签" in activeTags)

        assertTrue(dao.getNoteWithTodos(archiveTargetId)!!.note.isArchived)
        assertTrue(dao.getNoteWithTodos(trashTargetId)!!.note.isTrashed)
        assertFalse(dao.getNoteWithTodos(restoreTargetId)!!.note.isTrashed)
    }

    @Test
    fun executeExtendedWorkspaceActionsAndFocusedScopeModifyArbitraryContent() = runTest(testDispatcher) {
        val dao = FakeNoteDao()
        val repository = MemoRepository(dao = dao, reminderScheduler = RecordingScheduler())
        val mainId = repository.createNoteWithContent("出差准备", "携带身份证，高铁票下午两点发车，记得带咖啡和咖啡杯。")
        repository.addTodosToNote(mainId, listOf("订酒店", "打印行程"))
        repository.addTagNamesToNote(mainId, listOf("旧标签"))

        val secondId = repository.createNoteWithContent("客户拜访", "准备合同与样品。")
        repository.addTodosToNote(secondId, listOf("带名片"))
        repository.addTagNamesToNote(secondId, listOf("商务"))

        val clearId = repository.createNoteWithContent("待清空", "这是旧正文")
        val deleteId = repository.createNoteWithContent("永久清理", "不要保留")

        var capturedFocus: Set<Long> = emptySet()
        val stub = object : StubAiService() {
            override suspend fun askWorkspace(
                question: String,
                notes: List<com.example.memoapp.data.NoteWithTodos>,
                settings: AiSettings,
                nowMillis: Long,
                history: List<WorkspaceChatMessage>,
                focusedNoteIds: Set<Long>,
                onStreamUpdate: ((String, Boolean) -> Unit)?,
            ): WorkspaceQaResult {
                capturedFocus = focusedNoteIds
                return WorkspaceQaResult(answer = "收到指令", referencedNoteIds = focusedNoteIds.toList())
            }
        }

        val viewModel = MemoViewModel(
            repository = repository,
            preferences = InMemoryMemoPreferences(),
            aiMemoService = stub,
        )
        viewModel.updateAiSettings(AiSettings(aiAutoExecuteActions = true))
        assertTrue(viewModel.aiSettings.value.aiAutoExecuteActions)

        val latch = CountDownLatch(1)
        viewModel.askWorkspaceAi(
            question = "只改出差准备这一条",
            focusedNoteIds = setOf(mainId),
            onSuccess = { latch.countDown() },
            onError = { throw it },
        )
        while (latch.count > 0) {
            advanceUntilIdle()
            if (latch.count > 0) Thread.sleep(10)
        }
        assertEquals(setOf(mainId), capturedFocus)

        val actions = listOf(
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.PREPEND_NOTE,
                noteId = mainId,
                body = "【重要更新】",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.REPLACE_TEXT,
                noteId = mainId,
                findText = "咖啡",
                replaceText = "矿泉水",
                replaceAll = true,
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.UPDATE_TODO,
                noteId = mainId,
                todoText = "订酒店",
                newTodoText = "预订全季酒店",
                todoDone = true,
                todoDoneSpecified = true,
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.DELETE_TODO,
                noteId = mainId,
                todoText = "打印行程",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.SET_ALL_TODOS_DONE,
                noteId = secondId,
                flagValue = true,
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.REPLACE_TAGS,
                noteId = mainId,
                tags = listOf("差旅", "高铁"),
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.DUPLICATE_NOTE,
                noteId = mainId,
                title = "出差模板",
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.MERGE_NOTES,
                sourceNoteIds = listOf(mainId, secondId),
                title = "出差与拜访总览",
                flagValue = true,
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.UPDATE_NOTE,
                noteId = clearId,
                clearBody = true,
            ),
            com.example.memoapp.ai.WorkspaceAiAction(
                type = com.example.memoapp.ai.WorkspaceAiActionType.DELETE_PERMANENTLY,
                noteId = deleteId,
            ),
        )

        var execResult: com.example.memoapp.ai.WorkspaceActionExecutionResult? = null
        val execLatch = CountDownLatch(1)
        viewModel.executeWorkspaceAiActions(
            messageId = viewModel.workspaceChatMessages.value.last().id,
            actions = actions,
            onCompleted = {
                execResult = it
                execLatch.countDown()
            },
            onError = { throw it },
        )
        while (execLatch.count > 0) {
            advanceUntilIdle()
            if (execLatch.count > 0) Thread.sleep(10)
        }

        assertEquals(10, execResult?.appliedCount)
        assertEquals(2, execResult?.createdNoteIds?.size)

        val editedMain = dao.getNoteWithTodos(mainId)!!
        assertTrue(editedMain.note.body.startsWith("【重要更新】"))
        assertTrue(editedMain.note.body.contains("矿泉水和矿泉水杯"))
        assertFalse(editedMain.note.body.contains("咖啡"))
        assertTrue(editedMain.note.isArchived) // archived by MERGE_NOTES archive_sources=true
        assertEquals(listOf("预订全季酒店"), editedMain.todos.map { it.text })
        assertTrue(editedMain.todos.single().isDone)
        assertEquals(listOf("差旅", "高铁"), editedMain.tags.map { it.name })

        val clearedNote = dao.getNoteWithTodos(clearId)!!
        assertEquals("待清空", clearedNote.note.title)
        assertEquals("", clearedNote.note.body)

        assertEquals(null, dao.getNoteWithTodos(deleteId))

        val mergedNote = dao.getNoteWithTodos(execResult!!.createdNoteIds[1])!!
        assertEquals("出差与拜访总览", mergedNote.note.title)
        assertTrue(mergedNote.todos.any { it.text == "带名片" })
    }
}
