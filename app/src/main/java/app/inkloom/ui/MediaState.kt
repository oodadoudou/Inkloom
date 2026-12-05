package app.inkloom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.settings.MediaCommands

/** Which audio or movie command is waiting for [MediaHost] to run it. */
internal object MediaState {
    var pending by mutableStateOf<String?>(null)

    fun request(id: String) { pending = id }
}

/** The commands of [MediaCommands], run by the host the editor shows. */
internal fun mediaCommands(available: Boolean): List<EditorCommand> = MediaCommands.specs.map { spec ->
    EditorCommand(spec.id, enabled = { available || spec.id == MediaCommands.NEW_FROM_VIDEO }) { MediaState.request(spec.id) }
}
