package app.inkloom.document

import kotlinx.serialization.Serializable

/**
 * Where the 2D camera looks: its centre in fractions of the visible page, how far it zooms in, and its
 * turn in degrees clockwise. The frame keeps the page's proportions.
 */
data class CameraPose(val centerX: Float = .5f, val centerY: Float = .5f, val zoom: Float = 1f, val rotation: Float = 0f) {
    companion object {
        val IDENTITY = CameraPose()
        const val MIN_ZOOM = .1f
        const val MAX_ZOOM = 10f
    }
}

/** One camera keyframe from [frame] (0-based). */
@Serializable
data class CameraKey(val frame: Int, val centerX: Float = .5f, val centerY: Float = .5f, val zoom: Float = 1f, val rotation: Float = 0f,
    val ease: KeyEase = KeyEase.LINEAR) {
    val pose: CameraPose get() = CameraPose(centerX, centerY, zoom, rotation)

    companion object {
        fun of(frame: Int, pose: CameraPose, ease: KeyEase = KeyEase.LINEAR) = CameraKey(frame, pose.centerX, pose.centerY, pose.zoom, pose.rotation, ease)
    }
}

/** CSP's 2D camera folder, kept on the page: keyframed pan, zoom and turn that frame every exported frame. */
@Serializable
data class CameraTrack(val keys: List<CameraKey> = emptyList()) {
    fun at(frame: Int): CameraPose = Keyframes.sample(keys.sortedBy { it.frame }, frame, { it.frame }, { it.ease }, { it.pose }) { a, b, t ->
        CameraPose(Keyframes.mix(a.centerX, b.centerX, t), Keyframes.mix(a.centerY, b.centerY, t),
            Keyframes.mix(a.zoom, b.zoom, t), Keyframes.mix(a.rotation, b.rotation, t))
    } ?: CameraPose.IDENTITY

    fun keyAt(frame: Int): CameraKey? = keys.firstOrNull { it.frame == frame }
    fun with(key: CameraKey) = copy(keys = Keyframes.with(keys, key) { it.frame })
    fun without(frame: Int) = copy(keys = keys.filter { it.frame != frame })
}

/** Camera geometry: the output map and the frame drawn on the canvas. */
object CameraFraming {
    /** Page pixels to output pixels for an output [width] × [height] showing the whole page at identity. */
    fun outputFromPage(pose: CameraPose, width: Float, height: Float): Affine2D {
        val zoom = pose.zoom.coerceIn(CameraPose.MIN_ZOOM, CameraPose.MAX_ZOOM)
        return Affine2D.translate(width / 2f, height / 2f) * Affine2D.scale(zoom) * Affine2D.rotate(-pose.rotation) *
            Affine2D.translate(-pose.centerX * width, -pose.centerY * height)
    }

    /**
     * The camera frame's corners (top left, top right, bottom right, bottom left) as x, y fractions of a
     * page [pageWidth] × [pageHeight].
     */
    fun frameCorners(pose: CameraPose, pageWidth: Float, pageHeight: Float): FloatArray {
        val w = pageWidth.coerceAtLeast(1f); val h = pageHeight.coerceAtLeast(1f)
        val back = requireNotNull(outputFromPage(pose, w, h).inverted())
        val corners = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
        return FloatArray(8) { i ->
            val x = corners[i - i % 2]; val y = corners[i - i % 2 + 1]
            if (i % 2 == 0) back.mapX(x, y) / w else back.mapY(x, y) / h
        }
    }

    /** Camera keyframe edits; a track left without keys is dropped. */
    fun update(page: InkPage, change: (CameraTrack) -> CameraTrack): InkPage =
        page.copy(camera = change(page.camera ?: CameraTrack()).takeIf { it.keys.isNotEmpty() })

    fun setPose(page: InkPage, frame: Int, pose: CameraPose): InkPage = update(page) { track ->
        track.with(CameraKey.of(frame, pose, track.keyAt(frame)?.ease ?: KeyEase.LINEAR))
    }
}
