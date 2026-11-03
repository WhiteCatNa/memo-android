package com.example.memoapp.ai

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: AiClient
    private lateinit var settings: AiSettings

    @Before fun setUp() {
        val certificate = HeldCertificate.Builder()
            .commonName("localhost").addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        server = MockWebServer()
        server.useHttps(serverTls.sslSocketFactory(), false)
        server.start()
        client = AiClient(OkHttpClient.Builder()
            .sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(3, TimeUnit.SECONDS).build())
        settings = AiSettings(baseUrl = server.url("/v1/").toString(), apiKey = "test-secret")
    }

    @After fun tearDown() { server.shutdown() }

    @Test fun sendsExpectedRequestAndParsesPreview() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"{\"text\":\"摘要\"}"}}]}"""))
        assertEquals("摘要", client.generate(settings, "标题", "正文", AiAction.SUMMARY).text)
        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer test-secret", request.getHeader("Authorization"))
        assertFalse(request.body.readUtf8().contains("test-secret"))
    }

    @Test fun sanitizesServerErrors() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("do not display test-secret"))
        try {
            client.generate(settings, "标题", "正文", AiAction.SUMMARY)
            fail("Expected authorization failure")
        } catch (exception: AiException) {
            assertFalse(exception.message!!.contains("test-secret"))
            assertTrue(exception.message!!.contains("密钥"))
        }
    }

    @Test fun refusesRedirectsAndOversizedResponses() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/redirect")))
        try {
            client.generate(settings, "标题", "正文", AiAction.SUMMARY)
            fail("Expected redirect rejection")
        } catch (exception: AiException) {
            assertTrue(exception.message!!.contains("重定向"))
        }
        assertEquals(1, server.requestCount)
        server.enqueue(MockResponse().setBody("x".repeat(512 * 1024 + 1)))
        try {
            client.generate(settings, "标题", "正文", AiAction.SUMMARY)
            fail("Expected response size rejection")
        } catch (exception: AiException) {
            assertTrue(exception.message!!.contains("过长"))
        }
    }

    @Test fun cancelsInFlightCalls() = runBlocking {
        server.enqueue(MockResponse().setBodyDelay(2, TimeUnit.SECONDS).setBody("{}"))
        val request = launch { client.generate(settings, "标题", "正文", AiAction.SUMMARY) }
        kotlinx.coroutines.yield()
        assertNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        withTimeout(1_000) { request.cancelAndJoin() }
        assertTrue(request.isCancelled)
    }
}
