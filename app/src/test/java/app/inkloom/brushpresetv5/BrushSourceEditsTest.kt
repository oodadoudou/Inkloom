package app.inkloom.brushpresetv5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushSourceEditsTest {
    private val base = BrushPresetV5(identity = PresetIdentity("s", "S", family = BrushFamily.INK, renderBrushId = "s"), renderSeed = 1,
        tip = TipSettings(18f), deposition = DepositionSettings(), dynamics = DynamicsSettings(PressureMappings(), TiltMappings()))
    private val tips = base.copy(tipTexture = TipTextureSettings(procedural = false, assetPath = "a",
        assetPaths = listOf("a", "b", "c"), alphaThreshold = .3f))

    @Test fun aTipMovesWithinTheSequenceAndLeadsAsTheFirstImage() {
        val moved = BrushSourceEdits.moveTip(tips, secondary = false, from = 2, to = 0)
        assertEquals(listOf("c", "a", "b"), moved.tipTexture!!.assetPaths)
        assertEquals("c", moved.tipTexture!!.assetPath)
        assertEquals(.3f, moved.tipTexture!!.alphaThreshold)
        assertEquals(listOf("b", "a", "c"), BrushSourceEdits.moveTip(tips, false, 0, 1).tipTexture!!.assetPaths)
    }

    @Test fun secondaryTipsMoveWithoutTouchingThePrimary() {
        val dual = tips.copy(dual = DualBrushSettings(listOf("x", "y")))
        val moved = BrushSourceEdits.moveTip(dual, secondary = true, from = 0, to = 1)
        assertEquals(listOf("y", "x"), moved.dual!!.tipAssetPaths)
        assertEquals(tips.tipTexture, moved.tipTexture)
    }

    @Test fun movesOutOfRangeOrInPlaceChangeNothing() {
        assertSame(tips, BrushSourceEdits.moveTip(tips, false, 1, 1))
        assertSame(tips, BrushSourceEdits.moveTip(tips, false, 0, 3))
        assertSame(tips, BrushSourceEdits.moveTip(tips, false, -1, 0))
        assertSame(base, BrushSourceEdits.moveTip(base, true, 0, 1))
    }

    @Test fun aGeneratedTipReplacesTheImagesAndKeepsOtherTipSettings() {
        val generated = BrushSourceEdits.withGeneratedTip(tips.copy(tipTexture = tips.tipTexture!!.copy(toothStrength = .4f)), ProceduralTipKind.SQUARE)
        val texture = generated.tipTexture!!
        assertTrue(texture.procedural)
        assertEquals(ProceduralTipKind.SQUARE, texture.proceduralKind)
        assertNull(texture.assetPath)
        assertTrue(texture.assetPaths.isEmpty())
        assertEquals(.4f, texture.toothStrength)
        assertEquals(ProceduralTipKind.SQUARE, BrushSourceEdits.generatedTip(generated))
    }

    @Test fun theGeneratedTipIsKnownOnlyWhenNoImageIsStamped() {
        assertNull(BrushSourceEdits.generatedTip(tips))
        assertEquals(ProceduralTipKind.ROUND, BrushSourceEdits.generatedTip(base))
        val legacy = base.copy(tipTexture = TipTextureSettings(procedural = false, assetPath = "old"))
        assertEquals(listOf("old"), BrushSourceEdits.tipPaths(legacy))
        assertNull(BrushSourceEdits.generatedTip(legacy))
    }

    @Test fun aDraggedTileLandsOnTheNearestPlace() {
        assertEquals(0, BrushSourceEdits.dropIndex(0, 30f, 72f, 3))
        assertEquals(1, BrushSourceEdits.dropIndex(0, 40f, 72f, 3))
        assertEquals(2, BrushSourceEdits.dropIndex(0, 1_000f, 72f, 3))
        assertEquals(0, BrushSourceEdits.dropIndex(2, -1_000f, 72f, 3))
        assertEquals(1, BrushSourceEdits.dropIndex(1, Float.NaN, 72f, 3))
    }

    @Test fun onlyGeneralTipsAreOfferedAndEachIsSupportedByInk() {
        assertTrue(ProceduralTipKind.LACE !in BrushSourceEdits.generatedTips)
        BrushSourceEdits.generatedTips.forEach { kind ->
            val program = CompiledBrushProgramV5.compile(BrushSourceEdits.withGeneratedTip(base, kind))
            assertEquals("$kind", BrushExecutionCapabilityResolution.Supported, BrushExecutionCapabilityResolver.resolve(program))
        }
    }
}
