package com.example.memoapp.data

import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.WorkspaceActionExecutionResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * 协程安全的异常捕获辅助：透传 [CancellationException] 以维护结构化并发取消语义，仅捕获业务异常。
 */
internal inline fun <T> suspendRunCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (t: Throwable) {
    if (t is CancellationException) throw t
    Result.failure(t)
}

/**
 * AI 草稿落库结果：明确区分「事务未提交失败（抛异常）」与「主记录/待办/标签已提交，但提醒或附原图副作用失败」，
 * 避免重试副作用时重复新建第二条笔记。
 */
data class AiDraftSaveResult(
    val noteId: Long,
    val reminderScheduleError: Throwable? = null,
    val imageAttachError: Throwable? = null,
) {
    val hasReminderFailure: Boolean
        get() = reminderScheduleError != null

    val hasImageAttachFailure: Boolean
        get() = imageAttachError != null

    val isFullySucceeded: Boolean
        get() = !hasReminderFailure && !hasImageAttachFailure

    fun formatPartialSuccessMessage(): String = when {
        hasImageAttachFailure && hasReminderFailure -> "笔记已保存，但原图未附上且提醒设置失败"
        hasImageAttachFailure -> "笔记已保存，但原图未附上"
        hasReminderFailure -> "笔记已保存，提醒设置失败"
        else -> "笔记已保存"
    }
}

