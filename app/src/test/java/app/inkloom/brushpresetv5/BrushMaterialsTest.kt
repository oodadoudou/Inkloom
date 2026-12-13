package app.inkloom.brushpresetv5

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMaskCache
import app.inkloom.engine.v5.raster.DryBlend
import app.inkloom.engine.v5.raster.PaintOpContext
import app.inkloom.engine.v5.raster.PublishablePaintOpSession
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.tools.BrushPaintRequest
import app.inkloom.engine.v5.tools.BrushProgramPaintOps
import app.inkloom.importer.BrushPackCodec
import app.inkloom.importer.InkloomBrushPackage
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.BrushPackNode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The brush settings' Shape and Texture: saved per brush, carried by brush files and backups, and drawn by every engine. */
class BrushMaterialsTest {
    private val ops = BrushProgramPaintOps(BrushTipMaskCache())
    private val canvas = BrushMaterialCatalog.textures.first { it.id == "canvas" }
    private val bleed = BrushMaterialCatalog.shapes.first { it.id == "bleed" }

    private fun factory(id: String) = SystemBrushCatalog.brushes.first { it.id == id }
    private fun preset(id: String) = BrushPresetV5Import.requirePreset(factory(id))

    // ----- saving -----

    @Test fun aBrushWithoutShapeOrTextureIsSavedAsBefore() {
        val preset = preset("system-everyday-pencil")
        val encoded = BrushPresetV5Codec.encode(preset)
        assertFalse("no shape key", encoded.contains("\"shape\""))
        assertFalse("no texture key", encoded.contains("\"texture\""))
        assertEquals(preset, BrushPresetV5Codec.decodeOrNull(encoded))
        // Every factory brush still compiles and reads back unchanged.
        SystemBrushCatalog.brushes.forEach { brush ->
            val factoryPreset = BrushPresetV5Import.requirePreset(brush)
            assertNull(factoryPreset.shape); assertNull(factoryPreset.texture)
            assertEquals(brush.v5PresetJson, BrushPresetV5Codec.encode(BrushPresetV5Codec.decodeOrNull(brush.v5PresetJson)!!))
        }
    }

    @Test fun shapeAndTextureAreSavedWithTheBrush() {
        val edited = preset("system-everyday-pencil").copy(
            shape = BrushMaterialSettings(bleed.source, .7f, 1.5f),
            texture = BrushMaterialSettings("/data/user/0/app.inkloom/files/brush-materials/texture/abc.png", .95f, .5f),
        )
        val restored = requireNotNull(BrushPresetV5Codec.decodeOrNull(BrushPresetV5Codec.encode(edited)))
        assertEquals(edited.shape, restored.shape)
        assertEquals(edited.texture, restored.texture)
        assertEquals("bleed", restored.shape?.let { BrushMaterialCatalog.entry(it.source)?.id })
        assertEquals(listOf("/data/user/0/app.inkloom/files/brush-materials/texture/abc.png"), BrushMaterials.assetPaths(restored))
        // Out of range values are refused when the brush compiles.
        val bad = runCatching { CompiledBrushProgramV5.compile(edited.copy(shape = BrushMaterialSettings(bleed.source, 1.5f))) }
        assertTrue(bad.isFailure)
    }

    @Test fun aBackupGivesTheImagesItsOwnNamesAndBack() {
        val encoded = BrushPresetV5Codec.encode(preset("system-everyday-pencil").copy(
            shape = BrushMaterialSettings(bleed.source), texture = BrushMaterialSettings("/old/device/paper.png")))
        val portable = BrushMaterials.remappedEncoded(encoded) { "brush-assets/${File(it).name}" }
        assertEquals(listOf("brush-assets/paper.png"), BrushMaterials.assetPaths(portable))
        val back = BrushMaterials.remappedEncoded(portable) { "/new/device/files/$it" }
        assertEquals(listOf("/new/device/files/brush-assets/paper.png"), BrushMaterials.assetPaths(back))
        assertEquals("a built-in shape needs no file", bleed.source, BrushPresetV5Codec.decodeOrNull(back)?.shape?.source)
        // A brush without images is passed through byte for byte.
        val plain = factory("system-everyday-pencil").v5PresetJson
        assertEquals(plain, BrushMaterials.remappedEncoded(plain) { error("no image to move") })
    }

    // ----- brush files and packs -----

