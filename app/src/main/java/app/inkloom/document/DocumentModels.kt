@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package app.inkloom.document

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class InkDocument(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val folderId: String? = null,
    val coverArgb: Long = 0xFF202020,
    val coverStyle: CoverStyle = CoverStyle.BLACK,
    val coverImagePath: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val createdAt: Long = System.currentTimeMillis(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val updatedAt: Long = System.currentTimeMillis(),
    val favorite: Boolean = false,
    val tags: List<String> = emptyList(),
    val archivedAt: Long? = null,
    val trashedAt: Long? = null,
    val folderTrashBatchId: String? = null,
    val pages: List<InkPage> = listOf(InkPage()),
    /** What the file opens as; older files, written before types existed, are notebooks. */
    val kind: DocumentKind = DocumentKind.NOTEBOOK,
    /** Comic page setup (trim, bleed, safe area, binding, page numbers); null for plain files. */
    val comic: ComicSetup? = null,
    /** A webtoon: one running strip of pages shown without gaps, exported as slices. */
    val webtoon: Boolean = false,
    /** Timelapse recording is on: committed edits are captured as small frames. */
    val timelapse: Boolean = false,
    /** Basic expression color: new layers show in gray or monochrome; null is colour. */
    val expression: LayerExpressionMode? = null,
    /** Default frequency (lines per inch) for tones made in a gray or monochrome work. */
    val toneFrequency: Float = WorkSettings.DEFAULT_FREQUENCY,
    /** The colour scratch pad painted beside this file: an asset made by [ColorScratchCodec]; null while it is untouched. */
    val colorScratchPath: String? = null,
)

/**
 * The three file types. A notebook has pages; a canvas is one picture with every drawing feature;
 * a pixel file is one picture drawn in whole pixels. Canvas and pixel files have no notebook features.
 */
@Serializable
enum class DocumentKind {
    NOTEBOOK, CANVAS, PIXEL;

    val isPicture: Boolean get() = this != NOTEBOOK
}

@Serializable
enum class CoverStyle {
    MINIMAL,
    DARK,
    PAPER,
    GRID,
    SOLID,
    BLACK,
    WHITE,
    BLACK_BAND,
    WHITE_GRID,
    CUSTOM_IMAGE,
}

/** Cover pages: the front cover (a spread is back cover and front cover with the spine), the inside covers and the back cover. */
@Serializable
enum class CoverPage { FRONT, SPREAD, INSIDE_FRONT, INSIDE_BACK, BACK }

@Serializable
data class InkPage(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Page",
    val customNumber: String? = null,
    val tags: List<String> = emptyList(),
    val outlineLevel: Int = 0,
    val outlineCollapsed: Boolean = false,
    val width: Float = 1600f,
    val height: Float = 2263f,
    val dpi: Float = 300f,
    /** A pixel-art page: its rasters are exactly its size and show as hard pixels. */
    val pixelArt: Boolean = false,
    /**
     * An infinite painting canvas: the page grows by whole tiles toward wherever the work reaches
     * (see [InfiniteCanvas]), shows no edge, and exports only what is drawn.
     */
    val infinite: Boolean = false,
    /** The page width brush sizes are measured by ([brushPageWidth]), once an infinite page has grown from it; null is the page's own. */
    val brushWidth: Float? = null,
    /** Pixel art's pixel shape, width over height: 1 square, 2 wide, 0.5 tall. Exports stretch to it. */
    val pixelAspect: Float = 1f,
    /** Pixel art's tileset: the tiles a tile map is built from, kept even while unused. */
    val tileset: PageTileset? = null,
    val colorManagement: app.inkloom.color.PageColorManagement = app.inkloom.color.PageColorManagement(),
    val backgroundFrame: PageBackgroundFrame? = null,
    val backgroundSourceCrop: PageCrop? = null,
    val background: PageBackground = PageBackground.Paper(),
    val backgroundRotationQuarterTurns: Int = 0,
    val crop: PageCrop = PageCrop(),
    val layers: List<InkLayer> = defaultInkLayers(),
    val elements: List<PageElement> = emptyList(),
    val bookmarked: Boolean = false,
    val pdfTextBlocks: List<PdfTextBlock> = emptyList(),
    val pdfTextIndexVersion: Int = 0,
    val pdfGotoLinks: List<PdfGotoLink> = emptyList(),
    val pdfLinkIndexVersion: Int = 0,
    val recognizedTextBlocks: List<RecognizedTextBlock> = emptyList(),
    val savedSelections: List<SavedSelection> = emptyList(),
    /** Visibility before the current solo preview; keyed by layer ID so reorder is harmless. */
    val soloVisibilityBefore: Map<String, Boolean> = emptyMap(),
    val soloLayerId: String? = null,
    /** Every layer the solo view keeps showing (Hide all except selected); empty keeps [soloLayerId] alone. */
    val soloKeptLayerIds: Set<String> = emptySet(),
    val handwritingIndexFingerprint: String = "",
    val imageOcrFingerprint: String = "",
    /** Saved looks of the layers, switched between like layer comps. */
    val layerComps: List<LayerComp> = emptyList(),
    /** The page clock for playing every animation folder together; null follows the animation. */
    val timeline: PageTimeline? = null,
    /** Timeline palette: the current frame, the start and end frame handles, and Loop play. */
    val transport: AnimationTransport = AnimationTransport(),
    /** Animation project: output frame, title-safe area, playback time display, start frame. */
    val animationProject: AnimationProject = AnimationProject(),
    /** Timelines (Manage timeline) and timeline labels. */
    val timelines: AnimationTimelines = AnimationTimelines(),
    val timelineLabels: List<TimelineLabel> = emptyList(),
    /** The 2D camera that frames every exported frame; null for none. */
    val camera: CameraTrack? = null,
    /** Audio tracks on the timeline ([MediaTracks]). */
    val audioTracks: List<AudioClip> = emptyList(),
    /** A two-page spread: both facing pages in one, counted as two page numbers. */
    val spread: Boolean = false,
    /** Cover pages: which cover this page is; null is a body page. */
    val cover: CoverPage? = null,
) {
    /** The page width brush sizes are measured by, in page pixels. */
    val brushPageWidth: Float get() = brushWidth ?: width
}

@Serializable
data class SavedSelection(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val surface: MaskTileSurfaceRef,
    val rotationQuarterTurns: Int = 0,
    val crop: PageCrop = PageCrop(),
)

@Serializable
data class PageCrop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
)

