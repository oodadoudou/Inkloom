package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.*
import kotlin.math.floor
import kotlin.math.ceil

/**
 * Change image resolution interpolation: Smooth edges (bilinear), Hard edges (nearest
 * neighbour), Clear edges (bicubic), High accuracy (average colours) and Super resolution, which
 * enlarges with a model elsewhere and resamples as Smooth edges here.
 */
enum class PixelInterpolation { SMOOTH, HARD, CLEAR, HIGH_ACCURACY, SUPER_RESOLUTION }

/** Destination tiles are allocated only where the original sparse content can contribute. */
object PixelSurfaceResampling {
    fun convert(source: PixelTileSurfaceSnapshot, format: PixelTileFormat): PixelTileSurface {
        val output=PixelTileSurface(source.logicalWidth,source.logicalHeight,source.tileSize,pixelFormat=format)
        output.beginWrite("change pixel precision").use { write ->
            source.tileInfo.forEach { info ->
                val w=minOf(source.tileSize,source.logicalWidth-info.key.column*source.tileSize)
                val h=minOf(source.tileSize,source.logicalHeight-info.key.row*source.tileSize)
                if(format.isHighPrecision) write.editTileF16(info.key,PixelRect(0,0,w,h)) { p,stride ->
                    for(y in 0 until h) for(x in 0 until w) {
                        val color=source.linearPixelAt(info.key.column*source.tileSize+x,info.key.row*source.tileSize+y)
                        p[y*stride+x]=PackedRgbaF16.packPremultiplied(color.red,color.green,color.blue,color.alpha)
                    }
                } else write.editTile(info.key,PixelRect(0,0,w,h)) { p,stride ->
                    for(y in 0 until h) for(x in 0 until w) p[y*stride+x]=source.pixelAt(info.key.column*source.tileSize+x,info.key.row*source.tileSize+y)
                }
            }; write.commit().close()
        }; return output
    }

    fun project(source: PixelTileSurfaceSnapshot, width: Int, height: Int, turns: Int = 0,
                left: Float = 0f, top: Float = 0f, right: Float = 1f, bottom: Float = 1f): PixelTileSurface {
        val rotation = turns.mod(4)
        val rotatedWidth = if (rotation % 2 == 0) source.logicalWidth else source.logicalHeight
        val rotatedHeight = if (rotation % 2 == 0) source.logicalHeight else source.logicalWidth
        val rotated = if (rotation == 0) source else PixelTileSurface(rotatedWidth, rotatedHeight, source.tileSize, pixelFormat = source.pixelFormat).also { output ->
            output.beginWrite("rotate source").use { write ->
                source.tileInfo.forEach { info ->
                    val pixels = if (source.pixelFormat.isHighPrecision) null else source.copyTilePixels(info.key)
                    val floats = if (source.pixelFormat.isHighPrecision) source.copyTileF16(info.key) else null
                    for (y in 0 until source.tileSize) for (x in 0 until source.tileSize) {
                        val sx = info.key.column * source.tileSize + x; val sy = info.key.row * source.tileSize + y
                        val index = y * source.tileSize + x
                        val pixel = pixels?.get(index) ?: 0
                        val packed = floats?.get(index) ?: 0L
                        if (sx < source.logicalWidth && sy < source.logicalHeight && (pixel != 0 || packed != 0L)) {
                            val point = when (rotation) {
                                1 -> source.logicalHeight - 1 - sy to sx
                                2 -> source.logicalWidth - 1 - sx to source.logicalHeight - 1 - sy
                                else -> sy to source.logicalWidth - 1 - sx
                            }
                            if (floats != null) write.setLinearPixel(point.first, point.second, PackedRgbaF16.straight(packed))
                            else write.setPixel(point.first, point.second, pixel)
                        }
                    }
                }
                write.commit().close()
            }
        }.snapshot()
        val sx = width / (rotatedWidth * (right - left))
        val sy = height / (rotatedHeight * (bottom - top))
        return resample(rotated, width, height, sx, sy, -left * rotatedWidth * sx, -top * rotatedHeight * sy)
    }

