package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.toArgb
import app.inkloom.ui.theme.Accent

/** Draws the animation camera's frame as a thin accent outline. */
internal class CameraFramePainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Accent.toArgb() }
    private val path = Path()

    /** [corners] are x, y fractions of a page drawn [width] × [height]; [hairline] is about one screen pixel in canvas units. */
    fun draw(canvas: Canvas, corners: FloatArray?, width: Float, height: Float, hairline: Float) {
        if (corners == null || corners.size < 8 || width <= 0f || height <= 0f) return
        paint.strokeWidth = hairline * 1.5f
        path.rewind()
        path.moveTo(corners[0] * width, corners[1] * height)
        for (i in 1 until 4) path.lineTo(corners[i * 2] * width, corners[i * 2 + 1] * height)
        path.close()
        canvas.drawPath(path, paint)
    }
}
