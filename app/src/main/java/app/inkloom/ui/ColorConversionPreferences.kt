package app.inkloom.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.color.ColorRenderingIntent
import app.inkloom.document.DocumentAssetService
import app.inkloom.settings.AppSettings
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** CSP's Preferences > Color conversion: the RGB and CMYK profiles and the rendering intent. */
internal fun LazyListScope.colorConversionItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    item { Text(settings.language.text("COLOR CONVERSION", "颜色转换"), color = MutedInk, fontSize = 12.sp) }
    item { ColorConversionRows(settings, onChange) }
}

@Composable
private fun ColorConversionRows(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val assets = remember { DocumentAssetService(context) }
    var cmykSlot by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val cmyk = cmykSlot
        scope.launch {
            runCatching {
                val path = withContext(Dispatchers.IO) { assets.importColorProfile(uri, rgbOnly = !cmyk) }
                val kind = app.inkloom.color.NativeColorManagement.profileKind(app.inkloom.color.IccColorPipeline.profile(path))
                require(kind == if (cmyk) 2 else 1) { if (cmyk) tr("Choose a CMYK profile", "请选择 CMYK 配置文件") else tr("Choose an RGB profile", "请选择 RGB 配置文件") }
                path
            }.onSuccess { path -> onChange(if (cmyk) settings.copy(colorCmykProfile = path) else settings.copy(colorRgbProfile = path)) }
                .onFailure { Toast.makeText(context, it.message ?: tr("Could not use this profile", "无法使用此配置文件"), Toast.LENGTH_SHORT).show() }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        listOf(false to settings.colorRgbProfile, true to settings.colorCmykProfile).forEach { (cmyk, path) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (cmyk) tr("CMYK profile", "CMYK 配置文件") else tr("RGB profile", "RGB 配置文件"), fontSize = 13.sp)
                Text(path.substringAfterLast('/').ifBlank { if (cmyk) tr("None", "无") else "sRGB" }, Modifier.weight(1f), color = MutedInk,
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                StudioButton(tr("Choose…", "选择…"), { cmykSlot = cmyk; picker.launch(arrayOf("application/vnd.iccprofile", "application/octet-stream", "*/*")) })
                if (path.isNotBlank()) StudioButton(tr("Reset", "重置"), {
                    onChange(if (cmyk) settings.copy(colorCmykProfile = "") else settings.copy(colorRgbProfile = ""))
                })
            }
        }
        val intents = ColorRenderingIntent.entries
        PropertyChoice(tr("Rendering intent", "渲染意图"), listOf(tr("Perceptual", "可感知"), tr("Relative colorimetric", "相对比色"),
            tr("Saturation", "饱和度"), tr("Absolute colorimetric", "绝对比色")),
            intents.indexOfFirst { it.name == settings.colorIntent }.coerceAtLeast(0), { onChange(settings.copy(colorIntent = intents[it].name)) })
        val preferences = app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences)
        val saving = app.inkloom.settings.SaveProfileDefault.entries
        PropertyChoice(tr("Default profile when saving", "保存时的默认配置文件"), listOf(tr("Preferences' RGB profile", "环境设置的 RGB 配置文件"), tr("Document's profile", "文档的配置文件")),
            saving.indexOf(preferences.file.defaultSaveProfile), { index ->
                onChange(settings.copy(canvasPreferences = preferences.copy(file = preferences.file.copy(defaultSaveProfile = saving[index])).encode()))
            })
    }
}

/** Puts Preferences' colour conversion where exports and file opening read it. */
internal fun applyColorDefaults(settings: AppSettings) {
    app.inkloom.color.ColorDefaults.rgbProfile = settings.colorRgbProfile.ifBlank { null }
    app.inkloom.color.ColorDefaults.cmykProfile = settings.colorCmykProfile.ifBlank { null }
    app.inkloom.color.ColorDefaults.intent = ColorRenderingIntent.entries.firstOrNull { it.name == settings.colorIntent } ?: ColorRenderingIntent.RELATIVE
    app.inkloom.color.ColorDefaults.savesWithPreferencesProfile = app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences).file.defaultSaveProfile ==
        app.inkloom.settings.SaveProfileDefault.PREFERENCES_RGB
}
