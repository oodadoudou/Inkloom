@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package app.inkloom.document

import app.inkloom.brushpresetv5.BrushPresetAssets
import app.inkloom.model.ImportedBrush
import app.inkloom.importer.BrushGroupOperations
import app.inkloom.settings.AppSettingsBackupCodec
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class LibraryRestoreResult(
    val documents: List<InkDocument>,
    val folders: List<InkFolder>,
    val brushes: List<ImportedBrush>,
    val brushGroups: List<String>,
    val preferences: ByteArray? = null,
    val brushIdMappings: Map<String, String> = emptyMap(),
    val pageTemplates: PageTemplateLibrary = PageTemplateLibrary(),
    val skippedItems: List<String> = emptyList(),
    /** Materials with new IDs and their assets in place, for the caller to add to its material store. */
    val materials: List<Material> = emptyList(),
    /** Imported fonts and Sub view images, already added to this device's stores. */
    val fonts: Int = 0,
    val referenceImages: Int = 0,
)

class LibraryBackupIntegrityException(val issues: List<String>) : IllegalArgumentException(
    "Backup contains ${issues.size} damaged item(s): ${issues.take(3).joinToString("; ")}",
)

/**
 * A portable, versioned backup of the entire user library: notebooks, brushes, templates,
 * preferences, materials, imported fonts and Sub view images. Existing content is never
 * overwritten on restore: documents, folders, brush and material IDs are remapped into a dedicated
 * restored folder while immutable assets are content-addressed. Backups written before materials,
 * fonts and Sub view images were included restore unchanged.
 */
