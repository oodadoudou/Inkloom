package app.inkloom.engine.v5.tools

import android.graphics.Bitmap
import android.graphics.Rect

/** Coarse-grained JNI entry points for bounded raster work that Android's software Canvas cannot
 * execute with RuntimeShader. Pixel buffers never cross into Kotlin. */
object NativeRasterOps {
    fun affineSelectionTile(source: Any, sourceAlpha: ByteArray, sourceLeft: Int, sourceTop: Int, sourceWidth: Int, sourceHeight: Int,
                            destination: Any, destinationAlpha: ByteArray, tileLeft: Int, tileTop: Int, stride: Int, width: Int, height: Int,
                            inverse: FloatArray, interpolation: Int, highPrecision: Boolean): Boolean = nativeLibraryLoaded &&
        nativeAffineSelectionTile(source, sourceAlpha, sourceLeft, sourceTop, sourceWidth, sourceHeight, destination, destinationAlpha,
            tileLeft, tileTop, stride, width, height, inverse, interpolation, highPrecision)
    private external fun nativeAffineSelectionTile(source: Any, sourceAlpha: ByteArray, sourceLeft: Int, sourceTop: Int, sourceWidth: Int, sourceHeight: Int,
        destination: Any, destinationAlpha: ByteArray, tileLeft: Int, tileTop: Int, stride: Int, width: Int, height: Int,
        inverse: FloatArray, interpolation: Int, highPrecision: Boolean): Boolean

    /** Resamples one bounded alpha ROI through an inverse affine transform. -1 selects the JVM oracle. */
    fun affineSelectionAlpha(input: ByteArray, sourceLeft: Int, sourceTop: Int, sourceWidth: Int, sourceHeight: Int,
                             output: ByteArray, left: Int, top: Int, width: Int, height: Int, inverse: FloatArray, interpolation: Int): Int =
        if (nativeLibraryLoaded) nativeAffineSelectionAlpha(input, sourceLeft, sourceTop, sourceWidth, sourceHeight,
            output, left, top, width, height, inverse, interpolation) else -1

    private external fun nativeAffineSelectionAlpha(input: ByteArray, sourceLeft: Int, sourceTop: Int, sourceWidth: Int, sourceHeight: Int,
        output: ByteArray, left: Int, top: Int, width: Int, height: Int, inverse: FloatArray, interpolation: Int): Int

    fun translatedSelectionAlpha(input: ByteArray, stride: Int, output: ByteArray, width: Int, height: Int,
                                 weightsX: FloatArray, weightsY: FloatArray): Int =
        if (nativeLibraryLoaded) nativeTranslatedSelectionAlpha(input, stride, output, width, height, weightsX, weightsY) else -1

    private external fun nativeTranslatedSelectionAlpha(input: ByteArray, stride: Int, output: ByteArray,
        width: Int, height: Int, weightsX: FloatArray, weightsY: FloatArray): Int

    /**
     * Composites one dirty rectangle from an immutable premultiplied source tile into a mutable
     * premultiplied destination tile. Returning false lets host-side JVM tests use the exact
     * Kotlin reference implementation when the Android native library is unavailable.
     */
    fun compositePremultipliedTile(
        destination: IntArray,
        source: IntArray,
        stride: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        blendMode: Int,
    ): Boolean = nativeLibraryLoaded && nativeCompositePremultipliedTile(
        destination,
        source,
        stride,
        left,
        top,
        right,
        bottom,
        blendMode,
    )

    /**
     * Turns an owned contribution tile into a complete immutable document tile in place.
     * The low bits contain the alpha pixel count and [MATERIALIZE_CHANGED_FLAG] reports whether
     * the result differs from the backdrop. -1 means the native path is unavailable.
     */
    fun materializePremultipliedTile(
        contribution: IntArray,
        backdrop: IntArray,
        stride: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        blendMode: Int,
    ): Int = if (nativeLibraryLoaded) nativeMaterializePremultipliedTile(
        contribution, backdrop, stride, left, top, right, bottom, blendMode,
    ) else -1

