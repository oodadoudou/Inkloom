package app.inkloom.settings

import app.inkloom.model.EditorTool
import org.junit.Assert.*
import org.junit.Test

class ToolPaletteLayoutTest {
    @Test fun roundTripKeepsEveryToolAndSeparators() {
        val decoded=ToolPaletteLayout.decode(ToolPaletteLayout.encode(ToolPaletteLayout.defaultEntries))
        assertEquals(EditorTool.entries.toSet(),decoded.filterIsInstance<ToolPaletteEntry.Tool>().map { it.tool }.toSet())
        assertEquals(4,decoded.count { it == ToolPaletteEntry.Separator })
        assertEquals(ViewToolKinds.railKinds,decoded.filterIsInstance<ToolPaletteEntry.View>().map { it.kind })
        assertEquals(BrushToolKinds.railKinds,decoded.filterIsInstance<ToolPaletteEntry.Kind>().map { it.kind })
    }

    @Test fun freshRailsFollowClipStudioPaintsDrawingTools() {
        val drawing=ToolPaletteLayout.defaultEntries.dropWhile { it != ToolPaletteEntry.Tool(EditorTool.PEN) }.take(7)
        assertEquals(listOf(ToolPaletteEntry.Tool(EditorTool.PEN))+BrushToolKinds.railKinds.map(ToolPaletteEntry::Kind)+
            listOf(ToolPaletteEntry.Tool(EditorTool.ERASER),ToolPaletteEntry.Tool(EditorTool.SMUDGE)),drawing)
    }

    @Test fun aSavedRailGetsTheNewToolsWherePenWasAndNothingElseMoves() {
        val saved="LASER,PEN,HIGHLIGHTER,ERASER,|,SELECT,EYEDROPPER,FILL,GRADIENT,SMUDGE,LIQUIFY,CORRECT_LINE,RULER,FRAME,|,SHAPE,TEXT,NOTE,LINK,IMAGE"
        val migrated=ToolPaletteLayout.encode(ToolPaletteLayout.decode(saved))
        assertEquals("LASER,PEN,KIND_PENCIL,KIND_BRUSH,KIND_AIRBRUSH,KIND_DECORATION,HIGHLIGHTER,ERASER,|,SELECT,EYEDROPPER,FILL,GRADIENT,SMUDGE,LIQUIFY,CORRECT_LINE,RULER,FRAME,|,SHAPE,TEXT,NOTE,LINK,IMAGE,|,VIEW_ZOOM,VIEW_HAND,VIEW_ROTATE,VIEW_MOVE_LAYER",migrated)
        assertEquals("migrating twice changes nothing",migrated,ToolPaletteLayout.encode(ToolPaletteLayout.decode(migrated)))
        val moved=ToolPaletteLayout.encode(ToolPaletteLayout.decode("PEN,KIND_BRUSH,ERASER,|,KIND_PENCIL"))
        assertTrue("a kind the user moved stays put",moved.startsWith("PEN,KIND_BRUSH,KIND_AIRBRUSH,KIND_DECORATION,ERASER,|,KIND_PENCIL"))
        assertEquals("an unknown kind token is dropped",ToolPaletteLayout.decode("PEN,ERASER"),ToolPaletteLayout.decode("PEN,KIND_NOPE,ERASER"))
    }

    @Test fun freshRailsStartWithClipStudioPaintsViewToolsAndAMovedOneStays() {
        assertEquals(ViewToolKinds.railKinds.map(ToolPaletteEntry::View), ToolPaletteLayout.defaultEntries.take(4))
        val moved = ToolPaletteLayout.encode(ToolPaletteLayout.decode("PEN,VIEW_HAND,ERASER"))
        assertTrue("Hand stays where the user put it: $moved", moved.contains(",VIEW_HAND,ERASER,"))
        assertEquals("the others join the end once", 1, Regex("VIEW_HAND").findAll(moved).count())
        assertTrue(moved.endsWith(",|,VIEW_ZOOM,VIEW_ROTATE,VIEW_MOVE_LAYER"))
    }

    @Test fun movingAcrossSeparatorChangesGroupWithoutLosingTools() {
        val original=ToolPaletteLayout.defaultEntries
        val image=original.indexOf(ToolPaletteEntry.Tool(EditorTool.IMAGE))
        val firstSeparator=original.indexOf(ToolPaletteEntry.Separator)
        val moved=ToolPaletteLayout.move(original,image,firstSeparator)
        assertTrue(moved.indexOf(ToolPaletteEntry.Tool(EditorTool.IMAGE)) < moved.indexOf(ToolPaletteEntry.Separator))
        assertEquals(EditorTool.entries.size,moved.filterIsInstance<ToolPaletteEntry.Tool>().size)
    }

    @Test fun malformedLayoutFallsBackAndRepeatedSeparatorsCollapse() {
        assertEquals(ToolPaletteLayout.defaultEntries,ToolPaletteLayout.decode("PEN,|,|,PEN"))
        val normalized=ToolPaletteLayout.normalize(listOf(ToolPaletteEntry.Separator,ToolPaletteEntry.Tool(EditorTool.PEN),ToolPaletteEntry.Separator,ToolPaletteEntry.Separator))
        assertFalse(normalized.first() == ToolPaletteEntry.Separator)
        assertFalse(normalized.last() == ToolPaletteEntry.Separator)
    }

    @Test fun aShortEdgeWrapsTheRailIntoTwoColumnsAsClipStudioPaintDoes() {
        val entries=ToolPaletteLayout.defaultEntries
        assertEquals("a tall edge keeps one column",listOf(entries),ToolPaletteLayout.railColumns(entries,2000f))
        val columns=ToolPaletteLayout.railColumns(entries,500f)
        assertEquals(2,columns.size)
        assertEquals("every entry once, in order",entries.filterNot { it==ToolPaletteEntry.Separator },columns.flatten().filterNot { it==ToolPaletteEntry.Separator })
        columns.forEach { column ->
            assertTrue("no column starts or ends with a separator",column.first()!=ToolPaletteEntry.Separator&&column.last()!=ToolPaletteEntry.Separator)
        }
        val tall=columns.map { ToolPaletteLayout.railHeightDp(it) }
        assertTrue("balanced: $tall",kotlin.math.abs(tall[0]-tall[1])<=ToolPaletteLayout.TOOL_DP*2)
    }
}
