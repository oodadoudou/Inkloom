package app.inkloom.ui

import app.inkloom.settings.FillExpansionShape
import app.inkloom.settings.FillTargetMode
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.RegionSampling
import app.inkloom.settings.text

/** The fill tool's settings, in palette order (Fill Tool property). */
internal fun fillSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val targets = FillTargetMode.entries
    val bucket = s.fillSubTool == app.inkloom.document.FillSubTool.BUCKET
    val sampling = RegionSampling.of(bucket && s.fillEnclosedTransparent, s.fillConnectedOnly)
    val result = mutableListOf<ToolSetting>()
    // The bucket's sampling as the reference app's; the other fill sub tools keep their own rows.
    if (bucket) result += regionSamplingSettings(RegionSamplingState(sampling, s.fillTransparencyTolerance, s.fillSensitivity, s.fillCloseGapPixels,
        s.referenceTarget, s.fillAntiAlias), RegionSamplingIds(Ids.FILL_TOLERANCE, Ids.FILL_CLOSE_GAP, "fill"), language,
        onSampling = { mode -> input.change { copy(fillEnclosedTransparent = mode == RegionSampling.ENCLOSED_TRANSPARENT,
            fillConnectedOnly = mode != RegionSampling.ALL_COLORS) } },
        onTransparencyTolerance = { input.change { copy(fillTransparencyTolerance = it) } },
        onColorTolerance = { input.change { copy(fillSensitivity = it) } },
        onLeakPrevention = { input.change { copy(fillCloseGapPixels = it) } },
        onReference = { input.change { copy(referenceTarget = it) } },
        onAntiAlias = { input.change { copy(fillAntiAlias = it) } })
    else result += listOf(
        switchSetting("fill.connected", language.text("Connected pixels only", "仅相连像素"), s.fillConnectedOnly) { input.change { copy(fillConnectedOnly = it) } },
        pixelSetting(Ids.FILL_CLOSE_GAP, language.text("Close gap", "闭合间隙"), s.fillCloseGapPixels, 0f..64f) { input.change { copy(fillCloseGapPixels = it) } },
    )
    if (s.fillCloseGapPixels > 0f && sampling != RegionSampling.ALL_COLORS) result += switchSetting("fill.narrow", language.text("Fill narrow areas", "填充狭窄区域"),
        s.fillNarrowAreas) { input.change { copy(fillNarrowAreas = it) } }
    if (!bucket) result += percentSetting(Ids.FILL_TOLERANCE, language.text("Tolerance", "容差"), s.fillSensitivity, 0f..1f) { input.change { copy(fillSensitivity = it) } }
    result += pixelSetting(Ids.FILL_AREA_SCALING, language.text("Area scaling", "区域缩放"), s.fillAreaScalingPixels, -64f..64f) { input.change { copy(fillAreaScalingPixels = it) } }
    // The enclosed area always fills over transparency: Fill target belongs to the colour difference.
    if (sampling != RegionSampling.ENCLOSED_TRANSPARENT) {
        result += choiceSetting("fill.target", language.text("Fill target", "填充目标"), targets.map { fillTargetLabel(it, language) }, targets.indexOf(s.fillTargetMode)) {
            input.change { copy(fillTargetMode = targets[it]) }
        }
        if (s.fillTargetMode == FillTargetMode.SPECIFIED_COLOR) result += colorSetting("fill.targetColor", language.text("Target color", "目标颜色"),
            s.fillTargetColor, language) { input.change { copy(fillTargetColor = it) } }
    }
    if (!bucket) result += switchSetting("fill.antiAlias", language.text("Anti-aliasing", "抗锯齿"), s.fillAntiAlias) { input.change { copy(fillAntiAlias = it) } }
    result += blendSetting("fill.blend", s.fillBlendMode, language) { input.change { copy(fillBlendMode = it) } }
    if (s.fillAreaScalingPixels != 0f) {
        val shapes = FillExpansionShape.entries
        result += choiceSetting("fill.corners", language.text("Scaling mode", "缩放模式"),
            shapes.map {
                when (it) {
                    FillExpansionShape.ROUND -> language.text("Round", "圆形")
                    FillExpansionShape.RECTANGLE -> language.text("Rectangle", "矩形")
                    FillExpansionShape.DARKEST -> language.text("To darkest pixel", "到最暗像素")
                }
            },
            shapes.indexOf(s.fillExpansionShape)) { input.change { copy(fillExpansionShape = shapes[it]) } }
    }
    result += switchSetting("fill.vectorCenter", language.text("Fill up to vector path", "填充到矢量路径"), s.fillVectorCenterLines) { input.change { copy(fillVectorCenterLines = it) } }
    result += fillExtraSettings(input)
    // The lasso and pen fills are drawn with the pen: Correction.
    app.inkloom.settings.LassoMagnet.toolFor(s.fillSubTool)?.let { result += lassoMagnetSettings(it, input) }
    if (s.fillSubTool != app.inkloom.document.FillSubTool.BUCKET) result += strokeInputSettings(app.inkloom.settings.StrokeInputTool.FILL, input)
    return result
}