@Serializable
data class PdfTextBlock(
    val text: String,
    val bounds: List<PdfTextBounds> = emptyList(),
)

@Serializable
data class PdfTextBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

@Serializable
data class PdfGotoLink(
    val bounds: List<PdfTextBounds>,
    val destinationPageId: String,
    val destinationX: Float = 0f,
    val destinationY: Float = 0f,
    val destinationZoom: Float = 0f,
)

@Serializable
enum class RecognizedTextSource { HANDWRITING, IMAGE_OCR }

@Serializable
data class RecognizedTextBlock(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val bounds: PdfTextBounds,
    val source: RecognizedTextSource,
    val sourceIds: List<String> = emptyList(),
    val languageTag: String = "",
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val updatedAt: Long = System.currentTimeMillis(),
)

object LayerIds {
    const val BACKGROUND = "background"
    const val INK = "ink"
    const val HIGHLIGHT = "highlight"
    const val OBJECTS = "objects"
}

@Serializable
enum class LayerRole { BACKGROUND, INK, HIGHLIGHT, OBJECTS, CUSTOM, FOLDER, ADJUSTMENT }

@Serializable
enum class LayerBlendMode {
    NORMAL, MULTIPLY, SCREEN, ADD,
    OVERLAY, SOFT_LIGHT, HARD_LIGHT, COLOR_DODGE, COLOR_BURN,
    LIGHTEN, DARKEN, DIFFERENCE, EXCLUSION,
    HUE, SATURATION, COLOR, LUMINOSITY,
    LINEAR_BURN, SUBTRACT, GLOW_DODGE, ADD_GLOW, VIVID_LIGHT, LINEAR_LIGHT, PIN_LIGHT, HARD_MIX, DARKER_COLOR, LIGHTER_COLOR, DIVIDE;
}

/** Optional visual marker shown in the layer palette; it does not affect compositing. */
@Serializable
enum class LayerPaletteColor { NONE, GRAY, RED, ORANGE, YELLOW, GREEN, BLUE, VIOLET }

/** Display replacement: black maps to dark, white maps to light; source pixels remain intact. */
@Serializable
data class LayerColorReplacement(
    val darkArgb: Long = 0xff000000L,
    val lightArgb: Long = 0xffffffffL,
    /** How much of the replacement shows over the layer's own colours: 1 replaces them (Monochrome), .5 is Half color. */
    val strength: Float = 1f,
)

/**
 * Durable reference to one immutable sparse pixel-surface generation.
 *
 * The manifest is authoritative. The duplicated geometry and revision let document loading reject
 * a mismatched or stale manifest before it is attached to a page. Tile blobs are traced through the
 * verified manifest rather than being copied into the document model.
 */
@Serializable
data class RasterTileSurfaceRef(
    val manifestAssetPath: String,
    val surfaceId: String,
    val logicalWidth: Int,
    val logicalHeight: Int,
    val tileSize: Int,
    val revision: Long,
    /** Stable engine manifest identifier; defaults keep documents written before schema v2 readable. */
    val pixelFormat: String = "argb8888-premultiplied-srgb",
)

