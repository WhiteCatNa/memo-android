package com.example.memoapp.ai

import com.example.memoapp.data.MemoBackupCodec

/**
 * 全局 AI 对话记录轻量 JSON 编解码器：
 * 在应用本地持久化最近对话（最多 30 条），重启 App 后仍可回看历史与操作摘要。
 */
object WorkspaceChatCodec {
    private const val MAX_PERSISTED_MESSAGES = 30

    fun encode(messages: List<WorkspaceChatMessage>): String {
        val recent = messages.takeLast(MAX_PERSISTED_MESSAGES)
        if (recent.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("[")
        recent.forEachIndexed { index, msg ->
            if (index > 0) sb.append(",")
            sb.append("{")
            sb.append("\"id\":").append(msg.id).append(",")
            sb.append("\"role\":").append(MemoBackupCodec.encodeJsonString(msg.role)).append(",")
            sb.append("\"content\":").append(MemoBackupCodec.encodeJsonString(msg.content)).append(",")
            sb.append("\"refs\":[")
            msg.referencedNoteIds.forEachIndexed { rIdx, rid ->
                if (rIdx > 0) sb.append(",")
                sb.append(rid)
            }
            sb.append("],")
            sb.append("\"applied\":").append(msg.actionsApplied).append(",")
            sb.append("\"undone\":").append(msg.actionsUndone).append(",")
            sb.append("\"summary\":")
            if (msg.executionSummary != null) {
                sb.append(MemoBackupCodec.encodeJsonString(msg.executionSummary))
            } else {
                sb.append("null")
            }
            sb.append("}")
        }
        sb.append("]")
        return sb.toString()
    }

    fun decode(rawJson: String): List<WorkspaceChatMessage> {
        if (rawJson.isBlank()) return emptyList()
        val parsed = runCatching { MemoBackupCodec.parseJsonValue(rawJson) }.getOrNull() as? List<*>
            ?: return emptyList()
        return parsed.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val id = (map["id"] as? Number)?.toLong() ?: return@mapNotNull null
            val role = (map["role"] as? String)?.trim().orEmpty()
            val content = map["content"] as? String ?: return@mapNotNull null
            if (role != "user" && role != "assistant") return@mapNotNull null
            val refs = (map["refs"] as? List<*>)
                ?.mapNotNull { (it as? Number)?.toLong() }
                .orEmpty()
            val applied = map["applied"] as? Boolean ?: false
            val undone = map["undone"] as? Boolean ?: false
            val summary = (map["summary"] as? String)?.takeIf { it.isNotBlank() }
            WorkspaceChatMessage(
                id = id,
                role = role,
                content = content,
                referencedNoteIds = refs,
                actions = emptyList(),
                actionsApplied = applied,
                executionSummary = summary,
                canUndoActions = false,
                actionsUndone = undone,
            )
        }.takeLast(MAX_PERSISTED_MESSAGES)
    }
}
