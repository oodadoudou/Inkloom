package app.inkloom.engine.v5.selection

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.UniformMaskTiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.IdentityHashMap

/**
 * Selection state on a 64 MP page, as the editor holds it: a wand selection of about 90% of the
 * page, then invert, feather, expand, select all and deselect, each with the document's copy, the
 * marching-ants boundary and the undo snapshots before and after it. A tile holding one alpha is
 * shared, so the state grows with the selection's edges, not its area, and stays inside the budget.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class SelectionMemoryBudgetTest {
    private val side = 8192
    private val holeRadius = side * 0.18f

    /** Everything but a disc in the middle: about 90% of the page, as the wand selects it in page pixels. */
    private fun wandRegion(): SparseAlphaMask = requireNotNull(SparseAlphaMask.fromMatchingBands(side, side, { band, top ->
        val row = IntArray(side)
        for (y in 0 until band.height) {
            val dy = top + y + .5f - side / 2f
            for (x in 0 until side) {
                val dx = x + .5f - side / 2f
                row[x] = if (dx * dx + dy * dy <= holeRadius * holeRadius) 0xff000000.toInt() else -1
            }
            band.setPixels(row, 0, side, 0, y, side, 1)
        }
    }) { it == -1 })

    private class Step(val name: String, val before: MaskTileSurfaceSnapshot, val after: MaskTileSurfaceSnapshot)

    @Test fun aPageWideSelectionStaysInsideTheBudgetThroughEveryStepAndItsUndo() {
        val state = DocumentSelectionRuntime().stateFor("doc", "page", side, side)
        val steps = mutableListOf<Step>()
        var boundary: SparseAlphaMask? = null
        var peak = 0L
        fun held(vararg extra: MaskTileSurfaceSnapshot?) = distinctBytes(steps.flatMap { listOf(it.before, it.after) } +
            listOfNotNull(state.snapshot(), boundary?.surface?.snapshot()) + extra.filterNotNull())
        fun step(name: String, produce: () -> SparseAlphaMask?) {
            val before = state.snapshot()
            val produced = produce()
            peak = maxOf(peak, held(produced?.surface?.snapshot()))
            state.replaceFrom(produced?.surface?.snapshot())
            boundary = SparseAlphaMask.fromSurface(state.surface())?.boundary()
            steps += Step(name, before, state.snapshot())
            peak = maxOf(peak, held(produced?.surface?.snapshot()))
            println("SELECTION-MEMORY $name: selection=${mb(state.retainedByteSize)} boundary=${mb(boundary?.surface?.retainedByteSize ?: 0)} " +
                "held=${mb(held())}")
        }
        step("wand 90%") { wandRegion() }
        val selected = state.snapshot()
        assertTrue("the wand selects about 90% of the page", coverage(selected) in .88..0.92)
        step("invert") { SparseAlphaMask.fromSurface(state.surface())?.inverted() }
        assertTrue("invert leaves about 10%", coverage(state.snapshot()) in .08..0.12)
        step("feather 8") { SparseAlphaMask.fromSurface(state.surface())?.feathered(8f) }
        step("expand 4") { SparseAlphaMask.fromSurface(state.surface())?.morphed(4, dilate = true) }
        step("select all") { SparseAlphaMask.full(side.toFloat(), side.toFloat()) }
        step("deselect") { null }
        println("SELECTION-MEMORY peak held: ${mb(peak)}")
        assertTrue("selection state peaked at ${mb(peak)}", peak <= BUDGET_BYTES)

        // Undo back to nothing and redo to the end; every step lands exactly, sharing the snapshots' tiles.
        val heldBefore = held()
        steps.asReversed().forEach { step ->
            state.replaceFrom(step.before)
            assertSameAlpha("undo ${step.name}", step.before, state.snapshot())
        }
        steps.forEach { step ->
            state.replaceFrom(step.after)
            assertSameAlpha("redo ${step.name}", step.after, state.snapshot())
        }
        state.replaceFrom(steps[0].after)
        assertSameAlpha("the wand's selection again", selected, state.snapshot())
        assertEquals("undo and redo add no tiles of their own", heldBefore, held())
    }

    @Test fun anUnchangedTileIsSharedByTheSnapshotsOnBothSidesOfAStep() {
        val state = DocumentSelectionRuntime().stateFor("doc", "page", side, side)
        state.replaceFrom(wandRegion().surface.snapshot())
        val before = state.snapshot()
        // Expanding the hole's edge rewrites the tiles near it; the page's far corner is untouched.
        state.replaceFrom(SparseAlphaMask.fromSurface(state.surface())?.morphed(3, dilate = false)?.surface?.snapshot())
        val after = state.snapshot()
        val corner = PixelTileKey(0, 0)
        val centreEdge = PixelTileKey((side / 2 + holeRadius.toInt()) / before.tileSize, side / 2 / before.tileSize)
        assertTrue(before.tileAlpha(centreEdge) !== after.tileAlpha(centreEdge))
        assertTrue("a tile no step changed is one array in both snapshots", before.tileAlpha(PixelTileKey(5, 5)) === after.tileAlpha(PixelTileKey(5, 5)))
        assertEquals(255, after.uniformAlphaAt(PixelTileKey(5, 5)))
        assertTrue(after.uniformAlphaAt(corner) < 0)
    }

    private fun coverage(snapshot: MaskTileSurfaceSnapshot): Double {
        var selected = 0L
        val size = snapshot.tileSize
        for (row in 0 until (side + size - 1) / size) for (column in 0 until (side + size - 1) / size) {
            val key = PixelTileKey(column, row)
            val uniform = snapshot.uniformAlphaAt(key)
            selected += if (uniform >= 0) (if (uniform >= 128) size.toLong() * size else 0) else
                snapshot.copyAlpha(PixelRect(column * size, row * size, column * size + size, row * size + size)).count { (it.toInt() and 0xff) >= 128 }.toLong()
        }
        return selected.toDouble() / (side.toLong() * side)
    }

    private fun assertSameAlpha(message: String, expected: MaskTileSurfaceSnapshot, actual: MaskTileSurfaceSnapshot) {
        assertEquals(message, expected.defaultAlpha, actual.defaultAlpha)
        val size = expected.tileSize
        for (row in 0 until (side + size - 1) / size) for (column in 0 until (side + size - 1) / size) {
            val key = PixelTileKey(column, row)
            val uniform = expected.uniformAlphaAt(key)
            if (uniform >= 0 && uniform == actual.uniformAlphaAt(key)) continue
            val rect = PixelRect(column * size, row * size, column * size + size, row * size + size)
            assertTrue("$message: tile $key differs", expected.copyAlpha(rect).contentEquals(actual.copyAlpha(rect)))
        }
    }

    /** Bytes of the distinct tile arrays the snapshots hold; the shared uniform arrays cost nothing. */
    private fun distinctBytes(snapshots: List<MaskTileSurfaceSnapshot>): Long {
        val seen = IdentityHashMap<ByteArray, Unit>()
        var total = 0L
        snapshots.forEach { snapshot -> snapshot.tileInfo.forEach { info ->
            val alpha = snapshot.tileAlpha(info.key) ?: return@forEach
            if (UniformMaskTiles.alphaOf(alpha, snapshot.tileSize) < 0 && seen.put(alpha, Unit) == null) total += alpha.size
        } }
        return total
    }

    private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1048576.0)

    private companion object {
        /** Selection state allowed at any moment on a 64 MP page. */
        const val BUDGET_BYTES = 64L * 1024 * 1024
    }
}
