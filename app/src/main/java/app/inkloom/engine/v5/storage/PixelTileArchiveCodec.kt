package app.inkloom.engine.v5.storage

import app.inkloom.engine.v5.surface.Argb8888TileBuffer
import app.inkloom.engine.v5.surface.PixelTileBuffer
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.RgbaF16TileBuffer
import app.inkloom.engine.v5.surface.TileBacking
import app.inkloom.engine.v5.surface.TilePixels
import app.inkloom.engine.v5.surface.TileResidency
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Versioned, content-addressed persistence boundary for sparse premultiplied-ARGB tile surfaces.
 *
 * The manifest and every compressed tile blob are independently verified. Decoding has an exact
 * output bound, so a corrupted or hostile blob cannot expand beyond one declared tile. File IO and
 * atomic publication are intentionally owned by the document asset store, not this pure codec.
 */
internal object PixelTileArchiveCodec {
    private const val FORMAT = "inkloom-pixel-tiles-v5"
    private const val SCHEMA_VERSION = 5
    private const val RGBA8_CODEC = "zlib-int32-le"
    private const val F16_CODEC = "zlib-rgba-half4-le"
    private val SHA256_PATTERN = Regex("[0-9a-f]{64}")
    private val CRC32_PATTERN = Regex("[0-9a-f]{8}")
    private const val MAX_LOGICAL_DIMENSION = 65_536
    private const val MAX_RESIDENT_TILE_COUNT = 16_384
    private const val MAX_PERSISTED_GENERATION = Long.MAX_VALUE / 2L
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Envelope(
        val format: String,
        val schemaVersion: Int,
        val checksum: String,
        val payload: String,
    )

    @Serializable
    internal data class Manifest(
        val surfaceId: String,
        val logicalWidth: Int,
        val logicalHeight: Int,
        val tileSize: Int,
        val pixelFormat: String,
        val revision: Long,
        val tiles: List<TileEntry>,
    )

    @Serializable
    internal data class TileEntry(
        val column: Int,
        val row: Int,
        val generation: Long = -1L,
        val blobSha256: String,
        val codec: String,
        val uncompressedBytes: Int,
        val compressedBytes: Int,
        val rawCrc32: String,
    )

    data class Encoded(
        val manifest: String,
        /** Unique content-addressed blobs. Identical tile pixels share one entry. */
        val blobs: Map<String, ByteArray>,
        val encodedTileCount: Int,
        val reusedTileCount: Int,
        /** The published tiles written out, with the blob that now holds each. */
        val written: List<WrittenTile> = emptyList(),
        /** What [manifest] says, so it need not be read back to be used. */
        val parsed: Parsed,
    )

    data class WrittenTile(val hash: String, val codec: String, val rawCrc32: String, val tile: TilePixels)

    data class Metadata(
        val surfaceId: String,
        val logicalWidth: Int,
        val logicalHeight: Int,
        val tileSize: Int,
        val pixelFormat: PixelTileFormat,
        val revision: Long,
        val tileCount: Int,
        val blobHashes: Set<String>,
    )

    /** A manifest that has passed every check, so the same file need not be read and checked again. */
    class Parsed internal constructor(internal val manifest: Manifest) {
        val tileCount: Int get() = manifest.tiles.size
    }

    fun parse(manifestText: String): Parsed = Parsed(verifiedManifest(manifestText))

    fun encode(snapshot: PixelTileSurfaceSnapshot, decoded: DecodedTileCache? = null, stored: (TilePixels) -> StoredBlob? = { null }): Encoded =
        encode(snapshot, previous = null, decoded, stored)

    /** A blob that already holds a tile's pixels. */
    internal class StoredBlob(val hash: String, val rawCrc32: String, val compressedBytes: Int)

    /** Reuses immutable tile entries whose persisted generation still matches [snapshot]. */
    fun encodeIncremental(snapshot: PixelTileSurfaceSnapshot, previousManifest: String, decoded: DecodedTileCache? = null): Encoded =
        encodeIncremental(snapshot, parse(previousManifest), decoded)

