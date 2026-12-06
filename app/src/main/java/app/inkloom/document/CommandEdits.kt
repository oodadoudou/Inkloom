package app.inkloom.document

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** CSP's canvasruler… commands: the editing layer's rulers moved, turned or scaled by one step. */
object RulerNudge {
    /** One page pixel per move, as CSP's arrow keys move an object. */
    const val MOVE_PIXELS = 1f
    const val ROTATE_DEGREES = 1f
    const val SCALE_STEP = .01f

    enum class Step { LEFT, RIGHT, UP, DOWN, CLOCKWISE, COUNTERCLOCKWISE, EXPAND, SHRINK }

    /**
     * [rulers] after [step] on a [width] × [height] page; turns and scales go round [center] (page
     * fractions), or round the rulers' own middle when null. Null when there is nothing to move.
     */
    fun stepped(rulers: LayerRulers?, step: Step, width: Float, height: Float, center: Pair<Float, Float>? = null): LayerRulers? {
        if (rulers == null || rulers.isEmpty || width <= 0f || height <= 0f) return null
        val (cx, cy) = center ?: middle(rulers) ?: (.5f to .5f)
        val transform: (Float, Float) -> Pair<Float, Float> = when (step) {
            Step.LEFT -> { x, y -> x - MOVE_PIXELS / width to y }
            Step.RIGHT -> { x, y -> x + MOVE_PIXELS / width to y }
            Step.UP -> { x, y -> x to y - MOVE_PIXELS / height }
            Step.DOWN -> { x, y -> x to y + MOVE_PIXELS / height }
            Step.EXPAND, Step.SHRINK -> {
                val k = if (step == Step.EXPAND) 1f + SCALE_STEP else 1f / (1f + SCALE_STEP)
                { x, y -> cx + (x - cx) * k to cy + (y - cy) * k }
            }
            Step.CLOCKWISE, Step.COUNTERCLOCKWISE -> turn(if (step == Step.CLOCKWISE) ROTATE_DEGREES else -ROTATE_DEGREES, cx, cy, width, height)
        }
        return RulerGeometry.mapped(rulers, transform, includeGuides = step in setOf(Step.LEFT, Step.RIGHT, Step.UP, Step.DOWN), sourceAspect = width / height)
    }

    /** A turn by [degrees] round ([cx], [cy]), in page pixels so it keeps its shape on a page that is not square. */
    private fun turn(degrees: Float, cx: Float, cy: Float, width: Float, height: Float): (Float, Float) -> Pair<Float, Float> {
        val a = degrees * PI.toFloat() / 180f
        val c = cos(a)
        val s = sin(a)
        return { x, y ->
            val px = (x - cx) * width
            val py = (y - cy) * height
            cx + (px * c - py * s) / width to cy + (px * s + py * c) / height
        }
    }

    /** The middle of the rulers' points, page fractions. */
    private fun middle(rulers: LayerRulers): Pair<Float, Float>? {
        val points = rulers.shapes.flatMap { shape ->
            when (shape) {
                is RulerShape.Straight -> listOf(shape.x1, shape.y1, shape.x2, shape.y2)
                is RulerShape.Path -> shape.points
                is RulerShape.Guide -> emptyList()
            }
        } + (rulers.perspective?.let { listOf(it.centerX, it.centerY) } ?: emptyList())
        if (points.isEmpty()) return null
        val xs = points.filterIndexed { i, _ -> i % 2 == 0 }; val ys = points.filterIndexed { i, _ -> i % 2 == 1 }
        return (xs.min() + xs.max()) / 2f to (ys.min() + ys.max()) / 2f
    }
}

/** CSP's canvasvanish… commands on a perspective ruler's vanishing points. */
object VanishingPointSnap {
    /** Snapping to point [index] (from 0) switched; null when the ruler has no such point. */
    fun toggled(ruler: PerspectiveRuler, index: Int): PerspectiveRuler? =
        if (index !in 0 until ruler.count) null else ruler.copy(snap = ruler.snap.mapIndexed { i, on -> if (i == index) !on else on })

    /** All on, or all off when all are on already. */
    fun toggledAll(ruler: PerspectiveRuler): PerspectiveRuler =
        ruler.copy(snap = List(ruler.count) { !ruler.snap.all { it } })

    /** Only point [index] snaps; null when the ruler has no such point. */
    fun exclusive(ruler: PerspectiveRuler, index: Int): PerspectiveRuler? =
        if (index !in 0 until ruler.count) null else ruler.copy(snap = List(ruler.count) { it == index })
}

/** CSP's Previous / Next timeline: the timelines in their list order, round from the last to the first. */
object TimelineSteps {
    fun stepped(page: InkPage, by: Int): InkPage? {
        val others = page.timelines.others
        if (others.isEmpty() || by == 0) return null
        val current = page.timelines.currentId
        val target = if (by > 0) others.first() else others.last()
        val switched = AnimationTimelineEdits.switchTo(page, target.id)
        // The one left goes to the far end, so the list keeps its order going round.
        val rest = switched.timelines.others.filterNot { it.id == current }
        val left = switched.timelines.others.first { it.id == current }
        return switched.copy(timelines = switched.timelines.copy(others = if (by > 0) rest + left else listOf(left) + rest))
    }
}

