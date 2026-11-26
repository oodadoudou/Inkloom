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
object TimelapseVideoExport {
    fun write(frames: List<File>, seconds: Int?, output: FileDescriptor, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        require(frames.isNotEmpty()) { "Nothing has been recorded yet" }
        val plan = TimelapsePlans.plan(frames.size, seconds)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(frames.first().path, it) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The recording cannot be read" }
        val (width, height) = AnimationVideoExport.videoSize(bounds.outWidth, bounds.outWidth.toFloat(), bounds.outHeight.toFloat())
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
