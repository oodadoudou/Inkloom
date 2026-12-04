package app.inkloom.settings

import kotlinx.serialization.Serializable

/** The tools besides the Figure tool that draw a figure or place points, each with its own [FigureOptions]. */
@Serializable
enum class FigureInputTool { SELECTION_MARQUEE, SELECTION_POLYLINE, FRAME, BALLOON, RULER, DUST }

fun CanvasPreferences.figureInput(tool: FigureInputTool): FigureOptions = figureInputs[tool]?.normalized() ?: FigureOptions()

fun CanvasPreferences.withFigureInput(tool: FigureInputTool, options: FigureOptions): CanvasPreferences =
    copy(figureInputs = figureInputs + (tool to options.normalized()))
