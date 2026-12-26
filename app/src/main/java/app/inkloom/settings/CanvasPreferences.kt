package app.inkloom.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Preferences > Cursor tool types: each has its own cursor shape. */
@Serializable
enum class CursorToolType { BRUSH, PEN, ERASER, FIGURE, FILL, VIEW, CORRECT_LINE }

/**
 * The cursor shapes. [TOOL] is Inkloom's tool glyph (the standard cursor); [BRUSH_SIZE] the
 * brush's outline; [SIGHT] a cross; [DOT] a single pixel dot; [NONE] nothing.
 */
@Serializable
enum class CursorShape { TOOL, BRUSH_SIZE, SIGHT, DOT, NONE }

/** Preferences > Touch gestures > Single swipe, with Use tools with finger on. */
@Serializable
enum class FingerSwipe {
    /** Use the same tool with finger and pen. */
    SAME_TOOL,
    /** Use different tools with finger and pen: the finger takes [FingerTool]. */
    HAND,
}

/** The finger's own tool while Single swipe uses different tools (set in Modifier key settings; Hand by default). */
@Serializable
enum class FingerTool { HAND, ZOOM, ROTATE, EYEDROPPER }

/** Preferences > Tool > Auto-scroll at edge of canvas (Drag with mouse is desktop only). */
@Serializable
enum class CanvasAutoScroll { NONE, DRAG }

/**
 * Preferences > Animation: Add cel to frame when adding layer; the opacity, colour mode and layer
 * colour a light table layer gets when registered; the camera path's colour and opacity.
 */
@Serializable
data class AnimationPreferences(
    val addCelWhenAddingLayer: Boolean = true,
    /** The light table opacity: its registration 100 % shown through the whole table's initial 50 %. */
    val lightTableOpacity: Float = .5f,
    val lightTableColorMode: app.inkloom.document.AnimationColorMode = app.inkloom.document.AnimationColorMode.COLOR,
    val lightTableColor: Long = 0xFF3E8CECL,
    val cameraPathColor: Long = 0xFF2F62E0L,
    val cameraPathOpacity: Float = .2f,
    /** Remove cel when deleting/moving layer. */
    val removeCelWhenDeletingLayer: Boolean = true,
    /** Automatically extend clip length: a cel set past the end frame moves the end out to it. */
    val autoExtendClip: Boolean = true,
    /** Link clip operations with track labels: inserting or deleting frames carries the labels along. */
    val linkTrackLabels: Boolean = true,
    /** The light table layer's sub colour, which the light parts of a Monochrome or Half color drawing take. */
    val lightTableSubColor: Long = 0xFFFFFFFFL,
    /** Timeline palette menu > Thumbnail size. */
    val timelineThumbnails: TimelineThumbnailSize = TimelineThumbnailSize.SMALL,
    /** Thumbnail display settings > Display transparent area: a checkerboard, else white. */
    val timelineTransparent: Boolean = true,
    /** The Animation menu's switches and the rest of Preferences > Animation. */
    val menu: AnimationMenuPreferences = AnimationMenuPreferences(),
    /** The Light table tool's Drag, Click and Touch operations. */
    val lightTableTool: LightTableToolOptions = LightTableToolOptions(),
) {
    /** How a newly registered light table layer looks. */
    fun lightTableLayer(): app.inkloom.document.LightTableLayer = app.inkloom.document.LightTableLayer(
        opacity = lightTableOpacity.coerceIn(.05f, 1f), colorMode = lightTableColorMode, colorArgb = lightTableColor, subColorArgb = lightTableSubColor)
}

/** Timeline palette menu > Thumbnail size. */
@Serializable
enum class TimelineThumbnailSize { NONE, SMALLEST, SMALL, MEDIUM, LARGE, LARGEST }

/** What the Move layer tool moves. */
@Serializable
enum class MoveLayerTarget { LAYER, TONE, GRID }

/** "Additional display when brush-size cursor is small". */
@Serializable
enum class SmallCursorDisplay { NONE, DOT, LINE }

/**
 * Preferences that Inkloom keeps as one setting: Canvas (Transparent colours, Scale list,
 * Angle step), Cursor, Touch gestures, Layer/Frame, Tool (Auto-scroll, Handle size) and Performance
 * (Undo interval between actions). The manual gives no default values; where Inkloom already had a
 * value it stays the default.
 */
