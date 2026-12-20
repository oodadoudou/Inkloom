package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint
import app.inkloom.document.BrushSecondaryDynamics
import app.inkloom.importer.SutBrushParser
import app.inkloom.importer.SutEffector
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
        val repaired = BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairTipSequence(old))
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
        val again = BrushPresetV5Import.repairTipSequence(old.copy(v5PresetJson = BrushPresetV5Codec.encode(edited)))
        assertEquals(null, BrushPresetV5Import.requirePreset(again).dynamics.random)
    }

    private val points = listOf(BrushCurvePoint(0f, 0f), BrushCurvePoint(1f, 0f), BrushCurvePoint(1f, 1f))

    /** A brush saved by an old reader, whose file was read again: graphs as points, spray sizes as percent. */
    private fun readAgain(preset: (BrushPresetV5) -> BrushPresetV5): Pair<app.inkloom.model.ImportedBrush, BrushPresetV5> {
        val factory = SystemBrushCatalog.brushes.first { it.id == "system-spray-airbrush" }
        val source = factory.copy(format = BrushFormat.SUT, parserVersion = SutBrushParser.FULL_IMAGES_VERSION, defaultSize = 200f,
            sizePressureEnabled = true, sizePressureCurve = SutEffector.drawn(points), spray = true, sprayParticleSize = 5f,
            sprayParticleSizeSyncBrushSize = true, sizeSecondaryDynamics = BrushSecondaryDynamics(velocityEnabled = true,
                velocityMinimum = .5f, velocityCurve = SutEffector.LESS_WHEN_FAST))
        val read = BrushPresetV5Import.fromDecodedSource(source)
        val old = preset(read.copy(dynamics = read.dynamics.copy(pressure = read.dynamics.pressure.copy(widthCurve = points),
            velocity = read.dynamics.velocity!!.copy(curve = emptyList())),
            stamp = read.stamp!!.copy(spray = read.stamp!!.spray!!.copy(particleSize = 10f)),
            engineOptions = EngineOptions(mapOf("repair.dynamics" to "1"))))
        val repaired = BrushPresetV5Import.repairTipSequence(source.copy(v5PresetJson = BrushPresetV5Codec.encode(old)))
        return repaired to BrushPresetV5Import.requirePreset(repaired)
    }

    @Test fun `a brush read again takes the drawn graphs, the speed graph and the particle size once`() {
        val (brush, repaired) = readAgain { it }
        assertEquals(SutEffector.drawn(points), repaired.dynamics.pressure.widthCurve)
        assertEquals(SutEffector.LESS_WHEN_FAST, repaired.dynamics.velocity!!.curve)
        assertEquals("10 px of 200 is 5 %", 5f, repaired.stamp!!.spray!!.particleSize, .01f)
        val edited = repaired.copy(dynamics = repaired.dynamics.copy(pressure = repaired.dynamics.pressure.copy(widthCurve = points)))
        val again = BrushPresetV5Import.repairTipSequence(brush.copy(v5PresetJson = BrushPresetV5Codec.encode(edited)))
        assertEquals("a later edit stays", points, BrushPresetV5Import.requirePreset(again).dynamics.pressure.widthCurve)
    }

    @Test fun `what the user changed stays when a brush is read again`() {
        val own = listOf(BrushCurvePoint(0f, .2f), BrushCurvePoint(.5f, .9f), BrushCurvePoint(1f, 1f))
        val (_, repaired) = readAgain { it.copy(dynamics = it.dynamics.copy(pressure = it.dynamics.pressure.copy(widthCurve = own)),
            stamp = it.stamp!!.copy(spray = it.stamp!!.spray!!.copy(particleSize = 33f))) }
        assertEquals(own, repaired.dynamics.pressure.widthCurve)
        assertEquals(33f, repaired.stamp!!.spray!!.particleSize, 0f)
    }

    @Test fun `faster strokes are thinner unless the file draws its own speed graph`() {
        val (_, repaired) = readAgain { it }
        val program = app.inkloom.engine.v5.stroke.StrokeShapingProgram.from(CompiledBrushProgramV5.compile(repaired), 1f)!!
        assertEquals(1f, program.speedSize.evaluate(0f), .001f)
        assertEquals(.5f, program.speedSize.evaluate(1f), .001f)
    }
}
