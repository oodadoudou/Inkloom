package app.inkloom.importer

object SutUnitConverter {
    fun referencePixels(value: Float, unit: Int): Float =
        pixels(value, unit).coerceIn(.5f, 400f)

    /** [value] in reference-page pixels, however large. */
    fun pixels(value: Float, unit: Int): Float = if (unit == MILLIMETERS) value * PIXELS_PER_MILLIMETER else value

    const val MILLIMETERS = 2
    private const val PIXELS_PER_MILLIMETER = 3.7795275f
}