    fun encodeIncremental(snapshot: PixelTileSurfaceSnapshot, previousManifest: Parsed, decoded: DecodedTileCache? = null,
                          stored: (TilePixels) -> StoredBlob? = { null }): Encoded {
        val previous = previousManifest.manifest
        require(previous.surfaceId == snapshot.surfaceId &&
            previous.logicalWidth == snapshot.logicalWidth &&
            previous.logicalHeight == snapshot.logicalHeight &&
            previous.tileSize == snapshot.tileSize &&
            previous.pixelFormat == snapshot.pixelFormat.manifestId
        ) { "Incremental base belongs to another pixel surface" }
        require(previous.revision <= snapshot.revision) { "Incremental base is newer than the snapshot" }
        return encode(snapshot, previous, decoded, stored)
    }

    private fun encode(snapshot: PixelTileSurfaceSnapshot, previous: Manifest?, decoded: DecodedTileCache?, stored: (TilePixels) -> StoredBlob?): Encoded {
        val codec = codecFor(snapshot.pixelFormat)
        val blobs = linkedMapOf<String, ByteArray>()
        val previousEntries = previous?.tiles.orEmpty().associateBy { PixelTileKey(it.column, it.row) }
        var encodedTileCount = 0
        var reusedTileCount = 0
        val written = mutableListOf<WrittenTile>()
        val tileEntries = snapshot.tileInfo
            .sortedWith(compareBy<app.inkloom.engine.v5.surface.PixelTileInfo> { it.key.row }.thenBy { it.key.column })
            .map { info ->
                previousEntries[info.key]?.takeIf { entry -> entry.generation == info.generation }?.let { entry ->
                    reusedTileCount++
                    return@map entry
                }
                // Pixels another surface saved here (a layer moved to a bigger page) are named again, not read.
                val blob = if (info.generation >= 0L) snapshot.tilePixelsAt(info.key)?.let(stored) else null
                if (blob != null) {
                    reusedTileCount++
                    return@map TileEntry(column = info.key.column, row = info.key.row, generation = info.generation, blobSha256 = blob.hash, codec = codec,
                        uncompressedBytes = Math.multiplyExact(snapshot.tileSize * snapshot.tileSize, snapshot.pixelFormat.bytesPerPixel),
                        compressedBytes = blob.compressedBytes, rawCrc32 = blob.rawCrc32)
                }
                // The tile is read where it is: a published tile is never written again.
                val raw = when (snapshot.pixelFormat) {
                    PixelTileFormat.PREMULTIPLIED_SRGB_8888 ->
                        requireNotNull(snapshot.readRgba8Tile(info.key) { encodeLittleEndian(it) })
                    PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 ->
                        requireNotNull(snapshot.readF16Tile(info.key) { encodeLittleEndian(it) })
                }
                val compressed = deflate(raw)
                val hash = sha256(compressed)
                blobs.putIfAbsent(hash, compressed)
                encodedTileCount++
                val rawCrc = crc32(raw)
                // A later read of this blob shows the live tile instead of decoding a second copy,
                // and the blob is where the tile's pixels come back from once they leave memory.
                // Preview tiles (negative generations) may still change, so they are left out.
                if (info.generation >= 0L) snapshot.tilePixelsAt(info.key)?.let { tile ->
                    decoded?.put(hash, codec, rawCrc, tile)
                    written += WrittenTile(hash, codec, rawCrc, tile)
                }
                TileEntry(
                    column = info.key.column,
                    row = info.key.row,
                    generation = info.generation,
                    blobSha256 = hash,
                    codec = codec,
                    uncompressedBytes = raw.size,
                    compressedBytes = compressed.size,
                    rawCrc32 = rawCrc,
                )
            }
        val manifest = Manifest(
            surfaceId = snapshot.surfaceId,
            logicalWidth = snapshot.logicalWidth,
            logicalHeight = snapshot.logicalHeight,
            tileSize = snapshot.tileSize,
            pixelFormat = snapshot.pixelFormat.manifestId,
            revision = snapshot.revision,
            tiles = tileEntries,
        )
        val payload = json.encodeToString(manifest)
        return Encoded(
            manifest = json.encodeToString(Envelope(FORMAT, SCHEMA_VERSION, crc32(payload.encodeToByteArray()), payload)),
            blobs = blobs,
            encodedTileCount = encodedTileCount,
            reusedTileCount = reusedTileCount,
            written = written,
            parsed = Parsed(manifest),
        )
    }

