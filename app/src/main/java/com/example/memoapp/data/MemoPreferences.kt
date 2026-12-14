package com.example.memoapp.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.memoapp.BuildConfig
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.AiSettingsSaveResult
import com.example.memoapp.ai.SecretKeyState
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val MIN_TTS_SPEECH_RATE = 0.6f
private const val MAX_TTS_SPEECH_RATE = 1.8f

private fun Float.sanitizeFinite(min: Float, max: Float, fallback: Float): Float =
    if (isFinite()) coerceIn(min, max) else fallback

/**
 * 轻量偏好设置抽象，用于持久化列表排序方式与排版模式等用户选项，
 * 并便于在 JVM 单元测试中使用内存实现验证恢复行为。
 */
interface MemoPreferences {
    fun getSortOrder(): NoteSortOrder
    fun setSortOrder(order: NoteSortOrder)
    fun getLayoutMode(): NoteLayoutMode
    fun setLayoutMode(mode: NoteLayoutMode)
    fun getSearchHistory(): List<String> = emptyList()
    fun setSearchHistory(history: List<String>) = Unit
    fun getThemeMode(): ThemeMode = ThemeMode.SYSTEM
    fun setThemeMode(mode: ThemeMode) = Unit
    fun getFontScaleMode(): FontScaleMode = FontScaleMode.NORMAL
    fun setFontScaleMode(mode: FontScaleMode) = Unit
    fun getBackgroundSettings(): BackgroundSettings = BackgroundSettings(preset = BackgroundPreset.DEFAULT)
    fun setBackgroundSettings(settings: BackgroundSettings) = Unit
    fun getAiSettings(): AiSettings = AiSettings()
    fun setAiSettings(settings: AiSettings) = Unit
    fun saveAiSettings(settings: AiSettings): AiSettingsSaveResult {
        setAiSettings(settings)
        return AiSettingsSaveResult(savedSettings = getAiSettings())
    }
    fun getWorkspaceChatHistoryJson(): String = ""
    fun setWorkspaceChatHistoryJson(json: String) = Unit
}

class InMemoryMemoPreferences(
    private var sortOrder: NoteSortOrder = NoteSortOrder.UPDATED_DESC,
    private var layoutMode: NoteLayoutMode = NoteLayoutMode.LIST,
    private var searchHistory: List<String> = emptyList(),
    private var themeMode: ThemeMode = ThemeMode.SYSTEM,
    private var fontScaleMode: FontScaleMode = FontScaleMode.NORMAL,
    private var backgroundSettings: BackgroundSettings = BackgroundSettings(preset = BackgroundPreset.DEFAULT),
    private var aiSettings: AiSettings = AiSettings(),
    private var workspaceChatHistoryJson: String = "",
) : MemoPreferences {
    override fun getSortOrder(): NoteSortOrder = sortOrder
    override fun setSortOrder(order: NoteSortOrder) {
        sortOrder = order
    }

    override fun getLayoutMode(): NoteLayoutMode = layoutMode
    override fun setLayoutMode(mode: NoteLayoutMode) {
        layoutMode = mode
    }

    override fun getSearchHistory(): List<String> = searchHistory
    override fun setSearchHistory(history: List<String>) {
        searchHistory = history
    }

    override fun getThemeMode(): ThemeMode = themeMode
    override fun setThemeMode(mode: ThemeMode) {
        themeMode = mode
    }

    override fun getFontScaleMode(): FontScaleMode = fontScaleMode
    override fun setFontScaleMode(mode: FontScaleMode) {
        fontScaleMode = mode
    }

    override fun getBackgroundSettings(): BackgroundSettings = backgroundSettings.copy(
        scrimAlpha = backgroundSettings.scrimAlpha.sanitizeFinite(
            BackgroundSettings.MIN_SCRIM_ALPHA,
            BackgroundSettings.MAX_SCRIM_ALPHA,
            BackgroundSettings.DEFAULT_SCRIM_ALPHA,
        ),
    )

    override fun setBackgroundSettings(settings: BackgroundSettings) {
        backgroundSettings = settings.copy(
            scrimAlpha = settings.scrimAlpha.sanitizeFinite(
                BackgroundSettings.MIN_SCRIM_ALPHA,
                BackgroundSettings.MAX_SCRIM_ALPHA,
                BackgroundSettings.DEFAULT_SCRIM_ALPHA,
            ),
        )
    }

    override fun getAiSettings(): AiSettings = aiSettings.copy(
        ttsSpeechRate = aiSettings.ttsSpeechRate.sanitizeFinite(
            MIN_TTS_SPEECH_RATE,
            MAX_TTS_SPEECH_RATE,
            AiSettings.DEFAULT_TTS_SPEECH_RATE,
        ),
    )

    override fun setAiSettings(settings: AiSettings) {
        aiSettings = settings.copy(
            ttsSpeechRate = settings.ttsSpeechRate.sanitizeFinite(
                MIN_TTS_SPEECH_RATE,
                MAX_TTS_SPEECH_RATE,
                AiSettings.DEFAULT_TTS_SPEECH_RATE,
            ),
        )
    }

    override fun getWorkspaceChatHistoryJson(): String = workspaceChatHistoryJson
    override fun setWorkspaceChatHistoryJson(json: String) {
        workspaceChatHistoryJson = json
    }
}