@Serializable
data class MaskTileSurfaceRef(
    val assetPath: String,
    val surfaceId: String,
    val logicalWidth: Int,
    val logicalHeight: Int,
    val tileSize: Int,
    val revision: Long,
    val defaultAlpha: Int,
    val tileCount: Int,
)

@Serializable
data class InkLayer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val role: LayerRole = LayerRole.CUSTOM,
    /** Authoritative sparse pixel surface for V5 paint layers. */
    val rasterTileSurface: RasterTileSurfaceRef? = null,
    /** Non-destructive page rotations applied after the raster asset was last written. */
    val rasterRotationQuarterTurns: Int = 0,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val opacity: Float = 1f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val alphaLock: Boolean = false,
    /** IDs that formed the alpha mask when locking was enabled. Empty preserves legacy layers. */
    val alphaLockBaseContentIds: List<String> = emptyList(),
    val clippedToBelow: Boolean = false,
    val reference: Boolean = false,
    val draft: Boolean = false,
    /** Selection layer: a saved selection painted as a layer; its opacity is the selection. Never exported. */
    val selectionLayer: Boolean = false,
    /** When any page layer opts in, guides constrain only layers carrying this flag. */
    val drawingAssist: Boolean = false,
    /** Layer-owned ruler geometry. Null preserves the legacy page-wide guide settings. */
    val drawingGuide: LayerDrawingGuide? = null,
    val mask: LayerMask? = null,
    val parentId: String? = null,
    val collapsed: Boolean = false,
    /** Folder-only: child blending participates in the parent backdrop. */
    val passThrough: Boolean = false,
    val paletteColor: LayerPaletteColor = LayerPaletteColor.NONE,
    /** Layer settings > Display palette color in parent folder: a folder without its own colour shows the topmost such child's. */
    val paletteColorOnFolder: Boolean = false,
    /** Layer settings > Display palette color on canvas: a semi-transparent overlay of the colour over the canvas (the uppermost such layer's). */
    val paletteColorOnCanvas: Boolean = false,
    val colorReplacement: LayerColorReplacement? = null,
    /** Non-destructive color operation applied to the composited siblings below this layer. */
    val adjustment: LayerAdjustment? = null,
    /**
     * Fill, gradient and tone layers: the pixels are rendered from this setting and re-rendered
     * when it is edited. Brushes do not paint on these layers; rasterizing drops the setting.
     */
    val generator: LayerGenerator? = null,
    /**
     * Vector layers: the lines behind the pixels. Strokes and the vector eraser edit the lines and
     * re-render the pixels; tools that only change pixels refuse the layer until it is rasterized.
     */
    val vector: VectorLayerContent? = null,
    /** Rulers kept on this layer, with their display range and links. */
    val rulers: LayerRulers? = null,
    /** Folders only: a frame border folder's frames; the folder's mask is rendered from them. */
    val frame: FrameBorder? = null,
    /** The locked layer holding the frame lines of the frame border folder with this ID. */
    val frameBorderOf: String? = null,
    /** A frame folder's child shown outside the frames too (mask outside frame turned off). */
    val outsideFrame: Boolean = false,
    /** 3D layers: the posed drawing figure the pixels are rendered from. */
    val figure: DrawingFigure? = null,
    /** Folders only: an animation folder's timeline of cels. */
    val animation: AnimationFolder? = null,
    /** Layer property: a live outline or watercolour rim. */
    val borderEffect: LayerBorderEffect? = null,
    /** Layer property: shown as halftone dots. */
    val toneEffect: LayerToneEffect? = null,
    /** Layer property "Extract line": shown as the lines found in it. */
    val lineExtract: LayerLineExtract? = null,
    /** Layer property: shown in gray or black and white. */
    val expressionColor: LayerExpressionColor? = null,
    /** Layer property "Display decrease color": a gray or black-and-white view that never changes the layer. */
    val decreaseColor: LayerExpressionColor? = null,
    /** Layer property: a texture over the layers below instead of drawing itself. */
    val textureOverlay: LayerTextureOverlay? = null,
    /** Layer property: paper grain over the layer's own pixels, shown and composited only. */
    val paperTexture: LayerPaperTexture? = null,
    /** Keyframed position, scale, rotation and opacity, applied in playback and exports. */
    val motion: LayerMotion? = null,
    /** 2D camera folder: the page's camera frames only what is inside it. */
    val cameraFolder: Boolean = false,
)

/** Where a file object's image comes from, and the state of that file when it was last read. */
@Serializable
data class FileObjectSource(val uri: String, val name: String, val modified: Long = 0L, val size: Long = -1L)

