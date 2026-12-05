package app.inkloom.ui

import java.util.Locale

/**
 * CSP's Preferences > Ruler/Unit: lengths shown in px or mm (Unit of length) and text sizes in pt or Q
 * (Text unit), through the open page's resolution. Values are kept in pixels; only how they show and
 * how typed values are read change.
 */
internal object DisplayUnits {
    /** The open page's resolution, dots per inch. */
    @Volatile var dpi = 300f

    private val ppi: Float get() = dpi.takeIf { it.isFinite() && it > 0f } ?: 300f
    private val mm: Boolean get() = ActiveCanvasPreferences.value.lengthUnit == MM
    private val q: Boolean get() = ActiveCanvasPreferences.value.textUnit == Q

    /** A length of [px] pixels as the palette shows it. */
    fun length(px: Float): String =
        if (mm) (px / ppi * MM_PER_INCH).let { String.format(Locale.ROOT, if (it < 10f) "%.2f mm" else "%.1f mm", it) }
        else (if (px < 10f) String.format(Locale.ROOT, "%.1f", px) else px.toInt().toString()) + " px"

    /**
     * The width of the open page as brushes paint it. A brush size is in units of a 1600-px-wide page,
     * not page pixels, so its millimetres scale with the page width.
     */
    @Volatile var brushPageWidth = BRUSH_REFERENCE_WIDTH

    private val brushScale: Float get() = (brushPageWidth.takeIf { it.isFinite() && it > 0f } ?: BRUSH_REFERENCE_WIDTH) / BRUSH_REFERENCE_WIDTH

    /** A brush size as the palettes show it: the size itself in px, the painted width in mm. */
    fun brushLength(size: Float): String = if (mm) length(size * brushScale) else length(size)

    /** What [text], typed into a box that showed the brush size [shown], means as a brush size. */
    fun typedBrush(text: String, shown: String): String {
        if (shown.trim().substringAfterLast(' ', "") != MM) return typed(text, shown)
        val number = text.trim().replace(',', '.').toFloatOrNull() ?: return text
        return (number / MM_PER_INCH * ppi / brushScale).toString()
    }

    /** A whole-pixel length, as the pixel settings show it. */
    fun wholeLength(px: Float): String = if (mm) length(px) else "${kotlin.math.round(px).toInt()} px"

    /** Millimetres or pixels (as [lengthUnit] names) per page pixel. */
    fun lengthScale(): Float = if (mm) MM_PER_INCH / ppi else 1f

    /** The unit lengths are shown in: "mm" or "px". */
    fun lengthUnit(): String = if (mm) MM else PX

    /** A text size of [px] page pixels as the Text tool shows it. */
    fun textSize(px: Float): String {
        val points = px / ppi * POINTS_PER_INCH
        val shown = if (q) points * Q_PER_POINT else points
        return String.format(Locale.ROOT, if (shown < 10f) "%.1f" else "%.0f", shown) + if (q) " Q" else " pt"
    }

    /** What [text], typed into a box that showed [shown], means in pixels: mm, pt and Q are converted back. */
    fun typed(text: String, shown: String): String {
        val unit = shown.trim().substringAfterLast(' ', "")
        val number = text.trim().replace(',', '.').toFloatOrNull() ?: return text
        return when (unit) {
            MM -> (number / MM_PER_INCH * ppi).toString()
            "pt" -> (number / POINTS_PER_INCH * ppi).toString()
            Q -> (number / Q_PER_POINT / POINTS_PER_INCH * ppi).toString()
            else -> text
        }
    }

    const val MM = "mm"
    const val PX = "px"
    const val Q = "Q"
    private const val MM_PER_INCH = 25.4f
    /** The page width a brush size is measured against (InkCanvasView's REFERENCE_WIDTH). */
    private const val BRUSH_REFERENCE_WIDTH = 1600f
    private const val POINTS_PER_INCH = 72f
    /** One Q is a quarter millimetre. */
    private const val Q_PER_POINT = MM_PER_INCH / POINTS_PER_INCH * 4f
}

/** A brush size's label; a value bar showing it reads typed millimetres back as a brush size. */
internal object BrushLength : (Float) -> String {
    override fun invoke(size: Float): String = DisplayUnits.brushLength(size)
}
