package app.inkloom.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.document.Material
import app.inkloom.document.MaterialImages
import app.inkloom.document.MaterialKind
import app.inkloom.document.MaterialLibrary
import app.inkloom.document.MaterialPackage
import app.inkloom.document.MaterialShelf
import app.inkloom.document.MaterialStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The material library behind the material window and palette: the store, its folders, and
 * importing and exporting materials. Every change is written straight away and published as a new
 * [MaterialShelf].
 */
internal class MaterialLibraryController(private val context: Context, private val assets: DocumentAssetService,
    private val scope: CoroutineScope, private val onAssetsReleased: () -> Unit) {
    private val store = MaterialStore(context.filesDir)
    private val mutableShelf = MutableStateFlow(MaterialShelf(store.list(), store.folders()))
    val shelf: StateFlow<MaterialShelf> = mutableShelf.asStateFlow()
    val materials: List<Material> get() = mutableShelf.value.materials

    fun find(id: String): Material? = materials.firstOrNull { it.id == id }

    /** Adds [material]; a page, animation or object material gets a thumbnail drawn in the background. */
    fun add(material: Material, preview: InkPage? = null) {
        publish(store.add(material))
        val page = preview ?: material.page ?: return
        scope.launch {
            val thumbnail = withContext(Dispatchers.IO) { MaterialImages.thumbnail(assets, context.cacheDir, page) } ?: return@launch
            find(material.id)?.let { publish(store.update(it.copy(thumbnailAssetPath = thumbnail))) }
        }
    }

    fun addAll(added: List<Material>) { if (added.isNotEmpty()) publish(store.addAll(added)) }
    fun update(material: Material) = publish(store.update(material))
    fun delete(id: String) { publish(store.delete(id)); onAssetsReleased() }

    fun addFolder(parent: String, name: String): String? = shelfEdit { MaterialLibrary.addFolder(it, parent, name) }
    fun moveFolder(from: String, to: String): String? = shelfEdit { MaterialLibrary.moveFolder(it, from, to) }
    fun deleteFolder(path: String): String? = shelfEdit { MaterialLibrary.deleteFolder(it, path) }

    /** Image files as image or brush-tip materials in [folder], named after their files. */
    fun importImages(uris: List<Uri>, kind: MaterialKind, folder: String, onDone: (String?) -> Unit) = scope.launch {
        val result = withContext(Dispatchers.IO) {
            uris.map { uri -> runCatching { imageMaterial(uri, kind, folder) } }
        }
        addAll(result.mapNotNull { it.getOrNull() })
        val failed = result.count { it.isFailure }
        onDone(if (failed == 0) null else result.firstNotNullOf { it.exceptionOrNull() }.message ?: "$failed images could not be read")
    }

    fun importPackage(uri: Uri, folder: String, onDone: (String?) -> Unit) = scope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching { requireNotNull(context.contentResolver.openInputStream(uri)) { "The package could not be opened" }.use { MaterialPackage(context.filesDir).import(it, folder) } }
        }
        result.onSuccess { imported ->
            addAll(imported.materials)
            onDone(imported.skipped.takeIf { it.isNotEmpty() }?.let { "Skipped damaged materials: ${it.joinToString()}" })
        }.onFailure { onDone(it.message ?: "The package could not be read") }
    }

    fun export(uri: Uri, chosen: List<Material>, base: String, onDone: (String?) -> Unit) = scope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "The file could not be written" }.use { MaterialPackage(context.filesDir).export(chosen, it, base) }
            }
        }
        onDone(result.exceptionOrNull()?.let { it.message ?: "The materials could not be exported" })
    }

    private fun imageMaterial(uri: Uri, kind: MaterialKind, folder: String): Material {
        val image = assets.importPageImage(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(image.assetPath, it) }
        return MaterialLibrary.normalized(Material(name = displayName(uri), kind = kind, imageAssetPath = image.assetPath,
            imageWidth = bounds.outWidth, imageHeight = bounds.outHeight, folder = folder), "Image")
    }

    private fun displayName(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.substringBeforeLast('.')?.takeIf(String::isNotBlank) ?: uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.').orEmpty()

    private fun shelfEdit(change: (MaterialShelf) -> MaterialShelf): String? = runCatching {
        val next = change(mutableShelf.value)
        val folders = store.saveFolders(next.folders)
        val saved = if (next.materials != mutableShelf.value.materials) store.replace(next.materials) else next.materials
        mutableShelf.value = MaterialShelf(saved, folders)
    }.exceptionOrNull()?.message

    private fun publish(materials: List<Material>) { mutableShelf.value = mutableShelf.value.copy(materials = materials) }
}
