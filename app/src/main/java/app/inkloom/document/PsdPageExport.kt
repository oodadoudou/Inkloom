package app.inkloom.document

import android.content.Context
import android.net.Uri
import app.inkloom.engine.v5.composite.ExtendedSrgb
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import java.io.OutputStream

/** Photoshop blend keys of Inkloom's blend modes; CSP's glow modes have none. */
internal val PSD_BLEND_KEYS = mapOf(LayerBlendMode.NORMAL to "norm", LayerBlendMode.MULTIPLY to "mul ", LayerBlendMode.SCREEN to "scrn",
    LayerBlendMode.ADD to "lddg", LayerBlendMode.OVERLAY to "over", LayerBlendMode.DARKEN to "dark", LayerBlendMode.LIGHTEN to "lite",
    LayerBlendMode.COLOR_DODGE to "div ", LayerBlendMode.COLOR_BURN to "idiv", LayerBlendMode.HARD_LIGHT to "hLit",
    LayerBlendMode.SOFT_LIGHT to "sLit", LayerBlendMode.DIFFERENCE to "diff", LayerBlendMode.EXCLUSION to "smud", LayerBlendMode.HUE to "hue ",
    LayerBlendMode.SATURATION to "sat ", LayerBlendMode.COLOR to "colr", LayerBlendMode.LUMINOSITY to "lum ", LayerBlendMode.LINEAR_BURN to "lbrn",
    LayerBlendMode.SUBTRACT to "fsub", LayerBlendMode.DIVIDE to "fdiv", LayerBlendMode.VIVID_LIGHT to "vLit", LayerBlendMode.LINEAR_LIGHT to "lLit",
    LayerBlendMode.PIN_LIGHT to "pLit", LayerBlendMode.HARD_MIX to "hMix", LayerBlendMode.DARKER_COLOR to "dkCl", LayerBlendMode.LIGHTER_COLOR to "lgCl")

/** CSP's glow modes: Photoshop's dodge keys with `tsly` off, as CSP itself writes them. */
internal val PSD_GLOW_KEYS = mapOf(LayerBlendMode.GLOW_DODGE to "div ", LayerBlendMode.ADD_GLOW to "lddg")

internal fun psdBlendKey(mode: LayerBlendMode): String = PSD_BLEND_KEYS[mode] ?: PSD_GLOW_KEYS.getValue(mode)

/** The blend mode of a PSD key; `tsly` off turns the dodge keys into glow modes. Unknown keys blend normally. */
internal fun psdBlendMode(key: String, transparencyShapes: Boolean): LayerBlendMode =
    (if (transparencyShapes) null else PSD_GLOW_KEYS.entries.firstOrNull { it.value == key }?.key)
        ?: PSD_BLEND_KEYS.entries.firstOrNull { it.value == key }?.key ?: LayerBlendMode.NORMAL

/**
 * One layer rendered on its own at export size: no parent, opacity, blend, clipping or mask, and its
 * layer colour only with [keepLayerColor]. A folder is drawn with everything inside it, its own properties applied.
 */
internal fun DocumentAssetService.renderIsolatedLayer(page: InkPage, layer: InkLayer, width: Int, height: Int,
                                                      keepLayerColor: Boolean = false): PixelTileSurfaceSnapshot {
    val isolated = layer.copy(parentId = null, visible = true, opacity = 1f, blendMode = LayerBlendMode.NORMAL,
        clippedToBelow = false, mask = null, colorReplacement = if (keepLayerColor) layer.colorReplacement else null, alphaLock = false, draft = false)
    val inside = if (layer.role == LayerRole.FOLDER) layersInside(page.layers, layer.id) else emptyList()
    return renderPageCompositeSurface(page.copy(layers = inside + isolated), width, height)
}

/**
 * A page as PSD or PSB: layers, folders, names, opacity, blend modes, visibility, locks, colour
 * labels, open/closed groups, clipping, masks and curves/levels adjustment layers, in RGB or grey at 8 or 16 bits; monochrome is a flat 1-bit Bitmap file. Records go
 * bottom to top, each group as divider, children, folder record. One layer is rendered and
 * spooled at a time. 16-bit samples come straight from high-precision layers.
 */
