package app.inkloom.settings

import android.content.Context
import androidx.core.content.edit
import app.inkloom.model.SymmetryMode
import app.inkloom.document.CorrectLineMode
import app.inkloom.document.RulerToolMode
import app.inkloom.document.FillSubTool
import app.inkloom.document.PressureResponseCurve
import app.inkloom.document.PerspectiveGuideMode
import app.inkloom.document.SpecialRulerMode
import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientEdgeMode
import app.inkloom.document.GradientKind
import app.inkloom.document.GradientStopCodec
import app.inkloom.model.EditorTool

enum class LayerRowDensity { COMPACT, COMFORTABLE, LARGE }

data class AppSettings(
    val language: UiLanguage = UiLanguage.ENGLISH,
    val uiGrayTheme: UiGrayTheme = UiGrayTheme.DEFAULT,
    /** [InterfaceScale.AUTO] measures the screen; otherwise the interface size, 0.6–1.2. */
    val interfaceScale: Float = InterfaceScale.AUTO,
    val libraryLayout: LibraryLayout = LibraryLayout.GRID,
    val fingerDrawing: Boolean = false,
    val drawAndHoldEnabled: Boolean = true,
    val drawAndHoldDelayMillis: Long = 650L,
    val fillSensitivity: Float = .25f,
    val fillCloseGapPixels: Float = 0f,
    val fillAreaScalingPixels: Float = 0f,
    val fillTargetMode: FillTargetMode = FillTargetMode.TOUCHED_COLOR,
    val fillTargetColor: Int = android.graphics.Color.WHITE,
    val fillExpansionShape: FillExpansionShape = FillExpansionShape.ROUND,
    val fillAntiAlias: Boolean = true,
    /** "Apply to connected pixels only". */
    val fillConnectedOnly: Boolean = true,
    /** "Fill narrow areas", with Close gap. */
    val fillNarrowAreas: Boolean = false,
    /**
     * The bucket takes the transparent area enclosed by lines (the reference app's first sampling
     * mode, its default): pixels no more opaque than [fillTransparencyTolerance], running on under
     * the lines' edges. Off, it takes the colour range, [fillConnectedOnly] or everywhere.
     */
    val fillEnclosedTransparent: Boolean = true,
    /** The reference app's transparency tolerance, 0..255: the most opaque pixel the enclosed area takes. */
    val fillTransparencyTolerance: Int = 0,
    val fillSubTool: FillSubTool = FillSubTool.BUCKET,
    val fillBlendMode: app.inkloom.brushpresetv5.BrushBlendMode = app.inkloom.brushpresetv5.BrushBlendMode.NORMAL,
    val gradientKind: GradientKind = GradientKind.LINEAR,
    val gradientEdgeMode: GradientEdgeMode = GradientEdgeMode.CLAMP,
    val gradientReverse: Boolean = false,
    val gradientDither: Boolean = true,
    val gradientBlendMode: app.inkloom.brushpresetv5.BrushBlendMode = app.inkloom.brushpresetv5.BrushBlendMode.NORMAL,
    /** Create gradient layer: the gradient tool makes a new gradient layer, editable afterwards. */
    val gradientCreatesLayer: Boolean = false,
    /** Start from center: a linear gradient's middle is where the drag starts. */
    val gradientStartFromCenter: Boolean = false,
    /** The Contour line paint sub tool in place of the gradient shapes. */
    val gradientContourPaint: Boolean = false,
    val gradientEllipseRatio: Float = .6f,
    val gradientAngleSnapEnabled: Boolean = false,
    val gradientAngleSnapDegrees: Float = 45f,
    val gradientStops: List<GradientColorStop> = listOf(GradientColorStop(0f, 0xFF111111L), GradientColorStop(1f, 0xFFFFFFFFL)),
    val gradientPresets: GradientPresetLibrary = GradientPresetLibrary(),
    val liquifyStrengthScale: Float = 1f,
    val liquifyDistortion: Float = 0f,
    val liquifyMomentum: Float = 0f,
    /** Copy stamp: keep the source offset between strokes. */
    val cloneAligned: Boolean = true,
    /** Which settings each non-brush tool shows in its Tool Settings (the eye column). */
    val toolPropertyPins: ToolPropertyPins = ToolPropertyPins(),
    /** What the next text placed with the Text tool starts with. */
    val textTool: TextToolSettings = TextToolSettings(),
    /** Page export: the last settings and named presets. */
    val exportPresets: ExportPresets = ExportPresets(),
    val balloonTool: BalloonToolSettings = BalloonToolSettings(),
    val brushCategoryWidthDp: Float = 120f,
    /** The size bar's multiplier in the compact brush settings; null until one is chosen. */
    val brushSizeScale: BrushSizeScale? = null,
    /** The brush pop-up beside the tool rail: its size and the list's share of it. */
    val brushPopupWidthDp: Float = BrushPopupSettings.DEFAULT_WIDTH_DP,
    val brushPopupHeightDp: Float = BrushPopupSettings.DEFAULT_HEIGHT_DP,
    val brushPopupSplit: Float = BrushPopupSettings.DEFAULT_SPLIT,
    val brushGridLayout: Boolean = false,
    /** The brush tiles' pages of 1.1.0 ([BrushPages], encoded); kept as they were, the brush tree is made from them once. */
    val brushPages: String = "",
    /** The brushes panel's tree ([BrushTree], encoded); blank until it is first made from the old pages and groups. */
    val brushTree: String = "",
    val layerPanelDualList: Boolean = false,
    val layerPanelSplitFraction: Float = .5f,
    val layerRowDensity: LayerRowDensity = LayerRowDensity.COMFORTABLE,
    val layerShowThumbnails: Boolean = true,
    /** The vector eraser: remove whole lines instead of cutting away the touched part. */
    val vectorEraseWholeLine: Boolean = false,
    /** The vector eraser: cut lines back to their crossings; wins over [vectorEraseWholeLine]. */
    val vectorEraseUpToIntersection: Boolean = false,
    /** The vector magnet: new vector lines snap their ends onto nearby lines. */
    val vectorMagnet: Boolean = false,
    /** Vector magnet reach, 0 to 1. */
    val vectorMagnetStrength: Float = .5f,
    /** Vector magnet pulls the whole line onto lines it runs along, not only its ends. */
    val vectorMagnetWholeLine: Boolean = false,
    /** Fill and automatic selection see vector layers as their centre lines. */
    val fillVectorCenterLines: Boolean = false,
    val layerShowDetails: Boolean = true,
    val layerShowProperties: Boolean = true,
    val layerShowCommands: Boolean = true,
    val layerCommandsAtBottom: Boolean = false,
    val showToolbar: Boolean = true,
    val toolbarOffsetXDp: Float = 16f,
    val toolbarOffsetYDp: Float = 16f,
    /** The selection launcher's buttons ([SelectionLauncherLayout]); empty is its default set. */
    val selectionLauncherItems: String = "",
    val selectionStudioXDp: Float = -1f,
    val selectionStudioYDp: Float = -1f,
    val verticalToolbar: Boolean = true,
    val toolbarDock: ToolbarDock = ToolbarDock.LEFT,
    val toolPaletteLayout: String = ToolPaletteLayout.encode(ToolPaletteLayout.defaultEntries),
    /** The current tool's options float in a context bar; off, they sit in the column beside the tool rail. */
    val contextBar: Boolean = true,
    /** How far the context bar was dragged from its place at the bottom centre of the canvas area, in dp. */
    val contextBarXDp: Float = 0f,
    val contextBarYDp: Float = 0f,
    /** The context bar's one-tap sizes, the user's own; pixel-art pages keep a whole-pixel list. */
    val contextBarSizePresets: List<Float> = BrushSizePresets.DEFAULT,
    val contextBarPixelSizePresets: List<Float> = BrushSizePresets.PIXEL_DEFAULT,
    /** The current tool's options are shown, in the context bar or the side column. */
    val showToolOptions: Boolean = true,
    /** The rail of panel buttons, colours and settings beside the canvas, on the right unless moved left. */
    val showPanelRail: Boolean = true,
    val panelRailLeft: Boolean = false,
    val singleFingerDoubleTapUndo: Boolean = true,
    val twoFingerDoubleTapUndo: Boolean = true,
    val threeFingerTapRedo: Boolean = true,
    /** Procreate gesture controls: a still finger samples a colour after this delay. */
    /** A finger held still on the canvas does something; what, [touchHoldPalette] says. */
    val touchHoldEyedropper: Boolean = true,
    /** The hold opens the radial quick palette (Rails); off, it samples colour (Procreate). */
    val touchHoldPalette: Boolean = true,
    /** Pixel-art pages show a grid between pixels when zoomed in far enough. */
    val pixelGrid: Boolean = true,
    /** Pixel strokes that cross one edge carry on from the opposite edge, for seamless tiles. */
    val pixelWrap: Boolean = false,
    /** A tile or isometric guide grid over pixel art. */
    val pixelGuideGrid: app.inkloom.pixel.PixelGuideGrid = app.inkloom.pixel.PixelGuideGrid.NONE,
    /** Painting in a tile paints every identical tile on the guide grid. */
    val pixelLinkedTiles: Boolean = false,
    val touchHoldEyedropperDelayMillis: Long = 400L,
    /** Four-finger tap hides the panels and toolbar; tap again to bring them back. */
    val fourFingerTapFullScreen: Boolean = true,
    /** A fast pinch in snaps the page to fit. */
    val quickPinchToFit: Boolean = true,
    /** Three fingers scrubbing side to side clear the current layer (one undo step). */
    val threeFingerScrubClear: Boolean = true,
    /** Holding the undo or redo tap repeats it, faster the longer the fingers stay. */
    val holdToRepeatUndo: Boolean = true,
    val twoFingerRotation: Boolean = true,
    /** One-finger horizontal flick at fit zoom turns the page when the finger is not drawing. */
    val swipeToTurnPages: Boolean = true,
    /** Pages stacked in one vertical strip instead of one page at a time. */
    val continuousPages: Boolean = false,
    /** Changed files are backed up inside the app every [autoBackupMinutes], keeping [autoBackupKeep] each. */
    val autoBackup: Boolean = true,
    val autoBackupMinutes: Int = 10,
    val autoBackupKeep: Int = 3,
    /** Preferences > Performance > Number of undo. */
    val undoSteps: Int = app.inkloom.engine.v5.history.EngineTransactionJournal.DEFAULT_CAPACITY,
    /** The tablet modifier key: a floating on-canvas key that holds or latches [modifierKeyAssignment]. */
    val modifierKey: Boolean = false,
    val modifierKeyAssignment: ModifierKeyAssignment = ModifierKeyAssignment.SHIFT,
    val modifierKeyX: Float = ModifierKeyPlacement.DEFAULT_X,
    val modifierKeyY: Float = ModifierKeyPlacement.DEFAULT_Y,
    val symmetryMode: SymmetryMode = SymmetryMode.NONE,
    val symmetryCenterX: Float = .5f,
    val symmetryCenterY: Float = .5f,
    val symmetryAngleDegrees: Float = 0f,
    /** Symmetry ruler: copies around the centre, 2–32. */
    val symmetryLines: Int = 6,
    /** Symmetry ruler: turn copies without mirroring them. */
    val symmetryRotationOnly: Boolean = false,
    val rulerEnabled: Boolean = false,
    val rulerCenterX: Float = .5f,
    val rulerCenterY: Float = .5f,
    val rulerAngleDegrees: Float = 0f,
    val rulerSnapDegrees: Float = 15f,
    val gridSnapEnabled: Boolean = false,
    val gridSpacing: Float = 64f,
    val alignmentGuidesEnabled: Boolean = false,
    val verticalGuideX: Float = .5f,
    val horizontalGuideY: Float = .5f,
    val perspectiveGuideMode: PerspectiveGuideMode = PerspectiveGuideMode.NONE,
    val perspectiveGuideAssisted: Boolean = true,
    val perspectiveGuideEditing: Boolean = false,
    val perspectivePoint1X: Float = .5f,
    val perspectivePoint1Y: Float = .42f,
    val perspectivePoint2X: Float = .88f,
    val perspectivePoint2Y: Float = .42f,
    val perspectivePoint3X: Float = .5f,
    val perspectivePoint3Y: Float = .12f,
    val specialRulerMode: SpecialRulerMode = SpecialRulerMode.NONE,
    val specialRulerAssisted: Boolean = true,
    val specialRulerEditing: Boolean = false,
    val specialRulerCenterX: Float = .5f,
    val specialRulerCenterY: Float = .5f,
    val specialRulerAngleDegrees: Float = 0f,
    val specialRulerSpacing: Float = 64f,
    /** Curve rulers: x, y of the reference curve's start, middle and end; empty uses the default curve. */
    val specialRulerCurve: List<Float> = emptyList(),
    val stylusPrimaryButton: StylusButtonAction = StylusButtonAction.ERASER,
    val stylusSecondaryButton: StylusButtonAction = StylusButtonAction.EYEDROPPER,
    val stylusPrimaryTrigger: ShortcutTrigger = ShortcutTrigger.HOLD,
    val stylusSecondaryTrigger: ShortcutTrigger = ShortcutTrigger.HOLD,
    /** The third side button of a three-button pen. */
    val stylusThirdButton: StylusButtonAction = StylusButtonAction.ERASER,
    val stylusThirdTrigger: ShortcutTrigger = ShortcutTrigger.HOLD,
    val globalMotionFiltering: Float = 0f,
    val globalMotionExpression: Float = 0f,
    val globalStrokeStabilization: Float = 0f,
    /** Stabilizer level for every stroke (StabilizerLevel): 0 off, 1..15, S-1..S-7 as 16..22. */
    val stabilizerLevel: Int = 0,
    /** Fluid painting feel: the paint-blend brush set and the stabilizer level up front. Off keeps the standard feel. */
    val fluidPainting: Boolean = false,
    val pressureSensitivity: Float = 1f,
    val pressureMinimumInput: Float = 0f,
    val pressureMaximumInput: Float = 1f,
    val pressureResponseCurve: List<Float> = PressureResponseCurve.LINEAR,
    val showInputDiagnostics: Boolean = false,
    val showStrokeTraceOverlay: Boolean = false,
    val penSize: Float = 5f,
    val penOpacity: Float = 1f,
    /** Durable drawing selection. Temporary stylus-button/tool overrides never mutate these. */
    val persistentDrawingTool: EditorTool = EditorTool.PEN,
    val persistentBrushPresetId: String = "system-g-pen",
    /** The tool kind of each user brush group the user moved; others follow their names. */
    val brushGroupKinds: Map<String, BrushToolKind> = emptyMap(),
    /** The brush each tool kind last drew with, so its rail button returns to it. */
    val brushKindBrushes: Map<BrushToolKind, String> = emptyMap(),
    val highlighterSize: Float = 28f,
    val highlighterOpacity: Float = .35f,
    val eraserSize: Float = 24f,
    val eraserPreset: EraserPreset = EraserPreset.NORMAL_FREE,
    val selectionShape: SelectionShape = SelectionShape.FREEFORM,
    val selectionBrushSize: Float = 42f,
    /** Selection pen and eraser edge, five steps from softest (0) to hardest (4, the reference app's default). */
    val selectionPenHardness: Int = 4,
    val selectionPenPressureSize: Boolean = false,
    val selectionPenMinSize: Float = 0f,
    val selectionPenDensity: Float = 1f,
    val selectionPenPressureDensity: Boolean = false,
    val selectionPenMinDensity: Float = 0f,
    val selectionThreshold: Float = .25f,
    /** Magic wand: only the touched, connected area; off selects that colour everywhere. */
    val selectionContiguous: Boolean = true,
    /** Magic wand: the transparent area enclosed by lines, as the bucket's [fillEnclosedTransparent]. */
    val selectionEnclosedTransparent: Boolean = true,
    /** Magic wand: the enclosed area's transparency tolerance, 0..255. */
    val selectionTransparencyTolerance: Int = 0,
    /** Magic wand "Close gap": 0 off, then small, medium and large gaps in the line art are bridged. */
    val selectionCloseGapLevel: Int = 0,
    /** Lasso selection mode: off closes a freehand lasso on pen-up (Single stroke), on keeps adding strokes (Multiple input). */
    val lassoMultipleInput: Boolean = false,
    val selectionMaskVisibility: Float = .25f,
    /** How a transform's result is resampled (Transform > Resampling > On OK, and the Selection tool's Interpolation). */
    val selectionInterpolation: app.inkloom.engine.v5.tools.SelectionInterpolation = app.inkloom.engine.v5.tools.SelectionInterpolation.BICUBIC,
    /** Transform > Resampling while a handle is dragged: nearest or bilinear. */
    val transformDragResampling: app.inkloom.engine.v5.tools.SelectionInterpolation = app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR,
    /** Transform > Resampling once the handle is let go. */
    val transformPreviewResampling: app.inkloom.engine.v5.tools.SelectionInterpolation = app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR,
    val selectionMode: SelectionMode = SelectionMode.REPLACE,
    val selectionFilter: SelectionFilter = SelectionFilter.ALL,
    val referenceTarget: ReferenceTarget = ReferenceTarget.ALL_VISIBLE,
    /** The kind Refer multiple had when last switched off, so switching it on again brings it back. */
    val referenceMultipleTarget: ReferenceTarget = ReferenceTarget.ALL_VISIBLE,
    /** Refer to of the selection tool's Auto select, Smart border and Shrink selection, kept apart from the Fill tool's: each tool keeps its own. */
    val autoSelectReferenceTarget: ReferenceTarget = ReferenceTarget.ACTIVE_LAYER,
    val excludeDraftLayersFromReference: Boolean = true,
    /** "Exclude locked layers" for Fill/automatic selection references; off by default. */
    val excludeLockedLayersFromReference: Boolean = false,
    /** "Exclude editing layer": refer to other layers while filling the current one. */
    val excludeActiveLayerFromReference: Boolean = false,
    val excludePaperFromReference: Boolean = false,
    val excludeImportedBackgroundFromReference: Boolean = false,
    val excludeTextFromReference: Boolean = false,
    val eyedropperReferenceTarget: ReferenceTarget = ReferenceTarget.ALL_VISIBLE,
    val eyedropperIncludePaper: Boolean = true,
    val correctLineMode: CorrectLineMode = CorrectLineMode.SMOOTH,
    val correctLineAmount: Float = .55f,
    /** Control point, Adjust line width and Pinch vector line settings ([VectorEditOptions]). */
    val vectorEditOptions: String = "",
    val rulerToolMode: RulerToolMode = RulerToolMode.STRAIGHT,
    val rulerPolygonSides: Int = 6,
    /** The Perspective ruler sub tool's Content of process. */
    val perspectiveProcess: app.inkloom.document.PerspectiveProcess = app.inkloom.document.PerspectiveProcess.ADD_VANISHING_POINT,
    /** The shape tool's output in notebooks and in canvas or pixel files: page objects or brush strokes. */
    val notebookShapeOutput: app.inkloom.document.ShapeOutput = app.inkloom.document.ShapeOutput.OBJECT,
    val pictureShapeOutput: app.inkloom.document.ShapeOutput = app.inkloom.document.ShapeOutput.BRUSH,
    val figureKind: app.inkloom.document.FigureKind = app.inkloom.document.FigureKind.LINE,
    val figurePolygonSides: Int = 5,
    /** Figure Tool property for Direct draw. */
    val figureOptions: FigureOptions = FigureOptions(),
    /** Snap to ruler: strokes starting near a ruler follow it. */
    val snapToRulers: Boolean = true,
    /** Preferences > Canvas, Cursor, Tool and Performance settings ([CanvasPreferences]). */
    val canvasPreferences: String = "",
    /** Each tool's Enable snapping, and Fill's and Auto select's Snap to symmetry ruler ([ToolRulerSnapping]). */
    val toolRulerSnapping: String = "",
    /** View menu snap and grid switches and Grid/Ruler bar settings ([ViewSnapCodec]). */
    val viewSnap: String = "",
    /** File > New's saved size presets ([CanvasPresetCodec]). */
    val canvasPresets: String = "",
    /** Modifier Key Settings as the user changed them ([app.inkloom.ui.ModifierKeySettings]). */
    val modifierKeySettings: String = "",
    /** Preferences > Color conversion: the RGB and CMYK profiles (asset paths, empty for none) and the rendering intent. */
    val colorRgbProfile: String = "",
    val colorCmykProfile: String = "",
    val colorIntent: String = "RELATIVE",
    /** Align/Distribute: text by its drawn pixels (off: its frame), vector layers by their paths (off: their pixels). */
    val alignToTextPixels: Boolean = true,
    val alignToVectorPaths: Boolean = true,
    val frameToolMode: app.inkloom.document.FrameToolMode = app.inkloom.document.FrameToolMode.DIVIDE,
    val frameDivision: app.inkloom.document.FrameDivision = app.inkloom.document.FrameDivision.BORDER_ONLY,
    /** Keep gutters aligned: which frames follow a dragged frame side or corner. */
    val frameGutterKeep: app.inkloom.document.FrameGutterKeep = app.inkloom.document.FrameGutterKeep.HORIZONTAL_ADJACENT,
    /** Gutters between divided frames, in page units: left–right and top–bottom. */
    val frameHorizontalGutter: Float = 50f,
    val frameVerticalGutter: Float = 20f,
    val shortcutBindings: List<ShortcutBinding> = DefaultShortcutResolver.defaultBindings,
    val shortcutAxisBindings: List<AxisShortcutBinding> = emptyList(),
    val shortcutButtonBindings: List<ButtonShortcutBinding> = emptyList(),
    val shortcutBrushGroupTargets: ShortcutBrushGroupTargets = ShortcutBrushGroupTargets(),
    val toolboxQuickSlots: List<ToolboxQuickSlot> = ToolboxQuickSlots.normalize(emptyList()),
    val rasterFilterPresets: List<RasterFilterPreset> = emptyList(),
    /** The radial quick palette's slots as command ids, clockwise from the top. */
    val quickPaletteCommands: List<String> = QuickPaletteCommands.DEFAULT,
    val autoActions: List<AutoAction> = emptyList(),
    /** Names of the auto action sets; each action names its set. */
    val autoActionSets: List<AutoActionSet> = emptyList(),
    /** Quick Access palette: its sets of buttons. */
    val quickAccess: QuickAccess = QuickAccess(),
)

