package app.inkloom.pixel

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.zip.ZipFile

/**
 * The pixel canvas zip that 豆豆速写 and 像素 hand over: a folder (or the root) holding project.json
 * and one PNG per layer and frame (layer-<id>.png for the first frame, layer-<id>-f<n>.png for the
 * others, -g<n> for a save generation). Only what Inkloom shows is read.
 */
object PixelProjectZip {
    @Serializable
    data class LayerMeta(
        val id: Long, val name: String = "Layer", val visible: Boolean = true, val opacity: Float = 1f,
        val group: Boolean = false, val parent: Long? = null,
    )

    @Serializable
    data class Meta(
        val name: String = "Pixel art", val width: Int, val height: Int, val layers: List<LayerMeta> = emptyList(),
        val frames: Int = 1, val fps: Int = 8, val generation: Int = 0, val durations: List<Int> = emptyList(),
    )

    /** One canvas: its description, and a reader for each layer's PNG bytes in a frame (null when absent). */
    class Project(val meta: Meta, val layerPng: (layerId: Long, frame: Int) -> ByteArray?) {
        fun durationMs(frame: Int): Int = meta.durations.getOrNull(frame)?.coerceIn(10, 65535) ?: (1000 / meta.fps.coerceIn(1, 60))
    }

    const val MAX_SIDE = 4096
    private val json = Json { ignoreUnknownKeys = true }

    fun layerName(layerId: Long, frame: Int, generation: Int): String =
        "layer-$layerId${if (frame == 0) "" else "-f$frame"}${if (generation == 0) "" else "-g$generation"}.png"

    /** True when [zip] holds a project.json anywhere. */
    fun isProject(zip: ZipFile): Boolean = zip.entries().asSequence().any { it.name.substringAfterLast('/') == "project.json" }

    /** The first canvas in [zip], or null when it has none. */
    fun read(zip: ZipFile): Project? {
        val entry = zip.entries().asSequence().filter { !it.isDirectory && it.name.substringAfterLast('/') == "project.json" }.minByOrNull { it.name } ?: return null
        require(entry.size in 0..1_000_000) { "project.json is too large" }
        val meta = json.decodeFromString(Meta.serializer(), zip.getInputStream(entry).use { String(it.readBytes()) })
        require(meta.width in 1..MAX_SIDE && meta.height in 1..MAX_SIDE) { "Canvas ${meta.width}×${meta.height} is too big" }
        require(meta.frames in 1..1000 && meta.layers.size <= 512) { "Too many frames or layers" }
        val folder = entry.name.substringBeforeLast("project.json")
        return Project(meta) { layerId, frame ->
            zip.getEntry(folder + layerName(layerId, frame, meta.generation))?.let { png ->
                require(png.size in 0..64_000_000) { "Layer image is too large" }
                zip.getInputStream(png).use { it.readBytes() }
            }
        }
    }
}
