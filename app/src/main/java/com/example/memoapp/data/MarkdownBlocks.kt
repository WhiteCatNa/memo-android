package com.example.memoapp.data

/**
 * 轻量级纯 Kotlin Markdown 块级与行内语法解析器，
 * 用于在备忘录浏览模式下呈现清晰的标题、引用、清单、代码块与行内强调效果。
 */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class TaskItem(val checked: Boolean, val text: String, val lineIndex: Int = -1) : MarkdownBlock
    data class BulletItem(val text: String) : MarkdownBlock
    data class OrderedItem(val number: String, val text: String) : MarkdownBlock
    data class CodeBlock(val code: String, val language: String = "") : MarkdownBlock
    data object Divider : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

sealed interface InlineToken {
    data class Plain(val text: String) : InlineToken
    data class Bold(val text: String) : InlineToken
    data class Italic(val text: String) : InlineToken
    data class Code(val text: String) : InlineToken
    data class Strike(val text: String) : InlineToken
    data class Link(val label: String, val url: String) : InlineToken
}

object MarkdownParser {
    private val orderedLineRegex = Regex("^(\\d+[.、])\\s+(.*)$")
    private val taskLineRegex = Regex("^[-*]\\s+\\[([ xX])]\\s+(.*)$")
    private val rawTaskLineRegex = Regex("^(\\s*[-*]\\s+)\\[([ xX])](\\s+.*)$")
    private val bulletPrefixes = listOf("- ", "* ", "• ")
    private val trailingUrlPunctuation = setOf('.', ',', ';', ':', '!', '?', ')', '。', '，', '；', '：', '！', '？', '】', '）', '>')

