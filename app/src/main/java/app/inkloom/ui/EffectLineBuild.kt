package app.inkloom.ui

import app.inkloom.document.EffectLineKind
import app.inkloom.document.EffectLineReference
import app.inkloom.document.EffectLineShape
import app.inkloom.document.LayerGenerator
import app.inkloom.settings.EffectLineBase
import app.inkloom.settings.EffectLineDestination
import app.inkloom.settings.EffectLineValues
import kotlin.math.roundToInt

/** Where a drawn reference line puts the lines: the centre and ellipse (page fractions), or the drawn curve or line. */
internal data class EffectLinePlacement(val centerX: Float = .5f, val centerY: Float = .5f, val innerWidth: Float = .5f,
    val innerHeight: Float = .35f, val points: List<Float>? = null, val smooth: Boolean = false, val bezierOrder: Int = 0)

/** Turns an effect line sub tool's settings into a lines layer and back, for the tool and the Object tool. */
internal object EffectLineBuild {
    private fun reference(base: EffectLineBase) = when (base) {
        EffectLineBase.START -> EffectLineReference.INNER
        EffectLineBase.MIDDLE -> EffectLineReference.MIDDLE
        EffectLineBase.END -> EffectLineReference.OUTER
    }

    private fun pct(on: Boolean, value: Int) = if (on) value / 100f else 0f

    /** The lines [v] draws of [kind] at [placement], in [line] with [fill] under them. */
    fun generator(kind: EffectLineKind, v: EffectLineValues, placement: EffectLinePlacement, line: Long, fill: Long, seed: Int,
                  bend: Float = 0f): LayerGenerator.EffectLines = LayerGenerator.EffectLines(
        kind = kind, centerX = placement.centerX, centerY = placement.centerY, innerWidth = placement.innerWidth, innerHeight = placement.innerHeight,
        angleDegrees = v.angle, thickness = v.brushSize, lengthJitter = pct(v.lengthDisarrayOn, v.lengthDisarray), colorArgb = line, seed = seed,
        gapDisarray = pct(v.gapDisarrayOn, v.gapDisarray), grouping = if (v.groupOn) v.groupSize else 0,
        groupingDisarray = pct(v.groupDisarrayOn, v.groupDisarray), groupGap = v.groupGap, extendLines = v.extend, reference = reference(v.base),
        unevenCount = if (v.jagOn && kind != EffectLineKind.SPEED) v.jagNumber else 0, fillCenter = v.fillOn && kind != EffectLineKind.SPEED,
        fillArgb = fill, fillOpacity = v.fillOpacity / 100f, onEditingLayer = v.destination == EffectLineDestination.EDITING_LAYER,
        toning = v.toning && v.destination != EffectLineDestination.EDITING_LAYER,
        shape = EffectLineShape(points = placement.points, smooth = placement.smooth, bezierOrder = placement.bezierOrder, gapAngle = if (v.gapByDistance || kind == EffectLineKind.SPEED) null else v.gapAngle,
            gapDistance = v.gapDistance, maxLines = v.maxLines, length = v.length, sizeDisarray = pct(v.sizeDisarrayOn, v.sizeDisarray),
            startGap = if (v.startGapOn) v.startGap else 0f, taperIn = pct(v.taperInOn, v.taperIn), taperOut = pct(v.taperOutOn, v.taperOut),
            jagHeight = v.jagLength, makeCurve = v.makeCurve, bend = bend, antiAlias = v.antiAlias > 0, antiAliasLevel = v.antiAlias),
    )

    fun placement(g: LayerGenerator.EffectLines) = EffectLinePlacement(g.centerX, g.centerY, g.innerWidth, g.innerHeight, g.shape?.points, g.shape?.smooth == true,
        g.shape?.bezierOrder ?: 0)

    /** [g] with [v]'s settings, keeping where it is, its colours and its seed (the Object tool's rows). */
    fun restyled(g: LayerGenerator.EffectLines, v: EffectLineValues): LayerGenerator.EffectLines =
        generator(g.kind, v, placement(g), g.colorArgb, g.fillArgb, g.seed, g.shape?.bend ?: 0f).let { made ->
            made.copy(onEditingLayer = false, toning = g.toning, shape = made.shape?.copy(bends = g.shape?.bends.orEmpty(), placedBends = g.shape?.placedBends.orEmpty()))
        }

    /** [g]'s settings as the rows show them; switches that are off keep [base]'s values. */
    fun values(g: LayerGenerator.EffectLines, base: EffectLineValues): EffectLineValues {
        val s = g.shape ?: EffectLineShape()
        fun on(value: Float) = value > 0f
        fun percent(value: Float, fallback: Int) = if (value > 0f) (value * 100f).roundToInt() else fallback
        return base.copy(
            brushSize = g.thickness, sizeDisarrayOn = on(s.sizeDisarray), sizeDisarray = percent(s.sizeDisarray, base.sizeDisarray),
            taperInOn = on(s.taperIn), taperIn = percent(s.taperIn, base.taperIn), taperOutOn = on(s.taperOut), taperOut = percent(s.taperOut, base.taperOut),
            antiAlias = s.antiAliasMode, gapByDistance = s.gapAngle == null, gapAngle = s.gapAngle ?: base.gapAngle, gapDistance = s.gapDistance,
            gapDisarrayOn = on(g.gapDisarray), gapDisarray = percent(g.gapDisarray, base.gapDisarray),
            groupOn = g.grouping > 0, groupSize = g.grouping.takeIf { it > 0 } ?: base.groupSize,
            groupDisarrayOn = on(g.groupingDisarray), groupDisarray = percent(g.groupingDisarray, base.groupDisarray), groupGap = g.groupGap,
            maxLines = s.maxLines, length = s.length, lengthDisarrayOn = on(g.lengthJitter), lengthDisarray = percent(g.lengthJitter, base.lengthDisarray),
            extend = g.extendLines, base = when (g.reference) {
                EffectLineReference.INNER -> EffectLineBase.START
                EffectLineReference.MIDDLE -> EffectLineBase.MIDDLE
                EffectLineReference.OUTER -> EffectLineBase.END
            },
            startGapOn = on(s.startGap), startGap = if (s.startGap > 0f) s.startGap else base.startGap,
            jagOn = g.unevenCount > 0, jagNumber = g.unevenCount.takeIf { it > 0 } ?: base.jagNumber, jagLength = s.jagHeight,
            makeCurve = s.makeCurve, fillOn = g.fillCenter, fillOpacity = (g.fillOpacity * 100f).roundToInt(), angle = g.angleDegrees,
        ).normalized()
    }
}
