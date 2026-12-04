package app.inkloom.document

import kotlinx.serialization.Serializable

/** CSP's Align/Distribute buttons: six alignments, six distributions and the two even spacings. */
enum class AlignOperation(val horizontal: Boolean) {
    ALIGN_LEFT(true), ALIGN_CENTER_X(true), ALIGN_RIGHT(true), ALIGN_TOP(false), ALIGN_CENTER_Y(false), ALIGN_BOTTOM(false),
    DISTRIBUTE_LEFT(true), DISTRIBUTE_CENTER_X(true), DISTRIBUTE_RIGHT(true),
    DISTRIBUTE_TOP(false), DISTRIBUTE_CENTER_Y(false), DISTRIBUTE_BOTTOM(false),
    SPACE_X(true), SPACE_Y(false);

    val aligns: Boolean get() = ordinal <= ALIGN_BOTTOM.ordinal
}

/** CSP's Align to: the targets together, the canvas, the selection area, the guide, or chosen as CSP's Auto does. */
@Serializable
enum class AlignReference { TARGETS, CANVAS, SELECTION, GUIDE, AUTO }

/** Where things are aligned and distributed, in 0..1 of the page. */
object ObjectAlignment {
    /**
     * [reference] as Auto resolves it: the selection area when there is one, the targets together
     * when there are several, otherwise the canvas.
     */
    fun resolved(reference: AlignReference, count: Int, hasSelection: Boolean, hasGuide: Boolean): AlignReference = when (reference) {
        AlignReference.AUTO -> when { hasSelection -> AlignReference.SELECTION; count >= 2 -> AlignReference.TARGETS; else -> AlignReference.CANVAS }
        AlignReference.SELECTION -> if (hasSelection) reference else AlignReference.CANVAS
        AlignReference.GUIDE -> if (hasGuide) reference else AlignReference.CANVAS
        else -> reference
    }

    /** The box everything aligns to: [canvas], [selection], a guide line (zero-width box) or the targets together. */
    fun referenceBox(reference: AlignReference, boxes: List<SnapBox>, canvas: SnapBox, selection: SnapBox?, guideX: Float?, guideY: Float?): SnapBox = when (reference) {
        AlignReference.CANVAS, AlignReference.AUTO -> canvas
        AlignReference.SELECTION -> selection ?: canvas
        AlignReference.GUIDE -> SnapBox(guideX ?: canvas.centerX, guideY ?: canvas.centerY, guideX ?: canvas.centerX, guideY ?: canvas.centerY)
        AlignReference.TARGETS -> SnapBox(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
    }

    /**
     * How far each of [boxes] moves for [operation] against [reference]. Distributions keep the
     * outermost two where they are and need three or more; with fewer nothing moves.
     */
    fun offsets(boxes: List<SnapBox>, operation: AlignOperation, reference: SnapBox): List<Pair<Float, Float>> {
        if (boxes.isEmpty()) return emptyList()
        if (operation.aligns) return boxes.map { box -> aligned(box, operation, reference) }
        if (boxes.size < 3) return boxes.map { 0f to 0f }
        val horizontal = operation.horizontal
        fun start(b: SnapBox) = if (horizontal) b.left else b.top
        fun end(b: SnapBox) = if (horizontal) b.right else b.bottom
        fun key(b: SnapBox): Float = when (operation) {
            AlignOperation.DISTRIBUTE_LEFT, AlignOperation.DISTRIBUTE_TOP, AlignOperation.SPACE_X, AlignOperation.SPACE_Y -> start(b)
            AlignOperation.DISTRIBUTE_RIGHT, AlignOperation.DISTRIBUTE_BOTTOM -> end(b)
            else -> (start(b) + end(b)) / 2f
        }
        val order = boxes.indices.sortedBy { key(boxes[it]) }
        val shifts = FloatArray(boxes.size)
        if (operation == AlignOperation.SPACE_X || operation == AlignOperation.SPACE_Y) {
            val first = boxes[order.first()]; val last = boxes[order.last()]
            val sizes = order.sumOf { (end(boxes[it]) - start(boxes[it])).toDouble() }.toFloat()
            val gap = (end(last) - start(first) - sizes) / (order.size - 1)
            var at = start(first)
            order.forEach { i -> shifts[i] = at - start(boxes[i]); at += end(boxes[i]) - start(boxes[i]) + gap }
        } else {
            val from = key(boxes[order.first()]); val to = key(boxes[order.last()])
            order.forEachIndexed { rank, i -> shifts[i] = from + (to - from) * rank / (order.size - 1) - key(boxes[i]) }
        }
        return shifts.map { if (horizontal) it to 0f else 0f to it }
    }

    private fun aligned(box: SnapBox, operation: AlignOperation, reference: SnapBox): Pair<Float, Float> = when (operation) {
        AlignOperation.ALIGN_LEFT -> reference.left - box.left to 0f
        AlignOperation.ALIGN_CENTER_X -> reference.centerX - box.centerX to 0f
        AlignOperation.ALIGN_RIGHT -> reference.right - box.right to 0f
        AlignOperation.ALIGN_TOP -> 0f to reference.top - box.top
        AlignOperation.ALIGN_CENTER_Y -> 0f to reference.centerY - box.centerY
        else -> 0f to reference.bottom - box.bottom
    }
}
