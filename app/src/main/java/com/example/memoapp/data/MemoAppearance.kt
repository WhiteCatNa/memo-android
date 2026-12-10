package com.example.memoapp.data

/**
 * 应用配色模式偏好：支持跟随系统、强制浅色素笺或深色玄墨。
 */
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色素笺"),
    DARK("深色玄墨"),
}

/**
 * 界面正文字号缩放模式偏好。
 */
enum class FontScaleMode(val label: String, val scale: Float) {
    COMPACT("紧凑", 0.92f),
    NORMAL("标准", 1.0f),
    LARGE("舒适大字", 1.12f),
}

/**
 * 全局应用背景预设：支持极简纯色、四套轻二次元风景壁纸与相册自选壁纸。
 */
enum class BackgroundPreset(
    val label: String,
    val subtitle: String,
    val isAnime: Boolean = false,
) {
    DEFAULT("素笺纯色", "极简留白"),
    ANIME_SAKURA("樱吹雪", "樱花晴空", isAnime = true),
    ANIME_STARLIGHT("星穹夜语", "星夜流光", isAnime = true),
    ANIME_SEASIDE("晴空海风", "夏日云海", isAnime = true),
    ANIME_COZY("猫耳书屋", "暖阳治愈", isAnime = true),
    CUSTOM_IMAGE("相册壁纸", "自选图片"),
}

/**
 * 应用背景配置：记录预设壁纸、自定义图片路径、背景柔化遮罩透明度与轻二次元点缀开关。
 */
data class BackgroundSettings(
    val preset: BackgroundPreset = BackgroundPreset.ANIME_SAKURA,
    val customImagePath: String = "",
    val scrimAlpha: Float = DEFAULT_SCRIM_ALPHA,
    val animeAccentEnabled: Boolean = true,
    val customAccentArgb: Int? = null,
    val customSecondaryArgb: Int? = null,
) {
    val hasActiveWallpaper: Boolean
        get() = preset != BackgroundPreset.DEFAULT &&
            (preset != BackgroundPreset.CUSTOM_IMAGE || customImagePath.isNotBlank())

    companion object {
        const val DEFAULT_SCRIM_ALPHA = 0.36f
        const val MIN_SCRIM_ALPHA = 0.12f
        const val MAX_SCRIM_ALPHA = 0.78f
    }
}
