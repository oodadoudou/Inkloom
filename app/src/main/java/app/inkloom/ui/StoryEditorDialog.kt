package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.document.InkDocument
import app.inkloom.document.StoryEdits
import app.inkloom.document.StoryPage
import app.inkloom.document.StoryText
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/**
 * CSP's Story editor: every page's text objects in reading order, edited in place. A line added
 * under a page becomes a text object on that page. Done writes the changes; Cancel drops them.
 */
@Composable
internal fun StoryEditorDialog(document: InkDocument, language: UiLanguage, onDismiss: () -> Unit, onApply: (StoryEdits) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val pages = remember(document.id) { StoryText.pages(document) }
    var edits by remember(document.id) { mutableStateOf(StoryEdits()) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Story editor", "故事编辑器")) }, text = {
        LazyColumn(Modifier.dialogContentWidth(300.dp, 560.dp).heightIn(max = 560.dp).semantics { contentDescription = "Story" },
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pages.forEach { story ->
                item(key = "page-${story.page.id}") {
                    StoryPageHeader(story, language, enabled = StoryText.textLayerId(story.page) != null) {
                        val lines = edits.added[story.index].orEmpty() + ""
                        edits = edits.copy(added = edits.added + (story.index to lines))
                    }
                }
                story.lines.forEach { line ->
                    item(key = "line-${line.id}") {
                        StoryLineField(edits.texts[line.id] ?: line.text) { edits = edits.copy(texts = edits.texts + (line.id to it)) }
                    }
                }
                edits.added[story.index].orEmpty().forEachIndexed { position, value ->
                    item(key = "new-${story.page.id}-$position") {
                        StoryLineField(value) { typed ->
                            val lines = edits.added[story.index].orEmpty().toMutableList().also { it[position] = typed }
                            edits = edits.copy(added = edits.added + (story.index to lines.toList()))
                        }
                    }
                }
            }
        }
    }, confirmButton = { TextButton({ onApply(edits) }) { Text(tr("Done", "完成")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

@Composable
private fun StoryPageHeader(story: StoryPage, language: UiLanguage, enabled: Boolean, onAdd: () -> Unit) {
    val label = language.text("Page ${story.number}", "第 ${story.number} 页")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onAdd, Modifier.size(36.dp), enabled = enabled) {
            Icon(InkloomIcons.Plus, language.text("Add text to page ${story.number}", "在第 ${story.number} 页添加文字"))
        }
    }
}

@Composable
private fun StoryLineField(value: String, onValue: (String) -> Unit) =
    StudioOutlinedTextField(value, onValue, Modifier.fillMaxWidth(), maxLines = 6)
