package app.inkloom.document

import app.inkloom.engine.v5.surface.PixelRect
import kotlin.math.ceil

/**
 * An infinite painting canvas: a page that grows by whole tiles in any direction as the work
 * nears an edge, so it never seems to end. Pixels never move on screen when it grows: the view
 * moves with the page ([keepOnScreen]). It stops growing at the limits every canvas has.
 *
 * Raster pixels equal page pixels on such a page (it is at least [MIN_WIDTH] wide), so growing it
 * shifts whole tiles and interpolates nothing.
 */
object InfiniteCanvas {
    const val TILE = 128
    /** Work closer than this to an edge makes the page grow on that side. */
    const val MARGIN = 512
    /** ... until there is this much room beyond the work again. */
    const val ROOM = 1024
    /** The narrowest infinite page: from here on its raster is exactly its size. */
    const val MIN_WIDTH = 1600
    const val MAX_SIDE = 8192
    const val MAX_PIXELS = 67_108_864L

    /** Whole tiles added on each side; a negative count gives empty room back on that side. */
    data class Growth(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val isEmpty: Boolean get() = left == 0 && top == 0 && right == 0 && bottom == 0
        fun width(old: Int) = old + (left + right) * TILE
        fun height(old: Int) = old + (top + bottom) * TILE
        /** Where the old page's top-left lands on the grown one. */
        val offsetX: Int get() = left * TILE
        val offsetY: Int get() = top * TILE
    }

    sealed interface Plan {
        data object None : Plan
        data class Grow(val growth: Growth, val reachedLimit: Boolean) : Plan
        /** The work reached an edge but the page is already as large as a canvas can be. */
        data object AtLimit : Plan
    }

    /**
     * How a [width] × [height] page grows. [content] is where the work is (page pixels); the page
     * grows on each side it comes within [MARGIN] of. [reach] is an area that should be on the page,
     * such as what the window shows, and may lie partly outside it; it is only covered when it fits
     * under the limits, so zooming far out never inflates the page.
     */
    fun plan(width: Int, height: Int, content: PixelRect?, reach: PixelRect? = null): Plan {
        fun tiles(pixels: Int) = if (pixels <= 0) 0 else ceil(pixels / TILE.toDouble()).toInt()
        fun room(space: Int) = if (space < MARGIN) ROOM - space else 0
        val forWork = content?.let { Growth(tiles(room(it.left)), tiles(room(it.top)), tiles(room(width - it.right)), tiles(room(height - it.bottom))) }
            ?: Growth(0, 0, 0, 0)
        val forReach = reach?.let { Growth(tiles(-it.left), tiles(-it.top), tiles(it.right - width), tiles(it.bottom - height)) }
            ?: Growth(0, 0, 0, 0)
        val both = Growth(maxOf(forWork.left, forReach.left), maxOf(forWork.top, forReach.top),
            maxOf(forWork.right, forReach.right), maxOf(forWork.bottom, forReach.bottom))
        if (both.isEmpty) return Plan.None
        if (fits(width, height, both)) return Plan.Grow(both, reachedLimit = false)
        // What the window shows gives way first.
        if (forWork.isEmpty || content == null) return Plan.None
        // Empty room far from the work (left by zooming out, say) is given back on the other sides.
        // Only along the way that is over the limit.
        val areaOver = forWork.width(width).toLong() * forWork.height(height) > MAX_PIXELS
        val acrossOver = areaOver || forWork.width(width) > MAX_SIDE
        val downOver = areaOver || forWork.height(height) > MAX_SIDE
        // Room the window shows is kept too, so giving it back doesn't make the page grow straight back.
        val keepLeft = minOf(content.left, reach?.left ?: content.left).coerceAtLeast(0)
        val keepTop = minOf(content.top, reach?.top ?: content.top).coerceAtLeast(0)
        val keepRight = maxOf(content.right, reach?.right ?: content.right).coerceAtMost(width)
        val keepBottom = maxOf(content.bottom, reach?.bottom ?: content.bottom).coerceAtMost(height)
        fun spare(space: Int, growing: Int, over: Boolean) = if (!over || growing > 0 || space <= ROOM) 0 else (space - ROOM) / TILE
        val traded = Growth(forWork.left - spare(keepLeft, forWork.left, acrossOver), forWork.top - spare(keepTop, forWork.top, downOver),
            forWork.right - spare(width - keepRight, forWork.right, acrossOver), forWork.bottom - spare(height - keepBottom, forWork.bottom, downOver))
        if (fits(width, height, traded)) return Plan.Grow(traded, reachedLimit = false)
        // Then the work's own room is cut down tile by tile.
        val cut = shrunkToFit(width, height, traded)
        return if (cut.left <= 0 && cut.top <= 0 && cut.right <= 0 && cut.bottom <= 0) Plan.AtLimit else Plan.Grow(cut, reachedLimit = true)
    }

