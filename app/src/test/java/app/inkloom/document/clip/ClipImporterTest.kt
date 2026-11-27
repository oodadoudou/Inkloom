package app.inkloom.document.clip

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerRole
import app.inkloom.document.MaskTileSurfaceRef
import app.inkloom.document.PageBackground
import app.inkloom.document.RasterTileSurfaceRef
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ClipImporterTest {
    @get:Rule val temp = TemporaryFolder()

    private val rasters = mutableMapOf<String, PixelTileSurface>()
    private val masks = mutableMapOf<String, MaskTileSurfaceSnapshot>()
    private fun saveRaster(surface: PixelTileSurface) = RasterTileSurfaceRef("mem/${rasters.size}", surface.surfaceId, surface.logicalWidth,
        surface.logicalHeight, surface.tileSize, surface.revision).also { rasters[it.manifestAssetPath] = surface }
    private fun saveMask(mask: MaskTileSurfaceSnapshot) = MaskTileSurfaceRef("mask/${masks.size}", mask.surfaceId, mask.logicalWidth,
        mask.logicalHeight, mask.tileSize, mask.revision, mask.defaultAlpha, mask.tileCount).also { masks[it.assetPath] = mask }

    private val white = 0xFFFFFFFFL

    private fun layer(id: Long, name: String, type: Long, next: Long = 0, vararg extra: Pair<String, Any?>): Map<String, Any?> = mapOf(
        "MainId" to id, "LayerName" to name, "LayerType" to type, "LayerLock" to 0L, "LayerClip" to 0L, "LayerFolder" to 0L,
        "LayerVisibility" to 1L, "LayerOpacity" to 256L, "LayerComposite" to 0L, "LayerNextIndex" to next, "LayerFirstChildIndex" to 0L,
        "LayerOffsetX" to 0L, "LayerOffsetY" to 0L, "LayerRenderOffscrOffsetX" to 0L, "LayerRenderOffscrOffsetY" to 0L,
        "LayerRenderMipmap" to 0L, "LayerLayerMaskMipmap" to 0L,
    ) + extra

    /**
     * A 300 × 260 canvas: paper (blue-grey), raster "ink" (offset +10, +20) clipped and locked,
     * folder "f" (closed, multiply) holding masked "inner", a pass-through folder, an invert
     * correction layer, an unknown correction, a vector layer and a story-info layer.
     */
    private fun build(): ClipImportResult {
        val ink = ClipFixtures.externalId(1); val mask = ClipFixtures.externalId(2); val inner = ClipFixtures.externalId(3)
        val red = ClipFixtures.colorBlock(255, 255, 0, 0)
        val maskRaw = ByteArray(65_536) { if (it % 256 < 128) -1 else 0 }
        val (bytes, offsets) = ClipFixtures.container(listOf(
            ink to ClipFixtures.payload(ClipPixelKind.COLOR, 4, mapOf(0 to red)),
            mask to ClipFixtures.payload(ClipPixelKind.ALPHA, 4, mapOf(0 to maskRaw)),
            inner to ClipFixtures.payload(ClipPixelKind.GRAY, 4, mapOf(3 to ByteArray(131_072) { if (it < 65_536) -1 else 0x40 })),
        ), ByteArray(16))
        val file = ClipFixtures.write(temp.root, "kit.clip", bytes)
        fun invert() = ByteBuffer.allocate(8).putInt(6).putInt(0).array()
        val tables = FakeClipTables(mapOf(
            "Canvas" to listOf(mapOf("MainId" to 1L, "CanvasUnit" to 0L, "CanvasWidth" to 300.0, "CanvasHeight" to 260.0, "CanvasResolution" to 350.0, "CanvasRootFolder" to 2L)),
            "Layer" to listOf(
                layer(2, "", 256, extra = arrayOf("LayerFolder" to 1L, "LayerFirstChildIndex" to 4L)),
                layer(4, "紙張", 1584, next = 3, extra = arrayOf("DrawColorEnable" to 1L, "DrawColorMainRed" to 0x20FFFFFFL, "DrawColorMainGreen" to 0x40FFFFFFL, "DrawColorMainBlue" to 0x80FFFFFFL)),
                layer(3, "ink", 1, next = 5, extra = arrayOf("LayerRenderMipmap" to 10L, "LayerClip" to 1L, "LayerLock" to 17L, "LayerOpacity" to 128L,
                    "LayerComposite" to 10L, "LayerOffsetX" to 10L, "LayerOffsetY" to 20L, "LayerUsePaletteColor" to 1L,
                    "LayerPaletteRed" to 0x50FFFFFFL, "LayerPaletteGreen" to 0x80FFFFFFL, "LayerPaletteBlue" to 0xE0FFFFFFL, "DraftLayer" to 1L)),
                layer(5, "f", 1, next = 7, extra = arrayOf("LayerType" to 0L, "LayerFolder" to 17L, "LayerFirstChildIndex" to 6L, "LayerComposite" to 2L)),
                layer(6, "inner", 3, extra = arrayOf("LayerRenderMipmap" to 11L, "LayerLayerMaskMipmap" to 12L, "LayerVisibility" to 1L,
                    "LayerColorTypeIndex" to 1L, "ReferLayer" to 1L)),
                layer(7, "pass", 0, next = 8, extra = arrayOf("LayerFolder" to 1L, "LayerComposite" to 30L, "LayerVisibility" to 0L)),
                layer(8, "invert", 4096, next = 9, extra = arrayOf("FilterLayerInfo" to invert())),
                layer(9, "curve", 4096, next = 13, extra = arrayOf("FilterLayerInfo" to ByteBuffer.allocate(12).putInt(3).putInt(4).putInt(7).array())),
                layer(13, "lines", 0, next = 14),
                layer(14, "story", 800),
            ),
            "Mipmap" to listOf(mapOf("MainId" to 10L, "BaseMipmapInfo" to 20L), mapOf("MainId" to 11L, "BaseMipmapInfo" to 21L), mapOf("MainId" to 12L, "BaseMipmapInfo" to 22L)),
            "MipmapInfo" to listOf(mapOf("MainId" to 20L, "Offscreen" to 30L), mapOf("MainId" to 21L, "Offscreen" to 31L), mapOf("MainId" to 22L, "Offscreen" to 32L)),
            "Offscreen" to listOf(
                mapOf("MainId" to 30L, "Attribute" to ClipFixtures.attribute(300, 260, ClipPixelKind.COLOR), "BlockData" to ink.toByteArray()),
                mapOf("MainId" to 31L, "Attribute" to ClipFixtures.attribute(300, 260, ClipPixelKind.GRAY), "BlockData" to inner.toByteArray()),
                mapOf("MainId" to 32L, "Attribute" to ClipFixtures.attribute(300, 260, ClipPixelKind.ALPHA, initColor = white), "BlockData" to mask.toByteArray()),
            ),
            "ExternalChunk" to offsets.map { (id, offset) -> mapOf("ExternalID" to id, "Offset" to offset) },
            "VectorObjectList" to listOf(mapOf("LayerId" to 13L)),
        ))
        val project = ClipProject.read(tables)
        return ClipPixelLoader(ClipContainer.open(file), project).use { ClipImporter(project, it, ::saveRaster, ::saveMask).read() }
    }

    private fun List<InkLayer>.named(name: String) = single { it.name == name }

    @Test fun mapsTheLayerTreeAndAttributes() {
        val (page, notes) = build()
        assertEquals(300f, page.width); assertEquals(260f, page.height); assertEquals(350f, page.dpi)
        assertEquals(0xFF204080L, (page.background as PageBackground.Paper).colorArgb)
        // Bottom to top; a folder follows its children.
        assertEquals(listOf("紙張", "ink", "inner", "f", "pass", "invert", "curve", "lines"), page.layers.map { it.name })
        assertEquals(LayerRole.BACKGROUND, page.layers.first().role)
        val ink = page.layers.named("ink")
        assertEquals(.5f, ink.opacity); assertEquals(LayerBlendMode.GLOW_DODGE, ink.blendMode)
        assertTrue(ink.clippedToBelow && ink.locked && ink.alphaLock && ink.draft)
        assertEquals(LayerPaletteColor.BLUE, ink.paletteColor)
        val folder = page.layers.named("f")
        assertEquals(LayerRole.FOLDER, folder.role); assertTrue(folder.collapsed); assertEquals(LayerBlendMode.MULTIPLY, folder.blendMode)
        val inner = page.layers.named("inner")
        assertEquals(folder.id, inner.parentId); assertTrue(inner.reference)
        assertEquals(LayerExpressionMode.GRAY, inner.expressionColor?.mode)
        val pass = page.layers.named("pass")
        assertTrue(pass.passThrough); assertFalse(pass.visible); assertFalse(pass.collapsed)
        assertEquals(LayerAdjustmentKind.INVERT, page.layers.named("invert").adjustment?.kind)
        // A damaged correction layer stays as an empty, neutral raster layer.
        page.layers.named("curve").let { assertEquals(LayerRole.CUSTOM, it.role); assertNull(it.adjustment); assertNull(it.rasterTileSurface) }
        assertTrue(notes.any { it.startsWith("curve:") }); assertTrue(notes.any { it.startsWith("story:") })
        assertTrue(notes.any { it.startsWith("lines: vector") })
        assertNull(page.layers.named("lines").rasterTileSurface)
    }

    @Test fun decodesPixelsAtTheLayerOffsetAndMasks() {
        val (page, _) = build()
        val ink = rasters.getValue(requireNotNull(page.layers.named("ink").rasterTileSurface).manifestAssetPath)
        assertEquals(0, ink.pixelAt(9, 19))
        assertEquals(0xFFFF0000.toInt(), ink.pixelAt(10, 20))
        assertEquals(0xFFFF0000.toInt(), ink.pixelAt(265, 275 - 20))
        assertEquals(0, ink.pixelAt(266, 20))
        val inner = rasters.getValue(requireNotNull(page.layers.named("inner").rasterTileSurface).manifestAssetPath)
        assertEquals(0xFF404040.toInt(), inner.pixelAt(256, 256)); assertEquals(0, inner.pixelAt(100, 100))
        val layerMask = requireNotNull(page.layers.named("inner").mask)
        assertFalse(layerMask.enabled)
        val mask = masks.getValue(requireNotNull(layerMask.surface).assetPath)
        assertEquals(255, mask.alphaAt(127, 5)); assertEquals(0, mask.alphaAt(128, 5))
        // Empty mask blocks are hidden.
        assertEquals(0, mask.alphaAt(280, 5))
    }

    @Test fun rejectsCyclesAndAbsurdCanvases() {
        val cyclic = FakeClipTables(mapOf(
            "Canvas" to listOf(mapOf("CanvasUnit" to 0L, "CanvasWidth" to 10.0, "CanvasHeight" to 10.0, "CanvasResolution" to 72.0, "CanvasRootFolder" to 1L)),
            "Layer" to listOf(layer(1, "", 256, extra = arrayOf("LayerFolder" to 1L, "LayerFirstChildIndex" to 2L)), layer(2, "a", 1, next = 3), layer(3, "b", 1, next = 2)),
        ))
        val (bytes, _) = ClipFixtures.container(emptyList(), ByteArray(8))
        val file = ClipFixtures.write(temp.root, "cycle.clip", bytes)
        val project = ClipProject.read(cyclic)
        assertThrows(ClipImportException::class.java) {
            ClipPixelLoader(ClipContainer.open(file), project).use { ClipImporter(project, it, ::saveRaster, ::saveMask).read() }
        }
        val huge = FakeClipTables(mapOf("Canvas" to listOf(mapOf("CanvasUnit" to 0L, "CanvasWidth" to 20_000.0, "CanvasHeight" to 10.0, "CanvasResolution" to 72.0))))
        assertThrows(ClipImportException::class.java) { ClipProject.read(huge) }
        // Millimetres at 254 dpi: 100 mm is 1000 px.
        val mm = FakeClipTables(mapOf("Canvas" to listOf(mapOf("CanvasUnit" to 2L, "CanvasWidth" to 100.0, "CanvasHeight" to 50.0, "CanvasResolution" to 254.0))))
        assertEquals(1000 to 500, ClipProject.read(mm).canvas.let { it.width to it.height })
    }

    @Test fun importEntryWrapsUnexpectedFailures() {
        val (bytes, _) = ClipFixtures.container(emptyList(), ByteArray(8))
        val file = ClipFixtures.write(temp.root, "empty.clip", bytes)
        val failure = assertThrows(ClipImportException::class.java) {
            ClipImporter.import(file, temp.root, ::saveRaster, ::saveMask) { FakeClipTables(emptyMap()) }
        }
        assertTrue(failure.english.isNotBlank())
        assertTrue(temp.root.listFiles().orEmpty().none { it.name.startsWith("clip-db-") })
        assertTrue(File(temp.root, "empty.clip").exists())
    }
}