/** Fill, gradient and tone layers. */
@Serializable
sealed interface LayerGenerator {
    @Serializable @SerialName("fill")
    data class Fill(val colorArgb: Long = 0xFF808080,
        /** Paper layer: the whole page in one colour, at the bottom of the stack. */
        val paper: Boolean = false) : LayerGenerator
    /** Start and end are fractions of the page; the definition carries shape, stops and edges. */
    @Serializable @SerialName("gradient")
    data class Gradient(val definition: GradientDefinition, val startX: Float = .5f, val startY: Float = 0f,
        val endX: Float = .5f, val endY: Float = 1f) : LayerGenerator
    /**
     * Halftone screen: lines per inch at the page DPI, dot coverage 0..1, screen angle. The dots sit
     * [offsetX], [offsetY] cells from the screen origin; noise grains are [noiseSize] pixels.
     */
    @Serializable @SerialName("tone")
    data class Tone(val linesPerInch: Float = 60f, val density: Float = .3f, val dot: ToneDotShape = ToneDotShape.CIRCLE,
        val angleDegrees: Float = 45f, val colorArgb: Long = 0xFF000000, val offsetX: Float = 0f, val offsetY: Float = 0f,
        val noiseSize: Float = 1f) : LayerGenerator
    /**
     * Saturated, speed and flash lines. The centre and the empty inner ellipse are page
     * fractions; thickness is in page pixels; the seed fixes the random spacing and lengths.
     */
    @Serializable @SerialName("effectLines")
    data class EffectLines(val kind: EffectLineKind = EffectLineKind.FOCUS, val centerX: Float = .5f, val centerY: Float = .5f,
        val innerWidth: Float = .5f, val innerHeight: Float = .35f, val angleDegrees: Float = 0f, val count: Int = 120,
        val lengthJitter: Float = .3f, val thickness: Float = 8f, val colorArgb: Long = 0xFF000000, val seed: Int = 1,
        /** Drawing interval: Disarray of the gap between lines (0..1). */
        val gapDisarray: Float = .8f,
        /** Grouping: lines per group (0 is off), its Disarray (0..1), and the Gap between groups in lines. */
        val grouping: Int = 0, val groupingDisarray: Float = 0f, val groupGap: Int = 2,
        /** Drawing position: Extend lines to the page edge; otherwise each line is [length] of the way out, placed by [reference]. */
        val extendLines: Boolean = true, val length: Float = .6f, val reference: EffectLineReference = EffectLineReference.INNER,
        /** Uneven reference position: how many lines start further out, and by how much (0..1). */
        val unevenCount: Int = 0, val unevenHeight: Float = .3f,
        /** Fill center: the inside of the reference ellipse filled with [fillArgb] at [fillOpacity]. */
        val fillCenter: Boolean = false, val fillArgb: Long = 0xFFFFFFFF, val fillOpacity: Float = 1f,
        /** Destination layer "Draw on editing layer": the lines go onto the editing layer instead of a layer of their own. */
        val onEditingLayer: Boolean = false,
        /** Toning: the lines layer shows as tone dots, at the work's default frequency. */
        val toning: Boolean = false,
        /** Settings as the effect line sub tools draw them; null keeps the older look of this layer. */
        @kotlinx.serialization.json.JsonNames(LegacyKeys.EFFECT_LINE_SHAPE) val shape: EffectLineShape? = null,
    ) : LayerGenerator
    /**
     * Image material layer: a placed picture kept as its file, so scaling and rotating never
     * lose detail. Its centre is a page fraction, [scale] is page pixels per image pixel, and with
     * [tiling] it repeats ([mirror] reflects every other copy). [offsetX] and [offsetY] slide the
     * pattern by fractions of one copy.
     */
    @Serializable @SerialName("imageMaterial")
    data class ImageMaterial(val assetPath: String, val imageWidth: Int, val imageHeight: Int, val centerX: Float = .5f,
        val centerY: Float = .5f, val scale: Float = 1f, val angleDegrees: Float = 0f, val tiling: ImageTiling = ImageTiling.NONE,
        val mirror: Boolean = false, val offsetX: Float = 0f, val offsetY: Float = 0f) : LayerGenerator {
        companion object {
            const val MIN_SCALE = .01f
            const val MAX_SCALE = 8f
        }
    }
}

/** Focus lines close in on the centre, speed lines run parallel, flash lines burst out of the ellipse. */
@Serializable
enum class EffectLineKind { FOCUS, SPEED, FLASH }

/** Reference position: which part of each line sits on the reference line (inner side, middle or outer side). */
@Serializable
enum class EffectLineReference { INNER, MIDDLE, OUTER }

@Serializable
enum class ToneDotShape { CIRCLE, SQUARE, DIAMOND, LINE, CROSS, ELLIPSE, STAR, HEART, FLOWER, NOISE }

