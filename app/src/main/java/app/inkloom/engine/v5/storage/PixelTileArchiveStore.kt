package app.inkloom.engine.v5.storage

import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.TileBacking
import app.inkloom.engine.v5.surface.TilePixels
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Manifests already read and checked, by file. A manifest is named by its content and replaced
 * only whole, so one that still has its length and time is the one read before. Opening a file
 * reads each layer's manifest several times over (the canvas, the layer list, the navigator, each
 * inspecting it first); without this every one of them built the whole text again.
 */
private object ParsedManifests {
    /** About 4 MB of entries at most: many page-sized layers, or a few very large ones. */
    private const val MAX_TILES = 16_384

    private class Entry(val length: Long, val modified: Long, val parsed: PixelTileArchiveCodec.Parsed)

    private val entries = LinkedHashMap<String, Entry>(16, .75f, true)
    private var tiles = 0

    @Synchronized
    fun of(file: File, read: () -> PixelTileArchiveCodec.Parsed): PixelTileArchiveCodec.Parsed {
        val length = file.length()
        val modified = file.lastModified()
        entries[file.path]?.takeIf { it.length == length && it.modified == modified }?.let { return it.parsed }
        return read().also { keep(file, it) }
    }

    /** [parsed] is what [file], just written, says. */
    @Synchronized
    fun keep(file: File, parsed: PixelTileArchiveCodec.Parsed) {
        entries.put(file.path, Entry(file.length(), file.lastModified(), parsed))?.let { tiles -= it.parsed.tileCount }
        tiles += parsed.tileCount
        val eldest = entries.entries.iterator()
        while (tiles > MAX_TILES && entries.size > 1) {
            tiles -= eldest.next().value.parsed.tileCount
            eldest.remove()
        }
    }
}

