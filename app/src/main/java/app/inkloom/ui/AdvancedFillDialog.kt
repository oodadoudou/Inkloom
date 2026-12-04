package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.document.AdvancedFillMask
import app.inkloom.document.AdvancedFillTarget
import app.inkloom.settings.AppSettings
import app.inkloom.settings.FillExpansionShape
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

internal enum class AdvancedFillColor { MAIN, SUB, TRANSPARENT, SPECIFIED }

/** CSP's Edit > Advanced fill settings, kept while the app runs. */
internal object AdvancedFillState {
    var color by mutableStateOf(AdvancedFillColor.MAIN)
    var specified by mutableIntStateOf(0xFF000000.toInt())
    var opacity by mutableFloatStateOf(1f)
    var blend by mutableStateOf(BrushBlendMode.NORMAL)
    var antiAlias by mutableStateOf(true)
    var target by mutableStateOf(AdvancedFillTarget.ALL)
    var tolerance by mutableFloatStateOf(0f)
    var scaling by mutableFloatStateOf(0f)
    var scalingMode by mutableStateOf(FillExpansionShape.ROUND)
    var closedArea by mutableStateOf(true)
    var closeGap by mutableFloatStateOf(0f)
    var referMultiple by mutableStateOf(false)
    var imageBorder by mutableStateOf(true)
    var vectorPath by mutableStateOf(false)

    /** The fill as the canvas takes it, in [main] / [sub] drawing colours. */
    fun request(main: Int, sub: Int) = AdvancedFillRequest(
        colorArgb = when (color) {
            AdvancedFillColor.MAIN -> main
            AdvancedFillColor.SUB -> sub
            AdvancedFillColor.TRANSPARENT -> null
            AdvancedFillColor.SPECIFIED -> specified
        },
        opacity = opacity, blendMode = blend, referMultiple = referMultiple, vectorPath = vectorPath, imageBorder = imageBorder,
        closeGapPixels = closeGap, areaScalingPixels = scaling,
        mask = AdvancedFillMask.Options(target = target, tolerance = tolerance, closedArea = closedArea,
            scalingMode = scalingMode, antiAlias = antiAlias))
}

/** What Edit > Advanced fill asks of the canvas; gap and scaling are in page pixels. */
internal data class AdvancedFillRequest(val colorArgb: Int?, val opacity: Float, val blendMode: BrushBlendMode, val referMultiple: Boolean,
                                        val vectorPath: Boolean, val imageBorder: Boolean, val closeGapPixels: Float, val areaScalingPixels: Float,
                                        val mask: AdvancedFillMask.Options)

/** Target color names, as CSP's dialog lists them. */
internal fun advancedFillTargetLabel(target: AdvancedFillTarget, language: UiLanguage): String = when (target) {
    AdvancedFillTarget.ALL -> language.text("Target all colors", "所有颜色")
    AdvancedFillTarget.TRANSPARENT -> language.text("Only transparent", "仅透明")
    AdvancedFillTarget.OTHER_THAN_TRANSPARENT -> language.text("Other than transparent", "透明以外")
    AdvancedFillTarget.SURROUNDED_BY_TRANSPARENT -> language.text("Area surrounded by transparent", "被透明包围的区域")
    AdvancedFillTarget.BLACK -> language.text("Only black", "仅黑色")
    AdvancedFillTarget.OTHER_THAN_BLACK -> language.text("Other than black", "黑色以外")
    AdvancedFillTarget.SURROUNDED_BY_BLACK -> language.text("Area surrounded by black", "被黑色包围的区域")
    AdvancedFillTarget.WHITE_AND_TRANSPARENT -> language.text("Only white and transparent", "仅白色和透明")
    AdvancedFillTarget.OTHER_THAN_WHITE_AND_TRANSPARENT -> language.text("Other than white and transparent", "白色和透明以外")
    AdvancedFillTarget.SURROUNDED_BY_WHITE_AND_TRANSPARENT -> language.text("Area surrounded by white and transparent", "被白色和透明包围的区域")
}

/**
 * CSP's Edit > Advanced fill: Drawing color, Opacity, Blending mode, Anti-aliasing, Target color,
 * Tolerance, Area scaling and Scaling mode, Fill closed area with Close gap, Refer multiple and Exclude,
 * Refer to image border and Fill up to vector path.
 */
