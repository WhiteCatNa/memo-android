package com.example.memoapp.data

import android.content.Context
import com.example.memoapp.BuildConfig
import com.example.memoapp.ai.AiSettings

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

    override fun getBackgroundSettings(): BackgroundSettings = backgroundSettings
    override fun setBackgroundSettings(settings: BackgroundSettings) {
        backgroundSettings = settings.copy(
            scrimAlpha = settings.scrimAlpha.coerceIn(
                BackgroundSettings.MIN_SCRIM_ALPHA,
                BackgroundSettings.MAX_SCRIM_ALPHA,
            ),
        )
    }

    override fun getAiSettings(): AiSettings = aiSettings
    override fun setAiSettings(settings: AiSettings) {
        aiSettings = settings
    }

    override fun getWorkspaceChatHistoryJson(): String = workspaceChatHistoryJson
    override fun setWorkspaceChatHistoryJson(json: String) {
        workspaceChatHistoryJson = json
    }
}

class AndroidMemoPreferences(
    context: Context,
) : MemoPreferences {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getSortOrder(): NoteSortOrder {
        val raw = prefs.getString(KEY_SORT_ORDER, null) ?: return NoteSortOrder.UPDATED_DESC
        return NoteSortOrder.entries.firstOrNull { it.name == raw } ?: NoteSortOrder.UPDATED_DESC
    }

    override fun setSortOrder(order: NoteSortOrder) {
        prefs.edit().putString(KEY_SORT_ORDER, order.name).apply()
    }

    override fun getLayoutMode(): NoteLayoutMode {
        val raw = prefs.getString(KEY_LAYOUT_MODE, null) ?: return NoteLayoutMode.LIST
        return NoteLayoutMode.entries.firstOrNull { it.name == raw } ?: NoteLayoutMode.LIST
    }

    override fun setLayoutMode(mode: NoteLayoutMode) {
        prefs.edit().putString(KEY_LAYOUT_MODE, mode.name).apply()
    }

    override fun getSearchHistory(): List<String> {
        val raw = prefs.getString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        return runCatching { MemoBackupCodec.decodeStringList(raw) }.getOrDefault(emptyList())
    }

    override fun setSearchHistory(history: List<String>) {
        val encoded = MemoBackupCodec.encodeStringList(history)
        prefs.edit().putString(KEY_SEARCH_HISTORY, encoded).apply()
    }

    override fun getThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, null) ?: return ThemeMode.SYSTEM
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    override fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    override fun getFontScaleMode(): FontScaleMode {
        val raw = prefs.getString(KEY_FONT_SCALE_MODE, null) ?: return FontScaleMode.NORMAL
        return FontScaleMode.entries.firstOrNull { it.name == raw } ?: FontScaleMode.NORMAL
    }

    override fun setFontScaleMode(mode: FontScaleMode) {
        prefs.edit().putString(KEY_FONT_SCALE_MODE, mode.name).apply()
    }

    override fun getBackgroundSettings(): BackgroundSettings {
        val rawPreset = prefs.getString(KEY_BG_PRESET, null)
        val preset = BackgroundPreset.entries.firstOrNull { it.name == rawPreset }
            ?: BackgroundPreset.ANIME_SAKURA
        val customPath = prefs.getString(KEY_BG_CUSTOM_PATH, "").orEmpty()
        val scrimAlpha = prefs.getFloat(KEY_BG_SCRIM_ALPHA, BackgroundSettings.DEFAULT_SCRIM_ALPHA)
            .coerceIn(BackgroundSettings.MIN_SCRIM_ALPHA, BackgroundSettings.MAX_SCRIM_ALPHA)
        val animeAccent = prefs.getBoolean(KEY_BG_ANIME_ACCENT, true)
        val customAccent = prefs.getInt(KEY_BG_CUSTOM_ACCENT, 0).takeIf { it != 0 }
        val customSecondary = prefs.getInt(KEY_BG_CUSTOM_SECONDARY, 0).takeIf { it != 0 }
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
        val safeAlpha = settings.scrimAlpha.coerceIn(
            BackgroundSettings.MIN_SCRIM_ALPHA,
            BackgroundSettings.MAX_SCRIM_ALPHA,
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

    override fun getAiSettings(): AiSettings {
        val storedDeepSeekKey = prefs.getString(KEY_DEEPSEEK_API_KEY, "").orEmpty()
        val seedDeepSeek = storedDeepSeekKey.isBlank() &&
            !prefs.getBoolean(KEY_DEEPSEEK_CLEARED, false) &&
            BuildConfig.LOCAL_DEEPSEEK_API_KEY.isNotBlank()

        val storedVisionKey = prefs.getString(KEY_VISION_API_KEY, "").orEmpty()
        val seedVision = storedVisionKey.isBlank() &&
            !prefs.getBoolean(KEY_VISION_CLEARED, false) &&
            BuildConfig.LOCAL_VISION_API_KEY.isNotBlank()

        return AiSettings(
            deepSeekApiKey = if (seedDeepSeek) BuildConfig.LOCAL_DEEPSEEK_API_KEY else storedDeepSeekKey,
            deepSeekBaseUrl = if (seedDeepSeek) {
                BuildConfig.LOCAL_DEEPSEEK_BASE_URL.ifBlank { AiSettings.DEFAULT_DEEPSEEK_BASE_URL }
            } else {
                prefs.getString(KEY_DEEPSEEK_BASE_URL, null)
                    ?.ifBlank { AiSettings.DEFAULT_DEEPSEEK_BASE_URL }
                    ?: AiSettings.DEFAULT_DEEPSEEK_BASE_URL
            },
            deepSeekModel = if (seedDeepSeek) {
                BuildConfig.LOCAL_DEEPSEEK_MODEL.ifBlank { AiSettings.DEFAULT_DEEPSEEK_MODEL }
            } else {
                prefs.getString(KEY_DEEPSEEK_MODEL, null)
                    ?.ifBlank { AiSettings.DEFAULT_DEEPSEEK_MODEL }
                    ?: AiSettings.DEFAULT_DEEPSEEK_MODEL
            },
            sttBaseUrl = prefs.getString(KEY_STT_BASE_URL, null)
                ?.ifBlank { AiSettings.DEFAULT_STT_BASE_URL }
                ?: AiSettings.DEFAULT_STT_BASE_URL,
            sttApiKey = prefs.getString(KEY_STT_API_KEY, "").orEmpty(),
            sttModel = prefs.getString(KEY_STT_MODEL, null)
                ?.ifBlank { AiSettings.DEFAULT_STT_MODEL }
                ?: AiSettings.DEFAULT_STT_MODEL,
            visionBaseUrl = if (seedVision) {
                BuildConfig.LOCAL_VISION_BASE_URL.ifBlank { AiSettings.DEFAULT_VISION_BASE_URL }
            } else {
                prefs.getString(KEY_VISION_BASE_URL, null)
                    ?.ifBlank { AiSettings.DEFAULT_VISION_BASE_URL }
                    ?: AiSettings.DEFAULT_VISION_BASE_URL
            },
            visionApiKey = if (seedVision) BuildConfig.LOCAL_VISION_API_KEY else storedVisionKey,
            visionModel = if (seedVision) {
                BuildConfig.LOCAL_VISION_MODEL.ifBlank { AiSettings.DEFAULT_VISION_MODEL }
            } else {
                prefs.getString(KEY_VISION_MODEL, null)
                    ?.ifBlank { AiSettings.DEFAULT_VISION_MODEL }
                    ?: AiSettings.DEFAULT_VISION_MODEL
            },
            ttsAutoSpeak = prefs.getBoolean(KEY_TTS_AUTO_SPEAK, false),
            ttsSpeechRate = prefs.getFloat(KEY_TTS_SPEECH_RATE, AiSettings.DEFAULT_TTS_SPEECH_RATE)
                .coerceIn(0.6f, 1.8f),
            aiAutoExecuteActions = prefs.getBoolean(KEY_AI_AUTO_EXECUTE_ACTIONS, false),
        )
    }

    override fun setAiSettings(settings: AiSettings) {
        val cleanDeepSeekKey = settings.deepSeekApiKey.trim()
        val cleanVisionKey = settings.visionApiKey.trim()
        prefs.edit()
            .putString(KEY_DEEPSEEK_API_KEY, cleanDeepSeekKey)
            .putBoolean(KEY_DEEPSEEK_CLEARED, cleanDeepSeekKey.isEmpty())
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
            .putString(KEY_STT_API_KEY, settings.sttApiKey.trim())
            .putString(
                KEY_STT_MODEL,
                settings.sttModel.trim().ifEmpty { AiSettings.DEFAULT_STT_MODEL },
            )
            .putString(
                KEY_VISION_BASE_URL,
                settings.visionBaseUrl.trim().ifEmpty { AiSettings.DEFAULT_VISION_BASE_URL },
            )
            .putString(KEY_VISION_API_KEY, cleanVisionKey)
            .putBoolean(KEY_VISION_CLEARED, cleanVisionKey.isEmpty())
            .putString(
                KEY_VISION_MODEL,
                settings.visionModel.trim().ifEmpty { AiSettings.DEFAULT_VISION_MODEL },
            )
            .putBoolean(KEY_TTS_AUTO_SPEAK, settings.ttsAutoSpeak)
            .putFloat(KEY_TTS_SPEECH_RATE, settings.ttsSpeechRate.coerceIn(0.6f, 1.8f))
            .putBoolean(KEY_AI_AUTO_EXECUTE_ACTIONS, settings.aiAutoExecuteActions)
            .apply()
    }

    override fun getWorkspaceChatHistoryJson(): String =
        prefs.getString(KEY_WORKSPACE_CHAT_HISTORY, "").orEmpty()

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
