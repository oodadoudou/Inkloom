package app.inkloom.brushpresetv5

import app.inkloom.model.BrushFormat
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.*
import org.junit.Test

class QuickBrushEditSessionTest {
    private val factory get() = SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" }
    private val ids = listOf("flow", "pressureSizeEnabled", "smoothing")

    @Test fun pinnedIdsAreExposedExactlyAndInOrder() {
        val pins = listOf("hardness", "smoothing", "flow", "paperGrainDensity")
        assertEquals(pins, QuickBrushEditSession.start(factory, pins).options.map { it.id })
        assertEquals(listOf("flow", "smoothing"), QuickBrushEditSession.start(factory, listOf("flow", "smoothing", "flow")).options.map { it.id })
        assertTrue(QuickBrushEditSession.start(factory, emptyList()).options.isEmpty())
    }

    @Test fun idsTheBrushDoesNotOfferNeverShow() {
        val pen = SystemBrushCatalog.brushes.first { it.id == "system-g-pen" }
        val offered = BrushOptionDescriptors.productionPanels(BrushPresetV5Import.requirePreset(pen)).flatMap { it.second }.map { it.id }.toSet()
        val asked = listOf("missing-option", "smoothing", "paperGrainDensity", "flow")
        assertEquals(asked.filter { it in offered }, QuickBrushEditSession.start(pen, asked).options.map { it.id })
        assertFalse(QuickBrushEditSession.start(pen, asked).options.any { it.id == "missing-option" })
    }

    @Test fun factoryGestureSavesInPlaceAndAllocatesOnlyAtCommit() {
        val source = factory
        val original = BrushPresetV5Import.requirePreset(source)
        var draft = QuickBrushEditSession.start(source, ids)
        repeat(30) {
            draft = draft.change("flow", (it + 1) / 100f)
            assertEquals(source.id, draft.current.identity.id)
        }
        val saved = draft.commit()
        val preset = BrushPresetV5Import.requirePreset(saved)
        assertEquals(BrushFormat.INKLOOM, saved.format)
        assertNotEquals(source.id, saved.id)
        assertEquals(BrushInPlaceEdit.recordId(source.id), saved.id)
        assertEquals(source.name, saved.name)
        assertEquals(source.groupName, saved.groupName)
        assertEquals(saved.id, preset.identity.id)
        assertEquals(source.id, saved.derivedFromFactoryId)
        assertEquals(original.identity.version + 1, preset.identity.version)
        assertEquals(original.identity.renderBrushId, preset.identity.renderBrushId)
        assertEquals(original.renderSeed, preset.renderSeed)
        assertEquals(.3f, saved.flow, 0f)
        assertEquals(.3f, preset.deposition.flow, 0f)
        assertEquals(original, BrushPresetV5Import.requirePreset(factory))
    }

    @Test fun userEditKeepsIdentityAndUpdatesPressureAndRevision() {
        val user = QuickBrushEditSession.start(factory, ids).change("flow", .25f).commit()
        val before = BrushPresetV5Import.requirePreset(user)
        val saved = QuickBrushEditSession.start(user, ids).change("pressureSizeEnabled", 0f).commit()
        val after = BrushPresetV5Import.requirePreset(saved)
        assertEquals(user.id, saved.id)
        assertEquals(user.name, saved.name)
        assertEquals(before.identity.version + 1, after.identity.version)
        assertEquals(before.identity.renderBrushId, after.identity.renderBrushId)
        assertEquals(before.renderSeed, after.renderSeed)
        assertFalse(saved.sizePressureEnabled)
        assertFalse(after.dynamics.pressure.widthEnabled)
    }

    @Test fun unchangedAndDiscardedDraftsLeaveTheFactoryAlone() {
        val source = factory
        val session = QuickBrushEditSession.start(source, ids)
        assertSame(source, session.commit())
        assertSame(source, session.change("flow", .1f).change("flow", source.flow).commit())
        session.change("flow", .2f)
        assertFalse(session.changed)
        assertSame(source, session.commit())
    }

    @Test fun unsupportedOptionsAndNonFiniteInputAreExplicitlyRejected() {
        val session = QuickBrushEditSession.start(factory, ids)
        assertThrows(IllegalArgumentException::class.java) { session.change("missing-option", .5f) }
        assertThrows(IllegalArgumentException::class.java) { session.change("flow", Float.NaN) }
        val stamp = SystemBrushCatalog.brushes.first { it.id == "system-blend-copy-stamp" }
        assertTrue(assertThrows(IllegalArgumentException::class.java) { QuickBrushEditSession.start(stamp, ids) }.message!!.contains("tool controls"))
    }

    @Test fun blendBrushesOfferOnlyWhatTheirEngineDoes() {
        fun offered(id: String) = SystemBrushCatalog.brushes.first { it.id == id }.let { brush ->
            QuickBrushEditSession.start(brush, BrushOptionDescriptors.offered(brush, BrushPresetV5Import.requirePreset(brush)).flatMap { it.second }.map { it.id })
        }
        val smudge = offered("system-everyday-smudge")
        val names = smudge.options.map { it.id }
        assertTrue(names.containsAll(listOf("hardness", "pressureSizeMinimum", "pressureOpacityMinimum", "blendColoringEnabled")))
        assertFalse(names.any { it in setOf("flow", "spacing", "blendColoring", "blendBlurWidth") })
        val coloring = QuickBrushEditSession.start(smudge.change("blendColoringEnabled", 1f).commit(), listOf("blendColoring", "blendSmudgeOnlyPressure"))
        assertEquals(listOf(.2f, .9f), coloring.options.map { it.get(coloring.current) })
        assertTrue(offered("system-everyday-blur").options.any { it.id == "blendBlurWidth" })
        assertEquals(listOf("hardness"), offered("system-liquify-push").options.map { it.id })
    }

    @Test fun programIdentityMismatchCannotSilentlyProduceACopy() {
        assertThrows(IllegalArgumentException::class.java) { QuickBrushEditSession.start(factory.copy(id = "mismatched-import"), ids) }
    }

    @Test fun eraserAuthorEditsKeepTheEraserOutputAndRole() {
        val source = SystemBrushCatalog.brushes.first { it.id == "system-hard-eraser" }
        val saved = QuickBrushEditSession.start(source, ids).change("flow", .3f).commit()
        assertEquals(source.toolBinding, saved.toolBinding)
        assertEquals(BrushOutput.ERASE, BrushPresetV5Import.requirePreset(saved).output)
    }
}
