package com.example.memoapp

import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.HttpAiMemoService
import com.example.memoapp.ai.NoteAiAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.net.HttpRetryException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class AiMemoServiceSecurityTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun sanitizeAndValidateApiKeyRejectsHeaderInjectionAndControlChars() {
        assertEquals("sk-valid-key-123", HttpAiMemoService.sanitizeAndValidateApiKey("  sk-valid-key-123\n"))

        val invalidKeys = listOf(
            "",
            "   \r\n  ",
            "sk-abc\r\nX-Injected: evil",
            "sk-abc\nX-Injected: evil",
            "sk-abc\rX-Injected: evil",
            "sk-abc\u0000def",
        )
        invalidKeys.forEach { badKey ->
            assertThrows(IllegalArgumentException::class.java) {
                HttpAiMemoService.sanitizeAndValidateApiKey(badKey)
            }
        }
    }

    @Test
    fun readBoundedUtf8EnforcesResponseSizeLimit() {
        val exact = "a".repeat(256)
        assertEquals(
            exact,
            HttpAiMemoService.readBoundedUtf8(ByteArrayInputStream(exact.toByteArray()), maxBytes = 256),
        )

        val oversized = "a".repeat(257)
        assertThrows(IllegalStateException::class.java) {
            HttpAiMemoService.readBoundedUtf8(ByteArrayInputStream(oversized.toByteArray()), maxBytes = 256)
        }
    }

    @Test
    fun consumeSseStreamEnforcesLineTotalAndContentBufferLimits() {
        val validSse = buildString {
            append(": keep-alive\r\n")
            append("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"思考中\"}}]}\r\n")
            append("data: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}\n")
            append("data: {\"choices\":[{\"delta\":{\"content\":\"世界\"}}]}\n")
            append("data: [DONE]\n")
        }
        val collected = StringBuilder()
        var reasoningSeen = false
        HttpAiMemoService.consumeSseStream(
            reader = StringReader(validSse),
            maxLineChars = 256,
            maxTotalChars = 4096,
            maxContentChars = 64,
        ) { delta ->
            if (delta.reasoningDelta.isNotEmpty()) reasoningSeen = true
            collected.append(delta.contentDelta)
        }
        assertTrue(reasoningSeen)
        assertEquals("你好世界", collected.toString())

        // 单行超限应拦截
        val hugeSingleLine = "data: " + "x".repeat(300) + "\n"
        assertThrows(IllegalStateException::class.java) {
            HttpAiMemoService.consumeSseStream(
                reader = StringReader(hugeSingleLine),
                maxLineChars = 128,
                maxTotalChars = 4096,
                maxContentChars = 4096,
            ) {}
        }

        // 总流体积超限应拦截（包括持续 keep-alive 洪泛）
        val keepAliveFlood = ": keep-alive\n".repeat(40)
        assertThrows(IllegalStateException::class.java) {
            HttpAiMemoService.consumeSseStream(
                reader = StringReader(keepAliveFlood),
                maxLineChars = 128,
                maxTotalChars = 200,
                maxContentChars = 4096,
            ) {}
        }

        // 累计内容缓冲超限应拦截
        val contentFlood = (1..5).joinToString("\n") {
            """data: {"choices":[{"delta":{"content":"1234567890"}}]}"""
        } + "\n"
        assertThrows(IllegalStateException::class.java) {
            HttpAiMemoService.consumeSseStream(
                reader = StringReader(contentFlood),
                maxLineChars = 256,
                maxTotalChars = 4096,
                maxContentChars = 25,
            ) {}
        }
    }

    @Test
    fun transcribeAudioUsesChunkedTransferAndRejectsInjectedApiKeyBeforeConnecting() = runTest {
        val hitCount = AtomicInteger(0)
        val seenTransferEncoding = AtomicReference<String?>()
        val seenAuth = AtomicReference<String?>()

        withLoopbackHttpServer(
            onRequest = { headers, _, out ->
                hitCount.incrementAndGet()
                seenTransferEncoding.set(headers["transfer-encoding"])
                seenAuth.set(headers["authorization"])
                val body = """{"text":"测试分块上传成功"}""".toByteArray(Charsets.UTF_8)
                val headerText = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                out.write(headerText.toByteArray(Charsets.US_ASCII))
                out.write(body)
                out.flush()
            },
        ) { baseUrl ->
            val audioFile = File(tempFolder.root, "sample.m4a").apply {
                writeBytes(ByteArray(4096) { 0x42 })
            }
            val service = HttpAiMemoService()

            // 含 CRLF 的 API Key 在发起网络连接前即被拦截
            var injectedErr: IllegalArgumentException? = null
            try {
                service.transcribeAudio(
                    audioFile = audioFile,
                    settings = AiSettings(
                        sttApiKey = "sk-test\r\nX-Injected: bad",
                        sttBaseUrl = baseUrl,
                    ),
                )
            } catch (e: IllegalArgumentException) {
                injectedErr = e
            }
            assertNotNull(injectedErr)
            assertEquals(0, hitCount.get())

            // 正常录音上传应采用 chunked 分块传输
            val transcript = service.transcribeAudio(
                audioFile = audioFile,
                settings = AiSettings(
                    sttApiKey = "sk-valid-stt",
                    sttBaseUrl = baseUrl,
                ),
            )
            assertEquals("测试分块上传成功", transcript)
            assertEquals(1, hitCount.get())
            assertEquals("chunked", seenTransferEncoding.get()?.lowercase())
            assertEquals("Bearer sk-valid-stt", seenAuth.get())
        }
    }

    @Test
    fun chatPostRejectsInjectedApiKeyAndOversizedResponseBody() = runTest {
        val hitCount = AtomicInteger(0)

        withLoopbackHttpServer(
            onRequest = { _, _, out ->
                hitCount.incrementAndGet()
                val oversizedLen = HttpAiMemoService.MAX_RESPONSE_BODY_BYTES + 1024L
                val headerText = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: $oversizedLen\r\nConnection: close\r\n\r\n"
                runCatching {
                    out.write(headerText.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    val chunk = ByteArray(64 * 1024) { 'a'.code.toByte() }
                    var remaining = oversizedLen
                    while (remaining > 0) {
                        val toWrite = minOf(remaining, chunk.size.toLong()).toInt()
                        out.write(chunk, 0, toWrite)
                        remaining -= toWrite
                    }
                    out.flush()
                }
            },
        ) { baseUrl ->
            val service = HttpAiMemoService()

            // 含换行符的 DeepSeek API Key 应在建连前被拦截
            var keyErr: IllegalArgumentException? = null
            try {
                service.testDeepSeekConnection(
                    AiSettings(
                        deepSeekApiKey = "sk-key\r\nEvil: 1",
                        deepSeekBaseUrl = baseUrl,
                    ),
                )
            } catch (e: IllegalArgumentException) {
                keyErr = e
            }
            assertNotNull(keyErr)
            assertEquals(0, hitCount.get())

            // 超过 10MB 响应体上限时应中止并报错
            var sizeErr: IllegalStateException? = null
            try {
                service.testDeepSeekConnection(
                    AiSettings(
                        deepSeekApiKey = "sk-valid",
                        deepSeekBaseUrl = baseUrl,
                    ),
                )
            } catch (e: IllegalStateException) {
                sizeErr = e
            }
            assertNotNull(sizeErr)
            assertTrue(sizeErr!!.message!!.contains("安全上限"))
        }
    }

    @Test
    fun executeWithRetryRecoversFrom503And429AndSucceedsOnThirdAttempt() = runTest {
        val attempts = AtomicInteger(0)
        withLoopbackHttpServer(
            onRequest = { _, _, out ->
                val attempt = attempts.incrementAndGet()
                val (statusLine, extraHeaders, body) = when (attempt) {
                    1 -> Triple(
                        "HTTP/1.1 503 Service Unavailable",
                        "",
                        """{"error":{"message":"upstream temporarily unavailable"}}""",
                    )
                    2 -> Triple(
                        "HTTP/1.1 429 Too Many Requests",
                        "Retry-After: 0\r\n",
                        """{"error":{"message":"rate limit exceeded"}}""",
                    )
                    else -> Triple(
                        "HTTP/1.1 200 OK",
                        "",
                        """{"choices":[{"message":{"role":"assistant","content":"ok"}}]}""",
                    )
                }
                val bytes = body.toByteArray(Charsets.UTF_8)
                val headerText = "$statusLine\r\n${extraHeaders}Content-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                out.write(headerText.toByteArray(Charsets.US_ASCII))
                out.write(bytes)
                out.flush()
            },
        ) { baseUrl ->
            val service = HttpAiMemoService()
            val result = service.testDeepSeekConnection(
                AiSettings(
                    deepSeekApiKey = "sk-retry-test-key",
                    deepSeekBaseUrl = baseUrl,
                    deepSeekModel = "deepseek-chat",
                ),
            )
            assertEquals(3, attempts.get())
            assertEquals("deepseek-chat", result.model)
            assertTrue(result.latencyMs >= 1L)
        }
    }

    @Test
    fun http401FailsImmediatelyWithoutRetryAndMasksApiKeyInException() = runTest {
        val secretKey = "sk-super-secret-leak-check-999"
        val attempts = AtomicInteger(0)
        withLoopbackHttpServer(
            onRequest = { _, _, out ->
                attempts.incrementAndGet()
                val body = """{"error":{"message":"Invalid token Bearer $secretKey for $secretKey"}}"""
                val bytes = body.toByteArray(Charsets.UTF_8)
                val headerText = "HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                out.write(headerText.toByteArray(Charsets.US_ASCII))
                out.write(bytes)
                out.flush()
            },
        ) { baseUrl ->
            val service = HttpAiMemoService()
            var thrown: IllegalStateException? = null
            try {
                service.testDeepSeekConnection(
                    AiSettings(
                        deepSeekApiKey = secretKey,
                        deepSeekBaseUrl = baseUrl,
                    ),
                )
            } catch (e: IllegalStateException) {
                thrown = e
            }
            assertNotNull(thrown)
            assertEquals(1, attempts.get())
            val msg = thrown!!.message.orEmpty()
            assertTrue(msg.contains("401"))
            assertFalse("异常消息绝对不能泄露 API Key", msg.contains(secretKey))
            assertTrue(msg.contains("***"))
        }
    }

    @Test
    fun retryAndErrorSanitizationHelpersEnforceBoundsAndMaskSecrets() {
        assertTrue(HttpAiMemoService.isRetryableHttpStatus(429))
        assertTrue(HttpAiMemoService.isRetryableHttpStatus(502))
        assertTrue(HttpAiMemoService.isRetryableHttpStatus(503))
        assertTrue(HttpAiMemoService.isRetryableHttpStatus(504))
        assertFalse(HttpAiMemoService.isRetryableHttpStatus(400))
        assertFalse(HttpAiMemoService.isRetryableHttpStatus(401))

        assertEquals(250L, HttpAiMemoService.parseRetryAfterMillis("0"))
        assertEquals(3_000L, HttpAiMemoService.parseRetryAfterMillis("3"))
        assertEquals(10_000L, HttpAiMemoService.parseRetryAfterMillis("999"))
        assertNull(HttpAiMemoService.parseRetryAfterMillis("invalid-date"))

        val sanitized = HttpAiMemoService.sanitizeErrorText(
            raw = "Auth failed for Bearer custom-token-abc and sk-1234567890",
            secretKey = "custom-token-abc",
        )
        assertFalse(sanitized.contains("custom-token-abc"))
        assertFalse(sanitized.contains("sk-1234567890"))
        assertTrue(sanitized.contains("Bearer ***"))
        assertTrue(sanitized.contains("sk-***"))
    }

    @Test
    fun cancellationDisconnectsHttpConnectionOffCallerThreadAndUnblocksPromptly() = runBlocking {
        val requestArrived = CountDownLatch(1)
        val releaseServer = CountDownLatch(1)
        val disconnectThreadName = AtomicReference<String?>(null)
        val disconnectedLatch = CountDownLatch(1)

        val service = HttpAiMemoService { conn ->
            HttpAiMemoService.scheduleDisconnectOffThread(
                object : HttpURLConnection(conn.url) {
                    override fun disconnect() {
                        disconnectThreadName.set(Thread.currentThread().name)
                        disconnectedLatch.countDown()
                        conn.disconnect()
                    }

                    override fun usingProxy(): Boolean = conn.usingProxy()
                    override fun connect() = conn.connect()
                },
            )
        }

        val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            runCatching {
                serverSocket.accept().use { client ->
                    client.soTimeout = 10_000
                    val input = BufferedInputStream(client.getInputStream())
                    readAsciiLine(input)
                    requestArrived.countDown()
                    // 故意挂起响应，验证取消后由后台线程主动 disconnect 迅速解阻塞
                    releaseServer.await(10, TimeUnit.SECONDS)
                }
            }
        }
        try {
            val baseUrl = "http://127.0.0.1:${serverSocket.localPort}/v1"
            val deferred = async(Dispatchers.IO) {
                service.testDeepSeekConnection(
                    AiSettings(
                        deepSeekApiKey = "sk-cancel-test-key",
                        deepSeekBaseUrl = baseUrl,
                        deepSeekModel = "deepseek-chat",
                    ),
                )
            }
            assertTrue("请求应到达本地测试服务端", requestArrived.await(5, TimeUnit.SECONDS))

            val cancelCallerThread = Thread.currentThread().name
            val cancelStartMs = System.currentTimeMillis()
            deferred.cancel(CancellationException("user cancelled"))

            assertTrue("取消后应触发后台 disconnect", disconnectedLatch.await(3, TimeUnit.SECONDS))
            var caughtCancel: CancellationException? = null
            try {
                deferred.await()
            } catch (e: CancellationException) {
                caughtCancel = e
            }
            val elapsedMs = System.currentTimeMillis() - cancelStartMs

            assertNotNull("取消的协程应抛出 CancellationException", caughtCancel)
            assertTrue("应快速解阻塞而非等待 60s 读超时，实际耗时=${elapsedMs}ms", elapsedMs < 3_000L)
            val actualDisconnectThread = disconnectThreadName.get().orEmpty()
            assertNotEquals("disconnect 不得同步执行在发起取消的调用线程（避免 Android 主线程 NetworkOnMainThreadException）", cancelCallerThread, actualDisconnectThread)
            assertTrue(
                "disconnect 应在后台守护线程池执行，实际线程=$actualDisconnectThread",
                actualDisconnectThread.startsWith(HttpAiMemoService.DISCONNECT_THREAD_NAME_PREFIX),
            )
        } finally {
            releaseServer.countDown()
            runCatching { serverSocket.close() }
            serverThread.join(1_000)
        }
    }

    @Test
    fun openSseStreamConnectionWithRetryDoesNotInvokeCancelDisconnectOnSuccess() = runBlocking {
        val cancelDisconnectCalls = AtomicInteger(0)
        val service = HttpAiMemoService { conn ->
            cancelDisconnectCalls.incrementAndGet()
            HttpAiMemoService.scheduleDisconnectOffThread(conn)
        }

        withLoopbackHttpServer(
            onRequest = { _, _, out ->
                val body = "data: [DONE]\n\n".toByteArray(Charsets.UTF_8)
                out.write(
                    (
                        "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: text/event-stream; charset=utf-8\r\n" +
                            "Content-Length: ${body.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        ).toByteArray(Charsets.US_ASCII),
                )
                out.write(body)
                out.flush()
            },
        ) { baseUrl ->
            val connection = service.openSseStreamConnectionWithRetry(
                endpoint = "$baseUrl/chat/completions",
                cleanApiKey = "sk-sse-ok-key",
                requestJson = """{"model":"deepseek-chat","stream":true}""",
                serviceName = "DeepSeek",
            )
            try {
                assertEquals(200, connection.responseCode)
                assertEquals("正常建连完成不得误触发取消回调 disconnect", 0, cancelDisconnectCalls.get())
            } finally {
                runCatching { connection.disconnect() }
            }
        }
    }

    @Test
    fun sanitizeAndValidateApiKeyRejectsSpacesAndNonAsciiWithoutLeakingKey() {
        assertEquals(
            "sk-Valid_Key.123+abc/def=456",
            HttpAiMemoService.sanitizeAndValidateApiKey("  sk-Valid_Key.123+abc/def=456  "),
        )

        val invalidKeys = listOf(
            "sk-fake-space 123456",
            "sk-fake-tab\t123456",
            "sk-fake-zwsp\u200B123456",
            "\u200Bsk-fake-leading-123456",
            "sk-fake-nbsp\u00A0123456",
            "sk-fake-中文-123456",
            "sk-fake-del\u007F123456",
        )
        invalidKeys.forEach { badKey ->
            val err = assertThrows(IllegalArgumentException::class.java) {
                HttpAiMemoService.sanitizeAndValidateApiKey(badKey)
            }
            val msg = err.message.orEmpty()
            assertTrue("错误消息应为可读中文提示，实际=$msg", msg.contains("ASCII"))
            assertFalse("错误消息不得泄露原始 API Key", msg.contains(badKey))
            assertFalse("错误消息不得泄露密钥前缀片段", msg.contains("sk-fake-"))
        }
    }

    @Test
    fun httpRedirectsAreNotFollowedForChatStreamAndAudioUpload() = runTest {
        assertFalse(HttpAiMemoService.isRetryableHttpStatus(301))
        assertFalse(HttpAiMemoService.isRetryableHttpStatus(302))
        assertFalse(HttpAiMemoService.isRetryableHttpStatus(307))
        assertFalse(HttpAiMemoService.isRetryableHttpStatus(308))
        assertFalse(HttpAiMemoService.isTransientIoException(HttpRetryException("redirect blocked", 302)))

        val targetHits = AtomicInteger(0)
        val originHits = AtomicInteger(0)

        withLoopbackHttpServer(
            onRequest = { _, _, out ->
                targetHits.incrementAndGet()
                val body = """{"choices":[{"message":{"role":"assistant","content":"redirected"}}]}""".toByteArray(Charsets.UTF_8)
                val headerText = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                out.write(headerText.toByteArray(Charsets.US_ASCII))
                out.write(body)
                out.flush()
            },
        ) { targetBaseUrl ->
            withLoopbackHttpServer(
                onRequest = { _, _, out ->
                    originHits.incrementAndGet()
                    val headerText = "HTTP/1.1 302 Found\r\n" +
                        "Location: $targetBaseUrl/chat/completions\r\n" +
                        "Content-Length: 0\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(headerText.toByteArray(Charsets.US_ASCII))
                    out.flush()
                },
            ) { originBaseUrl ->
                val service = HttpAiMemoService()

                // 1. 普通 Chat JSON 请求禁止跟随 302 重定向
                var chatErr: IllegalStateException? = null
                try {
                    service.testDeepSeekConnection(
                        AiSettings(
                            deepSeekApiKey = "sk-fake-redirect-chat",
                            deepSeekBaseUrl = originBaseUrl,
                        ),
                    )
                } catch (e: IllegalStateException) {
                    chatErr = e
                }
                assertNotNull(chatErr)
                assertTrue(chatErr!!.message.orEmpty().contains("302"))
                assertTrue(chatErr.message.orEmpty().contains("重定向"))
                assertEquals(1, originHits.get())
                assertEquals(0, targetHits.get())

                // 2. 流式 SSE 请求禁止跟随 302 重定向
                originHits.set(0)
                var sseErr: IllegalStateException? = null
                try {
                    service.runNoteAction(
                        action = NoteAiAction.POLISH,
                        title = "标题",
                        body = "正文",
                        existingTodos = emptyList(),
                        existingNoteTags = emptyList(),
                        allTagNames = emptyList(),
                        settings = AiSettings(
                            deepSeekApiKey = "sk-fake-redirect-sse",
                            deepSeekBaseUrl = originBaseUrl,
                        ),
                        onStreamUpdate = { _, _ -> },
                    )
                } catch (e: IllegalStateException) {
                    sseErr = e
                }
                assertNotNull(sseErr)
                assertTrue(sseErr!!.message.orEmpty().contains("302"))
                assertTrue(sseErr.message.orEmpty().contains("重定向"))
                assertEquals(1, originHits.get())
                assertEquals(0, targetHits.get())

                // 3. 分块音频上传请求禁止跟随 302 重定向且不重复上传重试
                originHits.set(0)
                val audioFile = File(tempFolder.root, "redirect_sample.m4a").apply {
                    writeBytes(ByteArray(2048) { 0x33 })
                }
                var sttErr: IllegalStateException? = null
                try {
                    service.transcribeAudio(
                        audioFile = audioFile,
                        settings = AiSettings(
                            sttApiKey = "sk-fake-redirect-stt",
                            sttBaseUrl = originBaseUrl,
                        ),
                    )
                } catch (e: IllegalStateException) {
                    sttErr = e
                }
                assertNotNull(sttErr)
                assertTrue(sttErr!!.message.orEmpty().contains("302"))
                assertTrue(sttErr.message.orEmpty().contains("重定向"))
                assertEquals(1, originHits.get())
                assertEquals(0, targetHits.get())
            }
        }
    }

    @Test
    fun sanitizedExceptionWrappersDoNotLeakApiKeyInMessageCauseOrStackTrace() = runTest {
        val secretKey = "sk-fake-cause-leak-987654"

        // 1. wrapNetworkException 不得将含密钥的原始 IOException 挂为 cause
        val wrappedBearer = HttpAiMemoService.wrapNetworkException(
            serviceName = "DeepSeek",
            error = IOException("proxy failed with Authorization: Bearer $secretKey"),
            secretKey = secretKey,
        )
        assertNull(wrappedBearer.cause)
        assertFalse(wrappedBearer.message.orEmpty().contains(secretKey))
        assertFalse(wrappedBearer.stackTraceToString().contains(secretKey))

        val wrappedInline = HttpAiMemoService.wrapNetworkException(
            serviceName = "DeepSeek",
            error = IOException("tunnel reset for $secretKey"),
            secretKey = secretKey,
        )
        assertNull(wrappedInline.cause)
        assertTrue(wrappedInline.message.orEmpty().contains("***"))
        assertFalse(wrappedInline.message.orEmpty().contains(secretKey))
        assertFalse(wrappedInline.stackTraceToString().contains(secretKey))

        val wrappedNested = HttpAiMemoService.wrapNetworkException(
            serviceName = "DeepSeek",
            error = IOException("outer error", IOException("Bearer $secretKey")),
            secretKey = secretKey,
        )
        assertNull(wrappedNested.cause)
        assertFalse(wrappedNested.stackTraceToString().contains(secretKey))

        // 2. postChatSseStream 捕获到含密钥的 IllegalStateException 时，不得保留原始异常作为 cause
        withLoopbackHttpServer(
            onRequest = { _, _, out ->
                val body = (
                    "data: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}\n\n" +
                        "data: [DONE]\n\n"
                    ).toByteArray(Charsets.UTF_8)
                val headerText = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: text/event-stream; charset=utf-8\r\n" +
                    "Content-Length: ${body.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(headerText.toByteArray(Charsets.US_ASCII))
                out.write(body)
                out.flush()
            },
        ) { baseUrl ->
            val service = HttpAiMemoService()
            val settings = AiSettings(
                deepSeekApiKey = secretKey,
                deepSeekBaseUrl = baseUrl,
            )

            var directErr: IllegalStateException? = null
            try {
                service.runNoteAction(
                    action = NoteAiAction.POLISH,
                    title = "测试",
                    body = "内容",
                    existingTodos = emptyList(),
                    existingNoteTags = emptyList(),
                    allTagNames = emptyList(),
                    settings = settings,
                    onStreamUpdate = { _, _ ->
                        throw IllegalStateException("stream callback error Bearer $secretKey")
                    },
                )
            } catch (e: IllegalStateException) {
                directErr = e
            }
            assertNotNull(directErr)
            val directChain = generateSequence<Throwable>(directErr) { it.cause }.toList()
            assertTrue(directChain.all { it is IllegalStateException && !it.message.orEmpty().contains(secretKey) })
            assertTrue(directErr!!.message.orEmpty().contains("***"))
            assertFalse(directErr.message.orEmpty().contains(secretKey))
            assertFalse(directErr.stackTraceToString().contains(secretKey))

            var nestedCauseErr: IllegalStateException? = null
            try {
                service.runNoteAction(
                    action = NoteAiAction.POLISH,
                    title = "测试",
                    body = "内容",
                    existingTodos = emptyList(),
                    existingNoteTags = emptyList(),
                    allTagNames = emptyList(),
                    settings = settings,
                    onStreamUpdate = { _, _ ->
                        throw IllegalStateException(
                            "outer stream error",
                            RuntimeException("raw token $secretKey"),
                        )
                    },
                )
            } catch (e: IllegalStateException) {
                nestedCauseErr = e
            }
            assertNotNull(nestedCauseErr)
            val nestedChain = generateSequence<Throwable>(nestedCauseErr) { it.cause }.toList()
            assertTrue(
                "原始未脱敏 RuntimeException 不得留在任何异常链层级中",
                nestedChain.none {
                    it::class == RuntimeException::class ||
                        it.message.orEmpty().contains("raw token") ||
                        it.message.orEmpty().contains(secretKey)
                },
            )
            assertFalse(nestedCauseErr!!.message.orEmpty().contains(secretKey))
            assertFalse(nestedCauseErr.stackTraceToString().contains(secretKey))
        }
    }

    private suspend fun withLoopbackHttpServer(
        onRequest: (headers: Map<String, String>, body: ByteArray, out: OutputStream) -> Unit,
        block: suspend (baseUrl: String) -> Unit,
    ) {
        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true) {
            while (!serverSocket.isClosed) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                runCatching {
                    client.soTimeout = 5_000
                    client.use { socket ->
                        val input = BufferedInputStream(socket.getInputStream())
                        val requestLine = readAsciiLine(input) ?: return@use
                        if (requestLine.isBlank()) return@use
                        val headers = linkedMapOf<String, String>()
                        while (true) {
                            val line = readAsciiLine(input) ?: break
                            if (line.isEmpty()) break
                            val colon = line.indexOf(':')
                            if (colon > 0) {
                                val key = line.substring(0, colon).trim().lowercase()
                                val value = line.substring(colon + 1).trim()
                                headers[key] = value
                            }
                        }
                        val body = readRequestBody(input, headers)
                        onRequest(headers, body, socket.getOutputStream())
                    }
                }
            }
        }
        try {
            block("http://127.0.0.1:${serverSocket.localPort}")
        } finally {
            runCatching { serverSocket.close() }
            worker.join(1_000)
        }
    }

    private fun readAsciiLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        var sawAny = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (sawAny) out.toString(Charsets.US_ASCII.name()) else null
            sawAny = true
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString(Charsets.US_ASCII.name())
    }

    private fun readRequestBody(input: InputStream, headers: Map<String, String>): ByteArray {
        val transferEncoding = headers["transfer-encoding"]?.lowercase().orEmpty()
        if (transferEncoding.contains("chunked")) {
            val out = ByteArrayOutputStream()
            while (true) {
                val sizeLine = readAsciiLine(input) ?: break
                val size = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
                if (size == 0) {
                    // 消费末尾 CRLF
                    readAsciiLine(input)
                    break
                }
                val buf = ByteArray(size)
                var readTotal = 0
                while (readTotal < size) {
                    val r = input.read(buf, readTotal, size - readTotal)
                    if (r <= 0) break
                    readTotal += r
                }
                out.write(buf, 0, readTotal)
                readAsciiLine(input)
            }
            return out.toByteArray()
        }
        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        if (contentLength <= 0) return ByteArray(0)
        val buf = ByteArray(contentLength)
        var readTotal = 0
        while (readTotal < contentLength) {
            val r = input.read(buf, readTotal, contentLength - readTotal)
            if (r <= 0) break
            readTotal += r
        }
        return buf.copyOf(readTotal)
    }
}
