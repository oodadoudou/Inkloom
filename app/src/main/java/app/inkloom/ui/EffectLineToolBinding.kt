package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import app.inkloom.document.EffectLineKind
import app.inkloom.document.InkPage
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerGenerator
import app.inkloom.document.SpecialRulerMode
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.EffectLineColor
import app.inkloom.settings.EffectLineDestination
import app.inkloom.settings.EffectLineTool
import app.inkloom.settings.EffectLineValues

/** What the editor does with lines drawn by an effect line sub tool: a new layer, or [editingId]'s lines replaced. */
internal fun interface EffectLinesSink {
    fun draw(lines: LayerGenerator.EffectLines, editingId: String?, opacity: Float, blend: LayerBlendMode)
}

/**
 * Binds the effect line sub tools to the page: a drawn reference line makes a focus, speed or flash
 * lines layer with the sub tool's settings, or (Draw on lines layer, on one of the same kind) gives
 * the selected lines layer the new reference line and keeps its settings.
 */
@Composable
internal fun EffectLineToolBinding(view: InkCanvasView, page: InkPage, activeLayerId: String, settings: AppSettings, drawingColor: Int) {
    val bridge = rememberUpdatedState(LocalEditorBridge.current)
    SideEffect {
        val controller = view.effectLineTool
        val prefs = CanvasPreferences.decode(settings.canvasPreferences).effectLines
        val tool = prefs.tool
        if (tool != controller.tool) controller.reset()
        controller.tool = tool
        val values = tool?.let(prefs::values) ?: return@SideEffect
        controller.fromCenter = values.fromCenter
        controller.aspect = values.aspect
        val spline = tool.kind == EffectLineKind.SPEED && values.curve != app.inkloom.settings.EffectLineCurve.STRAIGHT
        if (spline != controller.spline) controller.reset()
        controller.spline = spline
        controller.onGesture = { gesture ->
            val sink = bridge.value?.effectLines
            if (sink != null) {
                val active = page.layers.firstOrNull { it.id == activeLayerId }?.generator as? LayerGenerator.EffectLines
                val seed = (System.nanoTime() % 1000).toInt()
                // Lines layers cover the whole page: the gesture, drawn on the visible (cropped) page, is placed on it.
                val made = EffectLineToolDraw.lines(tool, values, gesture.uncropped(page.crop), page, drawingColor, view.secondaryInkColor, seed)
                // Flash makes a flash balloon, except when redrawing a flash lines layer made before; the balloon places itself on the cropped page.
                if (tool.kind == EffectLineKind.FLASH && !(values.destination == EffectLineDestination.LINES_LAYER && active?.kind == EffectLineKind.FLASH))
                    FlashBalloonPlacement.put(view, page, activeLayerId, settings,
                        EffectLineToolDraw.lines(tool, values, gesture, page, drawingColor, view.secondaryInkColor, seed), values.opacity / 100f, bridge.value)
                else if (values.destination == EffectLineDestination.LINES_LAYER && active != null && active.kind == tool.kind) {
                    sink.draw(EffectLineToolDraw.redrawn(active, made), activeLayerId, values.opacity / 100f, values.blend)
                } else sink.draw(made, null, values.opacity / 100f, values.blend)
            }
        }
    }
}

/** The lines a gesture draws, apart from the canvas so the rules can be checked. */
internal object EffectLineToolDraw {
    fun lines(tool: EffectLineTool, values: EffectLineValues, gesture: EffectLineGesture, page: InkPage, main: Int, sub: Int, seed: Int): LayerGenerator.EffectLines {
        fun color(type: EffectLineColor, user: Long) = when (type) {
            EffectLineColor.MAIN -> main.toLong() and 0xFFFFFFFFL
            EffectLineColor.SUB -> sub.toLong() and 0xFFFFFFFFL
            EffectLineColor.USER -> user
        }
        var v = values
        var placement = when (gesture) {
            is EffectLineGesture.Ellipse -> EffectLinePlacement(gesture.centerX, gesture.centerY, gesture.halfWidth * 2f, gesture.halfHeight * 2f)
            is EffectLineGesture.Curve -> EffectLinePlacement(points = gesture.points, smooth = true)
            is EffectLineGesture.Spline -> EffectLinePlacement(points = gesture.points, smooth = values.curve == app.inkloom.settings.EffectLineCurve.SPLINE,
                bezierOrder = when (values.curve) { app.inkloom.settings.EffectLineCurve.QUADRATIC -> 2; app.inkloom.settings.EffectLineCurve.CUBIC -> 3; else -> 0 })
            is EffectLineGesture.Line -> EffectLinePlacement(points = listOf(gesture.x0, gesture.y0, gesture.x1, gesture.y1))
        }
        // Use radial line ruler for center / Use parallel line ruler for angle: a snapping special ruler on a shown layer leads.
        if (v.useRuler) rulerOf(page, if (tool.kind == EffectLineKind.SPEED) SpecialRulerMode.PARALLEL else SpecialRulerMode.RADIAL)?.let { ruler ->
            if (tool.kind == EffectLineKind.SPEED) v = v.copy(angle = ruler.angleDegrees)
            else if (gesture is EffectLineGesture.Ellipse) placement = placement.copy(centerX = ruler.centerX, centerY = ruler.centerY)
        }
        return EffectLineBuild.generator(tool.kind, v, placement, color(v.lineColor, v.lineUser), color(v.fillColor, v.fillUser), seed)
    }

    /** Draw on lines layer: [existing]'s settings with [made]'s reference line. */
    fun redrawn(existing: LayerGenerator.EffectLines, made: LayerGenerator.EffectLines): LayerGenerator.EffectLines =
        existing.copy(centerX = made.centerX, centerY = made.centerY, innerWidth = made.innerWidth, innerHeight = made.innerHeight,
            csp = (existing.csp ?: made.csp)?.copy(points = made.csp?.points, smooth = made.csp?.smooth == true, bezierOrder = made.csp?.bezierOrder ?: 0, bends = emptyMap(), placedBends = emptyList()))

    private fun rulerOf(page: InkPage, mode: SpecialRulerMode) =
        page.layers.filter { it.visible }.flatMap { it.rulers?.takeIf { r -> r.visible }?.specials.orEmpty() }.firstOrNull { it.snap && it.mode == mode }
}
