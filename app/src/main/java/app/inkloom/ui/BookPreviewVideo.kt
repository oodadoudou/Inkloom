package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import app.inkloom.document.H264VideoWriter
import app.inkloom.document.VideoFrames
import java.io.FileDescriptor
import kotlin.math.roundToInt

/**
 * The 3D book's page turns as a movie: the book shut on its cover, then each leaf turning over in
 * turn with a short pause at every opening, to the back cover, from the view as it is now.
 */
internal object BookPreviewVideo {
    const val FPS = 30
    private const val TURN_FRAMES = 24
    private const val HOLD_FRAMES = 18

    /** Where the book is at each frame: whole numbers are openings, fractions a leaf part-way over. */
    fun positions(leaves: Int): List<Float> = buildList {
        repeat(HOLD_FRAMES) { add(0f) }
        for (leaf in 0 until leaves) {
            for (step in 1..TURN_FRAMES) {
                val t = step / TURN_FRAMES.toFloat()
                // Eased like the preview's own turn: slow off the page, quick through the middle, settling down.
                add(leaf + t * t * (3f - 2f * t))
            }
            repeat(HOLD_FRAMES) { add((leaf + 1).toFloat()) }
        }
    }

    /** The view's size for the movie: [width] × [height] scaled to at most 1920 on the long side, even. */
    fun size(width: Int, height: Int): Pair<Int, Int> {
        val scale = minOf(1f, 1920f / maxOf(width, height).coerceAtLeast(1))
        fun even(v: Float) = ((v.roundToInt() / 2) * 2).coerceAtLeast(2)
        return even(width * scale) to even(height * scale)
    }

    /**
     * Writes the movie: [scene] gives the scene at a book position, [face] the picture of a face
     * (rendered on demand, on this thread), [background] fills behind the book.
     */
    fun write(width: Int, height: Int, leaves: Int, output: FileDescriptor, background: Int,
              scene: (Float) -> BookScene, draw: (Canvas, Float, Float, BookScene) -> Unit, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val (w, h) = size(width, height)
        val frames = positions(leaves)
        val image: Bitmap = createBitmap(w, h)
        val canvas = Canvas(image)
        val argb = IntArray(w * h)
        try {
            H264VideoWriter.write(w, h, FPS, frames.size, output, { index ->
                canvas.drawColor(background)
                draw(canvas, w.toFloat(), h.toFloat(), scene(frames[index]))
                image.getPixels(argb, 0, w, 0, 0, w, h)
                VideoFrames.i420(argb, w, h)
            }, onProgress)
        } finally {
            image.recycle()
        }
    }
}
