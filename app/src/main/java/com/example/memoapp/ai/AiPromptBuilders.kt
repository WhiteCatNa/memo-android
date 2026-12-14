package com.example.memoapp.ai

import com.example.memoapp.data.MemoBackupCodec
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * DeepSeek 与多模态 Vision 请求体及提示词拼装器（纯 Kotlin，零 Android 依赖）。
 */
internal object AiPromptBuilders {
    private val promptTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private const val MAX_CHAT_HISTORY_TURNS = 8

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
        val cleanedTags = AiJsonSanitizer.normalizeTagList(existingTagNames, limit = 30)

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
        val availableTags = AiJsonSanitizer.normalizeTagList(allTagNames, limit = 30)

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
            AiContextBudgeter.formatWorkspaceContext(
                notes = notesContext,
                queryHint = cleanQuestion,
                zoneId = zoneId,
                focusedNoteIds = focusedNoteIds,
                nowMillis = nowMillis,
            )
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
            AiContextBudgeter.formatWorkspaceContext(
                notes = notesContext,
                queryHint = cleanQuestion,
                zoneId = zoneId,
                focusedNoteIds = focusedNoteIds,
                nowMillis = nowMillis,
            )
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

    fun buildDailyBriefRequestBody(
        notesContext: List<WorkspaceNoteContext>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        require(notesContext.isNotEmpty()) { "当前没有可生成简报的在册备忘录" }
        val timeContext = formatTimeContext(nowMillis, zoneId)
        val contextText = AiContextBudgeter.formatWorkspaceContext(
            notes = notesContext,
            queryHint = "",
            zoneId = zoneId,
            nowMillis = nowMillis,
            prioritizeTodoAndReminder = true,
        )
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
        val availableTags = AiJsonSanitizer.normalizeTagList(allTagNames, limit = 30)
        val contextText = AiContextBudgeter.formatWorkspaceContext(
            notes = notesContext,
            queryHint = "",
            zoneId = zoneId,
            nowMillis = nowMillis,
        )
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
        val availableTags = AiJsonSanitizer.normalizeTagList(allTagNames, limit = 30)
        val snippetText = AiContextBudgeter.formatBatchAutoTagContext(notesContext)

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

    private fun toHistoryPairs(history: List<WorkspaceChatMessage>): List<Pair<String, String>> =
        history.takeLast(MAX_CHAT_HISTORY_TURNS)
            .mapNotNull { msg ->
                val role = if (msg.role == "user") "user" else if (msg.role == "assistant") "assistant" else return@mapNotNull null
                val content = msg.content.trim().take(800)
                if (content.isEmpty()) null else role to content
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
}