    /** -1 means unavailable/invalid, 0 means executed without a changed pixel, 1 means changed. */
    fun depositRoundWet(
        destination: IntArray,
        stride: Int,
        tileLeft: Int,
        tileTop: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        centerX: Float,
        centerY: Float,
        outerRadius: Float,
        innerRadius: Float,
        inverseEdge: Float,
        baseDeposition: Float,
        transferMode: Int,
        reservoirAlpha: Float,
        reservoirRed: Float,
        reservoirGreen: Float,
        reservoirBlue: Float,
        opacityLimit: Float = 1f,
    ): Int = if (nativeLibraryLoaded) nativeDepositRoundWet(
        destination,
        stride,
        tileLeft,
        tileTop,
        left,
        top,
        right,
        bottom,
        centerX,
        centerY,
        outerRadius,
        innerRadius,
        inverseEdge,
        baseDeposition,
        transferMode,
        reservoirAlpha,
        reservoirRed,
        reservoirGreen,
        reservoirBlue, opacityLimit,
    ) else -1

    /** Textured wet deposition; -1 means fall back to the Kotlin reference implementation. */
    fun depositTexturedWet(
        destination: IntArray,
        stride: Int,
        tileLeft: Int,
        tileTop: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        centerX: Float,
        centerY: Float,
        radiusX: Float,
        radiusY: Float,
        cosine: Float,
        sine: Float,
        outerRadius: Float,
        innerRadius: Float,
        inverseEdge: Float,
        tip: ByteArray?,
        tipWidth: Int,
        tipHeight: Int,
        grain: ByteArray?,
        grainWidth: Int,
        grainHeight: Int,
        grainDensity: Float,
        grainCosine: Float,
        grainSine: Float,
        grainWavelength: Float,
        grainMovement: Float,
        grainPhaseX: Float,
        grainPhaseY: Float,
        baseDeposition: Float,
        transferMode: Int,
        reservoirAlpha: Float,
        reservoirRed: Float,
        reservoirGreen: Float,
        reservoirBlue: Float,
        opacityLimit: Float = 1f,
    ): Int = if (nativeLibraryLoaded) nativeDepositTexturedWet(
        destination, stride, tileLeft, tileTop, left, top, right, bottom,
        centerX, centerY, radiusX, radiusY, cosine, sine,
        outerRadius, innerRadius, inverseEdge,
        tip, tipWidth, tipHeight, grain, grainWidth, grainHeight,
        grainDensity, grainCosine, grainSine, grainWavelength, grainMovement,
        grainPhaseX, grainPhaseY, baseDeposition, transferMode,
        reservoirAlpha, reservoirRed, reservoirGreen, reservoirBlue, opacityLimit,
    ) else -1

    /** Exact bounded dual-stream alpha accumulation; false leaves the destination untouched. */
    fun accumulateStampCoverage(
        destination: ByteArray, stride: Int, tileLeft: Int, tileTop: Int,
        left: Int, top: Int, right: Int, bottom: Int,
        centerX: Float, centerY: Float, radiusX: Float, radiusY: Float,
        cosine: Float, sine: Float, depositedAlpha: Float,
        tip: ByteArray, tipWidth: Int, tipHeight: Int,
        grain: ByteArray?, grainWidth: Int, grainHeight: Int,
        grainDensity: Float, grainCosine: Float, grainSine: Float,
        grainWavelength: Float, grainMovement: Float, grainPhaseX: Float, grainPhaseY: Float,
    ): Boolean = nativeLibraryLoaded && nativeAccumulateStampCoverage(
        destination, stride, tileLeft, tileTop, left, top, right, bottom,
        centerX, centerY, radiusX, radiusY, cosine, sine, depositedAlpha,
        tip, tipWidth, tipHeight, grain, grainWidth, grainHeight,
        grainDensity, grainCosine, grainSine, grainWavelength, grainMovement, grainPhaseX, grainPhaseY,
    )

    private external fun nativeAccumulateStampCoverage(
        destination: ByteArray, stride: Int, tileLeft: Int, tileTop: Int,
        left: Int, top: Int, right: Int, bottom: Int,
        centerX: Float, centerY: Float, radiusX: Float, radiusY: Float,
        cosine: Float, sine: Float, depositedAlpha: Float,
        tip: ByteArray, tipWidth: Int, tipHeight: Int,
        grain: ByteArray?, grainWidth: Int, grainHeight: Int,
        grainDensity: Float, grainCosine: Float, grainSine: Float,
        grainWavelength: Float, grainMovement: Float, grainPhaseX: Float, grainPhaseY: Float,
    ): Boolean

