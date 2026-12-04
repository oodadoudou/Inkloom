package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.inkloom.document.ComicBinding
import app.inkloom.document.ComicPresets
import app.inkloom.document.ComicSetup
import app.inkloom.document.ComicStart
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** The new-file dialog's compact comic section: on or off, finish size, resolution, binding and page numbers. */
@Composable
internal fun ComicCreateSection(value: ComicStart?, expression: app.inkloom.document.LayerExpressionMode?, onChange: (ComicStart?) -> Unit) {
    // CSP: 600 or 1200 dpi for a monochrome work, 350 or 600 for colour or gray.
    val dpis = app.inkloom.document.WorkSettings.comicDpis(expression)
    StudioCheckRow(tr("Comic", "漫画"), value != null, { on ->
        onChange(if (on) ComicStart(ComicPresets.all.first().setup, dpis.first().toFloat()) else null)
    })
    if (value == null) return
    androidx.compose.runtime.LaunchedEffect(dpis) { if (value.dpi.toInt() !in dpis) onChange(value.copy(dpi = dpis.first().toFloat())) }
    val preset = ComicPresets.matching(value.setup)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ComicPresets.all.forEach { option ->
            StudioFilterChip(preset?.key == option.key, {
                onChange(value.copy(setup = option.setup.copy(binding = value.setup.binding, firstPageLeft = value.setup.firstPageLeft,
                    numbers = value.setup.numbers)))
            }, label = { Text(option.label) })
        }
    }
    StudioSegmented(dpis.map { "$it dpi" }, dpis.indexOf(value.dpi.toInt()), { index ->
        onChange(value.copy(dpi = dpis[index].toFloat()))
    })
    StudioSegmented(listOf(tr("Left binding", "左侧装订"), tr("Right binding", "右侧装订")), value.setup.binding.ordinal, { index ->
        val binding = ComicBinding.entries[index]
        onChange(value.copy(setup = value.setup.copy(binding = binding, firstPageLeft = binding == ComicBinding.RIGHT)))
    })
    StudioCheckRow(tr("Page numbers", "页码"), value.setup.numbers.show, { show ->
        onChange(value.copy(setup = value.setup.copy(numbers = value.setup.numbers.copy(show = show))))
    })
}

/** CSP's export Output image choices for comic pages: crop marks, inner border and safety margin. */
/** CSP's Export range: Entire page, Crop to crop marks, Crop to bleed marks. */
@Composable
internal fun ExportRangeRow(range: app.inkloom.document.ExportRange, onChange: (app.inkloom.document.ExportRange) -> Unit) {
    StudioSegmented(listOf(tr("Entire page", "整页"), tr("Crop marks", "裁切标记"), tr("Bleed", "出血")), range.ordinal,
        { onChange(app.inkloom.document.ExportRange.entries[it]) }, label = tr("Export range", "导出范围"))
}

@Composable
internal fun ComicExportMarkRows(marks: app.inkloom.document.ComicMarks, onChange: (app.inkloom.document.ComicMarks) -> Unit) {
    StudioCheckRow(tr("Crop marks", "裁切标记"), marks.cropMarks, { onChange(marks.copy(cropMarks = it)) })
    StudioCheckRow(tr("Inner border", "基本边框"), marks.innerBorder, { onChange(marks.copy(innerBorder = it)) })
    StudioCheckRow(tr("Safety margin", "安全边距"), marks.safetyMargin, { onChange(marks.copy(safetyMargin = it)) })
}

/** The Guides menu's comic items: the guide toggle (once a setup exists) and Page setup. */
@Composable
internal fun ComicGuideMenuItems(setup: ComicSetup?, onToggleGuides: (ComicSetup) -> Unit, onPageSetup: () -> Unit) {
    if (setup != null) StudioMenuItem(
        text = { Text(tr("Comic guides", "漫画参考线")) },
        leadingIcon = { Icon(InkloomIcons.Frame, null) },
        trailingIcon = { if (setup.showGuides) Icon(InkloomIcons.Check, null) },
        onClick = { onToggleGuides(setup) },
    )
    StudioMenuItem(text = { Text(tr("Page setup…", "页面设置…")) }, leadingIcon = { Icon(InkloomIcons.Book, null) }, onClick = onPageSetup)
}

/**
 * Edits a file's comic page setup (CSP's comic settings): finish size, bleed, safe area, binding
 * and page numbers. Pages keep their size; the trim is centred on each page.
 */