/** Serializable snapshot of the guides attached to one paint layer.
 * Enum names are stored as strings so documents remain readable when guide modes expand. */
@Serializable
data class LayerDrawingGuide(
    val symmetryMode: String = "NONE",
    val symmetryCenterX: Float = .5f,
    val symmetryCenterY: Float = .5f,
    val symmetryAngleDegrees: Float = 0f,
    val symmetryLines: Int = 6,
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
    val perspectiveMode: String = "NONE",
    val perspectiveAssisted: Boolean = true,
    val perspectiveEditing: Boolean = false,
    val perspectivePoint1X: Float = .5f,
    val perspectivePoint1Y: Float = .42f,
    val perspectivePoint2X: Float = .88f,
    val perspectivePoint2Y: Float = .42f,
    val perspectivePoint3X: Float = .5f,
    val perspectivePoint3Y: Float = .12f,
    val specialRulerMode: String = "NONE",
    val specialRulerAssisted: Boolean = true,
    val specialRulerEditing: Boolean = false,
    val specialRulerCenterX: Float = .5f,
    val specialRulerCenterY: Float = .5f,
    val specialRulerAngleDegrees: Float = 0f,
    val specialRulerSpacing: Float = 64f,
    /** x, y of the curve rulers' start, middle and end; empty uses the default curve. */
    val specialRulerCurve: List<Float> = emptyList(),
)

/** V5 has one paint-layer truth. Backgrounds and folders are structural, all other layers own pixels. */
fun InkLayer.isPaintSurfaceLayer(): Boolean = role !in setOf(LayerRole.BACKGROUND, LayerRole.FOLDER, LayerRole.ADJUSTMENT)

/** Pixel, adjustment and (non-Through) folder layers can be limited to the clipping base below them. */
fun InkLayer.canClipToBelow(): Boolean = isPaintSurfaceLayer() || role == LayerRole.ADJUSTMENT ||
    (role == LayerRole.FOLDER && (!passThrough || clippedToBelow))

@Serializable
enum class LayerAdjustmentKind {
    BRIGHTNESS_CONTRAST,
    HUE_SATURATION,
    LEVELS,
    CURVES,
    COLOR_BALANCE,
    GRADIENT_MAP,
    POSTERIZE,
    INVERT,
    THRESHOLD,
    VIBRANCE,
}

@Serializable
data class AdjustmentCurvePoint(val input: Float, val output: Float)

@Serializable
data class AdjustmentLevels(
    val inputBlack: Float = 0f,
    val inputGamma: Float = 1f,
    val inputWhite: Float = 1f,
    val outputBlack: Float = 0f,
    val outputWhite: Float = 1f,
)

@Serializable
data class LayerAdjustment(
    val kind: LayerAdjustmentKind = LayerAdjustmentKind.BRIGHTNESS_CONTRAST,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val hueDegrees: Float = 0f,
    val saturation: Float = 0f,
    val luminosity: Float = 0f,
    /** Saturation given mostly to muted colours, -1..1 ([app.inkloom.engine.v5.composite.Vibrance]). */
    val vibrance: Float = 0f,
    val posterizeLevels: Int = 8,
    val threshold: Float = .5f,
    val inputBlack: Float = 0f,
    val inputGamma: Float = 1f,
    val inputWhite: Float = 1f,
    val outputBlack: Float = 0f,
    val outputWhite: Float = 1f,
    val redLevels: AdjustmentLevels = AdjustmentLevels(),
    val greenLevels: AdjustmentLevels = AdjustmentLevels(),
    val blueLevels: AdjustmentLevels = AdjustmentLevels(),
    val curve: List<AdjustmentCurvePoint> = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, 1f)),
    val redCurve: List<AdjustmentCurvePoint> = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, 1f)),
    val greenCurve: List<AdjustmentCurvePoint> = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, 1f)),
    val blueCurve: List<AdjustmentCurvePoint> = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, 1f)),
    val curveSmooth: Boolean = false,
    val redCurveSmooth: Boolean = false,
    val greenCurveSmooth: Boolean = false,
    val blueCurveSmooth: Boolean = false,
    val shadowsRed: Float = 0f,
    val shadowsGreen: Float = 0f,
    val shadowsBlue: Float = 0f,
    val midtonesRed: Float = 0f,
    val midtonesGreen: Float = 0f,
    val midtonesBlue: Float = 0f,
    val highlightsRed: Float = 0f,
    val highlightsGreen: Float = 0f,
    val highlightsBlue: Float = 0f,
    val gradient: List<GradientColorStop> = listOf(GradientColorStop(0f, 0xFF000000L), GradientColorStop(1f, 0xFFFFFFFFL)),
)

