package app.inkloom.brushpresetv5

import app.inkloom.importer.SutEffector
import app.inkloom.importer.SutReferenceDecoder
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushValueDynamicsImportTest {
    private val pencil = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" })

    private fun effector(flags: Int, minimum: Float) = SutEffector(0, flags, minimum, minimum, minimum, minimum, -minimum, 1f, emptyList(), emptyList())

    @Test fun `a sut brush's thickness gap texture spray and colour jitter dynamics reach its preset`() {
        val effectors = mapOf(
            "BrushThicknessEffector" to effector(SutEffector.PRESSURE or SutEffector.TILT, .3f),
            "BrushIntervalEffector" to effector(SutEffector.VELOCITY, .4f),
            "TextureDensityEffector" to effector(SutEffector.RANDOM, .2f),
            "BrushHueChangeEffector" to effector(SutEffector.PRESSURE or SutEffector.RANDOM, .1f),
            "BrushSprayDensityEffector" to null,
        )
        val dynamics = SutReferenceDecoder.valueDynamics(pencil, effectors).dynamics
        fun switches(d: InputDynamics?) = d?.let { listOf(it.pressureEnabled, it.tiltEnabled, it.speedEnabled, it.randomEnabled) }
        assertEquals(listOf(true, true, false, false), switches(dynamics.thickness))
        assertEquals(.3f, dynamics.thickness!!.pressureMinimum, 0f)
        assertEquals(listOf(false, false, true, false), switches(dynamics.gap))
        assertEquals(.4f, dynamics.gap!!.speedMinimum, 0f)
        assertEquals(listOf(false, false, false, true), switches(dynamics.textureDensity))
        assertEquals("colour jitter takes no Random", listOf(true, false, false, false), switches(dynamics.hueJitter))
        assertNull(dynamics.particleDensity)
    }

    @Test fun `sut repeat methods and flips map in their own order`() {
        assertEquals(listOf(TipOrder.REPEAT, TipOrder.PING_PONG, TipOrder.DO_NOT_REPEAT, TipOrder.RANDOM, TipOrder.ONCE, TipOrder.RANDOM_CYCLE),
            (0..5).map(TipOrder::fromSut))
    }

    @Test fun `brush studio shows the tip, spray and dual spray rows a brush has`() {
        val stamp = pencil.copy(tipTexture = TipTextureSettings(procedural = false, assetPath = "/a.png", assetPaths = listOf("/a.png")),
            stamp = StampSettings(spray = SpraySettings()), dynamics = pencil.dynamics.copy(gap = InputDynamics(pressureEnabled = true)))
        val ids = BrushOptionDescriptors.productionPanels(stamp).flatMap { it.second }.map { it.id }
        listOf("tipFlipHorizontal", "tipFlipVertical", "tipDarkenEnabled", "thicknessDirection", "sizeOnScreenEnabled",
            "sprayParticleSizeTracksEnabled", "particleSizePressureEnabled", "thicknessPressureEnabled", "gapPressureMinimum",
            "particleSizeTiltEnabled").forEach { assertTrue(it, it in ids) }
        assertTrue("particle pressure is the spray's own row", "particleSizePressureEnabled" in ids && "particleSizeRandomEnabled" in ids)
        val wide = BrushOptionDescriptors.option("gapKind").apply(stamp, 1f)
        assertTrue("Gap's dynamics only while Gap is Fixed", BrushOptionDescriptors.productionPanels(wide).flatMap { it.second }.none { it.id.startsWith("gapPressure") })
    }
}
