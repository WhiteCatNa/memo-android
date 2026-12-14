package com.example.memoapp.ai

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 智能工作区上下文预算器（纯 Kotlin，零 Android 依赖）：
 * 按「锁定状态、查询关键词/中文二元词重合、标签匹配、置顶状态、待办相关度、近期活跃度」
 * 综合排序并动态分配每篇笔记的正文/待办字符预算，在严格字符上限内最大化有效上下文密度。
 */
internal object AiContextBudgeter {
    private val promptTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val queryTokenSplitRegex = Regex("[\\s,，。！？、；;：:]+")
    private val todoIntentKeywords = listOf("待办", "任务", "清单", "提醒", "日程", "完成", "截止", "todo", "计划")

    internal const val MAX_CONTEXT_NOTES = 80
    internal const val MAX_WORKSPACE_CONTEXT_CHARS = 48_000
    private const val MIN_ENTRY_BUDGET_CHARS = 180
    private const val MILLIS_PER_DAY = 86_400_000L

    private data class ScoredNote(
        val note: WorkspaceNoteContext,
        val relevanceScore: Int,
        val totalScore: Int,
        val uncompletedTodoCount: Int,
    )

    fun formatWorkspaceContext(
        notes: List<WorkspaceNoteContext>,
        queryHint: String,
        zoneId: ZoneId,
        focusedNoteIds: Set<Long> = emptySet(),
        nowMillis: Long = notes.maxOfOrNull { it.updatedAt } ?: System.currentTimeMillis(),
        maxNotes: Int = MAX_CONTEXT_NOTES,
        maxTotalChars: Int = MAX_WORKSPACE_CONTEXT_CHARS,
        prioritizeTodoAndReminder: Boolean = false,
    ): String {
        if (notes.isEmpty()) return ""

        val queryLower = queryHint.lowercase()
        val compactQuery = queryLower.filter { !it.isWhitespace() }
        val tokens = queryLower
            .split(queryTokenSplitRegex)
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
        val queryBigrams = if (compactQuery.length >= 2) {
            (0 until compactQuery.length - 1)
                .map { compactQuery.substring(it, it + 2) }
                .distinct()
        } else {
            emptyList()
        }
        val hasTodoIntent = prioritizeTodoAndReminder ||
            todoIntentKeywords.any { it in queryLower }

        val scoredNotes = notes.map { note ->
            scoreNote(
                note = note,
                queryLower = queryLower,
                compactQuery = compactQuery,
                tokens = tokens,
                queryBigrams = queryBigrams,
                focusedNoteIds = focusedNoteIds,
                hasTodoIntent = hasTodoIntent,
                nowMillis = nowMillis,
                prioritizeTodoAndReminder = prioritizeTodoAndReminder,
            )
        }

        val hasQueryOrFocus = queryLower.isNotBlank() || focusedNoteIds.isNotEmpty() || prioritizeTodoAndReminder
        val ordered = if (hasQueryOrFocus) {
            scoredNotes.sortedWith(
                compareByDescending<ScoredNote> { it.totalScore }
                    .thenByDescending { it.relevanceScore }
                    .thenByDescending { it.note.isPinned }
                    .thenByDescending { it.note.updatedAt },
            )
        } else {
            scoredNotes.sortedWith(
                compareByDescending<ScoredNote> { it.note.isPinned }
                    .thenByDescending { it.uncompletedTodoCount > 0 }
                    .thenByDescending { it.uncompletedTodoCount }
                    .thenByDescending { it.note.updatedAt },
            )
        }

        val sb = StringBuilder()
        var count = 0
        for (scored in ordered) {
            if (count >= maxNotes) break
            val note = scored.note
            val remaining = maxTotalChars - sb.length
            if (count > 0 && remaining < MIN_ENTRY_BUDGET_CHARS) break

            val isHighPriority = note.id in focusedNoteIds || scored.relevanceScore >= 120 || ordered.size <= 20
            val isMediumPriority = scored.relevanceScore >= 40 || scored.totalScore >= 80
            val defaultBodyBudget = when {
                isHighPriority -> 4_000
                isMediumPriority -> 1_200
                else -> 420
            }
            val defaultTodoLimit = when {
                isHighPriority -> 40
                isMediumPriority -> 18
                else -> 8
            }

            var entry = formatSingleNoteEntry(
                note = note,
                zoneId = zoneId,
                bodyBudget = defaultBodyBudget,
                todoLimit = defaultTodoLimit,
                tokens = tokens,
                compactQuery = compactQuery,
            )

            if (count > 0 && entry.length > remaining) {
                val shrunkBodyBudget = (remaining - 220).coerceAtLeast(80)
                val shrunkTodoLimit = defaultTodoLimit.coerceAtMost(6)
                entry = formatSingleNoteEntry(
                    note = note,
                    zoneId = zoneId,
                    bodyBudget = shrunkBodyBudget,
                    todoLimit = shrunkTodoLimit,
                    tokens = tokens,
                    compactQuery = compactQuery,
                )
                if (entry.length > remaining) {
                    if (remaining >= MIN_ENTRY_BUDGET_CHARS) {
                        val (_, takeEnd) = safeSliceBounds(entry, 0, remaining - 2)
                        sb.append(entry.substring(0, takeEnd).trimEnd()).append("\n")
                        count++
                    }
                    break
                }
            }

            sb.append(entry)
            count++
        }
        return sb.toString().trim()
    }

