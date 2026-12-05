package app.inkloom.document

import app.inkloom.engine.v5.storage.PixelTileArchiveCodec
import app.inkloom.engine.v5.storage.PixelTileArchiveStore
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Every asset path a page refers to, rewritten by [file] and [raster]: one walk for export, verification and restore. */
internal object PageAssetPaths {
    fun map(page: InkPage, file: (String) -> String, raster: (RasterTileSurfaceRef) -> RasterTileSurfaceRef): InkPage = page.copy(
        colorManagement = page.colorManagement.mapAssets(file),
        background = background(page.background, file),
        savedSelections = page.savedSelections.map { it.copy(surface = it.surface.copy(assetPath = file(it.surface.assetPath))) },
        layers = page.layers.map { layer ->
            layer.copy(rasterTileSurface = layer.rasterTileSurface?.let(raster), generator = layer.generator?.mapAsset(file),
                mask = layer.mask?.copy(surface = layer.mask.surface?.let { it.copy(assetPath = file(it.assetPath)) }))
        },
        elements = page.elements.map { element(it, file) },
        audioTracks = page.audioTracks.map { it.copy(assetPath = file(it.assetPath)) },
    )

    fun background(background: PageBackground, file: (String) -> String): PageBackground = when (background) {
        is PageBackground.Paper -> background
        is PageBackground.Pdf -> background.copy(assetPath = file(background.assetPath))
        is PageBackground.Image -> background.copy(assetPath = file(background.assetPath))
    }

    fun element(element: PageElement, file: (String) -> String): PageElement = when (element) {
        is PageElement.Image -> element.copy(assetPath = file(element.assetPath), movie = element.movie?.let { it.copy(assetPath = file(it.assetPath)) })
        is PageElement.Fill -> element.copy(maskAssetPath = file(element.maskAssetPath))
        is PageElement.Shape -> element.copy(maskAssetPath = element.maskAssetPath?.let(file))
        else -> element
    }
}

/** Collects the files a portable archive needs, content-addressed under their category folders. */
internal class PortableAssetWriter(filesRoot: File) {
    private val pixelTileStore = PixelTileArchiveStore(File(filesRoot, "${PortableArchive.DOCUMENT_ASSETS}/pixel-tiles"))
    private val assets = linkedMapOf<String, File>()

    fun file(path: String?, folder: String): String? {
        if (path.isNullOrBlank()) return null
        val source = File(path)
        require(source.isFile) { "Backup asset is missing: ${source.name}" }
        require(source.length() <= PortableArchive.MAX_SINGLE_ASSET_BYTES) { "Backup asset is too large: ${source.name}" }
        val extension = source.extension.lowercase().filter(Char::isLetterOrDigit).take(12)
        val entry = "$folder/${PortableArchive.sha256(source)}${extension.takeIf(String::isNotBlank)?.let { ".$it" }.orEmpty()}"
        assets.putIfAbsent(entry, source)
        return entry
    }

    fun raster(reference: RasterTileSurfaceRef?): RasterTileSurfaceRef? {
        if (reference == null) return null
        val files = pixelTileStore.referencedFiles(File(reference.manifestAssetPath))
        files.forEach { source ->
            require(source.length() <= PortableArchive.MAX_SINGLE_ASSET_BYTES) { "Backup tile asset is too large: ${source.name}" }
            val kind = when (source.parentFile?.name) {
                "manifests" -> "manifests"
                "blobs" -> "blobs"
                else -> error("Raster tile asset escaped its store")
            }
            assets.putIfAbsent("${PortableArchive.DOCUMENT_ASSETS}/pixel-tiles/$kind/${source.name}", source)
        }
        val metadata = pixelTileStore.inspect(files.first())
        require(metadata.surfaceId == reference.surfaceId && metadata.logicalWidth == reference.logicalWidth &&
            metadata.logicalHeight == reference.logicalHeight && metadata.tileSize == reference.tileSize &&
            metadata.revision == reference.revision) { "Backup raster tile reference does not match its manifest" }
        return reference.copy(manifestAssetPath = "${PortableArchive.DOCUMENT_ASSETS}/pixel-tiles/manifests/${files.first().name}")
    }

    fun page(page: InkPage): InkPage = PageAssetPaths.map(page, { requireNotNull(file(it, PortableArchive.DOCUMENT_ASSETS)) }, { requireNotNull(raster(it)) })

    fun writeTo(zip: ZipOutputStream) {
        assets.toSortedMap().forEach { (entryName, source) ->
            zip.putNextEntry(ZipEntry(entryName))
            source.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }
}

/**
 * Reads assets out of an extracted archive in [staging]: [verify] checks without publishing anything,
 * [retained] copies a verified file into the app's storage under [filesRoot].
 */
internal class PortableAssetReader(private val staging: File, private val filesRoot: File) {
    private val pixelTileStore = PixelTileArchiveStore(File(filesRoot, "${PortableArchive.DOCUMENT_ASSETS}/pixel-tiles"))

    /** The staged file for [path], after checking its category, containment and content hash. */
    fun staged(path: String, folder: String): File {
        val relative = PortableArchive.safePath(path)
        require(relative.startsWith("$folder/")) { "Backup asset is in the wrong category: $relative" }
        val source = File(staging, relative)
        require(source.canonicalPath.startsWith(staging.canonicalPath + File.separator) && source.isFile) { "Backup is missing $relative" }
        val expected = source.name.substringBefore('.')
        require(expected.length == 64 && expected == PortableArchive.sha256(source)) { "Backup asset failed its integrity check: $relative" }
        return source
    }

    fun verify(path: String?, folder: String) { if (!path.isNullOrBlank()) staged(path, folder) }

