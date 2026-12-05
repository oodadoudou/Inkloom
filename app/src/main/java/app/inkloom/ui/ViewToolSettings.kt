package app.inkloom.ui

import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.ViewToolExtras
import app.inkloom.settings.text

private fun viewToolChange(input: ToolSettingsInput, edit: (ViewToolExtras) -> ViewToolExtras) =
    input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).let { it.copy(viewTools = edit(it.viewTools)) }.encode()) }

/** The Zoom tool's Tool property, as CSP's: Zoom in or Zoom out, and how a drag zooms. */
internal fun zoomToolSettings(input: ToolSettingsInput): List<ToolSetting> {
    val v = CanvasPreferences.decode(input.settings.canvasPreferences).viewTools
    val language = input.language
    return listOfNotNull(
        choiceSetting("zoom.direction", language.text("Zoom", "缩放"), listOf(language.text("Zoom in", "放大"), language.text("Zoom out", "缩小")),
            if (v.zoomOut) 1 else 0) { index -> viewToolChange(input) { it.copy(zoomOut = index == 1) } },
        if (v.zoomOut) null else choiceSetting("zoom.drag", language.text("Drag", "拖动"),
            listOf(language.text("Drag left and right", "左右拖动"), language.text("Zoom in on dragged area", "放大拖动范围")),
            if (v.zoomDragArea) 1 else 0) { index -> viewToolChange(input) { it.copy(zoomDragArea = index == 1) } },
    )
}

/** The Rotate tool's Tool property, as CSP's: Snap angle with its step, and Reset with double-click. */
internal fun rotateToolSettings(input: ToolSettingsInput): List<ToolSetting> {
    val v = CanvasPreferences.decode(input.settings.canvasPreferences).viewTools
    val language = input.language
    val steps = ViewToolExtras.ROTATE_STEPS
    return listOfNotNull(
        switchSetting("rotate.snap", language.text("Snap angle", "吸附角度"), v.rotateSnap) { on -> viewToolChange(input) { it.copy(rotateSnap = on) } },
        if (!v.rotateSnap) null else choiceSetting("rotate.step", language.text("Angle", "角度"), steps.map { "$it°" },
            steps.indexOf(v.rotateStep).coerceAtLeast(0)) { index -> viewToolChange(input) { it.copy(rotateStep = steps[index]) } },
        switchSetting("rotate.reset", language.text("Reset with double-click", "双击重置"), v.rotateDoubleTapReset) { on ->
            viewToolChange(input) { it.copy(rotateDoubleTapReset = on) } },
    )
}