@Composable
internal fun ComicPageSetupDialog(current: ComicSetup?, page: app.inkloom.document.InkPage, language: UiLanguage,
    onDismiss: () -> Unit, onApply: (ComicSetup?) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val initial = remember { current ?: ComicSetupDraft.forPage(page) }
    var draft by remember { mutableStateOf(ComicSetupDraft.of(initial)) }
    val setup = draft.toSetup(initial)
    val problem = setup?.problem()
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Page setup", "页面设置")) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val preset = setup?.let(ComicPresets::matching)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ComicPresets.all.forEach { option ->
                    StudioFilterChip(preset?.key == option.key, { draft = draft.withPreset(option.setup) }, label = { Text(option.label) })
                }
                StudioFilterChip(preset == null, {}, label = { Text(tr("Custom", "自定义")) })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MmField(tr("Width", "宽度"), draft.trimWidth, Modifier.weight(1f)) { draft = draft.copy(trimWidth = it) }
                MmField(tr("Height", "高度"), draft.trimHeight, Modifier.weight(1f)) { draft = draft.copy(trimHeight = it) }
            }
            MmField(tr("Bleed", "出血"), draft.bleed, Modifier.fillMaxWidth()) { draft = draft.copy(bleed = it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MmField(tr("Top margin", "上边距"), draft.top, Modifier.weight(1f)) { draft = draft.copy(top = it) }
                MmField(tr("Bottom margin", "下边距"), draft.bottom, Modifier.weight(1f)) { draft = draft.copy(bottom = it) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MmField(tr("Inner margin", "内边距"), draft.inner, Modifier.weight(1f)) { draft = draft.copy(inner = it) }
                MmField(tr("Outer margin", "外边距"), draft.outer, Modifier.weight(1f)) { draft = draft.copy(outer = it) }
            }
            Text(tr("Inner border", "基本边框"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MmField(tr("Width", "宽度"), draft.innerWidth, Modifier.weight(1f)) { draft = draft.copy(innerWidth = it) }
                MmField(tr("Height", "高度"), draft.innerHeight, Modifier.weight(1f)) { draft = draft.copy(innerHeight = it) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MmField("X", draft.innerX, Modifier.weight(1f)) { draft = draft.copy(innerX = it) }
                MmField("Y", draft.innerY, Modifier.weight(1f)) { draft = draft.copy(innerY = it) }
            }
            StudioSegmented(listOf(tr("Left", "左"), tr("Right", "右")), draft.binding.ordinal, { index ->
                val binding = ComicBinding.entries[index]
                draft = draft.copy(binding = binding, firstPageLeft = binding == ComicBinding.RIGHT)
            }, label = tr("Binding", "装订"))
            StudioSegmented(listOf(tr("Left", "左"), tr("Right", "右")), if (draft.firstPageLeft) 0 else 1, { draft = draft.copy(firstPageLeft = it == 0) },
                label = tr("First page", "首页"))
            StudioCheckRow(tr("Page numbers", "页码"), draft.numbers.show, { draft = draft.copy(numbers = draft.numbers.copy(show = it)) })
            if (draft.numbers.show) ComicNumberFields(draft, language) { draft = it }
            ComicStoryFields(draft.story, language) { draft = draft.copy(story = it) }
            ComicCoverFields(draft.cover, language) { draft = draft.copy(cover = it) }
            StudioCheckRow(tr("Guides", "参考线"), draft.showGuides, { draft = draft.copy(showGuides = it) })
            val message = if (setup == null) tr("Enter numbers in every field", "请在每一栏填写数字") else problem?.let { comicProblemText(it, language) }
            if (message != null) Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { TextButton(enabled = setup != null && problem == null, onClick = { onApply(setup) }) { Text(tr("Apply", "应用")) } },
        dismissButton = {
            if (current != null) TextButton(onClick = { onApply(null) }) { Text(tr("Remove", "移除")) }
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) }
        })
}

/** CSP's Story information: story name, number of stories, subtitle, author and the page number. */
@Composable
private fun ComicStoryFields(story: app.inkloom.document.StoryInformation, language: UiLanguage, onChange: (app.inkloom.document.StoryInformation) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    StudioCheckRow(tr("Story information", "作品信息"), story.show, { onChange(story.copy(show = it)) })
    if (!story.show) return
    @Composable fun field(label: String, value: String, change: (String) -> app.inkloom.document.StoryInformation) =
        StudioOutlinedTextField(value, { onChange(change(it.take(80))) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) })
    field(tr("Story name", "作品名"), story.storyName) { story.copy(storyName = it) }
    field(tr("Number of stories", "话数"), story.episode) { story.copy(episode = it) }
    field(tr("Subtitle", "副标题"), story.subtitle) { story.copy(subtitle = it) }
    field(tr("Author", "作者名"), story.author) { story.copy(author = it) }
    StudioCheckRow(tr("Page number", "页码"), story.pageNumber, { onChange(story.copy(pageNumber = it)) })
}