/** CSP's Delete all keyframes: every keyframe of the layer, motion and mask. */
object KeyframeEdits {
    fun deleteAll(page: InkPage, layerId: String): InkPage? {
        val motion = page.layers.firstOrNull { it.id == layerId }?.motion ?: return null
        if (motion.keys.isEmpty() && motion.maskKeys.isEmpty()) return null
        return LayerMotionEdits.update(page, layerId) { it.copy(keys = emptyList(), maskKeys = emptyList()) }
    }
}

/** CSP's Layer > Layer order > To front / To back: the drop that moves a layer within its own folder. */
object LayerOrderTargets {
    private fun siblings(page: InkPage, layer: InkLayer) =
        page.layers.filter { it.parentId == layer.parentId && it.role != LayerRole.BACKGROUND }

    /** Above the topmost layer beside it; null when it is already on top or is the paper. */
    fun toFront(page: InkPage, layerId: String): LayerDrop? {
        val layer = page.layers.firstOrNull { it.id == layerId }?.takeIf { it.role != LayerRole.BACKGROUND } ?: return null
        val top = siblings(page, layer).last()
        return if (top.id == layerId) null else LayerDrop(top.id, LayerDropPosition.ABOVE)
    }

    /** Below the lowest layer beside it (the paper stays at the bottom); null when it is already there. */
    fun toBack(page: InkPage, layerId: String): LayerDrop? {
        val layer = page.layers.firstOrNull { it.id == layerId }?.takeIf { it.role != LayerRole.BACKGROUND } ?: return null
        val bottom = siblings(page, layer).first()
        return if (bottom.id == layerId) null else LayerDrop(bottom.id, LayerDropPosition.BELOW)
    }

    /** CSP's Bring forward / Send backward: one step past the layer beside it ([delta] 1 up, -1 down); null at the end. */
    fun step(page: InkPage, layerId: String, delta: Int): LayerDrop? {
        val layer = page.layers.firstOrNull { it.id == layerId }?.takeIf { it.role != LayerRole.BACKGROUND } ?: return null
        val siblings = siblings(page, layer)
        val target = siblings.getOrNull(siblings.indexOfFirst { it.id == layerId } + delta) ?: return null
        return LayerDrop(target.id, if (delta > 0) LayerDropPosition.ABOVE else LayerDropPosition.BELOW)
    }
}

/** CSP's layerpropuse… commands: one layer property effect switched on with the registered defaults (else CSP's), or off. */
object LayerPropertyToggle {
    enum class Kind { BORDER, TONE, REDUCE_COLORS, TEXTURE, LINES }

    fun toggled(effects: LayerPropertyEffects, kind: Kind, defaults: LayerPropertyDefaults = LayerPropertyDefaults()): LayerPropertyEffects = when (kind) {
        Kind.BORDER -> effects.copy(border = if (effects.border == null) defaults.edge else null)
        Kind.TONE -> effects.copy(tone = if (effects.tone == null) defaults.toneOrDefault else null)
        Kind.REDUCE_COLORS -> effects.copy(decrease = if (effects.decrease == null) defaults.decrease ?: LayerExpressionColor(mode = LayerExpressionMode.GRAY) else null)
        Kind.TEXTURE -> effects.copy(texture = if (effects.texture == null) defaults.textureOrDefault else null)
        Kind.LINES -> effects.copy(lines = if (effects.lines == null) defaults.linesOrDefault else null)
    }

    fun isOn(effects: LayerPropertyEffects?, kind: Kind): Boolean = when (kind) {
        Kind.BORDER -> effects?.border != null
        Kind.TONE -> effects?.tone != null
        Kind.REDUCE_COLORS -> effects?.decrease != null
        Kind.TEXTURE -> effects?.texture != null
        Kind.LINES -> effects?.lines != null
    }
}

/**
 * CSP's Show editing cel only: while the layer being edited is an animation cel, the canvas shows
 * that cel (with its folders and the paper) and hides every other layer. Display only.
 */
object EditingCelOnly {
    fun shown(page: InkPage, activeLayerId: String): InkPage {
        val byId = page.layers.associateBy { it.id }
        val active = byId[activeLayerId] ?: return page
        val folder = active.parentId?.let(byId::get)?.takeIf { it.animation != null } ?: return page
        val keep = buildSet {
            add(active.id)
            var parent: String? = active.parentId
            while (parent != null) { add(parent); parent = byId[parent]?.parentId }
        } + folder.id
        return page.copy(layers = page.layers.map { layer ->
            if (layer.id in keep || layer.role == LayerRole.BACKGROUND || !layer.visible) layer
            // A layer inside the edited cel (a cel that is a folder) stays.
            else if (generateSequence(layer.parentId) { byId[it]?.parentId }.any { it == active.id }) layer
            else layer.copy(visible = false)
        })
    }
}
