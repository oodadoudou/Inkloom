package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.model.ImportedBrush
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft

/** CSP's sub tool icons as Inkloom offers them, by key. */
internal object SubToolIcons {
    val all: List<Pair<String, () -> ImageVector>> = listOf(
        "pen" to { InkloomIcons.Pen }, "nib" to { InkloomIcons.Nib }, "pencil" to { InkloomIcons.Pencil },
        "brush" to { InkloomIcons.Brush }, "airbrush" to { InkloomIcons.Airbrush }, "marker" to { InkloomIcons.Marker },
        "eraser" to { InkloomIcons.Eraser }, "smudge" to { InkloomIcons.Smudge }, "fill" to { InkloomIcons.Fill }, "star" to { InkloomIcons.Star },
    )

    /** Calm icon backgrounds. */
    val colors: List<Long> = listOf(0xFFE7E4DE, 0xFFD9E4F0, 0xFFDCEBDD, 0xFFF0E1D6, 0xFFEADCEC, 0xFFDDE9E8, 0xFFF1DADA, 0xFFE3E0F1)

    fun icon(key: String?): ImageVector? = all.firstOrNull { it.first == key }?.second?.invoke()
}

/** A sub tool's icon and its background colour; null fields show none. */
internal data class SubToolLook(val icon: String? = null, val colorArgb: Long? = null)

/**
 * CSP's sub tool icons and colours, by brush id, kept in their own preferences file (the brush
 * record itself is at the JVM's limit of constructor parameters).
 */
internal object SubToolLooks {
    private const val FILE = "inkloom_sub_tool_looks"
    private val state = mutableStateOf<Map<String, SubToolLook>>(emptyMap())
    private var loaded = false

    fun look(context: android.content.Context, brushId: String): SubToolLook {
        load(context)
        return state.value[brushId] ?: SubToolLook()
    }

    fun set(context: android.content.Context, brushId: String, look: SubToolLook) {
        load(context)
        state.value = if (look == SubToolLook()) state.value - brushId else state.value + (brushId to look)
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit().putString("looks", encode(state.value)).apply()
    }

    private fun load(context: android.content.Context) {
        if (loaded) return
        loaded = true
        state.value = decode(context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getString("looks", null))
    }

    /** One look per line: brush id, icon key and colour, separated by tabs. */
    fun encode(looks: Map<String, SubToolLook>): String = looks.entries.joinToString("\n") { (id, look) ->
        "${id.replace('\t', ' ')}\t${look.icon.orEmpty()}\t${look.colorArgb?.toString().orEmpty()}" }

    fun decode(text: String?): Map<String, SubToolLook> = text.orEmpty().lineSequence().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size != 3 || parts[0].isBlank()) null
        else parts[0] to SubToolLook(parts[1].takeIf { it.isNotBlank() && SubToolIcons.icon(it) != null }, parts[2].toLongOrNull())
    }.toMap()
}

/** A sub tool's icon on its colour, or nothing when it has none. */
@Composable
internal fun SubToolIconBadge(brush: ImportedBrush, modifier: Modifier = Modifier) {
    val look = SubToolLooks.look(androidx.compose.ui.platform.LocalContext.current, brush.id)
    val icon = SubToolIcons.icon(look.icon) ?: return
    Box(modifier.size(20.dp).background(look.colorArgb?.let { Color(it) } ?: Color.Transparent, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(14.dp), tint = Ink) }
}

/** The sub tool waiting for its icon and colour to be set. */
internal object SubToolSettingsState {
    private val state = mutableStateOf<ImportedBrush?>(null)
    var brush: ImportedBrush?
        get() = state.value
        set(value) { state.value = value }
}

/** CSP's Sub tool settings: the sub tool's icon and its colour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SubToolSettingsDialog(brush: ImportedBrush, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val initial = remember { SubToolLooks.look(context, brush.id) }
    var icon by remember { mutableStateOf(initial.icon) }
    var color by remember { mutableStateOf(initial.colorArgb) }
    val shape = RoundedCornerShape(8.dp)
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Sub tool settings", "辅助工具设置")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            Text(tr("Icon", "图标"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val noneLabel = tr("No icon", "无图标")
                Box(Modifier.size(36.dp).border(if (icon == null) 2.dp else 1.dp, if (icon == null) Ink else OutlineSoft, shape)
                    .clickable { icon = null }.semantics { contentDescription = noneLabel })
                SubToolIcons.all.forEach { (key, vector) ->
                    Box(Modifier.size(36.dp).background(color?.let { Color(it) } ?: Color.Transparent, shape)
                        .border(if (icon == key) 2.dp else 1.dp, if (icon == key) Ink else OutlineSoft, shape)
                        .clickable { icon = key }.semantics { contentDescription = key }, contentAlignment = Alignment.Center) {
                        Icon(vector(), null, Modifier.size(20.dp), tint = Ink)
                    }
                }
            }
            Text(tr("Color", "颜色"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf<Long?>(null) + SubToolIcons.colors).forEach { option ->
                    val chosen = option == color
                    Box(Modifier.size(28.dp).background(option?.let { Color(it) } ?: Color.Transparent, RoundedCornerShape(6.dp))
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) Ink else OutlineSoft, RoundedCornerShape(6.dp))
                        .clickable { color = option })
                }
            }
        }
    }, confirmButton = { TextButton({ SubToolLooks.set(context, brush.id, SubToolLook(icon, color)); onDismiss() }) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}
