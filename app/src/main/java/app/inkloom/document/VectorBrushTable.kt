package app.inkloom.document

import app.inkloom.brushpresetv5.BrushPresetV5
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * A vector layer as stored: lines name their brush by key and each brush snapshot is stored
 * once in [brushes]. Layers without brushes store no table, as before brushes were kept.
 */
@Serializable
@SerialName("app.inkloom.document.VectorLayerContent")
internal class VectorLayerContentData(
    val strokes: List<VectorStroke> = emptyList(),
    val brushes: Map<String, JsonElement> = emptyMap(),
)

/** Writes and reads a vector layer's brush table; an unreadable snapshot leaves its lines on the round pen. */
object VectorLayerContentSerializer : KSerializer<VectorLayerContent> {
    private val data = VectorLayerContentData.serializer()
    override val descriptor: SerialDescriptor = data.descriptor

    override fun serialize(encoder: Encoder, value: VectorLayerContent) = encoder.encodeSerializableValue(data, VectorBrushTable.write(value))
    override fun deserialize(decoder: Decoder): VectorLayerContent = VectorBrushTable.read(decoder.decodeSerializableValue(data))
}

internal object VectorBrushTable {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true; explicitNulls = true }

    fun write(content: VectorLayerContent): VectorLayerContentData {
        val brushes = LinkedHashMap<String, JsonElement>()
        content.strokes.forEach { stroke ->
            val brush = stroke.brush ?: return@forEach
            val preset = brush.preset ?: return@forEach
            if (brush.snapshot !in brushes) brushes[brush.snapshot] = json.encodeToJsonElement(BrushPresetV5.serializer(), preset)
        }
        return VectorLayerContentData(content.strokes, brushes)
    }

    fun read(data: VectorLayerContentData): VectorLayerContent {
        if (data.brushes.isEmpty()) return VectorLayerContent(data.strokes)
        val presets = data.brushes.mapValues { (_, element) ->
            runCatching { json.decodeFromJsonElement(BrushPresetV5.serializer(), element) }.getOrNull()?.takeIf { it.schemaVersion == 5 }
        }
        return VectorLayerContent(data.strokes.map { stroke ->
            val brush = stroke.brush ?: return@map stroke
            stroke.copy(brush = brush.copy(preset = presets[brush.snapshot]))
        })
    }
}
