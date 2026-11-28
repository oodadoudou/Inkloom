package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LayerFanOutPaintOpTest {
    @Test fun `one eraser stroke erases every layer and each layer undoes to its own pixels`() {
        val layers = List(3) { PixelTileSurface(128, 64, 64) }
        // Each layer has had a different number of edits, so each is at its own revision.
        layers.forEachIndexed { index, surface -> repeat(index + 1) { pass -> stroke(DryInkPaintOp(surface, DryInkDefinition(30f,
            0xff000000.toInt() or (index * 60), minimumPressureScale = 1f)), 1L + index * 4 + pass, surface.revision).publish().record.close() } }
        val before = layers.map { it.pixelAt(64, 32) }
        val aside = layers.map { it.pixelAt(20, 32) }
        before.forEach { assertNotEquals(0, it) }

        fun eraser(surface: PixelTileSurface) = DryInkPaintOp(surface, DryInkDefinition(20f, 0, minimumPressureScale = 1f, blend = DryBlend.DESTINATION_OUT))
        val fanOut = LayerFanOutPaintOp(eraser(layers[0]), listOf(
            LayerFanOutPaintOp.Layer("b", layers[1], eraser(layers[1])), LayerFanOutPaintOp.Layer("c", layers[2], eraser(layers[2]))))
        val main = stroke(fanOut, 9L, layers[0].revision).publish()
        val others = fanOut.takeOthers()

        assertEquals(listOf("b", "c"), others.map { it.first })
        layers.forEach { assertEquals(0, it.pixelAt(64, 32)) }
        // Outside the eraser's path the paint stays.
        layers.forEachIndexed { index, surface -> assertEquals(aside[index], surface.pixelAt(20, 32)) }

        layers[0].apply(main.record, PixelTileSurface.HistoryDirection.UNDO)
        others.forEachIndexed { index, (_, delta) -> layers[index + 1].apply(delta.record, PixelTileSurface.HistoryDirection.UNDO) }
        layers.forEachIndexed { index, surface -> assertEquals(before[index], surface.pixelAt(64, 32)) }
    }

    @Test fun `the other layers show their erase while the stroke is drawn, and their own pixels after`() {
        val layers = List(2) { PixelTileSurface(128, 64, 64) }
        layers.forEach { surface -> stroke(DryInkPaintOp(surface, DryInkDefinition(30f, 0xff000000.toInt(), minimumPressureScale = 1f)), 1L, surface.revision)
            .publish().record.close() }
        fun eraser(surface: PixelTileSurface) = DryInkPaintOp(surface, DryInkDefinition(20f, 0, minimumPressureScale = 1f, blend = DryBlend.DESTINATION_OUT))
        val fanOut = LayerFanOutPaintOp(eraser(layers[0]), listOf(LayerFanOutPaintOp.Layer("b", layers[1], eraser(layers[1]))))
        val session = fanOut.begin(PaintOpContext(9L, layers[0].revision, "test")) as PublishablePaintOpSession
        session.apply(PaintBatch(9L, 0L, listOf(StrokeSample(0L, DocumentPoint(64f, 20f), 0L, 1f, 0f, 0f),
            StrokeSample(1L, DocumentPoint(64f, 44f), 8_000_000L, 1f, 0f, 0f)), null, false))
        val live = requireNotNull(fanOut.presentation("b")) { "the other layer has no live erase" }
        assertEquals(app.inkloom.engine.v5.runtime.ActiveStrokePresentationBlend.DESTINATION_OUT, live.blend)
        assertNotEquals("the live erase covers the stroke", 0, live.delta.pixelAt(64, 32) ushr 24)
        assertNotEquals("the layer itself waits for pen-up", 0, layers[1].pixelAt(64, 32))
        session.finish(PaintBatch.empty(9L, 1L, true))
        session.publish().record.close()
        fanOut.takeOthers().forEach { it.second.record.close() }
        assertEquals(null, fanOut.presentation("b"))
        assertEquals(0, layers[1].pixelAt(64, 32))
    }

    /** A horizontal stroke through the middle for paint, a vertical one for erasers. */
    private fun stroke(op: PaintOp, id: Long, revision: Long): PublishablePaintOpSession {
        val session = op.begin(PaintOpContext(id, revision, "test")) as PublishablePaintOpSession
        val points = if (op is LayerFanOutPaintOp) listOf(64f to 20f, 64f to 44f) else listOf(4f to 32f, 124f to 32f)
        points.forEachIndexed { index, (x, y) ->
            session.apply(PaintBatch(id, index.toLong(), listOf(StrokeSample(index.toLong(), DocumentPoint(x, y), index * 8_000_000L, 1f, 0f, 0f)), null, false))
        }
        session.finish(PaintBatch.empty(id, points.size.toLong(), true))
        return session
    }
}
