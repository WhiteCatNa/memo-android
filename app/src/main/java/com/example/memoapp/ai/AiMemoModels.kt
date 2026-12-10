package com.example.memoapp.ai

/**
 * AI 将口述内容、今日简报或批量笔记整理后生成的结构化备忘录草稿。
 */
data class AiMemoDraft(
    val title: String,
    val body: String,
    val todos: List<String> = emptyList(),
    val tagNames: List<String> = emptyList(),
    val reminderAt: Long? = null,
)

/**
 * 单篇备忘录详情页内置的 AI 能力动作类型。
 */
enum class NoteAiAction(
    val label: String,
    val description: String,
) {
    POLISH("润色排版", "去口语赘词，理顺表达与段落"),
    SUMMARIZE("智能总结", "提炼核心要点与简明摘要"),
    EXTRACT_TODOS("提取待办", "拆出可执行待办清单"),
    SUGGEST_TITLE("优化标题", "生成简短精准的标题"),
    SUGGEST_TAGS("推荐标签", "结合已有标签自动分类"),
    EXTRACT_REMINDER("识别提醒", "识别日程与截止时间"),
    EXPAND("扩写续写", "把简短提纲展开成完整正文"),
    CUSTOM("自由指令", "翻译、改写或针对笔记提问"),
}

/**
 * 单篇笔记 AI 动作的统一返回结果。
 */
data class NoteAiResult(
    val action: NoteAiAction,
    val text: String = "",
    val suggestedTitle: String? = null,
    val suggestedTodos: List<String> = emptyList(),
    val suggestedTags: List<String> = emptyList(),
    val suggestedReminderAt: Long? = null,
)

/**
 * 传入全局问答 / 批量整理 / 今日简报的轻量级笔记上下文摘要。
 */
data class WorkspaceNoteContext(
    val id: Long,
    val title: String,
    val body: String,
    val todos: List<String>,
    val tags: List<String>,
    val isPinned: Boolean,
    val reminderAt: Long?,
    val updatedAt: Long,
    val isTrashed: Boolean = false,
    val isArchived: Boolean = false,
)

/**
 * AI 工作台可对全部备忘录发起的结构化操作类型（需用户确认或授权自动执行）。
 */
enum class WorkspaceAiActionType(
    val label: String,
    val isDestructive: Boolean = false,
) {
    CREATE_NOTE("新建备忘录"),
    DUPLICATE_NOTE("复制备忘录"),
    MERGE_NOTES("合并备忘录"),
    UPDATE_NOTE("修改备忘录"),
    APPEND_NOTE("追加正文"),
    PREPEND_NOTE("开头插入"),
    REPLACE_TEXT("精准替换文本"),
    ADD_TODOS("添加待办"),
    UPDATE_TODO("修改待办"),
    TOGGLE_TODO("更新待办状态"),
    DELETE_TODO("删除待办"),
    SET_ALL_TODOS_DONE("批量待办状态"),
    ADD_TAGS("添加标签"),
    REMOVE_TAGS("移除标签"),
    REPLACE_TAGS("替换全部标签"),
    SET_PINNED("置顶状态"),
    SET_ARCHIVED("归档状态"),
    SET_REMINDER("提醒设置"),
    MOVE_TO_TRASH("移入最近删除"),
    RESTORE_NOTE("恢复备忘录"),
    DELETE_PERMANENTLY("永久删除", isDestructive = true),
}

/**
 * AI 依据对话建议的单条备忘录操作指令。
 */
data class WorkspaceAiAction(
    val type: WorkspaceAiActionType,
    val noteId: Long? = null,
    val summary: String = "",
    val title: String = "",
    val body: String = "",
    val todos: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val todoText: String = "",
    val todoDone: Boolean = true,
    val flagValue: Boolean = true,
    val reminderAt: Long? = null,
    val clearReminder: Boolean = false,
    val findText: String = "",
    val replaceText: String = "",
    val replaceAll: Boolean = false,
    val newTodoText: String = "",
    val todoDoneSpecified: Boolean = false,
    val clearTitle: Boolean = false,
    val clearBody: Boolean = false,
    val sourceNoteIds: List<Long> = emptyList(),
    val pinned: Boolean? = null,
    val archived: Boolean? = null,
)

/**
 * 批量执行 AI 操作计划的结果摘要。
 */
data class WorkspaceActionExecutionResult(
    val appliedCount: Int,
    val createdNoteIds: List<Long> = emptyList(),
    val summaryLines: List<String> = emptyList(),
    val affectedNoteIds: List<Long> = emptyList(),
)

/**
 * 全局“AI 对话与操作”消息条目，支持多轮上下文、引用来源与可确认操作计划。
 */
data class WorkspaceChatMessage(
    val id: Long,
    val role: String,
    val content: String,
    val referencedNoteIds: List<Long> = emptyList(),
    val actions: List<WorkspaceAiAction> = emptyList(),
    val actionsApplied: Boolean = false,
    val executionSummary: String? = null,
    val canUndoActions: Boolean = false,
    val actionsUndone: Boolean = false,
)

/**
 * 全局“问我的备忘录”问答结果，携带引用的原笔记 ID 与可执行操作建议。
 */
data class WorkspaceQaResult(
    val answer: String,
    val referencedNoteIds: List<Long> = emptyList(),
    val actions: List<WorkspaceAiAction> = emptyList(),
)

/**
 * 批量自动打标签的逐篇推荐结果，供用户在落库前预览。
 */
data class BatchTagSuggestion(
    val noteId: Long,
    val tagNames: List<String>,
)

/**
 * DeepSeek 连通性测试结果，包含实际响应模型名与网络耗时。
 */
data class AiConnectionTestResult(
    val model: String,
    val latencyMs: Long,
)

/**
 * DeepSeek SSE 流式输出的增量分片。
 */
data class SseDelta(
    val contentDelta: String = "",
    val reasoningDelta: String = "",
    val isDone: Boolean = false,
)
