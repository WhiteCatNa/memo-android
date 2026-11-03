package com.example.memoapp.ai

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

private const val MAX_RESPONSE_BYTES = 512L * 1024

class AiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build(),
) {
    suspend fun generate(
        settings: AiSettings,
        title: String,
        body: String,
        action: AiAction,
    ): AiResult {
        val payload = aiPayload(settings, title, body, action)
        val request = Request.Builder()
            .url(settings.endpoint())
            .header("Authorization", "Bearer ${settings.apiKey.trim()}")
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val raw = client.newCall(request).awaitText()
        return withContext(Dispatchers.Default) {
        val content = try {
            JSONObject(raw).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
        } catch (_: Exception) {
            throw AiException("服务未返回可用的文字结果，请检查模型是否支持 Chat Completions。")
        }
        parseAiResult(action, content)
        }
    }
}

private suspend fun Call.awaitText(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, exception: IOException) {
            if (continuation.isActive) {
                continuation.resumeWith(Result.failure(AiException("请求未完成，请检查网络或服务地址后重试。")))
            }
        }

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching {
                response.use {
                    if (!it.isSuccessful) {
                        throw AiException(when (it.code) {
                            401, 403 -> "密钥无效或没有该模型的访问权限。"
                            404 -> "接口或模型不存在，请检查服务地址和模型名称。"
                            429 -> "请求过于频繁或额度不足，请稍后重试。"
                            in 300..399 -> "服务要求重定向。为保护密钥，请直接填写最终 HTTPS 接口地址。"
                            in 500..599 -> "AI 服务暂时不可用，请稍后重试。"
                            else -> "AI 服务拒绝了请求，请检查接口与模型配置。"
                        })
                    }
                    val body = it.body ?: throw AiException("AI 服务返回了空结果。")
                    if (body.contentLength() > MAX_RESPONSE_BYTES) throw AiException("AI 返回内容过长，请重试。")
                    val source = body.source()
                    if (source.request(MAX_RESPONSE_BYTES + 1)) throw AiException("AI 返回内容过长，请重试。")
                    source.readUtf8()
                }
            }.recoverCatching { exception ->
                if (exception is AiException) throw exception
                throw AiException("读取 AI 结果失败，请检查网络后重试。")
            }
            if (continuation.isActive) continuation.resumeWith(result)
        }
    })
}