class MemoRepository(
    private val dao: NoteDao,
    private val reminderScheduler: ReminderScheduler,
    private val imageStorage: NoteImageStorage = NoOpNoteImageStorage,
    private val onDataChanged: () -> Unit = {},
    private val transactionRunner: suspend (suspend () -> Unit) -> Unit = { block -> dao.runInTransaction(block) },
) {
    private val workspaceAiActionExecutor = WorkspaceAiActionExecutor(
        dao = dao,
        reminderScheduler = reminderScheduler,
        imageStorage = imageStorage,
        onDataChanged = onDataChanged,
        transactionRunner = transactionRunner,
        duplicateInTx = ::duplicateNoteInTx,
        computeRescheduledNote = ::computeRescheduledReminderNote,
    )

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

    suspend fun createNoteWithContent(title: String, body: String): Long {
        val now = System.currentTimeMillis()
        val id = dao.insertNote(
            NoteEntity(
                title = title.trim(),
                body = body,
                createdAt = now,
                updatedAt = now,
            ),
        )
        suspendRunCatching { onDataChanged() }
        return id
    }

    suspend fun createNoteFromTemplate(template: NoteTemplate): Long {
        val now = System.currentTimeMillis()
        var createdId = 0L
        transactionRunner {
            val noteId = dao.insertNote(
                NoteEntity(
                    title = template.title,
                    body = template.body,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            template.todos.forEachIndexed { index, text ->
                dao.insertTodo(
                    TodoItemEntity(
                        noteId = noteId,
                        text = text,
                        isDone = false,
                        position = index,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }
            createdId = noteId
        }
        suspendRunCatching { onDataChanged() }
        return createdId
    }

    /**
     * 将 AI 整理后的结构化草稿在单一数据库事务内原子落库为完整备忘录（主记录、待办、复用/新建标签及关联）；
     * 提醒调度与数据变更通知均严格延迟到事务提交之后执行。若提交后提醒调度失败，返回已落库的 noteId 及错误以便仅重试提醒，
     * 不会抛出导致上层整笔重试产生重复笔记。
     */
    suspend fun createNoteFromAiDraftDetailed(draft: AiMemoDraft): AiDraftSaveResult {
        val now = System.currentTimeMillis()
        var createdId = 0L
        var noteToSchedule: NoteEntity? = null
        transactionRunner {
            val (noteId, scheduled) = workspaceAiActionExecutor.createNoteFromAiDraftInTx(
                draft = draft,
                now = now,
            )
            createdId = noteId
            noteToSchedule = scheduled
        }
        val scheduledNote = noteToSchedule
        var reminderError: Throwable? = null
        if (scheduledNote != null) {
            suspendRunCatching { reminderScheduler.schedule(scheduledNote) }
                .onFailure { reminderError = it }
        }
        suspendRunCatching { onDataChanged() }
        return AiDraftSaveResult(
            noteId = createdId,
            reminderScheduleError = reminderError,
        )
    }

    suspend fun createNoteFromAiDraft(draft: AiMemoDraft): Long =
        createNoteFromAiDraftDetailed(draft).noteId

    /**
     * 仅针对已保存的同一条笔记重试提醒调度，绝不新建副本；
     * 若笔记已删除/归档/移入回收站、提醒已清除或已过期，则返回 false，避免上层误报设置成功。
     */
    suspend fun retryScheduleNoteReminder(noteId: Long): Boolean {
        val note = dao.getNote(noteId) ?: return false
        val reminderAt = note.reminderAt ?: return false
        if (note.reminderDone || note.isArchived || note.isTrashed || reminderAt <= System.currentTimeMillis()) {
            return false
        }
        reminderScheduler.schedule(note)
        return true
    }

    /**
     * 为已有备忘录追加 AI 提取出的新待办（大小写不敏感去重），返回实际新增条数。
     */
    suspend fun addTodosToNote(noteId: Long, texts: List<String>): Int {
        var added = 0
        val now = System.currentTimeMillis()
        transactionRunner {
            added = workspaceAiActionExecutor.addTodosToNoteInTx(noteId, texts, now)
        }
        if (added > 0) {
            suspendRunCatching { onDataChanged() }
        }
        return added
    }

    /**
     * 为已有备忘录叠加 AI 推荐标签（保留原有标签并自动复用/创建标签实体），返回新挂载数。
     */
    suspend fun addTagNamesToNote(noteId: Long, tagNames: List<String>): Int {
        var added = 0
        val now = System.currentTimeMillis()
        transactionRunner {
            added = workspaceAiActionExecutor.addTagNamesToNoteInTx(noteId, tagNames, now)
        }
        if (added > 0) {
            suspendRunCatching { onDataChanged() }
        }
        return added
    }

    /**
     * 批量应用 AI 推荐标签结果，返回实际至少新增了 1 个标签的备忘录篇数。
     */
    suspend fun applyBatchTagSuggestions(suggestions: List<BatchTagSuggestion>): Int {
        if (suggestions.isEmpty()) return 0
        var affectedNotes = 0
        val now = System.currentTimeMillis()
        transactionRunner {
            var count = 0
            suggestions.forEach { suggestion ->
                if (workspaceAiActionExecutor.addTagNamesToNoteInTx(suggestion.noteId, suggestion.tagNames, now) > 0) {
                    count++
                }
            }
            affectedNotes = count
        }
        if (affectedNotes > 0) {
            suspendRunCatching { onDataChanged() }
        }
        return affectedNotes
    }

    suspend fun getActiveNotesWithTodos(): List<NoteWithTodos> =
        dao.getAllNotesWithTodos().filter { !it.note.isTrashed }

    /**
     * 获取全部备忘录（含在册、归档与回收站）供全局 AI 对话与恢复类操作引用。
     */
    suspend fun getAllNotesWithTodosForAi(): List<NoteWithTodos> =
        dao.getAllNotesWithTodos().sortedWith(
            compareByDescending<NoteWithTodos> { it.note.isPinned }
                .thenByDescending { it.note.updatedAt },
        )

    /**
     * 在单一数据库事务内原子执行全局 AI 对话确认的操作计划，支持全生命周期笔记与任意内容字段修改。
     * 提醒调度、磁盘图片清理与小组件刷新均延迟到事务成功提交后执行；若任一步失败，已复制的图片副本会一并回滚清理。
     */
    suspend fun executeWorkspaceAiActions(actions: List<WorkspaceAiAction>): WorkspaceActionExecutionResult =
        workspaceAiActionExecutor.executeWorkspaceAiActions(actions)

    /**
     * 在执行 AI 批量操作前保存所有目标笔记的完整快照；若不包含永久删除操作，则返回可一键回滚的撤销快照。
     */
    suspend fun executeWorkspaceAiActionsWithSnapshot(
        messageId: Long,
        actions: List<WorkspaceAiAction>,
    ): Pair<WorkspaceActionExecutionResult, WorkspaceUndoSnapshot?> =
        workspaceAiActionExecutor.executeWorkspaceAiActionsWithSnapshot(messageId, actions)

    /**
     * 一键撤销本轮 AI 对话所创建的笔记与修改的所有既有笔记状态（标题、正文、待办、标签、置顶/归档/回收站/提醒）。
     * 在数据库事务内原子还原，且自动过滤期间已被用户删除的标签 ID 以防止外键约束崩溃。
     */
    suspend fun undoWorkspaceAiActions(snapshot: WorkspaceUndoSnapshot): Int =
        workspaceAiActionExecutor.undoWorkspaceAiActions(snapshot)

    suspend fun getNotesWithTodosByIds(noteIds: List<Long>): List<NoteWithTodos> {
        val targetSet = noteIds.toSet()
        if (targetSet.isEmpty()) return emptyList()
        return dao.getAllNotesWithTodos().filter { it.note.id in targetSet }
    }

    suspend fun readNoteImageBytes(uri: String): ByteArray? = imageStorage.readImageBytes(uri)

    suspend fun inspectImageStorageStats(): ImageStorageStats = imageStorage.inspectStorageStats()

    suspend fun optimizeImageStorage(): ImageOptimizationResult = imageStorage.optimizeOversizedImages()

    suspend fun updateNoteContent(noteId: Long, title: String, body: String) {
        dao.updateNoteContent(noteId, title, body, System.currentTimeMillis())
        onDataChanged()
    }

    suspend fun setPinned(noteId: Long, pinned: Boolean) {
        dao.updatePinned(noteId, pinned, System.currentTimeMillis())
        onDataChanged()
    }

    suspend fun setPinnedBatch(noteIds: List<Long>, pinned: Boolean): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val now = System.currentTimeMillis()
        transactionRunner {
            uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                dao.updatePinnedBatch(chunk, pinned, now)
            }
        }
        suspendRunCatching { onDataChanged() }
        return uniqueIds.size
    }

    suspend fun setArchived(noteId: Long, archived: Boolean) {
        val now = System.currentTimeMillis()
        var noteToSchedule: NoteEntity? = null
        transactionRunner {
            dao.updateArchived(noteId, archived, now)
            if (!archived) {
                noteToSchedule = computeRescheduledReminderNote(noteId, now)
            }
        }
        withContext(NonCancellable) {
            if (archived) {
                suspendRunCatching { reminderScheduler.cancel(noteId) }
            } else {
                noteToSchedule?.let { note ->
                    suspendRunCatching { reminderScheduler.schedule(note) }
                }
            }
            suspendRunCatching { onDataChanged() }
        }
    }

    suspend fun setArchivedBatch(noteIds: List<Long>, archived: Boolean): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var notesToSchedule: List<NoteEntity> = emptyList()
        transactionRunner {
            uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                dao.updateArchivedBatch(chunk, archived, now)
            }
            if (!archived) {
                val collected = mutableListOf<NoteEntity>()
                uniqueIds.forEach { noteId ->
                    computeRescheduledReminderNote(noteId, now)?.let { collected += it }
                }
                notesToSchedule = collected
            }
        }
        withContext(NonCancellable) {
            if (archived) {
                uniqueIds.forEach { noteId ->
                    suspendRunCatching { reminderScheduler.cancel(noteId) }
                }
            } else {
                notesToSchedule.forEach { note ->
                    suspendRunCatching { reminderScheduler.schedule(note) }
                }
            }
            suspendRunCatching { onDataChanged() }
        }
        return uniqueIds.size
    }

    private suspend fun computeRescheduledReminderNote(noteId: Long, now: Long): NoteEntity? {
        val note = dao.getNote(noteId) ?: return null
        val reminderAt = note.reminderAt ?: return null
        if (note.isTrashed || note.isArchived || note.reminderDone) return null
        if (reminderAt > now) {
            return note
        }
        if (note.repeatRule != ReminderRepeatRule.NONE) {
            val nextAt = note.repeatRule.nextOccurrenceMillis(reminderAt, now) ?: return null
            dao.updateReminderWithRepeat(
                noteId = noteId,
                reminderAt = nextAt,
                reminderDone = false,
                reminderRepeat = note.repeatRule.name,
                updatedAt = now,
            )
            return note.copy(reminderAt = nextAt, reminderDone = false, updatedAt = now)
        }
        return null
    }

    suspend fun setReminder(
        noteId: Long,
        reminderAt: Long?,
        repeatRule: ReminderRepeatRule = ReminderRepeatRule.NONE,
    ) {
        val now = System.currentTimeMillis()
        val effectiveRepeat = if (reminderAt == null) ReminderRepeatRule.NONE else repeatRule
        var previousNote: NoteEntity? = null
        var committedNote: NoteEntity? = null
        transactionRunner {
            previousNote = dao.getNote(noteId)
            dao.updateReminderWithRepeat(
                noteId = noteId,
                reminderAt = reminderAt,
                reminderDone = reminderAt == null,
                reminderRepeat = effectiveRepeat.name,
                updatedAt = now,
            )
            committedNote = dao.getNote(noteId)
        }

        val targetNote = committedNote
        if (
            targetNote == null ||
            targetNote.reminderAt == null ||
            targetNote.reminderDone ||
            targetNote.isArchived ||
            targetNote.isTrashed
        ) {
            withContext(NonCancellable) {
                suspendRunCatching { reminderScheduler.cancel(noteId) }
                suspendRunCatching { onDataChanged() }
            }
            return
        }

        var scheduleFailure: Throwable? = null
        withContext(NonCancellable) {
            suspendRunCatching { reminderScheduler.schedule(targetNote) }
                .onFailure { err ->
                    scheduleFailure = err
                    // 调度失败时按 CAS 语义补偿回滚数据库提醒字段，避免未调度的幽灵提醒残留在库中
                    val prev = previousNote
                    if (prev != null) {
                        suspendRunCatching {
                            transactionRunner {
                                val latest = dao.getNote(noteId)
                                if (
                                    latest != null &&
                                    latest.reminderAt == targetNote.reminderAt &&
                                    latest.reminderDone == targetNote.reminderDone &&
                                    latest.reminderRepeat == targetNote.reminderRepeat &&
                                    latest.updatedAt == targetNote.updatedAt
                                ) {
                                    dao.updateReminderWithRepeat(
                                        noteId = noteId,
                                        reminderAt = prev.reminderAt,
                                        reminderDone = prev.reminderDone,
                                        reminderRepeat = prev.reminderRepeat,
                                        updatedAt = prev.updatedAt,
                                    )
                                }
                            }
                        }
                    }
                }
            suspendRunCatching { onDataChanged() }
        }
        scheduleFailure?.let { throw it }
    }

    /**
     * 软删除：将备忘录移入“最近删除”回收站，并同步取消其未触发提醒，
     * 图片与待办数据均保留，便于用户在回收站内随时一键恢复。
     */
    suspend fun moveNoteToTrash(noteId: Long) {
        val now = System.currentTimeMillis()
        dao.moveToTrash(noteId = noteId, deletedAt = now, updatedAt = now)
        withContext(NonCancellable) {
            suspendRunCatching { reminderScheduler.cancel(noteId) }
            suspendRunCatching { onDataChanged() }
        }
    }

    /**
     * 批量移入“最近删除”回收站，并取消所有关联提醒任务。
     */
    suspend fun moveNotesToTrash(noteIds: List<Long>): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val now = System.currentTimeMillis()
        transactionRunner {
            uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                dao.moveToTrashBatch(noteIds = chunk, deletedAt = now, updatedAt = now)
            }
        }
        withContext(NonCancellable) {
            uniqueIds.forEach { noteId ->
                suspendRunCatching { reminderScheduler.cancel(noteId) }
            }
            suspendRunCatching { onDataChanged() }
        }
        return uniqueIds.size
    }

    /**
     * 从“最近删除”回收站恢复指定备忘录，保留其原有的正文、待办、图片与标签关联；
     * 若恢复后的笔记仍携带活跃的未来提醒或重复提醒，则自动重排（过期重复提醒自动顺延至未来）。
     */
    suspend fun restoreNoteFromTrash(noteId: Long) {
        val now = System.currentTimeMillis()
        var noteToSchedule: NoteEntity? = null
        transactionRunner {
            dao.restoreFromTrash(noteId = noteId, updatedAt = now)
            noteToSchedule = computeRescheduledReminderNote(noteId, now)
        }
        withContext(NonCancellable) {
            noteToSchedule?.let { note ->
                suspendRunCatching { reminderScheduler.schedule(note) }
            }
            suspendRunCatching { onDataChanged() }
        }
    }

    /**
     * 批量从“最近删除”回收站恢复备忘录，并在单一事务内同步计算需重排的活跃提醒。
     */
    suspend fun restoreNotesFromTrash(noteIds: List<Long>): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var notesToSchedule: List<NoteEntity> = emptyList()
        transactionRunner {
            uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                dao.restoreFromTrashBatch(noteIds = chunk, updatedAt = now)
            }
            val collected = mutableListOf<NoteEntity>()
            uniqueIds.forEach { noteId ->
                computeRescheduledReminderNote(noteId, now)?.let { collected += it }
            }
            notesToSchedule = collected
        }
        withContext(NonCancellable) {
            notesToSchedule.forEach { note ->
                suspendRunCatching { reminderScheduler.schedule(note) }
            }
            suspendRunCatching { onDataChanged() }
        }
        return uniqueIds.size
    }

    /**
     * 永久删除单条备忘录并清理关联的本地图片与提醒任务。
     */
    suspend fun deleteNote(noteId: Long) {
        // 先在单一事务内收集关联图片路径并删库，提交后再在 NonCancellable 中清理提醒与本地孤儿文件
        var imageUris: List<String> = emptyList()
        transactionRunner {
            val collectedUris = dao.getImagesForNote(noteId).map { it.uri }.distinct()
            dao.getNote(noteId)?.let { dao.deleteNote(it) }
            imageUris = collectedUris
        }
        withContext(NonCancellable) {
            suspendRunCatching { reminderScheduler.cancel(noteId) }
            deleteImageFilesResilient(imageUris)
            suspendRunCatching { onDataChanged() }
        }
    }

    /**
     * 批量永久删除备忘录并同步清理关联的本地磁盘图片与提醒任务。
     */
    suspend fun deleteNotesPermanently(noteIds: List<Long>): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        var imageUris: List<String> = emptyList()
        transactionRunner {
            val collectedUris = uniqueIds.flatMap { noteId ->
                dao.getImagesForNote(noteId).map { it.uri }
            }.distinct()
            uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                dao.deleteNotesByIds(chunk)
            }
            imageUris = collectedUris
        }
        withContext(NonCancellable) {
            uniqueIds.forEach { noteId ->
                suspendRunCatching { reminderScheduler.cancel(noteId) }
            }
            deleteImageFilesResilient(imageUris)
            suspendRunCatching { onDataChanged() }
        }
        return uniqueIds.size
    }

    /**
     * 一键清空“最近删除”回收站，同步清理所有关联提醒与本地磁盘图片，返回清除的笔记数。
     */
    suspend fun emptyTrash(): Int {
        var trashedIds: List<Long> = emptyList()
        var imageUris: List<String> = emptyList()
        transactionRunner {
            val snapshotIds = dao.getTrashedNoteIds().distinct()
            if (snapshotIds.isEmpty()) return@transactionRunner
            val collectedUris = snapshotIds.flatMap { noteId ->
                dao.getImagesForNote(noteId).map { it.uri }
            }.distinct()
            snapshotIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                dao.deleteNotesByIds(chunk)
            }
            trashedIds = snapshotIds
            imageUris = collectedUris
        }
        if (trashedIds.isEmpty()) return 0
        withContext(NonCancellable) {
            trashedIds.forEach { noteId ->
                suspendRunCatching { reminderScheduler.cancel(noteId) }
            }
            deleteImageFilesResilient(imageUris)
            suspendRunCatching { onDataChanged() }
        }
        return trashedIds.size
    }

    /**
     * 当新建笔记完全为空（无标题、无正文、无待办、无图片、无标签、无提醒、未置顶未归档未删除）时自动清理，
     * 避免用户误点新建后直接返回在列表残留大量空白条目。
     */
    suspend fun deleteIfBlankDraft(noteId: Long): Boolean {
        var deleted = false
        transactionRunner {
            val fullNote = dao.getNoteWithTodos(noteId) ?: return@transactionRunner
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
            if (!isBlank) return@transactionRunner
            dao.deleteNote(note)
            deleted = true
        }
        if (deleted) {
            withContext(NonCancellable) {
                suspendRunCatching { onDataChanged() }
            }
        }
        return deleted
    }

    private suspend fun deleteImageFilesResilient(imageUris: List<String>) {
        if (imageUris.isEmpty()) return
        suspendRunCatching { imageStorage.deleteFiles(imageUris) }
            .onFailure {
                imageUris.forEach { uri ->
                    suspendRunCatching { imageStorage.deleteFile(uri) }
                }
            }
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
        onDataChanged()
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
        onDataChanged()
    }

    suspend fun deleteTodo(todo: TodoItemEntity) {
        dao.deleteTodo(todo)
        dao.touchNote(todo.noteId, System.currentTimeMillis())
        onDataChanged()
    }

    /**
     * 一键清除指定笔记中所有已完成待办项，返回清除条数。
     */
    suspend fun deleteCompletedTodos(noteId: Long): Int {
        val removed = dao.deleteCompletedTodos(noteId)
        if (removed > 0) {
            dao.touchNote(noteId, System.currentTimeMillis())
            onDataChanged()
        }
        return removed
    }

    /**
     * 一键将指定笔记的全部待办项标记为已完成或未完成，返回受影响条数。
     */
    suspend fun setAllTodosDone(noteId: Long, isDone: Boolean): Int {
        val updated = dao.setAllTodosDone(noteId, isDone, System.currentTimeMillis())
        if (updated > 0) {
            dao.touchNote(noteId, System.currentTimeMillis())
            onDataChanged()
        }
        return updated
    }

    /**
     * 调整待办项上下顺序：重新规范化所有待办的连续 position 并交换目标与相邻项，
     * 避免历史数据存在重复或跳号 position 时交换失效。
     */
    suspend fun moveTodo(noteId: Long, todoId: Long, moveUp: Boolean): Boolean {
        var movedAny = false
        transactionRunner {
            val ordered = dao.getTodosForNote(noteId).toMutableList()
            val index = ordered.indexOfFirst { it.id == todoId }
            if (index < 0) return@transactionRunner
            val targetIndex = if (moveUp) index - 1 else index + 1
            if (targetIndex !in ordered.indices) return@transactionRunner

            val moved = ordered.removeAt(index)
            ordered.add(targetIndex, moved)

            val now = System.currentTimeMillis()
            val changedTodos = ordered.mapIndexedNotNull { pos, item ->
                if (item.position != pos) item.copy(position = pos, updatedAt = now) else null
            }
            if (changedTodos.isNotEmpty()) {
                dao.updateTodos(changedTodos)
            }
            dao.touchNote(noteId, now)
            movedAny = true
        }
        if (movedAny) {
            suspendRunCatching { onDataChanged() }
        }
        return movedAny
    }

    /**
     * 复制一条完整备忘录（包含标题、正文、待办清单、标签及独立拷贝的图片副本），
     * 副本默认取消置顶、不归档、不继承旧提醒，适合将常用模板一键复用。
     */
    suspend fun duplicateNote(noteId: Long): Long? {
        var newNoteId: Long? = null
        val copiedImageUris = mutableListOf<String>()
        try {
            transactionRunner {
                newNoteId = duplicateNoteInTx(noteId, copiedImageUris)
            }
        } catch (t: Throwable) {
            if (copiedImageUris.isNotEmpty()) {
                withContext(NonCancellable) {
                    deleteImageFilesResilient(copiedImageUris)
                }
            }
            throw t
        }

        if (newNoteId != null) {
            onDataChanged()
        }
        return newNoteId
    }

    private suspend fun duplicateNoteInTx(
        noteId: Long,
        copiedImageUris: MutableList<String>,
    ): Long? {
        val source = dao.getNoteWithTodos(noteId) ?: return null
        val now = System.currentTimeMillis()
        val newTitle = if (source.note.title.isBlank()) {
            ""
        } else {
            "${source.note.title.trim()}（副本）"
        }
        val insertedId = dao.insertNote(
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
                    noteId = insertedId,
                    text = todo.text,
                    isDone = todo.isDone,
                    position = index,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }

        if (source.tags.isNotEmpty()) {
            dao.replaceTagsForNote(insertedId, source.tags.map { it.id }.distinct())
        }

        var imagePosition = 0
        source.images.sortedBy { it.position }.forEach { image ->
            val copiedUri = try {
                imageStorage.duplicateForNote(insertedId, image.uri)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (copiedUri != null) {
                if (copiedUri != image.uri) {
                    copiedImageUris += copiedUri
                }
                dao.insertImage(
                    NoteImageEntity(
                        noteId = insertedId,
                        uri = copiedUri,
                        position = imagePosition++,
                        createdAt = now,
                    ),
                )
            }
        }
        return insertedId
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
        try {
            transactionRunner {
                addImage(noteId, copiedUri)
            }
        } catch (t: Throwable) {
            withContext(NonCancellable) {
                suspendRunCatching { imageStorage.deleteFile(copiedUri) }
            }
            throw t
        }
        return copiedUri
    }

    suspend fun deleteImage(image: NoteImageEntity) {
        val now = System.currentTimeMillis()
        transactionRunner {
            dao.deleteImage(image)
            dao.touchNote(image.noteId, now)
        }
        withContext(NonCancellable) {
            suspendRunCatching { imageStorage.deleteFile(image.uri) }
            suspendRunCatching { onDataChanged() }
        }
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

    suspend fun addTagToNotesBatch(noteIds: List<Long>, tagId: Long): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val now = System.currentTimeMillis()
        uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
            dao.addTagToNotes(chunk, tagId)
            chunk.forEach { noteId -> dao.touchNote(noteId, now) }
        }
        return uniqueIds.size
    }

    /**
     * 将全部标签与备忘录（含正文、待办、提醒及生命周期状态）导出为可移植 JSON 备份文本。
     */
    suspend fun exportBackupJson(exportedAt: Long = System.currentTimeMillis()): String {
        val (document, _) = buildBackupDocument(exportedAt = exportedAt, includeImages = false)
        return MemoBackupCodec.encode(document)
    }

    /**
     * 将全部标签、备忘录以及本地图片二进制打包导出为完整 `.zip` 备份归档。
     */
    suspend fun exportBackupArchive(
        output: OutputStream,
        exportedAt: Long = System.currentTimeMillis(),
        appearance: BackupAppearance? = null,
        customWallpaperBytes: ByteArray? = null,
    ): BackupExportResult {
        val (document, archivePathToUri) = buildBackupDocument(
            exportedAt = exportedAt,
            includeImages = true,
            appearance = appearance,
        )
        MemoBackupArchive.writeArchive(
            output = output,
            document = document,
            customWallpaperBytes = customWallpaperBytes,
        ) { archivePath ->
            val uri = archivePathToUri[archivePath] ?: return@writeArchive null
            imageStorage.readImageBytes(uri)
        }
        return BackupExportResult(
            exportedNotes = document.notes.size,
            exportedImages = archivePathToUri.size,
            exportedTags = document.tags.size,
        )
    }

    /**
     * 从 JSON 备份文件导入标签与备忘录（保留向后兼容）。
     */
    suspend fun importBackupJson(json: String, now: Long = System.currentTimeMillis()): BackupImportResult {
        val document = MemoBackupCodec.decode(json)
        return importBackupArchive(
            document = document,
            now = now,
            readImageBytes = { null },
            readCustomWallpaperBytes = { null },
        )
    }

    /**
     * 自动识别 `.zip` 完整备份归档或旧版 `.json` 备份流并导入：
     * 按标签名大小写不敏感合并，按标题/正文/时间戳去重，
     * 还原每条新导入笔记关联的本地图片与外观主题设置，并仅为活跃且未过期的未来提醒重调度通知。
     */
    suspend fun importBackupStream(
        input: InputStream,
        now: Long = System.currentTimeMillis(),
        onRestoreAppearance: suspend (BackupAppearance, ByteArray?) -> Unit = { _, _ -> },
    ): BackupImportResult = MemoBackupArchive.readArchiveOrJsonStaged(input).use { staged ->
        importBackupArchive(
            document = staged.document,
            now = now,
            readImageBytes = staged::readImageBytes,
            readCustomWallpaperBytes = staged::readCustomWallpaperBytes,
            onRestoreAppearance = onRestoreAppearance,
        )
    }

    private suspend fun buildBackupDocument(
        exportedAt: Long,
        includeImages: Boolean,
        appearance: BackupAppearance? = null,
    ): Pair<MemoBackupDocument, Map<String, String>> {
        val tags = dao.getAllTags().map { tag ->
            BackupTag(
                name = tag.name,
                icon = tag.icon,
                createdAt = tag.createdAt,
                updatedAt = tag.updatedAt,
            )
        }
        val archivePathToUri = linkedMapOf<String, String>()
        val notes = dao.getAllNotesWithTodos().map { fullNote ->
            val note = fullNote.note
            val backupImages = if (!includeImages) {
                emptyList()
            } else {
                fullNote.images
                    .sortedBy { it.position }
                    .mapIndexedNotNull { index, image ->
                        if (!imageStorage.imageExists(image.uri)) return@mapIndexedNotNull null
                        val archivePath = "${MemoBackupArchive.IMAGES_PREFIX}note_${note.id}_${index}.image"
                        archivePathToUri[archivePath] = image.uri
                        BackupImage(
                            archivePath = archivePath,
                            position = index,
                            createdAt = image.createdAt,
                        )
                    }
            }
            BackupNote(
                title = note.title,
                body = note.body,
                isPinned = note.isPinned,
                isArchived = note.isArchived,
                deletedAt = note.deletedAt,
                createdAt = note.createdAt,
                updatedAt = note.updatedAt,
                reminderAt = note.reminderAt,
                reminderDone = note.reminderDone,
                tagNames = fullNote.tags.map { it.name }.distinct(),
                todos = fullNote.todos
                    .sortedWith(compareBy({ it.position }, { it.id }))
                    .map { todo ->
                        BackupTodo(
                            text = todo.text,
                            isDone = todo.isDone,
                            position = todo.position,
                            createdAt = todo.createdAt,
                            updatedAt = todo.updatedAt,
                        )
                    },
                images = backupImages,
                reminderRepeat = note.repeatRule.name,
            )
        }
        return MemoBackupDocument(
            schemaVersion = MemoBackupCodec.CURRENT_SCHEMA_VERSION,
            exportedAt = exportedAt,
            tags = tags,
            notes = notes,
            appearance = appearance,
        ) to archivePathToUri
    }

    private suspend fun importBackupArchive(
        document: MemoBackupDocument,
        now: Long,
        readImageBytes: (String) -> ByteArray?,
        readCustomWallpaperBytes: () -> ByteArray?,
        onRestoreAppearance: suspend (BackupAppearance, ByteArray?) -> Unit = { _, _ -> },
    ): BackupImportResult {
        var createdTags = 0
        var importedNotes = 0
        var skippedDuplicates = 0
        var restoredImages = 0
        val savedImageUris = mutableListOf<String>()
        val notesToSchedule = mutableListOf<NoteEntity>()

        try {
            transactionRunner {
                val tagMap = dao.getAllTags()
                    .associateBy { it.name.trim().lowercase() }
                    .toMutableMap()

                suspend fun ensureTag(name: String, icon: String, createdAt: Long, updatedAt: Long): TagEntity? {
                    val trimmed = name.trim()
                    if (trimmed.isEmpty()) return null
                    val key = trimmed.lowercase()
                    tagMap[key]?.let { return it }
                    val entity = TagEntity(
                        name = trimmed,
                        icon = icon.trim(),
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                    )
                    val newId = dao.insertTag(entity)
                    val saved = entity.copy(id = newId)
                    tagMap[key] = saved
                    createdTags++
                    return saved
                }

                document.tags.forEach { backupTag ->
                    ensureTag(
                        name = backupTag.name,
                        icon = backupTag.icon,
                        createdAt = backupTag.createdAt,
                        updatedAt = backupTag.updatedAt,
                    )
                }

                val existingSignatures = dao.getAllNotesWithTodos()
                    .map { full ->
                        NoteSignature(
                            title = full.note.title,
                            body = full.note.body,
                            createdAt = full.note.createdAt,
                            updatedAt = full.note.updatedAt,
                        )
                    }
                    .toMutableSet()

                for (backupNote in document.notes) {
                    val signature = NoteSignature(
                        title = backupNote.title,
                        body = backupNote.body,
                        createdAt = backupNote.createdAt,
                        updatedAt = backupNote.updatedAt,
                    )
                    if (!existingSignatures.add(signature)) {
                        skippedDuplicates++
                        continue
                    }

                    val repeatRule = ReminderRepeatRule.fromName(backupNote.reminderRepeat)
                    val rawReminderAt = backupNote.reminderAt
                    val isActiveReminder = !backupNote.isArchived &&
                        backupNote.deletedAt == null &&
                        !backupNote.reminderDone &&
                        rawReminderAt != null
                    val effectiveReminderAt = if (isActiveReminder) {
                        when {
                            rawReminderAt > now -> rawReminderAt
                            repeatRule != ReminderRepeatRule.NONE -> repeatRule.nextOccurrenceMillis(rawReminderAt, now)
                            else -> rawReminderAt
                        }
                    } else {
                        rawReminderAt
                    }

                    val noteEntity = NoteEntity(
                        title = backupNote.title,
                        body = backupNote.body,
                        isPinned = backupNote.isPinned && backupNote.deletedAt == null,
                        createdAt = backupNote.createdAt,
                        updatedAt = backupNote.updatedAt,
                        reminderAt = effectiveReminderAt,
                        reminderDone = backupNote.reminderDone,
                        reminderRepeat = repeatRule.name,
                        isArchived = backupNote.isArchived,
                        deletedAt = backupNote.deletedAt,
                    )
                    val newNoteId = dao.insertNote(noteEntity)

                    backupNote.todos
                        .sortedBy { it.position }
                        .forEachIndexed { index, todo ->
                            dao.insertTodo(
                                TodoItemEntity(
                                    noteId = newNoteId,
                                    text = todo.text,
                                    isDone = todo.isDone,
                                    position = index,
                                    createdAt = todo.createdAt,
                                    updatedAt = todo.updatedAt,
                                ),
                            )
                        }

                    val resolvedTagIds = backupNote.tagNames.mapNotNull { tagName ->
                        ensureTag(
                            name = tagName,
                            icon = TagEntity.DEFAULT_ICON,
                            createdAt = now,
                            updatedAt = now,
                        )?.id
                    }.distinct()
                    if (resolvedTagIds.isNotEmpty()) {
                        dao.replaceTagsForNote(newNoteId, resolvedTagIds)
                    }

                    var imagePosition = 0
                    for (backupImage in backupNote.images.sortedBy { it.position }) {
                        val bytes = readImageBytes(backupImage.archivePath) ?: continue
                        if (bytes.isEmpty()) continue
                        // 图片落盘失败必须抛出触发事务回滚并清理已写图片，避免提交缺图笔记后因去重无法重试恢复
                        val savedUri = imageStorage.saveImageBytes(newNoteId, bytes)
                        savedImageUris += savedUri
                        dao.insertImage(
                            NoteImageEntity(
                                noteId = newNoteId,
                                uri = savedUri,
                                position = imagePosition++,
                                createdAt = backupImage.createdAt,
                            ),
                        )
                        restoredImages++
                    }

                    if (isActiveReminder && effectiveReminderAt != null && effectiveReminderAt > now) {
                        notesToSchedule += noteEntity.copy(id = newNoteId)
                    }

                    importedNotes++
                }
            }
        } catch (t: Throwable) {
            if (savedImageUris.isNotEmpty()) {
                withContext(NonCancellable) {
                    deleteImageFilesResilient(savedImageUris)
                }
            }
            throw t
        }

        var restoredAppearance = false
        withContext(NonCancellable) {
            notesToSchedule.forEach { note ->
                suspendRunCatching { reminderScheduler.schedule(note) }
            }
            restoredAppearance = document.appearance?.let { app ->
                suspendRunCatching {
                    onRestoreAppearance(app, readCustomWallpaperBytes())
                    true
                }.getOrDefault(false)
            } ?: false
            suspendRunCatching { onDataChanged() }
        }

        return BackupImportResult(
            importedNotes = importedNotes,
            skippedDuplicates = skippedDuplicates,
            createdTags = createdTags,
            restoredImages = restoredImages,
            restoredAppearanceApplied = restoredAppearance,
        )
    }

    private data class NoteSignature(
        val title: String,
        val body: String,
        val createdAt: Long,
        val updatedAt: Long,
    )

    companion object {
        private const val BATCH_CHUNK_SIZE = 500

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
