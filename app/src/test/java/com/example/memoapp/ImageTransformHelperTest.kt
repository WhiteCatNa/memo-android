package com.example.memoapp

import com.example.memoapp.data.ExifTransform
import com.example.memoapp.data.ImageTransformHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageTransformHelperTest {
    @Test
    fun computeExifTransformMapsAllStandardAndUnknownOrientations() {
        assertEquals(ExifTransform(0f, false), ImageTransformHelper.computeExifTransform(1))
        assertEquals(ExifTransform(0f, true), ImageTransformHelper.computeExifTransform(2))
        assertEquals(ExifTransform(180f, false), ImageTransformHelper.computeExifTransform(3))
        assertEquals(ExifTransform(180f, true), ImageTransformHelper.computeExifTransform(4))
        assertEquals(ExifTransform(90f, true), ImageTransformHelper.computeExifTransform(5))
        assertEquals(ExifTransform(90f, false), ImageTransformHelper.computeExifTransform(6))
        assertEquals(ExifTransform(270f, true), ImageTransformHelper.computeExifTransform(7))
        assertEquals(ExifTransform(270f, false), ImageTransformHelper.computeExifTransform(8))
        assertEquals(ExifTransform(0f, false), ImageTransformHelper.computeExifTransform(0))
        assertEquals(ExifTransform(0f, false), ImageTransformHelper.computeExifTransform(99))
    }

    @Test
    fun calculateInSampleSizeRespectsPowerOfTwoAndInvalidInputs() {
        assertEquals(1, ImageTransformHelper.calculateInSampleSize(800, 600, 1600))
        assertEquals(1, ImageTransformHelper.calculateInSampleSize(1600, 1600, 1600))
        assertEquals(2, ImageTransformHelper.calculateInSampleSize(3200, 2400, 1600))
        assertEquals(4, ImageTransformHelper.calculateInSampleSize(4000, 3000, 1600))
        assertEquals(1, ImageTransformHelper.calculateInSampleSize(0, 3000, 1600))
        assertEquals(1, ImageTransformHelper.calculateInSampleSize(4000, -1, 1600))
        assertEquals(1, ImageTransformHelper.calculateInSampleSize(4000, 3000, 0))
    }
}
