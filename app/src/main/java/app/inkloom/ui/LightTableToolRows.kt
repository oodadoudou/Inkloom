package app.inkloom.ui

import androidx.compose.runtime.Composable
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.LightTableDrag
import app.inkloom.settings.LightTableToolOptions

/** CSP's Light table tool settings, under the light table while the tool is on: Drag, Click and Touch. */
@Composable
internal fun LightTableToolRows(tr: (String, String) -> String) {
    val bridge = LocalEditorBridge.current ?: return
    val o = LocalCanvasPreferences.current.animation.lightTableTool
    fun set(next: LightTableToolOptions) = bridge.changeSettings { s ->
        s.copy(canvasPreferences = CanvasPreferences.decode(s.canvasPreferences).let { it.copy(animation = it.animation.copy(lightTableTool = next)) }.encode())
    }
    StudioSegmented(listOf(tr("Move", "移动"), tr("Rotate", "旋转")), o.drag.ordinal, { set(o.copy(drag = LightTableDrag.entries[it])) }, label = tr("Drag", "拖动"))
    StudioSegmented(listOf(tr("None", "无"), tr("Move center", "移动中心")), if (o.tapMovesCenter) 1 else 0, { set(o.copy(tapMovesCenter = it == 1)) },
        label = tr("Click", "单击"))
    StudioCheckRow(tr("Move with two fingers", "双指移动"), o.twoFingerMove, { set(o.copy(twoFingerMove = it)) })
    StudioCheckRow(tr("Scale up/down with two fingers", "双指放大/缩小"), o.twoFingerScale, { set(o.copy(twoFingerScale = it)) })
    StudioCheckRow(tr("Rotate with two fingers", "双指旋转"), o.twoFingerRotate, { set(o.copy(twoFingerRotate = it)) })
}
