package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.CorrectLineMode
import app.inkloom.document.FigureKind
import app.inkloom.document.FillSubTool
import app.inkloom.document.FrameToolMode
import app.inkloom.document.GradientKind
import app.inkloom.document.RulerToolMode
import app.inkloom.document.ShapeKind
import app.inkloom.document.ShapeOutput
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.shapeOutput
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.SageContainer

/** One entry of a tool's Tool Group: a stable [key], its picture and short name, and what picking it does. */
internal class ToolSubtool(val key: String, val icon: ImageVector, val label: String, val selected: Boolean,
                           /** The name for accessibility when the short label needs its tool ("Rectangle selection"). */
                           val description: String? = null, val onSelect: () -> Unit)

/** Test tag of a sub tool row, followed by its key. */
internal const val ToolSubtoolTagPrefix = "tool-subtool-"

/** What picking a sub tool does beyond changing the settings: the canvas follows the selection and ruler tools. */
internal class ToolSubtoolActions(
    val onSelectionShape: (SelectionShape) -> Unit,
    val onRulerMode: (RulerToolMode) -> Unit,
    val shapeKind: ShapeKind,
    val onShapeKind: (ShapeKind) -> Unit,
    val pictureFile: Boolean,
)

/** The selection tools in Photoshop's order. */
internal val SelectionSubtoolOrder = listOf(SelectionShape.FREEFORM, SelectionShape.POLYLINE, SelectionShape.RECTANGLE, SelectionShape.ELLIPSE,
    SelectionShape.BRUSH, SelectionShape.SHRINK, SelectionShape.SMART_BORDER, SelectionShape.MAGIC_WAND, SelectionShape.OBJECT)

