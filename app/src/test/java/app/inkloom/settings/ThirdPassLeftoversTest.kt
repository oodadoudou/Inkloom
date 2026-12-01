package app.inkloom.settings

import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.brushpresetv5.VectorEraseKind
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.ui.CanvasInformation
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ThirdPassLeftoversTest {
    @Test fun quickAccessKeepsItsTileSizeAndGroups() {
        val access = QuickAccessSets.withItem(QuickAccess(tileSize = 2), QuickAccessItem.group("Layers"))
        val twice = QuickAccessSets.withItem(access, QuickAccessItem.group("Layers"))
        val back = QuickAccessCodec.decode(QuickAccessCodec.encode(twice))
        assertEquals(2, back.tileSize)
        assertEquals("two groups of one name both stay", 2, back.shown.items.count { it.kind == QuickAccessItem.Kind.GROUP })
        assertEquals(1, QuickAccessCodec.decode("""{"current":"set-1","list":false,"sets":[{"id":"set-1","name":"1","items":[]}]}""").tileSize)
    }

    @Test fun informationShowsLengthsInTheChosenUnit() {
        val info = CanvasInformation(selectionWidth = 300, selectionHeight = 400, pixelsPerInch = 300f)
        assertEquals(500, info.diagonal)
        assertEquals("25.4", info.length(300, "mm"))
        assertEquals("1.00", info.length(300, "in"))
        assertEquals("300", info.length(300, "px"))
    }

    @Test fun colourSetViewsIncludeCspsExtraSizesAndRows() {
        val json = Json { ignoreUnknownKeys = true }
        val library = ColorSetLibrary(view = ColorSetView.ROW_16)
        assertEquals(ColorSetView.ROW_16, json.decodeFromString(ColorSetLibrary.serializer(), json.encodeToString(ColorSetLibrary.serializer(), library)).view)
        assertEquals(listOf(ColorSetView.EX_SMALL, ColorSetView.SMALL, ColorSetView.MEDIUM, ColorSetView.LARGE, ColorSetView.EX_LARGE), ColorSetView.shown.take(5))
    }

    @Test fun defaultErasersEraseVectorLinesAsCspsDo() {
        fun vector(id: String) = BrushPresetV5Codec.decodeOrNull(SystemBrushCatalog.brushes.first { it.id == id }.v5PresetJson)?.erase?.vector
        assertEquals(VectorEraseKind.TOUCHED_AREA, vector("system-hard-eraser"))
        assertEquals(VectorEraseKind.UP_TO_INTERSECTION, vector("system-vector-eraser"))
        assertEquals(VectorEraseKind.WHOLE_LINE, vector("system-rough-eraser"))
    }
}
