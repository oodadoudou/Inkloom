package app.inkloom.engine.v5.fill

import app.inkloom.settings.FillExpansionShape
import kotlin.math.abs
import kotlin.math.max

/**
 * The paint bucket's region for the options the native fill does not have, as the
 * Fill tool: "Apply to connected pixels only" off, Close gap with "Fill narrow areas", and Area
 * scaling's "To darkest pixel". Pure pixel-buffer code on unpremultiplied ARGB ints.
 */
object BucketRegion {
    data class Options(
        /** Largest per-channel difference (0..255) from the target colour that still fills. */
        val tolerance: Int,
        val closeGapPixels: Int = 0,
        val areaScalingPixels: Int = 0,
        /** The colour to fill over; null takes the touched pixel's. */
        val targetColor: Int? = null,
        val shape: FillExpansionShape = FillExpansionShape.ROUND,
        val connectedOnly: Boolean = true,
        val narrowAreas: Boolean = false,
        /**
         * The reference app's "transparent area enclosed by lines": the area also runs this far
         * under the lines around it (pixels it cannot fill), so a fill meets them with no fringe.
         * It never goes on into fillable pixels beyond a thin line.
         */
        val underLinePixels: Int = 0,
        /**
         * Fewer tiny misses: the area also runs this far into the partly covered pixels where lines
         * draw together (the tip of a wedge), which the tolerance alone leaves out. 0: off.
         */
        val tipPixels: Int = 0,
    )

    /** The pixels the fill covers, or null when the touched pixel is not one it can fill. */
    fun mask(pixels: IntArray, width: Int, height: Int, seedX: Int, seedY: Int, options: Options): BooleanArray? {
        require(width > 0 && height > 0 && pixels.size == width * height) { "buffer does not match $width x $height" }
        if (seedX !in 0 until width || seedY !in 0 until height) return null
        val seed = seedY * width + seedX
        val target = options.targetColor ?: pixels[seed]
        val tolerance = options.tolerance.coerceIn(0, 255)
        val fillable = BooleanArray(pixels.size) { difference(pixels[it], target) <= tolerance }
        if (!fillable[seed]) return null
        val region = when {
            !options.connectedOnly -> fillable.copyOf()
            options.closeGapPixels <= 0 -> flood(fillable, width, height, seed)
            else -> closedArea(fillable, width, height, seed, options.closeGapPixels.coerceAtMost(EncloseFill.MAX_PIXELS), options.narrowAreas)
        }
        intoTips(region, pixels, fillable, width, height, target, tolerance, options.tipPixels)
        underLines(region, fillable, width, height, options.underLinePixels.coerceIn(0, EncloseFill.MAX_PIXELS))
        scale(region, pixels, width, height, options.areaScalingPixels.coerceIn(-EncloseFill.MAX_PIXELS, EncloseFill.MAX_PIXELS), options.shape)
        return region
    }

    /** Per-channel difference as the native fill measures it; transparent pixels compare by alpha only. */
    internal fun difference(pixel: Int, target: Int): Int {
        val alpha = abs((pixel ushr 24) - (target ushr 24))
        if (target ushr 24 == 0) return alpha
        return max(alpha, max(abs(((pixel shr 16) and 0xff) - ((target shr 16) and 0xff)),
            max(abs(((pixel shr 8) and 0xff) - ((target shr 8) and 0xff)), abs((pixel and 0xff) - (target and 0xff)))))
    }

    /** The largest difference [Options.tipPixels] still enters: short of a solid line, further from the tolerance for transparency. */
    internal fun tipLimit(target: Int, tolerance: Int): Int =
        if (target ushr 24 == 0) maxOf(tolerance, 229) else tolerance + (255 - tolerance) / 3

    internal fun intoTips(region: BooleanArray, pixels: IntArray, fillable: BooleanArray, width: Int, height: Int, target: Int, tolerance: Int, steps: Int) {
        if (steps <= 0) return
        val limit = tipLimit(target, tolerance)
        MaskGrowth.grow(region, width, height, steps.coerceAtMost(EncloseFill.MAX_PIXELS),
            allowed = BooleanArray(pixels.size) { !fillable[it] && difference(pixels[it], target) <= limit })
    }

