package app.inkloom.engine.v5.tools

import app.inkloom.document.LiquifyMode
import app.inkloom.engine.v5.surface.PixelRect
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * Sparse two-channel forward-displacement field, with isolated copies for cancelable contacts.
 *
 * The field is deliberately independent of Android Bitmap/Canvas. Nodes are stored at a bounded
 * document-pixel spacing and interpolated for preview. Missing tiles are the identity transform.
 */
internal class SparseDisplacementField(
    private val logicalWidth: Int,
    private val logicalHeight: Int,
    val nodeSpacing: Int = DEFAULT_NODE_SPACING,
    private val tileNodes: Int = DEFAULT_TILE_NODES,
) {
    init {
        require(logicalWidth > 0 && logicalHeight > 0)
        require(nodeSpacing in 1..16)
        require(tileNodes in 8..128)
    }

    private val tiles = PrimitiveTileMap()
    private var stamps = 0
    private var maximumDisplacement = 0f

    val tileCount: Int get() = tiles.size
    val retainedByteSize: Long get() = tiles.size.toLong() * tileNodes * tileNodes * 2 * Float.SIZE_BYTES
    val processedStampCount: Int get() = stamps

    /** Copy only allocated field tiles at pen-down; no whole-canvas allocation or per-MOVE copy. */
    fun copy(): SparseDisplacementField = SparseDisplacementField(logicalWidth, logicalHeight, nodeSpacing, tileNodes).also { result ->
        tiles.forEach { key, value -> result.tiles.getOrPut(key) { value.copyOf() } }
        result.stamps = stamps
        result.maximumDisplacement = maximumDisplacement
    }

    /**
     * Appends only this input segment and returns the union of its old/new output extent. The modes that
     * work without moving do so by the way covered and by [seconds], the time it took: the same stroke
     * gives the same result whatever the pen's report rate and the screen's frame rate.
     */
    fun appendSegment(
        previousX: Float,
        previousY: Float,
        currentX: Float,
        currentY: Float,
        radius: Float,
        strength: Float,
        hardness: Float,
        mode: LiquifyMode,
        distortion: Float = 0f,
        seconds: Float = STILL_DAB_SECONDS,
    ): PixelRect? {
        if (radius <= .25f || strength <= 0f) return null
        val dx = currentX - previousX
        val dy = currentY - previousY
        val moving = mode in MOVING_MODES
        val distance = hypot(dx, dy)
        if (moving && distance <= .01f) return null
        // A hard brush has a steep rim: its stamps stay well inside that rim, or the picture folds over there.
        val rim = 1f - hardness.coerceIn(0f, 1f) * MAX_HARD_SHARE
        val step = (radius * minOf(STAMP_SPACING_FACTOR, rim / 2f)).coerceAtLeast(nodeSpacing.toFloat())
        val count = ceil(distance / step).toInt().coerceAtLeast(1)
        val dabs = if (moving) 1f else (seconds.coerceAtLeast(0f) / STILL_DAB_SECONDS + distance / radius * DABS_PER_RADIUS) / count
        if (dabs <= 0f) return null
        var dirty: PixelRect? = null
        for (index in 1..count) {
            val t = index / count.toFloat()
            val priorT = (index - 1) / count.toFloat()
            val centerX = previousX + dx * t
            val centerY = previousY + dy * t
            val stampDx = dx * (t - priorT)
            val stampDy = dy * (t - priorT)
            val changed = stamp(
                centerX,
                centerY,
                stampDx,
                stampDy,
                radius,
                strength.coerceIn(0f, 1f),
                hardness.coerceIn(0f, 1f),
                mode,
                distortion.coerceIn(0f, 1f),
                dabs,
            )
            if (changed != null) dirty = dirty?.union(changed) ?: changed
            stamps++
        }
        return dirty
    }

    fun displacementAt(x: Float, y: Float): Pair<Float, Float> {
        val output = FloatArray(2)
        writeDisplacementAt(x, y, output, 0)
        return output[0] to output[1]
    }

    private fun writeDisplacementAt(x: Float, y: Float, output: FloatArray, offset: Int) {
        require(offset >= 0 && offset + 1 < output.size)
        if (!x.isFinite() || !y.isFinite()) {
            output[offset] = 0f
            output[offset + 1] = 0f
            return
        }
        val gx = (x / nodeSpacing).coerceIn(0f, maxGridX().toFloat())
        val gy = (y / nodeSpacing).coerceIn(0f, maxGridY().toFloat())
        val x0 = floor(gx).toInt()
        val y0 = floor(gy).toInt()
        val x1 = (x0 + 1).coerceAtMost(maxGridX())
        val y1 = (y0 + 1).coerceAtMost(maxGridY())
        val tx = gx - x0
        val ty = gy - y0
        val p00x = nodeComponent(x0, y0, 0)
        val p00y = nodeComponent(x0, y0, 1)
        val p10x = nodeComponent(x1, y0, 0)
        val p10y = nodeComponent(x1, y0, 1)
        val p01x = nodeComponent(x0, y1, 0)
        val p01y = nodeComponent(x0, y1, 1)
        val p11x = nodeComponent(x1, y1, 0)
        val p11y = nodeComponent(x1, y1, 1)
        val topX = p00x + (p10x - p00x) * tx
        val topY = p00y + (p10y - p00y) * tx
        val bottomX = p01x + (p11x - p01x) * tx
        val bottomY = p01y + (p11y - p01y) * tx
        output[offset] = topX + (bottomX - topX) * ty
        output[offset + 1] = topY + (bottomY - topY) * ty
    }

    /**
     * The grid cells whose moved corners reach into [output], as a range of node indices; null when
     * none does. What lies in [output] now may have been pushed there from far away.
     */
    fun sourceCells(output: PixelRect): PixelRect? {
        if (output.isEmpty) return null
        val reach = maximumDisplacement + nodeSpacing
        val lastX = (logicalWidth + nodeSpacing - 1) / nodeSpacing
        val lastY = (logicalHeight + nodeSpacing - 1) / nodeSpacing
        val left = floor((output.left - reach) / nodeSpacing).toInt().coerceIn(0, lastX)
        val right = ceil((output.right + reach) / nodeSpacing).toInt().coerceIn(0, lastX)
        val top = floor((output.top - reach) / nodeSpacing).toInt().coerceIn(0, lastY)
        val bottom = ceil((output.bottom + reach) / nodeSpacing).toInt().coerceIn(0, lastY)
        val count = right - left + 1
        var above = FloatArray(count * 2)
        var row = FloatArray(count * 2)
        writeNodeRow(top, left, right, above)
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        for (gridY in top + 1..bottom) {
            writeNodeRow(gridY, left, right, row)
            for (index in 0 until count - 1) {
                val at = index * 2
                val x0 = minOf(minOf(above[at], above[at + 2]), minOf(row[at], row[at + 2]))
                val x1 = maxOf(maxOf(above[at], above[at + 2]), maxOf(row[at], row[at + 2]))
                val y0 = minOf(minOf(above[at + 1], above[at + 3]), minOf(row[at + 1], row[at + 3]))
                val y1 = maxOf(maxOf(above[at + 1], above[at + 3]), maxOf(row[at + 1], row[at + 3]))
                if (x1 <= output.left || x0 >= output.right || y1 <= output.top || y0 >= output.bottom) continue
                minX = minOf(minX, left + index)
                maxX = maxOf(maxX, left + index + 1)
                minY = minOf(minY, gridY - 1)
                maxY = maxOf(maxY, gridY)
            }
            val swap = above
            above = row
            row = swap
        }
        return if (maxX < minX) null else PixelRect(minX, minY, maxX, maxY)
    }

    /** The shortest side of the [cells] as they lie now, as a share of its first length: how far the picture shrank. */
    fun shortestSide(cells: PixelRect): Float {
        val count = cells.width + 1
        var above = FloatArray(count * 2)
        var row = FloatArray(count * 2)
        var shortest = Float.MAX_VALUE
        for (gridY in cells.top..cells.bottom) {
            writeNodeRow(gridY, cells.left, cells.right, row)
            for (index in 0 until count) {
                val at = index * 2
                if (index > 0) shortest = minOf(shortest, hypot(row[at] - row[at - 2], row[at + 1] - row[at - 1]))
                if (gridY > cells.top) shortest = minOf(shortest, hypot(row[at] - above[at], row[at + 1] - above[at + 1]))
            }
            val swap = above
            above = row
            row = swap
        }
        return shortest / nodeSpacing
    }

    /** Where the nodes [left]..[right] of row [gridY] have moved to, as x, y pairs from [offset] on. */
    fun writeNodeRow(gridY: Int, left: Int, right: Int, output: FloatArray, offset: Int = 0) {
        val nodeY = gridY.coerceAtMost(maxGridY())
        var index = offset
        for (gridX in left..right) {
            val nodeX = gridX.coerceAtMost(maxGridX())
            val tile = tiles[tileKey(nodeX, nodeY)]
            val at = ((nodeY % tileNodes) * tileNodes + nodeX % tileNodes) * 2
            output[index++] = gridX * nodeSpacing + (tile?.get(at) ?: 0f)
            output[index++] = gridY * nodeSpacing + (tile?.get(at + 1) ?: 0f)
        }
    }

    private fun stamp(
        centerX: Float,
        centerY: Float,
        deltaX: Float,
        deltaY: Float,
        radius: Float,
        strength: Float,
        hardness: Float,
        mode: LiquifyMode,
        distortion: Float,
        /** How many dabs of a still mode this one stands for. */
        dabs: Float,
    ): PixelRect? {
        // Full force in the middle, as far out as the brush is hard, then a bell down to the rim. The
        // rim never closes up entirely: a step there would tear the picture.
        val hard = hardness * MAX_HARD_SHARE
        val deltaLength = hypot(deltaX, deltaY).coerceAtLeast(.0001f)
        val tangentX = deltaX / deltaLength
        val tangentY = deltaY / deltaLength
        var left = logicalWidth.toFloat()
        var top = logicalHeight.toFloat()
        var right = 0f
        var bottom = 0f
        var changed = false
        forEachNodeNear(centerX, centerY, radius) { gridX, gridY ->
            val sourceX = (gridX * nodeSpacing).toFloat().coerceAtMost(logicalWidth - 1f)
            val sourceY = (gridY * nodeSpacing).toFloat().coerceAtMost(logicalHeight - 1f)
            val oldX = nodeComponent(gridX, gridY, 0)
            val oldY = nodeComponent(gridX, gridY, 1)
            val deformedX = sourceX + oldX
            val deformedY = sourceY + oldY
            val relativeX = deformedX - centerX
            val relativeY = deformedY - centerY
            val distance = hypot(relativeX, relativeY)
            if (distance >= radius) return@forEachNodeNear
            val falloff = BlendDab.bell((distance / radius - hard) / (1f - hard)) * strength
            if (falloff <= .0001f) return@forEachNodeNear
            var nextX: Float
            var nextY: Float
            when (mode) {
                LiquifyMode.PUSH -> {
                    nextX = oldX + deltaX * falloff
                    nextY = oldY + deltaY * falloff
                }
                LiquifyMode.PUSH_LEFT, LiquifyMode.PUSH_RIGHT -> {
                    val direction = if (mode == LiquifyMode.PUSH_LEFT) 1f else -1f
                    nextX = oldX - deltaY * falloff * direction
                    nextY = oldY + deltaX * falloff * direction
                }
                LiquifyMode.TWIRL_CLOCKWISE, LiquifyMode.TWIRL_COUNTERCLOCKWISE -> {
                    val direction = if (mode == LiquifyMode.TWIRL_CLOCKWISE) 1f else -1f
                    val angle = direction * falloff * .28f * dabs
                    val cosine = cos(angle)
                    val sine = sin(angle)
                    val targetX = centerX + relativeX * cosine - relativeY * sine
                    val targetY = centerY + relativeX * sine + relativeY * cosine
                    nextX = targetX - sourceX
                    nextY = targetY - sourceY
                }
                LiquifyMode.PINCH, LiquifyMode.EXPAND -> {
                    val scale = (if (mode == LiquifyMode.PINCH) 1f - falloff * .12f else 1f + falloff * .12f).pow(dabs)
                    nextX = centerX + relativeX * scale - sourceX
                    nextY = centerY + relativeY * scale - sourceY
                }
                LiquifyMode.CRYSTALS -> {
                    val sector = (Math.PI / 8.0).toFloat()
                    val shard = (atan2(relativeY, relativeX) / sector).toInt() * sector
                    val push = radius * .13f * falloff * dabs
                    nextX = oldX + cos(shard) * push
                    nextY = oldY + sin(shard) * push
                }
                LiquifyMode.EDGE -> {
                    val perpendicular = relativeX * -tangentY + relativeY * tangentX
                    nextX = oldX + tangentY * perpendicular * falloff
                    nextY = oldY - tangentX * perpendicular * falloff
                }
                LiquifyMode.RECONSTRUCT -> {
                    val retain = (1f - falloff).coerceIn(0f, 1f).pow(dabs)
                    nextX = oldX * retain
                    nextY = oldY * retain
                }
            }
            if (distortion > 0f && mode != LiquifyMode.RECONSTRUCT) {
                // Smooth document-anchored perturbation; no random values per MOVE or per frame.
                // The effect is bounded by radius and follows the same selection/undo pipeline.
                val amount = distortion * radius * .025f * falloff * dabs
                nextX += sin(sourceX * .071f + sourceY * .047f) * amount
                nextY += sin(sourceX * -.039f + sourceY * .083f) * amount
            }
            if (kotlin.math.abs(nextX - oldX) < EPSILON &&
                kotlin.math.abs(nextY - oldY) < EPSILON
            ) return@forEachNodeNear
            setNode(gridX, gridY, nextX, nextY)
            maximumDisplacement = maxOf(maximumDisplacement, hypot(nextX, nextY))
            left = minOf(left, sourceX + minOf(oldX, nextX))
            top = minOf(top, sourceY + minOf(oldY, nextY))
            right = maxOf(right, sourceX + maxOf(oldX, nextX))
            bottom = maxOf(bottom, sourceY + maxOf(oldY, nextY))
            // The cells around this node change shape with it, however far they are stretched.
            for (nearY in gridY - 1..gridY + 1) for (nearX in gridX - 1..gridX + 1) {
                val x = nearX.coerceIn(0, maxGridX())
                val y = nearY.coerceIn(0, maxGridY())
                val movedX = x * nodeSpacing + nodeComponent(x, y, 0)
                val movedY = y * nodeSpacing + nodeComponent(x, y, 1)
                left = minOf(left, movedX)
                top = minOf(top, movedY)
                right = maxOf(right, movedX)
                bottom = maxOf(bottom, movedY)
            }
            changed = true
        }
        if (!changed) return null
        val pad = 2
        return PixelRect(
            (floor(left).toInt() - pad).coerceIn(0, logicalWidth),
            (floor(top).toInt() - pad).coerceIn(0, logicalHeight),
            (ceil(right).toInt() + pad + 1).coerceIn(0, logicalWidth),
            (ceil(bottom).toInt() + pad + 1).coerceIn(0, logicalHeight),
        )
    }

    /**
     * Every node that may lie within [radius] of ([centerX], [centerY]) by now. The brush may have
     * brought it there from far away, so each tile is searched as far round as its nodes have moved.
     */
    private inline fun forEachNodeNear(centerX: Float, centerY: Float, radius: Float, visit: (gridX: Int, gridY: Int) -> Unit) {
        val tilePixels = tileNodes * nodeSpacing
        val reach = radius + maximumDisplacement
        val firstColumn = floor((centerX - reach) / tilePixels).toInt().coerceIn(0, maxGridX() / tileNodes)
        val lastColumn = floor((centerX + reach) / tilePixels + 1f).toInt().coerceIn(0, maxGridX() / tileNodes)
        val firstRow = floor((centerY - reach) / tilePixels).toInt().coerceIn(0, maxGridY() / tileNodes)
        val lastRow = floor((centerY + reach) / tilePixels + 1f).toInt().coerceIn(0, maxGridY() / tileNodes)
        for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
            val around = radius + (tiles[tileKey(column * tileNodes, row * tileNodes)]?.last() ?: 0f)
            val left = maxOf(column * tileNodes, floor((centerX - around) / nodeSpacing).toInt())
            val right = minOf(column * tileNodes + tileNodes - 1, maxGridX(), ceil((centerX + around) / nodeSpacing).toInt())
            val top = maxOf(row * tileNodes, floor((centerY - around) / nodeSpacing).toInt())
            val bottom = minOf(row * tileNodes + tileNodes - 1, maxGridY(), ceil((centerY + around) / nodeSpacing).toInt())
            for (gridY in top..bottom) for (gridX in left..right) visit(gridX, gridY)
        }
    }

    private fun nodeComponent(gridX: Int, gridY: Int, component: Int): Float {
        val tile = tiles[tileKey(gridX, gridY)] ?: return 0f
        return tile[((gridY % tileNodes) * tileNodes + gridX % tileNodes) * 2 + component]
    }

    private fun setNode(gridX: Int, gridY: Int, x: Float, y: Float) {
        val key = tileKey(gridX, gridY)
        // Each node's x and y, then how far any of them has moved.
        val tile = tiles.getOrPut(key) { FloatArray(tileNodes * tileNodes * 2 + 1) }
        val index = ((gridY % tileNodes) * tileNodes + gridX % tileNodes) * 2
        tile[index] = if (kotlin.math.abs(x) < EPSILON) 0f else x
        tile[index + 1] = if (kotlin.math.abs(y) < EPSILON) 0f else y
        tile[tile.size - 1] = maxOf(tile[tile.size - 1], hypot(x, y))
    }

    private fun tileKey(gridX: Int, gridY: Int): Long =
        (gridY / tileNodes).toLong() shl 32 or (gridX / tileNodes).toLong().and(0xffffffffL)

    /** Gesture-local primitive map; avoids boxing thousands of lookup keys per input frame. */
    private class PrimitiveTileMap {
        private var keys = LongArray(16) { EMPTY }
        private var values = arrayOfNulls<FloatArray>(16)
        var size: Int = 0
            private set

        fun forEach(action: (Long, FloatArray) -> Unit) {
            keys.indices.forEach { index ->
                if (keys[index] != EMPTY) action(keys[index], requireNotNull(values[index]))
            }
        }

        operator fun get(key: Long): FloatArray? {
            var slot = slot(key, keys.size)
            while (true) {
                val stored = keys[slot]
                if (stored == EMPTY) return null
                if (stored == key) return values[slot]
                slot = (slot + 1) and (keys.size - 1)
            }
        }

        fun getOrPut(key: Long, create: () -> FloatArray): FloatArray {
            get(key)?.let { return it }
            if ((size + 1) * 10 >= keys.size * 7) resize(keys.size * 2)
            var slot = slot(key, keys.size)
            while (keys[slot] != EMPTY) slot = (slot + 1) and (keys.size - 1)
            return create().also {
                keys[slot] = key
                values[slot] = it
                size++
            }
        }

        private fun resize(capacity: Int) {
            val oldKeys = keys
            val oldValues = values
            keys = LongArray(capacity) { EMPTY }
            values = arrayOfNulls(capacity)
            oldKeys.indices.forEach { index ->
                val key = oldKeys[index]
                if (key == EMPTY) return@forEach
                var slot = slot(key, capacity)
                while (keys[slot] != EMPTY) slot = (slot + 1) and (capacity - 1)
                keys[slot] = key
                values[slot] = oldValues[index]
            }
        }

        private fun slot(key: Long, capacity: Int): Int {
            var mixed = key xor (key ushr 33)
            mixed *= -49064778989728563L
            mixed = mixed xor (mixed ushr 33)
            return mixed.toInt() and (capacity - 1)
        }

        private companion object { const val EMPTY = Long.MIN_VALUE }
    }

    private fun maxGridX(): Int = ceil((logicalWidth - 1) / nodeSpacing.toFloat()).toInt()
    private fun maxGridY(): Int = ceil((logicalHeight - 1) / nodeSpacing.toFloat()).toInt()

    private companion object {
        /** The hardest brush still falls off over the rest of its radius. */
        const val MAX_HARD_SHARE = .85f
        // Fine enough for a brush of a dozen pixels; the presentation mesh samples between nodes.
        const val DEFAULT_NODE_SPACING = 6
        const val DEFAULT_TILE_NODES = 64
        const val STAMP_SPACING_FACTOR = .12f
        /** A still mode's dab: one for as long as the brush rests ... */
        const val STILL_DAB_SECONDS = .04f
        /** ... and this many over a way as long as its radius. */
        const val DABS_PER_RADIUS = 1.5f
        const val EPSILON = .0001f
        val MOVING_MODES = setOf(
            LiquifyMode.PUSH,
            LiquifyMode.PUSH_LEFT,
            LiquifyMode.PUSH_RIGHT,
            LiquifyMode.EDGE,
        )
    }
}
