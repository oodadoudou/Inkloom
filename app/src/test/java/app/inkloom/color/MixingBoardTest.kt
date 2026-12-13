package app.inkloom.color

import org.junit.Assert.*
import org.junit.Test

class MixingBoardTest {
    @Test fun pressureControlsContinuousPaintWidthAndPreviewMatchesPublication() {
        val board = MixingBoard(160, 100)
        board.begin(10f, 20f, MixingBoard.Tool.PAINT, 0xff115588.toInt(), 14f, .1f)
        board.move(145f, 20f, .1f); board.finish()
        board.begin(10f, 70f, MixingBoard.Tool.PAINT, 0xffff4400.toInt(), 14f, 1f)
        board.move(145f, 70f, 1f)
        val preview = board.snapshot()
        board.finish(); assertArrayEquals(preview, board.snapshot())
        val lightWidth = (0..40).count { board.sample(70f, it.toFloat()) ushr 24 > 10 }
        val firmWidth = (45..99).count { board.sample(70f, it.toFloat()) ushr 24 > 10 }
        assertTrue("Light contact is visibly finer without becoming disconnected", lightWidth in 3..12)
        assertTrue("Full pressure uses a broader footprint", firmWidth > lightWidth * 2)
        for (x in 15..140) assertTrue(board.sample(x.toFloat(), 20f) ushr 24 > 200)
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

    @Test fun blueOverYellowMixesTowardsGreenAndFirmerPressureBringsMoreBlue() {
        val yellow = 0xffffdd00.toInt(); val blue = 0xff0033ff.toInt()
        val board = MixingBoard(200, 120)
        // A yellow field across the top two rows of strokes.
        for (y in listOf(20f, 34f, 48f, 62f, 76f)) { board.begin(5f, y, MixingBoard.Tool.PAINT, yellow, 12f); board.move(195f, y); board.finish() }
        assertEquals(yellow, board.sample(100f, 48f))
        board.begin(20f, 30f, MixingBoard.Tool.PAINT, blue, 12f, .15f); board.move(180f, 30f, .15f); board.finish()
        board.begin(20f, 66f, MixingBoard.Tool.PAINT, blue, 12f, 1f); board.move(180f, 66f, 1f); board.finish()
        val light = board.sample(100f, 30f); val firm = board.sample(100f, 66f)
        fun r(c: Int) = c ushr 16 and 255
        fun g(c: Int) = c ushr 8 and 255
        fun b(c: Int) = c and 255
        fun hue(c: Int): Float {
            val rr = r(c) / 255f; val gg = g(c) / 255f; val bb = b(c) / 255f
            val max = maxOf(rr, gg, bb); val d = max - minOf(rr, gg, bb)
            if (d == 0f) return 0f
            val h = when (max) { rr -> ((gg - bb) / d).mod(6f); gg -> (bb - rr) / d + 2f; else -> (rr - gg) / d + 4f }
            return h * 60f
        }
        for ((name, c) in listOf("light" to light, "firm" to firm)) {
            assertNotEquals("$name pressure never stays yellow", yellow, c)
            assertEquals("$name: the mix stays opaque", 255, c ushr 24)
            assertTrue("$name: blue comes in (${Integer.toHexString(c)})", b(c) >= 60)
            assertTrue("$name: red drops further than green, towards green (${Integer.toHexString(c)})", g(c) > r(c))
            assertTrue("$name: the hue leaves yellow for green and blue (${hue(c)})", hue(c) in 75f..235f)
        }
        assertTrue("firm pressure lays down more blue (${Integer.toHexString(light)} vs ${Integer.toHexString(firm)})", b(firm) > b(light) + 40 && r(firm) < r(light))
        // Going over the same place again brings in more blue.
        board.begin(20f, 30f, MixingBoard.Tool.PAINT, blue, 12f, .15f); board.move(180f, 30f, .15f); board.finish()
        val again = board.sample(100f, 30f)
        assertTrue("a second light pass adds blue (${Integer.toHexString(light)} -> ${Integer.toHexString(again)})", b(again) > b(light) + 10)
        // Picking from the board returns the mixed colour, and a firm stroke on a clean area is exactly blue.
        board.begin(100f, 66f, MixingBoard.Tool.PICK, 0, 4f); assertFalse(board.finish())
        assertEquals(firm, board.sample(100f, 66f))
        board.begin(20f, 105f, MixingBoard.Tool.PAINT, blue, 8f, 1f); board.move(180f, 105f, 1f); board.finish()
        for (x in 30..170 step 10) assertEquals("clean area at $x", blue, board.sample(x.toFloat(), 105f))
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
