package app.inkloom.document

import kotlin.math.abs
import kotlin.math.round

/** CSP's Grid/Ruler bar settings origin: the corner or centre the grid and ruler bar count from. */
enum class GridOrigin { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, CENTER }

/**
 * The grid and the alignment guides. [gridSnapEnabled] is CSP's Snap to grid and [gridVisible] its
 * View > Grid: the grid snaps only while it is shown. [gridSpacing] is the gap between the main
 * lines in page pixels, split into [gridDivisions]; lines count from [gridOrigin] moved by
 * [gridOriginX], [gridOriginY] page pixels. [guideSnap] is Snap to special ruler, which guides follow.
 */
data class CanvasGuideState(
    val gridSnapEnabled: Boolean = false,
    val gridSpacing: Float = 64f,
    val alignmentGuidesEnabled: Boolean = false,
    val verticalGuideX: Float = .5f,
    val horizontalGuideY: Float = .5f,
    val gridVisible: Boolean = true,
    val gridDivisions: Int = 1,
    val gridOrigin: GridOrigin = GridOrigin.TOP_LEFT,
    val gridOriginX: Float = 0f,
    val gridOriginY: Float = 0f,
    val guideSnap: Boolean = true,
) {
    fun normalized(): CanvasGuideState = copy(
        gridSpacing = gridSpacing.finiteOr(64f).coerceIn(MIN_GAP, MAX_GAP),
        verticalGuideX = verticalGuideX.finiteOr(.5f).coerceIn(0f, 1f),
        horizontalGuideY = horizontalGuideY.finiteOr(.5f).coerceIn(0f, 1f),
        gridDivisions = gridDivisions.coerceIn(1, MAX_DIVISIONS),
        gridOriginX = gridOriginX.finiteOr(0f),
        gridOriginY = gridOriginY.finiteOr(0f),
    )

    val snapsToGrid: Boolean get() = gridSnapEnabled && gridVisible
    val snapsToGuides: Boolean get() = alignmentGuidesEnabled && guideSnap

    /** The grid's origin in page pixels on a [pageWidth] by [pageHeight] page. */
    fun origin(pageWidth: Float, pageHeight: Float): Pair<Float, Float> {
        val (x, y) = when (gridOrigin) {
            GridOrigin.TOP_LEFT -> 0f to 0f
            GridOrigin.TOP_RIGHT -> pageWidth to 0f
            GridOrigin.BOTTOM_LEFT -> 0f to pageHeight
            GridOrigin.BOTTOM_RIGHT -> pageWidth to pageHeight
            GridOrigin.CENTER -> pageWidth / 2f to pageHeight / 2f
        }
        return x + gridOriginX to y + gridOriginY
    }

    companion object {
        const val MIN_GAP = 4f
        const val MAX_GAP = 4000f
        const val MAX_DIVISIONS = 100
    }
}

enum class CanvasGuideAxis { X, Y }
enum class CanvasGuideSource { GRID, ALIGNMENT_GUIDE }
enum class CanvasGuideGestureMode { VERTICAL, HORIZONTAL }

data class CanvasSnapConstraint(
    val axis: CanvasGuideAxis,
    val value: Float,
    val source: CanvasGuideSource,
) {
    fun apply(x: Float, y: Float): RulerGuidePoint = when (axis) {
        CanvasGuideAxis.X -> RulerGuidePoint(value, y)
        CanvasGuideAxis.Y -> RulerGuidePoint(x, value)
    }
}

object CanvasGuides {
    fun constraintAt(
        state: CanvasGuideState,
        x: Float,
        y: Float,
        pageWidth: Float,
        pageHeight: Float,
        viewWidth: Float,
        viewHeight: Float,
        tolerancePx: Float,
    ): CanvasSnapConstraint? {
        val normalized = state.normalized()
        if (viewWidth <= 0f || viewHeight <= 0f || pageWidth <= 0f || pageHeight <= 0f || tolerancePx < 0f) return null
        val candidates = buildList {
            if (normalized.snapsToGrid) {
                val gridX = nearestGrid(normalized, x, pageWidth, pageHeight, vertical = true)
                val gridY = nearestGrid(normalized, y, pageWidth, pageHeight, vertical = false)
                add(Candidate(CanvasGuideAxis.X, gridX, abs(x - gridX) * viewWidth, CanvasGuideSource.GRID))
                add(Candidate(CanvasGuideAxis.Y, gridY, abs(y - gridY) * viewHeight, CanvasGuideSource.GRID))
            }
            if (normalized.snapsToGuides) {
                add(Candidate(CanvasGuideAxis.X, normalized.verticalGuideX, abs(x - normalized.verticalGuideX) * viewWidth, CanvasGuideSource.ALIGNMENT_GUIDE))
                add(Candidate(CanvasGuideAxis.Y, normalized.horizontalGuideY, abs(y - normalized.horizontalGuideY) * viewHeight, CanvasGuideSource.ALIGNMENT_GUIDE))
            }
        }
        return candidates.minByOrNull(Candidate::distancePx)
            ?.takeIf { it.distancePx <= tolerancePx }
            ?.let { CanvasSnapConstraint(it.axis, it.value.coerceIn(0f, 1f), it.source) }
    }

