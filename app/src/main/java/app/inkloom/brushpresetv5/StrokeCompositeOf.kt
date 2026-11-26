package app.inkloom.brushpresetv5

import app.inkloom.engine.v5.surface.StrokeComposite
import app.inkloom.engine.v5.surface.WatercolorEdge

/**
 * The blending mode and watercolor edge a preset's strokes land with. Erasers and mask strokes
 * land plainly; distances scale by [pixelsPerReferencePixel].
 */
fun CompiledBrushProgramV5.strokeComposite(pixelsPerReferencePixel: Float, plain: Boolean): StrokeComposite =
    if (plain || output == BrushOutput.ERASE) StrokeComposite.NORMAL
    else StrokeComposite(preset.deposition.blendMode, WatercolorEdge.of(preset.watercolorEdge, pixelsPerReferencePixel))
        .takeUnless { it.isPlain } ?: StrokeComposite.NORMAL
