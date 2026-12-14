package app.inkloom.ui

import androidx.compose.runtime.staticCompositionLocalOf
import app.inkloom.document.PageElement
import app.inkloom.settings.AppSettings
import app.inkloom.settings.SelectionShape

/**
 * Editor features that palettes and toolbars reach through a composition local provided by the app
 * shell, so the editor's own parameter list stays within what the Android runtime verifier accepts.
 */
internal class EditorBridge(
    private val settings: () -> AppSettings,
    private val updateSettings: (AppSettings) -> Unit,
    /** Page width and height in page units, for sizing a text object. */
    val pageSize: () -> Pair<Float, Float>?,
    val insertText: (PageElement.Text) -> Unit,
    /** Stores an object on the current page (a balloon drawn with the Comic tool), with the text it holds. */
    val putElement: (PageElement) -> Unit = {},
    /** The story editor, timelapse and webtoon export, opened for a file from the editor's menus. */
    val documentTools: DocumentTools = DocumentTools(),
) {
    /** The editor's canvas, registered by the canvas host when it is created. */
    var canvas: InkCanvasView? = null

    /** The editor's commands, registered by its command wiring, for palettes that run them. */
    var commandHost: EditorCommandHost? = null

    /** Makes the lines layers the effect line sub tools draw, registered by the editor. */
    var effectLines: EffectLinesSink? = null
    /** The current brush size for the Brush Size palette. */
    var brushSize: BrushSizeAccess? = null

    val appSettings: AppSettings get() = settings()

    fun changeSettings(change: (AppSettings) -> AppSettings) = updateSettings(change(settings()))

    /** What the app shell does for the editor's commands; the shell sets it before the editor composes. */
    var shell: EditorShellCommands = EditorShellCommands()

    val selectionShape: SelectionShape get() = settings().selectionShape

    fun setSelectionShape(shape: SelectionShape) {
        canvas?.beginSelectionInput(shape)
        updateSettings(settings().copy(selectionShape = shape))
    }

    /** Magic wand: only the touched, connected area (on), or every pixel of that colour (off). */
    val selectionContiguous: Boolean get() = settings().let { it.selectionEnclosedTransparent || it.selectionContiguous }

    fun setSelectionContiguous(contiguous: Boolean) = updateSettings(settings().let { if (contiguous && it.selectionEnclosedTransparent) it else it.copy(selectionEnclosedTransparent = false, selectionContiguous = contiguous) })

    /** Magic wand Close gap level: 0 off, 1-3 small to large. */
    val selectionCloseGapLevel: Int get() = settings().selectionCloseGapLevel

    fun cycleSelectionCloseGap() = updateSettings(settings().let { s -> s.copy(selectionCloseGapLevel = (s.selectionCloseGapLevel + 1) % 4,
        canvasPreferences = app.inkloom.settings.CanvasPreferences.decode(s.canvasPreferences).let { it.copy(autoSelect = it.autoSelect.copy(closeGapPixels = null)) }.encode()) })
}

/**
 * The file exports and layer locks the app shell owns, as the editor's menus and layer rows get
 * them. The command registry reaches them here, not through the editor's own parameters.
 */
internal class EditorShellCommands(
    val exportPdf: () -> Unit = {},
    val exportBundle: () -> Unit = {},
    val exportPages: () -> Unit = {},
    /** File > New from clipboard. */
    val newFromClipboard: () -> Unit = {},
    /** Opens a picture (its uri and file name) as a canvas of its own: the Sub view's Open the image on the canvas. */
    val openImage: (android.net.Uri, String) -> Unit = { _, _ -> },
    /** Document, page and layer id. */
    val toggleLayerLock: (String, String, String) -> Unit = { _, _, _ -> },
    val toggleLayerAlphaLock: (String, String, String) -> Unit = { _, _, _ -> },
)

internal val LocalEditorBridge = staticCompositionLocalOf<EditorBridge?> { null }
