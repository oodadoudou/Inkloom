package app.inkloom.engine.v5.composite

import app.inkloom.document.GradientColorStop
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/** Deterministic, allocation-bounded color operations used by adjustment layers and previews. */
object PixelAdjustmentMath {
    fun apply(red: Float, green: Float, blue: Float, adjustment: LayerAdjustment): FloatArray {
        val input = floatArrayOf(finite(red), finite(green), finite(blue))
        val output = when (adjustment.kind) {
            LayerAdjustmentKind.BRIGHTNESS_CONTRAST -> brightnessContrast(input, adjustment)
            LayerAdjustmentKind.HUE_SATURATION -> hueSaturation(input, adjustment)
            LayerAdjustmentKind.LEVELS -> levels(input, adjustment)
            LayerAdjustmentKind.CURVES -> curve(input, adjustment)
            LayerAdjustmentKind.COLOR_BALANCE -> colorBalance(input, adjustment)
            LayerAdjustmentKind.GRADIENT_MAP -> gradientMap(input, adjustment.gradient)
            LayerAdjustmentKind.POSTERIZE -> {
                val steps = adjustment.posterizeLevels.coerceIn(2, 20) - 1
                FloatArray(3) { (input[it].coerceIn(0f, 1f) * steps).roundToInt().toFloat() / steps }
            }
            LayerAdjustmentKind.INVERT -> FloatArray(3) { 1f - input[it] }
            LayerAdjustmentKind.THRESHOLD -> {
                val gray = if (.2126f * input[0] + .7152f * input[1] + .0722f * input[2] >=
                    finite(adjustment.threshold).coerceIn(0f, 1f)) 1f else 0f
                FloatArray(3) { gray }
            }
            LayerAdjustmentKind.VIBRANCE -> FloatArray(3).also {
                Vibrance.apply(input[0], input[1], input[2], finite(adjustment.vibrance).coerceIn(-1f, 1f), finite(adjustment.saturation).coerceIn(-1f, 1f), it)
            }
        }
        for (index in output.indices) output[index] = finite(output[index]).coerceIn(0f, 1f)
        return output
    }

    private fun brightnessContrast(rgb: FloatArray, value: LayerAdjustment): FloatArray {
        val brightness = value.brightness.coerceIn(-1f, 1f)
        val contrast = value.contrast.coerceIn(-.99f, .99f)
        val factor = (1f + contrast) / (1f - contrast)
        return FloatArray(3) { ((rgb[it] - .5f) * factor + .5f + brightness) }
    }

    private fun hueSaturation(rgb: FloatArray, value: LayerAdjustment): FloatArray {
        val hsv = rgbToHsv(rgb[0], rgb[1], rgb[2])
        hsv[0] = (hsv[0] + value.hueDegrees).mod(360f)
        hsv[1] = (hsv[1] * (1f + value.saturation.coerceIn(-1f, 1f))).coerceIn(0f, 1f)
        val output = hsvToRgb(hsv[0], hsv[1], hsv[2])
        val lightness = finite(value.luminosity).coerceIn(-1f, 1f)
        return FloatArray(3) {
            if (lightness >= 0f) output[it] + (1f - output[it]) * lightness
            else output[it] * (1f + lightness)
        }
    }

    private fun levels(rgb: FloatArray, value: LayerAdjustment): FloatArray {
        val master = PreparedLevels(app.inkloom.document.AdjustmentLevels(
            value.inputBlack, value.inputGamma, value.inputWhite, value.outputBlack, value.outputWhite))
        val channels = listOf(value.redLevels, value.greenLevels, value.blueLevels).map(::PreparedLevels)
        return FloatArray(3) { master.apply(channels[it].apply(rgb[it])) }
    }

    private fun curve(rgb: FloatArray, value: LayerAdjustment): FloatArray {
        val master = PreparedToneCurve(value.curve, value.curveSmooth)
        val channels = listOf(PreparedToneCurve(value.redCurve, value.redCurveSmooth),
            PreparedToneCurve(value.greenCurve, value.greenCurveSmooth), PreparedToneCurve(value.blueCurve, value.blueCurveSmooth))
        return FloatArray(3) { master.sample(channels[it].sample(rgb[it])) }
    }

