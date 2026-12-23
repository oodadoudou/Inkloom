package app.inkloom.ui

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.inkloom.document.*
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.DrawingColorStore
import app.inkloom.engine.v5.selection.DocumentSelectionRuntime
import app.inkloom.engine.v5.storage.RecoveryJournalEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

data class LibraryUiState(
    val documents: List<InkDocument> = emptyList(),
    val folders: List<InkFolder> = emptyList(),
    val selectedDocumentId: String? = null,
    val selectedPageId: String? = null,
    val recoveredOperations: Int = 0,
    val pdfIndexingDocumentIds: Set<String> = emptySet(),
    val imageOcrPageIds: Set<String> = emptySet(),
    val textRecognitionDocumentIds: Set<String> = emptySet(),
    val migratingLegacyFills: Boolean = false,
    val legacyFillMigrationError: String? = null,
    /** A notebook's file could not be read (damaged, or from a newer Inkloom): it is kept as it is, and the library says so once. */
    val unreadableNotice: Boolean = false,
    /** How many notebooks' files cannot be read now. */
    val unreadableCount: Int = 0,
)

data class PdfImportProgress(
    val completed: Int,
    val total: Int,
    val committing: Boolean = false,
    val addingPages: Boolean = false,
    val fileIndex: Int = 1,
    val fileCount: Int = 1,
    /** A layered file or an Inkloom package rather than a PDF. */
    val file: Boolean = false,
    /** A new canvas made from an image; [completed] of [total] bands are written. */
    val image: Boolean = false,
)

/** Width the ink is rendered at for the handwriting search index. */
private const val HANDWRITING_OCR_WIDTH = 1600
/** How long the ink on a page stays still before it is indexed for search. */
private const val HANDWRITING_INDEX_DELAY_MS = 6_000L

class InkloomViewModel(application: Application) : AndroidViewModel(application) {
    // Page edits (every pen-up) go to the journal at once and into the notebook's checkpoint in the
    // background once the ink has settled for a moment.
    private val store = FileDocumentStore(application.filesDir, checkpointDelayMillis = 3_000L)
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val indexFile = File(application.filesDir, "library.json")
    private val backupService = LibraryBackupService(application.filesDir)
    private val pageTemplateStore = PageTemplateStore(application.filesDir)
    private val notebookResumeStore = NotebookResumeStore(application)
    private val unreadableNotice = app.inkloom.document.UnreadableNoticeStore(application)
    val assets = DocumentAssetService(application)
    internal val automation = DocumentAutomation(application, store, assets, viewModelScope)
    val selectionRuntime = DocumentSelectionRuntime()
    private val textRecognition = OnDeviceTextRecognitionService(application)
    /** Export settings waiting for the file picker; see [RetainedStates]. */
    internal val retained = RetainedStates()
    private val mutableState = MutableStateFlow(LibraryUiState())
    val state = mutableState.asStateFlow()
    private val mutablePageTemplates = MutableStateFlow(pageTemplateStore.load())
    val pageTemplates = mutablePageTemplates.asStateFlow()
    private val mutablePdfImportProgress = MutableStateFlow<PdfImportProgress?>(null)
    val pdfImportProgress = mutablePdfImportProgress.asStateFlow()
    private var pdfImportJob: Job? = null
    private val pendingPdfIndexDocumentIds = mutableSetOf<String>()
    private var assetGarbageCollectionJob: Job? = null

    override fun onCleared() {
        // Page edits are already durable in the journal; the next start checkpoints them, so
        // leaving the editor never waits for a pending checkpoint.
        store.close()
        selectionRuntime.clear()
        super.onCleared()
    }

    private val inspectedDocumentUpgrades = mutableSetOf<String>()
    private val pendingDocumentUpgrades = mutableSetOf<String>()
    private val documentUpgradeErrors = mutableMapOf<String, String>()

    init {
        // A new or emptied Library stays empty: sample notebooks would return after the user deleted them.
        val recovered = store.recover()
        refresh(recovered)
        scheduleAssetGarbageCollection(delayMillis = 0L)
    }

    fun createNote(
        title: String = "Untitled Note",
        coverStyle: CoverStyle = CoverStyle.BLACK,
        templateId: String = PageTemplateCatalog.blank.id,
        paperColorArgb: Long = PaperColorCatalog.WHITE,
    ): InkDocument = createNoteDocument(title, coverStyle, null, templateId, paperColorArgb)

    fun importNotebookCover(uri: Uri, name: String, crop: PageCrop): NotebookCoverTemplate {
        val cover = NotebookCoverTemplate(name = name.trim().ifBlank { "Cover" }.take(80), assetPath = assets.importCoverImage(uri, crop))
        mutablePageTemplates.value = pageTemplateStore.addCover(cover)
        return cover
    }

    fun deleteNotebookCover(id: String) {
        mutablePageTemplates.value = pageTemplateStore.deleteCover(id)
        scheduleAssetGarbageCollection()
    }

    fun changeNotebookCover(documentId: String, style: CoverStyle, coverId: String?): Boolean {
        val path = if (style == CoverStyle.CUSTOM_IMAGE) {
            val cover = mutablePageTemplates.value.customCovers.firstOrNull { it.id == coverId }
            // A cover deleted from the list still dresses the file that wears it, so Apply keeps it.
            (cover?.assetPath ?: store.get(documentId)?.coverImagePath?.takeIf { coverId == null })?.takeIf { File(it).isFile } ?: return false
        } else null
        if (store.get(documentId) == null) return false
        update(documentId) { document ->
            document.copy(coverStyle = style, coverArgb = NotebookCoverCatalog.defaultArgb(style),
                coverImagePath = path, updatedAt = System.currentTimeMillis())
        }
        scheduleAssetGarbageCollection()
        return true
    }

    /**
     * The colour scratch pad kept with [documentId]: each save is an asset the document refers to, so
     * the pad is copied, backed up and exported with the file. Loads and saves run on the pad's writer thread.
     */
    internal fun colorScratchStore(documentId: String): MixingBoardStore = object : MixingBoardStore {
        override fun load(width: Int, height: Int): IntArray? {
            val file = store.get(documentId)?.colorScratchPath?.let(::File)?.takeIf(File::isFile) ?: return null
            // A pad of another size, from an earlier version, starts over.
            return app.inkloom.document.ColorScratchCodec.decode(file.readBytes(), width, height)
        }
        override fun save(width: Int, height: Int, pixels: IntArray) {
            val path = assets.saveColorScratch(app.inkloom.document.ColorScratchCodec.encode(width, height, pixels))
            viewModelScope.launch {
                try {
                    // The pad is not an edit of the file: it keeps its place in the recent list.
                    update(documentId) { it.copy(colorScratchPath = path) }
                    scheduleAssetGarbageCollection()
                } finally { assets.releaseAssetReservation(path) }
            }
        }
    }

    fun createNoteUsingCover(title: String, coverId: String, templateId: String, paperColorArgb: Long): InkDocument {
        val cover = requireNotNull(pageTemplateStore.load().customCovers.firstOrNull { it.id == coverId }) { "Cover no longer exists" }
        require(java.io.File(cover.assetPath).isFile) { "Cover image is missing" }
        return createNoteDocument(title, CoverStyle.CUSTOM_IMAGE, cover.assetPath, templateId, paperColorArgb)
    }

    private fun createNoteDocument(
        title: String,
        coverStyle: CoverStyle,
        coverImagePath: String?,
        templateId: String,
        paperColorArgb: Long,
    ): InkDocument {
        val baseTemplate = mutablePageTemplates.value.template(templateId) ?: PageTemplateCatalog.blank
        val template = PageTemplateOperations.withPaperColor(baseTemplate, paperColorArgb)
        val document = InkDocument(
            title = title.trim().ifBlank { "Untitled Note" },
            coverStyle = coverStyle,
            coverArgb = NotebookCoverCatalog.defaultArgb(coverStyle),
            coverImagePath = coverImagePath,
            pages = listOf(PageTemplateOperations.newPage(template, "Page 1")),
            webtoon = baseTemplate.id == PageTemplateCatalog.WEBTOON_ID,
        )
        store.save(document)
        mutablePageTemplates.value = pageTemplateStore.setNotebookDefault(document.id, baseTemplate.id)
        mutablePageTemplates.value = pageTemplateStore.setNotebookPaperColor(
            document.id,
            (template.background as? PageBackground.Paper)?.colorArgb,
        )
        refresh()
        select(document.id)
        return document
    }
    fun importPdfAsync(uri: Uri, title: String, onComplete: (Result<InkDocument>) -> Unit) {
        if (pdfImportJob?.isActive == true) {
            onComplete(Result.failure(IllegalStateException("A PDF import is already running")))
            return
        }
        mutablePdfImportProgress.value = PdfImportProgress(0, 0)
        pdfImportJob = viewModelScope.launch {
            val result = try {
                val document = withContext(Dispatchers.IO) {
                    val running = coroutineContext
                    assets.importPdf(uri, title, indexText = false,
                        onProgress = { completed, total -> mutablePdfImportProgress.value = PdfImportProgress(completed, total) },
                        checkCancelled = { running.ensureActive() })
                }
                coroutineContext.ensureActive()
                mutablePdfImportProgress.value = PdfImportProgress(document.pages.size, document.pages.size, committing = true)
                withContext(Dispatchers.IO + NonCancellable) { store.save(document) }
                Result.success(document)
            } catch (failure: Throwable) { Result.failure(failure) }
            mutablePdfImportProgress.value = null
            result.onSuccess { document -> refresh(); select(document.id); indexPdfText(document.id) }
            onComplete(result)
            pdfImportJob = null
        }
    }
    fun cancelPdfImport() { if (mutablePdfImportProgress.value?.committing != true) pdfImportJob?.cancel(CancellationException("PDF import cancelled")) }
    fun importArtworkAsync(uri: Uri, title: String, onWarning: (app.inkloom.document.ImportWarning) -> Unit = {},
        onComplete: (Result<InkDocument>) -> Unit) {
        var warning: app.inkloom.document.ImportWarning? = null
        importFileAsync({ checkCancelled -> assets.importArtwork(uri, title, { warning = it }, checkCancelled) },
            { result -> onComplete(result); if (result.isSuccess) warning?.let(onWarning) })
    }

    /** An Inkloom package, read off the main thread. */
    fun importBundleAsync(uri: Uri, onComplete: (Result<InkDocument>) -> Unit) =
        importFileAsync({ checkCancelled -> assets.importBundle(uri, checkCancelled) }, onComplete)

