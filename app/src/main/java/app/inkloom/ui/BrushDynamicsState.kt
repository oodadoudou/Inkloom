package app.inkloom.ui

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.roundToIntRect
import app.inkloom.brushpresetv5.BrushDynamicsChannels
import app.inkloom.brushpresetv5.BrushDynamicsSession
import app.inkloom.brushpresetv5.BrushDynamicsValues
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.model.BrushToolRole
import app.inkloom.model.ImportedBrush

/**
 * What a property row needs to show and edit one brush's dynamics. [onPreset] applies a change at
 * once (live on the canvas); [onFinished] ends the gesture that made it, which saves it.
 */
@Stable
internal class BrushDynamicsBinding(
    val preset: BrushPresetV5,
    val offered: Set<String>,
    val onPreset: (BrushPresetV5) -> Unit,
    val onFinished: () -> Unit,
) {
    /** The dynamics of [valueId] (size, opacity, flow), or null when this brush has none for it. */
    fun values(valueId: String): BrushDynamicsValues? = BrushDynamicsChannels.forPreset(valueId, preset, offered)

    /** The row button's state, or null when the row gets no button. */
    fun state(valueId: String): DynamicsState? =
        values(valueId)?.let { if (it.active) DynamicsState.ON else DynamicsState.OFF }
}

/** A binding for [preset]; which options it offers is worked out once per brush revision. */
@Composable
internal fun rememberBrushDynamicsBinding(
    preset: BrushPresetV5?,
    onPreset: (BrushPresetV5) -> Unit,
    onFinished: () -> Unit,
): BrushDynamicsBinding? {
    preset ?: return null
    val offered = remember(preset.identity) { BrushDynamicsChannels.offeredIds(preset) }
    val change by rememberUpdatedState(onPreset)
    val finish by rememberUpdatedState(onFinished)
    return remember(preset, offered) { BrushDynamicsBinding(preset, offered, { change(it) }, { finish() }) }
}

/**
 * A binding that edits [brush] live and saves each finished gesture: [onLive] receives the brush the
 * canvas should draw with now, [onCommit] the saved brush (a new id when a factory brush was copied).
 * Null when [brush] isn't a painting or erasing brush with a V5 preset.
 */
@Composable
internal fun rememberActiveBrushDynamics(
    brush: ImportedBrush?,
    modifiedName: (ImportedBrush) -> String,
    onLive: (ImportedBrush) -> Unit,
    onCommit: (ImportedBrush) -> Unit,
    /** When set, a finished gesture saves in place: the brush as it was, and the edited preset. */
    onCommitInPlace: ((ImportedBrush, app.inkloom.brushpresetv5.BrushPresetV5) -> Unit)? = null,
): BrushDynamicsBinding? {
    val editable = brush?.takeIf { it.toolBinding.role in setOf(BrushToolRole.PAINT, BrushToolRole.ERASE) }
    val preset = remember(editable?.v5PresetJson) { editable?.v5PresetJson?.let(BrushPresetV5Codec::decodeOrNull) }
    val session = remember { mutableStateOf<BrushDynamicsSession?>(null) }
    val active by rememberUpdatedState(editable)
    return rememberBrushDynamicsBinding(preset,
        onPreset = { edited ->
            active?.let { current ->
                val next = BrushDynamicsSession.next(session.value, current, edited)
                session.value = next
                onLive(next.live)
            }
        },
        onFinished = {
            session.value?.let { finished ->
                session.value = null
                if (onCommitInPlace != null) { onCommitInPlace(finished.source, finished.edited); return@let }
                runCatching { finished.commit(modifiedName(finished.source)) }
                    .onSuccess { if (it !== finished.source) onCommit(it) }
                    .onFailure { error ->
                        Log.w("BrushDynamics", "Dynamics edit of ${finished.source.id} could not be saved", error)
                        onLive(finished.source)
                    }
            }
        },
    )
}

/** Which value's dynamics popup is open, and where each value's row sits in its window. */
@Stable
internal class BrushDynamicsPopupState {
    var openId: String? by mutableStateOf(null)
        private set
    var anchors: Map<String, IntRect> by mutableStateOf(emptyMap())
        private set

    fun open(valueId: String) { openId = valueId }
    fun close() { openId = null }

    internal fun place(valueId: String, bounds: IntRect) {
        if (anchors[valueId] != bounds) anchors = anchors + (valueId to bounds)
    }
}

@Composable
internal fun rememberBrushDynamicsPopupState(): BrushDynamicsPopupState = remember { BrushDynamicsPopupState() }

/** Marks the row the popup for [valueId] opens beside. */
internal fun Modifier.brushDynamicsAnchor(state: BrushDynamicsPopupState, valueId: String): Modifier =
    onGloballyPositioned { state.place(valueId, it.boundsInWindow().roundToIntRect()) }

/** A row's dynamics button: its state, what a tap does, and the modifier that anchors the popup. */
internal class DynamicsRowHook(val state: DynamicsState, val open: () -> Unit, val anchor: Modifier)

/** The hook for [valueId]'s row, or null when the brush has no dynamics for it. */
internal fun BrushDynamicsBinding?.hook(valueId: String, popup: BrushDynamicsPopupState): DynamicsRowHook? {
    val state = this?.state(valueId) ?: return null
    return DynamicsRowHook(state, { popup.open(valueId) }, Modifier.brushDynamicsAnchor(popup, valueId))
}

/**
 * Where the popup goes, all in pixels: under the row with its end edge on the row's end (where the
 * dynamics button is), above the row when it doesn't fit below, and always inside [visible].
 */
internal fun dynamicsPopupPosition(
    anchor: IntRect,
    visible: IntRect,
    popup: IntSize,
    layoutDirection: LayoutDirection,
    gap: Int,
    margin: Int,
): IntOffset {
    val minX = visible.left + margin
    val maxX = (visible.right - margin - popup.width).coerceAtLeast(minX)
    val minY = visible.top + margin
    val maxY = (visible.bottom - margin - popup.height).coerceAtLeast(minY)
    val x = if (layoutDirection == LayoutDirection.Ltr) anchor.right - popup.width else anchor.left
    val below = anchor.bottom + gap
    val above = anchor.top - gap - popup.height
    val y = when {
        below <= maxY -> below
        above >= minY -> above
        else -> below.coerceIn(minY, maxY)
    }
    return IntOffset(x.coerceIn(minX, maxX), y)
}
