package app.inkloom.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.inkloom.BuildConfig
import app.inkloom.settings.FilesPrintCommands
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** Help pages kept in the app (assets/help), so Help works offline. */
internal object HelpPages {
    fun page(id: String): String? = when (id) {
        FilesPrintCommands.HELP_MANUAL -> "manual"
        FilesPrintCommands.HELP_GETTING_STARTED -> "getting-started"
        FilesPrintCommands.HELP_SUPPORT -> "support"
        FilesPrintCommands.HELP_WHATS_NEW -> "whats-new"
        FilesPrintCommands.HELP_TUTORIALS -> "tutorials"
        else -> null
    }

    fun read(context: Context, page: String, language: UiLanguage): String {
        val suffix = language.text("en", "zh")
        return runCatching { context.assets.open("help/$page.$suffix.md").bufferedReader().use { it.readText() } }
            .recoverCatching { context.assets.open("help/$page.en.md").bufferedReader().use { it.readText() } }.getOrDefault("")
    }

    /** The "## <version>" section of the release notes for [versionName] (build suffixes like "-debug" ignored), or null. */
    fun notesFor(notes: String, versionName: String): String? {
        val version = versionName.substringBefore('-').trim()
        val sections = notes.split(Regex("(?m)^## ")).drop(1)
        return sections.firstOrNull { it.lineSequence().first().trim().removePrefix("v") == version }
            ?.let { "## " + it.trimEnd() }
    }
}

/** Help > Instruction manual / Getting started / Tutorials / Support / What's new. What's new shows this version's notes; it offers no update. */
@Composable
internal fun HelpDialog(id: String, language: UiLanguage, onDismiss: () -> Unit) {
    val context = LocalContext.current
    fun tr(en: String, zh: String) = language.text(en, zh)
    val page = HelpPages.page(id) ?: return onDismiss()
    val text = remember(page, language) {
        val raw = HelpPages.read(context, page, language)
        if (id == FilesPrintCommands.HELP_WHATS_NEW) HelpPages.notesFor(raw, BuildConfig.VERSION_NAME)
            ?: "## ${BuildConfig.VERSION_NAME.substringBefore('-')}\n" + tr("No notes for this version.", "此版本没有说明。")
        else raw
    }
    val title = when (id) {
        FilesPrintCommands.HELP_MANUAL -> tr("Instruction manual", "使用说明书")
        FilesPrintCommands.HELP_GETTING_STARTED -> tr("Getting started", "入门")
        FilesPrintCommands.HELP_SUPPORT -> tr("Support", "支持")
        FilesPrintCommands.HELP_TUTORIALS -> tr("Tutorials", "教程")
        else -> tr("What's new", "新功能")
    }
    StudioDialog(onDismissRequest = onDismiss, wide = true, title = { Text(title) }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            text.lines().forEach { line ->
                when {
                    line.startsWith("# ") -> Unit
                    line.startsWith("## ") -> Text(line.removePrefix("## "), style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.heightIn(min = 28.dp))
                    line.startsWith("- ") -> Text("•  " + line.removePrefix("- "), style = MaterialTheme.typography.bodyMedium)
                    line.isNotBlank() -> Text(line, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Close", "关闭")) } })
}