@Composable
internal fun AdvancedFillDialog(settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, onApply: () -> Boolean, onDismiss: () -> Unit) {
    val language = LocalUiLanguage.current
    fun t(en: String, zh: String) = language.text(en, zh)
    val s = AdvancedFillState
    val colors = AdvancedFillColor.entries
    val targets = AdvancedFillTarget.offered(s.closedArea)
    if (s.target !in targets) s.target = AdvancedFillTarget.ALL
    val shapes = FillExpansionShape.entries
    val rows = buildList {
        add(choiceSetting("afill.color", t("Drawing color", "描绘色"), listOf(t("Main color", "主色"), t("Sub color", "辅助色"),
            t("Transparent", "透明色"), t("Specified color", "指定颜色")), colors.indexOf(s.color)) { s.color = colors[it] })
        if (s.color == AdvancedFillColor.SPECIFIED) add(colorSetting("afill.specified", t("Color", "颜色"), s.specified, language) { s.specified = it })
        add(percentSetting("afill.opacity", t("Opacity", "不透明度"), s.opacity, 0f..1f) { s.opacity = it })
        add(blendSetting("afill.blend", s.blend, language) { s.blend = it })
        add(switchSetting("afill.aa", t("Anti-aliasing", "抗锯齿"), s.antiAlias) { s.antiAlias = it })
        add(choiceSetting("afill.target", t("Target color", "对象颜色"), targets.map { advancedFillTargetLabel(it, language) },
            targets.indexOf(s.target)) { s.target = targets[it] })
        add(percentSetting("afill.tolerance", t("Tolerance", "容差"), s.tolerance, 0f..1f) { s.tolerance = it })
        add(pixelSetting("afill.scaling", t("Area scaling", "区域缩放"), s.scaling, -64f..64f) { s.scaling = it })
        if (s.scaling != 0f) add(choiceSetting("afill.mode", t("Scaling mode", "缩放模式"),
            shapes.map { when (it) {
                FillExpansionShape.ROUND -> t("Round", "圆形")
                FillExpansionShape.RECTANGLE -> t("Rectangle", "矩形")
                FillExpansionShape.DARKEST -> t("To darkest pixel", "到最暗像素")
            } },
            shapes.indexOf(s.scalingMode)) { s.scalingMode = shapes[it] })
        add(switchSetting("afill.closed", t("Fill closed area", "填充封闭区域"), s.closedArea) { s.closedArea = it })
        if (s.closedArea) add(pixelSetting("afill.gap", t("Close gap", "闭合间隙"), s.closeGap, 0f..64f) { s.closeGap = it })
        add(switchSetting("afill.multiple", t("Refer multiple", "参照多个图层"), s.referMultiple) { s.referMultiple = it })
        if (s.referMultiple) {
            add(switchSetting("afill.exDraft", t("Exclude draft layers", "排除草稿图层"), settings.excludeDraftLayersFromReference) {
                onSettingsChange(settings.copy(excludeDraftLayersFromReference = it)) })
            add(switchSetting("afill.exLocked", t("Exclude locked layers", "排除锁定图层"), settings.excludeLockedLayersFromReference) {
                onSettingsChange(settings.copy(excludeLockedLayersFromReference = it)) })
            add(switchSetting("afill.exEditing", t("Exclude editing layer", "排除编辑中的图层"), settings.excludeActiveLayerFromReference) {
                onSettingsChange(settings.copy(excludeActiveLayerFromReference = it)) })
            add(switchSetting("afill.exText", t("Exclude text", "排除文字"), settings.excludeTextFromReference) {
                onSettingsChange(settings.copy(excludeTextFromReference = it)) })
        }
        if (s.closedArea) add(switchSetting("afill.border", t("Refer to image border", "参照图像边界"), s.imageBorder) { s.imageBorder = it })
        add(switchSetting("afill.vector", t("Fill up to vector path", "填充到矢量路径"), s.vectorPath) { s.vectorPath = it })
    }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(t("Advanced fill", "高级填充")) }, text = {
        Column(Modifier.dialogContentWidth(340.dp).heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            rows.forEach { it.row(Modifier.fillMaxWidth()) }
        }
    }, confirmButton = { TextButton(onClick = { if (onApply()) onDismiss() }) { Text(t("OK", "确定")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel", "取消")) } })
}
