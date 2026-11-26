package app.inkloom.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushSourceEdits
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val SourceTileSize = 64.dp
private val SourceTileGap = 8.dp
private val SourceTileShape = RoundedCornerShape(8.dp)

/** Rendered source thumbnails shared by every picker, drawn two at a time off the main thread. */
internal object SourceThumbnails {
    private const val MAX_BYTES = 12L * 1024 * 1024
    private val cache = ByteBoundedLruCache<SourceThumbnailKey, ImageBitmap>(MAX_BYTES) { it.width.toLong() * it.height * 4 }
    private val renderer = Dispatchers.Default.limitedParallelism(2)

    suspend fun load(source: BrushSourcePreview, pixels: Float): ImageBitmap? = withContext(renderer) {
        val key = SourceThumbnailKey.of(source, pixels)
        cache[key] ?: runCatching { source.render(key.side)?.asImageBitmap() }.getOrNull()?.also { cache.put(key, it) }
    }
}

/**
 * One source as a picture: coverage drawn in the ink colour on a field, selected with the accent
 * outline. With no [source] it shows [icon] instead, for add and import cells.
 */
@Composable
internal fun SourceTile(source: BrushSourcePreview?, description: String, selected: Boolean, onClick: (() -> Unit)?,
    modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, size: Dp = SourceTileSize) {
    val pixels = with(LocalDensity.current) { size.toPx() }
    var failed by remember(source) { mutableStateOf(false) }
    val image by produceState<ImageBitmap?>(null, source, pixels) {
        value = source?.let { SourceThumbnails.load(it, pixels) }
        failed = source != null && value == null
    }
    Box(modifier.size(size).clip(SourceTileShape).background(Field)
        .border(if (selected) 2.dp else 1.dp, if (selected) Accent else OutlineSoft, SourceTileShape)
        .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
        .semantics { contentDescription = description; this.selected = selected },
        contentAlignment = Alignment.Center) {
        val tint = if (enabled) Ink else MutedInk.copy(alpha = .4f)
        when {
            icon != null -> Icon(icon, null, Modifier.size(20.dp), tint = tint)
            failed -> Icon(InkloomIcons.Alert, null, Modifier.size(20.dp), tint = MutedInk)
            else -> image?.let { Image(it, null, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(tint, BlendMode.SrcIn)) }
        }
    }
}

/**
 * The sources one role uses, as tiles in order. Tap a tile to pick it (null [onSelect]: view only); with [onMove] a long press
 * drags a tile of a sequence to a new place. [onAdd] adds a trailing add tile.
 */
@Composable
internal fun BrushSourceStrip(preset: BrushPresetV5, role: BrushSourceRole, language: UiLanguage, selected: Int?,
    onSelect: ((Int) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true,
    onMove: ((Int, Int) -> Unit)? = null, onAdd: (() -> Unit)? = null) {
    val cards = remember(preset, role, language) { brushSourceCards(preset, role, language) }
    val step = with(LocalDensity.current) { (SourceTileSize + SourceTileGap).toPx() }
    val move by rememberUpdatedState(onMove)
    var dragging by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val movable = onMove != null && enabled && cards.size > 1 && cards.none { it.source is BrushSourcePreview.Procedural }
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(SourceTileGap)) {
        cards.forEachIndexed { index, card ->
            val drag = if (!movable) Modifier else Modifier
                .zIndex(if (dragging == index) 1f else 0f)
                .graphicsLayer { translationX = if (dragging == index) offset else 0f }
                .pointerInput(index, cards.size) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { dragging = index; offset = 0f },
                        onDragEnd = { move?.invoke(index, BrushSourceEdits.dropIndex(index, offset, step, cards.size)); dragging = null },
                        onDragCancel = { dragging = null },
                        onDrag = { change, amount -> change.consume(); offset += amount.x })
                }
                .semantics { customActions = moveActions(index, cards.size, language) { from, to -> move?.invoke(from, to) } }
            SourceTile(card.source, card.title, selected == index, onSelect?.let { select -> { select(index) } }, drag, enabled = enabled)
        }
        onAdd?.let { add ->
            SourceTile(null, language.text("Add", "添加") + " · " + role.localizedLabel(language), selected == cards.size, add,
                icon = InkloomIcons.Plus, enabled = enabled)
        }
    }
}

private fun moveActions(index: Int, count: Int, language: UiLanguage, move: (Int, Int) -> Unit) = listOfNotNull(
    if (index > 0) CustomAccessibilityAction(language.text("Move left", "左移")) { move(index, index - 1); true } else null,
    if (index < count - 1) CustomAccessibilityAction(language.text("Move right", "右移")) { move(index, index + 1); true } else null,
)
