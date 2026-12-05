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
        val shown = MovieFrames.staged(assets, AnimationClock.pageAt(page, state), state)
        val pageWidth = PageCropTransform.visibleWidth(shown).coerceAtLeast(1f)
        val height = (width * PageCropTransform.visibleHeight(shown) / pageWidth).toInt().coerceAtLeast(1)
        val moved = LayerMotionEdits.transforms(shown, state.poses, width / pageWidth, width / 2f, height / 2f)
        // In CSP the camera frames what its 2D camera folders hold; a page without one is framed whole.
        val folders = shown.layers.filter { it.cameraFolder }.map { it.id }.toSet()
        val camera = state.camera
        val masks = LayerMotionEdits.maskTransforms(shown.layers, state.poses, state.maskPoses, width / pageWidth, width / 2f, height / 2f)
        val framed = shown.layers.filter { layer -> layer.role != LayerRole.FOLDER && LayerHierarchy.ancestors(shown.layers, layer).any { it.id in folders } }
        val view = camera?.takeIf { folders.isNotEmpty() }?.let { CameraFraming.outputFromPage(it, width.toFloat(), height.toFloat()) }
        val transforms = if (view == null) moved else moved + framed.associate { layer -> layer.id to (view * (moved[layer.id] ?: Affine2D.IDENTITY)) }
        // A layer the camera frames carries its mask the same way, whatever the mask's own keys did.
        val maskTransforms = if (view == null) masks else masks + framed.filter { it.mask?.enabled == true }
            .associate { layer -> layer.id to (view * (masks[layer.id] ?: Affine2D.IDENTITY)) }
        // Without the paper the canvas's transparent parts stay transparent (CSP's Export transparency).
        val bitmap = if (transforms.isEmpty() && maskTransforms.isEmpty() && !transparent) assets.renderPageBitmap(shown, width)
            else assets.renderPageBitmap(shown, width, transforms, includeBackground = !transparent, maskTransforms = maskTransforms)
        if (camera == null || folders.isNotEmpty()) return bitmap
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
