package app.inkloom.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.engine.v5.fill.ContourShade
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.ContourPaintSettings
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** Contour line paint's Tool property, as CSP's: the fill rows, the contour switches and the blend graph. */
internal fun contourPaintSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val contour = CanvasPreferences.decode(s.canvasPreferences).contour
    fun set(next: ContourPaintSettings) = input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).copy(contour = next).encode()) }
    val refer = ReferenceTarget.entries
    return listOf(
        blendSetting("gradient.blend", s.gradientBlendMode, language) { input.change { copy(gradientBlendMode = it) } },
        ToolSetting("contour.graph", language.text("Blend", "混合")) { modifier ->
            PressureCurveEditor(
                points = contour.graph,
                onPoints = { set(contour.copy(graph = it)) },
                description = language.text("Blend graph", "混合曲线"),
                modifier = modifier.widthIn(max = 220.dp).fillMaxWidth().aspectRatio(1f),
            )
        },
        switchSetting("contour.black", language.text("Treat black as contour", "黑色视为等高线"), contour.blackAsContour) { set(contour.copy(blackAsContour = it)) },
        switchSetting("contour.transparent", language.text("Treat transparent as contour", "透明视为等高线"), contour.transparentAsContour) {
            set(contour.copy(transparentAsContour = it))
        },
        pixelSetting("contour.closeGap", language.text("Close gap", "闭合间隙"), contour.closeGapPixels, 0f..64f) { set(contour.copy(closeGapPixels = it)) },
        percentSetting("contour.tolerance", language.text("Tolerance", "容差"), contour.tolerance, 0f..1f) { set(contour.copy(tolerance = it)) },
        pixelSetting("contour.areaScaling", language.text("Area scaling", "区域缩放"), contour.areaScalingPixels, -64f..64f) { set(contour.copy(areaScalingPixels = it)) },
        switchSetting("contour.antiAlias", language.text("Anti-aliasing", "抗锯齿"), contour.antiAlias) { set(contour.copy(antiAlias = it)) },
        choiceSetting("contour.reference", language.text("Refer to", "参照"), refer.map { referenceTargetLabel(it, language) },
            refer.indexOf(contour.refer)) { set(contour.copy(refer = refer[it])) },
    )
}

internal fun contourShadeLabel(shade: ContourShade, language: UiLanguage): String = when (shade) {
    ContourShade.CONTOUR -> language.text("Contour line paint", "等高线填充")
    ContourShade.LIGHTEST -> language.text("Lightest shade", "最浅色调")
    ContourShade.DARKEST -> language.text("Darkest shade", "最深色调")
}
