package app.inkloom.document.clip

import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.RandomAccessFile

/**
 * Turns Offscreens into Inkloom tile surfaces of the canvas size, one 256 × 256 block at a time:
 * each block is inflated, converted and copied into the surface's 128 px tiles, then reused.
 */
class ClipPixelLoader(
    private val container: ClipContainer,
    private val project: ClipProject,
) : AutoCloseable {
    private val file = RandomAccessFile(container.file, "r")
    private val width = project.canvas.width
    private val height = project.canvas.height
    private val argb = IntArray(BLOCK * BLOCK)
    private val alpha = ByteArray(BLOCK * BLOCK)

    /** The chunk behind [offscreen]; null when CSP stored no pixels for it. */
    private fun chunk(offscreen: ClipOffscreen): ClipExternalChunk? {
        val id = offscreen.externalId?.takeIf { it.isNotEmpty() } ?: return null
        // Only ExternalChunk decides whether a surface has pixels (stale BlockSize values exist).
        val offset = project.externalOffsets[id] ?: return null
        return container.chunk(id, offset)
    }

    fun hasPixels(offscreen: ClipOffscreen?): Boolean = offscreen != null && chunk(offscreen) != null

    /**
     * The pixels of [offscreen] with its top-left at ([left], [top]) on the canvas, or null when
     * there is no stored chunk. A surface left without any pixel is returned as null too.
     */
    fun raster(offscreen: ClipOffscreen, left: Int, top: Int): PixelTileSurface? {
        val chunk = chunk(offscreen) ?: return null
        val attribute = ClipOffscreenAttribute.parse(offscreen.attribute ?: return null)
        val surface = PixelTileSurface(width, height)
        val canvas = PixelRect(0, 0, width, height)
        val fill = if (attribute.initialize && attribute.initAlpha != 0) {
            val c = attribute.initArgb
            ClipPixels.premultiply(c ushr 24, c ushr 16 and 255, c ushr 8 and 255, c and 255)
        } else 0
        var wrote = false
        val reader = ClipBlockReader(attribute)
        surface.beginWrite("import Clip Studio layer").use { write ->
            try {
                reader.read(file, chunk) { column, row, raw ->
                    val target = blockRect(attribute, column, row, left, top).intersect(canvas)
                    if (target.isEmpty) return@read
                    val any = if (raw != null) ClipPixels.decodeArgb(attribute.kind, raw, argb)
                        else if (fill != 0) { argb.fill(fill); true } else false
                    if (!any) return@read
                    val sx = target.left - (left + column * BLOCK); val sy = target.top - (top + row * BLOCK)
                    write.replacePremultipliedPixels(target, crop(argb, sx, sy, target.width, target.height), target.width)
                    wrote = true
                }
            } finally { reader.close() }
            if (!wrote) { write.cancel(); return null }
            write.commit().close()
        }
        return surface
    }

    /**
     * A layer mask: inside the Offscreen, blocks without data are hidden unless the Offscreen
     * asks for initialisation; outside it, the init colour's alpha decides (CSP: shown).
     */
    fun mask(offscreen: ClipOffscreen, left: Int, top: Int): MaskTileSurface? {
        val chunk = chunk(offscreen) ?: return null
        val attribute = ClipOffscreenAttribute.parse(offscreen.attribute ?: return null)
        val outside = if (attribute.initAlpha != 0) 255 else 0
        val empty = if (attribute.initialize) attribute.initAlpha else 0
        val surface = MaskTileSurface(width, height, initialDefaultAlpha = outside)
        val canvas = PixelRect(0, 0, width, height)
        val reader = ClipBlockReader(attribute)
        surface.beginWrite("import Clip Studio mask").use { write ->
            try {
                reader.read(file, chunk) { column, row, raw ->
                    val target = blockRect(attribute, column, row, left, top).intersect(canvas)
                    if (target.isEmpty) return@read
                    if (raw != null) ClipPixels.decodeAlpha(attribute.kind, raw, alpha)
                    else if (empty != outside) alpha.fill(empty.toByte()) else return@read
                    val sx = target.left - (left + column * BLOCK); val sy = target.top - (top + row * BLOCK)
                    write.replaceAlpha(target, crop(alpha, sx, sy, target.width, target.height), target.width)
                }
            } finally { reader.close() }
            write.commit().close()
        }
        return surface
    }

    /** The canvas rectangle of one block, cropped to the Offscreen's own size. */
    private fun blockRect(attribute: ClipOffscreenAttribute, column: Int, row: Int, left: Int, top: Int): PixelRect {
        val x = column * BLOCK; val y = row * BLOCK
        return PixelRect(left + x, top + y, left + minOf(x + BLOCK, attribute.width), top + minOf(y + BLOCK, attribute.height))
    }

    private val cropArgb = IntArray(BLOCK * BLOCK)
    private val cropAlpha = ByteArray(BLOCK * BLOCK)

    private fun crop(source: IntArray, sx: Int, sy: Int, w: Int, h: Int): IntArray {
        if (sx == 0 && sy == 0 && w == BLOCK) return source
        for (y in 0 until h) System.arraycopy(source, (sy + y) * BLOCK + sx, cropArgb, y * w, w)
        return cropArgb
    }

    private fun crop(source: ByteArray, sx: Int, sy: Int, w: Int, h: Int): ByteArray {
        if (sx == 0 && sy == 0 && w == BLOCK) return source
        for (y in 0 until h) System.arraycopy(source, (sy + y) * BLOCK + sx, cropAlpha, y * w, w)
        return cropAlpha
    }

    override fun close() = file.close()

    private companion object { const val BLOCK = ClipOffscreenAttribute.BLOCK }
}
