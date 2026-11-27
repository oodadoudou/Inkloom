package app.inkloom.document

import kotlinx.serialization.Serializable

/** Which directions an image material repeats in. */
@Serializable
enum class ImageTiling(val horizontal: Boolean, val vertical: Boolean) {
    NONE(false, false), HORIZONTAL(true, false), VERTICAL(false, true), BOTH(true, true)
}

/** The managed image file a generator draws, if any. */
val LayerGenerator.assetPath: String? get() = (this as? LayerGenerator.ImageMaterial)?.assetPath

/** The generator with its image file path replaced, for backups and bundles that relocate assets. */
fun LayerGenerator.mapAsset(transform: (String) -> String): LayerGenerator =
    if (this is LayerGenerator.ImageMaterial) copy(assetPath = transform(assetPath)) else this

/** Image files a layer refers to besides its pixels and mask. */
val InkLayer.materialAssetPath: String? get() = generator?.assetPath

/** CSP's default placement: centred on the page, at most half the page wide, never enlarged. */
fun LayerGenerator.ImageMaterial.Companion.placed(assetPath: String, imageWidth: Int, imageHeight: Int, pageWidth: Float): LayerGenerator.ImageMaterial {
    require(imageWidth > 0 && imageHeight > 0) { "The image has no pixels" }
    val scale = minOf(1f, pageWidth * .5f / imageWidth).coerceAtLeast(LayerGenerator.ImageMaterial.MIN_SCALE)
    return LayerGenerator.ImageMaterial(assetPath, imageWidth, imageHeight, scale = scale)
}
