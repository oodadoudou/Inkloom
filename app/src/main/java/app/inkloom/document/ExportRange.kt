package app.inkloom.document

/** CSP's Export range for a comic page: the entire page, cropped to the crop marks (the finish), or to the bleed marks. */
enum class ExportRange { PAGE, CROP_MARKS, BLEED }

object ExportRanges {
    /**
     * [options] for [cropped], [whole] cut to an export range: the size chosen for the whole page shrinks with
     * the crop, so the picture keeps its scale instead of being stretched to the whole page's size.
     */
    fun sized(options: PageRasterExportOptions, whole: InkPage, cropped: InkPage): PageRasterExportOptions {
        if (whole.crop == cropped.crop) return options
        fun scaled(size: Int?, part: Float, all: Float) = size?.let { kotlin.math.round(it * part / all.coerceAtLeast(1f)).toInt().coerceAtLeast(1) }
        return options.copy(
            width = scaled(options.width, PageCropTransform.visibleWidth(cropped), PageCropTransform.visibleWidth(whole)),
            height = scaled(options.height, PageCropTransform.visibleHeight(cropped), PageCropTransform.visibleHeight(whole)),
        )
    }

    /** [page] cropped to [range] of its comic setup; unchanged for the entire page or a file without one. */
    fun cropped(document: InkDocument?, page: InkPage, range: ExportRange): InkPage {
        if (range == ExportRange.PAGE) return page
        val setup = document?.comic ?: return page
        val index = document.pages.indexOfFirst { it.id == page.id }.takeIf { it >= 0 } ?: return page
        val frames = ComicPageLayout.frames(setup, page, ComicPageLayout.bodySlot(document, index) ?: 0)
        val rect = if (range == ExportRange.CROP_MARKS) frames.trim else frames.bleed
        val w = page.width.coerceAtLeast(1f); val h = page.height.coerceAtLeast(1f)
        val crop = PageCrop((rect.left / w).coerceIn(0f, 1f), (rect.top / h).coerceIn(0f, 1f), (rect.right / w).coerceIn(0f, 1f), (rect.bottom / h).coerceIn(0f, 1f))
        return if (crop.right - crop.left <= 0f || crop.bottom - crop.top <= 0f) page else page.copy(crop = crop)
    }
}
