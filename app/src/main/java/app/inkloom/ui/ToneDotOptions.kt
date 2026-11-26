package app.inkloom.ui

import androidx.compose.runtime.Composable
import app.inkloom.document.ToneDotShape
import kotlin.math.roundToInt

/** The dot, its position in the cell and the noise grain, shared by tone layers and the Tone layer property. */
internal data class ToneDotSettings(val dot: ToneDotShape, val offsetX: Float, val offsetY: Float, val noiseSize: Float)

@Composable
internal fun toneDotName(dot: ToneDotShape): String = when (dot) {
    ToneDotShape.CIRCLE -> tr("Circle", "圆")
    ToneDotShape.SQUARE -> tr("Square", "方")
    ToneDotShape.DIAMOND -> tr("Diamond", "菱形")
    ToneDotShape.LINE -> tr("Line", "线")
    ToneDotShape.CROSS -> tr("Cross", "十字")
    ToneDotShape.ELLIPSE -> tr("Ellipse", "椭圆")
    ToneDotShape.STAR -> tr("Star", "星形")
    ToneDotShape.HEART -> tr("Heart", "心形")
    ToneDotShape.FLOWER -> tr("Flower", "花形")
    ToneDotShape.NOISE -> tr("Noise", "噪点")
}

/** Dot choice, then position X / Y (screen dots) or grain size (noise). */
@Composable
internal fun ToneDotOptions(settings: ToneDotSettings, onChange: (ToneDotSettings) -> Unit) {
    val shapes = ToneDotShape.entries
    PropertyChoice(tr("Dot", "网点形状"), shapes.map { toneDotName(it) }, shapes.indexOf(settings.dot), { onChange(settings.copy(dot = shapes[it])) })
    if (settings.dot == ToneDotShape.NOISE) {
        StudioSliderRow(tr("Noise size", "噪点大小"), settings.noiseSize, NOISE_SIZE, { onChange(settings.copy(noiseSize = it.roundToInt().toFloat())) }, unit = "px")
        return
    }
    StudioSliderRow(tr("Position X", "位置 X"), settings.offsetX * 100f, OFFSET, { onChange(settings.copy(offsetX = it.roundToInt() / 100f)) }, unit = "%")
    StudioSliderRow(tr("Position Y", "位置 Y"), settings.offsetY * 100f, OFFSET, { onChange(settings.copy(offsetY = it.roundToInt() / 100f)) }, unit = "%")
}

private val OFFSET = -50f..50f
private val NOISE_SIZE = 1f..32f
