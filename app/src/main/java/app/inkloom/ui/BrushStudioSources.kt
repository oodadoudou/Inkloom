package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushOptionGroup
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushSourceEdits
import app.inkloom.settings.UiLanguage

/**
 * The tips and textures of a Brush Studio category as thumbnail tiles. Tapping a tile opens its
 * picker at that tile ([onOpen] gets the role and index; one past the end adds); a tip sequence is
 * reordered in place by dragging, through [onChange].
 */
@Composable
internal fun BrushStudioSources(preset: BrushPresetV5, group: BrushOptionGroup, language: UiLanguage,
    onOpen: (BrushSourceRole, Int) -> Unit, onChange: (BrushPresetV5) -> Unit) {
    val roles = when (group) {
        BrushOptionGroup.TIP -> listOf(BrushSourceRole.SHAPE)
        BrushOptionGroup.PAPER -> listOf(BrushSourceRole.GRAIN)
        BrushOptionGroup.DUAL_SHAPE -> listOf(BrushSourceRole.SECONDARY_SHAPE)
        BrushOptionGroup.DUAL_GRAIN -> listOf(BrushSourceRole.SECONDARY_GRAIN)
        BrushOptionGroup.SOURCES -> listOfNotNull(BrushSourceRole.SHAPE, BrushSourceRole.GRAIN, BrushSourceRole.SECONDARY_SHAPE,
            BrushSourceRole.SECONDARY_GRAIN.takeIf { preset.dual != null })
        else -> emptyList()
    }
    val labelled = group == BrushOptionGroup.SOURCES
    // Airbrushes draw without images, so their generated tip is shown but cannot be changed.
    val editable = preset.identity.family != BrushFamily.AIRBRUSH
    BoxWithConstraints {
        // Beside the tiles when there is room for a few of them, above them on a phone.
        val inline = maxWidth >= 300.dp
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            roles.forEach { role ->
                val strip = @Composable { SourceRoleStrip(preset, role, language, editable, onOpen, onChange) }
                when {
                    !labelled -> strip()
                    inline -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(role.localizedLabel(language), Modifier.width(88.dp), fontSize = 13.sp, maxLines = 1)
                        strip()
                    }
                    else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(role.localizedLabel(language), fontSize = 13.sp, maxLines = 1)
                        strip()
                    }
                }
            }
            if (group == BrushOptionGroup.PAPER) {
                val paper = remember(preset, language) { paperGrainCard(preset, language) }
                paper?.let { SourceTile(it.source, it.title, false, null) }
            }
        }
    }
}

@Composable
private fun SourceRoleStrip(preset: BrushPresetV5, role: BrushSourceRole, language: UiLanguage, editable: Boolean,
    onOpen: (BrushSourceRole, Int) -> Unit, onChange: (BrushPresetV5) -> Unit) {
    val paths = sourcePaths(preset, role)
    val canAdd = editable && when (role) {
        BrushSourceRole.SHAPE -> paths.isNotEmpty()
        BrushSourceRole.SECONDARY_SHAPE -> true
        BrushSourceRole.GRAIN, BrushSourceRole.SECONDARY_GRAIN -> paths.isEmpty()
    }
    BrushSourceStrip(preset, role, language, selected = null, onSelect = if (editable) ({ onOpen(role, it) }) else null,
        onMove = if (editable && !role.grain && paths.size > 1) { from, to ->
            onChange(BrushSourceEdits.moveTip(preset, role == BrushSourceRole.SECONDARY_SHAPE, from, to))
        } else null,
        onAdd = if (canAdd) ({ onOpen(role, paths.size) }) else null)
}
