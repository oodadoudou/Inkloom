package app.inkloom.ui

import app.inkloom.document.AnimationEdits
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.FrameBorderEdits
import app.inkloom.document.FrameNames
import app.inkloom.document.FrameTemplates
import app.inkloom.document.GeneratedLayerEdits
import app.inkloom.document.InkPage
import app.inkloom.document.LayerGenerator
import app.inkloom.document.Material
import app.inkloom.document.MaterialKind
import app.inkloom.document.MaterialPlacement
import app.inkloom.document.PagePoint
import app.inkloom.document.PreparedPageGeometry
import app.inkloom.document.placed


/** Names for what placing a frame material creates, in the user's language. */
internal data class MaterialPlacementNames(val frames: FrameNames = FrameNames())

/** How each kind of material is placed on a page. A template adds a page instead, and a brush tip is placed as its picture. */
internal object MaterialPlacementEdits {
    /** Whether placing [material] renders pixels first ([prepared]) rather than editing the page directly ([plain]). */
    fun needsPreparation(material: Material) = material.kind == MaterialKind.FRAMES || material.kind == MaterialKind.TONE ||
        (material.kind == MaterialKind.IMAGE && material.tiling)

    /** Pictures and objects centred on [at] on a new layer above [layerId]; an animation folder above the layers. Null for kinds placed otherwise. */
    fun plain(page: InkPage, material: Material, at: PagePoint = PagePoint.CENTER, layerId: String? = null): InkPage? = when (material.kind) {
        MaterialKind.IMAGE, MaterialKind.BRUSH_TIP -> MaterialPlacement.image(page, material, at, layerId)
        MaterialKind.BALLOON, MaterialKind.TEXT -> MaterialPlacement.objects(page, material, at, layerId)
        MaterialKind.ANIMATION -> material.page?.let { AnimationEdits.place(page, it) }
        MaterialKind.TEMPLATE, MaterialKind.FRAMES, MaterialKind.TONE, MaterialKind.SUB_TOOL, MaterialKind.GRADIENT_SET,
        MaterialKind.COLOR_SET, MaterialKind.AUTO_ACTION_SET, MaterialKind.WORKSPACE -> null
    }

    /**
     * A frame material as a new frame folder above the top-level layer holding [layerId], scaled to the
     * page; a tone material as a new layer above [layerId].
     */
    fun prepared(assets: DocumentAssetService, page: InkPage, material: Material, layerId: String, names: MaterialPlacementNames): PreparedPageGeometry =
        when (material.kind) {
            MaterialKind.FRAMES -> {
                val target = generateSequence(page.layers.firstOrNull { it.id == layerId }) { layer -> page.layers.firstOrNull { it.id == layer.parentId } }
                    .lastOrNull()?.id ?: error("Choose a layer first")
                FrameBorderEdits.create(assets, page, target, FrameTemplates.placed(material, page.width), names.frames)
            }
            MaterialKind.TONE -> {
                val taken = page.layers.mapTo(hashSetOf()) { it.name }
                val name = material.name.takeIf { it !in taken } ?: generateSequence(2) { it + 1 }.map { "${material.name} $it" }.first { it !in taken }
                GeneratedLayerEdits.create(assets, page, layerId, requireNotNull(material.generator), name, null)
            }
            // Material property > Tiling: the picture repeats as an image material layer.
            MaterialKind.IMAGE -> imageLayer(assets, page, material, layerId)
            else -> error("This material is placed directly")
        }

    /** An image material as an image material layer above [layerId]: the picture stays a file the layer is rendered from. */
    fun imageLayer(assets: DocumentAssetService, page: InkPage, material: Material, layerId: String): PreparedPageGeometry {
        val path = requireNotNull(material.imageAssetPath.takeIf { material.kind == MaterialKind.IMAGE }) { "Choose an image material" }
        val target = page.layers.firstOrNull { it.id == layerId }?.id ?: page.layers.lastOrNull()?.id ?: error("Choose a layer first")
        val generator = LayerGenerator.ImageMaterial.placed(path, material.imageWidth, material.imageHeight, page.width).copy(
            scale = MaterialPlacement.pasteScale(material, page.width, page.height)
                .coerceIn(LayerGenerator.ImageMaterial.MIN_SCALE, LayerGenerator.ImageMaterial.MAX_SCALE),
            tiling = if (material.tiling) app.inkloom.document.ImageTiling.BOTH else app.inkloom.document.ImageTiling.NONE)
        return GeneratedLayerEdits.create(assets, page, target, generator, material.name, null)
    }
}
