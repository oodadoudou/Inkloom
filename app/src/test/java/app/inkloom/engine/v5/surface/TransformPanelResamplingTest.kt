package app.inkloom.engine.v5.surface

import app.inkloom.engine.v5.tools.RasterSelectionTransformSession
import app.inkloom.engine.v5.tools.SelectionAffineTransform
import app.inkloom.engine.v5.tools.SelectionInterpolation
import app.inkloom.engine.v5.tools.SelectionTransformPose
import app.inkloom.engine.v5.tools.selectionContentBounds
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/** Transform panel: lossless flips and quarter turns, and every resampling choice on a known image. */
class TransformPanelResamplingTest {
    private val size = 32
    private val page = PixelRect(0, 0, size, size)

    /** A 5 × 4 block of distinct opaque colours at (7, 9): odd by even, so a quarter turn lands half a pixel off. */
    private fun block(): PixelTileSurface = PixelTileSurface(size, size, 64).apply {
        beginWrite("block").use { write ->
            for (y in 0 until 4) for (x in 0 until 5) write.setPixel(7 + x, 9 + y, (0xff shl 24) or ((x * 40 + 30) shl 16) or ((y * 50 + 20) shl 8) or (x * 13 + y * 7))
            write.commit().close()
        }
    }

    private fun everything() = MaskTileSurface(size, size, 64).apply {
        beginWrite("all").use { write -> for (y in 0 until size) for (x in 0 until size) write.setAlpha(x, y, 255); write.commit().close() }
    }.snapshot()

    private fun pixels(surface: PixelTileSurface) = surface.snapshot().copyPremultipliedPixels(page)

    /** The box a whole-layer transform starts from: the drawn pixels. */
    private fun box(surface: PixelTileSurface): SelectionTransformPose {
        val b = requireNotNull(selectionContentBounds(surface.snapshot()))
        return SelectionTransformPose((b.left + b.right) / 2f, (b.top + b.bottom) / 2f, b.width.toFloat(), b.height.toFloat())
    }

    /** Opens one transform of the whole layer, applies [edit] to its box, and commits it with [interpolation]. */
    private fun commit(surface: PixelTileSurface, interpolation: SelectionInterpolation, edit: (SelectionTransformPose) -> SelectionTransformPose) {
        val original = box(surface)
        RasterSelectionTransformSession(surface, everything()).use { session ->
            session.update(edit(original).rasterMappingFrom(original), interpolation)
            requireNotNull(session.commit()).transactionRecord?.close()
        }
    }

    @Test fun aQuarterTurnMovesEveryPixelExactlyWithEveryResampling() {
        for (interpolation in SelectionInterpolation.entries) {
            val surface = block()
            val before = pixels(surface)
            commit(surface, interpolation) { it.rotated90(clockwise = true) }
            val after = pixels(surface)
            // 5 wide, 4 tall turns into 4 wide, 5 tall; the half pixel goes back toward the old left and top.
            for (y in 0 until 4) for (x in 0 until 5) {
                val source = before[(9 + y) * size + 7 + x]
                assertEquals("$interpolation ($x, $y)", source, after[(9 + x) * size + 7 + 3 - y])
            }
            assertEquals("$interpolation: nothing else drawn", 20, after.count { it != 0 })
        }
    }

    @Test fun fourQuarterTurnsGiveBackTheSamePixelsEitherWayAndWithEveryResampling() {
        for (interpolation in SelectionInterpolation.entries) for (clockwise in listOf(true, false)) {
            val surface = block()
            val before = pixels(surface)
            repeat(4) { commit(surface, interpolation) { it.rotated90(clockwise) } }
            assertArrayEquals("$interpolation clockwise=$clockwise", before, pixels(surface))
        }
    }

    @Test fun fourQuarterTurnsInOneTransformAreNoChangeAtAll() {
        val start = SelectionTransformPose(9.5f, 11f, 5f, 4f)
        var pose = start
        repeat(4) { pose = pose.rotated90(clockwise = true) }
        assertTrue(pose.rasterMappingFrom(start).isIdentity)
        pose = start
        repeat(3) { pose = pose.rotated90(clockwise = false) }
        pose = pose.rotated90(clockwise = false)
        assertTrue(pose.rasterMappingFrom(start).isIdentity)
    }

    @Test fun flipsMirrorEveryPixelExactlyAndTwoFlipsGiveThemBack() {
        for (interpolation in SelectionInterpolation.entries) for (horizontal in listOf(true, false)) {
            val surface = block()
            val before = pixels(surface)
            commit(surface, interpolation) { if (horizontal) it.copy(flippedX = true) else it.copy(flippedY = true) }
            val after = pixels(surface)
            for (y in 0 until 4) for (x in 0 until 5) {
                val tx = if (horizontal) 4 - x else x; val ty = if (horizontal) y else 3 - y
                assertEquals("$interpolation horizontal=$horizontal ($x, $y)", before[(9 + y) * size + 7 + x], after[(9 + ty) * size + 7 + tx])
            }
            commit(surface, interpolation) { if (horizontal) it.copy(flippedX = true) else it.copy(flippedY = true) }
            assertArrayEquals("$interpolation flipped back", before, pixels(surface))
        }
    }

