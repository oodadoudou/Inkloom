package app.inkloom.document

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.File
import java.security.MessageDigest

/**
 * Frames of movie layers, decoded on demand with Android's media framework and kept as small PNG
 * files in the cache: a frame is decoded the first time it is shown and read back after that.
 */
object MovieFrames {
    /** Longest side of a cached frame; movie layers are shown on the page, not at the movie's full size. */
    private const val MAX_SIDE = 1920
    private val lock = Any()
    /** The frame cache is kept under this size; the frames used longest ago go first. */
    private const val MAX_CACHE_BYTES = 1L shl 30
    /** The cache is measured once every this many new frames, not on every one. */
    private const val TRIM_EVERY = 64
    private var written = 0

    /** What a movie file holds: its length in ms and the frame size (rotation applied). */
    data class Info(val durationMs: Long, val width: Int, val height: Int)

    fun info(path: String): Info = retrieve(path) { retriever ->
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        var width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        var height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        if (rotation % 180 != 0) width = height.also { height = width }
        require(duration > 0L && width > 0 && height > 0) { "This file has no picture to show" }
        Info(duration, width, height)
    }

    /** The cached PNG of [path]'s frame at [ms] if it was decoded before, without decoding it. */
    fun cachedFrame(directory: File, path: String, ms: Long): File? = File(directory, "${key(path)}-$ms.png").takeIf(File::isFile)

    /** The cached PNG of [path]'s frame at [ms], decoded now if it is not cached yet. */
    fun frameFile(directory: File, path: String, ms: Long): File {
        val file = File(directory, "${key(path)}-$ms.png")
        if (file.isFile) return file.also { it.setLastModified(System.currentTimeMillis()) }
        synchronized(lock) {
            if (file.isFile) return file
            if (++written % TRIM_EVERY == 0) trim(directory, MAX_CACHE_BYTES)
            val bitmap = decode(path, ms)
            try {
                val temporary = File(directory, ".${System.nanoTime()}.tmp")
                try {
                    temporary.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "Could not keep the movie frame" } }
                    check(temporary.renameTo(file)) { "Could not keep the movie frame" }
                } finally { temporary.delete() }
            } finally { bitmap.recycle() }
        }
        return file
    }

    /**
     * Deletes the cached frames in [directory] used longest ago until it holds at most three
     * quarters of [maxBytes]; nothing when it is within [maxBytes]. A deleted frame is decoded again when next shown.
     */
    fun trim(directory: File, maxBytes: Long) {
        val frames = directory.listFiles { file -> file.isFile && file.name.endsWith(".png") }.orEmpty()
        var total = frames.sumOf(File::length)
        if (total <= maxBytes) return
        for (frame in frames.sortedBy(File::lastModified)) {
            if (total <= maxBytes / 4 * 3) break
            val size = frame.length()
            if (frame.delete()) total -= size
        }
    }

    /** [path]'s frame closest to [ms], at most [MAX_SIDE] pixels a side; the caller recycles it. */
    fun decode(path: String, ms: Long, maxSide: Int = MAX_SIDE): Bitmap = retrieve(path) { retriever ->
        // Past the last frame's time CLOSEST can give nothing; the key frame before it is the frame shown there.
        val frame = requireNotNull(retriever.getFrameAtTime(ms * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: retriever.getFrameAtTime(ms * 1000L, MediaMetadataRetriever.OPTION_PREVIOUS_SYNC)) { "The movie frame could not be read" }
        val scale = minOf(1f, maxSide / maxOf(frame.width, frame.height).toFloat())
        if (scale >= 1f) frame else Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1),
            (frame.height * scale).toInt().coerceAtLeast(1), true).also { frame.recycle() }
    }

    /**
     * [page] with each movie image showing its frame for [state] (a frame file in place of its first
     * frame), and movie images whose clip shows nothing there left out. Pages without movies are
     * returned as they are.
     */
    fun staged(assets: DocumentAssetService, page: InkPage, state: FrameState): InkPage =
        staged(page, state.movieTimes) { movie, ms -> frameFile(assets.mediaCacheDirectory, movie.assetPath, ms) }

    /** [page] as the canvas shows it at its current frame, for still exports: each movie layer at its frame there. */
    fun shown(assets: DocumentAssetService, page: InkPage): InkPage =
        shown(page) { movie, ms -> frameFile(assets.mediaCacheDirectory, movie.assetPath, ms) }

    fun shown(page: InkPage, frame: (MovieSource, Long) -> File?): InkPage =
        if (MediaTracks.movies(page).isEmpty()) page
        else staged(page, MediaTracks.movieTimes(page, AnimationFrames.current(page), AnimationClock.frameRate(page, AnimationClock.WHOLE_PAGE)), frame)

    /** [page] with each movie image showing the file [frame] gives for its time ([page]'s own picture where it gives null). */
    fun staged(page: InkPage, movieTimes: Map<String, Long>, frame: (MovieSource, Long) -> File?): InkPage {
        if (movieTimes.isEmpty()) return page
        return page.copy(elements = page.elements.mapNotNull { element ->
            val movie = (element as? PageElement.Image)?.movie ?: return@mapNotNull element
            val ms = movieTimes[element.id] ?: return@mapNotNull element
            if (ms < 0L) null
            else runCatching { frame(movie, ms)?.let { element.copy(assetPath = it.absolutePath) } }.getOrNull() ?: element
        })
    }

    private fun <T> retrieve(path: String, read: (MediaMetadataRetriever) -> T): T {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            return read(retriever)
        } finally { runCatching { retriever.release() } }
    }

    private fun key(path: String): String = MessageDigest.getInstance("SHA-1").digest(path.toByteArray()).take(8)
        .joinToString("") { "%02x".format(it) }
}