enum class LibraryLayout { GRID, LIST, COMPACT_GRID }

enum class StylusButtonAction {
    ERASER,
    LASSO,
    HAND,
    EYEDROPPER,
    UNDO,
    REDO,
    NONE;

    val isCommand: Boolean get() = this == UNDO || this == REDO
}

enum class ToolbarDock { FREE, TOP, BOTTOM, LEFT, RIGHT }
enum class SelectionShape {
    FREEFORM, RECTANGLE, ELLIPSE, BRUSH, SMART_BORDER, MAGIC_WAND,
    /** Corners placed by taps, joined by straight edges. */
    POLYLINE,
    /** A loose lasso that closes onto the drawn content inside it. */
    SHRINK,
    /** Object tool: a tap picks one vector line of the vector layer being edited. */
    OBJECT;

    /** Dragging traces a path, rather than spanning two corners or picking a point. */
    val tracesPath: Boolean get() = this == FREEFORM || this == BRUSH || this == SHRINK
}
enum class SelectionMode { REPLACE, ADD, SUBTRACT, INTERSECT }
enum class SelectionFilter { ALL, ACTIVE_LAYER, CURRENT_BRUSH, CURRENT_COLOR }
enum class ReferenceTarget { ALL_VISIBLE, ACTIVE_LAYER, REFERENCE_LAYERS, SELECTED_LAYERS, FOLDER_LAYERS }

