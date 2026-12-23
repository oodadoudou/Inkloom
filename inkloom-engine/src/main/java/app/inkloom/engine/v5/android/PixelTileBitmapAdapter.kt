package app.inkloom.engine.v5.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Paint
import android.graphics.Rect
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileWriteTransaction
import app.inkloom.engine.v5.tools.NativeRasterOps
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor

/** Android interop at the edge of the platform-independent sparse pixel engine. */
object PixelTileBitmapAdapter {
    /** Rows per band when a large region is copied to or from a bitmap. */
    private const val RENDER_BAND_ROWS = 128

    fun import(bitmap: Bitmap, tileSize: Int = PixelTileSurface.DEFAULT_TILE_SIZE): PixelTileSurface {
        require(!bitmap.isRecycled) { "Bitmap has been recycled" }
        if (bitmap.config == Bitmap.Config.RGBA_F16) return importF16(bitmap, tileSize)
        val surface = PixelTileSurface(bitmap.width, bitmap.height, tileSize)
        surface.beginWrite("external bitmap import").use { write ->
            writeRows(write, bitmap, top = 0, rows = bitmap.height, tileSize = tileSize)
            write.commit().close()
        }
        return surface
    }

    /**
     * Writes the first [rows] rows of [bitmap] into an RGBA8 surface as its rows from [top] on,
     * across its whole width: a large image goes in a band at a time, without a page-sized bitmap.
     * [top] is on a tile boundary; fully transparent tiles are left out.
     */
    fun writeRows(write: PixelTileWriteTransaction, bitmap: Bitmap, top: Int, rows: Int, tileSize: Int) {
        require(top % tileSize == 0) { "A band starts on a tile row" }
        require(rows in 0..bitmap.height) { "A band has at most the bitmap's rows" }
        val source = IntArray(tileSize * tileSize)
        val columns = (bitmap.width + tileSize - 1) / tileSize
        val tileRows = (rows + tileSize - 1) / tileSize
        for (row in 0 until tileRows) for (column in 0 until columns) {
            val left = column * tileSize
            val bandTop = row * tileSize
            val width = minOf(tileSize, bitmap.width - left)
            val height = minOf(tileSize, rows - bandTop)
            source.fill(0)
            bitmap.getPixels(source, 0, tileSize, left, bandTop, width, height)
            var hasContent = false
            for (y in 0 until height) for (x in 0 until width) {
                val index = y * tileSize + x
                source[index] = premultiply(source[index]).also { color ->
                    if (color ushr 24 != 0) hasContent = true
                }
            }
            if (hasContent) {
                write.editTile(
                    PixelTileKey(column, (top + bandTop) / tileSize),
                    PixelRect(0, 0, width, height),
                ) { pixels, _ -> source.copyInto(pixels) }
            }
        }
    }

    /** Materializes only [source] into the requested output size; the logical full page is not allocated. */
    fun render(
        snapshot: PixelTileSurfaceSnapshot,
        source: PixelRect = PixelRect(0, 0, snapshot.logicalWidth, snapshot.logicalHeight),
        targetWidth: Int = source.width,
        targetHeight: Int = source.height,
        conversionScratch: IntArray? = null,
    ): Bitmap {
        val clipped = source.intersect(PixelRect(0, 0, snapshot.logicalWidth, snapshot.logicalHeight))
        require(!clipped.isEmpty) { "Source rectangle does not intersect the surface" }
        require(targetWidth > 0 && targetHeight > 0) { "Target dimensions must be positive" }
        return when (snapshot.pixelFormat) {
            PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> renderRgba8(
                snapshot,
                clipped,
                targetWidth,
                targetHeight,
                conversionScratch,
            )
            PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 -> renderF16(
                snapshot,
                clipped,
                targetWidth,
                targetHeight,
            )
        }
    }