    /** Exact bounded uniform-glaze source-over deposition; false leaves the destination untouched. */
    fun depositUniformStamp(
        destination: IntArray, stride: Int, tileLeft: Int, tileTop: Int,
        left: Int, top: Int, right: Int, bottom: Int,
        centerX: Float, centerY: Float, radiusX: Float, radiusY: Float,
        cosine: Float, sine: Float, depositedAlpha: Float,
        tip: ByteArray, tipWidth: Int, tipHeight: Int,
        grain: ByteArray?, grainWidth: Int, grainHeight: Int,
        grainDensity: Float, grainCosine: Float, grainSine: Float,
        grainWavelength: Float, grainMovement: Float, grainPhaseX: Float, grainPhaseY: Float, color: Int,
    ): Boolean = nativeLibraryLoaded && nativeDepositUniformStamp(
        destination, stride, tileLeft, tileTop, left, top, right, bottom,
        centerX, centerY, radiusX, radiusY, cosine, sine, depositedAlpha,
        tip, tipWidth, tipHeight, grain, grainWidth, grainHeight,
        grainDensity, grainCosine, grainSine, grainWavelength, grainMovement, grainPhaseX, grainPhaseY, color,
    )

    private external fun nativeDepositUniformStamp(
        destination: IntArray, stride: Int, tileLeft: Int, tileTop: Int,
        left: Int, top: Int, right: Int, bottom: Int,
        centerX: Float, centerY: Float, radiusX: Float, radiusY: Float,
        cosine: Float, sine: Float, depositedAlpha: Float,
        tip: ByteArray, tipWidth: Int, tipHeight: Int,
        grain: ByteArray?, grainWidth: Int, grainHeight: Int,
        grainDensity: Float, grainCosine: Float, grainSine: Float,
        grainWavelength: Float, grainMovement: Float, grainPhaseX: Float, grainPhaseY: Float, color: Int,
    ): Boolean

    fun compositeDualCoverage(
        destination: IntArray, primary: ByteArray?, secondary: ByteArray?, stride: Int,
        left: Int, top: Int, right: Int, bottom: Int, mode: Int, color: Int, erase: Boolean,
    ): Boolean = nativeLibraryLoaded && nativeCompositeDualCoverage(
        destination, primary, secondary, stride, left, top, right, bottom, mode, color, erase,
    )

    private external fun nativeCompositeDualCoverage(
        destination: IntArray, primary: ByteArray?, secondary: ByteArray?, stride: Int,
        left: Int, top: Int, right: Int, bottom: Int, mode: Int, color: Int, erase: Boolean,
    ): Boolean

    /** Bounded rectangle copy without interpreted Kotlin work for every scanline. */
    fun copyPixelRows(
        source: IntArray, destination: IntArray, sourceOffset: Int, destinationOffset: Int,
        width: Int, height: Int, sourceStride: Int, destinationStride: Int,
    ): Boolean = nativeLibraryLoaded && nativeCopyPixelRows(
        source, destination, sourceOffset, destinationOffset, width, height, sourceStride, destinationStride,
    )

    private external fun nativeCopyPixelRows(
        source: IntArray, destination: IntArray, sourceOffset: Int, destinationOffset: Int,
        width: Int, height: Int, sourceStride: Int, destinationStride: Int,
    ): Boolean

    /** Same quantization as unpremultiply + Bitmap.setPixels, in one bounded native write. */
    fun writePremultipliedBitmap(bitmap: Bitmap, pixels: IntArray): Boolean =
        nativeLibraryLoaded && bitmap.isMutable && nativeWritePremultipliedBitmap(bitmap, pixels)

    private external fun nativeWritePremultipliedBitmap(bitmap: Bitmap, pixels: IntArray): Boolean

    fun unpremultiplyInPlace(pixels: IntArray): Boolean =
        nativeLibraryLoaded && nativeUnpremultiplyInPlace(pixels)

    /** RGBA footprint averages; false uses the host reference implementation. */
    fun samplePigmentBuckets(pixels: IntArray, width: Int, height: Int, columns: Int, rows: Int, output: FloatArray): Boolean =
        nativeLibraryLoaded && nativeSamplePigmentBuckets(pixels, width, height, columns, rows, output)

    private external fun nativeSamplePigmentBuckets(pixels: IntArray, width: Int, height: Int, columns: Int, rows: Int, output: FloatArray): Boolean

    fun premultiplyInPlace(pixels: IntArray): Boolean =
        nativeLibraryLoaded && nativePremultiplyInPlace(pixels)

