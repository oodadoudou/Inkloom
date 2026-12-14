package app.inkloom.ui

import app.inkloom.document.AdvancedFillTarget
import app.inkloom.settings.AutoSelectExtras
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.FillExpansionShape
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.text

/**
 * Auto select rows (Close gap as a length, Fill narrow areas, Anti-aliasing, Area scaling with
 * its Scaling mode, Fill up to vector path) and Shrink selection's (Close gap, Tolerance, Target
 * color, Area scaling, Fill up to vector path).
 */
internal fun autoSelectSettings(input: ToolSettingsInput, shape: SelectionShape): List<ToolSetting> {
    if (shape != SelectionShape.MAGIC_WAND && shape != SelectionShape.SHRINK) return emptyList()
    val s = input.settings
    val language = input.language
    val e = CanvasPreferences.decode(s.canvasPreferences).autoSelect
    fun set(next: AutoSelectExtras) = input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).copy(autoSelect = next).encode()) }
    val gap = e.closeGap(s.selectionCloseGapLevel)
    // The magic wand's leak prevention (Close gap) and anti-aliasing are among its sampling rows.
    val rows = if (shape == SelectionShape.MAGIC_WAND) mutableListOf()
        else mutableListOf(pixelSetting(Ids.SELECT_GAP, language.text("Close gap", "闭合间隙"), gap, 0f..64f) { set(e.copy(closeGapPixels = it)) })
    val vectorLabel = language.text("Fill up to vector path", "填充到矢量路径")
    if (shape == SelectionShape.MAGIC_WAND) {
        if (gap > 0f && s.selectionContiguous) rows += switchSetting("select.narrow", language.text("Fill narrow areas", "填充狭窄区域"), e.narrowAreas) { set(e.copy(narrowAreas = it)) }
        rows += pixelSetting("select.areaScaling", language.text("Area scaling", "区域缩放"), e.areaScalingPixels, -64f..64f) { set(e.copy(areaScalingPixels = it)) }
        if (e.areaScalingPixels != 0f) {
            val modes = FillExpansionShape.entries
            rows += choiceSetting("select.scalingMode", language.text("Scaling mode", "缩放模式"), modes.map {
                when (it) {
                    FillExpansionShape.ROUND -> language.text("Round", "圆形")
                    FillExpansionShape.RECTANGLE -> language.text("Rectangle", "矩形")
                    FillExpansionShape.DARKEST -> language.text("To darkest pixel", "到最暗像素")
                }
            }, modes.indexOf(e.scalingMode)) { set(e.copy(scalingMode = modes[it])) }
        }
        rows += switchSetting("select.vectorPath", vectorLabel, e.vectorPath) { set(e.copy(vectorPath = it)) }
    } else {
        val targets = AdvancedFillTarget.offered(closedArea = true)
        rows += choiceSetting("shrink.target", language.text("Target color", "对象颜色"), targets.map { advancedFillTargetLabel(it, language) },
            targets.indexOf(e.shrinkTarget).coerceAtLeast(0)) { set(e.copy(shrinkTarget = targets[it])) }
        if (e.shrinkTarget != AdvancedFillTarget.ALL) rows += percentSetting("shrink.tolerance", language.text("Tolerance", "容差"), e.shrinkTolerance, 0f..1f) {
            set(e.copy(shrinkTolerance = it))
        }
        rows += pixelSetting("shrink.areaScaling", language.text("Area scaling", "区域缩放"), e.shrinkAreaScalingPixels, -64f..64f) { set(e.copy(shrinkAreaScalingPixels = it)) }
        rows += switchSetting("shrink.vectorPath", vectorLabel, e.shrinkVectorPath) { set(e.copy(shrinkVectorPath = it)) }
    }
    return rows
}
