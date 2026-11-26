package app.inkloom.pixel

import app.inkloom.engine.v5.raster.PaintOp
import app.inkloom.engine.v5.raster.PaintOpCapabilities
import app.inkloom.engine.v5.raster.PaintOpContext
import app.inkloom.engine.v5.raster.PaintOpKind
import app.inkloom.engine.v5.raster.PaintOpSession
import app.inkloom.engine.v5.raster.PaintPresentationKind
import app.inkloom.engine.v5.raster.PaintResult
import app.inkloom.engine.v5.raster.PublishablePaintOpSession
import app.inkloom.engine.v5.raster.PublishedPaintDelta
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.surface.ActiveStrokeDeltaBlend
import app.inkloom.engine.v5.surface.ActiveStrokeDeltaTileSurface
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import kotlin.math.floor

/** The spray is never narrower than this, so it scatters even at small brush sizes. */
const val MIN_SPRAY_SIZE = 5

/** Ordered-dither coverage of the dither brush. */
enum class DitherLevel(val threshold: Int) { QUARTER(4), HALF(8), THREE_QUARTERS(12) }

/** What a pixel pencil stroke paints. [color] is opaque ARGB; [erase] removes pixels instead. */
class PixelPencil(
    val color: Int,
    val size: Int,
    val shape: PixelShape,
    /** Ordered-dither coverage, or null to paint every pixel. */
    val dither: DitherLevel? = null,
    val erase: Boolean = false,
    /** Row-major selection over the whole picture; null paints everywhere. */
    val mask: BooleanArray? = null,
    val mirror: Mirror = Mirror.NONE,
    /** Drops the corner pixel of every L-shaped step (one-pixel brushes only). */
    val pixelPerfect: Boolean = false,
    /** Scatters a few random pixels of the brush at each step instead of the whole brush (airbrush). */
    val spray: Boolean = false,
    /** A brush made from a selection; its shape replaces [size] and [shape]. */
    val pattern: BrushPattern? = null,
    val seed: Long = 0L,
    /** Tile mode: pixels past one edge land at the opposite one. */
    val wrap: Boolean = false,
    /** Linked tiles: where else each painted pixel goes (the same spot in identical tiles). */
    val instances: ((Int, Int) -> List<Pair<Int, Int>>)? = null,
)

/**
 * A paint operation for Inkloom's stroke runtime that sets whole pixels with no anti-aliasing.
 * Inkloom's own stamp operation always softens edges, so pixel art gets this one; everything
 * around it (the stroke worker, sample handling, the gesture-local delta, publishing) is Inkloom's.
 * Every batch of newly painted pixels is also handed to [onCells] as packed (y shl 32 | x) values.
 */