    private fun colorBalance(rgb: FloatArray, value: LayerAdjustment): FloatArray {
        val luminance = (.2126f * rgb[0] + .7152f * rgb[1] + .0722f * rgb[2]).coerceIn(0f, 1f)
        val shadows = (1f - luminance).let { it * it }
        val highlights = luminance * luminance
        val midtones = (1f - shadows - highlights).coerceIn(0f, 1f)
        val offsets = floatArrayOf(
            value.shadowsRed * shadows + value.midtonesRed * midtones + value.highlightsRed * highlights,
            value.shadowsGreen * shadows + value.midtonesGreen * midtones + value.highlightsGreen * highlights,
            value.shadowsBlue * shadows + value.midtonesBlue * midtones + value.highlightsBlue * highlights,
        )
        return FloatArray(3) { rgb[it] + offsets[it].coerceIn(-1f, 1f) }
    }

    private fun gradientMap(rgb: FloatArray, rawStops: List<GradientColorStop>): FloatArray {
        val stops = rawStops.filter { it.position.isFinite() }.sortedBy { it.position }
            .ifEmpty { listOf(GradientColorStop(0f, 0xFF000000L), GradientColorStop(1f, 0xFFFFFFFFL)) }
        val luminance = (.2126f * rgb[0] + .7152f * rgb[1] + .0722f * rgb[2]).coerceIn(0f, 1f)
        val upper = stops.indexOfFirst { it.position >= luminance }
        val left = when { upper <= 0 -> stops.first(); upper < 0 -> stops.last(); else -> stops[upper - 1] }
        val right = when { upper < 0 -> stops.last(); else -> stops[upper.coerceAtLeast(0)] }
        val amount = if (right.position == left.position) 0f else ((luminance - left.position) / (right.position - left.position)).coerceIn(0f, 1f)
        fun channel(color: Long, shift: Int) = (color ushr shift and 255L).toFloat() / 255f
        return intArrayOf(16, 8, 0).map { shift ->
            val from = channel(left.colorArgb, shift); from + (channel(right.colorArgb, shift) - from) * amount
        }.toFloatArray()
    }

    private fun rgbToHsv(red: Float, green: Float, blue: Float): FloatArray {
        val maximum = maxOf(red, green, blue); val minimum = minOf(red, green, blue); val delta = maximum - minimum
        val hue = when {
            delta == 0f -> 0f
            maximum == red -> 60f * (((green - blue) / delta).mod(6f))
            maximum == green -> 60f * ((blue - red) / delta + 2f)
            else -> 60f * ((red - green) / delta + 4f)
        }
        return floatArrayOf(hue.mod(360f), if (maximum == 0f) 0f else delta / maximum, maximum)
    }

    private fun hsvToRgb(hue: Float, saturation: Float, value: Float): FloatArray {
        val chroma = value * saturation
        val section = (hue / 60f).mod(6f)
        val x = chroma * (1f - kotlin.math.abs(section.mod(2f) - 1f))
        val base = when (floor(section).toInt()) {
            0 -> floatArrayOf(chroma, x, 0f); 1 -> floatArrayOf(x, chroma, 0f)
            2 -> floatArrayOf(0f, chroma, x); 3 -> floatArrayOf(0f, x, chroma)
            4 -> floatArrayOf(x, 0f, chroma); else -> floatArrayOf(chroma, 0f, x)
        }
        val match = value - chroma
        return FloatArray(3) { base[it] + match }
    }

    private fun finite(value: Float) = if (value.isFinite()) value else 0f
}

/** Both reference math and the tile kernel use this validated transfer function. */
internal class PreparedLevels(value: app.inkloom.document.AdjustmentLevels) {
    private fun finite(value: Float, fallback: Float) = value.takeIf(Float::isFinite) ?: fallback
    private val black = finite(value.inputBlack, 0f).coerceIn(0f, .999f)
    private val white = finite(value.inputWhite, 1f).coerceIn(black + .001f, 1f)
    private val exponent = 1f / finite(value.inputGamma, 1f).coerceIn(.05f, 10f)
    private val outBlack = finite(value.outputBlack, 0f).coerceIn(0f, 1f)
    private val outWhite = finite(value.outputWhite, 1f).coerceIn(outBlack, 1f)
    fun apply(channel: Float): Float = outBlack +
        ((channel - black) / (white - black)).coerceIn(0f, 1f).pow(exponent) * (outWhite - outBlack)
}

