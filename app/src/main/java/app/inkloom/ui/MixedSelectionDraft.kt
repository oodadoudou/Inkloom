package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import app.inkloom.document.PageElement
import app.inkloom.document.StructuredElementTransform
import app.inkloom.engine.v5.tools.SelectionAffineTransform
import app.inkloom.engine.v5.tools.SelectionRasterTransform

internal class MixedSelectionSource(
    val elements: List<PageElement>,
    val bitmap: Bitmap,
    val remainingBitmap: Bitmap? = null,
    val release: () -> Unit = {},
)

/** Presentation-only draft; source objects remain editable and are committed as geometry. */
internal class MixedSelectionDraft(val source: MixedSelectionSource) : AutoCloseable {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun draw(canvas: Canvas, transform: SelectionRasterTransform, canvasWidth: Int, canvasHeight: Int) {
        if (source.bitmap.isRecycled || canvasWidth <= 0 || canvasHeight <= 0) return
        val columns = 32
        val rows = 32
        val vertices = FloatArray((columns + 1) * (rows + 1) * 2)
        var index = 0
        for (row in 0..rows) for (column in 0..columns) {
            val x = source.bitmap.width * column / columns.toFloat()
            val y = source.bitmap.height * row / rows.toFloat()
            val mapped = transform.forward(x, y)
            vertices[index++] = mapped.first * canvasWidth / source.bitmap.width
            vertices[index++] = mapped.second * canvasHeight / source.bitmap.height
        }
        canvas.drawBitmapMesh(source.bitmap, columns, rows, vertices, 0, null, 0, paint)
    }

    /**
     * The source objects moved with the layer's pixels. The raster and [pageWidth] × [pageHeight] are the visible page cut by
     * [crop], while the objects keep whole-page positions: they are moved on the visible page and stored back.
     */
    fun transformed(transform: SelectionRasterTransform, rasterWidth: Int, rasterHeight: Int,
                    pageWidth: Float, pageHeight: Float, scaleLines: Boolean = false,
                    crop: app.inkloom.document.PageCrop = app.inkloom.document.PageCrop()): List<PageElement> =
        moved(source.elements, transform, rasterWidth, rasterHeight, pageWidth, pageHeight, scaleLines, crop)

    companion object {
        /** [elements] (whole-page positions) moved by [transform] on the visible page cut by [crop], stored back in whole-page positions. */
        fun moved(elements: List<PageElement>, transform: SelectionRasterTransform, rasterWidth: Int, rasterHeight: Int,
                  pageWidth: Float, pageHeight: Float, scaleLines: Boolean, crop: app.inkloom.document.PageCrop): List<PageElement> = elements.map {
            val shown = app.inkloom.document.PageCropTransform.projected(it, crop)
            app.inkloom.document.PageCropTransform.unproject(StructuredElementTransform.map(shown, transform, rasterWidth, rasterHeight, pageWidth, pageHeight, scaleLines), crop)
        }
    }

    override fun close() {
        source.bitmap.recycle()
        source.remainingBitmap?.takeIf { it !== source.bitmap }?.recycle()
        source.release()
    }
}