    @Test fun aBrushPackCarriesTheUserImageAndKeepsBuiltInOnes() {
        val root = Files.createTempDirectory("inkloom-materials").toFile()
        try {
            val image = File(root, "my-paper.png").apply { writeBytes(ByteArray(300) { (it * 7).toByte() }) }
            val pencil = factory("system-everyday-pencil")
            val edited = pencil.copy(id = "my-pencil", format = BrushFormat.INKLOOM, v5PresetJson = BrushPresetV5Codec.encode(
                BrushPresetV5Import.requirePreset(pencil).copy(identity = BrushPresetV5Import.requirePreset(pencil).identity.copy(id = "my-pencil"),
                    shape = BrushMaterialSettings(bleed.source, .6f), texture = BrushMaterialSettings(image.absolutePath, .9f, 2f))))
            val packFile = File(root, "pack.${BrushPackCodec.EXTENSION}")
            packFile.outputStream().use { out ->
                BrushPackCodec.write(BrushPackNode("Mine", listOf("my-pencil")), mapOf("my-pencil" to edited),
                    { brush, output -> InkloomBrushPackage(File(root, "write")).write(brush, output) }, out)
            }
            val read = BrushPackCodec.read(packFile, File(root, "unpacked"))
            val brushFile = File(read.brushes.single())
            val fallback = ImportedBrush(id = "imported", name = "Fallback", format = BrushFormat.INKLOOM,
                compatibility = Compatibility.COMPLETE, sizeBytes = brushFile.length(), report = emptyList())
            val restored = BrushPresetV5Import.convertOrReject(InkloomBrushPackage(File(root, "assets")).read(brushFile, "hash", fallback))
            val preset = BrushPresetV5Import.requirePreset(restored)
            assertEquals(bleed.source, preset.shape?.source)
            assertEquals(.6f, preset.shape!!.strength, 1e-6f)
            val texture = requireNotNull(preset.texture)
            assertEquals(.9f, texture.strength, 1e-6f)
            assertEquals(2f, texture.scale, 1e-6f)
            assertTrue("the image now lives with the imported brush", texture.source != image.absolutePath && File(texture.source).isFile)
            assertArrayEquals(image.readBytes(), File(texture.source).readBytes())
        } finally { root.deleteRecursively() }
    }

    // ----- drawing -----

    private val width = 200
    private val height = 64

