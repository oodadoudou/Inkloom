package app.inkloom.document

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.inkloom.document.clip.ClipAlphaSource
import app.inkloom.document.clip.ClipArgbSource
import app.inkloom.document.clip.ClipExportPlanner
import app.inkloom.document.clip.ClipExportSource
import app.inkloom.document.clip.ClipLayerPlan
import app.inkloom.document.clip.ClipWriter
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import java.io.File

/**
 * A page as a Clip Studio Paint `.clip`, from the CSP-made template in the app's assets. Layers
 * are rendered one at a time at export size, like the PSD export; see [ClipExportPlanner] for
 * what stays CSP structure and what is flattened into pixels.
 */
internal class ClipPageExport(private val context: Context, private val assets: DocumentAssetService) {
    fun export(page: InkPage, uri: Uri, options: PageRasterExportOptions, width: Int, height: Int) {
        val dpi = (page.dpi.takeIf { it.isFinite() && it > 0f } ?: 72f) * width / PageCropTransform.visibleWidth(page).coerceAtLeast(1f)
        val plan = ClipExportPlanner.plan(page, width, height, dpi, options.includeBackground)
        val template = File.createTempFile("clip-template-", ".clip", context.cacheDir)
        try {
            context.assets.open(TEMPLATE).use { input -> template.outputStream().use { input.copyTo(it) } }
            context.contentResolver.openOutputStream(uri)?.use { output ->
                ClipWriter(template, context.cacheDir).write(plan, Source(page, width, height, options), output)
            } ?: error("Could not open artwork destination")
        } finally { template.delete() }
    }

    private inner class Source(private val page: InkPage, private val width: Int, private val height: Int,
                               private val options: PageRasterExportOptions) : ClipExportSource {
        override fun pixels(layer: ClipLayerPlan): ClipArgbSource {
            if (layer.source.role == LayerRole.BACKGROUND) return background(width, height) ?: ClipArgbSource { _, rows, w, out -> out.fill(0, 0, rows * w) }
            // Rendered alone at full opacity; expression colour and what CSP cannot model stay in the pixels,
            // while the effects and layer colour the plan writes as CSP properties are left out.
            val isolated = layer.source.copy(parentId = null, visible = true, opacity = 1f, blendMode = LayerBlendMode.NORMAL,
                clippedToBelow = false, mask = null, alphaLock = false, draft = false,
                borderEffect = if (layer.effects != null) null else layer.source.borderEffect,
                toneEffect = if (layer.effectTone) null else layer.source.toneEffect,
                colorReplacement = if (layer.layerColor != null) null else layer.source.colorReplacement)
            // A folder written flat is drawn with everything inside it.
            val inside = if (layer.source.role == LayerRole.FOLDER) layersInside(page.layers, layer.source.id) else emptyList()
            return argb(assets.renderPageCompositeSurface(page.copy(layers = inside + isolated), width, height))
        }

        override fun mask(layer: ClipLayerPlan): ClipAlphaSource? {
            val mask = layer.source.mask ?: return null
            val surface = mask.surface ?: return null
            return alpha(mask.expressed(assets.loadMaskTileSurface(surface).snapshot()), height)
        }

        override fun preview(width: Int, height: Int): ClipArgbSource {
            val layers = argb(assets.renderPageCompositeSurface(page, width, height))
            val under = if (options.includeBackground && page.layers.firstOrNull { it.role == LayerRole.BACKGROUND }?.visible != false)
                background(width, height) else null
            if (under == null) return layers
            return ClipArgbSource { top, rows, w, out ->
                val below = IntArray(rows * w)
                under.readRows(top, rows, w, below); layers.readRows(top, rows, w, out)
                for (i in 0 until rows * w) out[i] = app.inkloom.document.clip.ClipPreview.over(out[i], below[i])
            }
        }

        /** A patterned, PDF or image page background drawn on its own; null for plain paper. */
        private fun background(width: Int, height: Int): ClipArgbSource? {
            val paper = page.background as? PageBackground.Paper
            if (paper != null && paper.pattern == PaperPattern.PLAIN) return null
            val file = File.createTempFile("clip-paper-", ".png", context.cacheDir)
            val bitmap = try {
                assets.exportPagePng(page.copy(layers = page.layers.filter { it.role == LayerRole.BACKGROUND }.map { it.copy(visible = true) },
                    elements = emptyList()), Uri.fromFile(file),
                    PageRasterExportOptions(width, height, includeBackground = true, format = RasterFileFormat.PNG))
                BitmapFactory.decodeFile(file.path) ?: error("Could not render the page background")
            } finally { file.delete() }
            return bitmap(bitmap)
        }
    }

    private fun bitmap(bitmap: Bitmap): ClipArgbSource {
        val row = IntArray(bitmap.width)
        return ClipArgbSource { top, rows, width, out ->
            for (y in 0 until rows) {
                if (top + y >= bitmap.height) { out.fill(0, y * width, (y + 1) * width); continue }
                bitmap.getPixels(row, 0, bitmap.width, 0, top + y, bitmap.width, 1)
                for (x in 0 until width) out[y * width + x] = if (x < bitmap.width) premultiply(row[x]) else 0
            }
        }
    }

    private companion object {
        const val TEMPLATE = "clip/blank_template.clip"

        fun argb(snapshot: PixelTileSurfaceSnapshot): ClipArgbSource = ClipArgbSource { top, rows, width, out ->
            require(width == snapshot.logicalWidth && top + rows <= snapshot.logicalHeight)
            if (snapshot.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) {
                snapshot.copyPremultipliedPixels(PixelRect(0, top, width, top + rows), out)
            } else for (y in 0 until rows) for (x in 0 until width) out[y * width + x] = snapshot.pixelAt(x, top + y)
        }

        /** The mask at export size; a mask stored at another size is sampled to it, as in the PSD export. */
        fun alpha(mask: MaskTileSurfaceSnapshot, height: Int): ClipAlphaSource = ClipAlphaSource { top, rows, width, out ->
            if (mask.logicalWidth == width && mask.logicalHeight == height) {
                mask.copyAlpha(PixelRect(0, top, width, top + rows), out, 0, width)
            } else for (y in 0 until rows) {
                val sy = (top + y) * mask.logicalHeight / height
                for (x in 0 until width) out[y * width + x] = mask.alphaAt(x * mask.logicalWidth / width, sy).toByte()
            }
        }

        fun premultiply(p: Int): Int {
            val a = p ushr 24
            if (a == 255 || a == 0) return if (a == 0) 0 else p
            return (a shl 24) or ((p ushr 16 and 255) * a / 255 shl 16) or ((p ushr 8 and 255) * a / 255 shl 8) or ((p and 255) * a / 255)
        }
    }
}
