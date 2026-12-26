package app.inkloom.ui

import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import app.inkloom.engine.v5.tools.SelectionInterpolation
import app.inkloom.engine.v5.tools.SelectionOverlap
import app.inkloom.engine.v5.tools.SelectionTransformMode
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.TransformPreferences
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk

/** An open transform, for its Tool property: its mode and the commands the panel gives it. */
internal class TransformSettingsInput(
    val mode: SelectionTransformMode?,
    val onMode: (SelectionTransformMode) -> Unit,
    /** OK (true) or Cancel (false). */
    val onFinish: (Boolean) -> Unit,
    /** Flip horizontal (true) or vertical (false). */
    val onFlip: (Boolean) -> Unit,
    /** Rotate 90° clockwise (true) or counterclockwise (false). */
    val onRotate90: (Boolean) -> Unit,
    /** Off in the marquee's panel while no transform is open: OK and Cancel are greyed, a mode opens one. */
    val open: Boolean = true,
    /** The open mesh's divisions along a side (none while there is no mesh), and what sets them. */
    val meshDivisions: Int? = null,
    val onMeshDivisions: (Int) -> Unit = {},
    /** Turning turns the frame alone. */
    val frameOnly: Boolean = false,
    val onFrameOnly: (Boolean) -> Unit = {},
)

/** The modes the transform panel lists, in the reference app's order. */
internal val TransformPanelModes = listOf(
    SelectionTransformMode.FREEFORM, SelectionTransformMode.SCALE, SelectionTransformMode.DISTORT, SelectionTransformMode.ROTATE,
    SelectionTransformMode.PERSPECTIVE, SelectionTransformMode.LATTICE, SelectionTransformMode.WARP,
)

internal fun transformPanelModeLabel(mode: SelectionTransformMode, language: UiLanguage): String = when (mode) {
    SelectionTransformMode.FREEFORM -> language.text("Free transform", "自由变换")
    SelectionTransformMode.SCALE -> language.text("Scale", "缩放")
    SelectionTransformMode.DISTORT -> language.text("Distort", "扭曲")
    SelectionTransformMode.ROTATE -> language.text("Rotate", "旋转")
    else -> transformModeLabel(mode) { en, zh -> language.text(en, zh) }
}

/** A resampling method's short name. */
internal fun interpolationLabel(method: SelectionInterpolation, language: UiLanguage): String = when (method) {
    SelectionInterpolation.NEAREST -> language.text("Nearest neighbor", "最近邻")
    SelectionInterpolation.BILINEAR -> language.text("Bilinear", "双线性")
    SelectionInterpolation.BICUBIC -> language.text("Bicubic", "双三次")
    SelectionInterpolation.LANCZOS2 -> "Lanczos 2"
    SelectionInterpolation.LANCZOS3 -> "Lanczos 3"
}

/** A resampling method with what it gives, as the transform panel lists them. */
internal fun resamplingLabel(method: SelectionInterpolation, language: UiLanguage, whileDragging: Boolean = false): String {
    val quality = if (whileDragging) language.text("fast", "简易") else when (method) {
        SelectionInterpolation.NEAREST -> language.text("hard edges", "硬边缘")
        SelectionInterpolation.BILINEAR -> language.text("smoother", "较平滑")
        SelectionInterpolation.BICUBIC -> language.text("sharper", "较锐利")
        SelectionInterpolation.LANCZOS2 -> language.text("good", "良品质")
        SelectionInterpolation.LANCZOS3 -> language.text("best", "高品质")
    }
    return language.text("${interpolationLabel(method, language)} ($quality)", "${interpolationLabel(method, language)}（$quality）")
}

/** What dragging can be drawn with: the two quick methods. */
internal val DragResamplingMethods = listOf(SelectionInterpolation.NEAREST, SelectionInterpolation.BILINEAR)

/**
 * The transform's Tool property, shown in place of the tool's own while a transform is open:
 * the mode, OK and Cancel, line width, a mesh's divisions and overlap, flips and quarter turns, and how the pixels are resampled while a handle
 * is dragged, at rest, and for the result. Every row is always shown.
 */
