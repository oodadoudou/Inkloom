package app.inkloom.document

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** CSP's Move layer tool on a layer's tone: the dots slide with the drag, the layer stays. */
object MoveLayerTargets {
    /** [page] with [layerId]'s tone dots moved by [dx], [dy] page pixels; unchanged without a tone. */
    fun moveTone(page: InkPage, layerId: String, dx: Float, dy: Float): InkPage {
        val layer = page.layers.firstOrNull { it.id == layerId } ?: return page
        val tone = layer.toneEffect ?: return page
        val cell = page.dpi.toFloat() / tone.linesPerInch.coerceAtLeast(1f)
        val angle = Math.toRadians(tone.angleDegrees.toDouble())
        val u = (dx * cos(angle) + dy * sin(angle)).toFloat() / cell
        val v = (-dx * sin(angle) + dy * cos(angle)).toFloat() / cell
        fun wrap(value: Float) = value - floor(value)
        val moved = tone.copy(offsetX = wrap(tone.offsetX + u), offsetY = wrap(tone.offsetY + v))
        return page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(toneEffect = moved) else it })
    }
}
