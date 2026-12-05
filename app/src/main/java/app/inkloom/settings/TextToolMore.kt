package app.inkloom.settings

import app.inkloom.document.PageElement
import app.inkloom.document.TextLook
import kotlinx.serialization.Serializable

/** CSP's Color for the Text tool: the main or sub drawing colour, or a colour of its own. */
@Serializable
enum class TextColorSource { MAIN, SUB, USER }

/** CSP's text Anti-aliasing: as the canvas's expression colour says (smooth on a colour canvas), on or off. */
@Serializable
enum class TextAntiAlias { CANVAS, ON, OFF }

/** CSP's Editing properties > Apply to: a tool change reaches only new text, or also the selected text. */
@Serializable
enum class TextApplyTo { NEW_ONLY, SELECTED }

/** CSP's Drag for the Text tool: dragging on the canvas makes a text box, selects a text, or does nothing. */
@Serializable
enum class TextDragOperation { CREATE_BOX, SELECT_TEXT, NONE }

/** CSP's Transform Mode for a selected text's handles. */
@Serializable
enum class TextTransformMode { SCALE_ROTATE, SCALE, ROTATE, SKEW, SCALE_ROTATE_SKEW;
    val scales: Boolean get() = this == SCALE_ROTATE || this == SCALE || this == SCALE_ROTATE_SKEW
    val rotates: Boolean get() = this == SCALE_ROTATE || this == ROTATE || this == SCALE_ROTATE_SKEW
    val skews: Boolean get() = this == SKEW || this == SCALE_ROTATE_SKEW
}

/**
 * The Text tool's settings beyond [TextToolSettings]' first rows, as CSP's Sub Tool Detail has them:
 * colour source, edge colour, wrapping, line space by length, condense, rotation and skew,
 * anti-aliasing, Apply to, Drag and object snapping.
 */
@Serializable
data class TextToolMore(
    val colorSource: TextColorSource = TextColorSource.MAIN,
    val userColor: Long = 0xFF000000,
    val edgeColor: Long = 0xFFFFFFFF,
    val wrap: Boolean = false,
    /** Line space How to specify: by length (page units between lines) instead of a percentage. */
    val lineSpaceByLength: Boolean = false,
    val lineSpaceLength: Float = 0f,
    /** CSP's Condense text (Tsume), 0..1. */
    val tsume: Float = 0f,
    val rotation: Float = 0f,
    val skew: Float = 0f,
    val antiAlias: TextAntiAlias = TextAntiAlias.CANVAS,
    val applyTo: TextApplyTo = TextApplyTo.SELECTED,
    val dragOperation: TextDragOperation = TextDragOperation.CREATE_BOX,
    /** CSP's Selection mode of the Text tool: how a tap or Select text drag changes the selected texts (New selection). */
    val selectionMode: ObjectSelectionMode = ObjectSelectionMode.NEW,
    /** CSP's ObjectUseSnap: text being moved snaps to other objects. */
    val objectSnap: Boolean = true,
    /** CSP's Transform: Show resize handle (TextEnableHandle), Mode (TextTransformType) and Keep aspect ratio (TextFixAspect). */
    val showHandle: Boolean = true,
    val transformMode: TextTransformMode = TextTransformMode.SCALE_ROTATE,
    val keepAspect: Boolean = false,
    /** CSP's Mixing fonts, and the one new text is entered in (by name); null is none. */
    val mixingFonts: List<app.inkloom.document.MixingFont> = emptyList(),
    val mixingFont: String? = null,
) {
    /** The mixing font new text is entered in. */
    val activeMixingFont: app.inkloom.document.MixingFont? get() = mixingFonts.firstOrNull { it.name == mixingFont }

    fun normalized(): TextToolMore = copy(
        lineSpaceLength = lineSpaceLength.takeIf(Float::isFinite)?.coerceIn(LINE_LENGTH_RANGE) ?: 0f,
        tsume = tsume.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
        rotation = rotation.takeIf(Float::isFinite)?.let { ((it + 180f) % 360f + 360f) % 360f - 180f } ?: 0f,
        skew = skew.takeIf(Float::isFinite)?.coerceIn(-TextLook.SKEW_LIMIT, TextLook.SKEW_LIMIT) ?: 0f,
    )

    /** The line pitch as a share of [size]: [percent] or, by length, the size plus the length between lines. */
    fun lineSpacing(size: Float, percent: Float): Float =
        if (!lineSpaceByLength || size <= 0f) percent else ((size + lineSpaceLength) / size).coerceIn(TextToolSettings.lineSpacingRange)

    /** Letter spacing in em with Condense text taken off. */
    fun letterSpacing(spacing: Float): Float = (spacing - tsume * TSUME_EM).coerceIn(TextToolSettings.letterSpacingRange)

    /** The colour new text takes from [main], [sub] or this tool's own colour. */
    fun color(main: Long, sub: Long): Long = when (colorSource) { TextColorSource.MAIN -> main; TextColorSource.SUB -> sub; TextColorSource.USER -> userColor }

    companion object {
        val LINE_LENGTH_RANGE = -50f..400f
        /** Condense at 100 % closes this much space between letters, in em. */
        const val TSUME_EM = .1f
    }
}

/** [target] with each of [new]'s fields that differ from [old], as CSP applies a tool change to the selected text. */
internal fun TextLook.changedFrom(old: TextLook, target: TextLook): TextLook {
    var result = target
    fun <T> on(value: (TextLook) -> T, set: TextLook.(T) -> TextLook) { if (value(this) != value(old)) result = result.set(value(this)) }
    on({ it.strikethrough }) { copy(strikethrough = it) }
    on({ it.outline }) { copy(outline = it) }
    on({ it.justify }) { copy(justify = it) }
    on({ it.framePosition }) { copy(framePosition = it) }
    on({ it.antiAlias }) { copy(antiAlias = it) }
    on({ it.kerning }) { copy(kerning = it) }
    on({ it.halfMetrics }) { copy(halfMetrics = it) }
    on({ it.ligatures }) { copy(ligatures = it) }
    on({ it.contextualAlternates }) { copy(contextualAlternates = it) }
    on({ it.verticalSkewDegrees }) { copy(verticalSkewDegrees = it) }
    on({ it.flipHorizontal }) { copy(flipHorizontal = it) }
    on({ it.flipVertical }) { copy(flipVertical = it) }
    on({ it.ruby }) { copy(ruby = it) }
    return result
}

/** [text] with the parts of [more] that changed from [old], for the selected text. */
internal fun TextToolMore.changedFrom(old: TextToolMore, text: PageElement.Text): PageElement.Text {
    var result = text
    if (edgeColor != old.edgeColor) result = result.copy(edgeArgb = edgeColor)
    if (wrap != old.wrap && text.circle == null) result = result.copy(wrap = wrap)
    if (rotation != old.rotation) result = result.copy(rotationDegrees = rotation)
    if (skew != old.skew) result = result.copy(skewDegrees = skew)
    if (colorSource == TextColorSource.USER && (userColor != old.userColor || old.colorSource != TextColorSource.USER)) result = result.copy(colorArgb = userColor)
    return result
}
