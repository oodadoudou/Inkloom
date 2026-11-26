package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.PreferenceBrushPropertyPinStore

/** The brush's pinned option ids, refreshed whenever a pin changes anywhere. */
@Composable
internal fun pinnedBrushOptions(brush: ImportedBrush): List<String> {
    val store = rememberBrushPropertyPinStore()
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(store) { store.changes.collect { revision++ } }
    return remember(brush.id, brush.v5PresetJson, brush.derivedFromFactoryId, revision) {
        brush.v5PresetJson?.let(BrushPresetV5Codec::decodeOrNull)?.let { store.pinned(brush, it) }.orEmpty()
    }
}

@Composable
internal fun rememberBrushPropertyPinStore(): PreferenceBrushPropertyPinStore {
    val context = LocalContext.current
    return remember(context) { PreferenceBrushPropertyPinStore.of(context) }
}
