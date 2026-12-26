package app.inkloom.document

import app.inkloom.color.pixelFormat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.android.PixelTileCanvasRenderer
import app.inkloom.engine.v5.android.LayerContentProjectionCache
import app.inkloom.engine.v5.composite.PixelGroupProjectionCache
import app.inkloom.engine.v5.composite.PixelProjectionNode
import app.inkloom.engine.v5.composite.PixelLayerProjectionInput
import app.inkloom.engine.v5.composite.PixelLayerEffects
import app.inkloom.engine.v5.storage.PixelTileArchiveStore
import app.inkloom.engine.v5.storage.MaskTileArchiveCodec
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.selection.SparseAlphaMask
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.storage.RasterPatchCoverage
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.UUID

internal const val MAX_NOTEBOOK_PAGES = 20_000

class DocumentAssetService(private val context: Context) {
    private val directory = File(context.filesDir, "document-assets").apply { mkdirs() }
    private val pixelTileDirectory = File(directory, "pixel-tiles")
    // The library's own tiles may leave memory: their blobs stay while any tile needs them.
    private val pixelTileStore = PixelTileArchiveStore(pixelTileDirectory, pageable = true)
    private val assetLifecycle = DocumentAssetLifecycles.forDirectory(directory, pixelTileStore)
    private val brushAssetDirectory = File(context.filesDir, "brush-assets").apply { mkdirs() }
    @androidx.annotation.VisibleForTesting
    internal var v5RasterProjectionExportCount: Int = 0

    fun importPdf(uri: Uri, title: String, indexText: Boolean = true, onProgress: (Int, Int) -> Unit = { _, _ -> }, checkCancelled: () -> Unit = {}): InkDocument {
        val asset = copyAsset(uri, "pdf", checkCancelled)
        val descriptor = ParcelFileDescriptor.open(asset, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            val renderer = PdfRenderer(descriptor)
            try {
                val count = renderer.pageCount
                require(count in 1..MAX_NOTEBOOK_PAGES) { "PDF has $count pages; the supported limit is $MAX_NOTEBOOK_PAGES" }
                val pageIds = List(count) { UUID.randomUUID().toString() }
                val destinationPages = if (indexText) pageIds.mapIndexed { index, id ->
                    checkCancelled()
                    renderer.openPage(index).use { page -> index to PdfDestinationPage(id, page.width.toFloat(), page.height.toFloat()) }
                }.toMap() else emptyMap()
                val pages = ArrayList<InkPage>(count)
                onProgress(0, count)
                for (index in 0 until count) {
                    checkCancelled()
                    pages += renderer.openPage(index).use { page ->
                        val textBlocks = if (indexText) extractPdfText(page) else null
                        val gotoLinks = if (indexText) extractPdfGotoLinks(page, destinationPages) else null
                        InkPage(
                            id = pageIds[index], title = "Page ${index + 1}",
                            width = page.width.toFloat(), height = page.height.toFloat(), dpi = 72f,
                            background = PageBackground.Pdf(asset.absolutePath, index),
                            pdfTextBlocks = textBlocks.orEmpty(),
                            pdfTextIndexVersion = if (textBlocks != null) PDF_TEXT_INDEX_VERSION else 0,
                            pdfGotoLinks = gotoLinks.orEmpty(),
                            pdfLinkIndexVersion = if (gotoLinks != null) PDF_LINK_INDEX_VERSION else 0,
                        )
                    }
                    onProgress(index + 1, count)
                }
                checkCancelled()
                return InkDocument(title = title.substringBeforeLast('.').ifBlank { "Imported PDF" }, coverArgb = 0xFF707070, pages = pages)
            } finally { renderer.close() }
        } finally { descriptor.close() }
    }