@Serializable
data class LayerMask(
    val baseVisible: Boolean = true,
    val enabled: Boolean = true,
    val linked: Boolean = true,
    /** Soft alpha by default; disabling it displays thresholded but retains editable source alpha. */
    val showGradients: Boolean = true,
    val expressionThreshold: Int = 128,
    /** Authoritative V5 sparse alpha surface. */
    val surface: MaskTileSurfaceRef? = null,
)

@Serializable
enum class LayerMaskCommand {
    EDIT,
    REPLACE_SURFACE,
    FILL_WHITE,
    FILL_BLACK,
    CREATE_MASK_SELECTION,
    CREATE_MASK_OUTSIDE_SELECTION,
    HIDE_SELECTION,
    REVEAL_SELECTION,
    TOGGLE_ENABLED,
    TOGGLE_LINKED,
    TOGGLE_OVERLAY,
    INVERT,
    LOAD_AS_SELECTION,
    APPLY,
    DELETE,
}

@Serializable
enum class FillSubTool {
    BUCKET, ENCLOSE_AND_FILL, ENCLOSE_AND_ERASE, LASSO_FILL, LASSO_ERASE,
    /** Lasso fill in the main colour with an edge of brush width in the sub colour, as one stroke. */
    LASSO_EDGE,
    LEFTOVER_PEN;

    /** Draws a lasso rather than tapping a seed. */
    val drawsLasso: Boolean get() = this != BUCKET

    /** Takes colour away from the layer instead of adding it. */
    val erases: Boolean get() = this == ENCLOSE_AND_ERASE || this == LASSO_ERASE

    /** Fills only the regions the reference's lines close off inside the lasso. */
    val referencesLines: Boolean get() = this == ENCLOSE_AND_FILL || this == ENCLOSE_AND_ERASE
}

fun defaultInkLayers(): List<InkLayer> = listOf(
    InkLayer(LayerIds.BACKGROUND, "Background", LayerRole.BACKGROUND, locked = true),
    // The first layer; older files keep the name they were saved with.
    InkLayer(LayerIds.INK, "Layer 1", LayerRole.INK),
)

@Serializable
sealed interface PageBackground {
    @Serializable @SerialName("paper")
    data class Paper(val colorArgb: Long = 0xFFFFFFFF, val pattern: PaperPattern = PaperPattern.PLAIN, val density: PaperDensity = PaperDensity.DENSE) : PageBackground
    @Serializable @SerialName("pdf")
    data class Pdf(val assetPath: String, val pageIndex: Int) : PageBackground
    @Serializable @SerialName("image")
    data class Image(
        val assetPath: String,
        val paperAspectRatio: Float = 0f,
        val cropToFill: Boolean = false,
        val paperColorArgb: Long = 0xFFFFFFFF,
    ) : PageBackground
}

@Serializable
enum class PaperDensity(val spacingScale: Float) { DENSE(1f), MEDIUM(1.7f), SPACIOUS(2.5f) }

@Serializable
enum class PaperPattern { PLAIN, GRID, DOT, RULED, CORNELL }

@Serializable
sealed interface PageElement {
    val id: String
    val x: Float
    val y: Float
    val width: Float
    val height: Float
    val rotationDegrees: Float
    val opacity: Float
    val layerId: String
    val deformation: ElementDeformation?

    @Serializable @SerialName("text")
    data class Text(override val id: String = UUID.randomUUID().toString(), override val x: Float, override val y: Float, override val width: Float = 600f, override val height: Float = 120f, override val rotationDegrees: Float = 0f, override val opacity: Float = 1f, override val layerId: String = LayerIds.INK, override val deformation: ElementDeformation? = null, val text: String, val colorArgb: Long = 0xFF111111, val textSize: Float = 42f, val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val alignment: InkTextAlignment = InkTextAlignment.START, val listStyle: TextListStyle = TextListStyle.NONE, val lineSpacing: Float = 1.2f,
        /** `system:<family>`, `font:<id>` (see [TextFonts]) or null for the default font. */ val fontFamily: String? = null,
        /** Extra space between letters, in em. */ val letterSpacing: Float = 0f,
        /** Breaks lines at the box edge. */ val wrap: Boolean = false,
        /** Fits the box to its lines: the height, or the width of vertical text. */ val autoFit: Boolean = false,
        /** Text edge: an outline around the glyphs, in page units; 0 is none. */ val edgeWidth: Float = 0f,
        val edgeArgb: Long = 0xFFFFFFFF,
        /** Vertical writing: top-to-bottom columns, placed right to left. */ val vertical: Boolean = false,
        /** Furigana over (or, in vertical text, beside) spans of [text]. */ val ruby: List<RubySpan> = emptyList(),
        /** Centres the lines in the box across the line direction, as text inside a balloon. */ val centered: Boolean = false,
        /** Horizontal and vertical ratio: glyph width and height scale, 1 is 100 %. */ val horizontalRatio: Float = 1f,
        val verticalRatio: Float = 1f,
        /** Background colour behind the text frame, its alpha the opacity; null is none. */ val backgroundArgb: Long? = null,
        /** Auto TateChuYoko: half-width runs up to this many letters stand across a vertical column; 0 is none. */ val tateChuYoko: Int = 2,
        /** The font another app set this text in (a .clip text layer), written back when the text is exported there. */ val sourceFont: SourceFont? = null,
        /** Circular text: set along this circle round the box centre; null is ordinary text. */ val circle: TextCircle? = null,
        /** Style per character: parts of the text in their own size, colour or font. */ val styles: List<TextStyleSpan> = emptyList(),
        /** Skew: the letters slanted by this many degrees (positive leans right). */ val skewDegrees: Float = 0f,
        /** Further text settings: strikethrough, outline, justify, position in frame, anti-aliasing, OpenType, vertical skew, flips, ruby. */ val look: TextLook = TextLook()) : PageElement