    /**
     * A canvas grown or cut by whole tiles at the same scale: every tile moves as it is. A whole
     * tile is shared with [source], neither copied nor read from disk, so a big page that grows
     * takes no memory for it; only tiles the old or the new edge cuts are copied. Null when the
     * change is anything else.
     */
    internal fun shiftedByWholeTiles(source: PixelTileSurfaceSnapshot, width: Int, height: Int, scaleX: Float, scaleY: Float,
                                     offsetX: Float, offsetY: Float, targetTileSize: Int): PixelTileSurface? {
        val tile = source.tileSize
        if (scaleX != 1f || scaleY != 1f || targetTileSize != tile) return null
        if (offsetX != floor(offsetX) || offsetY != floor(offsetY)) return null
        val dx = offsetX.toInt(); val dy = offsetY.toInt()
        if (dx % tile != 0 || dy % tile != 0) return null
        val shiftColumns = dx / tile; val shiftRows = dy / tile
        fun whole(key: PixelTileKey, w: Int, h: Int) = key.column >= 0 && key.row >= 0 && (key.column + 1) * tile <= w && (key.row + 1) * tile <= h
        val shared = HashMap<PixelTileKey, TilePixels>()
        val cut = ArrayList<PixelTileInfo>()
        source.tileInfo.forEach { info ->
            val key = PixelTileKey(info.key.column + shiftColumns, info.key.row + shiftRows)
            val pixels = source.tilePixelsAt(info.key)
            if (pixels != null && info.generation >= 0L && whole(info.key, source.logicalWidth, source.logicalHeight) && whole(key, width, height)) shared[key] = pixels
            else cut += info
        }
        val output = PixelTileSurface.restoreTiles(width, height, tile, java.util.UUID.randomUUID().toString(), 1L, source.pixelFormat, shared)
        if (cut.isNotEmpty()) output.beginWrite("shift canvas").use { write ->
            cut.forEach { info ->
                val key = PixelTileKey(info.key.column + shiftColumns, info.key.row + shiftRows)
                val left = key.column * tile; val top = key.row * tile
                if (key.column < 0 || key.row < 0 || left >= width || top >= height) return@forEach
                // The part of the source tile inside the old page, clipped to the new one.
                val sourceWidth = minOf(tile, source.logicalWidth - info.key.column * tile)
                val sourceHeight = minOf(tile, source.logicalHeight - info.key.row * tile)
                val tw = minOf(sourceWidth, width - left); val th = minOf(sourceHeight, height - top)
                if (tw <= 0 || th <= 0) return@forEach
                // A tile held in another form is read through its rectangle instead.
                val area = PixelRect(info.key.column * tile, info.key.row * tile, info.key.column * tile + sourceWidth, info.key.row * tile + sourceHeight)
                if (source.pixelFormat.isHighPrecision) {
                    val whole = source.copyTileF16(info.key)
                    val pixels = whole ?: source.copyPremultipliedF16(area); val from = if (whole != null) tile else sourceWidth
                    write.editTileF16(key, PixelRect(0, 0, tw, th)) { target, stride ->
                        for (y in 0 until th) System.arraycopy(pixels, y * from, target, y * stride, tw)
                    }
                } else {
                    val whole = source.copyTilePixels(info.key)
                    val pixels = whole ?: source.copyPremultipliedPixels(area); val from = if (whole != null) tile else sourceWidth
                    write.editTile(key, PixelRect(0, 0, tw, th)) { target, stride ->
                        for (y in 0 until th) System.arraycopy(pixels, y * from, target, y * stride, tw)
                    }
                }
            }
            write.commit().close()
        }
        return output
    }

