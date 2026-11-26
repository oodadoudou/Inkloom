package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/** Runs a whole-pixel filter over a layer: straight ARGB in, hard pixels out. */
internal object RasterPixelArtFilter {
    fun apply(source: PixelTileSurfaceSnapshot, effect: RasterImageFilter.Effect.PixelArt, selection: MaskTileSurfaceSnapshot?): PixelTileSurface {
        val width = source.logicalWidth; val height = source.logicalHeight
        val premultiplied = source.copyPremultipliedPixels(PixelRect(0, 0, width, height))
        val straight = IntArray(premultiplied.size) { i ->
            val p = premultiplied[i]; val a = p ushr 24
            if (a == 0) 0 else if (a == 255) p else (a shl 24) or (((p ushr 16 and 255) * 255 / a).coerceAtMost(255) shl 16) or
                (((p ushr 8 and 255) * 255 / a).coerceAtMost(255) shl 8) or ((p and 255) * 255 / a).coerceAtMost(255)
        }
        val mask = selection?.let { m -> app.inkloom.pixel.PixelBrushes.selection(width, height, m.logicalWidth, m.logicalHeight, m::alphaAt) }
        val filtered = app.inkloom.pixel.PixelFilters.apply(effect.kind, straight, width, height, mask, effect.colorArgb, effect.size)
        val result = PixelTileSurface(width, height, source.tileSize)
        result.beginWrite("pixel filter").use { write ->
            for (i in filtered.indices) {
                val p = filtered[i]; val a = p ushr 24
                if (a == 0) continue
                write.setPixel(i % width, i / width, if (a == 255) p else (a shl 24) or ((p ushr 16 and 255) * a / 255 shl 16) or
                    ((p ushr 8 and 255) * a / 255 shl 8) or ((p and 255) * a / 255))
            }
            write.commit().close()
        }
        return result
    }
}
