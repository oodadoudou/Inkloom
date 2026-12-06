package app.inkloom.ui

import androidx.compose.ui.geometry.Size

/**
 * The page's box on screen before zoom. It is fitted to the whole editor area, not to what the
 * palettes leave free, so docking, expanding or closing a palette never rescales the page, as in
 * CSP. Fit to screen still fits the page into the area that is visible at that moment.
 */
internal object PageFitBox {
    private const val MARGIN = .88f

    /** The page box for an area of [areaWidth] × [areaHeight] pixels and a page of [aspect] width over height. */
    fun size(areaWidth: Float, areaHeight: Float, aspect: Float): Size {
        val ratio = aspect.takeIf { it.isFinite() }?.coerceAtLeast(.01f) ?: 1f
        val width = minOf(areaWidth * MARGIN, areaHeight * MARGIN * ratio).coerceAtLeast(1f)
        return Size(width, width / ratio)
    }

    /** The zoom at which a page box of [base] fits the visible canvas area. */
    fun fitZoom(base: Size, viewportWidth: Float, viewportHeight: Float, aspect: Float): Float {
        if (viewportWidth <= 0f || viewportHeight <= 0f || base.width <= 0f) return 1f
        return size(viewportWidth, viewportHeight, aspect).width / base.width
    }
}