    fun resample(source: PixelTileSurfaceSnapshot, width: Int, height: Int,
                 scaleX: Float, scaleY: Float, offsetX: Float = 0f, offsetY: Float = 0f, targetTileSize: Int = source.tileSize,
                 interpolation: PixelInterpolation = PixelInterpolation.SMOOTH): PixelTileSurface {
        require(width in 1..8192 && height in 1..8192 && scaleX > 0 && scaleY > 0)
        shiftedByWholeTiles(source, width, height, scaleX, scaleY, offsetX, offsetY, targetTileSize)?.let { return it }
        if (interpolation != PixelInterpolation.SMOOTH && interpolation != PixelInterpolation.SUPER_RESOLUTION)
            return filtered(source, width, height, scaleX, scaleY, offsetX, offsetY, targetTileSize, interpolation)
        val output = PixelTileSurface(width, height, targetTileSize, pixelFormat = source.pixelFormat)
        val candidates = linkedSetOf<PixelTileKey>()
        val tile = output.tileSize
        val sourceTile = source.tileSize
        source.tileInfo.forEach { info ->
            val left = floor(info.key.column * sourceTile * scaleX + offsetX - 1).toInt().coerceIn(0, width)
            val top = floor(info.key.row * sourceTile * scaleY + offsetY - 1).toInt().coerceIn(0, height)
            val right = ceil(minOf(source.logicalWidth, (info.key.column + 1) * sourceTile) * scaleX + offsetX + 1).toInt().coerceIn(0, width)
            val bottom = ceil(minOf(source.logicalHeight, (info.key.row + 1) * sourceTile) * scaleY + offsetY + 1).toInt().coerceIn(0, height)
            if (right > left && bottom > top) for (y in top / tile..(bottom - 1) / tile) for (x in left / tile..(right - 1) / tile) candidates += PixelTileKey(x, y)
        }
        fun pixel(x: Int, y: Int) = if (x in 0 until source.logicalWidth && y in 0 until source.logicalHeight) source.pixelAt(x, y) else 0
        output.beginWrite("resample canvas").use { write ->
            candidates.forEach { key ->
                val tw = minOf(tile, width - key.column * tile); val th = minOf(tile, height - key.row * tile)
                if (source.pixelFormat.isHighPrecision) {
                    write.editTileF16(key, PixelRect(0,0,tw,th)) { pixels,stride ->
                        for(y in 0 until th) for(x in 0 until tw) {
                            val sx=(key.column*tile+x+.5f-offsetX)/scaleX-.5f; val sy=(key.row*tile+y+.5f-offsetY)/scaleY-.5f
                            val ix=floor(sx).toInt(); val iy=floor(sy).toInt(); val tx=sx-ix; val ty=sy-iy
                            val a=source.linearPixelAt(ix,iy); val b=source.linearPixelAt(ix+1,iy)
                            val c=source.linearPixelAt(ix,iy+1); val d=source.linearPixelAt(ix+1,iy+1)
                            fun channel(f:(LinearRgba)->Float)=f(a)*(1-tx)*(1-ty)+f(b)*tx*(1-ty)+f(c)*(1-tx)*ty+f(d)*tx*ty
                            pixels[y*stride+x]=PackedRgbaF16.packPremultiplied(channel{it.red},channel{it.green},channel{it.blue},channel{it.alpha})
                        }
                    }
                } else
                write.editTile(key, PixelRect(0, 0, tw, th)) { pixels, stride ->
                    for (y in 0 until th) for (x in 0 until tw) {
                        val sx = (key.column * tile + x + .5f - offsetX) / scaleX - .5f
                        val sy = (key.row * tile + y + .5f - offsetY) / scaleY - .5f
                        val ix = floor(sx).toInt(); val iy = floor(sy).toInt()
                        val tx = sx - ix; val ty = sy - iy
                        val a = pixel(ix, iy); val b = pixel(ix + 1, iy); val c = pixel(ix, iy + 1); val d = pixel(ix + 1, iy + 1)
                        fun channel(shift: Int): Int {
                            val value = ((a ushr shift and 255) * (1-tx) * (1-ty) + (b ushr shift and 255) * tx * (1-ty) +
                                (c ushr shift and 255) * (1-tx) * ty + (d ushr shift and 255) * tx * ty)
                            return kotlin.math.round(value).toInt().coerceIn(0, 255)
                        }
                        pixels[y * stride + x] = (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
                    }
                }
            }
            write.commit().close()
        }
        return output
    }

    /** One source pixel along an axis and how much it counts. */
    private class Tap(val index: Int, val weight: Float)

    /** The source pixels destination pixel [dest] reads along one axis, and their weights. */
    private fun taps(dest: Int, scale: Float, offset: Float, size: Int, kind: PixelInterpolation): List<Tap> {
        val taps = when (kind) {
            PixelInterpolation.HARD -> listOf(Tap(floor((dest + .5f - offset) / scale).toInt(), 1f))
            PixelInterpolation.CLEAR -> {
                val at = (dest + .5f - offset) / scale - .5f
                val first = floor(at).toInt()
                (-1..2).map { k -> Tap(first + k, cubic(first + k - at)) }
            }
            else -> {
                // The destination pixel's footprint in the source, each source pixel counted by how much of it lies inside.
                val from = (dest - offset) / scale
                val to = (dest + 1 - offset) / scale
                (floor(from).toInt() until ceil(to).toInt()).map { i -> Tap(i, (minOf(to, i + 1f) - maxOf(from, i.toFloat())) / (to - from)) }
            }
        }
        return taps.filter { it.index in 0 until size && it.weight != 0f }
    }

    /** Catmull-Rom's cubic, the usual bicubic kernel. */
    private fun cubic(distance: Float): Float {
        val x = kotlin.math.abs(distance)
        return when {
            x <= 1f -> 1.5f * x * x * x - 2.5f * x * x + 1f
            x < 2f -> -.5f * x * x * x + 2.5f * x * x - 4f * x + 2f
            else -> 0f
        }
    }

    private fun filtered(source: PixelTileSurfaceSnapshot, width: Int, height: Int, scaleX: Float, scaleY: Float,
                         offsetX: Float, offsetY: Float, targetTileSize: Int, kind: PixelInterpolation): PixelTileSurface {
        val output = PixelTileSurface(width, height, targetTileSize, pixelFormat = source.pixelFormat)
        val tile = output.tileSize
        val sourceTile = source.tileSize
        // Bicubic reaches two source pixels past its centre.
        val reachX = if (kind == PixelInterpolation.CLEAR) 2f * scaleX + 1f else 1f
        val reachY = if (kind == PixelInterpolation.CLEAR) 2f * scaleY + 1f else 1f
        val candidates = linkedSetOf<PixelTileKey>()
        source.tileInfo.forEach { info ->
            val left = floor(info.key.column * sourceTile * scaleX + offsetX - reachX).toInt().coerceIn(0, width)
            val top = floor(info.key.row * sourceTile * scaleY + offsetY - reachY).toInt().coerceIn(0, height)
            val right = ceil(minOf(source.logicalWidth, (info.key.column + 1) * sourceTile) * scaleX + offsetX + reachX).toInt().coerceIn(0, width)
            val bottom = ceil(minOf(source.logicalHeight, (info.key.row + 1) * sourceTile) * scaleY + offsetY + reachY).toInt().coerceIn(0, height)
            if (right > left && bottom > top) for (y in top / tile..(bottom - 1) / tile) for (x in left / tile..(right - 1) / tile) candidates += PixelTileKey(x, y)
        }
        val high = source.pixelFormat.isHighPrecision
        output.beginWrite("resample canvas").use { write ->
            candidates.forEach { key ->
                val tw = minOf(tile, width - key.column * tile); val th = minOf(tile, height - key.row * tile)
                val columns = Array(tw) { taps(key.column * tile + it, scaleX, offsetX, source.logicalWidth, kind) }
                val rows = Array(th) { taps(key.row * tile + it, scaleY, offsetY, source.logicalHeight, kind) }
                // Premultiplied channels, summed with the taps' weights; a bicubic overshoot is clamped back.
                fun sample(x: Int, y: Int): FloatArray {
                    val sum = FloatArray(4)
                    rows[y].forEach { row -> columns[x].forEach { column ->
                        val w = row.weight * column.weight
                        if (high) {
                            val c = source.linearPixelAt(column.index, row.index)
                            sum[0] += c.red * w; sum[1] += c.green * w; sum[2] += c.blue * w; sum[3] += c.alpha * w
                        } else {
                            val p = source.pixelAt(column.index, row.index)
                            sum[0] += (p ushr 16 and 255) * w; sum[1] += (p ushr 8 and 255) * w; sum[2] += (p and 255) * w; sum[3] += (p ushr 24 and 255) * w
                        }
                    } }
                    val top = if (high) 1f else 255f
                    sum[3] = sum[3].coerceIn(0f, top)
                    for (c in 0..2) sum[c] = sum[c].coerceIn(0f, sum[3])
                    return sum
                }
                if (high) write.editTileF16(key, PixelRect(0, 0, tw, th)) { pixels, stride ->
                    for (y in 0 until th) for (x in 0 until tw) {
                        val c = sample(x, y)
                        pixels[y * stride + x] = PackedRgbaF16.packPremultiplied(c[0], c[1], c[2], c[3])
                    }
                } else write.editTile(key, PixelRect(0, 0, tw, th)) { pixels, stride ->
                    for (y in 0 until th) for (x in 0 until tw) {
                        val c = sample(x, y)
                        fun byte(v: Float) = kotlin.math.round(v).toInt().coerceIn(0, 255)
                        pixels[y * stride + x] = (byte(c[3]) shl 24) or (byte(c[0]) shl 16) or (byte(c[1]) shl 8) or byte(c[2])
                    }
                }
            }
            write.commit().close()
        }
        return output
    }
}
