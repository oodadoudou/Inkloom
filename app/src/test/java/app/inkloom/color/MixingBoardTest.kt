package app.inkloom.color

import org.junit.Assert.*
import org.junit.Test

class MixingBoardTest {
    @Test fun pressureControlsContinuousPaintWidthAndPreviewMatchesPublication() {
        val board = MixingBoard(160, 100)
        board.begin(10f, 20f, MixingBoard.Tool.PAINT, 0xff115588.toInt(), 14f, .2f)
        board.move(145f, 20f, .2f); board.finish()
        board.begin(10f, 70f, MixingBoard.Tool.PAINT, 0xffff4400.toInt(), 14f, 1f)
        board.move(145f, 70f, 1f)
        val preview = board.snapshot()
        board.finish(); assertArrayEquals(preview, board.snapshot())
        val lightWidth = (0..40).count { board.sample(70f, it.toFloat()) ushr 24 > 10 }
        val firmWidth = (45..99).count { board.sample(70f, it.toFloat()) ushr 24 > 10 }
        assertTrue("Light contact leaves a line", lightWidth >= 3)
        assertTrue("Full pressure uses a broader footprint ($lightWidth, $firmWidth)", firmWidth > lightWidth * 1.3f)
        for (x in 15..140) assertTrue("a firm line has no holes", board.sample(x.toFloat(), 70f) ushr 24 > 200)
        assertTrue("a light touch lays thinner paint", board.sample(80f, 20f) ushr 24 in 1 until 200)
    }

    @Test fun overlappingPaintPreviewContainsTheBackdropAndIsExactAtCommit() {
        val board = MixingBoard(120, 80)
        board.begin(15f, 30f, MixingBoard.Tool.PAINT, 0xff0000ff.toInt(), 16f)
        board.move(100f, 30f); board.finish()
        val backdrop = board.snapshot()
        board.begin(60f, 15f, MixingBoard.Tool.PAINT, 0xffff0000.toInt(), 16f)
        board.move(60f, 65f)
        val preview = board.snapshot()
        assertEquals("Unchanged backdrop is visible during new paint", 0xff0000ff.toInt(), board.sample(25f, 30f))
        board.finish(); assertArrayEquals(preview, board.snapshot())
        board.undo(); assertArrayEquals(backdrop, board.snapshot())
        board.redo(); assertArrayEquals(preview, board.snapshot())
        val restored = MixingBoard(120, 80)
        restored.restore(preview); assertArrayEquals(preview, restored.snapshot())
    }

    @Test fun erasingTakesPaintOffWithAnExactPreviewAndUndo() {
        val board = MixingBoard(120, 80)
        board.begin(10f, 40f, MixingBoard.Tool.PAINT, 0xff0000ff.toInt(), 12f)
        board.move(110f, 40f); board.finish()
        val painted = board.snapshot()
        board.begin(60f, 10f, MixingBoard.Tool.ERASE, 0xffffff00.toInt(), 12f)
        board.move(60f, 70f)
        val preview = board.snapshot()
        assertEquals("the erased crossing is clear during the stroke", MixingBoard.PAPER, board.sample(60f, 40f))
        assertEquals("paint away from the eraser stays", 0xff0000ff.toInt(), board.sample(20f, 40f))
        assertTrue(board.finish()); assertArrayEquals(preview, board.snapshot())
        assertTrue("the eraser never lays its colour down", board.snapshot().none { it and 0xffffff == 0xffff00 && it ushr 24 > 0 })
        board.undo(); assertArrayEquals(painted, board.snapshot())
    }

    private val yellow = 0xffffdd00.toInt()
    private val blue = 0xff0033ff.toInt()
    private fun red(c: Int) = c ushr 16 and 255
    private fun blueOf(c: Int) = c and 255

    private fun MixingBoard.stroke(y: Float, color: Int, pressure: Float = 1f, from: Float = 20f, to: Float = 180f, brush: BoardBrush? = null) {
        begin(from, y, MixingBoard.Tool.PAINT, color, 14f, pressure, brush)
        var x = from
        while (x < to) { x += 4f; move(x, y, pressure) }
        finish()
    }

    /** A yellow field covering [height] rows from the top. */
    private fun yellowField(height: Int = 80) = MixingBoard(200, 120).apply {
        restore(IntArray(200 * 120) { if (it / 200 < height) yellow else 0 })
    }

    @Test fun paintMixesWithTheColourUnderItAndEveryPassBringsMore() {
        val board = yellowField()
        board.stroke(40f, blue)
        val once = board.sample(120f, 40f)
        assertEquals("the mix stays opaque", 255, once ushr 24)
        assertTrue("one pass is between the two colours (${Integer.toHexString(once)})", red(once) in 20..235 && blueOf(once) in 20..235)
        board.stroke(40f, blue)
        val twice = board.sample(120f, 40f)
        assertTrue("a second pass brings in more blue (${Integer.toHexString(once)} -> ${Integer.toHexString(twice)})",
            blueOf(twice) > blueOf(once) + 10 && red(twice) < red(once) - 10)
    }

