package com.example.memoapp.ai

import com.example.memoapp.data.MemoBackupCodec
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 纯 Kotlin 的 DeepSeek / 多模态 Vision 请求拼装、响应解析与 URL 规范化工具，
 * 零 Android 依赖，可在 JVM 单元测试中直接验证提示词上下文与各种返回边界情况。
 */
object DeepSeekPromptAndParser {
    private val promptTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val reminderFormatters = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-M-d H:mm"),
        DateTimeFormatter.ofPattern("yyyy-M-d'T'H:mm"),
        DateTimeFormatter.ofPattern("yyyy-M-d H:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-M-d'T'H:mm:ss"),
    )
    private val multiSpaceRegex = Regex("\\s+")
    private val reminderSuffixRegex = Regex("(?:\\.\\d+)?(?:[zZ]|[+-]\\d{2}:?\\d{2})$")

    private val thinkBlockRegex = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE)
    private val fenceStartRegex = Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE)
    private val fenceEndRegex = Regex("\\s*```$")
    private val queryTokenSplitRegex = Regex("[\\s,，。！？、；;：:]+")
    private val refIdsLineRegex = Regex("\\[\\[REF_IDS:([^\\]]*)]]")
    private val refIdsTrailingPartialRegex = Regex("\\s*\\[\\[REF_IDS:[^\\]]*$")
    private val controlTagTrailingPartialRegex = Regex("\\s*\\[\\[(?:REF_IDS|ACTIONS_JSON):[\\s\\S]*$")

    private data class ActionsBlockMatch(
        val startIndex: Int,
        val endExclusive: Int,
        val jsonArrayText: String,
    )

    fun resolveEndpointUrl(baseUrl: String, suffix: String): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        require(cleanBase.isNotEmpty()) { "接口地址不能为空" }
        val lower = cleanBase.lowercase()
        val allowed = lower.startsWith("https://") ||
            lower.startsWith("http://localhost") ||
            lower.startsWith("http://127.0.0.1")
        require(allowed) { "接口地址必须以 https:// 开头（本地调试仅允许 localhost / 127.0.0.1）" }
        val normalizedSuffix = if (suffix.startsWith("/")) suffix else "/$suffix"
        return if (cleanBase.endsWith(normalizedSuffix)) {
            cleanBase
        } else {
            cleanBase + normalizedSuffix
        }
    }

    fun buildConnectionTestRequestBody(model: String): String =
        buildChatRequestJson(
            systemPrompt = "你是一个连通性检查接口，请简短回复 OK。",
            userPrompt = "OK",
            model = model,
            temperature = 0.0,
            preferJsonObject = false,
            maxTokens = 256,
        )

    fun buildChatCompletionsRequestBody(
        transcript: String,
        existingTagNames: List<String>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val cleanTranscript = transcript.trim()
        require(cleanTranscript.isNotEmpty()) { "请先输入或录制需要整理的口述内容" }

        val timeContext = formatTimeContext(nowMillis, zoneId)
        val cleanedTags = normalizeTagList(existingTagNames, limit = 30)

        val systemPrompt = buildString {
            appendLine("你是一位精炼的中文个人备忘录整理助手。")
            appendLine(timeContext)
            if (cleanedTags.isNotEmpty()) {
                appendLine("用户已有标签（优先复用最贴切者，也可按需新建简洁标签）：${cleanedTags.joinToString("、")}")
            }
            appendLine("请将用户的语音口述内容整理为结构化 JSON，严格只输出一个 JSON 对象，不要附加任何解释或 Markdown 围栏。")
            appendLine("JSON 字段规范如下：")
            appendLine("- \"title\"：字符串，简明准确的标题，不超过 24 个字；")
            appendLine("- \"body\"：字符串，条理清晰、去口语化赘词的正文（可分段）；若内容全部为待办事项，正文可做简短摘要或留空字符串；")
            appendLine("- \"todos\"：字符串数组，提取具体可执行事项；无待办则输出 []；")
            appendLine("- \"tags\"：字符串数组，1 至 3 个简短分类标签（不要带 # 号）；无合适分类输出 []；")
            appendLine("- \"reminder_time\"：若口述明确提到需要提醒的时间点，换算为本地 24 小时制格式 \"yyyy-MM-dd HH:mm\"；若未提及或仅是过去时间则输出 null。")
        }.trim()

        return buildChatRequestJson(
            systemPrompt = systemPrompt,
            userPrompt = cleanTranscript,
            model = model,
            temperature = 0.3,
            preferJsonObject = true,
        )
    }

    fun buildNoteActionRequestBody(
        action: NoteAiAction,
        title: String,
        body: String,
        existingTodos: List<String>,
        existingNoteTags: List<String>,
        allTagNames: List<String>,
        customPrompt: String,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        val cleanTodos = existingTodos.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanInstruction = customPrompt.trim()
        if (action == NoteAiAction.CUSTOM) {
            require(cleanInstruction.isNotEmpty()) { "请输入想要执行的 AI 指令" }
        }
        require(cleanTitle.isNotEmpty() || cleanBody.isNotEmpty() || cleanTodos.isNotEmpty()) {
            "当前备忘录内容为空，请先写点内容再使用 AI"
        }

        val timeContext = formatTimeContext(nowMillis, zoneId)
        val availableTags = normalizeTagList(allTagNames, limit = 30)

        val (systemPrompt, preferJson, temperature) = when (action) {
            NoteAiAction.POLISH -> Triple(
                "你是一位中文文字编辑。请保留原意与全部关键信息，去除口语赘词、修正错别字并优化段落排版。" +
                    "只输出 JSON：{\"result\":\"润色后的完整正文\"}，不要输出额外解释。",
                true,
                0.3,
            )
            NoteAiAction.SUMMARIZE -> Triple(
                "你是一位信息提炼助手。请提炼备忘录的核心观点、关键结论与行动项，输出简洁中文要点摘要（可用简洁条目）。" +
                    "只输出 JSON：{\"result\":\"摘要文本\"}，不要输出额外解释。",
                true,
                0.2,
            )
            NoteAiAction.EXTRACT_TODOS -> Triple(
                "你是一位任务拆解助手。请从备忘录中提取尚未列出的具体可执行待办事项；若已有待办已覆盖则不要重复。" +
                    "只输出 JSON：{\"todos\":[\"待办1\",\"待办2\"]}，若无新待办则输出 {\"todos\":[]}。",
                true,
                0.2,
            )
            NoteAiAction.SUGGEST_TITLE -> Triple(
                "你是一位精炼的命名助手。请为这篇备忘录生成一个简明准确、不超过 20 个字的中文标题。" +
                    "只输出 JSON：{\"title\":\"建议标题\"}。",
                true,
                0.3,
            )
            NoteAiAction.SUGGEST_TAGS -> {
                val hint = if (availableTags.isNotEmpty()) {
                    "已有标签库：${availableTags.joinToString("、")}（优先从中选择）。"
                } else {
                    ""
                }
                Triple(
                    "你是一位分类助手。$hint 请为该备忘录推荐 1 至 3 个简短中文标签（不要带 # 号）。" +
                        "只输出 JSON：{\"tags\":[\"标签1\",\"标签2\"]}。",
                    true,
                    0.2,
                )
            }
            NoteAiAction.EXTRACT_REMINDER -> Triple(
                "$timeContext\n请识别备忘录中是否明确提到未来的日程或截止提醒时间点，换算为本地 24 小时制格式 \"yyyy-MM-dd HH:mm\"；若无明确未来时间则返回 null。" +
                    "只输出 JSON：{\"reminder_time\":\"yyyy-MM-dd HH:mm\" 或 null}。",
                true,
                0.1,
            )
            NoteAiAction.EXPAND -> Triple(
                "你是一位写作助手。请基于当前标题、提纲或正文自然扩写与续写，使其结构更完整、细节更充实且风格克制自然。" +
                    "只输出 JSON：{\"result\":\"扩写后的完整正文\"}。",
                true,
                0.5,
            )
            NoteAiAction.CUSTOM -> Triple(
                "$timeContext\n你是一位个人备忘录 AI 助手。请严格遵循用户指令处理提供的备忘录内容，并只输出最终结果。" +
                    "推荐输出 JSON：{\"result\":\"处理结果文本\"}。",
                true,
                0.3,
            )
        }

        val noteSnapshot = formatNoteSnapshot(cleanTitle, cleanBody, cleanTodos, existingNoteTags, action, cleanInstruction)

        return buildChatRequestJson(
            systemPrompt = systemPrompt,
            userPrompt = noteSnapshot,
            model = model,
            temperature = temperature,
            preferJsonObject = preferJson,
        )
    }

    fun buildStreamingNoteTextRequestBody(
        action: NoteAiAction,
        title: String,
        body: String,
        existingTodos: List<String>,
        existingNoteTags: List<String>,
        customPrompt: String,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        val cleanTodos = existingTodos.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanInstruction = customPrompt.trim()
        if (action == NoteAiAction.CUSTOM) {
            require(cleanInstruction.isNotEmpty()) { "请输入想要执行的 AI 指令" }
        }
        require(cleanTitle.isNotEmpty() || cleanBody.isNotEmpty() || cleanTodos.isNotEmpty()) {
            "当前备忘录内容为空，请先写点内容再使用 AI"
        }

        val timeContext = formatTimeContext(nowMillis, zoneId)
        val (systemPrompt, temperature) = when (action) {
            NoteAiAction.POLISH -> "你是一位中文文字编辑。请保留原意与全部关键信息，去除口语赘词、修正错别字并优化段落排版。直接输出润色后的完整正文，不要输出任何 JSON 包裹或开场白。" to 0.3
            NoteAiAction.SUMMARIZE -> "你是一位信息提炼助手。请提炼备忘录的核心观点、关键结论与行动项，直接输出简洁中文要点摘要，不要输出 JSON 包裹。" to 0.2
            NoteAiAction.EXPAND -> "你是一位写作助手。请基于当前标题、提纲或正文自然扩写与续写，使其结构更完整、细节更充实。直接输出扩写后的完整正文，不要输出 JSON 包裹。" to 0.5
            NoteAiAction.CUSTOM -> "$timeContext\n你是一位个人备忘录 AI 助手。请严格遵循用户指令处理提供的备忘录内容，直接输出最终文本结果，不要输出额外解释。" to 0.3
            else -> throw IllegalArgumentException("动作 ${action.name} 需要结构化 JSON 输出")
        }

        val noteSnapshot = formatNoteSnapshot(cleanTitle, cleanBody, cleanTodos, existingNoteTags, action, cleanInstruction)
        return buildChatRequestJson(
            systemPrompt = systemPrompt,
            userPrompt = noteSnapshot,
            model = model,
            temperature = temperature,
            preferJsonObject = false,
            stream = true,
        )
    }

    fun buildStreamingWorkspaceQaRequestBody(
        question: String,
        notesContext: List<WorkspaceNoteContext>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        history: List<WorkspaceChatMessage> = emptyList(),
        focusedNoteIds: Set<Long> = emptySet(),
    ): String {
        val cleanQuestion = question.trim()
        require(cleanQuestion.isNotEmpty()) { "请输入你想查询、对话或操作的指令" }

        val timeContext = formatTimeContext(nowMillis, zoneId)
        val contextText = if (notesContext.isEmpty()) {
            "（当前尚无任何备忘录；如用户要求创建新笔记，可直接生成 CREATE_NOTE 操作。）"
        } else {
            formatWorkspaceContext(notesContext, cleanQuestion, zoneId, focusedNoteIds)
        }
        val actionDoc = buildWorkspaceActionPromptDoc()
        val systemPrompt = buildString {
            appendLine("你是「素笺」个人备忘录的全局 AI 助手，既可以多轮对话检索全部备忘录（含在册、归档与回收站），也可以在用户明确要求时修改任意备忘录的任意内容。")
            appendLine(timeContext)
            appendLine("核心规则：")
            appendLine("1. 查询与问答严格依据下方备忘录资料，不得编造；对无操作意图的普通提问，仅给出清晰中文回答即可，不要输出 ACTIONS_JSON。")
            appendLine("2. 当用户要求创建、复制、合并、修改标题或正文、部分替换/删除特定句子、开头/结尾插入、清空正文或标题、增删改/完成待办、增删替换标签、置顶、归档、提醒、移入/恢复回收站或永久删除时，请先用自然中文简要说明拟执行的操作（若是永久删除必须明确提示不可撤销），然后在回答末尾附上结构化标记。")
            appendLine(actionDoc)
            appendLine("3. 操作标记格式（所有非 CREATE_NOTE / 非纯 source_note_ids 合并的 note_id 必须严格来自下方【备忘录资料】中的数字 ID）：")
            appendLine("[[ACTIONS_JSON:[{\"type\":\"操作类型\",\"note_id\":123,\"summary\":\"简短中文操作说明\"}]]]")
            appendLine("4. 在整段回复的最后附带引用来源数字 ID（无论是否包含操作，都要以这行收尾）：[[REF_IDS:id1,id2]]；无明确引用则输出 [[REF_IDS:]]。")
        }.trim()

        val userPrompt = buildWorkspaceUserPrompt(contextText, cleanQuestion, focusedNoteIds)

        return buildChatRequestJson(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            model = model,
            temperature = 0.25,
            preferJsonObject = false,
            stream = true,
            historyMessages = toHistoryPairs(history),
        )
    }

    fun stripLiveStreamingRefSuffix(partialText: String): String =
        stripActionsJsonBlocks(partialText)
            .replace(refIdsLineRegex, "")
            .replace(refIdsTrailingPartialRegex, "")
            .replace(controlTagTrailingPartialRegex, "")
            .trimEnd()

    fun parseStreamingWorkspaceQa(
        rawText: String,
        validNoteIds: Set<Long>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WorkspaceQaResult {
        val cleaned = stripThinkAndFences(rawText)
        val refs = refIdsLineRegex.findAll(cleaned)
            .flatMap { match ->
                match.groupValues[1]
                    .split(',')
                    .mapNotNull { it.trim().toLongOrNull() }
                    .asSequence()
            }
            .filter { it in validNoteIds }
            .distinct()
            .toList()

        val actionBlocks = extractActionsJsonBlocks(cleaned)
        val actions = actionBlocks
            .asSequence()
            .flatMap { block ->
                val rawArray = runCatching { MemoBackupCodec.parseJsonValue(block.jsonArrayText) }.getOrNull()
                parseWorkspaceActions(rawArray, validNoteIds, nowMillis, zoneId).asSequence()
            }
            .take(MAX_WORKSPACE_ACTIONS)
            .toList()

        val answer = stripActionsJsonBlocks(cleaned, actionBlocks)
            .replace(refIdsLineRegex, "")
            .trim()
            .ifEmpty {
                if (actions.isNotEmpty()) "已为你准备好以下 ${actions.size} 项备忘录操作，确认后即可生效：" else ""
            }
        if (answer.isBlank()) {
            throw IllegalStateException("AI 未返回有效回答，请重试")
        }
        return WorkspaceQaResult(answer = answer, referencedNoteIds = refs, actions = actions)
    }

    private fun stripActionsJsonBlocks(
        text: String,
        blocks: List<ActionsBlockMatch> = extractActionsJsonBlocks(text),
    ): String {
        if (blocks.isEmpty()) return text
        val sb = StringBuilder(text.length)
        var cursor = 0
        for (block in blocks) {
            if (block.startIndex > cursor) {
                sb.append(text, cursor, block.startIndex)
            }
            cursor = block.endExclusive
        }
        if (cursor < text.length) {
            sb.append(text, cursor, text.length)
        }
        return sb.toString()
    }

    private fun extractActionsJsonBlocks(text: String): List<ActionsBlockMatch> {
        val marker = "[[ACTIONS_JSON:"
        val results = mutableListOf<ActionsBlockMatch>()
        var searchFrom = 0
        while (searchFrom < text.length) {
            val tagStart = text.indexOf(marker, startIndex = searchFrom)
            if (tagStart < 0) break
            var pos = tagStart + marker.length
            while (pos < text.length && text[pos].isWhitespace()) pos++
            if (pos >= text.length || text[pos] != '[') {
                searchFrom = tagStart + marker.length
                continue
            }
            val arrayStart = pos
            var depth = 0
            var inString = false
            var escaped = false
            var arrayEnd = -1
            for (i in arrayStart until text.length) {
                val c = text[i]
                if (escaped) {
                    escaped = false
                } else if (inString) {
                    when (c) {
                        '\\' -> escaped = true
                        '"' -> inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        '[' -> depth++
                        ']' -> {
                            depth--
                            if (depth == 0) {
                                arrayEnd = i
                                break
                            }
                        }
                    }
                }
            }
            if (arrayEnd < 0) break
            var endExclusive = arrayEnd + 1
            while (endExclusive < text.length && text[endExclusive].isWhitespace()) endExclusive++
            endExclusive = when {
                text.startsWith("]]", endExclusive) -> endExclusive + 2
                endExclusive < text.length && text[endExclusive] == ']' -> endExclusive + 1
                else -> arrayEnd + 1
            }
            results += ActionsBlockMatch(
                startIndex = tagStart,
                endExclusive = endExclusive,
                jsonArrayText = text.substring(arrayStart, arrayEnd + 1),
            )
            searchFrom = endExclusive
        }
        return results
    }

    fun parseSseLine(line: String): SseDelta? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(":")) return null
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        if (payload == "[DONE]") return SseDelta(isDone = true)

        val root = runCatching { MemoBackupCodec.parseJsonValue(payload) as? Map<*, *> }.getOrNull()
            ?: return null
        val errorObj = root["error"] as? Map<*, *>
        if (errorObj != null) {
            val msg = (errorObj["message"] as? String)?.trim().orEmpty()
            throw IllegalStateException(msg.ifEmpty { "DeepSeek 流式返回错误" })
        }
        val choices = root["choices"] as? List<*> ?: return null
        val firstChoice = choices.firstOrNull() as? Map<*, *> ?: return null
        val delta = firstChoice["delta"] as? Map<*, *> ?: return null
        val contentDelta = (delta["content"] as? String).orEmpty()
        val reasoningDelta = (delta["reasoning_content"] as? String).orEmpty()
        return if (contentDelta.isEmpty() && reasoningDelta.isEmpty()) {
            null
        } else {
            SseDelta(contentDelta = contentDelta, reasoningDelta = reasoningDelta)
        }
    }

    fun parseNoteActionResult(
        action: NoteAiAction,
        rawContent: String,
        existingTodos: List<String>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): NoteAiResult {
        val cleanedText = stripThinkAndFences(rawContent)
        val obj = unwrapJsonObject(cleanedText)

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
                    .take(MAX_TITLE_LENGTH)
                if (title.isBlank()) throw IllegalStateException("AI 未能生成有效标题，请重试")
                NoteAiResult(action = action, text = title, suggestedTitle = title)
            }
            NoteAiAction.EXTRACT_TODOS -> {
                val existingNormalized = existingTodos.map { it.trim().lowercase() }.toSet()
                val todos = parseTodoList(obj?.get("todos"))
                    .filter { it.lowercase() !in existingNormalized }
                NoteAiResult(action = action, suggestedTodos = todos)
            }
            NoteAiAction.SUGGEST_TAGS -> {
                val tags = parseTagList(obj?.get("tags"))
                NoteAiResult(action = action, suggestedTags = tags)
            }
            NoteAiAction.EXTRACT_REMINDER -> {
                val rawTime = ((obj?.get("reminder_time") ?: obj?.get("reminderTime") ?: obj?.get("time")) as? String)
                    ?.trim()
                    .orEmpty()
                val reminderAt = parseFutureReminderMillis(rawTime, nowMillis, zoneId)
                NoteAiResult(action = action, suggestedReminderAt = reminderAt)
            }
        }
    }

    fun buildWorkspaceQaRequestBody(
        question: String,
        notesContext: List<WorkspaceNoteContext>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        history: List<WorkspaceChatMessage> = emptyList(),
        focusedNoteIds: Set<Long> = emptySet(),
    ): String {
        val cleanQuestion = question.trim()
        require(cleanQuestion.isNotEmpty()) { "请输入你想查询、对话或操作的指令" }

        val timeContext = formatTimeContext(nowMillis, zoneId)
        val contextText = if (notesContext.isEmpty()) {
            "（当前尚无任何备忘录；如用户要求创建新笔记，可直接生成 CREATE_NOTE 操作。）"
        } else {
            formatWorkspaceContext(notesContext, cleanQuestion, zoneId, focusedNoteIds)
        }
        val systemPrompt = buildString {
            appendLine("你是「素笺」个人备忘录的全局 AI 助手，既可以多轮对话检索全部备忘录（含在册、归档与回收站），也可以修改任意备忘录的任意内容。")
            appendLine(timeContext)
            appendLine(buildWorkspaceActionPromptDoc())
            appendLine("请严格只输出一个 JSON 对象：{\"answer\":\"完整清晰的中文回答\",\"referenced_note_ids\":[数字ID],\"actions\":[...]}；若无需改动笔记则 actions 输出 []。")
        }.trim()

        val userPrompt = buildWorkspaceUserPrompt(contextText, cleanQuestion, focusedNoteIds)

        return buildChatRequestJson(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            model = model,
            temperature = 0.2,
            preferJsonObject = true,
            historyMessages = toHistoryPairs(history),
        )
    }

    fun parseWorkspaceQaResult(
        rawContent: String,
        validNoteIds: Set<Long>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WorkspaceQaResult {
        val cleanedText = stripThinkAndFences(rawContent)
        val obj = unwrapJsonObject(cleanedText)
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

    fun buildDailyBriefRequestBody(
        notesContext: List<WorkspaceNoteContext>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        require(notesContext.isNotEmpty()) { "当前没有可生成简报的在册备忘录" }
        val timeContext = formatTimeContext(nowMillis, zoneId)
        val prioritized = notesContext.sortedWith(
            compareByDescending<WorkspaceNoteContext> { it.reminderAt != null }
                .thenByDescending { it.todos.isNotEmpty() }
                .thenByDescending { it.isPinned }
                .thenByDescending { it.updatedAt },
        )
        val contextText = formatWorkspaceContext(prioritized, "", zoneId)
        val systemPrompt = buildString {
            appendLine("你是一位高效个人效率顾问，请根据用户的备忘录与待办事项生成一份「今日行动简报」。")
            appendLine(timeContext)
            appendLine("严格只输出一个 JSON 对象：")
            appendLine("- \"title\"：如 \"今日行动简报 · MM/dd\"；")
            appendLine("- \"body\"：分重点梳理今天优先事项、近期提醒与待跟进事项；")
            appendLine("- \"todos\"：最值得今日优先处理的 3~6 条精简待办字符串；")
            appendLine("- \"tags\"：建议标签如 [\"简报\", \"计划\"]；")
            appendLine("- \"reminder_time\"：null。")
        }.trim()

        return buildChatRequestJson(
            systemPrompt = systemPrompt,
            userPrompt = contextText,
            model = model,
            temperature = 0.3,
            preferJsonObject = true,
        )
    }

    fun buildBatchSummarizeRequestBody(
        notesContext: List<WorkspaceNoteContext>,
        allTagNames: List<String>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        require(notesContext.isNotEmpty()) { "请至少选择一篇备忘录" }
        val timeContext = formatTimeContext(nowMillis, zoneId)
        val availableTags = normalizeTagList(allTagNames, limit = 30)
        val contextText = formatWorkspaceContext(notesContext, "", zoneId)
        val systemPrompt = buildString {
            appendLine("你是一位知识整理助手，请把用户选中的多篇备忘录合并总结为一篇条理清晰的新备忘录。")
            appendLine(timeContext)
            if (availableTags.isNotEmpty()) {
                appendLine("已有标签库：${availableTags.joinToString("、")}")
            }
            appendLine("严格只输出一个 JSON 对象：")
            appendLine("- \"title\"：不超过 24 字的总览标题；")
            appendLine("- \"body\"：去重合并后的结构化正文摘要；")
            appendLine("- \"todos\"：汇总抽取去重后的待办数组；")
            appendLine("- \"tags\"：1 至 3 个合适标签（不含 #）；")
            appendLine("- \"reminder_time\"：若共同指向明确未来提醒时间则输出 \"yyyy-MM-dd HH:mm\"，否则 null。")
        }.trim()

        return buildChatRequestJson(
            systemPrompt = systemPrompt,
            userPrompt = contextText,
            model = model,
            temperature = 0.3,
            preferJsonObject = true,
        )
    }

    fun buildBatchAutoTagRequestBody(
        notesContext: List<WorkspaceNoteContext>,
        allTagNames: List<String>,
        model: String,
    ): String {
        require(notesContext.isNotEmpty()) { "请至少选择一篇备忘录" }
        val availableTags = normalizeTagList(allTagNames, limit = 30)
        val snippetText = buildString {
            notesContext.take(MAX_CONTEXT_NOTES).forEach { note ->
                appendLine("[ID=${note.id}] 标题=${note.title.ifBlank { "无标题" }} | 现有标签=${note.tags.joinToString("、").ifBlank { "无" }}")
                val snippet = note.body.trim().replace("\n", " ").take(240)
                if (snippet.isNotEmpty()) appendLine("  摘要：$snippet")
                if (note.todos.isNotEmpty()) appendLine("  待办：${note.todos.take(5).joinToString("；")}")
            }
        }.trim()

        val systemPrompt = buildString {
            appendLine("你是一位批量分类助手。")
            if (availableTags.isNotEmpty()) {
                appendLine("请优先从已有标签库中选择：${availableTags.joinToString("、")}；若都不贴切也可新建简短中文标签。")
            }
            appendLine("为每篇备忘录推荐 1 至 2 个标签（不含 # 号）。严格只输出 JSON：")
            appendLine("{\"assignments\":[{\"note_id\":123,\"tags\":[\"工作\"]}]}")
        }.trim()

        return buildChatRequestJson(
            systemPrompt = systemPrompt,
            userPrompt = snippetText,
            model = model,
            temperature = 0.2,
            preferJsonObject = true,
        )
    }

    fun parseBatchAutoTagResult(
        rawContent: String,
        validNoteIds: Set<Long>,
    ): List<BatchTagSuggestion> {
        val cleaned = stripThinkAndFences(rawContent)
        val obj = unwrapJsonObject(cleaned)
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
            val tags = parseTagList(map["tags"], maxCount = 3)
            if (tags.isEmpty()) return@mapNotNull null
            BatchTagSuggestion(noteId = noteId, tagNames = tags)
        }.distinctBy { it.noteId }
    }

    fun buildVisionOcrRequestBody(
        imageBase64: String,
        mimeType: String,
        model: String,
        prompt: String,
    ): String {
        val cleanModel = model.trim().ifEmpty { AiSettings.DEFAULT_VISION_MODEL }
        val cleanPrompt = prompt.trim().ifEmpty {
            "请识别图片中的全部文字与关键信息，整理成简洁清晰的中文备忘录内容（如有日期、金额、待办请清晰列出）。"
        }
        val dataUrl = "data:$mimeType;base64,$imageBase64"

        return buildString {
            append('{')
            append("\"model\":")
            append(MemoBackupCodec.encodeJsonString(cleanModel))
            append(",\"temperature\":0.2")
            append(",\"messages\":[{\"role\":\"user\",\"content\":[")
            append("{\"type\":\"text\",\"text\":")
            append(MemoBackupCodec.encodeJsonString(cleanPrompt))
            append("},")
            append("{\"type\":\"image_url\",\"image_url\":{\"url\":")
            append(MemoBackupCodec.encodeJsonString(dataUrl))
            append("}}")
            append("]}]}")
        }
    }

    fun buildVisionMemoDraftRequestBody(
        imageBase64: String,
        mimeType: String,
        model: String,
        hint: String,
        existingTagNames: List<String>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val nowFormatted = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
            .format(promptTimeFormatter)
        val tagGuide = if (existingTagNames.isEmpty()) {
            "暂无已有标签"
        } else {
            "已有标签库：${existingTagNames.joinToString("、")}（优先从中选用）"
        }
        val cleanHint = hint.trim().ifEmpty { "提取图片文字、待办清单并总结标题" }
        val structuredPrompt = """
            请仔细识别图片内容（结合用户要求：$cleanHint），整理成结构化中文备忘录。
            当前参考时间：$nowFormatted。$tagGuide。
            请严格仅输出一个 JSON 对象，不要包含额外解释：
            {
              "title": "简短精准标题，不超过28字",
              "body": "完整清晰的中文正文要点（Markdown 列表或分段）",
              "todos": ["从图片提炼出的可执行待办，没有则[]"],
              "tags": ["1到3个最贴合标签"],
              "reminder_time": "若图中有明确未来日程时间则填 YYYY-MM-DD HH:mm，否则 null"
            }
        """.trimIndent()
        return buildVisionOcrRequestBody(
            imageBase64 = imageBase64,
            mimeType = mimeType,
            model = model,
            prompt = structuredPrompt,
        )
    }

    fun parseVisionMemoDraft(
        rawContent: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): AiMemoDraft {
        val cleaned = stripThinkAndFences(rawContent).trim()
        if (cleaned.isEmpty()) {
            throw IllegalStateException("AI 识图未返回内容，请重试")
        }
        val parsed = runCatching { parseDraftFromAssistantContent(cleaned, nowMillis, zoneId) }.getOrNull()
        if (parsed != null) return parsed

        // 兜底：若视觉模型返回纯文本/Markdown 而非 JSON，自动切分首行作标题并保留全文为正文
        val lines = cleaned.lines().map { it.trimEnd() }
        val firstNonBlank = lines.firstOrNull { it.isNotBlank() }.orEmpty()
            .removePrefix("#").trim()
            .take(MAX_TITLE_LENGTH)
        val body = cleaned
        return AiMemoDraft(
            title = firstNonBlank.ifEmpty { "识图笔记" },
            body = body,
        )
    }

    fun extractAssistantContentFromChatResponse(responseJson: String): String {
        val root = MemoBackupCodec.parseJsonValue(responseJson) as? Map<*, *>
            ?: throw IllegalStateException("DeepSeek 返回格式无效")
        val errorObj = root["error"] as? Map<*, *>
        if (errorObj != null) {
            val msg = (errorObj["message"] as? String)?.trim().orEmpty()
            throw IllegalStateException(msg.ifEmpty { "DeepSeek 接口返回错误" })
        }
        val choices = root["choices"] as? List<*>
            ?: throw IllegalStateException("DeepSeek 响应缺少 choices 字段")
        val firstChoice = choices.firstOrNull() as? Map<*, *>
            ?: throw IllegalStateException("DeepSeek 未返回候选结果")
        val message = firstChoice["message"] as? Map<*, *>
            ?: throw IllegalStateException("DeepSeek 响应缺少 message 字段")
        val content = message["content"] as? String
            ?: throw IllegalStateException("DeepSeek 返回内容为空")
        if (content.isBlank()) {
            throw IllegalStateException("DeepSeek 返回内容为空")
        }
        return content
    }

    fun parseDraftFromAssistantContent(
        rawContent: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): AiMemoDraft {
        val cleaned = stripThinkAndFences(rawContent)
        val obj = unwrapJsonObject(cleaned)
            ?: throw IllegalStateException("AI 未返回可解析的 JSON 结构")

        val title = (obj["title"] as? String)?.trim().orEmpty().take(MAX_TITLE_LENGTH)
        val body = (obj["body"] as? String)?.trim().orEmpty()
        val todos = parseTodoList(obj["todos"])
        val tags = parseTagList(obj["tags"])

        val rawReminder = ((obj["reminder_time"] ?: obj["reminderTime"]) as? String)?.trim().orEmpty()
        val reminderAt = parseFutureReminderMillis(rawReminder, nowMillis, zoneId)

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

    fun extractTranscriptionText(responseJson: String): String {
        val root = MemoBackupCodec.parseJsonValue(responseJson) as? Map<*, *>
            ?: throw IllegalStateException("语音转写接口返回格式无效")
        val errorObj = root["error"] as? Map<*, *>
        if (errorObj != null) {
            val msg = (errorObj["message"] as? String)?.trim().orEmpty()
            throw IllegalStateException(msg.ifEmpty { "语音转写接口返回错误" })
        }
        val text = (root["text"] as? String)?.trim().orEmpty()
        if (text.isEmpty()) {
            throw IllegalStateException("未识别到有效语音内容，请靠近麦克风重试")
        }
        return text
    }

    private fun formatNoteSnapshot(
        cleanTitle: String,
        cleanBody: String,
        cleanTodos: List<String>,
        existingNoteTags: List<String>,
        action: NoteAiAction,
        cleanInstruction: String,
    ): String = buildString {
        appendLine("标题：${cleanTitle.ifEmpty { "（无标题）" }}")
        appendLine("正文：${cleanBody.ifEmpty { "（无正文）" }}")
        if (cleanTodos.isNotEmpty()) {
            appendLine("已有待办：${cleanTodos.joinToString("；")}")
        }
        if (existingNoteTags.isNotEmpty()) {
            appendLine("已有标签：${existingNoteTags.joinToString("、")}")
        }
        if (action == NoteAiAction.CUSTOM) {
            appendLine()
            appendLine("用户指令：$cleanInstruction")
        }
    }.trim()

    private fun buildChatRequestJson(
        systemPrompt: String,
        userPrompt: String,
        model: String,
        temperature: Double,
        preferJsonObject: Boolean,
        maxTokens: Int? = null,
        stream: Boolean = false,
        historyMessages: List<Pair<String, String>> = emptyList(),
    ): String {
        val targetModel = model.trim().ifEmpty { AiSettings.DEFAULT_DEEPSEEK_MODEL }
        val includeJsonFormat = preferJsonObject && !stream && !targetModel.contains("reasoner", ignoreCase = true)

        return buildString {
            append('{')
            append("\"model\":")
            append(MemoBackupCodec.encodeJsonString(targetModel))
            append(",\"temperature\":")
            append(temperature)
            if (stream) {
                append(",\"stream\":true")
            }
            if (maxTokens != null) {
                append(",\"max_tokens\":")
                append(maxTokens)
            }
            if (includeJsonFormat) {
                append(",\"response_format\":{\"type\":\"json_object\"}")
            }
            append(",\"messages\":[")
            append("{\"role\":\"system\",\"content\":")
            append(MemoBackupCodec.encodeJsonString(systemPrompt))
            append('}')
            historyMessages.forEach { (role, content) ->
                append(",{\"role\":")
                append(MemoBackupCodec.encodeJsonString(role))
                append(",\"content\":")
                append(MemoBackupCodec.encodeJsonString(content))
                append('}')
            }
            append(",{\"role\":\"user\",\"content\":")
            append(MemoBackupCodec.encodeJsonString(userPrompt))
            append("}]")
            append('}')
        }
    }

    private fun toHistoryPairs(history: List<WorkspaceChatMessage>): List<Pair<String, String>> =
        history.takeLast(MAX_CHAT_HISTORY_TURNS)
            .mapNotNull { msg ->
                val role = if (msg.role == "user") "user" else if (msg.role == "assistant") "assistant" else return@mapNotNull null
                val content = msg.content.trim().take(800)
                if (content.isEmpty()) null else role to content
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

            val title = (map["title"] as? String)?.trim().orEmpty().take(MAX_TITLE_LENGTH)
            val body = (map["body"] as? String)?.trim().orEmpty()
            val todos = parseTodoList(map["todos"])
            val tags = parseTagList(map["tags"], maxCount = 5)
            val todoText = ((map["todo_text"] ?: map["todoText"]) as? String)?.trim().orEmpty()
            val newTodoText = ((map["new_todo_text"] ?: map["newTodoText"]) as? String)?.trim().orEmpty()
            val todoDoneSpecified = map.containsKey("done") || map.containsKey("todoDone")
            val todoDone = (map["done"] as? Boolean)
                ?: (map["todoDone"] as? Boolean)
                ?: (map["value"] as? Boolean)
                ?: true
            val clearTitle = (map["clear_title"] as? Boolean)
                ?: (map["clearTitle"] as? Boolean)
                ?: false
            val clearBody = (map["clear_body"] as? Boolean)
                ?: (map["clearBody"] as? Boolean)
                ?: false
            val pinnedOpt = map["pinned"] as? Boolean
            val archivedOpt = map["archived"] as? Boolean
            val findText = ((map["find_text"] ?: map["findText"]) as? String).orEmpty()
            val replaceText = ((map["replace_text"] ?: map["replaceText"]) as? String).orEmpty()
            val replaceAll = (map["replace_all"] as? Boolean)
                ?: (map["replaceAll"] as? Boolean)
                ?: false

            val rawSources = ((map["source_note_ids"] ?: map["sourceNoteIds"]) as? List<*>)
                .orEmpty()
                .mapNotNull { (it as? Number)?.toLong() ?: (it as? String)?.trim()?.toLongOrNull() }
                .filter { it in validNoteIds }
            val sourceNoteIds = buildList {
                addAll(rawSources)
                if (noteId != null && noteId !in this) add(noteId)
            }.distinct()

            val flagValue = when (actionType) {
                WorkspaceAiActionType.DELETE_TODO -> (map["completed_only"] as? Boolean)
                    ?: (map["completedOnly"] as? Boolean)
                    ?: (map["value"] as? Boolean)
                    ?: false
                WorkspaceAiActionType.MERGE_NOTES -> (map["archive_sources"] as? Boolean)
                    ?: (map["archiveSources"] as? Boolean)
                    ?: (map["value"] as? Boolean)
                    ?: false
                WorkspaceAiActionType.SET_ALL_TODOS_DONE -> (map["done"] as? Boolean)
                    ?: (map["todoDone"] as? Boolean)
                    ?: (map["value"] as? Boolean)
                    ?: true
                else -> (map["value"] as? Boolean)
                    ?: (map["pinned"] as? Boolean)
                    ?: (map["archived"] as? Boolean)
                    ?: true
            }

            val clearReminder = (map["clear_reminder"] as? Boolean)
                ?: (map["clearReminder"] as? Boolean)
                ?: false
            val rawReminder = ((map["reminder_time"] ?: map["reminderTime"]) as? String)?.trim().orEmpty()
            val reminderAt = if (clearReminder) null else parseFutureReminderMillis(rawReminder, nowMillis, zoneId)
            val rawSummary = (map["summary"] as? String)?.trim().orEmpty()

            if (actionType == WorkspaceAiActionType.MERGE_NOTES && sourceNoteIds.size < 2) {
                return@mapNotNull null
            }
            if (actionType == WorkspaceAiActionType.UPDATE_NOTE &&
                title.isEmpty() && body.isEmpty() && !clearTitle && !clearBody && todos.isEmpty() && tags.isEmpty()
            ) {
                return@mapNotNull null
            }
            if ((actionType == WorkspaceAiActionType.APPEND_NOTE || actionType == WorkspaceAiActionType.PREPEND_NOTE) && body.isEmpty()) {
                return@mapNotNull null
            }
            if (actionType == WorkspaceAiActionType.REPLACE_TEXT && findText.isEmpty()) {
                return@mapNotNull null
            }
            if (actionType == WorkspaceAiActionType.SET_REMINDER && !clearReminder && reminderAt == null) {
                return@mapNotNull null
            }
            if (actionType == WorkspaceAiActionType.CREATE_NOTE && title.isEmpty() && body.isEmpty() && todos.isEmpty()) {
                return@mapNotNull null
            }
            if (actionType == WorkspaceAiActionType.ADD_TODOS && todos.isEmpty() && todoText.isEmpty()) {
                return@mapNotNull null
            }
            if (actionType == WorkspaceAiActionType.UPDATE_TODO && (todoText.isEmpty() || (newTodoText.isEmpty() && !todoDoneSpecified))) {
                return@mapNotNull null
            }
            if (actionType == WorkspaceAiActionType.DELETE_TODO && todoText.isEmpty() && !flagValue) {
                return@mapNotNull null
            }
            if ((actionType == WorkspaceAiActionType.ADD_TAGS || actionType == WorkspaceAiActionType.REMOVE_TAGS) && tags.isEmpty()) {
                return@mapNotNull null
            }

            val fallbackSummary = when (actionType) {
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

            WorkspaceAiAction(
                type = actionType,
                noteId = noteId,
                summary = rawSummary.ifEmpty { fallbackSummary },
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

    private fun buildWorkspaceUserPrompt(
        contextText: String,
        cleanQuestion: String,
        focusedNoteIds: Set<Long>,
    ): String = buildString {
        if (focusedNoteIds.isNotEmpty()) {
            append("【用户已锁定目标笔记 ID】：")
            appendLine(focusedNoteIds.sorted().joinToString(", "))
        }
        appendLine("【备忘录资料】")
        appendLine(contextText)
        appendLine()
        appendLine("【当前用户输入】")
        append(cleanQuestion)
    }

    private fun buildWorkspaceActionPromptDoc(): String = """
        可用操作类型与字段说明：
        - CREATE_NOTE: 新建（title/body/todos/tags，可选 pinned:true/archived:true/reminder_time:"yyyy-MM-dd HH:mm"）
        - DUPLICATE_NOTE: 复制备忘录（note_id，可选新 title）
        - MERGE_NOTES: 合并多条笔记（source_note_ids:[id1,id2]，可选目标 note_id 与 title，可选 archive_sources:true）
        - UPDATE_NOTE: 修改整篇标题或正文（note_id，title/body，或 clear_title:true / clear_body:true 清空；修改局部句子优先用 REPLACE_TEXT）
        - APPEND_NOTE / PREPEND_NOTE: 在正文末尾追加或开头插入（note_id，body）
        - REPLACE_TEXT: 精准替换或删除局部文本（note_id，find_text，replace_text 设 "" 即删除，replace_all:false/true）
        - ADD_TODOS: 添加待办（note_id，todos:[...]）
        - UPDATE_TODO: 修改待办文字或状态（note_id，todo_text 原待办，new_todo_text 新文字，可选 done:true/false）
        - TOGGLE_TODO / SET_ALL_TODOS_DONE: 切换单条（todo_text，done）或全篇待办完成状态（note_id，done:true/false）
        - DELETE_TODO: 删除待办（note_id，todo_text 或 completed_only:true 清空已完成项）
        - ADD_TAGS / REMOVE_TAGS / REPLACE_TAGS: 增删或整体替换标签（note_id，tags:[...]，空数组清空全部标签）
        - SET_PINNED / SET_ARCHIVED: 置顶/归档（note_id，value:true/false）
        - SET_REMINDER: 设置或清除提醒（note_id，reminder_time:"yyyy-MM-dd HH:mm" 或 clear_reminder:true）
        - MOVE_TO_TRASH / RESTORE_NOTE / DELETE_PERMANENTLY: 移入回收站 / 从回收站恢复 / 永久删除（高危需明确提示）
    """.trimIndent()

    private fun formatWorkspaceContext(
        notes: List<WorkspaceNoteContext>,
        queryHint: String,
        zoneId: ZoneId,
        focusedNoteIds: Set<Long> = emptySet(),
    ): String {
        val queryLower = queryHint.lowercase()
        val compactQuery = queryLower.filter { !it.isWhitespace() }
        val tokens = queryLower
            .split(queryTokenSplitRegex)
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()

        val scoredNotes = notes.map { note ->
            var score = 0
            if (note.id in focusedNoteIds) score += 2_000
            val titleLower = note.title.trim().lowercase()
            if (titleLower.isNotEmpty() && titleLower in queryLower) score += 500
            score += note.tags.count { it.trim().isNotEmpty() && it.trim().lowercase() in queryLower } * 300

            val compactTitle = titleLower.filter { !it.isWhitespace() }
            if (compactTitle.length >= 2 && compactQuery.length >= 2) {
                val bigrams = (0 until compactTitle.length - 1)
                    .map { compactTitle.substring(it, it + 2) }
                    .distinct()
                val bigramHits = bigrams.count { it in compactQuery }.coerceAtMost(5)
                score += bigramHits * 80
            }

            if (tokens.isNotEmpty()) {
                val haystack = buildString {
                    append(note.title).append(' ')
                    append(note.body).append(' ')
                    append(note.todos.joinToString(" ")).append(' ')
                    append(note.tags.joinToString(" "))
                }.lowercase()
                score += tokens.count { it in haystack } * 100
            }

            val bonus = (if (note.isPinned) 10 else 0) + (if (note.todos.isNotEmpty()) 5 else 0)
            Triple(note, score, score + bonus)
        }

        val ordered = if (queryLower.isBlank() && focusedNoteIds.isEmpty()) {
            scoredNotes
        } else {
            scoredNotes.sortedWith(
                compareByDescending<Triple<WorkspaceNoteContext, Int, Int>> { it.third }
                    .thenByDescending { it.first.updatedAt },
            )
        }

        val sb = StringBuilder()
        var count = 0
        for ((note, relevanceScore, _) in ordered) {
            if (count >= MAX_CONTEXT_NOTES) break
            val highDetail = note.id in focusedNoteIds || relevanceScore >= 80 || ordered.size <= 20
            val bodyLimit = if (highDetail) 4_000 else 500
            val todoLimit = if (highDetail) 40 else 12
            val entry = buildString {
                append("---\n")
                append("ID: ").append(note.id)
                if (note.isPinned) append(" [置顶]")
                if (note.isArchived) append(" [归档]")
                if (note.isTrashed) append(" [回收站]")
                append('\n')
                append("标题: ").append(note.title.ifBlank { "无标题" }).append('\n')
                append("更新时间: ").append(
                    Instant.ofEpochMilli(note.updatedAt).atZone(zoneId).format(promptTimeFormatter),
                ).append('\n')
                if (note.tags.isNotEmpty()) {
                    append("标签: ").append(note.tags.joinToString("、")).append('\n')
                }
                if (note.reminderAt != null) {
                    append("提醒时间: ").append(
                        Instant.ofEpochMilli(note.reminderAt).atZone(zoneId).format(promptTimeFormatter),
                    ).append('\n')
                }
                val cleanBody = note.body.trim().take(bodyLimit)
                if (cleanBody.isNotEmpty()) {
                    append("正文: ").append(cleanBody).append('\n')
                }
                if (note.todos.isNotEmpty()) {
                    append("待办:\n")
                    note.todos.take(todoLimit).forEach { todo ->
                        append("  - ").append(todo).append('\n')
                    }
                }
            }
            if (sb.length + entry.length > MAX_WORKSPACE_CONTEXT_CHARS && count > 0) {
                break
            }
            sb.append(entry)
            count++
        }
        return sb.toString().trim()
    }

    private fun formatTimeContext(nowMillis: Long, zoneId: ZoneId): String {
        val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val formattedNow = nowZoned.format(promptTimeFormatter)
        val chineseWeekday = when (nowZoned.dayOfWeek) {
            DayOfWeek.MONDAY -> "星期一"
            DayOfWeek.TUESDAY -> "星期二"
            DayOfWeek.WEDNESDAY -> "星期三"
            DayOfWeek.THURSDAY -> "星期四"
            DayOfWeek.FRIDAY -> "星期五"
            DayOfWeek.SATURDAY -> "星期六"
            DayOfWeek.SUNDAY -> "星期日"
        }
        return "当前本地时间：$formattedNow（$chineseWeekday，时区 ${zoneId.id}）。"
    }

    private fun normalizeTagList(raw: List<String>, limit: Int): List<String> =
        raw.map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(limit)

    private fun parseTodoList(raw: Any?): List<String> =
        (raw as? List<*>)
            .orEmpty()
            .mapNotNull { item ->
                when (item) {
                    is String -> item.trim()
                    is Map<*, *> -> (item["text"] as? String ?: item["title"] as? String)?.trim()
                    else -> null
                }
            }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TODOS)

    private fun parseTagList(raw: Any?, maxCount: Int = MAX_TAGS): List<String> =
        (raw as? List<*>)
            .orEmpty()
            .mapNotNull { it as? String }
            .map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(maxCount)

    private fun stripThinkAndFences(rawContent: String): String =
        rawContent
            .replace(thinkBlockRegex, "")
            .trim()
            .replace(fenceStartRegex, "")
            .replace(fenceEndRegex, "")
            .trim()

    private fun unwrapJsonObject(cleanedText: String): Map<*, *>? {
        val jsonText = extractOutermostJsonObject(cleanedText) ?: return null
        return runCatching { MemoBackupCodec.parseJsonValue(jsonText) as? Map<*, *> }.getOrNull()
    }

    private fun parseFutureReminderMillis(
        rawReminder: String,
        nowMillis: Long,
        zoneId: ZoneId,
    ): Long? {
        if (rawReminder.isEmpty() || rawReminder.equals("null", ignoreCase = true)) {
            return null
        }
        val normalized = rawReminder
            .trim()
            .replace('/', '-')
            .replace(multiSpaceRegex, " ")
            .replace(reminderSuffixRegex, "")
            .trim()
        for (formatter in reminderFormatters) {
            val parsed = runCatching {
                LocalDateTime.parse(normalized, formatter)
                    .atZone(zoneId)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
            if (parsed != null) {
                return parsed.takeIf { it > nowMillis }
            }
        }
        return null
    }

    private fun extractOutermostJsonObject(text: String): String? {
        val start = text.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val ch = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return text.substring(start, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    private const val MAX_TITLE_LENGTH = 80
    private const val MAX_TODOS = 30
    private const val MAX_TAGS = 5
    private const val MAX_CONTEXT_NOTES = 80
    private const val MAX_WORKSPACE_CONTEXT_CHARS = 48_000
    private const val MAX_WORKSPACE_ACTIONS = 40
    private const val MAX_CHAT_HISTORY_TURNS = 8
}