    /**
     * Whether the window ([reach], page pixels) shows past the edge of a [width] × [height] page
     * that cannot grow to cover it: then the edge is shown, since the pen stops there.
     */
    fun showsEdge(width: Int, height: Int, reach: PixelRect?): Boolean =
        reach != null && (reach.left < 0 || reach.top < 0 || reach.right > width || reach.bottom > height) &&
            plan(width, height, null, reach) == Plan.None

    fun fits(width: Int, height: Int, growth: Growth): Boolean {
        val w = growth.width(width); val h = growth.height(height)
        return w <= MAX_SIDE && h <= MAX_SIDE && w.toLong() * h <= MAX_PIXELS
    }

    /** Takes growing tiles away (never adds trimming) until [growth] fits. */
    private fun shrunkToFit(width: Int, height: Int, growth: Growth): Growth {
        var g = growth
        while (!fits(width, height, g)) {
            val horizontal = maxOf(g.left, g.right) > 0
            val vertical = maxOf(g.top, g.bottom) > 0
            if (!horizontal && !vertical) break
            val widthOver = g.width(width) > MAX_SIDE; val heightOver = g.height(height) > MAX_SIDE
            g = when {
                horizontal && (widthOver || !heightOver && (!vertical || g.left + g.right >= g.top + g.bottom)) ->
                    if (g.left >= g.right) g.copy(left = g.left - 1) else g.copy(right = g.right - 1)
                vertical -> if (g.top >= g.bottom) g.copy(top = g.top - 1) else g.copy(bottom = g.bottom - 1)
                else -> break
            }
        }
        return g
    }

    /**
     * The view after the page changed from [oldWidth] × [oldHeight] to [newWidth] × [newHeight]
     * with the old top-left at ([offsetX], [offsetY]), so every old pixel stays where it was on
     * screen. [oldBoxWidth] and [newBoxWidth] are the page's on-screen box at zoom 1 before and
     * after; the box sits at the window centre plus the pan.
     */
    fun keepOnScreen(state: ViewportState, oldWidth: Float, oldHeight: Float, oldBoxWidth: Float,
                     newWidth: Float, newHeight: Float, newBoxWidth: Float, offsetX: Float, offsetY: Float): ViewportState {
        if (oldWidth <= 0f || newWidth <= 0f || oldBoxWidth <= 0f || newBoxWidth <= 0f) return state
        // Screen pixels per page pixel stays the same.
        val perPixel = state.scale * oldBoxWidth / oldWidth
        val scale = perPixel * newWidth / newBoxWidth
        val mirror = if (state.mirrored) -1f else 1f
        val flip = if (state.flippedVertically) -1f else 1f
        val shiftX = (newWidth / 2f - offsetX - oldWidth / 2f) * perPixel * mirror
        val shiftY = (newHeight / 2f - offsetY - oldHeight / 2f) * perPixel * flip
        val radians = Math.toRadians(state.rotationDegrees.toDouble())
        val cos = kotlin.math.cos(radians).toFloat(); val sin = kotlin.math.sin(radians).toFloat()
        return state.copy(scale = scale, panX = state.panX + shiftX * cos - shiftY * sin, panY = state.panY + shiftX * sin + shiftY * cos)
    }

    /**
     * Fit to screen on an infinite page: the drawn area, not the page, fills the window. [boxWidth]
     * is the page box at zoom 1; the result is upright and unmirrored.
     */
    fun fitContent(content: PixelRect, pageWidth: Float, pageHeight: Float, boxWidth: Float,
                   windowWidth: Float, windowHeight: Float, margin: Float = .88f): ViewportState {
        val w = content.width.coerceAtLeast(1).toFloat(); val h = content.height.coerceAtLeast(1).toFloat()
        val perPixel = minOf(windowWidth * margin / w, windowHeight * margin / h)
        val scale = perPixel * pageWidth / boxWidth.coerceAtLeast(1f)
        val centerX = (content.left + content.right) / 2f; val centerY = (content.top + content.bottom) / 2f
        return ViewportState(scale, (pageWidth / 2f - centerX) * perPixel, (pageHeight / 2f - centerY) * perPixel)
    }