    @Serializable @SerialName("sticky")
    data class Sticky(
        override val id: String = UUID.randomUUID().toString(),
        override val x: Float,
        override val y: Float,
        override val width: Float = 360f,
        override val height: Float = 260f,
        override val rotationDegrees: Float = 0f,
        override val opacity: Float = 1f,
        override val layerId: String = LayerIds.INK, override val deformation: ElementDeformation? = null,
        val text: String,
        val colorArgb: Long = 0xFFE5E5E5,
        val collapsed: Boolean = false,
    ) : PageElement

    @Serializable @SerialName("shape")
    data class Shape(override val id: String = UUID.randomUUID().toString(), override val x: Float, override val y: Float, override val width: Float, override val height: Float, override val rotationDegrees: Float = 0f, override val opacity: Float = 1f, override val layerId: String = LayerIds.INK, override val deformation: ElementDeformation? = null, val kind: ShapeKind = ShapeKind.RECTANGLE, val colorArgb: Long = 0xFF111111, val fillArgb: Long? = null, val strokeWidth: Float = 5f, val path: List<ShapeVertex> = emptyList(), val gradientEndArgb: Long? = null, val gradientStartX: Float = 0f, val gradientStartY: Float = .5f, val gradientEndX: Float = 1f, val gradientEndY: Float = .5f, val gradientKind: GradientKind = GradientKind.LINEAR, val gradientEdgeMode: GradientEdgeMode = GradientEdgeMode.CLAMP, val gradientReverse: Boolean = false, val gradientDither: Boolean = true, val gradientEllipseRatio: Float = .6f, val gradientStops: List<GradientColorStop> = emptyList(), val maskAssetPath: String? = null) : PageElement

    @Serializable @SerialName("image")
    data class Image(override val id: String = UUID.randomUUID().toString(), override val x: Float, override val y: Float, override val width: Float, override val height: Float, override val rotationDegrees: Float = 0f, override val opacity: Float = 1f, override val layerId: String = LayerIds.INK, override val deformation: ElementDeformation? = null, val assetPath: String, val crop: ImageCrop = ImageCrop(), val mask: ImageMask = ImageMask.RECTANGLE, val cornerRadius: Float = 24f,
        /** File object: the linked file this image was last read from; null for a plain imported image. */
        val source: FileObjectSource? = null,
        /** Movie layer: the movie this image shows a frame of, by the current frame ([MediaTracks]); [assetPath] is its first frame. */
        val movie: MovieSource? = null) : PageElement

    @Serializable @SerialName("fill")
    data class Fill(override val id: String = UUID.randomUUID().toString(), override val x: Float, override val y: Float, override val width: Float, override val height: Float, override val rotationDegrees: Float = 0f, override val opacity: Float = 1f, override val layerId: String = LayerIds.INK, override val deformation: ElementDeformation? = null, val colorArgb: Long = 0xFF111111, val maskAssetPath: String) : PageElement

