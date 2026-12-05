package app.inkloom.document

import kotlinx.serialization.Serializable

/** CSP's Keyframe interpolation: Linear (a steady rate), Smooth (easing in and out) or Hold (unchanged until the next key). */
@Serializable
enum class KeyEase { LINEAR, EASE, HOLD }

/** Keyframe sampling shared by layer motion and the camera. */
object Keyframes {
    /** 0..1 progress shaped by [ease], or by the graph editor's Bezier [curve] (x1, y1, x2, y2) when the key has one. */
    fun ease(t: Float, ease: KeyEase, curve: List<Float>? = null): Float {
        val x = t.coerceIn(0f, 1f)
        if (ease != KeyEase.HOLD && curve != null && curve.size == 4) return bezier(x, curve[0], curve[1], curve[2], curve[3])
        return when (ease) { KeyEase.LINEAR -> x; KeyEase.EASE -> x * x * (3f - 2f * x); KeyEase.HOLD -> 0f }
    }

    /** A cubic Bezier from (0, 0) to (1, 1) through handles ([x1], [y1]) and ([x2], [y2]): the value where it reaches [x]. */
    fun bezier(x: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        fun at(s: Float, a: Float, b: Float) = 3f * (1 - s) * (1 - s) * s * a + 3f * (1 - s) * s * s * b + s * s * s
        var low = 0f; var high = 1f
        repeat(24) { val mid = (low + high) / 2f; if (at(mid, x1.coerceIn(0f, 1f), x2.coerceIn(0f, 1f)) < x) low = mid else high = mid }
        return at((low + high) / 2f, y1, y2)
    }

    fun mix(from: Float, to: Float, t: Float) = from + (to - from) * t

    /**
     * The value at [frame] from [keys] sorted by frame: held before the first and after the last key,
     * and between two keys mixed by the earlier key's ease. Null without keys.
     */
    fun <K, V> sample(keys: List<K>, frame: Int, frameOf: (K) -> Int, easeOf: (K) -> KeyEase, value: (K) -> V,
                      curveOf: (K) -> List<Float>? = { null }, mix: (V, V, Float) -> V): V? {
        if (keys.isEmpty()) return null
        val next = keys.indexOfFirst { frameOf(it) > frame }
        if (next == 0) return value(keys.first())
        if (next < 0) return value(keys.last())
        val from = keys[next - 1]; val to = keys[next]
        val span = (frameOf(to) - frameOf(from)).coerceAtLeast(1)
        return mix(value(from), value(to), ease((frame - frameOf(from)).toFloat() / span, easeOf(from), curveOf(from)))
    }

    /** [keys] with [key] put in frame order, replacing a key on the same frame. */
    fun <K> with(keys: List<K>, key: K, frameOf: (K) -> Int): List<K> =
        (keys.filter { frameOf(it) != frameOf(key) } + key).sortedBy(frameOf)
}

/**
 * A layer's place, size, turn and opacity at one moment; x and y are page pixels, rotation degrees
 * clockwise, about CSP's centre of rotation ([pivotX], [pivotY], fractions of the page; the centre by default).
 */
data class LayerPose(val x: Float = 0f, val y: Float = 0f, val scale: Float = 1f, val rotation: Float = 0f, val opacity: Float = 1f,
                     val pivotX: Float = .5f, val pivotY: Float = .5f) {
    /** Whether the pixels move at all (opacity alone needs no resampling). */
    val moves: Boolean get() = x != 0f || y != 0f || scale != 1f || rotation % 360f != 0f

    /**
     * The map in render pixels: [unit] render pixels per page pixel on a render [centerX] × 2 by [centerY] × 2
     * pixels, turning and scaling about the centre of rotation.
     */
    fun matrix(unit: Float, centerX: Float, centerY: Float): Affine2D {
        val px = pivotX * 2f * centerX; val py = pivotY * 2f * centerY
        return Affine2D.translate(px + x * unit, py + y * unit) * Affine2D.rotate(rotation) *
            Affine2D.scale(scale.coerceIn(MIN_SCALE, MAX_SCALE)) * Affine2D.translate(-px, -py)
    }

    companion object {
        val IDENTITY = LayerPose()
        const val MIN_SCALE = .01f
        const val MAX_SCALE = 20f
    }
}

/** One keyframe of a layer: its pose from [frame] (0-based), and how it moves on to the next key. */
@Serializable
data class MotionKey(val frame: Int, val x: Float = 0f, val y: Float = 0f, val scale: Float = 1f, val rotation: Float = 0f,
    val opacity: Float = 1f, val ease: KeyEase = KeyEase.LINEAR, val pivotX: Float = .5f, val pivotY: Float = .5f,
    /** The graph editor's Bezier handles on the way to the next key (x1, y1, x2, y2); null follows [ease]. */
    val curve: List<Float>? = null,
    /** CSP's Split curve before and after keyframe: the handles on either side move apart; else they stay in line. */
    val split: Boolean = false) {
    val pose: LayerPose get() = LayerPose(x, y, scale, rotation, opacity, pivotX, pivotY)

    companion object {
        fun of(frame: Int, pose: LayerPose, ease: KeyEase = KeyEase.LINEAR) =
            MotionKey(frame, pose.x, pose.y, pose.scale, pose.rotation, pose.opacity, ease, pose.pivotX, pose.pivotY)
    }
}

/**
 * CSP's layer keyframes: position, scale, rotation, opacity and centre of rotation at frame numbers.
 * The canvas shows the layer where they put it at the current frame, as playback and exports do.
 * [enabled] is CSP's Enable keyframes on this layer; off, the keys are kept but nothing moves.
 */
