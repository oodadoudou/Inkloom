package app.inkloom.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import app.inkloom.settings.text
import android.net.Uri
import app.inkloom.document.Material
import app.inkloom.document.MaterialKind
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.AutoActionSet
import app.inkloom.settings.AutoActionSetFile
import app.inkloom.settings.AutoActions
import app.inkloom.settings.ColorSetExport
import app.inkloom.settings.ColorSetImport
import app.inkloom.settings.ColorSetLibraryStore
import app.inkloom.settings.GradientPresetLibrary
import app.inkloom.settings.NamedColorSet
import app.inkloom.settings.WorkspaceLayoutCodec
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * What sub tool, gradient set, colour set and auto action set materials are made from and go back
 * into: the brush library, the gradient presets, the colour sets and the auto actions.
 */
internal class MaterialPayloadHooks(
    val brushes: () -> List<ImportedBrush>,
    val exportBrush: (ImportedBrush, Uri) -> Result<Unit>,
    /** Adds the brushes in the file at the uri to the brush library. */
    val importBrushes: (Uri) -> Result<Unit>,
    val settings: () -> AppSettings,
    val changeSettings: (AppSettings) -> Unit,
    val colorSets: ColorSetLibraryStore,
    val cacheDir: File,
    /** Puts a workspace material's layout (a workspace layout file's bytes) back on screen. */
    val restoreWorkspace: (ByteArray) -> Unit = { error("Workspaces cannot be restored here") },
)

/** The editor's selection as a picture, for Register material from a selection; set while an editor is open. */
internal object MaterialSelectionSource {
    var picture: (() -> Bitmap?)? = null
}

/** Registering palette contents as materials (CSP's "Register … as material" in each palette's menu) and bringing them back. */
internal object MaterialPayloads {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun registerBrush(controller: MaterialLibraryController, hooks: MaterialPayloadHooks, brush: ImportedBrush, name: String): Material {
        val file = File(hooks.cacheDir, "material-${UUID.randomUUID()}.inkbrush")
        try {
            hooks.exportBrush(brush, Uri.fromFile(file)).getOrThrow()
            return controller.addPayload(MaterialKind.SUB_TOOL, name, "inkbrush", file.readBytes())
        } finally { file.delete() }
    }

    fun registerGradients(controller: MaterialLibraryController, hooks: MaterialPayloadHooks, name: String): Material {
        val presets = hooks.settings().gradientPresets
        require(presets.presets.isNotEmpty()) { "There are no gradients to register" }
        return controller.addPayload(MaterialKind.GRADIENT_SET, name, "json",
            json.encodeToString(GradientPresetLibrary.serializer(), presets).toByteArray(Charsets.UTF_8))
    }

    fun registerColorSet(controller: MaterialLibraryController, set: NamedColorSet, name: String): Material =
        controller.addPayload(MaterialKind.COLOR_SET, name, "cls", ColorSetExport.cls(set))

    fun registerAutoActions(controller: MaterialLibraryController, hooks: MaterialPayloadHooks, set: AutoActionSet, name: String): Material {
        val actions = hooks.settings().autoActions.filter { it.set == set.id }
        require(actions.isNotEmpty()) { "This auto action set is empty" }
        return controller.addPayload(MaterialKind.AUTO_ACTION_SET, name, "json", AutoActionSetFile.encode(name, actions))
    }

    fun registerWorkspace(controller: MaterialLibraryController, layout: ByteArray, name: String): Material =
        controller.addPayload(MaterialKind.WORKSPACE, name, WorkspaceLayoutCodec.FILE_EXTENSION, layout)

    /** Brings [material] back into its palette; throws with a message for the user when it cannot. */
    fun restore(material: Material, hooks: MaterialPayloadHooks) {
        val file = File(requireNotNull(material.payloadPath) { "This material has no contents" })
        require(file.isFile) { "This material's file is missing" }
        when (material.kind) {
            MaterialKind.SUB_TOOL -> hooks.importBrushes(Uri.fromFile(file)).getOrThrow()
            MaterialKind.GRADIENT_SET -> {
                val saved = json.decodeFromString(GradientPresetLibrary.serializer(), file.readText())
                val settings = hooks.settings()
                val merged = saved.presets.fold(settings.gradientPresets) { library, preset ->
                    if (library.presets.any { it.definition == preset.definition }) library else library.add(preset.name, preset.definition)
                }
                hooks.changeSettings(settings.copy(gradientPresets = merged))
            }
            MaterialKind.COLOR_SET -> {
                val imported = ColorSetImport.decode(material.name, file.readBytes())
                hooks.colorSets.update { ColorSetImport.addTo(it, imported) }
            }
            MaterialKind.AUTO_ACTION_SET -> {
                val content = AutoActionSetFile.decode(file.readBytes()).getOrThrow()
                val settings = hooks.settings()
                val id = UUID.randomUUID().toString()
                val name = content.name.ifBlank { material.name }
                hooks.changeSettings(settings.copy(
                    autoActions = AutoActions.withImported(settings.autoActions, content.actions, id) { UUID.randomUUID().toString() },
                    autoActionSets = AutoActions.withSet(settings.autoActionSets, AutoActionSet(id, name))))
            }
            MaterialKind.WORKSPACE -> hooks.restoreWorkspace(file.readBytes())
            else -> error("This material is placed on the page")
        }
    }
}

/**
 * Registering palette contents as a material from that palette's own menu (CSP's "Register … as
 * material"), with a message either way; null where the material library is not available.
 */
@Composable
internal fun rememberPaletteMaterialRegistration(): ((register: (MaterialLibraryController, MaterialPayloadHooks) -> Material) -> Unit)? {
    val host = LocalMaterialHost.current ?: return null
    val hooks = host.payloads ?: return null
    val context = LocalContext.current
    val language = LocalUiLanguage.current
    return { register ->
        runCatching { register(host.controller, hooks) }
            .onSuccess { Toast.makeText(context, language.text("Registered \"${it.name}\" as a material", "已将“${it.name}”登记为素材"), Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(context, it.message ?: language.text("Could not register the material", "无法登记素材"), Toast.LENGTH_SHORT).show() }
    }
}
