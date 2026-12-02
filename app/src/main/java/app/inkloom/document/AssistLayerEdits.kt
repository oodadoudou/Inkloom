package app.inkloom.document

import app.inkloom.color.pixelFormat
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.tools.ColorizeSettings
import app.inkloom.engine.v5.tools.LineArtColorize
import app.inkloom.engine.v5.tools.LineColorBlend
import app.inkloom.engine.v5.tools.PixelSurfaceResampling
import app.inkloom.engine.v5.tools.ShadingAssist
import app.inkloom.engine.v5.tools.ShadingSettings
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Shading Assist and Colorize as page edits: the result is a new layer (shading multiplies over
 * the colours above them; colours go under the line art), and the hint layer is hidden, in one
 * undo step. Both work at the page's own resolution.
 */
internal object AssistLayerEdits {
    private fun pixelWidth(page: InkPage) = page.width.roundToInt().coerceIn(1, 8192)

    private fun requireUncropped(page: InkPage) = require(page.crop == PageCrop()) { "Remove the page crop first" }

    /** The page's reference layers (line art), merged; null when there are none. */
    fun referenceLines(assets: DocumentAssetService, page: InkPage, except: String, width: Int): PixelTileSurfaceSnapshot? {
        val references = page.layers.filter { it.id != except && it.isPaintSurfaceLayer() && LayerHierarchy.effectiveReference(page.layers, it) }
        if (references.isEmpty()) return null
        val merged = references.map { assets.renderRasterLayerSurface(page, it.id, width).snapshot() }
        if (merged.size == 1) return merged.single()
        val w = merged.first().logicalWidth; val h = merged.first().logicalHeight
        val alpha = IntArray(w * h)
        merged.forEach { s -> for (y in 0 until h) for (x in 0 until w) {
            val a = if (s.pixelFormat.isHighPrecision) (s.linearPixelAt(x, y).alpha * 255f).roundToInt() else s.pixelAt(x, y) ushr 24
            if (a > alpha[y * w + x] ushr 24) alpha[y * w + x] = a shl 24
        } }
        return surfaceOf(alpha, w, h).snapshot()
    }

    fun shading(assets: DocumentAssetService, page: InkPage, colourLayerId: String, settings: ShadingSettings, useLineArt: Boolean, name: String): PreparedPageGeometry {
        requireUncropped(page)
        val colourLayer = requireNotNull(page.layers.firstOrNull { it.id == colourLayerId && it.isPaintSurfaceLayer() }) { "Choose the layer with the flat colours" }
        val width = pixelWidth(page)
        val colours = assets.renderRasterLayerSurface(page, colourLayer.id, width).snapshot()
        val lines = if (useLineArt) referenceLines(assets, page, colourLayer.id, width) else null
        // CSP puts the shading above the colours; cel levels each get a layer of their own.
        val layers = ShadingAssist.layers(colours, lines, settings)
        var current = page
        val prepared = layers.mapIndexed { index, (pixels, blend) ->
            val above = current.layers.first { it.id == colourLayer.id }.let { base -> if (index == 0) base else current.layers[current.layers.indexOfFirst { it.id == base.id } + index] }
            insert(assets, current, above, above = true, pixels, colours.logicalWidth, colours.logicalHeight,
                if (layers.size > 1) "$name ${index + 1}" else name, LayerBlendMode.entries.firstOrNull { it.name == blend } ?: LayerBlendMode.MULTIPLY, hide = null)
                .also { current = it.edit.after }
        }
        return PreparedPageGeometry(PageGeometryEdit(page, current)) { prepared.forEach { it.close() } }
    }

    fun colorize(assets: DocumentAssetService, page: InkPage, lineArtId: String, hintId: String?, settings: ColorizeSettings, name: String): PreparedPageGeometry {
        requireUncropped(page)
        val lineArt = requireNotNull(page.layers.firstOrNull { it.id == lineArtId && it.isPaintSurfaceLayer() }) { "Choose the line art layer" }
        val width = pixelWidth(page)
        val lines = assets.renderRasterLayerSurface(page, lineArt.id, width).snapshot()
        val hint = hintId?.let { assets.renderRasterLayerSurface(page, it, width).snapshot() }
        val pixels = LineArtColorize.render(lines, hint, settings)
        return insert(assets, page, lineArt, above = false, pixels, lines.logicalWidth, lines.logicalHeight, name, LayerBlendMode.NORMAL, hide = hintId)
    }

    /**
     * Line colour blend: a layer clipped to the line art whose line pixels take a darker shade of the
     * colours painted beneath them (the visible paint layers under the line art, merged).
     */
    fun lineColor(assets: DocumentAssetService, page: InkPage, lineArtId: String, name: String): PreparedPageGeometry {
        requireUncropped(page)
        val index = page.layers.indexOfFirst { it.id == lineArtId }
        val lineArt = requireNotNull(page.layers.getOrNull(index)?.takeIf { it.isPaintSurfaceLayer() }) { "Choose the line art layer" }
        val width = pixelWidth(page)
        val lines = premultiplied(assets.renderRasterLayerSurface(page, lineArt.id, width).snapshot())
        val below = page.layers.take(index).filter { it.visible && it.isPaintSurfaceLayer() && it.rasterTileSurface != null }
        require(below.isNotEmpty()) { "Paint colours under the line art first" }
        val colours = IntArray(lines.pixels.size)
        below.forEach { layer -> sourceOver(colours, premultiplied(assets.renderRasterLayerSurface(page, layer.id, width).snapshot()).pixels) }
        val pixels = LineColorBlend.render(lines.pixels, colours, lines.width, lines.height)
        return insert(assets, page, lineArt, above = true, pixels, lines.width, lines.height, name, LayerBlendMode.NORMAL, hide = null, clipped = true)
    }