    fun decode(manifestText: String, resolveBlob: (sha256: String) -> ByteArray?): PixelTileSurface =
        decode(manifestText, { false }, resolveBlob)

    /**
     * [skip] leaves tiles out, for a caller that is about to overwrite them whole. A tile already
     * in [decoded] is shared instead of read and expanded again.
     */
    fun decode(
        manifestText: String,
        skip: (PixelTileKey) -> Boolean,
        resolveBlob: (sha256: String) -> ByteArray?,
        decoded: DecodedTileCache? = null,
    ): PixelTileSurface = decode(parse(manifestText), skip, resolveBlob, decoded)

    /**
     * [backingFor] gives each tile read from a blob a way back to it, so its pixels may leave
     * memory: only for blobs that stay where they are while the tile lives.
     */
    fun decode(
        parsed: Parsed,
        skip: (PixelTileKey) -> Boolean,
        resolveBlob: (sha256: String) -> ByteArray?,
        decoded: DecodedTileCache? = null,
        backingFor: ((entry: TileEntry) -> TileBacking?)? = null,
    ): PixelTileSurface {
        val manifest = parsed.manifest
        val pixelFormat = PixelTileFormat.fromManifestId(manifest.pixelFormat)
        val codec = codecFor(pixelFormat)
        val expectedBytes = Math.multiplyExact(
            Math.multiplyExact(manifest.tileSize, manifest.tileSize),
            pixelFormat.bytesPerPixel,
        )
        val restored = linkedMapOf<PixelTileKey, TilePixels>()
        val restoredGenerations = linkedMapOf<PixelTileKey, Long>()
        val pixelCount = manifest.tileSize * manifest.tileSize
        // One expansion buffer for the whole surface, not one per tile.
        var raw: ByteArray? = null
        manifest.tiles.forEach { entry ->
            require(entry.codec == codec) { "Unsupported tile codec ${entry.codec}" }
            require(entry.uncompressedBytes == expectedBytes) { "Unexpected tile byte capacity" }
            require(entry.compressedBytes > 0) { "Invalid compressed tile size" }
            val key = PixelTileKey(entry.column, entry.row)
            require(key !in restored) { "Duplicate tile key $key" }
            if (entry.generation >= 0L) restoredGenerations[key] = entry.generation
            require(entry.column >= 0 && entry.row >= 0 &&
                entry.column * manifest.tileSize.toLong() < manifest.logicalWidth &&
                entry.row * manifest.tileSize.toLong() < manifest.logicalHeight
            ) { "Tile $key is outside the logical surface" }
            if (skip(key)) {
                restoredGenerations.remove(key)
                return@forEach
            }
            decoded?.find(entry.blobSha256, entry.codec, entry.rawCrc32)
                ?.takeIf { it.format == pixelFormat && it.pixelCount == pixelCount }
                ?.let { shared ->
                    restored[key] = shared
                    return@forEach
                }
            // A tile with a way back to its blob is not read now: opening a many-layer file reads
            // only what is drawn, once, instead of every layer whole.
            backingFor?.invoke(entry)?.let { backing ->
                val tile = TilePixels.onDisk(pixelFormat, pixelCount, backing)
                decoded?.put(entry.blobSha256, entry.codec, entry.rawCrc32, tile)
                restored[key] = tile
                return@forEach
            }
            val blob = requireNotNull(resolveBlob(entry.blobSha256)) { "Missing tile blob ${entry.blobSha256}" }
            require(blob.size == entry.compressedBytes) { "Compressed tile size mismatch" }
            require(sha256(blob) == entry.blobSha256) { "Tile blob SHA-256 mismatch" }
            val expanded = raw ?: ByteArray(expectedBytes).also { raw = it }
            inflateExact(blob, expanded)
            require(crc32(expanded) == entry.rawCrc32) { "Tile raw CRC mismatch" }
            val tile = TilePixels(when (pixelFormat) {
                PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> Argb8888TileBuffer(decodeIntLittleEndian(expanded))
                PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 -> RgbaF16TileBuffer(decodeLongLittleEndian(expanded))
            })
            decoded?.put(entry.blobSha256, entry.codec, entry.rawCrc32, tile)
            restored[key] = tile
        }
        return PixelTileSurface.restoreTiles(
            logicalWidth = manifest.logicalWidth,
            logicalHeight = manifest.logicalHeight,
            tileSize = manifest.tileSize,
            surfaceId = manifest.surfaceId,
            revision = manifest.revision,
            pixelFormat = pixelFormat,
            tiles = restored,
            tileGenerations = restoredGenerations,
        )
    }

