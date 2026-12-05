package app.inkloom.document

import java.io.*

/** PSD and PSB raster layers/groups, blend keys, clipping, locks and user masks: RGB or grey at 8 or 16 bits, and flat bitmaps.
 * Raw, PackBits and ZIP channels are read ([PsdReader]); channels are written PackBits-compressed. Text, smart objects and
 * effects import as their rendered pixels; unknown blocks and extra channels are skipped.
 */
object PsdRasterCodec {
    /** The hidden record that opens a group in file order, below its children; `lsct` type 3. */
    const val GROUP_DIVIDER = "</Layer group>"

    data class Layer(val name: String, val top: Int = 0, val left: Int = 0, val width: Int = 0, val height: Int = 0,
        val blend: String = "norm", val opacity: Int = 255, val visible: Boolean = true, val clipped: Boolean = false,
        val section: Int = 0, val pixels: IntArray = IntArray(0), val mask: ByteArray? = null,
        val maskTop: Int = top, val maskLeft: Int = left, val maskWidth: Int = width, val maskHeight: Int = height,
        val maskDefault: Int = 255, val maskEnabled: Boolean = true,
        /** `lspf` lock all, and transparency protection (flags bit 0, `lspf` bit 0). */
        val locked: Boolean = false, val alphaLock: Boolean = false,
        /** `tsly`: false for CSP's glow modes, whose transparency acts like fill opacity. */
        val transparencyShapes: Boolean = true,
        /** `lclr` colour label: 0 none, 1 red, 2 orange, 3 yellow, 4 green, 5 blue, 6 violet, 7 grey. */
        val colorLabel: Int = 0,
        /** `curv` or `levl`: an adjustment layer, as CSP exports its correction layers. */
        val adjustment: LayerAdjustment? = null,
        /** A CMYK file's layer: its C, M, Y, K a pixel (0 none, 255 full); [pixels] holds them as plain RGB. */
        val inks: ByteArray? = null)

    /** Inkloom's tag colours by `lclr` index. */
    val LABELS: List<LayerPaletteColor> = listOf(LayerPaletteColor.NONE, LayerPaletteColor.RED, LayerPaletteColor.ORANGE,
        LayerPaletteColor.YELLOW, LayerPaletteColor.GREEN, LayerPaletteColor.BLUE, LayerPaletteColor.VIOLET, LayerPaletteColor.GRAY)

    fun label(index: Int): LayerPaletteColor = LABELS.getOrElse(index) { LayerPaletteColor.NONE }
    fun labelIndex(color: LayerPaletteColor): Int = LABELS.indexOf(color).coerceAtLeast(0)

    /** [layers] in PSD file order, bottom to top: a group is its divider, its children, then its folder record. */
    /**
     * A decoded file. [profile] is its ICC profile (resource 1039); a CMYK file also has its
     * merged inks in [cmyk] (C, M, Y, K a pixel, 0 none to 255 full), and each layer its own
     * [Layer.inks], for converting through it.
     */
    data class Image(val width: Int, val height: Int, val layers: List<Layer>, val dpi: Float = 72f,
        val profile: ByteArray? = null, val cmyk: ByteArray? = null,
        /** Opened, but with something to tell the user (a merged image cut short after intact layers). */
        val warning: ImportWarning? = null)

    /** Writes [layers] from their pixel arrays, PackBits-compressed, in [format]; [row] fills the merged image. */
    fun write(output: OutputStream, width: Int, height: Int, layers: List<Layer>, format: PsdFormat = PsdFormat(), row: (Int, IntArray) -> Unit) {
        require(width in 1..format.maxSide && height in 1..format.maxSide && layers.size in 1..PsdStreamWriter.MAX_LAYERS)
        PsdStreamWriter(width, height, format = format).use { psd ->
            layers.forEach { layer ->
                require(layer.width >= 0 && layer.height >= 0 && layer.width.toLong()*layer.height <= 67_108_864L)
                require(layer.pixels.size == layer.width*layer.height)
                val pixels: ((Int, IntArray) -> Unit)? = if(layer.section == 0) { y, line -> layer.pixels.copyInto(line, 0, y*layer.width, (y+1)*layer.width) } else null
                val mask: ((Int, ByteArray) -> Unit)? = layer.mask?.let { alpha ->
                    require(alpha.size == layer.maskWidth*layer.maskHeight)
                    val rows: (Int, ByteArray) -> Unit = { y, line -> alpha.copyInto(line, 0, y*layer.maskWidth, (y+1)*layer.maskWidth) }
                    rows
                }
                psd.add(layer, pixels, mask)
            }
            psd.finish(output, row)
        }
    }

    fun read(file: File): Image = readingFile("Photoshop") { RandomAccessFile(file, "r").use { PsdReader(it).read() } }

    /**
     * A deflated channel of [width] bytes × [height] rows; [predicted] undoes the per-row deltas,
     * of bytes or of big-endian 16-bit samples when [sampleBytes] is 2.
     */
    internal fun inflateChannel(source: ByteArray, width: Int, height: Int, predicted: Boolean, sampleBytes: Int = 1): ByteArray {
        val expected = width.toLong() * height
        require(expected <= Int.MAX_VALUE) { "PSD channel too large" }
        val out = ByteArray(expected.toInt())
        val inflater = java.util.zip.Inflater()
        try {
            inflater.setInput(source)
            var n = 0
            while(n < out.size && !inflater.finished()) {
                val got = inflater.inflate(out, n, out.size - n)
                if(got == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                n += got
            }
            require(n == out.size) { "PSD ZIP channel is truncated" }
        } finally { inflater.end() }
        if(predicted && sampleBytes == 2) for(y in 0 until height) for(x in 1 until width/2) {
            val i = y*width+x*2
            val value = ((out[i].toInt() and 255 shl 8) or (out[i+1].toInt() and 255)) + ((out[i-2].toInt() and 255 shl 8) or (out[i-1].toInt() and 255))
            out[i] = (value ushr 8).toByte(); out[i+1] = value.toByte()
        } else if(predicted) for(y in 0 until height) for(x in 1 until width) {
            val i = y*width+x; out[i] = (out[i] + out[i-1]).toByte()
        }
        return out
    }

    internal fun decodePackBits(source: ByteArray, output: ByteArray) {
        var i = 0; var p = 0
        while(i < source.size) { val n = source[i++].toInt(); when {
            n >= 0 -> { val count = n+1; require(i+count <= source.size && p+count <= output.size); source.copyInto(output,p,i,i+count); i+=count; p+=count }
            n >= -127 -> { val count = 1-n; require(i < source.size && p+count <= output.size); output.fill(source[i++],p,p+count); p+=count }
        } }; require(p == output.size) { "Incomplete PSD RLE row" }
    }
}
