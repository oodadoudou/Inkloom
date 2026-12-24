package app.inkloom.color

import app.inkloom.document.OkLab
import app.inkloom.engine.v5.surface.LinearRgba
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import java.util.stream.IntStream
import kotlin.math.pow
import kotlin.math.roundToInt

/** What a greyscale preview keeps of a colour. */
enum class GreyMode {
    /** How light the eye sees it: the grey of the same OKLab lightness. */
    LIGHTNESS,
    /** How much light it gives off: the grey of the same Rec. 709 luminance. */
    LUMINANCE,
}

/** Colours as the greys of a greyscale preview, 0..255 as sRGB stores them. An instance serves one thread. */
internal class GreyScale(private val mode: GreyMode) {
    private val lab = FloatArray(3)
    private var lastRgb = -1
    private var lastGrey = 0

    /** The grey of a colour given in 0..255; the last colour is remembered, as neighbours are often alike. */
    fun of(red: Int, green: Int, blue: Int): Int {
        val rgb = red shl 16 or (green shl 8) or blue
        if (rgb == lastRgb) return lastGrey
        lastRgb = rgb
        lastGrey = compute(red, green, blue)
        return lastGrey
    }

    private fun compute(red: Int, green: Int, blue: Int): Int {
        val r = LINEAR[red]; val g = LINEAR[green]; val b = LINEAR[blue]
        return encoded(when (mode) {
            GreyMode.LUMINANCE -> .2126f * r + .7152f * g + .0722f * b
            // In OKLab a grey of linear value v has lightness v^(1/3).
            GreyMode.LIGHTNESS -> { OkLab.fromLinear(r, g, b, lab); lab[0] * lab[0] * lab[0] }
        })
    }

    /** [argb], straight alpha, in grey. */
    fun color(argb: Int): Int = of(argb shr 16 and 255, argb shr 8 and 255, argb and 255).let { (argb and -0x1000000) or (it * 0x10101) }

    /**
     * Greys for premultiplied [pixels], in place. Over a paper turned grey the same way they show
     * the grey of what the colours show over that paper, which is not what greying them by
     * themselves gives: half-clear red over white differs from its half-clear grey over white.
     * [paper] gives the opaque colour under a pixel, or is null for greys of the colours by themselves.
     */
    fun convert(pixels: IntArray, paper: ((Int) -> Int)?) {
        var under = 0
        var underGrey = 0
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = p ushr 24
            if (a == 0) continue
            val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
            val grey = if (a == 255) of(r, g, b)
            else if (paper == null) (of(straight(r, a), straight(g, a), straight(b, a)) * a + 127) / 255
            else {
                val below = paper(i) or -0x1000000
                // Apart from the memory of [of], which the paper would push the drawing's colour out of.
                if (below != under) { under = below; underGrey = compute(below shr 16 and 255, below shr 8 and 255, below and 255) }
                val clear = 255 - a
                (of(over(r, below shr 16 and 255, clear), over(g, below shr 8 and 255, clear), over(b, below and 255, clear)) -
                    (underGrey * clear + 127) / 255).coerceIn(0, a)
            }
            pixels[i] = a shl 24 or (grey * 0x10101)
        }
    }

    private fun over(channel: Int, below: Int, clear: Int) = minOf(255, channel + (below * clear + 127) / 255)
    private fun straight(channel: Int, alpha: Int) = minOf(255, (channel * 255 + alpha / 2) / alpha)

    private companion object {
        fun linear(value: Float) = if (value <= .04045f) value / 12.92f else ((value + .055f) / 1.055f).pow(2.4f)
        val LINEAR = FloatArray(256) { linear(it / 255f) }
        /** The least light stored as each value: halfway from the value below. */
        val FROM = FloatArray(256) { if (it == 0) 0f else linear((it - .5f) / 255f) }

        fun encoded(light: Float): Int {
            var low = 0
            var high = 255
            while (low < high) {
                val middle = (low + high + 1) / 2
                if (light >= FROM[middle]) low = middle else high = middle - 1
            }
            return low
        }
    }
}