    private fun draw(preset: BrushPresetV5, diameter: Float = 28f, pressure: Float = 1f): IntArray {
        val surface = PixelTileSurface(width, height)
        val program = CompiledBrushProgramV5.compile(preset)
        val ink = 0xff203040.toInt()
        val paint = requireNotNull(ops.build(BrushPaintRequest(program, surface, diameter, ink, 1f, ink, DryBlend.SOURCE_OVER)))
        val session = paint.paintOp.begin(PaintOpContext(1L, surface.revision, "test")) as PublishablePaintOpSession
        val samples = (0..24).map { i -> StrokeSample(i.toLong(), DocumentPoint(24f + i * 6f, 32f), i * 4_000_000L, pressure, 0f, 0f) }
        samples.chunked(4).forEachIndexed { n, batch -> session.apply(PaintBatch(1L, n.toLong(), batch, null, false)) }
        session.finish(PaintBatch.empty(1L, 7L, true))
        session.publish().record.close()
        return surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, width, height)).map { it ushr 24 }.toIntArray()
    }

    /** Alpha along the middle of the line, away from its ends. */
    private fun middle(alpha: IntArray) = (60 until 140).flatMap { x -> (26..38).map { y -> alpha[y * width + x] } }

    @Test fun aTextureAtZeroLeavesTheStrokeAndAtFullTakesPaintAway() {
        val pencil = preset("system-everyday-pencil")
        val plain = draw(pencil)
        val none = draw(pencil.copy(texture = BrushMaterialSettings(canvas.source, 0f)))
        assertArrayEquals("strength 0 draws exactly as without a texture", plain, none)
        val full = middle(draw(pencil.copy(texture = BrushMaterialSettings(canvas.source, 1f))))
        val before = middle(plain)
        assertTrue("strength 100 takes paint away: ${full.sum()} vs ${before.sum()}", full.sum() < before.sum() * .85)
        // The paper shows: the stroke's middle is no longer even.
        val spread = full.max() - full.min()
        assertTrue("strength 100 leaves the paper's pattern: spread $spread", spread > 60)
    }

    @Test fun textureDepthFollowsPenPressureOnlyWithItsButtonOn() {
        val pencil = preset("system-everyday-pencil")
        val texture = BrushMaterialSettings(canvas.source, .4f)
        val pressed = pencil.copy(texture = texture.copy(pressureEnabled = true, pressureAmount = 1f))
        // How much of the stroke the paper leaves, against the same stroke with no texture.
        fun kept(preset: BrushPresetV5, pressure: Float) =
            draw(preset, 40f, pressure).sum().toDouble() / draw(pencil, 40f, pressure).sum()
        val light = kept(pressed, .3f)
        val firm = kept(pressed, 1f)
        assertTrue("a light touch shows clearly more paper: $light vs $firm", light < firm - .15)
        assertEquals("a firm touch keeps Strength", kept(pencil.copy(texture = texture), 1f), firm, .02)
        // With the button off the stroke is today's, whatever the amount says.
        val off = pencil.copy(texture = texture.copy(pressureAmount = .9f))
        assertArrayEquals(draw(pencil.copy(texture = texture), 40f, .3f), draw(off, 40f, .3f))
        assertFalse(BrushPresetV5Codec.encode(off).contains("pressureEnabled"))
        assertFalse(BrushPresetV5Codec.encode(pencil.copy(texture = texture)).contains("pressureAmount"))
        // The setting is saved with the brush.
        assertEquals(pressed.texture, BrushPresetV5Codec.decodeOrNull(BrushPresetV5Codec.encode(pressed))?.texture)
        // The wet engine takes it as well.
        val wet = preset("system-everyday-watercolor")
        val wetPressed = wet.copy(texture = texture.copy(pressureEnabled = true, pressureAmount = 1f))
        fun wetKept(pressure: Float) = draw(wetPressed, 40f, pressure).sum().toDouble() /
            draw(wet.copy(texture = texture), 40f, pressure).sum()
        assertTrue("watercolor: light ${wetKept(.3f)} vs firm ${wetKept(1f)}", wetKept(.3f) < wetKept(1f) - .05)
    }

    @Test fun aTextureWorksOnAirbrushesAndPenLines() {
        val airbrush = preset("system-everyday-airbrush")
        assertEquals(RenderBackend.AIRBRUSH, CompiledBrushProgramV5.compile(airbrush).backend)
        val airPlain = middle(draw(airbrush)).sum()
        val airTextured = middle(draw(airbrush.copy(texture = BrushMaterialSettings(canvas.source, 1f)))).sum()
        assertTrue("the airbrush takes the texture: $airTextured vs $airPlain", airTextured < airPlain * .85)

        val pen = SystemBrushCatalog.brushes.map { BrushPresetV5Import.requirePreset(it) }
            .first { CompiledBrushProgramV5.compile(it).backend == RenderBackend.CONTINUOUS_RIBBON && it.output == BrushOutput.PAINT }
        val textured = pen.copy(texture = BrushMaterialSettings(canvas.source, 1f))
        assertEquals("a pen line is stamped while it has a texture", RenderBackend.PROCEDURAL_STAMP, CompiledBrushProgramV5.compile(textured).backend)
        assertTrue(BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(textured)) is BrushExecutionCapabilityResolution.Supported)
        val penPlain = middle(draw(pen)).sum()
        val penTextured = middle(draw(textured)).sum()
        assertTrue("the pen takes the texture: $penTextured vs $penPlain", penTextured < penPlain * .85)
        assertEquals("without one it keeps its line", RenderBackend.CONTINUOUS_RIBBON, CompiledBrushProgramV5.compile(pen).backend)
    }

    @Test fun aShapeAtZeroLeavesTheTipAndAtFullRoughensTheEdge() {
        val pencil = preset("system-everyday-pencil")
        val plain = draw(pencil, 40f)
        assertArrayEquals("strength 0 draws as without a shape", plain, draw(pencil.copy(shape = BrushMaterialSettings(bleed.source, 0f)), 40f))
        val shaped = draw(pencil.copy(shape = BrushMaterialSettings(bleed.source, 1f)), 40f)
        assertTrue("strength 100 takes paint away", shaped.sum() < plain.sum() * .9)
        assertNotNull(BrushMaterialCatalog.mask(bleed.source))
    }

    @Test fun builtInImagesAreSmallAndKept() {
        (BrushMaterialCatalog.shapes + BrushMaterialCatalog.textures).forEach { entry ->
            val mask = requireNotNull(BrushMaterialCatalog.mask(entry.source))
            assertTrue("${entry.id} is at most 512 px", mask.width <= 512 && mask.height <= 512)
            assertTrue("${entry.id} is the same object the second time", mask === BrushMaterialCatalog.mask(entry.source))
            assertTrue("${entry.id} has both paper and holes", mask.maximumCoverage > .5f)
        }
        assertNull(BrushMaterialCatalog.mask("/not/a/built/in.png"))
    }
}
