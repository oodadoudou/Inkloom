package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushOptionDescriptor
import app.inkloom.brushpresetv5.BrushOptionGroup
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.settings.AppSettings
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.Paper

/** A row's edits: [change] follows a moving finger, [finish] saves the gesture once. */
internal class BrushStudioEdit(val change: (BrushPresetV5) -> Unit, val finish: () -> Unit) {
    /** A change that is its own gesture: a tile reorder, a picked source. */
    fun set(next: BrushPresetV5) { change(next); finish() }
}

/** The canvas size row's state, kept by the palette so the pad follows it. */
internal class StudioSizeRow(val size: BrushStudioSize, val value: Float, val onValue: (Float) -> Unit)

/**
 * The Studio's body: the categories, the chosen category's rows, and the drawing pad when shown.
 * A wide panel lists the categories beside the rows; a narrow one offers them as a menu above.
 */
@Composable
internal fun BrushStudioBody(
    panels: List<Pair<BrushOptionGroup, List<BrushOptionDescriptor>>>,
    selected: BrushOptionGroup,
    onSelect: (BrushOptionGroup) -> Unit,
    pad: BrushStudioPadState,
    settings: AppSettings,
    modifier: Modifier = Modifier,
    rows: LazyListScope.(BrushOptionGroup, List<BrushOptionDescriptor>) -> Unit,
) {
    val language = settings.language
    val active = panels.firstOrNull { it.first == selected } ?: panels.first()
    BoxWithConstraints(modifier) {
        val layout = BrushStudioBodyLayout.of(maxWidth.value, maxHeight.value, pad.shown)
        Column(Modifier.fillMaxSize()) {
            if (layout.categories == BrushStudioBodyLayout.Categories.MENU) {
                StudioCategoryMenu(panels.map { it.first }, active.first, language, onSelect,
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp))
            }
            Row(Modifier.weight(1f)) {
                if (layout.categories == BrushStudioBodyLayout.Categories.LIST) {
                    StudioCategories(panels.map { it.first }, active.first, language, onSelect, Modifier.width(layout.categoryWidth.dp))
                    VerticalDivider()
                }
                LazyColumn(Modifier.weight(1f).fillMaxHeight()
                    .semantics { contentDescription = language.text("Brush parameters", "笔刷参数") },
                    contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
                    rows(active.first, active.second)
                }
                if (layout.pad == BrushStudioBodyLayout.Pad.SIDE) {
                    VerticalDivider()
                    BrushStudioScratchPad(pad.preset, pad.size, settings, Modifier.weight(1f).fillMaxHeight())
                }
            }
            if (layout.pad == BrushStudioBodyLayout.Pad.BELOW) {
                HorizontalDivider()
                BrushStudioScratchPad(pad.preset, pad.size, settings, Modifier.fillMaxWidth().height(layout.padHeight.dp))
            }
        }
    }
}

/** What the drawing pad draws with, and whether it is shown. */
internal class BrushStudioPadState(val shown: Boolean, val preset: BrushPresetV5, val size: Float?)

@Composable
private fun StudioCategories(
    groups: List<BrushOptionGroup>,
    selected: BrushOptionGroup,
    language: UiLanguage,
    onSelect: (BrushOptionGroup) -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    LazyColumn(modifier.fillMaxHeight().background(Paper)
        .semantics { contentDescription = language.text("Brush categories", "笔刷类别") },
        contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(groups, key = { it.name }) { group ->
            val on = group == selected
            Text(group.localizedLabel(language),
                Modifier.fillMaxWidth().clip(shape).background(if (on) Ink else Color.Transparent)
                    .clickable { onSelect(group) }
                    .semantics { this.selected = on }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                fontSize = 13.sp, color = if (on) Paper else Ink, maxLines = 2)
        }
    }
}

/** The categories as one boxed field, as on a phone, so the rows keep the panel's width. */
@Composable
private fun StudioCategoryMenu(
    groups: List<BrushOptionGroup>,
    selected: BrushOptionGroup,
    language: UiLanguage,
    onSelect: (BrushOptionGroup) -> Unit,
    modifier: Modifier,
) {
    PropertyChoice(language.text("Category", "类别"), groups.map { it.localizedLabel(language) },
        groups.indexOf(selected).coerceAtLeast(0), { onSelect(groups[it]) }, modifier)
}

internal fun LazyListScope.studioRows(
    group: BrushOptionGroup,
    options: List<BrushOptionDescriptor>,
    preset: BrushPresetV5,
    language: UiLanguage,
    pins: BrushStudioPins,
    size: StudioSizeRow?,
    onOpenSource: (BrushSourceRole, Int) -> Unit,
    edit: BrushStudioEdit,
) {
    if (group == BrushOptionGroup.BASIC && size != null) item(key = "canvasSize") {
        BrushStudioSizeRow(size.size, size.value, language, size.onValue)
    }
    // Shape and Texture, the same rows as the Tool property's.
    if (group == BrushOptionGroup.BASIC) item(key = "materials") {
        androidx.compose.foundation.layout.Column { BrushMaterialRows(preset, edit::set) }
    }
    if (group == BrushOptionGroup.TIP) item(key = "shapePresets") { BrushShapePresetRow(preset, language, edit::set) }
    if (BrushStudioLayout.hasSources(group)) item(key = "sources") {
        if (preset.identity.family == BrushFamily.AIRBRUSH && group == BrushOptionGroup.SOURCES)
            Text(language.text("Airbrush image sources are not supported.", "喷枪暂不支持图片来源。"), fontSize = 13.sp)
        else BrushStudioSources(preset, group, language, onOpen = onOpenSource, onChange = edit::set)
    }
    items(BrushStudioLayout.rows(group, options), key = { it.id }) { option ->
        BrushStudioOptionRow(option, preset, language, pins.state(option.id), { pins.set(option.id, it) }, edit.change, edit.finish)
    }
}
