package app.inkloom.settings

import kotlinx.serialization.Serializable

/** CSP's Object tool Selection mode (ObjectSelectType): how a tap or an area drag changes what is selected. */
@Serializable
enum class ObjectSelectionMode {
    NEW, ADD, REMOVE, TOGGLE;

    /**
     * What is selected after a tap or an area drag that hit [hit], from [before]. The add-to-pick modifier
     * ([adding]) toggles while the mode is New selection, as it did before the mode existed.
     */
    fun applied(before: Set<String>, hit: Set<String>, adding: Boolean = false): Set<String> =
        when (if (adding && this == NEW) TOGGLE else this) {
            NEW -> hit
            ADD -> before + hit
            REMOVE -> before - hit
            TOGGLE -> (before - hit) + (hit - before)
        }
}
