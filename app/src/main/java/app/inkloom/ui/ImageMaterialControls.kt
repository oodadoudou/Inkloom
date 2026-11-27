package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import app.inkloom.document.ImageTiling
import app.inkloom.document.LayerGenerator
import kotlin.math.roundToInt

/** Placement and tiling of an image material layer, as in CSP's Tool property for image materials. */
@Composable
internal fun ImageMaterialControls(current: LayerGenerator.ImageMaterial, onChange: (LayerGenerator.ImageMaterial) -> Unit) {
    fun percent(v: Float) = "${v.roundToInt()}%"
    Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        PropertyBar(tr("Scale", "缩放"), current.scale * 100f,
            LayerGenerator.ImageMaterial.MIN_SCALE * 100f..LayerGenerator.ImageMaterial.MAX_SCALE * 100f,
            { onChange(current.copy(scale = it.roundToInt() / 100f)) }, {}, ::percent)
        PropertyBar(tr("Angle", "角度"), current.angleDegrees, -180f..180f,
            { onChange(current.copy(angleDegrees = it.roundToInt().toFloat())) }, {}, { "${it.roundToInt()}°" })
        PropertyBar(tr("X", "X"), current.centerX * 100f, -50f..150f, { onChange(current.copy(centerX = it.roundToInt() / 100f)) }, {}, ::percent)
        PropertyBar(tr("Y", "Y"), current.centerY * 100f, -50f..150f, { onChange(current.copy(centerY = it.roundToInt() / 100f)) }, {}, ::percent)
        val tilings = ImageTiling.entries
        PropertyChoice(tr("Tiling", "平铺"), listOf(tr("Off", "无"), tr("Horizontal", "水平"), tr("Vertical", "垂直"), tr("Both", "双向")),
            tilings.indexOf(current.tiling), { onChange(current.copy(tiling = tilings[it])) })
        if (current.tiling == ImageTiling.NONE) return@Column
        PropertySwitch(tr("Mirror", "镜像"), current.mirror, { onChange(current.copy(mirror = it)) })
        if (current.tiling.horizontal) PropertyBar(tr("Offset X", "偏移 X"), current.offsetX * 100f, -100f..100f,
            { onChange(current.copy(offsetX = it.roundToInt() / 100f)) }, {}, ::percent)
        if (current.tiling.vertical) PropertyBar(tr("Offset Y", "偏移 Y"), current.offsetY * 100f, -100f..100f,
            { onChange(current.copy(offsetY = it.roundToInt() / 100f)) }, {}, ::percent)
    }
}
