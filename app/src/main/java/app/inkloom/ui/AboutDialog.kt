package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.BuildConfig
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk

/** CSP's About Clip Studio Paint and Version information: the app's version and the open-source notices. */
@Composable
internal fun AboutDialog(language: UiLanguage, onDismiss: () -> Unit) {
    StudioDialog(onDismissRequest = onDismiss, title = { Text("Inkloom ${BuildConfig.VERSION_NAME}") }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OpenSourceNotices.forEach { notice ->
                Column {
                    Text(notice.name, color = Ink, fontSize = 13.sp)
                    Text("${notice.licence} · ${notice.url}", color = MutedInk, fontSize = 11.sp)
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(language.text("Close", "关闭")) } })
}