    /**
     * One tile at 1/2^[level] of its resolution, each pixel the mean of the ones it stands for
     * ([bounds]: the tile's part on the page). Null for a tile that is not RGBA8 or not there.
     */
    fun renderReduced(snapshot: PixelTileSurfaceSnapshot, key: PixelTileKey, bounds: PixelRect, level: Int): Bitmap? {
        if (snapshot.pixelFormat != PixelTileFormat.PREMULTIPLIED_SRGB_8888) return null
        val width = (bounds.width + (1 shl level) - 1) shr level
        val height = (bounds.height + (1 shl level) - 1) shr level
        val output = snapshot.readRgba8Tile(key) { reduced(it, snapshot.tileSize, bounds.width, bounds.height, level) } ?: return null
        if (!NativeRasterOps.unpremultiplyInPlace(output)) for (index in output.indices) output[index] = unpremultiply(output[index])
        return Bitmap.createBitmap(output, width, height, Bitmap.Config.ARGB_8888)
    }

    /** The [width] x [height] pixels at the start of [source] averaged in squares of 2^[level]; premultiplied in and out. */
    internal fun reduced(source: IntArray, stride: Int, width: Int, height: Int, level: Int): IntArray {
        val side = 1 shl level
        val columns = (width + side - 1) shr level
        val rows = (height + side - 1) shr level
        val output = IntArray(columns * rows)
        for (row in 0 until rows) {
            val top = row shl level
            val bottom = minOf(top + side, height)
            for (column in 0 until columns) {
                val left = column shl level
                val right = minOf(left + side, width)
                // Two channels to an Int: 64 pixels of 255 fit their 16 bits.
                var alphaGreen = 0
                var redBlue = 0
                for (y in top until bottom) {
                    val line = y * stride
                    for (x in left until right) {
                        val pixel = source[line + x]
                        alphaGreen += (pixel ushr 8) and 0x00ff00ff
                        redBlue += pixel and 0x00ff00ff
                    }
                }
                val count = (bottom - top) * (right - left)
                val half = count / 2
                output[row * columns + column] =
                    ((((alphaGreen ushr 16) + half) / count) shl 24) or ((((redBlue ushr 16) + half) / count) shl 16) or
                        ((((alphaGreen and 0xffff) + half) / count) shl 8) or (((redBlue and 0xffff) + half) / count)
            }
        }
        return output
    }

