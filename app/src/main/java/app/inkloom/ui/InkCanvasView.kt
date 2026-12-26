package app.inkloom.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.DragEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import android.view.ViewConfiguration
import androidx.annotation.WorkerThread
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.BuildConfig
import app.inkloom.brushpresetv5.BrushFamily as BrushFamilyV5
import app.inkloom.brushpresetv5.BrushOutput as BrushOutputV5
import app.inkloom.brushpresetv5.BrushExecutionCapabilityResolver
import app.inkloom.brushpresetv5.BrushExecutionCapabilityResolution
import app.inkloom.brushpresetv5.CompiledBrushProgramV5
import app.inkloom.brushpresetv5.CompiledBrushProgramV5Cache
import app.inkloom.brushpresetv5.RenderBackend as RenderBackendV5
import app.inkloom.brushpresetv5.ProceduralTipKind
import app.inkloom.engine.v5.diagnostics.StrokeTrace
import app.inkloom.engine.v5.diagnostics.BrushExecutionFingerprint
import app.inkloom.engine.v5.diagnostics.BrushExecutionFingerprints
import app.inkloom.engine.v5.diagnostics.BrushExecutionIdentity
import app.inkloom.engine.v5.history.EngineTransaction
import app.inkloom.engine.v5.history.EngineTransactionJournal
import app.inkloom.engine.v5.history.HistoryList
import app.inkloom.engine.v5.history.HistoryStep
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.android.PixelTileCanvasRenderer
import app.inkloom.engine.v5.android.MaskTileCanvasRenderer
import app.inkloom.engine.v5.android.LayerContentProjectionCache
import app.inkloom.engine.v5.composite.PixelGroupProjectionCache
import app.inkloom.engine.v5.composite.PixelProjectionNode
import app.inkloom.document.LayerCompositingTree
import app.inkloom.document.PageSwipe
import app.inkloom.document.LayerCompositingNode
import app.inkloom.engine.v5.composite.PixelLayerProjectionInput
import app.inkloom.engine.v5.composite.PixelActiveDeltaBlend
import app.inkloom.engine.v5.selection.AlphaMaskOperation
import app.inkloom.engine.v5.surface.MaskComposeMode
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.MaskTileTransactionRecord
import app.inkloom.engine.v5.surface.MaskTileWriteTransaction
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.RasterSelectionClipboard
import app.inkloom.engine.v5.surface.RasterSelectionContent
import app.inkloom.engine.v5.input.InputTool
import app.inkloom.engine.v5.material.BrushTipMaskCache
import app.inkloom.engine.v5.material.BrushTipMaskRequest
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.material.GrainMaskRequest
import app.inkloom.engine.v5.material.PressureResponse
import app.inkloom.engine.v5.material.TiltResponse
import app.inkloom.engine.v5.raster.DryBlend
import app.inkloom.engine.v5.raster.DualBrushCompositeDefinition
import app.inkloom.engine.v5.raster.DualBrushCompositeMode
import app.inkloom.engine.v5.raster.DryInkDefinition
import app.inkloom.engine.v5.raster.DryInkPaintOp
import app.inkloom.engine.v5.raster.PaintResult
import app.inkloom.engine.v5.raster.PaintOpKind
import app.inkloom.engine.v5.raster.PaintSampleTransform
import app.inkloom.document.map
import app.inkloom.engine.v5.raster.StampBrushDefinition
import app.inkloom.engine.v5.raster.StampPaintOp
import app.inkloom.engine.v5.raster.WetPaintDefinition
import app.inkloom.engine.v5.raster.WetPaintOp
import app.inkloom.engine.v5.runtime.RawDocumentSample
import app.inkloom.engine.v5.runtime.RealtimeStrokeDispatcher
import app.inkloom.engine.v5.runtime.ActiveStrokePresentation
import app.inkloom.engine.v5.runtime.ActiveStrokePresentationBlend
import app.inkloom.engine.v5.presentation.FrameInvalidationScheduler
import app.inkloom.engine.v5.presentation.InvalidationReason
import app.inkloom.engine.v5.presentation.InvalidationRequest
import app.inkloom.engine.v5.presentation.PresentationGenerationBarrier
import app.inkloom.engine.v5.coordinates.DocumentRect
import app.inkloom.engine.v5.storage.RasterLayerCommit
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.selection.CanonicalLassoContour
import app.inkloom.engine.v5.selection.LassoSession
import app.inkloom.engine.v5.selection.PolylineSelection
import app.inkloom.engine.v5.selection.ShrinkSelection
import app.inkloom.engine.v5.selection.SelectionMaskRasterizer
import app.inkloom.engine.v5.diagnostics.EraserLifecycleTrace
import app.inkloom.engine.v5.selection.DocumentSelectionState
import app.inkloom.engine.v5.selection.SparseAlphaMask
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.tools.NativeRasterOps
import app.inkloom.engine.v5.tools.RasterLayerPatch
import app.inkloom.engine.v5.tools.RasterSelectionMask
import app.inkloom.engine.v5.tools.RasterSelectionTransformSession
import app.inkloom.engine.v5.tools.RasterTileBlendSession
import app.inkloom.engine.v5.raster.perStroke
import app.inkloom.engine.v5.tools.RasterBlendTip
import app.inkloom.engine.v5.tools.RasterTileEditSession
import app.inkloom.engine.v5.tools.RasterTileLiquifySession
import app.inkloom.engine.v5.tools.SelectionAffineTransform
import app.inkloom.document.StrokePoint
import app.inkloom.document.ViewportState
import app.inkloom.document.BrushCurvePoint
import app.inkloom.document.BrushCursorGeometry
import app.inkloom.document.BrushColorDynamics
import app.inkloom.document.ProcreateColorDynamics
import app.inkloom.document.ProcreateBrushBlend
import app.inkloom.document.ProcreateFiltering
import app.inkloom.document.ProcreateRenderingMode
import app.inkloom.document.ProcreateRendering
import app.inkloom.document.ProcreateWetMix
import app.inkloom.document.ProcreateTaper
import app.inkloom.document.BrushParameterDynamics
import app.inkloom.document.BrushBlur
import app.inkloom.document.BrushDynamics
import app.inkloom.document.BrushSecondaryDynamics
import app.inkloom.document.BrushSizeDrag
import app.inkloom.document.BrushTipSequence
import app.inkloom.document.BrushTipFlip
import app.inkloom.document.BrushTipTransform
import app.inkloom.document.BrushTaperMode
import app.inkloom.document.BrushAntiAlias
import app.inkloom.document.BrushGap
import app.inkloom.document.TextureComposite
import app.inkloom.document.ColorMixMode
import app.inkloom.document.PigmentMixingMode
import app.inkloom.document.BrightnessCorrection
import app.inkloom.document.ScreenBrushSize
import app.inkloom.document.CanvasGuideGestureMode
import app.inkloom.document.CanvasGuideState
import app.inkloom.document.CanvasGuides
import app.inkloom.document.CanvasSnapConstraint
import app.inkloom.document.GrainBehavior
import app.inkloom.document.GrainOffset
import app.inkloom.document.FillSubTool
import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientDefinition
import app.inkloom.document.GradientGeometry
import app.inkloom.document.GradientShaderFactory
import app.inkloom.document.LassoGeometry
import app.inkloom.document.SelectionMaskCompositor
import app.inkloom.document.WandColorMatch
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerColorReplacement
import app.inkloom.document.hasPropertyEffects
import app.inkloom.document.propertyEffects
import app.inkloom.document.textureOverlayStrength
import app.inkloom.document.toColorFilter
import app.inkloom.document.LayerMask
import app.inkloom.document.expressed
import app.inkloom.document.toBlendMode
import app.inkloom.document.requiresPixelCompositor
import app.inkloom.document.toPixelBlendMode
import app.inkloom.document.LaserTrail
import app.inkloom.document.PaperPattern
import app.inkloom.document.PressureCalibration
import app.inkloom.document.PerspectiveGuideMode
import app.inkloom.document.PerspectiveGuideState
import app.inkloom.document.PerspectiveGuides
import app.inkloom.document.PerspectiveConstraint
import app.inkloom.document.SpecialRulerConstraint
import app.inkloom.document.SpecialRulerMode
import app.inkloom.document.SpecialRulerState
import app.inkloom.document.SpecialRulers
import app.inkloom.document.PageElement
import app.inkloom.document.PdfGotoLink
import app.inkloom.document.PdfGotoLinkNavigation
import app.inkloom.document.RenderedColorSampling
import app.inkloom.document.RulerGestureMode
import app.inkloom.document.RulerGuide
import app.inkloom.document.RulerGuideState
import app.inkloom.document.ShapeGeometry
import app.inkloom.document.ShapeKind
import app.inkloom.document.ShapePoint
import app.inkloom.document.SymmetryGuide
import app.inkloom.document.SymmetryGuideGesture
import app.inkloom.document.SymmetryGuideState
import app.inkloom.document.SingleFingerDoubleTapUndoGesture
import app.inkloom.document.SprayGeometry
import app.inkloom.document.CorrectLineMode
import app.inkloom.document.StylusInputClassifier
import app.inkloom.document.TwoFingerTapUndoGesture
import app.inkloom.document.TwoPointerRotationGesture
import app.inkloom.document.MultiFingerTapGesture
import app.inkloom.document.ViewportTransform
import app.inkloom.document.FloodFill
import app.inkloom.engine.v5.fill.EncloseFill
import app.inkloom.engine.v5.fill.GapCheck
import app.inkloom.engine.v5.fill.PolygonMask
import kotlin.math.roundToInt
import app.inkloom.document.LiquifyMode
import app.inkloom.document.WaterEdge
import app.inkloom.brushpresetv5.strokeComposite
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SymmetryMode
import app.inkloom.settings.category
import app.inkloom.settings.DefaultShortcutResolver
import app.inkloom.settings.AxisShortcutBinding
import app.inkloom.settings.ButtonShortcutBinding
import app.inkloom.settings.KeyInputDiagnostic
import app.inkloom.settings.MotionInputDiagnostic
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.ShortcutActivation
import app.inkloom.settings.ShortcutBinding
import app.inkloom.settings.ShortcutChord
import app.inkloom.settings.ShortcutPhase
import app.inkloom.settings.ShortcutTrigger
import app.inkloom.settings.ShortcutAxisAccumulator
import app.inkloom.settings.StylusButtonAction
import app.inkloom.settings.StylusButtonShortcut
import app.inkloom.settings.ToolboxAxis
import app.inkloom.settings.ToolboxMotionResolver
import app.inkloom.settings.SelectionFilter
import app.inkloom.settings.SelectionMode
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.ReferenceTarget
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class LayerElementBitmaps(val base: Bitmap?, val additions: Bitmap?,
    val baseSurface: PixelTileSurfaceSnapshot? = null, val additionsSurface: PixelTileSurfaceSnapshot? = null) {
    val hasContent get() = base != null || additions != null || baseSurface != null || additionsSurface != null
    fun surfaces() = listOfNotNull(baseSurface, additionsSurface)
    fun recycle() {
        base?.recycle()
        if (additions !== base) additions?.recycle()
    }
}

data class CanvasColorDrop(val color: Int)

class InkCanvasView(context: Context) : View(context) {
    private val renderLock = Any()
    private val editHistory = EngineTransactionJournal()
    private var currentStrokeId = java.util.UUID.randomUUID().toString()

    /** Debug-only stroke handoff overlay and [StrokeTrace] gate. No-op in release builds. */
    var showStrokeTraceOverlay: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            StrokeTrace.enabled = BuildConfig.PAINTING_DIAGNOSTICS && value
            if (!value) {
                StrokeTrace.reset()
                pendingProjectionStrokeId = null
                pendingStableFrameStrokeId = null
            }
            postInvalidateOnAnimation()
        }
    private var pendingProjectionStrokeId: String? = null
    private var pendingStableFrameStrokeId: String? = null
    private var pendingMaterialBarrierSequence: Long? = null
    private var lastCommittedFrameDrawn = false
    private val strokeTraceOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 26f
        color = Color.WHITE
        isFakeBoldText = true
    }
    private val strokeTraceOverlayBackground = Paint().apply {
        color = Color.argb(190, 20, 20, 20)
    }
    private var backgroundBitmap: Bitmap? = null
    private var documentSelectionState: DocumentSelectionState? = null
    /** Explicitly isolated adapter for view-only tests which do not install a document runtime. */
    private var isolatedTestSelectionAlphaMask: SparseAlphaMask? = null
    private var selectionBoundaryMask: SparseAlphaMask? = null
    private var selectionBoundaryPreviewMatrix: android.graphics.Matrix? = null
    private var selectionBoundaryPageBounds: PixelRect? = null
    private var isolatedTestLastDeselectedAlphaMask: SparseAlphaMask? = null
    private var lastDeselectedFeatherPixels = 0f
    private var lastReportedSelectionActive: Boolean? = null
    var selectionFeatherPixels: Float = 0f
        private set
    private var selectionFeatherBase: MaskTileSurfaceSnapshot? = null
    private data class FeatherDraft(val alpha: MaskTileSurfaceSnapshot, val radius: Float,
                                    val base: MaskTileSurfaceSnapshot?)
    private var featherDraft: FeatherDraft? = null

    internal fun beginSelectionFeather(): Boolean {
        if (featherDraft != null) return true
        finishSelectionTransform(apply = true)
        val alpha = selectionMaskForRasterTools()?.takeUnless { it.isEmpty } ?: return false
        featherDraft = FeatherDraft(alpha, selectionFeatherPixels, selectionFeatherBase)
        return true
    }

    internal fun finishSelectionFeather(apply: Boolean): Boolean {
        val draft = featherDraft ?: return false
        featherDraft = null
        val state = documentSelectionState
        val after = selectionMaskForRasterTools()
        val afterRadius = selectionFeatherPixels
        val afterBase = selectionFeatherBase
        fun restore(alpha: MaskTileSurfaceSnapshot?, radius: Float, base: MaskTileSurfaceSnapshot?) {
            if (state != null) state.replaceFrom(alpha)
            else replaceSelectionAlphaMask(alpha?.let(SparseAlphaMask::fromSnapshot), resetFeather = false)
            selectionFeatherPixels = radius
            selectionFeatherBase = base
            rebuildSelectionDerivedState()
            invalidate()
        }
        if (!apply) { restore(draft.alpha, draft.radius, draft.base); updateSelectionColorFill() }
        else if (afterRadius != draft.radius) recordExternalEdit(
            undo = { restore(draft.alpha, draft.radius, draft.base) },
            redo = { restore(after, afterRadius, afterBase) }, step = HistoryStep.SELECTION,
        )
        return true
    }
    private val lassoPoints = mutableListOf<StrokePoint>()
    private var v5LassoSession: LassoSession? = null; private val penStroke = PenStrokeInput(app.inkloom.settings.StrokeInputTool.LASSO)
    private var lassoLastContactWasStylus: Boolean? = null
    /** Taps of the lasso that takes corners and freehand alike: a second one at the same place closes it. */
    private val lassoTaps = DoubleTap()
    /** The lasso or polyline has an outline that waits to be closed; OK and Cancel in the panel follow it. */
    var onSelectionContourChanged: (Boolean) -> Unit = {}
    private var selectionContourShown = false
    val selectionContourOpen: Boolean get() = polylineSelection.corners.isNotEmpty() ||
        (lassoMultipleInput && v5LassoSession?.preview()?.points?.isNotEmpty() == true)
    private fun noteSelectionContour() {
        val open = selectionContourOpen
        if (open != selectionContourShown) { selectionContourShown = open; onSelectionContourChanged(open) }
    }
    /** Where a marquee's contact went down inside the selection: a drag from there moves what is selected. */
    private var selectionMoveFrom: Pair<Float, Float>? = null
    private var polylineSelection = PolylineSelection()
    private var shapeStart: ShapePoint? = null
    private var shapeEnd: ShapePoint? = null
    private val shapeFreeformPoints = mutableListOf<ShapePoint>()
    private var shapeFreeformLastMoveAt = 0L
    private var gradientStart: ShapePoint? = null
    private var gradientEnd: ShapePoint? = null
    /** A gradient drawn and still open: its options and its two ends can change until it is applied. */
    internal var gradientDraftOpen by mutableStateOf(false)
        private set
    /** A further drag on an open gradient, which moves its nearer end by as much as the pen moves. */
    private class GradientGrab(val from: ShapePoint, val start: ShapePoint, val end: ShapePoint, val movesStart: Boolean)
    private var gradientGrab: GradientGrab? = null
    private var fillSourceBitmap: Bitmap? = null
    /** The selection at the bucket's pen down: its fill stays inside it. */
    private var fillGestureSelection: MaskTileSurfaceSnapshot? = null
    /** What keeps the bucket's search inside the selection; null without one, or when it may look past it. */
    /** What the bucket's search sees otherwise than the page shows it. */
    private var fillGestureMark: ReferenceMark? = null
    private var fillSeedX = 0
    private var fillSeedY = 0
    private var fillDrag: FillDragGesture? = null
    /** Where the gesture found areas, in page fractions; the pen up refills them in page pixels on a large page. */
    private val fillPageSeeds = mutableListOf<Pair<Float, Float>>()
    private var fillSensitivityNow = 0f
    private var fillPreviewTolerance = -1
    private var fillPreviewComputedAt = 0L
    private var fillPreviewMask: Bitmap? = null
    /** The bucket's fill after pen lift while it is worked out; its preview stays shown until it lands. */
    private var pendingBucketFill: BucketFillJob? = null
    /** Where the pen-lift fill's flood runs. */
    internal var fillWorker: java.util.concurrent.Executor = bucketFillWorker

    /** Lands the pen-lift fill now, if one is still being worked out, so nothing overtakes it. */
    internal fun finishPendingFill() { pendingBucketFill?.finishNow(); pendingWandSelection?.finishNow() }

    /** The magic wand's selection in page pixels after pen lift while it is worked out; the sampled one shows until it lands. */
    private var pendingWandSelection: BucketFillJob? = null

    /** Waits for the stroke worker and the pen-lift fill before another raster edit. */
    private fun awaitRasterIdle() {
        finishPendingFill()
        v5StrokeController.awaitIdle()
    }
    private var fillPreviewLeft = 0f
    private var fillPreviewTop = 0f
    private var fillPreviewWidth = 0f
    private var fillPreviewHeight = 0f
    private val fillGesturePoints = mutableListOf<StrokePoint>()
    private val fillPreviewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN) }
    private var smudgeLastX = 0f
    private var smudgeLastY = 0f
    private var smudgeChanged = false
    private var smudgeDirtyBounds: Rect? = null
    private var rasterTileBlendSession: RasterTileBlendSession? = null
    /** The Blend tool's copy stamp brush; while enabled it replaces smearing. */
    internal val cloneStamp = CloneStampController()
    private val cloneOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** The copy stamp chose its source from a touch. */
    var onCloneSourceChosen: () -> Unit = {
        android.widget.Toast.makeText(context, if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
            "已设置复制源，在要复制到的位置绘画" else "Copy source set. Now paint where the copy should go.", android.widget.Toast.LENGTH_SHORT).show()
    }
    private val v5MainHandler = Handler(Looper.getMainLooper())
    private data class MaskBrushContact(val layerId: String, val mask: MaskTileSurface,
        val coverage: PixelTileSurface, val projection: app.inkloom.engine.v5.selection.LayerMaskBrushCoverage,
        @Volatile var cancelled: Boolean = false, @Volatile var finished: Boolean = false)
    private val maskBrushContacts = java.util.concurrent.ConcurrentHashMap<String, MaskBrushContact>()
    private var pendingMaskPublications = 0
    private val pendingStrokeCompletions = java.util.concurrent.ConcurrentLinkedQueue<() -> Unit>()
    /** Lands every stroke, on a layer or a mask, whose pen was lifted while its pixels are still being worked out. */
    internal fun flushPendingPublications() {
        if (pendingMaskPublications == 0 && pendingPaintPublicationsForMerge == 0) return
        awaitRasterIdle()
        drainStrokeCompletions()
    }
    private fun drainStrokeCompletions() { while (true) (pendingStrokeCompletions.poll() ?: break).invoke() }
    private fun completeStroke(landed: () -> Unit) {
        pendingStrokeCompletions.add(landed)
        v5MainHandler.post { drainStrokeCompletions() }
    }
    private val v5StrokeController = RealtimeStrokeDispatcher(onDamageReady = ::onV5DamageReady,
        after = { millis, block -> v5MainHandler.postDelayed(block, millis) })
    private fun onV5DamageReady(surface: PixelTileSurface, result: app.inkloom.engine.v5.raster.PaintResult) {
        val mask = maskBrushContacts[surface.surfaceId]
        if (mask == null) v5MainHandler.post { invalidateV5Damage(surface, result) }
        else {
            mask.projection.project(v5StrokeController.previewSnapshot(surface.surfaceId), result.dirtyBounds)
            val preview = mask.projection.preview
            v5MainHandler.post {
                if (!mask.cancelled && !mask.finished) {
                    if (mask.layerId == SELECTION_PEN_TARGET) documentSelectionState?.replaceFrom(preview)
                    else layerMaskSurfaces = layerMaskSurfaces + (mask.layerId to preview)
                    invalidate()
                }
            }
        }
    }
    private val v5FrameInvalidationScheduler = FrameInvalidationScheduler()
    private val v5PresentationBarrier = PresentationGenerationBarrier()
    @VisibleForTesting internal var lastV5FrameInvalidation: InvalidationRequest? = null
        private set
    private val v5BrushTipMasks = BrushTipMaskCache()
    private val brushPaintOps = app.inkloom.engine.v5.tools.BrushProgramPaintOps(v5BrushTipMasks)
    /** Paints vector lines that keep their brush; shares the tip cache with live strokes. */
    private val vectorBrushes = app.inkloom.engine.v5.tools.VectorBrushPainter(v5BrushTipMasks)
    private var v5RejectedContact = false
    private var v5InputOverloadReported = false
    @VisibleForTesting internal var v5DryGestureCount: Int = 0
        private set
    @VisibleForTesting internal var v5DryPublishedGeneration: Long = -1L
        private set
    @VisibleForTesting
    internal fun v5LastCommittedNormalizedPoints(): List<Pair<Float, Float>> {
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return emptyList()
        return v5StrokeController.lastPublishedSamples().map { sample ->
            sample.x / surface.logicalWidth to sample.y / surface.logicalHeight
        }
    }
    @VisibleForTesting internal fun currentStrokeIdForTest(): String = currentStrokeId
    @VisibleForTesting
    internal fun awaitV5StrokeWorkerIdleForTest() = awaitRasterIdle()
    @VisibleForTesting
    internal fun activeRasterSnapshotForTest() = rasterTileSurfaceFor(activeLayerId)?.snapshot()
    /** The active vector layer's lines rendered afresh, to compare with its live pixels. */
    @VisibleForTesting
    internal fun vectorReplayForTest() = rasterTileSurfaceFor(activeLayerId)?.let { surface ->
        vectorContent()?.let { app.inkloom.engine.v5.tools.VectorLayerRenderer.render(it, vectorFrame(surface), vectorBrushes).snapshot() }
    }
    private data class RasterToolPoint(val x: Float, val y: Float, val pressure: Float = 1f)
    private val pendingSmudge = ArrayDeque<RasterToolPoint>()
    private val pendingLiquify = ArrayDeque<RasterToolPoint>()
    private var rasterToolStabilizer: app.inkloom.engine.v5.stroke.StrokeCoordinateStabilizer? = null
    private var rasterToolInputWidth = 1f
    private var rasterToolInputHeight = 1f
    private var rasterToolLastRawX = 0f
    private var rasterToolLastRawY = 0f
    private var rasterToolLastPressure = 1f
    var rasterToolStrokeStabilization: Float = 0f
    private var hasPendingSmudge = false
    private var smudgeFrameScheduled = false
    private val smudgeFrame = Runnable {
        smudgeFrameScheduled = false
        if (hasPendingSmudge) {
            hasPendingSmudge = false
            while (pendingSmudge.isNotEmpty()) {
                val point = pendingSmudge.removeFirst()
                extendSmudge(point.x, point.y, point.pressure)
            }
        }
    }
    private var rasterTileLiquifySession: RasterTileLiquifySession? = null
    private var liquifyReconstruction: app.inkloom.engine.v5.tools.RasterLiquifyReconstructionState? = null
    private var liquifyReconstructionSelection: Pair<String, Long>? = null
    private var liquifyLastX = 0f
    private var liquifyLastY = 0f
    private var liquifyLastDeltaX = 0f
    private var liquifyLastDeltaY = 0f
    private var liquifyChanged = false
    private var liquifyDirtyBounds: Rect? = null
    private var liquifyPressure = 1f
    /** Up to when the resting pen's work is done (see [liquifyHoldFrame]). */
    private var liquifyWorkedUntil = 0L
    private var liquifyMovedBeyondSlop = false
    private var liquifyDownX = 0f
    private var liquifyDownY = 0f
    private var hasPendingLiquify = false
    private var liquifyFrameScheduled = false
    private val liquifyFrame = Runnable {
        liquifyFrameScheduled = false
        if (hasPendingLiquify) {
            hasPendingLiquify = false
            val seconds = takeLiquifySeconds() / pendingLiquify.size.coerceAtLeast(1)
            while (pendingLiquify.isNotEmpty()) {
                val point = pendingLiquify.removeFirst()
                extendLiquify(point.x, point.y, point.pressure, seconds)
            }
        }
    }
    /** Twirl, pinch and the like go on for as long as the pen is down, moving or not. */
    private val liquifyHoldFrame = object : Runnable {
        override fun run() {
            if (!liquifyGestureActive()) return
            if (hasPendingLiquify) flushLiquifyFrame()
            else extendLiquify(liquifyLastX, liquifyLastY, liquifyPressure, takeLiquifySeconds())
            postOnAnimation(this)
        }
    }

    /** The time since the last frame of this contact; a stalled frame does not make a jump. */
    private fun takeLiquifySeconds(): Float {
        val now = SystemClock.uptimeMillis()
        return (now - liquifyWorkedUntil).coerceIn(0L, 100L).also { liquifyWorkedUntil = now } / 1000f
    }

    @VisibleForTesting
    internal fun runLiquifyHoldFrameForTest() {
        liquifyHoldFrame.run()
        removeCallbacks(liquifyHoldFrame)
    }
    private fun liquifyGestureActive(): Boolean = rasterTileLiquifySession != null
    /**
     * Transform's Resampling: [transformDragInterpolation] while a handle is dragged,
     * [transformPreviewInterpolation] once it is let go, and [selectionInterpolation] for the result
     * (OK, and every transform that has no open draft). Pixel art moves, scales and turns as whole
     * pixels whatever is chosen.
     */
    private val transformInterpolation: app.inkloom.engine.v5.tools.SelectionInterpolation get() = when {
        pixelArt -> app.inkloom.engine.v5.tools.SelectionInterpolation.NEAREST
        selectionCanvasTransform == null -> selectionInterpolation
        selectionCanvasTransform?.gestureActive == true -> transformDragInterpolation
        else -> transformPreviewInterpolation
    }
    private val transformCommitInterpolation: app.inkloom.engine.v5.tools.SelectionInterpolation get() = if (pixelArt) app.inkloom.engine.v5.tools.SelectionInterpolation.NEAREST else selectionInterpolation
    /** The quality the open transform's pixels were last drawn at. */
    private var renderedTransformInterpolation: app.inkloom.engine.v5.tools.SelectionInterpolation? = null
    var selectionInterpolation = app.inkloom.engine.v5.tools.SelectionInterpolation.BICUBIC
    var transformDragInterpolation = app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR
    var transformPreviewInterpolation = app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR
        set(value) {
            if (field == value) return
            field = value
            settleTransformPreview()
        }

    /** Redraws an open transform at the preview quality once nothing is being dragged. */
    private fun settleTransformPreview() {
        val draft = selectionCanvasTransform ?: return
        if (draft.gestureActive || renderedTransformInterpolation == transformInterpolation) return
        runCatching { updateRasterSelectionTransform(draft.pose.rasterMappingFrom(draft.original, transformOverlap)) }
        invalidate()
    }
    private var selectionCanvasTransform: SelectionCanvasTransform? = null
    private var transformTapDown: Triple<Float, Float, Long>? = null
    private var transformLastTap: Triple<Float, Float, Long>? = null

    /** Preferences > Command > Confirm transformation by double-tapping: true on the second tap's lift. */
    private fun transformDoubleTap(event: MotionEvent, point: Pair<Float, Float>): Boolean {
        if (!ActiveCanvasPreferences.value.command.transformDoubleTapConfirm || event.pointerCount > 1) {
            transformTapDown = null; return false
        }
        val slop = dragStartSlopPx() / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> transformTapDown = Triple(point.first, point.second, event.eventTime)
            MotionEvent.ACTION_MOVE -> transformTapDown?.let { (x, y, _) ->
                if (hypot(point.first - x, point.second - y) > slop) transformTapDown = null
            }
            MotionEvent.ACTION_UP -> {
                val down = transformTapDown ?: return false
                transformTapDown = null
                val last = transformLastTap
                val tap = Triple(down.first, down.second, event.eventTime)
                if (last != null && event.eventTime - last.third <= TRANSFORM_DOUBLE_TAP_MS &&
                    hypot(down.first - last.first, down.second - last.second) <= slop * 4f) {
                    transformLastTap = null
                    return true
                }
                transformLastTap = tap
            }
            MotionEvent.ACTION_CANCEL -> transformTapDown = null
        }
        return false
    }
    internal var onSelectionTransformChanged: (SelectionTransformUiState?) -> Unit = {}
    internal val selectionTransformUiState: SelectionTransformUiState?
        get() = selectionCanvasTransform?.let { SelectionTransformUiState(it.pose, it.mode, it.magnetics, mixedSelectionDrafts.isNotEmpty(), rasterSelectionTransformSessions.size.coerceAtLeast(1), alignmentReference, it.pivotX, it.pivotY, it.pivotEditing, resolvedAlignmentReference(), it.scaleOriginal, transformKeepsOriginal, it.frameOnly) }

    private var selectionTransformCenterX = 0f
    private var selectionTransformCenterY = 0f
    internal var onPrepareMixedSelection: (String, Int) -> MixedSelectionSource? = { _,_ -> null }
    private val mixedSelectionDrafts = linkedMapOf<String, MixedSelectionDraft>()
    private val mixedElementExpected = mutableMapOf<String, app.inkloom.document.LayerElementEdit>()
    private val mixedElementOverrides = mutableMapOf<String, LayerElementBitmaps?>()
    private val rasterSelectionTransformSessions = linkedMapOf<String, RasterSelectionTransformSession>()
    private var rasterSelectionTransformOriginalMask: MaskTileSurfaceSnapshot? = null
    private val layerMaskTransformOriginals = linkedMapOf<String, MaskTileSurfaceSnapshot>()
    private val layerMaskTransformPreviews = linkedMapOf<String, MaskTileSurfaceSnapshot>()
    private var rasterSelectionTransformPreviewMask: MaskTileSurfaceSnapshot? = null
    private var rasterSelectionTransformWidth = 0
    private var rasterSelectionTransformHeight = 0
    var selectionTransformLayerIds: Set<String> = emptySet()
    private val selectionLayerOffsets = linkedMapOf<String, Pair<Float, Float>>()
    private var alignmentReference = SelectionAlignmentReference.CANVAS
    private val selectionAntPattern = Bitmap.createBitmap(
        16,
        16,
        Bitmap.Config.ARGB_8888,
    ).apply {
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            if (((x + y) / 4) % 2 == 0) Color.WHITE else Color.TRANSPARENT
        }
        setPixels(pixels, 0, width, 0, 0, width, height)
    }
    private val selectionAntShader = BitmapShader(selectionAntPattern, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    private val selectionAntMatrix = Matrix()
    private val selectionBoundaryRect = android.graphics.RectF()
    private val selectionBlackFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
    private val selectionBoundaryPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        style = Paint.Style.FILL
        colorFilter = selectionBlackFilter
    }
    private val selectionMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val selectionAntPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = selectionAntShader
        blendMode = BlendMode.SRC_IN
    }
    private val liveSelectionOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val liveSelectionFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(28, 24, 119, 242)
    }
    private val liveSelectionOriginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var navigationX = 0f
    private var navigationY = 0f
    private var navigationDownX = 0f
    private var navigationDownY = 0f
    private var navigationSpan = 0f
    private var navigationGestureStartSpan = 0f
    private var navigationGestureRotation = 0f
    private var navigationMoved = false
    private var navigationTapEligible = false
    // One-finger page-turn swipe: eligibility is decided on contact; the pan it caused is undone if it turns.
    private var navigationSwipeEligible = false
    private var navigationDownTime = 0L
    private var navigationSwipePanX = 0f
    private var navigationSwipePanY = 0f
    private var navigationFirstContactAt = 0L
    /** Once two fingers enter viewport navigation, the gesture remains navigation until the last
     * contact is released. This prevents the remaining finger from becoming an accidental stroke. */
    private var viewportGestureActive = false
    private var externalViewportGestureContact = false
    private val navigationTouchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val singleFingerDoubleTapUndoGesture = SingleFingerDoubleTapUndoGesture(navigationTouchSlop)
    private val twoFingerTapUndoGesture = TwoFingerTapUndoGesture(navigationTouchSlop)
    private val threeFingerTapRedoGesture = MultiFingerTapGesture(navigationTouchSlop)
    private val gestureHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val fingerGestures = FingerGestureControls(navigationTouchSlop, 24f * resources.displayMetrics.density, object : FingerGestureControls.Host {
        override fun postDelayed(action: Runnable, delayMillis: Long) = gestureHandler.postDelayed(action, delayMillis)
        override fun removeCallbacks(action: Runnable): Boolean { gestureHandler.removeCallbacks(action); return true }
        override fun beginHoldEyedropper() = if (touchHoldPalette) beginQuickPalette() else beginFingerEyedropper()
        override fun undoGesture() = onUndoGesture()
        override fun redoGesture() = onRedoGesture()
        override fun toggleFullScreen() = onShortcutAction(ShortcutActivation(ShortcutAction.TOGGLE_PANELS, ShortcutPhase.PRESS, ShortcutTrigger.PRESS))
        override fun fitToScreen() = onShortcutAction(ShortcutActivation(ShortcutAction.FIT_PAGE, ShortcutPhase.PRESS, ShortcutTrigger.PRESS))
        override fun clearLayer() { clearLayerContents() }
    })
    /** Procreate gesture controls: eyedropper hold, full screen, quick pinch, scrub, rapid undo. */
    internal var fingerGestureSettings: FingerGestureSettings
        get() = fingerGestures.settings
        set(value) { if (fingerGestures.settings != value) fingerGestures.settings = value }
    /** Set by the viewport proxy when a contact starts on an image, whose long press edits it instead. */
    internal var touchHoldBlocked = false
    private var fingerEyedropperActive = false
    /** The held finger opens the quick palette rather than sampling colour. */
    internal var touchHoldPalette = false
    /** The quick palette's contact, in window pixels: opened under the finger, followed, released. */
    internal var onQuickPalette: (QuickPaletteContact) -> Unit = {}
    private var quickPaletteActive = false
    private var fingerHoldRawX = 0f
    private var fingerHoldRawY = 0f

    private fun windowPoint(rawX: Float, rawY: Float): Pair<Float, Float> {
        val origin = IntArray(2)
        rootView.getLocationOnScreen(origin)
        return rawX - origin[0] to rawY - origin[1]
    }

    private fun beginQuickPalette(): Boolean {
        if (activeTool != null) return false
        quickPaletteActive = true
        navigationTapEligible = false
        navigationSwipeEligible = false
        singleFingerDoubleTapUndoGesture.cancel()
        onViewportPan(-navigationSwipePanX, -navigationSwipePanY)
        navigationSwipePanX = 0f; navigationSwipePanY = 0f
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val (x, y) = windowPoint(fingerHoldRawX, fingerHoldRawY)
        onQuickPalette(QuickPaletteContact(QuickPaletteContact.Phase.OPEN, x, y))
        return true
    }
    private var fingerHoldX = 0f
    private var fingerHoldY = 0f
    private var eyedropperPreviousColor = 0
    @Volatile private var eyedropperRing: IntArray? = null

    /** The sampling ring while an eyedropper contact is down: [sampled colour, colour before it], or null. */
    internal fun eyedropperRingColors(): IntArray? = eyedropperRing

    private fun beginFingerEyedropper(): Boolean {
        if (activeTool != null) return false
        fingerEyedropperActive = true
        navigationTapEligible = false
        navigationSwipeEligible = false
        singleFingerDoubleTapUndoGesture.cancel()
        // The finger may have nudged the view while it was deciding; put the view back.
        onViewportPan(-navigationSwipePanX, -navigationSwipePanY)
        navigationSwipePanX = 0f; navigationSwipePanY = 0f
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        eyedropperPreviousColor = inkColor
        sampleEyedropperAt(fingerHoldX, fingerHoldY)
        return true
    }

    /** Alt + click while placing text: the contact picks the drawing colour instead of placing a text. */
    private var textPickContact = false
    private fun textEyedropper(event: MotionEvent): Boolean {
        val index = event.actionIndex.coerceIn(0, event.pointerCount - 1)
        if (event.actionMasked == MotionEvent.ACTION_DOWN)
            textPickContact = modifierAction(event, event.getToolType(index)) == ModifierAction.EYEDROPPER
        if (!textPickContact) return false
        val (x, y) = canvasPoint(event, index)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { eyedropperPreviousColor = inkColor; sampleEyedropperAt(x, y) }
            MotionEvent.ACTION_MOVE -> sampleEyedropperAt(x, y)
            MotionEvent.ACTION_UP -> { sampleEyedropperAt(x, y); endEyedropperContact(picked = true); textPickContact = false }
            MotionEvent.ACTION_CANCEL -> { endEyedropperContact(); textPickContact = false }
        }
        invalidate()
        return true
    }

    private fun sampleEyedropperAt(x: Float, y: Float) {
        val color = sampleRenderedColor(x, y) ?: return
        eyedropperRing = intArrayOf(color, eyedropperPreviousColor).takeIf { ActiveCanvasPreferences.value.eyedropper.ring }
        onColorSampled(color)
    }

    /** [picked]: the contact ended on a colour (not cancelled), which is then reported once to [onColorPicked]. */
    private fun endEyedropperContact(picked: Boolean = false) {
        if (picked) eyedropperRing?.let { onColorPicked(it[0]) }
        fingerEyedropperActive = false
        eyedropperRing = null
    }
    private val twoPointerRotationGesture = TwoPointerRotationGesture()
    private val colorSampleBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private var activeTool: EditorTool? = null
    private var activeInputWasStylus = false
    private var pageContactRejected = false
    private var lastStylusSeenAt = Long.MIN_VALUE
    /** Pointer ids, unlike pointer indices, remain stable while a palm/finger joins the stream. */
    private var activeStylusPointerId = MotionEvent.INVALID_POINTER_ID
    private var ctrlModifierHeld = false
    private var altModifierHeld = false
    private var shiftModifierHeld = false
    /** The on-canvas modifier key, merged with the hardware keys wherever a modifier is read. */
    internal var virtualModifierKey: VirtualModifierKey? = null
    private var virtualKeyBinding: ShortcutBinding? = null
    private var modifierContactCounted = false
    /** What the held modifiers make of the contact in progress. Read once at pen-down, so letting a key go mid-gesture changes nothing. */
    private var contactModifierAction = ModifierAction.NONE
    private var layerMoveDrag: LayerMoveDrag? = null
    private var layerMoveOffset = 0 to 0
    private var layerMoveSnap: LayerMoveSnap? = null
    private var layerMoveSnapped = app.inkloom.document.SnapResult()
    /** The move in progress takes the whole layer and leaves the (empty) selection alone. */
    private var rasterTransformWholeLayer = false
    private var layerSelectDown: Pair<Float, Float>? = null
    /** The Move layer tool on tones or the grid: where the contact came down, and the grid before it. */
    private var moveTargetDown: Pair<Float, Float>? = null
    private var moveTargetGuideStart: CanvasGuideState? = null
    /** Move layer on Tone: the editing layer's tone dots moved by page pixels. */
    internal var onMoveTone: (String, Float, Float) -> Unit = { _, _, _ -> }
    private var layerSelectCurrent: Pair<Float, Float>? = null
    /** The layers a Ctrl+Shift drag selected, topmost first: the first becomes the editing layer, the rest join the selection. */
    internal var onLayersPicked: (List<String>) -> Unit = { ids -> onLayerPickCandidates(ids.take(1)) }
    /** The move in progress leaves the original in place (Move layer with Alt). */
    private var layerMoveCopies = false
    /** The move in progress began as the Object tool's contact: a tap selects, a drag moves. */
    private var objectContact = false
    private enum class SizeDragTarget { BRUSH, ERASER, SELECTION_PEN, FRAME }
    /** The frame border folder's line width after a Ctrl+Alt drag with the Frame border tool. */
    internal var onFrameLineWidthAdjusted: (String, Float) -> Unit = { _, _ -> }
    private var sizeDragFrameWidth = 0f
    private var sizeDragTarget = SizeDragTarget.BRUSH
    /** The selection pen's size after a Ctrl+Alt drag changed it, to keep with the settings. */
    internal var onSelectionBrushSizeAdjusted: (Float) -> Unit = {}
    private val layerSelectPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * resources.displayMetrics.density
            color = Color.argb(230, 72, 72, 70)
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f * resources.displayMetrics.density, 4f * resources.displayMetrics.density), 0f)
        }
    }
    private var selectionModeOverride: SelectionMode? = null
    private var referenceTargetOverride: ReferenceTarget? = null
    private var liquifyFlipped = false
    private var modifierContactMultiTouch = false
    /** Where the last pen stroke ended, for Shift lines. */
    private var lastPaintEnd: PaintEnd? = null
    /** Preferences > Tool > Shift straight-line preview: where the pen hovers while a Shift line would be drawn. */
    private var shiftLinePreviewEnd: Pair<Float, Float>? = null
    private var lastStylusButtonState = 0
    private val heldStylusButtons = mutableMapOf<Int, Pair<StylusButtonAction, ShortcutTrigger>>()
    private var stylusCommandConsumesContact = false
    private var stylusHandNavigationContact = false
    private var brushSizeDragActive = false
    private var brushSizeDragStartX = 0f
    private var brushSizeDragStartY = 0f
    private var brushSizeDragStartSize = 0f
    private var brushSizeDragCurrentSize = 0f
    private var brushSizeDragPreviewX = 0f
    private var brushSizeDragPreviewY = 0f
    private var continuousPlotActive = false
    private var continuousPlotX = 0f
    private var continuousPlotY = 0f
    private var continuousPlotPressure = 1f
    private var continuousPlotTilt = 0f
    private var continuousPlotOrientation = 0f
    private val laserTrail = LaserTrail()
    private val laserGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 45, 85)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val laserCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val rulerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 245, 245); alpha = 220; style = Paint.Style.FILL }
    private val rulerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(17, 17, 17); alpha = 210; style = Paint.Style.STROKE; strokeWidth = 2f }
    private val rulerLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(17, 17, 17); textSize = 28f; typeface = android.graphics.Typeface.DEFAULT_BOLD }
    private var rulerGestureMode: RulerGestureMode? = null
    private var rulerGestureStart: RulerGuideState? = null
    private var rulerGestureX = 0f
    private var rulerGestureY = 0f
    private var symmetryGuideGesture: SymmetryGuideGesture? = null
    private var symmetryGuideGestureStart: SymmetryGuideState? = null
    private val snapGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(130, 130, 130); alpha = 90; style = Paint.Style.STROKE; strokeWidth = 1f }
    private val snapGridDivisionPaint = Paint(snapGridPaint).apply { alpha = 40 }
    private val alignmentGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 110, 220); alpha = 210; style = Paint.Style.STROKE; strokeWidth = 2f }
    private val alignmentGuideHandlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = 245; style = Paint.Style.FILL }
    private var canvasGuideGestureMode: CanvasGuideGestureMode? = null
    private var canvasGuideGestureStart: CanvasGuideState? = null
    private var activeCanvasSnapConstraint: CanvasSnapConstraint? = null
    private var v5GestureStartNormalized: Pair<Float, Float>? = null
    private val perspectiveGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(55, 116, 220); alpha = 140; style = Paint.Style.STROKE; strokeWidth = 1.5f }
    private val perspectiveHandlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = 250; style = Paint.Style.FILL }
    private var activePerspectiveSnapConstraint: PerspectiveConstraint? = null
    private var activeSpecialRulerConstraint: SpecialRulerConstraint? = null
    private val continuousPlotRunnable = object : Runnable {
        override fun run() {
            if (!continuousPlotActive || !continuousPlotEnabled() || activeTool !in INK_TOOLS) return
            val surface = rasterTileSurfaceFor(activeLayerId)
            if (surface != null && v5StrokeController.isActive) {
                val now = SystemClock.uptimeMillis() * 1_000_000L
                v5StrokeController.append(
                    listOf(
                        RawDocumentSample(
                            continuousPlotX * surface.logicalWidth,
                            continuousPlotY * surface.logicalHeight,
                            now,
                            now,
                            continuousPlotPressure,
                            continuousPlotTilt,
                            continuousPlotOrientation,
                            InputTool.STYLUS,
                        ),
                    ),
                )
            }
            postDelayed(this, CONTINUOUS_PLOT_INTERVAL_MS)
        }
    }
    private fun continuousPlotEnabled(): Boolean = compiledBrushProgramV5?.stamp?.continuousPlot == true
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val paperFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val brushSizePreviewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val brushSizePreviewTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; typeface = android.graphics.Typeface.DEFAULT_BOLD }
    private val hoverCursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val toolCursorGlyph = ToolCursorGlyph()
    /** Preferences kept as one setting: cursor shapes, handle size and the undo interval take effect here. */
    var canvasPreferences: String = ""
        set(value) {
            if (value == field) return
            field = value
            val preferences = app.inkloom.settings.CanvasPreferences.decode(value)
            ToolCursorGlyph.preferences = preferences
            ActiveCanvasPreferences.value = preferences
            twoFingerSwipeEnabled = preferences.twoFingerSwipe
            twoFingerPinchEnabled = preferences.twoFingerPinch
            fingerSwipeIsHand = preferences.fingerSwipe == app.inkloom.settings.FingerSwipe.HAND
            fingerTool = preferences.fingerTool
            edgeAutoScroll = preferences.autoScroll == app.inkloom.settings.CanvasAutoScroll.DRAG
            editHistory.mergeWithinNanos = (preferences.undoIntervalSeconds * 1_000_000_000L).toLong()
            handleSizeDp = preferences.handleSizeDp
            perspectiveRedecide = preferences.perspectiveRedecide
            selectionCanvasTransform?.let { it.handleDp = preferences.handleSizeDp; it.snap = preferences.moveSnap }
            vectorLinePicker.handleDp = preferences.handleSizeDp
            notifyHoverCursorStyleChanged()
        }
    private var handleSizeDp = 6f
    private var perspectiveRedecide = true
    /** Touch gestures: two-finger swipe pans and two-finger pinch zooms, each switchable. */
    private var twoFingerSwipeEnabled = true
    private var twoFingerPinchEnabled = true
    /** Single swipe "Use different tools with finger and pen": a finger is the Hand while the pen draws. */
    private var fingerSwipeIsHand = false
    /** The finger's own tool then: Hand pans; Zoom, Rotate and Eyedropper work as those tools do with the pen. */
    private var fingerTool = app.inkloom.settings.FingerTool.HAND
    /** The tool the current one-finger contact uses in place of panning, or null. */
    private var fingerToolContact: app.inkloom.settings.FingerTool? = null
    private var fingerToolsOn = false
    /** Auto-scroll at edge of canvas: Drag. */
    private var edgeAutoScroll = false
    private var hoverToolCode = 0
    private var hoverCursorVisible = false
    private var hoverCursorX = 0f
    private var hoverCursorY = 0f
    private var hoverCursorUsesEraser = false
    private var hoverCursorPressure = 1f
    private var hoverCursorTilt = 0f
    private var hoverCursorOrientationRadians = 0f
    private var hoverCursorDirectionDegrees = 0f
    private var hoverCursorHasDirection = false
    private var hoverCursorLastX = 0f
    private var hoverCursorLastY = 0f
    internal var externalHoverCursor: Boolean = false
        set(value) { field = value; postInvalidateOnAnimation() }
    internal var onHoverCursorStyleChanged: (() -> Unit)? = null
    private var configuredInputTool: EditorTool? = null
    private var configuredInputBrushId: String? = null
    private var compiledBrushProgramV5: CompiledBrushProgramV5? = null
    /** The last painting brush, kept while a non-paint tool (the Object tool) is active: the "current brush". */
    private var lastPaintBrushProgramV5: CompiledBrushProgramV5? = null
    private var brushExecutionIdentity: BrushExecutionIdentity? = null
    @Volatile @VisibleForTesting internal var lastBrushExecutionFingerprint: BrushExecutionFingerprint? = null
        private set
    private var activeV5Execution: Pair<BrushExecutionIdentity, String>? = null
    internal val compiledBrushProgramV5Cache = CompiledBrushProgramV5Cache()
    /** The last paint preset drawn with the transparent colour, and its eraser twin. */
    internal var transparentInkPrograms: Pair<app.inkloom.brushpresetv5.BrushPresetV5, CompiledBrushProgramV5?>? = null
    private var compiledBrushProgramV5Required: Boolean = false
    private val protectedLayerIds = mutableSetOf<String>()

    var tool: EditorTool = EditorTool.PEN
        set(value) {
            if (field == value) return
            finishPendingFill()
            finishGradientDraft(apply = true)
            dismissShapeEditor()
            if (field == EditorTool.LIQUIFY) clearLiquifyReconstruction()
            // A figure still waiting to be turned keeps a preview stroke open; it goes with the tool.
            if (field == EditorTool.SHAPE) { figureTool.reset(); figureFillPreview = null; dropFigureStroke() }
            if (value != EditorTool.SELECT) { commitSelectionContour(); finishSelectionColorFill(true); finishSelectionTransform(apply = true) }
            field = value
            hoverToolCode = ToolCursorGlyph.code(value)
            if (hoverCursorVisible) {
                hoverCursorUsesEraser = value == EditorTool.ERASER
                invalidateInternalHoverCursor()
            }
            onHoverCursorStyleChanged?.invoke()
        }
    var forceNavigation: Boolean = false
    /** View-only horizontal flip; input maps through it, the page content never changes. */
    var viewportMirrored: Boolean = false
    /** View-only vertical flip, the counterpart of [viewportMirrored]. */
    var viewportFlippedVertically: Boolean = false
    var rotateNavigation: Boolean = false
    /** Zoom tool held (Ctrl+Space): a one-contact drag right or up zooms in about where it started. */
    var zoomNavigation: Boolean = false
    private val steppedRotation = SteppedRotation(); private val rotationDetent = RotationDetent(); private val viewToolGestures = ViewToolGestures()
    var externalViewportGestures: Boolean = false
    var viewportScale: Float = 1f
        set(value) {
            val next = value.takeIf(Float::isFinite)?.coerceIn(ViewportTransform.MINIMUM_SCALE, ViewportTransform.MAXIMUM_SCALE) ?: 1f
            if (field == next) return
            field = next; invalidate()
        }
    var viewportPanX: Float = 0f
        set(value) { val next = value.takeIf(Float::isFinite) ?: 0f; if (field == next) return; field = next; invalidate() }
    var viewportPanY: Float = 0f
        set(value) { val next = value.takeIf(Float::isFinite) ?: 0f; if (field == next) return; field = next; invalidate() }
    var viewportRotationDegrees: Float = 0f
        set(value) { val next = ViewportTransform.normalizeDegrees(value.takeIf(Float::isFinite) ?: 0f); if (field == next) return; field = next; invalidate() }
    /**
     * Takes [state] as the view at once, before the next composition passes it in. A view change made
     * outside a gesture (an infinite page growing, say) must land here too: a pan or zoom in the
     * same frame reads the view from these fields and would otherwise undo it.
     */
    internal fun adoptViewport(state: ViewportState) {
        viewportScale = state.scale; viewportPanX = state.panX; viewportPanY = state.panY; viewportRotationDegrees = state.rotationDegrees
    }
    /** The size of the area the page is shown in, its box centred there at rest; 0 while it is not known. */
    private var visibleAreaWidth = 0f
    private var visibleAreaHeight = 0f

    /** Tells how much of the page can be on screen: only that is drawn, however large the page. */
    internal fun setVisibleArea(width: Float, height: Float) {
        if (visibleAreaWidth == width && visibleAreaHeight == height) return
        visibleAreaWidth = width; visibleAreaHeight = height
        invalidate()
    }

    /** What the visible area shows of this view, in its own coordinates and a little beyond; null while it is not known. */
    private fun visibleWindow(): RectF? {
        if (visibleAreaWidth <= 0f || visibleAreaHeight <= 0f || width <= 0 || height <= 0) return null
        // Docked bars cover the edges of the area, and a pan may be a frame ahead of the drawing.
        val margin = 96f * resources.displayMetrics.density
        val halfWidth = visibleAreaWidth / 2f + margin; val halfHeight = visibleAreaHeight / 2f + margin
        val state = viewportState()
        val window = RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (sx in VISIBLE_CORNERS) for (sy in VISIBLE_CORNERS) {
            val (x, y) = ViewportTransform.viewToPage(width / 2f + sx * halfWidth, height / 2f + sy * halfHeight, width.toFloat(), height.toFloat(), state)
            window.left = minOf(window.left, x); window.top = minOf(window.top, y)
            window.right = maxOf(window.right, x); window.bottom = maxOf(window.bottom, y)
        }
        return window
    }

    var inkColor: Int = Color.rgb(17, 17, 17)
        // Preferences > Tool: the transparent colour paints white on a layer with Lock transparent pixels.
        get() = if (app.inkloom.color.TransparentInk.isTransparent(field) && activeLayerId in alphaLockedLayers &&
            ActiveCanvasPreferences.value.tool.lockedTransparentWhite) Color.WHITE else field
        set(value) { if (field == value) return; field = value; if (selectionColorFillEnabled) updateSelectionColorFill() }
    var secondaryInkColor: Int = Color.WHITE
    var baseWidth: Float = 5f
        set(value) {
            if (field == value) return
            field = value
            if (hoverCursorVisible && !hoverCursorUsesEraser) invalidateInternalHoverCursor()
            onHoverCursorStyleChanged?.invoke()
        }
    var brushSizeSyncViewScale: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (hoverCursorVisible) invalidateInternalHoverCursor()
            onHoverCursorStyleChanged?.invoke()
        }
    private var gestureBrushSize: Float = 5f
    private var gestureEraserSize: Float = 24f
    var inkOpacity: Float = 1f
    var brushId: String = "system-pencil"
    var brushRenderSeed: Int = brushId.hashCode()
    var activeLayerId: String = app.inkloom.document.LayerIds.INK
        set(value) {
            if (field != value) app.inkloom.engine.v5.surface.TileResidency.protect(rasterLayerTileSurfaces[value])
            if (field != value) {
                finishPendingFill()
                if (activeTool != null) cancelActiveGestureForNavigation()
                finishGradientDraft(apply = true)
                stopLayerMaskEditing()
                clearLiquifyReconstruction()
                finishSelectionColorFill(true)
                finishSelectionTransform(apply = true)
            }
            field = value
        }
    var layerPickMode: Boolean = false
        set(value) {
            field = value
            if (!value && layerPickPreviewId != null) {
                layerPickPreviewId = null
                onLayerPickPreview(null)
            }
        }
    var onLayerPickCandidates: (List<String>) -> Unit = {}
    var onLayerPickPreview: (String?) -> Unit = {}
    private var layerPickContact = false
    private var layerPickPreviewId: String? = null

    internal fun layerCandidatesAt(normalizedX: Float, normalizedY: Float): List<String> {
        if (normalizedX !in 0f..1f || normalizedY !in 0f..1f) return emptyList()
        return layerOrder.asReversed().filter { layerId ->
            if ((layerOpacities[layerId] ?: 1f) <= 0f) return@filter false
            val mask = layerMasks[layerId]
            if (mask?.enabled == true) {
                val surface = layerMaskSurfaces[layerId]?.let { layerMasks[layerId]?.expressed(it) ?: it }
                if (surface != null && surface.alphaAt(
                        (normalizedX * surface.logicalWidth).toInt().coerceIn(0, surface.logicalWidth - 1),
                        (normalizedY * surface.logicalHeight).toInt().coerceIn(0, surface.logicalHeight - 1),
                    ) == 0) return@filter false
            }
            val raster = rasterLayerTileSurfaces[layerId]
            val rasterHit = raster != null && (raster.pixelAt(
                (normalizedX * raster.logicalWidth).toInt().coerceIn(0, raster.logicalWidth - 1),
                (normalizedY * raster.logicalHeight).toInt().coerceIn(0, raster.logicalHeight - 1),
            ) ushr 24) > 0
            val elements = layerElementBitmaps[layerId]
            fun bitmapHit(bitmap: Bitmap?): Boolean = bitmap != null && !bitmap.isRecycled &&
                (bitmap.getPixel(
                    (normalizedX * bitmap.width).toInt().coerceIn(0, bitmap.width - 1),
                    (normalizedY * bitmap.height).toInt().coerceIn(0, bitmap.height - 1),
                ) ushr 24) > 0
            rasterHit || bitmapHit(elements?.base) || bitmapHit(elements?.additions) || elements?.surfaces().orEmpty().any {
                it.pixelAt((normalizedX * it.logicalWidth).toInt().coerceIn(0, it.logicalWidth - 1),
                    (normalizedY * it.logicalHeight).toInt().coerceIn(0, it.logicalHeight - 1)) ushr 24 > 0
            }
        }
    }
    var layerOpacities: Map<String, Float> = emptyMap()
        set(value) {
            val normalized = value.mapValues { (_, opacity) -> opacity.coerceIn(0f, 1f) }
            if (field != normalized) {
                field = normalized
                invalidate()
            }
        }
    var layerBlendModes: Map<String, LayerBlendMode> = emptyMap()
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var layerColorReplacements: Map<String, LayerColorReplacement> = emptyMap()
        set(value) { if (field != value) { field = value; invalidateLayerComposition() } }
    var alphaLockedLayers: Set<String> = emptySet()
        set(value) { if (field != value) { field = value; invalidate() } }
    /** Whether the eraser is kept off layer [layerId]: transparent pixels are locked and the preference does not let it through. */
    private fun lockStopsEraser(layerId: String) = layerId in alphaLockedLayers && !ActiveCanvasPreferences.value.tool.eraseLockedTransparent

    /** Why erasing the active layer is refused, in the user's words; null when its transparency lock does not stop it. */
    private fun lockedEraserMessage(): String? = if (!lockStopsEraser(activeLayerId)) null else
        if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
            "此图层锁定了不透明度，橡皮不起作用。可取消锁定，或在首选项的「工具」里打开「锁定透明像素时橡皮仍然有效」"
        else "This layer's transparency is locked. Unlock it, or let the eraser work on locked layers in Preferences > Tools."
    var alphaLockBaseContentIds: Map<String, Set<String>> = emptyMap()
        set(value) { if (field != value) { field = value; invalidate() } }
    var clippedLayers: Set<String> = emptySet()
        set(value) { if (field != value) { field = value; invalidate() } }
    var layerMasks: Map<String, LayerMask> = emptyMap()
        set(value) { if (field != value) { field = value; invalidate() } }
    var layerMaskSurfaces: Map<String, MaskTileSurfaceSnapshot> = emptyMap()
        set(value) { if (field != value) { field = value; invalidate() } }
    var onLayerMaskEditingChanged: (String?) -> Unit = {}
    private var editingLayerMaskId: String? = null
        set(value) { if (field != value) { field = value; onLayerMaskEditingChanged(value) } }
    private var boundMaskSurfaceValues: Map<String, MaskTileSurfaceSnapshot>? = null
    private var layerMaskOverlayId: String? = null
    private var layerMaskOverlayBitmap: Bitmap? = null
    private var layerMaskOverlayKey: List<Any?>? = null
    private val layerMaskOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(185, 82, 214)
        alpha = 105
    }
    private val layerMaskOverlayCutoutPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        blendMode = BlendMode.DST_OUT
    }

    fun toggleLayerMaskOverlay(layerId: String): Boolean {
        if (layerMasks[layerId]?.surface == null || layerMaskSurfaces[layerId] == null) return false
        layerMaskOverlayId = if (layerMaskOverlayId == layerId) null else layerId
        invalidate()
        return true
    }
    /** Preferences > Layer/Frame > Show mask area when a mask is created. */
    internal fun showMaskAreaOnCreate(layerId: String) {
        if (!ActiveCanvasPreferences.value.display.showMaskOnCreate || layerMaskOverlayId == layerId) return
        layerMaskOverlayId = layerId
        invalidate()
    }
    fun bindLayerMaskSurfaces(value: Map<String, MaskTileSurfaceSnapshot>) {
        if (boundMaskSurfaceValues == value) return
        boundMaskSurfaceValues = value
        layerMaskSurfaces = value
    }

    internal fun installLayerMaskAttachment(layerId: String, attachment: LayerMask?, assets: app.inkloom.document.DocumentAssetService) {
        if (editingLayerMaskId == layerId) {
            cancelLayerMaskGesture()
            editingLayerMaskSurface = null
            if (attachment == null) editingLayerMaskId = null
        }
        if (attachment == null && layerMaskOverlayId == layerId) layerMaskOverlayId = null
        layerMasks = if (attachment == null) layerMasks - layerId else layerMasks + (layerId to attachment)
        val snapshot = attachment?.surface?.let { assets.loadMaskTileSurface(it).snapshot() }
        layerMaskSurfaces = if (snapshot == null) layerMaskSurfaces - layerId else layerMaskSurfaces + (layerId to snapshot)
        invalidate()
    }
    private var editingLayerMaskSurface: MaskTileSurface? = null
    private var maskWorkingAssetPath: String? = null
    private var layerMaskGesture: MaskBrushContact? = null
    var layerOrder: List<String> = emptyList()
        set(value) { if (field != value) { field = value; resetStrokeTiles() } }
    /**
     * Onion-skin cels of animation folders, by layer id: shown faintly and tinted on screen only.
     * They are hidden layers, so references, the eyedropper, picking and exports never see them.
     */
    var onionSkin: Map<String, app.inkloom.document.OnionSkinCel> = emptyMap()
        set(value) { if (field != value) { field = value; resetStrokeTiles(); invalidate() } }
    /** The light table layers, each drawn just below the cel being drawn, on screen only. */
    internal var lightTableImages: List<LightTableImage> = emptyList()
        set(value) { if (field != value) { field = value; invalidate() } }
    /** Light table tool: on, the light table layer it acts on, and where its picks and changes go. */
    internal var lightTableToolOn = false
        set(value) { if (field != value) { field = value; invalidate() } }
    internal var lightTableSelected: String? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    internal var onLightTableSelected: (LightTableImage) -> Unit = {}; internal var editTimelineStep: ((Int) -> Unit)? = null; private val editTimelineGesture = EditTimelineGesture(); private val marqueeTurn = MarqueeTurn()
    internal var onLightTableChanged: (LightTableImage) -> Unit = {}
    private val lightTableTool = LightTableTool()
    /** Keyframed layers' poses at the current frame: the canvas shows each layer where its keys put it. */
    internal var keyedPoses: Map<String, app.inkloom.document.LayerPose> = emptyMap()
        set(value) { if (field != value) { field = value; invalidate() } }
    /** Unlinked layer masks' own poses at the current frame (the mask keyframes). */
    internal var keyedMaskPoses: Map<String, app.inkloom.document.LayerPose> = emptyMap()
        set(value) { if (field != value) { field = value; invalidate() } }
    /** The current frame and the page's 2D camera, for the Object tool's keyframe frame. */
    internal var keyFrame = 0
    internal var cameraTrack: app.inkloom.document.CameraTrack? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    /** Show camera path: the camera's centre over the frames, as x, y page fractions. */
    internal var cameraPath: FloatArray? = null
        set(value) { if (!value.contentEquals(field)) { field = value; invalidate() } }
    internal var onKeyframeChanged: (KeyframeTarget) -> Unit = {}
    /** The field guides: camera frames (corner fractions), first to last, drawn fading. */
    internal var cameraFieldGuides: List<FloatArray> = emptyList()
        set(value) { if (field.size != value.size || field.zip(value).any { (a, b) -> !a.contentEquals(b) }) { field = value; invalidate() } }
    /** Show all layer borders: each shown layer's corners as page fractions. */
    internal var layerBorders: List<FloatArray> = emptyList()
        set(value) { if (field.size != value.size || field.zip(value).any { (a, b) -> !a.contentEquals(b) }) { field = value; invalidate() } }
    /** The output frame and title-safe area, shown on an animation page. */
    internal var animationFrames: Pair<app.inkloom.document.PageArea, app.inkloom.document.PageArea?>? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    private val keyframeTool = KeyframeCanvasTool()
    private var drawTransforms: Map<String, android.graphics.Matrix> = emptyMap()
    /** Each moving mask's map relative to its layer's, for the canvas path; and whether this pass shows motion at all. */
    private var drawMaskTransforms: Map<String, android.graphics.Matrix> = emptyMap()
    private var drawingMotion = false

    private val objectFrameGuide = ObjectFrameGuide()
    private fun objectToolActive() = tool == EditorTool.SELECT && selectionShape == SelectionShape.OBJECT
    /** The Object tool on a frame border folder edits and turns its frames (Object tool on frames). */
    private fun frameObjectActive() = objectToolActive() && frameTool.folderId?.let { folder ->
        // Only while the frame border folder (or its border line layer) is the editing layer: a drawing layer inside it picks its own lines.
        val editing = boundDocumentLayers?.firstOrNull { it.id == activeLayerId }
        (activeLayerId == folder || editing?.frameBorderOf == folder) && ObjectLayerRules.objectTakes(folder)
    } == true
    private var frameObjectContact = false

    /** The Object tool's keyframe frame: the camera for a 2D camera folder, else the selected layer when its keyframes are on. */
    private fun keyframeTarget(): KeyframeTarget? {
        if (tool != EditorTool.SELECT || selectionShape != SelectionShape.OBJECT) return null
        val layers = boundDocumentLayers ?: return null
        val layer = layers.firstOrNull { it.id == activeLayerId } ?: return null
        if (layer.cameraFolder || app.inkloom.document.LayerHierarchy.ancestors(layers, layer).any { it.cameraFolder })
            return KeyframeTarget.Camera(cameraTrack?.at(keyFrame) ?: app.inkloom.document.CameraPose.IDENTITY)
        // With the layer's unlinked mask chosen for editing, the frame keys the mask (the mask keyframes).
        if (editingLayerMaskId == layer.id && layer.mask?.linked == false) layer.motion?.takeIf { it.enabled }?.let { motion ->
            return KeyframeTarget.Layer(layer.id, motion.maskAt(keyFrame) ?: app.inkloom.document.LayerPose.IDENTITY, mask = true)
        }
        val motion = layer.motion?.takeIf { it.enabled && it.keys.isNotEmpty() } ?: return null
        return KeyframeTarget.Layer(layer.id, motion.at(keyFrame), keyframeContent(layer.id))
    }

    /** The layer's drawn pixels on screen (left, top, right, bottom) for the keyframe frame, kept per surface revision. */
    private var keyframeContentCache: Triple<String, Long, FloatArray?>? = null
    private fun keyframeContent(layerId: String): FloatArray? {
        val surface = rasterTileSurfaceFor(layerId) ?: return null
        val revision = surface.revision
        keyframeContentCache?.takeIf { it.first == layerId && it.second == revision }?.let { return it.third }
        val sx = width / surface.logicalWidth.coerceAtLeast(1).toFloat(); val sy = height / surface.logicalHeight.coerceAtLeast(1).toFloat()
        val box = app.inkloom.engine.v5.tools.selectionContentBounds(surface.snapshot())
            ?.let { floatArrayOf(it.left * sx, it.top * sy, it.right * sx, it.bottom * sy) }
        keyframeContentCache = Triple(layerId, revision, box)
        return box
    }

    /** Each moved layer's map on the page on screen, with the Object tool's drag shown as it goes. */
    private fun displayPoses(): Map<String, app.inkloom.document.LayerPose> {
        val dragged = (keyframeTool.preview as? KeyframeTarget.Layer)?.takeIf { !it.mask }
        return if (dragged == null) keyedPoses else keyedPoses + (dragged.layerId to dragged.pose)
    }
    private fun displayMaskPoses(): Map<String, app.inkloom.document.LayerPose> {
        val dragged = (keyframeTool.preview as? KeyframeTarget.Layer)?.takeIf { it.mask }
        return if (dragged == null) keyedMaskPoses else keyedMaskPoses + (dragged.layerId to dragged.pose)
    }
    /** Each moving mask's map in [unit] per page pixel on a [w] × [h] surface. */
    private fun maskMoves(unit: Float, w: Float, h: Float): Map<String, app.inkloom.document.Affine2D> =
        boundDocumentLayers?.let { app.inkloom.document.LayerMotionEdits.maskTransforms(it, displayPoses(), displayMaskPoses(), unit, w / 2f, h / 2f) }.orEmpty()
    private fun displayMaskTransforms(): Map<String, android.graphics.Matrix> {
        val layers = boundDocumentLayers ?: return emptyMap()
        val unit = width / pageModelWidth.coerceAtLeast(1f)
        val masks = maskMoves(unit, width.toFloat(), height.toFloat())
        if (masks.isEmpty()) return emptyMap()
        val layerMoves = app.inkloom.document.LayerMotionEdits.transforms(layers, displayPoses(), unit, width / 2f, height / 2f)
        return masks.mapNotNull { (id, mask) ->
            val relative = (layerMoves[id] ?: app.inkloom.document.Affine2D.IDENTITY).inverted()?.times(mask) ?: return@mapNotNull null
            if (relative.isIdentity) null else id to android.graphics.Matrix().apply { setValues(floatArrayOf(relative.a, relative.c, relative.e, relative.b, relative.d, relative.f, 0f, 0f, 1f)) }
        }.toMap()
    }
    private fun displayTransforms(): Map<String, android.graphics.Matrix> {
        val layers = boundDocumentLayers ?: return emptyMap()
        val poses = displayPoses()
        if (poses.isEmpty()) return emptyMap()
        val unit = width / pageModelWidth.coerceAtLeast(1f)
        return app.inkloom.document.LayerMotionEdits.transforms(layers, poses, unit, width / 2f, height / 2f).mapValues { (_, it) ->
            android.graphics.Matrix().apply { setValues(floatArrayOf(it.a, it.c, it.e, it.b, it.d, it.f, 0f, 0f, 1f)) }
        }
    }
    /** Whether this pass draws the light table (the live canvas, not a reference or export pass). */
    private var drawingLightTable = false
    private val projectionMotion = ProjectionMotion()
    /** This pass's moving masks, for folders' group nodes (the mask keyframes on folder masks). */
    private var folderMaskMoves: Map<String, app.inkloom.document.Affine2D> = emptyMap()

    /** The light table layers that show just below [layerId]; the one the tool is dragging shows on top instead. */
    private fun drawLightTableBelow(canvas: Canvas, layerId: String) {
        if (!drawingLightTable) return
        val draft = lightTableTool.draft?.entry?.id
        val below = lightTableImages.filter { it.anchorId == layerId && it.entry.id != draft }
        if (below.isNotEmpty()) LightTableOverlay.draw(canvas, below, width, height, pageModelWidth)
    }
    /** [layerOrder] with the onion-skin cels in their document positions. */
    var displayLayerOrder: List<String> = emptyList()
        set(value) { if (field != value) { field = value; if (onionSkin.isNotEmpty()) invalidate() } }
    private var layerElementBitmaps: Map<String, LayerElementBitmaps> = emptyMap()
    /** A pixel-art page: hard pixels, and a pixel grid once each pixel is large enough on screen. */
    internal var pixelArt: Boolean = false
        set(value) { if (field == value) return; field = value; rasterTileRenderer.nearestNeighbor = value; invalidate() }
    /** Pixel strokes wrap around the page edges. */
    internal var pixelWrap: Boolean = false
    /** Strokes paint every tile identical to the one being drawn in, on the guide grid's tiles. */
    internal var pixelLinkedTiles: Boolean = false
    internal var pixelGuideGrid: app.inkloom.pixel.PixelGuideGrid = app.inkloom.pixel.PixelGuideGrid.NONE
        set(value) { if (field == value) return; field = value; invalidate() }
    private val pixelGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun drawPixelGuideGrid(canvas: Canvas) {
        val grid = pixelGuideGrid
        val (columns, rows) = pixelPageSize
        if (!pixelArt || grid == app.inkloom.pixel.PixelGuideGrid.NONE || columns <= 0 || rows <= 0) return
        // Cells may be wider or taller than square when the page has wide or tall pixels.
        val cell = width.toFloat() / columns
        val cellY = height.toFloat() / rows
        pixelGuidePaint.color = app.inkloom.ui.theme.Accent.let { Color.argb(150, (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) }
        pixelGuidePaint.strokeWidth = resources.displayMetrics.density / viewportScale.coerceAtLeast(.01f)
        val w = width.toFloat(); val h = height.toFloat()
        if (!grid.iso) {
            var x = grid.size; while (x < columns) { canvas.drawLine(x * cell, 0f, x * cell, h, pixelGuidePaint); x += grid.size }
            var y = grid.size; while (y < rows) { canvas.drawLine(0f, y * cellY, w, y * cellY, pixelGuidePaint); y += grid.size }
            return
        }
        // 2:1 lines both ways, a diamond [grid.size] pixels wide and half as tall.
        canvas.save(); canvas.clipRect(0f, 0f, w, h)
        // In picture pixels the lines rise one pixel every two across; on screen that follows the cell shape.
        val step = grid.size / 2f * cellY
        val slope = cellY / cell / 2f
        var c = -w
        while (c < h + w) { canvas.drawLine(0f, c, w, c + w * slope, pixelGuidePaint); canvas.drawLine(0f, c, w, c - w * slope, pixelGuidePaint); c += step }
        canvas.restore()
    }
    internal var pixelGrid: Boolean = true
        set(value) { if (field == value) return; field = value; invalidate() }
    /** The page's width and height in pixels, for the pixel grid. */
    internal var pixelPageSize: Pair<Int, Int> = 0 to 0
        set(value) { if (field == value) return; field = value; invalidate() }
    private val pixelGridPaint = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 0f; color = Color.argb(46, 128, 128, 128) }

    private fun drawPixelGrid(canvas: Canvas) {
        val (columns, rows) = pixelPageSize
        if (!pixelArt || !pixelGrid || columns <= 0 || rows <= 0 || width <= 0 || height <= 0) return
        val cellX = width.toFloat() / columns
        val cellY = height.toFloat() / rows
        if (PixelGridRule.visible(minOf(cellX, cellY) * viewportScale).not()) return
        val lines = FloatArray((columns + rows + 2) * 4)
        var index = 0
        for (column in 0..columns) {
            val x = column * cellX
            lines[index++] = x; lines[index++] = 0f; lines[index++] = x; lines[index++] = height.toFloat()
        }
        for (row in 0..rows) {
            val y = row * cellY
            lines[index++] = 0f; lines[index++] = y; lines[index++] = width.toFloat(); lines[index++] = y
        }
        canvas.drawLines(lines, 0, index, pixelGridPaint)
    }

    /** Display palette color on canvas: this colour laid semi-transparently over the whole page; null for none. */
    internal var paletteOverlayArgb: Int? = null
        set(value) { if (field == value) return; field = value; paletteOverlayPaint.color = value ?: 0; invalidate() }
    private val paletteOverlayPaint = Paint()

    /** Comic trim, bleed and safe-area guides, in fractions of the visible page; null for none. */
    internal var comicGuides: app.inkloom.document.ComicPageFrames? = null
        set(value) { if (field == value) return; field = value; invalidate() }
    private val comicGuidePainter = ComicGuidePainter()
    /** The animation camera's frame corners in fractions of the visible page (x, y × 4); null for none. */
    internal var cameraFrame: FloatArray? = null
        set(value) { if (field.contentEquals(value)) return; field = value; invalidate() }
    private val cameraFramePainter = CameraFramePainter()

    /** The checkerboard's two colours where the canvas is transparent (View > Transparent area), or null for white. */
    internal var transparentChecker: Pair<Int, Int>? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    private fun drawTransparentChecker(canvas: Canvas, light: Int, dark: Int) {
        val cell = 8f * resources.displayMetrics.density
        paperFillPaint.color = light
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paperFillPaint)
        paperFillPaint.color = dark
        for (y in 0..(height / cell).toInt()) for (x in 0..(width / cell).toInt())
            if ((x + y) % 2 == 0) canvas.drawRect(x * cell, y * cell, minOf((x + 1) * cell, width.toFloat()), minOf((y + 1) * cell, height.toFloat()), paperFillPaint)
    }
    var pagePaperColor: Int? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    var pagePaperDensity = app.inkloom.document.PaperDensity.DENSE
    var pagePaperPattern: PaperPattern? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    var brushSpacing: Float = .12f
    var brushSpacingMode: Int = BrushGap.FIXED
    var brushAntiAliasMode: Int = BrushAntiAlias.MEDIUM
    /** The smudge or blur brush in hand. */
    var blendBrush = app.inkloom.engine.v5.tools.BlendBrush()
    private var borrowedSmudgePreset: app.inkloom.brushpresetv5.BrushPresetV5? = null
    private var borrowedSmudgeTip: RasterBlendTip? = null
    private var smudgeTipFailure: String? = null

    /** Resolve an authored tip before contact so pen-down never decodes an imported image. */
    fun setBorrowedSmudgeTip(preset: app.inkloom.brushpresetv5.BrushPresetV5?) {
        if (borrowedSmudgePreset == preset) return
        borrowedSmudgePreset = preset
        borrowedSmudgeTip = null
        smudgeTipFailure = null
        if (preset == null) return
        val texture = preset.tipTexture
        val assets = texture?.assetPaths?.takeIf { it.isNotEmpty() }
            ?: texture?.assetPath?.let { listOf(it) }.orEmpty()
        val mask = if (assets.isNotEmpty()) {
            assets.singleOrNull()?.let { path ->
                v5BrushTipMasks.resolve(BrushTipMaskRequest(path, preset.tip.hardness.coerceIn(0f, 1f),
                    alphaThresholdEnabled = texture?.alphaThreshold != null,
                    alphaThreshold = texture?.alphaThreshold ?: 0f))
            }
        } else if (texture?.procedural != false) {
            BrushTipMask.procedural(texture?.proceduralKind ?: ProceduralTipKind.ROUND, 96, preset.renderSeed,
                texture?.toothStrength?.coerceIn(0f, 1f) ?: .8f, preset.tip.hardness.coerceIn(0f, 1f))
        } else null
        if (mask == null) {
            smudgeTipFailure = "UNSUPPORTED_WITH_EXPLICIT_REASON: BLEND_TIP_ASSET_UNAVAILABLE"
            return
        }
        val spacing = preset.spacing ?: app.inkloom.brushpresetv5.SpacingSettings()
        borrowedSmudgeTip = RasterBlendTip(mask, preset.tip.aspect, preset.tip.rotationDegrees,
            spacing.mode, spacing.value)
    }
    var eraserWidth: Float = 24f
        set(value) {
            field = value
            if (hoverCursorVisible && hoverCursorUsesEraser) invalidateInternalHoverCursor()
            onHoverCursorStyleChanged?.invoke()
        }
    var eraserHardness: Float = 1f
    var eraserOpacity: Float = 1f
    var eraserPressureSize: Boolean = false
    var eraserTipAssetPath: String? = null
    var fingerDrawingEnabled: Boolean
        get() = fingerToolsOn && !fingerSwipeIsHand
        set(value) { fingerToolsOn = value }
    var singleFingerDoubleTapUndo: Boolean = false
        set(value) {
            field = value
            if (!value) singleFingerDoubleTapUndoGesture.cancel()
        }
    var twoFingerDoubleTapUndo: Boolean = true
    var threeFingerTapRedo: Boolean = true
    /** Turns pages with a one-finger flick at fit zoom; [onPageSwipe] receives true for the next page. */
    var pageSwipeEnabled: Boolean = false
    /** Forgets a pending single- or two-finger tap so it cannot complete a double-tap gesture. */
    fun cancelPendingTapGestures() {
        singleFingerDoubleTapUndoGesture.cancel()
        twoFingerTapUndoGesture.cancel()
    }
    var onPageSwipe: (Boolean) -> Unit = {}
    var twoFingerRotationEnabled: Boolean = false
    var rulerEnabled: Boolean = false
        set(value) { if (field == value) return; field = value; if (!value) rulerGestureMode = null; invalidate() }
    var rulerAssisted: Boolean = true
    var rulerGuide: RulerGuideState = RulerGuideState()
        set(value) { val next = value.normalized(); if (field == next) return; field = next; invalidate() }
    var onRulerGuideChanged: (RulerGuideState) -> Unit = {}
    var canvasGuideState: CanvasGuideState = CanvasGuideState()
        set(value) { val next = value.normalized(); if (field == next) return; field = next; if (!field.alignmentGuidesEnabled) canvasGuideGestureMode = null; invalidate() }
    var onCanvasGuideChanged: (CanvasGuideState) -> Unit = {}
    /** Special rulers on the layers covering the active layer; set with [setRulers]. */
    private val specialRulers = LayerSpecialRulerCanvas(resources.displayMetrics.density)
    var globalMotionFiltering = app.inkloom.brushpresetv5.MotionFilteringSettings()
    var rasterToolMotionFiltering = app.inkloom.brushpresetv5.MotionFilteringSettings()
    private fun brushMotionFiltering() = compiledBrushProgramV5?.preset?.stroke?.motionFiltering ?: app.inkloom.brushpresetv5.MotionFilteringSettings()
    var globalStrokeStabilization: Float = 0f
    var pressureSensitivity: Float = 1f
    var pressureMinimumInput: Float = 0f
    var pressureMaximumInput: Float = 1f
    var pressureResponseCurve: List<Float> = app.inkloom.document.PressureResponseCurve.LINEAR
    var stylusButtons = app.inkloom.settings.StylusButtonMap()
    var shapeKind: ShapeKind = ShapeKind.RECTANGLE
    /** Direct draw: with a figure set, the shape tool paints it with the current brush instead of making shape objects. */
    var shapeFigure: app.inkloom.document.FigureKind? = null
        set(value) {
            if (field == value) return
            field = value; dropFigureStroke(); figureTool.reset(); value?.let { figureTool.kind = it }; invalidate()
        }
    internal val figureTool = FigureToolController()
    private val figureDraftPainter = FigureDraftPainter()
    private var figurePaint: V5PaintConfiguration? = null
    /** The inside of the figure being dragged, shown in the main colour until it is filled. */
    private var figureFillPreview: FloatArray? = null
    var selectionShape: SelectionShape = SelectionShape.FREEFORM
        set(value) { if (field != value) polylineSelection = PolylineSelection(); field = value }
    var selectionBrushSize: Float = 42f
        set(value) { field = value.coerceIn(4f, 300f); invalidate() }
    var selectionThreshold: Float = .25f
        set(value) { field = value.coerceIn(0f, 1f) }
    /** Magic wand: only the touched, connected area; off selects every pixel of that colour. */
    var selectionContiguous: Boolean = true
    /** Magic wand: the transparent area enclosed by lines, as the bucket's [fillEnclosedTransparent]. */
    var selectionEnclosedTransparent: Boolean = false
    var selectionTransparencyTolerance: Int = 0
        set(value) { field = value.coerceIn(0, 255) }
    /** The magic wand takes the touched area only (the enclosed area always does). */
    /** The magic wand's sampling mode with what it asks of the flood. */
    private fun wandReading(): WandReading = ActiveCanvasPreferences.value.autoSelect.let {
        WandReading(app.inkloom.settings.RegionSampling.of(selectionEnclosedTransparent, selectionContiguous, it.softLines, it.drawnArea), it)
    }
    /** Magic wand: bridge gaps in line art (0 off, 1-3 small to large), as the Close gap. */
    var selectionCloseGapLevel: Int = 0
    /**
     * Lasso selection mode: false (Single stroke) closes a freehand lasso when the pen lifts;
     * true (Multiple input) keeps adding strokes until the start point is tapped.
     */
    var lassoMultipleInput: Boolean = false
    var selectionMode: SelectionMode = SelectionMode.REPLACE
    var selectionFilter: SelectionFilter = SelectionFilter.ALL
    var referenceTarget: ReferenceTarget = ReferenceTarget.ALL_VISIBLE
    /** The kind multiple referring had when last switched off ([CanvasModifierMap.toggledReference]). */
    var referenceMultipleTarget: ReferenceTarget = ReferenceTarget.ALL_VISIBLE
    var eyedropperReferenceTarget: ReferenceTarget = ReferenceTarget.ALL_VISIBLE
    var eyedropperIncludePaper: Boolean = true
    var referenceLayerIds: Set<String> = emptySet()
    var draftLayerIds: Set<String> = emptySet()
    var excludeDraftLayersFromReference: Boolean = true
    var excludeLockedLayersFromReference: Boolean = false
    var excludeActiveLayerFromReference: Boolean = false
    var excludePaperFromReference: Boolean = false
    var excludeImportedBackgroundFromReference: Boolean = false
    var excludeTextFromReference: Boolean = false
    var liquifyMode: LiquifyMode = LiquifyMode.PUSH
    /** The mode of the liquify contact in progress: Alt at pen-down turns it the other way. */
    private val gestureLiquifyMode get() = if (liquifyFlipped) CanvasModifierMap.flipped(liquifyMode) else liquifyMode
    var liquifyStrength: Float = .55f
        set(value) { field = value.coerceIn(0f, 1f) }
    var liquifyHardness: Float = .5f
        set(value) { field = value.coerceIn(0f, 1f) }
    var liquifyDistortion: Float = 0f
        set(value) { field = value.coerceIn(0f, 1f) }
    var liquifyMomentum: Float = 0f
        set(value) { field = value.coerceIn(0f, 1f) }
    var correctLineMode: CorrectLineMode = CorrectLineMode.SMOOTH
    var vectorEditOptions = app.inkloom.settings.VectorEditOptions()
    var correctLineAmount: Float = .55f
        set(value) { field = value.coerceIn(0f, 1f) }
    var pageModelWidth: Float = 1600f
    /** The page width brush sizes are measured by, where it is not the page's own (InkPage.brushWidth). */
    var brushWidth: Float? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    /** How many units of a brush size the page is wide: REFERENCE_WIDTH, and more as an infinite page grows, so that brushes stay as wide as they were. */
    private val brushUnits: Float
        get() = brushWidth?.takeIf { it > 0f }?.let { REFERENCE_WIDTH * pageModelWidth.coerceAtLeast(1f) / it } ?: REFERENCE_WIDTH
    /** Page DPI, for the halftone frequency of the Tone layer property. */
    var pageDpi: Float = 300f
        set(value) { if (field != value) { field = value; invalidate() } }
    var pageModelHeight: Float = 2263f
    var onShapeCommitted: (PageElement.Shape) -> Unit = {}
    /** A held freeform gesture that QuickShape recognized remains editable after pen-up. */
    var onQuickShapeCommitted: ((PageElement.Shape) -> Unit)? = null
    var onGradientCommitted: (startX: Float, startY: Float, endX: Float, endY: Float, definition: GradientDefinition, selectionMask: MaskTileSurfaceSnapshot?) -> Unit = { _, _, _, _, _, _ -> }
    var gradientDefinition: GradientDefinition = GradientDefinition(stops = listOf(GradientColorStop(0f, 0xFF111111L), GradientColorStop(1f, 0xFFFFFFFFL)))
        set(value) { if (field == value) return; field = value; if (gradientDraftOpen) invalidate() }
    var gradientAngleSnapEnabled: Boolean = false
    var gradientAngleSnapDegrees: Float = 45f
    var editableGradient: PageElement.Shape? = null
    var onGradientHandleChanged: (PageElement.Shape) -> Unit = {}
    private var gradientGestureHandle: Int = -1
    private var gradientGestureStart: PageElement.Shape? = null
    /** Paint-bucket fill: receives the fill mask bitmap (page-local pixels) plus the
     *  mask's bounding box in normalized page coordinates, the fill color and opacity.
     *  The host persists the mask and creates a [PageElement.Fill]. */
    var onSparseFillCommitted: ((mask: MaskTileSurfaceSnapshot, colorArgb: Long, opacity: Float, edgeUnderpaintPixels: Int) -> Unit)? = null
    /** Enclose-and-erase and lasso erase hand their mask here to clear it from the editing layer. */
    var onSparseEraseCommitted: ((mask: MaskTileSurfaceSnapshot) -> Unit)? = null

    /** Gap check marks as page fractions (x, y, radius as a fraction of the page width); cleared on the next touch. */
    var gapMarks: List<FloatArray> = emptyList()
        private set
    private val gapMarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(226, 64, 64) }

    /**
     * The fill reference (unpremultiplied ARGB) for gap check in canvas pixels, or as close as the
     * working budget allows on a very large canvas: pixels, width, height, scanned.
     */
    fun gapCheckReference(): GapCheckReference {
        val (sampleWidth, sampleHeight) = regionToolSample(1f, 1f, 0, GAP_CHECK_BYTES_PER_PIXEL) ?: (width.coerceAtLeast(1) to height.coerceAtLeast(1))
        val scanned = pageHasImportedBackground && !excludeImportedBackgroundFromReference
        val pixels = referenceRegion(sampleWidth, sampleHeight, 0, 0, sampleWidth, sampleHeight, includePaper = scanned)
        val maxGap = (GAP_CHECK_MODEL_PIXELS * sampleWidth / pageModelWidth.coerceAtLeast(1f)).roundToInt()
            .coerceIn(1, EncloseFill.MAX_PIXELS)
        return GapCheckReference(pixels, sampleWidth, sampleHeight, scanned, maxGap)
    }

    class GapCheckReference(val pixels: IntArray, val width: Int, val height: Int, val scanned: Boolean, val maxGapPixels: Int)

    fun showGapMarks(gaps: List<GapCheck.Gap>, reference: GapCheckReference) {
        val minRadius = 6f / reference.width
        gapMarks = gaps.map { floatArrayOf(it.x / reference.width, it.y / reference.height,
            maxOf((it.radius + 4f) / reference.width, minRadius)) }
        invalidate()
    }

    private fun drawGapMarks(canvas: Canvas) {
        if (gapMarks.isEmpty()) return
        gapMarkPaint.strokeWidth = 2f * resources.displayMetrics.density / viewportScale
        gapMarks.forEach { mark -> canvas.drawCircle(mark[0] * width, mark[1] * height, mark[2] * width, gapMarkPaint) }
    }
    /** Immutable generation handoff; bitmap materialization belongs on a persistence worker. */
    var onRasterLayerCommitted: ((RasterLayerCommit) -> Unit)? = null
    internal var onLayerMaskStrokeCommitted: ((String, MaskTileSurfaceSnapshot) -> LayerMaskStrokeHistory?)? = null
    var onLayerMaskSurfaceCommitted: (layerId: String, mask: MaskTileSurfaceSnapshot) -> Unit = { _, _ -> }

    private fun mergeDirtyBounds(current: Rect?, changed: Rect): Rect =
        current?.apply { union(changed) } ?: Rect(changed)

    private fun commitRasterLayerPatch(
        snapshot: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot,
        dirtyBounds: Rect?,
        layerId: String = activeLayerId,
        vector: app.inkloom.document.VectorLayerContent? = null,
    ) {
        val dirty = dirtyBounds ?: return
        val clipped = PixelRect(dirty.left, dirty.top, dirty.right, dirty.bottom).intersect(
            PixelRect(0, 0, snapshot.logicalWidth, snapshot.logicalHeight),
        )
        if (!clipped.isEmpty) onRasterLayerCommitted?.invoke(RasterLayerCommit(layerId, snapshot, clipped, vector = vector))
    }

    private fun publishRasterSelectionEdit(layerId: String, surface: PixelTileSurface, bounds: PixelRect) {
        commitRasterLayerPatch(surface.snapshot(), Rect(bounds.left, bounds.top, bounds.right, bounds.bottom), layerId)
        val displayLeft = (bounds.left * width.toFloat() / surface.logicalWidth).toInt() - 2
        val displayTop = (bounds.top * height.toFloat() / surface.logicalHeight).toInt() - 2
        val displayRight = (bounds.right * width.toFloat() / surface.logicalWidth).toInt() + 2
        val displayBottom = (bounds.bottom * height.toFloat() / surface.logicalHeight).toInt() + 2
        invalidate(displayLeft, displayTop, displayRight, displayBottom)
    }
    var onCanvasContact: () -> Unit = {}
    var onBackKey: () -> Boolean = { false }
    private var backKeyConsumed = false
    var onColorDropCommitted: (Int) -> Unit = {}
    var onSelectionActiveChanged: (Boolean) -> Unit = {}
        set(value) {
            field = value
            lastReportedSelectionActive = null
            notifySelectionActiveChanged()
        }
    private var continueFillingColor: Int? = null
    var fillSensitivity: Float = .25f
    var fillSubTool: FillSubTool = FillSubTool.BUCKET
    var fillCloseGapPixels: Float = 0f
        set(value) { field = value.coerceIn(0f, 64f) }
    var fillAreaScalingPixels: Float = 0f
        set(value) { field = value.coerceIn(-64f, 64f) }
    var fillTargetMode: app.inkloom.settings.FillTargetMode = app.inkloom.settings.FillTargetMode.TOUCHED_COLOR
    var fillTargetColor: Int = Color.WHITE
    var fillExpansionShape: app.inkloom.settings.FillExpansionShape = app.inkloom.settings.FillExpansionShape.ROUND
    var fillAntiAlias: Boolean = true
    var fillConnectedOnly: Boolean = true
    var fillNarrowAreas: Boolean = false
    /**
     * The bucket takes the transparent area enclosed by lines, as the reference app's first sampling
     * mode: pixels no more opaque than [fillTransparencyTolerance], running on under the lines' edges.
     */
    var fillEnclosedTransparent: Boolean = false
    var fillTransparencyTolerance: Int = 0
        set(value) { field = value.coerceIn(0, 255) }
    var fillBlendMode: app.inkloom.brushpresetv5.BrushBlendMode = app.inkloom.brushpresetv5.BrushBlendMode.NORMAL
    var gradientBlendMode: app.inkloom.brushpresetv5.BrushBlendMode = app.inkloom.brushpresetv5.BrushBlendMode.NORMAL
    var gradientCreatesLayer = false
    var gradientStartFromCenter = false
    var gradientContourPaint = false
    /** Create gradient layer: the editor makes a new gradient layer from the drag; null leaves the gradient on the layer. */
    var onGradientLayerRequested: ((app.inkloom.document.LayerGenerator.Gradient) -> Unit)? = null
    private val activeFillBlendMode get() = advancedFillBlend
        ?: if (activeTool == EditorTool.FILL) fillBlendMode else app.inkloom.brushpresetv5.BrushBlendMode.NORMAL
    /** A pixel-art page fills exactly the matching pixels: no smoothing, no growing under lines. */
    private val fillSmooth: Boolean get() = fillAntiAlias && !pixelArt
    /** The bucket's largest difference from its target: transparency, or each colour channel's (0..255). */
    private fun fillTolerance(): Int = if (fillEnclosedTransparent) fillTransparencyTolerance
        else kotlin.math.round(fillSensitivityNow * 255f).toInt().coerceIn(0, 255)
    /** The colour the bucket fills over: nothing for the enclosed area, else the fill target's (null: the touched one). */
    private fun fillTarget(): Int? = if (fillEnclosedTransparent) Color.TRANSPARENT else when (fillTargetMode) {
        app.inkloom.settings.FillTargetMode.TOUCHED_COLOR -> null
        app.inkloom.settings.FillTargetMode.TRANSPARENT_ONLY -> Color.TRANSPARENT
        app.inkloom.settings.FillTargetMode.SPECIFIED_COLOR -> fillTargetColor
    }
    /** Whether the bucket's reference includes the paper: never when it fills over transparency. */
    private fun fillIncludesPaper(): Boolean = !fillEnclosedTransparent && fillTargetMode != app.inkloom.settings.FillTargetMode.TRANSPARENT_ONLY
    private fun fillConnected(): Boolean = fillEnclosedTransparent || fillConnectedOnly
    /** The enclosed area's run under its lines, in fill pixels at [scale] per page model pixel. */
    private fun fillUnderLine(scale: Float): Int = if (fillEnclosedTransparent) FloodFill.samplePixels(WandReading.ENCLOSED_UNDER_LINE_PIXELS, scale) else 0
    private val fillGrowPixels: Float get() = if (pixelArt) 0f else fillAreaScalingPixels
    var symmetryMode: SymmetryMode = SymmetryMode.NONE
        set(value) { if (field == value) return; field = value; if (value == SymmetryMode.NONE) symmetryGuideGesture = null; invalidate() }
    var symmetryGuide: SymmetryGuideState = SymmetryGuideState()
        set(value) { val next = value.normalized(); if (field == next) return; field = next; invalidate() }
    var symmetryAssisted: Boolean = true
    var onSymmetryGuideChanged: (SymmetryGuideState) -> Unit = {}
    var onViewportScale: (Float, Float, Float) -> Unit = { _, _, _ -> }
    var onViewportPan: (Float, Float) -> Unit = { _, _ -> }
    var onViewportPinch: ((Float, Float, Float, Float, Float) -> Unit)? = null
    var onViewportRotate: (Float) -> Unit = {}
    /** Two-finger turns: degrees plus the pivot in view pixels (the fingers' midpoint before this move). */
    var onViewportRotateAround: ((Float, Float, Float) -> Unit)? = null
    var pdfGotoLinks: List<PdfGotoLink> = emptyList()
    var onPdfGotoLink: (PdfGotoLink) -> Unit = {}
    var onUndoGesture: () -> Unit = {}
    var onRedoGesture: () -> Unit = {}
    var onColorSampled: (Int) -> Unit = {}
    /** An eyedropper contact ended on this colour (Auto-register color in Eyedropper listens here). */
    var onColorPicked: (Int) -> Unit = {}
    var onBrushSizeAdjusted: (Float) -> Unit = {}
    var onInputDiagnostic: (String, Float, Float, Int) -> Unit = { _, _, _, _ -> }
    var onKeyInputDiagnostic: (KeyInputDiagnostic) -> Unit = {}
    var onMotionInputDiagnostic: (MotionInputDiagnostic) -> Unit = {}
    var onPaintCapabilityRejected: (String) -> Unit = { reason ->
        post { android.widget.Toast.makeText(context, reason, android.widget.Toast.LENGTH_SHORT).show() }
    }
    var feedbackLanguage = app.inkloom.settings.UiLanguage.ENGLISH
    var onShortcutAction: (ShortcutActivation) -> Unit = {}
    /** Preferences > Tool > Switch tool temporarily: a tool key went down, and one held long enough came up. */
    var onToolKeyPressed: () -> Unit = {}
    var onToolKeyHeld: () -> Unit = {}

    private fun isToolKey(binding: app.inkloom.settings.ShortcutBinding): Boolean {
        if (binding.trigger != ShortcutTrigger.PRESS) return false
        if (binding.action == ShortcutAction.COMMAND) {
            val id = binding.command ?: return false
            return !id.startsWith(app.inkloom.settings.ExtraCommandCatalog.PREFIX) && app.inkloom.settings.CommandCatalog.find(id)?.category == app.inkloom.settings.ShortcutCategory.TOOLS
        }
        return binding.action !in setOf(ShortcutAction.PREVIOUS_BRUSH, ShortcutAction.NEXT_BRUSH) &&
            binding.action.category().let { it == app.inkloom.settings.ShortcutCategory.TOOLS || it == app.inkloom.settings.ShortcutCategory.BRUSH_GROUPS }
    }
    var shortcutBindings: List<ShortcutBinding> = DefaultShortcutResolver.defaultBindings
    var shortcutAxisBindings: List<AxisShortcutBinding> = emptyList()
    var shortcutButtonBindings: List<ButtonShortcutBinding> = emptyList()
    private val shortcutAxisAccumulator = ShortcutAxisAccumulator()
    private val heldMotionButtons = mutableMapOf<Pair<String?, Int>, ButtonShortcutBinding>()
    private val deferredStylusButtonReleases = mutableListOf<StylusButtonTransition>()
    /** A temporary eraser release is owned by the committed frame, not by ACTION_UP. */
    private var deferredEraserReleaseStrokeId: String? = null

    private val backgroundDestination = android.graphics.Rect()
    private val lassoPath = Path()

    init {
        setBackgroundColor(Color.TRANSPARENT)
        isFocusable = true
        isFocusableInTouchMode = true
        filterTouchesWhenObscured = false
        setOnDragListener { _, drag ->
            val payload = drag.localState as? CanvasColorDrop ?: return@setOnDragListener false
            when (drag.action) {
                DragEvent.ACTION_DRAG_STARTED -> true
                DragEvent.ACTION_DROP -> {
                    inkColor = payload.color
                    beginFillGesture(
                        drag.x / width.coerceAtLeast(1).toFloat(),
                        drag.y / height.coerceAtLeast(1).toFloat(),
                        drag.x,
                    )
                    commitFillGesture()
                    onColorDropCommitted(payload.color)
                    true
                }
                else -> true
            }
        }
    }

    fun setContinueFilling(enabled: Boolean, color: Int = inkColor) {
        continueFillingColor = color.takeIf { enabled }
        if (!enabled) cancelFillGesture()
    }

    /** Partially obscured events are still valid canvas input. Android's window manager remains
     * responsible for blocking unsafe pass-through under a fully covering untrusted overlay. */
    override fun onFilterTouchEventForSecurity(event: MotionEvent): Boolean = true

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            // Floating palettes and other multi-window applications can take window focus while
            // Android continues to deliver stylus input. Do not discard that valid stroke stream.
            stopContinuousPlot()
            laserTrail.clear()
            abandonGuideGestures()
            ctrlModifierHeld = false
            altModifierHeld = false
            shiftModifierHeld = false
            singleFingerDoubleTapUndoGesture.cancel()
            twoFingerTapUndoGesture.cancel()
            threeFingerTapRedoGesture.cancel()
            fingerGestures.cancel()
            endEyedropperContact()
            twoPointerRotationGesture.reset()
            shortcutAxisAccumulator.clear()
            heldMotionButtons.values.forEach { binding ->
                ToolboxMotionResolver.buttonActivation(binding, ShortcutPhase.RELEASE)?.let(onShortcutAction)
            }
            heldMotionButtons.clear()
            if (brushSizeDragActive) finishBrushSizeDrag(cancelled = true)
        }
    }

    /** Takes a key for what lies over the canvas (the canvas size frame) before anything else gets it. */
    internal var overlayKeys: ((Int) -> Boolean)? = null

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (overlayKeys?.invoke(keyCode) == true) return true
        if (selectionCanvasTransform != null) {
            val step=if(event.isShiftPressed || heldModifiers().shift) 10f else 1f
            when(keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { nudgeSelection(-step,0f); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { nudgeSelection(step,0f); return true }
                KeyEvent.KEYCODE_DPAD_UP -> { nudgeSelection(0f,-step); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { nudgeSelection(0f,step); return true }
                KeyEvent.KEYCODE_ENTER -> { finishSelectionTransform(true); return true }
                KeyEvent.KEYCODE_ESCAPE -> { finishSelectionTransform(false); return true }
                KeyEvent.KEYCODE_BACK -> { finishSelectionTransform(false); backKeyConsumed = true; return true }
                KeyEvent.KEYCODE_GRAVE -> { selectionCanvasTransform?.frameKeyHeld = true; return true }
            }
        }
        if (gradientDraftOpen) when (keyCode) {
            KeyEvent.KEYCODE_ENTER -> return finishGradientDraft(apply = true)
            KeyEvent.KEYCODE_ESCAPE -> return finishGradientDraft(apply = false)
            KeyEvent.KEYCODE_BACK -> { backKeyConsumed = true; return finishGradientDraft(apply = false) }
        }
        if (keyCode == KeyEvent.KEYCODE_ENTER && finishFigureDraft()) return true
        if (keyCode == KeyEvent.KEYCODE_BACK && onBackKey()) {
            backKeyConsumed = true
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) shiftModifierHeld = true
        if (updateModifierState(keyCode, pressed = true)) {
            onKeyInputDiagnostic(event.toDiagnostic(ShortcutPhase.PRESS, null))
            return true
        }
        val binding = DefaultShortcutResolver.resolveBinding(
            ShortcutChord(
                keyCode = keyCode,
                ctrl = event.isCtrlPressed || heldModifiers().ctrl,
                alt = event.isAltPressed || heldModifiers().alt,
                shift = event.isShiftPressed || heldModifiers().shift,
                scanCode = event.scanCode,
            ),
            shortcutBindings,
            event.device?.descriptor,
        )
        onKeyInputDiagnostic(event.toDiagnostic(ShortcutPhase.PRESS, binding?.action))
        binding ?: return viewToolKey(keyCode, event) || super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0 && ActiveCanvasPreferences.value.tool.temporarySwitch && isToolKey(binding)) onToolKeyPressed()
        if (event.repeatCount == 0 || DefaultShortcutResolver.isRepeatable(binding.action)) onShortcutAction(ShortcutActivation(binding.action, ShortcutPhase.PRESS, binding.trigger, binding.command))
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_GRAVE) selectionCanvasTransform?.let { it.frameKeyHeld = false; return true }
        if (keyCode == KeyEvent.KEYCODE_BACK && backKeyConsumed) {
            backKeyConsumed = false
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) shiftModifierHeld = false
        if (updateModifierState(keyCode, pressed = false)) {
            onKeyInputDiagnostic(event.toDiagnostic(ShortcutPhase.RELEASE, null))
            return true
        }
        val binding = DefaultShortcutResolver.resolveBinding(
            ShortcutChord(
                keyCode = keyCode,
                ctrl = event.isCtrlPressed || heldModifiers().ctrl,
                alt = event.isAltPressed || heldModifiers().alt,
                shift = event.isShiftPressed || heldModifiers().shift,
                scanCode = event.scanCode,
            ),
            shortcutBindings,
            event.device?.descriptor,
        )
        onKeyInputDiagnostic(event.toDiagnostic(ShortcutPhase.RELEASE, binding?.action))
        binding ?: return super.onKeyUp(keyCode, event)
        if (binding.trigger == ShortcutTrigger.HOLD) onShortcutAction(ShortcutActivation(binding.action, ShortcutPhase.RELEASE, binding.trigger))
        // Held at least the set time: the tool was only borrowed (Switch tool temporarily).
        val tool = ActiveCanvasPreferences.value.tool
        if (tool.temporarySwitch && isToolKey(binding) && event.eventTime - event.downTime >= tool.temporaryMillis) onToolKeyHeld()
        return true
    }

    private fun KeyEvent.toDiagnostic(phase: ShortcutPhase, matchedAction: ShortcutAction?): KeyInputDiagnostic =
        KeyInputDiagnostic(
            phase = phase,
            keyCode = keyCode,
            scanCode = scanCode,
            metaState = metaState,
            deviceId = deviceId,
            deviceName = device?.name,
            deviceDescriptor = device?.descriptor,
            source = source,
            matchedAction = matchedAction,
        )

    /**
     * The on-canvas key's Space goes through the same shortcut bindings as the keyboard's, with
     * the other held modifiers, so Space, Shift+Space and Ctrl+Space keep their tools.
     */
    internal fun pressVirtualSpace(pressed: Boolean) {
        if (pressed) {
            val held = heldModifiers()
            val binding = DefaultShortcutResolver.resolveBinding(
                // 57 is Space's Linux scan code, for bindings matched by scan code.
                ShortcutChord(keyCode = KeyEvent.KEYCODE_SPACE, ctrl = held.ctrl, alt = held.alt, shift = held.shift, scanCode = 57),
                shortcutBindings, null,
            ) ?: return
            virtualKeyBinding = binding
            onShortcutAction(ShortcutActivation(binding.action, ShortcutPhase.PRESS, binding.trigger, binding.command))
        } else {
            val binding = virtualKeyBinding ?: return
            virtualKeyBinding = null
            if (binding.trigger == ShortcutTrigger.HOLD) onShortcutAction(ShortcutActivation(binding.action, ShortcutPhase.RELEASE, binding.trigger))
        }
    }

    internal fun heldModifiers(): CanvasModifiers =
        CanvasModifiers(shift = shiftModifierHeld, ctrl = ctrlModifierHeld, alt = altModifierHeld) +
            (virtualModifierKey?.modifiers ?: CanvasModifiers.NONE)

    private fun updateModifierState(keyCode: Int, pressed: Boolean): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> { ctrlModifierHeld = pressed; true }
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> { altModifierHeld = pressed; true }
        else -> false
    }

    /** Binds selection alpha to the document runtime before any page content is installed. */
    internal fun bindDocumentSelectionState(state: DocumentSelectionState) {
        if (documentSelectionState === state) return
        // A pending fill lands on the page it was made on, before another page is bound.
        finishPendingFill()
        finishGradientDraft(apply = true)
        if (layerMaskGesture != null) cancelActiveGestureForNavigation()
        flushPendingPublications()
        clearLiquifyReconstruction()
        finishSelectionColorFill(true)
        finishAutomaticSelection(false)
        clearLassoInput()
        finishSelectionFeather(apply = false)
        finishSelectionTransform(apply = false)
        val isolated = isolatedTestSelectionAlphaMask
        mixedElementOverrides.clear(); mixedElementExpected.clear()
        documentSelectionState = state
        if (isolated != null && state.isEmpty) state.replaceFrom(isolated.surface.snapshot())
        isolatedTestSelectionAlphaMask = null
        rebuildSelectionDerivedState()
    }

    private var colorSettings=app.inkloom.color.PageColorManagement()
    private var colorPreview:app.inkloom.color.IccPreviewCache?=null
    private var colorBackgroundPreview:app.inkloom.color.IccPreviewCache?=null
    private var colorBackdropPixels:PixelTileSurfaceSnapshot?=null
    /** View > Greyscale preview: the canvas shows greys; the drawing, its export and picked colours stay as they are. */
    var greyPreview: app.inkloom.color.GreyMode? = null
        set(value) { if (field != value) { closeGreyPreview(); field = value; invalidate() } }
    private var greyDrawing: app.inkloom.color.GreyPreviewCache? = null
    private var greyBackground: app.inkloom.color.GreyPreviewCache? = null
    private fun closeGreyPreview() {
        greyDrawing?.close(); greyDrawing = null
        greyBackground?.close(); greyBackground = null
    }
    /** The screen shows the drawing's colours converted: as a profile prints them, in greys, or both. */
    private val convertsColors: Boolean get() = colorPreview != null || greyPreview != null
    private fun backdropPixels(): PixelTileSurfaceSnapshot? = colorBackdropPixels ?: backgroundBitmap?.takeIf { convertsColors && !it.isRecycled }?.let {
        app.inkloom.engine.v5.android.PixelTileBitmapAdapter.import(it).snapshot() }.also { colorBackdropPixels = it }

    /** [drawing] with the colours the screen shows, over the page's background when [withBackdrop]. */
    private fun convertedDrawing(drawing: PixelTileSurfaceSnapshot, withBackdrop: Boolean): PixelTileSurfaceSnapshot {
        val backdrop = if (withBackdrop) backdropPixels()?.let { pixels ->
            val frame = backgroundFrame
            app.inkloom.color.IccBackdrop(pixels, frame?.left ?: 0f, frame?.top ?: 0f, frame?.right ?: 1f, frame?.bottom ?: 1f)
        } else null
        val proofed = colorPreview?.update(drawing, backdrop) ?: drawing
        val mode = greyPreview ?: return proofed
        val cache = greyDrawing ?: app.inkloom.color.GreyPreviewCache(mode, rasterTileRenderer::releaseSurface).also { greyDrawing = it }
        return cache.update(proofed, pagePaperColor.takeIf { withBackdrop }, backdrop.takeIf { colorPreview == null })
    }

    private fun convertedBackground(background: PixelTileSurfaceSnapshot): PixelTileSurfaceSnapshot {
        val proofed = colorBackgroundPreview?.update(background) ?: background
        val mode = greyPreview ?: return proofed
        return (greyBackground ?: app.inkloom.color.GreyPreviewCache(mode, rasterTileRenderer::releaseSurface).also { greyBackground = it }).update(proofed)
    }

    private val greyLayerPaint by lazy { Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }) } }
    /** Draws [content], which does not go through [convertedDrawing], in near enough the same greys. */
    private inline fun drawGreyed(canvas: Canvas, grey: Boolean, content: () -> Unit) {
        if (!grey) return content()
        val saved = canvas.saveLayer(null, greyLayerPaint)
        try { content() } finally { canvas.restoreToCount(saved) }
    }

    fun setColorManagement(settings:app.inkloom.color.PageColorManagement) {
        if(colorSettings==settings && (colorPreview!=null || (settings.assignedProfile==null && !settings.softProof)))return
        colorPreview?.close();colorPreview=null
        colorBackgroundPreview?.close();colorBackgroundPreview=null;colorBackdropPixels=null;colorSettings=settings
        if(settings.assignedProfile!=null || settings.softProof) {
            colorPreview=app.inkloom.color.IccPreviewCache(settings,rasterTileRenderer::releaseSurface)
            colorBackgroundPreview=app.inkloom.color.IccPreviewCache(settings,rasterTileRenderer::releaseSurface)
        }
        invalidate()
    }

    private var boundDocumentLayers: List<app.inkloom.document.InkLayer>? = null
    private var documentLayerTargets: Map<String, app.inkloom.document.LayerEditingTarget.Rejection?>? = null

    /** A selected folder/hidden/locked node remains selected, with no substitute paint target. */
    fun setDocumentLayers(layers: List<app.inkloom.document.InkLayer>) {
        if (boundDocumentLayers == layers) return
        finishPendingFill()
        boundDocumentLayers = layers
        referenceLayerIds = app.inkloom.document.LayerSwitches.selectionSources(layers)
        draftLayerIds = layers.filter { app.inkloom.document.LayerHierarchy.effectiveDraft(layers, it) }.mapTo(hashSetOf()) { it.id }
        invalidate()
        val targets = layers.associate { it.id to app.inkloom.document.LayerEditingTarget.rejection(layers, it.id) }
        // A folder's content rejection remains FOLDER even when its lock/visibility changes;
        // the selected mask still needs its ancestor permissions rechecked.
        documentLayerTargets = targets
        if (currentPaintTargetRejection(allowVector = true) != null) {
            if (activeTool != null) cancelActiveGestureForNavigation()
            cancelLayerMaskGesture()
            finishSelectionColorFill(false)
        }
        // A folder's transform carries on: it moves the layers inside.
        if (transformTargetRejection() != null) finishSelectionTransform(false)
    }

    private fun layerContentRejection(layerId: String = activeLayerId, allowVector: Boolean = false): app.inkloom.document.LayerEditingTarget.Rejection? {
        documentLayerTargets?.let { targets ->
            val rejection = if (targets.containsKey(layerId)) targets[layerId] else app.inkloom.document.LayerEditingTarget.Rejection.MISSING
            return rejection.takeUnless { allowVector && it == app.inkloom.document.LayerEditingTarget.Rejection.VECTOR }
        }
        return if (layerId in protectedLayerIds) app.inkloom.document.LayerEditingTarget.Rejection.LOCKED else null
    }

    private fun currentPaintTargetRejection(layerId: String = activeLayerId, allowVector: Boolean = false): app.inkloom.document.LayerEditingTarget.Rejection? =
        if (editingLayerMaskId == layerId) maskTargetRejection(layerId) else layerContentRejection(layerId, allowVector)

    private fun maskTargetRejection(layerId: String): app.inkloom.document.LayerEditingTarget.Rejection? =
        boundDocumentLayers?.let { app.inkloom.document.LayerEditingTarget.maskRejection(it, layerId) }
            ?: if (boundDocumentLayers == null) layerContentRejection(layerId) else null

    private fun rejectLayerContentEdit(layerId: String = activeLayerId, allowVector: Boolean = false): Boolean {
        val reason = currentPaintTargetRejection(layerId, allowVector) ?: return false
        return reportLayerEditRejection(reason)
    }

    internal fun reportLayerEditRejection(reason: app.inkloom.document.LayerEditingTarget.Rejection): Boolean {
        val chinese = feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE
        onPaintCapabilityRejected(when (reason) {
            app.inkloom.document.LayerEditingTarget.Rejection.MISSING -> if (chinese) "此图层已不存在，请选择图层" else "This layer no longer exists. Select a layer."
            app.inkloom.document.LayerEditingTarget.Rejection.FOLDER -> if (chinese) "请选择文件夹内的图层进行绘画" else "Select a layer inside the folder to paint."
            app.inkloom.document.LayerEditingTarget.Rejection.ADJUSTMENT -> if (chinese) "调整图层只能编辑参数或蒙版，请选择绘画图层" else "Edit the adjustment or its mask, or select a paint layer."
            app.inkloom.document.LayerEditingTarget.Rejection.BACKGROUND -> if (chinese) "纸张不能直接绘画，请选择绘画图层" else "Select a paint layer instead of the paper."
            app.inkloom.document.LayerEditingTarget.Rejection.LOCKED -> if (chinese) "请先解锁此图层或所属文件夹" else "Unlock this layer or its parent folder first."
            app.inkloom.document.LayerEditingTarget.Rejection.HIDDEN -> if (chinese) "请先显示此图层及所属文件夹" else "Show this layer and its parent folder first."
            app.inkloom.document.LayerEditingTarget.Rejection.GENERATED -> if (chinese) "填充、渐变和网点图层请编辑其设置或蒙版；栅格化后可直接绘画" else "Edit this layer's settings or mask, or rasterize it to paint on it."
            app.inkloom.document.LayerEditingTarget.Rejection.FIGURE -> if (chinese) "3D 图层请编辑人偶姿势；栅格化后可直接绘画" else "Pose this 3D layer's figure, or rasterize it to paint on it."
            app.inkloom.document.LayerEditingTarget.Rejection.VECTOR -> if (chinese) "矢量图层只能用画笔和橡皮擦编辑线条；栅格化后可使用此工具" else "Vector layers take the pen and eraser. Rasterize the layer to use this tool."
        })
        return true
    }

    fun selectLayerContent(layerId: String) {
        stopLayerMaskEditing()
        activeLayerId = layerId
        invalidate()
    }

    private fun stopLayerMaskEditing() {
        cancelLayerMaskGesture()
        editingLayerMaskId = null
        editingLayerMaskSurface = null
    }

    fun setProtectedLayerIds(value: Set<String>) {
        if (activeLayerId in value) clearLiquifyReconstruction()
        if (activeLayerId in value && selectionCanvasTransform != null) {
            finishSelectionTransform(apply = false)
            onPaintCapabilityRejected("The transform was cancelled because the active layer is locked")
        }
        protectedLayerIds.clear()
        protectedLayerIds.addAll(value)
    }

    var pageHasImportedBackground: Boolean = false
    private var backgroundFrame: RectF? = null
    fun setPageBackground(bitmap: Bitmap?, frame: RectF? = null) {
        if (backgroundBitmap === bitmap && backgroundFrame == frame) return
        backgroundFrame = frame?.let(::RectF)
        backgroundBitmap = bitmap
        colorBackdropPixels=null
        invalidate()
    }

    private var retainedElements: List<PageElement> = emptyList()
    private var referenceElementOverrides: Map<String, LayerElementBitmaps> = emptyMap()
    var renderTextFreeReferenceLayer: ((String, List<PageElement>) -> LayerElementBitmaps)? = null

    private fun retainedLayerContent(layerId: String): LayerElementBitmaps? =
        referenceElementOverrides[layerId] ?: if (mixedElementOverrides.containsKey(layerId)) mixedElementOverrides[layerId] else layerElementBitmaps[layerId]

    fun setLayerElementBitmaps(value: Map<String, LayerElementBitmaps>, elements: List<PageElement>? = null) {
        finishPendingFill()
        if (elements != null) retainedElements = elements
        if(elements != null) mixedElementExpected.toMap().forEach { (layer,edit) ->
            if(elements.filter { it.id in edit.sourceIds } == edit.replacement) {
                mixedElementOverrides.remove(layer); mixedElementExpected.remove(layer)
            }
        }
        if (layerElementBitmaps != value) {
            layerElementBitmaps = value
            resetStrokeTiles()
        }
    }

    private val rasterLayerTileSurfaces = mutableMapOf<String, PixelTileSurface>()
    private val rasterTileRenderer = PixelTileCanvasRenderer()
    private var rasterLayerProjectionCache: PixelGroupProjectionCache? = null
    private var rasterLayerProjectionGeometry: RasterProjectionGeometry? = null
    private var retainedContentProjectionCache: LayerContentProjectionCache? = null
    private var retainedContentProjectionGeometry: RasterProjectionGeometry? = null
    @VisibleForTesting internal val retainedBitmapConversionCount: Int get() = retainedContentProjectionCache?.bitmapConversionCount ?: 0
    @VisibleForTesting internal var v5RasterProjectionDrawCount: Int = 0
    @VisibleForTesting internal var lastRasterProjectionRecomposedTileCount: Int = 0

    fun setRasterLayerSurfaces(value: Map<String, PixelTileSurface>) {
        // The layers it would land in are being replaced.
        finishPendingFill()
        val changedLayerIds = (rasterLayerTileSurfaces.keys + value.keys).filterTo(mutableSetOf()) { layerId ->
            rasterLayerTileSurfaces[layerId] !== value[layerId]
        }
        if (changedLayerIds.isEmpty()) return
        if (activeLayerId in changedLayerIds) { clearLiquifyReconstruction(); finishSelectionTransform(apply = false) }
        changedLayerIds.forEach { layerId ->
            rasterLayerTileSurfaces[layerId]?.let { previous ->
                if (previous !== value[layerId]) rasterTileRenderer.releaseSurface(previous.surfaceId)
            }
        }
        // Every layer of a many-layer page replaced is another page or file: its projection starts
        // over, away from the screen, instead of being redone here tile by tile.
        if (value.size > 1 && rasterLayerTileSurfaces.size > 1 && value.values.none { it in rasterLayerTileSurfaces.values }) releaseRasterLayerProjection()
        rasterLayerTileSurfaces.clear()
        rasterLayerTileSurfaces.putAll(value)
        // The layer being painted stays in memory; other layers' tiles may wait on disk.
        app.inkloom.engine.v5.surface.TileResidency.protect(value[activeLayerId])
        if (value.isEmpty()) releaseRasterLayerProjection()
        resetStrokeTiles()
    }

    internal fun rasterTileSurfaceFor(layerId: String): PixelTileSurface? = rasterLayerTileSurfaces[layerId]

    /** How many pixel tiles [layerId] holds, or null when its pixels are not loaded. */
    fun rasterTileCount(layerId: String): Int? = rasterLayerTileSurfaces[layerId]?.tileCount

    /** One gesture-scoped sparse preview; it is presentation only and never document truth. */
    private fun liveRasterPreviewSnapshot(layerId: String): app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot? {
        if (layerId != activeLayerId) return null
        return runCatching {
            v5StrokeController.activeCompositeSnapshot(layerId)
                ?: v5StrokeController.landedSnapshot(layerId)?.takeIf { landed ->
                    // A fill/transform can commit before the pen-up frame is presented.
                    // Keep the presentation barrier, but never cover newer document pixels
                    // with the older landed preview while waiting for that frame.
                    val current = rasterTileSurfaceFor(layerId)
                    landed.surfaceId == current?.surfaceId && landed.revision >= current.revision
                }
                ?: rasterTileBlendSession?.previewSnapshot()
                ?: cloneStamp.previewSnapshot
                ?: rasterTileLiquifySession?.previewSnapshot()
        }.getOrNull()
    }

    private fun activeV5PaintPresentation(layerId: String): ActiveStrokePresentation? =
        runCatching { v5StrokeController.activePresentation(layerId) }.getOrNull()
            // Erase on all layers: the other layers are shown live too.
            ?: if (layerId == activeLayerId) null else activeOtherLayers?.presentation(layerId)

    /** Toggles direct grayscale mask editing. The layer pixels remain untouched. */
    fun toggleLayerMaskEditing(layerId: String): Boolean {
        require(layerId.isNotBlank())
        if (hasActivePaintContact() || selectionLayerTransferPending || maskTargetRejection(layerId) != null) return false
        cancelLayerMaskGesture()
        if (editingLayerMaskId == layerId) {
            editingLayerMaskId = null
            editingLayerMaskSurface = null
            return false
        }
        val source = layerMaskSurfaces[layerId] ?: return false
        val editable = MaskTileSurface(
            source.logicalWidth,
            source.logicalHeight,
            source.tileSize,
            surfaceId = "layer-mask-edit:$layerId",
            initialDefaultAlpha = source.defaultAlpha,
        )
        if (source.tileCount > 0) editable.beginWrite("open layer mask editor").run {
            composeSurface(source, MaskComposeMode.REPLACE)
            commit().close()
        }
        activeLayerId = layerId
        editingLayerMaskId = layerId
        editingLayerMaskSurface = editable
        maskWorkingAssetPath = layerMasks[layerId]?.surface?.assetPath
        invalidate()
        return true
    }

    fun isEditingLayerMask(layerId: String): Boolean = editingLayerMaskId == layerId

    fun fillLayerMask(layerId: String, alpha: Int): Boolean {
        require(alpha in 0..255)
        if (hasActivePaintContact() || selectionLayerTransferPending) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请先抬笔并完成当前操作" else "Lift the pen and finish the current operation")
            return false
        }
        maskTargetRejection(layerId)?.let { reportLayerEditRejection(it); return false }
        if (editingLayerMaskId != layerId && !toggleLayerMaskEditing(layerId)) return false
        val source = layerMaskSurfaces[layerId] ?: return false
        val surface = MaskTileSurface(source.logicalWidth, source.logicalHeight, source.tileSize, initialDefaultAlpha = source.defaultAlpha)
        if (source.tileCount > 0) surface.beginWrite("open mask fill").run { composeSurface(source, MaskComposeMode.REPLACE); commit().close() }
        editingLayerMaskSurface = surface
        val record = surface.beginWrite(if (alpha == 0) "hide all layer mask" else "reveal all layer mask").run {
            fill(alpha)
            commit()
        }
        return recordLayerMaskEdit(layerId, surface, record)
    }

    private fun beginLayerMaskGesture(event: MotionEvent, pointerIndex: Int, x: Float, y: Float): Boolean {
        val layerId = editingLayerMaskId ?: return false
        if ((activeTool == EditorTool.EYEDROPPER || activeTool == EditorTool.LASER)) return false
        if (activeTool !in PAINT_TOOLS) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "蒙版编辑请使用画笔或橡皮；点击图层缩略图可返回内容编辑" else "Use a brush or eraser on the mask. Select the layer thumbnail to edit its contents.")
            activeTool = null
            return true
        }
        cancelLayerMaskGesture()
        val source = layerMaskSurfaces[layerId]
        if (source == null) {
            stopLayerMaskEditing()
            activeTool = null
            onPaintCapabilityRejected("UNSUPPORTED_WITH_EXPLICIT_REASON: MASK_SURFACE_REQUIRED")
            return true
        }
        // Commands and history can replace an attachment while this target stays selected.
        val surface = if (editingLayerMaskSurface != null &&
            (pendingMaskPublications > 0 || maskWorkingAssetPath == layerMasks[layerId]?.surface?.assetPath)) requireNotNull(editingLayerMaskSurface)
            else MaskTileSurface(source.logicalWidth, source.logicalHeight, source.tileSize,
                initialDefaultAlpha = source.defaultAlpha).also { editable ->
                if (source.tileCount > 0) editable.beginWrite("open mask stroke").run {
                    composeSurface(source, MaskComposeMode.REPLACE); commit().close()
                }
            }
        editingLayerMaskSurface = surface
        maskWorkingAssetPath = layerMasks[layerId]?.surface?.assetPath
        val coverage = PixelTileSurface(source.logicalWidth, source.logicalHeight, tileSize = source.tileSize)
        val capability = compiledBrushProgramV5?.let(BrushExecutionCapabilityResolver::resolve)
        if (capability is BrushExecutionCapabilityResolution.Unsupported) {
            onPaintCapabilityRejected("UNSUPPORTED_WITH_EXPLICIT_REASON: " + capability.reasons.joinToString(",") { it.name })
            activeTool = null
            return true
        }
        val configuration = v5PaintConfiguration(maskCoverageSurface = coverage)
        if (configuration == null) {
            onPaintCapabilityRejected("UNSUPPORTED_WITH_EXPLICIT_REASON: MASK_BRUSH_CONFIGURATION")
            activeTool = null
            return true
        }
        v5GestureStartNormalized = x to y
        activeCanvasSnapConstraint = CanvasGuides.constraintAt(canvasGuideState, x, y, pageModelWidth,
            pageModelHeight, width.toFloat(), height.toFloat(), GUIDE_SNAP_TOLERANCE_DP * resources.displayMetrics.density)
        val gesture = MaskBrushContact(layerId, surface, coverage,
            app.inkloom.engine.v5.selection.LayerMaskBrushCoverage(surface,
                activeTool == EditorTool.ERASER || compiledBrushProgramV5?.output == BrushOutputV5.ERASE))
        layerMaskGesture = gesture
        maskBrushContacts[coverage.surfaceId] = gesture
        val accepted = v5StrokeController.begin(coverage.surfaceId, coverage, configuration.paintOp,
            configuration.maximumRadius, configuration.runtimeId,
            v5DocumentSample(event, pointerIndex, x, y, null, coverage), configuration.smoothing,
            globalStrokeStabilization, globalMotionFiltering, brushMotionFiltering(), curved = !pixelArt,
            followsRest = !continuousPlotEnabled())
        if (!accepted) {
            maskBrushContacts.remove(coverage.surfaceId)
            layerMaskGesture = null
            activeTool = null
            onPaintCapabilityRejected("UNSUPPORTED_WITH_EXPLICIT_REASON: MASK_CONTACT_ALREADY_ACTIVE")
        }
        invalidate()
        return true
    }

    private fun appendLayerMaskGesture(event: MotionEvent, pointerIndex: Int, x: Float, y: Float) {
        val gesture = layerMaskGesture ?: return
        val samples = buildList {
            for (i in 0 until event.historySize) {
                val point = historicalCanvasPoint(event, pointerIndex, i)
                add(v5DocumentSample(event, pointerIndex, point.first / width.coerceAtLeast(1),
                    point.second / height.coerceAtLeast(1), i, gesture.coverage))
            }
            add(v5DocumentSample(event, pointerIndex, x, y, null, gesture.coverage))
        }
        if (!v5StrokeController.append(samples)) onPaintCapabilityRejected("UNSUPPORTED_WITH_EXPLICIT_REASON: MASK_INPUT_QUEUE_LIMIT")
    }

    private fun finishLayerMaskGesture(event: MotionEvent, pointerIndex: Int, x: Float, y: Float) {
        val gesture = layerMaskGesture ?: return
        if (gesture.layerId == SELECTION_PEN_TARGET) return finishSelectionPenGesture(gesture, event, pointerIndex, x, y)
        val surface = editingLayerMaskSurface ?: return cancelLayerMaskGesture()
        val layerId = editingLayerMaskId ?: return cancelLayerMaskGesture()
        val accepted = v5StrokeController.finish(v5DocumentSample(event, pointerIndex, x, y, null, gesture.coverage)) { published ->
            val record = try { gesture.projection.finish(published.snapshot, published.dirtyBounds) }
                finally { published.record.close() }
            val snapshot = surface.snapshot()
            gesture.finished = true
            maskBrushContacts.remove(gesture.coverage.surfaceId)
            completeStroke {
                try { recordLayerMaskEdit(layerId, surface, record, snapshot) }
                finally { pendingMaskPublications-- }
            }
        }
        if (accepted) pendingMaskPublications++
        else {
            // Nothing will publish this contact, so release what DOWN reserved for it.
            gesture.cancelled = true
            gesture.projection.cancel()
            maskBrushContacts.remove(gesture.coverage.surfaceId)
        }
        layerMaskGesture = null
    }

    /** The selection pen's and eraser's brush, made from their settings (see [SelectionPenBrush]). */
    var selectionPenProgram: CompiledBrushProgramV5? = null
    /** The selection when the selection pen's contact began, for its undo. */
    private var selectionPenBefore: MaskTileSurfaceSnapshot? = null

    /**
     * The selection pen and eraser paint the selection with their brush, as a layer mask brush
     * paints its mask: the pen adds the brush's coverage, the eraser (or Alt) takes it away.
     */
    private fun beginSelectionPenGesture(event: MotionEvent, pointerIndex: Int, x: Float, y: Float): Boolean {
        val program = selectionPenProgram ?: return false
        val state = documentSelectionState ?: return false
        cancelLayerMaskGesture()
        finishSelectionTransform(apply = true)
        val before = state.snapshot()
        val surface = MaskTileSurface(before.logicalWidth, before.logicalHeight, before.tileSize, initialDefaultAlpha = before.defaultAlpha)
        if (before.tileCount > 0) surface.beginWrite("open selection stroke").run { composeSurface(before, MaskComposeMode.REPLACE); commit().close() }
        val coverage = PixelTileSurface(before.logicalWidth, before.logicalHeight, tileSize = before.tileSize)
        val diameter = (selectionBrushSize / pageModelWidth.coerceAtLeast(1f) * coverage.logicalWidth)
            .coerceIn(.1f, app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)
        val paint = brushPaintOps.build(app.inkloom.engine.v5.tools.BrushPaintRequest(program, coverage, diameter, Color.WHITE, 1f, Color.WHITE,
            sampleTransforms = v5SampleTransforms(coverage))) ?: return false
        val mode = selectionModeOverride ?: selectionMode
        selectionModeOverride = null
        val gesture = MaskBrushContact(SELECTION_PEN_TARGET, surface, coverage,
            app.inkloom.engine.v5.selection.LayerMaskBrushCoverage(surface, hiding = mode == SelectionMode.SUBTRACT))
        layerMaskGesture = gesture
        maskBrushContacts[coverage.surfaceId] = gesture
        selectionPenBefore = before
        v5GestureStartNormalized = x to y
        val accepted = v5StrokeController.begin(coverage.surfaceId, coverage, paint.paintOp, paint.maximumRadius,
            "preset-v5:${paint.backend}:${program.identity.id}", v5DocumentSample(event, pointerIndex, x, y, null, coverage),
            program.strokeShaping.smoothing.coerceIn(0f, 1f), globalStrokeStabilization, globalMotionFiltering, brushMotionFiltering(), curved = !pixelArt,
            followsRest = program.stamp?.continuousPlot != true)
        if (!accepted) {
            maskBrushContacts.remove(coverage.surfaceId)
            layerMaskGesture = null
            selectionPenBefore = null
            return false
        }
        invalidate()
        return true
    }

    private fun finishSelectionPenGesture(gesture: MaskBrushContact, event: MotionEvent, pointerIndex: Int, x: Float, y: Float) {
        val before = selectionPenBefore
        val accepted = v5StrokeController.finish(v5DocumentSample(event, pointerIndex, x, y, null, gesture.coverage)) { published ->
            try { gesture.projection.finish(published.snapshot, published.dirtyBounds).close() }
            finally { published.record.close() }
            val snapshot = gesture.mask.snapshot()
            gesture.finished = true
            maskBrushContacts.remove(gesture.coverage.surfaceId)
            completeStroke {
                try { commitSelectionPen(snapshot, before) }
                finally { pendingMaskPublications-- }
            }
        }
        if (accepted) pendingMaskPublications++
        else {
            gesture.cancelled = true
            gesture.projection.cancel()
            maskBrushContacts.remove(gesture.coverage.surfaceId)
            before?.let { documentSelectionState?.replaceFrom(it) }
            rebuildSelectionDerivedState()
        }
        layerMaskGesture = null
        selectionPenBefore = null
    }

    /** One selection pen contact lands as one undoable selection edit. */
    private fun commitSelectionPen(after: MaskTileSurfaceSnapshot, before: MaskTileSurfaceSnapshot?) {
        val state = documentSelectionState ?: return
        state.replaceFrom(after)
        rebuildSelectionDerivedState()
        recordSelectionHistory(state, before)
    }

    private fun recordLayerMaskEdit(
        layerId: String,
        surface: MaskTileSurface,
        record: MaskTileTransactionRecord,
        committedSnapshot: MaskTileSurfaceSnapshot = surface.snapshot(),
    ): Boolean {
        if (record.changedTileCount == 0 && record.beforeDefaultAlpha == record.afterDefaultAlpha) {
            record.close()
            return false
        }
        val persistent = onLayerMaskStrokeCommitted?.invoke(layerId, committedSnapshot)
        if (onLayerMaskStrokeCommitted != null && persistent == null) {
            surface.apply(record, MaskTileSurface.HistoryDirection.UNDO)
            layerMaskSurfaces = layerMaskSurfaces + (layerId to surface.snapshot())
            record.close()
            return false
        }
        fun publishPreview(snapshot: MaskTileSurfaceSnapshot = surface.snapshot()) {
            if (editingLayerMaskId == layerId) {
                editingLayerMaskSurface = surface
                maskWorkingAssetPath = layerMasks[layerId]?.surface?.assetPath
            }
            layerMaskSurfaces = layerMaskSurfaces + (layerId to snapshot)
            if (persistent == null) onLayerMaskSurfaceCommitted(layerId, snapshot)
            invalidate()
        }
        publishPreview(committedSnapshot)
        recordExternalEdit(
            undo = { surface.apply(record, MaskTileSurface.HistoryDirection.UNDO); persistent?.undo?.invoke(); publishPreview() },
            redo = { surface.apply(record, MaskTileSurface.HistoryDirection.REDO); persistent?.redo?.invoke(); publishPreview() },
            dispose = { record.close(); persistent?.dispose?.invoke() }, step = HistoryStep.MASK,
        )
        return true
    }

    private fun cancelLayerMaskGesture() {
        val transaction = layerMaskGesture ?: return
        layerMaskGesture = null
        transaction.cancelled = true
        v5StrokeController.cancel()
        transaction.projection.cancel()
        maskBrushContacts.remove(transaction.coverage.surfaceId)
        if (transaction.layerId == SELECTION_PEN_TARGET) {
            // The selection goes back to where the contact found it.
            selectionPenBefore?.let { documentSelectionState?.replaceFrom(it) }
            selectionPenBefore = null
            rebuildSelectionDerivedState()
            return
        }
        val surface = editingLayerMaskSurface ?: return
        editingLayerMaskId?.let { layerId -> layerMaskSurfaces = layerMaskSurfaces + (layerId to surface.snapshot()) }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val window = if (canvas.isHardwareAccelerated) visibleWindow() else null
        if (window != null) rasterTileRenderer.beginFrame(window, viewportScale)
        try { synchronized(renderLock) { drawPageContent(canvas) } } finally { if (window != null) rasterTileRenderer.endFrame() }
        if (window != null && rasterTileRenderer.refinementPending) postInvalidateOnAnimation()
        if (paletteOverlayArgb != null) canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paletteOverlayPaint)
        assistPainter.draw(canvas, assistOverlay, width.toFloat(), height.toFloat(), resources.displayMetrics.density / viewportScale.coerceAtLeast(.01f))
        drawPixelGrid(canvas)
        drawPixelGuideGrid(canvas)
        comicGuidePainter.draw(canvas, comicGuides, width.toFloat(), height.toFloat(),
            resources.displayMetrics.density / viewportScale.coerceAtLeast(.01f))
        cameraFramePainter.draw(canvas, cameraFrame, width.toFloat(), height.toFloat(), resources.displayMetrics.density / viewportScale.coerceAtLeast(.01f))
        // Keep the last consumed request observable across extra diagnostic/test draws. A draw
        // with no pending damage must not erase evidence of the bounded frame that HWUI may have
        // already submitted between input dispatch and inspection.
        v5FrameInvalidationScheduler.takeForFrame()?.let { lastV5FrameInvalidation = it }
        rasterTileSurfaceFor(activeLayerId)?.let { surface ->
            val transactionId = v5StrokeController.awaitingPresentationTransactionId()
            if (transactionId != null) {
                val released = v5PresentationBarrier.onPresented(surface.revision, longArrayOf(transactionId))
                if (released.isNotEmpty()) {
                    v5StrokeController.onDocumentGenerationPresented(activeLayerId, surface.revision)
                    deferredEraserReleaseStrokeId?.let { strokeId ->
                        deferredEraserReleaseStrokeId = null
                        flushDeferredStylusButtonReleases(strokeId)
                    }
                }
            }
        }
        pendingStableFrameStrokeId?.let { strokeId ->
            pendingStableFrameStrokeId = null
            lastCommittedFrameDrawn = true
            val stable = rasterTileSurfaceFor(activeLayerId)?.snapshot()
            StrokeTrace.markOnce(strokeId, StrokeTrace.STAGE_RENDERER_DRAW, tileCount = stable?.tileCount, generation = stable?.revision)
            StrokeTrace.markOnce(strokeId, StrokeTrace.STAGE_STABLE_FRAME, tileCount = stable?.tileCount, generation = stable?.revision)
        }
        pendingMaterialBarrierSequence = null
        if (showStrokeTraceOverlay && BuildConfig.PAINTING_DIAGNOSTICS) drawStrokeTraceOverlay(canvas)
    }

    private fun drawStrokeTraceOverlay(canvas: Canvas) {
        val active = v5StrokeController.isActive
        val stablePresented = lastCommittedFrameDrawn
        val stable = rasterTileSurfaceFor(activeLayerId)?.snapshot()
        val tx = stable?.tileCount ?: 0
        val gen = stable?.revision ?: 0L
        val sid = currentStrokeId.take(8)
        val line = "ACT=${if (active) "1" else "0"}  STABLE=${if (stablePresented) "1" else "0"}  TX=$tx  GEN=$gen  SID=$sid"
        val baseline = 38f
        val widthPx = strokeTraceOverlayPaint.measureText(line) + 24f
        strokeTraceOverlayBackground.setShadowLayer(6f, 0f, 0f, Color.BLACK)
        canvas.drawRoundRect(8f, 8f, 8f + widthPx, baseline + 10f, 10f, 10f, strokeTraceOverlayBackground)
        strokeTraceOverlayBackground.clearShadowLayer()
        canvas.drawText(line, 20f, baseline, strokeTraceOverlayPaint)
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        val pointerIndex = event.stylusPointerIndex()
        if (pointerIndex < 0) return super.onHoverEvent(event)
        canvasPoint(event, pointerIndex).let { (x, y) -> informationX = x; informationY = y }
        windowPoint(event.rawX, event.rawY).let { (x, y) -> pointerWindowX = x; pointerWindowY = y }
        informationPointerShown = event.actionMasked != MotionEvent.ACTION_HOVER_EXIT
        if (layerPickMode) {
            val next = if (event.actionMasked == MotionEvent.ACTION_HOVER_EXIT) null
                else layerCandidatesAt(event.getX(pointerIndex) / width.coerceAtLeast(1), event.getY(pointerIndex) / height.coerceAtLeast(1)).firstOrNull()
            if (next != layerPickPreviewId) { layerPickPreviewId = next; onLayerPickPreview(next) }
            return true
        }
        val toolType = event.getToolType(pointerIndex)
        val stylus = toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER
        if (stylus) dispatchOrDeferStylusButtonTransitions(updateStylusButtonState(event.buttonState))
        val cursorTool = resolveTool(event, toolType)
        val drawableTool = ToolCursorGlyph.code(cursorTool) != 0 || cursorTool in BRUSH_CURSOR_TOOLS
        hoverToolCode = ToolCursorGlyph.code(cursorTool)
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                if (!stylus || !drawableTool) {
                    if (hoverCursorVisible) { hoverCursorVisible = false; invalidateInternalHoverCursor() }
                    return stylus
                }
                val point = canvasPoint(event, pointerIndex)
                updateShiftLinePreview(event, toolType, point)
                updateHoverCursorPacket(
                    x = point.first,
                    y = point.second,
                    pressure = 1f,
                    tilt = event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex),
                    orientationRadians = event.getOrientation(pointerIndex),
                    usesEraser = cursorTool == EditorTool.ERASER,
                    resetDirection = event.actionMasked == MotionEvent.ACTION_HOVER_ENTER || !hoverCursorVisible,
                )
                invalidateInternalHoverCursor()
                return true
            }
            MotionEvent.ACTION_HOVER_EXIT, MotionEvent.ACTION_CANCEL -> {
                if (shiftLinePreviewEnd != null) { shiftLinePreviewEnd = null; postInvalidateOnAnimation() }
                if (hoverCursorVisible) { hoverCursorVisible = false; invalidateInternalHoverCursor() }
                return stylus
            }
        }
        return super.onHoverEvent(event)
    }

    override fun onResolvePointerIcon(event: MotionEvent, pointerIndex: Int): PointerIcon? {
        val index = pointerIndex.coerceIn(0, event.pointerCount - 1)
        return if (event.getToolType(index) in STYLUS_TOOL_TYPES) {
            PointerIcon.getSystemIcon(context, PointerIcon.TYPE_NULL)
        } else {
            super.onResolvePointerIcon(event, pointerIndex)
        }
    }

    private fun drawPageContent(canvas: Canvas, includeInteractionOverlays: Boolean = true, referencedLayerIds: Set<String>? = null, includePageBackground: Boolean = true, applyColorManagement: Boolean = includeInteractionOverlays) {
        if (includePageBackground) {
            backgroundBitmap?.let { bitmap ->
                val destination = backgroundFrame?.let { RectF(it.left * width, it.top * height, it.right * width, it.bottom * height) }
                    ?: RectF(0f, 0f, width.toFloat(), height.toFloat())
                val canonical=if(applyColorManagement && convertsColors) backdropPixels() else null
                if(canonical!=null) rasterTileRenderer.draw(canvas, convertedBackground(canonical),destination)
                else canvas.drawBitmap(bitmap, null, destination, Paint(Paint.FILTER_BITMAP_FLAG))
            }
                ?: pagePaperColor?.let { color ->
                    val grey = greyPreview.takeIf { applyColorManagement }
                    paperFillPaint.color = grey?.let { app.inkloom.color.GreyScale(it).color(color) } ?: color
                    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paperFillPaint)
                    pagePaperPattern?.let { drawGreyed(canvas, grey != null) { drawPaperPattern(canvas, it) } }
                }
                // View > Transparent area: with the paper hidden, the canvas's transparent parts show the checkerboard.
                ?: transparentChecker?.takeIf { includeInteractionOverlays }?.let { (light, dark) -> drawTransparentChecker(canvas, light, dark) }
        }
        if (includeInteractionOverlays && !convertsColors) drawSnapGrid(canvas)
        drawingLightTable = includeInteractionOverlays && referencedLayerIds == null && lightTableImages.isNotEmpty()
        drawTransforms = if (includeInteractionOverlays && referencedLayerIds == null) displayTransforms() else emptyMap()
        drawingMotion = includeInteractionOverlays && referencedLayerIds == null
        drawMaskTransforms = if (drawingMotion) displayMaskTransforms() else emptyMap()
        drawV5LayerComposition(canvas, includeElements = true, layerFilter = referencedLayerIds, includeBackdrop = includePageBackground, applyColorManagement = applyColorManagement,
            onion = if (includeInteractionOverlays && referencedLayerIds == null) onionSkin else emptyMap())
        drawingLightTable = false
        drawTransforms = emptyMap()
        drawMaskTransforms = emptyMap()
        drawingMotion = false
        if (includeInteractionOverlays && referencedLayerIds == null && lightTableToolOn) drawLightTableTool(canvas)
        if (includeInteractionOverlays && referencedLayerIds == null) drawKeyframeTool(canvas)
        if (includeInteractionOverlays && convertsColors) drawSnapGrid(canvas)
        if (includeInteractionOverlays) drawLayerMaskOverlay(canvas)
        if (includeInteractionOverlays) selectionCanvasTransform?.let { draft ->
            val mapping = draft.pose.rasterMappingFrom(draft.original, transformOverlap)
            mixedSelectionDrafts.forEach { (layerId, mixed) ->
                val offset = selectionLayerOffsets[layerId] ?: (0f to 0f)
                val adjusted = (mapping as? SelectionAffineTransform)?.copy(
                    translateX = mapping.translateX + offset.first,
                    translateY = mapping.translateY + offset.second,
                ) ?: mapping
                drawGreyed(canvas, greyPreview != null) { mixed.draw(canvas, adjusted, width, height) }
            }
        }
        if (!includeInteractionOverlays) return
        marqueeTurn.draw(canvas, activeTool == EditorTool.SELECT || activeTool == EditorTool.CORRECT_LINE, width, height, if (activeTool == EditorTool.CORRECT_LINE) dustAreaPaint else liveSelectionOutlinePaint.apply { pathEffect = null; color = Color.BLACK; alpha = 255; strokeWidth = 1.5f / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE) }); if (zoomNavigation) viewToolGestures.draw(canvas, liveSelectionOutlinePaint); val selectionPreview = selectionPolygon()
        if (selectionPreview.isNotEmpty()) {
            val overlayScale = viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
            lassoPath.reset()
            lassoPath.moveTo(selectionPreview.first().x * width, selectionPreview.first().y * height)
            for (index in 1 until selectionPreview.size) lassoPath.lineTo(selectionPreview[index].x * width, selectionPreview[index].y * height)
            if (selectionShape != SelectionShape.FREEFORM) {
                lassoPath.close()
                if (selectionPreview.size >= 3) canvas.drawPath(lassoPath, liveSelectionFillPaint)
            }
            liveSelectionOutlinePaint.pathEffect = null
            liveSelectionOutlinePaint.color = Color.BLACK
            liveSelectionOutlinePaint.alpha = 255
            liveSelectionOutlinePaint.strokeWidth = 1.5f / overlayScale
            canvas.drawPath(lassoPath, liveSelectionOutlinePaint)
            liveSelectionOutlinePaint.color = Color.WHITE
            liveSelectionOutlinePaint.strokeWidth = .75f / overlayScale
            liveSelectionOutlinePaint.pathEffect = DashPathEffect(
                floatArrayOf(4f / overlayScale, 4f / overlayScale),
                selectionAntPhase() / overlayScale,
            )
            canvas.drawPath(lassoPath, liveSelectionOutlinePaint)
            liveSelectionOutlinePaint.pathEffect = null
            val originX = selectionPreview.first().x * width
            val originY = selectionPreview.first().y * height
            liveSelectionOriginPaint.color = Color.BLACK
            canvas.drawCircle(originX, originY, 3f / overlayScale, liveSelectionOriginPaint)
            liveSelectionOriginPaint.color = Color.WHITE
            canvas.drawCircle(originX, originY, 1.5f / overlayScale, liveSelectionOriginPaint)
            selectionAnimation.requestFrame()
        }
        drawSelectionProtection(canvas)
        drawCommittedSelectionBoundary(canvas)
        drawSelectionHandles(canvas)
        drawSymmetryGuides(canvas)
        drawShapePreview(canvas)
        if (tool == EditorTool.SHAPE && shapeFigure != null) rasterTileSurfaceFor(activeLayerId)?.let { surface ->
            figureDraftPainter.draw(canvas, figureTool, width.toFloat() / surface.logicalWidth, height.toFloat() / surface.logicalHeight,
                inkColor, resources.displayMetrics.density / rulerScale(), gestureBrushSize)
            figureFillPreview?.let { outline ->
                figureDraftPainter.drawFill(canvas, outline, width.toFloat() / surface.logicalWidth, height.toFloat() / surface.logicalHeight,
                    figureTool.options.fillColorOf(inkColor, secondaryInkColor), inkOpacity)
            }
        }
        drawAlignmentGuides(canvas)
        specialRulers.editing = editingSpecialRulers()
        specialRulers.draw(canvas, width.toFloat(), height.toFloat(), width / pageModelWidth.coerceAtLeast(1f), rulerScale())
        drawRulerGuide(canvas)
        rulerTool.draw(canvas, width.toFloat(), height.toFloat(), rulerScale(), applicableRulers, activeLayerId, tool == EditorTool.RULER, layerPerspective)
        if (tool != EditorTool.FRAME && frameObjectActive()) { frameTool.objectTool = true; frameTool.draw(canvas, width.toFloat(), height.toFloat(), rulerScale()) }
        if (tool == EditorTool.FRAME) { frameTool.objectTool = false; if (effectLineTool.active) effectLineTool.draw(canvas, rulerScale()) else if (balloonTool.active) balloonTool.draw(canvas, rulerScale()) else frameTool.draw(canvas, width.toFloat(), height.toFloat(), rulerScale()) }
        drawShapeHandles(canvas)
        if (tool == EditorTool.SMUDGE) cloneStamp.drawOverlay(canvas, width.toFloat(), height.toFloat(), viewportScale, cloneOverlayPaint)
        drawLaserTrail(canvas, SystemClock.uptimeMillis())
        drawFillPreview(canvas)
        vectorCorrection?.draw(canvas, width, height, 1.5f * resources.displayMetrics.density / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE))
        dustOutline?.let { drawDustOutline(canvas, it) } ?: dustArea?.let { area ->
            dustAreaPaint.strokeWidth = 1.5f * resources.displayMetrics.density / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
            SelectionFigureInput.dustBox(area[0], area[1], area[2], area[3], pageModelWidth, pageModelHeight).let { b -> canvas.drawRect(b[0] * width, b[1] * height, b[2] * width, b[3] * height, dustAreaPaint) }
        }
        objectArea.draw(canvas, this); if (tool == EditorTool.SELECT && selectionShape == SelectionShape.OBJECT) rasterTileSurfaceFor(activeLayerId)?.let { surface ->
            vectorLinePicker.draw(canvas, activeLayerId, vectorContent(), vectorFrame(surface), width, height,
                resources.displayMetrics.density / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE))
        }
        drawToneAreas(canvas)
        drawVectorPaths(canvas)
        drawGapMarks(canvas)
        drawGradientPreview(canvas)
        drawGradientHandles(canvas)
        drawBrushSizePreview(canvas)
        drawShiftLinePreview(canvas)
        automaticSelectionDraft?.let { draft ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY; textSize = 16f * resources.displayMetrics.density / viewportScale
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val label = if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "选区阈值" else "Selection threshold"
            canvas.drawText("$label ${(draft.threshold * 100).toInt()}%", width / 2f, 40f * resources.displayMetrics.density / viewportScale, paint)
        }
        if (imageCanvasTransform == null) drawStylusHoverCursor(canvas)
        imageCanvasTransform?.draw(canvas, width, height, viewportScale)
    }

    /** Purple overlay: the colored area is the portion hidden by the selected mask. */
    private fun drawLayerMaskOverlay(canvas: Canvas) {
        val layerId = editingLayerMaskId ?: layerMaskOverlayId ?: return
        val mask = layerMaskSurfaces[layerId]?.let { layerMasks[layerId]?.expressed(it) ?: it } ?: return
        val area = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val key = listOf(layerId, mask.surfaceId, mask.revision, width, height)
        if (key != layerMaskOverlayKey) {
            val bitmap = layerMaskOverlayBitmap?.takeIf { it.width == width && it.height == height }
                ?: Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ALPHA_8).also {
                    layerMaskOverlayBitmap?.recycle(); layerMaskOverlayBitmap = it
                }
            bitmap.eraseColor(Color.TRANSPARENT)
            MaskTileCanvasRenderer.draw(mask, Canvas(bitmap), area)
            layerMaskOverlayKey = key
        }
        val checkpoint = canvas.saveLayer(area, null)
        val maskAlpha = (ActiveCanvasPreferences.value.display.maskOpacity.coerceIn(0f, 1f) * 255).roundToInt()
        layerMaskOverlayPaint.color = (ActiveCanvasPreferences.value.maskColor.toInt() and 0x00FFFFFF) or (maskAlpha shl 24)
        canvas.drawRect(area, layerMaskOverlayPaint)
        layerMaskOverlayBitmap?.let { canvas.drawBitmap(it, 0f, 0f, layerMaskOverlayCutoutPaint) }
        canvas.restoreToCount(checkpoint)
    }

    private val selectionAnimation = SelectionAnimationScheduler(
        post = { postDelayed(it, SELECTION_ANTS_FRAME_MS) },
        remove = { removeCallbacks(it) },
        invalidate = { postInvalidateOnAnimation() },
    )

    private fun selectionAntPhase(): Float =
        ((SystemClock.uptimeMillis() / SELECTION_ANTS_FRAME_MS) % selectionAntPattern.width).toFloat()

    var selectionMaskVisibility: Float = .25f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }
    var quickMaskActive: Boolean = false
        set(value) { field = value; invalidate() }
    private val quickMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 42, 66) }
    private val protectionPattern by lazy {
        Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until 16) for (x in 0 until 16) setPixel(x, y,
                if ((x + y) % 8 < 2) Color.DKGRAY else Color.TRANSPARENT)
        }
    }
    private val protectionShader by lazy { BitmapShader(protectionPattern, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    private val protectionPaint by lazy { Paint().apply { shader = protectionShader } }
    private val protectionCutoutPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { blendMode = BlendMode.DST_OUT }
    private var protectionBitmap: Bitmap? = null
    private var protectionCacheKey: List<Any?>? = null
    private var softwareProtectionBitmap: Bitmap? = null
    private var softwareProtectionKey: List<Any?>? = null
    private fun drawSelectionProtection(canvas: Canvas) {
        // Quick mask keeps its tint at 42% at least, so the mode never looks off.
        if ((selectionMaskVisibility <= 0f && !quickMaskActive) || selectionCanvasTransform != null) return
        if (!hasSelection()) {
            if (quickMaskActive) {
                quickMaskPaint.alpha = (maxOf(selectionMaskVisibility, .42f) * 255).toInt()
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), quickMaskPaint)
            }
            return
        }
        val mask = selectionMaskForRasterTools() ?: return
        val area = RectF(0f, 0f, width.toFloat(), height.toFloat())
        // Cache only alpha. Pinch/rotation changes the lightweight shader matrix, never the mask raster.
        val key = listOf(selectionBoundaryMask, mask.revision, width, height)
        if (key != protectionCacheKey) {
            val bitmap = protectionBitmap?.takeIf { it.width == width && it.height == height }
                ?: Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ALPHA_8).also {
                    protectionBitmap?.recycle(); protectionBitmap = it
                }
            bitmap.eraseColor(Color.TRANSPARENT)
            MaskTileCanvasRenderer.draw(mask, Canvas(bitmap), area)
            protectionCacheKey = key
        }
        protectionPaint.alpha = (selectionMaskVisibility * 255).toInt()
        quickMaskPaint.alpha = ((if (quickMaskActive) maxOf(selectionMaskVisibility, .42f) else selectionMaskVisibility) * 255).toInt()
        protectionShader.setLocalMatrix(Matrix().apply {
            setScale(1f / viewportScale, 1f / viewportScale)
            if (canvas.isHardwareAccelerated) postTranslate(selectionAntPhase() / viewportScale, 0f)
        })
        if (!canvas.isHardwareAccelerated) {
            // Software destinations (snapshots and non-accelerated Views) reuse the composition,
            // while the GPU editor animates the shader against the cached alpha texture below.
            val softwareKey = key + listOf(viewportScale, selectionMaskVisibility)
            if (softwareKey != softwareProtectionKey) {
                val bitmap = softwareProtectionBitmap?.takeIf { it.width == width && it.height == height }
                    ?: Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
                        softwareProtectionBitmap?.recycle(); softwareProtectionBitmap = it
                    }
                bitmap.eraseColor(Color.TRANSPARENT)
                val target = Canvas(bitmap)
                target.drawRect(area, if (quickMaskActive) quickMaskPaint else protectionPaint)
                protectionBitmap?.let { target.drawBitmap(it, 0f, 0f, protectionCutoutPaint) }
                softwareProtectionKey = softwareKey
            }
            softwareProtectionBitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        } else {
            val checkpoint = canvas.saveLayer(area, null)
            canvas.drawRect(area, if (quickMaskActive) quickMaskPaint else protectionPaint)
            protectionBitmap?.let { canvas.drawBitmap(it, 0f, 0f, protectionCutoutPaint) }
            canvas.restoreToCount(checkpoint)
        }
    }

    private fun drawCommittedSelectionBoundary(canvas: Canvas) {
        if (!showSelectionBorder) return
        val boundary = selectionBoundaryMask ?: return
        val content = selectionBoundaryPageBounds ?: return
        val previewCheckpoint = canvas.save()
        selectionBoundaryPreviewMatrix?.let(canvas::concat)
        selectionBoundaryRect.set(0f, 0f, width.toFloat(), height.toFloat())
        val clip = android.graphics.RectF(
            content.left * width.toFloat() / boundary.width,
            content.top * height.toFloat() / boundary.height,
            content.right * width.toFloat() / boundary.width,
            content.bottom * height.toFloat() / boundary.height,
        )
        if (canvas.quickReject(clip, Canvas.EdgeType.AA)) {
            canvas.restoreToCount(previewCheckpoint)
            return
        }
        boundary.draw(canvas, selectionBoundaryRect, selectionBoundaryPaint)
        val checkpoint = canvas.saveLayer(clip, null)
        boundary.draw(canvas, selectionBoundaryRect, selectionMaskPaint)
        selectionAntMatrix.reset()
        selectionAntMatrix.setTranslate(selectionAntPhase(), 0f)
        selectionAntShader.setLocalMatrix(selectionAntMatrix)
        canvas.drawRect(clip, selectionAntPaint)
        canvas.restoreToCount(checkpoint)
        canvas.restoreToCount(previewCheckpoint)
        selectionAnimation.requestFrame()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        if (width != oldWidth || height != oldHeight) {
            releaseActiveStrokePreview()
            // The layer projection is in document pixels and is drawn into whatever size the view
            // has; it replaces itself when its own geometry changes. Dropping it here recomposited
            // the whole page each time the editor's layout settled, twice on opening a file.
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        setColorManagement(colorSettings)
    }

    override fun onDetachedFromWindow() {
        projectionWarmup?.cancelled?.set(true)
        projectionWarmup = null
        // A pen-lift fill still being worked out lands while the document is still bound.
        finishPendingFill()
        finishGradientDraft(apply = true)
        fingerGestures.cancel()
        endEyedropperContact()
        colorPreview?.close();colorPreview=null
        colorBackgroundPreview?.close();colorBackgroundPreview=null;colorBackdropPixels=null
        closeGreyPreview()
        clearLiquifyReconstruction()
        selectionAnimation.cancel()
        finishSelectionColorFill(true)
        finishAutomaticSelection(false)
        finishSelectionFeather(apply = false)
        finishSelectionTransform(apply = false)
        resetDrawAndHold()
        if (activeTool != null) cancelActiveGestureForNavigation()
        flushPendingPublications()
        releaseHeldStylusButtons()
        lastStylusButtonState = 0
        stopContinuousPlot()
        laserTrail.clear()
        releaseActiveStrokePreview()
        resetSelectionViewBinding(clearReselect = true, unbindDocument = true)
        editHistory.clear()
        historyCut = false
        notifyHistory()
        v5BrushTipMasks.clear()
        releaseRasterLayerProjection()
        retainedContentProjectionCache = null
        retainedContentProjectionGeometry = null
        rasterTileRenderer.close()
        protectionBitmap?.recycle(); protectionBitmap = null; protectionCacheKey = null
        softwareProtectionBitmap?.recycle(); softwareProtectionBitmap = null; softwareProtectionKey = null
        super.onDetachedFromWindow()
    }

    private fun resetStrokeTiles() = invalidateLayerComposition()

    private fun invalidateLayerComposition() {
        releaseRasterLayerProjection()
        invalidate()
    }

    /** The only document presentation path: immutable V5 raster tiles plus page elements. */
    private fun drawV5LayerComposition(
        canvas: Canvas,
        includeElements: Boolean = false,
        layerFilter: Set<String>? = null,
        includeBackdrop: Boolean = true,
        applyColorManagement: Boolean = true,
        onion: Map<String, app.inkloom.document.OnionSkinCel> = emptyMap(),
    ) {
        if (drawV5RasterLayerProjection(canvas, includeElements, layerFilter, includeBackdrop, applyColorManagement, onion)) return
        val order = if (onion.isEmpty()) layerOrder else displayLayerOrder.ifEmpty { layerOrder }
        // A reference filter hides layers but keeps the tree and every clipping base: a layer
        // clipped to an excluded base disappears instead of re-clipping to a lower layer.
        fun drawable(layerId: String) = layerFilter == null || layerId in layerFilter
        val elementLayerIds = if (includeElements) layerElementBitmaps.keys.toList() else emptyList()
        val rasterLayerIds = rasterLayerTileSurfaces.keys.toList()
        val availableLayerIds = elementLayerIds + rasterLayerIds
        val orderedLayerIds = (order.filter { it in availableLayerIds } + availableLayerIds.filterNot { it in order }).distinct()
        val compositionBounds = RectF(canvas.clipBounds)
        if (compositionBounds.isEmpty) return
        lateinit var drawNode: (LayerCompositingNode, LayerCompositingNode?) -> Unit
        lateinit var drawLeafContent: (String, LayerCompositingNode?) -> Unit
        // A keyframed layer is drawn where its keys put it at the current frame.
        fun drawLeaf(layerId: String, lowerNode: LayerCompositingNode?) {
            val moved = drawTransforms[layerId] ?: return drawLeafContent(layerId, lowerNode)
            val save = canvas.save()
            canvas.concat(moved)
            try { drawLeafContent(layerId, lowerNode) } finally { canvas.restoreToCount(save) }
        }
        drawLeafContent = leaf@{ layerId, lowerNode ->
            val opacity = ((onion[layerId]?.opacity ?: layerOpacities[layerId] ?: 1f) * (keyedPoses[layerId]?.opacity ?: 1f)).coerceIn(0f, 1f)
            if (opacity <= 0f) return@leaf
            val layerBlendMode = layerBlendModes[layerId] ?: LayerBlendMode.NORMAL
            val colorReplacement = onion[layerId]?.tint ?: layerColorReplacements[layerId]
            val clipped = layerId in clippedLayers
            val lowerLayerId = lowerNode?.layer?.id
            if (!clipped || lowerLayerId != null) {
                val hasEnabledMask = layerMasks[layerId]?.enabled == true && layerMaskSurfaces[layerId] != null
                if (opacity >= .999f && layerBlendMode == LayerBlendMode.NORMAL && !clipped && !hasEnabledMask && colorReplacement == null) {
                    // Normal paint layers are the dominant live path. Allocating a
                    // full-canvas saveLayer here made every front-buffer packet pay an offscreen
                    // composition cost even though direct drawing is pixel-identical.
                    drawV5RawLayerContent(canvas, layerId, includeElements)
                    return@leaf
                }
                val checkpoint = canvas.saveLayer(compositionBounds, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = (opacity * 255f).toInt().coerceIn(0, 255)
                    this.blendMode = layerBlendMode.toBlendMode()
                    colorFilter = colorReplacement?.toColorFilter()
                })
                drawV5RawLayerContent(canvas, layerId, includeElements)
                layerMasks[layerId]?.takeIf { it.enabled }?.let {
                    val sparse = layerMaskSurfaces[layerId]?.let(it::expressed) ?: return@let
                    val maskCheckpoint = canvas.saveLayer(compositionBounds, Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = android.graphics.BlendMode.DST_IN })
                    drawMaskTransforms[layerId]?.let(canvas::concat)
                    MaskTileCanvasRenderer.draw(sparse, canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()))
                    canvas.restoreToCount(maskCheckpoint)
                }
                if (clipped && lowerLayerId != null) {
                    val maskCheckpoint = canvas.saveLayer(compositionBounds, Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = android.graphics.BlendMode.DST_IN })
                    drawNode(requireNotNull(lowerNode), null)
                    canvas.restoreToCount(maskCheckpoint)
                }
                canvas.restoreToCount(checkpoint)
            }
        }
        fun drawMask(layerId: String) {
            layerMasks[layerId]?.takeIf { it.enabled }?.let {
                val sparse = layerMaskSurfaces[layerId]?.let(it::expressed) ?: return@let
                val save = canvas.saveLayer(compositionBounds, Paint().apply { blendMode = android.graphics.BlendMode.DST_IN })
                drawMaskTransforms[layerId]?.let(canvas::concat)
                MaskTileCanvasRenderer.draw(sparse, canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()))
                canvas.restoreToCount(save)
            }
        }
        fun drawSiblings(nodes: List<LayerCompositingNode>) {
            var previous: LayerCompositingNode? = null
            nodes.forEach { node ->
                drawNode(node, previous)
                if (node.layer.id !in clippedLayers) previous = node
            }
        }
        drawNode = draw@{ node, lower ->
            val layer = node.layer
            drawLightTableBelow(canvas, layer.id)
            if (!layer.visible && layer.id !in onion) return@draw
            if (layer.role != app.inkloom.document.LayerRole.FOLDER) {
                if (layer.id in availableLayerIds && drawable(layer.id)) drawLeaf(layer.id, lower)
            } else {
                val save = canvas.saveLayer(compositionBounds, Paint().apply {
                    alpha = ((layerOpacities[layer.id] ?: layer.opacity) * (keyedPoses[layer.id]?.opacity ?: 1f)).coerceIn(0f, 1f).let { (it * 255f).toInt() }
                    blendMode = (layerBlendModes[layer.id] ?: layer.blendMode).toBlendMode()
                })
                drawSiblings(node.children)
                drawMask(layer.id)
                if (layer.id in clippedLayers) {
                    val clip = canvas.saveLayer(compositionBounds, Paint().apply { blendMode = android.graphics.BlendMode.DST_IN })
                    if (lower != null) drawNode(lower, null)
                    canvas.restoreToCount(clip)
                }
                canvas.restoreToCount(save)
            }
        }
        val documentLayers = boundDocumentLayers
        if (documentLayers != null) drawSiblings(LayerCompositingTree.roots(documentLayers))
        else {
            var previous: LayerCompositingNode? = null
            orderedLayerIds.forEach { id ->
                drawLightTableBelow(canvas, id)
                if (drawable(id)) drawLeaf(id, previous)
                if (id !in clippedLayers) previous = LayerCompositingNode(app.inkloom.document.InkLayer(id = id, name = id))
            }
        }
    }

    /** Production V5 path for paint documents whose visible content is entirely sparse raster
     * layers. Layer opacity, blend modes, and clipping are resolved once per dirty tile; HWUI then
     * draws the immutable projection without allocating a full-canvas saveLayer. */
    private fun drawV5RasterLayerProjection(
        canvas: Canvas,
        includeElements: Boolean,
        layerFilter: Set<String>?,
        includeBackdrop: Boolean,
        applyColorManagement: Boolean,
        onion: Map<String, app.inkloom.document.OnionSkinCel> = emptyMap(),
    ): Boolean {
        val converts=applyColorManagement && convertsColors
        val order = if (onion.isEmpty()) layerOrder else displayLayerOrder.ifEmpty { layerOrder }
        if (!includeElements) return false
        // Reference sampling must use the same adjustment/group/mask math as the canvas.
        // The filter controls node visibility, never the tree or clipping-base identity.
        val reference = layerFilter != null
        val through = boundDocumentLayers?.any { it.role == app.inkloom.document.LayerRole.FOLDER && it.passThrough } == true
        val hasAdjustments = boundDocumentLayers?.any {
            it.role == app.inkloom.document.LayerRole.ADJUSTMENT && it.visible && it.adjustment != null
        } == true
        val hasElements = layerElementBitmaps.isNotEmpty() || mixedElementOverrides.values.any { it != null }
        // Layer property effects are pixel work, like the compositor-only blend modes.
        val hasEffects = boundDocumentLayers?.any(app.inkloom.document.InkLayer::hasPropertyEffects) == true
        val customBlend = layerBlendModes.values.any { it.requiresPixelCompositor } || hasEffects
        if (hasElements && !through && !hasAdjustments && !customBlend && !converts && !reference) return false
        // A light table shows at its cel's place in the stack, and keyframed layers where their keys put them,
        // which the canvas path draws layer by layer.
        if ((drawingLightTable || drawTransforms.isNotEmpty() || drawMaskTransforms.isNotEmpty()) && !through && !hasAdjustments && !customBlend && !converts && !reference) return false
        if (rasterLayerTileSurfaces.isEmpty() && (!hasElements || (!through && !hasAdjustments && !customBlend && !converts && !reference))) return false
        if (layerMasks.any { (layerId, mask) ->
                layerId in rasterLayerTileSurfaces && mask.enabled && layerMaskSurfaces[layerId] == null
            }) return false

        val contentIds = rasterLayerTileSurfaces.keys + if (through || hasAdjustments || customBlend || converts || reference)
            (layerElementBitmaps.keys + mixedElementOverrides.keys) else emptySet()
        val orderedIds = (order.filter(contentIds::contains) + contentIds.filterNot(order::contains)).distinct()
        if (orderedIds.isEmpty()) return false
        val directSourceOverStack = !reference && !converts && !hasElements && !hasAdjustments && !hasEffects && onion.isEmpty() && boundDocumentLayers?.none { it.role == app.inkloom.document.LayerRole.FOLDER } != false && orderedIds.all { layerId ->
            (layerOpacities[layerId] ?: 1f) >= .999f &&
                (layerBlendModes[layerId] ?: LayerBlendMode.NORMAL) == LayerBlendMode.NORMAL &&
                layerColorReplacements[layerId] == null &&
                layerMasks[layerId]?.enabled != true && layerId !in clippedLayers
        } && layersFitOneByOne(orderedIds)
        if (directSourceOverStack) {
            // Skia/HWUI already composites normal premultiplied layers. Sending this common case
            // through PixelLayerProjectionCache needlessly copies every changed tile and replaces
            // its RenderNode generation while a pen is moving, which is both slower and the source
            // of the visible "old ink refreshed" sensation. Immutable layer tiles can be retained
            // and drawn directly; non-Normal/masked/clipped stacks still use the projection below.
            releaseRasterLayerProjection()
            val destination = RectF(0f, 0f, width.toFloat(), height.toFloat())
            orderedIds.forEach { layerId ->
                drawRasterLayerPresentation(canvas, layerId, rasterLayerTileSurfaces.getValue(layerId), destination)
            }
            lastRasterProjectionRecomposedTileCount = 0
            v5RasterProjectionDrawCount++
            return true
        }
        val firstSurface = orderedIds.firstNotNullOfOrNull { rasterLayerTileSurfaces[it]?.snapshot() }
            ?: orderedIds.firstNotNullOfOrNull { retainedLayerContent(it)?.baseSurface ?: retainedLayerContent(it)?.additionsSurface }
        val geometry = RasterProjectionGeometry(
            firstSurface?.logicalWidth ?: width,
            firstSurface?.logicalHeight ?: height,
            firstSurface?.tileSize ?: PixelTileSurface.DEFAULT_TILE_SIZE,
            firstSurface?.pixelFormat ?: app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_SRGB_8888,
        )
        if (orderedIds.any { layerId ->
                val surface = rasterLayerTileSurfaces[layerId] ?: return@any false
                surface.logicalWidth != geometry.width || surface.logicalHeight != geometry.height ||
                    surface.tileSize != geometry.tileSize || surface.pixelFormat != geometry.pixelFormat
            }) return false

        var cache = if (reference) null else rasterLayerProjectionCache
        if (cache == null || rasterLayerProjectionGeometry != geometry) {
            if (!reference) releaseRasterLayerProjection()
            cache = PixelGroupProjectionCache(
                width = geometry.width,
                height = geometry.height,
                tileSize = geometry.tileSize,
                format = geometry.pixelFormat,
                surfaceId = "${if (reference) "reference" else "live"}-raster-projection-${System.identityHashCode(this)}",
            )
            if (!reference) {
                rasterLayerProjectionCache = cache
                rasterLayerProjectionGeometry = geometry
            }
        }
        val contentCache = if (hasElements && reference) {
            LayerContentProjectionCache(geometry.width, geometry.height, geometry.tileSize, geometry.pixelFormat)
        } else if (hasElements) {
            if (retainedContentProjectionCache == null || retainedContentProjectionGeometry != geometry) {
                retainedContentProjectionCache = LayerContentProjectionCache(geometry.width, geometry.height, geometry.tileSize, geometry.pixelFormat)
                retainedContentProjectionGeometry = geometry
            }
            retainedContentProjectionCache
        } else null
        contentCache?.beginFrame()
        val inputs = (try { orderedIds.associateWith { layerId ->
            val active = activeV5PaintPresentation(layerId)
            val raw = rasterLayerTileSurfaces[layerId]?.let { surface -> PixelLayerProjectionInput(
                layerId, active?.backdrop ?: liveRasterPreviewSnapshot(layerId) ?: surface.snapshot(),
                activeDelta = active?.delta,
                activeDeltaBlend = when (active?.blend) {
                    ActiveStrokePresentationBlend.DESTINATION_OUT -> PixelActiveDeltaBlend.DESTINATION_OUT
                    ActiveStrokePresentationBlend.SOURCE_ATOP -> PixelActiveDeltaBlend.SOURCE_ATOP
                    else -> PixelActiveDeltaBlend.SOURCE_OVER
                }, activeDeltaComposite = active?.composite ?: app.inkloom.engine.v5.surface.StrokeComposite.NORMAL) }
            val elements = retainedLayerContent(layerId)
            val composed = contentCache?.resolve(layerId, raw, elements?.base, elements?.additions,
                layerId in alphaLockedLayers && alphaLockBaseContentIds[layerId].orEmpty().isNotEmpty(), elements?.baseSurface, elements?.additionsSurface)
            val content = if (composed != null) PixelLayerProjectionInput(layerId, composed)
                else raw ?: PixelLayerProjectionInput(layerId, cache.emptySnapshot)
            content.copy(opacity = onion[layerId]?.opacity ?: layerOpacities[layerId] ?: 1f,
                blendMode = (layerBlendModes[layerId] ?: LayerBlendMode.NORMAL).toPixelBlendMode(),
                colorReplacement = onion[layerId]?.tint ?: layerColorReplacements[layerId],
                mask = layerMasks[layerId]?.takeIf(LayerMask::enabled)?.let { mask ->
                    layerMaskSurfaces[layerId]?.let(mask::expressed) },
                clipToBaseBelow = layerId in clippedLayers, visible = layerFilter == null || layerId in layerFilter)
        } } finally { contentCache?.endFrame() }).let { raw ->
                // Keyed layers where their keys put them (drawn moved on every kind of page).
                val moves = if (drawTransforms.isEmpty()) emptyMap() else boundDocumentLayers?.let { layers ->
                    app.inkloom.document.LayerMotionEdits.transforms(layers, displayPoses(), geometry.width / pageModelWidth.coerceAtLeast(1f),
                        geometry.width / 2f, geometry.height / 2f) }.orEmpty()
                projectionMotion.retain(moves.keys)
                // Masks go with their layer while linked, or by their own keys (the mask keyframes).
                val maskMoves = if (!drawingMotion) emptyMap() else maskMoves(geometry.width / pageModelWidth.coerceAtLeast(1f), geometry.width.toFloat(), geometry.height.toFloat())
                projectionMotion.retainMasks(maskMoves.keys)
                folderMaskMoves = maskMoves
                if (moves.isEmpty() && maskMoves.isEmpty()) raw else raw.mapValues { (id, input) ->
                    val moved = moves[id]?.let { m -> input.copy(pixels = projectionMotion.moved(id, input.pixels, m), activeDelta = null) } ?: input
                    maskMoves[id]?.let { m -> moved.mask?.let { mask -> moved.copy(mask = projectionMotion.movedMask(id, mask, m)) } } ?: moved
                }
            }
        val lightTables = if (!drawingLightTable) emptyMap() else projectionMotion.lightTable(
            lightTableImages.filter { it.entry.id != lightTableTool.draft?.entry?.id }, geometry.width, geometry.height, geometry.tileSize,
            geometry.pixelFormat, width, height, pageModelWidth)
        val nodes = boundDocumentLayers?.let { layers -> LayerCompositingTree.project<PixelProjectionNode>(layers,
            paint = { layer -> if (layer.role == app.inkloom.document.LayerRole.ADJUSTMENT && layer.adjustment != null)
                PixelProjectionNode.Adjustment(layer.id, layer.adjustment,
                    layerOpacities[layer.id] ?: layer.opacity,
                    (layerBlendModes[layer.id] ?: layer.blendMode).toPixelBlendMode(),
                    layerMasks[layer.id]?.takeIf { it.enabled }?.let { mask ->
                        layerMaskSurfaces[layer.id]?.let(mask::expressed) }, layer.visible && (layerFilter == null || layer.id in layerFilter), layer.id in clippedLayers)
            else PixelProjectionNode.Paint((inputs[layer.id] ?: PixelLayerProjectionInput(layer.id,
                cache.emptySnapshot, opacity = layer.opacity, blendMode = layer.blendMode.toPixelBlendMode(),
                clipToBaseBelow = layer.clippedToBelow)).copy(visible = (layer.visible || layer.id in onion) && (layerFilter == null || layer.id in layerFilter),
                effects = layerEffects(layer, geometry.width), textureOverlay = layer.textureOverlayStrength)) },
            group = { layer, children -> PixelProjectionNode.Group(layer.id, children,
                layerOpacities[layer.id] ?: layer.opacity,
                (layerBlendModes[layer.id] ?: layer.blendMode).toPixelBlendMode(),
                layerMasks[layer.id]?.takeIf { it.enabled }?.let { mask ->
                    layerMaskSurfaces[layer.id]?.let(mask::expressed) }
                    ?.let { expressed -> folderMaskMoves[layer.id]?.let { projectionMotion.movedMask(layer.id, expressed, it) } ?: expressed },
                layer.id in clippedLayers, visible = layer.visible, passThrough = layer.passThrough,
                effects = layerEffects(layer, geometry.width)) }) }
            ?: inputs.values.map(PixelProjectionNode::Paint)
        val projectionNodes = ProjectionMotion.withLightTables(nodes, lightTables.orEmpty())
        // A new projection of a many-layer page is seconds of work: it is built away from the
        // screen, which shows the part done so far. Later updates are small and stay here.
        if (!reference && !cache.composed && cache !== projectionWarmupFailed) {
            if (projectionWarmup?.cache !== cache) startProjectionWarmup(cache, projectionNodes, geometry)
            projectionWarmup?.let { warmup ->
                rasterTileRenderer.draw(canvas, if(converts) convertedDrawing(cache.snapshot, includeBackdrop) else cache.snapshot, RectF(0f, 0f, width.toFloat(), height.toFloat()))
                drawProjectionProgress(canvas, warmup)
                lastRasterProjectionRecomposedTileCount = 0
                v5RasterProjectionDrawCount++
                return true
            }
        }
        val update = cache.update(projectionNodes)
        lastRasterProjectionRecomposedTileCount = update.recomposedTileCount
        v5RasterProjectionDrawCount++
        // A light table the compositor can't take (high-precision pages) shows under the whole drawing.
        if (drawingLightTable && lightTables == null) lightTableImages.filter { it.entry.id != lightTableTool.draft?.entry?.id }
            .takeIf { it.isNotEmpty() }?.let { LightTableOverlay.draw(canvas, it, width, height, pageModelWidth) }
        try { rasterTileRenderer.draw(
            canvas,
            if(converts) convertedDrawing(update.snapshot, includeBackdrop) else update.snapshot,
            RectF(0f, 0f, width.toFloat(), height.toFloat()),
        ) } finally {
            if (reference) rasterTileRenderer.releaseSurface(update.snapshot.surfaceId)
        }
        return true
    }

    /** How to scale down screentones > Show gray, from Preferences. */
    var grayTonesWhenScaledDown: Boolean = false
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Below 100 % (fewer screen pixels than image pixels) with Show gray, tones show as flat grey. */
    private val tonesShownGray: Boolean get() = grayTonesWhenScaledDown && width * viewportScale < pageModelWidth

    private fun layerEffects(layer: app.inkloom.document.InkLayer, projectionWidth: Int): app.inkloom.engine.v5.composite.PixelLayerEffects? {
        val scale = projectionWidth / pageModelWidth.coerceAtLeast(1f)
        val effects = app.inkloom.engine.v5.composite.PixelLayerEffects.of(layer.propertyEffects, pageDpi, scale)
        if (!tonesShownGray) return effects
        // A tone layer's own dots average over one cell; the Tone property draws its density directly.
        val toneLayer = layer.generator as? app.inkloom.document.LayerGenerator.Tone
        val cell = toneLayer?.let { pageDpi.coerceIn(1f, 2400f) / it.linesPerInch.coerceIn(5f, 300f) * scale } ?: 0f
        if (effects == null && cell < 2f) return null
        return (effects ?: app.inkloom.engine.v5.composite.PixelLayerEffects(scale = scale, dpi = pageDpi)).copy(toneGray = true, grayCellPx = cell)
    }

    /** See [layersFitOneByOne]. */
    private var layersPutTogether = false

    /**
     * Layers drawn one by one keep the tiles the screen shows as bitmaps, for every layer. When many
     * layers need more of them than memory and the graphics processor hold, the page is put together
     * into one picture instead, away from the screen like any new projection. What counts is the most
     * a frame can take at any zoom, not how large the page is: neither a zoom nor a second layer on a
     * big canvas may slow the pen down. It stays put together until its layers need half the room and
     * never changes under a pen that is down.
     */
    private fun layersFitOneByOne(layerIds: List<String>): Boolean {
        // One layer is the picture already: a copy of it would only take the memory twice.
        if (layerIds.size == 1) { layersPutTogether = false; return true }
        if (hasActivePaintContact()) return !layersPutTogether
        val screenPixels = resources.displayMetrics.let { it.widthPixels.toLong() * it.heightPixels }
        val bytes = layerIds.sumOf { id ->
            rasterLayerTileSurfaces[id]?.let { surface ->
                rasterTileRenderer.largestFrameBytes(surface.tileCount.toLong() * surface.tileSize * surface.tileSize * surface.pixelFormat.bytesPerPixel,
                    surface.pixelFormat, screenPixels)
            } ?: 0L
        }
        // What is on the screen is kept past the renderer's own limit, up to what two full layers can need.
        val room = layerRoomForTest ?: (rasterTileRenderer.cacheCapacityBytes * 2L)
        layersPutTogether = if (layersPutTogether) bytes > room / 2 else bytes > room
        return !layersPutTogether
    }

    @VisibleForTesting internal val layersPutTogetherForTest: Boolean get() = layersPutTogether
    @VisibleForTesting internal var layerRoomForTest: Long? = null

    @VisibleForTesting internal fun awaitProjectionBuilderIdleForTest() { PROJECTION_BUILDER.submit {}.get() }
    @VisibleForTesting internal fun projectionCacheForTest(): PixelGroupProjectionCache? = rasterLayerProjectionCache

    /** A projection being built away from the screen, and how far it has got. */
    private class ProjectionWarmup(val cache: PixelGroupProjectionCache) {
        val cancelled = java.util.concurrent.atomic.AtomicBoolean()
        @Volatile var done = 0
        @Volatile var total = 0
    }

    private var projectionWarmup: ProjectionWarmup? = null

    /** A projection whose background build failed: it is built here instead, as before. */
    private var projectionWarmupFailed: PixelGroupProjectionCache? = null

    /** The page's layers are still being put together: contacts would act on half of them. */
    internal val rasterCompositeLoading: Boolean get() = projectionWarmup != null

    private fun startProjectionWarmup(cache: PixelGroupProjectionCache, nodes: List<PixelProjectionNode>, geometry: RasterProjectionGeometry) {
        projectionWarmup?.cancelled?.set(true)
        val warmup = ProjectionWarmup(cache)
        projectionWarmup = warmup
        // The middle of the page first: the part that is looked at while the rest comes in.
        val columns = (geometry.width + geometry.tileSize - 1) / geometry.tileSize
        val rows = (geometry.height + geometry.tileSize - 1) / geometry.tileSize
        val order = compareBy<app.inkloom.engine.v5.surface.PixelTileKey> { key ->
            val dx = 2 * key.column + 1 - columns
            val dy = 2 * key.row + 1 - rows
            dx.toLong() * dx + dy.toLong() * dy
        }
        val work = app.inkloom.engine.v5.composite.ProjectionWork(order, cancelled = warmup.cancelled::get) { done, total ->
            warmup.done = done
            warmup.total = total
            postInvalidateOnAnimation()
        }
        // Thumbnails and the navigator wait until the work stops, finished or not.
        PagePreviews.compositeStarted()
        PROJECTION_BUILDER.execute {
            val failure = try {
                cache.update(nodes, work)
                null
            } catch (cancelled: java.util.concurrent.CancellationException) {
                null
            } catch (failure: Throwable) {
                failure
            } finally {
                PagePreviews.compositeFinished()
            }
            // Not View.post: a detached view keeps those until it is attached again, and with them the projection.
            MAIN_THREAD.post {
                if (projectionWarmup !== warmup) return@post
                projectionWarmup = null
                if (failure != null) {
                    android.util.Log.w("InkCanvasView", "Building the layer projection away from the screen failed", failure)
                    projectionWarmupFailed = cache
                }
                invalidate()
            }
        }
    }

    private val projectionProgressPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** A thin bar along the page's top edge, the same thickness on screen at any zoom. */
    private fun drawProjectionProgress(canvas: Canvas, warmup: ProjectionWarmup) {
        val total = warmup.total.takeIf { it > 0 } ?: return
        val thickness = 3f * resources.displayMetrics.density / viewportScale.coerceAtLeast(.01f)
        projectionProgressPaint.color = 0x33000000
        canvas.drawRect(0f, 0f, width.toFloat(), thickness, projectionProgressPaint)
        projectionProgressPaint.color = 0xCC3D7BD9.toInt()
        canvas.drawRect(0f, 0f, width * (warmup.done.coerceIn(0, total) / total.toFloat()), thickness, projectionProgressPaint)
    }

    private fun releaseRasterLayerProjection() {
        projectionWarmup?.cancelled?.set(true)
        projectionWarmup = null
        projectionWarmupFailed = null
        rasterLayerProjectionCache?.snapshot?.surfaceId?.let(rasterTileRenderer::releaseSurface)
        rasterLayerProjectionCache = null
        rasterLayerProjectionGeometry = null
        lastRasterProjectionRecomposedTileCount = 0
    }

    private fun drawV5RawLayerContent(
        canvas: Canvas,
        layerId: String,
        includeElements: Boolean,
    ) {
        val elements = if (includeElements) retainedLayerContent(layerId) else null
        val rasterSurface = rasterLayerTileSurfaces[layerId]
        val baseIds = alphaLockBaseContentIds[layerId].orEmpty()
        val hasCapturedAlpha = layerId in alphaLockedLayers && baseIds.isNotEmpty()
        if (!hasCapturedAlpha) {
            drawRasterLayer(canvas, layerId, rasterSurface)
            drawElementContent(canvas, elements?.base, elements?.baseSurface)
            drawElementContent(canvas, elements?.additions, elements?.additionsSurface)
            return
        }
        fun drawBase() {
            drawRasterLayer(canvas, layerId, rasterSurface)
            drawElementContent(canvas, elements?.base, elements?.baseSurface)
        }
        drawBase()
        if (elements?.additions != null || elements?.additionsSurface != null) {
            val compositionBounds = RectF(canvas.clipBounds)
            val additionsCheckpoint = canvas.saveLayer(compositionBounds, null)
            drawElementContent(canvas, elements?.additions, elements?.additionsSurface)
            val maskCheckpoint = canvas.saveLayer(compositionBounds, Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = android.graphics.BlendMode.DST_IN })
            drawBase()
            canvas.restoreToCount(maskCheckpoint)
            canvas.restoreToCount(additionsCheckpoint)
        }
    }

    private fun drawElementContent(canvas: Canvas, bitmap: Bitmap?, surface: PixelTileSurfaceSnapshot?) {
        if (surface != null) { rasterTileRenderer.draw(canvas, surface, RectF(0f, 0f, width.toFloat(), height.toFloat())); return }
        drawElementBitmap(canvas, bitmap)
    }

    private fun drawElementBitmap(canvas: Canvas, bitmap: Bitmap?) {
        if (bitmap == null || bitmap.isRecycled) return
        backgroundDestination.set(0, 0, width, height)
        canvas.drawBitmap(bitmap, null, backgroundDestination, null)
    }

    private fun drawRasterLayer(canvas: Canvas, layerId: String, surface: PixelTileSurface?) {
        surface ?: return
        drawRasterLayerPresentation(canvas, layerId, surface, RectF(0f, 0f, width.toFloat(), height.toFloat()))
    }

    private fun drawRasterLayerPresentation(
        canvas: Canvas,
        layerId: String,
        surface: PixelTileSurface,
        destination: RectF,
    ) {
        val active = activeV5PaintPresentation(layerId)
        if (active == null) {
            rasterTileRenderer.draw(canvas, liveRasterPreviewSnapshot(layerId) ?: surface.snapshot(), destination)
            return
        }
        when (active.blend) {
            ActiveStrokePresentationBlend.SOURCE_OVER -> {
                rasterTileRenderer.draw(canvas, active.backdrop, destination)
                val mode = active.composite.mode.androidBlendMode()
                val blended = if (mode != null) canvas.saveLayer(destination, Paint().apply { blendMode = mode }) else -1
                rasterTileRenderer.draw(canvas, active.delta, destination)
                if (blended >= 0) canvas.restoreToCount(blended)
            }
            ActiveStrokePresentationBlend.DESTINATION_OUT -> {
                val dirty = RectF(
                    destination.left + active.dirtyBounds.left * destination.width() / active.backdrop.logicalWidth,
                    destination.top + active.dirtyBounds.top * destination.height() / active.backdrop.logicalHeight,
                    destination.left + active.dirtyBounds.right * destination.width() / active.backdrop.logicalWidth,
                    destination.top + active.dirtyBounds.bottom * destination.height() / active.backdrop.logicalHeight,
                )
                val outside = canvas.save()
                canvas.clipOutRect(dirty)
                rasterTileRenderer.draw(canvas, active.backdrop, destination)
                canvas.restoreToCount(outside)

                val replacement = canvas.saveLayer(dirty, null)
                canvas.clipRect(dirty)
                rasterTileRenderer.draw(canvas, active.backdrop, destination)
                val erase = canvas.saveLayer(dirty, Paint().apply { blendMode = BlendMode.DST_OUT })
                rasterTileRenderer.draw(canvas, active.delta, destination)
                canvas.restoreToCount(erase)
                canvas.restoreToCount(replacement)
            }
            ActiveStrokePresentationBlend.SOURCE_ATOP -> {
                rasterTileRenderer.draw(canvas, active.backdrop, destination)
                val dirty = RectF(
                    destination.left + active.dirtyBounds.left * destination.width() / active.backdrop.logicalWidth,
                    destination.top + active.dirtyBounds.top * destination.height() / active.backdrop.logicalHeight,
                    destination.left + active.dirtyBounds.right * destination.width() / active.backdrop.logicalWidth,
                    destination.top + active.dirtyBounds.bottom * destination.height() / active.backdrop.logicalHeight,
                )
                val atop = canvas.saveLayer(dirty, Paint().apply { blendMode = BlendMode.SRC_ATOP })
                canvas.clipRect(dirty)
                rasterTileRenderer.draw(canvas, active.delta, destination)
                canvas.restoreToCount(atop)
            }
        }
    }

    private data class RasterProjectionGeometry(
        val width: Int,
        val height: Int,
        val tileSize: Int,
        val pixelFormat: PixelTileFormat,
    )

    private fun releaseActiveStrokePreview() {
        resetDrawAndHold()
        v5StrokeController.cancel()
        v5RejectedContact = false
    }

    private fun drawPaperPattern(canvas: Canvas, pattern: PaperPattern) {
        app.inkloom.document.PaperPatternRenderer.draw(canvas, pattern, pagePaperDensity, width.toFloat(), height.toFloat())
    }

    private fun v5EraserTipRequest(path: String): BrushTipMaskRequest = BrushTipMaskRequest(
        path = path,
        hardness = eraserHardness.coerceIn(0f, 1f),
        antiAliasMode = brushAntiAliasMode,
    )

    /** Resolve immutable V5 material before DOWN. There is no field-by-field material fallback. */
    fun prepareBrushAssetsNow() {
        compiledBrushProgramV5?.let(::prepareCompiledBrushAssets)
        eraserTipAssetPath?.let { path -> v5BrushTipMasks.resolve(v5EraserTipRequest(path)) }
    }

    fun switchInputConfiguration(nextTool: EditorTool, nextBrushId: String?) {
        if (configuredInputTool == nextTool && configuredInputBrushId == nextBrushId) return
        cancelActiveGestureForNavigation()
        viewportGestureActive = false
        externalViewportGestureContact = false
        pageContactRejected = false
        stylusCommandConsumesContact = false
        stylusHandNavigationContact = false
        // Do not synthesize a hardware-button release here. A HOLD shortcut can legitimately
        // trigger this reconfiguration (for example pen -> eraser) while the button is still
        // physically down; its real release event must remain responsible for restoring the tool.
        configuredInputTool = nextTool
        configuredInputBrushId = nextBrushId
        tool = nextTool
    }

    /** Installs an immutable V5 program for the next contact; null returns to library configuration. */
    fun setCompiledBrushProgramV5(
        program: CompiledBrushProgramV5?,
        required: Boolean = program != null,
        sourceBrush: ImportedBrush? = null,
        prepareAssets: Boolean = true,
    ) {
        // Compose may decode the same durable preset on every AndroidView update. Semantic
        // equality is the stroke boundary: never cancel an active contact merely because the
        // immutable program was re-instantiated.
        // Without a program (selection and other non-paint tools) there is no brush identity to
        // compare; the remembered paint brush must not count as a change, or every recomposition
        // during a selection drag or magic-wand tap would cancel it.
        if (compiledBrushProgramV5?.preset == program?.preset && compiledBrushProgramV5Required == required &&
            (program == null || brushExecutionIdentity?.sourceBrushId == (sourceBrush?.id ?: program.identity.id))
        ) return
        if (activeTool != null) cancelActiveGestureForNavigation()
        compiledBrushProgramV5 = program
        compiledBrushProgramV5Required = required
        if (program != null && required && program.output == BrushOutputV5.PAINT) lastPaintBrushProgramV5 = program
        brushExecutionIdentity = program?.let { BrushExecutionFingerprints.identity(it, sourceBrush) }
        program?.let {
            brushId = it.renderBrushId
            brushRenderSeed = it.renderSeed
            if (prepareAssets) prepareCompiledBrushAssets(it)
        }
        notifyHoverCursorStyleChanged()
    }

    /** The one tip request for a program: warm-up, strokes and the hover cursor share a cache entry. */
    private fun programTipRequest(program: CompiledBrushProgramV5, path: String) =
        app.inkloom.engine.v5.tools.BrushProgramPaintOps.tipRequest(program, path)

    private fun prepareCompiledBrushAssets(program: CompiledBrushProgramV5) {
        program.tip.tipTexture?.assetPaths.orEmpty().forEach { path ->
            v5BrushTipMasks.resolve(programTipRequest(program, path))
        }
        program.textureGrain?.let { grain ->
            v5BrushTipMasks.resolveGrain(
                GrainMaskRequest.of(grain),
            )
        }
        program.dual?.let { dual ->
            dual.tipAssetPaths.forEach { path ->
                v5BrushTipMasks.resolve(BrushTipMaskRequest(path, dual.hardness.coerceIn(0f, 1f)))
            }
            dual.textureGrain?.let { grain ->
                v5BrushTipMasks.resolveGrain(
                    GrainMaskRequest.of(grain),
                )
            }
        }
    }

    internal var imageCanvasTransform: ImageCanvasTransform? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val masked = event.actionMasked
        if (!CanvasInputGate.admits(event, width, height)) return false
        touchDown = masked != MotionEvent.ACTION_UP && masked != MotionEvent.ACTION_CANCEL
        if (masked == MotionEvent.ACTION_DOWN) { finishPendingFill(); modifierContactCounted = false; modifierContactMultiTouch = false }
        if (masked == MotionEvent.ACTION_POINTER_DOWN && !event.hasStylusPointer()) modifierContactMultiTouch = true
        val handled = handleTouchEvent(event)
        // A drawing or selecting drag at the canvas's edge scrolls the canvas toward it.
        if (edgeAutoScroll && handled && masked == MotionEvent.ACTION_MOVE && activeTool != null && !viewportGestureActive) {
            val edge = 24f * resources.displayMetrics.density
            val (dx, dy) = CanvasEdgeScroll.step(event.x, event.y, width.toFloat(), height.toFloat(), edge, edge / 2f)
            if (dx != 0f || dy != 0f) onViewportPan(dx, dy)
        }
        // A latched on-canvas key lasts one drawing contact: any pen contact, or a lone finger that draws.
        if (!modifierContactCounted && (event.hasStylusPointer() || (fingerDrawingEnabled && !modifierContactMultiTouch && handled))) {
            modifierContactCounted = true
            virtualModifierKey?.contactStarted()
        }
        if (masked == MotionEvent.ACTION_UP || masked == MotionEvent.ACTION_CANCEL) {
            if (modifierContactCounted) virtualModifierKey?.contactEnded()
            modifierContactCounted = false
        }
        return handled
    }

    private fun MotionEvent.hasStylusPointer() = (0 until pointerCount).any {
        getToolType(it) == MotionEvent.TOOL_TYPE_STYLUS || getToolType(it) == MotionEvent.TOOL_TYPE_ERASER
    }

    /** A smart tool's preview over the page while its dialog is open; contacts beside its light handle only move the view. */
    internal var assistOverlay: AssistOverlay? = null
        set(value) { field = value; invalidate() }
    private val assistPainter = AssistOverlayPainter()

    private fun handleTouchEvent(event: MotionEvent): Boolean {
        if (selectionLayerTransferPending) return true
        if (assistPainter.touch(event, assistOverlay, width.toFloat(), height.toFloat(), resources.displayMetrics.density / viewportScale.coerceAtLeast(.01f))) return true
        if (event.actionMasked == MotionEvent.ACTION_DOWN && gapMarks.isNotEmpty()) { gapMarks = emptyList(); invalidate() }
        if (layerPickMode && event.pointerCount == 1) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { layerPickContact = true; return true }
                MotionEvent.ACTION_UP -> if (layerPickContact) {
                    layerPickContact = false
                    onLayerPickCandidates(layerCandidatesAt(event.x / width.coerceAtLeast(1), event.y / height.coerceAtLeast(1)).filter(ObjectLayerRules.selectLayerTakes))
                    return true
                }
                MotionEvent.ACTION_CANCEL -> { layerPickContact = false; return true }
                MotionEvent.ACTION_MOVE -> if (layerPickContact) return true
            }
        }
        if (pixelArt && tileStamp != null && handleTileStamp(event)) return true
        if (layerPickMode && event.pointerCount > 1) {
            layerPickContact = false
            return false
        }
        if (tool == EditorTool.TEXT && onTextPlacement != null) return textEyedropper(event) || handleTextPlacement(event)
        if (tool !in CANVAS_CONTACT_TOOLS) return false
        val pointerIndex = event.stylusPointerIndex(activeStylusPointerId).takeIf { it >= 0 }
            ?: event.actionIndex.coerceIn(0, event.pointerCount - 1)
        val eventToolType = event.getToolType(pointerIndex)
        val isStylus = eventToolType == MotionEvent.TOOL_TYPE_STYLUS || eventToolType == MotionEvent.TOOL_TYPE_ERASER
        // POINTER_DOWN/UP and FLAG_CANCELED belong to actionIndex, not every pointer in the
        // packet. A palm landing must not restart the pen, and a rejected palm lift must not
        // cancel its private erase delta. Preserve the pen's coordinate as a MOVE in that case.
        val pointerTransition = event.actionMasked == MotionEvent.ACTION_POINTER_DOWN ||
            event.actionMasked == MotionEvent.ACTION_POINTER_UP
        val effectiveAction = when {
            isStylus && pointerTransition && event.actionIndex != pointerIndex -> MotionEvent.ACTION_MOVE
            isStylus && event.actionMasked == MotionEvent.ACTION_POINTER_DOWN -> MotionEvent.ACTION_DOWN
            isStylus && event.actionMasked == MotionEvent.ACTION_POINTER_UP -> MotionEvent.ACTION_UP
            else -> event.actionMasked
        }
        if (isStylus && effectiveAction == MotionEvent.ACTION_DOWN) {
            activeStylusPointerId = event.getPointerId(pointerIndex)
        }
        if (effectiveAction == MotionEvent.ACTION_DOWN && !hasFocus()) requestFocus()
        if (effectiveAction == MotionEvent.ACTION_DOWN && event.pointerCount == 1 &&
            event.getX(pointerIndex) in 0f..width.toFloat() && event.getY(pointerIndex) in 0f..height.toFloat() &&
            (isStylus || event.getTouchMajor(pointerIndex) < StylusInputClassifier.PALM_TOUCH_MAJOR_PX)
        ) onCanvasContact()
        updateContactCursor(event, pointerIndex, isStylus)
        if (effectiveAction == MotionEvent.ACTION_DOWN) {
            // Every new contact stream is a hard recovery boundary. This also recovers from a
            // device/parent that consumed the previous stream's final UP or CANCEL.
            if (activeTool != null) cancelActiveGestureForNavigation()
            viewportGestureActive = false
            externalViewportGestureContact = false
            pageContactRejected = false
            if (isStylus && tool in BRUSH_CURSOR_TOOLS) {
                requestUnbufferedDispatch(event)
            }
        }
        if (isStylus) singleFingerDoubleTapUndoGesture.cancel()
        if (isStylus) lastStylusSeenAt = event.eventTime
        onInputDiagnostic(when (eventToolType) { MotionEvent.TOOL_TYPE_STYLUS -> "Stylus"; MotionEvent.TOOL_TYPE_ERASER -> "Eraser"; MotionEvent.TOOL_TYPE_FINGER -> "Finger"; else -> "Other" }, event.getPressure(pointerIndex), event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex), event.buttonState)
        val buttonTransitions = if (isStylus) updateStylusButtonState(event.buttonState) else emptyList()
        val pressedButtonActions = buttonTransitions.filter { it.phase == ShortcutPhase.PRESS }.map(StylusButtonTransition::action)
        val pressedCommands = pressedButtonActions.filter(StylusButtonAction::isCommand).distinct()
        val stylusButtonAction = if (isStylus) resolveStylusButtonAction(event.buttonState) else StylusButtonAction.NONE
        val pressedContactSwitch = pressedButtonActions.any { it in CONTACT_SWITCH_ACTIONS }
        if ((pressedCommands.isNotEmpty() || pressedContactSwitch) && activeTool != null) {
            cancelActiveGestureForNavigation()
            if (pressedContactSwitch) stylusCommandConsumesContact = true
        }
        if (isStylus && effectiveAction == MotionEvent.ACTION_DOWN &&
            activeTool == null && !v5StrokeController.isActive
        ) {
            // The previous Finish is already queued. Restore its temporary tool before opening
            // another contact, even when no presentation frame has happened between contacts.
            val completedEraser = deferredEraserReleaseStrokeId
            deferredEraserReleaseStrokeId = null
            flushDeferredStylusButtonReleases(completedEraser)
            dispatchStylusButtonTransitions(buttonTransitions.filter { it.phase == ShortcutPhase.RELEASE })
            dispatchStylusButtonTransitions(buttonTransitions.filter { it.phase == ShortcutPhase.PRESS })
        } else {
            dispatchOrDeferStylusButtonTransitions(buttonTransitions)
        }
        if (stylusButtonAction.isCommand) stylusCommandConsumesContact = true
        if (StylusButtonAction.HAND in pressedButtonActions) {
            navigationX = event.x
            navigationY = event.y
            navigationDownX = event.x
            navigationDownY = event.y
            navigationMoved = false
        }
        if (stylusButtonAction == StylusButtonAction.HAND) stylusHandNavigationContact = true
        if (stylusCommandConsumesContact || stylusButtonAction.isCommand) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                stylusCommandConsumesContact = false
                if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    releaseHeldStylusButtons()
                    lastStylusButtonState = 0
                }
            }
            return true
        }
        val inputPoint = canvasPoint(event, pointerIndex)
        informationX = inputPoint.first; informationY = inputPoint.second; informationPointerShown = true
        if (!forceNavigation && event.pointerCount == 1) keyframeTarget()?.let { target ->
            if (keyframeTool.touch(event, inputPoint.first, inputPoint.second, target, width, height, width / pageModelWidth.coerceAtLeast(1f),
                    lightTableHandleSize(), onKeyframeChanged)) { invalidate(); return true }
        }
        editTimelineStep?.takeIf { !forceNavigation && event.pointerCount == 1 }?.let { if (editTimelineGesture.touch(event, this, ActiveCanvasPreferences.value.animation.menu, it)) return true }
        if (marqueeTurn.active && !forceNavigation && event.pointerCount == 1 && marqueeTurn.touch(event, activeTool == EditorTool.SELECT || activeTool == EditorTool.CORRECT_LINE, inputPoint.first / width.coerceAtLeast(1), inputPoint.second / height.coerceAtLeast(1), 10f * resources.displayMetrics.density / viewportScale.coerceAtLeast(.01f) / width.coerceAtLeast(1))) { invalidate(); return true }
        if (lightTableToolOn && !forceNavigation && (event.pointerCount == 1 || lightTableTool.twoFingers()) && lightTableTool.touch(event, inputPoint.first, inputPoint.second,
                lightTableImages, lightTableSelected, width, height, pageModelWidth, lightTableHandleSize(), onLightTableSelected, onLightTableChanged)) {
            invalidate()
            return true
        }
        windowPoint(event.rawX, event.rawY).let { (x, y) -> pointerWindowX = x; pointerWindowY = y }
        if (!forceNavigation && stylusButtonAction != StylusButtonAction.HAND && !stylusHandNavigationContact &&
            imageCanvasTransform?.touch(event, inputPoint.first, inputPoint.second, width, height, viewportScale) == true) {
            invalidate()
            return true
        }
        if (!forceNavigation && selectionCanvasTransform != null && transformDoubleTap(event, inputPoint)) {
            finishSelectionTransform(apply = true)
            return true
        }
        if (!forceNavigation && stylusButtonAction != StylusButtonAction.HAND && !stylusHandNavigationContact &&
            selectionCanvasTransform?.touch(event, inputPoint.first, inputPoint.second, width, height, viewportScale) == true) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) settleTransformPreview()
            invalidate()
            return true
        }
        continueFillingColor?.takeIf { event.pointerCount == 1 }?.let { fillColor ->
            inkColor = fillColor
            when (effectiveAction) {
                MotionEvent.ACTION_DOWN -> beginFillGesture(
                    inputPoint.first / width.coerceAtLeast(1).toFloat(),
                    inputPoint.second / height.coerceAtLeast(1).toFloat(),
                    event.x,
                )
                MotionEvent.ACTION_MOVE -> extendFillGesture(inputPoint.first / width.coerceAtLeast(1).toFloat(), inputPoint.second / height.coerceAtLeast(1).toFloat())
                MotionEvent.ACTION_UP -> commitFillGesture()
                MotionEvent.ACTION_CANCEL -> cancelFillGesture()
            }
            return true
        }
        if (brushSizeDragActive) {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) updateBrushSizeDrag(inputPoint.first, inputPoint.second) else finishBrushSizeDrag(cancelled = true)
                MotionEvent.ACTION_UP -> finishBrushSizeDrag(cancelled = false)
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> finishBrushSizeDrag(cancelled = true)
            }
            return true
        }
        layerMoveDrag?.let { drag ->
            when (effectiveAction) {
                MotionEvent.ACTION_MOVE -> updateLayerMove(drag, inputPoint.first, inputPoint.second, shiftHeld(event))
                MotionEvent.ACTION_UP -> {
                    updateLayerMove(drag, inputPoint.first, inputPoint.second, shiftHeld(event))
                    finishLayerMove(apply = android.os.Build.VERSION.SDK_INT < 33 || event.flags and MotionEvent.FLAG_CANCELED == 0)
                    // The Object tool's tap on a vector line selects the line.
                    if (objectContact && !drag.moving && vectorContent() != null)
                        pickVectorLine(inputPoint.first / width.coerceAtLeast(1), inputPoint.second / height.coerceAtLeast(1), adding = false)
                }
                else -> finishLayerMove(apply = false)
            }
            return true
        }
        moveTargetDown?.let { (downX, downY) ->
            val dx = (inputPoint.first - downX) / width.coerceAtLeast(1) * pageModelWidth
            val dy = (inputPoint.second - downY) / height.coerceAtLeast(1) * pageModelHeight
            val grid = ToolCursorGlyph.preferences.moveLayerTarget == app.inkloom.settings.MoveLayerTarget.GRID
            fun movedGrid() = moveTargetGuideStart?.let { it.copy(gridOriginX = it.gridOriginX + dx, gridOriginY = it.gridOriginY + dy) }
            when (effectiveAction) {
                MotionEvent.ACTION_MOVE -> if (grid) movedGrid()?.let { canvasGuideState = it; invalidate() }
                MotionEvent.ACTION_UP -> {
                    moveTargetDown = null; endContact()
                    if (grid) movedGrid()?.let { canvasGuideState = it; onCanvasGuideChanged(it) }
                    else if (dx != 0f || dy != 0f) onMoveTone(activeLayerId, dx, dy)
                    moveTargetGuideStart = null
                    invalidate()
                }
                else -> { moveTargetGuideStart?.let { canvasGuideState = it }; moveTargetDown = null; moveTargetGuideStart = null; endContact(); invalidate() }
            }
            return true
        }
        layerSelectDown?.let { (downX, downY) ->
            when (effectiveAction) {
                MotionEvent.ACTION_MOVE -> { layerSelectCurrent = inputPoint.first to inputPoint.second; invalidate() }
                MotionEvent.ACTION_UP -> {
                    layerSelectDown = null
                    layerSelectCurrent = null
                    endContact()
                    val w = width.coerceAtLeast(1).toFloat(); val h = height.coerceAtLeast(1).toFloat()
                    if (hypot(inputPoint.first - downX, inputPoint.second - downY) <= navigationTouchSlop)
                        layerCandidatesAt(inputPoint.first / w, inputPoint.second / h).firstOrNull(ObjectLayerRules.selectLayerTakes)?.let { onLayerPickCandidates(listOf(it)) }
                    // A drag selects every layer with content in the dragged area, the topmost as the editing layer.
                    else layersWithContentIn(minOf(downX, inputPoint.first) / w, minOf(downY, inputPoint.second) / h,
                        maxOf(downX, inputPoint.first) / w, maxOf(downY, inputPoint.second) / h).filter(ObjectLayerRules.selectLayerTakes).takeIf { it.isNotEmpty() }?.let(onLayersPicked)
                    invalidate()
                }
                else -> { layerSelectDown = null; layerSelectCurrent = null; endContact(); invalidate() }
            }
            return true
        }
        val elapsedSinceStylus = if (lastStylusSeenAt == Long.MIN_VALUE) Long.MAX_VALUE else event.eventTime - lastStylusSeenAt
        val hasStylusPointer = (0 until event.pointerCount).any { index ->
            event.getToolType(index) == MotionEvent.TOOL_TYPE_STYLUS || event.getToolType(index) == MotionEvent.TOOL_TYPE_ERASER
        }
        if (event.pointerCount >= 2 && !hasStylusPointer && !activeInputWasStylus) {
            if (!viewportGestureActive) cancelActiveGestureForNavigation()
            viewportGestureActive = true
            // Canvas navigation always outranks one-finger ruler/guide manipulation.
            abandonGuideGestures()
        }
        if (!viewportGestureActive && handleGradientGesture(event, inputPoint.first, inputPoint.second, isStylus, elapsedSinceStylus)) return true
        if (!viewportGestureActive && handleSymmetryGuideGesture(event, inputPoint.first, inputPoint.second, isStylus, elapsedSinceStylus)) return true
        if (!viewportGestureActive && handleSpecialRulerGesture(event, inputPoint.first, inputPoint.second, isStylus, elapsedSinceStylus)) return true
        if (!viewportGestureActive && handleCanvasGuideGesture(event, inputPoint.first, inputPoint.second, isStylus, elapsedSinceStylus)) return true
        if (!viewportGestureActive && handleRulerGesture(event, inputPoint.first, inputPoint.second, isStylus, elapsedSinceStylus)) return true
        val buttonForcesNavigation = isStylus && (stylusButtonAction == StylusButtonAction.HAND || stylusHandNavigationContact)
        // An explicitly selected lasso owns a single non-palm pointer even immediately after pen
        // hover/contact. The recent-stylus rejection window is valuable for paint palm rejection,
        // but applying it to Selection turns the first lasso drag into an unexpected canvas pan.
        val selectionDrawContact = !isStylus && event.pointerCount == 1 && tool == EditorTool.SELECT &&
            event.getTouchMajor(pointerIndex) < StylusInputClassifier.PALM_TOUCH_MAJOR_PX
        val isFingerNavigation = viewportGestureActive || forceNavigation || buttonForcesNavigation || assistOverlay != null ||
            (!selectionDrawContact && StylusInputClassifier.shouldNavigateOrRejectFinger(isStylus, fingerDrawingEnabled, event.pointerCount, event.getTouchMajor(pointerIndex), elapsedSinceStylus))
        if (isFingerNavigation) {
            pageContactRejected = false
            if (activeTool != null) {
                if (activeInputWasStylus && !forceNavigation && !buttonForcesNavigation) return true
                cancelActiveGestureForNavigation()
            }
            if (externalViewportGestures && (externalViewportGestureContact || event.pointerCount >= 2)) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> externalViewportGestureContact = event.pointerCount >= 2
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        externalViewportGestureContact = false
                        viewportGestureActive = false
                    }
                }
                return true
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    navigationFirstContactAt=event.eventTime
                    twoPointerRotationGesture.reset()
                    steppedRotation.reset()
                    navigationSpan = 0f
                    navigationGestureStartSpan = 0f
                    navigationGestureRotation = 0f
                    threeFingerTapRedoGesture.cancel()
                    navigationX = event.x; navigationY = event.y
                    navigationDownX = event.x; navigationDownY = event.y
                    navigationMoved = false
                    fingerToolContact = fingerTool.takeIf { eventToolType == MotionEvent.TOOL_TYPE_FINGER && fingerToolsOn && fingerSwipeIsHand &&
                        it != app.inkloom.settings.FingerTool.HAND && !forceNavigation && !buttonForcesNavigation && !rotateNavigation && !zoomNavigation }
                    navigationTapEligible = eventToolType == MotionEvent.TOOL_TYPE_FINGER &&
                        event.getTouchMajor(pointerIndex) < StylusInputClassifier.PALM_TOUCH_MAJOR_PX &&
                        elapsedSinceStylus > StylusInputClassifier.RECENT_STYLUS_WINDOW_MS
                    // Same finger, palm and recent-pen rules as taps; explicit pan tools and zoomed or
                    // rotated views keep one-finger drags as pans.
                    navigationSwipeEligible = pageSwipeEnabled && navigationTapEligible && !forceNavigation &&
                        !buttonForcesNavigation && !rotateNavigation && !zoomNavigation && !viewportGestureActive && fingerToolContact == null &&
                        viewportScale <= PAGE_SWIPE_MAX_SCALE && kotlin.math.abs(viewportRotationDegrees) < .5f
                    navigationDownTime = event.eventTime
                    navigationSwipePanX = 0f; navigationSwipePanY = 0f
                    if (singleFingerDoubleTapUndo && navigationTapEligible) {
                        singleFingerDoubleTapUndoGesture.start(event.eventTime, event.x, event.y)
                    } else singleFingerDoubleTapUndoGesture.cancel()
                    endEyedropperContact()
                    fingerHoldX = inputPoint.first; fingerHoldY = inputPoint.second
                    fingerHoldRawX = event.rawX; fingerHoldRawY = event.rawY
                    quickPaletteActive = false
                    fingerGestures.fingerDown(navigationTapEligible && !forceNavigation && !buttonForcesNavigation &&
                        !rotateNavigation && !viewportGestureActive && !touchHoldBlocked && fingerToolContact == null)
                    if (fingerToolContact == app.inkloom.settings.FingerTool.EYEDROPPER) {
                        fingerEyedropperActive = true
                        eyedropperPreviousColor = inkColor
                        sampleEyedropperAt(fingerHoldX, fingerHoldY)
                    }
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    // A second finger hands the contact back to navigation; an open palette waits for a tap.
                    quickPaletteActive = false
                    fingerToolContact = null
                    navigationMoved = true
                    navigationTapEligible = false
                    navigationSwipeEligible = false
                    singleFingerDoubleTapUndoGesture.cancel()
                    endEyedropperContact()
                    event.centroid().let { (x, y) -> fingerGestures.pointersDown(event.pointerCount, event.eventTime, x, y, event.localSpan()) }
                    if (event.pointerCount == 3 && threeFingerTapRedo) {
                        twoFingerTapUndoGesture.cancel()
                        val focus = event.centroid()
                        threeFingerTapRedoGesture.start(event.eventTime, focus.first, focus.second)
                    } else if (event.pointerCount == 2 && twoFingerDoubleTapUndo) {
                        twoFingerTapUndoGesture.start(navigationFirstContactAt,event.eventTime,
                            event.getX(0),event.getY(0),event.getX(1),event.getY(1))
                    } else {
                        twoFingerTapUndoGesture.cancel()
                        threeFingerTapRedoGesture.cancel()
                    }
                    val focus = event.centroid()
                    navigationX = focus.first
                    navigationY = focus.second
                    navigationSpan = event.localSpan()
                    navigationGestureStartSpan = navigationSpan
                    navigationGestureRotation = 0f
                    if (twoFingerRotationEnabled && event.pointerCount == 2) {
                        twoPointerRotationGesture.begin(event.getX(0), event.getY(0), event.getX(1), event.getY(1))
                    } else twoPointerRotationGesture.reset()
                    rotationDetent.reset()
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    fingerGestures.pointerUp(event.pointerCount, event.eventTime, event.localSpan(), navigationGestureRotation)
                    if (event.pointerCount == 3 && threeFingerTapRedo && threeFingerTapRedoGesture.finish(event.eventTime)) onRedoGesture()
                    else if (event.pointerCount == 2 && twoFingerDoubleTapUndo && twoFingerTapUndoGesture.finish(event.eventTime)) onUndoGesture()
                    ViewportTransform.remainingPointerIndex(event.pointerCount, event.actionIndex)?.let { remaining ->
                        navigationX = event.getX(remaining)
                        navigationY = event.getY(remaining)
                        navigationDownX = navigationX
                        navigationDownY = navigationY
                    }
                    navigationSpan = 0f
                    navigationGestureStartSpan = 0f
                    navigationGestureRotation = 0f
                    navigationMoved = true
                    navigationTapEligible = false
                    twoPointerRotationGesture.reset()
                }
                MotionEvent.ACTION_MOVE -> if (event.pointerCount >= 2) {
                    val focus = event.centroid()
                    val span = event.localSpan()
                    // Each two-finger gesture can be turned off, as the Touch gestures preferences do.
                    val factor = if (twoFingerPinchEnabled && navigationSpan > .01f && span > .01f) (span / navigationSpan).coerceIn(.5f, 2f) else 1f
                    val panTo = if (twoFingerSwipeEnabled) focus else navigationX to navigationY
                    val rotationDelta = if (twoFingerRotationEnabled && event.pointerCount == 2) {
                        twoPointerRotationGesture.update(event.getX(0), event.getY(0), event.getX(1), event.getY(1))
                    } else {
                        twoPointerRotationGesture.reset()
                        null
                    }
                    rotationDelta?.let { delta ->
                        navigationGestureRotation += kotlin.math.abs(delta)
                        val turn = viewToolGestures.detentStep()?.let { rotationDetent.turn(viewportRotationDegrees, delta, it) } ?: delta
                        // Turn about the fingers, so the page under them stays under them.
                        if (turn != 0f) onViewportRotateAround?.invoke(turn, navigationX, navigationY) ?: onViewportRotate(turn)
                    }
                    val transforming = kotlin.math.abs(span - navigationGestureStartSpan) > navigationTouchSlop || navigationGestureRotation > 2f
                    if (event.pointerCount == 3) threeFingerTapRedoGesture.move(focus.first, focus.second, transforming)
                    else twoFingerTapUndoGesture.move(event.getX(0), event.getY(0), event.getX(1), event.getY(1), transforming)
                    fingerGestures.pointersMoved(event.pointerCount, event.eventTime, focus.first, focus.second, transforming)
                    onViewportPinch?.invoke(factor, navigationX, navigationY, panTo.first, panTo.second) ?: run {
                        if (factor != 1f) onViewportScale(factor, navigationX, navigationY)
                        onViewportPan(panTo.first - navigationX, panTo.second - navigationY)
                    }
                    navigationX = focus.first; navigationY = focus.second
                    navigationSpan = span
                    navigationMoved = true
                } else if (zoomNavigation || fingerToolContact == app.inkloom.settings.FingerTool.ZOOM) {
                    singleFingerDoubleTapUndoGesture.move(event.x, event.y, transforming = false)
                    val factor = if (viewToolGestures.areaMove(navigationDownX, navigationDownY, event.x, event.y)) { invalidate(); 1f } else ViewZoomDrag.factor(event.x - navigationX, event.y - navigationY)
                    if (factor != 1f) onViewportScale(factor, navigationDownX, navigationDownY)
                    navigationX = event.x; navigationY = event.y
                    navigationMoved = true
                } else if (rotateNavigation || fingerToolContact == app.inkloom.settings.FingerTool.ROTATE) {
                    singleFingerDoubleTapUndoGesture.move(event.x, event.y, transforming = false)
                    val delta = (event.x - navigationX) * VIEW_ROTATION_DEGREES_PER_PIXEL
                    // Shift turns the view in 15° steps, as the Rotate tool does.
                    val snap = viewToolGestures.rotateStep()
                    val applied = if (shiftHeld(event) || snap != null) steppedRotation.drag(viewportRotationDegrees, delta, snap ?: 15f) else { steppedRotation.reset(); delta }
                    if (applied != 0f) onViewportRotate(applied)
                    navigationX = event.x; navigationY = event.y
                    navigationMoved = true
                } else if (fingerEyedropperActive) {
                    sampleEyedropperAt(inputPoint.first, inputPoint.second)
                } else if (quickPaletteActive) {
                    val (x, y) = windowPoint(event.rawX, event.rawY)
                    onQuickPalette(QuickPaletteContact(QuickPaletteContact.Phase.MOVE, x, y))
                } else {
                    singleFingerDoubleTapUndoGesture.move(event.x, event.y, transforming = false)
                    fingerHoldX = inputPoint.first; fingerHoldY = inputPoint.second
                    fingerHoldRawX = event.rawX; fingerHoldRawY = event.rawY
                    if (hypot(event.x - navigationDownX, event.y - navigationDownY) > navigationTouchSlop) { navigationMoved = true; fingerGestures.fingerMoved() }
                    onViewportPan(event.x - navigationX, event.y - navigationY)
                    navigationSwipePanX += event.x - navigationX; navigationSwipePanY += event.y - navigationY
                    navigationX = event.x; navigationY = event.y
                }
                MotionEvent.ACTION_UP -> {
                    twoPointerRotationGesture.reset()
                    navigationSpan = 0f
                    threeFingerTapRedoGesture.cancel()
                    fingerGestures.cancel()
                    if (quickPaletteActive) {
                        quickPaletteActive = false
                        val (x, y) = windowPoint(event.rawX, event.rawY)
                        onQuickPalette(QuickPaletteContact(QuickPaletteContact.Phase.RELEASE, x, y))
                        navigationTapEligible = false
                        navigationSwipeEligible = false
                        viewportGestureActive = false
                        return true
                    }
                    if (fingerEyedropperActive) {
                        sampleEyedropperAt(inputPoint.first, inputPoint.second)
                        endEyedropperContact(picked = true)
                        navigationTapEligible = false
                        navigationSwipeEligible = false
                        viewportGestureActive = false
                        return true
                    }
                    val movedFromDown = navigationMoved || hypot(event.x - navigationDownX, event.y - navigationDownY) > navigationTouchSlop
                    if ((zoomNavigation || fingerToolContact == app.inkloom.settings.FingerTool.ZOOM) && !viewportGestureActive &&
                        hypot(event.x - navigationDownX, event.y - navigationDownY) <= navigationTouchSlop) {
                        val held = modifiers(event)
                        onViewportScale(ViewZoomDrag.tap(CanvasModifierMap.action(ToolFamily.OTHER, CanvasModifiers(ctrl = held.ctrl, alt = held.alt, space = true)),
                            ActiveCanvasPreferences.value.viewTools.zoomOut && fingerToolContact != app.inkloom.settings.FingerTool.ZOOM), navigationDownX, navigationDownY)
                    } else viewToolGestures.areaFinish(width, height, navigationTouchSlop)?.let { (dx, dy, f) -> onViewportPan(dx, dy); onViewportScale(f, width / 2f, height / 2f); invalidate() }
                    if (rotateNavigation && !movedFromDown && !viewportGestureActive && viewToolGestures.rotateTap(event.eventTime)) onViewportRotate(-viewportRotationDegrees)
                    if (navigationTapEligible && !movedFromDown && !viewportGestureActive) {
                        val link = PdfGotoLinkNavigation.hit(
                            pdfGotoLinks,
                            (inputPoint.first / width.coerceAtLeast(1)).coerceIn(0f, 1f),
                            (inputPoint.second / height.coerceAtLeast(1)).coerceIn(0f, 1f),
                        )
                        // A finger tap ends a held shape's editing too; a second tap can still undo.
                        dismissShapeEditor()
                        if (link != null) {
                            singleFingerDoubleTapUndoGesture.cancel()
                            onPdfGotoLink(link)
                        } else if (singleFingerDoubleTapUndo && singleFingerDoubleTapUndoGesture.finish(event.eventTime)) {
                            onUndoGesture()
                        }
                        performClick()
                    } else {
                        singleFingerDoubleTapUndoGesture.cancel()
                        val swipe = if (navigationSwipeEligible && !viewportGestureActive) PageSwipe.classify(event.x - navigationDownX,
                            event.y - navigationDownY, event.eventTime - navigationDownTime, width.toFloat(), resources.displayMetrics.density) else null
                        if (swipe != null) {
                            onViewportPan(-navigationSwipePanX, -navigationSwipePanY)
                            onPageSwipe(swipe == PageSwipe.Direction.NEXT)
                        }
                    }
                    navigationTapEligible = false
                    navigationSwipeEligible = false
                    stylusHandNavigationContact = false
                    viewportGestureActive = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    navigationTapEligible = false
                    navigationSwipeEligible = false
                    singleFingerDoubleTapUndoGesture.cancel(); viewToolGestures.cancel()
                    twoFingerTapUndoGesture.cancel()
                    threeFingerTapRedoGesture.cancel()
                    fingerGestures.cancel()
                    endEyedropperContact()
                    twoPointerRotationGesture.reset()
                    navigationSpan = 0f
                    stylusHandNavigationContact = false
                    viewportGestureActive = false
                    if (isStylus) {
                        releaseHeldStylusButtons()
                        lastStylusButtonState = 0
                    }
                }
            }
            return true
        }
        // Until the page's layers are put together, a contact does nothing (moving the view still works).
        if (effectiveAction == MotionEvent.ACTION_DOWN && rasterCompositeLoading) {
            pageContactRejected = true
            return true
        }
        if (pageContactRejected) {
            if (effectiveAction == MotionEvent.ACTION_UP || effectiveAction == MotionEvent.ACTION_CANCEL) pageContactRejected = false
            return true
        }
        if (effectiveAction == MotionEvent.ACTION_DOWN &&
            (inputPoint.first !in 0f..width.toFloat() || inputPoint.second !in 0f..height.toFloat())
        ) {
            // A selected frame's box handles and rotation knob work past the page edge over the pasteboard.
            if (!forceNavigation && tool == EditorTool.SELECT && frameObjectActive() &&
                frameTool.objectHit(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale())) {
                activeTool = EditorTool.SELECT
                frameTool.objectTool = true; frameObjectContact = true
                frameTool.down(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale())
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            // A tap off the page also ends a held shape's editing.
            dismissShapeEditor()
            pageContactRejected = true
            return true
        }
        if (effectiveAction == MotionEvent.ACTION_DOWN) singleFingerDoubleTapUndoGesture.cancel()
        val normalizedX = (inputPoint.first / width.coerceAtLeast(1)).coerceIn(0f, 1f)
        val normalizedY = (inputPoint.second / height.coerceAtLeast(1)).coerceIn(0f, 1f)
        var v5PaintFinishedWithDamageInvalidation = false
        when (effectiveAction) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                activeTool = resolveTool(event, eventToolType)
                contactModifierAction = MoveLayerDrag.contactAction(modifierAction(event, eventToolType), ViewToolSelection.current, ToolCursorGlyph.preferences.moveLayerKeepOriginal)
                activeInputWasStylus = isStylus
                if (activeTool in PAINT_TOOLS) {
                    currentStrokeId = java.util.UUID.randomUUID().toString()
                }
                // Freeze the screen-size conversion at contact start. A viewport update cannot
                // change an in-progress stroke/tool footprint halfway through the gesture.
                gestureBrushSize = documentBrushSize()
                gestureEraserSize = documentEraserSize()
                when (contactModifierAction) {
                    ModifierAction.BRUSH_SIZE -> {
                        sizeDragTarget = when (activeTool) {
                            EditorTool.ERASER -> SizeDragTarget.ERASER
                            EditorTool.SELECT -> SizeDragTarget.SELECTION_PEN
                            EditorTool.FRAME -> SizeDragTarget.FRAME
                            else -> SizeDragTarget.BRUSH
                        }
                        val frameFolder = frameTool.folderId?.let { id -> boundDocumentLayers?.firstOrNull { it.id == id }?.frame }
                        if (sizeDragTarget == SizeDragTarget.FRAME && frameFolder == null) { activeTool = null; return true }
                        sizeDragFrameWidth = frameFolder?.lineWidth ?: 0f
                        beginBrushSizeDrag(inputPoint.first, inputPoint.second, when (sizeDragTarget) {
                            SizeDragTarget.ERASER -> eraserWidth
                            SizeDragTarget.SELECTION_PEN -> selectionBrushSize
                            SizeDragTarget.BRUSH -> baseWidth
                            SizeDragTarget.FRAME -> sizeDragFrameWidth
                        })
                        return true
                    }
                    ModifierAction.MOVE_LAYER, ModifierAction.MOVE_LAYER_COPY -> {
                        val moveTool = ViewToolSelection.current == app.inkloom.settings.ViewToolKind.MOVE_LAYER
                        val look = ToolCursorGlyph.preferences
                        if (moveTool && look.moveLayerTarget != app.inkloom.settings.MoveLayerTarget.LAYER) {
                            moveTargetDown = inputPoint; moveTargetGuideStart = canvasGuideState
                            return true
                        }
                        // Move the object under the pen: the topmost layer drawn there becomes the one moved.
                        if (moveTool && look.moveLayerUnderPen) layerCandidatesAt(normalizedX, normalizedY).firstOrNull()
                            ?.takeIf { it != activeLayerId }?.let { picked -> activeLayerId = picked; onLayerPickCandidates(listOf(picked)) }
                        layerMoveCopies = contactModifierAction == ModifierAction.MOVE_LAYER_COPY
                        objectContact = false
                        layerMoveDrag = LayerMoveDrag(inputPoint.first, inputPoint.second, navigationTouchSlop)
                        return true
                    }
                    ModifierAction.OBJECT -> {
                        beginObjectContact(inputPoint.first, inputPoint.second, normalizedX, normalizedY)
                        return true
                    }
                    ModifierAction.SELECT_LAYER -> {
                        layerSelectDown = inputPoint.first to inputPoint.second
                        return true
                    }
                    else -> Unit
                }
                if (activeTool in setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER,
                        EditorTool.SHAPE, EditorTool.FILL, EditorTool.GRADIENT, EditorTool.SMUDGE,
                        EditorTool.LIQUIFY, EditorTool.CORRECT_LINE) &&
                    rejectLayerContentEdit(allowVector = activeTool in PAINT_TOOLS || activeTool == EditorTool.CORRECT_LINE ||
                        // Brush curves commit through vectorPaintConfiguration. Object shapes and fills do not.
                        (activeTool == EditorTool.SHAPE && (shapeFigure?.pointByPoint == true ||
                            shapeFigure == app.inkloom.document.FigureKind.CURVE)))) {
                    activeTool = null
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                if (handleShapeEditor(MotionEvent.ACTION_DOWN, inputPoint.first, inputPoint.second, canceled = false)) {
                    shapeHandleContact = true
                    return true
                }
                if (activeTool == EditorTool.FRAME) {
                    if (effectLineTool.active) effectLineTool.down(inputPoint.first, inputPoint.second)
                    else if (balloonTool.active) balloonTool.down(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale())
                    else frameTool.down(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale())
                    return true
                }
                if (activeTool == EditorTool.RULER) {
                    if (rejectRulerEdit()) { activeTool = null; parent?.requestDisallowInterceptTouchEvent(false); return true }
                    rulerTool.down(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale())
                    return true
                }
                if (beginLayerMaskGesture(event, pointerIndex, normalizedX, normalizedY)) return true
                if (activeTool == EditorTool.ERASER) {
                    if (drawShiftLine(normalizedX, normalizedY)) {
                        activeTool = null
                        parent?.requestDisallowInterceptTouchEvent(false)
                        return true
                    }
                    if (beginV5PaintGesture(event, pointerIndex, normalizedX, normalizedY)) return true
                    onPaintCapabilityRejected("This eraser configuration is not available in Paint Engine V5")
                    activeTool = null
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                if (activeTool == EditorTool.EYEDROPPER) {
                    eyedropperPreviousColor = inkColor
                    sampleEyedropperAt(inputPoint.first, inputPoint.second)
                    return true
                }
                if (activeTool == EditorTool.SELECT) {
                    // Shift, Alt and Shift+Alt choose the mode for the contour this contact starts.
                    if (v5LassoSession == null && polylineSelection.corners.isEmpty())
                        selectionModeOverride = CanvasModifierMap.selectionMode(contactModifierAction)
                    if (selectionShape == SelectionShape.OBJECT) {
                        if (frameObjectActive() && frameTool.objectHit(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale())) {
                            frameTool.objectTool = true; frameObjectContact = true
                            frameTool.down(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale())
                            return true
                        }
                        if (!beginObjectContact(normalizedX, normalizedY, adding = contactModifierAction == ModifierAction.ADD_TO_PICK)) {
                            activeTool = null
                            parent?.requestDisallowInterceptTouchEvent(false)
                        }
                        return true
                    }
                    if (selectionShape == SelectionShape.MAGIC_WAND || selectionShape == SelectionShape.SMART_BORDER) {
                        beginAutomaticSelection(normalizedX, normalizedY, event.getX(pointerIndex))
                        return true
                    }
                    if (selectionShape == SelectionShape.BRUSH && beginSelectionPenGesture(event, pointerIndex, normalizedX, normalizedY)) return true
                    if (selectionShape == SelectionShape.FREEFORM) {
                        if (isSelectionOriginHit(normalizedX, normalizedY)) {
                            commitSelectionContour()
                            activeTool = null
                            parent?.requestDisallowInterceptTouchEvent(false)
                            return true
                        }
                        if (v5LassoSession?.preview()?.points?.size == 1 &&
                            lassoLastContactWasStylus != null && lassoLastContactWasStylus != isStylus
                        ) clearLassoInput()
                        if (v5LassoSession == null) v5LassoSession = LassoSession(pageModelWidth.coerceAtLeast(1f), pageModelHeight.coerceAtLeast(1f))
                        v5LassoSession?.beginContact()
                        lassoTaps.down(inputPoint.first, inputPoint.second, event.eventTime)
                        lassoLastContactWasStylus = isStylus
                    } else if (selectionShape != SelectionShape.POLYLINE) clearLassoInput()
                    selectionMoveFrom = (inputPoint.first to inputPoint.second).takeIf { selectionTakesDragAt(normalizedX, normalizedY) }
                    // The selection pen follows rulers as a pen stroke does, deciding at the touch.
                    forgetStrokeSnaps(); penStroke.begin(width * viewportScale, viewportScale, if (selectionShape == SelectionShape.BRUSH) app.inkloom.settings.StrokeInputTool.SELECTION_PEN else app.inkloom.settings.StrokeInputTool.LASSO,
                        lassoMagnetFor(if (selectionShape == SelectionShape.FREEFORM) LassoMagnets.selectionTool() else null))
                    v5GestureStartNormalized = if (selectionShape == SelectionShape.BRUSH && followsRulers()) normalizedX to normalizedY else null
                    appendSelectionPoint(normalizedX, normalizedY)
                    invalidate(); return true
                }
                if (activeTool == EditorTool.SHAPE && shapeFigure != null) {
                    figureContact(MotionEvent.ACTION_DOWN, normalizedX, normalizedY, event.eventTime, figureConstrained(event))
                    return true
                }
                if (activeTool == EditorTool.SHAPE) {
                    val snapped = snapCanvasPoint(normalizedX, normalizedY)
                    shapeStart = ShapePoint(snapped.x, snapped.y)
                    shapeEnd = shapeStart
                    shapeFreeformPoints.clear()
                    if (shapeKind == ShapeKind.FREEFORM) appendShapePoint(normalizedX, normalizedY)
                    invalidate(); return true
                }
                if (activeTool == EditorTool.LASER) {
                    laserTrail.begin(normalizedX, normalizedY, event.eventTime)
                    invalidate()
                    return true
                }
                if (activeTool == EditorTool.FILL) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    referenceTargetOverride = referenceTarget.takeIf { contactModifierAction == ModifierAction.TOGGLE_MULTIPLE_REFERRING }
                        ?.let { CanvasModifierMap.toggledReference(it, referenceMultipleTarget) }
                    if (fillSubTool == FillSubTool.BUCKET) beginFillGesture(normalizedX, normalizedY, event.x)
                    else {
                        fillGesturePoints.clear(); penStroke.begin(width * viewportScale, viewportScale, app.inkloom.settings.StrokeInputTool.FILL,
                            lassoMagnetFor(app.inkloom.settings.LassoMagnet.toolFor(fillSubTool)))
                        fillGesturePoints += penStroke.steady(StrokePoint(normalizedX, normalizedY, event.getPressure(pointerIndex), event.eventTime))
                    }
                    invalidate()
                    return true
                }
                if (activeTool == EditorTool.GRADIENT) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    beginGradientDrag(ShapePoint(normalizedX, normalizedY))
                    return true
                }
                if ((activeTool == EditorTool.SMUDGE || activeTool == EditorTool.LIQUIFY) && rasterToolShiftLine(normalizedX, normalizedY)) {
                    activeTool = null
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                if (activeTool == EditorTool.SMUDGE) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    if (!beginSmudgeGesture(normalizedX, normalizedY)) {
                        onPaintCapabilityRejected(smudgeTipFailure ?: "Blend requires a writable Paint Engine V5 raster layer")
                        activeTool = null
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    invalidate()
                    return true
                }
                if (activeTool == EditorTool.LIQUIFY) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    liquifyFlipped = contactModifierAction == ModifierAction.FLIP_LIQUIFY
                    if (!beginLiquifyGesture(normalizedX, normalizedY, event.getPressure(pointerIndex))) {
                        onPaintCapabilityRejected("Liquify requires a writable Paint Engine V5 raster layer")
                        activeTool = null
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    invalidate()
                    return true
                }
                if (activeTool == EditorTool.CORRECT_LINE && (correctLineMode == CorrectLineMode.REMOVE_DUST || correctLineMode == CorrectLineMode.SELECT_DUST)) {
                    // Remove dust works on raster layers: the dragged area is cleaned at pen-up.
                    if (vectorContent() == null && rasterTileSurfaceFor(activeLayerId) != null) {
                        dustArea = floatArrayOf(normalizedX, normalizedY, normalizedX, normalizedY)
                        beginDustOutline(normalizedX, normalizedY)
                        invalidate()
                        return true
                    }
                    onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "消除尘埃用于栅格图层" else "Remove dust works on raster layers.")
                    activeTool = null
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                if (activeTool == EditorTool.CORRECT_LINE) {
                    if (beginVectorCorrection(normalizedX, normalizedY, event.getPressure(pointerIndex))) return true
                    onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "线条修正用于矢量图层" else "Correct line works on vector layers.")
                    activeTool = null
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                if (drawShiftLine(normalizedX, normalizedY)) {
                    activeTool = null
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                if (beginV5PaintGesture(event, pointerIndex, normalizedX, normalizedY)) return true
                onPaintCapabilityRejected("This canvas tool is not available in Paint Engine V5")
                activeTool = null
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (shapeHandleContact) { handleShapeEditor(MotionEvent.ACTION_MOVE, inputPoint.first, inputPoint.second, canceled = false); return true }
                if (activeTool == EditorTool.RULER) {
                    rulerTool.move(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat())
                    return true
                }
                if (activeTool == EditorTool.SELECT && frameObjectContact) {
                    frameTool.shift = shiftHeld(event)
                    frameTool.move(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat())
                    return true
                }
                if (activeTool == EditorTool.FRAME) {
                    if (effectLineTool.active) effectLineTool.move(inputPoint.first, inputPoint.second) else if (balloonTool.active) balloonTool.move(inputPoint.first, inputPoint.second, rulerScale()) else frameTool.move(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat())
                    return true
                }
                if (activeTool == EditorTool.SHAPE && shapeFigure != null) {
                    figureContact(MotionEvent.ACTION_MOVE, normalizedX, normalizedY, event.eventTime, figureConstrained(event))
                    return true
                }
                if (layerMaskGesture != null) {
                    appendLayerMaskGesture(event, pointerIndex, normalizedX, normalizedY)
                    return true
                }
                if (vectorCorrection != null) { appendVectorCorrection(event, pointerIndex); return true }
                dustArea?.let { area -> area[2] = normalizedX; area[3] = normalizedY; addDustOutline(normalizedX, normalizedY); invalidate(); return true }
                if (appendV5PaintGesture(event, pointerIndex)) return true
                if (activeTool == EditorTool.FILL) {
                    if (fillSubTool == FillSubTool.BUCKET) extendFillGesture(normalizedX, normalizedY)
                    else {
                        for (index in 0 until event.historySize) fillGesturePoints += penStroke.steady(StrokePoint(
                            event.getHistoricalX(pointerIndex, index) / width.coerceAtLeast(1),
                            event.getHistoricalY(pointerIndex, index) / height.coerceAtLeast(1),
                            event.getHistoricalPressure(pointerIndex, index),
                            event.getHistoricalEventTime(index),
                        ))
                        fillGesturePoints += penStroke.steady(StrokePoint(normalizedX, normalizedY, event.getPressure(pointerIndex), event.eventTime))
                        invalidate()
                    }
                }
                else if (activeTool == EditorTool.GRADIENT) {
                    extendGradientDrag(ShapePoint(normalizedX, normalizedY))
                }
                else if (activeTool == EditorTool.SMUDGE) {
                    appendRasterToolEvent(event, pointerIndex, terminal = false)
                    v5PaintFinishedWithDamageInvalidation = true
                }
                else if (activeTool == EditorTool.LIQUIFY) {
                    appendRasterToolEvent(event, pointerIndex, terminal = false)
                    v5PaintFinishedWithDamageInvalidation = true
                }
                else if (activeTool == EditorTool.EYEDROPPER) {
                    sampleEyedropperAt(inputPoint.first, inputPoint.second)
                }
                else if (activeTool == EditorTool.SELECT) {
                    if (objectArea.active) { objectArea.move(normalizedX, normalizedY); invalidate(); return true }
                    if (vectorLinePicker.dragging) {
                        vectorObjectPoint(normalizedX, normalizedY)?.let { (x, y) -> vectorLinePicker.move(x, y) }
                        invalidate()
                        return true
                    }
                    if (automaticSelectionDraft != null) {
                        updateAutomaticSelection(event.getX(pointerIndex))
                        return true
                    }
                    selectionMoveFrom?.let { from ->
                        if (hypot(inputPoint.first - from.first, inputPoint.second - from.second) * viewportScale < dragStartSlopPx()) return true
                        selectionMoveFrom = null
                        dragSelectedContent(from, inputPoint)
                        return true
                    }
                    if (selectionShape.tracesPath) {
                        for (i in 0 until event.historySize) historicalCanvasPoint(event, pointerIndex, i).let { point ->
                            appendSelectionPoint(point.first / width.coerceAtLeast(1), point.second / height.coerceAtLeast(1))
                        }
                    }
                    appendSelectionPoint(normalizedX, normalizedY)
                }
                else if (activeTool == EditorTool.SHAPE) {
                    if (shapeKind == ShapeKind.FREEFORM) {
                        for (i in 0 until event.historySize) historicalCanvasPoint(event, pointerIndex, i).let { point -> appendShapePoint(point.first / width.coerceAtLeast(1), point.second / height.coerceAtLeast(1)) }
                        appendShapePoint(normalizedX, normalizedY)
                        shapeFreeformLastMoveAt = event.eventTime
                    } else {
                        val angled = ShapeGeometry.snapEnd(shapeStart ?: ShapePoint(normalizedX, normalizedY), ShapePoint(normalizedX, normalizedY), pageModelWidth, pageModelHeight)
                        val snapped = snapCanvasPoint(angled.x, angled.y)
                        shapeEnd = ShapePoint(snapped.x, snapped.y)
                    }
                }
                else if (activeTool == EditorTool.LASER) {
                    for (i in 0 until event.historySize) historicalCanvasPoint(event, pointerIndex, i).let { point -> laserTrail.append(
                        point.first / width.coerceAtLeast(1),
                        point.second / height.coerceAtLeast(1),
                        event.getHistoricalEventTime(i),
                    ) }
                    laserTrail.append(normalizedX, normalizedY, event.eventTime)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val contactCanceled = event.actionMasked == MotionEvent.ACTION_CANCEL ||
                    android.os.Build.VERSION.SDK_INT >= 33 && event.flags and MotionEvent.FLAG_CANCELED != 0
                if (shapeHandleContact) {
                    shapeHandleContact = false
                    handleShapeEditor(MotionEvent.ACTION_UP, inputPoint.first, inputPoint.second, canceled = contactCanceled)
                    endContact()
                    return true
                }
                if (activeTool == EditorTool.SHAPE && shapeFigure != null) {
                    figureContact(if (contactCanceled) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, normalizedX, normalizedY, event.eventTime,
                        figureConstrained(event))
                    endContact()
                    return true
                }
                if (activeTool == EditorTool.SELECT && frameObjectContact) {
                    frameObjectContact = false
                    frameTool.shift = shiftHeld(event)
                    if (contactCanceled) frameTool.cancel() else frameTool.up(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale())
                    endContact()
                    return true
                }
                if (activeTool == EditorTool.FRAME) {
                    if (effectLineTool.active) { if (contactCanceled) effectLineTool.cancel() else effectLineTool.up(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale()) }
                    else if (balloonTool.active) { if (contactCanceled) balloonTool.cancel() else balloonTool.up(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale()) }
                    else if (contactCanceled) frameTool.cancel()
                    else frameTool.up(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale())
                    endContact()
                    return true
                }
                if (activeTool == EditorTool.RULER) {
                    if (contactCanceled) rulerTool.cancel()
                    else rulerTool.up(inputPoint.first, inputPoint.second, width.toFloat(), height.toFloat(), rulerScale(), event.eventTime)
                    endContact()
                    return true
                }
                if (layerMaskGesture != null) {
                    if (contactCanceled) cancelLayerMaskGesture()
                    else finishLayerMaskGesture(event, pointerIndex, normalizedX, normalizedY)
                    flushDeferredStylusButtonReleases()
                    endContact()
                    return true
                }
                stopContinuousPlot()
                if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                if (contactCanceled) {
                    resetDrawAndHold()
                    v5StrokeController.cancel()
                    v5RejectedContact = false
                    StrokeTrace.abandon(currentStrokeId)
                    pendingMaterialBarrierSequence = null
                    if (activeTool == EditorTool.LASER) laserTrail.cancelActive()
                    if (activeTool == EditorTool.FILL) cancelFillGesture()
                    if (activeTool == EditorTool.GRADIENT) cancelGradientDrag()
                    if (activeTool == EditorTool.SMUDGE) cancelSmudgeGesture()
                    if (activeTool == EditorTool.LIQUIFY) cancelLiquifyGesture()
                    if (vectorCorrection != null) { vectorCorrection = null; invalidate() }
                    if (dustArea != null) { dustArea = null; dustOutline = null; invalidate() }
                    if ((activeTool == EditorTool.SMUDGE || activeTool == EditorTool.LIQUIFY)) {
                        v5PaintFinishedWithDamageInvalidation = true
                    }
                    shapeStart = null; shapeEnd = null; shapeFreeformPoints.clear()
                    cancelRasterSelectionTransform()
                    finishAutomaticSelection(false)
                    if (selectionShape == SelectionShape.FREEFORM && v5LassoSession != null) {
                        v5LassoSession?.cancelContact()
                        v5LassoSession?.let { syncLassoPreview(it.preview()) }
                    } else if (selectionShape == SelectionShape.POLYLINE) polylineSelection = polylineSelection.withoutHover()
                    else clearLassoInput()
                } else if (dustArea != null) {
                    finishDustArea(normalizedX, normalizedY)
                } else if (vectorCorrection != null) {
                    finishVectorCorrection(normalizedX, normalizedY, event.getPressure(pointerIndex))
                } else if (finishV5PaintGesture(event, pointerIndex, normalizedX, normalizedY)) {
                    if (activeTool in CanvasModifierKeys.STRAIGHT_LINE_TOOLS) lastPaintEnd = PaintEnd(activeLayerId, normalizedX, normalizedY)
                    // Publishing already invalidated the exact document-space damage. A second
                    // full-view invalidation here made every immutable backdrop tile participate
                    // in the pen-up frame and looked like old ink briefly "refreshed".
                    v5PaintFinishedWithDamageInvalidation = true
                } else if (activeTool == EditorTool.FILL) {
                    if (fillSubTool == FillSubTool.BUCKET) commitFillGesture() else {
                        fillGesturePoints += penStroke.steady(StrokePoint(normalizedX, normalizedY, event.getPressure(pointerIndex), event.eventTime))
                        commitManualFillGesture()
                    }
                    parent?.requestDisallowInterceptTouchEvent(false)
                } else if (activeTool == EditorTool.GRADIENT) {
                    endGradientDrag()
                    parent?.requestDisallowInterceptTouchEvent(false)
                } else if (activeTool == EditorTool.SMUDGE) {
                    appendRasterToolEvent(event, pointerIndex, terminal = true)
                    flushSmudgeFrame()
                    commitSmudgeGesture()
                    lastPaintEnd = PaintEnd(activeLayerId, normalizedX, normalizedY)
                    v5PaintFinishedWithDamageInvalidation = true
                    parent?.requestDisallowInterceptTouchEvent(false)
                } else if (activeTool == EditorTool.LIQUIFY) {
                    appendRasterToolEvent(event, pointerIndex, terminal = true)
                    flushLiquifyFrame()
                    finishLiquifyGesture()
                    lastPaintEnd = PaintEnd(activeLayerId, normalizedX, normalizedY)
                    v5PaintFinishedWithDamageInvalidation = true
                    parent?.requestDisallowInterceptTouchEvent(false)
                } else if (activeTool == EditorTool.EYEDROPPER) {
                    sampleEyedropperAt(inputPoint.first, inputPoint.second)
                    endEyedropperContact(picked = true)
                } else if (activeTool == EditorTool.SELECT) {
                    if (objectArea.active) { if (!objectArea.finish(normalizedX, normalizedY) && ObjectLayerRules.objectTakes(activeLayerId)) pickVectorLine(normalizedX, normalizedY, false); invalidate() } else if (vectorLinePicker.dragging) finishObjectContact(normalizedX, normalizedY)
                    else if (selectionShape == SelectionShape.SMART_BORDER || selectionShape == SelectionShape.MAGIC_WAND) {
                        updateAutomaticSelection(event.getX(pointerIndex))
                        finishAutomaticSelection(true)
                    } else if (selectionShape == SelectionShape.FREEFORM) {
                        appendSelectionPoint(normalizedX, normalizedY)
                        v5LassoSession?.endContact()
                        val slop = 12f * resources.displayMetrics.density / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
                        val closes = lassoTaps.up(inputPoint.first, inputPoint.second, event.eventTime, slop) && (v5LassoSession?.preview()?.points?.size ?: 0) >= 3
                        if (!lassoMultipleInput || closes || isSelectionOriginHit(normalizedX, normalizedY)) commitSelectionContour()
                        noteSelectionContour()
                    } else if (selectionShape == SelectionShape.POLYLINE) {
                        tapPolyline(normalizedX, normalizedY, event.eventTime)
                    } else {
                        appendSelectionPoint(normalizedX, normalizedY)
                        if (selectionShape == SelectionShape.SHRINK) selectShrunkToContent(lassoPoints.toList())
                        else selectionPolygon().let { outline -> if (!marqueeTurn.hold(app.inkloom.settings.FigureInputTool.SELECTION_MARQUEE, outline.takeIf { selectionShape == SelectionShape.RECTANGLE || selectionShape == SelectionShape.ELLIPSE }.orEmpty(), pageModelWidth, pageModelHeight, ::selectWithLasso)) selectWithLasso(outline) }
                    }
                    if (selectionShape != SelectionShape.FREEFORM && selectionShape != SelectionShape.POLYLINE) clearLassoInput()
                } else if (activeTool == EditorTool.SHAPE && pixelArt) {
                    if (shapeKind == ShapeKind.FREEFORM) appendShapePoint(normalizedX, normalizedY)
                    stampPixelShape()
                    shapeStart = null; shapeEnd = null; shapeFreeformPoints.clear(); shapeFreeformLastMoveAt = 0L
                } else if (activeTool == EditorTool.SHAPE) {
                    var quickShape = false
                    val shape = if (shapeKind == ShapeKind.FREEFORM) {
                        appendShapePoint(normalizedX, normalizedY)
                        // QuickShape: when the freehand gesture ends with a brief hold,
                        // snap the rough path to a perfect line/rectangle/ellipse.
                        val held = shapeFreeformLastMoveAt > 0L && event.eventTime - shapeFreeformLastMoveAt >= QUICKSHAPE_HOLD_MS
                        val recognized = if (held) ShapeGeometry.quickShape(shapeFreeformPoints, pageModelWidth, pageModelHeight, inkColor.toUInt().toLong(), gestureBrushSize) else null
                        quickShape = recognized != null
                        recognized ?: ShapeGeometry.createFreeform(shapeFreeformPoints, pageModelWidth, pageModelHeight, inkColor.toUInt().toLong(), gestureBrushSize)
                    } else {
                        val start = shapeStart
                        val end = shapeEnd
                        if (start != null && end != null) ShapeGeometry.create(shapeKind, start, end, pageModelWidth, pageModelHeight, inkColor.toUInt().toLong(), gestureBrushSize) else null
                    }
                    shape?.copy(layerId = activeLayerId)?.let { committed ->
                        if (quickShape) (onQuickShapeCommitted ?: onShapeCommitted)(committed)
                        else onShapeCommitted(committed)
                    }
                    shapeStart = null; shapeEnd = null; shapeFreeformPoints.clear(); shapeFreeformLastMoveAt = 0L
                } else if (activeTool == EditorTool.LASER) {
                    laserTrail.append(normalizedX, normalizedY, event.eventTime)
                    laserTrail.end()
                }
                endContact()
            }
        }
        if (isStylus && event.actionMasked == MotionEvent.ACTION_CANCEL) {
            releaseHeldStylusButtons()
            lastStylusButtonState = 0
        }
        if (!v5PaintFinishedWithDamageInvalidation) postInvalidateOnAnimation()
        return true
    }

    private fun sampleRenderedColor(x: Float, y: Float): Int? {
        val availableLayers = layerOrder.ifEmpty {
            (rasterLayerTileSurfaces.keys + layerElementBitmaps.keys).distinct()
        }.toSet()
        val referenced = ActiveCanvasPreferences.value.eyedropper.referenced(when (eyedropperReferenceTarget) {
            ReferenceTarget.ALL_VISIBLE -> null
            ReferenceTarget.ACTIVE_LAYER -> setOf(activeLayerId).intersect(availableLayers)
            else -> ReferenceLayerGroups.ids(eyedropperReferenceTarget, referenceLayerIds, activeLayerId, boundDocumentLayers).intersect(availableLayers)
        }, availableLayers, draftLayerIds, protectedLayerIds)
        if (referenced != null && referenced.isEmpty()) return null
        // Average color: a square of the drawing around the pen, its colours averaged.
        val look = ToolCursorGlyph.preferences
        val side = if (!look.eyedropperAverage) 1 else (look.eyedropperRange * width / pageModelWidth.coerceAtLeast(1f) + .5f).toInt().coerceIn(1, 64)
        val sampleBitmap = if (side == 1) colorSampleBitmap else Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        sampleBitmap.eraseColor(Color.TRANSPARENT)
        val sampleCanvas = Canvas(sampleBitmap)
        val half = if (side == 1) 0f else side / 2f
        sampleCanvas.translate(half - x.coerceIn(0f, (width - 1).coerceAtLeast(0).toFloat()), half - y.coerceIn(0f, (height - 1).coerceAtLeast(0).toFloat()))
        synchronized(renderLock) {
            drawPageContent(sampleCanvas, includeInteractionOverlays = false,
                referencedLayerIds = referenced,
                includePageBackground = eyedropperReferenceTarget == ReferenceTarget.ALL_VISIBLE && eyedropperIncludePaper)
        }
        if (side == 1) return RenderedColorSampling.pick(colorSampleBitmap.getPixel(0, 0))
        val pixels = IntArray(side * side).also { sampleBitmap.getPixels(it, 0, side, 0, 0, side, side) }
        sampleBitmap.recycle()
        return RenderedColorSampling.pick(RenderedColorSampling.average(pixels))
    }

    private fun beginBrushSizeDrag(x: Float, y: Float, startSize: Float) {
        brushSizeDragActive = true
        brushSizeDragStartX = x
        brushSizeDragStartY = y
        brushSizeDragStartSize = app.inkloom.document.BrushSizeLimits.clamp(startSize)
        brushSizeDragCurrentSize = brushSizeDragStartSize
        brushSizeDragPreviewX = x
        brushSizeDragPreviewY = y
        invalidate()
    }

    private fun updateBrushSizeDrag(x: Float, y: Float) {
        // Preferences > Tool: from the current size, or (off) the drag's length is the shape's radius.
        brushSizeDragCurrentSize = if (ActiveCanvasPreferences.value.tool.sizeDragFromCurrent) BrushSizeDrag.resolve(brushSizeDragStartSize, x - brushSizeDragStartX)
            else sizeForRadius(hypot(x - brushSizeDragStartX, y - brushSizeDragStartY))
        brushSizeDragPreviewX = x
        brushSizeDragPreviewY = y
        applySizeDrag(brushSizeDragCurrentSize)
        invalidate()
    }

    /** Gives the dragged size to what the drag is sizing: the brush, the eraser or the selection pen. */
    private fun applySizeDrag(size: Float) = when (sizeDragTarget) {
        SizeDragTarget.ERASER -> { eraserWidth = size; onBrushSizeAdjusted(size) }
        SizeDragTarget.SELECTION_PEN -> { selectionBrushSize = size.coerceIn(4f, 300f); onSelectionBrushSizeAdjusted(selectionBrushSize) }
        SizeDragTarget.BRUSH -> { baseWidth = size; onBrushSizeAdjusted(size) }
        SizeDragTarget.FRAME -> sizeDragFrameWidth = size.coerceIn(.5f, 60f)
    }

    private fun finishBrushSizeDrag(cancelled: Boolean) {
        if (cancelled) applySizeDrag(brushSizeDragStartSize)
        else if (sizeDragTarget == SizeDragTarget.FRAME) frameTool.folderId?.let { onFrameLineWidthAdjusted(it, sizeDragFrameWidth) }
        brushSizeDragActive = false
        activeTool = null
        activeInputWasStylus = false
        parent?.requestDisallowInterceptTouchEvent(false)
        invalidate()
    }

    /** A fill in the transparent colour previews in grey, as an erasing fill does. */
    private fun fillPreviewColor(): Int =
        if (app.inkloom.color.TransparentInk.isTransparent(inkColor)) Color.argb(90, 128, 128, 128) else inkColor

    private fun drawFillPreview(canvas: Canvas) {
        val mask = fillPreviewMask
        if (mask == null) {
            if (fillGesturePoints.size < 2) return
            lassoPath.reset()
            lassoPath.moveTo(fillGesturePoints.first().x * width, fillGesturePoints.first().y * height)
            fillGesturePoints.drop(1).forEach { lassoPath.lineTo(it.x * width, it.y * height) }
            val erasing = fillSubTool.erases || app.inkloom.color.TransparentInk.isTransparent(inkColor)
            paint.color = if (erasing) Color.GRAY else inkColor
            paint.alpha = if (erasing) 90 else (inkOpacity * 150f).toInt().coerceIn(0, 255)
            paint.style = if (fillSubTool == FillSubTool.LEFTOVER_PEN) Paint.Style.STROKE else Paint.Style.FILL
            paint.strokeWidth = gestureBrushSize.coerceAtLeast(.1f) * width / pageModelWidth.coerceAtLeast(1f)
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            if (fillSubTool != FillSubTool.LEFTOVER_PEN) lassoPath.close()
            canvas.drawPath(lassoPath, paint)
            if (fillSubTool == FillSubTool.LASSO_EDGE) {
                paint.style = Paint.Style.STROKE
                paint.color = secondaryInkColor
                paint.alpha = (inkOpacity * 200f).toInt().coerceIn(0, 255)
                canvas.drawPath(lassoPath, paint)
            }
            paint.alpha = 255
            return
        }
        if (fillPreviewWidth <= 0f || fillPreviewHeight <= 0f) return
        fillPreviewPaint.colorFilter = PorterDuffColorFilter(fillPreviewColor(), PorterDuff.Mode.SRC_IN)
        fillPreviewPaint.alpha = (inkOpacity * 255f).toInt().coerceIn(0, 255)
        fillPreviewPaint.isFilterBitmap = fillSmooth
        backgroundDestination.set(
            (fillPreviewLeft * width).toInt(),
            (fillPreviewTop * height).toInt(),
            ((fillPreviewLeft + fillPreviewWidth) * width).toInt(),
            ((fillPreviewTop + fillPreviewHeight) * height).toInt(),
        )
        canvas.drawBitmap(mask, null, backgroundDestination, fillPreviewPaint)
    }

    /** Specify by size on screen: the brush's own setting in Brush Studio, else its record's. */
    private val sizeOnScreen: Boolean get() = compiledBrushProgramV5?.preset?.tip?.sizeOnScreen ?: brushSizeSyncViewScale

    private fun documentBrushSize(authoredSize: Float = baseWidth): Float =
        // A size on screen follows the page as it is shown, however far it has grown.
        ScreenBrushSize.documentSize(authoredSize, viewportScale, sizeOnScreen) * if (sizeOnScreen) brushUnits / REFERENCE_WIDTH else 1f

    /** The authored size whose shape has [radius] in view pixels, as the size preview draws it. */
    private fun sizeForRadius(radius: Float): Float {
        val perUnit = (if (activeTool == EditorTool.ERASER) documentEraserSize(1f) else documentBrushSize(1f)).coerceAtLeast(1e-4f)
        return (2f * radius * brushUnits / width.coerceAtLeast(1) / perUnit).coerceIn(.5f, 400f)
    }

    /** [size]'s brush shape diameter on screen, for the size shape at the canvas centre. */
    fun brushDiameterOnScreen(size: Float): Float =
        (if (activeTool == EditorTool.ERASER) documentEraserSize(size) else documentBrushSize(size)) * width.coerceAtLeast(1) / brushUnits * viewportScale

    private fun documentEraserSize(authoredSize: Float = eraserWidth): Float = documentBrushSize(authoredSize)

    private fun drawBrushSizePreview(canvas: Canvas) {
        if (!brushSizeDragActive) return
        val documentSize = if (activeTool == EditorTool.ERASER) documentEraserSize(brushSizeDragCurrentSize) else documentBrushSize(brushSizeDragCurrentSize)
        val radius = (documentSize * width.coerceAtLeast(1) / brushUnits / 2f).coerceAtLeast(3f / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE))
        brushSizePreviewPaint.strokeWidth = 4f
        brushSizePreviewPaint.color = Color.WHITE
        canvas.drawCircle(brushSizeDragPreviewX, brushSizeDragPreviewY, radius, brushSizePreviewPaint)
        brushSizePreviewPaint.strokeWidth = 2f
        brushSizePreviewPaint.color = Color.BLACK
        canvas.drawCircle(brushSizeDragPreviewX, brushSizeDragPreviewY, radius, brushSizePreviewPaint)
        val label = if (brushSizeDragCurrentSize < 10f) "%.1f".format(brushSizeDragCurrentSize) else brushSizeDragCurrentSize.toInt().toString()
        brushSizePreviewTextPaint.style = Paint.Style.FILL
        brushSizePreviewTextPaint.color = Color.WHITE
        canvas.drawText(label, brushSizeDragPreviewX + radius + 14f, brushSizeDragPreviewY - 6f, brushSizePreviewTextPaint)
        brushSizePreviewTextPaint.color = Color.BLACK
        canvas.drawText(label, brushSizeDragPreviewX + radius + 12f, brushSizeDragPreviewY - 8f, brushSizePreviewTextPaint)
    }

    private fun updateShiftLinePreview(event: MotionEvent, toolType: Int, point: Pair<Float, Float>) {
        val start = lastPaintEnd?.takeIf {
            ActiveCanvasPreferences.value.tool.shiftLinePreview && it.layerId == activeLayerId &&
                baseTool(event, toolType) in CanvasModifierKeys.STRAIGHT_LINE_TOOLS &&
                modifierAction(event, toolType) == ModifierAction.STRAIGHT_LINE
        }
        val next = start?.let { point }
        if (next == null && shiftLinePreviewEnd == null) return
        shiftLinePreviewEnd = next
        postInvalidateOnAnimation()
    }

    private fun drawShiftLinePreview(canvas: Canvas) {
        val end = shiftLinePreviewEnd ?: return
        val start = lastPaintEnd?.takeIf { it.layerId == activeLayerId } ?: return
        val zoom = viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
        val sx = start.x * width; val sy = start.y * height
        brushSizePreviewPaint.strokeWidth = 3f / zoom
        brushSizePreviewPaint.color = Color.WHITE
        canvas.drawLine(sx, sy, end.first, end.second, brushSizePreviewPaint)
        brushSizePreviewPaint.strokeWidth = 1.2f / zoom
        brushSizePreviewPaint.color = Color.BLACK
        canvas.drawLine(sx, sy, end.first, end.second, brushSizePreviewPaint)
    }

    private fun drawStylusHoverCursor(canvas: Canvas) {
        if (externalHoverCursor || !hoverCursorVisible || brushSizeDragActive) return
        if (toolCursorGlyph.draw(canvas, hoverToolCode, hoverCursorX, hoverCursorY, resources.displayMetrics.density / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE))) return
        val footprint = hoverCursorFootprint()
        val zoom = viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
        val radiusX = (footprint.first / 2f).coerceAtLeast(1.5f / zoom)
        val radiusY = (footprint.second / 2f).coerceAtLeast(1.5f / zoom)
        val checkpoint = canvas.save()
        canvas.rotate(hoverCursorPageRotation(), hoverCursorX, hoverCursorY)
        hoverCursorPaint.strokeWidth = 3.5f / zoom
        hoverCursorPaint.color = Color.WHITE
        hoverCursorPaint.alpha = 235
        canvas.drawOval(hoverCursorX - radiusX, hoverCursorY - radiusY, hoverCursorX + radiusX, hoverCursorY + radiusY, hoverCursorPaint)
        hoverCursorPaint.strokeWidth = 1.5f / zoom
        hoverCursorPaint.color = Color.BLACK
        hoverCursorPaint.alpha = 235
        canvas.drawOval(hoverCursorX - radiusX, hoverCursorY - radiusY, hoverCursorX + radiusX, hoverCursorY + radiusY, hoverCursorPaint)
        canvas.restoreToCount(checkpoint)
        drawSmallCursorOrigin(canvas, footprint.first * zoom, footprint.second * zoom, zoom)
    }

    /** The full-viewport proxy owns the visible cursor in the editor. Do not invalidate the
     * expensive stable page beneath it for every hover/contact packet. */
    private fun invalidateInternalHoverCursor() {
        if (!externalHoverCursor) postInvalidateOnAnimation()
    }

    internal fun hoverCursorSnapshot(): FloatArray {
        val footprint = hoverCursorFootprint()
        val cursorProgram = hoverCursorV5Program()
        val rotation = cursorProgram?.tip?.rotationDegrees ?: 0f
        val followStylus = cursorProgram?.let(::v5CursorFollowsStylus) == true
        val followStroke = cursorProgram?.let(::v5CursorFollowsStroke) == true
        return floatArrayOf(
            if (hoverCursorVisible) 1f else 0f,
            hoverCursorX,
            hoverCursorY,
            footprint.first,
            footprint.second,
            BrushCursorGeometry.fixedScreenRotation(rotation, viewportRotationDegrees, orientToScreen = false),
            if (followStylus) 1f else 0f,
            if (followStroke) 1f else 0f,
            hoverToolCode.toFloat(),
        )
    }

    /** The cursor follows the raw stylus contact, never the stabilized/modelled tail. This is the
     * same no-delay contract as professional drawing applications: stabilization may trail, but
     * the physical pen location must remain truthful. */
    private fun updateContactCursor(event: MotionEvent, pointerIndex: Int, isStylus: Boolean) {
        if (!isStylus) return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val cursorTool = resolveTool(event, event.getToolType(pointerIndex))
                hoverToolCode = ToolCursorGlyph.code(cursorTool)
                if (hoverToolCode == 0 && cursorTool !in BRUSH_CURSOR_TOOLS) return
                val point = canvasPoint(event, pointerIndex)
                updateHoverCursorPacket(
                    x = point.first,
                    y = point.second,
                    pressure = event.getPressure(pointerIndex).takeIf { it.isFinite() && it > 0f }?.coerceIn(0f, 1f) ?: 1f,
                    tilt = event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex),
                    orientationRadians = event.getOrientation(pointerIndex),
                    usesEraser = cursorTool == EditorTool.ERASER,
                    resetDirection = (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) || !hoverCursorVisible,
                    drawing = true,
                )
                invalidateInternalHoverCursor()
            }
            MotionEvent.ACTION_CANCEL -> {
                hoverCursorVisible = false
                invalidateInternalHoverCursor()
            }
        }
    }

    private fun hoverCursorFootprint(): Pair<Float, Float> {
        val scale = width.coerceAtLeast(1) / brushUnits
        val calibratedPressure = PressureCalibration.apply(
            hoverCursorPressure,
            pressureMinimumInput,
            pressureMaximumInput,
            pressureSensitivity,
            pressureResponseCurve,
        )
        val cursorProgram = hoverCursorV5Program()
        if (cursorProgram != null) {
            val pressure = PressureResponse(
                cursorProgram.pressure.widthEnabled,
                cursorProgram.pressure.widthMinimum,
                cursorProgram.pressure.widthCurve.map { it.x to it.y },
            ).evaluate(calibratedPressure)
            val tilt = TiltResponse(
                cursorProgram.tilt.widthEnabled,
                cursorProgram.tilt.widthMinimum,
                cursorProgram.tilt.widthStart,
                cursorProgram.tilt.widthCurve.map { it.x to it.y },
                cursorProgram.tilt.sizeMaximum,
            ).evaluate(hoverCursorTilt)
            // A paint brush erasing with the transparent colour keeps the brush size.
            val authoredDiameter = if (cursorProgram.output == BrushOutputV5.ERASE &&
                (tool == EditorTool.ERASER || hoverCursorUsesEraser)) documentEraserSize() else documentBrushSize()
            val diameter = authoredDiameter.coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) * scale * pressure * tilt
            val mask = cursorProgram.tip.tipTexture?.assetPaths?.firstOrNull()?.let { path ->
                v5BrushTipMasks.resolve(programTipRequest(cursorProgram, path))
            }
            val stamped = mask != null || cursorProgram.backend == RenderBackendV5.ASSET_STAMP
            val footprint = if (stamped) {
                BrushCursorGeometry.stampFootprint(
                    diameter = diameter,
                    tipWidth = mask?.width,
                    tipHeight = mask?.height,
                    roundness = cursorProgram.tip.aspect,
                )
            } else {
                app.inkloom.document.BrushCursorFootprint(diameter, diameter)
            }
            return footprint.width to footprint.height
        }
        if (hoverCursorUsesEraser) {
            val pressure = if (eraserPressureSize) calibratedPressure.coerceIn(.15f, 1f) else 1f
            val diameter = documentEraserSize().coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) * scale * pressure
            val tip = activeEraserCursorTip(eraserTipAssetPath)
            val footprint = BrushCursorGeometry.footprint(
                diameter = diameter,
                tipWidth = tip?.width,
                tipHeight = tip?.height,
                thickness = 1f,
                thicknessVertical = false,
            )
            return footprint.width to footprint.height
        }
        // Non-paint tools do not own brush-preset material. Their cursor is an explicit round
        // tool-size indicator, never a reconstruction from stale paint fields.
        val diameter = documentBrushSize().coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) * scale
        return diameter to diameter
    }

    private fun activeEraserCursorTip(path: String?): BrushTipMask? {
        path ?: return null
        return v5BrushTipMasks.resolve(v5EraserTipRequest(path))
    }

    private fun updateHoverCursorPacket(
        x: Float,
        y: Float,
        pressure: Float,
        tilt: Float,
        orientationRadians: Float,
        usesEraser: Boolean,
        resetDirection: Boolean,
        drawing: Boolean = false,
    ) {
        // A hovering pen gives the cursor no direction (the tip shows at its own angle
        // before a stroke); a drawing one turns it by the stroke's direction, measured past tremor.
        if (resetDirection || !drawing) hoverCursorDirection.reset()
        if (resetDirection) { hoverCursorOrientationFilter.reset(); hoverCursorTiltFilter.reset() }
        val direction = if (drawing) hoverCursorDirection.update(x, y) else null
        hoverCursorHasDirection = direction != null
        hoverCursorDirectionDegrees = direction ?: 0f
        hoverCursorLastX = x
        hoverCursorLastY = y; PenPagePosition.update(x, y, width, height)
        hoverCursorX = x
        hoverCursorY = y
        hoverCursorUsesEraser = usesEraser
        hoverCursorPressure = pressure
        // A still hand gives a still cursor: orientation and tilt are eased past a small dead zone.
        hoverCursorTilt = hoverCursorTiltFilter.update(tilt.takeIf(Float::isFinite)?.coerceIn(0f, (Math.PI / 2.0).toFloat()) ?: 0f)
        hoverCursorOrientationRadians = Math.toRadians(hoverCursorOrientationFilter.update(
            Math.toDegrees((orientationRadians.takeIf(Float::isFinite) ?: 0f).toDouble()).toFloat()).toDouble()).toFloat()
        hoverCursorVisible = true
    }

    private val hoverCursorDirection = app.inkloom.document.StrokeDirectionTracker()
    private val hoverCursorOrientationFilter = app.inkloom.document.CursorAngleFilter()
    private val hoverCursorTiltFilter = app.inkloom.document.CursorValueFilter(deadZone = .05f)

    private fun hoverCursorPageRotation(): Float {
        val cursorProgram = hoverCursorV5Program()
        val fixed = cursorProgram?.tip?.rotationDegrees ?: 0f
        val dynamic = when {
            cursorProgram?.let(::v5CursorFollowsStylus) == true -> Math.toDegrees(hoverCursorOrientationRadians.toDouble()).toFloat()
            cursorProgram?.let(::v5CursorFollowsStroke) == true && hoverCursorHasDirection -> hoverCursorDirectionDegrees
            else -> 0f
        }
        return BrushCursorGeometry.normalizeDegrees(fixed, dynamic)
    }

    /** Selected paint and brush-shaped erasers share the exact immutable V5 program used by the
     * renderer. A physical pen-tail eraser deliberately uses the independent default eraser. */
    private fun hoverCursorV5Program(): CompiledBrushProgramV5? = compiledBrushProgramV5?.takeIf { program ->
        !hoverCursorUsesEraser || program.output == BrushOutputV5.ERASE
    }

    private fun v5CursorFollowsStylus(program: CompiledBrushProgramV5): Boolean =
        program.stamp?.followStylusOrientation == true || program.stamp?.spray?.followStylusOrientation == true

    private fun v5CursorFollowsStroke(program: CompiledBrushProgramV5): Boolean =
        program.stamp?.followStrokeDirection == true || program.stamp?.spray?.followStrokeDirection == true

    private fun drawSmallCursorOrigin(canvas: Canvas, screenWidth: Float, screenHeight: Float, zoom: Float) =
        ToolCursorGlyph.drawSmallMark(canvas, hoverCursorPaint, hoverCursorX, hoverCursorY, screenWidth, screenHeight,
            hoverCursorPageRotation(), 1f / zoom, resources.displayMetrics.density)

    fun notifyHoverCursorStyleChanged() {
        if (hoverCursorVisible) invalidateInternalHoverCursor()
        onHoverCursorStyleChanged?.invoke()
    }

    private fun MotionEvent.centroid(): Pair<Float, Float> {
        var x = 0f
        var y = 0f
        for (index in 0 until pointerCount) {
            x += getX(index)
            y += getY(index)
        }
        return x / pointerCount.coerceAtLeast(1) to y / pointerCount.coerceAtLeast(1)
    }

    private fun MotionEvent.localSpan(): Float {
        if (pointerCount < 2) return 0f
        return hypot(getX(1) - getX(0), getY(1) - getY(0))
    }

    private fun MotionEvent.stylusPointerIndex(preferredPointerId: Int = MotionEvent.INVALID_POINTER_ID): Int {
        if (preferredPointerId != MotionEvent.INVALID_POINTER_ID) {
            val preferred = findPointerIndex(preferredPointerId)
            if (preferred >= 0 && getToolType(preferred) in STYLUS_TOOL_TYPES) return preferred
        }
        val action = actionIndex.coerceIn(0, pointerCount - 1)
        if (getToolType(action) in STYLUS_TOOL_TYPES) return action
        return (0 until pointerCount).firstOrNull { getToolType(it) in STYLUS_TOOL_TYPES } ?: -1
    }

    /** A Text tool tap (from and to the same) or drag, in 0..1 of the page: a text box opens there, or as the Drag says. */
    var onTextPlacement: ((Float, Float, Float, Float) -> Unit)? = null
    private var textTapStart: Pair<Float, Float>? = null

    /** The Text tool: one pointer that lifts near where it went down places text there; more pointers leave it. */
    private fun handleTextPlacement(event: MotionEvent): Boolean {
        val type = event.getToolType(event.actionIndex.coerceIn(0, event.pointerCount - 1))
        // A finger navigates unless it draws, as on the other tools.
        if (event.actionMasked == MotionEvent.ACTION_DOWN && type == MotionEvent.TOOL_TYPE_FINGER && !fingerDrawingEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> textTapStart = event.x to event.y
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> textTapStart = null
            MotionEvent.ACTION_UP -> {
                val start = textTapStart ?: return true
                textTapStart = null
                val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
                val from = if (hypot(event.x - start.first, event.y - start.second) <= slop) event.x to event.y else start
                if (width > 0 && height > 0) onTextPlacement?.invoke((from.first / width).coerceIn(0f, 1f), (from.second / height).coerceIn(0f, 1f), (event.x / width).coerceIn(0f, 1f), (event.y / height).coerceIn(0f, 1f))
            }
        }
        return true
    }

    /** A Light table tool handle's size on the page, so it stays the preference's size on screen at any zoom. */
    private fun lightTableHandleSize(): Float = handleSizeDp * resources.displayMetrics.density / viewportScale.coerceAtLeast(.05f)

    /** The Object tool's keyframe frame with its handles, and the camera's path when shown. */
    private fun drawKeyframeTool(canvas: Canvas) {
        AnimationGuidePainter.draw(canvas, cameraPath, cameraFieldGuides, layerBorders, ActiveCanvasPreferences.value.animation,
            width.toFloat(), height.toFloat(), lightTableHandleSize() / 6f)
        // The output frame and title-safe area of an animation page.
        animationFrames?.let { (output, safe) ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = lightTableHandleSize() / 6f }
            paint.color = android.graphics.Color.BLACK
            if (!output.isWhole) canvas.drawRect(output.left * width, output.top * height, output.right * width, output.bottom * height, paint)
            safe?.let { paint.color = android.graphics.Color.GRAY; canvas.drawRect(it.left * width, it.top * height, it.right * width, it.bottom * height, paint) }
        }
        // Object tool > Always show frame.
        if (objectToolActive() && ActiveCanvasPreferences.value.objectTool.alwaysShowFrame)
            objectFrameGuide.bounds(selectionTransformLayerIds + activeLayerId, ::rasterTileSurfaceFor, width, height)?.let { objectFrameGuide.draw(canvas, it, lightTableHandleSize() / 6f) }
        val target = keyframeTool.preview ?: keyframeTarget() ?: return
        LightTableOverlay.drawHandles(canvas, keyframeTool.frame(target, width, height, width / pageModelWidth.coerceAtLeast(1f)), lightTableHandleSize())
    }

    /** The light table layer the tool acts on, as it looks now, with its frame and handles, over the drawing. */
    private fun drawLightTableTool(canvas: Canvas) {
        val draft = lightTableTool.draft
        draft?.let { LightTableOverlay.draw(canvas, listOf(it), width, height, pageModelWidth) }
        val shown = draft ?: lightTableImages.firstOrNull { it.entry.id == lightTableSelected } ?: return
        LightTableOverlay.drawHandles(canvas, LightTableOverlay.frame(shown, width, height, pageModelWidth), lightTableHandleSize()); LightTableOverlay.drawPivot(canvas, shown.entry, width, height, lightTableHandleSize())
    }

    private fun canvasPoint(event: MotionEvent, pointerIndex: Int = event.actionIndex.coerceIn(0, event.pointerCount - 1)): Pair<Float, Float> {
        return event.getX(pointerIndex) to event.getY(pointerIndex)
    }

    private fun historicalCanvasPoint(event: MotionEvent, pointerIndex: Int, position: Int): Pair<Float, Float> {
        return event.getHistoricalX(pointerIndex, position) to event.getHistoricalY(pointerIndex, position)
    }

    /**
     * Puts every guide, ruler or gradient handle being dragged back where it was, and forgets the
     * current stroke's snap choices. Focus loss, a second finger and a cancelled gesture all end
     * a drag the same way.
     */
    private fun abandonGuideGestures() {
        rulerGestureStart?.let { rulerGuide = it }
        rulerGestureMode = null
        rulerGestureStart = null
        symmetryGuideGestureStart?.let { symmetryGuide = it }
        symmetryGuideGesture = null
        symmetryGuideGestureStart = null
        canvasGuideGestureStart?.let { canvasGuideState = it }
        canvasGuideGestureMode = null
        canvasGuideGestureStart = null
        specialRulers.cancel()
        if (gradientGestureHandle >= 0) {
            gradientGestureStart?.let { editableGradient = it }
            gradientGestureHandle = -1
            gradientGestureStart = null
        }
        forgetStrokeSnaps()
    }

    /** A stroke decides its ruler or guide snap once; the next contact decides afresh. */
    private fun forgetStrokeSnaps() {
        activeCanvasSnapConstraint = null
        activePerspectiveSnapConstraint = null
        activeSpecialRulerConstraint = null
        activeShapeRulerSnap = null
        rulerSnapDecided = false
    }

    /** The shared end of every contact (UP or CANCEL), whichever tool handled it. */
    private fun endContact() {
        parent?.requestDisallowInterceptTouchEvent(false)
        if (frameObjectContact) { frameObjectContact = false; frameTool.cancel() }
        forgetStrokeSnaps()
        if (deferredEraserReleaseStrokeId == null) flushDeferredStylusButtonReleases()
        activeTool = null
        activeInputWasStylus = false
        contactModifierAction = ModifierAction.NONE
        referenceTargetOverride = null
    }

    private fun cancelActiveGestureForNavigation() {
        layerMoveDrag = null
        moveTargetGuideStart?.let { canvasGuideState = it }
        moveTargetDown = null; moveTargetGuideStart = null
        layerSelectDown = null
        layerSelectCurrent = null
        referenceTargetOverride = null
        contactModifierAction = ModifierAction.NONE
        cancelLayerMaskGesture()
        vectorCorrection = null
        dustArea = null
        vectorLinePicker.cancelContact(); objectArea.cancel()
        stopContinuousPlot()
        if (activeTool == EditorTool.ERASER && v5StrokeController.isActive) {
            EraserLifecycleTrace.record(
                EraserLifecycleTrace.Event(
                    strokeId = currentStrokeId,
                    stage = EraserLifecycleTrace.Stage.CANCELLED,
                    persistentTool = tool.name,
                    effectiveTool = EditorTool.ERASER.name,
                    beforeGeneration = rasterTileSurfaceFor(activeLayerId)?.revision,
                ),
            )
        }
        resetDrawAndHold()
        v5StrokeController.cancel()
        activeV5Execution = null
        v5RejectedContact = false
        pendingMaterialBarrierSequence = null
        laserTrail.cancelActive()
        finishAutomaticSelection(false)
        cancelFillGesture()
        cancelSmudgeGesture()
        cancelLiquifyGesture()
        abandonGuideGestures()
        v5GestureStartNormalized = null
        shapeStart = null
        shapeEnd = null
        cancelGradientDrag()
        shapeFreeformPoints.clear()
        if (selectionCanvasTransform != null) selectionCanvasTransform?.cancelGesture() else cancelRasterSelectionTransform()
        if (selectionShape == SelectionShape.FREEFORM && v5LassoSession != null) {
            v5LassoSession?.cancelContact()
            v5LassoSession?.let { syncLassoPreview(it.preview()) }
        } else if (selectionShape == SelectionShape.POLYLINE) polylineSelection = polylineSelection.withoutHover()
        else clearLassoInput()

        activeTool = null
        activeInputWasStylus = false
        parent?.requestDisallowInterceptTouchEvent(false)
        invalidate()
    }

    fun hasVisibleLaserTrail(nowMs: Long = SystemClock.uptimeMillis()): Boolean = laserTrail.renderPoints(nowMs).isNotEmpty()

    private fun drawLaserTrail(canvas: Canvas, nowMs: Long) {
        val points = laserTrail.renderPoints(nowMs)
        if (points.isEmpty()) return
        val scale = resources.displayMetrics.density.coerceAtLeast(1f)
        laserGlowPaint.strokeWidth = 18f * scale
        laserCorePaint.strokeWidth = 4f * scale
        points.zipWithNext().forEach { (start, end) ->
            if (start.gestureId != end.gestureId) return@forEach
            val alpha = (minOf(start.alpha, end.alpha) * 255f).toInt().coerceIn(1, 255)
            laserGlowPaint.alpha = (alpha * .34f).toInt().coerceIn(1, 255)
            laserCorePaint.alpha = alpha
            val startX = start.x * width
            val startY = start.y * height
            val endX = end.x * width
            val endY = end.y * height
            canvas.drawLine(startX, startY, endX, endY, laserGlowPaint)
            canvas.drawLine(startX, startY, endX, endY, laserCorePaint)
        }
        val head = points.last()
        laserGlowPaint.alpha = (head.alpha * 100f).toInt().coerceIn(1, 255)
        laserCorePaint.alpha = (head.alpha * 255f).toInt().coerceIn(1, 255)
        canvas.drawCircle(head.x * width, head.y * height, 9f * scale, laserGlowPaint)
        canvas.drawCircle(head.x * width, head.y * height, 2f * scale, laserCorePaint)
        postInvalidateOnAnimation()
    }

    private fun handleCanvasGuideGesture(event: MotionEvent, canvasX: Float, canvasY: Float, isStylus: Boolean, elapsedSinceStylus: Long): Boolean {
        if (isStylus || !canvasGuideState.alignmentGuidesEnabled) return false
        val existing = canvasGuideGestureMode
        if (existing == null) {
            if (forceNavigation || event.actionMasked != MotionEvent.ACTION_DOWN || event.pointerCount != 1 ||
                elapsedSinceStylus <= StylusInputClassifier.RECENT_STYLUS_WINDOW_MS ||
                event.getTouchMajor(event.actionIndex) >= StylusInputClassifier.PALM_TOUCH_MAJOR_PX
            ) return false
            val hit = CanvasGuides.hitTest(canvasGuideState, canvasX, canvasY, width.toFloat(), height.toFloat(), GUIDE_TOUCH_RADIUS_DP * resources.displayMetrics.density) ?: return false
            canvasGuideGestureMode = hit
            canvasGuideGestureStart = canvasGuideState
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) {
                canvasGuideState = CanvasGuides.move(canvasGuideState, existing, canvasX, canvasY, width.toFloat(), height.toFloat())
            }
            MotionEvent.ACTION_UP -> {
                onCanvasGuideChanged(canvasGuideState)
                canvasGuideGestureMode = null
                canvasGuideGestureStart = null
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                canvasGuideGestureStart?.let { canvasGuideState = it }
                canvasGuideGestureMode = null
                canvasGuideGestureStart = null
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        invalidate()
        return true
    }

    /** View > Grid: main lines at the gap, fainter lines at its divisions, counted from the origin. */
    private fun drawSnapGrid(canvas: Canvas) {
        val state = canvasGuideState.normalized()
        if (!state.gridVisible || width <= 0 || height <= 0 || pageModelWidth <= 0f || pageModelHeight <= 0f) return
        val scaleX = width / pageModelWidth
        val scaleY = height / pageModelHeight
        val minimum = GRID_MIN_STEP_PX / maxOf(scaleX * rulerScale(), .0001f)
        // Preferences > Ruler/Unit: grid and division line colours at the ruler / grid opacity.
        val look = ActiveCanvasPreferences.value.display
        snapGridPaint.color = guideColor(look.gridColor, look.rulerOpacity)
        snapGridDivisionPaint.color = guideColor(look.gridDivisionColor, look.rulerOpacity)
        CanvasGuides.lines(state, pageModelWidth, pageModelHeight, vertical = true, minimumStep = minimum).forEach { (x, main) ->
            canvas.drawLine(x * scaleX, 0f, x * scaleX, height.toFloat(), if (main) snapGridPaint else snapGridDivisionPaint)
        }
        CanvasGuides.lines(state, pageModelWidth, pageModelHeight, vertical = false, minimumStep = minimum).forEach { (y, main) ->
            canvas.drawLine(0f, y * scaleY, width.toFloat(), y * scaleY, if (main) snapGridPaint else snapGridDivisionPaint)
        }
    }

    private fun drawAlignmentGuides(canvas: Canvas) {
        val state = canvasGuideState.normalized()
        if (!state.alignmentGuidesEnabled || width <= 0 || height <= 0) return
        val x = state.verticalGuideX * width
        val y = state.horizontalGuideY * height
        val radius = 8f * resources.displayMetrics.density
        canvas.drawLine(x, 0f, x, height.toFloat(), alignmentGuidePaint)
        canvas.drawLine(0f, y, width.toFloat(), y, alignmentGuidePaint)
        canvas.drawCircle(x, radius * 1.6f, radius, alignmentGuideHandlePaint)
        canvas.drawCircle(radius * 1.6f, y, radius, alignmentGuideHandlePaint)
        canvas.drawCircle(x, radius * 1.6f, radius, alignmentGuidePaint)
        canvas.drawCircle(radius * 1.6f, y, radius, alignmentGuidePaint)
    }

    /** The ruler tool's Edit moves, turns and scales the active layer's special rulers. */
    private fun editingSpecialRulers() = tool == EditorTool.RULER && rulerTool.mode == app.inkloom.document.RulerToolMode.EDIT

    private fun handleSpecialRulerGesture(event: MotionEvent, canvasX: Float, canvasY: Float, isStylus: Boolean, elapsedSinceStylus: Long): Boolean {
        val unit = width / pageModelWidth.coerceAtLeast(1f)
        specialRulers.editing = editingSpecialRulers()
        if (!specialRulers.isDragging) {
            if (forceNavigation || event.actionMasked != MotionEvent.ACTION_DOWN || event.pointerCount != 1 ||
                (!isStylus && elapsedSinceStylus <= StylusInputClassifier.RECENT_STYLUS_WINDOW_MS) ||
                (!isStylus && event.getTouchMajor(event.actionIndex) >= StylusInputClassifier.PALM_TOUCH_MAJOR_PX)
            ) return false
            if (!specialRulers.down(canvasX, canvasY, width.toFloat(), height.toFloat(), unit, rulerScale())) return false
            // The rulers being edited are the editing layer's: a locked layer keeps them where they are.
            if (rejectRulerEdit()) { specialRulers.cancel(); invalidate(); return true }
            parent?.requestDisallowInterceptTouchEvent(true)
            invalidate()
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) specialRulers.move(canvasX, canvasY, width.toFloat(), height.toFloat(), unit)
            MotionEvent.ACTION_UP -> {
                specialRulers.up()?.let { moved ->
                    val saved = RulerCrop.unproject(app.inkloom.document.LayerRulers(specials = listOf(moved)), rulerPageCrop).specials.single()
                    editLayerRulers(activeLayerId) { current -> current?.copy(specials = current.specials.map { if (it.id == saved.id) saved else it }) }
                }
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> { specialRulers.cancel(); parent?.requestDisallowInterceptTouchEvent(false) }
        }
        invalidate()
        return true
    }

    private fun snapCanvasPoint(x: Float, y: Float) = CanvasGuides.snapPoint(
        canvasGuideState,
        x,
        y,
        pageModelWidth,
        pageModelHeight,
        width.toFloat(),
        height.toFloat(),
        GUIDE_SNAP_TOLERANCE_DP * resources.displayMetrics.density,
    )

    private fun gradientHandlePoint(element: PageElement.Shape, isStart: Boolean): Pair<Float, Float> {
        val nx = if (isStart) element.gradientStartX else element.gradientEndX
        val ny = if (isStart) element.gradientStartY else element.gradientEndY
        val pageNx = element.x + nx * element.width / pageModelWidth.coerceAtLeast(1f)
        val pageNy = element.y + ny * element.height / pageModelHeight.coerceAtLeast(1f)
        return pageNx * width to pageNy * height
    }

    private fun hitGradientHandle(element: PageElement.Shape, canvasX: Float, canvasY: Float, touchRadiusPx: Float): Int {
        val (sx, sy) = gradientHandlePoint(element, true)
        val (ex, ey) = gradientHandlePoint(element, false)
        return when {
            hypot((canvasX - sx).toDouble(), (canvasY - sy).toDouble()) <= touchRadiusPx -> 0
            hypot((canvasX - ex).toDouble(), (canvasY - ey).toDouble()) <= touchRadiusPx -> 1
            else -> -1
        }
    }

    private fun drawGradientHandles(canvas: Canvas) {
        val element = editableGradient ?: return
        if (width <= 0 || height <= 0) return
        val (sx, sy) = gradientHandlePoint(element, true)
        val (ex, ey) = gradientHandlePoint(element, false)
        val density = resources.displayMetrics.density
        val radius = 9f * density
        paint.style = Paint.Style.STROKE
        paint.color = Color.rgb(24, 119, 242)
        paint.alpha = 255
        paint.strokeWidth = 2f
        canvas.drawLine(sx, sy, ex, ey, paint)
        listOf(sx to sy, ex to ey).forEach { (hx, hy) ->
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            canvas.drawCircle(hx, hy, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.color = Color.rgb(24, 119, 242)
            paint.strokeWidth = 3f
            canvas.drawCircle(hx, hy, radius, paint)
        }
    }

    private fun handleGradientGesture(event: MotionEvent, canvasX: Float, canvasY: Float, isStylus: Boolean, elapsedSinceStylus: Long): Boolean {
        val element = editableGradient ?: return false
        val existing = gradientGestureHandle
        if (existing < 0) {
            if (forceNavigation || event.actionMasked != MotionEvent.ACTION_DOWN || event.pointerCount != 1 ||
                (!isStylus && elapsedSinceStylus <= StylusInputClassifier.RECENT_STYLUS_WINDOW_MS) ||
                (!isStylus && event.getTouchMajor(event.actionIndex) >= StylusInputClassifier.PALM_TOUCH_MAJOR_PX)
            ) return false
            val touchRadius = PERSPECTIVE_TOUCH_RADIUS_DP * resources.displayMetrics.density
            val hit = hitGradientHandle(element, canvasX, canvasY, touchRadius)
            if (hit < 0) return false
            if (rejectLayerContentEdit(element.layerId)) return true
            gradientGestureHandle = hit
            gradientGestureStart = element
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        val start = gradientGestureStart ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) {
                val pageNx = (canvasX / width.toFloat()).coerceIn(0f, 1f)
                val pageNy = (canvasY / height.toFloat()).coerceIn(0f, 1f)
                val localX = ((pageNx - start.x) / (start.width / pageModelWidth.coerceAtLeast(1f))).coerceIn(0f, 1f)
                val localY = ((pageNy - start.y) / (start.height / pageModelHeight.coerceAtLeast(1f))).coerceIn(0f, 1f)
                editableGradient = if (existing == 0) {
                    start.copy(gradientStartX = localX, gradientStartY = localY)
                } else {
                    start.copy(gradientEndX = localX, gradientEndY = localY)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!rejectLayerContentEdit(element.layerId)) editableGradient?.let(onGradientHandleChanged)
                else editableGradient = start
                gradientGestureHandle = -1
                gradientGestureStart = null
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                editableGradient = start
                gradientGestureHandle = -1
                gradientGestureStart = null
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        invalidate()
        return true
    }

    private fun handleSymmetryGuideGesture(event: MotionEvent, canvasX: Float, canvasY: Float, isStylus: Boolean, elapsedSinceStylus: Long): Boolean {
        if (isStylus || symmetryMode == SymmetryMode.NONE) return false
        val existing = symmetryGuideGesture
        if (existing == null) {
            if (forceNavigation || event.actionMasked != MotionEvent.ACTION_DOWN || event.pointerCount != 1 ||
                elapsedSinceStylus <= StylusInputClassifier.RECENT_STYLUS_WINDOW_MS ||
                event.getTouchMajor(event.actionIndex) >= StylusInputClassifier.PALM_TOUCH_MAJOR_PX
            ) return false
            val density = resources.displayMetrics.density
            val hit = SymmetryGuide.hitTest(
                symmetryGuide, canvasX, canvasY, width.toFloat(), height.toFloat(),
                SYMMETRY_TOUCH_RADIUS_DP * density, SYMMETRY_HANDLE_DISTANCE_DP * density,
            ) ?: return false
            symmetryGuideGesture = hit
            symmetryGuideGestureStart = symmetryGuide
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) {
                symmetryGuide = when (existing) {
                    SymmetryGuideGesture.MOVE -> SymmetryGuide.moveTo(symmetryGuide, canvasX, canvasY, width.toFloat(), height.toFloat())
                    SymmetryGuideGesture.ROTATE -> SymmetryGuide.rotateToward(symmetryGuide, canvasX, canvasY, width.toFloat(), height.toFloat())
                }
            }
            MotionEvent.ACTION_UP -> {
                onSymmetryGuideChanged(symmetryGuide)
                symmetryGuideGesture = null
                symmetryGuideGestureStart = null
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                symmetryGuideGestureStart?.let { symmetryGuide = it }
                symmetryGuideGesture = null
                symmetryGuideGestureStart = null
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        invalidate()
        return true
    }

    private fun handleRulerGesture(event: MotionEvent, canvasX: Float, canvasY: Float, isStylus: Boolean, elapsedSinceStylus: Long): Boolean {
        if (isStylus || !rulerEnabled) return false
        val existing = rulerGestureMode
        if (existing == null) {
            if (forceNavigation || event.actionMasked != MotionEvent.ACTION_DOWN || event.pointerCount != 1 ||
                elapsedSinceStylus <= StylusInputClassifier.RECENT_STYLUS_WINDOW_MS ||
                event.getTouchMajor(event.actionIndex) >= StylusInputClassifier.PALM_TOUCH_MAJOR_PX
            ) return false
            val hit = RulerGuide.hitTest(rulerGuide, canvasX, canvasY, width.toFloat(), height.toFloat(), RULER_TOUCH_RADIUS_DP * resources.displayMetrics.density) ?: return false
            rulerGestureMode = hit
            rulerGestureStart = rulerGuide
            rulerGestureX = canvasX
            rulerGestureY = canvasY
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) {
                rulerGuide = when (existing) {
                    RulerGestureMode.MOVE -> RulerGuide.moveBy(rulerGuide, canvasX - rulerGestureX, canvasY - rulerGestureY, width.toFloat(), height.toFloat())
                    RulerGestureMode.ROTATE -> RulerGuide.rotateToward(rulerGuide, canvasX, canvasY, width.toFloat(), height.toFloat())
                }
                rulerGestureX = canvasX
                rulerGestureY = canvasY
            }
            MotionEvent.ACTION_UP -> {
                onRulerGuideChanged(rulerGuide)
                rulerGestureMode = null
                rulerGestureStart = null
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                rulerGestureStart?.let { rulerGuide = it }
                rulerGestureMode = null
                rulerGestureStart = null
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        invalidate()
        return true
    }

    private fun drawRulerGuide(canvas: Canvas) {
        if (!rulerEnabled || width <= 0 || height <= 0) return
        val state = rulerGuide.normalized()
        val radians = Math.toRadians(state.angleDegrees.toDouble())
        val directionX = cos(radians).toFloat()
        val directionY = sin(radians).toFloat()
        val normalX = -directionY
        val normalY = directionX
        val centerX = state.centerX * width
        val centerY = state.centerY * height
        val halfLength = hypot(width.toDouble(), height.toDouble()).toFloat()
        val halfBand = 34f * resources.displayMetrics.density
        val startX = centerX - directionX * halfLength
        val startY = centerY - directionY * halfLength
        val endX = centerX + directionX * halfLength
        val endY = centerY + directionY * halfLength
        val band = Path().apply {
            moveTo(startX + normalX * halfBand, startY + normalY * halfBand)
            lineTo(endX + normalX * halfBand, endY + normalY * halfBand)
            lineTo(endX - normalX * halfBand, endY - normalY * halfBand)
            lineTo(startX - normalX * halfBand, startY - normalY * halfBand)
            close()
        }
        canvas.drawPath(band, rulerFillPaint)
        canvas.drawLine(startX, startY, endX, endY, rulerLinePaint)
        val tickSpacing = 28f * resources.displayMetrics.density
        var offset = -halfLength
        var tickIndex = 0
        while (offset <= halfLength) {
            val tickLength = (if (tickIndex % 5 == 0) 18f else 9f) * resources.displayMetrics.density
            val x = centerX + directionX * offset
            val y = centerY + directionY * offset
            canvas.drawLine(x, y, x + normalX * tickLength, y + normalY * tickLength, rulerLinePaint)
            offset += tickSpacing
            tickIndex++
        }
        val handle = RulerGuide.rotationHandle(state, width.toFloat(), height.toFloat())
        rulerFillPaint.color = Color.WHITE
        rulerFillPaint.alpha = 245
        canvas.drawCircle(handle.x, handle.y, 16f * resources.displayMetrics.density, rulerFillPaint)
        rulerFillPaint.color = Color.rgb(245, 245, 245)
        rulerFillPaint.alpha = 220
        canvas.drawCircle(handle.x, handle.y, 16f * resources.displayMetrics.density, rulerLinePaint)
        canvas.drawText("${state.angleDegrees.toInt()}°", centerX + normalX * (halfBand + 22f), centerY + normalY * (halfBand + 22f), rulerLabelPaint)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val isStylus = (0 until event.pointerCount).any { index -> event.getToolType(index) == MotionEvent.TOOL_TYPE_STYLUS || event.getToolType(index) == MotionEvent.TOOL_TYPE_ERASER }
        if (isStylus) {
            lastStylusSeenAt = event.eventTime
            val transitions = updateStylusButtonState(event.buttonState)
            dispatchOrDeferStylusButtonTransitions(transitions)
            val pressedCommands = transitions.filter { it.phase == ShortcutPhase.PRESS }.map(StylusButtonTransition::action).filter(StylusButtonAction::isCommand).distinct()
            if (pressedCommands.isNotEmpty() || resolveStylusButtonAction(event.buttonState).isCommand) return true
        }
        if (!isStylus && event.actionMasked == MotionEvent.ACTION_SCROLL) {
            val axisOrder = if (event.isFromSource(android.view.InputDevice.SOURCE_ROTARY_ENCODER)) {
                ToolboxAxis.entries
            } else {
                listOf(ToolboxAxis.VERTICAL_SCROLL, ToolboxAxis.HORIZONTAL_SCROLL, ToolboxAxis.ROTARY)
            }
            val axisValues = axisOrder.map { axis -> axis to event.getAxisValue(axis.axisCode) }
            val activeAxis = axisValues.firstOrNull { (_, value) -> value.isFinite() && kotlin.math.abs(value) > 0f }
            val deviceDescriptor = event.device?.descriptor
            val matchedAxis = axisValues.firstNotNullOfOrNull { (axis, value) ->
                if (!value.isFinite() || kotlin.math.abs(value) <= 0f) null
                else ToolboxMotionResolver.resolveAxis(axis, shortcutAxisBindings, deviceDescriptor)?.let { Triple(axis, value, it) }
            }
            if (matchedAxis != null) {
                val (axis, value, binding) = matchedAxis
                val activations = binding?.let { shortcutAxisAccumulator.activations(it, value, deviceDescriptor) }.orEmpty()
                activations.forEach(onShortcutAction)
                onMotionInputDiagnostic(event.toMotionDiagnostic(axis.axisCode, value, 0, ShortcutAxisAccumulator.actionFor(binding.mode, value * (if (binding.reversed) -1f else 1f) > 0f)))
                return true
            }
            activeAxis?.let { (axis, value) -> onMotionInputDiagnostic(event.toMotionDiagnostic(axis.axisCode, value, 0, null)) }
            if (activeAxis != null && event.isFromSource(android.view.InputDevice.SOURCE_MOUSE) && scrollViewByWheel(event)) return true
        }
        if (!isStylus && (event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS || event.actionMasked == MotionEvent.ACTION_BUTTON_RELEASE)) {
            val phase = if (event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS) ShortcutPhase.PRESS else ShortcutPhase.RELEASE
            val deviceDescriptor = event.device?.descriptor
            val actionButton = when {
                event.actionButton > 0 && event.actionButton.countOneBits() == 1 -> event.actionButton
                phase == ShortcutPhase.PRESS -> Integer.lowestOneBit(event.buttonState and POINTER_BUTTON_MASK)
                else -> heldMotionButtons.keys.firstOrNull { it.first == deviceDescriptor }?.second ?: 0
            }
            val heldKey = deviceDescriptor to actionButton
            val resolvedBinding = ToolboxMotionResolver.resolveButton(actionButton, shortcutButtonBindings, deviceDescriptor)
            val binding = if (phase == ShortcutPhase.RELEASE) heldMotionButtons.remove(heldKey) ?: resolvedBinding else resolvedBinding
            if (phase == ShortcutPhase.PRESS && binding?.trigger == ShortcutTrigger.HOLD) heldMotionButtons[heldKey] = binding
            binding?.let { ToolboxMotionResolver.buttonActivation(it, phase) }?.let(onShortcutAction)
            onMotionInputDiagnostic(event.toMotionDiagnostic(null, 0f, actionButton, binding?.action))
            if (binding != null) return true
        }
        return super.onGenericMotionEvent(event)
    }

    private fun MotionEvent.toMotionDiagnostic(axisCode: Int?, axisValue: Float, actionButton: Int, matchedAction: ShortcutAction?): MotionInputDiagnostic =
        MotionInputDiagnostic(
            action = actionMasked,
            axisCode = axisCode,
            axisValue = axisValue,
            actionButton = actionButton,
            buttonState = buttonState,
            deviceId = deviceId,
            deviceName = device?.name,
            deviceDescriptor = device?.descriptor,
            source = source,
            matchedAction = matchedAction,
        )

    private data class StylusButtonTransition(val action: StylusButtonAction, val trigger: ShortcutTrigger, val phase: ShortcutPhase)

    private fun updateStylusButtonState(buttonState: Int): List<StylusButtonTransition> {
        val tracked = app.inkloom.settings.StylusButtonMap.held(buttonState)
        val newlyPressed = tracked and lastStylusButtonState.inv()
        val newlyReleased = lastStylusButtonState and tracked.inv()
        lastStylusButtonState = tracked
        val released = app.inkloom.settings.StylusButtonMap.BUTTONS.filter { newlyReleased and it != 0 }
        val pressed = app.inkloom.settings.StylusButtonMap.BUTTONS.filter { newlyPressed and it != 0 }
        // A third button reported as both others may arrive one bit at a time. When both buttons hold
        // the same tool it stays held, and otherwise the first bit's tool is given back first.
        val before = released.singleOrNull(); val after = pressed.singleOrNull()
        if (before != null && after != null && heldStylusButtons[before] == stylusButtons.binding(after).let { it.action to it.trigger }) {
            heldStylusButtons.remove(before)?.let { heldStylusButtons[after] = it }
            return emptyList()
        }
        return released.mapNotNull(::stylusButtonRelease) +
            pressed.map { button -> stylusButtons.binding(button).let { stylusButtonPress(button, it.action, it.trigger) } }
    }

    private fun stylusButtonPress(button: Int, action: StylusButtonAction, trigger: ShortcutTrigger): StylusButtonTransition {
        if (trigger == ShortcutTrigger.HOLD && !action.isCommand && action != StylusButtonAction.NONE) heldStylusButtons[button] = action to trigger
        return StylusButtonTransition(action, trigger, ShortcutPhase.PRESS)
    }

    private fun stylusButtonRelease(button: Int): StylusButtonTransition? {
        val (action, trigger) = heldStylusButtons.remove(button) ?: return null
        return StylusButtonTransition(action, trigger, ShortcutPhase.RELEASE)
    }

    private fun dispatchStylusButtonTransitions(transitions: List<StylusButtonTransition>) {
        transitions.forEach { transition ->
            if (transition.phase == ShortcutPhase.PRESS && transition.action.isCommand) {
                performStylusCommand(transition.action)
            } else {
                StylusButtonShortcut.activation(transition.action, transition.trigger, transition.phase)?.let(onShortcutAction)
            }
        }
    }

    /**
     * A HOLD release may be reported on the same packet as the contact's ACTION_UP. Restoring the
     * persistent tool before the active gesture sees that UP used to route the erase transaction
     * through [cancelActiveGestureForNavigation]. Presses stay immediate; releases wait until the
     * gesture has reached finish/cancel.
     */
    private fun dispatchOrDeferStylusButtonTransitions(transitions: List<StylusButtonTransition>) {
        transitions.forEach { transition ->
            if (transition.phase == ShortcutPhase.RELEASE && (activeTool != null || deferredEraserReleaseStrokeId != null)) {
                deferredStylusButtonReleases += transition
                if (activeTool == EditorTool.ERASER) {
                    EraserLifecycleTrace.record(
                        EraserLifecycleTrace.Event(
                            strokeId = currentStrokeId,
                            stage = EraserLifecycleTrace.Stage.RESTORE_DEFERRED,
                            persistentTool = tool.name,
                            effectiveTool = activeTool?.name.orEmpty(),
                            beforeGeneration = rasterTileSurfaceFor(activeLayerId)?.revision,
                        ),
                    )
                }
            } else {
                dispatchStylusButtonTransitions(listOf(transition))
            }
        }
    }

    private fun flushDeferredStylusButtonReleases(eraserStrokeId: String? = null) {
        if (deferredStylusButtonReleases.isEmpty()) return
        val releases = deferredStylusButtonReleases.toList()
        deferredStylusButtonReleases.clear()
        if (activeTool == EditorTool.ERASER || eraserStrokeId != null) {
            EraserLifecycleTrace.record(
                EraserLifecycleTrace.Event(
                    strokeId = eraserStrokeId ?: currentStrokeId,
                    stage = EraserLifecycleTrace.Stage.RESTORE_DISPATCHED,
                    persistentTool = tool.name,
                    effectiveTool = activeTool?.name.orEmpty(),
                    beforeGeneration = rasterTileSurfaceFor(activeLayerId)?.revision,
                ),
            )
        }
        dispatchStylusButtonTransitions(releases)
    }

    private fun releaseHeldStylusButtons() {
        heldStylusButtons.values.toList().forEach { (action, trigger) ->
            StylusButtonShortcut.activation(action, trigger, ShortcutPhase.RELEASE)?.let(onShortcutAction)
        }
        heldStylusButtons.clear()
    }

    private fun resolveStylusButtonAction(buttonState: Int): StylusButtonAction = stylusButtons.action(buttonState)

    /** This editor's pen over the colour boards. */
    internal val boardPen: BoardPen = object : BoardPen {
        override fun tool(event: MotionEvent): EditorTool = resolveTool(event, event.getToolType(0))

        override fun brush(erase: Boolean): app.inkloom.color.BoardBrush? {
            val current = compiledBrushProgramV5
            val program = if (erase) current?.takeIf { it.output == BrushOutputV5.ERASE }
                else current?.takeIf { it.output == BrushOutputV5.PAINT } ?: lastPaintBrushProgramV5
            program ?: return null
            val pageWidth = rasterTileSurfaceFor(activeLayerId)?.logicalWidth?.toFloat() ?: pageModelWidth
            // The transparent colour erases with the paint brush's own size.
            val size = if (erase && tool == EditorTool.ERASER) documentEraserSize() else documentBrushSize()
            return app.inkloom.color.BoardBrush(program, brushPaintOps, size / brushUnits * pageWidth * .5f,
                inkOpacity, secondaryInkColor, brushAntiAliasMode, pageWidth * REFERENCE_WIDTH / brushUnits)
        }

        override fun pressure(raw: Float): Float =
            PressureCalibration.apply(raw, pressureMinimumInput, pressureMaximumInput, pressureSensitivity, pressureResponseCurve)

        override fun buttons(buttonState: Int, onUndo: () -> Unit, onRedo: () -> Unit): Boolean {
            val (commands, tools) = updateStylusButtonState(buttonState).partition { it.action.isCommand }
            commands.filter { it.phase == ShortcutPhase.PRESS }.forEach { if (it.action == StylusButtonAction.UNDO) onUndo() else onRedo() }
            dispatchOrDeferStylusButtonTransitions(tools)
            return resolveStylusButtonAction(buttonState).isCommand
        }
    }

    private fun performStylusCommand(action: StylusButtonAction) {
        when (action) {
            StylusButtonAction.UNDO -> onUndoGesture()
            StylusButtonAction.REDO -> onRedoGesture()
            else -> Unit
        }
    }

    private fun drawShapePreview(canvas: Canvas) {
        if (shapeKind == ShapeKind.FREEFORM) {
            if (shapeFreeformPoints.size < 2) return
            lassoPath.reset()
            lassoPath.moveTo(shapeFreeformPoints.first().x * width, shapeFreeformPoints.first().y * height)
            for (index in 1 until shapeFreeformPoints.size) {
                val point = shapeFreeformPoints[index]
                lassoPath.lineTo(point.x * width, point.y * height)
            }
            if (shapeFreeformPoints.size >= 3) lassoPath.close()
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = inkColor
            paint.alpha = 190
            paint.strokeWidth = figurePreviewWidth(gestureBrushSize, resources.displayMetrics.density / rulerScale())
            canvas.drawPath(lassoPath, paint)
            paint.alpha = 255
            return
        }
        val start = shapeStart ?: return
        val end = shapeEnd ?: return
        val shape = ShapeGeometry.create(shapeKind, start, end, width.toFloat(), height.toFloat(), inkColor.toUInt().toLong(), gestureBrushSize) ?: return
        val left = shape.x * width
        val top = shape.y * height
        val right = left + shape.width / width.coerceAtLeast(1) * width
        val bottom = top + shape.height / height.coerceAtLeast(1) * height
        paint.style = Paint.Style.STROKE
        paint.color = inkColor
        paint.alpha = 190
        paint.strokeWidth = figurePreviewWidth(gestureBrushSize, resources.displayMetrics.density / rulerScale())
        canvas.save()
        canvas.rotate(shape.rotationDegrees, (left + right) / 2f, (top + bottom) / 2f)
        when (shape.kind) {
            ShapeKind.RECTANGLE -> canvas.drawRect(left, top, right, bottom, paint)
            ShapeKind.ELLIPSE -> canvas.drawOval(left, top, right, bottom, paint)
            ShapeKind.TRIANGLE -> canvas.drawPath(Path().apply { moveTo((left + right) / 2f, top); lineTo(right, bottom); lineTo(left, bottom); close() }, paint)
            ShapeKind.DIAMOND -> canvas.drawPath(Path().apply { moveTo((left + right) / 2f, top); lineTo(right, (top + bottom) / 2f); lineTo((left + right) / 2f, bottom); lineTo(left, (top + bottom) / 2f); close() }, paint)
            ShapeKind.LINE -> canvas.drawLine(left, (top + bottom) / 2f, right, (top + bottom) / 2f, paint)
            ShapeKind.ARROW -> {
                val centerY = (top + bottom) / 2f
                canvas.drawLine(left, centerY, right, centerY, paint)
                canvas.drawLine(right, centerY, right - 24f, centerY - 16f, paint)
                canvas.drawLine(right, centerY, right - 24f, centerY + 16f, paint)
            }
            ShapeKind.FREEFORM -> Unit
        }
        canvas.restore()
        paint.alpha = 255
    }

    private fun beginGradientDrag(point: ShapePoint) {
        val start = gradientStart; val end = gradientEnd
        fun away(from: ShapePoint) = hypot(((from.x - point.x) * width).toDouble(), ((from.y - point.y) * height).toDouble())
        if (gradientDraftOpen && start != null && end != null) gradientGrab = GradientGrab(point, start, end, movesStart = away(start) < away(end))
        else { gradientStart = point; gradientEnd = point }
        invalidate()
    }

    private fun extendGradientDrag(point: ShapePoint) {
        val grab = gradientGrab
        val fixed = if (grab?.movesStart == true) grab.end else grab?.start ?: gradientStart ?: point
        val moved = if (grab == null) point else (if (grab.movesStart) grab.start else grab.end).let {
            ShapePoint(it.x + point.x - grab.from.x, it.y + point.y - grab.from.y)
        }
        val end = GradientGeometry.snapEnd(fixed.x, fixed.y, moved.x, moved.y, width.toFloat(), height.toFloat(),
            gradientAngleSnapEnabled, gradientAngleSnapDegrees).let { ShapePoint(it.x, it.y) }
        if (grab?.movesStart == true) gradientStart = end else gradientEnd = end
        invalidate()
    }

    /** The drag is taken back: an open gradient keeps the ends it had. */
    private fun cancelGradientDrag() {
        val grab = gradientGrab
        gradientGrab = null
        if (grab != null) { gradientStart = grab.start; gradientEnd = grab.end }
        else if (!gradientDraftOpen) { gradientStart = null; gradientEnd = null }
        invalidate()
    }

    private fun endGradientDrag() {
        val start = gradientStart; val end = gradientEnd
        if (gradientContourPaint) {
            if (start != null) paintContourLines(start.x, start.y)
            gradientStart = null; gradientEnd = null
        } else if (gradientGrab == null && !gradientDraftOpen) {
            if (start != null && end != null && hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble()) > .002) gradientDraftOpen = true
            else { gradientStart = null; gradientEnd = null }
        }
        gradientGrab = null
        invalidate()
    }

    /** Ends the open gradient, painted or dropped; false when none is open. */
    internal fun finishGradientDraft(apply: Boolean): Boolean {
        if (!gradientDraftOpen) return false
        val end = gradientEnd
        val start = gradientStart?.let { s -> end?.let { RasterGradientPaint.startPoint(s, it, gradientStartFromCenter, gradientDefinition.kind) } }
        // Closed first: painting it passes through the calls that would end it.
        gradientDraftOpen = false
        gradientGrab = null; gradientStart = null; gradientEnd = null
        invalidate()
        if (!apply || start == null || end == null) return true
        val layerRequest = onGradientLayerRequested.takeIf { gradientCreatesLayer }
        if (layerRequest != null) layerRequest(app.inkloom.document.LayerGenerator.Gradient(gradientDefinition.normalized(), start.x, start.y, end.x, end.y))
        else if (!paintGradientIntoActiveRaster(start.x, start.y, end.x, end.y))
            onGradientCommitted(start.x, start.y, end.x, end.y, gradientDefinition.normalized(), app.inkloom.settings.GradientExtras.selection(selectionMaskForRasterTools(), ActiveCanvasPreferences.value.gradient.antiAlias))
        return true
    }

    private fun drawGradientPreview(canvas: Canvas) {
        if (gradientContourPaint) return
        val end = gradientEnd ?: return
        val start = gradientStart?.let { RasterGradientPaint.startPoint(it, end, gradientStartFromCenter, gradientDefinition.kind) } ?: return
        val x0 = start.x * width
        val y0 = start.y * height
        var x1 = end.x * width
        var y1 = end.y * height
        if (hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()) < 1.0) x1 = x0 + 1f
        paint.style = Paint.Style.FILL
        val selectionMask = currentSelectionAlphaMask()
        val previewCheckpoint = if (selectionMask != null) canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null) else -1
        if (selectionMask != null) {
            paint.alpha = 255
            paint.color = Color.WHITE
            selectionMask.draw(canvas, android.graphics.RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)
            paint.blendMode = BlendMode.SRC_IN
        }
        // The stops carry the tool's opacity already.
        paint.alpha = 255
        paint.isDither = gradientDefinition.dither
        paint.shader = GradientShaderFactory.create(gradientDefinition, x0, y0, x1, y1)
        if (selectionMask == null) paint.blendMode = gradientBlendMode.androidBlendMode()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        if (selectionMask == null) paint.blendMode = null
        paint.shader = null
        if (selectionMask != null) {
            paint.blendMode = null
            canvas.restoreToCount(previewCheckpoint)
        }
        paint.isDither = true
        paint.alpha = 255
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.DKGRAY
        canvas.drawLine(x0, y0, x1, y1, paint)
        canvas.drawCircle(x0, y0, 8f, paint)
        canvas.drawCircle(x1, y1, 8f, paint)
    }

    private fun appendShapePoint(x: Float, y: Float) {
        val point = ShapePoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        val previous = shapeFreeformPoints.lastOrNull()
        val distance = previous?.let { hypot(((point.x - it.x) * width.coerceAtLeast(1)).toDouble(), ((point.y - it.y) * height.coerceAtLeast(1)).toDouble()) } ?: Double.MAX_VALUE
        if (distance >= 1.0) shapeFreeformPoints += point
    }

    private fun appendLassoPoint(rawX: Float, rawY: Float) { val (x, y) = penStroke.steady(rawX, rawY)
        if (selectionShape == SelectionShape.FREEFORM) {
            val session = v5LassoSession?.takeIf(LassoSession::isActive) ?: LassoSession(
                documentWidth = pageModelWidth.coerceAtLeast(1f),
                documentHeight = pageModelHeight.coerceAtLeast(1f),
            ).also { v5LassoSession = it }
            session.joinStart?.let { j -> penStroke.join(j.x / pageModelWidth.coerceAtLeast(1f), j.y / pageModelHeight.coerceAtLeast(1f), x, y).forEach { (jx, jy) -> session.append(DocumentPoint(jx.coerceIn(0f, 1f) * pageModelWidth.coerceAtLeast(1f), jy.coerceIn(0f, 1f) * pageModelHeight.coerceAtLeast(1f))) } }
            if (session.append(DocumentPoint(
                    x.coerceIn(0f, 1f) * pageModelWidth.coerceAtLeast(1f),
                    y.coerceIn(0f, 1f) * pageModelHeight.coerceAtLeast(1f),
                ))
            ) syncLassoPreview(session.preview())
            return
        }
        val point = StrokePoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        val previous = lassoPoints.lastOrNull()
        if (previous == null || hypot((point.x - previous.x).toDouble(), (point.y - previous.y).toDouble()) > .0015) lassoPoints += point
    }

    private fun syncLassoPreview(contour: CanonicalLassoContour) {
        lassoPoints.clear()
        val width = pageModelWidth.coerceAtLeast(1f)
        val height = pageModelHeight.coerceAtLeast(1f)
        contour.points.mapTo(lassoPoints) { point ->
            StrokePoint((point.x / width).coerceIn(0f, 1f), (point.y / height).coerceIn(0f, 1f))
        }
    }

    private fun isSelectionOriginHit(x: Float, y: Float): Boolean {
        val points = v5LassoSession?.preview()?.points ?: return false
        if (points.size < 3) return false
        val first = points.first()
        val dx = (x - first.x / pageModelWidth) * width * viewportScale
        val dy = (y - first.y / pageModelHeight) * height * viewportScale
        return hypot(dx, dy) <= 12f * resources.displayMetrics.density
    }

    fun commitSelectionContour(): Boolean {
        if (polylineSelection.corners.isNotEmpty()) {
            val corners = polylineSelection.corners
            clearLassoInput()
            if (corners.size >= 3) selectWithLasso(SelectionFigureInput.polyline(corners, pageModelWidth, pageModelHeight, closed = true)) else invalidate()
            return corners.size >= 3
        }
        val session = v5LassoSession ?: return false
        val contour = session.finish()
        clearLassoInput()
        if (contour == null) { invalidate(); return false }
        selectWithCanonicalLasso(penStroke.corrected(contour, width * viewportScale / pageModelWidth.coerceAtLeast(1f)))
        return true
    }

    private fun clearLassoInput() {
        polylineSelection = PolylineSelection()
        v5LassoSession?.cancel()
        v5LassoSession = null
        lassoLastContactWasStylus = null
        lassoTaps.forget()
        selectionMoveFrom = null
        lassoPoints.clear()
        noteSelectionContour()
    }

    /** The panel's Cancel: drops the outline the lasso or polyline has open. */
    fun cancelSelectionContour() {
        clearLassoInput()
        invalidate()
    }

    /** With New, a rectangle or ellipse drag that starts inside the selection moves what is selected. */
    private fun selectionTakesDragAt(x: Float, y: Float): Boolean {
        if (selectionShape != SelectionShape.RECTANGLE && selectionShape != SelectionShape.ELLIPSE) return false
        if ((selectionModeOverride ?: selectionMode) != SelectionMode.REPLACE || editingLayerMaskId != null) return false
        val selection = documentSelectionState?.surface()?.snapshot()?.takeUnless { it.isEmpty } ?: return false
        return selection.alphaAt((x * selection.logicalWidth).toInt().coerceIn(0, selection.logicalWidth - 1),
            (y * selection.logicalHeight).toInt().coerceIn(0, selection.logicalHeight - 1)) >= 128
    }

    /** Opens the transform on the selected pixels and carries the drag from [from] on as a move. */
    private fun dragSelectedContent(from: Pair<Float, Float>, to: Pair<Float, Float>) {
        clearLassoInput()
        activeTool = null
        if (enterFreeTransform(toContent = true)) selectionCanvasTransform?.beginMove(from.first, from.second, to.first, to.second, width, height)
        invalidate()
    }

    private fun appendSelectionPoint(x: Float, y: Float) {
        if (selectionShape.tracesPath) {
            val (px, py) = if (selectionShape == SelectionShape.BRUSH && v5GestureStartNormalized != null && followsRulers())
                v5ConstrainedNormalizedPoint(x, y) else x to y
            appendLassoPoint(px, py)
            return
        }
        if (selectionShape == SelectionShape.POLYLINE) {
            val snapped = snapCanvasPoint(x, y)
            polylineSelection = polylineSelection.hovering(SelectionFigureInput.snapped(polylineSelection.corners.lastOrNull(),
                StrokePoint(snapped.x.coerceIn(0f, 1f), snapped.y.coerceIn(0f, 1f)), pageModelWidth, pageModelHeight))
            return
        }
        val point = StrokePoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        when (lassoPoints.size) {
            0 -> lassoPoints += point
            1 -> lassoPoints += point
            else -> lassoPoints[1] = point
        }
    }

    private fun selectionPolygon(): List<StrokePoint> = when (selectionShape) {
        SelectionShape.SMART_BORDER, SelectionShape.MAGIC_WAND, SelectionShape.OBJECT -> emptyList()
        SelectionShape.FREEFORM -> lassoPoints
        SelectionShape.RECTANGLE, SelectionShape.ELLIPSE -> SelectionFigureInput.marquee(selectionShape, lassoPoints, pageModelWidth, pageModelHeight)
        SelectionShape.BRUSH -> LassoGeometry.brushCorridor(lassoPoints, selectionBrushSize, pageModelWidth, pageModelHeight)
        SelectionShape.SHRINK -> lassoPoints
        SelectionShape.POLYLINE -> SelectionFigureInput.polyline(polylineSelection.preview, pageModelWidth, pageModelHeight)
    }

    /** A polyline tap places a corner where the pen lifted, or closes the shape into a selection. */
    private fun tapPolyline(x: Float, y: Float, atMs: Long) {
        appendSelectionPoint(x, y)
        val point = polylineSelection.hover ?: return
        val slop = 12f * resources.displayMetrics.density
        val tap = polylineSelection.tap(point, atMs) { a, b ->
            hypot((a.x - b.x) * width * viewportScale, (a.y - b.y) * height * viewportScale) <= slop
        }
        polylineSelection = tap.next
        noteSelectionContour()
        tap.closed?.let { selectWithLasso(SelectionFigureInput.polyline(it, pageModelWidth, pageModelHeight, closed = true)) }
        invalidate()
    }

    /** The lassos' "select enclosed areas": of the areas in the reference, those lying wholly inside [polygon]. */
    private fun selectEnclosedAreas(polygon: List<StrokePoint>) {
        val extras = ActiveCanvasPreferences.value.autoSelect
        val wand = WandReading(extras.lassoSampling, extras.copy(fewerMisses = extras.lassoFewerMisses))
        val canvasWidth = fillCanvasSize()?.width ?: return
        fun reach(scale: Float): Int = FloodFill.samplePixels(extras.lassoExpandPixels, scale) + FloodFill.samplePixels(wand.underLinePixels, scale) +
            FloodFill.samplePixels(wand.tipPixels, scale) + 2
        val (sampleWidth, sampleHeight) = regionToolSample(polygon.maxOf(StrokePoint::x) - polygon.minOf(StrokePoint::x),
            polygon.maxOf(StrokePoint::y) - polygon.minOf(StrokePoint::y), reach(canvasWidth / pageModelWidth.coerceAtLeast(1f)), SHRINK_SELECTION_BYTES_PER_PIXEL) ?: return
        val scale = sampleWidth / pageModelWidth.coerceAtLeast(1f)
        val margin = reach(scale)
        val xs = FloatArray(polygon.size) { polygon[it].x * sampleWidth }
        val ys = FloatArray(polygon.size) { polygon[it].y * sampleHeight }
        // Pixels round the lasso, so an area that goes on past it is seen to.
        val left = (kotlin.math.floor(xs.min()).toInt() - margin).coerceIn(0, sampleWidth - 1)
        val top = (kotlin.math.floor(ys.min()).toInt() - margin).coerceIn(0, sampleHeight - 1)
        val right = (kotlin.math.ceil(xs.max()).toInt() + margin).coerceIn(left + 1, sampleWidth)
        val bottom = (kotlin.math.ceil(ys.max()).toInt() + margin).coerceIn(top + 1, sampleHeight)
        val cropWidth = right - left; val cropHeight = bottom - top
        val pixels = referenceRegion(sampleWidth, sampleHeight, left, top, cropWidth, cropHeight, includePaper = wand.includePaper,
            centerLines = extras.vectorPath)
        for (at in xs.indices) { xs[at] -= left; ys[at] -= top }
        val adds = (selectionModeOverride ?: shownSelectionMode(selectionShape, selectionMode)) == SelectionMode.ADD
        val selected = documentSelectionState?.snapshot()?.takeIf { !extras.lassoIgnoreSelected && adds && !it.isEmpty }
        val blocked = selected?.let { mask ->
            BooleanArray(pixels.size) { app.inkloom.engine.v5.surface.RasterSelectionContent.selectionAlphaAtPixel(mask, left + it % cropWidth, top + it / cropWidth,
                sampleWidth, sampleHeight) >= 128 }
        }
        val found = app.inkloom.engine.v5.fill.EnclosedAreas.compute(pixels, cropWidth, cropHeight, PolygonMask.rasterize(xs, ys, cropWidth, cropHeight),
            app.inkloom.engine.v5.fill.EnclosedAreas.Options(
                match = when {
                    wand.sampling == app.inkloom.settings.RegionSampling.DRAWN -> app.inkloom.engine.v5.fill.EnclosedAreas.Match.OPAQUE
                    wand.sampling.byTransparency -> app.inkloom.engine.v5.fill.EnclosedAreas.Match.TRANSPARENT
                    else -> app.inkloom.engine.v5.fill.EnclosedAreas.Match.COLOR
                },
                tolerance = if (wand.sampling.byTransparency) extras.lassoTransparencyTolerance else (extras.lassoColorTolerance * 255f).toInt(),
                closeGapPixels = FloodFill.samplePixels(extras.lassoGapPixels, scale),
                underLinePixels = FloodFill.samplePixels(wand.underLinePixels, scale), tipPixels = FloodFill.samplePixels(wand.tipPixels, scale),
                expandPixels = FloodFill.samplePixels(extras.lassoExpandPixels, scale)), blocked)
        if (found.none { it }) { selectionModeOverride = null; invalidate(); return }
        val mask = Bitmap.createBitmap(IntArray(found.size) { if (found[it]) Color.WHITE else Color.TRANSPARENT }, cropWidth, cropHeight, Bitmap.Config.ARGB_8888)
        val exact = try {
            SparseAlphaMask.fromFloodFill(mask, left, top, sampleWidth, sampleHeight, pageModelWidth, pageModelHeight)
        } finally { mask.recycle() }
        if (exact != null) selectWithLasso(polygon, exact)
    }

    /** Shrink selection: the lasso closes onto the drawn content of the reference inside it. */
    private fun selectShrunkToContent(polygon: List<StrokePoint>) {
        if (polygon.size < 3) return
        // Canvas pixels over the lasso, or as close as the working budget allows.
        val canvasWidth = fillCanvasSize()?.width ?: return
        val margin = kotlin.math.abs(shrinkSelectionGrow(canvasWidth / pageModelWidth.coerceAtLeast(1f))) + 2
        val (sampleWidth, sampleHeight) = regionToolSample(polygon.maxOf(StrokePoint::x) - polygon.minOf(StrokePoint::x),
            polygon.maxOf(StrokePoint::y) - polygon.minOf(StrokePoint::y), margin, SHRINK_SELECTION_BYTES_PER_PIXEL) ?: return
        val size = SelectionMaskCompositor.MaskSize(sampleWidth, sampleHeight)
        val xs = FloatArray(polygon.size) { polygon[it].x * size.width }
        val ys = FloatArray(polygon.size) { polygon[it].y * size.height }; val grow = kotlin.math.abs(shrinkSelectionGrow(size.width / pageModelWidth.coerceAtLeast(1f)))
        // Empty pixels around the lasso let open space reach past it.
        val left = (kotlin.math.floor(xs.min()).toInt() - grow - 2).coerceIn(0, size.width - 1)
        val top = (kotlin.math.floor(ys.min()).toInt() - grow - 2).coerceIn(0, size.height - 1)
        val right = (kotlin.math.ceil(xs.max()).toInt() + grow + 2).coerceIn(left + 1, size.width)
        val bottom = (kotlin.math.ceil(ys.max()).toInt() + grow + 2).coerceIn(top + 1, size.height)
        val cropWidth = right - left; val cropHeight = bottom - top
        val scanned = pageHasImportedBackground && !excludeImportedBackgroundFromReference
        val pixels = referenceRegion(size.width, size.height, left, top, cropWidth, cropHeight, includePaper = scanned,
            centerLines = ActiveCanvasPreferences.value.autoSelect.shrinkVectorPath)
        for (at in xs.indices) { xs[at] -= left; ys[at] -= top }
        val gap = (ActiveCanvasPreferences.value.autoSelect.closeGap(selectionCloseGapLevel) * size.width / pageModelWidth.coerceAtLeast(1f)).toInt()
            .coerceIn(0, EncloseFill.MAX_PIXELS)
        val coverage = ShrinkSelectionTarget.coverage(pixels, cropWidth, cropHeight, PolygonMask.rasterize(xs, ys, cropWidth, cropHeight),
            scanned, gap, shrinkSelectionGrow(size.width / pageModelWidth.coerceAtLeast(1f)))
        if (coverage.none { it.toInt() != 0 }) { invalidate(); return }
        val mask = Bitmap.createBitmap(IntArray(coverage.size) { if (coverage[it].toInt() != 0) Color.WHITE else Color.TRANSPARENT },
            cropWidth, cropHeight, Bitmap.Config.ARGB_8888)
        val exact = try {
            SparseAlphaMask.fromFloodFill(mask, left, top, size.width, size.height, pageModelWidth, pageModelHeight)
        } finally { mask.recycle() }
        if (exact != null) selectWithLasso(polygon, exact)
    }

    private data class AutomaticSelectionDraft(
        val page: Bitmap, val seedX: Float, val seedY: Float, val startScreenX: Float,
        val before: MaskTileSurfaceSnapshot?, val radius: Float, val base: MaskTileSurfaceSnapshot?,
        val mode: SelectionMode, val initialThreshold: Float,
        var threshold: Float, var lastTolerance: Int = -1,
        /** Non-contiguous magic wand: the sampled pixels, read once per gesture. */
        var pixels: IntArray? = null,
        /** The magic wand's mode at the touch; null for the smart border. */
        val wand: WandReading? = null,
        /** What the touch must leave out, as the page was read (see [ReferenceBarrier]). */
        val barrier: ReferenceBarrier? = null,
    )
    private var automaticSelectionDraft: AutomaticSelectionDraft? = null
    var onSelectionThresholdChanged: (Float) -> Unit = {}

    private fun beginAutomaticSelection(x: Float, y: Float, screenX: Float) {
        finishAutomaticSelection(false)
        // The page is read as one sample at the old selection caps; the result is stretched onto the selection.
        val maskSize = SelectionMaskCompositor.sampleSize(pageModelWidth, pageModelHeight)
        val sampleWidth = maskSize?.width ?: width.coerceIn(1, 1024)
        val sampleHeight = maskSize?.height ?: (height.coerceAtLeast(1) * (sampleWidth / width.coerceAtLeast(1).toFloat())).toInt().coerceIn(1, 1536)
        val wand = if (selectionShape == SelectionShape.MAGIC_WAND) wandReading() else null
        val source = renderDocumentPageBitmap(sampleWidth, sampleHeight, includePaper = wand?.includePaper != false,
            centerLines = ActiveCanvasPreferences.value.autoSelect.vectorPath, inverted = wand?.sampling == app.inkloom.settings.RegionSampling.DRAWN)
        val before = documentSelectionState?.snapshot()
        // A held modifier key picks its own operation; else each tap of the wand adds an area, or takes one away.
        val mode = selectionModeOverride ?: shownSelectionMode(selectionShape, selectionMode)
        val seedX = (x * (sampleWidth - 1)).toInt().coerceIn(0, sampleWidth - 1)
        val seedY = (y * (sampleHeight - 1)).toInt().coerceIn(0, sampleHeight - 1)
        // What is selected already bounds a further area, unless it is to be ignored or was itself touched.
        val barrier = before?.takeIf { wand != null && !wand.extras.ignoreSelected && mode == SelectionMode.ADD && !it.isEmpty &&
            app.inkloom.engine.v5.surface.RasterSelectionContent.selectionAlphaAtPixel(it, seedX, seedY, sampleWidth, sampleHeight) < 128 }
            ?.let { ReferenceBarrier(it, opaque = Color.alpha(source.getPixel(seedX, seedY)) < 128) }
        barrier?.draw(source, sampleWidth, sampleHeight, 0, 0)
        automaticSelectionDraft = AutomaticSelectionDraft(source, x, y, screenX,
            before, selectionFeatherPixels, selectionFeatherBase,
            mode, selectionThreshold, selectionThreshold, wand = wand, barrier = barrier)
        updateAutomaticSelection(screenX)
    }

    private fun updateAutomaticSelection(screenX: Float) {
        val draft = automaticSelectionDraft ?: return
        draft.threshold = (draft.initialThreshold + (screenX - draft.startScreenX) / (320f * resources.displayMetrics.density)).coerceIn(0f, 1f)
        val smartBorder = selectionShape == SelectionShape.SMART_BORDER
        val tolerance = if (smartBorder) (8f + (1f - draft.threshold) * 56f).toInt()
            else checkNotNull(draft.wand).tolerance(selectionTransparencyTolerance, (draft.threshold * 255f).toInt())
        if (tolerance == draft.lastTolerance) return
        draft.lastTolerance = tolerance
        val page = draft.page
        val seedX = (draft.seedX * (page.width - 1)).toInt().coerceIn(0, page.width - 1)
        val seedY = (draft.seedY * (page.height - 1)).toInt().coerceIn(0, page.height - 1)
        documentSelectionState?.replaceFrom(draft.before)
        // Snap to symmetry ruler: a selection on each division too; the copies add to the touched one.
        val copies = if (draft.wand?.connected != true) emptyList() else mirroredSeeds(seedX, seedY, page.width, page.height, EditorTool.SELECT)
        composeSelectionAlpha(automaticSelectionAt(draft, page, seedX, seedY, smartBorder, tolerance), draft.mode)
        val copyMode = if (draft.mode == SelectionMode.SUBTRACT) SelectionMode.SUBTRACT else SelectionMode.ADD
        if (draft.mode != SelectionMode.INTERSECT) copies.forEach { (x, y) -> composeSelectionAlpha(automaticSelectionAt(draft, page, x, y, smartBorder, tolerance), copyMode) }
        invalidate()
    }

    private fun automaticSelectionAt(draft: AutomaticSelectionDraft, page: Bitmap, seedX: Int, seedY: Int, smartBorder: Boolean, tolerance: Int): SparseAlphaMask? {
        val wand = draft.wand
        return if (wand != null && !wand.connected) {
            val pixels = draft.pixels ?: IntArray(page.width * page.height).also { page.getPixels(it, 0, page.width, 0, 0, page.width, page.height); draft.pixels = it }
            val matched = WandColorMatch.select(pixels, pixels[seedY * page.width + seedX], tolerance)
            if (matched.none { it != 0 }) null else {
                val mask = Bitmap.createBitmap(matched, page.width, page.height, Bitmap.Config.ARGB_8888)
                try { SparseAlphaMask.fromFloodFill(mask, 0, 0, page.width, page.height, pageModelWidth, pageModelHeight) } finally { mask.recycle() }
            }
        } else {
            val pageScale = page.width / pageModelWidth.coerceAtLeast(1f)
            val region = AutoSelectFlood.fill(page, seedX, seedY, tolerance, smartBorder, selectionCloseGapLevel, pageScale,
                wand?.extras ?: ActiveCanvasPreferences.value.autoSelect, wand?.target,
                FloodFill.samplePixels(wand?.underLinePixels ?: 0f, pageScale), FloodFill.samplePixels(wand?.tipPixels ?: 0f, pageScale))
            try {
                if (region.isEmpty) null else SparseAlphaMask.fromFloodFill(
                    region.mask, region.left, region.top, page.width, page.height, pageModelWidth, pageModelHeight)
            } finally { region.mask.recycle() }
        }
    }

    /**
     * Auto select on a page larger than its sample: the applied selection is found again in page
     * pixels, so a one-pixel line still bounds it and its edge is sharp. Not contiguous matches the
     * colour band by band; Close gap and Area scaling run the flood on a part of the page around the
     * touch, grown until the area lies well inside it, and keep the sampled selection past the budget.
     * The page is drawn on the UI thread a part per turn and flooded on [fillWorker]; [land] gets the
     * selection's mask (null: the sampled selection stays). Null when the sample is the page already.
     */
    private fun automaticSelectionJob(draft: AutomaticSelectionDraft, land: (MaskTileSurface?) -> Unit): BucketFillJob? {
        val wand = draft.wand
        val smartBorder = wand == null
        val extras = wand?.extras ?: ActiveCanvasPreferences.value.autoSelect
        if (draft.lastTolerance < 0) return null
        val size = SelectionMaskCompositor.maskSize(pageModelWidth, pageModelHeight) ?: return null
        if (size == SelectionMaskCompositor.sampleSize(pageModelWidth, pageModelHeight)) return null
        val state = documentSelectionState ?: return null
        if (state.logicalWidth != size.width || state.logicalHeight != size.height) return null
        val seedX = (draft.seedX * (size.width - 1)).toInt().coerceIn(0, size.width - 1)
        val seedY = (draft.seedY * (size.height - 1)).toInt().coerceIn(0, size.height - 1)
        val pageScale = size.width / pageModelWidth.coerceAtLeast(1f)
        val gap = if (smartBorder) 0 else FloodFill.samplePixels(extras.closeGap(selectionCloseGapLevel), pageScale)
        val scaling = if (smartBorder) 0 else FloodFill.samplePixels(extras.areaScalingPixels, pageScale)
        val underLine = FloodFill.samplePixels(wand?.underLinePixels ?: 0f, pageScale)
        val tip = FloodFill.samplePixels(wand?.tipPixels ?: 0f, pageScale)
        val tolerance = draft.lastTolerance
        val closeGapLevel = selectionCloseGapLevel
        val target = wand?.target
        val tileSize = MaskTileSurface.SELECTION_TILE_SIZE
        val parts = ReferenceParts(size.width, size.height, includePaper = wand?.includePaper != false, centerLines = extras.vectorPath,
            inverted = wand?.sampling == app.inkloom.settings.RegionSampling.DRAWN, mark = draft.barrier)
        val cleanup = mutableListOf<() -> Unit>({ parts.close() })
        fun job(first: BucketFillJob.Step) = BucketFillJob(first, v5MainHandler, fillWorker) { mask -> cleanup.forEach { it() }; land(mask) }
        if (wand != null && !wand.connected) {
            // Every pixel of the touched colour, a band of the page per turn of the UI thread.
            val mask = MaskTileSurface(size.width, size.height, tileSize)
            val band = Bitmap.createBitmap(size.width, minOf(size.height, SparseAlphaMask.BAND_ROWS), Bitmap.Config.ARGB_8888)
            val pixels = IntArray(size.width * band.height)
            val write = mask.beginWrite("matching colours")
            cleanup += { write.close(); band.recycle() }
            var seed = 0
            var top = 0
            lateinit var next: () -> BucketFillJob.Step
            next = {
                val rows = minOf(band.height, size.height - top)
                band.eraseColor(Color.TRANSPARENT)
                parts.draw(band, 0, top)
                band.getPixels(pixels, 0, size.width, 0, 0, size.width, rows)
                val alpha = ByteArray(size.width * rows) { if (WandColorMatch.matches(pixels[it], seed, tolerance)) 255.toByte() else 0 }
                write.replaceAlpha(PixelRect(0, top, size.width, top + rows), alpha)
                top += rows
                if (top < size.height) BucketFillJob.Step.Ui(next)
                else BucketFillJob.Step.Done(mask.also { write.commit().close() }.takeUnless(MaskTileSurface::isEmpty))
            }
            return job(BucketFillJob.Step.Ui {
                val touched = Bitmap.createBitmap(size.width, 1, Bitmap.Config.ARGB_8888)
                seed = try { parts.draw(touched, 0, seedY); touched.getPixel(seedX, 0) } finally { touched.recycle() }
                BucketFillJob.Step.Ui(next)
            })
        }
        // The symmetry copies join the touched area, as in the sampled selection.
        val copies = if (smartBorder || draft.mode == SelectionMode.INTERSECT) emptyList()
            else mirroredSeeds(seedX, seedY, size.width, size.height, EditorTool.SELECT)
        val seeds = listOf(seedX to seedY) + copies
        if (gap != 0 || scaling != 0) {
            val growth = RegionFloodGrowth(size, seeds, 2 * (gap + kotlin.math.abs(scaling) + underLine + tip) + 2, tileSize) { region, x, y ->
                AutoSelectFlood.fill(region, x, y, tolerance, smartBorder = false, closeGapLevel, pageScale, extras,
                    targetColor = target, underLinePixels = underLine, tipPixels = tip)
            }
            cleanup += { growth.close() }
            fun draw(): BucketFillJob.Step {
                val region = growth.draw(parts) ?: return BucketFillJob.Step.Done(null)
                return BucketFillJob.Step.Work {
                    when (val found = growth.flood(region)) {
                        null -> BucketFillJob.Step.Ui(::draw)
                        else -> BucketFillJob.Step.Done(found.getOrNull())
                    }
                }
            }
            return job(BucketFillJob.Step.Ui(::draw))
        }
        if (app.inkloom.engine.v5.fill.PageFill.workingBytes(size.width, size.height) > app.inkloom.engine.v5.fill.PageFill.BUDGET_BYTES) return null
        val pageSeeds = app.inkloom.engine.v5.fill.PageFill.inside(seeds.map { (x, y) -> app.inkloom.engine.v5.fill.PageFill.seed(x, y) }, size.width, size.height)
        val antiAlias = smartBorder || extras.antiAlias
        val render = app.inkloom.engine.v5.fill.PageFill.Renderer { band, top -> parts.draw(band, 0, top); true }
        var reader: app.inkloom.engine.v5.fill.PageFill.BandReader? = null
        cleanup += { reader?.close(); reader = null }
        lateinit var band: () -> BucketFillJob.Step
        fun start(): BucketFillJob.Step {
            val colour = app.inkloom.engine.v5.fill.PageFill.target(size.width, pageSeeds, target, render) ?: return BucketFillJob.Step.Done(null)
            val differences = app.inkloom.engine.v5.fill.PageFill.Differences(size.width, size.height, colour)
            reader = app.inkloom.engine.v5.fill.PageFill.BandReader(differences, render)
            band = {
                if (!checkNotNull(reader).next()) BucketFillJob.Step.Done(null)
                else if (!differences.complete) BucketFillJob.Step.Ui(band)
                else {
                    reader?.close(); reader = null
                    BucketFillJob.Step.Work {
                        BucketFillJob.Step.Done(app.inkloom.engine.v5.fill.PageFill.coverage(differences, pageSeeds, tolerance, antiAlias,
                            underLinePixels = underLine, tipPixels = tip, tileSize = tileSize))
                    }
                }
            }
            return BucketFillJob.Step.Ui(band)
        }
        return job(BucketFillJob.Step.Ui(::start))
    }

    private fun finishAutomaticSelection(apply: Boolean) {
        val draft = automaticSelectionDraft ?: return
        automaticSelectionDraft = null
        selectionModeOverride = null
        if (apply) {
            selectionThreshold = draft.threshold
            val state = documentSelectionState
            val refreshHistory = recordSelectionHistory(state, draft.before, draft.radius, draft.base)
            onSelectionThresholdChanged(draft.threshold)
            // The selection in page pixels lands later, on the sampled one, unless something has changed the selection since.
            val revision = state?.revision
            pendingWandSelection = automaticSelectionJob(draft) { mask ->
                pendingWandSelection = null
                if (mask == null || state == null || state !== documentSelectionState || state.revision != revision) return@automaticSelectionJob
                state.replaceFrom(draft.before)
                composeSelectionAlpha(SparseAlphaMask.fromSurface(mask), draft.mode)
                refreshHistory()
                invalidate()
            }?.also(BucketFillJob::start)
        } else {
            documentSelectionState?.replaceFrom(draft.before)
            selectionFeatherPixels = draft.radius
            selectionFeatherBase = draft.base
            rebuildSelectionDerivedState()
        }
        draft.page.recycle()
        invalidate()
    }

    fun selectColorRange(targetColor: Int, tolerance: Float, includeAlpha: Boolean): Boolean {
        commitSelectionContour()
        finishAutomaticSelection(false)
        val exactMask = colorRangeMask(null, null, targetColor, tolerance, includeAlpha, includePaper = true) ?: return false
        val selectionState = documentSelectionState
        val beforeAlpha = selectionState?.snapshot()
        composeSelectionAlpha(exactMask, selectionMode)
        if (selectionMode == SelectionMode.REPLACE) selectionFeatherPixels = 0f
        recordSelectionHistory(selectionState, beforeAlpha)
        invalidate()
        return true
    }

    /**
     * A colour-range selection in the selection's own pixels, the reference drawn in bands: every
     * pixel within [tolerance] of [targetColor], or of the colour at ([pageX], [pageY]) when it is null.
     */
    private fun colorRangeMask(pageX: Float?, pageY: Float?, targetColor: Int?, tolerance: Float, includeAlpha: Boolean,
                               includePaper: Boolean): SparseAlphaMask? {
        val size = SelectionMaskCompositor.maskSize(pageModelWidth, pageModelHeight) ?: return null
        return ReferenceParts(size.width, size.height, includePaper, centerLines = false).use { parts ->
            val target = targetColor ?: run {
                val x = ((pageX ?: 0f).coerceIn(0f, 1f) * size.width).toInt().coerceIn(0, size.width - 1)
                val y = ((pageY ?: 0f).coerceIn(0f, 1f) * size.height).toInt().coerceIn(0, size.height - 1)
                val row = Bitmap.createBitmap(size.width, 1, Bitmap.Config.ARGB_8888)
                try { parts.draw(row, 0, y); row.getPixel(x, 0) } finally { row.recycle() }
            }
            SparseAlphaMask.fromColorRangeBands(size.width, size.height, target, tolerance, includeAlpha) { band, top -> parts.draw(band, 0, top) }
        }
    }

    /**
     * Select > Select color gamut: the colour at ([pageX], [pageY]) (fractions of the page
     * view) on the referred layers, and every pixel within [errorMargin] (0..1) of it, made the
     * selection, added to it or taken from it by [mode]. A null [reference] refers to the editing
     * layer alone (Refer multiple off). One undoable step.
     */
    fun selectColorGamutAt(pageX: Float, pageY: Float, errorMargin: Float, reference: ReferenceTarget?, mode: SelectionMode): Boolean {
        commitSelectionContour()
        finishAutomaticSelection(false)
        finishSelectionTransform(apply = true)
        val previous = referenceTargetOverride
        referenceTargetOverride = reference ?: ReferenceTarget.ACTIVE_LAYER
        val gamut = try { colorRangeMask(pageX, pageY, null, errorMargin, true, includePaper = reference != null) }
            finally { referenceTargetOverride = previous }
        if (gamut == null && mode != SelectionMode.REPLACE) return false
        val selectionState = documentSelectionState
        val beforeAlpha = selectionState?.snapshot()
        composeSelectionAlpha(gamut, mode)
        if (mode == SelectionMode.REPLACE) selectionFeatherPixels = 0f
        recordSelectionHistory(selectionState, beforeAlpha)
        invalidate()
        return true
    }

    /** The selection as it is now, to put back with [restoreSelection]. */
    internal fun selectionSnapshot(): MaskTileSurfaceSnapshot? = documentSelectionState?.snapshot()

    /** Puts back the selection [before] was taken of, as one undoable step. */
    internal fun restoreSelection(before: MaskTileSurfaceSnapshot?) {
        val state = documentSelectionState
        val now = state?.snapshot()
        replaceSelectionAlphaMask(before?.let(SparseAlphaMask::fromSnapshot), resetFeather = false)
        recordSelectionHistory(state, now)
        invalidate()
    }

    /**
     * Select > Select overlapping vectors ([containedOnly] false) and Select vectors within
     * area (true): the active vector layer's lines the selection touches, or holds whole, picked for
     * the Object tool. Returns how many, or null when the layer is not a vector layer.
     */
    internal fun pickVectorsInSelection(containedOnly: Boolean): Int? {
        val ids = selectedVectorIds(containedOnly) ?: return null
        vectorLinePicker.set(activeLayerId, ids)
        invalidate()
        return ids.size
    }

    /** View > Show vector path: every shown vector layer's lines drawn as their centre paths. */
    var showVectorPaths: Boolean = false
        set(value) { if (field == value) return; field = value; invalidate() }

    /** View > Show tone area: tone layers' areas filled with a flat colour over the page. */
    var showToneArea: Boolean = false
        set(value) { if (field == value) return; field = value; toneAreaMasks.clear(); invalidate() }

    private val viewPathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF2F80ED.toInt() }
    private val toneAreaPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = android.graphics.PorterDuffColorFilter(TONE_AREA_COLOR, android.graphics.PorterDuff.Mode.SRC_IN)
    }
    private val toneAreaMasks = HashMap<MaskTileSurfaceSnapshot, SparseAlphaMask?>()

    private fun shownLayers(): List<app.inkloom.document.InkLayer> = boundDocumentLayers.orEmpty().let { layers ->
        layers.filter { app.inkloom.document.LayerHierarchy.effectiveVisible(layers, it) }
    }

    private fun drawVectorPaths(canvas: Canvas) {
        if (!showVectorPaths) return
        viewPathPaint.strokeWidth = resources.displayMetrics.density / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
        viewPathPaint.color = (ActiveCanvasPreferences.value.vectorPathColor.toInt() and 0x00FFFFFF) or
            ((ActiveCanvasPreferences.value.display.vectorPathOpacity.coerceIn(0f, 1f) * 255).roundToInt() shl 24)
        shownLayers().forEach { layer ->
            val content = vectorContent(layer.id) ?: return@forEach
            val frame = vectorFrame(rasterTileSurfaceFor(layer.id) ?: return@forEach)
            val sx = width / frame.width.toFloat(); val sy = height / frame.height.toFloat()
            content.strokes.forEach { stroke ->
                val path = Path()
                for (i in 0 until stroke.pointCount) {
                    val x = frame.pixelX(stroke.x(i)) * sx; val y = frame.pixelY(stroke.y(i)) * sy
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                canvas.drawPath(path, viewPathPaint)
            }
        }
    }

    private fun drawToneAreas(canvas: Canvas) {
        if (!showToneArea) return
        val rect = android.graphics.RectF(0f, 0f, width.toFloat(), height.toFloat())
        shownLayers().filter { it.generator is app.inkloom.document.LayerGenerator.Tone }.forEach { layer ->
            val snapshot = layerMaskSurfaces[layer.id]?.takeIf { layerMasks[layer.id]?.enabled == true }
            if (snapshot == null) { canvas.drawRect(rect, Paint().apply { color = TONE_AREA_COLOR }); return@forEach }
            toneAreaMasks.getOrPut(snapshot) { SparseAlphaMask.fromSnapshot(snapshot) }?.draw(canvas, rect, toneAreaPaint)
        }
    }

    /** View > Selection border: whether the selection's marching ants show. */
    var showSelectionBorder: Boolean = true
        set(value) { if (field == value) return; field = value; invalidate() }

    /** Edit > Advanced fill's blending mode while it paints. */
    private var advancedFillBlend: app.inkloom.brushpresetv5.BrushBlendMode? = null

    /**
     * Edit > Advanced fill on the selection ([request]): the whole selection, or with Fill closed area
     * the areas the referred lines close off inside it; narrowed to the target colour, grown or shrunk by
     * area scaling, anti-aliased against the lines, in the request's colour, opacity and blending mode. A
     * null colour erases (Transparent color). One undoable step; false without a selection.
     */
    internal fun advancedFill(request: AdvancedFillRequest): Boolean {
        PerformedCommands.report(app.inkloom.settings.CommandCatalog.ADVANCED_FILL)
        finishSelectionTransform(apply = true)
        if (rejectLayerContentEdit()) return false
        val selection = selectionMaskForRasterTools()?.takeUnless { it.isEmpty } ?: return false
        awaitRasterIdle()
        val options = request.mask
        val colorArgb = request.colorArgb
        advancedFillBlend = request.blendMode
        try {
            if (!options.closedArea && options.target == app.inkloom.document.AdvancedFillTarget.ALL && request.areaScalingPixels == 0f) {
                if (colorArgb == null) { (onSparseEraseCommitted ?: return false)(selection); return true }
                (onSparseFillCommitted ?: return false)(selection, colorArgb.toUInt().toLong(), request.opacity.coerceIn(0f, 1f), 0)
                return true
            }
            return advancedFillMasked(request, selection)
        } finally {
            advancedFillBlend = null
        }
    }

    private fun advancedFillMasked(request: AdvancedFillRequest, selection: MaskTileSurfaceSnapshot): Boolean {
        val options = request.mask
        val colorArgb = request.colorArgb
        val bounds = selection.nonZeroBounds() ?: return false
        val (sampleWidth, sampleHeight) = regionToolSample(bounds.width / selection.logicalWidth.toFloat(),
            bounds.height / selection.logicalHeight.toFloat(), 2 * EncloseFill.MAX_PIXELS + 64 + 2, LEAN_REGION_BYTES_PER_PIXEL) ?: return false
        val modelToSample = sampleWidth / pageModelWidth.coerceAtLeast(1f)
        val closeGap = (request.closeGapPixels * modelToSample).roundToInt().coerceIn(0, EncloseFill.MAX_PIXELS)
        val scaling = (request.areaScalingPixels * modelToSample).roundToInt().coerceIn(-64, 64)
        val underLine = if (scaling != 0 || pixelArt) 0 else (ENCLOSE_UNDER_LINE_MODEL_PIXELS * modelToSample).roundToInt().coerceIn(0, EncloseFill.MAX_PIXELS)
        val margin = closeGap + underLine + kotlin.math.abs(scaling) + 2
        val left = (bounds.left * sampleWidth / selection.logicalWidth - margin).coerceIn(0, sampleWidth - 1)
        val top = (bounds.top * sampleHeight / selection.logicalHeight - margin).coerceIn(0, sampleHeight - 1)
        val right = (ceil(bounds.right * sampleWidth / selection.logicalWidth.toFloat()).toInt() + margin).coerceIn(left + 1, sampleWidth)
        val bottom = (ceil(bounds.bottom * sampleHeight / selection.logicalHeight.toFloat()).toInt() + margin).coerceIn(top + 1, sampleHeight)
        val cropWidth = right - left
        val cropHeight = bottom - top
        val scanned = pageHasImportedBackground && !excludeImportedBackgroundFromReference
        val previousReference = referenceTargetOverride
        referenceTargetOverride = if (!request.referMultiple) ReferenceTarget.ACTIVE_LAYER
            else referenceTarget.takeUnless { it == ReferenceTarget.ACTIVE_LAYER } ?: ReferenceTarget.ALL_VISIBLE
        val edges = if (!request.imageBorder) app.inkloom.document.AdvancedFillMask.Edges.NONE
            else app.inkloom.document.AdvancedFillMask.Edges(left == 0, top == 0, right == sampleWidth, bottom == sampleHeight)
        val leanOptions = options.copy(closeGapPixels = closeGap, areaScalingPixels = scaling, underLinePixels = underLine, imageBorder = edges,
            inkLines = scanned, antiAlias = options.antiAlias && !pixelArt)
        val area = PixelRect(left, top, right, bottom)
        val mask = try {
            ReferenceParts(sampleWidth, sampleHeight, includePaper = scanned,
                excludeLayerIds = if (colorArgb == null && request.referMultiple) setOf(activeLayerId) else emptySet(), centerLines = request.vectorPath).use { parts ->
                // Area scaling may overfill past the selection; otherwise the fill stays inside it.
                leanRegionMask(parts, sampleWidth, sampleHeight, area, selectionRows(selection, sampleWidth, sampleHeight, area),
                    clipTo = selection.takeIf { scaling <= 0 }) { rows, coverage, sink ->
                    app.inkloom.document.LeanAdvancedFill.compute(cropWidth, cropHeight, rows, coverage, leanOptions, sink)
                }
            }
        } finally { referenceTargetOverride = previousReference } ?: return false
        val opacity = request.opacity.coerceIn(0f, 1f)
        if (colorArgb == null) (onSparseEraseCommitted ?: return false)(mask.snapshot())
        else (onSparseFillCommitted ?: return false)(mask.snapshot(), colorArgb.toUInt().toLong(), opacity, 0)
        return true
    }

    /** The selection's coverage over [area] of a [pageWidth] × [pageHeight] page, row by row. */
    private fun selectionRows(selection: MaskTileSurfaceSnapshot, pageWidth: Int, pageHeight: Int, area: PixelRect) =
        app.inkloom.document.LeanAdvancedFill.Coverage { top, count, into ->
            for (row in 0 until count) for (x in 0 until area.width) into[row * area.width + x] = RasterSelectionContent.selectionAlphaAtPixel(
                selection, area.left + x, area.top + top + row, pageWidth, pageHeight).toByte()
        }

    /**
     * A lean region fill ([run]) on [area] of a [pageWidth] × [pageHeight] page, the reference drawn
     * from [parts] in bands, as a mask over the page; multiplied by [clipTo] (a selection) when given.
     * Null when nothing fills.
     */
    private fun leanRegionMask(parts: ReferenceParts, pageWidth: Int, pageHeight: Int, area: PixelRect,
                               coverage: app.inkloom.document.LeanAdvancedFill.Coverage, clipTo: MaskTileSurfaceSnapshot?,
                               run: (app.inkloom.document.LeanAdvancedFill.Rows, app.inkloom.document.LeanAdvancedFill.Coverage,
                                     app.inkloom.document.LeanAdvancedFill.Sink) -> Unit): app.inkloom.engine.v5.surface.MaskTileSurface? {
        val band = Bitmap.createBitmap(area.width, minOf(area.height, app.inkloom.document.LeanAdvancedFill.BAND_ROWS), Bitmap.Config.ARGB_8888)
        val surface = app.inkloom.engine.v5.surface.MaskTileSurface(pageWidth, pageHeight)
        var any = false
        try {
            surface.beginWrite("region fill").use { write ->
                run({ top, count, into ->
                    band.eraseColor(Color.TRANSPARENT)
                    parts.draw(band, area.left, area.top + top)
                    band.getPixels(into, 0, area.width, 0, 0, area.width, count)
                }, coverage) { top, count, values ->
                    if (clipTo != null) for (index in 0 until count * area.width) {
                        val v = values[index].toInt() and 255
                        if (v == 0) continue
                        val s = RasterSelectionContent.selectionAlphaAtPixel(clipTo, area.left + index % area.width, area.top + top + index / area.width,
                            pageWidth, pageHeight)
                        values[index] = ((v * s + 127) / 255).toByte()
                    }
                    if (values.any { it.toInt() != 0 }) {
                        any = true
                        write.composeAlpha(PixelRect(area.left, area.top + top, area.right, area.top + top + count), values,
                            mode = app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE)
                    }
                }
                write.commit().close()
            }
        } finally {
            band.recycle()
        }
        return surface.takeIf { any }
    }

    /**
     * Pastes vector [lines] (page units) on the active vector layer, moved by [dx], [dy] page
     * fractions, as one undoable step, and picks them for the Object tool. False off a vector layer.
     */
    internal fun pasteVectorLines(lines: List<app.inkloom.document.VectorStroke>, dx: Float, dy: Float): Boolean {
        if (vectorContent() == null || lines.isEmpty()) return false
        var pasted: Set<String> = emptySet()
        val changed = editVectorLayer { content, _ ->
            val (next, ids) = app.inkloom.document.VectorLineClipboard.pasted(content, lines, dx, dy)
            pasted = ids
            next
        }
        if (changed) { vectorLinePicker.set(activeLayerId, pasted); invalidate() }
        return changed
    }

    /** The freehand and corner lassos have their own edge smoothing and may take only the areas they enclose. */
    private val lassoShape: Boolean get() = selectionShape == SelectionShape.FREEFORM || selectionShape == SelectionShape.POLYLINE
    private val outlineAntiAlias: Boolean get() = !lassoShape || ActiveCanvasPreferences.value.autoSelect.lassoAntiAlias

    private fun selectWithLasso(polygon: List<StrokePoint>) {
        if (polygon.size >= 3 && lassoShape && ActiveCanvasPreferences.value.autoSelect.lassoEnclosed) selectEnclosedAreas(polygon)
        else selectWithLasso(polygon, exactMask = null)
    }

    private fun selectWithCanonicalLasso(contour: CanonicalLassoContour) {
        val width = pageModelWidth.coerceAtLeast(1f)
        val height = pageModelHeight.coerceAtLeast(1f)
        val polygon = contour.points.map { point -> StrokePoint(point.x / width, point.y / height) }
        if (ActiveCanvasPreferences.value.autoSelect.lassoEnclosed) { selectEnclosedAreas(polygon); return }
        val logicalWidth = documentSelectionState?.logicalWidth
            ?: SelectionMaskCompositor.maskSize(pageModelWidth, pageModelHeight)?.width
            ?: return
        val logicalHeight = documentSelectionState?.logicalHeight
            ?: SelectionMaskCompositor.maskSize(pageModelWidth, pageModelHeight)?.height
            ?: return
        val exact = SelectionMaskRasterizer.rasterize(
            contour = contour,
            documentWidth = pageModelWidth.coerceAtLeast(1f),
            documentHeight = pageModelHeight.coerceAtLeast(1f),
            logicalWidth = logicalWidth,
            logicalHeight = logicalHeight,
            antiAlias = outlineAntiAlias,
        )?.let(SparseAlphaMask::fromSnapshot)
        selectWithLasso(polygon, exact)
    }

    private fun selectWithLasso(polygon: List<StrokePoint>, exactMask: SparseAlphaMask?) {
        if (polygon.size < 3) return
        val selectionState = documentSelectionState
        val beforeAlpha = selectionState?.snapshot()
        val mode = selectionModeOverride ?: selectionMode
        selectionModeOverride = null
        composeSelectionAlpha(
            exactMask ?: rasterizeSelectionPolygonV5(polygon),
            mode,
        )
        if (mode == SelectionMode.REPLACE) selectionFeatherPixels = 0f
        recordSelectionHistory(selectionState, beforeAlpha)
        invalidate()
    }

    private fun rasterizeSelectionPolygonV5(polygon: List<StrokePoint>): SparseAlphaMask? {
        if (polygon.size < 3) return null
        val logicalWidth = documentSelectionState?.logicalWidth
            ?: SelectionMaskCompositor.maskSize(pageModelWidth, pageModelHeight)?.width
            ?: return null
        val logicalHeight = documentSelectionState?.logicalHeight
            ?: SelectionMaskCompositor.maskSize(pageModelWidth, pageModelHeight)?.height
            ?: return null
        val contour = CanonicalLassoContour(
            points = polygon.map { point ->
                DocumentPoint(
                    point.x.coerceIn(0f, 1f) * pageModelWidth.coerceAtLeast(1f),
                    point.y.coerceIn(0f, 1f) * pageModelHeight.coerceAtLeast(1f),
                )
            },
            closed = true,
        )
        return SelectionMaskRasterizer.rasterize(
            antiAlias = outlineAntiAlias,
            contour = contour,
            documentWidth = pageModelWidth.coerceAtLeast(1f),
            documentHeight = pageModelHeight.coerceAtLeast(1f),
            logicalWidth = logicalWidth,
            logicalHeight = logicalHeight,
        )?.let(SparseAlphaMask::fromSnapshot)
    }

    /** Records the selection step; the returned function takes the selection as it is now as the step's result (a late refinement). */
    private fun recordSelectionHistory(
        state: DocumentSelectionState?,
        beforeAlpha: MaskTileSurfaceSnapshot?,
        beforeRadius: Float = selectionFeatherPixels,
        beforeBase: MaskTileSurfaceSnapshot? = selectionFeatherBase,
    ): () -> Unit {
        state ?: return {}
        beforeAlpha ?: return {}
        var afterAlpha = state.snapshot()
        val afterRadius = selectionFeatherPixels
        val afterBase = selectionFeatherBase
        fun restore(alpha: MaskTileSurfaceSnapshot, radius: Float, base: MaskTileSurfaceSnapshot?) {
            state.replaceFrom(alpha)
            selectionFeatherPixels = radius
            selectionFeatherBase = base
            rebuildSelectionDerivedState()
        }
        recordExternalEdit(
            undo = { restore(beforeAlpha, beforeRadius, beforeBase) },
            redo = { restore(afterAlpha, afterRadius, afterBase) }, step = HistoryStep.SELECTION,
        )
        updateSelectionColorFill()
        return { afterAlpha = state.snapshot() }
    }

    @VisibleForTesting
    internal fun flushRealtimeToolFrame() {
        if (smudgeFrameScheduled || hasPendingSmudge) flushSmudgeFrame()
        if (liquifyFrameScheduled || hasPendingLiquify) flushLiquifyFrame()
    }

    /** The full-screen proxy receives screen-space contacts. Drawing contacts are mapped into the
     * page once, while navigation remains in screen space so pan deltas do not shrink with zoom. */
    internal fun proxyContactUsesPageCoordinates(event: MotionEvent): Boolean {
        if (forceNavigation || viewportGestureActive) return false
        val stylusIndex = (0 until event.pointerCount).firstOrNull { index ->
            event.getToolType(index) in STYLUS_TOOL_TYPES
        }
        if (stylusIndex != null) {
            return resolveStylusButtonAction(event.buttonState) != StylusButtonAction.HAND
        }
        if (event.pointerCount != 1) return false
        val elapsedSinceStylus = if (lastStylusSeenAt == Long.MIN_VALUE) Long.MAX_VALUE else event.eventTime - lastStylusSeenAt
        val selectionDrawContact = tool == EditorTool.SELECT || imageCanvasTransform != null
        return (fingerDrawingEnabled || selectionDrawContact) &&
            event.getTouchMajor(0) < StylusInputClassifier.PALM_TOUCH_MAJOR_PX &&
            (selectionDrawContact || elapsedSinceStylus !in 0..StylusInputClassifier.RECENT_STYLUS_WINDOW_MS)
    }

    internal fun viewportState(): ViewportState = ViewportState(
        viewportScale,
        viewportPanX,
        viewportPanY,
        viewportRotationDegrees,
        viewportMirrored,
        viewportFlippedVertically,
    )


    private fun updateContinuousPlotInput(x: Float, y: Float, pressure: Float, tilt: Float, orientation: Float) {
        continuousPlotX = x.coerceIn(0f, 1f)
        continuousPlotY = y.coerceIn(0f, 1f)
        continuousPlotPressure = pressure
        continuousPlotTilt = tilt
        continuousPlotOrientation = orientation
    }

    private fun startContinuousPlot() {
        stopContinuousPlot()
        continuousPlotActive = true
        postDelayed(continuousPlotRunnable, CONTINUOUS_PLOT_INTERVAL_MS)
    }

    private fun stopContinuousPlot() {
        continuousPlotActive = false
        removeCallbacks(continuousPlotRunnable)
    }

    /** The bucket's pen down: the area under it, and with [extendFillGesture] every area the drag passes. */
    @Suppress("UNUSED_PARAMETER")
    private fun beginFillGesture(normalizedX: Float, normalizedY: Float, rawX: Float) {
        finishPendingFill()
        fillGestureSelection = if (hasSelection()) selectionMaskForRasterTools()?.takeUnless { it.isEmpty } else null
        fillSensitivityNow = fillSensitivity
        fillDrag = null
        fillPageSeeds.clear()
        val safeWidth = width.coerceAtLeast(1)
        val safeHeight = height.coerceAtLeast(1)
        val sampleScale = minOf(1f, FILL_MAX_SAMPLE_DIMENSION / maxOf(safeWidth, safeHeight).toFloat())
        val sampleWidth = (safeWidth * sampleScale).toInt().coerceAtLeast(1)
        val sampleHeight = (safeHeight * sampleScale).toInt().coerceAtLeast(1)
        val source = renderDocumentPageBitmap(
            sampleWidth,
            sampleHeight,
            includePaper = fillIncludesPaper(),
        )
        fillSourceBitmap = source
        fillDrag = FillDragGesture(sampleWidth, sampleHeight)
        fillSeedX = (normalizedX.coerceIn(0f, 1f) * sampleWidth).toInt().coerceIn(0, sampleWidth - 1)
        fillSeedY = (normalizedY.coerceIn(0f, 1f) * sampleHeight).toInt().coerceIn(0, sampleHeight - 1)
        val touched = source.getPixel(fillSeedX, fillSeedY)
        val marks = listOfNotNull(
            if (ActiveCanvasPreferences.value.fill.ignoreFilled) rasterTileSurfaceFor(activeLayerId)?.let { FilledPassage(it, inkColor, touched) } else null,
            // Any selected pixel is open: the selection's own soft edge then shapes the fill's.
            fillGestureSelection?.takeUnless { ActiveCanvasPreferences.value.fill.detectThroughSelection }?.let {
                ReferenceBarrier(it.thresholded(1), opaque = Color.alpha(touched) < 128, outside = true)
            },
        )
        fillGestureMark = if (marks.isEmpty()) null else ReferenceMark { target, pageWidth, pageHeight, left, top ->
            marks.forEach { it.draw(target, pageWidth, pageHeight, left, top) }
        }
        fillGestureMark?.draw(source, sampleWidth, sampleHeight, 0, 0)
        fillPreviewTolerance = -1
        recomputeFillPreview(force = true)
    }

    /** Whether the bucket has nothing to look for at a point of the page (0..1): outside the selection it may not see past. */
    private fun fillLeavesPoint(x: Float, y: Float): Boolean {
        val selection = fillGestureSelection
        return !ActiveCanvasPreferences.value.fill.detectThroughSelection && selection != null && app.inkloom.engine.v5.surface.RasterSelectionContent.selectionAlphaAtPixel(selection,
                (x * selection.logicalWidth).toInt().coerceIn(0, selection.logicalWidth - 1),
                (y * selection.logicalHeight).toInt().coerceIn(0, selection.logicalHeight - 1), selection.logicalWidth, selection.logicalHeight) == 0
    }

    /** The bucket dragged: each closed area the pen passes over joins the one fill. */
    private fun extendFillGesture(normalizedX: Float, normalizedY: Float) {
        val drag = fillDrag ?: return
        val source = fillSourceBitmap ?: return
        val x = (normalizedX.coerceIn(0f, 1f) * drag.width).toInt()
        val y = (normalizedY.coerceIn(0f, 1f) * drag.height).toInt()
        if (drag.extend(x, y, mirror = { mx, my -> mirroredSeeds(mx, my, drag.width, drag.height) }) { seedX, seedY -> fillCoverageAt(source, seedX, seedY) }) {
            showFillDrag(source, drag)
            invalidate()
        }
    }

    /** Snap to symmetry ruler: the point ([x], [y]) of a [w] by [h] sample on the ruler's other divisions. */
    private fun mirroredSeeds(x: Int, y: Int, w: Int, h: Int, tool: EditorTool = activeTool ?: this.tool): List<Pair<Int, Int>> =
        symmetryCopies(w.toFloat(), h.toFloat(), tool).drop(1).mapNotNull { copy ->
            val (mx, my) = copy.map(x + .5f, y + .5f)
            val px = kotlin.math.floor(mx).toInt(); val py = kotlin.math.floor(my).toInt()
            if (px in 0 until w && py in 0 until h) px to py else null
        }

    /** One area's coverage from ([seedX], [seedY]) with the fill tool's settings, or null when nothing fills there. */
    private fun fillCoverageAt(source: Bitmap, seedX: Int, seedY: Int): FillDragGesture.Coverage? {
        if (fillLeavesPoint((seedX + .5f) / source.width, (seedY + .5f) / source.height)) return null
        val modelToSample = source.width / pageModelWidth.coerceAtLeast(1f)
        val result = FloodFill.fill(
            source,
            seedX,
            seedY,
            fillTolerance(),
            closeGapPixels = FloodFill.samplePixels(fillCloseGapPixels, modelToSample),
            areaScalingPixels = FloodFill.samplePixels(fillGrowPixels, modelToSample),
            targetColor = fillTarget(),
            expansionShape = fillExpansionShape,
            antiAlias = fillSmooth,
            connectedOnly = fillConnected(),
            narrowAreas = fillNarrowAreas,
            underLinePixels = fillUnderLine(modelToSample),
        )
        try {
            if (result.isEmpty) return null
            fillPageSeeds += (seedX + .5f) / source.width to (seedY + .5f) / source.height
            val pixels = IntArray(result.width * result.height)
            result.mask.getPixels(pixels, 0, result.width, 0, 0, result.width, result.height)
            return FillDragGesture.Coverage(ByteArray(pixels.size) { (pixels[it] ushr 24).toByte() },
                result.left, result.top, result.width, result.height)
        } finally {
            result.mask.recycle()
        }
    }

    /** The fill so far as the preview, which the pen up commits. */
    private fun showFillDrag(source: Bitmap, drag: FillDragGesture) {
        fillPreviewMask?.recycle()
        fillPreviewMask = null
        if (!drag.isEmpty) {
            val cropWidth = drag.right - drag.left + 1
            val cropHeight = drag.bottom - drag.top + 1
            val found = Bitmap.createBitmap(drag.maskPixels(), cropWidth, cropHeight, Bitmap.Config.ARGB_8888)
            val mask = fillGestureSelection?.let { selection ->
                found.copy(Bitmap.Config.ARGB_8888, true).also {
                    found.recycle()
                    RasterSelectionMask(selection, source.width, source.height).apply(it, Rect(drag.left, drag.top, drag.right + 1, drag.bottom + 1))
                }
            } ?: found
            fillPreviewMask = SelectionMaskCompositor.clipRegion(mask, drag.left, drag.top, source.width, source.height, null)
            if (fillPreviewMask !== mask) mask.recycle()
        }
        val safeWidth = source.width.coerceAtLeast(1).toFloat()
        val safeHeight = source.height.coerceAtLeast(1).toFloat()
        fillPreviewLeft = drag.left / safeWidth
        fillPreviewTop = drag.top / safeHeight
        fillPreviewWidth = if (fillPreviewMask == null) 0f else (drag.right - drag.left + 1) / safeWidth
        fillPreviewHeight = if (fillPreviewMask == null) 0f else (drag.bottom - drag.top + 1) / safeHeight
        fillPreviewComputedAt = SystemClock.uptimeMillis()
    }

    private fun recomputeFillPreview(force: Boolean) {
        val source = fillSourceBitmap ?: return
        val drag = fillDrag ?: return
        // The pen down's own area; later areas come from the drag, so the pen up keeps them all.
        if (force && drag.isFresh) {
            drag.extend(fillSeedX, fillSeedY, mirror = { mx, my -> mirroredSeeds(mx, my, drag.width, drag.height) }) { seedX, seedY -> fillCoverageAt(source, seedX, seedY) }
            showFillDrag(source, drag)
        }
        fillPreviewTolerance = fillTolerance()
    }

    /**
     * The bucket in canvas pixels: the areas the gesture found on the screen-sized preview,
     * filled again from the page rendered in bands at the canvas's size, a band per turn of the UI
     * thread, the flood on [fillWorker]. Close gap and Area scaling go to [regionFillJob].
     */
    private fun pageFillJob(sampled: SampledFill): BucketFillJob? {
        if (fillPageSeeds.isEmpty() || fillCloseGapPixels != 0f || fillGrowPixels != 0f) return null
        val size = fillCanvasSize() ?: return null
        if (onSparseFillCommitted == null) return null
        if (app.inkloom.engine.v5.fill.PageFill.workingBytes(size.width, size.height) > app.inkloom.engine.v5.fill.PageFill.BUDGET_BYTES) return null
        val seeds = app.inkloom.engine.v5.fill.PageFill.inside(fillPageSeeds.map { (x, y) ->
            app.inkloom.engine.v5.fill.PageFill.seed((x * size.width).toInt().coerceIn(0, size.width - 1), (y * size.height).toInt().coerceIn(0, size.height - 1))
        }, size.width, size.height)
        val includePaper = fillIncludesPaper()
        val tolerance = fillTolerance()
        val targetColor = fillTarget()
        val antiAlias = fillSmooth; val connectedOnly = fillConnected()
        val underLine = fillUnderLine(size.width / pageModelWidth.coerceAtLeast(1f))
        val parts = ReferenceParts(size.width, size.height, includePaper, mark = fillGestureMark)
        val render = app.inkloom.engine.v5.fill.PageFill.Renderer { band, top -> parts.draw(band, 0, top); true }
        var reader: app.inkloom.engine.v5.fill.PageFill.BandReader? = null
        fun release() { reader?.close(); reader = null; parts.close() }
        lateinit var band: () -> BucketFillJob.Step
        fun start(): BucketFillJob.Step {
            val target = app.inkloom.engine.v5.fill.PageFill.target(size.width, seeds, targetColor, render)
                ?: return BucketFillJob.Step.Done(null)
            val differences = app.inkloom.engine.v5.fill.PageFill.Differences(size.width, size.height, target)
            reader = app.inkloom.engine.v5.fill.PageFill.BandReader(differences, render)
            band = {
                val current = checkNotNull(reader)
                if (!current.next()) BucketFillJob.Step.Done(null)
                else if (!differences.complete) BucketFillJob.Step.Ui(band)
                else {
                    release()
                    BucketFillJob.Step.Work {
                        BucketFillJob.Step.Done(app.inkloom.engine.v5.fill.PageFill.coverage(differences, seeds, tolerance, antiAlias, connectedOnly, underLine))
                    }
                }
            }
            return BucketFillJob.Step.Ui(band)
        }
        return BucketFillJob(BucketFillJob.Step.Ui(::start), v5MainHandler, fillWorker) { mask -> release(); sampled.land(mask) }
    }

    /** The canvas a fill works in: the editing layer's own pixels, or the page's where it has none. */
    private fun fillCanvasSize(): SelectionMaskCompositor.MaskSize? =
        rasterTileSurfaceFor(activeLayerId)?.let { SelectionMaskCompositor.MaskSize(it.logicalWidth, it.logicalHeight) }
            ?: SelectionMaskCompositor.maskSize(pageModelWidth, pageModelHeight)

    /**
     * The bucket with Close gap or Area scaling in canvas pixels: the fill run on a part of the page
     * around the tapped points, doubled until every area lies well inside it (lines beyond its edge
     * could otherwise change the result). Each part is drawn on the UI thread and flooded on
     * [fillWorker]. The preview's own fill stays once that part would pass the working budget.
     */
    private fun regionFillJob(sampled: SampledFill): BucketFillJob? {
        if (fillPageSeeds.isEmpty() || !fillConnected()) return null
        val size = fillCanvasSize() ?: return null
        if (onSparseFillCommitted == null) return null
        val modelToPage = size.width / pageModelWidth.coerceAtLeast(1f)
        val gap = FloodFill.samplePixels(fillCloseGapPixels, modelToPage).coerceIn(0, EncloseFill.MAX_PIXELS)
        val scaling = FloodFill.samplePixels(fillGrowPixels, modelToPage).coerceIn(-64, 64)
        val seeds = fillPageSeeds.map { (x, y) ->
            (x * size.width).toInt().coerceIn(0, size.width - 1) to (y * size.height).toInt().coerceIn(0, size.height - 1)
        }
        val includePaper = fillIncludesPaper()
        val tolerance = fillTolerance()
        val target = fillTarget()
        val underLine = fillUnderLine(modelToPage)
        val shape = fillExpansionShape; val smooth = fillSmooth; val narrow = fillNarrowAreas
        val parts = ReferenceParts(size.width, size.height, includePaper, mark = fillGestureMark)
        val growth = RegionFloodGrowth(size, seeds, 2 * (gap + kotlin.math.abs(scaling) + underLine) + 2) { region, x, y ->
            FloodFill.fill(region, x, y, tolerance, closeGapPixels = gap, areaScalingPixels = scaling, targetColor = target,
                expansionShape = shape, antiAlias = smooth, connectedOnly = true, narrowAreas = narrow, underLinePixels = underLine)
        }
        fun draw(): BucketFillJob.Step {
            val region = growth.draw(parts) ?: return BucketFillJob.Step.Done(null)
            return BucketFillJob.Step.Work {
                when (val found = growth.flood(region)) {
                    null -> BucketFillJob.Step.Ui(::draw)
                    else -> BucketFillJob.Step.Done(found.getOrNull())
                }
            }
        }
        return BucketFillJob(BucketFillJob.Step.Ui(::draw), v5MainHandler, fillWorker) { mask -> growth.close(); parts.close(); sampled.land(mask) }
    }

    /**
     * [regionFloodGrowing] in steps, for the pen-lift fill: [draw] the next part of the page on the UI
     * thread, [flood] it anywhere. A part is drawn once and recycled by [flood] or [close].
     */
    private inner class RegionFloodGrowth(val size: SelectionMaskCompositor.MaskSize, val seeds: List<Pair<Int, Int>>, val margin: Int,
                                          val tileSize: Int = app.inkloom.engine.v5.surface.MaskTileSurface.DEFAULT_TILE_SIZE,
                                          val flood: (Bitmap, Int, Int) -> FloodFill.Result) : AutoCloseable {
        private val around = PixelRect(seeds.minOf { it.first }, seeds.minOf { it.second }, seeds.maxOf { it.first } + 1, seeds.maxOf { it.second } + 1)
        private var reach = REGION_FILL_FIRST_REACH
        private var drawn: Pair<PixelRect, Bitmap>? = null

        /** The next part of the page drawn, or null past the working budget. */
        fun draw(parts: ReferenceParts): Pair<PixelRect, Bitmap>? {
            val area = PixelRect(around.left - reach, around.top - reach, around.right + reach, around.bottom + reach)
                .intersect(PixelRect(0, 0, size.width, size.height))
            if (area.width.toLong() * area.height * REGION_FILL_BYTES_PER_PIXEL > app.inkloom.engine.v5.fill.PageFill.BUDGET_BYTES) return null
            val region = Bitmap.createBitmap(area.width, area.height, Bitmap.Config.ARGB_8888)
            parts.draw(region, area.left, area.top)
            return (area to region).also { drawn = it }
        }

        /** The areas on [part]: the mask (null when nothing fills), or null when the part must grow. */
        fun flood(part: Pair<PixelRect, Bitmap>): Result<app.inkloom.engine.v5.surface.MaskTileSurface?>? {
            val (area, region) = part
            val union = try { regionFlood(region, area, size.width, size.height, seeds, margin, flood) } finally {
                region.recycle()
                synchronized(this) { if (drawn === part) drawn = null }
            }
            if (union.isEmpty()) { reach *= 2; return null }
            if (union.all { it.toInt() == 0 }) return Result.success(null)
            val surface = app.inkloom.engine.v5.surface.MaskTileSurface(size.width, size.height, tileSize)
            surface.beginWrite("region flood").use { write ->
                write.replaceAlpha(area, union)
                write.commit().close()
            }
            return Result.success(surface)
        }

        override fun close() { synchronized(this) { drawn?.second?.recycle(); drawn = null } }
    }

    /**
     * The areas [flood] finds from [seeds] (canvas pixels of a [size] page), run on a part of the page
     * around them that doubles until every area lies [margin] pixels inside it (lines beyond its edge
     * could otherwise change the result). Null when nothing is found or that part would pass the
     * working budget.
     */
    private fun regionFloodGrowing(parts: ReferenceParts, size: SelectionMaskCompositor.MaskSize, seeds: List<Pair<Int, Int>>, margin: Int,
                                   flood: (Bitmap, Int, Int) -> FloodFill.Result): app.inkloom.engine.v5.surface.MaskTileSurface? {
        val around = PixelRect(seeds.minOf { it.first }, seeds.minOf { it.second }, seeds.maxOf { it.first } + 1, seeds.maxOf { it.second } + 1)
        var reach = REGION_FILL_FIRST_REACH
        while (true) {
            val area = PixelRect(around.left - reach, around.top - reach, around.right + reach, around.bottom + reach)
                .intersect(PixelRect(0, 0, size.width, size.height))
            if (area.width.toLong() * area.height * REGION_FILL_BYTES_PER_PIXEL > app.inkloom.engine.v5.fill.PageFill.BUDGET_BYTES) return null
            val region = Bitmap.createBitmap(area.width, area.height, Bitmap.Config.ARGB_8888)
            val union = try {
                parts.draw(region, area.left, area.top)
                regionFlood(region, area, size.width, size.height, seeds, margin, flood)
            } finally { region.recycle() }
            if (union.isEmpty()) { reach *= 2; continue }
            if (union.all { it.toInt() == 0 }) return null
            val surface = app.inkloom.engine.v5.surface.MaskTileSurface(size.width, size.height)
            surface.beginWrite("region flood").use { write ->
                write.replaceAlpha(area, union)
                write.commit().close()
            }
            return surface
        }
    }

    /**
     * The areas [flood] finds from [seeds] on [region], the [area] part of the page, as alpha over
     * [area]; empty when an area comes within [margin] of [area]'s edge inside the page. Reads no view
     * state, so it may run on a worker.
     */
    private fun regionFlood(region: Bitmap, area: PixelRect, pageWidth: Int, pageHeight: Int, seeds: List<Pair<Int, Int>>, margin: Int,
                            flood: (Bitmap, Int, Int) -> FloodFill.Result): ByteArray {
        val w = area.width; val h = area.height
        run {
            val union = ByteArray(w * h)
            for ((px, py) in seeds) {
                val x = px - area.left; val y = py - area.top
                if (union[y * w + x].toInt() != 0) continue
                val result = flood(region, x, y)
                try {
                    if (result.isEmpty) continue
                    val nearEdge = (area.left > 0 && result.left < margin) || (area.top > 0 && result.top < margin) ||
                        (area.right < pageWidth && result.right >= w - margin) || (area.bottom < pageHeight && result.bottom >= h - margin)
                    if (nearEdge) return ByteArray(0)
                    val row = IntArray(result.width)
                    for (ry in 0 until result.height) {
                        result.mask.getPixels(row, 0, result.width, 0, ry, result.width, 1)
                        for (rx in 0 until result.width) {
                            val index = (result.top + ry) * w + result.left + rx
                            val alpha = row[rx] ushr 24
                            if (alpha > (union[index].toInt() and 0xff)) union[index] = alpha.toByte()
                        }
                    }
                } finally {
                    result.mask.recycle()
                }
            }
            return union
        }
    }

    internal fun renderDocumentPageBitmap(pageWidth: Int, pageHeight: Int, includePaper: Boolean = true,
        excludeLayerIds: Set<String> = emptySet(), centerLines: Boolean = fillVectorCenterLines, inverted: Boolean = false): Bitmap {
        finishPendingFill()
        return ReferenceParts(pageWidth, pageHeight, includePaper, excludeLayerIds, centerLines, inverted).use { parts ->
            Bitmap.createBitmap(pageWidth, pageHeight, Bitmap.Config.ARGB_8888).also { bitmap ->
                try { parts.draw(bitmap, 0, 0) } catch (failure: Throwable) { bitmap.recycle(); throw failure }
            }
        }
    }

    /**
     * The fill and auto select reference, prepared once (which layers, vector centre lines, layers
     * with their text left out) and drawn into any part of a [pageWidth] × [pageHeight] page: a band
     * of rows or a region, so a large canvas never needs one page-sized bitmap.
     */
    internal inner class ReferenceParts(val pageWidth: Int, val pageHeight: Int, includePaper: Boolean,
        excludeLayerIds: Set<String> = emptySet(), centerLines: Boolean = fillVectorCenterLines,
        /** Transparency turned round: solid where nothing is drawn, so what is drawn floods as an empty area does. */
        private val inverted: Boolean = false,
        private val mark: ReferenceMark? = null) : AutoCloseable {
        private val referenced: Set<String>
        private val centreLineIds: Set<String>
        private val centreLines: app.inkloom.document.VectorCenterLines.Segments?
        private val temporary = linkedMapOf<String, LayerElementBitmaps>()
        private val includeBackground = includePaper && if (pageHasImportedBackground)
            !excludeImportedBackgroundFromReference else !excludePaperFromReference

        init {
            val availableLayers = layerOrder.ifEmpty {
                (rasterLayerTileSurfaces.keys + layerElementBitmaps.keys).distinct()
            }
            val visibleNonDraft = availableLayers.filterNotTo(linkedSetOf()) {
                (excludeDraftLayersFromReference && it in draftLayerIds) ||
                    (excludeLockedLayersFromReference && it in protectedLayerIds)
            }
            // Excluding the editing layer applies only when referring to
            // multiple layers; a current-layer reference keeps the layer being edited.
            val multiple = if (excludeActiveLayerFromReference) visibleNonDraft - activeLayerId else visibleNonDraft
            val chosen = when (val target = referenceTargetOverride ?: referenceTarget) {
                ReferenceTarget.ALL_VISIBLE -> multiple
                ReferenceTarget.ACTIVE_LAYER -> setOf(activeLayerId).intersect(visibleNonDraft)
                // The fallback to the editing layer must not bring back an explicitly excluded layer.
                else -> ReferenceLayerGroups.ids(target, referenceLayerIds, activeLayerId, boundDocumentLayers).intersect(multiple).ifEmpty { setOf(activeLayerId).intersect(multiple) }
            }
            // A caller that must not see some layers (erasing refers past the layer it erases) falls
            // back to the other visible layers when nothing else is left.
            referenced = if (excludeLayerIds.isEmpty()) chosen else
                (chosen - excludeLayerIds).ifEmpty { visibleNonDraft - excludeLayerIds }
            // Referring to vector centre lines: vector layers take part as their centre lines only.
            val centreLineLayers = if (centerLines) referenced.mapNotNull { id ->
                vectorContent(id)?.takeIf { boundDocumentLayers?.firstOrNull { it.id == id }?.let { layer ->
                    app.inkloom.document.LayerHierarchy.effectiveVisible(boundDocumentLayers.orEmpty(), layer) } == true }?.let { id to it }
            }.toMap() else emptyMap()
            centreLineIds = centreLineLayers.keys
            centreLines = centreLineLayers.takeIf { it.isNotEmpty() }?.let { layers ->
                app.inkloom.document.VectorCenterLines.Segments(layers.values.toList(),
                    app.inkloom.document.VectorFrame(pageWidth, pageHeight, pageWidth / pageModelWidth.coerceAtLeast(1f), vectorPageCrop),
                    fillCloseGapPixels * pageWidth / pageModelWidth.coerceAtLeast(1f))
            }
            if (excludeTextFromReference) {
                // Pending mixed-object edits may not have reached Compose yet.
                val effectiveElements = mixedElementExpected.values.fold(retainedElements) { elements, edit ->
                    elements.filterNot { it.id in edit.sourceIds } + edit.replacement
                }
                val textLayers = effectiveElements.filterIsInstance<PageElement.Text>()
                    .mapTo(linkedSetOf()) { it.layerId }.intersect(referenced)
                if (textLayers.isNotEmpty()) {
                    val renderer = checkNotNull(renderTextFreeReferenceLayer) { "Text-free reference renderer is not bound" }
                    try { textLayers.forEach { temporary[it] = renderer(it, effectiveElements) } }
                    catch (failure: Throwable) { close(); throw failure }
                }
            }
        }

        /** Draws the part of the page whose top-left corner is ([left], [top]) into [target]. */
        fun draw(target: Bitmap, left: Int, top: Int) {
            val canvas = Canvas(target)
            canvas.translate(-left.toFloat(), -top.toFloat())
            canvas.scale(pageWidth / width.coerceAtLeast(1).toFloat(), pageHeight / height.coerceAtLeast(1).toFloat())
            val previousOverrides = referenceElementOverrides
            if (temporary.isNotEmpty()) referenceElementOverrides = temporary
            try {
                drawPageContent(canvas, includeInteractionOverlays = false, referencedLayerIds = referenced - centreLineIds,
                    includePageBackground = includeBackground)
            } finally {
                referenceElementOverrides = previousOverrides
            }
            centreLines?.let { VectorCenterLineReference.draw(target, it.mask(left, top, target.width, target.height)) }
            if (inverted) Canvas(target).drawColor(Color.BLACK, PorterDuff.Mode.SRC_OUT)
            mark?.draw(target, pageWidth, pageHeight, left, top)
        }

        override fun close() {
            temporary.values.forEach(LayerElementBitmaps::recycle)
            temporary.clear()
        }
    }

    private fun commitFillGesture() {
        recomputeFillPreview(force = true)
        val mask = fillPreviewMask
        val underpaint = if (fillGrowPixels == 0f && !pixelArt && fillGestureSelection == null) 2 else 0
        val sampled = mask?.takeIf { fillPreviewWidth > 0f && fillPreviewHeight > 0f }?.let {
            SampledFill(it, fillPreviewLeft, fillPreviewTop, fillPreviewWidth, fillPreviewHeight, underpaint, fillSmooth, inkColor, inkOpacity, fillGestureSelection)
        }
        val job = sampled?.let { pageFillJob(it) ?: regionFillJob(it) }
        fillDrag = null
        fillPageSeeds.clear()
        fillSourceBitmap?.recycle()
        fillSourceBitmap = null
        fillGestureSelection = null
        fillGestureMark = null
        if (job != null) {
            // The preview stays shown until the fill lands; the drawing goes on meanwhile.
            pendingBucketFill = job
            job.start()
            return
        }
        try {
            sampled?.publish()
        } finally {
            mask?.recycle()
            fillPreviewMask = null
            invalidate()
        }
    }

    /** The bucket's fill as the screen-sized preview found it, with the colour and options of its pen lift. */
    private inner class SampledFill(val mask: Bitmap, val left: Float, val top: Float, val width: Float, val height: Float,
                                    val underpaint: Int, val smooth: Boolean, val color: Int, val opacity: Float,
                                    val selection: MaskTileSurfaceSnapshot?) {
        /** The preview's own fill, scaled to the canvas. */
        fun publish() {
            val savedColor = inkColor; val savedOpacity = inkOpacity
            inkColor = color; inkOpacity = opacity
            try { publishBoundedFillMask(mask, left, top, width, height, edgeUnderpaintPixels = underpaint, filterBitmap = smooth) }
            finally { inkColor = savedColor; inkOpacity = savedOpacity }
        }

        /** [mask] cut to the selection the fill was made in; the preview's own fill already is. */
        private fun within(mask: app.inkloom.engine.v5.surface.MaskTileSurface) = mask.also {
            if (selection != null) it.beginWrite("fill in selection").use { write ->
                write.composeSurface(selection, app.inkloom.engine.v5.surface.MaskComposeMode.INTERSECT)
                write.commit().close()
            }
        }

        /** The fill worked out in canvas pixels, or the preview's own when there is none; the preview then goes. */
        fun land(canvasMask: app.inkloom.engine.v5.surface.MaskTileSurface?) {
            pendingBucketFill = null
            try {
                if (canvasMask == null) publish()
                else onSparseFillCommitted?.invoke(within(canvasMask).snapshot(), color.toUInt().toLong(), opacity, underpaint)
            } finally {
                if (fillPreviewMask === mask) fillPreviewMask = null
                mask.recycle()
                invalidate()
            }
        }
    }

    private fun commitManualFillGesture() { penStroke.correct(fillGesturePoints)
        if (fillGesturePoints.size < 2) {
            fillGesturePoints.clear()
            invalidate()
            return
        }
        if (fillSubTool.referencesLines || fillSubTool == FillSubTool.LASSO_EDGE) {
            try {
                if (fillSubTool == FillSubTool.LASSO_EDGE) commitLassoEdgeGesture() else commitEncloseGesture(erase = fillSubTool.erases)
            } finally {
                fillGesturePoints.clear()
                invalidate()
            }
            return
        }
        // Canvas pixels over the gesture's bounds, or as close as the working budget allows.
        val leftover = fillSubTool == FillSubTool.LEFTOVER_PEN
        val gestureWidth = fillGesturePoints.maxOf(StrokePoint::x) - fillGesturePoints.minOf(StrokePoint::x)
        val gestureHeight = fillGesturePoints.maxOf(StrokePoint::y) - fillGesturePoints.minOf(StrokePoint::y)
        val brushPixels = (gestureBrushSize.coerceAtLeast(.1f) * (fillCanvasSize()?.width ?: width) / pageModelWidth.coerceAtLeast(1f)).toInt() + 4
        // Symmetry copies may spread the gesture over the whole page.
        val spread = symmetryCopies(1f, 1f, EditorTool.FILL).size > 1
        val (bitmapWidth, bitmapHeight) = regionToolSample(if (spread) 1f else gestureWidth, if (spread) 1f else gestureHeight, brushPixels,
            if (leftover) LEFTOVER_PEN_BYTES_PER_PIXEL else LASSO_FILL_BYTES_PER_PIXEL)
            ?: (width.coerceAtLeast(1) to height.coerceAtLeast(1))
        val strokePadding = if (fillSubTool == FillSubTool.LEFTOVER_PEN) {
            gestureBrushSize.coerceAtLeast(.1f) * bitmapWidth / pageModelWidth.coerceAtLeast(1f) / 2f + 2f
        } else 2f
        // Snap to symmetry ruler: the lasso fills on each division of the symmetrical ruler.
        val outlines = symmetryCopies(bitmapWidth.toFloat(), bitmapHeight.toFloat(), EditorTool.FILL).map { copy ->
            if (copy == PaintSampleTransform.Identity) fillGesturePoints.toList() else fillGesturePoints.map { point ->
                copy.map(point.x * bitmapWidth, point.y * bitmapHeight).let { (x, y) -> point.copy(x = x / bitmapWidth, y = y / bitmapHeight) }
            }
        }
        val every = outlines.flatten()
        val left = kotlin.math.floor(every.minOf(StrokePoint::x) * bitmapWidth - strokePadding)
            .toInt().coerceIn(0, bitmapWidth - 1)
        val top = kotlin.math.floor(every.minOf(StrokePoint::y) * bitmapHeight - strokePadding)
            .toInt().coerceIn(0, bitmapHeight - 1)
        val right = kotlin.math.ceil(every.maxOf(StrokePoint::x) * bitmapWidth + strokePadding)
            .toInt().coerceIn(left + 1, bitmapWidth)
        val bottom = kotlin.math.ceil(every.maxOf(StrokePoint::y) * bitmapHeight + strokePadding)
            .toInt().coerceIn(top + 1, bitmapHeight)
        val drawnMask = Bitmap.createBitmap(right - left, bottom - top, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(drawnMask)
        val path = Path().apply {
            fillType = Path.FillType.WINDING
            outlines.forEach { points ->
                moveTo(points.first().x * bitmapWidth - left, points.first().y * bitmapHeight - top)
                points.drop(1).forEach { point -> lineTo(point.x * bitmapWidth - left, point.y * bitmapHeight - top) }
                if (fillSubTool != FillSubTool.LEFTOVER_PEN) close()
            }
        }
        val maskPaint = Paint(if (fillSmooth) Paint.ANTI_ALIAS_FLAG else 0).apply {
            color = Color.WHITE
            style = if (fillSubTool == FillSubTool.LEFTOVER_PEN) Paint.Style.STROKE else Paint.Style.FILL
            strokeWidth = gestureBrushSize.coerceAtLeast(.1f) * bitmapWidth / pageModelWidth.coerceAtLeast(1f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        maskCanvas.drawPath(path, maskPaint)
        if (leftover) {
            finishPendingFill()
            // Only the traced part of the reference, not the whole page. Paper is not paint: over a scan its ink alone counts.
            val scanned = pageHasImportedBackground && !excludeImportedBackgroundFromReference
            val reference = referenceRegion(bitmapWidth, bitmapHeight, left, top, right - left, bottom - top, includePaper = scanned)
            if (scanned) for (at in reference.indices) reference[at] = EncloseFill.lineStrength(reference[at], EncloseFill.LineRule.INK) shl 24
            UnfilledAreaMask.keepUnfilled(drawnMask, reference, fillSensitivity, (maxOf(fillGrowPixels, 2f) * bitmapWidth / pageModelWidth.coerceAtLeast(1f)).toInt(),
                (fillCloseGapPixels * bitmapWidth / pageModelWidth.coerceAtLeast(1f)).roundToInt())
        }
        selectionMaskForRasterTools()?.let { selection ->
            RasterSelectionMask(selection, bitmapWidth, bitmapHeight).apply(drawnMask, Rect(left, top, right, bottom))
        }
        val drawnBounds = NativeRasterOps.alphaBounds(drawnMask)
        if (drawnBounds == null) {
            drawnMask.recycle()
            fillGesturePoints.clear()
            invalidate()
            return
        }
        drawnBounds.let { bounds ->
            val cropped = Bitmap.createBitmap(drawnMask, bounds.left, bounds.top, bounds.width(), bounds.height())
            try {
                publishBoundedFillMask(
                    cropped,
                    (left + bounds.left) / bitmapWidth.toFloat(),
                    (top + bounds.top) / bitmapHeight.toFloat(),
                    bounds.width() / bitmapWidth.toFloat(),
                    bounds.height() / bitmapHeight.toFloat(),
                    erase = fillSubTool.erases,
                )
            } finally {
                cropped.recycle()
            }
        }
        drawnMask.recycle()
        fillGesturePoints.clear()
        invalidate()
    }

    /**
     * Enclose and fill / erase: within the drawn lasso, the regions the reference's lines close off,
     * spread under the lines around them (EncloseFill). Erasing refers to the other layers, so the
     * colour being erased does not count as a line.
     */
    /**
     * The page size a lasso or selection fill samples at: the fill canvas, scaled down only as far as
     * the working budget needs for a region of [regionWidth] × [regionHeight] (fractions of the page)
     * plus [marginPixels] on each side. Past the budget the fill keeps its shape at a coarser scale.
     */
    private fun regionToolSample(regionWidth: Float, regionHeight: Float, marginPixels: Int,
                                 bytesPerPixel: Double): Pair<Int, Int>? {
        val size = fillCanvasSize() ?: return null
        val pixels = (size.width * regionWidth.coerceIn(0f, 1f) + 2.0 * marginPixels).coerceAtMost(size.width.toDouble()) *
            (size.height * regionHeight.coerceIn(0f, 1f) + 2.0 * marginPixels).coerceAtMost(size.height.toDouble())
        val scale = minOf(1.0, kotlin.math.sqrt(app.inkloom.engine.v5.fill.PageFill.BUDGET_BYTES / (maxOf(pixels, 1.0) * bytesPerPixel)))
        return (size.width * scale).toInt().coerceAtLeast(1) to (size.height * scale).toInt().coerceAtLeast(1)
    }

    /** The reference's unpremultiplied colours over a [regionWidth] × [regionHeight] part of a [pageWidth] × [pageHeight] page from ([left], [top]), drawn in bands. */
    private fun referenceRegion(pageWidth: Int, pageHeight: Int, left: Int, top: Int, regionWidth: Int, regionHeight: Int, includePaper: Boolean,
                                excludeLayerIds: Set<String> = emptySet(), centerLines: Boolean = fillVectorCenterLines): IntArray {
        val pixels = IntArray(regionWidth * regionHeight)
        val band = Bitmap.createBitmap(regionWidth, minOf(regionHeight, app.inkloom.engine.v5.fill.PageFill.BAND_ROWS), Bitmap.Config.ARGB_8888)
        try {
            ReferenceParts(pageWidth, pageHeight, includePaper, excludeLayerIds, centerLines).use { parts ->
                var row = 0
                while (row < regionHeight) {
                    val rows = minOf(band.height, regionHeight - row)
                    band.eraseColor(Color.TRANSPARENT)
                    parts.draw(band, left, top + row)
                    band.getPixels(pixels, row * regionWidth, regionWidth, 0, 0, regionWidth, rows)
                    row += rows
                }
            }
        } finally {
            band.recycle()
        }
        return pixels
    }

    private fun commitEncloseGesture(erase: Boolean) {
        val (sampleWidth, sampleHeight) = regionToolSample(
            fillGesturePoints.maxOf(StrokePoint::x) - fillGesturePoints.minOf(StrokePoint::x),
            fillGesturePoints.maxOf(StrokePoint::y) - fillGesturePoints.minOf(StrokePoint::y),
            2 * EncloseFill.MAX_PIXELS + 2, LEAN_REGION_BYTES_PER_PIXEL,
        ) ?: return
        val modelToSample = sampleWidth / pageModelWidth.coerceAtLeast(1f)
        val closeGap = (fillCloseGapPixels * modelToSample).roundToInt().coerceIn(0, EncloseFill.MAX_PIXELS)
        val underLine = ((if (fillGrowPixels != 0f || pixelArt) fillGrowPixels else ENCLOSE_UNDER_LINE_MODEL_PIXELS) *
            modelToSample).roundToInt().coerceIn(0, EncloseFill.MAX_PIXELS)
        val xs = FloatArray(fillGesturePoints.size) { fillGesturePoints[it].x * sampleWidth }
        val ys = FloatArray(fillGesturePoints.size) { fillGesturePoints[it].y * sampleHeight }
        // A margin keeps the lasso off the crop edge, so a region is only "inside" when the lasso says so.
        val margin = closeGap + underLine + 2
        val left = (kotlin.math.floor(xs.min()).toInt() - margin).coerceIn(0, sampleWidth - 1)
        val top = (kotlin.math.floor(ys.min()).toInt() - margin).coerceIn(0, sampleHeight - 1)
        val right = (kotlin.math.ceil(xs.max()).toInt() + margin).coerceIn(left + 1, sampleWidth)
        val bottom = (kotlin.math.ceil(ys.max()).toInt() + margin).coerceIn(top + 1, sampleHeight)
        val cropWidth = right - left
        val cropHeight = bottom - top
        val scanned = pageHasImportedBackground && !excludeImportedBackgroundFromReference
        for (at in xs.indices) { xs[at] -= left; ys[at] -= top }
        // The lasso's coverage row by row: each row of the polygon mask depends on that row alone.
        val enclosure = app.inkloom.document.LeanAdvancedFill.Coverage { rowTop, count, into ->
            val shifted = FloatArray(ys.size) { ys[it] - rowTop }
            PolygonMask.rasterize(xs, shifted, cropWidth, count).copyInto(into)
        }
        val target = ActiveCanvasPreferences.value.fill.encloseTarget
        val mask = ReferenceParts(sampleWidth, sampleHeight, includePaper = scanned,
            excludeLayerIds = if (erase) setOf(activeLayerId) else emptySet()).use { parts ->
            leanRegionMask(parts, sampleWidth, sampleHeight, PixelRect(left, top, right, bottom), enclosure,
                clipTo = selectionMaskForRasterTools()?.takeUnless { it.isEmpty }) { rows, coverage, sink ->
                app.inkloom.document.LeanAdvancedFill.enclose(cropWidth, cropHeight, rows, coverage, scanned, closeGap, underLine, fillSensitivity, target, sink)
            }
        } ?: return
        if (erase) onSparseEraseCommitted?.invoke(mask.snapshot())
        else onSparseFillCommitted?.invoke(mask.snapshot(), inkColor.toUInt().toLong(), inkOpacity, 0)
    }

    /**
     * Lasso with edge (in the manner of the ふちどり投げなわペン assets): the lasso filled in the main
     * colour with an edge of brush width in the sub colour, as one stroke and one undo.
     */
    private fun commitLassoEdgeGesture() {
        // Canvas pixels over the lasso and its edge, or as close as the working budget allows.
        val brushPixels = (gestureBrushSize.coerceAtLeast(.1f) * (fillCanvasSize()?.width ?: width) / pageModelWidth.coerceAtLeast(1f)).toInt() + 4
        val (bitmapWidth, bitmapHeight) = regionToolSample(fillGesturePoints.maxOf(StrokePoint::x) - fillGesturePoints.minOf(StrokePoint::x),
            fillGesturePoints.maxOf(StrokePoint::y) - fillGesturePoints.minOf(StrokePoint::y), brushPixels, LASSO_EDGE_BYTES_PER_PIXEL)
            ?: (width.coerceAtLeast(1) to height.coerceAtLeast(1))
        val edgeWidth = gestureBrushSize.coerceAtLeast(.1f) * bitmapWidth / pageModelWidth.coerceAtLeast(1f)
        val padding = edgeWidth / 2f + 2f
        val left = kotlin.math.floor(fillGesturePoints.minOf(StrokePoint::x) * bitmapWidth - padding).toInt().coerceIn(0, bitmapWidth - 1)
        val top = kotlin.math.floor(fillGesturePoints.minOf(StrokePoint::y) * bitmapHeight - padding).toInt().coerceIn(0, bitmapHeight - 1)
        val right = kotlin.math.ceil(fillGesturePoints.maxOf(StrokePoint::x) * bitmapWidth + padding).toInt().coerceIn(left + 1, bitmapWidth)
        val bottom = kotlin.math.ceil(fillGesturePoints.maxOf(StrokePoint::y) * bitmapHeight + padding).toInt().coerceIn(top + 1, bitmapHeight)
        val path = Path().apply {
            moveTo(fillGesturePoints.first().x * bitmapWidth - left, fillGesturePoints.first().y * bitmapHeight - top)
            fillGesturePoints.drop(1).forEach { point -> lineTo(point.x * bitmapWidth - left, point.y * bitmapHeight - top) }
            close()
        }
        fun mask(style: Paint.Style): Bitmap = Bitmap.createBitmap(right - left, bottom - top, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; this.style = style; strokeWidth = edgeWidth
                strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            })
            selectionMaskForRasterTools()?.let { selection ->
                RasterSelectionMask(selection, bitmapWidth, bitmapHeight).apply(bitmap, Rect(left, top, right, bottom))
            }
        }
        val fill = mask(Paint.Style.FILL)
        val edge = mask(Paint.Style.STROKE)
        try {
            fun snapshot(bitmap: Bitmap) = boundedMaskSnapshot(bitmap, left / bitmapWidth.toFloat(), top / bitmapHeight.toFloat(),
                (right - left) / bitmapWidth.toFloat(), (bottom - top) / bitmapHeight.toFloat(), filterBitmap = true)
            val fillSnapshot = snapshot(fill) ?: return
            val edgeSnapshot = snapshot(edge) ?: return
            paintFillAndEdgeIntoActiveRaster(fillSnapshot, inkColor, edgeSnapshot, secondaryInkColor, inkOpacity)
        } finally {
            fill.recycle(); edge.recycle()
        }
    }

    /** The fill, then the edge over it, on the editing layer as one undoable edit. */
    fun paintFillAndEdgeIntoActiveRaster(fill: MaskTileSurfaceSnapshot, fillColor: Int, edge: MaskTileSurfaceSnapshot,
                                         edgeColor: Int, opacity: Float): Boolean {
        if (rejectLayerContentEdit()) return false
        val layerId = activeLayerId
        val surface = rasterTileSurfaceFor(layerId)
        if (surface == null || layerId in protectedLayerIds || editingLayerMaskId != null) {
            onPaintCapabilityRejected("Select an unlocked paint layer before filling")
            return false
        }
        awaitRasterIdle()
        val alphaLocked = layerId in alphaLockedLayers
        // A part in the transparent drawing colour clears instead of painting.
        fun part(mask: MaskTileSurfaceSnapshot, color: Int) = when {
            !app.inkloom.color.TransparentInk.isTransparent(color) ->
                RasterSelectionContent.fill(surface, mask, color, opacity, preserveAlpha = alphaLocked, blendMode = activeFillBlendMode)
            alphaLocked -> null
            else -> RasterSelectionContent.clear(surface, mask)
        }
        val first = part(fill, fillColor)
        val second = part(edge, edgeColor)
        val edits = listOfNotNull(first, second).filter { it.record.changedTileCount > 0 }
        listOfNotNull(first, second).filterNot { it in edits }.forEach { it.record.close() }
        if (edits.isEmpty()) {
            onPaintCapabilityRejected("The fill made no change to the editable pixels")
            return false
        }
        val bounds = edits.map { it.dirtyBounds }.reduce { a, b -> a.union(b) }
        val dirty = Rect(bounds.left, bounds.top, bounds.right, bounds.bottom)
        fun publish() {
            commitRasterLayerPatch(surface.snapshot(), dirty, layerId)
            invalidateV5Damage(surface, bounds)
        }
        publish()
        recordExternalEdit(
            undo = { edits.asReversed().forEach { surface.apply(it.record, PixelTileSurface.HistoryDirection.UNDO) }; publish() },
            redo = { edits.forEach { surface.apply(it.record, PixelTileSurface.HistoryDirection.REDO) }; publish() },
            dispose = { edits.forEach { it.record.close() } }, step = HistoryStep.FILL,
        )
        return true
    }

    /** A bounded operation mask as the document's sparse alpha, or null when it covers nothing. */
    private fun boundedMaskSnapshot(source: Bitmap, normalizedLeft: Float, normalizedTop: Float, normalizedWidth: Float,
                                    normalizedHeight: Float, filterBitmap: Boolean): MaskTileSurfaceSnapshot? {
        val selectionSize = selectionMaskForRasterTools()?.let { it.logicalWidth to it.logicalHeight }
            ?: fillCanvasSize()?.let { it.width to it.height }
            ?: return null
        val (logicalWidth, logicalHeight) = selectionSize
        val left = kotlin.math.floor(normalizedLeft.coerceIn(0f, 1f) * logicalWidth).toInt().coerceIn(0, logicalWidth - 1)
        val top = kotlin.math.floor(normalizedTop.coerceIn(0f, 1f) * logicalHeight).toInt().coerceIn(0, logicalHeight - 1)
        val right = kotlin.math.ceil((normalizedLeft + normalizedWidth).coerceIn(0f, 1f) * logicalWidth).toInt().coerceIn(left + 1, logicalWidth)
        val bottom = kotlin.math.ceil((normalizedTop + normalizedHeight).coerceIn(0f, 1f) * logicalHeight).toInt().coerceIn(top + 1, logicalHeight)
        return SparseAlphaMask.fromScaledBitmap(source, PixelRect(left, top, right, bottom), logicalWidth, logicalHeight, filterBitmap)
            ?.surface?.snapshot()
    }

    /** Converts only the bounded operation mask into the document's authoritative sparse alpha. */
    private fun publishBoundedFillMask(
        source: Bitmap,
        normalizedLeft: Float,
        normalizedTop: Float,
        normalizedWidth: Float,
        normalizedHeight: Float,
        edgeUnderpaintPixels: Int = 0,
        filterBitmap: Boolean = true,
        erase: Boolean = false,
    ): Boolean {
        val callback: (MaskTileSurfaceSnapshot) -> Unit = if (erase) onSparseEraseCommitted ?: return false else {
            val fill = onSparseFillCommitted ?: return false
            { snapshot -> fill(snapshot, inkColor.toUInt().toLong(), inkOpacity, edgeUnderpaintPixels) }
        }
        val selectionSize = selectionMaskForRasterTools()?.let { it.logicalWidth to it.logicalHeight }
            ?: fillCanvasSize()?.let { it.width to it.height }
            ?: return false
        val logicalWidth = selectionSize.first
        val logicalHeight = selectionSize.second
        val left = kotlin.math.floor(normalizedLeft.coerceIn(0f, 1f) * logicalWidth).toInt().coerceIn(0, logicalWidth - 1)
        val top = kotlin.math.floor(normalizedTop.coerceIn(0f, 1f) * logicalHeight).toInt().coerceIn(0, logicalHeight - 1)
        val right = kotlin.math.ceil((normalizedLeft + normalizedWidth).coerceIn(0f, 1f) * logicalWidth).toInt().coerceIn(left + 1, logicalWidth)
        val bottom = kotlin.math.ceil((normalizedTop + normalizedHeight).coerceIn(0f, 1f) * logicalHeight).toInt().coerceIn(top + 1, logicalHeight)
        val snapshot = SparseAlphaMask.fromScaledBitmap(source, PixelRect(left, top, right, bottom), logicalWidth, logicalHeight, filterBitmap)
            ?.surface?.snapshot() ?: return false
        callback(snapshot)
        return true
    }

    private fun cancelFillGesture() {
        finishPendingFill()
        fillDrag = null
        fillPreviewMask?.recycle()
        fillPreviewMask = null
        fillSourceBitmap?.recycle()
        fillSourceBitmap = null
        fillGestureSelection = null
        fillGestureMark = null
        fillGesturePoints.clear()
        invalidate()
    }

    private fun beginRasterToolInput(x: Float, y: Float, surface: PixelTileSurface, pressure: Float = 1f) {
        // Blend and Liquify follow rulers, perspective and symmetry guides as a stroke does.
        forgetStrokeSnaps()
        v5GestureStartNormalized = if (followsRulers()) x to y else null
        rasterToolInputWidth = surface.logicalWidth.toFloat()
        rasterToolInputHeight = surface.logicalHeight.toFloat()
        rasterToolLastRawX = x; rasterToolLastRawY = y
        rasterToolLastPressure = pressure
        rasterToolStabilizer = app.inkloom.engine.v5.stroke.StrokeCoordinateStabilizer(
            globalStrokeStabilization.coerceIn(0f, 1f), rasterToolStrokeStabilization.coerceIn(0f, 1f), globalMotionFiltering, rasterToolMotionFiltering)
        rasterToolStabilizer?.apply(DocumentPoint(x * rasterToolInputWidth, y * rasterToolInputHeight))
    }

    private fun stabilizeRasterToolPoint(x: Float, y: Float, pressure: Float): RasterToolPoint {
        rasterToolLastRawX = x; rasterToolLastRawY = y
        rasterToolLastPressure = pressure
        val raw = DocumentPoint(x * rasterToolInputWidth, y * rasterToolInputHeight)
        val point = rasterToolStabilizer?.apply(raw) ?: raw
        return RasterToolPoint(point.x / rasterToolInputWidth, point.y / rasterToolInputHeight, pressure)
    }

    private fun appendRasterToolEvent(event: MotionEvent, pointer: Int, terminal: Boolean) {
        fun append(rawX: Float, rawY: Float, pressure: Float) {
            val (x, y) = if (v5GestureStartNormalized != null && followsRulers()) v5ConstrainedNormalizedPoint(rawX, rawY) else rawX to rawY
            if (activeTool == EditorTool.SMUDGE) scheduleSmudge(x, y, pressure)
            else scheduleLiquify(x, y, pressure)
        }
        for (index in 0 until event.historySize) {
            val point = historicalCanvasPoint(event, pointer, index)
            append(point.first / width.coerceAtLeast(1), point.second / height.coerceAtLeast(1),
                event.getHistoricalPressure(pointer, index))
        }
        val point = canvasPoint(event, pointer)
        val x = point.first / width.coerceAtLeast(1)
        val y = point.second / height.coerceAtLeast(1)
        // UP at the last accepted position does not create an extra deformation or filter tail.
        if (!terminal || x != rasterToolLastRawX || y != rasterToolLastRawY) {
            append(x, y, if (terminal) rasterToolLastPressure else event.getPressure(pointer))
        }
    }

    private fun beginSmudgeGesture(normalizedX: Float, normalizedY: Float): Boolean {
        if (cloneStamp.enabled) return beginCloneStroke(normalizedX, normalizedY)
        if (smudgeTipFailure != null) return false
        removeCallbacks(smudgeFrame)
        smudgeFrameScheduled = false
        hasPendingSmudge = false
        pendingSmudge.clear()
        rasterTileBlendSession?.close()
        rasterTileBlendSession = null
        val surface = rasterTileSurfaceFor(activeLayerId)
            ?.takeUnless { activeLayerId in protectedLayerIds }
            ?: return false
        beginRasterToolInput(normalizedX, normalizedY, surface)
        rasterTileBlendSession = RasterTileBlendSession(
            surface,
            selectionMaskForRasterTools(),
            preserveDestinationAlpha = activeLayerId in alphaLockedLayers,
            mode = blendBrush.mode,
            tip = borrowedSmudgeTip,
        )
        smudgeLastX = normalizedX.coerceIn(0f, 1f)
        smudgeLastY = normalizedY.coerceIn(0f, 1f)
        smudgeChanged = false
        smudgeDirtyBounds = null
        return true
    }

    /** A copy stamp touch: chooses the source when one is needed, otherwise starts cloning from it. */
    private fun beginCloneStroke(normalizedX: Float, normalizedY: Float): Boolean {
        removeCallbacks(smudgeFrame)
        smudgeFrameScheduled = false
        hasPendingSmudge = false
        pendingSmudge.clear()
        if (cloneStamp.needsSource) {
            cloneStamp.setSource(normalizedX, normalizedY)
            onCloneSourceChosen()
            invalidate()
            return true
        }
        val surface = rasterTileSurfaceFor(activeLayerId)?.takeUnless { activeLayerId in protectedLayerIds } ?: return false
        beginRasterToolInput(normalizedX, normalizedY, surface)
        return cloneStamp.begin(surface, selectionMaskForRasterTools(), activeLayerId in alphaLockedLayers, normalizedX, normalizedY)
    }

    fun cloneCommand(command: CloneCommand) { cloneStamp.command(command); invalidate() }

    private fun scheduleSmudge(x: Float, y: Float, pressure: Float) {
        if (pendingSmudge.size >= 64) flushSmudgeFrame()
        pendingSmudge.addLast(stabilizeRasterToolPoint(x, y, pressure.coerceIn(0f, 1f)))
        hasPendingSmudge = true
        if (!smudgeFrameScheduled) {
            smudgeFrameScheduled = true
            postOnAnimation(smudgeFrame)
        }
    }

    private fun flushSmudgeFrame() {
        if (!smudgeFrameScheduled && !hasPendingSmudge) return
        removeCallbacks(smudgeFrame)
        smudgeFrame.run()
    }

    private fun extendSmudge(normalizedX: Float, normalizedY: Float, pressure: Float = 1f) {
        val x = normalizedX.coerceIn(0f, 1f)
        val y = normalizedY.coerceIn(0f, 1f)
        if (cloneStamp.stroking) {
            val surface = rasterTileSurfaceFor(activeLayerId) ?: return
            val radius = (gestureBrushSize.coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) / brushUnits * surface.logicalWidth *
                blendBrush.widthPressure.evaluate(pressure)).coerceAtLeast(.5f)
            cloneStamp.extend(x, y, radius)?.let { invalidateV5Damage(surface, it, InvalidationReason.ACTIVE_DELTA) }
            invalidate()
            return
        }
        val tileSession = rasterTileBlendSession
        val surface = rasterTileSurfaceFor(activeLayerId)
        if (surface != null && tileSession != null) {
            val rasterWidth = surface.logicalWidth
            val rasterHeight = surface.logicalHeight
            val radius = (gestureBrushSize.coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) / brushUnits * rasterWidth)
            val touch = blendBrush.touch(radius, pressure, inkColor)
            // The symmetrical ruler blends each copy of the stroke, each carrying its own paint.
            var blended: Rect? = null
            for ((copy, transform) in symmetryCopies(rasterWidth.toFloat(), rasterHeight.toFloat()).withIndex()) {
                val (fromX, fromY) = transform.map(smudgeLastX * rasterWidth, smudgeLastY * rasterHeight)
                val (toX, toY) = transform.map(x * rasterWidth, y * rasterHeight)
                val changed = tileSession.blend(fromX, fromY, toX, toY, touch, copy) ?: continue
                blended = blended?.apply { union(changed) } ?: Rect(changed)
            }
            val dirty = blended
            if (dirty != null) {
                smudgeChanged = true
                smudgeDirtyBounds = mergeDirtyBounds(smudgeDirtyBounds, dirty)
                invalidateV5Damage(
                    surface,
                    PixelRect(dirty.left, dirty.top, dirty.right, dirty.bottom),
                    InvalidationReason.ACTIVE_DELTA,
                )
            }
            smudgeLastX = x
            smudgeLastY = y
            return
        }
        cancelSmudgeGesture()
    }

    private fun commitSmudgeGesture() {
        removeCallbacks(smudgeFrame)
        smudgeFrameScheduled = false
        hasPendingSmudge = false
        pendingSmudge.clear()
        if (cloneStamp.enabled) {
            val surface = rasterTileSurfaceFor(activeLayerId)
            cloneStamp.finish()?.let { (record, bounds) ->
                if (surface != null && record.changedTileCount > 0) recordRasterToolTransaction(activeLayerId, surface, record, android.graphics.Rect(bounds.left, bounds.top, bounds.right, bounds.bottom), step = HistoryStep.BLEND) else record.close()
            }
            invalidate()
            return
        }
        val tileSession = rasterTileBlendSession
        var committed = false
        if (tileSession != null) {
            if (smudgeChanged) {
                val record = tileSession.commit()
                val surface = rasterTileSurfaceFor(activeLayerId)
                val bounds = smudgeDirtyBounds
                if (record.changedTileCount > 0 && surface != null && bounds != null) {
                    recordRasterToolTransaction(activeLayerId, surface, record, bounds, step = HistoryStep.BLEND)
                    committed = true
                } else record.close()
            } else tileSession.restoreOriginal()
            tileSession.close()
        }
        rasterTileBlendSession = null
        smudgeChanged = false
        smudgeDirtyBounds = null
        if (tileSession != null && !committed) onPaintCapabilityRejected(
            if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "可编辑区域内没有可涂抹的内容"
            else "Blend produced no pixel changes in the editable area")
    }

    private fun cancelSmudgeGesture() {
        removeCallbacks(smudgeFrame)
        smudgeFrameScheduled = false
        hasPendingSmudge = false
        pendingSmudge.clear()
        if (cloneStamp.stroking) {
            val surface = rasterTileSurfaceFor(activeLayerId)
            cloneStamp.cancel()?.let { dirty -> if (surface != null) invalidateV5Damage(surface, dirty, InvalidationReason.ACTIVE_DELTA) }
            invalidate()
            return
        }
        val tileSession = rasterTileBlendSession
        val surface = rasterTileSurfaceFor(activeLayerId)
        val dirty = smudgeDirtyBounds
        if (tileSession != null) {
            if (smudgeChanged) tileSession.restoreOriginal()
            tileSession.close()
        }
        rasterTileBlendSession = null
        smudgeChanged = false
        smudgeDirtyBounds = null
        if (surface != null && dirty != null) invalidateV5Damage(
            surface,
            PixelRect(dirty.left, dirty.top, dirty.right, dirty.bottom),
            InvalidationReason.ACTIVE_DELTA,
        )
    }

    private fun clearLiquifyReconstruction() {
        if (rasterTileLiquifySession != null) cancelLiquifyGesture()
        liquifyReconstruction = null
        liquifyReconstructionSelection = null
    }

    private fun beginLiquifyGesture(x: Float, y: Float, pressure: Float): Boolean {
        removeCallbacks(liquifyFrame)
        removeCallbacks(liquifyHoldFrame)
        liquifyFrameScheduled = false
        hasPendingLiquify = false
        pendingLiquify.clear()
        rasterTileLiquifySession?.close()
        rasterTileLiquifySession = null
        val surface = rasterTileSurfaceFor(activeLayerId)
            ?.takeUnless { activeLayerId in protectedLayerIds }
            ?: return false
        beginRasterToolInput(x, y, surface, pressure)
        val selectionMask = selectionMaskForRasterTools()
        val selectionKey = selectionMask?.let { it.surfaceId to it.revision }
        val reconstruction = liquifyReconstruction?.takeIf {
            it.matches(surface) && selectionKey == liquifyReconstructionSelection
        } ?: app.inkloom.engine.v5.tools.RasterLiquifyReconstructionState(surface).also {
            liquifyReconstruction = it
            liquifyReconstructionSelection = selectionKey
        }
        rasterTileLiquifySession = RasterTileLiquifySession(surface, selectionMask, reconstruction)
        liquifyLastX = x.coerceIn(0f, 1f)
        liquifyLastY = y.coerceIn(0f, 1f)
        liquifyLastDeltaX = 0f
        liquifyLastDeltaY = 0f
        liquifyDownX = liquifyLastX
        liquifyDownY = liquifyLastY
        liquifyPressure = pressure.coerceIn(0f, 1f)
        liquifyMovedBeyondSlop = false
        // The touch itself is worth one dab, so a short tap shows too.
        liquifyWorkedUntil = SystemClock.uptimeMillis() - LIQUIFY_TOUCH_MILLIS
        if (gestureLiquifyMode in setOf(
            LiquifyMode.TWIRL_CLOCKWISE,
            LiquifyMode.TWIRL_COUNTERCLOCKWISE,
            LiquifyMode.PINCH,
            LiquifyMode.EXPAND,
            LiquifyMode.CRYSTALS,
            LiquifyMode.RECONSTRUCT,
        )) postOnAnimation(liquifyHoldFrame)
        liquifyChanged = false
        liquifyDirtyBounds = null
        return true
    }

    private fun scheduleLiquify(x: Float, y: Float, pressure: Float) {
        val dx = (x - liquifyDownX) * width.coerceAtLeast(1)
        val dy = (y - liquifyDownY) * height.coerceAtLeast(1)
        if (!liquifyMovedBeyondSlop && hypot(dx.toDouble(), dy.toDouble()) > navigationTouchSlop) {
            liquifyMovedBeyondSlop = true
        }
        if (pendingLiquify.size >= 64) flushLiquifyFrame()
        pendingLiquify.addLast(stabilizeRasterToolPoint(x, y, pressure.coerceIn(0f, 1f)))
        hasPendingLiquify = true
        if (!liquifyFrameScheduled) {
            liquifyFrameScheduled = true
            postOnAnimation(liquifyFrame)
        }
    }

    private fun flushLiquifyFrame() {
        if (!liquifyFrameScheduled && !hasPendingLiquify) return
        removeCallbacks(liquifyFrame)
        liquifyFrame.run()
    }

    private fun extendLiquify(x: Float, y: Float, pressure: Float = liquifyPressure, seconds: Float = 0f) {
        val nextX = x.coerceIn(0f, 1f)
        val nextY = y.coerceIn(0f, 1f)
        val tileSession = rasterTileLiquifySession
        val surface = rasterTileSurfaceFor(activeLayerId)
        if (surface != null && tileSession != null) {
            val rasterWidth = surface.logicalWidth
            val rasterHeight = surface.logicalHeight
            val radius = (gestureBrushSize.coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) / brushUnits * rasterWidth).coerceAtLeast(.125f)
            val dirty = tileSession.deform(
                liquifyLastX * rasterWidth,
                liquifyLastY * rasterHeight,
                nextX * rasterWidth,
                nextY * rasterHeight,
                radius,
                liquifyStrength * pressure.coerceIn(0f, 1f),
                liquifyHardness,
                gestureLiquifyMode,
                liquifyDistortion,
                seconds,
            )
            if (dirty != null) {
                liquifyChanged = true
                liquifyDirtyBounds = mergeDirtyBounds(liquifyDirtyBounds, dirty)
                invalidateV5Damage(
                    surface,
                    PixelRect(dirty.left, dirty.top, dirty.right, dirty.bottom),
                    InvalidationReason.ACTIVE_DELTA,
                )
            }
            val deltaX = nextX - liquifyLastX
            val deltaY = nextY - liquifyLastY
            if (kotlin.math.hypot(deltaX, deltaY) > .00001f) {
                liquifyLastDeltaX = deltaX
                liquifyLastDeltaY = deltaY
            }
            liquifyLastX = nextX
            liquifyLastY = nextY
            liquifyPressure = pressure.coerceIn(0f, 1f)
            return
        }
        cancelLiquifyGesture()
    }

    private fun finishLiquifyGesture() {
        removeCallbacks(liquifyFrame)
        removeCallbacks(liquifyHoldFrame)
        liquifyFrameScheduled = false
        hasPendingLiquify = false
        pendingLiquify.clear()
        if (liquifyMomentum > 0f && liquifyMovedBeyondSlop && gestureLiquifyMode in setOf(
                LiquifyMode.PUSH, LiquifyMode.PUSH_LEFT, LiquifyMode.PUSH_RIGHT, LiquifyMode.EDGE)) {
            val maximumTail = (gestureBrushSize.coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) / brushUnits * .5f).coerceAtMost(.12f)
            val distance = kotlin.math.hypot(liquifyLastDeltaX, liquifyLastDeltaY)
            if (distance > .00001f) {
                val factor = minOf(liquifyMomentum * .75f, maximumTail / distance)
                extendLiquify(liquifyLastX + liquifyLastDeltaX * factor,
                    liquifyLastY + liquifyLastDeltaY * factor, liquifyPressure * .7f)
            }
        }
        val tileSession = rasterTileLiquifySession
        var committed = false
        if (tileSession != null) {
            if (liquifyChanged) {
                val record = tileSession.commit()
                val surface = rasterTileSurfaceFor(activeLayerId)
                val bounds = liquifyDirtyBounds
                if (record.changedTileCount > 0 && surface != null && bounds != null) {
                    recordRasterToolTransaction(activeLayerId, surface, record, bounds, step = HistoryStep.LIQUIFY)
                    committed = true
                } else record.close()
            } else tileSession.restoreOriginal()
            tileSession.close()
        }
        rasterTileLiquifySession = null
        liquifyChanged = false
        liquifyDirtyBounds = null
        if (tileSession != null && !committed) onPaintCapabilityRejected(
            if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "可编辑区域内没有发生液化变化"
            else "Liquify produced no pixel changes in the editable area")
    }

    private fun cancelLiquifyGesture() {
        removeCallbacks(liquifyFrame)
        removeCallbacks(liquifyHoldFrame)
        liquifyFrameScheduled = false
        hasPendingLiquify = false
        pendingLiquify.clear()
        val tileSession = rasterTileLiquifySession
        val surface = rasterTileSurfaceFor(activeLayerId)
        val dirty = liquifyDirtyBounds
        if (tileSession != null) {
            if (liquifyChanged) tileSession.restoreOriginal()
            tileSession.close()
        }
        rasterTileLiquifySession = null
        liquifyChanged = false
        liquifyDirtyBounds = null
        if (surface != null && dirty != null) invalidateV5Damage(
            surface,
            PixelRect(dirty.left, dirty.top, dirty.right, dirty.bottom),
            InvalidationReason.ACTIVE_DELTA,
        )
    }

    private fun recordRasterToolTransaction(
        layerId: String,
        surface: PixelTileSurface,
        record: app.inkloom.engine.v5.surface.PixelTileTransactionRecord,
        dirtyBounds: Rect,
        publishedSnapshot: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot = surface.snapshot(),
        step: HistoryStep = HistoryStep.EDIT,
    ) {
        fun publish(snapshot: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot) {
            commitRasterLayerPatch(snapshot, dirtyBounds, layerId)
            invalidateV5Damage(
                surface,
                PixelRect(dirtyBounds.left, dirtyBounds.top, dirtyBounds.right, dirtyBounds.bottom),
            )
        }
        publish(publishedSnapshot)
        recordExternalEdit(
            undo = {
                surface.apply(record, PixelTileSurface.HistoryDirection.UNDO)
                publish(surface.snapshot())
            },
            redo = {
                surface.apply(record, PixelTileSurface.HistoryDirection.REDO)
                publish(surface.snapshot())
            },
            dispose = record::close,
            step = step,
        )
    }

    private fun selectionBounds(): android.graphics.RectF? {
        val mask = selectionMaskForRasterTools() ?: return null
        val maskBounds = mask.nonZeroBounds() ?: return null
        return android.graphics.RectF(
            maskBounds.left.toFloat() / mask.logicalWidth,
            maskBounds.top.toFloat() / mask.logicalHeight,
            maskBounds.right.toFloat() / mask.logicalWidth,
            maskBounds.bottom.toFloat() / mask.logicalHeight,
        )
    }

    /** [wholeLayer] moves everything on the layers with no selection involved, as the Move layer does. */
    private fun beginRasterSelectionTransform(wholeLayer: Boolean = false): Boolean {
        if (!validateRasterSelectionTransform()) return false
        cancelRasterSelectionTransform()
        val requestedIds = (selectionTransformLayerIds + activeLayerId).toMutableSet()
        boundDocumentLayers?.let { layers ->
            var changed: Boolean
            do {
                changed = false
                layers.filter { it.parentId in requestedIds }.forEach { if (requestedIds.add(it.id)) changed = true }
            } while (changed)
        }
        val editingMask = editingLayerMaskId
        val maskIds = if (editingMask != null) setOf(editingMask) else requestedIds.filterTo(linkedSetOf()) { id ->
            layerMasks[id]?.linked == true && layerMaskSurfaces[id] != null
        }
        val transformLayerContent = editingMask == null || layerMasks[editingMask]?.linked == true
        // Preferences > Command: only raster, vector and selection layers (and masks) are transformed, objects stay.
        val pixelLayersOnly = ActiveCanvasPreferences.value.command.transformPixelLayersOnly
        val layerIds = requestedIds.filterTo(linkedSetOf()) {
            transformLayerContent && it !in protectedLayerIds && rasterTileSurfaceFor(it) != null &&
                (!pixelLayersOnly || TransformTargets.isPixelLayer(boundDocumentLayers?.firstOrNull { layer -> layer.id == it }))
        }
        val geometry = rasterTileSurfaceFor(activeLayerId)
            ?: layerIds.firstNotNullOfOrNull(::rasterTileSurfaceFor)
        val maskGeometry = maskIds.firstNotNullOfOrNull(layerMaskSurfaces::get)
        rasterSelectionTransformWidth = geometry?.logicalWidth ?: maskGeometry?.logicalWidth ?: return false
        rasterSelectionTransformHeight = geometry?.logicalHeight ?: maskGeometry?.logicalHeight ?: return false
        if (layerIds.isEmpty() && maskIds.isEmpty()) return false
        val selection = (if (wholeLayer) SparseAlphaMask.full(pageModelWidth, pageModelHeight)?.surface?.snapshot() else selectionMaskForRasterTools())
            ?.takeUnless(MaskTileSurfaceSnapshot::isEmpty) ?: return false
        rasterTransformWholeLayer = wholeLayer
        return runCatching {
            selectionLayerOffsets.clear()
            awaitRasterIdle()
            layerIds.forEach { layerId ->
                val target = requireNotNull(rasterTileSurfaceFor(layerId))
                if (!pixelLayersOnly && (!mixedElementOverrides.containsKey(layerId) || mixedElementOverrides[layerId] != null)) {
                    val prepared = onPrepareMixedSelection(layerId, target.logicalWidth)
                    if (prepared != null) {
                        mixedSelectionDrafts[layerId] = try { MixedSelectionDraft(prepared) } catch (failure: Throwable) {
                            prepared.bitmap.recycle(); prepared.remainingBitmap?.recycle(); prepared.release(); throw failure
                        }
                        mixedElementOverrides[layerId] = prepared.remainingBitmap?.let { LayerElementBitmaps(it, null) }
                    } else if (listOfNotNull(layerElementBitmaps[layerId]?.base, layerElementBitmaps[layerId]?.additions)
                            .any { !it.isRecycled && NativeRasterOps.alphaBounds(it) != null } || layerElementBitmaps[layerId]?.surfaces().orEmpty().any { it.tileCount > 0 }) {
                        throw IllegalStateException("Retained objects are unavailable for structured transformation")
                    }
                }
                rasterSelectionTransformSessions[layerId] = RasterSelectionTransformSession(target, selection)
                // Vector lines touching the selection move as lines; their pixels are rebuilt on finish.
                vectorContent(layerId)?.let { content ->
                    val frame = vectorFrame(target)
                    vectorTransformSources[layerId] = content to app.inkloom.document.VectorGeometry.select(content, frame, containedOnly = false) { x, y ->
                        selectedAt(selection, frame, x, y)
                    }
                }
            }
            maskIds.forEach { layerId ->
                layerMaskSurfaces[layerId]?.let { layerMaskTransformOriginals[layerId] = it }
            }
            invalidateLayerComposition()
            rasterSelectionTransformOriginalMask = selection
            rasterSelectionTransformPreviewMask = selection
            true
        }.getOrElse {
            vectorTransformSources.clear()
            rasterSelectionTransformSessions.values.forEach(RasterSelectionTransformSession::cancel)
            rasterSelectionTransformSessions.clear()
            mixedSelectionDrafts.values.forEach(MixedSelectionDraft::close)
            mixedSelectionDrafts.clear()
            layerIds.forEach(mixedElementOverrides::remove)
            layerMaskTransformOriginals.clear()
            layerMaskTransformPreviews.clear()
            invalidateLayerComposition()
            rasterSelectionTransformOriginalMask = null
            rasterSelectionTransformPreviewMask = null
            rasterTransformWholeLayer = false
            onPaintCapabilityRejected("Unable to prepare this selection for transformation: ${it.message.orEmpty()}")
            false
        }
    }

    private fun updateRasterSelectionTransform(
        scaleX: Float, scaleY: Float, rotation: Float, translateX: Float, translateY: Float,
    ): SelectionAffineTransform? {
        val transformWidth = rasterSelectionTransformWidth.takeIf { it > 0 } ?: return null
        val transformHeight = rasterSelectionTransformHeight.takeIf { it > 0 } ?: return null
        val transform = SelectionAffineTransform(
            centerX = selectionTransformCenterX * transformWidth,
            centerY = selectionTransformCenterY * transformHeight,
            scaleX = scaleX.nonZeroTransformScale(), scaleY = scaleY.nonZeroTransformScale(), rotationDegrees = rotation,
            translateX = translateX * transformWidth / pageModelWidth.coerceAtLeast(1f),
            translateY = translateY * transformHeight / pageModelHeight.coerceAtLeast(1f),
        )
        updateRasterSelectionTransform(transform)
        return transform
    }

    private fun updateRasterSelectionTransform(transform: app.inkloom.engine.v5.tools.SelectionRasterTransform,
                                               interpolation: app.inkloom.engine.v5.tools.SelectionInterpolation = transformInterpolation) {
        if (rasterSelectionTransformSessions.isEmpty() && layerMaskTransformOriginals.isEmpty()) return
        renderedTransformInterpolation = interpolation
        val transformWidth = rasterSelectionTransformWidth.takeIf { it > 0 } ?: return
        val transformHeight = rasterSelectionTransformHeight.takeIf { it > 0 } ?: return
        var activeResult: app.inkloom.engine.v5.tools.RasterSelectionTransformResult? = null
        rasterSelectionTransformSessions.forEach { (layerId, session) ->
            val offset = selectionLayerOffsets[layerId] ?: (0f to 0f)
            val adjusted = (transform as? SelectionAffineTransform)?.copy(
                translateX = transform.translateX + offset.first,
                translateY = transform.translateY + offset.second,
            ) ?: transform
            val result = session.update(adjusted, interpolation)
            if (layerId == activeLayerId) activeResult = result
        }
        val originalSelection = rasterSelectionTransformOriginalMask ?: return
        layerMaskTransformOriginals.forEach { (layerId, original) ->
            val offset = selectionLayerOffsets[layerId] ?: (0f to 0f)
            val adjusted = (transform as? SelectionAffineTransform)?.copy(
                translateX = transform.translateX + offset.first,
                translateY = transform.translateY + offset.second,
            ) ?: transform
            val result = app.inkloom.engine.v5.tools.LayerMaskSelectionTransform.apply(
                original, originalSelection, adjusted, transformWidth, transformHeight, interpolation)
            layerMaskTransformPreviews[layerId] = result.mask
            layerMaskSurfaces = layerMaskSurfaces + (layerId to result.mask)
            if (layerId == activeLayerId || activeResult == null) rasterSelectionTransformPreviewMask = result.selection
        }
        val transformedSelection = activeResult?.selection ?: rasterSelectionTransformPreviewMask
            ?: app.inkloom.engine.v5.tools.LayerMaskSelectionTransform.transformSelection(
                originalSelection, transform, transformWidth, transformHeight, interpolation)
        rasterSelectionTransformPreviewMask = transformedSelection
        if (rasterTransformWholeLayer) { invalidate(); return }
        if (documentSelectionState != null) {
            documentSelectionState?.replaceFrom(transformedSelection)
            selectionBoundaryPreviewMatrix = if (transform is app.inkloom.engine.v5.tools.SelectionMeshMapping) null else android.graphics.Matrix().apply {
                if (transform is SelectionAffineTransform) {
                    setScale(transform.scaleX, transform.scaleY, transform.centerX, transform.centerY)
                    postRotate(transform.rotationDegrees, transform.centerX, transform.centerY)
                    postTranslate(transform.translateX, transform.translateY)
                } else {
                    val m = transform.inverseCoefficients()
                    val inverse = android.graphics.Matrix().apply {
                        setValues(floatArrayOf(m[0],m[1],m[4],m[2],m[3],m[5],m[6],m[7],m[8]))
                    }
                    check(inverse.invert(this)) { "Degenerate perspective" }
                }
                preScale(transformWidth.toFloat() / width.coerceAtLeast(1), transformHeight.toFloat() / height.coerceAtLeast(1))
                postScale(width.toFloat() / transformWidth, height.toFloat() / transformHeight)
            }
            notifySelectionActiveChanged()
            invalidate()
        } else replaceSelectionAlphaMask(SparseAlphaMask.fromSnapshot(transformedSelection), resetFeather = false)
    }

    /**
     * Puts a transform's selection back on undo or redo. When an infinite page grew or shrank with the
     * transform, its selection is for another page size: it is let go, as the page's growth lets go of one.
     */
    private fun restoreTransformSelection(selection: MaskTileSurfaceSnapshot) {
        val state = documentSelectionState
        if (state == null) replaceSelectionAlphaMask(SparseAlphaMask.fromSnapshot(selection), resetFeather = false)
        else if (state.logicalWidth == selection.logicalWidth && state.logicalHeight == selection.logicalHeight) state.replaceFrom(selection)
    }

    private fun finishRasterSelectionTransform(finalTransform: app.inkloom.engine.v5.tools.SelectionRasterTransform,
                                               /** Set once an infinite page grew to take what went past its edges (see [markTransformOverflowGrown]). */
                                               grownForOverflow: BooleanArray = BooleanArray(1)): Boolean {
        if (rasterSelectionTransformSessions.isEmpty() && layerMaskTransformPreviews.isEmpty()) return false
        val sessions = rasterSelectionTransformSessions.toMap()
        rasterSelectionTransformSessions.clear()
        val wholeLayer = rasterTransformWholeLayer
        rasterTransformWholeLayer = false
        val originalSelection = rasterSelectionTransformOriginalMask
        // A whole-layer move never had a selection to carry along or to restore.
        val transformedSelection = rasterSelectionTransformPreviewMask.takeUnless { wholeLayer }
        val maskPreviews = layerMaskTransformPreviews.toMap()
        val maskOriginals = layerMaskTransformOriginals.toMap()
        // Undo and redo replay this transform with the offsets it was finished with, not with
        // whatever a later transform has put in the shared map.
        val offsets = selectionLayerOffsets.toMap()
        layerMaskTransformOriginals.clear()
        layerMaskTransformPreviews.clear()
        val mixed = mixedSelectionDrafts.toMap()
        mixedSelectionDrafts.clear()
        rasterSelectionTransformOriginalMask = null
        rasterSelectionTransformPreviewMask = null
        rasterSelectionTransformWidth = 0
        rasterSelectionTransformHeight = 0
        val results = sessions.mapValues { (_, session) -> session.commit() ?: run { session.close(); null } }
        // Undo and redo go to the surfaces this transform was drawn on, as a stroke's do: one undo also takes back
        // an infinite page's growth, and the layers it swaps back arrive only with the next composition.
        val committedSurfaces = results.keys.associateWith { rasterTileSurfaceFor(it) }
        fun surfaceOf(layerId: String) = committedSurfaces[layerId] ?: rasterTileSurfaceFor(layerId)
        val activeResult = results[activeLayerId]
        rebuildSelectionDerivedState()
        val affine = finalTransform as? SelectionAffineTransform
        val vectorSources = vectorTransformSources.toMap()
        vectorTransformSources.clear()
        // Vector layers: the lines are transformed and their pixels rebuilt from them.
        val vectorEdits = vectorSources.mapNotNull { (layerId, source) ->
            val result = results[layerId] ?: return@mapNotNull null
            val surface = surfaceOf(layerId) ?: return@mapNotNull null
            val offset = offsets[layerId] ?: (0f to 0f)
            val transform = affine?.copy(translateX = affine.translateX + offset.first, translateY = affine.translateY + offset.second) ?: finalTransform
            val (before, selected) = source
            val frame = vectorFrame(surface)
            val after = TransformedVectors.apply(before, selected, frame, transform, scaleWidth = !transformKeepsLineWidth())
            var region = result.dirtyBounds
            (before.strokes + after.strokes).filter { it.id in selected }.forEach { stroke ->
                app.inkloom.engine.v5.tools.VectorLayerRenderer.paintBounds(stroke, frame, vectorBrushes)?.let { region = region.union(it) }
            }
            val fixup = app.inkloom.engine.v5.tools.VectorLayerRenderer.rerender(surface, after, frame, region, vectorBrushes)
            layerId to VectorTransformEdit(before, after, fixup, region)
        }.toMap()
        fun publish(layerId: String, useAfter: Boolean) {
            val result = results[layerId] ?: return
            val surface = surfaceOf(layerId) ?: return
            val vectorEdit = vectorEdits[layerId]
            if (vectorEdit != null) {
                val content = if (useAfter) vectorEdit.after else vectorEdit.before
                vectorExpected[layerId] = content
                onRasterLayerCommitted?.invoke(RasterLayerCommit(layerId, surface.snapshot(), vectorEdit.region, vector = content))
                return
            }
            val draft = mixed[layerId]
            val offset = offsets[layerId] ?: (0f to 0f)
            val layerAffine = affine?.copy(translateX = affine.translateX + offset.first, translateY = affine.translateY + offset.second)
            val replacement = if (draft != null && useAfter) draft.transformed(layerAffine ?: finalTransform, surface.logicalWidth,
                surface.logicalHeight, pageModelWidth, pageModelHeight, !transformKeepsLineWidth(), vectorPageCrop) else draft?.source?.elements
            val edit = draft?.let { app.inkloom.document.LayerElementEdit(it.source.elements.mapTo(mutableSetOf(), PageElement::id), replacement.orEmpty()) }
            if (edit != null) mixedElementExpected[layerId] = edit
            onRasterLayerCommitted?.invoke(RasterLayerCommit(layerId, surface.snapshot(), result.dirtyBounds, edit))
        }
        results.keys.forEach { layerId -> mixedElementOverrides.remove(layerId); publish(layerId, true) }
        val maskHistories = maskPreviews.mapNotNull { (layerId, snapshot) ->
            // A mask that could not be saved goes back to how it was, as a mask stroke does.
            onLayerMaskStrokeCommitted?.invoke(layerId, snapshot) ?: run {
                maskOriginals[layerId]?.let { original -> layerMaskSurfaces = layerMaskSurfaces + (layerId to original) }
                null
            }
        }
        invalidateLayerComposition(); invalidate()
        // Rulers linked to their layer move with it when the whole layer is transformed.
        val rulerMoves = rulerMovesForTransform(results.keys, finalTransform, affine, originalSelection)
        rulerMoves.forEach { (layerId, _, after) -> changeLayerRulers(layerId) { after } }
        recordExternalEdit(
            undo = {
                rulerMoves.forEach { (layerId, before, _) -> changeLayerRulers(layerId) { before } }
                vectorEdits.forEach { (layerId, edit) -> edit.fixup?.let { surfaceOf(layerId)?.apply(it, PixelTileSurface.HistoryDirection.UNDO) } }
                results.forEach { (layerId, result) -> result?.transactionRecord?.let { record ->
                    surfaceOf(layerId)?.apply(record, PixelTileSurface.HistoryDirection.UNDO)
                } }
                originalSelection.takeUnless { wholeLayer }?.let { original -> restoreTransformSelection(original) }
                rebuildSelectionDerivedState()
                results.keys.forEach { publish(it, false) }
                maskHistories.forEach { it.undo() }
            },
            redo = {
                rulerMoves.forEach { (layerId, _, after) -> changeLayerRulers(layerId) { after } }
                results.forEach { (layerId, result) -> result?.transactionRecord?.let { record ->
                    surfaceOf(layerId)?.apply(record, PixelTileSurface.HistoryDirection.REDO)
                } }
                vectorEdits.forEach { (layerId, edit) -> edit.fixup?.let { surfaceOf(layerId)?.apply(it, PixelTileSurface.HistoryDirection.REDO) } }
                transformedSelection?.let { selection -> restoreTransformSelection(selection) }
                rebuildSelectionDerivedState()
                // When the page grew to take this transform's pixels, its growth's redo brings the saved result back
                // (the grown page holds it); a save of these smaller layers landing after it would undo that.
                if (!grownForOverflow[0]) results.keys.forEach { publish(it, true) }
                maskHistories.forEach { it.redo() }
            },
            dispose = {
                results.values.filterNotNull().forEach { it.transactionRecord?.close() }
                vectorEdits.values.forEach { it.fixup?.close() }
                mixed.values.forEach(MixedSelectionDraft::close)
                maskHistories.forEach { it.dispose() }
            }, step = HistoryStep.TRANSFORM,
        )
        return true
    }

    /**
     * Link ruler to layer: when a transform covers the whole page, each transformed layer's
     * linked rulers follow it; guides follow only with Link guides to ruler.
     */
    private fun rulerMovesForTransform(layerIds: Set<String>, transform: app.inkloom.engine.v5.tools.SelectionRasterTransform,
                                       affine: SelectionAffineTransform?, selection: MaskTileSurfaceSnapshot?):
        List<Triple<String, app.inkloom.document.LayerRulers, app.inkloom.document.LayerRulers>> {
        val covered = selection?.nonZeroBounds() ?: return emptyList()
        if (covered.left > 0 || covered.top > 0 || covered.right < selection.logicalWidth || covered.bottom < selection.logicalHeight) return emptyList()
        return layerIds.mapNotNull { layerId ->
            val rulers = documentRulers[layerId]?.takeIf { it.linkedToLayer && !it.isEmpty } ?: return@mapNotNull null
            val surface = rasterTileSurfaceFor(layerId) ?: return@mapNotNull null
            val w = surface.logicalWidth.toFloat(); val h = surface.logicalHeight.toFloat()
            val offset = selectionLayerOffsets[layerId] ?: (0f to 0f)
            val layerTransform = affine?.copy(translateX = affine.translateX + offset.first, translateY = affine.translateY + offset.second) ?: transform
            val moved = app.inkloom.document.RulerGeometry.mapped(RulerCrop.project(rulers, rulerPageCrop),
                { x, y -> layerTransform.forward(x * w, y * h).let { (px, py) -> px / w to py / h } }, includeGuides = rulers.linkGuides, sourceAspect = w / h.coerceAtLeast(1f))
            Triple(layerId, rulers, RulerCrop.unproject(moved, rulerPageCrop))
        }
    }

    private fun cancelRasterSelectionTransform() {
        vectorTransformSources.clear()
        val wholeLayer = rasterTransformWholeLayer
        rasterTransformWholeLayer = false
        if (rasterSelectionTransformSessions.isEmpty() && mixedSelectionDrafts.isEmpty() && layerMaskTransformOriginals.isEmpty()) return
        rasterSelectionTransformSessions.values.forEach(RasterSelectionTransformSession::cancel)
        rasterSelectionTransformSessions.clear()
        mixedSelectionDrafts.keys.forEach(mixedElementOverrides::remove)
        mixedSelectionDrafts.values.forEach(MixedSelectionDraft::close)
        mixedSelectionDrafts.clear()
        layerMaskTransformOriginals.forEach { (layerId, original) ->
            layerMaskSurfaces = layerMaskSurfaces + (layerId to original)
        }
        layerMaskTransformOriginals.clear()
        layerMaskTransformPreviews.clear()
        selectionLayerOffsets.clear()
        invalidateLayerComposition()
        rasterSelectionTransformOriginalMask.takeUnless { wholeLayer }?.let { original ->
            documentSelectionState?.replaceFrom(original)
                ?: replaceSelectionAlphaMask(SparseAlphaMask.fromSnapshot(original), resetFeather = false)
        }
        rasterSelectionTransformOriginalMask = null
        rasterSelectionTransformPreviewMask = null
        rasterSelectionTransformWidth = 0
        rasterSelectionTransformHeight = 0
        rebuildSelectionDerivedState()
    }

    private fun drawSelectionHandles(canvas: Canvas) {
        if (layerMoveDrag != null) drawSnapGuides(canvas, layerMoveSnapped, rasterSelectionTransformWidth, rasterSelectionTransformHeight, width, height,
            resources.displayMetrics.density / viewportScale.coerceAtLeast(.1f))
        selectionCanvasTransform?.draw(canvas, width, height, viewportScale)
        // The area a Ctrl+Shift drag is selecting layers in.
        layerSelectDown?.let { (downX, downY) -> layerSelectCurrent?.let { (x, y) ->
            canvas.drawRect(minOf(downX, x), minOf(downY, y), maxOf(downX, x), maxOf(downY, y), layerSelectPaint)
        } }
    }

    private fun drawSymmetryGuides(canvas: Canvas) {
        if (symmetryMode == SymmetryMode.NONE || width <= 0 || height <= 0) return
        paint.style = Paint.Style.STROKE; paint.color = Color.rgb(210, 210, 206); paint.alpha = 150; paint.strokeWidth = 1.5f * resources.displayMetrics.density
        val state = symmetryGuide.normalized()
        val cx = state.centerX * width; val cy = state.centerY * height
        val base = Math.toRadians(state.angleDegrees.toDouble()).toFloat()
        val reach = kotlin.math.hypot(width.toDouble(), height.toDouble()).toFloat() * 1.2f
        fun axis(angle: Float) {
            val dx = kotlin.math.cos(angle) * reach
            val dy = kotlin.math.sin(angle) * reach
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, paint)
        }
        when (symmetryMode) {
            SymmetryMode.VERTICAL, SymmetryMode.QUADRANT -> axis(base + Math.PI.toFloat() / 2f)
            else -> Unit
        }
        when (symmetryMode) {
            SymmetryMode.HORIZONTAL, SymmetryMode.QUADRANT -> axis(base)
            else -> Unit
        }
        when (symmetryMode) {
            SymmetryMode.LINES -> app.inkloom.document.SymmetryLines.rays(state.lines, base).forEach { angle ->
                canvas.drawLine(cx, cy, cx + kotlin.math.cos(angle) * reach, cy + kotlin.math.sin(angle) * reach, paint)
            }
            SymmetryMode.RADIAL_4, SymmetryMode.RADIAL_6, SymmetryMode.RADIAL_8 -> {
                val n = when (symmetryMode) { SymmetryMode.RADIAL_4 -> 4; SymmetryMode.RADIAL_6 -> 6; SymmetryMode.RADIAL_8 -> 8; else -> 4 }
                for (k in 0 until n) {
                    val angle = base + (Math.PI * 2.0 * k / n).toFloat()
                    canvas.drawLine(cx, cy, cx + kotlin.math.cos(angle) * reach, cy + kotlin.math.sin(angle) * reach, paint)
                }
            }
            else -> Unit
        }
        val density = resources.displayMetrics.density
        val handle = SymmetryGuide.rotationHandle(state, width.toFloat(), height.toFloat(), SYMMETRY_HANDLE_DISTANCE_DP * density)
        rulerFillPaint.color = Color.rgb(238, 238, 234); rulerFillPaint.alpha = 245
        canvas.drawCircle(cx, cy, 9f * density, rulerFillPaint)
        canvas.drawCircle(handle.x, handle.y, 8f * density, rulerFillPaint)
        rulerLinePaint.color = Color.rgb(56, 56, 54); rulerLinePaint.alpha = 230; rulerLinePaint.strokeWidth = 1.5f * density
        canvas.drawCircle(cx, cy, 9f * density, rulerLinePaint)
        canvas.drawCircle(handle.x, handle.y, 8f * density, rulerLinePaint)
    }

    /** The tool for a contact before modifiers: the chosen tool, the pen's eraser end, or a pen button's tool. */
    private fun baseTool(event: MotionEvent, toolType: Int): EditorTool {
        // The tail switch, as Modifier Key Settings sets it.
        if (toolType == MotionEvent.TOOL_TYPE_ERASER) return when (CanvasModifierMap.custom.tail) {
            TailSwitchAction.ERASER -> EditorTool.ERASER
            TailSwitchAction.EYEDROPPER -> EditorTool.EYEDROPPER
            TailSwitchAction.CURRENT_TOOL -> tool
        }
        // Only a pen has side buttons; a mouse reports its wheel button as the pen's third one.
        return when (if (toolType == MotionEvent.TOOL_TYPE_STYLUS) resolveStylusButtonAction(event.buttonState) else StylusButtonAction.NONE) {
            StylusButtonAction.ERASER -> EditorTool.ERASER
            StylusButtonAction.LASSO -> EditorTool.SELECT
            StylusButtonAction.EYEDROPPER -> EditorTool.EYEDROPPER
            StylusButtonAction.HAND, StylusButtonAction.UNDO, StylusButtonAction.REDO, StylusButtonAction.NONE -> tool
        }
    }

    /** Space never reaches a tool: it turns the contact into view navigation first. */
    private fun modifierAction(event: MotionEvent, toolType: Int): ModifierAction =
        CanvasModifierMap.action(CanvasModifierMap.family(baseTool(event, toolType), selectionShape, fillPen = fillSubTool == FillSubTool.LEFTOVER_PEN,
            moveLayerTool = ViewToolSelection.current == app.inkloom.settings.ViewToolKind.MOVE_LAYER), modifiers(event).copy(space = false))

    private fun resolveTool(event: MotionEvent, toolType: Int): EditorTool =
        CanvasModifierMap.toolFor(baseTool(event, toolType), modifierAction(event, toolType))

    /** An unbound mouse wheel scrolls the view; Shift scrolls sideways and Ctrl zooms about the pointer. */
    private fun scrollViewByWheel(event: MotionEvent): Boolean {
        val held = modifiers(event)
        val step = MouseWheelNavigation.step(event.getAxisValue(MotionEvent.AXIS_VSCROLL), event.getAxisValue(MotionEvent.AXIS_HSCROLL),
            CanvasModifierMap.custom.wheel(CanvasModifiers(shift = held.shift, ctrl = held.ctrl, alt = held.alt)), WHEEL_NOTCH_DP * resources.displayMetrics.density) ?: return false
        when (step) {
            is WheelStep.Zoom -> onViewportScale(step.factor, event.x, event.y)
            is WheelStep.Pan -> onViewportPan(step.dx, step.dy)
            is WheelStep.Rotate -> onViewportRotateAround?.invoke(step.degrees, event.x, event.y) ?: onViewportRotate(step.degrees)
        }
        return true
    }

    private fun modifiers(event: MotionEvent) = heldModifiers() + CanvasModifiers.fromMeta(event.metaState)
    private fun ctrlHeld(event: MotionEvent) = modifiers(event).ctrl
    private fun altHeld(event: MotionEvent) = modifiers(event).alt
    private fun shiftHeld(event: MotionEvent) = modifiers(event).shift

    /** Shift+click: a straight line with the current brush or eraser from where the last stroke on this layer ended. */
    private fun drawShiftLine(normalizedX: Float, normalizedY: Float): Boolean {
        val lineTool = activeTool ?: return false
        val start = CanvasModifierKeys.straightLineStart(lineTool, contactModifierAction, lastPaintEnd, activeLayerId) ?: return false
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return false
        if (v5StrokeController.isActive) return false
        val end = snapCanvasPoint(normalizedX, normalizedY)
        val w = surface.logicalWidth.toFloat(); val h = surface.logicalHeight.toFloat()
        paintFigure(surface, floatArrayOf(start.x * w, start.y * h, end.x * w, end.y * h), commit = true, tool = lineTool)
        lastPaintEnd = PaintEnd(activeLayerId, end.x, end.y)
        invalidate()
        return true
    }

    /**
     * Object on Ctrl: the layer being edited (its selected part when there is a selection,
     * with the selection) follows the drag. Nothing is prepared until the contact leaves the tap
     * slop; the finished move is one undo step and a drag that ends where it began leaves none.
     */
    private fun updateLayerMove(drag: LayerMoveDrag, x: Float, y: Float, fixDirection: Boolean) {
        if (drag.rejected) return
        val wasMoving = drag.moving
        val layerWidth = rasterSelectionTransformWidth.takeIf { it > 0 } ?: rasterTileSurfaceFor(activeLayerId)?.logicalWidth ?: width
        val pixelsPerUnit = layerWidth / width.coerceAtLeast(1).toFloat()
        val dragged = drag.offset(x, y, pixelsPerUnit, fixDirection)
        if (!drag.moving) return
        if (!wasMoving && !beginLayerMove()) { drag.rejected = true; return }
        val (offset, snapped) = layerMoveSnap?.snap(dragged, ActiveCanvasPreferences.value.moveSnap.distance / viewportScale.coerceAtLeast(.01f) * pixelsPerUnit, fixDirection)
            ?: (dragged to app.inkloom.document.SnapResult())
        if (snapped.guideX != layerMoveSnapped.guideX || snapped.guideY != layerMoveSnapped.guideY) invalidate()
        layerMoveSnapped = snapped
        if (offset == layerMoveOffset) return
        layerMoveOffset = offset
        runCatching { updateRasterSelectionTransform(layerMoveTransform(offset)) }.onFailure {
            drag.rejected = true
            cancelRasterSelectionTransform()
            onPaintCapabilityRejected("Unable to move this layer: ${it.message.orEmpty()}")
        }
        invalidate()
    }

    private fun beginLayerMove(): Boolean {
        commitSelectionContour()
        finishSelectionColorFill(true)
        if (selectionCanvasTransform != null) return false
        layerMoveOffset = 0 to 0
        if (!beginRasterSelectionTransform(wholeLayer = !hasSelection())) return false
        // Keep original image: what moves is a copy, and the pixels it left stay.
        if (layerMoveCopies) rasterSelectionTransformSessions.values.forEach { it.keepOriginal = true }
        layerMoveSnapped = app.inkloom.document.SnapResult()
        layerMoveSnap = moveSnapLines().takeUnless(SnapLines::isEmpty)?.let { lines -> movedContentBox()?.let { LayerMoveSnap(it, lines) } }
        return true
    }

    /** The lines the move just begun snaps to, in the moved layers' pixels. */
    private fun moveSnapLines(): SnapLines = SnapLines.of(rasterSelectionTransformWidth, rasterSelectionTransformHeight,
        ActiveCanvasPreferences.value.moveSnap, canvasHasEdges = !infinitePage, ::otherLayerBoxes)

    /** What each layer that stays put holds, in the moved layers' pixels. */
    private fun otherLayerBoxes(): List<app.inkloom.document.SnapBox> = layerOrder
        .filter { it != activeLayerId && it !in rasterSelectionTransformSessions && (layerOpacities[it] ?: 1f) > 0f }
        .mapNotNull { id -> layerContentBox(id, if (mixedElementOverrides.containsKey(id)) mixedElementOverrides[id] else layerElementBitmaps[id]) }

    /** What the move just begun takes along: the layers' whole content, or the selected part. */
    private fun movedContentBox(): app.inkloom.document.SnapBox? {
        val selection = rasterSelectionTransformOriginalMask.takeUnless { rasterTransformWholeLayer }
        val boxes = rasterSelectionTransformSessions.keys.mapNotNull { id ->
            if (selection == null) layerContentBox(id, layerElementBitmaps[id])
            else rasterTileSurfaceFor(id)?.snapshot()?.let { app.inkloom.engine.v5.tools.selectedContentBounds(it, selection) }
                ?.let { app.inkloom.document.SnapBox(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
        }
        val w = rasterSelectionTransformWidth; val h = rasterSelectionTransformHeight
        // Objects in a selection have no pixels here: the selection's own box stands for them.
        return boxes.reduceOrNull { a, b -> app.inkloom.document.SnapBox(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }
            ?: selection?.let { selectionBounds() }?.let { app.inkloom.document.SnapBox(it.left * w, it.top * h, it.right * w, it.bottom * h) }
    }

    /** The box round all a layer shows, its [elements] included, in the moved layers' pixels; null when it is empty. */
    private fun layerContentBox(layerId: String, elements: LayerElementBitmaps?): app.inkloom.document.SnapBox? {
        val bounds = RectF()
        fun include(left: Int, top: Int, right: Int, bottom: Int, w: Int, h: Int) =
            bounds.union(left.toFloat() / w, top.toFloat() / h, right.toFloat() / w, bottom.toFloat() / h)
        (listOfNotNull(rasterLayerTileSurfaces[layerId]?.snapshot()) + elements?.surfaces().orEmpty()).forEach { surface ->
            app.inkloom.engine.v5.tools.selectionContentBounds(surface)?.let { include(it.left, it.top, it.right, it.bottom, surface.logicalWidth, surface.logicalHeight) }
        }
        listOfNotNull(elements?.base, elements?.additions).filterNot(Bitmap::isRecycled).forEach { bitmap ->
            NativeRasterOps.alphaBounds(bitmap)?.let { include(it.left, it.top, it.right, it.bottom, bitmap.width, bitmap.height) }
        }
        if (bounds.isEmpty) return null
        val w = rasterSelectionTransformWidth; val h = rasterSelectionTransformHeight
        return app.inkloom.document.SnapBox(bounds.left * w, bounds.top * h, bounds.right * w, bounds.bottom * h)
    }

    /**
     * Object tool for one contact (Ctrl on the drawing tools): the topmost layer with
     * content under the pen becomes the editing layer, and from there a drag moves it as Move
     * layer does. Over an empty spot the contact does nothing.
     */
    private fun beginObjectContact(x: Float, y: Float, normalizedX: Float, normalizedY: Float) {
        val target = layerCandidatesAt(normalizedX, normalizedY).firstOrNull()
        if (target == null) {
            endContact()
            pageContactRejected = true
            return
        }
        if (target != activeLayerId) {
            // Changing the editing layer ends whatever gesture the old one had; the app's own selection follows.
            activeLayerId = target
            onLayerPickCandidates(listOf(target))
        }
        layerMoveCopies = false
        objectContact = true
        layerMoveDrag = LayerMoveDrag(x, y, navigationTouchSlop)
    }

    /** The visible layers with content inside the given part of the page (fractions), topmost first. */
    internal fun layersWithContentIn(left: Float, top: Float, right: Float, bottom: Float): List<String> = layerOrder.asReversed().filter { layerId ->
        if ((layerOpacities[layerId] ?: 1f) <= 0f) return@filter false
        fun inside(l: Float, t: Float, r: Float, b: Float) = l < right && r > left && t < bottom && b > top
        val raster = rasterLayerTileSurfaces[layerId]?.snapshot()?.let { snapshot ->
            app.inkloom.engine.v5.tools.selectionContentBounds(snapshot)?.let { b ->
                inside(b.left.toFloat() / snapshot.logicalWidth, b.top.toFloat() / snapshot.logicalHeight,
                    b.right.toFloat() / snapshot.logicalWidth, b.bottom.toFloat() / snapshot.logicalHeight)
            }
        } == true
        val elements = layerElementBitmaps[layerId]
        raster || listOfNotNull(elements?.base, elements?.additions).filterNot(Bitmap::isRecycled).any { bitmap ->
            NativeRasterOps.alphaBounds(bitmap)?.let { b ->
                inside(b.left.toFloat() / bitmap.width, b.top.toFloat() / bitmap.height, b.right.toFloat() / bitmap.width, b.bottom.toFloat() / bitmap.height)
            } == true
        }
    }

    /** Shift+click with Blend or Liquify: the tool runs along a straight line from where its last stroke on this layer ended. */
    private fun rasterToolShiftLine(x: Float, y: Float): Boolean {
        val lineTool = activeTool
        if (contactModifierAction != ModifierAction.STRAIGHT_LINE || (lineTool != EditorTool.SMUDGE && lineTool != EditorTool.LIQUIFY)) return false
        val start = lastPaintEnd?.takeIf { it.layerId == activeLayerId } ?: return false
        val smudge = lineTool == EditorTool.SMUDGE
        if (smudge && cloneStamp.enabled) return false
        if (!(if (smudge) beginSmudgeGesture(start.x, start.y) else beginLiquifyGesture(start.x, start.y, 1f))) return false
        // A point every few pixels, as a steady hand would leave.
        val steps = (hypot((x - start.x) * width, (y - start.y) * height) / SHIFT_LINE_STEP_PX).toInt().coerceIn(1, 4000)
        for (step in 1..steps) {
            val t = step / steps.toFloat()
            val px = start.x + (x - start.x) * t; val py = start.y + (y - start.y) * t
            if (smudge) scheduleSmudge(px, py, 1f) else scheduleLiquify(px, py, 1f)
        }
        if (smudge) { flushSmudgeFrame(); commitSmudgeGesture() } else { flushLiquifyFrame(); finishLiquifyGesture() }
        lastPaintEnd = PaintEnd(activeLayerId, x, y)
        invalidate()
        return true
    }

    private fun layerMoveTransform(offset: Pair<Int, Int>) =
        SelectionAffineTransform(centerX = 0f, centerY = 0f, translateX = offset.first.toFloat(), translateY = offset.second.toFloat())

    private fun finishLayerMove(apply: Boolean) {
        val drag = layerMoveDrag ?: return
        layerMoveDrag = null
        if (drag.moving && !drag.rejected) {
            if (!apply || layerMoveOffset == (0 to 0) || !finishRasterSelectionTransform(layerMoveTransform(layerMoveOffset)))
                cancelRasterSelectionTransform()
        }
        layerMoveOffset = 0 to 0
        layerMoveSnap = null
        endContact()
        invalidate()
    }

    private var informationX = 0f
    private var informationY = 0f
    private var informationPointerShown = false
    private var pointerWindowX = Float.NaN
    private var pointerWindowY = Float.NaN

    /** Where the pen or finger was last seen over the canvas, in window pixels; null before any. Pop-up palettes open there. */
    internal fun pointerInWindow(): Pair<Float, Float>? = if (pointerWindowX.isNaN()) null else pointerWindowX to pointerWindowY
    private var informationSelectionRevision = -1L
    private var informationSelection: FloatArray? = null

    /**
     * What the Information palette shows, in canvas pixels: the pointer, the selection's size (the
     * transform's while one is open) and the transform's angle. Read once a frame while the
     * palette is open; the selection's bounds are measured again only when the selection changes.
     */
    internal fun information(): CanvasInformation {
        val surface = rasterTileSurfaceFor(activeLayerId)
        val pageWidth = surface?.logicalWidth ?: pageModelWidth.roundToInt()
        val pageHeight = surface?.logicalHeight ?: pageModelHeight.roundToInt()
        val pointer = if (informationPointerShown && width > 0 && height > 0) informationX / width to informationY / height else null
        val transform = selectionCanvasTransform
        val selection = if (transform != null && rasterSelectionTransformWidth > 0 && rasterSelectionTransformHeight > 0) {
            val pose = transform.pose
            floatArrayOf(0f, 0f, kotlin.math.abs(pose.width) / rasterSelectionTransformWidth, kotlin.math.abs(pose.height) / rasterSelectionTransformHeight)
        } else selectionMaskForRasterTools().let { mask ->
            if (mask == null) { informationSelectionRevision = -1L; informationSelection = null }
            else if (mask.revision != informationSelectionRevision) {
                informationSelectionRevision = mask.revision
                informationSelection = mask.nonZeroBounds()?.let { bounds ->
                    floatArrayOf(bounds.left.toFloat() / mask.logicalWidth, bounds.top.toFloat() / mask.logicalHeight,
                        bounds.right.toFloat() / mask.logicalWidth, bounds.bottom.toFloat() / mask.logicalHeight)
                }
            }
            informationSelection
        }
        return CanvasInformation.of(pointer, selection, pageWidth, pageHeight, transform?.pose?.angle,
            pixelsPerInch = pageDpi * pageWidth / pageModelWidth.coerceAtLeast(1f))
    }

    /** With Move layer, arrow keys no shortcut claims nudge the layer 1 px, 10 px with Shift, each press one undo step. */
    private fun viewToolKey(keyCode: Int, event: KeyEvent): Boolean {
        val held = heldModifiers() + CanvasModifiers.fromMeta(event.metaState)
        if (ViewToolSelection.current != app.inkloom.settings.ViewToolKind.MOVE_LAYER || held.ctrl || held.alt) return false
        val (dx, dy) = app.inkloom.settings.ViewToolKinds.nudge(keyCode, held.shift) ?: return false
        nudgeLayer(dx, dy)
        return true
    }

    /** Moves the editing layer (or its selected part) by whole layer pixels, as one undo step. */
    internal fun nudgeLayer(dx: Int, dy: Int): Boolean {
        if (layerMoveDrag != null || (dx == 0 && dy == 0) || !beginLayerMove()) return false
        val applied = runCatching { updateRasterSelectionTransform(layerMoveTransform(dx to dy)) }.isSuccess &&
            finishRasterSelectionTransform(layerMoveTransform(dx to dy))
        if (!applied) cancelRasterSelectionTransform()
        layerMoveOffset = 0 to 0
        invalidate()
        return applied
    }

    var drawAndHoldEnabled = true
    var drawAndHoldDelayMillis = 650L
    private var heldPaintConfiguration: V5PaintConfiguration? = null
    private val holdSamples = ArrayList<RawDocumentSample>()
    private var holdAnchor: RawDocumentSample? = null
    private var regularizedStroke: List<RawDocumentSample>? = null
    /** The raw held stroke, whose pressure and timing the regular shape keeps. */
    private var regularizedTemplate: List<RawDocumentSample>? = null
    private var heldShape: app.inkloom.engine.v5.runtime.HeldShape? = null
    /** The active layer just before the current stroke, for editing a held shape afterwards. */
    private var gestureBackdrop: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot? = null
    /** Handles of the held shape just drawn; dragging one reshapes the stroke. */
    internal var shapeEditor: HeldShapeEditor? = null
        private set
    private var shapeHandleContact = false
    private var shapeDragTime = 0L
    internal var heldStrokeKind: app.inkloom.engine.v5.runtime.StrokeRegularizer.Kind? = null
        private set
    private val regularizeHeldStroke = Runnable {
        if (drawAndHoldEnabled && v5StrokeController.isActive &&
            activeTool in INK_TOOLS) {
            val fit = if (pixelArt) app.inkloom.engine.v5.runtime.StrokeRegularizer.fit(holdSamples, minimumLength = 4f, minimumClosedLength = 12f)
                else app.inkloom.engine.v5.runtime.StrokeRegularizer.fit(holdSamples)
            fit?.let { fitted ->
                if (replaceHeldStroke(fitted.samples)) {
                    regularizedStroke = fitted.samples
                    regularizedTemplate = holdSamples.toList()
                    heldShape = fitted.shape
                    heldStrokeKind = fitted.kind
                    stopContinuousPlot()
                    performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    announceForAccessibility("${fitted.kind.name.lowercase().replaceFirstChar(Char::uppercase)} regularized")
                }
            }
        }
    }

    private fun resetDrawAndHold() {
        v5MainHandler.removeCallbacks(regularizeHeldStroke)
        heldPaintConfiguration = null
        holdSamples.clear()
        holdAnchor = null
        regularizedStroke = null
        regularizedTemplate = null
        heldShape = null
        heldStrokeKind = null
    }

    private fun trackDrawAndHold(samples: List<RawDocumentSample>, surface: PixelTileSurface) {
        if (heldPaintConfiguration == null || regularizedStroke != null) return
        val slop = 3f * resources.displayMetrics.density * surface.logicalWidth /
            width.coerceAtLeast(1) / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
        samples.forEach { sample ->
            // Keep a bounded geometry trace even for a very long continuous contact.
            if (holdSamples.size >= 4096) {
                val reduced = holdSamples.filterIndexed { index, _ -> index == 0 || index % 2 == 1 }
                holdSamples.clear(); holdSamples.addAll(reduced)
            }
            holdSamples.add(sample)
            val anchor = holdAnchor
            if (anchor == null || kotlin.math.hypot(sample.x - anchor.x, sample.y - anchor.y) > slop) {
                holdAnchor = sample
                v5MainHandler.removeCallbacks(regularizeHeldStroke)
                v5MainHandler.postDelayed(regularizeHeldStroke, drawAndHoldDelayMillis.coerceIn(300L, 1500L))
            }
        }
    }

    private fun replaceHeldStroke(samples: List<RawDocumentSample>): Boolean {
        val configuration = heldPaintConfiguration ?: return false
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return false
        return v5StrokeController.replaceActive(activeLayerId, surface, configuration.paintOp,
            configuration.maximumRadius, configuration.runtimeId, samples, configuration.composite)
    }

    private data class V5PaintConfiguration(
        val paintOp: app.inkloom.engine.v5.raster.PaintOp,
        val maximumRadius: Float,
        val runtimeId: String,
        val smoothing: Float = 0f,
        val executionIdentity: BrushExecutionIdentity? = null,
        val vector: VectorGesture? = null,
        val smoothingBySpeed: app.inkloom.brushpresetv5.SpeedStabilizationMode? = null,
        val composite: app.inkloom.engine.v5.surface.StrokeComposite = app.inkloom.engine.v5.surface.StrokeComposite.NORMAL,
        /** Erase on all layers: the same stroke on every other editable layer. */
        val otherLayers: app.inkloom.engine.v5.raster.LayerFanOutPaintOp? = null,
        val otherVectorLayers: OtherVectorLayers? = null,
    )

    /** What a held shape needs to be edited after its stroke lands. */
    private class ShapeSeed(val shape: app.inkloom.engine.v5.runtime.HeldShape, val template: List<RawDocumentSample>,
                            val configuration: V5PaintConfiguration, val backdrop: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot)

    /** Surface pixels of a view point on the shape editor's layer. */
    private fun shapePoint(editor: HeldShapeEditor, x: Float, y: Float): Pair<Float, Float>? {
        val surface = rasterTileSurfaceFor(editor.layerId) ?: return null
        return x * surface.logicalWidth / width.coerceAtLeast(1) to y * surface.logicalHeight / height.coerceAtLeast(1)
    }

    /** Ends editing the held shape's handles; true when they were showing. */
    private fun dismissShapeEditor(): Boolean {
        val editor = shapeEditor ?: return false
        if (editor.dragging) return false
        shapeEditor = null
        invalidate()
        return true
    }

    /**
     * Handles of the held shape: true when this contact belongs to them. A contact that misses
     * every handle only ends the editing, as QuickShape's tap away does: it never paints.
     */
    private fun handleShapeEditor(action: Int, x: Float, y: Float, canceled: Boolean): Boolean {
        val editor = shapeEditor ?: return false
        if (editor.layerId != activeLayerId) { shapeEditor = null; invalidate(); return false }
        val surface = rasterTileSurfaceFor(editor.layerId) ?: return false
        val (sx, sy) = shapePoint(editor, x, y) ?: return false
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                val radius = 22f * resources.displayMetrics.density / rulerScale() * surface.logicalWidth / width.coerceAtLeast(1)
                val handle = editor.handleAt(sx, sy, radius)
                if (handle == null) { shapeEditor = null; invalidate(); return true }
                editor.beginDrag(handle)
                shapeDragTime = 0L
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!editor.dragging) return false
                val now = SystemClock.uptimeMillis()
                // Repainting the whole stroke on every move would outrun the pen; about 30 times a second is smooth.
                if (now - shapeDragTime >= 32L) {
                    shapeDragTime = now
                    editor.dragTo(sx, sy)?.let { invalidateV5Damage(surface, it) }
                }
                invalidate()
                return true
            }
            else -> {
                if (!editor.dragging) return false
                if (canceled) { editor.cancelDrag()?.let { invalidateV5Damage(surface, it) }; invalidate(); return true }
                editor.dragTo(sx, sy)
                val edit = editor.endDrag() ?: return true
                val layerId = editor.layerId
                val bounds = Rect(edit.bounds.left, edit.bounds.top, edit.bounds.right, edit.bounds.bottom)
                fun publish() { commitRasterLayerPatch(surface.snapshot(), bounds, layerId); invalidateV5Damage(surface, edit.bounds) }
                publish()
                recordExternalEdit(
                    undo = { edit.paint?.let { surface.apply(it, PixelTileSurface.HistoryDirection.UNDO) }; surface.apply(edit.restore, PixelTileSurface.HistoryDirection.UNDO); publish() },
                    redo = { surface.apply(edit.restore, PixelTileSurface.HistoryDirection.REDO); edit.paint?.let { surface.apply(it, PixelTileSurface.HistoryDirection.REDO) }; publish() },
                    dispose = { edit.restore.close(); edit.paint?.close() }, step = HistoryStep.STROKE,
                )
                invalidate()
                return true
            }
        }
    }

    private fun drawShapeHandles(canvas: Canvas) {
        val editor = shapeEditor ?: return
        val surface = rasterTileSurfaceFor(editor.layerId) ?: return
        if (editor.layerId != activeLayerId) return
        val scale = rulerScale(); val density = resources.displayMetrics.density
        val sx = width.toFloat() / surface.logicalWidth; val sy = height.toFloat() / surface.logicalHeight
        shapeHandlePaint.strokeWidth = 1.5f * density / scale
        editor.shape.handles().forEach { (x, y) ->
            shapeHandleFill.color = Color.WHITE
            canvas.drawCircle(x * sx, y * sy, 7f * density / scale, shapeHandleFill)
            canvas.drawCircle(x * sx, y * sy, 7f * density / scale, shapeHandlePaint)
        }
    }
    private val shapeHandlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF2F80ED.toInt() }
    private val shapeHandleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    /** A stroke on a vector layer: the pen's line settings, or null for the vector eraser. */
    private class VectorGesture(
        val layerId: String,
        val recorder: app.inkloom.engine.v5.raster.RecordingPaintOp,
        val pen: app.inkloom.document.VectorStroke?,
        val eraserRadius: Float,
        val transforms: List<PaintSampleTransform>,
        val frame: app.inkloom.document.VectorFrame,
        /** Vector magnet reach in frame pixels; 0 when the magnet is off. */
        val magnetReach: Float = 0f,
        val magnetWholeLine: Boolean = false,
        /** Finger or mouse taper (Preferences > Tool): the stored pressure falls off over this many page units at each end; 0 keeps it. */
        val fingerTaperLength: Float = 0f,
    ) {
        /** The placed points of a curve or polyline figure this stroke draws. */
        var figure: FigureAnchors? = null
    }

    /** A figure's [outline] and the [anchors] it was placed by (both x, y pixel pairs); [cornered] for straight spans. */
    private class FigureAnchors(val outline: FloatArray, val anchors: FloatArray, val cornered: Boolean)

    /** Rulers covering the active layer (visible-page fractions), for drawing and snapping. */
    private var applicableRulers: List<app.inkloom.document.ApplicableRuler> = emptyList()
    /** The perspective ruler covering the active layer; it replaces the page-wide perspective guide. */
    private var layerPerspective: app.inkloom.document.PerspectiveRuler? = null
    private fun effectivePerspectiveGuide(): PerspectiveGuideState =
        layerPerspective?.asGuide()?.let { if (snapToSpecialRulers) it else it.copy(assisted = false) } ?: PerspectiveGuideState()
    private var activeShapeRulerSnap: app.inkloom.document.RulerSnapSession? = null
    private var rulerSnapDecided = false
    /** Snap to ruler: rulers, ruler-pen and vector rulers, the on-canvas ruler and frame borders. */
    var snapToRulers = true
    /** Snap to special ruler: special, symmetrical and perspective rulers and guides. */
    var snapToSpecialRulers = true
    /** Each tool's Enable snapping and Fill's / Auto select's Snap to symmetry ruler, as [app.inkloom.settings.ToolRulerSnapping] stores them. */
    var toolRulerSnapping = ""

    /** Whether [tool] with its sub tool follows rulers, special and perspective rulers and the symmetrical ruler. */
    private fun followsRulers(tool: EditorTool? = activeTool ?: this.tool): Boolean {
        // A pen or eraser sub tool keeps its own Enable snapping.
        if (tool == this.tool && (tool == EditorTool.PEN || tool == EditorTool.ERASER))
            compiledBrushProgramV5?.preset?.stroke?.let { return it.snapping }
        val target = app.inkloom.settings.ToolRulerSnapping.target(tool ?: return false, selectionShape, fillSubTool) ?: return false
        return app.inkloom.settings.ToolRulerSnapping.enabled(toolRulerSnapping, target)
    }

    /** The pen sub tool's own Vector magnet; without a sub tool, the app-wide one. */
    private fun subToolMagnet(program: CompiledBrushProgramV5?): app.inkloom.settings.VectorMagnetOptions =
        program?.preset?.stroke?.let { app.inkloom.settings.VectorMagnetOptions(it.vectorMagnet, it.vectorMagnetStrength.coerceIn(0f, 1f), vectorMagnet.wholeLine) }
            ?: vectorMagnet

    /** The symmetrical ruler's copies in a [width] by [height] pixel space, the identity first; only it when [tool] does not follow. */
    private fun symmetryCopies(width: Float, height: Float, tool: EditorTool? = activeTool ?: this.tool): List<PaintSampleTransform> =
        if (!symmetryAssisted || !snapToSpecialRulers || !followsRulers(tool)) listOf(PaintSampleTransform.Identity) else symmetryTransforms(width, height)
    internal val rulerTool = RulerToolController(resources.displayMetrics.density).apply {
        onChanged = { invalidate() }
        onCommit = { edited -> editLayerRulers(activeLayerId) { RulerCrop.unproject(edited, rulerPageCrop) } }; onCommitNewLayer = { made -> onRulerLayerCreationRequested?.invoke(activeLayerId, RulerCrop.unproject(made, rulerPageCrop)) }
        onSymmetry = { guide -> SymmetryRulerHook.placing = true; symmetryGuide = guide; onSymmetryGuideChanged(guide) }
    }
    /** Every layer's rulers as the document holds them (whole-page fractions). */
    private var documentRulers: Map<String, app.inkloom.document.LayerRulers> = emptyMap()
    private var rulerPageCrop = app.inkloom.document.PageCrop()
    /** The host saves a layer's rulers; history is recorded here. */
    var onSaveLayerRulers: (String, app.inkloom.document.LayerRulers?) -> Unit = { _, _ -> }

    /** Rulers covering the active layer (visible-page fractions), and every layer's saved rulers. */
    fun setRulers(applicable: List<app.inkloom.document.ApplicableRuler>, layers: Map<String, app.inkloom.document.LayerRulers>,
                  crop: app.inkloom.document.PageCrop, perspective: app.inkloom.document.PerspectiveRuler? = null,
                  specials: List<Pair<String, app.inkloom.document.SpecialRuler>> = emptyList()) {
        applicableRulers = applicable
        layerPerspective = perspective
        specialRulers.rulers = specials
        specialRulers.activeLayerId = activeLayerId
        documentRulers = layers
        rulerPageCrop = crop
        if (activeTool != EditorTool.RULER) rulerTool.rulers = layers[activeLayerId]?.let { RulerCrop.project(it, crop) }
        invalidate()
    }

    /** Saves a change to a layer's rulers without history; returns the rulers before and after. */
    private fun changeLayerRulers(layerId: String, change: (app.inkloom.document.LayerRulers?) -> app.inkloom.document.LayerRulers?):
        Pair<app.inkloom.document.LayerRulers?, app.inkloom.document.LayerRulers?>? {
        val before = documentRulers[layerId]
        val after = change(before)?.takeUnless { it.isEmpty && it.range == app.inkloom.document.RulerRange.EDITING_TARGET }
        if (before == after) return null
        documentRulers = if (after == null) documentRulers - layerId else documentRulers + (layerId to after)
        if (layerId == activeLayerId) rulerTool.rulers = after?.let { RulerCrop.project(it, rulerPageCrop) }
        onSaveLayerRulers(layerId, after)
        invalidate()
        return before to after
    }

    /** Changes a layer's rulers (whole-page fractions) as one undoable step. */
    internal fun editLayerRulers(layerId: String, change: (app.inkloom.document.LayerRulers?) -> app.inkloom.document.LayerRulers?): Boolean {
        val (before, after) = changeLayerRulers(layerId, change) ?: return false
        recordExternalEdit(undo = { changeLayerRulers(layerId) { before } }, redo = { changeLayerRulers(layerId) { after } }, step = HistoryStep.RULER)
        return true
    }

    /** Several layers' rulers changed together (a new snapping ruler turns the others' snap off), as one undo step. */
    private fun editLayersRulers(changed: Map<String, app.inkloom.document.LayerRulers>): Boolean {
        val applied = changed.mapNotNull { (layerId, rulers) -> changeLayerRulers(layerId) { rulers }?.let { (before, after) -> Triple(layerId, before, after) } }
        if (applied.isEmpty()) return false
        recordExternalEdit(undo = { applied.asReversed().forEach { (id, before, _) -> changeLayerRulers(id) { before } } },
            redo = { applied.forEach { (id, _, after) -> changeLayerRulers(id) { after } } }, step = HistoryStep.RULER)
        return true
    }

    /** The app-wide rulers of earlier versions have been moved onto a layer ([moveAppWideRulers]). */
    internal var appWideRulersMoved = false

    /**
     * The guide dragged out of the ruler bar: a [vertical] (from the left bar) or horizontal guide
     * at [position], a fraction of the visible page, on the editing layer like the Guide tool's.
     */
    internal fun addGuide(vertical: Boolean, position: Float): Boolean {
        if (!position.isFinite() || position !in 0f..1f) return false
        val guide = app.inkloom.document.RulerShape.Guide(vertical = vertical, position = position)
        val whole = RulerCrop.unproject(app.inkloom.document.LayerRulers(shapes = listOf(guide)), rulerPageCrop).shapes.firstOrNull() ?: return false
        return editLayerRulers(activeLayerId) { (it ?: app.inkloom.document.LayerRulers()).let { rulers -> rulers.copy(shapes = rulers.shapes + whole, visible = true) } }
    }

    /** Adds a special ruler of [mode] to the active layer; it becomes the one that snaps. */
    internal fun addSpecialRuler(mode: SpecialRulerMode): Boolean {
        val ruler = app.inkloom.document.SpecialRuler.create(mode)
        val own = (documentRulers[activeLayerId] ?: app.inkloom.document.LayerRulers()).let { it.copy(specials = it.specials + ruler, visible = true) }
        val changed = app.inkloom.document.SpecialRulerSnap.only(documentRulers + (activeLayerId to own), ruler.id).filter { (id, next) -> documentRulers[id] != next }
        editLayersRulers(changed)
        return changed.isNotEmpty()
    }

    /** A special ruler's Snap switch: turning it on turns every other special ruler's off. */
    internal fun setSpecialRulerSnap(id: String, on: Boolean) {
        val next = if (on) app.inkloom.document.SpecialRulerSnap.only(documentRulers, id)
            else documentRulers.mapValues { (_, r) -> r.copy(specials = r.specials.map { if (it.id == id) it.copy(snap = false) else it }) }
        editLayersRulers(next.filter { (layerId, rulers) -> documentRulers[layerId] != rulers })
    }

    /** Toggle special ruler snapping: the snap moves on to the next special ruler shown. */
    internal fun toggleSpecialRulerSnap(): Boolean {
        val changed = app.inkloom.document.SpecialRulerSnap.next(specialRulers.rulers, documentRulers)
        editLayersRulers(changed)
        return changed.isNotEmpty()
    }

    /** Selection from ruler: the closed rulers of [layerId] become the selection, as one undo step. */
    internal fun selectFromRulers(layerId: String): Boolean {
        val state = documentSelectionState ?: return false
        val rulers = documentRulers[layerId]?.let { RulerCrop.project(it, rulerPageCrop) } ?: return false
        val w = state.logicalWidth; val h = state.logicalHeight
        val masks = rulers.shapes.mapNotNull { shape ->
            app.inkloom.document.RulerGeometry.closedOutline(shape, w.toFloat(), h.toFloat())?.let { outline ->
                app.inkloom.engine.v5.selection.SelectionMaskRasterizer.rasterize(
                    app.inkloom.engine.v5.selection.CanonicalLassoContour(outline.map { (x, y) -> app.inkloom.engine.v5.coordinates.DocumentPoint(x * w, y * h) }, closed = true),
                    w.toFloat(), h.toFloat(), w, h)
            }
        }
        if (masks.isEmpty()) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "此图层没有闭合的尺规，无法创建选区" else "This layer has no closed ruler to make a selection from.")
            return false
        }
        finishSelectionTransform(apply = true)
        val beforeAlpha = state.snapshot()
        val combined = masks.drop(1).fold(SparseAlphaMask.fromSnapshot(masks.first())) { mask, next ->
            mask?.composed(SparseAlphaMask.fromSnapshot(next), AlphaMaskOperation.ADD) ?: SparseAlphaMask.fromSnapshot(next)
        }
        replaceSelectionAlphaMask(combined, resetFeather = true)
        recordSelectionHistory(state, beforeAlpha)
        invalidate()
        return hasSelection()
    }

    /**
     * Draw along ruler: the rulers covering the active layer are drawn on it in the drawing
     * colour, [widthPixels] wide (page pixels). Vector layers receive vector lines.
     */
    internal fun drawAlongRulers(widthPixels: Float, antiAlias: Boolean): Boolean {
        if (selectionLayerTransferPending || hasActivePaintContact()) return false
        val shapes = applicableRulers.map { it.shape }
        if (shapes.isEmpty()) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "当前图层没有可用的尺规" else "No ruler applies to the current layer.")
            return false
        }
        val vector = vectorContent() != null
        if (layerContentRejection(allowVector = true)?.let(::reportLayerEditRejection) == true) return false
        val surface = rasterTileSurfaceFor(activeLayerId)?.takeIf { it.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888 } ?: return false
        awaitRasterIdle()
        val frame = app.inkloom.document.VectorFrame(surface.logicalWidth, surface.logicalHeight,
            surface.logicalWidth / pageModelWidth.coerceAtLeast(1f), rulerPageCrop)
        val w = surface.logicalWidth.toFloat(); val h = surface.logicalHeight.toFloat()
        val strokes = shapes.map { shape ->
            val line = if (shape is app.inkloom.document.RulerShape.Straight) floatArrayOf(shape.x1 * w, shape.y1 * h, shape.x2 * w, shape.y2 * h)
                else app.inkloom.document.RulerGeometry.polyline(shape, w, h)
            app.inkloom.document.VectorStroke(points = (0 until line.size / 2).flatMap { i -> listOf(frame.pageX(line[i * 2]), frame.pageY(line[i * 2 + 1]), 1f) },
                colorArgb = inkColor, diameter = (widthPixels / frame.pixelsPerUnit).coerceAtLeast(.01f), opacity = inkOpacity.coerceIn(0f, 1f))
        }
        if (vector) return editVectorLayer { content, _ -> content.copy(strokes = content.strokes + strokes) }
        val (record, bounds) = app.inkloom.engine.v5.tools.VectorLayerRenderer.drawOnto(surface, strokes, frame, antiAlias) ?: return false
        recordRasterToolTransaction(activeLayerId, surface, record, Rect(bounds.left, bounds.top, bounds.right, bounds.bottom), step = HistoryStep.STROKE)
        return true
    }

    /** One shape-tool contact event in Direct draw: previews and the finished figure are strokes of the current brush. */
    /** Shift on the figure tool: a square or circle, or a line at 45° steps (Modifier Key Settings). */
    private fun figureConstrained(event: MotionEvent): Boolean =
        CanvasModifierMap.action(ToolFamily.FIGURE, modifiers(event).copy(space = false)) == ModifierAction.CONSTRAIN_FIGURE

    private fun figureContact(action: Int, normalizedX: Float, normalizedY: Float, timeMillis: Long, constrain: Boolean = false) {
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return
        val snapped = snapCanvasPoint(normalizedX, normalizedY)
        // With Enable snapping, a figure follows rulers, special rulers and the perspective ruler as a pen stroke does.
        val snapping = followsRulers(EditorTool.SHAPE)
        if (action == MotionEvent.ACTION_DOWN) { forgetStrokeSnaps(); v5GestureStartNormalized = if (snapping) snapped.x to snapped.y else null }
        val point = if (snapping && v5GestureStartNormalized != null) v5ConstrainedNormalizedPoint(snapped.x, snapped.y).let { ShapePoint(it.first, it.second) }
            else ShapePoint(snapped.x, snapped.y)
        val x = point.x * surface.logicalWidth; val y = point.y * surface.logicalHeight
        val tapRadius = RulerToolController.TAP_DP * resources.displayMetrics.density / rulerScale() * surface.logicalWidth / width.coerceAtLeast(1)
        val step = when (action) {
            MotionEvent.ACTION_DOWN -> { figureTool.down(x, y, tapRadius * 2f); invalidate(); return }
            MotionEvent.ACTION_MOVE -> figureTool.move(x, y, constrain)
            MotionEvent.ACTION_UP -> figureTool.up(x, y, timeMillis, tapRadius, constrain)
            else -> { figureTool.cancelContact(); FigureToolController.Step.Idle }
        }
        when (step) {
            is FigureToolController.Step.Preview -> {
                figureFillPreview = step.outline.takeIf { figureTool.paintsFill }
                if (figureTool.paintsLine) paintFigure(surface, step.outline, commit = false) else dropFigureStroke()
            }
            is FigureToolController.Step.Commit -> commitFigure(surface, step.outline, step)
            FigureToolController.Step.Idle -> { figureFillPreview = null; dropFigureStroke() }
        }
        invalidate()
    }

    /** Enter ends a polyline, spline or Bezier curve as it stands. */
    private fun finishFigureDraft(): Boolean {
        if (tool != EditorTool.SHAPE || shapeFigure == null) return false
        val step = figureTool.finishDraft() ?: return false
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return true
        if (step is FigureToolController.Step.Commit) commitFigure(surface, step.outline, step)
        invalidate()
        return true
    }

    /** Line/Fill: the inside in the main colour, then the outline with the brush over it, as one undo step. */
    private fun commitFigure(surface: PixelTileSurface, outline: FloatArray, placed: FigureToolController.Step.Commit? = null) {
        figureFillPreview = null
        if (!figureTool.paintsFill) return paintFigure(surface, outline, commit = true, placed = placed)
        // The preview line goes first, so the fill lands on the layer as it was; the line is painted again over it.
        dropFigureStroke()
        awaitRasterIdle()
        val fill = figureFill(surface, outline)
        if (figureTool.paintsLine) return paintFigure(surface, outline, commit = true, underneath = fill)
        fill?.let { recordRasterToolTransaction(it.layerId, surface, it.record, Rect(it.bounds.left, it.bounds.top, it.bounds.right, it.bounds.bottom),
            it.snapshot, HistoryStep.FILL) }
    }

    /** Fills the closed [outline] with the main colour on the editing layer, within the selection; null when nothing changed. */
    private fun figureFill(surface: PixelTileSurface, outline: FloatArray): RasterLayerEdit? {
        val fillColor = figureTool.options.fillColorOf(inkColor, secondaryInkColor)
        if (vectorContent() != null || app.inkloom.color.TransparentInk.isTransparent(fillColor)) return null
        if (layerContentRejection()?.let(::reportLayerEditRejection) == true) return null
        val selection = selectionMaskForRasterTools()?.takeUnless { it.isEmpty }
        val mask = app.inkloom.engine.v5.surface.MaskTileSurface(surface.logicalWidth, surface.logicalHeight)
        var filled = false
        // The symmetrical ruler fills each copy of the outline, as it draws each copy of the line.
        mask.beginWrite("figure fill").use { write ->
            symmetryCopies(surface.logicalWidth.toFloat(), surface.logicalHeight.toFloat()).forEach { copy ->
                val copied = if (copy == PaintSampleTransform.Identity) outline else copy.map(outline)
                val (bounds, coverage) = app.inkloom.document.FigureGeometry.fillCoverage(copied, surface.logicalWidth, surface.logicalHeight) ?: return@forEach
                val rect = PixelRect(bounds[0], bounds[1], bounds[2], bounds[3])
                selection?.let { selected ->
                    for (index in coverage.indices) {
                        val alpha = coverage[index].toInt() and 0xff
                        if (alpha == 0) continue
                        val x = rect.left + index % rect.width; val y = rect.top + index / rect.width
                        val kept = selected.alphaAt(((x + .5f) * selected.logicalWidth / surface.logicalWidth).toInt(),
                            ((y + .5f) * selected.logicalHeight / surface.logicalHeight).toInt())
                        coverage[index] = (alpha * kept / 255).toByte()
                    }
                }
                write.composeAlpha(rect, coverage, mode = app.inkloom.engine.v5.surface.MaskComposeMode.ADD)
                filled = true
            }
            write.commit().close()
        }
        if (!filled) return null
        val edit = app.inkloom.engine.v5.surface.RasterSelectionContent.fill(surface, wholePixelMask(mask.snapshot(), surface), fillColor, inkOpacity,
            preserveAlpha = activeLayerId in alphaLockedLayers) ?: return null
        if (edit.record.changedTileCount == 0) { edit.record.close(); return null }
        return RasterLayerEdit(activeLayerId, surface, edit.record, edit.dirtyBounds, surface.snapshot())
    }

    /** Replaces the figure's stroke with [outline]; committing publishes it as one undoable stroke. */
    private fun paintFigure(surface: PixelTileSurface, outline: FloatArray, commit: Boolean, tool: EditorTool = EditorTool.PEN,
                            underneath: RasterLayerEdit? = null, placed: FigureToolController.Step.Commit? = null) {
        // A fill already on the layer is kept as its own step when no line can be drawn over it.
        fun keepFillAlone() = underneath?.let { recordRasterToolTransaction(it.layerId, it.surface, it.record,
            Rect(it.bounds.left, it.bounds.top, it.bounds.right, it.bounds.bottom), it.snapshot, HistoryStep.FILL) }
        val samples = app.inkloom.engine.v5.runtime.FigureSamples.along(outline, SystemClock.uptimeMillis() * 1_000_000L)
        if (samples.isEmpty()) { keepFillAlone(); return }
        val layerId = activeLayerId
        val configuration = figurePaint?.takeIf { v5StrokeController.isActive } ?: beginFigureStroke(surface, samples.first(), tool)
            ?: run { keepFillAlone(); return }
        v5StrokeController.replaceActive(layerId, surface, configuration.paintOp, configuration.maximumRadius, configuration.runtimeId, samples,
            configuration.composite)
        if (!commit) return
        figurePaint = null
        // On a line layer, a placed curve or polyline keeps its points as the line's control points.
        val anchors = placed?.anchors
        if (anchors != null) configuration.vector?.figure = FigureAnchors(outline, anchors, placed.cornered)
        val strokeId = java.util.UUID.randomUUID().toString()
        val accepted = v5StrokeController.finish(null) { published ->
            completeStroke { acceptV5PublishedGesture(layerId, surface, published, strokeId, tool == EditorTool.ERASER, null, configuration.vector,
                underneath = underneath) }
        }
        if (accepted) pendingPaintPublicationsForMerge++ else keepFillAlone()
    }

    /** Starts a figure stroke with the current brush (the pixel pencil on pixel pages); null when it cannot paint here. */
    private fun beginFigureStroke(surface: PixelTileSurface, first: RawDocumentSample, tool: EditorTool = EditorTool.PEN): V5PaintConfiguration? {
        // The eraser paints with its own preset, whatever the pen's brush can or cannot do.
        val unsupported = if (tool == EditorTool.ERASER) null
            else compiledBrushProgramV5?.let(BrushExecutionCapabilityResolver::resolve) as? BrushExecutionCapabilityResolution.Unsupported
        val lineColor = if (tool == EditorTool.ERASER) null else figureTool.options.lineColorOf(inkColor, secondaryInkColor).takeIf { it != inkColor }
        val configuration = if (unsupported == null) v5PaintConfiguration(tool, colorOverride = lineColor) else null
        if (configuration == null) {
            figureTool.reset()
            if (tool == EditorTool.ERASER) lockedEraserMessage()?.let { onPaintCapabilityRejected(it); return null }
            onPaintCapabilityRejected("UNSUPPORTED_WITH_EXPLICIT_REASON: " + (unsupported?.reasons?.joinToString(",") { it.name }
                ?: if (compiledBrushProgramV5 == null) "COMPILED_BRUSH_PROGRAM_REQUIRED (Paint Engine V5)" else "RUNTIME_RESOURCE_OR_LAYER_CONFIGURATION"))
            return null
        }
        if (!v5StrokeController.begin(activeLayerId, surface, configuration.paintOp, configuration.maximumRadius, configuration.runtimeId, first,
                composite = configuration.composite)) return null
        figurePaint = configuration
        return configuration
    }

    /** Takes a figure preview off the page. */
    private fun dropFigureStroke() {
        if (figurePaint == null) return
        figurePaint = null
        v5StrokeController.cancel()
    }

    internal val frameTool = FrameToolController(resources.displayMetrics.density).apply {
        onChanged = { invalidate() }
        onRequest = { folderId, request -> onFrameEdit(folderId, request) }
        onRejected = {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请先选择漫画分格文件夹或其中的图层" else "Select a frame border folder or a layer inside it first.")
        }
    }
    /** The Comic tool's effect line sub tools; while one is chosen it takes the Comic tool's input. */
    internal val effectLineTool = EffectLineToolController(resources.displayMetrics.density).apply { onChanged = { invalidate() } }
    /** The Comic tool's balloon sub tools; while one is chosen it takes the Comic tool's input. */
    internal val balloonTool = BalloonToolController(resources.displayMetrics.density).apply {
        onChanged = { invalidate() }
        onRejected = {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请从对白框内部拖出尾巴" else "Drag a tail out from inside a balloon.")
        }
    }
    /** The host turns frame tool gestures into undoable page edits. */
    var onFrameEdit: (String, FrameEditRequest) -> Unit = { _, _ -> }

    private fun rulerScale() = viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)

    /** Rulers can be placed on any unlocked layer except the paper. */
    private fun rejectRulerEdit(): Boolean {
        val layer = boundDocumentLayers?.firstOrNull { it.id == activeLayerId }
        val chinese = feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE
        val reason = when {
            layer == null -> if (chinese) "请选择图层" else "Select a layer first."
            layer.role == app.inkloom.document.LayerRole.BACKGROUND -> if (chinese) "纸张不能放置尺规，请选择图层" else "Select a layer instead of the paper."
            app.inkloom.document.LayerHierarchy.effectiveLocked(boundDocumentLayers.orEmpty(), layer) -> if (chinese) "请先解锁此图层或所属文件夹" else "Unlock this layer or its parent folder first."
            else -> return false
        }
        onPaintCapabilityRejected(reason)
        return true
    }

    /** Commands from the ruler tool's properties: finish or cancel a curve, delete the selected ruler. */
    internal fun rulerCommand(command: RulerCommand): Boolean = when (command) {
        RulerCommand.FINISH -> rulerTool.finishDraft(width.toFloat(), height.toFloat())
        RulerCommand.CANCEL -> { rulerTool.cancelDraft(); true }
        RulerCommand.DELETE -> rulerTool.deleteSelected()
    }

    private var documentVectorLayers: Map<String, app.inkloom.document.VectorLayerContent> = emptyMap()
    /** Vector layers in the current selection transform: their lines and the lines being moved. */
    private val vectorTransformSources = mutableMapOf<String, Pair<app.inkloom.document.VectorLayerContent, Set<String>>>()
    private class VectorTransformEdit(val before: app.inkloom.document.VectorLayerContent, val after: app.inkloom.document.VectorLayerContent,
                                      val fixup: app.inkloom.engine.v5.surface.PixelTileTransactionRecord?, val region: PixelRect)
    /** TF-32: align text by its drawn pixels (or its frame), and vector layers by their paths (or their pixels). */
    var alignToTextPixels = true
    var alignToVectorPaths = true
    /** Lines committed here whose save has not reached the document yet. */
    private val vectorExpected = mutableMapOf<String, app.inkloom.document.VectorLayerContent>()
    internal var vectorPageCrop = app.inkloom.document.PageCrop()
        private set
    private var activeVectorGesture: VectorGesture? = null
    private var activeOtherLayers: app.inkloom.engine.v5.raster.LayerFanOutPaintOp? = null
    private var activeOtherVectorLayers: OtherVectorLayers? = null
    var vectorEraseMode = app.inkloom.document.VectorEraseMode.TOUCHED_AREA
    var vectorMagnet = app.inkloom.settings.VectorMagnetOptions()
    /** Fill and automatic selection see vector layers as their centre lines (Vector center line). */
    var fillVectorCenterLines = false
    internal val objectArea = ObjectAreaDrag(); internal val vectorLinePicker = VectorLinePicker().also { p -> p.onLayerArea = { r, a -> objectArea.onArea?.invoke(r, a) } }

    /** Vector layers' lines as the document holds them, with the page crop this view shows. */
    fun setVectorLayers(layers: Map<String, app.inkloom.document.VectorLayerContent>, crop: app.inkloom.document.PageCrop) {
        documentVectorLayers = layers
        vectorPageCrop = crop
        vectorExpected.entries.removeAll { (layerId, expected) -> layers[layerId] == expected || layerId !in layers }
    }

    internal fun vectorContent(layerId: String = activeLayerId): app.inkloom.document.VectorLayerContent? =
        vectorExpected[layerId] ?: documentVectorLayers[layerId]

    private fun vectorFrame(surface: PixelTileSurface) = app.inkloom.document.VectorFrame(surface.logicalWidth, surface.logicalHeight,
        surface.logicalWidth / pageModelWidth.coerceAtLeast(1f), vectorPageCrop)

    /**
     * Vector layers draw with the current brush as the line will re-render (or the round pen when
     * the brush cannot be kept), so their pixels can be rebuilt from their lines; selections and
     * alpha lock do not clip vector lines.
     */
    private fun vectorPaintConfiguration(surface: PixelTileSurface, tool: EditorTool, diameterPixels: Float,
                                         transforms: List<PaintSampleTransform>, color: Int = inkColor): V5PaintConfiguration {
        val frame = vectorFrame(surface)
        val program = compiledBrushProgramV5
        val drawn = if (tool == EditorTool.ERASER) null else app.inkloom.engine.v5.tools.VectorBrushPainter.pen(program, color, inkOpacity,
            secondaryInkColor, diameterPixels / frame.pixelsPerUnit)
        val brush = drawn?.let { vectorBrushes.paint(surface, it, frame, transforms) }
        val pen = if (brush == null) drawn?.copy(brush = null) else drawn
        val definition = pen?.let { app.inkloom.engine.v5.tools.VectorLayerRenderer.definition(it, frame.pixelsPerUnit) }
            ?: DryInkDefinition(diameterPixels = diameterPixels, colorArgb = Color.TRANSPARENT, minimumPressureScale = 1f, blend = DryBlend.DESTINATION_OUT)
        val recorder = app.inkloom.engine.v5.raster.RecordingPaintOp(brush?.paintOp ?: DryInkPaintOp(surface, definition, null, transforms))
        return V5PaintConfiguration(recorder, brush?.maximumRadius ?: (definition.diameterPixels * .5f + 2f),
            if (pen == null) "vector-eraser" else brush?.let { "vector-brush:${it.backend}" } ?: "vector-pen",
            program?.strokeShaping?.smoothing?.coerceIn(0f, 1f) ?: 0f,
            vector = VectorGesture(activeLayerId, recorder, pen, definition.diameterPixels * .5f, transforms, frame,
                subToolMagnet(program).let { magnet -> if (pen != null && magnet.enabled) screenSlop(app.inkloom.document.VectorMagnet.reachDp(magnet.strength), surface) else 0f },
                vectorMagnet.wholeLine, vectorFingerTaperLength(program)))
    }

    /**
     * The finger taper a vector line keeps in its points, in page units: as the raster stroke shows it,
     * for a finger or mouse with the preference on, unless the brush has its own Starting and ending.
     */
    private fun vectorFingerTaperLength(program: app.inkloom.brushpresetv5.CompiledBrushProgramV5?): Float {
        if (!isAttachedToWindow || activeInputWasStylus || !ActiveCanvasPreferences.value.tool.fingerPressureTaper) return 0f
        if (program?.let { app.inkloom.engine.v5.stroke.StrokeShapingProgram.from(it)?.hasTaper } == true) return 0f
        return app.inkloom.engine.v5.stroke.StrokeShapingProgram.FINGER_TAPER_REFERENCE_PIXELS * pageModelWidth / brushUnits
    }

    /** The eraser brush's own vector erase mode, as the Vector eraser sub tool, or the app-wide one. */
    private fun brushVectorEraseMode(): app.inkloom.document.VectorEraseMode = when (compiledBrushProgramV5?.preset?.erase?.vector) {
        app.inkloom.brushpresetv5.VectorEraseKind.TOUCHED_AREA -> app.inkloom.document.VectorEraseMode.TOUCHED_AREA
        app.inkloom.brushpresetv5.VectorEraseKind.UP_TO_INTERSECTION -> app.inkloom.document.VectorEraseMode.UP_TO_INTERSECTION
        app.inkloom.brushpresetv5.VectorEraseKind.WHOLE_LINE -> app.inkloom.document.VectorEraseMode.WHOLE_LINE
        null -> vectorEraseMode
    }

    /** [dp] on screen in a surface's pixels at the current zoom. */
    private fun screenSlop(dp: Float, surface: PixelTileSurface) = dp * resources.displayMetrics.density /
        viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE) * surface.logicalWidth / width.coerceAtLeast(1)

    /** Adds the drawn line, or applies the vector eraser, as one undoable step with its pixels. */
    private fun recordVectorStroke(layerId: String, surface: PixelTileSurface, record: app.inkloom.engine.v5.surface.PixelTileTransactionRecord,
                                   dirty: Rect, gesture: VectorGesture) {
        val before = vectorContent(layerId) ?: app.inkloom.document.VectorLayerContent()
        val frame = gesture.frame
        val samples = gesture.recorder.samples()
        var region = PixelRect(dirty.left, dirty.top, dirty.right, dirty.bottom)
        var magnetized = false
        // A kept brush takes the stroke's transaction as its seed, so the line re-renders as drawn.
        val brush = gesture.pen?.brush?.copy(seed = gesture.recorder.transactionId.coerceAtLeast(1L))
        val after = if (gesture.pen != null) {
            val drawn = gesture.transforms.map { transform ->
                gesture.pen.copy(id = java.util.UUID.randomUUID().toString(), points = app.inkloom.document.VectorFingerTaper.apply(samples.flatMap { sample ->
                    transform.apply(sample).let { listOf(frame.pageX(it.point.x), frame.pageY(it.point.y), it.pressure) }
                }, gesture.fingerTaperLength), brush = brush).let { line ->
                    gesture.figure?.let { app.inkloom.document.VectorLineTools.withAnchors(line, it.outline, it.anchors, it.cornered) } ?: line
                }
            }
            if (brush != null) drawn.forEach { line -> app.inkloom.engine.v5.tools.VectorLayerRenderer.paintBounds(line, frame, vectorBrushes)?.let { region = region.union(it) } }
            // The vector magnet pulls the new lines' ends onto the lines already there.
            val snapped = drawn.map { app.inkloom.document.VectorMagnet.snap(it, before, frame, gesture.magnetReach, gesture.magnetWholeLine) }
            snapped.filterIndexed { index, stroke -> stroke !== drawn[index] }.forEach { moved ->
                magnetized = true
                app.inkloom.engine.v5.tools.VectorLayerRenderer.paintBounds(moved, frame, vectorBrushes)?.let { region = region.union(it) }
            }
            before.copy(strokes = before.strokes + snapped)
        } else gesture.transforms.fold(before) { content, transform ->
            app.inkloom.document.VectorGeometry.erase(content, samples.flatMap { sample -> transform.apply(sample).point.let { listOf(it.x, it.y) } },
                gesture.eraserRadius, brushVectorEraseMode(), frame, vectorEraseCutters(layerId))
        }
        val kept = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<app.inkloom.document.VectorStroke, Boolean>()).apply { addAll(after.strokes) }
        before.strokes.filterNot(kept::contains).forEach { changed ->
            app.inkloom.engine.v5.tools.VectorLayerRenderer.paintBounds(changed, frame, vectorBrushes)?.let { region = region.union(it) }
        }
        // Symmetric copies, brushes and erasing are re-rendered so the pixels are exactly the lines.
        val fixup = if (gesture.pen == null || gesture.transforms.size > 1 || magnetized || brush != null || gesture.fingerTaperLength > 0f)
            app.inkloom.engine.v5.tools.VectorLayerRenderer.rerender(surface, after, frame, region, vectorBrushes) else null
        val bounds = Rect(region.left, region.top, region.right, region.bottom)
        fun publish(content: app.inkloom.document.VectorLayerContent) {
            vectorExpected[layerId] = content
            commitRasterLayerPatch(surface.snapshot(), bounds, layerId, content)
            invalidateV5Damage(surface, region)
        }
        publish(after)
        recordExternalEdit(
            undo = {
                fixup?.let { surface.apply(it, PixelTileSurface.HistoryDirection.UNDO) }
                surface.apply(record, PixelTileSurface.HistoryDirection.UNDO)
                publish(before)
            },
            redo = {
                surface.apply(record, PixelTileSurface.HistoryDirection.REDO)
                fixup?.let { surface.apply(it, PixelTileSurface.HistoryDirection.REDO) }
                publish(after)
            },
            dispose = { record.close(); fixup?.close() }, step = HistoryStep.STROKE,
        )
    }

    private fun selectedAt(mask: MaskTileSurfaceSnapshot, frame: app.inkloom.document.VectorFrame, x: Float, y: Float): Boolean =
        mask.alphaAt((x * mask.logicalWidth / frame.width).toInt().coerceIn(0, mask.logicalWidth - 1),
            (y * mask.logicalHeight / frame.height).toInt().coerceIn(0, mask.logicalHeight - 1)) >= 128

    /** On a vector layer, deleting cuts the lines where they are [selected] (or unselected). */
    private fun eraseVectorsBySelection(selected: Boolean): Boolean {
        if (layerContentRejection(allowVector = true)?.let(::reportLayerEditRejection) == true) return false
        finishSelectionTransform(apply = true)
        val mask = selectionMaskForRasterTools()?.takeUnless { it.isEmpty } ?: return false
        return editVectorLayer { content, frame ->
            app.inkloom.document.VectorGeometry.eraseWhere(content, frame) { x, y -> selectedAt(mask, frame, x, y) == selected }
        }
    }

    /**
     * The vector selection on the active vector layer: lines crossing the selection, or only
     * lines inside it. Null when the layer is not a vector layer; empty without a selection.
     */
    internal fun selectedVectorIds(containedOnly: Boolean): Set<String>? {
        val content = vectorContent() ?: return null
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return null
        val mask = selectionMaskForRasterTools()?.takeUnless { it.isEmpty } ?: return emptySet()
        val frame = vectorFrame(surface)
        return app.inkloom.document.VectorGeometry.select(content, frame, containedOnly) { x, y -> selectedAt(mask, frame, x, y) }
    }

    /**
     * Replaces the active vector layer's lines, re-rendering the pixels where lines changed, as one
     * undoable step. Returns false when the layer is not a vector layer or nothing changed.
     */
    internal fun editVectorLayer(
        layerId: String = activeLayerId,
        edit: (app.inkloom.document.VectorLayerContent, app.inkloom.document.VectorFrame) -> app.inkloom.document.VectorLayerContent,
    ): Boolean {
        if (selectionLayerTransferPending || hasActivePaintContact()) return false
        awaitRasterIdle()
        val change = vectorLayerChange(layerId, edit) ?: return false
        recordExternalEdit(undo = change.undo, redo = change.redo, dispose = change.dispose, step = HistoryStep.VECTOR)
        return true
    }

    /** A vector layer's lines changed and shown; the caller records [undo] and [redo] as or within one step. */
    private class VectorLayerChange(val undo: () -> Unit, val redo: () -> Unit, val dispose: () -> Unit)

    private fun vectorLayerChange(
        layerId: String,
        edit: (app.inkloom.document.VectorLayerContent, app.inkloom.document.VectorFrame) -> app.inkloom.document.VectorLayerContent,
    ): VectorLayerChange? {
        if (layerContentRejection(layerId, allowVector = true) != null) return null
        val before = vectorContent(layerId) ?: return null
        val surface = rasterTileSurfaceFor(layerId)?.takeIf { it.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888 } ?: return null
        val frame = vectorFrame(surface)
        val after = edit(before, frame)
        if (after == before) return null
        fun identities(strokes: List<app.inkloom.document.VectorStroke>) =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap<app.inkloom.document.VectorStroke, Boolean>()).apply { addAll(strokes) }
        val old = identities(before.strokes); val new = identities(after.strokes)
        var region: PixelRect? = null
        (before.strokes.filterNot(new::contains) + after.strokes.filterNot(old::contains)).forEach { changed ->
            app.inkloom.engine.v5.tools.VectorLayerRenderer.paintBounds(changed, frame, vectorBrushes)?.let { r -> region = region?.union(r) ?: r }
        }
        val changedRegion = region
        val record = changedRegion?.let { app.inkloom.engine.v5.tools.VectorLayerRenderer.rerender(surface, after, frame, it, vectorBrushes) }
        val bounds = changedRegion?.let { Rect(it.left, it.top, it.right, it.bottom) } ?: Rect(0, 0, 1, 1)
        fun publish(content: app.inkloom.document.VectorLayerContent) {
            vectorExpected[layerId] = content
            commitRasterLayerPatch(surface.snapshot(), bounds, layerId, content)
            changedRegion?.let { invalidateV5Damage(surface, it) }
        }
        publish(after)
        return VectorLayerChange(
            undo = { record?.let { surface.apply(it, PixelTileSurface.HistoryDirection.UNDO) }; publish(before) },
            redo = { record?.let { surface.apply(it, PixelTileSurface.HistoryDirection.REDO) }; publish(after) },
            dispose = { record?.close() },
        )
    }

    private var vectorCorrection: VectorCorrectionContact? = null
    /** Remove dust's dragged area while the pen is down: x0, y0, x1, y1 as page fractions. */
    private var dustArea: FloatArray? = null
    private val dustAreaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(64, 120, 220) }
    /** Remove dust on [layerId] inside a page-fraction rectangle (left, top, right, bottom). */
    internal var onRemoveDust: (layerId: String, area: DustArea) -> Unit = { _, _ -> }
    /** A lasso or pen dust area being drawn, page fractions x, y…; null for a dragged figure. */
    private var dustOutline: MutableList<Float>? = null
    private val dustPen = PenStrokeInput(app.inkloom.settings.StrokeInputTool.DUST_PEN)

    private fun dustPenRadius() = gestureBrushSize.coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) / brushUnits * .5f

    private fun beginDustOutline(x: Float, y: Float) {
        dustOutline = when (vectorEditOptions.dustArea) {
            app.inkloom.settings.DustAreaKind.FIGURE -> null
            app.inkloom.settings.DustAreaKind.LASSO -> mutableListOf(x, y)
            app.inkloom.settings.DustAreaKind.PEN -> {
                dustPen.begin(width * viewportScale, viewportScale)
                dustPen.steady(x, y).let { (sx, sy) -> mutableListOf(sx, sy) }
            }
        }
    }

    private fun addDustOutline(x: Float, y: Float) {
        val outline = dustOutline ?: return
        val (px, py) = if (vectorEditOptions.dustArea == app.inkloom.settings.DustAreaKind.PEN) dustPen.steady(x, y) else x to y
        outline += px; outline += py
    }

    private fun drawDustOutline(canvas: Canvas, outline: List<Float>) {
        if (outline.size < 4) return
        val path = Path()
        for (i in 0 until outline.size / 2) { val x = outline[i * 2] * width; val y = outline[i * 2 + 1] * height; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
        val pen = vectorEditOptions.dustArea == app.inkloom.settings.DustAreaKind.PEN
        dustAreaPaint.strokeWidth = if (pen) dustPenRadius() * 2f * width else 1.5f * resources.displayMetrics.density / viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
        dustAreaPaint.alpha = if (pen) 90 else 255
        if (!pen) path.close()
        canvas.drawPath(path, dustAreaPaint)
        dustAreaPaint.alpha = 255
    }

    /** Select dust: the dust (or gaps) in a page-fraction area of [layerId] becomes the selection, as one undo step. */
    private fun selectDust(layerId: String, dustArea: DustArea) {
        val area = dustArea.box
        val state = documentSelectionState ?: return
        val source = rasterTileSurfaceFor(layerId)?.snapshot() ?: return
        awaitRasterIdle()
        val left = (area.left * source.logicalWidth).toInt().coerceIn(0, source.logicalWidth)
        val top = (area.top * source.logicalHeight).toInt().coerceIn(0, source.logicalHeight)
        val right = kotlin.math.ceil(area.right * source.logicalWidth).toInt().coerceIn(left, source.logicalWidth)
        val bottom = kotlin.math.ceil(area.bottom * source.logicalHeight).toInt().coerceIn(top, source.logicalHeight)
        if (right <= left || bottom <= top) return
        val w = right - left; val h = bottom - top
        val rgba = app.inkloom.engine.v5.tools.RasterEffectFilter.region(source, left, top, w, h).rgba
        val gaps = vectorEditOptions.dustSelect == 2
        val within = dustArea.inside(left, top, w, h, source.logicalWidth, source.logicalHeight)
        val dust = app.inkloom.engine.v5.tools.RasterDustFilter.dustMask(rgba, w, h, vectorEditOptions.dustSize, ink = !gaps, others = if (vectorEditOptions.dustReferOthers) DustReferenceLayers.of(this, layerId)?.region(left, top, w, h) else null)
            .let { found -> BooleanArray(found.size) { found[it] && within[it] } }
        val mask = MaskTileSurface(state.logicalWidth, state.logicalHeight, MaskTileSurface.SELECTION_TILE_SIZE)
        val sx = state.logicalWidth.toFloat() / source.logicalWidth; val sy = state.logicalHeight.toFloat() / source.logicalHeight
        mask.beginWrite("select dust").use { write ->
            for (y in 0 until h) for (x in 0 until w) if (dust[y * w + x]) {
                val x0 = ((left + x) * sx).toInt(); val x1 = maxOf(x0 + 1, ((left + x + 1) * sx).toInt())
                val y0 = ((top + y) * sy).toInt(); val y1 = maxOf(y0 + 1, ((top + y + 1) * sy).toInt())
                for (my in y0 until minOf(y1, state.logicalHeight)) for (mx in x0 until minOf(x1, state.logicalWidth)) write.setAlpha(mx, my, 255)
            }
            write.commit().close()
        }
        // Select dust's result: a new selection, or added to / taken from the current one.
        loadSavedSelection(mask.snapshot(), when (vectorEditOptions.dustSelectCreate) {
            app.inkloom.settings.DustSelectCreate.NEW -> app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE
            app.inkloom.settings.DustSelectCreate.ADD -> app.inkloom.engine.v5.surface.MaskComposeMode.ADD
            app.inkloom.settings.DustSelectCreate.REMOVE -> app.inkloom.engine.v5.surface.MaskComposeMode.SUBTRACT
        })
    }

    private fun finishDustArea(x: Float, y: Float) {
        val area = dustArea ?: return
        dustArea = null
        val outline = dustOutline?.also { dustOutline = null }
        val shape = if (outline != null) {
            if (vectorEditOptions.dustArea == app.inkloom.settings.DustAreaKind.PEN) dustPen.corrected(List(outline.size / 2) { outline[it * 2] to outline[it * 2 + 1] })
                .flatMap { listOf(it.first, it.second) }.let { DustArea.of(it, closed = false, penRadius = dustPenRadius(), pageAspect = width / height.coerceAtLeast(1).toFloat()) }
            else DustArea.of(outline, closed = true, penRadius = 0f, pageAspect = 1f)
        } else SelectionFigureInput.dustBox(area[0], area[1], x, y, pageModelWidth, pageModelHeight)
            .let { android.graphics.RectF(it[0], it[1], it[2], it[3]) }.takeIf { it.width() > 0f && it.height() > 0f }?.let { DustArea(it) }
        val apply = { area: DustArea -> if (correctLineMode == CorrectLineMode.SELECT_DUST) selectDust(activeLayerId, area) else onRemoveDust(activeLayerId, area) }
        if (shape != null && !(outline == null && marqueeTurn.hold(app.inkloom.settings.FigureInputTool.DUST, MarqueeTurn.corners(shape.box), pageModelWidth, pageModelHeight) { turned -> DustArea.of(turned.flatMap { listOf(it.x, it.y) }, closed = true, penRadius = 0f, pageAspect = 1f)?.let(apply) })) {
            apply(shape)
        }
        parent?.requestDisallowInterceptTouchEvent(false)
        invalidate()
    }

    /** Object tool: picks the vector line under a tap on the active vector layer (fractions of the page view). */
    private fun pickVectorLine(x: Float, y: Float, adding: Boolean) {
        val content = vectorContent()
        val surface = rasterTileSurfaceFor(activeLayerId)
        if (content == null || surface == null) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "对象工具用于矢量图层" else "Object picks lines on vector layers.")
            return
        }
        val frame = vectorFrame(surface)
        vectorLinePicker.pick(activeLayerId, content, frame, x * frame.width, y * frame.height, screenSlop(VECTOR_CORRECTION_SLOP_DP * .6f, surface), adding)
        invalidate()
    }

    /** A fraction of the page view as frame pixels of the active vector layer, or null when it is not one. */
    private fun vectorObjectPoint(x: Float, y: Float): Pair<Float, Float>? {
        val surface = rasterTileSurfaceFor(activeLayerId)?.takeIf { vectorContent() != null } ?: return null
        val frame = vectorFrame(surface)
        return x * frame.width to y * frame.height
    }

    /** Object tool contact on a vector layer: a tap picks, a drag moves points or lines or picks by area. False when not a vector layer. */
    private fun beginObjectContact(x: Float, y: Float, adding: Boolean): Boolean {
        val switched = objectSwitchLayer(x, y); val content = vectorContent()?.takeIf { ObjectLayerRules.objectTakes(activeLayerId) }
        val surface = rasterTileSurfaceFor(activeLayerId)
        if (content == null || surface == null) { if (!switched && objectArea.begin(this, x, y, adding)) return true; if (!switched && ObjectLayerRules.objectTakes(activeLayerId)) pickVectorLine(x, y, adding); return false }
        val frame = vectorFrame(surface)
        vectorLinePicker.begin(activeLayerId, content, frame, x * frame.width, y * frame.height, screenSlop(VECTOR_CORRECTION_SLOP_DP * .6f, surface), adding)
        return true
    }

    /** Ends the Object contact: a drag that moved lines or points is one undoable vector edit. */
    private fun finishObjectContact(x: Float, y: Float) {
        val content = vectorContent()
        val point = vectorObjectPoint(x, y)
        val surface = rasterTileSurfaceFor(activeLayerId)
        if (content == null || point == null || surface == null) { vectorLinePicker.cancelContact(); invalidate(); return }
        val edited = vectorLinePicker.end(content, vectorFrame(surface), point.first, point.second)
        if (edited != null) editVectorLayer { _, _ -> edited }
        parent?.requestDisallowInterceptTouchEvent(false)
        invalidate()
    }

    /** The lines the Object tool picked on the active layer. */
    internal fun pickedVectorLineIds(): Set<String> = vectorLinePicker.current(activeLayerId, vectorContent())

    /** The current pen as a vector line style, with the current brush when lines can keep it, as a new line would get it. */
    internal fun currentVectorPenStyle(): app.inkloom.document.VectorPenStyle =
        app.inkloom.engine.v5.tools.VectorBrushPainter.penStyle(
            compiledBrushProgramV5?.takeIf { it.output == BrushOutputV5.PAINT } ?: lastPaintBrushProgramV5, inkOpacity, secondaryInkColor)

    /** A vector line's page-unit width for a brush size, and back. */
    internal fun vectorDiameterForBrushSize(size: Float) = size * pageModelWidth.coerceAtLeast(1f) / brushUnits
    internal fun brushSizeForVectorDiameter(diameter: Float) = diameter * brushUnits / pageModelWidth.coerceAtLeast(1f)

    /** A raster layer's published pixels, to trace at most [maximumDimension] wide or high, with the vector frame they map to. */
    internal fun vectorTraceSource(layerId: String, maximumDimension: Int): VectorTraceSource? {
        val surface = rasterTileSurfaceFor(layerId)?.takeIf { vectorContent(layerId) == null } ?: return null
        awaitRasterIdle()
        val scale = minOf(1f, maximumDimension / maxOf(surface.logicalWidth, surface.logicalHeight).toFloat())
        val w = (surface.logicalWidth * scale).toInt().coerceAtLeast(1); val h = (surface.logicalHeight * scale).toInt().coerceAtLeast(1)
        return VectorTraceSource(surface.snapshot(), app.inkloom.document.VectorFrame(w, h, w / pageModelWidth.coerceAtLeast(1f), vectorPageCrop))
    }

    /** Shown, editable vector layers, top first, for Correct line's Work on all layers. */
    /** Erase up to intersection with Refer all layers: the lines of every other shown vector layer. */
    private fun vectorEraseCutters(layerId: String): List<app.inkloom.document.VectorStroke> {
        if (compiledBrushProgramV5?.preset?.erase?.referAllLayers != true) return emptyList()
        val layers = boundDocumentLayers.orEmpty()
        return layerOrder.distinct().filter { id -> id != layerId &&
            layers.firstOrNull { it.id == id }?.let { app.inkloom.document.LayerHierarchy.effectiveVisible(layers, it) } == true
        }.flatMap { vectorContent(it)?.strokes.orEmpty() }
    }

    private fun correctLineLayers(): List<String> = layerOrder.distinct().reversed().filter { id ->
        vectorContent(id) != null && layerContentRejection(id, allowVector = true) == null
    }

    /** Starts a Correct line contact on the active vector layer; false when it is not one. */
    private fun beginVectorCorrection(x: Float, y: Float, pressure: Float): Boolean {
        // Work on all layers: with a raster layer active, the topmost shown vector layer takes the contact.
        val layerId = activeLayerId.takeIf { vectorContent(it) != null }
            ?: correctLineLayers().firstOrNull()?.takeIf { vectorEditOptions.allLayers } ?: return false
        val content = vectorContent(layerId) ?: return false
        val surface = rasterTileSurfaceFor(layerId)?.takeIf { it.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888 } ?: return false
        val frame = vectorFrame(surface)
        val diameter = (gestureBrushSize.coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) / brushUnits * surface.logicalWidth)
            .coerceIn(.1f, app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)
        val reach = VECTOR_CORRECTION_SLOP_DP * resources.displayMetrics.density /
            viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE) * surface.logicalWidth / width.coerceAtLeast(1)
        val response = compiledBrushProgramV5?.pressure
        // Control point with Alt, Shift or Shift+Alt deletes, adds or switches a corner, as the modifier keys.
        val operation = when (contactModifierAction) {
            ModifierAction.DELETE_CONTROL_POINT -> app.inkloom.settings.ControlPointOperation.DELETE
            ModifierAction.ADD_CONTROL_POINT -> app.inkloom.settings.ControlPointOperation.ADD
            ModifierAction.SWITCH_CORNER -> app.inkloom.settings.ControlPointOperation.SWITCH_CORNER
            else -> vectorEditOptions.controlPoint
        }
        vectorCorrection = VectorCorrectionContact(layerId, correctLineMode, frame, content, diameter * .5f, reach,
            correctLineAmount, diameter, if (response?.widthEnabled == true) response.widthMinimum.coerceIn(0f, 1f) else 1f,
            vectorEditOptions.copy(controlPoint = operation),
            pen = if (correctLineMode != CorrectLineMode.REDRAW_LINE && correctLineMode != CorrectLineMode.REDRAW_WIDTH) null
                else PenStrokeInput(app.inkloom.settings.StrokeInputTool.REDRAW).also {
                    it.begin(width * viewportScale / frame.width.coerceAtLeast(1), viewportScale)
                }, penColorArgb = inkColor)
            .also { it.add(x, y, pressure) }
        invalidate()
        return true
    }

    private fun appendVectorCorrection(event: MotionEvent, pointer: Int) {
        val contact = vectorCorrection ?: return
        for (index in 0 until event.historySize) historicalCanvasPoint(event, pointer, index).let { point ->
            contact.add(point.first / width.coerceAtLeast(1), point.second / height.coerceAtLeast(1), event.getHistoricalPressure(pointer, index))
        }
        canvasPoint(event, pointer).let { point -> contact.add(point.first / width.coerceAtLeast(1), point.second / height.coerceAtLeast(1), event.getPressure(pointer)) }
        invalidate()
    }

    /** Commits the contact's correction as one undoable vector edit. */
    private fun finishVectorCorrection(x: Float, y: Float, pressure: Float) {
        val contact = vectorCorrection ?: return
        contact.add(x, y, pressure)
        contact.finishStroke()
        vectorCorrection = null
        if (!vectorEditOptions.allLayers) editVectorLayer(contact.layerId) { content, frame -> contact.applyTo(content, frame) }
        else if (!selectionLayerTransferPending && !hasActivePaintContact()) {
            awaitRasterIdle()
            val layers = listOf(contact.layerId) + correctLineLayers().filter { it != contact.layerId }
            // A mode that picks one line takes the first layer it changes; the others work on every layer.
            val changes = if (correctLineMode.picksOneLine) layers.asSequence().mapNotNull { id -> vectorLayerChange(id) { c, f -> contact.applyTo(c, f) } }.take(1).toList()
                else layers.mapNotNull { id -> vectorLayerChange(id) { c, f -> contact.applyTo(c, f) } }
            if (changes.isNotEmpty()) recordExternalEdit(undo = { changes.asReversed().forEach { it.undo() } }, redo = { changes.forEach { it.redo() } },
                dispose = { changes.forEach { it.dispose() } }, step = HistoryStep.VECTOR)
        }
        parent?.requestDisallowInterceptTouchEvent(false)
        invalidate()
    }

    /** Worker-only rendering for an isolated, unattached preview view. Shares the contact factory
     * and stroke coordinator; never guesses a mark from the preset's name or source thumbnail. */
    internal fun renderIsolatedBrushPreview(samples: List<RawDocumentSample>): Bitmap {
        renderIsolatedBrushStrokes(listOf(samples))
        return PixelTileBitmapAdapter.render(requireNotNull(rasterTileSurfaceFor(activeLayerId)).snapshot())
    }

    /** Replays an isolated studio drawing through the same coordinator, without per-stroke bitmaps. */
    internal fun renderIsolatedBrushStrokes(strokes: List<List<RawDocumentSample>>) {
        require(!isAttachedToWindow && strokes.all { it.isNotEmpty() })
        val surface = requireNotNull(rasterTileSurfaceFor(activeLayerId))
        val controller = app.inkloom.engine.v5.runtime.RealtimeStrokeController()
        try {
            for (samples in strokes) {
                val requestedTool = if (samples.first().tool == InputTool.STYLUS_ERASER) EditorTool.ERASER else tool
                val configuration = requireNotNull(v5PaintConfiguration(requestedTool,
                    if (requestedTool == EditorTool.ERASER) eraserWidth else baseWidth)) {
                    "This tool does not expose a paint-stroke preview"
                }
                controller.begin(activeLayerId, surface, configuration.paintOp, configuration.maximumRadius,
                    configuration.runtimeId, samples.first(), configuration.smoothing, globalStrokeStabilization, globalMotionFiltering, brushMotionFiltering(),
                    configuration.smoothingBySpeed, configuration.composite, curved = !pixelArt)
                if (samples.size > 2) controller.append(samples.subList(1, samples.lastIndex))
                requireNotNull(controller.finish(samples.last())).record.close()
            }
        } finally {
            controller.cancel()
            v5BrushTipMasks.clear()
        }
    }

    /** A studio replay must wait for its previous live stroke before replacing the isolated surface. */
    internal fun awaitStudioPaintIdle() = awaitRasterIdle()

    /** Resolves every resource and scalar before contact work starts. Null means explicitly
     * unsupported by V5; callers must consume the gesture instead of invoking an obsolete engine. */
    private fun v5PaintConfiguration(
        requestedTool: EditorTool? = activeTool,
        requestedDiameter: Float? = null,
        maskCoverageSurface: PixelTileSurface? = null,
        /** Where the pen went down (normalized), for the brush's Anti-overflow. */
        strokeStart: Pair<Float, Float>? = null,
        /** A colour other than the main one (a figure's own Line color). */
        colorOverride: Int? = null,
    ): V5PaintConfiguration? {
        val unshaped = v5UnshapedPaintConfiguration(requestedTool, requestedDiameter, maskCoverageSurface, strokeStart = strokeStart,
            colorOverride = colorOverride) ?: return null
        val program = compiledBrushProgramV5?.takeIf { unshaped.runtimeId.startsWith("preset-v5:") } ?: return unshaped
        val configuration = if (maskCoverageSurface == null) withOtherLayers(unshaped, program, requestedTool, requestedDiameter) else unshaped
        val surface = maskCoverageSurface ?: rasterTileSurfaceFor(activeLayerId) ?: return configuration
        // Taper, speed and direction dynamics and post correction wrap the brush's own PaintOp.
        return configuration.copy(
            paintOp = app.inkloom.engine.v5.raster.StrokeShapingPaintOp.shapeIfNeeded(
                configuration.paintOp, program, surface.logicalWidth / brushUnits, viewportScale,
                fingerTaper = isAttachedToWindow && !activeInputWasStylus && ActiveCanvasPreferences.value.tool.fingerPressureTaper),
            smoothingBySpeed = program.strokeShaping.smoothingBySpeed,
            composite = program.strokeComposite(surface.logicalWidth / brushUnits,
                plain = maskCoverageSurface != null || requestedTool == EditorTool.ERASER),
        )
    }

    private data class ReferenceBarrierKey(val width: Int, val height: Int, val vectorPath: Boolean, val layers: List<Any?>)
    private var referenceBarrier: Pair<ReferenceBarrierKey, app.inkloom.engine.v5.raster.ReferenceLineBarrier>? = null
    /**
     * The brush's Anti-overflow: each dab paints only the closed area of the reference
     * layers' lines under its centre. Null when the brush has it off or no reference layer is shown.
     */
    private fun antiOverflowClip(surface: PixelTileSurface, start: Pair<Float, Float>): app.inkloom.engine.v5.raster.DabClip? {
        val settings = compiledBrushProgramV5?.takeIf { it.output == BrushOutputV5.PAINT || it.output == BrushOutputV5.ERASE }?.preset?.antiOverflow?.takeIf { it.enabled } ?: return null
        val barrier = referenceLineBarrier(surface.logicalWidth, surface.logicalHeight, settings.vectorPath) ?: return null
        val options = app.inkloom.engine.v5.raster.ReferenceLineBarrier.Options(
            colorMargin = settings.colorMargin,
            areaScalingPixels = if (settings.areaScaling) kotlin.math.round(settings.areaScalingPixels).toInt() else 0,
            scaling = when (settings.scalingMode) {
                app.inkloom.brushpresetv5.AntiOverflowScaling.ROUND -> app.inkloom.engine.v5.raster.ReferenceLineBarrier.Scaling.ROUND
                app.inkloom.brushpresetv5.AntiOverflowScaling.RECTANGLE -> app.inkloom.engine.v5.raster.ReferenceLineBarrier.Scaling.RECTANGLE
                app.inkloom.brushpresetv5.AntiOverflowScaling.DARKEST -> app.inkloom.engine.v5.raster.ReferenceLineBarrier.Scaling.DARKEST
            },
        )
        // The area under the pen is found now, so the first dab does not wait for it.
        barrier.area((start.first * surface.logicalWidth).toInt(), (start.second * surface.logicalHeight).toInt(), options)
        return barrier.clip(options)
    }

    /** Draws only [layerIds] (no paper, no overlays) into [canvas] at [w] × [h], for tools that read line art. */
    internal fun drawLayersOnly(canvas: Canvas, layerIds: Set<String>, w: Int, h: Int) {
        finishPendingFill()
        canvas.scale(w / width.coerceAtLeast(1).toFloat(), h / height.coerceAtLeast(1).toFloat())
        synchronized(renderLock) { drawPageContent(canvas, includeInteractionOverlays = false, referencedLayerIds = layerIds, includePageBackground = false) }
    }

    /** The shown reference layers other than the editing one, as line strength; kept until one changes. */
    private fun referenceLineBarrier(pageWidth: Int, pageHeight: Int, vectorPath: Boolean): app.inkloom.engine.v5.raster.ReferenceLineBarrier? {
        val referenced = (referenceLayerIds - activeLayerId).filterTo(linkedSetOf()) { id ->
            layerOrder.isEmpty() || id in layerOrder
        }
        if (referenced.isEmpty() || width <= 0 || height <= 0) return null
        val key = ReferenceBarrierKey(pageWidth, pageHeight, vectorPath, referenced.flatMap { id ->
            listOf(id, rasterTileSurfaceFor(id)?.revision, vectorContent(id)?.let(System::identityHashCode), layerElementBitmaps[id]?.let(System::identityHashCode))
        } + System.identityHashCode(retainedElements))
        referenceBarrier?.takeIf { it.first == key }?.let { return it.second }
        val centreLines = if (vectorPath) referenced.mapNotNull { id -> vectorContent(id)?.let { id to it } }.toMap() else emptyMap()
        // Drawn in bands of rows, so a large page never needs a page-sized bitmap.
        val ink = app.inkloom.engine.v5.raster.ReferenceLineBarrier.Builder(pageWidth, pageHeight)
        val bandRows = REFERENCE_BAND_ROWS.coerceAtMost(pageHeight)
        val band = Bitmap.createBitmap(pageWidth, bandRows, Bitmap.Config.ARGB_8888)
        try {
            val row = IntArray(pageWidth)
            for (top in 0 until pageHeight step bandRows) {
                band.eraseColor(Color.TRANSPARENT)
                val canvas = Canvas(band)
                canvas.translate(0f, -top.toFloat())
                canvas.scale(pageWidth / width.toFloat(), pageHeight / height.toFloat())
                synchronized(renderLock) {
                    drawPageContent(canvas, includeInteractionOverlays = false, referencedLayerIds = referenced - centreLines.keys, includePageBackground = false)
                }
                for (y in 0 until minOf(bandRows, pageHeight - top)) {
                    band.getPixels(row, 0, pageWidth, 0, y, pageWidth, 1)
                    ink.argbRow(top + y, row)
                }
            }
        } finally {
            band.recycle()
        }
        // Fill up to vector path: a vector layer stops paint at its centre line, not its drawn edge.
        if (centreLines.isNotEmpty()) app.inkloom.document.VectorCenterLines.mask(centreLines.values.toList(),
            app.inkloom.document.VectorFrame(pageWidth, pageHeight, pageWidth / pageModelWidth.coerceAtLeast(1f), vectorPageCrop), 0f)
            .forEachIndexed { index, line -> if (line) ink.line(index % pageWidth, index / pageWidth) }
        return ink.build().also { referenceBarrier = key to it }
    }

    /** An eraser with Erase on all layers also erases every other visible, unlocked raster layer. */
    private fun withOtherLayers(configuration: V5PaintConfiguration, program: CompiledBrushProgramV5,
                                requestedTool: EditorTool?, requestedDiameter: Float?): V5PaintConfiguration {
        if (program.output != BrushOutputV5.ERASE || program.preset.erase?.allLayers != true) return configuration
        val others = layerOrder.ifEmpty { rasterLayerTileSurfaces.keys.toList() }.distinct().filter { id ->
            id != activeLayerId && layerContentRejection(id) == null && !lockStopsEraser(id)
        }.mapNotNull { id ->
            val target = rasterTileSurfaceFor(id)?.takeIf { it.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888 }
            target?.let { v5UnshapedPaintConfiguration(requestedTool, requestedDiameter, null, it) }
                ?.let { app.inkloom.engine.v5.raster.LayerFanOutPaintOp.Layer(id, target, it.paintOp) }
        }
        // The eraser works on vector layers too: their lines are cut along the stroke when it lands.
        val vectorLayers = layerOrder.distinct().filter { id ->
            id != activeLayerId && vectorContent(id) != null && layerContentRejection(id, allowVector = true) == null
        }
        if (others.isEmpty() && vectorLayers.isEmpty()) return configuration
        val recorder = vectorLayers.takeIf { it.isNotEmpty() }?.let { app.inkloom.engine.v5.raster.RecordingPaintOp(configuration.paintOp) }
        val fanOut = app.inkloom.engine.v5.raster.LayerFanOutPaintOp(recorder ?: configuration.paintOp, others)
        val surface = rasterTileSurfaceFor(activeLayerId)
        val radius = (requestedDiameter ?: gestureEraserSize).coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) / brushUnits * (surface?.logicalWidth ?: 1) * .5f
        return configuration.copy(paintOp = fanOut, otherLayers = fanOut,
            otherVectorLayers = recorder?.let { OtherVectorLayers(vectorLayers, it, radius) })
    }

    /** Erase on all layers' vector layers: which ones, the stroke's samples, and the eraser's radius in pixels. */
    private class OtherVectorLayers(val layerIds: List<String>, val recorder: app.inkloom.engine.v5.raster.RecordingPaintOp, val radius: Float)

    private fun v5UnshapedPaintConfiguration(
        requestedTool: EditorTool?,
        requestedDiameter: Float?,
        maskCoverageSurface: PixelTileSurface?,
        /** Another layer's surface to paint instead of the editing layer's (Erase on all layers). */
        targetSurface: PixelTileSurface? = null,
        strokeStart: Pair<Float, Float>? = null,
        colorOverride: Int? = null,
    ): V5PaintConfiguration? {
        val active = requestedTool ?: return null
        if (active !in PAINT_TOOLS) return null
        val surface = maskCoverageSurface ?: targetSurface ?: rasterTileSurfaceFor(activeLayerId) ?: return null
        val maskCoverage = maskCoverageSurface != null
        val inkColor = if (maskCoverage) Color.WHITE else colorOverride ?: this.inkColor
        if (surface.pixelFormat != PixelTileFormat.PREMULTIPLIED_SRGB_8888) return null
        // Opacity, blend, clipping and layer masks are projection properties. They must never
        // disable edits to the layer's own pixel surface. Paint on an alpha-locked layer publishes
        // with SOURCE_ATOP below; erasing cannot preserve destination alpha, so it is rejected unless preferences allow it.
        // The transparent drawing colour erases with the paint tool's own shape.
        val transparentInk = !maskCoverage && active != EditorTool.ERASER && app.inkloom.color.TransparentInk.isTransparent(inkColor)
        if ((if (maskCoverage) maskTargetRejection(activeLayerId) else layerContentRejection(allowVector = true)) != null ||
            (!maskCoverage && lockStopsEraser(activeLayerId) && (active == EditorTool.ERASER || transparentInk))
        ) return null
        val diameter = requestedDiameter ?: if (active == EditorTool.ERASER) gestureEraserSize else gestureBrushSize
        val diameterPixels = (diameter.coerceIn(.01f, app.inkloom.document.BrushSizeLimits.DOCUMENT_MAX) / brushUnits * surface.logicalWidth)
            .coerceIn(.1f, app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)
        val selection = selectionMaskForRasterTools()?.takeUnless { it.isEmpty }
        val antiOverflow = if (maskCoverage || strokeStart == null) null else antiOverflowClip(surface, strokeStart)
        val sampleTransforms = v5SampleTransforms(surface)
        if (!maskCoverage && targetSurface == null && vectorContent() != null) return vectorPaintConfiguration(surface,
            if (transparentInk) EditorTool.ERASER else active, diameterPixels, sampleTransforms, inkColor)
        // A pixel-art page: whole pixels, no anti-aliasing, the size counted in pixels.
        if (pixelArt && !maskCoverage && active in PIXEL_PENCIL_TOOLS) {
            val pixels = app.inkloom.pixel.PixelBrushes.size(diameter)
            val mask = selection?.let { mask ->
                app.inkloom.pixel.PixelBrushes.selection(surface.logicalWidth, surface.logicalHeight, mask.logicalWidth, mask.logicalHeight, mask::alphaAt)
            }
            // The pen's pixel brush: the pencil, ordered dither, a spray, or a brush made from a selection.
            val brush = pixelBrush.takeIf { active != EditorTool.ERASER } ?: app.inkloom.settings.PixelBrushMode.PENCIL
            val pencil = app.inkloom.pixel.PixelPencil(color = inkColor, size = pixels, shape = app.inkloom.pixel.PixelShape.ROUND,
                dither = pixelDither.takeIf { brush == app.inkloom.settings.PixelBrushMode.DITHER }, spray = brush == app.inkloom.settings.PixelBrushMode.SPRAY,
                pattern = pixelPattern.takeIf { brush == app.inkloom.settings.PixelBrushMode.SELECTION },
                erase = active == EditorTool.ERASER || transparentInk, mask = mask, pixelPerfect = pixels == 1, wrap = pixelWrap,
                instances = pixelGuideGrid.takeIf { pixelLinkedTiles && it.size > 0 && !it.iso }?.let { grid ->
                    app.inkloom.pixel.TileMaps.Links(app.inkloom.pixel.PixelSurfaces.straight(surface.snapshot()), surface.logicalWidth, surface.logicalHeight, grid.size)::instances
                },
                mirror = symmetryGuide.normalized().let { guide ->
                    app.inkloom.pixel.PixelBrushes.mirror(if (followsRulers()) symmetryMode else SymmetryMode.NONE, guide.centerX, guide.centerY,
                        surface.logicalWidth, surface.logicalHeight, guide.lines, guide.rotationOnly)
                })
            return V5PaintConfiguration(app.inkloom.pixel.PixelPaintOp(surface, pencil), maximumRadius = pixels / 2f + 1f, runtimeId = "pixel-pencil")
        }
        compiledBrushProgramV5
            ?.takeIf { active != EditorTool.ERASER || it.output == BrushOutputV5.ERASE }
            ?.let { program ->
                val executionIdentity = requireNotNull(brushExecutionIdentity) {
                    "Compiled brush ${program.identity.id} has no execution identity"
                }
                val erase = !maskCoverage && program.output == BrushOutputV5.ERASE
                // An eraser-type brush in the pen erases too, so it is rejected on an alpha-locked layer like the eraser.
                val blend = app.inkloom.document.LayerSwitches.strokeBlend(erase,
                    alphaLocked = !maskCoverage && !transparentInk && activeLayerId in alphaLockedLayers,
                    eraseLocked = !lockStopsEraser(activeLayerId)) ?: return null
                val paint = brushPaintOps.build(app.inkloom.engine.v5.tools.BrushPaintRequest(program, surface, diameterPixels, inkColor,
                    inkOpacity, if (maskCoverage) inkColor else secondaryInkColor, blend, selection, sampleTransforms, antiAlias = brushAntiAliasMode, clip = antiOverflow,
                    pageWidth = surface.logicalWidth * REFERENCE_WIDTH / brushUnits)) ?: return null
                return V5PaintConfiguration(paint.paintOp, paint.maximumRadius, "preset-v5:${paint.backend}:${program.identity.id}",
                    program.strokeShaping.smoothing.coerceIn(0f, 1f), executionIdentity)
            }
        // A physical stylus eraser temporarily overrides the selected paint preset. It is still a
        // native V5 raster op, but uses the user's independent default eraser configuration.
        if (active == EditorTool.ERASER) {
            val eraserTip = eraserTipAssetPath
            if (eraserTip != null) {
                val mask = v5BrushTipMasks.resolve(
                    BrushTipMaskRequest(eraserTip, eraserHardness.coerceIn(0f, 1f), antiAliasMode = brushAntiAliasMode),
                ) ?: return null
                val definition = StampBrushDefinition(
                    diameterPixels = diameterPixels,
                    colorArgb = if (maskCoverage) Color.WHITE else Color.TRANSPARENT,
                    opacity = eraserOpacity.coerceIn(0f, 1f),
                    spacingRatio = BrushGap.ratio(brushSpacingMode, brushSpacing),
                    tips = listOf(mask),
                    sizePressure = PressureResponse(eraserPressureSize, .15f),
                    blend = if (maskCoverage) DryBlend.SOURCE_OVER else DryBlend.DESTINATION_OUT,
                )
                return V5PaintConfiguration(
                    StampPaintOp(surface, definition, selection, sampleTransforms = sampleTransforms),
                    diameterPixels * .5f + 2f,
                    "eraser:$eraserTip",
                )
            }
            val definition = DryInkDefinition(
                    diameterPixels = diameterPixels,
                    colorArgb = if (maskCoverage) Color.WHITE else Color.TRANSPARENT,
                    opacity = eraserOpacity.coerceIn(0f, 1f),
                    minimumPressureScale = if (eraserPressureSize) .15f else 1f,
                    hardness = eraserHardness.coerceIn(0f, 1f),
                    blend = if (maskCoverage) DryBlend.SOURCE_OVER else DryBlend.DESTINATION_OUT,
                )
            return V5PaintConfiguration(
                DryInkPaintOp(surface, definition, selection, sampleTransforms),
                diameterPixels * .5f + 2f,
                "eraser:round",
            )
        }
        // Paint Engine V5 has no field-by-field brush fallback. A contact must own one immutable
        // compiled preset (or be the independent hardware eraser path above).
        return null
    }

    private fun beginV5PaintGesture(event: MotionEvent, pointerIndex: Int, normalizedX: Float, normalizedY: Float): Boolean {
        if (activeTool !in PAINT_TOOLS) return false
        v5RejectedContact = false
        val surface = rasterTileSurfaceFor(activeLayerId)
        val semanticCapability = compiledBrushProgramV5?.let(BrushExecutionCapabilityResolver::resolve)
        if (semanticCapability is BrushExecutionCapabilityResolution.Unsupported) {
            v5RejectedContact = true
            onPaintCapabilityRejected(
                "UNSUPPORTED_WITH_EXPLICIT_REASON: " +
                    semanticCapability.reasons.joinToString(",") { it.name },
            )
            return true
        }
        val configuration = v5PaintConfiguration(strokeStart = normalizedX to normalizedY)
        if (surface == null || configuration == null) {
            v5RejectedContact = true
            val erasing = activeTool == EditorTool.ERASER || app.inkloom.color.TransparentInk.isTransparent(inkColor)
            onPaintCapabilityRejected(
                lockedEraserMessage()?.takeIf { erasing && surface != null }
                    ?: if (surface == null) "UNSUPPORTED_WITH_EXPLICIT_REASON: RASTER_LAYER_SURFACE_REQUIRED"
                else if (compiledBrushProgramV5 == null) {
                    "UNSUPPORTED_WITH_EXPLICIT_REASON: COMPILED_BRUSH_PROGRAM_REQUIRED (Paint Engine V5)"
                }
                else "UNSUPPORTED_WITH_EXPLICIT_REASON: RUNTIME_RESOURCE_OR_LAYER_CONFIGURATION",
            )
            return true
        }
        configuration.executionIdentity?.let { identity ->
            val expectedPresetId = configuredInputBrushId ?: compiledBrushProgramV5?.identity?.id
            check(expectedPresetId == identity.presetId) {
                "UI selected preset $expectedPresetId but StrokeSession uses ${identity.presetId}"
            }
        }
        v5GestureStartNormalized = normalizedX to normalizedY
        activeCanvasSnapConstraint = CanvasGuides.constraintAt(
            canvasGuideState,
            normalizedX,
            normalizedY,
            pageModelWidth,
            pageModelHeight,
            width.toFloat(),
            height.toFloat(),
            GUIDE_SNAP_TOLERANCE_DP * resources.displayMetrics.density,
        )
        rulerSnapDecided = false
        activeShapeRulerSnap = null
        shapeEditor = null
        gestureBackdrop = if (drawAndHoldEnabled && activeTool in INK_TOOLS) surface.snapshot() else null
        val initialSample = v5DocumentSample(event, pointerIndex, normalizedX, normalizedY, historicalIndex = null)
        val started = v5StrokeController.begin(
            layerId = activeLayerId,
            surface = surface,
            paintOp = configuration.paintOp,
            maximumRadius = configuration.maximumRadius,
            brushRuntimeId = configuration.runtimeId,
            sample = initialSample,
            smoothing = configuration.smoothing,
            globalSmoothing = globalStrokeStabilization,
            globalMotion = globalMotionFiltering,
            brushMotion = brushMotionFiltering(),
            smoothingBySpeed = configuration.smoothingBySpeed,
            composite = configuration.composite,
            curved = !pixelArt,
            followsRest = !continuousPlotEnabled(),
        )
        if (!started) {
            v5RejectedContact = true
            onPaintCapabilityRejected("A V5 paint contact is already active")
            return true
        }
        resetDrawAndHold()
        if (drawAndHoldEnabled && activeTool in INK_TOOLS) {
            heldPaintConfiguration = configuration
            trackDrawAndHold(listOf(initialSample), surface)
        }
        activeV5Execution = configuration.executionIdentity?.let { it to configuration.paintOp.javaClass.name }
        activeVectorGesture = configuration.vector
        activeOtherLayers = configuration.otherLayers
        activeOtherVectorLayers = configuration.otherVectorLayers
        if (activeTool == EditorTool.ERASER) {
            EraserLifecycleTrace.record(
                EraserLifecycleTrace.Event(
                    strokeId = currentStrokeId,
                    stage = EraserLifecycleTrace.Stage.BEGIN,
                    persistentTool = tool.name,
                    effectiveTool = activeTool?.name.orEmpty(),
                    beforeGeneration = surface.revision,
                ),
            )
        }
        v5InputOverloadReported = false
        v5DryGestureCount++
        if (continuousPlotEnabled() && activeTool in INK_TOOLS) {
            updateContinuousPlotInput(
                normalizedX,
                normalizedY,
                initialSample.pressure,
                initialSample.tiltRadians,
                initialSample.orientationRadians,
            )
            startContinuousPlot()
        }
        return true
    }

    private fun v5SampleTransforms(surface: PixelTileSurface): List<PaintSampleTransform> =
        symmetryCopies(surface.logicalWidth.toFloat(), surface.logicalHeight.toFloat())

    private fun symmetryTransforms(width: Float, height: Float): List<PaintSampleTransform> {
        val guide = symmetryGuide.normalized()
        val centerX = width * guide.centerX
        val centerY = height * guide.centerY
        val angle = Math.toRadians(guide.angleDegrees.toDouble()).toFloat()
        return when (symmetryMode) {
        SymmetryMode.NONE -> listOf(PaintSampleTransform.Identity)
        SymmetryMode.HORIZONTAL -> listOf(
            PaintSampleTransform.Identity,
            PaintSampleTransform.reflection(angle, centerX, centerY),
        )
        SymmetryMode.VERTICAL -> listOf(
            PaintSampleTransform.Identity,
            PaintSampleTransform.reflection(angle + Math.PI.toFloat() / 2f, centerX, centerY),
        )
        SymmetryMode.QUADRANT -> listOf(
            PaintSampleTransform.Identity,
            PaintSampleTransform.reflection(angle, centerX, centerY),
            PaintSampleTransform.reflection(angle + Math.PI.toFloat() / 2f, centerX, centerY),
            PaintSampleTransform.rotation(Math.PI.toFloat(), centerX, centerY),
        )
        SymmetryMode.RADIAL_4, SymmetryMode.RADIAL_6, SymmetryMode.RADIAL_8 -> {
            val count = when (symmetryMode) {
                SymmetryMode.RADIAL_4 -> 4
                SymmetryMode.RADIAL_6 -> 6
                else -> 8
            }
            List(count) { index ->
                PaintSampleTransform.rotation(
                    (Math.PI * 2.0 * index / count).toFloat(),
                    centerX,
                    centerY,
                )
            }
        }
        SymmetryMode.LINES -> app.inkloom.document.SymmetryLines.copies(guide.lines, guide.rotationOnly, angle).map { copy ->
            when (copy) {
                is app.inkloom.document.SymmetryCopy.Turn -> PaintSampleTransform.rotation(copy.radians, centerX, centerY)
                is app.inkloom.document.SymmetryCopy.Mirror -> PaintSampleTransform.reflection(copy.axisRadians, centerX, centerY)
            }
        }
        }
    }

    private fun appendV5PaintGesture(event: MotionEvent, pointerIndex: Int): Boolean {
        if (v5RejectedContact) return true
        if (!v5StrokeController.isActive) return false
        val samples = buildList(event.historySize + 1) {
            for (index in 0 until event.historySize) {
                val point = historicalCanvasPoint(event, pointerIndex, index)
                add(v5DocumentSample(
                    event,
                    pointerIndex,
                    point.first / width.coerceAtLeast(1),
                    point.second / height.coerceAtLeast(1),
                    historicalIndex = index,
                ))
            }
            val point = canvasPoint(event, pointerIndex)
            add(v5DocumentSample(
                event,
                pointerIndex,
                point.first / width.coerceAtLeast(1),
                point.second / height.coerceAtLeast(1),
                historicalIndex = null,
            ))
        }
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return false
        regularizedStroke?.let { regular ->
            // Closed circles and ellipses stay put; lines, curves and arcs follow the pen.
            if (heldShape?.closed == true) return true
            val endpoint = samples.last()
            val adjusted = app.inkloom.engine.v5.runtime.StrokeRegularizer.moveEndpoint(regular, endpoint.x, endpoint.y)
            heldShape = heldShape?.let { app.inkloom.engine.v5.runtime.StrokeRegularizer.moveEndpoint(it, endpoint.x, endpoint.y) }
            replaceHeldStroke(adjusted)
            return true
        }
        trackDrawAndHold(samples, surface)
        if (continuousPlotEnabled()) {
            val last = samples.last()
            updateContinuousPlotInput(
                last.x / surface.logicalWidth,
                last.y / surface.logicalHeight,
                last.pressure,
                last.tiltRadians,
                last.orientationRadians,
            )
        }
        if (!v5StrokeController.append(samples) && !v5InputOverloadReported) {
            v5InputOverloadReported = true
            onPaintCapabilityRejected("Paint Engine V5 input queue reached its safety limit; the current stroke was bounded")
        }
        return true
    }

    private fun finishV5PaintGesture(event: MotionEvent, pointerIndex: Int, normalizedX: Float, normalizedY: Float): Boolean {
        if (v5RejectedContact) {
            v5RejectedContact = false
            return true
        }
        if (!v5StrokeController.isActive) return false
        val surface = rasterTileSurfaceFor(activeLayerId) ?: run {
            resetDrawAndHold()
            v5StrokeController.cancel()
            return true
        }
        val layerId = activeLayerId
        val sample = if (regularizedStroke != null) null else
            v5DocumentSample(event, pointerIndex, normalizedX, normalizedY, historicalIndex = null)
        val shapeSeed = heldShape?.takeIf { activeVectorGesture == null && surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888 }?.let { shape ->
            val configuration = heldPaintConfiguration; val template = regularizedTemplate; val backdrop = gestureBackdrop
            if (configuration == null || template == null || backdrop == null) null else ShapeSeed(shape, template, configuration, backdrop)
        }
        gestureBackdrop = null
        // The held geometry is already the exact preview; pen-up pressure must not add a dot.
        resetDrawAndHold()
        val finishingEraser = activeTool == EditorTool.ERASER
        val finishingStrokeId = currentStrokeId
        val finishingExecution = activeV5Execution
        activeV5Execution = null
        val finishingVector = activeVectorGesture?.takeIf { it.layerId == layerId }
        activeVectorGesture = null
        // Kept until the next stroke: the other layers show their live erase until it is published.
        val finishingOtherLayers = activeOtherLayers
        val finishingVectorLayers = activeOtherVectorLayers
        val accepted = v5StrokeController.finish(sample) { published ->
            val others = finishingOtherLayers?.takeOthers().orEmpty()
            completeStroke {
                acceptV5PublishedGesture(
                    layerId,
                    surface,
                    published,
                    finishingStrokeId,
                    finishingEraser,
                    finishingExecution,
                    finishingVector,
                    shapeSeed,
                    others,
                    otherVectorLayers = finishingVectorLayers,
                )
            }
        }
        if (accepted) pendingPaintPublicationsForMerge++
        if (finishingEraser && accepted) {
            // Some drivers deliver BUTTON_RELEASE separately, after UP has queued publication.
            // Keep that release behind the same presentation boundary as a release carried by UP.
            deferredEraserReleaseStrokeId = finishingStrokeId
            EraserLifecycleTrace.record(
                EraserLifecycleTrace.Event(
                    strokeId = currentStrokeId,
                    stage = EraserLifecycleTrace.Stage.FINISH_QUEUED,
                    persistentTool = tool.name,
                    effectiveTool = EditorTool.ERASER.name,
                    beforeGeneration = surface.revision,
                ),
            )
        }
        v5InputOverloadReported = false
        return true
    }

    private fun acceptV5PublishedGesture(
        layerId: String,
        surface: PixelTileSurface,
        published: app.inkloom.engine.v5.raster.PublishedPaintDelta,
        strokeId: String,
        wasEraser: Boolean,
        execution: Pair<BrushExecutionIdentity, String>?,
        vector: VectorGesture? = null,
        shapeSeed: ShapeSeed? = null,
        others: List<Pair<String, app.inkloom.engine.v5.raster.PublishedPaintDelta>> = emptyList(),
        /** An edit already on the layer that this stroke lands with as one undo step (a figure's fill). */
        underneath: RasterLayerEdit? = null,
        otherVectorLayers: OtherVectorLayers? = null,
    ) {
        try {
            if (others.isNotEmpty() || underneath != null || otherVectorLayers != null) {
                acceptLayerEdits(layerId, surface, published, strokeId, others, underneath, if (wasEraser) HistoryStep.ERASE else HistoryStep.STROKE,
                    otherVectorLayers)
                return
            }
            v5DryPublishedGeneration = published.snapshot.revision
            if (BuildConfig.PAINTING_DIAGNOSTICS && execution != null) {
                // Fingerprint generation is diagnostic evidence, not document work. Hashing must
                // never extend pen-up latency or delay the next physical contact.
                brushFingerprintWorker.execute {
                    lastBrushExecutionFingerprint = BrushExecutionFingerprints.committed(
                        execution.first,
                        execution.second,
                        strokeId,
                        published.record,
                        published.snapshot,
                    )
                }
            }
            published.dirtyBounds?.takeIf { published.record.changedTileCount > 0 }?.let { bounds ->
                if (wasEraser) {
                    EraserLifecycleTrace.record(
                        EraserLifecycleTrace.Event(
                            strokeId = strokeId,
                            stage = EraserLifecycleTrace.Stage.COMMITTED,
                            persistentTool = tool.name,
                            effectiveTool = EditorTool.ERASER.name,
                            transactionId = published.record.transactionId,
                            touchedTiles = published.record.changedTileCount,
                            beforeGeneration = (published.snapshot.revision - 1L).coerceAtLeast(0L),
                            afterGeneration = published.snapshot.revision,
                        ),
                    )
                }
                v5PresentationBarrier.awaitVisible(published.snapshot.revision, published.record.transactionId)
                if (vector != null) recordVectorStroke(layerId, surface, published.record,
                    Rect(bounds.left, bounds.top, bounds.right, bounds.bottom), vector)
                else {
                    recordRasterToolTransaction(
                        layerId,
                        surface,
                        published.record,
                        Rect(bounds.left, bounds.top, bounds.right, bounds.bottom),
                        published.snapshot,
                        step = if (wasEraser) HistoryStep.ERASE else HistoryStep.STROKE,
                    )
                    if (shapeSeed != null) {
                        shapeEditor = HeldShapeEditor(layerId, surface, shapeSeed.backdrop, shapeSeed.configuration.paintOp, shapeSeed.configuration.runtimeId,
                            shapeSeed.configuration.maximumRadius, shapeSeed.shape, shapeSeed.template, bounds)
                        invalidate()
                    }
                }
                // This block must not end in a null value: the fallback below releases the record.
                Unit
            } ?: run {
                published.record.close()
                if (deferredEraserReleaseStrokeId == strokeId) {
                    deferredEraserReleaseStrokeId = null
                    flushDeferredStylusButtonReleases(strokeId)
                }
                onPaintCapabilityRejected("UNSUPPORTED_WITH_EXPLICIT_REASON: EMPTY_RENDER_RESULT")
            }
        } catch (failure: Throwable) {
            published.record.close()
            throw failure
        } finally {
            pendingPaintPublicationsForMerge = (pendingPaintPublicationsForMerge - 1).coerceAtLeast(0)
        }
    }

    private class RasterLayerEdit(val layerId: String, val surface: PixelTileSurface,
                                  val record: app.inkloom.engine.v5.surface.PixelTileTransactionRecord, val bounds: PixelRect,
                                  val snapshot: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot)

    /**
     * A stroke that lands with other edits as one undo step: Erase on all layers' other layers, or the
     * fill under a figure's line.
     */
    private fun acceptLayerEdits(layerId: String, surface: PixelTileSurface, published: app.inkloom.engine.v5.raster.PublishedPaintDelta,
                                 strokeId: String, others: List<Pair<String, app.inkloom.engine.v5.raster.PublishedPaintDelta>>,
                                 underneath: RasterLayerEdit?, step: HistoryStep, otherVectorLayers: OtherVectorLayers? = null) {
        val edits = ArrayList<RasterLayerEdit>(others.size + 2)
        underneath?.let(edits::add)
        try {
            v5DryPublishedGeneration = published.snapshot.revision
            (listOf(layerId to published) + others).forEach { (id, delta) ->
                val target = if (id == layerId) surface else rasterTileSurfaceFor(id)
                val bounds = delta.dirtyBounds?.takeIf { delta.record.changedTileCount > 0 }
                if (target == null || bounds == null) delta.record.close()
                else edits += RasterLayerEdit(id, target, delta.record, bounds, delta.snapshot)
            }
        } catch (failure: Throwable) {
            edits.forEach { it.record.close() }
            others.forEach { it.second.record.close() }
            throw failure
        }
        if (edits.any { it.layerId == layerId }) v5PresentationBarrier.awaitVisible(published.snapshot.revision, published.record.transactionId)
        else if (deferredEraserReleaseStrokeId == strokeId) {
            deferredEraserReleaseStrokeId = null
            flushDeferredStylusButtonReleases(strokeId)
        }
        val vectorChanges = otherVectorLayers?.let { targets ->
            val points = targets.recorder.samples().flatMap { listOf(it.point.x, it.point.y) }
            targets.layerIds.mapNotNull { id -> vectorLayerChange(id) { content, frame ->
                app.inkloom.document.VectorGeometry.erase(content, points, targets.radius, brushVectorEraseMode(), frame, vectorEraseCutters(id))
            } }
        }.orEmpty()
        if (edits.isEmpty() && vectorChanges.isEmpty()) {
            onPaintCapabilityRejected("UNSUPPORTED_WITH_EXPLICIT_REASON: EMPTY_RENDER_RESULT")
            return
        }
        fun show(edit: RasterLayerEdit, snapshot: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot) {
            commitRasterLayerPatch(snapshot, Rect(edit.bounds.left, edit.bounds.top, edit.bounds.right, edit.bounds.bottom), edit.layerId)
            invalidateV5Damage(edit.surface, edit.bounds)
        }
        edits.forEach { show(it, if (it === underneath) it.surface.snapshot() else it.snapshot) }
        // Undo goes back through the edits in reverse, as two edits of one layer must.
        fun replay(direction: PixelTileSurface.HistoryDirection) =
            (if (direction == PixelTileSurface.HistoryDirection.UNDO) edits.asReversed() else edits).forEach { edit ->
                edit.surface.apply(edit.record, direction)
                show(edit, edit.surface.snapshot())
            }
        recordExternalEdit(
            undo = { vectorChanges.asReversed().forEach { it.undo() }; replay(PixelTileSurface.HistoryDirection.UNDO) },
            redo = { replay(PixelTileSurface.HistoryDirection.REDO); vectorChanges.forEach { it.redo() } },
            dispose = { edits.forEach { it.record.close() }; vectorChanges.forEach { it.dispose() } },
            step = step,
        )
    }

    private fun v5DocumentSample(
        event: MotionEvent,
        pointerIndex: Int,
        normalizedX: Float,
        normalizedY: Float,
        historicalIndex: Int?,
        targetSurface: PixelTileSurface? = null,
    ): RawDocumentSample {
        val surface = targetSurface ?: requireNotNull(rasterTileSurfaceFor(activeLayerId))
        val pressure = if (historicalIndex == null) event.getPressure(pointerIndex)
            else event.getHistoricalPressure(pointerIndex, historicalIndex)
        val timeMillis = if (historicalIndex == null) event.eventTime else event.getHistoricalEventTime(historicalIndex)
        val tilt = if (historicalIndex == null) event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex)
            else event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, pointerIndex, historicalIndex)
        val orientation = if (historicalIndex == null) event.getOrientation(pointerIndex)
            else event.getHistoricalOrientation(pointerIndex, historicalIndex)
        val constrained = v5ConstrainedNormalizedPoint(normalizedX, normalizedY)
        return RawDocumentSample(
            x = constrained.first * surface.logicalWidth,
            y = constrained.second * surface.logicalHeight,
            eventTimeNanos = timeMillis.coerceAtLeast(0L) * 1_000_000L,
            enqueuedTimeNanos = SystemClock.uptimeMillis() * 1_000_000L,
            pressure = PressureCalibration.apply(
                pressure,
                pressureMinimumInput,
                pressureMaximumInput,
                pressureSensitivity,
                pressureResponseCurve,
            ),
            tiltRadians = tilt.takeIf(Float::isFinite) ?: 0f,
            orientationRadians = orientation.takeIf(Float::isFinite) ?: 0f,
            tool = if (activeTool == EditorTool.ERASER) InputTool.STYLUS_ERASER else InputTool.STYLUS,
        )
    }

    private fun v5ConstrainedNormalizedPoint(x: Float, y: Float): Pair<Float, Float> {
        val start = v5GestureStartNormalized
        if (!rulerSnapDecided && start != null && followsRulers()) {
            // A stroke follows the ruler nearest to where the pen went down.
            rulerSnapDecided = true
            activeShapeRulerSnap = if (width <= 0 || height <= 0) null else app.inkloom.document.RulerGeometry.nearest(
                applicableRulers.map { it.shape }.filter { it.snaps && if (it is app.inkloom.document.RulerShape.Guide) snapToSpecialRulers else snapToRulers }, start.first * width, start.second * height, width.toFloat(), height.toFloat(),
                RulerToolController.SNAP_CAPTURE_DP * resources.displayMetrics.density / rulerScale(),
            )?.let { app.inkloom.document.RulerSnapSession(it, width.toFloat(), height.toFloat()) }
        }
        activeShapeRulerSnap?.let { snap ->
            val (px, py) = snap.project(x * width, y * height)
            return (px / width.coerceAtLeast(1)).coerceIn(0f, 1f) to (py / height.coerceAtLeast(1)).coerceIn(0f, 1f)
        }
        // Back at the start point, the stroke picks its vanishing point again.
        if (perspectiveRedecide && activePerspectiveSnapConstraint != null && start != null &&
            hypot((x - start.first) * width, (y - start.second) * height) <= GUIDE_CAPTURE_MOVEMENT_DP * resources.displayMetrics.density
        ) activePerspectiveSnapConstraint = null
        if (!(rulerEnabled && rulerAssisted && snapToRulers) && followsRulers() &&
            activePerspectiveSnapConstraint == null && start != null
        ) {
            val fisheye = layerPerspective?.takeIf { it.fisheye > 0f }
            val capture = GUIDE_CAPTURE_MOVEMENT_DP * resources.displayMetrics.density
            activePerspectiveSnapConstraint = if (fisheye != null) {
                if (snapToSpecialRulers) app.inkloom.document.FisheyePerspective.constraintAt(fisheye, start.first, start.second, x, y,
                    width.toFloat(), height.toFloat(), capture) else null
            } else PerspectiveGuides.constraintAt(
                effectivePerspectiveGuide(),
                start.first,
                start.second,
                x,
                y,
                width.toFloat(),
                height.toFloat(),
                capture,
            )
        }
        if (!(rulerEnabled && rulerAssisted && snapToRulers) && effectivePerspectiveGuide().mode == PerspectiveGuideMode.NONE &&
            followsRulers() &&
            activeSpecialRulerConstraint == null && start != null
        ) {
            activeSpecialRulerConstraint = SpecialRulers.constraintAt(
                specialRulers.snapping(snapToSpecialRulers),
                start.first,
                start.second,
                x,
                y,
                width.toFloat(),
                height.toFloat(),
                GUIDE_CAPTURE_MOVEMENT_DP * resources.displayMetrics.density,
            )
        }
        val result = if (rulerEnabled && rulerAssisted && snapToRulers && followsRulers()) {
            RulerGuide.project(rulerGuide, x, y, width.toFloat(), height.toFloat())
        } else {
            activePerspectiveSnapConstraint?.apply(x, y)
                ?: activeSpecialRulerConstraint?.apply(x, y)
                ?: activeCanvasSnapConstraint?.apply(x, y)
        }
        return (result?.x ?: x).coerceIn(0f, 1f) to (result?.y ?: y).coerceIn(0f, 1f)
    }

    private fun invalidateV5Damage(surface: PixelTileSurface, result: PaintResult) {
        result.dirtyBounds?.let {
            invalidateV5Damage(
                surface,
                it,
                InvalidationReason.ACTIVE_DELTA,
                result.transactionId,
            )
        }
    }

    private fun invalidateV5Damage(
        surface: PixelTileSurface,
        bounds: PixelRect,
        reason: InvalidationReason = InvalidationReason.DOCUMENT_COMMIT,
        transactionId: Long? = null,
    ) {
        v5FrameInvalidationScheduler.request(
            InvalidationRequest(
                reason = reason,
                dirtyBounds = DocumentRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat()),
                documentGeneration = surface.revision,
                transactionId = transactionId,
            ),
        )
        postInvalidateOnAnimation(
            (bounds.left * width.toFloat() / surface.logicalWidth).toInt() - 2,
            (bounds.top * height.toFloat() / surface.logicalHeight).toInt() - 2,
            (bounds.right * width.toFloat() / surface.logicalWidth).toInt() + 2,
            (bounds.bottom * height.toFloat() / surface.logicalHeight).toInt() + 2,
        )
    }

    fun undo() {
        shapeEditor?.takeIf { !it.dragging }?.let { shapeEditor = null; invalidate() }
        if (selectionLayerTransferPending) return
        // A fill still being worked out after its pen lift is the last step: it lands first.
        finishPendingFill()
        if (hasActivePaintContact()) { cancelActiveGestureForNavigation(); return }
        // An open gradient is the last step, not yet in the history: undo drops it.
        if (finishGradientDraft(apply = false)) return
        // A stroke still being worked out is the last step too; taking back another under it would spoil both.
        flushPendingPublications()
        clearLiquifyReconstruction()
        finishSelectionColorFill(true)
        v5LassoSession?.let { if (it.undoContact()) { syncLassoPreview(it.preview()); invalidate(); return } }
        finishSelectionTransform(apply = true)
        // A transform taken back before its page could grow leaves nothing to carry onto it.
        pendingTransformOverflow = null
        // An infinite canvas that grew for the work shrinks back with it: one press undoes both.
        if (!editHistory.undoStep()) return
        notifyHistory()
    }

    fun redo() {
        shapeEditor?.takeIf { !it.dragging }?.let { shapeEditor = null; invalidate() }
        if (selectionLayerTransferPending) return
        finishPendingFill()
        if (hasActivePaintContact()) { cancelActiveGestureForNavigation(); return }
        // A stroke still being worked out is the last step too; taking back another under it would spoil both.
        flushPendingPublications()
        clearLiquifyReconstruction()
        v5LassoSession?.let { if (it.redoContact()) { syncLassoPreview(it.preview()); invalidate(); return } }
        finishSelectionTransform(apply = true)
        pendingTransformOverflow = null
        if (!editHistory.redoStep()) return
        notifyHistory()
    }

    /**
     * Edit > Clear memory: drops every undo and redo step, releasing the pixels they retain.
     * The artwork itself is untouched; returns how many steps were cleared.
     */
    fun clearHistory(): Int {
        if (selectionLayerTransferPending || hasActivePaintContact()) return 0
        finishSelectionTransform(apply = true)
        val count = editHistory.size
        editHistory.clear()
        historyCut = true
        notifyHistory()
        return count
    }

    /** Edit > Clear memory dropped steps since the file was opened, so File > Revert can't reach it. */
    private var historyCut = false

    /** Whether File > Revert can go all the way back to the file as it was opened. */
    internal val canRevert: Boolean get() = !historyCut && !editHistory.lostOldest

    /** File > Revert: undoes every held step back to the file as opened and drops them all. */
    internal fun revert(): Boolean {
        if (!canRevert || selectionLayerTransferPending || hasActivePaintContact()) return false
        PerformedCommands.report(app.inkloom.settings.CommandCatalog.REVERT)
        finishSelectionTransform(apply = true)
        jumpToHistory(0)
        // Room an infinite canvas made before any work is no change of the file's.
        if (editHistory.list().run { steps.take(position) }.any { it != HistoryStep.GROWTH }) return false
        editHistory.clear()
        notifyHistory()
        invalidate()
        return true
    }

    internal val historySize: Int get() = editHistory.size

    /** Every held undo step and how many are applied, as Window > History lists them. */
    internal val historyList: HistoryList get() = editHistory.list()

    /** Called on the main thread whenever a step is recorded, undone, redone or cleared. */
    var onHistoryChanged: ((HistoryList) -> Unit)? = null

    /** Raster layer writes the host still has in flight for this page. */
    var pendingDocumentSaves: () -> Int = { 0 }

    /** Whether a stroke, fill or layer write has not reached the document yet; leaving now could lose it. */
    internal fun hasUnsavedWork() = hasPendingPaintPublicationForMerge() || pendingDocumentSaves() > 0

    /** Preferences > Performance > Number of undo. */
    var undoSteps: Int
        get() = editHistory.capacity
        set(value) { if (value != editHistory.capacity) { editHistory.capacity = value; notifyHistory() } }

    /** Undoes or redoes until [position] steps are applied; stops early if a step cannot move. */
    fun jumpToHistory(position: Int) {
        var guard = editHistory.size + 1
        while (guard-- > 0) {
            val current = editHistory.list().position
            when {
                position < current -> undo()
                position > current -> redo()
                else -> return
            }
            if (editHistory.list().position == current) return
        }
    }

    private fun notifyHistory() {
        val listener = onHistoryChanged ?: return
        val list = editHistory.list()
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) listener(list) else post { listener(list) }
    }

    /** Selection bounds as fractions of the visible page, or null without a selection. */
    internal fun selectionPageBounds(): android.graphics.RectF? = selectionBounds()

    /** Adds a host-owned page mutation to the same chronological stream as ink edits. */
    fun recordExternalEdit(undo: () -> Unit, redo: () -> Unit, dispose: () -> Unit = {}, step: HistoryStep = HistoryStep.EDIT) {
        editHistory.record(EngineTransaction(undo, redo, dispose, step), key = tool)
        notifyHistory()
        if (step !in QUIET_STEPS) onEditRecorded?.invoke(step)
    }

    /** A new step of work was recorded (not undo or redo, nor a page-wide or selection step): an infinite canvas may need room. */
    var onEditRecorded: ((HistoryStep) -> Unit)? = null

    /**
     * Where this page's layers hold drawn tiles, in raster pixels, from the layers in memory; a
     * tile coarse. Null when nothing is drawn or the layers are not loaded.
     */
    internal fun drawnTileBounds(): PixelRect? {
        var bounds: PixelRect? = null
        rasterLayerTileSurfaces.values.forEach { surface ->
            val snapshot = surface.snapshot()
            app.inkloom.document.InfiniteCanvas.tileBounds(snapshot.tileKeys.filter { snapshot.tilePixelsAt(it)?.knownNonTransparentPixelCount != 0 },
                snapshot.tileSize, snapshot.logicalWidth, snapshot.logicalHeight)?.let { rect -> bounds = bounds?.union(rect) ?: rect }
        }
        return bounds
    }

    /** Whether a pen, finger or tool gesture is under way on the canvas. */
    internal val gestureInProgress: Boolean get() = touchDown
    private var touchDown = false

    fun scaleSelection(factor: Float) = transformSelection(factor, 0f)

    fun rotateSelection(degrees: Float) = transformSelection(1f, degrees)

    /** Transform's Rotate 90°: a quarter turn of the open transform about its box's centre. */
    internal fun rotateSelectionTransform90(clockwise: Boolean): Boolean {
        val draft = selectionCanvasTransform ?: return false
        draft.rotate90(clockwise)
        invalidate()
        return true
    }

    fun flipSelection(horizontal: Boolean): Boolean {
        selectionCanvasTransform?.let { draft ->
            draft.flip(horizontal)
            invalidate()
            return true
        }
        val bounds = selectionBounds() ?: return false
        selectionTransformCenterX = bounds.centerX()
        selectionTransformCenterY = bounds.centerY()
        if (!beginRasterSelectionTransform()) return false
        val transform = updateRasterSelectionTransform(
            scaleX = if (horizontal) -1f else 1f,
            scaleY = if (horizontal) 1f else -1f,
            rotation = 0f,
            translateX = 0f,
            translateY = 0f,
        ) ?: return false
        return finishRasterSelectionTransform(transform)
    }

    var onLayerCreationRequested: ((String, Boolean) -> Unit)? = null
    /** Applied to the next layer a creation request makes (New layer and Convert layer dialogs), then cleared. */
    var pendingLayerStyle: ((app.inkloom.document.InkLayer) -> app.inkloom.document.InkLayer)? = null
    /** The work's basic expression colour, taken by new layers made without the New layer dialog. */
    var basicExpression: app.inkloom.document.LayerExpressionMode? = null
    var onVectorLayerCreationRequested: ((String) -> Unit)? = null
    /** A new raster layer above the target that already carries [LayerRulers], as one undo step. */
    var onRulerLayerCreationRequested: ((String, app.inkloom.document.LayerRulers) -> Unit)? = null
    var onAdjustmentLayerCreationRequested: ((String, app.inkloom.document.LayerAdjustment, (String) -> Unit) -> Unit)? = null
    /** A new raster layer above the target, styled (named, expression colour) as asked; the callback gets its ID. */
    var onStyledLayerCreationRequested: ((String, (app.inkloom.document.InkLayer) -> app.inkloom.document.InkLayer, (String) -> Unit) -> Unit)? = null
    var onLayerMergeRequested: (app.inkloom.document.RasterLayerMergeRequest) -> Unit = {}
    internal var onRasterFilterPreviewRequested: (app.inkloom.engine.v5.tools.RasterImageFilter.Effect) -> Unit = {}
    internal var onRasterFilterFinished: (Boolean) -> Unit = {}
    var onLayerTreeRequested: (app.inkloom.document.LayerTreeAction, String, Set<String>) -> Unit = { _, _, _ -> }
    private var pendingPaintPublicationsForMerge = 0
    /** Undone steps wait to be redone; a new step would drop them. */
    internal val canRedo: Boolean get() = editHistory.canRedo
    /** A stroke not in the document yet, being worked out or saved: a whole-page edit waits for it. */
    internal fun hasUnsavedPaint() = hasPendingPaintPublicationForMerge() || pendingRasterSaves() > 0
    internal fun hasPendingPaintPublicationForMerge() = pendingPaintPublicationsForMerge > 0 || pendingMaskPublications > 0 || hasActivePaintContact() ||
        pendingBucketFill?.finished == false
    internal fun hasActivePaintContact() = v5StrokeController.isActive || layerMaskGesture != null
    fun requestLayerMerge(layerId: String) {
        requestLayerMerge(app.inkloom.document.RasterLayerMergeRequest(
            app.inkloom.document.RasterLayerMergeOperation.MERGE_DOWN,
            layerId,
        ))
    }

    fun requestLayerMerge(request: app.inkloom.document.RasterLayerMergeRequest) {
        if (selectionLayerTransferPending) return
        if (hasActivePaintContact()) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "请先抬笔，再合并图层" else "Lift the pen before merging layers")
            return
        }
        finishSelectionColorFill(true)
        finishSelectionTransform(true)
        // A palette button doing a command becomes an auto action step while recording.
        when (request.operation) {
            app.inkloom.document.RasterLayerMergeOperation.MERGE_DOWN -> app.inkloom.settings.ShortcutAction.MERGE_LAYER_DOWN.name
            app.inkloom.document.RasterLayerMergeOperation.MERGE_SELECTED -> app.inkloom.settings.CommandCatalog.MERGE_SELECTED
            app.inkloom.document.RasterLayerMergeOperation.MERGE_VISIBLE -> app.inkloom.settings.CommandCatalog.MERGE_VISIBLE
            app.inkloom.document.RasterLayerMergeOperation.MERGE_VISIBLE_COPY -> app.inkloom.settings.CommandCatalog.MERGE_VISIBLE_COPY
            app.inkloom.document.RasterLayerMergeOperation.FLATTEN -> app.inkloom.settings.CommandCatalog.FLATTEN
            app.inkloom.document.RasterLayerMergeOperation.TRANSFER_TO_LOWER -> app.inkloom.settings.CommandCatalog.TRANSFER_TO_LOWER
            app.inkloom.document.RasterLayerMergeOperation.APPLY_MASK -> app.inkloom.settings.CommandCatalog.maskId(app.inkloom.document.LayerMaskCommand.APPLY)
        }.let(PerformedCommands.report)
        onLayerMergeRequested(request)
    }

    fun requestLayerTree(action: app.inkloom.document.LayerTreeAction, layerId: String,
        selectedIds: Set<String> = setOf(layerId)) {
        if (selectionLayerTransferPending) return
        if (hasActivePaintContact()) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请先抬笔，再调整图层" else "Lift the pen before changing layers")
            return
        }
        finishSelectionColorFill(true)
        finishSelectionTransform(true)
        PerformedCommands.report(when (action) {
            app.inkloom.document.LayerTreeAction.GROUP_SELECTED -> app.inkloom.settings.CommandCatalog.GROUP_LAYERS
            app.inkloom.document.LayerTreeAction.UNGROUP -> app.inkloom.settings.CommandCatalog.UNGROUP_LAYERS
            app.inkloom.document.LayerTreeAction.DUPLICATE -> app.inkloom.settings.CommandCatalog.DUPLICATE_LAYER
            app.inkloom.document.LayerTreeAction.DELETE -> app.inkloom.settings.CommandCatalog.DELETE_LAYER
        })
        onLayerTreeRequested(action, layerId, selectedIds)
    }

    var onSelectionLayerTransferRequested: (Boolean) -> Unit = {}
    var selectionLayerTransferPending: Boolean = false
    private fun rejectRetainedObjectPixelEdit(): Boolean {
        val objects = layerElementBitmaps[activeLayerId] ?: return false
        if (!objects.hasContent) return false
        onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
            "此图层包含独立图片或对象，暂不支持与像素选区一起变换或转移；请使用对象的变换工具"
        else "This layer contains separate images or objects. Combined pixel-selection transforms and transfers are not supported; use the object's transform tool.")
        return true
    }

    fun requestSelectionLayerTransfer(cut: Boolean) {
        if (cut && rejectLayerContentEdit()) return
        if (rejectRetainedObjectPixelEdit()) return
        commitSelectionContour()
        finishSelectionColorFill(true)
        finishSelectionTransform(true)
        if (selectionLayerTransferPending) return
        if (!hasSelection() || rasterTileSurfaceFor(activeLayerId) == null || (cut && activeLayerId in protectedLayerIds)) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "请先选取可编辑绘画图层上的内容" else "Select content on an editable paint layer first")
            return
        }
        onSelectionLayerTransferRequested(cut)
    }
    internal fun prepareSelectionLayerTransfer(cut: Boolean): app.inkloom.engine.v5.tools.SelectionLayerTransfer? {
        if (cut && rejectLayerContentEdit()) return null
        awaitRasterIdle()
        val source = rasterTileSurfaceFor(activeLayerId) ?: return null
        val mask = selectionMaskForRasterTools() ?: return null
        return app.inkloom.engine.v5.tools.SelectionLayerTransfer.create(source, mask, cut)
    }
    internal fun isBoundToSelectionPage(documentId: String, pageId: String): Boolean =
        documentSelectionState?.key == app.inkloom.engine.v5.selection.DocumentPageKey(documentId, pageId)
    internal fun refreshSelectionTransferPixels() { invalidateLayerComposition(); invalidate() }

    fun copySelectionToClipboard(): Boolean {
        finishSelectionTransform(apply = true)
        val selection = selectionMaskForRasterTools()
        val rasterSurface = rasterTileSurfaceFor(activeLayerId)
        if (selection != null && rasterSurface != null) {
            RasterSelectionContent.copy(rasterSurface.snapshot(), selection)?.let { copied ->
                rasterSelectionClipboard = copied
                TransparentImageClipboard.publish(context, copied)
                return true
            }
        }
        return false
    }

    /**
     * The lassoed handwriting on the active layer for text recognition: its coverage cropped to the
     * ink, and the ink's page bounds (fractions of the page). Ink colour is ignored so light ink
     * still reads. Null without a selection or without ink inside it.
     */
    internal fun selectedInkForRecognition(): SelectedInk? {
        commitSelectionContour()
        finishSelectionTransform(apply = true)
        val selection = selectionMaskForRasterTools()?.takeUnless { it.isEmpty } ?: return null
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return null
        awaitRasterIdle()
        val copied = RasterSelectionContent.copy(surface.snapshot(), selection) ?: return null
        val alpha = RasterSelectionContent.alphaPlane(copied)
        val ink = HandwritingImage.inkBounds(alpha, copied.width, copied.height) ?: return null
        val cropped = HandwritingImage.crop(alpha, copied.width, ink)
        val pageWidth = surface.logicalWidth.toFloat().coerceAtLeast(1f)
        val pageHeight = surface.logicalHeight.toFloat().coerceAtLeast(1f)
        return SelectedInk(cropped, ink.width, ink.height, app.inkloom.document.PdfTextBounds(
            (copied.sourceLeft + ink.left) / pageWidth, (copied.sourceTop + ink.top) / pageHeight,
            (copied.sourceLeft + ink.right) / pageWidth, (copied.sourceTop + ink.bottom) / pageHeight), activeLayerId)
    }

    /** The selection's pixels on the active layer, cropped to them, for Register material; null without a selection. */
    internal fun selectedPicture(): Bitmap? {
        finishSelectionTransform(apply = true)
        val selection = selectionMaskForRasterTools()?.takeUnless { it.isEmpty } ?: return null
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return null
        awaitRasterIdle()
        return RasterSelectionContent.copy(surface.snapshot(), selection)?.let(RasterSelectionContent::toBitmap)
    }

    fun cutSelectionToClipboard(): Boolean {
        if (rejectLayerContentEdit()) return false
        finishSelectionTransform(apply = true)
        if (!copySelectionToClipboard()) return false
        deleteSelection()
        return true
    }

    fun pasteSelectionFromClipboard(atViewCenter: Boolean = false, keepSelection: Boolean = false): Boolean {
        if (selectionLayerTransferPending || hasActivePaintContact() || rejectLayerContentEdit()) return false
        if (editingLayerMaskId != null) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请先选中图层内容，再粘贴图片" else "Select layer content before pasting an image")
            return false
        }
        finishSelectionColorFill(true)
        finishSelectionTransform(apply = true)
        awaitRasterIdle()
        val rasterSurface = rasterTileSurfaceFor(activeLayerId) ?: return false
        // Our live native payload is lossless; avoid re-decoding its exported PNG on every paste.
        val capturedClipboard = if (TransparentImageClipboard.ownsPrimaryClip(context) && rasterSelectionClipboard != null)
            rasterSelectionClipboard else TransparentImageClipboard.read(context, rasterSurface.logicalWidth,
                rasterSurface.logicalHeight, rasterSurface.pixelFormat) ?:
                rasterSelectionClipboard.takeIf { TransparentImageClipboard.isEmptyOrUnavailable(context) }
        val rasterClipboard = capturedClipboard?.let { RasterSelectionContent.convert(it, rasterSurface.pixelFormat) }
        if (rasterClipboard != null) {
            val offsetX = (pageModelWidth * .03f).toInt()
            val offsetY = (pageModelHeight * .03f).toInt()
            val position = if (atViewCenter) app.inkloom.document.RasterClipboardPlacement.atViewCenter(
                width.coerceAtLeast(1).toFloat(), height.coerceAtLeast(1).toFloat(),
                rasterSurface.logicalWidth, rasterSurface.logicalHeight, rasterClipboard.width, rasterClipboard.height, viewportState())
                else (rasterClipboard.sourceLeft + offsetX).coerceIn(-rasterClipboard.width + 1, rasterSurface.logicalWidth - 1) to
                    (rasterClipboard.sourceTop + offsetY).coerceIn(-rasterClipboard.height + 1, rasterSurface.logicalHeight - 1)
            val left = position.first; val top = position.second
            val beforeMask = selectionMaskForRasterTools()
            val beforeFeather = selectionFeatherPixels; val beforeBase = selectionFeatherBase
            val edit = RasterSelectionContent.paste(rasterSurface, rasterClipboard, left, top,
                preserveAlpha = activeLayerId in alphaLockedLayers) ?: return false
            val layerId = activeLayerId
            publishRasterSelectionEdit(layerId, rasterSurface, edit.dirtyBounds)
            val pastedSelection = RasterSelectionContent.selectionAt(
                rasterClipboard,
                documentSelectionState?.logicalWidth ?: selectionMaskForRasterTools()?.logicalWidth ?: rasterSurface.logicalWidth,
                documentSelectionState?.logicalHeight ?: selectionMaskForRasterTools()?.logicalHeight ?: rasterSurface.logicalHeight,
                documentSelectionState?.surface()?.tileSize ?: MaskTileSurface.DEFAULT_TILE_SIZE,
                left,
                top,
                rasterSurface.logicalWidth,
                rasterSurface.logicalHeight,
            )
            if (!keepSelection) replaceSelectionFromMask(pastedSelection)
            val afterMask = selectionMaskForRasterTools()
            val afterFeather = if (keepSelection) beforeFeather else 0f; val afterBase = beforeBase.takeIf { keepSelection }
            fun restoreMask(mask: MaskTileSurfaceSnapshot?, feather: Float, base: MaskTileSurfaceSnapshot?) {
                selectionFeatherPixels = feather; selectionFeatherBase = base
                replaceSelectionAlphaMask(mask?.let(SparseAlphaMask::fromSnapshot), resetFeather = false)
            }
            recordExternalEdit(
                undo = {
                    rasterSurface.apply(edit.record, PixelTileSurface.HistoryDirection.UNDO)
                    publishRasterSelectionEdit(layerId, rasterSurface, edit.dirtyBounds)
                    restoreMask(beforeMask, beforeFeather, beforeBase)
                },
                redo = {
                    rasterSurface.apply(edit.record, PixelTileSurface.HistoryDirection.REDO)
                    publishRasterSelectionEdit(layerId, rasterSurface, edit.dirtyBounds)
                    restoreMask(afterMask, afterFeather, afterBase)
                }, dispose = edit.record::close, step = HistoryStep.PASTE,
            )
            return true
        }
        return false
    }

    private fun hasSelection(): Boolean =
        documentSelectionState?.isEmpty == false || isolatedTestSelectionAlphaMask?.isEmpty == false

    /** A short-lived facade only. Production alpha remains owned by [DocumentSelectionState]. */
    private fun currentSelectionAlphaMask(): SparseAlphaMask? = documentSelectionState?.surface()
        ?.let(SparseAlphaMask::fromSurface) ?: isolatedTestSelectionAlphaMask

    fun hasActiveSelection(): Boolean = hasSelection()

    private fun notifySelectionActiveChanged() {
        val active = hasSelection()
        if (lastReportedSelectionActive == active) return
        lastReportedSelectionActive = active
        onSelectionActiveChanged(active)
    }

    private fun composeSelectionAlpha(region: SparseAlphaMask?, mode: SelectionMode) {
        selectionFeatherBase = null
        val operation = when (mode) {
            SelectionMode.REPLACE -> AlphaMaskOperation.REPLACE
            SelectionMode.ADD -> AlphaMaskOperation.ADD
            SelectionMode.SUBTRACT -> AlphaMaskOperation.SUBTRACT
            SelectionMode.INTERSECT -> AlphaMaskOperation.INTERSECT
        }
        val base = currentSelectionAlphaMask()
        val combined = base?.composed(region, operation) ?: when (operation) {
            AlphaMaskOperation.REPLACE, AlphaMaskOperation.ADD -> region
            AlphaMaskOperation.SUBTRACT, AlphaMaskOperation.INTERSECT -> null
        }
        if (region != null && combined !== region) region.close()
        replaceSelectionAlphaMask(combined, resetFeather = mode == SelectionMode.REPLACE)
    }

    /** Takes ownership of [replacement]. */
    private fun replaceSelectionAlphaMask(replacement: SparseAlphaMask?, resetFeather: Boolean) {
        val documentState = documentSelectionState
        if (documentState == null) {
            isolatedTestSelectionAlphaMask?.close()
            isolatedTestSelectionAlphaMask = replacement
        } else {
            if (replacement?.surface !== documentState.surface()) {
                documentState.replaceFrom(replacement?.surface?.snapshot())
            }
            replacement?.close()
        }
        if (resetFeather) selectionFeatherPixels = 0f
        if (resetFeather) selectionFeatherBase = null
        rebuildSelectionDerivedState()
    }

    /**
     * The marching ants follow the selection: worked out from its alpha on [selectionWorker] (a
     * page-wide selection's edges take a while), shown when they land. Until then the previous ants
     * stay; a newer selection supersedes a boundary still being worked out.
     */
    private fun rebuildSelectionDerivedState() {
        selectionBoundaryPreviewMatrix = null
        val base = currentSelectionAlphaMask()
        selectionBoundaryJob?.cancel(false)
        selectionBoundaryJob = null
        if (base == null) {
            selectionBoundaryMask?.close()
            selectionBoundaryMask = null
            selectionBoundaryPageBounds = null
        } else {
            val alpha = base.surface.snapshot()
            val job = java.util.concurrent.FutureTask {
                SparseAlphaMask.fromSnapshot(alpha)?.boundary().let { boundary -> boundary to boundary?.surface?.snapshot()?.nonZeroBounds() }
            }
            selectionBoundaryJob = job
            selectionWorker.execute {
                job.run()
                v5MainHandler.post { if (selectionBoundaryJob === job) landSelectionBoundary(wait = false) }
            }
        }
        notifySelectionActiveChanged()
        invalidate()
    }

    private var selectionBoundaryJob: java.util.concurrent.FutureTask<Pair<SparseAlphaMask?, PixelRect?>>? = null
    @VisibleForTesting internal val selectionMarchingAnts: MaskTileSurfaceSnapshot? get() = selectionBoundaryMask?.surface?.snapshot()
    /** Where the marching ants of a changed selection are worked out. */
    internal var selectionWorker: java.util.concurrent.Executor = selectionBoundaryWorker

    /** Shows the finished marching ants; with [wait], works them out here first if the worker has not. */
    internal fun landSelectionBoundary(wait: Boolean = true) {
        val job = selectionBoundaryJob ?: return
        if (!job.isDone && !wait) return
        job.run()
        val (boundary, bounds) = try { job.get() } catch (failure: java.util.concurrent.ExecutionException) {
            android.util.Log.e("InkloomCanvas", "The selection's marching ants could not be worked out", failure.cause)
            null to null
        }
        selectionBoundaryJob = null
        selectionBoundaryMask?.close()
        selectionBoundaryMask = boundary
        selectionBoundaryPageBounds = bounds
        invalidate()
    }

    /** Authoritative selection sampled by raster tools without an entire-page Bitmap bridge. */
    private fun selectionMaskForRasterTools(): MaskTileSurfaceSnapshot? {
        return documentSelectionState?.snapshot() ?: isolatedTestSelectionAlphaMask?.surface?.snapshot()
    }

    fun selectionMaskSurfaceSnapshot(): MaskTileSurfaceSnapshot? = selectionMaskForRasterTools()

    fun selectLayerContents(
        layerId: String,
        mode: app.inkloom.engine.v5.surface.MaskComposeMode = app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE,
    ): Boolean = selectLayerContents(setOf(layerId), mode)

    fun selectLayerContents(
        layerIds: Set<String>,
        mode: app.inkloom.engine.v5.surface.MaskComposeMode = app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE,
    ): Boolean {
        val state = documentSelectionState ?: return false
        if (width <= 0 || height <= 0) return false
        commitSelectionContour()
        if (mode != app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE && !hasActiveSelection()) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请先创建选区" else "Create a selection first")
            return false
        }
        finishSelectionTransform(apply = true)
        awaitRasterIdle()
        val regions = mutableListOf<PixelRect>()
        fun include(surface: PixelTileSurfaceSnapshot?) {
            surface ?: return
            surface.tileInfo.forEach { tile ->
                val left = tile.key.column * surface.tileSize
                val top = tile.key.row * surface.tileSize
                regions += PixelRect(
                    floor(left.toDouble() * state.logicalWidth / surface.logicalWidth).toInt(),
                    floor(top.toDouble() * state.logicalHeight / surface.logicalHeight).toInt(),
                    ceil(minOf(left + surface.tileSize, surface.logicalWidth).toDouble() * state.logicalWidth / surface.logicalWidth).toInt(),
                    ceil(minOf(top + surface.tileSize, surface.logicalHeight).toDouble() * state.logicalHeight / surface.logicalHeight).toInt(),
                )
            }
        }
        layerIds.forEach { layerId ->
            include(rasterLayerTileSurfaces[layerId]?.snapshot())
            val elements = retainedLayerContent(layerId)
            include(elements?.baseSurface); include(elements?.additionsSurface)
            listOf(elements?.base to elements?.baseSurface, elements?.additions to elements?.additionsSurface).forEach { (bitmap, surface) ->
                if (surface == null && bitmap != null && !bitmap.isRecycled) {
                    NativeRasterOps.alphaBounds(bitmap)?.let { bounds ->
                        regions += PixelRect(
                            floor(bounds.left.toDouble() * state.logicalWidth / bitmap.width).toInt(),
                            floor(bounds.top.toDouble() * state.logicalHeight / bitmap.height).toInt(),
                            ceil(bounds.right.toDouble() * state.logicalWidth / bitmap.width).toInt(),
                            ceil(bounds.bottom.toDouble() * state.logicalHeight / bitmap.height).toInt(),
                        )
                    }
                }
            }
        }
        val mask = LayerContentsSelection.sample(state.logicalWidth, state.logicalHeight, regions) { canvas ->
            canvas.scale(state.logicalWidth.toFloat() / width, state.logicalHeight.toFloat() / height)
            layerIds.forEach { drawV5RawLayerContent(canvas, it, includeElements = true) }
        }
        return loadSavedSelection(mask, mode)
    }

    fun loadSavedSelection(
        snapshot: MaskTileSurfaceSnapshot,
        mode: app.inkloom.engine.v5.surface.MaskComposeMode = app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE,
    ): Boolean {
        val state = documentSelectionState ?: return false
        if (snapshot.logicalWidth != state.logicalWidth || snapshot.logicalHeight != state.logicalHeight) return false
        commitSelectionContour()
        val before = state.snapshot()
        val radius = selectionFeatherPixels
        val base = selectionFeatherBase
        val next = app.inkloom.engine.v5.selection.SavedSelectionComposition.apply(before, snapshot, mode)
        // An empty intersection is a successful edit too. The replacement helper reports
        // whether content remains, not whether the command was applied.
        replaceSelectionFromMask(next)
        recordSelectionHistory(state, before, radius, base)
        return true
    }

    fun replaceSelectionFromMask(mask: MaskTileSurfaceSnapshot?): Boolean {
        finishSelectionTransform(apply = true)
        val documentState = documentSelectionState ?: return false
        // A layer mask made at an older, smaller selection size is stretched to today's.
        val snapshot = mask?.let { app.inkloom.document.SavedSelectionGeometry.resized(it, documentState.logicalWidth, documentState.logicalHeight) }
        documentState.replaceFrom(snapshot)
        selectionFeatherPixels = 0f
        selectionFeatherBase = null
        rebuildSelectionDerivedState()
        return snapshot?.isEmpty == false
    }

    /** Clears [mask] from the editing layer as one undoable edit (enclose and erase, lasso erase). */
    fun eraseMaskFromActiveRaster(mask: MaskTileSurfaceSnapshot): Boolean {
        if (rejectLayerContentEdit()) return false
        val layerId = activeLayerId
        val surface = rasterTileSurfaceFor(layerId)
        if (surface == null || layerId in protectedLayerIds || editingLayerMaskId != null) {
            onPaintCapabilityRejected("Select an unlocked paint layer before erasing")
            return false
        }
        if (lockStopsEraser(layerId)) {
            onPaintCapabilityRejected(lockedEraserMessage() ?: "Transparency is locked on this layer")
            return false
        }
        awaitRasterIdle()
        val edit = RasterSelectionContent.clear(surface, wholePixelMask(mask, surface))
        if (edit == null || edit.record.changedTileCount == 0) {
            edit?.record?.close()
            return false
        }
        val bounds = edit.dirtyBounds
        recordRasterToolTransaction(layerId, surface, edit.record, Rect(bounds.left, bounds.top, bounds.right, bounds.bottom), step = HistoryStep.ERASE)
        return true
    }

    /**
     * On a pixel-art page, [mask] read as whole pixels of [surface]: a pixel is in when the mask covers at
     * least half of it at its centre, so fills and erases never leave soft edges. Elsewhere, [mask] as is.
     */
    private fun wholePixelMask(mask: MaskTileSurfaceSnapshot, surface: PixelTileSurface): MaskTileSurfaceSnapshot {
        if (!pixelArt) return mask
        val w = surface.logicalWidth; val h = surface.logicalHeight
        val inside = app.inkloom.pixel.PixelBrushes.selection(w, h, mask.logicalWidth, mask.logicalHeight, mask::alphaAt)
        val hard = app.inkloom.engine.v5.surface.MaskTileSurface(w, h)
        hard.beginWrite("whole-pixel fill").run {
            for (i in inside.indices) if (inside[i]) setAlpha(i % w, i / w, 255)
            commit().close()
        }
        return hard.snapshot()
    }

    /**
     * Paints what [draw] draws (on a transparent canvas the size of the active layer, with a paint that
     * never anti-aliases) into the layer in the ink colour, as one undoable fill. Pixel-art shapes and text.
     */
    private fun stampHardPixels(perfect: Boolean = false, draw: (Canvas, Paint, Int, Int) -> Unit): Boolean {
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return false
        val w = surface.logicalWidth; val h = surface.logicalHeight
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val paint = Paint().apply { isAntiAlias = false; isFilterBitmap = false; isDither = false; color = Color.WHITE }
            draw(Canvas(bitmap), paint, w, h)
            var pixels = IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) }
            // One-pixel figure lines get the pixel-perfect cleanup the 1 px pencil has: no doubled corner on a step.
            if (perfect) pixels = app.inkloom.pixel.PixelFilters.apply(app.inkloom.pixel.PixelFilters.Kind.CLEAN_JAGGIES, pixels, w, h, null, Color.WHITE, 1)
            if (pixels.none { it ushr 24 >= 128 }) return false
            val mask = app.inkloom.engine.v5.surface.MaskTileSurface(w, h)
            mask.beginWrite("pixel stamp").run {
                pixels.forEachIndexed { i, p -> if (p ushr 24 >= 128) setAlpha(i % w, i / w, 255) }
                commit().close()
            }
            return paintFillIntoActiveRaster(mask.snapshot(), inkColor.toUInt().toLong(), 1f, 0)
        } finally { bitmap.recycle() }
    }

    /** The shape just dragged out, as whole pixels in the brush's pixel width. */
    private fun stampPixelShape() {
        val stroke = app.inkloom.pixel.PixelBrushes.size(gestureBrushSize).toFloat()
        val points = shapeFreeformPoints.toList()
        val start = shapeStart; val end = shapeEnd
        stampHardPixels(perfect = stroke <= 1f) { canvas, paint, w, h ->
            paint.style = Paint.Style.STROKE; paint.strokeWidth = stroke
            if (shapeKind == ShapeKind.FREEFORM) {
                if (points.size < 2) return@stampHardPixels
                canvas.drawPath(Path().apply {
                    moveTo(points.first().x * w, points.first().y * h)
                    points.drop(1).forEach { lineTo(it.x * w, it.y * h) }
                }, paint)
                return@stampHardPixels
            }
            if (start == null || end == null) return@stampHardPixels
            // Corners on pixel centres so outlines stay one even width.
            val left = (minOf(start.x, end.x) * w).toInt() + .5f; val right = (maxOf(start.x, end.x) * w).toInt() + .5f
            val top = (minOf(start.y, end.y) * h).toInt() + .5f; val bottom = (maxOf(start.y, end.y) * h).toInt() + .5f
            val midX = (left + right) / 2f; val midY = (top + bottom) / 2f
            when (shapeKind) {
                ShapeKind.RECTANGLE -> canvas.drawRect(left, top, right, bottom, paint)
                ShapeKind.ELLIPSE -> canvas.drawOval(left, top, right, bottom, paint)
                ShapeKind.TRIANGLE -> canvas.drawPath(Path().apply { moveTo(midX, top); lineTo(right, bottom); lineTo(left, bottom); close() }, paint)
                ShapeKind.DIAMOND -> canvas.drawPath(Path().apply { moveTo(midX, top); lineTo(right, midY); lineTo(midX, bottom); lineTo(left, midY); close() }, paint)
                ShapeKind.LINE -> canvas.drawLine(start.x * w, start.y * h, end.x * w, end.y * h, paint)
                ShapeKind.ARROW -> {
                    val x0 = start.x * w; val y0 = start.y * h; val x1 = end.x * w; val y1 = end.y * h
                    canvas.drawLine(x0, y0, x1, y1, paint)
                    val angle = kotlin.math.atan2(y1 - y0, x1 - x0); val head = maxOf(3f, stroke * 3f)
                    for (turn in listOf(2.6f, -2.6f)) canvas.drawLine(x1, y1, x1 + kotlin.math.cos(angle + turn) * head, y1 + kotlin.math.sin(angle + turn) * head, paint)
                }
                ShapeKind.FREEFORM -> Unit
            }
        }
    }

    /** [text] as hard pixels in the ink colour, top left near (18 %, 20 %) of the picture, a line per line. */
    fun stampPixelText(text: String): Boolean = stampHardPixels { canvas, paint, w, h ->
        paint.style = Paint.Style.FILL
        paint.isSubpixelText = false; paint.isLinearText = false
        paint.typeface = android.graphics.Typeface.MONOSPACE
        paint.textSize = (h / 8f).coerceIn(6f, 48f)
        var y = h * .2f + paint.textSize
        text.lines().forEach { line -> canvas.drawText(line, w * .18f, y, paint); y += paint.textSize * 1.15f }
    }

    /** The active layer's pixels (straight ARGB) with its width and height, for the tileset. */
    /** The pen's pixel brush on pixel pages, its dither level, and the brush made from a selection. */
    internal var pixelBrush: app.inkloom.settings.PixelBrushMode = app.inkloom.settings.PixelBrushMode.PENCIL
        set(value) {
            // Choosing From selection makes the brush from what is selected on the editing layer now.
            if (value == app.inkloom.settings.PixelBrushMode.SELECTION && field != value) captureBrushPattern()
            field = value
        }
    internal var pixelDither: app.inkloom.pixel.DitherLevel = app.inkloom.pixel.DitherLevel.HALF
    internal var pixelPattern: app.inkloom.pixel.BrushPattern? = null

    /** The selected pixels of the editing layer, cut to their bounds (at most 64 px a side), as the pen's brush. */
    internal fun captureBrushPattern(): Boolean {
        val (pixels, w, h) = activeLayerPixels() ?: return false
        val selection = selectionMaskForRasterTools()?.takeUnless { it.isEmpty } ?: return false
        val mask = app.inkloom.pixel.PixelBrushes.selection(w, h, selection.logicalWidth, selection.logicalHeight, selection::alphaAt)
        pixelPattern = app.inkloom.pixel.BrushPattern.from(pixels, w, h) { x, y -> mask[y * w + x] } ?: return false
        return true
    }

    internal fun activeLayerPixels(): Triple<IntArray, Int, Int>? = rasterTileSurfaceFor(activeLayerId.also { finishPendingFill() })?.snapshot()?.let {
        Triple(app.inkloom.pixel.PixelSurfaces.straight(it), it.logicalWidth, it.logicalHeight)
    }

    /** The tile stamp: tile size and its pixels (straight ARGB); while set, a contact places it in each cell it touches. */
    internal var tileStamp: Pair<Int, IntArray>? = null
    private val tileStampCells = LinkedHashSet<Pair<Int, Int>>()
    private var tileStampContact = false

    /** One pen (or finger, when fingers draw) contact with the tile stamp: the touched cells get the tile on lift. */
    private fun handleTileStamp(event: MotionEvent): Boolean {
        val (size, tile) = tileStamp ?: return false
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return false
        if (event.pointerCount > 1) { tileStampContact = false; tileStampCells.clear(); return false }
        val type = event.getToolType(0)
        if (type != MotionEvent.TOOL_TYPE_STYLUS && !(type == MotionEvent.TOOL_TYPE_FINGER && fingerDrawingEnabled)) return false
        fun cellAt(): Pair<Int, Int> {
            val (x, y) = canvasPoint(event, 0)
            val px = (x / width.coerceAtLeast(1) * surface.logicalWidth).toInt().coerceIn(0, surface.logicalWidth - 1)
            val py = (y / height.coerceAtLeast(1) * surface.logicalHeight).toInt().coerceIn(0, surface.logicalHeight - 1)
            return px / size to py / size
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { tileStampContact = true; tileStampCells.clear(); tileStampCells += cellAt() }
            MotionEvent.ACTION_MOVE -> if (tileStampContact) tileStampCells += cellAt()
            MotionEvent.ACTION_UP -> if (tileStampContact) {
                tileStampCells += cellAt(); tileStampContact = false
                writeTileCells(tileStampCells.toList(), size, tile); tileStampCells.clear()
            }
            MotionEvent.ACTION_CANCEL -> { tileStampContact = false; tileStampCells.clear() }
        }
        return true
    }

    /**
     * Replaces each cell (column, row) of [size]-pixel tiles on the active layer with [tile] (straight
     * ARGB, transparent pixels included), or clears it when [tile] is null, as one undoable step.
     */
    fun writeTileCells(cells: Collection<Pair<Int, Int>>, size: Int, tile: IntArray?): Boolean {
        if (cells.isEmpty() || rejectLayerContentEdit()) return false
        val layerId = activeLayerId
        val surface = rasterTileSurfaceFor(layerId) ?: return false
        if (layerId in protectedLayerIds || editingLayerMaskId != null) { onPaintCapabilityRejected("Select an unlocked paint layer before placing tiles"); return false }
        awaitRasterIdle()
        val w = surface.logicalWidth; val h = surface.logicalHeight
        var left = w; var top = h; var right = 0; var bottom = 0
        val record = surface.beginWrite("tile stamp").run {
            cells.forEach { (column, row) ->
                for (i in 0 until size * size) {
                    val x = column * size + i % size; val y = row * size + i / size
                    if (x !in 0 until w || y !in 0 until h) continue
                    val p = tile?.get(i) ?: 0; val a = p ushr 24
                    setPixel(x, y, if (a == 0) 0 else if (a == 255) p else (a shl 24) or ((p ushr 16 and 255) * a / 255 shl 16) or
                        ((p ushr 8 and 255) * a / 255 shl 8) or ((p and 255) * a / 255))
                    left = minOf(left, x); top = minOf(top, y); right = maxOf(right, x + 1); bottom = maxOf(bottom, y + 1)
                }
            }
            commit()
        }
        if (right <= left) { record.close(); return false }
        recordRasterToolTransaction(layerId, surface, record, Rect(left, top, right, bottom), step = HistoryStep.STROKE)
        invalidate()
        return true
    }

    /**
     * Contour line paint at the touch: the closed area of the drawn lines under it shades from each
     * contour to the next in their colours, painted into the editing layer as one undo step.
     */
    private fun paintContourLines(normalizedX: Float, normalizedY: Float) {
        val layerId = activeLayerId
        val surface = rasterTileSurfaceFor(layerId) ?: return onPaintCapabilityRejected("Select a paint layer first")
        if (rejectLayerContentEdit()) return
        if (layerId in protectedLayerIds || editingLayerMaskId != null) return onPaintCapabilityRejected("Select an unlocked paint layer before filling")
        val contour = ActiveCanvasPreferences.value.contour
        val pageWidth = surface.logicalWidth; val pageHeight = surface.logicalHeight
        val previousReference = referenceTargetOverride
        referenceTargetOverride = referenceTargetOverride ?: contour.refer
        val result = try {
            // Canvas pixels: the page's lines and areas on bit planes, the touched area shaded on a crop.
            val lean = leanContourPaint(pageWidth, pageHeight, (normalizedX * pageWidth).toInt().coerceIn(0, pageWidth - 1),
                (normalizedY * pageHeight).toInt().coerceIn(0, pageHeight - 1), contour.options(1f))
            when (lean) {
                is app.inkloom.engine.v5.fill.LeanContourPaint.Outcome.Painted -> lean.result
                app.inkloom.engine.v5.fill.LeanContourPaint.Outcome.Nothing -> null
                // An area too large for the working budget: the whole page on a coarser copy.
                app.inkloom.engine.v5.fill.LeanContourPaint.Outcome.TooLarge -> {
                    val (sampleWidth, sampleHeight) = regionToolSample(1f, 1f, 0, CONTOUR_BYTES_PER_PIXEL) ?: return
                    val pixels = referenceRegion(sampleWidth, sampleHeight, 0, 0, sampleWidth, sampleHeight, includePaper = false)
                    app.inkloom.engine.v5.fill.ContourLinePaint.paint(pixels, sampleWidth, sampleHeight,
                        (normalizedX * sampleWidth).toInt().coerceIn(0, sampleWidth - 1), (normalizedY * sampleHeight).toInt().coerceIn(0, sampleHeight - 1),
                        contour.options(sampleWidth / pageWidth.coerceAtLeast(1).toFloat()))
                }
            }
        } finally { referenceTargetOverride = previousReference }
            ?: return onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请在闭合的轮廓线内点按" else "Tap inside an area closed by contour lines")
        awaitRasterIdle()
        val edit = RasterGradientPaint.paintColors(surface, result, gradientBlendMode, selectionMaskForRasterTools(), layerId in alphaLockedLayers)
        if (edit == null || edit.record.changedTileCount == 0) { edit?.record?.close(); return }
        val bounds = edit.dirtyBounds
        recordRasterToolTransaction(layerId, surface, edit.record, Rect(bounds.left, bounds.top, bounds.right, bounds.bottom), step = HistoryStep.GRADIENT)
        invalidate()
    }

    /** Contour line paint in page pixels, the reference drawn in bands; [LeanContourPaint.Outcome.TooLarge] past the budget. */
    private fun leanContourPaint(pageWidth: Int, pageHeight: Int, seedX: Int, seedY: Int,
                                 options: app.inkloom.engine.v5.fill.ContourPaintOptions): app.inkloom.engine.v5.fill.LeanContourPaint.Outcome {
        var band: Bitmap? = null
        fun bandOf(width: Int, rows: Int): Bitmap = band?.takeIf { it.width == width && it.height >= rows }
            ?: Bitmap.createBitmap(width, rows, Bitmap.Config.ARGB_8888).also { band?.recycle(); band = it }
        try {
            return ReferenceParts(pageWidth, pageHeight, includePaper = false).use { parts ->
                app.inkloom.engine.v5.fill.LeanContourPaint.paint(pageWidth, pageHeight, { top, count, into ->
                    val bitmap = bandOf(pageWidth, count)
                    bitmap.eraseColor(Color.TRANSPARENT)
                    parts.draw(bitmap, 0, top)
                    bitmap.getPixels(into, 0, pageWidth, 0, 0, pageWidth, count)
                }, { left, top, width, height ->
                    val pixels = IntArray(width * height)
                    val bitmap = bandOf(width, minOf(height, app.inkloom.engine.v5.fill.PageFill.BAND_ROWS))
                    var row = 0
                    while (row < height) {
                        val rows = minOf(bitmap.height, height - row)
                        bitmap.eraseColor(Color.TRANSPARENT)
                        parts.draw(bitmap, left, top + row)
                        bitmap.getPixels(pixels, row * width, width, 0, 0, width, rows)
                        row += rows
                    }
                    pixels
                }, seedX, seedY, options, app.inkloom.engine.v5.fill.PageFill.BUDGET_BYTES)
            }
        } finally {
            band?.recycle()
        }
    }

    /** A gradient with a blending mode is painted into the raster layer; false leaves it to the element path. */
    private fun paintGradientIntoActiveRaster(startX: Float, startY: Float, endX: Float, endY: Float): Boolean {
        val transparentInk = app.inkloom.color.TransparentInk.isTransparent(inkColor)
        if (gradientBlendMode == app.inkloom.brushpresetv5.BrushBlendMode.NORMAL && !transparentInk) return false
        val layerId = activeLayerId
        val surface = rasterTileSurfaceFor(layerId) ?: return false
        if (rejectLayerContentEdit()) return true
        if (layerId in protectedLayerIds || editingLayerMaskId != null) {
            onPaintCapabilityRejected("Select an unlocked paint layer before filling")
            return true
        }
        if (transparentInk && layerId in alphaLockedLayers) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "请先关闭锁定透明度" else "Unlock transparency first")
            return true
        }
        awaitRasterIdle()
        val width = surface.logicalWidth.toFloat()
        val height = surface.logicalHeight.toFloat()
        val edit = RasterGradientPaint.paint(surface, gradientDefinition.normalized(), startX * width, startY * height,
            endX * width, endY * height, gradientBlendMode, app.inkloom.settings.GradientExtras.selection(selectionMaskForRasterTools(), ActiveCanvasPreferences.value.gradient.antiAlias), layerId in alphaLockedLayers,
            replace = transparentInk)
        if (edit == null || edit.record.changedTileCount == 0) {
            edit?.record?.close()
            return true
        }
        val bounds = edit.dirtyBounds
        recordRasterToolTransaction(layerId, surface, edit.record, Rect(bounds.left, bounds.top, bounds.right, bounds.bottom), step = HistoryStep.GRADIENT)
        return true
    }

    fun paintFillIntoActiveRaster(mask: MaskTileSurfaceSnapshot, colorArgb: Long, opacity: Float, edgeUnderpaintPixels: Int): Boolean {
        // A fill in the transparent drawing colour clears the region.
        if (app.inkloom.color.TransparentInk.isTransparent(colorArgb.toInt())) return eraseMaskFromActiveRaster(mask)
        if (rejectLayerContentEdit()) return false
        val layerId = activeLayerId
        val surface = rasterTileSurfaceFor(layerId)
        if (surface == null || layerId in protectedLayerIds || editingLayerMaskId != null) {
            onPaintCapabilityRejected("Select an unlocked paint layer before filling")
            return false
        }
        // The fill command follows any queued pen-up on the single stroke owner.
        awaitRasterIdle()
        val edit = RasterSelectionContent.fill(surface, wholePixelMask(mask, surface), colorArgb.toInt(), opacity,
            edgeUnderpaintPixels = if (hasActiveSelection() || pixelArt) 0 else edgeUnderpaintPixels,
            preserveAlpha = layerId in alphaLockedLayers, blendMode = activeFillBlendMode)
        if (edit == null || edit.record.changedTileCount == 0) {
            edit?.record?.close()
            onPaintCapabilityRejected("The fill made no change to the editable pixels")
            return false
        }
        val bounds = edit.dirtyBounds
        recordRasterToolTransaction(layerId, surface, edit.record, Rect(bounds.left, bounds.top, bounds.right, bounds.bottom), step = HistoryStep.FILL)
        return true
    }

    private data class SelectionColorFillDraft(
        val layerId: String, val surface: PixelTileSurface,
        var edit: app.inkloom.engine.v5.surface.RasterSelectionEdit? = null,
    )
    private var selectionColorFillDraft: SelectionColorFillDraft? = null
    var selectionColorFillEnabled: Boolean = false
        private set

    fun setSelectionColorFill(enabled: Boolean): Boolean {
        if (!enabled) { finishSelectionColorFill(true); selectionColorFillEnabled = false; return true }
        if (rejectLayerContentEdit()) return false
        if (activeLayerId in protectedLayerIds || editingLayerMaskId != null || rasterTileSurfaceFor(activeLayerId) == null) {
            onPaintCapabilityRejected("Select an unlocked paint layer before filling")
            return false
        }
        selectionColorFillEnabled = true
        if (hasSelection()) updateSelectionColorFill()
        return true
    }

    private fun updateSelectionColorFill() {
        if (!selectionColorFillEnabled || tool != EditorTool.SELECT) return
        val mask = selectionMaskForRasterTools()?.takeUnless { it.isEmpty }
        if (mask == null) { finishSelectionColorFill(false); return }
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return
        if (layerContentRejection() != null || editingLayerMaskId != null) return
        awaitRasterIdle()
        if (selectionColorFillDraft?.surface?.let { it !== surface } == true) finishSelectionColorFill(true)
        val draft = selectionColorFillDraft ?: SelectionColorFillDraft(activeLayerId, surface).also { selectionColorFillDraft = it }
        val previousBounds = draft.edit?.dirtyBounds
        draft.edit?.let { surface.apply(it.record, PixelTileSurface.HistoryDirection.UNDO); it.record.close() }
        val alphaLocked = activeLayerId in alphaLockedLayers
        draft.edit = when {
            !app.inkloom.color.TransparentInk.isTransparent(inkColor) ->
                RasterSelectionContent.fill(surface, mask, inkColor, inkOpacity, preserveAlpha = alphaLocked)
            alphaLocked -> null
            else -> RasterSelectionContent.clear(surface, wholePixelMask(mask, surface))
        }
        val dirty = draft.edit?.dirtyBounds?.let { previousBounds?.union(it) ?: it } ?: previousBounds
        if (dirty != null) invalidateV5Damage(surface, dirty)
        invalidate()
    }

    fun finishSelectionColorFill(apply: Boolean) {
        val draft = selectionColorFillDraft ?: return
        selectionColorFillDraft = null
        draft.edit?.let { edit ->
            if (apply && edit.record.changedTileCount > 0) {
                recordRasterToolTransaction(draft.layerId, draft.surface, edit.record,
                    Rect(edit.dirtyBounds.left, edit.dirtyBounds.top, edit.dirtyBounds.right, edit.dirtyBounds.bottom), step = HistoryStep.FILL)
            } else {
                draft.surface.apply(edit.record, PixelTileSurface.HistoryDirection.UNDO)
                edit.record.close()
                invalidateV5Damage(draft.surface, edit.dirtyBounds)
            }
        }
    }

    internal var onSelectionStrokeRequested: ((SelectionStrokeRequest) -> Unit)? = null

    /** The worker creates coverage; the existing raster fill owner commits one paint history item. */
    fun strokeSelection(widthPixels: Float, placement: app.inkloom.engine.v5.selection.SelectionStrokePlacement,
        colorArgb: Int = inkColor, opacity: Float = inkOpacity): Boolean {
        if (selectionLayerTransferPending || hasActivePaintContact() || rejectLayerContentEdit()) return false
        if (!widthPixels.isFinite() || widthPixels <= 0f || widthPixels > 256f ||
            !opacity.isFinite() || opacity <= 0f || opacity > 1f || colorArgb ushr 24 == 0) return false
        if (editingLayerMaskId != null || rasterTileSurfaceFor(activeLayerId) == null) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请选择像素图层内容，再为选区描边" else "Select raster layer content before stroking a selection")
            return false
        }
        commitSelectionContour()
        finishSelectionColorFill(true)
        finishSelectionTransform(true)
        val selection = selectionMaskForRasterTools()?.takeUnless { it.isEmpty } ?: return false
        val callback = onSelectionStrokeRequested ?: return false
        val raster = rasterTileSurfaceFor(activeLayerId) ?: return false
        callback(SelectionStrokeRequest(selection, raster.logicalWidth, raster.logicalHeight,
            widthPixels, placement, colorArgb, opacity))
        return true
    }

    fun fillSelection(): Boolean {
        PerformedCommands.report(app.inkloom.settings.CommandCatalog.FILL_SELECTION)
        return fillSelectionWith(inkColor, inkOpacity)
    }

    /** Fills the selection on the editing layer with [color] at [opacity]; false without a selection. */
    fun fillSelectionWith(color: Int, opacity: Float = 1f): Boolean {
        finishSelectionTransform(apply = true)
        val mask = selectionMaskForRasterTools() ?: return false
        val callback = onSparseFillCommitted ?: return false
        callback(mask, color.toUInt().toLong(), opacity, 0)
        return true
    }

    /**
     * Clears only View-owned selection affordances. Document selection alpha belongs to
     * [DocumentSelectionRuntime] and must survive page switches, recomposition and View detach.
     */
    private fun resetSelectionViewBinding(clearReselect: Boolean, unbindDocument: Boolean) {
        isolatedTestSelectionAlphaMask?.close(); isolatedTestSelectionAlphaMask = null
        selectionBoundaryJob?.cancel(false); selectionBoundaryJob = null
        selectionBoundaryMask?.close(); selectionBoundaryMask = null; selectionBoundaryPageBounds = null
        selectionFeatherPixels = 0f
        clearLassoInput()


        if (clearReselect) {
            isolatedTestLastDeselectedAlphaMask?.close(); isolatedTestLastDeselectedAlphaMask = null
            lastDeselectedFeatherPixels = 0f
        }
        if (unbindDocument) documentSelectionState = null else rebuildSelectionDerivedState()
        if (unbindDocument) {
            notifySelectionActiveChanged()
            invalidate()
        }
    }

    /** Select all: the whole page, or only [area] (page pixels), as on an infinite page where the drawing is the work. */
    fun selectAllEditableStrokes(area: PixelRect? = null): Boolean {
        finishSelectionTransform(apply = true)
        val selectionState = documentSelectionState
        val beforeAlpha = selectionState?.snapshot()
        replaceSelectionAlphaMask(area?.let { SparseAlphaMask.rectangle(pageModelWidth, pageModelHeight, it) }
            ?: SparseAlphaMask.full(pageModelWidth, pageModelHeight), resetFeather = true)
        recordSelectionHistory(selectionState, beforeAlpha)
        invalidate()
        return hasSelection()
    }

    /** Selects every editable stroke that is not currently selected. */
    fun invertSelection(): Boolean {
        PerformedCommands.report(app.inkloom.settings.CommandCatalog.INVERT_SELECTION)
        finishSelectionTransform(apply = true)
        val selectionState = documentSelectionState
        val beforeAlpha = selectionState?.snapshot()
        val invertedAlpha = currentSelectionAlphaMask()?.inverted() ?: run {
            SparseAlphaMask.full(pageModelWidth, pageModelHeight) ?: return false
        }
        replaceSelectionAlphaMask(invertedAlpha, resetFeather = false)
        clearLassoInput()

        selectionFeatherBase = null
        recordSelectionHistory(selectionState, beforeAlpha)
        invalidate()
        return hasSelection()
    }

    /** Why the editing layer cannot be transformed; a folder can, with the layers inside it. */
    private fun transformTargetRejection(): app.inkloom.document.LayerEditingTarget.Rejection? {
        val layers = boundDocumentLayers
        if (editingLayerMaskId == activeLayerId || layers == null) return currentPaintTargetRejection(allowVector = true)
        return app.inkloom.document.LayerEditingTarget.transformRejection(layers, activeLayerId)
    }

    /** The editing folder's layers with pixels, all the way down; empty for a layer that is not a folder. */
    private fun folderTransformLayers(): List<String> {
        val layers = boundDocumentLayers ?: return emptyList()
        if (layers.firstOrNull { it.id == activeLayerId }?.role != app.inkloom.document.LayerRole.FOLDER) return emptyList()
        return layers.filter { layer -> app.inkloom.document.LayerHierarchy.ancestors(layers, layer).any { it.id == activeLayerId } }
            .map { it.id }.filter { it !in protectedLayerIds && rasterTileSurfaceFor(it) != null }
    }

    private fun validateRasterSelectionTransform(): Boolean {
        transformTargetRejection()?.let { reportLayerEditRejection(it); return false }
        val surface = rasterTileSurfaceFor(activeLayerId) ?: folderTransformLayers().firstNotNullOfOrNull(::rasterTileSurfaceFor)
        val mask = editingLayerMaskId?.let(layerMaskSurfaces::get)
        val rejection = when {
            activeLayerId in protectedLayerIds -> "Unlock the active layer before transforming its selection"
            surface == null && mask == null -> "Select editable layer or mask content before transforming"
            else -> null
        }
        if (rejection != null) { onPaintCapabilityRejected(rejection); return false }
        return true
    }

    /**
     * Begin one reversible transform, retaining native source pixels until Apply or Cancel. With
     * [toContent] its box is what is drawn inside the selection, and nothing opens where that is nothing.
     */
    fun enterFreeTransform(toContent: Boolean = false): Boolean {
        commitSelectionContour()
        finishSelectionColorFill(true)
        if (selectionCanvasTransform != null) return true
        // With nothing selected the whole layer (or folder) is transformed, its box around what is drawn.
        val wholeLayer = !hasSelection()
        val selection = if (toContent && !wholeLayer) selectionMaskForRasterTools() else null
        val held = selection?.let { mask -> rasterTileSurfaceFor(activeLayerId)?.snapshot()?.let { app.inkloom.engine.v5.tools.selectedContentBounds(it, mask) } }
        // Objects on the layer have no pixels of their own to box: the selection's own box stays.
        if (selection != null && held == null && layerElementBitmaps[activeLayerId] == null) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "选区中没有可以剪切的图像。" else "Nothing in the selection to move.")
            return false
        }
        if (!validateRasterSelectionTransform()) return false
        if (!beginRasterSelectionTransform(wholeLayer)) return false
        rasterSelectionTransformSessions.values.forEach { it.keepOriginal = transformKeepsOriginal }
        val transformWidth = rasterSelectionTransformWidth.takeIf { it > 0 } ?: return false
        val transformHeight = rasterSelectionTransformHeight.takeIf { it > 0 } ?: return false
        val original = if (wholeLayer) {
            val drawn = rasterSelectionTransformSessions.keys.mapNotNull { id ->
                rasterTileSurfaceFor(id)?.snapshot()?.let { app.inkloom.engine.v5.tools.selectionContentBounds(it) }
            }.reduceOrNull { a, b -> a.union(b) }
            if (drawn == null) {
                cancelRasterSelectionTransform()
                onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "图层上没有可变换的内容" else "Nothing on the layer to transform")
                return false
            }
            app.inkloom.engine.v5.tools.SelectionTransformPose((drawn.left + drawn.right) / 2f, (drawn.top + drawn.bottom) / 2f,
                drawn.width.toFloat(), drawn.height.toFloat())
        } else if (held != null) {
            app.inkloom.engine.v5.tools.SelectionTransformPose((held.left + held.right) / 2f, (held.top + held.bottom) / 2f,
                held.width.toFloat(), held.height.toFloat())
        } else {
            val bounds = requireNotNull(selectionBounds())
            // Whole pixels stay whole, so flips and quarter turns land pixel on pixel.
            fun pixel(value: Float) = kotlin.math.round(value).takeIf { kotlin.math.abs(it - value) < 1e-3f } ?: value
            val left = pixel(bounds.left * transformWidth); val top = pixel(bounds.top * transformHeight)
            val right = pixel(bounds.right * transformWidth); val bottom = pixel(bounds.bottom * transformHeight)
            app.inkloom.engine.v5.tools.SelectionTransformPose((left + right) / 2f, (top + bottom) / 2f, right - left, bottom - top)
        }
        selectionCanvasTransform = SelectionCanvasTransform(original, transformWidth, transformHeight,
            resources.displayMetrics.density, changed = { pose ->
            runCatching { updateRasterSelectionTransform(pose.rasterMappingFrom(original, transformOverlap)) }.onFailure {
                finishSelectionTransform(apply = false)
                onPaintCapabilityRejected("Unable to transform this selection: ${it.message.orEmpty()}")
            }
            onSelectionTransformChanged(selectionTransformUiState)
        }, rejected = { onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "请勿交叉或重合变换角点" else "Keep the four transform corners convex and apart") },
            pivotChanged = { onSelectionTransformChanged(selectionTransformUiState); invalidate() })
        selectionCanvasTransform?.handleDp = handleSizeDp
        selectionCanvasTransform?.let {
            it.snap = ActiveCanvasPreferences.value.moveSnap; it.canvasHasEdges = !infinitePage
            it.layerBoxes = lazy(LazyThreadSafetyMode.NONE, ::otherLayerBoxes)
        }
        tool = EditorTool.SELECT
        onSelectionTransformChanged(selectionTransformUiState)
        invalidate()
        return true
    }

    /** Where a mesh or lattice folds over itself: the folded-over part alone, or both parts. */
    var transformOverlap = app.inkloom.engine.v5.tools.SelectionOverlap.COVER
        set(value) {
            if (field == value) return
            field = value
            val draft = selectionCanvasTransform ?: return
            runCatching { updateRasterSelectionTransform(draft.pose.rasterMappingFrom(draft.original, value)) }
            invalidate()
        }

    /**
     * Whether lines keep their width through the transform just finished. With the Object tool its own
     * Change line width with scale decides, otherwise the transform panel's Keep line width.
     */
    private fun transformKeepsLineWidth(): Boolean = ActiveCanvasPreferences.value.let {
        if (objectToolActive()) !it.objectTool.changeLineWidth else it.transform.keepLineWidth
    }

    internal fun setSelectionTransformMode(mode: app.inkloom.engine.v5.tools.SelectionTransformMode) {
        selectionCanvasTransform?.changeMode(mode, ActiveCanvasPreferences.value.transform.divisions)
        onSelectionTransformChanged(selectionTransformUiState)
        invalidate()
    }

    /** Turn only the frame: the box turns round the picture instead of with it. */
    internal fun setSelectionTransformFrameOnly(only: Boolean) {
        selectionCanvasTransform?.frameOnly = only
        onSelectionTransformChanged(selectionTransformUiState)
    }

    internal fun setSelectionTransformGeometry(x: Float, y: Float, width: Float, height: Float, angle: Float) {
        selectionCanvasTransform?.setGeometry(x, y, width, height, angle)
    }

    /** Transform's Scale ratio (percent) and Rotation angle fields, about the reference point. */
    internal fun setSelectionTransformScale(widthPercent: Float, heightPercent: Float, angle: Float) {
        selectionCanvasTransform?.setScale(widthPercent, heightPercent, angle)
    }

    /** Keep original image; it stays on for later transforms until turned off. */
    private var transformKeepsOriginal = false

    internal fun setSelectionTransformKeepOriginal(keep: Boolean) {
        transformKeepsOriginal = keep
        val draft = selectionCanvasTransform ?: return
        rasterSelectionTransformSessions.values.forEach { it.keepOriginal = keep }
        runCatching { updateRasterSelectionTransform(draft.pose.rasterMappingFrom(draft.original, transformOverlap)) }
        onSelectionTransformChanged(selectionTransformUiState)
        invalidate()
    }

    internal fun resetSelectionTransformPivot() { selectionCanvasTransform?.resetPivot() }

    internal fun setSelectionPivotEditing(enabled: Boolean) {
        selectionCanvasTransform?.pivotEditing = enabled
        onSelectionTransformChanged(selectionTransformUiState)
    }

    internal fun skewSelectionBy(horizontalPixels: Float, verticalPixels: Float) {
        if (selectionCanvasTransform?.skewBy(horizontalPixels, verticalPixels) != true)
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "歪斜数值无效或变形会交叉" else "Invalid skew or crossing corners")
    }

    internal fun setSelectionMeshDensity(columns: Int, rows: Int) {
        selectionCanvasTransform?.setMeshDensity(columns, rows)
        onSelectionTransformChanged(selectionTransformUiState)
        invalidate()
    }

    internal fun clearSelectionPuppetPins() {
        selectionCanvasTransform?.clearPuppetPins()
        onSelectionTransformChanged(selectionTransformUiState)
        invalidate()
    }

    private fun selectionTransformLayerBounds(layerId: String): PixelRect? {
        val surface = rasterTileSurfaceFor(layerId) ?: return null
        val selection = rasterSelectionTransformOriginalMask ?: selectionMaskForRasterTools()
        val selectedPixels = app.inkloom.engine.v5.tools.selectionContentBounds(surface.snapshot())
            ?.let { content ->
                selection?.let { mask ->
                    RasterSelectionContent.selectionBoundsInPixels(mask, surface.logicalWidth, surface.logicalHeight)
                        ?.let(content::intersect)
                } ?: content
            }
            ?.takeUnless(PixelRect::isEmpty)
        val draftSource = mixedSelectionDrafts[layerId]?.source
        val structured = if (!alignToTextPixels && draftSource?.elements?.any { it is PageElement.Text } == true)
            TransformedVectors.frameBounds(draftSource.elements, surface.logicalWidth / pageModelWidth.coerceAtLeast(1f),
                surface.logicalHeight / pageModelHeight.coerceAtLeast(1f), pageModelWidth, pageModelHeight, vectorPageCrop)
        else draftSource?.bitmap
            ?.takeUnless(Bitmap::isRecycled)
            ?.let(NativeRasterOps::alphaBounds)
            ?.let { PixelRect(it.left, it.top, it.right, it.bottom) }
        if (alignToVectorPaths) vectorTransformSources[layerId]?.let { (content, selected) ->
            TransformedVectors.pathBounds(content, selected, vectorFrame(surface))?.let { paths -> return structured?.union(paths) ?: paths }
        }
        return when {
            selectedPixels == null -> structured
            structured == null -> selectedPixels
            else -> selectedPixels.union(structured)
        }
    }

    internal fun setSelectionAlignmentReference(reference: SelectionAlignmentReference) {
        alignmentReference = if (reference == SelectionAlignmentReference.ACTIVE_LAYER && rasterSelectionTransformSessions.size < 2)
            SelectionAlignmentReference.CANVAS else reference
        onSelectionTransformChanged(selectionTransformUiState)
    }

    private fun resolvedAlignmentReference(): SelectionAlignmentReference = when (alignmentReference) {
        SelectionAlignmentReference.AUTO -> when {
            rasterSelectionTransformSessions.size >= 2 -> SelectionAlignmentReference.ACTIVE_LAYER
            canvasGuideState.alignmentGuidesEnabled -> SelectionAlignmentReference.GUIDES
            else -> SelectionAlignmentReference.CANVAS
        }
        else -> alignmentReference
    }

    internal fun distributeSelectionLayers(horizontal: Boolean, equalGap: Boolean = false) =
        distributeSelectionLayers(horizontal, if (equalGap)
            app.inkloom.engine.v5.tools.SelectionDistributionMode.EQUAL_GAP
        else app.inkloom.engine.v5.tools.SelectionDistributionMode.CENTER)

    internal fun distributeSelectionLayers(horizontal: Boolean,
                                            mode: app.inkloom.engine.v5.tools.SelectionDistributionMode) {
        val ordered = rasterSelectionTransformSessions.keys.mapNotNull { layerId ->
            selectionTransformLayerBounds(layerId)?.let { layerId to it }
        }.sortedBy { (_, bounds) -> when (mode) {
            app.inkloom.engine.v5.tools.SelectionDistributionMode.START_EDGE,
            app.inkloom.engine.v5.tools.SelectionDistributionMode.EQUAL_GAP ->
                if (horizontal) bounds.left.toFloat() else bounds.top.toFloat()
            app.inkloom.engine.v5.tools.SelectionDistributionMode.CENTER ->
                if (horizontal) (bounds.left + bounds.right) / 2f else (bounds.top + bounds.bottom) / 2f
            app.inkloom.engine.v5.tools.SelectionDistributionMode.END_EDGE ->
                if (horizontal) bounds.right.toFloat() else bounds.bottom.toFloat()
        } }
        if (ordered.size < 3) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "均分至少需要三个含选中内容的图层" else "Distribute requires selected content on at least three layers")
            return
        }
        val offsets = app.inkloom.engine.v5.tools.SelectionDistributionGeometry.offsets(
            ordered.map { it.second }, horizontal, mode)
        ordered.forEachIndexed { index, (layerId, _) ->
            if (index == 0 || index == ordered.lastIndex) return@forEachIndexed
            val delta = offsets[index]
            val old = selectionLayerOffsets[layerId] ?: (0f to 0f)
            selectionLayerOffsets[layerId] = if (horizontal) old.first + delta to old.second else old.first to old.second + delta
        }
        selectionCanvasTransform?.let { updateRasterSelectionTransform(it.pose.rasterMappingFrom(it.original, transformOverlap)) }
        invalidate()
    }

    internal fun alignSelectionToCanvas(alignment: app.inkloom.engine.v5.tools.SelectionAlignment) {
        val referenceMode = resolvedAlignmentReference()
        if (referenceMode == SelectionAlignmentReference.ACTIVE_LAYER && rasterSelectionTransformSessions.size >= 2) {
            val reference = selectionTransformLayerBounds(activeLayerId) ?: return
            rasterSelectionTransformSessions.keys.filter { it != activeLayerId }.forEach { layerId ->
                val bounds = selectionTransformLayerBounds(layerId) ?: return@forEach
                val dx = when (alignment) {
                    app.inkloom.engine.v5.tools.SelectionAlignment.LEFT -> reference.left - bounds.left.toFloat()
                    app.inkloom.engine.v5.tools.SelectionAlignment.HORIZONTAL_CENTER -> (reference.left + reference.right - bounds.left - bounds.right) / 2f
                    app.inkloom.engine.v5.tools.SelectionAlignment.RIGHT -> reference.right - bounds.right.toFloat()
                    else -> 0f
                }
                val dy = when (alignment) {
                    app.inkloom.engine.v5.tools.SelectionAlignment.TOP -> reference.top - bounds.top.toFloat()
                    app.inkloom.engine.v5.tools.SelectionAlignment.VERTICAL_CENTER -> (reference.top + reference.bottom - bounds.top - bounds.bottom) / 2f
                    app.inkloom.engine.v5.tools.SelectionAlignment.BOTTOM -> reference.bottom - bounds.bottom.toFloat()
                    else -> 0f
                }
                val old = selectionLayerOffsets[layerId] ?: (0f to 0f)
                selectionLayerOffsets[layerId] = old.first + dx to old.second + dy
            }
            selectionCanvasTransform?.let { updateRasterSelectionTransform(it.pose.rasterMappingFrom(it.original, transformOverlap)) }
        } else {
            val draft = selectionCanvasTransform ?: return
            when (referenceMode) {
                SelectionAlignmentReference.CANVAS, SelectionAlignmentReference.ACTIVE_LAYER ->
                    draft.alignToBounds(alignment, 0f, 0f,
                        (rasterTileSurfaceFor(activeLayerId)?.logicalWidth ?: width).toFloat(),
                        (rasterTileSurfaceFor(activeLayerId)?.logicalHeight ?: height).toFloat())
                SelectionAlignmentReference.SELECTION -> {
                    val mask = rasterSelectionTransformOriginalMask ?: selectionMaskForRasterTools()
                    val surface = rasterTileSurfaceFor(activeLayerId)
                    val bounds = if (mask != null && surface != null)
                        RasterSelectionContent.selectionBoundsInPixels(mask, surface.logicalWidth, surface.logicalHeight) else null
                    if (bounds == null) {
                        onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                            "当前没有可用的选区边界" else "No selection bounds are available")
                        return
                    }
                    draft.alignToBounds(alignment, bounds.left.toFloat(), bounds.top.toFloat(),
                        bounds.right.toFloat(), bounds.bottom.toFloat())
                }
                SelectionAlignmentReference.GUIDES -> {
                    if (!canvasGuideState.alignmentGuidesEnabled) {
                        onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                            "请先开启对齐辅助线" else "Enable alignment guides first")
                        return
                    }
                    val surface = rasterTileSurfaceFor(activeLayerId)
                    val guideX = canvasGuideState.verticalGuideX * (surface?.logicalWidth ?: width)
                    val guideY = canvasGuideState.horizontalGuideY * (surface?.logicalHeight ?: height)
                    draft.alignToBounds(alignment, guideX, guideY, guideX, guideY)
                }
                SelectionAlignmentReference.AUTO -> error("Auto alignment must resolve before use")
            }
        }
        onSelectionTransformChanged(selectionTransformUiState)
        invalidate()
    }

    internal fun setSelectionMagnetics(on: Boolean) {
        selectionCanvasTransform?.magnetics = on
        onSelectionTransformChanged(selectionTransformUiState); invalidate()
    }
    internal fun nudgeSelection(dx: Float, dy: Float) { selectionCanvasTransform?.nudge(dx,dy) }

    internal fun resetSelectionTransform() { selectionCanvasTransform?.reset() }

    /** The page is an infinite canvas: it grows to take what a transform moves past its edges. */
    var infinitePage = false
    /** Hands the layers' live surfaces over when a whole-page edit goes in or back. */
    internal val surfaceHandoff = PageSurfaceHandoff()

    /** Puts a whole-page [edit] into the document by [publish], or takes it back; every such edit goes through here. */
    internal fun applyPageEdit(edit: app.inkloom.document.PageGeometryEdit, undo: Boolean,
                               publish: (app.inkloom.document.PageGeometryEdit) -> Boolean): Boolean =
        surfaceHandoff.apply(edit, undo) { publish(if (editHistory.isReplaying) edit.copy(replay = true) else edit) }.also { applied ->
            if (applied) surfaceHandoff.waiting()?.let { waiting -> postDelayed({ surfaceHandoff.expire(waiting) }, 3_000) }
        }

    /** Layer pixels committed here and still being saved into the document. */
    var pendingRasterSaves: () -> Int = { 0 }

    /**
     * The pixels the last transform put past an infinite page's edges, per layer, until the page grows to
     * take them (see [TransformOverflow]); the growth joins that transform's history step.
     */
    internal var pendingTransformOverflow: Map<String, app.inkloom.engine.v5.tools.TransformOverflow>? = null
    private var transformOverflowGrown: BooleanArray? = null

    /** The page grew to take [pendingTransformOverflow]: that growth now carries the transform's saved result. */
    internal fun markTransformOverflowGrown() {
        transformOverflowGrown?.set(0, true)
        transformOverflowGrown = null
        pendingTransformOverflow = null
    }

    private fun transformOverflow(draft: SelectionCanvasTransform, transform: app.inkloom.engine.v5.tools.SelectionRasterTransform):
        Map<String, app.inkloom.engine.v5.tools.TransformOverflow>? = rasterSelectionTransformSessions.mapNotNull { (layerId, session) ->
            // Vector lines are rebuilt from the lines, and layers drawn at an offset keep their own frame.
            if (layerId in vectorTransformSources || selectionLayerOffsets[layerId]?.let { it.first != 0f || it.second != 0f } == true) return@mapNotNull null
            runCatching {
                session.overflow(transform, { dx, dy -> draft.pose.translated(dx, dy).rasterMappingFrom(draft.original.translated(dx, dy), transformOverlap) },
                    transformCommitInterpolation)
            }.onFailure { android.util.Log.w("InkloomCanvas", "Transform overflow could not be kept", it) }.getOrNull()?.let { layerId to it }
        }.toMap().takeIf { it.isNotEmpty() }

    internal fun finishSelectionTransform(apply: Boolean): Boolean {
        // Every selection command passes here: the wand's selection still being worked out lands first.
        pendingWandSelection?.finishNow()
        if (apply) finishGradientDraft(apply = true)
        val draft = selectionCanvasTransform ?: return false
        val finalTransform = draft.pose.rasterMappingFrom(draft.original, transformOverlap)
        selectionCanvasTransform = null

        if (apply && (!finalTransform.isIdentity || selectionLayerOffsets.values.any { (x, y) -> x != 0f || y != 0f })) {
            // OK draws the result once more at the quality chosen for it.
            if (renderedTransformInterpolation != transformCommitInterpolation)
                runCatching { updateRasterSelectionTransform(finalTransform, transformCommitInterpolation) }
            val overflow = if (infinitePage) transformOverflow(draft, finalTransform) else null
            val grown = BooleanArray(1)
            if (finishRasterSelectionTransform(finalTransform, grown)) { pendingTransformOverflow = overflow; transformOverflowGrown = grown }
        } else cancelRasterSelectionTransform()
        renderedTransformInterpolation = null
        onSelectionTransformChanged(null)
        invalidate()
        return true
    }

    /** Explicitly returns Selection to boundary-input mode. Selecting a lasso/shape in a drawing
     * app is a mode command, even when the same shape is tapped twice; it must disarm a previous
     * Free Transform session so the next drag draws a new selection instead of moving content. */
    fun beginSelectionInput(shape: SelectionShape) {
        commitSelectionContour()
        finishSelectionTransform(apply = true)
        if (activeTool != null) cancelActiveGestureForNavigation()
        tool = EditorTool.SELECT
        selectionShape = shape



        clearLassoInput()
        invalidate()
    }

    /** Finish the open contour with its original operation before changing the next operation. */
    fun beginSelectionMode(mode: SelectionMode) {
        commitSelectionContour()
        selectionMode = mode
        invalidate()
    }

    /** Leaving Selection applies its transform draft and preserves the selection mask for paint. */
    fun cancelSelectionInput() {
        finishSelectionTransform(apply = true)
        if (activeTool != null) cancelActiveGestureForNavigation()
        clearLassoInput()


        invalidate()
    }

    fun clearSelection(): Boolean {
        finishSelectionColorFill(true)
        clearLassoInput()
        finishSelectionFeather(apply = false)
        finishSelectionTransform(apply = true)
        if (!hasSelection()) return false
        val state = documentSelectionState
        val beforeAlpha = state?.snapshot()
        val beforeBase = selectionFeatherBase
        documentSelectionState?.captureForReselect()
        isolatedTestLastDeselectedAlphaMask?.close()
        isolatedTestLastDeselectedAlphaMask = if (documentSelectionState == null) currentSelectionAlphaMask()?.copy() else null
        lastDeselectedFeatherPixels = selectionFeatherPixels
        replaceSelectionAlphaMask(null, resetFeather = true)
        recordSelectionHistory(state, beforeAlpha, lastDeselectedFeatherPixels, beforeBase)
        clearLassoInput()

        invalidate()
        return true
    }

    fun reselect(): Boolean {
        PerformedCommands.report(app.inkloom.settings.CommandCatalog.RESELECT)
        finishSelectionTransform(apply = true)
        // Reselect is an undo step.
        val state = documentSelectionState
        val beforeAlpha = state?.snapshot()
        val beforeRadius = selectionFeatherPixels
        val beforeBase = selectionFeatherBase
        val restoredDocumentAlpha = documentSelectionState?.restoreReselect() == true
        val restoredIsolatedAlpha = isolatedTestLastDeselectedAlphaMask?.isEmpty == false
        if (!restoredDocumentAlpha && !restoredIsolatedAlpha) return false
        selectionFeatherPixels = lastDeselectedFeatherPixels
        if (!restoredDocumentAlpha) replaceSelectionAlphaMask(isolatedTestLastDeselectedAlphaMask?.copy(), resetFeather = false)
        else rebuildSelectionDerivedState()
        if (restoredDocumentAlpha) recordSelectionHistory(state, beforeAlpha, beforeRadius, beforeBase)
        invalidate()
        return true
    }

    /** Select > Expand selected area by [pixels] page pixels, with [rounded] or sharp corners. */
    fun expandSelection(pixels: Float, rounded: Boolean = true): Boolean = modifySelectionContours(pixels.coerceAtLeast(0f), rounded)

    /** Select > Shrink selected area by [pixels] page pixels, with [rounded] or sharp corners. */
    fun shrinkSelection(pixels: Float, rounded: Boolean = true, fromPageEdge: Boolean = false): Boolean =
        modifySelectionContours(-pixels.coerceAtLeast(0f), rounded, fromPageEdge)

    /**
     * What Expand and Shrink would make of [before], shown without a history step while their dialog
     * is open; 0 [pixels] shows [before] itself. The dialog ends with the command itself or with 0.
     */
    internal fun previewModifiedSelection(before: MaskTileSurfaceSnapshot, pixels: Float, rounded: Boolean, fromPageEdge: Boolean) {
        val base = SparseAlphaMask.fromSnapshot(before) ?: return
        val changed = if (pixels == 0f) base else try { modifiedContours(base, pixels, rounded, fromPageEdge) } finally { base.close() }
        replaceSelectionAlphaMask(changed, resetFeather = false)
        invalidate()
    }

    private fun modifiedContours(base: SparseAlphaMask, pixels: Float, rounded: Boolean, fromPageEdge: Boolean): SparseAlphaMask? {
        val radius = kotlin.math.round(kotlin.math.abs(pixels) * base.width / pageModelWidth.coerceAtLeast(1f)).toInt()
            .coerceIn(1, maxOf(base.width, base.height))
        val shape = if (rounded) NativeRasterOps.MORPH_ROUND else NativeRasterOps.MORPH_SQUARE
        if (pixels > 0f || fromPageEdge) return base.morphed(radius, dilate = pixels > 0f, shape = shape)
        // The page's edge is no edge of the selection: what is not selected grows instead, and there is none past the page.
        val outside = base.inverted()
        return try {
            if (outside.isEmpty) base.copy() else outside.morphed(radius, dilate = true, shape = shape)?.let { grown ->
                try { grown.inverted().let { if (it.isEmpty) { it.close(); null } else it } } finally { grown.close() }
            }
        } finally { outside.close() }
    }

    fun borderSelection(widthPixels: Float): Boolean {
        finishSelectionTransform(apply = true)
        val selectionState = documentSelectionState
        val beforeAlpha = selectionState?.snapshot()
        val base = currentSelectionAlphaMask() ?: return false
        val radius = ceil(widthPixels.coerceAtLeast(1f) / 2f * base.width / pageModelWidth.coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        val outerMask = base.morphed(radius, dilate = true) ?: return false
        val innerMask = base.morphed(radius, dilate = false)
        val ring = try { outerMask.composed(innerMask, AlphaMaskOperation.SUBTRACT) } finally {
            outerMask.close()
            innerMask?.close()
        } ?: return false
        selectionFeatherBase = null
        replaceSelectionAlphaMask(ring, resetFeather = false)
        recordSelectionHistory(selectionState, beforeAlpha)
        invalidate()
        return hasSelection()
    }

    fun featherSelection(pixels: Float): Boolean {
        finishSelectionTransform(apply = true)
        if (!hasSelection()) return false
        val requested = pixels.coerceIn(0f, minOf(pageModelWidth, pageModelHeight) / 2f)
        val stateSnapshot = selectionFeatherBase ?: selectionMaskForRasterTools()?.also { selectionFeatherBase = it } ?: return false
        val base = SparseAlphaMask.fromSnapshot(stateSnapshot) ?: return false
        val replacement = try {
            if (requested > 0f) {
                val radius = requested * base.width / pageModelWidth.coerceAtLeast(1f)
                base.feathered(radius)
            } else base.copy()
        } finally { base.close() }
        replaceSelectionAlphaMask(replacement, resetFeather = false)
        selectionFeatherPixels = requested
        updateSelectionColorFill()
        invalidate()
        return true
    }

    private fun modifySelectionContours(pixels: Float, rounded: Boolean, fromPageEdge: Boolean = false): Boolean {
        finishSelectionTransform(apply = true)
        val selectionState = documentSelectionState
        val beforeAlpha = selectionState?.snapshot()
        val base = currentSelectionAlphaMask() ?: return false
        if (!pixels.isFinite() || pixels == 0f) return false
        // Shrunk past its size, the selection is gone: deselect (an undoable step).
        val changed = modifiedContours(base, pixels, rounded, fromPageEdge) ?: run {
            if (pixels < 0f) clearSelection()
            return false
        }
        selectionFeatherBase = null
        replaceSelectionAlphaMask(changed, resetFeather = false)
        recordSelectionHistory(selectionState, beforeAlpha)
        invalidate()
        return hasSelection()
    }

    fun deleteSelection() {
        // Lines picked with the Object tool are what Delete removes.
        if (!hasSelection() && selectionCanvasTransform == null && editingLayerMaskId == null && pickedVectorLineIds().isNotEmpty()) {
            editPickedVectorLines { content, ids -> app.inkloom.document.VectorLinePick.deleted(content, ids) }; return
        }
        // Edit > Clear and Photoshop's Delete: with nothing selected the whole layer is cleared.
        if (!hasSelection() && selectionCanvasTransform == null) { clearLayerContents(); return }
        if (editingLayerMaskId == null && vectorContent() != null) { eraseVectorsBySelection(selected = true); return }
        if (rejectLayerContentEdit()) return
        finishSelectionTransform(apply = true)
        if (!hasSelection()) return
        val selection = selectionMaskForRasterTools()
        val rasterSurface = rasterTileSurfaceFor(activeLayerId)
        if (selection != null && rasterSurface != null) {
            // Pixel pages clear whole pixels, as their fill and eraser do.
            RasterSelectionContent.clear(rasterSurface, wholePixelMask(selection, rasterSurface))?.let { edit ->
                val layerId = activeLayerId
                publishRasterSelectionEdit(layerId, rasterSurface, edit.dirtyBounds)
                recordExternalEdit(
                    undo = { rasterSurface.apply(edit.record, app.inkloom.engine.v5.surface.PixelTileSurface.HistoryDirection.UNDO); publishRasterSelectionEdit(layerId, rasterSurface, edit.dirtyBounds) },
                    redo = { rasterSurface.apply(edit.record, app.inkloom.engine.v5.surface.PixelTileSurface.HistoryDirection.REDO); publishRasterSelectionEdit(layerId, rasterSurface, edit.dirtyBounds) },
                    dispose = edit.record::close, step = HistoryStep.DELETE,
                )
                return
            }
        }
    }

    /**
     * Clears the active layer in one undoable step: Edit > Clear with nothing selected, Procreate
     * Layer > Clear and three-finger scrub. Pixels, or a vector layer's lines, go; the mask, separate
     * objects and the selection stay. Every refusal names its reason.
     */
    fun clearLayerContents(layerId: String = activeLayerId): Boolean {
        PerformedCommands.report(app.inkloom.settings.CommandCatalog.CLEAR_LAYER)
        finishPendingFill()
        val chinese = feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE
        fun refuse(english: String, simplifiedChinese: String): Boolean {
            onPaintCapabilityRejected(if (chinese) simplifiedChinese else english)
            return false
        }
        if (hasActivePaintContact()) return refuse("Lift the pen before clearing the layer", "请先抬笔，再清除图层")
        if (editingLayerMaskId == layerId) return refuse("Clear works on layer content. Edit the mask with the brush or eraser.", "清除只作用于图层内容；请用画笔或橡皮编辑蒙版")
        val vector = vectorContent(layerId)
        if (vector != null) {
            if (layerContentRejection(layerId, allowVector = true)?.let(::reportLayerEditRejection) == true) return false
            if (vector.strokes.isEmpty()) return refuse("This layer is already empty", "此图层已经是空的")
            return editVectorLayer(layerId) { content, _ -> content.copy(strokes = emptyList()) }
        }
        if (selectionLayerTransferPending || layerContentRejection(layerId)?.let(::reportLayerEditRejection) == true) return false
        if (layerId in alphaLockedLayers) return refuse("Unlock transparency first", "请先关闭锁定透明度")
        awaitRasterIdle()
        val surface = rasterTileSurfaceFor(layerId) ?: return refuse("This layer has no pixels to clear", "此图层没有可清除的像素")
        val edit = RasterSelectionContent.clearAll(surface) ?: return refuse("This layer is already empty", "此图层已经是空的")
        recordRasterToolTransaction(layerId, surface, edit.record,
            Rect(edit.dirtyBounds.left, edit.dirtyBounds.top, edit.dirtyBounds.right, edit.dirtyBounds.bottom), step = HistoryStep.DELETE)
        return true
    }

    /** Clears unselected pixels without altering the document selection or adding inverse history. */
    fun deleteOutsideSelection(): Boolean {
        PerformedCommands.report(app.inkloom.settings.CommandCatalog.CLEAR_OUTSIDE)
        if (editingLayerMaskId == null && vectorContent() != null) return eraseVectorsBySelection(selected = false)
        if (selectionLayerTransferPending || rejectLayerContentEdit()) return false
        if (hasActivePaintContact()) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请先抬笔，再删除选区外内容" else "Lift the pen before clearing outside the selection")
            return false
        }
        if (activeLayerId in alphaLockedLayers) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请先关闭锁定透明度" else "Unlock transparency first")
            return false
        }
        if (editingLayerMaskId != null || layerElementBitmaps[activeLayerId]?.hasContent == true) {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请选择像素图层内容；此操作不修改蒙版或独立对象" else "Select raster layer content; this command does not modify masks or separate objects")
            return false
        }
        commitSelectionContour()
        finishSelectionColorFill(true)
        finishSelectionTransform(true)
        val selection = selectionMaskForRasterTools()?.takeUnless { it.isEmpty } ?: run {
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "请先创建选区" else "Create a selection first")
            return false
        }
        awaitRasterIdle()
        val surface = rasterTileSurfaceFor(activeLayerId) ?: return false
        val edit = RasterSelectionContent.clear(surface, wholePixelMask(selection, surface), outside = true) ?: return false
        if (edit.record.changedTileCount == 0) {
            edit.record.close()
            onPaintCapabilityRejected(if (feedbackLanguage == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE)
                "选区外没有可删除的像素" else "There are no pixels to clear outside the selection")
            return false
        }
        val layerId = activeLayerId
        recordRasterToolTransaction(layerId, surface, edit.record,
            Rect(edit.dirtyBounds.left, edit.dirtyBounds.top, edit.dirtyBounds.right, edit.dirtyBounds.bottom), step = HistoryStep.DELETE)
        return true
    }

    private fun transformSelection(scale: Float, rotationDegrees: Float) {
        selectionCanvasTransform?.let { draft ->
            if (scale.isFinite() && scale > 0f && rotationDegrees.isFinite()) draft.replace(draft.pose.withPose(draft.pose.copy(
                width = (draft.pose.width * scale).coerceAtLeast(1f), height = (draft.pose.height * scale).coerceAtLeast(1f),
                angle = (draft.pose.angle + rotationDegrees).mod(360f))))
            return
        }
        val bounds = selectionBounds() ?: return
        selectionTransformCenterX = bounds.centerX()
        selectionTransformCenterY = bounds.centerY()
        if (!beginRasterSelectionTransform()) return
        val transform = updateRasterSelectionTransform(scale, scale, rotationDegrees, 0f, 0f) ?: return
        finishRasterSelectionTransform(transform)
    }

    private fun Float.nonZeroTransformScale(): Float = when {
        this >= 0f -> coerceAtLeast(.01f)
        else -> coerceAtMost(-.01f)
    }

    private companion object {
        val MAIN_THREAD = android.os.Handler(android.os.Looper.getMainLooper())

        /** Steps that make no room on an infinite canvas: page-wide changes, selections and its own growth. */
        val QUIET_STEPS = setOf(HistoryStep.GROWTH, HistoryStep.PAGE, HistoryStep.PAPER, HistoryStep.SELECTION, HistoryStep.RULER)

        /** Builds new layer projections one at a time, away from the screen. */
        val PROJECTION_BUILDER: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "layer-projection").apply { isDaemon = true }
        }
        @Volatile var rasterSelectionClipboard: RasterSelectionClipboard? = null
        val brushFingerprintWorker = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "Inkloom-Brush-Fingerprint").apply { isDaemon = true }
        }
        val bucketFillWorker: java.util.concurrent.Executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "Inkloom-Bucket-Fill").apply { isDaemon = true }
        }
        val selectionBoundaryWorker: java.util.concurrent.Executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "Inkloom-Selection-Edges").apply { isDaemon = true }
        }
        const val REFERENCE_WIDTH = 1600f
        /** View > Show tone area's colour: a translucent blue. */
        const val TONE_AREA_COLOR = 0x664F7FD8
        /** How close on screen a Correct line gesture must come to pick a line, point or end. */
        private const val VECTOR_CORRECTION_SLOP_DP = 14f
        const val FILL_MAX_SAMPLE_DIMENSION = 1_600f
        /** The selection pen's contact among the layer mask brush contacts (no layer has this id). */
        const val SELECTION_PEN_TARGET = "\u0000selection"
        /** Working bytes per page pixel of a region fill: the colours, the fill's own buffers and the result. */
        private const val REGION_FILL_BYTES_PER_PIXEL = 24L
        /** Working memory per pixel of Advanced fill and Enclose and fill on bit planes, bands included. */
        private const val LEAN_REGION_BYTES_PER_PIXEL = 2.5
        /** Gap check's working memory per pixel: the reference, line and area labels, and the growth front. */
        private const val GAP_CHECK_BYTES_PER_PIXEL = 20.0
        /** Contour line paint's working memory per pixel: the reference, area and line labels, two distance fields and the colours. */
        private const val CONTOUR_BYTES_PER_PIXEL = 44.0
        /** A lasso fill's mask and its trip to the page's tiles. */
        private const val LASSO_FILL_BYTES_PER_PIXEL = 8.0
        /** Lasso with edge: its fill and edge masks and their trips to the page's tiles. */
        private const val LASSO_EDGE_BYTES_PER_PIXEL = 16.0
        /** Shrink selection's reference, lasso, coverage and mask over the lasso's bounds. */
        private const val SHRINK_SELECTION_BYTES_PER_PIXEL = 44.0
        /** The leftover pen's mask, the reference under it and the unfilled-area working arrays. */
        private const val LEFTOVER_PEN_BYTES_PER_PIXEL = 28.0
        /** Page pixels around the tapped points a region fill first looks at. */
        private const val REGION_FILL_FIRST_REACH = 512
        /** Rows of the reference drawn at a time for Anti-overflow: 8192 × 256 ARGB is 8 MiB. */
        private const val REFERENCE_BAND_ROWS = 256
        /** How far enclose-and-fill spreads under neighbouring lines when area scaling is 0. */
        const val ENCLOSE_UNDER_LINE_MODEL_PIXELS = 2f
        /** Gap check looks for breaks up to this wide, in page pixels. */
        const val GAP_CHECK_MODEL_PIXELS = 12f
        const val FILL_PREVIEW_THROTTLE_MS = 32L
        const val CONTINUOUS_PLOT_INTERVAL_MS = 32L
        const val QUICKSHAPE_HOLD_MS = 120L
        const val SELECTION_ANTS_FRAME_MS = 80L
        const val VIEW_ROTATION_DEGREES_PER_PIXEL = .25f
        private const val WHEEL_NOTCH_DP = 48f
        /** Page swipes only at (or just above) fit-to-page zoom; zoomed in, one finger pans. */
        const val PAGE_SWIPE_MAX_SCALE = 1.02f
        val VISIBLE_CORNERS = floatArrayOf(-1f, 1f)
        const val RULER_TOUCH_RADIUS_DP = 38f
        const val SYMMETRY_TOUCH_RADIUS_DP = 30f
        const val SYMMETRY_HANDLE_DISTANCE_DP = 72f
        const val GUIDE_TOUCH_RADIUS_DP = 14f
        /** Grid lines closer than this on screen are not drawn. */
        const val GRID_MIN_STEP_PX = 3f
        const val SHIFT_LINE_STEP_PX = 4f
        const val TRANSFORM_DOUBLE_TAP_MS = 350L
        const val GUIDE_SNAP_TOLERANCE_DP = 12f
        const val GUIDE_CAPTURE_MOVEMENT_DP = 3f
        const val PERSPECTIVE_TOUCH_RADIUS_DP = 28f
        // Tool sets read on every input event; built once instead of per event.
        val PAINT_TOOLS = setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER)
        val INK_TOOLS = setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER)
        const val LIQUIFY_TOUCH_MILLIS = 40L
        val BRUSH_CURSOR_TOOLS = setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER, EditorTool.SMUDGE, EditorTool.LIQUIFY)
        val CANVAS_CONTACT_TOOLS = setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER, EditorTool.EYEDROPPER,
            EditorTool.SELECT, EditorTool.SHAPE, EditorTool.LASER, EditorTool.FILL, EditorTool.GRADIENT, EditorTool.SMUDGE,
            EditorTool.LIQUIFY, EditorTool.CORRECT_LINE, EditorTool.RULER, EditorTool.FRAME)
        val STYLUS_TOOL_TYPES = setOf(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_ERASER)
        val CONTACT_SWITCH_ACTIONS = setOf(StylusButtonAction.ERASER, StylusButtonAction.LASSO, StylusButtonAction.EYEDROPPER)
        const val POINTER_BUTTON_MASK = MotionEvent.BUTTON_PRIMARY or MotionEvent.BUTTON_SECONDARY or MotionEvent.BUTTON_TERTIARY or MotionEvent.BUTTON_BACK or MotionEvent.BUTTON_FORWARD
    }

}

/** Tools that paint with the pixel pencil on a pixel-art page. */
private val PIXEL_PENCIL_TOOLS = setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER)
