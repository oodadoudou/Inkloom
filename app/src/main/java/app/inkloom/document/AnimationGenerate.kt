package app.inkloom.document

import app.inkloom.pixel.MotionHelpers
import app.inkloom.pixel.PixelSurfaces
import app.inkloom.pixel.SpriteSheet

/** New cels made from pixels (motion helpers, sprite sheets), prepared off the UI thread as one undoable edit. */
internal object AnimationGenerate {
    /** A motion loop made from the shown cel, inserted after it. */
    fun motion(assets: DocumentAssetService, page: InkPage, folderId: String, kind: MotionHelpers.Kind, name: String): PreparedPageGeometry {
        val folder = requireNotNull(page.layers.firstOrNull { it.id == folderId }?.animation) { "No animation folder" }
        val cel = page.layers.firstOrNull { it.id == folder.current }
        val reference = requireNotNull(cel?.rasterTileSurface) { "Draw on the cel first" }
        val snapshot = assets.loadRasterTileSurface(reference).snapshot()
        val w = snapshot.logicalWidth; val h = snapshot.logicalHeight
        val frames = MotionHelpers.frames(kind, PixelSurfaces.straight(snapshot), w, h)
        return prepared(assets, page, folderId, frames.map { PixelSurfaces.surface(w, h, it) }, name)
    }

    /** The shown cel with the colours of [ramp] cycling, one frame per colour, inserted after it. */
    fun colorCycle(assets: DocumentAssetService, page: InkPage, folderId: String, ramp: List<Int>, name: String): PreparedPageGeometry {
        val folder = requireNotNull(page.layers.firstOrNull { it.id == folderId }?.animation) { "No animation folder" }
        val reference = requireNotNull(page.layers.firstOrNull { it.id == folder.current }?.rasterTileSurface) { "Draw on the cel first" }
        require(ramp.distinct().size >= 2) { "Choose a color set with at least two colors" }
        val snapshot = assets.loadRasterTileSurface(reference).snapshot()
        val w = snapshot.logicalWidth; val h = snapshot.logicalHeight
        // The first frame is the cel as drawn, so the loop adds the other steps.
        val frames = MotionHelpers.colorCycle(PixelSurfaces.straight(snapshot), ramp).drop(1)
        return prepared(assets, page, folderId, frames.map { PixelSurfaces.surface(w, h, it) }, name)
    }

    /** A sprite sheet cut into cells the size of the picture, inserted after the shown cel. */
    fun sheet(assets: DocumentAssetService, page: InkPage, folderId: String, sheet: IntArray, sheetWidth: Int, sheetHeight: Int, name: String): PreparedPageGeometry {
        val size = PagePngExportSize.from(page)
        val cellW = size.width; val cellH = size.height
        require(sheetWidth >= cellW && sheetHeight >= cellH) { "The sheet is smaller than one ${cellW}×$cellH frame" }
        val cells = SpriteSheet.slice(sheet, sheetWidth, sheetHeight, cellW, cellH, SpriteSheet.gap(sheetWidth, sheetHeight, cellW, cellH))
        require(cells.isNotEmpty()) { "No frames in the sheet" }
        return prepared(assets, page, folderId, cells.map { PixelSurfaces.surface(cellW, cellH, it) }, name)
    }

    private fun prepared(assets: DocumentAssetService, page: InkPage, folderId: String,
                         surfaces: List<app.inkloom.engine.v5.surface.PixelTileSurface>, name: String): PreparedPageGeometry {
        val refs = mutableListOf<RasterTileSurfaceRef>()
        try {
            surfaces.forEach { refs += assets.saveRasterTileSurface(it) }
            val after = AnimationEdits.insertCels(page, folderId, refs, name)
            return PreparedPageGeometry(PageGeometryEdit(page, after)) { refs.forEach(assets::releaseRasterTileReservation) }
        } catch (failure: Throwable) {
            refs.forEach(assets::releaseRasterTileReservation); throw failure
        }
    }
}