    /** Reads one file into a new document in the background; a cancelled import reports nothing. */
    private fun importFileAsync(read: (checkCancelled: () -> Unit) -> InkDocument, onComplete: (Result<InkDocument>) -> Unit) {
        if (pdfImportJob?.isActive == true) return
        mutablePdfImportProgress.value = PdfImportProgress(0, 0, file = true)
        pdfImportJob = viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) {
                val running = coroutineContext
                val document = read { running.ensureActive() }
                running.ensureActive()
                mutablePdfImportProgress.value = PdfImportProgress(0, 0, committing = true, file = true)
                withContext(NonCancellable) { store.save(document) }
                document
            } }
            mutablePdfImportProgress.value = null
            pdfImportJob = null
            if (result.exceptionOrNull() is CancellationException) { scheduleAssetGarbageCollection(); return@launch }
            result.getOrNull()?.let { refresh(); select(it.id) }
            onComplete(result)
        }
    }

    fun importImage(uri: Uri, title: String) = assets.importImage(uri, title).also { store.save(it); refresh(); select(it.id) }
    fun appendFilesAsync(documentId: String, files: List<Pair<Uri, String>>, onComplete: (Result<Int>) -> Unit) {
        if (files.isEmpty()) return
        if (pdfImportJob?.isActive == true) {
            onComplete(Result.failure(IllegalStateException("Another document import is already running")))
            return
        }
        if (store.get(documentId)?.takeIf { it.trashedAt == null } == null) {
            onComplete(Result.failure(IllegalStateException("The target notebook is unavailable")))
            return
        }
        mutablePdfImportProgress.value = PdfImportProgress(0, 0, addingPages = true)
        pdfImportJob = viewModelScope.launch {
            val result = try {
                val pages = withContext(Dispatchers.IO) {
                    val running = coroutineContext
                    buildList {
                        files.forEachIndexed { index, (uri, name) ->
                            running.ensureActive()
                            mutablePdfImportProgress.value = PdfImportProgress(0, 0, addingPages = true, fileIndex = index + 1, fileCount = files.size)
                            addAll(assets.importAdditionalPages(uri, name,
                                onProgress = { completed, total -> mutablePdfImportProgress.value = PdfImportProgress(completed, total, addingPages = true, fileIndex = index + 1, fileCount = files.size) },
                                checkCancelled = { running.ensureActive() }))
                        }
                    }
                }
                coroutineContext.ensureActive()
                mutablePdfImportProgress.value = PdfImportProgress(pages.size, pages.size, committing = true, addingPages = true)
                withContext(Dispatchers.IO + NonCancellable) {
                    store.exclusive {
                        val latest = store.get(documentId)?.takeIf { it.trashedAt == null }
                            ?: error("The target notebook is unavailable")
                        store.save(AppendImportedPages.apply(latest, pages))
                    }
                }
                Result.success(pages.first().id to pages.size)
            } catch (failure: Throwable) { Result.failure(failure) }
            mutablePdfImportProgress.value = null
            result.onSuccess { (firstPageId, count) ->
                refresh()
                if (mutableState.value.selectedDocumentId == documentId) selectPage(firstPageId)
                indexPdfText(documentId)
                onComplete(Result.success(count))
            }.onFailure { failure ->
                scheduleAssetGarbageCollection()
                onComplete(Result.failure(failure))
            }
            pdfImportJob = null
        }
    }
    fun insertImage(uri: Uri) {
        val documentId = mutableState.value.selectedDocumentId ?: return
        val pageId = mutableState.value.selectedPageId ?: return
        val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return
        addElement(documentId, pageId, PageCropTransform.unproject(assets.importPageImage(uri).copy(layerId = app.inkloom.document.LayerDeletion.defaultLayerId(page)), page.crop))
    }
    val fileObjects by lazy { app.inkloom.document.FileObjects(getApplication(), assets) }


    // The material palette: registered pictures, templates, animation, frames, balloons, text, tones and brush tips.
    internal val materialLibrary = MaterialLibraryController(application, assets, viewModelScope) { scheduleAssetGarbageCollection() }
    val materialShelf = materialLibrary.shelf

    private fun openPage(documentId: String, pageId: String) = store.get(documentId)?.pages?.firstOrNull { it.id == pageId }

    fun registerLayerAsMaterial(documentId: String, pageId: String, layerId: String, name: String, onDone: (String?) -> Unit) {
        val page = openPage(documentId, pageId) ?: return onDone("The page is no longer open")
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) {
                app.inkloom.document.MaterialImages.register(assets, getApplication<Application>().cacheDir, page, layerId, name)
            } }.onSuccess { materialLibrary.add(it); onDone(null) }.onFailure { onDone(it.message ?: "Could not register the layer") }
        }
    }

    fun registerPageAsTemplate(documentId: String, pageId: String, name: String) {
        val page = openPage(documentId, pageId) ?: return
        materialLibrary.add(app.inkloom.document.Material(name = name, kind = app.inkloom.document.MaterialKind.TEMPLATE, page = page))
    }

    /** ED-22: Register material > Animation: the animation folder and its cels. */
    fun registerAnimationMaterial(documentId: String, pageId: String, folderId: String, name: String): String? {
        val page = openPage(documentId, pageId) ?: return "The page is no longer open"
        val template = runCatching { app.inkloom.document.AnimationEdits.subtree(page, folderId) }.getOrElse { return it.message }
        materialLibrary.add(app.inkloom.document.Material(name = name, kind = app.inkloom.document.MaterialKind.ANIMATION, page = template))
        return null
    }

    /** The frame border material: the frames of a frame folder, without its layers. */
    fun registerFrameMaterial(documentId: String, pageId: String, folderId: String, name: String): String? {
        val page = openPage(documentId, pageId) ?: return "The page is no longer open"
        val folder = page.layers.firstOrNull { it.id == folderId && it.frame != null } ?: return "Choose a frame border folder"
        materialLibrary.add(app.inkloom.document.FrameTemplates.register(name, folder, page.width))
        return null
    }

    /** The balloon and text materials: the balloons, text and other objects on the layer. */
    fun registerObjectsMaterial(documentId: String, pageId: String, layerId: String, name: String): String? {
        val page = openPage(documentId, pageId) ?: return "The page is no longer open"
        val material = runCatching { app.inkloom.document.MaterialPlacement.registerObjects(page, layerId, name) }.getOrElse { return it.message }
        materialLibrary.add(material, preview = app.inkloom.document.InkPage(width = page.width, height = page.height,
            layers = app.inkloom.document.defaultInkLayers(), elements = material.elements.map { app.inkloom.document.MaterialStore.withLayer(it, app.inkloom.document.LayerIds.INK) }))
        return null
    }

    /** The tone materials: the setting of a fill, gradient, tone or effect-line layer. */
    fun registerToneMaterial(documentId: String, pageId: String, layerId: String, name: String): String? {
        val page = openPage(documentId, pageId) ?: return "The page is no longer open"
        val generator = page.layers.firstOrNull { it.id == layerId }?.generator ?: return "Choose a fill, gradient or tone layer"
        materialLibrary.add(app.inkloom.document.Material(name = name, kind = app.inkloom.document.MaterialKind.TONE, generator = generator))
        return null
    }

    /** A picture or object material goes on a new layer in the middle of the visible page; an animation material's folder above the layers. */
    fun placeMaterial(materialId: String, layerId: String? = null) {
        val material = materialLibrary.find(materialId) ?: return
        val documentId = mutableState.value.selectedDocumentId ?: return
        val pageId = mutableState.value.selectedPageId ?: return
        updatePage(documentId, pageId) { page -> MaterialPlacementEdits.plain(page, material, layerId = layerId) ?: page }
    }

    /**
     * A frame or tone material: frames become a frame folder and tones a new layer, both rendered off the main thread.
     * With [asLayer], an image material becomes an image material layer (the material layer) instead.
     */
    internal fun placePreparedMaterial(materialId: String, layerId: String, names: MaterialPlacementNames, asLayer: Boolean = false, onDone: (String?) -> Unit) {
        val material = materialLibrary.find(materialId) ?: return
        val documentId = mutableState.value.selectedDocumentId ?: return
        val pageId = mutableState.value.selectedPageId ?: return
        val page = openPage(documentId, pageId) ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.Default) {
                if (asLayer) MaterialPlacementEdits.imageLayer(assets, page, material, layerId) else MaterialPlacementEdits.prepared(assets, page, material, layerId, names)
            } }
                .onSuccess { prepared ->
                    prepared.use { updatePage(documentId, pageId) { current -> if (current == page) it.edit.after else current } }
                    onDone(null)
                }.onFailure { onDone(it.message ?: "Could not place the material") }
        }
    }

    /** A new page after the current one, made from a template material. */
    fun addPageFromTemplate(documentId: String, materialId: String) {
        val template = materialLibrary.find(materialId)?.page ?: return
        val currentId = mutableState.value.selectedPageId
        var added: String? = null
        update(documentId) { document ->
            val page = app.inkloom.document.MaterialStore.pageFromTemplate(template, "Page ${document.pages.size + 1}").also { added = it.id }
            val index = document.pages.indexOfFirst { it.id == currentId }.let { if (it < 0) document.pages.size else it + 1 }
            document.copy(pages = document.pages.toMutableList().apply { add(index, page) }, updatedAt = System.currentTimeMillis())
        }
        added?.let { selectPage(it) }
    }

    fun deleteMaterial(materialId: String) = materialLibrary.delete(materialId)

    /** Create file object: the linked image goes on a new layer named after its file. */
    fun insertFileObject(uri: Uri, onFailure: (String) -> Unit = {}) {
        val documentId = mutableState.value.selectedDocumentId ?: return
        val pageId = mutableState.value.selectedPageId ?: return
        // A .clip, Photoshop or Inkloom file is opened and drawn first, which can take a moment.
        viewModelScope.launch {
            val placed = runCatching { withContext(Dispatchers.IO) { fileObjects.place(uri) } }
                .getOrElse { return@launch onFailure(it.message ?: "The file could not be read") }
            placeFileObject(documentId, pageId, placed)
        }
    }

    private fun placeFileObject(documentId: String, pageId: String, placed: PageElement.Image) {
        updatePage(documentId, pageId) { page ->
            val layer = InkLayer(name = placed.source?.name?.substringBeforeLast('.')?.ifBlank { null } ?: "File object")
            page.copy(layers = page.layers + layer,
                elements = page.elements + (PageCropTransform.unproject(placed, page.crop) as PageElement.Image).copy(layerId = layer.id))
        }
    }

    /**
     * File > Import > Pattern from image: the picture as a tiling image material layer above
     * [layerId], at its own pixel size, in one step.
     */
    fun importPattern(uri: Uri, layerId: String?, name: String, onDone: (String?) -> Unit) {
        val documentId = mutableState.value.selectedDocumentId ?: return
        val pageId = mutableState.value.selectedPageId ?: return
        val page = openPage(documentId, pageId) ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val path = assets.importPageImage(uri).assetPath
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(path, bounds)
                val target = layerId?.takeIf { id -> page.layers.any { it.id == id } } ?: page.layers.lastOrNull()?.id ?: error("Choose a layer first")
                val generator = LayerGenerator.ImageMaterial.placed(path, bounds.outWidth, bounds.outHeight, page.width)
                    .copy(scale = 1f, tiling = ImageTiling.BOTH)
                GeneratedLayerEdits.create(assets, page, target, generator, name, null)
            } }.onSuccess { prepared ->
                prepared.use { updatePage(documentId, pageId) { current -> if (current == page) it.edit.after else current } }
                onDone(null)
            }.onFailure { onDone(it.message ?: "Could not read the image") }
        }
    }

    /** File > Import > Audio and New animation layer > Audio: [uri]'s sound as a new audio track from the current frame. */
    fun importAudio(uri: Uri, name: String, onDone: (String?) -> Unit) {
        val documentId = mutableState.value.selectedDocumentId ?: return
        val pageId = mutableState.value.selectedPageId ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val path = assets.importMediaAsset(uri, uri.lastPathSegment?.substringAfterLast('.', "audio")?.take(5) ?: "audio")
                path to app.inkloom.document.AudioMix.durationMs(path)
            } }.onSuccess { (path, duration) ->
                updatePage(documentId, pageId) { page -> app.inkloom.document.MediaImports.addAudio(page,
                    app.inkloom.document.AudioClip(name = name, assetPath = path, sourceMs = duration, startFrame = app.inkloom.document.AnimationFrames.current(page))) }
                onDone(null)
            }.onFailure { onDone(it.message ?: "Could not read the sound") }
        }
    }

    /** File > Import > Movie: a movie layer above [layerId], its frames decoded as the timeline shows them. */
    fun importMovie(uri: Uri, name: String, layerId: String?, onDone: (String?) -> Unit) {
        val documentId = mutableState.value.selectedDocumentId ?: return
        val pageId = mutableState.value.selectedPageId ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val path = assets.importMediaAsset(uri, "mp4")
                val info = app.inkloom.document.MovieFrames.info(path)
                val poster = assets.importPageImage(Uri.fromFile(app.inkloom.document.MovieFrames.frameFile(assets.mediaCacheDirectory, path, 0L))).assetPath
                Triple(path, info, poster)
            } }.onSuccess { (path, info, poster) ->
                updatePage(documentId, pageId) { page ->
                    val movie = app.inkloom.document.MovieSource(path, info.durationMs, startFrame = app.inkloom.document.AnimationFrames.current(page))
                    app.inkloom.document.MediaImports.addMovieLayer(page, layerId, name, poster, movie, info.width, info.height)
                }
                onDone(null)
            }.onFailure { onDone(it.message ?: "Could not read the movie") }
        }
    }

    /** File > New from video: a new canvas whose animation folder holds [uri]'s frames at [frameRate] from [fromMs] to [toMs]. */
    fun newFromVideo(uri: Uri, title: String, frameRate: Int, fromMs: Long, toMs: Long, names: app.inkloom.document.AnimationNames,
                     onProgress: (Int, Int) -> Unit, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { MediaVideoImport.document(assets, uri, title, frameRate, fromMs, toMs, names, onProgress) } }
                .onSuccess { (document, frames) ->
                    try { store.save(document) } finally { frames.forEach(assets::releaseRasterTileReservation) }
                    refresh(); select(document.id); onDone(null)
                }
                .onFailure { onDone(it.message ?: "Could not read the video") }
        }
    }

    /** Update file objects: re-reads every changed linked file on the page; returns the updated count and missing names. */
    fun updateFileObjects(documentId: String, pageId: String, onDone: (Int, List<String>) -> Unit) {
        val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return onDone(0, emptyList())
        val linked = page.elements.filterIsInstance<PageElement.Image>().filter { it.source != null }
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) { linked.map { it.id to fileObjects.refresh(it) } }
            val updated = results.mapNotNull { (_, result) -> (result as? app.inkloom.document.FileObjects.Refresh.Updated)?.image }
            if (updated.isNotEmpty()) updatePage(documentId, pageId) { current ->
                current.copy(elements = current.elements.map { element -> updated.firstOrNull { it.id == element.id } ?: element })
            }
            onDone(updated.size, results.mapNotNull { (it.second as? app.inkloom.document.FileObjects.Refresh.Missing)?.name })
        }
    }

    fun select(documentId: String) {
        val document = store.get(documentId) ?: return
        mutableState.value = mutableState.value.copy(selectedDocumentId = documentId,
            selectedPageId = openingPageId(document),
            migratingLegacyFills = documentId in pendingDocumentUpgrades,
            legacyFillMigrationError = documentUpgradeErrors[documentId])
    }

    // A picture always opens on its picture; pages kept from a notebook wait for a switch back.
    private fun openingPageId(document: InkDocument): String? =
        (if (document.kind.isPicture) null else notebookResumeStore.restore(document)) ?: document.pages.firstOrNull()?.id

    private var openRequest = 0

    /**
     * [select], once the page that opens has its layers read away from the screen, then [then]:
     * the editor's first frame finds them ready instead of reading every layer itself. Of several
     * opened in a row, only the last goes ahead.
     */
    fun selectWhenReady(documentId: String, then: () -> Unit = {}) {
        val document = store.get(documentId) ?: return
        val request = ++openRequest
        val page = document.pages.firstOrNull { it.id == openingPageId(document) }
        viewModelScope.launch {
            if (page != null) withContext(Dispatchers.IO) {
                val projected = app.inkloom.document.PageCropTransform.project(page)
                runCatching { assets.preloadRasterLayers(page, CanvasRasterResolution.forDimensions(projected.width, projected.height, page.pixelArt)) }
            }
            if (request != openRequest) return@launch
            select(documentId)
            then()
        }
    }

    /** Import/startup boundary. Ordinary notebook switching never scans or reinterprets old data. */
    private fun queueDocumentUpgrades(documents: List<InkDocument>) {
        documents.filter { inspectedDocumentUpgrades.add(it.id) }.forEach { document ->
            if (document.pages.none { page -> page.elements.any { it is PageElement.Fill } }) return@forEach
            pendingDocumentUpgrades += document.id
            viewModelScope.launch {
                val result = withContext(Dispatchers.IO) {
                    LegacyFillMigration(assets).migrate(document) { migrated -> store.exclusive {
                        check(store.get(document.id) == document) { "The notebook changed during the upgrade; restart to retry" }
                        store.recover()
                        store.save(migrated)
                    } }
                }
                pendingDocumentUpgrades -= document.id
                if(result is LegacyFillMigration.Result.Rejected) documentUpgradeErrors[document.id]=result.reason
                refresh()
                if(mutableState.value.selectedDocumentId==document.id) mutableState.value=mutableState.value.copy(
                    migratingLegacyFills=false,legacyFillMigrationError=documentUpgradeErrors[document.id])
            }
        }
    }

    fun dismissLegacyFillMigrationError() {
        // Forget it for the notebook too, or reopening the notebook shows it again.
        mutableState.value.selectedDocumentId?.let(documentUpgradeErrors::remove)
        mutableState.value = mutableState.value.copy(legacyFillMigrationError = null)
    }
    fun selectPage(pageId: String) {
        val documentId=mutableState.value.selectedDocumentId ?: return
        if(store.get(documentId)?.pages?.none { it.id==pageId } != false) return
        mutableState.value = mutableState.value.copy(selectedPageId = pageId)
        notebookResumeStore.remember(documentId,pageId)
    }

    fun rename(documentId: String, title: String) = update(documentId) { it.copy(title = title.ifBlank { it.title }, updatedAt = System.currentTimeMillis()) }
    fun toggleFavorite(documentId: String) = update(documentId) { it.copy(favorite = !it.favorite, updatedAt = System.currentTimeMillis()) }
    fun toggleArchive(documentId: String) = update(documentId) { it.copy(archivedAt = if (it.archivedAt == null) System.currentTimeMillis() else null, updatedAt = System.currentTimeMillis()) }
    fun setDocumentTags(documentId: String, tags: List<String>) = update(documentId) { it.copy(tags = normalizeTags(tags), updatedAt = System.currentTimeMillis()) }
    fun trash(documentId: String) = update(documentId) { it.copy(trashedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis()) }
    fun restore(documentId: String) = update(documentId) { document -> document.copy(trashedAt=null,folderTrashBatchId=null,
        folderId=document.folderId?.takeIf{id->mutableState.value.folders.any{it.id==id && it.trashedAt==null}},updatedAt=System.currentTimeMillis()) }
    fun deletePermanently(documentId: String): Boolean = deletePermanently(listOf(documentId))

    /** Deletes every one of [documentIds] it can; false if any of them is still there. */
    private fun deletePermanently(documentIds: Collection<String>): Boolean {
        val deleted = documentIds.filter(store::deletePermanently)
        if (deleted.isNotEmpty()) {
            deleted.forEach { documentId ->
                notebookResumeStore.forget(documentId)
                selectionRuntime.releaseDocument(documentId)
                DrawingColorStore(getApplication()).remove(documentId)
                automation.forget(documentId)
            }
            refreshSelection()
            scheduleAssetGarbageCollection()
        }
        return deleted.size == documentIds.size
    }
    /** A new canvas or pixel file, opened at once. */
    fun createPicture(title: String, kind: app.inkloom.document.DocumentKind, width: Int, height: Int, paperColorArgb: Long, dpi: Int? = null): InkDocument {
        val document = app.inkloom.document.DocumentKinds.picture(title, kind, width, height, paperColorArgb, dpi)
        store.save(document)
        refresh()
        select(document.id)
        return document
    }

    /**
     * A new painting canvas, [width] × [height], whose bottom layer above the paper is [image],
     * fitted and centred (or at its own size when that is the canvas size). The image is written
     * into the layer's tiles in the background; [start] then finishes the new file as New asks
     * (work settings, comic) before the layer goes in. Cancelled, it leaves no file behind. [image]
     * is closed either way.
     */
    fun createPictureFromImageAsync(
        image: app.inkloom.document.ImageCanvasSource, title: String, width: Int, height: Int, paperColorArgb: Long, dpi: Int?,
        layerName: String, start: (documentId: String) -> Unit, onComplete: (Result<InkDocument>) -> Unit,
    ) {
        if (pdfImportJob?.isActive == true) {
            image.close(); onComplete(Result.failure(IllegalStateException("Another import is already running"))); return
        }
        mutablePdfImportProgress.value = PdfImportProgress(0, 0, file = true, image = true)
        pdfImportJob = viewModelScope.launch {
            var layer: app.inkloom.document.RasterTileSurfaceRef? = null
            val result = runCatching {
                layer = withContext(Dispatchers.IO) {
                    val running = coroutineContext
                    image.use {
                        app.inkloom.document.ImageCanvasWriter(assets).write(it, width, height, { running.ensureActive() }) { done, total ->
                            mutablePdfImportProgress.value = PdfImportProgress(done, total, file = true, image = true)
                        }
                    }
                }
                ensureActive()
                mutablePdfImportProgress.value = PdfImportProgress(0, 0, committing = true, file = true, image = true)
                val created = createPicture(title, app.inkloom.document.DocumentKind.CANVAS, width, height, paperColorArgb, dpi)
                start(created.id)
                update(created.id) { app.inkloom.document.DocumentKinds.withBottomLayer(it, InkLayer(name = layerName, rasterTileSurface = layer)) }
                requireNotNull(store.get(created.id))
            }
            image.close()
            assets.releaseRasterTileReservation(layer)
            mutablePdfImportProgress.value = null
            pdfImportJob = null
            // Tiles written before a cancel or a failure belong to no file: they go now.
            if (result.isFailure) scheduleAssetGarbageCollection(delayMillis = 0L)
            onComplete(result)
        }
    }

    /** Makes a just-created file a comic: [setup] stored and its pages sized for it at [dpi]. */
    fun startComic(documentId: String, setup: app.inkloom.document.ComicSetup, dpi: Float) = update(documentId) { document ->
        app.inkloom.document.ComicPageLayout.started(document, setup, dpi).copy(updatedAt = System.currentTimeMillis())
    }

    /**
     * Sets or removes a file's comic page setup (Change page settings). Cover pages are added
     * or become body pages as it asks; when the finish size, bleed or spine changes, every page's
     * canvas changes to the new size around its middle, in the background.
     */
    fun setComicSetup(documentId: String, setup: app.inkloom.document.ComicSetup?) {
        var resize = false
        var relayoutFrom: app.inkloom.document.ComicSetup? = null
        update(documentId) { document ->
            if (document.comic == setup) return@update document
            resize = app.inkloom.document.ComicCovers.resizes(document.comic, setup)
            if (app.inkloom.document.ComicCovers.relayouts(document, document.comic, setup)) relayoutFrom = document.comic
            val dpi = document.pages.firstOrNull { it.cover == null }?.dpi ?: 350f
            val template = mutablePageTemplates.value.defaultFor(documentId)
            val pages = app.inkloom.document.ComicCovers.applied(document, setup, dpi) { title, _ -> PageTemplateOperations.newPage(template, title) }
            document.copy(comic = setup, pages = pages, updatedAt = System.currentTimeMillis())
        }
        if (setup == null) return
        // Switching between a spread cover and separate covers rebuilds the covers first.
        val before = relayoutFrom
        if (before != null) editSpread(documentId, { failure ->
            failure?.let { android.util.Log.w("Inkloom", "Could not rebuild the covers", it) }
            resizeComicPages(documentId, setup)
        }) { app.inkloom.document.SpreadEdits.relayoutCovers(assets, it, before, setup) }
        else if (resize) resizeComicPages(documentId, setup)
    }

    private fun resizeComicPages(documentId: String, setup: app.inkloom.document.ComicSetup, only: (InkPage) -> Boolean = { true }) {
        val document = store.get(documentId) ?: return
        viewModelScope.launch {
            document.pages.filter(only).forEach { page ->
                val (width, height) = app.inkloom.document.ComicPageLayout.targetSize(document, setup, page)
                if (page.width == width.toFloat() && page.height == height.toFloat()) return@forEach
                runCatching { withContext(Dispatchers.Default) {
                    assets.prepareCanvasSize(page, app.inkloom.document.CanvasSizeRequest(width.toFloat(), height.toFloat(), page.dpi))
                } }.onSuccess { prepared ->
                    prepared.use { updatePage(documentId, page.id) { current -> if (current == page) it.edit.after else current } }
                }
            }
        }
    }

    /**
     * Switches a file to [kind]; it opens that way next time. With [split], a notebook's pages after the
     * first become files of their own, named after it with the page number; they are saved before the original drops them.
     */
    fun changeKind(documentId: String, kind: app.inkloom.document.DocumentKind, split: Boolean): Boolean {
        val changed = store.exclusive {
            val document = store.get(documentId) ?: return@exclusive false
            val results = app.inkloom.document.DocumentKinds.switch(document, kind, split, System.currentTimeMillis()) { number -> "${document.title} $number" }
            if (results.single { it.id == documentId } == document) return@exclusive false
            results.drop(1).forEach(store::save)
            store.save(results.first())
            if (kind == app.inkloom.document.DocumentKind.PIXEL) resizeForPixel(results.map { it.id })
            true
        }
        if (changed) refresh()
        return changed
    }

    /** A pixel file's pages at whole sizes within its range, scaled in the background as the switch asked. */
    private fun resizeForPixel(documentIds: List<String>) {
        viewModelScope.launch {
            documentIds.forEach { documentId ->
                store.get(documentId)?.pages?.forEach { page ->
                    val (width, height) = app.inkloom.document.DocumentKinds.pixelSize(page) ?: return@forEach
                    runCatching { withContext(Dispatchers.Default) {
                        assets.prepareCanvasSize(page, app.inkloom.document.CanvasSizeRequest(width.toFloat(), height.toFloat(), page.dpi,
                            mode = app.inkloom.document.CanvasResizeMode.RESAMPLE))
                    } }.onSuccess { prepared ->
                        prepared.use { updatePage(documentId, page.id) { current -> if (current == page) it.edit.after else current } }
                    }.onFailure { android.util.Log.w("Inkloom", "Page ${page.id} could not be resized for pixel art", it) }
                }
            }
        }
    }

    fun duplicateDocument(documentId: String) {
        val source = store.get(documentId) ?: return
        val pageIds = source.pages.associate { it.id to java.util.UUID.randomUUID().toString() }
        val copiedPages = source.pages.map { page -> page.copy(id = pageIds.getValue(page.id), elements = copiedElements(page.elements)) }
        val copy = source.copy(id = java.util.UUID.randomUUID().toString(), title = "${source.title} copy", createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis(), pages = PdfGotoLinkNavigation.remapDestinations(copiedPages, pageIds))
        store.save(copy)
        mutablePageTemplates.value = pageTemplateStore.copyNotebookSettings(source.id, copy.id)
        refresh()
    }
    fun moveToFolder(documentId: String, folderId: String?) = update(documentId) {
        LibraryFolderOperations.moveDocument(it, mutableState.value.folders, folderId)
    }
    fun moveNotesToFolder(documentIds: Set<String>, folderId: String?): Boolean {
        val existing = store.list()
        val moved = LibraryFolderOperations.moveDocuments(existing, mutableState.value.folders, documentIds, folderId) ?: return false
        val changed = moved.mapIndexedNotNull { index, document -> existing[index].takeIf { it != document }?.let { old -> old to document } }
        val published = mutableListOf<InkDocument>()
        try {
            changed.forEach { (old, updated) -> store.save(updated); published += old }
        } catch (_: Exception) {
            published.asReversed().forEach { old -> runCatching { store.save(old) } }
            refresh()
            return false
        }
        refresh()
        return true
    }
    fun createFolder(name: String, parentId: String? = null) {
        val updated = LibraryFolderOperations.create(mutableState.value.folders, name, parentId)
        if (updated == mutableState.value.folders) return
        saveFolders(updated); refresh()
    }
    fun renameFolder(folderId: String, name: String) {
        val updated = LibraryFolderOperations.rename(mutableState.value.folders, folderId, name)
        if (updated == mutableState.value.folders) return
        saveFolders(updated); refresh()
    }
    fun moveFolders(folderIds: Set<String>, destinationId: String?): Boolean {
        val current = mutableState.value.folders
        val moved = LibraryFolderOperations.moveFolders(current, folderIds, destinationId) ?: return false
        return runCatching { if (moved != current) saveFolders(moved); refresh(); true }
            .getOrElse { refresh(); false }
    }

    fun deleteFolders(folderIds: Set<String>): Boolean {
        val originalFolders = mutableState.value.folders
        val originalDocuments = store.list()
        val result = LibraryFolderOperations.trashMany(originalFolders, originalDocuments, folderIds) ?: return false
        val changed = result.documents.mapIndexedNotNull { index, document ->
            originalDocuments[index].takeIf { it != document }?.let { old -> old to document }
        }
        val published = mutableListOf<InkDocument>()
        return try {
            changed.forEach { (old, updated) -> store.save(updated); published += old }
            saveFolders(result.folders)
            refresh()
            true
        } catch (_: Exception) {
            published.asReversed().forEach { old -> runCatching { store.save(old) } }
            runCatching { saveFolders(originalFolders) }
            refresh()
            false
        }
    }
    fun restoreFolder(folderId:String):Boolean {
        val oldFolders=mutableState.value.folders;val oldDocuments=store.list()
        val restored=LibraryFolderOperations.restore(oldFolders,oldDocuments,folderId)?:return false
        val saved=mutableListOf<InkDocument>()
        return try {
            restored.documents.zip(oldDocuments).filter{(next,old)->next!=old}.forEach{(next,old)->store.save(next);saved+=old}
            saveFolders(restored.folders);refresh();true
        }catch(_:Exception){saved.asReversed().forEach{runCatching{store.save(it)}};runCatching{saveFolders(oldFolders)};refresh();false}
    }

    /** Deletes a trashed folder for good, with the notebooks it took to Trash; false if any could not be deleted. */
    fun purgeFolder(folderId: String): Boolean {
        val purge = LibraryFolderOperations.purge(mutableState.value.folders, store.list(), folderId) ?: return false
        if (!deletePermanently(purge.documentIds)) { refresh(); return false }
        return runCatching { saveFolders(purge.folders); refresh(); true }.getOrElse { refresh(); false }
    }

    /** Deletes the chosen folders and notebooks in Trash for good; what is no longer in Trash stays. False if any could not be deleted. */
    fun purgeTrash(folderIds: Set<String>, documentIds: Set<String>): Boolean {
        val foldersGone = folderIds.count(::purgeFolder) == folderIds.size
        val notebooksGone = deletePermanently(documentIds.filter { store.get(it)?.trashedAt != null })
        return foldersGone && notebooksGone
    }

    fun deleteFolder(folderId: String) {
        deleteFolders(setOf(folderId))
    }

    fun addPage(documentId: String, templateId: String? = null, paperColorArgb: Long? = null) = update(documentId) { document ->
        val library = mutablePageTemplates.value
        val template = PageTemplateOperations.withPaperColor(
            library.template(templateId) ?: library.defaultFor(documentId),
            paperColorArgb,
        )
        val page = app.inkloom.document.ComicPageLayout.newPage(document, PageTemplateOperations.newPage(template, "Page ${document.pages.size + 1}"))
        showNewPage(documentId, page.id)
        document.copy(pages = document.pages + page, updatedAt = System.currentTimeMillis())
    }

    /** Replace page: the first page of the file at [uri] takes [pageId]'s place, keeping its name and cover role. */
    fun replacePage(documentId: String, pageId: String, uri: Uri) {
        viewModelScope.launch {
            val imported = runCatching { withContext(Dispatchers.IO) { assets.importAdditionalPages(uri, "Page").firstOrNull() } }.getOrNull() ?: return@launch
            update(documentId) { document ->
                val old = document.pages.firstOrNull { it.id == pageId } ?: return@update document
                document.copy(pages = document.pages.map { if (it.id == pageId) imported.copy(id = old.id, title = old.title, cover = old.cover,
                    customNumber = old.customNumber) else it }, updatedAt = System.currentTimeMillis())
            }
        }
    }

    /** The webtoon Page settings at creation: the new strip as [count] pages [height] px tall. */
    fun divideWebtoon(documentId: String, count: Int, height: Float) = update(documentId) { document ->
        val first = document.pages.firstOrNull() ?: return@update document
        val pages = app.inkloom.document.WebtoonPages.divided(first, count, height)
        document.copy(pages = pages, updatedAt = System.currentTimeMillis())
    }

    fun appendPageUsingTemplate(documentId: String, pageId: String) = update(documentId) { document ->
        val source = document.pages.firstOrNull { it.id == pageId } ?: return@update document
        val page = app.inkloom.document.ComicPageLayout.newPage(document, InkPage(
            title = "Page ${document.pages.size + 1}",
            width = source.width,
            height = source.height,
            dpi = source.dpi,
            background = source.background,
            backgroundRotationQuarterTurns = source.backgroundRotationQuarterTurns,
            crop = source.crop,
        ))
        showNewPage(documentId, page.id)
        document.copy(pages = document.pages + page, updatedAt = System.currentTimeMillis())
    }

    fun insertPageNextTo(documentId: String, pageId: String, after: Boolean) = insertPagesNextTo(documentId, pageId, after, 1)

    /** [count] blank pages beside [pageId], in order; on a comic each takes the page setup's size. */
    fun insertPagesNextTo(documentId: String, pageId: String, after: Boolean, count: Int) = update(documentId) { document ->
        val sourceIndex = document.pages.indexOfFirst { it.id == pageId }
        if (sourceIndex < 0 || count < 1) return@update document
        val source = document.pages[sourceIndex]
        val pages = (1..count).map { n ->
            app.inkloom.document.ComicPageLayout.newPage(document, PageTemplateOperations.newBlankPageBeside(source, "Page ${document.pages.size + n}"))
        }
        val insertionIndex = sourceIndex + if (after) 1 else 0
        showNewPage(documentId, pages.last().id)
        document.copy(
            pages = document.pages.toMutableList().apply { addAll(insertionIndex, pages) },
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun duplicatePage(documentId: String, pageId: String) = update(documentId) { document ->
        val source = document.pages.firstOrNull { it.id == pageId } ?: return@update document
        val copiedPageId = java.util.UUID.randomUUID().toString()
        val copy = PdfGotoLinkNavigation.remapDestinations(
            listOf(source.copy(id = copiedPageId, title = "${source.title} copy", elements = copiedElements(source.elements))),
            mapOf(source.id to copiedPageId),
        ).single()
        val index = document.pages.indexOf(source) + 1
        val pages = document.pages.toMutableList().apply { add(index, copy) }
        showNewPage(documentId, copy.id)
        document.copy(pages = pages, updatedAt = System.currentTimeMillis())
    }

    /** A page just added is shown if its notebook is open, and is where that notebook reopens otherwise. */
    private fun showNewPage(documentId: String, pageId: String) {
        if (mutableState.value.selectedDocumentId == documentId) mutableState.value = mutableState.value.copy(selectedPageId = pageId)
        else notebookResumeStore.remember(documentId, pageId)
    }

    fun deletePage(documentId: String, pageId: String) {
        val document = store.get(documentId) ?: return
        if (document.pages.size <= 1 || document.pages.none { it.id == pageId }) return
        val active = mutableState.value.selectedDocumentId == documentId
        val visible = if (active) mutableState.value.selectedPageId else notebookResumeStore.restore(document)
        val next = PageBatchOperations.pageAfterRemoval(document.pages.map { it.id }, setOf(pageId), visible)
        // Publish navigation only after the document was saved successfully.
        val saved = document.copy(pages = document.pages.filterNot { it.id == pageId }, updatedAt = System.currentTimeMillis())
        store.save(saved)
        if (app.inkloom.document.ComicCovers.spineMoves(document, saved)) resizeSpreadCover(documentId)
        if (active) mutableState.value = mutableState.value.copy(selectedPageId = next)
        next?.let { notebookResumeStore.remember(documentId, it) }
        refreshSelection()
        selectionRuntime.releasePage(documentId, pageId)
        scheduleAssetGarbageCollection()
    }

    /** Combine into spread: two neighbouring pages become one spread page. */
    fun combineSpread(documentId: String, firstId: String, secondId: String, onDone: (Throwable?) -> Unit) =
        editSpread(documentId, onDone) { app.inkloom.document.SpreadEdits.combine(assets, it, firstId, secondId) }

    /** A spread page back into its two pages. */
    fun splitSpread(documentId: String, pageId: String, onDone: (Throwable?) -> Unit) =
        editSpread(documentId, onDone) { app.inkloom.document.SpreadEdits.split(assets, it, pageId) }

    /** Prepares a spread edit off the main thread and saves it unless the notebook changed meanwhile. */
    private fun editSpread(documentId: String, onDone: (Throwable?) -> Unit, prepare: (InkDocument) -> app.inkloom.document.SpreadEdits.Prepared) {
        val document = store.get(documentId) ?: return onDone(IllegalStateException("This notebook is no longer available"))
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { prepare(document) } }.mapCatching { prepared ->
                prepared.use {
                    var saved = false
                    update(documentId) { current ->
                        if (current.pages != document.pages) current
                        else prepared.document.copy(updatedAt = System.currentTimeMillis()).also { saved = true }
                    }
                    check(saved) { "The notebook changed; try again" }
                    if (mutableState.value.selectedDocumentId == documentId && mutableState.value.selectedPageId !in prepared.document.pages.map { it.id })
                        selectPage(prepared.pageIds.first())
                }
            }
            scheduleAssetGarbageCollection()
            onDone(result.exceptionOrNull())
        }
    }

    fun movePage(documentId: String, pageId: String, delta: Int) = update(documentId) { document ->
        val from = document.pages.indexOfFirst { it.id == pageId }
        val to = (from + delta).coerceIn(0, document.pages.lastIndex)
        if (from < 0 || from == to) document else document.copy(pages = document.pages.toMutableList().apply { add(to, removeAt(from)) }, updatedAt = System.currentTimeMillis())
    }

    fun reorderPages(documentId: String, orderedPageIds: List<String>) = update(documentId) { document ->
        val byId = document.pages.associateBy { it.id }
        if (orderedPageIds.size != document.pages.size || orderedPageIds.toSet() != byId.keys) document
        else document.copy(pages = orderedPageIds.map(byId::getValue), updatedAt = System.currentTimeMillis())
    }

    fun transferPage(sourceDocumentId: String, pageId: String, targetDocumentId: String, copy: Boolean) {
        transferPages(sourceDocumentId, setOf(pageId), targetDocumentId, copy)
    }

    fun transferPages(sourceDocumentId: String, pageIds: Set<String>, targetDocumentId: String, copy: Boolean): Boolean {
        if (sourceDocumentId == targetDocumentId) return false
        val source = store.get(sourceDocumentId) ?: return false
        val target = store.get(targetDocumentId) ?: return false
        val result = PageTransfer.applyMany(source, target, pageIds, copy) ?: return false
        try {
            store.save(result.target)
            if (!copy) store.save(result.source)
        } catch (_: Exception) {
            runCatching { store.save(target) }
            refresh()
            return false
        }
        refresh()
        if (app.inkloom.document.ComicCovers.spineMoves(target, result.target)) resizeSpreadCover(targetDocumentId)
        if (!copy && app.inkloom.document.ComicCovers.spineMoves(source, result.source)) resizeSpreadCover(sourceDocumentId)
        mutableState.value = mutableState.value.copy(selectedDocumentId = targetDocumentId, selectedPageId = result.transferredPageId)
        notebookResumeStore.remember(targetDocumentId,result.transferredPageId)
        return true
    }

    fun applyPageTemplate(documentId: String, pageId: String, templateId: String, paperColorArgb: Long? = null) = update(documentId) { document ->
        val template = PageTemplateOperations.withPaperColor(
            mutablePageTemplates.value.template(templateId) ?: return@update document,
            paperColorArgb,
        )
        document.copy(
            pages = document.pages.map { page -> if (page.id == pageId) PageTemplateOperations.apply(page, template) else page },
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun applyPageTemplateToPages(
        documentId: String,
        pageIds: Set<String>,
        templateId: String,
        paperColorArgb: Long? = null,
    ) = update(documentId) { document ->
        val targets = pageIds.intersect(document.pages.mapTo(linkedSetOf(), InkPage::id))
        if (targets.isEmpty()) return@update document
        val template = PageTemplateOperations.withPaperColor(
            mutablePageTemplates.value.template(templateId) ?: return@update document,
            paperColorArgb,
        )
        document.copy(
            pages = PageTemplateOperations.applyToPages(document.pages, targets, template),
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun importPageTemplates(uri: Uri, displayName: String): List<PageTemplate> = assets.importPageTemplates(uri, displayName).also { imported ->
        mutablePageTemplates.value = pageTemplateStore.add(imported)
    }

    fun saveImagePaperTemplate(template: PageTemplate): PageTemplate {
        require(template.background is PageBackground.Image && template.name.isNotBlank())
        require(template.width in 32f..20_000f && template.height in 32f..20_000f)
        mutablePageTemplates.value = pageTemplateStore.add(listOf(template))
        return requireNotNull(mutablePageTemplates.value.template(template.id))
    }

    fun createCustomPageTemplate(name: String, width: Int, height: Int, paper: PageBackground.Paper): PageTemplate? {
        val template = PageTemplateOperations.customPaper(name, width, height, paper) ?: return null
        val saved = pageTemplateStore.add(listOf(template))
        mutablePageTemplates.value = saved
        return saved.template(template.id)
    }

    fun savePageAsTemplate(documentId: String, pageId: String, name: String): PageTemplate? {
        val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return null
        val template = PageTemplateOperations.fromPage(page, name)
        mutablePageTemplates.value = pageTemplateStore.add(listOf(template))
        return template
    }

    fun togglePageTemplateFavorite(templateId: String) {
        mutablePageTemplates.value = pageTemplateStore.toggleFavorite(templateId)
    }

    fun setNotebookDefaultTemplate(documentId: String, templateId: String?, paperColorArgb: Long? = null) {
        mutablePageTemplates.value = pageTemplateStore.setNotebookDefault(documentId, templateId)
        mutablePageTemplates.value = pageTemplateStore.setNotebookPaperColor(documentId, paperColorArgb)
    }

    fun deletePageTemplate(templateId: String) {
        mutablePageTemplates.value = pageTemplateStore.delete(templateId)
        scheduleAssetGarbageCollection()
    }

    fun toggleBookmark(documentId: String, pageId: String) = update(documentId) { document -> document.copy(pages = document.pages.map { if (it.id == pageId) it.copy(bookmarked = !it.bookmarked) else it }, updatedAt = System.currentTimeMillis()) }

    fun changePageOutlineLevel(documentId: String, pageId: String, delta: Int) = update(documentId) { document ->
        document.copy(pages = PageOutline.changeLevel(document.pages, pageId, delta), updatedAt = System.currentTimeMillis())
    }

    fun togglePageOutlineCollapsed(documentId: String, pageId: String) = update(documentId) { document ->
        val index = document.pages.indexOfFirst { it.id == pageId }
        if (!PageOutline.hasChildren(document.pages, index)) document else document.copy(
            pages = document.pages.mapIndexed { pageIndex, page -> if (pageIndex == index) page.copy(outlineCollapsed = !page.outlineCollapsed) else page },
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun renamePage(documentId: String, pageId: String, title: String) = updatePage(documentId, pageId) { page -> page.copy(title = title.trim().ifBlank { page.title }) }
    fun setPageMetadata(documentId: String, pageId: String, customNumber: String?, tags: List<String>) = updatePage(documentId, pageId) { page ->
        page.copy(customNumber = customNumber?.trim()?.ifBlank { null }, tags = normalizeTags(tags))
    }
    fun clearPageInk(documentId: String, pageId: String) = updatePage(documentId, pageId) { page ->
        RasterLayerDocumentOperations.clearUnlocked(page)
    }
    fun applyPageGeometry(documentId: String, pageId: String, edit: app.inkloom.document.PageGeometryEdit, undo: Boolean): Boolean {
        val current = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return false
        val next = edit.apply(current, undo) ?: return false
        updatePage(documentId, pageId) { next }
        return true
    }

    /** A canvas rotation also turns the destinations of PDF links that point at the page. */
    fun applyCanvasOrientation(documentId: String, pageId: String, edit: app.inkloom.document.PageGeometryEdit,
                               clockwiseQuarterTurns: Int, undo: Boolean): Boolean {
        val current = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return false
        val next = edit.apply(current, undo) ?: return false
        val turns = (if (undo) -clockwiseQuarterTurns else clockwiseQuarterTurns).mod(4)
        update(documentId) { document ->
            var pages = document.pages.map { page -> if (page.id == pageId) app.inkloom.document.LayerSoloStructure.reconcile(page, next) else page }
            repeat(turns) { pages = PdfGotoLinkNavigation.rotateDestinationCoordinates(pages, pageId) }
            document.copy(pages = pages, updatedAt = System.currentTimeMillis())
        }
        return true
    }

    fun setPageCrop(documentId: String, pageId: String, crop: PageCrop) = updatePage(documentId, pageId) { page ->
        page.copy(crop = PageCropTransform.normalized(crop))
    }
    /** Same preparation as the canvas command, so layer masks turn with the page. */
    fun rotatePageClockwise(documentId: String, pageId: String) {
        val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { assets.prepareCanvasOrientation(page, app.inkloom.document.CanvasOrientationChange.ROTATE_CLOCKWISE) }
                    .use { prepared -> applyCanvasOrientation(documentId, pageId, prepared.edit, 1, undo = false) }
            }.onFailure { android.util.Log.e("InkloomPages", "Page rotation failed", it) }
        }
    }

    fun applySelectionLayerTransfer(documentId: String, pageId: String, sourceId: String,
        sourceReference: RasterTileSurfaceRef?, targetId: String, target: InkLayer?) =
        updatePage(documentId, pageId) { page ->
            val layers = page.layers.filterNot { it.id == targetId }.map {
                if (it.id == sourceId && sourceReference != null) it.copy(rasterTileSurface = sourceReference) else it
            }.toMutableList()
            if (target != null) layers.add((layers.indexOfFirst { it.id == sourceId } + 1).coerceIn(0, layers.size), target)
            page.copy(layers = layers)
        }

    fun setSavedSelections(documentId: String, pageId: String, selections: List<SavedSelection>) =
        updatePage(documentId, pageId) { it.copy(savedSelections = selections) }

    fun applyLayerInsertion(documentId: String, pageId: String, edit: LayerInsertionEdit, undo: Boolean): Boolean {
        val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return false
        val changed = edit.apply(page, undo) ?: return false
        updatePage(documentId, pageId) { changed }
        return true
    }

    fun renameLayer(documentId: String, pageId: String, layerId: String, name: String) = updatePage(documentId, pageId) { page ->
        page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(name = name.trim().ifBlank { it.name }) else it })
    }

    fun toggleLayerVisibility(documentId: String, pageId: String, layerId: String) = updatePage(documentId, pageId) { page ->
        page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(visible = !it.visible) else it })
    }

    fun toggleLayerLock(documentId: String, pageId: String, layerId: String) {
        // A palette button doing a command becomes an auto action step while recording.
        PerformedCommands.report(app.inkloom.settings.CommandCatalog.LOCK_LAYER)
        toggleLayerLockNow(documentId, pageId, layerId)
    }

    private fun toggleLayerLockNow(documentId: String, pageId: String, layerId: String) = updatePage(documentId, pageId) { page ->
        page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(locked = !it.locked) else it })
    }

    fun applyLayerAppearanceEdit(documentId: String, pageId: String, edit: LayerAppearanceEdit, undo: Boolean): Boolean {
        val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return false
        val changed = edit.apply(page, undo) ?: return false
        updatePage(documentId, pageId) { changed }
        return true
    }

    fun setLayerRasterTileSurface(
        documentId: String,
        pageId: String,
        layerId: String,
        reference: RasterTileSurfaceRef?,
        rotationQuarterTurns: Int = 0,
        layerElements: app.inkloom.document.LayerElementEdit? = null,
        vector: app.inkloom.document.VectorLayerContent? = null,
    ) {
        updatePage(documentId, pageId) { page ->
            page.copy(elements = layerElements?.apply(page.elements) ?: page.elements, layers = page.layers.map { layer ->
                if (layer.id != layerId || !layer.isPaintSurfaceLayer()) layer
                else layer.copy(
                    rasterTileSurface = reference,
                    rasterRotationQuarterTurns = rotationQuarterTurns.mod(4),
                    // Lines only update a layer that is still a vector layer.
                    vector = if (layer.vector != null && vector != null) vector else layer.vector,
                )
            })
        }
        scheduleHandwritingIndex(documentId, pageId)
    }

    private val handwritingIndexJobs = mutableMapOf<String, Job>()

    /**
     * Keeps handwriting searchable without a manual step, as GoodNotes and Notability do: once the
     * ink on a page has been still for a few seconds, the page's ink is read again on the device.
     */
    private fun scheduleHandwritingIndex(documentId: String, pageId: String) {
        handwritingIndexJobs.remove(pageId)?.cancel()
        handwritingIndexJobs[pageId] = viewModelScope.launch {
            delay(HANDWRITING_INDEX_DELAY_MS)
            val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return@launch
            val fingerprint = HandwritingIndex.fingerprint(page)
            if (fingerprint == page.handwritingIndexFingerprint) return@launch
            val language = if (java.util.Locale.getDefault().language == "zh") "zh-Hans" else "en-US"
            val recognized = withContext(Dispatchers.IO) { runCatching { recognizeHandwriting(page, language) }.getOrNull() } ?: return@launch
            // Runs seconds after the last stroke; a failed save is logged rather than crashing then.
            runCatching {
                updatePage(documentId, pageId) { current ->
                    if (HandwritingIndex.fingerprint(current) != fingerprint) current
                    else current.copy(handwritingIndexFingerprint = fingerprint, recognizedTextBlocks =
                        current.recognizedTextBlocks.filterNot { it.source == RecognizedTextSource.HANDWRITING } + recognized)
                }
            }.onFailure { android.util.Log.e("Inkloom", "Handwriting index failed for page $pageId", it) }
        }
    }

    /** A layer's rulers and their settings; null removes them. */
    fun setLayerRulers(documentId: String, pageId: String, layerId: String, rulers: app.inkloom.document.LayerRulers?) =
        updatePage(documentId, pageId) { page -> page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(rulers = rulers) else it }) }

    fun toggleLayerAlphaLock(documentId: String, pageId: String, layerId: String) {
        // A palette button doing a command becomes an auto action step while recording.
        PerformedCommands.report(app.inkloom.settings.CommandCatalog.LOCK_TRANSPARENT)
        toggleLayerAlphaLockNow(documentId, pageId, layerId)
    }

    private fun toggleLayerAlphaLockNow(documentId: String, pageId: String, layerId: String) = updatePage(documentId, pageId) { page ->
        app.inkloom.document.LayerSwitches.toggleAlphaLock(page, layerId)
    }

    fun toggleLayerDrawingAssist(documentId: String, pageId: String, layerId: String, guide: app.inkloom.document.LayerDrawingGuide) = updatePage(documentId, pageId) { page ->
        page.copy(layers = page.layers.map { layer ->
            if (layer.id != layerId || !layer.isPaintSurfaceLayer()) layer
            else if (layer.drawingAssist) layer.copy(drawingAssist = false)
            else layer.copy(drawingAssist = true, drawingGuide = guide)
        })
    }

    fun updateLayerDrawingGuide(documentId: String, pageId: String, layerId: String, guide: app.inkloom.document.LayerDrawingGuide) = updatePage(documentId, pageId) { page ->
        page.copy(layers = page.layers.map { layer ->
            if (layer.id == layerId && layer.drawingAssist && layer.isPaintSurfaceLayer()) layer.copy(drawingGuide = guide) else layer
        })
    }

    fun toggleLayerFolderCollapsed(documentId: String, pageId: String, folderId: String) = updatePage(documentId, pageId) { page ->
        app.inkloom.document.LayerSwitches.toggleFolderCollapsed(page, folderId)
    }

    fun applyRasterLayerMerge(documentId: String, pageId: String, edit: RasterLayerMergeEdit, undo: Boolean, expected: InkPage?): Boolean {
        val current = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return false
        if (expected != null && current != expected) return false
        if (!edit.canApply(current, undo)) return false
        updatePage(documentId, pageId) { edit.apply(it, undo) }
        return true
    }

    fun applyRasterLayerFilter(documentId: String, pageId: String, edit: RasterLayerFilterEdit,
        undo: Boolean, expected: InkPage?): Boolean {
        val current = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return false
        if (expected != null && current != expected) return false
        val changed = edit.apply(current, undo) ?: return false
        updatePage(documentId, pageId) { changed }
        return true
    }

    fun applyLayerTreeEdit(documentId: String, pageId: String, edit: LayerTreeEdit, undo: Boolean,
        expected: InkPage?): Boolean {
        val current = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return false
        if (expected != null && current != expected) return false
        val changed = edit.apply(current, undo) ?: return false
        updatePage(documentId, pageId) { changed }
        return true
    }

    fun addElement(documentId: String, pageId: String, element: PageElement) {
        val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return
        // A layer inside a hidden or locked folder takes nothing either, as the tools say.
        if (page.layers.none { it.id == element.layerId && app.inkloom.document.LayerHierarchy.effectiveVisible(page.layers, it) && !app.inkloom.document.LayerHierarchy.effectiveLocked(page.layers, it) }) return
        val fontsRoot = getApplication<Application>().filesDir
        app.inkloom.document.BalloonLinks.upserts(page, element) { text ->
            if (!text.autoFit) text else app.inkloom.document.TextElementLayout.fitted(text, page.width,
                app.inkloom.document.PaintTextMeasure(app.inkloom.document.TextElementRenderer.paint(text, fontsRoot)))
        }.forEach { store.append(RecoveryJournalEntry.ElementUpserted(documentId, pageId, it)) }
        automation.committed(documentId, pageId)
        refreshSelection()
    }
    fun removeElement(documentId: String, pageId: String, elementId: String) {
        val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return
        val element = page.elements.firstOrNull { it.id == elementId } ?: return
        if (page.layers.firstOrNull { it.id == element.layerId }?.locked == true) return
        store.append(RecoveryJournalEntry.ElementRemoved(documentId, pageId, elementId)); automation.committed(documentId, pageId); refreshSelection()
        scheduleAssetGarbageCollection()
    }

    private fun scheduleAssetGarbageCollection(delayMillis: Long = 500L) {
        assetGarbageCollectionJob?.cancel()
        assetGarbageCollectionJob = viewModelScope.launch(Dispatchers.IO) {
            if (delayMillis > 0L) delay(delayMillis)
            runCatching { store.awaitRealtimeWrites() }
            // GC consumes a document snapshot. A newer realtime tile commit may replace and
            // release one of that snapshot's immutable manifests before tracing begins. Treat
            // that as a stale collection attempt and retry on the next scheduled pass; asset GC
            // must never take down the editor process.
            // A notebook that could not be read still owns its assets: collect nothing until it reads again.
            if (runCatching { store.hasUnreadableCheckpoints() }.getOrDefault(true)) return@launch
            runCatching {
                assets.garbageCollectUnreferencedAssets(store.list() + app.inkloom.document.MaterialStore.asDocument(materialLibrary.materials),
                    mutablePageTemplates.value)
            }
        }
    }

    fun duplicateElement(documentId: String, pageId: String, elementId: String) {
        val page = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return
        val source = page.elements.firstOrNull { it.id == elementId } ?: return
        if (page.layers.firstOrNull { it.id == source.layerId }?.locked == true) return
        val copy = copyElement(source).offsetBy(.03f, .03f)
        store.append(RecoveryJournalEntry.ElementUpserted(documentId, pageId, copy)); refreshSelection()
    }

    fun currentDocument(): InkDocument? = mutableState.value.selectedDocumentId?.let(store::get)
    fun currentPage(): InkPage? = currentDocument()?.pages?.firstOrNull { it.id == mutableState.value.selectedPageId }
    /** Writes a notebook's PDF in the background, so long notebooks do not freeze the window. */
    fun exportDocumentPdf(documentId: String, uri: Uri, options: app.inkloom.document.PdfExportOptions = app.inkloom.document.PdfExportOptions(), onComplete: (Result<Unit>) -> Unit) =
        exportInBackground(documentId, onComplete) { assets.exportPdf(it, uri, options) }
    /** Every page of a notebook as images in one zip, in the background. */
    fun exportDocumentPages(documentId: String, uri: Uri, options: app.inkloom.document.PageRasterExportOptions, onComplete: (Result<Unit>) -> Unit) =
        exportInBackground(documentId, onComplete) { assets.exportPages(it, uri, options) }
    /** A notebook as a fixed-layout EPUB, in the background. */
    fun exportDocumentEpub(documentId: String, uri: Uri, options: app.inkloom.document.EpubExportOptions, coverTitle: String, onComplete: (Result<Unit>) -> Unit) =
        exportInBackground(documentId, onComplete) { assets.exportEpub(it, uri, options, coverTitle) }
    fun exportDocumentBundle(documentId: String, uri: Uri, onComplete: (Result<Unit>) -> Unit) =
        exportInBackground(documentId, onComplete) { assets.exportBundle(it, uri) }
    fun writeDocumentPdf(documentId: String, file: java.io.File, onComplete: (Result<Unit>) -> Unit) =
        exportInBackground(documentId, onComplete) { document -> file.outputStream().use { assets.exportPdf(document, it) } }
    private fun exportInBackground(documentId: String, onComplete: (Result<Unit>) -> Unit, write: (InkDocument) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { write(store.get(documentId) ?: error("This notebook is no longer available")) }
            }
            onComplete(result)
        }
    }
    fun exportCurrentPage(uri: Uri, options: app.inkloom.document.PageRasterExportOptions = app.inkloom.document.PageRasterExportOptions(), onComplete: (Result<Unit>) -> Unit) {
        val document = currentDocument()
        val current = currentPage() ?: run {
            onComplete(Result.failure(IllegalStateException("No page is open for export")))
            return
        }
        // Inkloom's own layered package reopens as a file, so it never gets a printed page number.
        val page = if (document == null || options.format == app.inkloom.document.RasterFileFormat.LAYERED_PNG) current
            else app.inkloom.document.ExportRanges.cropped(document, app.inkloom.document.ComicPageMarks.stamped(document,
                app.inkloom.document.ComicPageNumbers.stamped(document, current), options.comicMarks), options.exportRange)
        val sized = app.inkloom.document.ExportRanges.sized(options, current, page)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { assets.exportPageRaster(page, uri, sized) } }
            onComplete(result)
        }
    }

    fun setTimelapse(documentId: String, recording: Boolean) = update(documentId) { it.copy(timelapse = recording) }

    /** File > New's settings on a just-made file: expression colour, frequency, template, profile, timelapse, animation. */
    fun startWork(documentId: String, options: app.inkloom.document.NewWorkOptions, names: app.inkloom.document.AnimationNames) = update(documentId) {
        app.inkloom.document.WorkSettings.applied(it, options, names).copy(updatedAt = System.currentTimeMillis())
    }

    /** Canvas properties' work settings: basic expression colour, default frequency and timelapse. */
    fun setWorkSettings(documentId: String, expression: app.inkloom.document.LayerExpressionMode?, frequency: Float, timelapse: Boolean) = update(documentId) {
        it.copy(expression = expression, toneFrequency = frequency.coerceIn(app.inkloom.document.WorkSettings.FREQUENCY_RANGE), timelapse = timelapse,
            updatedAt = System.currentTimeMillis())
    }

    /** Every page of a notebook as webtoon slices [sliceHeight] pixels tall, in one zip, in the background. */
    fun exportWebtoon(documentId: String, uri: Uri, options: app.inkloom.document.WebtoonExportOptions, onComplete: (Result<Unit>) -> Unit) =
        exportInBackground(documentId, onComplete) { document ->
            requireNotNull(getApplication<Application>().contentResolver.openOutputStream(uri, "wt")) { "Could not open the file" }.use {
                WebtoonExport.write(assets, document, options, it)
            }
        }

    /**
     * The story editor's changes: edited text objects rewritten, new lines added as text objects.
     * Returns how many texts were left as they were because their layer, or a folder it is in, is locked or hidden.
     */
    fun applyStoryEdits(documentId: String, edits: StoryEdits, style: ((app.inkloom.document.PageElement.Text) -> app.inkloom.document.PageElement.Text)? = null): Int {
        val document = store.get(documentId) ?: return 0
        val upserts = StoryText.upserts(document, edits, style)
        upserts.forEach { (pageId, text) -> addElement(documentId, pageId, text) }
        return upserts.count { (pageId, text) ->
            document.pages.firstOrNull { it.id == pageId }?.let { ElementLayerTarget.refusal(it, text.layerId) } != null
        }
    }

    /** Restores an automatic backup as a new file in the library and opens it. */
    fun restoreAutoBackup(entry: AutoBackupEntry, onComplete: (Result<InkDocument>) -> Unit) {
        viewModelScope.launch {
            val result = runCatching { automation.readBackup(entry).also { withContext(Dispatchers.IO) { store.save(it) } } }
            result.onSuccess { refresh(); select(it.id) }
            onComplete(result)
        }
    }

    /** An animation folder of the current page (or the whole page) exported as the Export animation, with [options]. */
    fun exportAnimation(uri: Uri, folderId: String, options: app.inkloom.document.AnimationExportOptions, format: app.inkloom.document.AnimationExportFormat,
                        onComplete: (Result<Unit>) -> Unit) {
        val page = currentPage() ?: run { onComplete(Result.failure(IllegalStateException("No page is open for export"))); return }
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    when (format) {
                        app.inkloom.document.AnimationExportFormat.GIF ->
                            requireNotNull(resolver.openOutputStream(uri, "wt")) { "Could not open the file" }.use { out ->
                                app.inkloom.document.AnimationExport.writeGif(assets, page, folderId, options, out.buffered())
                            }
                        app.inkloom.document.AnimationExportFormat.APNG ->
                            requireNotNull(resolver.openOutputStream(uri, "wt")) { "Could not open the file" }.use { out ->
                                app.inkloom.document.AnimationExport.writeApng(assets, page, folderId, options, out.buffered())
                            }
                        app.inkloom.document.AnimationExportFormat.WEBP ->
                            requireNotNull(resolver.openOutputStream(uri, "wt")) { "Could not open the file" }.use { out ->
                                app.inkloom.document.AnimationExport.writeWebp(assets, page, folderId, options, out.buffered())
                            }
                        app.inkloom.document.AnimationExportFormat.SHEET ->
                            requireNotNull(resolver.openOutputStream(uri, "wt")) { "Could not open the file" }.use { out ->
                                val name = page.layers.firstOrNull { it.id == folderId }?.name?.replace(Regex("[^A-Za-z0-9._ -]"), "_")?.ifBlank { null } ?: "sheet"
                                app.inkloom.document.AnimationExport.writeSheet(assets, page, folderId, options, name, out.buffered())
                            }
                        app.inkloom.document.AnimationExportFormat.PNG_SEQUENCE ->
                            requireNotNull(resolver.openOutputStream(uri, "wt")) { "Could not open the file" }.use { out ->
                                app.inkloom.document.AnimationSequenceExport.write(assets, page, folderId, options, out.buffered())
                            }
                        app.inkloom.document.AnimationExportFormat.MP4 ->
                            requireNotNull(resolver.openFileDescriptor(uri, "rwt")) { "Could not open the file" }.use { file ->
                                app.inkloom.document.AnimationVideoExport.write(assets, page, folderId, options, file.fileDescriptor)
                            }
                    }
                }
            }
            onComplete(result)
        }
    }

    fun exportLibraryBackup(uri: Uri, brushes: List<ImportedBrush>, brushGroups: List<String>, preferences: ByteArray?, onComplete: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { output ->
                        backupService.export(store.list(), loadFolders(), brushes, output, brushGroups, preferences, mutablePageTemplates.value, materialLibrary.materials)
                    } ?: error("Could not open the backup destination")
                }
            }
            onComplete(result)
        }
    }

    fun restoreLibraryBackup(uri: Uri, recoverIntactItems: Boolean = false, onComplete: (Result<LibraryRestoreResult>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val restored = getApplication<Application>().contentResolver.openInputStream(uri)?.use { backupService.restore(it, recoverIntactItems) }
                        ?: error("Selected backup is unreadable")
                    val existingFolders = loadFolders()
                    val existingTemplates = pageTemplateStore.load()
                    require(restored.documents.none { store.get(it.id) != null }) { "Backup document ID conflicts with the current library" }
                    val published = mutableListOf<String>()
                    try {
                        restored.documents.forEach { document -> store.save(document); published += document.id }
                        saveFolders(existingFolders + restored.folders)
                        mutablePageTemplates.value = pageTemplateStore.save(existingTemplates.copy(
                            customTemplates = (existingTemplates.customTemplates + restored.pageTemplates.customTemplates).distinctBy(PageTemplate::id),
                            customCovers = (existingTemplates.customCovers + restored.pageTemplates.customCovers).distinctBy(NotebookCoverTemplate::id),
                            favoriteIds = existingTemplates.favoriteIds + restored.pageTemplates.favoriteIds,
                            notebookDefaults = existingTemplates.notebookDefaults + restored.pageTemplates.notebookDefaults,
                            notebookPaperColors = existingTemplates.notebookPaperColors + restored.pageTemplates.notebookPaperColors,
                        ))
                    } catch (failure: Throwable) {
                        published.forEach { id -> if (!store.deletePermanently(id)) failure.addSuppressed(IllegalStateException("Could not roll back restored notebook $id")) }
                        runCatching { saveFolders(existingFolders) }.onFailure(failure::addSuppressed)
                        runCatching { mutablePageTemplates.value = pageTemplateStore.save(existingTemplates) }.onFailure(failure::addSuppressed)
                        throw failure
                    }
                    materialLibrary.addAll(restored.materials)
                    restored
                }
            }
            val accepted = result.getOrNull()
            if (accepted != null) {
                refresh()
                val firstDocument = accepted.documents.firstOrNull()
                if (firstDocument != null) select(firstDocument.id)
            }
            onComplete(result)
        }
    }

    fun indexPdfText(documentId: String) {
        if (Build.VERSION.SDK_INT < 35) return
        if (documentId in mutableState.value.pdfIndexingDocumentIds) {
            pendingPdfIndexDocumentIds += documentId
            return
        }
        val document = store.get(documentId) ?: return
        if (document.pages.none { it.background is PageBackground.Pdf && it.pdfTextIndexVersion == 0 }) return
        mutableState.value = mutableState.value.copy(pdfIndexingDocumentIds = mutableState.value.pdfIndexingDocumentIds + documentId)
        viewModelScope.launch {
            try {
                val indexed = withContext(Dispatchers.IO) { store.get(documentId)?.let(assets::indexPdfText) }
                if (indexed != null) withContext(Dispatchers.IO) {
                    store.exclusive {
                        val latest = store.get(documentId) ?: return@exclusive
                        val indexedPages = indexed.pages.associateBy(InkPage::id)
                        val mergedPages = latest.pages.map { current ->
                            val indexedPage = indexedPages[current.id] ?: return@map current
                            if (current.background != indexedPage.background || current.backgroundRotationQuarterTurns != indexedPage.backgroundRotationQuarterTurns) current
                            else current.copy(
                                pdfTextBlocks = indexedPage.pdfTextBlocks,
                                pdfTextIndexVersion = indexedPage.pdfTextIndexVersion,
                                pdfGotoLinks = if (current.pdfLinkIndexVersion > 0) current.pdfGotoLinks else indexedPage.pdfGotoLinks,
                                pdfLinkIndexVersion = maxOf(current.pdfLinkIndexVersion, indexedPage.pdfLinkIndexVersion),
                            )
                        }
                        if (mergedPages != latest.pages) store.save(latest.copy(pages = mergedPages))
                    }
                }
            } catch (failure: Exception) {
                // Indexing is a background extra; a failed save must not crash the editor.
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                android.util.Log.e("Inkloom", "PDF text index failed for $documentId", failure)
            } finally {
                refreshSelection()
                mutableState.value = mutableState.value.copy(pdfIndexingDocumentIds = mutableState.value.pdfIndexingDocumentIds - documentId)
                if (pendingPdfIndexDocumentIds.remove(documentId)) indexPdfText(documentId)
            }
        }
    }

    fun recognizePageImages(
        documentId: String,
        pageId: String,
        languageTag: String,
        onComplete: (Result<Int>) -> Unit = {},
    ) {
        if (pageId in mutableState.value.imageOcrPageIds) return
        val snapshot = store.get(documentId)?.pages?.firstOrNull { it.id == pageId } ?: return
        mutableState.value = mutableState.value.copy(imageOcrPageIds = mutableState.value.imageOcrPageIds + pageId)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    recognizeImages(snapshot, languageTag)
                }
            }
            result.getOrNull()?.let { blocks ->
                val fingerprint = ImageOcrIndex.fingerprint(snapshot)
                updatePage(documentId, pageId) { current ->
                    if (ImageOcrIndex.fingerprint(current) != fingerprint) current
                    else current.copy(
                        recognizedTextBlocks = current.recognizedTextBlocks.filterNot { it.source == RecognizedTextSource.IMAGE_OCR } + blocks,
                        imageOcrFingerprint = fingerprint,
                    )
                }
            }
            mutableState.value = mutableState.value.copy(imageOcrPageIds = mutableState.value.imageOcrPageIds - pageId)
            onComplete(result.map(List<RecognizedTextBlock>::size))
        }
    }

    fun recognizeDocumentText(
        documentId: String,
        languageTag: String,
        onComplete: (Result<Int>) -> Unit = {},
    ) {
        if (documentId in mutableState.value.textRecognitionDocumentIds) return
        val snapshot = store.get(documentId) ?: return
        mutableState.value = mutableState.value.copy(textRecognitionDocumentIds = mutableState.value.textRecognitionDocumentIds + documentId)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    snapshot.pages.associate { page ->
                        page.id to (recognizeImages(page, languageTag) + recognizeHandwriting(page, languageTag))
                    }
                }
            }
            result.getOrNull()?.let { recognizedPages ->
                update(documentId) { current ->
                    current.copy(pages = current.pages.map { page ->
                        val snapshotPage = snapshot.pages.firstOrNull { it.id == page.id } ?: return@map page
                        val recognized = recognizedPages[page.id] ?: return@map page
                        val imageFingerprint = ImageOcrIndex.fingerprint(snapshotPage)
                        val imagesStillCurrent = ImageOcrIndex.fingerprint(page) == imageFingerprint
                        val inkFingerprint = HandwritingIndex.fingerprint(snapshotPage)
                        val inkStillCurrent = HandwritingIndex.fingerprint(page) == inkFingerprint
                        fun current(source: RecognizedTextSource) =
                            if (source == RecognizedTextSource.IMAGE_OCR) imagesStillCurrent else inkStillCurrent
                        page.copy(
                            recognizedTextBlocks = page.recognizedTextBlocks.filterNot { block -> current(block.source) } +
                                recognized.filter { block -> current(block.source) },
                            imageOcrFingerprint = if (imagesStillCurrent) imageFingerprint else page.imageOcrFingerprint,
                            handwritingIndexFingerprint = if (inkStillCurrent) inkFingerprint else page.handwritingIndexFingerprint,
                        )
                    }, updatedAt = System.currentTimeMillis())
                }
            }
            mutableState.value = mutableState.value.copy(textRecognitionDocumentIds = mutableState.value.textRecognitionDocumentIds - documentId)
            onComplete(result.map { pages -> pages.values.sumOf(List<RecognizedTextBlock>::size) })
        }
    }

    /** Adds a recognised handwriting line as a text object; the ink stays (lasso > Convert to text replaces it). */
    fun convertRecognizedHandwritingToText(documentId: String, pageId: String, blockId: String) {
        updatePage(documentId, pageId) { page ->
            val block = page.recognizedTextBlocks.firstOrNull {
                it.id == blockId && it.source == RecognizedTextSource.HANDWRITING
            } ?: return@updatePage page
            val bounds = block.bounds
            val element = PageElement.Text(
                x = bounds.left,
                y = bounds.top,
                width = ((bounds.right - bounds.left) * page.width).coerceAtLeast(160f),
                height = ((bounds.bottom - bounds.top) * page.height).coerceAtLeast(72f),
                text = block.text,
                textSize = ((bounds.bottom - bounds.top) * page.height * .72f).coerceIn(24f, 96f),
                layerId = app.inkloom.document.LayerDeletion.defaultLayerId(page),
            )
            page.copy(
                elements = page.elements + element,
                recognizedTextBlocks = page.recognizedTextBlocks.filterNot { it.id == blockId },
                handwritingIndexFingerprint = page.handwritingIndexFingerprint,
            )
        }
    }

    /**
     * Read-modify-write under the store's lock, so a background writer (PDF index, page import,
     * fill upgrade) cannot land between the read and the save and be overwritten.
     */
    private fun update(id: String, transform: (InkDocument) -> InkDocument) {
        var spine = false
        val changed = store.exclusive {
            val document = store.get(id) ?: return@exclusive false
            // However pages were added, moved or copied, a comic's covers stay at its ends.
            val updated = transform(document).let { next ->
                if (next.pages === document.pages) next else next.copy(pages = app.inkloom.document.ComicCovers.ordered(next.pages))
            }
            if (updated != document) store.save(updated)
            spine = updated != document && app.inkloom.document.ComicCovers.spineMoves(document, updated)
            updated != document
        }
        if (changed) { automation.committed(id, null); refreshSelection() }
        if (spine) resizeSpreadCover(id)
    }

    /** The spread cover widened or narrowed to the spine its body pages now need, in the background. */
    private fun resizeSpreadCover(documentId: String) {
        val setup = store.get(documentId)?.comic ?: return
        resizeComicPages(documentId, setup) { it.cover == app.inkloom.document.CoverPage.SPREAD }
    }
    /** One page changes: only that page is written (to the journal), never the whole notebook. */
    private fun updatePage(documentId: String, pageId: String, transform: (InkPage) -> InkPage) {
        val changed = store.updatePage(documentId, pageId) { page ->
            app.inkloom.document.LayerSoloStructure.reconcile(page, transform(page))
        }
        if (changed) { automation.committed(documentId, pageId); refreshSelection() }
    }
    private fun refresh(recovered: Int = mutableState.value.recoveredOperations) {
        val documents=store.list()
        queueDocumentUpgrades(documents)
        val unreadable = runCatching { store.unreadableCheckpoints() }.getOrDefault(emptySet())
        mutableState.value=mutableState.value.copy(documents=documents,folders=loadFolders(),recoveredOperations=recovered,
            migratingLegacyFills=mutableState.value.selectedDocumentId in pendingDocumentUpgrades, unreadableCount = unreadable.size,
            unreadableNotice = !unreadableNoticeDismissed && unreadableNotice.shouldAnnounce(unreadable))
    }

    private var unreadableNoticeDismissed = false

    /** Closes the notice for this run, or with [mute] for good as far as these notebooks go. */
    fun dismissUnreadableNotice(mute: Boolean) {
        unreadableNoticeDismissed = true
        if (mute) runCatching { unreadableNotice.mute(store.unreadableCheckpoints()) }
        mutableState.value = mutableState.value.copy(unreadableNotice = false)
    }

    suspend fun unreadableNotebooks(): List<app.inkloom.document.UnreadableNotebook> = withContext(Dispatchers.IO) { store.unreadableNotebooks() }

    /** A notebook that does not open, exported as it is, in the background. */
    fun exportUnreadableNotebook(id: String, uri: Uri, onComplete: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            onComplete(withContext(Dispatchers.IO) {
                runCatching { assets.exportUnreadable(store.unreadableSource(id) ?: error("This notebook is no longer available"), uri) }
            })
        }
    }
    private fun refreshSelection() {
        refresh()
        mutableState.value.selectedDocumentId?.let { id ->
            val document=store.get(id)
            if(document==null) mutableState.value=mutableState.value.copy(selectedDocumentId=null,selectedPageId=null)
            else {
                val pageId=mutableState.value.selectedPageId?.takeIf { candidate -> document.pages.any { it.id==candidate } }
                    ?: document.pages.firstOrNull()?.id
                mutableState.value=mutableState.value.copy(selectedPageId=pageId)
                pageId?.let { notebookResumeStore.remember(id,it) }
            }
        }
    }

    private suspend fun recognizeImages(page: InkPage, languageTag: String): List<RecognizedTextBlock> = buildList {
        if (page.background is PageBackground.Image || (page.background is PageBackground.Pdf && page.pdfTextBlocks.isEmpty())) {
            val bitmap = assets.renderBackgroundForOcr(page)
            try {
                val crop = PageCropTransform.normalized(page.crop)
                addAll(textRecognition.recognizeBitmap(bitmap, "background", languageTag).map { block ->
                    val b = block.bounds
                    block.copy(bounds = PdfTextBounds(crop.left + b.left*(crop.right-crop.left), crop.top + b.top*(crop.bottom-crop.top),
                        crop.left + b.right*(crop.right-crop.left), crop.top + b.bottom*(crop.bottom-crop.top)))
                })
            } finally { bitmap.recycle() }
        }
        page.elements.filterIsInstance<PageElement.Image>().forEach { image ->
            val file = File(image.assetPath)
            if (file.isFile) {
                addAll(textRecognition.recognizeImage(file, image.id, languageTag).mapNotNull { block ->
                    RecognizedTextGeometry.mapImageBlock(page, image, block)
                })
            }
        }
    }

    /**
     * Indexes the page's handwriting for search: only the ink layers, on plain paper, so PDF text,
     * images and text objects (indexed elsewhere) are not read twice.
     */
    private suspend fun recognizeHandwriting(page: InkPage, languageTag: String): List<RecognizedTextBlock> {
        if (page.layers.none { it.isPaintSurfaceLayer() && it.visible && it.rasterTileSurface != null }) return emptyList()
        val inkOnly = page.copy(background = PageBackground.Paper(), backgroundFrame = null, elements = emptyList())
        val bitmap = assets.renderPageBitmap(inkOnly, HANDWRITING_OCR_WIDTH)
        return try {
            val crop = PageCropTransform.normalized(page.crop)
            textRecognition.recognizeBitmap(bitmap, "handwriting", languageTag).map { block ->
                val b = block.bounds
                block.copy(source = RecognizedTextSource.HANDWRITING, bounds = PdfTextBounds(
                    crop.left + b.left * (crop.right - crop.left), crop.top + b.top * (crop.bottom - crop.top),
                    crop.left + b.right * (crop.right - crop.left), crop.top + b.bottom * (crop.bottom - crop.top)))
            }
        } finally { bitmap.recycle() }
    }

    /** A page's objects copied with new ids, each balloon still holding its own text. */
    private fun copiedElements(elements: List<PageElement>): List<PageElement> =
        app.inkloom.document.BalloonLinks.copied(elements) { copyElement(it) }

    private fun copyElement(element: PageElement): PageElement = when (element) {
        is PageElement.Text -> element.copy(id = java.util.UUID.randomUUID().toString())
        is PageElement.Sticky -> element.copy(id = java.util.UUID.randomUUID().toString())
        is PageElement.Shape -> element.copy(id = java.util.UUID.randomUUID().toString())
        is PageElement.Image -> element.copy(id = java.util.UUID.randomUUID().toString())
        is PageElement.Fill -> element.copy(id = java.util.UUID.randomUUID().toString())
        is PageElement.Link -> element.copy(id = java.util.UUID.randomUUID().toString())
        is PageElement.Balloon -> element.copy(id = java.util.UUID.randomUUID().toString(), textId = null)
    }

    private fun PageElement.withLayer(layerId: String): PageElement = when (this) {
        is PageElement.Text -> copy(layerId = layerId)
        is PageElement.Sticky -> copy(layerId = layerId)
        is PageElement.Shape -> copy(layerId = layerId)
        is PageElement.Image -> copy(layerId = layerId)
        is PageElement.Fill -> copy(layerId = layerId)
        is PageElement.Link -> copy(layerId = layerId)
        is PageElement.Balloon -> copy(layerId = layerId)
    }

    private fun PageElement.offsetBy(dx: Float, dy: Float): PageElement = when (this) {
        is PageElement.Text -> copy(x = (x + dx).coerceIn(0f, .95f), y = (y + dy).coerceIn(0f, .95f))
        is PageElement.Sticky -> copy(x = (x + dx).coerceIn(0f, .95f), y = (y + dy).coerceIn(0f, .95f))
        is PageElement.Shape -> copy(x = (x + dx).coerceIn(0f, .95f), y = (y + dy).coerceIn(0f, .95f))
        is PageElement.Image -> copy(x = (x + dx).coerceIn(0f, .95f), y = (y + dy).coerceIn(0f, .95f))
        is PageElement.Fill -> copy(x = (x + dx).coerceIn(0f, .95f), y = (y + dy).coerceIn(0f, .95f))
        is PageElement.Link -> copy(x = (x + dx).coerceIn(0f, .95f), y = (y + dy).coerceIn(0f, .95f))
        is PageElement.Balloon -> copy(x = (x + dx).coerceIn(0f, .95f), y = (y + dy).coerceIn(0f, .95f))
    }

    /** Every refresh (each pen-up) asks for the folders; parse library.json only when it changed. */
    private var cachedFolders: Pair<Pair<Long, Long>, List<InkFolder>>? = null
    private fun loadFolders(): List<InkFolder> {
        if (!indexFile.isFile) return emptyList()
        val stamp = indexFile.lastModified() to indexFile.length()
        cachedFolders?.let { (cachedStamp, folders) -> if (cachedStamp == stamp) return folders }
        return runCatching { json.decodeFromString<List<InkFolder>>(indexFile.readText()) }
            .onSuccess { cachedFolders = stamp to it }
            .getOrElse { failure ->
                // The next folder edit rewrites the index, so keep the unreadable one beside it.
                android.util.Log.e("Inkloom", "Folder index unreadable", failure)
                val kept = File(indexFile.parentFile, "library.json.unreadable")
                if (!kept.exists()) runCatching { indexFile.copyTo(kept) }
                emptyList()
            }
    }
    private fun saveFolders(folders: List<InkFolder>) {
        val temporary = File(indexFile.parentFile, ".library.json.tmp")
        temporary.writeText(json.encodeToString(folders))
        if (!temporary.renameTo(indexFile)) { indexFile.writeText(temporary.readText()); temporary.delete() }
        cachedFolders = (indexFile.lastModified() to indexFile.length()) to folders
    }

    private fun normalizeTags(tags: List<String>): List<String> = tags.map(String::trim).filter(String::isNotBlank).distinctBy(String::lowercase).take(24)
}
