package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushDynamicsChannelsTest {
    private val pencil get() = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" })
    private val everyId: Set<String> get() = BrushDynamicsChannels.all.flatMap { it.inputIds }.toSet()

    @Test fun everyCurveShapeOptionHasAChannel() {
        val curveIds = BrushFamily.entries.flatMap { BrushOptionDescriptors.forFamily(it) }
            .map { it.id }.filter { it.endsWith("CurveShape") }.toSet()
        assertTrue(curveIds.isNotEmpty())
        assertEquals(curveIds, BrushDynamicsChannels.all.map { it.curveShapeId }.toSet())
    }

    @Test fun everyChannelIdIsARealOption() {
        BrushDynamicsChannels.all.flatMap { it.inputIds }.forEach { id -> assertNotNull(id, BrushOptionDescriptors.byId(id)) }
        assertEquals(listOf("size", "opacity", "flow"), BrushDynamicsChannels.all.map { it.valueId })
        assertEquals("pressureSizeEnabled", BrushDynamicsChannels.channel("size")?.enabledId)
        assertEquals("pressureOpacityMinimum", BrushDynamicsChannels.channel("opacity")?.minimumId)
        assertEquals("pressureFlowCurveShape", BrushDynamicsChannels.channel("flow")?.curveShapeId)
        assertNull(BrushDynamicsChannels.channel("hardness"))
    }

    @Test fun familiesWithoutPressureGetNoChannel() {
        val decoration = pencil.copy(identity = pencil.identity.copy(family = BrushFamily.DECORATION))
        BrushDynamicsChannels.all.forEach { assertNull(BrushDynamicsChannels.forPreset(it.valueId, decoration, everyId)) }
        val wet = pencil.copy(identity = pencil.identity.copy(family = BrushFamily.WET_PAINT))
        assertNull("wet paint has no pressure width", BrushDynamicsChannels.forPreset("size", wet, everyId))
        assertNotNull(BrushDynamicsChannels.forPreset("opacity", wet, everyId))
        assertNull(BrushDynamicsChannels.forPreset("hardness", pencil, everyId))
    }

    @Test fun channelsTheProgramDoesNotOfferGetNoChannel() {
        assertNull(BrushDynamicsChannels.forPreset("size", pencil, everyId - "pressureSizeEnabled"))
    }

    @Test fun pencilSizeReadsItsPressureAndOfferedInputs() {
        val offered = BrushDynamicsChannels.offeredIds(pencil)
        val size = requireNotNull(BrushDynamicsChannels.forPreset("size", pencil, offered))
        assertEquals(pencil.dynamics.pressure.widthEnabled, size.pressure)
        assertEquals(pencil.dynamics.pressure.widthMinimum, size.minimum, 0f)
        assertEquals(pencil.dynamics.pressure.widthCurve, size.curve)
        assertEquals("tiltWidthEnabled" in offered, size.inputs.any { it.ids.input == DynamicsInput.TILT })
        val noInputs = requireNotNull(BrushDynamicsChannels.forPreset("size", pencil, setOf("pressureSizeEnabled")))
        assertTrue(noInputs.inputs.isEmpty())
        assertEquals("every value takes tilt, speed and random, as CSP", listOf(DynamicsInput.TILT, DynamicsInput.SPEED, DynamicsInput.RANDOM),
            BrushDynamicsChannels.forPreset("flow", pencil, everyId)!!.inputs.map { it.ids.input })
    }

    @Test fun editsChangeOnlyTheirField() {
        val size = BrushDynamicsChannels.channel("size")!!
        val off = BrushDynamicsChannels.withPressure(pencil, size, false)
        assertFalse(off.dynamics.pressure.widthEnabled)
        assertEquals(pencil.dynamics.pressure.copy(widthEnabled = false), off.dynamics.pressure)
        assertEquals(1f, BrushDynamicsChannels.withMinimum(pencil, size, 4f).dynamics.pressure.widthMinimum, 0f)
        assertEquals(.2f, BrushDynamicsChannels.withMinimum(pencil, size, .2f).dynamics.pressure.widthMinimum, 0f)
        val hard = BrushDynamicsChannels.withShape(pencil, size, PressureCurveShape.HARD)
        assertEquals(EditorCurves.controlPoints(PressureCurveShape.HARD), hard.dynamics.pressure.widthCurve)
        assertEquals(PressureCurveShape.HARD, BrushDynamicsChannels.forPreset("size", hard, everyId)?.shape)
        val flow = BrushDynamicsChannels.channel("flow")!!
        val curve = listOf(BrushCurvePoint(0f, 0f), BrushCurvePoint(.5f, .1f), BrushCurvePoint(1f, 1f))
        val edited = BrushDynamicsChannels.withCurve(pencil, flow, curve)
        assertEquals(curve, edited.dynamics.pressure.flowCurve)
        assertEquals(pencil.dynamics.pressure.widthCurve, edited.dynamics.pressure.widthCurve)
    }

    @Test fun theDiagonalIsStoredAsLinear() {
        val size = BrushDynamicsChannels.channel("size")!!
        val curved = BrushDynamicsChannels.withShape(pencil, size, PressureCurveShape.SOFT)
        val back = BrushDynamicsChannels.withCurve(curved, size, listOf(BrushCurvePoint(0f, 0f), BrushCurvePoint(1f, 1f)))
        assertEquals(emptyList<BrushCurvePoint>(), back.dynamics.pressure.widthCurve)
        assertEquals(PressureCurveShape.LINEAR, BrushDynamicsChannels.forPreset("size", back, everyId)?.shape)
    }

    @Test fun inputSwitchesMinimumsAndTheActiveState() {
        val size = BrushDynamicsChannels.channel("size")!!
        fun input(channel: BrushDynamicsChannel, kind: DynamicsInput) = channel.inputs.first { it.input == kind }
        val none = size.inputs.fold(BrushDynamicsChannels.withPressure(pencil, size, false)) { p, ids -> BrushDynamicsChannels.withInput(p, ids, false) }
        assertFalse(BrushDynamicsChannels.forPreset("size", none, everyId)!!.active)
        val speed = BrushDynamicsChannels.withInput(none, input(size, DynamicsInput.SPEED), true)
        assertTrue(speed.dynamics.velocity!!.enabled)
        assertTrue(BrushDynamicsChannels.forPreset("size", speed, everyId)!!.active)
        assertTrue(BrushDynamicsChannels.withInput(none, input(size, DynamicsInput.TILT), true).dynamics.tilt.widthEnabled)
        val flow = BrushDynamicsChannels.channel("flow")!!
        val random = BrushDynamicsChannels.withInputMinimum(BrushDynamicsChannels.withInput(pencil, input(flow, DynamicsInput.RANDOM), true),
            input(flow, DynamicsInput.RANDOM), .3f)
        assertEquals(RandomMappings(flowEnabled = true, flowMinimum = .3f), random.dynamics.random)
    }


    @Test fun curvesOfFamiliesWithoutPressureAreNeverWritten() {
        val decoration = pencil.copy(identity = pencil.identity.copy(family = BrushFamily.DECORATION))
        val size = BrushDynamicsChannels.channel("size")!!
        assertEquals(decoration, BrushDynamicsChannels.withCurve(decoration, size, EditorCurves.controlPoints(PressureCurveShape.HARD)))
    }
}
