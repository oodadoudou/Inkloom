package app.inkloom.engine.v5.composite

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerPropertyEffectsEdit
import app.inkloom.document.LayerRole
import app.inkloom.document.LayerTextureOverlay
import app.inkloom.document.InkPage
import app.inkloom.document.hasPropertyEffects
import app.inkloom.document.propertyEffects
import app.inkloom.document.textureOverlayStrength
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.*
import org.junit.Test

class TextureOverlayTest {
    private val gray = 0xFF7F7F7F.toInt()
    private val black = 0xFF000000.toInt()
    private val white = -1

    private fun surface(format: PixelTileFormat = PixelTileFormat.PREMULTIPLIED_SRGB_8888, fill: (Int, Int) -> Int?) =
        PixelTileSurface(128, 64, tileSize = 64, pixelFormat = format).also { surface ->
            surface.beginWrite("fixture").run {
                for (y in 0 until 64) for (x in 0 until 128) fill(x, y)?.let { setPixel(x, y, it) }
                commit().close()
            }
        }

    @Test fun overlayKeepsMidGreyAndPushesTowardsTheTexture() {
        assertEquals(.3f, TextureOverlayMath.overlay(.3f, .5f), 1e-5f)
        assertEquals(.7f, TextureOverlayMath.overlay(.7f, .5f), 1e-5f)
        assertEquals(0f, TextureOverlayMath.overlay(.3f, 0f), 1e-5f)
        assertEquals(1f, TextureOverlayMath.overlay(.7f, 1f), 1e-5f)
    }

    @Test fun blendingKeepsBackdropAlphaAndFollowsStrength() {
        val halfGray = 0x80404040.toInt()
        val darkened = TextureOverlayMath.blendRgba8(halfGray, black, 1f)
        assertEquals(0x80, darkened ushr 24)
        assertEquals(0, darkened ushr 16 and 255)
        assertEquals(halfGray, TextureOverlayMath.blendRgba8(halfGray, black, 0f))
        assertEquals(0, TextureOverlayMath.blendRgba8(0, black, 1f))
        // A transparent texture pixel leaves the backdrop alone.
        assertEquals(halfGray, TextureOverlayMath.blendRgba8(halfGray, 0, 1f))
        val half = TextureOverlayMath.blendRgba8(gray, black, .5f)
        assertTrue((half and 255) in 1 until 128)
    }

    @Test fun aTextureLayerModulatesTheLayersBelowInsteadOfDrawingItself() {
        val paper = surface { x, _ -> if (x < 64) gray else null }
        val texture = surface { _, y -> if (y < 32) black else white }
        val cache = PixelGroupProjectionCache(128, 64, tileSize = 64)
        val nodes = listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("paper", paper.snapshot())),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("texture", texture.snapshot(), textureOverlay = 1f)))
        val result = cache.update(nodes).snapshot
        assertTrue((result.pixelAt(10, 10) and 255) <= 1 && result.pixelAt(10, 10) ushr 24 == 255)
        assertTrue((result.pixelAt(10, 50) and 255) >= 253)
        // Nothing below: the texture does not show.
        assertEquals(0, result.pixelAt(100, 10))
        assertEquals(0, cache.update(nodes).recomposedTileCount)
        val weak = PixelGroupProjectionCache(128, 64, tileSize = 64).update(listOf(nodes[0],
            PixelProjectionNode.Paint(PixelLayerProjectionInput("texture", texture.snapshot(), textureOverlay = .5f)))).snapshot
        assertTrue((weak.pixelAt(10, 10) and 255) in 1 until 128)
        val hidden = PixelGroupProjectionCache(128, 64, tileSize = 64).update(listOf(nodes[0],
            PixelProjectionNode.Paint(PixelLayerProjectionInput("texture", texture.snapshot(), visible = false, textureOverlay = 1f)))).snapshot
        assertEquals(gray, hidden.pixelAt(10, 10))
    }

    @Test fun aClippedTextureOnlyTouchesItsBase() {
        val base = surface { x, _ -> if (x < 32) gray else null }
        val other = surface { x, _ -> if (x in 32 until 64) gray else null }
        val texture = surface { _, _ -> black }
        val result = PixelGroupProjectionCache(128, 64, tileSize = 64).update(listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("other", other.snapshot())),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("base", base.snapshot())),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("texture", texture.snapshot(), clipToBaseBelow = true, textureOverlay = 1f)),
        )).snapshot
        assertTrue((result.pixelAt(10, 10) and 255) <= 1 && result.pixelAt(10, 10) ushr 24 == 255)
        assertEquals(gray, result.pixelAt(40, 10))
    }

    @Test fun highPrecisionPagesBlendTheSame() {
        val format = PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16
        val paper = surface(format) { _, _ -> gray }
        val texture = surface(format) { _, _ -> black }
        val result = PixelGroupProjectionCache(128, 64, tileSize = 64, format = format).update(listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("paper", paper.snapshot())),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("texture", texture.snapshot(), textureOverlay = 1f)))).snapshot
        val pixel = result.linearPixelAt(5, 5)
        assertEquals(1f, pixel.alpha, 1e-3f)
        assertEquals(0f, pixel.red, 1e-3f)
    }

    @Test fun textureIsALayerPropertyThatIsOneUndoStepAndRoutesToThePixelCompositor() {
        val layer = InkLayer(id = "t", name = "Texture")
        val page = InkPage(layers = listOf(layer))
        val effects = LayerPropertyEffects(texture = LayerTextureOverlay(.4f))
        assertNull(PixelLayerEffects.of(effects, 300f, 1f))
        val edit = LayerPropertyEffectsEdit("t", layer.propertyEffects, effects)
        val after = requireNotNull(edit.apply(page, false))
        val textured = after.layers.single()
        assertTrue(textured.hasPropertyEffects())
        assertEquals(.4f, textured.textureOverlayStrength)
        assertEquals(page, edit.apply(after, true))
        // Folders cannot be textures.
        val folder = InkLayer(id = "f", name = "Folder", role = LayerRole.FOLDER)
        val folderPage = InkPage(layers = listOf(folder))
        assertNull(requireNotNull(LayerPropertyEffectsEdit("f", folder.propertyEffects, effects).apply(folderPage, false)).layers.single().textureOverlay)
    }

    @Test fun monochromeAlphaThresholdAndWhiteSetting() {
        val mono = LayerExpressionColor(LayerExpressionMode.MONOCHROME)
        val faint = 0x60606060
        assertEquals(0, LayerEffectPixels.expression(faint, mono))
        assertEquals(white, LayerEffectPixels.expression(faint, mono.copy(alphaThreshold = .2f)))
        assertEquals(0, LayerEffectPixels.expression(white, mono.copy(showWhite = false)))
        assertEquals(black, LayerEffectPixels.expression(black, mono.copy(showWhite = false)))
        // The default keeps the old 50% cut.
        assertEquals(128, LayerEffectPixels.monochromeAlphaCutoff(mono))
        assertEquals(1, LayerEffectPixels.monochromeAlphaCutoff(mono.copy(alphaThreshold = 0f)))
    }
}
