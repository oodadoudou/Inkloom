package app.inkloom.document

/**
 * Imported fonts and Sub view images in a library backup. They live outside every notebook, so the
 * backup keeps copies under their own folders and a restore adds them to this device's stores.
 */
internal object LibraryFileBackup {
    const val FONTS = "library-fonts"
    const val REFERENCES = "library-references"

    fun fonts(library: FontLibrary, writer: PortableAssetWriter): List<ImportedFont> =
        library.list().map { font -> font.copy(file = requireNotNull(writer.file(library.file(font).absolutePath, FONTS))) }

    fun references(store: ReferenceImageStore, writer: PortableAssetWriter): List<ReferenceImage> =
        store.list().map { image -> image.copy(file = requireNotNull(writer.file(store.file(image).absolutePath, REFERENCES))) }

    /** Adds the backup's fonts to [library] (a font it already has is reused); returns each backed-up ID with its ID here. */
    fun restoreFonts(fonts: List<ImportedFont>, reader: PortableAssetReader, library: FontLibrary, issues: MutableList<String>): Map<String, String> =
        fonts.mapNotNull { font ->
            runCatching { font.id to library.add(font.name, reader.staged(font.file, FONTS).readBytes()).id }
                .onFailure { issues += "Font ${font.name}: ${it.message ?: "could not be added"}" }.getOrNull()
        }.toMap()

    /** Adds the backup's Sub view images to [store], skipping ones it already holds; returns how many were added. */
    fun restoreReferences(images: List<ReferenceImage>, reader: PortableAssetReader, store: ReferenceImageStore, issues: MutableList<String>): Int =
        images.count { image ->
            runCatching {
                val source = reader.staged(image.file, REFERENCES)
                val bytes = source.readBytes()
                val known = store.list().any { it.name == image.name && store.file(it).length() == source.length() && store.file(it).readBytes().contentEquals(bytes) }
                if (!known) source.inputStream().use { store.add(image.name, source.extension, it) }
                !known
            }.onFailure { issues += "Sub view image ${image.name}: ${it.message ?: "could not be added"}" }.getOrDefault(false)
        }

    /**
     * Font list or favourite [entries] with each backed-up imported font as its ID in this library;
     * an imported font that was not restored is left out.
     */
    fun remapFontEntries(entries: List<String>, ids: Map<String, String>): List<String> = entries.mapNotNull { entry ->
        if (!entry.startsWith(TextFonts.IMPORTED)) entry
        else ids[entry.removePrefix(TextFonts.IMPORTED)]?.let { TextFonts.IMPORTED + it }
    }.distinct()

    /** Text on [page] that used a backed-up font now uses the same font in this library. */
    fun remapFonts(page: InkPage, ids: Map<String, String>): InkPage =
        if (ids.isEmpty()) page else page.copy(elements = remapFonts(page.elements, ids))

    fun remapFonts(elements: List<PageElement>, ids: Map<String, String>): List<PageElement> = if (ids.isEmpty()) elements else elements.map { element ->
        if (element !is PageElement.Text) return@map element
        // The text's font, each character's own (Mixing fonts, styled text) and the ruby's.
        fun mapped(family: String?): String? {
            val id = family?.takeIf { it.startsWith(TextFonts.IMPORTED) }?.removePrefix(TextFonts.IMPORTED)
            return id?.let(ids::get)?.let { TextFonts.IMPORTED + it } ?: family
        }
        element.copy(fontFamily = mapped(element.fontFamily), styles = element.styles.map { it.copy(fontFamily = mapped(it.fontFamily)) },
            look = element.look.copy(ruby = element.look.ruby.copy(font = mapped(element.look.ruby.font))))
    }
}
