package app.inkloom.importer

import app.inkloom.brushpresetv5.AntiOverflowScaling
import app.inkloom.brushpresetv5.AntiOverflowSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SutReferenceDecoderTest {
    @Test fun `a sut brush that stops at reference lines keeps every anti-overflow setting`() {
        // The Variant row of a real .sut watercolour brush with Anti-overflow on.
        val row = mapOf("BrushUseReferLayer" to 1f, "FillReferVectorCenter" to 1f, "FillColorMargin" to 10f, "FillUseExpand" to 1f,
            "FillExpandLength" to 10f, "FillExpandLengthUnit" to 0f, "FillExpandType" to 2f)
        val settings = SutReferenceDecoder.antiOverflow { name, default -> row[name] ?: default }
        assertEquals(AntiOverflowSettings(enabled = true, vectorPath = true, colorMargin = .1f, areaScaling = true,
            areaScalingPixels = 10f, scalingMode = AntiOverflowScaling.DARKEST), settings)
    }

    @Test fun `a brush with nothing set imports none, and an old file without the columns too`() {
        val row = mapOf("BrushUseReferLayer" to 0f, "FillColorMargin" to 10f, "FillUseExpand" to 0f, "FillExpandLength" to 10f)
        assertNull(SutReferenceDecoder.antiOverflow { name, default -> row[name] ?: default })
        assertNull(SutReferenceDecoder.antiOverflow { _, default -> default })
        assertNull(SutReferenceDecoder.erase { _, default -> default })
    }

    @Test fun `an eraser set to erase all layers keeps it`() {
        val row = mapOf("BrushEraseAllLayer" to 1f)
        assertEquals(true, SutReferenceDecoder.erase { name, default -> row[name] ?: default }?.allLayers)
    }

    @Test fun `a sut brush that ends in texture density, thickness and the dual brush's gap by speed keeps its targets and gap settings`() {
        val row = mapOf("BrushUseIn" to 1f, "BrushUseOut" to 1f, "BrushInOutBySpeed" to 1f, "BrushAtLeast1Pixel" to 1f, "BrushAdjustFlowByInterval" to 1f)
        val preset = app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(app.inkloom.model.SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" }).copy(spacing = app.inkloom.brushpresetv5.SpacingSettings(app.inkloom.brushpresetv5.SpacingMode.RELATIVE, .05f))
        val targets = listOf(Triple(SutReferenceDecoder.TARGET_SIZE, false, 0f), Triple(SutReferenceDecoder.TARGET_TEXTURE_DENSITY, true, .3f),
            Triple(SutReferenceDecoder.TARGET_THICKNESS, true, .5f), Triple(SutReferenceDecoder.DUAL_TARGET + SutReferenceDecoder.TARGET_GAP, true, .2f))
        val imported = SutReferenceDecoder.strokeExtras(preset, { name, default -> row[name] ?: default }, targets)
        val stroke = imported.stroke!!
        assertEquals(app.inkloom.brushpresetv5.TaperTargets(size = false, textureDensity = true, textureDensityMinimum = .3f, thickness = true, thicknessMinimum = .5f,
            dual = app.inkloom.brushpresetv5.DualTaperTargets(gap = .2f)),
            stroke.taperTargets)
        assertEquals(true, stroke.taperStartEnabled && stroke.taperEndEnabled && stroke.taperBySpeed && stroke.atLeastOnePixel)
        assertEquals(true, imported.spacing!!.adjustDensityByGap)
    }
}
