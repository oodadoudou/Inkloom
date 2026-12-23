package app.inkloom.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import app.inkloom.document.InkPage
import app.inkloom.document.ObjectClipboard
import app.inkloom.document.ObjectClipboardContent
import app.inkloom.document.PageElement
import app.inkloom.document.VectorLinePick
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/**
 * The objects and vector lines Copy and Cut took. They paste while the system clipboard still holds
 * what was put there with them; copying pixels, or anything in another app, replaces them.
 */
internal object ObjectClipboardStore {
    private const val LABEL = "Inkloom objects"
    private var content: ObjectClipboardContent? = null

    fun publish(context: Context, copied: ObjectClipboardContent) {
        content = copied
        // Texts go out as their words, so they also paste into other apps.
        val words = (copied as? ObjectClipboardContent.Elements)?.elements?.filterIsInstance<PageElement.Text>()?.joinToString("\n") { it.text }.orEmpty()
        runCatching { context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(LABEL, words)) }
    }

    fun current(context: Context): ObjectClipboardContent? {
        val clip = runCatching { context.getSystemService(ClipboardManager::class.java)?.primaryClip }.getOrNull()
        return content.takeIf { clip?.description?.label == LABEL }
    }
}

/**
 * Edit > Cut, Copy and Paste on whatever is selected: a picked object (text, balloon, shape,
 * image…), the vector lines the Object tool picked, or the selection's pixels.
 */
internal class EditorClipboard(
    private val context: Context,
    private val language: UiLanguage,
    private val canvas: InkCanvasView?,
    private val page: InkPage,
    private val activeLayerId: String,
    private val selectedElementId: String?,
    private val clearElement: () -> Unit,
    private val addElement: (PageElement) -> Unit,
    private val removeElement: (String) -> Unit,
    /** Makes a new cel in the animation folder being drawn in and draws in it (Paste to new layer). */
    private val newCel: (() -> Unit)? = null,
) {
    private fun say(english: String, chinese: String) = Toast.makeText(context, language.text(english, chinese), Toast.LENGTH_SHORT).show()

    fun copy(cut: Boolean) {
        selectedElementId?.let { id ->
            val copied = ObjectClipboard.copied(page, id) ?: return
            ObjectClipboardStore.publish(context, copied)
            if (cut) { copied.elements.forEach { removeElement(it.id) }; clearElement() }
            return
        }
        val view = canvas ?: return
        val picked = view.pickedVectorLineIds()
        if (picked.isNotEmpty()) {
            val lines = view.vectorContent()?.strokes?.filter { it.id in picked }.orEmpty()
            if (lines.isEmpty()) return
            ObjectClipboardStore.publish(context, ObjectClipboardContent.VectorLines(lines))
            if (cut) view.editPickedVectorLines { content, ids -> VectorLinePick.deleted(content, ids) }
            return
        }
        val done = if (cut) view.cutSelectionToClipboard() else view.copySelectionToClipboard()
        if (!done) say(if (cut) "Select something before cutting." else "Select something before copying.",
            if (cut) "请先选择内容再剪切。" else "请先选择内容再复制。")
    }

    /** [keepSelection] leaves the selection as it is; else the pasted pixels become the selection. */
    fun paste(atViewCenter: Boolean, ontoNewCel: Boolean = false, keepSelection: Boolean = false) {
        when (val copied = ObjectClipboardStore.current(context)) {
            is ObjectClipboardContent.Elements -> {
                clearElement()
                ObjectClipboard.pasted(copied.elements, page, activeLayerId).forEach(addElement)
            }
            is ObjectClipboardContent.VectorLines -> {
                if (canvas?.pasteVectorLines(copied.lines, ObjectClipboard.PASTE_OFFSET, ObjectClipboard.PASTE_OFFSET) != true)
                    say("Choose a vector layer to paste vector lines.", "请选择矢量图层再粘贴矢量线。")
            }
            null -> {
                clearElement()
                val svg = SvgClipboard.text(context)
                if (svg != null && ActiveCanvasPreferences.value.command.svgAsVectorLines) {
                    val lines = runCatching { app.inkloom.document.VectorSvg.import(svg, page.width, page.height) }.getOrDefault(emptyList())
                    when {
                        lines.isEmpty() -> say("The SVG has no lines.", "SVG 中没有线条。")
                        canvas?.pasteVectorLines(lines, 0f, 0f) != true -> say("Choose a vector layer to paste vector lines.", "请选择矢量图层再粘贴矢量线。")
                    }
                    return
                }
                if (!ontoNewCel && newCel != null && AnimationCelPaste.wantsNewCel(page, activeLayerId)) {
                    AnimationCelPaste.pending = atViewCenter to activeLayerId
                    newCel.invoke()
                    return
                }
                if (canvas?.pasteSelectionFromClipboard(atViewCenter, keepSelection) != true)
                    say("The clipboard has nothing to paste here.", "剪贴板中没有可粘贴的内容。")
            }
        }
    }
}
