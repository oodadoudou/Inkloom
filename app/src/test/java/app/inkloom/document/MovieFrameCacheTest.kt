package app.inkloom.document

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

/** Playing or exporting long movie layers does not fill the device with cached frames. */
class MovieFrameCacheTest {
    @Test fun theFramesUsedLongestAgoGoWhenTheCacheIsFull() {
        val directory = Files.createTempDirectory("frames").toFile()
        val frames = (0 until 10).map { i -> File(directory, "m-$i.png").apply { writeBytes(ByteArray(100)); setLastModified(1_000_000L + i * 1000L) } }
        MovieFrames.trim(directory, 1000)
        assertEquals("within the limit nothing goes", 10, directory.list()!!.size)
        MovieFrames.trim(directory, 800)
        assertEquals(frames.drop(4).map { it.name }.toSet(), directory.list()!!.toSet())
        directory.deleteRecursively()
    }
}
