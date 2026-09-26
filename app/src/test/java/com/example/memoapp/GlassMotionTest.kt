package com.example.memoapp

import com.example.memoapp.ui.glass.GlassMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMotionTest {
    @Test
    fun scrollProgressClampsToTheFirstRange() {
        assertEquals(0f, GlassMotion.scrollProgress(0f, 72f))
        assertEquals(0.5f, GlassMotion.scrollProgress(36f, 72f))
        assertEquals(1f, GlassMotion.scrollProgress(200f, 72f))
    }

    @Test
    fun fabCollapsesWhileScrollingDownAndExpandsWhileScrollingUp() {
        assertFalse(GlassMotion.fabExpanded(0, 40, expanded = true))
        assertTrue(GlassMotion.fabExpanded(80, 40, expanded = false))
        assertTrue(GlassMotion.fabExpanded(10, 14, expanded = true))
    }
}
