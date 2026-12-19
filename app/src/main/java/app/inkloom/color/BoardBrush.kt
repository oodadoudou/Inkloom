package app.inkloom.color

import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.brushpresetv5.CompiledBrushProgramV5
import app.inkloom.brushpresetv5.strokeComposite
import app.inkloom.document.BrushAntiAlias
import app.inkloom.engine.v5.material.BrushTipMaskCache
import app.inkloom.engine.v5.raster.DryBlend
import app.inkloom.engine.v5.raster.PaintOp
import app.inkloom.engine.v5.raster.StrokeShapingPaintOp
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.StrokeComposite
import app.inkloom.engine.v5.tools.BrushPaintRequest
import app.inkloom.engine.v5.tools.BrushProgramPaintOps
import app.inkloom.model.SystemBrushCatalog

/**
 * The brush a stroke on a [MixingBoard] is laid with. It paints through the same engine as the
 * canvas, so paint on a board mixes, carries colour and follows the pen as it does on a page.
 */
class BoardBrush(
    val program: CompiledBrushProgramV5,
    private val ops: BrushProgramPaintOps,
    /** The brush's own radius in board pixels, as it would be in page pixels; null leaves the size to the board. */
    val radius: Float? = null,
    private val opacity: Float = 1f,
    private val subColorArgb: Int = 0xffffffff.toInt(),
    private val antiAlias: Int = BrushAntiAlias.MEDIUM,
    /** The width of the page the brush is set up for: sizes that follow the page keep theirs on a board. */
    private val pageWidth: Float = REFERENCE_WIDTH,
) {
    val erases: Boolean get() = program.output == BrushOutput.ERASE
    val composite: StrokeComposite get() = program.strokeComposite(pageWidth / REFERENCE_WIDTH, plain = false)

    /** One stroke's paint operation on [surface]; null when the brush's tip cannot be read. */
    fun paintOp(surface: PixelTileSurface, radius: Float, color: Int): PaintOp? = ops.build(BrushPaintRequest(
        program, surface, radius * 2f, color or (0xff shl 24), opacity, subColorArgb,
        if (erases) DryBlend.DESTINATION_OUT else DryBlend.SOURCE_OVER, antiAlias = antiAlias, pageWidth = pageWidth,
    ))?.let { StrokeShapingPaintOp.shapeIfNeeded(it.paintOp, program, pageWidth / REFERENCE_WIDTH) }

    companion object {
        /** The page width brush sizes are given for. */
        private const val REFERENCE_WIDTH = 1600f
        private const val MIXING_BRUSH = "system-everyday-brush"

        /** The brush boards mix with when the editor gives none: the everyday brush, which picks up and carries colour. */
        val mixing: BoardBrush by lazy {
            val preset = BrushPresetV5Import.requirePreset(requireNotNull(SystemBrushCatalog.byId(MIXING_BRUSH)))
            // On the canvas a light touch of this brush only spreads paint; on a board it must lay some too.
            BoardBrush(CompiledBrushProgramV5.compile(preset.copy(wetMix = preset.wetMix?.copy(blurPressure = 0f))),
                BrushProgramPaintOps(BrushTipMaskCache(1L * 1024L * 1024L)))
        }
    }
}