interface SecretStringCipher {
    fun encrypt(plaintext: String): String?
    fun decrypt(stored: String): String?
}

/**
 * API Key 加密信封编解码工具：格式为 `enc:v1:<base64_iv>:<base64_ciphertext>`。
 */
internal object SecretEnvelopeCodec {
    const val PREFIX = "enc:v1:"

    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

    fun encodeEnvelope(iv: ByteArray, ciphertext: ByteArray): String {
        require(iv.isNotEmpty() && ciphertext.isNotEmpty()) { "IV 与密文均不能为空" }
        val encoder = Base64.getEncoder()
        return "$PREFIX${encoder.encodeToString(iv)}:${encoder.encodeToString(ciphertext)}"
    }

    fun decodeEnvelope(stored: String): Pair<ByteArray, ByteArray>? {
        if (!stored.startsWith(PREFIX)) return null
        val payload = stored.removePrefix(PREFIX)
        val colonIdx = payload.indexOf(':')
        if (colonIdx <= 0 || colonIdx >= payload.lastIndex) return null
        if (payload.indexOf(':', colonIdx + 1) >= 0) return null
        val ivB64 = payload.substring(0, colonIdx)
        val cipherB64 = payload.substring(colonIdx + 1)
        return runCatching {
            val decoder = Base64.getDecoder()
            decoder.decode(ivB64) to decoder.decode(cipherB64)
        }.getOrNull()?.takeIf { (iv, cipher) -> iv.isNotEmpty() && cipher.isNotEmpty() }
    }
}

/**
 * 基于 AES-GCM/NoPadding 的敏感配置加密器，支持注入测试密钥或在 Keystore 不可用时安全降级返回 null。
 */
