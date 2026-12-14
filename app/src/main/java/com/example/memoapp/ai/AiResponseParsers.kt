package com.example.memoapp.ai

import java.time.ZoneId

/**
 * AI 业务结构化结果解析器（纯 Kotlin，零 Android 依赖）：
 * 解析备忘录草稿、单篇动作、工作区问答及指令、批量打标签与多模态识图草稿。
 */
internal object AiResponseParsers {
    private const val MAX_WORKSPACE_ACTIONS = 40

    fun parseStreamingWorkspaceQa(
        rawText: String,
        validNoteIds: Set<Long>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WorkspaceQaResult {
        val cleaned = AiJsonSanitizer.stripThinkAndFences(rawText)
        val refs = AiJsonSanitizer.refIdsLineRegex.findAll(cleaned)
            .flatMap { match ->
                match.groupValues[1]
                    .split(',')
                    .mapNotNull { it.trim().toLongOrNull() }
                    .asSequence()
            }
            .filter { it in validNoteIds }
            .distinct()
            .toList()

        val actionBlocks = AiJsonSanitizer.extractActionsJsonBlocks(cleaned)
        val actions = actionBlocks
            .asSequence()
            .flatMap { block ->
                val rawArray = AiJsonSanitizer.parseJsonValueSafe(block.jsonArrayText)
                parseWorkspaceActions(rawArray, validNoteIds, nowMillis, zoneId).asSequence()
            }
            .take(MAX_WORKSPACE_ACTIONS)
            .toList()

        val answer = AiJsonSanitizer.stripActionsJsonBlocks(cleaned, actionBlocks)
            .replace(AiJsonSanitizer.refIdsLineRegex, "")
            .trim()
            .ifEmpty {
                if (actions.isNotEmpty()) "已为你准备好以下 ${actions.size} 项备忘录操作，确认后即可生效：" else ""
            }
        if (answer.isBlank()) {
            throw IllegalStateException("AI 未返回有效回答，请重试")
        }
        return WorkspaceQaResult(answer = answer, referencedNoteIds = refs, actions = actions)
    }

    fun parseNoteActionResult(
        action: NoteAiAction,
        rawContent: String,
        existingTodos: List<String>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): NoteAiResult {
        val cleanedText = AiJsonSanitizer.stripThinkAndFences(rawContent)
        val obj = AiJsonSanitizer.unwrapJsonObject(cleanedText)

        return when (action) {
            NoteAiAction.POLISH, NoteAiAction.SUMMARIZE, NoteAiAction.EXPAND, NoteAiAction.CUSTOM -> {
                val text = ((obj?.get("result") ?: obj?.get("body") ?: obj?.get("summary") ?: obj?.get("content")) as? String)
                    ?.trim()
                    .orEmpty()
                    .ifEmpty { cleanedText }
                if (text.isBlank()) throw IllegalStateException("AI 返回内容为空，请重试")
                NoteAiResult(action = action, text = text)
            }
            NoteAiAction.SUGGEST_TITLE -> {
                val title = ((obj?.get("title") ?: obj?.get("result")) as? String)
                    ?.trim()
                    .orEmpty()
                    .ifEmpty { cleanedText.lineSequence().firstOrNull().orEmpty().trim() }
                    .removeSurrounding("\"")
                    .removeSurrounding("《", "》")
                    .take(AiJsonSanitizer.MAX_TITLE_LENGTH)
                if (title.isBlank()) throw IllegalStateException("AI 未能生成有效标题，请重试")
                NoteAiResult(action = action, text = title, suggestedTitle = title)
            }
            NoteAiAction.EXTRACT_TODOS -> {
                val existingNormalized = existingTodos.map { it.trim().lowercase() }.toSet()
                val todos = AiJsonSanitizer.parseTodoList(obj?.get("todos"))
                    .filter { it.lowercase() !in existingNormalized }
                NoteAiResult(action = action, suggestedTodos = todos)
            }
            NoteAiAction.SUGGEST_TAGS -> {
                val tags = AiJsonSanitizer.parseTagList(obj?.get("tags"))
                NoteAiResult(action = action, suggestedTags = tags)
            }
            NoteAiAction.EXTRACT_REMINDER -> {
                val rawTime = ((obj?.get("reminder_time") ?: obj?.get("reminderTime") ?: obj?.get("time")) as? String)
                    ?.trim()
                    .orEmpty()
                val reminderAt = AiJsonSanitizer.parseFutureReminderMillis(rawTime, nowMillis, zoneId)
                NoteAiResult(action = action, suggestedReminderAt = reminderAt)
            }
        }
    }

    fun parseWorkspaceQaResult(
        rawContent: String,
        validNoteIds: Set<Long>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WorkspaceQaResult {
        val cleanedText = AiJsonSanitizer.stripThinkAndFences(rawContent)
        val obj = AiJsonSanitizer.unwrapJsonObject(cleanedText)
        val actions = parseWorkspaceActions(obj?.get("actions"), validNoteIds, nowMillis, zoneId)
        val answer = ((obj?.get("answer") ?: obj?.get("result")) as? String)
            ?.trim()
            .orEmpty()
            .ifEmpty {
                if (actions.isNotEmpty()) "已准备好 ${actions.size} 项备忘录操作计划：" else cleanedText
            }
        if (answer.isBlank()) {
            throw IllegalStateException("AI 未返回有效回答，请重试")
        }
        val refs = ((obj?.get("referenced_note_ids") ?: obj?.get("referencedNoteIds")) as? List<*>)
            .orEmpty()
            .mapNotNull { (it as? Number)?.toLong() ?: (it as? String)?.trim()?.toLongOrNull() }
            .filter { it in validNoteIds }
            .distinct()
        return WorkspaceQaResult(answer = answer, referencedNoteIds = refs, actions = actions)
    }

    fun parseBatchAutoTagResult(
        rawContent: String,
        validNoteIds: Set<Long>,
    ): List<BatchTagSuggestion> {
        val cleaned = AiJsonSanitizer.stripThinkAndFences(rawContent)
        val obj = AiJsonSanitizer.unwrapJsonObject(cleaned)
            ?: throw IllegalStateException("AI 未返回可解析的标签推荐结构")
        val rawAssignments = (obj["assignments"] as? List<*>)
            ?: throw IllegalStateException("AI 响应缺少 assignments 字段")

        return rawAssignments.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val noteId = (map["note_id"] as? Number)?.toLong()
                ?: (map["noteId"] as? Number)?.toLong()
                ?: (map["note_id"] as? String)?.trim()?.toLongOrNull()
                ?: return@mapNotNull null
            if (noteId !in validNoteIds) return@mapNotNull null
            val tags = AiJsonSanitizer.parseTagList(map["tags"], maxCount = 3)
            if (tags.isEmpty()) return@mapNotNull null
            BatchTagSuggestion(noteId = noteId, tagNames = tags)
        }.distinctBy { it.noteId }
    }

    fun parseDraftFromAssistantContent(
        rawContent: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): AiMemoDraft {
        val cleaned = AiJsonSanitizer.stripThinkAndFences(rawContent)
        val obj = AiJsonSanitizer.unwrapJsonObject(cleaned)
            ?: throw IllegalStateException("AI 未返回可解析的 JSON 结构")

        val title = (obj["title"] as? String)?.trim().orEmpty().take(AiJsonSanitizer.MAX_TITLE_LENGTH)
        val body = (obj["body"] as? String)?.trim().orEmpty()
        val todos = AiJsonSanitizer.parseTodoList(obj["todos"])
        val tags = AiJsonSanitizer.parseTagList(obj["tags"])

        val rawReminder = ((obj["reminder_time"] ?: obj["reminderTime"]) as? String)?.trim().orEmpty()
        val reminderAt = AiJsonSanitizer.parseFutureReminderMillis(rawReminder, nowMillis, zoneId)

        if (title.isEmpty() && body.isEmpty() && todos.isEmpty()) {
            throw IllegalStateException("AI 返回内容为空，请重试")
        }

        return AiMemoDraft(
            title = title,
            body = body,
            todos = todos,
            tagNames = tags,
            reminderAt = reminderAt,
        )
    }

    fun parseVisionMemoDraft(
        rawContent: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): AiMemoDraft {
        val cleaned = AiJsonSanitizer.stripThinkAndFences(rawContent).trim()
        if (cleaned.isEmpty()) {
            throw IllegalStateException("AI 识图未返回内容，请重试")
        }
        val parsed = runCatching { parseDraftFromAssistantContent(cleaned, nowMillis, zoneId) }.getOrNull()
        if (parsed != null) return parsed

        // 兜底：若视觉模型返回纯文本/Markdown 而非 JSON，自动切分首行作标题并保留全文为正文
        val lines = cleaned.lines().map { it.trimEnd() }
        val firstNonBlank = lines.firstOrNull { it.isNotBlank() }.orEmpty()
            .removePrefix("#").trim()
            .take(AiJsonSanitizer.MAX_TITLE_LENGTH)
        return AiMemoDraft(
            title = firstNonBlank.ifEmpty { "识图笔记" },
            body = cleaned,
        )
    }

    private fun parseWorkspaceActions(
        rawArray: Any?,
        validNoteIds: Set<Long>,
        nowMillis: Long,
        zoneId: ZoneId,
    ): List<WorkspaceAiAction> {
        val items = rawArray as? List<*> ?: return emptyList()
        return items.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val rawType = (map["type"] as? String)?.trim()?.uppercase().orEmpty()
            val actionType = WorkspaceAiActionType.entries.firstOrNull { it.name == rawType }
                ?: return@mapNotNull null
            val rawNoteId = (map["note_id"] as? Number)?.toLong()
                ?: (map["noteId"] as? Number)?.toLong()
                ?: (map["note_id"] as? String)?.trim()?.toLongOrNull()
                ?: (map["noteId"] as? String)?.trim()?.toLongOrNull()
            val noteId = rawNoteId?.takeIf { it in validNoteIds }

            if (actionType != WorkspaceAiActionType.CREATE_NOTE && actionType != WorkspaceAiActionType.MERGE_NOTES) {
                if (noteId == null) return@mapNotNull null
            }

            val title = (map["title"] as? String)?.trim().orEmpty().take(AiJsonSanitizer.MAX_TITLE_LENGTH)
            val body = (map["body"] as? String)?.trim().orEmpty()
            val todos = AiJsonSanitizer.parseTodoList(map["todos"])
            val rawTags = map["tags"]
            val tags = AiJsonSanitizer.parseTagList(rawTags, maxCount = 5)
            val replaceTagsValid = rawTags is List<*> && (rawTags.isEmpty() || tags.isNotEmpty())
            val todoText = ((map["todo_text"] ?: map["todoText"]) as? String)?.trim().orEmpty()
            val newTodoText = ((map["new_todo_text"] ?: map["newTodoText"]) as? String)?.trim().orEmpty()
            val parsedTodoDone = parseBooleanOrNull(map["done"])
                ?: parseBooleanOrNull(map["todoDone"])
                ?: parseBooleanOrNull(map["value"])
            val todoDoneSpecified = parsedTodoDone != null
            val todoDone = parsedTodoDone ?: true
            val clearTitle = parseBooleanOrNull(map["clear_title"])
                ?: parseBooleanOrNull(map["clearTitle"])
                ?: false
            val clearBody = parseBooleanOrNull(map["clear_body"])
                ?: parseBooleanOrNull(map["clearBody"])
                ?: false
            val pinnedOpt = parseBooleanOrNull(map["pinned"])
            val archivedOpt = parseBooleanOrNull(map["archived"])
            val findText = ((map["find_text"] ?: map["findText"]) as? String).orEmpty()
            val replaceText = ((map["replace_text"] ?: map["replaceText"]) as? String).orEmpty()
            val replaceAll = parseBooleanOrNull(map["replace_all"])
                ?: parseBooleanOrNull(map["replaceAll"])
                ?: false

            val rawSources = ((map["source_note_ids"] ?: map["sourceNoteIds"]) as? List<*>)
                .orEmpty()
                .mapNotNull { (it as? Number)?.toLong() ?: (it as? String)?.trim()?.toLongOrNull() }
                .filter { it in validNoteIds }
            val sourceNoteIds = buildList {
                addAll(rawSources)
                if (noteId != null && noteId !in this) add(noteId)
            }.distinct()

            val parsedFlagValue = when (actionType) {
                WorkspaceAiActionType.DELETE_TODO -> parseBooleanOrNull(map["completed_only"])
                    ?: parseBooleanOrNull(map["completedOnly"])
                    ?: parseBooleanOrNull(map["value"])
                WorkspaceAiActionType.MERGE_NOTES -> parseBooleanOrNull(map["archive_sources"])
                    ?: parseBooleanOrNull(map["archiveSources"])
                    ?: parseBooleanOrNull(map["value"])
                WorkspaceAiActionType.SET_ALL_TODOS_DONE -> parseBooleanOrNull(map["done"])
                    ?: parseBooleanOrNull(map["todoDone"])
                    ?: parseBooleanOrNull(map["value"])
                WorkspaceAiActionType.SET_PINNED -> parseBooleanOrNull(map["value"])
                    ?: parseBooleanOrNull(map["pinned"])
                WorkspaceAiActionType.SET_ARCHIVED -> parseBooleanOrNull(map["value"])
                    ?: parseBooleanOrNull(map["archived"])
                else -> parseBooleanOrNull(map["value"])
                    ?: parseBooleanOrNull(map["pinned"])
                    ?: parseBooleanOrNull(map["archived"])
            }
            val flagValueSpecified = parsedFlagValue != null
            val flagValue = when (actionType) {
                WorkspaceAiActionType.DELETE_TODO,
                WorkspaceAiActionType.MERGE_NOTES,
                -> parsedFlagValue ?: false
                else -> parsedFlagValue ?: true
            }

            val clearReminder = parseBooleanOrNull(map["clear_reminder"])
                ?: parseBooleanOrNull(map["clearReminder"])
                ?: false
            val rawReminder = ((map["reminder_time"] ?: map["reminderTime"]) as? String)?.trim().orEmpty()
            val reminderAt = if (clearReminder) null else AiJsonSanitizer.parseFutureReminderMillis(rawReminder, nowMillis, zoneId)
            val rawSummary = (map["summary"] as? String)?.trim().orEmpty()

            if (!isActionValid(
                    actionType = actionType,
                    sourceNoteIds = sourceNoteIds,
                    title = title,
                    body = body,
                    todos = todos,
                    tags = tags,
                    replaceTagsValid = replaceTagsValid,
                    todoText = todoText,
                    newTodoText = newTodoText,
                    todoDoneSpecified = todoDoneSpecified,
                    clearTitle = clearTitle,
                    clearBody = clearBody,
                    findText = findText,
                    clearReminder = clearReminder,
                    reminderAt = reminderAt,
                    flagValue = flagValue,
                    flagValueSpecified = flagValueSpecified,
                )
            ) {
                return@mapNotNull null
            }

            WorkspaceAiAction(
                type = actionType,
                noteId = noteId,
                summary = rawSummary.ifEmpty { buildFallbackSummary(actionType, noteId, title, body, todos, todoText, todoDone, flagValue, tags, sourceNoteIds, findText, replaceText, clearReminder) },
                title = title,
                body = body,
                todos = if (todos.isNotEmpty()) todos else if (actionType == WorkspaceAiActionType.ADD_TODOS && todoText.isNotEmpty()) listOf(todoText) else emptyList(),
                tags = tags,
                todoText = todoText,
                todoDone = todoDone,
                flagValue = flagValue,
                reminderAt = reminderAt,
                clearReminder = clearReminder,
                findText = findText,
                replaceText = replaceText,
                replaceAll = replaceAll,
                newTodoText = newTodoText,
                todoDoneSpecified = todoDoneSpecified,
                clearTitle = clearTitle,
                clearBody = clearBody,
                sourceNoteIds = sourceNoteIds,
                pinned = pinnedOpt,
                archived = archivedOpt,
            )
        }.take(MAX_WORKSPACE_ACTIONS)
    }

