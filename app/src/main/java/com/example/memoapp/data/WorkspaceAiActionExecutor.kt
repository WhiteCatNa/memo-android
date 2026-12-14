package com.example.memoapp.data

import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.WorkspaceActionExecutionResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * 全局 AI 工作台批量操作与事务级撤销执行器：
 * 在单个数据库事务内原子执行批量笔记操作，延迟提醒调度、磁盘图片清理与小组件刷新至提交成功后。
 */
internal class WorkspaceAiActionExecutor(
    private val dao: NoteDao,
    private val reminderScheduler: ReminderScheduler,
    private val imageStorage: NoteImageStorage,
    private val onDataChanged: () -> Unit,
    private val transactionRunner: suspend (suspend () -> Unit) -> Unit,
    private val duplicateInTx: suspend (noteId: Long, copiedImageUris: MutableList<String>) -> Long?,
    private val computeRescheduledNote: suspend (noteId: Long, now: Long) -> NoteEntity?,
) {
    private class BatchExecutionContext {
        var appliedCount: Int = 0
        val createdIds = mutableListOf<Long>()
        val affectedIds = linkedSetOf<Long>()
        val summaryLines = mutableListOf<String>()
        val notesToSchedule = linkedMapOf<Long, NoteEntity>()
        val noteIdsToCancel = linkedSetOf<Long>()
        val imageUrisToDeleteAfterCommit = mutableListOf<String>()
        val copiedImageUrisToRollback = mutableListOf<String>()

        fun scheduleReminder(note: NoteEntity) {
            noteIdsToCancel.remove(note.id)
            notesToSchedule[note.id] = note
        }

        fun cancelReminder(noteId: Long) {
            notesToSchedule.remove(noteId)
            noteIdsToCancel += noteId
        }
    }

    suspend fun executeWorkspaceAiActions(actions: List<WorkspaceAiAction>): WorkspaceActionExecutionResult {
        val ctx = BatchExecutionContext()
        try {
            transactionRunner {
                for (action in actions) {
                    dispatchWorkspaceActionInTx(action, ctx)
                }
            }
        } catch (t: Throwable) {
            if (ctx.copiedImageUrisToRollback.isNotEmpty()) {
                withContext(NonCancellable) {
                    suspendRunCatching { imageStorage.deleteFiles(ctx.copiedImageUrisToRollback) }
                }
            }
            throw t
        }

        ctx.noteIdsToCancel.forEach { reminderScheduler.cancel(it) }
        ctx.notesToSchedule.values.forEach { reminderScheduler.schedule(it) }
        if (ctx.imageUrisToDeleteAfterCommit.isNotEmpty()) {
            imageStorage.deleteFiles(ctx.imageUrisToDeleteAfterCommit)
        }
        onDataChanged()
        return WorkspaceActionExecutionResult(
            appliedCount = ctx.appliedCount,
            createdNoteIds = ctx.createdIds,
            summaryLines = ctx.summaryLines,
            affectedNoteIds = ctx.affectedIds.toList(),
        )
    }

    suspend fun executeWorkspaceAiActionsWithSnapshot(
        messageId: Long,
        actions: List<WorkspaceAiAction>,
    ): Pair<WorkspaceActionExecutionResult, WorkspaceUndoSnapshot?> {
        val candidateIds = buildSet {
            actions.forEach { action ->
                action.noteId?.takeIf { it > 0L }?.let(::add)
                action.sourceNoteIds.filter { it > 0L }.forEach(::add)
            }
        }
        val previousNotes = candidateIds.mapNotNull { id ->
            dao.getNoteWithTodos(id)?.let { full ->
                NoteFullSnapshot(
                    note = full.note,
                    todos = full.todos.sortedWith(compareBy({ it.position }, { it.id })),
                    tagIds = full.tags.map { it.id },
                )
            }
        }

        val result = executeWorkspaceAiActions(actions)
        val hasPermanentDelete = actions.any { it.type == WorkspaceAiActionType.DELETE_PERMANENTLY }
        val snapshot = if (result.appliedCount > 0 && !hasPermanentDelete) {
            WorkspaceUndoSnapshot(
                messageId = messageId,
                previousNotes = previousNotes,
                createdNoteIds = result.createdNoteIds,
                summary = result.summaryLines.joinToString("；"),
            )
        } else {
            null
        }
        return result to snapshot
    }

    suspend fun undoWorkspaceAiActions(snapshot: WorkspaceUndoSnapshot): Int {
        var revertedCount = 0
        val deletedNoteIds = mutableListOf<Long>()
        val deletedImageUris = mutableListOf<String>()
        val notesToSchedule = mutableListOf<NoteEntity>()
        val noteIdsToCancel = mutableListOf<Long>()
        val now = System.currentTimeMillis()

        transactionRunner {
            val existingTagIds = dao.getAllTags().map { it.id }.toSet()
            snapshot.createdNoteIds.distinct().forEach { createdId ->
                val existing = dao.getNote(createdId)
                if (existing != null) {
                    deletedImageUris += dao.getImagesForNote(createdId).map { it.uri }
                    dao.deleteNote(existing)
                    deletedNoteIds += createdId
                    revertedCount++
                }
            }
            snapshot.previousNotes.forEach { prev ->
                val noteId = prev.note.id
                val repeatRule = prev.note.repeatRule
                val rawReminderAt = prev.note.reminderAt
                val canSchedule = rawReminderAt != null &&
                    !prev.note.reminderDone &&
                    !prev.note.isTrashed &&
                    !prev.note.isArchived
                val effectiveReminderAt = if (canSchedule) {
                    when {
                        rawReminderAt > now -> rawReminderAt
                        repeatRule != ReminderRepeatRule.NONE -> repeatRule.nextOccurrenceMillis(rawReminderAt, now)
                        else -> rawReminderAt
                    }
                } else {
                    rawReminderAt
                }
                val noteToRestore = prev.note.copy(reminderAt = effectiveReminderAt)
                if (dao.getNote(noteId) != null) {
                    dao.updateNoteEntity(noteToRestore)
                } else {
                    dao.insertNote(noteToRestore)
                }
                dao.deleteTodosForNote(noteId)
                prev.todos.forEachIndexed { idx, todo ->
                    dao.insertTodo(
                        todo.copy(
                            id = 0,
                            noteId = noteId,
                            position = idx,
                        ),
                    )
                }
                val validTagIds = prev.tagIds.distinct().filter { it in existingTagIds }
                dao.replaceTagsForNote(noteId, validTagIds)
                if (canSchedule && effectiveReminderAt != null && effectiveReminderAt > now) {
                    notesToSchedule += noteToRestore
                } else {
                    noteIdsToCancel += noteId
                }
                revertedCount++
            }
        }

        deletedNoteIds.forEach { reminderScheduler.cancel(it) }
        noteIdsToCancel.forEach { reminderScheduler.cancel(it) }
        notesToSchedule.forEach { reminderScheduler.schedule(it) }
        if (deletedImageUris.isNotEmpty()) {
            imageStorage.deleteFiles(deletedImageUris)
        }
        onDataChanged()
        return revertedCount
    }

    private suspend fun dispatchWorkspaceActionInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        when (action.type) {
            WorkspaceAiActionType.CREATE_NOTE -> executeCreateNoteInTx(action, ctx)
            WorkspaceAiActionType.DUPLICATE_NOTE -> executeDuplicateNoteInTx(action, ctx)
            WorkspaceAiActionType.MERGE_NOTES -> executeMergeNotesInTx(action, ctx)
            WorkspaceAiActionType.UPDATE_NOTE -> executeUpdateNoteInTx(action, ctx)
            WorkspaceAiActionType.APPEND_NOTE -> executeAppendNoteInTx(action, ctx)
            WorkspaceAiActionType.PREPEND_NOTE -> executePrependNoteInTx(action, ctx)
            WorkspaceAiActionType.REPLACE_TEXT -> executeReplaceTextInTx(action, ctx)
            WorkspaceAiActionType.ADD_TODOS -> executeAddTodosInTx(action, ctx)
            WorkspaceAiActionType.UPDATE_TODO -> executeUpdateTodoInTx(action, ctx)
            WorkspaceAiActionType.TOGGLE_TODO -> executeToggleTodoInTx(action, ctx)
            WorkspaceAiActionType.DELETE_TODO -> executeDeleteTodoInTx(action, ctx)
            WorkspaceAiActionType.SET_ALL_TODOS_DONE -> executeSetAllTodosDoneInTx(action, ctx)
            WorkspaceAiActionType.ADD_TAGS -> executeAddTagsInTx(action, ctx)
            WorkspaceAiActionType.REMOVE_TAGS -> executeRemoveTagsInTx(action, ctx)
            WorkspaceAiActionType.REPLACE_TAGS -> executeReplaceTagsInTx(action, ctx)
            WorkspaceAiActionType.SET_PINNED -> executeSetPinnedInTx(action, ctx)
            WorkspaceAiActionType.SET_ARCHIVED -> executeSetArchivedInTx(action, ctx)
            WorkspaceAiActionType.SET_REMINDER -> executeSetReminderInTx(action, ctx)
            WorkspaceAiActionType.MOVE_TO_TRASH -> executeMoveToTrashInTx(action, ctx)
            WorkspaceAiActionType.RESTORE_NOTE -> executeRestoreNoteInTx(action, ctx)
            WorkspaceAiActionType.DELETE_PERMANENTLY -> executeDeletePermanentlyInTx(action, ctx)
        }
    }

    private suspend fun executeCreateNoteInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        if (action.title.isBlank() && action.body.isBlank() && action.todos.isEmpty()) return
        val now = System.currentTimeMillis()
        val (newId, noteToSchedule) = createNoteFromAiDraftInTx(
            draft = AiMemoDraft(
                title = action.title,
                body = action.body,
                todos = action.todos,
                tagNames = action.tags,
                reminderAt = action.reminderAt,
            ),
            isPinned = action.pinned == true,
            isArchived = action.archived == true,
            now = now,
        )
        if (noteToSchedule != null) {
            ctx.scheduleReminder(noteToSchedule)
        } else if (action.archived == true && action.reminderAt != null) {
            ctx.cancelReminder(newId)
        }
        ctx.createdIds += newId
        ctx.affectedIds += newId
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已新建备忘录「${action.title.ifBlank { "未命名" }}」" }
    }

    private suspend fun executeDuplicateNoteInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val targetId = action.noteId ?: return
        val copiedId = duplicateInTx(targetId, ctx.copiedImageUrisToRollback) ?: return
        if (action.title.isNotBlank()) {
            dao.getNote(copiedId)?.let { copied ->
                dao.updateNoteContent(copiedId, action.title, copied.body, System.currentTimeMillis())
            }
        }
        ctx.createdIds += copiedId
        ctx.affectedIds += copiedId
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已复制生成新备忘录 #$copiedId" }
    }

    private suspend fun executeMergeNotesInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val sources = action.sourceNoteIds.distinct().mapNotNull { dao.getNoteWithTodos(it) }
        if (sources.size < 2) return
        val target = action.noteId?.let { id -> sources.firstOrNull { it.note.id == id } ?: dao.getNoteWithTodos(id) }
        val mergedTitle = action.title.ifBlank {
            target?.note?.title?.takeIf { it.isNotBlank() }
                ?: sources.firstOrNull { it.note.title.isNotBlank() }?.note?.title
                ?: "合并备忘录"
        }
        val mergedBody = action.body.trim().ifEmpty {
            sources.mapNotNull { src ->
                val t = src.note.title.trim()
                val b = src.note.body.trim()
                when {
                    t.isNotEmpty() && b.isNotEmpty() -> "## $t\n$b"
                    b.isNotEmpty() -> b
                    t.isNotEmpty() -> "## $t"
                    else -> null
                }
            }.joinToString("\n\n")
        }
        val combinedTodos = sources.flatMap { it.todos }
            .map { it.text.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val combinedTags = sources.flatMap { it.tags }
            .map { it.name.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        val now = System.currentTimeMillis()
        val resolvedId = if (target != null) {
            dao.updateNoteContent(target.note.id, mergedTitle, mergedBody, now)
            if (combinedTodos.isNotEmpty()) addTodosToNoteInTx(target.note.id, combinedTodos, now)
            if (combinedTags.isNotEmpty()) addTagNamesToNoteInTx(target.note.id, combinedTags, now)
            target.note.id
        } else {
            val (createdId, _) = createNoteFromAiDraftInTx(
                draft = AiMemoDraft(
                    title = mergedTitle,
                    body = mergedBody,
                    todos = combinedTodos,
                    tagNames = combinedTags,
                ),
                now = now,
            )
            ctx.createdIds += createdId
            createdId
        }
        if (action.flagValue) {
            sources.forEach { src ->
                if (src.note.id != resolvedId && !src.note.isTrashed) {
                    dao.updateArchived(src.note.id, true, now)
                    ctx.cancelReminder(src.note.id)
                    ctx.affectedIds += src.note.id
                }
            }
        }
        ctx.affectedIds += resolvedId
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已合并 ${sources.size} 条备忘录为「$mergedTitle」" }
    }

    private suspend fun executeUpdateNoteInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        val now = System.currentTimeMillis()
        val nextTitle = if (action.clearTitle) "" else action.title.ifBlank { existing.title }
        val nextBody = if (action.clearBody) "" else action.body.ifBlank { existing.body }
        dao.updateNoteContent(existing.id, nextTitle, nextBody, now)
        if (action.todos.isNotEmpty()) {
            addTodosToNoteInTx(existing.id, action.todos, now)
        }
        if (action.tags.isNotEmpty()) {
            addTagNamesToNoteInTx(existing.id, action.tags, now)
        }
        ctx.affectedIds += existing.id
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已更新备忘录「${nextTitle.ifBlank { "无标题" }}」" }
    }

    private suspend fun executeAppendNoteInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        val appendBody = action.body.trim()
        if (appendBody.isEmpty()) return
        val mergedBody = if (existing.body.isBlank()) appendBody else "${existing.body.trimEnd()}\n\n$appendBody"
        dao.updateNoteContent(existing.id, existing.title, mergedBody, System.currentTimeMillis())
        ctx.affectedIds += existing.id
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已向「${existing.title.ifBlank { "无标题" }}」追加正文" }
    }

    private suspend fun executePrependNoteInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        val prependBody = action.body.trim()
        if (prependBody.isEmpty()) return
        val mergedBody = if (existing.body.isBlank()) prependBody else "$prependBody\n\n${existing.body.trimStart()}"
        dao.updateNoteContent(existing.id, existing.title, mergedBody, System.currentTimeMillis())
        ctx.affectedIds += existing.id
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已在「${existing.title.ifBlank { "无标题" }}」开头插入内容" }
    }

    private suspend fun executeReplaceTextInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        val find = action.findText
        if (find.isEmpty()) return
        val exactMatch = existing.title.contains(find) || existing.body.contains(find)
        val ignoreCase = !exactMatch
        val nextTitle = if (action.replaceAll) {
            existing.title.replace(find, action.replaceText, ignoreCase = ignoreCase)
        } else {
            existing.title.replaceFirst(find, action.replaceText, ignoreCase = ignoreCase)
        }
        val nextBody = if (action.replaceAll || nextTitle == existing.title) {
            if (action.replaceAll) {
                existing.body.replace(find, action.replaceText, ignoreCase = ignoreCase)
            } else {
                existing.body.replaceFirst(find, action.replaceText, ignoreCase = ignoreCase)
            }
        } else {
            existing.body
        }
        if (nextTitle != existing.title || nextBody != existing.body) {
            dao.updateNoteContent(existing.id, nextTitle, nextBody, System.currentTimeMillis())
            ctx.affectedIds += existing.id
            ctx.appliedCount++
            ctx.summaryLines += action.summary.ifBlank { "已精准替换「${existing.title.ifBlank { "无标题" }}」中的内容" }
        }
    }

    private suspend fun executeAddTodosInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val targetId = action.noteId ?: return
        if (dao.getNote(targetId) == null) return
        val items = if (action.todos.isNotEmpty()) action.todos else listOfNotNull(action.todoText.takeIf { it.isNotBlank() })
        val added = addTodosToNoteInTx(targetId, items, System.currentTimeMillis())
        if (added > 0) {
            ctx.affectedIds += targetId
            ctx.appliedCount++
            ctx.summaryLines += action.summary.ifBlank { "已添加 $added 条待办" }
        }
    }

    private suspend fun executeUpdateTodoInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val targetId = action.noteId ?: return
        val matched = findMatchingTodo(targetId, action.todoText) ?: return
        val nextText = action.newTodoText.ifBlank { matched.text }
        val nextDone = if (action.todoDoneSpecified) action.todoDone else matched.isDone
        val now = System.currentTimeMillis()
        dao.updateTodo(matched.copy(text = nextText, isDone = nextDone, updatedAt = now))
        dao.touchNote(targetId, now)
        ctx.affectedIds += targetId
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已更新待办「$nextText」" }
    }

    private suspend fun executeToggleTodoInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val targetId = action.noteId ?: return
        val matched = findMatchingTodo(targetId, action.todoText) ?: return
        val now = System.currentTimeMillis()
        dao.updateTodo(matched.copy(isDone = action.todoDone, updatedAt = now))
        dao.touchNote(targetId, now)
        ctx.affectedIds += targetId
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已将「${matched.text}」标为${if (action.todoDone) "已完成" else "未完成"}" }
    }

    private suspend fun executeDeleteTodoInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val targetId = action.noteId ?: return
        if (dao.getNote(targetId) == null) return
        val targetQuery = action.todoText.trim()
        val now = System.currentTimeMillis()
        if (targetQuery.isNotEmpty()) {
            val matched = findMatchingTodo(targetId, targetQuery) ?: return
            dao.deleteTodo(matched)
            dao.touchNote(targetId, now)
            ctx.affectedIds += targetId
            ctx.appliedCount++
            ctx.summaryLines += action.summary.ifBlank { "已删除待办「${matched.text}」" }
        } else if (action.flagValue) {
            val deleted = dao.deleteCompletedTodos(targetId)
            if (deleted > 0) {
                dao.touchNote(targetId, now)
                ctx.affectedIds += targetId
                ctx.appliedCount++
                ctx.summaryLines += action.summary.ifBlank { "已清理 $deleted 条已完成待办" }
            }
        }
    }

    private suspend fun executeSetAllTodosDoneInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val targetId = action.noteId ?: return
        if (dao.getNote(targetId) == null) return
        val now = System.currentTimeMillis()
        val updated = dao.setAllTodosDone(targetId, action.flagValue, now)
        if (updated > 0) {
            dao.touchNote(targetId, now)
            ctx.affectedIds += targetId
            ctx.appliedCount++
            ctx.summaryLines += action.summary.ifBlank { "已将 $updated 条待办标为${if (action.flagValue) "已完成" else "未完成"}" }
        }
    }

    private suspend fun executeAddTagsInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val targetId = action.noteId ?: return
        if (dao.getNote(targetId) == null) return
        val added = addTagNamesToNoteInTx(targetId, action.tags, System.currentTimeMillis())
        if (added > 0) {
            ctx.affectedIds += targetId
            ctx.appliedCount++
            ctx.summaryLines += action.summary.ifBlank { "已添加 $added 个标签" }
        }
    }

    private suspend fun executeRemoveTagsInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val targetId = action.noteId ?: return
        val noteWithTodos = dao.getNoteWithTodos(targetId) ?: return
        val removeLower = action.tags
            .map { it.trim().removePrefix("#").trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
        if (removeLower.isEmpty()) return
        val remainingIds = noteWithTodos.tags
            .filterNot { it.name.trim().lowercase() in removeLower }
            .map { it.id }
        if (remainingIds.size < noteWithTodos.tags.size) {
            dao.replaceTagsForNote(targetId, remainingIds.distinct())
            dao.touchNote(targetId, System.currentTimeMillis())
            ctx.affectedIds += targetId
            ctx.appliedCount++
            ctx.summaryLines += action.summary.ifBlank { "已移除标签 ${action.tags.joinToString("、")}" }
        }
    }

    private suspend fun executeReplaceTagsInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val targetId = action.noteId ?: return
        if (dao.getNote(targetId) == null) return
        val now = System.currentTimeMillis()
        val tagIds = resolveOrCreateTagIds(action.tags, now)
        dao.replaceTagsForNote(targetId, tagIds.distinct())
        dao.touchNote(targetId, now)
        ctx.affectedIds += targetId
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank {
            if (tagIds.isEmpty()) "已清空全部标签" else "已替换标签为 ${action.tags.joinToString("、")}"
        }
    }

    private suspend fun executeSetPinnedInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        dao.updatePinned(existing.id, action.flagValue, System.currentTimeMillis())
        ctx.affectedIds += existing.id
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "${if (action.flagValue) "已置顶" else "已取消置顶"}「${existing.title.ifBlank { "无标题" }}」" }
    }

    private suspend fun executeSetArchivedInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        val now = System.currentTimeMillis()
        dao.updateArchived(existing.id, action.flagValue, now)
        if (action.flagValue) {
            ctx.cancelReminder(existing.id)
        } else {
            computeRescheduledNote(existing.id, now)?.let { ctx.scheduleReminder(it) }
        }
        ctx.affectedIds += existing.id
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "${if (action.flagValue) "已归档" else "已取消归档"}「${existing.title.ifBlank { "无标题" }}」" }
    }

    private suspend fun executeSetReminderInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        if (existing.isTrashed || existing.isArchived) return
        val now = System.currentTimeMillis()
        val targetTime = if (action.clearReminder) null else action.reminderAt
        if (!action.clearReminder && (targetTime == null || targetTime <= now)) return
        val effectiveRepeat = if (targetTime == null) ReminderRepeatRule.NONE else existing.repeatRule
        dao.updateReminderWithRepeat(
            noteId = existing.id,
            reminderAt = targetTime,
            reminderDone = targetTime == null,
            reminderRepeat = effectiveRepeat.name,
            updatedAt = now,
        )
        val note = dao.getNote(existing.id)
        if (targetTime == null || note == null || note.isArchived || note.isTrashed) {
            ctx.cancelReminder(existing.id)
        } else {
            ctx.scheduleReminder(
                note.copy(
                    reminderAt = targetTime,
                    reminderDone = false,
                    reminderRepeat = effectiveRepeat.name,
                ),
            )
        }
        ctx.affectedIds += existing.id
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { if (targetTime == null) "已清除提醒" else "已更新提醒时间" }
    }

    private suspend fun executeMoveToTrashInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        if (existing.isTrashed) return
        val now = System.currentTimeMillis()
        dao.moveToTrash(noteId = existing.id, deletedAt = now, updatedAt = now)
        ctx.cancelReminder(existing.id)
        ctx.affectedIds += existing.id
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已将「${existing.title.ifBlank { "无标题" }}」移入最近删除" }
    }

    private suspend fun executeRestoreNoteInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        if (!existing.isTrashed) return
        dao.restoreFromTrash(noteId = existing.id, updatedAt = System.currentTimeMillis())
        ctx.affectedIds += existing.id
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已恢复「${existing.title.ifBlank { "无标题" }}」" }
    }

    private suspend fun executeDeletePermanentlyInTx(
        action: WorkspaceAiAction,
        ctx: BatchExecutionContext,
    ) {
        val existing = action.noteId?.let { dao.getNote(it) } ?: return
        val imageUris = dao.getImagesForNote(existing.id).map { it.uri }
        dao.deleteNote(existing)
        ctx.imageUrisToDeleteAfterCommit += imageUris
        ctx.cancelReminder(existing.id)
        ctx.affectedIds.remove(existing.id)
        ctx.appliedCount++
        ctx.summaryLines += action.summary.ifBlank { "已永久删除「${existing.title.ifBlank { "无标题" }}」" }
    }

    private suspend fun findMatchingTodo(noteId: Long, rawQuery: String): TodoItemEntity? {
        val targetQuery = rawQuery.trim()
        if (targetQuery.isEmpty()) return null
        val todos = dao.getTodosForNote(noteId)
        return todos.firstOrNull { it.text.trim().equals(targetQuery, ignoreCase = true) }
            ?: todos.firstOrNull { it.text.contains(targetQuery, ignoreCase = true) }
    }

    suspend fun createNoteFromAiDraftInTx(
        draft: AiMemoDraft,
        isPinned: Boolean = false,
        isArchived: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ): Pair<Long, NoteEntity?> {
        val validReminderAt = draft.reminderAt?.takeIf { it > now }
        val noteEntity = NoteEntity(
            title = draft.title.trim(),
            body = draft.body.trim(),
            isPinned = isPinned,
            isArchived = isArchived,
            createdAt = now,
            updatedAt = now,
            reminderAt = validReminderAt,
            reminderDone = validReminderAt == null,
        )
        val noteId = dao.insertNote(noteEntity)

        draft.todos
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .forEachIndexed { index, text ->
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

        val resolvedTagIds = resolveOrCreateTagIds(draft.tagNames, now)
        if (resolvedTagIds.isNotEmpty()) {
            dao.replaceTagsForNote(noteId, resolvedTagIds)
        }

        val noteToSchedule = if (!isArchived && validReminderAt != null) {
            noteEntity.copy(id = noteId)
        } else {
            null
        }
        return noteId to noteToSchedule
    }

    suspend fun addTodosToNoteInTx(noteId: Long, texts: List<String>, now: Long): Int {
        val existing = dao.getTodosForNote(noteId)
            .map { it.text.trim().lowercase() }
            .toMutableSet()
        val toAdd = texts
            .map { it.trim() }
            .filter { it.isNotEmpty() && existing.add(it.lowercase()) }
        if (toAdd.isEmpty()) return 0

        var nextPos = dao.maxTodoPosition(noteId) + 1
        toAdd.forEach { text ->
            dao.insertTodo(
                TodoItemEntity(
                    noteId = noteId,
                    text = text,
                    isDone = false,
                    position = nextPos++,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        dao.touchNote(noteId, now)
        return toAdd.size
    }

    suspend fun addTagNamesToNoteInTx(noteId: Long, tagNames: List<String>, now: Long): Int {
        val resolvedIds = resolveOrCreateTagIds(tagNames, now)
        if (resolvedIds.isEmpty()) return 0

        val currentTagIds = dao.getNoteWithTodos(noteId)?.tags.orEmpty().map { it.id }.toSet()
        val toInsert = resolvedIds.filter { it !in currentTagIds }
        if (toInsert.isEmpty()) return 0

        toInsert.forEach { tagId ->
            dao.insertNoteTag(NoteTagCrossRef(noteId = noteId, tagId = tagId))
        }
        dao.touchNote(noteId, now)
        return toInsert.size
    }

    private suspend fun resolveOrCreateTagIds(
        rawTagNames: List<String>,
        now: Long,
    ): List<Long> {
        val cleanTagNames = rawTagNames
            .map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        if (cleanTagNames.isEmpty()) return emptyList()

        val existingByLower = dao.getAllTags()
            .associateBy { it.name.trim().lowercase() }
            .toMutableMap()
        return cleanTagNames.map { tagName ->
            val key = tagName.lowercase()
            val existing = existingByLower[key]
            if (existing != null) {
                existing.id
            } else {
                val createdId = dao.insertTag(
                    TagEntity(
                        name = tagName,
                        icon = TagEntity.DEFAULT_ICON,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                existingByLower[key] = TagEntity(
                    id = createdId,
                    name = tagName,
                    icon = TagEntity.DEFAULT_ICON,
                    createdAt = now,
                    updatedAt = now,
                )
                createdId
            }
        }
    }
}
