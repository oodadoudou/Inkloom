package app.inkloom.engine.v5.surface

import app.inkloom.engine.v5.tools.PixelSurfaceResampling
import app.inkloom.engine.v5.tools.RasterSelectionTransformSession
import app.inkloom.engine.v5.tools.SelectionInterpolation
import app.inkloom.engine.v5.tools.SelectionTransformPose
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** A transform past an infinite page's edges keeps every pixel once the page grows to take them. */
class TransformOverflowTest {
    private val size = 128
    private val tile = 64

    /** A soft-edged stroke from (70, 40) to (110, 90) on a [width] x [height] layer, moved by ([dx], [dy]). */
    private fun stroke(width: Int, height: Int, dx: Int = 0, dy: Int = 0) = PixelTileSurface(width, height, tile).apply {
        beginWrite("stroke").use { write ->
            for (y in 0 until height) for (x in 0 until width) {
                val px = x - dx + .5; val py = y - dy + .5
                val t = (((px - 70) * 40 + (py - 40) * 50) / (40.0 * 40 + 50 * 50)).coerceIn(0.0, 1.0)
                val distance = hypot(px - 70 - 40 * t, py - 40 - 50 * t)
                val alpha = ((1.0 - (distance - 8.0) / 3.0).coerceIn(0.0, 1.0) * 255).toInt()
                if (alpha > 0) write.setPixel(x, y, (alpha shl 24) or ((200 * alpha / 255) shl 16) or ((40 * alpha / 255) shl 8) or (90 * alpha / 255))
            }
            write.commit().close()
        }
    }

    private fun everything(width: Int, height: Int) = MaskTileSurface(width, height, tile).apply {
        beginWrite("all").use { write -> for (y in 0 until height) for (x in 0 until width) write.setAlpha(x, y, 255); write.commit().close() }
    }.snapshot()

    private fun pixels(surface: PixelTileSurface) = surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, surface.logicalWidth, surface.logicalHeight))

    /**
     * Moves the stroke by [move] on the page, keeping what lands past its edges, grows the page by whole
     * tiles ([left], [top], [right], [bottom]) and pastes those pixels in: the result must equal the same move
     * made on a page that was already that big.
     */
    private fun check(move: Pair<Float, Float>, left: Int, top: Int, right: Int, bottom: Int, interpolation: SelectionInterpolation) {
        val pose = SelectionTransformPose(90f, 65f, 60f, 70f)
        val moved = pose.copy(centerX = pose.centerX + move.first, centerY = pose.centerY + move.second)
        val page = stroke(size, size)
        val overflow = RasterSelectionTransformSession(page, everything(size, size)).use { session ->
            val transform = moved.rasterMappingFrom(pose)
            session.update(transform, interpolation)
            val spill = session.overflow(transform, { dx, dy -> moved.translated(dx, dy).rasterMappingFrom(pose.translated(dx, dy)) }, interpolation)
            requireNotNull(session.commit()).transactionRecord?.close()
            spill
        }
        assertTrue("$move: part of the stroke lands past the page", overflow != null)
        val spill = requireNotNull(overflow)
        assertTrue("$move: the spill reaches past the page", spill.bounds.left < 0 || spill.bounds.top < 0 || spill.bounds.right > size || spill.bounds.bottom > size)
        val grown = PixelSurfaceResampling.resample(page.snapshot(), left + size + right, top + size + bottom, 1f, 1f, left.toFloat(), top.toFloat())
        spill.pasteInto(grown, left, top)

        val big = stroke(left + size + right, top + size + bottom, left, top)
        RasterSelectionTransformSession(big, everything(big.logicalWidth, big.logicalHeight)).use { session ->
            session.update(moved.translated(left.toFloat(), top.toFloat()).rasterMappingFrom(pose.translated(left.toFloat(), top.toFloat())), interpolation)
            requireNotNull(session.commit()).transactionRecord?.close()
        }
        assertArrayEquals("$move $interpolation", pixels(big), pixels(grown))
    }

    @Test fun aStrokeMovedHalfOffTheRightAndBottomComesBackWholeWhenThePageGrows() {
        for (interpolation in SelectionInterpolation.entries) check(50f to 45f, 0, 0, 2 * tile, 2 * tile, interpolation)
    }

    @Test fun aStrokeMovedHalfOffTheLeftAndTopComesBackWholeWhenThePageGrows() {
        for (interpolation in SelectionInterpolation.entries) check(-95f to -60f, 2 * tile, 2 * tile, 0, 0, interpolation)
    }

    @Test fun aTurnPastTheEdgeKeepsEveryPixel() {
        val pose = SelectionTransformPose(90f, 65f, 60f, 70f)
        val turned = pose.copy(centerX = 120f, angle = 90f)
        val page = stroke(size, size)
        val spill = RasterSelectionTransformSession(page, everything(size, size)).use { session ->
            val transform = turned.rasterMappingFrom(pose)
            session.update(transform, SelectionInterpolation.NEAREST)
            session.overflow(transform, { dx, dy -> turned.translated(dx, dy).rasterMappingFrom(pose.translated(dx, dy)) }, SelectionInterpolation.NEAREST)
                .also { requireNotNull(session.commit()).transactionRecord?.close() }
        }
        val grown = PixelSurfaceResampling.resample(page.snapshot(), size + 2 * tile, size, 1f, 1f)
        requireNotNull(spill).pasteInto(grown, 0, 0)
        // A quarter turn of nearest neighbour moves pixels without changing them: nothing is lost or made.
        val before = pixels(stroke(size, size))
        val after = pixels(grown)
        assertEquals(before.sumOf { (it ushr 24).toLong() }, after.sumOf { (it ushr 24).toLong() })
    }

    @Test fun aMoveThatStaysOnThePageHasNothingToCarry() {
        val pose = SelectionTransformPose(90f, 65f, 60f, 70f)
        val moved = pose.copy(centerX = 80f)
        RasterSelectionTransformSession(stroke(size, size), everything(size, size)).use { session ->
            val transform = moved.rasterMappingFrom(pose)
            session.update(transform, SelectionInterpolation.BILINEAR)
            assertNull(session.overflow(transform, { dx, dy -> moved.translated(dx, dy).rasterMappingFrom(pose.translated(dx, dy)) }, SelectionInterpolation.BILINEAR))
        }
    }
}