    /** A comic balloon; tails are in box fractions, so they follow every move, resize and rotation. */
    @Serializable @SerialName("balloon")
    data class Balloon(override val id: String = UUID.randomUUID().toString(), override val x: Float, override val y: Float, override val width: Float = 420f, override val height: Float = 300f, override val rotationDegrees: Float = 0f, override val opacity: Float = 1f, override val layerId: String = LayerIds.INK, override val deformation: ElementDeformation? = null,
        val shape: BalloonShape = BalloonShape.ELLIPSE,
        val fillArgb: Long = 0xFFFFFFFF,
        val lineArgb: Long = 0xFF111111,
        /** Outline width in page units; 0 draws no line. */ val lineWidth: Float = 4f,
        val tails: List<BalloonTail> = emptyList(),
        /** The [Text] kept inside this balloon. */ val textId: String? = null,
        /** [BalloonShape.CUSTOM] only: the drawn outline in box fractions, closed; [smooth] passes a curve through it. */
        val outline: List<ShapeVertex> = emptyList(),
        val smooth: Boolean = false,
        /** [BalloonShape.ROUNDED]: roundness of corner, 0..1 of the shorter half side; null keeps the default. */
        val cornerRoundness: Float? = null,
        /** Anti-aliasing for the balloon line: 0 none to 3 strong. */
        val antiAlias: Int = 2,
        /** Rough rounded balloon: the line is painted along the outline by a rough brush instead of a clean pen. */
        val roughLine: Boolean = false,
        /** Flash balloon: these flash lines, laid out in the balloon's box, drawn instead of its outline and fill. */ val flash: LayerGenerator.EffectLines? = null) : PageElement

    @Serializable @SerialName("link")
    data class Link(
        override val id: String = UUID.randomUUID().toString(),
        override val x: Float,
        override val y: Float,
        override val width: Float = 620f,
        override val height: Float = 150f,
        override val rotationDegrees: Float = 0f,
        override val opacity: Float = 1f,
        override val layerId: String = LayerIds.INK, override val deformation: ElementDeformation? = null,
        val title: String,
        val url: String = "",
        val targetDocumentId: String? = null,
        val targetPageId: String? = null,
    ) : PageElement
}

@Serializable
enum class BalloonShape {
    ELLIPSE, ROUNDED, RECTANGLE, CLOUD, FLASH,
    /** Drawn with Curve balloon or Balloon pen: the balloon's own outline. */
    CUSTOM,
}

/**
 * A tail from the balloon's centre to ([tipX], [tipY]) in box fractions. With no [points] it is
 * straight, or curved sideways by [bend]; [points] are polyline or spline control points on
 * the way (a spline when [curved]). [rounded] is Rounded tail: a trail of shrinking ovals.
 */
@Serializable
data class BalloonTail(val tipX: Float, val tipY: Float, val curved: Boolean = false, val bend: Float = .3f, val baseWidth: Float = .22f,
    val points: List<ShapeVertex> = emptyList(), val rounded: Boolean = false)

/** Ruby text over the characters [start] until [end] of a text object. */
@Serializable
data class RubySpan(val start: Int, val end: Int, val text: String)

/** A font by its family and PostScript name, as a .clip file stores it. */
@Serializable
data class SourceFont(val family: String, val postScript: String = "")

@Serializable
enum class ShapeKind { RECTANGLE, ELLIPSE, TRIANGLE, DIAMOND, LINE, ARROW, FREEFORM }

@Serializable
data class ShapeVertex(val x: Float, val y: Float)

@Serializable
enum class InkTextAlignment { START, CENTER, END }

@Serializable
enum class TextListStyle { NONE, BULLET, NUMBERED, CHECKBOX }

@Serializable
enum class ImageMask { RECTANGLE, ROUNDED, OVAL }

@Serializable
data class ImageCrop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    fun normalized(minimumSpan: Float = .05f): ImageCrop {
        val span = minimumSpan.coerceIn(.001f, 1f)
        val normalizedRight = right.coerceIn(span, 1f)
        val normalizedBottom = bottom.coerceIn(span, 1f)
        val normalizedLeft = left.coerceIn(0f, normalizedRight - span)
        val normalizedTop = top.coerceIn(0f, normalizedBottom - span)
        return ImageCrop(normalizedLeft, normalizedTop, normalizedRight, normalizedBottom)
    }

    fun pixelBounds(width: Int, height: Int): PixelBounds {
        val safe = normalized()
        val x = (safe.left * width).toInt().coerceIn(0, (width - 1).coerceAtLeast(0))
        val y = (safe.top * height).toInt().coerceIn(0, (height - 1).coerceAtLeast(0))
        val rightPixel = (safe.right * width).toInt().coerceIn(x + 1, width.coerceAtLeast(x + 1))
        val bottomPixel = (safe.bottom * height).toInt().coerceIn(y + 1, height.coerceAtLeast(y + 1))
        return PixelBounds(x, y, rightPixel - x, bottomPixel - y)
    }
}

data class PixelBounds(val x: Int, val y: Int, val width: Int, val height: Int)

@Serializable
data class InkFolder(val id: String = UUID.randomUUID().toString(), val name: String, val parentId: String? = null,
    val trashedAt: Long? = null, val trashBatchId: String? = null)

/** A tileset of [size]-pixel square tiles, each stored compactly (see [app.inkloom.pixel.TileCodec]). */
@Serializable
data class PageTileset(val size: Int, val tiles: List<String> = emptyList())