/** Atomic file store for [PixelTileArchiveCodec] manifests and immutable tile blobs. */
internal class PixelTileArchiveStore(
    root: File,
    /** Tiles read or written earlier that are still on screen somewhere. */
    private val decodedTiles: DecodedTileCache = DecodedTileCache.shared,
    /**
     * Tiles read from or written to this store may leave memory and be read back from their
     * blobs. Only for the library's own store, whose blobs stay while any tile needs them; a
     * temporary store (an import being checked) is deleted under its tiles.
     */
    private val pageable: Boolean = false,
) {
    private val rootDirectory = root.canonicalFile
    private val manifestDirectory = File(rootDirectory, "manifests")
    private val blobDirectory = File(rootDirectory, "blobs")
    private val monitor = Any()
    internal var lastSaveMetrics: SaveMetrics? = null
        private set

    init {
        require(rootDirectory.mkdirs() || rootDirectory.isDirectory) { "Could not create pixel tile store" }
        require(manifestDirectory.mkdirs() || manifestDirectory.isDirectory) { "Could not create tile manifest store" }
        require(blobDirectory.mkdirs() || blobDirectory.isDirectory) { "Could not create tile blob store" }
    }

    /** Blobs are durable before the manifest is atomically published. */
    fun save(snapshot: PixelTileSurfaceSnapshot, previousManifest: File? = null): File = synchronized(monitor) {
        val encoded = previousManifest?.let { previous ->
            val safePrevious = requireInside(manifestDirectory, previous)
            require(safePrevious.isFile) { "Incremental tile manifest does not exist" }
            PixelTileArchiveCodec.encodeIncremental(snapshot, parsed(safePrevious), decodedTiles, ::storedBlob)
        } ?: PixelTileArchiveCodec.encode(snapshot, decodedTiles, ::storedBlob)
        var writtenBlobCount = 0
        encoded.blobs.forEach { (hash, bytes) ->
            require(hash == sha256(bytes)) { "Codec returned a mismatched tile hash" }
            val target = File(blobDirectory, "$hash.tile")
            // A damaged blob is replaced by these verified bytes, so one bad file cannot block
            // every later save that holds the same tile.
            if (!target.exists() || target.length() != bytes.size.toLong() || sha256(target.readBytes()) != hash) {
                atomicWrite(target, bytes)
                writtenBlobCount++
            }
        }

        val finalMetadata = PixelTileArchiveCodec.inspect(encoded.parsed)
        finalMetadata.blobHashes.forEach { hash ->
            require(File(blobDirectory, "$hash.tile").isFile) {
                "Incremental manifest references missing tile blob $hash"
            }
        }

        val manifestBytes = encoded.manifest.encodeToByteArray()
        val manifestHash = sha256(manifestBytes)
        val manifestFile = File(manifestDirectory, "$manifestHash.surface.json")
        if (!manifestFile.exists() || !manifestFile.readBytes().contentEquals(manifestBytes)) {
            atomicWrite(manifestFile, manifestBytes)
        }
        ParsedManifests.keep(manifestFile, encoded.parsed)
        // The blobs are written: the tiles just saved may now leave memory and come back from them.
        if (pageable) encoded.written.forEach { written ->
            written.tile.attachBacking(blobBacking(written.hash, written.rawCrc32))
        }
        lastSaveMetrics = SaveMetrics(
            encodedTileCount = encoded.encodedTileCount,
            reusedTileCount = encoded.reusedTileCount,
            writtenBlobCount = writtenBlobCount,
        )
        manifestFile
    }

    fun load(manifestFile: File, skip: (PixelTileKey) -> Boolean = { false }): PixelTileSurface = synchronized(monitor) {
        val safeManifest = requireInside(manifestDirectory, manifestFile)
        require(safeManifest.isFile) { "Tile manifest does not exist" }
        PixelTileArchiveCodec.decode(parsed(safeManifest), skip, { hash ->
            val blob = File(blobDirectory, "$hash.tile")
            if (blob.isFile) blob.readBytes() else null
        }, decodedTiles, if (pageable) ::onDiskBacking else null)
    }

    /**
     * The tiles of a saved surface that touch [area] (its own pixels), made [factor] times smaller,
     * for small pictures of it: only tiles not made smaller before are read.
     */
    fun loadReduced(manifestFile: File, factor: Int, area: PixelRect, reduced: ReducedTileCache = ReducedTileCache.shared): PixelTileSurface {
        val safeManifest = requireInside(manifestDirectory, manifestFile)
        val parsed = synchronized(monitor) {
            require(safeManifest.isFile) { "Tile manifest does not exist" }
            parsed(safeManifest)
        }
        return reduced.surface(parsed, factor, area) { skip -> load(safeManifest, skip).snapshot() }
    }

    private fun blobBacking(hash: String, rawCrc32: String): TileBacking = File(blobDirectory, "$hash.tile").let { blob ->
        BlobTileBacking(blob, hash, rawCrc32, blob.length().toInt())
    }

    /** The blob of this store a tile comes back from, if it has one. */
    private fun storedBlob(tile: TilePixels): PixelTileArchiveCodec.StoredBlob? = (tile.backing as? BlobTileBacking)?.storedIn(blobDirectory)

    /** A way back to a tile's blob, if the blob is there whole; else the tile is read now (and fails as before). */
    private fun onDiskBacking(entry: PixelTileArchiveCodec.TileEntry): TileBacking? {
        val blob = File(blobDirectory, "${entry.blobSha256}.tile")
        if (blob.length() != entry.compressedBytes.toLong()) return null
        return BlobTileBacking(blob, entry.blobSha256, entry.rawCrc32, entry.compressedBytes)
    }

    /** Verifies a portable archive closure and republishes it under this store's ownership. */
    fun import(manifestText: String, resolveBlob: (sha256: String) -> ByteArray?): File = synchronized(monitor) {
        val surface = PixelTileArchiveCodec.decode(manifestText, resolveBlob)
        save(surface.snapshot())
    }

    /** Verifies a manifest envelope and returns its document-facing identity. */
    fun inspect(manifestFile: File): PixelTileArchiveCodec.Metadata = synchronized(monitor) {
        val safeManifest = requireInside(manifestDirectory, manifestFile)
        require(safeManifest.isFile) { "Tile manifest does not exist" }
        PixelTileArchiveCodec.inspect(parsed(safeManifest))
    }

    private fun parsed(safeManifest: File): PixelTileArchiveCodec.Parsed =
        ParsedManifests.of(safeManifest) { PixelTileArchiveCodec.parse(safeManifest.readText()) }

    /**
     * Resolves every immutable file needed to reopen a surface. This is the single tracing boundary
     * used by bundle export, library backup, and asset garbage collection.
     */
    fun referencedFiles(manifestFile: File): List<File> = synchronized(monitor) {
        val safeManifest = requireInside(manifestDirectory, manifestFile)
        require(safeManifest.isFile) { "Tile manifest does not exist" }
        val metadata = PixelTileArchiveCodec.inspect(parsed(safeManifest))
        listOf(safeManifest) + metadata.blobHashes.sorted().map { hash ->
            File(blobDirectory, "$hash.tile").also { blob ->
                require(blob.isFile) { "Retained tile blob $hash does not exist" }
                require(sha256(blob.readBytes()) == hash) { "Retained tile blob $hash failed integrity verification" }
            }
        }
    }

    /**
     * Removes unreferenced manifests and blobs. Callers must supply every manifest still reachable
     * from documents, checkpoints, backups, and retained undo before invoking this method.
     */
    fun garbageCollect(retainedManifests: Collection<File>): GarbageCollectionResult = synchronized(monitor) {
        val retainedManifestPaths = retainedManifests.mapTo(hashSetOf()) {
            requireInside(manifestDirectory, it).canonicalPath
        }
        val retainedBlobHashes = linkedSetOf<String>()
        retainedManifestPaths.forEach { path ->
            val manifest = File(path)
            require(manifest.isFile) { "Retained tile manifest does not exist" }
            retainedBlobHashes += PixelTileArchiveCodec.inspect(manifest.readText()).blobHashes
        }
        retainedBlobHashes.forEach { hash ->
            require(File(blobDirectory, "$hash.tile").isFile) { "Retained tile blob $hash does not exist" }
        }

        var manifestsDeleted = 0
        manifestDirectory.listFiles().orEmpty().filter(File::isFile).forEach { file ->
            if (file.canonicalPath !in retainedManifestPaths && file.delete()) manifestsDeleted++
        }
        var blobsDeleted = 0
        blobDirectory.listFiles().orEmpty().filter(File::isFile).forEach { file ->
            val hash = file.name.removeSuffix(".tile")
            // A tile whose pixels left memory comes back from its blob, referenced or not.
            if (hash !in retainedBlobHashes && !BlobTileBacking.inUse(hash) && file.delete()) blobsDeleted++
        }
        GarbageCollectionResult(manifestsDeleted, blobsDeleted)
    }

    data class GarbageCollectionResult(val manifestsDeleted: Int, val blobsDeleted: Int)
    data class SaveMetrics(
        val encodedTileCount: Int,
        val reusedTileCount: Int,
        val writtenBlobCount: Int,
    )

    private fun atomicWrite(target: File, bytes: ByteArray) {
        require(target.parentFile?.canonicalFile in setOf(manifestDirectory, blobDirectory)) {
            "Tile write escaped its store"
        }
        val temporary = File(target.parentFile, ".${target.name}.${System.nanoTime()}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(bytes)
                output.flush()
                output.fd.sync()
            }
            try {
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temporary.delete()
        }
    }

    private fun requireInside(parent: File, candidate: File): File {
        val safeParent = parent.canonicalFile
        val safeCandidate = candidate.canonicalFile
        require(safeCandidate.parentFile == safeParent) { "Tile path escaped its store" }
        return safeCandidate
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
