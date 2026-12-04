package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Draws the animation camera's frame as a thin outline in Preferences > Animation's 2D camera colour and opacity. */
internal class CameraFramePainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()

    /** [corners] are x, y fractions of a page drawn [width] × [height]; [hairline] is about one screen pixel in canvas units. */
    fun draw(canvas: Canvas, corners: FloatArray?, width: Float, height: Float, hairline: Float) {
        if (corners == null || corners.size < 8 || width <= 0f || height <= 0f) return
        paint.strokeWidth = hairline * 1.5f
        val look = ActiveCanvasPreferences.value.display
        paint.color = (look.cameraColor.toInt() and 0x00FFFFFF) or ((look.cameraOpacity.coerceIn(0f, 1f) * 255).toInt() shl 24)
        path.rewind()
        path.moveTo(corners[0] * width, corners[1] * height)
        for (i in 1 until 4) path.lineTo(corners[i * 2] * width, corners[i * 2 + 1] * height)
        path.close()
        canvas.drawPath(path, paint)
    }
}
