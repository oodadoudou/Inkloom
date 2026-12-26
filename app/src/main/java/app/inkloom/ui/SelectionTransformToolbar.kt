package app.inkloom.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.engine.v5.tools.SelectionTransformMode
import app.inkloom.engine.v5.tools.SelectionAlignment
import app.inkloom.engine.v5.tools.SelectionDistributionMode
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.SageContainer
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The Transform tool's property: the mode, Scale ratio (W %, H %) and
 * Rotation angle as fields that follow the handles and can be typed, flips and reset, and the rest
 * in one menu. The arrow keys nudge; Enter applies and Esc cancels.
 */
@Composable
internal fun SelectionTransformToolbar(
    state: SelectionTransformUiState,
    language: UiLanguage,
    onMode: (SelectionTransformMode) -> Unit,
    interpolation: app.inkloom.engine.v5.tools.SelectionInterpolation,
    onInterpolation: (app.inkloom.engine.v5.tools.SelectionInterpolation) -> Unit,
    onScale: (Float, Float, Float) -> Unit,
    onResetPivot: () -> Unit,
    onPivotEditing: (Boolean) -> Unit,
    onSkewBy: (Float, Float) -> Unit,
    onMeshDensity: (Int, Int) -> Unit,
    onClearPuppetPins: () -> Unit,
    onReference: (SelectionAlignmentReference) -> Unit,
    onAlign: (SelectionAlignment) -> Unit,
    onDistribute: (Boolean, SelectionDistributionMode) -> Unit,
    onFlip: (Boolean) -> Unit,
    onReset: () -> Unit,
    onSnap: (app.inkloom.settings.MoveSnapPreferences) -> Unit,
    onMagnetics: (Boolean) -> Unit,
    onKeepOriginal: (Boolean) -> Unit,
    onFrameOnly: (Boolean) -> Unit,
    onFinish: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    alignToTextPixels: Boolean = true,
    alignToVectorPaths: Boolean = true,
    onAlignBounds: (Boolean, Boolean) -> Unit = { _, _ -> },
) {
    fun t(en: String, zh: String) = language.text(en, zh)
    var skewOpen by remember { mutableStateOf(false) }
    var aspectLocked by remember { mutableStateOf(state.mode == SelectionTransformMode.UNIFORM) }
    val (widthPercent, heightPercent) = state.pose.scalePercent(state.original)
    fun percent(value: Float) = String.format(Locale.ROOT, if (value >= 100f) "%.0f" else "%.1f", value)
    fun typed(text: String) = text.replace(',', '.').trim().removeSuffix("%").removeSuffix("°").toFloatOrNull()?.takeIf(Float::isFinite)
    Surface(modifier.widthIn(max = 640.dp), shape = RoundedCornerShape(12.dp), color = app.inkloom.ui.theme.Paper, shadowElevation = 3.dp) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            TransformModeMenu(state.mode, ::t, onMode)
            Spacer(Modifier.width(4.dp))
            TransformField("W", percent(widthPercent), t("Width scale", "宽度比例")) { text ->
                typed(text)?.takeIf { it > 0f }?.let { w -> onScale(w, if (aspectLocked) w * heightPercent / widthPercent else heightPercent, state.pose.angle) }
            }
            TransformField("H", percent(heightPercent), t("Height scale", "高度比例")) { text ->
                typed(text)?.takeIf { it > 0f }?.let { h -> onScale(if (aspectLocked) h * widthPercent / heightPercent else widthPercent, h, state.pose.angle) }
            }
            TransformIcon(InkloomIcons.Link, t("Keep aspect ratio", "保持宽高比"), aspectLocked) { aspectLocked = !aspectLocked }
            TransformField("°", String.format(Locale.ROOT, "%.1f", state.pose.angle), t("Rotation angle", "旋转角度")) { text ->
                typed(text)?.let { angle -> onScale(widthPercent, heightPercent, angle) }
            }
            if (!state.mode.cornerHandles && !state.mode.meshHandles) TransformIcon(InkloomIcons.TurnFrame,
                t("Turn only the frame, not the picture (hold ~)", "只转框，不转内容（按住 ~）"), state.frameOnly) { onFrameOnly(!state.frameOnly) }
            TransformIcon(InkloomIcons.Flip, t("Flip horizontal", "水平翻转"), false) { onFlip(true) }
            TransformIcon(InkloomIcons.Flip, t("Flip vertical", "垂直翻转"), false, Modifier.graphicsLayer { rotationZ = 90f }) { onFlip(false) }
            TransformIcon(InkloomIcons.Reset, t("Reset transform", "重置变换"), false, onClick = onReset)
            TransformMoreMenu(state, ::t, interpolation, onInterpolation, onResetPivot, onPivotEditing, onMeshDensity, onClearPuppetPins,
                onReference, onAlign, onDistribute, onSnap, onMagnetics, onKeepOriginal, { skewOpen = true }, alignToTextPixels, alignToVectorPaths, onAlignBounds)
            IconButton(onClick = { onFinish(false) }) { Icon(InkloomIcons.Close, t("Cancel transform", "取消变换")) }
            IconButton(onClick = { onFinish(true) }) { Icon(InkloomIcons.Check, t("Apply transform", "应用变换")) }
        }
    }
    if (skewOpen) {
        var horizontal by remember { mutableStateOf("0") }
        var vertical by remember { mutableStateOf("0") }
        val dx = horizontal.toFloatOrNull(); val dy = vertical.toFloatOrNull()
        val valid = dx?.isFinite() == true && dy?.isFinite() == true &&
            dx in -65536f..65536f && dy in -65536f..65536f
        StudioDialog(onDismissRequest = { skewOpen = false }, title = { Text(t("Skew by pixels", "数值歪斜")) },
            text = { Column { StudioOutlinedTextField(horizontal, { horizontal = it },
                label = { Text(t("Horizontal (px)", "水平（像素）")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                StudioOutlinedTextField(vertical, { vertical = it },
                    label = { Text(t("Vertical (px)", "垂直（像素）")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) } },
            confirmButton = { TextButton(enabled = valid, onClick = { onSkewBy(dx!!, dy!!); skewOpen = false }) { Text(t("Apply", "应用")) } },
            dismissButton = { TextButton(onClick = { skewOpen = false }) { Text(t("Cancel", "取消")) } })
    }
}

internal fun transformModeLabel(mode: SelectionTransformMode, t: (String, String) -> String): String = when (mode) {
    SelectionTransformMode.FREEFORM -> t("Freeform", "自由变换")
    SelectionTransformMode.UNIFORM -> t("Uniform", "等比变换")
    SelectionTransformMode.SCALE -> t("Scale", "缩放")
    SelectionTransformMode.ROTATE -> t("Rotate", "旋转")
    SelectionTransformMode.DISTORT -> t("Free transform", "自由变形")
    SelectionTransformMode.EDGE_DISTORT -> t("Distort", "扭曲")
    SelectionTransformMode.SKEW -> t("Skew", "歪斜")
    SelectionTransformMode.PERSPECTIVE -> t("Perspective", "透视")
    SelectionTransformMode.WARP -> t("Warp", "网格变形")
    SelectionTransformMode.LATTICE -> t("Lattice", "晶格变形")
    SelectionTransformMode.PUPPET -> t("Puppet", "操控变形")
}

/** The current mode, picked from a menu of all of them. */
@Composable
private fun TransformModeMenu(mode: SelectionTransformMode, t: (String, String) -> String, onMode: (SelectionTransformMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.height(36.dp).semantics { contentDescription = t("Transform mode", "变换模式") }) {
            Text(transformModeLabel(mode, t), fontSize = 12.sp, color = Ink)
            Icon(InkloomIcons.ChevronDown, null, Modifier.size(14.dp), tint = MutedInk)
        }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp)) {
            SelectionTransformMode.entries.forEach { option ->
                StudioMenuItem(text = { Text(transformModeLabel(option, t)) },
                    trailingIcon = { if (option == mode) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) },
                    onClick = { onMode(option); open = false })
            }
        }
    }
}

