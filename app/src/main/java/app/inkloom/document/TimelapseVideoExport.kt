package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.io.File
import java.io.FileDescriptor

/**
 * A timelapse recording as an MP4, CSP's File > Timelapse > Export: the frames in the order taken,
 * fitted into the first frame's size (other page shapes letterboxed on white). One frame is decoded
 * at a time; held frames reuse the last one's planes.
 */
/** CSP's timelapse export aspect: the canvas's own, or a fixed one the canvas is fitted into. */
enum class TimelapseAspect(val ratio: Float?) { CANVAS(null), WIDE(16f / 9f), TALL(9f / 16f), STANDARD(4f / 3f), SQUARE(1f) }

/** CSP's Export timelapse settings: the length, the long side in pixels and the aspect. */
data class TimelapseExportOptions(val seconds: Int? = null, val longSide: Int = 1920, val aspect: TimelapseAspect = TimelapseAspect.CANVAS) {
    /** The video size for frames [frameWidth] × [frameHeight]: multiples of 16 within what the encoder takes. */
    fun size(frameWidth: Int, frameHeight: Int): Pair<Int, Int> {
        val ratio = aspect.ratio ?: (frameWidth / frameHeight.coerceAtLeast(1).toFloat())
        val long = longSide.coerceIn(160, MAX_LONG_SIDE)
        val (w, h) = if (ratio >= 1f) long.toFloat() to long / ratio else long * ratio to long.toFloat()
        fun even(v: Float) = (((v + 8f) / 16f).toInt() * 16).coerceIn(16, MAX_LONG_SIDE)
        return even(w) to even(h)
    }

    companion object {
        const val MAX_LONG_SIDE = 1920
        val LONG_SIDES = listOf(640, 1280, 1920)
    }
}

object TimelapseVideoExport {
    fun write(frames: List<File>, seconds: Int?, output: FileDescriptor, onProgress: (Int, Int) -> Unit = { _, _ -> }) =
        write(frames, TimelapseExportOptions(seconds), output, onProgress)

    fun write(frames: List<File>, options: TimelapseExportOptions, output: FileDescriptor, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val seconds = options.seconds
        require(frames.isNotEmpty()) { "Nothing has been recorded yet" }
        val plan = TimelapsePlans.plan(frames.size, seconds)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(frames.first().path, it) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The recording cannot be read" }
        val (width, height) = options.size(bounds.outWidth, bounds.outHeight)
        var lastIndex = -1
        var lastYuv = ByteArray(0)
        H264VideoWriter.write(width, height, plan.fps, plan.frames.size, output, { position ->
            val index = plan.frames[position]
            if (index != lastIndex) { lastYuv = yuv(frames[index], width, height, lastYuv); lastIndex = index }
            lastYuv
        }, onProgress)
    }

    /** One frame as I420 planes; a frame that cannot be read repeats the one before it. */
    private fun yuv(file: File, width: Int, height: Int, previous: ByteArray): ByteArray {
        val decoded = BitmapFactory.decodeFile(file.path) ?: return previous.takeIf { it.isNotEmpty() } ?: blank(width, height)
        val fitted = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            fitted.eraseColor(Color.WHITE)
            Canvas(fitted).drawBitmap(decoded, null, fit(decoded.width, decoded.height, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
            val argb = IntArray(width * height).also { fitted.getPixels(it, 0, width, 0, 0, width, height) }
            return VideoFrames.i420(argb, width, height)
        } finally { fitted.recycle(); decoded.recycle() }
    }

    private fun blank(width: Int, height: Int): ByteArray = VideoFrames.i420(IntArray(width * height) { Color.WHITE }, width, height)

    private fun fit(sourceWidth: Int, sourceHeight: Int, width: Int, height: Int): RectF {
        val scale = minOf(width / sourceWidth.toFloat(), height / sourceHeight.toFloat())
        val w = sourceWidth * scale; val h = sourceHeight * scale
        return RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
    }
}
