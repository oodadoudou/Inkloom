package app.inkloom.ui

import androidx.compose.ui.graphics.toArgb
import app.inkloom.engine.v5.history.HistoryStep
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.inkloom.document.*
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushToolTipReuse
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.DepositionSettings
import app.inkloom.brushpresetv5.DynamicsSettings
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import app.inkloom.brushpresetv5.CompiledBrushProgramV5
import app.inkloom.importer.BrushRoleClassifier
import app.inkloom.model.*
import app.inkloom.engine.v5.selection.DocumentSelectionRuntime
import app.inkloom.engine.v5.tools.RasterLayerPatch
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.settings.ShortcutActivation
import app.inkloom.settings.KeyInputDiagnostic
import app.inkloom.settings.MotionInputDiagnostic
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.vectorEraseMode
import app.inkloom.settings.vectorMagnetOptions
import app.inkloom.settings.text
import app.inkloom.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun PaperCanvas(layerPickMode: Boolean, onLayerPickCandidates: (List<String>) -> Unit, onLayerPickPreview: (String?) -> Unit, onApplyLayerInsertion: (String, String, app.inkloom.document.LayerInsertionEdit, Boolean) -> Boolean, onApplyLayerTreeEdit: (String, String, LayerTreeEdit, Boolean, InkPage?) -> Boolean, onApplyRasterLayerMerge: (String, String, RasterLayerMergeEdit, Boolean, InkPage?) -> Boolean, onApplyRasterLayerFilter: (String, String, RasterLayerFilterEdit, Boolean, InkPage?) -> Boolean, onApplySelectionLayerTransfer: (String, String, String, RasterTileSurfaceRef?, String, InkLayer?) -> Unit, onSelectionTransferLayerChosen: (String) -> Unit, modifier: Modifier, tool: EditorTool, onView: (InkCanvasView) -> Unit, page: InkPage, documentId: String, onSetLayerRasterTileSurface: (String, String, String, RasterTileSurfaceRef?, Int, app.inkloom.document.LayerElementEdit?, app.inkloom.document.VectorLayerContent?) -> Unit, onSetLayerRulers: (String, String, String, app.inkloom.document.LayerRulers?) -> Unit, onElement: (String, String, PageElement) -> Unit, selectedElementId: String?, onSelectElement: (String?) -> Unit, onBeginQuickShapeEdit: () -> Unit, assets: DocumentAssetService, selectionRuntime: DocumentSelectionRuntime, settings: AppSettings, viewportState: ViewportState, onZoom: (Float, Float, Float) -> Unit, onPinch: (Float, Float, Float, Float, Float) -> Unit, onPan: (Float, Float) -> Unit, onRotate: (Float) -> Unit, onRotateAround: (Float, Float, Float) -> Unit, onUndoGesture: () -> Unit, onRedoGesture: () -> Unit, onCanvasContact: () -> Unit, onBackKey: () -> Boolean, onColorDropCommitted: (Int) -> Unit, activeBrush: ImportedBrush?, borrowPaintTipForEraser: Boolean, borrowPaintTipForSmudge: Boolean, brushSize: Float, brushOpacity: Float, brushColor: Int, secondaryBrushColor: Int, colorPreview: DrawingColorPreview, shapeKind: ShapeKind, activeLayerId: String, transformLayerIds: Set<String>, eraserPreset: EraserPreset, forceNavigation: Boolean, rotateNavigation: Boolean, searchBounds: PdfTextBounds?, onPdfGotoLink: (PdfGotoLink) -> Unit, onPageSwipe: (Boolean) -> Unit, onInputDiagnostic: (String, Float, Float, Int) -> Unit, onColorSampled: (Int) -> Unit, onBrushSizeAdjusted: (Float) -> Unit, onKeyInputDiagnostic: (KeyInputDiagnostic) -> Unit, onMotionInputDiagnostic: (MotionInputDiagnostic) -> Unit, onShortcutAction: (ShortcutActivation) -> Unit, onSymmetryGuideChange: (SymmetryGuideState) -> Unit, onRulerGuideChange: (RulerGuideState) -> Unit, onCanvasGuideChange: (CanvasGuideState) -> Unit, onAppWideRulersMoved: () -> Unit, onSelectionActiveChanged: (Boolean) -> Unit, comicGuides: app.inkloom.document.ComicPageFrames? = null, cameraFrame: FloatArray? = null,
                         shapeFigure: app.inkloom.document.FigureKind? = null) {
    val editorBridge = LocalEditorBridge.current
    val animationPlay = editorBridge?.commandHost?.animationPlay
    // Check cel motion by key input shows cels on screen only; the page itself changes when the check ends.
    @Suppress("NAME_SHADOWING")
    val page = (animationPlay?.keyPreview?.let { (folderId, celId) -> app.inkloom.document.AnimationEdits.show(page, folderId, celId) } ?: page)
        // The media-only Timeline's playback shows its frame on screen only.
        .let { shown -> animationPlay?.canvasFrame?.let { f -> shown.copy(transport = shown.transport.copy(frame = f)) } ?: shown }.let { shown ->
        // Animation > Show editing cel only hides the other layers on screen.
        if (app.inkloom.settings.ViewSnapCodec.decode(settings.viewSnap, settings.gridSnapEnabled).editingCelOnly)
            app.inkloom.document.EditingCelOnly.shown(shown, activeLayerId) else shown
    }
    val renderedPage = remember(page) { PageCropTransform.project(page) }
    val selectionMaskSize = remember(renderedPage.width, renderedPage.height) {
        requireNotNull(SelectionMaskCompositor.maskSize(renderedPage.width, renderedPage.height))
    }
    val documentSelectionState = remember(documentId, page.id, selectionMaskSize) {
        selectionRuntime.stateFor(documentId, page.id, selectionMaskSize.width, selectionMaskSize.height)
    }
    val layerMaskSurfaces = remember(page.layers.map { it.id to it.mask?.surface }) {
        page.layers.mapNotNull { layer ->
            layer.mask?.surface?.let { reference ->
                runCatching { assets.loadMaskTileSurface(reference).snapshot() }.getOrNull()?.let { layer.id to it }
            }
        }.toMap()
    }
    val context = LocalContext.current
    val gradientCommitScope = rememberCoroutineScope()
    val gradientCommitMutex = remember(documentId, page.id) { Mutex() }
    val rasterCommitMutex = remember(documentId, page.id) { Mutex() }
    val pendingRasterSaves = remember(documentId, page.id) { java.util.concurrent.atomic.AtomicInteger() }
    val currentMergePage by rememberUpdatedState(page)
    // The render width is read from the runtime, never held in a local of this very large function:
    // the debug dexer gave that local a register it later overwrote with 0 (see rememberRasterSurfaceRuntime).
    val rasterSurfaceRuntime = rememberRasterSurfaceRuntime(documentId, page.id, renderedPage.width, renderedPage.height,
        page.pixelArt, page.colorManagement.highPrecision, assets::renderRasterLayerSurface)
    val latestRasterAssets = remember(documentId, page.id) {
        page.layers.associate { layer ->
            layer.id to (layer.rasterTileSurface to layer.rasterRotationQuarterTurns)
        }.toMutableMap()
    }
    val filterController = remember(documentId, page.id, rasterSurfaceRuntime) {
        RasterFilterController(context, documentId, page.id, assets, rasterSurfaceRuntime,
            rasterCommitMutex, pendingRasterSaves, gradientCommitScope, { currentMergePage },
            { edit, undo, expected -> onApplyRasterLayerFilter(documentId, page.id, edit, undo, expected) },
            settings.language)
    }
    LaunchedEffect(page.layers) {
        page.layers.forEach { layer ->
            latestRasterAssets[layer.id] = layer.rasterTileSurface to layer.rasterRotationQuarterTurns
        }
    }
    val gradientSaveFailure = tr("The gradient mask could not be saved", "渐变蒙版保存失败")
    val rasterSaveFailure = tr("The stroke could not be saved", "笔画保存失败")
    val commitGradient: (String, Float, Float, Float, Float, GradientDefinition, app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot?) -> Unit = commit@{ capturedLayerId, sx, sy, ex, ey, definition, selectionMask ->
        if (gradientCommitScope.coroutineContext[Job]?.isActive != true) {
            return@commit
        }
        val stops = definition.normalized().stops
        val capturedPage = renderedPage
        val capturedCrop = page.crop
        // A completed gesture is durable work: page navigation may dispose this composition, but
        // must not leave a reserved mask behind or silently drop the committed gradient.
        gradientCommitScope.launch(NonCancellable) {
            var reservedMaskPath: String? = null
            try {
                gradientCommitMutex.withLock {
                    val maskPath = if (selectionMask == null) null else withContext(Dispatchers.IO) {
                        assets.saveFillMask(selectionMask)
                    }
                    reservedMaskPath = maskPath
                    val gradient = PageElement.Shape(
                        x = 0f, y = 0f, width = capturedPage.width, height = capturedPage.height,
                        layerId = capturedLayerId, kind = ShapeKind.RECTANGLE,
                        colorArgb = stops.first().colorArgb, fillArgb = stops.first().colorArgb, strokeWidth = 0f,
                        gradientEndArgb = stops.last().colorArgb,
                        gradientStartX = sx, gradientStartY = sy,
                        gradientEndX = ex, gradientEndY = ey,
                        gradientKind = definition.kind, gradientEdgeMode = definition.edgeMode,
                        gradientReverse = definition.reverse, gradientDither = definition.dither,
                        gradientEllipseRatio = definition.ellipseRatio, gradientStops = stops,
                        maskAssetPath = maskPath,
                    )
                    onElement(documentId, page.id, PageCropTransform.unproject(gradient, capturedCrop))
                }
            } catch (error: Exception) {
                if (error !is kotlinx.coroutines.CancellationException) Toast.makeText(context, gradientSaveFailure, Toast.LENGTH_SHORT).show()
            } finally {
                assets.releaseAssetReservation(reservedMaskPath)
            }
        }
    }
    fun installFillCommit(view: InkCanvasView) {
        view.onSparseFillCommitted = { mask, color, opacity, edge -> view.paintFillIntoActiveRaster(mask, color, opacity, edge) }
        view.onSparseEraseCommitted = { mask -> view.eraseMaskFromActiveRaster(mask) }
        view.onSelectionStrokeRequested = request@{ request ->
            if (view.selectionLayerTransferPending) return@request
            val layerId = view.activeLayerId
            view.selectionLayerTransferPending = true
            gradientCommitScope.launch {
                try {
                    kotlinx.coroutines.withTimeout(15_000) {
                        while (view.hasPendingPaintPublicationForMerge() || pendingRasterSaves.get() > 0) kotlinx.coroutines.delay(8)
                    }
                    val coverage = withContext(Dispatchers.Default) {
                        app.inkloom.engine.v5.selection.SelectionStrokeMask.create(request.selection,
                            request.rasterWidth, request.rasterHeight, request.widthPixels, request.placement,
                            cancelled = { !isActive })
                    }
                    if (view.isBoundToSelectionPage(documentId, page.id) && view.activeLayerId == layerId) {
                        view.paintFillIntoActiveRaster(coverage.snapshot(), request.colorArgb.toUInt().toLong(), request.opacity, 0)
                    }
                } catch (_: kotlinx.coroutines.CancellationException) {
                    // Page disposal owns cancellation; no pixels/history have been published yet.
                } catch (error: Exception) {
                    android.util.Log.e("InkloomSelection", "Could not stroke selection", error)
                    Toast.makeText(context, settings.language.text("Could not stroke the selection", "无法为选区描边"), Toast.LENGTH_SHORT).show()
                } finally { view.selectionLayerTransferPending = false }
            }
        }
    }
    val selectionTransferFailure = tr("Could not transfer the selected pixels to a new layer", "无法将所选像素转移到新图层")
    val selectionLayerName = tr("From selection", "来自选区")
    fun installSelectionTransfer(view: InkCanvasView) {
        view.onSelectionLayerTransferRequested = request@{ cut ->
            if (view.selectionLayerTransferPending) return@request
            view.selectionLayerTransferPending = true
            val sourceId = view.activeLayerId
            val capturedPage = page
            val sourceLayer = capturedPage.layers.firstOrNull { it.id == sourceId }
            if (sourceLayer == null) { view.selectionLayerTransferPending = false; return@request }
            gradientCommitScope.launch(NonCancellable) {
                var transfer: app.inkloom.engine.v5.tools.SelectionLayerTransfer? = null
                val reserved = mutableListOf<RasterTileSurfaceRef>()
                var published = false
                try {
                    rasterCommitMutex.withLock {
                        val previous = latestRasterAssets[sourceId] ?: (sourceLayer.rasterTileSurface to sourceLayer.rasterRotationQuarterTurns)
                        val edit = withContext(Dispatchers.Main.immediate) {
                            check(view.isBoundToSelectionPage(documentId, capturedPage.id))
                            requireNotNull(view.prepareSelectionLayerTransfer(cut))
                        }
                        transfer = edit
                        val newLayer = InkLayer(name = selectionLayerName, parentId = sourceLayer.parentId)
                        val effectivePage = capturedPage.copy(layers = capturedPage.layers.map {
                            if (it.id == sourceId) it.copy(rasterTileSurface = previous.first, rasterRotationQuarterTurns = previous.second) else it
                        } + newLayer)
                        suspend fun saveVisible(surface: app.inkloom.engine.v5.surface.PixelTileSurface, layerId: String, previousRef: RasterTileSurfaceRef?): RasterTileSurfaceRef {
                            val bitmap = withContext(Dispatchers.Default) {
                                app.inkloom.engine.v5.android.PixelTileBitmapAdapter.render(surface.snapshot())
                            }
                            try {
                                val full = withContext(Dispatchers.Default) {
                                    assets.composeVisibleRasterTilePatch(effectivePage, layerId, bitmap, 0, 0, surface.logicalWidth, surface.logicalHeight)
                                }
                                return withContext(Dispatchers.IO) { assets.saveRasterTileSurface(full, previousRef) }.also { reserved += it }
                            } finally { bitmap.recycle() }
                        }
                        val targetRef = saveVisible(edit.destination, newLayer.id, null)
                        val sourceRef = if (cut) saveVisible(edit.source, sourceId, previous.first) else previous.first
                        val target = newLayer.copy(rasterTileSurface = targetRef)
                        fun apply(source: RasterTileSurfaceRef?, layer: InkLayer?) {
                            if (layer != null) rasterSurfaceRuntime.retainHistoryLayer(effectivePage, layer, edit.destination)
                            if (source != null) {
                                latestRasterAssets[sourceId] = source to previous.second
                                rasterSurfaceRuntime.acceptPublished(capturedPage, sourceId, source, previous.second)
                            }
                            onApplySelectionLayerTransfer(documentId, capturedPage.id, sourceId, source, target.id, layer)
                            if (view.isBoundToSelectionPage(documentId, capturedPage.id)) {
                                val appliedLayers = effectivePage.layers.filterNot { it.id == target.id }.map {
                                    if (it.id == sourceId && source != null) it.copy(rasterTileSurface = source) else it
                                } + listOfNotNull(layer)
                                view.setRasterLayerSurfaces(rasterSurfaceRuntime.reconcile(effectivePage.copy(layers = appliedLayers)))
                                view.refreshSelectionTransferPixels()
                                onSelectionTransferLayerChosen(if (layer == null) sourceId else target.id)
                            }
                        }
                        // Reserve original source checkpoints while history can restore them (disk work, off Main).
                        previous.first?.let { old ->
                            reserved += withContext(Dispatchers.IO) { assets.saveRasterTileSurface(assets.loadRasterTileSurface(old), old) }
                        }
                        withContext(Dispatchers.Main.immediate) {
                        check(view.isBoundToSelectionPage(documentId, capturedPage.id))
                        apply(sourceRef, target)
                        published = true
                        view.recordExternalEdit(
                            undo = { if (cut) edit.undoSource(); apply(previous.first, null) },
                            redo = { if (cut) edit.redoSource(); apply(sourceRef, target) },
                            dispose = { edit.close(); reserved.forEach(assets::releaseRasterTileReservation); rasterSurfaceRuntime.releaseHistoryLayer(target.id) }, step = HistoryStep.PAPER,
                        )
                        }
                    }
                } catch (failure: Exception) {
                    android.util.Log.e("InkloomSelection", "Selection layer transfer failed", failure)
                    if (!published) { transfer?.undoSource(); transfer?.close(); reserved.forEach(assets::releaseRasterTileReservation) }
                    Toast.makeText(context, selectionTransferFailure, Toast.LENGTH_LONG).show()
                } finally {
                    withContext(Dispatchers.Main.immediate) {
                        view.selectionLayerTransferPending = false
                        view.refreshSelectionTransferPixels()
                    }
                }
            }
        }
    }
    fun installRasterCommit(view: InkCanvasView) {
        view.onPrepareMixedSelection = { layerId, nativeWidth ->
            val elements=page.elements.filter { it.layerId==layerId }
            if(elements.isEmpty()) null else {
                val release=assets.retainHistoryAssets(elements.mapNotNull { element -> when(element) {
                    is PageElement.Image -> element.assetPath
                    is PageElement.Fill -> element.maskAssetPath
                    is PageElement.Shape -> element.maskAssetPath
                    else -> null
                } })
                try { MixedSelectionSource(elements, assets.renderElementLayerBitmap(page, layerId, nativeWidth), release = release) }
                catch(failure: Throwable) { release(); throw failure }
            }
        }

        installSelectionTransfer(view)
        view.onLayerCreationRequested = { targetId, folder ->
            LayerCreationEditor(documentId, page.id, { currentMergePage }, rasterSurfaceRuntime,
                pendingRasterSaves, rasterCommitMutex, latestRasterAssets,
                { edit, undo -> onApplyLayerInsertion(documentId, page.id, edit, undo) },
                { id -> onSelectionTransferLayerChosen(id); view.selectLayerContent(id) }, gradientCommitScope,
                { Toast.makeText(context, settings.language.text("Could not create or restore layer; finish the current operation or unlock its folder", "无法新建或恢复图层，请完成当前操作或解锁目标文件夹"), Toast.LENGTH_SHORT).show() }
            ).create(view, targetId, folder)
        }
        view.onRulerLayerCreationRequested = { targetId, rulers ->
            LayerCreationEditor(documentId, page.id, { currentMergePage }, rasterSurfaceRuntime,
                pendingRasterSaves, rasterCommitMutex, latestRasterAssets,
                { edit, undo -> onApplyLayerInsertion(documentId, page.id, edit, undo) },
                { id -> onSelectionTransferLayerChosen(id); view.selectLayerContent(id) }, gradientCommitScope,
                { Toast.makeText(context, settings.language.text("Could not create the ruler layer; finish the current operation or unlock its folder", "无法新建尺规图层，请完成当前操作或解锁目标文件夹"), Toast.LENGTH_SHORT).show() }
            ).create(view, targetId, folder = false, rulers = rulers)
        }
        view.onStyledLayerCreationRequested = { targetId, style, onCreated ->
            view.pendingLayerStyle = style
            LayerCreationEditor(documentId, page.id, { currentMergePage }, rasterSurfaceRuntime,
                pendingRasterSaves, rasterCommitMutex, latestRasterAssets,
                { edit, undo -> onApplyLayerInsertion(documentId, page.id, edit, undo) },
                { id -> onSelectionTransferLayerChosen(id); view.selectLayerContent(id) }, gradientCommitScope,
                { view.pendingLayerStyle = null; Toast.makeText(context, settings.language.text("Could not create or restore layer; finish the current operation or unlock its folder", "无法新建或恢复图层，请完成当前操作或解锁目标文件夹"), Toast.LENGTH_SHORT).show() }
            ).create(view, targetId, folder = false, onCreated = onCreated)
        }
        view.onVectorLayerCreationRequested = { targetId ->
            LayerCreationEditor(documentId, page.id, { currentMergePage }, rasterSurfaceRuntime,
                pendingRasterSaves, rasterCommitMutex, latestRasterAssets,
                { edit, undo -> onApplyLayerInsertion(documentId, page.id, edit, undo) },
                { id -> onSelectionTransferLayerChosen(id); view.selectLayerContent(id) }, gradientCommitScope,
                { Toast.makeText(context, settings.language.text("Could not create the vector layer; finish the current operation or unlock its folder", "无法新建矢量图层，请完成当前操作或解锁目标文件夹"), Toast.LENGTH_SHORT).show() }
            ).create(view, targetId, folder = false, vector = true)
        }
        view.onAdjustmentLayerCreationRequested = { targetId, adjustment, onCreated ->
            LayerCreationEditor(documentId, page.id, { currentMergePage }, rasterSurfaceRuntime,
                pendingRasterSaves, rasterCommitMutex, latestRasterAssets,
                { edit, undo -> onApplyLayerInsertion(documentId, page.id, edit, undo) },
                { id -> onSelectionTransferLayerChosen(id); view.selectLayerContent(id) }, gradientCommitScope,
                { Toast.makeText(context, settings.language.text("Could not add adjustment layer", "无法添加调整图层"), Toast.LENGTH_SHORT).show() },
                assets,
            ).create(view, targetId, folder = false, adjustment = adjustment, onCreated = onCreated)
        }
        view.onLayerMergeRequested = { request ->
            LayerMergeController(context, documentId, assets, rasterSurfaceRuntime, rasterCommitMutex,
                latestRasterAssets, pendingRasterSaves, gradientCommitScope, { currentMergePage },
                { edit, undo, expected -> onApplyRasterLayerMerge(documentId, page.id, edit, undo, expected) },
                onSelectionTransferLayerChosen, settings.language).merge(view, request)
        }
        view.onRasterFilterPreviewRequested = { effect -> filterController.preview(view, view.selectionTransformLayerIds + view.activeLayerId, effect) }
        view.onRasterFilterFinished = { apply -> filterController.finish(view, apply) }
        // Correct line > Remove dust: the dragged area of the editing layer, by the sub tool's size and mode.
        view.onRemoveDust = { layerId, area ->
            val options = view.vectorEditOptions
            filterController.preview(view, setOf(layerId),
                app.inkloom.engine.v5.tools.RasterImageFilter.Effect.RemoveDust(options.dustSize, options.dustMode, view.inkColor,
                    if (options.dustReferOthers) DustReferenceLayers.of(view, layerId) else null), area)
            filterController.finish(view, true)
        }
        view.onLayerTreeRequested = { action, targetId, selectedIds ->
            LayerTreeController(context, documentId, page.id, assets, rasterSurfaceRuntime, rasterCommitMutex,
                latestRasterAssets, pendingRasterSaves, gradientCommitScope, { currentMergePage },
                { edit, undo, expected -> onApplyLayerTreeEdit(documentId, page.id, edit, undo, expected) },
                { id -> onSelectionTransferLayerChosen(id); view.selectLayerContent(id) }, settings.language)
                .execute(view, action, targetId, selectedIds)
        }

        view.onRasterLayerCommitted = commit@{ commit ->
            val layerId = commit.layerId
            val capturedPage = page
            val layer = capturedPage.layers.firstOrNull { it.id == layerId && it.isPaintSurfaceLayer() }
            if (layer == null || gradientCommitScope.coroutineContext[Job]?.isActive != true) {
                return@commit
            }
            pendingRasterSaves.incrementAndGet()
            gradientCommitScope.launch(NonCancellable) {
                var newReference: RasterTileSurfaceRef? = null
                var patch: RasterLayerPatch? = null
                try {
                    rasterCommitMutex.withLock {
                        patch = withContext(Dispatchers.Default) { commit.capturePatch() }
                        val capturedPatch = requireNotNull(patch)
                        val previous = latestRasterAssets[layerId] ?:
                            (layer.rasterTileSurface to layer.rasterRotationQuarterTurns)
                        val effectivePage = capturedPage.copy(layers = capturedPage.layers.map { candidate ->
                            if (candidate.id != layerId) candidate else candidate.copy(
                                rasterTileSurface = previous.first,
                                rasterRotationQuarterTurns = previous.second,
                            )
                        })
                        val surface = withContext(Dispatchers.Default) {
                            assets.composeVisibleRasterTilePatch(
                                page = effectivePage,
                                layerId = layerId,
                                patch = capturedPatch.bitmap,
                                patchLeft = capturedPatch.left,
                                patchTop = capturedPatch.top,
                                visibleSourceWidth = capturedPatch.sourceWidth,
                                visibleSourceHeight = capturedPatch.sourceHeight,
                                source = commit.snapshot,
                            )
                        }
                        newReference = withContext(Dispatchers.IO) {
                            assets.saveRasterTileSurface(surface, previous.first)
                        }
                        val savedReference = requireNotNull(newReference)
                        withContext(Dispatchers.Main.immediate) {
                            latestRasterAssets[layerId] = savedReference to previous.second
                            // The live surface can already contain later gestures. Associate this
                            // checkpoint with it before publishing the document reference so the
                            // resulting Compose update cannot replace newer pixels with older disk
                            // projection data. Document/Compose state is always published on main,
                            // even when a test or future host supplies a non-main parent scope.
                            rasterSurfaceRuntime.acceptPublished(capturedPage, layerId, savedReference, previous.second)
                            onSetLayerRasterTileSurface(documentId, capturedPage.id, layerId, savedReference, previous.second, commit.layerElements, commit.vector)
                        }
                        assets.releaseRasterTileReservation(savedReference)
                        newReference = null
                    }
                } catch (failure: Exception) {
                    // A full disk or unreadable layer file must not take the app down on a pen-up;
                    // the stroke stays on screen, unsaved, and the user is told.
                    android.util.Log.e("InkloomRaster", "Saving layer $layerId failed", failure)
                    Toast.makeText(context, rasterSaveFailure, Toast.LENGTH_LONG).show()
                } finally {
                    assets.releaseRasterTileReservation(newReference)
                    patch?.close()
                    pendingRasterSaves.decrementAndGet()
                }
            }
        }
    }
    val backgroundVisible = page.layers.firstOrNull { it.role == LayerRole.BACKGROUND }?.visible != false
    val background = remember(page.id, page.background, page.backgroundRotationQuarterTurns, page.crop, page.backgroundFrame, page.backgroundSourceCrop, page.colorManagement, backgroundVisible, rasterSurfaceRuntime.renderWidth) { if (backgroundVisible) runCatching { if(page.colorManagement.highPrecision || page.colorManagement.assignedProfile!=null || page.colorManagement.softProof) assets.renderManagedBackground(page,rasterSurfaceRuntime.renderWidth) else assets.renderBackground(page.background, rasterSurfaceRuntime.renderWidth, page.backgroundRotationQuarterTurns, page.backgroundSourceCrop ?: page.crop) }.getOrNull() else null }
    DisposableEffect(background) { onDispose { background?.recycle() } }
    val paperColor = (page.background as? PageBackground.Paper)?.colorArgb?.let(::Color) ?: Color.White
    val lockedLayerIds = page.layers.filter { LayerHierarchy.effectiveLocked(page.layers, it) || it.role == LayerRole.FOLDER }.mapTo(mutableSetOf()) { it.id }
    val layerOpacities = page.layers.associate { it.id to it.opacity }
    val layerBlendModes = page.layers.associate { it.id to it.blendMode }
    val layerOrder = page.layers.mapIndexed { index, layer -> layer.id to index }.toMap()
    val retainedLayerKeys = RetainedLayerRenderKey.forPage(page)
    // Animation folders with onion skin show their neighbouring cels faintly on screen; their light tables show under the drawings.
    // Check cel motion by key input with Prioritize display speed draws no onion skin while checking.
    val fastKeyCheck = animationPlay?.keyPreview != null && animationPlay.keyFast
    val onionSkin = remember(page.layers, page.transport.frame, fastKeyCheck) {
        if (fastKeyCheck) emptyMap() else app.inkloom.document.AnimationOnionSkin.cels(page.layers, page.transport.frame)
    }
    val lightTable = rememberLightTableImages(page, assets, rasterSurfaceRuntime.renderWidth)
    // Keyframed layers at the current frame, and the camera's path over the page clock when asked for.
    val keyFrame = app.inkloom.document.AnimationFrames.current(page)
    val checkerLook = LocalCanvasPreferences.current
    val keyedState = remember(page.layers, keyFrame) { app.inkloom.document.AnimationClock.stateAt(page, app.inkloom.document.AnimationClock.WHOLE_PAGE, keyFrame) }
    val keyedPoses = keyedState.poses
    // The camera path and field guides, of the 2D camera or the layer being edited (Preferences > Animation), and all layer borders.
    val guideLook = checkerLook.animation.menu
    val editingPath = guideLook.pathTarget == app.inkloom.settings.CameraPathTarget.EDITING_LAYERS
    val cameraPath = remember(page.camera, page.transport.showCameraPath, page.layers, editingPath, activeLayerId) {
        app.inkloom.document.AnimationGuides.path(page, editingPath, activeLayerId)
    }
    val fieldGuides = remember(page.camera, page.transport.fieldGuide, page.layers, page.width, page.height, editingPath, activeLayerId) {
        app.inkloom.document.AnimationGuides.fieldGuides(page, editingPath, activeLayerId)
    }
    val layerBorders = remember(page.layers, keyedPoses, page.width, page.height, guideLook.showAllLayerBorders) {
        if (guideLook.showAllLayerBorders) app.inkloom.document.AnimationGuides.layerBorders(page, keyedPoses) else emptyList()
    }
    // Movie layers show their frame at the current frame (Package K media hook).
    val elementPage = rememberMovieFramePage(page, keyFrame, assets)
    val layerElementBitmaps = remember(page.id, page.width, page.height, elementPage.elements, retainedLayerKeys, page.crop, page.backgroundRotationQuarterTurns, rasterSurfaceRuntime.renderWidth, page.colorManagement, onionSkin.keys) {
        elementPage.layers.mapNotNull { layer ->
            val elementIds = elementPage.elements.filter { it.layerId == layer.id }.mapTo(linkedSetOf(), PageElement::id)
            val onion = layer.id in onionSkin
            if (elementIds.isEmpty() || !(onion || LayerHierarchy.effectiveVisible(elementPage.layers, layer))) return@mapNotNull null
            // An onion-skin cel is a hidden layer: draw its objects as if it were shown.
            val shown = if (onion) layer.copy(visible = true) else layer
            val source = if (onion) elementPage.copy(layers = elementPage.layers.map { if (it.id == layer.id) shown else it }) else elementPage
            layer.id to renderRetainedLayerElements(assets, source, shown, rasterSurfaceRuntime.renderWidth)
        }.toMap()
    }
    DisposableEffect(layerElementBitmaps) { onDispose { layerElementBitmaps.values.forEach(LayerElementBitmaps::recycle) } }
    // This page-scoped runtime, rather than a disk-derived Compose value, owns editable pixels.
    // Brush imports, preset switches and asynchronous checkpoint publication are UI changes and
    // must never reconstruct or replace the live painting surface.
    val rasterLayerSurfaces = rasterSurfaceRuntime.reconcile(page, onionSkin.keys)
    val activeLayerGuide = page.layers.firstOrNull { it.id == activeLayerId && it.drawingAssist }?.drawingGuide
    val symmetryMode = activeLayerGuide?.let { enumOrDefault(it.symmetryMode, settings.symmetryMode) } ?: settings.symmetryMode
    val symmetryGuide = (activeLayerGuide?.let { SymmetryGuideState(it.symmetryCenterX, it.symmetryCenterY, it.symmetryAngleDegrees, it.symmetryLines, it.symmetryRotationOnly) }
        ?: SymmetryGuideState(settings.symmetryCenterX, settings.symmetryCenterY, settings.symmetryAngleDegrees, settings.symmetryLines, settings.symmetryRotationOnly)).normalized()
    val rulerEnabled = activeLayerGuide?.rulerEnabled ?: settings.rulerEnabled
    val rulerGuide = (activeLayerGuide?.let { RulerGuideState(it.rulerCenterX, it.rulerCenterY, it.rulerAngleDegrees, it.rulerSnapDegrees) }
        ?: RulerGuideState(settings.rulerCenterX, settings.rulerCenterY, settings.rulerAngleDegrees, settings.rulerSnapDegrees)).normalized()
    val canvasGuide = (activeLayerGuide?.let { CanvasGuideState(it.gridSnapEnabled, it.gridSpacing, it.alignmentGuidesEnabled, it.verticalGuideX, it.horizontalGuideY) }
        ?: CanvasGuideState(settings.gridSnapEnabled, settings.gridSpacing, settings.alignmentGuidesEnabled, settings.verticalGuideX, settings.horizontalGuideY))
        .let { app.inkloom.settings.ViewSnapCodec.applyTo(settings, it) }.normalized()
    // Existing documents keep their historical page-wide assist behavior until at least one
    // paint layer explicitly opts in. From that point, assistance follows the layer badges.
    val hasLayerDrawingAssist = page.layers.any { it.drawingAssist }
    val activeDrawingAssist = !hasLayerDrawingAssist || page.layers.firstOrNull { it.id == activeLayerId }?.drawingAssist == true
    val gradientDefinition = GradientDefinition(
        kind = settings.gradientKind,
        edgeMode = settings.gradientEdgeMode,
        reverse = settings.gradientReverse,
        dither = settings.gradientDither,
        ellipseRatio = settings.gradientEllipseRatio,
        stops = GradientColors.normalize(settings.gradientStops).mapIndexed { index, stop ->
            (if (index == 0) stop.copy(colorArgb = brushColor.toUInt().toLong()) else stop).let { if (tool == EditorTool.GRADIENT) GradientColors.withOpacity(it, brushOpacity) else it }
        },
    ).normalized()
    BoxWithConstraints(
        modifier
            .graphicsLayer(
                scaleX = if (viewportState.mirrored) -viewportState.scale else viewportState.scale,
                scaleY = if (viewportState.flippedVertically) -viewportState.scale else viewportState.scale,
                translationX = viewportState.panX,
                translationY = viewportState.panY,
                rotationZ = viewportState.rotationDegrees,
            )
            // An infinite canvas has no edge: no shadow, and the paper runs on around it.
            .then(if (page.infinite) Modifier else Modifier.shadow(3.dp, RoundedCornerShape(4.dp)))
            .background(paperColor),
    ) {
        val density = LocalDensity.current
        val canvasWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val canvasHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        AndroidView(
            factory = { context -> CanvasHost(context).also { host ->
                val view = host.canvasView
                view.bindDocumentSelectionState(documentSelectionState)
                view.tool = tool
                view.layerPickMode = layerPickMode
                view.onLayerPickCandidates = onLayerPickCandidates
                view.onLayerPickPreview = onLayerPickPreview
                view.forceNavigation = forceNavigation
                view.rotateNavigation = rotateNavigation
                view.undoSteps = settings.undoSteps
                view.externalViewportGestures = false
                view.viewportScale = viewportState.scale
                view.viewportPanX = viewportState.panX
                view.viewportPanY = viewportState.panY
                view.viewportRotationDegrees = viewportState.rotationDegrees
                view.viewportMirrored = viewportState.mirrored
                view.viewportFlippedVertically = viewportState.flippedVertically
                view.onShapeCommitted = { onElement(documentId, page.id, PageCropTransform.unproject(it, page.crop)) }
                view.onQuickShapeCommitted = { projected ->
                    val committed = PageCropTransform.unproject(projected, page.crop)
                    onElement(documentId, page.id, committed)
                    onSelectElement(committed.id)
                    onBeginQuickShapeEdit()
                }
                view.onGradientCommitted = { sx, sy, ex, ey, definition, mask -> commitGradient(view.activeLayerId, sx, sy, ex, ey, definition, mask) }
                installFillCommit(view)
                installRasterCommit(view)
                view.onViewportScale = onZoom
                view.onViewportPinch = onPinch
                view.onViewportPan = onPan
                view.onViewportRotate = onRotate
                view.onViewportRotateAround = onRotateAround
                view.pdfGotoLinks = renderedPage.pdfGotoLinks
                view.onPdfGotoLink = onPdfGotoLink
                view.onPageSwipe = onPageSwipe
                view.onUndoGesture = onUndoGesture
                view.onRedoGesture = onRedoGesture
                view.onCanvasContact = onCanvasContact
                view.onBackKey = onBackKey
                view.onColorDropCommitted = onColorDropCommitted
                view.onSelectionActiveChanged = onSelectionActiveChanged
                view.singleFingerDoubleTapUndo = settings.singleFingerDoubleTapUndo
                view.fillSensitivity = settings.fillSensitivity
                view.fillSubTool = settings.fillSubTool
                view.fillCloseGapPixels = settings.fillCloseGapPixels
                view.fillAreaScalingPixels = app.inkloom.settings.FillExtras.areaScaling(settings)
                view.fillTargetMode = settings.fillTargetMode
                view.fillTargetColor = settings.fillTargetColor
                view.fillExpansionShape = settings.fillExpansionShape
                view.fillAntiAlias = settings.fillAntiAlias
                view.fillConnectedOnly = settings.fillConnectedOnly
                view.fillEnclosedTransparent = settings.fillEnclosedTransparent
                view.fillTransparencyTolerance = settings.fillTransparencyTolerance
                view.fillNarrowAreas = settings.fillNarrowAreas
                view.fillBlendMode = settings.fillBlendMode
                view.gradientBlendMode = settings.gradientBlendMode
                view.gradientCreatesLayer = settings.gradientCreatesLayer
                view.gradientStartFromCenter = settings.gradientStartFromCenter
                view.gradientContourPaint = settings.gradientContourPaint
                view.symmetryMode = symmetryMode
                view.symmetryGuide = symmetryGuide
                view.onSymmetryGuideChanged = onSymmetryGuideChange
                view.symmetryAssisted = activeDrawingAssist
                view.twoFingerDoubleTapUndo = settings.twoFingerDoubleTapUndo
                view.threeFingerTapRedo = settings.threeFingerTapRedo
                view.fingerGestureSettings = FingerGestureSettings.from(settings)
                view.twoFingerRotationEnabled = settings.twoFingerRotation && !settings.continuousPages
                view.onInputDiagnostic = onInputDiagnostic
                view.showStrokeTraceOverlay = settings.showStrokeTraceOverlay
                view.onColorSampled = onColorSampled
                view.onColorPicked = { picked -> app.inkloom.settings.ColorSetLibraryStore(context).registerPicked(picked) }
                view.onBrushSizeAdjusted = onBrushSizeAdjusted
                view.onKeyInputDiagnostic = onKeyInputDiagnostic
                view.onMotionInputDiagnostic = onMotionInputDiagnostic
                view.onShortcutAction = onShortcutAction
                view.rulerEnabled = rulerEnabled
                view.rulerGuide = rulerGuide
                view.onRulerGuideChanged = onRulerGuideChange
                view.rulerAssisted = activeDrawingAssist
                view.canvasGuideState = canvasGuide
                view.onCanvasGuideChanged = onCanvasGuideChange
                view.gradientDefinition = gradientDefinition
                view.gradientAngleSnapEnabled = settings.gradientAngleSnapEnabled
                view.gradientAngleSnapDegrees = settings.gradientAngleSnapDegrees
                view.editableGradient = (renderedPage.elements.firstOrNull { it.id == selectedElementId } as? PageElement.Shape)?.takeIf { it.gradientDefinition() != null && tool == EditorTool.SELECT }
                view.onGradientHandleChanged = { updated -> onElement(documentId, page.id, PageCropTransform.unproject(updated, page.crop)) }
                view.shortcutBindings = settings.shortcutBindings
                view.shortcutAxisBindings = settings.shortcutAxisBindings
                view.shortcutButtonBindings = settings.shortcutButtonBindings
                view.post { view.requestFocus() }
                editorBridge?.canvas = view
                onView(view)
            } },
            update = { host ->
                val view = host.canvasView
                view.bindDocumentSelectionState(documentSelectionState)
                view.pendingDocumentSaves = pendingRasterSaves::get
                view.tool = tool
                view.layerPickMode = layerPickMode
                view.onLayerPickCandidates = onLayerPickCandidates
                view.onLayerPickPreview = onLayerPickPreview
                view.forceNavigation = forceNavigation
                view.rotateNavigation = rotateNavigation
                view.undoSteps = settings.undoSteps
                view.externalViewportGestures = false
                view.viewportScale = viewportState.scale
                view.viewportPanX = viewportState.panX
                view.viewportPanY = viewportState.panY
                view.viewportRotationDegrees = viewportState.rotationDegrees
                view.viewportMirrored = viewportState.mirrored
                view.viewportFlippedVertically = viewportState.flippedVertically
                view.setDocumentLayers(page.layers)
                view.setVectorLayers(page.layers.mapNotNull { layer -> layer.vector?.let { layer.id to it } }.toMap(), page.crop)
                view.vectorEraseMode = settings.vectorEraseMode
                view.vectorMagnet = settings.vectorMagnetOptions
                view.fillVectorCenterLines = settings.fillVectorCenterLines
                bindCanvasRulers(view, page, activeLayerId, settings) { layerId, rulers -> onSetLayerRulers(documentId, page.id, layerId, rulers) }
                moveAppWideRulers(view, settings, onAppWideRulersMoved)
                view.setProtectedLayerIds(lockedLayerIds)
                view.setColorManagement(page.colorManagement)
                view.setPageBackground(background, PageCropTransform.project(page).backgroundFrame?.let {
                    android.graphics.RectF(it.left / renderedPage.width, it.top / renderedPage.height,
                        (it.left + it.width) / renderedPage.width, (it.top + it.height) / renderedPage.height) })
                view.setLayerElementBitmaps(layerElementBitmaps, page.elements)
                view.pageHasImportedBackground = page.background !is PageBackground.Paper
                view.renderTextFreeReferenceLayer = { layerId, elements ->
                    renderRetainedLayerElements(assets, page.copy(elements = elements),
                        page.layers.first { it.id == layerId }, rasterSurfaceRuntime.renderWidth, excludeText = true)
                }
                view.setRasterLayerSurfaces(filterController.presentationSurfaces(rasterLayerSurfaces))
                view.activeLayerId = activeLayerId
                view.selectionTransformLayerIds = transformLayerIds
                // Edit layers with active keyframes: the other layers show half see-through.
                view.layerOpacities = animationPlay?.editingKeyedLayer?.let { editing -> layerOpacities.mapValues { (id, o) -> if (id == editing) o else o * .5f } } ?: layerOpacities
                view.layerBlendModes = layerBlendModes
                view.layerColorReplacements = page.layers.mapNotNull { layer ->
                    layer.colorReplacement?.let { layer.id to it }
                }.toMap()
                view.alphaLockedLayers = page.layers.filter { it.alphaLock }.mapTo(mutableSetOf()) { it.id }
                view.alphaLockBaseContentIds = page.layers.filter { it.alphaLock }.associate { it.id to it.alphaLockBaseContentIds.toSet() }
                view.clippedLayers = page.layers.filter { it.clippedToBelow }.mapTo(mutableSetOf()) { it.id }
                view.layerMasks = page.layers.mapNotNull { layer -> layer.mask?.let { layer.id to it } }.toMap()
                view.bindLayerMaskSurfaces(layerMaskSurfaces)
                view.layerOrder = page.layers.filter { it.role !in setOf(LayerRole.BACKGROUND, LayerRole.FOLDER) && LayerHierarchy.effectiveVisible(page.layers, it) }.map(InkLayer::id)
                view.onionSkin = onionSkin
                view.lightTableImages = lightTable
                view.keyedPoses = animationPlay?.editingKeyedLayer?.let { keyedPoses - it } ?: keyedPoses
                view.keyedMaskPoses = animationPlay?.editingKeyedLayer?.let { keyedState.maskPoses - it } ?: keyedState.maskPoses
                view.keyFrame = keyFrame
                view.cameraTrack = page.camera
                view.cameraPath = cameraPath
                view.cameraFieldGuides = fieldGuides
                view.layerBorders = layerBorders
                view.animationFrames = page.animationProject.takeIf { page.layers.any { it.animation != null } }?.let { it.outputFrame to it.titleSafe }
                // The Object tool's frame sets the key at the current frame: the layer's, or the 2D camera's.
                view.onFrameLineWidthAdjusted = { folderId, lineWidth -> editorBridge?.commandHost?.animation?.pageEdit { current ->
                    current.copy(layers = current.layers.map { if (it.id == folderId) it.copy(frame = it.frame?.copy(lineWidth = lineWidth)) else it }) } }
                view.onMoveTone = { layerId, dx, dy -> editorBridge?.commandHost?.animation?.pageEdit { app.inkloom.document.MoveLayerTargets.moveTone(it, layerId, dx, dy) } }
                view.onKeyframeChanged = { target ->
                    editorBridge?.commandHost?.animation?.pageEdit { current ->
                        when (target) {
                            is KeyframeTarget.Layer -> if (target.mask) app.inkloom.document.LayerMotionEdits.setMaskPose(current, target.layerId, keyFrame, target.pose)
                                else app.inkloom.document.LayerMotionEdits.setPose(current, target.layerId, keyFrame, target.pose)
                            is KeyframeTarget.Camera -> app.inkloom.document.CameraFraming.setPose(current, keyFrame, target.pose)
                        }
                    }
                }
                // The Light table tool acts on the light table layer the timeline's light table picked, or one picked on the canvas.
                view.lightTableToolOn = animationPlay?.lightTableTool == true
                view.editTimelineStep = if (animationPlay?.editTimelineTool == true) { by -> editorBridge?.commandHost?.animation?.pageEdit { app.inkloom.document.AnimationFrames.step(it, by) } } else null
                view.lightTableSelected = animationPlay?.lightTableEntry
                view.onLightTableSelected = { animationPlay?.lightTableEntry = it.entry.id }
                view.onLightTableChanged = { image ->
                    editorBridge?.commandHost?.animation?.pageEdit { current ->
                        app.inkloom.document.AnimationLightTable.change(current, image.folderId, image.entry.id) { image.entry }
                    }
                }
                view.displayLayerOrder = if (onionSkin.isEmpty()) emptyList() else page.layers.filter {
                    it.role !in setOf(LayerRole.BACKGROUND, LayerRole.FOLDER) && (it.id in onionSkin || LayerHierarchy.effectiveVisible(page.layers, it))
                }.map(InkLayer::id)
                view.pixelArt = renderedPage.pixelArt
                view.infinitePage = page.infinite
                view.pendingRasterSaves = pendingRasterSaves::get
                view.pixelGrid = settings.pixelGrid
                view.pixelWrap = settings.pixelWrap
                view.pixelDither = app.inkloom.pixel.DitherLevel.entries.firstOrNull { it.name == checkerLook.pixelDither } ?: app.inkloom.pixel.DitherLevel.HALF
                view.pixelBrush = checkerLook.pixelBrush
                view.pixelGuideGrid = settings.pixelGuideGrid
                view.pixelLinkedTiles = settings.pixelLinkedTiles
                view.comicGuides = comicGuides
                view.paletteOverlayArgb = app.inkloom.document.LayerPaletteDisplay.canvasColor(page.layers)?.let {
                    layerPaletteColor(it).copy(alpha = app.inkloom.document.LayerPaletteDisplay.CANVAS_OVERLAY_ALPHA).toArgb()
                }
                view.cameraFrame = cameraFrame?.takeIf { app.inkloom.settings.ViewSnapCodec.decode(settings.viewSnap, settings.gridSnapEnabled).cameraFrame }
                view.pixelPageSize = kotlin.math.ceil(renderedPage.width).toInt() to kotlin.math.ceil(renderedPage.height).toInt()
                // View > Transparent area shows the checkerboard where the hidden paper was; otherwise it stays white.
                val viewSwitches = app.inkloom.settings.ViewSnapCodec.decode(settings.viewSnap, settings.gridSnapEnabled)
                // View > Paper off hides the paper on screen; the transparent parts then show the checkerboard.
                val transparentArea = !viewSwitches.paper || !backgroundVisible && viewSwitches.transparentArea
                view.pagePaperColor = if (renderedPage.background is PageBackground.Paper && !transparentArea) (if (backgroundVisible) renderedPage.background.colorArgb.toInt() else AndroidColor.WHITE) else null
                view.transparentChecker = if (transparentArea) checkerLook.let { it.checkerColor1.toInt() to it.checkerColor2.toInt() } else null
                view.pagePaperDensity = (renderedPage.background as? PageBackground.Paper)?.density ?: PaperDensity.DENSE
                view.pagePaperPattern = (renderedPage.background as? PageBackground.Paper)?.pattern?.takeIf { backgroundVisible && viewSwitches.paper }
                view.shapeKind = shapeKind
                view.shapeFigure = shapeFigure
                view.figureTool.sides = settings.figurePolygonSides
                view.figureTool.options = settings.figureOptions
                view.pageModelWidth = renderedPage.width; DisplayUnits.brushPageWidth = renderedPage.width
                view.pageDpi = page.dpi; DisplayUnits.dpi = page.dpi
                view.grayTonesWhenScaledDown = checkerLook.toneScaleDownGray
                view.pageModelHeight = renderedPage.height
                view.onShapeCommitted = { onElement(documentId, page.id, PageCropTransform.unproject(it, page.crop)) }
                view.onQuickShapeCommitted = { projected ->
                    val committed = PageCropTransform.unproject(projected, page.crop)
                    onElement(documentId, page.id, committed)
                    onSelectElement(committed.id)
                    onBeginQuickShapeEdit()
                }
                view.onGradientCommitted = { sx, sy, ex, ey, definition, mask -> commitGradient(view.activeLayerId, sx, sy, ex, ey, definition, mask) }
                installFillCommit(view)
                installRasterCommit(view)
                view.applyBrushConfiguration(tool, settings, activeBrush, brushSize, brushOpacity, colorPreview.foreground ?: brushColor, eraserPreset, colorPreview.secondary ?: secondaryBrushColor,
                    borrowPaintTipForEraser = borrowPaintTipForEraser, borrowPaintTipForSmudge = borrowPaintTipForSmudge)
                view.onViewportScale = onZoom
                view.onViewportPinch = onPinch
                view.onViewportPan = onPan
                view.onViewportRotate = onRotate
                view.onViewportRotateAround = onRotateAround
                view.pdfGotoLinks = renderedPage.pdfGotoLinks
                view.onPdfGotoLink = onPdfGotoLink
                view.onPageSwipe = onPageSwipe
                view.onUndoGesture = onUndoGesture
                view.onRedoGesture = onRedoGesture
                view.onCanvasContact = onCanvasContact
                view.onBackKey = onBackKey
                view.onColorDropCommitted = onColorDropCommitted
                view.onSelectionActiveChanged = onSelectionActiveChanged
                view.singleFingerDoubleTapUndo = settings.singleFingerDoubleTapUndo
                view.fillSensitivity = settings.fillSensitivity
                view.fillSubTool = settings.fillSubTool
                view.fillCloseGapPixels = settings.fillCloseGapPixels
                view.fillAreaScalingPixels = app.inkloom.settings.FillExtras.areaScaling(settings)
                view.fillTargetMode = settings.fillTargetMode
                view.fillTargetColor = settings.fillTargetColor
                view.fillExpansionShape = settings.fillExpansionShape
                view.fillAntiAlias = settings.fillAntiAlias
                view.fillConnectedOnly = settings.fillConnectedOnly
                view.fillEnclosedTransparent = settings.fillEnclosedTransparent
                view.fillTransparencyTolerance = settings.fillTransparencyTolerance
                view.fillNarrowAreas = settings.fillNarrowAreas
                view.fillBlendMode = settings.fillBlendMode
                view.gradientBlendMode = settings.gradientBlendMode
                view.gradientCreatesLayer = settings.gradientCreatesLayer
                view.gradientStartFromCenter = settings.gradientStartFromCenter
                view.gradientContourPaint = settings.gradientContourPaint
                view.symmetryMode = symmetryMode
                view.symmetryGuide = symmetryGuide
                view.onSymmetryGuideChanged = onSymmetryGuideChange
                view.symmetryAssisted = activeDrawingAssist
                view.twoFingerDoubleTapUndo = settings.twoFingerDoubleTapUndo
                view.threeFingerTapRedo = settings.threeFingerTapRedo
                view.fingerGestureSettings = FingerGestureSettings.from(settings)
                view.twoFingerRotationEnabled = settings.twoFingerRotation && !settings.continuousPages
                view.onInputDiagnostic = onInputDiagnostic
                view.showStrokeTraceOverlay = settings.showStrokeTraceOverlay
                view.onColorSampled = onColorSampled
                view.onColorPicked = { picked -> app.inkloom.settings.ColorSetLibraryStore(context).registerPicked(picked) }
                view.onBrushSizeAdjusted = onBrushSizeAdjusted
                view.onKeyInputDiagnostic = onKeyInputDiagnostic
                view.onMotionInputDiagnostic = onMotionInputDiagnostic
                view.onShortcutAction = onShortcutAction
                view.rulerEnabled = rulerEnabled
                view.rulerGuide = rulerGuide
                view.onRulerGuideChanged = onRulerGuideChange
                view.rulerAssisted = activeDrawingAssist
                view.canvasGuideState = canvasGuide
                view.onCanvasGuideChanged = onCanvasGuideChange
                view.gradientDefinition = gradientDefinition
                view.gradientAngleSnapEnabled = settings.gradientAngleSnapEnabled
                view.gradientAngleSnapDegrees = settings.gradientAngleSnapDegrees
                view.editableGradient = (renderedPage.elements.firstOrNull { it.id == selectedElementId } as? PageElement.Shape)?.takeIf { it.gradientDefinition() != null && tool == EditorTool.SELECT }
                view.onGradientHandleChanged = { updated -> onElement(documentId, page.id, PageCropTransform.unproject(updated, page.crop)) }
                view.shortcutBindings = settings.shortcutBindings
                view.shortcutAxisBindings = settings.shortcutAxisBindings
                view.shortcutButtonBindings = settings.shortcutButtonBindings
            },
            modifier = Modifier.fillMaxSize().semantics { contentDescription = "Ink canvas" },
        )
        Box(Modifier.fillMaxSize()) {
            searchBounds?.let { PageCropTransform.project(it, page.crop) }?.let { bounds ->
                Canvas(Modifier.fillMaxSize()) {
                    val topLeft = Offset(bounds.left * size.width, bounds.top * size.height)
                    val highlightSize = androidx.compose.ui.geometry.Size((bounds.right - bounds.left) * size.width, (bounds.bottom - bounds.top) * size.height)
                    drawRect(app.inkloom.ui.theme.Accent.copy(alpha = .2f), topLeft = topLeft, size = highlightSize)
                    drawRect(app.inkloom.ui.theme.Accent, topLeft = topLeft, size = highlightSize, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                }
            }
        }
    }
}

internal fun InkCanvasView.applyBrushPresetV5Configuration(
    preset: BrushPresetV5,
    settings: AppSettings,
    brushSize: Float = preset.tip.size,
    brushOpacity: Float = preset.deposition.opacity,
    brushColor: Int = AndroidColor.rgb(17, 17, 17),
    prepareAssets: Boolean = true,
) {
    val compiled = CompiledBrushProgramV5.compile(preset)
    feedbackLanguage = settings.language
    globalStrokeStabilization = settings.globalStrokeStabilization
    globalMotionFiltering = app.inkloom.brushpresetv5.MotionFilteringSettings(settings.globalMotionFiltering, settings.globalMotionExpression, settings.stabilizerLevel)
    switchInputConfiguration(EditorTool.PEN, preset.identity.id)
    setCompiledBrushProgramV5(compiled, prepareAssets = prepareAssets)
    fingerDrawingEnabled = settings.fingerDrawing
    drawAndHoldEnabled = settings.drawAndHoldEnabled
    drawAndHoldDelayMillis = settings.drawAndHoldDelayMillis
    singleFingerDoubleTapUndo = settings.singleFingerDoubleTapUndo
    pageSwipeEnabled = settings.swipeToTurnPages && !settings.continuousPages
    twoFingerDoubleTapUndo = settings.twoFingerDoubleTapUndo
    threeFingerTapRedo = settings.threeFingerTapRedo
    fingerGestureSettings = FingerGestureSettings.from(settings)
    pressureSensitivity = settings.pressureSensitivity
    pressureMinimumInput = settings.pressureMinimumInput
    pressureMaximumInput = settings.pressureMaximumInput
    pressureResponseCurve = settings.pressureResponseCurve
    primaryButtonAction = settings.stylusPrimaryButton
    secondaryButtonAction = settings.stylusSecondaryButton
    primaryButtonTrigger = settings.stylusPrimaryTrigger
    secondaryButtonTrigger = settings.stylusSecondaryTrigger
    baseWidth = brushSize
    inkOpacity = brushOpacity
    inkColor = brushColor
    brushId = preset.identity.renderBrushId
    brushRenderSeed = preset.renderSeed
    notifyHoverCursorStyleChanged()
}

/** [program]'s eraser twin, compiled once per preset; a brush whose engine cannot erase stays as it is. */
private fun InkCanvasView.transparentInkProgram(program: CompiledBrushProgramV5): CompiledBrushProgramV5 {
    val cached = transparentInkPrograms
    if (cached != null && cached.first == program.preset) return cached.second ?: program
    val eraser = app.inkloom.color.TransparentInk.eraserOf(program.preset)?.let(CompiledBrushProgramV5::compile)
    transparentInkPrograms = program.preset to eraser
    return eraser ?: program
}

internal fun InkCanvasView.applyBrushConfiguration(
    selectedTool: EditorTool,
    settings: AppSettings,
    selectedBrush: ImportedBrush?,
    brushSize: Float,
    brushOpacity: Float,
    brushColor: Int,
    eraserPreset: EraserPreset,
    secondaryBrushColor: Int = AndroidColor.WHITE,
    borrowPaintTipForEraser: Boolean = false,
    borrowPaintTipForSmudge: Boolean = false,
) {
    // A delayed Compose frame or hardware-button transition must never carry a normal paint
    // descriptor into eraser mode. Imported erasers remain full brush presets; other brushes are
    // discarded at this boundary and the selected system eraser preset is used instead.
    val activeBrush = if (selectedTool == EditorTool.ERASER && !borrowPaintTipForEraser)
        selectedBrush?.takeIf(BrushRoleClassifier::isEraser) else selectedBrush
    // Direct draw figures paint with the brush, so the shape tool then needs one too.
    val paintTool = selectedTool in setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER) ||
        selectedTool == EditorTool.SHAPE && shapeFigure != null
    feedbackLanguage = settings.language
    val defaultPreset = if (paintTool && activeBrush == null) BrushPresetV5(
            identity = PresetIdentity(
                id = when (selectedTool) {
                    EditorTool.ERASER -> "system-default-eraser"
                    EditorTool.HIGHLIGHTER -> "system-default-highlighter"
                    else -> "system-default-pen"
                },
                name = when (selectedTool) {
                    EditorTool.ERASER -> "Default Eraser"
                    EditorTool.HIGHLIGHTER -> "Default Highlighter"
                    else -> "Default Pen"
                },
                family = BrushFamily.INK,
                renderBrushId = when (selectedTool) {
                    EditorTool.ERASER -> "system-default-eraser"
                    EditorTool.HIGHLIGHTER -> "system-highlighter"
                    else -> "system-pen"
                },
            ),
            renderSeed = when (selectedTool) {
                EditorTool.ERASER -> 0x45A5E
                EditorTool.HIGHLIGHTER -> 0x41A11
                else -> 0x1A9E
            },
            output = if (selectedTool == EditorTool.ERASER) BrushOutput.ERASE else BrushOutput.PAINT,
            tip = TipSettings(
                size = brushSize,
                hardness = if (selectedTool == EditorTool.ERASER) eraserPreset.hardness else 1f,
            ),
            deposition = DepositionSettings(
                opacity = if (selectedTool == EditorTool.ERASER) eraserPreset.opacity else brushOpacity,
                flow = 1f,
            ),
            dynamics = DynamicsSettings(
                pressure = PressureMappings(
                    widthEnabled = if (selectedTool == EditorTool.ERASER) eraserPreset.pressureSize else selectedTool == EditorTool.PEN,
                    widthMinimum = .35f,
                ),
                tilt = TiltMappings(),
            ),
        ) else null
    val compiledProgram = when {
        !paintTool || activeBrush?.toolBinding?.isSupported == false -> null
        activeBrush != null && selectedTool == EditorTool.ERASER && borrowPaintTipForEraser ->
            BrushToolTipReuse.forEraser(activeBrush.v5PresetJson).getOrNull()
                ?.let(compiledBrushProgramV5Cache::resolvePreset)
        activeBrush != null -> compiledBrushProgramV5Cache.resolveEncoded(activeBrush.v5PresetJson)
        else -> compiledBrushProgramV5Cache.resolvePreset(requireNotNull(defaultPreset))
    }
    // The Figure tool lays its own blending mode, starting and ending and corners over the brush.
    val figureBrush = if (selectedTool == EditorTool.SHAPE) app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences).figureBrush else null
    val toolProgram = figureBrush?.let { brush -> compiledProgram?.let { FigureBrushPrograms.of(it, brush) } } ?: compiledProgram
    // The transparent drawing colour turns a paint brush or figure into an eraser with its own tip.
    val erasesWithTransparentInk = paintTool && selectedTool != EditorTool.ERASER && app.inkloom.color.TransparentInk.isTransparent(brushColor)
    setCompiledBrushProgramV5(
        if (erasesWithTransparentInk) toolProgram?.let(::transparentInkProgram) else toolProgram,
        required = paintTool,
        sourceBrush = activeBrush,
    )
    switchInputConfiguration(selectedTool, activeBrush?.id)
    fingerDrawingEnabled = settings.fingerDrawing
    drawAndHoldEnabled = settings.drawAndHoldEnabled
    drawAndHoldDelayMillis = settings.drawAndHoldDelayMillis
    singleFingerDoubleTapUndo = settings.singleFingerDoubleTapUndo
    pageSwipeEnabled = settings.swipeToTurnPages && !settings.continuousPages
    twoFingerDoubleTapUndo = settings.twoFingerDoubleTapUndo
    threeFingerTapRedo = settings.threeFingerTapRedo
    fingerGestureSettings = FingerGestureSettings.from(settings)
    globalStrokeStabilization = settings.globalStrokeStabilization
    globalMotionFiltering = app.inkloom.brushpresetv5.MotionFilteringSettings(settings.globalMotionFiltering, settings.globalMotionExpression, settings.stabilizerLevel)
    pressureSensitivity = settings.pressureSensitivity
    pressureMinimumInput = settings.pressureMinimumInput
    pressureMaximumInput = settings.pressureMaximumInput
    pressureResponseCurve = settings.pressureResponseCurve
    primaryButtonAction = settings.stylusPrimaryButton
    secondaryButtonAction = settings.stylusSecondaryButton
    primaryButtonTrigger = settings.stylusPrimaryTrigger
    secondaryButtonTrigger = settings.stylusSecondaryTrigger
    selectionShape = settings.selectionShape
    selectionBrushSize = settings.selectionBrushSize
    selectionPenProgram = compiledBrushProgramV5Cache.resolvePreset(SelectionPenBrush.preset(settings))
    selectionMaskVisibility = settings.selectionMaskVisibility
    selectionThreshold = settings.selectionThreshold
    selectionContiguous = settings.selectionContiguous
    selectionEnclosedTransparent = settings.selectionEnclosedTransparent
    selectionTransparencyTolerance = settings.selectionTransparencyTolerance
    selectionCloseGapLevel = settings.selectionCloseGapLevel
    lassoMultipleInput = settings.lassoMultipleInput
    selectionInterpolation = settings.selectionInterpolation
    transformDragInterpolation = settings.transformDragResampling
    transformPreviewInterpolation = settings.transformPreviewResampling
    liquifyMode = activeBrush?.toolBinding?.liquifyMode ?: LiquifyMode.PUSH
    liquifyStrength = ((activeBrush?.flow ?: .55f) * settings.liquifyStrengthScale).coerceIn(0f, 1f)
    liquifyHardness = activeBrush?.hardness ?: .5f
    liquifyDistortion = settings.liquifyDistortion
    liquifyMomentum = settings.liquifyMomentum
    selectionMode = settings.selectionMode
    selectionFilter = settings.selectionFilter
    referenceTarget = ToolReference.of(settings, tool)
    referenceMultipleTarget = settings.referenceMultipleTarget
    excludeDraftLayersFromReference = settings.excludeDraftLayersFromReference
    excludeLockedLayersFromReference = settings.excludeLockedLayersFromReference
    excludeActiveLayerFromReference = settings.excludeActiveLayerFromReference
    excludePaperFromReference = settings.excludePaperFromReference
    excludeImportedBackgroundFromReference = settings.excludeImportedBackgroundFromReference
    excludeTextFromReference = settings.excludeTextFromReference
    eyedropperReferenceTarget = settings.eyedropperReferenceTarget
    eyedropperIncludePaper = settings.eyedropperIncludePaper
    fillSensitivity = settings.fillSensitivity
    canvasPreferences = settings.canvasPreferences
    fillSubTool = settings.fillSubTool
    fillCloseGapPixels = settings.fillCloseGapPixels
    fillAreaScalingPixels = app.inkloom.settings.FillExtras.areaScaling(settings)
    fillTargetMode = settings.fillTargetMode
    fillTargetColor = settings.fillTargetColor
    fillExpansionShape = settings.fillExpansionShape
    fillAntiAlias = settings.fillAntiAlias
    fillConnectedOnly = settings.fillConnectedOnly
    fillEnclosedTransparent = settings.fillEnclosedTransparent
    fillTransparencyTolerance = settings.fillTransparencyTolerance
    fillNarrowAreas = settings.fillNarrowAreas
    fillBlendMode = settings.fillBlendMode
    gradientBlendMode = settings.gradientBlendMode
    gradientCreatesLayer = settings.gradientCreatesLayer
    gradientStartFromCenter = settings.gradientStartFromCenter
    gradientContourPaint = settings.gradientContourPaint
    correctLineMode = settings.correctLineMode
    vectorEditOptions = app.inkloom.settings.VectorEditOptions.decode(settings.vectorEditOptions)
    correctLineAmount = settings.correctLineAmount
    baseWidth = brushSize
    brushSizeSyncViewScale = activeBrush?.sizeSyncViewScale ?: false
    val importedEraser = activeBrush?.takeIf { selectedTool == EditorTool.ERASER &&
        (BrushRoleClassifier.isEraser(it) || borrowPaintTipForEraser) }
    eraserWidth = if (importedEraser != null) brushSize else settings.eraserSize
    eraserHardness = importedEraser?.hardness ?: eraserPreset.hardness
    eraserOpacity = importedEraser?.let { brushOpacity * it.flow }?.coerceIn(.01f, 1f) ?: eraserPreset.opacity
    eraserPressureSize = importedEraser?.sizePressureEnabled ?: eraserPreset.pressureSize
    eraserTipAssetPath = importedEraser?.tipPreviewPath
    inkOpacity = brushOpacity
    inkColor = brushColor
    secondaryInkColor = secondaryBrushColor
    brushId = activeBrush?.renderBrushId ?: activeBrush?.id
        ?: if (selectedTool == EditorTool.HIGHLIGHTER) "system-highlighter" else "system-pen"
    brushRenderSeed = activeBrush?.renderSeed ?: brushId.hashCode()
    brushSpacing = activeBrush?.spacing ?: .12f
    brushSpacingMode = activeBrush?.spacingMode ?: BrushGap.FIXED
    brushAntiAliasMode = figureBrush?.antiAlias ?: activeBrush?.antiAliasMode ?: BrushAntiAlias.MEDIUM
    brushColorMix = activeBrush?.colorMix ?: 0f
    val borrowedSmudge = if (selectedTool == EditorTool.SMUDGE && borrowPaintTipForSmudge)
        BrushToolTipReuse.forSmudge(activeBrush?.v5PresetJson).getOrNull() else null
    setBorrowedSmudgeTip(borrowedSmudge)
    smudgeHardness = borrowedSmudge?.tip?.hardness ?: activeBrush?.hardness ?: .5f
    smudgeBlendMode = activeBrush?.toolBinding?.blendMode ?: app.inkloom.model.BlendToolMode.SMEAR
    smudgeWidthPressure = borrowedSmudge?.dynamics?.pressure?.let { pressure ->
        app.inkloom.engine.v5.material.PressureResponse(pressure.widthEnabled, pressure.widthMinimum,
            pressure.widthCurve.map { it.x to it.y })
    } ?: app.inkloom.engine.v5.material.PressureResponse.CONSTANT
    smudgeStrength = borrowedSmudge?.let { (brushOpacity * it.deposition.opacity * it.deposition.flow).coerceIn(0f, 1f) } ?: 1f
    cloneStamp.enabled = selectedTool == EditorTool.SMUDGE && BrushRoleClassifier.isClone(activeBrush)
    cloneStamp.opacity = brushOpacity.coerceIn(0f, 1f)
    cloneStamp.hardness = activeBrush?.hardness ?: .6f
    cloneStamp.aligned = settings.cloneAligned
    rasterToolMotionFiltering = compiledBrushProgramV5Cache.resolveEncoded(activeBrush?.v5PresetJson)?.preset?.stroke?.motionFiltering ?: app.inkloom.brushpresetv5.MotionFilteringSettings()
    rasterToolStrokeStabilization = if (selectedTool in setOf(EditorTool.SMUDGE, EditorTool.LIQUIFY)) {
        compiledBrushProgramV5Cache.resolveEncoded(activeBrush?.v5PresetJson)?.strokeShaping?.smoothing ?: 0f
    } else 0f
    notifyHoverCursorStyleChanged()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ObjectElementView(
    element: PageElement,
    page: InkPage,
    layerOpacity: Float,
    selected: Boolean,
    editable: Boolean,
    canvasWidth: androidx.compose.ui.unit.Dp,
    canvasHeight: androidx.compose.ui.unit.Dp,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    onSelect: () -> Unit,
    onChange: (PageElement) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    internalLinkLabel: String?,
    onOpenInternalLink: (String, String) -> Unit,
    settings: AppSettings,
    activeBrush: ImportedBrush?,
    brushSize: Float,
    brushOpacity: Float,
    brushColor: Int,
    eraserPreset: EraserPreset,
    showContent: Boolean = true,
    modifier: Modifier = Modifier,
    /** A contact that ended without moving (the Object tool's Selection mode). */
    onTap: () -> Unit = {},
    /** A drag by page fractions; null moves this object alone through [onChange]. */
    onMove: ((Float, Float) -> Unit)? = null,
) {
    // Content is already painted by InkCanvasView. A disabled clickable still participates
    // in Compose hit testing and used to cover the entire page after a full-page fill.
    // Only actual object editing needs this transparent interaction plane.
    if (!showContent && !editable && !selected) return
    val context = LocalContext.current
    val elementAssets = remember(context) { DocumentAssetService(context) }
    val language = LocalUiLanguage.current
    var dragX by remember(element.id) { mutableFloatStateOf(0f) }
    var dragY by remember(element.id) { mutableFloatStateOf(0f) }
    var editing by remember(element.id) { mutableStateOf(false) }
    val warpedBounds = element.deformation?.let { element.displayBounds(page.width, page.height) }
    val displayX = warpedBounds?.minOf { it.x }?.div(page.width) ?: element.x
    val displayY = warpedBounds?.minOf { it.y }?.div(page.height) ?: element.y
    val displayWidth = warpedBounds?.let { it.maxOf { p -> p.x } - it.minOf { p -> p.x } } ?: element.width
    val displayHeight = warpedBounds?.let { it.maxOf { p -> p.y } - it.minOf { p -> p.y } } ?: element.height
    val objectWidth = (canvasWidth * (displayWidth / page.width)).coerceIn(54.dp, canvasWidth)
    val objectHeight = (canvasHeight * (displayHeight / page.height)).coerceIn(42.dp, canvasHeight)
    val gradientForHandles = (element as? PageElement.Shape)?.takeIf { selected && editable && it.gradientDefinition() != null }
    // The gesture outlives recompositions: it reads the object, page and callbacks as they are now (a second drag starts from where the first ended).
    val currentElement by rememberUpdatedState(element)
    val currentPage by rememberUpdatedState(page)
    val currentSettings by rememberUpdatedState(settings)
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnChange by rememberUpdatedState(onChange)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val gestureModifier = if (editable) Modifier.pointerInput(element.id, canvasWidthPx, canvasHeightPx, gradientForHandles != null) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val passToCanvas = gradientForHandles != null && run {
                val handles = listOf(
                    (gradientForHandles.gradientStartX * canvasWidthPx) to (gradientForHandles.gradientStartY * canvasHeightPx),
                    (gradientForHandles.gradientEndX * canvasWidthPx) to (gradientForHandles.gradientEndY * canvasHeightPx),
                )
                val radius = viewConfiguration.touchSlop * 3f
                handles.any { (hx, hy) ->
                    val dx = down.position.x - hx; val dy = down.position.y - hy
                    (dx * dx + dy * dy) <= radius * radius
                }
            }
            if (passToCanvas) {
                return@awaitEachGesture
            }
            currentOnSelect()
            var dx = 0f
            var dy = 0f
            var single = true
            var moved = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (event.changes.size > 1) {
                    change.consume()
                    dragX = 0f; dragY = 0f; single = false
                    break
                }
                dx += change.positionChange().x
                dy += change.positionChange().y
                change.consume()
                // View > Snap: the object snaps to the others and the canvas as it moves, with the guides shown.
                // Preferences > Tool > Movement before a drag starts: pen jitter on a tap moves nothing.
                if (!moved && kotlin.math.hypot(dx, dy) <= dragStartSlopPx()) { if (!change.pressed) break else continue }
                moved = true
                val snap = snappedElementMove(currentElement, currentPage, dx / canvasWidthPx, dy / canvasHeightPx, currentSettings, canvasWidthPx)
                ActiveViewSnap.guideX = snap.guideX; ActiveViewSnap.guideY = snap.guideY
                dragX = dx + snap.dx * canvasWidthPx; dragY = dy + snap.dy * canvasHeightPx
                if (!change.pressed) break
            }
            if (moved) {
                currentOnMove?.invoke(dragX / canvasWidthPx, dragY / canvasHeightPx) ?: currentOnChange(moveElement(currentElement, dragX / canvasWidthPx, dragY / canvasHeightPx))
            } else if (single) currentOnTap()
            ActiveViewSnap.guideX = null; ActiveViewSnap.guideY = null
            dragX = 0f; dragY = 0f
        }
    } else Modifier
    Box(
        modifier
            .offset(x = canvasWidth * displayX, y = canvasHeight * displayY)
            .size(objectWidth, objectHeight)
            .graphicsLayer(rotationZ = if (warpedBounds == null) element.rotationDegrees else 0f, alpha = (element.opacity * layerOpacity).coerceIn(0f, 1f), translationX = dragX, translationY = dragY)
            .then(if (selected) Modifier.border(2.dp, Sage, RoundedCornerShape(5.dp)) else Modifier)
            .then(gestureModifier)
            .combinedClickable(
                enabled = editable,
                onClick = onSelect,
                onDoubleClick = {
                    onSelect()
                    when (element) {
                        is PageElement.Sticky, is PageElement.Text, is PageElement.Balloon -> editing = true
                        is PageElement.Link -> if (InternalLinkTarget.isInternal(element)) {
                            val documentId = element.targetDocumentId
                            val pageId = element.targetPageId
                            if (documentId != null && pageId != null) onOpenInternalLink(documentId, pageId)
                        } else openLink(context, element.url, language)
                        else -> Unit
                    }
                },
            ),
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer(alpha = if (showContent) 1f else 0f)) {
            when (element) {
            is PageElement.Text -> {
                val scaledTextSize = (element.textSize * canvasWidth.value / page.width).coerceIn(10f, 40f)
                val fontsRoot = LocalContext.current.filesDir
                val typeface = remember(element.fontFamily) { app.inkloom.document.TextTypefaces.base(fontsRoot, element.fontFamily) }
                Text(
                    RichTextFormatter.displayText(element.text, element.listStyle),
                    color = Color(element.colorArgb),
                    fontSize = scaledTextSize.sp,
                    fontFamily = typeface?.let { androidx.compose.ui.text.font.FontFamily(it) },
                    letterSpacing = element.letterSpacing.coerceIn(-.1f, .5f).em,
                    lineHeight = (scaledTextSize * element.lineSpacing.coerceIn(.8f, 2f)).sp,
                    fontWeight = if (element.bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (element.italic) FontStyle.Italic else FontStyle.Normal,
                    textDecoration = if (element.underline) TextDecoration.Underline else TextDecoration.None,
                    textAlign = when (element.alignment) { InkTextAlignment.START -> TextAlign.Start; InkTextAlignment.CENTER -> TextAlign.Center; InkTextAlignment.END -> TextAlign.End },
                    modifier = Modifier.fillMaxSize().padding(5.dp),
                )
            }
            is PageElement.Sticky -> Card(Modifier.fillMaxSize(), colors = CardDefaults.cardColors(containerColor = Color(element.colorArgb), contentColor = Color.DarkGray)) {
                Box(Modifier.fillMaxSize()) {
                    Text(
                        if (element.collapsed) element.text.lineSequence().firstOrNull().orEmpty() else element.text,
                        Modifier.padding(10.dp),
                        maxLines = if (element.collapsed) 1 else 12,
                    )
                }
            }
            is PageElement.Shape -> Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                val color = Color(element.colorArgb)
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(element.strokeWidth.coerceIn(1f, 40f))
                val triangle = androidx.compose.ui.graphics.Path().apply { moveTo(size.width / 2f, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                val diamond = androidx.compose.ui.graphics.Path().apply { moveTo(size.width / 2f, 0f); lineTo(size.width, size.height / 2f); lineTo(size.width / 2f, size.height); lineTo(0f, size.height / 2f); close() }
                val freeform = androidx.compose.ui.graphics.Path().apply {
                    element.path.firstOrNull()?.let { first ->
                        moveTo(first.x * size.width, first.y * size.height)
                        for (index in 1 until element.path.size) { val vertex = element.path[index]; lineTo(vertex.x * size.width, vertex.y * size.height) }
                        close()
                    }
                }
                element.fillArgb?.let { fill ->
                    val gradientDefinition = element.gradientDefinition()
                    if (element.kind == ShapeKind.RECTANGLE && gradientDefinition != null) {
                        drawIntoCanvas { composeCanvas ->
                            val nativeCanvas = composeCanvas.nativeCanvas
                            val nativePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                isDither = gradientDefinition.dither
                                shader = GradientShaderFactory.create(
                                    gradientDefinition,
                                    element.gradientStartX * size.width,
                                    element.gradientStartY * size.height,
                                    element.gradientEndX * size.width,
                                    element.gradientEndY * size.height,
                                )
                            }
                            val maskPath = element.maskAssetPath
                            if (maskPath == null) {
                                nativeCanvas.drawRect(0f, 0f, size.width, size.height, nativePaint)
                            } else {
                                val checkpoint = nativeCanvas.saveLayer(0f, 0f, size.width, size.height, null)
                                val maskDrawn = elementAssets.drawFillMask(
                                    nativeCanvas,
                                    maskPath,
                                    android.graphics.RectF(0f, 0f, size.width, size.height),
                                    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG),
                                )
                                if (maskDrawn) {
                                    nativePaint.blendMode = android.graphics.BlendMode.SRC_IN
                                    nativeCanvas.drawRect(0f, 0f, size.width, size.height, nativePaint)
                                    nativePaint.blendMode = null
                                }
                                nativeCanvas.restoreToCount(checkpoint)
                            }
                        }
                    } else when (element.kind) { ShapeKind.ELLIPSE -> drawOval(Color(fill)); ShapeKind.RECTANGLE -> drawRect(Color(fill)); ShapeKind.TRIANGLE -> drawPath(triangle, Color(fill)); ShapeKind.DIAMOND -> drawPath(diamond, Color(fill)); ShapeKind.FREEFORM -> drawPath(freeform, Color(fill)); else -> Unit }
                }
                if (element.strokeWidth > 0f) when (element.kind) {
                    ShapeKind.ELLIPSE -> drawOval(color, style = stroke)
                    ShapeKind.RECTANGLE -> drawRect(color, style = stroke)
                    ShapeKind.TRIANGLE -> drawPath(triangle, color, style = stroke)
                    ShapeKind.DIAMOND -> drawPath(diamond, color, style = stroke)
                    ShapeKind.LINE -> drawLine(color, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = element.strokeWidth)
                    ShapeKind.ARROW -> { val y = size.height / 2f; drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = element.strokeWidth); drawLine(color, Offset(size.width, y), Offset(size.width - 24f, y - 16f), strokeWidth = element.strokeWidth); drawLine(color, Offset(size.width, y), Offset(size.width - 24f, y + 16f), strokeWidth = element.strokeWidth) }
                    ShapeKind.FREEFORM -> drawPath(freeform, color, style = stroke)
                }
            }
            is PageElement.Image -> {
                val normalizedCrop = element.crop.normalized()
                val bitmap = remember(element.assetPath, normalizedCrop) { ImageAssetDecoder.decodeCropped(element.assetPath, normalizedCrop) }
                DisposableEffect(bitmap) { onDispose { bitmap?.recycle() } }
                val maskModifier = when (element.mask) {
                    ImageMask.RECTANGLE -> Modifier
                    ImageMask.ROUNDED -> Modifier.clip(RoundedCornerShape((element.cornerRadius * canvasWidth.value / page.width).coerceIn(0f, 120f).dp))
                    ImageMask.OVAL -> Modifier.clip(CircleShape)
                }
                if (bitmap != null) androidx.compose.foundation.Image(bitmap.asImageBitmap(), tr("Page image", "页面图片"), Modifier.fillMaxSize().then(maskModifier), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize().background(Workspace), contentAlignment = Alignment.Center) { Text(tr("Image unavailable", "图片不可用"), color = MutedInk, fontSize = 11.sp) }
            }
            is PageElement.Fill -> {
                Canvas(Modifier.fillMaxSize()) {
                    drawIntoCanvas { composeCanvas ->
                        elementAssets.drawFillMask(
                            composeCanvas.nativeCanvas,
                            element.maskAssetPath,
                            android.graphics.RectF(0f, 0f, size.width, size.height),
                            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
                                colorFilter = android.graphics.PorterDuffColorFilter(
                                    element.colorArgb.toInt(),
                                    android.graphics.PorterDuff.Mode.SRC_IN,
                                )
                            },
                        )
                    }
                }
            }
            is PageElement.Balloon -> Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { BalloonRenderer.draw(it.nativeCanvas, element, 0f, 0f, size.width, size.height, size.width / element.width.coerceAtLeast(1f), page) }
            }
            is PageElement.Link -> Card(Modifier.fillMaxSize(), colors = CardDefaults.cardColors(containerColor = Color(0xFFE7E7E7), contentColor = Color(0xFF111111))) {
                Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = Color.White) { Icon(InkloomIcons.Link, null, Modifier.padding(10.dp), tint = Color(0xFF111111)) }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(element.title, maxLines = 1, fontWeight = FontWeight.SemiBold)
                        Text(internalLinkLabel ?: LinkTarget.displayDestination(element.url), color = Color(0xFF626262), fontSize = 11.sp, maxLines = 1)
                    }
                    IconButton(onClick = {
                        val documentId = element.targetDocumentId
                        val pageId = element.targetPageId
                        if (InternalLinkTarget.isInternal(element) && documentId != null && pageId != null) onOpenInternalLink(documentId, pageId)
                        else openLink(context, element.url, language)
                    }) { Icon(if (InternalLinkTarget.isInternal(element)) InkloomIcons.Branch else InkloomIcons.External, tr("Open link", "打开链接")) }
                }
            }
            }
        }
        if (selected && editable) Surface(Modifier.align(Alignment.TopEnd).offset(y = (-38).dp), shape = RoundedCornerShape(12.dp), color = Paper, shadowElevation = 4.dp) {
            Row {
                if (element is PageElement.Sticky) {
                    IconButton(onClick = { onChange(element.copy(collapsed = !element.collapsed)) }, modifier = Modifier.size(36.dp)) { Icon(if (element.collapsed) InkloomIcons.UnfoldMore else InkloomIcons.UnfoldLess, if (element.collapsed) tr("Expand sticky note", "展开便签") else tr("Collapse sticky note", "折叠便签"), Modifier.size(18.dp)) }
                }
                if (element is PageElement.Link) IconButton(onClick = {
                    val documentId = element.targetDocumentId
                    val pageId = element.targetPageId
                    if (InternalLinkTarget.isInternal(element) && documentId != null && pageId != null) onOpenInternalLink(documentId, pageId)
                    else openLink(context, element.url, language)
                }, modifier = Modifier.size(36.dp)) { Icon(InkloomIcons.External, tr("Open link", "打开链接"), Modifier.size(18.dp)) }
                IconButton(onClick = { editing = true }, modifier = Modifier.size(36.dp)) { Icon(InkloomIcons.Properties, tr("Edit object", "编辑对象"), Modifier.size(18.dp)) }
                IconButton(onClick = onDuplicate, modifier = Modifier.size(36.dp)) { Icon(InkloomIcons.Copy, tr("Duplicate object", "复制对象"), Modifier.size(18.dp)) }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) { Icon(InkloomIcons.Trash, tr("Delete object", "删除对象"), Modifier.size(18.dp)) }
            }
        }
    }
    // Tail tips sit outside the balloon's box, so their handles live on a page-sized layer.
    if (selected && editable && element is PageElement.Balloon && element.deformation == null)
        BalloonTailHandles(element, page.width, page.height, modifier.size(canvasWidth, canvasHeight), onChange)
    if (selected && editable && element is PageElement.Text && element.deformation == null && element.circle == null && settings.textTool.more.showHandle)
        TextTransformHandles(element, page.width, page.height, settings.textTool.more, modifier.size(canvasWidth, canvasHeight), onChange)
    if (editing) ElementEditorDialog(element, onDismiss = { editing = false }, onSave = { onChange(it); editing = false })
}
@Composable
private fun ImageTransformPreview(image: PageElement.Image) {
    val crop = image.crop.normalized()
    val bitmap = remember(image.assetPath, crop) { ImageAssetDecoder.decodeCropped(image.assetPath, crop) }
    DisposableEffect(bitmap) { onDispose { bitmap?.recycle() } }
    BoxWithConstraints(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(8.dp)).background(Workspace), contentAlignment = Alignment.Center) {
        val ratio = (image.width / image.height.coerceAtLeast(1f)).coerceIn(.01f, 100f)
        val previewWidth = minOf(maxWidth.value * .8f, maxHeight.value * .8f * ratio)
        val shape = when (image.mask) {
            ImageMask.RECTANGLE -> androidx.compose.ui.graphics.RectangleShape
            ImageMask.ROUNDED -> RoundedCornerShape((image.cornerRadius / image.width.coerceAtLeast(1f) * previewWidth).dp)
            ImageMask.OVAL -> CircleShape
        }
        bitmap?.let { pixels ->
            Image(pixels.asImageBitmap(), tr("Image transform preview", "图片变换预览"), contentScale = ContentScale.FillBounds,
                modifier = Modifier.size(previewWidth.dp, (previewWidth / ratio).dp).graphicsLayer(rotationZ = image.rotationDegrees, alpha = image.opacity).clip(shape))
        }
    }
}

