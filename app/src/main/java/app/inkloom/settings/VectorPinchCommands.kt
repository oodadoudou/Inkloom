package app.inkloom.settings

/**
 * CSP's commands toolvectorpinchlevelminus / plus and toolvectorpinchareaminus / plus: Pinch vector
 * line's level (Correct line's strength) and effect range, stepped. The steps were not measured in CSP.
 */
object VectorPinchCommands {
    const val LEVEL_STEP = .05f
    const val AREA_STEP = 5f

    val ids: Map<String, Pair<Boolean, Int>> = mapOf(
        ExtraCommandCatalog.id("toolvectorpinchlevelminus") to (true to -1), ExtraCommandCatalog.id("toolvectorpinchlevelplus") to (true to 1),
        ExtraCommandCatalog.id("toolvectorpinchareaminus") to (false to -1), ExtraCommandCatalog.id("toolvectorpinchareaplus") to (false to 1),
    )

    fun stepped(settings: AppSettings, id: String): AppSettings {
        val (level, sign) = ids[id] ?: return settings
        if (level) return settings.copy(correctLineAmount = (settings.correctLineAmount + sign * LEVEL_STEP).coerceIn(0f, 1f))
        val options = VectorEditOptions.decode(settings.vectorEditOptions)
        return settings.copy(vectorEditOptions = options.copy(pinchArea = (options.pinchArea + sign * AREA_STEP).coerceIn(1f, 500f)).encode())
    }
}
