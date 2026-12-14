package com.example.memoapp.ui

import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.WorkspaceActionExecutionResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceChatCodec
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.MemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.WorkspaceUndoSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * 全局素笺 AI 工作台对话、批量动作执行与事务级撤销协调器。
 */
internal class MemoWorkspaceCoordinator(
    private val scope: CoroutineScope,
    private val repository: MemoRepository,
    private val preferences: MemoPreferences,
    private val aiMemoService: AiMemoService,
    private val getAiSettings: () -> AiSettings,
    private val flushPendingDrafts: suspend () -> Unit,
) {
    private val stateLock = Any()
    private val workspaceChatMessagesState = MutableStateFlow(
        WorkspaceChatCodec.decode(preferences.getWorkspaceChatHistoryJson()),
    )
    private val workspaceUndoSnapshots = LinkedHashMap<Long, WorkspaceUndoSnapshot>()
    private val inFlightWorkspaceActionMsgIds = mutableSetOf<Long>()
    private val activeAskJobs = mutableSetOf<Job>()
    private val workspaceActionMutex = Mutex()
    private val askWorkspaceMutex = Mutex()
    private var historyEpoch = 0L
    private var nextChatMessageId = (workspaceChatMessagesState.value.maxOfOrNull { it.id } ?: 0L) + 1L

    val workspaceChatMessages: StateFlow<List<WorkspaceChatMessage>> = workspaceChatMessagesState

    private fun persistWorkspaceChatHistoryLocked() {
        preferences.setWorkspaceChatHistoryJson(
            WorkspaceChatCodec.encode(workspaceChatMessagesState.value),
        )
    }

    private fun isAskRequestValid(requestJob: Job?, requestEpoch: Long): Boolean =
        requestJob?.isCancelled == false && synchronized(stateLock) { historyEpoch == requestEpoch }

    private fun applyExecuteCommitState(
        messageId: Long,
        startEpoch: Long,
        result: WorkspaceActionExecutionResult,
        snapshot: WorkspaceUndoSnapshot?,
    ) {
        val summaryText = if (result.summaryLines.isNotEmpty()) {
            result.summaryLines.joinToString("；")
        } else {
            "已执行 ${result.appliedCount} 项操作"
        }
        synchronized(stateLock) {
            if (historyEpoch != startEpoch) return
            if (snapshot != null) {
                workspaceUndoSnapshots[messageId] = snapshot
                while (workspaceUndoSnapshots.size > MAX_UNDO_SNAPSHOTS) {
                    val oldestKey = workspaceUndoSnapshots.keys.firstOrNull() ?: break
                    workspaceUndoSnapshots.remove(oldestKey)
                }
            } else {
                workspaceUndoSnapshots.remove(messageId)
            }
            workspaceChatMessagesState.value = workspaceChatMessagesState.value.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(
                        actionsApplied = true,
                        executionSummary = summaryText,
                        canUndoActions = snapshot != null,
                        actionsUndone = false,
                    )
                } else {
                    msg
                }
            }
            runCatching { persistWorkspaceChatHistoryLocked() }
        }
    }

    private fun applyUndoCommitState(
        messageId: Long,
        startEpoch: Long,
    ) {
        synchronized(stateLock) {
            if (historyEpoch != startEpoch) return
            workspaceUndoSnapshots.remove(messageId)
            workspaceChatMessagesState.value = workspaceChatMessagesState.value.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(
                        canUndoActions = false,
                        actionsUndone = true,
                        executionSummary = "已撤销本轮 AI 改动",
                    )
                } else {
                    msg
                }
            }
            runCatching { persistWorkspaceChatHistoryLocked() }
        }
    }

    fun clearWorkspaceChatHistory() {
        val jobsToCancel: List<Job>
        synchronized(stateLock) {
            historyEpoch++
            workspaceUndoSnapshots.clear()
            // 不从外部清空 inFlightWorkspaceActionMsgIds：每个进行中的操作由其自身完成钩子释放，
            // 避免清空历史期间破坏并发防重入锁。
            jobsToCancel = activeAskJobs.toList()
            activeAskJobs.clear()
            workspaceChatMessagesState.value = emptyList()
            preferences.setWorkspaceChatHistoryJson("")
        }
        jobsToCancel.forEach { it.cancel() }
    }

    fun executeWorkspaceAiActions(
        messageId: Long,
        actions: List<WorkspaceAiAction>,
        onCompleted: (WorkspaceActionExecutionResult) -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ): Job {
        if (actions.isEmpty()) {
            onError(IllegalStateException("没有可执行的操作项"))
            return Job().apply { complete() }
        }
        var rejectionMessage: String? = null
        var scopeInactive = false
        var startEpoch = 0L
        synchronized(stateLock) {
            val existingMsg = workspaceChatMessagesState.value.firstOrNull { it.id == messageId }
            when {
                existingMsg != null && existingMsg.actionsApplied && !existingMsg.actionsUndone -> {
                    rejectionMessage = "本轮 AI 操作已执行，无需重复执行"
                }
                !scope.isActive -> {
                    scopeInactive = true
                }
                !inFlightWorkspaceActionMsgIds.add(messageId) -> {
                    rejectionMessage = "本轮 AI 操作正在执行中，请稍候"
                }
                else -> {
                    startEpoch = historyEpoch
                }
            }
        }
        rejectionMessage?.let {
            onError(IllegalStateException(it))
            return Job().apply { complete() }
        }
        if (scopeInactive) {
            return Job().apply { cancel() }
        }

        val reservationReleased = AtomicBoolean(false)
        fun releaseReservation() {
            if (reservationReleased.compareAndSet(false, true)) {
                synchronized(stateLock) {
                    inFlightWorkspaceActionMsgIds.remove(messageId)
                }
            }
        }

        val job = scope.launch(start = CoroutineStart.LAZY) {
            var executedResult: WorkspaceActionExecutionResult? = null
            var failureError: Throwable? = null
            try {
                workspaceActionMutex.withLock {
                    val alreadyApplied = synchronized(stateLock) {
                        val current = workspaceChatMessagesState.value.firstOrNull { it.id == messageId }
                        current != null && current.actionsApplied && !current.actionsUndone
                    }
                    if (alreadyApplied) {
                        throw IllegalStateException("本轮 AI 操作已执行，无需重复执行")
                    }
                    flushPendingDrafts()
                    currentCoroutineContext().ensureActive()
                    val committedPair = AtomicReference<Pair<WorkspaceActionExecutionResult, WorkspaceUndoSnapshot?>?>(null)
                    try {
                        val pair = withContext(Dispatchers.IO + NonCancellable) {
                            val res = repository.executeWorkspaceAiActionsWithSnapshot(messageId, actions)
                            committedPair.set(res)
                            res
                        }
                        currentCoroutineContext().ensureActive()
                        executedResult = pair.first
                    } finally {
                        val committed = committedPair.get()
                        if (committed != null) {
                            withContext(NonCancellable) {
                                applyExecuteCommitState(
                                    messageId = messageId,
                                    startEpoch = startEpoch,
                                    result = committed.first,
                                    snapshot = committed.second,
                                )
                            }
                        }
                    }
                }
            } catch (c: CancellationException) {
                releaseReservation()
                throw c
            } catch (t: Throwable) {
                failureError = t
            }
            releaseReservation()
            val finalResult = executedResult
            val finalError = failureError
            when {
                finalResult != null -> onCompleted(finalResult)
                finalError != null -> onError(finalError)
            }
        }
        job.invokeOnCompletion { releaseReservation() }
        job.start()
        return job
    }

    fun undoWorkspaceAiActions(
        messageId: Long,
        onCompleted: (Int) -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ): Job {
        var rejectionMessage: String? = null
        var scopeInactive = false
        var startEpoch = 0L
        synchronized(stateLock) {
            when {
                messageId in inFlightWorkspaceActionMsgIds -> {
                    rejectionMessage = "本轮 AI 操作正在处理中，请稍候"
                }
                !workspaceUndoSnapshots.containsKey(messageId) -> {
                    rejectionMessage = "当前会话暂无可撤销的操作快照"
                }
                !scope.isActive -> {
                    scopeInactive = true
                }
                else -> {
                    inFlightWorkspaceActionMsgIds.add(messageId)
                    startEpoch = historyEpoch
                }
            }
        }
        rejectionMessage?.let {
            onError(IllegalStateException(it))
            return Job().apply { complete() }
        }
        if (scopeInactive) {
            return Job().apply { cancel() }
        }

        val reservationReleased = AtomicBoolean(false)
        fun releaseReservation() {
            if (reservationReleased.compareAndSet(false, true)) {
                synchronized(stateLock) {
                    inFlightWorkspaceActionMsgIds.remove(messageId)
                }
            }
        }

        val job = scope.launch(start = CoroutineStart.LAZY) {
            var revertedCount: Int? = null
            var failureError: Throwable? = null
            try {
                workspaceActionMutex.withLock {
                    val snapshot = synchronized(stateLock) {
                        if (historyEpoch == startEpoch) {
                            workspaceUndoSnapshots[messageId]
                        } else {
                            null
                        }
                    } ?: throw IllegalStateException("当前会话暂无可撤销的操作快照")

                    flushPendingDrafts()
                    currentCoroutineContext().ensureActive()

                    val committedReverted = AtomicReference<Int?>(null)
                    try {
                        val reverted = withContext(Dispatchers.IO + NonCancellable) {
                            val count = repository.undoWorkspaceAiActions(snapshot)
                            committedReverted.set(count)
                            count
                        }
                        currentCoroutineContext().ensureActive()
                        revertedCount = reverted
                    } finally {
                        if (committedReverted.get() != null) {
                            withContext(NonCancellable) {
                                applyUndoCommitState(
                                    messageId = messageId,
                                    startEpoch = startEpoch,
                                )
                            }
                        }
                    }
                }
            } catch (c: CancellationException) {
                releaseReservation()
                throw c
            } catch (t: Throwable) {
                failureError = t
            }
            releaseReservation()
            val finalReverted = revertedCount
            val finalError = failureError
            when {
                finalReverted != null -> onCompleted(finalReverted)
                finalError != null -> onError(finalError)
            }
        }
        job.invokeOnCompletion { releaseReservation() }
        job.start()
        return job
    }

    fun askWorkspaceAi(
        question: String,
        focusedNoteIds: Set<Long> = emptySet(),
        onStreamUpdate: ((String, Boolean) -> Unit)? = null,
        onSuccess: (WorkspaceQaResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        if (!scope.isActive) {
            return Job().apply { cancel() }
        }
        val currentSettings = getAiSettings()
        val cleanQuestion = question.trim()
        val initialEpoch = synchronized(stateLock) { historyEpoch }

        val job = scope.launch(start = CoroutineStart.LAZY) {
            val requestJob = currentCoroutineContext()[Job]
            var successResult: WorkspaceQaResult? = null
            var failureError: Throwable? = null
            var appendedUserMsgId: Long? = null
            var requestEpoch = initialEpoch

            fun rollbackOrphanUserMessage() {
                val userMsgId = appendedUserMsgId ?: return
                synchronized(stateLock) {
                    if (historyEpoch != requestEpoch) return
                    val current = workspaceChatMessagesState.value
                    val updated = current.filterNot { it.id == userMsgId }
                    if (updated.size != current.size) {
                        workspaceChatMessagesState.value = updated
                        runCatching { persistWorkspaceChatHistoryLocked() }
                    }
                }
            }

            try {
                askWorkspaceMutex.withLock {
                    synchronized(stateLock) {
                        if (historyEpoch != initialEpoch) {
                            throw CancellationException("工作台对话已清空")
                        }
                        requestEpoch = historyEpoch
                    }

                    flushPendingDrafts()

                    currentCoroutineContext().ensureActive()
                    val priorHistory: List<WorkspaceChatMessage>
                    synchronized(stateLock) {
                        if (historyEpoch != requestEpoch) {
                            throw CancellationException("工作台对话已清空")
                        }
                        priorHistory = workspaceChatMessagesState.value
                        if (cleanQuestion.isNotEmpty()) {
                            val userMsg = WorkspaceChatMessage(
                                id = nextChatMessageId++,
                                role = "user",
                                content = cleanQuestion,
                            )
                            workspaceChatMessagesState.value = priorHistory + userMsg
                            runCatching { persistWorkspaceChatHistoryLocked() }
                            appendedUserMsgId = userMsg.id
                        }
                    }

                    val allNotes = withContext(Dispatchers.IO) {
                        repository.getAllNotesWithTodosForAi()
                    }
                    val callerScope = scope
                    val result = aiMemoService.askWorkspace(
                        question = question,
                        notes = allNotes,
                        settings = currentSettings,
                        history = priorHistory,
                        focusedNoteIds = focusedNoteIds,
                        onStreamUpdate = if (onStreamUpdate != null) {
                            { textSoFar, thinking ->
                                if (isAskRequestValid(requestJob, requestEpoch)) {
                                    callerScope.launch(Dispatchers.Main.immediate) {
                                        if (isAskRequestValid(requestJob, requestEpoch)) {
                                            onStreamUpdate(textSoFar, thinking)
                                        }
                                    }
                                }
                            }
                        } else {
                            null
                        },
                    )

                    currentCoroutineContext().ensureActive()
                    val committed = synchronized(stateLock) {
                        if (historyEpoch != requestEpoch || requestJob?.isCancelled == true) {
                            false
                        } else {
                            val assistantMsg = WorkspaceChatMessage(
                                id = nextChatMessageId++,
                                role = "assistant",
                                content = result.answer,
                                referencedNoteIds = result.referencedNoteIds,
                                actions = result.actions,
                            )
                            workspaceChatMessagesState.value = workspaceChatMessagesState.value + assistantMsg
                            runCatching { persistWorkspaceChatHistoryLocked() }
                            true
                        }
                    }
                    if (!committed) {
                        throw CancellationException("工作台对话已清空")
                    }
                    appendedUserMsgId = null
                    successResult = result
                }
            } catch (c: CancellationException) {
                rollbackOrphanUserMessage()
                throw c
            } catch (t: Throwable) {
                rollbackOrphanUserMessage()
                failureError = t
            } finally {
                synchronized(stateLock) {
                    activeAskJobs.remove(requestJob)
                }
            }

            val finalResult = successResult
            val finalError = failureError
            when {
                finalResult != null -> onSuccess(finalResult)
                finalError != null -> onError(finalError)
            }
        }

        val shouldStart = synchronized(stateLock) {
            if (historyEpoch != initialEpoch || !scope.isActive) {
                false
            } else {
                activeAskJobs.add(job)
                true
            }
        }
        if (!shouldStart) {
            job.cancel()
            return job
        }
        job.invokeOnCompletion {
            synchronized(stateLock) {
                activeAskJobs.remove(job)
            }
        }
        job.start()
        return job
    }

    companion object {
        private const val MAX_UNDO_SNAPSHOTS = 30
    }
}
