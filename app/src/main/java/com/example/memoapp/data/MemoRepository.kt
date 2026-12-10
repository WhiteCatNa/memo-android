package com.example.memoapp.data

import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.WorkspaceActionExecutionResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import java.io.InputStream
import java.io.OutputStream

class MemoRepository(
    private val dao: NoteDao,
    private val reminderScheduler: ReminderScheduler,
    private val imageStorage: NoteImageStorage = NoOpNoteImageStorage,
    private val onDataChanged: () -> Unit = {},
) {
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
        return dao.insertNote(
            NoteEntity(
                title = title.trim(),
                body = body,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    suspend fun createNoteFromTemplate(template: NoteTemplate): Long {
        val now = System.currentTimeMillis()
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
        return noteId
    }

    /**
     * 将 AI 整理后的结构化草稿落库为一条完整备忘录，包含待办清单、复用/新建标签及未来提醒调度。
     */
    suspend fun createNoteFromAiDraft(draft: AiMemoDraft): Long {
        val now = System.currentTimeMillis()
        val validReminderAt = draft.reminderAt?.takeIf { it > now }
        val noteEntity = NoteEntity(
            title = draft.title.trim(),
            body = draft.body.trim(),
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

        if (validReminderAt != null) {
            reminderScheduler.schedule(noteEntity.copy(id = noteId))
        }
        onDataChanged()
        return noteId
    }

    /**
     * 为已有备忘录追加 AI 提取出的新待办（大小写不敏感去重），返回实际新增条数。
     */
    suspend fun addTodosToNote(noteId: Long, texts: List<String>): Int {
        val existing = dao.getTodosForNote(noteId)
            .map { it.text.trim().lowercase() }
            .toMutableSet()
        val toAdd = texts
            .map { it.trim() }
            .filter { it.isNotEmpty() && existing.add(it.lowercase()) }
        if (toAdd.isEmpty()) return 0

        val now = System.currentTimeMillis()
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

    /**
     * 为已有备忘录叠加 AI 推荐标签（保留原有标签并自动复用/创建标签实体），返回新挂载数。
     */
    suspend fun addTagNamesToNote(noteId: Long, tagNames: List<String>): Int {
        val now = System.currentTimeMillis()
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

    /**
     * 批量应用 AI 推荐标签结果，返回实际至少新增了 1 个标签的备忘录篇数。
     */
    suspend fun applyBatchTagSuggestions(suggestions: List<BatchTagSuggestion>): Int {
        var affectedNotes = 0
        suggestions.forEach { suggestion ->
            if (addTagNamesToNote(suggestion.noteId, suggestion.tagNames) > 0) {
                affectedNotes++
            }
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
     * 执行用户在全局 AI 对话中确认的操作计划，支持全生命周期笔记与任意内容字段修改。
     */
    suspend fun executeWorkspaceAiActions(actions: List<WorkspaceAiAction>): WorkspaceActionExecutionResult {
        var appliedCount = 0
        val createdIds = mutableListOf<Long>()
        val affectedIds = linkedSetOf<Long>()
        val summaryLines = mutableListOf<String>()

        for (action in actions) {
            val noteId = action.noteId
            when (action.type) {
                WorkspaceAiActionType.CREATE_NOTE -> {
                    if (action.title.isNotBlank() || action.body.isNotBlank() || action.todos.isNotEmpty()) {
                        val newId = createNoteFromAiDraft(
                            AiMemoDraft(
                                title = action.title,
                                body = action.body,
                                todos = action.todos,
                                tagNames = action.tags,
                                reminderAt = action.reminderAt,
                            ),
                        )
                        if (action.pinned == true) setPinned(newId, true)
                        if (action.archived == true) setArchived(newId, true)
                        createdIds += newId
                        affectedIds += newId
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已新建备忘录「${action.title.ifBlank { "未命名" }}」" }
                    }
                }
                WorkspaceAiActionType.DUPLICATE_NOTE -> {
                    val targetId = noteId ?: continue
                    val copiedId = duplicateNote(targetId) ?: continue
                    if (action.title.isNotBlank()) {
                        dao.getNote(copiedId)?.let { copied ->
                            updateNoteContent(copiedId, action.title, copied.body)
                        }
                    }
                    createdIds += copiedId
                    affectedIds += copiedId
                    appliedCount++
                    summaryLines += action.summary.ifBlank { "已复制生成新备忘录 #$copiedId" }
                }
                WorkspaceAiActionType.MERGE_NOTES -> {
                    val sources = action.sourceNoteIds.distinct().mapNotNull { dao.getNoteWithTodos(it) }
                    if (sources.size < 2) continue
                    val target = noteId?.let { id -> sources.firstOrNull { it.note.id == id } ?: dao.getNoteWithTodos(id) }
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

                    val resolvedId = if (target != null) {
                        updateNoteContent(target.note.id, mergedTitle, mergedBody)
                        if (combinedTodos.isNotEmpty()) addTodosToNote(target.note.id, combinedTodos)
                        if (combinedTags.isNotEmpty()) addTagNamesToNote(target.note.id, combinedTags)
                        target.note.id
                    } else {
                        createNoteFromAiDraft(
                            AiMemoDraft(
                                title = mergedTitle,
                                body = mergedBody,
                                todos = combinedTodos,
                                tagNames = combinedTags,
                            ),
                        ).also { createdIds += it }
                    }
                    if (action.flagValue) {
                        sources.forEach { src ->
                            if (src.note.id != resolvedId && !src.note.isTrashed) {
                                setArchived(src.note.id, true)
                                affectedIds += src.note.id
                            }
                        }
                    }
                    affectedIds += resolvedId
                    appliedCount++
                    summaryLines += action.summary.ifBlank { "已合并 ${sources.size} 条备忘录为「$mergedTitle」" }
                }
                WorkspaceAiActionType.UPDATE_NOTE -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    val nextTitle = if (action.clearTitle) "" else action.title.ifBlank { existing.title }
                    val nextBody = if (action.clearBody) "" else action.body.ifBlank { existing.body }
                    updateNoteContent(existing.id, nextTitle, nextBody)
                    if (action.todos.isNotEmpty()) {
                        addTodosToNote(existing.id, action.todos)
                    }
                    if (action.tags.isNotEmpty()) {
                        addTagNamesToNote(existing.id, action.tags)
                    }
                    affectedIds += existing.id
                    appliedCount++
                    summaryLines += action.summary.ifBlank { "已更新备忘录「${nextTitle.ifBlank { "无标题" }}」" }
                }
                WorkspaceAiActionType.APPEND_NOTE -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    val appendBody = action.body.trim()
                    if (appendBody.isNotEmpty()) {
                        val mergedBody = if (existing.body.isBlank()) appendBody else "${existing.body.trimEnd()}\n\n$appendBody"
                        updateNoteContent(existing.id, existing.title, mergedBody)
                        affectedIds += existing.id
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已向「${existing.title.ifBlank { "无标题" }}」追加正文" }
                    }
                }
                WorkspaceAiActionType.PREPEND_NOTE -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    val prependBody = action.body.trim()
                    if (prependBody.isNotEmpty()) {
                        val mergedBody = if (existing.body.isBlank()) prependBody else "$prependBody\n\n${existing.body.trimStart()}"
                        updateNoteContent(existing.id, existing.title, mergedBody)
                        affectedIds += existing.id
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已在「${existing.title.ifBlank { "无标题" }}」开头插入内容" }
                    }
                }
                WorkspaceAiActionType.REPLACE_TEXT -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    val find = action.findText
                    if (find.isEmpty()) continue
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
                        updateNoteContent(existing.id, nextTitle, nextBody)
                        affectedIds += existing.id
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已精准替换「${existing.title.ifBlank { "无标题" }}」中的内容" }
                    }
                }
                WorkspaceAiActionType.ADD_TODOS -> {
                    val targetId = noteId ?: continue
                    if (dao.getNote(targetId) == null) continue
                    val items = if (action.todos.isNotEmpty()) action.todos else listOfNotNull(action.todoText.takeIf { it.isNotBlank() })
                    val added = addTodosToNote(targetId, items)
                    if (added > 0) {
                        affectedIds += targetId
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已添加 $added 条待办" }
                    }
                }
                WorkspaceAiActionType.UPDATE_TODO -> {
                    val targetId = noteId ?: continue
                    val targetQuery = action.todoText.trim()
                    if (targetQuery.isEmpty()) continue
                    val todos = dao.getTodosForNote(targetId)
                    val matched = todos.firstOrNull { it.text.trim().equals(targetQuery, ignoreCase = true) }
                        ?: todos.firstOrNull { it.text.contains(targetQuery, ignoreCase = true) }
                        ?: continue
                    val nextText = action.newTodoText.ifBlank { matched.text }
                    val nextDone = if (action.todoDoneSpecified) action.todoDone else matched.isDone
                    updateTodo(matched, text = nextText, isDone = nextDone)
                    affectedIds += targetId
                    appliedCount++
                    summaryLines += action.summary.ifBlank { "已更新待办「$nextText」" }
                }
                WorkspaceAiActionType.TOGGLE_TODO -> {
                    val targetId = noteId ?: continue
                    val targetQuery = action.todoText.trim()
                    if (targetQuery.isEmpty()) continue
                    val todos = dao.getTodosForNote(targetId)
                    val matched = todos.firstOrNull { it.text.trim().equals(targetQuery, ignoreCase = true) }
                        ?: todos.firstOrNull { it.text.contains(targetQuery, ignoreCase = true) }
                        ?: continue
                    updateTodo(matched, isDone = action.todoDone)
                    affectedIds += targetId
                    appliedCount++
                    summaryLines += action.summary.ifBlank { "已将「${matched.text}」标为${if (action.todoDone) "已完成" else "未完成"}" }
                }
                WorkspaceAiActionType.DELETE_TODO -> {
                    val targetId = noteId ?: continue
                    if (dao.getNote(targetId) == null) continue
                    val targetQuery = action.todoText.trim()
                    if (targetQuery.isNotEmpty()) {
                        val todos = dao.getTodosForNote(targetId)
                        val matched = todos.firstOrNull { it.text.trim().equals(targetQuery, ignoreCase = true) }
                            ?: todos.firstOrNull { it.text.contains(targetQuery, ignoreCase = true) }
                            ?: continue
                        deleteTodo(matched)
                        affectedIds += targetId
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已删除待办「${matched.text}」" }
                    } else if (action.flagValue) {
                        val deleted = deleteCompletedTodos(targetId)
                        if (deleted > 0) {
                            affectedIds += targetId
                            appliedCount++
                            summaryLines += action.summary.ifBlank { "已清理 $deleted 条已完成待办" }
                        }
                    }
                }
                WorkspaceAiActionType.SET_ALL_TODOS_DONE -> {
                    val targetId = noteId ?: continue
                    if (dao.getNote(targetId) == null) continue
                    val updated = setAllTodosDone(targetId, action.flagValue)
                    if (updated > 0) {
                        affectedIds += targetId
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已将 $updated 条待办标为${if (action.flagValue) "已完成" else "未完成"}" }
                    }
                }
                WorkspaceAiActionType.ADD_TAGS -> {
                    val targetId = noteId ?: continue
                    if (dao.getNote(targetId) == null) continue
                    val added = addTagNamesToNote(targetId, action.tags)
                    if (added > 0) {
                        affectedIds += targetId
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已添加 $added 个标签" }
                    }
                }
                WorkspaceAiActionType.REMOVE_TAGS -> {
                    val targetId = noteId ?: continue
                    val noteWithTodos = dao.getNoteWithTodos(targetId) ?: continue
                    val removeLower = action.tags.map { it.trim().removePrefix("#").trim().lowercase() }
                        .filter { it.isNotEmpty() }
                        .toSet()
                    if (removeLower.isEmpty()) continue
                    val remainingIds = noteWithTodos.tags
                        .filterNot { it.name.trim().lowercase() in removeLower }
                        .map { it.id }
                    if (remainingIds.size < noteWithTodos.tags.size) {
                        replaceTagsForNote(targetId, remainingIds)
                        affectedIds += targetId
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已移除标签 ${action.tags.joinToString("、")}" }
                    }
                }
                WorkspaceAiActionType.REPLACE_TAGS -> {
                    val targetId = noteId ?: continue
                    if (dao.getNote(targetId) == null) continue
                    val tagIds = resolveOrCreateTagIds(action.tags, System.currentTimeMillis())
                    replaceTagsForNote(targetId, tagIds)
                    affectedIds += targetId
                    appliedCount++
                    summaryLines += action.summary.ifBlank {
                        if (tagIds.isEmpty()) "已清空全部标签" else "已替换标签为 ${action.tags.joinToString("、")}"
                    }
                }
                WorkspaceAiActionType.SET_PINNED -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    setPinned(existing.id, action.flagValue)
                    affectedIds += existing.id
                    appliedCount++
                    summaryLines += action.summary.ifBlank { "${if (action.flagValue) "已置顶" else "已取消置顶"}「${existing.title.ifBlank { "无标题" }}」" }
                }
                WorkspaceAiActionType.SET_ARCHIVED -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    setArchived(existing.id, action.flagValue)
                    affectedIds += existing.id
                    appliedCount++
                    summaryLines += action.summary.ifBlank { "${if (action.flagValue) "已归档" else "已取消归档"}「${existing.title.ifBlank { "无标题" }}」" }
                }
                WorkspaceAiActionType.SET_REMINDER -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    if (existing.isTrashed) continue
                    val targetTime = if (action.clearReminder) null else action.reminderAt
                    setReminder(existing.id, targetTime)
                    affectedIds += existing.id
                    appliedCount++
                    summaryLines += action.summary.ifBlank { if (targetTime == null) "已清除提醒" else "已更新提醒时间" }
                }
                WorkspaceAiActionType.MOVE_TO_TRASH -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    if (!existing.isTrashed) {
                        moveNoteToTrash(existing.id)
                        affectedIds += existing.id
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已将「${existing.title.ifBlank { "无标题" }}」移入最近删除" }
                    }
                }
                WorkspaceAiActionType.RESTORE_NOTE -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    if (existing.isTrashed) {
                        restoreNoteFromTrash(existing.id)
                        affectedIds += existing.id
                        appliedCount++
                        summaryLines += action.summary.ifBlank { "已恢复「${existing.title.ifBlank { "无标题" }}」" }
                    }
                }
                WorkspaceAiActionType.DELETE_PERMANENTLY -> {
                    val existing = noteId?.let { dao.getNote(it) } ?: continue
                    deleteNote(existing.id)
                    affectedIds.remove(existing.id)
                    appliedCount++
                    summaryLines += action.summary.ifBlank { "已永久删除「${existing.title.ifBlank { "无标题" }}」" }
                }
            }
        }

        onDataChanged()
        return WorkspaceActionExecutionResult(
            appliedCount = appliedCount,
            createdNoteIds = createdIds,
            summaryLines = summaryLines,
            affectedNoteIds = affectedIds.toList(),
        )
    }

    /**
     * 在执行 AI 批量操作前保存所有目标笔记的完整快照；若不包含永久删除操作，则返回可一键回滚的撤销快照。
     */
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

    /**
     * 一键撤销本轮 AI 对话所创建的笔记与修改的所有既有笔记状态（标题、正文、待办、标签、置顶/归档/回收站/提醒）。
     */
    suspend fun undoWorkspaceAiActions(snapshot: WorkspaceUndoSnapshot): Int {
        var revertedCount = 0
        snapshot.createdNoteIds.distinct().forEach { createdId ->
            val existing = dao.getNote(createdId)
            if (existing != null) {
                deleteNote(createdId)
                revertedCount++
            }
        }
        snapshot.previousNotes.forEach { prev ->
            val noteId = prev.note.id
            if (dao.getNote(noteId) != null) {
                dao.updateNoteEntity(prev.note)
            } else {
                dao.insertNote(prev.note)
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
            dao.replaceTagsForNote(noteId, prev.tagIds)
            if (prev.note.reminderAt != null && !prev.note.reminderDone && !prev.note.isTrashed && !prev.note.isArchived) {
                reminderScheduler.schedule(prev.note)
            } else {
                reminderScheduler.cancel(noteId)
            }
            revertedCount++
        }
        onDataChanged()
        return revertedCount
    }

    suspend fun getNotesWithTodosByIds(noteIds: List<Long>): List<NoteWithTodos> {
        val targetSet = noteIds.toSet()
        if (targetSet.isEmpty()) return emptyList()
        return dao.getAllNotesWithTodos().filter { it.note.id in targetSet }
    }

    suspend fun readNoteImageBytes(uri: String): ByteArray? = imageStorage.readImageBytes(uri)

    suspend fun inspectImageStorageStats(): ImageStorageStats = imageStorage.inspectStorageStats()

    suspend fun optimizeImageStorage(): ImageOptimizationResult = imageStorage.optimizeOversizedImages()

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
        uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
            dao.updatePinnedBatch(chunk, pinned, now)
        }
        onDataChanged()
        return uniqueIds.size
    }

    suspend fun setArchived(noteId: Long, archived: Boolean) {
        dao.updateArchived(noteId, archived, System.currentTimeMillis())
        onDataChanged()
    }

    suspend fun setArchivedBatch(noteIds: List<Long>, archived: Boolean): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val now = System.currentTimeMillis()
        uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
            dao.updateArchivedBatch(chunk, archived, now)
        }
        onDataChanged()
        return uniqueIds.size
    }

    suspend fun setReminder(
        noteId: Long,
        reminderAt: Long?,
        repeatRule: ReminderRepeatRule = ReminderRepeatRule.NONE,
    ) {
        val now = System.currentTimeMillis()
        val effectiveRepeat = if (reminderAt == null) ReminderRepeatRule.NONE else repeatRule
        dao.updateReminderWithRepeat(
            noteId = noteId,
            reminderAt = reminderAt,
            reminderDone = reminderAt == null,
            reminderRepeat = effectiveRepeat.name,
            updatedAt = now,
        )

        val note = dao.getNote(noteId)
        if (reminderAt == null || note == null) {
            reminderScheduler.cancel(noteId)
        } else {
            reminderScheduler.schedule(
                note.copy(
                    reminderAt = reminderAt,
                    reminderDone = false,
                    reminderRepeat = effectiveRepeat.name,
                ),
            )
        }
        onDataChanged()
    }

    /**
     * 软删除：将备忘录移入“最近删除”回收站，并同步取消其未触发提醒，
     * 图片与待办数据均保留，便于用户在回收站内随时一键恢复。
     */
    suspend fun moveNoteToTrash(noteId: Long) {
        val now = System.currentTimeMillis()
        dao.moveToTrash(noteId = noteId, deletedAt = now, updatedAt = now)
        reminderScheduler.cancel(noteId)
        onDataChanged()
    }

    /**
     * 批量移入“最近删除”回收站，并取消所有关联提醒任务。
     */
    suspend fun moveNotesToTrash(noteIds: List<Long>): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val now = System.currentTimeMillis()
        uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
            dao.moveToTrashBatch(noteIds = chunk, deletedAt = now, updatedAt = now)
        }
        uniqueIds.forEach { reminderScheduler.cancel(it) }
        return uniqueIds.size
    }

    /**
     * 从“最近删除”回收站恢复指定备忘录，保留其原有的正文、待办、图片与标签关联。
     */
    suspend fun restoreNoteFromTrash(noteId: Long) {
        dao.restoreFromTrash(noteId = noteId, updatedAt = System.currentTimeMillis())
        onDataChanged()
    }

    /**
     * 批量从“最近删除”回收站恢复备忘录。
     */
    suspend fun restoreNotesFromTrash(noteIds: List<Long>): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val now = System.currentTimeMillis()
        uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
            dao.restoreFromTrashBatch(noteIds = chunk, updatedAt = now)
        }
        return uniqueIds.size
    }

    /**
     * 永久删除单条备忘录并清理关联的本地图片与提醒任务。
     */
    suspend fun deleteNote(noteId: Long) {
        // 先收集关联图片路径，删库后再清理磁盘孤儿文件，避免文件泄漏
        val imageUris = dao.getImagesForNote(noteId).map { it.uri }
        dao.getNote(noteId)?.let { dao.deleteNote(it) }
        reminderScheduler.cancel(noteId)
        imageStorage.deleteFiles(imageUris)
        onDataChanged()
    }

    /**
     * 批量永久删除备忘录并同步清理关联的本地磁盘图片与提醒任务。
     */
    suspend fun deleteNotesPermanently(noteIds: List<Long>): Int {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val imageUris = uniqueIds.flatMap { noteId ->
            dao.getImagesForNote(noteId).map { it.uri }
        }
        uniqueIds.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
            dao.deleteNotesByIds(chunk)
        }
        uniqueIds.forEach { reminderScheduler.cancel(it) }
        if (imageUris.isNotEmpty()) {
            imageStorage.deleteFiles(imageUris)
        }
        return uniqueIds.size
    }

    /**
     * 一键清空“最近删除”回收站，同步清理所有关联提醒与本地磁盘图片，返回清除的笔记数。
     */
    suspend fun emptyTrash(): Int {
        val trashedIds = dao.getTrashedNoteIds()
        if (trashedIds.isEmpty()) return 0
        val imageUris = trashedIds.flatMap { noteId ->
            dao.getImagesForNote(noteId).map { it.uri }
        }
        dao.deleteAllTrashedNotes()
        trashedIds.forEach { reminderScheduler.cancel(it) }
        if (imageUris.isNotEmpty()) {
            imageStorage.deleteFiles(imageUris)
        }
        return trashedIds.size
    }

    /**
     * 当新建笔记完全为空（无标题、无正文、无待办、无图片、无标签、无提醒、未置顶未归档未删除）时自动清理，
     * 避免用户误点新建后直接返回在列表残留大量空白条目。
     */
    suspend fun deleteIfBlankDraft(noteId: Long): Boolean {
        val fullNote = dao.getNoteWithTodos(noteId) ?: return false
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
        if (!isBlank) return false
        deleteNote(noteId)
        return true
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
        val ordered = dao.getTodosForNote(noteId).toMutableList()
        val index = ordered.indexOfFirst { it.id == todoId }
        if (index < 0) return false
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in ordered.indices) return false

        val moved = ordered.removeAt(index)
        ordered.add(targetIndex, moved)

        val now = System.currentTimeMillis()
        val reindexed = ordered.mapIndexed { pos, item ->
            if (item.position != pos) item.copy(position = pos, updatedAt = now) else item
        }
        dao.updateTodos(reindexed)
        dao.touchNote(noteId, now)
        return true
    }

    /**
     * 复制一条完整备忘录（包含标题、正文、待办清单、标签及独立拷贝的图片副本），
     * 副本默认取消置顶、不归档、不继承旧提醒，适合将常用模板一键复用。
     */
    suspend fun duplicateNote(noteId: Long): Long? {
        val source = dao.getNoteWithTodos(noteId) ?: return null
        val now = System.currentTimeMillis()
        val newTitle = if (source.note.title.isBlank()) {
            ""
        } else {
            "${source.note.title.trim()}（副本）"
        }
        val newNoteId = dao.insertNote(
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
                    noteId = newNoteId,
                    text = todo.text,
                    isDone = todo.isDone,
                    position = index,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }

        if (source.tags.isNotEmpty()) {
            dao.replaceTagsForNote(newNoteId, source.tags.map { it.id }.distinct())
        }

        source.images.sortedBy { it.position }.forEachIndexed { index, image ->
            val copiedUri = runCatching {
                imageStorage.duplicateForNote(newNoteId, image.uri)
            }.getOrNull()
            if (copiedUri != null) {
                dao.insertImage(
                    NoteImageEntity(
                        noteId = newNoteId,
                        uri = copiedUri,
                        position = index,
                        createdAt = now,
                    ),
                )
            }
        }

        return newNoteId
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
        addImage(noteId, copiedUri)
        return copiedUri
    }

    suspend fun deleteImage(image: NoteImageEntity) {
        dao.deleteImage(image)
        dao.touchNote(image.noteId, System.currentTimeMillis())
        imageStorage.deleteFile(image.uri)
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
        return importBackupArchive(ParsedBackupArchive(document = document, imageBytesByPath = emptyMap()), now)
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
    ): BackupImportResult {
        val parsed = MemoBackupArchive.readArchiveOrJson(input)
        return importBackupArchive(parsed, now, onRestoreAppearance)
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
        parsed: ParsedBackupArchive,
        now: Long,
        onRestoreAppearance: suspend (BackupAppearance, ByteArray?) -> Unit = { _, _ -> },
    ): BackupImportResult {
        val document = parsed.document

        val tagMap = dao.getAllTags()
            .associateBy { it.name.trim().lowercase() }
            .toMutableMap()
        var createdTags = 0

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

        var importedNotes = 0
        var skippedDuplicates = 0
        var restoredImages = 0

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

            val noteEntity = NoteEntity(
                title = backupNote.title,
                body = backupNote.body,
                isPinned = backupNote.isPinned && backupNote.deletedAt == null,
                createdAt = backupNote.createdAt,
                updatedAt = backupNote.updatedAt,
                reminderAt = backupNote.reminderAt,
                reminderDone = backupNote.reminderDone,
                reminderRepeat = ReminderRepeatRule.fromName(backupNote.reminderRepeat).name,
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

            backupNote.images
                .sortedBy { it.position }
                .forEachIndexed { index, backupImage ->
                    val bytes = parsed.imageBytesByPath[backupImage.archivePath] ?: return@forEachIndexed
                    if (bytes.isEmpty()) return@forEachIndexed
                    val savedUri = runCatching {
                        imageStorage.saveImageBytes(newNoteId, bytes)
                    }.getOrNull() ?: return@forEachIndexed
                    dao.insertImage(
                        NoteImageEntity(
                            noteId = newNoteId,
                            uri = savedUri,
                            position = index,
                            createdAt = backupImage.createdAt,
                        ),
                    )
                    restoredImages++
                }

            val reminderAt = backupNote.reminderAt
            if (backupNote.deletedAt == null && !backupNote.reminderDone && reminderAt != null && reminderAt > now) {
                reminderScheduler.schedule(noteEntity.copy(id = newNoteId))
            }

            importedNotes++
        }

        val restoredAppearance = document.appearance?.let { app ->
            onRestoreAppearance(app, parsed.customWallpaperBytes)
            true
        } ?: false
        onDataChanged()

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
