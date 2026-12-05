package app.inkloom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.settings.FilesPrintCommands

/** Which files-and-print command is waiting for the editor's host ([FilesPrintHost]) to run it. */
internal object FilesPrintState {
    var pending by mutableStateOf<String?>(null)

    fun request(id: String) { pending = id }
}

/** The commands of [FilesPrintCommands], run by the host the editor shows. */
internal fun filesPrintCommands(available: Boolean): List<EditorCommand> = FilesPrintCommands.specs.map { spec ->
    EditorCommand(spec.id, enabled = { available }) { FilesPrintState.request(spec.id) }
}
