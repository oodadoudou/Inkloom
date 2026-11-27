package app.inkloom.document

import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.tools.RasterImageFilter
import org.junit.Assert.*
import org.junit.Test

/** CSP 5.0: tonal correction and filters on every selected layer, as one undo step. */
class RasterLayersFilterEditTest {
    private fun ref(id: String, revision: Long = 1) = RasterTileSurfaceRef("/$id.json", id, 64, 64, 64, revision)

    @Test fun oneEditReplacesEveryLayerAndUndoRestoresThemAll() {
        val a = InkLayer(id = "a", name = "A", rasterTileSurface = ref("a"), rasterRotationQuarterTurns = 1)
        val b = InkLayer(id = "b", name = "B", rasterTileSurface = ref("b"))
        val page = InkPage(layers = defaultInkLayers() + a + b)
        val edit = RasterLayerFilterEdit(listOf(RasterLayerFilterEdit.Patch("a", ref("a"), 1, ref("a2", 2)),
            RasterLayerFilterEdit.Patch("b", ref("b"), 0, ref("b2", 2))))
        val filtered = requireNotNull(edit.apply(page, false))
        assertEquals(ref("a2", 2), filtered.layers.single { it.id == "a" }.rasterTileSurface)
        assertEquals(0, filtered.layers.single { it.id == "a" }.rasterRotationQuarterTurns)
        assertEquals(ref("b2", 2), filtered.layers.single { it.id == "b" }.rasterTileSurface)
        assertEquals(page, edit.apply(filtered, true))
        assertEquals(listOf("a", "b"), edit.layerIds)
    }

    @Test fun itAppliesToAllLayersOrToNone() {
        val a = InkLayer(id = "a", name = "A", rasterTileSurface = ref("a"))
        val b = InkLayer(id = "b", name = "B", rasterTileSurface = ref("changed"))
        val page = InkPage(layers = listOf(a, b))
        val edit = RasterLayerFilterEdit(listOf(RasterLayerFilterEdit.Patch("a", ref("a"), 0, ref("a2", 2)),
            RasterLayerFilterEdit.Patch("b", ref("b"), 0, ref("b2", 2))))
        assertNull(edit.apply(page, false))
        assertThrows(IllegalArgumentException::class.java) { RasterLayerFilterEdit(emptyList()) }
        assertThrows(IllegalArgumentException::class.java) {
            RasterLayerFilterEdit(listOf(RasterLayerFilterEdit.Patch("a", null, 0, ref("x")), RasterLayerFilterEdit.Patch("a", null, 0, ref("y"))))
        }
    }

    @Test fun targetsAreTheFilterableSelectedLayersInPageOrder() {
        val folder = InkLayer(id = "f", name = "Folder", role = LayerRole.FOLDER)
        val locked = InkLayer(id = "l", name = "Locked", locked = true)
        val hidden = InkLayer(id = "h", name = "Hidden", visible = false)
        val vector = InkLayer(id = "v", name = "Vector", vector = VectorLayerContent())
        val tone = InkLayer(id = "t", name = "Tone", generator = LayerGenerator.Tone())
        val b = InkLayer(id = "b", name = "B")
        val a = InkLayer(id = "a", name = "A")
        val page = InkPage(layers = listOf(a, folder, locked, hidden, vector, tone, b))
        val all = setOf("b", "a", "f", "l", "h", "v", "t")
        assertEquals(listOf("a", "b"), RasterFilterTargets.resolve(page, all).getOrThrow().map { it.id })
        assertEquals(listOf("a"), RasterFilterTargets.resolve(page, setOf("a")).getOrThrow().map { it.id })
        assertEquals("Rasterize this vector layer before filtering it", RasterFilterTargets.resolve(page, setOf("v")).exceptionOrNull()?.message)
        assertTrue(RasterFilterTargets.resolve(page, setOf("v", "t", "f")).isFailure)
        assertTrue(RasterFilterTargets.resolve(page, emptySet()).isFailure)
    }

    @Test fun theSameTonalCorrectionGivesEachLayerItsOwnResult() {
        fun layer(color: Int) = PixelTileSurface(64, 64, tileSize = 64).also { s ->
            s.beginWrite("fixture").run { setPixel(5, 5, color); commit().close() }
        }
        val effect = RasterImageFilter.Effect.Tonal(LayerAdjustment(kind = LayerAdjustmentKind.INVERT))
        val results = listOf(0xFF000000.toInt(), 0xFFFF0000.toInt()).map { RasterImageFilter.apply(layer(it).snapshot(), effect).pixelAt(5, 5) }
        assertEquals(listOf(-1, 0xFF00FFFF.toInt()), results)
    }
}
