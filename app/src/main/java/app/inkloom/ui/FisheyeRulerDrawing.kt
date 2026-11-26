package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.document.FisheyeLens
import app.inkloom.document.PerspectiveRuler

/**
 * A fisheye perspective ruler's guides: the eye level and the fans of lines towards each snapping
 * vanishing point, every one an arc through the lens, plus the lens edge and the optional grid.
 */
internal fun drawFisheyeGuides(canvas: Canvas, ruler: PerspectiveRuler, width: Float, height: Float, paint: Paint, path: Path) {
    val lens = FisheyeLens.of(ruler, width, height)
    fun polyline(line: FloatArray) {
        path.reset(); path.moveTo(line[0], line[1])
        for (i in 1 until line.size / 2) path.lineTo(line[i * 2], line[i * 2 + 1])
        canvas.drawPath(path, paint)
    }
    fun line(x: Float, y: Float, tx: Float, ty: Float) { polyline(lens.ray(x, y, tx, ty)); polyline(lens.ray(tx, ty, x, y)) }
    val points = (0 until ruler.count).map { ruler.x(it) * width to ruler.y(it) * height }
    // Eye level: through the first two points, or level through a single point.
    if (points.size >= 2) line(points[0].first, points[0].second, points[1].first, points[1].second)
    else line(points[0].first, points[0].second, points[0].first + width, points[0].second)
    canvas.drawCircle(ruler.centerX * width, ruler.centerY * height, lens.horizonRadius, paint)
    val alpha = paint.alpha
    paint.alpha = 110
    points.forEachIndexed { index, (x, y) ->
        if (!ruler.snap[index]) return@forEachIndexed
        for (k in 0..FAN_LINES) {
            val t = k / FAN_LINES.toFloat()
            polyline(lens.ray(x, y, t * width, if (y < height / 2) height else 0f))
            polyline(lens.ray(x, y, if (x < width / 2) width else 0f, t * height))
        }
    }
    // 1- and 2-point perspective also have upright lines (and 1-point level ones), bent by the lens too.
    fun along(x: Float, y: Float, dx: Float, dy: Float) { polyline(lens.rayAlong(x, y, dx, dy)); polyline(lens.rayAlong(x, y, -dx, -dy)) }
    val cx = ruler.centerX * width; val cy = ruler.centerY * height
    if (ruler.count <= 2) for (k in 0..FAN_LINES) along(k / FAN_LINES.toFloat() * width, cy, 0f, 1f)
    if (ruler.count == 1) for (k in 0..FAN_LINES) along(cx, k / FAN_LINES.toFloat() * height, 1f, 0f)
    if (ruler.grid) points.take(2).forEach { (x, y) -> for (k in -10..20) polyline(lens.ray(x, y, k / 10f * width, height * 1.5f)) }
    paint.alpha = alpha
}

/** The lens centre handle: a ring with a cross, shown while the ruler is being edited. */
internal fun drawFisheyeCenter(canvas: Canvas, ruler: PerspectiveRuler, width: Float, height: Float, radius: Float, paint: Paint, fill: Paint) {
    val x = ruler.centerX * width; val y = ruler.centerY * height
    canvas.drawCircle(x, y, radius, fill)
    canvas.drawCircle(x, y, radius, paint)
    canvas.drawLine(x - radius * 1.6f, y, x + radius * 1.6f, y, paint)
    canvas.drawLine(x, y - radius * 1.6f, x, y + radius * 1.6f, paint)
}

private const val FAN_LINES = 8
