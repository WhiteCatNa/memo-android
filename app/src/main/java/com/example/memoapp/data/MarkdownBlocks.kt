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

data class MarkdownHeadingItem(
    val level: Int,
    val text: String,
    val lineIndex: Int,
)

data class NoteReadingStats(
    val charCount: Int,
    val nonWhitespaceCharCount: Int,
    val wordCount: Int,
    val lineCount: Int,
    val headingCount: Int,
    val taskCount: Int,
    val completedTaskCount: Int,
    val estimatedReadMinutes: Int,
)

fun extractMarkdownHeadings(raw: String): List<MarkdownHeadingItem> =
    MarkdownParser.extractMarkdownHeadings(raw)

object MarkdownParser {
    private val orderedLineRegex = Regex("^(\\d+[.、])\\s+(.*)$")
    private val taskLineRegex = Regex("^[-*]\\s+\\[([ xX])]\\s+(.*)$")
    private val rawTaskLineRegex = Regex("^(\\s*[-*]\\s+)\\[([ xX])](\\s+.*)$")
    private val bulletPrefixes = listOf("- ", "* ", "• ")
    private val trailingUrlPunctuation = setOf('.', ',', ';', ':', '!', '?', ')', '。', '，', '；', '：', '！', '？', '】', '）', '>')
    private const val READING_WORDS_PER_MINUTE = 250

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
                val headingText = trimmed.drop(headingLevel + 1).trim()
                if (headingText.isNotBlank()) {
                    blocks += MarkdownBlock.Heading(
                        level = headingLevel,
                        text = headingText,
                    )
                }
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
        var currentLine = 0
        var lineStart = 0
        var pos = 0
        var targetStart = -1
        var targetEnd = -1

        while (pos <= raw.length) {
            val isEnd = pos == raw.length
            val isCrlf = !isEnd && raw[pos] == '\r' && pos + 1 < raw.length && raw[pos + 1] == '\n'
            val isLf = !isEnd && raw[pos] == '\n'
            if (isEnd || isCrlf || isLf) {
                if (currentLine == lineIndex) {
                    targetStart = lineStart
                    targetEnd = pos
                    break
                }
                if (isEnd) break
                val nextStart = pos + if (isCrlf) 2 else 1
                currentLine++
                lineStart = nextStart
                pos = nextStart
                continue
            }
            pos++
        }