    fun snapPoint(
        state: CanvasGuideState,
        x: Float,
        y: Float,
        pageWidth: Float,
        pageHeight: Float,
        viewWidth: Float,
        viewHeight: Float,
        tolerancePx: Float,
    ): RulerGuidePoint {
        val normalized = state.normalized()
        if (viewWidth <= 0f || viewHeight <= 0f || pageWidth <= 0f || pageHeight <= 0f || tolerancePx < 0f) return RulerGuidePoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        val xCandidates = buildList {
            if (normalized.snapsToGrid) add(nearestGrid(normalized, x, pageWidth, pageHeight, vertical = true))
            if (normalized.snapsToGuides) add(normalized.verticalGuideX)
        }
        val yCandidates = buildList {
            if (normalized.snapsToGrid) add(nearestGrid(normalized, y, pageWidth, pageHeight, vertical = false))
            if (normalized.snapsToGuides) add(normalized.horizontalGuideY)
        }
        val snappedX = xCandidates.minByOrNull { abs(x - it) }?.takeIf { abs(x - it) * viewWidth <= tolerancePx } ?: x
        val snappedY = yCandidates.minByOrNull { abs(y - it) }?.takeIf { abs(y - it) * viewHeight <= tolerancePx } ?: y
        return RulerGuidePoint(snappedX.coerceIn(0f, 1f), snappedY.coerceIn(0f, 1f))
    }

    fun translationForBounds(
        state: CanvasGuideState,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        pageWidth: Float,
        pageHeight: Float,
        viewWidth: Float,
        viewHeight: Float,
        tolerancePx: Float,
    ): RulerGuidePoint {
        val normalized = state.normalized()
        if (viewWidth <= 0f || viewHeight <= 0f || pageWidth <= 0f || pageHeight <= 0f || tolerancePx < 0f) return RulerGuidePoint(0f, 0f)
        val xAnchors = listOf(left, (left + right) / 2f, right)
        val yAnchors = listOf(top, (top + bottom) / 2f, bottom)
        val xOffsets = buildList {
            xAnchors.forEach { anchor ->
                if (normalized.snapsToGrid) add(nearestGrid(normalized, anchor, pageWidth, pageHeight, vertical = true) - anchor)
                if (normalized.snapsToGuides) add(normalized.verticalGuideX - anchor)
            }
        }
        val yOffsets = buildList {
            yAnchors.forEach { anchor ->
                if (normalized.snapsToGrid) add(nearestGrid(normalized, anchor, pageWidth, pageHeight, vertical = false) - anchor)
                if (normalized.snapsToGuides) add(normalized.horizontalGuideY - anchor)
            }
        }
        val dx = xOffsets.minByOrNull(::abs)?.takeIf { abs(it) * viewWidth <= tolerancePx } ?: 0f
        val dy = yOffsets.minByOrNull(::abs)?.takeIf { abs(it) * viewHeight <= tolerancePx } ?: 0f
        return RulerGuidePoint(dx, dy)
    }

    fun hitTest(state: CanvasGuideState, xPx: Float, yPx: Float, width: Float, height: Float, radiusPx: Float): CanvasGuideGestureMode? {
        if (!state.alignmentGuidesEnabled || width <= 0f || height <= 0f || radiusPx < 0f) return null
        val normalized = state.normalized()
        val verticalDistance = abs(xPx - normalized.verticalGuideX * width)
        val horizontalDistance = abs(yPx - normalized.horizontalGuideY * height)
        return when {
            verticalDistance > radiusPx && horizontalDistance > radiusPx -> null
            verticalDistance <= horizontalDistance -> CanvasGuideGestureMode.VERTICAL
            else -> CanvasGuideGestureMode.HORIZONTAL
        }
    }

    fun move(state: CanvasGuideState, mode: CanvasGuideGestureMode, xPx: Float, yPx: Float, width: Float, height: Float): CanvasGuideState {
        val normalized = state.normalized()
        if (width <= 0f || height <= 0f) return normalized
        return when (mode) {
            CanvasGuideGestureMode.VERTICAL -> normalized.copy(verticalGuideX = (xPx / width).finiteOr(normalized.verticalGuideX).coerceIn(0f, 1f))
            CanvasGuideGestureMode.HORIZONTAL -> normalized.copy(horizontalGuideY = (yPx / height).finiteOr(normalized.horizontalGuideY).coerceIn(0f, 1f))
        }
    }

    /**
     * Page-pixel positions of the grid lines across [length] page pixels, main lines flagged; every
     * division line is a line to snap to. Empty when they would be closer than [minimumStep].
     */
    fun lines(state: CanvasGuideState, pageWidth: Float, pageHeight: Float, vertical: Boolean, minimumStep: Float = 0f): List<Pair<Float, Boolean>> {
        val normalized = state.normalized()
        val length = if (vertical) pageWidth else pageHeight
        val origin = normalized.origin(pageWidth, pageHeight).let { if (vertical) it.first else it.second }
        val step = normalized.gridSpacing / normalized.gridDivisions
        if (length <= 0f || step < minimumStep) return emptyList()
        val first = kotlin.math.ceil((0f - origin) / step).toInt()
        val last = kotlin.math.floor((length - origin) / step).toInt()
        return (first..last).map { index -> origin + index * step to (Math.floorMod(index, normalized.gridDivisions) == 0) }
    }

    /** [value] (a page fraction) moved to the nearest grid line along x ([vertical] lines) or y. */
    private fun nearestGrid(state: CanvasGuideState, value: Float, pageWidth: Float, pageHeight: Float, vertical: Boolean): Float {
        val length = if (vertical) pageWidth else pageHeight
        val origin = state.origin(pageWidth, pageHeight).let { if (vertical) it.first else it.second }
        val step = (state.gridSpacing / state.gridDivisions).coerceAtLeast(.0001f)
        val px = value.finiteOr(0f) * length
        return (origin + round((px - origin) / step) * step) / length
    }

    private data class Candidate(val axis: CanvasGuideAxis, val value: Float, val distancePx: Float, val source: CanvasGuideSource)
}

private fun Float.finiteOr(fallback: Float): Float = takeIf(Float::isFinite) ?: fallback
