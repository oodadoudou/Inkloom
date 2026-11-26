package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/** Runs a whole-pixel filter over a layer: straight ARGB in, hard pixels out. */
internal object RasterPixelArtFilter {
    fun apply(source: PixelTileSurfaceSnapshot, effect: RasterImageFilter.Effect.PixelArt, selection: MaskTileSurfaceSnapshot?): PixelTileSurface {
        val width = source.logicalWidth; val height = source.logicalHeight
        val straight = app.inkloom.pixel.PixelSurfaces.straight(source)
        val mask = selection?.let { m -> app.inkloom.pixel.PixelBrushes.selection(width, height, m.logicalWidth, m.logicalHeight, m::alphaAt) }
        val filtered = app.inkloom.pixel.PixelFilters.apply(effect.kind, straight, width, height, mask, effect.colorArgb, effect.size, effect.angle)
        return app.inkloom.pixel.PixelSurfaces.surface(width, height, filtered, source.tileSize)
    }
}