    /** Returns -1 when native execution is unavailable. */
    fun nonTransparentPixelCount(pixels: IntArray): Int =
        if (nativeLibraryLoaded) nativeNonTransparentPixelCount(pixels) else -1

    /** Stable architecture-independent A,R,G,B FNV-1a hash, or null off Android. */
    fun hashPremultipliedPixels(pixels: IntArray): Long? =
        if (nativeLibraryLoaded) nativeHashPremultipliedPixels(pixels) else null

    fun alphaBounds(source: Bitmap): Rect? {
        if (nativeLibraryLoaded) return nativeAlphaBounds(source).toRectOrNull()
        // Host-side tests: the bounds of non-zero alpha, in Kotlin.
        val row = IntArray(source.width)
        var left = source.width; var top = source.height; var right = -1; var bottom = -1
        for (y in 0 until source.height) {
            source.getPixels(row, 0, source.width, 0, y, source.width, 1)
            for (x in row.indices) if (row[x] ushr 24 != 0) {
                if (x < left) left = x; if (x > right) right = x
                if (y < top) top = y; bottom = y
            }
        }
        return if (right < 0) null else Rect(left, top, right + 1, bottom + 1)
    }

    fun isAlphaEmpty(source: Bitmap): Boolean = if (nativeLibraryLoaded) nativeIsAlphaEmpty(source) else
        IntArray(source.width).let { row -> (0 until source.height).all { y ->
            source.getPixels(row, 0, source.width, 0, y, source.width, 1); row.all { it ushr 24 == 0 } } }

    fun nonEmptyAlphaTiles(source: Bitmap, tileSize: Int): IntArray =
        nativeNonEmptyAlphaTiles(source, tileSize)

    fun boundaryAlpha(source: Bitmap, destination: Bitmap): Boolean {
        if (nativeLibraryLoaded) return nativeBoundaryAlpha(source, destination)
        // Host-side tests: the native one-pixel inner edge, in Kotlin.
        if (source.width != destination.width || source.height != destination.height) return false
        val width = source.width; val height = source.height
        val pixels = IntArray(width * height).also { source.getPixels(it, 0, width, 0, 0, width, height) }
        fun selected(x: Int, y: Int) = x in 0 until width && y in 0 until height && (pixels[y * width + x] ushr 24) >= 128
        var nonEmpty = false
        val out = IntArray(pixels.size) { index ->
            val x = index % width; val y = index / width
            val edge = selected(x, y) && !(selected(x - 1, y) && selected(x + 1, y) && selected(x, y - 1) && selected(x, y + 1))
            if (edge) { nonEmpty = true; -1 } else 0
        }
        destination.setPixels(out, 0, width, 0, 0, width, height)
        return nonEmpty
    }

    /** [shape] -1 grows by four neighbours, [MORPH_ROUND] with round corners, [MORPH_SQUARE] with square ones. */
    fun morphAlpha(source: Bitmap, destination: Bitmap, radius: Int, dilate: Boolean, shape: Int = -1): Boolean {
        if (nativeLibraryLoaded) return nativeMorphAlpha(source, destination, radius, dilate, shape)
        // Host-side tests: the same morphology in Kotlin ([MaskMorphology]).
        if (source.width != destination.width || source.height != destination.height) return false
        val width = source.width; val height = source.height
        val pixels = IntArray(width * height).also { source.getPixels(it, 0, width, 0, 0, width, height) }
        val result = MaskMorphology.morph(BooleanArray(pixels.size) { (pixels[it] ushr 24) >= 128 }, width, height,
            radius.coerceAtLeast(0), dilate, if (radius <= 0) -1 else shape)
        destination.setPixels(IntArray(result.size) { if (result[it]) -1 else 0 }, 0, width, 0, 0, width, height)
        return result.any { it }
    }
    /** Host-side tests: the native selection multiply, in Kotlin, on unpremultiplied pixels (alpha scaled, colour kept). */
    private fun applySelectionAlphaInKotlin(target: Bitmap, selection: Bitmap, globalLeft: Int, globalTop: Int, contentWidth: Int,
                                            contentHeight: Int, surfaceWidth: Int, surfaceHeight: Int): Boolean {
        if (surfaceWidth <= 0 || surfaceHeight <= 0 || selection.width == 0 || selection.height == 0) return false
        val width = contentWidth.coerceIn(0, target.width); val height = contentHeight.coerceIn(0, target.height)
        val row = IntArray(width)
        for (y in 0 until height) {
            target.getPixels(row, 0, width, 0, y, width, 1)
            val globalY = globalTop + y
            for (x in 0 until width) {
                val globalX = globalLeft + x
                val coverage = if (globalY !in 0 until surfaceHeight || globalX !in 0 until surfaceWidth) 0 else
                    selection.getPixel(minOf(selection.width - 1, (globalX.toLong() * selection.width / surfaceWidth).toInt()),
                        minOf(selection.height - 1, (globalY.toLong() * selection.height / surfaceHeight).toInt())) ushr 24
                val alpha = ((row[x] ushr 24) * coverage + 127) / 255
                row[x] = if (alpha == 0) 0 else (alpha shl 24) or (row[x] and 0xffffff)
            }
            target.setPixels(row, 0, width, 0, y, width, 1)
        }
        return true
    }
    const val MORPH_ROUND = 0
    const val MORPH_SQUARE = 1

