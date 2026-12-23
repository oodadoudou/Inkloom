package app.inkloom.document

import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import kotlinx.serialization.json.Json
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Why a notebook's file does not open, as far as the file itself tells. */
enum class UnreadableReason { NEWER_VERSION, OLD_VERSION, DAMAGED }

/** A notebook file that does not open: what can still be told about it. */
data class UnreadableNotebook(
    val id: String,
    /** The title, when the start of the file still holds it. */
    val title: String?,
    val reason: UnreadableReason,
    /** What the reader said, in its own words. */
    val detail: String,
    val modifiedAt: Long,
    val bytes: Long,
) {
    companion object {
        private const val HEAD_BYTES = 1 shl 16
        private val schema = Regex("\"schemaVersion\"\\s*:\\s*(\\d+)")
        private val titled = Regex("\"document\"\\s*:\\s*\\{.*?\"title\"\\s*:\\s*(\"(?:[^\"\\\\]|\\\\.)*\")", RegexOption.DOT_MATCHES_ALL)

        fun of(file: File, detail: String): UnreadableNotebook {
            val head = runCatching {
                file.inputStream().use { input ->
                    val buffer = ByteArray(HEAD_BYTES)
                    var length = 0
                    while (length < buffer.size) length += input.read(buffer, length, buffer.size - length).takeIf { it > 0 } ?: break
                    String(buffer, 0, length)
                }
            }.getOrDefault("")
            val version = schema.find(head)?.groupValues?.get(1)?.toIntOrNull()
            val reason = when {
                version != null && version > DocumentCheckpointCodec.NEWEST_SCHEMA_VERSION -> UnreadableReason.NEWER_VERSION
                detail == DocumentCheckpointCodec.LEGACY_ENGINE_ERROR || version != null && version < DocumentCheckpointCodec.OLDEST_SCHEMA_VERSION ->
                    UnreadableReason.OLD_VERSION
                else -> UnreadableReason.DAMAGED
            }
            val title = titled.find(head)?.groupValues?.get(1)?.let { runCatching { Json.decodeFromString<String>(it) }.getOrNull() }
            return UnreadableNotebook(file.nameWithoutExtension, title?.takeIf(String::isNotBlank), reason, detail, file.lastModified(), file.length())
        }
    }
}

/** A notebook file that does not open, with the ink still waiting for it in the journal. */
class UnreadableNotebookSource(val file: File, val detail: String, val journal: List<String>)

/**
 * Writes a notebook that does not open as an Inkloom package, from the text of its file alone. A
 * version that can read the notebook opens the package like any other. The untouched file, its
 * journaled ink and the reason it does not open are kept beside the pictures it names.
 */
internal class UnreadableNotebookExport(private val assets: File) {
    fun write(source: UnreadableNotebookSource, output: OutputStream) {
        val raw = source.file.readBytes()
        val named = linkedSetOf<String>()
        val portable = DocumentCheckpointCodec.rewritten(raw) { text ->
            assetPath.replace(text) { match ->
                val name = match.groupValues[1]
                named += name
                if (name.startsWith(TILES)) "\"$name\"" else "\"assets/$name\""
            }
        }
        source.journal.forEach { line -> assetPath.findAll(line).mapTo(named) { it.groupValues[1] } }
        val tiles = named.filter { it.startsWith(TILES) }.mapNotNull(::asset).flatMap { manifest ->
            sha256.findAll(manifest.readText()).map { "${TILES}blobs/${it.value}.tile" }
        }
        ZipOutputStream(output.buffered()).use { zip ->
            fun entry(name: String, write: (OutputStream) -> Unit) { zip.putNextEntry(ZipEntry(name)); write(zip); zip.closeEntry() }
            entry("manifest.json") { it.write(portable) }
            entry("${ORIGINAL}document.json") { it.write(raw) }
            entry("${ORIGINAL}reason.txt") { it.write(source.detail.encodeToByteArray()) }
            if (source.journal.isNotEmpty()) entry("${ORIGINAL}journal.jsonl") { it.write(source.journal.joinToString("\n", postfix = "\n").encodeToByteArray()) }
            (named + tiles).forEach { name ->
                val file = asset(name) ?: return@forEach
                entry(if (name.startsWith(TILES)) name else "assets/$name") { target -> file.inputStream().use { it.copyTo(target) } }
            }
        }
    }

    /** The asset called [name], when it is there and inside the asset folder. */
    private fun asset(name: String): File? = File(assets, name)
        .takeIf { it.isFile && it.canonicalPath.startsWith(assets.canonicalPath + File.separator) }

    private companion object {
        const val TILES = "pixel-tiles/"
        const val ORIGINAL = "assets/unreadable-notebook/"
        val assetPath = Regex("\"/[^\"]*/document-assets/([^\"]+)\"")
        val sha256 = Regex("\\b[0-9a-f]{64}\\b")
    }
}