@Serializable
data class LayerMotion(val keys: List<MotionKey> = emptyList(), val enabled: Boolean = true,
    /** CSP's mask keyframes: where an unlinked layer mask sits at each key; a linked mask moves with the layer. */
    val maskKeys: List<MotionKey> = emptyList()) {
    private val sorted: List<MotionKey> get() = keys.sortedBy { it.frame }

    fun at(frame: Int): LayerPose = if (!enabled) LayerPose.IDENTITY else Keyframes.sample(sorted, frame, { it.frame }, { it.ease }, { it.pose }, curveOf = { it.curve }, mix = { a, b, t ->
        LayerPose(Keyframes.mix(a.x, b.x, t), Keyframes.mix(a.y, b.y, t), Keyframes.mix(a.scale, b.scale, t),
            Keyframes.mix(a.rotation, b.rotation, t), Keyframes.mix(a.opacity, b.opacity, t).coerceIn(0f, 1f),
            Keyframes.mix(a.pivotX, b.pivotX, t), Keyframes.mix(a.pivotY, b.pivotY, t))
    }) ?: LayerPose.IDENTITY

    /** The unlinked mask's pose at [frame]; null without mask keys. */
    fun maskAt(frame: Int): LayerPose? = if (!enabled || maskKeys.isEmpty()) null else
        copy(keys = maskKeys, maskKeys = emptyList()).at(frame)

    fun maskKeyAt(frame: Int): MotionKey? = maskKeys.firstOrNull { it.frame == frame }
    fun withMask(key: MotionKey) = copy(maskKeys = Keyframes.with(maskKeys, key) { it.frame })

    fun keyAt(frame: Int): MotionKey? = keys.firstOrNull { it.frame == frame }
    fun with(key: MotionKey) = copy(keys = Keyframes.with(keys, key) { it.frame })
    fun without(frame: Int) = copy(keys = keys.filter { it.frame != frame })
}

/** Layer keyframe edits and their render maps; every edit returns a new page. */
object LayerMotionEdits {
    /** [layerId]'s motion changed by [change]; a motion left without layer or mask keys is dropped. */
    fun update(page: InkPage, layerId: String, change: (LayerMotion) -> LayerMotion): InkPage = page.copy(layers = page.layers.map { layer ->
        if (layer.id != layerId) layer else change(layer.motion ?: LayerMotion()).let { layer.copy(motion = it.takeIf { m -> m.keys.isNotEmpty() || m.maskKeys.isNotEmpty() }) }
    })

    /** Sets the key at [frame] to [pose], keeping its ease; adds the key when there is none. */
    fun setPose(page: InkPage, layerId: String, frame: Int, pose: LayerPose): InkPage = update(page, layerId) { motion ->
        val old = motion.keyAt(frame)
        // The key's graph editor handles stay with it.
        motion.with(MotionKey.of(frame, pose, old?.ease ?: KeyEase.LINEAR).copy(curve = old?.curve, split = old?.split == true))
    }

    /** CSP's mask keyframe: the unlinked mask of [layerId] keyed at [frame]. */
    fun setMaskPose(page: InkPage, layerId: String, frame: Int, pose: LayerPose): InkPage = update(page, layerId) { motion ->
        motion.withMask(MotionKey.of(frame, pose, motion.maskKeyAt(frame)?.ease ?: KeyEase.LINEAR))
    }

    /**
     * Each paint layer's map in render pixels: its own pose after those of the folders around it, so a
     * moving folder carries everything in it. Layers that do not move are left out.
     */
    fun transforms(page: InkPage, poses: Map<String, LayerPose>, unit: Float, pivotX: Float, pivotY: Float): Map<String, Affine2D> =
        transforms(page.layers, poses, unit, pivotX, pivotY)

    /**
     * Where each moved layer's enabled mask goes: with the layer while linked, by its own keys ([maskPoses])
     * while unlinked (staying put without any), folders' moves included. Only layers whose layer or mask moves.
     */
    fun maskTransforms(layers: List<InkLayer>, poses: Map<String, LayerPose>, maskPoses: Map<String, LayerPose>,
                       unit: Float, pivotX: Float, pivotY: Float): Map<String, Affine2D> {
        if (poses.values.none { it.moves } && maskPoses.values.none { it.moves }) return emptyMap()
        val byId = layers.associateBy { it.id }
        return buildMap {
            // Layer masks and folder (group) masks alike.
            layers.filter { it.mask?.enabled == true }.forEach { layer ->
                val own = if (layer.mask!!.linked) poses[layer.id] else maskPoses[layer.id]
                var matrix = own?.takeIf { it.moves }?.matrix(unit, pivotX, pivotY) ?: Affine2D.IDENTITY
                var moved = poses[layer.id]?.moves == true || own?.moves == true
                var current = layer.parentId?.let(byId::get)
                while (current != null) {
                    poses[current.id]?.takeIf { it.moves }?.let { matrix = it.matrix(unit, pivotX, pivotY) * matrix; moved = true }
                    current = current.parentId?.let(byId::get)
                }
                if (moved) put(layer.id, matrix)
            }
        }
    }

    fun transforms(layers: List<InkLayer>, poses: Map<String, LayerPose>, unit: Float, pivotX: Float, pivotY: Float): Map<String, Affine2D> {
        if (poses.values.none { it.moves }) return emptyMap()
        val byId = layers.associateBy { it.id }
        return buildMap {
            layers.filter { it.role != LayerRole.FOLDER }.forEach { layer ->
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
