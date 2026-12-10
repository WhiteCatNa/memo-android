package com.example.memoapp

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
import java.time.LocalDateTime
import java.time.ZoneId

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
    }

    @Test(expected = IllegalArgumentException::class)
    fun resolveEndpointUrlRejectsCleartextRemoteHost() {
        DeepSeekPromptAndParser.resolveEndpointUrl("http://example.com/v1", "/chat/completions")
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
}
