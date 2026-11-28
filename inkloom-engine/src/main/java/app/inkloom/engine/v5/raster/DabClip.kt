package app.inkloom.engine.v5.raster

/**
 * Where one dab may paint, decided by the dab's centre (CSP's Anti-overflow: where the brush
 * crosses a line, paint goes only to the side holding the brush tip's centre).
 */
fun interface DabClip {
    /** 0..1: how much of pixel ([x], [y]) a dab centred at ([centreX], [centreY]) may paint. */
    fun alphaAt(x: Int, y: Int, centreX: Float, centreY: Float): Float
}
