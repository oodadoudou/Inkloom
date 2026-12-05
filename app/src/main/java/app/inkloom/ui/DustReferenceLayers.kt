package app.inkloom.ui

import app.inkloom.engine.v5.tools.DustReference

/** Remove dust's and Select dust's Refer other layers: the drawing of the page's other layers, as a mask. */
internal object DustReferenceLayers {
    /** Largest side of the mask, in pixels; a larger layer is looked up at this resolution. */
    private const val MAX_SIDE = 2048f
    private const val INK_ALPHA = 8
    private const val PAPER_WHITE = 230

    fun of(view: InkCanvasView, layerId: String): DustReference? {
        val surface = view.rasterTileSurfaceFor(layerId) ?: return null
        val lw = surface.logicalWidth; val lh = surface.logicalHeight
        if (lw <= 0 || lh <= 0) return null
        val scale = minOf(1f, MAX_SIDE / maxOf(lw, lh))
        val w = (lw * scale).toInt().coerceAtLeast(1); val h = (lh * scale).toInt().coerceAtLeast(1)
        val bitmap = view.renderDocumentPageBitmap(w, h, includePaper = false, excludeLayerIds = setOf(layerId))
        val pixels = IntArray(w * h)
        try { bitmap.getPixels(pixels, 0, w, 0, 0, w, h) } finally { bitmap.recycle() }
        return DustReference(w, h, BooleanArray(pixels.size) { ink(pixels[it]) }, lw, lh)
    }

    /** Drawn, and not so light that it reads as paper. */
    private fun ink(c: Int): Boolean =
        (c ushr 24) >= INK_ALPHA && minOf(c shr 16 and 255, c shr 8 and 255, c and 255) < PAPER_WHITE
}
