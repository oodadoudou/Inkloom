package app.inkloom.document

/** CSP's Export range for a comic page: the entire page, cropped to the crop marks (the finish), or to the bleed marks. */
enum class ExportRange { PAGE, CROP_MARKS, BLEED }

object ExportRanges {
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
