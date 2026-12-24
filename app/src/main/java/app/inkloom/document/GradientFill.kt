package app.inkloom.document

import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Build
import kotlinx.serialization.Serializable
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

@Serializable
enum class GradientKind { LINEAR, RADIAL, ELLIPSE, ANGULAR, REFLECTED, DIAMOND }

@Serializable
enum class GradientEdgeMode { CLAMP, REPEAT, MIRROR, TRANSPARENT }

@Serializable
data class GradientColorStop(val position: Float, val colorArgb: Long)

@Serializable
data class GradientDefinition(
    val kind: GradientKind = GradientKind.LINEAR,
    val edgeMode: GradientEdgeMode = GradientEdgeMode.CLAMP,
    val reverse: Boolean = false,
    val dither: Boolean = true,
    val ellipseRatio: Float = .6f,
    val stops: List<GradientColorStop>,
) {
    fun normalized(): GradientDefinition = copy(
        ellipseRatio = ellipseRatio.takeIf(Float::isFinite)?.coerceIn(.1f, 1f) ?: .6f,
        stops = GradientColors.normalize(stops),
    )
}

object GradientColors {
    /** [stop] with its alpha scaled by the Gradient tool's [opacity]. */
    fun withOpacity(stop: GradientColorStop, opacity: Float): GradientColorStop {
        if (opacity >= 1f) return stop
        val alpha = ((stop.colorArgb ushr 24 and 0xFF) * opacity.coerceIn(0f, 1f) + .5f).toLong().coerceIn(0, 255)
        return stop.copy(colorArgb = (alpha shl 24) or (stop.colorArgb and 0xFFFFFFL))
    }

    fun normalize(stops: List<GradientColorStop>): List<GradientColorStop> {
        val safe = stops.mapNotNull { stop ->
            stop.position.takeIf(Float::isFinite)?.let { GradientColorStop(it.coerceIn(0f, 1f), stop.colorArgb and 0xFFFFFFFFL) }
        }.sortedBy(GradientColorStop::position)
        if (safe.size >= 2) return safe
        val color = safe.firstOrNull()?.colorArgb ?: 0xFF111111L
        return listOf(GradientColorStop(0f, color), GradientColorStop(1f, 0xFFFFFFFFL))
    }

    /** [stops] with each run between two colours easing in and out (an S curve) instead of running straight. */
    fun eased(stops: List<GradientColorStop>): List<GradientColorStop> {
        val normalized = normalize(stops)
        return normalized.zipWithNext().flatMap { (left, right) ->
            if (right.position - left.position < .000001f || left.colorArgb == right.colorArgb) listOf(left)
            else (0 until EASE_STEPS).map { step ->
                val t = step / EASE_STEPS.toFloat()
                val color = sample(listOf(GradientColorStop(0f, left.colorArgb), GradientColorStop(1f, right.colorArgb)), t * t * (3f - 2f * t), GradientEdgeMode.CLAMP)
                GradientColorStop(left.position + (right.position - left.position) * t, color.toUInt().toLong())
            }
        } + normalized.last()
    }

    /** Straight pieces an eased run is made of: within one level of the true curve. */
    private const val EASE_STEPS = 16

    fun resolved(definition: GradientDefinition): List<GradientColorStop> {
        val stops = definition.normalized().stops
        return if (!definition.reverse) stops else stops.map { GradientColorStop(1f - it.position, it.colorArgb) }.sortedBy(GradientColorStop::position)
    }

