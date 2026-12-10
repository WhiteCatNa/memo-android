package com.example.memoapp.data

/**
 * 纯 Kotlin 图片 EXIF 方向映射与下采样计算工具，
 * 零 Android 依赖，用于在 JVM 单元测试中直接验证各类照片方向与降采样边界。
 */
data class ExifTransform(
    val rotationDegrees: Float = 0f,
    val flipHorizontal: Boolean = false,
)

object ImageTransformHelper {
    private const val ORIENTATION_NORMAL = 1
    private const val ORIENTATION_FLIP_HORIZONTAL = 2
    private const val ORIENTATION_ROTATE_180 = 3
    private const val ORIENTATION_FLIP_VERTICAL = 4
    private const val ORIENTATION_TRANSPOSE = 5
    private const val ORIENTATION_ROTATE_90 = 6
    private const val ORIENTATION_TRANSVERSE = 7
    private const val ORIENTATION_ROTATE_270 = 8

    fun computeExifTransform(exifOrientation: Int): ExifTransform = when (exifOrientation) {
        ORIENTATION_FLIP_HORIZONTAL -> ExifTransform(rotationDegrees = 0f, flipHorizontal = true)
        ORIENTATION_ROTATE_180 -> ExifTransform(rotationDegrees = 180f, flipHorizontal = false)
        ORIENTATION_FLIP_VERTICAL -> ExifTransform(rotationDegrees = 180f, flipHorizontal = true)
        ORIENTATION_TRANSPOSE -> ExifTransform(rotationDegrees = 90f, flipHorizontal = true)
        ORIENTATION_ROTATE_90 -> ExifTransform(rotationDegrees = 90f, flipHorizontal = false)
        ORIENTATION_TRANSVERSE -> ExifTransform(rotationDegrees = 270f, flipHorizontal = true)
        ORIENTATION_ROTATE_270 -> ExifTransform(rotationDegrees = 270f, flipHorizontal = false)
        ORIENTATION_NORMAL -> ExifTransform()
        else -> ExifTransform()
    }

    fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
        var sampleSize = 1
        while (width / sampleSize > maxDimension || height / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        return sampleSize
    }
}
