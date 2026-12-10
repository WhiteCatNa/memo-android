package com.example.memoapp.ai

import com.example.memoapp.data.MemoBackupCodec
import com.example.memoapp.data.NoteWithTodos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.UUID

/**
 * 全应用统一 AI 服务接口：涵盖语音转写、语音建备忘录、单篇笔记 AI 助手、
 * 跨笔记全局问答、今日行动简报、批量汇总/自动标签与图片 AI 识图。
 */
interface AiMemoService {
    suspend fun testDeepSeekConnection(settings: AiSettings): AiConnectionTestResult

    suspend fun transcribeAudio(
        audioFile: File,
        settings: AiSettings,
    ): String

    suspend fun generateMemoDraft(
        transcript: String,
        existingTagNames: List<String>,
        settings: AiSettings,
        nowMillis: Long = System.currentTimeMillis(),
    ): AiMemoDraft

    suspend fun runNoteAction(
        action: NoteAiAction,
        title: String,
        body: String,
        existingTodos: List<String>,
        existingNoteTags: List<String>,
        allTagNames: List<String>,
        customPrompt: String = "",
        settings: AiSettings,
        nowMillis: Long = System.currentTimeMillis(),
        onStreamUpdate: ((contentSoFar: String, isThinking: Boolean) -> Unit)? = null,
    ): NoteAiResult

    suspend fun askWorkspace(
        question: String,
        notes: List<NoteWithTodos>,
        settings: AiSettings,
        nowMillis: Long = System.currentTimeMillis(),
        history: List<WorkspaceChatMessage> = emptyList(),
        focusedNoteIds: Set<Long> = emptySet(),
        onStreamUpdate: ((contentSoFar: String, isThinking: Boolean) -> Unit)? = null,
    ): WorkspaceQaResult

    suspend fun generateDailyBrief(
        notes: List<NoteWithTodos>,
        settings: AiSettings,
        nowMillis: Long = System.currentTimeMillis(),
    ): AiMemoDraft

    suspend fun summarizeSelectedNotes(
        notes: List<NoteWithTodos>,
        allTagNames: List<String>,
        settings: AiSettings,
        nowMillis: Long = System.currentTimeMillis(),
    ): AiMemoDraft

    suspend fun suggestBatchTags(
        notes: List<NoteWithTodos>,
        allTagNames: List<String>,
        settings: AiSettings,
    ): List<BatchTagSuggestion>

    suspend fun analyzeImageBytes(
        imageBytes: ByteArray,
        mimeType: String,
        prompt: String,
        settings: AiSettings,
    ): String

    suspend fun extractMemoDraftFromImage(
        imageBytes: ByteArray,
        mimeType: String,
        hint: String,
        existingTagNames: List<String>,
        settings: AiSettings,
        nowMillis: Long = System.currentTimeMillis(),
    ): AiMemoDraft {
        val raw = analyzeImageBytes(
            imageBytes = imageBytes,
            mimeType = mimeType,
            prompt = hint,
            settings = settings,
        )
        return DeepSeekPromptAndParser.parseVisionMemoDraft(raw, nowMillis)
    }
}

/**
 * 基于标准 `HttpURLConnection` 的零第三方网络库实现：
 * 对接 DeepSeek `/chat/completions` 与 OpenAI 兼容语音转写、多模态识图接口。
 */
