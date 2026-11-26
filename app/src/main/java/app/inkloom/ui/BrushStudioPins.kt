package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.brushpresetv5.OwnedBrushPreset
import app.inkloom.brushpresetv5.PresetOwnership
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.PreferenceBrushPropertyPinStore
import app.inkloom.settings.isPinnableBrushOption

/** The Studio's eyes: which settings of [brush] show in Tool Settings, and a way to change one. */
internal class BrushStudioPins(private val pinned: Set<String>, private val toggle: (String, Boolean) -> Unit) {
    /** Null for a setting that always shows (size, opacity), which has no eye. */
    fun state(optionId: String): Boolean? = if (isPinnableBrushOption(optionId)) optionId in pinned else null

    fun set(optionId: String, on: Boolean) = toggle(optionId, on)
}

/** Reads the shared pin store, so a change here reaches Tool Settings at once, and back. */
@Composable
internal fun rememberBrushStudioPins(brush: ImportedBrush, preset: BrushPresetV5): BrushStudioPins {
    val context = LocalContext.current
    val store = remember(context) { PreferenceBrushPropertyPinStore.of(context) }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(store) { store.changes.collect { revision++ } }
    val family = preset.identity.family
    // The stored order, unfiltered: an eye shows what is pinned even while an edit hides the setting.
    val pinned = remember(brush.id, brush.derivedFromFactoryId, family, revision) {
        store.load().stored(brush.id, brush.derivedFromFactoryId, family).toSet()
    }
    return BrushStudioPins(pinned) { id, on -> store.toggle(brush, id, on) }
}

/**
 * The library record the pins of [this] belong to, when the caller didn't pass one: the same id and
 * factory lineage, so the pins match the ones Tool Settings reads for that brush.
 */
internal fun OwnedBrushPreset.pinTarget(): ImportedBrush = ImportedBrush(
    id = id,
    name = preset.identity.name,
    format = if (isFactory) BrushFormat.SYSTEM else BrushFormat.INKLOOM,
    compatibility = Compatibility.COMPLETE,
    sizeBytes = 0L,
    report = emptyList(),
    derivedFromFactoryId = (ownership as? PresetOwnership.User)?.derivedFromFactoryId,
    v5PresetJson = BrushPresetV5Codec.encode(preset),
)
