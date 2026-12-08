package app.inkloom.ui

import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Chrome
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Workspace
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Memory and storage use for the status line, as shares of what the app may use. */
internal data class CanvasStatus(val memoryUsedMb: Long, val memoryPercent: Int, val diskPercent: Int?) {
    companion object {
        fun read(context: android.content.Context): CanvasStatus {
            val runtime = Runtime.getRuntime()
            val used = runtime.totalMemory() - runtime.freeMemory()
            val disk = runCatching { StatFs(context.filesDir.path) }.getOrNull()?.let { stat ->
                stat.totalBytes.takeIf { it > 0 }?.let { total -> ((total - stat.availableBytes) * 100 / total).toInt() }
            }
            return CanvasStatus(used shr 20, (used * 100 / runtime.maxMemory().coerceAtLeast(1)).toInt(), disk)
        }
    }
}

/**
 * The row under the canvas: one tab per open canvas with its name and zoom, then memory and disk
 * use. A tab whose undo history was cleared when it was left says so on the tab itself.
 */
@Composable
internal fun CanvasTabStrip(
    tabs: OpenCanvasTabs,
    currentId: String,
    titles: Map<String, String>,
    currentZoomPercent: Float?,
    language: UiLanguage,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
) {
    val context = LocalContext.current
    var status by remember { mutableStateOf(CanvasStatus.read(context)) }
    LaunchedEffect(Unit) { while (true) { delay(2_000); status = CanvasStatus.read(context) } }
    Row(Modifier.fillMaxWidth().height(PanelMetrics.BarButton).background(Workspace), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            tabs.tabs.forEach { tab ->
                val current = tab.documentId == currentId
                val zoom = (if (current) currentZoomPercent else null) ?: tab.zoomPercent
                CanvasTabItem(titles[tab.documentId].orEmpty(), zoom, tab.undoCleared, current, language,
                    { if (!current) onSelect(tab.documentId) }) { onClose(tab.documentId) }
            }
        }
        val memory = language.text("Memory ${status.memoryPercent}% (${status.memoryUsedMb} MB)", "内存 ${status.memoryPercent}%（${status.memoryUsedMb} MB）")
        val disk = status.diskPercent?.let { language.text("Disk $it%", "磁盘 $it%") }
        Text(listOfNotNull(memory, disk).joinToString("   "), Modifier.padding(horizontal = 10.dp),
            fontSize = 11.sp, color = MutedInk, maxLines = 1)
    }
}

@Composable
private fun CanvasTabItem(
    title: String,
    zoomPercent: Float?,
    undoCleared: Boolean,
    current: Boolean,
    language: UiLanguage,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    val clearedNotice = language.text("Undo history was cleared when you left this canvas", "离开此画布后撤销历史已清空")
    Row(
        Modifier.fillMaxHeight().background(if (current) Chrome else Color.Transparent).clickable(onClick = onClick)
            .semantics { contentDescription = listOfNotNull(title, zoomPercent?.let { "${it.roundToInt()}%" }, clearedNotice.takeIf { undoCleared }).joinToString(", ") }
            .padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (current) Box(Modifier.width(2.dp).height(14.dp).background(Accent))
        Text(title, Modifier.widthIn(max = 160.dp).padding(start = if (current) 6.dp else 0.dp), fontSize = 12.sp,
            color = if (current) Ink else MutedInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        zoomPercent?.let { Text("${it.roundToInt()}%", Modifier.padding(start = 6.dp), fontSize = 11.sp, color = MutedInk, maxLines = 1) }
        if (undoCleared) Text(language.text("Undo cleared", "撤销已清空"), Modifier.padding(start = 6.dp), fontSize = 11.sp, color = Accent, maxLines = 1)
        Box(Modifier.size(PanelMetrics.BarButton).clickable(onClick = onClose)
            .semantics { contentDescription = language.text("Close canvas", "关闭画布") }, contentAlignment = Alignment.Center) {
            Icon(InkloomIcons.Close, null, Modifier.size(14.dp), tint = MutedInk)
        }
        Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 6.dp).background(OutlineSoft))
    }
}
