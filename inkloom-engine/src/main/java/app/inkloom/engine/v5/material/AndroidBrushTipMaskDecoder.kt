package app.inkloom.engine.v5.material

import app.inkloom.document.BrushTipTextureDecoder
import app.inkloom.document.BrushAntiAlias
import app.inkloom.document.TextureComposite
import app.inkloom.document.ProcreateFiltering
import app.inkloom.document.TextureSampling
import android.graphics.Color
import java.util.LinkedHashMap

data class BrushTipMaskRequest(
    val path: String,
    val hardness: Float,
    val grainPath: String? = null,
    val grainDensity: Float = 0f,
    val grainScale: Float = 100f,
    val grainRotation: Float = 0f,
    val grainBrightness: Float = 0f,
    val grainContrast: Float = 0f,
    val grainReversed: Boolean = false,
    val grainEmphasized: Boolean = false,
    val grainCompositeMode: Int = TextureComposite.MULTIPLY,
    val grainFilteringMode: Int = ProcreateFiltering.NONE,
    val antiAliasMode: Int = BrushAntiAlias.MEDIUM,
    val alphaThresholdEnabled: Boolean = false,
    val alphaThreshold: Float = 0f,
    /** A grey tip: keep its grey levels as the sub colour's share. */
    val subColorFromWhite: Boolean = false,
)

/** Import-time description of a repeating paper/grain texture. Shape and grain are intentionally
 * separate V5 resources: baking grain into a tip makes its phase and scale depend on decode size. */
data class GrainMaskRequest(
    val path: String,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val reversed: Boolean = false,
    val emphasized: Boolean = false,
) {
    companion object {
        /** .sut sets a texture's brightness in steps of its 255 levels, not in percent. */
        private const val SUT_BRIGHTNESS = 100f / 255f

        fun of(grain: app.inkloom.brushpresetv5.TextureGrainSettings) = GrainMaskRequest(grain.assetPath,
            if (grain.ownSize) grain.brightness * SUT_BRIGHTNESS else grain.brightness, grain.contrast, grain.reversed, grain.emphasized)
    }
}

