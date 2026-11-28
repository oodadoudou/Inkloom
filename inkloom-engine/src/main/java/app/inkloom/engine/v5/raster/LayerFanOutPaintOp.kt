package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/**
 * One stroke painted on several layers at once, as Clip Studio Paint's "Erase on all layers".
 *
 * [primary] paints the editing layer; each of [others] paints its own layer with the same batches,
 * and [presentation] shows each of them live, as the editing layer's stroke is shown. Publishing the
 * stroke publishes every layer's delta; the others' are kept for [takeOthers], so the caller can
 * record them with the primary as one undo step.
 */
class LayerFanOutPaintOp(
    private val primary: PaintOp,
    private val others: List<Layer>,
) : PaintOp {
    /** Another layer: [paintOp] paints [surface]. */
    class Layer(val layerId: String, val surface: PixelTileSurface, val paintOp: PaintOp)

    override val capabilities: PaintOpCapabilities get() = primary.capabilities

    private val published = ArrayList<Pair<String, PublishedPaintDelta>>()
    @Volatile private var live: Session? = null

    /** Another layer's part of the stroke while it is drawn, for the canvas to show; null when there is none. */
    fun presentation(layerId: String): app.inkloom.engine.v5.runtime.ActiveStrokePresentation? = live?.presentation(layerId)

    /** The other layers' published deltas of the last stroke, by layer id; cleared by the call. */
    fun takeOthers(): List<Pair<String, PublishedPaintDelta>> = synchronized(published) {
        published.toList().also { published.clear() }
    }

    override fun begin(context: PaintOpContext): PaintOpSession {
        val main = publishable(primary.begin(context))
        val rest = ArrayList<Other>(others.size)
        try {
            // Each layer's op checks that its own layer has not changed since the stroke began.
            others.forEach { layer ->
                val backdrop = layer.surface.snapshot()
                rest += Other(layer.layerId, backdrop, publishable(layer.paintOp.begin(context.copy(backdropGeneration = layer.surface.revision))))
            }
        } catch (failure: Throwable) {
            main.cancel()
            rest.forEach { it.session.cancel() }
            throw failure
        }
        return Session(main, rest).also { live = it }
    }

    private fun publishable(session: PaintOpSession) =
        session as? PublishablePaintOpSession ?: error("Painting several layers needs publishable paint operations")

    private class Other(val layerId: String, val backdrop: PixelTileSurfaceSnapshot, val session: PublishablePaintOpSession) {
        @Volatile var dirty: app.inkloom.engine.v5.surface.PixelRect? = null
        fun include(result: PaintResult) { result.dirtyBounds?.let { bounds -> dirty = dirty?.union(bounds) ?: bounds } }
    }

    private inner class Session(
        private val main: PublishablePaintOpSession,
        private val rest: List<Other>,
    ) : PublishablePaintOpSession {
        override val presentationKind: PaintPresentationKind get() = main.presentationKind

        fun presentation(layerId: String): app.inkloom.engine.v5.runtime.ActiveStrokePresentation? {
            val other = rest.firstOrNull { it.layerId == layerId } ?: return null
            val dirty = other.dirty ?: return null
            val blend = when (other.session.presentationKind) {
                PaintPresentationKind.ERASE_COVERAGE -> app.inkloom.engine.v5.runtime.ActiveStrokePresentationBlend.DESTINATION_OUT
                PaintPresentationKind.SOURCE_ATOP_DELTA -> app.inkloom.engine.v5.runtime.ActiveStrokePresentationBlend.SOURCE_ATOP
                PaintPresentationKind.SOURCE_DELTA -> app.inkloom.engine.v5.runtime.ActiveStrokePresentationBlend.SOURCE_OVER
                PaintPresentationKind.COMPOSITE_REPLACEMENT -> return null
            }
            return runCatching { app.inkloom.engine.v5.runtime.ActiveStrokePresentation(other.backdrop, other.session.previewSnapshot(), blend, dirty) }.getOrNull()
        }

        override fun apply(batch: PaintBatch): PaintResult {
            val result = main.apply(batch)
            rest.forEach { it.include(it.session.apply(batch)) }
            return result
        }

        override fun finish(batch: PaintBatch): PaintResult {
            val result = main.finish(batch)
            rest.forEach { it.include(it.session.finish(batch)) }
            return result
        }

        override fun cancel() {
            if (live === this) live = null
            main.cancel()
            rest.forEach { it.session.cancel() }
        }

        override fun previewSnapshot(): PixelTileSurfaceSnapshot = main.previewSnapshot()

        override fun publish(): PublishedPaintDelta {
            if (live === this) live = null
            val deltas = rest.map { it.layerId to it.session.publish() }
            synchronized(published) {
                published.forEach { it.second.record.close() }
                published.clear()
                published += deltas
            }
            return main.publish()
        }
    }
}
