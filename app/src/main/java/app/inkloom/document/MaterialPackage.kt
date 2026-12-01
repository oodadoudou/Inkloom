package app.inkloom.document

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Inkloom's material package: a zip with `materials.json` and the pictures and pixels the
 * materials use, content-addressed and checked on import like a library backup.
 */
class MaterialPackage(private val filesRoot: File) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * Writes [materials] to [output]. Folders are kept relative to [base], so a folder exported
     * from `Characters/Hair` arrives as `Hair`.
     */
    fun export(materials: List<Material>, output: OutputStream, base: String = "") {
        require(materials.isNotEmpty()) { "Choose materials to export" }
        require(materials.size <= MAX_MATERIALS) { "Too many materials to export at once" }
        val root = MaterialLibrary.folderPath(base)
        val writer = PortableAssetWriter(filesRoot)
        // A sub tool, gradient set, colour set or auto action set travels as its own file.
        val payloads = linkedMapOf<String, File>()
        val portable = materials.map { material ->
            val payload = material.payloadPath?.let { path ->
                val file = File(path)
                require(file.isFile) { "The file of \"${material.name}\" is missing" }
                "$PAYLOADS/${payloads.size}.${file.extension.ifEmpty { "bin" }}".also { payloads[it] = file }
            }
            material.mapAssets({ requireNotNull(writer.file(it, PortableArchive.DOCUMENT_ASSETS)) }, writer::page)
                .copy(folder = relative(material.folder, root), payloadPath = payload)
        }
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(json.encodeToString(Manifest.serializer(), Manifest(materials = portable)).encodeToByteArray())
            zip.closeEntry()
            payloads.forEach { (entry, file) -> zip.putNextEntry(ZipEntry(entry)); file.inputStream().use { it.copyTo(zip) }; zip.closeEntry() }
            writer.writeTo(zip)
        }
    }

    /** Reads a package into new materials (new IDs) under the folder [into]; damaged materials are left out. */
    fun import(input: InputStream, into: String = ""): MaterialImport {
        filesRoot.mkdirs()
        val staging = File(filesRoot, ".material-package-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            PortableArchive.extract(input, staging, MAX_ENTRIES, MAX_EXPANDED_BYTES) {
                it == MANIFEST || it.startsWith("${PortableArchive.DOCUMENT_ASSETS}/") || it.startsWith("$PAYLOADS/")
            }
            val manifestFile = File(staging, MANIFEST)
            require(manifestFile.isFile && manifestFile.length() <= MAX_MANIFEST_BYTES) { "This is not a material package" }
            val manifest = json.decodeFromString(Manifest.serializer(), manifestFile.readText())
            require(manifest.formatVersion == FORMAT_VERSION) { "Material package version ${manifest.formatVersion} is not supported" }
            require(manifest.materials.size <= MAX_MATERIALS) { "The package holds too many materials" }
            val reader = PortableAssetReader(staging, filesRoot)
            val (valid, damaged) = manifest.materials.partition { material -> runCatching {
                MaterialAssets.verify(material, reader)
                material.payloadPath?.let { require(payloadEntry(staging, it).isFile) { "Missing file" } }
            }.isSuccess }
            require(valid.isNotEmpty() || manifest.materials.isEmpty()) { "Every material in the package is damaged" }
            val target = MaterialLibrary.folderPath(into)
            val restored = valid.map { material ->
                MaterialAssets.restore(material, reader).copy(id = UUID.randomUUID().toString(),
                    payloadPath = material.payloadPath?.let { entry ->
                        val directory = File(filesRoot, PAYLOAD_DIRECTORY).apply { mkdirs() }
                        val source = payloadEntry(staging, entry)
                        File(directory, "${UUID.randomUUID()}.${source.extension}").also { source.copyTo(it) }.path
                    },
                    folder = MaterialLibrary.folderPath(listOf(target, material.folder).filter(String::isNotEmpty).joinToString("/")))
                    .let { MaterialLibrary.normalized(it) }
            }
            return MaterialImport(restored, damaged.map { it.name })
        } finally {
            staging.deleteRecursively()
        }
    }

    /** A payload's file in the extracted package; entries must stay inside the payload folder. */
    private fun payloadEntry(staging: File, entry: String): File {
        require(entry.startsWith("$PAYLOADS/") && !entry.contains("..")) { "Bad file in the package" }
        return File(staging, entry)
    }

    private fun relative(folder: String, root: String): String = when {
        root.isEmpty() -> folder
        folder == root -> ""
        folder.startsWith("$root/") -> folder.removePrefix("$root/")
        else -> folder
    }

    @Serializable
    private data class Manifest(
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val formatVersion: Int = FORMAT_VERSION,
        val materials: List<Material>,
    )

    companion object {
        const val EXTENSION = "inkloom-materials.zip"
        const val MIME_TYPE = "application/zip"
        private const val FORMAT_VERSION = 1
        private const val MANIFEST = "materials.json"
        private const val PAYLOADS = "payloads"
        /** Where the library keeps palette materials' files (as [app.inkloom.ui.MaterialLibraryController] does). */
        const val PAYLOAD_DIRECTORY = "material-payloads"
        private const val MAX_MATERIALS = 5_000
        private const val MAX_ENTRIES = 50_000
        private const val MAX_MANIFEST_BYTES = 64L * 1024 * 1024
        private const val MAX_EXPANDED_BYTES = 2L * 1024 * 1024 * 1024
    }
}

/** Materials read from a package, and the names of those that were damaged. */
data class MaterialImport(val materials: List<Material>, val skipped: List<String>)

/** A material's assets checked in, or copied out of, a portable archive. */
internal object MaterialAssets {
    fun verify(material: Material, reader: PortableAssetReader) {
        material.mapAssets({ reader.verify(it, PortableArchive.DOCUMENT_ASSETS); it }, { reader.verifyPage(it); it })
    }

    fun restore(material: Material, reader: PortableAssetReader): Material =
        material.mapAssets({ requireNotNull(reader.retained(it, PortableArchive.DOCUMENT_ASSETS)) }, reader::restorePage)
}
