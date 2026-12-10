package com.example.memoapp.ai

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * 轻量级应用内语音录制器：录制 16kHz 单声道 AAC (`.m4a`) 到 `cacheDir/voice_drafts/`，
 * 供 OpenAI 兼容语音转写接口上传使用，并在取消、异常或过短录音时自动清理临时文件。
 */
class VoiceAudioRecorder(
    context: Context,
) {
    private val appContext = context.applicationContext
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): Boolean {
        cancelAndDelete()
        val dir = File(appContext.cacheDir, DRAFT_DIR_NAME).apply { mkdirs() }
        val target = File(dir, "voice_${System.currentTimeMillis()}.m4a")
        val created = createMediaRecorder()
        return try {
            created.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(16_000)
                setAudioEncodingBitRate(48_000)
                setOutputFile(target.absolutePath)
                prepare()
                start()
            }
            recorder = created
            outputFile = target
            startedAtMs = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            runCatching { created.release() }
            target.delete()
            recorder = null
            outputFile = null
            startedAtMs = 0L
            false
        }
    }

    /**
     * 返回归一化的当前输入音量 `[0f, 1f]`，用于录制波形动效展示。
     */
    fun maxAmplitudeNormalized(): Float {
        val current = recorder ?: return 0f
        val raw = runCatching { current.maxAmplitude }.getOrDefault(0)
        return (raw / 32767f).coerceIn(0f, 1f)
    }

    /**
     * 结束录制并返回有效音频文件；若录音不足 600ms 或内部停止异常，返回 null 并清理文件。
     */
    fun stopAndGetFile(): File? {
        val current = recorder ?: return null
        val target = outputFile
        val elapsedMs = System.currentTimeMillis() - startedAtMs
        recorder = null
        outputFile = null
        startedAtMs = 0L

        val stoppedCleanly = runCatching {
            current.stop()
            true
        }.getOrDefault(false)
        runCatching { current.release() }

        if (!stoppedCleanly || elapsedMs < MIN_VALID_DURATION_MS || target == null || !target.exists() || target.length() == 0L) {
            target?.delete()
            return null
        }
        return target
    }

    fun cancelAndDelete() {
        val current = recorder
        val target = outputFile
        recorder = null
        outputFile = null
        startedAtMs = 0L
        if (current != null) {
            runCatching { current.stop() }
            runCatching { current.release() }
        }
        target?.delete()
    }

    private fun createMediaRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(appContext)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

    companion object {
        private const val DRAFT_DIR_NAME = "voice_drafts"
        private const val MIN_VALID_DURATION_MS = 600L
    }
}
