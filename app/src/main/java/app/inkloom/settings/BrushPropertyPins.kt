package app.inkloom.settings

import android.content.Context
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.BrushOptionDescriptors
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.model.ImportedBrush
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Shown for every brush without an explicit choice; ids a brush doesn't offer are dropped when read. */
val DefaultBrushPins = listOf("smoothing", "flow", "hardness") // + "pressureSizeEnabled" folded into Size dynamics

/** Families whose everyday settings differ from [DefaultBrushPins]. */
val FamilyDefaultBrushPins: Map<BrushFamily, List<String>> = mapOf(
    BrushFamily.PENCIL to listOf("smoothing", "flow", "hardness", "paperGrainDensity"),
    BrushFamily.AIRBRUSH to listOf("flow", "hardness", "sprayDensity"),
    BrushFamily.WET_PAINT to listOf("smoothing", "wetDilution", "wetCharge", "flow"),
)

/** Size and opacity always lead the settings, so they are never pinned or unpinned. */
val UnpinnableBrushOptions = setOf("size", "opacity")

fun isPinnableBrushOption(optionId: String): Boolean = optionId.isNotBlank() && optionId !in UnpinnableBrushOptions

/**
 * Option ids (BrushOptionDescriptor.id) shown in Tool Settings for one brush, in order.
 * Lookup runs brush, then the factory brush it was made from, then family, then the defaults.
 */
@Serializable
data class BrushPropertyPins(
    val byBrush: Map<String, List<String>> = emptyMap(),
    val byFamily: Map<BrushFamily, List<String>> = emptyMap(),
) {
    /** The stored order for a brush, before filtering by what the brush offers. */
    fun stored(brushId: String, factoryId: String?, family: BrushFamily?): List<String> =
        byBrush[brushId]
            ?: factoryId?.let(byBrush::get)
            ?: family?.let(byFamily::get)
            ?: family?.let(FamilyDefaultBrushPins::get)
            ?: DefaultBrushPins

    /** The ids to show: [stored] minus ids that are unpinnable, repeated or not in [offered]. */
    fun pinned(brushId: String, factoryId: String?, family: BrushFamily?, offered: Collection<String>): List<String> {
        val available = offered.toSet()
        return stored(brushId, factoryId, family).filter { it in available && isPinnableBrushOption(it) }.distinct()
    }

    /** Pins or unpins one option for one brush. Others keep their order; a new pin goes last. */
    fun toggled(brushId: String, factoryId: String?, family: BrushFamily?, optionId: String, on: Boolean): BrushPropertyPins {
        require(brushId.isNotBlank()) { "A pinned setting needs a brush" }
        if (!isPinnableBrushOption(optionId)) return this
        val current = stored(brushId, factoryId, family)
        val next = when {
            on && optionId in current -> return this
            on -> current + optionId
            optionId !in current -> return this
            else -> current - optionId
        }
        return copy(byBrush = byBrush + (brushId to next.distinct()))
    }

    /** Sets the order every brush of [family] starts from. */
    fun withFamily(family: BrushFamily, optionIds: List<String>): BrushPropertyPins =
        copy(byFamily = byFamily + (family to optionIds.filter(::isPinnableBrushOption).distinct()))

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(pins: BrushPropertyPins): String = json.encodeToString(serializer(), pins)

        /** Null when [text] isn't a saved pin list, so a damaged record can't hide a brush's settings. */
        fun decodeOrNull(text: String): BrushPropertyPins? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/** The ids a brush's production program can execute, minus size and opacity. */
fun BrushPresetV5.pinnableOptionIds(): Set<String> =
    BrushOptionDescriptors.productionPanels(this).flatMap { it.second }.map { it.id }.filter(::isPinnableBrushOption).toSet()

interface BrushPropertyPinStore {
    fun pinned(brush: ImportedBrush, preset: BrushPresetV5): List<String>   // brush → family → default
    fun toggle(brush: ImportedBrush, optionId: String, on: Boolean)
    val changes: Flow<Unit>
}

/** Where the store keeps its one record; SharedPreferences on the device, a map in tests. */
interface BrushPinRecord {
    fun read(): String?
    fun write(value: String)
}

/** Kept apart from the brush library, so pins never rewrite a brush and survive reinstalling one. */
class PreferenceBrushPropertyPinStore(private val record: BrushPinRecord) : BrushPropertyPinStore {
    private val lock = Any()
    @Volatile private var cached: BrushPropertyPins? = null
    private val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 16)

    override val changes: Flow<Unit> = changed.asSharedFlow()

    fun load(): BrushPropertyPins = cached ?: synchronized(lock) {
        cached ?: (record.read()?.let(BrushPropertyPins::decodeOrNull) ?: BrushPropertyPins()).also { cached = it }
    }

    override fun pinned(brush: ImportedBrush, preset: BrushPresetV5): List<String> =
        load().pinned(BrushInPlaceEdit.visibleId(brush.id), brush.derivedFromFactoryId, preset.identity.family, preset.pinnableOptionIds())

    override fun toggle(brush: ImportedBrush, optionId: String, on: Boolean) {
        // A factory's in-place record pins as that factory, so Reset keeps the brush's settings.
        update { it.toggled(BrushInPlaceEdit.visibleId(brush.id), brush.derivedFromFactoryId, familyOf(brush), optionId, on) }
    }

    fun setFamily(family: BrushFamily, optionIds: List<String>) {
        update { it.withFamily(family, optionIds) }
    }

    /** Forgets every pin, so all brushes show their family or default settings again. */
    fun clear() {
        update { BrushPropertyPins() }
    }

    private fun update(change: (BrushPropertyPins) -> BrushPropertyPins) {
        synchronized(lock) {
            val before = load()
            val after = change(before)
            if (after == before) return
            record.write(BrushPropertyPins.encode(after))
            cached = after
        }
        changed.tryEmit(Unit)
    }

    private fun familyOf(brush: ImportedBrush): BrushFamily? =
        brush.v5PresetJson?.let(BrushPresetV5Codec::decodeOrNull)?.identity?.family

    companion object {
        private const val FILE = "inkloom_brush_property_pins"
        private const val KEY = "pins"
        @Volatile private var shared: PreferenceBrushPropertyPinStore? = null

        /** One store per process, so the Studio's eye and Tool Settings see the same pins at once. */
        fun of(context: Context): PreferenceBrushPropertyPinStore = shared ?: synchronized(this) {
            shared ?: PreferenceBrushPropertyPinStore(preferenceRecord(context.applicationContext)).also { shared = it }
        }

        private fun preferenceRecord(context: Context): BrushPinRecord {
            val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            return object : BrushPinRecord {
                override fun read(): String? = preferences.getString(KEY, null)
                override fun write(value: String) { preferences.edit().putString(KEY, value).apply() }
            }
        }
    }
}