/**
 * The profile a layered RGB or grey PSD embeds: layers keep their own numbers, which are in the
 * page's assigned profile (or sRGB), and the file says so. That profile is RGB, so a grey file
 * carries none, as with PNG and TIFF.
 */
internal fun layeredPsdProfile(page: InkPage, options: PageRasterExportOptions, format: PsdFormat): ByteArray? =
    page.colorManagement.assignedProfile?.takeIf { options.embedProfile && format.mode == PsdColorMode.RGB }
        ?.let(app.inkloom.color.IccColorPipeline::profile)

internal class PsdPageExport(private val context: Context, private val assets: DocumentAssetService) {
    fun export(page: InkPage, uri: Uri, options: PageRasterExportOptions, width: Int, height: Int) {
        val format = PsdFormat.of(options.format, options.colorMode, options.deepColor)
        val dpi = outputDpi(page, width)
        context.contentResolver.openOutputStream(uri)?.use { output ->
            if (format.mode == PsdColorMode.BITMAP) writeBitmap(output, page, options, width, height, format, dpi)
            else writeLayers(output, page, options, width, height, format, dpi)
        } ?: error("Could not open artwork destination")
    }

    private fun writeBitmap(output: OutputStream, page: InkPage, options: PageRasterExportOptions, width: Int, height: Int, format: PsdFormat, dpi: Float) {
        val argb = IntArray(width)
        compositeRows(page, width, height, options.includeBackground, deep = false) { rows ->
            val source = rows as PsdRows.Argb8
            PsdBitmapWriter.write(output, width, height, format.large, dpi, context.cacheDir) { y, row ->
                source.fill(y, argb); argb.copyInto(row)
                ExportColorConversion.applyTo(row, y, ExportColorMode.MONOCHROME, options.monochrome, dpi)
            }
        }
    }

    private fun writeLayers(output: OutputStream, page: InkPage, options: PageRasterExportOptions, width: Int, height: Int, format: PsdFormat, dpi: Float) {
        if (format.mode == PsdColorMode.CMYK) return writeCmykLayers(output, page, options, width, height, format, dpi)
        val selected = page.layers.filter { it.role != LayerRole.BACKGROUND }
        require(selected.isNotEmpty())
        val deep = format.depth == 16
        val profile = layeredPsdProfile(page, options, format)
        PsdStreamWriter(width, height, context.cacheDir, format, dpi, profile).use { psd ->
            if (options.includeBackground) {
                val paper = page.copy(layers = page.layers.filter { it.role == LayerRole.BACKGROUND }, elements = emptyList())
                compositeRows(paper, width, height, true, deep) { rows -> psd.addLayer(fullLayer(PsdLayerOrder.PAPER, width, height), rows, null) }
            }
            appendTree(psd, page, width, height) { layer -> appendPixels(psd, page, layer, width, height, deep) }
            compositeRows(page, width, height, options.includeBackground, deep) { rows -> psd.finish(output, rows) }
        }
    }

    /**
     * CSP's CMYK Color as a layered PSD/PSB: every layer, the paper and the merged image go through
     * the page's CMYK profile (or Preferences'), each keeping its own transparency.
     */
    private fun writeCmykLayers(output: OutputStream, page: InkPage, options: PageRasterExportOptions, width: Int, height: Int, format: PsdFormat, dpi: Float) {
        require(page.layers.any { it.role != LayerRole.BACKGROUND })
        val profile = (page.colorManagement.cmykProfile?.let(app.inkloom.color.IccColorPipeline::profile) ?: app.inkloom.color.ColorDefaults.cmykBytes())
            ?: error("Select a CMYK profile in Color management or in Preferences before CMYK export")
        require(app.inkloom.color.NativeColorManagement.profileKind(profile) == 2) { "CMYK output requires a CMYK ICC profile" }
        app.inkloom.color.IccColorPipeline(page.colorManagement, cmykProfile = profile).use { pipeline ->
            val inks = CmykRowConverter(pipeline)
            PsdStreamWriter(width, height, context.cacheDir, format, dpi, profile.takeIf { options.embedProfile }).use { psd ->
                if (options.includeBackground) {
                    val paper = page.copy(layers = page.layers.filter { it.role == LayerRole.BACKGROUND }, elements = emptyList())
                    assets.withPageLinearRows(paper, width, height, true) { row ->
                        psd.addLayer(fullLayer(PsdLayerOrder.PAPER, width, height), PsdRows.Cmyka8 { y, out -> inks.fromStraight(row(y), width, out) }, null)
                    }
                }
                appendTree(psd, page, width, height) { layer ->
                    val pixels = assets.renderIsolatedLayer(page, layer, width, height, keepLayerColor = true)
                    val bounds = app.inkloom.engine.v5.tools.selectionContentBounds(pixels) ?: PixelRect(0, 0, 1, 1)
                    psd.addLayer(pixelRecord(layer, bounds, width, height), PsdRows.Cmyka8 { y, out ->
                        inks.fromPremultiplied(bounds.width, out) { x -> pixels.linearPixelAt(bounds.left + x, bounds.top + y) }
                    }, maskRows(layer, width, height))
                }
                assets.withPageLinearRows(page, width, height, options.includeBackground) { row ->
                    psd.finish(output, PsdRows.Cmyka8 { y, out -> inks.fromStraight(row(y), width, out) })
                }
            }
        }
    }

