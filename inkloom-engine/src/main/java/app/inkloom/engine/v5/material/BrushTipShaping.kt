package app.inkloom.engine.v5.material

import app.inkloom.brushpresetv5.BrushMaterials

/** Thickness [roundness] for a dab [size] pixels across: it flattens the tip to one page pixel at most, never to nothing. */
fun dabThickness(roundness: Float, size: Float): Float = maxOf(roundness, minOf(1f, 1f / size.coerceAtLeast(1e-3f)))

/**
 * [tip] roughened by [shape] at [strength] (0 leaves it as it is): the shape's image is laid over
 * the tip [scale] times its size, and takes coverage away where it is dark.
 */
fun BrushTipMask.shapedBy(shape: BrushTipMask, strength: Float, scale: Float): BrushTipMask {
    val amount = strength.coerceIn(0f, 1f)
    if (amount <= 0f) return this
    val repeat = 1f / scale.coerceIn(BrushMaterials.MIN_SCALE, BrushMaterials.MAX_SCALE)
    val values = ByteArray(width * height)
    for (y in 0 until height) for (x in 0 until width) {
        val u = (x + .5f) / width; val v = (y + .5f) / height
        val su = (u * repeat).let { it - kotlin.math.floor(it) }
        val sv = (v * repeat).let { it - kotlin.math.floor(it) }
        val keep = 1f - amount + amount * shape.coverageAt(su, sv)
        values[y * width + x] = (coverageAt(x.toFloat() / (width - 1).coerceAtLeast(1), y.toFloat() / (height - 1).coerceAtLeast(1)) * keep * 255f + .5f)
            .toInt().coerceIn(0, 255).toByte()
    }
    return BrushTipMask(width, height, values, subShare, ownColor)
}
