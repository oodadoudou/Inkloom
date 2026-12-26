package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.*

/** Tight visible bounds, independent of sparse tile allocation and working precision. */
fun selectionContentBounds(snapshot: PixelTileSurfaceSnapshot): PixelRect? {
    var left=snapshot.logicalWidth; var top=snapshot.logicalHeight; var right=0; var bottom=0
    // The outermost tiles come first: once they have set the box, the tiles inside it need no reading.
    val keys=snapshot.tileKeys
    if(keys.isEmpty()) return null
    val columns=keys.minOf { it.column }..keys.maxOf { it.column }; val rows=keys.minOf { it.row }..keys.maxOf { it.row }
    for(key in keys.sortedBy { minOf(it.column-columns.first,columns.last-it.column,it.row-rows.first,rows.last-it.row) }) {
        val x0=key.column*snapshot.tileSize; val y0=key.row*snapshot.tileSize
        val area=PixelRect(x0,y0,minOf(x0+snapshot.tileSize,snapshot.logicalWidth),minOf(y0+snapshot.tileSize,snapshot.logicalHeight))
        if(area.left>=left && area.top>=top && area.right<=right && area.bottom<=bottom) continue
        val rgba=if(snapshot.pixelFormat.isHighPrecision) null else snapshot.copyPremultipliedPixels(area)
        val f16=if(snapshot.pixelFormat.isHighPrecision) snapshot.copyPremultipliedF16(area) else null
        for(y in 0 until area.height) for(x in 0 until area.width) {
            val i=y*area.width+x
            val visible=if(f16!=null) PackedRgbaF16.alpha(f16[i])>0f else (rgba!![i] ushr 24)>0
            if(visible) { left=minOf(left,x0+x);top=minOf(top,y0+y);right=maxOf(right,x0+x+1);bottom=maxOf(bottom,y0+y+1) }
        }
    }
    return if(right>left && bottom>top) PixelRect(left,top,right,bottom) else null
}

/** The box of what is drawn on [snapshot] inside [selection], in its pixels, or null when that is nothing. */
fun selectedContentBounds(snapshot: PixelTileSurfaceSnapshot, selection: app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot): PixelRect? {
    val width = snapshot.logicalWidth; val height = snapshot.logicalHeight
    val reach = app.inkloom.engine.v5.surface.RasterSelectionContent.selectionBoundsInPixels(selection, width, height) ?: return null
    var left = width; var top = height; var right = 0; var bottom = 0
    for (key in snapshot.tileKeys) {
        val area = PixelRect(key.column * snapshot.tileSize, key.row * snapshot.tileSize,
            minOf((key.column + 1) * snapshot.tileSize, width), minOf((key.row + 1) * snapshot.tileSize, height)).intersect(reach)
        if (area.isEmpty) continue
        val rgba = if (snapshot.pixelFormat.isHighPrecision) null else snapshot.copyPremultipliedPixels(area)
        val f16 = if (snapshot.pixelFormat.isHighPrecision) snapshot.copyPremultipliedF16(area) else null
        for (y in area.top until area.bottom) for (x in area.left until area.right) {
            // A pixel inside the box found so far cannot change it.
            if (x in left until right && y in top until bottom) continue
            val index = (y - area.top) * area.width + x - area.left
            val visible = if (f16 != null) PackedRgbaF16.alpha(f16[index]) > 0f else (rgba!![index] ushr 24) > 0
            if (!visible || app.inkloom.engine.v5.surface.RasterSelectionContent.selectionAlphaAtPixel(selection, x, y, width, height) == 0) continue
            left = minOf(left, x); top = minOf(top, y); right = maxOf(right, x + 1); bottom = maxOf(bottom, y + 1)
        }
    }
    return if (right > left && bottom > top) PixelRect(left, top, right, bottom) else null
}