    private fun renderRgba8(
        snapshot: PixelTileSurfaceSnapshot,
        clipped: PixelRect,
        targetWidth: Int,
        targetHeight: Int,
        conversionScratch: IntArray?,
    ): Bitmap {
        if (conversionScratch == null && clipped.width == targetWidth && clipped.height == targetHeight &&
            clipped.height > RENDER_BAND_ROWS) return renderRgba8InBands(snapshot, clipped)
        val output = if (clipped.width == targetWidth && clipped.height == targetHeight) {
            if (conversionScratch != null) {
                snapshot.copyPremultipliedPixels(clipped, conversionScratch)
                conversionScratch
            } else {
                snapshot.copyPremultipliedPixels(clipped)
            }
        } else {
            IntArray(Math.multiplyExact(targetWidth, targetHeight)).also { scaled ->
                val scaleX = clipped.width.toFloat() / targetWidth
                val scaleY = clipped.height.toFloat() / targetHeight
                for (targetY in 0 until targetHeight) {
                    val sourceY = (clipped.top + floor((targetY + .5f) * scaleY).toInt())
                        .coerceIn(clipped.top, clipped.bottom - 1)
                    for (targetX in 0 until targetWidth) {
                        val sourceX = (clipped.left + floor((targetX + .5f) * scaleX).toInt())
                            .coerceIn(clipped.left, clipped.right - 1)
                        scaled[targetY * targetWidth + targetX] = snapshot.pixelAt(sourceX, sourceY)
                    }
                }
            }
        }
        if (!NativeRasterOps.unpremultiplyInPlace(output)) {
            var outputIndex = 0
            while (outputIndex < output.size) {
                output[outputIndex] = unpremultiply(output[outputIndex])
                outputIndex++
            }
        }
        return Bitmap.createBitmap(output, targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
    }

    /** A 1:1 copy a band of rows at a time: a page-sized region never needs a page-sized array. */
    private fun renderRgba8InBands(snapshot: PixelTileSurfaceSnapshot, clipped: PixelRect): Bitmap {
        val width = clipped.width
        val bitmap = Bitmap.createBitmap(width, clipped.height, Bitmap.Config.ARGB_8888)
        val band = IntArray(width * RENDER_BAND_ROWS)
        var top = clipped.top
        while (top < clipped.bottom) {
            val rows = minOf(RENDER_BAND_ROWS, clipped.bottom - top)
            val pixels = if (rows == RENDER_BAND_ROWS) band else IntArray(width * rows)
            snapshot.copyPremultipliedPixels(PixelRect(clipped.left, top, clipped.right, top + rows), pixels)
            if (!NativeRasterOps.unpremultiplyInPlace(pixels)) {
                for (index in pixels.indices) pixels[index] = unpremultiply(pixels[index])
            }
            bitmap.setPixels(pixels, 0, width, 0, top - clipped.top, width, rows)
            top += rows
        }
        return bitmap
    }

    private fun renderF16(
        snapshot: PixelTileSurfaceSnapshot,
        clipped: PixelRect,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap {
        val output = if (clipped.width == targetWidth && clipped.height == targetHeight) {
            snapshot.copyPremultipliedF16(clipped)
        } else {
            LongArray(Math.multiplyExact(targetWidth, targetHeight)).also { scaled ->
                val scaleX = clipped.width.toFloat() / targetWidth
                val scaleY = clipped.height.toFloat() / targetHeight
                for (targetY in 0 until targetHeight) {
                    val sourceY = (clipped.top + floor((targetY + .5f) * scaleY).toInt())
                        .coerceIn(clipped.top, clipped.bottom - 1)
                    for (targetX in 0 until targetWidth) {
                        val sourceX = (clipped.left + floor((targetX + .5f) * scaleX).toInt())
                            .coerceIn(clipped.left, clipped.right - 1)
                        val color = snapshot.linearPixelAt(sourceX, sourceY)
                        scaled[targetY * targetWidth + targetX] =
                            app.inkloom.engine.v5.surface.PackedRgbaF16.packPremultiplied(
                                color.red,
                                color.green,
                                color.blue,
                                color.alpha,
                            )
                    }
                }
            }
        }
        return createLinearF16Bitmap(targetWidth, targetHeight).also { bitmap ->
            bitmap.copyPixelsFromBuffer(f16Buffer(output))
        }
    }

    private fun importF16(bitmap: Bitmap, tileSize: Int): PixelTileSurface {
        val surface = PixelTileSurface(
            logicalWidth = bitmap.width,
            logicalHeight = bitmap.height,
            tileSize = tileSize,
            pixelFormat = PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16,
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        surface.beginWrite("linear F16 raster import").use { write ->
            val columns = (bitmap.width + tileSize - 1) / tileSize
            val rows = (bitmap.height + tileSize - 1) / tileSize
            for (row in 0 until rows) for (column in 0 until columns) {
                val left = column * tileSize
                val top = row * tileSize
                val width = minOf(tileSize, bitmap.width - left)
                val height = minOf(tileSize, bitmap.height - top)
                val converted = createLinearF16Bitmap(width, height)
                val packed = try {
                    Canvas(converted).drawBitmap(
                        bitmap,
                        Rect(left, top, left + width, top + height),
                        Rect(0, 0, width, height),
                        paint,
                    )
                    val raw = ByteBuffer.allocateDirect(width * height * Long.SIZE_BYTES)
                        .order(ByteOrder.nativeOrder())
                    converted.copyPixelsToBuffer(raw)
                    raw.rewind()
                    LongArray(width * height) { readPackedF16(raw) }
                } finally {
                    converted.recycle()
                }
                if (packed.any { (it ushr 48 and 0xffffL) != 0L }) {
                    write.editTileF16(
                        PixelTileKey(column, row),
                        PixelRect(0, 0, width, height),
                    ) { tile, stride ->
                        for (y in 0 until height) {
                            packed.copyInto(tile, y * stride, y * width, (y + 1) * width)
                        }
                    }
                }
            }
            write.commit().close()
        }
        return surface
    }

    private fun createLinearF16Bitmap(width: Int, height: Int): Bitmap = Bitmap.createBitmap(
        width,
        height,
        Bitmap.Config.RGBA_F16,
        true,
        ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB),
    )

    private fun f16Buffer(pixels: LongArray): ByteBuffer =
        ByteBuffer.allocateDirect(Math.multiplyExact(pixels.size, Long.SIZE_BYTES))
            .order(ByteOrder.nativeOrder())
            .also { buffer ->
                pixels.forEach { pixel ->
                    buffer.putShort((pixel and 0xffffL).toShort())
                    buffer.putShort((pixel ushr 16 and 0xffffL).toShort())
                    buffer.putShort((pixel ushr 32 and 0xffffL).toShort())
                    buffer.putShort((pixel ushr 48 and 0xffffL).toShort())
                }
                buffer.rewind()
            }

    private fun readPackedF16(buffer: ByteBuffer): Long =
        (buffer.short.toLong() and 0xffffL) or
            ((buffer.short.toLong() and 0xffffL) shl 16) or
            ((buffer.short.toLong() and 0xffffL) shl 32) or
            ((buffer.short.toLong() and 0xffffL) shl 48)

    /** Materializes current unpublished gesture pixels from a write transaction. */
    fun render(transaction: PixelTileWriteTransaction, source: PixelRect): Bitmap {
        val output = transaction.copyPremultipliedPixels(source)
        return Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also { bitmap ->
            if (!NativeRasterOps.writePremultipliedBitmap(bitmap, output)) {
                unpremultiplyPixels(output)
                bitmap.setPixels(output, 0, source.width, 0, 0, source.width, source.height)
            }
        }
    }

    fun renderInto(
        snapshot: PixelTileSurfaceSnapshot,
        source: PixelRect,
        bitmap: Bitmap,
        pixels: IntArray,
    ) {
        require(bitmap.width == source.width && bitmap.height == source.height)
        require(pixels.size == source.width * source.height)
        snapshot.copyPremultipliedPixels(source, pixels)
        if (!NativeRasterOps.writePremultipliedBitmap(bitmap, pixels)) {
            unpremultiplyPixels(pixels)
            bitmap.setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        }
    }

    fun renderInto(
        transaction: PixelTileWriteTransaction,
        source: PixelRect,
        bitmap: Bitmap,
        pixels: IntArray,
    ) {
        require(bitmap.width == source.width && bitmap.height == source.height)
        require(pixels.size == source.width * source.height)
        transaction.copyPremultipliedPixels(source, pixels)
        if (!NativeRasterOps.writePremultipliedBitmap(bitmap, pixels)) {
            unpremultiplyPixels(pixels)
            bitmap.setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        }
    }

    /** Writes an Android bitmap into an active tile transaction without per-pixel JNI calls. */
    fun replaceRegion(
        transaction: PixelTileWriteTransaction,
        destination: PixelRect,
        bitmap: Bitmap,
    ) {
        require(!bitmap.isRecycled) { "Bitmap has been recycled" }
        require(bitmap.width == destination.width && bitmap.height == destination.height) {
            "Bitmap dimensions must match the destination"
        }
        val pixels = IntArray(Math.multiplyExact(bitmap.width, bitmap.height))
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        if (!NativeRasterOps.premultiplyInPlace(pixels)) {
            var index = 0
            while (index < pixels.size) {
                pixels[index] = premultiply(pixels[index])
                index++
            }
        }
        transaction.replacePremultipliedPixels(destination, pixels)
    }

    fun replaceRegion(
        transaction: PixelTileWriteTransaction,
        destination: PixelRect,
        bitmap: Bitmap,
        pixels: IntArray,
    ) {
        require(bitmap.width == destination.width && bitmap.height == destination.height)
        require(pixels.size == bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        if (!NativeRasterOps.premultiplyInPlace(pixels)) {
            var index = 0
            while (index < pixels.size) {
                pixels[index] = premultiply(pixels[index])
                index++
            }
        }
        transaction.replacePremultipliedPixels(destination, pixels)
    }

    private fun unpremultiplyPixels(pixels: IntArray) {
        if (NativeRasterOps.unpremultiplyInPlace(pixels)) return
        var index = 0
        while (index < pixels.size) {
            pixels[index] = unpremultiply(pixels[index])
            index++
        }
    }

    /**
     * Replaces a rectangle expressed in the rotated presentation space while keeping the surface
     * pixels in document orientation. Transparent input clears existing pixels in the region.
     */
    fun replaceRotatedRegion(
        surface: PixelTileSurface,
        rotatedRegion: PixelRect,
        rotationQuarterTurns: Int,
        bitmap: Bitmap,
        /** Tiles left as they are, for a caller that filled them already. */
        skip: (PixelTileKey) -> Boolean = { false },
    ) {
        require(!bitmap.isRecycled) { "Bitmap has been recycled" }
        val turns = rotationQuarterTurns.mod(4)
        val rotatedWidth = if (turns % 2 == 0) surface.logicalWidth else surface.logicalHeight
        val rotatedHeight = if (turns % 2 == 0) surface.logicalHeight else surface.logicalWidth
        val region = rotatedRegion.intersect(PixelRect(0, 0, rotatedWidth, rotatedHeight))
        require(!region.isEmpty) { "Replacement region does not intersect the surface" }
        val sourceBounds = when (turns) {
            0 -> region
            1 -> PixelRect(
                region.top,
                surface.logicalHeight - region.right,
                region.bottom,
                surface.logicalHeight - region.left,
            )
            2 -> PixelRect(
                surface.logicalWidth - region.right,
                surface.logicalHeight - region.bottom,
                surface.logicalWidth - region.left,
                surface.logicalHeight - region.top,
            )
            else -> PixelRect(
                surface.logicalWidth - region.bottom,
                region.left,
                surface.logicalWidth - region.top,
                region.right,
            )
        }
        val exactUnrotatedCopy = turns == 0 && region.width == bitmap.width && region.height == bitmap.height
        // A 1:1 copy reads the bitmap one row of tiles at a time, so a page-wide patch never needs
        // a page-sized array; a rotated or scaled copy samples anywhere and reads it all.
        val sourcePixels = IntArray(Math.multiplyExact(bitmap.width, if (exactUnrotatedCopy) minOf(surface.tileSize, bitmap.height) else bitmap.height))
        var bandTop = -1
        fun readRows(top: Int, height: Int) {
            bitmap.getPixels(sourcePixels, 0, bitmap.width, 0, top, bitmap.width, height)
            var pixelIndex = 0
            val end = bitmap.width * height
            while (pixelIndex < end) {
                sourcePixels[pixelIndex] = premultiply(sourcePixels[pixelIndex])
                pixelIndex++
            }
        }
        if (!exactUnrotatedCopy) readRows(0, bitmap.height)
        val bitmapXByRotatedX = if (exactUnrotatedCopy) IntArray(0) else IntArray(region.width) { offset ->
            ((offset.toLong() * bitmap.width) / region.width).toInt().coerceIn(0, bitmap.width - 1)
        }
        val bitmapYByRotatedY = if (exactUnrotatedCopy) IntArray(0) else IntArray(region.height) { offset ->
            ((offset.toLong() * bitmap.height) / region.height).toInt().coerceIn(0, bitmap.height - 1)
        }
        surface.beginWrite("replace visible raster region").use { write ->
            val firstColumn = sourceBounds.left / surface.tileSize
            val lastColumn = (sourceBounds.right - 1) / surface.tileSize
            val firstRow = sourceBounds.top / surface.tileSize
            val lastRow = (sourceBounds.bottom - 1) / surface.tileSize
            for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
                val tileLeft = column * surface.tileSize
                val tileTop = row * surface.tileSize
                if (exactUnrotatedCopy && column == firstColumn) {
                    // The bitmap rows this row of tiles covers.
                    bandTop = maxOf(tileTop, region.top)
                    readRows(bandTop - region.top, minOf(tileTop + surface.tileSize, region.bottom) - bandTop)
                }
                if (skip(PixelTileKey(column, row))) continue
                val tileSource = PixelRect(
                    tileLeft,
                    tileTop,
                    minOf(tileLeft + surface.tileSize, surface.logicalWidth),
                    minOf(tileTop + surface.tileSize, surface.logicalHeight),
                ).intersect(sourceBounds)
                if (tileSource.isEmpty) continue
                val dirtyLocal = PixelRect(
                    tileSource.left - tileLeft,
                    tileSource.top - tileTop,
                    tileSource.right - tileLeft,
                    tileSource.bottom - tileTop,
                )
                write.editTile(PixelTileKey(column, row), dirtyLocal) { pixels, rowStride ->
                    if (exactUnrotatedCopy) {
                        for (sourceY in tileSource.top until tileSource.bottom) {
                            val count = tileSource.width
                            val sourceOffset = (sourceY - bandTop) * bitmap.width + tileSource.left - region.left
                            val destinationOffset = (sourceY - tileTop) * rowStride + tileSource.left - tileLeft
                            sourcePixels.copyInto(
                                pixels,
                                destinationOffset,
                                sourceOffset,
                                sourceOffset + count,
                            )
                        }
                        return@editTile
                    }
                    for (sourceY in tileSource.top until tileSource.bottom) {
                        for (sourceX in tileSource.left until tileSource.right) {
                            val rotatedX: Int
                            val rotatedY: Int
                            when (turns) {
                                0 -> {
                                    rotatedX = sourceX
                                    rotatedY = sourceY
                                }
                                1 -> {
                                    rotatedX = surface.logicalHeight - 1 - sourceY
                                    rotatedY = sourceX
                                }
                                2 -> {
                                    rotatedX = surface.logicalWidth - 1 - sourceX
                                    rotatedY = surface.logicalHeight - 1 - sourceY
                                }
                                else -> {
                                    rotatedX = sourceY
                                    rotatedY = surface.logicalWidth - 1 - sourceX
                                }
                            }
                            if (rotatedX !in region.left until region.right ||
                                rotatedY !in region.top until region.bottom
                            ) continue
                            val bitmapX = bitmapXByRotatedX[rotatedX - region.left]
                            val bitmapY = bitmapYByRotatedY[rotatedY - region.top]
                            pixels[(sourceY - tileTop) * rowStride + sourceX - tileLeft] =
                                sourcePixels[bitmapY * bitmap.width + bitmapX]
                        }
                    }
                }
            }
            write.commit().close()
        }
    }

    private fun premultiply(color: Int): Int {
        val alpha = color ushr 24
        if (alpha == 0 || alpha == 255) return color
        val red = ((color ushr 16 and 0xff) * alpha + 127) / 255
        val green = ((color ushr 8 and 0xff) * alpha + 127) / 255
        val blue = ((color and 0xff) * alpha + 127) / 255
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    private fun unpremultiply(color: Int): Int {
        val alpha = color ushr 24
        if (alpha == 0 || alpha == 255) return color
        val red = ((color ushr 16 and 0xff) * 255 + alpha / 2) / alpha
        val green = ((color ushr 8 and 0xff) * 255 + alpha / 2) / alpha
        val blue = ((color and 0xff) * 255 + alpha / 2) / alpha
        return (alpha shl 24) or (red.coerceAtMost(255) shl 16) or
            (green.coerceAtMost(255) shl 8) or blue.coerceAtMost(255)
    }
}