@Composable
internal fun ElementEditorDialog(element: PageElement, onDismiss: () -> Unit, onSave: (PageElement) -> Unit) {
    var draft by remember(element.id) { mutableStateOf(element) }
    val defaultLinkedPageTitle = tr("Linked page", "链接页面")
    val normalizedDraftLink = (draft as? PageElement.Link)?.takeUnless(InternalLinkTarget::isInternal)?.let { LinkTarget.normalize(it.url) }
    val canSave = (draft as? PageElement.Link)?.let { InternalLinkTarget.isInternal(it) || normalizedDraftLink != null } ?: true
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (element is PageElement.Image) tr("Transform image", "变换图片") else tr("Object properties", "对象属性")) },
        text = { LazyColumn(Modifier.dialogContentWidth(340.dp, 520.dp).heightIn(max = 520.dp).semantics { contentDescription = "Object properties content" }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val image = draft as? PageElement.Image
            if (image != null) {
                item { ImageTransformPreview(image) }
                item { BrushSettingSlider("Width", image.width, 40f..3200f) { draft = image.copy(width = it) } }
                item { BrushSettingSlider("Height", image.height, 40f..4526f) { draft = image.copy(height = it) } }
                item { BrushSettingSlider("Rotation", image.rotationDegrees, -180f..180f) { draft = image.copy(rotationDegrees = it) } }
            }
            when (val current = draft) {
                is PageElement.Text -> {
                    item { StyledTextField(current) { draft = it } }
                    item { BrushSettingSlider("Text size", current.textSize, 16f..160f) { draft = current.copy(textSize = it) } }
                    item { TextFontField(current.fontFamily, LocalUiLanguage.current) { draft = current.copy(fontFamily = it) } }
                    item { BrushSettingSlider("Letter spacing", current.letterSpacing * 100f, -10f..50f) { draft = current.copy(letterSpacing = it / 100f) } }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioFilterChip(selected = current.bold, onClick = { draft = current.copy(bold = !current.bold) }, label = { Text(tr("Bold", "粗体"), fontWeight = FontWeight.Bold) })
                        StudioFilterChip(selected = current.italic, onClick = { draft = current.copy(italic = !current.italic) }, label = { Text(tr("Italic", "斜体"), fontStyle = FontStyle.Italic) })
                        StudioFilterChip(selected = current.underline, onClick = { draft = current.copy(underline = !current.underline) }, label = { Text(tr("Underline", "下划线"), textDecoration = TextDecoration.Underline) })
                    } }
                    item { Text(tr("Alignment", "对齐方式"), color = MutedInk, fontSize = 11.sp); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { InkTextAlignment.entries.forEach { alignment -> StudioFilterChip(selected = current.alignment == alignment, onClick = { draft = current.copy(alignment = alignment) }, label = { Text(localizedTextAlignment(alignment)) }) } } }
                    item { Text(tr("List style", "列表样式"), color = MutedInk, fontSize = 11.sp); LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { TextListStyle.entries.forEach { style -> item { StudioFilterChip(selected = current.listStyle == style, onClick = { draft = current.copy(listStyle = style) }, label = { Text(localizedListStyle(style)) }) } } } }
                    item { BrushSettingSlider("Line spacing", current.lineSpacing, .8f..2f) { draft = current.copy(lineSpacing = it) } }
                    item { MangaTextControls(current) { draft = it } }
                    item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(tr("Color", "颜色"), Modifier.weight(1f)); BrushColorPicker(current.colorArgb.toInt(), onColor = { draft = current.copy(colorArgb = it.toUInt().toLong()) }) } }
                }
                is PageElement.Sticky -> {
                    item { StudioOutlinedTextField(current.text, { draft = current.copy(text = it) }, label = { Text(tr("Note", "便签")) }, minLines = 4, modifier = Modifier.fillMaxWidth()) }
                    item { SettingSwitch("Collapsed", current.collapsed) { draft = current.copy(collapsed = it) } }
                    item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(tr("Color", "颜色"), Modifier.weight(1f)); BrushColorPicker(current.colorArgb.toInt(), onColor = { draft = current.copy(colorArgb = it.toUInt().toLong()) }) } }
                }
                is PageElement.Shape -> {
                    item { LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { ShapeKind.entries.forEach { kind -> item { StudioFilterChip(selected = current.kind == kind, onClick = {
                        val path = if (kind == ShapeKind.FREEFORM && current.path.size < 3) listOf(ShapeVertex(0f, 0f), ShapeVertex(1f, 0f), ShapeVertex(1f, 1f), ShapeVertex(0f, 1f)) else current.path
                        draft = current.copy(kind = kind, path = path)
                    }, label = { Text(localizedShapeKind(kind)) }) } } } }
                    item { BrushSettingSlider("Stroke width", current.strokeWidth, 1f..40f) { draft = current.copy(strokeWidth = it) } }
                    item { SettingSwitch("Fill", current.fillArgb != null) { draft = current.copy(fillArgb = if (it) 0x33111111 else null) } }
                    item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(tr("Stroke color", "描边颜色"), Modifier.weight(1f)); BrushColorPicker(current.colorArgb.toInt(), onColor = { draft = current.copy(colorArgb = it.toUInt().toLong()) }) } }
                }
                is PageElement.Image -> {
                    if (current.source != null) item { FileObjectControls(current) { draft = it } }
                    item { Text(tr("Mask", "蒙版"), color = MutedInk, fontSize = 11.sp); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { ImageMask.entries.forEach { mask -> StudioFilterChip(selected = current.mask == mask, onClick = { draft = current.copy(mask = mask) }, label = { Text(localizedImageMask(mask)) }) } } }
                    if (current.mask == ImageMask.ROUNDED) item { BrushSettingSlider("Corner radius", current.cornerRadius, 0f..200f) { draft = current.copy(cornerRadius = it) } }
                    item { Text(tr("Crop edges", "裁剪边缘"), color = MutedInk, fontSize = 11.sp) }
                    item { BrushSettingSlider("Left", current.crop.left, 0f..0.95f) { draft = current.copy(crop = current.crop.copy(left = it).normalized()) } }
                    item { BrushSettingSlider("Top", current.crop.top, 0f..0.95f) { draft = current.copy(crop = current.crop.copy(top = it).normalized()) } }
                    item { BrushSettingSlider("Right", current.crop.right, 0.05f..1f) { draft = current.copy(crop = current.crop.copy(right = it).normalized()) } }
                    item { BrushSettingSlider("Bottom", current.crop.bottom, 0.05f..1f) { draft = current.copy(crop = current.crop.copy(bottom = it).normalized()) } }
                    item { OutlinedButton(onClick = { draft = current.copy(crop = ImageCrop()) }, modifier = Modifier.fillMaxWidth()) { Icon(InkloomIcons.Reset, null); Spacer(Modifier.width(8.dp)); Text(tr("Reset crop", "重置裁剪")) } }
                }
                is PageElement.Link -> {
                    item { StudioOutlinedTextField(current.title, { draft = current.copy(title = it) }, label = { Text(tr("Title", "标题")) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    if (InternalLinkTarget.isInternal(current)) item {
                        Text(tr("Links to a notebook page", "链接到笔记页面"), color = MutedInk, fontSize = 12.sp)
                    } else item { StudioOutlinedTextField(current.url, { draft = current.copy(url = it) }, label = { Text(tr("Web, email, or phone address", "网页、邮箱或电话号码")) }, isError = LinkTarget.normalize(current.url) == null, supportingText = { Text(if (LinkTarget.normalize(current.url) == null) tr("Use a valid http, https, mailto, or tel address.", "请输入有效的 http、https、mailto 或 tel 地址。") else LinkTarget.displayDestination(current.url)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                }
                is PageElement.Balloon -> item { BalloonProperties(current) { draft = it } }
                is PageElement.Fill -> {
                    item { Text(tr("Fill color", "填充颜色") + ": #" + "%08X".format(current.colorArgb), color = MutedInk, fontSize = 11.sp) }
                }
            }
            item { BrushSettingSlider("Opacity", draft.opacity, .05f..1f) { draft = setElementOpacity(draft, it) } }
            if (draft !is PageElement.Image) {
                item { BrushSettingSlider("Rotation", draft.rotationDegrees, -180f..180f) { draft = setElementRotation(draft, it) } }
                item { BrushSettingSlider("Width", draft.width, 40f..1600f) { draft = setElementSize(draft, it, draft.height) } }
                item { BrushSettingSlider("Height", draft.height, 40f..2263f) { draft = setElementSize(draft, draft.width, it) } }
            }
        } },
        confirmButton = { Button(enabled = canSave, onClick = {
            val saved = (draft as? PageElement.Link)?.let { link ->
                if (InternalLinkTarget.isInternal(link)) link.copy(title = link.title.trim().ifBlank { defaultLinkedPageTitle })
                else {
                    val url = normalizedDraftLink ?: return@Button
                    link.copy(title = link.title.trim().ifBlank { LinkTarget.displayDestination(url, 48) }, url = url)
                }
            } ?: draft
            onSave(saved)
        }) { Text(tr("Save", "保存")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
    )
}

/** How far past the page edge an object may be dragged, as a share of the page, the same either side. */
private const val OFF_PAGE = .98f

internal fun moveElement(element: PageElement, dx: Float, dy: Float): PageElement = when (element) {
    is PageElement.Text -> element.copy(x = (element.x + dx).coerceIn(-OFF_PAGE, OFF_PAGE), y = (element.y + dy).coerceIn(-OFF_PAGE, OFF_PAGE))
    is PageElement.Sticky -> element.copy(x = (element.x + dx).coerceIn(-OFF_PAGE, OFF_PAGE), y = (element.y + dy).coerceIn(-OFF_PAGE, OFF_PAGE))
    is PageElement.Shape -> element.copy(x = (element.x + dx).coerceIn(-OFF_PAGE, OFF_PAGE), y = (element.y + dy).coerceIn(-OFF_PAGE, OFF_PAGE))
    is PageElement.Image -> element.copy(x = (element.x + dx).coerceIn(-OFF_PAGE, OFF_PAGE), y = (element.y + dy).coerceIn(-OFF_PAGE, OFF_PAGE))
    is PageElement.Fill -> element.copy(x = (element.x + dx).coerceIn(-OFF_PAGE, OFF_PAGE), y = (element.y + dy).coerceIn(-OFF_PAGE, OFF_PAGE))
    is PageElement.Link -> element.copy(x = (element.x + dx).coerceIn(-OFF_PAGE, OFF_PAGE), y = (element.y + dy).coerceIn(-OFF_PAGE, OFF_PAGE))
    is PageElement.Balloon -> element.copy(x = (element.x + dx).coerceIn(-OFF_PAGE, OFF_PAGE), y = (element.y + dy).coerceIn(-OFF_PAGE, OFF_PAGE))
}

private fun setElementSize(element: PageElement, width: Float, height: Float): PageElement = when (element) { is PageElement.Text -> element.copy(width = width, height = height); is PageElement.Sticky -> element.copy(width = width, height = height); is PageElement.Shape -> element.copy(width = width, height = height); is PageElement.Image -> element.copy(width = width, height = height); is PageElement.Fill -> element.copy(width = width, height = height); is PageElement.Link -> element.copy(width = width, height = height); is PageElement.Balloon -> element.copy(width = width, height = height) }
private fun setElementRotation(element: PageElement, value: Float): PageElement = when (element) { is PageElement.Text -> element.copy(rotationDegrees = value); is PageElement.Sticky -> element.copy(rotationDegrees = value); is PageElement.Shape -> element.copy(rotationDegrees = value); is PageElement.Image -> element.copy(rotationDegrees = value); is PageElement.Fill -> element.copy(rotationDegrees = value); is PageElement.Link -> element.copy(rotationDegrees = value); is PageElement.Balloon -> element.copy(rotationDegrees = value) }
private fun setElementOpacity(element: PageElement, value: Float): PageElement = when (element) { is PageElement.Text -> element.copy(opacity = value); is PageElement.Sticky -> element.copy(opacity = value); is PageElement.Shape -> element.copy(opacity = value); is PageElement.Image -> element.copy(opacity = value); is PageElement.Fill -> element.copy(opacity = value); is PageElement.Link -> element.copy(opacity = value); is PageElement.Balloon -> element.copy(opacity = value) }

private fun openLink(context: android.content.Context, rawUrl: String, language: UiLanguage) {
    val url = LinkTarget.normalize(rawUrl)
    if (url == null) {
        Toast.makeText(context, language.text("This link is not valid or supported.", "此链接无效或不受支持。"), Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    }.onFailure {
        Toast.makeText(context, language.text("No app can open this link.", "没有应用可以打开此链接。"), Toast.LENGTH_SHORT).show()
    }
}

private inline fun <reified T : Enum<T>> enumOrDefault(name: String, fallback: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: fallback

/**
 * The page's raster surfaces at its render width. A function of its own on purpose: inside PaperCanvas
 * the debug build's dexer (D8, debug mode) overwrote the render width's register with 0, so opening any
 * page threw "renderWidth must be positive"; release-mode dexing was not affected.
 */
@Composable
private fun rememberRasterSurfaceRuntime(
    documentId: String, pageId: String, width: Float, height: Float, pixelArt: Boolean, highPrecision: Boolean,
    loader: (InkPage, String, Int) -> app.inkloom.engine.v5.surface.PixelTileSurface,
): RasterLayerSurfaceRuntime {
    val renderWidth = remember(width, height, pixelArt) { CanvasRasterResolution.forDimensions(width, height, pixelArt) }
    return remember(documentId, pageId, renderWidth, highPrecision) { RasterLayerSurfaceRuntime(renderWidth = renderWidth, loader = loader) }
}
