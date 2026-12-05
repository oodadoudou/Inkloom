package app.inkloom.ui

import app.inkloom.document.readBoundedBytes
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import app.inkloom.document.FontEmbedding
import app.inkloom.document.FontLibrary
import app.inkloom.document.ImportedFont
import app.inkloom.document.TextFonts
import app.inkloom.document.TextTypefaces
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * T16's font choice for a text object: Android's families and fonts the user imports. A font's
 * licence is shown as it says, and text whose font is missing on this device uses the default.
 */
@Composable
internal fun TextFontField(reference: String?, language: UiLanguage, onReference: (String?) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val library = remember(context) { FontLibrary(context.filesDir) }
    var fonts by remember { mutableStateOf(library.list()) }
    val favoriteStore = remember(context) { app.inkloom.document.FontFavorites(context.filesDir) }
    var favorites by remember { mutableStateOf(favoriteStore.list()) }
    val listStore = remember(context) { app.inkloom.document.FontLists(context.filesDir) }
    var lists by remember { mutableStateOf(listStore.list()) }
    var shownList by remember { mutableStateOf<String?>(null) }
    var editingList by remember { mutableStateOf<app.inkloom.document.FontList?>(null) }
    var open by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)!!.use { input ->
                        input.readBoundedBytes(FontLibrary.MAX_BYTES, "This font is too large")
                    }
                    library.add(uri.lastPathSegment.orEmpty().substringAfterLast('/').substringBeforeLast('.'), bytes).also { font ->
                        // Android must be able to draw with it, not only read its tables.
                        android.graphics.Typeface.createFromFile(library.file(font))
                    }
                }
            }
            TextTypefaces.forget()
            fonts = library.list()
            result.onSuccess { font ->
                onReference(TextFonts.imported(font))
                message = if (font.embedding == FontEmbedding.RESTRICTED) tr("This font's licence restricts embedding it in documents. Check it before sharing PDFs; images are unaffected.",
                    "此字体的授权限制嵌入文档。分享 PDF 前请确认授权；导出图片不受影响。") else null
            }.onFailure { message = tr("This font could not be added: ${it.message}", "无法添加此字体：${it.message}") }
        }
    }
    val imported = remember(reference, fonts) { library.find(reference) }
    val missing = TextFonts.importedId(reference) != null && imported == null
    // A favourite or list entry names the font by ID; text keeps its name too.
    fun pick(chosen: String?) = onReference(library.find(chosen)?.let(TextFonts::imported) ?: chosen)
    val current = when {
        reference == null -> systemFontName(null, language)
        reference.startsWith(TextFonts.SYSTEM) -> systemFontName(reference.removePrefix(TextFonts.SYSTEM), language)
        else -> imported?.name ?: tr("Missing font", "缺失的字体")
    }
    Column {
        StudioDropdownField(current, open, { open = it }, Modifier.fillMaxWidth(), label = tr("Font", "字体")) {
            // CSP's favourite fonts come first; the star adds or removes one.
            fun star(reference: String?) = @Composable {
                val on = (reference ?: app.inkloom.document.FontFavorites.DEFAULT) in favorites
                IconButton({ favorites = favoriteStore.toggle(reference) }) {
                    Icon(if (on) InkloomIcons.StarSet else InkloomIcons.Star, if (on) tr("Remove from favorites", "从收藏中移除") else tr("Add to favorites", "加入收藏"))
                }
            }
            val systemReferences = listOf<String?>(null) + TextFonts.systemFamilies.drop(1).map { TextFonts.SYSTEM + it }
            val importedReferences = fonts.map { TextFonts.IMPORTED + it.id }
            fun name(reference: String?) = when {
                reference == null -> systemFontName(null, language)
                reference.startsWith(TextFonts.SYSTEM) -> systemFontName(reference.removePrefix(TextFonts.SYSTEM), language)
                else -> fonts.firstOrNull { TextFonts.IMPORTED + it.id == reference }?.name
            }
            // CSP's font lists: All, or one list's fonts.
            FontListTabs(lists, shownList, { shownList = it }) { listName -> lists = listStore.create(listName); shownList = lists.lastOrNull()?.name }
            lists.firstOrNull { it.name == shownList }?.let { list ->
                list.entries.map(app.inkloom.document.FontFavorites::reference).filter { it in systemReferences || it in importedReferences }.forEach { listed ->
                    StudioMenuItem(text = { Text(name(listed).orEmpty(), fontFamily = TextTypefaces.base(context.filesDir, listed)?.let { FontFamily(it) }) },
                        onClick = { pick(listed); open = false })
                }
                androidx.compose.material3.HorizontalDivider()
                StudioMenuItem(text = { Text(tr("Edit list…", "编辑列表…")) }, onClick = { editingList = list; open = false })
                StudioMenuItem(text = { Text(tr("Delete list", "删除列表")) }, onClick = { lists = listStore.delete(list.name); shownList = null })
                return@StudioDropdownField
            }
            favorites.map(app.inkloom.document.FontFavorites::reference).filter { it in systemReferences || it in importedReferences }.forEach { reference ->
                StudioMenuItem(text = { Text(name(reference).orEmpty(), fontFamily = TextTypefaces.base(context.filesDir, reference)?.let { FontFamily(it) }) },
                    onClick = { pick(reference); open = false }, trailingIcon = star(reference))
            }
            if (favorites.isNotEmpty()) androidx.compose.material3.HorizontalDivider()
            (listOf<String?>(null) + TextFonts.systemFamilies.drop(1)).forEach { family ->
                StudioMenuItem(text = { Text(systemFontName(family, language), fontFamily = family?.let { FontFamily(android.graphics.Typeface.create(it, android.graphics.Typeface.NORMAL)) }) },
                    onClick = { onReference(family?.let { TextFonts.SYSTEM + it }); open = false }, trailingIcon = star(family?.let { TextFonts.SYSTEM + it }))
            }
            fonts.forEach { font ->
                StudioMenuItem(text = { Text("${font.name} · ${licenceName(font, language)}",
                    fontFamily = TextTypefaces.base(context.filesDir, TextFonts.IMPORTED + font.id)?.let { FontFamily(it) }) },
                    onClick = { onReference(TextFonts.imported(font)); open = false },
                    trailingIcon = { androidx.compose.foundation.layout.Row {
                        star(TextFonts.IMPORTED + font.id)()
                        IconButton({
                            // Text keeps the font's name, so importing it again brings it back.
                            fonts = library.remove(font.id); TextTypefaces.forget()
                        }) { Icon(InkloomIcons.Close, tr("Remove ${font.name}", "移除 ${font.name}")) }
                    } })
            }
            StudioMenuItem(text = { Text(tr("Import font…", "导入字体…")) }, onClick = {
                open = false
                importer.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream"))
            })
        }
        editingList?.let { list ->
            val all = (listOf<String?>(null) + TextFonts.systemFamilies.drop(1)).map { family ->
                (family?.let { TextFonts.SYSTEM + it } ?: app.inkloom.document.FontFavorites.DEFAULT) to systemFontName(family, language)
            } + fonts.map { TextFonts.IMPORTED + it.id to it.name }
            FontListEditDialog(list, all) { entries -> entries?.let { lists = listStore.setEntries(list.name, it) }; editingList = null }
        }
        if (missing) StudioNote(tr("Font not on this device; showing the default.", "此设备没有该字体，以默认字体显示。"))
        message?.let { StudioNote(it) }
    }
}

private fun systemFontName(family: String?, language: UiLanguage) = when (family) {
    null, "sans-serif" -> language.text("Default (sans-serif)", "默认（无衬线）")
    "sans-serif-condensed" -> language.text("Sans condensed", "窄无衬线")
    "serif" -> language.text("Serif", "衬线")
    "monospace" -> language.text("Monospace", "等宽")
    "cursive" -> language.text("Handwriting", "手写")
    else -> family
}

private fun licenceName(font: ImportedFont, language: UiLanguage) = when (font.embedding) {
    FontEmbedding.INSTALLABLE -> language.text("installable", "可安装")
    FontEmbedding.EDITABLE -> language.text("editable embedding", "可编辑嵌入")
    FontEmbedding.PREVIEW_AND_PRINT -> language.text("preview & print", "仅预览与打印")
    FontEmbedding.RESTRICTED -> language.text("restricted licence", "授权受限")
    FontEmbedding.UNKNOWN -> language.text("licence unknown", "授权未知")
}
