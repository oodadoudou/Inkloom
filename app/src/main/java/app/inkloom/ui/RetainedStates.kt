package app.inkloom.ui

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

/**
 * State kept by the view model, so it outlives the activity being made again (a turn of the
 * screen while the system file picker is open): the export settings waiting for the picked file.
 */
internal class RetainedStates {
    private val states = HashMap<String, MutableState<*>>()

    @Suppress("UNCHECKED_CAST")
    fun <T> state(key: String, initial: () -> T): MutableState<T> = states.getOrPut(key) { mutableStateOf(initial()) } as MutableState<T>
}
