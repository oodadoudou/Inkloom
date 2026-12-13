package app.inkloom.importer

import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.BrushPackNode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * A brush pack: one category of the brush tree with its sub-categories, as one file. Inside is the
 * category tree (`pack.json`) and every brush once, as an Inkloom brush file under `brushes/`.
 */
object BrushPackCodec {
    const val EXTENSION = "inkbrushpack"
    const val SCHEMA_VERSION = 1
    private const val MANIFEST = "pack.json"
    private const val MAX_ENTRIES = 4_096
    private const val MAX_MANIFEST_BYTES = 4L * 1024 * 1024
    private const val MAX_BRUSH_BYTES = 256L * 1024 * 1024
    private const val MAX_EXPANDED_BYTES = 2L * 1024 * 1024 * 1024
    private const val MAX_COMPRESSION_RATIO = 200L
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class Manifest(val schemaVersion: Int, val root: BrushPackNode)

    /** What went into a pack: the brushes written, and the names of those that could not be. */
    data class Written(val brushes: Int, val skipped: List<String>)

    /**
     * Writes [pack] (brushes by id) to [output]. [library] finds each brush by id; [writeBrush] writes
     * one brush as an Inkloom brush file. A brush that cannot be written is left out and named in the result.
     */
    fun write(pack: BrushPackNode, library: Map<String, ImportedBrush>, writeBrush: (ImportedBrush, OutputStream) -> Unit, output: OutputStream): Written {
        val entries = linkedMapOf<String, String>()
        val skipped = mutableListOf<String>()
        val failed = mutableSetOf<String>()
        ZipOutputStream(output).use { zip ->
            fun walk(node: BrushPackNode) {
                node.brushes.forEach { id ->
                    if (id in entries || id in failed) return@forEach
                    val brush = library[BrushInPlaceEdit.recordId(id)] ?: library[id] ?: return@forEach
                    val bytes = runCatching { ByteArrayOutputStream().also { writeBrush(brush, it) }.toByteArray() }.getOrNull()
                    if (bytes == null) { failed += id; skipped += brush.name; return@forEach }
                    val name = "brushes/${entries.size + 1}.inkbrush"
                    zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
                    entries[id] = name
                }
                node.children.forEach(::walk)
            }
            walk(pack)
            fun mapped(node: BrushPackNode): BrushPackNode =
                node.copy(brushes = node.brushes.mapNotNull { entries[it] }.distinct(), children = node.children.map(::mapped))
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(json.encodeToString(Manifest.serializer(), Manifest(SCHEMA_VERSION, mapped(pack))).encodeToByteArray())
            zip.closeEntry()
        }
        return Written(entries.size, skipped.distinct())
    }

    /**
     * Reads the pack in [source]: its category tree with each brush as the path of its Inkloom brush
     * file, extracted into [workDirectory]. Refuses unsafe paths, oversized entries and a newer pack.
     */
    fun read(source: File, workDirectory: File): BrushPackNode {
        workDirectory.mkdirs()
        ZipFile(source).use { zip ->
            val entries = zip.entries().toList()
            require(entries.size in 1..MAX_ENTRIES) { "The brush pack has too many entries" }
            require(entries.map { it.name }.distinct().size == entries.size) { "The brush pack repeats a path" }
            var expanded = 0L
            entries.forEach { entry ->
                require(safe(entry.name)) { "The brush pack contains an unsafe path" }
                require(entry.size in 0..MAX_BRUSH_BYTES) { "A brush in the pack is too large" }
                expanded += entry.size
                require(expanded <= MAX_EXPANDED_BYTES) { "The brush pack expands beyond the safety limit" }
                if (entry.compressedSize > 0 && entry.size > 1_048_576L) require(entry.size / entry.compressedSize <= MAX_COMPRESSION_RATIO) {
                    "The brush pack has a suspicious compression ratio"
                }
            }
            val manifestEntry = requireNotNull(zip.getEntry(MANIFEST)) { "This is not a brush pack" }
            require(manifestEntry.size in 1..MAX_MANIFEST_BYTES) { "The brush pack's contents list is too large" }
            val manifest = json.decodeFromString(Manifest.serializer(), zip.getInputStream(manifestEntry).use { it.readBytes() }.decodeToString())
            require(manifest.schemaVersion in 1..SCHEMA_VERSION) { "This brush pack was made by a newer version of Inkloom" }
            val files = mutableMapOf<String, File>()
            fun extracted(name: String): File = files.getOrPut(name) {
                val entry = requireNotNull(zip.getEntry(name)) { "The brush pack lists a missing brush" }
                require(name.startsWith("brushes/") && name.endsWith(".inkbrush")) { "The brush pack lists something that is not a brush" }
                File(workDirectory, "${files.size + 1}-${name.substringAfterLast('/')}").also { target ->
                    zip.getInputStream(entry).use { input -> target.outputStream().use { output ->
                        val copied = input.copyTo(output)
                        require(copied == entry.size || entry.size < 0) { "A brush in the pack is truncated" }
                    } }
                }
            }
            fun local(node: BrushPackNode, depth: Int): BrushPackNode {
                require(depth <= 32) { "The brush pack nests too deeply" }
                return node.copy(name = node.name.take(80), brushes = node.brushes.map { extracted(it).absolutePath },
                    children = node.children.map { local(it, depth + 1) })
            }
            return local(manifest.root, 0)
        }
    }

    /** The type a pack is saved as: a generic one, so the file picker does not add ".zip" to the name. */
    const val MIME_TYPE = "application/octet-stream"

    /**
     * Whether a picked file is a brush pack: by its name (a picker may have added ".zip"), or for
     * another zip by the contents list inside. [open] opens the file; it is read only for a plain zip.
     */
    fun isPack(name: String, open: () -> java.io.InputStream?): Boolean {
        val lower = name.lowercase()
        if (lower.endsWith(".$EXTENSION") || lower.endsWith(".$EXTENSION.zip")) return true
        if (!lower.endsWith(".zip")) return false
        return runCatching {
            open()?.use { input -> java.util.zip.ZipInputStream(input).use { zip ->
                generateSequence { zip.nextEntry }.take(MAX_ENTRIES).any { it.name == MANIFEST }
            } } ?: false
        }.getOrDefault(false)
    }

    private fun safe(name: String) = name.isNotBlank() && !name.startsWith('/') && '\\' !in name && name.split('/').none { it == ".." || it.isBlank() }
}
