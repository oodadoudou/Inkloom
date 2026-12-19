package app.inkloom.importer

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.inkloom.model.ImportedBrush
import app.inkloom.brushpresetv5.BrushPresetV5Import
import java.io.File
import java.security.MessageDigest

/**
 * Imports brush files. [renderProbe] draws one test stroke with each imported brush; brushes that
 * leave no pixels are reported as not renderable.
 */
class BrushImportRepository(
    context: Context,
    private val renderProbe: (ImportedBrush) -> BrushRenderProbeResult,
) {
    private val resolver: ContentResolver = context.contentResolver
    private val sourceDirectory = File(context.filesDir, "brush-sources").apply { mkdirs() }
    private val sutParser = SutBrushParser(File(context.filesDir, "brush-assets"))
    private val abrParser = AbrBrushParser(File(context.filesDir, "abr-assets"))
    private val procreateParser = ProcreateBrushParser(
        assetDirectory = File(context.filesDir, "procreate-assets"),
        localResourcePack = File(context.filesDir, "procreate-resource-pack"),
        allowProceduralApproximation = true,
    )
    private val inkloomPackage = InkloomBrushPackage(File(context.filesDir, "inkloom-brush-assets"))

    fun import(uri: Uri): Result<ImportedBrush> = importAll(uri).map { it.first() }

    fun importAll(uri: Uri): Result<List<ImportedBrush>> = importDetailed(uri).map(BrushImportBatch::renderableBrushes)

    fun importDetailed(uri: Uri): Result<BrushImportBatch> = runCatching {
        val metadata = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) null else {
                    val name = cursor.getString(0) ?: "Imported Brush"
                    val size = if (cursor.isNull(1)) -1L else cursor.getLong(1)
                    name to size
                }
            } ?: (uri.lastPathSegment ?: "Imported Brush") to -1L
        val fallbackSize = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        val size = metadata.second.takeIf { it > 0 } ?: fallbackSize
        require(size > 0) { "The selected file has no readable size" }
        val probed = resolver.openInputStream(uri)?.use { BrushFileProbe.probe(metadata.first, size, it) }
            ?: error("The selected file could not be opened")
        val digest = MessageDigest.getInstance("SHA-256")
        val isSutGroup = probed.format == app.inkloom.model.BrushFormat.SUT && metadata.first.substringAfterLast('.').equals(SutGroupReader.EXTENSION, ignoreCase = true)
        val safeName = metadata.first.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val temporary = File(sourceDirectory, ".${System.nanoTime()}-$safeName.tmp")
        // An oversized, unreadable or unrenamable source must not leave a hidden temp file behind.
        val (hash, target) = try {
            resolver.openInputStream(uri)?.use { input ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= BrushFileProbe.MAX_IMPORT_BYTES) { "Brush file exceeds the 256 MB safety limit" }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            } ?: error("The selected file could not be copied")
            if (isSutGroup) return@runCatching converted(sutGroup(temporary, metadata.first, probed))
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            val target = File(sourceDirectory, "$hash-$safeName")
            if (!target.exists()) check(temporary.renameTo(target)) { "Could not retain the original brush source" }
            hash to target
        } finally {
            temporary.delete()
        }
        val retained = probed.copy(sourcePath = target.absolutePath, sha256 = hash, report = probed.report + "Original source retained with SHA-256 integrity hash")
        converted(when (retained.format) {
            app.inkloom.model.BrushFormat.SUT -> listOf(sutParser.enrich(target, hash, retained))
            app.inkloom.model.BrushFormat.ABR -> abrParser.enrich(target, hash, retained)
            app.inkloom.model.BrushFormat.PROCREATE -> procreateParser.enrich(target, hash, retained)
            app.inkloom.model.BrushFormat.INKLOOM -> listOf(inkloomPackage.read(target, hash, retained))
            else -> listOf(retained)
        })
    }

    /** The sub tools of the .sutg [file], each kept as a .sut of its own in the brush sources. */
    private fun sutGroup(file: File, fileName: String, probed: ImportedBrush): List<ImportedBrush> = SutGroupReader.split(file, fileName, sourceDirectory).map { tool ->
        val brush = probed.copy(id = java.util.UUID.randomUUID().toString(), name = tool.name.ifBlank { probed.name }, groupName = BrushGroupOperations.normalize(tool.groupName))
        val source = tool.source; val hash = tool.contentHash
        if (source == null || hash == null) brush.copy(report = brush.report + "SUT parameter parsing failed: ${tool.failure}")
        else sutParser.enrich(source, hash, brush.copy(sourcePath = source.absolutePath, sha256 = hash, sizeBytes = source.length(),
            report = brush.report + "Taken out of the sub tool group \"$fileName\" and retained as a sub tool of its own"))
    }

    private fun converted(brushes: List<ImportedBrush>): BrushImportBatch = brushes
        .map(BrushSemanticMapper::apply).map(BrushPresetV5Import::convertOrReject)
        .map { brush -> brush.sourcePath?.takeIf { brush.format == app.inkloom.model.BrushFormat.SUT }?.let { sutParser.withReferenceSettings(brush, File(it)) } ?: brush }
        .let { BrushImportBatch.classify(filesScanned = 1, it, renderProbe) }

    /** Writes [brush] as an Inkloom brush file, as [export] does, to [output]; brush packs hold these. */
    fun writePackage(brush: ImportedBrush, output: java.io.OutputStream) = inkloomPackage.write(brush, output)

    fun export(brush: ImportedBrush, uri: Uri): Result<Unit> = runCatching {
        resolver.openOutputStream(uri, "w")?.use { output -> inkloomPackage.write(brush, output) }
            ?: error("The selected destination could not be opened")
    }

    fun refreshMetadataAll(brush: ImportedBrush): List<ImportedBrush> {
        val source = brush.sourcePath?.let(::File) ?: return listOf(brush)
        val hash = brush.sha256 ?: return listOf(brush)
        if (!source.isFile) return listOf(brush)
        return when {
            brush.format == app.inkloom.model.BrushFormat.SUT && brush.parserVersion < SutBrushParser.CURRENT_VERSION -> listOf(sutParser.enrich(source, hash, brush))
            brush.format == app.inkloom.model.BrushFormat.ABR && brush.parserVersion < AbrBrushParser.CURRENT_VERSION -> abrParser.enrich(source, hash, brush)
            brush.format == app.inkloom.model.BrushFormat.PROCREATE && brush.parserVersion < ProcreateBrushParser.CURRENT_VERSION -> procreateParser.enrich(source, hash, brush)
            brush.format == app.inkloom.model.BrushFormat.INKLOOM && brush.parserVersion < InkloomBrushPackage.CURRENT_VERSION -> listOf(inkloomPackage.read(source, hash, brush))
            else -> listOf(brush)
        }.map(BrushSemanticMapper::apply).map(BrushPresetV5Import::convertOrReject)
            .map { if (it.format == app.inkloom.model.BrushFormat.SUT) sutParser.withReferenceSettings(it, source) else it }
    }

    /** Refreshes each retained source container exactly once. A brushset with N brushes must not
     * be reparsed N times into N² records, and user-owned group/order metadata must survive. */
    fun refreshMetadataLibrary(brushes: List<ImportedBrush>): List<ImportedBrush> = brushes
        .groupBy { brush -> brush.sha256?.let { "sha:$it" } ?: brush.sourcePath?.let { "path:$it" } ?: "id:${brush.id}" }
        .values
        .flatMap { sourceBrushes ->
            val representative = sourceBrushes.minByOrNull(ImportedBrush::parserVersion) ?: return@flatMap emptyList()
            if (sourceBrushes.none(::needsMetadataRefresh)) return@flatMap sourceBrushes
            refreshMetadataAll(representative).map { refreshed ->
                val prior = sourceBrushes.firstOrNull { old ->
                    old.tipPreviewPath?.let(::File)?.name == refreshed.tipPreviewPath?.let(::File)?.name
                } ?: sourceBrushes.firstOrNull { old -> old.name == refreshed.name }
                prior?.let { old -> refreshed.copy(
                    groupName = old.groupName,
                    favorite = old.favorite,
                    hidden = old.hidden,
                    sortOrder = old.sortOrder,
                    lastUsedAt = old.lastUsedAt,
                ) } ?: refreshed
            }
        }

    private fun needsMetadataRefresh(brush: ImportedBrush): Boolean = when (brush.format) {
        app.inkloom.model.BrushFormat.SUT -> brush.parserVersion < SutBrushParser.CURRENT_VERSION
        app.inkloom.model.BrushFormat.ABR -> brush.parserVersion < AbrBrushParser.CURRENT_VERSION
        app.inkloom.model.BrushFormat.PROCREATE -> brush.parserVersion < ProcreateBrushParser.CURRENT_VERSION
        app.inkloom.model.BrushFormat.INKLOOM -> brush.parserVersion < InkloomBrushPackage.CURRENT_VERSION
        else -> false
    }
}
