package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushSourceEdits
import app.inkloom.brushpresetv5.BuiltInBrushSource
import app.inkloom.brushpresetv5.ProceduralTipKind
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Rotate, invert, trim and square (a tip) or blend edges (a grain), as icons. */
@Composable
internal fun BrushSourceTransforms(grain: Boolean, enabled: Boolean, language: UiLanguage, onOperation: (SourceImageOperation) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SourceAction(InkloomIcons.Rotate, tr("Rotate 90°", "旋转 90°"), enabled) { onOperation(SourceImageOperation.ROTATE) }
        SourceAction(InkloomIcons.Invert, tr("Invert", "反转"), enabled) { onOperation(SourceImageOperation.INVERT) }
        // Crop away empty margins; a tip is also padded to a square so it turns evenly with the stroke.
        SourceAction(InkloomIcons.Trim, tr("Trim to content", "裁到内容"), enabled) { onOperation(SourceImageOperation.TRIM) }
        if (grain) SourceAction(InkloomIcons.Tile, tr("Blend repeating edges", "平铺边缘融合"), enabled) { onOperation(SourceImageOperation.REPEAT) }
        else SourceAction(InkloomIcons.Square, tr("Make square", "补成正方形"), enabled) { onOperation(SourceImageOperation.SQUARE) }
    }
}

@Composable
private fun SourceAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    HoverTooltip(label) {
        IconButton(onClick, Modifier.size(36.dp), enabled = enabled) {
            Icon(icon, label, Modifier.size(20.dp), tint = if (enabled) Ink else MutedInk.copy(alpha = .35f))
        }
    }
}

/**
 * Every source a role can take, as thumbnails: import first, then the generated tips (primary tip
 * only), then the built-in originals of the role's kind. A grain role lists only grains.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun BrushSourceGrid(draft: BrushPresetV5, role: BrushSourceRole, current: String?, language: UiLanguage, enabled: Boolean,
    onImport: () -> Unit, onBuiltIn: (BuiltInBrushSource) -> Unit, onGenerated: (ProceduralTipKind) -> Unit,
    /** Brush-tip materials from the material library, by name and picture path; a tap uses the picture. */
    materials: List<Pair<String, String>> = emptyList(), onMaterial: (String) -> Unit = {}) {
    val grain = role.grain
    val chosenBuiltIn by produceState<BuiltInBrushSource?>(null, current, grain) {
        value = withContext(Dispatchers.Default) { runCatching { BrushSourceWorkspace.builtInAt(current, grain) }.getOrNull() }
    }
    val generated = if (role == BrushSourceRole.SHAPE) BrushSourceEdits.generatedTip(draft) else null
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SourceTile(null, language.text("Import image", "导入图片"), false, onImport, icon = InkloomIcons.Image, enabled = enabled)
        materials.forEach { (name, path) ->
            SourceTile(if (grain) BrushSourcePreview.Grain(app.inkloom.engine.v5.material.GrainMaskRequest(path)) else BrushSourcePreview.Shape(app.inkloom.engine.v5.material.BrushTipMaskRequest(path, 1f)),
                name, current == path, { onMaterial(path) }, enabled = enabled)
        }
        if (role == BrushSourceRole.SHAPE) BrushSourceEdits.generatedTips.forEach { kind ->
            val hardness = draft.tip.hardness.coerceIn(0f, 1f)
            val tooth = draft.tipTexture?.toothStrength?.coerceIn(0f, 1f) ?: .8f
            SourceTile(BrushSourcePreview.Procedural(kind, hardness, tooth, draft.renderSeed), kind.localizedLabel(language),
                generated == kind, { if (generated != kind) onGenerated(kind) }, enabled = enabled)
        }
        BuiltInBrushSource.entries.filter { it.grain == grain }.forEach { source ->
            SourceTile(BrushSourcePreview.BuiltIn(source), language.text(source.english, source.chinese),
                chosenBuiltIn == source, { onBuiltIn(source) }, enabled = enabled)
        }
    }
}

