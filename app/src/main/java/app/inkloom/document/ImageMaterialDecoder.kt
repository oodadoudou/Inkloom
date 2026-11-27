package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlin.math.ceil

/**
 * Decodes an image material no larger than the layer needs: the size it is shown at, and never
 * more than [MAX_SIDE] pixels a side, so memory stays bounded however large the file is.
 */
internal object ImageMaterialDecoder {
    const val MAX_SIDE = 2048

    fun decode(material: LayerGenerator.ImageMaterial): PatternImage {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(material.assetPath, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The material image could not be read" }
        val target = neededSide(material, maxOf(bounds.outWidth, bounds.outHeight))
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        val decoded = requireNotNull(BitmapFactory.decodeFile(material.assetPath, BitmapFactory.Options().apply {
            inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888
        })) { "The material image could not be read" }
        val longest = maxOf(decoded.width, decoded.height)
        val bitmap = if (longest <= target) decoded else Bitmap.createScaledBitmap(decoded,
            (decoded.width.toLong() * target / longest).toInt().coerceAtLeast(1),
            (decoded.height.toLong() * target / longest).toInt().coerceAtLeast(1), true).also { if (it !== decoded) decoded.recycle() }
        try {
            val straight = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(straight, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return PatternImage(bitmap.width, bitmap.height, IntArray(straight.size) { premultiply(straight[it]) })
        } finally { bitmap.recycle() }
    }

    /** The longest side, in image pixels, worth decoding for the material's scale. */
    fun neededSide(material: LayerGenerator.ImageMaterial, fileSide: Int): Int =
        ceil(fileSide * material.scale.coerceIn(LayerGenerator.ImageMaterial.MIN_SCALE, 1f)).toInt().coerceIn(16, MAX_SIDE).coerceAtMost(fileSide.coerceAtLeast(1))

    private fun premultiply(argb: Int): Int {
        val a = argb ushr 24 and 255
        if (a == 255) return argb
        if (a == 0) return 0
        fun channel(shift: Int) = ((argb ushr shift and 255) * a + 127) / 255
        return (a shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
