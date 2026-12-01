package app.inkloom.document

import kotlin.math.floor
import kotlin.math.roundToInt

/** CSP's Image sequence file types that Android writes. */
enum class SequenceImageFormat(val extension: String) { BMP("bmp"), JPEG("jpg"), PNG("png"), WEBP("webp") }

/**
 * CSP's Export animation settings: the output width (the height keeps the page's proportions), the
 * frames exported ([start] to [end], from 0), and the frame rate, which changes how many images are
 * written, never how long the animation runs. GIF adds the loop count (0 for unlimited), dithering
 * and transparency; animated WebP transparency and lossless or [webpQuality]; image sequences the
 * file type and CSP's file prefix, separator, suffix and start number.
 */
data class AnimationExportOptions(
    val width: Int,
    val start: Int = 0,
    val end: Int? = null,
    val frameRate: Int? = null,
    val loops: Int = 0,
    val dithering: Boolean = false,
    val transparency: Boolean = false,
    val imageFormat: SequenceImageFormat = SequenceImageFormat.PNG,
    val jpegQuality: Int = 90,
    val prefix: String = "",
    val suffix: String = "",
    val separator: String = "",
    val startNumber: Int = 1,
    val webpLossless: Boolean = true,
    val webpQuality: Int = 80,
    /** CSP's Apply 2D camera effects: the camera frames each exported image. */
    val applyCamera: Boolean = true,
)

/** The images an export writes and how long each one shows. */
object AnimationExportFrames {
    /**
     * The frames of [clip] in the chosen range, resampled to the chosen frame rate: as many images
     * as that rate gives over the range's running time, each the frame playing at its moment.
     */
    fun states(page: InkPage, clip: String, options: AnimationExportOptions): Pair<List<FrameState>, Int> {
        val all = AnimationClock.states(page, clip).let { states -> if (options.applyCamera) states else states.map { it.copy(camera = null) } }
        val source = AnimationClock.frameRate(page, clip)
        val rate = (options.frameRate ?: source).coerceIn(1, 60)
        if (all.isEmpty()) return emptyList<FrameState>() to rate
        val first = options.start.coerceIn(0, all.lastIndex)
        val last = (options.end ?: all.lastIndex).coerceIn(first, all.lastIndex)
        val length = last - first + 1
        if (rate == source) return all.subList(first, last + 1) to rate
        val count = (length * rate / source.toDouble()).roundToInt().coerceAtLeast(1)
        return List(count) { i -> all[first + floor(i * source / rate.toDouble()).toInt().coerceAtMost(length - 1)] } to rate
    }

    /** Frames in a row that look the same, joined, with their hundredths of a second at [rate]. */
    fun runs(states: List<FrameState>, rate: Int): List<Pair<FrameRun, Int>> {
        val runs = AnimationClock.runs(states)
        return runs.zip(AnimationClock.delaysCentiseconds(runs, rate))
    }

    /**
     * CSP's sequence file name for image [index] (from 0) of [count]: prefix, number and suffix joined by
     * the separator, or by spaces when there is none; the number counts from the start number.
     */
    fun fileName(options: AnimationExportOptions, index: Int, count: Int): String {
        val lastNumber = options.startNumber + count - 1
        val number = (options.startNumber + index).toString().padStart(maxOf(4, lastNumber.toString().length), '0')
        val glue = options.separator.ifEmpty { " " }
        return listOf(options.prefix, number, options.suffix).filter { it.isNotEmpty() }.joinToString(glue) + "." + options.imageFormat.extension
    }
}
