package app.inkloom.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import app.inkloom.document.Material
import app.inkloom.document.MaterialKind
import app.inkloom.document.MaterialPackage
import app.inkloom.document.MaterialShelf
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/**
 * The material library as the windows and palettes see it: the shelf and its commands, with the
 * file pickers for import and export. Placing is left to the caller, which knows the page.
 */
internal class MaterialLibraryHost(
    val shelf: MaterialShelf,
    private val controller: MaterialLibraryController,
    private val startImport: (MaterialImportKind, String) -> Unit,
    private val startExport: (List<Material>, String) -> Unit,
    private val report: (String?) -> Unit,
    /** Adds a page made from a template material after the current page. */
    val addPage: (Material) -> Unit,
) {
    fun find(id: String): Material? = shelf.materials.firstOrNull { it.id == id }

    fun actions(onPlace: (Material) -> Unit, onDrop: ((Material, Offset) -> Unit)? = null, onPlaceLayer: ((Material) -> Unit)? = null) = MaterialLibraryActions(
        item = MaterialItemActions(onPlace, controller::update, onExport = { startExport(listOf(it), it.folder) }, onDelete = { controller.delete(it.id) },
            onPlaceLayer = onPlaceLayer),
        folders = MaterialFolderActions(
            onAdd = { parent, name -> report(controller.addFolder(parent, name)) },
            onMove = { from, to -> report(controller.moveFolder(from, to)) },
            onDelete = { report(controller.deleteFolder(it)) },
        ),
        onImport = startImport, onExportAll = startExport, onDrop = onDrop,
    )
}

/** Provided around the editor so its material palette shares the library and pickers with the material window. */
internal val LocalMaterialHost = staticCompositionLocalOf<MaterialLibraryHost?> { null }

@Composable
internal fun rememberMaterialHost(controller: MaterialLibraryController, language: UiLanguage, addPage: (Material) -> Unit): MaterialLibraryHost {
    val context = LocalContext.current
    val shelf by controller.shelf.collectAsState()
    var importTarget by remember { mutableStateOf<Pair<MaterialKind, String>?>(null) }
    var packageFolder by remember { mutableStateOf("") }
    var exportRequest by remember { mutableStateOf<Pair<List<Material>, String>?>(null) }
    val report: (String?) -> Unit = { message -> message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val target = importTarget
        if (uris.isNotEmpty() && target != null) controller.importImages(uris, target.first, target.second, report)
    }
    val packagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) controller.importPackage(uri, packageFolder, report)
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MaterialPackage.MIME_TYPE)) { uri ->
        val request = exportRequest
        if (uri != null && request != null) controller.export(uri, request.first, request.second) { error ->
            report(error ?: language.text("Materials exported.", "素材已导出。"))
        }
    }
    return MaterialLibraryHost(shelf, controller,
        startImport = { kind, folder ->
            when (kind) {
                MaterialImportKind.IMAGES, MaterialImportKind.BRUSH_TIPS -> {
                    importTarget = (if (kind == MaterialImportKind.IMAGES) MaterialKind.IMAGE else MaterialKind.BRUSH_TIP) to folder
                    imagePicker.launch(arrayOf("image/*"))
                }
                MaterialImportKind.PACKAGE -> { packageFolder = folder; packagePicker.launch(arrayOf("application/zip", "application/octet-stream")) }
            }
        },
        startExport = { materials, base ->
            exportRequest = materials to base
            val name = materials.singleOrNull()?.name ?: base.substringAfterLast('/').ifBlank { "Inkloom" }
            exportPicker.launch(app.inkloom.document.ShareFileName.of(name, MaterialPackage.EXTENSION))
        }, report = report, addPage = addPage)
}
