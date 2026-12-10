package com.example.memoapp.ai

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * 基于 Android 系统语音合成引擎 (`TextToSpeech`) 的免密钥本地「说话 / 朗读」控制器：
 * - 自动绑定系统中文语音引擎（如 OPPO/OnePlus `com.oplus.ttsaccessibilityengine`）；
 * - 若引擎仍在异步初始化时用户点击朗读，会暂存待播文本并在就绪后立即开播；
 * - 实时暴露 `isReady`、`isSpeaking`、`speakingId`、`lastError` 供 Compose UI 驱动交互。
 */
class AiSpeechSpeaker(
    context: Context,
) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private val _isReady = MutableStateFlow(false)
    private val _isSpeaking = MutableStateFlow(false)
    private val _speakingId = MutableStateFlow<String?>(null)
    private val _lastError = MutableStateFlow<String?>(null)

    val isReady: StateFlow<Boolean> = _isReady
    val isSpeaking: StateFlow<Boolean> = _isSpeaking
    val speakingId: StateFlow<String?> = _speakingId
    val lastError: StateFlow<String?> = _lastError

    private var tts: TextToSpeech? = null
    private var isShutDown = false
    private var pendingUtterance: PendingSpeech? = null

    private data class PendingSpeech(
        val speakableText: String,
        val utteranceId: String,
        val speechRate: Float,
    )

    init {
        tts = runCatching { TextToSpeech(appContext, this) }.getOrElse { err ->
            _lastError.value = err.message ?: "无法初始化系统语音朗读引擎"
            null
        }
    }

    override fun onInit(status: Int) {
        if (isShutDown) return
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            _isReady.value = false
            _lastError.value = "系统尚未启用语音朗读引擎，请在系统设置「文字转语音」中开启"
            pendingUtterance = null
            return
        }

        val candidates = listOf(Locale.SIMPLIFIED_CHINESE, Locale.CHINESE, Locale.getDefault())
        var languageReady = false
        for (locale in candidates) {
            val res = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                languageReady = true
                break
            }
        }
        if (!languageReady) {
            _lastError.value = "系统中文语音包未就绪，请检查系统语音合成设置"
        } else {
            _lastError.value = null
        }

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
                _speakingId.value = utteranceId
            }

            override fun onDone(utteranceId: String?) {
                if (_speakingId.value == utteranceId || utteranceId == null) {
                    _isSpeaking.value = false
                    _speakingId.value = null
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _isSpeaking.value = false
                _speakingId.value = null
                _lastError.value = "语音朗读播放失败"
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking.value = false
                _speakingId.value = null
                _lastError.value = "语音朗读播放失败（错误码 $errorCode）"
            }
        })

        _isReady.value = true
        pendingUtterance?.let { pending ->
            pendingUtterance = null
            playNow(engine, pending.speakableText, pending.utteranceId, pending.speechRate)
        }
    }

    fun speak(
        rawMarkdown: String,
        utteranceId: String = "speech_${System.currentTimeMillis()}",
        speechRate: Float = AiSettings.DEFAULT_TTS_SPEECH_RATE,
    ): Boolean {
        val speakable = SpeechTextSanitizer.toSpeakableText(rawMarkdown)
        if (speakable.isBlank()) {
            _lastError.value = "没有可朗读的文字内容"
            return false
        }
        _lastError.value = null
        val normalizedRate = speechRate.coerceIn(0.6f, 1.8f)

        val engine = tts
        if (engine == null) {
            _lastError.value = "系统语音引擎不可用"
            return false
        }

        if (!_isReady.value) {
            pendingUtterance = PendingSpeech(speakable, utteranceId, normalizedRate)
            _speakingId.value = utteranceId
            return true
        }

        return playNow(engine, speakable, utteranceId, normalizedRate)
    }

    private fun playNow(
        engine: TextToSpeech,
        speakable: String,
        utteranceId: String,
        speechRate: Float,
    ): Boolean {
        runCatching { engine.setSpeechRate(speechRate) }
        val params = Bundle()
        val result = runCatching {
            engine.speak(speakable, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        }.getOrDefault(TextToSpeech.ERROR)
        if (result == TextToSpeech.ERROR) {
            _isSpeaking.value = false
            _speakingId.value = null
            _lastError.value = "无法触发语音播放，请检查系统语音引擎设置"
            return false
        }
        _isSpeaking.value = true
        _speakingId.value = utteranceId
        return true
    }

    fun stop() {
        pendingUtterance = null
        runCatching { tts?.stop() }
        _isSpeaking.value = false
        _speakingId.value = null
    }

    fun shutdown() {
        isShutDown = true
        pendingUtterance = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _isReady.value = false
        _isSpeaking.value = false
        _speakingId.value = null
    }
}
