package app.inkloom.document

/**
 * CSP's material categories, as its Window > Material menu lists them. Each is a top-level folder of
 * the material library, stored under its English name and shown in the interface language.
 */
enum class MaterialCategory(val path: String, val zh: String) {
    BACKGROUND("Background", "背景"),
    MONOCHROMATIC_PATTERN("Monochromatic pattern", "单色图案"),
    BASIC("Basic", "基本"),
    MANGA_MATERIAL("Manga material", "漫画素材"),
    EFFECT_LINE("Effect line", "效果线"),
    IMAGE_MATERIAL("Image material", "图像素材"),
    ILLUSTRATION("Illustration", "插画"),
    THREE_D("3D", "3D"),
    POSE("Pose", "姿势");

    /** The Window > Material item that opens the Material palette at this category. */
    val commandId: String get() = COMMAND_PREFIX + name.lowercase()

    companion object {
        private const val COMMAND_PREFIX = "window.material."

        fun ofCommand(id: String): MaterialCategory? = entries.firstOrNull { it.commandId == id }

        fun ofPath(path: String): MaterialCategory? = entries.firstOrNull { it.path == path }
    }
}

object MaterialCategories {
    /** [folders] with every category folder the library does not have yet, after them. */
    fun seeded(folders: List<String>): List<String> = folders + MaterialCategory.entries.map { it.path }.filter { it !in folders }

    /** Where a top-level folder sorts: the categories first in CSP's order, then the user's folders. */
    fun rank(topFolder: String): Int = MaterialCategory.ofPath(topFolder)?.ordinal ?: MaterialCategory.entries.size
}
