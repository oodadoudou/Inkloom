package app.inkloom.settings

import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientDefinition
import app.inkloom.document.GradientKind

/**
 * The standard gradient set. The first two follow the current colours, as the
 * "drawing colour to background colour" and "drawing colour to transparent" sub tools do, so they
 * are built at the moment they are chosen; the rest are fixed colour sets. Built-ins are never
 * stored in the user library and cannot be edited there; saving one copies it.
 */
object BuiltInGradients {
    const val ID_PREFIX = "builtin:"

    fun all(mainArgb: Int, secondaryArgb: Int): List<NamedGradientPreset> = listOf(
        preset("main-to-secondary", "Drawing colour to background colour", argb(mainArgb), argb(secondaryArgb)),
        preset("main-to-transparent", "Drawing colour to transparent", argb(mainArgb), argb(mainArgb) and 0x00FFFFFFL),
        preset("sky", "Sky", 0xFF2E6FD8, 0xFF7FB8F0, 0xFFE8F4FF),
        preset("sunset", "Sunset", 0xFF3A2470, 0xFFC2457A, 0xFFF39A4C, 0xFFFFE08A),
        preset("night-sky", "Night sky", 0xFF05060F, 0xFF141B46, 0xFF3A2C6E),
        preset("rainbow", "Rainbow", 0xFFFF0000, 0xFFFF8A00, 0xFFFFE600, 0xFF2BD12B, 0xFF00C8FF, 0xFF2A4BFF, 0xFF9B2BFF),
        preset("black-to-white", "Black to white", 0xFF000000, 0xFFFFFFFF),
        // Stripe and Background stripe repeat in the current colours; Sphere is lit from its centre.
        banded("stripe", "Stripe", argb(mainArgb), argb(mainArgb) and 0x00FFFFFFL),
        banded("background-stripe", "Background stripe", argb(mainArgb), argb(secondaryArgb)),
        NamedGradientPreset(ID_PREFIX + "sphere", "Sphere", GradientDefinition(kind = GradientKind.RADIAL, reverse = true, stops = listOf(
            GradientColorStop(0f, 0xFF1A1A1A), GradientColorStop(.55f, argb(mainArgb)), GradientColorStop(1f, 0xFFFFFFFF))).normalized()),
        preset("daytime-sky", "Daytime sky", 0xFF3B82D6, 0xFF86BDEB, 0xFFDDEEFA),
    )

    /** What choosing the gradient [id] makes the tool run to. */
    fun endsOf(id: String?): GradientEnds = GradientEnds.entries.firstOrNull { idOf(it) == id && it != GradientEnds.OWN } ?: GradientEnds.OWN

    /** The built-in gradient that runs to [ends], or null for stops of the user's own. */
    fun idOf(ends: GradientEnds): String? = when (ends) {
        GradientEnds.OWN -> null
        GradientEnds.BACKGROUND -> ID_PREFIX + "main-to-secondary"
        GradientEnds.TRANSPARENT -> ID_PREFIX + "main-to-transparent"
    }

    /** Two colours in hard halves, repeated along the drag. */
    private fun banded(key: String, name: String, first: Long, second: Long) = NamedGradientPreset(ID_PREFIX + key, name,
        GradientDefinition(kind = GradientKind.LINEAR, edgeMode = app.inkloom.document.GradientEdgeMode.REPEAT, dither = false, stops = listOf(
            GradientColorStop(0f, first), GradientColorStop(.5f, first), GradientColorStop(.5f, second), GradientColorStop(1f, second))).normalized())

    fun isBuiltIn(id: String?): Boolean = id?.startsWith(ID_PREFIX) == true

    private fun argb(color: Int): Long = color.toUInt().toLong()

    private fun preset(key: String, name: String, vararg colors: Long): NamedGradientPreset {
        val stops = colors.mapIndexed { index, color -> GradientColorStop(index / (colors.size - 1f), color) }
        return NamedGradientPreset(ID_PREFIX + key, name, GradientDefinition(kind = GradientKind.LINEAR, stops = stops).normalized())
    }
}
