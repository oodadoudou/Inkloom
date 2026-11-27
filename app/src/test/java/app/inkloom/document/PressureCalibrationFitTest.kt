package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PressureCalibrationFitTest {
    private fun spread(from: Float, to: Float, count: Int = 200) = FloatArray(count) { from + (to - from) * it / (count - 1) }

    @Test fun tooFewSamplesDoNotFit() {
        assertNull(PressureCalibrationFit.fit(spread(.1f, .9f, PressureCalibrationFit.MINIMUM_SAMPLES - 1)))
        assertNull("zero pressure is not a sample", PressureCalibrationFit.fit(FloatArray(500)))
    }

    @Test fun aLightHandUsesItsWholeRange() {
        val fit = PressureCalibrationFit.fit(spread(.05f, .45f))!!
        assertTrue("onset under the lightest stroke", fit.minimumInput in .03f..0.06f)
        assertEquals(.442f, fit.maximumInput, .01f)
        // The firmest pressure used now reaches full output.
        assertEquals(1f, PressureCalibration.apply(.45f, fit.minimumInput, fit.maximumInput, 1f, fit.responseCurve), .01f)
    }

    @Test fun anEvenSpreadKeepsTheCurveStraight() {
        val fit = PressureCalibrationFit.fit(spread(.02f, 1f))!!
        assertEquals(PressureResponseCurve.LINEAR, fit.responseCurve)
    }

    @Test fun theUsualPressureLandsInTheMiddle() {
        // Mostly light strokes with a few firm ones.
        val samples = spread(.1f, .3f, 180) + spread(.8f, 1f, 20)
        val fit = PressureCalibrationFit.fit(samples)!!
        val median = samples.sorted()[samples.size / 2]
        val output = PressureCalibration.apply(median, fit.minimumInput, fit.maximumInput, 1f, fit.responseCurve)
        assertEquals(.5f, output, .03f)
        assertEquals(fit.responseCurve, PressureResponseCurve.normalize(fit.responseCurve))
    }

    @Test fun aSingleRepeatedPressureStillGivesAUsableRange() {
        val fit = PressureCalibrationFit.fit(FloatArray(100) { .6f })!!
        assertTrue(fit.maximumInput - fit.minimumInput >= .05f - 1e-4f)
        assertTrue(fit.maximumInput <= 1f)
    }
}
