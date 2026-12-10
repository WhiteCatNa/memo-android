package com.example.memoapp.ai

/**
 * 语音转文字接口预设，兼容 OpenAI `/audio/transcriptions` 协议。
 */
data class SttPreset(
    val label: String,
    val baseUrl: String,
    val model: String,
)

/**
 * 图片多模态识图（OCR / 图文理解）接口预设，兼容 OpenAI `/chat/completions` 多模态协议。
 */
data class VisionPreset(
    val label: String,
    val baseUrl: String,
    val model: String,
)

/**
 * DeepSeek 对话模型与可选语音转写（STT）、图片识图（Vision）接口配置。
 * 所有密钥仅保存在应用本地私有目录，不随 `.zip` 备份或系统云备份导出。
 */
data class AiSettings(
    val deepSeekApiKey: String = "",
    val deepSeekBaseUrl: String = DEFAULT_DEEPSEEK_BASE_URL,
    val deepSeekModel: String = DEFAULT_DEEPSEEK_MODEL,
    val sttBaseUrl: String = DEFAULT_STT_BASE_URL,
    val sttApiKey: String = "",
    val sttModel: String = DEFAULT_STT_MODEL,
    val visionBaseUrl: String = DEFAULT_VISION_BASE_URL,
    val visionApiKey: String = "",
    val visionModel: String = DEFAULT_VISION_MODEL,
    val ttsAutoSpeak: Boolean = false,
    val ttsSpeechRate: Float = DEFAULT_TTS_SPEECH_RATE,
    val aiAutoExecuteActions: Boolean = false,
) {
    val isDeepSeekConfigured: Boolean
        get() = deepSeekApiKey.isNotBlank() && deepSeekBaseUrl.isNotBlank()

    val isSttConfigured: Boolean
        get() = sttApiKey.isNotBlank() && sttBaseUrl.isNotBlank() && sttModel.isNotBlank()

    val isVisionConfigured: Boolean
        get() = visionApiKey.isNotBlank() && visionBaseUrl.isNotBlank() && visionModel.isNotBlank()

    companion object {
        const val DEFAULT_DEEPSEEK_BASE_URL = "https://api.deepseek.com"
        const val DEFAULT_DEEPSEEK_MODEL = "deepseek-chat"
        const val DEFAULT_STT_BASE_URL = "https://api.siliconflow.cn/v1"
        const val DEFAULT_STT_MODEL = "FunAudioLLM/SenseVoiceSmall"
        const val DEFAULT_VISION_BASE_URL = "https://api.siliconflow.cn/v1"
        const val DEFAULT_VISION_MODEL = "Qwen/Qwen2.5-VL-7B-Instruct"
        const val DEFAULT_TTS_SPEECH_RATE = 1.05f

        val TTS_SPEED_PRESETS = listOf(
            "舒缓 0.85x" to 0.85f,
            "标准 1.05x" to 1.05f,
            "轻快 1.25x" to 1.25f,
        )

        val DEEPSEEK_MODELS = listOf(
            "deepseek-v4.1-flash-1017",
            "deepseek-v4.1-flash",
            "deepseek-chat",
            "deepseek-reasoner",
        )

        val STT_PRESETS = listOf(
            SttPreset(
                label = "硅基流动 SenseVoice",
                baseUrl = "https://api.siliconflow.cn/v1",
                model = "FunAudioLLM/SenseVoiceSmall",
            ),
            SttPreset(
                label = "Groq Whisper",
                baseUrl = "https://api.groq.com/openai/v1",
                model = "whisper-large-v3-turbo",
            ),
            SttPreset(
                label = "OpenAI Whisper",
                baseUrl = "https://api.openai.com/v1",
                model = "whisper-1",
            ),
        )

        val VISION_PRESETS = listOf(
            VisionPreset(
                label = "硅基流动 Qwen2.5-VL",
                baseUrl = "https://api.siliconflow.cn/v1",
                model = "Qwen/Qwen2.5-VL-7B-Instruct",
            ),
            VisionPreset(
                label = "OpenAI GPT-4o mini",
                baseUrl = "https://api.openai.com/v1",
                model = "gpt-4o-mini",
            ),
        )
    }
}