    fun formatBatchAutoTagContext(
        notes: List<WorkspaceNoteContext>,
        maxNotes: Int = MAX_CONTEXT_NOTES,
        maxTotalChars: Int = MAX_WORKSPACE_CONTEXT_CHARS,
    ): String {
        val sb = StringBuilder()
        var count = 0
        val sorted = notes.sortedWith(
            compareByDescending<WorkspaceNoteContext> { it.isPinned }
                .thenByDescending { it.updatedAt },
        )
        for (note in sorted) {
            if (count >= maxNotes) break
            val entry = buildString {
                appendLine("[ID=${note.id}] 标题=${note.title.ifBlank { "无标题" }} | 现有标签=${note.tags.joinToString("、").ifBlank { "无" }}")
                val normalizedBody = note.body.trim().replace("\n", " ")
                val (_, snippetEnd) = safeSliceBounds(normalizedBody, 0, 240)
                val snippet = normalizedBody.substring(0, snippetEnd)
                if (snippet.isNotEmpty()) appendLine("  摘要：$snippet")
                if (note.todos.isNotEmpty()) appendLine("  待办：${note.todos.take(5).joinToString("；")}")
            }
            if (count > 0 && sb.length + entry.length > maxTotalChars) break
            sb.append(entry)
            count++
        }
        return sb.toString().trim()
    }

    private fun scoreNote(
        note: WorkspaceNoteContext,
        queryLower: String,
        compactQuery: String,
        tokens: List<String>,
        queryBigrams: List<String>,
        focusedNoteIds: Set<Long>,
        hasTodoIntent: Boolean,
        nowMillis: Long,
        prioritizeTodoAndReminder: Boolean,
    ): ScoredNote {
        var relevance = 0
        if (note.id in focusedNoteIds) relevance += 2_000

        val titleLower = note.title.trim().lowercase()
        val bodyLower = note.body.lowercase()
        val todosLower = note.todos.joinToString(" ").lowercase()
        val tagsLower = note.tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }

        if (titleLower.isNotEmpty() && queryLower.isNotEmpty() && titleLower in queryLower) {
            relevance += 500
        }
        if (queryLower.isNotEmpty()) {
            relevance += tagsLower.count { it in queryLower } * 300
        }

        val compactTitle = titleLower.filter { !it.isWhitespace() }
        if (compactTitle.length >= 2 && compactQuery.length >= 2) {
            val titleBigrams = (0 until compactTitle.length - 1)
                .map { compactTitle.substring(it, it + 2) }
                .distinct()
            val hits = titleBigrams.count { it in compactQuery }.coerceAtMost(6)
            relevance += hits * 80
        }

        if (queryBigrams.isNotEmpty() && (bodyLower.isNotEmpty() || todosLower.isNotEmpty())) {
            val compactContent = (bodyLower + todosLower).filter { !it.isWhitespace() }
            if (compactContent.length >= 2) {
                val contentHits = queryBigrams.count { it in compactContent }.coerceAtMost(8)
                relevance += contentHits * 25
            }
        }

        if (tokens.isNotEmpty()) {
            val tagHaystack = tagsLower.joinToString(" ")
            relevance += tokens.count { it in titleLower } * 140
            relevance += tokens.count { it in tagHaystack } * 140
            relevance += tokens.count { it in todosLower } * 110
            relevance += tokens.count { it in bodyLower } * 90
        }

        val uncompletedTodos = note.todos.count { !it.startsWith("[已完成]") }
        val todoScore = when {
            prioritizeTodoAndReminder -> {
                (if (note.reminderAt != null) 200 else 0) +
                    (if (uncompletedTodos > 0) 120 + uncompletedTodos.coerceAtMost(5) * 10 else if (note.todos.isNotEmpty()) 40 else 0)
            }
            hasTodoIntent -> {
                (if (uncompletedTodos > 0) 80 + uncompletedTodos.coerceAtMost(5) * 8 else if (note.todos.isNotEmpty()) 20 else 0) +
                    (if (note.reminderAt != null) 60 else 0)
            }
            else -> {
                (if (uncompletedTodos > 0) 18 else if (note.todos.isNotEmpty()) 6 else 0) +
                    (if (note.reminderAt != null) 12 else 0)
            }
        }