internal fun transformSettings(input: ToolSettingsInput, transform: TransformSettingsInput): List<ToolSetting> {
    val language = input.language
    val s = input.settings
    val result = mutableListOf(
        radioSetting("transform.mode", language.text("Mode", "模式"), TransformPanelModes.map { transformPanelModeLabel(it, language) },
            TransformPanelModes.indexOf(transform.mode), pinnable = false) { transform.onMode(TransformPanelModes[it]) },
        commandSetting("transform.finish", listOf(
            language.text("OK", "确定") to { transform.onFinish(true) },
            language.text("Cancel", "中止") to { transform.onFinish(false) }), enabled = transform.open),
        commandSetting("transform.flip", listOf(
            language.text("Flip horizontal", "水平翻转") to { transform.onFlip(true) },
            language.text("Flip vertical", "垂直翻转") to { transform.onFlip(false) })),
        commandSetting("transform.rotate90", listOf(
            language.text("Rotate 90° left", "逆时针 90°") to { transform.onRotate90(false) },
            language.text("Rotate 90° right", "顺时针 90°") to { transform.onRotate90(true) })),
    )
    val preferences = CanvasPreferences.decode(s.canvasPreferences)
    val kept = preferences.transform
    fun keep(next: TransformPreferences) = input.change { copy(canvasPreferences = preferences.copy(transform = next).encode()) }
    val divisions = TransformPreferences.DIVISIONS.toList()
    val overlaps = SelectionOverlap.entries
    result.addAll(2, listOf(
        switchSetting("transform.frameOnly", language.text("Turn only the frame", "只转框，不转内容"), transform.frameOnly) { transform.onFrameOnly(it) },
        switchSetting("transform.keepLineWidth", language.text("Keep shapes' line width", "维持图形的线宽"), kept.keepLineWidth) { keep(kept.copy(keepLineWidth = it)) },
        ToolSetting("transform.mesh", language.text("Divisions", "分割数"), pinnable = false) { modifier ->
            PropertyChoice(language.text("Divisions", "分割数"), divisions.map { "$it × $it" }, divisions.indexOf(transform.meshDivisions ?: kept.divisions),
                { keep(kept.copy(divisions = divisions[it])); transform.onMeshDivisions(divisions[it]) }, modifier)
        },
        radioSetting("transform.overlap", language.text("Overlap", "重叠区域"), listOf(language.text("Cover", "覆盖"), language.text("Blend", "混合")),
            overlaps.indexOf(kept.overlap), pinnable = false) { keep(kept.copy(overlap = overlaps[it])) },
    ) + moveSnapSettings(input))
    // Pixel art always moves whole pixels.
    if (input.pixelSizes) return result
    val methods = SelectionInterpolation.entries
    fun choice(id: String, label: String, options: List<SelectionInterpolation>, selected: SelectionInterpolation, dragging: Boolean,
               onPick: (SelectionInterpolation) -> Unit) =
        ToolSetting(id, label, pinnable = false) { modifier ->
            PropertyChoice(label, options.map { resamplingLabel(it, language, dragging) }, options.indexOf(selected), { onPick(options[it]) }, modifier)
        }
    result += ToolSetting("transform.resampling", language.text("Resampling", "重新取样"), pinnable = false) { modifier ->
        Text(language.text("Resampling", "重新取样"), modifier, color = MutedInk, fontSize = 11.sp)
    }
    result += choice("transform.resampling.drag", language.text("While dragging", "拖动时"), DragResamplingMethods,
        s.transformDragResampling, dragging = true) { input.change { copy(transformDragResampling = it) } }
    result += choice("transform.resampling.preview", language.text("Preview", "预览"), methods,
        s.transformPreviewResampling, dragging = false) { input.change { copy(transformPreviewResampling = it) } }
    result += choice("transform.resampling.result", language.text("On OK", "确定时"), methods,
        s.selectionInterpolation, dragging = false) { input.change { copy(selectionInterpolation = it) } }
    return result
}