/** CSP's Cover page: the layout and the spine width. */
@Composable
private fun ComicCoverFields(cover: app.inkloom.document.ComicCover?, language: UiLanguage, onChange: (app.inkloom.document.ComicCover?) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    StudioCheckRow(tr("Cover page", "封面"), cover != null, { onChange(if (it) app.inkloom.document.ComicCover() else null) })
    if (cover == null) return
    StudioSegmented(listOf(tr("Spread", "跨页"), tr("Separate", "分开")), cover.layout.ordinal,
        { onChange(cover.copy(layout = app.inkloom.document.CoverLayout.entries[it])) }, label = tr("Cover page layout", "封面布局"))
    StudioCheckRow(tr("Specify spine width", "指定书脊宽度"), cover.specifySpine, { onChange(cover.copy(specifySpine = it)) })
    if (cover.specifySpine) MmField(tr("Spine width", "书脊宽度"), ComicSetupDraft.format(cover.spineWidth), Modifier.fillMaxWidth()) { typed ->
        typed.trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && it in 0f..app.inkloom.document.ComicCover.MAX_SPINE }
            ?.let { onChange(cover.copy(spineWidth = it)) }
    }
}

@Composable
private fun ComicNumberFields(draft: ComicSetupDraft, language: UiLanguage, onChange: (ComicSetupDraft) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val numbers = draft.numbers
    // CSP's folio Format: text before and after the number; Blind folio hides it low in the gutter.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioOutlinedTextField(numbers.prefix, { onChange(draft.copy(numbers = numbers.copy(prefix = it.take(12)))) }, Modifier.weight(1f),
            singleLine = true, label = { Text(tr("Before", "前")) })
        StudioOutlinedTextField(numbers.suffix, { onChange(draft.copy(numbers = numbers.copy(suffix = it.take(12)))) }, Modifier.weight(1f),
            singleLine = true, label = { Text(tr("After", "后")) })
    }
    StudioCheckRow(tr("Blind folio", "隐藏页码"), numbers.blind, { onChange(draft.copy(numbers = numbers.copy(blind = it))) })
    if (numbers.blind) return
    val fonts = listOf<String?>(null) + app.inkloom.document.TextFonts.systemFamilies.map { app.inkloom.document.TextFonts.SYSTEM + it }
    PropertyChoice(tr("Font", "字体"), fonts.map { it?.removePrefix(app.inkloom.document.TextFonts.SYSTEM) ?: tr("Default", "默认") },
        fonts.indexOf(numbers.fontFamily).coerceAtLeast(0), { onChange(draft.copy(numbers = numbers.copy(fontFamily = fonts[it]))) })
    StudioSegmented(listOf(tr("Top", "上"), tr("Bottom", "下")), numbers.edge.ordinal,
        { onChange(draft.copy(numbers = numbers.copy(edge = app.inkloom.document.PageNumberEdge.entries[it]))) }, label = tr("Position", "位置"))
    StudioSegmented(listOf(tr("Outer", "外侧"), tr("Center", "居中"), tr("Inner", "内侧")), numbers.side.ordinal,
        { onChange(draft.copy(numbers = numbers.copy(side = app.inkloom.document.PageNumberSide.entries[it]))) }, label = tr("Align", "对齐"))
    StudioSegmented(listOf(tr("Margin", "页边"), tr("Bleed", "出血")), numbers.place.ordinal,
        { onChange(draft.copy(numbers = numbers.copy(place = app.inkloom.document.PageNumberPlace.entries[it]))) }, label = tr("Area", "区域"))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioOutlinedTextField(draft.startAt, { onChange(draft.copy(startAt = it.filter(Char::isDigit).take(4))) }, Modifier.weight(1f),
            singleLine = true, label = { Text(tr("Start", "起始")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        StudioOutlinedTextField(draft.fontSize, { onChange(draft.copy(fontSize = it.take(5))) }, Modifier.weight(1f), singleLine = true,
            label = { Text(tr("Size", "字号")) }, suffix = { Text("pt") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
    }
}

@Composable
private fun MmField(label: String, value: String, modifier: Modifier, onValue: (String) -> Unit) {
    StudioOutlinedTextField(value, { onValue(it.take(7)) }, modifier, singleLine = true, label = { Text(label) }, suffix = { Text("mm") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

private fun comicProblemText(problem: app.inkloom.document.ComicSetupProblem, language: UiLanguage): String = when (problem) {
    app.inkloom.document.ComicSetupProblem.TRIM -> language.text("Size must be 20–1000 mm", "尺寸须为 20–1000 mm")
    app.inkloom.document.ComicSetupProblem.BLEED -> language.text("Bleed must be 0–20 mm", "出血须为 0–20 mm")
    app.inkloom.document.ComicSetupProblem.MARGINS -> language.text("Margins must leave a safe area", "边距须留出安全区")
    app.inkloom.document.ComicSetupProblem.INNER_BORDER -> language.text("The inner border must fit the page", "基本边框须在页面之内")
    app.inkloom.document.ComicSetupProblem.START -> language.text("Start must be 0–9999", "起始页码须为 0–9999")
    app.inkloom.document.ComicSetupProblem.FONT -> language.text("Size must be 4–72 pt", "字号须为 4–72 pt")
}