    fun sample(stops: List<GradientColorStop>, rawPosition: Float, edgeMode: GradientEdgeMode): Int {
        val normalized = normalize(stops)
        val position = when (edgeMode) {
            GradientEdgeMode.CLAMP -> rawPosition.coerceIn(0f, 1f)
            GradientEdgeMode.REPEAT -> rawPosition - floor(rawPosition)
            GradientEdgeMode.MIRROR -> {
                val wrapped = rawPosition - floor(rawPosition / 2f) * 2f
                if (wrapped <= 1f) wrapped else 2f - wrapped
            }
            GradientEdgeMode.TRANSPARENT -> if (rawPosition !in 0f..1f) return 0 else rawPosition
        }
        val rightIndex = normalized.indexOfFirst { it.position >= position }.takeIf { it >= 0 } ?: normalized.lastIndex
        if (rightIndex == 0) return normalized.first().colorArgb.toInt()
        val left = normalized[rightIndex - 1]
        val right = normalized[rightIndex]
        val amount = ((position - left.position) / (right.position - left.position).coerceAtLeast(.000001f)).coerceIn(0f, 1f)
        val leftColor = left.colorArgb.toInt()
        val rightColor = right.colorArgb.toInt()
        val alpha = lerp(leftColor ushr 24 and 0xFF, rightColor ushr 24 and 0xFF, amount)
        val red = lerp(leftColor ushr 16 and 0xFF, rightColor ushr 16 and 0xFF, amount)
        val green = lerp(leftColor ushr 8 and 0xFF, rightColor ushr 8 and 0xFF, amount)
        val blue = lerp(leftColor and 0xFF, rightColor and 0xFF, amount)
        return alpha shl 24 or (red shl 16) or (green shl 8) or blue
    }

    private fun lerp(start: Int, end: Int, amount: Float) = (start + (end - start) * amount).toInt().coerceIn(0, 255)
}

object GradientStopCodec {
    fun encode(stops: List<GradientColorStop>): String = GradientColors.normalize(stops).joinToString(";") { stop ->
        "${stop.position},${stop.colorArgb.toString(16)}"
    }

    fun decode(encoded: String?): List<GradientColorStop> {
        val parsed = encoded.orEmpty().split(';').mapNotNull { token ->
            val parts = token.split(',', limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val position = parts[0].toFloatOrNull() ?: return@mapNotNull null
            val color = parts[1].toLongOrNull(16) ?: return@mapNotNull null
            GradientColorStop(position, color)
        }
        return GradientColors.normalize(parsed)
    }
}

object GradientGeometry {
    fun snapEnd(startX: Float, startY: Float, endX: Float, endY: Float, width: Float, height: Float, enabled: Boolean, stepDegrees: Float): RulerGuidePoint {
        if (!enabled || width <= 0f || height <= 0f) return RulerGuidePoint(endX, endY)
        val dx = (endX - startX) * width
        val dy = (endY - startY) * height
        val distance = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (distance <= .000001f) return RulerGuidePoint(endX, endY)
        val step = stepDegrees.takeIf(Float::isFinite)?.coerceIn(1f, 90f) ?: 45f
        val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val snapped = round(angle / step) * step
        val radians = Math.toRadians(snapped.toDouble())
        return RulerGuidePoint(
            startX + cos(radians).toFloat() * distance / width,
            startY + sin(radians).toFloat() * distance / height,
        )
    }
}

object GradientShaderFactory {
    fun create(definition: GradientDefinition, startX: Float, startY: Float, endX: Float, endY: Float): Shader {
        val normalized = definition.normalized()
        val stops = GradientColors.resolved(normalized)
        val colors = stops.map { it.colorArgb.toInt() }.toIntArray()
        val positions = stops.map(GradientColorStop::position).toFloatArray()
        val dx = endX - startX
        val dy = endY - startY
        val radius = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val tileMode = tileMode(normalized.edgeMode)
        return when (normalized.kind) {
            GradientKind.LINEAR -> LinearGradient(startX, startY, endX.takeUnless { it == startX && endY == startY } ?: startX + 1f, endY, colors, positions, tileMode)
            GradientKind.RADIAL -> RadialGradient(startX, startY, radius, colors, positions, tileMode)
            GradientKind.ELLIPSE -> RadialGradient(startX, startY, radius, colors, positions, tileMode).also { shader ->
                val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                shader.setLocalMatrix(Matrix().apply {
                    postTranslate(-startX, -startY)
                    postRotate(-angle)
                    postScale(1f, normalized.ellipseRatio)
                    postRotate(angle)
                    postTranslate(startX, startY)
                })
            }
            GradientKind.ANGULAR -> SweepGradient(startX, startY, colors, positions).also { shader ->
                shader.setLocalMatrix(Matrix().apply { postRotate(Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat(), startX, startY) })
            }
            GradientKind.REFLECTED -> {
                val reflectedStops = buildList {
                    stops.asReversed().forEach { add(GradientColorStop((1f - it.position) * .5f, it.colorArgb)) }
                    stops.drop(1).forEach { add(GradientColorStop(.5f + it.position * .5f, it.colorArgb)) }
                }.sortedBy(GradientColorStop::position)
                LinearGradient(
                    startX - dx,
                    startY - dy,
                    startX + dx,
                    startY + dy,
                    reflectedStops.map { it.colorArgb.toInt() }.toIntArray(),
                    reflectedStops.map(GradientColorStop::position).toFloatArray(),
                    tileMode,
                )
            }
            GradientKind.DIAMOND -> diamondShader(startX, startY, dx, dy, radius, colors, positions, tileMode)
        }
    }