    fun applySelectionAlpha(
        target: Bitmap,
        selection: Bitmap,
        globalLeft: Int,
        globalTop: Int,
        contentWidth: Int,
        contentHeight: Int,
        surfaceWidth: Int,
        surfaceHeight: Int,
    ): Boolean = if (!nativeLibraryLoaded) applySelectionAlphaInKotlin(target, selection, globalLeft, globalTop, contentWidth, contentHeight,
        surfaceWidth, surfaceHeight) else nativeApplySelectionAlpha(
        target,
        selection,
        globalLeft,
        globalTop,
        contentWidth,
        contentHeight,
        surfaceWidth,
        surfaceHeight,
    )

    fun floodFill(
        source: Bitmap,
        destination: Bitmap,
        startX: Int,
        startY: Int,
        tolerance: Int,
        closeGapPixels: Int,
        areaScalingPixels: Int,
        targetColor: Int?,
        expansionShape: Int,
        antiAlias: Boolean,
    ): Rect? = if (!nativeLibraryLoaded && closeGapPixels == 0 && areaScalingPixels == 0)
        kotlinFloodFill(source, destination, startX, startY, tolerance, targetColor, antiAlias)
    else nativeFloodFill(
        source,
        destination,
        startX,
        startY,
        tolerance,
        closeGapPixels,
        areaScalingPixels,
        targetColor != null,
        targetColor ?: 0,
        expansionShape,
        antiAlias,
    ).toRectOrNull()