/** Decodes archive resources once, then discards Android bitmap ownership before live input. */
object AndroidBrushTipMaskDecoder {
    fun decode(request: BrushTipMaskRequest): BrushTipMask? {
        val bitmap = BrushTipTextureDecoder.decode(
            tipPath = request.path,
            hardness = request.hardness,
            grainPath = request.grainPath,
            grainDensity = request.grainDensity,
            grainScale = request.grainScale,
            grainRotation = request.grainRotation,
            grainBrightness = request.grainBrightness,
            grainContrast = request.grainContrast,
            grainReversed = request.grainReversed,
            grainEmphasized = request.grainEmphasized,
            grainCompositeMode = request.grainCompositeMode,
            grainFilteringMode = request.grainFilteringMode,
            antiAliasMode = request.antiAliasMode,
            alphaThresholdEnabled = request.alphaThresholdEnabled,
            alphaThreshold = request.alphaThreshold,
            greyLevels = request.subColorFromWhite,
        ) ?: return null
        return try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            // Only a coloured tip keeps different red, green and blue here: the decoder turns the others grey.
            val coloured = request.subColorFromWhite && pixels.any { (it shr 16 and 0xff) != (it and 0xff) || (it shr 8 and 0xff) != (it and 0xff) }
            // A grey tip with any lighter mark gets the sub colour's share there; an all-black tip keeps the plain mask.
            val share = if (request.subColorFromWhite && !coloured && pixels.any { it ushr 24 != 0 && (it ushr 16 and 0xff) != 0 })
                BrushTipMask(bitmap.width, bitmap.height, ByteArray(pixels.size) { index -> (pixels[index] ushr 16 and 0xff).toByte() }) else null
            BrushTipMask(
                bitmap.width,
                bitmap.height,
                ByteArray(pixels.size) { index -> (pixels[index] ushr 24).toByte() },
                subShare = share,
                ownColor = if (!coloured) null else spreadColor(pixels, bitmap.width).let { colors ->
                    listOf(16, 8, 0).map { shift -> BrushTipMask(bitmap.width, bitmap.height, ByteArray(colors.size) { (colors[it] ushr shift).toByte() }) }
                },
            )
        } finally {
            bitmap.recycle()
        }
    }

    /** [pixels] with the clear ones coloured like their neighbours, so the paint's rim does not average with black. */
    internal fun spreadColor(pixels: IntArray, width: Int): IntArray {
        val colors = pixels.copyOf()
        val painted = BooleanArray(pixels.size) { pixels[it] ushr 24 >= 8 }
        fun pass(order: IntProgression, step: Int, hasNeighbour: (Int) -> Boolean) {
            for (i in order) if (!painted[i] && hasNeighbour(i) && painted[i - step]) { colors[i] = colors[i - step]; painted[i] = true }
        }
        pass(pixels.indices, 1) { it % width > 0 }
        pass(pixels.indices.reversed(), -1) { it % width < width - 1 }
        pass(pixels.indices, width) { it >= width }
        pass(pixels.indices.reversed(), -width) { it < pixels.size - width }
        return colors
    }

    fun decodeGrain(request: GrainMaskRequest): BrushTipMask? {
        val bitmap = BrushTipTextureDecoder.decodeSampled(
            request.path,
            BrushTipTextureDecoder.MAX_GRAIN_DIMENSION,
        ) ?: return null
        val (authoredWidth, authoredHeight) = BrushTipTextureDecoder.imageSize(request.path) ?: (bitmap.width to bitmap.height)
        return try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val alpha = ByteArray(pixels.size) { index ->
                val pixel = pixels[index]
                val luminance = (Color.red(pixel) * .299f + Color.green(pixel) * .587f + Color.blue(pixel) * .114f) / 255f
                val effective = TextureSampling.effectiveLuminance(luminance, Color.alpha(pixel) / 255f)
                val coverage = TextureSampling.mask(
                    effective,
                    request.brightness,
                    request.contrast,
                    request.reversed,
                    request.emphasized,
                )
                (coverage * 255f + .5f).toInt().coerceIn(0, 255).toByte()
            }
            BrushTipMask(bitmap.width, bitmap.height, alpha, authoredWidth = authoredWidth, authoredHeight = authoredHeight)
        } finally {
            bitmap.recycle()
        }
    }
}

/** Small bounded cache of immutable V5 tip masks. No Android Bitmap survives admission. */
class BrushTipMaskCache(
    private val maximumBytes: Long = 48L * 1024L * 1024L,
    /** How tips and textures are read from files: Android's decoder, or a test's own. */
    private val decodeTip: (BrushTipMaskRequest) -> BrushTipMask? = AndroidBrushTipMaskDecoder::decode,
    private val decodeGrain: (GrainMaskRequest) -> BrushTipMask? = AndroidBrushTipMaskDecoder::decodeGrain,
) {
    private val values = object : LinkedHashMap<Any, BrushTipMask>(16, .75f, true) {}
    private var retainedBytes = 0L

    @Synchronized
    fun resolve(request: BrushTipMaskRequest): BrushTipMask? = resolve(request) {
        decodeTip(request)
    }

    @Synchronized
    fun resolveGrain(request: GrainMaskRequest): BrushTipMask? = resolve(request) {
        decodeGrain(request)
    }

    private fun resolve(key: Any, decoder: () -> BrushTipMask?): BrushTipMask? {
        values[key]?.let { return it }
        val decoded = decoder() ?: return null
        if (decoded.byteSize > maximumBytes) return decoded
        while (retainedBytes + decoded.byteSize > maximumBytes && values.isNotEmpty()) {
            val eldest = values.entries.iterator().next()
            retainedBytes -= eldest.value.byteSize
            values.remove(eldest.key)
        }
        values[key] = decoded
        retainedBytes += decoded.byteSize
        return decoded
    }

    @Synchronized
    fun clear() {
        values.clear()
        retainedBytes = 0L
    }
}
