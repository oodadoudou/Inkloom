package app.inkloom.document

/** Creating picture files and switching a file between notebook, canvas and pixel. */
object DocumentKinds {
    /** [dpi] is set for a size meant for one resolution: choosing it sets the resolution too. */
    data class SizePreset(val key: String, val width: Int, val height: Int, val dpi: Int? = null)

    val canvasPresets = listOf(
        SizePreset("a4", 2480, 3508, dpi = 300),
        SizePreset("square1000", 1000, 1000),
        SizePreset("square1500", 1500, 1500),
        SizePreset("square", 2048, 2048),
        SizePreset("large", 4000, 3000, dpi = 300),
        SizePreset("screen", 2560, 1600),
    )
    val pixelPresets = listOf(16, 32, 64, 128, 256).map { SizePreset("$it", it, it) }

    val canvasSides = 32..8192
    val pixelSides = 8..1024

    fun sides(kind: DocumentKind): IntRange = if (kind == DocumentKind.PIXEL) pixelSides else canvasSides

    /** Resolutions a new canvas may have, in dpi (the Resolution field). */
    val dpiRange = 72..1200

    /** The resolution a new [kind] starts with. */
    fun defaultDpi(kind: DocumentKind): Int = if (kind == DocumentKind.PIXEL) PIXEL_DPI.toInt() else CANVAS_DPI.toInt()

    /**
     * A new canvas or pixel file: one plain page of [width] × [height] on paper of [paperColorArgb],
     * at [dpi] (the kind's default when null).
     */
    fun picture(title: String, kind: DocumentKind, width: Int, height: Int, paperColorArgb: Long, dpi: Int? = null): InkDocument {
        require(kind.isPicture) { "A picture is a canvas or a pixel file" }
        val range = sides(kind)
        require(width in range && height in range) { "Size must be ${range.first}–${range.last} px a side" }
        require(PaperColorCatalog.normalize(paperColorArgb) != null) { "Paper colour must be opaque" }
        require(dpi == null || dpi in dpiRange) { "Resolution must be ${dpiRange.first}–${dpiRange.last} dpi" }
        val page = InkPage(
            title = "Page 1",
            width = width.toFloat(),
            height = height.toFloat(),
            dpi = dpi?.toFloat() ?: defaultDpi(kind).toFloat(),
            pixelArt = kind == DocumentKind.PIXEL,
            background = PageBackground.Paper(colorArgb = paperColorArgb, pattern = PaperPattern.PLAIN),
        )
        return InkDocument(title = title.trim().ifBlank { "Untitled" }, kind = kind, pages = listOf(page))
    }

    /** [document] with [layer] as the first page's bottom layer, just above its paper. */
    fun withBottomLayer(document: InkDocument, layer: InkLayer): InkDocument {
        val page = document.pages.firstOrNull() ?: return document
        val above = page.layers.indexOfLast { it.role == LayerRole.BACKGROUND } + 1
        val layers = page.layers.toMutableList().apply { add(above, layer) }
        return document.copy(pages = listOf(page.copy(layers = layers)) + document.pages.drop(1))
    }

    /** True when switching [document] to [kind] should first ask whether to split its pages. */
    fun asksToSplit(document: InkDocument, kind: DocumentKind): Boolean =
        document.kind == DocumentKind.NOTEBOOK && kind.isPicture && document.pages.size > 1

    /**
     * [document] as [kind]. With [split], each page after the first becomes its own file of that kind
     * (named by [pageTitle] from the page's 1-based number), in the same folder; the original keeps the
     * first page. Without it every page stays in the file: a picture shows its first page, and switching
     * back to a notebook brings the rest back. The first result is always the original file.
     */
    fun switch(document: InkDocument, kind: DocumentKind, split: Boolean, now: Long, pageTitle: (Int) -> String): List<InkDocument> {
        if (document.kind == kind) return listOf(document)
        val pixel = kind == DocumentKind.PIXEL
        val pages = document.pages.map { it.copy(pixelArt = pixel) }
        if (!split || !asksToSplit(document, kind)) return listOf(document.copy(kind = kind, pages = pages, updatedAt = now))
        val original = document.copy(kind = kind, pages = listOf(pages.first()), updatedAt = now)
        val rest = pages.drop(1).mapIndexed { index, page ->
            InkDocument(title = pageTitle(index + 2), folderId = document.folderId, tags = document.tags, kind = kind,
                pages = listOf(page), createdAt = now, updatedAt = now)
        }
        return listOf(original) + rest
    }

    /**
     * The whole size in pixels [page] takes in a pixel file, or null when its visible page already fits:
     * scaled down to [pixelSides]' largest side, keeping its shape, and rounded.
     */
    fun pixelSize(page: InkPage): Pair<Int, Int>? {
        val width = PageCropTransform.visibleWidth(page)
        val height = PageCropTransform.visibleHeight(page)
        fun fits(side: Float) = side == kotlin.math.floor(side) && side.toInt() in pixelSides
        if (fits(width) && fits(height)) return null
        val scale = minOf(1f, pixelSides.last / width, pixelSides.last / height)
        // Resizing keeps at least the 32 px a canvas needs.
        fun side(value: Float) = kotlin.math.round(value * scale).toInt().coerceIn(maxOf(pixelSides.first, 32), pixelSides.last)
        return side(width) to side(height)
    }

    /** The pages of [document] that switching to a pixel file resizes, with their new sizes. */
    fun pixelResizes(document: InkDocument): Map<String, Pair<Int, Int>> =
        document.pages.mapNotNull { page -> pixelSize(page)?.let { page.id to it } }.toMap()

    private const val PIXEL_DPI = 72f
    private const val CANVAS_DPI = 300f
}