    private fun parseBooleanOrNull(raw: Any?): Boolean? = when (raw) {
        is Boolean -> raw
        is String -> when {
            raw.trim().equals("true", ignoreCase = true) -> true
            raw.trim().equals("false", ignoreCase = true) -> false
            else -> null
        }
        else -> null
    }

    private fun isActionValid(
        actionType: WorkspaceAiActionType,
        sourceNoteIds: List<Long>,
        title: String,
        body: String,
        todos: List<String>,
        tags: List<String>,
        replaceTagsValid: Boolean,
        todoText: String,
        newTodoText: String,
        todoDoneSpecified: Boolean,
        clearTitle: Boolean,
        clearBody: Boolean,
        findText: String,
        clearReminder: Boolean,
        reminderAt: Long?,
        flagValue: Boolean,
        flagValueSpecified: Boolean,
    ): Boolean = when (actionType) {
        WorkspaceAiActionType.MERGE_NOTES -> sourceNoteIds.size >= 2
        WorkspaceAiActionType.UPDATE_NOTE ->
            !(title.isEmpty() && body.isEmpty() && !clearTitle && !clearBody && todos.isEmpty() && tags.isEmpty())
        WorkspaceAiActionType.APPEND_NOTE, WorkspaceAiActionType.PREPEND_NOTE -> body.isNotEmpty()
        WorkspaceAiActionType.REPLACE_TEXT -> findText.isNotEmpty()
        WorkspaceAiActionType.SET_REMINDER -> clearReminder || reminderAt != null
        WorkspaceAiActionType.CREATE_NOTE -> !(title.isEmpty() && body.isEmpty() && todos.isEmpty())
        WorkspaceAiActionType.ADD_TODOS -> !(todos.isEmpty() && todoText.isEmpty())
        WorkspaceAiActionType.UPDATE_TODO -> !(todoText.isEmpty() || (newTodoText.isEmpty() && !todoDoneSpecified))
        WorkspaceAiActionType.TOGGLE_TODO -> todoText.isNotEmpty() && todoDoneSpecified
        WorkspaceAiActionType.DELETE_TODO -> !(todoText.isEmpty() && !flagValue)
        WorkspaceAiActionType.SET_ALL_TODOS_DONE,
        WorkspaceAiActionType.SET_PINNED,
        WorkspaceAiActionType.SET_ARCHIVED,
        -> flagValueSpecified
        WorkspaceAiActionType.ADD_TAGS, WorkspaceAiActionType.REMOVE_TAGS -> tags.isNotEmpty()
        WorkspaceAiActionType.REPLACE_TAGS -> replaceTagsValid
        else -> true
    }

