package com.openfree.store.data

data class ScreenshotZoomState(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

object ScreenshotGesturePolicy {
    fun clampPageIndex(index: Int, pageCount: Int): Int =
        if (pageCount <= 0) 0 else index.coerceIn(0, pageCount - 1)

    fun pagerSwipeEnabled(scale: Float): Boolean = scale <= 1.01f

    fun resetZoom(): ScreenshotZoomState = ScreenshotZoomState()
}