class LibraryBackupService(private val filesRoot: File) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        classDiscriminator = "type"
    }

    fun export(
        documents: List<InkDocument>,
        folders: List<InkFolder>,
        brushes: List<ImportedBrush>,
        output: OutputStream,
        brushGroups: List<String> = emptyList(),
        preferences: ByteArray? = null,
        pageTemplates: PageTemplateLibrary = PageTemplateLibrary(),
        materials: List<Material> = emptyList(),
        fonts: FontLibrary = FontLibrary(filesRoot),
        references: ReferenceImageStore = ReferenceImageStore(filesRoot),
    ) {
        require(documents.size <= MAX_DOCUMENTS) { "Library has too many documents to back up" }
        require(folders.size <= MAX_FOLDERS) { "Library has too many folders to back up" }
        require(brushes.size <= MAX_BRUSHES) { "Library has too many brushes to back up" }
        require(brushGroups.size <= MAX_BRUSH_GROUPS) { "Library has too many brush groups to back up" }
        require(preferences == null || preferences.size <= MAX_PREFERENCES_BYTES) { "Library preferences are too large to back up" }
        require(pageTemplates.customTemplates.size <= MAX_PAGE_TEMPLATES) { "Library has too many page templates to back up" }
        require(pageTemplates.customCovers.size <= MAX_PAGE_TEMPLATES) { "Library has too many covers to back up" }
        require(materials.size <= MAX_MATERIALS) { "Library has too many materials to back up" }
        val portableBrushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, brushes)
        val writer = PortableAssetWriter(filesRoot)
        fun document(path: String) = requireNotNull(writer.file(path, DOCUMENT_ASSETS))
        val portableBrushes = brushes.map { brush ->
            brush.copy(
                sourcePath = writer.file(brush.sourcePath, BRUSH_SOURCES),
                tipPreviewPath = writer.file(brush.tipPreviewPath, BRUSH_ASSETS),
                tipPreviewPaths = brush.tipPreviewPaths.mapNotNull { writer.file(it, BRUSH_ASSETS) },
                dualTipPreviewPaths = brush.dualTipPreviewPaths.mapNotNull { writer.file(it, BRUSH_ASSETS) },
                dualGrain = brush.dualGrain.copy(previewPath = writer.file(brush.dualGrainPreviewPath, BRUSH_ASSETS)),
                grainPreviewPath = writer.file(brush.grainPreviewPath, BRUSH_ASSETS),
                // Every image the preset points at (tips, dual tips, textures, Shape and Texture) goes with the brush.
                v5PresetJson = BrushPresetAssets.remappedEncoded(brush.v5PresetJson) { writer.file(it, BRUSH_ASSETS) },
            )
        }
        val portableDocuments = documents.map { document ->
            document.copy(coverImagePath = writer.file(document.coverImagePath, DOCUMENT_ASSETS),
                colorScratchPath = writer.file(document.colorScratchPath, DOCUMENT_ASSETS), pages = document.pages.map(writer::page))
        }
        val portablePageTemplates = pageTemplates.copy(
            customCovers = pageTemplates.customCovers.map { it.copy(assetPath = document(it.assetPath)) },
            customTemplates = pageTemplates.customTemplates.map { it.copy(background = PageAssetPaths.background(it.background, ::document)) },
        )
        val manifest = LibraryBackupManifest(
            engineVersion = ENGINE_VERSION,
            exportedAt = System.currentTimeMillis(),
            documents = portableDocuments,
            folders = folders,
            brushes = portableBrushes,
            brushGroups = portableBrushGroups,
            preferencesEntry = preferences?.let { PREFERENCES },
            pageTemplates = portablePageTemplates,
            materials = materials.map { it.mapAssets(::document, writer::page) },
            fonts = LibraryFileBackup.fonts(fonts, writer),
            references = LibraryFileBackup.references(references, writer),
            fontLists = FontLists(filesRoot).list(),
            fontFavorites = FontFavorites(filesRoot).list(),
        )
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(json.encodeToString(manifest).encodeToByteArray())
            zip.closeEntry()
            preferences?.let { bytes ->
                zip.putNextEntry(ZipEntry(PREFERENCES))
                zip.write(bytes)
                zip.closeEntry()
            }
            writer.writeTo(zip)
        }
    }

    fun restore(input: InputStream, recoverIntactItems: Boolean = false): LibraryRestoreResult {
        filesRoot.mkdirs()
        val staging = File(filesRoot, ".library-backup-import-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val whole = PortableArchive.extractUntilCut(input, staging, MAX_ENTRIES, MAX_EXPANDED_BYTES, ::allowedEntry)
            val manifestFile = File(staging, MANIFEST)
            require(manifestFile.isFile && manifestFile.length() <= MAX_MANIFEST_BYTES) {
                if (whole) "Backup has no valid manifest" else damagedFileMessage("backup")
            }
            val decoded = json.decodeFromString<LibraryBackupManifest>(manifestFile.readText())
            checkLimits(decoded)
            val reader = PortableAssetReader(staging, filesRoot)
            // A cut-off backup (an interrupted copy) still holds what came before the cut: the items it reaches are recoverable.
            val issues = if (whole) mutableListOf() else mutableListOf("The backup file is cut off; items stored after the cut are missing")
            // Preflight the entire referenced closure before anything is published into the library.
            val manifest = verified(decoded, reader, staging, issues, recoverIntactItems)
            return restored(manifest, reader, staging, issues)
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun checkLimits(manifest: LibraryBackupManifest) {
        require(manifest.formatVersion == FORMAT_VERSION) { "Backup version ${manifest.formatVersion} is not supported" }
        require(manifest.engineVersion == ENGINE_VERSION) { "Backup engine version ${manifest.engineVersion} is not supported" }
        require(manifest.pageTemplates.customCovers.size <= MAX_PAGE_TEMPLATES) { "Backup has too many covers" }
        require(manifest.documents.size <= MAX_DOCUMENTS && manifest.folders.size <= MAX_FOLDERS && manifest.brushes.size <= MAX_BRUSHES &&
            manifest.brushGroups.size <= MAX_BRUSH_GROUPS && manifest.pageTemplates.customTemplates.size <= MAX_PAGE_TEMPLATES &&
            manifest.materials.size <= MAX_MATERIALS && manifest.fonts.size <= MAX_FONTS && manifest.references.size <= MAX_REFERENCES
        ) { "Backup manifest exceeds library limits" }
    }

    /** The manifest with only intact items, or a failure naming every damaged one unless [recover] is set. */
    private fun verified(manifest: LibraryBackupManifest, reader: PortableAssetReader, staging: File, issues: MutableList<String>, recover: Boolean): LibraryBackupManifest {
        fun <T> validItems(items: List<T>, describe: (T) -> String, verify: (T) -> Unit): List<T> = items.filter { item ->
            val failure = try { verify(item); null } catch (error: Exception) { error }
            if (failure != null) issues += "${describe(item)}: ${failure.message ?: "damaged asset"}"
            failure == null
        }
        val validBrushes = validItems(manifest.brushes, { "Brush ${it.name}" }) { brush ->
            reader.verify(brush.sourcePath, BRUSH_SOURCES)
            reader.verify(brush.tipPreviewPath, BRUSH_ASSETS)
            brush.tipPreviewPaths.forEach { reader.verify(it, BRUSH_ASSETS) }
            brush.dualTipPreviewPaths.forEach { reader.verify(it, BRUSH_ASSETS) }
            reader.verify(brush.dualGrainPreviewPath, BRUSH_ASSETS)
            reader.verify(brush.grainPreviewPath, BRUSH_ASSETS)
            BrushPresetAssets.paths(brush.v5PresetJson).forEach { reader.verify(it, BRUSH_ASSETS) }
        }
        val validDocuments = validItems(manifest.documents, { "Notebook ${it.title}" }) { document ->
            reader.verify(document.coverImagePath, DOCUMENT_ASSETS)
            reader.verify(document.colorScratchPath, DOCUMENT_ASSETS)
            document.pages.forEach(reader::verifyPage)
        }
        val validCovers = validItems(manifest.pageTemplates.customCovers, { "Cover ${it.name}" }) { reader.verify(it.assetPath, DOCUMENT_ASSETS) }
        val validTemplates = validItems(manifest.pageTemplates.customTemplates, { "Paper ${it.name}" }) { template ->
            PageAssetPaths.background(template.background) { reader.verify(it, DOCUMENT_ASSETS); it }
        }
        val validMaterials = validItems(manifest.materials, { "Material ${it.name}" }) { MaterialAssets.verify(it, reader) }
        val validFonts = validItems(manifest.fonts, { "Font ${it.name}" }) { reader.verify(it.file, LibraryFileBackup.FONTS) }
        val validReferences = validItems(manifest.references, { "Sub view image ${it.name}" }) { reader.verify(it.file, LibraryFileBackup.REFERENCES) }
        val validPreferences = manifest.preferencesEntry?.let { entry ->
            val failure = runCatching {
                require(entry == PREFERENCES) { "Backup preferences entry is invalid" }
                require(File(staging, entry).isFile && File(staging, entry).length() in 1..MAX_PREFERENCES_BYTES.toLong()) { "Backup has no valid preferences" }
                require(AppSettingsBackupCodec.decode(File(staging, entry).readBytes()).isSuccess) { "Backup preferences are damaged" }
            }.exceptionOrNull()
            if (failure != null) issues += "Settings: ${failure.message ?: "damaged preferences"}"
            if (failure == null) entry else null
        }
        if (issues.isNotEmpty() && !recover) throw LibraryBackupIntegrityException(issues.toList())
        if (!recover) return manifest
        require(validDocuments.isNotEmpty() || validBrushes.isNotEmpty() || validCovers.isNotEmpty() || validTemplates.isNotEmpty() ||
            validMaterials.isNotEmpty() || validFonts.isNotEmpty() || validReferences.isNotEmpty()) {
            "Backup has no intact notebooks, brushes, covers, paper templates or materials to recover"
        }
        return manifest.copy(
            documents = validDocuments, brushes = validBrushes,
            pageTemplates = manifest.pageTemplates.copy(customCovers = validCovers, customTemplates = validTemplates),
            preferencesEntry = validPreferences, materials = validMaterials, fonts = validFonts, references = validReferences,
        )
    }

    private fun restored(manifest: LibraryBackupManifest, reader: PortableAssetReader, staging: File, issues: MutableList<String>): LibraryRestoreResult {
        fun document(path: String) = requireNotNull(reader.retained(path, DOCUMENT_ASSETS))
        val fontIds = LibraryFileBackup.restoreFonts(manifest.fonts, reader, FontLibrary(filesRoot), issues)
        val references = LibraryFileBackup.restoreReferences(manifest.references, reader, ReferenceImageStore(filesRoot), issues)
        // The font lists and favourites, with imported fonts as they are in this library.
        runCatching {
            FontLists(filesRoot).merge(manifest.fontLists.map { it.copy(entries = LibraryFileBackup.remapFontEntries(it.entries, fontIds)) })
            FontFavorites(filesRoot).merge(LibraryFileBackup.remapFontEntries(manifest.fontFavorites, fontIds))
        }.onFailure { issues += "Font lists: ${it.message ?: "could not be added"}" }
        val now = System.currentTimeMillis()
        val rootFolder = InkFolder(name = "Restored backup")
        val folderIds = manifest.folders.associate { it.id to UUID.randomUUID().toString() }
        val documentIds = manifest.documents.associate { it.id to UUID.randomUUID().toString() }
        val trashBatches = (manifest.folders.mapNotNull { it.trashBatchId } + manifest.documents.mapNotNull { it.folderTrashBatchId }).distinct().associateWith { UUID.randomUUID().toString() }
        val restoredFolders = listOf(rootFolder) + manifest.folders.map { folder ->
            folder.copy(id = folderIds.getValue(folder.id), trashBatchId = folder.trashBatchId?.let(trashBatches::get),
                parentId = folder.parentId?.let(folderIds::get) ?: rootFolder.id)
        }
        val brushIds = manifest.brushes.associate { it.id to UUID.randomUUID().toString() }
        val restoredBrushes = manifest.brushes.map { brush ->
            brush.copy(
                id = brushIds.getValue(brush.id),
                sourcePath = reader.retained(brush.sourcePath, BRUSH_SOURCES),
                tipPreviewPath = reader.retained(brush.tipPreviewPath, BRUSH_ASSETS),
                tipPreviewPaths = brush.tipPreviewPaths.mapNotNull { reader.retained(it, BRUSH_ASSETS) },
                dualTipPreviewPaths = brush.dualTipPreviewPaths.mapNotNull { reader.retained(it, BRUSH_ASSETS) },
                dualGrain = brush.dualGrain.copy(previewPath = reader.retained(brush.dualGrainPreviewPath, BRUSH_ASSETS)),
                grainPreviewPath = reader.retained(brush.grainPreviewPath, BRUSH_ASSETS),
                v5PresetJson = BrushPresetAssets.remappedEncoded(brush.v5PresetJson) { reader.retained(it, BRUSH_ASSETS) },
            )
        }
        val restoredDocuments = manifest.documents.map { document ->
            document.copy(
                id = documentIds.getValue(document.id),
                coverImagePath = reader.retained(document.coverImagePath, DOCUMENT_ASSETS),
                colorScratchPath = reader.retained(document.colorScratchPath, DOCUMENT_ASSETS),
                folderId = document.folderId?.let(folderIds::get) ?: rootFolder.id,
                createdAt = now,
                updatedAt = now,
                folderTrashBatchId = document.folderTrashBatchId?.let(trashBatches::get),
                pages = document.pages.map { LibraryFileBackup.remapFonts(reader.restorePage(it), fontIds) },
            )
        }
        val restoredMaterials = manifest.materials.map { material ->
            MaterialAssets.restore(material, reader).let { restored ->
                restored.copy(id = UUID.randomUUID().toString(), elements = LibraryFileBackup.remapFonts(restored.elements, fontIds),
                    page = restored.page?.let { LibraryFileBackup.remapFonts(it, fontIds) })
            }
        }
        val restoredPageTemplates = restoredTemplates(manifest, documentIds, ::document)
        val restoredBrushGroups = BrushGroupOperations.reconcileRegisteredGroups(manifest.brushGroups, restoredBrushes)
        val restoredPreferences = manifest.preferencesEntry?.let { entry ->
            require(entry == PREFERENCES) { "Backup preferences entry is invalid" }
            val file = File(staging, entry)
            require(file.isFile && file.length() in 1..MAX_PREFERENCES_BYTES.toLong()) { "Backup has no valid preferences" }
            file.readBytes()
        }
        return LibraryRestoreResult(restoredDocuments, restoredFolders, restoredBrushes, restoredBrushGroups, restoredPreferences, brushIds,
            restoredPageTemplates, issues.toList(), restoredMaterials, fontIds.size, references)
    }

    private fun restoredTemplates(manifest: LibraryBackupManifest, documentIds: Map<String, String>, document: (String) -> String): PageTemplateLibrary {
        val templateIds = manifest.pageTemplates.customTemplates.associate { it.id to UUID.randomUUID().toString() }
        fun restoredTemplateId(id: String): String? = if (PageTemplateCatalog.isBuiltIn(id)) id else templateIds[id]
        return PageTemplateLibrary(
            customCovers = manifest.pageTemplates.customCovers.map { it.copy(id = UUID.randomUUID().toString(), assetPath = document(it.assetPath)) },
            customTemplates = manifest.pageTemplates.customTemplates.map { template ->
                template.copy(id = templateIds.getValue(template.id), background = PageAssetPaths.background(template.background, document))
            },
            favoriteIds = manifest.pageTemplates.favoriteIds.mapNotNullTo(linkedSetOf(), ::restoredTemplateId),
            notebookDefaults = manifest.pageTemplates.notebookDefaults.mapNotNull { (documentId, templateId) ->
                val restoredDocumentId = documentIds[documentId] ?: return@mapNotNull null
                val restoredTemplateId = restoredTemplateId(templateId) ?: return@mapNotNull null
                restoredDocumentId to restoredTemplateId
            }.toMap(),
            notebookPaperColors = manifest.pageTemplates.notebookPaperColors.mapNotNull { (documentId, color) ->
                documentIds[documentId]?.let { it to color }
            }.toMap(),
        )
    }

    private fun allowedEntry(path: String): Boolean = path == MANIFEST || path == PREFERENCES ||
        listOf(DOCUMENT_ASSETS, BRUSH_ASSETS, BRUSH_SOURCES, LibraryFileBackup.FONTS, LibraryFileBackup.REFERENCES).any { path.startsWith("$it/") }

    @Serializable
    private data class LibraryBackupManifest(
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val formatVersion: Int = FORMAT_VERSION,
        val engineVersion: Int = 1,
        val exportedAt: Long,
        val documents: List<InkDocument>,
        val folders: List<InkFolder>,
        val brushes: List<ImportedBrush>,
        val brushGroups: List<String> = emptyList(),
        val preferencesEntry: String? = null,
        val pageTemplates: PageTemplateLibrary = PageTemplateLibrary(),
        // Added after format 5 was released; older backups simply have none.
        val materials: List<Material> = emptyList(),
        val fonts: List<ImportedFont> = emptyList(),
        val references: List<ReferenceImage> = emptyList(),
        val fontLists: List<FontList> = emptyList(),
        val fontFavorites: List<String> = emptyList(),
    )

    private companion object {
        const val FORMAT_VERSION = 5
        const val ENGINE_VERSION = 5
        const val MANIFEST = "manifest.json"
        const val PREFERENCES = "preferences.json"
        const val DOCUMENT_ASSETS = PortableArchive.DOCUMENT_ASSETS
        const val BRUSH_ASSETS = "brush-assets"
        const val BRUSH_SOURCES = "brush-sources"
        const val MAX_DOCUMENTS = 10_000
        const val MAX_FOLDERS = 10_000
        const val MAX_BRUSHES = 20_000
        const val MAX_BRUSH_GROUPS = 20_000
        const val MAX_PAGE_TEMPLATES = 200
        const val MAX_MATERIALS = 10_000
        const val MAX_FONTS = 1_000
        const val MAX_REFERENCES = 1_000
        const val MAX_PREFERENCES_BYTES = AppSettingsBackupCodec.MAX_BYTES
        const val MAX_ENTRIES = 50_000
        const val MAX_MANIFEST_BYTES = 128L * 1024 * 1024
        const val MAX_EXPANDED_BYTES = PortableArchive.MAX_EXPANDED_BYTES
    }
}
