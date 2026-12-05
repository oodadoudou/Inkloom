package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.RubyAlignment
import app.inkloom.document.RubyLook
import app.inkloom.document.TextFramePosition
import app.inkloom.document.TextJustify
import app.inkloom.document.TextLook
import app.inkloom.settings.TextAntiAlias
import app.inkloom.settings.TextApplyTo
import app.inkloom.settings.TextColorSource
import app.inkloom.settings.TextDragOperation
import app.inkloom.settings.TextToolMore
import app.inkloom.settings.TextToolSettings
import app.inkloom.settings.TextTransformMode
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/**
 * The rest of CSP's Text Sub Tool Detail: Font (outline, kerning, condense, OpenType, colour), Line
 * space/alignment (wrap, justify, position in frame, how to specify), Text (anti-aliasing, half-width
 * punctuation, edge colour), Ruby, Transform, Operation and Editing properties.
 */
internal fun textToolDetailRows(text: TextToolSettings, language: UiLanguage, change: (TextToolSettings) -> Unit): List<ToolSetting> {
    fun look(next: TextLook) = change(text.copy(look = next))
    fun more(next: TextToolMore) = change(text.copy(more = next))
    return fontRows(text, language, ::look, ::more) + lineRows(text, language, ::look, ::more) + textRows(text, language, ::look, ::more) +
        rubyRows(text.look.ruby, language) { look(text.look.copy(ruby = it)) } + transformRows(text, language, ::look, ::more) +
        operationRows(text.more, language, ::more)
}

private fun percentLabel(value: Float) = "${(value * 100f).roundToInt()}%"
private fun degreeLabel(value: Float) = "${value.roundToInt()}°"

private fun fontRows(text: TextToolSettings, language: UiLanguage, look: (TextLook) -> Unit, more: (TextToolMore) -> Unit): List<ToolSetting> {
    val l = text.look
    val m = text.more
    val sources = TextColorSource.entries
    return listOf(
        mixingFontSetting(m, text.font, language, more),
        choiceSetting("text.outline", language.text("Outline", "轮廓"),
            listOf(language.text("Off", "关"), language.text("Light", "细"), language.text("Bold", "粗")), l.outline) { look(l.copy(outline = it)) },
        choiceSetting("text.kerning", language.text("Kerning", "字偶间距"),
            listOf(language.text("Metrics", "度量"), language.text("Manual", "手动")), if (l.kerning) 0 else 1) { look(l.copy(kerning = it == 0)) },
        barSetting("text.tsume", language.text("Condense", "紧缩"), ToolSettingValue(m.tsume, 0f..1f, ::percentLabel,
            { more(m.copy(tsume = (it * 100f).roundToInt() / 100f)) })),
        switchSetting("text.ligatures", language.text("Ligatures", "连字"), l.ligatures) { look(l.copy(ligatures = it)) },
        switchSetting("text.contextual", language.text("Contextual alternates", "上下文替代"), l.contextualAlternates) { look(l.copy(contextualAlternates = it)) },
        ToolSetting("text.colorSource", language.text("Color", "颜色")) { modifier ->
            Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    PropertyChoice(language.text("Color", "颜色"), listOf(language.text("Main", "主色"), language.text("Sub", "辅色"), language.text("User", "自定义")),
                        sources.indexOf(m.colorSource), { more(m.copy(colorSource = sources[it])) })
                }
                if (m.colorSource == TextColorSource.USER) BrushColorPicker(m.userColor.toInt(), onColor = { more(m.copy(userColor = it.toLong() or 0xFF000000L and 0xFFFFFFFFL)) })
            }
        },
    )
}

