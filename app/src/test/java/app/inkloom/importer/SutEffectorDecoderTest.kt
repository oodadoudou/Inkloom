package app.inkloom.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SutEffectorDecoderTest {
    /** Header words 8 and 9 are the curve chunk lengths, word 10 the tilt maximum (G pen 150 %). */
    @Test fun decodesPressureAndTiltCurvesAndTheTiltMaximum() {
        val buffer = ByteBuffer.allocate(44 + 60 + 44).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(44)
        buffer.putInt(0x1f0)
        buffer.putInt(SutEffector.PRESSURE or SutEffector.TILT or SutEffector.VELOCITY or SutEffector.RANDOM)
        buffer.putInt(25)
        buffer.putInt(100)
        buffer.putInt(45)
        buffer.putInt(55)
        buffer.putInt(0)
        buffer.putInt(60)
        buffer.putInt(44)
        buffer.putInt(150)
        putCurve(buffer, listOf(0.0 to 0.0, .55 to .3, 1.0 to 1.0))
        // The .sut tilt graph: full output laid flat (x 0), none upright (x 1).
        putCurve(buffer, listOf(0.0 to 1.0, 1.0 to 0.0))

        val decoded = SutEffectorDecoder.decode(buffer.array())!!
        assertEquals(.25f, decoded.pressureMinimum, .0001f)
        assertEquals(1f, decoded.tiltMinimum, .0001f)
        assertEquals(1.5f, decoded.tiltMaximum, .0001f)
        assertEquals(.45f, decoded.velocityMinimum, .0001f)
        assertEquals(.55f, decoded.randomMinimum, .0001f)
        assertEquals(SutEffector.drawn(listOf(app.inkloom.document.BrushCurvePoint(0f, 0f), app.inkloom.document.BrushCurvePoint(.55f, .3f),
            app.inkloom.document.BrushCurvePoint(1f, 1f))), decoded.pressureCurve)
        // Read upright to flat: no output upright, full laid flat.
        assertEquals(0f, decoded.tiltCurve.first().y, .0001f)
        assertEquals(1f, decoded.tiltCurve.last().y, .0001f)
    }

    @Test fun aTiltCurveWithoutAPressureCurveIsStillTheTiltCurve() {
        val buffer = ByteBuffer.allocate(44 + 44).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(44); buffer.putInt(0x1f0); buffer.putInt(SutEffector.TILT)
        repeat(5) { buffer.putInt(0) }
        buffer.putInt(0); buffer.putInt(44); buffer.putInt(500)
        putCurve(buffer, listOf(0.0 to 1.0, 1.0 to .2))

        val decoded = SutEffectorDecoder.decode(buffer.array())!!
        assertEquals(0, decoded.pressureCurve.size)
        assertEquals(.2f, decoded.tiltCurve.first().y, .0001f)
        assertEquals(5f, decoded.tiltMaximum, .0001f)
    }

    /** The middle point pulls the line: in the corner, the line passes a quarter at three quarters. */
    @Test fun aGraphIsTheLineItsPointsPull() {
        fun point(x: Float, y: Float) = app.inkloom.document.BrushCurvePoint(x, y)
        fun at(line: List<app.inkloom.document.BrushCurvePoint>, x: Float) = app.inkloom.document.BrushDynamics.curve(line, x)
        val corner = SutEffector.drawn(listOf(point(0f, 0f), point(1f, 0f), point(1f, 1f)))
        assertEquals(.25f, at(corner, .75f), .001f)
        val straight = listOf(point(0f, 0f), point(1f, 1f))
        assertEquals(straight, SutEffector.drawn(straight))
        // Exported again, the graph has its points back; any other line keeps its run.
        val controls = listOf(point(0f, .1f), point(.3f, .9f), point(.6f, .2f), point(1f, 1f))
        SutEffector.controls(SutEffector.drawn(controls)).zip(controls).forEach { (a, b) -> assertEquals(a.x, b.x, .001f); assertEquals(a.y, b.y, .001f) }
        val own = listOf(point(0f, 0f), point(.5f, .2f), point(1f, 1f))
        val back = SutEffector.drawn(SutEffector.controls(own))
        for (x in 1..9) assertEquals(at(own, x / 10f), at(back, x / 10f), .02f)
    }

    /** Old files end the header before the tilt maximum, new ones add the speed graph. */
    @Test fun readsTheShorterAndTheLongerHeader() {
        val old = ByteBuffer.allocate(40 + 44).order(ByteOrder.BIG_ENDIAN)
        listOf(40, 0xf0, SutEffector.PRESSURE or SutEffector.VELOCITY, 20, 0, 30, 0, 0, 44, 0).forEach(old::putInt)
        putCurve(old, listOf(0.0 to 0.0, 1.0 to 1.0))
        val first = SutEffectorDecoder.decode(old.array())!!
        assertEquals(.2f, first.pressureMinimum, .0001f)
        assertEquals(1f, first.tiltMaximum, 0f)
        assertEquals("faster is less", SutEffector.LESS_WHEN_FAST, first.velocityCurve)

        val new = ByteBuffer.allocate(48 + 44).order(ByteOrder.BIG_ENDIAN)
        listOf(48, 0x3f0, SutEffector.VELOCITY, 0, 0, 30, 0, 0, 0, 0, 150, 44).forEach(new::putInt)
        putCurve(new, listOf(0.0 to .2, 1.0 to .8))
        val second = SutEffectorDecoder.decode(new.array())!!
        assertEquals(.8f, second.velocityCurve.last().y, .0001f)
        assertEquals(1.5f, second.tiltMaximum, .0001f)
    }

    @Test fun rejectsTruncatedOrUnknownStructures() {
        assertNull(SutEffectorDecoder.decode(ByteArray(20)))
        val invalid = ByteBuffer.allocate(44).order(ByteOrder.BIG_ENDIAN).putInt(12).array()
        assertNull(SutEffectorDecoder.decode(invalid))
    }

    @Test fun preservesSignedRandomMinimumForBidirectionalColorDynamics() {
        val buffer = ByteBuffer.allocate(44).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(44); buffer.putInt(0xf0); buffer.putInt(SutEffector.RANDOM)
        buffer.putInt(0); buffer.putInt(0); buffer.putInt(0); buffer.putInt(-100)
        buffer.putInt(0); buffer.putInt(0); buffer.putInt(0); buffer.putInt(100)

        val decoded = SutEffectorDecoder.decode(buffer.array())!!

        assertEquals(0f, decoded.randomMinimum, .0001f)
        assertEquals(-1f, decoded.randomMinimumSigned, .0001f)
    }

    @Test fun retainedCurvesDoNotEnableDisabledSources() {
        val buffer = ByteBuffer.allocate(44 + 12 + 32).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(44)
        buffer.putInt(0xf0)
        buffer.putInt(0)
        repeat(5) { buffer.putInt(0) }
        buffer.putInt(44)
        buffer.putInt(0)
        buffer.putInt(100)
        putCurve(buffer, listOf(0.0 to 0.0, 1.0 to 1.0))

        val decoded = SutEffectorDecoder.decode(buffer.array())!!
        assertEquals(2, decoded.pressureCurve.size)
        assertEquals(false, decoded.pressureEnabled)
        assertEquals(false, decoded.velocityEnabled)
    }

    private fun putCurve(buffer: ByteBuffer, points: List<Pair<Double, Double>>) {
        buffer.putInt(12)
        buffer.putInt(points.size)
        buffer.putInt(16)
        points.forEach { (x, y) -> buffer.putDouble(x); buffer.putDouble(y) }
    }
}
