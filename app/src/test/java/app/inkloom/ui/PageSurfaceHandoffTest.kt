package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.PageGeometryEdit
import app.inkloom.document.RasterTileSurfaceRef
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class PageSurfaceHandoffTest {
    private fun page(width: Int, name: String) = InkPage(id = "p", width = width.toFloat(), height = 2560f,
        layers = listOf(InkLayer(id = "ink", name = "Layer 1", rasterTileSurface = RasterTileSurfaceRef(name, name, width, 2560, 128, 1))))

    private fun runtime(width: Int) = RasterLayerSurfaceRuntime(width) { _, _, w -> PixelTileSurface(w, 2560) }

    @Test
    fun undoingAndRedoingAGrowthBringsBackTheSurfacesItsUndoStepsDrewOn() {
        val handoff = PageSurfaceHandoff()
        val small = page(2560, "small"); val grown = page(3584, "grown")
        val edit = PageGeometryEdit(small, grown)
        fun compose(page: InkPage) = runtime(page.width.toInt()).let { handoff.attach(it, page); it.reconcile(page).getValue("ink") }

        val first = compose(small)
        handoff.apply(edit, undo = false) { true }
        val second = compose(grown)
        assertNotSame(first, second)
        handoff.apply(edit, undo = true) { true }
        assertSame(first, compose(small))
        handoff.apply(edit, undo = false) { true }
        assertSame(second, compose(grown))
    }

    @Test
    fun aStrokeUndoneWithTheGrowthIsSavedForThePageItBelongsTo() {
        val handoff = PageSurfaceHandoff()
        val small = page(2560, "small"); val grown = page(3584, "grown")
        val edit = PageGeometryEdit(small, grown)
        val first = runtime(2560).let { handoff.attach(it, small); it.reconcile(small).getValue("ink") }
        handoff.apply(edit, undo = false) { true }
        runtime(3584).let { handoff.attach(it, grown); it.reconcile(grown) }
        val generation = handoff.generation("ink")
        handoff.apply(edit, undo = true) { true }

        // The canvas is still composed for the grown page, but the stroke's undo belongs to the small one.
        assertEquals(small, handoff.pageFor(grown))
        assertFalse(generation == handoff.generation("ink"))
        val saved = page(2560, "saved")
        handoff.accept(small, "ink", requireNotNull(saved.layers.single().rasterTileSurface), 0)
        // Composed first for the page as it went back, then with the save, it stays on the same surface.
        val runtime = runtime(2560)
        handoff.attach(runtime, small)
        assertSame(first, runtime.reconcile(small).getValue("ink"))
        handoff.attach(runtime, saved)
        assertSame(first, runtime.reconcile(saved).getValue("ink"))
        assertEquals(saved, handoff.pageFor(saved))
    }

    @Test
    fun aRefusedEditHandsNothingOver() {
        val handoff = PageSurfaceHandoff()
        val small = page(2560, "small")
        assertFalse(handoff.apply(PageGeometryEdit(small, page(3584, "grown")), undo = false) { false })
        assertEquals(small, handoff.pageFor(small))
        assertEquals(0, handoff.generation("ink"))
    }
}