private fun lineRows(text: TextToolSettings, language: UiLanguage, look: (TextLook) -> Unit, more: (TextToolMore) -> Unit): List<ToolSetting> {
    val l = text.look
    val m = text.more
    val justify = TextJustify.entries
    val positions = TextFramePosition.entries
    val rows = mutableListOf(switchSetting("text.wrap", language.text("Wrap text at frame", "在框内换行"), m.wrap) { more(m.copy(wrap = it)) })
    if (m.wrap) rows += choiceSetting("text.justify", language.text("Justify", "两端对齐"), listOf(language.text("Off", "关"),
        language.text("Last line left", "末行靠左"), language.text("Last line centre", "末行居中"), language.text("Last line right", "末行靠右"),
        language.text("All lines", "全部行")), justify.indexOf(l.justify)) { look(l.copy(justify = justify[it])) }
    rows += choiceSetting("text.framePosition", language.text("Position in frame", "框内位置"),
        if (text.vertical) listOf(language.text("Right", "右"), language.text("Centre", "居中"), language.text("Left", "左"))
        else listOf(language.text("Top", "上"), language.text("Centre", "居中"), language.text("Bottom", "下")),
        positions.indexOf(l.framePosition)) { look(l.copy(framePosition = positions[it])) }
    rows += choiceSetting("text.lineSpaceBy", language.text("How to specify", "指定方式"),
        listOf(language.text("Percentage", "百分比"), language.text("Length", "长度")), if (m.lineSpaceByLength) 1 else 0) {
        more(m.copy(lineSpaceByLength = it == 1))
    }
    if (m.lineSpaceByLength) rows += barSetting("text.lineSpaceLength", language.text("Line space", "行距"),
        ToolSettingValue(m.lineSpaceLength, TextToolMore.LINE_LENGTH_RANGE, ::pageUnitLabel, { more(m.copy(lineSpaceLength = it.roundToInt().toFloat())) }))
    return rows
}

private fun textRows(text: TextToolSettings, language: UiLanguage, look: (TextLook) -> Unit, more: (TextToolMore) -> Unit): List<ToolSetting> {
    val m = text.more
    val modes = TextAntiAlias.entries
    val rows = mutableListOf(
        choiceSetting("text.antiAlias", language.text("Anti-aliasing", "抗锯齿"),
            listOf(language.text("Canvas setting", "画布设置"), language.text("On", "开"), language.text("Off", "关")), modes.indexOf(m.antiAlias)) {
            more(m.copy(antiAlias = modes[it]))
        },
        switchSetting("text.halfMetrics", language.text("Use half-width punctuation marks", "使用半角标点"), text.look.halfMetrics) {
            look(text.look.copy(halfMetrics = it))
        },
    )
    if (text.edge > 0f) rows += ToolSetting("text.edgeColor", language.text("Edge color", "描边颜色")) { modifier ->
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            androidx.compose.material3.Text(language.text("Edge color", "描边颜色"), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
            BrushColorPicker(m.edgeColor.toInt(), onColor = { more(m.copy(edgeColor = it.toLong() or 0xFF000000L and 0xFFFFFFFFL)) })
        }
    }
    return rows
}

private fun rubyRows(ruby: RubyLook, language: UiLanguage, change: (RubyLook) -> Unit): List<ToolSetting> {
    val alignments = RubyAlignment.entries
    val shift = -RubyLook.SHIFT_LIMIT / 4f..RubyLook.SHIFT_LIMIT / 4f
    return listOf(
        barSetting("text.rubySize", language.text("Ruby size", "注音大小"), ToolSettingValue(ruby.scale, RubyLook.SCALE_RANGE, ::percentLabel,
            { change(ruby.copy(scale = (it * 100f).roundToInt() / 100f)) })),
        ToolSetting("text.rubyFont", language.text("Ruby font", "注音字体")) { modifier ->
            Box(modifier.fillMaxWidth()) { TextFontField(ruby.font, language) { change(ruby.copy(font = it)) } }
        },
        choiceSetting("text.rubyAlignment", language.text("Ruby alignment", "注音对齐"),
            listOf(language.text("Centre", "居中"), language.text("Start", "开头"), language.text("1-2-1", "1-2-1")), alignments.indexOf(ruby.alignment)) {
            change(ruby.copy(alignment = alignments[it]))
        },
        barSetting("text.rubyPosition", language.text("Ruby position", "注音位置"), ToolSettingValue(ruby.position, shift, ::pageUnitLabel,
            { change(ruby.copy(position = it.roundToInt().toFloat())) })),
        barSetting("text.rubyDistance", language.text("Ruby distance", "注音距离"), ToolSettingValue(ruby.distance, shift, ::pageUnitLabel,
            { change(ruby.copy(distance = it.roundToInt().toFloat())) })),
        barSetting("text.rubyWordSpace", language.text("Ruby word space", "注音字间距"), ToolSettingValue(ruby.wordSpace, RubyLook.WORD_SPACE_RANGE, ::percentLabel,
            { change(ruby.copy(wordSpace = (it * 100f).roundToInt() / 100f)) })),
    )
}

