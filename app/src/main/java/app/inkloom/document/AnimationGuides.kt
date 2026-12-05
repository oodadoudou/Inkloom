package app.inkloom.document

import kotlin.math.cos
import kotlin.math.sin

/**
 * What the canvas draws for CSP's Show camera path and Show all layer borders, as page fractions:
 * the path of the 2D camera or of the layer being edited, its field guides, and each shown layer's
 * border where its keyframes put it at the current frame.
 */
object AnimationGuides {
    /** The camera's centre, or [layerId]'s centre when [editingLayer], over every frame (x, y, …); null when there is nothing to show. */
    fun path(page: InkPage, editingLayer: Boolean, layerId: String?): FloatArray? {
        if (!page.transport.showCameraPath) return null
        val frames = frameCount(page)
        if (editingLayer) {
            val motion = page.layers.firstOrNull { it.id == layerId }?.motion?.takeIf { it.keys.isNotEmpty() } ?: return null
            val w = page.width.toFloat().coerceAtLeast(1f); val h = page.height.toFloat().coerceAtLeast(1f)
            return FloatArray(frames.coerceAtLeast(motion.keys.maxOf { it.frame } + 1) * 2) { i ->
                motion.at(i / 2).let { if (i % 2 == 0) .5f + it.x / w else .5f + it.y / h }
            }
        }
        val track = page.camera?.takeIf { it.keys.isNotEmpty() } ?: return null
        return FloatArray(frames.coerceAtLeast(track.keys.maxOf { it.frame } + 1) * 2) { i -> track.at(i / 2).let { if (i % 2 == 0) it.centerX else it.centerY } }
    }

    /** CSP's field guides: the camera frame, or [layerId]'s border, at its keyframes or at every frame, first to last. */
    fun fieldGuides(page: InkPage, editingLayer: Boolean, layerId: String?): List<FloatArray> {
        if (page.transport.fieldGuide == CameraFieldGuide.OFF) return emptyList()
        val keysOnly = page.transport.fieldGuide == CameraFieldGuide.KEYFRAMES
        if (editingLayer) {
            val layer = page.layers.firstOrNull { it.id == layerId } ?: return emptyList()
            val motion = layer.motion?.takeIf { it.keys.isNotEmpty() } ?: return emptyList()
            val frames = if (keysOnly) motion.keys.map { it.frame }.sorted() else (0 until frameCount(page).coerceAtLeast(motion.keys.maxOf { it.frame } + 1)).toList()
            return frames.map { border(page, layer, mapOf(layer.id to motion.at(it))) }
        }
        val track = page.camera?.takeIf { it.keys.isNotEmpty() } ?: return emptyList()
        val frames = if (keysOnly) track.keys.map { it.frame }.sorted() else (0 until frameCount(page).coerceAtLeast(track.keys.maxOf { it.frame } + 1)).toList()
        return frames.map { CameraFraming.frameCorners(track.at(it), page.width.toFloat(), page.height.toFloat()) }
    }

    /** CSP's Show all layer borders: every shown layer's border, moved by [poses]; the same border once. */
    fun layerBorders(page: InkPage, poses: Map<String, LayerPose>): List<FloatArray> =
        page.layers.filter { it.role != LayerRole.FOLDER && LayerHierarchy.effectiveVisible(page.layers, it) }
            .map { border(page, it, poses) }.distinctBy { it.toList() }

    /** [layer]'s corners (clockwise from top left) as page fractions: an image material's own rectangle, else the page, moved by [poses]. */
    fun border(page: InkPage, layer: InkLayer, poses: Map<String, LayerPose>): FloatArray {
        val w = page.width.toFloat().coerceAtLeast(1f); val h = page.height.toFloat().coerceAtLeast(1f)
        val material = layer.generator as? LayerGenerator.ImageMaterial
        val corners = if (material != null && material.tiling == ImageTiling.NONE) {
            val hw = material.imageWidth * material.scale / 2f; val hh = material.imageHeight * material.scale / 2f
            val r = Math.toRadians(material.angleDegrees.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat()
            val cx = material.centerX * w; val cy = material.centerY * h
            listOf(-hw to -hh, hw to -hh, hw to hh, -hw to hh).flatMap { (x, y) -> listOf(cx + x * c - y * s, cy + x * s + y * c) }
        } else listOf(0f, 0f, w, 0f, w, h, 0f, h)
        val matrix = LayerMotionEdits.transforms(page.layers, poses, 1f, w / 2f, h / 2f)[layer.id] ?: Affine2D.IDENTITY
        return FloatArray(8) { i ->
            val x = corners[i - i % 2]; val y = corners[i - i % 2 + 1]
            if (i % 2 == 0) matrix.mapX(x, y) / w else matrix.mapY(x, y) / h
        }
    }

    private fun frameCount(page: InkPage) = AnimationClock.length(page, AnimationClock.WHOLE_PAGE)
}
