package app.inkloom.ui

import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.FigureBrush
import app.inkloom.settings.FigureTaper
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** The Figure tool's own Blending mode, Anti-aliasing, Starting and ending, Sharpen corners and Vector magnet rows (CSP's Figure Tool property). */
internal fun figureBrushSettings(input: ToolSettingsInput): List<ToolSetting> {
    val language = input.language
    val b = CanvasPreferences.decode(input.settings.canvasPreferences).figureBrush
    fun set(next: FigureBrush) = input.change {
        copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).copy(figureBrush = next.normalized()).encode())
    }
    val result = mutableListOf(
        blendSetting("figure.blend", b.blendMode, language) { set(b.copy(blendMode = it)) },
        ToolSetting("figure.antiAlias", language.text("Anti-aliasing", "抗锯齿")) { modifier -> AntiAliasRow(b.antiAlias, { set(b.copy(antiAlias = it)) }, modifier) },
    )
    val tapers = FigureTaper.entries
    result += choiceSetting("figure.taper", language.text("Starting and ending", "入笔和出笔"), tapers.map {
        when (it) {
            FigureTaper.LENGTH -> language.text("By length", "按长度")
            FigureTaper.PERCENTAGE -> language.text("By percentage", "按百分比")
            FigureTaper.FADE -> language.text("Fade", "淡出")
        }
    }, tapers.indexOf(b.taper)) { set(b.copy(taper = tapers[it])) }
    fun length(id: String, label: String, on: Boolean, onOn: (Boolean) -> Unit, length: Float, share: Float, onValue: (Float) -> Unit) {
        result += switchSetting("$id.on", label, on, onOn)
        if (!on) return
        result += if (b.taper == FigureTaper.PERCENTAGE) percentSetting("$id.share", label, share, .01f..1f, onValue)
        else barSetting("$id.length", label, ToolSettingValue(length.coerceIn(1f, FigureBrush.MAX_LENGTH), 1f..FigureBrush.MAX_LENGTH,
            { "${it.roundToInt()} px" }, { onValue(it.roundToInt().toFloat()) }))
    }
    if (b.taper != FigureTaper.FADE) length("figure.starting", language.text("Starting", "入笔"), b.starting, { set(b.copy(starting = it)) },
        b.startLength, b.startShare) { set(if (b.taper == FigureTaper.PERCENTAGE) b.copy(startShare = it) else b.copy(startLength = it)) }
    length("figure.ending", language.text("Ending", "出笔"), b.ending, { set(b.copy(ending = it)) },
        b.endLength, b.endShare) { set(if (b.taper == FigureTaper.PERCENTAGE) b.copy(endShare = it) else b.copy(endLength = it)) }
    result += switchSetting("figure.sharpenCorners", language.text("Sharpen corners", "锐化边角"), b.sharpenCorners) { set(b.copy(sharpenCorners = it)) }
    result += switchSetting("figure.vectorMagnet", language.text("Vector magnet", "矢量吸附"), b.vectorMagnet) { set(b.copy(vectorMagnet = it)) }
    if (b.vectorMagnet) result += percentSetting("figure.vectorMagnetStrength", language.text("Strength", "强度"), b.vectorMagnetStrength, 0f..1f) {
        set(b.copy(vectorMagnetStrength = it))
    }
    return result
}
