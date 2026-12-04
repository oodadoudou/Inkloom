package app.inkloom.settings

import kotlinx.serialization.Serializable

/** CSP's Eyedropper settings beyond AppSettings' own: Exclude draft / locked layers and Show color picker circle. */
@Serializable
data class EyedropperExtras(
    val excludeDraft: Boolean = false,
    val excludeLocked: Boolean = false,
    val ring: Boolean = true,
) {
    /**
     * The layers the eyedropper reads: [chosen] (null for every visible layer, out of [available])
     * without the draft and locked layers it is set to leave out.
     */
    fun referenced(chosen: Set<String>?, available: Set<String>, draft: Set<String>, locked: Set<String>): Set<String>? {
        if (!excludeDraft && !excludeLocked) return chosen
        val left = (if (excludeDraft) draft else emptySet()) + (if (excludeLocked) locked else emptySet())
        return (chosen ?: available) - left
    }
}