/** The page's tiles in grey for the screen, converted again only where the drawing changed; never edited, saved or exported. */
internal class GreyPreviewCache(private val mode: GreyMode, private val releaseSurface: (String) -> Unit = {}) : AutoCloseable {
    private var sourceId: String? = null
    private var output: PixelTileSurface? = null
    private val generations = HashMap<PixelTileKey, Long>()
    private var under: Pair<Int?, IccBackdrop?>? = null

    /** [paper] and, over it, [backdrop] are what the canvas shows under [source]. */
    fun update(source: PixelTileSurfaceSnapshot, paper: Int? = null, backdrop: IccBackdrop? = null): PixelTileSurfaceSnapshot {
        var target = output
        if (target == null || sourceId != source.surfaceId || target.logicalWidth != source.logicalWidth ||
            target.logicalHeight != source.logicalHeight || target.tileSize != source.tileSize) {
            target?.surfaceId?.let(releaseSurface)
            target = PixelTileSurface(source.logicalWidth, source.logicalHeight, source.tileSize)
            output = target
            sourceId = source.surfaceId
            generations.clear()
        }
        val now = paper to backdrop
        if (under != now) {
            generations.keys.toList().forEach { generations[it] = Long.MIN_VALUE }
            under = now
        }
        val infos = source.tileInfo
        val present = infos.mapTo(HashSet(infos.size)) { it.key }
        val gone = generations.keys.filterNot(present::contains)
        val changed = infos.filter { generations[it.key] != it.generation }
        if (gone.isEmpty() && changed.isEmpty()) return target.snapshot()
        val whole = PixelRect(0, 0, source.tileSize, source.tileSize)
        target.beginWrite("Greyscale preview").use { write ->
            gone.forEach { key -> write.editTile(key, whole) { p, _ -> p.fill(0) }; generations.remove(key) }
            changed.chunked(TILES_AT_ONCE).forEach { part ->
                val done = arrayOfNulls<IntArray>(part.size)
                IntStream.range(0, part.size).parallel().forEach { done[it] = tile(source, part[it].key, paper, backdrop) }
                part.forEachIndexed { index, info ->
                    val pixels = requireNotNull(done[index])
                    write.editTile(info.key, whole) { p, _ -> pixels.copyInto(p) }
                    generations[info.key] = info.generation
                }
            }
            write.commit().close()
        }
        return target.snapshot()
    }

    private fun tile(source: PixelTileSurfaceSnapshot, key: PixelTileKey, paper: Int?, backdrop: IccBackdrop?): IntArray {
        val size = source.tileSize
        val left = key.column * size
        val top = key.row * size
        val pixels = if (source.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) source.copyTilePixels(key) ?: IntArray(size * size)
            else IntArray(size * size).also { out ->
                for (y in 0 until minOf(size, source.logicalHeight - top)) for (x in 0 until minOf(size, source.logicalWidth - left))
                    out[y * size + x] = premultiplied(source.linearPixelAt(left + x, top + y))
            }
        val below: ((Int) -> Int)? = when {
            backdrop != null -> { i ->
                val image = premultiplied(backdrop.sample((left + i % size + .5f) / source.logicalWidth, (top + i / size + .5f) / source.logicalHeight))
                val clear = 255 - (image ushr 24)
                val base = paper ?: -1
                fun channel(shift: Int) = minOf(255, (image shr shift and 255) + ((base shr shift and 255) * clear + 127) / 255) shl shift
                channel(16) or channel(8) or channel(0)
            }
            paper != null -> { _ -> paper }
            else -> null
        }
        GreyScale(mode).convert(pixels, below)
        return pixels
    }

    /** A premultiplied linear colour as premultiplied sRGB bytes. */
    private fun premultiplied(color: LinearRgba): Int {
        val alpha = color.alpha.coerceIn(0f, 1f)
        if (alpha <= 0f) return 0
        fun channel(value: Float): Int {
            val c = (value / alpha).coerceIn(0f, 1f)
            return ((if (c <= .0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - .055f) * alpha * 255f).roundToInt()
        }
        return (alpha * 255f).roundToInt() shl 24 or (channel(color.red) shl 16) or (channel(color.green) shl 8) or channel(color.blue)
    }

    override fun close() {
        output?.surfaceId?.let(releaseSurface)
        output = null
        sourceId = null
        generations.clear()
    }

    private companion object { const val TILES_AT_ONCE = 64 }
}
