package com.example.memoapp.ai

import com.example.memoapp.data.MemoBackupCodec
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.temporal.ChronoField
import java.util.Locale

/**
 * AI 响应清洗、JSON 提取/修复、SSE 分片解析及通用字段规范化工具（纯 Kotlin，零 Android 依赖）。
 */
internal object AiJsonSanitizer {
    private val reminderFormatters = listOf(
        buildStrictDateTimeFormatter("uuuu-MM-dd HH:mm"),
        buildStrictDateTimeFormatter("uuuu-MM-dd'T'HH:mm"),
        buildStrictDateTimeFormatter("uuuu-MM-dd HH:mm:ss", allowFractionalSeconds = true),
        buildStrictDateTimeFormatter("uuuu-MM-dd'T'HH:mm:ss", allowFractionalSeconds = true),
        buildStrictDateTimeFormatter("uuuu-M-d H:mm"),
        buildStrictDateTimeFormatter("uuuu-M-d'T'H:mm"),
        buildStrictDateTimeFormatter("uuuu-M-d H:mm:ss", allowFractionalSeconds = true),
        buildStrictDateTimeFormatter("uuuu-M-d'T'H:mm:ss", allowFractionalSeconds = true),
    )
    private val multiSpaceRegex = Regex("\\s+")
    private val timezoneSuffixRegex = Regex("(?i)(Z|[+-]\\d{2}:?\\d{2})$")
    private val thinkBlockRegex = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE)
    private val fenceStartRegex = Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE)
    private val fenceEndRegex = Regex("\\s*```$")

    internal val refIdsLineRegex = Regex("\\[\\[REF_IDS:([^\\]]*)]]")
    private val refIdsTrailingPartialRegex = Regex("\\s*\\[\\[REF_IDS:[^\\]]*$")
    private val controlTagTrailingPartialRegex = Regex("\\s*\\[\\[(?:REF_IDS|ACTIONS_JSON):[\\s\\S]*$")

    internal const val MAX_TITLE_LENGTH = 80
    internal const val MAX_TODOS = 30
    internal const val MAX_TAGS = 5

    internal data class ActionsBlockMatch(
        val startIndex: Int,
        val endExclusive: Int,
        val jsonArrayText: String,
    )

    fun stripThinkAndFences(rawContent: String): String {
        var current = rawContent
            .replace("\uFEFF", "")
            .replace(thinkBlockRegex, "")
            .trim()
        while (true) {
            val stripped = current
                .replace(fenceStartRegex, "")
                .replace(fenceEndRegex, "")
                .trim()
            if (stripped == current) break
            current = stripped
        }
        return current
    }

    fun extractOutermostJsonObject(text: String): String? =
        extractBalancedJsonContainer(text, openChar = '{', closeChar = '}')

    fun extractOutermostJsonArray(text: String): String? =
        extractBalancedJsonContainer(text, openChar = '[', closeChar = ']')

    /**
     * 对模型偶发返回的尾逗号（trailing comma）等轻微畸形 JSON 做字符串感知的安全修复后再解析。
     */
    fun repairTrailingCommas(jsonText: String): String {
        val sb = StringBuilder(jsonText.length)
        var inString = false
        var escaped = false
        var i = 0
        while (i < jsonText.length) {
            val ch = jsonText[i]
            if (inString) {
                sb.append(ch)
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                i++
                continue
            }
            if (ch == '"') {
                inString = true
                sb.append(ch)
                i++
                continue
            }
            if (ch == ',') {
                var lookahead = i + 1
                while (lookahead < jsonText.length && jsonText[lookahead].isWhitespace()) {
                    lookahead++
                }
                if (lookahead < jsonText.length && (jsonText[lookahead] == '}' || jsonText[lookahead] == ']')) {
                    i++
                    continue
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    fun parseJsonValueSafe(rawJson: String): Any? {
        val direct = runCatching { MemoBackupCodec.parseJsonValue(rawJson) }.getOrNull()
        if (direct != null) return direct
        val repaired = repairTrailingCommas(rawJson)
        if (repaired == rawJson) return null
        return runCatching { MemoBackupCodec.parseJsonValue(repaired) }.getOrNull()
    }

    fun unwrapJsonObject(cleanedText: String): Map<*, *>? {
        val jsonText = extractOutermostJsonObject(cleanedText) ?: return null
        return parseJsonValueSafe(jsonText) as? Map<*, *>
    }

    fun extractAssistantContentFromChatResponse(responseJson: String): String {
        val root = runCatching { MemoBackupCodec.parseJsonValue(responseJson) as? Map<*, *> }
            .getOrElse { throw IllegalStateException("DeepSeek 返回了非 JSON 格式的异常响应") }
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
        val rawContent = message["content"]
        val content = when (rawContent) {
            is String -> rawContent
            is List<*> -> rawContent.mapNotNull { part ->
                when (part) {
                    is String -> part
                    is Map<*, *> -> (part["text"] as? String)?.takeIf { it.isNotBlank() }
                    else -> null
                }
            }.joinToString("\n")
            else -> ""
        }
        if (content.isBlank()) {
            throw IllegalStateException("DeepSeek 返回内容为空")
        }
        return content
    }

    fun extractTranscriptionText(responseJson: String): String {
        val root = runCatching { MemoBackupCodec.parseJsonValue(responseJson) as? Map<*, *> }
            .getOrElse { throw IllegalStateException("语音转写接口返回了非 JSON 格式的异常响应") }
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

    fun stripLiveStreamingRefSuffix(partialText: String): String =
        stripActionsJsonBlocks(partialText)
            .replace(refIdsLineRegex, "")
            .replace(refIdsTrailingPartialRegex, "")
            .replace(controlTagTrailingPartialRegex, "")
            .trimEnd()

    fun stripActionsJsonBlocks(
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

    fun extractActionsJsonBlocks(text: String): List<ActionsBlockMatch> {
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
            val arrayEnd = findMatchingBracket(text, startIndex = arrayStart, openChar = '[', closeChar = ']')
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

    fun normalizeTagList(raw: List<String>, limit: Int): List<String> =
        raw.map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(limit)

    fun parseTodoList(raw: Any?): List<String> =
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

    fun parseTagList(raw: Any?, maxCount: Int = MAX_TAGS): List<String> =
        (raw as? List<*>)
            .orEmpty()
            .mapNotNull { it as? String }
            .map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(maxCount)

    fun parseFutureReminderMillis(
        rawReminder: String,
        nowMillis: Long,
        zoneId: ZoneId,
    ): Long? {
        val trimmed = rawReminder.trim()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) {
            return null
        }
        val normalized = trimmed
            .replace('/', '-')
            .replace(multiSpaceRegex, " ")

        val tzMatch = timezoneSuffixRegex.find(normalized)
        val explicitOffset: ZoneOffset?
        val dateTimePart: String
        if (tzMatch != null) {
            val rawOffset = tzMatch.groupValues[1]
            explicitOffset = parseZoneOffsetOrNull(rawOffset) ?: return null
            dateTimePart = normalized.substring(0, tzMatch.range.first).trimEnd()
        } else {
            explicitOffset = null
            dateTimePart = normalized
        }

        if (dateTimePart.isEmpty()) return null

        for (formatter in reminderFormatters) {
            val parsed = runCatching {
                val localDateTime = LocalDateTime.parse(dateTimePart, formatter)
                val instant = if (explicitOffset != null) {
                    localDateTime.atOffset(explicitOffset).toInstant()
                } else {
                    localDateTime.atZone(zoneId).toInstant()
                }
                instant.toEpochMilli()
            }.getOrNull()
            if (parsed != null) {
                return parsed.takeIf { it > nowMillis }
            }
        }
        return null
    }

    private fun buildStrictDateTimeFormatter(
        pattern: String,
        allowFractionalSeconds: Boolean = false,
    ): DateTimeFormatter = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern(pattern)
        .apply {
            if (allowFractionalSeconds) {
                optionalStart()
                appendFraction(ChronoField.NANO_OF_SECOND, 1, 9, true)
                optionalEnd()
            }
        }
        .toFormatter(Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)

    private fun parseZoneOffsetOrNull(rawOffset: String): ZoneOffset? =
        runCatching {
            if (rawOffset.equals("Z", ignoreCase = true)) {
                ZoneOffset.UTC
            } else {
                ZoneOffset.of(rawOffset)
            }
        }.getOrNull()

    private fun extractBalancedJsonContainer(text: String, openChar: Char, closeChar: Char): String? {
        val start = text.indexOf(openChar)
        if (start < 0) return null
        val end = findMatchingBracket(text, startIndex = start, openChar = openChar, closeChar = closeChar)
        return if (end >= start) text.substring(start, end + 1) else null
    }

    private fun findMatchingBracket(text: String, startIndex: Int, openChar: Char, closeChar: Char): Int {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in startIndex until text.length) {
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
                    openChar -> depth++
                    closeChar -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
        }
        return -1
    }
}
