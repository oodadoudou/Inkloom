package app.inkloom.document

import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerKeyframesTest {
    private val motion = LayerMotion(listOf(MotionKey(10, x = 100f, scale = 2f, rotation = 90f, opacity = 0f), MotionKey(0, opacity = 1f)))

    @Test fun keysHoldBeforeTheFirstAndAfterTheLast() {
        assertEquals(LayerPose.IDENTITY, motion.at(-3))
        assertEquals(LayerPose(100f, 0f, 2f, 90f, 0f), motion.at(40))
        assertEquals(LayerPose.IDENTITY, LayerMotion().at(5))
    }

    @Test fun linearKeysMixAtASteadyRate() {
        val quarter = motion.at(2)
        assertEquals(20f, quarter.x, 1e-4f); assertEquals(1.2f, quarter.scale, 1e-4f)
        assertEquals(18f, quarter.rotation, 1e-4f); assertEquals(.8f, quarter.opacity, 1e-4f)
    }

    @Test fun easedKeysStartAndEndSlowly() {
        val eased = motion.copy(keys = motion.keys.map { if (it.frame == 0) it.copy(ease = KeyEase.EASE) else it })
        assertEquals("the middle is the same", 50f, eased.at(5).x, 1e-4f)
        assertEquals("smoothstep at a fifth", 10.4f, eased.at(2).x, 1e-3f)
        assertTrue(eased.at(9).x > motion.at(9).x)
        assertEquals(0f, Keyframes.ease(0f, KeyEase.EASE), 0f); assertEquals(1f, Keyframes.ease(1f, KeyEase.EASE), 0f)
    }

    @Test fun editsKeyTheFrameAndDropAnEmptyMotion() {
        val page = InkPage(layers = listOf(InkLayer(id = "a", name = "A")))
        val keyed = LayerMotionEdits.setPose(page, "a", 4, LayerPose(x = 3f))
        assertEquals(listOf(4), keyed.layers.single().motion!!.keys.map { it.frame })
        val eased = LayerMotionEdits.update(keyed, "a") { it.with(it.keyAt(4)!!.copy(ease = KeyEase.EASE)) }
        val moved = LayerMotionEdits.setPose(eased, "a", 4, LayerPose(x = 7f))
        assertEquals("setting a pose keeps the key's ease", KeyEase.EASE, moved.layers.single().motion!!.keyAt(4)!!.ease)
        assertEquals(7f, moved.layers.single().motion!!.keyAt(4)!!.x, 0f)
        assertNull(LayerMotionEdits.update(moved, "a") { it.without(4) }.layers.single().motion)
    }

    @Test fun aPoseTurnsAndScalesAboutThePivotAndMovesInRenderPixels() {
        val matrix = LayerPose(x = 10f, y = 0f, scale = 2f, rotation = 90f).matrix(unit = .5f, centerX = 50f, centerY = 50f)
        // The pivot moves by x × unit only.
        assertEquals(55f, matrix.mapX(50f, 50f), 1e-3f); assertEquals(50f, matrix.mapY(50f, 50f), 1e-3f)
        // A point right of the pivot turns a quarter clockwise (down on screen) and doubles its distance.
        assertEquals(55f, matrix.mapX(60f, 50f), 1e-3f); assertEquals(70f, matrix.mapY(60f, 50f), 1e-3f)
        val back = matrix.inverted()!!
        assertEquals(60f, back.mapX(55f, 70f), 1e-3f); assertEquals(50f, back.mapY(55f, 70f), 1e-3f)
    }

    @Test fun aMovingFolderCarriesItsLayers() {
        val page = InkPage(layers = listOf(InkLayer(id = "f", name = "F", role = LayerRole.FOLDER), InkLayer(id = "a", name = "A", parentId = "f"),
            InkLayer(id = "b", name = "B")))
        val transforms = LayerMotionEdits.transforms(page, mapOf("f" to LayerPose(x = 4f), "a" to LayerPose(y = 2f)), 1f, 0f, 0f)
        assertEquals(setOf("a"), transforms.keys)
        assertEquals(4f, transforms.getValue("a").e, 1e-6f); assertEquals(2f, transforms.getValue("a").f, 1e-6f)
        assertTrue("opacity alone moves nothing", LayerMotionEdits.transforms(page, mapOf("a" to LayerPose(opacity = .5f)), 1f, 0f, 0f).isEmpty())
    }

    @Test fun movedPixelsLandAsHardPixelsOrSmoothly() {
        val source = PixelTileSurface(16, 16).apply { beginWrite("ink").use { it.setPixel(3, 4, RED); it.commit().close() } }.snapshot()
        val shifted = LayerMotionRaster.transform(source, Affine2D.translate(5f, 2f), nearest = true).snapshot()
        assertEquals(RED, shifted.pixelAt(8, 6)); assertEquals(0, shifted.pixelAt(3, 4))
        // A quarter turn clockwise about the centre carries the pixel at (3, 4) to (11, 3).
        val turned = LayerMotionRaster.transform(source, Affine2D.translate(8f, 8f) * Affine2D.rotate(90f) * Affine2D.translate(-8f, -8f), nearest = true).snapshot()
        assertEquals(RED, turned.pixelAt(11, 3))
        val half = LayerMotionRaster.transform(source, Affine2D.translate(.5f, 0f), nearest = false).snapshot()
        assertEquals("a half-pixel move splits the pixel", 128f, (half.pixelAt(3, 4) ushr 24 and 255).toFloat(), 1f)
        assertEquals(128f, (half.pixelAt(4, 4) ushr 24 and 255).toFloat(), 1f)
    }

    private companion object { const val RED = 0xFFFF0000.toInt() }

    @Test fun maskKeysStayWithoutLayerKeys() {
        val page = InkPage(layers = listOf(InkLayer(id = "a", name = "A")))
        val masked = LayerMotionEdits.setMaskPose(page, "a", 4, LayerPose(x = 30f))
        assertEquals(listOf(4), masked.layers.single().motion?.maskKeys?.map { it.frame })
        val keyed = LayerMotionEdits.setPose(masked, "a", 0, LayerPose(x = 10f))
        val unkeyed = LayerMotionEdits.update(keyed, "a") { it.without(0) }
        assertEquals(30f, unkeyed.layers.single().motion?.maskAt(4)?.x ?: 0f, 1e-4f)
    }
}
