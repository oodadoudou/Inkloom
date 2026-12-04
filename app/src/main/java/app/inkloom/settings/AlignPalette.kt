package app.inkloom.settings

import app.inkloom.document.AlignReference
import kotlinx.serialization.Serializable

/** What the Align/Distribute palette moves: the selected layers' content, or objects (texts, balloons, images). */
@Serializable
enum class AlignTarget { LAYERS, OBJECTS }

/** CSP's Align/Distribute palette settings: Align to, Align to text drawing bounds and Align to vector centre line. */
@Serializable
data class AlignPalette(
    val target: AlignTarget = AlignTarget.LAYERS,
    val reference: AlignReference = AlignReference.AUTO,
    val textBounds: Boolean = false,
    val vectorCenter: Boolean = false,
)

val AppSettings.alignPalette: AlignPalette get() = CanvasPreferences.decode(canvasPreferences).align

fun AppSettings.withAlignPalette(change: (AlignPalette) -> AlignPalette): AppSettings =
    CanvasPreferences.decode(canvasPreferences).let { copy(canvasPreferences = it.copy(align = change(it.align)).encode()) }
