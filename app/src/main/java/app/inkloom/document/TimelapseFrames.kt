package app.inkloom.document

import java.io.File

/**
 * A file's timelapse recording: small JPEG frames under `<root>/<documentId>/`, numbered in the
 * order they were taken. The folder lives beside the library, never inside a document or a package.
 */
class TimelapseFrames(private val root: File) {
    fun folder(documentId: String): File {
        require(SAFE_ID.matches(documentId)) { "Invalid document id" }
        return File(root, documentId)
    }

    fun frames(documentId: String): List<File> =
        folder(documentId).listFiles { file -> file.isFile && FRAME.matches(file.name) }.orEmpty().sortedBy(File::getName)

    fun count(documentId: String): Int = frames(documentId).size

    /** Where the next frame goes; the number follows the last frame taken. */
    fun nextFrame(documentId: String): File {
        val last = frames(documentId).lastOrNull()?.name?.substringBefore('.')?.toIntOrNull() ?: 0
        return File(folder(documentId).apply { mkdirs() }, String.format(java.util.Locale.ROOT, "%06d.jpg", last + 1))
    }

    fun delete(documentId: String): Boolean = folder(documentId).let { !it.exists() || it.deleteRecursively() }

    private companion object {
        val SAFE_ID = Regex("[A-Za-z0-9._-]{1,128}")
        val FRAME = Regex("\\d{6}\\.jpg")
    }
}

/**
 * Lets frames be taken at most once per [intervalMillis]. The first edit after a quiet spell is
 * captured at once; edits during the interval collapse into one capture at its end, so the last
 * state of a burst is always recorded.
 */
class TimelapseThrottle(private val intervalMillis: Long) {
    private var lastCapture: Long? = null
    private var pending = false

    /** How long to wait before capturing for an edit at [now], or null when a capture is already due. */
    @Synchronized
    fun request(now: Long): Long? {
        if (pending) return null
        pending = true
        val last = lastCapture ?: return 0L
        return (last + intervalMillis - now).coerceAtLeast(0L)
    }

    @Synchronized
    fun captured(now: Long) {
        lastCapture = now
        pending = false
    }
}

/** Which recorded frames a timelapse video shows, and at what rate. */
data class TimelapsePlan(val frames: List<Int>, val fps: Int)

object TimelapsePlans {
    const val FPS = 30
    /** CSP's export lengths in seconds; null keeps every frame. */
    val LENGTHS: List<Int?> = listOf(15, 30, 60, null)

    /** Frames are this many pixels on their long side. */
    const val FRAME_SIZE = 720

    /** A frame's width for a page of this visible size, so its long side is [FRAME_SIZE]. */
    fun frameWidth(visibleWidth: Float, visibleHeight: Float): Int =
        if (visibleWidth >= visibleHeight) FRAME_SIZE
        else (FRAME_SIZE * visibleWidth / visibleHeight.coerceAtLeast(1f)).toInt().coerceIn(1, FRAME_SIZE)

    /**
     * Every frame for the full recording; for a set length, frames dropped (or held) evenly so the
     * video lasts exactly [seconds].
     */
    fun plan(count: Int, seconds: Int?): TimelapsePlan {
        if (count <= 0) return TimelapsePlan(emptyList(), FPS)
        if (seconds == null) return TimelapsePlan(List(count) { it }, FPS)
        require(seconds > 0) { "Length must be positive" }
        val total = seconds * FPS
        return TimelapsePlan(List(total) { (it.toLong() * count / total).toInt() }, FPS)
    }
}