class PixelPaintOp(
    private val document: PixelTileSurface,
    private val pencil: PixelPencil,
    private val onCells: (Collection<Long>) -> Unit = {},
) : PaintOp {
    private val footprint: List<Pair<Int, Int>> = when {
        pencil.pattern != null -> pencil.pattern.cells.map { (dx, dy, _) -> dx to dy }
        pencil.spray -> PixelOps.footprint(maxOf(pencil.size, MIN_SPRAY_SIZE), PixelShape.ROUND)
        else -> PixelOps.footprint(pencil.size, pencil.shape)
    }
    private val patternColors: List<Int>? = pencil.pattern?.cells?.map { it.third }
    private val random = kotlin.random.Random(pencil.seed)

    /** The colour each painted cell took from the brush pattern (packed y shl 32 | x), newest stamp last. */
    val stampColors = HashMap<Long, Int>()

    override val capabilities = PaintOpCapabilities(
        kind = if (pencil.erase) PaintOpKind.ERASER else PaintOpKind.DRY_INK,
        destinationSampling = pencil.erase,
        evolvesAfterInput = false,
        maximumHaloPixels = 0,
    )

    override fun begin(context: PaintOpContext): PaintOpSession {
        require(context.backdropGeneration == document.revision)
        val blend = if (pencil.erase) ActiveStrokeDeltaBlend.DESTINATION_OUT else ActiveStrokeDeltaBlend.SOURCE_OVER
        return Session(context, ActiveStrokeDeltaTileSurface(document, "pixel pencil", blend))
    }

    private inner class Session(
        private val context: PaintOpContext,
        private val delta: ActiveStrokeDeltaTileSurface,
    ) : PublishablePaintOpSession {
        override val presentationKind =
            if (pencil.erase) PaintPresentationKind.ERASE_COVERAGE else PaintPresentationKind.SOURCE_DELTA
        private var state = State.ACTIVE
        private var lastOrdinal = -1L
        private var lastX = 0
        private var lastY = 0
        private var started = false
        private var dirty: PixelRect? = null
        private val perfect = pencil.pixelPerfect && pencil.size == 1 && pencil.pattern == null && !pencil.spray
        /** Centre pixels not yet stamped: the newest two may still turn out to be an L's corner. */
        private val pending = ArrayList<Pair<Int, Int>>()

        override fun apply(batch: PaintBatch): PaintResult = run(batch, finishing = false)

        override fun finish(batch: PaintBatch): PaintResult = run(batch, finishing = true)

        override fun previewSnapshot(): PixelTileSurfaceSnapshot {
            check(state == State.ACTIVE || state == State.FINISHED)
            return delta.previewSnapshot()
        }

        override fun publish(): PublishedPaintDelta {
            check(state == State.FINISHED)
            state = State.PUBLISHED
            return PublishedPaintDelta(delta.publish(), document.snapshot(), dirty)
        }

        override fun cancel() {
            check(state == State.ACTIVE || state == State.FINISHED)
            state = State.CANCELED
            delta.rollback()
        }

        private fun run(batch: PaintBatch, finishing: Boolean): PaintResult {
            check(state == State.ACTIVE)
            require(batch.transactionId == context.transactionId)
            require(batch.ordinal == lastOrdinal + 1L)
            lastOrdinal = batch.ordinal
            val cells = LinkedHashSet<Long>()
            for (sample in batch.samples) {
                val x = floor(sample.point.x).toInt()
                val y = floor(sample.point.y).toInt()
                if (!started) {
                    started = true
                    visit(x, y, cells)
                } else if (x != lastX || y != lastY) {
                    // The first point of the line is the pixel the previous sample already visited.
                    PixelOps.line(lastX, lastY, x, y).drop(1).forEach { (cx, cy) -> visit(cx, cy, cells) }
                }
                lastX = x; lastY = y
            }
            if (finishing) { pending.forEach { (px, py) -> stamp(px, py, cells) }; pending.clear() }
            val changed = write(cells)
            if (changed != null) dirty = dirty?.union(changed) ?: changed
            if (finishing) state = State.FINISHED
            return PaintResult(context.transactionId, batch.ordinal, changed != null, changed)
        }

        /** One centre pixel of the path; pixel-perfect strokes hold the newest two back. */
        private fun visit(x: Int, y: Int, into: MutableSet<Long>) {
            if (!perfect) { stamp(x, y, into); return }
            pending += x to y
            if (pending.size >= 3 && PixelOps.isCorner(pending[pending.size - 3], pending[pending.size - 2], pending[pending.size - 1])) {
                pending.removeAt(pending.size - 2)
            }
            while (pending.size > 2) { val (px, py) = pending.removeAt(0); stamp(px, py, into) }
        }

        private fun stamp(cx: Int, cy: Int, into: MutableSet<Long>) {
            val width = document.logicalWidth
            val height = document.logicalHeight
            val picks = if (pencil.spray) List(maxOf(1, footprint.size / SPRAY_SHARE)) { random.nextInt(footprint.size) } else footprint.indices
            for (k in picks) {
                val (dx, dy) = footprint[k]
                var sx = cx + dx; var sy = cy + dy
                if (pencil.wrap) { sx = Math.floorMod(sx, width); sy = Math.floorMod(sy, height) }
                // The pixel itself must be on the canvas; its images are checked by the mirror.
                if (sx !in 0 until width || sy !in 0 until height) continue
                pencil.mirror.forEach(sx, sy, width, height) { x, y ->
                    if (pencil.dither != null && !PixelOps.ditherCovers(x, y, pencil.dither)) return@forEach
                    if (pencil.mask?.get(y * width + x) == false) return@forEach
                    val cell = (y.toLong() shl 32) or x.toLong()
                    into += cell
                    patternColors?.let { stampColors[cell] = it[k] }
                    pencil.instances?.invoke(x, y)?.forEach { (ix, iy) ->
                        if (pencil.mask?.get(iy * width + ix) == false) return@forEach
                        val linked = (iy.toLong() shl 32) or ix.toLong()
                        into += linked
                        patternColors?.let { stampColors[linked] = it[k] }
                    }
                }
            }
        }

        private fun write(cells: Set<Long>): PixelRect? {
            if (cells.isEmpty()) return null
            val size = document.tileSize
            val value = if (pencil.erase) -1 else pencil.color or (0xFF shl 24)
            var all: PixelRect? = null
            cells.groupBy { cell -> PixelTileKey((cell and 0xFFFFFFFFL).toInt() / size, (cell ushr 32).toInt() / size) }
                .forEach { (key, tileCells) ->
                    val left = key.column * size
                    val top = key.row * size
                    var minX = size; var minY = size; var maxX = -1; var maxY = -1
                    for (cell in tileCells) {
                        val x = (cell and 0xFFFFFFFFL).toInt() - left
                        val y = (cell ushr 32).toInt() - top
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                    val local = PixelRect(minX, minY, maxX + 1, maxY + 1)
                    delta.editTile(key, local) { pixels, stride ->
                        for (cell in tileCells) {
                            pixels[((cell ushr 32).toInt() - top) * stride + (cell and 0xFFFFFFFFL).toInt() - left] = value
                        }
                    }
                    val area = PixelRect(left + local.left, top + local.top, left + local.right, top + local.bottom)
                    all = all?.union(area) ?: area
                }
            onCells(cells)
            return all
        }
    }

    private enum class State { ACTIVE, FINISHED, PUBLISHED, CANCELED }

    private companion object {
        /** One pixel in this many of the spray's area lands at each step. */
        const val SPRAY_SHARE = 12
    }
}
