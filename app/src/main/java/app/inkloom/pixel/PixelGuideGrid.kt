package app.inkloom.pixel

/** A guide grid over pixel art: tiles of a size, or a 2:1 isometric grid whose diamonds are that wide. */
enum class PixelGuideGrid(val size: Int, val iso: Boolean) {
    NONE(0, false), TILES_8(8, false), TILES_16(16, false), TILES_32(32, false), ISO_16(16, true), ISO_32(32, true);

    val next: PixelGuideGrid get() = entries[(ordinal + 1) % entries.size]
    val label: String get() = when { this == NONE -> "—"; iso -> "Iso $size"; else -> "$size × $size" }

    companion object {
        fun decode(name: String?): PixelGuideGrid = entries.firstOrNull { it.name == name } ?: NONE
    }
}
