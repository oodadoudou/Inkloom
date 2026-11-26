package app.inkloom.pixel

import app.inkloom.document.AnimationCel
import app.inkloom.document.AnimationEdits
import app.inkloom.document.AnimationFolder
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerRole
import app.inkloom.document.RasterTileSurfaceRef
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionAndSheetTest {
    private val r = 0xFFFF0000.toInt()
    /** A 2 × 3 block standing on the bottom of a 6 × 6 picture. */
    private val figure = IntArray(36).also { p -> for (y in 3..5) for (x in 2..3) p[y * 6 + x] = r }

    private fun box(pixels: IntArray): IntArray {
        var l = 6; var t = 6; var rr = -1; var b = -1
        for (y in 0 until 6) for (x in 0 until 6) if (pixels[y * 6 + x] != 0) { l = minOf(l, x); t = minOf(t, y); rr = maxOf(rr, x); b = maxOf(b, y) }
        return intArrayOf(l, t, rr, b)
    }

    @Test fun bobMovesTheWholeDrawingByOnePixel() {
        val frames = MotionHelpers.frames(MotionHelpers.Kind.BOB, figure, 6, 6)
        assertEquals(4, frames.size)
        assertArrayEquals(intArrayOf(2, 2, 3, 4), box(frames[1]))
        assertTrue(frames.all { f -> f.count { it == r } in 4..6 })
    }

    @Test fun breathingAndSquashKeepTheFeetOnTheGround() {
        MotionHelpers.frames(MotionHelpers.Kind.BREATHE, figure, 6, 6).forEach { assertEquals(5, box(it)[3]) }
        val squash = MotionHelpers.frames(MotionHelpers.Kind.SQUASH, figure, 6, 6)
        assertEquals("squashed: wider", 4, box(squash[0])[2] - box(squash[0])[0] + 1)
        assertEquals("stretched: taller", 5, box(squash[2])[3] - box(squash[2])[1] + 1)
        squash.forEach { assertEquals(5, box(it)[3]) }
    }

    @Test fun everyFrameIsWholePixelsOfTheDrawingsColours() {
        MotionHelpers.Kind.entries.forEach { kind ->
            MotionHelpers.frames(kind, figure, 6, 6).forEach { frame -> assertTrue("$kind", frame.all { it == 0 || it == r }) }
        }
    }

    @Test fun sheetsCutIntoCellsAndDropEmptyEnds() {
        // A 5 × 2 sheet of 2 × 2 cells with a 1-pixel gap: two cells.
        val sheet = IntArray(10).also { it[0] = r; it[3] = r }
        assertEquals(1, SpriteSheet.gap(5, 2, 2, 2))
        val cells = SpriteSheet.slice(sheet, 5, 2, 2, 2, 1)
        assertEquals(2, cells.size)
        assertEquals(r, cells[0][0]); assertEquals(r, cells[1][0])
        assertEquals("empty last cell dropped", 1, SpriteSheet.slice(IntArray(8).also { it[0] = r }, 4, 2, 2, 2).size)
    }

    @Test fun newCelsGoAfterTheShownOneAndTheFirstShows() {
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER,
            animation = AnimationFolder(cels = listOf(AnimationCel("a"), AnimationCel("b")), current = "a"))
        val page = InkPage(layers = listOf(folder, InkLayer(id = "a", name = "A", parentId = "f"), InkLayer(id = "b", name = "B", parentId = "f")))
        val refs = List(2) { RasterTileSurfaceRef("m$it.json", "s$it", 6, 6, 256, 1L) }
        val after = AnimationEdits.insertCels(page, "f", refs, "Bob")
        val cels = after.layers.first { it.id == "f" }.animation!!.cels.map { it.layerId }
        val made = after.layers.filter { it.name.startsWith("Bob") }
        assertEquals(listOf("a", made[0].id, made[1].id, "b"), cels)
        assertEquals(made[0].id, after.layers.first { it.id == "f" }.animation!!.current)
        assertTrue(made[0].visible && !made[1].visible)
    }

    @Test fun colourCyclingStepsRampColoursAndLeavesOthers() {
        val a = 0xFF000011.toInt(); val b = 0xFF000022.toInt(); val c = 0xFF000033.toInt(); val other = 0xFF00FF00.toInt()
        val frames = MotionHelpers.colorCycle(intArrayOf(a, b, c, other, 0), listOf(a, b, c))
        assertEquals(3, frames.size)
        assertArrayEquals(intArrayOf(a, b, c, other, 0), frames[0])
        assertArrayEquals(intArrayOf(b, c, a, other, 0), frames[1])
        assertArrayEquals(intArrayOf(c, a, b, other, 0), frames[2])
    }
}
