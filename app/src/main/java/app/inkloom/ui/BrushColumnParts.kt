package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.BrushAntiAlias
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.BrushToolKinds
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer

/** Test tag of the anti-aliasing row in Tool property. */
internal const val AntiAliasRowTag = "brush-anti-alias"

/** Anti-aliasing as the four buttons: none, weak, medium, strong. */
@Composable
internal fun AntiAliasRow(mode: Int, onMode: (Int) -> Unit, modifier: Modifier = Modifier) {
    val label = tr("Anti-aliasing", "抗锯齿")
    val names = listOf(tr("None", "无"), tr("Weak", "弱"), tr("Medium", "中"), tr("Strong", "强"))
    val icons = listOf(InkloomIcons.AntiAliasNone, InkloomIcons.AntiAliasWeak, InkloomIcons.AntiAliasMedium, InkloomIcons.AntiAliasStrong)
    val current = BrushAntiAlias.normalize(mode)
    Row(modifier.fillMaxWidth().height(PropertyRowHeight).testTag(AntiAliasRowTag), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = MutedInk, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(8.dp))
        val shape = RoundedCornerShape(8.dp)
        Row(Modifier.clip(shape).border(1.dp, OutlineSoft, shape)) {
            icons.forEachIndexed { index, icon ->
                val on = index == current
                val description = "$label ${names[index]}"
                Box(Modifier.size(34.dp, PropertyRowHeight - 2.dp).background(if (on) SageContainer else Color.Transparent)
                    .clickable(role = Role.RadioButton) { if (!on) onMode(index) }
                    .semantics { contentDescription = description; selected = on },
                    contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(18.dp), tint = if (on) Ink else MutedInk)
                }
            }
        }
    }
}

/** The texture mode names. */
internal fun textureModeLabel(mode: Int, language: app.inkloom.settings.UiLanguage): String {
    val zh = language == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE
    return when (mode) {
        app.inkloom.document.TextureComposite.NORMAL -> if (zh) "标准" else "Normal"
        app.inkloom.document.TextureComposite.MULTIPLY -> if (zh) "正片叠底" else "Multiply"
        app.inkloom.document.TextureComposite.SUBTRACT -> if (zh) "减去" else "Subtract"
        app.inkloom.document.TextureComposite.DARKEN -> if (zh) "变暗" else "Darken"
        app.inkloom.document.TextureComposite.OUTLINE -> if (zh) "轮廓" else "Outline"
        app.inkloom.document.TextureComposite.OVERLAY -> if (zh) "叠加" else "Overlay"
        app.inkloom.document.TextureComposite.COLOR_DODGE -> if (zh) "颜色减淡" else "Color dodge"
        app.inkloom.document.TextureComposite.COLOR_BURN -> if (zh) "颜色加深" else "Color burn"
        app.inkloom.document.TextureComposite.HARD_MIX -> if (zh) "实色混合" else "Hard mix"
        else -> if (zh) "高度" else "Height"
    }
}
