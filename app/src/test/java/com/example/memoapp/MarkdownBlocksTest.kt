package com.example.memoapp

import com.example.memoapp.data.InlineToken
import com.example.memoapp.data.MarkdownBlock
import com.example.memoapp.data.MarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownBlocksTest {
    @Test
    fun parseBlocksHandlesHeadingsQuotesListsCodeAndDividers() {
        val sample = """
            # 一级标题
            ## 二级标题
            #### 四级标题

            > 第一行引用
            > 第二行引用

            - [ ] 待完成任务
            - [x] 已完成任务
            - 无序列表一
            * 无序列表二
            1. 第一步
            2. 第二步

            ---

            ```kotlin
            val x = 42
            ```

            普通段落内容继续。
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(sample)
        assertEquals(MarkdownBlock.Heading(1, "一级标题"), blocks[0])
        assertEquals(MarkdownBlock.Heading(2, "二级标题"), blocks[1])
        assertEquals(MarkdownBlock.Heading(4, "四级标题"), blocks[2])
        assertEquals(MarkdownBlock.Quote("第一行引用\n第二行引用"), blocks[3])
        assertEquals(MarkdownBlock.TaskItem(checked = false, text = "待完成任务", lineIndex = 7), blocks[4])
        assertEquals(MarkdownBlock.TaskItem(checked = true, text = "已完成任务", lineIndex = 8), blocks[5])
        assertEquals(MarkdownBlock.BulletItem("无序列表一"), blocks[6])
        assertEquals(MarkdownBlock.BulletItem("无序列表二"), blocks[7])
        assertEquals(MarkdownBlock.OrderedItem("1.", "第一步"), blocks[8])
        assertEquals(MarkdownBlock.OrderedItem("2.", "第二步"), blocks[9])
        assertEquals(MarkdownBlock.Divider, blocks[10])
        assertEquals(MarkdownBlock.CodeBlock(code = "val x = 42", language = "kotlin"), blocks[11])
        assertEquals(MarkdownBlock.Paragraph("普通段落内容继续。"), blocks[12])
    }

    @Test
    fun parseInlineHandlesBoldItalicLinksCodeStrikeAndUnsafeSchemes() {
        val tokens = MarkdownParser.parseInline(
            "请查看 **重点**、*斜体*、使用 `git status`，访问 [官方文档](https://kotlinlang.org/docs) 或 https://deepseek.com/。公式 2 * 3 * 4 与 [危险](javascript:alert(1)) 不转义，并划掉 ~~旧方案~~",
        )
        assertEquals(
            listOf(
                InlineToken.Plain("请查看 "),
                InlineToken.Bold("重点"),
                InlineToken.Plain("、"),
                InlineToken.Italic("斜体"),
                InlineToken.Plain("、使用 "),
                InlineToken.Code("git status"),
                InlineToken.Plain("，访问 "),
                InlineToken.Link("官方文档", "https://kotlinlang.org/docs"),
                InlineToken.Plain(" 或 "),
                InlineToken.Link("https://deepseek.com/", "https://deepseek.com/"),
                InlineToken.Plain("。公式 2 * 3 * 4 与 [危险](javascript:alert(1)) 不转义，并划掉 "),
                InlineToken.Strike("旧方案"),
            ),
            tokens,
        )

        val unclosed = MarkdownParser.parseInline("保留未闭合 **星号 与 `反引号")
        assertTrue(unclosed.all { it is InlineToken.Plain })
        assertEquals(
            "保留未闭合 **星号 与 `反引号",
            unclosed.joinToString("") { (it as InlineToken.Plain).text },
        )
    }

    @Test
    fun toggleTaskLineFlipsCheckboxPreservingFormattingAndIgnoresInvalidLines() {
        val sample = "  - [ ] 买牛奶\r\n* [X] 提交周报\r\n普通文本"
        val afterFirst = MarkdownParser.toggleTaskLine(sample, 0)
        assertEquals("  - [x] 买牛奶\r\n* [X] 提交周报\r\n普通文本", afterFirst)

        val afterSecond = MarkdownParser.toggleTaskLine(afterFirst, 1)
        assertEquals("  - [x] 买牛奶\r\n* [ ] 提交周报\r\n普通文本", afterSecond)

        assertEquals(afterSecond, MarkdownParser.toggleTaskLine(afterSecond, 2))
        assertEquals(afterSecond, MarkdownParser.toggleTaskLine(afterSecond, -1))
        assertEquals(afterSecond, MarkdownParser.toggleTaskLine(afterSecond, 99))
    }
}