    fun verifyRaster(reference: RasterTileSurfaceRef?) {
        if (reference == null) return
        val relative = PortableArchive.safePath(reference.manifestAssetPath)
        require(relative.startsWith("${PortableArchive.DOCUMENT_ASSETS}/pixel-tiles/manifests/")) { "Backup raster manifest is in the wrong category" }
        val source = File(staging, relative)
        require(source.isFile && source.canonicalPath.startsWith(staging.canonicalPath + File.separator)) { "Backup is missing $relative" }
        val expected = source.name.substringBefore('.')
        require(expected.length == 64 && expected == PortableArchive.sha256(source)) { "Backup raster manifest failed its integrity check" }
        val metadata = PixelTileArchiveCodec.inspect(source.readText())
        require(metadata.surfaceId == reference.surfaceId && metadata.logicalWidth == reference.logicalWidth &&
            metadata.logicalHeight == reference.logicalHeight && metadata.tileSize == reference.tileSize &&
            metadata.revision == reference.revision) { "Backup raster reference does not match its manifest" }
        val blobs = "${PortableArchive.DOCUMENT_ASSETS}/pixel-tiles/blobs"
        metadata.blobHashes.forEach { hash -> verify("$blobs/$hash.tile", blobs) }
        PixelTileArchiveCodec.decode(source.readText()) { hash -> File(staging, "$blobs/$hash.tile").readBytes() }
    }

    fun verifyPage(page: InkPage) {
        PageAssetPaths.map(page, { verify(it, PortableArchive.DOCUMENT_ASSETS); it }, { verifyRaster(it); it })
    }

    fun retained(relativePath: String?, folder: String): String? {
        if (relativePath.isNullOrBlank()) return null
        val source = staged(relativePath, folder)
        val target = File(File(filesRoot, folder).apply { mkdirs() }, source.name)
        if (!target.exists()) source.copyTo(target)
        return target.absolutePath
    }

    fun retainedRaster(reference: RasterTileSurfaceRef?): RasterTileSurfaceRef? {
        if (reference == null) return null
        val relative = PortableArchive.safePath(reference.manifestAssetPath)
        require(relative.startsWith("${PortableArchive.DOCUMENT_ASSETS}/pixel-tiles/manifests/")) { "Backup raster manifest is in the wrong category" }
        val sourceManifest = File(staging, relative)
        require(sourceManifest.canonicalPath.startsWith(staging.canonicalPath + File.separator) && sourceManifest.isFile) { "Backup is missing $relative" }
        val importedManifest = pixelTileStore.import(sourceManifest.readText()) { hash ->
            File(staging, "${PortableArchive.DOCUMENT_ASSETS}/pixel-tiles/blobs/$hash.tile").takeIf(File::isFile)?.readBytes()
        }
        val metadata = pixelTileStore.inspect(importedManifest)
        require(metadata.surfaceId == reference.surfaceId && metadata.logicalWidth == reference.logicalWidth &&
            metadata.logicalHeight == reference.logicalHeight && metadata.tileSize == reference.tileSize &&
            metadata.revision == reference.revision) { "Backup raster tile reference does not match its verified manifest" }
        return reference.copy(manifestAssetPath = importedManifest.absolutePath)
    }

    fun restorePage(page: InkPage): InkPage =
        PageAssetPaths.map(page, { requireNotNull(retained(it, PortableArchive.DOCUMENT_ASSETS)) }, { requireNotNull(retainedRaster(it)) })
}

/** Zip extraction and hashing shared by library backups and material packages. */
internal object PortableArchive {
    const val DOCUMENT_ASSETS = "document-assets"
    /** A whole library backup or package unpacked, and so also one file in it (an imported movie can be large). */
    const val MAX_EXPANDED_BYTES = 4L * 1024 * 1024 * 1024
    const val MAX_SINGLE_ASSET_BYTES = MAX_EXPANDED_BYTES

    /** Extracts [input] into [staging]; only entries [allowed] accepts, within the entry and size limits. */
    fun extract(input: InputStream, staging: File, maxEntries: Int, maxBytes: Long, allowed: (String) -> Boolean) {
        check(extractUntilCut(input, staging, maxEntries, maxBytes, allowed)) { damagedFileMessage("backup") }
    }

    /**
     * [extract] that stops where the archive is cut off (an interrupted copy or download), leaving
     * the entries before the cut and dropping the one it falls in; returns whether it was whole.
     */
    fun extractUntilCut(input: InputStream, staging: File, maxEntries: Int, maxBytes: Long, allowed: (String) -> Boolean): Boolean {
        var entryCount = 0
        var expandedBytes = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = try { zip.nextEntry } catch (cut: java.io.IOException) { return false } ?: break
                entryCount += 1
                require(entryCount <= maxEntries) { "Backup contains too many entries" }
                val normalized = safePath(entry.name)
                require(allowed(normalized)) { "Backup contains an unsupported entry" }
                if (!entry.isDirectory) {
                    val target = File(staging, normalized)
                    require(target.canonicalPath.startsWith(staging.canonicalPath + File.separator)) { "Backup path escapes its container" }
                    target.parentFile?.mkdirs()
                    target.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = try { zip.read(buffer) } catch (cut: java.io.IOException) { target.delete(); return false }
                            if (count < 0) break
                            expandedBytes += count
                            require(expandedBytes <= maxBytes) { "Backup expands beyond the safety limit" }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                try { zip.closeEntry() } catch (cut: java.io.IOException) { return false }
            }
        }
        return true
    }

    fun safePath(path: String): String {
        val normalized = path.replace('\\', '/')
        require(normalized.isNotBlank() && !normalized.startsWith('/') && normalized.split('/').none { it.isBlank() || it == "." || it == ".." }) { "Backup contains an unsafe path" }
        return normalized
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