    /** The native flood without Close gap or Area scaling, line for line, where the native library is not loaded (host-side tests). */
    private fun kotlinFloodFill(source: Bitmap, destination: Bitmap, startX: Int, startY: Int, tolerance: Int,
                                targetColor: Int?, antiAlias: Boolean): Rect? {
        val width = source.width; val height = source.height
        if (startX !in 0 until width || startY !in 0 until height) return null
        val pixels = IntArray(width * height).also { source.getPixels(it, 0, width, 0, 0, width, height) }
        val target = targetColor ?: pixels[startY * width + startX]
        val limit = tolerance.coerceIn(0, 255)
        fun difference(index: Int) = app.inkloom.engine.v5.fill.BucketRegion.difference(pixels[index], target)
        if (difference(startY * width + startX) > limit) return null
        val selected = BooleanArray(pixels.size)
        val stack = ArrayDeque<Int>().apply { add(startY * width + startX) }
        while (stack.isNotEmpty()) {
            val index = stack.removeLast()
            if (selected[index] || difference(index) > limit) continue
            selected[index] = true
            val x = index % width
            if (x > 0) stack.add(index - 1)
            if (x + 1 < width) stack.add(index + 1)
            if (index >= width) stack.add(index - width)
            if (index + width < pixels.size) stack.add(index + width)
        }
        val output = IntArray(pixels.size)
        var left = width; var top = height; var right = -1; var bottom = -1
        for (y in 0 until height) for (x in 0 until width) {
            val index = y * width + x
            var value = if (selected[index]) 255 else 0
            if (value == 0 && antiAlias) {
                val difference = difference(index)
                if (difference > limit && difference < 255) {
                    edge@ for (dy in -1..1) for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val ix = x + dx; val iy = y + dy; val ox = x - dx; val oy = y - dy
                        if (ix !in 0 until width || iy !in 0 until height || ox !in 0 until width || oy !in 0 until height) continue
                        if (!selected[iy * width + ix]) continue
                        if (difference(oy * width + ox) >= difference + 32) { value = 255 * (255 - difference) / (255 - limit); break@edge }
                    }
                }
            }
            output[index] = (value shl 24) or (value shl 16) or (value shl 8) or value
            if (value == 0) continue
            if (x < left) left = x; if (x > right) right = x
            if (y < top) top = y; if (y > bottom) bottom = y
        }
        destination.setPixels(output, 0, width, 0, 0, width, height)
        return if (right < left) null else Rect(left, top, right + 1, bottom + 1)
    }

    private external fun nativeAlphaBounds(source: Bitmap): IntArray
    private external fun nativeIsAlphaEmpty(source: Bitmap): Boolean
    private external fun nativeNonEmptyAlphaTiles(source: Bitmap, tileSize: Int): IntArray
    private external fun nativeBoundaryAlpha(source: Bitmap, destination: Bitmap): Boolean
    private external fun nativeMorphAlpha(source: Bitmap, destination: Bitmap, radius: Int, dilate: Boolean, shape: Int): Boolean
    private external fun nativeApplySelectionAlpha(
        target: Bitmap,
        selection: Bitmap,
        globalLeft: Int,
        globalTop: Int,
        contentWidth: Int,
        contentHeight: Int,
        surfaceWidth: Int,
        surfaceHeight: Int,
    ): Boolean
    private external fun nativeFloodFill(
        source: Bitmap,
        destination: Bitmap,
        startX: Int,
        startY: Int,
        tolerance: Int,
        closeGapPixels: Int,
        areaScalingPixels: Int,
        hasTargetColor: Boolean,
        targetColor: Int,
        expansionShape: Int,
        antiAlias: Boolean,
    ): IntArray
    private external fun nativeCompositePremultipliedTile(
        destination: IntArray,
        source: IntArray,
        stride: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        blendMode: Int,
    ): Boolean
    private external fun nativeDepositRoundWet(
        destination: IntArray,
        stride: Int,
        tileLeft: Int,
        tileTop: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        centerX: Float,
        centerY: Float,
        outerRadius: Float,
        innerRadius: Float,
        inverseEdge: Float,
        baseDeposition: Float,
        transferMode: Int,
        reservoirAlpha: Float,
        reservoirRed: Float,
        reservoirGreen: Float,
        reservoirBlue: Float,
        opacityLimit: Float,
    ): Int
    private external fun nativeDepositTexturedWet(
        destination: IntArray,
        stride: Int,
        tileLeft: Int,
        tileTop: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        centerX: Float,
        centerY: Float,
        radiusX: Float,
        radiusY: Float,
        cosine: Float,
        sine: Float,
        outerRadius: Float,
        innerRadius: Float,
        inverseEdge: Float,
        tip: ByteArray?,
        tipWidth: Int,
        tipHeight: Int,
        grain: ByteArray?,
        grainWidth: Int,
        grainHeight: Int,
        grainDensity: Float,
        grainCosine: Float,
        grainSine: Float,
        grainWavelength: Float,
        grainMovement: Float,
        grainPhaseX: Float,
        grainPhaseY: Float,
        baseDeposition: Float,
        transferMode: Int,
        reservoirAlpha: Float,
        reservoirRed: Float,
        reservoirGreen: Float,
        reservoirBlue: Float,
        opacityLimit: Float,
    ): Int
    private external fun nativeMaterializePremultipliedTile(
        contribution: IntArray,
        backdrop: IntArray,
        stride: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        blendMode: Int,
    ): Int
    private external fun nativeUnpremultiplyInPlace(pixels: IntArray): Boolean
    private external fun nativePremultiplyInPlace(pixels: IntArray): Boolean
    private external fun nativeNonTransparentPixelCount(pixels: IntArray): Int
    private external fun nativeHashPremultipliedPixels(pixels: IntArray): Long

    const val MATERIALIZE_CHANGED_FLAG: Int = 1 shl 30
    private fun IntArray.toRectOrNull(): Rect? = takeIf { size == 4 && it[0] >= 0 && it[1] >= 0 && it[2] > it[0] && it[3] > it[1] }
        ?.let { Rect(it[0], it[1], it[2], it[3]) }

    private val nativeLibraryLoaded = runCatching {
        System.loadLibrary("inkloom_engine_v5")
    }.isSuccess
}