internal class AesGcmSecretCipher(
    private val keyProvider: () -> SecretKey?,
) : SecretStringCipher {
    override fun encrypt(plaintext: String): String? {
        if (plaintext.isEmpty()) return ""
        return runCatching {
            val key = keyProvider() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv ?: return null
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            SecretEnvelopeCodec.encodeEnvelope(iv, ciphertext)
        }.getOrNull()
    }

    override fun decrypt(stored: String): String? {
        if (stored.isEmpty()) return ""
        if (!SecretEnvelopeCodec.isEncrypted(stored)) return stored
        val (iv, ciphertext) = SecretEnvelopeCodec.decodeEnvelope(stored) ?: return null
        return runCatching {
            val key = keyProvider() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

internal class KeystoreKeyRecoveryManager(
    private val hasAlias: () -> Boolean,
    private val loadKey: () -> SecretKey?,
    private val generateKey: () -> SecretKey,
) {
    private val lock = Any()

    fun getOrCreateSecretKey(): SecretKey? = synchronized(lock) {
        val aliasExists = try {
            hasAlias()
        } catch (_: Exception) {
            // Keystore 暂时不可用时禁止删除或重建别名，防止短暂故障导致旧密文永久不可解密
            return null
        }
        if (aliasExists) {
            return try {
                loadKey()
            } catch (_: Exception) {
                // 严禁对任意 loadKey 异常自动删除旧别名或覆盖生成新密钥，故障恢复后继续使用原密钥解密
                null
            }
        }
        runCatching { generateKey() }.getOrNull()
    }
}

private object AndroidKeystoreKeyProvider {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "memo_ai_secret_aes_gcm_v1"

    private val manager = KeystoreKeyRecoveryManager(
        hasAlias = {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            keyStore.containsAlias(KEY_ALIAS)
        },
        loadKey = {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        },
        generateKey = {
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        },
    )

    fun getOrCreateSecretKey(): SecretKey? = manager.getOrCreateSecretKey()
}

class AndroidMemoPreferences internal constructor(
    private val prefs: SharedPreferences,
    private val secretCipher: SecretStringCipher = AesGcmSecretCipher { AndroidKeystoreKeyProvider.getOrCreateSecretKey() },
) : MemoPreferences {
    private val secretLock = Any()

    constructor(context: Context) : this(
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    private fun safeGetString(key: String, defaultValue: String? = null): String? =
        try {
            prefs.getString(key, defaultValue)
        } catch (_: ClassCastException) {
            defaultValue
        }

    private fun safeGetBoolean(key: String, defaultValue: Boolean): Boolean =
        try {
            prefs.getBoolean(key, defaultValue)
        } catch (_: ClassCastException) {
            defaultValue
        }

    private fun safeGetInt(key: String, defaultValue: Int): Int =
        try {
            prefs.getInt(key, defaultValue)
        } catch (_: ClassCastException) {
            defaultValue
        }

    private fun safeGetFloat(key: String, defaultValue: Float): Float =
        try {
            prefs.getFloat(key, defaultValue)
        } catch (_: ClassCastException) {
            defaultValue
        }

    override fun getSortOrder(): NoteSortOrder {
        val raw = safeGetString(KEY_SORT_ORDER, null) ?: return NoteSortOrder.UPDATED_DESC
        return NoteSortOrder.entries.firstOrNull { it.name == raw } ?: NoteSortOrder.UPDATED_DESC
    }

    override fun setSortOrder(order: NoteSortOrder) {
        prefs.edit().putString(KEY_SORT_ORDER, order.name).apply()
    }

    override fun getLayoutMode(): NoteLayoutMode {
        val raw = safeGetString(KEY_LAYOUT_MODE, null) ?: return NoteLayoutMode.LIST
        return NoteLayoutMode.entries.firstOrNull { it.name == raw } ?: NoteLayoutMode.LIST
    }

    override fun setLayoutMode(mode: NoteLayoutMode) {
        prefs.edit().putString(KEY_LAYOUT_MODE, mode.name).apply()
    }

    override fun getSearchHistory(): List<String> {
        val raw = safeGetString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        return runCatching { MemoBackupCodec.decodeStringList(raw) }.getOrDefault(emptyList())
    }

    override fun setSearchHistory(history: List<String>) {
        val encoded = MemoBackupCodec.encodeStringList(history)
        prefs.edit().putString(KEY_SEARCH_HISTORY, encoded).apply()
    }

    override fun getThemeMode(): ThemeMode {
        val raw = safeGetString(KEY_THEME_MODE, null) ?: return ThemeMode.SYSTEM
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    override fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    override fun getFontScaleMode(): FontScaleMode {
        val raw = safeGetString(KEY_FONT_SCALE_MODE, null) ?: return FontScaleMode.NORMAL
        return FontScaleMode.entries.firstOrNull { it.name == raw } ?: FontScaleMode.NORMAL
    }

    override fun setFontScaleMode(mode: FontScaleMode) {
        prefs.edit().putString(KEY_FONT_SCALE_MODE, mode.name).apply()
    }

    override fun getBackgroundSettings(): BackgroundSettings {
        val rawPreset = safeGetString(KEY_BG_PRESET, null)
        val preset = BackgroundPreset.entries.firstOrNull { it.name == rawPreset }
            ?: BackgroundPreset.ANIME_SAKURA
        val customPath = safeGetString(KEY_BG_CUSTOM_PATH, "").orEmpty()
        val scrimAlpha = safeGetFloat(KEY_BG_SCRIM_ALPHA, BackgroundSettings.DEFAULT_SCRIM_ALPHA)
            .sanitizeFinite(
                BackgroundSettings.MIN_SCRIM_ALPHA,
                BackgroundSettings.MAX_SCRIM_ALPHA,
                BackgroundSettings.DEFAULT_SCRIM_ALPHA,
            )
        val animeAccent = safeGetBoolean(KEY_BG_ANIME_ACCENT, true)
        val customAccent = safeGetInt(KEY_BG_CUSTOM_ACCENT, 0).takeIf { it != 0 }
        val customSecondary = safeGetInt(KEY_BG_CUSTOM_SECONDARY, 0).takeIf { it != 0 }
        return BackgroundSettings(
            preset = preset,
            customImagePath = customPath,
            scrimAlpha = scrimAlpha,
            animeAccentEnabled = animeAccent,
            customAccentArgb = customAccent,
            customSecondaryArgb = customSecondary,
        )
    }

    override fun setBackgroundSettings(settings: BackgroundSettings) {
        val safeAlpha = settings.scrimAlpha.sanitizeFinite(
            BackgroundSettings.MIN_SCRIM_ALPHA,
            BackgroundSettings.MAX_SCRIM_ALPHA,
            BackgroundSettings.DEFAULT_SCRIM_ALPHA,
        )
        prefs.edit()
            .putString(KEY_BG_PRESET, settings.preset.name)
            .putString(KEY_BG_CUSTOM_PATH, settings.customImagePath.trim())
            .putFloat(KEY_BG_SCRIM_ALPHA, safeAlpha)
            .putBoolean(KEY_BG_ANIME_ACCENT, settings.animeAccentEnabled)
            .putInt(KEY_BG_CUSTOM_ACCENT, settings.customAccentArgb ?: 0)
            .putInt(KEY_BG_CUSTOM_SECONDARY, settings.customSecondaryArgb ?: 0)
            .apply()
    }

    private data class SecretReadResult(
        val plaintext: String,
        val state: SecretKeyState,
    ) {
        override fun toString(): String =
            "SecretReadResult(plaintext=${if (plaintext.isNotBlank()) "***" else ""}, state=$state)"
    }

    override fun getAiSettings(): AiSettings = synchronized(secretLock) {
        val deepSeekRead = readSecretKeyStatus(KEY_DEEPSEEK_API_KEY)
        val seedDeepSeek = deepSeekRead.state == SecretKeyState.EMPTY &&
            !safeGetBoolean(KEY_DEEPSEEK_CLEARED, false) &&
            BuildConfig.LOCAL_DEEPSEEK_API_KEY.isNotBlank()

        val sttRead = readSecretKeyStatus(KEY_STT_API_KEY)

        val visionRead = readSecretKeyStatus(KEY_VISION_API_KEY)
        val seedVision = visionRead.state == SecretKeyState.EMPTY &&
            !safeGetBoolean(KEY_VISION_CLEARED, false) &&
            BuildConfig.LOCAL_VISION_API_KEY.isNotBlank()

        AiSettings(
            deepSeekApiKey = if (seedDeepSeek) BuildConfig.LOCAL_DEEPSEEK_API_KEY else deepSeekRead.plaintext,
            deepSeekBaseUrl = if (seedDeepSeek) {
                BuildConfig.LOCAL_DEEPSEEK_BASE_URL.ifBlank { AiSettings.DEFAULT_DEEPSEEK_BASE_URL }
            } else {
                safeGetString(KEY_DEEPSEEK_BASE_URL, null)
                    ?.ifBlank { AiSettings.DEFAULT_DEEPSEEK_BASE_URL }
                    ?: AiSettings.DEFAULT_DEEPSEEK_BASE_URL
            },
            deepSeekModel = if (seedDeepSeek) {
                BuildConfig.LOCAL_DEEPSEEK_MODEL.ifBlank { AiSettings.DEFAULT_DEEPSEEK_MODEL }
            } else {
                safeGetString(KEY_DEEPSEEK_MODEL, null)
                    ?.ifBlank { AiSettings.DEFAULT_DEEPSEEK_MODEL }
                    ?: AiSettings.DEFAULT_DEEPSEEK_MODEL
            },
            sttBaseUrl = safeGetString(KEY_STT_BASE_URL, null)
                ?.ifBlank { AiSettings.DEFAULT_STT_BASE_URL }
                ?: AiSettings.DEFAULT_STT_BASE_URL,
            sttApiKey = sttRead.plaintext,
            sttModel = safeGetString(KEY_STT_MODEL, null)
                ?.ifBlank { AiSettings.DEFAULT_STT_MODEL }
                ?: AiSettings.DEFAULT_STT_MODEL,
            visionBaseUrl = if (seedVision) {
                BuildConfig.LOCAL_VISION_BASE_URL.ifBlank { AiSettings.DEFAULT_VISION_BASE_URL }
            } else {
                safeGetString(KEY_VISION_BASE_URL, null)
                    ?.ifBlank { AiSettings.DEFAULT_VISION_BASE_URL }
                    ?: AiSettings.DEFAULT_VISION_BASE_URL
            },
            visionApiKey = if (seedVision) BuildConfig.LOCAL_VISION_API_KEY else visionRead.plaintext,
            visionModel = if (seedVision) {
                BuildConfig.LOCAL_VISION_MODEL.ifBlank { AiSettings.DEFAULT_VISION_MODEL }
            } else {
                safeGetString(KEY_VISION_MODEL, null)
                    ?.ifBlank { AiSettings.DEFAULT_VISION_MODEL }
                    ?: AiSettings.DEFAULT_VISION_MODEL
            },
            ttsAutoSpeak = safeGetBoolean(KEY_TTS_AUTO_SPEAK, false),
            ttsSpeechRate = safeGetFloat(KEY_TTS_SPEECH_RATE, AiSettings.DEFAULT_TTS_SPEECH_RATE)
                .sanitizeFinite(
                    MIN_TTS_SPEECH_RATE,
                    MAX_TTS_SPEECH_RATE,
                    AiSettings.DEFAULT_TTS_SPEECH_RATE,
                ),
            aiAutoExecuteActions = safeGetBoolean(KEY_AI_AUTO_EXECUTE_ACTIONS, false),
            deepSeekKeyState = if (seedDeepSeek) SecretKeyState.AVAILABLE else deepSeekRead.state,
            sttKeyState = sttRead.state,
            visionKeyState = if (seedVision) SecretKeyState.AVAILABLE else visionRead.state,
        )
    }

    override fun setAiSettings(settings: AiSettings) {
        saveAiSettings(settings)
    }

    override fun saveAiSettings(settings: AiSettings): AiSettingsSaveResult = synchronized(secretLock) {
        val cleanDeepSeekKey = settings.deepSeekApiKey.trim()
        val cleanSttKey = settings.sttApiKey.trim()
        val cleanVisionKey = settings.visionApiKey.trim()
        val failedKeys = mutableListOf<String>()

        val editor = prefs.edit()
            .putString(
                KEY_DEEPSEEK_BASE_URL,
                settings.deepSeekBaseUrl.trim().ifEmpty { AiSettings.DEFAULT_DEEPSEEK_BASE_URL },
            )
            .putString(
                KEY_DEEPSEEK_MODEL,
                settings.deepSeekModel.trim().ifEmpty { AiSettings.DEFAULT_DEEPSEEK_MODEL },
            )
            .putString(
                KEY_STT_BASE_URL,
                settings.sttBaseUrl.trim().ifEmpty { AiSettings.DEFAULT_STT_BASE_URL },
            )
            .putString(
                KEY_STT_MODEL,
                settings.sttModel.trim().ifEmpty { AiSettings.DEFAULT_STT_MODEL },
            )
            .putString(
                KEY_VISION_BASE_URL,
                settings.visionBaseUrl.trim().ifEmpty { AiSettings.DEFAULT_VISION_BASE_URL },
            )
            .putString(
                KEY_VISION_MODEL,
                settings.visionModel.trim().ifEmpty { AiSettings.DEFAULT_VISION_MODEL },
            )
            .putBoolean(KEY_TTS_AUTO_SPEAK, settings.ttsAutoSpeak)
            .putFloat(
                KEY_TTS_SPEECH_RATE,
                settings.ttsSpeechRate.sanitizeFinite(
                    MIN_TTS_SPEECH_RATE,
                    MAX_TTS_SPEECH_RATE,
                    AiSettings.DEFAULT_TTS_SPEECH_RATE,
                ),
            )
            .putBoolean(KEY_AI_AUTO_EXECUTE_ACTIONS, settings.aiAutoExecuteActions)

        applySecretKeyWrite(
            editor = editor,
            prefKey = KEY_DEEPSEEK_API_KEY,
            clearedPrefKey = KEY_DEEPSEEK_CLEARED,
            label = "DeepSeek",
            cleanPlaintext = cleanDeepSeekKey,
            reportedState = settings.deepSeekKeyState,
            explicitClear = settings.clearDeepSeekKey,
            failedKeys = failedKeys,
        )
        applySecretKeyWrite(
            editor = editor,
            prefKey = KEY_STT_API_KEY,
            clearedPrefKey = null,
            label = "语音转写",
            cleanPlaintext = cleanSttKey,
            reportedState = settings.sttKeyState,
            explicitClear = settings.clearSttKey,
            failedKeys = failedKeys,
        )
        applySecretKeyWrite(
            editor = editor,
            prefKey = KEY_VISION_API_KEY,
            clearedPrefKey = KEY_VISION_CLEARED,
            label = "图片识图",
            cleanPlaintext = cleanVisionKey,
            reportedState = settings.visionKeyState,
            explicitClear = settings.clearVisionKey,
            failedKeys = failedKeys,
        )

        editor.apply()
        AiSettingsSaveResult(
            savedSettings = getAiSettings(),
            encryptionFailedKeys = failedKeys,
        )
    }

    private fun readSecretKeyStatus(prefKey: String): SecretReadResult = synchronized(secretLock) {
        val raw = safeGetString(prefKey, "").orEmpty()
        if (raw.isEmpty()) return SecretReadResult("", SecretKeyState.EMPTY)
        if (SecretEnvelopeCodec.isEncrypted(raw)) {
            val decrypted = secretCipher.decrypt(raw)
            return if (decrypted != null) {
                SecretReadResult(decrypted, SecretKeyState.AVAILABLE)
            } else {
                // 解密失败时绝不当作空值，保留原密文并明确标记为 UNREADABLE，防止保存无关配置误删旧密文
                SecretReadResult("", SecretKeyState.UNREADABLE)
            }
        }
        // 透明升级旧版明文存储的 API Key，写回前再次比对当前存储值；加密暂不可用时保留原值以便下次重试
        val encrypted = secretCipher.encrypt(raw)
        if (encrypted != null && SecretEnvelopeCodec.isEncrypted(encrypted)) {
            if (safeGetString(prefKey, "").orEmpty() == raw) {
                prefs.edit().putString(prefKey, encrypted).apply()
            }
        }
        SecretReadResult(raw, SecretKeyState.AVAILABLE)
    }

    private fun applySecretKeyWrite(
        editor: SharedPreferences.Editor,
        prefKey: String,
        clearedPrefKey: String?,
        label: String,
        cleanPlaintext: String,
        reportedState: SecretKeyState,
        explicitClear: Boolean,
        failedKeys: MutableList<String>,
    ) {
        val existingRaw = safeGetString(prefKey, "").orEmpty()
        if (cleanPlaintext.isEmpty()) {
            if (explicitClear) {
                editor.putString(prefKey, "")
                if (clearedPrefKey != null) editor.putBoolean(clearedPrefKey, true)
                return
            }
            val existingEncrypted = SecretEnvelopeCodec.isEncrypted(existingRaw)
            val isUnreadableExisting = existingRaw.isNotEmpty() &&
                reportedState != SecretKeyState.AVAILABLE && (
                    reportedState == SecretKeyState.UNREADABLE ||
                        (existingEncrypted && secretCipher.decrypt(existingRaw) == null)
                    )
            if (isUnreadableExisting) {
                // 原密文当前不可读且用户未主动清除：保留原密文与原 cleared 标记，绝不因保存无关项误清旧值
                return
            }
            editor.putString(prefKey, "")
            if (clearedPrefKey != null) editor.putBoolean(clearedPrefKey, true)
            return
        }

        // 若新提交的明文与现有可读密文一致，直接保留原密文，避免无意义的重复加密与失败风险
        if (SecretEnvelopeCodec.isEncrypted(existingRaw) && secretCipher.decrypt(existingRaw) == cleanPlaintext) {
            if (clearedPrefKey != null) editor.putBoolean(clearedPrefKey, false)
            return
        }

        val encrypted = secretCipher.encrypt(cleanPlaintext)
        if (encrypted != null && SecretEnvelopeCodec.isEncrypted(encrypted)) {
            editor.putString(prefKey, encrypted)
            if (clearedPrefKey != null) editor.putBoolean(clearedPrefKey, false)
        } else {
            // 严禁加密失败时明文回退：保留 existingRaw（旧密文或原状态），仅记录失败键以提示用户重试
            failedKeys += label
        }
    }

    override fun getWorkspaceChatHistoryJson(): String =
        safeGetString(KEY_WORKSPACE_CHAT_HISTORY, "").orEmpty()

    override fun setWorkspaceChatHistoryJson(json: String) {
        prefs.edit().putString(KEY_WORKSPACE_CHAT_HISTORY, json).apply()
    }

    companion object {
        private const val PREFS_NAME = "memo_preferences"
        private const val KEY_SORT_ORDER = "note_sort_order"
        private const val KEY_LAYOUT_MODE = "note_layout_mode"
        private const val KEY_SEARCH_HISTORY = "search_history_json"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_FONT_SCALE_MODE = "font_scale_mode"
        private const val KEY_DEEPSEEK_API_KEY = "ai_deepseek_api_key"
        private const val KEY_DEEPSEEK_CLEARED = "ai_deepseek_cleared"
        private const val KEY_DEEPSEEK_BASE_URL = "ai_deepseek_base_url"
        private const val KEY_DEEPSEEK_MODEL = "ai_deepseek_model"
        private const val KEY_STT_BASE_URL = "ai_stt_base_url"
        private const val KEY_STT_API_KEY = "ai_stt_api_key"
        private const val KEY_STT_MODEL = "ai_stt_model"
        private const val KEY_VISION_BASE_URL = "ai_vision_base_url"
        private const val KEY_VISION_API_KEY = "ai_vision_api_key"
        private const val KEY_VISION_CLEARED = "ai_vision_cleared"
        private const val KEY_VISION_MODEL = "ai_vision_model"
        private const val KEY_TTS_AUTO_SPEAK = "ai_tts_auto_speak"
        private const val KEY_TTS_SPEECH_RATE = "ai_tts_speech_rate"
        private const val KEY_AI_AUTO_EXECUTE_ACTIONS = "ai_auto_execute_actions"
        private const val KEY_BG_PRESET = "bg_preset"
        private const val KEY_BG_CUSTOM_PATH = "bg_custom_image_path"
        private const val KEY_BG_SCRIM_ALPHA = "bg_scrim_alpha"
        private const val KEY_BG_ANIME_ACCENT = "bg_anime_accent_enabled"
        private const val KEY_BG_CUSTOM_ACCENT = "bg_custom_accent_argb"
        private const val KEY_BG_CUSTOM_SECONDARY = "bg_custom_secondary_argb"
        private const val KEY_WORKSPACE_CHAT_HISTORY = "ai_workspace_chat_history_json"
    }
}
