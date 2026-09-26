package com.example.memoapp.ui.glass

object GlassMotion {
    const val Damping = 0.82f
    const val FabScrollThresholdPx = 12

    fun scrollProgress(offsetPx: Float, rangePx: Float): Float {
        if (rangePx <= 0f) return 1f
        return (offsetPx / rangePx).coerceIn(0f, 1f)
    }

    fun fabExpanded(previousOffset: Int, currentOffset: Int, expanded: Boolean): Boolean {
        val delta = currentOffset - previousOffset
        return when {
            delta > FabScrollThresholdPx -> false
            delta < -FabScrollThresholdPx -> true
            else -> expanded
        }
    }
}
