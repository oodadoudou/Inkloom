package app.inkloom.document

import kotlinx.serialization.Serializable

/** How a keyframe moves on to the next one: at a steady rate, or easing in and out. */
@Serializable
enum class KeyEase { LINEAR, EASE }

/** Keyframe sampling shared by layer motion and the camera. */
object Keyframes {
    /** 0..1 progress shaped by [ease]. */
    fun ease(t: Float, ease: KeyEase): Float {
        val x = t.coerceIn(0f, 1f)
        return when (ease) { KeyEase.LINEAR -> x; KeyEase.EASE -> x * x * (3f - 2f * x) }
    }

    fun mix(from: Float, to: Float, t: Float) = from + (to - from) * t

    /**
     * The value at [frame] from [keys] sorted by frame: held before the first and after the last key,
     * and between two keys mixed by the earlier key's ease. Null without keys.
     */
    fun <K, V> sample(keys: List<K>, frame: Int, frameOf: (K) -> Int, easeOf: (K) -> KeyEase, value: (K) -> V, mix: (V, V, Float) -> V): V? {
        if (keys.isEmpty()) return null
        val next = keys.indexOfFirst { frameOf(it) > frame }
        if (next == 0) return value(keys.first())
        if (next < 0) return value(keys.last())
        val from = keys[next - 1]; val to = keys[next]
        val span = (frameOf(to) - frameOf(from)).coerceAtLeast(1)
        return mix(value(from), value(to), ease((frame - frameOf(from)).toFloat() / span, easeOf(from)))
    }

    /** [keys] with [key] put in frame order, replacing a key on the same frame. */
    fun <K> with(keys: List<K>, key: K, frameOf: (K) -> Int): List<K> =
        (keys.filter { frameOf(it) != frameOf(key) } + key).sortedBy(frameOf)
}

/** A layer's place, size, turn and opacity at one moment; x and y are page pixels, rotation degrees clockwise. */
data class LayerPose(val x: Float = 0f, val y: Float = 0f, val scale: Float = 1f, val rotation: Float = 0f, val opacity: Float = 1f) {
    /** Whether the pixels move at all (opacity alone needs no resampling). */
    val moves: Boolean get() = x != 0f || y != 0f || scale != 1f || rotation % 360f != 0f

    /** The map in render pixels: [unit] render pixels per page pixel, turning and scaling about ([pivotX], [pivotY]). */
    fun matrix(unit: Float, pivotX: Float, pivotY: Float): Affine2D =
        Affine2D.translate(pivotX + x * unit, pivotY + y * unit) * Affine2D.rotate(rotation) *
            Affine2D.scale(scale.coerceIn(MIN_SCALE, MAX_SCALE)) * Affine2D.translate(-pivotX, -pivotY)

    companion object {
        val IDENTITY = LayerPose()
        const val MIN_SCALE = .01f
        const val MAX_SCALE = 20f
    }
}

/** One keyframe of a layer: its pose from [frame] (0-based), and how it moves on to the next key. */
@Serializable
data class MotionKey(val frame: Int, val x: Float = 0f, val y: Float = 0f, val scale: Float = 1f, val rotation: Float = 0f,
    val opacity: Float = 1f, val ease: KeyEase = KeyEase.LINEAR) {
    val pose: LayerPose get() = LayerPose(x, y, scale, rotation, opacity)

    companion object {
        fun of(frame: Int, pose: LayerPose, ease: KeyEase = KeyEase.LINEAR) =
            MotionKey(frame, pose.x, pose.y, pose.scale, pose.rotation, pose.opacity, ease)
    }
}

/**
 * CSP's layer keyframes: position, scale, rotation and opacity at frame numbers, turning about the
 * page centre. Applied in playback and exports only; the canvas draws the layer as painted.
 */
@Serializable
data class LayerMotion(val keys: List<MotionKey> = emptyList()) {
    private val sorted: List<MotionKey> get() = keys.sortedBy { it.frame }

    fun at(frame: Int): LayerPose = Keyframes.sample(sorted, frame, { it.frame }, { it.ease }, { it.pose }) { a, b, t ->
        LayerPose(Keyframes.mix(a.x, b.x, t), Keyframes.mix(a.y, b.y, t), Keyframes.mix(a.scale, b.scale, t),
            Keyframes.mix(a.rotation, b.rotation, t), Keyframes.mix(a.opacity, b.opacity, t).coerceIn(0f, 1f))
    } ?: LayerPose.IDENTITY

    fun keyAt(frame: Int): MotionKey? = keys.firstOrNull { it.frame == frame }
    fun with(key: MotionKey) = copy(keys = Keyframes.with(keys, key) { it.frame })
    fun without(frame: Int) = copy(keys = keys.filter { it.frame != frame })
}

/** Layer keyframe edits and their render maps; every edit returns a new page. */
object LayerMotionEdits {
    /** [layerId]'s motion changed by [change]; a motion left without keys is dropped. */
    fun update(page: InkPage, layerId: String, change: (LayerMotion) -> LayerMotion): InkPage = page.copy(layers = page.layers.map { layer ->
        if (layer.id != layerId) layer else change(layer.motion ?: LayerMotion()).let { layer.copy(motion = it.takeIf { m -> m.keys.isNotEmpty() }) }
    })

    /** Sets the key at [frame] to [pose], keeping its ease; adds the key when there is none. */
    fun setPose(page: InkPage, layerId: String, frame: Int, pose: LayerPose): InkPage = update(page, layerId) { motion ->
        motion.with(MotionKey.of(frame, pose, motion.keyAt(frame)?.ease ?: KeyEase.LINEAR))
    }

    /**
     * Each paint layer's map in render pixels: its own pose after those of the folders around it, so a
     * moving folder carries everything in it. Layers that do not move are left out.
     */
    fun transforms(page: InkPage, poses: Map<String, LayerPose>, unit: Float, pivotX: Float, pivotY: Float): Map<String, Affine2D> {
        if (poses.values.none { it.moves }) return emptyMap()
        val byId = page.layers.associateBy { it.id }
        return buildMap {
            page.layers.filter { it.role != LayerRole.FOLDER }.forEach { layer ->
                var matrix = Affine2D.IDENTITY
                var current: InkLayer? = layer
                while (current != null) {
                    poses[current.id]?.takeIf { it.moves }?.let { matrix = it.matrix(unit, pivotX, pivotY) * matrix }
                    current = current.parentId?.let(byId::get)
                }
                if (!matrix.isIdentity) put(layer.id, matrix)
            }
        }
    }
}
