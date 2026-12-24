package app.inkloom.settings

import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientColors
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import kotlinx.serialization.Serializable

/** What a gradient runs to: its own stops, or the drawing colour to the background colour or to nothing. */
@Serializable
enum class GradientEnds { OWN, BACKGROUND, TRANSPARENT }

/** Gradient tool settings kept beside AppSettings' own. */
@Serializable
data class GradientExtras(
    /** Anti-aliasing (FillAntiAlias, on for the plain gradients). */
    val antiAlias: Boolean = true,
    /** The colours ease in and out along an S curve. */
    val smooth: Boolean = false,
    /** Set by the two gradients of the drawing colours, which then follow those colours. */
    val ends: GradientEnds = GradientEnds.OWN,
) {
    companion object {
        /** The gradient tool's stops as they paint now, from the drawing colour [main]; easing comes on top ([painted]). */
        fun stops(settings: AppSettings, main: Int, background: Int): List<GradientColorStop> =
            stops(settings, CanvasPreferences.decode(settings.canvasPreferences).gradient.ends, main, background)

        private fun stops(settings: AppSettings, ends: GradientEnds, main: Int, background: Int): List<GradientColorStop> {
            val first = main.toUInt().toLong()
            return when (ends) {
                GradientEnds.OWN -> GradientColors.normalize(settings.gradientStops).mapIndexed { index, stop -> if (index == 0) stop.copy(colorArgb = first) else stop }
                GradientEnds.BACKGROUND -> listOf(GradientColorStop(0f, first), GradientColorStop(1f, background.toUInt().toLong()))
                GradientEnds.TRANSPARENT -> listOf(GradientColorStop(0f, first), GradientColorStop(1f, first and 0xFFFFFFL))
            }
        }

        /** [stops], eased when the S curve is on. */
        fun painted(settings: AppSettings, main: Int, background: Int): List<GradientColorStop> =
            CanvasPreferences.decode(settings.canvasPreferences).gradient.let { extras ->
                stops(settings, extras.ends, main, background).let { if (extras.smooth) GradientColors.eased(it) else it }
            }

        /** [settings] with stops of the user's own. */
        fun withStops(settings: AppSettings, stops: List<GradientColorStop>): AppSettings =
            change(settings) { it.copy(ends = GradientEnds.OWN) }.copy(gradientStops = GradientColors.normalize(stops))

        /** [settings] with [preset] chosen; the two gradients of the drawing colours go on following them. */
        fun withPreset(settings: AppSettings, preset: NamedGradientPreset): AppSettings {
            val definition = preset.definition
            return withStops(settings, definition.stops).copy(gradientKind = definition.kind, gradientEdgeMode = definition.edgeMode,
                gradientReverse = definition.reverse, gradientDither = definition.dither, gradientEllipseRatio = definition.ellipseRatio)
                .let { next -> change(next) { it.copy(ends = BuiltInGradients.endsOf(preset.id)) } }
        }

        fun change(settings: AppSettings, edit: (GradientExtras) -> GradientExtras): AppSettings =
            settings.copy(canvasPreferences = CanvasPreferences.decode(settings.canvasPreferences).let { it.copy(gradient = edit(it.gradient)) }.encode())

        /** The selection a gradient fills: with Anti-aliasing off its soft edge is cut hard, half-covered pixels in, the rest out. */
        fun selection(mask: MaskTileSurfaceSnapshot?, antiAlias: Boolean): MaskTileSurfaceSnapshot? =
            if (antiAlias || mask == null) mask else mask.thresholded(HARD_EDGE)

        private const val HARD_EDGE = 128
    }
}