class AppSettingsStore(context: Context) {
    private companion object {
        const val INPUT_GESTURES_VERSION_KEY = "inputGesturesVersion"
        const val INPUT_GESTURES_VERSION = 3
        // 2: the cel shortcuts joined the defaults.
        // 3: J for the Blend tool, where it is free.
        // 4: the command keys (X, C, W, G, Y, Ctrl+T, Ctrl+G and the rest), where they are free; O picks Object.
        // 5: / for Zoom and K for Move layer, where they are free.
        // 6: the standard keys: [ smaller and ] larger, U and B cycle their tools, D, 0 and Ctrl+B where they are free.
        // 9: View keys: Ctrl+R Ruler bar, Ctrl+1 / 2 / 3 Snap to ruler, special ruler and grid, where unchanged or free.
        const val SHORTCUT_DEFAULTS_VERSION = LegacyShortcutImport.DEFAULTS_VERSION
    }

    private val preferences = context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE)
    private val systemLanguage = UiLanguage.fromLanguageTag(context.resources.configuration.locales[0]?.toLanguageTag())
    private val workspace = EditorWorkspaceStore(context)
    private var lastToolRail: ToolRailLayout? = null

    fun load(): AppSettings {
        val savedShortcutVersion = preferences.getInt("shortcutDefaultsMigrationVersion",0)
        if (savedShortcutVersion < SHORTCUT_DEFAULTS_VERSION) {
            val bindings=ShortcutBindingCodec.decode(preferences.getString("shortcutBindings",null))
            check(preferences.edit().putString("shortcutBindings",ShortcutBindingCodec.encode(LegacyShortcutImport.migrated(bindings, savedShortcutVersion)))
                .putInt("shortcutDefaultsMigrationVersion",SHORTCUT_DEFAULTS_VERSION).commit()) { "Could not migrate shortcuts" }
        }
        val savedInputVersion = preferences.getInt(INPUT_GESTURES_VERSION_KEY, 0)
        val migrateCanvasRotation = savedInputVersion < 2
        val pressureMinimum = preferences.getFloat("pressureMinimumInput", 0f).coerceIn(0f, .95f)
        val pressureMaximum = preferences.getFloat("pressureMaximumInput", 1f).coerceIn(pressureMinimum + .05f, 1f)
        val popupSize = BrushPopupSettings.stored(preferences.getFloat("brushPopupWidthDp", BrushPopupSettings.DEFAULT_WIDTH_DP),
            preferences.getFloat("brushPopupHeightDp", BrushPopupSettings.DEFAULT_HEIGHT_DP))
        val loaded = AppSettings(
            language = enumValue(preferences.getString("language", null), systemLanguage),
            uiGrayTheme = UiGrayTheme.decode(preferences.getString("uiGrayTheme", null)),
            interfaceScale = InterfaceScale.stored(preferences.getFloat(InterfaceScale.PREFERENCE_KEY, InterfaceScale.AUTO)),
            libraryLayout = enumValue(preferences.getString("libraryLayout", null), LibraryLayout.GRID),
            fingerDrawing = preferences.getBoolean("fingerDrawing", false),
            drawAndHoldEnabled = preferences.getBoolean("drawAndHoldEnabled", true),
            drawAndHoldDelayMillis = preferences.getLong("drawAndHoldDelayMillis", 650L).coerceIn(300L, 1500L),
            fillSensitivity = preferences.getFloat("fillSensitivity", .25f),
            fillCloseGapPixels = preferences.getFloat("fillCloseGapPixels", 0f).coerceIn(0f, 100f),
            fillAreaScalingPixels = preferences.getFloat("fillAreaScalingPixels", 0f).coerceIn(-64f, 64f),
            fillTargetMode = enumValue(preferences.getString("fillTargetMode", null), FillTargetMode.TOUCHED_COLOR),
            fillTargetColor = preferences.getInt("fillTargetColor", android.graphics.Color.WHITE),
            fillExpansionShape = enumValue(preferences.getString("fillExpansionShape", null), FillExpansionShape.ROUND),
            fillAntiAlias = preferences.getBoolean("fillAntiAlias", true),
            fillConnectedOnly = preferences.getBoolean("fillConnectedOnly", true),
            fillNarrowAreas = preferences.getBoolean("fillNarrowAreas", false),
            // Settings saved before the enclosed area keep the colour range they had.
            fillEnclosedTransparent = preferences.getBoolean("fillEnclosedTransparent", !preferences.contains("fillConnectedOnly")),
            fillTransparencyTolerance = preferences.getInt("fillTransparencyTolerance", 0).coerceIn(0, 255),
            fillSubTool = enumValue(preferences.getString("fillSubTool", null), FillSubTool.BUCKET),
            fillBlendMode = enumValue(preferences.getString("fillBlendMode", null), app.inkloom.brushpresetv5.BrushBlendMode.NORMAL),
            gradientKind = enumValue(preferences.getString("gradientKind", null), GradientKind.LINEAR),
            gradientEdgeMode = enumValue(preferences.getString("gradientEdgeMode", null), GradientEdgeMode.CLAMP),
            gradientReverse = preferences.getBoolean("gradientReverse", false),
            gradientDither = preferences.getBoolean("gradientDither", true),
            gradientBlendMode = enumValue(preferences.getString("gradientBlendMode", null), app.inkloom.brushpresetv5.BrushBlendMode.NORMAL),
            gradientCreatesLayer = preferences.getBoolean("gradientCreatesLayer", false),
            gradientStartFromCenter = preferences.getBoolean("gradientStartFromCenter", false),
            gradientContourPaint = preferences.getBoolean("gradientContourPaint", false),
            gradientEllipseRatio = preferences.getFloat("gradientEllipseRatio", .6f).takeIf(Float::isFinite)?.coerceIn(.1f, 1f) ?: .6f,
            gradientAngleSnapEnabled = preferences.getBoolean("gradientAngleSnapEnabled", false),
            gradientAngleSnapDegrees = preferences.getFloat("gradientAngleSnapDegrees", 45f).takeIf(Float::isFinite)?.coerceIn(1f, 90f) ?: 45f,
            gradientStops = GradientStopCodec.decode(preferences.getString("gradientStops", null)),
            gradientPresets = preferences.getString("gradientPresets", null)?.let { encoded ->
                GradientPresetLibraryCodec.decode(encoded.encodeToByteArray()).getOrDefault(GradientPresetLibrary())
            } ?: GradientPresetLibrary(),
            liquifyStrengthScale = preferences.getFloat("liquifyStrengthScale", 1f).takeIf(Float::isFinite)?.coerceIn(0f, 2f) ?: 1f,
            liquifyDistortion = preferences.getFloat("liquifyDistortion", 0f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
            liquifyMomentum = preferences.getFloat("liquifyMomentum", 0f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
            cloneAligned = preferences.getBoolean("cloneAligned", true),
            toolPropertyPins = ToolPropertyPins.decode(preferences.getString("toolPropertyPins", null)),
            textTool = TextToolSettings.decode(preferences.getString("textTool", null)),
            exportPresets = ExportPresets.decode(preferences.getString("exportPresets", null)),
            balloonTool = BalloonToolSettings.decode(preferences.getString("balloonTool", null)),
            brushGridLayout = preferences.getBoolean("brushGridLayout", false),
            brushPages = preferences.getString("brushPages", null).orEmpty(),
            brushTree = preferences.getString("brushTree", null).orEmpty(),
            brushCategoryWidthDp = preferences.getFloat("brushCategoryWidthDp",120f).takeIf(Float::isFinite)?.coerceIn(56f,360f) ?: 120f,
            brushSizeScale = BrushSizeScale.decode(preferences.getString("brushSizeScale", null)),
            brushPopupWidthDp = popupSize.first,
            brushPopupHeightDp = popupSize.second,
            brushPopupSplit = BrushPopupSettings.split(preferences.getFloat("brushPopupSplit", BrushPopupSettings.DEFAULT_SPLIT)),
            layerPanelDualList = preferences.getBoolean("layerPanelDualList", false),
            layerPanelSplitFraction = preferences.getFloat("layerPanelSplitFraction", .5f).takeIf(Float::isFinite)?.coerceIn(.2f, .8f) ?: .5f,
            layerRowDensity = enumValue(preferences.getString("layerRowDensity", null), LayerRowDensity.COMFORTABLE),
            layerShowThumbnails = preferences.getBoolean("layerShowThumbnails", true),
            vectorEraseWholeLine = preferences.getBoolean("vectorEraseWholeLine", false),
            vectorEraseUpToIntersection = preferences.getBoolean("vectorEraseUpToIntersection", false),
            vectorMagnet = preferences.getBoolean("vectorMagnet", false),
            vectorMagnetStrength = preferences.getFloat("vectorMagnetStrength", .5f).coerceIn(0f, 1f),
            vectorMagnetWholeLine = preferences.getBoolean("vectorMagnetWholeLine", false),
            fillVectorCenterLines = preferences.getBoolean("fillVectorCenterLines", false),
            layerShowDetails = preferences.getBoolean("layerShowDetails", true),
            layerShowProperties = preferences.getBoolean("layerShowProperties", true),
            layerShowCommands = preferences.getBoolean("layerShowCommands", true),
            layerCommandsAtBottom = preferences.getBoolean("layerCommandsAtBottom", false),
            selectionLauncherItems = preferences.getString("selectionLauncherItems", null).orEmpty(),
            selectionStudioXDp = preferences.getFloat("selectionStudioXDp", -1f).takeIf(Float::isFinite)?.coerceIn(-1f, 2400f) ?: -1f,
            selectionStudioYDp = preferences.getFloat("selectionStudioYDp", -1f).takeIf(Float::isFinite)?.coerceIn(-1f, 2400f) ?: -1f,
            singleFingerDoubleTapUndo = preferences.getBoolean("singleFingerDoubleTapUndo", true),
            twoFingerDoubleTapUndo = preferences.getBoolean("twoFingerDoubleTapUndo", true),
            threeFingerTapRedo = preferences.getBoolean("threeFingerTapRedo", true),
            touchHoldEyedropper = preferences.getBoolean("touchHoldEyedropper", true),
            touchHoldPalette = preferences.getBoolean("touchHoldPalette", true),
            pixelGrid = preferences.getBoolean("pixelGrid", true),
            pixelWrap = preferences.getBoolean("pixelWrap", false),
            pixelGuideGrid = app.inkloom.pixel.PixelGuideGrid.decode(preferences.getString("pixelGuideGrid", null)),
            pixelLinkedTiles = preferences.getBoolean("pixelLinkedTiles", false),
            touchHoldEyedropperDelayMillis = preferences.getLong("touchHoldEyedropperDelayMillis", 400L).coerceIn(100L, 1500L),
            fourFingerTapFullScreen = preferences.getBoolean("fourFingerTapFullScreen", true),
            quickPinchToFit = preferences.getBoolean("quickPinchToFit", true),
            threeFingerScrubClear = preferences.getBoolean("threeFingerScrubClear", true),
            holdToRepeatUndo = preferences.getBoolean("holdToRepeatUndo", true),
            swipeToTurnPages = preferences.getBoolean("swipeToTurnPages", true),
            continuousPages = preferences.getBoolean("continuousPages", false),
            autoBackup = preferences.getBoolean("autoBackup", true),
            autoBackupMinutes = preferences.getInt("autoBackupMinutes", 10).takeIf { it in app.inkloom.document.AutoBackupService.INTERVALS } ?: 10,
            undoSteps = preferences.getInt("undoSteps", app.inkloom.engine.v5.history.EngineTransactionJournal.DEFAULT_CAPACITY).coerceIn(app.inkloom.engine.v5.history.EngineTransactionJournal.MINIMUM_CAPACITY, app.inkloom.engine.v5.history.EngineTransactionJournal.MAXIMUM_CAPACITY),
            autoBackupKeep = preferences.getInt("autoBackupKeep", 3).takeIf { it in app.inkloom.document.AutoBackupService.GENERATIONS } ?: 3,
            modifierKey = preferences.getBoolean("modifierKey", false),
            modifierKeyAssignment = enumValue(preferences.getString("modifierKeyAssignment", null), ModifierKeyAssignment.SHIFT),
            modifierKeyX = ModifierKeyPlacement.clamp(preferences.getFloat("modifierKeyX", ModifierKeyPlacement.DEFAULT_X), ModifierKeyPlacement.DEFAULT_X),
            modifierKeyY = ModifierKeyPlacement.clamp(preferences.getFloat("modifierKeyY", ModifierKeyPlacement.DEFAULT_Y), ModifierKeyPlacement.DEFAULT_Y),
            twoFingerRotation = if (migrateCanvasRotation) true else preferences.getBoolean("twoFingerRotation", true),
            symmetryMode = enumValue(preferences.getString("symmetryMode", null), SymmetryMode.NONE),
            symmetryCenterX = preferences.getFloat("symmetryCenterX", .5f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f,
            symmetryCenterY = preferences.getFloat("symmetryCenterY", .5f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f,
            symmetryAngleDegrees = app.inkloom.document.SymmetryGuideState.normalizeAngle(preferences.getFloat("symmetryAngleDegrees", 0f)),
            symmetryLines = app.inkloom.document.SymmetryLines.clamp(preferences.getInt("symmetryLines", 6)),
            symmetryRotationOnly = preferences.getBoolean("symmetryRotationOnly", false),
            rulerEnabled = preferences.getBoolean("rulerEnabled", false),
            rulerCenterX = preferences.getFloat("rulerCenterX", .5f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f,
            rulerCenterY = preferences.getFloat("rulerCenterY", .5f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f,
            rulerAngleDegrees = app.inkloom.document.RulerGuideState.normalizeAngle(preferences.getFloat("rulerAngleDegrees", 0f)),
            rulerSnapDegrees = preferences.getFloat("rulerSnapDegrees", 15f).takeIf(Float::isFinite)?.coerceIn(1f, 90f) ?: 15f,
            gridSnapEnabled = preferences.getBoolean("gridSnapEnabled", false),
            gridSpacing = preferences.getFloat("gridSpacing", 64f).takeIf(Float::isFinite)?.coerceIn(app.inkloom.document.CanvasGuideState.MIN_GAP, app.inkloom.document.CanvasGuideState.MAX_GAP) ?: 64f,
            alignmentGuidesEnabled = preferences.getBoolean("alignmentGuidesEnabled", false),
            verticalGuideX = preferences.getFloat("verticalGuideX", .5f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f,
            horizontalGuideY = preferences.getFloat("horizontalGuideY", .5f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f,
            perspectiveGuideMode = enumValue(preferences.getString("perspectiveGuideMode", null), PerspectiveGuideMode.NONE),
            perspectiveGuideAssisted = preferences.getBoolean("perspectiveGuideAssisted", true),
            perspectiveGuideEditing = preferences.getBoolean("perspectiveGuideEditing", false),
            perspectivePoint1X = preferences.getFloat("perspectivePoint1X", .5f).takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .5f,
            perspectivePoint1Y = preferences.getFloat("perspectivePoint1Y", .42f).takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .42f,
            perspectivePoint2X = preferences.getFloat("perspectivePoint2X", .88f).takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .88f,
            perspectivePoint2Y = preferences.getFloat("perspectivePoint2Y", .42f).takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .42f,
            perspectivePoint3X = preferences.getFloat("perspectivePoint3X", .5f).takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .5f,
            perspectivePoint3Y = preferences.getFloat("perspectivePoint3Y", .12f).takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .12f,
            specialRulerMode = enumValue(preferences.getString("specialRulerMode", null), SpecialRulerMode.NONE),
            specialRulerAssisted = preferences.getBoolean("specialRulerAssisted", true),
            specialRulerEditing = preferences.getBoolean("specialRulerEditing", false),
            specialRulerCenterX = preferences.getFloat("specialRulerCenterX", .5f).takeIf(Float::isFinite)?.coerceIn(-2f, 3f) ?: .5f,
            specialRulerCenterY = preferences.getFloat("specialRulerCenterY", .5f).takeIf(Float::isFinite)?.coerceIn(-2f, 3f) ?: .5f,
            specialRulerAngleDegrees = app.inkloom.document.RulerGuideState.normalizeAngle(preferences.getFloat("specialRulerAngleDegrees", 0f)),
            specialRulerSpacing = preferences.getFloat("specialRulerSpacing", 64f).takeIf(Float::isFinite)?.coerceIn(16f, 400f) ?: 64f,
            specialRulerCurve = app.inkloom.document.SpecialCurveRulers.decode(preferences.getString("specialRulerCurve", null)),
            stylusPrimaryButton = enumValue(preferences.getString("stylusPrimaryButton", null), StylusButtonAction.ERASER),
            // Lasso was the second button's default until the third button was read; untouched, it becomes the eyedropper.
            stylusSecondaryButton = enumValue(preferences.getString("stylusSecondaryButton", null), StylusButtonAction.EYEDROPPER).let { saved ->
                if (saved == StylusButtonAction.LASSO && !preferences.contains("stylusThirdButton")) StylusButtonAction.EYEDROPPER else saved
            },
            stylusPrimaryTrigger = enumValue(preferences.getString("stylusPrimaryTrigger", null), ShortcutTrigger.HOLD),
            stylusSecondaryTrigger = enumValue(preferences.getString("stylusSecondaryTrigger", null), ShortcutTrigger.HOLD),
            stylusThirdButton = enumValue(preferences.getString("stylusThirdButton", null), StylusButtonAction.ERASER),
            stylusThirdTrigger = enumValue(preferences.getString("stylusThirdTrigger", null), ShortcutTrigger.HOLD),
            globalMotionFiltering = preferences.getFloat("globalMotionFiltering", 0f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
            globalMotionExpression = preferences.getFloat("globalMotionExpression", 0f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
            globalStrokeStabilization = preferences.getFloat("globalStrokeStabilization", 0f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
            stabilizerLevel = app.inkloom.engine.v5.stroke.StabilizerLevel.normalize(preferences.getInt("stabilizerLevel", 0)),
            fluidPainting = preferences.getBoolean("fluidPainting", false),
            pressureSensitivity = preferences.getFloat("pressureSensitivity", 1f).coerceIn(.25f, 2.5f),
            pressureMinimumInput = pressureMinimum,
            pressureMaximumInput = pressureMaximum,
            pressureResponseCurve = PressureResponseCurve.decode(preferences.getString("pressureResponseCurve", null)),
            contextBarSizePresets = BrushSizePresets.decode(preferences.getString("contextBarSizePresets", null), pixel = false),
            contextBarPixelSizePresets = BrushSizePresets.decode(preferences.getString("contextBarPixelSizePresets", null), pixel = true),
            showInputDiagnostics = preferences.getBoolean("showInputDiagnostics", false),
            showStrokeTraceOverlay = preferences.getBoolean("showStrokeTraceOverlay", false),
            penSize = app.inkloom.document.BrushSizeLimits.clamp(preferences.getFloat("penSize", 5f), 5f),
            penOpacity = preferences.getFloat("penOpacity", 1f).coerceIn(.05f, 1f),
            persistentDrawingTool = enumValue(
                preferences.getString("persistentDrawingTool", null),
                EditorTool.PEN,
            ),
            persistentBrushPresetId = preferences.getString("persistentBrushPresetId", "system-g-pen")
                ?.trim()?.take(160).orEmpty().ifBlank { "system-g-pen" },
            brushGroupKinds = BrushToolKinds.decodeGroupKinds(preferences.getString("brushGroupKinds", null)),
            brushKindBrushes = BrushToolKinds.decodeKindBrushes(preferences.getString("brushKindBrushes", null)),
            highlighterSize = app.inkloom.document.BrushSizeLimits.clamp(preferences.getFloat("highlighterSize", 28f), 28f),
            highlighterOpacity = preferences.getFloat("highlighterOpacity", .35f).coerceIn(.05f, 1f),
            eraserSize = app.inkloom.document.BrushSizeLimits.clamp(preferences.getFloat("eraserSize", 24f), 24f),
            eraserPreset = enumValue(preferences.getString("eraserPreset", null), EraserPreset.NORMAL_FREE),
            selectionShape = enumValue(preferences.getString("selectionShape", null), SelectionShape.FREEFORM),
            selectionBrushSize = preferences.getFloat("selectionBrushSize", 42f).coerceIn(4f, 300f),
            selectionPenHardness = preferences.getInt("selectionPenHardness", 4).coerceIn(0, 4),
            selectionPenPressureSize = preferences.getBoolean("selectionPenPressureSize", false),
            selectionPenMinSize = preferences.getFloat("selectionPenMinSize", 0f).coerceIn(0f, 1f),
            selectionPenDensity = preferences.getFloat("selectionPenDensity", 1f).coerceIn(0f, 1f),
            selectionPenPressureDensity = preferences.getBoolean("selectionPenPressureDensity", false),
            selectionPenMinDensity = preferences.getFloat("selectionPenMinDensity", 0f).coerceIn(0f, 1f),
            selectionMaskVisibility = preferences.getFloat("selectionMaskVisibility", .25f).coerceIn(0f, 1f),
            selectionThreshold = preferences.getFloat("selectionThreshold", .25f).coerceIn(0f, 1f),
            selectionContiguous = preferences.getBoolean("selectionContiguous", true),
            selectionEnclosedTransparent = preferences.getBoolean("selectionEnclosedTransparent", !preferences.contains("selectionContiguous")),
            selectionTransparencyTolerance = preferences.getInt("selectionTransparencyTolerance", 0).coerceIn(0, 255),
            selectionCloseGapLevel = preferences.getInt("selectionCloseGapLevel", 0).coerceIn(0, 3),
            lassoMultipleInput = preferences.getBoolean("lassoMultipleInput", false),
            selectionInterpolation = enumValue(preferences.getString("selectionInterpolation", null), app.inkloom.engine.v5.tools.SelectionInterpolation.BICUBIC),
            transformDragResampling = enumValue(preferences.getString("transformDragResampling", null), app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR)
                .takeIf { it == app.inkloom.engine.v5.tools.SelectionInterpolation.NEAREST || it == app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR } ?: app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR,
            transformPreviewResampling = enumValue(preferences.getString("transformPreviewResampling", null), app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR),
            selectionMode = enumValue(preferences.getString("selectionMode", null), SelectionMode.REPLACE),
            selectionFilter = enumValue(preferences.getString("selectionFilter", null), SelectionFilter.ALL),
            excludeDraftLayersFromReference = preferences.getBoolean("excludeDraftLayersFromReference", true),
            excludeLockedLayersFromReference = preferences.getBoolean("excludeLockedLayersFromReference", false),
            excludeActiveLayerFromReference = preferences.getBoolean("excludeActiveLayerFromReference", false),
            excludePaperFromReference = preferences.getBoolean("excludePaperFromReference", false),
            excludeImportedBackgroundFromReference = preferences.getBoolean("excludeImportedBackgroundFromReference", false),
            excludeTextFromReference = preferences.getBoolean("excludeTextFromReference", false),
            referenceTarget = enumValue(preferences.getString("referenceTarget", null), ReferenceTarget.ALL_VISIBLE),
            referenceMultipleTarget = enumValue(preferences.getString("referenceMultipleTarget", null), ReferenceTarget.ALL_VISIBLE),
            // Before it was kept apart, Auto select used the Fill tool's Refer to.
            autoSelectReferenceTarget = enumValue(preferences.getString("autoSelectReferenceTarget", null),
                enumValue(preferences.getString("referenceTarget", null), ReferenceTarget.ALL_VISIBLE)),
            eyedropperReferenceTarget = enumValue(preferences.getString("eyedropperReferenceTarget", null), ReferenceTarget.ALL_VISIBLE),
            eyedropperIncludePaper = preferences.getBoolean("eyedropperIncludePaper", true),
            correctLineMode = enumValue(preferences.getString("correctLineMode", null), CorrectLineMode.SMOOTH),
            correctLineAmount = preferences.getFloat("correctLineAmount", .55f).coerceIn(0f, 1f),
            vectorEditOptions = preferences.getString("vectorEditOptions", null).orEmpty(),
            rulerToolMode = enumValue(preferences.getString("rulerToolMode", null), RulerToolMode.STRAIGHT),
            rulerPolygonSides = preferences.getInt("rulerPolygonSides", 6).coerceIn(3, 32),
            perspectiveProcess = enumValue(preferences.getString("perspectiveProcess", null), app.inkloom.document.PerspectiveProcess.ADD_VANISHING_POINT),
            notebookShapeOutput = enumValue(preferences.getString("notebookShapeOutput", null), app.inkloom.document.ShapeOutput.OBJECT),
            pictureShapeOutput = enumValue(preferences.getString("pictureShapeOutput", null), app.inkloom.document.ShapeOutput.BRUSH),
            figureKind = enumValue(preferences.getString("figureKind", null), app.inkloom.document.FigureKind.LINE),
            figurePolygonSides = preferences.getInt("figurePolygonSides", 5).coerceIn(3, 32),
            figureOptions = FigureOptionsCodec.decode(preferences.getString("figureOptions", null)),
            snapToRulers = preferences.getBoolean("snapToRulers", true),
            canvasPreferences = preferences.getString("canvasPreferences", null).orEmpty(),
            toolRulerSnapping = preferences.getString("toolRulerSnapping", null).orEmpty(),
            viewSnap = preferences.getString("viewSnap", null).orEmpty(),
            canvasPresets = preferences.getString("canvasPresets", null).orEmpty(),
            modifierKeySettings = preferences.getString("modifierKeySettings", null).orEmpty(),
            colorRgbProfile = preferences.getString("colorRgbProfile", null).orEmpty(),
            colorCmykProfile = preferences.getString("colorCmykProfile", null).orEmpty(),
            colorIntent = preferences.getString("colorIntent", null) ?: "RELATIVE",
            alignToTextPixels = preferences.getBoolean("alignToTextPixels", true),
            alignToVectorPaths = preferences.getBoolean("alignToVectorPaths", true),
            frameToolMode = enumValue(preferences.getString("frameToolMode", null), app.inkloom.document.FrameToolMode.DIVIDE),
            frameDivision = enumValue(preferences.getString("frameDivision", null), app.inkloom.document.FrameDivision.BORDER_ONLY),
            frameGutterKeep = enumValue(preferences.getString("frameGutterKeep", null), app.inkloom.document.FrameGutterKeep.HORIZONTAL_ADJACENT),
            frameHorizontalGutter = preferences.getFloat("frameHorizontalGutter", 50f).coerceIn(0f, 500f),
            frameVerticalGutter = preferences.getFloat("frameVerticalGutter", 20f).coerceIn(0f, 500f),
            shortcutBindings = ShortcutBindingCodec.decode(preferences.getString("shortcutBindings", null)),
            shortcutAxisBindings = ToolboxMotionBindingCodec.decodeAxes(preferences.getString("shortcutAxisBindings", null)),
            shortcutButtonBindings = ToolboxMotionBindingCodec.decodeButtons(preferences.getString("shortcutButtonBindings", null)),
            shortcutBrushGroupTargets = ShortcutBrushGroupTargets(
                pen = preferences.getString("shortcutPenGroup", "").orEmpty(),
                pencil = preferences.getString("shortcutPencilGroup", "").orEmpty(),
                brush = preferences.getString("shortcutBrushGroup", "").orEmpty(),
            ).normalized(),
            toolboxQuickSlots = ToolboxQuickSlotCodec.decode(preferences.getString("toolboxQuickSlots", null)),
            rasterFilterPresets = RasterFilterPresetsCodec.decode(preferences.getString("rasterFilterPresets",null)),
            quickPaletteCommands = QuickPaletteCommands.decode(preferences.getString("quickPaletteCommands", null)),
            autoActions = AutoActionCodec.decode(preferences.getString("autoActions", null)),
            autoActionSets = AutoActionCodec.decodeSets(preferences.getString("autoActionSets", null)),
            quickAccess = QuickAccessCodec.decode(preferences.getString("quickAccess", null)),
        )
        val selected = workspace.load().toolRail?.applyTo(loaded) ?: loaded
        lastToolRail = ToolRailLayout.capture(selected)
        if (savedInputVersion < INPUT_GESTURES_VERSION) preferences.edit {
            if (migrateCanvasRotation) putBoolean("twoFingerRotation", true)
            putInt(INPUT_GESTURES_VERSION_KEY, INPUT_GESTURES_VERSION)
        }
        if (listOf("stabilization", "postCorrection", "postCorrectionAdjustBySpeed", "postCorrectionAdjustByScale")
                .any(preferences::contains)
        ) preferences.edit {
            remove("stabilization")
            remove("postCorrection")
            remove("postCorrectionAdjustBySpeed")
            remove("postCorrectionAdjustByScale")
        }
        return selected
    }

    fun save(value: AppSettings): AppSettings {
        val persisted = value
        val rail = ToolRailLayout.capture(value)
        if (rail != lastToolRail) { workspace.updateToolRail(rail); lastToolRail = rail }
        preferences.edit()
            .putString("language", persisted.language.name)
            .putString("uiGrayTheme", persisted.uiGrayTheme.name)
            .putFloat(InterfaceScale.PREFERENCE_KEY, InterfaceScale.stored(persisted.interfaceScale))
            .putString("libraryLayout", persisted.libraryLayout.name)
            .putInt(INPUT_GESTURES_VERSION_KEY, INPUT_GESTURES_VERSION)
            .putInt("shortcutDefaultsMigrationVersion", SHORTCUT_DEFAULTS_VERSION)
            .putBoolean("fingerDrawing", persisted.fingerDrawing)
            .putBoolean("drawAndHoldEnabled", persisted.drawAndHoldEnabled)
            .putLong("drawAndHoldDelayMillis", persisted.drawAndHoldDelayMillis.coerceIn(300L, 1500L))
            .putFloat("fillSensitivity", persisted.fillSensitivity)
            .putFloat("fillCloseGapPixels", persisted.fillCloseGapPixels.coerceIn(0f, 100f))
            .putFloat("fillAreaScalingPixels", persisted.fillAreaScalingPixels.coerceIn(-64f, 64f))
            .putString("fillTargetMode", persisted.fillTargetMode.name)
            .putInt("fillTargetColor", persisted.fillTargetColor)
            .putString("fillExpansionShape", persisted.fillExpansionShape.name)
            .putBoolean("fillAntiAlias", persisted.fillAntiAlias)
            .putBoolean("fillConnectedOnly", persisted.fillConnectedOnly)
            .putBoolean("fillNarrowAreas", persisted.fillNarrowAreas)
            .putBoolean("fillEnclosedTransparent", persisted.fillEnclosedTransparent)
            .putInt("fillTransparencyTolerance", persisted.fillTransparencyTolerance.coerceIn(0, 255))
            .putString("fillSubTool", persisted.fillSubTool.name)
            .putString("fillBlendMode", persisted.fillBlendMode.name)
            .putString("gradientKind", persisted.gradientKind.name)
            .putString("gradientEdgeMode", persisted.gradientEdgeMode.name)
            .putBoolean("gradientReverse", persisted.gradientReverse)
            .putBoolean("gradientDither", persisted.gradientDither)
            .putString("gradientBlendMode", persisted.gradientBlendMode.name)
            .putBoolean("gradientCreatesLayer", persisted.gradientCreatesLayer)
            .putBoolean("gradientStartFromCenter", persisted.gradientStartFromCenter)
            .putBoolean("gradientContourPaint", persisted.gradientContourPaint)
            .putFloat("gradientEllipseRatio", persisted.gradientEllipseRatio.takeIf(Float::isFinite)?.coerceIn(.1f, 1f) ?: .6f)
            .putBoolean("gradientAngleSnapEnabled", persisted.gradientAngleSnapEnabled)
            .putFloat("gradientAngleSnapDegrees", persisted.gradientAngleSnapDegrees.takeIf(Float::isFinite)?.coerceIn(1f, 90f) ?: 45f)
            .putString("gradientStops", GradientStopCodec.encode(persisted.gradientStops))
            .putString("gradientPresets", GradientPresetLibraryCodec.encode(persisted.gradientPresets).toString(Charsets.UTF_8))
            .putFloat("liquifyStrengthScale", persisted.liquifyStrengthScale.coerceIn(0f, 2f))
            .putFloat("liquifyDistortion", persisted.liquifyDistortion.coerceIn(0f, 1f))
            .putFloat("liquifyMomentum", persisted.liquifyMomentum.coerceIn(0f, 1f))
            .putBoolean("cloneAligned", persisted.cloneAligned)
            .putString("toolPropertyPins", ToolPropertyPins.encode(persisted.toolPropertyPins))
            .putString("textTool", TextToolSettings.encode(persisted.textTool))
            .putString("exportPresets", ExportPresets.encode(persisted.exportPresets))
            .putString("balloonTool", BalloonToolSettings.encode(persisted.balloonTool))
            .putBoolean("brushGridLayout", persisted.brushGridLayout)
            .putString("brushPages", persisted.brushPages)
            .putString("brushTree", persisted.brushTree)
            .putFloat("brushCategoryWidthDp", persisted.brushCategoryWidthDp.takeIf(Float::isFinite)?.coerceIn(56f,360f) ?: 120f)
            .putString("brushSizeScale", persisted.brushSizeScale?.name)
            .putFloat("brushPopupWidthDp", BrushPopupSettings.width(persisted.brushPopupWidthDp))
            .putFloat("brushPopupHeightDp", BrushPopupSettings.height(persisted.brushPopupHeightDp))
            .putFloat("brushPopupSplit", BrushPopupSettings.split(persisted.brushPopupSplit))
            .putBoolean("layerPanelDualList", persisted.layerPanelDualList)
            .putFloat("layerPanelSplitFraction", persisted.layerPanelSplitFraction.takeIf(Float::isFinite)?.coerceIn(.2f, .8f) ?: .5f)
            .putString("layerRowDensity", persisted.layerRowDensity.name)
            .putBoolean("layerShowThumbnails", persisted.layerShowThumbnails)
            .putBoolean("vectorEraseWholeLine", persisted.vectorEraseWholeLine)
            .putBoolean("vectorEraseUpToIntersection", persisted.vectorEraseUpToIntersection)
            .putBoolean("vectorMagnet", persisted.vectorMagnet)
            .putFloat("vectorMagnetStrength", persisted.vectorMagnetStrength.coerceIn(0f, 1f))
            .putBoolean("vectorMagnetWholeLine", persisted.vectorMagnetWholeLine)
            .putBoolean("fillVectorCenterLines", persisted.fillVectorCenterLines)
            .putBoolean("layerShowDetails", persisted.layerShowDetails)
            .putBoolean("layerShowProperties", persisted.layerShowProperties)
            .putBoolean("layerShowCommands", persisted.layerShowCommands)
            .putBoolean("layerCommandsAtBottom", persisted.layerCommandsAtBottom)
            .putString("selectionLauncherItems", persisted.selectionLauncherItems)
            .putFloat("selectionStudioXDp", persisted.selectionStudioXDp.takeIf(Float::isFinite)?.coerceIn(-1f, 2400f) ?: -1f)
            .putFloat("selectionStudioYDp", persisted.selectionStudioYDp.takeIf(Float::isFinite)?.coerceIn(-1f, 2400f) ?: -1f)
            // The customizable Procreate-style launcher row was replaced by the fixed selection bar.
            .remove("selectionLauncherVisible").remove("selectionLauncherOrder")
            .putBoolean("singleFingerDoubleTapUndo", persisted.singleFingerDoubleTapUndo)
            .putBoolean("twoFingerDoubleTapUndo", persisted.twoFingerDoubleTapUndo)
            .putBoolean("threeFingerTapRedo", persisted.threeFingerTapRedo)
            .putBoolean("touchHoldEyedropper", persisted.touchHoldEyedropper)
            .putBoolean("touchHoldPalette", persisted.touchHoldPalette)
            .putBoolean("pixelGrid", persisted.pixelGrid)
            .putBoolean("pixelWrap", persisted.pixelWrap)
            .putString("pixelGuideGrid", persisted.pixelGuideGrid.name)
            .putBoolean("pixelLinkedTiles", persisted.pixelLinkedTiles)
            .putLong("touchHoldEyedropperDelayMillis", persisted.touchHoldEyedropperDelayMillis.coerceIn(100L, 1500L))
            .putBoolean("fourFingerTapFullScreen", persisted.fourFingerTapFullScreen)
            .putBoolean("quickPinchToFit", persisted.quickPinchToFit)
            .putBoolean("threeFingerScrubClear", persisted.threeFingerScrubClear)
            .putBoolean("holdToRepeatUndo", persisted.holdToRepeatUndo)
            .putBoolean("swipeToTurnPages", persisted.swipeToTurnPages)
            .putBoolean("continuousPages", persisted.continuousPages)
            .putBoolean("autoBackup", persisted.autoBackup)
            .putInt("autoBackupMinutes", persisted.autoBackupMinutes)
            .putInt("autoBackupKeep", persisted.autoBackupKeep)
            .putBoolean("modifierKey", persisted.modifierKey)
            .putString("modifierKeyAssignment", persisted.modifierKeyAssignment.name)
            .putFloat("modifierKeyX", ModifierKeyPlacement.clamp(persisted.modifierKeyX, ModifierKeyPlacement.DEFAULT_X))
            .putFloat("modifierKeyY", ModifierKeyPlacement.clamp(persisted.modifierKeyY, ModifierKeyPlacement.DEFAULT_Y))
            .putInt("undoSteps", persisted.undoSteps.coerceIn(app.inkloom.engine.v5.history.EngineTransactionJournal.MINIMUM_CAPACITY, app.inkloom.engine.v5.history.EngineTransactionJournal.MAXIMUM_CAPACITY))
            .putBoolean("twoFingerRotation", persisted.twoFingerRotation)
            .putString("symmetryMode", persisted.symmetryMode.name)
            .putFloat("symmetryCenterX", persisted.symmetryCenterX.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f)
            .putFloat("symmetryCenterY", persisted.symmetryCenterY.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f)
            .putFloat("symmetryAngleDegrees", app.inkloom.document.SymmetryGuideState.normalizeAngle(persisted.symmetryAngleDegrees))
            .putInt("symmetryLines", app.inkloom.document.SymmetryLines.clamp(persisted.symmetryLines))
            .putBoolean("symmetryRotationOnly", persisted.symmetryRotationOnly)
            .putBoolean("rulerEnabled", persisted.rulerEnabled)
            .putFloat("rulerCenterX", persisted.rulerCenterX.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f)
            .putFloat("rulerCenterY", persisted.rulerCenterY.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f)
            .putFloat("rulerAngleDegrees", app.inkloom.document.RulerGuideState.normalizeAngle(persisted.rulerAngleDegrees))
            .putFloat("rulerSnapDegrees", persisted.rulerSnapDegrees.takeIf(Float::isFinite)?.coerceIn(1f, 90f) ?: 15f)
            .putBoolean("gridSnapEnabled", persisted.gridSnapEnabled)
            .putFloat("gridSpacing", persisted.gridSpacing.takeIf(Float::isFinite)?.coerceIn(app.inkloom.document.CanvasGuideState.MIN_GAP, app.inkloom.document.CanvasGuideState.MAX_GAP) ?: 64f)
            .putBoolean("alignmentGuidesEnabled", persisted.alignmentGuidesEnabled)
            .putFloat("verticalGuideX", persisted.verticalGuideX.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f)
            .putFloat("horizontalGuideY", persisted.horizontalGuideY.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f)
            .putString("perspectiveGuideMode", persisted.perspectiveGuideMode.name)
            .putBoolean("perspectiveGuideAssisted", persisted.perspectiveGuideAssisted)
            .putBoolean("perspectiveGuideEditing", persisted.perspectiveGuideEditing)
            .putFloat("perspectivePoint1X", persisted.perspectivePoint1X.takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .5f)
            .putFloat("perspectivePoint1Y", persisted.perspectivePoint1Y.takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .42f)
            .putFloat("perspectivePoint2X", persisted.perspectivePoint2X.takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .88f)
            .putFloat("perspectivePoint2Y", persisted.perspectivePoint2Y.takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .42f)
            .putFloat("perspectivePoint3X", persisted.perspectivePoint3X.takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .5f)
            .putFloat("perspectivePoint3Y", persisted.perspectivePoint3Y.takeIf(Float::isFinite)?.coerceIn(-4f, 5f) ?: .12f)
            .putString("specialRulerMode", persisted.specialRulerMode.name)
            .putBoolean("specialRulerAssisted", persisted.specialRulerAssisted)
            .putBoolean("specialRulerEditing", persisted.specialRulerEditing)
            .putFloat("specialRulerCenterX", persisted.specialRulerCenterX.takeIf(Float::isFinite)?.coerceIn(-2f, 3f) ?: .5f)
            .putFloat("specialRulerCenterY", persisted.specialRulerCenterY.takeIf(Float::isFinite)?.coerceIn(-2f, 3f) ?: .5f)
            .putFloat("specialRulerAngleDegrees", app.inkloom.document.RulerGuideState.normalizeAngle(persisted.specialRulerAngleDegrees))
            .putFloat("specialRulerSpacing", persisted.specialRulerSpacing.takeIf(Float::isFinite)?.coerceIn(16f, 400f) ?: 64f)
            .putString("specialRulerCurve", app.inkloom.document.SpecialCurveRulers.encode(persisted.specialRulerCurve))
            .putString("stylusPrimaryButton", persisted.stylusPrimaryButton.name)
            .putString("stylusSecondaryButton", persisted.stylusSecondaryButton.name)
            .putString("stylusPrimaryTrigger", persisted.stylusPrimaryTrigger.name)
            .putString("stylusSecondaryTrigger", persisted.stylusSecondaryTrigger.name)
            .putString("stylusThirdButton", persisted.stylusThirdButton.name)
            .putString("stylusThirdTrigger", persisted.stylusThirdTrigger.name)
            .putFloat("globalMotionFiltering", persisted.globalMotionFiltering)
            .putFloat("globalMotionExpression", persisted.globalMotionExpression)
            .putFloat("globalStrokeStabilization", persisted.globalStrokeStabilization.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f)
            .putInt("stabilizerLevel", app.inkloom.engine.v5.stroke.StabilizerLevel.normalize(persisted.stabilizerLevel))
            .putBoolean("fluidPainting", persisted.fluidPainting)
            .putFloat("pressureSensitivity", persisted.pressureSensitivity)
            .putFloat("pressureMinimumInput", persisted.pressureMinimumInput)
            .putFloat("pressureMaximumInput", persisted.pressureMaximumInput)
            .putString("pressureResponseCurve", PressureResponseCurve.encode(persisted.pressureResponseCurve))
            .putString("contextBarSizePresets", BrushSizePresets.encode(BrushSizePresets.normalize(persisted.contextBarSizePresets, pixel = false)))
            .putString("contextBarPixelSizePresets", BrushSizePresets.encode(BrushSizePresets.normalize(persisted.contextBarPixelSizePresets, pixel = true)))
            .putBoolean("showInputDiagnostics", persisted.showInputDiagnostics)
            .putBoolean("showStrokeTraceOverlay", persisted.showStrokeTraceOverlay)
            .putFloat("penSize", persisted.penSize)
            .putFloat("penOpacity", persisted.penOpacity)
            .putString("persistentDrawingTool", persisted.persistentDrawingTool.name)
            .putString("persistentBrushPresetId", persisted.persistentBrushPresetId.trim().take(160))
            .putString("brushGroupKinds", BrushToolKinds.encodeGroupKinds(persisted.brushGroupKinds))
            .putString("brushKindBrushes", BrushToolKinds.encodeKindBrushes(persisted.brushKindBrushes))
            .putFloat("highlighterSize", persisted.highlighterSize)
            .putFloat("highlighterOpacity", persisted.highlighterOpacity)
            .putFloat("eraserSize", persisted.eraserSize)
            .putString("eraserPreset", persisted.eraserPreset.name)
            .putString("selectionShape", persisted.selectionShape.name)
            .putFloat("selectionBrushSize", persisted.selectionBrushSize.coerceIn(4f, 300f))
            .putFloat("selectionMaskVisibility", persisted.selectionMaskVisibility.coerceIn(0f, 1f))
            .putInt("selectionPenHardness", persisted.selectionPenHardness.coerceIn(0, 4))
            .putBoolean("selectionPenPressureSize", persisted.selectionPenPressureSize)
            .putFloat("selectionPenMinSize", persisted.selectionPenMinSize.coerceIn(0f, 1f))
            .putFloat("selectionPenDensity", persisted.selectionPenDensity.coerceIn(0f, 1f))
            .putBoolean("selectionPenPressureDensity", persisted.selectionPenPressureDensity)
            .putFloat("selectionPenMinDensity", persisted.selectionPenMinDensity.coerceIn(0f, 1f))
            .putFloat("selectionThreshold", persisted.selectionThreshold.coerceIn(0f, 1f))
            .putBoolean("selectionContiguous", persisted.selectionContiguous)
            .putBoolean("selectionEnclosedTransparent", persisted.selectionEnclosedTransparent)
            .putInt("selectionTransparencyTolerance", persisted.selectionTransparencyTolerance.coerceIn(0, 255))
            .putInt("selectionCloseGapLevel", persisted.selectionCloseGapLevel.coerceIn(0, 3))
            .putBoolean("lassoMultipleInput", persisted.lassoMultipleInput)
            .putString("selectionInterpolation", persisted.selectionInterpolation.name)
            .putString("transformDragResampling", persisted.transformDragResampling.name)
            .putString("transformPreviewResampling", persisted.transformPreviewResampling.name)
            .putString("selectionMode", persisted.selectionMode.name)
            .putString("selectionFilter", persisted.selectionFilter.name)
            .putBoolean("excludeDraftLayersFromReference", persisted.excludeDraftLayersFromReference)
            .putBoolean("excludeLockedLayersFromReference", persisted.excludeLockedLayersFromReference)
            .putBoolean("excludeActiveLayerFromReference", persisted.excludeActiveLayerFromReference)
            .putBoolean("excludePaperFromReference", persisted.excludePaperFromReference)
            .putBoolean("excludeImportedBackgroundFromReference", persisted.excludeImportedBackgroundFromReference)
            .putBoolean("excludeTextFromReference", persisted.excludeTextFromReference)
            .putString("referenceTarget", persisted.referenceTarget.name)
            .putString("referenceMultipleTarget", persisted.referenceMultipleTarget.name)
            .putString("autoSelectReferenceTarget", persisted.autoSelectReferenceTarget.name)
            .putString("eyedropperReferenceTarget", persisted.eyedropperReferenceTarget.name)
            .putBoolean("eyedropperIncludePaper", persisted.eyedropperIncludePaper)
            .putString("correctLineMode", persisted.correctLineMode.name)
            .putFloat("correctLineAmount", persisted.correctLineAmount.coerceIn(0f, 1f))
            .putString("vectorEditOptions", persisted.vectorEditOptions)
            .putString("rulerToolMode", persisted.rulerToolMode.name)
            .putInt("rulerPolygonSides", persisted.rulerPolygonSides.coerceIn(3, 32))
            .putString("perspectiveProcess", persisted.perspectiveProcess.name)
            .putString("notebookShapeOutput", persisted.notebookShapeOutput.name)
            .putString("pictureShapeOutput", persisted.pictureShapeOutput.name)
            .putString("figureKind", persisted.figureKind.name)
            .putInt("figurePolygonSides", persisted.figurePolygonSides.coerceIn(3, 32))
            .putString("figureOptions", FigureOptionsCodec.encode(persisted.figureOptions))
            .putBoolean("snapToRulers", persisted.snapToRulers)
            .putString("canvasPreferences", persisted.canvasPreferences)
            .putString("toolRulerSnapping", persisted.toolRulerSnapping)
            .putString("viewSnap", persisted.viewSnap)
            .putString("canvasPresets", persisted.canvasPresets)
            .putString("modifierKeySettings", persisted.modifierKeySettings)
            .putString("colorRgbProfile", persisted.colorRgbProfile)
            .putString("colorCmykProfile", persisted.colorCmykProfile)
            .putString("colorIntent", persisted.colorIntent)
            .putBoolean("alignToTextPixels", persisted.alignToTextPixels)
            .putBoolean("alignToVectorPaths", persisted.alignToVectorPaths)
            .putString("frameToolMode", persisted.frameToolMode.name)
            .putString("frameDivision", persisted.frameDivision.name)
            .putString("frameGutterKeep", persisted.frameGutterKeep.name)
            .putFloat("frameHorizontalGutter", persisted.frameHorizontalGutter.coerceIn(0f, 500f))
            .putFloat("frameVerticalGutter", persisted.frameVerticalGutter.coerceIn(0f, 500f))
            .putString("shortcutBindings", ShortcutBindingCodec.encode(persisted.shortcutBindings))
            .putString("shortcutAxisBindings", ToolboxMotionBindingCodec.encodeAxes(persisted.shortcutAxisBindings))
            .putString("shortcutButtonBindings", ToolboxMotionBindingCodec.encodeButtons(persisted.shortcutButtonBindings))
            .putString("shortcutPenGroup", persisted.shortcutBrushGroupTargets.pen)
            .putString("shortcutPencilGroup", persisted.shortcutBrushGroupTargets.pencil)
            .putString("shortcutBrushGroup", persisted.shortcutBrushGroupTargets.brush)
            .putString("toolboxQuickSlots", ToolboxQuickSlotCodec.encode(persisted.toolboxQuickSlots))
            .putString("rasterFilterPresets",RasterFilterPresetsCodec.encode(persisted.rasterFilterPresets))
            .putString("quickPaletteCommands", QuickPaletteCommands.encode(persisted.quickPaletteCommands))
            .putString("autoActions", AutoActionCodec.encode(persisted.autoActions))
            .putString("autoActionSets", AutoActionCodec.encodeSets(persisted.autoActionSets))
            .putString("quickAccess", QuickAccessCodec.encode(persisted.quickAccess))
            .apply()
        return persisted
    }

    private inline fun <reified T : Enum<T>> enumValue(raw: String?, fallback: T): T = runCatching { enumValueOf<T>(raw.orEmpty()) }.getOrDefault(fallback)
}

object ShortcutBindingCodec {
    fun encode(bindings: List<ShortcutBinding>): String = bindings.joinToString("|") { binding ->
        listOf(
            binding.action.name,
            binding.chord.keyCode,
            binding.chord.ctrl,
            binding.chord.alt,
            binding.chord.shift,
            binding.chord.scanCode,
            binding.chord.matchMode.name,
            binding.trigger.name,
            encodeText(binding.deviceDescriptor),
            encodeText(binding.deviceName),
        ).let { fields -> binding.command?.let { fields + encodeText(it) } ?: fields }.joinToString(",")
    }

    fun decode(raw: String?): List<ShortcutBinding> {
        if (raw.isNullOrBlank()) return DefaultShortcutResolver.defaultBindings
        val decoded = raw.split('|').mapNotNull { entry ->
            val fields = entry.split(',')
            runCatching {
                if (fields.size == 5) {
                    ShortcutBinding(
                        action = enumValueOf(fields[0]),
                        chord = ShortcutChord(fields[1].toInt(), fields[2].toBooleanStrict(), fields[3].toBooleanStrict(), fields[4].toBooleanStrict()),
                    )
                } else {
                    require(fields.size == 10 || fields.size == 11)
                    ShortcutBinding(
                        action = enumValueOf(fields[0]),
                        chord = ShortcutChord(
                            keyCode = fields[1].toInt(),
                            ctrl = fields[2].toBooleanStrict(),
                            alt = fields[3].toBooleanStrict(),
                            shift = fields[4].toBooleanStrict(),
                            scanCode = fields[5].toInt(),
                            matchMode = enumValueOf(fields[6]),
                        ),
                        trigger = enumValueOf(fields[7]),
                        deviceDescriptor = decodeText(fields[8]),
                        deviceName = decodeText(fields[9]),
                        command = fields.getOrNull(10)?.let(::decodeText)?.let(app.inkloom.document.LegacyKeys::command),
                    )
                }
            }.getOrNull()?.takeIf { (it.action == ShortcutAction.COMMAND) == (it.command != null) }
        }
        return decoded.takeIf(List<ShortcutBinding>::isNotEmpty) ?: DefaultShortcutResolver.defaultBindings
    }

    private fun encodeText(value: String?): String = value?.toByteArray(Charsets.UTF_8)?.let { java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(it) }.orEmpty()
    private fun decodeText(value: String): String? = value.takeIf(String::isNotEmpty)?.let { String(java.util.Base64.getUrlDecoder().decode(it), Charsets.UTF_8) }
}
