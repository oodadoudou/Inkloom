package app.inkloom.document

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelapseTest {
    @Test fun theFirstEditIsCapturedAtOnceAndABurstCollapsesIntoOneTrailingFrame() {
        val throttle = TimelapseThrottle(1_000L)
        assertEquals(0L, throttle.request(10_000L))
        assertNull("a capture is already due", throttle.request(10_100L))
        throttle.captured(10_050L)
        assertEquals(950L, throttle.request(10_100L))
        assertNull(throttle.request(10_500L))
        throttle.captured(11_050L)
        assertEquals("after a quiet spell, at once", 0L, throttle.request(20_000L))
    }

    @Test fun framesAreNumberedInOrderAndDeletedWithTheFile() {
        val root = Files.createTempDirectory("timelapse").toFile()
        try {
            val frames = TimelapseFrames(root)
            assertEquals(0, frames.count("doc"))
            repeat(3) { frames.nextFrame("doc").writeText("frame $it") }
            frames.folder("doc").resolve("000004.jpg.part").writeText("unfinished")
            assertEquals(listOf("000001.jpg", "000002.jpg", "000003.jpg"), frames.frames("doc").map { it.name })
            assertEquals("000004.jpg", frames.nextFrame("doc").name)
            assertEquals(0, frames.count("other"))
            assertTrue(frames.delete("doc"))
            assertFalse(frames.folder("doc").exists())
            assertTrue("deleting nothing succeeds", frames.delete("doc"))
        } finally { root.deleteRecursively() }
    }

    @Test(expected = IllegalArgumentException::class) fun documentIdsCannotLeaveTheFolder() {
        TimelapseFrames(Files.createTempDirectory("timelapse").toFile()).folder("../escape")
    }

    @Test fun aSetLengthDropsOrHoldsFramesEvenly() {
        val short = TimelapsePlans.plan(900, 15)
        assertEquals(15 * TimelapsePlans.FPS, short.frames.size)
        assertEquals(0, short.frames.first())
        assertEquals(898, short.frames.last())
        assertEquals(short.frames.sorted(), short.frames)
        val held = TimelapsePlans.plan(10, 15)
        assertEquals(450, held.frames.size)
        assertEquals((0 until 10).toList(), held.frames.distinct())
    }

    @Test fun theFullRecordingKeepsEveryFrame() {
        assertEquals((0 until 42).toList(), TimelapsePlans.plan(42, null).frames)
        assertTrue(TimelapsePlans.plan(0, 30).frames.isEmpty())
    }

    @Test fun framesAreSmallOnTheirLongSide() {
        assertEquals(720, TimelapsePlans.frameWidth(2480f, 1600f))
        assertEquals(450, TimelapsePlans.frameWidth(800f, 1280f))
    }
}
