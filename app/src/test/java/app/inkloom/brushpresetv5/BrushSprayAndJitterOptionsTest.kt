package app.inkloom.brushpresetv5

import app.inkloom.settings.UiLanguage
import app.inkloom.ui.localizedLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushSprayAndJitterOptionsTest {
    private fun stampPreset(tips: List<String> = emptyList()) = BrushPresetV5(
        identity = PresetIdentity("stamp-options", "Stamp options", family = BrushFamily.PENCIL, renderBrushId = "stamp-options"),
        renderSeed = 11,
        tip = TipSettings(size = 20f),
        deposition = DepositionSettings(),
        dynamics = DynamicsSettings(PressureMappings(), TiltMappings()),
        tipTexture = if (tips.isEmpty()) TipTextureSettings() else TipTextureSettings(procedural = false, assetPath = tips.first(), assetPaths = tips),
        stamp = StampSettings(),
    )

    private fun ids(preset: BrushPresetV5) = BrushOptionDescriptors.productionPanels(preset).flatMap { it.second }.map { it.id }

    @Test fun stampBrushesOfferSprayRibbonAndColorJitterSwitches() {
        val ids = ids(stampPreset())
        assertTrue("sprayEnabled" in ids)
        assertTrue("stampRibbonEnabled" in ids)
        assertTrue("colorJitterEnabled" in ids)
        assertFalse("values wait for their switch", "sprayDensity" in ids || "colorJitterHue" in ids)
        assertFalse("one tip has no order", "tipOrder" in ids)
        assertTrue("tipOrder" in ids(stampPreset(listOf("/a.png", "/b.png"))))
    }

    @Test fun switchingOnRevealsTheAmountsAndEditsLandInTheStamp() {
        val spray = BrushOptionDescriptors.option("sprayEnabled").apply(stampPreset(), 1f)
        assertNotNull(spray.stamp?.spray)
        val sprayIds = ids(spray)
        listOf("sprayParticleSize", "sprayDensity", "sprayBias", "spraySpread").forEach { assertTrue(it, it in sprayIds) }
        val dense = BrushOptionDescriptors.option("sprayDensity").apply(spray, 60f)
        assertEquals(60f, dense.stamp?.spray?.density ?: 0f, 0f)
        val biased = BrushOptionDescriptors.option("sprayBias").apply(dense, -500f)
        assertEquals("values stay in range", -100f, biased.stamp?.spray?.bias ?: 0f, 0f)
        assertNull(BrushOptionDescriptors.option("sprayEnabled").apply(biased, 0f).stamp?.spray)

        val jitter = BrushOptionDescriptors.option("colorJitterEnabled").apply(stampPreset(), 1f)
        val jitterIds = ids(jitter)
        listOf("colorJitterHue", "colorJitterSubColor", "colorJitterStrokeHue", "colorJitterStrokeSubColor").forEach { assertTrue(it, it in jitterIds) }
        val sub = BrushOptionDescriptors.option("colorJitterSubColor").apply(jitter, .4f)
        val stroke = BrushOptionDescriptors.option("colorJitterStrokeValue").apply(sub, .3f)
        assertEquals(ColorJitterSettings(subColorMix = .4f, strokeValue = .3f), stroke.stamp?.colorJitter)
        assertEquals(stroke, BrushPresetV5Codec.decodeOrNull(BrushPresetV5Codec.encode(stroke)))
    }

    @Test fun ribbonAndTipOrderEditTheStamp() {
        val ribbon = BrushOptionDescriptors.option("stampRibbonEnabled").apply(stampPreset(), 1f)
        assertTrue(ribbon.stamp?.ribbon == true)
        val ordered = BrushOptionDescriptors.option("tipOrder").apply(stampPreset(listOf("/a.png", "/b.png")), TipOrder.PING_PONG.ordinal.toFloat())
        assertEquals(TipOrder.PING_PONG, ordered.stamp?.tipOrder)
    }

    @Test fun erasersAndContinuousInkHideColorJitterAndSpray() {
        val eraser = stampPreset().copy(output = BrushOutput.ERASE)
        assertFalse("colorJitterEnabled" in ids(eraser))
        val ink = stampPreset().copy(identity = stampPreset().identity.copy(family = BrushFamily.INK), tipTexture = null, stamp = null)
        assertFalse("sprayEnabled" in ids(ink) || "colorJitterEnabled" in ids(ink))
    }

    @Test fun everyNewOptionKeepsThePresetExecutableAndIsTranslated() {
        val full = listOf("sprayEnabled", "colorJitterEnabled").fold(stampPreset(listOf("/a.png", "/b.png"))) { preset, id ->
            BrushOptionDescriptors.option(id).apply(preset, 1f)
        }
        val options = BrushOptionDescriptors.productionPanels(full).flatMap { it.second }
            .filter { it.group in setOf(BrushOptionGroup.SPRAY, BrushOptionGroup.COLOR_JITTER) || it.id in setOf("stampRibbonEnabled", "tipOrder") }
        assertEquals(16, options.size)
        options.forEach { option ->
            listOf(option.valueRange.start, option.valueRange.endInclusive).forEach { probe ->
                val result = BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(option.apply(full, probe)))
                assertTrue("${option.id} at $probe: $result", result is BrushExecutionCapabilityResolution.Supported)
            }
            assertTrue(option.localizedLabel(UiLanguage.SIMPLIFIED_CHINESE).isNotBlank())
        }
        assertTrue(BrushOptionGroup.SPRAY.localizedLabel(UiLanguage.SIMPLIFIED_CHINESE).isNotBlank())
        assertTrue(TipOrder.entries.all { it.localizedLabel(UiLanguage.ENGLISH).isNotBlank() })
    }
}