    /** CSP's Edit > Smart Smoothing on the layer [layerId] itself. */
    fun smartSmoothing(assets: DocumentAssetService, page: InkPage, layerId: String, intensity: SmoothingIntensity, removeNoise: Boolean,
                       enlarger: RasterEnlarger?): PreparedPageGeometry {
        requireUncropped(page)
        val layer = requireNotNull(page.layers.firstOrNull { it.id == layerId && it.isPaintSurfaceLayer() && it.rasterTileSurface != null }) { "Choose a raster layer" }
        val source = assets.loadRasterTileSurface(requireNotNull(layer.rasterTileSurface)).snapshot()
        val eight = if (source.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) source else PixelSurfaceResampling.convert(source, PixelTileFormat.PREMULTIPLIED_SRGB_8888).snapshot()
        return replace(assets, page, layer, SmartSmoothing.apply(eight, intensity, removeNoise, enlarger))
    }

    /** CSP's Edit > Remove tones: the layer's halftone dots deleted, or changed to the grey they stood for. */
    fun removeTones(assets: DocumentAssetService, page: InkPage, layerId: String, grayscale: Boolean,
                    selection: app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot?): PreparedPageGeometry {
        requireUncropped(page)
        val layer = requireNotNull(page.layers.firstOrNull { it.id == layerId && it.isPaintSurfaceLayer() && it.rasterTileSurface != null }) { "Choose a raster layer" }
        val source = premultiplied(assets.loadRasterTileSurface(requireNotNull(layer.rasterTileSurface)).snapshot())
        val pick = selection?.let { mask -> { x: Int, y: Int ->
            mask.alphaAt(x * mask.logicalWidth / source.width, y * mask.logicalHeight / source.height) / 255f } }
        val pixels = RemoveTones.apply(source.pixels, source.width, source.height, grayscale, pick)
        return replace(assets, page, layer, surfaceOf(pixels, source.width, source.height))
    }

    /** [layer] with its pixels replaced by [surface], as one undoable step. */
    private fun replace(assets: DocumentAssetService, page: InkPage, layer: InkLayer, surface: PixelTileSurface): PreparedPageGeometry {
        val stored = if (page.pixelFormat() == PixelTileFormat.PREMULTIPLIED_SRGB_8888) surface else PixelSurfaceResampling.convert(surface.snapshot(), page.pixelFormat())
        val raster = assets.saveRasterTileSurface(stored)
        try {
            return PreparedPageGeometry(PageGeometryEdit(page, page.copy(layers = page.layers.map { if (it.id == layer.id) it.copy(rasterTileSurface = raster) else it }))) {
                assets.releaseRasterTileReservation(raster) }
        } catch (failure: Throwable) { assets.releaseRasterTileReservation(raster); throw failure }
    }

    private class Pixels(val pixels: IntArray, val width: Int, val height: Int)

    private fun premultiplied(snapshot: PixelTileSurfaceSnapshot): Pixels {
        val eight = if (snapshot.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) snapshot
            else PixelSurfaceResampling.convert(snapshot, PixelTileFormat.PREMULTIPLIED_SRGB_8888).snapshot()
        return Pixels(eight.copyPremultipliedPixels(PixelRect(0, 0, eight.logicalWidth, eight.logicalHeight)), eight.logicalWidth, eight.logicalHeight)
    }

    /** [top] over [bottom], premultiplied, in place; layers rendered at one width share one size. */
    private fun sourceOver(bottom: IntArray, top: IntArray) {
        for (i in bottom.indices.take(minOf(bottom.size, top.size))) {
            val source = top[i]; val alpha = source ushr 24
            if (alpha == 0) continue
            val inverse = 255 - alpha; val destination = bottom[i]
            fun channel(shift: Int) = ((source ushr shift and 255) + (destination ushr shift and 255) * inverse / 255).coerceAtMost(255)
            bottom[i] = (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }

    private fun surfaceOf(pixels: IntArray, width: Int, height: Int) = PixelTileSurface(width, height).also { s ->
        s.beginWrite("assist layer").run { replacePremultipliedPixels(PixelRect(0, 0, width, height), pixels); commit().close() }
    }

    private fun insert(assets: DocumentAssetService, page: InkPage, next: InkLayer, above: Boolean, pixels: IntArray, width: Int, height: Int,
                       name: String, blend: LayerBlendMode, hide: String?, clipped: Boolean = false): PreparedPageGeometry {
        val surface = surfaceOf(pixels, width, height).let { if (page.pixelFormat() == PixelTileFormat.PREMULTIPLIED_SRGB_8888) it else PixelSurfaceResampling.convert(it.snapshot(), page.pixelFormat()) }
        val raster = assets.saveRasterTileSurface(surface)
        try {
            val layer = InkLayer(id = UUID.randomUUID().toString(), name = name, parentId = next.parentId, rasterTileSurface = raster,
                blendMode = blend, clippedToBelow = clipped)
            val index = page.layers.indexOfFirst { it.id == next.id }
            val layers = page.layers.map { if (it.id == hide) it.copy(visible = false) else it }.toMutableList()
            layers.add(if (above) index + 1 else index, layer)
            return PreparedPageGeometry(PageGeometryEdit(page, page.copy(layers = layers))) { assets.releaseRasterTileReservation(raster) }
        } catch (failure: Throwable) { assets.releaseRasterTileReservation(raster); throw failure }
    }
}
