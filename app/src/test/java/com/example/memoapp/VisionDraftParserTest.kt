package com.example.memoapp

import com.example.memoapp.ai.DeepSeekPromptAndParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionDraftParserTest {

    @Test
    fun parsesStructuredJsonVisionOutputIntoDraft() {
        val raw = """
            ```json
            {
              "title": "工地材料清单",
              "body": "水泥 20 吨\n钢筋 8 吨",
              "todos": ["联系供应商确认明天早上送货", "核对磅单"],
              "tags": ["工作", "采购"]
            }
            ```
        """.trimIndent()
        val draft = DeepSeekPromptAndParser.parseVisionMemoDraft(raw, nowMillis = 1_796_929_000_000L)
        assertEquals("工地材料清单", draft.title)
        assertTrue(draft.body.contains("水泥 20 吨"))
        assertEquals(2, draft.todos.size)
        assertEquals(listOf("工作", "采购"), draft.tagNames)
    }

    @Test
    fun fallsBackToCleanDraftWhenVisionReturnsPlainMarkdownText() {
        val raw = """
            # 水电交底会议纪要
            - 主管线走北侧电缆沟
            - 周五前完成复测签字
        """.trimIndent()
        val draft = DeepSeekPromptAndParser.parseVisionMemoDraft(raw, nowMillis = 1_796_929_000_000L)
        assertEquals("水电交底会议纪要", draft.title)
        assertTrue(draft.body.contains("周五前完成复测签字"))
    }
}
