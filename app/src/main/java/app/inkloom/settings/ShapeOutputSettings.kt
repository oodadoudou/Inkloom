package app.inkloom.settings

import app.inkloom.document.FigureKind
import app.inkloom.document.ShapeOutput

/** The shape tool's output in a canvas or pixel file ([picture]) or in a notebook. */
fun AppSettings.shapeOutput(picture: Boolean): ShapeOutput = if (picture) pictureShapeOutput else notebookShapeOutput

fun AppSettings.withShapeOutput(picture: Boolean, output: ShapeOutput): AppSettings =
    if (picture) copy(pictureShapeOutput = output) else copy(notebookShapeOutput = output)

/** The figure the shape tool paints with the brush, or null when it makes shape objects. */
fun AppSettings.brushFigure(picture: Boolean): FigureKind? = figureKind.takeIf { shapeOutput(picture) == ShapeOutput.BRUSH }
