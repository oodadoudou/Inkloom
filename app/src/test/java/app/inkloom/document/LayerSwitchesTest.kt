package app.inkloom.document

import app.inkloom.engine.v5.composite.PixelGroupProjectionCache
import app.inkloom.engine.v5.composite.PixelLayerProjectionInput
import app.inkloom.engine.v5.composite.PixelProjectionNode
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.raster.DryBlend
import app.inkloom.engine.v5.raster.DryInkDefinition
import app.inkloom.engine.v5.raster.DryInkPaintOp
import app.inkloom.engine.v5.raster.PaintOpContext
import app.inkloom.engine.v5.raster.PublishablePaintOpSession
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.settings.ReferenceTarget
import app.inkloom.ui.ReferenceLayerGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The layer palette's four switches: clip, lock transparent pixels, selection source and folder open, judged by what they change. */
class LayerSwitchesTest {
    private val size = 64
    private val red = 0xffff0000.toInt()
    private val blue = 0xff0000ff.toInt()

    /** A layer whose left half (x < 32) is [color]; the right half is empty. */
    private fun leftHalf(color: Int) = PixelTileSurface(size, size).also { surface ->
        surface.beginWrite("left half").run {
            for (y in 0 until size) for (x in 0 until size / 2) setPixel(x, y, color)
            commit().close()
        }
    }

    private fun full(color: Int) = PixelTileSurface(size, size).also { surface ->
        surface.beginWrite("full").run {
            for (y in 0 until size) for (x in 0 until size) setPixel(x, y, color)
            commit().close()
        }
    }

    /** The page as the editor composites it: each layer's pixels with the layer's own clip flag. */
    private fun composite(page: InkPage, pixels: Map<String, PixelTileSurface>): PixelTileSurface {
        val cache = PixelGroupProjectionCache(size, size)
        val nodes = LayerCompositingTree.project<PixelProjectionNode>(page.layers,
            paint = { layer -> pixels[layer.id]?.let { PixelProjectionNode.Paint(PixelLayerProjectionInput(layer.id, it.snapshot(),
                visible = layer.visible, clipToBaseBelow = layer.clippedToBelow)) } },
            group = { layer, children -> PixelProjectionNode.Group(layer.id, children, clipToBaseBelow = layer.clippedToBelow) })
        val result = cache.update(nodes).snapshot
        return PixelTileSurface(size, size).also { out ->
            out.beginWrite("result").run {
                for (y in 0 until size) for (x in 0 until size) setPixel(x, y, result.pixelAt(x, y))
                commit().close()
            }
        }
    }

    @Test fun clipToLayerBelowShowsTheUpperLayerOnlyWhereTheLowerHasPaint() {
        val base = InkLayer(id = "base", name = "Base")
        val shading = InkLayer(id = "shading", name = "Shading")
        val page = InkPage(layers = listOf(base, shading))
        val pixels = mapOf(base.id to leftHalf(red), shading.id to full(blue))

        val unclipped = composite(page, pixels)
        assertEquals("unclipped, the upper layer covers everything", blue, unclipped.pixelAt(48, 10))

        val clipped = requireNotNull(LayerClippingEdit(shading.id, false, true).apply(page))
        assertTrue(clipped.layers.single { it.id == shading.id }.clippedToBelow)
        val result = composite(clipped, pixels)
        assertEquals("inside the base the clipped layer shows", blue, result.pixelAt(10, 10))
        assertEquals("outside the base nothing shows", 0, result.pixelAt(48, 10) ushr 24)

        val undone = requireNotNull(LayerClippingEdit(shading.id, false, true).apply(clipped, undo = true))
        assertEquals("switching it off brings the whole layer back", blue, composite(undone, pixels).pixelAt(48, 10))
        assertNull("a through folder cannot clip",
            LayerClippingEdit("folder", false, true).apply(InkPage(layers = listOf(InkLayer(id = "folder", name = "F", role = LayerRole.FOLDER, passThrough = true)))))
    }

    private fun strokeAcross(surface: PixelTileSurface, blend: DryBlend) {
        val op = DryInkPaintOp(surface, DryInkDefinition(20f, 0xff00aa00.toInt(), minimumPressureScale = 1f, blend = blend))
        val session = op.begin(PaintOpContext(1L, surface.revision, "test")) as PublishablePaintOpSession
        session.apply(PaintBatch(1L, 0L, listOf(4f, 60f).mapIndexed { i, x -> StrokeSample(i.toLong(), DocumentPoint(x, 32f), i * 4_000_000L, 1f, 0f, 0f) }, null, false))
        session.finish(PaintBatch.empty(1L, 1L, true))
        session.publish().record.close()
    }

