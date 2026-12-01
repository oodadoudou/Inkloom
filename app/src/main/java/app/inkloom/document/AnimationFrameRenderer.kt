package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint

internal fun Affine2D.toMatrix(): Matrix = Matrix().apply { setValues(floatArrayOf(a, c, e, b, d, f, 0f, 0f, 1f)) }

/** Renders one frame of playback: cels shown, keyframed layers moved, then framed by the camera. */
object AnimationFrameRenderer {
    /** The page at [state], [width] pixels wide (the page's proportions); the caller recycles it. */
    fun bitmap(assets: DocumentAssetService, page: InkPage, state: FrameState, width: Int, transparent: Boolean = false): Bitmap {
        val shown = AnimationClock.pageAt(page, state)
        val pageWidth = PageCropTransform.visibleWidth(shown).coerceAtLeast(1f)
        val height = (width * PageCropTransform.visibleHeight(shown) / pageWidth).toInt().coerceAtLeast(1)
        val transforms = LayerMotionEdits.transforms(shown, state.poses, width / pageWidth, width / 2f, height / 2f)
        // Without the paper the canvas's transparent parts stay transparent (CSP's Export transparency).
        val bitmap = if (transforms.isEmpty() && !transparent) assets.renderPageBitmap(shown, width)
            else assets.renderPageBitmap(shown, width, transforms, includeBackground = !transparent)
        val camera = state.camera ?: return bitmap
        return try { framed(bitmap, camera, page.pixelArt, if (transparent) android.graphics.Color.TRANSPARENT else paperColor(page)) } finally { bitmap.recycle() }
    }

    /** [source] seen through the camera, the same size; outside the page shows [paper]. */
    fun framed(source: Bitmap, camera: CameraPose, nearest: Boolean, paper: Int): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(paper)
        val matrix = CameraFraming.outputFromPage(camera, source.width.toFloat(), source.height.toFloat()).toMatrix()
        // Paint(flags) adds bitmap filtering by default since Android 9, so turn it off explicitly.
        val paint = Paint().apply { isFilterBitmap = !nearest; isAntiAlias = !nearest }
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    private fun paperColor(page: InkPage): Int = (page.background as? PageBackground.Paper)?.colorArgb?.toInt() ?: android.graphics.Color.WHITE
}