    /** [bounds] (page pixels) as a crop of the page, so every crop-aware export shows only the work. */
    fun contentCrop(page: InkPage, bounds: PixelRect): PageCrop {
        val w = page.width.coerceAtLeast(1f); val h = page.height.coerceAtLeast(1f)
        return PageCrop((bounds.left / w).coerceIn(0f, 1f), (bounds.top / h).coerceIn(0f, 1f),
            (bounds.right / w).coerceIn(0f, 1f), (bounds.bottom / h).coerceIn(0f, 1f))
    }

    /** An infinite page as it is shown outside the editor: cropped to [bounds], or whole when nothing is drawn. */
    fun forOutput(page: InkPage, bounds: PixelRect?): InkPage =
        if (!page.infinite || bounds == null || bounds.width <= 0 || bounds.height <= 0) page else page.copy(crop = contentCrop(page, bounds))

    /** Where the page's objects (text, images, shapes, balloons…) sit, in page pixels; null when it has none. */
    fun elementBounds(page: InkPage): PixelRect? {
        var bounds: PixelRect? = null
        page.elements.forEach { element ->
            val left = element.x * page.width; val top = element.y * page.height
            // A turned object reaches as far as its diagonal.
            val reach = if (element.rotationDegrees % 360f == 0f) 0f
                else (kotlin.math.hypot(element.width, element.height) - minOf(element.width, element.height)) / 2f
            val l = kotlin.math.floor(left - reach).toInt(); val t = kotlin.math.floor(top - reach).toInt()
            val r = kotlin.math.ceil(left + element.width.coerceAtLeast(0f) + reach).toInt()
            val b = kotlin.math.ceil(top + element.height.coerceAtLeast(0f) + reach).toInt()
            if (r > l && b > t) PixelRect(l, t, r, b).let { rect -> bounds = bounds?.union(rect) ?: rect }
        }
        return bounds
    }

    /** [a] and [b] together; either may be missing. */
    fun union(a: PixelRect?, b: PixelRect?): PixelRect? = if (a == null) b else if (b == null) a else a.union(b)

    /** [bounds] widened by [margin] page pixels, kept inside a [width] × [height] page; null when nothing is left. */
    fun padded(bounds: PixelRect, margin: Int, width: Int, height: Int): PixelRect? =
        clipped(PixelRect(bounds.left - margin, bounds.top - margin, bounds.right + margin, bounds.bottom + margin), width, height)

    /** The part of [bounds] on a [width] × [height] page; null when none of it is. */
    fun clipped(bounds: PixelRect, width: Int, height: Int): PixelRect? {
        val l = bounds.left.coerceIn(0, width); val t = bounds.top.coerceIn(0, height)
        val r = bounds.right.coerceIn(0, width); val b = bounds.bottom.coerceIn(0, height)
        return if (r > l && b > t) PixelRect(l, t, r, b) else null
    }

    /** Bounds of drawn tiles (any pixel in them), from their keys: cheap, a tile coarse. */
    fun tileBounds(keys: Iterable<app.inkloom.engine.v5.surface.PixelTileKey>, tileSize: Int, width: Int, height: Int): PixelRect? {
        var left = Int.MAX_VALUE; var top = Int.MAX_VALUE; var right = Int.MIN_VALUE; var bottom = Int.MIN_VALUE
        keys.forEach { key ->
            left = minOf(left, key.column * tileSize); top = minOf(top, key.row * tileSize)
            right = maxOf(right, minOf(width, (key.column + 1) * tileSize)); bottom = maxOf(bottom, minOf(height, (key.row + 1) * tileSize))
        }
        return if (right > left && bottom > top) PixelRect(left, top, right, bottom) else null
    }

    /** A new infinite canvas's size from the chosen [width] × [height]: at least [MIN_WIDTH] wide, same shape. */
    fun startSize(width: Int, height: Int): Pair<Int, Int> {
        if (width >= MIN_WIDTH) return width to height
        val h = (height.toLong() * MIN_WIDTH / width.coerceAtLeast(1)).toInt().coerceIn(32, MAX_SIDE)
        return MIN_WIDTH to minOf(h, (MAX_PIXELS / MIN_WIDTH).toInt())
    }

    /** Whether [page] can become infinite: a plain painting page wide enough that its raster is its size. */
    fun canBecomeInfinite(page: InkPage): Boolean = !page.pixelArt && page.width >= MIN_WIDTH && page.crop == PageCrop() &&
        page.background is PageBackground.Paper
}