class HttpAiMemoService : AiMemoService {
    override suspend fun testDeepSeekConnection(settings: AiSettings): AiConnectionTestResult =
        withContext(Dispatchers.IO) {
            check(settings.isDeepSeekConfigured) { "请先填写 DeepSeek API Key" }
            val endpoint = DeepSeekPromptAndParser.resolveEndpointUrl(
                baseUrl = settings.deepSeekBaseUrl,
                suffix = "/chat/completions",
            )
            val model = settings.deepSeekModel.trim().ifEmpty { AiSettings.DEFAULT_DEEPSEEK_MODEL }
            val requestJson = DeepSeekPromptAndParser.buildConnectionTestRequestBody(model)
            val startedAt = System.currentTimeMillis()
            val responseBody = postChatJson(
                endpoint = endpoint,
                apiKey = settings.deepSeekApiKey.trim(),
                requestJson = requestJson,
                serviceName = "DeepSeek",
            )
            DeepSeekPromptAndParser.extractAssistantContentFromChatResponse(responseBody)
            AiConnectionTestResult(
                model = model,
                latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L),
            )
        }

    override suspend fun transcribeAudio(
        audioFile: File,
        settings: AiSettings,
    ): String = withContext(Dispatchers.IO) {
        check(settings.isSttConfigured) { "请先在 AI 设置中填写语音转文字 API Key" }
        require(audioFile.exists() && audioFile.length() > 0L) { "录音文件无效，请重新录制" }
        require(audioFile.length() <= MAX_AUDIO_FILE_BYTES) { "录音文件超过 25MB 上限，请缩短录音时长" }

        val endpoint = DeepSeekPromptAndParser.resolveEndpointUrl(
            baseUrl = settings.sttBaseUrl,
            suffix = "/audio/transcriptions",
        )
        val boundary = "----MemoBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doInput = true
            doOutput = true
            useCaches = false
            setRequestProperty("Authorization", "Bearer ${settings.sttApiKey.trim()}")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }

        withCancellableConnection(connection) {
            DataOutputStream(connection.outputStream).use { out ->
                writeFormField(out, boundary, "model", settings.sttModel.trim())
                writeFormField(out, boundary, "language", "zh")
                writeFilePart(
                    out = out,
                    boundary = boundary,
                    fieldName = "file",
                    fileName = "voice.m4a",
                    contentType = "audio/mp4",
                    file = audioFile,
                )
                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }

            val code = connection.responseCode
            val body = readResponseBody(connection, code)
            if (code !in 200..299) {
                throw IllegalStateException(formatHttpError("语音转写", code, body))
            }
            DeepSeekPromptAndParser.extractTranscriptionText(body)
        }
    }

    override suspend fun generateMemoDraft(
        transcript: String,
        existingTagNames: List<String>,
        settings: AiSettings,
        nowMillis: Long,
    ): AiMemoDraft = withContext(Dispatchers.IO) {
        check(settings.isDeepSeekConfigured) { "请先在 AI 设置中填写 DeepSeek API Key" }
        val requestJson = DeepSeekPromptAndParser.buildChatCompletionsRequestBody(
            transcript = transcript,
            existingTagNames = existingTagNames,
            model = settings.deepSeekModel,
            nowMillis = nowMillis,
        )
        val assistantContent = callDeepSeekChat(settings, requestJson)
        DeepSeekPromptAndParser.parseDraftFromAssistantContent(assistantContent, nowMillis)
    }

    override suspend fun runNoteAction(
        action: NoteAiAction,
        title: String,
        body: String,
        existingTodos: List<String>,
        existingNoteTags: List<String>,
        allTagNames: List<String>,
        customPrompt: String,
        settings: AiSettings,
        nowMillis: Long,
        onStreamUpdate: ((contentSoFar: String, isThinking: Boolean) -> Unit)?,
    ): NoteAiResult = withContext(Dispatchers.IO) {
        check(settings.isDeepSeekConfigured) { "请先在 AI 设置中填写 DeepSeek API Key" }
        val streamableTextAction = action in setOf(
            NoteAiAction.POLISH,
            NoteAiAction.SUMMARIZE,
            NoteAiAction.EXPAND,
            NoteAiAction.CUSTOM,
        )
        if (onStreamUpdate != null && streamableTextAction) {
            val requestJson = DeepSeekPromptAndParser.buildStreamingNoteTextRequestBody(
                action = action,
                title = title,
                body = body,
                existingTodos = existingTodos,
                existingNoteTags = existingNoteTags,
                customPrompt = customPrompt,
                model = settings.deepSeekModel,
                nowMillis = nowMillis,
            )
            val endpoint = DeepSeekPromptAndParser.resolveEndpointUrl(
                baseUrl = settings.deepSeekBaseUrl,
                suffix = "/chat/completions",
            )
            val buffer = StringBuilder()
            postChatSseStream(
                endpoint = endpoint,
                apiKey = settings.deepSeekApiKey.trim(),
                requestJson = requestJson,
                serviceName = "DeepSeek",
            ) { delta ->
                if (delta.contentDelta.isNotEmpty()) {
                    buffer.append(delta.contentDelta)
                    onStreamUpdate(buffer.toString(), false)
                } else if (delta.reasoningDelta.isNotEmpty() && buffer.isEmpty()) {
                    onStreamUpdate("", true)
                }
            }
            val finalText = buffer.toString().trim()
            if (finalText.isBlank()) throw IllegalStateException("AI 返回内容为空，请重试")
            return@withContext NoteAiResult(action = action, text = finalText)
        }

        val requestJson = DeepSeekPromptAndParser.buildNoteActionRequestBody(
            action = action,
            title = title,
            body = body,
            existingTodos = existingTodos,
            existingNoteTags = existingNoteTags,
            allTagNames = allTagNames,
            customPrompt = customPrompt,
            model = settings.deepSeekModel,
            nowMillis = nowMillis,
        )
        val assistantContent = callDeepSeekChat(settings, requestJson)
        DeepSeekPromptAndParser.parseNoteActionResult(
            action = action,
            rawContent = assistantContent,
            existingTodos = existingTodos,
            nowMillis = nowMillis,
        )
    }

    override suspend fun askWorkspace(
        question: String,
        notes: List<NoteWithTodos>,
        settings: AiSettings,
        nowMillis: Long,
        history: List<WorkspaceChatMessage>,
        focusedNoteIds: Set<Long>,
        onStreamUpdate: ((contentSoFar: String, isThinking: Boolean) -> Unit)?,
    ): WorkspaceQaResult = withContext(Dispatchers.IO) {
        check(settings.isDeepSeekConfigured) { "请先在 AI 设置中填写 DeepSeek API Key" }
        val contexts = toWorkspaceContexts(notes, includeTrashed = true)
        val validIds = contexts.map { it.id }.toSet()
        if (onStreamUpdate != null) {
            val requestJson = DeepSeekPromptAndParser.buildStreamingWorkspaceQaRequestBody(
                question = question,
                notesContext = contexts,
                model = settings.deepSeekModel,
                nowMillis = nowMillis,
                history = history,
                focusedNoteIds = focusedNoteIds,
            )
            val endpoint = DeepSeekPromptAndParser.resolveEndpointUrl(
                baseUrl = settings.deepSeekBaseUrl,
                suffix = "/chat/completions",
            )
            val buffer = StringBuilder()
            postChatSseStream(
                endpoint = endpoint,
                apiKey = settings.deepSeekApiKey.trim(),
                requestJson = requestJson,
                serviceName = "DeepSeek",
            ) { delta ->
                if (delta.contentDelta.isNotEmpty()) {
                    buffer.append(delta.contentDelta)
                    val liveText = DeepSeekPromptAndParser.stripLiveStreamingRefSuffix(buffer.toString())
                    onStreamUpdate(liveText, false)
                } else if (delta.reasoningDelta.isNotEmpty() && buffer.isEmpty()) {
                    onStreamUpdate("", true)
                }
            }
            return@withContext DeepSeekPromptAndParser.parseStreamingWorkspaceQa(
                rawText = buffer.toString(),
                validNoteIds = validIds,
                nowMillis = nowMillis,
            )
        }

        val requestJson = DeepSeekPromptAndParser.buildWorkspaceQaRequestBody(
            question = question,
            notesContext = contexts,
            model = settings.deepSeekModel,
            nowMillis = nowMillis,
            history = history,
            focusedNoteIds = focusedNoteIds,
        )
        val assistantContent = callDeepSeekChat(settings, requestJson)
        DeepSeekPromptAndParser.parseWorkspaceQaResult(
            rawContent = assistantContent,
            validNoteIds = validIds,
            nowMillis = nowMillis,
        )
    }

    override suspend fun generateDailyBrief(
        notes: List<NoteWithTodos>,
        settings: AiSettings,
        nowMillis: Long,
    ): AiMemoDraft = withContext(Dispatchers.IO) {
        check(settings.isDeepSeekConfigured) { "请先在 AI 设置中填写 DeepSeek API Key" }
        val contexts = toWorkspaceContexts(notes)
        val requestJson = DeepSeekPromptAndParser.buildDailyBriefRequestBody(
            notesContext = contexts,
            model = settings.deepSeekModel,
            nowMillis = nowMillis,
        )
        val assistantContent = callDeepSeekChat(settings, requestJson)
        DeepSeekPromptAndParser.parseDraftFromAssistantContent(assistantContent, nowMillis)
    }

    override suspend fun summarizeSelectedNotes(
        notes: List<NoteWithTodos>,
        allTagNames: List<String>,
        settings: AiSettings,
        nowMillis: Long,
    ): AiMemoDraft = withContext(Dispatchers.IO) {
        check(settings.isDeepSeekConfigured) { "请先在 AI 设置中填写 DeepSeek API Key" }
        val contexts = toWorkspaceContexts(notes)
        val requestJson = DeepSeekPromptAndParser.buildBatchSummarizeRequestBody(
            notesContext = contexts,
            allTagNames = allTagNames,
            model = settings.deepSeekModel,
            nowMillis = nowMillis,
        )
        val assistantContent = callDeepSeekChat(settings, requestJson)
        DeepSeekPromptAndParser.parseDraftFromAssistantContent(assistantContent, nowMillis)
    }

    override suspend fun suggestBatchTags(
        notes: List<NoteWithTodos>,
        allTagNames: List<String>,
        settings: AiSettings,
    ): List<BatchTagSuggestion> = withContext(Dispatchers.IO) {
        check(settings.isDeepSeekConfigured) { "请先在 AI 设置中填写 DeepSeek API Key" }
        val contexts = toWorkspaceContexts(notes)
        val validIds = contexts.map { it.id }.toSet()
        val requestJson = DeepSeekPromptAndParser.buildBatchAutoTagRequestBody(
            notesContext = contexts,
            allTagNames = allTagNames,
            model = settings.deepSeekModel,
        )
        val assistantContent = callDeepSeekChat(settings, requestJson)
        DeepSeekPromptAndParser.parseBatchAutoTagResult(assistantContent, validIds)
    }

    override suspend fun analyzeImageBytes(
        imageBytes: ByteArray,
        mimeType: String,
        prompt: String,
        settings: AiSettings,
    ): String = withContext(Dispatchers.IO) {
        check(settings.isVisionConfigured) { "请先在 AI 设置中填写图片识图（Vision）API Key" }
        require(imageBytes.isNotEmpty()) { "图片数据为空，无法识别" }
        require(imageBytes.size <= MAX_VISION_IMAGE_BYTES) { "图片编码后体积过大，请选择较小的图片" }

        val endpoint = DeepSeekPromptAndParser.resolveEndpointUrl(
            baseUrl = settings.visionBaseUrl,
            suffix = "/chat/completions",
        )
        val base64 = Base64.getEncoder().encodeToString(imageBytes)
        val requestJson = DeepSeekPromptAndParser.buildVisionOcrRequestBody(
            imageBase64 = base64,
            mimeType = mimeType,
            model = settings.visionModel,
            prompt = prompt,
        )
        val responseBody = postChatJson(
            endpoint = endpoint,
            apiKey = settings.visionApiKey.trim(),
            requestJson = requestJson,
            serviceName = "图片识图",
        )
        DeepSeekPromptAndParser.extractAssistantContentFromChatResponse(responseBody).trim()
    }

    override suspend fun extractMemoDraftFromImage(
        imageBytes: ByteArray,
        mimeType: String,
        hint: String,
        existingTagNames: List<String>,
        settings: AiSettings,
        nowMillis: Long,
    ): AiMemoDraft = withContext(Dispatchers.IO) {
        check(settings.isVisionConfigured) { "请先在 AI 设置中填写图片识图（Vision）API Key" }
        require(imageBytes.isNotEmpty()) { "图片数据为空，无法识别" }
        require(imageBytes.size <= MAX_VISION_IMAGE_BYTES) { "图片编码后体积过大，请选择较小的图片" }

        val endpoint = DeepSeekPromptAndParser.resolveEndpointUrl(
            baseUrl = settings.visionBaseUrl,
            suffix = "/chat/completions",
        )
        val base64 = Base64.getEncoder().encodeToString(imageBytes)
        val requestJson = DeepSeekPromptAndParser.buildVisionMemoDraftRequestBody(
            imageBase64 = base64,
            mimeType = mimeType,
            model = settings.visionModel,
            hint = hint,
            existingTagNames = existingTagNames,
            nowMillis = nowMillis,
        )
        val responseBody = postChatJson(
            endpoint = endpoint,
            apiKey = settings.visionApiKey.trim(),
            requestJson = requestJson,
            serviceName = "图片识图",
        )
        val content = DeepSeekPromptAndParser.extractAssistantContentFromChatResponse(responseBody).trim()
        DeepSeekPromptAndParser.parseVisionMemoDraft(content, nowMillis)
    }

    private suspend fun callDeepSeekChat(
        settings: AiSettings,
        requestJson: String,
    ): String {
        val endpoint = DeepSeekPromptAndParser.resolveEndpointUrl(
            baseUrl = settings.deepSeekBaseUrl,
            suffix = "/chat/completions",
        )
        val responseBody = postChatJson(
            endpoint = endpoint,
            apiKey = settings.deepSeekApiKey.trim(),
            requestJson = requestJson,
            serviceName = "DeepSeek",
        )
        return DeepSeekPromptAndParser.extractAssistantContentFromChatResponse(responseBody)
    }

    private fun openChatPostConnection(
        endpoint: String,
        apiKey: String,
        acceptHeader: String? = null,
    ): HttpURLConnection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = CONNECT_TIMEOUT_MS
        readTimeout = READ_TIMEOUT_MS
        doInput = true
        doOutput = true
        useCaches = false
        setRequestProperty("Authorization", "Bearer $apiKey")
        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        if (acceptHeader != null) {
            setRequestProperty("Accept", acceptHeader)
        }
    }

    private suspend fun <T> withCancellableConnection(
        connection: HttpURLConnection,
        block: suspend (HttpURLConnection) -> T,
    ): T {
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            runCatching { connection.disconnect() }
        }
        return try {
            block(connection)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            cancelHandle?.dispose()
            runCatching { connection.disconnect() }
        }
    }

    private suspend fun postChatJson(
        endpoint: String,
        apiKey: String,
        requestJson: String,
        serviceName: String,
    ): String {
        val connection = openChatPostConnection(endpoint, apiKey)
        return withCancellableConnection(connection) {
            connection.outputStream.use { out ->
                out.write(requestJson.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val code = connection.responseCode
            val body = readResponseBody(connection, code)
            if (code !in 200..299) {
                throw IllegalStateException(formatHttpError(serviceName, code, body))
            }
            body
        }
    }

    private suspend fun postChatSseStream(
        endpoint: String,
        apiKey: String,
        requestJson: String,
        serviceName: String,
        onDelta: (SseDelta) -> Unit,
    ) {
        val connection = openChatPostConnection(endpoint, apiKey, acceptHeader = "text/event-stream")
        withCancellableConnection(connection) {
            connection.outputStream.use { out ->
                out.write(requestJson.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                val body = readResponseBody(connection, code)
                throw IllegalStateException(formatHttpError(serviceName, code, body))
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    val parsed = DeepSeekPromptAndParser.parseSseLine(line) ?: continue
                    if (parsed.isDone) break
                    onDelta(parsed)
                }
            }
        }
    }

    private fun toWorkspaceContexts(
        notes: List<NoteWithTodos>,
        includeTrashed: Boolean = false,
    ): List<WorkspaceNoteContext> =
        notes.filter { includeTrashed || !it.note.isTrashed }
            .map { item ->
                WorkspaceNoteContext(
                    id = item.note.id,
                    title = item.note.title,
                    body = item.note.body,
                    todos = item.todos
                        .sortedWith(compareBy({ it.position }, { it.id }))
                        .map { todo ->
                            val mark = if (todo.isDone) "[已完成]" else "[未完成]"
                            "$mark ${todo.text.ifBlank { "未命名待办" }}"
                        },
                    tags = item.tags.map { it.name },
                    isPinned = item.note.isPinned,
                    reminderAt = item.note.reminderAt?.takeIf { !item.note.reminderDone },
                    updatedAt = item.note.updatedAt,
                    isTrashed = item.note.isTrashed,
                    isArchived = item.note.isArchived,
                )
            }

    private fun writeFormField(
        out: DataOutputStream,
        boundary: String,
        name: String,
        value: String,
    ) {
        val header = "--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(value.toByteArray(Charsets.UTF_8))
        out.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun writeFilePart(
        out: DataOutputStream,
        boundary: String,
        fieldName: String,
        fileName: String,
        contentType: String,
        file: File,
    ) {
        val header = buildString {
            append("--$boundary\r\n")
            append("Content-Disposition: form-data; name=\"$fieldName\"; filename=\"$fileName\"\r\n")
            append("Content-Type: $contentType\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        file.inputStream().use { input ->
            input.copyTo(out)
        }
        out.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun readResponseBody(connection: HttpURLConnection, code: Int): String {
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        return stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
    }

    private fun formatHttpError(serviceName: String, code: Int, body: String): String {
        val apiMessage = runCatching {
            val map = MemoBackupCodec.parseJsonValue(body) as? Map<*, *>
            val errorMap = map?.get("error") as? Map<*, *>
            (errorMap?.get("message") as? String ?: map?.get("message") as? String)?.trim()
        }.getOrNull().orEmpty()

        val hint = when (code) {
            401, 403 -> "$serviceName API Key 无效或无权限（HTTP $code）"
            402 -> "$serviceName 账户余额不足（HTTP 402）"
            404 -> "$serviceName 接口路径不存在，请检查 Base URL（HTTP 404）"
            429 -> "$serviceName 请求过于频繁，请稍后重试（HTTP 429）"
            in 500..599 -> "$serviceName 服务暂时不可用（HTTP $code）"
            else -> "$serviceName 请求失败（HTTP $code）"
        }
        return if (apiMessage.isNotEmpty()) "$hint：$apiMessage" else hint
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val MAX_AUDIO_FILE_BYTES = 25L * 1024L * 1024L
        private const val MAX_VISION_IMAGE_BYTES = 10 * 1024 * 1024
    }
}
