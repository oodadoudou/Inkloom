package app.inkloom.brushpresetv5

import app.inkloom.document.ProcreateBrushBlend
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ImportedInkCompositeTest {
    private fun brush(format: BrushFormat) = ImportedBrush(name = "b", format = format, compatibility = Compatibility.COMPLETE, sizeBytes = 0, report = emptyList())

    @Test fun procreateBlendModesMapOntoBrushModes() {
        assertEquals(BrushBlendMode.MULTIPLY, ImportedInkComposite.procreate(ProcreateBrushBlend.MULTIPLY))
        assertEquals(BrushBlendMode.SCREEN, ImportedInkComposite.procreate(ProcreateBrushBlend.SCREEN))
        assertEquals(BrushBlendMode.DIFFERENCE, ImportedInkComposite.procreate(ProcreateBrushBlend.EXCLUSION))
        assertEquals(BrushBlendMode.BRIGHTNESS, ImportedInkComposite.procreate(ProcreateBrushBlend.LUMINOSITY))
        assertEquals(BrushBlendMode.NORMAL, ImportedInkComposite.procreate(99))
        val source = brush(BrushFormat.PROCREATE).copy(procreateBrushBlendMode = ProcreateBrushBlend.OVERLAY)
        assertEquals(BrushBlendMode.OVERLAY, ImportedInkComposite.blendMode(source))
    }

    @Test fun sutCompositeCodesFollowTheLayerModeTable() {
        assertEquals(BrushBlendMode.NORMAL, ImportedInkComposite.sut(0))
        assertEquals(BrushBlendMode.MULTIPLY, ImportedInkComposite.sut(2))
        assertEquals(BrushBlendMode.GLOW_DODGE, ImportedInkComposite.sut(10))
        assertEquals(BrushBlendMode.ADD_GLOW, ImportedInkComposite.sut(12))
        assertEquals(BrushBlendMode.OVERLAY, ImportedInkComposite.sut(14))
        assertEquals(BrushBlendMode.BRIGHTNESS, ImportedInkComposite.sut(26))
        assertEquals("Darker color is not a sub tool mode", BrushBlendMode.NORMAL, ImportedInkComposite.sut(6))
        assertEquals(BrushBlendMode.LINEAR_BURN, ImportedInkComposite.blendMode(brush(BrushFormat.SUT).copy(procreateBrushBlendMode = 4)))
        assertEquals("Native brushes author their own mode", BrushBlendMode.NORMAL,
            ImportedInkComposite.blendMode(brush(BrushFormat.INKLOOM).copy(procreateBrushBlendMode = 4)))
    }

    @Test fun watercolorEdgeCarriesRangeUnitsAndStrengths() {
        assertNull(ImportedInkComposite.watercolorEdge(brush(BrushFormat.SUT)))
        val edge = ImportedInkComposite.watercolorEdge(brush(BrushFormat.SUT).copy(waterEdgeEnabled = true,
            waterEdgeRadius = 2f, waterEdgeRadiusUnit = 2, waterEdgeOpacity = .4f, waterEdgeDarkness = .6f, waterEdgeBlur = 3f))!!
        assertEquals(2f * 3.7795275f, edge.range, .0001f)
        assertEquals(3f, edge.blur, 0f)
        assertEquals(.4f, edge.opacity, 0f)
        assertEquals(.6f, edge.darkness, 0f)
    }

    @Test fun applyLeavesErasersAlone() {
        val source = brush(BrushFormat.SUT).copy(procreateBrushBlendMode = 2, waterEdgeEnabled = true)
        val eraser = preset().copy(output = BrushOutput.ERASE)
        assertSame(eraser, ImportedInkComposite.apply(source, eraser))
        val paint = ImportedInkComposite.apply(source, preset())
        assertEquals(BrushBlendMode.MULTIPLY, paint.deposition.blendMode)
        assertEquals(3f, paint.watercolorEdge!!.range, 0f)
    }

    @Test fun repairAddsTheModeToPresetsImportedBeforeItExecuted() {
        val stale = BrushPresetV5Codec.encode(preset()).replace(",\"blendMode\":\"NORMAL\"", "").replace(",\"watercolorEdge\":null", "")
        val source = brush(BrushFormat.PROCREATE).copy(procreateBrushBlendMode = ProcreateBrushBlend.SCREEN, v5PresetJson = stale)
        assertEquals(false, stale.contains("blendMode") || stale.contains("watercolorEdge"))
        val repaired = BrushPresetV5Codec.decodeOrNull(ImportedInkComposite.repair(source).v5PresetJson)!!
        assertEquals(BrushBlendMode.SCREEN, repaired.deposition.blendMode)
        val current = source.copy(v5PresetJson = BrushPresetV5Codec.encode(preset()))
        assertSame("A preset that already carries the field keeps the user's choice", current, ImportedInkComposite.repair(current))
    }

    private fun preset() = BrushPresetV5(
        identity = PresetIdentity("p", "p", family = BrushFamily.INK, renderBrushId = "p"),
        renderSeed = 1,
        tip = TipSettings(),
        deposition = DepositionSettings(),
        dynamics = DynamicsSettings(PressureMappings(), TiltMappings()),
    )
}