    @Test fun lockTransparentPixelsKeepsAStrokeInsideThePaintAlreadyThere() {
        val page = InkPage(layers = listOf(InkLayer(id = "ink", name = "Ink")))
        val locked = LayerSwitches.toggleAlphaLock(page, "ink")
        assertTrue(locked.layers.single().alphaLock)

        val lockedPixels = leftHalf(red)
        strokeAcross(lockedPixels, requireNotNull(LayerSwitches.strokeBlend(erase = false, alphaLocked = locked.layers.single().alphaLock)))
        assertEquals("paint over the locked layer's pixels takes the stroke colour", 0xff00aa00.toInt(), lockedPixels.pixelAt(16, 32))
        assertEquals("its alpha stays", 255, lockedPixels.pixelAt(16, 32) ushr 24)
        assertEquals("the transparent half stays transparent", 0, lockedPixels.pixelAt(48, 32) ushr 24)
        assertNull("erasing a locked layer is refused", LayerSwitches.strokeBlend(erase = true, alphaLocked = true))
        assertEquals("unless the preference lets the eraser through", DryBlend.DESTINATION_OUT, LayerSwitches.strokeBlend(erase = true, alphaLocked = true, eraseLocked = true))
        assertEquals("painting stays on the pixels there are", DryBlend.SOURCE_ATOP, LayerSwitches.strokeBlend(erase = false, alphaLocked = true, eraseLocked = true))

        val unlocked = LayerSwitches.toggleAlphaLock(locked, "ink")
        assertFalse(unlocked.layers.single().alphaLock)
        val free = leftHalf(red)
        strokeAcross(free, requireNotNull(LayerSwitches.strokeBlend(erase = false, alphaLocked = unlocked.layers.single().alphaLock)))
        assertEquals("unlocked, the stroke lands on the empty half too", 255, free.pixelAt(48, 32) ushr 24)

        val folder = InkPage(layers = listOf(InkLayer(id = "f", name = "F", role = LayerRole.FOLDER)))
        assertFalse("a folder has no pixels of its own to lock", LayerSwitches.toggleAlphaLock(folder, "f").layers.single().alphaLock)
    }

    @Test fun useAsSelectionSourceIsWhatToolsReadWhenTheyReferToReferenceLayers() {
        val lines = InkLayer(id = "lines", name = "Lines")
        val folder = InkLayer(id = "folder", name = "Folder", role = LayerRole.FOLDER)
        val inside = InkLayer(id = "inside", name = "Inside", parentId = folder.id)
        val colour = InkLayer(id = "colour", name = "Colour")
        val page = InkPage(layers = listOf(lines, folder, inside, colour))
        assertTrue(LayerSwitches.selectionSources(page.layers).isEmpty())

        val flagged = requireNotNull(LayerReferenceFlagEdit(lines.id, LayerReferenceFlag.REFERENCE, false, true).apply(page))
        assertEquals(setOf(lines.id), LayerSwitches.selectionSources(flagged.layers))
        val sources = LayerSwitches.selectionSources(flagged.layers)
        assertEquals("the fill and wand read the source, not the layer being painted", setOf(lines.id),
            ReferenceLayerGroups.ids(ReferenceTarget.REFERENCE_LAYERS, sources, colour.id, flagged.layers))

        val withFolder = requireNotNull(LayerReferenceFlagEdit(folder.id, LayerReferenceFlag.REFERENCE, false, true).apply(flagged))
        assertEquals("a flagged folder lends its layers", setOf(lines.id, folder.id, inside.id), LayerSwitches.selectionSources(withFolder.layers))
        val off = requireNotNull(LayerReferenceFlagEdit(lines.id, LayerReferenceFlag.REFERENCE, false, true).apply(withFolder, undo = true))
        assertFalse(lines.id in LayerSwitches.selectionSources(off.layers))
    }

    @Test fun aFolderOpensAndClosesInTheLayerList() {
        val folder = InkLayer(id = "folder", name = "Folder", role = LayerRole.FOLDER)
        val child = InkLayer(id = "child", name = "Child", parentId = folder.id)
        val other = InkLayer(id = "other", name = "Other")
        val page = InkPage(layers = listOf(other, folder, child))
        assertEquals(listOf("folder", "child", "other"), LayerHierarchy.panelOrder(page.layers).map { it.id })

        val closed = LayerSwitches.toggleFolderCollapsed(page, folder.id)
        assertTrue(closed.layers.single { it.id == folder.id }.collapsed)
        assertEquals("a closed folder hides its layers", listOf("folder", "other"), LayerHierarchy.panelOrder(closed.layers).map { it.id })
        assertEquals("they still draw", page.layers.map { it.id }, closed.layers.map { it.id })

        val open = LayerSwitches.toggleFolderCollapsed(closed, folder.id)
        assertEquals(page, open)
        assertEquals("a layer that is not a folder does not change", page, LayerSwitches.toggleFolderCollapsed(page, other.id))
    }
}
