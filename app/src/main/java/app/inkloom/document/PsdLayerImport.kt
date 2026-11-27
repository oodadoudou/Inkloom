package app.inkloom.document

/** One PSD record as an Inkloom layer: a folder, an adjustment (`curv`, `levl`) or a raster layer. */
internal object PsdLayerImport {
    fun layer(source: PsdRasterCodec.Layer, folder: Boolean, parentId: String?, raster: RasterTileSurfaceRef?, mask: LayerMask?): InkLayer =
        InkLayer(name = source.name, role = when { folder -> LayerRole.FOLDER; source.adjustment != null -> LayerRole.ADJUSTMENT; else -> LayerRole.CUSTOM },
            adjustment = source.adjustment.takeIf { !folder }, parentId = parentId, rasterTileSurface = raster,
            mask = mask, blendMode = if (source.blend == "pass") LayerBlendMode.NORMAL else psdBlendMode(source.blend, source.transparencyShapes),
            opacity = source.opacity / 255f, visible = source.visible, clippedToBelow = source.clipped, locked = source.locked,
            alphaLock = source.alphaLock && !folder, passThrough = source.blend == "pass", collapsed = source.section == 2,
            paletteColor = PsdRasterCodec.label(source.colorLabel))

    /** True when the record carries pixels of its own to save. */
    fun hasPixels(source: PsdRasterCodec.Layer, folder: Boolean): Boolean = !folder && source.adjustment == null
}
