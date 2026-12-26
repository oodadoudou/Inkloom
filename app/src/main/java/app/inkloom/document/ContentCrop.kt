package app.inkloom.document

import android.graphics.Bitmap

/** Where a page's content is, found in a small picture of it. */
internal object ContentCrop {
    /** The crop round what is not transparent in [picture], which shows [crop] of the page; null when it is empty. */
    fun around(picture: Bitmap, crop: PageCrop): PageCrop? {
        val width = picture.width; val height = picture.height
        val pixels = IntArray(width * height).also { picture.getPixels(it, 0, width, 0, 0, width, height) }
        var left = width; var top = height; var right = -1; var bottom = -1
        for (y in 0 until height) for (x in 0 until width) if (pixels[y * width + x] ushr 24 != 0) {
            left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
        }
        if (right < 0) return null
        val shown = PageCropTransform.normalized(crop)
        // One pixel of room on each side: an edge may be fainter than the picture can show.
        val across = span(left - 1, right + 2, width, shown.left, shown.right); val down = span(top - 1, bottom + 2, height, shown.top, shown.bottom)
        return PageCrop(across.first, down.first, across.second, down.second)
    }

    /** Pixels [from] until [to] of [count] as fractions between [start] and [end], widened evenly to the least a crop can be. */
    private fun span(from: Int, to: Int, count: Int, start: Float, end: Float): Pair<Float, Float> {
        val low = start + (end - start) * from.coerceAtLeast(0) / count; val high = start + (end - start) * to.coerceAtMost(count) / count
        val least = PageCropTransform.MIN_SIZE
        if (high - low >= least) return low to high
        val first = ((low + high - least) / 2f).coerceIn(0f, 1f - least)
        return first to first + least
    }
}
