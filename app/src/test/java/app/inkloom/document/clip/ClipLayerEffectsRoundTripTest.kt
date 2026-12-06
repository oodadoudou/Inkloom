package app.inkloom.document.clip

import app.inkloom.document.InkPage
import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerColorReplacement
import app.inkloom.document.LayerToneEffect
import app.inkloom.document.MaskTileSurfaceRef
import app.inkloom.document.RasterTileSurfaceRef
import app.inkloom.document.ToneDensitySource
import app.inkloom.document.ToneDotShape
import app.inkloom.document.TonePosterize
import app.inkloom.document.TonePosterizeStep
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Edge, Watercolor edge, Tone and layer colour stay layer properties through a .clip, both sample files and Inkloom's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ClipLayerEffectsRoundTripTest {
    @get:Rule val temp = TemporaryFolder()

    private fun import(file: File) = ClipImporter.import(file, temp.root,
        { s -> RasterTileSurfaceRef("r", s.surfaceId, s.logicalWidth, s.logicalHeight, s.tileSize, s.revision) },
        { m -> MaskTileSurfaceRef("m", m.surfaceId, m.logicalWidth, m.logicalHeight, m.tileSize, m.revision, m.defaultAlpha, m.tileCount) },
        AndroidClipTables::open)

    @Test fun clipEffectsOpenAsLiveLayerProperties() {
        val file = File(temp.root, "fx.clip")
        ClipLayerEffectsRoundTripTest::class.java.classLoader!!.getResourceAsStream("clip/sample_effects.clip")!!.use { input ->
            file.outputStream().use { input.copyTo(it) } }
        val layer = import(file).page.layers.single { it.name == "圖層 5" }
        assertEquals(LayerBorderEffect.Edge(3f, 0xFFFFFFFF, antiAlias = true), layer.borderEffect)
        assertEquals(LayerToneEffect.STANDARD.copy(posterize = TonePosterize()), layer.toneEffect)
    }

    @Test fun inkloomEffectsReadBackAfterWriting() {
        val edge = LayerBorderEffect.Edge(2.5f, 0xFFE03020, antiAlias = false)
        val water = LayerBorderEffect.Watercolor(7f, .4f, .3f, 6f)
        val tone = LayerToneEffect(85f, 30f, ToneDotShape.SQUARE, density = ToneDensitySource.IMAGE_BRIGHTNESS, reflectOpacity = false,
            posterize = TonePosterize(listOf(TonePosterizeStep(80, 60), TonePosterizeStep(160, 25))))
        val color = LayerColorReplacement(0xFF3080C0, 0xFFF0E0A0)
        val page: InkPage = ClipSamplePage.page.let { page -> page.copy(layers = page.layers.map { layer -> when (layer.id) {
            "base" -> layer.copy(borderEffect = edge, toneEffect = tone)
            "draft" -> layer.copy(borderEffect = water)
            "shade" -> layer.copy(colorReplacement = color)
            ClipSamplePage.folderId -> layer.copy(toneEffect = LayerToneEffect.STANDARD)
            else -> layer
        } }) }
        val file = File(temp.root, "fx_out.clip")
        val plan = ClipExportPlanner.plan(page, ClipSamplePage.WIDTH, ClipSamplePage.HEIGHT, page.dpi, true)
        file.outputStream().use { ClipWriter(ClipSamplePage.template, temp.root).write(plan, ClipSamplePage.source(), it) }
        val layers = import(file).page.layers.associateBy { it.name }
        fun named(id: String) = layers.getValue(page.layers.single { it.id == id }.name)
        assertEquals(edge, named("base").borderEffect)
        assertEquals(tone, named("base").toneEffect)
        assertEquals(water, named("draft").borderEffect)
        assertNull(named("draft").toneEffect)
        assertEquals(color, named("shade").colorReplacement)
        assertEquals(LayerToneEffect.STANDARD, named(ClipSamplePage.folderId).toneEffect)
    }
}