    private fun buildFallbackSummary(
        actionType: WorkspaceAiActionType,
        noteId: Long?,
        title: String,
        body: String,
        todos: List<String>,
        todoText: String,
        todoDone: Boolean,
        flagValue: Boolean,
        tags: List<String>,
        sourceNoteIds: List<Long>,
        findText: String,
        replaceText: String,
        clearReminder: Boolean,
    ): String = when (actionType) {
        WorkspaceAiActionType.CREATE_NOTE -> "新建备忘录「${title.ifBlank { body.take(14) }}」"
        WorkspaceAiActionType.DUPLICATE_NOTE -> "复制备忘录 #$noteId"
        WorkspaceAiActionType.MERGE_NOTES -> "合并 ${sourceNoteIds.size} 条备忘录"
        WorkspaceAiActionType.UPDATE_NOTE -> "更新备忘录 #$noteId 标题/正文"
        WorkspaceAiActionType.APPEND_NOTE -> "向备忘录 #$noteId 末尾追加内容"
        WorkspaceAiActionType.PREPEND_NOTE -> "向备忘录 #$noteId 开头插入内容"
        WorkspaceAiActionType.REPLACE_TEXT -> if (replaceText.isEmpty()) {
            "从备忘录 #$noteId 删除文本「${findText.take(16)}」"
        } else {
            "在备忘录 #$noteId 替换「${findText.take(12)}」为「${replaceText.take(12)}」"
        }
        WorkspaceAiActionType.ADD_TODOS -> "向 #$noteId 添加 ${if (todos.isNotEmpty()) todos.size else 1} 条待办"
        WorkspaceAiActionType.UPDATE_TODO -> "修改 #$noteId 待办「${todoText.take(16)}」"
        WorkspaceAiActionType.TOGGLE_TODO -> "将 #$noteId 待办标为${if (todoDone) "已完成" else "未完成"}"
        WorkspaceAiActionType.DELETE_TODO -> if (todoText.isNotEmpty()) {
            "删除 #$noteId 待办「${todoText.take(16)}」"
        } else {
            "清理 #$noteId 已完成待办"
        }
        WorkspaceAiActionType.SET_ALL_TODOS_DONE -> "将 #$noteId 全部待办标为${if (flagValue) "已完成" else "未完成"}"
        WorkspaceAiActionType.ADD_TAGS -> "为 #$noteId 添加标签 ${tags.joinToString("、")}"
        WorkspaceAiActionType.REMOVE_TAGS -> "从 #$noteId 移除标签 ${tags.joinToString("、")}"
        WorkspaceAiActionType.REPLACE_TAGS -> if (tags.isEmpty()) {
            "清空 #$noteId 全部标签"
        } else {
            "将 #$noteId 标签替换为 ${tags.joinToString("、")}"
        }
        WorkspaceAiActionType.SET_PINNED -> "${if (flagValue) "置顶" else "取消置顶"}备忘录 #$noteId"
        WorkspaceAiActionType.SET_ARCHIVED -> "${if (flagValue) "归档" else "取消归档"}备忘录 #$noteId"
        WorkspaceAiActionType.SET_REMINDER -> if (clearReminder) "清除备忘录 #$noteId 提醒" else "为备忘录 #$noteId 设置提醒"
        WorkspaceAiActionType.MOVE_TO_TRASH -> "将备忘录 #$noteId 移入最近删除"
        WorkspaceAiActionType.RESTORE_NOTE -> "从最近删除恢复备忘录 #$noteId"
        WorkspaceAiActionType.DELETE_PERMANENTLY -> "永久彻底删除备忘录 #$noteId（不可恢复）"
    }
}
