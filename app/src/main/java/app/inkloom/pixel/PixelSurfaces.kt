package app.inkloom.pixel

import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/** Between tile surfaces (premultiplied) and the straight ARGB arrays the pixel tools work on. */
object PixelSurfaces {
    fun straight(snapshot: PixelTileSurfaceSnapshot): IntArray {
        val pixels = snapshot.copyPremultipliedPixels(PixelRect(0, 0, snapshot.logicalWidth, snapshot.logicalHeight))
        return IntArray(pixels.size) { i ->
            val p = pixels[i]; val a = p ushr 24
            if (a == 0) 0 else if (a == 255) p else (a shl 24) or (((p ushr 16 and 255) * 255 / a).coerceAtMost(255) shl 16) or
                (((p ushr 8 and 255) * 255 / a).coerceAtMost(255) shl 8) or ((p and 255) * 255 / a).coerceAtMost(255)
        }
    }

    fun surface(width: Int, height: Int, argb: IntArray, tileSize: Int? = null): PixelTileSurface {
        require(argb.size == width * height)
        val result = if (tileSize != null) PixelTileSurface(width, height, tileSize) else PixelTileSurface(width, height)
        result.beginWrite("pixel art").use { write ->
            for (i in argb.indices) {
                val p = argb[i]; val a = p ushr 24
                if (a == 0) continue
                write.setPixel(i % width, i / width, if (a == 255) p else (a shl 24) or ((p ushr 16 and 255) * a / 255 shl 16) or
                    ((p ushr 8 and 255) * a / 255 shl 8) or ((p and 255) * a / 255))
            }
            write.commit().close()
        }
        return result
    }
}