    /** Bottom to top; a group is its divider, its children, then its folder record. */
    private fun appendTree(psd: PsdStreamWriter, page: InkPage, width: Int, height: Int, pixelLayer: (InkLayer) -> Unit) {
        val selected = page.layers.filter { it.role != LayerRole.BACKGROUND }
        run {
            fun append(parent: String?) { selected.filter { it.parentId == parent }.forEach { layer ->
                // PSD has no layer properties: a folder with its own is written as one layer of what it shows.
                if (layer.role == LayerRole.FOLDER && !layer.hasFolderProperties()) {
                    psd.addLayer(PsdRasterCodec.Layer(PsdRasterCodec.GROUP_DIVIDER, section = 3, visible = layer.visible), null, null)
                    append(layer.id)
                    // Group masks are kept as mask channels on the folder record.
                    psd.addLayer(PsdRasterCodec.Layer(layer.name, blend = if (layer.passThrough) "pass" else psdBlendKey(layer.blendMode),
                        opacity = (layer.opacity * 255).toInt(), visible = layer.visible, clipped = layer.clippedToBelow,
                        section = if (layer.collapsed) 2 else 1, locked = layer.locked, colorLabel = PsdRasterCodec.labelIndex(layer.paletteColor),
                        maskTop = 0, maskLeft = 0, maskWidth = width, maskHeight = height, maskEnabled = layer.mask?.enabled != false), null, maskRows(layer, width, height))
                } else if (layer.role == LayerRole.ADJUSTMENT) appendAdjustment(psd, layer, width, height)
                else pixelLayer(layer)
            } }
            append(null)
        }
    }

    private fun pixelRecord(layer: InkLayer, bounds: PixelRect, width: Int, height: Int) =
        PsdRasterCodec.Layer(layer.name, bounds.top, bounds.left, bounds.width, bounds.height,
            psdBlendKey(layer.blendMode), (layer.opacity * 255).toInt(), layer.visible, layer.clippedToBelow,
            maskTop = 0, maskLeft = 0, maskWidth = width, maskHeight = height, maskEnabled = layer.mask?.enabled != false,
            locked = layer.locked, alphaLock = layer.alphaLock, transparencyShapes = layer.blendMode !in PSD_GLOW_KEYS,
            colorLabel = PsdRasterCodec.labelIndex(layer.paletteColor))

    private fun appendPixels(psd: PsdStreamWriter, page: InkPage, layer: InkLayer, width: Int, height: Int, deep: Boolean) {
        val pixels = assets.renderIsolatedLayer(page, layer, width, height, keepLayerColor = true)
        val bounds = app.inkloom.engine.v5.tools.selectionContentBounds(pixels) ?: PixelRect(0, 0, 1, 1)
        val record = pixelRecord(layer, bounds, width, height)
        val rows = if (deep && pixels.pixelFormat.isHighPrecision) PsdRows.Rgba16 { y, row ->
            for (x in 0 until bounds.width) wideSample(pixels, bounds.left + x, bounds.top + y, row, x)
        } else PsdRows.Argb8 { y, row -> for (x in 0 until bounds.width) row[x] = straight(pixels.pixelAt(bounds.left + x, bounds.top + y)) }
        psd.addLayer(record, rows, maskRows(layer, width, height))
    }

