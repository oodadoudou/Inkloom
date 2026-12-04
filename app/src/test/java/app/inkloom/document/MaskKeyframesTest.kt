package app.inkloom.document

import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskKeyframesTest {
    private fun masked(linked: Boolean, motion: LayerMotion) = InkLayer(id = "a", name = "A", mask = LayerMask(linked = linked), motion = motion)

    @Test fun aLinkedMaskMovesWithItsLayer() {
        val layers = listOf(masked(true, LayerMotion(listOf(MotionKey(0, x = 10f)))))
        val masks = LayerMotionEdits.maskTransforms(layers, mapOf("a" to LayerPose(x = 10f)), emptyMap(), 1f, 50f, 50f)
        assertEquals(10f, masks.getValue("a").e, .001f)
    }

    @Test fun anUnlinkedMaskStaysUnlessItHasItsOwnKeys() {
        val layers = listOf(masked(false, LayerMotion(listOf(MotionKey(0, x = 10f)))))
        val still = LayerMotionEdits.maskTransforms(layers, mapOf("a" to LayerPose(x = 10f)), emptyMap(), 1f, 50f, 50f)
        assertTrue(still.getValue("a").isIdentity)
        val keyed = LayerMotionEdits.maskTransforms(layers, mapOf("a" to LayerPose(x = 10f)), mapOf("a" to LayerPose(y = 7f)), 1f, 50f, 50f)
        assertEquals(0f, keyed.getValue("a").e, .001f); assertEquals(7f, keyed.getValue("a").f, .001f)
    }

    @Test fun aFolderMaskMovesByItsOwnKeysAndWithItsFolderWhileLinked() {
        val child = InkLayer(id = "c", name = "C", parentId = "f")
        fun folder(linked: Boolean) = InkLayer(id = "f", name = "F", role = LayerRole.FOLDER, mask = LayerMask(linked = linked),
            motion = LayerMotion(listOf(MotionKey(0, x = 4f))))
        val own = LayerMotionEdits.maskTransforms(listOf(folder(false), child), emptyMap(), mapOf("f" to LayerPose(x = 6f)), 1f, 50f, 50f)
        assertEquals(6f, own.getValue("f").e, .001f)
        val linked = LayerMotionEdits.maskTransforms(listOf(folder(true), child), mapOf("f" to LayerPose(x = 4f)), emptyMap(), 1f, 50f, 50f)
        assertEquals(4f, linked.getValue("f").e, .001f)
    }

    @Test fun maskKeysPlayBetweenKeysAndOldMotionStillReads() {
        val motion = LayerMotion(maskKeys = listOf(MotionKey(0, x = 0f), MotionKey(10, x = 20f)))
        assertEquals(10f, motion.maskAt(5)!!.x, .01f)
        val page = InkPage(layers = listOf(masked(false, motion)), timeline = PageTimeline(frames = 12))
        assertEquals(10f, AnimationClock.stateAt(page, AnimationClock.WHOLE_PAGE, 5).maskPoses.getValue("a").x, .01f)
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(LayerMotion.serializer(), """{"keys":[{"frame":0,"x":3.0}]}""")
        assertTrue(old.maskKeys.isEmpty())
    }

    @Test fun aMovedMaskCarriesItsPixelsAndKeepsItsDefaultOutside() {
        val source = MaskTileSurface(64, 64, 64)
        source.beginWrite("dot").use { write -> write.editTile(PixelTileKey(0, 0), PixelRect(0, 0, 64, 64)) { bytes, stride -> bytes[10 * stride + 10] = 255.toByte() }; write.commit() }
        val moved = MaskMotionRaster.transform(source.snapshot(), Affine2D.translate(5f, 0f))
        assertEquals(255, moved.alphaAt(15, 10)); assertEquals(0, moved.alphaAt(10, 10))
        val showAll = MaskTileSurface(64, 64, 64, initialDefaultAlpha = 255)
        showAll.beginWrite("hole").use { write -> write.editTile(PixelTileKey(0, 0), PixelRect(0, 0, 64, 64)) { bytes, stride -> bytes[10 * stride + 10] = 0 }; write.commit() }
        val shifted = MaskMotionRaster.transform(showAll.snapshot(), Affine2D.translate(-20f, 0f))
        assertEquals("a show-all mask stays show-all where it moved away", 255, shifted.alphaAt(60, 30))
    }
}
