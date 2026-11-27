package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/**
 * One stroke painted on several layers at once, as Clip Studio Paint's "Erase on all layers".
 *
 * [primary] paints the editing layer and owns the live preview; each of [others] paints its own
 * layer with the same batches. Publishing the stroke publishes every layer's delta; the others'
 * are kept for [takeOthers], so the caller can record them with the primary as one undo step.
 */
class LayerFanOutPaintOp(
    private val primary: PaintOp,
    private val others: List<Layer>,
) : PaintOp {
    /** Another layer: [paintOp] paints [surface]. */
    class Layer(val layerId: String, val surface: PixelTileSurface, val paintOp: PaintOp)

    override val capabilities: PaintOpCapabilities get() = primary.capabilities

    private val published = ArrayList<Pair<String, PublishedPaintDelta>>()

    /** The other layers' published deltas of the last stroke, by layer id; cleared by the call. */
    fun takeOthers(): List<Pair<String, PublishedPaintDelta>> = synchronized(published) {
        published.toList().also { published.clear() }
    }

    override fun begin(context: PaintOpContext): PaintOpSession {
        val main = publishable(primary.begin(context))
        val rest = ArrayList<Pair<String, PublishablePaintOpSession>>(others.size)
        try {
            // Each layer's op checks that its own layer has not changed since the stroke began.
            others.forEach { layer ->
                rest += layer.layerId to publishable(layer.paintOp.begin(context.copy(backdropGeneration = layer.surface.revision)))
            }
        } catch (failure: Throwable) {
            main.cancel()
            rest.forEach { it.second.cancel() }
            throw failure
        }
        return Session(main, rest)
    }

    private fun publishable(session: PaintOpSession) =
        session as? PublishablePaintOpSession ?: error("Painting several layers needs publishable paint operations")

    private inner class Session(
        private val main: PublishablePaintOpSession,
        private val rest: List<Pair<String, PublishablePaintOpSession>>,
    ) : PublishablePaintOpSession {
        override val presentationKind: PaintPresentationKind get() = main.presentationKind

        override fun apply(batch: PaintBatch): PaintResult {
            val result = main.apply(batch)
            rest.forEach { it.second.apply(batch) }
            return result
        }

        override fun finish(batch: PaintBatch): PaintResult {
            val result = main.finish(batch)
            rest.forEach { it.second.finish(batch) }
            return result
        }

        override fun cancel() {
            main.cancel()
            rest.forEach { it.second.cancel() }
        }

        override fun previewSnapshot(): PixelTileSurfaceSnapshot = main.previewSnapshot()

        override fun publish(): PublishedPaintDelta {
            val deltas = rest.map { (layerId, session) -> layerId to session.publish() }
            synchronized(published) {
                published.forEach { it.second.record.close() }
                published.clear()
                published += deltas
            }
            return main.publish()
        }
    }
}