    /**
     * Within a quarter of the plane a diamond is a straight gradient, so it is four of those, each showing
     * in its own quarter: as exact, as finely dithered and as sharp at its colours' edges as the straight one.
     */
    private fun diamondShader(startX: Float, startY: Float, dx: Float, dy: Float, radius: Float, colors: IntArray, positions: FloatArray, tileMode: Shader.TileMode): Shader {
        val length = hypot(dx, dy)
        val alongX = if (length > 0f) dx / length else 1f
        val alongY = if (length > 0f) dy / length else 0f
        val turn = Matrix().apply { setRotate(Math.toDegrees(atan2(alongY.toDouble(), alongX.toDouble())).toFloat(), startX, startY) }
        return listOf(1 to 1, -1 to 1, -1 to -1, 1 to -1).mapIndexed { quarter, (along, across) ->
            val straight: Shader = LinearGradient(startX, startY, startX + radius * (along * alongX - across * alongY) / 2f,
                startY + radius * (along * alongY + across * alongX) / 2f, colors, positions, tileMode)
            // The same edges in every quarter's mask, so each point belongs to exactly one of them.
            val mask = SweepGradient(startX, startY, IntArray(8) { if (it / 2 == quarter) Color.WHITE else Color.TRANSPARENT },
                floatArrayOf(0f, .25f, .25f, .5f, .5f, .75f, .75f, 1f)).apply { setLocalMatrix(turn) }
            ComposeShader(straight, mask, PorterDuff.Mode.DST_IN) as Shader
        }.reduce { whole, part -> ComposeShader(whole, part, PorterDuff.Mode.ADD) }
    }

    private fun tileMode(mode: GradientEdgeMode): Shader.TileMode = when (mode) {
        GradientEdgeMode.CLAMP -> Shader.TileMode.CLAMP
        GradientEdgeMode.REPEAT -> Shader.TileMode.REPEAT
        GradientEdgeMode.MIRROR -> Shader.TileMode.MIRROR
        GradientEdgeMode.TRANSPARENT -> if (Build.VERSION.SDK_INT >= 31) Shader.TileMode.DECAL else Shader.TileMode.CLAMP
    }
}

fun PageElement.Shape.gradientDefinition(): GradientDefinition? {
    if (gradientEndArgb == null && gradientStops.size < 2) return null
    val fallbackStart = fillArgb ?: colorArgb
    val stops = gradientStops.takeIf { it.size >= 2 } ?: listOf(
        GradientColorStop(0f, fallbackStart),
        GradientColorStop(1f, gradientEndArgb ?: fallbackStart),
    )
    return GradientDefinition(
        kind = gradientKind,
        edgeMode = gradientEdgeMode,
        reverse = gradientReverse,
        dither = gradientDither,
        ellipseRatio = gradientEllipseRatio,
        stops = stops,
    ).normalized()
}
