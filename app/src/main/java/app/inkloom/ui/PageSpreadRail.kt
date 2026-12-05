package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkDocument
import app.inkloom.document.InkPage
import app.inkloom.document.PageCropTransform
import app.inkloom.document.PageSpreads
import app.inkloom.document.SpreadOpening
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer

/** What the page rail asks of a notebook's spreads. */
internal sealed interface SpreadRequest {
    data class Combine(val firstId: String, val secondId: String) : SpreadRequest
    data class Split(val pageId: String) : SpreadRequest
}

/** CSP's Page Manager spread view: facing pages side by side by binding; a spread spans both sides. */
@Composable
internal fun PageSpreadList(document: InkDocument, selectedPageId: String, assets: DocumentAssetService,
                            onSelect: (String) -> Unit, onSpread: (SpreadRequest) -> Unit, modifier: Modifier = Modifier) {
    val openings = remember(document.pages, document.comic) { PageSpreads.openings(document) }
    val state = rememberLazyListState()
    LaunchedEffect(document.id, selectedPageId, openings) {
        val index = document.pages.indexOfFirst { it.id == selectedPageId }
        val row = openings.indexOfFirst { it.left == index || it.right == index }
        if (row >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == row }) state.scrollToItem(row)
    }
    val description = tr("Spreads", "跨页")
    LazyColumn(modifier.semantics { contentDescription = description }, state = state, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(openings, key = { i, opening -> "$i:${opening.left?.let { document.pages[it].id }}:${opening.right?.let { document.pages[it].id }}" }) { _, opening ->
            SpreadRow(document, opening, selectedPageId, assets, onSelect, onSpread)
        }
    }
}

@Composable
private fun SpreadRow(document: InkDocument, opening: SpreadOpening, selectedPageId: String, assets: DocumentAssetService,
                      onSelect: (String) -> Unit, onSpread: (SpreadRequest) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val left = opening.left?.let(document.pages::getOrNull)
    val right = opening.right?.let(document.pages::getOrNull)
    // Two single pages side by side can become one spread.
    val combinable = !opening.spread && left != null && right != null &&
        PageSpreads.combineProblem(document, left.id, right.id) == null
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (opening.spread && left != null) SpreadThumbnail(document, left, 2f, selectedPageId, assets, onSelect) { menu = true }
            else {
                SpreadSide(document, left, selectedPageId, assets, onSelect) { menu = true }
                SpreadSide(document, right, selectedPageId, assets, onSelect) { menu = true }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            if (opening.spread) SpreadLabel(document, opening.left, selectedPageId, 2f)
            else { SpreadLabel(document, opening.left, selectedPageId, 1f); SpreadLabel(document, opening.right, selectedPageId, 1f) }
        }
        DropdownMenu(menu, { menu = false }) {
            if (opening.spread && left != null) StudioMenuItem(text = { Text(tr("Split spread", "拆分跨页")) },
                onClick = { menu = false; onSpread(SpreadRequest.Split(left.id)) })
            else StudioMenuItem(text = { Text(tr("Combine into spread", "合并为跨页")) }, enabled = combinable,
                onClick = { menu = false; if (left != null && right != null) onSpread(SpreadRequest.Combine(left.id, right.id)) })
        }
    }
}

@Composable
private fun RowScope.SpreadSide(document: InkDocument, page: InkPage?, selectedPageId: String, assets: DocumentAssetService,
                                onSelect: (String) -> Unit, onMenu: () -> Unit) {
    if (page == null) Spacer(Modifier.weight(1f))
    else SpreadThumbnail(document, page, 1f, selectedPageId, assets, onSelect, onMenu)
}

@Composable
private fun RowScope.SpreadThumbnail(document: InkDocument, page: InkPage, weight: Float, selectedPageId: String,
                                     assets: DocumentAssetService, onSelect: (String) -> Unit, onMenu: () -> Unit) {
    val index = document.pages.indexOf(page)
    val label = pageNumberLabel(document, index, LocalUiLanguage.current::text)
    val description = if (page.spread) tr("Spread $label", "跨页 $label") else tr("Page $label", "第 $label 页")
    val current = page.id == selectedPageId
    val shape = RoundedCornerShape(5.dp)
    Box(Modifier.weight(weight)
        .aspectRatio((PageCropTransform.visibleWidth(page) / PageCropTransform.visibleHeight(page).coerceAtLeast(1f)).coerceIn(.3f, 3f))
        .background(if (current) SageContainer else Paper, shape)
        .border(if (current) 2.dp else 1.dp, if (current) Ink else OutlineSoft, shape)
        .padding(2.dp)
        .pointerInput(page.id) { detectTapGestures(onTap = { onSelect(page.id) }, onLongPress = { onMenu() }) }
        .semantics {
            contentDescription = description
            selected = current
            onClick { onSelect(page.id); true }
            onLongClick { onMenu(); true }
        }) {
        PageInkPreview(page, assets, Modifier.matchParentSize().clip(RoundedCornerShape(2.dp)))
    }
}

@Composable
private fun RowScope.SpreadLabel(document: InkDocument, index: Int?, selectedPageId: String, weight: Float) {
    val page = index?.let(document.pages::getOrNull)
    Text(page?.let { pageNumberLabel(document, index!!, LocalUiLanguage.current::text) }.orEmpty(), Modifier.weight(weight).padding(top = 2.dp),
        color = if (page?.id == selectedPageId) Ink else MutedInk, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 1)
}

/** What went wrong with a spread edit, for a toast. */
internal fun spreadErrorMessage(error: Throwable, language: app.inkloom.settings.UiLanguage): String {
    fun tr(en: String, zh: String) = language.text(en, zh)
    return when ((error as? app.inkloom.document.SpreadException)?.problem) {
        app.inkloom.document.SpreadProblem.NOT_ADJACENT -> tr("Choose two neighbouring pages", "请选择相邻的两页")
        app.inkloom.document.SpreadProblem.ALREADY_SPREAD -> tr("One of the pages is already a spread", "其中一页已是跨页")
        app.inkloom.document.SpreadProblem.NOT_SPREAD -> tr("This page is not a spread", "此页不是跨页")
        app.inkloom.document.SpreadProblem.CROPPED -> tr("Remove the page crop first", "请先取消页面裁剪")
        app.inkloom.document.SpreadProblem.BACKGROUND -> tr("Pages with PDF or image backgrounds cannot be combined", "PDF 或图片背景的页面无法合并")
        app.inkloom.document.SpreadProblem.SIZE -> tr("The pages differ in height or resolution", "两页的高度或分辨率不同")
        app.inkloom.document.SpreadProblem.NOT_FACING -> tr("Choose two facing pages", "请选择相对的两页")
        app.inkloom.document.SpreadProblem.COVER -> tr("Cover pages cannot be combined or split", "封面页无法合并或拆分")
        null -> if (error is app.inkloom.document.SpreadException) tr("The spread is too large for the canvas", "跨页超出画布尺寸上限")
            else tr("The notebook changed; try again", "笔记已更改，请重试")
    }
}
