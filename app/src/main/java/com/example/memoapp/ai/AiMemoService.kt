package com.example.memoapp.ai

import com.example.memoapp.data.MemoBackupCodec
import com.example.memoapp.data.NoteWithTodos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.net.ConnectException
import java.net.HttpRetryException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException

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
 * 针对幂等非流式请求内置有限次瞬时故障重试（指数退避 + 抖动 + Retry-After 上限保护），
 * 并将底层 HTTP/网络错误映射为可执行的中文提示（绝不泄露密钥）。
 */
class HttpAiMemoService internal constructor(
    private val disconnectOnCancel: (HttpURLConnection) -> Unit = Companion::scheduleDisconnectOffThread,
) : AiMemoService {
    constructor() : this(Companion::scheduleDisconnectOffThread)

    internal class RetryableHttpException(
        val statusCode: Int,
        val retryAfterHeader: String?,
        message: String,
    ) : IllegalStateException(message)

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
        val cleanApiKey = sanitizeAndValidateApiKey(settings.sttApiKey)
        executeWithRetry(serviceName = "语音转写", secretKey = cleanApiKey) {
            val boundary = "----MemoBoundary${UUID.randomUUID().toString().replace("-", "")}"
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                doInput = true
                doOutput = true
                useCaches = false
                setChunkedStreamingMode(AUDIO_UPLOAD_CHUNK_BYTES)
                setRequestProperty("Authorization", "Bearer $cleanApiKey")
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
                    val errorMsg = formatHttpError("语音转写", code, body, cleanApiKey)
                    if (isRetryableHttpStatus(code)) {
                        throw RetryableHttpException(code, connection.getHeaderField("Retry-After"), errorMsg)
                    }
                    throw IllegalStateException(errorMsg)
                }
                DeepSeekPromptAndParser.extractTranscriptionText(body)
            }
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
    ): HttpURLConnection {
        val cleanApiKey = sanitizeAndValidateApiKey(apiKey)
        return (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            doInput = true
            doOutput = true
            useCaches = false
            setRequestProperty("Authorization", "Bearer $cleanApiKey")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            if (acceptHeader != null) {
                setRequestProperty("Accept", acceptHeader)
            }
        }
    }

    private suspend fun <T> withCancellableConnection(
        connection: HttpURLConnection,
        block: suspend (HttpURLConnection) -> T,
    ): T = coroutineScope {
        val finished = AtomicBoolean(false)
        val cancelWatcher = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (!finished.get()) {
                    disconnectOnCancel(connection)
                }
            }
        }
        try {
            val result = block(connection)
            finished.set(true)
            result
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            finished.set(true)
            cancelWatcher.cancel()
            runCatching { connection.disconnect() }
        }
    }

    private suspend fun postChatJson(
        endpoint: String,
        apiKey: String,
        requestJson: String,
        serviceName: String,
    ): String {
        val cleanApiKey = sanitizeAndValidateApiKey(apiKey)
        return executeWithRetry(serviceName = serviceName, secretKey = cleanApiKey) {
            val connection = openChatPostConnection(endpoint, cleanApiKey)
            withCancellableConnection(connection) {
                connection.outputStream.use { out ->
                    out.write(requestJson.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                val code = connection.responseCode
                val body = readResponseBody(connection, code)
                if (code !in 200..299) {
                    val errorMsg = formatHttpError(serviceName, code, body, cleanApiKey)
                    if (isRetryableHttpStatus(code)) {
                        throw RetryableHttpException(code, connection.getHeaderField("Retry-After"), errorMsg)
                    }
                    throw IllegalStateException(errorMsg)
                }
                body
            }
        }
    }

    private suspend fun postChatSseStream(
        endpoint: String,
        apiKey: String,
        requestJson: String,
        serviceName: String,
        onDelta: (SseDelta) -> Unit,
    ) {
        val cleanApiKey = sanitizeAndValidateApiKey(apiKey)
        val connection = openSseStreamConnectionWithRetry(
            endpoint = endpoint,
            cleanApiKey = cleanApiKey,
            requestJson = requestJson,
            serviceName = serviceName,
        )
        try {
            withCancellableConnection(connection) {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val coroutineCtx = currentCoroutineContext()
                    consumeSseStream(
                        reader = reader,
                        onCheckActive = { coroutineCtx.ensureActive() },
                        onDelta = onDelta,
                    )
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (io: IOException) {
            currentCoroutineContext().ensureActive()
            throw wrapNetworkException(serviceName, io, cleanApiKey)
        } catch (e: IllegalStateException) {
            val rawMessage = e.message.orEmpty()
            val sanitized = sanitizeErrorText(rawMessage, cleanApiKey)
            if (sanitized != rawMessage || hasSensitiveMessageInChain(e, cleanApiKey)) {
                throw IllegalStateException(sanitized)
            }
            throw e
        }
    }

    internal suspend fun openSseStreamConnectionWithRetry(
        endpoint: String,
        cleanApiKey: String,
        requestJson: String,
        serviceName: String,
        maxRetries: Int = MAX_TRANSIENT_RETRIES,
        baseDelayMs: Long = BASE_RETRY_DELAY_MS,
    ): HttpURLConnection = executeWithRetry(
        serviceName = serviceName,
        secretKey = cleanApiKey,
        maxRetries = maxRetries,
        baseDelayMs = baseDelayMs,
    ) {
        val connection = openChatPostConnection(endpoint, cleanApiKey, acceptHeader = "text/event-stream")
        var keepConnectionOpen = false
        coroutineScope {
            val finishedOrHandedOff = AtomicBoolean(false)
            val cancelWatcher = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    if (!finishedOrHandedOff.get()) {
                        disconnectOnCancel(connection)
                    }
                }
            }
            try {
                connection.outputStream.use { out ->
                    out.write(requestJson.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val body = readResponseBody(connection, code)
                    val errorMsg = formatHttpError(serviceName, code, body, cleanApiKey)
                    if (isRetryableHttpStatus(code)) {
                        throw RetryableHttpException(code, connection.getHeaderField("Retry-After"), errorMsg)
                    }
                    throw IllegalStateException(errorMsg)
                }
                currentCoroutineContext().ensureActive()
                keepConnectionOpen = true
                finishedOrHandedOff.set(true)
                connection
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                throw e
            } finally {
                finishedOrHandedOff.set(true)
                cancelWatcher.cancel()
                if (!keepConnectionOpen) {
                    runCatching { connection.disconnect() }
                }
            }
        }
    }

    internal suspend fun <T> executeWithRetry(
        serviceName: String,
        secretKey: String?,
        maxRetries: Int = MAX_TRANSIENT_RETRIES,
        baseDelayMs: Long = BASE_RETRY_DELAY_MS,
        block: suspend () -> T,
    ): T {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                return block()
            } catch (c: CancellationException) {
                throw c
            } catch (retryable: RetryableHttpException) {
                if (attempt >= maxRetries) {
                    val safeMessage = sanitizeErrorText(retryable.message.orEmpty(), secretKey)
                        .ifEmpty { "$serviceName 请求失败，请稍后重试" }
                    throw IllegalStateException(safeMessage)
                }
                val waitMs = if (retryable.statusCode == 429) {
                    parseRetryAfterMillis(retryable.retryAfterHeader)
                        ?: computeBackoffDelayMillis(attempt, baseDelayMs)
                } else {
                    computeBackoffDelayMillis(attempt, baseDelayMs)
                }
                delay(waitMs)
                attempt++
            } catch (io: IOException) {
                currentCoroutineContext().ensureActive()
                if (!isTransientIoException(io) || attempt >= maxRetries) {
                    throw wrapNetworkException(serviceName, io, secretKey)
                }
                delay(computeBackoffDelayMillis(attempt, baseDelayMs))
                attempt++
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
        val declaredLength = connection.contentLengthLong
        if (declaredLength > MAX_RESPONSE_BODY_BYTES) {
            throw IllegalStateException("AI 接口响应体超过 ${MAX_RESPONSE_BODY_BYTES / (1024 * 1024)}MB 安全上限")
        }
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        return stream?.use { readBoundedUtf8(it, MAX_RESPONSE_BODY_BYTES) }.orEmpty()
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val MAX_AUDIO_FILE_BYTES = 25L * 1024L * 1024L
        private const val MAX_VISION_IMAGE_BYTES = 10 * 1024 * 1024
        private const val MAX_TRANSIENT_RETRIES = 2
        private const val BASE_RETRY_DELAY_MS = 600L
        private const val MIN_RETRY_DELAY_MS = 250L
        private const val MAX_RETRY_AFTER_MS = 10_000L

        private val bearerSecretRegex = Regex("Bearer\\s+[^\\s,;\"']+", RegexOption.IGNORE_CASE)
        private val skSecretRegex = Regex("\\bsk-[A-Za-z0-9_-]{6,}\\b")

        internal const val AUDIO_UPLOAD_CHUNK_BYTES = 64 * 1024
        internal const val MAX_RESPONSE_BODY_BYTES = 10 * 1024 * 1024
        internal const val MAX_SSE_LINE_CHARS = 512 * 1024
        internal const val MAX_SSE_TOTAL_CHARS = 10 * 1024 * 1024
        internal const val MAX_SSE_BUFFER_CHARS = 2 * 1024 * 1024

        internal fun sanitizeAndValidateApiKey(rawKey: String): String {
            val trimmed = rawKey.trim()
            require(trimmed.isNotEmpty()) { "API Key 不能为空" }
            require(trimmed.all { ch -> ch.code in 0x21..0x7E }) {
                "API Key 包含空格、换行或非 ASCII 字符，请检查设置"
            }
            return trimmed
        }

        internal fun isRetryableHttpStatus(code: Int): Boolean =
            code == 429 || code == 502 || code == 503 || code == 504

        internal fun isTransientIoException(error: IOException): Boolean =
            error !is FileNotFoundException &&
                error !is MalformedURLException &&
                error !is ProtocolException &&
                error !is HttpRetryException

        internal fun parseRetryAfterMillis(
            headerValue: String?,
            nowMillis: Long = System.currentTimeMillis(),
        ): Long? {
            val clean = headerValue?.trim().orEmpty()
            if (clean.isEmpty()) return null
            clean.toLongOrNull()?.let { seconds ->
                return (seconds.coerceAtLeast(0L) * 1_000L)
                    .coerceIn(MIN_RETRY_DELAY_MS, MAX_RETRY_AFTER_MS)
            }
            val parsedEpochMillis = runCatching {
                ZonedDateTime.parse(clean, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull() ?: return null
            return (parsedEpochMillis - nowMillis)
                .coerceIn(MIN_RETRY_DELAY_MS, MAX_RETRY_AFTER_MS)
        }

        internal fun computeBackoffDelayMillis(
            attempt: Int,
            baseDelayMs: Long = BASE_RETRY_DELAY_MS,
        ): Long {
            val expDelay = baseDelayMs * (1L shl attempt.coerceIn(0, 4))
            val jitterBound = (baseDelayMs / 2L).coerceAtLeast(1L) + 1L
            val jitter = ThreadLocalRandom.current().nextLong(0L, jitterBound)
            return (expDelay + jitter).coerceAtMost(MAX_RETRY_AFTER_MS)
        }

        internal fun sanitizeErrorText(raw: String, secretKey: String? = null): String {
            var sanitized = raw.trim()
            if (sanitized.isEmpty()) return ""
            val cleanSecret = secretKey?.trim().orEmpty()
            if (cleanSecret.length >= 4) {
                sanitized = sanitized.replace(cleanSecret, "***")
            }
            sanitized = sanitized
                .replace(bearerSecretRegex, "Bearer ***")
                .replace(skSecretRegex, "sk-***")
            return sanitized
        }

        private fun hasSensitiveMessageInChain(error: Throwable, secretKey: String?): Boolean {
            val visited = mutableSetOf<Throwable>()
            val queue = ArrayDeque<Throwable>()
            queue.add(error)
            var inspected = 0
            while (queue.isNotEmpty() && inspected < 32) {
                val current = queue.removeFirst()
                if (!visited.add(current)) continue
                inspected++
                val msg = current.message.orEmpty()
                if (msg.isNotEmpty() && sanitizeErrorText(msg, secretKey) != msg.trim()) {
                    return true
                }
                current.cause?.let { queue.add(it) }
                current.suppressedExceptions.forEach { queue.add(it) }
            }
            return false
        }

        internal fun formatHttpError(
            serviceName: String,
            code: Int,
            body: String,
            secretKey: String? = null,
        ): String {
            val rawApiMessage = runCatching {
                val map = MemoBackupCodec.parseJsonValue(body) as? Map<*, *>
                val errorMap = map?.get("error") as? Map<*, *>
                (errorMap?.get("message") as? String ?: map?.get("message") as? String)?.trim()
            }.getOrNull().orEmpty()
            val apiMessage = sanitizeErrorText(rawApiMessage, secretKey).take(160)

            val hint = when (code) {
                in 300..399 -> "$serviceName 接口返回重定向（HTTP $code），出于安全策略已拦截，请在 AI 设置中直接填写最终 HTTPS 接口地址"
                400 -> "$serviceName 请求参数异常，请检查模型名称或输入内容（HTTP 400）"
                401 -> "$serviceName API Key 无效或已失效，请前往 AI 设置检查密钥（HTTP 401）"
                402 -> "$serviceName 账户余额不足，请检查服务商账户配额（HTTP 402）"
                403 -> "$serviceName 无权限访问该接口或模型，请检查 API Key 权限（HTTP 403）"
                404 -> "$serviceName 接口路径或模型不存在，请检查 Base URL 与模型配置（HTTP 404）"
                429 -> "$serviceName 请求频繁，请稍后重试（HTTP 429）"
                502, 503, 504 -> "$serviceName 服务网关暂时不可用，请稍后重试（HTTP $code）"
                in 500..599 -> "$serviceName 服务暂时不可用，请稍后重试（HTTP $code）"
                else -> "$serviceName 请求失败（HTTP $code）"
            }
            return if (apiMessage.isNotEmpty()) "$hint：$apiMessage" else hint
        }

        internal fun wrapNetworkException(
            serviceName: String,
            error: IOException,
            secretKey: String? = null,
        ): IllegalStateException {
            val guidance = when (error) {
                is SocketTimeoutException -> "$serviceName 网络超时，可点击重试"
                is UnknownHostException -> "无法连接 $serviceName 服务器，请检查网络或 Base URL 设置"
                is ConnectException -> "连接 $serviceName 服务器失败，请检查网络或代理设置后重试"
                is SSLException -> "$serviceName 安全连接失败，请检查系统时间或接口地址"
                else -> {
                    val detail = sanitizeErrorText(error.message.orEmpty(), secretKey).take(80)
                    if (detail.isNotEmpty() && !detail.contains("Bearer", ignoreCase = true)) {
                        "$serviceName 网络连接中断，可点击重试（$detail）"
                    } else {
                        "$serviceName 网络连接中断，可点击重试"
                    }
                }
            }
            return IllegalStateException(guidance)
        }

        internal fun readBoundedUtf8(
            stream: InputStream,
            maxBytes: Int = MAX_RESPONSE_BODY_BYTES,
        ): String {
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    val limitDesc = if (maxBytes >= 1024 * 1024) {
                        "${maxBytes / (1024 * 1024)}MB"
                    } else {
                        "${maxBytes}B"
                    }
                    throw IllegalStateException("AI 接口响应体超过 $limitDesc 安全上限")
                }
                out.write(buffer, 0, read)
            }
            return String(out.toByteArray(), Charsets.UTF_8)
        }

        internal fun readLineBounded(
            reader: Reader,
            maxLineChars: Int = MAX_SSE_LINE_CHARS,
        ): String? {
            val line = StringBuilder()
            var sawAny = false
            while (true) {
                val chInt = reader.read()
                if (chInt == -1) {
                    return if (sawAny) line.toString() else null
                }
                sawAny = true
                val ch = chInt.toChar()
                if (ch == '\n') {
                    return line.toString()
                }
                if (ch == '\r') {
                    if (reader.markSupported()) {
                        reader.mark(1)
                        val next = reader.read()
                        if (next != '\n'.code && next != -1) {
                            reader.reset()
                        }
                    }
                    return line.toString()
                }
                if (line.length >= maxLineChars) {
                    throw IllegalStateException("AI 流式单行响应超过安全上限")
                }
                line.append(ch)
            }
        }

        internal const val DISCONNECT_THREAD_NAME_PREFIX = "ai-http-disconnect"

        private val disconnectExecutor: ExecutorService = Executors.newFixedThreadPool(2) { runnable ->
            Thread(runnable, "$DISCONNECT_THREAD_NAME_PREFIX-worker").apply { isDaemon = true }
        }

        internal fun scheduleDisconnectOffThread(connection: HttpURLConnection) {
            runCatching {
                disconnectExecutor.execute {
                    runCatching { connection.disconnect() }
                }
            }
        }

        internal fun consumeSseStream(
            reader: Reader,
            maxLineChars: Int = MAX_SSE_LINE_CHARS,
            maxTotalChars: Int = MAX_SSE_TOTAL_CHARS,
            maxContentChars: Int = MAX_SSE_BUFFER_CHARS,
            onCheckActive: () -> Unit = {},
            onDelta: (SseDelta) -> Unit,
        ) {
            var totalReadChars = 0L
            var totalContentChars = 0L
            while (true) {
                onCheckActive()
                val line = readLineBounded(reader, maxLineChars) ?: break
                totalReadChars += line.length + 1
                if (totalReadChars > maxTotalChars) {
                    throw IllegalStateException("AI 流式响应总体积超过安全上限")
                }
                val parsed = DeepSeekPromptAndParser.parseSseLine(line) ?: continue
                if (parsed.isDone) break
                totalContentChars += parsed.contentDelta.length
                if (totalContentChars > maxContentChars) {
                    throw IllegalStateException("AI 流式返回内容超过安全上限")
                }
                onDelta(parsed)
            }
        }
    }
}
