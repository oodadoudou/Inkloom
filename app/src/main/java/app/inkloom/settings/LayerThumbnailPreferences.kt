package app.inkloom.settings

import kotlinx.serialization.Serializable

/** How the Layer palette draws a layer's small picture. */
@Serializable
data class LayerThumbnailPreferences(
    /** Only the part with something on it, made as large as fits; else the whole canvas. */
    val toContent: Boolean = false,
    /** On white; else on the transparency checkerboard. */
    val white: Boolean = false,
)
