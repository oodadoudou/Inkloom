package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.PixelRect
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt

/** What a blend brush does at one moment of its stroke, pen pressure already counted in. */
data class BlendTouch(
    val radius: Float,
    /** The share of the paint that moves on with the brush each pixel, or how strongly it blurs; 0..1. */
    val density: Float,
    /** How far the full-strength middle reaches towards the rim, 0..1. */
    val hardness: Float,
    /** Smear: how much of [color] (opaque ARGB) the brush lays down as it goes, 0..1. */
    val coloring: Float = 0f,
    val color: Int = 0,
    /** Blur: how far one pass spreads the paint, as a share of the radius. */
    val blurWidth: Float = DEFAULT_BLUR_WIDTH,
) {
    companion object { const val DEFAULT_BLUR_WIDTH = .5f }
}

/**
 * A smear or blur stroke on the page's pixels.
 *
 * Smear: with each pixel of travel, every pixel under the brush is replaced by the one behind it in
 * the share density times the tip's coverage, so at full density paint is carried on without end and
 * below it thins out. Blur: dabs of Gaussian blur, together as strong however fast the pen went.
 */
internal class BlendStroke(
    private val edits: RasterTileEditSession,
    private val selection: RasterSelectionMask,
    private val pageWidth: Int,
    private val pageHeight: Int,
    private val keepAlpha: Boolean,
    private val blurs: Boolean,
    private val tip: RasterBlendTip?,
) {
    /** One copy of the stroke; a symmetrical ruler draws several. */
    private class Copy {
        val window = BlendWindow()
        var x = 0
        var y = 0
        var started = false
        /** Blur: travel since the last dab. */
        var travelled = 0f
        /** Another copy may have painted in this one's window. */
        var stale = false
    }

    private val copies = mutableListOf<Copy>()
    private var pixels = IntArray(0)

    private var dab: BlendDab? = null
    private var dabRadius = 0f
    /** The brush's share of each pixel under it, for one density. */
    private var shares: FloatArray? = null
    private var sharesFor = -1f
    /** The colour's share for one colouring, by the squared length of the step. */
    private val tints = HashMap<Int, FloatArray>()
    private var tintsFor = -1f

    /** Extends copy [index] of the stroke to page point ([toX], [toY]); returns what it changed. */
    fun extend(fromX: Float, fromY: Float, toX: Float, toY: Float, touch: BlendTouch, index: Int): PixelRect? {
        while (copies.size <= index) copies += Copy()
        val copy = copies[index]
        for (other in copies) if (other !== copy && other.window.dirty != null) {
            store(other)
            copies.forEach { if (it !== other) it.stale = true }
        }
        if (touch.density <= 0f && touch.coloring <= 0f) {
            copy.x = Math.floor(toX.toDouble()).toInt(); copy.y = Math.floor(toY.toDouble()).toInt(); copy.started = true
            return null
        }
        val brush = brushFor(touch)
        return if (blurs) blur(copy, brush, fromX, fromY, toX, toY, touch) else smear(copy, brush, fromX, fromY, toX, toY, touch)
    }

    /** Puts everything painted so far on the page. */
    fun flush() = copies.forEach(::store)

    private fun smear(copy: Copy, brush: BlendDab, fromX: Float, fromY: Float, toX: Float, toY: Float, touch: BlendTouch): PixelRect? {
        if (!copy.started) {
            copy.x = Math.floor(fromX.toDouble()).toInt(); copy.y = Math.floor(fromY.toDouble()).toInt(); copy.started = true
        }
        val startX = copy.x
        val startY = copy.y
        val alongX = Math.floor(toX.toDouble()).toInt() - startX
        val alongY = Math.floor(toY.toDouble()).toInt() - startY
        val pixels = maxOf(abs(alongX), abs(alongY))
        // A very wide brush takes a few pixels at a time; what is left waits for the next move.
        val steps = pixels / (touch.radius / SINGLE_STEP_RADIUS).toInt().coerceAtLeast(1)
        if (steps == 0) return null
        val color = floatArrayOf(255f, (touch.color ushr 16 and 255).toFloat(), (touch.color ushr 8 and 255).toFloat(), (touch.color and 255).toFloat())
        var changed: PixelRect? = null
        for (step in 1..steps) {
            val x = startX + Math.round(alongX * (step / steps.toFloat()))
            val y = startY + Math.round(alongY * (step / steps.toFloat()))
            val dx = x - copy.x
            val dy = y - copy.y
            copy.x = x
            copy.y = y
            val area = footprint(brush, x, y)
            if (area.isEmpty) continue
            hold(copy, area.union(footprint(brush, x - dx, y - dy)), touch.radius)
            val length = dx * dx + dy * dy
            copy.window.smear(brush, x, y, dx, dy, shareFor(brush, touch.density),
                if (touch.coloring > 0f) tintFor(brush, touch.coloring, length) else null, color)
            changed = changed?.union(area) ?: area
        }
        return changed
    }

    private fun blur(copy: Copy, brush: BlendDab, fromX: Float, fromY: Float, toX: Float, toY: Float, touch: BlendTouch): PixelRect? {
        val spacing = (touch.radius * BLUR_SPACING).coerceAtLeast(1f)
        val distance = hypot(toX - fromX, toY - fromY)
        // The spread one pass leaves in the middle, shared out over the dabs that cross a pixel.
        val middle = brush.reach * brush.side
        val chord = (0 until brush.side).sumOf { blurShare(brush.coverage[middle + it]).toDouble() }.toFloat().coerceAtLeast(.5f)
        val sigma = BLUR_SPREAD * touch.blurWidth * touch.radius * sqrt((spacing / chord).coerceAtMost(1f))
        val weight = shareFor(brush, touch.density)
        var changed: PixelRect? = null
        var at = if (copy.started) spacing - copy.travelled else 0f
        copy.started = true
        while (at <= distance) {
            val t = if (distance <= 0f) 0f else (at / distance).coerceIn(0f, 1f)
            val x = Math.floor((fromX + (toX - fromX) * t).toDouble()).toInt()
            val y = Math.floor((fromY + (toY - fromY) * t).toDouble()).toInt()
            val area = footprint(brush, x, y)
            if (!area.isEmpty) {
                val halo = BlendWindow.blurHalo(sigma)
                hold(copy, onPage(PixelRect(area.left - halo, area.top - halo, area.right + halo, area.bottom + halo)), touch.radius)
                copy.window.blur(brush, x, y, sigma, weight)
                changed = changed?.union(area) ?: area
            }
            at += spacing
        }
        copy.travelled = (distance - (at - spacing)).coerceIn(0f, spacing)
        return changed
    }

    private fun onPage(area: PixelRect) = area.intersect(PixelRect(0, 0, pageWidth, pageHeight))

    private fun footprint(brush: BlendDab, x: Int, y: Int) =
        onPage(PixelRect(x - brush.reach, y - brush.reach, x + brush.reach + 1, y + brush.reach + 1))

    /** Makes [copy]'s window cover [area], with room for the brush to go on before it moves again. */
    private fun hold(copy: Copy, area: PixelRect, radius: Float) {
        val now = copy.window.bounds
        if (!copy.stale && !now.isEmpty && now.intersect(area) == area) return
        store(copy)
        val room = ceil(radius * WINDOW_ROOM).toInt().coerceAtLeast(MIN_WINDOW_ROOM)
        val next = onPage(PixelRect(area.left - room, area.top - room, area.right + room, area.bottom + room))
        copy.window.open(next, edits.readPixels(next, buffer(next)), selection.shares(next))
        copy.stale = false
    }

    private fun store(copy: Copy) {
        val area = copy.window.dirty ?: return
        val page = edits.readPixels(area, buffer(area))
        copy.window.store(page, keepAlpha)
        edits.writePixels(area, page)
    }

    private fun buffer(area: PixelRect): IntArray {
        val count = area.width * area.height
        if (pixels.size < count) pixels = IntArray(count)
        return pixels
    }

    private fun brushFor(touch: BlendTouch): BlendDab {
        // Pressure changes the radius with every sample; a quarter pixel (or 1 %) apart looks the same.
        val radius = if (touch.radius < 25f) Math.round(touch.radius * 4f).coerceAtLeast(1) / 4f else {
            val step = touch.radius * .01f
            if (abs(touch.radius - dabRadius) < step) dabRadius else touch.radius
        }
        dab?.takeIf { radius == dabRadius && it.hardness == touch.hardness }?.let { return it }
        dabRadius = radius
        shares = null
        tints.clear()
        return BlendDab(radius, touch.hardness, tip).also { dab = it }
    }

    /**
     * What each pixel takes in one step or dab at [density]. A smear takes the same share however
     * long its steps are: longer ones take it from farther behind and are as much fewer.
     */
    private fun shareFor(brush: BlendDab, density: Float): FloatArray {
        shares?.takeIf { density == sharesFor }?.let { return it }
        sharesFor = density
        return FloatArray(brush.coverage.size) { index ->
            val share = density * brush.coverage[index]
            if (blurs) blurShare(share) else share
        }.also { shares = it }
    }

    /** Overlapping dabs fill out a soft tip: four at a place count as one. */
    private fun blurShare(share: Float): Float = (1f - share).let { left -> 1f - left * left * left * left }

    private fun tintFor(brush: BlendDab, coloring: Float, lengthSquared: Int): FloatArray {
        if (coloring != tintsFor) { tints.clear(); tintsFor = coloring }
        val length = sqrt(lengthSquared.toFloat())
        return tints.getOrPut(lengthSquared) {
            FloatArray(brush.coverage.size) { index -> 1f - (1f - COLORING_PER_PIXEL * coloring * brush.coverage[index]).pow(length) }
        }
    }

    private companion object {
        /** Up to this radius the brush steps one pixel at a time. */
        const val SINGLE_STEP_RADIUS = 48f
        const val WINDOW_ROOM = .5f
        const val MIN_WINDOW_ROOM = 16
        /** Full colouring lays down this much of the colour with each pixel of travel. */
        const val COLORING_PER_PIXEL = .15f
        /** Blur dabs lie this share of the radius apart. */
        const val BLUR_SPACING = .25f
        /** One pass at full width spreads paint this many radii (one standard deviation). */
        const val BLUR_SPREAD = 1.28f
    }
}
