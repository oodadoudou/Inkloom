package app.inkloom.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.padding
import app.inkloom.document.SpecialCurveRulers
import app.inkloom.document.SpecialRulerMode
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk

/** The special rulers CSP's Special ruler sub tool makes; each choice adds one to the active layer. */
@Composable
internal fun SpecialRulerMenuItems(language: UiLanguage, onCreate: (SpecialRulerMode) -> Unit) {
    Text(language.text("Special ruler", "特殊尺"), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MutedInk, fontSize = 11.sp)
    SpecialRulerMode.entries.filter { it != SpecialRulerMode.NONE }.forEach { mode ->
        StudioMenuItem(
            text = { Text(specialRulerLabel(mode, language)) },
            leadingIcon = { Icon(when (mode) { SpecialRulerMode.CONCENTRIC -> InkloomIcons.Circle; in SpecialCurveRulers.CURVE_MODES -> InkloomIcons.CurveRuler; else -> InkloomIcons.Timeline }, null) },
            onClick = { onCreate(mode) },
        )
    }
}

internal fun specialRulerLabel(mode: SpecialRulerMode, language: UiLanguage): String = when (mode) {
    SpecialRulerMode.NONE -> language.text("Off", "关闭")
    SpecialRulerMode.PARALLEL -> language.text("Parallel line", "平行线")
    SpecialRulerMode.RADIAL -> language.text("Radial line", "放射线")
    SpecialRulerMode.CONCENTRIC -> language.text("Concentric circle", "同心圆")
    SpecialRulerMode.ISOMETRIC -> language.text("Isometric guide", "等距辅助线")
    SpecialRulerMode.PARALLEL_CURVE -> language.text("Parallel curve", "平行曲线")
    SpecialRulerMode.MULTIPLE_CURVE -> language.text("Multiple curve", "多重曲线")
    SpecialRulerMode.RADIAL_CURVE -> language.text("Radial curve", "放射曲线")
}
