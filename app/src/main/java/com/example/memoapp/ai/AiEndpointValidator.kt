package com.example.memoapp.ai

import java.net.URI
import java.net.URISyntaxException

/**
 * AI 接口地址校验与拼接工具：强制要求 HTTPS，仅对本地调试回环地址放行 HTTP。
 */
internal object AiEndpointValidator {

    fun resolveEndpointUrl(baseUrl: String, suffix: String): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        require(cleanBase.isNotEmpty()) { "接口地址不能为空" }
        val uri = try {
            URI(cleanBase)
        } catch (_: URISyntaxException) {
            throw IllegalArgumentException("接口地址格式无效")
        }
        require(uri.rawUserInfo == null) { "接口地址不支持包含认证信息" }
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        require(host.isNotBlank()) { "接口地址缺少有效主机名" }
        val isAllowedLoopback = host == "localhost" || host == "127.0.0.1" || host == "[::1]" || host == "::1"
        val allowed = scheme == "https" || (scheme == "http" && isAllowedLoopback)
        require(allowed) { "接口地址必须以 https:// 开头（本地调试仅允许 localhost / 127.0.0.1 / ::1）" }
        val normalizedSuffix = if (suffix.startsWith("/")) suffix else "/$suffix"
        return if (cleanBase.endsWith(normalizedSuffix)) {
            cleanBase
        } else {
            cleanBase + normalizedSuffix
        }
    }
}
