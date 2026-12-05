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
    private val mutableShelf = MutableStateFlow(MaterialShelf(store.list(), seededFolders()))
    val shelf: StateFlow<MaterialShelf> = mutableShelf.asStateFlow()
    val materials: List<Material> get() = mutableShelf.value.materials

    fun find(id: String): Material? = materials.firstOrNull { it.id == id }

    private val preferences = context.getSharedPreferences("inkloom_materials", Context.MODE_PRIVATE)
    private val mutableView = MutableStateFlow(MaterialViewSettings.read(preferences))
    /** The Material palette menu's View and Sorting choices. */
    val view: StateFlow<MaterialViewSettings> = mutableView.asStateFlow()

    fun setView(view: MaterialViewSettings) { mutableView.value = view; view.write(preferences) }

    /** The heart: [id] in or out of the Favorite folder. */
    fun toggleFavorite(id: String) { find(id)?.let { update(it.copy(favorite = !it.favorite)) } }

    /** Counts a placing or bringing back of [id], for Sorting > Frequency. */
    fun recordUse(id: String) { find(id)?.let { update(it.copy(uses = it.uses + 1)) } }

    /**
     * A picture as an image material (Edit > Register material > Image from a selection): with
     * [tiling] it pastes as a repeating pattern.
     */
    fun addPicture(bitmap: android.graphics.Bitmap, name: String, folder: String, tiling: Boolean, onDone: (String?) -> Unit) = scope.launch {
        val result = withContext(Dispatchers.IO) { runCatching {
            val file = java.io.File(context.cacheDir, "material-${java.util.UUID.randomUUID()}.png")
            try {
                file.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) { "The picture could not be saved" } }
                val image = assets.importPageImage(Uri.fromFile(file))
                MaterialLibrary.normalized(Material(name = name, kind = MaterialKind.IMAGE, imageAssetPath = image.assetPath,
                    imageWidth = bitmap.width, imageHeight = bitmap.height, folder = folder, tiling = tiling), "Image")
            } finally { file.delete() }
        } }
        result.onSuccess { add(it) }
        onDone(result.exceptionOrNull()?.let { it.message ?: "The selection could not be registered" })
    }

    /** A picture file as an image asset: its path and size in pixels. Blocking; call off the main thread. */
    fun picture(uri: Uri): Triple<String, Int, Int> {
        val image = assets.importPageImage(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(image.assetPath, it) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The picture could not be read" }
        return Triple(image.assetPath, bounds.outWidth, bounds.outHeight)
    }

    /** A sub tool, gradient set, colour set or auto action set as a material: [bytes] in that palette's file format. */
    fun addPayload(kind: MaterialKind, name: String, extension: String, bytes: ByteArray, folder: String = ""): Material {
        require(kind.isPayload) { "Not a palette material" }
        val directory = java.io.File(context.filesDir, PAYLOAD_DIRECTORY).apply { mkdirs() }
        val file = java.io.File(directory, "${java.util.UUID.randomUUID()}.$extension")
        file.writeBytes(bytes)
        val material = MaterialLibrary.normalized(Material(name = name, kind = kind, payloadPath = file.path, folder = folder), kind.name)
        add(material)
        return material
    }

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
    fun delete(id: String) {
        val payload = find(id)?.payloadPath
        publish(store.delete(id)); onAssetsReleased()
        payload?.let { java.io.File(it).takeIf { file -> file.parentFile?.name == PAYLOAD_DIRECTORY }?.delete() }
    }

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

    /** CSP's category folders, put in the library once beside the user's folders. */
    private fun seededFolders(): List<String> {
        val flags = context.getSharedPreferences("inkloom_materials", Context.MODE_PRIVATE)
        if (flags.getBoolean(CATEGORIES_SEEDED, false)) return store.folders()
        val folders = runCatching { store.saveFolders(app.inkloom.document.MaterialCategories.seeded(store.folders())) }.getOrElse { return store.folders() }
        flags.edit().putBoolean(CATEGORIES_SEEDED, true).apply()
        return folders
    }

    private fun shelfEdit(change: (MaterialShelf) -> MaterialShelf): String? = runCatching {
        val next = change(mutableShelf.value)
        val folders = store.saveFolders(next.folders)
        val saved = if (next.materials != mutableShelf.value.materials) store.replace(next.materials) else next.materials
        mutableShelf.value = MaterialShelf(saved, folders)
    }.exceptionOrNull()?.message

    private fun publish(materials: List<Material>) { mutableShelf.value = mutableShelf.value.copy(materials = materials) }

    private companion object {
        const val PAYLOAD_DIRECTORY = MaterialPackage.PAYLOAD_DIRECTORY
        const val CATEGORIES_SEEDED = "categoriesSeeded"
    }
}

/** The Material palette menu's View (details or thumbnail size) and Sorting (key and direction). */
internal data class MaterialViewSettings(
    val display: app.inkloom.document.MaterialDisplay = app.inkloom.document.MaterialDisplay.LARGE,
    val sort: app.inkloom.document.MaterialSort = app.inkloom.document.MaterialSort.DATE,
    val descending: Boolean = true,
) {
    fun write(preferences: android.content.SharedPreferences) {
        preferences.edit().putString("display", display.name).putString("sort", sort.name).putBoolean("descending", descending).apply()
    }

    companion object {
        fun read(preferences: android.content.SharedPreferences): MaterialViewSettings = MaterialViewSettings(
            app.inkloom.document.MaterialDisplay.entries.firstOrNull { it.name == preferences.getString("display", null) } ?: app.inkloom.document.MaterialDisplay.LARGE,
            app.inkloom.document.MaterialSort.entries.firstOrNull { it.name == preferences.getString("sort", null) } ?: app.inkloom.document.MaterialSort.DATE,
            preferences.getBoolean("descending", true),
        )
    }
}