    // A one pixel wide white line moved a quarter pixel right: every method's weights show in the row.

    private fun textbookWeight(interpolation: SelectionInterpolation, distance: Double): Double {
        val x = abs(distance)
        fun lanczos(a: Int) = if (x < 1e-9) 1.0 else if (x >= a) 0.0 else a * sin(PI * x) * sin(PI * x / a) / (PI * PI * x * x)
        return when (interpolation) {
            SelectionInterpolation.NEAREST -> error("not a filter")
            SelectionInterpolation.BILINEAR -> (1 - x).coerceAtLeast(0.0)
            SelectionInterpolation.BICUBIC -> if (x < 1) 1.5 * x * x * x - 2.5 * x * x + 1 else if (x < 2) -.5 * x * x * x + 2.5 * x * x - 4 * x + 2 else 0.0
            SelectionInterpolation.LANCZOS2 -> lanczos(2)
            SelectionInterpolation.LANCZOS3 -> lanczos(3)
        }
    }

    /** What column [column] of the moved line should hold: its source sample, filtered from the textbook kernel. */
    private fun expectedAlpha(interpolation: SelectionInterpolation, column: Int, shift: Double): Int {
        val sourceX = column + .5 - shift
        if (interpolation == SelectionInterpolation.NEAREST) return if (floor(sourceX).toInt() == 16) 255 else 0
        val px = sourceX - .5
        val left = floor(px).toInt()
        val taps = (left - 3..left + 4)
        val weights = taps.associateWith { textbookWeight(interpolation, px - it) }
        val total = if (interpolation == SelectionInterpolation.LANCZOS2 || interpolation == SelectionInterpolation.LANCZOS3) weights.values.sum() else 1.0
        return (255 * (weights[16] ?: 0.0) / total).roundToInt().coerceIn(0, 255)
    }

    @Test fun everyResamplingChoiceFiltersAKnownLineAsItsKernelSays() {
        val rows = SelectionInterpolation.entries.associateWith { interpolation ->
            val surface = PixelTileSurface(size, size, 64)
            surface.beginWrite("line").use { write -> for (y in 0 until size) write.setPixel(16, y, -1); write.commit().close() }
            RasterSelectionTransformSession(surface, everything()).use { session ->
                session.update(SelectionAffineTransform(16f, 16f, translateX = .25f), interpolation)
                session.commit()?.transactionRecord?.close()
            }
            val row = (0 until size).map { surface.pixelAt(it, 16) ushr 24 }
            for (column in 10..22) assertEquals("$interpolation column $column of $row", expectedAlpha(interpolation, column, .25).toDouble(), row[column].toDouble(), 1.0)
            // Premultiplied white stays grey, never coloured.
            for (column in 0 until size) {
                val pixel = surface.pixelAt(column, 16)
                assertEquals("$interpolation column $column", pixel ushr 24, pixel and 0xff)
            }
            row
        }
        assertEquals("nearest keeps one hard column", listOf(255), rows.getValue(SelectionInterpolation.NEAREST).filter { it != 0 })
        // The methods are all different filters.
        val distinct = rows.values.toSet()
        assertEquals("every method gives its own row: $rows", SelectionInterpolation.entries.size, distinct.size)
        assertNotEquals(rows[SelectionInterpolation.BICUBIC], rows[SelectionInterpolation.LANCZOS3])
    }

    @Test fun lanczosKeepsAFlatColourFlatWhenScaled() {
        for (interpolation in listOf(SelectionInterpolation.LANCZOS2, SelectionInterpolation.LANCZOS3)) {
            val surface = PixelTileSurface(size, size, 64)
            surface.beginWrite("flat").use { write -> for (y in 4 until 28) for (x in 4 until 28) write.setPixel(x, y, 0xff406080.toInt()); write.commit().close() }
            RasterSelectionTransformSession(surface, everything()).use { session ->
                session.update(SelectionAffineTransform(16f, 16f, scaleX = 1.37f, scaleY = .83f, rotationDegrees = 11f), interpolation)
                session.commit()?.transactionRecord?.close()
            }
            assertEquals(interpolation.name, 0xff406080.toInt(), surface.pixelAt(16, 16))
            assertEquals(interpolation.name, 0xff406080.toInt(), surface.pixelAt(13, 18))
        }
    }
}
