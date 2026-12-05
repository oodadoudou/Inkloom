package app.inkloom.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkDocument
import app.inkloom.document.PrintLayout
import app.inkloom.document.PrintSettings
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * CSP's File > Print through Android's print framework. The pages are first written as Inkloom's print
 * PDF (range, marks and output colour as the PDF export), then each is drawn on the chosen paper at
 * actual size, scaled or fitted ([PrintLayout]).
 */
internal class InkloomPrintAdapter(
    private val context: Context,
    private val assets: DocumentAssetService,
    private val document: InkDocument,
    private val settings: PrintSettings,
) : PrintDocumentAdapter() {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var source: File? = null
    private var attributes: PrintAttributes? = null

    override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?) {
        attributes = new
        worker.execute {
            runCatching {
                val file = source ?: File.createTempFile("print-", ".pdf", context.cacheDir).also { file ->
                    file.outputStream().use { assets.exportPdf(document, it, settings.pdf) }
                    source = file
                }
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } }
            }.onSuccess { count -> main.post {
                if (cancel.isCanceled) callback.onLayoutCancelled()
                else callback.onLayoutFinished(PrintDocumentInfo.Builder("${document.title}.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(count).build(), old != new)
            } }.onFailure { main.post { callback.onLayoutFailed(it.message) } }
        }
    }

    override fun onWrite(pages: Array<out PageRange>, destination: ParcelFileDescriptor, cancel: CancellationSignal, callback: WriteResultCallback) {
        val file = source ?: return callback.onWriteFailed("Nothing to print")
        val paper = attributes ?: return callback.onWriteFailed("No paper chosen")
        worker.execute {
            runCatching {
                val printed = PrintedPdfDocument(context, paper)
                try {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { renderer ->
                        for (index in 0 until renderer.pageCount) {
                            if (cancel.isCanceled) return@use
                            if (pages.none { index in it.start..it.end } && pages.none { it == PageRange.ALL_PAGES }) continue
                            val page = printed.startPage(index)
                            drawPage(renderer, index, page.canvas, page.info.pageWidth.toFloat(), page.info.pageHeight.toFloat())
                            printed.finishPage(page)
                        }
                    } }
                    FileOutputStream(destination.fileDescriptor).use(printed::writeTo)
                } finally { printed.close() }
            }.onSuccess { main.post { if (cancel.isCanceled) callback.onWriteCancelled() else callback.onWriteFinished(pages) } }
                .onFailure { main.post { callback.onWriteFailed(it.message) } }
        }
    }

    private fun drawPage(renderer: PdfRenderer, index: Int, canvas: android.graphics.Canvas, paperWidth: Float, paperHeight: Float) {
        renderer.openPage(index).use { source ->
            val box = PrintLayout.place(source.width.toFloat(), source.height.toFloat(), paperWidth, paperHeight, settings.size, settings.scalePercent)
            // Rendered at the print resolution, within what a page bitmap may hold.
            val scale = minOf(settings.pdf.dpi / 72f, MAX_SIDE / maxOf(source.width, source.height).toFloat())
            val bitmap = Bitmap.createBitmap((source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.WHITE)
                source.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                canvas.drawBitmap(bitmap, Rect(0, 0, bitmap.width, bitmap.height), RectF(box.left, box.top, box.left + box.width, box.top + box.height),
                    android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            } finally { bitmap.recycle() }
        }
    }

    override fun onFinish() {
        worker.execute { source?.delete(); source = null }
        worker.shutdown()
    }

    companion object {
        private const val MAX_SIDE = 4096f

        fun print(context: Context, assets: DocumentAssetService, document: InkDocument, settings: PrintSettings) {
            val manager = requireNotNull(context.getSystemService(PrintManager::class.java)) { "Printing is not available" }
            manager.print(document.title.ifBlank { "Inkloom" }, InkloomPrintAdapter(context, assets, document, settings), null)
        }
    }
}
