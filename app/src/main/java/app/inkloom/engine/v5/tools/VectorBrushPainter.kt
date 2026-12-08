package app.inkloom.engine.v5.tools

import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.CompiledBrushProgramV5
import app.inkloom.brushpresetv5.RenderBackend
import app.inkloom.document.VectorFrame
import app.inkloom.document.VectorPenStyle
import app.inkloom.document.VectorStroke
import app.inkloom.document.VectorStrokeBrush
import app.inkloom.engine.v5.material.BrushTipMaskCache
import app.inkloom.engine.v5.raster.DryBlend
import app.inkloom.engine.v5.raster.PaintOp
import app.inkloom.engine.v5.raster.PaintOpCapabilities
import app.inkloom.engine.v5.raster.PaintOpContext
import app.inkloom.engine.v5.raster.PaintOpSession
import app.inkloom.engine.v5.raster.PaintResult
import app.inkloom.engine.v5.raster.PaintSampleTransform
import app.inkloom.engine.v5.raster.PublishablePaintOpSession
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.surface.PixelTileSurface

/**
 * Paints vector lines that keep their brush through the raster brush engine, the way the live
 * stroke painted them: the brush's own seed sets its texture, the line's seed its random dabs,
 * and the line's width profile sets the dab size. Lines without a paintable brush (no snapshot,
 * a missing tip file, a wet or erasing brush) are left to the round pen. Compiled programs and
 * tip masks are held in small bounded caches.
 */
class VectorBrushPainter(masks: BrushTipMaskCache = BrushTipMaskCache(DEFAULT_MASK_BYTES)) {
    private val ops = BrushProgramPaintOps(masks)
    private val programs = object : LinkedHashMap<String, CompiledBrushProgramV5?>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CompiledBrushProgramV5?>?) = size > PROGRAMS
    }

    /** The program [stroke]'s brush compiles to; null when the line is drawn with the round pen. */
    fun program(stroke: VectorStroke): CompiledBrushProgramV5? {
        val brush = stroke.brush ?: return null
        val preset = brush.preset ?: return null
        synchronized(programs) { if (programs.containsKey(brush.snapshot)) return programs[brush.snapshot] }
        val compiled = runCatching { CompiledBrushProgramV5.compile(preset) }.getOrNull()?.takeIf(::supports)
        synchronized(programs) { programs[brush.snapshot] = compiled }
        return compiled
    }

    /** [stroke]'s brush on [surface], fed the line's samples; null when it has no paintable brush. */
    fun paint(surface: PixelTileSurface, stroke: VectorStroke, frame: VectorFrame,
              transforms: List<PaintSampleTransform> = listOf(PaintSampleTransform.Identity)): BrushPaint? {
        val program = program(stroke) ?: return null
        val brush = stroke.brush ?: return null
        val paint = ops.build(BrushPaintRequest(program, surface, diameterPixels(stroke, frame), stroke.colorArgb,
            masterOpacity(stroke.opacity, program), brush.subColorArgb, DryBlend.SOURCE_OVER, null, transforms, widthFromSamples = true))
            ?: return null
        return BrushPaint(VectorLineSamplesPaintOp(paint.paintOp, stroke.minimumPressureScale), paint.maximumRadius * TIP_DIAGONAL, paint.backend)
    }

    /** How far [stroke]'s brush paints from its centre line in frame pixels; null for the round pen. */
    fun reach(stroke: VectorStroke, frame: VectorFrame): Float? = program(stroke)?.let { program ->
        ops.maximumRadius(program, diameterPixels(stroke, frame), frame.width.toFloat()) * TIP_DIAGONAL
    }

    companion object {
        private const val DEFAULT_MASK_BYTES = 8L * 1024L * 1024L
        private const val PROGRAMS = 16
        /** Rotated and jittered tips reach their corners: a square tip's half diagonal. */
        private const val TIP_DIAGONAL = 1.4143f

        /** The painter for callers without their own tip cache. */
        val shared: VectorBrushPainter by lazy { VectorBrushPainter() }

        /** Vector lines keep painting brushes; wet paint mixes with what is below and erasers remove. */
        fun supports(program: CompiledBrushProgramV5): Boolean =
            program.output == BrushOutput.PAINT && program.backend != RenderBackend.WET_PAINT

        /** The line opacity (the round pen's) for the UI's master opacity with [program]. */
        fun lineOpacity(masterOpacity: Float, program: CompiledBrushProgramV5?): Float =
            (masterOpacity * (program?.deposition?.flow ?: 1f)).coerceIn(0f, 1f)

        /** The master opacity behind a line opacity, so brush and round pen agree on one stored value. */
        fun masterOpacity(lineOpacity: Float, program: CompiledBrushProgramV5): Float {
            val flow = program.deposition.flow
            return if (flow > 0f) (lineOpacity / flow).coerceIn(0f, 1f) else lineOpacity
        }

        fun diameterPixels(stroke: VectorStroke, frame: VectorFrame): Float = (stroke.diameter * frame.pixelsPerUnit).coerceIn(.1f, app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)

        /** The style a new line gets from [program]: the round pen's settings and, when lines can keep it, the brush. */
        fun penStyle(program: CompiledBrushProgramV5?, masterOpacity: Float, subColorArgb: Int) = VectorPenStyle(
            lineOpacity(masterOpacity, program),
            if (program?.pressure?.widthEnabled == true) program.pressure.widthMinimum.coerceIn(0f, 1f) else 1f,
            1f,
            program?.takeIf(::supports)?.let { VectorStrokeBrush.of(it.preset, 1L, subColorArgb) },
        )

        /** A new line's settings for [diameter] page units; its points and seed come when it is drawn. */
        fun pen(program: CompiledBrushProgramV5?, colorArgb: Int, masterOpacity: Float, subColorArgb: Int, diameter: Float): VectorStroke {
            val style = penStyle(program, masterOpacity, subColorArgb)
            return VectorStroke(points = listOf(0f, 0f, 1f), colorArgb = colorArgb, diameter = diameter, opacity = style.opacity,
                minimumPressureScale = style.minimumPressureScale, hardness = style.hardness, brush = style.brush)
        }
    }
}

/**
 * Feeds a brush the samples of a vector line: the line's width profile as each sample's size
 * scale, and no tilt or orientation, which lines do not store. Live strokes and replays both
 * paint through this, so a re-rendered line matches the one that was drawn.
 */
class VectorLineSamplesPaintOp(private val inner: PaintOp, private val minimumPressureScale: Float) : PaintOp {
    override val capabilities: PaintOpCapabilities get() = inner.capabilities

    override fun begin(context: PaintOpContext): PaintOpSession {
        val session = inner.begin(context) as? PublishablePaintOpSession ?: error("Vector brushes need a publishable paint operation")
        return object : PublishablePaintOpSession by session {
            override fun apply(batch: PaintBatch): PaintResult = session.apply(lineSamples(batch))
            override fun finish(batch: PaintBatch): PaintResult = session.finish(lineSamples(batch))
        }
    }

    private fun lineSamples(batch: PaintBatch): PaintBatch = if (batch.samples.isEmpty()) batch else batch.copy(samples = batch.samples.map { sample ->
        val scale = minimumPressureScale + (1f - minimumPressureScale) * sample.pressure.coerceIn(0f, 1f)
        sample.copy(tiltRadians = 0f, orientationRadians = 0f, sizeScale = scale)
    })
}
