package com.example.memoapp.ai

/**
 * 纯 Kotlin 语音播报文本清洗器：
 * 将 Markdown 正文、代码块、链接、待办符号与列表标号转为适合系统 TTS 自然朗读的纯文本。
 */
object SpeechTextSanitizer {
    private val codeFenceRegex = Regex("```[\\s\\S]*?```")
    private val inlineCodeRegex = Regex("`([^`]+)`")
    private val markdownLinkRegex = Regex("\\[([^\\]]+)]\\(([^)]+)\\)")
    private val bareUrlRegex = Regex("https?://\\S+")
    private val boldRegex = Regex("\\*\\*(.+?)\\*\\*")
    private val strikeRegex = Regex("~~(.+?)~~")
    private val italicRegex = Regex("(?<!\\*)\\*(\\S(?:[^*]*?\\S)?)\\*(?!\\*)")
    private val headingPrefixRegex = Regex("^#{1,6}\\s+")
    private val quotePrefixRegex = Regex("^>+\\s*")
    private val taskPrefixRegex = Regex("^\\s*[-*]\\s+\\[(?: |x|X)]\\s+")
    private val bulletPrefixRegex = Regex("^\\s*[-*•]\\s+")
    private val horizontalRuleRegex = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val multiBlankLinesRegex = Regex("\\n{3,}")

    fun toSpeakableText(
        markdown: String,
        maxChars: Int = 2_000,
    ): String {
        if (markdown.isBlank() || maxChars <= 0) return ""
        var cleaned = markdown
            .replace("\r\n", "\n")
            .replace(codeFenceRegex, "\n（代码片段）\n")
            .replace(markdownLinkRegex, "$1")
            .replace(bareUrlRegex, " 链接 ")
            .replace(inlineCodeRegex, "$1")
            .replace(boldRegex, "$1")
            .replace(strikeRegex, "$1")
            .replace(italicRegex, "$1")

        val lines = cleaned.split('\n').mapNotNull { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || horizontalRuleRegex.matches(trimmed)) {
                null
            } else {
                trimmed
                    .replace(headingPrefixRegex, "")
                    .replace(quotePrefixRegex, "")
                    .replace(taskPrefixRegex, { match ->
                        if (match.value.contains("x", ignoreCase = true)) "已完成：" else "待办："
                    })
                    .replace(bulletPrefixRegex, "")
                    .trim()
                    .takeIf { it.isNotEmpty() }
            }
        }

        cleaned = lines.joinToString("\n")
            .replace(multiBlankLinesRegex, "\n\n")
            .trim()
        if (cleaned.length <= maxChars) return cleaned
        return cleaned.take(maxChars).trimEnd()
    }
}