    /** Curves or levels with no pixels of their own; the mask, when there is one, covers the canvas. */
    private fun appendAdjustment(psd: PsdStreamWriter, layer: InkLayer, width: Int, height: Int) {
        val mask = maskRows(layer, width, height)
        val side = if (mask == null) 0 else 1
        psd.addLayer(PsdRasterCodec.Layer(layer.name, blend = psdBlendKey(layer.blendMode), opacity = (layer.opacity * 255).toInt(),
            visible = layer.visible, clipped = layer.clippedToBelow, locked = layer.locked, colorLabel = PsdRasterCodec.labelIndex(layer.paletteColor),
            adjustment = layer.adjustment, maskTop = 0, maskLeft = 0, maskWidth = width * side, maskHeight = height * side,
            maskEnabled = layer.mask?.enabled != false), null, mask)
    }

    private fun maskRows(layer: InkLayer, width: Int, height: Int): ((Int, ByteArray) -> Unit)? {
        val source = layer.mask?.surface?.let { assets.loadMaskTileSurface(it).snapshot() } ?: return null
        val alpha = requireNotNull(layer.mask).expressed(source)
        return { y, row -> for (x in 0 until width) row[x] = alpha.alphaAt(x * alpha.logicalWidth / width, y * alpha.logicalHeight / height).toByte() }
    }

    /**
     * The page's composited rows as 8-bit ARGB or 16-bit samples, in the same numbers as the layers
     * (the assigned profile's, or sRGB), so the merged image and the layers agree with the file's profile.
     */
    private fun <T> compositeRows(page: InkPage, width: Int, height: Int, background: Boolean, deep: Boolean, block: (PsdRows) -> T): T =
        app.inkloom.color.IccColorPipeline(app.inkloom.color.PageColorManagement(highPrecision = page.colorManagement.highPrecision)).use { pipeline ->
            assets.withPageLinearRows(page, width, height, background) { row ->
                val converted = FloatArray(width * 4)
                fun convert(y: Int) = pipeline.convert(row(y), converted)
                block(if (deep) PsdRows.Rgba16 { y, out ->
                    convert(y); for (i in 0 until width * 4) out[i] = (converted[i].coerceIn(0f, 1f) * 65535f + .5f).toInt().toShort()
                } else PsdRows.Argb8 { y, out ->
                    convert(y)
                    for (x in 0 until width) {
                        fun b(i: Int) = (converted[x * 4 + i].coerceIn(0f, 1f) * 255 + .5f).toInt()
                        out[x] = (b(3) shl 24) or (b(0) shl 16) or (b(1) shl 8) or b(2)
                    }
                })
            }
        }

    private companion object {
        fun fullLayer(name: String, width: Int, height: Int) =
            PsdRasterCodec.Layer(name, 0, 0, width, height, maskTop = 0, maskLeft = 0, maskWidth = width, maskHeight = height)

        /** Pixels per inch of the exported image: the page's dpi scaled to the export width. */
        fun outputDpi(page: InkPage, width: Int): Float {
            val visible = PageCropTransform.visibleWidth(page).coerceAtLeast(1f)
            return (page.dpi.takeIf { it.isFinite() && it > 0f } ?: 72f) * width / visible
        }

        /** A high-precision pixel as straight sRGB-encoded 16-bit samples. */
        fun wideSample(pixels: PixelTileSurfaceSnapshot, x: Int, y: Int, row: ShortArray, index: Int) {
            val p = pixels.linearPixelAt(x, y); val a = p.alpha.coerceIn(0f, 1f)
            fun encode(c: Float) = if (a <= 0f) 0 else (ExtendedSrgb.encode(c / a).coerceIn(0f, 1f) * 65535f + .5f).toInt()
            row[index * 4] = encode(p.red).toShort(); row[index * 4 + 1] = encode(p.green).toShort(); row[index * 4 + 2] = encode(p.blue).toShort()
            row[index * 4 + 3] = (a * 65535f + .5f).toInt().toShort()
        }

        fun straight(p: Int): Int {
            val a = p ushr 24; if (a == 0) return 0
            return (a shl 24) or ((p ushr 16 and 255) * 255 / a).coerceAtMost(255).shl(16) or ((p ushr 8 and 255) * 255 / a).coerceAtMost(255).shl(8) or ((p and 255) * 255 / a).coerceAtMost(255)
        }
    }
}
