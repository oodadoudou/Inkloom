package app.inkloom.document

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * CSP's material palette: pictures, page templates, animation folders, frame templates, balloons,
 * text, tones (fill, gradient, tone and effect-line layer settings), brush tips, and the sub tools,
 * gradient sets, colour sets and auto action sets registered as materials.
 */
@Serializable
enum class MaterialKind {
    IMAGE, TEMPLATE, ANIMATION, FRAMES, BALLOON, TEXT, TONE, BRUSH_TIP, SUB_TOOL, GRADIENT_SET, COLOR_SET, AUTO_ACTION_SET,
    /** CSP's Window > Workspace > Register workspace as material: the palette layout and tool rail. */
    WORKSPACE;

    /** Kinds kept as a file of their own and brought back into their palette rather than placed. */
    val isPayload: Boolean get() = this == SUB_TOOL || this == GRADIENT_SET || this == COLOR_SET || this == AUTO_ACTION_SET || this == WORKSPACE
}

/** CSP's Material property > Scale up/down: how an image material is sized when pasted. */
@Serializable
enum class MaterialPaste { ADJUST_AFTER_PASTING, EXPAND_IN_FULL, FIT_TO_SCALE, ADJUST_TO_DESTINATION, FIT_TO_TEXT }

/**
 * One registered material. An image keeps its picture as a managed asset; a template keeps a
 * snapshot of the page with its layers, masks and objects. Both refer to immutable assets, so
 * pages made from them share pixels until they are edited.
 */
@Serializable
data class Material(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: MaterialKind,
    val imageAssetPath: String? = null,
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    val page: InkPage? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** A frame template: the frames in page fractions and their border settings. */
    val frames: FrameBorder? = null,
    /** Width of the page the frames came from, so the line width scales with the page. */
    val framesPageWidth: Float = 0f,
    /** The folder in the material tree, as `Parent/Child`; empty is the top. */
    val folder: String = "",
    val tags: List<String> = emptyList(),
    /** Balloon and text materials: the objects, positioned on a page [elementsPageWidth] × [elementsPageHeight]. */
    val elements: List<PageElement> = emptyList(),
    val elementsPageWidth: Float = 0f,
    val elementsPageHeight: Float = 0f,
    /** A tone material: the fill, gradient, tone or effect-line setting a new layer is made from. */
    val generator: LayerGenerator? = null,
    /** A small picture for the material grid, when the material has no image of its own. */
    val thumbnailAssetPath: String? = null,
    /** Marked with the heart: shown in the Favorite folder. */
    val favorite: Boolean = false,
    /** How often it was placed or brought back, for sorting by frequency. */
    val uses: Int = 0,
    /** An image material: how it is sized when pasted, and whether it is pasted as a tiling material layer. */
    val paste: MaterialPaste = MaterialPaste.ADJUST_AFTER_PASTING,
    val tiling: Boolean = false,
    /** A sub tool, gradient set, colour set or auto action set: its file, in that palette's own format. */
    val payloadPath: String? = null,
) {
    init {
        val content = when (kind) {
            MaterialKind.IMAGE, MaterialKind.BRUSH_TIP -> imageAssetPath != null && page == null && frames == null
            MaterialKind.TEMPLATE, MaterialKind.ANIMATION -> page != null && imageAssetPath == null && frames == null
            MaterialKind.FRAMES -> frames != null && page == null && imageAssetPath == null
            MaterialKind.BALLOON, MaterialKind.TEXT -> elements.isNotEmpty() && page == null && imageAssetPath == null && frames == null
            MaterialKind.TONE -> generator != null && page == null && imageAssetPath == null && frames == null
            MaterialKind.SUB_TOOL, MaterialKind.GRADIENT_SET, MaterialKind.COLOR_SET, MaterialKind.AUTO_ACTION_SET, MaterialKind.WORKSPACE ->
                payloadPath != null && page == null && imageAssetPath == null && frames == null
        }
        require(content) { "A ${kind.name.lowercase()} material needs its own content" }
    }

    /** The picture this material shows in the grid. */
    val picturePath: String? get() = imageAssetPath ?: thumbnailAssetPath

    /** Every asset this material refers to, rewritten by [file] and, for its page, by [page]. */
    fun mapAssets(file: (String) -> String, page: (InkPage) -> InkPage): Material = copy(
        imageAssetPath = imageAssetPath?.let(file), thumbnailAssetPath = thumbnailAssetPath?.let(file),
        page = this.page?.let(page), elements = elements.map { PageAssetPaths.element(it, file) }, generator = generator?.mapAsset(file))
}

