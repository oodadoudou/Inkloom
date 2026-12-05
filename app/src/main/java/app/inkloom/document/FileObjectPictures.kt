package app.inkloom.document

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * What a file object shows. Pictures are read as they are; Clip Studio (.clip), Photoshop (PSD/PSB),
 * OpenRaster, TIFF and Inkloom files are opened by Inkloom's own readers and their first page drawn
 * to a picture, as CSP shows a linked file's whole image.
 */
internal object FileObjectPictures {
    enum class Kind { PICTURE, LAYERED, INKLOOM }

    private val layered = setOf("clip", "psd", "psb", "ora", "tif", "tiff")

    fun kind(name: String, head: ByteArray = ByteArray(0)): Kind {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".inkloom") || lower.endsWith(".inkloom.zip") -> Kind.INKLOOM
            lower.substringAfterLast('.', "") in layered || app.inkloom.document.clip.ClipContainer.isClipHeader(head) -> Kind.LAYERED
            else -> Kind.PICTURE
        }
    }

    /** The MIME type to open the file with in another app. */
    fun mimeType(name: String): String = when (kind(name)) {
        Kind.INKLOOM -> "application/zip"
        Kind.LAYERED -> when (name.substringAfterLast('.').lowercase()) {
            "psd", "psb" -> "image/vnd.adobe.photoshop"
            "tif", "tiff" -> "image/tiff"
            "ora" -> "image/openraster"
            else -> "application/octet-stream"
        }
        Kind.PICTURE -> "image/*"
    }

    /**
     * Runs [read] on a picture of [uri]: the file itself, or a PNG of its first page drawn by Inkloom's
     * readers (deleted afterwards).
     */
    fun <T> withPicture(context: Context, assets: DocumentAssetService, uri: Uri, name: String, read: (Uri) -> T): T {
        val head = runCatching { context.contentResolver.openInputStream(uri)?.use { input ->
            ByteArray(8).let { bytes -> bytes.copyOf(input.read(bytes).coerceAtLeast(0)) } } }.getOrNull() ?: ByteArray(0)
        val document = when (kind(name, head)) {
            Kind.PICTURE -> return read(uri)
            Kind.LAYERED -> RasterFormatService(context, assets).import(uri, name)
            Kind.INKLOOM -> assets.importBundle(uri)
        }
        val page = requireNotNull(document.pages.firstOrNull()) { "The file has no page to show" }
        val picture = File.createTempFile("file-object-", ".png", context.cacheDir)
        try {
            assets.exportPagePng(page, Uri.fromFile(picture), PageRasterExportOptions(includeBackground = false))
            return read(Uri.fromFile(picture))
        } finally { picture.delete() }
    }
}
