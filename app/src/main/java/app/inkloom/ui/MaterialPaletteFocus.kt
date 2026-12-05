package app.inkloom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.document.MaterialCategory
import app.inkloom.document.MaterialLibrary

/** CSP's Window > Material items: the category the next Material palette shown opens at. */
internal object MaterialPaletteFocus {
    var requested by mutableStateOf<MaterialCategory?>(null)

    /** Takes the request, once. */
    fun take(): MaterialCategory? = requested.also { requested = null }
}

/** A folder path as shown: a category's top folder in the interface language, the rest as named. */
internal fun materialFolderLabel(path: String, tr: (String, String) -> String): String {
    val top = path.substringBefore(MaterialLibrary.SEPARATOR)
    val category = MaterialCategory.ofPath(top) ?: return path
    return tr(category.path, category.zh) + path.removePrefix(top)
}

/** A folder's own name as shown. */
internal fun materialFolderName(path: String, tr: (String, String) -> String): String =
    if (MaterialLibrary.depth(path) == 1) materialFolderLabel(path, tr) else MaterialLibrary.name(path)
