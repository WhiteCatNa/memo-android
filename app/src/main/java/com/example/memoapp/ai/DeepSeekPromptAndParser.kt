package com.example.memoapp.ai

import java.time.ZoneId

/**
 * 纯 Kotlin 的 DeepSeek / 多模态 Vision 请求拼装、响应解析与 URL 规范化门面对象，
 * 零 Android 依赖，内部委托至 [AiEndpointValidator]、[AiContextBudgeter]、
 * [AiJsonSanitizer]、[AiPromptBuilders] 与 [AiResponseParsers]。
 */
object DeepSeekPromptAndParser {

    fun resolveEndpointUrl(baseUrl: String, suffix: String): String =
        AiEndpointValidator.resolveEndpointUrl(baseUrl, suffix)

    fun buildConnectionTestRequestBody(model: String): String =
        AiPromptBuilders.buildConnectionTestRequestBody(model)

    fun buildChatCompletionsRequestBody(
        transcript: String,
        existingTagNames: List<String>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = AiPromptBuilders.buildChatCompletionsRequestBody(
        transcript = transcript,
        existingTagNames = existingTagNames,
        model = model,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun buildNoteActionRequestBody(
        action: NoteAiAction,
        title: String,
        body: String,
        existingTodos: List<String>,
        existingNoteTags: List<String>,
        allTagNames: List<String>,
        customPrompt: String,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = AiPromptBuilders.buildNoteActionRequestBody(
        action = action,
        title = title,
        body = body,
        existingTodos = existingTodos,
        existingNoteTags = existingNoteTags,
        allTagNames = allTagNames,
        customPrompt = customPrompt,
        model = model,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun buildStreamingNoteTextRequestBody(
        action: NoteAiAction,
        title: String,
        body: String,
        existingTodos: List<String>,
        existingNoteTags: List<String>,
        customPrompt: String,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = AiPromptBuilders.buildStreamingNoteTextRequestBody(
        action = action,
        title = title,
        body = body,
        existingTodos = existingTodos,
        existingNoteTags = existingNoteTags,
        customPrompt = customPrompt,
        model = model,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun buildStreamingWorkspaceQaRequestBody(
        question: String,
        notesContext: List<WorkspaceNoteContext>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        history: List<WorkspaceChatMessage> = emptyList(),
        focusedNoteIds: Set<Long> = emptySet(),
    ): String = AiPromptBuilders.buildStreamingWorkspaceQaRequestBody(
        question = question,
        notesContext = notesContext,
        model = model,
        nowMillis = nowMillis,
        zoneId = zoneId,
        history = history,
        focusedNoteIds = focusedNoteIds,
    )

    fun stripLiveStreamingRefSuffix(partialText: String): String =
        AiJsonSanitizer.stripLiveStreamingRefSuffix(partialText)

    fun parseStreamingWorkspaceQa(
        rawText: String,
        validNoteIds: Set<Long>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WorkspaceQaResult = AiResponseParsers.parseStreamingWorkspaceQa(
        rawText = rawText,
        validNoteIds = validNoteIds,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun parseSseLine(line: String): SseDelta? =
        AiJsonSanitizer.parseSseLine(line)

    fun parseNoteActionResult(
        action: NoteAiAction,
        rawContent: String,
        existingTodos: List<String>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): NoteAiResult = AiResponseParsers.parseNoteActionResult(
        action = action,
        rawContent = rawContent,
        existingTodos = existingTodos,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun buildWorkspaceQaRequestBody(
        question: String,
        notesContext: List<WorkspaceNoteContext>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        history: List<WorkspaceChatMessage> = emptyList(),
        focusedNoteIds: Set<Long> = emptySet(),
    ): String = AiPromptBuilders.buildWorkspaceQaRequestBody(
        question = question,
        notesContext = notesContext,
        model = model,
        nowMillis = nowMillis,
        zoneId = zoneId,
        history = history,
        focusedNoteIds = focusedNoteIds,
    )

    fun parseWorkspaceQaResult(
        rawContent: String,
        validNoteIds: Set<Long>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WorkspaceQaResult = AiResponseParsers.parseWorkspaceQaResult(
        rawContent = rawContent,
        validNoteIds = validNoteIds,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun buildDailyBriefRequestBody(
        notesContext: List<WorkspaceNoteContext>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = AiPromptBuilders.buildDailyBriefRequestBody(
        notesContext = notesContext,
        model = model,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun buildBatchSummarizeRequestBody(
        notesContext: List<WorkspaceNoteContext>,
        allTagNames: List<String>,
        model: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = AiPromptBuilders.buildBatchSummarizeRequestBody(
        notesContext = notesContext,
        allTagNames = allTagNames,
        model = model,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun buildBatchAutoTagRequestBody(
        notesContext: List<WorkspaceNoteContext>,
        allTagNames: List<String>,
        model: String,
    ): String = AiPromptBuilders.buildBatchAutoTagRequestBody(
        notesContext = notesContext,
        allTagNames = allTagNames,
        model = model,
    )

    fun parseBatchAutoTagResult(
        rawContent: String,
        validNoteIds: Set<Long>,
    ): List<BatchTagSuggestion> = AiResponseParsers.parseBatchAutoTagResult(
        rawContent = rawContent,
        validNoteIds = validNoteIds,
    )

    fun buildVisionOcrRequestBody(
        imageBase64: String,
        mimeType: String,
        model: String,
        prompt: String,
    ): String = AiPromptBuilders.buildVisionOcrRequestBody(
        imageBase64 = imageBase64,
        mimeType = mimeType,
        model = model,
        prompt = prompt,
    )

    fun buildVisionMemoDraftRequestBody(
        imageBase64: String,
        mimeType: String,
        model: String,
        hint: String,
        existingTagNames: List<String>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = AiPromptBuilders.buildVisionMemoDraftRequestBody(
        imageBase64 = imageBase64,
        mimeType = mimeType,
        model = model,
        hint = hint,
        existingTagNames = existingTagNames,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun parseVisionMemoDraft(
        rawContent: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): AiMemoDraft = AiResponseParsers.parseVisionMemoDraft(
        rawContent = rawContent,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun extractAssistantContentFromChatResponse(responseJson: String): String =
        AiJsonSanitizer.extractAssistantContentFromChatResponse(responseJson)

    fun parseDraftFromAssistantContent(
        rawContent: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): AiMemoDraft = AiResponseParsers.parseDraftFromAssistantContent(
        rawContent = rawContent,
        nowMillis = nowMillis,
        zoneId = zoneId,
    )

    fun extractTranscriptionText(responseJson: String): String =
        AiJsonSanitizer.extractTranscriptionText(responseJson)
}