/** A short name and a boxed value that follows the handles; typing hands the text to [onDone]. */
@Composable
internal fun TransformField(name: String, shown: String, description: String, onDone: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, fontSize = 11.sp, color = MutedInk, modifier = Modifier.padding(start = 6.dp, end = 3.dp))
        BoxedNumberField(shown, description, Modifier.width(52.dp), onDone = onDone)
    }
}

@Composable
internal fun TransformIcon(icon: ImageVector, label: String, on: Boolean, iconModifier: Modifier = Modifier, onClick: () -> Unit) {
    HoverTooltip(label) {
        IconButton(onClick = onClick, modifier = Modifier.size(36.dp).semantics { selected = on },
            colors = IconButtonDefaults.iconButtonColors(containerColor = if (on) SageContainer else Color.Transparent)) {
            Icon(icon, label, Modifier.size(20.dp).then(iconModifier), tint = Ink)
        }
    }
}

private enum class TransformMenuPage { MAIN, ALIGN, INTERPOLATION, GRID }

/** Everything else the Transform tool offers, in one menu. */
@Composable
private fun TransformMoreMenu(
    state: SelectionTransformUiState, t: (String, String) -> String,
    interpolation: app.inkloom.engine.v5.tools.SelectionInterpolation,
    onInterpolation: (app.inkloom.engine.v5.tools.SelectionInterpolation) -> Unit,
    onResetPivot: () -> Unit, onPivotEditing: (Boolean) -> Unit, onMeshDensity: (Int, Int) -> Unit, onClearPuppetPins: () -> Unit,
    onReference: (SelectionAlignmentReference) -> Unit, onAlign: (SelectionAlignment) -> Unit,
    onDistribute: (Boolean, SelectionDistributionMode) -> Unit, 
    onSnap: (app.inkloom.settings.MoveSnapPreferences) -> Unit, onMagnetics: (Boolean) -> Unit,
    onKeepOriginal: (Boolean) -> Unit, onSkew: () -> Unit,
    alignToTextPixels: Boolean, alignToVectorPaths: Boolean, onAlignBounds: (Boolean, Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(TransformMenuPage.MAIN) }
    val snap = LocalCanvasPreferences.current.moveSnap
    @Composable fun Check(label: String, checked: Boolean, onClick: () -> Unit) = StudioMenuItem(text = { Text(label) },
        trailingIcon = { if (checked) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) }, onClick = onClick)
    @Composable fun Forward(label: String, to: TransformMenuPage) = StudioMenuItem(text = { Text(label) },
        trailingIcon = { Icon(InkloomIcons.ChevronRight, null, Modifier.size(16.dp)) }, onClick = { page = to })
    @Composable fun Back(label: String) {
        StudioMenuItem(text = { Text(label) }, leadingIcon = { Icon(InkloomIcons.ChevronLeft, null, Modifier.size(16.dp)) },
            onClick = { page = TransformMenuPage.MAIN })
        HorizontalDivider()
    }
    Box {
        TransformIcon(InkloomIcons.More, t("Transform settings", "变换设置"), false) { page = TransformMenuPage.MAIN; open = true }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp)) {
            when (page) {
                TransformMenuPage.MAIN -> {
                    Check(t("Keep original", "保留原图"), state.keepOriginal) { onKeepOriginal(!state.keepOriginal) }
                    Check(t("Move reference point", "移动基准点"), state.pivotEditing) { onPivotEditing(!state.pivotEditing) }
                    StudioMenuItem(text = { Text(t("Reference point to center", "基准点回到中心")) }, onClick = { onResetPivot(); open = false })
                    HorizontalDivider()
                    Check(t("Snap to canvas center and edges", "吸附画布中线和边缘"), snap.canvas) { onSnap(snap.copy(canvas = !snap.canvas)) }
                    Check(t("Snap to other layers", "吸附其他图层"), snap.layers) { onSnap(snap.copy(layers = !snap.layers)) }
                    if (snap.on) Box(Modifier.width(260.dp).padding(horizontal = 12.dp)) {
                        PropertyBar(t("Snap distance", "吸附距离"), snap.distance, app.inkloom.settings.MoveSnapPreferences.DISTANCES,
                            { onSnap(snap.copy(distance = it)) }, {}, { "${it.roundToInt()} px" })
                    }
                    Check(t("Magnetics", "磁力方向"), state.magnetics) { onMagnetics(!state.magnetics) }
                    HorizontalDivider()
                    Forward(t("Align", "对齐"), TransformMenuPage.ALIGN)
                    Forward(t("Interpolation", "插值"), TransformMenuPage.INTERPOLATION)
                    if (state.mode.meshHandles)
                        Forward(t("Grid", "网格"), TransformMenuPage.GRID)
                    if (state.mode == SelectionTransformMode.PUPPET)
                        StudioMenuItem(text = { Text(t("Clear pins", "清除控制点")) }, onClick = { onClearPuppetPins(); open = false })
                    if (state.mode == SelectionTransformMode.SKEW)
                        StudioMenuItem(text = { Text(t("Skew by pixels…", "数值歪斜…")) }, onClick = { onSkew(); open = false })
                }
                TransformMenuPage.INTERPOLATION -> {
                    Back(t("Interpolation", "插值"))
                    app.inkloom.engine.v5.tools.SelectionInterpolation.entries.forEach { method ->
                        Check(when (method) {
                            app.inkloom.engine.v5.tools.SelectionInterpolation.NEAREST -> t("Nearest neighbor", "最近邻")
                            app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR -> t("Bilinear", "双线性")
                            app.inkloom.engine.v5.tools.SelectionInterpolation.BICUBIC -> t("Bicubic", "双三次")
                            app.inkloom.engine.v5.tools.SelectionInterpolation.LANCZOS2 -> "Lanczos 2"
                            app.inkloom.engine.v5.tools.SelectionInterpolation.LANCZOS3 -> "Lanczos 3"
                        }, method == interpolation) { onInterpolation(method); open = false }
                    }
                }
                TransformMenuPage.GRID -> {
                    Back(t("Grid", "网格"))
                    app.inkloom.settings.TransformPreferences.DIVISIONS.forEach { divisions ->
                        Check("$divisions × $divisions", state.pose.meshColumns == divisions + 1 && state.pose.meshRows == divisions + 1) {
                            onMeshDensity(divisions + 1, divisions + 1); open = false
                        }
                    }
                }
                TransformMenuPage.ALIGN -> {
                    Back(t("Align", "对齐"))
                    val automaticTarget = when (state.resolvedAlignmentReference) {
                        SelectionAlignmentReference.ACTIVE_LAYER -> t("active layer", "当前图层")
                        SelectionAlignmentReference.GUIDES -> t("guides", "辅助线")
                        else -> t("canvas", "画布")
                    }
                    StudioMenuItem(
                        text = { Text("${t("Auto", "自动")} · $automaticTarget") },
                        leadingIcon = { StudioRadioButton(state.alignmentReference == SelectionAlignmentReference.AUTO, null) },
                        onClick = { onReference(SelectionAlignmentReference.AUTO) },
                    )
                    StudioMenuItem(
                        text = { Text(t("Canvas reference", "参考画布")) },
                        leadingIcon = { StudioRadioButton(state.alignmentReference == SelectionAlignmentReference.CANVAS, null) },
                        onClick = { onReference(SelectionAlignmentReference.CANVAS) },
                    )
                    StudioMenuItem(
                        text = { Text(t("Active layer reference", "参考当前图层")) },
                        leadingIcon = { StudioRadioButton(state.alignmentReference == SelectionAlignmentReference.ACTIVE_LAYER, null) },
                        enabled = state.layerCount >= 2,
                        onClick = { onReference(SelectionAlignmentReference.ACTIVE_LAYER) },
                    )
                    StudioMenuItem(text = { Text(t("Selection reference", "参考选区")) },
                        leadingIcon = { StudioRadioButton(state.alignmentReference == SelectionAlignmentReference.SELECTION, null) },
                        onClick = { onReference(SelectionAlignmentReference.SELECTION) })
                    StudioMenuItem(text = { Text(t("Alignment guides reference", "参考辅助线")) },
                        leadingIcon = { StudioRadioButton(state.alignmentReference == SelectionAlignmentReference.GUIDES, null) },
                        onClick = { onReference(SelectionAlignmentReference.GUIDES) })
                    HorizontalDivider()
                    StudioMenuItem(text = { Text(t("Align to text pixels", "按文字像素对齐")) },
                        leadingIcon = { StudioCheckbox(alignToTextPixels, null) },
                        onClick = { onAlignBounds(!alignToTextPixels, alignToVectorPaths) })
                    StudioMenuItem(text = { Text(t("Align to vector paths", "按矢量路径对齐")) },
                        leadingIcon = { StudioCheckbox(alignToVectorPaths, null) },
                        onClick = { onAlignBounds(alignToTextPixels, !alignToVectorPaths) })
                    HorizontalDivider()
                    SelectionAlignment.entries.forEach { alignment ->
                        StudioMenuItem(text = { Text(when (alignment) {
                            SelectionAlignment.LEFT -> t("Align left", "左对齐")
                            SelectionAlignment.HORIZONTAL_CENTER -> t("Center horizontally", "水平居中")
                            SelectionAlignment.RIGHT -> t("Align right", "右对齐")
                            SelectionAlignment.TOP -> t("Align top", "顶部对齐")
                            SelectionAlignment.VERTICAL_CENTER -> t("Center vertically", "垂直居中")
                            SelectionAlignment.BOTTOM -> t("Align bottom", "底部对齐")
                        }) }, onClick = { onAlign(alignment); open = false })
                    }
                    HorizontalDivider()
                    StudioMenuItem(text = { Text(t("Distribute left edges", "左边缘均分")) }, enabled = state.layerCount >= 3,
                        onClick = { onDistribute(true, SelectionDistributionMode.START_EDGE); open = false })
                    StudioMenuItem(text = { Text(t("Distribute horizontal centers", "水平中心均分")) }, enabled = state.layerCount >= 3,
                        onClick = { onDistribute(true, SelectionDistributionMode.CENTER); open = false })
                    StudioMenuItem(text = { Text(t("Distribute right edges", "右边缘均分")) }, enabled = state.layerCount >= 3,
                        onClick = { onDistribute(true, SelectionDistributionMode.END_EDGE); open = false })
                    StudioMenuItem(text = { Text(t("Distribute top edges", "上边缘均分")) }, enabled = state.layerCount >= 3,
                        onClick = { onDistribute(false, SelectionDistributionMode.START_EDGE); open = false })
                    StudioMenuItem(text = { Text(t("Distribute vertical centers", "垂直中心均分")) }, enabled = state.layerCount >= 3,
                        onClick = { onDistribute(false, SelectionDistributionMode.CENTER); open = false })
                    StudioMenuItem(text = { Text(t("Distribute bottom edges", "下边缘均分")) }, enabled = state.layerCount >= 3,
                        onClick = { onDistribute(false, SelectionDistributionMode.END_EDGE); open = false })
                    StudioMenuItem(text = { Text(t("Equal horizontal gaps", "水平等间距")) }, enabled = state.layerCount >= 3,
                        onClick = { onDistribute(true, SelectionDistributionMode.EQUAL_GAP); open = false })
                    StudioMenuItem(text = { Text(t("Equal vertical gaps", "垂直等间距")) }, enabled = state.layerCount >= 3,
                        onClick = { onDistribute(false, SelectionDistributionMode.EQUAL_GAP); open = false })
                }
            }
        }
    }
}