    /** One tile read back from its [blob], checked against the [rawCrc32] its manifest gave. */
    internal fun readTile(blob: ByteArray, rawCrc32: String, format: PixelTileFormat, pixelCount: Int): PixelTileBuffer {
        check(blob.isNotEmpty()) { "Tile blob is empty" }
        val raw = ByteArray(pixelCount * format.bytesPerPixel)
        inflateExact(blob, raw)
        check(crc32(raw) == rawCrc32) { "Tile raw CRC mismatch" }
        return when (format) {
            PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> Argb8888TileBuffer(decodeIntLittleEndian(raw))
            PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 -> RgbaF16TileBuffer(decodeLongLittleEndian(raw))
        }
    }

    fun inspect(manifestText: String): Metadata = inspect(parse(manifestText))

    fun inspect(parsed: Parsed): Metadata = parsed.manifest.let { manifest ->
        Metadata(
            surfaceId = manifest.surfaceId,
            logicalWidth = manifest.logicalWidth,
            logicalHeight = manifest.logicalHeight,
            tileSize = manifest.tileSize,
            pixelFormat = PixelTileFormat.fromManifestId(manifest.pixelFormat),
            revision = manifest.revision,
            tileCount = manifest.tiles.size,
            blobHashes = manifest.tiles.mapTo(linkedSetOf(), TileEntry::blobSha256),
        )
    }

    private fun verifiedManifest(manifestText: String): Manifest {
        val envelope = json.decodeFromString<Envelope>(manifestText)
        require(envelope.format == FORMAT) { "Unsupported tile manifest format ${envelope.format}" }
        require(envelope.schemaVersion == SCHEMA_VERSION) {
            "Unsupported tile manifest schema ${envelope.schemaVersion}"
        }
        require(envelope.checksum == crc32(envelope.payload.encodeToByteArray())) {
            "Tile manifest checksum mismatch"
        }
        val manifest = json.decodeFromString<Manifest>(envelope.payload)
        require(manifest.logicalWidth in 1..MAX_LOGICAL_DIMENSION &&
            manifest.logicalHeight in 1..MAX_LOGICAL_DIMENSION
        ) { "Invalid logical surface bounds" }
        require(manifest.tileSize in PixelTileSurface.SUPPORTED_TILE_SIZES) { "Unsupported tile size" }
        val pixelFormat = PixelTileFormat.fromManifestId(manifest.pixelFormat)
        val codec = codecFor(pixelFormat)
        require(manifest.revision >= 0L) { "Invalid surface revision" }
        val maximumAddressableTiles =
            ((manifest.logicalWidth + manifest.tileSize - 1L) / manifest.tileSize) *
                ((manifest.logicalHeight + manifest.tileSize - 1L) / manifest.tileSize)
        require(manifest.tiles.size.toLong() <= maximumAddressableTiles) { "Manifest has too many tile entries" }
        require(manifest.tiles.size <= MAX_RESIDENT_TILE_COUNT) { "Manifest exceeds the resident tile safety bound" }
        val seenKeys = hashSetOf<PixelTileKey>()
        manifest.tiles.forEach { entry ->
            val key = PixelTileKey(entry.column, entry.row)
            require(seenKeys.add(key)) { "Duplicate tile key $key" }
            require(entry.column >= 0 && entry.row >= 0 &&
                entry.column * manifest.tileSize.toLong() < manifest.logicalWidth &&
                entry.row * manifest.tileSize.toLong() < manifest.logicalHeight
            ) { "Tile $key is outside the logical surface" }
            require(entry.codec == codec) { "Unsupported tile codec ${entry.codec}" }
            require(entry.generation in -1L..MAX_PERSISTED_GENERATION) { "Invalid tile generation" }
            require(entry.uncompressedBytes == manifest.tileSize * manifest.tileSize * pixelFormat.bytesPerPixel) {
                "Unexpected tile byte capacity"
            }
            require(entry.compressedBytes > 0) { "Invalid compressed tile size" }
            require(entry.blobSha256.matches(SHA256_PATTERN)) { "Invalid tile blob hash" }
            require(entry.rawCrc32.matches(CRC32_PATTERN)) { "Invalid tile CRC" }
        }
        return manifest
    }

