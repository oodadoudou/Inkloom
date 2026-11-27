package app.inkloom.document

import app.inkloom.color.pixelFormat
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.tools.RasterEffectFilter
import app.inkloom.engine.v5.tools.RasterLineExtraction
import kotlin.math.roundToInt

/**
 * CSP Layer > LT conversion as one undoable page change: a folder above the source holding a
 * lines layer over one tone layer per shading level. Each tone layer is a live tone layer masked
 * to its brightness band, so its screen can be edited later. The source layer is hidden.
 */
internal object LineToneConversionEdits {
    fun create(assets: DocumentAssetService, page: InkPage, sourceId: String, settings: LineToneSettings,
        names: LineToneNames = LineToneNames(), cancelled: () -> Boolean = { false }): PreparedPageGeometry {
        val source = requireNotNull(page.layers.firstOrNull { it.id == sourceId }) { "Choose a layer first" }
        require(settings.visibleImage || source.isPaintSurfaceLayer()) { "Choose a pixel layer, or convert the visible image" }
        val width = page.width.roundToInt().coerceIn(1, 8192)
        val height = page.height.roundToInt().coerceIn(1, 8192)
        val image = assets.renderPageCompositeSurface(sourcePage(page, source, settings.visibleImage), width, height)
        val reservations = mutableListOf<() -> Unit>()
        fun release() = reservations.forEach { it() }
        try {
            val lines = assets.saveRasterTileSurface(RasterLineExtraction.apply(image, settings.lines, null, cancelled))
            reservations += { assets.releaseRasterTileReservation(lines) }
            val tones = ToneMasks.of(image, settings.toneLevels, cancelled).map { (band, mask) ->
                val generator = settings.tone.copy(density = ToneLevels.density(band, settings.toneLevels))
                val raster = assets.saveRasterTileSurface(GeneratedLayerRenderer.render(generator, width, height, page.dpi, page.pixelFormat()))
                reservations += { assets.releaseRasterTileReservation(raster) }
                val saved = assets.saveMaskTileSurface(mask)
                reservations += { assets.releaseAssetReservation(saved.assetPath) }
                ToneLayer(raster, LayerMask(surface = saved), generator)
            }
            val after = assemble(page, source, settings.visibleImage, names, lines, tones)
            return PreparedPageGeometry(PageGeometryEdit(page, after), ::release)
        } catch (failure: Throwable) { release(); throw failure }
    }

    /** The page reduced to what is converted: the whole visible page, or the source layer alone. */
    private fun sourcePage(page: InkPage, source: InkLayer, visible: Boolean): InkPage {
        if (visible) return page.copy(crop = PageCrop())
        val alone = source.copy(visible = true, parentId = null, opacity = 1f, blendMode = LayerBlendMode.NORMAL,
            clippedToBelow = false, draft = false, textureOverlay = null)
        return page.copy(crop = PageCrop(), layers = page.layers.filter { it.role == LayerRole.BACKGROUND } + alone)
    }

    /** One tone band's saved pixels, mask and screen. */
    data class ToneLayer(val raster: RasterTileSurfaceRef, val mask: LayerMask, val generator: LayerGenerator.Tone)

    /** The page with the conversion's folder and layers added (and the source hidden, for a layer). */
    fun assemble(page: InkPage, source: InkLayer, visible: Boolean, names: LineToneNames, lines: RasterTileSurfaceRef,
        tones: List<ToneLayer>): InkPage {
        // The folder sits just above the source layer, or at the top of the page for the visible image.
        val below = if (visible) page.layers.lastOrNull { it.parentId == null }?.id else source.id
        val folder = InkLayer(name = names.folder, role = LayerRole.FOLDER, parentId = if (visible) null else source.parentId)
        var current = requireNotNull(LayerInsertionEdit(folder, source.id, below, null).apply(page)) { "The layers cannot be added here" }
        fun insert(layer: (InkLayer) -> InkLayer) {
            val edit = requireNotNull(LayerInsertionEdit.create(current, folder.id, folder = false)) { "The layers cannot be added here" }
            current = requireNotNull(edit.copy(layer = layer(edit.layer)).apply(current)) { "The layers cannot be added here" }
        }
        // Darkest tone at the bottom, lines on top.
        tones.forEachIndexed { index, tone ->
            insert { it.copy(name = "${names.tone} ${index + 1}", rasterTileSurface = tone.raster, generator = tone.generator, mask = tone.mask) }
        }
        insert { it.copy(name = names.lines, rasterTileSurface = lines) }
        return if (visible) current else current.copy(layers = current.layers.map { if (it.id == source.id) it.copy(visible = false) else it })
    }
}

/** One page-sized mask per tone band, built tile by tile from the brightness of [image]. */
internal object ToneMasks {
    fun of(image: PixelTileSurfaceSnapshot, levels: Int, cancelled: () -> Boolean = { false }): List<Pair<Int, MaskTileSurfaceSnapshot>> {
        if (levels <= 0) return emptyList()
        val tile = image.tileSize.takeIf { it in MaskTileSurface.SUPPORTED_TILE_SIZES } ?: MaskTileSurface.DEFAULT_TILE_SIZE
        val masks = List(levels) { MaskTileSurface(image.logicalWidth, image.logicalHeight, tile) }
        val writes = masks.map { it.beginWrite("LT conversion tone") }
        try {
            image.tileInfo.filter { it.nonTransparentPixelCount > 0 }.forEach { info ->
                if (cancelled()) throw java.util.concurrent.CancellationException("LT conversion cancelled")
                val left = info.key.column * image.tileSize; val top = info.key.row * image.tileSize
                val w = minOf(image.tileSize, image.logicalWidth - left); val h = minOf(image.tileSize, image.logicalHeight - top)
                val region = RasterEffectFilter.region(image, left, top, w, h)
                val brightness = FloatArray(w * h) { region.luminance(left + it % w, top + it / w) }
                ToneLevels.bandMasks(brightness, levels).forEachIndexed { band, alpha ->
                    if (alpha.any { it.toInt() != 0 }) writes[band].replaceAlpha(PixelRect(left, top, left + w, top + h), alpha)
                }
            }
            writes.forEach { it.commit().close() }
        } catch (failure: Throwable) { writes.forEach { it.close() }; throw failure }
        return masks.mapIndexedNotNull { band, mask -> mask.snapshot().takeUnless { it.isEmpty }?.let { band to it } }
    }
}