    fun parseBlocks(raw: String): List<MarkdownBlock> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }

            if (trimmed.startsWith("```")) {
                val language = trimmed.removePrefix("```").trim().takeWhile { !it.isWhitespace() }
                i++
                val codeLines = mutableListOf<String>()
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines += lines[i]
                    i++
                }
                if (i < lines.size) i++
                blocks += MarkdownBlock.CodeBlock(code = codeLines.joinToString("\n"), language = language)
                continue
            }

            val headingLevel = detectHeadingLevel(trimmed)
            if (headingLevel != null) {
                blocks += MarkdownBlock.Heading(
                    level = headingLevel,
                    text = trimmed.drop(headingLevel + 1).trim(),
                )
                i++
                continue
            }

            if (isHorizontalRule(trimmed)) {
                blocks += MarkdownBlock.Divider
                i++
                continue
            }

            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    val content = lines[i].trim().removePrefix(">").removePrefix(" ")
                    quoteLines += content
                    i++
                }
                blocks += MarkdownBlock.Quote(quoteLines.joinToString("\n"))
                continue
            }

            val taskMatch = taskLineRegex.matchEntire(trimmed)
            if (taskMatch != null) {
                blocks += MarkdownBlock.TaskItem(
                    checked = taskMatch.groupValues[1].equals("x", ignoreCase = true),
                    text = taskMatch.groupValues[2].trim(),
                    lineIndex = i,
                )
                i++
                continue
            }

            val bulletContent = extractBulletContent(trimmed)
            if (bulletContent != null) {
                blocks += MarkdownBlock.BulletItem(bulletContent)
                i++
                continue
            }

            val orderedMatch = orderedLineRegex.matchEntire(trimmed)
            if (orderedMatch != null) {
                blocks += MarkdownBlock.OrderedItem(
                    number = orderedMatch.groupValues[1],
                    text = orderedMatch.groupValues[2].trim(),
                )
                i++
                continue
            }

            val paragraphLines = mutableListOf<String>()
            while (i < lines.size) {
                val current = lines[i]
                val currentTrimmed = current.trim()
                if (currentTrimmed.isEmpty() || isBlockStarter(currentTrimmed)) {
                    break
                }
                paragraphLines += current
                i++
            }
            if (paragraphLines.isNotEmpty()) {
                blocks += MarkdownBlock.Paragraph(paragraphLines.joinToString("\n"))
            } else {
                blocks += MarkdownBlock.Paragraph(line)
                i++
            }
        }
        return blocks
    }

    /**
     * 在保留原始换行符、缩进与列表符号的前提下，切换指定行 Markdown 任务框的勾选状态。
     */
    fun toggleTaskLine(raw: String, lineIndex: Int): String {
        if (raw.isEmpty() || lineIndex < 0) return raw
        val lineSeparator = if ("\r\n" in raw) "\r\n" else "\n"
        val lines = raw.split(lineSeparator).toMutableList()
        if (lineIndex !in lines.indices) return raw
        val match = rawTaskLineRegex.matchEntire(lines[lineIndex]) ?: return raw
        val nextMark = if (match.groupValues[2].equals("x", ignoreCase = true)) " " else "x"
        lines[lineIndex] = "${match.groupValues[1]}[$nextMark]${match.groupValues[3]}"
        return lines.joinToString(lineSeparator)
    }

    fun parseInline(text: String): List<InlineToken> {
        if (text.isEmpty()) return emptyList()
        val tokens = mutableListOf<InlineToken>()
        val plain = StringBuilder()
        var i = 0

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                tokens += InlineToken.Plain(plain.toString())
                plain.setLength(0)
            }
        }

        while (i < text.length) {
            when {
                text[i] == '[' -> {
                    val parsedLink = tryParseMarkdownLink(text, i)
                    if (parsedLink != null) {
                        flushPlain()
                        tokens += parsedLink.first
                        i = parsedLink.second
                    } else {
                        plain.append('[')
                        i++
                    }
                }
                startsWithHttpUrl(text, i) -> {
                    val parsedBare = parseBareUrl(text, i)
                    flushPlain()
                    tokens += InlineToken.Link(label = parsedBare.first, url = parsedBare.first)
                    i = parsedBare.second
                }
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2) {
                        flushPlain()
                        tokens += InlineToken.Bold(text.substring(i + 2, end))
                        i = end + 2
                    } else {
                        plain.append("**")
                        i += 2
                    }
                }
                text[i] == '*' && !text.startsWith("**", i) -> {
                    val end = findClosingSingleAsterisk(text, i)
                    if (end > i + 1) {
                        flushPlain()
                        tokens += InlineToken.Italic(text.substring(i + 1, end))
                        i = end + 1
                    } else {
                        plain.append('*')
                        i++
                    }
                }
                text.startsWith("~~", i) -> {
                    val end = text.indexOf("~~", i + 2)
                    if (end > i + 2) {
                        flushPlain()
                        tokens += InlineToken.Strike(text.substring(i + 2, end))
                        i = end + 2
                    } else {
                        plain.append("~~")
                        i += 2
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        flushPlain()
                        tokens += InlineToken.Code(text.substring(i + 1, end))
                        i = end + 1
                    } else {
                        plain.append('`')
                        i++
                    }
                }
                else -> {
                    plain.append(text[i])
                    i++
                }
            }
        }
        flushPlain()
        return tokens
    }

    private fun tryParseMarkdownLink(text: String, startIndex: Int): Pair<InlineToken.Link, Int>? {
        val labelEnd = text.indexOf(']', startIndex + 1)
        if (labelEnd <= startIndex + 1 || labelEnd + 1 >= text.length || text[labelEnd + 1] != '(') {
            return null
        }
        val label = text.substring(startIndex + 1, labelEnd)
        if (label.contains('\n')) return null
        val urlStart = labelEnd + 2
        val urlEnd = text.indexOf(')', urlStart)
        if (urlEnd <= urlStart) return null
        val rawUrl = text.substring(urlStart, urlEnd).trim()
        if (!isSafeHttpUrl(rawUrl) || rawUrl.any { it.isWhitespace() }) {
            return null
        }
        return InlineToken.Link(label = label, url = rawUrl) to (urlEnd + 1)
    }

    private fun startsWithHttpUrl(text: String, index: Int): Boolean =
        text.regionMatches(index, "https://", 0, 8, ignoreCase = true) ||
            text.regionMatches(index, "http://", 0, 7, ignoreCase = true)

    private fun parseBareUrl(text: String, startIndex: Int): Pair<String, Int> {
        var end = startIndex
        while (end < text.length && text[end].code in 0x21..0x7E && text[end] !in "\"'<>`") {
            end++
        }
        while (end > startIndex && text[end - 1] in trailingUrlPunctuation) {
            end--
        }
        val url = text.substring(startIndex, end)
        return url to end
    }

    private fun isSafeHttpUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }

    private fun findClosingSingleAsterisk(text: String, openIndex: Int): Int {
        if (openIndex + 1 >= text.length || text[openIndex + 1].isWhitespace()) return -1
        var j = openIndex + 1
        while (j < text.length) {
            if (text[j] == '*') {
                val isDouble = j + 1 < text.length && text[j + 1] == '*'
                val prevNotSpace = !text[j - 1].isWhitespace()
                if (!isDouble && prevNotSpace) {
                    return j
                }
                if (isDouble) {
                    j += 2
                    continue
                }
            }
            j++
        }
        return -1
    }

    private fun detectHeadingLevel(trimmed: String): Int? = when {
        trimmed.startsWith("#### ") -> 4
        trimmed.startsWith("### ") -> 3
        trimmed.startsWith("## ") -> 2
        trimmed.startsWith("# ") -> 1
        else -> null
    }

    private fun isHorizontalRule(trimmed: String): Boolean {
        val compact = trimmed.replace(" ", "")
        if (compact.length < 3) return false
        val ch = compact[0]
        return (ch == '-' || ch == '*' || ch == '_') && compact.all { it == ch }
    }

    private fun extractBulletContent(trimmed: String): String? {
        for (prefix in bulletPrefixes) {
            if (trimmed.startsWith(prefix)) {
                return trimmed.removePrefix(prefix).trimStart()
            }
        }
        return null
    }

    private fun isBlockStarter(trimmed: String): Boolean =
        trimmed.startsWith("```") ||
            detectHeadingLevel(trimmed) != null ||
            isHorizontalRule(trimmed) ||
            trimmed.startsWith(">") ||
            taskLineRegex.matches(trimmed) ||
            extractBulletContent(trimmed) != null ||
            orderedLineRegex.matches(trimmed)
}