    private fun encodeLittleEndian(pixels: IntArray): ByteArray {
        val output = ByteArray(Math.multiplyExact(pixels.size, Int.SIZE_BYTES))
        var offset = 0
        pixels.forEach { pixel ->
            output[offset++] = pixel.toByte()
            output[offset++] = (pixel ushr 8).toByte()
            output[offset++] = (pixel ushr 16).toByte()
            output[offset++] = (pixel ushr 24).toByte()
        }
        return output
    }

    private fun encodeLittleEndian(pixels: LongArray): ByteArray {
        val output = ByteArray(Math.multiplyExact(pixels.size, Long.SIZE_BYTES))
        var offset = 0
        pixels.forEach { pixel ->
            repeat(Long.SIZE_BYTES) { byteIndex ->
                output[offset++] = (pixel ushr (byteIndex * 8)).toByte()
            }
        }
        return output
    }

    private fun decodeIntLittleEndian(bytes: ByteArray): IntArray {
        require(bytes.size % Int.SIZE_BYTES == 0)
        return IntArray(bytes.size / Int.SIZE_BYTES).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(it) }
    }

    private fun decodeLongLittleEndian(bytes: ByteArray): LongArray {
        require(bytes.size % Long.SIZE_BYTES == 0)
        return LongArray(bytes.size / Long.SIZE_BYTES).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer().get(it) }
    }

    private fun codecFor(pixelFormat: PixelTileFormat): String = when (pixelFormat) {
        PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> RGBA8_CODEC
        PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 -> F16_CODEC
    }

    private fun deflate(raw: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_SPEED, false)
        return try {
            deflater.setInput(raw)
            deflater.finish()
            val output = ByteArrayOutputStream(raw.size / 4)
            val buffer = ByteArray(16 * 1024)
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                check(count > 0 || deflater.finished()) { "Tile compressor made no progress" }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } finally {
            deflater.end()
        }
    }

    /** Expands one tile into [output], which it must fill exactly. */
    private fun inflateExact(compressed: ByteArray, output: ByteArray) {
        val expectedBytes = output.size
        val inflater = Inflater(false)
        try {
            inflater.setInput(compressed)
            var offset = 0
            while (!inflater.finished() && offset < output.size) {
                val count = try {
                    inflater.inflate(output, offset, output.size - offset)
                } catch (failure: DataFormatException) {
                    throw IllegalArgumentException("Tile blob is not valid zlib data", failure)
                }
                if (count == 0) {
                    require(!inflater.needsDictionary()) { "Tile blob needs an unsupported dictionary" }
                    require(!inflater.needsInput()) { "Tile blob ended before one tile was decoded" }
                    throw IllegalArgumentException("Tile decoder made no progress")
                }
                offset += count
            }
            require(inflater.finished() && offset == expectedBytes) { "Tile blob has an invalid expanded size" }
            require(inflater.remaining == 0) { "Tile blob contains trailing compressed data" }
        } finally {
            inflater.end()
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun crc32(bytes: ByteArray): String = CRC32().run {
        update(bytes)
        value.toString(16).padStart(8, '0')
    }
}
