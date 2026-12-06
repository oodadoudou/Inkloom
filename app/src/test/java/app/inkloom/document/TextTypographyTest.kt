package app.inkloom.document

import app.inkloom.settings.TextAddMode
import app.inkloom.settings.TextToolSettings
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's text properties: ratios, Auto TateChuYoko, and the tool settings reaching the text. */
class TextTypographyTest {
    private fun layout(line: String, vertical: Boolean = false, h: Float = 1f, v: Float = 1f, across: Int = 2, lines: Int = 1) =
        TextLayoutEngine.layout(TextLayoutSpec(List(lines) { line }, size = 10f, lineSpacing = 1f, boxWidth = 100f, boxHeight = 100f,
            vertical = vertical, clip = false, horizontalRatio = h, verticalRatio = v, tateChuYoko = across), FixedMeasure)

    @Test fun tateChuYokoSetsShortHalfWidthRunsAcrossUpToTheChosenLength() {
        fun across(text: String, max: Int) = layout("あ${text}い", vertical = true, across = max).runs.single { it.text == text }.let { !it.sideways }
        assertTrue(across("12", 2)); assertTrue(across("AB", 2)); assertFalse(across("ABC", 2))
        assertTrue(across("2026", 4)); assertFalse(across("12", 0)); assertTrue(across("7", 1)); assertFalse(across("12", 1))
        // A run set across takes one cell, so the next character follows one size below it.
        val runs = layout("あ2026い", vertical = true, across = 4).runs
        assertEquals(runs.single { it.text == "あ" }.y + 20f, runs.single { it.text == "い" }.y, .001f)
    }

    @Test fun ratiosStretchGlyphsAndTheirPitch() {
        val plain = layout("ab", lines = 2)
        val wide = layout("ab", h = 2f, lines = 2)
        assertEquals(plain.runs.map { it.y }, wide.runs.map { it.y })
        assertTrue(wide.runs.all { it.scaleX == 2f && it.scaleY == 1f })
        val tall = layout("ab", v = 1.5f, lines = 2)
        assertEquals(plain.extent * 1.5f, tall.extent, .001f)
        assertEquals((plain.runs[1].y - plain.runs[0].y) * 1.5f, tall.runs[1].y - tall.runs[0].y, .001f)
        // Vertical text: the horizontal ratio widens the columns.
        assertEquals(layout("あい", vertical = true, lines = 2).extent * 2f, layout("あい", vertical = true, h = 2f, lines = 2).extent, .001f)
    }

    @Test fun centredTextStaysCentredWhenStretched() {
        val run = TextLayoutEngine.layout(TextLayoutSpec(listOf("ab"), size = 10f, boxWidth = 100f, boxHeight = 100f,
            alignment = InkTextAlignment.CENTER, horizontalRatio = 2f), FixedMeasure).runs.single()
        assertEquals(50f, run.x + 10f * run.scaleX / 2f, .001f)
    }

    @Test fun toolSettingsReachTheNewTextAndOnlyTheChangeReachesTheSelectedText() {
        val tool = TextToolSettings(lineSpacing = 1.5f, letterSpacing = .1f, horizontalRatio = .8f, verticalRatio = 1.2f, background = 0x80FFFF00, tateChuYoko = 4)
        val placed = tool.applied(PageElement.Text(x = 0f, y = 0f, text = "x"), 0xFF000000)
        assertEquals(1.5f, placed.lineSpacing); assertEquals(.1f, placed.letterSpacing); assertEquals(.8f, placed.horizontalRatio)
        assertEquals(1.2f, placed.verticalRatio); assertEquals(0x80FFFF00, placed.backgroundArgb); assertEquals(4, placed.tateChuYoko)
        val selected = PageElement.Text(x = 0f, y = 0f, text = "y", textSize = 80f, fontFamily = "system:serif", vertical = true)
        val changed = tool.copy(horizontalRatio = 1.4f).changes(tool, selected)
        assertEquals(selected.copy(horizontalRatio = 1.4f), changed)
    }

    @Test fun settingsAndTextsKeepTheirValuesAndOldOnesLoad() {
        val tool = TextToolSettings(lineSpacing = 1.6f, horizontalRatio = 1.3f, background = 0x40000000, tateChuYoko = 3, howToAdd = TextAddMode.AUTO)
        assertEquals(tool, TextToolSettings.decode(TextToolSettings.encode(tool)))
        assertEquals(TextToolSettings(size = 30f), TextToolSettings.decode("""{"size":30}"""))
        val json = Json { ignoreUnknownKeys = true }
        val text = PageElement.Text(x = .1f, y = .2f, text = "z", horizontalRatio = .7f, verticalRatio = 1.1f, backgroundArgb = 0xFF00FF00, tateChuYoko = 0)
        assertEquals(text, json.decodeFromString(PageElement.serializer(), json.encodeToString(PageElement.serializer(), text)))
        val old = json.decodeFromString(PageElement.serializer(), """{"type":"text","id":"t","x":0.1,"y":0.2,"text":"old"}""") as PageElement.Text
        assertEquals(1f, old.horizontalRatio); assertEquals(1f, old.verticalRatio); assertNull(old.backgroundArgb); assertEquals(2, old.tateChuYoko)
    }
}

/** CSP's How to add: a new text, or the selected text gaining a line. */
class TextInsertionTest {
    private val selected = PageElement.Text(id = "s", x = .1f, y = .1f, width = 400f, height = 200f, text = "first")
    private val fresh = PageElement.Text(id = "n", x = .7f, y = .7f, text = "second")
    private fun place(mode: TextAddMode, x: Float?, y: Float?, selection: PageElement.Text? = selected) =
        TextInsertion.place(mode, selection, "second", fresh, x, y, 1000f, 1000f)

    @Test fun eachModeGoesToItsStandardPlace() {
        assertEquals(fresh, place(TextAddMode.NEW, .2f, .2f))
        assertEquals(selected.copy(text = "first\nsecond"), place(TextAddMode.SELECTED, .9f, .9f))
        assertEquals(selected.copy(text = "first\nsecond"), place(TextAddMode.AUTO, .3f, .2f))
        assertEquals(fresh, place(TextAddMode.AUTO, .7f, .7f))
        assertEquals(fresh, place(TextAddMode.SELECTED, .2f, .2f, selection = null))
    }
}
