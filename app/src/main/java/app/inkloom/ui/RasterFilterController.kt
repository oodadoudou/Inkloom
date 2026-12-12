package app.inkloom.ui

import app.inkloom.engine.v5.history.HistoryStep
import android.content.Context
import android.widget.Toast
import app.inkloom.document.*
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.tools.RasterImageFilter
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

/** The values each filter kind was last applied with, kept across sessions (a filter reopens with them). */
internal class RasterFilterMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("inkloom_filter_values", Context.MODE_PRIVATE)
    private var values = app.inkloom.settings.RasterFilterMemoryCodec.decode(prefs.getString(KEY, null))

    fun last(kind: Int): app.inkloom.settings.RasterFilterPreset? = values[kind]

    fun remember(preset: app.inkloom.settings.RasterFilterPreset) {
        val normalized = preset.normalized()
        values = values + (normalized.kind to normalized)
        prefs.edit().putString(KEY, app.inkloom.settings.RasterFilterMemoryCodec.encode(values)).apply()
    }

    private companion object { const val KEY = "last" }
}

/** Whether another preview fits in the heap beside the one on screen. */
internal object FilterPreviewMemory {
    /** [bytes]: about what one preview holds. Asks for a quarter more, for what working it out needs. */
    fun fitsBesideTheShownOne(bytes: Long, runtime: Runtime = Runtime.getRuntime()): Boolean =
        fits(bytes, runtime.maxMemory(), runtime.totalMemory() - runtime.freeMemory())

    fun fits(bytes: Long, limit: Long, used: Long): Boolean = limit - used > bytes + bytes / 4
}

/**
 * Page-scoped filter transaction over the active layer and any other selected layers. One dialog
 * previews the same effect on every layer; Apply publishes all of them as one undo step. The
 * document is untouched until Apply succeeds.
 */
