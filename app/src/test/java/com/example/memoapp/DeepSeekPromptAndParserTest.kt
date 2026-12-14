package com.example.memoapp

import com.example.memoapp.ai.AiContextBudgeter
import com.example.memoapp.ai.AiJsonSanitizer
import com.example.memoapp.ai.DeepSeekPromptAndParser
import com.example.memoapp.ai.NoteAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceNoteContext
import com.example.memoapp.data.MemoBackupCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class DeepSeekPromptAndParserTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val nowMillis = LocalDateTime.of(2026, 11, 29, 13, 30)
        .atZone(zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun resolveEndpointUrlAppendsSuffixAndValidatesScheme() {
        assertEquals(
            "https://api.deepseek.com/chat/completions",
            DeepSeekPromptAndParser.resolveEndpointUrl("https://api.deepseek.com/", "/chat/completions"),
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            DeepSeekPromptAndParser.resolveEndpointUrl("https://api.deepseek.com/v1", "chat/completions"),
        )
        assertEquals(
            "http://127.0.0.1:8080/audio/transcriptions",
            DeepSeekPromptAndParser.resolveEndpointUrl("http://127.0.0.1:8080", "/audio/transcriptions"),
        )
        assertEquals(
            "http://localhost:11434/v1/chat/completions",
            DeepSeekPromptAndParser.resolveEndpointUrl("http://localhost:11434/v1/", "/chat/completions"),
        )
        assertEquals(
            "http://[::1]:8080/chat/completions",
            DeepSeekPromptAndParser.resolveEndpointUrl("http://[::1]:8080", "/chat/completions"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun resolveEndpointUrlRejectsCleartextRemoteHost() {
        DeepSeekPromptAndParser.resolveEndpointUrl("http://example.com/v1", "/chat/completions")
    }

    @Test
    fun resolveEndpointUrlRejectsPseudoLocalhostAndMalformedUrls() {
        val rejected = listOf(
            "http://localhost.evil.com/v1",
            "http://127.0.0.1.evil.com/v1",
            "http://localhost@evil.com/v1",
            "http://127.0.0.1@evil.com/v1",
            "http://[::1].evil.com/v1",
            "http://127.0.0.2:8080/v1",
            "https://",
            "ftp://localhost:8080/v1",
            "file:///etc/passwd",
            "https://user:pass@api.deepseek.com/v1",
            "https://api.deepseek.com\r\nX-Injected: 1",
        )
        rejected.forEach { badBaseUrl ->
            org.junit.Assert.assertThrows(
                "应拒绝非法地址: $badBaseUrl",
                IllegalArgumentException::class.java,
            ) {
                DeepSeekPromptAndParser.resolveEndpointUrl(badBaseUrl, "/chat/completions")
            }
        }
    }

    @Test
    fun buildConnectionTestAndChatRequestBodiesIncludeExpectedFields() {
        val pingJson = DeepSeekPromptAndParser.buildConnectionTestRequestBody("deepseek-chat")
        val pingMap = MemoBackupCodec.parseJsonValue(pingJson) as Map<*, *>
        assertEquals("deepseek-chat", pingMap["model"])
        assertEquals(256L, (pingMap["max_tokens"] as Number).toLong())
        assertFalse(pingMap.containsKey("response_format"))

        val chatJson = DeepSeekPromptAndParser.buildChatCompletionsRequestBody(
            transcript = "明天下午三点开产品例会，记得买咖啡豆",
            existingTagNames = listOf("工作", "生活"),
            model = "deepseek-chat",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        val chatMap = MemoBackupCodec.parseJsonValue(chatJson) as Map<*, *>
        assertEquals("deepseek-chat", chatMap["model"])
        assertTrue(chatMap.containsKey("response_format"))
        val systemMsg = ((chatMap["messages"] as List<*>)[0] as Map<*, *>)["content"] as String
        assertTrue(systemMsg.contains("2026-11-29 13:30"))
        assertTrue(systemMsg.contains("工作、生活"))

        val reasonerJson = DeepSeekPromptAndParser.buildChatCompletionsRequestBody(
            transcript = "测试推理模型请求",
            existingTagNames = emptyList(),
            model = "deepseek-reasoner",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        val reasonerMap = MemoBackupCodec.parseJsonValue(reasonerJson) as Map<*, *>
        assertFalse(reasonerMap.containsKey("response_format"))
    }

    @Test
    fun parseDraftHandlesThinkBlocksFencesTagsAndFutureReminder() {
        val rawAssistant = """
            <think>
            先整理一下用户说的事项。
            </think>
            ```json
            {
              "title": "项目周会准备",
              "body": "明天下午与产品团队同步项目进度与发布节奏。",
              "todos": ["整理本周进度PPT", "整理本周进度PPT", "顺路买咖啡豆"],
              "tags": ["#工作", "工作", "会议"],
              "reminder_time": "2026-11-30 15:00"
            }
            ```
        """.trimIndent()

        val draft = DeepSeekPromptAndParser.parseDraftFromAssistantContent(rawAssistant, nowMillis, zone)
        assertEquals("项目周会准备", draft.title)
        assertEquals("明天下午与产品团队同步项目进度与发布节奏。", draft.body)
        assertEquals(listOf("整理本周进度PPT", "顺路买咖啡豆"), draft.todos)
        assertEquals(listOf("工作", "会议"), draft.tagNames)

        val expectedReminder = LocalDateTime.of(2026, 11, 30, 15, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedReminder, draft.reminderAt)
    }

    @Test
    fun parseNoteActionsHandleAllResultShapesAndDeduplicateTodos() {
        val polished = DeepSeekPromptAndParser.parseNoteActionResult(
            action = NoteAiAction.POLISH,
            rawContent = """{"result":"整理后更清晰的正文内容。"}""",
            existingTodos = emptyList(),
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertEquals("整理后更清晰的正文内容。", polished.text)

        val extractedTodos = DeepSeekPromptAndParser.parseNoteActionResult(
            action = NoteAiAction.EXTRACT_TODOS,
            rawContent = """{"todos":["购买咖啡豆","准备PPT"," 购买咖啡豆 "]}""",
            existingTodos = listOf("购买咖啡豆"),
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertEquals(listOf("准备PPT"), extractedTodos.suggestedTodos)

        val suggestedTitle = DeepSeekPromptAndParser.parseNoteActionResult(
            action = NoteAiAction.SUGGEST_TITLE,
            rawContent = """{"title":"Q4 产品复盘"}""",
            existingTodos = emptyList(),
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertEquals("Q4 产品复盘", suggestedTitle.suggestedTitle)

        val suggestedTags = DeepSeekPromptAndParser.parseNoteActionResult(
            action = NoteAiAction.SUGGEST_TAGS,
            rawContent = """{"tags":["#工作","项目","#工作"]}""",
            existingTodos = emptyList(),
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertEquals(listOf("工作", "项目"), suggestedTags.suggestedTags)

        val futureReminder = DeepSeekPromptAndParser.parseNoteActionResult(
            action = NoteAiAction.EXTRACT_REMINDER,
            rawContent = """{"reminder_time":"2026-12-01 09:30"}""",
            existingTodos = emptyList(),
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 1, 9, 30).atZone(zone).toInstant().toEpochMilli(),
            futureReminder.suggestedReminderAt,
        )

        val pastReminder = DeepSeekPromptAndParser.parseNoteActionResult(
            action = NoteAiAction.EXTRACT_REMINDER,
            rawContent = """{"reminder_time":"2026-11-28 09:30"}""",
            existingTodos = emptyList(),
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertNull(pastReminder.suggestedReminderAt)
    }

    @Test
    fun workspaceQaAndBatchAutoTagParsersFilterInvalidIdsAndFormatVisionBody() {
        val qaRequest = DeepSeekPromptAndParser.buildWorkspaceQaRequestBody(
            question = "咖啡还剩哪些待办？",
            notesContext = listOf(
                WorkspaceNoteContext(
                    id = 10L,
                    title = "采购清单",
                    body = "买咖啡豆",
                    todos = listOf("[未完成] 下单手冲壶"),
                    tags = listOf("生活"),
                    isPinned = true,
                    reminderAt = null,
                    updatedAt = nowMillis,
                ),
            ),
            model = "deepseek-chat",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(qaRequest.contains("下单手冲壶"))

        val qaResult = DeepSeekPromptAndParser.parseWorkspaceQaResult(
            rawContent = """{"answer":"还需要下单手冲壶。","referenced_note_ids":[10,999]}""",
            validNoteIds = setOf(10L, 11L),
        )
        assertEquals("还需要下单手冲壶。", qaResult.answer)
        assertEquals(listOf(10L), qaResult.referencedNoteIds)

        val batchTags = DeepSeekPromptAndParser.parseBatchAutoTagResult(
            rawContent = """{"assignments":[{"note_id":10,"tags":["#生活","采购"]},{"note_id":999,"tags":["无效"]}]}""",
            validNoteIds = setOf(10L),
        )
        assertEquals(1, batchTags.size)
        assertEquals(listOf("生活", "采购"), batchTags.single().tagNames)

        val visionJson = DeepSeekPromptAndParser.buildVisionOcrRequestBody(
            imageBase64 = "AQID",
            mimeType = "image/jpeg",
            model = "Qwen/Qwen2.5-VL-7B-Instruct",
            prompt = "",
        )
        val visionMap = MemoBackupCodec.parseJsonValue(visionJson) as Map<*, *>
        assertEquals("Qwen/Qwen2.5-VL-7B-Instruct", visionMap["model"])
        assertTrue(visionJson.contains("data:image/jpeg;base64,AQID"))
    }

    @Test
    fun extractAssistantAndTranscriptionResponsesParseValidJson() {
        val chatResponse = """
            {
              "choices": [
                { "message": { "role": "assistant", "content": "{\"title\":\"测试\",\"body\":\"内容\",\"todos\":[],\"tags\":[],\"reminder_time\":null}" } }
              ]
            }
        """.trimIndent()
        val content = DeepSeekPromptAndParser.extractAssistantContentFromChatResponse(chatResponse)
        assertTrue(content.contains("\"title\":\"测试\""))

        val sttResponse = """{"text": "  明天上午九点提交周报  "}"""
        assertEquals("明天上午九点提交周报", DeepSeekPromptAndParser.extractTranscriptionText(sttResponse))
    }

    @Test
    fun sseLineAndStreamingWorkspaceQaParseChunksReasoningAndCitations() {
        assertNull(DeepSeekPromptAndParser.parseSseLine(": keep-alive"))
        val thinking = DeepSeekPromptAndParser.parseSseLine(
            """data: {"choices":[{"delta":{"reasoning_content":"先检索备忘录"}}]}""",
        )
        assertEquals("先检索备忘录", thinking?.reasoningDelta)
        assertEquals("", thinking?.contentDelta)

        val content = DeepSeekPromptAndParser.parseSseLine(
            """data: {"choices":[{"delta":{"content":"共有两篇相关笔记"}}]}""",
        )
        assertEquals("共有两篇相关笔记", content?.contentDelta)
        assertTrue(DeepSeekPromptAndParser.parseSseLine("data: [DONE]")?.isDone == true)

        val liveStripped = DeepSeekPromptAndParser.stripLiveStreamingRefSuffix("总结如下。\n[[REF_IDS:12,")
        assertEquals("总结如下。", liveStripped)

        val qa = DeepSeekPromptAndParser.parseStreamingWorkspaceQa(
            rawText = "已完成两项，还差买咖啡。\n[[REF_IDS:12, 999, 14]]",
            validNoteIds = setOf(12L, 14L),
        )
        assertEquals("已完成两项，还差买咖啡。", qa.answer)
        assertEquals(listOf(12L, 14L), qa.referencedNoteIds)
    }

    @Test
    fun parseFutureReminderSupportsFlexibleSlashesSingleDigitsAndTimezoneSuffixes() {
        val slashDraft = DeepSeekPromptAndParser.parseDraftFromAssistantContent(
            rawContent = """{"title":"日程","body":"准备材料","todos":[],"tags":[],"reminder_time":"2027/1/5  9:30"}""",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        val expectedMillis = LocalDateTime.of(2027, 1, 5, 9, 30)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedMillis, slashDraft.reminderAt)

        val isoDraft = DeepSeekPromptAndParser.parseDraftFromAssistantContent(
            rawContent = """{"title":"日程","body":"准备材料","todos":[],"tags":[],"reminder_time":"2027-01-05T09:30:00.000+08:00"}""",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertEquals(expectedMillis, isoDraft.reminderAt)
    }

    @Test
    fun workspaceQaPromptIncludesHistoryAndTrashedContext() {
        val body = DeepSeekPromptAndParser.buildStreamingWorkspaceQaRequestBody(
            question = "把刚才提到的回收站笔记恢复并置顶",
            notesContext = listOf(
                WorkspaceNoteContext(
                    id = 21L,
                    title = "旧版发布方案",
                    body = "下周复盘用",
                    todos = emptyList(),
                    tags = emptyList(),
                    isPinned = false,
                    reminderAt = null,
                    isTrashed = true,
                    updatedAt = nowMillis,
                ),
            ),
            model = "deepseek-chat",
            nowMillis = nowMillis,
            zoneId = zone,
            history = listOf(
                WorkspaceChatMessage(id = 1L, role = "user", content = "帮我找一下旧版发布方案"),
                WorkspaceChatMessage(id = 2L, role = "assistant", content = "在最近删除中找到了旧版发布方案", referencedNoteIds = listOf(21L)),
            ),
        )

        assertTrue(body.contains("\"role\":\"user\""))
        assertTrue(body.contains("\"role\":\"assistant\""))
        assertTrue(body.contains("帮我找一下旧版发布方案"))
        assertTrue(body.contains("旧版发布方案"))
        assertTrue(body.contains("[[ACTIONS_JSON:"))
    }

    @Test
    fun streamingWorkspaceQaHidesActionsMarkerAndParsesValidActions() {
        val partialStripped = DeepSeekPromptAndParser.stripLiveStreamingRefSuffix(
            "好的，已为你整理执行方案。\n[[REF_IDS:12]]\n[[ACTIONS_JSON:[{\"type\":\"SET_PINNED\"",
        )
        assertEquals("好的，已为你整理执行方案。", partialStripped)

        val raw = """
            好的，可以新建一条待办并恢复旧笔记。
            [[REF_IDS:12, 999]]
            [[ACTIONS_JSON:[
              {"type":"CREATE_NOTE","title":"新计划","body":"明天核对清单","todos":["发邮件"],"tags":["工作"],"summary":"新建工作计划"},
              {"type":"RESTORE_NOTE","note_id":12,"summary":"恢复笔记 #12"},
              {"type":"SET_PINNED","note_id":999,"value":true,"summary":"不存在的笔记应被过滤"},
              {"type":"SET_REMINDER","note_id":12,"reminder_time":"2027-01-05 09:30","summary":"明天提醒"},
              {"type":"ADD_TAGS","note_id":12,"tags":[],"summary":"空标签应被过滤"}
            ]]]
        """.trimIndent()

        val result = DeepSeekPromptAndParser.parseStreamingWorkspaceQa(
            rawText = raw,
            validNoteIds = setOf(12L),
            nowMillis = nowMillis,
            zoneId = zone,
        )

        assertEquals("好的，可以新建一条待办并恢复旧笔记。", result.answer)
        assertEquals(listOf(12L), result.referencedNoteIds)
        assertEquals(3, result.actions.size)
        assertEquals(WorkspaceAiActionType.CREATE_NOTE, result.actions[0].type)
        assertEquals("新计划", result.actions[0].title)
        assertEquals(listOf("发邮件"), result.actions[0].todos)
        assertEquals(WorkspaceAiActionType.RESTORE_NOTE, result.actions[1].type)
        assertEquals(12L, result.actions[1].noteId)
        assertEquals(WorkspaceAiActionType.SET_REMINDER, result.actions[2].type)
        assertEquals(
            LocalDateTime.of(2027, 1, 5, 9, 30).atZone(zone).toInstant().toEpochMilli(),
            result.actions[2].reminderAt,
        )
    }

    @Test
    fun workspacePromptPrioritizesFocusedAndChineseBigramNotesAndParsesAllExtendedActions() {
        val body = DeepSeekPromptAndParser.buildStreamingWorkspaceQaRequestBody(
            question = "帮我调整周末采购清单并合并两篇笔记",
            notesContext = listOf(
                WorkspaceNoteContext(
                    id = 1L,
                    title = "日常记录",
                    body = "随便写写",
                    todos = emptyList(),
                    tags = emptyList(),
                    isPinned = false,
                    reminderAt = null,
                    updatedAt = nowMillis,
                ),
                WorkspaceNoteContext(
                    id = 2L,
                    title = "采购计划草稿",
                    body = "周六买苹果和咖啡",
                    todos = listOf("买苹果"),
                    tags = listOf("生活"),
                    isPinned = false,
                    reminderAt = null,
                    updatedAt = nowMillis - 10_000L,
                    isArchived = true,
                ),
            ),
            model = "deepseek-chat",
            nowMillis = nowMillis,
            zoneId = zone,
            focusedNoteIds = setOf(2L),
        )

        assertTrue(body.contains("【用户已锁定目标笔记 ID】：2"))
        assertTrue(body.contains("[归档]"))
        val idxArchived = body.indexOf("ID: 2")
        val idxOther = body.indexOf("ID: 1")
        assertTrue(idxArchived in 0 until idxOther)

        val raw = """
            已生成全部调整操作。
            [[REF_IDS:1, 2]]
            [[ACTIONS_JSON:[
              {"type":"DUPLICATE_NOTE","note_id":2,"title":"采购备份"},
              {"type":"MERGE_NOTES","source_note_ids":[1,2],"title":"完整汇总","archive_sources":true},
              {"type":"PREPEND_NOTE","note_id":2,"body":"置顶通知"},
              {"type":"REPLACE_TEXT","note_id":2,"find_text":"苹果","replace_text":"草莓","replace_all":true},
              {"type":"UPDATE_NOTE","note_id":1,"clear_body":true},
              {"type":"UPDATE_TODO","note_id":2,"todo_text":"买苹果","new_todo_text":"买有机苹果","done":true},
              {"type":"DELETE_TODO","note_id":2,"completed_only":true},
              {"type":"SET_ALL_TODOS_DONE","note_id":2,"done":false},
              {"type":"REPLACE_TAGS","note_id":2,"tags":[]},
              {"type":"DELETE_PERMANENTLY","note_id":1}
            ]]]
        """.trimIndent()

        val parsed = DeepSeekPromptAndParser.parseStreamingWorkspaceQa(
            rawText = raw,
            validNoteIds = setOf(1L, 2L),
            nowMillis = nowMillis,
            zoneId = zone,
        )

        assertEquals(10, parsed.actions.size)
        assertEquals(WorkspaceAiActionType.DUPLICATE_NOTE, parsed.actions[0].type)
        assertEquals("采购备份", parsed.actions[0].title)
        assertEquals(WorkspaceAiActionType.MERGE_NOTES, parsed.actions[1].type)
        assertEquals(listOf(1L, 2L), parsed.actions[1].sourceNoteIds)
        assertTrue(parsed.actions[1].flagValue)
        assertEquals(WorkspaceAiActionType.PREPEND_NOTE, parsed.actions[2].type)
        assertEquals(WorkspaceAiActionType.REPLACE_TEXT, parsed.actions[3].type)
        assertEquals("草莓", parsed.actions[3].replaceText)
        assertTrue(parsed.actions[3].replaceAll)
        assertEquals(WorkspaceAiActionType.UPDATE_NOTE, parsed.actions[4].type)
        assertTrue(parsed.actions[4].clearBody)
        assertEquals(WorkspaceAiActionType.UPDATE_TODO, parsed.actions[5].type)
        assertEquals("买有机苹果", parsed.actions[5].newTodoText)
        assertTrue(parsed.actions[5].todoDoneSpecified)
        assertEquals(WorkspaceAiActionType.DELETE_TODO, parsed.actions[6].type)
        assertTrue(parsed.actions[6].flagValue)
        assertEquals(WorkspaceAiActionType.SET_ALL_TODOS_DONE, parsed.actions[7].type)
        assertFalse(parsed.actions[7].flagValue)
        assertEquals(WorkspaceAiActionType.REPLACE_TAGS, parsed.actions[8].type)
        assertTrue(parsed.actions[8].tags.isEmpty())
        assertEquals(WorkspaceAiActionType.DELETE_PERMANENTLY, parsed.actions[9].type)
        assertTrue(parsed.actions[9].type.isDestructive)
    }

    @Test
    fun extractAssistantContentHandlesArrayContentPartsAndNonJsonErrorsGracefully() {
        val arrayContentResp = """
            {
              "choices": [
                {
                  "message": {
                    "role": "assistant",
                    "content": [
                      {"type": "text", "text": "第一行结果"},
                      {"type": "text", "text": "第二行结果"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        assertEquals(
            "第一行结果\n第二行结果",
            DeepSeekPromptAndParser.extractAssistantContentFromChatResponse(arrayContentResp),
        )

        val err = org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            DeepSeekPromptAndParser.extractAssistantContentFromChatResponse("<html><body>502 Bad Gateway</body></html>")
        }
        assertTrue(err.message!!.contains("非 JSON"))
    }

    @Test
    fun contextBudgeterPrioritizesFocusedKeywordAndPinnedNotesUnderTightCharLimit() {
        val staleTime = nowMillis - 90 * 86_400_000L
        val notes = listOf(
            WorkspaceNoteContext(
                id = 1L,
                title = "陈旧杂记A",
                body = "无关历史流水账 ".repeat(15),
                todos = emptyList(),
                tags = emptyList(),
                isPinned = false,
                reminderAt = null,
                updatedAt = staleTime,
            ),
            WorkspaceNoteContext(
                id = 2L,
                title = "置顶关键笔记",
                body = "年度复盘要点",
                todos = emptyList(),
                tags = emptyList(),
                isPinned = true,
                reminderAt = null,
                updatedAt = nowMillis - 86_400_000L,
            ),
            WorkspaceNoteContext(
                id = 3L,
                title = "季度预算核对",
                body = "核对差旅预算与报销发票",
                todos = listOf("[未完成] 提交预算表"),
                tags = listOf("财务"),
                isPinned = false,
                reminderAt = null,
                updatedAt = nowMillis - 2 * 86_400_000L,
            ),
            WorkspaceNoteContext(
                id = 4L,
                title = "用户锁定笔记",
                body = "当前正在讨论的目标上下文",
                todos = emptyList(),
                tags = emptyList(),
                isPinned = false,
                reminderAt = null,
                updatedAt = staleTime,
            ),
            WorkspaceNoteContext(
                id = 5L,
                title = "陈旧杂记B",
                body = "另一条无关旧记录 ".repeat(15),
                todos = emptyList(),
                tags = emptyList(),
                isPinned = false,
                reminderAt = null,
                updatedAt = staleTime,
                isTrashed = true,
            ),
        )

        val formatted = AiContextBudgeter.formatWorkspaceContext(
            notes = notes,
            queryHint = "差旅预算",
            zoneId = zone,
            focusedNoteIds = setOf(4L),
            nowMillis = nowMillis,
            maxTotalChars = 350,
        )

        // 锁定笔记、关键词命中笔记与置顶笔记优先入选，剩余预算不足 MIN_ENTRY_BUDGET_CHARS(180) 时陈旧杂记被淘汰
        assertTrue(formatted.contains("ID: 4"))
        assertTrue(formatted.contains("ID: 3"))
        assertTrue(formatted.contains("ID: 2"))
        assertFalse(formatted.contains("ID: 1"))
        assertFalse(formatted.contains("ID: 5"))
        assertTrue(formatted.indexOf("ID: 4") < formatted.indexOf("ID: 3"))
        assertTrue(formatted.indexOf("ID: 3") < formatted.indexOf("ID: 2"))
    }

    @Test
    fun contextBudgeterExtractsSnippetWindowAroundLateKeywordMatch() {
        val longPrefix = "日常记录流水内容。".repeat(500)
        val notes = listOf(
            WorkspaceNoteContext(
                id = 9L,
                title = "长笔记",
                body = "${longPrefix}关键里程碑验收定在周五下午三点。",
                todos = emptyList(),
                tags = emptyList(),
                isPinned = false,
                reminderAt = null,
                updatedAt = nowMillis,
            ),
        )
        // 造出 >20 篇以使高优笔记采用 4000 字动态正文预算，并触发后段关键词窗口截取
        val padded = notes + (10L..35L).map { id ->
            WorkspaceNoteContext(
                id = id,
                title = "占位$id",
                body = "无关内容",
                todos = emptyList(),
                tags = emptyList(),
                isPinned = false,
                reminderAt = null,
                updatedAt = nowMillis - 60 * 86_400_000L,
            )
        }

        val formatted = AiContextBudgeter.formatWorkspaceContext(
            notes = padded,
            queryHint = "关键里程碑",
            zoneId = zone,
            nowMillis = nowMillis,
            maxNotes = 3,
        )
        assertTrue(formatted.contains("关键里程碑验收"))
        assertTrue(formatted.contains("…"))
        assertFalse(formatted.contains(longPrefix))
    }

    @Test
    fun aiJsonSanitizerRepairsTrailingCommasAndStripsThinkAndCodeFences() {
        val malformed = """
            {
              "title": "包含字符串内逗号, } ] 不应破坏",
              "items": [
                {"name": "a",},
                {"name": "b",},
              ],
            }
        """.trimIndent()
        val repaired = AiJsonSanitizer.repairTrailingCommas(malformed)
        val parsed = AiJsonSanitizer.parseJsonValueSafe(malformed) as? Map<*, *>
        assertEquals("包含字符串内逗号, } ] 不应破坏", parsed?.get("title"))
        assertEquals(2, (parsed?.get("items") as? List<*>)?.size)
        assertTrue(repaired.contains("包含字符串内逗号, } ] 不应破坏"))

        val wrappedWithThinkAndNestedFence = """
            <think>
            内部推理：保留代码块字符串
            </think>
            ```json
            {
              "title": "代码片段",
              "body": "示例：\n```kotlin\nval x = 1\n```",
              "todos": ["复核",],
            }
            ```
        """.trimIndent()
        val stripped = AiJsonSanitizer.stripThinkAndFences(wrappedWithThinkAndNestedFence)
        assertFalse(stripped.contains("<think>"))
        assertFalse(stripped.startsWith("```"))
        assertFalse(stripped.endsWith("```"))
        val unwrapped = AiJsonSanitizer.unwrapJsonObject(stripped)
        assertEquals("代码片段", unwrapped?.get("title"))
        assertTrue((unwrapped?.get("body") as String).contains("```kotlin"))
        assertEquals(listOf("复核"), unwrapped["todos"])
    }

    @Test
    fun contextBudgeterHandlesLengthExpandingUnicodeAndSurrogatePairsSafely() {
        val staleTime = nowMillis - 35 * 86_400_000L
        val expandingLowBudgetNote = WorkspaceNoteContext(
            id = 1L,
            title = "Unicode 扩展测试",
            body = "\u0130".repeat(450) + "abc",
            todos = emptyList(),
            tags = emptyList(),
            isPinned = false,
            reminderAt = null,
            updatedAt = staleTime,
        )
        val fillerNotes = (2L..25L).map { id ->
            WorkspaceNoteContext(
                id = id,
                title = "普通笔记$id",
                body = "常规内容",
                todos = emptyList(),
                tags = emptyList(),
                isPinned = false,
                reminderAt = null,
                updatedAt = staleTime - id * 60_000L,
            )
        }
        // queryHint="zzab" 仅命中 1 个 bigram("ab")，使 relevance=25 (<40) 且 recency=0 -> defaultBodyBudget=420
        val lowBudgetResult = AiContextBudgeter.formatWorkspaceContext(
            notes = listOf(expandingLowBudgetNote) + fillerNotes,
            queryHint = "zzab",
            zoneId = zone,
            nowMillis = nowMillis,
            maxNotes = 80,
        )
        assertTrue(lowBudgetResult.contains("abc"))

        val expandingHighBudgetNote = WorkspaceNoteContext(
            id = 99L,
            title = "长文本扩展测试",
            body = "\u0130".repeat(4100) + "targettoken",
            todos = emptyList(),
            tags = emptyList(),
            isPinned = false,
            reminderAt = null,
            updatedAt = nowMillis,
        )
        val highBudgetResult = AiContextBudgeter.formatWorkspaceContext(
            notes = listOf(expandingHighBudgetNote),
            queryHint = "targettoken",
            zoneId = zone,
            focusedNoteIds = setOf(99L),
            nowMillis = nowMillis,
        )
        assertTrue(highBudgetResult.contains("targettoken"))

        // defaultBodyBudget=420 时 hitIndex=600, rawStart=495(落入低代理), rawEnd=913(落入高代理)
        val emojiNote = WorkspaceNoteContext(
            id = 100L,
            title = "Emoji 边界测试",
            body = "\uD83D\uDE00".repeat(300) + "ab" + "\uD83D\uDE00".repeat(250),
            todos = emptyList(),
            tags = emptyList(),
            isPinned = false,
            reminderAt = null,
            updatedAt = staleTime,
        )
        val emojiResult = AiContextBudgeter.formatWorkspaceContext(
            notes = listOf(emojiNote) + fillerNotes,
            queryHint = "zzab",
            zoneId = zone,
            nowMillis = nowMillis,
            maxNotes = 3,
        )
        assertTrue(emojiResult.contains("ab"))
        assertTrue(emojiResult.contains("…"))
        for (idx in emojiResult.indices) {
            val ch = emojiResult[idx]
            if (ch.isHighSurrogate()) {
                assertTrue(
                    "不应在切片边界留下孤立高代理字符",
                    idx + 1 < emojiResult.length && emojiResult[idx + 1].isLowSurrogate(),
                )
            } else if (ch.isLowSurrogate()) {
                assertTrue(
                    "不应在切片边界留下孤立低代理字符",
                    idx > 0 && emojiResult[idx - 1].isHighSurrogate(),
                )
            }
        }
    }

    @Test
    fun parseWorkspaceActionsEnforcesStrictBooleansAndRejectsMalformedMutations() {
        val raw = """
            {
              "answer": "已完成解析校验",
              "actions": [
                {"type":"UPDATE_TODO","note_id":1,"todo_text":"买牛奶","new_todo_text":"买燕麦奶","done":null},
                {"type":"UPDATE_TODO","note_id":1,"todo_text":"买牛奶","new_todo_text":"","done":null},
                {"type":"UPDATE_TODO","note_id":1,"todo_text":"买牛奶","done":"false"},
                {"type":"SET_PINNED","note_id":1,"value":"false"},
                {"type":"SET_PINNED","note_id":1,"value":null},
                {"type":"SET_ARCHIVED","note_id":1,"archived":"FALSE"},
                {"type":"SET_ARCHIVED","note_id":1,"value":"maybe"},
                {"type":"SET_ALL_TODOS_DONE","note_id":1,"done":"false"},
                {"type":"SET_ALL_TODOS_DONE","note_id":1,"done":null},
                {"type":"TOGGLE_TODO","note_id":1,"todo_text":"买牛奶","done":"false"},
                {"type":"TOGGLE_TODO","note_id":1,"done":true},
                {"type":"TOGGLE_TODO","note_id":1,"todo_text":"   ","done":true},
                {"type":"TOGGLE_TODO","note_id":1,"todo_text":"买牛奶","done":null},
                {"type":"REPLACE_TAGS","note_id":1,"tags":"工作","summary":"替换为工作"},
                {"type":"REPLACE_TAGS","note_id":1,"summary":"缺少 tags 字段"},
                {"type":"REPLACE_TAGS","note_id":1,"tags":null,"summary":"tags 为 null"},
                {"type":"REPLACE_TAGS","note_id":1,"tags":[{"name":"工作"}],"summary":"对象数组"},
                {"type":"REPLACE_TAGS","note_id":1,"tags":["  ","#"],"summary":"全空白标签"},
                {"type":"REPLACE_TAGS","note_id":1,"tags":[]},
                {"type":"REPLACE_TAGS","note_id":1,"tags":["#工作","项目"]}
              ]
            }
        """.trimIndent()

        val result = DeepSeekPromptAndParser.parseWorkspaceQaResult(
            rawContent = raw,
            validNoteIds = setOf(1L),
            nowMillis = nowMillis,
            zoneId = zone,
        )

        assertEquals(8, result.actions.size)

        // 0: UPDATE_TODO with done:null keeps todoDoneSpecified=false instead of marking done
        assertEquals(WorkspaceAiActionType.UPDATE_TODO, result.actions[0].type)
        assertEquals("买燕麦奶", result.actions[0].newTodoText)
        assertFalse(result.actions[0].todoDoneSpecified)

        // 1: UPDATE_TODO with stringified "false" parses todoDone=false
        assertEquals(WorkspaceAiActionType.UPDATE_TODO, result.actions[1].type)
        assertTrue(result.actions[1].todoDoneSpecified)
        assertFalse(result.actions[1].todoDone)

        // 2: SET_PINNED with stringified "false" unpins instead of inverting to true
        assertEquals(WorkspaceAiActionType.SET_PINNED, result.actions[2].type)
        assertFalse(result.actions[2].flagValue)

        // 3: SET_ARCHIVED with stringified "FALSE" unarchives
        assertEquals(WorkspaceAiActionType.SET_ARCHIVED, result.actions[3].type)
        assertFalse(result.actions[3].flagValue)

        // 4: SET_ALL_TODOS_DONE with stringified "false" marks all uncompleted
        assertEquals(WorkspaceAiActionType.SET_ALL_TODOS_DONE, result.actions[4].type)
        assertFalse(result.actions[4].flagValue)

        // 5: TOGGLE_TODO with valid todo_text and stringified "false"
        assertEquals(WorkspaceAiActionType.TOGGLE_TODO, result.actions[5].type)
        assertEquals("买牛奶", result.actions[5].todoText)
        assertFalse(result.actions[5].todoDone)

        // 6: Explicit empty array REPLACE_TAGS clears all tags
        assertEquals(WorkspaceAiActionType.REPLACE_TAGS, result.actions[6].type)
        assertTrue(result.actions[6].tags.isEmpty())

        // 7: Valid non-empty array REPLACE_TAGS preserves normalized tags
        assertEquals(WorkspaceAiActionType.REPLACE_TAGS, result.actions[7].type)
        assertEquals(listOf("工作", "项目"), result.actions[7].tags)
    }

    @Test
    fun parseFutureReminderMillisConvertsIsoTimezonesAndRejectsInvalidCalendarDates() {
        val baseNow = ZonedDateTime.parse("2026-12-20T10:00:00+08:00").toInstant().toEpochMilli()

        // UTC Z (04:00Z = 12:00+08:00, 未来 2 小时)
        val utcTwoHoursLater = AiJsonSanitizer.parseFutureReminderMillis(
            rawReminder = "2026-12-20T04:00:00Z",
            nowMillis = baseNow,
            zoneId = zone,
        )
        assertEquals(Instant.parse("2026-12-20T04:00:00Z").toEpochMilli(), utcTwoHoursLater)

        // UTC Z 次日 01:00Z = 09:00+08:00，不应误解析为本地 01:00+08:00
        val utcNextMorning = AiJsonSanitizer.parseFutureReminderMillis(
            rawReminder = "2026-12-21T01:00:00Z",
            nowMillis = baseNow,
            zoneId = zone,
        )
        assertEquals(Instant.parse("2026-12-21T01:00:00Z").toEpochMilli(), utcNextMorning)

        // 小写 t/z
        val lowercaseIso = AiJsonSanitizer.parseFutureReminderMillis(
            rawReminder = "2026-12-20t04:30:00z",
            nowMillis = baseNow,
            zoneId = zone,
        )
        assertEquals(Instant.parse("2026-12-20T04:30:00Z").toEpochMilli(), lowercaseIso)

        // 负偏移 -05:00 (00:00-05:00 = 05:00Z = 13:00+08:00)
        val negativeOffset = AiJsonSanitizer.parseFutureReminderMillis(
            rawReminder = "2026-12-20T00:00:00-05:00",
            nowMillis = baseNow,
            zoneId = zone,
        )
        assertEquals(Instant.parse("2026-12-20T05:00:00Z").toEpochMilli(), negativeOffset)

        // 无冒号偏移 +0530 (11:00+0530 = 05:30Z = 13:30+08:00)
        val compactOffset = AiJsonSanitizer.parseFutureReminderMillis(
            rawReminder = "2026-12-20T11:00:00+0530",
            nowMillis = baseNow,
            zoneId = zone,
        )
        assertEquals(Instant.parse("2026-12-20T05:30:00Z").toEpochMilli(), compactOffset)

        // 过去的 UTC 时间应返回 null (01:00Z = 09:00+08:00 < 10:00+08:00)
        assertNull(
            AiJsonSanitizer.parseFutureReminderMillis(
                rawReminder = "2026-12-20T01:00:00Z",
                nowMillis = baseNow,
                zoneId = zone,
            ),
        )

        // 严格日历校验：拒绝未来年份的 2 月 30 日、平年 2 月 29 日、4 月 31 日、非法时区偏移
        assertNull(AiJsonSanitizer.parseFutureReminderMillis("2027-02-30 09:00", baseNow, zone))
        assertNull(AiJsonSanitizer.parseFutureReminderMillis("2027-02-29 09:00", baseNow, zone))
        assertNull(AiJsonSanitizer.parseFutureReminderMillis("2027-04-31 18:00", baseNow, zone))
        assertNull(AiJsonSanitizer.parseFutureReminderMillis("2027-02-30T09:00:00Z", baseNow, zone))
        assertNull(AiJsonSanitizer.parseFutureReminderMillis("2026-12-21T09:00:00+25:00", baseNow, zone))

        // 闰年 2028-02-29 正常解析
        val leapDay = AiJsonSanitizer.parseFutureReminderMillis("2028-02-29 09:00", baseNow, zone)
        assertEquals(
            LocalDateTime.of(2028, 2, 29, 9, 0).atZone(zone).toInstant().toEpochMilli(),
            leapDay,
        )
    }
}
