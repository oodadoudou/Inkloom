package app.inkloom.settings

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.DepositionSettings
import app.inkloom.brushpresetv5.DynamicsSettings
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.TaperLengthMode
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FigureBrushTest {
    private val pen = BrushPresetV5(
        identity = PresetIdentity(id = "pen", name = "Pen", family = BrushFamily.INK, renderBrushId = "system-pen"),
        renderSeed = 1,
        tip = TipSettings(size = 8f),
        deposition = DepositionSettings(opacity = .8f),
        dynamics = DynamicsSettings(pressure = PressureMappings(), tilt = TiltMappings()),
    )

    @Test
    fun theFigureToolsOwnSettingsReachTheBrushItDrawsWith() {
        val drawn = FigureBrush(blendMode = BrushBlendMode.MULTIPLY, starting = true, ending = true, startLength = 12f, endLength = 30f,
            sharpenCorners = true).applyTo(pen)
        assertEquals(BrushBlendMode.MULTIPLY, drawn.deposition.blendMode)
        val stroke = requireNotNull(drawn.stroke)
        assertTrue(stroke.taperStartEnabled && stroke.taperEndEnabled)
        assertEquals(12f, stroke.taperStartLength, 0f)
        assertEquals(30f, stroke.taperEndLength, 0f)
        assertEquals(TaperLengthMode.LENGTH, stroke.taperMode)
        assertTrue(stroke.postCorrectionSharpAngles)
        // The pen's own tip and opacity are left as they are.
        assertEquals(8f, drawn.tip.size, 0f)
        assertEquals(.8f, drawn.deposition.opacity, 0f)
    }

    @Test
    fun byPercentageTapersAShareOfTheLineAndOffLeavesTheEndsAlone() {
        val share = FigureBrush(taper = FigureTaper.PERCENTAGE, ending = true, endShare = .25f).applyTo(pen).stroke!!
        assertEquals(TaperLengthMode.FRACTION, share.taperMode)
        assertFalse(share.taperStartEnabled)
        assertEquals(.25f, share.taperEndLength, 0f)
        val plain = FigureBrush().applyTo(pen).stroke!!
        assertFalse(plain.taperStartEnabled || plain.taperEndEnabled)
    }
}
