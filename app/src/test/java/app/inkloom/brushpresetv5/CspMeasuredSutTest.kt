package app.inkloom.brushpresetv5

import app.inkloom.document.CspAntiAlias
import app.inkloom.document.CspBrushGap
import app.inkloom.document.CspTextureComposite
import app.inkloom.engine.v5.material.TiltResponse
import app.inkloom.model.BrushFormat
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Test

/** .sut settings as measured in CSP 1.5 (2026-12-03). */
class CspMeasuredSutTest {
    private val factory = SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" }

    /** A preset as saved before CSP's own texture codes: the mode under its old key. */
    private fun savedBefore(preset: BrushPresetV5, oldMode: Int): String =
        BrushPresetV5Codec.encode(preset.copy(engineOptions = preset.engineOptions.copy(values = preset.engineOptions.values + ("csp.textureAndTips" to "1")))).replace(Regex("\"textureMode\":\\d+,"), "").replace("\"mode\":null", "\"mode\":$oldMode")

    @Test fun `a pencil imported before CSP's codes draws Subtract as CSP shows it`() {
        val preset = BrushPresetV5Import.requirePreset(factory).copy(textureGrain = TextureGrainSettings(assetPath = "paper.png", density = .6f))
        // CSP stores 2 (Subtract); the old importer saved 2 and drew it as Multiply.
        val record = factory.copy(format = BrushFormat.SUT, grainCompositeMode = 2, v5PresetJson = savedBefore(preset, 2))
        val repaired = BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairCspTipSequence(record))
        assertEquals(CspTextureComposite.SUBTRACT, repaired.textureGrain!!.mode)
    }

    @Test fun `a mode chosen in Brush Studio before the change keeps its look`() {
        val preset = BrushPresetV5Import.requirePreset(factory).copy(textureGrain = TextureGrainSettings(assetPath = "paper.png", density = .6f))
        // Old 6 was Overlay; the .sut still says 2.
        val record = factory.copy(format = BrushFormat.SUT, grainCompositeMode = 2, v5PresetJson = savedBefore(preset, 6))
        assertEquals(CspTextureComposite.OVERLAY, BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairCspTipSequence(record)).textureGrain!!.mode)
        // A native brush saved as old Multiply (2) stays Multiply.
        assertEquals(CspTextureComposite.MULTIPLY, BrushPresetV5Codec.decodeOrNull(savedBefore(preset, 2))!!.textureGrain!!.mode)
    }

    @Test fun `automatic gaps follow hardness as CSP spaces them`() {
        assertEquals(.08f, CspBrushGap.ratio(CspBrushGap.NORMAL, 0f, 1f), .001f)
        assertEquals(.16f, CspBrushGap.ratio(CspBrushGap.NORMAL, 0f, .6f), .001f)
        assertEquals(.24f, CspBrushGap.ratio(CspBrushGap.WIDE, 0f, .6f), .001f)
        assertEquals(.04f, CspBrushGap.ratio(CspBrushGap.NARROW, 0f, 1f), .001f)
        assertEquals(.24f, CspBrushGap.ratio(CspBrushGap.NORMAL, 0f, 0f), .001f)
        // Softer is never tighter.
        val samples = (0..100).map { CspBrushGap.normalSpacing(it / 100f) }
        samples.zipWithNext().forEach { (a, b) -> assert(b <= a + 1e-5f) }
    }

    @Test fun `anti-aliasing edges carry CSP's measured ink, inside the edge`() {
        fun edge(mode: Int) = listOf(.5f, 1.5f, 2.5f).map { CspAntiAlias.edgeCoverage(it, mode) }
        assertEquals(listOf(1f, 1f, 1f), edge(CspAntiAlias.NONE))
        assertEquals(.51f, edge(CspAntiAlias.WEAK)[0], .001f)
        assertEquals(listOf(.33f, .93f, 1f), edge(CspAntiAlias.MEDIUM).map { (it * 100 + .5f).toInt() / 100f })
        assertEquals(listOf(.25f, .81f, .99f), edge(CspAntiAlias.STRONG).map { (it * 100 + .5f).toInt() / 100f })
        assertEquals(0f, CspAntiAlias.edgeCoverage(-.5f, CspAntiAlias.STRONG), 0f)
    }

    @Test fun `tilt enlarges a G pen from its minimum upright to its maximum laid flat`() {
        // G pen: minimum 100 %, maximum 150 %, CSP's graph full when flat.
        val curve = app.inkloom.importer.SutEffector.flipTilt(listOf(app.inkloom.document.BrushCurvePoint(0f, 1f), app.inkloom.document.BrushCurvePoint(1f, 0f)))
        val tilt = TiltResponse(true, 1f, 0f, curve.map { it.x to it.y }, maximum = 1.5f)
        assertEquals(1f, tilt.evaluate(0f), .001f)
        assertEquals(1.5f, tilt.evaluate((Math.PI / 2).toFloat()), .001f)
    }
}
