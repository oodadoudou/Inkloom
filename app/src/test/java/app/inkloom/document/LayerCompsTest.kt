package app.inkloom.document

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipInputStream

class LayerCompsTest {
    private val background = InkLayer(id = "bg", name = "Paper", role = LayerRole.BACKGROUND)
    private val ink = InkLayer(id = "ink", name = "Ink")
    private val color = InkLayer(id = "color", name = "Color", opacity = .8f, blendMode = LayerBlendMode.MULTIPLY)
    private val page = InkPage(layers = listOf(background, color, ink))

    @Test fun captureAndApplyRestoreVisibilityOpacityAndBlend() {
        val day = LayerComps.capture(page, "  Day  ")
        assertEquals("Day", day.name)
        val night = page.copy(layers = listOf(background.copy(visible = false), color.copy(opacity = .3f, blendMode = LayerBlendMode.SCREEN), ink.copy(visible = false)))
        val back = LayerComps.apply(night, day)
        assertEquals(page.layers, back.layers)
        assertTrue(LayerComps.matches(back, day))
        assertFalse(LayerComps.matches(night, day))
    }

    @Test fun layersTheCompDoesNotKnowKeepTheirLook() {
        val comp = LayerComp(name = "Only ink", states = mapOf("ink" to LayerCompState(visible = false), "gone" to LayerCompState(visible = false)))
        val added = InkLayer(id = "new", name = "New", opacity = .5f)
        val applied = LayerComps.apply(page.copy(layers = page.layers + added), comp)
        assertFalse(applied.layers.first { it.id == "ink" }.visible)
        assertEquals(color, applied.layers.first { it.id == "color" })
        assertEquals(added, applied.layers.first { it.id == "new" })
    }

    @Test fun backgroundOnlyShowsOrHides() {
        val comp = LayerComp(states = mapOf("bg" to LayerCompState(visible = false, opacity = .1f, blendMode = LayerBlendMode.SCREEN)))
        assertEquals(background.copy(visible = false), LayerComps.apply(page, comp).layers.first())
    }

    @Test fun applyEditUndoesAndRedoesIncludingSolo() {
        val comp = LayerComps.capture(page.copy(layers = page.layers.map { if (it.id == "ink") it.copy(visible = false) else it }), "Flat")
        val solo = page.copy(soloLayerId = "color", soloVisibilityBefore = mapOf("ink" to true),
            layers = page.layers.map { if (it.id == "ink") it.copy(visible = false) else it })
        val edit = requireNotNull(LayerCompApplyEdit.create(page, comp))
        val applied = requireNotNull(edit.apply(page))
        assertFalse(applied.layers.first { it.id == "ink" }.visible)
        assertEquals(page, edit.apply(applied, undo = true))
        // A later change to a layer the comp switched makes the undo stale.
        assertNull(edit.apply(applied.copy(layers = applied.layers.map { if (it.id == "ink") it.copy(visible = true) else it }), undo = true))
        // Switching from a solo view ends it, and undo brings it back.
        val fromSolo = requireNotNull(LayerCompApplyEdit.create(solo, LayerComps.capture(page, "All")))
        val shown = requireNotNull(fromSolo.apply(solo))
        assertNull(shown.soloLayerId)
        assertTrue(shown.layers.first { it.id == "ink" }.visible)
        assertEquals(solo, fromSolo.apply(shown, undo = true))
    }

    @Test fun compsRoundTripAndOldPagesDecodeWithout() {
        val withComps = page.copy(layerComps = listOf(LayerComps.capture(page, "A", id = "a")))
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(withComps, json.decodeFromString<InkPage>(Json.encodeToString(InkPage.serializer(), withComps)))
        val old = json.decodeFromString<InkPage>("""{"id":"p","title":"Old","layers":[{"id":"ink","name":"Ink"}]}""")
        assertTrue(old.layerComps.isEmpty())
        val sparse = json.decodeFromString<LayerComp>("""{"name":"Sparse","states":{"ink":{"visible":false}}}""")
        assertEquals(LayerCompState(visible = false), sparse.states.getValue("ink"))
    }

    @Test fun exportWritesOneNamedImagePerComp() {
        val comps = page.copy(layerComps = listOf(LayerComp(id = "1", name = "Day"), LayerComp(id = "2", name = "Night/Rain",
            states = mapOf("ink" to LayerCompState(visible = false)))))
        val directory = Files.createTempDirectory("comps").toFile()
        val rendered = mutableListOf<InkPage>()
        val bytes = ByteArrayOutputStream()
        try {
            LayerCompExport(directory) { comp, file, _ -> rendered += comp; file.writeText(comp.layers.joinToString { "${it.id}=${it.visible}" }) }
                .write(comps, bytes)
        } finally { directory.deleteRecursively() }
        val entries = mutableMapOf<String, String>()
        ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entries[it.name] = zip.readBytes().decodeToString() }
        }
        assertEquals(listOf("01 Day.png", "02 Night_Rain.png"), entries.keys.toList())
        assertTrue(entries.getValue("02 Night_Rain.png").contains("ink=false"))
        assertTrue(entries.getValue("01 Day.png").contains("ink=true"))
        assertEquals("03.png", LayerCompExport.entryName(2, 3, " .. ", "png"))
    }
}