        val pinnedBonus = if (note.isPinned) {
            if (prioritizeTodoAndReminder) 60 else 35
        } else {
            0
        }

        val ageDays = ((nowMillis - note.updatedAt).coerceAtLeast(0L) / MILLIS_PER_DAY).toInt()
        val recencyBonus = (60 - ageDays * 2).coerceIn(0, 60)

        val trashPenalty = if (note.isTrashed && note.id !in focusedNoteIds && relevance == 0) -20 else 0
        val total = relevance + todoScore + pinnedBonus + recencyBonus + trashPenalty
        return ScoredNote(
            note = note,
            relevanceScore = relevance,
            totalScore = total,
            uncompletedTodoCount = uncompletedTodos,
        )
    }

    private fun formatSingleNoteEntry(
        note: WorkspaceNoteContext,
        zoneId: ZoneId,
        bodyBudget: Int,
        todoLimit: Int,
        tokens: List<String>,
        compactQuery: String,
    ): String = buildString {
        append("---\n")
        append("ID: ").append(note.id)
        if (note.isPinned) append(" [置顶]")
        if (note.isArchived) append(" [归档]")
        if (note.isTrashed) append(" [回收站]")
        append('\n')
        append("标题: ").append(note.title.ifBlank { "无标题" }).append('\n')
        append("更新时间: ").append(
            Instant.ofEpochMilli(note.updatedAt).atZone(zoneId).format(promptTimeFormatter),
        ).append('\n')
        if (note.tags.isNotEmpty()) {
            append("标签: ").append(note.tags.joinToString("、")).append('\n')
        }
        if (note.reminderAt != null) {
            append("提醒时间: ").append(
                Instant.ofEpochMilli(note.reminderAt).atZone(zoneId).format(promptTimeFormatter),
            ).append('\n')
        }
        val cleanBody = extractRelevantBodySnippet(note.body.trim(), bodyBudget, tokens, compactQuery)
        if (cleanBody.isNotEmpty()) {
            append("正文: ").append(cleanBody).append('\n')
        }
        if (note.todos.isNotEmpty()) {
            val orderedTodos = prioritizeTodosForContext(note.todos, todoLimit, tokens)
            append("待办:\n")
            orderedTodos.forEach { todo ->
                append("  - ").append(todo).append('\n')
            }
        }
    }

    private fun extractRelevantBodySnippet(
        body: String,
        budget: Int,
        tokens: List<String>,
        compactQuery: String,
    ): String {
        if (body.length <= budget) return body
        if (budget <= 0) return ""
        if (budget == 1) {
            val (_, takeEnd) = safeSliceBounds(body, 0, 1)
            return body.substring(0, takeEnd)
        }

        val hitIndex = tokens
            .asSequence()
            .filter { it.isNotEmpty() }
            .mapNotNull { token -> body.indexOf(token, ignoreCase = true).takeIf { it >= 0 } }
            .minOrNull()
            ?: run {
                if (compactQuery.length >= 2) {
                    (0 until compactQuery.length - 1)
                        .asSequence()
                        .map { compactQuery.substring(it, it + 2) }
                        .mapNotNull { bg -> body.indexOf(bg, ignoreCase = true).takeIf { it >= 0 } }
                        .minOrNull()
                } else {
                    null
                }
            }

        if (hitIndex == null || hitIndex < budget / 2) {
            val (_, takeEnd) = safeSliceBounds(body, 0, budget - 1)
            return body.substring(0, takeEnd).trimEnd() + "…"
        }

        val rawStart = (hitIndex - budget / 4).coerceIn(0, body.length)
        val rawEnd = (rawStart + (budget - 2).coerceAtLeast(0)).coerceIn(rawStart, body.length)
        val (start, end) = safeSliceBounds(body, rawStart, rawEnd)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < body.length) "…" else ""
        return prefix + body.substring(start, end).trim() + suffix
    }

    private fun safeSliceBounds(text: String, rawStart: Int, rawEnd: Int): Pair<Int, Int> {
        var start = rawStart.coerceIn(0, text.length)
        if (start in 1 until text.length &&
            text[start].isLowSurrogate() &&
            text[start - 1].isHighSurrogate()
        ) {
            start++
        }
        var end = rawEnd.coerceIn(start, text.length)
        if (end in (start + 1) until text.length &&
            text[end - 1].isHighSurrogate() &&
            text[end].isLowSurrogate()
        ) {
            end--
        }
        return start to end
    }

    private fun prioritizeTodosForContext(
        todos: List<String>,
        limit: Int,
        tokens: List<String>,
    ): List<String> {
        if (todos.size <= limit) return todos
        return todos.sortedByDescending { todo ->
            val lower = todo.lowercase()
            val tokenMatch = if (tokens.any { it in lower }) 2 else 0
            val openBoost = if (!todo.startsWith("[已完成]")) 1 else 0
            tokenMatch + openBoost
        }.take(limit)
    }
}