class MaterialStore(root: File) {
    private val file = File(root, "materials.json")
    private val foldersFile = File(root, "material-folders.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun list(): List<Material> = runCatching {
        if (!file.isFile) emptyList() else json.decodeFromString(ListSerializer(Material.serializer()), file.readText())
    }.getOrDefault(emptyList())

    fun add(material: Material): List<Material> = write(list().filterNot { it.id == material.id } + material)
    fun addAll(materials: List<Material>): List<Material> {
        val ids = materials.mapTo(hashSetOf()) { it.id }
        return write(list().filterNot { it.id in ids } + materials)
    }
    fun delete(id: String): List<Material> = write(list().filterNot { it.id == id })
    fun rename(id: String, name: String): List<Material> = write(list().map { if (it.id == id) it.copy(name = name.trim().take(80).ifBlank { it.name }) else it })
    /** Replaces the material with [material]'s ID in place; its name, folder and tags are cleaned up. */
    fun update(material: Material): List<Material> = write(list().map { if (it.id == material.id) MaterialLibrary.normalized(material, it.name) else it })
    /** Writes the whole library at once, as a folder edit does. */
    fun replace(materials: List<Material>): List<Material> = write(materials)

    /** Folders the user made, empty ones included; folders holding materials are in [MaterialLibrary.tree] anyway. */
    fun folders(): List<String> = runCatching {
        if (!foldersFile.isFile) emptyList() else json.decodeFromString(ListSerializer(String.serializer()), foldersFile.readText())
    }.getOrDefault(emptyList())

    fun saveFolders(folders: List<String>): List<String> {
        val clean = folders.map(MaterialLibrary::folderPath).filter(String::isNotEmpty).distinct()
        atomically(foldersFile, json.encodeToString(ListSerializer(String.serializer()), clean))
        return clean
    }

    private fun write(materials: List<Material>): List<Material> {
        atomically(file, json.encodeToString(ListSerializer(Material.serializer()), materials))
        return materials
    }

    private fun atomically(target: File, text: String) {
        target.parentFile?.mkdirs()
        val temporary = File(target.parentFile, "${target.name}.tmp")
        temporary.writeText(text)
        check(temporary.renameTo(target)) { "Materials could not be saved" }
    }