    /** How dark a pixel reads over nothing: opacity times darkness, so a line's centre is its peak. */
    internal fun darkness(pixel: Int): Int {
        val alpha = pixel ushr 24
        val luminance = (((pixel shr 16) and 0xff) * 299 + ((pixel shr 8) and 0xff) * 587 + (pixel and 0xff) * 114) / 1000
        return alpha * (255 - luminance) / 255
    }

    private fun flood(allowed: BooleanArray, width: Int, height: Int, seed: Int): BooleanArray {
        val region = BooleanArray(allowed.size)
        val stack = IntList(1024)
        region[seed] = true
        stack.add(seed)
        while (stack.size > 0) {
            val index = stack.pop()
            val x = index % width
            fun visit(next: Int) { if (allowed[next] && !region[next]) { region[next] = true; stack.add(next) } }
            if (x > 0) visit(index - 1)
            if (x < width - 1) visit(index + 1)
            if (index >= width) visit(index - width)
            if (index + width < allowed.size) visit(index + width)
        }
        return region
    }

    /**
     * Close gap: lines thickened by half the gap split the areas; every area then grows back towards
     * its lines at the same speed, and the seed's area is the fill. With [narrowAreas], fillable pixels
     * no area reached (tips thinner than the gap) join the fill when they touch only the seed's area.
     */
    private fun closedArea(fillable: BooleanArray, width: Int, height: Int, seed: Int, gap: Int, narrowAreas: Boolean): BooleanArray {
        val owner = closedAreas(fillable, width, height, gap)
        val count = fillable.size
        val own = owner[seed].takeIf { it >= 0 }
        val region = if (own == null) flood(BooleanArray(count) { fillable[it] && owner[it] < 0 }, width, height, seed)
            else BooleanArray(count) { owner[it] == own }
        if (own != null && narrowAreas) addNarrowAreas(region, fillable, owner, own, width, height)
        return region
    }

    /** The area each fillable pixel belongs to with gaps up to [gap] closed, or -1 where none reaches; 0 closes nothing. */
    internal fun closedAreas(fillable: BooleanArray, width: Int, height: Int, gap: Int): IntArray {
        val count = fillable.size
        if (gap <= 0) return IntArray(count) { -1 }.also { label(fillable, width, height, it) }
        val radius = (gap + 1) / 2
        val blocked = BooleanArray(count) { !fillable[it] }.also { MaskGrowth.grow(it, width, height, radius) }
        val owner = IntArray(count) { -1 }
        label(BooleanArray(count) { !blocked[it] }, width, height, owner)
        // Grow every area back inside the fillable pixels, one ring at a time, so neighbours meet halfway.
        var frontier = IntList(1024)
        for (index in 0 until count) if (owner[index] >= 0) frontier.add(index)
        repeat(radius + 1) {
            val next = IntList(frontier.size)
            for (at in 0 until frontier.size) {
                val index = frontier[at]
                val x = index % width
                fun reach(to: Int) { if (fillable[to] && owner[to] < 0) { owner[to] = owner[index]; next.add(to) } }
                if (x > 0) reach(index - 1)
                if (x < width - 1) reach(index + 1)
                if (index >= width) reach(index - width)
                if (index + width < count) reach(index + width)
            }
            frontier = next
        }
        return owner
    }

    private fun addNarrowAreas(region: BooleanArray, fillable: BooleanArray, owner: IntArray, own: Int, width: Int, height: Int) {
        val count = fillable.size
        val piece = IntArray(count) { -1 }
        val pieces = label(BooleanArray(count) { fillable[it] && owner[it] < 0 }, width, height, piece)
        if (pieces == 0) return
        // Per piece: bit 1, it touches the seed's area; bit 2, it touches another area.
        val touches = IntArray(pieces)
        for (index in 0 until count) {
            val id = piece[index]
            if (id < 0) continue
            val x = index % width
            fun look(other: Int) { val o = owner[other]; if (o == own) touches[id] = touches[id] or 1 else if (o >= 0) touches[id] = touches[id] or 2 }
            if (x > 0) look(index - 1)
            if (x < width - 1) look(index + 1)
            if (index >= width) look(index - width)
            if (index + width < count) look(index + width)
        }
        for (index in 0 until count) if (piece[index] >= 0 && touches[piece[index]] == 1) region[index] = true
    }