/** [tool]'s sub tools for the settings now, or a single entry for a tool that has none of its own. */
internal fun toolSubtools(tool: EditorTool, settings: AppSettings, onSettings: (AppSettings) -> Unit, actions: ToolSubtoolActions): List<ToolSubtool> {
    val language = settings.language
    fun change(update: AppSettings.() -> AppSettings) = onSettings(settings.update())
    return when (tool) {
        EditorTool.SELECT -> {
            // Erase selection: the selection pen taking away from the selection.
            val erasing = settings.selectionShape == SelectionShape.BRUSH && settings.selectionMode == app.inkloom.settings.SelectionMode.SUBTRACT
            val prefs = app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences)
            // Magnetic lasso: the lasso with its own Lasso settings, the magnet on. The mixed lasso takes corners between freehand strokes.
            fun lasso(magnetic: Boolean = false, mixed: Boolean = false) {
                actions.onSelectionShape(SelectionShape.FREEFORM)
                // The shape is set again: the canvas callback above saves its own copy of the settings.
                if (prefs.magneticLasso != magnetic || settings.lassoMultipleInput != mixed) change { copy(selectionShape = SelectionShape.FREEFORM,
                    lassoMultipleInput = mixed, canvasPreferences = prefs.copy(magneticLasso = magnetic).encode()) }
            }
            val lassoing = settings.selectionShape == SelectionShape.FREEFORM
            SelectionSubtoolOrder.flatMap { shape ->
                val entry = ToolSubtool(shape.name, selectionShapeIcon(shape), selectionShapeLabel(shape, language),
                    settings.selectionShape == shape && !(shape == SelectionShape.BRUSH && erasing) && !(lassoing && (prefs.magneticLasso || settings.lassoMultipleInput)),
                    selectionShapeDescription(shape, language)) {
                    if (shape == SelectionShape.FREEFORM) lasso() else actions.onSelectionShape(shape)
                    if (shape == SelectionShape.BRUSH && erasing) change { copy(selectionShape = shape, selectionMode = app.inkloom.settings.SelectionMode.ADD) }
                }
                if (shape == SelectionShape.FREEFORM) return@flatMap listOf(entry,
                    ToolSubtool("MAGNETIC_LASSO", InkloomIcons.Magnet, language.text("Magnetic lasso", "磁性套索"),
                        lassoing && prefs.magneticLasso) { lasso(magnetic = true) },
                    ToolSubtool("MIXED_LASSO", InkloomIcons.MixedLasso, language.text("Polygon + freehand", "多边形＋手绘"),
                        lassoing && settings.lassoMultipleInput && !prefs.magneticLasso) { lasso(mixed = true) })
                // Auto select: three sub tools that differ in the layers they refer to.
                if (shape == SelectionShape.MAGIC_WAND) return@flatMap AutoSelectSubtool.entries.map { sub ->
                    ToolSubtool(sub.key, sub.icon, sub.label(language), settings.selectionShape == shape && AutoSelectSubtool.of(settings.autoSelectReferenceTarget) == sub) {
                        actions.onSelectionShape(shape)
                        change { copy(selectionShape = shape, autoSelectReferenceTarget = sub.target) }
                    }
                }
                if (shape != SelectionShape.BRUSH) listOf(entry) else listOf(entry,
                    ToolSubtool("ERASE_SELECTION", InkloomIcons.Eraser, language.text("Erase selection", "擦除选区"), erasing) {
                        actions.onSelectionShape(SelectionShape.BRUSH)
                        change { copy(selectionShape = SelectionShape.BRUSH, selectionMode = app.inkloom.settings.SelectionMode.SUBTRACT) }
                    })
            }
        }
        EditorTool.FILL -> FillSubTool.entries.map { sub ->
            ToolSubtool(sub.name, fillSubtoolIcon(sub), fillSubtoolLabel(sub, language), settings.fillSubTool == sub) { change { copy(fillSubTool = sub) } }
        }
        EditorTool.GRADIENT -> GradientKind.entries.map { kind ->
            ToolSubtool(kind.name, gradientKindIcon(kind), gradientKindLabel(kind, language), settings.gradientKind == kind && !settings.gradientContourPaint) {
                change { copy(gradientKind = kind, gradientContourPaint = false) }
            }
        } + app.inkloom.engine.v5.fill.ContourShade.entries.map { shade ->
            val prefs = app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences)
            val id = if (shade == app.inkloom.engine.v5.fill.ContourShade.CONTOUR) "CONTOUR_LINE_PAINT" else "CONTOUR_${shade.name}"
            ToolSubtool(id, InkloomIcons.ContourLines, contourShadeLabel(shade, language), settings.gradientContourPaint && prefs.contour.shade == shade) {
                change {
                    val current = app.inkloom.settings.CanvasPreferences.decode(canvasPreferences)
                    copy(gradientContourPaint = true, canvasPreferences = current.withContourSubTool(shade).encode())
                }
            }
        }
        EditorTool.CORRECT_LINE -> CorrectLineMode.entries.map { mode ->
            ToolSubtool(mode.name, correctLineIcon(mode), correctLineModeLabel(mode, language), settings.correctLineMode == mode) { change { copy(correctLineMode = mode) } }
        }
        EditorTool.RULER -> RulerToolMode.entries.map { mode ->
            ToolSubtool(mode.name, rulerModeIcon(mode), rulerToolModeLabel(mode, language), settings.rulerToolMode == mode) { actions.onRulerMode(mode) }
        }
        // Comic tool: the frame border sub tools, then the Balloon group.
        EditorTool.FRAME -> FrameToolMode.entries.map { mode ->
            ToolSubtool(mode.name, frameModeIcon(mode), frameToolModeLabel(mode, language),
                settings.frameToolMode == mode && settings.balloonTool.tool == null && effectLineTool(settings) == null) {
                change { withEffectLineTool(null).copy(frameToolMode = mode, balloonTool = balloonTool.copy(tool = null)) }
            }
        } + app.inkloom.settings.BalloonTool.entries.map { balloon ->
            ToolSubtool("BALLOON_${balloon.name}", balloonToolIcon(balloon), balloonToolLabel(balloon, language), settings.balloonTool.tool == balloon && effectLineTool(settings) == null) {
                change { withEffectLineTool(null).copy(balloonTool = balloonTool.copy(tool = balloon)) }
            }
        } + effectLineSubtools(settings, onSettings)
        // Text tool: Text, and Circular text (Circular arrangement on, centred alignment).
        EditorTool.TEXT -> listOf(
            ToolSubtool("TEXT", InkloomIcons.Text, language.text("Text", "文字"), settings.textTool.circle == null) {
                change { copy(textTool = textTool.copy(circle = null)) }
            },
            ToolSubtool("CIRCULAR_TEXT", InkloomIcons.Circle, language.text("Circular text", "圆形文字"), settings.textTool.circle != null) {
                change { copy(textTool = textTool.copy(circle = textTool.circle ?: app.inkloom.document.TextCircle(), alignment = app.inkloom.document.InkTextAlignment.CENTER)) }
            },
        )
        EditorTool.EYEDROPPER -> listOf(ReferenceTarget.ALL_VISIBLE, ReferenceTarget.ACTIVE_LAYER, ReferenceTarget.REFERENCE_LAYERS).map { target ->
            ToolSubtool(target.name, eyedropperIcon(target), eyedropperLabel(target, language), settings.eyedropperReferenceTarget == target) {
                change { copy(eyedropperReferenceTarget = target) }
            }
        }
        EditorTool.SHAPE -> if (settings.shapeOutput(actions.pictureFile) == ShapeOutput.OBJECT) ShapeKind.entries.map { kind ->
            ToolSubtool(kind.name, shapeKindIcon(kind), shapeKindLabel(kind, language), actions.shapeKind == kind) { actions.onShapeKind(kind) }
        } else FigureKind.entries.map { kind ->
            ToolSubtool(kind.name, figureIcon(kind), language.figureName(kind), settings.figureKind == kind) { change { copy(figureKind = kind) } }
        }
        else -> listOf(ToolSubtool(tool.name, InkloomIcons.forTool(tool), toolLabel(tool, language), true) {})
    }
}

