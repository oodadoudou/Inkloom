package app.inkloom.ui

import android.net.Uri
import app.inkloom.document.AnimationNames
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.DocumentKind
import app.inkloom.document.DocumentKinds
import app.inkloom.document.InkDocument
import app.inkloom.document.MediaExport
import app.inkloom.document.MovieFrames
import app.inkloom.document.RasterTileSurfaceRef

/** CSP's File > New from video: the video's frames, at a chosen rate and range, as the cels of a new canvas. */
internal object MediaVideoImport {
    /** Longest side of the new canvas; larger videos are scaled down. */
    private const val MAX_SIDE = 1920

    /** The new document and the frame surfaces it holds, still reserved: release them once the document is saved. */
    fun document(assets: DocumentAssetService, uri: Uri, title: String, frameRate: Int, fromMs: Long, toMs: Long, names: AnimationNames,
                 onProgress: (Int, Int) -> Unit): Pair<InkDocument, List<RasterTileSurfaceRef>> {
        val path = assets.importMediaAsset(uri, "mp4")
        val info = MovieFrames.info(path)
        val times = MediaExport.frameTimes(fromMs.coerceIn(0L, info.durationMs), toMs.coerceIn(0L, info.durationMs), frameRate)
        val saved = ArrayList<RasterTileSurfaceRef>()
        try {
            var previous: IntArray? = null
            var width = 0; var height = 0
            val frames = times.mapIndexed { index, ms ->
                onProgress(index + 1, times.size)
                val bitmap = MovieFrames.decode(path, ms, MAX_SIDE)
                if (index == 0) { width = bitmap.width; height = bitmap.height }
                // Every cel has the first frame's size.
                val frame = if (bitmap.width == width && bitmap.height == height) bitmap
                    else android.graphics.Bitmap.createScaledBitmap(bitmap, width, height, true).also { bitmap.recycle() }
                try {
                    val pixels = IntArray(width * height).also { frame.getPixels(it, 0, width, 0, 0, width, height) }
                    // A frame the same as the one before lengthens its cel instead of making a new one.
                    if (previous?.contentEquals(pixels) == true) null
                    else assets.importRasterTileSurface(frame).also { saved += it; previous = pixels }
                } finally { frame.recycle() }
            }
            val document = DocumentKinds.picture(title, DocumentKind.CANVAS, width.coerceIn(DocumentKinds.sides(DocumentKind.CANVAS)),
                height.coerceIn(DocumentKinds.sides(DocumentKind.CANVAS)), 0xFFFFFFFF)
            val page = MediaExport.videoPage(width, height, frameRate, frames, names)
            return document.copy(pages = listOf(page.copy(id = document.pages.first().id, title = document.pages.first().title, dpi = document.pages.first().dpi))) to saved
        } catch (failure: Throwable) { saved.forEach(assets::releaseRasterTileReservation); throw failure }
    }
}
