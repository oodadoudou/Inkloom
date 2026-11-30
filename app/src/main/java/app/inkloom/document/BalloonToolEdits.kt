package app.inkloom.document

import app.inkloom.settings.BalloonLineFill
import app.inkloom.settings.BalloonTailBend
import app.inkloom.settings.BalloonToolSettings
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** What a balloon tool gesture asks for, in page units of the page it was drawn on. */
sealed interface BalloonGesture {
    /** Ellipse balloon: the dragged box. */
    data class Ellipse(val left: Float, val top: Float, val right: Float, val bottom: Float) : BalloonGesture
    /** Curve balloon (a spline through the points, [smooth]) or Balloon pen (the drawn outline). */
    data class Outline(val points: List<ShapeVertex>, val smooth: Boolean) : BalloonGesture
    /** Balloon tail: from inside [balloonId] along [path] to its tip. */
    data class Tail(val balloonId: String, val path: List<ShapeVertex>) : BalloonGesture
}

/** Turns balloon tool gestures into balloons, as CSP's Balloon tools make them. */
object BalloonToolEdits {
    /** Smallest balloon, in page units; a smaller drag makes nothing. */
    const val MIN_SIZE = 8f
    private const val MAX_TAIL_POINTS = 6

    /**
     * The elements to store for a new balloon on [layerId] drawn with [settings] and drawing colours
     * [main] and [sub]. A text the balloon is drawn over joins it, on the text's layer (CSP: Combine
     * with the text in the drawing area).
     */
    fun create(page: InkPage, gesture: BalloonGesture, settings: BalloonToolSettings, main: Int, sub: Int, layerId: String): List<PageElement> {
        val points = when (gesture) {
            is BalloonGesture.Ellipse -> listOf(ShapeVertex(min(gesture.left, gesture.right), min(gesture.top, gesture.bottom)),
                ShapeVertex(max(gesture.left, gesture.right), max(gesture.top, gesture.bottom)))
            is BalloonGesture.Outline -> gesture.points
            is BalloonGesture.Tail -> return emptyList()
        }
        if (points.size < 2) return emptyList()
        val left = points.minOf { it.x }; val top = points.minOf { it.y }
        val width = points.maxOf { it.x } - left; val height = points.maxOf { it.y } - top
        if (width < MIN_SIZE || height < MIN_SIZE) return emptyList()
        val outline = (gesture as? BalloonGesture.Outline)?.points?.map { ShapeVertex((it.x - left) / width, (it.y - top) / height) }.orEmpty()
        if (gesture is BalloonGesture.Outline && outline.size < 3) return emptyList()
        val text = if (settings.combineText) takenText(page, left, top, width, height) else null
        val line = settings.lineFill != BalloonLineFill.FILL
        val fill = settings.lineFill != BalloonLineFill.LINE
        val balloon = PageElement.Balloon(x = left / page.width, y = top / page.height, width = width, height = height,
            layerId = text?.layerId ?: layerId,
            shape = if (gesture is BalloonGesture.Outline) BalloonShape.CUSTOM else BalloonShape.ELLIPSE,
            // CSP's Create fill fills with the drawing colour and draws no line.
            fillArgb = if (!fill) 0x00FFFFFF else if (!line) (main.toLong() and 0xFFFFFFFFL) or 0xFF000000L else settings.fillArgb(main, sub),
            lineArgb = settings.lineArgb(main, sub), lineWidth = if (line) settings.lineWidth else 0f,
            textId = text?.id, outline = outline, smooth = (gesture as? BalloonGesture.Outline)?.smooth == true)
        return listOf(balloon)
    }

    /** The unlinked text whose middle lies inside the box, if any: the balloon takes it in. */
    fun takenText(page: InkPage, left: Float, top: Float, width: Float, height: Float): PageElement.Text? {
        val linked = page.elements.mapNotNullTo(hashSetOf()) { (it as? PageElement.Balloon)?.textId }
        return page.elements.filterIsInstance<PageElement.Text>().filter { it.id !in linked }.firstOrNull { text ->
            val cx = text.x * page.width + text.width / 2f; val cy = text.y * page.height + text.height / 2f
            cx in left..(left + width) && cy in top..(top + height)
        }
    }

    /** The balloon on [page] that a tail drawn from ([x], [y]) attaches to: the topmost whose outline holds the point. */
    fun balloonAt(page: InkPage, x: Float, y: Float): PageElement.Balloon? = page.elements.filterIsInstance<PageElement.Balloon>()
        .lastOrNull { balloon ->
            val point = BalloonGeometry.toBox(balloon, ShapeVertex(x, y), page)
            contains(BalloonGeometry.bodyOf(balloon, balloon.width, balloon.height), point)
        }

    /** [balloon] with a new tail along [path] (page units), shaped by [settings]; null when the path is too short. */
    fun withTail(page: InkPage, balloon: PageElement.Balloon, path: List<ShapeVertex>, settings: BalloonToolSettings): PageElement.Balloon? {
        if (path.size < 2) return null
        val box = path.map { BalloonGeometry.toBox(balloon, it, page) }
        val tip = box.last()
        val center = ShapeVertex(balloon.width / 2f, balloon.height / 2f)
        if (hypot(tip.x - center.x, tip.y - center.y) < MIN_SIZE) return null
        val bends = if (settings.tailBend == BalloonTailBend.STRAIGHT) emptyList()
            else box.drop(1).dropLast(1).let { inner -> if (inner.size <= MAX_TAIL_POINTS) inner else inner.indices
                .map { inner[(it.toFloat() * inner.size / MAX_TAIL_POINTS).toInt()] }.distinct().take(MAX_TAIL_POINTS) }
        fun fraction(p: ShapeVertex) = ShapeVertex(p.x / balloon.width.coerceAtLeast(1f), p.y / balloon.height.coerceAtLeast(1f))
        val tail = BalloonTail(tipX = tip.x / balloon.width.coerceAtLeast(1f), tipY = tip.y / balloon.height.coerceAtLeast(1f),
            curved = settings.tailBend == BalloonTailBend.SPLINE, baseWidth = settings.tailWidth, points = bends.map(::fraction),
            rounded = settings.tailRounded)
        return balloon.copy(tails = balloon.tails + tail)
    }

    private fun contains(polygon: List<ShapeVertex>, point: ShapeVertex): Boolean {
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val a = polygon[i]; val b = polygon[j]
            if ((a.y > point.y) != (b.y > point.y) && point.x < (b.x - a.x) * (point.y - a.y) / (b.y - a.y) + a.x) inside = !inside
            j = i
        }
        return inside
    }
}