    companion object {
        /** Asset garbage collection sees materials as one document, so their assets stay alive. */
        fun asDocument(materials: List<Material>): InkDocument = InkDocument(id = "materials-library", title = "Materials",
            pages = materials.flatMap { material ->
                val pictures = listOfNotNull(material.imageAssetPath, material.thumbnailAssetPath).map { path ->
                    PageElement.Image(x = 0f, y = 0f, width = 1f, height = 1f, assetPath = path)
                }
                val loose = (pictures + material.elements).takeIf { it.isNotEmpty() }?.let { InkPage(id = "${material.id}-assets", elements = it) }
                listOfNotNull(material.page, loose)
            }.ifEmpty { listOf(InkPage(id = "materials-empty")) })

        /** A page made from a template material: new IDs for the page and its objects, shared immutable pixels. */
        fun pageFromTemplate(template: InkPage, title: String, nextId: () -> String = { UUID.randomUUID().toString() }): InkPage =
            template.copy(id = nextId(), title = title, bookmarked = false, customNumber = null,
                elements = BalloonLinks.relinked(template.elements, template.elements.map { element -> element.withId(nextId()) }),
                savedSelections = template.savedSelections.map { it.copy(id = nextId()) },
                pdfGotoLinks = emptyList(), recognizedTextBlocks = emptyList(), handwritingIndexFingerprint = "", imageOcrFingerprint = "")

        /** A copy of [element] with a new ID, on the layer [layerId]. */
        fun withLayer(element: PageElement, layerId: String): PageElement = when (val copy = element.withId(UUID.randomUUID().toString())) {
            is PageElement.Text -> copy.copy(layerId = layerId); is PageElement.Sticky -> copy.copy(layerId = layerId); is PageElement.Shape -> copy.copy(layerId = layerId)
            is PageElement.Image -> copy.copy(layerId = layerId); is PageElement.Fill -> copy.copy(layerId = layerId); is PageElement.Link -> copy.copy(layerId = layerId); is PageElement.Balloon -> copy.copy(layerId = layerId)
        }

        internal fun PageElement.withId(id: String): PageElement = when (this) {
            is PageElement.Text -> copy(id = id); is PageElement.Sticky -> copy(id = id); is PageElement.Shape -> copy(id = id)
            is PageElement.Image -> copy(id = id); is PageElement.Fill -> copy(id = id); is PageElement.Link -> copy(id = id); is PageElement.Balloon -> copy(id = id)
        }
    }
}

/** Registers a layer's pixels as an image material, trimmed to its visible content. */
internal object MaterialImages {
    fun register(assets: DocumentAssetService, cacheDir: File, page: InkPage, layerId: String, name: String): Material {
        val size = PagePngExportSize.from(page)
        val snapshot = assets.renderRasterLayerSurface(page, layerId, size.width).snapshot()
        var left = Int.MAX_VALUE; var top = Int.MAX_VALUE; var right = -1; var bottom = -1
        snapshot.tileInfo.filter { it.nonTransparentPixelCount > 0 }.forEach { info ->
            val x0 = info.key.column * snapshot.tileSize; val y0 = info.key.row * snapshot.tileSize
            for (y in y0 until minOf(snapshot.logicalHeight, y0 + snapshot.tileSize)) for (x in x0 until minOf(snapshot.logicalWidth, x0 + snapshot.tileSize))
                if (snapshot.linearPixelAt(x, y).alpha > 0f) { left = minOf(left, x); top = minOf(top, y); right = maxOf(right, x + 1); bottom = maxOf(bottom, y + 1) }
        }
        require(right > left) { "This layer has nothing to register" }
        val bitmap = app.inkloom.engine.v5.android.PixelTileBitmapAdapter.render(snapshot,
            app.inkloom.engine.v5.surface.PixelRect(left, top, right, bottom))
        val file = File(cacheDir, "material-${UUID.randomUUID()}.png")
        try {
            file.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) { "The material could not be saved" } }
            val image = assets.importPageImage(android.net.Uri.fromFile(file))
            return Material(name = name, kind = MaterialKind.IMAGE, imageAssetPath = image.assetPath, imageWidth = right - left, imageHeight = bottom - top)
        } finally { bitmap.recycle(); file.delete() }
    }

    /** A small PNG of [page] for the material grid, saved as a managed asset; null when it cannot be drawn. */
    fun thumbnail(assets: DocumentAssetService, cacheDir: File, page: InkPage): String? = runCatching {
        val bitmap = assets.renderPageBitmap(page, THUMBNAIL_WIDTH)
        val file = File(cacheDir, "material-thumb-${UUID.randomUUID()}.png")
        try {
            file.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            assets.importPageImage(android.net.Uri.fromFile(file)).assetPath
        } finally { bitmap.recycle(); file.delete() }
    }.getOrNull()

    private const val THUMBNAIL_WIDTH = 192
}
