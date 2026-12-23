package app.inkloom.ui

import app.inkloom.document.FigureKind
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

internal fun UiLanguage.figureName(kind: FigureKind): String = when (kind) {
    FigureKind.LINE -> text("Line", "直线")
    FigureKind.CURVE -> text("Curve", "曲线")
    FigureKind.POLYLINE -> text("Polyline", "折线")
    FigureKind.RECTANGLE -> text("Rectangle", "矩形")
    FigureKind.ELLIPSE -> text("Ellipse", "椭圆")
    FigureKind.POLYGON -> text("Polygon", "多边形")
    FigureKind.SPLINE -> text("Spline", "连续曲线")
    FigureKind.LASSO_FILL -> text("Lasso fill", "套索填充")
    FigureKind.BEZIER -> text("Bezier", "贝塞尔曲线")
}
