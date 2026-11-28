package app.inkloom.brushpresetv5

import app.inkloom.document.BrushSecondaryDynamics
import app.inkloom.model.BrushFormat
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Test

class SutDynamicsImportTest {
    @Test fun `a sut brush keeps random size, tilt-driven density, speed density and spray pressure, also when imported before`() {
        val factory = SystemBrushCatalog.brushes.first { it.id == "system-spray-airbrush" }
        val old = factory.copy(format = BrushFormat.SUT,
            sizeSecondaryDynamics = BrushSecondaryDynamics(randomEnabled = true, randomMinimum = .3f),
            flowSecondaryDynamics = BrushSecondaryDynamics(tiltEnabled = true, tiltMinimum = .4f, velocityEnabled = true, velocityMinimum = .5f),
            sprayParticleSizePressureEnabled = true, sprayParticleSizePressureMinimum = .2f, sprayDensityPressureEnabled = true)
        val repaired = BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairCspTipSequence(old))
        assertEquals(RandomMappings(sizeEnabled = true, sizeMinimum = .3f), repaired.dynamics.random)
        assertEquals(true, repaired.dynamics.tilt.flowEnabled)
        assertEquals(.4f, repaired.dynamics.tilt.flowMinimum, 0f)
        assertEquals(true, repaired.dynamics.velocity!!.flowEnabled)
        val spray = repaired.stamp!!.spray!!
        assertEquals(true, spray.particleSizePressureEnabled)
        assertEquals(.2f, spray.particleSizePressureMinimum, 0f)
        assertEquals(true, spray.densityPressureEnabled)
        // Once repaired, a later edit stays.
        val edited = repaired.copy(dynamics = repaired.dynamics.copy(random = null))
        val again = BrushPresetV5Import.repairCspTipSequence(old.copy(v5PresetJson = BrushPresetV5Codec.encode(edited)))
        assertEquals(null, BrushPresetV5Import.requirePreset(again).dynamics.random)
    }
}