    fun indexPdfText(document: InkDocument): InkDocument {
        if (Build.VERSION.SDK_INT < 35) return document
        val updates = mutableMapOf<String, PdfPageIndexUpdate>()
        document.pages
            .filter { it.background is PageBackground.Pdf && (it.pdfTextIndexVersion < PDF_TEXT_INDEX_VERSION || it.pdfLinkIndexVersion < PDF_LINK_INDEX_VERSION) }
            .groupBy { (it.background as PageBackground.Pdf).assetPath }
            .forEach { (assetPath, pages) ->
                val descriptor = runCatching { ParcelFileDescriptor.open(File(assetPath), ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull() ?: return@forEach
                val renderer = runCatching { PdfRenderer(descriptor) }.getOrElse { descriptor.close(); return@forEach }
                try {
                    val destinationPages = document.pages.filter { page -> (page.background as? PageBackground.Pdf)?.assetPath == assetPath }.associate { page ->
                        val rotation = page.backgroundRotationQuarterTurns.mod(4)
                        val sourceWidth = if (rotation % 2 == 0) page.width else page.height
                        val sourceHeight = if (rotation % 2 == 0) page.height else page.width
                        (page.background as PageBackground.Pdf).pageIndex to PdfDestinationPage(page.id, sourceWidth, sourceHeight, rotation)
                    }
                    pages.forEach pageLoop@{ inkPage ->
                        val pageIndex = (inkPage.background as PageBackground.Pdf).pageIndex
                        if (pageIndex !in 0 until renderer.pageCount) return@pageLoop
                        val indexed = runCatching {
                            renderer.openPage(pageIndex).use { pdfPage ->
                                PdfPageIndexUpdate(
                                    textBlocks = extractPdfText(pdfPage) ?: return@use null,
                                    gotoLinks = extractPdfGotoLinks(pdfPage, destinationPages) ?: return@use null,
                                )
                            }
                        }.getOrNull() ?: return@pageLoop
                        val textBlocks = indexed.textBlocks
                        val gotoLinks = indexed.gotoLinks
                        val rotatedBlocks = textBlocks.map { block ->
                            block.copy(bounds = block.bounds.map { sourceBounds ->
                                generateSequence(sourceBounds, PageGeometry::rotateTextBoundsClockwise)
                                    .drop(inkPage.backgroundRotationQuarterTurns.mod(4))
                                    .first()
                            })
                        }
                        val rotatedLinks = gotoLinks.map { link -> link.copy(bounds = link.bounds.map { sourceBounds ->
                            generateSequence(sourceBounds, PageGeometry::rotateTextBoundsClockwise)
                                .drop(inkPage.backgroundRotationQuarterTurns.mod(4))
                                .first()
                        }) }
                        updates[inkPage.id] = PdfPageIndexUpdate(rotatedBlocks, rotatedLinks)
                    }
                } finally {
                    renderer.close()
                    descriptor.close()
                }
            }
        if (updates.isEmpty()) return document
        return document.copy(
            pages = document.pages.map { page ->
                updates[page.id]?.let { update -> page.copy(pdfTextBlocks = update.textBlocks, pdfTextIndexVersion = PDF_TEXT_INDEX_VERSION, pdfGotoLinks = update.gotoLinks, pdfLinkIndexVersion = PDF_LINK_INDEX_VERSION) } ?: page
            },
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun importImage(uri: Uri, title: String): InkDocument {
        val asset = copyImageAsset(uri, title.substringAfterLast('.', "image"))
        val (width, height) = ImagePaperRenderer.dimensions(asset)
        return InkDocument(title = title.substringBeforeLast('.').ifBlank { "Imported Image" }, pages = listOf(InkPage(width = width.toFloat(), height = height.toFloat(), background = PageBackground.Image(asset.absolutePath))))
    }

    /** Prepares new full pages for an existing notebook without publishing a partial import. */
    fun importAdditionalPages(
        uri: Uri,
        displayName: String,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        checkCancelled: () -> Unit = {},
    ): List<InkPage> {
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val name = displayName.trim().take(120).ifBlank { "Imported file" }
        val source = when {
            mime == "application/pdf" || name.endsWith(".pdf", ignoreCase = true) ->
                importPdf(uri, name, indexText = true, onProgress = onProgress, checkCancelled = checkCancelled)
            mime == "image/vnd.clip" || name.substringAfterLast('.').lowercase() in setOf("psd", "psb", "ora", "tif", "tiff", "zip", "clip") -> importArtwork(uri, name).also { onProgress(1, 1) }
            mime.startsWith("image/") || name.substringAfterLast('.', "").lowercase() in setOf("png", "jpg", "jpeg", "webp", "heic", "heif", "bmp", "gif") -> {
                checkCancelled()
                importImage(uri, name).also { onProgress(1, 1) }
            }
            name.substringAfterLast('.').lowercase() in setOf("txt", "md", "markdown") || mime == "text/plain" || mime == "text/markdown" -> {
                val pages = context.contentResolver.openInputStream(uri)?.use { TextPageImporter.read(it, name) } ?: error("Unreadable text file")
                InkDocument(title = name, pages = pages).also { onProgress(pages.size, pages.size) }
            }
            else -> throw IllegalArgumentException("Unsupported file: $name. Import PDF, artwork, images or UTF-8 text/Markdown.")
        }
        checkCancelled()
        val base = name.substringBeforeLast('.').ifBlank { name }
        return source.pages.mapIndexed { index, page ->
            page.copy(title = if (source.pages.size == 1) base else "$base · ${index + 1}")
        }
    }

    fun prepareImagePaper(uri: Uri, name: String): ImagePaperDraft {
        val asset = copyImageAsset(uri, "paper")
        val release = retainHistoryAssets(listOf(asset.absolutePath))
        try {
            val (width, height) = ImagePaperRenderer.dimensions(asset)
            return ImagePaperDraft(PageTemplate(name = name.trim().take(80).ifBlank { "Image paper" },
                width = width.toFloat(), height = height.toFloat(), background = PageBackground.Image(asset.absolutePath)), release)
        } catch (failure: Throwable) { release(); throw failure }
    }

    /** Copies the selected file into private app storage and exposes every PDF page as a reusable template. */
    fun importPageTemplates(uri: Uri, displayName: String): List<PageTemplate> {
        val isPdf = context.contentResolver.getType(uri) == "application/pdf" || displayName.endsWith(".pdf", ignoreCase = true)
        val source = if (isPdf) importPdf(uri, displayName, indexText = false) else importImage(uri, displayName)
        val baseName = displayName.substringBeforeLast('.').trim().ifBlank { "Imported template" }
        return source.pages.mapIndexed { index, page ->
            PageTemplate(
                name = if (source.pages.size == 1) baseName else "$baseName · ${index + 1}",
                width = page.width,
                height = page.height,
                background = page.background,
            )
        }
    }

    fun importPageImage(uri: Uri): PageElement.Image {
        val asset = copyImageAsset(uri, "image")
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(asset.absolutePath, options)
        require(options.outWidth > 0 && options.outHeight > 0) { "Selected image could not be decoded" }
        val width = options.outWidth.toFloat().coerceAtMost(720f).coerceAtLeast(120f)
        val height = (width * options.outHeight / options.outWidth.toFloat()).coerceAtMost(900f).coerceAtLeast(90f)
        return PageElement.Image(x = .18f, y = .2f, width = width, height = height, assetPath = asset.absolutePath)
    }

    /** Persists authoritative V5 sparse fill alpha without materializing a page-sized bitmap. */
    fun saveFillMask(mask: MaskTileSurfaceSnapshot): String =
        assetLifecycle.saveBytes(MaskTileArchiveCodec.encode(mask), "fill-mask.v5")

    fun saveMaskTileSurface(mask: MaskTileSurfaceSnapshot): MaskTileSurfaceRef {
        val path = assetLifecycle.saveBytes(MaskTileArchiveCodec.encode(mask), "layer-mask.v5")
        return MaskTileSurfaceRef(
            assetPath = path,
            surfaceId = mask.surfaceId,
            logicalWidth = mask.logicalWidth,
            logicalHeight = mask.logicalHeight,
            tileSize = mask.tileSize,
            revision = mask.revision,
            defaultAlpha = mask.defaultAlpha,
            tileCount = mask.tileCount,
        )
    }

    fun loadMaskTileSurface(reference: MaskTileSurfaceRef): MaskTileSurface {
        val surface = requireNotNull(loadSparseFillMask(reference.assetPath)) { "Layer mask asset is unavailable" }
        val snapshot = surface.snapshot()
        require(snapshot.surfaceId == reference.surfaceId &&
            snapshot.logicalWidth == reference.logicalWidth &&
            snapshot.logicalHeight == reference.logicalHeight &&
            snapshot.tileSize == reference.tileSize &&
            snapshot.defaultAlpha == reference.defaultAlpha &&
            snapshot.tileCount == reference.tileCount
        ) { "Layer mask asset does not match its document reference" }
        return surface
    }

    /** Atomically publishes an immutable sparse surface generation and reserves it until committed. */
    fun saveRasterTileSurface(
        surface: PixelTileSurface,
        previousReference: RasterTileSurfaceRef? = null,
    ): RasterTileSurfaceRef = assetLifecycle.saveRasterTileSurface(surface, previousReference)

    /** See [DocumentAssetLifecycle.reserveRasterTileSurface]; release with [releaseRasterTileReservation]. */
    fun reserveRasterTileSurface(reference: RasterTileSurfaceRef): RasterTileSurfaceRef =
        assetLifecycle.reserveRasterTileSurface(reference)

    /** Imports an external bitmap into the native V5 sparse tile format. */
    fun importRasterTileSurface(bitmap: Bitmap): RasterTileSurfaceRef {
        val surface = PixelTileBitmapAdapter.import(bitmap)
        return saveRasterTileSurface(surface)
    }

    /** Reopens and validates the exact immutable surface generation referenced by a document. */
    fun loadRasterTileSurface(
        reference: RasterTileSurfaceRef,
        skip: (app.inkloom.engine.v5.surface.PixelTileKey) -> Boolean = { false },
    ): PixelTileSurface = pixelTileStore.load(manifestOf(reference), skip)

    /** [reference]'s file, checked to be the surface the document means. */
    private fun manifestOf(reference: RasterTileSurfaceRef): File {
        val manifest = File(reference.manifestAssetPath)
        val metadata = pixelTileStore.inspect(manifest)
        require(metadata.surfaceId == reference.surfaceId &&
            metadata.logicalWidth == reference.logicalWidth &&
            metadata.logicalHeight == reference.logicalHeight &&
            metadata.tileSize == reference.tileSize &&
            metadata.revision == reference.revision &&
            metadata.pixelFormat.manifestId == reference.pixelFormat
        ) { "Raster tile manifest does not match its document reference" }
        return manifest
    }

    internal fun referencedRasterTileFiles(reference: RasterTileSurfaceRef): List<File> {
        loadRasterTileSurface(reference)
        return pixelTileStore.referencedFiles(File(reference.manifestAssetPath))
    }

    fun retainHistoryAssets(paths: List<String>): () -> Unit = assetLifecycle.retainHistoryAssets(paths)

    internal fun saveMigratedFillImage(bytes: ByteArray): String = assetLifecycle.saveBytes(bytes, "png")

    /** Keeps a colour scratch pad's pixels as a reserved asset; release the reservation once a document refers to it. */
    fun saveColorScratch(bytes: ByteArray): String = assetLifecycle.saveBytes(bytes, "scratch")

    fun releaseAssetReservation(path: String?) = assetLifecycle.releaseAssetReservation(path)

    fun releaseRasterTileReservation(reference: RasterTileSurfaceRef?) =
        assetLifecycle.releaseRasterTileReservation(reference)

    fun loadSparseFillMask(maskAssetPath: String): MaskTileSurface? = runCatching {
        val bytes = File(maskAssetPath).readBytes()
        if (MaskTileArchiveCodec.isSparseMask(bytes)) MaskTileArchiveCodec.decode(bytes) else null
    }.getOrNull()

    /** Draws one authoritative V5 sparse alpha mask. */
    fun drawFillMask(canvas: Canvas, maskAssetPath: String, destination: RectF, paint: Paint): Boolean {
        loadSparseFillMask(maskAssetPath)?.let { surface ->
            val mask = SparseAlphaMask.fromSurface(surface) ?: return false
            mask.draw(canvas, destination, paint)
            return true
        }
        return false
    }

    /** Removes only private document assets that are no longer referenced by a document or template. */
    fun garbageCollectUnreferencedAssets(
        documents: List<InkDocument>,
        pageTemplates: PageTemplateLibrary = PageTemplateLibrary(),
    ): Int = assetLifecycle.garbageCollect(documents, pageTemplates)

    fun importCoverImage(uri: Uri, crop: PageCrop? = null): String {
        val extension = context.contentResolver.getType(uri)?.substringAfterLast('/')?.take(8).orEmpty().ifBlank { "image" }
        val asset = copyAsset(uri, extension)
        try { CoverImageDecoder.decode(asset, 64).recycle() }
        catch (failure: Exception) {
            // copyAsset is content-addressed; an existing notebook may own the same file.
            // The normal reference-aware collector will remove it only if it is unused.
            throw IllegalArgumentException("Selected cover could not be decoded", failure)
        }
        if (crop == null) return asset.absolutePath
        require(crop.left >= 0f && crop.top >= 0f && crop.right <= 1f && crop.bottom <= 1f &&
            crop.right > crop.left && crop.bottom > crop.top) { "Invalid cover crop" }
        val source = CoverImageDecoder.decode(asset, 2048)
        try {
            val left = (crop.left * source.width).toInt().coerceIn(0, source.width - 1)
            val top = (crop.top * source.height).toInt().coerceIn(0, source.height - 1)
            val right = (crop.right * source.width).toInt().coerceIn(left + 1, source.width)
            val bottom = (crop.bottom * source.height).toInt().coerceIn(top + 1, source.height)
            val cropped = Bitmap.createBitmap(source, left, top, right - left, bottom - top)
            try {
                val temporary = File(directory, ".${UUID.randomUUID()}.tmp")
                try {
                    temporary.outputStream().use { check(cropped.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    val target = File(directory, "${UUID.randomUUID()}.png")
                    check(temporary.renameTo(target)) { "Could not save cropped cover" }
                    return target.absolutePath
                } finally { temporary.delete() }
            } finally { if (cropped !== source) cropped.recycle() }
        } finally { source.recycle() }
    }

    fun renderBackground(background: PageBackground, targetWidth: Int, rotationQuarterTurns: Int = 0, crop: PageCrop = PageCrop()): Bitmap? {
        val sourceBitmap = when (background) {
        is PageBackground.Paper -> null
        is PageBackground.Image -> ImagePaperRenderer.render(background, targetWidth)
        is PageBackground.Pdf -> {
            // PdfRenderer owns the descriptor once built; a bad file, page index or size must leak neither.
            val descriptor = ParcelFileDescriptor.open(File(background.assetPath), ParcelFileDescriptor.MODE_READ_ONLY)
            val pdf = try { PdfRenderer(descriptor) } catch (failure: Exception) { descriptor.close(); throw failure }
            pdf.use { renderer ->
                renderer.openPage(background.pageIndex).use { page ->
                    val height = (page.height * targetWidth.toFloat() / page.width).toInt().coerceAtLeast(1)
                    Bitmap.createBitmap(targetWidth, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
        }
        return cropBackground(rotateQuarterTurns(sourceBitmap, rotationQuarterTurns), crop, targetWidth)
    }

    fun exportPdf(document: InkDocument, uri: Uri, options: PdfExportOptions = PdfExportOptions()) {
        context.contentResolver.openOutputStream(uri)?.use { exportPdf(document, it, options) } ?: error("Could not open export destination")
    }

    /** Every page as a print raster at [PdfExportOptions.dpi], one page in memory at a time. */
    fun exportPdf(document: InkDocument, output: OutputStream, options: PdfExportOptions = PdfExportOptions()) {
        val pdf = PrintPdfWriter(output)
        // Comic page numbers, story information and marks go on the exported copy only, as the options ask.
        // Movie layers show the frame the canvas shows, as in the image exports.
        PageOutput.pages(document, options.output, options.marks).map { MovieFrames.shown(this, it) }.forEachIndexed { index, page ->
            val size = PrintResolution.of(PageCropTransform.visibleWidth(page), PageCropTransform.visibleHeight(page), page.dpi, options.dpi, page.pixelArt)
            try {
                // Auto detect follows each page's layers; CMYK is not a PDF choice.
                val mode = when (options.colorMode) { ExportColorMode.AUTO -> ExportColorMode.auto(page); ExportColorMode.CMYK -> ExportColorMode.COLOR; else -> options.colorMode }
                val colors = app.inkloom.color.OutputProfiles.withDefaults(page.colorManagement)
                app.inkloom.color.IccColorPipeline(colors).use { pipeline ->
                    withPageLinearRows(page, size.width, size.height, true) { row ->
                        val converted = FloatArray(size.width * 4)
                        val dpi = size.width * 72f / size.widthPoints
                        pdf.page(size.widthPoints, size.heightPoints, size.width, size.height, searchableText(page),
                            ExportChannels.of(mode, opaque = true), options.compression.jpegQuality,
                            app.inkloom.color.OutputProfiles.rgb(colors)) { y, pixels ->
                            pipeline.convert(row(y), converted)
                            for (x in pixels.indices) {
                                fun b(i: Int) = (converted[x * 4 + i].coerceIn(0f, 1f) * 255 + .5f).toInt()
                                pixels[x] = (b(3) shl 24) or (b(0) shl 16) or (b(1) shl 8) or b(2)
                            }
                            ExportColorConversion.applyTo(pixels, y, mode, options.monochrome, dpi)
                        }
                    }
                }
            } catch (failure: OutOfMemoryError) {
                throw IllegalStateException("Not enough memory for page ${index + 1} at ${options.dpi} dpi; choose a lower resolution", failure)
            }
        }
        pdf.finish(options.layout, document.comic?.binding == ComicBinding.RIGHT)
    }

    /** The page's indexed text over its visible area, for the PDF's invisible text layer. */
    private fun searchableText(page: InkPage): List<PrintPdfWriter.TextRun> {
        val validRecognized = page.recognizedTextBlocks.filter { block ->
            when (block.source) {
                RecognizedTextSource.HANDWRITING -> page.handwritingIndexFingerprint == HandwritingIndex.fingerprint(page)
                RecognizedTextSource.IMAGE_OCR -> page.imageOcrFingerprint == ImageOcrIndex.fingerprint(page)
            }
        }.map { it.text to it.bounds }
        val indexedPdf = page.pdfTextBlocks.flatMap { block -> block.bounds.map { block.text to it } }
        return (validRecognized + indexedPdf).mapNotNull { (rawText, sourceBounds) ->
            val bounds = PageCropTransform.project(sourceBounds, page.crop) ?: return@mapNotNull null
            val text = rawText.replace('\u0000', ' ').replace(Regex("\\s+"), " ").trim().take(MAX_PDF_TEXT_CHARACTERS_PER_PAGE)
            if (text.isEmpty()) null else PrintPdfWriter.TextRun(text, bounds.left, bounds.top, bounds.right, bounds.bottom)
        }
    }

    fun renderBackgroundForOcr(page: InkPage): Bitmap {
        val aspect = PageCropTransform.visibleHeight(page) / PageCropTransform.visibleWidth(page)
        val width = minOf(2048, kotlin.math.sqrt(8_388_608.0 / aspect).toInt(), (8192 / aspect).toInt()).coerceAtLeast(1)
        val height = (width * aspect).toInt().coerceIn(1,8192)
        val bitmap = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        try { PageBackgroundStripRenderer(page,width,height).use { it.draw(bitmap,0) }; return bitmap }
        catch(failure:Throwable) { bitmap.recycle(); throw failure }
    }

    fun renderManagedBackground(page:InkPage,width:Int):Bitmap? {
        val bg=page.background
        if(bg is PageBackground.Paper && page.colorManagement.assignedProfile==null && !page.colorManagement.softProof)return null
        val height=(width*PageCropTransform.visibleHeight(page)/PageCropTransform.visibleWidth(page)).toInt().coerceAtLeast(1)
        val size=if(width.toLong()*height>16_777_216L) (width*kotlin.math.sqrt(16_777_216.0/(width.toLong()*height))).toInt().coerceAtLeast(1) else width
        val h=(size.toLong()*height/width).toInt().coerceAtLeast(1)
        val bitmap=app.inkloom.color.ColorBitmap.create(size,h,page.colorManagement.highPrecision)
        try {
            PageBackgroundStripRenderer(page.copy(crop=page.backgroundSourceCrop ?: page.crop,backgroundFrame=null),size,h).use { renderer ->
                for(y in 0 until h step 128) {
                    val strip=app.inkloom.color.ColorBitmap.create(size,minOf(128,h-y),page.colorManagement.highPrecision)
                    try {renderer.draw(strip,y);Canvas(bitmap).drawBitmap(strip,0f,y.toFloat(),null)} finally {strip.recycle()}
                }
            }
            // Return canonical pixels. The live view proofs the composed paper and ink together.
            return bitmap
        } catch(failure:Throwable){bitmap.recycle();throw failure}
    }

    fun exportPageRaster(page: InkPage, uri: Uri, options: PageRasterExportOptions) {
        // An infinite page exports what is drawn on it, not the room it grew around the work.
        val shown = if (page.infinite && page.crop == PageCrop()) InfiniteCanvas.forOutput(page, contentBounds(page, exact = true)) else page
        RasterFormatService(context, this).export(shown, uri, ExportRanges.sized(options, page, shown))
    }

    /**
     * Where [page]'s visible layers hold pixels, in page pixels: exactly when [exact], otherwise
     * to the tile, read from the tile lists without decoding pixels. Null when nothing is drawn.
     */
    fun contentBounds(page: InkPage, exact: Boolean): app.inkloom.engine.v5.surface.PixelRect? {
        var bounds: app.inkloom.engine.v5.surface.PixelRect? = null
        fun add(rect: app.inkloom.engine.v5.surface.PixelRect?) { if (rect != null) bounds = bounds?.union(rect) ?: rect }
        page.layers.filter { it.visible }.mapNotNull { it.rasterTileSurface }.forEach { reference ->
            val sx = page.width / reference.logicalWidth.coerceAtLeast(1); val sy = page.height / reference.logicalHeight.coerceAtLeast(1)
            fun toPage(r: app.inkloom.engine.v5.surface.PixelRect) = app.inkloom.engine.v5.surface.PixelRect(
                kotlin.math.floor(r.left * sx).toInt(), kotlin.math.floor(r.top * sy).toInt(),
                kotlin.math.ceil(r.right * sx).toInt(), kotlin.math.ceil(r.bottom * sy).toInt())
            val rect = if (exact) app.inkloom.engine.v5.tools.selectionContentBounds(loadRasterTileSurface(reference).snapshot())
            else {
                val keys = mutableListOf<app.inkloom.engine.v5.surface.PixelTileKey>()
                loadRasterTileSurface(reference) { key -> keys += key; true }
                InfiniteCanvas.tileBounds(keys, reference.tileSize, reference.logicalWidth, reference.logicalHeight)
            }
            add(rect?.let(::toPage))
        }
        // Text, images and other objects are part of the work too.
        add(InfiniteCanvas.elementBounds(page))
        return bounds?.let { InfiniteCanvas.clipped(it, page.width.toInt(), page.height.toInt()) }
    }

    /**
     * The part of [page] a preview shows: on an infinite page the work with [margin] page pixels
     * round it, so thumbnails and the navigator show the drawing, not the empty room; else null (the whole page).
     */
    fun previewArea(page: InkPage, margin: Int = 0): app.inkloom.engine.v5.surface.PixelRect? =
        if (!page.infinite) null else contentBounds(page, exact = false)?.let { InfiniteCanvas.padded(it, margin, page.width.toInt(), page.height.toInt()) }

    /** [renderPageBitmap] of what a preview shows ([previewArea]): an infinite page's drawing, any other page whole. */
    fun renderPreviewBitmap(page: InkPage, width: Int, margin: Int = 0): Bitmap =
        renderPagePreview(InfiniteCanvas.forOutput(page, previewArea(page, margin)), width)

    /** Every page of [document] as flat images in one zip at [uri], named by page number. */
    fun exportPages(document: InkDocument, uri: Uri, options: PageRasterExportOptions) {
        context.contentResolver.openOutputStream(uri)?.use { output ->
            PageBatchExport(context.cacheDir) { page, file, pageOptions -> exportPageRaster(page, Uri.fromFile(file), pageOptions) }
                .write(document, output, options)
        } ?: error("Could not open export destination")
    }
    /** [document] as a fixed-layout EPUB at [uri], one page image rendered at a time. */
    fun exportEpub(document: InkDocument, uri: Uri, options: EpubExportOptions, coverTitle: String) {
        context.contentResolver.openOutputStream(uri)?.use { output ->
            EpubExport(context.cacheDir) { page, file, pageOptions -> exportPageRaster(page, Uri.fromFile(file), pageOptions) }
                .write(document, output, options, coverTitle)
        } ?: error("Could not open export destination")
    }
    /** One PNG per layer comp of [page], in one zip at [uri]. */
    fun exportLayerComps(page: InkPage, uri: Uri) {
        context.contentResolver.openOutputStream(uri)?.use { output ->
            LayerCompExport(context.cacheDir) { comp, file, options -> exportPageRaster(comp, Uri.fromFile(file), options) }.write(page, output)
        } ?: error("Could not open export destination")
    }
    fun importArtwork(uri: Uri, name: String, onWarning: (ImportWarning) -> Unit = {}, checkCancelled: () -> Unit = {}): InkDocument =
        RasterFormatService(context, this).import(uri, name, onWarning, checkCancelled)

    fun exportPagePng(page: InkPage, uri: Uri, options: PageRasterExportOptions = PageRasterExportOptions()) {
        val width=options.width ?: PagePngExportSize.from(page).width
        val height=options.height ?: PagePngExportSize.from(page).height
        val colors=app.inkloom.color.OutputProfiles.withDefaults(page.colorManagement)
        val profile=app.inkloom.color.OutputProfiles.rgb(colors)?.takeIf { options.embedProfile }
        app.inkloom.color.IccColorPipeline(colors).use { pipeline ->
            context.contentResolver.openOutputStream(uri)?.use { output ->
                withPageLinearRows(page,width,height,options.includeBackground) { row ->
                    val converted=FloatArray(width*4)
                    // Halftone dots sit on output pixels, at the page's dpi scaled to the export width.
                    val dpi=page.dpi*width/PageCropTransform.visibleWidth(page).coerceAtLeast(1f)
                    StreamingPng.write(output,width,height,page.dpi,profile,ExportChannels.of(options.colorMode,options.includeBackground)) { y,pixels ->
                        pipeline.convert(row(y),converted)
                        for(x in pixels.indices) {
                            fun b(i:Int)=(converted[x*4+i].coerceIn(0f,1f)*255+.5f).toInt()
                            pixels[x]=(b(3) shl 24) or (b(0) shl 16) or (b(1) shl 8) or b(2)
                        }
                        ExportColorConversion.applyTo(pixels,y,options.colorMode,options.monochrome,dpi)
                    }
                }
            } ?: error("Could not open image destination")
        }
    }

    internal fun <T> withPageLinearRows(page: InkPage,width:Int,height:Int,background:Boolean,block: ((Int)->FloatArray)->T):T {
        require(width in 1..8192 && height in 1..8192)
        // Pixel art composites at its own size and is enlarged as hard square pixels.
        val native=if(page.pixelArt) PagePngExportSize.from(page) else null
        val projection=if(native!=null) renderPageCompositeSurface(page,native.width,native.height) else renderPageCompositeSurface(page,width,height)
        val bg=if(background) PageBackgroundStripRenderer(page,width,height) else null
        var strip:Bitmap?=null; var top=-1; var buffer:java.nio.ByteBuffer?=null
        PixelTileCanvasRenderer().apply { nearestNeighbor=page.pixelArt }.use { renderer ->
            try { return block { y ->
                require(y in 0 until height)
                if(strip==null || y<top || y>=top+requireNotNull(strip).height) {
                    strip?.recycle();top=y;strip=app.inkloom.color.ColorBitmap.create(width,minOf(128,height-y),true)
                    bg?.draw(requireNotNull(strip),y)
                    val canvas=Canvas(requireNotNull(strip));canvas.translate(0f,-y.toFloat())
                    renderer.draw(canvas,projection,RectF(0f,0f,width.toFloat(),height.toFloat()))
                    buffer=java.nio.ByteBuffer.allocate(requireNotNull(strip).byteCount).order(java.nio.ByteOrder.nativeOrder())
                    requireNotNull(strip).copyPixelsToBuffer(requireNotNull(buffer))
                }
                val bitmap=requireNotNull(strip)
                // Read a single native F16 row without quantizing through Bitmap.getPixels().
                val bytes=requireNotNull(buffer)
                val values=FloatArray(width*4); val offset=(y-top)*bitmap.rowBytes
                for(x in 0 until width) {
                    val c=app.inkloom.engine.v5.surface.PackedRgbaF16.straight(bytes.getLong(offset+x*8))
                    values[x*4]=c.red;values[x*4+1]=c.green;values[x*4+2]=c.blue;values[x*4+3]=c.alpha
                }; values
            } } finally { strip?.recycle();bg?.close() }
        }
    }

    fun importColorProfile(uri: Uri, rgbOnly: Boolean): String {
        val asset=copyAsset(uri,"icc")
        try {
            val bytes=app.inkloom.color.IccColorPipeline.profile(asset.path)
            val kind=app.inkloom.color.NativeColorManagement.profileKind(bytes)
            require(kind==1 || (!rgbOnly && kind==2)) { "Select a valid ${if(rgbOnly) "RGB" else "RGB or CMYK"} ICC profile" }
            return asset.path
        } finally { releaseAssetReservation(asset.path) }
    }

    internal fun prepareFilteredVisibleCopy(page:InkPage,effect:app.inkloom.engine.v5.tools.RasterImageFilter.Effect,
        selection:app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot?,cancelled:()->Boolean):PreparedPageGeometry {
        val filtered=filteredVisibleCopySurface(page,effect,selection,cancelled)
        val ref=saveRasterTileSurface(filtered)
        return PreparedPageGeometry(PageGeometryEdit(page,page.copy(layers=page.layers+InkLayer(name="Filtered visible copy",rasterTileSurface=ref)))) { releaseRasterTileReservation(ref) }
    }

    /** Filter in document pixels first, then reduce presentation size; native effect strength is unchanged. */
    internal fun renderFilteredVisibleCopyPreview(page:InkPage,effect:app.inkloom.engine.v5.tools.RasterImageFilter.Effect,
        selection:app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot?,maxSide:Int=1024,cancelled:()->Boolean):Bitmap {
        require(maxSide in 1..2048)
        val native=filteredVisibleCopySurface(page,effect,selection,cancelled).snapshot()
        val scale=minOf(1f,maxSide.toFloat()/maxOf(native.logicalWidth,native.logicalHeight))
        val width=(native.logicalWidth*scale).toInt().coerceAtLeast(1)
        val height=(native.logicalHeight*scale).toInt().coerceAtLeast(1)
        val preview=if(scale==1f) native else app.inkloom.engine.v5.tools.PixelSurfaceResampling.resample(native,
            width,height,width.toFloat()/native.logicalWidth,height.toFloat()/native.logicalHeight).snapshot()
        if(cancelled())throw java.util.concurrent.CancellationException()
        return PixelTileBitmapAdapter.render(preview)
    }

    private fun filteredVisibleCopySurface(page:InkPage,effect:app.inkloom.engine.v5.tools.RasterImageFilter.Effect,
        selection:app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot?,cancelled:()->Boolean):PixelTileSurface {
        if(cancelled())throw java.util.concurrent.CancellationException()
        val size=PagePngExportSize.from(page)
        val source=renderPageCompositeSurface(page,size.width,size.height)
        val filtered=app.inkloom.engine.v5.tools.RasterImageFilter.apply(source,effect,selection,cancelled)
        if(cancelled())throw java.util.concurrent.CancellationException()
        return filtered
    }

    fun prepareColorManagement(page: InkPage, settings: app.inkloom.color.PageColorManagement): PreparedPageGeometry {
        app.inkloom.color.IccColorPipeline(settings).close()
        if(settings.softProof) { require(settings.proofProfile!=null) { "Select a proof profile" }; app.inkloom.color.IccColorPipeline(settings,true).close() }
        val reservations=mutableListOf<RasterTileSurfaceRef>()
        val history=retainHistoryAssets(page.colorManagement.assetPaths()+settings.assetPaths())
        fun close() { history(); reservations.forEach(::releaseRasterTileReservation) }
        try {
            val after=page.copy(colorManagement=settings)
            val layers=page.layers.map { layer -> layer.rasterTileSurface?.let { ref ->
                reservations+=saveRasterTileSurface(loadRasterTileSurface(ref),ref)
                val surface=loadRasterTileSurface(ref)
                if(surface.pixelFormat!=after.pixelFormat()) layer.copy(rasterTileSurface=saveRasterTileSurface(
                    app.inkloom.engine.v5.tools.PixelSurfaceResampling.convert(surface.snapshot(),after.pixelFormat())).also(reservations::add)) else layer
            } ?: layer }
            return PreparedPageGeometry(PageGeometryEdit(page,after.copy(layers=layers)),::close)
        } catch(failure:Throwable) { close(); throw failure }
    }

    fun prepareCanvasSize(page: InkPage, request: CanvasSizeRequest, enlarger: RasterEnlarger? = null,
                          /** Extra pixels for a layer of the new page (by layer id), written before it is saved. */
                          rasterPatch: ((String, app.inkloom.engine.v5.surface.PixelTileSurface) -> Unit)? = null): PreparedPageGeometry {
        val (width, height) = request.pixels()
        fun InkPage.withPaper(): InkPage = request.paperColorArgb?.let { color ->
            (background as? PageBackground.Paper)?.let { copy(background = it.copy(colorArgb = color)) } } ?: this
        if (page.crop == PageCrop() && width.toFloat() == page.width && height.toFloat() == page.height) {
            return PreparedPageGeometry(PageGeometryEdit(page, page.copy(dpi = request.dpi).withPaper())) {}
        }
        val visible = PageCropTransform.project(page)
        val sx = if (request.mode == CanvasResizeMode.RESAMPLE) width / visible.width else 1f
        val sy = if (request.mode == CanvasResizeMode.RESAMPLE) height / visible.height else 1f
        val offset = if (request.mode == CanvasResizeMode.CANVAS) request.offset
            ?: CanvasSizing.anchorOffset(request.anchor, visible.width, visible.height, width.toFloat(), height.toFloat()) else 0f to 0f
        val rasterReservations = mutableListOf<RasterTileSurfaceRef>()
        val maskReservations = mutableListOf<String>()
        var releaseHistory: () -> Unit = {}
        fun close() { releaseHistory(); rasterReservations.forEach(::releaseRasterTileReservation); maskReservations.forEach(::releaseAssetReservation) }
        try {
            page.layers.mapNotNull { it.rasterTileSurface }.forEach { reference ->
                rasterReservations += saveRasterTileSurface(loadRasterTileSurface(reference), reference)
            }
            fun resizedMask(reference: MaskTileSurfaceRef, saved: SavedSelection? = null): MaskTileSurfaceRef {
                val original = loadMaskTileSurface(reference).snapshot()
                val source = if (saved == null) original else SavedSelectionGeometry.projected(original, saved.rotationQuarterTurns, saved.crop, page.crop, visible.width.toInt(), visible.height.toInt())
                val mask = MaskTileSurface(width, height, initialDefaultAlpha = source.defaultAlpha)
                val mx = (if (saved == null) page.width else visible.width) / source.logicalWidth * sx
                val my = (if (saved == null) page.height else visible.height) / source.logicalHeight * sy
                val dx = offset.first - (if (saved == null) page.crop.left * page.width * sx else 0f)
                val dy = offset.second - (if (saved == null) page.crop.top * page.height * sy else 0f)
                val keys = linkedSetOf<app.inkloom.engine.v5.surface.PixelTileKey>()
                source.tileInfo.forEach { info ->
                    val l = kotlin.math.floor(info.key.column * source.tileSize * mx + dx - 1).toInt().coerceIn(0, width)
                    val t = kotlin.math.floor(info.key.row * source.tileSize * my + dy - 1).toInt().coerceIn(0, height)
                    val r = kotlin.math.ceil((info.key.column + 1) * source.tileSize * mx + dx + 1).toInt().coerceIn(0, width)
                    val b = kotlin.math.ceil((info.key.row + 1) * source.tileSize * my + dy + 1).toInt().coerceIn(0, height)
                    if (r > l && b > t) for (y in t / mask.tileSize..(b - 1) / mask.tileSize)
                        for (x in l / mask.tileSize..(r - 1) / mask.tileSize) keys += app.inkloom.engine.v5.surface.PixelTileKey(x, y)
                }
                mask.beginWrite("resize mask").use { write ->
                    keys.forEach { key ->
                        val tw = minOf(mask.tileSize, width - key.column * mask.tileSize)
                        val th = minOf(mask.tileSize, height - key.row * mask.tileSize)
                        write.editTile(key, PixelRect(0, 0, tw, th)) { pixels, stride ->
                            for (y in 0 until th) for (x in 0 until tw) {
                                val ox = kotlin.math.floor((key.column * mask.tileSize + x + .5f - dx) / mx).toInt()
                                val oy = kotlin.math.floor((key.row * mask.tileSize + y + .5f - dy) / my).toInt()
                                pixels[y * stride + x] = (if (ox in 0 until source.logicalWidth && oy in 0 until source.logicalHeight)
                                    source.alphaAt(ox, oy) else source.defaultAlpha).toByte()
                            }
                        }
                    }
                    write.commit().close()
                }
                return saveMaskTileSurface(mask.snapshot()).also { maskReservations += it.assetPath }
            }
            val layers = visible.layers.map { layer ->
                val raster = layer.rasterTileSurface?.let {
                    val original = renderRasterLayerSurface(page, layer.id, visible.width.toInt().coerceAtLeast(1))
                    val enlarge = enlarger?.takeIf { request.mode == CanvasResizeMode.RESAMPLE && request.superResolution && sx > 1.01f && sy > 1.01f &&
                        original.logicalWidth < width && original.logicalHeight < height }
                    val resized = enlarge?.enlarge(original.snapshot(), width, height) { false }
                        ?: app.inkloom.engine.v5.tools.PixelSurfaceResampling.resample(original.snapshot(), width, height,
                            sx, sy, offset.first, offset.second,
                            interpolation = if (request.mode == CanvasResizeMode.RESAMPLE) request.interpolation else app.inkloom.engine.v5.tools.PixelInterpolation.SMOOTH)
                    rasterPatch?.invoke(layer.id, resized)
                    saveRasterTileSurface(resized).also(rasterReservations::add)
                }
                // Lines and rulers move with the pixels: page fractions → visible page units → the new page.
                val toNewPage = { x: Float, y: Float ->
                    ((x - page.crop.left) * page.width * sx + offset.first) / width to ((y - page.crop.top) * page.height * sy + offset.second) / height
                }
                val vector = layer.vector?.let { content -> VectorGeometry.mapped(content, sx, toNewPage) }
                layer.copy(rasterTileSurface = raster, rasterRotationQuarterTurns = 0, vector = vector,
                    rulers = layer.rulers?.let { RulerGeometry.mapped(it, toNewPage, sourceAspect = page.width / page.height.coerceAtLeast(1f), targetAspect = width.toFloat() / height.coerceAtLeast(1).toFloat()) },
                    mask = layer.mask?.let { it.copy(surface = it.surface?.let { ref -> resizedMask(ref) }) })
            }
            val transform = app.inkloom.engine.v5.tools.SelectionAffineTransform(0f, 0f, sx, sy, 0f, offset.first, offset.second)
            val elements = visible.elements.map { original ->
                val mapped = StructuredElementTransform.map(original, transform, visible.width.toInt(), visible.height.toInt(), visible.width, visible.height)
                val normalized = PageCropTransform.unproject(mapped, PageCrop())
                val x = normalized.x * visible.width / width; val y = normalized.y * visible.height / height
                when (normalized) {
                    is PageElement.Text -> (original as PageElement.Text).let { source -> val k = if (normalized.deformation == null) sx else 1f
                        normalized.copy(x = x, y = y, textSize = source.textSize * k, edgeWidth = source.edgeWidth * k) }
                    is PageElement.Sticky -> normalized.copy(x = x, y = y)
                    is PageElement.Shape -> normalized.copy(x = x, y = y, strokeWidth = (original as PageElement.Shape).strokeWidth * if (request.mode == CanvasResizeMode.RESAMPLE) sx else 1f)
                    is PageElement.Image -> normalized.copy(x = x, y = y)
                    is PageElement.Fill -> normalized.copy(x = x, y = y)
                    is PageElement.Link -> normalized.copy(x = x, y = y)
                    is PageElement.Balloon -> normalized.copy(x = x, y = y, lineWidth = (original as PageElement.Balloon).lineWidth * if (request.mode == CanvasResizeMode.RESAMPLE) sx else 1f)
                }
            }
            val previousFrame = visible.backgroundFrame ?: PageBackgroundFrame(0f, 0f, visible.width, visible.height)
            fun bounds(b: PdfTextBounds): PdfTextBounds = PdfTextBounds(
                (b.left * visible.width * sx + offset.first) / width,
                (b.top * visible.height * sy + offset.second) / height,
                (b.right * visible.width * sx + offset.first) / width,
                (b.bottom * visible.height * sy + offset.second) / height)
            // An infinite page grows around the work: its brushes stay as wide as they were.
            val brushWidth = if (page.infinite && request.mode == CanvasResizeMode.CANVAS) page.brushPageWidth else page.brushWidth?.times(sx)
            val after = visible.copy(width = width.toFloat(), height = height.toFloat(), dpi = request.dpi, brushWidth = brushWidth,
                layers = layers, elements = elements, crop = PageCrop(),
                backgroundFrame = PageBackgroundFrame(previousFrame.left * sx + offset.first, previousFrame.top * sy + offset.second,
                    previousFrame.width * sx, previousFrame.height * sy),
                backgroundSourceCrop = page.backgroundSourceCrop ?: page.crop,
                pdfTextBlocks = visible.pdfTextBlocks.map { it.copy(bounds = it.bounds.map(::bounds)) },
                pdfGotoLinks = visible.pdfGotoLinks.map { it.copy(bounds = it.bounds.map(::bounds)) },
                recognizedTextBlocks = emptyList(), handwritingIndexFingerprint = "", imageOcrFingerprint = "",
                savedSelections = visible.savedSelections.map { it.copy(surface = resizedMask(it.surface, it), crop = PageCrop(), rotationQuarterTurns = 0) })
            releaseHistory = retainHistoryAssets((page.layers + after.layers).mapNotNull { it.mask?.surface?.assetPath } +
                (page.savedSelections + after.savedSelections).map { it.surface.assetPath })
            return PreparedPageGeometry(PageGeometryEdit(page, after.withPaper()), ::close)
        } catch (failure: Throwable) { close(); throw failure }
    }

    /** Permanent rotate or flip of the whole page, prepared off the UI thread as one undoable edit. */
    fun prepareCanvasOrientation(page: InkPage, change: CanvasOrientationChange): PreparedPageGeometry {
        val flip = change.flip
        require(flip == null || CanvasOrientation.canFlip(page)) { "Pages with an imported PDF or image background can't be flipped" }
        val rasterReservations = mutableListOf<RasterTileSurfaceRef>()
        val maskReservations = mutableListOf<String>()
        var releaseHistory: () -> Unit = {}
        fun close() { releaseHistory(); rasterReservations.forEach(::releaseRasterTileReservation); maskReservations.forEach(::releaseAssetReservation) }
        fun saveMask(mask: MaskTileSurfaceSnapshot) = saveMaskTileSurface(mask).also { maskReservations += it.assetPath }
        try {
            // The original rasters stay reserved for undo, as for a canvas resize.
            if (flip != null) page.layers.mapNotNull { it.rasterTileSurface }.forEach { reference ->
                rasterReservations += saveRasterTileSurface(loadRasterTileSurface(reference), reference)
            }
            val after = if (flip == null) {
                val rotated = CanvasOrientation.rotated(page, change.clockwiseQuarterTurns)
                rotated.copy(layers = rotated.layers.map { layer ->
                    layer.copy(mask = layer.mask?.let { mask -> mask.copy(surface = mask.surface?.let { reference ->
                        saveMask(SavedSelectionGeometry.rotated(loadMaskTileSurface(reference).snapshot(), change.clockwiseQuarterTurns))
                    }) })
                })
            } else page.copy(
                crop = CanvasOrientation.flippedCrop(page.crop, flip),
                backgroundFrame = page.backgroundFrame?.let { CanvasOrientation.flippedFrame(it, page.width, page.height, flip) },
                backgroundSourceCrop = page.backgroundSourceCrop?.let { CanvasOrientation.flippedCrop(it, flip) },
                layers = page.layers.map { layer ->
                    layer.copy(
                        rasterTileSurface = layer.rasterTileSurface?.let { reference ->
                            val flipped = CanvasOrientation.flippedPixels(loadRasterTileSurface(reference).snapshot(),
                                CanvasOrientation.storedAxis(flip, layer.rasterRotationQuarterTurns))
                            saveRasterTileSurface(flipped).also(rasterReservations::add)
                        },
                        mask = layer.mask?.let { mask -> mask.copy(surface = mask.surface?.let { reference ->
                            saveMask(CanvasOrientation.flippedMask(loadMaskTileSurface(reference).snapshot(), flip))
                        }) },
                        vector = layer.vector?.let { VectorGeometry.flipped(it, flip) },
                        rulers = layer.rulers?.let { RulerGeometry.flipped(it, flip) })
                },
                elements = page.elements.map { CanvasOrientation.flippedElement(it, page.width, page.height, flip) },
                pdfTextBlocks = page.pdfTextBlocks.map { it.copy(bounds = it.bounds.map { b -> CanvasOrientation.flippedBounds(b, flip) }) },
                pdfGotoLinks = page.pdfGotoLinks.map { it.copy(bounds = it.bounds.map { b -> CanvasOrientation.flippedBounds(b, flip) }) },
                recognizedTextBlocks = emptyList(), handwritingIndexFingerprint = "", imageOcrFingerprint = "",
                savedSelections = page.savedSelections.map { saved ->
                    val axis = CanvasOrientation.storedAxis(flip, saved.rotationQuarterTurns)
                    saved.copy(surface = saveMask(CanvasOrientation.flippedMask(loadMaskTileSurface(saved.surface).snapshot(), axis)),
                        crop = CanvasOrientation.flippedCrop(saved.crop, axis))
                })
            releaseHistory = retainHistoryAssets((page.layers + after.layers).mapNotNull { it.mask?.surface?.assetPath } +
                (page.savedSelections + after.savedSelections).map { it.surface.assetPath })
            return PreparedPageGeometry(PageGeometryEdit(page, after), ::close)
        } catch (failure: Throwable) { close(); throw failure }
    }

    /** Same group, mask, clipping and adjustment semantics, with bounded object rasterization. */
    fun renderPageCompositeSurface(source: InkPage, width: Int, height: Int,
                                   /** For a small picture on screen; see [renderPagePreview]. */
                                   preview: Boolean = false): app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot {
        require(width in 1..8192 && height in 1..8192)
        val page = PageCropTransform.project(source)
        val cache = PixelGroupProjectionCache(width, height, format = page.pixelFormat())
        fun mask(layer: InkLayer) = layer.mask?.takeIf { it.enabled }?.let { m ->
            m.surface?.let { m.expressed(loadMaskTileSurface(it).snapshot()) }
        }
        val inputs = page.layers.filter { it.isPaintSurfaceLayer() && LayerHierarchy.effectiveVisible(page.layers, it) && !LayerHierarchy.effectiveDraft(page.layers, it) }.associate { layer ->
            val reference = layer.rasterTileSurface
            val raw = if (reference != null) {
                val original = renderRasterLayerSurface(source, layer.id, width, preview).snapshot()
                if (original.logicalHeight == height && original.tileSize == PixelTileSurface.DEFAULT_TILE_SIZE) original
                else app.inkloom.engine.v5.tools.PixelSurfaceResampling.resample(original, width, height,
                    1f, height.toFloat() / original.logicalHeight, targetTileSize = PixelTileSurface.DEFAULT_TILE_SIZE).snapshot()
            } else null
            val ids = page.elements.filter { it.layerId == layer.id }.mapTo(hashSetOf(), PageElement::id)
            val captured = layer.alphaLockBaseContentIds.toSet().takeIf { layer.alphaLock && it.isNotEmpty() }
            val nodes = mutableListOf<PixelProjectionNode>()
            val base = buildList<PixelProjectionNode> {
                raw?.let { add(PixelProjectionNode.Paint(PixelLayerProjectionInput("raw", it))) }
                if (ids.isNotEmpty()) add(PixelProjectionNode.Paint(PixelLayerProjectionInput("objects",
                    renderElementLayerSurface(source, layer.id, width, height, captured))))
            }
            nodes += PixelProjectionNode.Group("base", base)
            if (captured != null && (ids - captured).isNotEmpty()) nodes += PixelProjectionNode.Paint(PixelLayerProjectionInput("additions",
                renderElementLayerSurface(source, layer.id, width, height, ids - captured), clipToBaseBelow = true))
            val content = if (ids.isEmpty()) raw ?: cache.emptySnapshot else PixelGroupProjectionCache(width, height, format = page.pixelFormat()).update(nodes).snapshot
            layer.id to PixelLayerProjectionInput(layer.id, content, opacity = layer.opacity,
                blendMode = layer.blendMode.toPixelBlendMode(), mask = mask(layer),
                clipToBaseBelow = layer.clippedToBelow, colorReplacement = layer.colorReplacement,
                effects = PixelLayerEffects.of(layer.propertyEffects, page.dpi, width / page.width.coerceAtLeast(1f)), textureOverlay = layer.textureOverlayStrength)
        }
        val nodes = LayerCompositingTree.project<PixelProjectionNode>(page.layers,
            paint = { layer -> when {
                layer.role == LayerRole.BACKGROUND -> null
                layer.role == LayerRole.ADJUSTMENT && layer.adjustment != null -> PixelProjectionNode.Adjustment(
                    layer.id, layer.adjustment, layer.opacity, layer.blendMode.toPixelBlendMode(), mask(layer), layer.visible && !LayerHierarchy.effectiveDraft(page.layers, layer),
                    layer.clippedToBelow)
                // A hidden or draft layer stays an invisible node: it remains the clipping base, so
                // clipped layers above it disappear instead of re-clipping to a lower layer.
                else -> PixelProjectionNode.Paint(inputs[layer.id] ?: PixelLayerProjectionInput(layer.id, cache.emptySnapshot,
                    visible = false, clipToBaseBelow = layer.clippedToBelow))
            } },
            group = { layer, children -> PixelProjectionNode.Group(layer.id, children, layer.opacity, layer.blendMode.toPixelBlendMode(),
                mask(layer), layer.clippedToBelow, layer.visible && !LayerHierarchy.effectiveDraft(page.layers, layer), layer.passThrough,
                PixelLayerEffects.of(layer.propertyEffects, page.dpi, width / page.width.coerceAtLeast(1f))) })
        return cache.update(nodes).snapshot
    }

    fun renderElementLayerSurface(page: InkPage, layerId: String, width: Int, height: Int,
                                         contentIds: Set<String>? = null): app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot {
        val surface = PixelTileSurface(width, height, pixelFormat = page.pixelFormat())
        val step = surface.tileSize
        surface.beginWrite("render retained elements").use { write ->
            for (top in 0 until height step step) {
                val bitmap = app.inkloom.color.ColorBitmap.create(width, minOf(step, height - top),page.colorManagement.highPrecision)
                try {
                    val canvas = Canvas(bitmap); canvas.translate(0f, -top.toFloat())
                    drawPage(canvas, page, width, height, includeBackground = false, includedLayerIds = setOf(layerId),
                        includedContentIds = contentIds, includeRaster = false, applyLayerEffects = false, includeDraftLayers = true)
                    val strip = PixelTileBitmapAdapter.import(bitmap, step).snapshot()
                    strip.tileInfo.forEach { info ->
                        if(strip.pixelFormat.isHighPrecision) strip.readF16Tile(info.key) { pixels ->
                            write.editTileF16(app.inkloom.engine.v5.surface.PixelTileKey(info.key.column, top / step),
                                PixelRect(0,0,minOf(step,width-info.key.column*step),bitmap.height)) { target,_-> pixels.copyInto(target) }
                        } else strip.readRgba8Tile(info.key) { pixels ->
                        write.editTile(app.inkloom.engine.v5.surface.PixelTileKey(info.key.column, top / step),
                            PixelRect(0, 0, minOf(step, width - info.key.column * step), bitmap.height)) { target, _ -> pixels.copyInto(target) }
                    } }
                } finally { bitmap.recycle() }
            }
            write.commit().close()
        }
        return surface.snapshot()
    }

    fun renderPageBitmap(page: InkPage, width: Int): Bitmap = renderPageBitmap(page, width, preview = false)

    /**
     * [renderPageBitmap] for a small picture on screen that follows the drawing: layers are taken
     * from smaller copies of their tiles, so after a stroke only what it touched is read again.
     */
    fun renderPagePreview(page: InkPage, width: Int): Bitmap = renderPageBitmap(page, width, preview = true)

    /** [renderPageBitmap] with layers moved by keyframe maps in render pixels, by layer ID (playback and export only). */
    fun renderPageBitmap(page: InkPage, width: Int, transforms: Map<String, Affine2D>, includeBackground: Boolean = true,
                         /** Where layer masks go when they do not simply follow [transforms] (mask keyframes). */
                         maskTransforms: Map<String, Affine2D> = emptyMap()): Bitmap {
        require(width in 1..8192) { "Render width must be between 1 and 8192 pixels" }
        val height = (width * PageCropTransform.visibleHeight(page) / PageCropTransform.visibleWidth(page).coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            drawPage(Canvas(it), page, width, height, includeBackground = includeBackground, transforms = transforms, maskTransforms = maskTransforms)
        }
    }

    private fun renderPageBitmap(page: InkPage, width: Int, preview: Boolean): Bitmap {
        require(width in 1..8192) { "Render width must be between 1 and 8192 pixels" }
        val height = (width * PageCropTransform.visibleHeight(page) / PageCropTransform.visibleWidth(page).coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawPage(Canvas(bitmap), page, width, height, preview = preview)
        return bitmap
    }

    /** Bake one planned merge through the same compositor used by export and the live projection. */
    fun renderLayerMergeSurface(plan: RasterLayerMerge.Plan): PixelTileSurface {
        val page = plan.renderPage
        val width = plan.renderWidth
        val height = (width * page.height / page.width.coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return try {
            drawPage(
                Canvas(bitmap),
                page,
                width,
                height,
                includeBackground = plan.includeBackground,
                // Explicit layer edits must retain draft content; export/visible-only commands
                // exclude drafts, but merging a selected sketch is not an export operation.
                includeDraftLayers = plan.request.operation !in setOf(RasterLayerMergeOperation.MERGE_VISIBLE,
                    RasterLayerMergeOperation.MERGE_VISIBLE_COPY, RasterLayerMergeOperation.FLATTEN),
            )
            PixelTileBitmapAdapter.import(bitmap)
        } finally { bitmap.recycle() }
    }

    /**
     * Small isolated preview: hidden layers remain identifiable without changing document state. With
     * [toContent] only the part with something on it, as large as fits [size].
     */
    fun renderLayerThumbnail(page: InkPage, layerId: String, size: Int = 96, toContent: Boolean = false): Bitmap {
        val layer = requireNotNull(page.layers.firstOrNull { it.id == layerId })
        val isolated = page.copy(layers = listOf(layer.copy(visible = true, parentId = null,
            opacity = 1f, blendMode = LayerBlendMode.NORMAL, clippedToBelow = false, textureOverlay = null)))
        // Layer property effects exist only in the pixel compositor.
        val composited = layer.isPaintSurfaceLayer() && layer.hasPropertyEffects()
        return thumbnail(isolated, size, toContent) { shown, bitmap ->
            if (composited) PixelTileCanvasRenderer().use { renderer ->
                renderer.draw(Canvas(bitmap), renderPageCompositeSurface(shown.copy(layers = shown.layers.map { it.copy(draft = false) }), bitmap.width, bitmap.height, preview = true),
                    RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()))
            } else drawPage(Canvas(bitmap), shown, bitmap.width, bitmap.height, includeBackground = false,
                includedLayerIds = setOf(layerId), includeDraftLayers = true, preview = true)
        }
    }

    /** A timeline cel's picture: [renderLayerThumbnail] for a layer; a folder cel with all its layers, shown as they are. */
    fun renderCelThumbnail(page: InkPage, celId: String, size: Int = 96, toContent: Boolean = false): Bitmap {
        val cel = requireNotNull(page.layers.firstOrNull { it.id == celId })
        if (cel.role != LayerRole.FOLDER) return renderLayerThumbnail(page, celId, size, toContent)
        val inside = CelThumbnails.layersOf(page.layers, celId)
        return thumbnail(page.copy(layers = inside), size, toContent) { shown, bitmap ->
            drawPage(Canvas(bitmap), shown, bitmap.width, bitmap.height, includeBackground = false,
                includedLayerIds = inside.mapTo(hashSetOf()) { it.id }, includeDraftLayers = true, preview = true)
        }
    }

    /** [page] drawn by [draw] with its longer side [size], or with [toContent] the part of it that is not empty. */
    private fun thumbnail(page: InkPage, size: Int, toContent: Boolean, draw: (InkPage, Bitmap) -> Unit): Bitmap {
        require(size in 16..1024)
        fun drawn(shown: InkPage, side: Int): Bitmap {
            val width = PageCropTransform.visibleWidth(shown).coerceAtLeast(1f); val height = PageCropTransform.visibleHeight(shown).coerceAtLeast(1f)
            val scale = side / maxOf(width, height)
            // A whole number must not fall just short of itself.
            fun length(side: Float) = (side * scale + .01f).toInt().coerceAtLeast(1)
            return Bitmap.createBitmap(length(width), length(height), Bitmap.Config.ARGB_8888).also { draw(shown, it) }
        }
        if (!toContent) return drawn(page, size)
        // A small picture of everything shows where the content is, whatever it is made of; a second one, of that part, where it ends.
        var shown = page
        repeat(2) {
            val look = drawn(shown, CONTENT_SEARCH_SIZE)
            val crop = try { ContentCrop.around(look, shown.crop) } finally { look.recycle() }
            shown = page.copy(crop = crop ?: return drawn(page, size))
        }
        return drawn(shown, size)
    }

    fun renderElementLayerBitmap(page: InkPage, layerId: String, width: Int, contentIds: Set<String>? = null): Bitmap {
        require(width in 1..8192) { "Layer render width must be between 1 and 8192 pixels" }
        val height = (width * PageCropTransform.visibleHeight(page) / PageCropTransform.visibleWidth(page).coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawPage(
            Canvas(bitmap), page, width, height,
            includeBackground = false,
            includedLayerIds = setOf(layerId),
            includedContentIds = contentIds,
            includeRaster = false,
            applyLayerEffects = false,
            includeDraftLayers = true,
        )
        return bitmap
    }

    /** Renders only the persistent raster surface for one layer in the page's visible crop.
     * Layer opacity, blend mode, clipping, and masks are deliberately applied by the live canvas
     * so the returned bitmap remains a reusable source surface. */
    fun renderRasterLayerBitmap(page: InkPage, layerId: String, width: Int): Bitmap {
        require(width in 1..8192) { "Layer render width must be between 1 and 8192 pixels" }
        val height = (width * PageCropTransform.visibleHeight(page) / PageCropTransform.visibleWidth(page).coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawPage(
            Canvas(bitmap), page, width, height,
            includeBackground = false,
            includedLayerIds = setOf(layerId),
            // Editable pixel ownership excludes retained image/shape/fill objects. Those
            // have their own compositor plane and must not be baked a second time on load.
            includedContentIds = emptySet(),
            includeRaster = true,
            applyLayerEffects = false,
            includeDraftLayers = true,
        )
        return bitmap
    }

    /**
     * Builds the visible, presentation-oriented sparse projection consumed by the live canvas.
     * The temporary bitmap is an Android decode/resample boundary only and is released before this
     * method returns; callers retain no page-sized bitmap mirror.
     */
    /**
     * Reads [page]'s visible layers at [width], away from the screen, for the canvas that opens the
     * page next: [renderRasterLayerSurface] hands each one over once instead of reading it again.
     * Layers read for an earlier page and never taken are let go.
     */
    fun preloadRasterLayers(page: InkPage, width: Int) {
        synchronized(preloadedLayers) { preloadedLayers.clear() }
        val loaded = page.layers
            .filter { it.isPaintSurfaceLayer() && it.rasterTileSurface != null && LayerHierarchy.effectiveVisible(page.layers, it) }
            .associate { layer -> PreloadedLayerKey.of(page, layer, width) to readRasterLayerSurface(page, layer.id, width) }
        synchronized(preloadedLayers) { preloadedLayers.putAll(loaded) }
    }

    fun renderRasterLayerSurface(page: InkPage, layerId: String, width: Int,
                                 /** For a small picture on screen; see [renderPagePreview]. */
                                 preview: Boolean = false): PixelTileSurface {
        val layer = page.layers.firstOrNull { it.id == layerId }
        if (preview && layer != null) reducedLayerSurface(layer, page.crop, width,
            (width * PageCropTransform.visibleHeight(page) / PageCropTransform.visibleWidth(page)).toInt().coerceAtLeast(1), page.pixelFormat())?.let { return it }
        if (layer?.rasterTileSurface != null) {
            synchronized(preloadedLayers) { preloadedLayers.remove(PreloadedLayerKey.of(page, layer, width)) }?.let { return it }
        }
        return readRasterLayerSurface(page, layerId, width)
    }

    private fun readRasterLayerSurface(page: InkPage, layerId: String, width: Int): PixelTileSurface {
        val sourceLayer = page.layers.firstOrNull { it.id == layerId }
        val reference = sourceLayer?.rasterTileSurface
        val height = (width * PageCropTransform.visibleHeight(page) / PageCropTransform.visibleWidth(page)).toInt().coerceAtLeast(1)
        if (sourceLayer != null && reference == null) return PixelTileSurface(width, height, pixelFormat = page.pixelFormat())
        if (reference != null) {
            val loaded = loadRasterTileSurface(reference)
            val surface = if(loaded.pixelFormat == page.pixelFormat()) loaded else app.inkloom.engine.v5.tools.PixelSurfaceResampling.convert(loaded.snapshot(),page.pixelFormat())
            if (page.crop == PageCrop() && sourceLayer.rasterRotationQuarterTurns.mod(4) == 0 &&
                surface.logicalWidth == width && surface.logicalHeight == height) return surface
            val crop = PageCropTransform.normalized(page.crop)
            return app.inkloom.engine.v5.tools.PixelSurfaceResampling.project(surface.snapshot(), width, height,
                sourceLayer.rasterRotationQuarterTurns, crop.left, crop.top, crop.right, crop.bottom)
        }
        val projection = renderRasterLayerBitmap(page, layerId, width)
        return try {
            PixelTileBitmapAdapter.import(projection)
        } finally {
            projection.recycle()
        }
    }

    /**
     * What [crop] shows of [layer] at [width] × [height], made from smaller copies of its tiles; null
     * where those would not do: a layer stored turned, or a picture more than half its size.
     */
    private fun reducedLayerSurface(layer: InkLayer, crop: PageCrop, width: Int, height: Int,
                                    format: app.inkloom.engine.v5.surface.PixelTileFormat? = null): PixelTileSurface? {
        val reference = layer.rasterTileSurface?.takeIf { layer.rasterRotationQuarterTurns.mod(4) == 0 } ?: return null
        val shown = PageCropTransform.normalized(crop)
        val scaleX = width / (reference.logicalWidth * (shown.right - shown.left))
        val scaleY = height / (reference.logicalHeight * (shown.bottom - shown.top))
        val factor = app.inkloom.engine.v5.storage.ReducedTileCache.factorFor(scaleX, scaleY, reference.tileSize)
        if (factor < 2) return null
        // The pixels at the edge of the picture reach a little past it.
        val reach = 2 * kotlin.math.ceil(1f / minOf(scaleX, scaleY)).toInt() + factor
        val left = shown.left * reference.logicalWidth
        val top = shown.top * reference.logicalHeight
        val small = pixelTileStore.loadReduced(manifestOf(reference), factor, PixelRect(left.toInt() - reach, top.toInt() - reach,
            (shown.right * reference.logicalWidth).toInt() + reach, (shown.bottom * reference.logicalHeight).toInt() + reach))
        val pixels = if (format == null || small.pixelFormat == format) small else
            app.inkloom.engine.v5.tools.PixelSurfaceResampling.convert(small.snapshot(), format)
        if (scaleX * factor == 1f && scaleY * factor == 1f && left == 0f && top == 0f && pixels.logicalWidth == width && pixels.logicalHeight == height) return pixels
        return app.inkloom.engine.v5.tools.PixelSurfaceResampling.resample(pixels.snapshot(), width, height,
            scaleX * factor, scaleY * factor, -left * scaleX, -top * scaleY)
    }

    private fun renderRasterTileReference(
        reference: RasterTileSurfaceRef,
        rotationQuarterTurns: Int,
        crop: PageCrop,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap {
        val snapshot = loadRasterTileSurface(reference).snapshot()
        val turns = rotationQuarterTurns.mod(4)
        val rotatedWidth = if (turns % 2 == 0) snapshot.logicalWidth else snapshot.logicalHeight
        val rotatedHeight = if (turns % 2 == 0) snapshot.logicalHeight else snapshot.logicalWidth
        val normalizedCrop = PageCropTransform.normalized(crop)
        val rotatedRect = PixelRect(
            (normalizedCrop.left * rotatedWidth).toInt().coerceIn(0, rotatedWidth - 1),
            (normalizedCrop.top * rotatedHeight).toInt().coerceIn(0, rotatedHeight - 1),
            (normalizedCrop.right * rotatedWidth).toInt().coerceIn(1, rotatedWidth),
            (normalizedCrop.bottom * rotatedHeight).toInt().coerceIn(1, rotatedHeight),
        )
        require(!rotatedRect.isEmpty) { "Raster crop is empty" }
        val sourceRect = when (turns) {
            0 -> rotatedRect
            1 -> PixelRect(
                rotatedRect.top,
                snapshot.logicalHeight - rotatedRect.right,
                rotatedRect.bottom,
                snapshot.logicalHeight - rotatedRect.left,
            )
            2 -> PixelRect(
                snapshot.logicalWidth - rotatedRect.right,
                snapshot.logicalHeight - rotatedRect.bottom,
                snapshot.logicalWidth - rotatedRect.left,
                snapshot.logicalHeight - rotatedRect.top,
            )
            else -> PixelRect(
                snapshot.logicalWidth - rotatedRect.bottom,
                rotatedRect.left,
                snapshot.logicalWidth - rotatedRect.top,
                rotatedRect.right,
            )
        }
        // Keep source pixels at their authored resolution through the crop and rotation. The
        // previous path asked the tile adapter to scale first; its exact-pixel nearest sampler
        // made legacy 1200 px ink reopen as visible square texels on a 1600 px editing surface.
        val materialized = PixelTileBitmapAdapter.render(snapshot, source = sourceRect)
        val oriented = if (turns == 0) materialized else requireNotNull(rotateQuarterTurns(materialized, turns))
        if (oriented.width == targetWidth && oriented.height == targetHeight) return oriented
        return try {
            Bitmap.createBitmap(targetWidth, targetHeight, oriented.config ?: Bitmap.Config.ARGB_8888).also { resized ->
                Canvas(resized).drawBitmap(
                    oriented,
                    null,
                    android.graphics.Rect(0, 0, targetWidth, targetHeight),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                )
            }
        } finally {
            oriented.recycle()
        }
    }

    /**
     * Replaces the edited visible crop in the authoritative sparse surface. Existing pixels outside
     * the crop and the layer's non-destructive page rotation are preserved.
     */
    fun composeVisibleRasterTileSurface(
        page: InkPage,
        layerId: String,
        visibleSurface: Bitmap,
    ): PixelTileSurface = composeVisibleRasterTilePatch(
        page = page,
        layerId = layerId,
        patch = visibleSurface,
        patchLeft = 0,
        patchTop = 0,
        visibleSourceWidth = visibleSurface.width,
        visibleSourceHeight = visibleSurface.height,
    )

    /**
     * The layer's surface with all of its pixels replaced by [content], taking [content]'s tiles
     * as they are: nothing is rendered to a bitmap and nothing is copied. Only for a layer that is
     * stored the way it is shown (not rotated, page not cropped, same size and pixel format);
     * null otherwise, and the caller goes through [composeVisibleRasterTilePatch].
     */
    fun composeRasterLayerTiles(
        page: InkPage,
        layerId: String,
        content: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot,
    ): PixelTileSurface? {
        val layer = page.layers.firstOrNull { it.id == layerId && it.isPaintSurfaceLayer() }
            ?: error("Raster layer does not exist")
        if (layer.rasterRotationQuarterTurns.mod(4) != 0 || PageCropTransform.normalized(page.crop) != PageCrop()) return null
        val reference = layer.rasterTileSurface
        if (reference != null && (reference.logicalWidth != content.logicalWidth || reference.logicalHeight != content.logicalHeight ||
                reference.tileSize != content.tileSize)) return null
        // Every tile is replaced, so none of the saved ones is read: only the layer's identity is.
        val surface = reference?.let { loadRasterTileSurface(it) { true } }
            ?: PixelTileSurface(content.logicalWidth, content.logicalHeight, content.tileSize, pixelFormat = content.pixelFormat)
        if (surface.pixelFormat != content.pixelFormat) return null
        surface.adoptTiles(content) { true }
        return surface
    }

    /**
     * Replaces one dirty rectangle of the visible crop in the authoritative sparse surface.
     * Patch coordinates are relative to the complete visible-crop source, not to the full page.
     */
    fun composeVisibleRasterTilePatch(
        page: InkPage,
        layerId: String,
        patch: Bitmap,
        patchLeft: Int,
        patchTop: Int,
        visibleSourceWidth: Int,
        visibleSourceHeight: Int,
        /** The live layer the patch was taken from; at 1:1 its tiles are kept instead of copied. */
        source: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot? = null,
    ): PixelTileSurface {
        require(!patch.isRecycled) { "Raster patch has been recycled" }
        require(visibleSourceWidth > 0 && visibleSourceHeight > 0) { "Visible source dimensions must be positive" }
        require(patchLeft >= 0 && patchTop >= 0 &&
            patchLeft + patch.width <= visibleSourceWidth && patchTop + patch.height <= visibleSourceHeight
        ) { "Raster patch must fit inside the visible source" }
        val layer = page.layers.firstOrNull { it.id == layerId && it.isPaintSurfaceLayer() }
            ?: error("Raster layer does not exist")
        val turns = layer.rasterRotationQuarterTurns.mod(4)
        val crop = PageCropTransform.normalized(page.crop)
        // At 1:1 the patch replaces the tiles it covers whole, so those are not read from disk:
        // a page-wide stroke would otherwise hold the old layer and its replacement at once.
        val covered = layer.rasterTileSurface?.takeIf { turns == 0 && crop == PageCrop() &&
            it.logicalWidth == visibleSourceWidth && it.logicalHeight == visibleSourceHeight }?.let { reference ->
            RasterPatchCoverage(PixelRect(patchLeft, patchTop, patchLeft + patch.width, patchTop + patch.height),
                reference.tileSize, reference.logicalWidth, reference.logicalHeight)
        }
        val surface = layer.rasterTileSurface?.let { loadRasterTileSurface(it) { key -> covered?.coversWhole(key) == true } } ?: run {
                val rotatedWidth = (visibleSourceWidth / (crop.right - crop.left).coerceAtLeast(.01f))
                    .toInt().coerceIn(visibleSourceWidth, 8192)
                val rotatedHeight = (visibleSourceHeight / (crop.bottom - crop.top).coerceAtLeast(.01f))
                    .toInt().coerceIn(visibleSourceHeight, 8192)
                PixelTileSurface(
                    logicalWidth = if (turns % 2 == 0) rotatedWidth else rotatedHeight,
                    logicalHeight = if (turns % 2 == 0) rotatedHeight else rotatedWidth,
                    pixelFormat = if (patch.config == Bitmap.Config.RGBA_F16)
                        app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16
                    else app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_SRGB_8888,
                )
        }
        val rotatedWidth = if (turns % 2 == 0) surface.logicalWidth else surface.logicalHeight
        val rotatedHeight = if (turns % 2 == 0) surface.logicalHeight else surface.logicalWidth
        val destination = if (crop == PageCrop() &&
            rotatedWidth == visibleSourceWidth && rotatedHeight == visibleSourceHeight
        ) {
            // Preserve integer patch bounds at 1:1. A float normalization round trip can turn
            // 49 into 48.999996, expand the dirty rect, and resample a stroke during saving.
            PixelRect(patchLeft, patchTop, patchLeft + patch.width, patchTop + patch.height)
        } else {
            val cropWidth = crop.right - crop.left
            val cropHeight = crop.bottom - crop.top
            val normalizedLeft = crop.left + patchLeft.toFloat() / visibleSourceWidth * cropWidth
            val normalizedTop = crop.top + patchTop.toFloat() / visibleSourceHeight * cropHeight
            val normalizedRight = crop.left + (patchLeft + patch.width).toFloat() / visibleSourceWidth * cropWidth
            val normalizedBottom = crop.top + (patchTop + patch.height).toFloat() / visibleSourceHeight * cropHeight
            PixelRect(
                kotlin.math.floor(normalizedLeft * rotatedWidth).toInt().coerceIn(0, rotatedWidth - 1),
                kotlin.math.floor(normalizedTop * rotatedHeight).toInt().coerceIn(0, rotatedHeight - 1),
                kotlin.math.ceil(normalizedRight * rotatedWidth).toInt().coerceIn(1, rotatedWidth),
                kotlin.math.ceil(normalizedBottom * rotatedHeight).toInt().coerceIn(1, rotatedHeight),
            )
        }
        // At 1:1 the tiles the patch covers whole are the live layer's own: keep those, copy the rest.
        val kept = source?.takeIf { turns == 0 && crop == PageCrop() &&
            it.logicalWidth == surface.logicalWidth && it.logicalHeight == surface.logicalHeight &&
            surface.logicalWidth == visibleSourceWidth && surface.logicalHeight == visibleSourceHeight &&
            it.tileSize == surface.tileSize && it.pixelFormat == surface.pixelFormat
        }?.let { RasterPatchCoverage(destination, surface.tileSize, surface.logicalWidth, surface.logicalHeight) }
        if (kept != null) surface.adoptTiles(requireNotNull(source), kept::coversWhole)
        PixelTileBitmapAdapter.replaceRotatedRegion(surface, destination, turns, patch,
            skip = { key -> kept?.coversWhole(key) == true })
        return surface
    }

    /** A package carries one document; the brush library is not part of it. */
    fun exportBundle(document: InkDocument, uri: Uri) {
        context.contentResolver.openOutputStream(uri)?.use { exportBundle(document, it, includeBrushSources = false) }
            ?: error("Could not open package destination")
    }

    /** [includeBrushSources] off leaves out the shared brush files, for automatic backups of one file. */
    fun exportBundle(document: InkDocument, output: OutputStream, includeBrushSources: Boolean = true) {
        ZipOutputStream(output.buffered()).use { zip ->
            fun portableRaster(reference: RasterTileSurfaceRef?): RasterTileSurfaceRef? = reference?.let {
                val files = referencedRasterTileFiles(it)
                val manifest = files.first()
                it.copy(manifestAssetPath = "pixel-tiles/manifests/${manifest.name}")
            }
            // The timelapse recording stays with this device; a package never carries or restarts it.
            val portable = document.copy(
                timelapse = false,
                coverImagePath = document.coverImagePath?.let { "assets/${File(it).name}" },
                colorScratchPath = document.colorScratchPath?.let { "assets/${File(it).name}" },
                pages = document.pages.map { page -> page.copy(
                colorManagement = page.colorManagement.mapAssets { "assets/${File(it).name}" },
                background = when (val background = page.background) {
                    is PageBackground.Pdf -> background.copy(assetPath = "assets/${File(background.assetPath).name}")
                    is PageBackground.Image -> background.copy(assetPath = "assets/${File(background.assetPath).name}")
                    is PageBackground.Paper -> background
                },
                savedSelections = page.savedSelections.map { it.copy(surface = it.surface.copy(assetPath = "assets/${File(it.surface.assetPath).name}")) },
                layers = page.layers.map { layer -> layer.copy(
                    rasterTileSurface = portableRaster(layer.rasterTileSurface),
                    generator = layer.generator?.mapAsset { "assets/${File(it).name}" },
                    mask = layer.mask?.copy(surface = layer.mask.surface?.let { reference ->
                        reference.copy(assetPath = "assets/${File(reference.assetPath).name}")
                    }),
                ) },
                elements = page.elements.map { element -> when (element) {
                    is PageElement.Image -> element.copy(assetPath = "assets/${File(element.assetPath).name}",
                        movie = element.movie?.let { it.copy(assetPath = "assets/${File(it.assetPath).name}") })
                    is PageElement.Fill -> element.copy(maskAssetPath = "assets/${File(element.maskAssetPath).name}")
                    is PageElement.Shape -> element.copy(maskAssetPath = element.maskAssetPath?.let { "assets/${File(it).name}" })
                    else -> element
                } },
                audioTracks = page.audioTracks.map { it.copy(assetPath = "assets/${File(it.assetPath).name}") },
                ) },
            )
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(DocumentCheckpointCodec.encode(portable).encodeToByteArray()); zip.closeEntry()
            val assets = listOfNotNull(document.coverImagePath, document.colorScratchPath) + document.pages.flatMap { it.colorManagement.assetPaths() } +
                document.pages.mapNotNull { page -> when (val background = page.background) { is PageBackground.Pdf -> background.assetPath; is PageBackground.Image -> background.assetPath; else -> null } } +
                document.pages.flatMap { it.savedSelections }.map { it.surface.assetPath } +
                document.pages.flatMap(InkPage::layers).mapNotNull { it.mask?.surface?.assetPath } +
                document.pages.flatMap(InkPage::layers).mapNotNull { it.materialAssetPath } +
                document.pages.flatMap { it.elements }.mapNotNull { element -> when (element) { is PageElement.Image -> element.assetPath; is PageElement.Fill -> element.maskAssetPath; is PageElement.Shape -> element.maskAssetPath; else -> null } } +
                document.pages.flatMap(MediaTracks::assetPaths)
            writeDistinctFiles(zip, "assets", assets)
            writeRasterTileFiles(
                zip,
                document.pages.flatMap(InkPage::layers).mapNotNull(InkLayer::rasterTileSurface),
            )
            if (includeBrushSources) File(context.filesDir, "brush-sources").listFiles()?.filter(File::isFile)?.forEach { file -> zip.putNextEntry(ZipEntry("brush-sources/${file.name}")); file.inputStream().use { it.copyTo(zip) }; zip.closeEntry() }
        }
    }

    /** A notebook that does not open, as a package with everything its file still names. */
    fun exportUnreadable(source: UnreadableNotebookSource, uri: Uri) {
        requireNotNull(context.contentResolver.openOutputStream(uri)) { "Could not open package destination" }
            .use { UnreadableNotebookExport(directory).write(source, it) }
    }

    fun importBundle(uri: Uri, checkCancelled: () -> Unit = {}): InkDocument {
        return context.contentResolver.openInputStream(uri)?.use { importBundle(it, checkCancelled) }
            ?: error("Selected bundle is unreadable")
    }

    fun importBundle(input: InputStream, checkCancelled: () -> Unit = {}): InkDocument =
        readingFile("Inkloom package") { importBundleEntries(input, checkCancelled) }

    private fun importBundleEntries(input: InputStream, checkCancelled: () -> Unit): InkDocument {
        val temporaryRoot = File(context.cacheDir, "bundle-import-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            var entries = 0
            var totalBytes = 0L
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    checkCancelled()
                    entries += 1
                    require(entries <= 10_000) { "Bundle contains too many entries" }
                    val normalized = entry.name.replace('\\', '/')
                    require(normalized.isNotBlank() && !normalized.startsWith('/') && normalized.split('/').none { it == ".." }) { "Bundle contains an unsafe path" }
                    require(normalized == "manifest.json" || normalized.startsWith("assets/") || normalized.startsWith("brush-assets/") || normalized.startsWith("brush-sources/") || normalized.startsWith("pixel-tiles/")) { "Bundle contains an unsupported entry" }
                    if (!entry.isDirectory) {
                        val target = File(temporaryRoot, normalized)
                        require(target.canonicalPath.startsWith(temporaryRoot.canonicalPath + File.separator)) { "Bundle path escapes its container" }
                        target.parentFile?.mkdirs()
                        target.outputStream().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                totalBytes += count
                                // The same limit as a library backup: a package can hold imported movies and sound longer than a picture ever is.
                                require(totalBytes <= PortableArchive.MAX_EXPANDED_BYTES) { "Bundle expands beyond the 4 GB safety limit" }
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            val manifest = File(temporaryRoot, "manifest.json")
            require(manifest.isFile) { "Bundle has no manifest.json" }
            val decoded = DocumentCheckpointCodec.decode(manifest.readText())
            fun retained(relative: String, brush: Boolean = false): String {
                val normalized = relative.replace('\\', '/')
                val expectedPrefix = if (brush) "brush-assets/" else "assets/"
                require(normalized.startsWith(expectedPrefix) && !normalized.startsWith('/') && normalized.split('/').none { it == ".." }) { "Manifest contains an unsafe asset path" }
                val source = File(temporaryRoot, normalized)
                require(source.canonicalPath.startsWith(temporaryRoot.canonicalPath + File.separator) && source.isFile) { "Bundle is missing $normalized" }
                return retainFile(source, if (brush) brushAssetDirectory else directory).absolutePath
            }
            fun retainedRaster(reference: RasterTileSurfaceRef?): RasterTileSurfaceRef? {
                if (reference == null) return null
                val relative = reference.manifestAssetPath.replace('\\', '/')
                require(relative.startsWith("pixel-tiles/manifests/") &&
                    relative.split('/').none { it == ".." }
                ) { "Manifest contains an unsafe raster tile path" }
                val sourceManifest = File(temporaryRoot, relative)
                require(sourceManifest.canonicalPath.startsWith(temporaryRoot.canonicalPath + File.separator) &&
                    sourceManifest.isFile
                ) { "Bundle is missing $relative" }
                val importedManifest = assetLifecycle.importRasterTileManifest(sourceManifest.readText()) { hash ->
                    File(temporaryRoot, "pixel-tiles/blobs/$hash.tile")
                        .takeIf(File::isFile)?.readBytes()
                }
                val metadata = pixelTileStore.inspect(importedManifest)
                require(metadata.surfaceId == reference.surfaceId &&
                    metadata.logicalWidth == reference.logicalWidth &&
                    metadata.logicalHeight == reference.logicalHeight &&
                    metadata.tileSize == reference.tileSize &&
                    metadata.revision == reference.revision
                ) { "Bundle raster tile reference does not match its verified manifest" }
                return reference.copy(manifestAssetPath = importedManifest.absolutePath)
            }
            return decoded.copy(
                id = UUID.randomUUID().toString(),
                coverImagePath = decoded.coverImagePath?.let(::retained),
                colorScratchPath = decoded.colorScratchPath?.let(::retained),
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                trashedAt = null,
                folderTrashBatchId = null,
                archivedAt = null,
                pages = decoded.pages.map { page -> page.copy(
                    colorManagement = page.colorManagement.mapAssets(::retained),
                    background = when (val background = page.background) {
                        is PageBackground.Pdf -> background.copy(assetPath = retained(background.assetPath))
                        is PageBackground.Image -> background.copy(assetPath = retained(background.assetPath))
                        is PageBackground.Paper -> background
                    },
                    savedSelections = page.savedSelections.map { it.copy(surface = it.surface.copy(assetPath = retained(it.surface.assetPath))) },
                    layers = page.layers.map { layer -> layer.copy(
                        rasterTileSurface = retainedRaster(layer.rasterTileSurface),
                        generator = layer.generator?.mapAsset { retained(it) },
                        mask = layer.mask?.copy(surface = layer.mask.surface?.let { reference ->
                            reference.copy(assetPath = retained(reference.assetPath))
                        }),
                    ) },
                    elements = page.elements.map { element -> when (element) {
                        is PageElement.Image -> element.copy(assetPath = retained(element.assetPath), movie = element.movie?.let { it.copy(assetPath = retained(it.assetPath)) })
                        is PageElement.Fill -> element.copy(maskAssetPath = retained(element.maskAssetPath))
                        is PageElement.Shape -> element.copy(maskAssetPath = element.maskAssetPath?.let { retained(it) })
                        else -> element
                    } },
                    audioTracks = page.audioTracks.map { it.copy(assetPath = retained(it.assetPath)) },
                ) },
            )
        } finally {
            temporaryRoot.deleteRecursively()
        }
    }

    private fun writeDistinctFiles(zip: ZipOutputStream, folder: String, paths: List<String>) {
        paths.distinct().map(::File).filter(File::isFile).distinctBy { it.name }.forEach { file ->
            zip.putNextEntry(ZipEntry("$folder/${file.name}")); file.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
        }
    }

    private fun writeRasterTileFiles(zip: ZipOutputStream, references: List<RasterTileSurfaceRef>) {
        references.flatMap(::referencedRasterTileFiles)
            .distinctBy { it.canonicalPath }
            .sortedBy { it.name }
            .forEach { file ->
                val kind = when (file.parentFile?.name) {
                    "manifests" -> "manifests"
                    "blobs" -> "blobs"
                    else -> error("Raster tile asset escaped its store")
                }
                zip.putNextEntry(ZipEntry("pixel-tiles/$kind/${file.name}"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
    }

    private fun extractPdfText(page: PdfRenderer.Page): List<PdfTextBlock>? {
        if (Build.VERSION.SDK_INT < 35) return null
        var remainingCharacters = MAX_PDF_TEXT_CHARACTERS_PER_PAGE
        var boundsLookups = 0
        return runCatching {
            buildList {
                page.textContents.take(MAX_PDF_TEXT_BLOCKS_PER_PAGE).forEach { content ->
                    if (remainingCharacters <= 0) return@forEach
                    val normalized = content.text.replace('\u0000', ' ').replace(Regex("\\s+"), " ").trim()
                    if (normalized.isEmpty()) return@forEach
                    val text = normalized.take(remainingCharacters)
                    remainingCharacters -= text.length
                    val sourceBounds = content.bounds.ifEmpty {
                        if (boundsLookups >= MAX_PDF_BOUNDS_LOOKUPS_PER_PAGE) emptyList()
                        else {
                            boundsLookups += 1
                            val needle = text.take(MAX_PDF_SEARCH_NEEDLE_CHARACTERS).trim()
                            if (needle.isEmpty()) emptyList() else page.searchText(needle).firstOrNull()?.bounds.orEmpty()
                        }
                    }
                    val bounds = sourceBounds.take(MAX_PDF_BOUNDS_PER_BLOCK).mapNotNull { rect ->
                        val left = (rect.left / page.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val top = (rect.top / page.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val right = (rect.right / page.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val bottom = (rect.bottom / page.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        PdfTextBounds(left, top, right, bottom).takeIf {
                            left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite() && right > left && bottom > top
                        }
                    }
                    add(PdfTextBlock(text, bounds))
                }
            }
        }.getOrNull()
    }

    private fun extractPdfGotoLinks(page: PdfRenderer.Page, destinationPages: Map<Int, PdfDestinationPage>): List<PdfGotoLink>? {
        if (Build.VERSION.SDK_INT < 35) return null
        return runCatching {
            page.gotoLinks.take(MAX_PDF_GOTO_LINKS_PER_PAGE).mapNotNull { source ->
                val destination = source.destination
                val destinationPage = destinationPages[destination.pageNumber] ?: return@mapNotNull null
                val bounds = source.bounds.take(MAX_PDF_BOUNDS_PER_LINK).mapNotNull { rect ->
                    val left = (rect.left / page.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val top = (rect.top / page.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val right = (rect.right / page.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val bottom = (rect.bottom / page.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    PdfTextBounds(left, top, right, bottom).takeIf { left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite() && right > left && bottom > top }
                }
                if (bounds.isEmpty()) return@mapNotNull null
                val targetPage = destinationPages[destination.pageNumber] ?: return@mapNotNull null
                var link = PdfGotoLink(
                    bounds = bounds,
                    destinationPageId = destinationPage.id,
                    destinationX = (destination.xCoordinate / targetPage.width.coerceAtLeast(1f)).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
                    destinationY = (destination.yCoordinate / targetPage.height.coerceAtLeast(1f)).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
                    destinationZoom = destination.zoom.takeIf(Float::isFinite)?.coerceIn(0f, 8f) ?: 0f,
                )
                repeat(destinationPage.rotationQuarterTurns.mod(4)) { link = PdfGotoLinkNavigation.rotateDestinationClockwise(link) }
                link
            }
        }.getOrNull()
    }

    private fun retainFile(source: File, targetDirectory: File): File {
        val digest = MessageDigest.getInstance("SHA-256")
        source.inputStream().use { input -> val buffer = ByteArray(DEFAULT_BUFFER_SIZE); while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) } }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        val extension = source.extension.lowercase().filter(Char::isLetterOrDigit).take(12)
        val target = File(targetDirectory, hash + extension.takeIf(String::isNotBlank)?.let { ".$it" }.orEmpty())
        if (!target.exists()) source.copyTo(target)
        return target
    }

    private fun drawPage(
        canvas: Canvas,
        sourcePage: InkPage,
        width: Int,
        height: Int,
        includeBackground: Boolean = true,
        includedLayerIds: Set<String>? = null,
        includedContentIds: Set<String>? = null,
        includeRaster: Boolean = true,
        applyLayerEffects: Boolean = true,
        includeDraftLayers: Boolean = false,
        transforms: Map<String, Affine2D> = emptyMap(),
        maskTransforms: Map<String, Affine2D> = emptyMap(),
        /** For a small picture on screen; see [renderPagePreview]. */
        preview: Boolean = false,
    ) {
        val page = PageCropTransform.project(sourcePage)
        val backgroundVisible = page.layers.firstOrNull { it.role == LayerRole.BACKGROUND }?.visible != false
        val paperColor = (page.background as? PageBackground.Paper)?.colorArgb?.toInt() ?: Color.WHITE
        if (includeBackground) {
            canvas.drawColor(if (backgroundVisible) paperColor else Color.WHITE)
            if (backgroundVisible) {
                val frame = page.backgroundFrame
                val backgroundWidth = if (frame == null) width else (frame.width * width / page.width).toInt().coerceIn(1, 8192)
                renderBackground(sourcePage.background, backgroundWidth, sourcePage.backgroundRotationQuarterTurns,
                    sourcePage.backgroundSourceCrop ?: sourcePage.crop)?.let { bitmap ->
                    val target = if (frame == null) RectF(0f, 0f, width.toFloat(), height.toFloat()) else
                        RectF(frame.left * width / page.width, frame.top * height / page.height,
                            (frame.left + frame.width) * width / page.width, (frame.top + frame.height) * height / page.height)
                    canvas.drawBitmap(bitmap, null, target, Paint(Paint.FILTER_BITMAP_FLAG)); bitmap.recycle()
                }
            }
            if (backgroundVisible) (page.background as? PageBackground.Paper)?.let { PaperPatternRenderer.draw(canvas, it.pattern, it.density, width.toFloat(), height.toFloat()) }
        } else canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val visibleLayers = page.layers.filter { LayerHierarchy.effectiveVisible(page.layers, it) && it.role !in setOf(LayerRole.BACKGROUND, LayerRole.FOLDER) && (includeDraftLayers || !LayerHierarchy.effectiveDraft(page.layers, it)) && (includedLayerIds == null || it.id in includedLayerIds) }
        if (drawV5RasterProjectionIfCompatible(
                canvas = canvas,
                sourcePage = sourcePage,
                projectedPage = page,
                visibleLayers = visibleLayers,
                width = width,
                height = height,
                includedLayerIds = includedLayerIds,
                includedContentIds = includedContentIds,
                includeRaster = includeRaster,
                applyLayerEffects = applyLayerEffects,
                transforms = transforms,
                maskTransforms = maskTransforms,
                preview = preview,
            )) return
        lateinit var drawNode: (LayerCompositingNode, LayerCompositingNode?) -> Unit
        fun drawLeaf(layer: InkLayer, lowerNode: LayerCompositingNode?) {
            val layerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
                blendMode = if (applyLayerEffects) layer.blendMode.toBlendMode() else android.graphics.BlendMode.SRC_OVER
                colorFilter = layer.colorReplacement?.toColorFilter()
            }
            // A transparent layer would hide a destination-dependent brush mode from the page.
            // Bypass it only for those brushes on an otherwise direct layer; ordinary brushes keep
            // the established export surface so their antialiasing remains pixel-identical live.
            val hasLayerEffect = layer.opacity < .999f || layer.blendMode != LayerBlendMode.NORMAL ||
                layer.mask?.enabled == true || layer.clippedToBelow || layer.colorReplacement != null
            val requiresLayerIsolation = applyLayerEffects && hasLayerEffect
            val layerCheckpoint = if (requiresLayerIsolation) canvas.saveLayer(null, layerPaint) else canvas.save()
            transforms[layer.id]?.let { canvas.concat(it.toMatrix()) }
            fun contentAllowed(id: String, contentIds: Set<String>?): Boolean =
                (includedContentIds == null || id in includedContentIds) && (contentIds == null || id in contentIds)
            fun drawLayerItems(targetLayerId: String, contentIds: Set<String>? = null) {
            page.elements.filter { it.layerId == targetLayerId && contentAllowed(it.id, contentIds) }.forEach { element ->
            if (element.deformation != null) {
                drawDeformedElement(canvas, element, page.width, page.height, width, height)
                return@forEach
            }
            val left = element.x * width
            val top = element.y * height
            val right = left + element.width / page.width * width
            val bottom = top + element.height / page.height * height
            canvas.save()
            canvas.rotate(element.rotationDegrees, (left + right) / 2f, (top + bottom) / 2f)
            paint.alpha = (element.opacity.coerceIn(0f, 1f) * 255).toInt()
            when (element) {
                is PageElement.Text -> TextElementRenderer.draw(canvas, element, left, top, right - left, bottom - top, width / page.width, context.filesDir)
                is PageElement.Balloon -> BalloonRenderer.draw(canvas, element, left, top, right - left, bottom - top, width / page.width, page)
                is PageElement.Sticky -> {
                    paint.style = Paint.Style.FILL
                    paint.color = element.colorArgb.toInt()
                    canvas.drawRect(left, top, right, bottom, paint)
                    paint.color = Color.DKGRAY
                    paint.textSize = 28f
                    element.text.lineSequence().take(if (element.collapsed) 1 else 8).forEachIndexed { index, line ->
                        canvas.drawText(line, left + 14, top + 38 + index * 34, paint)
                    }
                }
                is PageElement.Shape -> {
                    val triangle = Path().apply { moveTo((left + right) / 2f, top); lineTo(right, bottom); lineTo(left, bottom); close() }
                    val diamond = Path().apply { moveTo((left + right) / 2f, top); lineTo(right, (top + bottom) / 2f); lineTo((left + right) / 2f, bottom); lineTo(left, (top + bottom) / 2f); close() }
                    val freeform = Path().apply {
                        element.path.firstOrNull()?.let { first ->
                            moveTo(left + first.x * (right - left), top + first.y * (bottom - top))
                            for (index in 1 until element.path.size) { val vertex = element.path[index]; lineTo(left + vertex.x * (right - left), top + vertex.y * (bottom - top)) }
                            close()
                        }
                    }
                    element.fillArgb?.let { fill ->
                        paint.style = Paint.Style.FILL
                        paint.color = fill.toInt()
                        val gradientDefinition = element.gradientDefinition()
                        val maskCheckpoint = if (gradientDefinition != null) {
                            element.maskAssetPath?.let { path ->
                                val checkpoint = canvas.saveLayer(left, top, right, bottom, null)
                                if (drawFillMask(
                                    canvas,
                                    path,
                                    android.graphics.RectF(left, top, right, bottom),
                                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                                )) {
                                    canvas.saveLayer(left, top, right, bottom, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        blendMode = android.graphics.BlendMode.SRC_IN
                                    })
                                    checkpoint
                                } else {
                                    canvas.restoreToCount(checkpoint)
                                    null
                                }
                            }
                        } else null
                        if (element.kind == ShapeKind.RECTANGLE && gradientDefinition != null) {
                            paint.isDither = gradientDefinition.dither
                            paint.shader = GradientShaderFactory.create(
                                gradientDefinition,
                                left + element.gradientStartX * (right - left),
                                top + element.gradientStartY * (bottom - top),
                                left + element.gradientEndX * (right - left),
                                top + element.gradientEndY * (bottom - top),
                            )
                            canvas.drawRect(left, top, right, bottom, paint)
                            paint.shader = null
                            paint.isDither = true
                        } else when (element.kind) { ShapeKind.ELLIPSE -> canvas.drawOval(left, top, right, bottom, paint); ShapeKind.RECTANGLE -> canvas.drawRect(left, top, right, bottom, paint); ShapeKind.TRIANGLE -> canvas.drawPath(triangle, paint); ShapeKind.DIAMOND -> canvas.drawPath(diamond, paint); ShapeKind.FREEFORM -> canvas.drawPath(freeform, paint); else -> Unit }
                        if (maskCheckpoint != null) canvas.restoreToCount(maskCheckpoint)
                    }
                    paint.style = Paint.Style.STROKE; paint.color = element.colorArgb.toInt(); paint.strokeWidth = element.strokeWidth
                    if (element.strokeWidth > 0f) when (element.kind) {
                        ShapeKind.ELLIPSE -> canvas.drawOval(left, top, right, bottom, paint)
                        ShapeKind.TRIANGLE -> canvas.drawPath(triangle, paint)
                        ShapeKind.DIAMOND -> canvas.drawPath(diamond, paint)
                        ShapeKind.LINE -> canvas.drawLine(left, (top + bottom) / 2f, right, (top + bottom) / 2f, paint)
                        ShapeKind.ARROW -> { val y = (top + bottom) / 2f; canvas.drawLine(left, y, right, y, paint); canvas.drawLine(right, y, right - 28, y - 18, paint); canvas.drawLine(right, y, right - 28, y + 18, paint) }
                        ShapeKind.RECTANGLE -> canvas.drawRect(left, top, right, bottom, paint)
                        ShapeKind.FREEFORM -> canvas.drawPath(freeform, paint)
                    }
                }
                is PageElement.Image -> {
                    val destination = android.graphics.RectF(left, top, right, bottom)
                    canvas.save()
                    when (element.mask) {
                        ImageMask.RECTANGLE -> Unit
                        ImageMask.ROUNDED -> {
                            val radius = element.cornerRadius * width / page.width
                            canvas.clipPath(Path().apply { addRoundRect(destination, radius, radius, Path.Direction.CW) })
                        }
                        ImageMask.OVAL -> canvas.clipPath(Path().apply { addOval(destination, Path.Direction.CW) })
                    }
                    try { ImageAssetDecoder.drawCropped(canvas, element.assetPath, element.crop, destination, paint, page.colorManagement.highPrecision) } finally { canvas.restore() }
                }
                is PageElement.Fill -> {
                    val destination = android.graphics.RectF(left, top, right, bottom)
                    val colorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                    colorPaint.colorFilter = PorterDuffColorFilter(element.colorArgb.toInt(), PorterDuff.Mode.SRC_IN)
                    colorPaint.alpha = (element.opacity.coerceIn(0f, 1f) * 255).toInt()
                    drawFillMask(canvas, element.maskAssetPath, destination, colorPaint)
                }
                is PageElement.Link -> {
                    paint.style = Paint.Style.FILL
                    paint.color = 0xFFE7E7E7.toInt()
                    canvas.drawRoundRect(left, top, right, bottom, 18f, 18f, paint)
                    paint.color = 0xFF111111.toInt()
                    paint.textSize = 18f
                    canvas.drawText("LINK ↗", left + 20, top + 30, paint)
                    paint.textSize = 28f
                    canvas.drawText(element.title.take(72), left + 20, top + 66, paint)
                    paint.textSize = 20f
                    canvas.drawText(LinkTarget.displayDestination(element.url, 92), left + 20, top + 98, paint)
                }
            }
            canvas.restore()
            }
            }
            fun drawRasterSurface(targetLayer: InkLayer) {
                if (!includeRaster || !targetLayer.isPaintSurfaceLayer()) return
                targetLayer.rasterTileSurface?.let { reference ->
                    val small = if (preview) reducedLayerSurface(targetLayer, sourcePage.crop, width, height) else null
                    val bitmap = if (small != null) PixelTileBitmapAdapter.render(small.snapshot()) else renderRasterTileReference(
                        reference,
                        targetLayer.rasterRotationQuarterTurns,
                        sourcePage.crop,
                        width,
                        height,
                    )
                    canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    bitmap.recycle()
                    return
                }
            }
            fun drawLayerWithAlphaLock(targetLayer: InkLayer) {
                val capturedIds = targetLayer.alphaLockBaseContentIds.toSet()
                if (!applyLayerEffects || !targetLayer.alphaLock || capturedIds.isEmpty()) {
                    drawRasterSurface(targetLayer)
                    drawLayerItems(targetLayer.id)
                    return
                }
                drawRasterSurface(targetLayer)
                drawLayerItems(targetLayer.id, capturedIds)
                val currentIds = page.elements.filter { it.layerId == targetLayer.id }.mapTo(mutableSetOf(), PageElement::id)
                val addedIds = currentIds - capturedIds
                if (addedIds.isNotEmpty()) {
                    val additionsCheckpoint = canvas.saveLayer(null, null)
                    drawLayerItems(targetLayer.id, addedIds)
                    val maskCheckpoint = canvas.saveLayer(null, Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = android.graphics.BlendMode.DST_IN })
                    drawRasterSurface(targetLayer)
                    drawLayerItems(targetLayer.id, capturedIds)
                    canvas.restoreToCount(maskCheckpoint)
                    canvas.restoreToCount(additionsCheckpoint)
                }
            }
            drawLayerWithAlphaLock(layer)
            if (applyLayerEffects) layer.mask?.takeIf { it.enabled }?.surface?.let { reference ->
                val sparse = runCatching { layer.mask!!.expressed(loadMaskTileSurface(reference).snapshot()) }.getOrNull()
                    ?: return@let
                val maskCheckpoint = canvas.saveLayer(null, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    blendMode = android.graphics.BlendMode.DST_IN
                })
                // The canvas already carries the layer's map; a mask with its own goes there instead.
                maskTransforms[layer.id]?.let { mask -> (transforms[layer.id] ?: Affine2D.IDENTITY).inverted()?.let { canvas.concat((it * mask).toMatrix()) } }
                app.inkloom.engine.v5.android.MaskTileCanvasRenderer.draw(
                    sparse,
                    canvas,
                    RectF(0f, 0f, width.toFloat(), height.toFloat()),
                )
                canvas.restoreToCount(maskCheckpoint)
            }
            if (applyLayerEffects && layer.clippedToBelow) {
                val lowerLayer = lowerNode?.layer
                if (lowerLayer == null) {
                    canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                } else {
                    val maskCheckpoint = canvas.saveLayer(null, Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = android.graphics.BlendMode.DST_IN })
                    if (applyLayerEffects && includedLayerIds == null) drawNode(requireNotNull(lowerNode), null)
                    else drawLayerWithAlphaLock(lowerLayer)
                    canvas.restoreToCount(maskCheckpoint)
                }
            }
            canvas.restoreToCount(layerCheckpoint)
        }
        fun drawSiblings(nodes: List<LayerCompositingNode>) {
            var previous: LayerCompositingNode? = null
            nodes.forEach { node ->
                drawNode(node, previous)
                if (!node.layer.clippedToBelow) previous = node
            }
        }
        val visibleIds = visibleLayers.mapTo(hashSetOf()) { it.id }
        drawNode = draw@{ node, lower ->
            val layer = node.layer
            if (!layer.visible) return@draw
            if (layer.role != LayerRole.FOLDER) {
                if (layer.id in visibleIds) drawLeaf(layer, lower)
            } else {
                val save = canvas.saveLayer(null, Paint().apply {
                    alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt()
                    blendMode = if (applyLayerEffects) layer.blendMode.toBlendMode() else android.graphics.BlendMode.SRC_OVER
                })
                drawSiblings(node.children)
                layer.mask?.takeIf { it.enabled }?.surface?.let { reference ->
                    val mask = layer.mask!!.expressed(loadMaskTileSurface(reference).snapshot())
                    val checkpoint = canvas.saveLayer(null, Paint().apply { blendMode = android.graphics.BlendMode.DST_IN })
                    // A folder has no map of its own on the canvas; its mask's keys move it here.
                    maskTransforms[layer.id]?.let { canvas.concat(it.toMatrix()) }
                    app.inkloom.engine.v5.android.MaskTileCanvasRenderer.draw(mask, canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()))
                    canvas.restoreToCount(checkpoint)
                }
                if (layer.clippedToBelow) {
                    val checkpoint = canvas.saveLayer(null, Paint().apply { blendMode = android.graphics.BlendMode.DST_IN })
                    if (lower != null) drawNode(lower, null)
                    canvas.restoreToCount(checkpoint)
                }
                canvas.restoreToCount(save)
            }
        }
        // Loading one editable surface must never bake in its parent's opacity or mask.
        if (applyLayerEffects && includedLayerIds == null) drawSiblings(LayerCompositingTree.roots(page.layers))
        else visibleLayers.forEachIndexed { index, layer -> drawLeaf(layer, visibleLayers.getOrNull(index - 1)?.let(::LayerCompositingNode)) }
    }

    /** Rerender editable source, then present the saved lattice; no document raster replacement. */
    private fun drawDeformedElement(canvas: Canvas, element: PageElement, pageWidth: Float,
                                   pageHeight: Float, width: Int, height: Int) {
        val warp = requireNotNull(element.deformation)
        fun original(): PageElement = when (element) {
            is PageElement.Text -> element.copy(x = 0f, y = 0f, rotationDegrees = 0f, deformation = null)
            is PageElement.Sticky -> element.copy(x = 0f, y = 0f, rotationDegrees = 0f, deformation = null)
            is PageElement.Shape -> element.copy(x = 0f, y = 0f, rotationDegrees = 0f, deformation = null)
            is PageElement.Image -> element.copy(x = 0f, y = 0f, rotationDegrees = 0f, deformation = null)
            is PageElement.Fill -> element.copy(x = 0f, y = 0f, rotationDegrees = 0f, deformation = null)
            is PageElement.Link -> element.copy(x = 0f, y = 0f, rotationDegrees = 0f, deformation = null)
            is PageElement.Balloon -> element.copy(x = 0f, y = 0f, rotationDegrees = 0f, deformation = null)
        }
        val source = InkPage(width = element.width, height = element.height,
            layers = listOf(InkLayer(id = element.layerId, name = "Source")), elements = listOf(original()))
        val nativeWidth = kotlin.math.ceil(element.width * width / pageWidth).toInt().coerceIn(1, 4096)
        val bitmap = renderElementLayerBitmap(source, element.layerId, nativeWidth)
        try {
            val base = element.withDeformation(null)
            val vertices = FloatArray(warp.vertices.size * 2)
            warp.vertices.forEachIndexed { i, uv ->
                val point = base.contentPoint(uv.x, uv.y, pageWidth, pageHeight)
                vertices[i * 2] = point.x * width / pageWidth
                vertices[i * 2 + 1] = point.y * height / pageHeight
            }
            canvas.drawBitmapMesh(bitmap, warp.columns - 1, warp.rows - 1, vertices, 0, null, 0,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } finally { bitmap.recycle() }
    }

    /** Export counterpart of the live V5 sparse-tile projection. */
    private fun drawV5RasterProjectionIfCompatible(
        canvas: Canvas,
        sourcePage: InkPage,
        projectedPage: InkPage,
        visibleLayers: List<InkLayer>,
        width: Int,
        height: Int,
        includedLayerIds: Set<String>?,
        includedContentIds: Set<String>?,
        includeRaster: Boolean,
        applyLayerEffects: Boolean,
        transforms: Map<String, Affine2D> = emptyMap(),
        maskTransforms: Map<String, Affine2D> = emptyMap(),
        preview: Boolean = false,
    ): Boolean {
        if (!includeRaster || !applyLayerEffects) return false
        if (includedLayerIds != null || includedContentIds != null) return false
        val through = projectedPage.layers.any { it.role == LayerRole.FOLDER && it.passThrough }
        val hasAdjustments = projectedPage.layers.any {
            it.role == LayerRole.ADJUSTMENT && it.visible && it.adjustment != null
        }
        val hasElements = projectedPage.elements.any { element -> visibleLayers.any { it.id == element.layerId } }
        // Layer property effects are pixel work, like the compositor-only blend modes.
        val customBlend = projectedPage.layers.any { it.blendMode.requiresPixelCompositor || it.hasPropertyEffects() }
        if (hasElements && !through && !hasAdjustments && !customBlend) return false
        val rasterLayers = visibleLayers.filter { layer ->
            layer.isPaintSurfaceLayer() && layer.rasterTileSurface != null
        }
        if (rasterLayers.isEmpty() && (!hasElements || (!through && !hasAdjustments && !customBlend))) return false
        if (rasterLayers.any { it.mask?.enabled == true && it.mask.surface == null }) return false

        val surfaces = rasterLayers.map { layer ->
            layer to renderRasterLayerSurface(sourcePage, layer.id, width, preview)
        }
        val first = surfaces.firstOrNull()?.second ?: PixelTileSurface(width, height)
        if (surfaces.any { (_, surface) ->
                surface.logicalWidth != first.logicalWidth || surface.logicalHeight != first.logicalHeight ||
                    surface.tileSize != first.tileSize || surface.pixelFormat != first.pixelFormat
            }) return false
        val projection = PixelGroupProjectionCache(
            width = first.logicalWidth,
            height = first.logicalHeight,
            tileSize = first.tileSize,
            format = first.pixelFormat,
            surfaceId = "export-raster-projection-${sourcePage.id}-$width",
        )
        val rasterInputs = surfaces.associate { (layer, surface) -> layer.id to PixelLayerProjectionInput(layer.id, surface.snapshot()) }
        fun exportEffects(layer: InkLayer) = PixelLayerEffects.of(layer.propertyEffects, projectedPage.dpi,
            first.logicalWidth / projectedPage.width.coerceAtLeast(1f))
        val contentCache = if (hasElements) LayerContentProjectionCache(first.logicalWidth, first.logicalHeight, first.tileSize, first.pixelFormat) else null
        contentCache?.beginFrame()
        val inputs = try { visibleLayers.associate { layer ->
            val raw = rasterInputs[layer.id]
            val ids = projectedPage.elements.filter { it.layerId == layer.id }.mapTo(hashSetOf()) { it.id }
            val captured = layer.alphaLockBaseContentIds.toSet().takeIf { layer.alphaLock && it.isNotEmpty() }
            val base = if (hasElements && ids.isNotEmpty()) renderElementLayerBitmap(sourcePage, layer.id, width, captured) else null
            val additions = if (hasElements && captured != null && (ids - captured).isNotEmpty())
                renderElementLayerBitmap(sourcePage, layer.id, width, ids - captured) else null
            val composed = try { contentCache?.resolve(layer.id, raw, base, additions, captured != null) }
                finally { base?.recycle(); additions?.recycle() }
            val unmoved = if (composed != null) PixelLayerProjectionInput(layer.id, composed)
                else raw ?: PixelLayerProjectionInput(layer.id, projection.emptySnapshot)
            val content = transforms[layer.id]?.let { matrix ->
                unmoved.copy(pixels = LayerMotionRaster.transform(unmoved.pixels, matrix, projectedPage.pixelArt).snapshot()) } ?: unmoved
            layer.id to content.copy(opacity = layer.opacity, blendMode = layer.blendMode.toPixelBlendMode(),
                colorReplacement = layer.colorReplacement, effects = exportEffects(layer), textureOverlay = layer.textureOverlayStrength,
                mask = layer.mask?.takeIf(LayerMask::enabled)?.let { mask ->
                    mask.surface?.let { mask.expressed(loadMaskTileSurface(it).snapshot()) } }
                    ?.let { expressed -> maskTransforms[layer.id]?.let { MaskMotionRaster.transform(expressed, it) } ?: expressed },
                clipToBaseBelow = layer.clippedToBelow)
        } } finally { contentCache?.endFrame() }
        val visibleIds = visibleLayers.mapTo(hashSetOf()) { it.id }
        val nodes = LayerCompositingTree.project<PixelProjectionNode>(projectedPage.layers,
            paint = { layer -> if (layer.role == LayerRole.ADJUSTMENT && layer.adjustment != null)
                PixelProjectionNode.Adjustment(layer.id, layer.adjustment, layer.opacity, layer.blendMode.toPixelBlendMode(),
                    layer.mask?.takeIf { it.enabled }?.let { mask ->
                        mask.surface?.let { mask.expressed(loadMaskTileSurface(it).snapshot()) } },
                    layer.id in visibleIds, layer.clippedToBelow)
            else PixelProjectionNode.Paint((inputs[layer.id] ?: PixelLayerProjectionInput(layer.id,
                projection.emptySnapshot, opacity = layer.opacity, clipToBaseBelow = layer.clippedToBelow))
                .copy(visible = layer.id in visibleIds)) },
            group = { layer, children -> PixelProjectionNode.Group(layer.id, children, layer.opacity,
                layer.blendMode.toPixelBlendMode(),
                layer.mask?.takeIf { it.enabled }?.let { mask ->
                    mask.surface?.let { mask.expressed(loadMaskTileSurface(it).snapshot()) } }
                    ?.let { expressed -> maskTransforms[layer.id]?.let { MaskMotionRaster.transform(expressed, it) } ?: expressed },
                layer.clippedToBelow, visible = layer.visible, passThrough = layer.passThrough, effects = exportEffects(layer)) })
        val update = projection.update(nodes)
        PixelTileCanvasRenderer().use { renderer ->
            renderer.draw(canvas, update.snapshot, RectF(0f, 0f, width.toFloat(), height.toFloat()))
        }
        v5RasterProjectionExportCount++
        return true
    }

    private fun rotateQuarterTurns(source: Bitmap?, quarterTurns: Int): Bitmap? {
        source ?: return null
        val turns = quarterTurns.mod(4)
        if (turns == 0) return source
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { postRotate(turns * 90f) }, true)
        if (rotated !== source) source.recycle()
        return rotated
    }

    private fun cropBackground(source: Bitmap?, cropValue: PageCrop, targetWidth: Int): Bitmap? {
        source ?: return null
        val crop = PageCropTransform.normalized(cropValue)
        if (crop == PageCrop()) return source
        val left = (crop.left * source.width).toInt().coerceIn(0, source.width - 1)
        val top = (crop.top * source.height).toInt().coerceIn(0, source.height - 1)
        val right = (crop.right * source.width).toInt().coerceIn(left + 1, source.width)
        val bottom = (crop.bottom * source.height).toInt().coerceIn(top + 1, source.height)
        val cropped = Bitmap.createBitmap(source, left, top, right - left, bottom - top)
        if (cropped !== source) source.recycle()
        val scaledHeight = (cropped.height * targetWidth.toFloat() / cropped.width).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(cropped, targetWidth, scaledHeight, true)
        if (scaled !== cropped) cropped.recycle()
        return scaled
    }

    /** Everything a layer read by [renderRasterLayerSurface] depends on. */
    private data class PreloadedLayerKey(
        val layerId: String,
        val reference: RasterTileSurfaceRef?,
        val rotationQuarterTurns: Int,
        val crop: PageCrop,
        val pageWidth: Float,
        val pageHeight: Float,
        val width: Int,
        val pixelFormat: app.inkloom.engine.v5.surface.PixelTileFormat,
    ) {
        companion object {
            fun of(page: InkPage, layer: InkLayer, width: Int) = PreloadedLayerKey(layer.id, layer.rasterTileSurface,
                layer.rasterRotationQuarterTurns.mod(4), page.crop, page.width, page.height, width, page.pixelFormat())
        }
    }

    private companion object {
        /** The longer side of the picture a layer's content is looked for in. */
        private const val CONTENT_SEARCH_SIZE = 192
        /** Layers read ahead for the page about to open; see [preloadRasterLayers]. */
        val preloadedLayers = HashMap<PreloadedLayerKey, PixelTileSurface>()

        const val PDF_TEXT_INDEX_VERSION = 1
        const val PDF_LINK_INDEX_VERSION = 1
        const val MAX_PDF_TEXT_CHARACTERS_PER_PAGE = 1_000_000
        const val MAX_PDF_TEXT_BLOCKS_PER_PAGE = 20_000
        const val MAX_PDF_BOUNDS_PER_BLOCK = 4_096
        const val MAX_PDF_BOUNDS_LOOKUPS_PER_PAGE = 512
        const val MAX_PDF_SEARCH_NEEDLE_CHARACTERS = 128
        const val MAX_PDF_GOTO_LINKS_PER_PAGE = 512
        const val MAX_PDF_BOUNDS_PER_LINK = 16
    }

    /**
     * [copyAsset] for an image. A CMYK JPEG opens as RGB through its own profile (or Preferences'
     * CMYK profile), converted on opening, kept beside the original as a PNG.
     */
    private fun copyImageAsset(uri: Uri, extension: String): File {
        val asset = copyAsset(uri, extension)
        val head = asset.inputStream().use { input -> ByteArray(minOf(asset.length(), 65_536L).toInt()).also { input.read(it) } }
        if (head.size < 4 || head[0] != 0xFF.toByte() || head[1] != 0xD8.toByte()) return asset
        val bytes = asset.readBytes()
        if (!CmykJpegReader.isFourComponent(bytes)) return asset
        val converted = File(directory, "${asset.nameWithoutExtension}-rgb.png")
        if (converted.exists()) return converted
        val image = CmykJpegReader.read(bytes) ?: return asset
        val rgb = app.inkloom.color.ColorDefaults.cmykToRgb(image.inks, image.profile)
        val pixels = IntArray(image.width * image.height) { p ->
            if (rgb != null) (0xFF shl 24) or ((rgb[p * 3].toInt() and 255) shl 16) or ((rgb[p * 3 + 1].toInt() and 255) shl 8) or (rgb[p * 3 + 2].toInt() and 255)
            else CmykInks.plainRgb(image.inks, p * 4)
        }
        val bitmap = android.graphics.Bitmap.createBitmap(pixels, image.width, image.height, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            val temporary = File(directory, ".${System.nanoTime()}.png.tmp")
            try {
                temporary.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
                check(temporary.renameTo(converted)) { "Could not retain converted image" }
            } finally { temporary.delete() }
        } finally { bitmap.recycle() }
        return converted
    }

    /** Copies a sound or movie into the document assets (content-addressed, so a repeat import shares it); its path. */
    fun importMediaAsset(uri: Uri, extension: String): String = copyAsset(uri, extension).absolutePath

    /** Where decoded movie frames are cached; they are made again whenever they are missing. */
    internal val mediaCacheDirectory: File get() = File(context.cacheDir, "media-frames").apply { mkdirs() }

    private fun copyAsset(uri: Uri, extension: String, checkCancelled: () -> Unit = {}): File {
        val digest = MessageDigest.getInstance("SHA-256")
        val temporary = File(directory, ".${System.nanoTime()}.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input -> temporary.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    checkCancelled()
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count); output.write(buffer, 0, count)
                }
            } } ?: error("Selected asset is unreadable")
            checkCancelled()
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            val target = File(directory, "$hash.${extension.lowercase().filter(Char::isLetterOrDigit).ifBlank { "asset" }}")
            if (target.exists()) temporary.delete() else check(temporary.renameTo(target)) { "Could not retain imported asset" }
            return target
        } finally { temporary.delete() }
    }

}

private data class PdfDestinationPage(
    val id: String,
    val width: Float,
    val height: Float,
    val rotationQuarterTurns: Int = 0,
)

private data class PdfPageIndexUpdate(
    val textBlocks: List<PdfTextBlock>,
    val gotoLinks: List<PdfGotoLink>,
)
