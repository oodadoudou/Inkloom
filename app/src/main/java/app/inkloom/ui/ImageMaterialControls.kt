package app.inkloom.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.inkloom.document.ImageTiling
import app.inkloom.document.LayerGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Placement and tiling of an image material layer, as in CSP's Tool property for image materials,
 * and replacing its picture with another file (the placement stays).
 */
@Composable
internal fun ImageMaterialControls(current: LayerGenerator.ImageMaterial, onChange: (LayerGenerator.ImageMaterial) -> Unit) {
    fun percent(v: Float) = "${v.roundToInt()}%"
    val host = LocalMaterialHost.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val failed = tr("The picture could not be read", "无法读取图片")
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && host != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { host.controller.picture(uri) } }
                .onSuccess { (path, width, height) -> onChange(current.copy(assetPath = path, imageWidth = width, imageHeight = height)) }
                .onFailure { Toast.makeText(context, it.message ?: failed, Toast.LENGTH_SHORT).show() }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        if (host != null) StudioButton(tr("Replace image", "替换图像"), { picker.launch(arrayOf("image/*")) })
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