/** The current sub tool's name, as the context bar's tool chip shows it. */
internal fun currentSubtoolLabel(tool: EditorTool, settings: AppSettings, actions: ToolSubtoolActions): String =
    toolSubtools(tool, settings, {}, actions).firstOrNull(ToolSubtool::selected)?.label ?: toolLabel(tool, settings.language)

/** The current sub tool's picture, for the tool chip. */
internal fun currentSubtoolIcon(tool: EditorTool, settings: AppSettings, actions: ToolSubtoolActions): ImageVector =
    toolSubtools(tool, settings, {}, actions).firstOrNull(ToolSubtool::selected)?.icon ?: InkloomIcons.forTool(tool)

/** Test tag of a sub tool button in Tool Settings, followed by its key. */
internal const val ToolSubtoolIconTagPrefix = "tool-subtool-icon-"

/**
 * The current tool's sub tools as a grid of pictures at the top of its settings: one tap switches,
 * the name shows on hover or a long press.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ToolSubtoolGrid(subtools: List<ToolSubtool>, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    FlowRow(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        subtools.forEach { subtool ->
            HoverTooltip(subtool.label) {
                Box(Modifier.size(width = 34.dp, height = 30.dp).clip(shape).background(if (subtool.selected) SageContainer else Color.Transparent)
                    .selectable(subtool.selected, role = Role.RadioButton, onClick = subtool.onSelect)
                    .testTag(ToolSubtoolIconTagPrefix + subtool.key), contentAlignment = Alignment.Center) {
                    Icon(subtool.icon, subtool.description ?: subtool.label, Modifier.size(19.dp), tint = if (subtool.selected) Ink else MutedInk)
                }
            }
        }
    }
}

/** A sub tool: its picture and name, the current one filled. */
@Composable
internal fun ToolSubtoolRow(subtool: ToolSubtool, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Row(modifier.fillMaxWidth().height(36.dp).clip(shape).background(if (subtool.selected) SageContainer else Color.Transparent)
        .clickable(role = Role.RadioButton, onClick = subtool.onSelect)
        .semantics(mergeDescendants = true) { selected = subtool.selected; subtool.description?.let { contentDescription = it } }
        .testTag(ToolSubtoolTagPrefix + subtool.key).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(subtool.icon, null, Modifier.size(18.dp), tint = if (subtool.selected) Ink else MutedInk)
        Spacer(Modifier.width(10.dp))
        Text(subtool.label, Modifier.weight(1f), color = if (subtool.selected) Ink else MutedInk, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal fun selectionShapeLabel(shape: SelectionShape, language: UiLanguage): String = when (shape) {
    SelectionShape.FREEFORM -> language.text("Lasso", "套索")
    SelectionShape.RECTANGLE -> language.text("Rectangle", "矩形")
    SelectionShape.ELLIPSE -> language.text("Ellipse", "椭圆")
    SelectionShape.BRUSH -> language.text("Selection pen", "选区笔")
    SelectionShape.SMART_BORDER -> language.text("Smart border", "智能边框")
    SelectionShape.MAGIC_WAND -> language.text("Magic wand", "魔棒")
    SelectionShape.POLYLINE -> language.text("Polyline", "折线")
    SelectionShape.SHRINK -> language.text("Shrink selection", "收缩选区")
    SelectionShape.OBJECT -> language.text("Object", "对象")
}

/** A selection sub tool named with its tool, as the old selection bar named it. */
internal fun selectionShapeDescription(shape: SelectionShape, language: UiLanguage): String = when (shape) {
    SelectionShape.MAGIC_WAND -> language.text("Magic wand selection", "魔棒选区")
    SelectionShape.FREEFORM -> language.text("Lasso selection", "套索选区")
    SelectionShape.RECTANGLE -> language.text("Rectangle selection", "矩形选区")
    SelectionShape.ELLIPSE -> language.text("Ellipse selection", "椭圆选区")
    SelectionShape.BRUSH -> language.text("Selection pen", "选区笔")
    SelectionShape.SMART_BORDER -> language.text("Smart border selection", "智能边界选区")
    SelectionShape.POLYLINE -> language.text("Polyline selection", "折线选区")
    SelectionShape.SHRINK -> language.text("Shrink selection", "收缩选区")
    SelectionShape.OBJECT -> language.text("Object tool", "对象工具")
}

internal fun selectionShapeIcon(shape: SelectionShape): ImageVector = when (shape) {
    SelectionShape.MAGIC_WAND -> InkloomIcons.MagicWand
    SelectionShape.FREEFORM -> InkloomIcons.Gesture
    SelectionShape.RECTANGLE -> InkloomIcons.Square
    SelectionShape.ELLIPSE -> InkloomIcons.Circle
    SelectionShape.BRUSH -> InkloomIcons.Brush
    SelectionShape.SMART_BORDER -> InkloomIcons.SelectArea
    SelectionShape.POLYLINE -> InkloomIcons.PolylineSelect
    SelectionShape.SHRINK -> InkloomIcons.ShrinkSelect
    SelectionShape.OBJECT -> InkloomIcons.ObjectPick
}

internal fun fillSubtoolLabel(subtool: FillSubTool, language: UiLanguage): String = when (subtool) {
    FillSubTool.BUCKET -> language.text("Refer and fill", "参照并填充")
    FillSubTool.ENCLOSE_AND_FILL -> language.text("Enclose and fill", "包围并填充")
    FillSubTool.ENCLOSE_AND_ERASE -> language.text("Enclose and erase", "包围并擦除")
    FillSubTool.LASSO_FILL -> language.text("Lasso fill", "套索填充")
    FillSubTool.LASSO_ERASE -> language.text("Lasso erase", "套索擦除")
    FillSubTool.LASSO_EDGE -> language.text("Lasso with edge", "套索描边")
    FillSubTool.LEFTOVER_PEN -> language.text("Paint unfilled area", "漏涂笔")
}

private fun fillSubtoolIcon(subtool: FillSubTool): ImageVector = when (subtool) {
    FillSubTool.BUCKET -> InkloomIcons.Fill
    FillSubTool.ENCLOSE_AND_FILL -> InkloomIcons.SelectArea
    FillSubTool.ENCLOSE_AND_ERASE -> InkloomIcons.Deselect
    FillSubTool.LASSO_FILL -> InkloomIcons.Lasso
    FillSubTool.LASSO_ERASE -> InkloomIcons.Eraser
    FillSubTool.LASSO_EDGE -> InkloomIcons.Gesture
    FillSubTool.LEFTOVER_PEN -> InkloomIcons.Pen
}

internal fun gradientKindLabel(kind: GradientKind, language: UiLanguage): String = when (kind) {
    GradientKind.LINEAR -> language.text("Linear", "线性")
    GradientKind.RADIAL -> language.text("Radial", "圆形")
    GradientKind.ELLIPSE -> language.text("Ellipse", "椭圆")
    GradientKind.ANGULAR -> language.text("Angular", "角度")
    GradientKind.REFLECTED -> language.text("Reflected", "对称")
    GradientKind.DIAMOND -> language.text("Diamond", "菱形")
}

private fun gradientKindIcon(kind: GradientKind): ImageVector = when (kind) {
    GradientKind.LINEAR -> InkloomIcons.Gradient
    GradientKind.RADIAL -> InkloomIcons.Circle
    GradientKind.ELLIPSE -> InkloomIcons.Target
    GradientKind.ANGULAR -> InkloomIcons.Rotate
    GradientKind.REFLECTED -> InkloomIcons.Flip
    GradientKind.DIAMOND -> InkloomIcons.Square
}

internal fun correctLineModeLabel(mode: CorrectLineMode, language: UiLanguage): String = when (mode) {
    CorrectLineMode.SMOOTH -> language.text("Smooth", "平滑")
    CorrectLineMode.SIMPLIFY -> language.text("Simplify", "简化")
    CorrectLineMode.ADJUST_WIDTH -> language.text("Width", "线宽")
    CorrectLineMode.REDRAW_WIDTH -> language.text("Redraw width", "重绘线宽")
    CorrectLineMode.CONNECT -> language.text("Connect", "连接")
    CorrectLineMode.CONTROL_POINTS -> language.text("Control points", "控制点")
    CorrectLineMode.PRESSURE -> language.text("Pressure", "笔压")
    CorrectLineMode.CHANGE_WIDTH -> language.text("Change line width", "线宽变更")
    CorrectLineMode.CHANGE_COLOR -> language.text("Change line colour", "线色变更")
    CorrectLineMode.REDRAW_LINE -> language.text("Redraw line", "重绘线条")
    CorrectLineMode.PINCH -> language.text("Pinch vector line", "收束矢量线")
    CorrectLineMode.REMOVE_DUST -> language.text("Remove dust", "消除尘埃")
    CorrectLineMode.SELECT_DUST -> language.text("Select dust", "选择尘埃")
}

private fun correctLineIcon(mode: CorrectLineMode): ImageVector = when (mode) {
    CorrectLineMode.SMOOTH -> InkloomIcons.CorrectLine
    CorrectLineMode.SIMPLIFY -> InkloomIcons.Timeline
    CorrectLineMode.ADJUST_WIDTH -> InkloomIcons.Expand
    CorrectLineMode.REDRAW_WIDTH -> InkloomIcons.Nib
    CorrectLineMode.CONNECT -> InkloomIcons.Link
    CorrectLineMode.CONTROL_POINTS -> InkloomIcons.Dot
    CorrectLineMode.PRESSURE -> InkloomIcons.Nib
    CorrectLineMode.CHANGE_WIDTH -> InkloomIcons.Expand
    CorrectLineMode.CHANGE_COLOR -> InkloomIcons.Colors
    CorrectLineMode.REDRAW_LINE -> InkloomIcons.Pen
    CorrectLineMode.PINCH -> InkloomIcons.Gesture
    CorrectLineMode.REMOVE_DUST -> InkloomIcons.Eraser
    CorrectLineMode.SELECT_DUST -> InkloomIcons.SelectArea
}

internal fun rulerToolModeLabel(mode: RulerToolMode, language: UiLanguage): String = when (mode) {
    RulerToolMode.EDIT -> language.text("Edit rulers", "编辑尺规")
    RulerToolMode.STRAIGHT -> language.text("Linear ruler", "直线尺规")
    RulerToolMode.CURVE -> language.text("Curve ruler", "曲线尺规")
    RulerToolMode.POLYLINE -> language.text("Polyline ruler", "折线尺规")
    RulerToolMode.RECTANGLE -> language.text("Rectangle ruler", "矩形尺规")
    RulerToolMode.ELLIPSE -> language.text("Ellipse ruler", "椭圆尺规")
    RulerToolMode.POLYGON -> language.text("Polygon ruler", "多边形尺规")
    RulerToolMode.PEN -> language.text("Ruler pen", "尺规笔")
    RulerToolMode.SPECIAL -> language.text("Special ruler", "特殊尺规")
    RulerToolMode.GUIDE -> language.text("Guide", "参考线")
    RulerToolMode.PERSPECTIVE -> language.text("Perspective ruler", "透视尺规")
    RulerToolMode.SYMMETRY -> language.text("Symmetrical ruler", "对称尺规")
}

private fun rulerModeIcon(mode: RulerToolMode): ImageVector = when (mode) {
    RulerToolMode.EDIT -> InkloomIcons.Move
    RulerToolMode.STRAIGHT -> InkloomIcons.Ruler
    RulerToolMode.CURVE -> InkloomIcons.CurveRuler
    RulerToolMode.POLYLINE -> InkloomIcons.PolylineSelect
    RulerToolMode.RECTANGLE -> InkloomIcons.Square
    RulerToolMode.ELLIPSE -> InkloomIcons.Circle
    RulerToolMode.POLYGON -> InkloomIcons.Triangle
    RulerToolMode.PEN -> InkloomIcons.Pen
    RulerToolMode.SPECIAL -> InkloomIcons.SpecialRuler
    RulerToolMode.GUIDE -> InkloomIcons.GridLines
    RulerToolMode.PERSPECTIVE -> InkloomIcons.Cube
    RulerToolMode.SYMMETRY -> InkloomIcons.SymmetryRuler
}

internal fun balloonToolLabel(tool: app.inkloom.settings.BalloonTool, language: UiLanguage): String = when (tool) {
    app.inkloom.settings.BalloonTool.ROUNDED -> language.text("Rounded balloon", "圆角对白框")
    app.inkloom.settings.BalloonTool.ROUGH_ROUNDED -> language.text("Rough rounded balloon", "粗糙圆角对白框")
    app.inkloom.settings.BalloonTool.ELLIPSE -> language.text("Ellipse balloon", "椭圆对白框")
    app.inkloom.settings.BalloonTool.CURVE -> language.text("Curve balloon", "曲线对白框")
    app.inkloom.settings.BalloonTool.RECTANGLE -> language.text("Rectangle balloon", "矩形对白框")
    app.inkloom.settings.BalloonTool.PEN -> language.text("Balloon pen", "对白框笔")
    app.inkloom.settings.BalloonTool.TAIL -> language.text("Balloon tail", "对白框尾巴")
    app.inkloom.settings.BalloonTool.ROUND_TAIL -> language.text("Balloon round tail", "对白框圆形尾巴")
}

private fun balloonToolIcon(tool: app.inkloom.settings.BalloonTool): ImageVector = when (tool) {
    app.inkloom.settings.BalloonTool.ROUNDED, app.inkloom.settings.BalloonTool.ROUGH_ROUNDED -> InkloomIcons.BalloonRounded
    app.inkloom.settings.BalloonTool.ELLIPSE -> InkloomIcons.BalloonEllipse
    app.inkloom.settings.BalloonTool.CURVE -> InkloomIcons.BalloonCloud
    app.inkloom.settings.BalloonTool.RECTANGLE -> InkloomIcons.BalloonRectangle
    app.inkloom.settings.BalloonTool.PEN -> InkloomIcons.Pen
    app.inkloom.settings.BalloonTool.TAIL -> InkloomIcons.BalloonTail
    app.inkloom.settings.BalloonTool.ROUND_TAIL -> InkloomIcons.BalloonRoundTail
}

internal fun frameToolModeLabel(mode: FrameToolMode, language: UiLanguage): String = when (mode) {
    FrameToolMode.DIVIDE -> language.text("Divide frame border", "分割分格")
    FrameToolMode.CUT -> language.text("Divide frame folder", "分割分格文件夹")
    FrameToolMode.RECTANGLE -> language.text("Rectangle frame", "矩形分格")
    FrameToolMode.ROUGH_RECTANGLE -> language.text("Rough rectangle", "粗糙矩形")
    FrameToolMode.POLYLINE -> language.text("Polyline frame", "折线分格")
    FrameToolMode.ELLIPSE -> language.text("Ellipse frame", "椭圆分格")
    FrameToolMode.PEN -> language.text("Frame border pen", "分格笔")
    FrameToolMode.EDIT -> language.text("Edit frames", "编辑分格")
    FrameToolMode.SELECT -> language.text("Select frames", "选择分格")
}

private fun frameModeIcon(mode: FrameToolMode): ImageVector = when (mode) {
    FrameToolMode.DIVIDE -> InkloomIcons.Frame
    FrameToolMode.CUT -> InkloomIcons.Cut
    FrameToolMode.RECTANGLE -> InkloomIcons.Square
    FrameToolMode.ROUGH_RECTANGLE -> InkloomIcons.Square
    FrameToolMode.POLYLINE -> InkloomIcons.PolylineSelect
    FrameToolMode.ELLIPSE -> InkloomIcons.Circle
    FrameToolMode.PEN -> InkloomIcons.Pen
    FrameToolMode.EDIT -> InkloomIcons.Move
    FrameToolMode.SELECT -> InkloomIcons.ObjectPick
}

private fun eyedropperLabel(target: ReferenceTarget, language: UiLanguage): String = when (target) {
    ReferenceTarget.ALL_VISIBLE -> language.text("Display color", "显示颜色")
    ReferenceTarget.ACTIVE_LAYER -> language.text("From layer", "当前图层颜色")
    ReferenceTarget.REFERENCE_LAYERS -> language.text("Reference layers", "参考图层")
    ReferenceTarget.SELECTED_LAYERS, ReferenceTarget.FOLDER_LAYERS -> referenceTargetLabel(target, language)
}

private fun eyedropperIcon(target: ReferenceTarget): ImageVector = when (target) {
    ReferenceTarget.ALL_VISIBLE -> InkloomIcons.Eyedropper
    ReferenceTarget.ACTIVE_LAYER -> InkloomIcons.Layers
    ReferenceTarget.REFERENCE_LAYERS -> InkloomIcons.Bulb
    ReferenceTarget.SELECTED_LAYERS, ReferenceTarget.FOLDER_LAYERS -> InkloomIcons.Layers
}

private fun shapeKindLabel(kind: ShapeKind, language: UiLanguage): String = when (kind) {
    ShapeKind.ELLIPSE -> language.text("Ellipse", "椭圆")
    ShapeKind.RECTANGLE -> language.text("Rectangle", "矩形")
    ShapeKind.TRIANGLE -> language.text("Triangle", "三角形")
    ShapeKind.DIAMOND -> language.text("Diamond", "菱形")
    ShapeKind.LINE -> language.text("Line", "直线")
    ShapeKind.ARROW -> language.text("Arrow", "箭头")
    ShapeKind.FREEFORM -> language.text("Freeform", "自由形状")
}

private fun shapeKindIcon(kind: ShapeKind): ImageVector = when (kind) {
    ShapeKind.ELLIPSE -> InkloomIcons.Circle
    ShapeKind.RECTANGLE -> InkloomIcons.Square
    ShapeKind.TRIANGLE -> InkloomIcons.Triangle
    ShapeKind.DIAMOND -> InkloomIcons.Shape
    ShapeKind.LINE -> InkloomIcons.Minus
    ShapeKind.ARROW -> InkloomIcons.ArrowUp
    ShapeKind.FREEFORM -> InkloomIcons.Gesture
}

private fun figureIcon(kind: FigureKind): ImageVector = when (kind) {
    FigureKind.LINE -> InkloomIcons.Minus
    FigureKind.CURVE -> InkloomIcons.CurveRuler
    FigureKind.POLYLINE -> InkloomIcons.PolylineSelect
    FigureKind.RECTANGLE -> InkloomIcons.Square
    FigureKind.ELLIPSE -> InkloomIcons.Circle
    FigureKind.POLYGON -> InkloomIcons.Triangle
    FigureKind.SPLINE -> InkloomIcons.Gesture
    FigureKind.LASSO_FILL -> InkloomIcons.Lasso
    FigureKind.BEZIER -> InkloomIcons.CurveSoft
}
