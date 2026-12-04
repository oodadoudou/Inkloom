package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerRole

/** CSP's Preferences > Command > Transform: which layers count as raster, vector or selection layers. */
internal object TransformTargets {
    /** A drawn layer (raster, vector or selection), not a generated fill / gradient, adjustment or object layer. */
    fun isPixelLayer(layer: InkLayer?): Boolean = layer == null ||
        (layer.generator == null && layer.adjustment == null && layer.role != LayerRole.OBJECTS && layer.role != LayerRole.ADJUSTMENT)
}