/** Parameter-derived work is prepared once per projection update, not for every pixel. */
internal class PixelAdjustmentKernel(private val value: LayerAdjustment) {
    private val masterLevels = PreparedLevels(app.inkloom.document.AdjustmentLevels(
        value.inputBlack, value.inputGamma, value.inputWhite, value.outputBlack, value.outputWhite))
    private val channelLevels = listOf(value.redLevels, value.greenLevels, value.blueLevels).map(::PreparedLevels)

    private val masterCurve = PreparedToneCurve(value.curve, value.curveSmooth)
    private val channelCurves = listOf(PreparedToneCurve(value.redCurve, value.redCurveSmooth),
        PreparedToneCurve(value.greenCurve, value.greenCurveSmooth), PreparedToneCurve(value.blueCurve, value.blueCurveSmooth))
    private val gradientStops = value.gradient.filter { it.position.isFinite() }.sortedBy { it.position }
        .ifEmpty { listOf(GradientColorStop(0f, 0xFF000000L), GradientColorStop(1f, 0xFFFFFFFFL)) }

    /** [clampOutput] false keeps extended (HDR) values where the operation is defined beyond 0..1. */
    fun applyInto(inputRed: Float, inputGreen: Float, inputBlue: Float, output: FloatArray, clampOutput: Boolean = true) {
        require(output.size >= 3)
        val red = finite(inputRed); val green = finite(inputGreen); val blue = finite(inputBlue)
        when (value.kind) {
            LayerAdjustmentKind.BRIGHTNESS_CONTRAST -> {
                val contrast = value.contrast.coerceIn(-.99f, .99f)
                val factor = (1f + contrast) / (1f - contrast)
                val brightness = value.brightness.coerceIn(-1f, 1f)
                output[0] = (red - .5f) * factor + .5f + brightness
                output[1] = (green - .5f) * factor + .5f + brightness
                output[2] = (blue - .5f) * factor + .5f + brightness
            }
            LayerAdjustmentKind.HUE_SATURATION -> {
                val maximum = maxOf(red, green, blue)
                val minimum = minOf(red, green, blue)
                val delta = maximum - minimum
                val hue = when {
                    delta == 0f -> 0f
                    maximum == red -> 60f * (((green - blue) / delta).mod(6f))
                    maximum == green -> 60f * ((blue - red) / delta + 2f)
                    else -> 60f * ((red - green) / delta + 4f)
                }
                val shiftedHue = (hue.mod(360f) + value.hueDegrees).mod(360f)
                val saturation = ((if (maximum == 0f) 0f else delta / maximum) *
                    (1f + value.saturation.coerceIn(-1f, 1f))).coerceIn(0f, 1f)
                val chroma = maximum * saturation
                val section = (shiftedHue / 60f).mod(6f)
                val x = chroma * (1f - kotlin.math.abs(section.mod(2f) - 1f))
                val match = maximum - chroma
                when (floor(section).toInt()) {
                    0 -> { output[0] = chroma + match; output[1] = x + match; output[2] = match }
                    1 -> { output[0] = x + match; output[1] = chroma + match; output[2] = match }
                    2 -> { output[0] = match; output[1] = chroma + match; output[2] = x + match }
                    3 -> { output[0] = match; output[1] = x + match; output[2] = chroma + match }
                    4 -> { output[0] = x + match; output[1] = match; output[2] = chroma + match }
                    else -> { output[0] = chroma + match; output[1] = match; output[2] = x + match }
                }
                val lightness = finite(value.luminosity).coerceIn(-1f, 1f)
                for (index in 0..2) output[index] = if (lightness >= 0f)
                    output[index] + (1f - output[index]) * lightness else output[index] * (1f + lightness)
            }
            LayerAdjustmentKind.LEVELS -> {
                output[0] = masterLevels.apply(channelLevels[0].apply(red))
                output[1] = masterLevels.apply(channelLevels[1].apply(green))
                output[2] = masterLevels.apply(channelLevels[2].apply(blue))
            }
            LayerAdjustmentKind.CURVES -> {
                output[0] = masterCurve.sample(channelCurves[0].sample(red))
                output[1] = masterCurve.sample(channelCurves[1].sample(green))
                output[2] = masterCurve.sample(channelCurves[2].sample(blue))
            }
            LayerAdjustmentKind.COLOR_BALANCE -> {
                val luminance = (.2126f * red + .7152f * green + .0722f * blue).coerceIn(0f, 1f)
                val shadows = (1f - luminance) * (1f - luminance)
                val highlights = luminance * luminance
                val midtones = (1f - shadows - highlights).coerceIn(0f, 1f)
                output[0] = red + (value.shadowsRed * shadows + value.midtonesRed * midtones + value.highlightsRed * highlights).coerceIn(-1f, 1f)
                output[1] = green + (value.shadowsGreen * shadows + value.midtonesGreen * midtones + value.highlightsGreen * highlights).coerceIn(-1f, 1f)
                output[2] = blue + (value.shadowsBlue * shadows + value.midtonesBlue * midtones + value.highlightsBlue * highlights).coerceIn(-1f, 1f)
            }
            LayerAdjustmentKind.GRADIENT_MAP -> {
                val luminance = (.2126f * red + .7152f * green + .0722f * blue).coerceIn(0f, 1f)
                val upper = gradientStops.indexOfFirst { it.position >= luminance }
                val left = when { upper <= 0 -> gradientStops.first(); upper < 0 -> gradientStops.last(); else -> gradientStops[upper - 1] }
                val right = when { upper < 0 -> gradientStops.last(); else -> gradientStops[upper.coerceAtLeast(0)] }
                val amount = if (right.position == left.position) 0f else
                    ((luminance - left.position) / (right.position - left.position)).coerceIn(0f, 1f)
                fun channel(shift: Int): Float {
                    val from = (left.colorArgb ushr shift and 255L).toFloat() / 255f
                    val to = (right.colorArgb ushr shift and 255L).toFloat() / 255f
                    return from + (to - from) * amount
                }
                output[0] = channel(16); output[1] = channel(8); output[2] = channel(0)
            }
            LayerAdjustmentKind.POSTERIZE -> {
                val steps = value.posterizeLevels.coerceIn(2, 20) - 1
                output[0] = (red.coerceIn(0f, 1f) * steps).roundToInt().toFloat() / steps
                output[1] = (green.coerceIn(0f, 1f) * steps).roundToInt().toFloat() / steps
                output[2] = (blue.coerceIn(0f, 1f) * steps).roundToInt().toFloat() / steps
            }
            LayerAdjustmentKind.INVERT -> {
                output[0] = 1f - red; output[1] = 1f - green; output[2] = 1f - blue
            }
            LayerAdjustmentKind.THRESHOLD -> {
                val gray = if (.2126f * red + .7152f * green + .0722f * blue >=
                    finite(value.threshold).coerceIn(0f, 1f)) 1f else 0f
                output[0] = gray; output[1] = gray; output[2] = gray
            }
            LayerAdjustmentKind.VIBRANCE -> Vibrance.apply(red, green, blue,
                finite(value.vibrance).coerceIn(-1f, 1f), finite(value.saturation).coerceIn(-1f, 1f), output)
        }
        for (index in 0..2) output[index] = finite(output[index]).let { if (clampOutput) it.coerceIn(0f, 1f) else it }
    }

