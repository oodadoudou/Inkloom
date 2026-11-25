package app.inkloom.settings

/**
 * The interface colour schemes. UI tones only: document paper, pixels and exported colours never use
 * these values. Studio schemes are neutral greys with no colour cast, the canvas surround ([workspace])
 * darker than the panels so it never competes with the artwork; Paper is a warm off-white set where the
 * page reads as a sheet on a quiet surround. Each has one muted [accent], used only for selection and
 * where a dragged panel will land.
 *
 * The persisted names of the earlier grey levels still load: SOFT reads as MEDIUM, LIGHT as PAPER.
 */
enum class UiGrayTheme(
    /** Canvas surround and window background. */
    val workspace: Int,
    /** Panels and docks. */
    val surface: Int,
    /** Bars and raised chrome. */
    val raised: Int,
    /** Selected rows and tools. */
    val selected: Int,
    val text: Int,
    val muted: Int,
    val divider: Int,
    /** Input fields and value-bar tracks. */
    val field: Int,
    /** The filled part of a value bar. */
    val fill: Int,
    val accent: Int,
    val light: Boolean,
) {
    DARK(0x232323, 0x323232, 0x383838, 0x4E4E4E, 0xDCDCDC, 0xA3A3A3, 0x434343, 0x2A2A2A, 0x4C4C4C, 0x7EA2CC, false),
    MEDIUM(0x3A3A3A, 0x4A4A4A, 0x505050, 0x646464, 0xF0F0F0, 0xC2C2C2, 0x5C5C5C, 0x404040, 0x666666, 0x8FB0D6, false),
    PAPER(0xECE9E2, 0xFBFAF7, 0xF7F5F0, 0xE6E1D7, 0x2B2926, 0x6E6962, 0xE0DBD2, 0xF1EEE8, 0xDED8CC, 0x4D6E96, true);

    /** [color] as opaque ARGB. */
    fun argb(color: Int): Int = (0xFF shl 24) or (color and 0xFFFFFF)

    companion object {
        val DEFAULT = DARK
        fun decode(name: String?): UiGrayTheme = when (name) {
            "SOFT" -> MEDIUM
            "LIGHT" -> PAPER
            else -> entries.firstOrNull { it.name == name } ?: DEFAULT
        }
    }
}
