package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokePostCorrection
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.stroke.StrokeShaper
import app.inkloom.engine.v5.stroke.StrokeShapingProgram
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/**
 * Wraps a brush's [PaintOp] with taper, speed and direction dynamics and post correction.
 *
 * Live samples get their size and opacity factors as they arrive. At pen-up a pixel-length end
 * taper rolls the delta back to a checkpoint just before the tail and repaints only the tail;
 * post correction, stroke-share tapers and sessions without checkpoints repaint the whole stroke
 * in a fresh delta. Either way the stroke still publishes once, as one undo step.
 */
class StrokeShapingPaintOp(
    private val inner: PaintOp,
    val program: StrokeShapingProgram,
    /**
     * Each open tail checkpoint can copy every tile the stroke touches. A stroke larger than this
     * drops them and repaints whole at pen-up instead, so a page-wide tip never holds page copies.
     */
    private val maxCheckpointedBytes: Long = Runtime.getRuntime().maxMemory() / CHECKPOINT_HEAP_SHARE,
) : PaintOp {
    override val capabilities: PaintOpCapabilities get() = inner.capabilities

    override fun begin(context: PaintOpContext): PaintOpSession = Session(context, startInner(context))

    private fun startInner(context: PaintOpContext): PublishablePaintOpSession =
        inner.begin(context) as? PublishablePaintOpSession ?: error("Shaped strokes need a publishable PaintOp")

    private class TailMark(val sampleIndex: Int, val checkpoint: PaintCheckpoint)

    inner class Session(
        private val context: PaintOpContext,
        private var paint: PublishablePaintOpSession,
    ) : PublishablePaintOpSession {
        override val presentationKind: PaintPresentationKind get() = paint.presentationKind

        private val samples = ArrayList<StrokeSample>()
        private var distances = FloatArray(INITIAL_CAPACITY)
        private val live = StrokeShaper(program)
        private val pending = ArrayList<StrokeSample>(BATCH_SAMPLES)
        private var innerOrdinal = 0L
        private var innerSequence = 0L
        private var dirty: PixelRect? = null
        private var callDirty: PixelRect? = null
        private val tail = (paint as? CheckpointablePaintOpSession)?.takeIf { it.supportsCheckpoints && program.repaintsTail }
        private val marks = ArrayDeque<TailMark>()
        private val markSpacing = (program.taperEndLength * .5f).coerceAtLeast(MINIMUM_MARK_SPACING)
        private var nextMarkDistance = 0f
        /** Set once the stroke is too large to checkpoint; pen-up then repaints the whole stroke. */
        private var tailDropped = false

        /** Open tail checkpoints; exposed for tests. */
        val openMarkCount: Int get() = marks.size

        override fun apply(batch: PaintBatch): PaintResult {
            require(!batch.terminal) { "Terminal batch must finish" }
            callDirty = null
            var changed = false
            for (sample in batch.samples) {
                record(sample)
                val shaped = live.nextSegment(sample)
                if (tail != null && !tailDropped && samples.size > 1 && live.distance >= nextMarkDistance) {
                    changed = flush(terminal = false) || changed
                    marks.addLast(TailMark(samples.lastIndex, tail.checkpoint()))
                    nextMarkDistance = live.distance + markSpacing
                }
                pending += shaped
            }
            changed = flush(terminal = false) || changed
            releaseStaleMarks()
            if (tail != null && !tailDropped && tail.checkpointedBytes > maxCheckpointedBytes) {
                tailDropped = true
                repeat(marks.size) { tail.releaseOldestCheckpoint() }
                marks.clear()
            }
            return PaintResult(context.transactionId, batch.ordinal, changed, callDirty)
        }

        override fun finish(batch: PaintBatch): PaintResult {
            require(batch.terminal) { "Finish needs the terminal batch" }
            val before = dirty
            batch.samples.forEach(::record)
            val total = StrokeShaper.pathLength(samples)
            val mark = tail?.let { marks.lastOrNull { distances[it.sampleIndex - 1] <= total - program.taperEndLength } }
            when {
                program.replaysWholeStroke || program.repaintsTail && mark == null ||
                    program.hasTaper && total < StrokeShaper.DOT_LENGTH -> repaintWholeStroke()
                mark != null -> {
                    requireNotNull(tail).restore(mark.checkpoint)
                    repaintFrom(mark.sampleIndex, samples, total)
                }
                else -> {
                    batch.samples.forEach { pending += live.nextSegment(it) }
                    flush(terminal = true)
                }
            }
            // A repaint may clear pixels it does not redraw, so pen-up reports the whole stroke.
            return PaintResult(context.transactionId, batch.ordinal, dirty != before || batch.samples.isNotEmpty(), dirty)
        }

        override fun previewSnapshot(): PixelTileSurfaceSnapshot = paint.previewSnapshot()

        override fun publish(): PublishedPaintDelta {
            val published = paint.publish()
            val bounds = dirty
            return if (bounds == null) published
            else published.copy(dirtyBounds = published.dirtyBounds?.union(bounds) ?: bounds)
        }

        override fun cancel() = paint.cancel()

        private fun repaintWholeStroke() {
            paint.cancel()
            paint = startInner(context)
            innerOrdinal = 0L
            val path = if (program.postCorrection > 0f) {
                StrokePostCorrection.apply(samples, program.postCorrection, program.postCorrectionSharpAngles,
                    StrokeShapingProgram.correctionScale(program, samples), bezier = program.postCorrectionBezier)
            } else samples
            repaintFrom(0, path, StrokeShaper.pathLength(path))
        }

        /** Reshapes the whole path with its length known and repaints it from [firstIndex]. */
        private fun repaintFrom(firstIndex: Int, path: List<StrokeSample>, total: Float) {
            val shaper = StrokeShaper(program, total)
            path.forEachIndexed { index, sample ->
                val shaped = shaper.nextSegment(sample)
                if (index >= firstIndex) {
                    pending += shaped
                    if (pending.size >= BATCH_SAMPLES) flush(terminal = false)
                }
            }
            flush(terminal = true)
        }

        private fun record(sample: StrokeSample) {
            if (samples.size == distances.size) distances = distances.copyOf(distances.size * 2)
            val previous = samples.lastOrNull()
            distances[samples.size] = if (previous == null) 0f else distances[samples.size - 1] +
                kotlin.math.hypot(sample.point.x - previous.point.x, sample.point.y - previous.point.y)
            samples += sample
        }

        /** A checkpoint may go once the next one already sits before any possible tail. */
        private fun releaseStaleMarks() {
            val session = tail ?: return
            while (marks.size >= 2 && distances[marks[1].sampleIndex - 1] <= live.distance - program.taperEndLength) {
                marks.removeFirst()
                session.releaseOldestCheckpoint()
            }
        }

        private fun flush(terminal: Boolean): Boolean {
            if (pending.isEmpty() && !terminal) return false
            // In-between taper samples share their input report's sequence, so the inner paint
            // op gets its own strictly increasing numbering.
            val batch = PaintBatch(context.transactionId, innerOrdinal++,
                pending.map { it.copy(inputSequence = innerSequence++) }, null, terminal)
            pending.clear()
            val result = if (terminal) paint.finish(batch) else paint.apply(batch)
            result.dirtyBounds?.let { bounds ->
                dirty = dirty?.union(bounds) ?: bounds
                callDirty = callDirty?.union(bounds) ?: bounds
            }
            return result.changed
        }
    }

    companion object {
        private const val BATCH_SAMPLES = 64
        private const val INITIAL_CAPACITY = 256
        private const val MINIMUM_MARK_SPACING = 4f
        private const val CHECKPOINT_HEAP_SHARE = 12L

        /** Wraps [paintOp] when [program] shapes its strokes; otherwise returns it unchanged. */
        fun shapeIfNeeded(
            paintOp: PaintOp,
            program: app.inkloom.brushpresetv5.CompiledBrushProgramV5,
            documentPixelsPerReferencePixel: Float,
            viewScale: Float = 1f,
            fingerTaper: Boolean = false,
        ): PaintOp = StrokeShapingProgram.from(program, documentPixelsPerReferencePixel, viewScale, fingerTaper)
            ?.let { StrokeShapingPaintOp(paintOp, it) } ?: paintOp
    }
}
