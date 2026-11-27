package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot

/**
 * Anti-overflow for any paint op: the area a [ReferenceLineBarrier] allows becomes the stroke's
 * clip mask, met with the selection. Every raster paint op already clips its deposition to such a
 * mask, so the barrier costs one flood at stroke start and nothing per dab.
 */
object AntiOverflowPaintOp {
    /** The clip mask for a stroke on a [width] × [height] layer; [selection] may have another size. */
    fun clip(area: ReferenceLineBarrier.Area, width: Int, height: Int, selection: MaskTileSurfaceSnapshot?): MaskTileSurfaceSnapshot {
        val bounds = area.bounds
        val alpha = if (selection == null) area.alpha else ByteArray(area.alpha.size) { index ->
            val inside = area.alpha[index].toInt() and 0xff
            if (inside == 0) 0 else {
                val x = bounds.left + index % bounds.width
                val y = bounds.top + index / bounds.width
                selection.alphaAt(((x + .5f) * selection.logicalWidth / width).toInt(),
                    ((y + .5f) * selection.logicalHeight / height).toInt()).toByte()
            }
        }
        val mask = MaskTileSurface(width, height)
        mask.beginWrite("anti-overflow").use { write ->
            if (!bounds.isEmpty) write.replaceAlpha(bounds, alpha)
            write.commit().close()
        }
        return mask.snapshot()
    }
}
