package app.inkloom.ui

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.settings.text

/** CSP's File > Revert, open while its confirmation shows. */
internal object RevertState {
    var open by mutableStateOf(false)
}

/**
 * CSP's File > Revert: the file goes back to its last save point and every change since is dropped,
 * which can't be undone. Inkloom saves as it goes, so its save point is the file as it was opened.
 */
@Composable
internal fun RevertDialog(canvas: InkCanvasView?, onDismiss: () -> Unit) {
    val language = LocalUiLanguage.current
    fun t(en: String, zh: String) = language.text(en, zh)
    val reachable = canvas?.canRevert == true
    StudioDialog(onDismissRequest = onDismiss, title = { Text(t("Revert", "复原")) }, text = {
        Text(if (reachable) t("Discard every change since the file was opened?", "放弃打开文件以来的所有更改？")
            else t("The oldest changes are no longer kept, so the file can't go back to how it was opened.",
                "最早的更改已不再保留，无法复原到打开时的状态。"))
    }, confirmButton = { TextButton(onClick = { canvas?.revert(); onDismiss() }, enabled = reachable) { Text(t("Revert", "复原")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel", "取消")) } })
}
