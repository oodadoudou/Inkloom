package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.PageTemplateCatalog

/** CSP's webtoon Page settings in the New dialog: the strip made as this many pages of this height. */
internal object WebtoonStart {
    var pageSettings by mutableStateOf(false)
    var pages by mutableIntStateOf(1)
    var pageHeight by mutableFloatStateOf(PageTemplateCatalog.WEBTOON_PAGE_HEIGHT)

    val PAGE_RANGE = 1..200
    val HEIGHT_RANGE = 100f..20_000f
}

/** The New dialog's webtoon Page settings: on, then the number of pages and the page height. */
@Composable
internal fun WebtoonStartFields() {
    StudioCheckRow(tr("Page settings", "页面设置"), WebtoonStart.pageSettings, { WebtoonStart.pageSettings = it })
    if (!WebtoonStart.pageSettings) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GridNumberField(tr("Number of pages", "页数"), WebtoonStart.pages.toFloat(), "",
            WebtoonStart.PAGE_RANGE.first.toFloat()..WebtoonStart.PAGE_RANGE.last.toFloat(), whole = true) { WebtoonStart.pages = it.toInt() }
    }
    GridNumberField(tr("Page height", "页面高度"), WebtoonStart.pageHeight, "px", WebtoonStart.HEIGHT_RANGE, whole = true, length = false) { WebtoonStart.pageHeight = it }
}