private fun transformRows(text: TextToolSettings, language: UiLanguage, look: (TextLook) -> Unit, more: (TextToolMore) -> Unit): List<ToolSetting> {
    val l = text.look
    val m = text.more
    val skew = -TextLook.SKEW_LIMIT..TextLook.SKEW_LIMIT
    val modes = TextTransformMode.entries
    val handle = listOf(switchSetting("text.showHandle", language.text("Show resize handle", "显示缩放手柄"), m.showHandle) { more(m.copy(showHandle = it)) }) +
        if (!m.showHandle) emptyList() else listOf(
            choiceSetting("text.transformMode", language.text("Mode", "模式"), listOf(language.text("Scale/Rotate", "缩放/旋转"), language.text("Scale", "缩放"),
                language.text("Rotate", "旋转"), language.text("Skew", "倾斜"), language.text("Scale/Rotate/Skew", "缩放/旋转/倾斜")),
                modes.indexOf(m.transformMode)) { more(m.copy(transformMode = modes[it])) },
            switchSetting("text.keepAspect", language.text("Keep aspect ratio", "保持长宽比"), m.keepAspect) { more(m.copy(keepAspect = it)) },
        )
    return handle + listOf(
        barSetting("text.rotation", language.text("Rotation angle", "旋转角度"), ToolSettingValue(m.rotation, -180f..180f, ::degreeLabel,
            { more(m.copy(rotation = it.roundToInt().toFloat())) })),
        barSetting("text.skewW", language.text("Skew (W)", "倾斜（宽）"), ToolSettingValue(m.skew, skew, ::degreeLabel,
            { more(m.copy(skew = it.roundToInt().toFloat())) })),
        barSetting("text.skewH", language.text("Skew (H)", "倾斜（高）"), ToolSettingValue(l.verticalSkewDegrees, skew, ::degreeLabel,
            { look(l.copy(verticalSkewDegrees = it.roundToInt().toFloat())) })),
        switchSetting("text.flipH", language.text("Flip horizontal", "左右翻转"), l.flipHorizontal) { look(l.copy(flipHorizontal = it)) },
        switchSetting("text.flipV", language.text("Flip vertical", "上下翻转"), l.flipVertical) { look(l.copy(flipVertical = it)) },
    )
}

private fun operationRows(m: TextToolMore, language: UiLanguage, more: (TextToolMore) -> Unit): List<ToolSetting> {
    val drags = TextDragOperation.entries
    val targets = TextApplyTo.entries
    return listOf(
        choiceSetting("text.drag", language.text("Drag", "拖动"),
            listOf(language.text("Create text box", "创建文本框"), language.text("Select text", "选择文本"), language.text("None", "无")),
            drags.indexOf(m.dragOperation)) { more(m.copy(dragOperation = drags[it])) },
        choiceSetting("text.selectionMode", language.text("Selection mode", "选择模式"),
            listOf(language.text("New selection", "新建选择"), language.text("Add to selection", "添加到选择"),
                language.text("Remove from selection", "从选择中删除"), language.text("Toggle selection", "切换选择")),
            m.selectionMode.ordinal) { more(m.copy(selectionMode = app.inkloom.settings.ObjectSelectionMode.entries[it])) },
        switchSetting("text.objectSnap", language.text("Snap", "吸附"), m.objectSnap) { more(m.copy(objectSnap = it)) },
        choiceSetting("text.applyTo", language.text("Apply to", "应用到"),
            listOf(language.text("New only", "仅新文本"), language.text("Selected text", "所选文本")), targets.indexOf(m.applyTo)) {
            more(m.copy(applyTo = targets[it]))
        },
    )
}
