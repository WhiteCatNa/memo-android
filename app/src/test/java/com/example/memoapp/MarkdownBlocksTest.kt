package com.example.memoapp

import com.example.memoapp.data.InlineToken
import com.example.memoapp.data.MarkdownBlock
import com.example.memoapp.data.MarkdownHeadingItem
import com.example.memoapp.data.MarkdownParser
import com.example.memoapp.data.NoteReadingStats
import com.example.memoapp.data.extractMarkdownHeadings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun extractMarkdownHeadingsParsesLevelsIgnoresCodeBlocksAndInvalidSyntax() {
        val sample = """
            # 一级总览
            普通正文
            ## 二级模块
            ```python
            # 代码块中的注释不应作为标题
            ## 同样忽略
            ```
            ### 三级细节
            #### 四级条目
            ##### 五级不支持
            #无空格不是标题
        """.trimIndent().replace("\n", "\r\n")

        val headings = extractMarkdownHeadings(sample)
        assertEquals(
            listOf(
                MarkdownHeadingItem(level = 1, text = "一级总览", lineIndex = 0),
                MarkdownHeadingItem(level = 2, text = "二级模块", lineIndex = 2),
                MarkdownHeadingItem(level = 3, text = "三级细节", lineIndex = 7),
                MarkdownHeadingItem(level = 4, text = "四级条目", lineIndex = 8),
            ),
            headings,
        )
        assertTrue(extractMarkdownHeadings("   \n  ").isEmpty())
    }

    @Test
    fun computeReadingStatsHandlesEmptyMixedLanguageTasksAndMinutesBoundary() {
        assertEquals(
            NoteReadingStats(
                charCount = 0,
                nonWhitespaceCharCount = 0,
                wordCount = 0,
                lineCount = 0,
                headingCount = 0,
                taskCount = 0,
                completedTaskCount = 0,
                estimatedReadMinutes = 0,
            ),
            MarkdownParser.computeReadingStats(""),
        )

        val body = """
            # 周报
            今天完成 Kotlin 2.0 迁移。
            - [x] 修复事务回滚
            - [ ] 补充单元测试
        """.trimIndent()
        val stats = MarkdownParser.computeReadingStats(body = body, title = "工作笔记")
        assertEquals(4, stats.lineCount)
        assertEquals(1, stats.headingCount)
        assertEquals(2, stats.taskCount)
        assertEquals(1, stats.completedTaskCount)
        assertTrue(stats.wordCount > 15)
        assertEquals(1, stats.estimatedReadMinutes)

        // 250 词 -> 1 分钟；251 词 -> 2 分钟
        val exactly250Words = List(250) { "word" }.joinToString(" ")
        assertEquals(1, MarkdownParser.computeReadingStats(exactly250Words).estimatedReadMinutes)
        val exactly251Words = List(251) { "word" }.joinToString(" ")
        assertEquals(2, MarkdownParser.computeReadingStats(exactly251Words).estimatedReadMinutes)
    }

    @Test
    fun extractMarkdownHeadingsAndReadingOutlineSkipBlankHeadingsAndProduceSequentialIndices() {
        val sample = """
            # 
            ##   
            ### ${'\u00A0'}
            # 第一节 背景
            正文内容
            ## 第二节 方案
            ### 第三节 总结
            #### 第四节 附录
        """.trimIndent()

        val headings = extractMarkdownHeadings(sample)
        assertEquals(
            listOf(
                MarkdownHeadingItem(level = 1, text = "第一节 背景", lineIndex = 3),
                MarkdownHeadingItem(level = 2, text = "第二节 方案", lineIndex = 5),
                MarkdownHeadingItem(level = 3, text = "第三节 总结", lineIndex = 6),
                MarkdownHeadingItem(level = 4, text = "第四节 附录", lineIndex = 7),
            ),
            headings,
        )

        val blocks = MarkdownParser.parseBlocks(sample).filterIsInstance<MarkdownBlock.Heading>()
        assertEquals(4, blocks.size)
        assertTrue(blocks.all { it.text.isNotBlank() })
        assertEquals(listOf(0, 1, 2, 3), headings.indices.toList())
    }

    @Test
    fun extractMarkdownHeadingsCoversH1ToH4FencedCodeAndBlankHeadingsWithSequentialIndices() {
        val sample = """
            #   
            # 一级标题
            ```bash
            # fenced shell comment
            #### fenced h4 comment
            ```
            ## 二级标题
            ###   
            ### 三级标题
            #### 四级标题
        """.trimIndent()

        val headings = extractMarkdownHeadings(sample)
        assertEquals(4, headings.size)
        assertEquals(listOf(1, 2, 3, 4), headings.map { it.level })
        assertEquals(listOf("一级标题", "二级标题", "三级标题", "四级标题"), headings.map { it.text })
        assertEquals(listOf(0, 1, 2, 3), headings.indices.toList())
    }

    @Test
    fun toggleTaskLineHandlesMixedCrlfAndLfConsistentlyWithParseBlocks() {
        val mixed = "- [ ] A\n- [ ] B\r\n- [ ] C\r\n- [ ] D\n"
        val tasks = MarkdownParser.parseBlocks(mixed).filterIsInstance<MarkdownBlock.TaskItem>()
        assertEquals(listOf(0, 1, 2, 3), tasks.map { it.lineIndex })
        assertEquals(listOf("A", "B", "C", "D"), tasks.map { it.text })

        assertEquals(
            "- [x] A\n- [ ] B\r\n- [ ] C\r\n- [ ] D\n",
            MarkdownParser.toggleTaskLine(mixed, 0),
        )
        assertEquals(
            "- [ ] A\n- [x] B\r\n- [ ] C\r\n- [ ] D\n",
            MarkdownParser.toggleTaskLine(mixed, 1),
        )
        assertEquals(
            "- [ ] A\n- [ ] B\r\n- [x] C\r\n- [ ] D\n",
            MarkdownParser.toggleTaskLine(mixed, 2),
        )
        assertEquals(
            "- [ ] A\n- [ ] B\r\n- [ ] C\r\n- [x] D\n",
            MarkdownParser.toggleTaskLine(mixed, 3),
        )
        assertEquals(mixed, MarkdownParser.toggleTaskLine(mixed, 4))
    }

    @Test
    fun parseInlineStaysLinearOnPathologicalUnclosedDelimiters() {
        val plainPathologicalInputs = listOf(
            "[".repeat(50_000),
            "[a](".repeat(10_000) + ")",
            "[a](https://:bad/".repeat(10_000) + " x)",
            "https://".repeat(10_000),
            "*x ".repeat(20_000),
        )
        val startNanos = System.nanoTime()
        plainPathologicalInputs.forEach { pathological ->
            val tokens = MarkdownParser.parseInline(pathological)
            assertTrue(tokens.all { it is InlineToken.Plain })
            assertEquals(pathological, tokens.joinToString("") { (it as InlineToken.Plain).text })
        }
        val validUrlPrefixPathological = "[a](https://example.com/".repeat(10_000) + " x)"
        val validUrlTokens = MarkdownParser.parseInline(validUrlPrefixPathological)
        assertTrue(validUrlTokens.isNotEmpty())
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
        assertTrue("parseInline 在病态输入上耗时过长: ${elapsedMs}ms", elapsedMs < 2_000L)

        // 确认前置空格乘号不会破坏后续合法单星号斜体解析
        val mixed = MarkdownParser.parseInline("公式 2 * 3 * 4，以及 *斜体*")
        assertTrue(mixed.any { it == InlineToken.Italic("斜体") })
    }

    @Test
    fun parseInlineRejectsHostlessAndMalformedHttpUrlsWhileAllowingValidHosts() {
        val invalid = MarkdownParser.parseInline(
            "参考 http:// 和 https:// 以及 https://... 与 https:///path，还有 [空](https://) 和 [错端口](https://:8080)",
        )
        assertFalse(invalid.any { it is InlineToken.Link })

        val valid = MarkdownParser.parseInline(
            "本地 http://localhost:8080/api 与 http://[::1]:8080/v1 以及 [文档](https://example.com/docs)",
        )
        val links = valid.filterIsInstance<InlineToken.Link>()
        assertEquals(
            listOf(
                InlineToken.Link("http://localhost:8080/api", "http://localhost:8080/api"),
                InlineToken.Link("http://[::1]:8080/v1", "http://[::1]:8080/v1"),
                InlineToken.Link("文档", "https://example.com/docs"),
            ),
            links,
        )
    }
}