internal class RasterFilterController(
    private val context: Context,
    private val documentId: String,
    private val pageId: String,
    private val assets: DocumentAssetService,
    private val runtime: RasterLayerSurfaceRuntime,
    private val mutex: Mutex,
    private val pendingSaves: AtomicInteger,
    private val scope: CoroutineScope,
    private val pageProvider: () -> InkPage,
    private val applyEdit: (RasterLayerFilterEdit, Boolean, InkPage?) -> Boolean,
    private val language: UiLanguage,
) {
    private class Target(val layer: InkLayer, val source: PixelTileSurface) {
        val layerId get() = layer.id
        val snapshot: PixelTileSurfaceSnapshot = source.snapshot()
    }

    private class Session(
        val requested: Set<String>,
        val targets: List<Target>,
        val selection: MaskTileSurfaceSnapshot?,
    ) {
        var generation = 0
        var effect: RasterImageFilter.Effect? = null
        var previews: Map<String, PixelTileSurface>? = null
        var displayed: Map<String, PixelTileSurface> = emptyMap()
        var worker: Job? = null
    }

    private var session: Session? = null
    private var starting: Job? = null
    private var pendingEffect: RasterImageFilter.Effect? = null
    private var pendingArea: DustArea? = null
    private var finishing = false

    /** [area]: page fractions the filter is limited to in place of the selection (Remove dust's dragged area). */
    fun preview(view: InkCanvasView, layerIds: Set<String>, effect: RasterImageFilter.Effect, area: DustArea? = null) {
        if (finishing) return
        if (session == null && starting == null) pendingArea = area
        if (layerIds.any(view::isEditingLayerMask)) {
            reject("Select layer content before using color filters", "请先选中图层内容，再使用颜色滤镜")
            return
        }
        pendingEffect = effect
        val active = session
        if (active == null) {
            if (starting == null) start(view, layerIds)
            return
        }
        if (active.requested != layerIds) {
            reject("Finish this filter before changing layers", "请先完成当前滤镜再切换图层")
            return
        }
        renderPreview(view, active, effect)
    }

    private fun start(view: InkCanvasView, layerIds: Set<String>) {
        if (view.selectionLayerTransferPending || view.hasActivePaintContact()) {
            reject("Finish the current stroke or operation before filtering", "请先完成当前笔画或操作")
            return
        }
        view.selectionLayerTransferPending = true
        starting = scope.launch {
            try {
                withTimeout(15_000) {
                    while (view.hasPendingPaintPublicationForMerge() || pendingSaves.get() > 0) delay(8)
                }
                mutex.withLock {
                    check(view.isBoundToSelectionPage(documentId, pageId))
                    val page = pageProvider()
                    val layers = RasterFilterTargets.resolve(page, layerIds).getOrThrow()
                    val targets = layers.map { layer ->
                        Target(layer, runtime.retainedSurface(layer.id) ?: withContext(Dispatchers.Default) {
                            assets.renderRasterLayerSurface(page, layer.id, CanvasRasterResolution.forPage(page))
                        })
                    }
                    val area = pendingArea.also { pendingArea = null }
                    val selection = area?.let { rect -> targets.firstOrNull()?.snapshot?.let { areaMask(rect, it.logicalWidth, it.logicalHeight) } }
                        ?: view.selectionMaskSurfaceSnapshot()?.takeUnless { it.isEmpty }
                    session = Session(layerIds, targets, selection)
                }
                session?.let { renderPreview(view, it, checkNotNull(pendingEffect)) }
            } catch (error: Exception) {
                android.util.Log.e("InkloomFilters", "Could not start filter preview", error)
                reject(error.message ?: "Could not preview this layer", "无法预览此图层：${error.message ?: "未知原因"}")
                view.selectionLayerTransferPending = false
            } finally { starting = null }
        }
    }

    private fun renderPreview(view: InkCanvasView, current: Session, effect: RasterImageFilter.Effect) {
        current.effect = effect
        current.previews = null
        current.worker?.cancel()
        val generation = ++current.generation
        // The preview on screen stays up while the next one is worked out, unless the two would
        // not fit in memory together: then it goes first, and the layer shows unfiltered meanwhile.
        if (current.displayed.isNotEmpty() && !FilterPreviewMemory.fitsBesideTheShownOne(current.targets.sumOf { it.snapshot.retainedByteSize })) {
            current.displayed = emptyMap()
            if (view.isBoundToSelectionPage(documentId, pageId)) view.setRasterLayerSurfaces(runtime.reconcile(pageProvider()))
        }
        current.worker = scope.launch {
            try {
                val outputs = withContext(Dispatchers.Default) {
                    current.targets.associate { target ->
                        target.layerId to filtered(target, effect, current.selection) { !isActive || current.generation != generation }
                    }
                }
                if (session !== current || generation != current.generation || finishing) return@launch
                current.previews = outputs
                current.displayed = outputs
                if (view.isBoundToSelectionPage(documentId, pageId)) {
                    view.setRasterLayerSurfaces(runtime.reconcile(pageProvider()) + outputs)
                }
            } catch (_: CancellationException) {
                // A newer parameter value owns the preview.
            } catch (error: Exception) {
                android.util.Log.e("InkloomFilters", "Filter preview failed", error)
                reject(error.message ?: "Filter preview failed", "滤镜预览失败：${error.message ?: "未知原因"}")
            }
        }
    }

    /** Compose must not replace a fast completed preview with the durable input generation. */
    fun presentationSurfaces(durable: Map<String, PixelTileSurface>): Map<String, PixelTileSurface> {
        val current = session ?: return durable
        return durable + current.displayed
    }

    /** A layer's filtered pixels; tiles the filter left as they were are the layer's own, not copies. */
    private fun filtered(target: Target, effect: RasterImageFilter.Effect, selection: MaskTileSurfaceSnapshot?,
        cancelled: () -> Boolean = { false }): PixelTileSurface =
        RasterImageFilter.apply(target.snapshot, effect, selection, cancelled).also { it.shareTilesEqualTo(target.snapshot) }

    /**
     * What Apply saved for one layer: the references to release when history drops the step. The
     * pixels of both sides are on disk under those references and are read back on undo and redo;
     * a step in the history does not keep two page-sized layers in memory.
     */
    private class Published(val layerId: String, val after: RasterTileSurfaceRef, val beforeReservation: RasterTileSurfaceRef?)

    fun finish(view: InkCanvasView, apply: Boolean) {
        if (finishing) return
        finishing = true
        scope.launch(NonCancellable) {
            val prepared = mutableListOf<Published>()
            val outputs = mutableMapOf<String, PixelTileSurface>()
            var published = false
            try {
                starting?.join()
                val current = session ?: return@launch
                current.worker?.join()
                if (!apply) return@launch
                mutex.withLock {
                    check(view.isBoundToSelectionPage(documentId, pageId))
                    val page = pageProvider()
                    current.targets.forEach { target -> prepared += prepare(page, current, target, outputs) }
                    val edit = RasterLayerFilterEdit(current.targets.zip(prepared) { target, item ->
                        RasterLayerFilterEdit.Patch(target.layerId, target.layer.rasterTileSurface,
                            target.layer.rasterRotationQuarterTurns, item.after)
                    })
                    val afterPage = checkNotNull(edit.apply(page, false)) { "The layer changed while saving the filter" }
                    withContext(Dispatchers.Main.immediate) {
                        check(applyEdit(edit, false, page)) { "The layer changed while saving the filter" }
                        published = true
                        retain(afterPage, outputs)
                        view.setRasterLayerSurfaces(runtime.reconcile(afterPage))
                        val history = prepared.toList()
                        view.recordExternalEdit(undo = { restore(view, edit, history, true) }, redo = { restore(view, edit, history, false) },
                            dispose = {
                                history.forEach { item ->
                                    assets.releaseRasterTileReservation(item.after)
                                    assets.releaseRasterTileReservation(item.beforeReservation)
                                    runtime.releaseHistoryLayer(item.layerId)
                                }
                            }, step = HistoryStep.FILTER)
                    }
                }
            } catch (error: Exception) {
                android.util.Log.e("InkloomFilters", "Could not apply filter", error)
                reject(error.message ?: "Could not apply filter", "无法应用滤镜：${error.message ?: "未知原因"}")
            } finally {
                if (!published) {
                    prepared.forEach { item ->
                        assets.releaseRasterTileReservation(item.after)
                        assets.releaseRasterTileReservation(item.beforeReservation)
                    }
                    if (view.isBoundToSelectionPage(documentId, pageId)) {
                        view.setRasterLayerSurfaces(runtime.reconcile(pageProvider()))
                    }
                }
                session = null
                pendingEffect = null
                finishing = false
                view.selectionLayerTransferPending = false
            }
        }
    }

    /**
     * Filters (or reuses the preview of) one layer and saves the result; the old pixels stay
     * reserved for undo. The new pixels go into [outputs], for the canvas to show.
     */
    private suspend fun prepare(page: InkPage, current: Session, target: Target, outputs: MutableMap<String, PixelTileSurface>): Published {
        val layer = checkNotNull(page.layers.firstOrNull { it.id == target.layerId })
        check(layer.rasterTileSurface == target.layer.rasterTileSurface && layer.rasterRotationQuarterTurns == target.layer.rasterRotationQuarterTurns) {
            "The layer changed while the filter was open"
        }
        val output = current.previews?.get(target.layerId) ?: withContext(Dispatchers.Default) {
            filtered(target, checkNotNull(current.effect), current.selection)
        }
        // A layer stored as it is shown is saved from the filtered tiles themselves. Only a rotated
        // layer or a cropped page goes through a bitmap, which is one more page-sized copy.
        val durable = withContext(Dispatchers.Default) { assets.composeRasterLayerTiles(page, target.layerId, output.snapshot()) } ?: run {
            val bitmap = withContext(Dispatchers.Default) { PixelTileBitmapAdapter.render(output.snapshot()) }
            try {
                withContext(Dispatchers.Default) {
                    assets.composeVisibleRasterTilePatch(page, target.layerId, bitmap, 0, 0, output.logicalWidth, output.logicalHeight)
                }
            } finally { bitmap.recycle() }
        }
        val after = withContext(Dispatchers.IO) { assets.saveRasterTileSurface(durable) }
        val before = layer.rasterTileSurface
        val reservation = try {
            before?.let { withContext(Dispatchers.IO) { assets.reserveRasterTileSurface(it) } }
        } catch (failure: Throwable) { assets.releaseRasterTileReservation(after); throw failure }
        outputs[target.layerId] = output
        return Published(target.layerId, after, reservation)
    }

    private fun retain(page: InkPage, surfaces: Map<String, PixelTileSurface>) = surfaces.forEach { (layerId, surface) ->
        runtime.retainHistoryLayer(page, page.layers.first { it.id == layerId }, surface)
    }

    private fun restore(view: InkCanvasView, edit: RasterLayerFilterEdit, items: List<Published>, undo: Boolean) {
        view.selectionLayerTransferPending = true
        scope.launch(NonCancellable) {
            try {
                withTimeout(15_000) {
                    while (view.hasPendingPaintPublicationForMerge() || pendingSaves.get() > 0) delay(8)
                }
                mutex.withLock {
                    // Read the other side's pixels back before the page changes, off the main thread.
                    // Tiles of it that are still in memory are found again and not decoded twice.
                    val planned = checkNotNull(edit.apply(pageProvider(), undo))
                    val surfaces = withContext(Dispatchers.Default) {
                        items.associate { it.layerId to assets.renderRasterLayerSurface(planned, it.layerId, CanvasRasterResolution.forPage(planned)) }
                    }
                    val beforeRestore = pageProvider()
                    val restored = checkNotNull(edit.apply(beforeRestore, undo))
                    check(applyEdit(edit, undo, beforeRestore))
                    // Had the page changed meanwhile, the canvas reads the layers again for the page as it is now.
                    if (restored == planned) retain(restored, surfaces)
                    if (view.isBoundToSelectionPage(documentId, pageId)) view.setRasterLayerSurfaces(runtime.reconcile(restored))
                }
            } catch (error: Exception) {
                android.util.Log.e("InkloomFilters", "Could not restore filter history", error)
                reject("Could not restore filter history", "无法恢复滤镜历史")
            } finally { view.selectionLayerTransferPending = false }
        }
    }

    private fun reject(english: String, chinese: String) {
        Toast.makeText(context, language.text(english, chinese), Toast.LENGTH_LONG).show()
    }

    /** A mask selecting the page-fraction rectangle [area] of a [width] × [height] layer. */
    private fun areaMask(dustArea: DustArea, width: Int, height: Int): MaskTileSurfaceSnapshot {
        val area = dustArea.box
        val mask = app.inkloom.engine.v5.surface.MaskTileSurface(width, height)
        val left = (area.left * width).toInt().coerceIn(0, width); val right = kotlin.math.ceil(area.right * width).toInt().coerceIn(left, width)
        val top = (area.top * height).toInt().coerceIn(0, height); val bottom = kotlin.math.ceil(area.bottom * height).toInt().coerceIn(top, height)
        if (right > left && bottom > top) mask.beginWrite("remove dust area").use { write ->
            val rect = app.inkloom.engine.v5.surface.PixelRect(left, top, right, bottom)
            val inside = dustArea.inside(left, top, rect.width, rect.height, width, height)
            write.replaceAlpha(rect, ByteArray(rect.width * rect.height) { if (inside[it]) -1 else 0 })
            write.commit().close()
        }
        return mask.snapshot()
    }
}
