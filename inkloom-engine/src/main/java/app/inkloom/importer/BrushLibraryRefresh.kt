package app.inkloom.importer

import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import java.io.File

/**
 * Reads the user's brushes again from their kept files after an update reads such files better.
 * No brush is ever lost or moved by it: one that can't be read again, and one the user edited or
 * copied (it no longer stands for its file), stays as it was.
 */
object BrushLibraryRefresh {
    /**
     * [brushes] in the same order, each that [needsRefresh] replaced by what [read] now makes of its
     * file. [read] returns every brush of the file; a file holding several is read once.
     */
    fun refresh(
        brushes: List<ImportedBrush>,
        needsRefresh: (ImportedBrush) -> Boolean,
        read: (ImportedBrush) -> List<ImportedBrush>,
    ): List<ImportedBrush> {
        val files = HashMap<String, List<ImportedBrush>>()
        return brushes.map { brush ->
            if (!needsRefresh(brush)) return@map brush
            val found = files.getOrPut(fileKey(brush)) { read(brush) }
            (found.singleOrNull() ?: found.firstOrNull { sameTip(it, brush) } ?: found.firstOrNull { it.name == brush.name })
                ?.takeIf(::usable)?.let { inPlaceOf(brush, it) } ?: brush
        }
    }

    /**
     * [brush] as the import of its kept [source] starts out: under its own id and name, with nothing an
     * older version read from the file. What that version got wrong could contradict what is read now.
     */
    fun asFirstImported(brush: ImportedBrush, source: File): ImportedBrush =
        source.inputStream().use { BrushFileProbe.probe(source.name, source.length(), it) }.copy(
            id = brush.id,
            name = brush.name,
            format = brush.format,
            sourcePath = brush.sourcePath,
            sha256 = brush.sha256,
            renderBrushId = brush.renderBrushId,
            renderSeed = brush.renderSeed,
        )

    private fun fileKey(brush: ImportedBrush): String =
        brush.sha256?.let { "sha:$it" } ?: brush.sourcePath?.let { "path:$it" } ?: "id:${brush.id}"

    private fun sameTip(a: ImportedBrush, b: ImportedBrush): Boolean =
        a.tipPreviewPath != null && a.tipPreviewPath.substringAfterLast('/') == b.tipPreviewPath?.substringAfterLast('/')

    private fun usable(brush: ImportedBrush): Boolean = brush.compatibility != Compatibility.FAILED && brush.v5PresetJson != null

    /** [refreshed] under the id and name of [old], in its place in the library. */
    private fun inPlaceOf(old: ImportedBrush, refreshed: ImportedBrush): ImportedBrush {
        val preset = BrushPresetV5Codec.decodeOrNull(refreshed.v5PresetJson) ?: return old
        return refreshed.copy(
            id = old.id,
            name = old.name,
            groupName = old.groupName,
            favorite = old.favorite,
            hidden = old.hidden,
            sortOrder = old.sortOrder,
            lastUsedAt = old.lastUsedAt,
            v5PresetJson = BrushPresetV5Codec.encode(preset.copy(identity = preset.identity.copy(id = old.id, name = old.name))),
        )
    }
}
