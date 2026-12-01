package app.inkloom.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.ComicPageLayout
import app.inkloom.document.CoverPage
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkDocument
import app.inkloom.document.PageCropTransform
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/**
 * CSP's Page Manager: every page as a thumbnail in a grid whose size the − / + buttons and slider
 * set; covers are named, body pages numbered. A tap makes a page current; a double tap opens it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PageManagerDialog(document: InkDocument, selectedPageId: String, assets: DocumentAssetService, language: UiLanguage,
    onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var size by rememberSaveable { mutableFloatStateOf(DEFAULT_DP) }
    StudioDialog(onDismissRequest = onDismiss, wide = true, title = { Text(tr("Page manager", "页面管理")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ size = (size - STEP_DP).coerceAtLeast(MIN_DP) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Minus, tr("Smaller", "缩小")) }
                Slider(size, { size = it }, Modifier.weight(1f), valueRange = MIN_DP..MAX_DP)
                IconButton({ size = (size + STEP_DP).coerceAtMost(MAX_DP) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Plus, tr("Larger", "放大")) }
            }
            LazyVerticalGrid(GridCells.Adaptive(size.dp), Modifier.fillMaxWidth().heightIn(max = 520.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(document.pages, key = { _, page -> page.id }) { index, page ->
                    val label = when (page.cover) {
                        CoverPage.FRONT, CoverPage.SPREAD -> tr("Cover", "封面")
                        CoverPage.INSIDE_FRONT -> tr("Inside cover", "封面内页")
                        CoverPage.INSIDE_BACK -> tr("Inside back cover", "封底内页")
                        CoverPage.BACK -> tr("Back cover", "封底")
                        null -> document.comic?.let { setup -> ComicPageLayout.bodySlot(document, index)?.let { ComicPageLayout.numberText(setup, it, page.customNumber) } }
                            ?: (index + 1).toString()
                    }
                    val selected = page.id == selectedPageId
                    val shape = RoundedCornerShape(6.dp)
                    Column(Modifier.combinedClickable(onClick = { onSelect(page.id) }, onDoubleClick = { onSelect(page.id); onDismiss() }),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        val aspect = (PageCropTransform.visibleWidth(page) / PageCropTransform.visibleHeight(page).coerceAtLeast(1f)).coerceIn(.2f, 5f)
                        PageInkPreview(page, assets, Modifier.fillMaxWidth().aspectRatio(aspect)
                            .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, shape))
                        Text(label, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Done", "完成")) } })
}

/** CSP's Add page (Advanced): how many pages to add after the current one. */
@Composable
internal fun AddPagesDialog(language: UiLanguage, onDismiss: () -> Unit, onAdd: (Int) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var count by rememberSaveable { mutableFloatStateOf(1f) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Add page (Advanced)", "添加页面（详细）")) }, text = {
        GridNumberField(tr("Number of pages", "页数"), count, "", 1f..MAX_ADDED.toFloat(), whole = true) { count = it }
    }, confirmButton = { TextButton({ onAdd(count.toInt()); onDismiss() }) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

private const val MIN_DP = 64f
private const val MAX_DP = 240f
private const val STEP_DP = 24f
private const val DEFAULT_DP = 112f
private const val MAX_ADDED = 200