@Serializable
data class CanvasPreferences(
    /** Display scales in percent of the image's pixels that View > Zoom in and Zoom out step through. */
    val scaleList: List<Float> = DEFAULT_SCALES,
    /** Degrees View > Rotate left and Rotate right turn the canvas. */
    val angleStep: Float = 5f,
    val cursors: Map<CursorToolType, CursorShape> = emptyMap(),
    val smallCursor: SmallCursorDisplay = SmallCursorDisplay.DOT,
    /** Below this outline diameter on screen, in dp, the small-cursor display shows. */
    val smallCursorBelowDp: Float = 4f,
    /** Control point handle size in dp (vector lines, rulers, figures, frames). */
    val handleSizeDp: Float = 6f,
    /** Ruler/Unit: with perspective snapping, a stroke back at its start point picks its direction again. */
    val perspectiveRedecide: Boolean = true,
    /** Layer/Frame: opacity of a new selection layer (stocked selection). */
    val selectionLayerOpacity: Float = .5f,
    /** How to scale down screentones: below 100 % tones show their dots (Show Tone) or flat grey (Show gray). */
    val toneScaleDownGray: Boolean = false,
    /** Seconds without any operation after which the same tool's next operation is a new undo step; 0 keeps every operation apart. */
    val undoIntervalSeconds: Float = 0f,
    /** Move layer's Keep original image: a move leaves the original and moves a copy. */
    val moveLayerKeepOriginal: Boolean = false,
    /** The pen's brush on pixel pages, and the dither brush's coverage (QUARTER, HALF, THREE_QUARTERS). */
    val pixelBrush: PixelBrushMode = PixelBrushMode.PENCIL,
    val pixelDither: String = "HALF",
    /** Shading Assist presets the user saved (Save to preset), by name. */
    val shadingPresets: Map<String, app.inkloom.engine.v5.tools.ShadingSettings> = emptyMap(),
    /** The drawing tools' side size and opacity sliders (Procreate's, kept by request), and where they sit. */
    val drawingSliders: Boolean = true,
    val drawingBarXDp: Float = 0f,
    val drawingBarYDp: Float = 0f,
    /** The colours the canvas shows crop marks, the inner border and the safety margin in. */
    val cropMarkColor: Long = 0xFF5B7FD6L,
    val innerBorderColor: Long = 0xFF2B3F7AL,
    val safetyMarginColor: Long = 0xFF5B7FD6L,
    /** The display colours: the layer mask area, vector paths and the rulers. */
    val maskColor: Long = 0xFF3C78E6L,
    val vectorPathColor: Long = 0xFF2F62E0L,
    val rulerColor: Long = 0xFF7A4DFFL,
    /** Edge keyboard: modifier and touch keys slid out from the screen edge. */
    val edgeKeyboard: Boolean = false,
    val edgeKeyboardRight: Boolean = false,
    /** The edge keyboard's touch keys, as command ids, top to bottom. */
    val edgeTouchKeys: List<String> = DEFAULT_EDGE_TOUCH_KEYS,
    /** Move layer's target: the layers, the editing layer's tone dots, or the grid. */
    val moveLayerTarget: MoveLayerTarget = MoveLayerTarget.LAYER,
    /** Move layer's Move the object under the pen: the topmost layer drawn where the pen comes down is the one moved. */
    val moveLayerUnderPen: Boolean = false,
    /** Eyedropper's Average color: the mean colour over a square [eyedropperRange] image pixels wide. */
    val eyedropperAverage: Boolean = false,
    /** The Information palette's unit: px, mm, cm or in. */
    val informationUnit: String = "px",
    val eyedropperRange: Int = 5,
    /** Touch gestures: two fingers moving together pan the canvas. */
    val twoFingerSwipe: Boolean = true,
    /** Touch gestures: two fingers spreading or closing zoom the canvas. */
    val twoFingerPinch: Boolean = true,
    /** Touch gestures: what a one-finger swipe does while Draw with finger is on. */
    val fingerSwipe: FingerSwipe = FingerSwipe.SAME_TOOL,
    /** The finger's tool while [fingerSwipe] uses different tools. */
    val fingerTool: FingerTool = FingerTool.HAND,
    /** Touch gestures: Disable palette operation with finger or mouse; floating palettes still move. */
    val paletteIgnoresFingers: Boolean = false,
    /** Canvas > Transparent: the checkerboard's two colours (ARGB). */
    val checkerColor1: Long = CHECKER_LIGHT,
    val checkerColor2: Long = CHECKER_DARK,
    /** Layer/Frame > Name of copies. */
    val copyName: app.inkloom.document.LayerCopyName = app.inkloom.document.LayerCopyName.COPY,
    /** Layer/Frame > Use Through blending mode for new layer folders. */
    val throughNewFolders: Boolean = false,
    /** Tool > Auto-scroll at edge of canvas. */
    val autoScroll: CanvasAutoScroll = CanvasAutoScroll.NONE,
    /** Preferences > Animation. */
    val animation: AnimationPreferences = AnimationPreferences(),
    /** Figure, Shape operation and Continuous curve settings of the tools other than the Figure tool. */
    val figureInputs: Map<FigureInputTool, FigureOptions> = emptyMap(),
    /** The Figure tool's own blending mode, anti-aliasing, starting and ending, sharpen corners and vector magnet. */
    val figureBrush: FigureBrush = FigureBrush(),
    /** Stabilization, Post correction and Sharpen corners of the tools drawn with a pen that are not brushes. */
    val strokeInputs: Map<StrokeInputTool, StrokeInput> = emptyMap(),
    /** Lasso settings (Magnetic lasso, its strength, Snap to vector paths) of the lasso-drawn tools. */
    val lassoMagnets: Map<LassoMagnetTool, LassoMagnet> = emptyMap(),
    /** The selection tool's Magnetic lasso sub tool is chosen (a lasso with its own Lasso settings). */
    val magneticLasso: Boolean = false,
    /** The Fill tool's Include vector path and Enclose and fill's Target color. */
    val fill: FillExtras = FillExtras(),
    /** Interface > Adjust density: -1 (left, more contrast) … 0 … 1 (right, brighter). */
    val interfaceDensity: Float = 0f,
    /** Ruler/Unit: Unit of length (px or mm) and Text unit (pt or Q). */
    val lengthUnit: String = "px",
    val textUnit: String = "pt",
    /** The Zoom and Rotate tools' settings. */
    val viewTools: ViewToolExtras = ViewToolExtras(),
    /** The Gradient tool's Anti-aliasing. */
    val gradient: GradientExtras = GradientExtras(),
    /** Auto select's and Shrink selection's Closed area and Area scaling settings. */
    val autoSelect: AutoSelectExtras = AutoSelectExtras(),
    /** The Eyedropper's draft / locked exclusions and its colour ring. */
    val eyedropper: EyedropperExtras = EyedropperExtras(),
    /** Preferences > Tool, Command, display colours (Ruler/Unit, Layer/Frame, Animation, Canvas) and File. */
    val tool: ToolPreferences = ToolPreferences(),
    val command: CommandPreferences = CommandPreferences(),
    val display: DisplayPreferences = DisplayPreferences(),
    val file: FilePreferences = FilePreferences(),
    /** Window > Align/Distribute. */
    val align: AlignPalette = AlignPalette(),
    /** Object tool Operation settings and the Select layer options. */
    val objectTool: ObjectToolSettings = ObjectToolSettings(),
    /** The transform panel's divisions, overlap and line width. */
    val transform: TransformPreferences = TransformPreferences(),
    /** The Layer palette's small pictures. */
    val layerThumbnails: LayerThumbnailPreferences = LayerThumbnailPreferences(),
    /** What a moved layer and a transformed picture snap to. */
    val moveSnap: MoveSnapPreferences = MoveSnapPreferences(),
    /** Create ruler, Create special ruler and Create symmetrical ruler settings. */
    val rulerTool: RulerToolExtras = RulerToolExtras(),
    val frameTool: FrameToolExtras = FrameToolExtras(),
    /** The Comic tool's Effect lines, Focus lines and Speed lines sub tools. */
    val effectLines: EffectLineToolSettings = EffectLineToolSettings(),
    /** Contour line paint's Tool property. */
    val contour: ContourPaintSettings = ContourPaintSettings(),
    /** The other Contour line paint sub tools' own settings, kept while another one is chosen (each sub tool keeps its own). */
    val contourSubTools: Map<app.inkloom.engine.v5.fill.ContourShade, ContourPaintSettings> = emptyMap(),
    /** Tablet and gesture / Tablet only / Gesture only. */
    val tabletInput: TabletInputMode = TabletInputMode.TABLET_AND_GESTURE,
    /** Layer Property > Register as default. */
    val layerPropertyDefaults: app.inkloom.document.LayerPropertyDefaults = app.inkloom.document.LayerPropertyDefaults(),
    /** Brush Size palette sizes (px). */
    val brushSizePalette: List<Float> = BrushSizeList.STANDARD,
    /** Command Bar: command ids in order. */
    val commandBar: List<String> = CommandBarItems.DEFAULT,
) {
    /** Chooses the Contour line paint sub tool [shade]: the current one's settings are kept and [shade]'s own come back. */
    fun withContourSubTool(shade: app.inkloom.engine.v5.fill.ContourShade): CanvasPreferences {
        if (shade == contour.shade) return this
        val kept = contourSubTools + (contour.shade to contour)
        return copy(contour = (kept[shade] ?: ContourPaintSettings()).copy(shade = shade), contourSubTools = kept - shade)
    }

    fun cursor(type: CursorToolType): CursorShape = cursors[type] ?: defaultCursor(type)

    fun encode(): String = json.encodeToString(serializer(), this)

    /** The next scale in [scaleList] above (or below) [currentPercent]; the end of the list stays. */
    fun nextScale(currentPercent: Float, zoomIn: Boolean): Float {
        val steps = scaleList.filter { it.isFinite() && it > 0f }.sorted().ifEmpty { DEFAULT_SCALES }
        val epsilon = currentPercent * .001f
        return if (zoomIn) steps.firstOrNull { it > currentPercent + epsilon } ?: steps.last()
        else steps.lastOrNull { it < currentPercent - epsilon } ?: steps.first()
    }

    companion object {
        /** Undo, Redo, Deselect, Copy and Paste, as the edge keyboard starts. */
        val DEFAULT_EDGE_TOUCH_KEYS = listOf("UNDO", "REDO", "DESELECT", "COPY_SELECTION", "PASTE_SELECTION")
        const val CHECKER_LIGHT = 0xFFE2E2E2L
        const val CHECKER_DARK = 0xFFAAAAAAL

        /** Common display scales (percent), the list Inkloom starts from. */
        val DEFAULT_SCALES = listOf(6.25f, 8.33f, 12.5f, 16.67f, 25f, 33.33f, 50f, 66.67f, 100f, 150f, 200f, 300f, 400f, 600f, 800f, 1200f, 1600f, 3200f)

        /** Inkloom's own cursors so far: the brush outline for drawing tools, a glyph for the rest. */
        fun defaultCursor(type: CursorToolType): CursorShape = when (type) {
            CursorToolType.BRUSH, CursorToolType.PEN, CursorToolType.ERASER, CursorToolType.CORRECT_LINE -> CursorShape.BRUSH_SIZE
            CursorToolType.FIGURE, CursorToolType.FILL, CursorToolType.VIEW -> CursorShape.TOOL
        }

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        fun decode(raw: String?): CanvasPreferences =
            raw?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }?.sanitized() ?: CanvasPreferences()

        private fun CanvasPreferences.sanitized() = copy(
            transform = transform.sanitized(),
            moveSnap = moveSnap.sanitized(),
            edgeTouchKeys = edgeTouchKeys.map(app.inkloom.document.LegacyKeys::command),
            commandBar = commandBar.map(app.inkloom.document.LegacyKeys::command),
            scaleList = scaleList.filter { it.isFinite() && it in 1f..6400f }.distinct().sorted().ifEmpty { DEFAULT_SCALES },
            angleStep = angleStep.takeIf(Float::isFinite)?.coerceIn(1f, 180f) ?: 5f,
            smallCursorBelowDp = smallCursorBelowDp.takeIf(Float::isFinite)?.coerceIn(1f, 64f) ?: 4f,
            handleSizeDp = handleSizeDp.takeIf(Float::isFinite)?.coerceIn(3f, 24f) ?: 6f,
            undoIntervalSeconds = undoIntervalSeconds.takeIf(Float::isFinite)?.coerceIn(0f, 10f) ?: 0f,
            checkerColor1 = checkerColor1 or 0xFF000000L and 0xFFFFFFFFL,
            checkerColor2 = checkerColor2 or 0xFF000000L and 0xFFFFFFFFL,
        )
    }
}

/** The pen's brush on pixel pages: the pencil, ordered dither, a spray, or a brush made from a selection. */
@Serializable
enum class PixelBrushMode { PENCIL, DITHER, SPRAY, SELECTION }
