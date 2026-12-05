package app.inkloom.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.inkloom.document.StoryFind
import app.inkloom.document.StoryPage
import app.inkloom.document.StoryText
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/**
 * CSP's Story editor: every page's text objects in reading order, edited in place. A line added
 * under a page becomes a text object on that page. Find and Replace works over the whole story;
 * the texts ticked take the Text tool's settings with Apply Tool Settings to text. Done writes the
 * changes; Cancel drops them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoryEditorDialog(document: InkDocument, language: UiLanguage, onDismiss: () -> Unit, onApply: (StoryEdits) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val pages = remember(document.id) { StoryText.pages(document) }
    var edits by remember(document.id) { mutableStateOf(StoryEdits()) }
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var ignoreCase by remember { mutableStateOf(true) }
    var current by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    // The story's texts as they stand, in reading order.
    val order = pages.flatMap { story -> story.lines.map { it.id to (edits.texts[it.id] ?: it.text) } }
    val keys = pages.flatMap { story -> listOf("page-${story.page.id}") + story.lines.map { "line-${it.id}" } +
        edits.added[story.index].orEmpty().indices.map { "new-${story.page.id}-$it" } }
    fun next(after: String?): String? {
        val hits = StoryFind.matches(order, find, ignoreCase)
        if (hits.isEmpty()) return null
        val from = order.indexOfFirst { it.first == after }
        return hits.firstOrNull { id -> order.indexOfFirst { it.first == id } > from } ?: hits.first()
    }
    LaunchedEffect(current) { current?.let { id -> keys.indexOf("line-$id").takeIf { it >= 0 }?.let { list.animateScrollToItem(it) } } }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Story editor", "故事编辑器")) }, text = {
        Column(Modifier.dialogContentWidth(300.dp, 560.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioOutlinedTextField(find, { find = it.take(200); current = null }, Modifier.weight(1f), singleLine = true, label = { Text(tr("Find what", "查找内容")) })
                StudioOutlinedTextField(replace, { replace = it.take(200) }, Modifier.weight(1f), singleLine = true, label = { Text(tr("Replace with", "替换为")) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioCheckRow(tr("Ignore case", "忽略大小写"), ignoreCase, { ignoreCase = it })
                StudioButton(tr("Find", "查找"), { current = next(current) }, enabled = find.isNotEmpty())
                StudioButton(tr("Replace", "替换"), {
                    val id = current?.takeIf { id -> order.firstOrNull { it.first == id }?.second?.contains(find, ignoreCase) == true } ?: next(current)
                    if (id != null) {
                        val text = order.first { it.first == id }.second
                        edits = edits.copy(texts = edits.texts + (id to StoryFind.replaceFirst(text, find, replace, ignoreCase)))
                        current = id
                    }
                }, enabled = find.isNotEmpty())
                StudioButton(tr("Replace all", "全部替换"), {
                    edits = edits.copy(texts = edits.texts + StoryFind.replaceAll(order.toMap(), find, replace, ignoreCase)); current = null
                }, enabled = find.isNotEmpty())
                StudioButton(tr("Apply Tool Settings to text", "将工具设置应用到文字"), { onApply(edits) }, enabled = edits.styled.isNotEmpty())
            }
            LazyColumn(Modifier.heightIn(max = 480.dp).semantics { contentDescription = "Story" }, state = list,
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
                            val ticked = line.id in edits.styled
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StudioCheckbox(ticked, { on -> edits = edits.copy(styled = if (on) edits.styled + line.id else edits.styled - line.id) })
                                StoryLineField(edits.texts[line.id] ?: line.text, line.id == current) { edits = edits.copy(texts = edits.texts + (line.id to it)) }
                            }
                        }
                    }
                    edits.added[story.index].orEmpty().forEachIndexed { position, value ->
                        item(key = "new-${story.page.id}-$position") {
                            StoryLineField(value, false) { typed ->
                                val lines = edits.added[story.index].orEmpty().toMutableList().also { it[position] = typed }
                                edits = edits.copy(added = edits.added + (story.index to lines.toList()))
                            }
                        }
                    }
                }
            }
        }
    }, confirmButton = { TextButton({ onApply(edits.copy(styled = emptySet())) }) { Text(tr("Done", "完成")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

@Composable
private fun StoryPageHeader(story: StoryPage, language: UiLanguage, enabled: Boolean, onAdd: () -> Unit) {
    val label = when (story.page.cover) {
        app.inkloom.document.CoverPage.FRONT, app.inkloom.document.CoverPage.SPREAD -> language.text("Cover", "封面")
        app.inkloom.document.CoverPage.INSIDE_FRONT -> language.text("Inside cover", "封面内页")
        app.inkloom.document.CoverPage.INSIDE_BACK -> language.text("Inside back cover", "封底内页")
        app.inkloom.document.CoverPage.BACK -> language.text("Back cover", "封底")
        null -> language.text("Page ${story.number}", "第 ${story.number} 页")
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onAdd, Modifier.size(36.dp), enabled = enabled) {
            Icon(InkloomIcons.Plus, language.text("Add text: $label", "添加文字：$label"))
        }
    }
}

@Composable
private fun StoryLineField(value: String, found: Boolean, onValue: (String) -> Unit) {
    val marked = if (found) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp)) else Modifier
    StudioOutlinedTextField(value, onValue, Modifier.fillMaxWidth().then(marked), maxLines = 6)
}