    /** Labels the 4-connected areas of [allowed] pixels into [labels] (others stay -1); returns how many. */
    private fun label(allowed: BooleanArray, width: Int, height: Int, labels: IntArray): Int {
        val count = allowed.size
        val stack = IntList(1024)
        var next = 0
        for (start in 0 until count) {
            if (!allowed[start] || labels[start] >= 0) continue
            val id = next++
            labels[start] = id
            stack.clear(); stack.add(start)
            while (stack.size > 0) {
                val index = stack.pop()
                val x = index % width
                fun visit(to: Int) { if (allowed[to] && labels[to] < 0) { labels[to] = id; stack.add(to) } }
                if (x > 0) visit(index - 1)
                if (x < width - 1) visit(index + 1)
                if (index >= width) visit(index - width)
                if (index + width < count) visit(index + width)
            }
        }
        return next
    }

    /** Grows [region] by [amount] into the pixels that are not [fillable] (the lines) only. */
    internal fun underLines(region: BooleanArray, fillable: BooleanArray, width: Int, height: Int, amount: Int) {
        if (amount <= 0) return
        MaskGrowth.grow(region, width, height, amount, allowed = BooleanArray(fillable.size) { !fillable[it] })
    }

    /** Area scaling: grows (or, negative, shrinks) [region] by [pixels] in [shape]. */
    internal fun scale(region: BooleanArray, pixels: IntArray, width: Int, height: Int, amount: Int, shape: FillExpansionShape) {
        if (amount == 0) return
        if (amount < 0) {
            val outside = BooleanArray(region.size) { !region[it] }
            if (shape == FillExpansionShape.RECTANGLE) square(outside, width, height, -amount) else MaskGrowth.grow(outside, width, height, -amount)
            for (index in region.indices) region[index] = !outside[index]
            return
        }
        when (shape) {
            FillExpansionShape.ROUND -> MaskGrowth.grow(region, width, height, amount)
            FillExpansionShape.RECTANGLE -> square(region, width, height, amount)
            FillExpansionShape.DARKEST -> toDarkest(region, pixels, width, height, amount)
        }
    }

    private fun square(mask: BooleanArray, width: Int, height: Int, steps: Int) {
        repeat(steps) {
            val before = mask.copyOf()
            for (index in before.indices) {
                if (!before[index]) continue
                val x = index % width
                val y = index / width
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx in 0 until width && ny in 0 until height) mask[ny * width + nx] = true
                }
            }
        }
    }

    /**
     * "To darkest pixel": the fill climbs into the line while each step is at least as dark as the
     * last, so it stops at the line's darkest (most opaque) pixels and never runs down the far side.
     */
    private fun toDarkest(region: BooleanArray, pixels: IntArray, width: Int, height: Int, steps: Int) {
        val count = region.size
        var frontier = IntList(1024)
        for (index in 0 until count) if (region[index]) frontier.add(index)
        repeat(steps) {
            val next = IntList(frontier.size)
            for (at in 0 until frontier.size) {
                val index = frontier[at]
                val here = darkness(pixels[index])
                val x = index % width
                fun climb(to: Int) {
                    if (!region[to] && darkness(pixels[to]) >= here && darkness(pixels[to]) > 0) { region[to] = true; next.add(to) }
                }
                if (x > 0) climb(index - 1)
                if (x < width - 1) climb(index + 1)
                if (index >= width) climb(index - width)
                if (index + width < count) climb(index + width)
            }
            if (next.size == 0) return
            frontier = next
        }
    }
}