    @Test fun theBrushCarriesTheColourItPassedOntoCleanPaper() {
        val board = MixingBoard(200, 120)
        board.restore(IntArray(200 * 120) { if (it % 200 < 80) yellow else 0 })
        board.stroke(60f, blue, from = 40f, to = 190f)
        val carried = board.sample(96f, 60f); val clean = board.sample(180f, 60f)
        assertTrue("just past the yellow the brush still carries some (${Integer.toHexString(carried)})", red(carried) > 12)
        assertTrue("and it runs out along the stroke (${Integer.toHexString(clean)})", red(clean) < red(carried) && blueOf(clean) > 235)
    }

    @Test fun theEditorsBrushPaintsAsItselfAndItsEraserErases() {
        fun brush(id: String) = BoardBrush(app.inkloom.brushpresetv5.CompiledBrushProgramV5.compile(
            app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(app.inkloom.model.SystemBrushCatalog.byId(id)!!)),
            app.inkloom.engine.v5.tools.BrushProgramPaintOps(app.inkloom.engine.v5.material.BrushTipMaskCache()))
        val board = yellowField()
        board.stroke(40f, blue, brush = brush("system-everyday-pencil"))
        val pencil = board.sample(120f, 40f)
        assertTrue("a pencil does not mix: it covers (${Integer.toHexString(pencil)})",
            red(pencil) <= 4 && blueOf(pencil) >= 250 && pencil ushr 24 == 255)
        val eraser = brush("system-everyday-eraser")
        assertTrue(eraser.erases)
        board.begin(20f, 40f, MixingBoard.Tool.ERASE, blue, 14f, 1f, eraser); board.move(180f, 40f, 1f)
        val preview = board.snapshot()
        assertEquals(MixingBoard.PAPER, board.sample(120f, 40f))
        board.finish(); assertArrayEquals(preview, board.snapshot())
    }

    @Test fun fastSparseStrokeHasNoHoles() {
        val board = MixingBoard(180, 60)
        board.begin(10f, 30f, MixingBoard.Tool.PAINT, 0xff112244.toInt(), 8f)
        board.move(170f, 30f); assertTrue(board.finish())
        for (x in 11..169) assertNotEquals("hole at $x", MixingBoard.PAPER, board.sample(x.toFloat(), 30f))
    }
    @Test fun cancellationDoesNotCommitAndUndoRedoAreExact() {
        val board = MixingBoard(60, 40)
        val blank = board.snapshot()
        board.begin(10f, 20f, MixingBoard.Tool.PAINT, 0xffff0000.toInt(), 6f)
        board.move(50f, 20f); board.cancel()
        assertArrayEquals(blank, board.snapshot()); assertFalse(board.canUndo)
        board.begin(10f, 20f, MixingBoard.Tool.PAINT, 0xffff0000.toInt(), 6f)
        board.move(50f, 20f); board.finish(); val painted = board.snapshot()
        assertTrue(board.undo()); assertArrayEquals(blank, board.snapshot())
        assertTrue(board.redo()); assertArrayEquals(painted, board.snapshot())
        assertTrue(board.clear()); assertArrayEquals(blank, board.snapshot())
        assertTrue(board.undo()); assertArrayEquals(painted, board.snapshot())
    }
    @Test fun pickingDoesNotChangePixelsOrHistory() {
        val board = MixingBoard(60, 40); val before = board.snapshot()
        board.begin(20f, 20f, MixingBoard.Tool.PICK, 0xffff0000.toInt(), 10f)
        board.move(30f, 20f); assertFalse(board.finish())
        assertArrayEquals(before, board.snapshot()); assertFalse(board.canUndo)
    }
    @Test fun historyIsBoundedAndNewStrokeClearsRedo() {
        val board = MixingBoard(120, 40)
        repeat(16) { i ->
            board.begin(i * 7f, 20f, MixingBoard.Tool.PAINT, 0xff111111.toInt(), 3f); board.finish()
        }
        var count = 0; while (board.undo()) count++
        assertEquals(12, count)
        board.begin(40f, 10f, MixingBoard.Tool.PAINT, 0xffff0000.toInt(), 4f); board.finish()
        assertFalse(board.canRedo)
    }
    @Test fun restoredBoardOwnsItsPixels() {
        val board = MixingBoard(40, 40)
        val data = IntArray(1600) { 0xffff0000.toInt() }
        board.restore(data); data.fill(0)
        assertEquals(0xffff0000.toInt(), board.sample(-10f, 300f))
        assertFalse(board.canUndo)
    }
    @Test fun transparentPaperDoesNotTintPigmentAndMixingRespectsAlpha() {
        val board = MixingBoard(60, 40)
        assertEquals(0, board.sample(20f, 20f))
        board.begin(20f, 20f, MixingBoard.Tool.PAINT, 0xffff0000.toInt(), 8f)
        board.finish()
        val red = board.sample(26f, 20f)
        assertTrue(red ushr 24 in 1..254)
        assertEquals(0x00ff0000, red and 0x00ffffff)
        assertEquals(0x80ff0000.toInt(), MixingBoard.sourceOver(0, 0xffff0000.toInt(), .5f))
        val snapshot = board.snapshot()
        board.clear(); assertTrue(board.snapshot().all { it == 0 })
        board.undo(); assertArrayEquals(snapshot, board.snapshot())
    }

}
