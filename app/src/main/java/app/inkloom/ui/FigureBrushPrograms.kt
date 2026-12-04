package app.inkloom.ui

import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.CompiledBrushProgramV5
import app.inkloom.settings.FigureBrush

/** The brush the Figure tool draws with: the chosen brush under the tool's own [FigureBrush], compiled once per change. */
internal object FigureBrushPrograms {
    private var memo: Triple<BrushPresetV5, FigureBrush, CompiledBrushProgramV5>? = null

    fun of(program: CompiledBrushProgramV5, brush: FigureBrush): CompiledBrushProgramV5 {
        memo?.let { (preset, settings, compiled) -> if (preset == program.preset && settings == brush) return compiled }
        return CompiledBrushProgramV5.compile(brush.applyTo(program.preset)).also { memo = Triple(program.preset, brush, it) }
    }
}