    private fun finite(number: Float) = if (number.isFinite()) number else 0f
}

/**
 * Corrections are defined on display-encoded values, as on 8-bit pages. Linear F16 pixels are
 * encoded with a sign-preserving extended sRGB curve so both precisions look the same and
 * extended values survive operations that are defined beyond 0..1.
 */
internal object ExtendedSrgb {
    fun encode(linear: Float): Float = when {
        linear < 0f -> -encode(-linear)
        linear <= .0031308f -> linear * 12.92f
        else -> 1.055f * linear.pow(1f / 2.4f) - .055f
    }
    fun decode(encoded: Float): Float = when {
        encoded < 0f -> -decode(-encoded)
        encoded <= .04045f -> encoded / 12.92f
        else -> ((encoded + .055f) / 1.055f).pow(2.4f)
    }
}

internal class PixelAdjustmentProjectionCache(
    private val width: Int,
    private val height: Int,
    private val tileSize: Int,
    private val format: PixelTileFormat,
    surfaceId: String,
) {
    private val output = PixelTileSurface(width, height, tileSize, surfaceId, pixelFormat = format)
    private class Inputs(val pixels: PixelTileSurfaceSnapshot, val settings: List<Any?>, val mask: MaskTileSurfaceSnapshot?, val coverage: PixelTileSurfaceSnapshot?)
    private var last: Inputs? = null
    private val signatures = TileSignatures<List<Any?>>()

    fun update(input: PixelTileSurfaceSnapshot, adjustment: LayerAdjustment, opacity: Float,
        mask: MaskTileSurfaceSnapshot?, blendMode: PixelBlendMode = PixelBlendMode.NORMAL,
        /** Clipping-base coverage; its alpha further weights the correction. Missing tiles mean no effect. */
        coverage: PixelTileSurfaceSnapshot? = null): PixelLayerProjectionUpdate {
        require(input.logicalWidth == width && input.logicalHeight == height && input.tileSize == tileSize && input.pixelFormat == format)
        require(coverage == null || (coverage.logicalWidth == width && coverage.logicalHeight == height &&
            coverage.tileSize == tileSize && coverage.pixelFormat == format)) { "Clipping coverage is incompatible" }
        val amount = opacity.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 1f
        if (amount == 0f) return PixelLayerProjectionUpdate(input, 0, input.tileCount)
        val kernel by lazy(LazyThreadSafetyMode.NONE) { PixelAdjustmentKernel(adjustment) }
        val settings = listOf(adjustment, amount, blendMode)
        val candidates = last?.takeIf { it.settings == settings }?.let { previous ->
            hashSetOf<PixelTileKey>().takeIf { changed ->
                TileChanges.collect(previous.pixels, input, changed)
                TileChanges.collect(previous.coverage, coverage, changed)
                TileChanges.collect(previous.mask, mask, width, height, tileSize, changed)
            }
        }
        val dirty = signatures.changes(candidates, input::tileKeys) { key ->
            input.generationAt(key)?.let { generation -> listOf(input.surfaceId, generation, settings,
                mask?.surfaceId, mask?.defaultAlpha, mask?.let { maskGenerations(it, bounds(key)) },
                coverage?.surfaceId, coverage?.generationAt(key)) }
        }
        if (dirty.isNotEmpty()) output.beginWrite("adjustment layer").use { write ->
            dirty.keys.forEach { key ->
                val area = bounds(key); val local = PixelRect(0, 0, area.width, area.height)
                when (format) {
                    PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> write.editTile(key, local) { pixels, stride ->
                        pixels.fill(0)
                        val blended = FloatArray(4)
                        val changed = FloatArray(3)
                        val apply = kernel
                        val clip = coverage?.let { surface -> surface.readRgba8Tile(key) { it } ?: IntArray(0) }
                        input.readRgba8Tile(key) { source ->
                            if (clip != null && clip.isEmpty()) { source.copyInto(pixels, 0, 0, minOf(source.size, pixels.size)); return@readRgba8Tile }
                            for (y in 0 until area.height) for (x in 0 until area.width) {
                                val index = y * stride + x; val color = source[index]; val alpha = color ushr 24 and 255
                                if (alpha == 0) continue
                                val alphaFloat = alpha / 255f
                                val red = (color ushr 16 and 255) / 255f / alphaFloat
                                val green = (color ushr 8 and 255) / 255f / alphaFloat
                                val blue = (color and 255) / 255f / alphaFloat
                                apply.applyInto(red, green, blue, changed)
                                val target = blendAdjusted(red, green, blue, changed, blendMode, blended)
                                val weight = amount * maskWeight(mask, area.left + x, area.top + y) *
                                    (clip?.let { (it[index] ushr 24 and 255) / 255f } ?: 1f)
                                fun channel(original: Float, adjusted: Float) = ((original + (adjusted - original) * weight) * alphaFloat * 255f).roundToInt().coerceIn(0, alpha)
                                pixels[index] = (alpha shl 24) or (channel(red, target[0]) shl 16) or
                                    (channel(green, target[1]) shl 8) or channel(blue, target[2])
                            }
                        }
                    }
                    PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 -> write.editTileF16(key, local) { pixels, stride ->
                        pixels.fill(0L)
                        val blended = FloatArray(4)
                        val changed = FloatArray(3)
                        val apply = kernel
                        val clip = coverage?.let { surface -> surface.readF16Tile(key) { it } ?: LongArray(0) }
                        input.readF16Tile(key) { source ->
                            if (clip != null && clip.isEmpty()) { source.copyInto(pixels, 0, 0, minOf(source.size, pixels.size)); return@readF16Tile }
                            for (y in 0 until area.height) for (x in 0 until area.width) {
                                val index = y * stride + x; val color = source[index]; val alpha = PackedRgbaF16.alpha(color)
                                if (alpha <= 0f) continue
                                val weight = amount * maskWeight(mask, area.left + x, area.top + y) *
                                    (clip?.let { PackedRgbaF16.alpha(it[index]).coerceIn(0f, 1f) } ?: 1f)
                                if (weight <= 0f) { pixels[index] = color; continue }
                                val red = ExtendedSrgb.encode(PackedRgbaF16.premultipliedRed(color) / alpha)
                                val green = ExtendedSrgb.encode(PackedRgbaF16.premultipliedGreen(color) / alpha)
                                val blue = ExtendedSrgb.encode(PackedRgbaF16.premultipliedBlue(color) / alpha)
                                apply.applyInto(red, green, blue, changed, clampOutput = false)
                                val target = blendAdjusted(red, green, blue, changed, blendMode, blended)
                                fun channel(original: Float, adjusted: Float) =
                                    ExtendedSrgb.decode(original + (adjusted - original) * weight) * alpha
                                pixels[index] = PackedRgbaF16.packPremultiplied(channel(red, target[0]), channel(green, target[1]), channel(blue, target[2]), alpha)
                            }
                        }
                    }
                }
            }
            write.commit().close()
        }
        signatures.apply(dirty)
        last = Inputs(input, settings, mask, coverage)
        return PixelLayerProjectionUpdate(output.snapshot(), dirty.size, signatures.size - dirty.values.count { it != null })
    }

    private fun bounds(key: PixelTileKey) = PixelRect(key.column * tileSize, key.row * tileSize,
        minOf(width, (key.column + 1) * tileSize), minOf(height, (key.row + 1) * tileSize))
    private fun blendAdjusted(red: Float, green: Float, blue: Float, adjusted: FloatArray,
        mode: PixelBlendMode, scratch: FloatArray): FloatArray {
        if (mode == PixelBlendMode.NORMAL) return adjusted
        PixelBlendMath.compositeInto(adjusted[0], adjusted[1], adjusted[2], 1f,
            red, green, blue, 1f, mode, 1f, scratch, format == PixelTileFormat.PREMULTIPLIED_SRGB_8888)
        return scratch
    }
    private fun maskWeight(mask: MaskTileSurfaceSnapshot?, x: Int, y: Int): Float = mask?.let {
        val mx = ((x + .5f) * it.logicalWidth / width).toInt().coerceIn(0, it.logicalWidth - 1)
        val my = ((y + .5f) * it.logicalHeight / height).toInt().coerceIn(0, it.logicalHeight - 1)
        it.alphaAt(mx, my) / 255f
    } ?: 1f
    private fun maskGenerations(mask: MaskTileSurfaceSnapshot, area: PixelRect): List<Pair<PixelTileKey, Long?>> = buildList {
        fun mx(x: Int) = ((x + .5f) * mask.logicalWidth / width).toInt().coerceIn(0, mask.logicalWidth - 1)
        fun my(y: Int) = ((y + .5f) * mask.logicalHeight / height).toInt().coerceIn(0, mask.logicalHeight - 1)
        for (y in my(area.top) / mask.tileSize..my(area.bottom - 1) / mask.tileSize)
            for (x in mx(area.left) / mask.tileSize..mx(area.right - 1) / mask.tileSize) {
                val key = PixelTileKey(x, y); add(key to mask.generationAt(key))
            }
    }
}