        if (targetStart < 0) return raw
        val targetLine = raw.substring(targetStart, targetEnd)
        val match = rawTaskLineRegex.matchEntire(targetLine) ?: return raw
        val nextMark = if (match.groupValues[2].equals("x", ignoreCase = true)) " " else "x"
        val replacement = "${match.groupValues[1]}[$nextMark]${match.groupValues[3]}"
        return buildString(raw.length) {
            append(raw, 0, targetStart)
            append(replacement)
            append(raw, targetEnd, raw.length)
        }
    }

    fun parseInline(text: String): List<InlineToken> {
        if (text.isEmpty()) return emptyList()
        val tokens = mutableListOf<InlineToken>()
        val plain = StringBuilder()
        var i = 0

        var nextCloseBracket = -2
        var nextCloseParen = -2
        var nextNewline = -2
        var nextInvalidUrlChar = -2
        var lastFailedBracket = -1
        var hasClosingDoubleStar = true
        var hasClosingSingleAsterisk = true
        var hasClosingDoubleTilde = true
        var hasClosingBacktick = true

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                tokens += InlineToken.Plain(plain.toString())
                plain.setLength(0)
            }
        }

        fun findNextCloseBracket(from: Int): Int {
            if (nextCloseBracket == -1) return -1
            if (nextCloseBracket == -2 || nextCloseBracket < from) {
                nextCloseBracket = text.indexOf(']', from)
            }
            return nextCloseBracket
        }

        fun findNextCloseParen(from: Int): Int {
            if (nextCloseParen == -1) return -1
            if (nextCloseParen == -2 || nextCloseParen < from) {
                nextCloseParen = text.indexOf(')', from)
            }
            return nextCloseParen
        }

        fun findNextNewline(from: Int): Int {
            if (nextNewline == -1) return -1
            if (nextNewline == -2 || nextNewline < from) {
                nextNewline = text.indexOf('\n', from)
            }
            return nextNewline
        }

        fun findNextInvalidUrlChar(from: Int): Int {
            if (nextInvalidUrlChar == -1) return -1
            if (nextInvalidUrlChar == -2 || nextInvalidUrlChar < from) {
                var k = from
                while (k < text.length && !text[k].isWhitespace() && text[k].code >= 0x21) {
                    k++
                }
                nextInvalidUrlChar = if (k < text.length) k else -1
            }
            return nextInvalidUrlChar
        }

        fun tryParseMarkdownLinkFast(startIndex: Int): Pair<InlineToken.Link, Int>? {
            val labelEnd = findNextCloseBracket(startIndex + 1)
            if (labelEnd <= startIndex + 1 || labelEnd == lastFailedBracket) return null
            if (labelEnd + 1 >= text.length || text[labelEnd + 1] != '(') {
                lastFailedBracket = labelEnd
                return null
            }
            val nl = findNextNewline(startIndex + 1)
            if (nl in (startIndex + 1) until labelEnd) {
                return null
            }
            val urlStart = labelEnd + 2
            val urlEnd = findNextCloseParen(urlStart)
            if (urlEnd <= urlStart) {
                lastFailedBracket = labelEnd
                return null
            }
            var trimmedStart = urlStart
            while (trimmedStart < urlEnd && (text[trimmedStart] == ' ' || text[trimmedStart] == '\t')) {
                trimmedStart++
            }
            if (!startsWithHttpUrl(text, trimmedStart)) {
                lastFailedBracket = labelEnd
                return null
            }
            var trimmedEnd = urlEnd
            while (trimmedEnd > trimmedStart && (text[trimmedEnd - 1] == ' ' || text[trimmedEnd - 1] == '\t')) {
                trimmedEnd--
            }
            val invalidChar = findNextInvalidUrlChar(trimmedStart)
            if (invalidChar in trimmedStart until trimmedEnd) {
                lastFailedBracket = labelEnd
                return null
            }
            if (!isSafeHttpUrlRange(text, trimmedStart, trimmedEnd)) {
                lastFailedBracket = labelEnd
                return null
            }
            val label = text.substring(startIndex + 1, labelEnd)
            val rawUrl = text.substring(trimmedStart, trimmedEnd)
            return InlineToken.Link(label = label, url = rawUrl) to (urlEnd + 1)
        }

        while (i < text.length) {
            when {
                text[i] == '[' -> {
                    val parsedLink = tryParseMarkdownLinkFast(i)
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
                    if (parsedBare != null) {
                        flushPlain()
                        tokens += InlineToken.Link(label = parsedBare.first, url = parsedBare.first)
                        i = parsedBare.second
                    } else {
                        val schemeLen = if (text.regionMatches(i, "https://", 0, 8, ignoreCase = true)) 8 else 7
                        plain.append(text, i, i + schemeLen)
                        i += schemeLen
                    }
                }
                text.startsWith("**", i) -> {
                    val end = if (hasClosingDoubleStar) text.indexOf("**", i + 2) else -1
                    if (end < 0) hasClosingDoubleStar = false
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
                    val canOpenItalic = hasClosingSingleAsterisk &&
                        i + 1 < text.length &&
                        !text[i + 1].isWhitespace()
                    val end = if (canOpenItalic) findClosingSingleAsterisk(text, i) else -1
                    if (canOpenItalic && end < 0) {
                        hasClosingSingleAsterisk = false
                    }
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
                    val end = if (hasClosingDoubleTilde) text.indexOf("~~", i + 2) else -1
                    if (end < 0) hasClosingDoubleTilde = false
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
                    val end = if (hasClosingBacktick) text.indexOf('`', i + 1) else -1
                    if (end < 0) hasClosingBacktick = false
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

    private fun startsWithHttpUrl(text: String, index: Int): Boolean =
        text.regionMatches(index, "https://", 0, 8, ignoreCase = true) ||
            text.regionMatches(index, "http://", 0, 7, ignoreCase = true)

    private fun parseBareUrl(text: String, startIndex: Int): Pair<String, Int>? {
        val schemeLen = when {
            text.regionMatches(startIndex, "https://", 0, 8, ignoreCase = true) -> 8
            text.regionMatches(startIndex, "http://", 0, 7, ignoreCase = true) -> 7
            else -> return null
        }
        val authorityStart = startIndex + schemeLen
        var authorityEnd = authorityStart
        while (authorityEnd < text.length) {
            val ch = text[authorityEnd]
            if (ch == '/' || ch == '?' || ch == '#' || ch.code !in 0x21..0x7E || ch in "\"'<>`") {
                break
            }
            authorityEnd++
        }
        val hasPathOrQuery = authorityEnd < text.length && text[authorityEnd] in "/?#"
        if (hasPathOrQuery && !isSafeHttpUrlRange(text, startIndex, authorityEnd)) {
            return null
        }
        var end = authorityEnd
        if (hasPathOrQuery) {
            while (end < text.length && text[end].code in 0x21..0x7E && text[end] !in "\"'<>`") {
                end++
            }
        }
        while (end > startIndex && text[end - 1] in trailingUrlPunctuation) {
            end--
        }
        if (!isSafeHttpUrlRange(text, startIndex, end)) {
            return null
        }
        val url = text.substring(startIndex, end)
        return url to end
    }

    private fun isSafeHttpUrlRange(text: String, start: Int, end: Int): Boolean {
        val schemeLen = when {
            end - start >= 8 && text.regionMatches(start, "https://", 0, 8, ignoreCase = true) -> 8
            end - start >= 7 && text.regionMatches(start, "http://", 0, 7, ignoreCase = true) -> 7
            else -> return false
        }
        val authorityStart = start + schemeLen
        if (authorityStart >= end) return false

        var authorityEnd = authorityStart
        while (authorityEnd < end) {
            val ch = text[authorityEnd]
            if (ch == '/' || ch == '?' || ch == '#') break
            if (ch.isWhitespace() || ch.code < 0x21) return false
            authorityEnd++
        }
        if (authorityEnd <= authorityStart) return false

        var hostStart = authorityStart
        for (k in authorityStart until authorityEnd) {
            if (text[k] == '@') {
                hostStart = k + 1
            }
        }
        if (hostStart >= authorityEnd) return false

        return if (text[hostStart] == '[') {
            validateIpv6Authority(text, hostStart, authorityEnd)
        } else {
            validateHostAndPort(text, hostStart, authorityEnd)
        }
    }

    private fun validateIpv6Authority(text: String, hostStart: Int, authorityEnd: Int): Boolean {
        var closeBracket = -1
        for (k in (hostStart + 1) until authorityEnd) {
            val ch = text[k]
            if (ch == ']') {
                closeBracket = k
                break
            }
            val isHexOrSep = ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F' || ch == ':' || ch == '.'
            if (!isHexOrSep) return false
        }
        if (closeBracket <= hostStart + 2) return false
        var hasColon = false
        for (k in (hostStart + 1) until closeBracket) {
            if (text[k] == ':') {
                hasColon = true
                break
            }
        }
        if (!hasColon) return false
        val afterBracket = closeBracket + 1
        if (afterBracket == authorityEnd) return true
        if (text[afterBracket] != ':') return false
        return isValidPort(text, afterBracket + 1, authorityEnd)
    }

    private fun validateHostAndPort(text: String, hostStart: Int, authorityEnd: Int): Boolean {
        var colon = -1
        for (k in hostStart until authorityEnd) {
            if (text[k] == ':') {
                if (colon >= 0) return false
                colon = k
            }
        }
        val hostEnd = if (colon >= 0) {
            if (!isValidPort(text, colon + 1, authorityEnd)) return false
            colon
        } else {
            authorityEnd
        }
        if (hostEnd <= hostStart) return false
        if (text[hostStart] == '.' || text[hostStart] == '-' || text[hostEnd - 1] == '.' || text[hostEnd - 1] == '-') {
            return false
        }
        var hasLetterOrDigit = false
        var prevDot = false
        for (k in hostStart until hostEnd) {
            val ch = text[k]
            when {
                ch == '.' -> {
                    if (prevDot) return false
                    prevDot = true
                }
                ch == '-' -> prevDot = false
                ch.isLetterOrDigit() -> {
                    hasLetterOrDigit = true
                    prevDot = false
                }
                else -> return false
            }
        }
        return hasLetterOrDigit
    }

    private fun isValidPort(text: String, start: Int, end: Int): Boolean {
        val len = end - start
        if (len !in 1..5) return false
        var value = 0
        for (k in start until end) {
            val ch = text[k]
            if (ch !in '0'..'9') return false
            value = value * 10 + (ch - '0')
        }
        return value in 1..65535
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

    /**
     * 提取正文中的 Markdown 标题大纲（H1~H4），自动跳过围栏代码块内部以 `#` 开头的注释行。
     */
    fun extractMarkdownHeadings(raw: String): List<MarkdownHeadingItem> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.replace("\r\n", "\n").split('\n')
        val headings = mutableListOf<MarkdownHeadingItem>()
        var inCodeBlock = false
        lines.forEachIndexed { index, line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock
                return@forEachIndexed
            }
            if (inCodeBlock) return@forEachIndexed
            val level = detectHeadingLevel(trimmed) ?: return@forEachIndexed
            val text = trimmed.drop(level + 1).trim()
            if (text.isNotBlank()) {
                headings += MarkdownHeadingItem(level = level, text = text, lineIndex = index)
            }
        }
        return headings
    }

    /**
     * 计算备忘录的中英文混排字数、字符数、标题与待办统计及预计阅读时长。
     */
    fun computeReadingStats(body: String, title: String = ""): NoteReadingStats {
        val normalizedBody = body.replace("\r\n", "\n")
        val normalizedTitle = title.trim()
        val combined = when {
            normalizedTitle.isEmpty() -> normalizedBody
            normalizedBody.isEmpty() -> normalizedTitle
            else -> "$normalizedTitle\n$normalizedBody"
        }
        val blocks = parseBlocks(normalizedBody)
        val headings = extractMarkdownHeadings(normalizedBody)
        val tasks = blocks.filterIsInstance<MarkdownBlock.TaskItem>()
        val wordCount = countWords(combined)
        val estimatedMinutes = if (wordCount == 0) {
            0
        } else {
            ((wordCount + READING_WORDS_PER_MINUTE - 1) / READING_WORDS_PER_MINUTE).coerceAtLeast(1)
        }
        return NoteReadingStats(
            charCount = combined.length,
            nonWhitespaceCharCount = combined.count { !it.isWhitespace() },
            wordCount = wordCount,
            lineCount = if (normalizedBody.isEmpty()) 0 else normalizedBody.split('\n').size,
            headingCount = headings.size,
            taskCount = tasks.size,
            completedTaskCount = tasks.count { it.checked },
            estimatedReadMinutes = estimatedMinutes,
        )
    }

    private fun countWords(text: String): Int {
        if (text.isEmpty()) return 0
        var words = 0
        var inLatinWord = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val script = Character.UnicodeScript.of(cp)
            val isCjk = script == Character.UnicodeScript.HAN ||
                script == Character.UnicodeScript.HIRAGANA ||
                script == Character.UnicodeScript.KATAKANA ||
                script == Character.UnicodeScript.HANGUL
            when {
                isCjk -> {
                    if (inLatinWord) {
                        words++
                        inLatinWord = false
                    }
                    words++
                }
                Character.isLetterOrDigit(cp) -> inLatinWord = true
                else -> if (inLatinWord) {
                    words++
                    inLatinWord = false
                }
            }
            i += Character.charCount(cp)
        }
        if (inLatinWord) words++
        return words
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
