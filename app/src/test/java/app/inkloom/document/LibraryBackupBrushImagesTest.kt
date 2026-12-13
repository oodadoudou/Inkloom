package app.inkloom.document

import app.inkloom.brushpresetv5.BrushMaterialSettings
import app.inkloom.brushpresetv5.BrushPresetAssets
import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.brushpresetv5.CompiledBrushProgramV5
import app.inkloom.brushpresetv5.DualBrushSettings
import app.inkloom.brushpresetv5.TextureGrainSettings
import app.inkloom.brushpresetv5.TipTextureSettings
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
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
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/** A library backup carries every image a brush's settings point at, and the restored brush draws from its own copies. */
class LibraryBackupBrushImagesTest {
    /** A test image: 64 x 64 coverage bytes, a checker of paint and paper set by [seed]. */
    private fun png(file: File, seed: Int): File {
        file.parentFile.mkdirs()
        file.writeBytes(ByteArray(64 * 64) { i -> if (((i % 64) / (4 + seed) + (i / 64) / (3 + seed)) % 2 == 0) -1 else 30 })
        return file
    }

    /** Reads a test image as the Android decoder would give it. */
    private fun mask(path: String): BrushTipMask? =
        File(path).takeIf { it.isFile && it.length() == 64L * 64L }?.let { BrushTipMask(64, 64, it.readBytes()) }

    @Test fun everyImageABrushPointsAtComesBackAndTheBrushDraws() {
        val source = Files.createTempDirectory("backup-brush-images-source").toFile()
        val target = Files.createTempDirectory("backup-brush-images-target").toFile()
        try {
            val tip = png(File(source, "brush-assets/tip.png"), 1)
            val dualTip = png(File(source, "brush-assets/dual-tip.png"), 2)
            val grain = png(File(source, "brush-assets/grain.png"), 3)
            val dualGrain = png(File(source, "brush-assets/dual-grain.png"), 4)
            val shape = png(File(source, "brush-materials/shape/mine.png"), 5)
            val texture = png(File(source, "brush-materials/texture/mine.png"), 6)
            val pencil = SystemBrushCatalog.brushes.first { it.id == "system-everyday-pencil" }
            val base = BrushPresetV5Import.requirePreset(pencil)
            val preset = base.copy(
                identity = base.identity.copy(id = "everything"),
                tipTexture = (base.tipTexture ?: TipTextureSettings()).copy(procedural = false, assetPath = tip.absolutePath, assetPaths = listOf(tip.absolutePath)),
                textureGrain = TextureGrainSettings(assetPath = grain.absolutePath, density = .5f),
                dual = DualBrushSettings(tipAssetPaths = listOf(dualTip.absolutePath),
                    textureGrain = TextureGrainSettings(assetPath = dualGrain.absolutePath, density = .3f)),
                shape = BrushMaterialSettings(shape.absolutePath, .6f),
                texture = BrushMaterialSettings(texture.absolutePath, .8f),
            )
            val brush = pencil.copy(id = "everything", name = "Everything", format = BrushFormat.INKLOOM,
                compatibility = Compatibility.COMPLETE, v5PresetJson = BrushPresetV5Codec.encode(preset))
            assertEquals(6, BrushPresetAssets.paths(preset).distinct().size)

            val bytes = ByteArrayOutputStream().also {
                LibraryBackupService(source).export(emptyList(), emptyList(), listOf(brush), it)
            }.toByteArray()
            val originals = listOf(tip, dualTip, grain, dualGrain, shape, texture).map { it.readBytes() }
            source.deleteRecursively()

            val restored = LibraryBackupService(target).restore(ByteArrayInputStream(bytes))
            assertEquals(emptyList<String>(), restored.skippedItems)
            val back = requireNotNull(BrushPresetV5Codec.decodeOrNull(restored.brushes.single().v5PresetJson))
            val paths = listOfNotNull(back.tipTexture?.assetPaths?.single(), back.dual?.tipAssetPaths?.single(),
                back.textureGrain?.assetPath, back.dual?.textureGrain?.assetPath, back.shape?.source, back.texture?.source)
            assertEquals(6, paths.size)
            paths.zip(originals).forEach { (path, original) ->
                val file = File(path)
                assertTrue("$path lies in the restoring library", file.isFile && file.canonicalPath.startsWith(target.canonicalPath))
                assertArrayEquals(original, file.readBytes())
            }
            assertEquals(back.tipTexture?.assetPaths?.single(), back.tipTexture?.assetPath)
            assertEquals(.6f, back.shape!!.strength, 1e-6f)

            // The restored brush draws from its own copies.
            val ops = BrushProgramPaintOps(BrushTipMaskCache(decodeTip = { mask(it.path) }, decodeGrain = { mask(it.path) }))
            val surface = PixelTileSurface(160, 64)
            val program = CompiledBrushProgramV5.compile(back)
            val ink = 0xff203040.toInt()
            val paint = ops.build(BrushPaintRequest(program, surface, 30f, ink, 1f, ink, DryBlend.SOURCE_OVER))
            assertNotNull("the restored brush finds its images", paint)
            val session = paint!!.paintOp.begin(PaintOpContext(1L, surface.revision, "test")) as PublishablePaintOpSession
            session.apply(PaintBatch(1L, 0L, (0..20).map { i -> StrokeSample(i.toLong(), DocumentPoint(20f + i * 6f, 32f), i * 4_000_000L, 1f, 0f, 0f) }, null, false))
            session.finish(PaintBatch.empty(1L, 1L, true))
            session.publish().record.close()
            val alpha = surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, 160, 64)).sumOf { it ushr 24 }
            assertTrue("the restored brush paints: $alpha", alpha > 160 * 255)
        } finally { source.deleteRecursively(); target.deleteRecursively() }
    }

    @Test fun factoryBrushesPointAtNoFiles() {
        // A factory brush edited in place is backed up as it is; its settings name no file that could be missing.
        SystemBrushCatalog.brushes.forEach { brush ->
            assertEquals(brush.id, emptyList<String>(), BrushPresetAssets.paths(brush.v5PresetJson))
        }
    }
}
