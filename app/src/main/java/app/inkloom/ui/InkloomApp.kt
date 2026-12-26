package app.inkloom.ui

import app.inkloom.engine.v5.history.HistoryStep
import android.content.ClipData
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Point
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.ui.unit.roundToIntRect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.content.FileProvider
import app.inkloom.document.*
import app.inkloom.brushpresetv5.BrushToolTipReuse
import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.InPlaceResult
import app.inkloom.importer.BrushImportRepository
import app.inkloom.importer.ProductionBrushRenderProbe
import app.inkloom.importer.BrushImportBatch
import app.inkloom.importer.BrushImportFailure
import app.inkloom.importer.BrushImportFailureStore
import app.inkloom.importer.BrushImportFinalState
import app.inkloom.importer.BrushImportLedger
import app.inkloom.importer.BrushGroupOperations
import app.inkloom.importer.BrushGroupStore
import app.inkloom.importer.BrushMetadataStore
import app.inkloom.importer.BrushRoleClassifier
import app.inkloom.model.*
import app.inkloom.engine.v5.selection.DocumentSelectionRuntime
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushPages
import app.inkloom.settings.brushFigure
import app.inkloom.settings.AppSettingsBackupCodec
import app.inkloom.settings.AppSettingsStore
import app.inkloom.settings.vectorEraseMode
import app.inkloom.settings.withVectorEraseMode
import app.inkloom.settings.GradientPresetLibraryCodec
import app.inkloom.settings.BuiltInWorkspace
import app.inkloom.settings.BuiltInWorkspaces
import app.inkloom.settings.ColorSetLibraryStore
import app.inkloom.settings.ColorSetLibrary
import app.inkloom.settings.FloatingToolbarPlacement
import app.inkloom.settings.FloatingToolbarPosition
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.viewSnapSettings
import app.inkloom.settings.SelectionMode
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.BrushMasterSettingsStore
import app.inkloom.settings.BrushUsageState
import app.inkloom.settings.BrushUsageStore
import app.inkloom.settings.DrawingColorStore
import app.inkloom.settings.DrawingColors
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.ShortcutPhase
import app.inkloom.settings.ShortcutProfile
import app.inkloom.settings.ShortcutProfileCodec
import app.inkloom.settings.WorkspaceLayoutCodec
import app.inkloom.settings.FilesPrintCommands
import app.inkloom.settings.ToolRailLayout
import app.inkloom.settings.PanelWorkspaceBackup
import app.inkloom.settings.ShortcutTrigger
import app.inkloom.settings.ShortcutBrushGroup
import app.inkloom.settings.ShortcutBrushSelection
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.BrushToolKinds
import app.inkloom.settings.ToolbarDock
import app.inkloom.settings.ToolboxQuickSlotKind
import app.inkloom.settings.ToolboxQuickSlots
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.EditorPanel
import app.inkloom.settings.EditorMenus
import app.inkloom.settings.MenuHostAction
import app.inkloom.settings.EditorPanelLayouts
import app.inkloom.settings.text
import app.inkloom.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest

private enum class AppDestination { LIBRARY, EDITOR }
internal val LocalUiLanguage = staticCompositionLocalOf { UiLanguage.ENGLISH }

private class ColorDropDragShadow(private val color: Int) : View.DragShadowBuilder() {
    private val diameter = 56
    override fun onProvideShadowMetrics(outShadowSize: Point, outShadowTouchPoint: Point) {
        outShadowSize.set(diameter, diameter)
        outShadowTouchPoint.set(diameter / 2, diameter / 2)
    }
    override fun onDrawShadow(canvas: AndroidCanvas) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = this@ColorDropDragShadow.color }
        canvas.drawCircle(diameter / 2f, diameter / 2f, diameter * .39f, paint)
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = AndroidColor.WHITE
        canvas.drawCircle(diameter / 2f, diameter / 2f, diameter * .39f, paint)
    }
}

@Composable
internal fun tr(english: String, simplifiedChinese: String): String = LocalUiLanguage.current.text(english, simplifiedChinese)

@Composable
internal fun pageCount(count: Int): String = tr(if (count == 1) "1 page" else "$count pages", "$count 页")

@Composable
internal fun localizedShapeKind(kind: ShapeKind): String = when (kind) {
    ShapeKind.ELLIPSE -> tr("Ellipse", "椭圆")
    ShapeKind.RECTANGLE -> tr("Rectangle", "矩形")
    ShapeKind.TRIANGLE -> tr("Triangle", "三角形")
    ShapeKind.DIAMOND -> tr("Diamond", "菱形")
    ShapeKind.LINE -> tr("Line", "直线")
    ShapeKind.ARROW -> tr("Arrow", "箭头")
    ShapeKind.FREEFORM -> tr("Freeform", "自由形状")
}

@Composable
internal fun localizedTextAlignment(alignment: InkTextAlignment): String = when (alignment) {
    InkTextAlignment.START -> tr("Start", "左对齐")
    InkTextAlignment.CENTER -> tr("Center", "居中")
    InkTextAlignment.END -> tr("End", "右对齐")
}

@Composable
internal fun localizedListStyle(style: TextListStyle): String = when (style) {
    TextListStyle.NONE -> tr("None", "无")
    TextListStyle.BULLET -> tr("Bullet", "项目符号")
    TextListStyle.NUMBERED -> tr("Numbered", "编号")
    TextListStyle.CHECKBOX -> tr("Checkbox", "复选框")
}

@Composable
internal fun localizedImageMask(mask: ImageMask): String = when (mask) {
    ImageMask.RECTANGLE -> tr("Rectangle", "矩形")
    ImageMask.ROUNDED -> tr("Rounded", "圆角")
    ImageMask.OVAL -> tr("Oval", "椭圆")
}

@Composable
internal fun localizedBrushLabel(raw: String): String {
    if (LocalUiLanguage.current == UiLanguage.ENGLISH) return raw
    return when (raw) {
        "Size" -> "大小"
        "Stabilization" -> "防抖"
        "Adjust stabilization by speed" -> "根据速度调整防抖"
        "Uses the imported correction behavior when available." -> "可用时采用导入的修正行为。"
        "Default opacity" -> "默认不透明度"
        "Use as eraser" -> "用作橡皮擦"
        "Selects the eraser tool and uses this tip shape to remove ink." -> "选择橡皮擦工具，并使用此笔尖形状擦除墨迹。"
        "Pressure controls size" -> "压力控制大小"
        "Uses the imported curve when available." -> "可用时采用导入的曲线。"
        "Minimum size" -> "最小大小"
        "Size pressure" -> "大小压力"
        "Pressure controls opacity" -> "压力控制不透明度"
        "Minimum opacity" -> "最小不透明度"
        "Opacity pressure" -> "不透明度压力"
        "Opacity" -> "不透明度"
        "Pressure controls flow" -> "压力控制流量"
        "Minimum flow" -> "最小流量"
        "Flow pressure" -> "流量压力"
        "Flow" -> "流量"
        "Pressure controls spacing" -> "压力控制间距"
        "Imported from Interval dynamics when available." -> "可用时从间隔动态导入。"
        "Minimum spacing" -> "最小间距"
        "Spacing pressure" -> "间距压力"
        "Spacing" -> "间距"
        "Pressure controls thickness" -> "压力控制厚度"
        "Minimum thickness" -> "最小厚度"
        "Thickness pressure" -> "厚度压力"
        "Thickness" -> "厚度"
        "Brush blur" -> "笔刷模糊"
        "Pressure controls blur" -> "压力控制模糊"
        "Minimum blur" -> "最小模糊"
        "Blur pressure" -> "模糊压力"
        "Blur" -> "模糊"
        "Pressure controls particle size" -> "压力控制粒子大小"
        "Minimum particle size" -> "最小粒子大小"
        "Particle size pressure" -> "粒子大小压力"
        "Pressure controls particle density" -> "压力控制粒子密度"
        "Minimum particle density" -> "最小粒子密度"
        "Particle density pressure" -> "粒子密度压力"
        "Link blur to brush size" -> "模糊跟随笔刷大小"
        "Scales the imported blur when brush size changes." -> "笔刷大小变化时同比缩放导入的模糊。"
        "Starting taper" -> "起笔收尖"
        "Gradually grows from the configured minimum over the start of the stroke." -> "笔画起始处从设定的最小值逐渐增粗。"
        "Start length" -> "起笔长度"
        "Start minimum size" -> "起笔最小大小"
        "Fade" -> "淡出"
        "Ending taper" -> "收笔收尖"
        "Fades from full size toward the configured minimum." -> "从完整大小逐渐淡出到设定的最小值。"
        "Gradually narrows toward the configured minimum at stroke end." -> "笔画末端逐渐收窄到设定的最小值。"
        "Fade length" -> "淡出长度"
        "End length" -> "收笔长度"
        "End minimum size" -> "收笔最小大小"
        "Hardness" -> "硬度"
        "Anti-alias" -> "抗锯齿"
        "Secondary anti-alias" -> "辅助笔尖抗锯齿"
        "Paper texture density" -> "纸张纹理密度"
        "Paper texture scale" -> "纸张纹理缩放"
        "Paper texture rotation" -> "纸张纹理旋转"
        "Paper texture brightness" -> "纸张纹理亮度"
        "Paper texture contrast" -> "纸张纹理对比度"
        "Invert paper texture" -> "反转纸张纹理"
        "Emphasize paper texture" -> "增强纸张纹理"
        "Jitter grain origin per stroke" -> "每笔抖动纹理起点"
        "Keeps each stroke deterministic while avoiding an identical repeated grain start." -> "保持每笔结果稳定，同时避免纹理总从相同位置开始。"
        "Vertical thickness" -> "垂直厚度"
        "Applies thickness along the imported tip's vertical axis." -> "沿导入笔尖的垂直轴应用厚度。"
        "Ribbon stroke" -> "带状笔触"
        "Preserves the tip aspect ratio and continuously follows the stroke direction." -> "保持笔尖宽高比并持续跟随笔画方向。"
        "Rotation" -> "旋转"
        "Follow stylus orientation" -> "跟随触控笔方向"
        "Uses the pen direction reported by Android." -> "使用 Android 报告的触控笔方向。"
        "Follow stroke direction" -> "跟随笔画方向"
        "Rotates the tip along the drawn path." -> "让笔尖沿绘制路径旋转。"
        "Random rotation" -> "随机旋转"
        "Random start rotation" -> "随机起始旋转"
        "Stamp count" -> "笔印数量"
        "Stamp count jitter" -> "笔印数量抖动"
        "Color mix" -> "颜色混合"
        "Pressure controls color mix" -> "压力控制颜色混合"
        "Minimum color mix" -> "最小颜色混合"
        "Color mix pressure" -> "颜色混合压力"
        "Paint mix" -> "颜料混合"
        "Pressure controls paint load" -> "压力控制颜料量"
        "Minimum paint load" -> "最小颜料量"
        "Paint load pressure" -> "颜料量压力"
        "Paint load" -> "颜料量"
        "Watercolor approximation" -> "水彩近似"
        "Uses translucent layered stamps." -> "使用半透明的分层笔印。"
        "Watercolor edge" -> "水彩边缘"
        "Adds a translucent edge pass before the main stamp." -> "在主笔印前添加半透明边缘。"
        "Edge radius" -> "边缘半径"
        "Edge opacity" -> "边缘不透明度"
        "Edge darkness" -> "边缘深度"
        "Edge blur" -> "边缘模糊"
        "Spray/scatter" -> "喷枪／散布"
        "Particle size" -> "粒子大小"
        "Particle size follows brush" -> "粒子大小跟随笔刷"
        "When enabled, particle size is a percentage of the current brush size." -> "开启后，粒子大小按当前笔刷大小的百分比计算。"
        "Particle density" -> "粒子密度"
        "Spray center bias" -> "喷枪中心偏移"
        "Scatter spread" -> "散布范围"
        "Particle rotation" -> "粒子旋转"
        "Particles follow stylus" -> "粒子跟随触控笔"
        "Uses the independent particle-direction setting." -> "使用独立的粒子方向设置。"
        "Particles follow stroke" -> "粒子跟随笔画"
        "Aligns particles with the local path direction." -> "让粒子与局部路径方向对齐。"
        "Particle random rotation" -> "粒子随机旋转"
        "Dual brush" -> "双重笔刷"
        "Uses the imported secondary tip as an independent stamp stream." -> "将导入的辅助笔尖作为独立笔印流。"
        "Secondary size" -> "辅助笔刷大小"
        "Secondary spacing" -> "辅助笔刷间距"
        "Secondary flow" -> "辅助笔刷流量"
        "Secondary hardness" -> "辅助笔刷硬度"
        "Secondary thickness" -> "辅助笔刷厚度"
        "Secondary vertical thickness" -> "辅助笔刷垂直厚度"
        "Secondary rotation" -> "辅助笔刷旋转"
        "Secondary follows stylus" -> "辅助笔刷跟随触控笔"
        "Secondary follows stroke" -> "辅助笔刷跟随笔画"
        "Secondary random rotation" -> "辅助笔刷随机旋转"
        "Secondary random start rotation" -> "辅助笔刷随机起始旋转"
        "Secondary stamp count" -> "辅助笔印数量"
        "Secondary count jitter" -> "辅助笔印数量抖动"
        "Secondary Ribbon" -> "辅助带状笔触"
        "Secondary spray/scatter" -> "辅助喷枪／散布"
        "Secondary particle size" -> "辅助粒子大小"
        "Secondary particles follow brush" -> "辅助粒子大小跟随笔刷"
        "Secondary particle density" -> "辅助粒子密度"
        "Secondary center bias" -> "辅助中心偏移"
        "Secondary scatter spread" -> "辅助散布范围"
        "Secondary particle rotation" -> "辅助粒子旋转"
        "Secondary particles follow stylus" -> "辅助粒子跟随触控笔"
        "Secondary particles follow stroke" -> "辅助粒子跟随笔画"
        "Secondary particle random rotation" -> "辅助粒子随机旋转"
        "Tilt" -> "倾斜"
        "Tilt minimum" -> "最小倾斜响应"
        "Velocity" -> "速度"
        "Velocity minimum" -> "最小速度响应"
        "Velocity response" -> "速度响应"
        "Random" -> "随机"
        "Deterministic per stamp, so export matches the canvas." -> "每个笔印都可重复计算，使导出结果与画布一致。"
        "Random minimum" -> "最小随机响应"
        "Text size" -> "文本大小"
        "Line spacing" -> "行距"
        "Letter spacing" -> "字距"
        "Collapsed" -> "折叠"
        "Show only the first line." -> "只显示第一行。"
        "Stroke width" -> "描边宽度"
        "Fill" -> "填充"
        "Adds a translucent shape fill." -> "添加半透明形状填充。"
        "Corner radius" -> "圆角半径"
        "Left" -> "左侧"
        "Top" -> "顶部"
        "Right" -> "右侧"
        "Bottom" -> "底部"
        "Width" -> "宽度"
        "Height" -> "高度"
        else -> raw
    }
}

@Composable
fun InkloomApp(initialIntent: Intent?) {
    var destination by rememberSaveable { mutableStateOf(AppDestination.LIBRARY) }
    // The canvases open in the editor's tab row; a deleted or trashed document leaves it.
    val canvasTabs = remember { mutableStateOf(OpenCanvasTabs()) }
    val librarySavedState = rememberSaveableStateHolder()
    // Saveable: turning the screen while a long import runs must not lose what went wrong.
    var importError by rememberSaveable { mutableStateOf<String?>(null) }
    // Saveable: changing the interface size recreates the activity with Settings still open.
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var settingsSection by rememberSaveable { mutableStateOf(SettingsSection.GENERAL) }
    val context = LocalContext.current
    val importScope = rememberCoroutineScope()
    val viewModel: InkloomViewModel = viewModel()
    val colorStudioState: ColorStudioState = viewModel()
    val libraryState by viewModel.state.collectAsState()
    LaunchedEffect(libraryState.documents) {
        canvasTabs.value = canvasTabs.value.retained(libraryState.documents.filter { it.trashedAt == null }.mapTo(HashSet()) { it.id })
    }
    val pdfImportProgress by viewModel.pdfImportProgress.collectAsState()
    val pageTemplates by viewModel.pageTemplates.collectAsState()
    val repository = remember { BrushImportRepository(context, ProductionBrushRenderProbe(context)::probe) }
    var pendingBrushExport by remember { mutableStateOf<ImportedBrush?>(null) }
    val brushStore = remember { BrushMetadataStore(context) }
    val brushGroupStore = remember { BrushGroupStore(context) }
    val brushImportFailureStore = remember { BrushImportFailureStore(context) }
    val settingsStore = remember { AppSettingsStore(context) }
    val colorPaletteStore = remember { ColorSetLibraryStore(context) }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    val panelState = rememberEditorPanelState()
    fun updateSettings(value: AppSettings) { settings = settingsStore.save(value) }
    // Preferences > Color conversion, where exports and file opening read it.
    SideEffect { applyColorDefaults(settings) }
    val pngLevel = remember(settings.canvasPreferences) { app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences).file.pngCompressionLevel }
    SideEffect { app.inkloom.document.StreamingPng.compressionLevel = pngLevel }
    LaunchedEffect(Unit) {
        if(app.inkloom.settings.EditorWorkspaceStore(context).takeRecoveryNotice()) Toast.makeText(context,
            settings.language.text("The workspace was recovered. The damaged layout was preserved for recovery.","工作区已恢复；损坏的布局数据已保留以供恢复。"),Toast.LENGTH_LONG).show()
    }
    var importedBrushes by remember { mutableStateOf(brushStore.load()) }
    var brushGroups by remember { mutableStateOf(BrushGroupOperations.reconcileRegisteredGroups(brushGroupStore.load(), importedBrushes)) }
    var brushImportFailures by remember { mutableStateOf(brushImportFailureStore.load()) }
    var brushImportFailuresOpen by remember { mutableStateOf(false) }
    var pendingBrushImportGroup by remember { mutableStateOf<String?>(null) }
    /** The brush tree as it stands: as saved, or made once from the old pages and groups. */
    fun currentBrushTree() = resolveBrushTree(settings, importedBrushes, brushGroups)
    fun saveBrushTree(tree: app.inkloom.settings.BrushTree) {
        val text = app.inkloom.settings.BrushTree.encode(tree)
        if (text != settings.brushTree) updateSettings(settings.copy(brushTree = text))
    }
    val deepFolderNote = settings.language.text("Some folders were deeper than five levels; their brushes were put in the fifth level.",
        "部分文件夹超过 5 层，其中的笔刷已放入第 5 层。")

    fun brushSourceName(uri: Uri): String = runCatching {
        context.contentResolver.query(
            uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null,
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty().ifBlank { settings.language.text("Brush import", "笔刷导入") }

    fun persistBrushImportOutcome(uri: Uri, displayName: String, targetGroup: String, result: Result<BrushImportBatch>) {
        val batch = result.getOrNull()
        val failedRecords = batch?.ledger?.records?.filter { it.finalState != BrushImportFinalState.IMPORTED_USABLE }.orEmpty()
        if (result.isSuccess && failedRecords.isEmpty()) {
            brushImportFailureStore.removeSource(uri.toString(), targetGroup)
        } else {
            // What the brushes left out brought along is of no use.
            app.inkloom.importer.BrushCleanupFlag(context).pending = true
            brushImportFailureStore.record(
                sourceUri = uri.toString(),
                displayName = displayName,
                targetGroup = targetGroup,
                reasons = failedRecords.flatMap { it.rejectionReasons }.ifEmpty {
                    listOf(result.exceptionOrNull()?.message ?: settings.language.text("Import did not produce a usable brush", "导入未生成可用笔刷"))
                },
                finalStates = failedRecords.map { it.finalState.name }.ifEmpty { listOf("FILE_ERROR") },
            )
        }
        brushImportFailures = brushImportFailureStore.load()
    }

    LaunchedEffect(Unit) {
        val refreshed = withContext(Dispatchers.IO) {
            repository.refreshMetadataLibrary(importedBrushes)
                .filter { brush -> brush.compatibility != Compatibility.FAILED && brush.v5PresetJson != null }
        }.distinctBy(ImportedBrush::id).let {
            app.inkloom.brushpresetv5.BrushInPlaceEdit.followFactoryPaintTool(
                app.inkloom.brushpresetv5.BrushInPlaceEdit.followFactoryGroups(it, systemBrushCatalog()), systemBrushCatalog())
        }
        if (refreshed != importedBrushes) { importedBrushes = refreshed; brushStore.save(refreshed) }
        val reconciledGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, refreshed)
        if (reconciledGroups != brushGroups) { brushGroups = reconciledGroups; brushGroupStore.save(reconciledGroups) }
        // The first start after an update builds the brush tree from the old pages and groups, once.
        saveBrushTree(currentBrushTree())
    }

    /** Work under way that uses brush files the library does not name yet; none are cleaned up meanwhile. Main thread only. */
    val brushFilesInUse = remember { java.util.concurrent.atomic.AtomicInteger() }
    fun launchBrushImport(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) {
        brushFilesInUse.incrementAndGet()
        importScope.launch(block = block).invokeOnCompletion { brushFilesInUse.decrementAndGet() }
    }
    val brushCleanup = remember { app.inkloom.importer.BrushCleanupFlag(context) }
    /** Deletes the user's brushes [ids] for good. Their files go once the editor is closed, when no undo can bring back a line that uses one. */
    fun deleteBrushes(ids: Set<String>) {
        importedBrushes = importedBrushes.filterNot { it.id in ids }
        brushStore.save(importedBrushes)
        brushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, importedBrushes)
        brushGroupStore.save(brushGroups)
        brushCleanup.pending = true
        // Set again once the histories are gone: a cleanup before that still found the files in use.
        importScope.launch(Dispatchers.IO) { app.inkloom.importer.forgetBrushHistories(context, ids); brushCleanup.pending = true }
    }
    /** Frees the space of brush files nothing uses any more, a few at a time, as long as the Library shows and no brush comes in. */
    LaunchedEffect(destination) {
        if (destination != AppDestination.LIBRARY) return@LaunchedEffect
        delay(BRUSH_CLEANUP_DELAY_MILLIS)
        repeat(3) {
            if (!brushCleanup.pending) return@LaunchedEffect
            val library = importedBrushes
            fun quiet() = brushFilesInUse.get() == 0 && importedBrushes === library
            if (!quiet()) { delay(BRUSH_CLEANUP_DELAY_MILLIS); return@repeat }
            val unused = withContext(Dispatchers.IO) { runCatching { app.inkloom.importer.BrushFileCleanup.of(context).unused() } }.getOrNull() ?: return@LaunchedEffect
            var freed = 0L
            for (some in unused.chunked(16)) {
                if (!quiet()) return@repeat
                some.forEach { file -> val size = file.length(); if (file.delete()) { freed += size; file.parentFile?.takeIf { it.list()?.isEmpty() == true && it.parentFile != context.filesDir }?.delete() } }
                kotlinx.coroutines.yield()
            }
            brushCleanup.pending = false
            val megabytes = freed / (1024 * 1024)
            if (megabytes > 0) Toast.makeText(context, settings.language.text("Freed $megabytes MB of brush files no longer used.",
                "已清理不再使用的笔刷文件，释放 $megabytes MB。"), Toast.LENGTH_LONG).show()
        }
    }

    /** Brush packs: each recreates its categories inside the category open in the brushes panel. */
    fun importBrushPacks(uris: List<Uri>) = launchBrushImport {
        for (uri in uris) {
            val work = java.io.File(context.cacheDir, "brush-pack-${System.nanoTime()}")
            try {
                val (pack, imported) = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    work.mkdirs()
                    val source = java.io.File(work, "pack.zip")
                    context.contentResolver.openInputStream(uri)?.use { input -> source.outputStream().use { input.copyTo(it) } }
                        ?: error(settings.language.text("The brush pack could not be opened", "无法打开笔刷包"))
                    val read = app.inkloom.importer.BrushPackCodec.read(source, java.io.File(work, "brushes"))
                    fun paths(node: app.inkloom.settings.BrushPackNode): List<String> = node.brushes + node.children.flatMap(::paths)
                    read to paths(read).distinct().associateWith { path ->
                        repository.importDetailed(Uri.fromFile(java.io.File(path))).getOrNull()?.renderableBrushes.orEmpty()
                    }
                }
                val before = currentBrushTree()
                val merged = BrushGroupOperations.mergeImports(importedBrushes, imported.values.flatten())
                // A brush already in the library is placed as the one there.
                fun idsFor(path: String) = imported[path].orEmpty().mapNotNull { brush ->
                    (merged.firstOrNull { it.id == brush.id } ?: merged.firstOrNull { it.sha256 != null && it.sha256 == brush.sha256 && it.name == brush.name })?.id
                }
                fun mapped(node: app.inkloom.settings.BrushPackNode): app.inkloom.settings.BrushPackNode =
                    node.copy(brushes = node.brushes.flatMap(::idsFor).distinct(), children = node.children.map(::mapped))
                val (placed, flattened) = before.placePack(before.openCategory?.id ?: app.inkloom.settings.BrushTree.MINE, mapped(pack))
                saveBrushTree(placed)
                importedBrushes = merged
                brushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, merged)
                withContext(Dispatchers.IO) { brushStore.save(merged); brushGroupStore.save(brushGroups) }
                val count = imported.values.sumOf { it.size }
                val missing = imported.count { it.value.isEmpty() }
                Toast.makeText(context, listOfNotNull(
                    settings.language.text("Brush pack \"${pack.name}\": $count brushes.", "笔刷包「${pack.name}」：$count 支笔刷。"),
                    settings.language.text("$missing could not be read.", "$missing 支无法读取。").takeIf { missing > 0 },
                    deepFolderNote.takeIf { flattened },
                ).joinToString(" "), Toast.LENGTH_LONG).show()
            } catch (failure: Exception) {
                importError = ImportFailure.opening(failure, settings.language)
            } finally {
                withContext(Dispatchers.IO) { work.deleteRecursively() }
            }
        }
    }
    var folderImportProgress by remember { mutableStateOf<String?>(null) }
    val stopFolderImport = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val brushPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked ->
        val targetGroup = pendingBrushImportGroup
        pendingBrushImportGroup = null
        if (picked.isNotEmpty()) launchBrushImport {
            // Packs by name, or a zip by the contents list inside (a picker may have saved a pack as ".zip").
            val (packUris, uris) = withContext(Dispatchers.IO) { picked.partition { uri ->
                app.inkloom.importer.BrushPackCodec.isPack(brushSourceName(uri)) { runCatching { context.contentResolver.openInputStream(uri) }.getOrNull() } } }
            if (packUris.isNotEmpty()) importBrushPacks(packUris)
            if (uris.isEmpty()) return@launchBrushImport
            // Many files, or a group of many sub tools, take a while: show how far it is, and let it stop between files.
            val names = uris.map(::brushSourceName)
            val showProgress = uris.size > 3 || names.any { it.endsWith(".${app.inkloom.importer.SutGroupReader.EXTENSION}", ignoreCase = true) }
            stopFolderImport.set(false)
            val results = try {
                uris.mapIndexedNotNull { index, uri ->
                    if (stopFolderImport.get()) return@mapIndexedNotNull null
                    if (showProgress) folderImportProgress = "${index + 1} / ${uris.size}\n${names[index]}"
                    withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        uri to repository.importDetailed(uri)
                    }
                }
            } finally { if (showProgress) folderImportProgress = null }
            withContext(Dispatchers.Main.immediate) {
                results.forEach { (uri, result) -> persistBrushImportOutcome(uri, brushSourceName(uri), targetGroup.orEmpty(), result) }
                val batchResults = results.map(Pair<Uri, Result<BrushImportBatch>>::second)
                val batches = batchResults.mapNotNull { it.getOrNull() }
                val additions = batches.flatMap { it.renderableBrushes }.let { brushes ->
                    targetGroup?.let { group ->
                        brushes.map { brush ->
                            val nestedGroup = BrushGroupOperations.nest(group, brush.groupName)
                            BrushGroupOperations.assign(brush, nestedGroup)
                        }
                    } ?: brushes
                }
                val existingGroupKeys = brushGroups.map { it.trim().lowercase() }.toSet()
                val groupsCreated = additions.map(ImportedBrush::groupName).map(String::trim)
                    .filter(String::isNotEmpty).distinctBy(String::lowercase)
                    .count { it.lowercase() !in existingGroupKeys }
                val merged = BrushGroupOperations.mergeImports(importedBrushes, additions)
                var flattened = false
                if (targetGroup == null) {
                    // Into the category open in the brushes panel; a file holding several groups keeps them as sub-categories.
                    val known = importedBrushes.mapTo(mutableSetOf(), ImportedBrush::id)
                    val added = merged.filter { it.id !in known }
                    val entries = batches.filterNot(BrushImportBatch::isSubToolGroup).flatMap { batch ->
                        val ids = batch.renderableBrushes.mapTo(mutableSetOf(), ImportedBrush::id)
                        val mine = added.filter { it.id in ids }
                        val grouped = mine.map { it.groupName }.distinct().size > 1
                        mine.map { (if (grouped) app.inkloom.settings.BrushTree.groupSegments(it.groupName) else emptyList()) to it.id }
                    }
                    val before = currentBrushTree()
                    val open = before.openCategory?.id ?: app.inkloom.settings.BrushTree.MINE
                    val (filed, cut) = before.place(open, entries)
                    // A sub tool group is a category of its own, and grows the one it made before.
                    val grouped = batches.filter(BrushImportBatch::isSubToolGroup).flatMap { it.renderableBrushes }.mapTo(mutableSetOf(), ImportedBrush::id)
                    val (placed, cutGroups) = filed.placeGroup(open, added.filter { it.id in grouped }.map { app.inkloom.settings.BrushTree.groupSegments(it.groupName) to it.id })
                    saveBrushTree(placed); flattened = cut || cutGroups
                }
                importedBrushes = merged
                brushStore.save(importedBrushes)
                brushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, importedBrushes)
                brushGroupStore.save(brushGroups)
                if (flattened) Toast.makeText(context, deepFolderNote, Toast.LENGTH_LONG).show()
                val importLedger = BrushImportLedger.combine(batches.map(BrushImportBatch::ledger))
                    .withGroupsCreated(groupsCreated)
                val importSummary = importLedger.summary
                val fileFailures = batchResults.count { it.isFailure }
                val summary = settings.language.text(
                    "Source files: ${importSummary.sourceFilesScanned}; containers: ${importSummary.sourceContainers}; " +
                        "brushes discovered: ${importSummary.brushesDiscovered}; parsed: ${importSummary.parsed}; " +
                        "mapped: ${importSummary.mapped}; renderable: ${importSummary.renderable}; " +
                        "imported usable: ${importSummary.importedUsable}; rejected: ${importSummary.rejectedUnsupported}; " +
                        "failed: ${importSummary.failed}; groups discovered: ${importSummary.groupsDiscovered}; " +
                        "groups created: ${importSummary.groupsCreated}; file errors: $fileFailures.",
                    "源文件：${importSummary.sourceFilesScanned}；容器：${importSummary.sourceContainers}；" +
                        "发现笔刷：${importSummary.brushesDiscovered}；已解析：${importSummary.parsed}；" +
                        "已映射：${importSummary.mapped}；可渲染：${importSummary.renderable}；" +
                        "已导入可用：${importSummary.importedUsable}；已拒绝：${importSummary.rejectedUnsupported}；" +
                        "失败：${importSummary.failed}；发现分组：${importSummary.groupsDiscovered}；" +
                        "创建分组：${importSummary.groupsCreated}；文件错误：$fileFailures。",
                )
                if (importSummary.rejectedUnsupported > 0 || importSummary.failed > 0 || fileFailures > 0) {
                    val reasons = (importLedger.records.filter { it.rejectionReasons.isNotEmpty() }
                        .map { record -> "${record.sourceBrushName}: ${ImportFailure.brush(record.rejectionReasons, settings.language)}" } +
                        batchResults.mapNotNull { it.exceptionOrNull()?.message })
                        .distinct().take(12)
                    importError = listOf(summary, reasons.joinToString("\n")).filter(String::isNotBlank).joinToString("\n\n")
                } else {
                    Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    var folderImportReport by remember { mutableStateOf<String?>(null) }
    val brushFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && folderImportProgress == null) {
            stopFolderImport.set(false)
            folderImportProgress = settings.language.text("Scanning brush folders…", "正在扫描笔刷文件夹…")
            launchBrushImport {
                val issues=mutableListOf<String>()
                var imported=0; var duplicates=0; var rejected=0; var processed=0; var skipped=0; var total=0
                // The folder stands for the category open in the brushes panel; its sub-folders become sub-categories.
                val target=currentBrushTree().openCategory?.id ?: app.inkloom.settings.BrushTree.MINE
                var flattened=false
                fun below(groupName: String)=app.inkloom.settings.BrushTree.groupSegments(groupName).drop(1)
                try {
                    val tree=app.inkloom.importer.BrushDocumentTree(context.contentResolver,uri)
                    val plan=withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        tree.scan(stopFolderImport::get)
                    }
                    issues += plan.errors; skipped=plan.skipped; total=plan.files.size
                    brushGroups=BrushGroupOperations.reconcileRegisteredGroups(brushGroups+plan.groups,importedBrushes)
                    currentBrushTree().place(target, emptyList(), plan.groups.map(::below).filter { it.isNotEmpty() }).let { (tree, cut) -> saveBrushTree(tree); flattened=flattened || cut }
                    withContext(Dispatchers.IO) { brushGroupStore.save(brushGroups) }
                    for(source in plan.files) {
                        if(stopFolderImport.get()) break
                        folderImportProgress="${processed+1} / $total\n${source.path}"
                        val sourceUri=tree.uri(source.id)
                        val result=withContext(Dispatchers.IO) { repository.importDetailed(sourceUri) }
                        persistBrushImportOutcome(sourceUri, source.path, source.group, result)
                        val batch=result.getOrNull()
                        if(batch == null) issues += "${source.path}: ${result.exceptionOrNull()?.message}"
                        else {
                            rejected += batch.ledger.summary.rejectedUnsupported+batch.ledger.summary.failed
                            batch.ledger.records.filter { it.rejectionReasons.isNotEmpty() }.forEach { record -> issues += "${source.path} · ${record.sourceBrushName}: ${record.rejectionReasons.joinToString()}" }
                            val additions=batch.renderableBrushes.mapNotNull { brush ->
                                runCatching { app.inkloom.importer.BrushFolderImport.assign(source,brush) }.getOrElse { issues += "${source.path}: ${it.message}"; null }
                            }
                            val merged=app.inkloom.importer.BrushFolderImport.merge(importedBrushes,additions)
                            imported += merged.size-importedBrushes.size; duplicates += additions.size-(merged.size-importedBrushes.size)
                            val known=importedBrushes.mapTo(mutableSetOf(),ImportedBrush::id)
                            currentBrushTree().place(target, merged.filter { it.id !in known }.map { below(it.groupName) to it.id }).let { (tree, cut) -> saveBrushTree(tree); flattened=flattened || cut }
                            importedBrushes=merged
                            brushGroups=BrushGroupOperations.reconcileRegisteredGroups(brushGroups,merged)
                            // Persist each completed file before allowing Stop or another source.
                            withContext(Dispatchers.IO) { brushStore.save(merged); brushGroupStore.save(brushGroups) }
                        }
                        processed++
                    }
                } catch(failure: Exception) { issues += failure.message.orEmpty() }
                finally {
                    folderImportProgress=null
                    val summary=settings.language.text(
                        "${if(stopFolderImport.get()) "Stopped" else "Finished"}: $processed / $total files. Imported $imported brushes; $duplicates duplicates; $rejected rejected or failed brushes; $skipped non-brush files skipped.",
                        "${if(stopFolderImport.get()) "已停止" else "已完成"}：$processed / $total 个文件。新增 $imported 支笔刷，跳过 $duplicates 支重复笔刷，$rejected 支笔刷不支持或失败，跳过 $skipped 个非笔刷文件。")
                    folderImportReport=(listOf(summary)+listOfNotNull(deepFolderNote.takeIf { flattened })+issues).joinToString("\n\n")
                }
            }
        }
    }
    folderImportProgress?.let { progress ->
        BrushFolderImportProgressDialog(progress, settings.language) { stopFolderImport.set(true) }
    }
    folderImportReport?.let { report -> StudioDialog(onDismissRequest={folderImportReport=null},title={Text(settings.language.text("Folder import result", "文件夹导入结果"))},
        text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())) {Text(report)}},confirmButton={TextButton(onClick={folderImportReport=null}) {Text(settings.language.text("Done", "完成"))}}) }
    fun retryBrushImport(failure: BrushImportFailure) {
        launchBrushImport {
            val uri = Uri.parse(failure.sourceUri)
            val result = withContext(Dispatchers.IO) { repository.importDetailed(uri) }
            withContext(Dispatchers.Main.immediate) {
                result.getOrNull()?.let { batch ->
                    val additions = batch.renderableBrushes.map { brush ->
                        val nestedGroup = failure.targetGroup.takeIf(String::isNotBlank)
                            ?.let { BrushGroupOperations.nest(it, brush.groupName) }
                            ?: brush.groupName
                        BrushGroupOperations.assign(brush, nestedGroup)
                    }
                    importedBrushes = BrushGroupOperations.mergeImports(importedBrushes, additions)
                    brushStore.save(importedBrushes)
                    brushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, importedBrushes)
                    brushGroupStore.save(brushGroups)
                }
                persistBrushImportOutcome(uri, failure.displayName, failure.targetGroup, result)
                if (result.isSuccess && result.getOrThrow().ledger.records.all { it.finalState == BrushImportFinalState.IMPORTED_USABLE }) {
                    Toast.makeText(context, settings.language.text("Brush import retry succeeded.", "笔刷重新导入成功。"), Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    if (brushImportFailuresOpen) BrushImportFailuresDialog(
        failures = brushImportFailures,
        language = settings.language,
        onDismiss = { brushImportFailuresOpen = false },
        onRetry = ::retryBrushImport,
        onDelete = { failure -> brushImportFailureStore.remove(failure.id); brushImportFailures = brushImportFailureStore.load() },
        onClear = { brushImportFailureStore.clear(); brushImportFailures = emptyList() },
    )
    /** File > New from clipboard: the image on the clipboard as a new canvas of its size, from the library or the editor. */
    fun openImage(uri: Uri, title: String) { runCatching { viewModel.importImage(uri, title) }.onSuccess { destination = AppDestination.EDITOR }
        .onFailure { Toast.makeText(context, it.message ?: "Could not read the image", Toast.LENGTH_LONG).show() } }
    /** A new painting canvas made from [image], whose bottom layer it becomes; see [InkloomViewModel.createPictureFromImageAsync]. */
    fun newPictureFromImage(image: app.inkloom.document.ImageCanvasSource, title: String, width: Int, height: Int, paperColor: Long,
        dpi: Int?, start: (String) -> Unit, onResult: (Result<Unit>) -> Unit) {
        viewModel.createPictureFromImageAsync(image, title, width, height, paperColor, dpi,
            settings.language.text("Background image", "背景图"), start) { result ->
            if (result.isSuccess) destination = AppDestination.EDITOR
            onResult(result.map { })
        }
    }
    fun newFromClipboard() {
        val uri = clipboardImage(context) ?: run {
            Toast.makeText(context, settings.language.text("No image on the clipboard", "剪贴板中没有图像"), Toast.LENGTH_SHORT).show(); return
        }
        fun refused(error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) return
            val refusal = error as? app.inkloom.document.ImageCanvasRefusal
            Toast.makeText(context, refusal?.let { settings.language.text(it.english, it.chinese) }
                ?: settings.language.text("Could not create a canvas from this image.", "无法用这张图片创建画布。"), Toast.LENGTH_LONG).show()
        }
        importScope.launch {
            val image = runCatching { withContext(Dispatchers.IO) { app.inkloom.document.ImageCanvasSource.copy(context, uri) } }
                .getOrElse { refused(it); return@launch }
            // The clipboard's image at its own size, on white paper, like New's Create from image.
            val size = runCatching { app.inkloom.document.ImageCanvasLayout.canvasSize(image.width, image.height,
                app.inkloom.document.ImagePlacement.IMAGE_SIZE, 0, 0) }.getOrElse { image.close(); refused(it); return@launch }
            newPictureFromImage(image, settings.language.text("Clipboard", "剪贴板"), size.first, size.second,
                app.inkloom.document.PaperColorCatalog.WHITE, null, start = {}) { result -> result.exceptionOrNull()?.let(::refused) }
        }
    }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null } ?: settings.language.text("Imported document", "导入的文档")
            when {
                name.endsWith(".inkloom", true) || isInkloomPackage(context, uri) -> {
                    viewModel.importBundleAsync(uri) { result ->
                        result.onSuccess { destination = AppDestination.EDITOR }.onFailure { importError = ImportFailure.opening(it, settings.language) }
                    }
                    return@runCatching
                }
                name.endsWith(".pdf", true) -> {
                    viewModel.importPdfAsync(uri, name) { result ->
                        result.onSuccess { destination = AppDestination.EDITOR }
                            .onFailure { if (it !is kotlinx.coroutines.CancellationException) importError = ImportFailure.opening(it, settings.language) }
                    }
                    return@runCatching
                }
                name.substringAfterLast('.').lowercase() in setOf("psd", "psb", "ora", "tif", "tiff", "zip", "aseprite", "ase", "clip") || isClipFile(context, uri) -> {
                    viewModel.importArtworkAsync(uri, name, onWarning = { importError = settings.language.text(it.english, it.chinese) }) { result ->
                        result.onSuccess { destination = AppDestination.EDITOR }.onFailure { importError = ImportFailure.opening(it, settings.language) }
                    }
                    return@runCatching
                }
                else -> viewModel.importImage(uri, name)
            }
            destination = AppDestination.EDITOR
        }.onFailure { importError = ImportFailure.opening(it, settings.language) }
    }
    // Export and share report in their own words; the import dialog used to announce export errors.
    fun exportFinished(result: Result<Unit>, onSuccess: () -> Unit = {
        Toast.makeText(context, settings.language.text("Export saved.", "已导出。"), Toast.LENGTH_SHORT).show()
    }) {
        result.onSuccess { onSuccess() }.onFailure { error ->
            android.util.Log.e("Inkloom", "Export failed", error)
            Toast.makeText(context, settings.language.text("Could not export: ${error.message ?: "unknown error"}",
                "无法导出：${error.message ?: "未知错误"}"), Toast.LENGTH_LONG).show()
        }
    }
    // The file picker returns after the editor or Library chose a notebook; remember which one.
    var pendingExportDocumentId by rememberSaveable { mutableStateOf<String?>(null) }
    var bookPreview by remember { mutableStateOf<Pair<InkDocument, Int?>?>(null) }
    // Animation export: the folder and width chosen in the timeline, until the file is picked.
    var pendingAnimationExport by remember { viewModel.retained.state<Pair<String, app.inkloom.document.AnimationExportOptions>?>("animation") { null } }
    val documentTools = remember { DocumentTools().apply { applyWork = viewModel::setWorkSettings } }
    val editorBridge = remember(viewModel) {
        EditorBridge(
            documentTools = documentTools,
            settings = { settings },
            updateSettings = ::updateSettings,
            pageSize = { viewModel.currentPage()?.let { it.width to it.height } },
            insertText = { element ->
                val document = viewModel.currentDocument()
                val page = viewModel.currentPage()
                if (document != null && page != null) viewModel.addElement(document.id, page.id, element)
            },
            putElement = { element ->
                val document = viewModel.currentDocument()
                val page = viewModel.currentPage()
                if (document != null && page != null) viewModel.addElement(document.id, page.id, element)
            },
        )
    }
    fun animationPicked(uri: android.net.Uri?, format: app.inkloom.document.AnimationExportFormat) {
        val (folderId, options) = pendingAnimationExport ?: return
        pendingAnimationExport = null
        if (uri == null) return
        Toast.makeText(context, settings.language.text("Exporting animation…", "正在导出动画…"), Toast.LENGTH_SHORT).show()
        viewModel.exportAnimation(uri, folderId, options, format) { exportFinished(it) }
    }
    val gifExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/gif")) { animationPicked(it, app.inkloom.document.AnimationExportFormat.GIF) }
    val videoExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { animationPicked(it, app.inkloom.document.AnimationExportFormat.MP4) }
    val apngExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { animationPicked(it, app.inkloom.document.AnimationExportFormat.APNG) }
    val sheetExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { animationPicked(it, app.inkloom.document.AnimationExportFormat.SHEET) }
    val sequenceExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { animationPicked(it, app.inkloom.document.AnimationExportFormat.PNG_SEQUENCE) }
    val webpExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/webp")) { animationPicked(it, app.inkloom.document.AnimationExportFormat.WEBP) }
    fun takeExportDocumentId(): String? = (pendingExportDocumentId ?: viewModel.currentDocument()?.id).also { pendingExportDocumentId = null }
    // PDF resolution and page batch settings are chosen in a dialog before the file picker opens.
    var printExportDialog by remember { mutableStateOf<Pair<InkDocument, NotebookOutput>?>(null) }
    var pendingPdfExport by remember { viewModel.retained.state("pdf") { app.inkloom.document.PdfExportOptions() } }
    var pendingPagesExport by remember { viewModel.retained.state("pages") { PageRasterExportOptions() } }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val documentId = takeExportDocumentId()
        if (uri != null && documentId != null) viewModel.exportDocumentPdf(documentId, uri, pendingPdfExport) { exportFinished(it) }
    }
    val pagesExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val documentId = takeExportDocumentId()
        if (uri != null && documentId != null) {
            Toast.makeText(context, settings.language.text("Exporting pages…", "正在导出页面…"), Toast.LENGTH_SHORT).show()
            viewModel.exportDocumentPages(documentId, uri, pendingPagesExport) { exportFinished(it) }
        }
    }
    var pendingRasterExport by remember { viewModel.retained.state("page") { PageRasterExportOptions() } }
    val imageExportPicker = rememberLauncherForActivityResult(RasterExportContract()) { uri ->
        if (uri != null) viewModel.exportCurrentPage(uri, pendingRasterExport) { exportFinished(it) }
    }
    val bundleExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val documentId = takeExportDocumentId()
        if (uri != null && documentId != null) viewModel.exportDocumentBundle(documentId, uri) { exportFinished(it) }
    }
    var unreadableOpen by rememberSaveable { mutableStateOf(false) }
    var pendingUnreadableExportId by rememberSaveable { mutableStateOf<String?>(null) }
    val unreadableExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = pendingUnreadableExportId
        pendingUnreadableExportId = null
        if (uri != null && id != null) viewModel.exportUnreadableNotebook(id, uri) { exportFinished(it) }
    }
    fun shareNotebookPdf(document: InkDocument) {
        Toast.makeText(context, settings.language.text("Preparing PDF…", "正在准备 PDF…"), Toast.LENGTH_SHORT).show()
        val file = ShareSheet.newFile(context, document.title, "pdf")
        viewModel.writeDocumentPdf(document.id, file) { result ->
            exportFinished(result) { ShareSheet.open(context, file, "application/pdf", settings.language.text("Share PDF", "分享 PDF")) }
        }
    }
    fun shareCurrentPage(options: PageRasterExportOptions) {
        val title = viewModel.currentDocument()?.title ?: "Inkloom"
        val file = ShareSheet.newFile(context, "$title page", options.format.extension)
        viewModel.exportCurrentPage(Uri.fromFile(file), options) { result ->
            exportFinished(result) { ShareSheet.open(context, file, options.format.mime, settings.language.text("Share page", "分享页面")) }
        }
    }
    fun produceNotebookOutput(document: InkDocument, output: NotebookOutput) = when (output) {
        NotebookOutput.SHARE_PDF -> shareNotebookPdf(document)
        NotebookOutput.EXPORT_PDF, NotebookOutput.EXPORT_PAGES -> printExportDialog = document to output
        NotebookOutput.EXPORT_PACKAGE -> { pendingExportDocumentId = document.id; bundleExportPicker.launch(app.inkloom.document.ShareFileName.of(document.title, "inkloom.zip")) }
        NotebookOutput.BOOK_PREVIEW -> bookPreview = document to null
        NotebookOutput.EXPORT_WEBTOON -> documentTools.webtoonDocumentId = document.id
        NotebookOutput.EXPORT_EPUB -> documentTools.epubDocumentId = document.id
    }
    val libraryBackupExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val preferences = runCatching { AppSettingsBackupCodec.encode(settings, colorSetLibrary = colorPaletteStore.load(settings.language.text("Saved colors", "已存颜色")), panelWorkspace = panelState.backup()) }
                .getOrElse { error -> importError = ImportFailure.saving(error, settings.language); return@rememberLauncherForActivityResult }
            viewModel.exportLibraryBackup(uri, importedBrushes, brushGroups, preferences) { result ->
                result.onSuccess { Toast.makeText(context, settings.language.text("Library backup saved.", "资料库备份已保存。"), Toast.LENGTH_LONG).show() }
                    .onFailure { importError = ImportFailure.saving(it, settings.language) }
            }
        }
    }
    var damagedBackupUri by remember { mutableStateOf<Uri?>(null) }
    var damagedBackupIssues by remember { mutableStateOf(emptyList<String>()) }
    fun handleBackupRestore(uri: Uri, result: Result<app.inkloom.document.LibraryRestoreResult>, offerRecovery: Boolean) {
            result.onSuccess { restored ->
                damagedBackupUri = null
                importedBrushes = (importedBrushes + restored.brushes).distinctBy(ImportedBrush::id)
                brushStore.save(importedBrushes)
                brushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups + restored.brushGroups, importedBrushes)
                brushGroupStore.save(brushGroups)
                restored.preferences?.let { bytes ->
                    AppSettingsBackupCodec.decode(bytes).onSuccess { preferences ->
                        val restoredSettings = preferences.settings.copy(
                            toolboxQuickSlots = ToolboxQuickSlots.remapBrushIds(preferences.settings.toolboxQuickSlots, restored.brushIdMappings),
                        )
                        val workspace = preferences.panelWorkspace
                        val moved = workspace?.let { panelState.restoreSettingsBackup(it, settings.language.text("Previous layout", "之前的布局"), restoredSettings) }
                        updateSettings((moved?.toolRail ?: workspace?.toolRail)?.applyTo(restoredSettings) ?: restoredSettings)
                        val savedColors = settings.language.text("Saved colors", "已存颜色")
                        colorPaletteStore.replace(ColorSetLibrary.restored(colorPaletteStore.load(savedColors), preferences.colorSetLibrary, preferences.colorPalette, savedColors))
                    }.onFailure { error ->
                        importError = settings.language.text(
                            "Notes and brushes were restored, but app settings were ignored: ${error.message}",
                            "笔记和笔刷已恢复，但应用设置因损坏而被忽略：${error.message}",
                        )
                    }
                }
                Toast.makeText(
                    context,
                    settings.language.text(
                        "Restored ${restored.documents.size} notes and ${restored.brushes.size} brushes.",
                        "已恢复 ${restored.documents.size} 份笔记和 ${restored.brushes.size} 支笔刷。",
                    ),
                    Toast.LENGTH_LONG,
                ).show()
                if (restored.skippedItems.isNotEmpty()) importError = settings.language.text(
                    "Recovered intact items; skipped ${restored.skippedItems.size} damaged items:\n${restored.skippedItems.joinToString("\n")}",
                    "已救回完好内容；跳过 ${restored.skippedItems.size} 个损坏项目：\n${restored.skippedItems.joinToString("\n")}",
                )
            }.onFailure { error ->
                if (offerRecovery && error is app.inkloom.document.LibraryBackupIntegrityException) {
                    damagedBackupUri = uri
                    damagedBackupIssues = error.issues
                } else {
                    damagedBackupUri = null
                    importError = ImportFailure.opening(error, settings.language)
                }
            }
    }
    fun restoreBackup(uri: Uri, recoverIntactItems: Boolean = false) {
        brushFilesInUse.incrementAndGet()
        viewModel.restoreLibraryBackup(uri, recoverIntactItems) { result ->
            handleBackupRestore(uri, result, offerRecovery = !recoverIntactItems)
            brushFilesInUse.decrementAndGet()
        }
    }
    val libraryBackupImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) restoreBackup(uri)
    }
    val shortcutProfileExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ShortcutProfileCodec.MIME_TYPE)) { uri ->
        if (uri != null) runCatching {
            val profile = ShortcutProfile(settings.shortcutBindings, settings.shortcutBrushGroupTargets, settings.toolboxQuickSlots, settings.shortcutAxisBindings, settings.shortcutButtonBindings)
            context.contentResolver.openOutputStream(uri, "wt")?.use { output -> output.write(ShortcutProfileCodec.encode(profile)) }
                ?: error("Unable to open the shortcut profile destination.")
            Toast.makeText(context, settings.language.text("Shortcut profile saved.", "快捷键配置已保存。"), Toast.LENGTH_LONG).show()
        }.onFailure { importError = ImportFailure.saving(it, settings.language) }
    }
    val shortcutProfileImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val imported = context.contentResolver.openInputStream(uri)?.use { ShortcutProfileCodec.decodeProfile(it).getOrThrow() }
                ?: error("Unable to open the shortcut profile.")
            updateSettings(settings.copy(shortcutBindings = imported.bindings, shortcutAxisBindings = imported.axisBindings, shortcutButtonBindings = imported.buttonBindings, shortcutBrushGroupTargets = imported.brushGroupTargets, toolboxQuickSlots = imported.quickSlots))
            Toast.makeText(context, settings.language.text("Shortcut profile restored.", "快捷键配置已恢复。"), Toast.LENGTH_LONG).show()
        }.onFailure { importError = ImportFailure.opening(it, settings.language) }
    }
    var pendingBrushPack by remember { mutableStateOf<app.inkloom.settings.BrushPackNode?>(null) }
    val brushPackExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(app.inkloom.importer.BrushPackCodec.MIME_TYPE)) { uri ->
        val pack = pendingBrushPack
        pendingBrushPack = null
        if (uri != null && pack != null) importScope.launch {
            val library = (systemBrushCatalog() + importedBrushes).associateBy(ImportedBrush::id)
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "w")?.use { output ->
                        app.inkloom.importer.BrushPackCodec.write(pack, library, repository::writePackage, output)
                    } ?: error(settings.language.text("The selected destination could not be opened", "无法打开所选位置"))
                }
            }.onSuccess { written ->
                Toast.makeText(context, listOfNotNull(
                    settings.language.text("Exported ${written.brushes} brushes.", "已导出 ${written.brushes} 支笔刷。"),
                    settings.language.text("Left out: ${written.skipped.joinToString()}", "未能导出：${written.skipped.joinToString("、")}").takeIf { written.skipped.isNotEmpty() },
                ).joinToString(" "), Toast.LENGTH_LONG).show()
            }.onFailure { importError = ImportFailure.saving(it, settings.language) }
        }
    }
    val brushExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.inkloom.brush+zip")) { uri ->
        val brush = pendingBrushExport
        pendingBrushExport = null
        if (uri != null && brush != null) repository.export(brush, uri).onFailure { importError = ImportFailure.saving(it, settings.language) }
    }
    // Export sub tool as a .sut file: written to a cache file, then copied to the picked file.
    val sutExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val brush = BrushSutExport.pending
        BrushSutExport.pending = null
        if (uri != null && brush != null) runCatching {
            val temporary = java.io.File.createTempFile("export", ".sut", context.cacheDir)
            try {
                app.inkloom.importer.SutBrushWriter.write(brush, temporary)
                context.contentResolver.openOutputStream(uri)?.use { out -> temporary.inputStream().use { it.copyTo(out) } } ?: error("Could not write the file")
            } finally { temporary.delete() }
        }.onFailure { importError = ImportFailure.saving(it, settings.language) }
    }
    LaunchedEffect(BrushSutExport.pending) {
        BrushSutExport.pending?.let { brush -> sutExportPicker.launch("${brush.name.replace(Regex("[\\/:*?\"<>|]"), "_").ifBlank { "Sub tool" }}.sut") }
    }
    val pageImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            viewModel.insertImage(uri)
        }.onFailure { importError = ImportFailure.opening(it, settings.language) }
    }
    // Materials: opened from the editor with the layer that "Current layer" registers.
    var materialsLayerId by remember { mutableStateOf<String?>(null) }
    val materialPayloads = remember { MaterialPayloadHooks(
        brushes = { importedBrushes }, exportBrush = { brush, uri -> repository.export(brush, uri) },
        importBrushes = { uri -> repository.importAll(uri).map { brushes ->
            importedBrushes = BrushGroupOperations.mergeImports(importedBrushes, brushes)
            brushStore.save(importedBrushes)
            brushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, importedBrushes)
            brushGroupStore.save(brushGroups)
        } },
        settings = { settings }, changeSettings = ::updateSettings,
        colorSets = app.inkloom.settings.ColorSetLibraryStore(context), cacheDir = context.cacheDir,
        restoreWorkspace = { bytes -> restoreWorkspaceLayout(panelState, bytes) { rail -> updateSettings(rail.applyTo(settings)) } }) }
    val materialHost = rememberMaterialHost(viewModel.materialLibrary, settings.language, materialPayloads) { material ->
        libraryState.selectedDocumentId?.let { viewModel.addPageFromTemplate(it, material.id) }
    }
    val fileObjectPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            viewModel.insertFileObject(uri) { importError = it }
        }.onFailure { importError = ImportFailure.opening(it, settings.language) }
    }
    fun updateFileObjects() {
        val documentId = libraryState.selectedDocumentId ?: return
        val pageId = libraryState.selectedPageId ?: return
        viewModel.updateFileObjects(documentId, pageId) { updated, missing ->
            Toast.makeText(context, settings.language.text(
                "Updated $updated file objects" + if (missing.isEmpty()) "" else ". Missing: ${missing.joinToString()}",
                "已更新 $updated 个文件对象" + if (missing.isEmpty()) "" else "。缺失：${missing.joinToString("、")}"), Toast.LENGTH_LONG).show()
        }
    }
    var pendingAppendDocumentId by rememberSaveable { mutableStateOf<String?>(null) }
    val appendPageFilesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val targetId = pendingAppendDocumentId
        pendingAppendDocumentId = null
        if (targetId != null && uris.isNotEmpty()) runCatching {
            val files = uris.map { uri ->
                runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: uri.lastPathSegment ?: "Imported file"
                uri to name
            }
            viewModel.appendFilesAsync(targetId, files) { result ->
                result.onFailure { if (it !is kotlinx.coroutines.CancellationException) importError = ImportFailure.opening(it, settings.language) }
            }
        }.onFailure { importError = ImportFailure.opening(it, settings.language) }
    }
    fun launchAppendPageFiles(documentId: String) {
        pendingAppendDocumentId = documentId
        appendPageFilesPicker.launch(arrayOf("application/pdf", "image/*", "application/zip", "image/vnd.adobe.photoshop", "image/openraster", "text/plain", "text/markdown"))
    }
    var pendingPageScan by remember { mutableStateOf<Pair<Uri, java.io.File>?>(null) }
    val pageScanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val pending = pendingPageScan
        pendingPageScan = null
        if (captured && pending != null) runCatching { viewModel.insertImage(pending.first) }.onFailure { importError = ImportFailure.opening(it, settings.language) }
        pending?.second?.delete()
    }
    fun launchPageScanner() {
        runCatching {
            val directory = java.io.File(context.cacheDir, "page-scans").apply { mkdirs() }
            val file = java.io.File.createTempFile("scan-", ".jpg", directory)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            pendingPageScan = uri to file
            pageScanLauncher.launch(uri)
        }.onFailure { importError = ImportFailure.opening(it, settings.language) }
    }
    val pageTemplatePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: settings.language.text("Imported template", "导入的模板")
            val imported = viewModel.importPageTemplates(uri, name)
            Toast.makeText(
                context,
                settings.language.text("Imported ${imported.size} page template(s).", "已导入 ${imported.size} 个页面模板。"),
                Toast.LENGTH_SHORT,
            ).show()
        }.onFailure { importError = ImportFailure.opening(it, settings.language) }
    }
    FilesPrintHost(viewModel, panelState, settings, materialPayloads)
    MediaHost(viewModel, settings, ::updateSettings)
    var deletionFailed by remember { mutableStateOf(false) }

    // The activity keeps its intent across recreation (rotation, interface size); import it once.
    var initialIntentHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialIntent) {
        if (initialIntentHandled) return@LaunchedEffect
        initialIntentHandled = true
        val uris = buildList<Uri> {
            initialIntent?.data?.let(::add)
            initialIntent?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let(::add)
        }
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                val type = context.contentResolver.getType(uri).orEmpty()
                val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
                // A damaged shared file reports an import issue instead of crashing the app.
                runCatching {
                    when {
                        name.endsWith(".inkloom", true) || isInkloomPackage(context, uri) -> viewModel.importBundleAsync(uri) { result ->
                            result.onSuccess { destination = AppDestination.EDITOR }.onFailure { importError = ImportFailure.opening(it, settings.language) }
                        }
                        type == "application/pdf" || name.endsWith(".pdf", true) -> viewModel.importPdfAsync(uri, name) { result ->
                            result.onSuccess { destination = AppDestination.EDITOR }
                                .onFailure { if (it !is kotlinx.coroutines.CancellationException) importError = ImportFailure.opening(it, settings.language) }
                        }
                        // .clip files arrive as image/vnd.clip or application/octet-stream; the magic decides.
                        type == "image/vnd.clip" || name.endsWith(".clip", true) || isClipFile(context, uri) ->
                            viewModel.importArtworkAsync(uri, name) { result ->
                                result.onSuccess { destination = AppDestination.EDITOR }.onFailure { importError = ImportFailure.opening(it, settings.language) }
                            }
                        // A pixel canvas from 豆豆速写 or 像素, or layered artwork: opened as a file, not as brushes.
                        // Checked before plain images, since Photoshop files are shared as image/vnd.adobe.photoshop.
                        isPixelProjectZip(context, uri) || type in LAYERED_ARTWORK_TYPES || name.substringAfterLast('.').lowercase() in setOf("ora", "psd", "psb", "aseprite", "ase") ->
                            viewModel.importArtworkAsync(uri, layeredArtworkName(name, type),
                                onWarning = { importError = settings.language.text(it.english, it.chinese) }) { result ->
                                result.onSuccess { destination = AppDestination.EDITOR }.onFailure { importError = ImportFailure.opening(it, settings.language) }
                            }
                        type.startsWith("image/") -> { viewModel.importImage(uri, name); destination = AppDestination.EDITOR }
                        else -> repository.importAll(uri).getOrThrow().let { brushes ->
                            importedBrushes = BrushGroupOperations.mergeImports(importedBrushes, brushes)
                            brushStore.save(importedBrushes)
                            brushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, importedBrushes)
                            brushGroupStore.save(brushGroups)
                            panelState.show(EditorPanel.BRUSHES, true)
                        }
                    }
                }.onFailure { importError = ImportFailure.opening(it, settings.language) }
            }
        }
    }

    CompositionLocalProvider(LocalUiLanguage provides settings.language, LocalColorStudioState provides colorStudioState,
        LocalCanvasPreferences provides remember(settings.canvasPreferences) { app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences) }, LocalGradientPresets provides settings.gradientPresets.presets) {
    // Shown over the Library as well as the editor: most imports start from the Library.
    UpdatePrompt(settings.language)
    importError?.let { message ->
        StudioDialog(onDismissRequest = { importError = null }, confirmButton = { TextButton(onClick = { importError = null }) { Text(tr("OK", "确定")) } },
            title = { Text(tr("Import issue", "导入问题")) }, text = { Text(message) })
    }
    damagedBackupUri?.let { uri ->
        DamagedBackupRecoveryDialog(damagedBackupIssues, settings.language,
            onDismiss = { damagedBackupUri = null },
            onRecover = {
                damagedBackupUri = null
                restoreBackup(uri, recoverIntactItems = true)
            })
    }
    pdfImportProgress?.let { progress -> StudioDialog(
        onDismissRequest = {},
        title = { Text(when { progress.addingPages -> tr("Adding pages", "正在追加页面"); progress.image -> tr("Creating canvas from image", "正在从图片创建画布"); progress.file -> tr("Opening file", "正在打开文件"); else -> tr("Importing PDF", "正在导入 PDF") }) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (progress.addingPages && progress.fileCount > 1 && !progress.committing) Text(tr("File ${progress.fileIndex} of ${progress.fileCount}", "第 ${progress.fileIndex} / ${progress.fileCount} 个文件"))
            if (!progress.file) Text(if (progress.committing) tr("Saving notebook…", "正在保存笔记本…") else if (progress.total > 0) tr("Page ${progress.completed} of ${progress.total}", "第 ${progress.completed} / ${progress.total} 页") else tr("Copying file…", "正在复制文件…"))
            if (progress.total > 0) LinearProgressIndicator(progress = { progress.completed.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } },
        confirmButton = { TextButton(enabled = !progress.committing, onClick = viewModel::cancelPdfImport) { Text(tr("Cancel", "取消")) } },
    ) }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
    if (libraryState.migratingLegacyFills) {
        Surface(Modifier.fillMaxSize(), color = Paper) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(tr("Converting old fills to editable paint…", "正在将旧填充转换为可编辑的绘画内容…"))
            }
        }
    } else when (destination) {
        AppDestination.LIBRARY -> librarySavedState.SaveableStateProvider("library") {
            val shelf by viewModel.materialShelf.collectAsState()
            val workNames = app.inkloom.document.AnimationNames(tr("Animation", "动画"), tr("Cel", "赛璐"))
            fun startWork(documentId: String, picture: Boolean) {
                val template = NewWorkStart.templateId?.let { viewModel.materialLibrary.find(it)?.page }
                viewModel.startWork(documentId, NewWorkStart.options(template, picture), workNames)
            }
            LibraryScreen(
            canvasPresets = app.inkloom.settings.CanvasPresetCodec.decode(settings.canvasPresets),
            onCanvasPresets = { updateSettings(settings.copy(canvasPresets = app.inkloom.settings.CanvasPresetCodec.encode(it))) },
            templateMaterials = shelf.materials.filter { it.kind == app.inkloom.document.MaterialKind.TEMPLATE && it.page != null },
            documents = libraryState.documents,
            folders = libraryState.folders,
            pageTemplates = pageTemplates,
            layout = settings.libraryLayout,
            onLayout = { updateSettings(settings.copy(libraryLayout = it)) },
            onOpen = { viewModel.selectWhenReady(it.id) { destination = AppDestination.EDITOR } },
            onCreateCustomTemplate = viewModel::createCustomPageTemplate,
            onNewNote = { title, style, templateId, paperColor, coverId, comic ->
                runCatching {
                    val created = if (coverId == null) viewModel.createNote(title, style, templateId, paperColor)
                    else viewModel.createNoteUsingCover(title, coverId, templateId, paperColor)
                    startWork(created.id, picture = false)
                    comic?.let { viewModel.startComic(created.id, it.setup, it.dpi) }
                    if (templateId == app.inkloom.document.PageTemplateCatalog.WEBTOON_ID && WebtoonStart.pageSettings)
                        viewModel.divideWebtoon(created.id, WebtoonStart.pages, WebtoonStart.pageHeight)
                    destination = AppDestination.EDITOR
                }.onFailure {
                    android.util.Log.e("Inkloom", "Could not create notebook", it)
                }.isSuccess
            },
            onNewPicture = { title, kind, width, height, paperColor, comic, dpi ->
                runCatching {
                    val created = viewModel.createPicture(title, kind, width, height, paperColor, dpi)
                    startWork(created.id, picture = true)
                    comic?.let { viewModel.startComic(created.id, it.setup, it.dpi) }
                    destination = AppDestination.EDITOR
                }.onFailure {
                    android.util.Log.e("Inkloom", "Could not create picture", it)
                }.isSuccess
            },
            onChangeKind = { id, kind, split -> viewModel.changeKind(id, kind, split) },
            onPrepareImagePaper = { uri, name -> viewModel.assets.prepareImagePaper(uri, name) },
            onSaveImagePaper = viewModel::saveImagePaperTemplate,
            onImportCover = viewModel::importNotebookCover,
            onDeleteCover = viewModel::deleteNotebookCover,
            onChangeCover = viewModel::changeNotebookCover,
            onImport = { documentPicker.launch(arrayOf("application/pdf", "image/*", "application/zip", "application/x-aseprite", "application/octet-stream")) },
            onNewFromClipboard = ::newFromClipboard,
            onNewPictureFromImage = { image, title, width, height, paperColor, comic, dpi, onResult ->
                newPictureFromImage(image, title, width, height, paperColor, dpi, start = { id ->
                    startWork(id, picture = true)
                    comic?.let { viewModel.startComic(id, it.setup, it.dpi) }
                }, onResult = onResult)
            },
            onFavorite = viewModel::toggleFavorite,
            onArchive = viewModel::toggleArchive,
            onTags = viewModel::setDocumentTags,
            onTrash = viewModel::trash,
            onRestore = viewModel::restore,
            onDelete = { documentId -> deletionFailed = !viewModel.deletePermanently(documentId) },
            onRename = viewModel::rename,
            onDuplicate = viewModel::duplicateDocument,
            onNotebookOutput = ::produceNotebookOutput,
            onCreateFolder = viewModel::createFolder,
            onRenameFolder = viewModel::renameFolder,
            onMoveToFolder = viewModel::moveToFolder,
            onMoveNotesToFolder = viewModel::moveNotesToFolder,
            onRestoreFolder = viewModel::restoreFolder,
            onPurgeTrash = viewModel::purgeTrash,
            unreadableCount = libraryState.unreadableCount,
            onUnreadable = { unreadableOpen = true },
            onDeleteFolder = viewModel::deleteFolder,
            onMoveFolders = viewModel::moveFolders,
            onDeleteFolders = viewModel::deleteFolders,
            onSettings = { settingsSection = SettingsSection.GENERAL; settingsOpen = true },
        ) }
        // The timeline's exports open this shell's file pickers; a local keeps EditorScreen's parameter list unchanged.
        AppDestination.EDITOR -> CompositionLocalProvider(LocalAnimationExport provides { folderId, options, name, format ->
            pendingAnimationExport = folderId to options
            when (format) {
                app.inkloom.document.AnimationExportFormat.GIF -> gifExportPicker
                app.inkloom.document.AnimationExportFormat.MP4 -> videoExportPicker
                app.inkloom.document.AnimationExportFormat.APNG -> apngExportPicker
                app.inkloom.document.AnimationExportFormat.SHEET -> sheetExportPicker
                app.inkloom.document.AnimationExportFormat.PNG_SEQUENCE -> sequenceExportPicker
                app.inkloom.document.AnimationExportFormat.WEBP -> webpExportPicker
            }.launch("$name.${format.extension}")
        }, LocalEditorBridge provides editorBridge, LocalMaterialHost provides materialHost) {
            // One set of export and lock callbacks: the editor's menus and layer rows get them as parameters, its commands through the bridge.
            val shellCommands = EditorShellCommands(
                exportPdf = { viewModel.currentDocument()?.let { produceNotebookOutput(it, NotebookOutput.EXPORT_PDF) } },
                exportBundle = { viewModel.currentDocument()?.let { produceNotebookOutput(it, NotebookOutput.EXPORT_PACKAGE) } },
                exportPages = { viewModel.currentDocument()?.let { produceNotebookOutput(it, NotebookOutput.EXPORT_PAGES) } },
                newFromClipboard = ::newFromClipboard, openImage = ::openImage,
                toggleLayerLock = viewModel::toggleLayerLock, toggleLayerAlphaLock = viewModel::toggleLayerAlphaLock)
            editorBridge.shell = shellCommands
            EditorScreen(
            panelState = panelState,
            colorScratchStore = viewModel::colorScratchStore,
            document = libraryState.documents.firstOrNull { it.id == libraryState.selectedDocumentId } ?: viewModel.currentDocument(),
            documents = libraryState.documents,
            selectedPageId = libraryState.selectedPageId,
            brushes = importedBrushes,
            brushGroups = brushGroups,
            onBack = { destination = AppDestination.LIBRARY },
            onImportBrushes = { group ->
                pendingBrushImportGroup = group?.let(BrushGroupOperations::normalize)?.takeIf(String::isNotBlank)
                brushPicker.launch(arrayOf("*/*"))
            },
            onImportBrushFolder = { brushFolderPicker.launch(null) },
            onBrushTree = ::saveBrushTree,
            onExportBrushPack = { pack ->
                pendingBrushPack = pack
                val safeName = pack.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "Brushes" }
                brushPackExportPicker.launch("$safeName.${app.inkloom.importer.BrushPackCodec.EXTENSION}")
            },
            brushImportFailureCount = brushImportFailures.size,
            onOpenBrushImportFailures = { brushImportFailures = brushImportFailureStore.load(); brushImportFailuresOpen = true },
            onBrushGridLayout = { updateSettings(settings.copy(brushGridLayout = it)) },
            onBrushCategoryWidth = { updateSettings(settings.copy(brushCategoryWidthDp = it)) },
            onExportBrush = { brush ->
                pendingBrushExport = brush
                val safeName = brush.name.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_').ifBlank { "Inkloom-Brush" }
                brushExportPicker.launch("$safeName.inkbrush")
            },
            onUpdateBrush = { updated ->
                importedBrushes = importedBrushes.map { if (it.id == updated.id) updated else it }
                brushStore.save(importedBrushes)
                brushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, importedBrushes)
                brushGroupStore.save(brushGroups)
            },
            onReplaceBrushes = { updated ->
                importedBrushes = updated
                brushStore.save(updated)
                brushGroups = BrushGroupOperations.reconcileRegisteredGroups(brushGroups, updated)
                brushGroupStore.save(brushGroups)
            },
            onReplaceBrushGroups = { updated -> brushGroups = updated; brushGroupStore.save(updated) },
            onDeleteBrushes = ::deleteBrushes,
            onReorderBrush = { brushId, delta -> importedBrushes = BrushGroupOperations.move(importedBrushes, brushId, delta); brushStore.save(importedBrushes) },
            onSelectPage = viewModel::selectPage,
            pageTemplates = pageTemplates,
            onAppendCurrentPage = { pageId -> libraryState.selectedDocumentId?.let { viewModel.appendPageUsingTemplate(it, pageId) } },
            onInsertPageNextTo = viewModel::insertPagesNextTo,
            onAddPage = { templateId, paperColor -> libraryState.selectedDocumentId?.let { viewModel.addPage(it, templateId, paperColor) } },
            onAppendPageFiles = ::launchAppendPageFiles,
            onDuplicatePage = { documentId, pageId -> viewModel.duplicatePage(documentId, pageId) },
            onDeletePage = { documentId, pageId -> viewModel.deletePage(documentId, pageId) },
            onMovePage = viewModel::movePage,
            onReorderPages = viewModel::reorderPages,
            onTransferPage = viewModel::transferPage,
            onTransferPages = viewModel::transferPages,
            onApplyPageTemplate = viewModel::applyPageTemplate,
            onApplyPageTemplates = viewModel::applyPageTemplateToPages,
            onImportPageTemplates = { pageTemplatePicker.launch(arrayOf("application/pdf", "image/*")) },
            onTogglePageTemplateFavorite = viewModel::togglePageTemplateFavorite,
            onSetNotebookDefaultTemplate = viewModel::setNotebookDefaultTemplate,
            onSavePageAsTemplate = { documentId, pageId, name -> viewModel.savePageAsTemplate(documentId, pageId, name) },
            onDeletePageTemplate = viewModel::deletePageTemplate,
            onCreateCustomTemplate = viewModel::createCustomPageTemplate,
            onToggleBookmark = viewModel::toggleBookmark,
            onChangePageOutlineLevel = viewModel::changePageOutlineLevel,
            onTogglePageOutlineCollapsed = viewModel::togglePageOutlineCollapsed,
            onRenamePage = viewModel::renamePage,
            onSetPageMetadata = viewModel::setPageMetadata,
            onClearPageInk = viewModel::clearPageInk,
            onSetPageCrop = viewModel::setPageCrop,
            onApplyPageGeometry = viewModel::applyPageGeometry,
            onApplyCanvasOrientation = viewModel::applyCanvasOrientation,
            onRotatePage = viewModel::rotatePageClockwise,
            onSpreadEdit = { documentId, request ->
                val done: (Throwable?) -> Unit = { error -> error?.let { Toast.makeText(context, spreadErrorMessage(it, settings.language), Toast.LENGTH_LONG).show() } }
                when (request) {
                    is SpreadRequest.Combine -> viewModel.combineSpread(documentId, request.firstId, request.secondId, done)
                    is SpreadRequest.Split -> viewModel.splitSpread(documentId, request.pageId, done)
                }
            },
            onApplySelectionLayerTransfer = viewModel::applySelectionLayerTransfer,
            onSetSavedSelections = viewModel::setSavedSelections,
            onApplyLayerInsertion = viewModel::applyLayerInsertion,
            onRenameLayer = viewModel::renameLayer,
            onToggleLayerVisibility = viewModel::toggleLayerVisibility,
            onToggleLayerLock = shellCommands.toggleLayerLock,
            onApplyLayerAppearanceEdit = viewModel::applyLayerAppearanceEdit,
            onSetLayerRasterTileSurface = viewModel::setLayerRasterTileSurface,
            onSetLayerRulers = viewModel::setLayerRulers,
            onToggleLayerAlphaLock = shellCommands.toggleLayerAlphaLock,
            onToggleLayerDrawingAssist = viewModel::toggleLayerDrawingAssist,
            onUpdateLayerDrawingGuide = viewModel::updateLayerDrawingGuide,
            onToggleLayerFolderCollapsed = viewModel::toggleLayerFolderCollapsed,
            onApplyRasterLayerMerge = viewModel::applyRasterLayerMerge,
            onApplyRasterLayerFilter = viewModel::applyRasterLayerFilter,
            onApplyLayerTreeEdit = viewModel::applyLayerTreeEdit,
            onElement = viewModel::addElement,
            onRemoveElement = viewModel::removeElement,
            onDuplicateElement = viewModel::duplicateElement,
            onInsertImage = { pageImagePicker.launch(arrayOf("image/*")) },
            onPlaceFileObject = { fileObjectPicker.launch(FILE_OBJECT_TYPES) },
            onOpenMaterials = { layerId -> materialsLayerId = layerId },
            onUpdateFileObjects = ::updateFileObjects,
            onScanImage = ::launchPageScanner,
            onExport = shellCommands.exportPdf,
            onSharePdf = { viewModel.currentDocument()?.let(::shareNotebookPdf) },
            onSharePage = ::shareCurrentPage,
            onExportPage = { options -> pendingRasterExport = options; imageExportPicker.launch(RasterExportDestination("${viewModel.currentDocument()?.title ?: "Inkloom"}-page.${options.format.extension}", options.format.mime)) },
            onExportBundle = shellCommands.exportBundle,
            onExportPages = shellCommands.exportPages,
            onBookPreview = { viewModel.currentDocument()?.let { document -> bookPreview = document to document.pages.indexOfFirst { it.id == libraryState.selectedPageId }.takeIf { it >= 0 } } },
            assets = viewModel.assets,
            selectionRuntime = viewModel.selectionRuntime,
            settings = settings,
            pdfIndexing = libraryState.selectedDocumentId in libraryState.pdfIndexingDocumentIds,
            onIndexPdfText = viewModel::indexPdfText,
            imageOcrRecognizing = libraryState.selectedPageId in libraryState.imageOcrPageIds,
            onRecognizeImages = viewModel::recognizePageImages,
            documentRecognizing = libraryState.selectedDocumentId in libraryState.textRecognitionDocumentIds,
            onRecognizeDocument = viewModel::recognizeDocumentText,
            onConvertHandwriting = viewModel::convertRecognizedHandwritingToText,
            onOpenInternalLink = { documentId, pageId -> viewModel.select(documentId); viewModel.selectPage(pageId) },
            onOpenNotebook = { viewModel.selectWhenReady(it) },
            canvasTabs = canvasTabs,
            onSettings = { settingsSection = SettingsSection.GENERAL; settingsOpen = true },
            onSettingsSection = { settingsSection = it; settingsOpen = true },
            onSettingsChange = ::updateSettings,
            onSetComicSetup = viewModel::setComicSetup,
        ) }
    }
    }
    if (destination == AppDestination.LIBRARY && libraryState.unreadableCount > 0 && (libraryState.unreadableNotice || unreadableOpen)) {
        val notebooks by produceState(emptyList<app.inkloom.document.UnreadableNotebook>(), libraryState.unreadableCount) { value = viewModel.unreadableNotebooks() }
        UnreadableNotebooksDialog(notebooks, offerMute = !unreadableOpen,
            onExport = { pendingUnreadableExportId = it.id; unreadableExportPicker.launch(app.inkloom.document.ShareFileName.of(it.title.orEmpty(), "inkloom.zip")) },
            onDelete = { deletionFailed = !viewModel.deletePermanently(it.id) },
            onDismiss = { mute -> unreadableOpen = false; viewModel.dismissUnreadableNotice(mute) })
    }
    libraryState.legacyFillMigrationError?.let { reason ->
        StudioDialog(onDismissRequest = viewModel::dismissLegacyFillMigrationError,
            title = { Text(tr("Some old fills could not be converted", "部分旧填充暂时无法转换")) },
            text = { Text(tr("Your original notebook has been preserved.\n\n", "原笔记内容已保留。\n\n") + reason) },
            confirmButton = { TextButton(onClick = viewModel::dismissLegacyFillMigrationError) { Text(tr("OK", "确定")) } })
    }
    if (deletionFailed) StudioDialog(
        onDismissRequest = { deletionFailed = false },
        title = { Text(tr("Couldn’t delete notebook", "无法删除笔记")) },
        text = { Text(tr("The notebook is still in Trash. Your pages and saved colors have been kept. Please try again.", "笔记仍在废纸篓中，页面和已保存的颜色均已保留。请重试。")) },
        confirmButton = { TextButton(onClick = { deletionFailed = false }) { Text(tr("OK", "确定")) } },
    )
    bookPreview?.let { (document, page) -> BookPreviewDialog(document, page, viewModel.assets, settings.language) { bookPreview = null } }
    DocumentToolsHost(documentTools, viewModel, libraryState.documents, settings) { exportFinished(it) }
    printExportDialog?.let { (document, output) ->
        val hasCovers = document.pages.any { it.cover != null }
        if (output == NotebookOutput.EXPORT_PDF) PdfExportDialog(settings.language, { printExportDialog = null }, comic = document.comic != null, hasCovers = hasCovers) { options ->
            printExportDialog = null; pendingPdfExport = options; pendingExportDocumentId = document.id
            exportPicker.launch(app.inkloom.document.ShareFileName.of(document.title, "pdf"))
        } else PageBatchExportDialog(settings.language, { printExportDialog = null }, hasSpreads = document.pages.any { it.spread }, comic = document.comic != null, hasCovers = hasCovers) { options ->
            printExportDialog = null; pendingPagesExport = options; pendingExportDocumentId = document.id
            pagesExportPicker.launch(app.inkloom.document.ShareFileName.of(document.title, "pages.zip"))
        }
    }
    materialsLayerId?.let { layerId ->
        MaterialsWindow(viewModel, materialHost, layerId, libraryState.selectedDocumentId, libraryState.selectedPageId, settings.language) { materialsLayerId = null }
    }
    if (settingsOpen) SettingsDialog(
        settings = settings,
        brushes = importedBrushes,
        brushGroups = brushGroups,
        onChange = ::updateSettings,
        onExportBackup = { libraryBackupExportPicker.launch("Inkloom-library-backup.inkloom-backup.zip") },
        onRestoreBackup = { libraryBackupImportPicker.launch(arrayOf("application/zip", "application/octet-stream")) },
        onExportShortcuts = { shortcutProfileExportPicker.launch("Inkloom-toolbox.${ShortcutProfileCodec.FILE_EXTENSION}") },
        onImportShortcuts = { shortcutProfileImportPicker.launch(arrayOf(ShortcutProfileCodec.MIME_TYPE, "text/plain", "application/octet-stream")) },
        onDismiss = { settingsOpen = false },
        onOpenAutoBackups = { documentTools.backupsOpen = true },
        initialSection = settingsSection,
    )
    }
}

@Composable
private fun EditorScreen(
    panelState: EditorPanelState,
    /** Where each file keeps its colour scratch pad. */
    colorScratchStore: (String) -> MixingBoardStore,
    document: InkDocument?,
    documents: List<InkDocument>,
    selectedPageId: String?,
    brushes: List<ImportedBrush>,
    brushGroups: List<String>,
    onBack: () -> Unit,
    onImportBrushes: (String?) -> Unit,
    onImportBrushFolder: () -> Unit,
    /** Saves the brush tree; it reads the settings as they are at the call, so it can follow another change. */
    onBrushTree: (app.inkloom.settings.BrushTree) -> Unit,
    /** Writes a category of the brush tree, with its sub-categories, to a brush pack file the user picks. */
    onExportBrushPack: (app.inkloom.settings.BrushPackNode) -> Unit,
    brushImportFailureCount: Int,
    onOpenBrushImportFailures: () -> Unit,
    onBrushGridLayout: (Boolean) -> Unit,
    onBrushCategoryWidth: (Float) -> Unit,
    onExportBrush: (ImportedBrush) -> Unit,
    onUpdateBrush: (ImportedBrush) -> Unit,
    onReplaceBrushes: (List<ImportedBrush>) -> Unit,
    onReplaceBrushGroups: (List<String>) -> Unit,
    onDeleteBrushes: (Set<String>) -> Unit,
    onReorderBrush: (String, Int) -> Unit,
    onSelectPage: (String) -> Unit,
    pageTemplates: PageTemplateLibrary,
    onAppendCurrentPage: (String) -> Unit,
    onInsertPageNextTo: (String, String, Boolean, Int) -> Unit,
    onAddPage: (String, Long?) -> Unit,
    onAppendPageFiles: (String) -> Unit,
    onDuplicatePage: (String, String) -> Unit,
    onDeletePage: (String, String) -> Unit,
    onMovePage: (String, String, Int) -> Unit,
    onReorderPages: (String, List<String>) -> Unit,
    onTransferPage: (String, String, String, Boolean) -> Unit,
    onTransferPages: (String, Set<String>, String, Boolean) -> Boolean,
    onApplyPageTemplate: (String, String, String, Long?) -> Unit,
    onApplyPageTemplates: (String, Set<String>, String, Long?) -> Unit,
    onImportPageTemplates: () -> Unit,
    onTogglePageTemplateFavorite: (String) -> Unit,
    onSetNotebookDefaultTemplate: (String, String?, Long?) -> Unit,
    onSavePageAsTemplate: (String, String, String) -> PageTemplate?,
    onDeletePageTemplate: (String) -> Unit,
    onCreateCustomTemplate: (String, Int, Int, PageBackground.Paper) -> PageTemplate?,
    onToggleBookmark: (String, String) -> Unit,
    onChangePageOutlineLevel: (String, String, Int) -> Unit,
    onTogglePageOutlineCollapsed: (String, String) -> Unit,
    onRenamePage: (String, String, String) -> Unit,
    onSetPageMetadata: (String, String, String?, List<String>) -> Unit,
    onClearPageInk: (String, String) -> Unit,
    onSetPageCrop: (String, String, PageCrop) -> Unit,
    onApplyPageGeometry: (String, String, PageGeometryEdit, Boolean) -> Boolean,
    onApplyCanvasOrientation: (String, String, PageGeometryEdit, Int, Boolean) -> Boolean,
    onRotatePage: (String, String) -> Unit,
    onSpreadEdit: (String, SpreadRequest) -> Unit,
    onApplySelectionLayerTransfer: (String, String, String, RasterTileSurfaceRef?, String, InkLayer?) -> Unit,
    onSetSavedSelections: (String, String, List<app.inkloom.document.SavedSelection>) -> Unit,
    onApplyLayerInsertion: (String, String, app.inkloom.document.LayerInsertionEdit, Boolean) -> Boolean,
    onRenameLayer: (String, String, String, String) -> Unit,
    onToggleLayerVisibility: (String, String, String) -> Unit,
    onToggleLayerLock: (String, String, String) -> Unit,
    onApplyLayerAppearanceEdit: (String, String, LayerAppearanceEdit, Boolean) -> Boolean,
    onSetLayerRasterTileSurface: (String, String, String, RasterTileSurfaceRef?, Int, app.inkloom.document.LayerElementEdit?, app.inkloom.document.VectorLayerContent?) -> Unit,
    onSetLayerRulers: (String, String, String, app.inkloom.document.LayerRulers?) -> Unit,
    onToggleLayerAlphaLock: (String, String, String) -> Unit,
    onToggleLayerDrawingAssist: (String, String, String, LayerDrawingGuide) -> Unit,
    onUpdateLayerDrawingGuide: (String, String, String, LayerDrawingGuide) -> Unit,
    onToggleLayerFolderCollapsed: (String, String, String) -> Unit,
    onApplyRasterLayerMerge: (String, String, RasterLayerMergeEdit, Boolean, InkPage?) -> Boolean,
    onApplyRasterLayerFilter: (String, String, RasterLayerFilterEdit, Boolean, InkPage?) -> Boolean,
    onApplyLayerTreeEdit: (String, String, LayerTreeEdit, Boolean, InkPage?) -> Boolean,
    onElement: (String, String, PageElement) -> Unit,
    onRemoveElement: (String, String, String) -> Unit,
    onDuplicateElement: (String, String, String) -> Unit,
    onInsertImage: () -> Unit,
    onPlaceFileObject: () -> Unit,
    onOpenMaterials: (String) -> Unit,
    onUpdateFileObjects: () -> Unit,
    onScanImage: () -> Unit,
    onExport: () -> Unit,
    onSharePdf: () -> Unit,
    onSharePage: (PageRasterExportOptions) -> Unit,
    onExportPage: (PageRasterExportOptions) -> Unit,
    onExportBundle: () -> Unit,
    onExportPages: () -> Unit,
    onBookPreview: () -> Unit,
    assets: DocumentAssetService,
    selectionRuntime: DocumentSelectionRuntime,
    settings: AppSettings,
    pdfIndexing: Boolean,
    onIndexPdfText: (String) -> Unit,
    imageOcrRecognizing: Boolean,
    onRecognizeImages: (String, String, String, (Result<Int>) -> Unit) -> Unit,
    documentRecognizing: Boolean,
    onRecognizeDocument: (String, String, (Result<Int>) -> Unit) -> Unit,
    onConvertHandwriting: (String, String, String) -> Unit,
    onOpenInternalLink: (String, String) -> Unit,
    onOpenNotebook: (String) -> Unit,
    canvasTabs: MutableState<OpenCanvasTabs>,
    onSettings: () -> Unit,
    onSettingsSection: (SettingsSection) -> Unit,
    onSettingsChange: (AppSettings) -> Unit,
    onSetComicSetup: (String, app.inkloom.document.ComicSetup?) -> Unit,
) {
    // Canvas and pixel files are single pictures: no pages panel, page navigation, page turning or
    // continuous pages, and no notebook-only actions.
    val pictureFile = document?.kind?.isPicture == true
    // A webtoon is always one running strip.
    val continuousPages = (settings.continuousPages || document?.webtoon == true) && !pictureFile
    if (document == null) {
        // The notebook is gone (deleted, or not restored after the process was stopped): back to the Library.
        LaunchedEffect(Unit) { onBack() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val context = LocalContext.current
    LaunchedEffect(document.id) { app.inkloom.document.NotebookResumeStore(context).opened(document) }
    val editorHostView = LocalView.current
    val gradientImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (output.size() <= GradientPresetLibraryCodec.MAX_BYTES) {
                    val count = input.read(buffer, 0, minOf(buffer.size, GradientPresetLibraryCodec.MAX_BYTES + 1 - output.size()))
                    if (count < 0) break
                    require(count > 0) { "Gradient source stopped before the file ended" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: error("Unable to open gradient presets")
            val imported = GradientPresetLibraryCodec.decode(bytes).getOrThrow()
            onSettingsChange(settings.copy(gradientPresets = settings.gradientPresets.append(imported)))
            Toast.makeText(context, settings.language.text("Gradients imported", "渐变预设已导入"), Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(context, it.message ?: "Gradient import failed", Toast.LENGTH_LONG).show() }
    }
    val gradientExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(GradientPresetLibraryCodec.MIME_TYPE)) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                output.write(GradientPresetLibraryCodec.encode(settings.gradientPresets))
            } ?: error("Unable to save gradient presets")
            Toast.makeText(context, settings.language.text("Gradients exported", "渐变预设已导出"), Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(context, it.message ?: "Gradient export failed", Toast.LENGTH_LONG).show() }
    }
    val brushMasterSettingsStore = remember { BrushMasterSettingsStore(context) }
    val brushUsageStore = remember { BrushUsageStore(context) }
    val brushInPlaceEditor = remember { BrushInPlaceEditor.of(context) }
    var toolRailOrganizerOpen by remember { mutableStateOf(false) }
    var brushUsage by remember { mutableStateOf(brushUsageStore.load()) }
    fun changeBrushUsage(next: BrushUsageState) {
        brushUsage = next
        brushUsageStore.save(next)
    }
    val storedPage = document.pages.firstOrNull { it.id == selectedPageId } ?: document.pages.first()
    var canvasView by remember { mutableStateOf<InkCanvasView?>(null) }
    // The document [canvasView] was built for: a switch shows the new document before its canvas exists.
    var canvasViewDocument by remember { mutableStateOf<String?>(null) }
    // Register material > Selection reads the open editor's selection.
    DisposableEffect(Unit) { MaterialSelectionSource.picture = { canvasView?.selectedPicture() }; onDispose { MaterialSelectionSource.picture = null } }
    val modifierKeyHost = rememberModifierKeyHost(canvasView, settings.modifierKey || edgeKeyboardOn(settings), settings.modifierKeyAssignment)
    var historyList by remember { mutableStateOf(app.inkloom.engine.v5.history.HistoryList.EMPTY) }
    // The quick palette: its centre in window px while open, and the slice under the held finger.
    var quickPaletteCenter by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var quickPaletteSlice by remember { mutableStateOf<Int?>(null) }
    // The tileset panel and its tile stamp (pixel files with a tile grid).
    var tilesetOpen by remember { mutableStateOf(false) }
    var tilesetRefresh by remember { mutableIntStateOf(0) }
    var tileSelected by remember { mutableIntStateOf(0) }
    var tileFlipX by remember { mutableStateOf(false) }
    var tileFlipY by remember { mutableStateOf(false) }
    var tileStamping by remember { mutableStateOf(false) }
    val appearanceScope = rememberCoroutineScope()
    val currentAppearancePage by rememberUpdatedState(storedPage)
    val currentAppearanceCanvas by rememberUpdatedState(canvasView)
    // Every whole-page edit goes in and back through the canvas, which keeps its live layers and its undo steps together.
    val publishPageGeometry = onApplyPageGeometry; val publishCanvasOrientation = onApplyCanvasOrientation
    @Suppress("NAME_SHADOWING")
    val onApplyPageGeometry: (String, String, PageGeometryEdit, Boolean) -> Boolean = { documentId, pageId, edit, undo ->
        currentAppearanceCanvas?.applyPageEdit(edit, undo) { publishPageGeometry(documentId, pageId, it, undo) }
            ?: publishPageGeometry(documentId, pageId, edit, undo)
    }
    @Suppress("NAME_SHADOWING")
    val onApplyCanvasOrientation: (String, String, PageGeometryEdit, Int, Boolean) -> Boolean = { documentId, pageId, edit, turns, undo ->
        currentAppearanceCanvas?.applyPageEdit(edit, undo) { publishCanvasOrientation(documentId, pageId, it, turns, undo) }
            ?: publishCanvasOrientation(documentId, pageId, edit, turns, undo)
    }
    val currentAppearanceApply by rememberUpdatedState(onApplyLayerAppearanceEdit)
    val appearanceFailure = tr("Could not change layer properties; finish the current operation or unlock the layer and try again", "无法修改图层属性，请完成当前操作或解锁图层后重试")
    val throughFailure by rememberUpdatedState(tr("Through folders cannot use clipping or be a clipping base. Remove clipping first.", "穿透组不能使用剪贴或作为剪贴底层，请先取消剪贴。"))
    val appearanceEditor = remember(document.id, storedPage.id) {
        LayerAppearanceEditor(document.id, storedPage.id, { currentAppearancePage }, { currentAppearanceCanvas },
            { edit, undo -> currentAppearanceApply(document.id, storedPage.id, edit, undo) }, appearanceScope,
            { Toast.makeText(context, appearanceFailure, Toast.LENGTH_SHORT).show() },
            { Toast.makeText(context, throughFailure, Toast.LENGTH_LONG).show() })
    }
    DisposableEffect(appearanceEditor) { onDispose { appearanceEditor.close() } }
    val selectedPage = appearanceEditor.preview?.apply(storedPage) ?: storedPage
    var secondaryLayers by remember(document.id, storedPage.id) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(storedPage.layers.map(InkLayer::id)) { secondaryLayers = secondaryLayers.intersect(storedPage.layers.mapTo(hashSetOf(), InkLayer::id)) }
    SideEffect { appearanceEditor.selection = secondaryLayers; ReferenceLayerGroups.selected = secondaryLayers }
    // A factory brush edited in place is hidden; its record stands in for it.
    val availableBrushes = remember(brushes) { (BrushInPlaceEdit.catalog(systemBrushCatalog(), brushes) + brushes).distinctBy(ImportedBrush::id) }
    val persistedBrush = availableBrushes.firstOrNull {
        (it.id == settings.persistentBrushPresetId || it.id == BrushInPlaceEdit.recordId(settings.persistentBrushPresetId)) && !it.hidden
    }
    val persistedTool = when {
        settings.persistentDrawingTool == EditorTool.ERASER && brushUsage.eraserUsesPaintTip &&
            persistedBrush?.id == brushUsage.lastEraserBrushId -> EditorTool.ERASER
        settings.persistentDrawingTool == EditorTool.SMUDGE && brushUsage.smudgeUsesPaintTip &&
            persistedBrush?.id == brushUsage.lastSmudgeBrushId -> EditorTool.SMUDGE
        else -> persistedBrush?.let(BrushRoleClassifier::editorTool) ?: settings.persistentDrawingTool
    }
    var tool by remember(document.id) { mutableStateOf(persistedTool) }
    var selectedBrushId by remember(document.id) { mutableStateOf(persistedBrush?.id) }
    var activeBrush by remember(document.id) { mutableStateOf(persistedBrush) }
    // Pixel files keep their own sizes (and opacities) for every tool and brush, from 1 px.
    val pixelSizes = document.kind == app.inkloom.document.DocumentKind.PIXEL
    val pixelKeySuffix = if (pixelSizes) "@pixel" else ""
    var brushSize by remember(document.id) {
        mutableFloatStateOf(
            brushMasterSettingsStore.loadSize(
                persistedTool,
                (persistedBrush?.id ?: "system:${persistedTool.name.lowercase()}") + pixelKeySuffix,
                if (pixelSizes) 1f else persistedBrush?.defaultSize ?: when (persistedTool) {
                    EditorTool.ERASER -> settings.eraserSize
                    EditorTool.HIGHLIGHTER -> settings.highlighterSize
                    else -> settings.penSize
                },
            ),
        )
    }
    var brushOpacity by remember(document.id) {
        mutableFloatStateOf(brushMasterSettingsStore.loadOpacity(
            persistedTool, (persistedBrush?.id ?: "system:${persistedTool.name.lowercase()}") + pixelKeySuffix,
            persistedBrush?.defaultOpacity ?: when (persistedTool) {
                EditorTool.ERASER -> settings.eraserPreset.opacity
                EditorTool.HIGHLIGHTER -> settings.highlighterOpacity
                else -> settings.penOpacity
            },
        ))
    }
    var selectionFeather by remember { mutableFloatStateOf(0f) }
    var selectionColorFill by remember(selectedPage.id) { mutableStateOf(false) }
    var quickMaskActive by remember(selectedPage.id) { mutableStateOf(false) }
    // The selection tool's shape and mode before Quick mask set the selection pen; leaving it puts them back.
    var quickMaskReturn by remember { mutableStateOf<Pair<SelectionShape, SelectionMode>?>(null) }
    val latestSettings by rememberUpdatedState(settings)
    fun leaveQuickMask(restoreCanvas: Boolean) {
        quickMaskActive = false
        canvasView?.quickMaskActive = false
        val (shape, mode) = quickMaskReturn ?: return
        quickMaskReturn = null
        if (restoreCanvas) { canvasView?.beginSelectionInput(shape); canvasView?.selectionMode = mode }
        onSettingsChange(latestSettings.copy(selectionShape = shape, selectionMode = mode))
    }
    LaunchedEffect(tool, selectedPage.id) {
        if (tool != EditorTool.SELECT && (quickMaskActive || quickMaskReturn != null)) leaveQuickMask(restoreCanvas = false)
    }
    SideEffect { canvasView?.onSelectionThresholdChanged = { value -> onSettingsChange(settings.copy(selectionThreshold = value)) } }
    var savedSelectionsOpen by remember(selectedPage.id) { mutableStateOf(false) }
    val trSelectionName = tr("Selection", "选区")
    val selectionSaveError = tr("Could not save the selection", "无法保存选区")
    val selectionLoadError = tr("Could not load this selection for the current page", "无法在当前页面载入此选区")
    var selectionActive by remember(document.id, selectedPage.id) { mutableStateOf(false) }
    var selectionTransformState by remember(document.id, selectedPage.id) { mutableStateOf<SelectionTransformUiState?>(null) }
    var activeLayerId by rememberSaveable(document.id, selectedPage.id) { mutableStateOf(app.inkloom.document.LayerDeletion.defaultLayerId(selectedPage)) }
    SideEffect { EditorFocus.layerId = activeLayerId }
    var adjustmentDialogId by remember(document.id, selectedPage.id) { mutableStateOf<String?>(null) }
    var rasterFilterDialogOpen by remember(document.id, selectedPage.id) { mutableStateOf(false) }
    var layerCompsOpen by remember(document.id, selectedPage.id) { mutableStateOf(false) }
    var bulkLayerDeletion by remember(document.id, selectedPage.id) { mutableStateOf<LayerBulkDeletion?>(null) }
    fun runLayerBulkAction(action: LayerBulkAction) {
        if (action == LayerBulkAction.HIDE_DRAFTS) appearanceEditor.hideDraftLayers()
        else bulkLayerDeletion = layerBulkDeletion(action, storedPage) { canvasView?.rasterTileCount(it) }
    }
    val commandHost = remember { EditorCommandHost() }
    var rasterFilterInitialKind by remember(document.id, selectedPage.id) { mutableIntStateOf(0) }
    var compositeFilterPreview by remember(document.id,selectedPage.id){mutableStateOf<android.graphics.Bitmap?>(null)}
    var compositeFilterBusy by remember{mutableStateOf(false)}
    var compositeFilterWorker by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    var compositeFilterGeneration by remember{mutableIntStateOf(0)}
    DisposableEffect(compositeFilterPreview){onDispose{compositeFilterPreview?.takeUnless{it.isRecycled}?.recycle()}}

    var editingMaskId by remember(document.id, selectedPage.id) { mutableStateOf<String?>(null) }
    val maskAssets = remember(context) { DocumentAssetService(context) }
    val maskFailurePrefix by rememberUpdatedState(tr("Could not edit mask", "无法编辑蒙版"))
    val maskEditor = remember(document.id, storedPage.id) {
        LayerMaskEditor(document.id, storedPage.id, { currentAppearancePage }, { currentAppearanceCanvas }, maskAssets,
            { edit, undo -> currentAppearanceApply(document.id, storedPage.id, edit, undo) }, appearanceScope,
            { reason -> Toast.makeText(context, "$maskFailurePrefix: ${layerMaskFailureLabel(reason, settings.language)}", Toast.LENGTH_LONG).show() },
            { activeLayerId = it })
    }
    DisposableEffect(maskEditor) { onDispose { maskEditor.close() } }
    fun createLayer(folder: Boolean) {
        PerformedCommands.report(if (folder) CommandCatalog.NEW_FOLDER else ShortcutAction.NEW_LAYER.name)
        canvasView?.onLayerCreationRequested?.invoke(activeLayerId, folder)
    }
    fun createAdjustmentLayer(kind: LayerAdjustmentKind) {
        canvasView?.onAdjustmentLayerCreationRequested?.invoke(activeLayerId, LayerAdjustment(kind)) { adjustmentDialogId = it }
    }
    fun performLayerMaskCommand(layerId: String, command: LayerMaskCommand) {
        maskEditor.execute(layerId, command)
    }
    fun performLayerMaskTransfer(sourceLayerId: String, targetLayerId: String, copy: Boolean) {
        maskEditor.transfer(sourceLayerId, targetLayerId, copy)
    }
    fun brushMasterKey(brush: ImportedBrush?, selectedTool: EditorTool = tool): String =
        (brush?.id ?: "system:${selectedTool.name.lowercase()}") + pixelKeySuffix
    fun savedBrushSize(brush: ImportedBrush?, fallback: Float, selectedTool: EditorTool = tool): Float =
        brushMasterSettingsStore.loadSize(selectedTool, brushMasterKey(brush, selectedTool), if (pixelSizes) 1f else fallback)
    fun savedBrushOpacity(brush: ImportedBrush?, fallback: Float, selectedTool: EditorTool = tool): Float =
        brushMasterSettingsStore.loadOpacity(selectedTool, brushMasterKey(brush, selectedTool), fallback)
    // The brush size shape shown at the canvas centre (diameter on screen) and when it last changed.
    var sizeShape by remember { mutableStateOf<Float?>(null) }
    var sizeShapeTick by remember { mutableIntStateOf(0) }
    fun changeCurrentBrushSize(raw: Float, fromCanvasDrag: Boolean = false) {
        val value = brushMasterSettingsStore.saveSize(tool, brushMasterKey(activeBrush), raw)
        brushSize = value
        // Preferences > Tool: the size shape at the canvas centre while the size changes (a canvas drag shows it at the pen).
        if (!fromCanvasDrag && ActiveCanvasPreferences.value.tool.sizeShapeAtCenter) canvasView?.let { sizeShape = it.brushDiameterOnScreen(value); sizeShapeTick++ }
        canvasView?.let { view ->
            view.baseWidth = value
            if (tool == EditorTool.ERASER) view.eraserWidth = value
            view.notifyHoverCursorStyleChanged()
        }
        when (tool) {
            EditorTool.PEN -> if (activeBrush == null) onSettingsChange(settings.copy(penSize = value))
            EditorTool.HIGHLIGHTER -> onSettingsChange(settings.copy(highlighterSize = value))
            EditorTool.ERASER -> if (activeBrush == null) onSettingsChange(settings.copy(eraserSize = value))
            else -> Unit
        }
    }
    fun changeCurrentBrushOpacity(raw: Float) {
        val value = brushMasterSettingsStore.saveOpacity(tool, brushMasterKey(activeBrush), raw)
        brushOpacity = value
        // The sidebar and pen-down can occur in the same display frame. V5 resolves its immutable
        // PaintOp at contact start, so publish the live master opacity without waiting for the
        // AndroidView update/recomposition pass.
        canvasView?.let { view ->
            view.inkOpacity = value
            if (tool == EditorTool.ERASER) view.eraserOpacity = value * (activeBrush?.flow ?: 1f)
        }
        when (tool) {
            EditorTool.PEN -> if (activeBrush == null) onSettingsChange(settings.copy(penOpacity = value))
            EditorTool.HIGHLIGHTER -> onSettingsChange(settings.copy(highlighterOpacity = value))
            else -> Unit
        }
    }
    val drawingColorStore = remember { DrawingColorStore(context) }
    val colorStudio = LocalColorStudioState.current
    var drawingColors by remember(document.id) { mutableStateOf(drawingColorStore.load(document.id)) }
    var drawingColorHistory by remember(document.id) { mutableStateOf(drawingColorStore.loadHistory(document.id)) }
    var appColorHistory by remember { mutableStateOf(drawingColorStore.loadAppHistory()) }
    var appWideColorHistory by remember { mutableStateOf(drawingColorStore.appWideHistory) }
    // The transparent drawing colour; choosing a drawing colour leaves it.
    var transparentDrawing by remember(document.id) { mutableStateOf(false) }
    val colorPreview = remember(document.id) { DrawingColorPreview() }
    val modes = remember { EditorModes() }
    val mainColor = drawingColors.foreground
    // The main or the sub colour, whichever is current, is the drawing colour.
    val brushColor = if (modes.editSecondaryColor) drawingColors.background else drawingColors.foreground
    val drawingInk = app.inkloom.color.TransparentInk.ink(brushColor, transparentDrawing)
    val backgroundColor = drawingColors.background
    var offeredContinueFillColor by remember { mutableStateOf<Int?>(null) }
    var continueFillStartedWithTool by remember { mutableStateOf<EditorTool?>(null) }
    fun commitDrawingColors(colors: DrawingColors, selectedColor: Int? = null, keepTransparent: Boolean = false) {
        colorPreview.clear()
        drawingColors = colors
        if (!keepTransparent) transparentDrawing = false
        // The next pen sample can arrive before AndroidView recomposes.
        canvasView?.inkColor = app.inkloom.color.TransparentInk.ink(if (modes.editSecondaryColor) colors.background else colors.foreground, transparentDrawing)
        canvasView?.secondaryInkColor = colors.background
        drawingColorStore.save(document.id, colors)
        if (selectedColor != null) {
            drawingColorHistory = drawingColorStore.recordColor(document.id, selectedColor)
            appColorHistory = drawingColorStore.loadAppHistory()
        }
    }
    /** Sets the current colour, main or sub. */
    fun changeBrushColor(value: Int) =
        commitDrawingColors(if (modes.editSecondaryColor) drawingColors.copy(background = value) else drawingColors.copy(foreground = value), value)
    fun changeMainColor(value: Int) = commitDrawingColors(drawingColors.copy(foreground = value), value)
    /** The main / sub colour icons: which one draws; choosing one leaves the transparent colour. */
    fun selectDrawingSlot(sub: Boolean) {
        modes.editSecondaryColor = sub
        transparentDrawing = false
        canvasView?.inkColor = app.inkloom.color.TransparentInk.ink(if (sub) drawingColors.background else drawingColors.foreground, false)
    }
    fun changeBackgroundColor(value: Int) = commitDrawingColors(drawingColors.copy(background = value), value, keepTransparent = true)
    fun toggleTransparentDrawing() {
        colorPreview.clear()
        transparentDrawing = !transparentDrawing
        // The transparent colour is its own icon: choosing it leaves the sub colour.
        if (transparentDrawing) modes.editSecondaryColor = false
        canvasView?.inkColor = app.inkloom.color.TransparentInk.ink(if (modes.editSecondaryColor) drawingColors.background else drawingColors.foreground, transparentDrawing)
    }
    var fileObjectLayerId by remember(document.id) { mutableStateOf<String?>(null) }
    val fileObjectSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val layerId = fileObjectLayerId; fileObjectLayerId = null
        val view = canvasView
        if (uri != null && layerId != null && view != null) applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage },
            { page -> app.inkloom.document.FileObjectConversion.prepare(context, maskAssets, page, layerId, uri) },
            { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {}
    }
    // Fill, gradient and tone layers: the settings being created (no layer ID) or edited.
    var generatedLayerEditor by remember(document.id, selectedPage.id) { mutableStateOf<Pair<app.inkloom.document.LayerGenerator, String?>?>(null) }
    var lineToneLayerId by remember(document.id, selectedPage.id) { mutableStateOf<String?>(null) }
    var vectorLinesOpen by remember(document.id, selectedPage.id) { mutableStateOf(false) }
    val vectorConversion = rememberVectorLayerConversion(settings.language)
    var rulerDialog by remember(document.id, selectedPage.id) { mutableStateOf<Pair<LayerRulerAction, String>?>(null) }
    var frameAction by remember(document.id, selectedPage.id) { mutableStateOf<FrameAction?>(null) }
    var figureEditor by remember(document.id, selectedPage.id) { mutableStateOf<Pair<app.inkloom.document.DrawingFigure, String?>?>(null) }
    var animationFolderId by remember(document.id, selectedPage.id) { mutableStateOf<String?>(null) }
    var timesheetFolderId by remember(document.id, selectedPage.id) { mutableStateOf<String?>(null) }
    // The animation camera's frame, drawn on the canvas while the timeline is open.
    var animationCameraFrame by remember(document.id, selectedPage.id) { mutableStateOf<FloatArray?>(null) }
    /** A whole-page change from the current page as one undo step; false when nothing changed or it could not apply. */
    fun applyPlainPageEdit(change: (app.inkloom.document.InkPage) -> app.inkloom.document.InkPage?): Boolean {
        val view = canvasView ?: return false
        val before = currentAppearancePage
        val after = change(before)?.takeIf { it != before } ?: return false
        val edit = app.inkloom.document.PageGeometryEdit(before, after)
        // A deleted audio track or movie keeps its file while undo can bring it back.
        val release = maskAssets.retainHistoryAssets(app.inkloom.document.MediaTracks.removedAssetPaths(before, after))
        if (!onApplyPageGeometry(document.id, before.id, edit, false)) { release(); return false }
        view.recordExternalEdit(undo = { onApplyPageGeometry(document.id, before.id, edit, true) }, redo = { onApplyPageGeometry(document.id, before.id, edit, false) },
            dispose = release, step = HistoryStep.PAGE)
        return true
    }
    /** Page object writers bound to this file and page, so an undo after a page change still lands on the object's page. */
    fun elementWriters(): Pair<(PageElement) -> Unit, (String) -> Unit> {
        val documentId = document.id; val pageId = selectedPage.id
        return { element: PageElement -> onElement(documentId, pageId, element) } to { id: String -> onRemoveElement(documentId, pageId, id) }
    }
    /** A page object added or changed (stored coordinates), as one undo step. */
    fun changeElement(element: PageElement) {
        val (write, remove) = elementWriters()
        ElementHistory.upsert(selectedPage, element, canvasView, write, remove, maskAssets::retainHistoryAssets)
    }
    /** Several page objects added or changed together, as one undo step. */
    fun changeElements(elements: List<PageElement>) {
        val (write, remove) = elementWriters()
        ElementHistory.upsertAll(selectedPage, elements, canvasView, write, remove)
    }
    /** Page objects removed, as one undo step. */
    fun removeElements(ids: Collection<String>) {
        val (write, remove) = elementWriters()
        ElementHistory.remove(selectedPage, ids, canvasView, write, remove, maskAssets::retainHistoryAssets)
    }
    fun createGeneratedLayer(kind: GeneratedLayerKind) { generatedLayerEditor = defaultGenerator(kind, brushColor, backgroundColor, document.toneFrequency) to null }
    fun editGeneratedLayer(layerId: String) {
        val layer = selectedPage.layers.firstOrNull { it.id == layerId }
        layer?.generator?.let { generatedLayerEditor = it to layerId }
        layer?.figure?.let { figureEditor = it to layerId }
    }
    fun swapDrawingColors() = commitDrawingColors(
        drawingColors.let { it.copy(foreground = it.background, background = it.foreground) },
    )
    fun stopContinueFilling() {
        modes.continueFilling = false
        offeredContinueFillColor = null
        continueFillStartedWithTool = null
        canvasView?.setContinueFilling(false)
    }
    LaunchedEffect(tool) {
        if (modes.continueFilling && continueFillStartedWithTool != null && tool != continueFillStartedWithTool) stopContinueFilling()
    }
    var drawingReturnTarget by remember(document.id) {
        mutableStateOf(DrawingToolReturnTarget(persistedTool, persistedBrush, brushSize, brushOpacity))
    }
    fun exitCanvasNavigation() { ViewToolSelection.clear(); modes.handToolHeld = false; modes.rotateToolHeld = false; modes.zoomToolHeld = false }
    SideEffect { canvasView?.zoomNavigation = modes.zoomNavigation }
    // The colour palettes follow a CMYK colour profile preview.
    SideEffect { app.inkloom.color.ColorPreviewProof.set(storedPage.colorManagement) }
    // Modifier Key Settings as the user set them.
    val modifierKeys = remember(settings.modifierKeySettings) { ModifierKeySettings.decode(settings.modifierKeySettings) }
    SideEffect { CanvasModifierMap.custom = modifierKeys }
    // Basic expression color: new layers of a gray or monochrome work show in it.
    SideEffect { canvasView?.basicExpression = document.expression }
    val canvasTemplates = LocalMaterialHost.current?.shelf?.materials.orEmpty().filter { it.kind == app.inkloom.document.MaterialKind.TEMPLATE && it.page != null }
    var commandSection by rememberSaveable { mutableIntStateOf(0) }
    val overlays = remember { EditorOverlays() }
    var panelLayoutName by remember { mutableStateOf("") }
    var renamingPanelLayout by remember { mutableStateOf<String?>(null) }
    var deletingPanelLayout by remember { mutableStateOf<String?>(null) }
    val colorPanelOpen = panelState.layout.open.any { it.ordinal >= EditorPanel.WHEEL.ordinal }
    fun showColors() { panelState.colors(true) }
    /** [toolbar] closing keeps a palette in an icon or hidden dock and only closes its pop-up. */
    fun setBrushPanelOpen(open: Boolean, toolbar: Boolean = true) {
        if (open) { panelState.show(EditorPanel.BRUSHES, true); panelState.focus(EditorPanel.BRUSHES) }
        else if (toolbar) panelState.hide(EditorPanel.BRUSHES) else panelState.show(EditorPanel.BRUSHES, false)
    }
    fun toggleBrushPanel() = setBrushPanelOpen(!panelState.isActive(EditorPanel.BRUSHES))
    val brushPopup = remember { BrushPopupState() }
    val toolPicks = remember { ToolPicks() }
    val selectionToolMemory = remember { SelectionToolMemory() }
    var selectionContourOpen by remember { mutableStateOf(false) }
    val toolPopup = remember { BrushPopupState() }
    /** Shows [brush]'s category in the brushes panel (the first one holding it), unfolding those above it. */
    fun showBrushCategory(brush: ImportedBrush?) {
        val id = brush?.id?.let(app.inkloom.brushpresetv5.BrushInPlaceEdit::visibleId) ?: return
        val tree = resolveBrushTree(settings, brushes, brushGroups)
        val shown = tree.locate(id)?.let(tree::select) ?: return
        if (shown != tree) onBrushTree(shown)
    }
    /** Every other tool's pop-up: its sub tools and their settings, beside the button that opened it. */
    fun openToolPopup(anchor: androidx.compose.ui.unit.IntRect, side: BrushPopupSide) {
        brushPopup.close()
        // A tool whose only choices are brushes has no pop-up: its brushes are a category of the brushes panel.
        if (tool in BrushOnlyTools) { toolPopup.close(); showBrushCategory(activeBrush); setBrushPanelOpen(true); return }
        toolPopup.toggle(BrushPopupRequest(anchor, side))
    }
    val contextToolBounds = remember { arrayOf(androidx.compose.ui.unit.IntRect.Zero) }
    /**
     * A drawing tool's button tapped again: its brushes are a category of the brushes panel, so the
     * panel opens on the current brush's category; there is no second brush list in a pop-up.
     */
    @Suppress("UNUSED_PARAMETER")
    fun openBrushPopup(from: EditorTool, anchor: androidx.compose.ui.unit.IntRect, side: BrushPopupSide) {
        toolPopup.close(); brushPopup.close()
        showBrushCategory(activeBrush)
        setBrushPanelOpen(true)
    }
    var zoom by remember(document.id) { mutableFloatStateOf(1f) }
    var panX by remember(document.id) { mutableFloatStateOf(0f) }
    var panY by remember(document.id) { mutableFloatStateOf(0f) }
    var viewRotation by remember(document.id) { mutableFloatStateOf(0f) }
    // View-only mirror for checking a drawing; never saved into the page.
    var viewMirrored by remember(document.id) { mutableStateOf(false) }
    var viewFlippedVertically by remember(document.id) { mutableStateOf(false) }
    var viewportWidthPx by remember { mutableFloatStateOf(0f) }
    var viewportHeightPx by remember { mutableFloatStateOf(0f) }
    // The whole editor area, palettes included: the page box is fitted to it, so palettes never rescale the page.
    var editorAreaWidthPx by remember { mutableFloatStateOf(0f) }
    var editorAreaHeightPx by remember { mutableFloatStateOf(0f) }
    // Keep the same page box through changes in header and rail size. Zoom and pan then
    // describe the same document point at the centre of the visible canvas in either layout.
    val windowSize = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    var switchArea by remember(document.id, windowSize) { mutableStateOf<androidx.compose.ui.geometry.Size?>(null) }
    var switchedLayout by remember(document.id, windowSize, settings.viewSnapSettings.fitToNavigator) {
        mutableStateOf<app.inkloom.settings.EditorPanelLayout?>(null)
    }
    /** The page box before zoom, in pixels. */
    fun pageFitSize(page: InkPage): androidx.compose.ui.geometry.Size =
        switchArea?.let { PageFitBox.size(it.width, it.height, pageDisplayAspect(page)) }
            ?: if (editorAreaWidthPx > 0f && editorAreaHeightPx > 0f) PageFitBox.size(editorAreaWidthPx, editorAreaHeightPx, pageDisplayAspect(page))
        else PageFitBox.size(viewportWidthPx, viewportHeightPx, pageDisplayAspect(page))
    /** The page at the zoom that fits it into the canvas area visible now. */
    fun fittedViewport(page: InkPage) = ViewportState(PageFitBox.fitZoom(pageFitSize(page), viewportWidthPx, viewportHeightPx, pageDisplayAspect(page)), 0f, 0f, 0f)
    /** The page in the window, for the zoom readings and the navigator; its box, not the canvas view, which has the page's new size only after layout. */
    fun navigatorTarget(): NavigatorTarget? = canvasView?.takeIf { it.width > 0 && it.height > 0 && viewportWidthPx > 0f && viewportHeightPx > 0f }?.let {
        val box = pageFitSize(selectedPage)
        NavigatorTarget(selectedPage, ViewportState(zoom, panX, panY, viewRotation, viewMirrored, viewFlippedVertically), box.width, box.height, viewportWidthPx, viewportHeightPx)
    }
    fun currentViewportGeometry(): ViewportGeometry? {
        // An infinite canvas pans without bounds.
        if (selectedPage.infinite) return null
        val view = canvasView ?: return null
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f || view.width <= 0 || view.height <= 0) return null
        return ViewportGeometry(viewportWidthPx, viewportHeightPx, view.width.toFloat(), view.height.toFloat())
    }
    fun applyViewport(next: ViewportState) { zoom = next.scale; panX = next.panX; panY = next.panY; viewRotation = next.rotationDegrees }
    /** [applyViewport], taken by the canvas at once, so a pan in the same frame starts from it (InkCanvasView.adoptViewport). */
    fun applyViewportNow(next: ViewportState) { applyViewport(next); canvasView?.adoptViewport(next) }
    val pageViewportStore = remember(document.id) { PageViewportStore() }
    var viewportPageId by remember(document.id) { mutableStateOf(selectedPage.id) }
    var pageHistory by remember(document.id) { mutableStateOf(app.inkloom.document.PageNavigationHistory()) }
    fun selectPageWithViewport(pageId: String) {
        if (continuousPages) {
            // In the strip the chosen page comes to the window centre at the current zoom.
            viewportPageId = pageId
            applyViewport(ViewportState(zoom, panX, 0f, 0f))
            onSelectPage(pageId)
            return
        }
        if (pageId == viewportPageId) { onSelectPage(pageId); return }
        pageViewportStore.save(viewportPageId, ViewportState(zoom, panX, panY, viewRotation))
        applyViewport(pageViewportStore.restore(pageId, fittedViewport(document.pages.firstOrNull { it.id == pageId } ?: selectedPage)))
        viewportPageId = pageId
        onSelectPage(pageId)
    }
    // Continuous pages: each page's fit-to-window box as the canvas sizes it, in pixels before zoom.
    val stripGapPx = if (document.webtoon) 0f else with(LocalDensity.current) { 24.dp.toPx() }
    fun stripFitSize(page: InkPage): androidx.compose.ui.geometry.Size = pageFitSize(page)
    fun stripActiveIndex() = document.pages.indexOfFirst { it.id == viewportPageId }
    // A vertically flipped view shows the strip upside down: the next page sits above the live one.
    fun stripSign() = if (viewFlippedVertically) -1f else 1f
    /** Makes another strip page live without moving anything on screen. */
    fun activateStripPage(index: Int, rebasedPanY: Float) {
        val target = document.pages.getOrNull(index) ?: return
        if (target.id == viewportPageId) return
        viewportPageId = target.id
        applyViewport(ViewportState(zoom, panX, rebasedPanY, 0f))
        canvasView?.viewportPanY = rebasedPanY
        onSelectPage(target.id)
    }
    /** After the view moves, hands the live canvas to whichever page is now nearest the centre. */
    fun followStrip() {
        if (!continuousPages) return
        ContinuousPageStrip.switchAfterScroll(document.pages.map { stripFitSize(it).height }, stripGapPx, stripActiveIndex(), zoom, stripSign() * panY)
            ?.let { activateStripPage(it.index, stripSign() * it.rebasedPanY) }
    }
    fun stripNeighbours(): List<ContinuousPageStrip.Placement> = if (!continuousPages) emptyList() else
        ContinuousPageStrip.visibleNeighbours(document.pages.map { stripFitSize(it).height }, stripGapPx, stripActiveIndex(), zoom, stripSign() * panY, viewportHeightPx)
    /** A tap or pen press on a neighbouring page makes it live; it never paints. */
    fun stripActivateAt(position: Offset): Boolean {
        stripNeighbours().forEach { placement ->
            val size = stripFitSize(document.pages[placement.index])
            val centerX = viewportWidthPx / 2f + panX
            val centerY = viewportHeightPx / 2f + panY + stripSign() * placement.centerOffset * zoom
            if (kotlin.math.abs(position.x - centerX) <= size.width * zoom / 2f && kotlin.math.abs(position.y - centerY) <= size.height * zoom / 2f) {
                activateStripPage(placement.index, panY + stripSign() * placement.centerOffset * zoom)
                return true
            }
        }
        return false
    }
    /** A non-sequential navigation that Back can return from; previous/next page turns are not jumps. */
    fun jumpToPage(pageId: String) {
        if (document.pages.none { it.id == pageId }) return
        pageHistory = pageHistory.jumped(selectedPage.id, pageId)
        selectPageWithViewport(pageId)
    }
    // Links to another page of this notebook are jumps Back can undo; other notebooks open as before.
    val openInternalLink: (String, String) -> Unit = { documentId, pageId ->
        if (documentId == document.id) jumpToPage(pageId) else onOpenInternalLink(documentId, pageId)
    }
    fun stepPageHistory(forward: Boolean) {
        val existing = document.pages.map(InkPage::id).toSet()
        val step = if (forward) pageHistory.goForward(selectedPage.id, existing) else pageHistory.goBack(selectedPage.id, existing)
        step?.let { (target, next) -> pageHistory = next; selectPageWithViewport(target) }
    }
    LaunchedEffect(selectedPage.id) {
        if (selectedPage.id != viewportPageId) {
            pageViewportStore.save(viewportPageId, ViewportState(zoom, panX, panY, viewRotation))
            applyViewport(pageViewportStore.restore(selectedPage.id, fittedViewport(selectedPage)))
            viewportPageId = selectedPage.id
        }
    }
    LaunchedEffect(document.pages.map(InkPage::id)) {
        val existing = document.pages.map(InkPage::id).toSet()
        pageViewportStore.retainPages(existing)
        pageHistory = pageHistory.retain(existing)
    }
    /** An infinite page's work in page pixels: what the canvas has drawn, and the page's objects. */
    fun infiniteContent(page: InkPage): app.inkloom.engine.v5.surface.PixelRect? =
        InfiniteCanvas.union(canvasView?.drawnTileBounds(), InfiniteCanvas.elementBounds(page))
            ?.let { InfiniteCanvas.clipped(it, page.width.toInt(), page.height.toInt()) }
    /** The view that fits [content] of an infinite [page] into the window, or the whole page when there is none yet. */
    fun fittedContentViewport(page: InkPage, content: app.inkloom.engine.v5.surface.PixelRect?): ViewportState =
        if (content == null || !page.infinite || viewportWidthPx <= 0f || viewportHeightPx <= 0f) fittedViewport(page)
        else InfiniteCanvas.fitContent(content, page.width, page.height, pageFitSize(page).width, viewportWidthPx, viewportHeightPx)
    fun fitPage() {
        // On an infinite canvas the drawn work, not the page around it, fills the window.
        applyViewport(fittedContentViewport(selectedPage, if (selectedPage.infinite) infiniteContent(selectedPage) else null))
        exitCanvasNavigation()
    }
    /** Change the canvas size by dragging a frame on it, the page a little smaller so that there is room round it. */
    fun openCanvasFrame() {
        if (overlays.canvasFrameFrom != null || modes.canvasSizeBusy) return
        if (selectedPage.infinite) {
            Toast.makeText(context, settings.language.text("An infinite canvas grows by itself; turn Infinite canvas off to give it a size",
                "无限画布会自己变大；要定大小，请先关掉「无限画布」"), Toast.LENGTH_LONG).show()
            return
        }
        canvasView?.finishSelectionTransform(apply = true)
        overlays.canvasFrameFrom = ViewportState(zoom, panX, panY, viewRotation)
        applyViewport(fittedViewport(selectedPage).let { it.copy(scale = it.scale * .75f) })
    }
    // Infinite canvas: the page grows by whole tiles around the work and the window (InfiniteCanvas).
    var growingPage by remember(document.id) { mutableStateOf(false) }
    var growthLimitShown by remember(document.id) { mutableStateOf(false) }
    /** Work done while the page was growing: it is checked again once the growth lands. */
    val growthAgain = remember(document.id) { booleanArrayOf(false) }
    /** The window shows past the page, which waits to grow there until the pen comes down (see [growInfinitePage]). */
    val growthHeld = remember(document.id) { booleanArrayOf(false) }
    /** The view as undo or redo left it with the page: not the user looking further. */
    val replayedView = remember(document.id) { arrayOfNulls<List<Float>>(1) }
    /** Tries made for a growth whose page changed under it. */
    val growthRetries = remember(document.id) { intArrayOf(0) }
    /** Applies one growth (or takes it back) and moves the view with the page, so nothing moves on screen. */
    fun applyGrowth(edit: PageGeometryEdit, undo: Boolean, offsetX: Float, offsetY: Float): Boolean {
        val from = if (undo) edit.after else edit.before
        val to = if (undo) edit.before else edit.after
        val oldBox = pageFitSize(from).width; val newBox = pageFitSize(to).width
        if (!onApplyPageGeometry(document.id, edit.before.id, edit, undo)) return false
        // The canvas takes the moved view at once: a pan before the next frame's composition would read the old one and undo the move.
        applyViewportNow(InfiniteCanvas.keepOnScreen(ViewportState(zoom, panX, panY, viewRotation, viewMirrored, viewFlippedVertically),
            from.width, from.height, oldBox, to.width, to.height, newBox, if (undo) -offsetX else offsetX, if (undo) -offsetY else offsetY))
        replayedView[0] = listOf(zoom, panX, panY)
        return true
    }
    /** What the window shows, in page pixels; it may reach past the page. */
    fun visiblePageRect(page: InkPage): app.inkloom.engine.v5.surface.PixelRect? {
        val box = pageFitSize(page)
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f || box.width <= 0f) return null
        val state = ViewportState(zoom, panX, panY, viewRotation, viewMirrored, viewFlippedVertically)
        val left = (viewportWidthPx - box.width) / 2f; val top = (viewportHeightPx - box.height) / 2f
        val corners = listOf(0f to 0f, viewportWidthPx to 0f, 0f to viewportHeightPx, viewportWidthPx to viewportHeightPx).map { (x, y) ->
            ViewportTransform.viewToPage(x - left, y - top, box.width, box.height, state).let { (bx, by) -> bx * page.width / box.width to by * page.height / box.height }
        }
        return app.inkloom.engine.v5.surface.PixelRect(kotlin.math.floor(corners.minOf { it.first }).toInt(), kotlin.math.floor(corners.minOf { it.second }).toInt(),
            kotlin.math.ceil(corners.maxOf { it.first }).toInt(), kotlin.math.ceil(corners.maxOf { it.second }).toInt())
    }
    /**
     * Grows an infinite page when the work nears an edge or the window shows past one. Runs after
     * the pen lifts and the strokes land, off the screen, and goes into the history as one quiet step.
     */
    fun growInfinitePage(forWindow: Boolean = true) {
        val view = canvasView ?: return
        if (!currentAppearancePage.infinite) return
        if (growingPage) { growthAgain[0] = true; return }
        growingPage = true; growthAgain[0] = false
        appearanceScope.launch {
            var prepared: PreparedPageGeometry? = null
            var published = false
            try {
                kotlinx.coroutines.withTimeout(15_000) {
                    // The page grows from what is saved: a stroke still being saved has the old page's size.
                    while (view.gestureInProgress || view.selectionLayerTransferPending || view.hasUnsavedPaint()) kotlinx.coroutines.delay(16)
                }
                // The canvas is composed for what was just saved.
                androidx.compose.runtime.withFrameNanos {}
                val before = currentAppearancePage
                if (!before.infinite) return@launch
                val overflow = view.pendingTransformOverflow
                val content = overflow?.values?.fold(infiniteContent(before)) { work, spill -> work?.union(spill.bounds) ?: spill.bounds }
                    ?: infiniteContent(before)
                val plan = InfiniteCanvas.plan(before.width.toInt(), before.height.toInt(), content, visiblePageRect(before))
                // Filling the window can wait: as a new step it would drop the steps just undone.
                if (!forWindow && view.canRedo && InfiniteCanvas.plan(before.width.toInt(), before.height.toInt(), content) == InfiniteCanvas.Plan.None) {
                    growthHeld[0] = plan != InfiniteCanvas.Plan.None
                    return@launch
                }
                growthHeld[0] = false
                val growth = when (plan) {
                    InfiniteCanvas.Plan.None -> return@launch
                    InfiniteCanvas.Plan.AtLimit -> null
                    is InfiniteCanvas.Plan.Grow -> plan.growth.takeIf { !it.isEmpty }
                }
                if (growth == null || (plan as? InfiniteCanvas.Plan.Grow)?.reachedLimit == true) {
                    if (!growthLimitShown) Toast.makeText(context, settings.language.text("The canvas has reached its largest size", "画布已达最大尺寸，不再扩展"), Toast.LENGTH_SHORT).show()
                    growthLimitShown = true
                }
                // At the largest page what lies past it is let go, with the notice above.
                if (growth == null) { if (overflow != null && view.pendingTransformOverflow === overflow) view.pendingTransformOverflow = null; return@launch }
                val offsetX = growth.offsetX.toFloat(); val offsetY = growth.offsetY.toFloat()
                val request = CanvasSizeRequest(growth.width(before.width.toInt()).toFloat(), growth.height(before.height.toInt()).toFloat(), before.dpi,
                    offset = offsetX to offsetY)
                prepared = withContext(Dispatchers.IO) {
                    maskAssets.prepareCanvasSize(before, request, rasterPatch = overflow?.let { spill ->
                        { layerId, surface -> spill[layerId]?.pasteInto(surface, growth.offsetX, growth.offsetY) } })
                }
                val transaction = requireNotNull(prepared)
                // A stroke begun meanwhile lands first; the page is then grown again from it. A transform's pixels
                // past the edges wait for its own save, and are dropped if it was taken back meanwhile.
                if (overflow != null && view.pendingTransformOverflow !== overflow) { growthAgain[0] = true; return@launch }
                if (view.gestureInProgress || view.hasUnsavedPaint() || !applyGrowth(transaction.edit, false, offsetX, offsetY)) {
                    // The page just saved may not be the composed one yet: it is tried again from that.
                    if (growthRetries[0]++ < 40) { kotlinx.coroutines.delay(50); growthAgain[0] = true }
                    else { growthRetries[0] = 0; if (overflow != null && view.pendingTransformOverflow === overflow) view.pendingTransformOverflow = null }
                    return@launch
                }
                view.recordExternalEdit(undo = { applyGrowth(transaction.edit, true, offsetX, offsetY) },
                    redo = { applyGrowth(transaction.edit, false, offsetX, offsetY) }, dispose = transaction::close, step = HistoryStep.GROWTH)
                if (overflow != null) { view.markTransformOverflowGrown(); }
                growthRetries[0] = 0
                published = true
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException && failure !is kotlinx.coroutines.TimeoutCancellationException) throw failure
                android.util.Log.w("InkloomCanvas", "Infinite canvas could not grow", failure)
            } finally {
                if (!published) prepared?.close()
                growingPage = false
                if (growthAgain[0]) { growthAgain[0] = false; growInfinitePage(forWindow) }
            }
        }
    }
    /**
     * Round an infinite page: its paper colour, so it has no edge, until the page is too big to
     * cover the window; then a shade darker, so the edge the pen stops at shows.
     */
    fun infiniteWorkspaceColor(page: InkPage): Color {
        val paper = (page.background as? PageBackground.Paper)?.colorArgb?.let(::Color) ?: Color.White
        return if (InfiniteCanvas.showsEdge(page.width.toInt(), page.height.toInt(), visiblePageRect(page)))
            androidx.compose.ui.graphics.lerp(paper, Color.Black, OUTSIDE_PAGE_SHADE) else paper
    }
    // The page also grows to what the window shows once the view comes to rest.
    LaunchedEffect(document.id, selectedPage.id, selectedPage.infinite) {
        if (!selectedPage.infinite) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { listOf(zoom, panX, panY, viewRotation, viewportWidthPx, viewportHeightPx) }
            .collectLatest { kotlinx.coroutines.delay(450); growInfinitePage(forWindow = replayedView[0] != listOf(zoom, panX, panY)) }
    }
    fun actualSize() {
        val view = canvasView ?: return
        if (view.width <= 0) return
        applyViewport(ViewportTransform.actualSize(ViewportState(zoom, panX, panY, viewRotation), PageCropTransform.visibleWidth(selectedPage), view.width.toFloat(), currentViewportGeometry()))
    }
    fun fitWidth() {
        val view = canvasView ?: return
        if (view.width <= 0 || viewportWidthPx <= 0f) return
        applyViewport(ViewportTransform.fitWidth(ViewportState(zoom, panX, panY, viewRotation), viewportWidthPx, view.width.toFloat(), currentViewportGeometry()))
    }
    fun resetViewRotation() { applyViewport(ViewportTransform.resetRotation(ViewportState(zoom, panX, panY, viewRotation), currentViewportGeometry())); exitCanvasNavigation() }
    /** View > 200% (and 100% at 1): the page at [multiple] of its pixels; Print size: at its printed size on this screen. */
    fun zoomToPixels(modelWidth: Float) {
        val view = canvasView ?: return
        if (view.width <= 0) return
        applyViewport(ViewportTransform.actualSize(ViewportState(zoom, panX, panY, viewRotation), modelWidth, view.width.toFloat(), currentViewportGeometry()))
    }
    val viewDisplay = ViewDisplayActions(
        printSize = { zoomToPixels(PageCropTransform.visibleWidth(selectedPage) / selectedPage.dpi.coerceAtLeast(1f) * ActiveCanvasPreferences.value.display.printSizeDpi.takeIf { it > 0f }.let { it ?: context.resources.displayMetrics.xdpi }) },
        zoom200 = { zoomToPixels(PageCropTransform.visibleWidth(selectedPage) * 2f) },
        // Reset display: rotation and flips back to normal, and the page fitted.
        resetDisplay = { viewMirrored = false; viewFlippedVertically = false; fitPage() })
    // View > Fit to navigator: the page fits again whenever the canvas window changes size.
    val fitToNavigator = settings.viewSnapSettings.fitToNavigator
    LaunchedEffect(viewportWidthPx, viewportHeightPx, fitToNavigator) {
        if (fitToNavigator && switchedLayout != panelState.layout) fitPage()
    }
    // A notebook opens fitted to the canvas area it has, whatever palettes are docked.
    val canvasMeasured = viewportWidthPx > 0f && editorAreaWidthPx > 0f
    var openedFitted by remember(document.id) { mutableStateOf(false) }
    LaunchedEffect(document.id, canvasMeasured) {
        if (canvasMeasured && !openedFitted) {
            openedFitted = true
            val page = selectedPage
            // An infinite canvas opens on its drawing, read from the saved tiles while the canvas loads.
            val content = if (page.infinite) withContext(Dispatchers.IO) { runCatching { maskAssets.contentBounds(page, exact = false) }.getOrNull() } else null
            applyViewport(fittedContentViewport(page, content))
        }
    }
    fun rotateViewByShortcut(degrees: Float) {
        applyViewport(ViewportTransform.rotateBy(ViewportState(zoom, panX, panY, viewRotation), degrees, currentViewportGeometry()))
        exitCanvasNavigation()
    }
    var toolbarX by remember { mutableFloatStateOf(settings.toolbarOffsetXDp) }
    var toolbarY by remember { mutableFloatStateOf(settings.toolbarOffsetYDp) }
    var toolbarDragOrigin by remember { mutableStateOf<Triple<ToolbarDock, Float, Float>?>(null) }
    var toolbarDragTravel by remember { mutableFloatStateOf(0f) }
    val editorDensity = LocalDensity.current
    LaunchedEffect(settings.toolbarOffsetXDp, settings.toolbarOffsetYDp, settings.toolbarDock) {
        if (toolbarDragOrigin == null) {
            toolbarX = settings.toolbarOffsetXDp; toolbarY = settings.toolbarOffsetYDp
        }
    }
    val waitingForInputText = tr("Waiting for input", "等待输入")
    val unknownInputDeviceText = tr("Unknown device", "未知设备")
    val unmappedShortcutText = tr("unmapped", "未映射")
    var inputDiagnostic by remember { mutableStateOf(waitingForInputText) }
    var searchFocus by remember(document.id) { mutableStateOf<PageSearchHit?>(null) }
    var pdfLinkFocus by remember(document.id) { mutableStateOf<Pair<String, PdfTextBounds>?>(null) }
    var outlineMenuPageId by remember { mutableStateOf<String?>(null) }
    var outlineRenamePageId by remember { mutableStateOf<String?>(null) }
    var outlineRenameText by remember { mutableStateOf("") }
    var documentQuery by remember(document.id) { mutableStateOf("") }
    val documentSearchHits = remember(document.pages, documentQuery) {
        if(documentQuery.isBlank()) emptyList() else document.pages.flatMap { page -> PageSearch.findAll(page, documentQuery).map { page to it } }
    }
    var recognitionLanguageTag by remember(document.id) { mutableStateOf(if (settings.language == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "zh-Hans" else "en-US") }
    var recognitionMessage by remember(document.id, selectedPage.id) { mutableStateOf<String?>(null) }
    var handwritingConversionHit by remember { mutableStateOf<Pair<InkPage, PageSearchHit>?>(null) }
    var insertText by remember { mutableStateOf("") }
    /** Where the Text tool was tapped (0..1 of the page), or null for the default spot. */
    var textPlacement by remember { mutableStateOf<TextPlacement?>(null) }
    var insertLinkTitle by remember { mutableStateOf("") }
    var insertLinkUrl by remember { mutableStateOf("") }
    var insertLinkDocumentId by remember(document.id) { mutableStateOf(document.id) }
    var insertLinkPageId by remember(document.id) { mutableStateOf(selectedPage.id) }
    var insertShape by remember { mutableStateOf(ShapeKind.RECTANGLE) }
    var selectedElementId by remember(selectedPage.id) { mutableStateOf<String?>(null) }
    val elementSelection = remember(selectedPage.id) { ElementSelection() }; ElementSelectionSync(elementSelection, selectedElementId)
    fun alignHost() = AlignDistributeHost(PageCropTransform.project(selectedPage), canvasView, elementSelection.all(selectedElementId), listOf(activeLayerId) + (secondaryLayers - activeLayerId)) { moved -> ElementGroupMove.apply(PageCropTransform.project(selectedPage), moved, canvasView) { onElement(document.id, selectedPage.id, PageCropTransform.unproject(it, selectedPage.crop)) } }
    // With the Text tool, a tap on the page opens a text box there; a drag does as the tool's Drag says.
    SideEffect { elementSelection.textToolMode = settings.textTool.more.selectionMode.takeIf { tool == EditorTool.TEXT } }
    SideEffect { canvasView?.objectArea?.onArea = { rect, adding -> val o = ActiveCanvasPreferences.value.objectTool; val view = canvasView
        if (rect != null && view != null && o.areaDragTarget == app.inkloom.settings.ObjectAreaTarget.LAYER) ObjectAreaLayers.selected(o.selectionMode, secondaryLayers + activeLayerId, ObjectAreaLayers.touched(view, selectedPage, rect), adding).takeIf { it.isNotEmpty() }?.let { ids -> activeLayerId = ids.first(); view.selectLayerContent(ids.first()); secondaryLayers = ids.toSet() }
        else selectedElementId = elementSelection.areaOver(PageCropTransform.project(selectedPage), objectAreaTakes(selectedPage, settings), selectedElementId, rect, adding) } }
    SideEffect { canvasView?.onTextPlacement = { x0, y0, x1, y1 -> when (val g = textToolGesture(settings.textTool, selectedPage, x0, y0, x1, y1)) { is TextToolGesture.Place -> { textPlacement = g.at; insertText = ""; overlays.textInsertOpen = true }; is TextToolGesture.Select -> selectedElementId = elementSelection.texts(selectedElementId, g.ids); TextToolGesture.Ignore -> Unit } } }
    fun updateActiveLayerDrawingGuide(transform: (LayerDrawingGuide) -> LayerDrawingGuide): Boolean {
        val layer = selectedPage.layers.firstOrNull { it.id == activeLayerId && it.drawingAssist } ?: return false
        val guide = layer.drawingGuide ?: return false
        onUpdateLayerDrawingGuide(document.id, selectedPage.id, layer.id, transform(guide))
        return true
    }
    var imageTransformId by remember(selectedPage.id) { mutableStateOf<String?>(null) }
    var imageCanvasTransform by remember(selectedPage.id) { mutableStateOf<ImageCanvasTransform?>(null) }
    var imageCanvasPreview by remember(selectedPage.id) { mutableStateOf<PageElement.Image?>(null) }
    var imageTransformMode by remember { mutableStateOf(ImageTransformMode.FREEFORM) }
    val paintingPage = imageCanvasPreview?.let { preview -> selectedPage.copy(elements = selectedPage.elements.map {
        if (it.id == preview.id) PageCropTransform.unproject(preview, selectedPage.crop) else it
    }) } ?: selectedPage
    SideEffect { canvasView?.imageCanvasTransform = imageCanvasTransform }
    fun finishImageTransform(commit: Boolean) {
        val session = imageCanvasTransform ?: return
        val layer = selectedPage.layers.firstOrNull { it.id == session.original.layerId }
        if (commit && layer != null && !LayerHierarchy.effectiveLocked(selectedPage.layers, layer) && session.current != session.original) {
            val original = PageCropTransform.unproject(session.original, selectedPage.crop)
            val changed = PageCropTransform.unproject(session.current, selectedPage.crop)
            val targetDocument = document.id
            val targetPage = selectedPage.id
            onElement(targetDocument, targetPage, changed)
            canvasView?.recordExternalEdit(undo = { onElement(targetDocument, targetPage, original) },
                redo = { onElement(targetDocument, targetPage, changed) })
        }
        imageCanvasTransform = null; imageCanvasPreview = null; imageTransformId = null
        canvasView?.imageCanvasTransform = null
        canvasView?.invalidate()
    }
    BackHandler(enabled = imageCanvasTransform != null && imageTransformId == null) { finishImageTransform(false) }
    (selectedPage.elements.firstOrNull { it.id == imageTransformId } as? PageElement.Image)?.let { original ->
        val image = imageCanvasTransform?.current?.takeIf { it.id == original.id } ?: original
        ElementEditorDialog(image, onDismiss = { imageTransformId = null }, onSave = { changed ->
            val session = imageCanvasTransform
            if (session != null && changed is PageElement.Image) session.replace(changed)
            else {
                val layer = selectedPage.layers.firstOrNull { it.id == image.layerId }
                if (layer != null && !LayerHierarchy.effectiveLocked(selectedPage.layers, layer)) onElement(document.id, selectedPage.id, changed)
            }
            imageTransformId = null
        })
    }
    val layersOpen = EditorPanel.LAYERS in panelState.layout.open
    var layerPickMode by remember(selectedPage.id) { mutableStateOf(false) }
    var layerPickCandidates by remember(selectedPage.id) { mutableStateOf<List<String>>(emptyList()) }
    var layerPickPreviewId by remember(selectedPage.id) { mutableStateOf<String?>(null) }
    fun syncCanvasInput(prepareAssets: Boolean = false) {
        canvasView?.let { view ->
            view.activeLayerId = activeLayerId
            view.applyBrushConfiguration(tool, settings, activeBrush, brushSize, brushOpacity, colorPreview.foreground ?: drawingInk, settings.eraserPreset, colorPreview.secondary ?: backgroundColor,
                borrowPaintTipForEraser = tool == EditorTool.ERASER && brushUsage.eraserUsesPaintTip && activeBrush?.id == brushUsage.lastEraserBrushId,
                borrowPaintTipForSmudge = tool == EditorTool.SMUDGE && brushUsage.smudgeUsesPaintTip && activeBrush?.id == brushUsage.lastSmudgeBrushId)
            if (prepareAssets) view.prepareBrushAssetsNow()
            view.requestFocus()
        }
    }
    fun rememberDrawingSelection() {
        drawingReturnTarget = DrawingToolReturnTarget(tool, activeBrush, brushSize, brushOpacity)
    }
    fun rememberSelectionReturnTarget() {
        if (tool != EditorTool.SELECT) rememberDrawingSelection()
    }
    fun restorePreviousDrawingTool(finishingSelection: Boolean = false) {
        val target = drawingReturnTarget
        tool = if (finishingSelection && target.tool == EditorTool.SELECT) {
            BrushRoleClassifier.editorTool(target.brush)
        } else target.tool
        activeBrush = target.brush
        selectedBrushId = target.brush?.id
        brushSize = target.size
        brushOpacity = target.opacity
        syncCanvasInput(prepareAssets = target.brush != null)
    }
    fun finishSelectionTool(deselect: Boolean) {
        leaveQuickMask(restoreCanvas = false)
        if (!deselect) canvasView?.commitSelectionContour()
        canvasView?.cancelSelectionInput()
        if (deselect) {
            selectedElementId = null
            if (canvasView?.clearSelection() == true) selectionFeather = 0f
        }
        restorePreviousDrawingTool(finishingSelection = true)
    }
    SideEffect {
        canvasView?.onToolKeyPressed = ::rememberDrawingSelection
        canvasView?.onToolKeyHeld = { restorePreviousDrawingTool() }
    }
    BackHandler(enabled = tool == EditorTool.SELECT || selectionTransformState != null) {
        if (canvasView?.selectionTransformUiState != null) canvasView?.finishSelectionTransform(apply = false)
        else finishSelectionTool(deselect = true)
    }
    /** Switching away from a locked brush returns it to its lock-time settings, size and opacity, as the sub tool lock. */
    fun leaveLockedBrush(nextId: String?) {
        val current = activeBrush?.takeIf { it.id != nextId } ?: return
        val (result, lock) = brushInPlaceEditor.leave(brushes, current) ?: return
        val back = result?.active ?: current
        result?.let {
            onReplaceBrushes(it.brushes)
            if (back.id != current.id) changeBrushUsage(brushUsage.replacingId(current.id, back.id))
            activeBrush = back
            selectedBrushId = back.id
        }
        brushMasterSettingsStore.save(tool, brushMasterKey(back, tool), lock.size, lock.opacity)
    }
    fun activateWorkspaceBrush(brush: ImportedBrush, persistSelection: Boolean) {
        if (!brush.toolBinding.isSupported) {
            android.widget.Toast.makeText(context, brush.toolBinding.unsupportedReason ?: "Unsupported brush tool", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        exitCanvasNavigation()
        leaveLockedBrush(brush.id)
        val usedBrush = brush.copy(lastUsedAt = System.currentTimeMillis())
        // Selection history lives in BrushUsageStore below. Rewriting the entire imported brush
        // JSON (including hundreds of large preset descriptors) on every tap blocked the UI
        // before the brush could become active. Preset edits still use onUpdateBrush explicitly.
        selectedBrushId = usedBrush.id
        activeBrush = usedBrush
        val chosenTool = BrushRoleClassifier.editorTool(usedBrush)
        brushSize = savedBrushSize(usedBrush, usedBrush.defaultSize, chosenTool)
        brushOpacity = savedBrushOpacity(usedBrush, usedBrush.defaultOpacity, chosenTool)
        tool = chosenTool
        if (persistSelection) {
            val nextUsage = brushUsage.used(usedBrush.id, when (chosenTool) {
                EditorTool.PEN, EditorTool.HIGHLIGHTER -> false
                EditorTool.ERASER -> true
                else -> null
            })
            changeBrushUsage(if (chosenTool == EditorTool.SMUDGE) nextUsage.useSmudgeBrush(usedBrush.id) else nextUsage)
            rememberDrawingSelection()
            onSettingsChange(
                settings.copy(
                    persistentDrawingTool = chosenTool,
                    persistentBrushPresetId = usedBrush.id,
                    brushKindBrushes = BrushToolKinds.remember(settings.brushKindBrushes, usedBrush, settings.brushGroupKinds),
                ),
            )
        }
        // Apply the complete descriptor synchronously. A panel click and the next pen-down can
        // occur before Compose's AndroidView update block; partial field assignment here used to
        // leave the input configuration in a stale state and made docked brush selection appear
        // to disable writing.
        syncCanvasInput(prepareAssets = true)
    }
    // Like the tool palette, brush picks wait for an open transform to end.
    fun selectWorkspaceBrush(brush: ImportedBrush) { if (selectionTransformState == null) activateWorkspaceBrush(brush, persistSelection = true) }
    /** Shows an in-place edit or reset of [previous]: the library, and the live brush when it was the one changed. */
    fun showBrushInPlace(previous: ImportedBrush, result: InPlaceResult) {
        onReplaceBrushes(result.brushes)
        val next = result.active
        if (next.id != previous.id) changeBrushUsage(brushUsage.replacingId(previous.id, next.id))
        if (activeBrush?.id != previous.id) return
        // The live master size and opacity follow the brush into its record and back; the tool stays.
        if (next.id != previous.id) brushMasterSettingsStore.save(tool, brushMasterKey(next, tool), brushSize, brushOpacity)
        exitCanvasNavigation()
        activeBrush = next
        selectedBrushId = next.id
        rememberDrawingSelection()
        onSettingsChange(settings.copy(persistentDrawingTool = tool, persistentBrushPresetId = next.id))
        syncCanvasInput(prepareAssets = true)
    }

    /** A brush changed in the library (a restored version, a Studio save): the canvas follows when it is the live one. */
    fun updateLibraryBrush(updated: ImportedBrush) {
        onUpdateBrush(updated)
        if (activeBrush?.id == updated.id) {
            activeBrush = updated
            brushSize = savedBrushSize(updated, updated.defaultSize)
            brushOpacity = savedBrushOpacity(updated, updated.defaultOpacity)
            syncCanvasInput(prepareAssets = true)
        }
    }
    /**
     * The wrench: the Studio palette for [brush], made the current brush, opened beside the canvas or
     * brought to the front, so the next stroke tries each change.
     */
    fun openBrushDetail(brush: ImportedBrush) {
        brushPopup.close()
        if (activeBrush?.id != brush.id) selectWorkspaceBrush(brush)
        panelState.show(EditorPanel.BRUSH_DETAIL, true)
        panelState.focus(EditorPanel.BRUSH_DETAIL)
    }
    /** A copy of [brush] in its own group, made the current brush so the Studio palette edits it at once. */
    fun duplicateBrush(brush: ImportedBrush) {
        val copyId = java.util.UUID.randomUUID().toString()
        val factory = app.inkloom.brushpresetv5.BrushInPlaceEdit.catalog(systemBrushCatalog(), brushes)
        val updated = BrushGroupDrop.into(brushes, factory, setOf(brush.id), brush.groupName, copy = true, settings.language.text("copy", "副本")) { copyId }
        onReplaceBrushes(updated)
        updated.firstOrNull { it.id == copyId }?.let(::selectWorkspaceBrush)
    }

    // Dynamics popup edits: the canvas draws with the edited brush at once; each finished gesture saves it.
    fun previewBrushDynamics(live: ImportedBrush) {
        activeBrush = live
        syncCanvasInput()
    }
    fun saveBrushInPlace(source: ImportedBrush, preset: app.inkloom.brushpresetv5.BrushPresetV5) {
        runCatching { brushInPlaceEditor.edit(brushes, source, preset) }.onSuccess { showBrushInPlace(source, it) }
            .onFailure { previewBrushDynamics(source); Toast.makeText(context, it.message ?: "Brush could not be saved", Toast.LENGTH_LONG).show() }
    }

    fun saveBrushDynamics(saved: ImportedBrush) {
        if (brushes.any { it.id == saved.id }) onUpdateBrush(saved) else {
            onReplaceBrushes(brushes + saved)
            brushMasterSettingsStore.save(BrushRoleClassifier.editorTool(saved), saved.id, brushSize, brushOpacity)
            selectedBrushId = saved.id
            onSettingsChange(settings.copy(persistentBrushPresetId = saved.id))
        }
        activeBrush = saved
        rememberDrawingSelection()
        syncCanvasInput(prepareAssets = true)
    }

    fun borrowCurrentTipForSmudge() {
        val paint = activeBrush?.takeIf { BrushRoleClassifier.editorTool(it) == EditorTool.PEN }
            ?: availableBrushes.firstOrNull { it.id == brushUsage.lastPaintBrushId && !it.hidden }
        BrushToolTipReuse.forSmudge(paint?.v5PresetJson).onSuccess {
            val chosen = requireNotNull(paint)
            activeBrush = chosen; selectedBrushId = chosen.id; tool = EditorTool.SMUDGE
            brushSize = savedBrushSize(chosen, chosen.defaultSize, EditorTool.SMUDGE)
            brushOpacity = savedBrushOpacity(chosen, chosen.defaultOpacity, EditorTool.SMUDGE)
            changeBrushUsage(brushUsage.borrowPaintTipForSmudge(chosen.id))
            onSettingsChange(settings.copy(persistentDrawingTool = EditorTool.SMUDGE,
                persistentBrushPresetId = chosen.id))
            syncCanvasInput()
        }.onFailure { Toast.makeText(context, it.message ?: "Tip cannot be used for blending", Toast.LENGTH_LONG).show() }
    }
    fun activateRememberedSmudge() {
        val borrowed = availableBrushes.firstOrNull { brushUsage.smudgeUsesPaintTip &&
            it.id == brushUsage.lastSmudgeBrushId && !it.hidden &&
            BrushToolTipReuse.forSmudge(it.v5PresetJson).isSuccess }
        if (borrowed != null) {
            activeBrush = borrowed; selectedBrushId = borrowed.id; tool = EditorTool.SMUDGE
            brushSize = savedBrushSize(borrowed, borrowed.defaultSize, EditorTool.SMUDGE)
            brushOpacity = savedBrushOpacity(borrowed, borrowed.defaultOpacity, EditorTool.SMUDGE)
            syncCanvasInput()
        } else {
            val normal = availableBrushes.firstOrNull { it.id == brushUsage.lastSmudgeBrushId && BrushRoleClassifier.isBlend(it) }
                ?: systemBrushCatalog().firstOrNull(BrushRoleClassifier::isBlend)
            normal?.let(::selectWorkspaceBrush)
        }
    }

    LaunchedEffect(settings.persistentBrushPresetId, brushes) {
        val (restored, restoredTool) = persistentBrushToRestore(activeBrush?.id, settings, availableBrushes, brushUsage)
            ?: return@LaunchedEffect
        activeBrush = restored
        selectedBrushId = restored.id
        tool = restoredTool
        brushSize = savedBrushSize(restored, restored.defaultSize, restoredTool)
        brushOpacity = savedBrushOpacity(restored, restored.defaultOpacity, restoredTool)
        syncCanvasInput(prepareAssets = true)
    }
    fun setLayersPanelOpen(open: Boolean, pageId: String? = null, toolbar: Boolean = true) {
        pageId?.let(::selectPageWithViewport)
        if (open) { panelState.show(EditorPanel.LAYERS, true); panelState.focus(EditorPanel.LAYERS) }
        else if (toolbar) panelState.hide(EditorPanel.LAYERS) else panelState.show(EditorPanel.LAYERS, false)
    }
    fun setManagedPanelVisible(panel: EditorPanel, open: Boolean) {
        when (panel) {
            EditorPanel.PAGES -> if (!pictureFile) {
                panelState.show(panel, open)
                if (open) panelState.focus(panel)
            }
            EditorPanel.BRUSHES -> setBrushPanelOpen(open, toolbar = false)
            EditorPanel.LAYERS -> setLayersPanelOpen(open, toolbar = false)
            else -> {
                panelState.show(panel, open)
                if (open) panelState.focus(panel)
                if (panel.ordinal >= EditorPanel.WHEEL.ordinal) {
                    if (panelState.layout.open.none { it.ordinal >= EditorPanel.WHEEL.ordinal }) {
                        colorPreview.clear()
                        canvasView?.inkColor = drawingInk
                        canvasView?.secondaryInkColor = backgroundColor
                    }
                }
            }
        }
    }
    /** A colour chip: shows the wheel for that colour; tapping the chip already being edited hides the wheel again. */
    fun colorChipTapped(secondary: Boolean) {
        if (panelState.shown(EditorPanel.WHEEL) && modes.editSecondaryColor == secondary) {
            if (EditorPanelLayouts.inCollapsedDock(panelState.layout, EditorPanel.WHEEL)) panelState.hide(EditorPanel.WHEEL)
            else setManagedPanelVisible(EditorPanel.WHEEL, false)
        } else { selectDrawingSlot(secondary); showColors() }
    }
    fun selectLayerContents(layerId: String, mode: app.inkloom.engine.v5.surface.MaskComposeMode) {
        exitCanvasNavigation()
        rememberSelectionReturnTarget()
        val ids = if (layerId == activeLayerId || layerId in secondaryLayers)
            secondaryLayers + activeLayerId + layerId else setOf(layerId)
        activeLayerId = layerId
        tool = EditorTool.SELECT
        syncCanvasInput()
        canvasView?.selectLayerContent(layerId)
        val contentIds = ids.flatMap { id ->
            val layer = selectedPage.layers.firstOrNull { it.id == id }
            if (layer?.role == LayerRole.FOLDER) selectedPage.layers.filter { LayerHierarchy.ancestors(selectedPage.layers, it).any { parent -> parent.id == id } }.map { it.id } else listOf(id)
        }.filterTo(linkedSetOf()) { id -> selectedPage.layers.any { it.id == id && it.isPaintSurfaceLayer() } }
        canvasView?.selectLayerContents(contentIds, mode)
        setLayersPanelOpen(false)
    }
    /**
     * Convert to selection layer: a new layer above the editing one holds the selection,
     * painted opaque in green at half layer opacity; the selection stays.
     */
    fun convertToSelectionLayer() {
        val view = canvasView ?: return
        if (!view.hasActiveSelection()) return
        val before = activeLayerId
        val names = selectedPage.layers.mapTo(hashSetOf()) { it.name }
        val name = generateSequence(1) { it + 1 }.map { settings.language.text("Selection $it", "选区 $it") }.first { it !in names }
        view.pendingLayerStyle = { it.copy(name = name, selectionLayer = true, opacity = app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences).selectionLayerOpacity.coerceIn(0f, 1f), expressionColor = null) }
        createLayer(folder = false)
        appearanceScope.launch {
            kotlinx.coroutines.withTimeoutOrNull(5_000) { while (activeLayerId == before) kotlinx.coroutines.delay(16) } ?: return@launch
            kotlinx.coroutines.withTimeoutOrNull(5_000) { while (view.selectionLayerTransferPending) kotlinx.coroutines.delay(16) }
            view.fillSelectionWith(SELECTION_LAYER_COLOR)
        }
    }

    /** Convert selection layer to selection: the editing selection layer's painted area becomes the selection; the layer stays. */
    fun convertSelectionLayerToSelection() {
        val layer = selectedPage.layers.firstOrNull { it.id == activeLayerId }
        if (layer?.selectionLayer != true) {
            Toast.makeText(context, settings.language.text("Choose a selection layer.", "请选择选区图层。"), Toast.LENGTH_SHORT).show()
            return
        }
        selectLayerContents(layer.id, app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE)
    }
    var openPanelsBeforeShortcut by remember { mutableStateOf(emptySet<EditorPanel>()) }
    var toolbarBeforeShortcut by remember { mutableStateOf(settings.showToolbar) }
    /**
     * Views › Show all / Hide all: every view opens in its saved place, or every view closes. A
     * Tab hide in effect ends here, with the toolbar it hid, so the next Tab starts afresh.
     */
    fun setAllManagedPanelsVisible(open: Boolean) {
        if (modes.panelsHiddenByShortcut) {
            modes.panelsHiddenByShortcut = false
            onSettingsChange(settings.copy(showToolbar = toolbarBeforeShortcut))
        }
        if (open) EditorPanel.entries.forEach { panelState.show(it, true) }
        else EditorPanel.entries.filter { it in panelState.layout.open }.forEach { setManagedPanelVisible(it, false) }
        // The bars go with them: hiding all leaves the bare canvas and the top bar, where Views brings them back.
        onSettingsChange(settings.copy(showToolbar = open, showToolOptions = open, showPanelRail = open))
    }
    LaunchedEffect(selectedPage.layers) {
        activeLayerId = app.inkloom.document.LayerEditingTarget.retainSelection(selectedPage.layers, activeLayerId)
    }
    fun selectLayerTarget(layerId: String) {
        secondaryLayers = emptySet()
        activeLayerId = layerId
        canvasView?.selectLayerContent(layerId)
    }
    /** The show previous / next cel and new cel, on the animation folder being drawn in. */
    fun runCelCommand(command: app.inkloom.document.CelCommand) {
        val names = app.inkloom.document.AnimationNames(settings.language.text("Animation", "动画"), settings.language.text("Cel", "赛璐"))
        var shown: String? = null
        val applied = applyPlainPageEdit { page -> app.inkloom.document.AnimationCelNavigation.run(page, activeLayerId, command, names, animationFolderId)?.also { shown = it.second }?.first }
        if (applied) shown?.let(::selectLayerTarget)
        else if (selectedPage.layers.none { it.animation != null }) Toast.makeText(context, settings.language.text("No animation folder", "没有动画文件夹"), Toast.LENGTH_SHORT).show()
    }
    fun syncRestoredPanelSettings(saved: app.inkloom.settings.NamedPanelLayout) {
        saved.toolRail?.let { onSettingsChange(it.applyTo(settings)) }
    }
    val workspaceLayoutExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(WorkspaceLayoutCodec.MIME_TYPE)) { uri ->
        if (uri != null) runCatching {
            val bytes = WorkspaceLayoutCodec.encode(panelState.backup(), ToolRailLayout.capture(settings))
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                ?: error("Unable to open the workspace layout destination")
            Toast.makeText(context, settings.language.text("Workspace layout saved.", "工作区布局已导出。"), Toast.LENGTH_LONG).show()
        }.onFailure { Toast.makeText(context, it.message ?: "Could not export workspace layout", Toast.LENGTH_LONG).show() }
    }
    val workspaceLayoutImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val imported = context.contentResolver.openInputStream(uri)?.use { WorkspaceLayoutCodec.decode(it).getOrThrow() }
                ?: error("Unable to open the workspace layout")
            val merged = WorkspaceLayoutCodec.mergeNamedLayouts(panelState.namedLayouts, imported.workspace.namedLayouts)
            val layout = imported.workspace.copy(namedLayouts = merged).also(PanelWorkspaceBackup::validate)
            panelState.restoreBackup(layout)
            syncRestoredPanelSettings(app.inkloom.settings.NamedPanelLayout("Imported", layout.layout, imported.toolRail))
            Toast.makeText(context, settings.language.text("Workspace layout restored.", "工作区布局已恢复。"), Toast.LENGTH_LONG).show()
        }.onFailure { Toast.makeText(context, it.message ?: "Could not import workspace layout", Toast.LENGTH_LONG).show() }
    }
    fun applyBuiltInWorkspace(workspace: BuiltInWorkspace) {
        overlays.workspaceMenu = false
        val paired = workspace == BuiltInWorkspace.PROCREATE || workspace == BuiltInWorkspace.TWO_COLUMN
        if (paired && switchArea == null && editorAreaWidthPx > 0f && editorAreaHeightPx > 0f) {
            switchArea = androidx.compose.ui.geometry.Size(editorAreaWidthPx, editorAreaHeightPx)
        }
        val saved = panelState.applyBuiltIn(workspace)
        switchedLayout = if (paired) panelState.layout else null
        syncRestoredPanelSettings(saved)
    }
    // Every editor opens in the default workspace; an install moves to it once, keeping its own layout by name.
    val previousLayoutName = tr("Previous layout", "之前的布局")
    LaunchedEffect(panelState) { panelState.adoptDefault(previousLayoutName, settings)?.let(::syncRestoredPanelSettings) }
    val allChangesSavedMessage = tr("All changes are saved.", "所有更改均已保存。")
    fun clipboard() = EditorClipboard(context, settings.language, canvasView, selectedPage, activeLayerId, selectedElementId,
        { selectedElementId = null }, { onElement(document.id, selectedPage.id, it) }, { onRemoveElement(document.id, selectedPage.id, it) },
        { runCelCommand(app.inkloom.document.CelCommand.NEW) })
    AnimationCelPasteEffect(activeLayerId, canvasView) { clipboard().paste(it, ontoNewCel = true) }
    val colorsDescription = tr("Colors", "颜色")
    val switchNoteDescription = tr("Switch notebook", "切换笔记")
    // While the panel rail's grip is dragged: how far, in px, and the width of the body it moves across.
    var panelRailDrag by remember { mutableStateOf<Float?>(null) }
    var editorBodyWidth by remember { mutableIntStateOf(0) }
    fun panelRailLandsLeft(): Boolean {
        val moved = panelRailDrag ?: 0f
        val half = editorBodyWidth / 2f
        return if (settings.panelRailLeft) moved < half else moved < -half
    }
    // The right panel rail: panel buttons top, colours and settings at the foot. Each control has one place.
    val moveRailDescription = tr("Move panel rail", "移动面板栏")
    val panelRail: @Composable () -> Unit = {
        Row(Modifier.fillMaxHeight().zIndex(if (panelRailDrag != null) 50f else 0f)
            .graphicsLayer { translationX = panelRailDrag ?: 0f }) {
        if (!settings.panelRailLeft) VerticalDivider(color = OutlineSoft)
        Column(Modifier.fillMaxHeight().width(52.dp).background(Paper).padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // The grip drags the rail to the other side of the canvas.
                    Box(Modifier.fillMaxWidth().height(20.dp).semantics { contentDescription = moveRailDescription }
                        .pointerInput(panelState.layout.locked, settings.panelRailLeft) {
                            if (!panelState.layout.locked) detectDragGestures(
                                onDragStart = { panelRailDrag = 0f },
                                onDragEnd = {
                                    val left = panelRailLandsLeft()
                                    panelRailDrag = null
                                    if (left != settings.panelRailLeft) onSettingsChange(settings.copy(panelRailLeft = left))
                                },
                                onDragCancel = { panelRailDrag = null },
                            ) { change, amount -> change.consume(); panelRailDrag = (panelRailDrag ?: 0f) + amount.x }
                        }, contentAlignment = Alignment.Center) {
                        Icon(InkloomIcons.More, null, Modifier.size(16.dp), tint = MutedInk)
                    }
                    ProcreateTopButton(InkloomIcons.Brushes, tr("Brushes", "笔刷"), selected = tool == EditorTool.PEN, onClick = {
                        exitCanvasNavigation()
                        val alreadySelected = tool == EditorTool.PEN
                        if ((alreadySelected || tool == EditorTool.LIQUIFY) && activeBrush != null) {
                            // Opening the library is not a brush selection. Keep the live masters.
                            toggleBrushPanel()
                            return@ProcreateTopButton
                        }
                        tool = EditorTool.PEN
                        val paintBrushes = availableBrushes.filter { !it.hidden && it.toolBinding.isSupported &&
                            BrushRoleClassifier.editorTool(it) in setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER) }
                        val remembered = activeBrush?.takeIf { active -> paintBrushes.any { it.id == active.id } }
                            ?: paintBrushes.firstOrNull { it.id == brushUsage.lastPaintBrushId }
                            ?: paintBrushes.maxByOrNull(ImportedBrush::lastUsedAt)
                        activeBrush = remembered
                        selectedBrushId = remembered?.id
                        brushSize = savedBrushSize(remembered, remembered?.defaultSize ?: settings.penSize, EditorTool.PEN)
                        brushOpacity = savedBrushOpacity(remembered, remembered?.defaultOpacity ?: settings.penOpacity, EditorTool.PEN)
                        remembered?.let { selected ->
                            changeBrushUsage(brushUsage.used(selected.id, eraser = false))
                            onSettingsChange(settings.copy(persistentDrawingTool = EditorTool.PEN, persistentBrushPresetId = selected.id))
                        }
                        syncCanvasInput(prepareAssets = remembered != null)
                        if (alreadySelected || EditorPanel.BRUSHES !in panelState.layout.open) toggleBrushPanel()
                    })
                    ProcreateTopButton(InkloomIcons.Layers, tr("Layers", "图层"), selected = layersOpen, onClick = {
                        setLayersPanelOpen(!panelState.isActive(EditorPanel.LAYERS))
                    })
                    if (!pictureFile) ProcreateTopButton(
                        InkloomIcons.Pages,
                        tr("Toggle pages", "显示或隐藏页面栏"),
                        selected = panelState.shown(EditorPanel.PAGES),
                        onClick = {
                            if (panelState.shown(EditorPanel.PAGES)) panelState.hide(EditorPanel.PAGES)
                            else { panelState.show(EditorPanel.PAGES, true); panelState.focus(EditorPanel.PAGES) }
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    ProcreateTopButton(InkloomIcons.Swap, tr("Quick swap foreground and background colors", "快捷交换前景色和背景色"),
                        onClick = ::swapDrawingColors)
                    Box {
                        Box(Modifier.size(44.dp).semantics { contentDescription = colorsDescription }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(32.dp)) {
                                Box(
                                    Modifier.align(Alignment.TopEnd).size(21.dp).clip(CircleShape).background(Color(backgroundColor)).border(1.5.dp, if (colorPanelOpen && modes.editSecondaryColor) Ink else OutlineSoft, CircleShape).clickable { colorChipTapped(secondary = true) },
                                )
                                Box(
                                    Modifier.align(Alignment.BottomStart).size(23.dp).clip(CircleShape)
                                        .then(if (transparentDrawing) Modifier.layerCheckerboard() else Modifier.background(Color(mainColor))).border(2.dp, if (colorPanelOpen && !modes.editSecondaryColor) Ink else OutlineSoft, CircleShape).combinedClickable(
                                        onClick = { colorChipTapped(secondary = false) },
                                        onLongClick = { editorHostView.startDragAndDrop(ClipData.newPlainText("Inkloom color", mainColor.toUInt().toString()), ColorDropDragShadow(mainColor), CanvasColorDrop(mainColor), 0) },
                                    ),
                                )
                            }
                        }

                    }
            ProcreateTopButton(InkloomIcons.Actions, tr("Settings", "设置"), onClick = onSettings)
        }
        if (settings.panelRailLeft) VerticalDivider(color = OutlineSoft)
        }
    }
    // Offered after a fill: keep filling with the same colour, from the header or the view bar.
    @Composable fun ContinueFillChip(fillColor: Int) =
        AssistChip(
            onClick = {
                if (modes.continueFilling) stopContinueFilling() else {
                    modes.continueFilling = true
                    continueFillStartedWithTool = tool
                    canvasView?.setContinueFilling(true, fillColor)
                }
            },
            label = { Text(if (modes.continueFilling) tr("Done filling", "完成填充") else tr("Continue filling", "继续填充"), fontSize = 10.sp) },
            leadingIcon = { Icon(if (modes.continueFilling) InkloomIcons.Check else InkloomIcons.Fill, null, Modifier.size(16.dp)) },
            modifier = Modifier.height(32.dp),
        )
    // The compact style shows back and Actions in the view bar instead of this header, while the bar is open.
    val compactHeader = panelState.layout.compact && EditorPanel.VIEW_BAR in panelState.layout.open
    val workspaceSwitch: @Composable () -> Unit = {
        val simple = app.inkloom.settings.WorkspaceCarry.isBuiltIn(panelState.currentWorkspace, BuiltInWorkspace.PROCREATE)
        val label = if (simple) tr("Professional", "专业") else tr("Simple", "简洁")
        val action = if (simple) tr("Switch to professional", "切换到专业布局") else tr("Switch to simple", "切换到简洁布局")
        Row(Modifier.clickable(enabled = !panelState.layout.locked) {
            panelState.popup = null
            panelState.penPopup = null
            panelState.expandedDock = null
            applyBuiltInWorkspace(if (simple) BuiltInWorkspace.TWO_COLUMN else BuiltInWorkspace.PROCREATE)
        }.semantics { contentDescription = action }.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(InkloomIcons.Workspace, null, Modifier.size(16.dp), tint = Ink)
            Text(label, fontSize = 12.sp, color = Ink, maxLines = 1)
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (!pictureFile) NotebookBrushBar(settings.quickAccess, availableBrushes, activeBrush?.id,
            enabled = selectionTransformState == null, onSelect = ::selectWorkspaceBrush,
            onChange = { onSettingsChange(settings.copy(quickAccess = it)) },
            onImport = { onImportBrushes(null) })
        if (!compactHeader) BoxWithConstraints(Modifier.height(52.dp).fillMaxWidth().background(Paper).padding(horizontal = 10.dp)) {
            // Narrow windows and large fonts: the title yields first, the command row scrolls, and
            // Actions stays reachable at the end instead of being pushed off-screen.
            val titleMaxWidth = minOf(180.dp, maxWidth * .18f)
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                ProcreateTopButton(InkloomIcons.Back, tr("Gallery", "图库"), onClick = onBack)
                if (!panelState.layout.compact) workspaceSwitch()
                Box {
                    Text(
                        document.title,
                        Modifier.widthIn(max = titleMaxWidth).clip(RoundedCornerShape(6.dp))
                            .clickable { overlays.notebookSwitcherOpen = true }
                            .semantics { contentDescription = switchNoteDescription }.padding(horizontal = 8.dp, vertical = 10.dp),
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, fontSize = 12.sp, color = MutedInk,
                    )
                    DropdownMenu(expanded = overlays.notebookSwitcherOpen, onDismissRequest = { overlays.notebookSwitcherOpen = false },
                        modifier = Modifier.width(320.dp).heightIn(max = 440.dp)) {
                        Text(tr("Switch notebook", "切换笔记"), Modifier.padding(16.dp), color = MutedInk)
                        documents.filter { it.trashedAt == null }.sortedByDescending { it.updatedAt }.forEach { note ->
                            StudioMenuItem(
                                text = { Column { Text(note.title, maxLines = 2); Text(pageCount(note.pages.size), fontSize = 11.sp, color = MutedInk) } },
                                leadingIcon = { if (note.id == document.id) Icon(InkloomIcons.Check, null) },
                                onClick = {
                                    overlays.notebookSwitcherOpen = false
                                    if (note.id != document.id) onOpenNotebook(note.id)
                                },
                            )
                        }
                    }
                }
                // Filling the remaining width (rather than wrapping) lets the spacer below push the brush,
                // layer and color group to the right edge; narrower windows scroll the row instead.
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    ProcreateTopButton(InkloomIcons.Undo, tr("Undo", "撤销"), onClick = { canvasView?.undo() })
                    ProcreateTopButton(InkloomIcons.Redo, tr("Redo", "重做"), onClick = { canvasView?.redo() })
                    ProcreateTopButton(InkloomIcons.Lasso, tr("Selection", "选择"),
                        selected = tool == EditorTool.SELECT || selectionActive,
                        onClick = {
                            if (tool == EditorTool.SELECT || selectionActive) finishSelectionTool(deselect = true)
                            else {
                                exitCanvasNavigation(); rememberSelectionReturnTarget()
                                tool = EditorTool.SELECT
                                onSettingsChange(settings.copy(selectionMode = SelectionMode.ADD))
                                syncCanvasInput()
                            }
                        },
                        onLongClick = {
                            exitCanvasNavigation(); rememberSelectionReturnTarget()
                            tool = EditorTool.SELECT; syncCanvasInput()
                            canvasView?.reselect()
                        })
                    if (selectionActive || selectionTransformState != null || tool == EditorTool.SELECT) {
                        ProcreateTopButton(InkloomIcons.Navigate, tr("Transform selection", "变换选区"),
                            selected = selectionTransformState != null, onClick = {
                                exitCanvasNavigation()
                                if (selectionTransformState != null) canvasView?.finishSelectionTransform(apply = true)
                                else {
                                    rememberSelectionReturnTarget()
                                    selectedElementId = null
                                    tool = EditorTool.SELECT
                                    canvasView?.enterFreeTransform()
                                }
                            })
                    } else {
                        ProcreateTopButton(InkloomIcons.Move, tr("Move canvas", "移动画布"), selected = modes.handToolEnabled, onClick = { modes.handToolEnabled = !modes.handToolEnabled; modes.rotateToolEnabled = false })
                    }
                    Spacer(Modifier.weight(1f))
                    offeredContinueFillColor?.let { ContinueFillChip(it) }
                }
                ProcreateTopButton(InkloomIcons.More, tr("Actions", "操作"),
                    selected = overlays.workspaceMenu, onClick = { overlays.workspaceMenu = true })
            }
        }

        // Rotates or flips the whole canvas, from its dialog or a command.
        fun changeCanvasOrientation(change: app.inkloom.document.CanvasOrientationChange, onDone: () -> Unit = {}) {
            canvasView?.let { view -> applyCanvasOrientation(appearanceScope, view, { currentAppearancePage }, maskAssets, change,
                apply = { edit, undo ->
                    // An infinite page flips round its middle; the view follows so the drawing turns over where it is.
                    val from = if (undo) edit.after else edit.before
                    val content = if (from.infinite && change.flip != null) infiniteContent(from) else null
                    onApplyCanvasOrientation(document.id, edit.before.id, edit, change.clockwiseQuarterTurns, undo).also { applied ->
                        if (applied && content != null) {
                            val box = pageFitSize(from).width
                            val dx = if (change.flip == app.inkloom.document.CanvasFlip.HORIZONTAL) from.width - (content.left + content.right) else 0f
                            val dy = if (change.flip == app.inkloom.document.CanvasFlip.VERTICAL) from.height - (content.top + content.bottom) else 0f
                            applyViewportNow(InfiniteCanvas.keepOnScreen(ViewportState(zoom, panX, panY, viewRotation, viewMirrored, viewFlippedVertically),
                                from.width, from.height, box, from.width, from.height, box, dx, dy))
                        }
                    }
                },
                setBusy = { modes.canvasSizeBusy = it }) { onDone(); if (change.flip == null) fitPage() } }
        }

        // The Actions menu and page dialogs compile into their own method (see editorDialogs).
        val actionDialogs: @Composable () -> Unit = {
            val documentTools = LocalEditorBridge.current?.documentTools
            if (overlays.workspaceMenu) EditorActionsDialog(settings.language, commandSection, { commandSection = it }, { overlays.workspaceMenu = false }) {
                when (commandSection) {
                    0 -> {
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("Search this notebook", "搜索当前笔记")) }, leadingIcon = { Icon(InkloomIcons.Search, null) }, onClick = { overlays.workspaceMenu = false; overlays.searchOpen = true })
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("Add PDF or image pages", "追加 PDF／图片页面")) }, leadingIcon = { Icon(InkloomIcons.OpenFile, null) }, onClick = { overlays.workspaceMenu = false; onAppendPageFiles(document.id) })
                        StudioMenuItem(text = { Text(tr("Materials…", "素材…")) }, leadingIcon = { Icon(InkloomIcons.Subview, null) }, onClick = { overlays.workspaceMenu = false; onOpenMaterials(activeLayerId) })
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("3D book preview…", "3D 书本预览…")) }, leadingIcon = { Icon(InkloomIcons.Book, null) }, onClick = { overlays.workspaceMenu = false; onBookPreview() })
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("Story editor…", "故事编辑器…")) }, leadingIcon = { Icon(InkloomIcons.Text, null) },
                            onClick = { overlays.workspaceMenu = false; documentTools?.storyDocumentId = document.id })
                        StudioMenuItem(text = { Text(tr("Timelapse…", "延时录像…")) }, leadingIcon = { Icon(InkloomIcons.Film, null) },
                            onClick = { overlays.workspaceMenu = false; documentTools?.timelapseDocumentId = document.id })
                    StudioMenuItem(text = { Text(tr("Place file object…", "置入文件对象…")) }, leadingIcon = { Icon(InkloomIcons.Image, null) }, onClick = { overlays.workspaceMenu = false; onPlaceFileObject() })
                        StudioMenuItem(text = { Text(tr("Update file objects", "更新文件对象")) }, leadingIcon = { Icon(InkloomIcons.Rotate, null) }, onClick = { overlays.workspaceMenu = false; onUpdateFileObjects() })
                        StudioMenuItem(text = { Text(tr("Paste as file object", "作为文件对象粘贴")) }, onClick = { overlays.workspaceMenu = false; FilesPrintState.request(FilesPrintCommands.PASTE_FILE_OBJECT) })
                        StudioMenuItem(text = { Text(tr("Pattern from image…", "从图像创建图案…")) }, onClick = { overlays.workspaceMenu = false; FilesPrintState.request(FilesPrintCommands.PATTERN_FROM_IMAGE) })
                        if (!pictureFile) StudioMenuItem(text = { Text(if (selectedPage.bookmarked) tr("Remove page bookmark", "取消本页书签") else tr("Bookmark this page", "收藏本页")) }, leadingIcon = { Icon(if (selectedPage.bookmarked) InkloomIcons.BookmarkSet else InkloomIcons.Bookmark, null) }, onClick = { overlays.workspaceMenu = false; onToggleBookmark(document.id, selectedPage.id) })
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("Bookmarks", "书签")) }, leadingIcon = { Icon(InkloomIcons.Bookmark, null) }, onClick = { overlays.workspaceMenu = false; overlays.bookmarksOpen = true })
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("Page outline", "页面大纲")) }, leadingIcon = { Icon(InkloomIcons.Subtools, null) }, onClick = { overlays.workspaceMenu = false; overlays.outlineOpen = true })

                    }
                    1 -> {
                        StudioMenuItem(text = { Text(tr("Image filter…", "图像滤镜…")) },
                            leadingIcon = { Icon(InkloomIcons.Properties, null) },
                            onClick = { overlays.workspaceMenu = false; rasterFilterInitialKind = 0; rasterFilterDialogOpen = true })
                        StudioMenuItem(text = { Text(tr("Obtain screen color", "屏幕取色")) }, leadingIcon = { Icon(InkloomIcons.Eyedropper, null) },
                            onClick = { overlays.workspaceMenu = false; overlays.screenColorPickOpen = true })
                        StudioMenuItem(text = { Text(tr("Obtain screen color from other apps…", "从其他应用屏幕取色…")) },
                            onClick = { overlays.workspaceMenu = false; overlays.externalScreenColorOpen = true })
                        SmartToolMenuItems(overlays, settings.language); AlignDistributeMenuItems(commandHost.registry, settings.language) { overlays.workspaceMenu = false }
                        // Smart smoothing, Shading assist, Colorize and Remove tones, as the Edit menu lists them.
                        StudioMenuItem(text = { Text(tr("Flats", "一键平涂")) },
                            onClick = { overlays.workspaceMenu = false; overlays.flatsRequested = true })
                        StudioMenuItem(text = { Text(tr("Line color", "线稿融色")) },
                            onClick = { overlays.workspaceMenu = false; overlays.lineColorRequested = true })
                        StudioMenuItem(text = { Text(tr("Gap check", "缺口检查")) },
                            onClick = {
                                overlays.workspaceMenu = false
                                canvasView?.let { view -> runGapCheck(appearanceScope, view, context, settings.language) }
                            })
                        StudioMenuItem(text = { Text(tr("Tonal correction…", "色调补偿…")) },
                            onClick = { overlays.workspaceMenu = false; rasterFilterInitialKind = app.inkloom.settings.RasterFilterPreset.FIRST_TONAL_KIND; rasterFilterDialogOpen = true })
                        StudioMenuItem(text = { Text(tr("Fit page", "适合页面")) }, leadingIcon = { Icon(InkloomIcons.Target, null) }, onClick = { overlays.workspaceMenu = false; fitPage() })
                        StudioMenuItem(text = { Text(tr("Actual size", "实际大小")) }, onClick = { overlays.workspaceMenu = false; actualSize() })
                        StudioMenuItem(text = { Text(tr("Fit width", "适合宽度")) }, onClick = { overlays.workspaceMenu = false; fitWidth() })
                        StudioMenuItem(text = { Text(tr("Reset rotation", "重置旋转")) }, onClick = { overlays.workspaceMenu = false; resetViewRotation() })
                        StudioMenuItem(text = { Text(tr("Flip view horizontally", "水平翻转视图")) },
                            leadingIcon = { Icon(if (viewMirrored) InkloomIcons.CheckBox else InkloomIcons.Square, null) },
                            onClick = { overlays.workspaceMenu = false; viewMirrored = !viewMirrored })
                        StudioMenuItem(text = { Text(tr("Flip view vertically", "垂直翻转视图")) },
                            leadingIcon = { Icon(if (viewFlippedVertically) InkloomIcons.CheckBox else InkloomIcons.Square, null) },
                            onClick = { overlays.workspaceMenu = false; viewFlippedVertically = !viewFlippedVertically })
                        if (!pictureFile && !document.webtoon) StudioMenuItem(text = { Text(tr("Continuous pages", "连续页面")) },
                            leadingIcon = { Icon(if (settings.continuousPages) InkloomIcons.CheckBox else InkloomIcons.Square, null) },
                            onClick = {
                                overlays.workspaceMenu = false
                                // The strip is vertical, so it starts unrotated with the current page centred.
                                onSettingsChange(settings.copy(continuousPages = !settings.continuousPages))
                                applyViewport(ViewportState(zoom, panX, 0f, 0f))
                            })
                        HorizontalDivider()
                        StudioMenuItem(text = { Text(tr("Color management", "色彩管理")) }, onClick = { overlays.workspaceMenu=false;overlays.colorManagementOpen=true })
                        StudioMenuItem(text = { Text(tr("Canvas properties…", "画布属性…")) }, onClick = { overlays.workspaceMenu = false; overlays.canvasSizeOpen = true })
                        StudioMenuItem(text = { Text(tr("Resize canvas by dragging", "拖动改画布大小")) }, onClick = { overlays.workspaceMenu = false; openCanvasFrame() })
                        StudioMenuItem(text = { Text(tr("Rotate or flip canvas…", "旋转／翻转画布…")) }, onClick = { overlays.workspaceMenu = false; overlays.canvasOrientationOpen = true })
                        StudioMenuItem(text = { Text(tr("Fit canvas to selection", "画布适配选区")) }, onClick = {
                            overlays.workspaceMenu = false; fitCanvasToSelection(canvasView, context, settings.language, appearanceScope, { currentAppearancePage }, maskAssets,
                                { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }, ::fitPage)
                        })
                        StudioMenuItem(text = { Text(tr("History", "历史记录")) }, leadingIcon = { Icon(InkloomIcons.History, null) },
                            onClick = { overlays.workspaceMenu = false; setManagedPanelVisible(EditorPanel.HISTORY, true) })
                        StudioMenuItem(text = { Text(tr("Clear undo history…", "清除历史记录…")) }, onClick = { overlays.workspaceMenu = false; overlays.clearHistoryOpen = true })

                    }
                    2 -> {
                        listOf(
                            Triple(EditorTool.EYEDROPPER, InkloomIcons.Eyedropper, tr("Eyedropper", "吸管")),
                            Triple(EditorTool.FILL, InkloomIcons.Fill, tr("Fill", "填充")),
                            Triple(EditorTool.GRADIENT, InkloomIcons.Gradient, tr("Gradient", "渐变")),
                            Triple(EditorTool.SMUDGE, InkloomIcons.Drop, tr("Blend", "混色")),
                            Triple(EditorTool.LIQUIFY, InkloomIcons.Liquify, tr("Liquify", "液化")),
                            Triple(EditorTool.CORRECT_LINE, InkloomIcons.Timeline, tr("Correct line", "线条修正")),
                            Triple(EditorTool.RULER, InkloomIcons.Ruler, tr("Ruler", "尺规")),
                            Triple(EditorTool.FRAME, InkloomIcons.Workspace, tr("Frame border", "分格")),
                            Triple(EditorTool.SHAPE, InkloomIcons.Shape, tr("Shape", "形状")),
                            Triple(EditorTool.TEXT, InkloomIcons.Text, tr("Text", "文字")),
                            Triple(EditorTool.NOTE, InkloomIcons.Note, tr("Note", "便笺")),
                            Triple(EditorTool.LINK, InkloomIcons.Link, tr("Link", "链接")),
                            Triple(EditorTool.IMAGE, InkloomIcons.Image, tr("Image", "图片")),
                            Triple(EditorTool.LASER, InkloomIcons.Target, tr("Laser pointer", "激光笔")),
                        ).let { tools ->
                            EditorToolActionGrid(tools) { chosen ->
                                overlays.workspaceMenu = false
                                exitCanvasNavigation()
                                tool = chosen
                                canvasView?.tool = chosen
                                when (chosen) {
                                    EditorTool.TEXT -> { insertText = ""; overlays.textInsertOpen = true }
                                    EditorTool.NOTE -> { insertText = ""; overlays.stickyInsertOpen = true }
                                    EditorTool.LINK -> { insertLinkTitle = ""; insertLinkUrl = ""; overlays.linkInsertOpen = true }
                                    EditorTool.IMAGE -> { overlays.imageInsertOpen = true; tool = EditorTool.SELECT; canvasView?.tool = EditorTool.SELECT }
                                    EditorTool.SMUDGE -> activateRememberedSmudge()
                                    EditorTool.LIQUIFY -> systemBrushCatalog().firstOrNull(BrushRoleClassifier::isLiquify)?.let(::selectWorkspaceBrush)
                                    else -> Unit
                                }
                                syncCanvasInput(prepareAssets = activeBrush != null)
                            }
                        }
                        StudioMenuItem(text = { Text(tr("Blend with current brush tip", "用当前笔尖混色")) },
                            leadingIcon = { Icon(InkloomIcons.Drop, null) }, onClick = {
                                overlays.workspaceMenu = false
                                borrowCurrentTipForSmudge()
                            })
                        StudioMenuItem(text = { Text(tr("Auto actions…", "自动动作…")) }, leadingIcon = { Icon(InkloomIcons.Actions, null) },
                            onClick = { overlays.workspaceMenu = false; commandHost.autoActionsOpen = true })
                        HorizontalDivider()

                    }
                    3 -> {
                        StudioMenuItem(
                            text = { Text(tr(if (settings.rulerEnabled) "Hide ruler" else "Show ruler", if (settings.rulerEnabled) "隐藏直尺" else "显示直尺")) },
                            leadingIcon = { Icon(InkloomIcons.Ruler, null) },
                            trailingIcon = { if (settings.rulerEnabled) Icon(InkloomIcons.Check, null) },
                            onClick = { overlays.workspaceMenu = false; onSettingsChange(settings.copy(rulerEnabled = !settings.rulerEnabled)) },
                        )
                        StudioMenuItem(
                            text = { Text(tr("Modifier key", "修饰键")) },
                            leadingIcon = { Icon(settings.modifierKeyAssignment.icon(), null) },
                            trailingIcon = { if (settings.modifierKey) Icon(InkloomIcons.Check, null) },
                            onClick = { overlays.workspaceMenu = false; onSettingsChange(settings.copy(modifierKey = !settings.modifierKey)) },
                        )
                        if (document != null && document.kind != app.inkloom.document.DocumentKind.PIXEL) ComicGuideMenuItems(document.comic,
                            onToggleGuides = { setup -> overlays.workspaceMenu = false; onSetComicSetup(document.id, setup.copy(showGuides = !setup.showGuides)) },
                            onPageSetup = { overlays.workspaceMenu = false; overlays.pageSetupOpen = true })
                        if (document?.kind == app.inkloom.document.DocumentKind.PIXEL) StudioMenuItem(
                            text = { Text(tr("Pixel grid", "像素网格")) },
                            leadingIcon = { Icon(InkloomIcons.GridDense, null) },
                            trailingIcon = { if (settings.pixelGrid) Icon(InkloomIcons.Check, null) },
                            onClick = { overlays.workspaceMenu = false; onSettingsChange(settings.copy(pixelGrid = !settings.pixelGrid)) },
                        )
                        if (document?.kind == app.inkloom.document.DocumentKind.PIXEL) StudioMenuItem(
                            text = { Text(tr("Wrap around edges", "边缘环绕绘制")) },
                            leadingIcon = { Icon(InkloomIcons.Swap, null) },
                            trailingIcon = { if (settings.pixelWrap) Icon(InkloomIcons.Check, null) },
                            onClick = { overlays.workspaceMenu = false; onSettingsChange(settings.copy(pixelWrap = !settings.pixelWrap)) },
                        )
                        // Each tap moves to the next grid: tiles of 8, 16, 32, then isometric 16 and 32, then none.
                        if (document?.kind == app.inkloom.document.DocumentKind.PIXEL) StudioMenuItem(
                            text = { Text(tr("Guide grid", "参考网格")) },
                            leadingIcon = { Icon(InkloomIcons.GridLines, null) },
                            trailingIcon = { Text(settings.pixelGuideGrid.label, fontSize = 12.sp, color = MutedInk) },
                            onClick = { onSettingsChange(settings.copy(pixelGuideGrid = settings.pixelGuideGrid.next)) },
                        )
                        // On a tile grid: painting one tile paints its identical copies too.
                        if (document?.kind == app.inkloom.document.DocumentKind.PIXEL && settings.pixelGuideGrid.size > 0 && !settings.pixelGuideGrid.iso) StudioMenuItem(
                            text = { Text(tr("Linked tiles", "联动图块")) },
                            leadingIcon = { Icon(InkloomIcons.Link, null) },
                            trailingIcon = { if (settings.pixelLinkedTiles) Icon(InkloomIcons.Check, null) },
                            onClick = { overlays.workspaceMenu = false; onSettingsChange(settings.copy(pixelLinkedTiles = !settings.pixelLinkedTiles)) },
                        )
                        if (document?.kind == app.inkloom.document.DocumentKind.PIXEL && settings.pixelGuideGrid.size > 0 && !settings.pixelGuideGrid.iso) StudioMenuItem(
                            text = { Text(tr("Tileset…", "图块集…")) },
                            leadingIcon = { Icon(InkloomIcons.Grid, null) },
                            onClick = {
                                overlays.workspaceMenu = false
                                // Opening syncs the tileset with the layer's tiles at the grid's tile size.
                                canvasView?.activeLayerPixels()?.let { (pixels, w, h) ->
                                    val size = settings.pixelGuideGrid.size
                                    val base = selectedPage.tileset?.takeIf { it.size == size } ?: app.inkloom.document.PageTileset(size)
                                    val synced = app.inkloom.pixel.Tilesets.sync(base, pixels, w, h)
                                    if (synced != selectedPage.tileset) applyPlainPageEdit { it.copy(tileset = synced) }
                                }
                                tilesetRefresh++; tilesetOpen = true
                            },
                        )
                        // The pixel shape exports stretch to: square, wide (2:1), tall (1:2).
                        if (document?.kind == app.inkloom.document.DocumentKind.PIXEL) StudioMenuItem(
                            text = { Text(tr("Pixel shape", "像素形状")) },
                            leadingIcon = { Icon(InkloomIcons.Square, null) },
                            trailingIcon = { Text(when { selectedPage.pixelAspect >= 2f -> "2:1"; selectedPage.pixelAspect <= .5f -> "1:2"; else -> "1:1" }, fontSize = 12.sp, color = MutedInk) },
                            onClick = { applyPlainPageEdit { page -> page.copy(pixelAspect = when { page.pixelAspect >= 2f -> .5f; page.pixelAspect <= .5f -> 1f; else -> 2f }) } },
                        )
                        ViewSnapMenuItems(settings, onSettingsChange, settings.language, onPageSetup = { overlays.pageSetupOpen = true }, display = viewDisplay) { overlays.workspaceMenu = false }
                        StudioMenuItem(
                            text = { Text(tr(if (settings.alignmentGuidesEnabled) "Hide alignment guides" else "Show alignment guides", if (settings.alignmentGuidesEnabled) "隐藏对齐参考线" else "显示对齐参考线")) },
                            leadingIcon = { Icon(InkloomIcons.AlignCenter, null) },
                            trailingIcon = { if (settings.alignmentGuidesEnabled) Icon(InkloomIcons.Check, null) },
                            onClick = { overlays.workspaceMenu = false; onSettingsChange(settings.copy(alignmentGuidesEnabled = !settings.alignmentGuidesEnabled)) },
                        )
                        HorizontalDivider()
                        SpecialRulerMenuItems(settings.language) { mode -> overlays.workspaceMenu = false; canvasView?.addSpecialRuler(mode) }

                    }
                    4 -> {
                        // The default Rails layout, then the layouts painters know from other apps.
                        listOf(BuiltInWorkspace.STUDIO, BuiltInWorkspace.TWO_COLUMN, BuiltInWorkspace.PHOTOSHOP, BuiltInWorkspace.PROCREATE,
                            BuiltInWorkspace.PAINTING, BuiltInWorkspace.READING).forEach { workspace ->
                            StudioMenuItem(text = { Text(builtInWorkspaceName(workspace, settings.language)) }, onClick = { applyBuiltInWorkspace(workspace) })
                        }
                        HorizontalDivider(color = OutlineSoft)
                        StudioMenuItem(
                            text = { Text(tr("Views…", "视图…")) },
                            leadingIcon = { Icon(InkloomIcons.Workspace, null) },
                            onClick = { overlays.workspaceMenu = false; overlays.viewManagerOpen = true },
                        )
                        HorizontalDivider()
                        StudioMenuItem(
                            text = { Text(if (panelState.layout.locked) tr("Unlock layout", "解锁布局") else tr("Lock layout", "锁定布局")) },
                            leadingIcon = { Icon(if (panelState.layout.locked) InkloomIcons.Lock else InkloomIcons.LockOpen, null) },
                            onClick = { overlays.workspaceMenu = false; panelState.commit(panelState.layout.copy(locked = !panelState.layout.locked)) },
                        )
                        StudioMenuItem(text = { Text(tr("Fix the width of palette dock", "固定面板停靠区宽度")) }, leadingIcon = { if (panelState.layout.dockWidthFixed) Icon(InkloomIcons.Check, null) }, onClick = { overlays.workspaceMenu = false; panelState.commit(panelState.layout.copy(dockWidthFixed = !panelState.layout.dockWidthFixed)) })
                        StudioMenuItem(text = { Text(tr("Save panel layout…", "保存面板布局…")) },
                            leadingIcon = { Icon(InkloomIcons.Save, null) }, onClick = {
                                overlays.workspaceMenu = false; renamingPanelLayout = null; panelLayoutName = ""; overlays.savePanelLayoutOpen = true
                            })
                        StudioMenuItem(text = { Text(tr("Export workspace layout…", "导出工作区布局…")) },
                            onClick = { overlays.workspaceMenu = false; workspaceLayoutExportPicker.launch("Inkloom-workspace.${WorkspaceLayoutCodec.FILE_EXTENSION}") })
                        StudioMenuItem(text = { Text(tr("Import workspace layout…", "导入工作区布局…")) },
                            onClick = { overlays.workspaceMenu = false; workspaceLayoutImportPicker.launch(arrayOf(WorkspaceLayoutCodec.MIME_TYPE, "text/plain", "application/octet-stream")) })
                        StudioMenuItem(text = { Text(tr("Register workspace as material…", "将工作区登记为素材…")) }, onClick = { overlays.workspaceMenu = false; FilesPrintState.request(FilesPrintCommands.REGISTER_WORKSPACE_MATERIAL) })
                        StudioMenuItem(text = { Text(tr("Item Bank", "素材库")) }, onClick = { overlays.workspaceMenu = false; FilesPrintState.request(FilesPrintCommands.ITEM_BANK) })
                        // Reload workspace is greyed out once the workspace in use has been deleted.
                        if (panelState.currentWorkspace != null) StudioMenuItem(text = { Text(tr("Reload workspace", "重新载入工作区")) },
                            leadingIcon = { Icon(InkloomIcons.Reset, null) },
                            enabled = app.inkloom.settings.WorkspaceCarry.reloadTarget(panelState.currentWorkspace, panelState.namedLayouts) != null,
                            onClick = { overlays.workspaceMenu = false; panelState.reload()?.let(::syncRestoredPanelSettings) })
                        panelState.namedLayouts.entries.forEach { saved ->
                            StudioMenuItem(text = { Text(saved.name) },
                                leadingIcon = { Icon(InkloomIcons.Workspace, null) }, onClick = {
                                    overlays.workspaceMenu = false
                                    panelState.restoreNamedLayout(saved.name)?.let(::syncRestoredPanelSettings)
                                })
                        }
                        if (panelState.namedLayouts.entries.isNotEmpty()) StudioMenuItem(
                            text = { Text(tr("Manage panel layouts…", "管理面板布局…")) },
                            onClick = { overlays.workspaceMenu = false; overlays.managePanelLayoutsOpen = true },
                        )

                    }
                    5 -> {
                        val shell = LocalEditorBridge.current?.shell
                        StudioMenuItem(text = { Text(tr("New from clipboard", "从剪贴板新建")) }, leadingIcon = { Icon(InkloomIcons.Clipboard, null) },
                            onClick = { overlays.workspaceMenu = false; shell?.newFromClipboard?.invoke() })
                        HorizontalDivider(color = OutlineSoft)
                        // Share sends straight to another app; Export saves a file where the user chooses.
                        StudioMenuItem(text = { Text(tr("Share PDF…", "分享 PDF…")) }, leadingIcon = { Icon(InkloomIcons.Share, null) }, onClick = { overlays.workspaceMenu = false; onSharePdf() })
                        StudioMenuItem(text = { Text(tr("Share current page…", "分享当前页…")) }, leadingIcon = { Icon(InkloomIcons.Image, null) }, onClick = { overlays.workspaceMenu = false; overlays.pageShareOpen = true })
                        HorizontalDivider(color = OutlineSoft)
                        StudioMenuItem(text = { Text(tr("Export PDF", "导出 PDF")) }, leadingIcon = { Icon(InkloomIcons.Download, null) }, onClick = { overlays.workspaceMenu = false; onExport() })
                        StudioMenuItem(text = { Text(tr("Export current page", "导出当前页")) }, onClick = { overlays.workspaceMenu = false; overlays.pageExportOpen = true })
                        StudioMenuItem(text = { Text(tr("Print settings…", "打印设置…")) }, onClick = { overlays.workspaceMenu = false; FilesPrintState.request(FilesPrintCommands.PRINT_SETTINGS) })
                        StudioMenuItem(text = { Text(tr("Print…", "打印…")) }, onClick = { overlays.workspaceMenu = false; FilesPrintState.request(FilesPrintCommands.PRINT) })
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("Export all pages", "导出全部页面")) }, onClick = { overlays.workspaceMenu = false; onExportPages() })
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("Batch process…", "批处理…")) }, onClick = { overlays.workspaceMenu = false; BatchProcessState.open = true })
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("Export webtoon…", "导出条漫…")) }, onClick = { overlays.workspaceMenu = false; documentTools?.webtoonDocumentId = document.id })
                        if (!pictureFile) StudioMenuItem(text = { Text(tr("Export EPUB…", "导出 EPUB…")) }, onClick = { overlays.workspaceMenu = false; documentTools?.epubDocumentId = document.id })
                        StudioMenuItem(text = { Text(tr("Save as…", "另存为…")) }, onClick = { overlays.workspaceMenu = false; SaveAsState.duplicate = false })
                        StudioMenuItem(text = { Text(tr("Save duplicate…", "保存副本…")) }, onClick = { overlays.workspaceMenu = false; SaveAsState.duplicate = true })
                        StudioMenuItem(text = { Text(tr("Revert…", "复原…")) }, onClick = { overlays.workspaceMenu = false; RevertState.open = true })
                        StudioMenuItem(text = { Text(tr("Import vector (SVG)…", "导入矢量 (SVG)…")) }, onClick = { overlays.workspaceMenu = false; VectorSvgState.importRequests++ })
                        StudioMenuItem(text = { Text(tr("Import audio…", "导入音频…")) }, onClick = { overlays.workspaceMenu = false; MediaState.request(app.inkloom.settings.MediaCommands.IMPORT_AUDIO) })
                        StudioMenuItem(text = { Text(tr("Import movie…", "导入影片…")) }, onClick = { overlays.workspaceMenu = false; MediaState.request(app.inkloom.settings.MediaCommands.IMPORT_MOVIE) })
                        StudioMenuItem(text = { Text(tr("New from video…", "从视频新建…")) }, onClick = { overlays.workspaceMenu = false; MediaState.request(app.inkloom.settings.MediaCommands.NEW_FROM_VIDEO) })
                        if (document.pages.any { it.audioTracks.isNotEmpty() }) StudioMenuItem(text = { Text(tr("Export audio…", "导出音频…")) }, onClick = { overlays.workspaceMenu = false; MediaState.request(app.inkloom.settings.MediaCommands.EXPORT_AUDIO) })
                        StudioMenuItem(text = { Text(tr("Export vector layer as SVG…", "将矢量图层导出为 SVG…")) }, onClick = { overlays.workspaceMenu = false; VectorSvgState.exportRequests++ })
                        StudioMenuItem(text = { Text(tr("Export editable Inkloom package", "导出可编辑 Inkloom 文件")) }, onClick = { overlays.workspaceMenu = false; onExportBundle() })
                        StudioMenuItem(text = { Text(tr("Modifier key settings…", "修饰键设置…")) }, onClick = { overlays.workspaceMenu = false; ModifierKeySettingsState.open = true })
                        HorizontalDivider(color = OutlineSoft)
                        FilesPrintCommands.helpMenu.forEach { (id, en, zh) ->
                            StudioMenuItem(text = { Text(tr(en, zh)) }, onClick = { overlays.workspaceMenu = false; FilesPrintState.request(id) }) }
                    }
                }
            }
            if (overlays.pageExportOpen) PageRasterExportDialog(storedPage, settings.language, settings, onSettingsChange, comic = document.comic != null,
                onDismiss = { overlays.pageExportOpen = false }, onExport = { options -> overlays.pageExportOpen = false; onExportPage(options) })
            VectorSvgHost(canvasView, storedPage.width, storedPage.height, document.title, settings.language)
            if (ModifierKeySettingsState.open) ModifierKeySettingsDialog(ModifierKeySettings.decode(settings.modifierKeySettings), settings.language,
                onDismiss = { ModifierKeySettingsState.open = false }) { chosen ->
                ModifierKeySettingsState.open = false
                onSettingsChange(settings.copy(modifierKeySettings = chosen.encode()))
            }
            SaveAsState.duplicate?.let { duplicate ->
                SaveAsDialog(duplicate, settings.language, { SaveAsState.duplicate = null }, onBundle = onExportBundle, onFormat = onExportPage)
            }
            if (overlays.pageShareOpen) PageRasterExportDialog(storedPage, settings.language, settings, onSettingsChange, sharing = true, comic = document.comic != null,
                onDismiss = { overlays.pageShareOpen = false }, onExport = { options -> overlays.pageShareOpen = false; onSharePage(options) })
            if(overlays.colorManagementOpen) ColorManagementDialog(storedPage,settings.language,modes.canvasSizeBusy,
                onDismiss={overlays.colorManagementOpen=false},onApply={ next ->
                    val view=canvasView
                    if(view!=null && !view.selectionLayerTransferPending) {
                        view.finishSelectionTransform(apply=true);view.selectionLayerTransferPending=true;modes.canvasSizeBusy=true
                        appearanceScope.launch {
                            var prepared:PreparedPageGeometry?=null;var published=false
                            try {
                                kotlinx.coroutines.withTimeout(15_000) { while(view.hasUnsavedPaint()) kotlinx.coroutines.delay(8) }
                                val before=currentAppearancePage
                                prepared=withContext(Dispatchers.IO){maskAssets.prepareColorManagement(before,next)}
                                val transaction=requireNotNull(prepared)
                                check(onApplyPageGeometry(document.id,before.id,transaction.edit,false)) { "Page changed during color setup" }
                                view.recordExternalEdit(undo={onApplyPageGeometry(document.id,before.id,transaction.edit,true)},
                                    redo={onApplyPageGeometry(document.id,before.id,transaction.edit,false)},dispose=transaction::close, step = HistoryStep.PAGE)
                                published=true;overlays.colorManagementOpen=false
                            } catch(failure:Throwable) { Toast.makeText(context,failure.message?:"Color management failed",Toast.LENGTH_LONG).show() }
                            finally { if(!published)prepared?.close();view.selectionLayerTransferPending=false;modes.canvasSizeBusy=false }
                        }
                    }
                })
            // A generated layer made or changed, by its dialog or (effect lines) by the Comic tool's sub tools.
            fun applyGenerated(generator: LayerGenerator, editingId: String?, opacity: Float = 1f,
                               blend: app.inkloom.document.LayerBlendMode = app.inkloom.document.LayerBlendMode.NORMAL, done: () -> Unit = {}) {
                    val view = canvasView ?: return
                    var createdId: String? = null
                    val baseName = generatedLayerName(generator, settings.language)
                    applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, { page ->
                        if (editingId != null) app.inkloom.document.GeneratedLayerEdits.update(maskAssets, page, editingId, generator)
                        else {
                            val names = page.layers.mapTo(hashSetOf()) { it.name }
                            val name = generateSequence(1) { it + 1 }.map { "$baseName $it" }.first { it !in names }
                            app.inkloom.document.GeneratedLayerEdits.create(maskAssets, page, activeLayerId, generator, name,
                                view.selectionMaskSurfaceSnapshot()).let { prepared ->
                                createdId = prepared.edit.after.layers.firstOrNull { layer -> page.layers.none { it.id == layer.id } }?.id
                                // Toning: the new lines layer shows as tone dots at the work's default frequency; the sub tool's Ink sets its opacity and blending.
                                val tone = app.inkloom.document.LayerToneEffect.STANDARD.copy(linesPerInch = document.toneFrequency)
                                    .takeIf { (generator as? LayerGenerator.EffectLines)?.toning == true }
                                if (tone != null || opacity < 1f || blend != app.inkloom.document.LayerBlendMode.NORMAL) {
                                    val after = prepared.edit.after.copy(layers = prepared.edit.after.layers.map {
                                        if (it.id == createdId) it.copy(toneEffect = tone ?: it.toneEffect, opacity = opacity, blendMode = blend) else it })
                                    PreparedPageGeometry(app.inkloom.document.PageGeometryEdit(prepared.edit.before, after)) { prepared.close() }
                                } else prepared
                            }
                        }
                    }, { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {
                        done()
                        createdId?.let { id -> view.clearSelection(); selectLayerTarget(id)
                            // Draw on editing layer: the new lines go down onto the layer that was being edited.
                            if ((generator as? LayerGenerator.EffectLines)?.onEditingLayer == true) view.post { view.requestLayerMerge(id) }
                        }
                    }
            }
            LocalEditorBridge.current?.let { b -> SideEffect { b.effectLines = EffectLinesSink { lines, id, opacity, blend -> applyGenerated(lines, id, opacity, blend) }; b.brushSize = BrushSizeAccess({ brushSize }, { changeCurrentBrushSize(it) }, pixelSizes && tool != EditorTool.SMUDGE) } }
            generatedLayerEditor?.let { (initial, editingId) ->
                GeneratedLayerDialog(initial, editingId != null, settings.language, modes.canvasSizeBusy,
                    onDismiss = { generatedLayerEditor = null }) { generator -> applyGenerated(generator, editingId) { generatedLayerEditor = null } }
            }
            lineToneLayerId?.let { sourceId ->
                val names = app.inkloom.document.LineToneNames(tr("LT conversion", "LT 转换"), tr("Lines", "线条"), tr("Tone", "网点"))
                LineToneDialog(modes.canvasSizeBusy, onDismiss = { lineToneLayerId = null }) { lineTone ->
                    val view = canvasView ?: return@LineToneDialog
                    applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, { page ->
                        app.inkloom.document.LineToneConversionEdits.create(maskAssets, page, sourceId, lineTone, names)
                    }, { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {
                        lineToneLayerId = null
                    }
                }
            }
            // The tile stamp follows the chosen tile and flips while stamping is on.
            val stampSet = selectedPage.tileset
            val stamp = remember(stampSet, tileSelected, tileFlipX, tileFlipY, tileStamping, selectedPage.pixelArt) {
                if (!tileStamping || !selectedPage.pixelArt || stampSet == null) null
                else app.inkloom.pixel.Tilesets.tiles(stampSet).getOrNull(tileSelected)?.let { stampSet.size to app.inkloom.pixel.Tilesets.variant(it, stampSet.size, tileFlipX, tileFlipY) }
            }
            SideEffect { canvasView?.tileStamp = stamp }
            // Choosing another tool ends stamping.
            LaunchedEffect(tool) { tileStamping = false }
            if (tilesetOpen) selectedPage.tileset?.let { set ->
                val layer = remember(set, tilesetRefresh, activeLayerId) { canvasView?.activeLayerPixels() }
                val usage = remember(set, layer) { layer?.let { (p, w, h) -> app.inkloom.pixel.Tilesets.usage(set, p, w, h) } ?: IntArray(set.tiles.size) }
                TilesetDialog(TilesetState(set, usage, tileSelected, tileFlipX, tileFlipY, tileStamping), settings.language,
                    onSelect = { tileSelected = it; tileStamping = true }, onFlipX = { tileFlipX = !tileFlipX }, onFlipY = { tileFlipY = !tileFlipY },
                    onStamp = { tileStamping = !tileStamping },
                    onDelete = {
                        layer?.let { (p, w, h) -> canvasView?.writeTileCells(app.inkloom.pixel.Tilesets.cellsOf(set, tileSelected, p, w, h), set.size, null) }
                        applyPlainPageEdit { page -> page.tileset?.let { page.copy(tileset = app.inkloom.pixel.Tilesets.remove(it, tileSelected)) } }
                        tileSelected = 0; tileStamping = false; tilesetRefresh++
                    },
                    onCleanUp = { layer?.let { (p, w, h) -> applyPlainPageEdit { page -> page.tileset?.let { page.copy(tileset = app.inkloom.pixel.Tilesets.cleanUp(it, p, w, h)) } } }; tileSelected = 0 },
                    onDismiss = { tilesetOpen = false })
            }
            animationFolderId?.let { folderId ->
                AnimationTimelineDialog(selectedPage, folderId, maskAssets, settings.language, onEdit = { change -> applyPlainPageEdit(change) },
                    onSelectCel = ::selectLayerTarget, onDismiss = { animationFolderId = null }, selectedLayerId = activeLayerId,
                    onCameraFrame = { animationCameraFrame = it }, onTimesheet = { timesheetFolderId = folderId; animationFolderId = null }, play = commandHost.animationPlay, runPrepared = { prepare ->
                        canvasView?.let { view ->
                            applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, prepare,
                                { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {}
                        }
                    })
            }
            timesheetFolderId?.let { folderId ->
                TimesheetDialog(selectedPage, settings.language, onEdit = { change -> applyPlainPageEdit(change) },
                    onDismiss = { timesheetFolderId = null; animationFolderId = folderId }, initialFolderId = folderId)
            }
            figureEditor?.let { (initial, editingId) ->
                DrawingFigureDialog(initial, editingId != null, selectedPage.height / selectedPage.width.coerceAtLeast(1f), settings.language, brushColor,
                    modes.canvasSizeBusy, { figureEditor = null }) { figure, ruler ->
                    canvasView?.let { view ->
                        var createdId: String? = null
                        applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, { page ->
                            if (editingId != null) app.inkloom.document.GeneratedLayerEdits.updateFigure(maskAssets, page, editingId, figure, ruler)
                            else app.inkloom.document.GeneratedLayerEdits.createFigure(maskAssets, page, activeLayerId, figure, settings.language.text("3D figure", "3D 人偶"), ruler)
                                .also { prepared -> createdId = prepared.edit.after.layers.firstOrNull { layer -> page.layers.none { it.id == layer.id } }?.id }
                        }, { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {
                            figureEditor = null
                            createdId?.let(::selectLayerTarget)
                        }
                    }
                }
            }
            canvasView?.let { view ->
                FrameBorderHost(view, selectedPage, activeLayerId, settings, maskAssets, brushColor, frameAction, { frameAction = null },
                    runEdit = { prepare, onApplied ->
                        applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, prepare,
                            { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) { onApplied(currentAppearancePage) }
                    }, selectLayer = ::selectLayerTarget, selectedLayerIds = secondaryLayers,
                    snapLines = frameSnapLines(app.inkloom.document.ComicPageLayout.guides(document, selectedPage), settings.viewSnapSettings.snapToBorders))
            }
            rulerDialog?.let { (action, layerId) ->
                val view = canvasView; val layer = selectedPage.layers.firstOrNull { it.id == layerId }
                if (view == null || layer == null) rulerDialog = null
                else LayerRulerDialog(action, layer, view, settings.language, brushSize,
                    onCreateOnNewLayer = { rulers -> view.onRulerLayerCreationRequested?.invoke(layerId, rulers) }) { rulerDialog = null }
            }
            canvasView?.takeIf { vectorLinesOpen }?.let { view ->
                VectorLinesDialog(view, settings.language, brushColor, selectedPage.width, selectedPage.height, settings.vectorEraseMode,
                    { onSettingsChange(settings.withVectorEraseMode(it)) }) { vectorLinesOpen = false }
            }
            if (overlays.externalScreenColorOpen) ObtainScreenColorFromApps(settings.language) { overlays.externalScreenColorOpen = false }
            canvasView?.takeIf { overlays.assistActive }?.let { view ->
                val runEdit: ((app.inkloom.document.InkPage) -> app.inkloom.document.PreparedPageGeometry) -> Unit = { prepare ->
                    applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, prepare,
                        { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {}
                }
                SmartToolDialogs(overlays, view, selectedPage, activeLayerId, maskAssets, settings.language, brushColor, runEdit)
                // The smart tools' dialogs (Shading assist, Colorize, Smart smoothing) and Remove tones.

                val flatsName = tr("Flats", "平涂")
                if (overlays.flatsRequested) LaunchedEffect(Unit) {
                    val lineArtId = activeLayerId
                    val name = flatsName
                    runEdit { current -> app.inkloom.document.AssistLayerEdits.colorize(maskAssets, current, lineArtId, null,
                        app.inkloom.engine.v5.tools.ColorizeSettings.FLATS, name) }
                    overlays.flatsRequested = false
                }
                val lineColorName = tr("Line color", "线稿融色")
                if (overlays.lineColorRequested) LaunchedEffect(Unit) {
                    val lineArtId = activeLayerId
                    runEdit { current -> app.inkloom.document.AssistLayerEdits.lineColor(maskAssets, current, lineArtId, lineColorName) }
                    overlays.lineColorRequested = false
                }
            }
            val capturedScreen by app.inkloom.capture.ScreenColorCapture.frame.collectAsState()
            capturedScreen?.let { frame -> FrozenScreenColorPicker(frame, settings.language,
                onPick = { color -> app.inkloom.capture.ScreenColorCapture.clear(); changeBrushColor(color) },
                onCancel = { app.inkloom.capture.ScreenColorCapture.clear() }) }
            if (overlays.screenColorPickOpen) ScreenColorPicker(settings.language,
                onPick = { color -> overlays.screenColorPickOpen = false; changeBrushColor(color) },
                onCancel = { overlays.screenColorPickOpen = false })
            if (overlays.clearHistoryOpen) ClearHistoryDialog(settings.language, canvasView?.historySize ?: 0, { overlays.clearHistoryOpen = false }) {
                overlays.clearHistoryOpen = false
                val cleared = canvasView?.clearHistory() ?: 0
                Toast.makeText(context, settings.language.text("Cleared $cleared steps", "已清除 $cleared 个步骤"), Toast.LENGTH_SHORT).show()
            }
            if (overlays.canvasOrientationOpen) CanvasOrientationDialog(settings.language, app.inkloom.document.CanvasOrientation.canFlip(storedPage),
                modes.canvasSizeBusy, onDismiss = { overlays.canvasOrientationOpen = false }) { change ->
                changeCanvasOrientation(change) { overlays.canvasOrientationOpen = false }
            }
            if (overlays.pageSetupOpen) ComicPageSetupDialog(document.comic, storedPage, settings.language,
                onDismiss = { overlays.pageSetupOpen = false }) { setup -> onSetComicSetup(document.id, setup); overlays.pageSetupOpen = false }
            // On an infinite page the size is the drawing's: the room round it is not part of the work.
            val sizedPage = remember(overlays.canvasSizeOpen, storedPage.id) {
                if (overlays.canvasSizeOpen && storedPage.infinite) InfiniteCanvas.forOutput(storedPage, infiniteContent(storedPage)) else storedPage }
            if (overlays.canvasSizeOpen) CanvasSizeDialog(sizedPage, settings.language, modes.canvasSizeBusy,
                onDismiss = { overlays.canvasSizeOpen = false }, onDrag = { overlays.canvasSizeOpen = false; openCanvasFrame() },
                work = CanvasWork(document.expression, document.toneFrequency, document.timelapse),
                templates = canvasTemplates,
                marks = CanvasMarks(document.comic != null, onPageSetup = { overlays.canvasSizeOpen = false; overlays.pageSetupOpen = true },
                    onDelete = { onSetComicSetup(document.id, null) }).takeIf { document.kind != app.inkloom.document.DocumentKind.PIXEL },
                onApply = { request, work ->
                    if (work.expression != document.expression || work.frequency != document.toneFrequency || work.timelapse != document.timelapse)
                        documentTools?.applyWork?.invoke(document.id, work.expression, work.frequency, work.timelapse)
                    val template = work.templateId?.let { id -> canvasTemplates.firstOrNull { it.id == id }?.page }
                    val templated = template?.let { t -> app.inkloom.document.WorkSettings.withTemplate(currentAppearancePage, t) }
                        ?.takeIf { expected -> applyPlainPageEdit { expected } }
                    val view = canvasView
                    if (request == null) overlays.canvasSizeOpen = false
                    else if (view != null && !view.selectionLayerTransferPending) {
                        view.finishSelectionTransform(apply = true)
                        view.selectionLayerTransferPending = true; modes.canvasSizeBusy = true
                        appearanceScope.launch {
                            var prepared: PreparedPageGeometry? = null
                            var published = false
                            try {
                                kotlinx.coroutines.withTimeout(15_000) { while (view.hasUnsavedPaint()) kotlinx.coroutines.delay(8) }
                                // A template just added must be in the page before it is resized.
                                templated?.let { expected -> kotlinx.coroutines.withTimeoutOrNull(2_000) {
                                    while (currentAppearancePage.layers.lastOrNull()?.id != expected.layers.lastOrNull()?.id) kotlinx.coroutines.delay(8) } }
                                val before = currentAppearancePage
                                val source = if (before.infinite) InfiniteCanvas.forOutput(before, infiniteContent(before)) else before
                                prepared = withContext(Dispatchers.IO) {
                                    val sized = if (!request.superResolution) maskAssets.prepareCanvasSize(source, request)
                                        else app.inkloom.ml.SuperResolution(context).use { maskAssets.prepareCanvasSize(source, request, it) }
                                    // An infinite page is resized from its drawing; the edit still starts from the page as it is.
                                    if (source === before) sized else PreparedPageGeometry(PageGeometryEdit(before, sized.edit.after), sized::close)
                                }
                                val transaction = requireNotNull(prepared)
                                check(onApplyPageGeometry(document.id, before.id, transaction.edit, false)) { "Page changed during resize" }
                                view.recordExternalEdit(
                                    undo = { onApplyPageGeometry(document.id, before.id, transaction.edit, true) },
                                    redo = { onApplyPageGeometry(document.id, before.id, transaction.edit, false) }, dispose = transaction::close, step = HistoryStep.PAGE)
                                published = true; overlays.canvasSizeOpen = false; fitPage()
                            } catch (failure: Throwable) {
                                android.util.Log.e("InkloomCanvas", "Canvas resize failed", failure)
                                Toast.makeText(context, failure.message ?: "Canvas resize failed", Toast.LENGTH_LONG).show()
                            } finally {
                                if (!published) prepared?.close()
                                view.selectionLayerTransferPending = false; modes.canvasSizeBusy = false
                            }
                        }
                    }
                })
            if (overlays.viewManagerOpen) EditorViewManagerDialog(
                openPanels = panelState.layout.open,
                bars = listOf(
                    ViewBar(tr("Tools", "工具"), InkloomIcons.Pen, settings.showToolbar) { onSettingsChange(settings.copy(showToolbar = it)) },
                    ViewBar(tr("Tool options", "工具选项"), InkloomIcons.Properties, settings.showToolOptions) { onSettingsChange(settings.copy(showToolOptions = it)) },
                    ViewBar(tr("Panel rail", "面板栏"), InkloomIcons.Workspace, settings.showPanelRail) { onSettingsChange(settings.copy(showPanelRail = it)) },
                ),
                onToggle = ::setManagedPanelVisible,
                onSetAll = ::setAllManagedPanelsVisible,
                onDismiss = { overlays.viewManagerOpen = false },
            )
            if (overlays.savePanelLayoutOpen) StudioDialog(
                onDismissRequest = { overlays.savePanelLayoutOpen = false },
                title = { Text(if (renamingPanelLayout == null) tr("Save panel layout", "保存面板布局") else tr("Rename panel layout", "重命名面板布局")) },
                text = {
                    Column {
                        StudioOutlinedTextField(panelLayoutName, { panelLayoutName = it.take(40) },
                            label = { Text(tr("Name", "名称")) }, singleLine = true)
                        if (renamingPanelLayout == null && panelState.namedLayouts.entries.any { it.name.equals(panelLayoutName.trim(), ignoreCase = true) })
                            Text(tr("Saving will replace this layout", "保存后将替换同名布局"), color = MutedInk, fontSize = 11.sp)
                    }
                },
                confirmButton = { TextButton(enabled = panelLayoutName.isNotBlank(), onClick = {
                    val old = renamingPanelLayout
                    if (old == null) panelState.saveNamedLayout(panelLayoutName, settings)
                    else panelState.renameNamedLayout(old, panelLayoutName)
                    overlays.savePanelLayoutOpen = false; renamingPanelLayout = null
                }) { Text(if (renamingPanelLayout == null) tr("Save", "保存") else tr("Rename", "重命名")) } },
                dismissButton = { TextButton(onClick = { overlays.savePanelLayoutOpen = false; renamingPanelLayout = null }) { Text(tr("Cancel", "取消")) } },
            )
            if (overlays.managePanelLayoutsOpen) StudioDialog(
                onDismissRequest = { overlays.managePanelLayoutsOpen = false },
                title = { Text(tr("Panel layouts", "面板布局")) },
                text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    panelState.namedLayouts.entries.forEach { saved ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(modifier = Modifier.weight(1f), onClick = {
                                panelState.restoreNamedLayout(saved.name)?.let(::syncRestoredPanelSettings)
                                overlays.managePanelLayoutsOpen = false
                            }) { Text(saved.name) }
                            IconButton(onClick = {
                                overlays.managePanelLayoutsOpen = false; renamingPanelLayout = saved.name
                                panelLayoutName = saved.name; overlays.savePanelLayoutOpen = true
                            }) { Icon(InkloomIcons.Pen, tr("Rename ${saved.name}", "重命名${saved.name}")) }
                            IconButton(onClick = { deletingPanelLayout = saved.name; overlays.managePanelLayoutsOpen = false }) {
                                Icon(InkloomIcons.Trash, tr("Delete ${saved.name}", "删除${saved.name}"))
                            }
                        }
                    }
                } },
                confirmButton = { TextButton(onClick = { overlays.managePanelLayoutsOpen = false }) { Text(tr("Done", "完成")) } },
            )
            deletingPanelLayout?.let { name -> StudioDialog(
                onDismissRequest = { deletingPanelLayout = null },
                title = { Text(tr("Delete panel layout?", "删除面板布局？")) },
                text = { Text(name) },
                confirmButton = { TextButton(onClick = { panelState.deleteNamedLayout(name); deletingPanelLayout = null }) { Text(tr("Delete", "删除")) } },
                dismissButton = { TextButton(onClick = { deletingPanelLayout = null }) { Text(tr("Cancel", "取消")) } },
            ) }
        }
        actionDialogs()
        // The compact style's menu bar: every setting and system entry one tap from the top edge.
        if (panelState.layout.compact) EditorMenuBar(
            remember(document.kind, document.comic != null) { EditorMenus.menus(EditorMenus.Context(document.kind, comic = document.comic != null)) },
            EditorMenuHost(
                registry = { commandHost.registry },
                panelShown = panelState::shown,
                togglePanel = { panel ->
                    val open = !panelState.shown(panel)
                    if (panel == EditorPanel.BRUSHES) setBrushPanelOpen(open) else panelState.show(panel, open)
                },
                applyWorkspace = ::applyBuiltInWorkspace,
                layoutLocked = { panelState.layout.locked },
                run = { action -> when (action) {
                    MenuHostAction.LIBRARY -> onBack()
                    MenuHostAction.CLEAR_HISTORY -> overlays.clearHistoryOpen = true
                    MenuHostAction.PREFERENCES -> onSettingsSection(SettingsSection.GENERAL)
                    MenuHostAction.GESTURES -> onSettingsSection(SettingsSection.GESTURES)
                    MenuHostAction.PEN_PRESSURE -> onSettingsSection(SettingsSection.PRESSURE)
                    MenuHostAction.BRUSH_PRESSURE -> {
                        BrushStudioRequests.group = app.inkloom.brushpresetv5.BrushOptionGroup.PRESSURE
                        panelState.show(EditorPanel.BRUSH_DETAIL, true)
                    }
                    MenuHostAction.SHORTCUTS -> onSettingsSection(SettingsSection.SHORTCUTS)
                    MenuHostAction.BACKUP -> onSettingsSection(SettingsSection.BACKUP)
                    MenuHostAction.ABOUT -> onSettingsSection(SettingsSection.ABOUT)
                    MenuHostAction.VIEWS -> overlays.viewManagerOpen = true
                    MenuHostAction.SAVE_LAYOUT -> { renamingPanelLayout = null; panelLayoutName = ""; overlays.savePanelLayoutOpen = true }
                    MenuHostAction.MANAGE_LAYOUTS -> overlays.managePanelLayoutsOpen = true
                    MenuHostAction.IMPORT_LAYOUT -> workspaceLayoutImportPicker.launch(arrayOf(WorkspaceLayoutCodec.MIME_TYPE, "text/plain", "application/octet-stream"))
                    MenuHostAction.EXPORT_LAYOUT -> workspaceLayoutExportPicker.launch("Inkloom-workspace.${WorkspaceLayoutCodec.FILE_EXTENSION}")
                    MenuHostAction.LOCK_LAYOUT -> panelState.commit(panelState.layout.copy(locked = !panelState.layout.locked))
                } },
            ),
            settings, settings.language, leading = workspaceSwitch,
        )
        HorizontalDivider(color = OutlineSoft)
    Row(Modifier.weight(1f).onSizeChanged { editorBodyWidth = it.width }) {
    if (settings.showPanelRail && settings.panelRailLeft) panelRail()
    Box(Modifier.weight(1f).clipToBounds().onSizeChanged { editorAreaWidthPx = it.width.toFloat(); editorAreaHeightPx = it.height.toFloat() }
        .pointerInput(document.id) { awaitPointerEventScope { while (true) {
            // A pen coming down where an undone growth took the page away brings the page back there.
            val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (growthHeld[0] && event.type == androidx.compose.ui.input.pointer.PointerEventType.Press &&
                event.changes.any { it.type == androidx.compose.ui.input.pointer.PointerType.Stylus }) { growthHeld[0] = false; growInfinitePage() }
        } } }) {
        // The material palette: placing is one undo step, and a material dropped on the canvas lands where it was dropped.
        val materialsPanel: @Composable () -> Unit = {
            MaterialsPanel(settings.language, maskAssets, activeLayerId, onPlain = { change -> applyPlainPageEdit(change) },
                onPrepared = { prepare -> canvasView?.let { view -> applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, prepare,
                    { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {} } },
                dropPoint = { window -> canvasView?.let { view ->
                    canvasDropPoint(view, window, ViewportState(zoom, panX, panY, viewRotation, viewMirrored, viewFlippedVertically))
                } })
        }
        fun closeEditorPanel(panel: EditorPanel) {
            when (panel) {
                EditorPanel.PAGES -> panelState.show(EditorPanel.PAGES, false)
                EditorPanel.LAYERS -> panelState.show(EditorPanel.LAYERS, false)
                EditorPanel.BRUSHES -> setBrushPanelOpen(false)
                EditorPanel.SUBTOOLS, EditorPanel.PROPERTIES, EditorPanel.NAVIGATOR, EditorPanel.SUBVIEW, EditorPanel.MATERIALS, EditorPanel.BRUSH_DETAIL, EditorPanel.HISTORY, EditorPanel.ALIGN,
                EditorPanel.TIMELINE, EditorPanel.ANIMATION_CELS, EditorPanel.AUTO_ACTIONS, EditorPanel.BRUSH_SIZE, EditorPanel.COMMAND_BAR, EditorPanel.VIEW_BAR, EditorPanel.TOOLBOX, EditorPanel.GREY_VIEW -> Unit
                else -> if (panelState.layout.open.none { it.ordinal >= EditorPanel.WHEEL.ordinal }) {
                    colorPreview.clear()
                    canvasView?.inkColor = drawingInk; canvasView?.secondaryInkColor = backgroundColor
                }
            }
        }
        /** The brushes panel's tree: as saved, or made once from the old pages and groups. */
        val brushTree = remember(settings.brushTree, settings.brushPages, brushes, brushGroups, settings.language, settings.fluidPainting) {
            resolveBrushTree(settings, brushes, brushGroups)
        }
        fun brushTreeHost() = BrushTreeHost(
            library = availableBrushes, stored = brushes, tree = brushTree, onTree = onBrushTree,
            selectedBrushId = selectedBrushId, groupKinds = settings.brushGroupKinds,
            onSelect = ::selectWorkspaceBrush, onOpenSettings = ::openBrushDetail,
            onReplaceStored = { updated ->
                onReplaceBrushes(updated)
                // A factory brush in use is not among the stored records and stays in use.
                activeBrush = activeBrush?.let { current -> updated.firstOrNull { it.id == current.id } ?: current.takeIf { c -> brushes.none { it.id == c.id } } }
                if (activeBrush == null) selectedBrushId = null
            },
            onDeleteBrushes = { ids -> onDeleteBrushes(ids); if (activeBrush?.id in ids) { activeBrush = null; selectedBrushId = null } },
            onExport = onExportBrush, onExportPack = onExportBrushPack,
            onImportFiles = { onImportBrushes(null) }, onImportFolder = onImportBrushFolder,
            importFailureCount = brushImportFailureCount, onOpenImportFailures = onOpenBrushImportFailures,
        )
        /** What a non-brush tool's settings read and change, for its pop-up, its palette and the context bar. */
        val editorBridge = LocalEditorBridge.current
        fun toolSettingsInput() = ToolSettingsInput(
            settings = settings, onSettings = onSettingsChange, expression = document.expression,
            brushSize = brushSize, onBrushSize = ::changeCurrentBrushSize,
            brushOpacity = brushOpacity, onBrushOpacity = ::changeCurrentBrushOpacity,
            pixelSizes = pixelSizes, pictureFile = document.kind.isPicture,
            shapeKind = insertShape, onShapeKind = { insertShape = it },
            onRulerCommand = { canvasView?.rulerCommand(it) },
            onFrameAction = { frameAction = it },
            cloneBrush = app.inkloom.importer.BrushRoleClassifier.isClone(activeBrush),
            onCloneCommand = { canvasView?.cloneCommand(it) },
            onSelectionMode = { mode -> canvasView?.beginSelectionMode(mode); onSettingsChange(settings.copy(selectionMode = mode)) },
            gradient = GradientSettingsInput(brushColor, backgroundColor, ::changeBrushColor,
                onImport = { gradientImportPicker.launch(arrayOf("application/json", GradientPresetLibraryCodec.MIME_TYPE, "*/*")) },
                onExport = { gradientExportPicker.launch("Inkloom-gradients.json") }),
            selectedElement = selectedPage.elements.firstOrNull { it.id == selectedElementId },
            onSelectedElement = { changeElement(it) }, layerPick = layerPickMode,
            page = selectedPage, activeLayerId = activeLayerId, onEditGenerated = ::editGeneratedLayer,
            onFrameEdit = { id, request -> canvasView?.onFrameEdit?.invoke(id, request) },
            onLayerRulers = { id, change -> canvasView?.editLayerRulers(id) { it?.let(change) } }, onEffectLines = { id, lines -> editorBridge?.effectLines?.draw(lines, id, 1f, app.inkloom.document.LayerBlendMode.NORMAL) },
            transform = selectionTransformState?.let { state -> TransformSettingsInput(state.mode,
                onMode = { canvasView?.setSelectionTransformMode(it) },
                onFinish = { canvasView?.finishSelectionTransform(apply = it) },
                onFlip = { canvasView?.flipSelection(it) },
                onRotate90 = { canvasView?.rotateSelectionTransform90(it) },
                meshDivisions = state.pose.mesh?.let { state.pose.meshColumns - 1 },
                onMeshDivisions = { if (state.pose.mesh != null) canvasView?.setSelectionMeshDensity(it + 1, it + 1) },
                frameOnly = state.frameOnly, onFrameOnly = { canvasView?.setSelectionTransformFrameOnly(it) }) },
            idleTransform = TransformSettingsInput(null,
                onMode = { mode -> canvasView?.let { if (it.enterFreeTransform()) it.setSelectionTransformMode(mode) } }, onFinish = {},
                onFlip = { horizontal -> canvasView?.let { if (it.enterFreeTransform()) it.flipSelection(horizontal) } },
                onRotate90 = { clockwise -> canvasView?.let { if (it.enterFreeTransform()) it.rotateSelectionTransform90(clockwise) } }, open = false,
                onFrameOnly = { only -> canvasView?.let { if (it.enterFreeTransform()) it.setSelectionTransformFrameOnly(only) } }),
            selectionContourOpen = selectionContourOpen,
            onSelectionContour = { close -> if (close) canvasView?.commitSelectionContour() else canvasView?.cancelSelectionContour() },
        )
        fun chooseSelectionShape(shape: SelectionShape) { canvasView?.beginSelectionInput(shape); onSettingsChange(settings.copy(selectionShape = shape)) }
        fun toggleQuickMask() {
            if (quickMaskActive) { leaveQuickMask(restoreCanvas = tool == EditorTool.SELECT); return }
            quickMaskActive = true
            canvasView?.quickMaskActive = true
            run {
                if (quickMaskReturn == null) quickMaskReturn = settings.selectionShape to settings.selectionMode
                // Quick mask is drawn with the selection pen; from another tool the canvas would go back to it and paint the layer.
                if (tool != EditorTool.SELECT) { rememberSelectionReturnTarget(); tool = EditorTool.SELECT }
                canvasView?.beginSelectionInput(SelectionShape.BRUSH)
                canvasView?.selectionMode = SelectionMode.ADD
                onSettingsChange(settings.copy(selectionShape = SelectionShape.BRUSH, selectionMode = SelectionMode.ADD))
            }
        }
        /** What picking a sub tool does on the canvas, beside the settings it changes. */
        fun subtoolActions() = ToolSubtoolActions(
            onSelectionShape = ::chooseSelectionShape,
            onRulerMode = { mode -> canvasView?.rulerCommand(RulerCommand.CANCEL); onSettingsChange(settings.copy(rulerToolMode = mode)) },
            shapeKind = insertShape, onShapeKind = { insertShape = it }, pictureFile = document.kind.isPicture,
        )
        /** The current tool's sub tools: the Sub tool palette, and the list of the tool pop-up ([headerAction] holds its pin). */
        @Composable
        fun SubtoolsPane(modifier: Modifier = Modifier, topDivider: Boolean = true, headerAction: (@Composable () -> Unit)? = null) {
            viewToolSubtools(ViewToolSelection.current, settings, onSettingsChange)?.let { ViewToolSubtoolsPanel(it, modifier, topDivider); return }
            WorkspaceSubtoolsPanel(
                tool = tool, brushes = availableBrushes, selectedBrushId = selectedBrushId,
                settings = settings, onBrush = ::selectWorkspaceBrush,
                subtools = toolSubtools(tool, settings, onSettingsChange, subtoolActions()),
                modifier = modifier.toolPaletteLocked(selectionTransformState != null), topDivider = topDivider, headerAction = headerAction,
            )
        }
        /** The toolbox's selection buttons: a tap takes the tool up with the sub tool that button was last on. */
        fun selectionTools(): SelectionTools {
            val current = SelectionToolGroup.of(settings.selectionShape)
            return SelectionTools(current) { group ->
                val next = selectionToolMemory.pick(group, current, toolSubtools(EditorTool.SELECT, settings, onSettingsChange, subtoolActions()))
                // Going from one selection button to another stays on the tool: picking it again would put it away.
                if (tool != EditorTool.SELECT) toolPicks.tool(EditorTool.SELECT)
                if (selectionTransformState == null) next?.onSelect?.invoke()
            }
        }
        /** The current tool's settings: the Tool Settings palette, and the settings of the brush pop-up, which lists the sub tools itself. */
        @Composable
        fun ToolPropertiesPane(modifier: Modifier = Modifier, topDivider: Boolean = true, switchesSubtools: Boolean = false) {
            // An open transform takes the tool's place: its panel, not the brush's settings.
            val transforming = selectionTransformState != null
            val tool = if (transforming) EditorTool.SELECT else tool
            // A view tool picked over the drawing tool shows its own settings, not the brush's under it.
            val viewTool = ViewToolSelection.current.takeUnless { transforming }
            WorkspaceToolPropertiesPanel(
                viewTool = viewTool,
                brushDynamics = rememberActiveBrushDynamics(activeBrush,
                    modifiedName = { settings.language.text("${it.name} - Modified", "${it.name} - 修改") },
                    onLive = ::previewBrushDynamics, onCommit = ::saveBrushDynamics,
                    onCommitInPlace = ::saveBrushInPlace),
                tool = tool, brushSize = brushSize, brushOpacity = brushOpacity,
                settings = settings, onBrushSize = ::changeCurrentBrushSize,
                onBrushOpacity = ::changeCurrentBrushOpacity, onSettings = onSettingsChange,
                toolSettings = toolSettings(tool, toolSettingsInput()),
                title = if (transforming) tr("Transform", "变换")
                    else currentSubtoolLabel(tool, settings, subtoolActions()).takeIf { tool != EditorTool.PEN && tool != EditorTool.ERASER },
                subtools = if (!switchesSubtools || transforming) emptyList() else if (viewTool != null) viewToolSubtools(viewTool, settings, onSettingsChange).orEmpty()
                    else panelSubtools(tool, settings, toolSubtools(tool, settings, onSettingsChange, subtoolActions())),
                vectorLayer = selectedPage.layers.any { it.id == activeLayerId && it.vector != null },
                brushSettings = activeBrush?.takeIf { !transforming }?.takeIf { (tool in setOf(EditorTool.PEN, EditorTool.ERASER) && it.toolBinding.role in setOf(app.inkloom.model.BrushToolRole.PAINT, app.inkloom.model.BrushToolRole.ERASE)) ||
                    BrushPanelTools.ownsPanel(tool, it.toolBinding.role) }?.let { brush -> { popup ->
                    LiveBrushToolSettings(brush, brushes, brushInPlaceEditor, brushSize, brushOpacity,
                        ::changeCurrentBrushSize, ::changeCurrentBrushOpacity, ::showBrushInPlace,
                        onOpenDetail = { openBrushDetail(brush) }, pixelSizes = pixelSizes, showOpacity = tool != EditorTool.LIQUIFY,
                        onDynamics = popup::open, dynamicsAnchor = { id -> Modifier.brushDynamicsAnchor(popup, id) })
                } },
                pixelSizes = pixelSizes, modifier = modifier.testTag(ToolPropertiesTag), topDivider = topDivider,
            )
        }
        /** The pin turns the pop-up into the Brushes window where the pop-up was, kept open while drawing. */
        fun pinBrushPopup(bounds: androidx.compose.ui.unit.IntRect) {
            brushPopup.close()
            val area = panelState.viewport
            val origin = panelState.windowOrigin
            val scale = editorDensity.density
            if (area != null) panelState.commit(app.inkloom.settings.BrushPopupPin.pinned(panelState.layout,
                (bounds.left - origin.x) / scale, (bounds.top - origin.y) / scale, area.width, area.height))
            setBrushPanelOpen(true)
        }
        /** The tool pop-up's pin: the Sub tool and Tool property palettes, opened where the pop-up was. */
        fun pinToolPopup(bounds: androidx.compose.ui.unit.IntRect) {
            toolPopup.close()
            val area = panelState.viewport
            val origin = panelState.windowOrigin
            val scale = editorDensity.density
            if (area != null) panelState.commit(app.inkloom.settings.BrushPopupPin.pinned(panelState.layout,
                (bounds.left - origin.x) / scale, (bounds.top - origin.y) / scale, area.width, area.height))
            panelState.show(EditorPanel.SUBTOOLS, true)
            panelState.show(EditorPanel.PROPERTIES, true)
            panelState.focus(EditorPanel.SUBTOOLS)
        }
        @Composable
        fun ToolPopupHost() = BrushPopup(toolPopup,
            saved = BrushPopupSize(settings.brushPopupWidthDp, settings.brushPopupHeightDp, settings.brushPopupSplit),
            onSaved = { onSettingsChange(settings.copy(brushPopupWidthDp = it.widthDp, brushPopupHeightDp = it.heightDp, brushPopupSplit = it.split)) },
            onPin = ::pinToolPopup,
            content = BrushPopupContent(
                list = { _, pin, modifier -> SubtoolsPane(modifier, topDivider = false, headerAction = pin) },
                settings = { modifier -> ToolPropertiesPane(modifier, topDivider = false) },
                collapsedHeader = { modifier -> BrushPopupCollapsedHeader(null, currentSubtoolLabel(tool, settings, subtoolActions()), modifier) { toolPopup.settingsCollapsed = false } },
            ),
            title = toolLabel(tool, settings.language), tag = ToolPopupTag,
            pinDescription = tr("Keep tool settings open", "固定工具设置窗口"),
        )
        // Open canvases: only the current one holds a live canvas. Leaving one finishes and saves its
        // work, then the canvas is rebuilt for the next document, which releases the old one's display
        // caches and undo history; its tab then says the history was cleared.
        val tabRecord = remember(document.id) { CanvasTabRecord() }
        val liveZoomPercent = if (canvasViewDocument == document.id) navigatorTarget()?.pixelPercent else null
        SideEffect {
            if (canvasViewDocument == document.id) tabRecord.undoSteps = historyList.steps.size
            liveZoomPercent?.let { tabRecord.zoomPercent = it }
        }
        DisposableEffect(document.id) {
            val id = document.id
            canvasTabs.value = canvasTabs.value.opened(id)
            onDispose { canvasTabs.value = canvasTabs.value.left(id, tabRecord.undoSteps, tabRecord.zoomPercent) }
        }
        LaunchedEffect(historyList, canvasViewDocument) {
            if (canvasViewDocument == document.id && historyList.steps.isNotEmpty()) canvasTabs.value = canvasTabs.value.edited(document.id)
        }
        val canvasTabScope = rememberCoroutineScope()
        /** Finishes what is in progress on the canvas, waits for it to be saved, then runs [then]. */
        fun leaveCanvas(then: () -> Unit) {
            canvasView?.takeIf { it.selectionTransformUiState != null }?.finishSelectionTransform(apply = true)
            canvasView?.finishGradientDraft(apply = true)
            if (imageCanvasTransform != null) finishImageTransform(true)
            canvasTabScope.launch {
                kotlinx.coroutines.withTimeoutOrNull(10_000) { while (canvasView?.hasUnsavedWork() == true) kotlinx.coroutines.delay(16) }
                then()
            }
        }
        fun closeCanvas(id: String) {
            val (rest, next) = canvasTabs.value.closed(id)
            if (id != document.id) { canvasTabs.value = rest; return }
            leaveCanvas { canvasTabs.value = rest; if (next != null) onOpenNotebook(next) else onBack() }
        }
        EditorPanels(panelState, onBackBeforePanels = {
            when {
                canvasView?.selectionTransformUiState != null -> { canvasView?.finishSelectionTransform(apply = false); true }
                imageCanvasTransform != null && imageTransformId == null -> { finishImageTransform(false); true }
                canvasView?.finishGradientDraft(apply = false) == true -> true
                selectionActive -> { finishSelectionTool(deselect = true); true }
                else -> false
            }
        }, onReleaseInput = { canvasView?.requestFocus() }, onClose = ::closeEditorPanel, canvasFooter = {
            CanvasTabStrip(canvasTabs.value, document.id, documents.associate { it.id to it.title }, liveZoomPercent, settings.language,
                onSelect = { id -> leaveCanvas { onOpenNotebook(id) } }, onClose = ::closeCanvas)
        }, canvas = {
            val dockVertical = settings.toolbarDock in setOf(ToolbarDock.LEFT, ToolbarDock.RIGHT) || (settings.toolbarDock == ToolbarDock.FREE && settings.verticalToolbar)
            // Start from the rail's real width so a docked rail does not shift the page once it is measured.
            val railOnly = settings.contextBar || !settings.showToolOptions
            val railExtra = androidx.compose.ui.platform.LocalConfiguration.current.let {
                railSecondColumnDp(settings.toolPaletteLayout, it.screenWidthDp, it.screenHeightDp, settings.toolbarDock != ToolbarDock.FREE) }
            var measuredToolbarWidth by remember(dockVertical, railOnly) { mutableFloatStateOf(when {
                !dockVertical -> FloatingToolbarPlacement.LONG_EDGE_DP
                railOnly -> FloatingToolbarPlacement.VERTICAL_RAIL_ONLY_WIDTH_DP
                else -> FloatingToolbarPlacement.VERTICAL_RAIL_WIDTH_DP
            } + if (dockVertical) railExtra else 0f) }
            var measuredToolbarHeight by remember(dockVertical) { mutableFloatStateOf(if (dockVertical) 600f else FloatingToolbarPlacement.SHORT_EDGE_DP) }
            // A toolbar snapped to an edge is docked like the palettes: it takes its own column (or
            // row) and the page fits beside it. The clip stays on the whole area so it sits flush there.
            val toolbarDocked = settings.showToolbar && settings.toolbarDock != ToolbarDock.FREE
            val toolbarInset = when (settings.toolbarDock.takeIf { toolbarDocked }) {
                ToolbarDock.LEFT -> PaddingValues(start = measuredToolbarWidth.dp)
                ToolbarDock.RIGHT -> PaddingValues(end = measuredToolbarWidth.dp)
                ToolbarDock.TOP -> PaddingValues(top = measuredToolbarHeight.dp)
                ToolbarDock.BOTTOM -> PaddingValues(bottom = measuredToolbarHeight.dp)
                else -> PaddingValues(0.dp)
            }
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .background(if (selectedPage.infinite) infiniteWorkspaceColor(selectedPage) else Workspace)
                    .padding(toolbarInset)
                    .onGloballyPositioned { coordinates ->
                        viewportWidthPx = coordinates.size.width.toFloat()
                        viewportHeightPx = coordinates.size.height.toFloat()
                        canvasView?.setVisibleArea(viewportWidthPx, viewportHeightPx)
                    },
                contentAlignment = Alignment.Center,
            ) {
                val toolbarAreaWidth = maxWidth
                val toolbarAreaHeight = maxHeight
                // The page keeps its box when palettes open or close; the area only clips it.
                val pageBox = pageFitSize(selectedPage).let { with(LocalDensity.current) { androidx.compose.ui.unit.DpSize(it.width.toDp(), it.height.toDp()) } }
                // Neighbouring pages of the continuous view, drawn beside the live canvas.
                stripNeighbours().forEach { placement ->
                    val neighbour = document.pages[placement.index]
                    val fit = stripFitSize(neighbour)
                    val density = LocalDensity.current
                    key(neighbour.id) {
                        ContinuousPageNeighbor(neighbour, tr("Page ${placement.index + 1}", "第 ${placement.index + 1} 页"), assets,
                            renderWidthPx = fit.width.toInt(), scale = zoom, translationX = panX,
                            translationY = panY + stripSign() * placement.centerOffset * zoom,
                            mirrored = viewMirrored, flippedVertically = viewFlippedVertically,
                            modifier = with(density) { Modifier.requiredSize(fit.width.toDp(), fit.height.toDp()) })
                    }
                }
                // One canvas per document: switching rebuilds it, so the old one saves and lets go of its caches.
                key(document.id) { PaperCanvas(
                    onApplyRasterLayerMerge = onApplyRasterLayerMerge,
                    onApplyRasterLayerFilter = onApplyRasterLayerFilter,
                    onApplyLayerInsertion = onApplyLayerInsertion,
                    onApplyLayerTreeEdit = onApplyLayerTreeEdit,
                    onApplySelectionLayerTransfer = onApplySelectionLayerTransfer,
                    onSelectionTransferLayerChosen = { activeLayerId = it; canvasView?.activeLayerId = it },
                    modifier = Modifier.requiredSize(pageBox),
                    // An open transform holds the canvas on its own tool; the chosen tool comes back when it ends.
                    tool = if (selectionTransformState != null) EditorTool.SELECT else tool,
                    layerPickMode = layerPickMode,
                    onLayerPickCandidates = { candidates ->
                        layerPickMode = false
                        layerPickPreviewId = null
                        when (candidates.size) {
                            0 -> Toast.makeText(context, settings.language.text("No visible layer at this point", "此处没有可见图层"), Toast.LENGTH_SHORT).show()
                            1 -> selectLayerTarget(candidates.first())
                            else -> layerPickCandidates = candidates
                        }
                    },
                    onLayerPickPreview = { layerPickPreviewId = it },
                    onView = { view ->
                        canvasView = view
                        view.setVisibleArea(viewportWidthPx, viewportHeightPx)
                        canvasViewDocument = document.id
                        view.onHistoryChanged = { historyList = it }
                        view.onEditRecorded = { if (currentAppearancePage.infinite) growInfinitePage() }
                        historyList = view.historyList
                        view.onSelectionTransformChanged = { selectionTransformState = it }
                        view.onSelectionContourChanged = { selectionContourOpen = it }
                        selectionContourOpen = view.selectionContourOpen
                        view.onLayerMaskEditingChanged = { editingMaskId = it }
                        maskEditor.attach(view)
                        view.onLayerMaskStrokeCommitted = maskEditor::publishStroke
                        view.onGradientLayerRequested = { generator -> createGradientLayer(appearanceScope, view, { currentAppearancePage }, maskAssets,
                            generator, settings.language, { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) },
                            { modes.canvasSizeBusy = it }, ::selectLayerTarget) }
                    },
                    page = paintingPage,
                    documentId = document.id,
                    onSetLayerRasterTileSurface = onSetLayerRasterTileSurface,
                    onSetLayerRulers = onSetLayerRulers,
                    // What the canvas adds or changes itself, a gradient or a shape, is undone like every other page object.
                    onElement = { documentId, pageId, element ->
                        if (documentId == document.id && pageId == selectedPage.id) changeElement(element) else onElement(documentId, pageId, element)
                    },
                    selectedElementId = selectedElementId,
                    onSelectElement = { selectedElementId = it },
                    onBeginQuickShapeEdit = {
                        tool = EditorTool.SELECT
                        canvasView?.tool = EditorTool.SELECT
                    },
                    assets = assets,
                    selectionRuntime = selectionRuntime,
                    settings = if (pictureFile) settings.copy(swipeToTurnPages = false, continuousPages = false) else settings.copy(continuousPages = continuousPages),
                    viewportState = ViewportState(zoom, panX, panY, viewRotation, viewMirrored, viewFlippedVertically),
                    onZoom = { factor, focusX, focusY ->
                        val view = canvasView ?: return@PaperCanvas
                        val current = view.viewportState()
                        val next = ViewportTransform.zoomAroundScreen(
                            current,
                            factor,
                            focusX - view.width / 2f,
                            focusY - view.height / 2f,
                            geometry = currentViewportGeometry(),
                        )
                        applyViewport(next)
                        view.apply {
                            viewportScale = next.scale
                            viewportPanX = next.panX
                            viewportPanY = next.panY
                            viewportRotationDegrees = next.rotationDegrees
                        }
                        followStrip()
                    },
                    onPinch = { factor, previousFocusX, previousFocusY, currentFocusX, currentFocusY ->
                        val view = canvasView ?: return@PaperCanvas
                        val centerOffsetX = view.width / 2f
                        val centerOffsetY = view.height / 2f
                        val next = ViewportTransform.pinchByScreen(
                            view.viewportState(),
                            factor,
                            previousFocusX - centerOffsetX,
                            previousFocusY - centerOffsetY,
                            currentFocusX - centerOffsetX,
                            currentFocusY - centerOffsetY,
                            geometry = currentViewportGeometry(),
                        )
                        applyViewport(next)
                        view.apply {
                            viewportScale = next.scale
                            viewportPanX = next.panX
                            viewportPanY = next.panY
                            viewportRotationDegrees = next.rotationDegrees
                        }
                        followStrip()
                    },
                    onPan = { dx, dy ->
                        val view = canvasView ?: return@PaperCanvas
                        val current = view.viewportState()
                        val next = ViewportTransform.panByScreen(current, dx, dy, geometry = currentViewportGeometry())
                        applyViewport(next)
                        view.apply { viewportPanX = next.panX; viewportPanY = next.panY }
                        followStrip()
                    },
                    onRotate = { delta ->
                        val view = canvasView ?: return@PaperCanvas
                        val current = view.viewportState()
                        val next = ViewportTransform.rotateBy(current, delta, currentViewportGeometry())
                        applyViewport(next)
                        view.apply {
                            viewportRotationDegrees = next.rotationDegrees
                            viewportPanX = next.panX
                            viewportPanY = next.panY
                        }
                    },
                    onRotateAround = { delta, focusX, focusY ->
                        val view = canvasView ?: return@PaperCanvas
                        val next = ViewportTransform.rotateAroundScreen(view.viewportState(), delta, focusX - view.width / 2f, focusY - view.height / 2f, currentViewportGeometry())
                        applyViewport(next)
                        view.apply {
                            viewportRotationDegrees = next.rotationDegrees
                            viewportPanX = next.panX
                            viewportPanY = next.panY
                        }
                        followStrip()
                    },
                    onUndoGesture = { canvasView?.undo() },
                    onRedoGesture = { canvasView?.redo() },
                    onCanvasContact = {
                        brushPopup.close()
                        toolPopup.close()
                        if (EditorPanel.BRUSHES in panelState.layout.open && EditorPanel.BRUSHES !in panelState.layout.placed) setBrushPanelOpen(false)
                    },
                    onBackKey = {
                        when {
                            imageCanvasTransform != null && imageTransformId == null -> { finishImageTransform(false); true }
                            panelState.closeTopPanel(::closeEditorPanel) -> true
                            selectionActive -> { finishSelectionTool(deselect = true); true }
                            else -> false
                        }
                    },
                    onColorDropCommitted = { dropped ->
                        offeredContinueFillColor = dropped
                        modes.continueFilling = false
                    },
                    activeBrush = activeBrush,
                    borrowPaintTipForEraser = tool == EditorTool.ERASER && brushUsage.eraserUsesPaintTip && activeBrush?.id == brushUsage.lastEraserBrushId,
                    borrowPaintTipForSmudge = tool == EditorTool.SMUDGE && brushUsage.smudgeUsesPaintTip && activeBrush?.id == brushUsage.lastSmudgeBrushId,
                    brushSize = brushSize,
                    brushOpacity = brushOpacity,
                    brushColor = drawingInk,
                    secondaryBrushColor = backgroundColor, colorPreview = colorPreview,
                    shapeKind = insertShape,
                    activeLayerId = activeLayerId,
                    transformLayerIds = secondaryLayers + activeLayerId,
                    eraserPreset = settings.eraserPreset,
                    forceNavigation = modes.viewNavigation,
                    rotateNavigation = modes.rotateToolEnabled || modes.rotateToolHeld,
                    searchBounds = (searchFocus?.takeIf { it.pageId == selectedPage.id }?.bounds ?: pdfLinkFocus?.takeIf { it.first == selectedPage.id }?.second)?.let { PageCropTransform.project(it, storedPage.crop) },
                    onPdfGotoLink = { link ->
                        document.pages.firstOrNull { it.id == link.destinationPageId }?.let { target ->
                            searchFocus = null
                            pdfLinkFocus = target.id to PdfGotoLinkNavigation.destinationBounds(link)
                            jumpToPage(target.id)
                            if (link.destinationZoom > 0f) zoom = link.destinationZoom.coerceIn(ViewportTransform.MINIMUM_SCALE, ViewportTransform.MAXIMUM_SCALE)
                        }
                    },
                    // A page turn, like the navigator arrows: not a jump, and the last page adds nothing.
                    onPageSwipe = { next ->
                        val index = document.pages.indexOfFirst { it.id == selectedPage.id }
                        document.pages.getOrNull(if (next) index + 1 else index - 1)?.takeIf { index >= 0 }?.let { selectPageWithViewport(it.id) }
                    },
                    // Formatting runs per pen event, so only while the diagnostics are shown.
                    onInputDiagnostic = { kind, pressure, tilt, buttons -> if (settings.showInputDiagnostics) inputDiagnostic = "$kind  pressure ${"%.3f".format(pressure)}  tilt ${"%.2f".format(Math.toDegrees(tilt.toDouble()))}°  buttons $buttons" },
                    onColorSampled = { sampled ->
                        if (modes.editSecondaryColor) changeBackgroundColor(sampled) else changeBrushColor(sampled)
                    },
                    onBrushSizeAdjusted = { raw ->
                        changeCurrentBrushSize(raw, fromCanvasDrag = true)
                    },
                    onKeyInputDiagnostic = onKey@{ diagnostic ->
                        if (!settings.showInputDiagnostics) return@onKey
                        val keyName = KeyEvent.keyCodeToString(diagnostic.keyCode).removePrefix("KEYCODE_")
                        val device = diagnostic.deviceName ?: unknownInputDeviceText
                        val descriptor = diagnostic.deviceDescriptor ?: "—"
                        val action = diagnostic.matchedAction?.name?.lowercase()?.replace('_', ' ') ?: unmappedShortcutText
                        inputDiagnostic = "$device · $keyName · scan ${diagnostic.scanCode} · meta 0x${diagnostic.metaState.toString(16)} · source 0x${diagnostic.source.toString(16)} · id ${diagnostic.deviceId} · $descriptor · $action · ${diagnostic.phase.name.lowercase()}"
                    },
                    onMotionInputDiagnostic = onMotion@{ diagnostic ->
                        if (!settings.showInputDiagnostics) return@onMotion
                        val device = diagnostic.deviceName ?: unknownInputDeviceText
                        val descriptor = diagnostic.deviceDescriptor ?: "—"
                        val action = diagnostic.matchedAction?.name?.lowercase()?.replace('_', ' ') ?: unmappedShortcutText
                        val axis = diagnostic.axisCode?.let { "axis $it ${"%.3f".format(diagnostic.axisValue)}" } ?: "button ${diagnostic.actionButton}"
                        inputDiagnostic = "$device · motion ${diagnostic.action} · $axis · state ${diagnostic.buttonState} · source 0x${diagnostic.source.toString(16)} · id ${diagnostic.deviceId} · $descriptor · $action"
                    },
                    onShortcutAction = commandHost.shortcuts { activation ->
                        val action = activation.action
                        fun selectImportedBrush(brush: ImportedBrush, persistent: Boolean = true) {
                            activateWorkspaceBrush(brush, persistSelection = persistent)
                        }

                        fun updateBrushSize(multiplier: Float) {
                            changeCurrentBrushSize(brushSize * multiplier)
                        }

                        fun updateBrushOpacity(delta: Float) {
                            changeCurrentBrushOpacity(brushOpacity + delta)
                        }

                        fun enterEraser() {
                            rememberDrawingSelection()
                            val eraser = activeBrush?.takeIf(BrushRoleClassifier::isEraser)
                                ?: availableBrushes.firstOrNull { it.id == brushUsage.lastEraserBrushId && !it.hidden &&
                                    (BrushRoleClassifier.isEraser(it) ||
                                        (brushUsage.eraserUsesPaintTip && BrushToolTipReuse.forEraser(it.v5PresetJson).isSuccess)) }
                                ?: brushes.filter(BrushRoleClassifier::isEraser).maxByOrNull(ImportedBrush::lastUsedAt)
                            activeBrush = eraser
                            selectedBrushId = eraser?.id
                            tool = EditorTool.ERASER
                            brushSize = savedBrushSize(eraser, eraser?.defaultSize ?: settings.eraserSize, EditorTool.ERASER)
                            brushOpacity = savedBrushOpacity(eraser, eraser?.defaultOpacity ?: settings.eraserPreset.opacity, EditorTool.ERASER)
                            syncCanvasInput(prepareAssets = eraser != null)
                        }

                        fun selectBrushGroup(
                            group: ShortcutBrushGroup,
                            fallbackToSystemPen: Boolean = false,
                            persistent: Boolean = true,
                            toggle: Boolean = false,
                        ) {
                            // P toggles Pen and Pencil, B steps Brush, Airbrush and Decoration, each with its last brush.
                            val kind = BrushToolKinds.shortcutKind(group, BrushToolKinds.current(tool, activeBrush, settings.brushGroupKinds), toggle)
                            BrushToolKinds.shortcutBrush(kind, settings, availableBrushes)?.let {
                                selectImportedBrush(it, persistent)
                            } ?: if (fallbackToSystemPen) {
                                requireNotNull(SystemBrushCatalog.byId("system-g-pen")).let {
                                    selectImportedBrush(it, persistent)
                                }
                            } else {
                                availableBrushes.filterNot { it.hidden }.maxByOrNull { it.lastUsedAt }?.let {
                                    selectImportedBrush(it, persistent)
                                }
                            }
                        }

                        fun applyQuickSlot(index: Int, temporary: Boolean) {
                            val slot = ToolboxQuickSlots.normalize(settings.toolboxQuickSlots)[index]
                            when (slot.kind) {
                                ToolboxQuickSlotKind.EMPTY -> Unit
                                ToolboxQuickSlotKind.BRUSH, ToolboxQuickSlotKind.BRUSH_GROUP -> {
                                    if (temporary) rememberDrawingSelection()
                                    ToolboxQuickSlots.preferredBrush(slot, availableBrushes)?.let {
                                        selectImportedBrush(it, persistent = !temporary)
                                    }
                                }
                                ToolboxQuickSlotKind.TOOL_PRESET -> {
                                    if (temporary) rememberDrawingSelection()
                                    val selected = ToolboxQuickSlots.preferredBrush(slot, brushes)
                                    if (slot.brushId.isBlank()) {
                                        selectedBrushId = null
                                        activeBrush = null
                                        tool = EditorTool.PEN
                                    } else selected?.let { selectImportedBrush(it, persistent = !temporary) } ?: return
                                    brushSize = slot.size
                                    brushOpacity = slot.opacity
                                    changeBrushColor(slot.colorArgb)
                                    syncCanvasInput(prepareAssets = activeBrush != null)
                                }
                            }
                        }

                        if (activation.phase == ShortcutPhase.RELEASE) {
                            if (activation.trigger == ShortcutTrigger.HOLD) viewToggleReleased(action, settings, modes)?.let(onSettingsChange)
                            if (activation.trigger == ShortcutTrigger.HOLD && action == ShortcutAction.HAND_TOOL) { modes.handToolHeld = false; modes.zoomToolHeld = false }
                            if (activation.trigger == ShortcutTrigger.HOLD && action == ShortcutAction.ZOOM_VIEW_TOOL) modes.zoomToolHeld = false
                            if (activation.trigger == ShortcutTrigger.HOLD && action == ShortcutAction.ROTATE_VIEW_TOOL) modes.rotateToolHeld = false
                            if (activation.trigger == ShortcutTrigger.HOLD && action == ShortcutAction.TOGGLE_ERASER && modes.eraserBorrowed) {
                                modes.eraserBorrowed = false
                                if (tool == EditorTool.ERASER) restorePreviousDrawingTool()
                            }
                            if (activation.trigger == ShortcutTrigger.HOLD && action in setOf(ShortcutAction.PEN_OR_PENCIL_GROUP, ShortcutAction.PEN_GROUP, ShortcutAction.PENCIL_GROUP, ShortcutAction.BRUSH_GROUP, ShortcutAction.HIGHLIGHTER_TOOL, ShortcutAction.SELECT_TOOL, ShortcutAction.EYEDROPPER_TOOL, ShortcutAction.LASER_TOOL)) restorePreviousDrawingTool()
                            if (activation.trigger == ShortcutTrigger.HOLD) ToolboxQuickSlots.indexOf(action)?.let { index ->
                                val slot = ToolboxQuickSlots.normalize(settings.toolboxQuickSlots)[index]
                                when (slot.kind) {
                                    ToolboxQuickSlotKind.BRUSH, ToolboxQuickSlotKind.BRUSH_GROUP, ToolboxQuickSlotKind.TOOL_PRESET -> restorePreviousDrawingTool()
                                    ToolboxQuickSlotKind.EMPTY -> Unit
                                }
                            }
                        } else when (action) {
                            ShortcutAction.PEN_OR_PENCIL_GROUP -> {
                                exitCanvasNavigation()
                                if (activation.trigger == ShortcutTrigger.HOLD) rememberDrawingSelection()
                                selectBrushGroup(ShortcutBrushGroup.PEN, fallbackToSystemPen = true, persistent = activation.trigger != ShortcutTrigger.HOLD,
                                    toggle = activation.trigger != ShortcutTrigger.HOLD)
                            }
                            ShortcutAction.BLEND_TOOL -> { exitCanvasNavigation(); activateRememberedSmudge() }
                            ShortcutAction.PEN_GROUP -> { exitCanvasNavigation(); if (activation.trigger == ShortcutTrigger.HOLD) rememberDrawingSelection(); selectBrushGroup(ShortcutBrushGroup.PEN, fallbackToSystemPen = true, persistent = activation.trigger != ShortcutTrigger.HOLD) }
                            ShortcutAction.PENCIL_GROUP -> { exitCanvasNavigation(); if (activation.trigger == ShortcutTrigger.HOLD) rememberDrawingSelection(); selectBrushGroup(ShortcutBrushGroup.PENCIL, fallbackToSystemPen = true, persistent = activation.trigger != ShortcutTrigger.HOLD) }
                            ShortcutAction.BRUSH_GROUP -> { exitCanvasNavigation(); if (activation.trigger == ShortcutTrigger.HOLD) rememberDrawingSelection(); selectBrushGroup(ShortcutBrushGroup.BRUSH, persistent = activation.trigger != ShortcutTrigger.HOLD, toggle = activation.trigger != ShortcutTrigger.HOLD) }
                            ShortcutAction.TOGGLE_ERASER -> if (activation.trigger == ShortcutTrigger.HOLD) {
                                exitCanvasNavigation()
                                if (tool != EditorTool.ERASER) { enterEraser(); modes.eraserBorrowed = true }
                            } else { exitCanvasNavigation(); if (tool == EditorTool.ERASER) restorePreviousDrawingTool() else enterEraser() }
                            ShortcutAction.HIGHLIGHTER_TOOL -> {
                                exitCanvasNavigation()
                                if (activation.trigger == ShortcutTrigger.HOLD) rememberDrawingSelection()
                                selectedBrushId = null
                                activeBrush = null
                                tool = EditorTool.HIGHLIGHTER
                                brushSize = savedBrushSize(null, settings.highlighterSize, EditorTool.HIGHLIGHTER)
                                brushOpacity = savedBrushOpacity(null, settings.highlighterOpacity, EditorTool.HIGHLIGHTER)
                                syncCanvasInput()
                            }
                            ShortcutAction.SELECT_TOOL -> { exitCanvasNavigation(); if (tool != EditorTool.SELECT) rememberDrawingSelection(); tool = EditorTool.SELECT; syncCanvasInput() }
                            ShortcutAction.HAND_TOOL -> if (activation.trigger == ShortcutTrigger.HOLD) { modes.rotateToolEnabled = false; modes.rotateToolHeld = false; modes.handToolHeld = true } else { val enable = !modes.handToolEnabled; exitCanvasNavigation(); modes.handToolEnabled = enable }
                            ShortcutAction.ZOOM_VIEW_TOOL -> { exitCanvasNavigation(); if (activation.trigger == ShortcutTrigger.HOLD) modes.zoomToolHeld = true else ViewToolSelection.pick(app.inkloom.settings.ViewToolKind.ZOOM) }
                            ShortcutAction.ROTATE_VIEW_TOOL -> if (activation.trigger == ShortcutTrigger.HOLD) { modes.handToolEnabled = false; modes.handToolHeld = false; modes.rotateToolHeld = true } else { val enable = !modes.rotateToolEnabled; exitCanvasNavigation(); modes.rotateToolEnabled = enable }
                            ShortcutAction.EYEDROPPER_TOOL -> if (activation.trigger == ShortcutTrigger.HOLD) {
                                exitCanvasNavigation()
                                rememberDrawingSelection()
                                tool = EditorTool.EYEDROPPER
                            } else {
                                exitCanvasNavigation()
                                if (tool == EditorTool.EYEDROPPER) restorePreviousDrawingTool() else { rememberDrawingSelection(); tool = EditorTool.EYEDROPPER }
                            }
                            ShortcutAction.SHAPE_TOOL -> { exitCanvasNavigation(); tool = EditorTool.SHAPE }
                            ShortcutAction.TEXT_TOOL -> { exitCanvasNavigation(); tool = EditorTool.TEXT; insertText = ""; overlays.textInsertOpen = true }
                            ShortcutAction.NOTE_TOOL -> { exitCanvasNavigation(); tool = EditorTool.NOTE; insertText = ""; overlays.stickyInsertOpen = true }
                            ShortcutAction.LINK_TOOL -> { exitCanvasNavigation(); tool = EditorTool.LINK; insertLinkTitle = ""; insertLinkUrl = ""; overlays.linkInsertOpen = true }
                            ShortcutAction.IMAGE_TOOL -> { exitCanvasNavigation(); overlays.imageInsertOpen = true; tool = EditorTool.SELECT }
                            ShortcutAction.LASER_TOOL -> if (activation.trigger == ShortcutTrigger.HOLD) {
                                rememberDrawingSelection()
                                exitCanvasNavigation()
                                tool = EditorTool.LASER
                            } else if (tool == EditorTool.LASER) restorePreviousDrawingTool() else {
                                rememberDrawingSelection()
                                exitCanvasNavigation()
                                tool = EditorTool.LASER
                            }
                            ShortcutAction.BRUSH_SIZE_DECREASE -> updateBrushSize(1f / 1.1f)
                            ShortcutAction.BRUSH_SIZE_INCREASE -> updateBrushSize(1.1f)
                            ShortcutAction.OPACITY_DECREASE -> updateBrushOpacity(-.05f)
                            ShortcutAction.OPACITY_INCREASE -> updateBrushOpacity(.05f)
                            ShortcutAction.PREVIOUS_BRUSH -> ShortcutBrushSelection.adjacent(brushes, activeBrush?.id, -1)?.let(::selectImportedBrush)
                            ShortcutAction.NEXT_BRUSH -> ShortcutBrushSelection.adjacent(brushes, activeBrush?.id, 1)?.let(::selectImportedBrush)
                            ShortcutAction.CUT_SELECTION -> clipboard().copy(cut = true)
                            ShortcutAction.COPY_SELECTION -> clipboard().copy(cut = false)
                            ShortcutAction.PASTE_SELECTION_AT_VIEW -> clipboard().paste(atViewCenter = true)
                            ShortcutAction.PASTE_SELECTION -> clipboard().paste(atViewCenter = false)
                            ShortcutAction.DELETE_SELECTION -> selectedElementId?.let { removeElements(elementSelection.all(it)); selectedElementId = null } ?: canvasView?.deleteSelection()
                            ShortcutAction.SELECT_ALL -> { selectedElementId = null; tool = EditorTool.SELECT
                                // On an infinite page Select all takes the drawing, not the empty room round it.
                                canvasView?.selectAllEditableStrokes(if (selectedPage.infinite) infiniteContent(selectedPage) else null) }
                            ShortcutAction.DESELECT -> finishSelectionTool(deselect = true)
                            ShortcutAction.UNDO -> canvasView?.undo()
                            ShortcutAction.REDO -> canvasView?.redo()
                            ShortcutAction.NEW_LAYER -> { createLayer(folder = false) }
                            ShortcutAction.MERGE_LAYER_DOWN -> canvasView?.requestLayerMerge(activeLayerId)
                            ShortcutAction.SELECT_LAYER_ABOVE -> LayerShortcutSelection.adjacentEditable(selectedPage.layers, activeLayerId, 1)?.let { activeLayerId = it }
                            ShortcutAction.SELECT_LAYER_BELOW -> LayerShortcutSelection.adjacentEditable(selectedPage.layers, activeLayerId, -1)?.let { activeLayerId = it }
                            ShortcutAction.ZOOM_OUT, ShortcutAction.ZOOM_IN -> applyViewport(CanvasViewSteps.zoomed(ViewportState(zoom, panX, panY, viewRotation),
                                settings.canvasPreferences, canvasView, action == ShortcutAction.ZOOM_IN, currentViewportGeometry()))
                            ShortcutAction.ROTATE_VIEW_LEFT, ShortcutAction.ROTATE_VIEW_RIGHT -> rotateViewByShortcut(
                                CanvasViewSteps.rotation(settings.canvasPreferences, action == ShortcutAction.ROTATE_VIEW_RIGHT))
                            ShortcutAction.FIT_PAGE -> fitPage()
                            ShortcutAction.ACTUAL_SIZE -> actualSize()
                            ShortcutAction.FIT_WIDTH -> fitWidth()
                            ShortcutAction.RESET_VIEW_ROTATION -> resetViewRotation()
                            ShortcutAction.FLIP_VIEW_HORIZONTAL -> viewMirrored = !viewMirrored
                            ShortcutAction.OBTAIN_SCREEN_COLOR -> overlays.screenColorPickOpen = true
                            ShortcutAction.TOGGLE_RULER, ShortcutAction.TOGGLE_GRID_SNAP, ShortcutAction.TOGGLE_ALIGNMENT_GUIDES ->
                                viewToggleShortcut(action, activation.trigger == ShortcutTrigger.HOLD, settings, modes)?.let(onSettingsChange)
                            ShortcutAction.PAGE_BACK -> if (!pictureFile) stepPageHistory(forward = false)
                            ShortcutAction.PAGE_FORWARD -> if (!pictureFile) stepPageHistory(forward = true)
                            ShortcutAction.PREVIOUS_PAGE -> if (!pictureFile) document.pages.indexOfFirst { it.id == selectedPage.id }.takeIf { it > 0 }?.let { selectPageWithViewport(document.pages[it - 1].id) }
                            ShortcutAction.NEXT_PAGE -> if (!pictureFile) document.pages.indexOfFirst { it.id == selectedPage.id }.takeIf { it in 0 until document.pages.lastIndex }?.let { selectPageWithViewport(document.pages[it + 1].id) }
                            ShortcutAction.TOGGLE_BRUSH_PANEL -> toggleBrushPanel()
                            ShortcutAction.TOGGLE_LAYER_PANEL -> {
                                setLayersPanelOpen(!panelState.shown(EditorPanel.LAYERS))
                            }
                            ShortcutAction.TOGGLE_PANELS -> if (!modes.panelsHiddenByShortcut) {
                                openPanelsBeforeShortcut = panelState.layout.open
                                toolbarBeforeShortcut = settings.showToolbar
                                panelState.commit(panelState.layout.copy(open = emptySet()))
                                onSettingsChange(settings.copy(showToolbar = false))
                                modes.panelsHiddenByShortcut = true
                            } else {
                                panelState.commit(panelState.layout.copy(open = openPanelsBeforeShortcut))
                                onSettingsChange(settings.copy(showToolbar = toolbarBeforeShortcut))
                                modes.panelsHiddenByShortcut = false
                            }
                            ShortcutAction.SAVE_CHECKPOINT -> Toast.makeText(context, allChangesSavedMessage, Toast.LENGTH_SHORT).show()
                            ShortcutAction.QUICK_SLOT_1, ShortcutAction.QUICK_SLOT_2, ShortcutAction.QUICK_SLOT_3, ShortcutAction.QUICK_SLOT_4,
                            ShortcutAction.QUICK_SLOT_5, ShortcutAction.QUICK_SLOT_6, ShortcutAction.QUICK_SLOT_7, ShortcutAction.QUICK_SLOT_8 -> ToolboxQuickSlots.indexOf(action)?.let { applyQuickSlot(it, activation.trigger == ShortcutTrigger.HOLD) }
                            ShortcutAction.PREVIOUS_CEL -> runCelCommand(app.inkloom.document.CelCommand.PREVIOUS)
                            ShortcutAction.NEXT_CEL -> runCelCommand(app.inkloom.document.CelCommand.NEXT)
                            ShortcutAction.NEW_CEL -> runCelCommand(app.inkloom.document.CelCommand.NEW)
                            ShortcutAction.COMMAND -> Unit
                        }
                    },
                    onSymmetryGuideChange = { guide -> val placed = SymmetryRulerHook.take()
                        if (!updateActiveLayerDrawingGuide { it.copy(
                            symmetryCenterX = guide.centerX,
                            symmetryCenterY = guide.centerY,
                            symmetryAngleDegrees = guide.angleDegrees,
                            symmetryLines = guide.lines,
                            symmetryRotationOnly = guide.rotationOnly, symmetryMode = if (placed) SymmetryMode.LINES.name else it.symmetryMode,
                        ) }) onSettingsChange(settings.copy(symmetryCenterX = guide.centerX, symmetryCenterY = guide.centerY, symmetryAngleDegrees = guide.angleDegrees, symmetryLines = guide.lines, symmetryRotationOnly = guide.rotationOnly, symmetryMode = if (placed) SymmetryMode.LINES else settings.symmetryMode))
                    },
                    onRulerGuideChange = { guide ->
                        if (!updateActiveLayerDrawingGuide { it.copy(
                            rulerCenterX = guide.centerX,
                            rulerCenterY = guide.centerY,
                            rulerAngleDegrees = guide.angleDegrees,
                            rulerSnapDegrees = guide.snapDegrees,
                        ) }) onSettingsChange(settings.copy(rulerCenterX = guide.centerX, rulerCenterY = guide.centerY, rulerAngleDegrees = guide.angleDegrees, rulerSnapDegrees = guide.snapDegrees))
                    },
                    onCanvasGuideChange = { guide ->
                        if (!updateActiveLayerDrawingGuide { it.copy(
                            gridSnapEnabled = guide.gridSnapEnabled,
                            gridSpacing = guide.gridSpacing,
                            alignmentGuidesEnabled = guide.alignmentGuidesEnabled,
                            verticalGuideX = guide.verticalGuideX,
                            horizontalGuideY = guide.horizontalGuideY,
                        ) }) onSettingsChange(settings.copy(gridSnapEnabled = guide.gridSnapEnabled, gridSpacing = guide.gridSpacing, alignmentGuidesEnabled = guide.alignmentGuidesEnabled, verticalGuideX = guide.verticalGuideX, horizontalGuideY = guide.horizontalGuideY, viewSnap = app.inkloom.settings.ViewSnapCodec.encode(settings.viewSnapSettings.copy(originX = guide.gridOriginX, originY = guide.gridOriginY))))
                    },
                    onAppWideRulersMoved = { onSettingsChange(settings.copy(specialRulerMode = SpecialRulerMode.NONE, specialRulerEditing = false,
                        perspectiveGuideMode = PerspectiveGuideMode.NONE, perspectiveGuideEditing = false)) },
                    onSelectionActiveChanged = { selectionActive = it; selectionFeather = canvasView?.selectionFeatherPixels ?: 0f },
                    comicGuides = app.inkloom.document.ComicPageLayout.guides(document, selectedPage, settings.viewSnapSettings.comicMarks),
                    cameraFrame = animationCameraFrame,
                    shapeFigure = settings.brushFigure(document.kind.isPicture),
                ) }
                // One stable, untransformed input plane owns every pen and navigation packet.
                // A transformed AndroidView reports feedback-dependent coordinates while it is
                // itself moving under a pinch, which is the source of selection-mode jitter and
                // runaway pan. The proxy maps drawing contacts into the page exactly once.
                AndroidView(
                    factory = { InkViewportTouchProxy(it) },
                    update = { proxy ->
                        proxy.target = canvasView
                        proxy.excludedWindowBounds = modifierKeyHost.bounds.takeIf { settings.modifierKey }
                        proxy.activatePageAt = { x, y -> continuousPages && stripActivateAt(Offset(x, y)) }
                        proxy.imageAtPoint = { x, y ->
                            if (imageCanvasTransform != null || modes.viewToolActive || tool == EditorTool.ERASER) null
                            else ImageElementHitTest.find(PageCropTransform.project(selectedPage), x, y)?.id
                        }
                        proxy.onImageLongPress = { id ->
                            stopContinueFilling()
                            val projected = PageCropTransform.project(selectedPage)
                            (projected.elements.firstOrNull { it.id == id } as? PageElement.Image)?.let { image ->
                                selectedElementId = null
                                canvasView?.clearSelection()
                                imageCanvasPreview = image
                                imageCanvasTransform = ImageCanvasTransform(image, projected.width, projected.height, proxy.resources.displayMetrics.density) { preview ->
                                    imageCanvasPreview = preview
                                    canvasView?.invalidate()
                                }.also { it.mode = imageTransformMode }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                // Page turn cue: a veil over the new page fades out. It takes no input, so drawing
                // can start at once, and the canvas itself is never faded.
                val pageTurnVeil = remember(document.id) { androidx.compose.animation.core.Animatable(0f) }
                var lastShownPageId by remember(document.id) { mutableStateOf(selectedPage.id) }
                LaunchedEffect(selectedPage.id) {
                    if (selectedPage.id == lastShownPageId || continuousPages) { lastShownPageId = selectedPage.id; return@LaunchedEffect }
                    lastShownPageId = selectedPage.id
                    pageTurnVeil.snapTo(.55f)
                    pageTurnVeil.animateTo(0f, androidx.compose.animation.core.tween(180))
                }
                if (pageTurnVeil.value > 0f) Box(Modifier
                    .requiredSize(pageBox)
                    .graphicsLayer(scaleX = if (viewMirrored) -zoom else zoom, scaleY = if (viewFlippedVertically) -zoom else zoom, translationX = panX, translationY = panY, rotationZ = viewRotation)
                    .background(Workspace.copy(alpha = pageTurnVeil.value)))
                // Page objects need their own transformed interaction plane above the stable
                // full-viewport input proxy. Rendering remains in the canvas/layer compositor;
                // this transparent plane owns only object hit testing, drag and edit gestures.
                val interactionPage = remember(selectedPage) { PageCropTransform.project(selectedPage) }
                BoxWithConstraints(
                    Modifier
                        .requiredSize(pageBox)
                        .graphicsLayer(
                            scaleX = if (viewMirrored) -zoom else zoom,
                            scaleY = if (viewFlippedVertically) -zoom else zoom,
                            translationX = panX,
                            translationY = panY,
                            rotationZ = viewRotation,
                        )
                        .onGloballyPositioned { ViewSnapState.page = it }
                        .zIndex(1f),
                ) {
                    val interactionDensity = LocalDensity.current
                    val interactionWidthPx = with(interactionDensity) { maxWidth.toPx() }.coerceAtLeast(1f)
                    val interactionHeightPx = with(interactionDensity) { maxHeight.toPx() }.coerceAtLeast(1f)
                    val visibleInteractionLayers = interactionPage.layers.filter { LayerHierarchy.effectiveVisible(interactionPage.layers, it) && it.role != LayerRole.FOLDER }.mapTo(mutableSetOf(), InkLayer::id)
                    val lockedInteractionLayers = interactionPage.layers.filter { LayerHierarchy.effectiveLocked(interactionPage.layers, it) || it.role == LayerRole.FOLDER }.mapTo(mutableSetOf(), InkLayer::id)
                    val interactionLayerOrder = interactionPage.layers.mapIndexed { index, layer -> layer.id to index }.toMap()
                    val interactionLayerOpacities = interactionPage.layers.associate { it.id to it.opacity }
                    interactionPage.elements
                        .filter { it.layerId in visibleInteractionLayers }
                        .sortedBy { interactionLayerOrder[it.layerId] ?: Int.MAX_VALUE }
                        .forEach { element ->
                            ObjectElementView(
                                element = element,
                                page = interactionPage,
                                layerOpacity = interactionLayerOpacities[element.layerId] ?: 1f,
                                selected = element.id in elementSelection.all(selectedElementId),
                                editable = imageCanvasTransform == null && tool == EditorTool.SELECT && element.layerId !in lockedInteractionLayers && (settings.selectionShape != SelectionShape.OBJECT || ObjectLayerRules.takes(element, settings)),
                                canvasWidth = maxWidth,
                                canvasHeight = maxHeight,
                                canvasWidthPx = interactionWidthPx,
                                canvasHeightPx = interactionHeightPx,
                                onSelect = { selectedElementId = elementSelection.press(selectedElementId, element.id) }, onTap = { selectedElementId = elementSelection.tap(selectedElementId, element.id) },
                                onChange = { changeElement(PageCropTransform.unproject(it, selectedPage.crop)) },
                                onMove = { dx, dy -> ElementGroupMove.apply(interactionPage, elementSelection.moved(interactionPage, selectedElementId, element.id) { moveElement(it, dx, dy) }, canvasView) { onElement(document.id, selectedPage.id, PageCropTransform.unproject(it, selectedPage.crop)) } },
                                onDuplicate = { onDuplicateElement(document.id, selectedPage.id, element.id) },
                                onDelete = { removeElements(listOf(element.id)); selectedElementId = null },
                                internalLinkLabel = (element as? PageElement.Link)?.takeIf(InternalLinkTarget::isInternal)?.let { InternalLinkTarget.label(it, documents) },
                                onOpenInternalLink = openInternalLink,
                                settings = settings,
                                activeBrush = activeBrush,
                                brushSize = brushSize,
                                brushOpacity = brushOpacity,
                                brushColor = brushColor,
                                eraserPreset = settings.eraserPreset,
                                showContent = false,
                                modifier = Modifier.align(Alignment.TopStart),
                            )
                        }; ObjectSnapGuideLayer(settings, Modifier.matchParentSize(), app.inkloom.document.ComicPageLayout.guides(document, selectedPage)); ObjectLayerRulesSync(selectedPage, settings)
                }
                if (settings.modifierKey || edgeKeyboardOn(settings)) ModifierKeyButton(
                    key = modifierKeyHost.key, floating = settings.modifierKey,
                    state = modifierKeyHost.state,
                    assignment = settings.modifierKeyAssignment,
                    x = settings.modifierKeyX,
                    y = settings.modifierKeyY,
                    areaWidthPx = with(LocalDensity.current) { maxWidth.toPx() },
                    areaHeightPx = with(LocalDensity.current) { maxHeight.toPx() },
                    onPlace = { x, y -> onSettingsChange(settings.copy(modifierKeyX = x, modifierKeyY = y)) },
                    onAssign = { onSettingsChange(settings.copy(modifierKeyAssignment = it)) },
                    onBounds = { modifierKeyHost.bounds = it },
                    modifier = Modifier.align(Alignment.TopStart).zIndex(2f),
                )
                val currentPageIndex = document.pages.indexOfFirst { it.id == selectedPage.id }.coerceAtLeast(0)
                val navigatorPreferences = remember(context) { context.getSharedPreferences("inkloom_page_navigator", android.content.Context.MODE_PRIVATE) }
                var navigatorX by remember { mutableFloatStateOf(navigatorPreferences.getFloat("x", 1f).coerceIn(0f, 1f)) }
                var navigatorY by remember { mutableFloatStateOf(navigatorPreferences.getFloat("y", 1f).coerceIn(0f, 1f)) }
                var navigatorWidth by remember { mutableIntStateOf(0) }
                var navigatorHeight by remember { mutableIntStateOf(0) }
                var pageJumpOpen by remember(document.id) { mutableStateOf(false) }
                var navigatorBounds by remember { mutableStateOf(androidx.compose.ui.unit.IntRect.Zero) }
                val navigatorDensity = LocalDensity.current
                val navigatorMargin = with(navigatorDensity) { 14.dp.toPx() }
                val navigatorTravelX = (with(navigatorDensity) { maxWidth.toPx() } - navigatorWidth - navigatorMargin * 2f).coerceAtLeast(0f)
                val navigatorTravelY = (with(navigatorDensity) { maxHeight.toPx() } - navigatorHeight - navigatorMargin * 2f).coerceAtLeast(0f)
                val navigatorDescription = tr("Drag page navigator", "拖动页码导航")
                val pageJumpDescription = tr("Jump to page", "长按跳转页面")
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset((navigatorMargin + navigatorTravelX * navigatorX).roundToInt(), (navigatorMargin + navigatorTravelY * navigatorY).roundToInt()) }
                        .onGloballyPositioned {
                            navigatorWidth = it.size.width; navigatorHeight = it.size.height
                            val rect = it.boundsInWindow()
                            navigatorBounds = androidx.compose.ui.unit.IntRect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(), rect.bottom.roundToInt())
                        }
                        .pointerInput(navigatorTravelX, navigatorTravelY) {
                            detectDragGesturesAfterLongPress(
                                onDragEnd = { navigatorPreferences.edit().putFloat("x", navigatorX).putFloat("y", navigatorY).apply() },
                                onDrag = { change, amount ->
                                    change.consume()
                                    if (navigatorTravelX > 0f) navigatorX = (navigatorX + amount.x / navigatorTravelX).coerceIn(0f, 1f)
                                    if (navigatorTravelY > 0f) navigatorY = (navigatorY + amount.y / navigatorTravelY).coerceIn(0f, 1f)
                                },
                            )
                        }
                        .zIndex(2f)
                        .semantics { contentDescription = navigatorDescription },
                    shape = RoundedCornerShape(12.dp),
                    color = Paper,
                    border = CardDefaults.outlinedCardBorder(),
                    shadowElevation = 5.dp,
                ) {
                    Row(Modifier.heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Back and Forward appear only after a jump, and name the page they lead to.
                        val existingPageIds = document.pages.map(InkPage::id).toSet()
                        val pageLanguage = LocalUiLanguage.current
                        fun pageLabel(pageId: String) = pageNumberLabel(document, document.pages.indexOfFirst { it.id == pageId }, pageLanguage::text)
                        val backTarget = pageHistory.backTarget(selectedPage.id, existingPageIds)
                        val forwardTarget = pageHistory.forwardTarget(selectedPage.id, existingPageIds)
                        if (backTarget != null) {
                            val label = pageLabel(backTarget)
                            val description = tr("Back to page $label", "返回第 $label 页")
                            TextButton(onClick = { stepPageHistory(forward = false) }, contentPadding = PaddingValues(start = 8.dp, end = 6.dp),
                                modifier = Modifier.heightIn(min = 38.dp).semantics(mergeDescendants = true) { contentDescription = description }) {
                                Icon(InkloomIcons.Back, null, Modifier.size(16.dp), tint = Ink)
                                Spacer(Modifier.width(4.dp))
                                Text(label, fontSize = 11.sp, color = Ink, maxLines = 1)
                            }
                        }
                        if (forwardTarget != null) {
                            val label = pageLabel(forwardTarget)
                            IconButton(onClick = { stepPageHistory(forward = true) }, modifier = Modifier.size(38.dp)) {
                                Icon(InkloomIcons.ChevronRight, tr("Forward to page $label", "前进到第 $label 页"), Modifier.size(16.dp), tint = Ink)
                            }
                        }
                        // A flipped view must never be mistaken for the real artwork: say so, one tap restores it.
                        if (viewMirrored || viewFlippedVertically) IconButton(onClick = { viewMirrored = false; viewFlippedVertically = false },
                            modifier = Modifier.size(38.dp).background(SageContainer, RoundedCornerShape(8.dp))) {
                            Icon(if (viewMirrored) InkloomIcons.Flip else InkloomIcons.FlipVertical,
                                if (viewMirrored) tr("View flipped horizontally. Tap to restore", "视图已水平翻转，点按恢复")
                                else tr("View flipped vertically. Tap to restore", "视图已垂直翻转，点按恢复"), Modifier.size(18.dp), tint = Ink)
                        }
                        if (backTarget != null || forwardTarget != null || viewMirrored || viewFlippedVertically) VerticalDivider(Modifier.height(20.dp), color = OutlineSoft)
                        Box {
                            val shownPercent = navigatorTarget()?.pixelPercent ?: 0f
                            val zoomDescription = tr("Quick zoom", "快捷缩放")
                            TextButton(onClick = { overlays.quickZoomMenu = true }, modifier = Modifier.semantics { contentDescription = zoomDescription }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                                Text("${shownPercent.roundToInt()}%", fontSize = 11.sp, color = Ink)
                            }
                            DropdownMenu(expanded = overlays.quickZoomMenu, onDismissRequest = { overlays.quickZoomMenu = false }) {
                                listOf(75, 90, 100, 110, 125).forEach { percent ->
                                    StudioMenuItem(text = { Text("$percent%") }, onClick = {
                                        val view = canvasView
                                        if (view != null && view.width > 0) {
                                            val target = percent / 100f * PageCropTransform.visibleWidth(selectedPage) / view.width
                                            applyViewport(ViewportTransform.zoomAroundScreen(ViewportState(zoom, panX, panY, viewRotation), target / zoom.coerceAtLeast(.001f), 0f, 0f, geometry = currentViewportGeometry()))
                                        }
                                        overlays.quickZoomMenu = false
                                    })
                                }
                                StudioMenuItem(text = { Text(tr("Fit page", "适合页面")) }, onClick = { fitPage(); overlays.quickZoomMenu = false })
                            }
                        }

                        // A picture has one page: the pill keeps only its zoom.
                        if (!pictureFile) {
                        IconButton(
                            onClick = { document.pages.getOrNull(currentPageIndex - 1)?.let { selectPageWithViewport(it.id) } },
                            enabled = currentPageIndex > 0,
                            modifier = Modifier.size(38.dp),
                        ) { Icon(InkloomIcons.ChevronUp, tr("Previous page", "上一页"), Modifier.size(20.dp)) }
                        Text(
                            "${currentPageIndex + 1}/${document.pages.size}",
                            Modifier
                                .combinedClickable(onClick = { pageJumpOpen = true }, onLongClick = { pageJumpOpen = true })
                                .semantics { contentDescription = pageJumpDescription }
                                .padding(horizontal = 6.dp, vertical = 11.dp),
                            fontSize = 10.sp,
                            color = MutedInk,
                        )
                        IconButton(
                            onClick = {
                                val next = document.pages.getOrNull(currentPageIndex + 1)
                                if (next != null) selectPageWithViewport(next.id)
                                else onAppendCurrentPage(selectedPage.id)
                            },
                            modifier = Modifier.size(38.dp),
                        ) {
                            val atLastPage = currentPageIndex == document.pages.lastIndex
                            Icon(
                                if (atLastPage) InkloomIcons.Plus else InkloomIcons.ChevronDown,
                                if (atLastPage) tr("Add page using current template", "按当前模板新增页") else tr("Next page", "下一页"),
                                Modifier.size(20.dp),
                            )
                        }
                        }
                    }
                }
                if (pageJumpOpen && !pictureFile) PageJumpPopup(document, selectedPage.id, navigatorBounds, LocalUiLanguage.current,
                    onSelect = { jumpToPage(it); pageJumpOpen = false }, onDismiss = { pageJumpOpen = false })
                val dockAlignment = when (settings.toolbarDock) {
                    ToolbarDock.TOP -> Alignment.TopStart
                    ToolbarDock.BOTTOM -> Alignment.BottomStart
                    ToolbarDock.LEFT -> Alignment.TopStart
                    ToolbarDock.RIGHT -> Alignment.TopEnd
                    ToolbarDock.FREE -> Alignment.TopStart
                }
                // Docked, the toolbar moves out of the page area into the column reserved for it, along the whole edge.
                val dockPlacement = when (settings.toolbarDock) {
                    ToolbarDock.LEFT -> Modifier.offset { androidx.compose.ui.unit.IntOffset(-measuredToolbarWidth.dp.roundToPx(), 0) }.fillMaxHeight()
                    ToolbarDock.RIGHT -> Modifier.offset { androidx.compose.ui.unit.IntOffset(measuredToolbarWidth.dp.roundToPx(), 0) }.fillMaxHeight()
                    ToolbarDock.TOP -> Modifier.offset { androidx.compose.ui.unit.IntOffset(0, -measuredToolbarHeight.dp.roundToPx()) }.fillMaxWidth()
                    ToolbarDock.BOTTOM -> Modifier.offset { androidx.compose.ui.unit.IntOffset(0, measuredToolbarHeight.dp.roundToPx()) }.fillMaxWidth()
                    ToolbarDock.FREE -> Modifier
                }
                val boundedToolbarPosition = FloatingToolbarPlacement.clamp(toolbarX, toolbarY,
                    toolbarAreaWidth.value, toolbarAreaHeight.value, dockVertical,
                    measuredToolbarWidth, measuredToolbarHeight)
                // Rendering is clamped to the temporary viewport; retain the saved position
                // through keyboard appearance and rotation until the user actually moves it.
                val toolbarSnapPreview = if (toolbarDragOrigin != null && toolbarDragTravel >= 24f)
                    FloatingToolbarPlacement.snapTarget(FloatingToolbarPosition(toolbarX, toolbarY),
                        toolbarAreaWidth.value, toolbarAreaHeight.value, dockVertical,
                        measuredToolbarWidth, measuredToolbarHeight) else ToolbarDock.FREE
                if (toolbarSnapPreview != ToolbarDock.FREE) {
                    val preview = when (toolbarSnapPreview) {
                        ToolbarDock.LEFT -> Modifier.align(Alignment.CenterStart).width(2.dp).fillMaxHeight()
                        ToolbarDock.RIGHT -> Modifier.align(Alignment.CenterEnd).width(2.dp).fillMaxHeight()
                        ToolbarDock.TOP -> Modifier.align(Alignment.TopCenter).height(2.dp).fillMaxWidth()
                        ToolbarDock.BOTTOM -> Modifier.align(Alignment.BottomCenter).height(2.dp).fillMaxWidth()
                        ToolbarDock.FREE -> Modifier
                    }
                    Box(preview.zIndex(4f).background(Ink))
                }
                // Choosing a tool, from the rail or the quick palette.
                fun chooseTool(chosen: EditorTool) {
                    // The palette is greyed out while a transform is open; shortcuts wait for it too.
                    if (selectionTransformState != null) return
                    if (chosen == EditorTool.SELECT && tool == EditorTool.SELECT) {
                        finishSelectionTool(deselect = true)
                        return
                    }
                    exitCanvasNavigation()
                    if (chosen != tool) leaveLockedBrush(null)
                    if (chosen == EditorTool.SELECT) rememberSelectionReturnTarget()
                    if (chosen == EditorTool.EYEDROPPER && tool != EditorTool.EYEDROPPER) {
                        rememberDrawingSelection()
                    }
                    tool = chosen; canvasView?.tool = chosen
                    when (chosen) {
                        EditorTool.PEN -> {
                            val remembered = activeBrush?.takeUnless(BrushRoleClassifier::isEraser)
                                ?: brushes.filterNot(BrushRoleClassifier::isEraser).maxByOrNull(ImportedBrush::lastUsedAt)
                            activeBrush = remembered
                            selectedBrushId = remembered?.id
                            brushOpacity = savedBrushOpacity(remembered, remembered?.defaultOpacity ?: settings.penOpacity, EditorTool.PEN)
                            brushSize = savedBrushSize(remembered, remembered?.defaultSize ?: settings.penSize, EditorTool.PEN)
                            remembered?.let { onSettingsChange(settings.copy(persistentDrawingTool = EditorTool.PEN, persistentBrushPresetId = it.id)) }
                        }
                        EditorTool.HIGHLIGHTER -> { activeBrush = null; selectedBrushId = null; brushOpacity = savedBrushOpacity(null, settings.highlighterOpacity, EditorTool.HIGHLIGHTER); brushSize = savedBrushSize(null, settings.highlighterSize, EditorTool.HIGHLIGHTER) }
                        EditorTool.ERASER -> {
                            val remembered = activeBrush?.takeIf(BrushRoleClassifier::isEraser)
                                ?: availableBrushes.firstOrNull { it.id == brushUsage.lastEraserBrushId && !it.hidden &&
                                    (BrushRoleClassifier.isEraser(it) ||
                                        (brushUsage.eraserUsesPaintTip && BrushToolTipReuse.forEraser(it.v5PresetJson).isSuccess)) }
                                ?: brushes.filter(BrushRoleClassifier::isEraser).maxByOrNull(ImportedBrush::lastUsedAt)
                                ?: systemBrushCatalog().first { BrushRoleClassifier.isEraser(it) }
                            activeBrush = remembered
                            selectedBrushId = remembered?.id
                            brushOpacity = savedBrushOpacity(remembered, remembered?.defaultOpacity ?: settings.eraserPreset.opacity, EditorTool.ERASER)
                            brushSize = savedBrushSize(remembered, remembered?.defaultSize ?: settings.eraserSize, EditorTool.ERASER)
                            // The rail is the only eraser button: remember it across restarts.
                            onSettingsChange(settings.copy(persistentDrawingTool = EditorTool.ERASER, persistentBrushPresetId = remembered.id))
                        }
                        EditorTool.SMUDGE -> {
                            val remembered = availableBrushes.firstOrNull { brushUsage.smudgeUsesPaintTip &&
                                it.id == brushUsage.lastSmudgeBrushId && !it.hidden &&
                                BrushToolTipReuse.forSmudge(it.v5PresetJson).isSuccess }
                                ?: activeBrush?.takeIf(BrushRoleClassifier::isBlend)
                                ?: availableBrushes.firstOrNull { it.id == brushUsage.lastSmudgeBrushId && BrushRoleClassifier.isBlend(it) }
                                ?: systemBrushCatalog().first(BrushRoleClassifier::isBlend)
                            activeBrush = remembered; selectedBrushId = remembered.id
                            brushOpacity = savedBrushOpacity(remembered, remembered.defaultOpacity, EditorTool.SMUDGE)
                            brushSize = savedBrushSize(remembered, remembered.defaultSize, EditorTool.SMUDGE)
                        }
                        EditorTool.LIQUIFY -> {
                            val remembered = activeBrush?.takeIf(BrushRoleClassifier::isLiquify) ?: systemBrushCatalog().first(BrushRoleClassifier::isLiquify)
                            activeBrush = remembered; selectedBrushId = remembered.id
                            brushOpacity = savedBrushOpacity(remembered, 1f, EditorTool.LIQUIFY)
                            brushSize = savedBrushSize(remembered, remembered.defaultSize, EditorTool.LIQUIFY)
                        }
                        EditorTool.SHAPE -> {
                            // Direct draw figures paint with the last drawing brush, at the shape tool's own size and opacity.
                            if (settings.brushFigure(document.kind.isPicture) != null) {
                                val remembered = activeBrush?.takeIf { BrushRoleClassifier.editorTool(it) == EditorTool.PEN }
                                    ?: brushes.filter { BrushRoleClassifier.editorTool(it) == EditorTool.PEN }.maxByOrNull(ImportedBrush::lastUsedAt)
                                activeBrush = remembered
                                selectedBrushId = remembered?.id
                                brushOpacity = savedBrushOpacity(remembered, savedBrushOpacity(remembered, remembered?.defaultOpacity ?: settings.penOpacity, EditorTool.PEN), EditorTool.SHAPE)
                                brushSize = savedBrushSize(remembered, savedBrushSize(remembered, remembered?.defaultSize ?: settings.penSize, EditorTool.PEN), EditorTool.SHAPE)
                            }
                        }
                        EditorTool.TEXT -> { insertText = ""; overlays.textInsertOpen = true }
                        EditorTool.NOTE -> { insertText = ""; overlays.stickyInsertOpen = true }
                        EditorTool.LINK -> { insertLinkTitle = ""; insertLinkUrl = ""; overlays.linkInsertOpen = true }
                        EditorTool.IMAGE -> { overlays.imageInsertOpen = true; tool = EditorTool.SELECT }
                        else -> Unit
                    }
                    syncCanvasInput(prepareAssets = activeBrush != null)
                }
                fun pickBrushKind(kind: BrushToolKind) {
                    if (selectionTransformState != null) return
                    when (val pick = brushKindPick(kind, activeBrush, settings, availableBrushes)) { is BrushKindPick.Tool -> chooseTool(pick.tool); is BrushKindPick.Brush -> selectWorkspaceBrush(pick.brush) }
                    // The brushes panel follows to the picked brush's category.
                    showBrushCategory(activeBrush)
                }
                toolPicks.tool = ::chooseTool; toolPicks.kind = ::pickBrushKind
                if (settings.showToolbar) CompositionLocalProvider(LocalSelectionTools provides selectionTools(), LocalBrushKindRail provides BrushKindRail(BrushToolKinds.current(tool, activeBrush, settings.brushGroupKinds), ::pickBrushKind), LocalOpenBrushPopup provides ::openBrushPopup, LocalOpenToolPopup provides { _, anchor, side -> openToolPopup(anchor, side) }, LocalCustomizeToolRail provides { toolRailOrganizerOpen = true }) { ToolDock(tool = tool, toolPaletteLayout = settings.toolPaletteLayout, onTool = ::chooseTool, onUndo = { canvasView?.undo() }, onRedo = { canvasView?.redo() }, referenceTarget = settings.referenceTarget, onReferenceTarget = { onSettingsChange(settings.copy(referenceTarget = it)) }, correctLineMode = settings.correctLineMode, correctLineAmount = settings.correctLineAmount, onCorrectLineMode = { onSettingsChange(settings.copy(correctLineMode = it)) }, onCorrectLineAmount = { onSettingsChange(settings.copy(correctLineAmount = it.coerceIn(0f, 1f))) }, eraserPreset = settings.eraserPreset, onEraserPreset = { preset -> onSettingsChange(settings.copy(eraserPreset = preset)) }, rulerEnabled = settings.rulerEnabled, rulerSnapDegrees = settings.rulerSnapDegrees, onToggleRuler = { onSettingsChange(settings.copy(rulerEnabled = !settings.rulerEnabled)) }, onRulerSnap = { onSettingsChange(settings.copy(rulerSnapDegrees = it)) }, onResetRuler = { onSettingsChange(settings.copy(rulerCenterX = .5f, rulerCenterY = .5f, rulerAngleDegrees = 0f)) }, gridSnapEnabled = viewSnapOn(CommandCatalog.SHOW_GRID, settings), gridSpacing = settings.gridSpacing, alignmentGuidesEnabled = settings.alignmentGuidesEnabled, onToggleGridSnap = { toggledViewSnap(CommandCatalog.SHOW_GRID, settings)?.let(onSettingsChange) }, onGridSpacing = { onSettingsChange(settings.copy(gridSpacing = it)) }, onToggleAlignmentGuides = { onSettingsChange(settings.copy(alignmentGuidesEnabled = !settings.alignmentGuidesEnabled)) }, onResetAlignmentGuides = { onSettingsChange(settings.copy(verticalGuideX = .5f, horizontalGuideY = .5f)) }, onDragStart = {
                    toolbarDragOrigin = Triple(settings.toolbarDock, toolbarX, toolbarY)
                    toolbarDragTravel = 0f
                    if (settings.toolbarDock == ToolbarDock.FREE) {
                        toolbarX = boundedToolbarPosition.xDp; toolbarY = boundedToolbarPosition.yDp
                    }
                    if (settings.toolbarDock != ToolbarDock.FREE) {
                        // Undocked, the toolbar floats over the whole area, including the column it used.
                        val origin = FloatingToolbarPlacement.dockOrigin(settings.toolbarDock,
                            toolbarAreaWidth.value + if (dockVertical) measuredToolbarWidth else 0f,
                            toolbarAreaHeight.value + if (dockVertical) 0f else measuredToolbarHeight, measuredToolbarWidth, measuredToolbarHeight)
                        toolbarX = origin.xDp; toolbarY = origin.yDp
                        onSettingsChange(settings.copy(toolbarDock = ToolbarDock.FREE,
                            toolbarOffsetXDp = toolbarX, toolbarOffsetYDp = toolbarY))
                    }
                }, onDrag = { dx, dy ->
                    toolbarDragTravel += kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat() / editorDensity.density
                    val next = FloatingToolbarPlacement.clamp(toolbarX + dx / editorDensity.density, toolbarY + dy / editorDensity.density,
                        toolbarAreaWidth.value, toolbarAreaHeight.value, dockVertical, measuredToolbarWidth, measuredToolbarHeight)
                    toolbarX = next.xDp
                    toolbarY = next.yDp
                }, onDragEnd = {
                    val target = if (toolbarDragTravel >= 24f) FloatingToolbarPlacement.snapTarget(
                        FloatingToolbarPosition(toolbarX, toolbarY), toolbarAreaWidth.value, toolbarAreaHeight.value,
                        dockVertical, measuredToolbarWidth, measuredToolbarHeight) else ToolbarDock.FREE
                    onSettingsChange(settings.copy(toolbarDock = target, toolbarOffsetXDp = toolbarX,
                        toolbarOffsetYDp = toolbarY, verticalToolbar = dockVertical))
                    toolbarDragOrigin = null; toolbarDragTravel = 0f
                }, onDragCancel = {
                    toolbarDragOrigin?.let { (dock, x, y) ->
                        toolbarX = x; toolbarY = y
                        onSettingsChange(settings.copy(toolbarDock = dock, toolbarOffsetXDp = x, toolbarOffsetYDp = y))
                    }
                    toolbarDragOrigin = null; toolbarDragTravel = 0f
                }, layoutLocked = panelState.layout.locked, vertical = dockVertical, brushSize = brushSize, brushOpacity = brushOpacity, brushColor = brushColor, brushes = brushes, selectedBrushId = selectedBrushId, onBrushPreset = ::selectWorkspaceBrush, onSize = { raw ->
                    changeCurrentBrushSize(raw)
                }, onOpacity = { raw ->
                    changeCurrentBrushOpacity(raw)
                }, onColor = ::changeBrushColor, symmetryMode = settings.symmetryMode, onSymmetryMode = { onSettingsChange(settings.copy(symmetryMode = it)) }, symmetryLines = (selectedPage.layers.firstOrNull { it.id == activeLayerId && it.drawingAssist }?.drawingGuide).let { guide ->
                    SymmetryLinesSetting(guide?.symmetryLines ?: settings.symmetryLines, guide?.symmetryRotationOnly ?: settings.symmetryRotationOnly) { lines, rotationOnly ->
                        if (!updateActiveLayerDrawingGuide { it.copy(symmetryLines = lines, symmetryRotationOnly = rotationOnly) })
                            onSettingsChange(settings.copy(symmetryLines = lines, symmetryRotationOnly = rotationOnly))
                    }
                }, gradientControls = { GradientToolControls(settings, brushColor, backgroundColor, ::changeBrushColor, onSettingsChange, { gradientImportPicker.launch(arrayOf("application/json", GradientPresetLibraryCodec.MIME_TYPE, "*/*")) }, { gradientExportPicker.launch("Inkloom-gradients.json") }) }, liquifyControls = { LiquifyToolControls(settings, onSettingsChange) }, docked = toolbarDocked, sideColumn = !settings.contextBar && settings.showToolOptions, modifier = Modifier.align(dockAlignment).then(dockPlacement).toolPaletteLocked(selectionTransformState != null).graphicsLayer(translationX = if (settings.toolbarDock == ToolbarDock.FREE) with(editorDensity) { boundedToolbarPosition.xDp.dp.toPx() } else 0f, translationY = if (settings.toolbarDock == ToolbarDock.FREE) with(editorDensity) { boundedToolbarPosition.yDp.dp.toPx() } else 0f).onGloballyPositioned {
                    val width = it.size.width / editorDensity.density
                    val height = it.size.height / editorDensity.density
                    if (kotlin.math.abs(measuredToolbarWidth - width) > .5f) measuredToolbarWidth = width
                    if (kotlin.math.abs(measuredToolbarHeight - height) > .5f) measuredToolbarHeight = height
                }) }
                if (savedSelectionsOpen) SavedSelectionsPanel(
                    selectedPage.savedSelections, assets, settings.language, selectionActive,
                    onSave = {
                        canvasView?.commitSelectionContour()
                        canvasView?.selectionMaskSurfaceSnapshot()?.takeUnless { it.isEmpty }?.let { mask ->
                            runCatching {
                                val reference = assets.saveMaskTileSurface(mask)
                                try {
                                    val entry = app.inkloom.document.SavedSelection(name = trSelectionName + " ${selectedPage.savedSelections.size + 1}", surface = reference, crop = selectedPage.crop)
                                    val before = selectedPage.savedSelections
                                    val after = before + entry
                                    onSetSavedSelections(document.id, selectedPage.id, after)
                                    canvasView?.let { view ->
                                        val releaseHistoryAsset = assets.retainHistoryAssets(listOf(entry.surface.assetPath))
                                        view.recordExternalEdit(
                                            undo = { onSetSavedSelections(document.id, selectedPage.id, before) },
                                            redo = { onSetSavedSelections(document.id, selectedPage.id, after) },
                                            dispose = releaseHistoryAsset, step = HistoryStep.SELECTION,
                                        )
                                    }
                                } finally { assets.releaseAssetReservation(reference.assetPath) }
                            }.onFailure { Toast.makeText(context, selectionSaveError, Toast.LENGTH_LONG).show() }
                        }
                    },
                    onLoad = { entry, mode ->
                        runCatching {
                            val current = requireNotNull(canvasView?.selectionMaskSurfaceSnapshot())
                            val mask = app.inkloom.document.SavedSelectionGeometry.projected(assets.loadMaskTileSurface(entry.surface).snapshot(), entry.rotationQuarterTurns, entry.crop, selectedPage.crop, current.logicalWidth, current.logicalHeight)
                            check(canvasView?.loadSavedSelection(mask, mode) == true)
                            savedSelectionsOpen = false
                        }.onFailure { Toast.makeText(context, selectionLoadError, Toast.LENGTH_LONG).show() }
                    },
                    onRename = { entry, name ->
                        val before = selectedPage.savedSelections
                        val after = before.map { if (it.id == entry.id) it.copy(name = name) else it }
                        if (before != after) {
                            onSetSavedSelections(document.id, selectedPage.id, after)
                            canvasView?.recordExternalEdit(
                                undo = { onSetSavedSelections(document.id, selectedPage.id, before) },
                                redo = { onSetSavedSelections(document.id, selectedPage.id, after) }, step = HistoryStep.SELECTION,
                            )
                        }
                    },
                    onDelete = { entry ->
                        val before = selectedPage.savedSelections
                        val after = before.filterNot { it.id == entry.id }
                        if (before != after) {
                            onSetSavedSelections(document.id, selectedPage.id, after)
                            canvasView?.let { view ->
                                val releaseHistoryAsset = assets.retainHistoryAssets(listOf(entry.surface.assetPath))
                                view.recordExternalEdit(
                                    undo = { onSetSavedSelections(document.id, selectedPage.id, before) },
                                    redo = { onSetSavedSelections(document.id, selectedPage.id, after) },
                                    dispose = releaseHistoryAsset, step = HistoryStep.SELECTION,
                                )
                            }
                        }
                    },
                    onDismiss = { savedSelectionsOpen = false },
                )
                if (searchFocus != null && documentSearchHits.isNotEmpty()) {
                    val current = documentSearchHits.indexOfFirst { it.second == searchFocus }.coerceAtLeast(0)
                    Surface(Modifier.align(Alignment.TopCenter).padding(top = 12.dp), color = Workspace, shape = RoundedCornerShape(12.dp), shadowElevation = 3.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { PageSearch.nextIndex(current, documentSearchHits.size, -1)?.let { index ->
                                val (page, hit) = documentSearchHits[index]; searchFocus = hit; jumpToPage(page.id)
                            } }) { Icon(InkloomIcons.ChevronUp, tr("Previous search match", "上一个搜索命中")) }
                            Text("${current + 1} / ${documentSearchHits.size}", fontSize = 12.sp)
                            IconButton(onClick = { PageSearch.nextIndex(current, documentSearchHits.size, 1)?.let { index ->
                                val (page, hit) = documentSearchHits[index]; searchFocus = hit; jumpToPage(page.id)
                            } }) { Icon(InkloomIcons.ChevronDown, tr("Next search match", "下一个搜索命中")) }
                            IconButton(onClick = { searchFocus = null }) { Icon(InkloomIcons.Close, tr("Close search navigation", "关闭搜索导航")) }
                        }
                    }
                }
                if (layerPickMode) Surface(
                    Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                    shape = RoundedCornerShape(12.dp), color = Paper, shadowElevation = 3.dp,
                ) {
                    val hovered = selectedPage.layers.firstOrNull { it.id == layerPickPreviewId }
                    Text(
                        hovered?.let { tr("Pick layer: ", "点取图层：") + it.name }
                            ?: tr("Tap visible artwork to choose its layer", "点击可见画面选择所属图层"),
                        Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = Ink,
                    )
                }
                if (layerPickCandidates.isNotEmpty()) StudioDialog(
                    onDismissRequest = { layerPickCandidates = emptyList() },
                    title = { Text(tr("Choose layer", "选择图层")) },
                    text = { Column { layerPickCandidates.forEach { id ->
                        selectedPage.layers.firstOrNull { it.id == id }?.let { layer ->
                            TextButton(onClick = { selectLayerTarget(id); layerPickCandidates = emptyList() }) {
                                Text(layer.name + if (LayerHierarchy.effectiveLocked(selectedPage.layers, layer))
                                    tr(" · locked", " · 已锁定") else "")
                            }
                        }
                    } } },
                    confirmButton = { TextButton(onClick = { layerPickCandidates = emptyList() }) { Text(tr("Cancel", "取消")) } },
                )
                // The selection launcher stays with the selection whatever the tool; the selection tool also keeps its menu and exit.
                val launcherShown = settings.viewSnapSettings.selectionLauncher || (selectionActive && SelectionLauncherRequests.needsLauncher)
                if ((tool == EditorTool.SELECT || (selectionActive && launcherShown)) && imageCanvasTransform == null && selectionTransformState == null) SelectionStudioPanel(
                    hasSelection = selectionActive && launcherShown, selectionTool = tool == EditorTool.SELECT,
                    actions = SelectionLauncherActions(
                        onClear = { canvasView?.clearSelection() },
                        onInvert = { selectedElementId = null; canvasView?.invertSelection() },
                        onExpand = { width, rounded -> canvasView?.expandSelection(width, rounded) },
                        onShrink = { width, rounded -> canvasView?.shrinkSelection(width, rounded) },
                        onBorder = { canvasView?.borderSelection(it) },
                        onFeather = { value -> if (canvasView?.featherSelection(value) == true) selectionFeather = value },
                        onBeginFeather = {
                            selectionFeather = canvasView?.selectionFeatherPixels ?: 0f
                            canvasView?.beginSelectionFeather() == true
                        },
                        onFinishFeather = { apply ->
                            canvasView?.finishSelectionFeather(apply)
                            selectionFeather = canvasView?.selectionFeatherPixels ?: 0f
                        },
                        onFill = { canvasView?.fillSelection() },
                        onDelete = { canvasView?.deleteSelection() },
                        onDeleteOutside = { canvasView?.deleteOutsideSelection() },
                        onCopy = { canvasView?.requestSelectionLayerTransfer(false) },
                        onCut = { canvasView?.requestSelectionLayerTransfer(true) },
                        onTransform = { canvasView?.enterFreeTransform() },
                        onStroke = { width, placement, color, opacity -> canvasView?.strokeSelection(width, placement, color, opacity) == true },
                        onSelectAll = { canvasView?.selectAllEditableStrokes(if (selectedPage.infinite) infiniteContent(selectedPage) else null) },
                        onClipboardCopy = { clipboard().copy(cut = false) },
                        onPaste = { clipboard().paste(atViewCenter = false) },
                        onPasteAtView = { clipboard().paste(atViewCenter = true) },
                        onSaveLoad = { savedSelectionsOpen = true },
                        onQuickMask = ::toggleQuickMask,
                        onColorFill = { if (canvasView?.setSelectionColorFill(!selectionColorFill) == true) selectionColorFill = !selectionColorFill },
                        onDone = { finishSelectionTool(deselect = false) },
                        onDeselect = { finishSelectionTool(deselect = true) },
                        onCrop = { fitCanvasToSelection(canvasView, context, settings.language, appearanceScope, { currentAppearancePage }, maskAssets,
                                { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }, ::fitPage) },
                        onNewTone = { createGeneratedLayer(GeneratedLayerKind.TONE) },
                    ),
                    layout = SelectionLauncherLayoutInput(settings, onSettingsChange, commandHost.registry),
                    colorFill = selectionColorFill, quickMask = quickMaskActive,
                    featherPixels = selectionFeather,
                    strokeColor = brushColor, strokeOpacity = brushOpacity,
                    positionX = settings.selectionStudioXDp,
                    positionY = settings.selectionStudioYDp,
                    onPosition = { x,y -> onSettingsChange(settings.copy(selectionStudioXDp=x,selectionStudioYDp=y)) },
                    modifier = Modifier.fillMaxSize().zIndex(4f),
                    // Above the context bar, which holds the selection tool's mode and tolerance.
                    bottomClearance = if (settings.contextBar && settings.showToolOptions && settings.showToolbar && tool in ContextBarTools)
                        (52f + ContextBarPlacement.MARGIN_DP).dp else 0.dp,
                )
                selectionTransformState?.let { state ->
                    if (settings.viewSnapSettings.transformLauncher) SelectionTransformToolbar(state, settings.language,
                        interpolation = if (selectedPage.pixelArt) app.inkloom.engine.v5.tools.SelectionInterpolation.NEAREST else settings.selectionInterpolation,
                        onInterpolation = { if (!selectedPage.pixelArt) onSettingsChange(settings.copy(selectionInterpolation = it)) },
                        onMode = { canvasView?.setSelectionTransformMode(it) },
                        onScale = { w, h, a -> canvasView?.setSelectionTransformScale(w, h, a) },
                        onResetPivot = { canvasView?.resetSelectionTransformPivot() },
                        onPivotEditing = { canvasView?.setSelectionPivotEditing(it) },
                        onSkewBy = { dx, dy -> canvasView?.skewSelectionBy(dx, dy) },
                        onMeshDensity = { columns, rows -> canvasView?.setSelectionMeshDensity(columns, rows) },
                        onClearPuppetPins = { canvasView?.clearSelectionPuppetPins() },
                        onReference = { canvasView?.setSelectionAlignmentReference(it) },
                        onAlign = { canvasView?.alignSelectionToCanvas(it) },
                        onDistribute = { horizontal, mode -> canvasView?.distributeSelectionLayers(horizontal, mode) },
                        onFlip = { canvasView?.flipSelection(it) },
                        onReset = { canvasView?.resetSelectionTransform() },
                        onSnap = { snap -> onSettingsChange(settings.copy(canvasPreferences = app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences).copy(moveSnap = snap).encode())) },
                        onMagnetics = { canvasView?.setSelectionMagnetics(it) },
                        onKeepOriginal = { canvasView?.setSelectionTransformKeepOriginal(it) },
                        onFrameOnly = { canvasView?.setSelectionTransformFrameOnly(it) },
                        onFinish = { canvasView?.finishSelectionTransform(apply = it) },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 54.dp).zIndex(4f),
                        alignToTextPixels = settings.alignToTextPixels, alignToVectorPaths = settings.alignToVectorPaths,
                        onAlignBounds = { text, vector -> onSettingsChange(settings.copy(alignToTextPixels = text, alignToVectorPaths = vector)) },
                    )
                }
                imageCanvasTransform?.let { session ->
                    Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).zIndex(4f),
                        shape = RoundedCornerShape(12.dp), color = Paper, shadowElevation = 5.dp) {
                        Row(Modifier.padding(horizontal = 8.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { finishImageTransform(false) }) { Text(tr("Cancel transform", "取消变换")) }
                            ImageTransformMode.entries.forEach { mode ->
                                StudioFilterChip(selected = imageTransformMode == mode, onClick = { imageTransformMode = mode; session.mode = mode },
                                    label = { Text(if (mode == ImageTransformMode.FREEFORM) tr("Freeform", "自由变换") else tr("Uniform", "等比变换")) })
                            }
                            Text("${session.current.width.toInt()} × ${session.current.height.toInt()} · ${session.current.rotationDegrees.toInt()}°", Modifier.padding(8.dp), fontSize = 11.sp)
                            TextButton(onClick = { imageTransformId = session.original.id }) { Text(tr("Properties", "属性")) }
                            TextButton(onClick = session::reset) { Text(tr("Reset transform", "重置变换")) }
                            TextButton(onClick = { finishImageTransform(true) }) { Text(tr("Apply transform", "应用变换")) }
                        }
                    }
                }
                // The Object tool's bar for the vector lines it picked.
                canvasView?.takeIf { tool == EditorTool.SELECT && settings.selectionShape == SelectionShape.OBJECT && settings.viewSnapSettings.objectLauncher }?.let { view ->
                    VectorLinePickBar(view, brushColor, Modifier.align(Alignment.BottomCenter).padding(bottom = ContextBarPlacement.MARGIN_DP.dp).zIndex(4f))
                }
                canvasView?.takeIf { tool == EditorTool.GRADIENT }?.let { GradientDraftBar(it, Modifier.align(Alignment.BottomCenter).padding(bottom = 68.dp).zIndex(4f)) }
                DrawingToolBar(tool, settings, brushSize, brushOpacity, activeBrush?.id, ::changeCurrentBrushSize, ::changeCurrentBrushOpacity, onSettingsChange, panelState.layout.locked, Modifier.matchParentSize())
                if (settings.contextBar && settings.showToolOptions && settings.showToolbar && tool in ContextBarTools) {
                    BoxWithConstraints(Modifier.matchParentSize()) {
                    val areaWidth = maxWidth.value
                    val areaHeight = maxHeight.value
                    var barSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
                    val density = LocalDensity.current.density
                    fun area(x: Float, y: Float, rule: (Float, Float, Float, Float, Float, Float) -> Pair<Float, Float>) =
                        rule(x, y, areaWidth, areaHeight, barSize.width / density, barSize.height / density)
                    var barX by remember(settings.contextBarXDp) { mutableFloatStateOf(settings.contextBarXDp) }
                    var barY by remember(settings.contextBarYDp) { mutableFloatStateOf(settings.contextBarYDp) }
                    // A window resized, or a place saved on a larger screen, still shows the whole bar.
                    val (shownX, shownY) = if (barSize == androidx.compose.ui.unit.IntSize.Zero) barX to barY else area(barX, barY, ContextBarPlacement::bounded)
                    val pixelBar = document?.kind == app.inkloom.document.DocumentKind.PIXEL && tool != EditorTool.SMUDGE
                    ContextBar(
                        toolIcon = if (tool in ContextBarBrushTools) InkloomIcons.forTool(tool) else currentSubtoolIcon(tool, settings, subtoolActions()),
                        toolName = if (tool in ContextBarBrushTools) activeBrush?.name ?: toolLabel(tool, settings.language)
                            else currentSubtoolLabel(tool, settings, subtoolActions()),
                        onToolName = { openToolPopup(contextToolBounds[0], BrushPopupSide.ABOVE_OR_BELOW) },
                        onToolNameBounds = { contextToolBounds[0] = it.roundToIntRect() },
                        size = brushSize, onSize = ::changeCurrentBrushSize,
                        opacity = brushOpacity, onOpacity = ::changeCurrentBrushOpacity,
                        onChangeFinished = {},
                        onDrag = { dx, dy -> area(barX + dx / density, barY + dy / density, ContextBarPlacement::bounded).let { (x, y) -> barX = x; barY = y } },
                        onDragEnd = {
                            val (x, y) = area(barX, barY, ContextBarPlacement::released)
                            barX = x; barY = y
                            onSettingsChange(settings.copy(contextBarXDp = x, contextBarYDp = y))
                        },
                        locked = panelState.layout.locked,
                        sizeAndOpacity = tool in ContextBarSizedTools,
                        pixelSizes = pixelBar,
                        sizePresets = if (pixelBar) settings.contextBarPixelSizePresets else settings.contextBarSizePresets,
                        onSizePresets = { presets ->
                            onSettingsChange(if (pixelBar) settings.copy(contextBarPixelSizePresets = presets) else settings.copy(contextBarSizePresets = presets))
                        },
                        extra = {
                            val barRows = toolSettings(tool, toolSettingsInput()).filterNot { tool in ContextBarSizedTools &&
                                (it.id == app.inkloom.settings.ToolPropertyPins.SIZE || it.id == app.inkloom.settings.ToolPropertyPins.OPACITY) }
                            contextBarSettings(barRows, settings.toolPropertyPins.pinned(tool, barRows.map(ToolSetting::id)), contextBarSettingRoom(areaWidth)).forEach { row ->
                                key(row.id) { row.compact?.invoke() }
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ContextBarPlacement.MARGIN_DP.dp)
                            .onSizeChanged { barSize = it }
                            .offset { androidx.compose.ui.unit.IntOffset((shownX * density).roundToInt(), (shownY * density).roundToInt()) },
                    )
                    }
                }
                // Every bindable command, run by shortcuts, the quick palette and auto actions.
                val bridge = LocalEditorBridge.current
                commandHost.update(settings.autoActions) { onRun ->
                    editorCommandRegistry(EditorCommandHandlers(
                        shortcut = commandHost::dispatch,
                        chooseTool = ::chooseTool,
                        tool = { tool },
                        panelActive = panelState::isActive,
                        pixelArt = { selectedPage.pixelArt },
                        canFlipCanvas = { app.inkloom.document.CanvasOrientation.canFlip(storedPage) },
                        infiniteCanvas = { storedPage.infinite },
                        toggleInfiniteCanvas = {
                            val page = currentAppearancePage
                            when {
                                page.infinite -> applyPlainPageEdit { it.copy(infinite = false) }
                                document.kind != app.inkloom.document.DocumentKind.CANVAS || document.pages.size != 1 || document.comic != null ->
                                    Toast.makeText(context, settings.language.text("Only a one-page painting canvas can be infinite", "只有单页的绘画画布可以设为无限画布"), Toast.LENGTH_SHORT).show()
                                !InfiniteCanvas.canBecomeInfinite(page) ->
                                    Toast.makeText(context, settings.language.text("An infinite canvas needs a paper background, no crop and at least 1600 px of width; set them in Canvas properties first",
                                        "无限画布需要纸张背景、未裁剪且宽度至少 1600 px，请先在画布属性中调整"), Toast.LENGTH_LONG).show()
                                applyPlainPageEdit { it.copy(infinite = true) } -> growInfinitePage()
                            }
                        },
                        swapColors = { swapDrawingColors() },
                        colorPanel = { colorChipTapped(secondary = false) },
                        newFolder = { createLayer(folder = true) },
                        clearLayer = { canvasView?.clearLayerContents() },
                        layerComps = { layerCompsOpen = true },
                        deleteEmptyLayers = { runLayerBulkAction(LayerBulkAction.DELETE_EMPTY) },
                        deleteHiddenLayers = { runLayerBulkAction(LayerBulkAction.DELETE_HIDDEN) },
                        hideDraftLayers = { runLayerBulkAction(LayerBulkAction.HIDE_DRAFTS) },
                        invertSelection = { selectedElementId = null; canvasView?.invertSelection() },
                        fillSelection = { canvasView?.fillSelection() },
                        transform = { canvasView?.enterFreeTransform() },
                        flipCanvas = { flip -> changeCanvasOrientation(if (flip == app.inkloom.document.CanvasFlip.HORIZONTAL)
                            app.inkloom.document.CanvasOrientationChange.FLIP_HORIZONTAL else app.inkloom.document.CanvasOrientationChange.FLIP_VERTICAL) },
                        canvasOrientation = { overlays.canvasOrientationOpen = true },
                        canvasSize = { overlays.canvasSizeOpen = true },
                        canvasFrame = ::openCanvasFrame,
                        filter = { kind -> rasterFilterInitialKind = kind; rasterFilterDialogOpen = true },
                        exportPdf = { bridge?.shell?.exportPdf?.invoke() },
                        exportPage = { overlays.pageExportOpen = true },
                        exportPages = if (pictureFile) null else ({ bridge?.shell?.exportPages?.invoke() }),
                        exportBundle = { bridge?.shell?.exportBundle?.invoke() },
                        autoActions = { commandHost.autoActionsOpen = true },
                        playAutoAction = { commandHost.play(it) },
                        flipViewVertical = { viewFlippedVertically = !viewFlippedVertically },
                        viewFlippedVertically = { viewFlippedVertically },
                        viewSnap = ViewSnapHandlers({ settings }, onSettingsChange, openPageSetup = { overlays.pageSetupOpen = true }, display = viewDisplay) { ViewSnapState.gridSettingsOpen = true },
                        fileSave = { SaveAsState.duplicate = it }, align = AlignCommandHandlers({ settings }, onSettingsChange, ::alignHost, context.filesDir),
                        extra = ExtraCommandWiring(ExtraCommandHandlers(
                            page = { selectedPage }, activeLayerId = { activeLayerId }, settings = { settings },
                            changeSettings = { change -> onSettingsChange(change(settings)) },
                            activeBrush = { activeBrush }, saveBrushInPlace = ::saveBrushInPlace,
                            antiAlias = { brush, mode -> runCatching { brushInPlaceEditor.antiAlias(brushes, brush, mode) }.onSuccess { showBrushInPlace(brush, it) } },
                            brushLocked = brushInPlaceEditor::isLocked,
                            setBrushLocked = { brush, on -> brushInPlaceEditor.setLocked(brush, on, brushSize, brushOpacity) },
                            canResetBrush = { brushInPlaceEditor.canReset(brushes, it) },
                            resetBrush = { brush -> runCatching { brushInPlaceEditor.reset(brushes, brush) }.onSuccess { showBrushInPlace(brush, it) } },
                            saveBrushInitial = brushInPlaceEditor::saveAsInitial,
                            sized = { activeBrush != null || tool in SizedTools }, brushSize = { brushSize }, setBrushSize = ::changeCurrentBrushSize,
                            pixelSizes = { pixelSizes && tool != EditorTool.SMUDGE },
                            opacity = { brushOpacity }, setOpacity = ::changeCurrentBrushOpacity,
                            stepSubtool = { delta ->
                                val list = toolSubtools(tool, settings, onSettingsChange, subtoolActions())
                                if (list.size > 1) {
                                    list[Math.floorMod(list.indexOfFirst { it.selected } + delta, list.size)].onSelect(); true
                                } else app.inkloom.settings.ShortcutBrushSelection.adjacent(brushes, activeBrush?.id, delta)
                                    ?.also { activateWorkspaceBrush(it, persistSelection = true) } != null
                            },
                            stepSubtoolGroup = { delta ->
                                val kind = BrushToolKinds.current(tool, activeBrush, settings.brushGroupKinds)
                                val own = brushes.filter { BrushToolKinds.current(BrushRoleClassifier.editorTool(it), it, settings.brushGroupKinds) == kind }
                                app.inkloom.settings.ShortcutBrushSelection.adjacentGroup(own, activeBrush?.id, delta)
                                    ?.also { activateWorkspaceBrush(it, persistSelection = true) } != null
                            },
                            subColorCurrent = { modes.editSecondaryColor }, selectSubColor = ::selectDrawingSlot,
                            transparent = { transparentDrawing }, setTransparent = { on -> if (transparentDrawing != on) toggleTransparentDrawing() },
                            resetColors = {
                                selectDrawingSlot(false)
                                commitDrawingColors(app.inkloom.settings.DrawingColors(foreground = android.graphics.Color.BLACK, background = android.graphics.Color.WHITE))
                            },
                            copyAndPaste = { cut -> clipboard().copy(cut); clipboard().paste(atViewCenter = false) }, canCopy = { true },
                            scroll = { x, y ->
                                canvasView?.let { view ->
                                    val next = ViewportTransform.panByScreen(view.viewportState(), -x * view.width * CanvasScrollShare, -y * view.height * CanvasScrollShare,
                                        geometry = currentViewportGeometry())
                                    applyViewport(next)
                                    view.apply { viewportPanX = next.panX; viewportPanY = next.panY }
                                }
                            },
                            applyPageEdit = ::applyPlainPageEdit,
                            moveLayer = { layerId, drop -> appearanceEditor.move(layerId, setOf(layerId), drop) },
                            setPropertyEffects = appearanceEditor::setPropertyEffects,
                            viewRotation = { viewRotation },
                            rotateViewTo = { degrees -> rotateViewByShortcut(((degrees - viewRotation) % 360f + 540f) % 360f - 180f) },
                            resetRotateFlip = { resetViewRotation(); viewMirrored = false; viewFlippedVertically = false },
                        )),
                        selection = SelectionCommandHandlers({ settings }, onSettingsChange, { canvasView },
                            { commandHost.registry.run(CommandCatalog.OBJECT_TOOL) }, { en, zh -> Toast.makeText(context, settings.language.text(en, zh), Toast.LENGTH_SHORT).show() },
                            toSelectionLayer = ::convertToSelectionLayer, fromSelectionLayer = ::convertSelectionLayerToSelection,
                            copySelectedPixels = { if (canvasView?.copySelectionToClipboard() != true) Toast.makeText(context, settings.language.text("Select something before copying.", "请先选择内容再复制。"), Toast.LENGTH_SHORT).show() },
                            pasteKeepingSelection = { clipboard().paste(atViewCenter = false, keepSelection = true) }),
                        target = EditorCommandWiring(commandHost, { canvasView }, { selectedPage }, { activeLayerId }, { secondaryLayers },
                            appearanceEditor, maskEditor,
                            toggleLock = { bridge?.shell?.toggleLayerLock?.invoke(document.id, selectedPage.id, it) },
                            toggleAlphaLock = { bridge?.shell?.toggleLayerAlphaLock?.invoke(document.id, selectedPage.id, it) },
                            selectLayerContents = ::selectLayerContents, chooseSelectionShape = ::chooseSelectionShape,
                            quickMask = ::toggleQuickMask, transparentColor = ::toggleTransparentDrawing,
                            orientCanvas = { changeCanvasOrientation(it) },
                            bridge = bridge, currentColor = { brushColor }, setColor = ::changeBrushColor, brushes = { availableBrushes },
                            selectBrush = { activateWorkspaceBrush(it, persistSelection = true) },
                            pickLayers = { ids -> selectLayerTarget(ids.first()); secondaryLayers = ids.drop(1).toSet() },
                            toggleLayerPick = { layerPickMode = !layerPickMode; layerPickCandidates = emptyList(); layerPickPreviewId = null },
                            currentBrushKind = { BrushToolKinds.current(tool, activeBrush, settings.brushGroupKinds) }, pickBrushKind = ::pickBrushKind,
                            activeBrush = { activeBrush }, saveBrushInPlace = ::saveBrushInPlace, panels = panelState,
                            layerMenu = LayerMenuActions(
                                addVector = { canvasView?.onVectorLayerCreationRequested?.invoke(activeLayerId) },
                                addGenerated = ::createGeneratedLayer, addCorrection = ::createAdjustmentLayer,
                                rasterizeLayer = { layerId ->
                                    val view = canvasView
                                    val page = currentAppearancePage
                                    if (view != null) runCatching { app.inkloom.document.GeneratedLayerEdits.rasterize(page, layerId) }.onSuccess { edit ->
                                        if (onApplyPageGeometry(document.id, page.id, edit, false))
                                            view.recordExternalEdit(undo = { onApplyPageGeometry(document.id, page.id, edit, true) }, redo = { onApplyPageGeometry(document.id, page.id, edit, false) }, step = HistoryStep.LAYER)
                                    }
                                },
                                rulerAction = { layerId, action ->
                                    val view = canvasView
                                    val layer = selectedPage.layers.firstOrNull { it.id == layerId }
                                    if (view != null && layer != null) {
                                        if (action == LayerRulerAction.DRAW_ALONG) selectLayerTarget(layerId)
                                        performLayerRulerAction(view, layer, action, selectedPage.width, selectedPage.height)?.let { rulerDialog = it to layerId }
                                    }
                                },
                                frameAction = { layerId, action -> layerId?.let(::selectLayerTarget); frameAction = action },
                            ),
                            toggleVisibility = { onToggleLayerVisibility(document.id, selectedPage.id, it) },
                            animation = AnimationCommands({ selectedPage }, { app.inkloom.document.AnimationCelNavigation.target(selectedPage.layers, activeLayerId, animationFolderId)?.id }, ::applyPlainPageEdit, { animationFolderId = it }, commandHost.animationPlay, { activeLayerId },
                                AnimationMenuAccess.of({ settings }, onSettingsChange))),
                    ), settings.autoActions, onRun)
                }
                AutoActionsHost(commandHost, settings, onSettingsChange, Modifier.align(Alignment.TopCenter).padding(top = 12.dp).zIndex(6f))
                ViewSnapLayer(settings, onSettingsChange, canvasView, Modifier.matchParentSize().zIndex(2f))
                SelectionDialogLayer(settings, onSettingsChange, canvasView, brushColor, Modifier.matchParentSize().zIndex(2f))
                overlays.canvasFrameFrom?.let { before ->
                    CanvasFrameOverlay(selectedPage, pageFitSize(selectedPage), ViewportState(zoom, panX, panY, viewRotation, viewMirrored, viewFlippedVertically), canvasView,
                        modes.canvasSizeBusy, onViewport = ::applyViewport, onDismiss = { overlays.canvasFrameFrom = null; applyViewport(before) },
                        onApply = { frame -> canvasView?.let { view ->
                            applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, { maskAssets.prepareCanvasSize(it, frame.request(it.dpi)) },
                                { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {
                                overlays.canvasFrameFrom = null
                                applyViewport(fittedViewport(selectedPage.copy(width = frame.width.toFloat(), height = frame.height.toFloat(), crop = app.inkloom.document.PageCrop())))
                            }
                        } }, modifier = Modifier.matchParentSize().zIndex(5f))
                }
                sizeShape?.let { diameter -> BrushSizeShape(diameter, Modifier.matchParentSize().zIndex(3f)) }
                LaunchedEffect(sizeShapeTick) { if (sizeShape != null) { kotlinx.coroutines.delay(700); sizeShape = null } }
                if (settings.viewSnapSettings.scrollBar) CanvasScrollBars(zoom, panX, panY, { dx, dy ->
                    canvasView?.let { view ->
                        val next = ViewportTransform.panByScreen(view.viewportState(), dx, dy, geometry = currentViewportGeometry())
                        applyViewport(next)
                        view.apply { viewportPanX = next.panX; viewportPanY = next.panY }
                    }
                }, Modifier.matchParentSize().zIndex(2f))
                if (document.webtoon && settings.viewSnapSettings.onScreenArea && viewRotation == 0f)
                    OnScreenAreaOverlay(settings.viewSnapSettings.onScreenWidth, settings.viewSnapSettings.onScreenHeight, Modifier.matchParentSize().zIndex(2f))
                if (settings.viewSnapSettings.playbackFps) PlaybackFps(commandHost.animationPlay.playing, commandHost.animationPlay.frame,
                    Modifier.align(Alignment.TopStart).zIndex(3f))
                if (BatchProcessState.open) BatchProcessDialog(document, settings, settings.language, { BatchProcessState.open = false }) { request ->
                    BatchProcessState.open = false
                    BatchProcessState.running = request.copy(returnTo = selectedPage.id)
                }
                BatchProcessRunner(BatchProcessState.running, commandHost, ::jumpToPage,
                    shows = { pageId -> canvasView?.isBoundToSelectionPage(document.id, pageId) == true && selectedPage.id == pageId }) {
                    BatchProcessState.running = null
                    Toast.makeText(context, settings.language.text("Batch process finished", "批处理完成"), Toast.LENGTH_SHORT).show()
                }
                LayerDialogsHost(selectedPage, canvasView, settings.language) { request ->
                    val view = canvasView ?: return@LayerDialogsHost
                    if (request.vector) {
                        val shown = selectedPage.layers.firstOrNull { it.id == request.layerId }?.visible == true
                        vectorConversion.convert(view, request.layerId, { if (shown) onToggleLayerVisibility(document.id, selectedPage.id, request.layerId) },
                            request.vectorSettings, request.style, request.keepOriginal) {
                            view.requestLayerTree(app.inkloom.document.LayerTreeAction.DELETE, request.layerId)
                        }
                    } else applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, { page ->
                        app.inkloom.document.PreparedPageGeometry(app.inkloom.document.PageGeometryEdit(page,
                            app.inkloom.document.LayerConvert.toRaster(page, request.layerId, request.style, request.keepOriginal))) {}
                    }, { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {}
                }
                // The Object tool on an image material or lines layer: handles for its size, angle and tile offset, or its reference line.
                val handledGenerator = selectedPage.layers.firstOrNull { it.id == activeLayerId }?.generator
                if (handledGenerator != null && tool == EditorTool.SELECT && settings.selectionShape == SelectionShape.OBJECT) canvasView?.let { view ->
                    GeneratedLayerHandles(handledGenerator, selectedPage.width, selectedPage.height, onCommit = { generator ->
                        val layerId = activeLayerId
                        applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, { page ->
                            app.inkloom.document.GeneratedLayerEdits.update(maskAssets, page, layerId, generator)
                        }, { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {}
                    }, modifier = Modifier.matchParentSize().zIndex(2f), crop = selectedPage.crop)
                }
                // The quick palette, opened by a finger held on the canvas.
                val paletteItems = quickPaletteItems(settings.quickPaletteCommands, commandHost.registry, settings)
                BoxWithConstraints(Modifier.matchParentSize()) {
                    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                    val density = LocalDensity.current.density
                    val areaWidth = maxWidth.value
                    val areaHeight = maxHeight.value
                    Box(Modifier.matchParentSize().onGloballyPositioned { origin = it.positionInWindow() })
                    fun local(x: Float, y: Float) = QuickPaletteMath.centred((x - origin.x) / density, (y - origin.y) / density, areaWidth, areaHeight)
                    val currentItems by rememberUpdatedState(paletteItems)
                    SideEffect {
                        canvasView?.touchHoldPalette = settings.touchHoldPalette
                        canvasView?.onQuickPalette = { contact ->
                            when (contact.phase) {
                                QuickPaletteContact.Phase.OPEN -> {
                                    quickPaletteCenter = androidx.compose.ui.geometry.Offset(contact.x, contact.y); quickPaletteSlice = null
                                }
                                QuickPaletteContact.Phase.MOVE, QuickPaletteContact.Phase.RELEASE -> quickPaletteCenter?.let { centre ->
                                    val (cx, cy) = local(centre.x, centre.y)
                                    val (fx, fy) = (contact.x - origin.x) / density to (contact.y - origin.y) / density
                                    val slice = QuickPaletteMath.slice(fx - cx, fy - cy, currentItems.size, QuickPaletteMath.DEAD_DP)
                                    quickPaletteSlice = slice
                                    // Slid onto a slice and lifted: pick it. Lifted in the middle: stay open for a tap.
                                    if (contact.phase == QuickPaletteContact.Phase.RELEASE && slice != null) {
                                        quickPaletteCenter = null; quickPaletteSlice = null
                                        currentItems[slice].onPick()
                                    }
                                }
                            }
                        }
                    }
                    quickPaletteCenter?.let { centre ->
                        val (cx, cy) = local(centre.x, centre.y)
                        QuickPalette(cx, cy, paletteItems.map { item -> item.copy(onPick = { quickPaletteCenter = null; quickPaletteSlice = null; item.onPick() }) },
                            quickPaletteSlice, brushColor, onDismiss = { quickPaletteCenter = null; quickPaletteSlice = null },
                            closeDescription = tr("Close quick palette", "关闭快捷轮盘"))
                    }
                }
                if (settings.showInputDiagnostics) Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), shape = RoundedCornerShape(8.dp), color = Paper, border = CardDefaults.outlinedCardBorder(), shadowElevation = 3.dp) { Text(inputDiagnostic, Modifier.padding(horizontal = 14.dp, vertical = 7.dp), color = Ink, fontSize = 11.sp) }
            }
        }, content = { panel ->
            CompositionLocalProvider(LocalEditorPanelHosted provides true) {
                when(panel) {
                    EditorPanel.PAGES -> if (!pictureFile) {            PageRail(
                document, documents, selectedPage.id, assets,
                onClose = { panelState.show(EditorPanel.PAGES, false) },
                pageTemplates = pageTemplates,
                onSelect = ::jumpToPage, onOpenLayers = { pageId -> setLayersPanelOpen(true, pageId) }, onAdd = onAddPage, onInsertNextTo = onInsertPageNextTo, onAppendFiles = { onAppendPageFiles(document.id) }, onDuplicate = onDuplicatePage, onDelete = onDeletePage, onMove = onMovePage, onReorder = onReorderPages, onTransfer = onTransferPage, onTransferPages = onTransferPages,
                onApplyTemplate = onApplyPageTemplate, onApplyTemplates = onApplyPageTemplates, onImportTemplates = onImportPageTemplates, onToggleTemplateFavorite = onTogglePageTemplateFavorite,
                onSetDefaultTemplate = onSetNotebookDefaultTemplate, onSaveAsTemplate = onSavePageAsTemplate, onDeleteTemplate = onDeletePageTemplate, onCreateCustomTemplate = onCreateCustomTemplate,
                onToggleBookmark, onChangePageOutlineLevel, onTogglePageOutlineCollapsed, onRenamePage, onSetPageMetadata,
                onClearPageInk, onSetPageCrop, onRotatePage,
                modifier = Modifier.fillMaxSize().background(Paper).padding(6.dp), onSpread = onSpreadEdit,
            )
                    }
                    EditorPanel.LAYERS -> {
            LayerPanel(
                page = selectedPage,
                settings = settings,
                onSettingsChange = onSettingsChange,
                activeLayerId = activeLayerId,
                brushColor = brushColor,
                secondaryBrushColor = backgroundColor,
                onClose = { panelState.show(EditorPanel.LAYERS, false) },
                onColor = ::changeBrushColor,
                onSelect = ::selectLayerTarget,
                onSelectContents = ::selectLayerContents,
                hasSelection = selectionActive,
                onAdd = { createLayer(folder = false) },
                onAddFolder = { createLayer(folder = true) },
                onAddAdjustment = { commandHost.layerMenu.newCorrection(it) },
                onEditAdjustment = { adjustmentDialogId = it },
                onAddGenerated = { commandHost.layerMenu.newGenerated(it) },
                onEditGenerated = ::editGeneratedLayer,
                onAddVector = { commandHost.layerMenu.newVector() },
                onEditVector = { vectorLinesOpen = true },
                onFrameAction = { layerId, action -> commandHost.layerMenu.frame(layerId, action) },
                onAddFigure = { figureEditor = app.inkloom.document.DrawingFigure() to null },
                onAddAnimation = {
                    var created: Pair<app.inkloom.document.InkPage, String>? = null
                    if (applyPlainPageEdit { page -> app.inkloom.document.AnimationEdits.createFolder(page, activeLayerId,
                            app.inkloom.document.AnimationNames(settings.language.text("Animation", "动画"), settings.language.text("Cel", "赛璐"))).also { created = it }.first })
                        created?.let { (page, cel) -> selectLayerTarget(cel); animationFolderId = page.layers.first { it.id == cel }.parentId }
                },
                onAnimationTimeline = { animationFolderId = it },
                onRulerAction = { layerId, action -> commandHost.layerMenu.ruler(layerId, action) },
                onLayerComps = { layerCompsOpen = true },
                onConvertToFileObject = { layerId ->
                    fileObjectLayerId = layerId
                    fileObjectSaver.launch("${selectedPage.layers.firstOrNull { it.id == layerId }?.name ?: "Layer"}.png")
                },
                onLineTone = { layerId -> selectLayerTarget(layerId); lineToneLayerId = layerId },
                // Convert layer: one dialog for the new type, its look and Keep original layer.
                onConvertLayer = { layerId -> selectLayerTarget(layerId); LayerDialogState.convert = layerId to false },
                onConvertToVector = { layerId -> selectLayerTarget(layerId); LayerDialogState.convert = layerId to true },
                onRasterize = { commandHost.layerMenu.rasterize(it) },
                onRename = { layerId, name -> onRenameLayer(document.id, selectedPage.id, layerId, name) },
                onVisibility = { onToggleLayerVisibility(document.id, selectedPage.id, it) },
                onSolo = { appearanceEditor.toggleSolo(it, secondaryLayers + activeLayerId) },
                layerPickMode = layerPickMode,
                onLayerPickMode = { layerPickMode = it; layerPickCandidates = emptyList(); layerPickPreviewId = null },
                onLock = { onToggleLayerLock(document.id, selectedPage.id, it) },
                onOpacity = appearanceEditor::handle,
                onBlendMode = appearanceEditor::setBlendMode,
                onThrough = appearanceEditor::setThrough,
                onPaletteColor = appearanceEditor::setPaletteColor,
                onPaletteDisplay = appearanceEditor::setPaletteDisplay,
                onLayerColor = appearanceEditor::setColorReplacement,
                onLayerEffects = appearanceEditor::setPropertyEffects,
                onToggleAlphaLock = { onToggleLayerAlphaLock(document.id, selectedPage.id, it) },
                onToggleClippedToBelow = appearanceEditor::toggleClipping,
                onToggleReference = { appearanceEditor.toggleReferenceFlag(it, app.inkloom.document.LayerReferenceFlag.REFERENCE) },
                onToggleDraft = { appearanceEditor.toggleReferenceFlag(it, app.inkloom.document.LayerReferenceFlag.DRAFT) },
                onToggleDrawingAssist = { onToggleLayerDrawingAssist(document.id, selectedPage.id, it, settings.toLayerDrawingGuide()) },
                onMaskCommand = ::performLayerMaskCommand,
                onMaskExpression = maskEditor::setExpression,
                onMaskTransfer = ::performLayerMaskTransfer,
                editingMaskId = editingMaskId,
                onRelocate = appearanceEditor::move,
                secondarySelection = secondaryLayers, onSecondarySelection = { secondaryLayers = it },
                onToggleFolderCollapsed = { onToggleLayerFolderCollapsed(document.id, selectedPage.id, it) },

                onDuplicate = { layerId -> canvasView?.requestLayerTree(LayerTreeAction.DUPLICATE, layerId) },
                onMergeDown = { layerId -> canvasView?.requestLayerMerge(layerId) },
                onMerge = { request -> canvasView?.requestLayerMerge(request) },
                onDelete = { canvasView?.requestLayerTree(LayerTreeAction.DELETE, it) },
                onDeleteSelected = { target, ids -> canvasView?.requestLayerTree(LayerTreeAction.DELETE, target, ids) },
                onGroupSelected = { primary, selected -> canvasView?.requestLayerTree(LayerTreeAction.GROUP_SELECTED, primary, selected) },
                onUngroup = { canvasView?.requestLayerTree(LayerTreeAction.UNGROUP, it) },
                onClear = { canvasView?.clearLayerContents(it) },
                onBulkLayers = ::runLayerBulkAction,
                modifier = Modifier.fillMaxSize(),
            )
                    }
                    // One brush tree in every layout: its tabs, sub-categories and brushes.
                    EditorPanel.BRUSHES -> BrushTreePane(brushTreeHost(), Modifier.fillMaxSize())
                    EditorPanel.TOOLBOX -> CompositionLocalProvider(LocalSelectionTools provides selectionTools(),
                        LocalBrushKindRail provides BrushKindRail(BrushToolKinds.current(tool, activeBrush, settings.brushGroupKinds)) { toolPicks.kind(it) },
                        LocalOpenBrushPopup provides ::openBrushPopup, LocalOpenToolPopup provides { _, anchor, side -> openToolPopup(anchor, side) },
                        LocalCustomizeToolRail provides { toolRailOrganizerOpen = true }) {
                        ToolboxPanel(ToolboxHost(tool, settings.toolPaletteLayout, brushes, selectedBrushId, { toolPicks.tool(it) },
                            ::selectWorkspaceBrush, brushColor, ::changeBrushColor, locked = selectionTransformState != null))
                    }
                    EditorPanel.SUBTOOLS -> SubtoolsPane()
                    EditorPanel.PROPERTIES -> ToolPropertiesPane(switchesSubtools = EditorPanel.SUBTOOLS !in panelState.layout.open)
                    EditorPanel.NAVIGATOR -> NavigatorPanel(navigatorTarget(), assets, settings.language, ::applyViewport, ::fitPage, ::actualSize,
                        wrapPreview = selectedPage.pixelArt && settings.pixelWrap, onToggleFlip = { viewFlippedVertically = !viewFlippedVertically }) { viewMirrored = !viewMirrored }
                    EditorPanel.SUBVIEW -> SubViewPanel(settings.language, ::changeBrushColor)
                    EditorPanel.GREY_VIEW -> GreyViewPanel(selectedPage, assets, settings, onSettingsChange)
                    EditorPanel.VIEW_BAR -> ViewBarPanel(ViewBarHost(
                        onUndo = { canvasView?.undo() }, onRedo = { canvasView?.redo() },
                        onDeselect = { if (canvasView?.clearSelection() == true) selectionFeather = 0f },
                        onInvertSelection = { commandHost.registry.run(CommandCatalog.INVERT_SELECTION) },
                        hasSelection = selectionActive, selectionBorder = settings.viewSnapSettings.selectionBorder,
                        onSelectionBorder = { commandHost.registry.run(CommandCatalog.SELECTION_BORDER) },
                        target = navigatorTarget(),
                        onViewport = ::applyViewport, onActualSize = ::actualSize, onToggleMirror = { viewMirrored = !viewMirrored },
                        onBack = onBack.takeIf { compactHeader }, onMenu = { overlays.workspaceMenu = true }.takeIf { compactHeader },
                        trailing = offeredContinueFillColor?.takeIf { compactHeader }?.let { color -> { ContinueFillChip(color) } }))
                    EditorPanel.HISTORY, EditorPanel.QUICK_ACCESS, EditorPanel.INFORMATION, EditorPanel.BRUSH_SIZE, EditorPanel.COMMAND_BAR -> UtilityPanel(panel, historyList, settings.language) { canvasView?.jumpToHistory(it) }
                    EditorPanel.MATERIALS -> materialsPanel(); EditorPanel.ALIGN -> AlignDistributePanel(settings, onSettingsChange, alignHost())
                    EditorPanel.TIMELINE, EditorPanel.ANIMATION_CELS, EditorPanel.AUTO_ACTIONS -> AnimationPalette(panel, AnimationPaletteHost(selectedPage, maskAssets,
                        activeLayerId, commandHost, settings, onSettingsChange, { change -> applyPlainPageEdit(change) }, ::selectLayerTarget, { animationCameraFrame = it }) { prepare ->
                        canvasView?.let { view -> applyPreparedPageEdit(appearanceScope, view, { currentAppearancePage }, prepare,
                            { edit, undo -> onApplyPageGeometry(document.id, edit.before.id, edit, undo) }, { modes.canvasSizeBusy = it }) {} }
                    })
                    EditorPanel.BRUSH_DETAIL -> BrushStudioHost(activeBrush, brushes, brushInPlaceEditor, settings,
                        canvasSize = BrushStudioSize(brushSize, pixelSizes, ::changeCurrentBrushSize),
                        actions = BrushStudioLibraryActions(onResult = ::showBrushInPlace, onDuplicate = ::duplicateBrush,
                            onRestored = ::updateLibraryBrush,
                            onDelete = { id -> onDeleteBrushes(setOf(id)); if (activeBrush?.id == id) { activeBrush = null; selectedBrushId = null } }),
                        modifier = Modifier.fillMaxSize())
                    else -> Column(Modifier.fillMaxSize()) {
                    // A compact column stacks the colour palettes under the wheel; the strip turns each on or off.
                    if (panel == EditorPanel.WHEEL && panelState.layout.compact)
                        ColorStackToggles(panelState.layout.open, wheelShown = !panelState.layout.wheelFolded,
                            onWheel = { shown -> panelState.commit(panelState.layout.copy(wheelFolded = !shown)) }) { shown, on ->
                            if (on) BuiltInWorkspaces.intoColorStack(panelState.layout, shown).takeIf { it != panelState.layout }?.let(panelState::commit)
                            setManagedPanelVisible(shown, on)
                        }
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(PanelMetrics.ColorPanelPadding)) {
                    ColorStudioPanel(
                        language = LocalUiLanguage.current,
                        colorPair = ColorPairControls(mainColor, backgroundColor, modes.editSecondaryColor, ::selectDrawingSlot),
                        color = if (modes.editSecondaryColor) backgroundColor else mainColor,
                        onColorPreview = { preview ->
                            if (modes.editSecondaryColor) {
                                colorPreview.secondary = preview
                                canvasView?.secondaryInkColor = preview
                                canvasView?.inkColor = preview
                            } else {
                                colorPreview.foreground = preview
                                canvasView?.inkColor = preview
                            }
                        },
                        onColorCommit = if (modes.editSecondaryColor) ::changeBackgroundColor else ::changeMainColor,
                        onResizeWidth = null,
                        fixedTab = panel.ordinal - EditorPanel.WHEEL.ordinal,
                        onSwapColors = ::swapDrawingColors,
                        colorHistory = if (appWideColorHistory) appColorHistory else drawingColorHistory,
                        onClearColorHistory = {
                            if (appWideColorHistory) {
                                drawingColorStore.clearAppHistory()
                                appColorHistory = emptyList()
                            } else {
                                drawingColorStore.clearHistory(document.id)
                                drawingColorHistory = emptyList()
                            }
                        },
                        availableHeight = maxHeight,
                        transparentSelected = transparentDrawing,
                        onTransparent = ::toggleTransparentDrawing,
                        appWideHistory = appWideColorHistory,
                        onAppWideHistory = { appWide ->
                            drawingColorStore.appWideHistory = appWide
                            appWideColorHistory = appWide
                        },
                        wheelShown = !(panel == EditorPanel.WHEEL && panelState.layout.compact && panelState.layout.wheelFolded),
                        scratch = if (panel == EditorPanel.SCRATCH) colorStudio.scratch(document.id) { colorScratchStore(document.id) } else null,
                        erasing = tool == EditorTool.ERASER || transparentDrawing || activeBrush?.let(BrushRoleClassifier::isEraser) == true,
                        pen = canvasView?.boardPen,
                    )
                    }
                    }
                }
            }
        })
        ToolPopupHost()
        // Where the dragged panel rail will land.
        if (panelRailDrag != null) Box(Modifier.align(if (panelRailLandsLeft()) Alignment.CenterStart else Alignment.CenterEnd)
            .fillMaxHeight().width(52.dp).zIndex(40f).background(Accent.copy(alpha = .18f)).border(1.5.dp, Accent.copy(alpha = .7f)))
    }
    if (settings.showPanelRail && !settings.panelRailLeft) panelRail()
    }
    }
    // The editor's dialogs compile into their own method: one Kotlin function this large would
    // exceed what the Android runtime verifier accepts.
    val editorDialogs: @Composable () -> Unit = {
        if (toolRailOrganizerOpen) ToolPaletteOrganizerDialog(settings, onSettingsChange) { toolRailOrganizerOpen = false }
        val defaultStickyText = tr("New note", "新便签")
        val confirmTextInsert: () -> Unit = {
            // Pixel art gets its text as hard pixels on the layer; other pages a text object,
            // or a balloon holding it when the Text tool has a balloon shape.
            val balloonShape = overlays.textInsertBalloon.takeUnless { selectedPage.pixelArt }
            // New objects go on the editing layer, as shapes and balloons do; one that cannot take them says why.
            val refused = if (selectedPage.pixelArt) null else ElementLayerTarget.refusal(selectedPage, activeLayerId)
            if (refused != null) canvasView?.reportLayerEditRejection(refused)
            else if (balloonShape != null) insertedBalloon(settings.textTool, selectedPage, balloonShape, insertText, textPlacement,
                brushColor.toLong() and 0xFFFFFFFFL, backgroundColor.toLong() and 0xFFFFFFFFL, document.expression, activeLayerId)
                .let(::changeElements)
            else if (insertText.isNotBlank()) {
                if (selectedPage.pixelArt) canvasView?.stampPixelText(insertText.trim())
                else typedTextElements(selectedPage, insertedText(settings.textTool, selectedPage, selectedElementId, insertText.trim(), textPlacement,
                    brushColor.toLong() and 0xFFFFFFFFL, backgroundColor.toLong() and 0xFFFFFFFFL, document.expression, activeLayerId), textPlacement).let(::changeElements)
            }
            overlays.textInsertOpen = false; textPlacement = null; tool = EditorTool.SELECT
        }
        if (overlays.textInsertOpen) StudioDialog(
            onDismissRequest = { overlays.textInsertOpen = false },
            title = { Text(tr("Insert text", "插入文本")) },
            // The text's settings run past a short window (or one the keyboard shares), so they scroll.
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!selectedPage.pixelArt) BalloonShapePicker(overlays.textInsertBalloon, allowNone = true) { overlays.textInsertBalloon = it }
                // The text with the Text launcher, then the Text tool's settings while typing.
                TextInsertBody(insertText, { insertText = it }, settings, onSettingsChange, !selectedPage.pixelArt, confirmTextInsert) { overlays.textInsertOpen = false }
            } },
            confirmButton = { Button(onClick = confirmTextInsert) { Text(tr("Insert", "插入")) } },
            dismissButton = { TextButton(onClick = { overlays.textInsertOpen = false }) { Text(tr("Cancel", "取消")) } },
        )
        if (overlays.stickyInsertOpen) StudioDialog(
            onDismissRequest = { overlays.stickyInsertOpen = false },
            title = { Text(tr("New sticky note", "新建便签")) },
            text = { StudioOutlinedTextField(insertText, { insertText = it }, minLines = 4, label = { Text(tr("Note", "便签")) }) },
            confirmButton = { Button(onClick = { ElementLayerTarget.refusal(selectedPage, activeLayerId)?.let { canvasView?.reportLayerEditRejection(it) } ?: changeElement(PageCropTransform.unproject(PageElement.Sticky(x = .55f, y = .25f, text = insertText.trim().ifBlank { defaultStickyText }, layerId = activeLayerId), selectedPage.crop)); overlays.stickyInsertOpen = false; tool = EditorTool.SELECT }) { Text(tr("Insert", "插入")) } },
            dismissButton = { TextButton(onClick = { overlays.stickyInsertOpen = false }) { Text(tr("Cancel", "取消")) } },
        )
        if (overlays.linkInsertOpen) {
            val normalizedLink = LinkTarget.normalize(insertLinkUrl)
            val targetDocument = documents.firstOrNull { it.id == insertLinkDocumentId } ?: document
            val targetPage = targetDocument.pages.firstOrNull { it.id == insertLinkPageId } ?: targetDocument.pages.firstOrNull()
            val linkPageState = rememberLazyListState()
            RevealSelectedItem(linkPageState, targetDocument.id, targetPage?.id, targetDocument.pages.indexOfFirst { it.id == targetPage?.id })
            StudioDialog(
                modifier = Modifier.imePadding(),
                properties = DialogProperties(decorFitsSystemWindows = false),
                onDismissRequest = { overlays.linkInsertOpen = false },
                title = { Text(tr("Insert link", "插入链接")) },
                text = { Column(Modifier.dialogContentWidth(360.dp, 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Read inside the dialog window. Choosing a link type ends title entry, so the keyboard
                    // no longer pushes the page list below the fold.
                    val linkFocus = androidx.compose.ui.platform.LocalFocusManager.current
                    val linkKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                    fun chooseLinkKind(internal: Boolean) { linkFocus.clearFocus(); linkKeyboard?.hide(); overlays.insertInternalLink = internal }
                    StudioOutlinedTextField(insertLinkTitle, { insertLinkTitle = it }, label = { Text(tr("Title", "标题")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioFilterChip(selected = !overlays.insertInternalLink, onClick = { chooseLinkKind(false) }, label = { Text(tr("Web link", "网页链接")) })
                        if (!pictureFile) StudioFilterChip(selected = overlays.insertInternalLink, onClick = { chooseLinkKind(true) }, label = { Text(tr("Notebook page", "笔记页面")) })
                    }
                    if (!overlays.insertInternalLink) {
                        StudioOutlinedTextField(insertLinkUrl, { insertLinkUrl = it }, label = { Text(tr("Web, email, or phone address", "网页、邮箱或电话号码")) }, placeholder = { Text("https://example.com") }, isError = insertLinkUrl.isNotBlank() && normalizedLink == null, supportingText = if (insertLinkUrl.isNotBlank() && normalizedLink == null) { { Text(tr("Use a valid http, https, mailto, or tel address.", "请输入有效的 http、https、mailto 或 tel 地址。")) } } else null, singleLine = true, modifier = Modifier.fillMaxWidth())
                    } else {
                        Text(tr("Notebook", "笔记本"), color = MutedInk, fontSize = 11.sp)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(documents.filter { it.trashedAt == null }, key = InkDocument::id) { candidate ->
                                StudioFilterChip(selected = candidate.id == targetDocument.id, onClick = {
                                    insertLinkDocumentId = candidate.id
                                    insertLinkPageId = candidate.pages.firstOrNull()?.id.orEmpty()
                                }, label = { Text(candidate.title, maxLines = 1) })
                            }
                        }
                        Text(tr("Page", "页面"), color = MutedInk, fontSize = 11.sp)
                        LazyColumn(Modifier.heightIn(max = 220.dp).semantics { contentDescription = "Link target pages" }, state = linkPageState) {
                            items(targetDocument.pages, key = InkPage::id) { candidate ->
                                ListItem(
                                    headlineContent = { Text(candidate.title, maxLines = 1) },
                                    supportingContent = { Text(tr("Page ${targetDocument.pages.indexOf(candidate) + 1}", "第 ${targetDocument.pages.indexOf(candidate) + 1} 页"), color = MutedInk) },
                                    leadingContent = { if (candidate.bookmarked) Icon(InkloomIcons.BookmarkSet, null) else Icon(InkloomIcons.Document, null) },
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).semantics { selected = candidate.id == targetPage?.id }.clickable { insertLinkPageId = candidate.id },
                                    colors = ListItemDefaults.colors(containerColor = if (candidate.id == targetPage?.id) SageContainer else Color.Transparent),
                                )
                            }
                        }
                    }
                } },
                confirmButton = { Button(enabled = if (overlays.insertInternalLink) targetPage != null else normalizedLink != null, onClick = {
                    val link = if (overlays.insertInternalLink) {
                        val page = targetPage ?: return@Button
                        PageElement.Link(
                            x = .18f,
                            y = .2f,
                            title = insertLinkTitle.trim().ifBlank { page.title },
                            targetDocumentId = targetDocument.id,
                            targetPageId = page.id,
                            layerId = activeLayerId,
                        )
                    } else {
                        val url = normalizedLink ?: return@Button
                        PageElement.Link(x = .18f, y = .2f, title = insertLinkTitle.trim().ifBlank { LinkTarget.displayDestination(url, 48) }, url = url, layerId = activeLayerId)
                    }
                    ElementLayerTarget.refusal(selectedPage, activeLayerId)?.let { canvasView?.reportLayerEditRejection(it); return@Button }
                    onElement(document.id, selectedPage.id, PageCropTransform.unproject(link, selectedPage.crop))
                    overlays.linkInsertOpen = false
                    tool = EditorTool.SELECT
                }) { Text(tr("Insert", "插入")) } },
                dismissButton = { TextButton(onClick = { overlays.linkInsertOpen = false }) { Text(tr("Cancel", "取消")) } },
            )
        }
        adjustmentDialogId?.let { layerId ->
            val adjustmentLayer = selectedPage.layers.firstOrNull { it.id == layerId && it.role == LayerRole.ADJUSTMENT }
            if (adjustmentLayer != null) AdjustmentLayerDialog(
                layer = adjustmentLayer,
                onDismiss = { appearanceEditor.cancelAdjustment(layerId); adjustmentDialogId = null },
                onPreview = { appearanceEditor.previewAdjustment(layerId, it) },
                onApply = { value ->
                    appearanceEditor.previewAdjustment(layerId, value)
                    appearanceEditor.commitAdjustment(layerId)
                    adjustmentDialogId = null
                },
            )
        }
        bulkLayerDeletion?.let { deletion ->
            LayerBulkDeleteDialog(deletion, onConfirm = {
                bulkLayerDeletion = null
                deletion.layerIds.firstOrNull()?.let { first -> canvasView?.requestLayerTree(LayerTreeAction.DELETE, first, deletion.layerIds) }
            }, onDismiss = { bulkLayerDeletion = null })
        }
        if (layerCompsOpen) LayerCompsDialog(selectedPage,
            onComps = { comps -> applyPlainPageEdit { it.copy(layerComps = comps) } },
            onApply = appearanceEditor::applyLayerComp, onDismiss = { layerCompsOpen = false })
        if (rasterFilterDialogOpen) RasterFilterDialog(
            drawingColor=brushColor, presets=settings.rasterFilterPresets,onPresets={onSettingsChange(settings.copy(rasterFilterPresets=it))},
            pixelArt=selectedPage.pixelArt,
            compositePreview=compositeFilterPreview,copyBusy=compositeFilterBusy,
            onPreview={effect,copy ->
                compositeFilterWorker?.cancel();val generation=++compositeFilterGeneration
                compositeFilterBusy=false
                if(!copy) {
                    compositeFilterPreview=null
                    canvasView?.onRasterFilterPreviewRequested?.invoke(effect)
                } else {
                    canvasView?.onRasterFilterFinished?.invoke(false)
                    compositeFilterBusy=true
                    compositeFilterWorker=appearanceScope.launch {
                        var bitmap:android.graphics.Bitmap?=null
                        try {
                            val view=canvasView ?: return@launch
                            kotlinx.coroutines.withTimeout(15_000){while(view.hasUnsavedPaint() || view.selectionLayerTransferPending) kotlinx.coroutines.delay(8)}
                            val before=currentAppearancePage
                            val selection=view.selectionMaskSurfaceSnapshot()
                            bitmap=withContext(Dispatchers.Default){
                                maskAssets.renderFilteredVisibleCopyPreview(before,effect,selection,cancelled={!isActive})
                            }
                            if(generation==compositeFilterGeneration && rasterFilterDialogOpen){compositeFilterPreview=bitmap;bitmap=null}
                        } catch(_:kotlinx.coroutines.CancellationException){} catch(failure:Throwable){Toast.makeText(context,failure.message?:"Preview failed",Toast.LENGTH_LONG).show()}
                        finally{bitmap?.recycle();if(generation==compositeFilterGeneration)compositeFilterBusy=false}
                    }
                }
            },
            onApply={effect,copy ->
                if(!copy){canvasView?.onRasterFilterFinished?.invoke(true);rasterFilterDialogOpen=false}
                else {
                    compositeFilterWorker?.cancel();++compositeFilterGeneration;compositeFilterBusy=true
                    appearanceScope.launch {
                        var prepared:PreparedPageGeometry?=null;var published=false
                        val view=canvasView
                        try {
                            requireNotNull(view)
                            kotlinx.coroutines.withTimeout(15_000){while(view.hasUnsavedPaint() || view.selectionLayerTransferPending)kotlinx.coroutines.delay(8)}
                            view.selectionLayerTransferPending=true
                            val before=currentAppearancePage;val selection=view.selectionMaskSurfaceSnapshot()
                            prepared=withContext(Dispatchers.Default){maskAssets.prepareFilteredVisibleCopy(before,effect,selection){!isActive}}
                            val transaction=requireNotNull(prepared)
                            check(onApplyPageGeometry(document.id,before.id,transaction.edit,false)){"Page changed during filter"}
                            view.recordExternalEdit(undo={onApplyPageGeometry(document.id,before.id,transaction.edit,true)},
                                redo={onApplyPageGeometry(document.id,before.id,transaction.edit,false)},dispose=transaction::close, step = HistoryStep.FILTER)
                            activeLayerId=transaction.edit.after.layers.last().id
                            published=true;rasterFilterDialogOpen=false;compositeFilterPreview=null
                        } catch(failure:Throwable){Toast.makeText(context,failure.message?:"Filter failed",Toast.LENGTH_LONG).show()}
                        finally{if(!published)prepared?.close();view?.selectionLayerTransferPending=false;compositeFilterBusy=false}
                    }
                }
            },
            onCancel={compositeFilterWorker?.cancel();++compositeFilterGeneration;compositeFilterBusy=false;compositeFilterPreview=null;canvasView?.onRasterFilterFinished?.invoke(false);rasterFilterDialogOpen=false},
            initialKind=rasterFilterInitialKind,
            pageDpi=selectedPage.dpi,
            referenceLayers=selectedPage.layers.filter{it.isPaintSurfaceLayer() && it.id!=activeLayerId}.map{it.id to it.name},
            referenceStatistics={id-> withContext(Dispatchers.IO){ runCatching{
                val page=currentAppearancePage
                app.inkloom.engine.v5.tools.ColorStatistics.of(maskAssets.renderRasterLayerSurface(page,id,CanvasRasterResolution.forPage(page)).snapshot())
            }.getOrNull() } },
        )

        if (overlays.imageInsertOpen) StudioDialog(
            onDismissRequest = { overlays.imageInsertOpen = false },
            title = { Text(tr("Add page image", "添加页面图片")) },
            confirmButton = { Button(onClick = { overlays.imageInsertOpen = false; onScanImage() }) { Icon(InkloomIcons.Scan, null); Spacer(Modifier.width(6.dp)); Text(tr("Scan page", "扫描页面")) } },
            dismissButton = { Row { TextButton(onClick = { overlays.imageInsertOpen = false }) { Text(tr("Cancel", "取消")) }; TextButton(onClick = { overlays.imageInsertOpen = false; onInsertImage() }) { Text(tr("Import image", "导入图片")) } } },
        )
        if (overlays.bookmarksOpen) StudioDialog(
            onDismissRequest = { overlays.bookmarksOpen = false },
            title = { Text(tr("Bookmarks", "书签")) },
            text = {
                val marked = document.pages.withIndex().filter { it.value.bookmarked }
                if (marked.isEmpty()) Text(tr("No bookmarked pages yet.", "还没有收藏的页面。"), color = MutedInk)
                else LazyColumn(Modifier.dialogContentWidth(320.dp, 520.dp).heightIn(max = 420.dp)) {
                    items(marked, key = { it.value.id }) { (index, page) ->
                        ListItem(
                            headlineContent = { Text(page.title, maxLines = 1) },
                            supportingContent = { Text(tr("Page ${index + 1}", "第 ${index + 1} 页"), color = MutedInk) },
                            leadingContent = { Icon(InkloomIcons.BookmarkSet, null) },
                            trailingContent = { IconButton(onClick = { onToggleBookmark(document.id, page.id) }) { Icon(InkloomIcons.BookmarkRemove, tr("Remove bookmark", "删除书签")) } },
                            modifier = Modifier.clickable { jumpToPage(page.id); overlays.bookmarksOpen = false },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { overlays.bookmarksOpen = false }) { Text(tr("Done", "完成")) } },
        )
        if (overlays.outlineOpen) {
            val outlineState = rememberLazyListState()
            LaunchedEffect(document.id, selectedPage.id) {
                PageOutline.ancestors(document.pages, selectedPage.id).filter(InkPage::outlineCollapsed)
                    .forEach { onTogglePageOutlineCollapsed(document.id, it.id) }
            }
            val visibleOutlinePages = PageOutline.visiblePages(document.pages)
            RevealSelectedItem(outlineState, document.id to visibleOutlinePages.map(InkPage::id), selectedPage.id,
                visibleOutlinePages.indexOfFirst { it.id == selectedPage.id })
            StudioDialog(
                onDismissRequest = { overlays.outlineOpen = false },
                title = { Text(tr("Page outline", "页面大纲")) },
                text = {
                    LazyColumn(Modifier.dialogContentWidth(360.dp, 560.dp).heightIn(max = 480.dp).semantics { contentDescription = "Page outline list" }, state = outlineState, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(visibleOutlinePages, key = { it.id }) { page ->
                            val index = document.pages.indexOf(page)
                            val hasChildren = PageOutline.hasChildren(document.pages, index)
                            ListItem(
                                headlineContent = { Text(page.title, maxLines = 1, fontWeight = if (page.outlineLevel == 0) FontWeight.SemiBold else FontWeight.Normal) },
                                supportingContent = { Text(listOfNotNull(page.customNumber, page.tags.takeIf { it.isNotEmpty() }?.joinToString(" · ")).joinToString(" · ").ifBlank { tr("Page ${index + 1}", "第 ${index + 1} 页") }, color = MutedInk, maxLines = 1) },
                                leadingContent = { if (page.bookmarked) Icon(InkloomIcons.BookmarkSet, tr("Bookmarked", "已收藏"), tint = Ink) else Text((index + 1).toString(), color = MutedInk) },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (hasChildren) IconButton(onClick = { onTogglePageOutlineCollapsed(document.id, page.id) }) { Icon(if (page.outlineCollapsed) InkloomIcons.ChevronRight else InkloomIcons.ChevronDown, if (page.outlineCollapsed) tr("Expand", "展开") else tr("Collapse", "折叠")) }
                                        Box {
                                            IconButton(onClick = { outlineMenuPageId = page.id }) { Icon(InkloomIcons.MoreVertical, tr("Edit outline item", "编辑大纲项目")) }
                                            DropdownMenu(expanded = outlineMenuPageId == page.id, onDismissRequest = { outlineMenuPageId = null }) {
                                                StudioMenuItem(
                                                    text = { Text(tr("Rename", "重命名")) },
                                                    leadingIcon = { Icon(InkloomIcons.Pen, null) },
                                                    onClick = { outlineMenuPageId = null; outlineRenamePageId = page.id; outlineRenameText = page.title },
                                                )
                                                StudioMenuItem(
                                                    text = { Text(tr("Move up", "上移")) },
                                                    leadingIcon = { Icon(InkloomIcons.ArrowUp, null) },
                                                    enabled = index > 0,
                                                    onClick = { outlineMenuPageId = null; onMovePage(document.id, page.id, -1) },
                                                )
                                                StudioMenuItem(
                                                    text = { Text(tr("Move down", "下移")) },
                                                    leadingIcon = { Icon(InkloomIcons.ArrowDown, null) },
                                                    enabled = index < document.pages.lastIndex,
                                                    onClick = { outlineMenuPageId = null; onMovePage(document.id, page.id, 1) },
                                                )
                                                HorizontalDivider()
                                                StudioMenuItem(
                                                    text = { Text(tr("Promote level", "提升层级")) },
                                                    leadingIcon = { Icon(InkloomIcons.IndentLess, null) },
                                                    enabled = page.outlineLevel > 0,
                                                    onClick = { outlineMenuPageId = null; onChangePageOutlineLevel(document.id, page.id, -1) },
                                                )
                                                StudioMenuItem(
                                                    text = { Text(tr("Demote level", "降低层级")) },
                                                    leadingIcon = { Icon(InkloomIcons.IndentMore, null) },
                                                    enabled = index > 0 && page.outlineLevel < 3,
                                                    onClick = { outlineMenuPageId = null; onChangePageOutlineLevel(document.id, page.id, 1) },
                                                )
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.padding(start = (page.outlineLevel * 18).dp).semantics { selected = page.id == selectedPage.id }.clickable { jumpToPage(page.id); overlays.outlineOpen = false },
                                colors = ListItemDefaults.colors(containerColor = if (page.id == selectedPage.id) SageContainer else Color.Transparent),
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { overlays.outlineOpen = false }) { Text(tr("Done", "完成")) } },
            )
        }
        outlineRenamePageId?.let { pageId ->
            StudioDialog(
                onDismissRequest = { outlineRenamePageId = null },
                title = { Text(tr("Rename outline item", "重命名大纲项目")) },
                text = { StudioOutlinedTextField(outlineRenameText, { outlineRenameText = it }, label = { Text(tr("Page title", "页面标题")) }, singleLine = true) },
                confirmButton = { Button(enabled = outlineRenameText.isNotBlank(), onClick = { onRenamePage(document.id, pageId, outlineRenameText); outlineRenamePageId = null }) { Text(tr("Save", "保存")) } },
                dismissButton = { TextButton(onClick = { outlineRenamePageId = null }) { Text(tr("Cancel", "取消")) } },
            )
        }
        if (overlays.searchOpen) {
            val results = documentSearchHits
            val unindexedPdfPages = document.pages.count { it.background is PageBackground.Pdf && it.pdfTextIndexVersion == 0 }
            StudioDialog(
                onDismissRequest = { overlays.searchOpen = false },
                title = { Text(tr("Search this note", "搜索此笔记")) },
                text = { Column(Modifier.dialogContentWidth(340.dp, 560.dp)) {
                    StudioOutlinedTextField(documentQuery, { documentQuery = it; searchFocus = null }, leadingIcon = { Icon(InkloomIcons.Search, null) }, placeholder = { Text(tr("Search", "搜索")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StudioFilterChip(selected = recognitionLanguageTag == "en-US", onClick = { recognitionLanguageTag = "en-US" }, label = { Text("English") })
                        StudioFilterChip(selected = recognitionLanguageTag == "zh-Hans", onClick = { recognitionLanguageTag = "zh-Hans" }, label = { Text("简体中文") })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = !imageOcrRecognizing,
                            onClick = {
                                recognitionMessage = null
                                onRecognizeImages(document.id, selectedPage.id, recognitionLanguageTag) { result ->
                                    recognitionMessage = result.fold(
                                        onSuccess = { count -> if (settings.language == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "已识别 $count 行图片文字。" else "Recognized $count image text lines." },
                                        onFailure = { error -> error.message ?: if (settings.language == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "图片文字识别失败。" else "Image text recognition failed." },
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            if (imageOcrRecognizing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(InkloomIcons.Scan, null)
                            Spacer(Modifier.width(6.dp)); Text(tr("OCR current page", "识别当前页"))
                        }
                    }
                    OutlinedButton(
                        enabled = !documentRecognizing && !imageOcrRecognizing,
                        onClick = {
                            recognitionMessage = null
                            onRecognizeDocument(document.id, recognitionLanguageTag) { result ->
                                recognitionMessage = result.fold(
                                    onSuccess = { count -> if (settings.language == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "整本笔记已识别 $count 行内容。" else "Indexed $count text lines across this notebook." },
                                    onFailure = { error -> error.message ?: if (settings.language == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) "整本笔记识别失败。" else "Notebook recognition failed." },
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (documentRecognizing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(InkloomIcons.Book, null)
                        Spacer(Modifier.width(6.dp)); Text(tr("Index the whole notebook", "识别整本笔记"))
                    }
                    recognitionMessage?.let { Text(it, Modifier.padding(top = 4.dp), color = MutedInk, fontSize = 12.sp) }
                    if (unindexedPdfPages > 0) Surface(Modifier.fillMaxWidth().padding(top = 10.dp), color = Workspace, shape = RoundedCornerShape(10.dp)) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (pdfIndexing) tr("Indexing PDF text…", "正在索引 PDF 文字…") else tr("$unindexedPdfPages PDF pages need a text index.", "$unindexedPdfPages 个 PDF 页面需要建立文字索引。"), Modifier.weight(1f), color = MutedInk, fontSize = 12.sp)
                            if (pdfIndexing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            else TextButton(onClick = { onIndexPdfText(document.id) }) { Text(tr("Index now", "立即索引")) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (documentQuery.isNotBlank() && results.isEmpty()) Text(tr("No matches", "没有匹配结果"), color = MutedInk)
                    else LazyColumn(Modifier.heightIn(max = 340.dp)) { items(results, key = { (page, hit) -> "${page.id}:${hit.occurrenceIndex}" }) { (page, hit) ->
                        ListItem(
                            headlineContent = { Text(page.title) },
                            supportingContent = { Text(hit.snippet, maxLines = 2) },
                            leadingContent = { Text(when (hit.source) { PageSearchSource.PDF -> "PDF"; PageSearchSource.OBJECT -> "OBJ"; PageSearchSource.PAGE -> "PAGE"; PageSearchSource.HANDWRITING -> "INK"; PageSearchSource.IMAGE_OCR -> "OCR" }, color = MutedInk, fontSize = 9.sp) },
                            trailingContent = if (hit.source == PageSearchSource.HANDWRITING && hit.recognizedBlockId != null) {{
                                TextButton(onClick = { handwritingConversionHit = page to hit }) { Text(tr("To text", "转文字")) }
                            }} else null,
                            modifier = Modifier.clickable { searchFocus = hit; jumpToPage(page.id); overlays.searchOpen = false },
                        )
                    } }
                } },
                confirmButton = { TextButton(onClick = { overlays.searchOpen = false }) { Text(tr("Done", "完成")) } },
            )
        }
        handwritingConversionHit?.let { (page, hit) ->
            StudioDialog(
                onDismissRequest = { handwritingConversionHit = null },
                title = { Text(tr("Convert handwriting to text", "手写转文字")) },
                text = { Text(tr("Adds “${hit.snippet}” as text over the ink.", "将“${hit.snippet}”作为文字添加在手写上方。")) },
                confirmButton = {
                    Button(onClick = {
                        hit.recognizedBlockId?.let { onConvertHandwriting(document.id, page.id, it) }
                        handwritingConversionHit = null
                        overlays.searchOpen = false
                        jumpToPage(page.id)
                    }) { Text(tr("Add as text", "添加为文字")) }
                },
                dismissButton = { TextButton(onClick = { handwritingConversionHit = null }) { Text(tr("Cancel", "取消")) } },
            )
        }
    }
    editorDialogs()
}

/** True when [uri] starts with the CSFCHUNK magic of a .clip file. */
/** Create file object takes pictures, .clip, Photoshop and Inkloom files. */
internal val FILE_OBJECT_TYPES = arrayOf("image/*", "image/vnd.adobe.photoshop", "application/zip", "application/octet-stream")

private fun isClipFile(context: android.content.Context, uri: Uri): Boolean = runCatching {
    requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        val head = ByteArray(8); var read = 0
        while (read < head.size) { val n = input.read(head, read, head.size - read); if (n < 0) break; read += n }
        app.inkloom.document.clip.ClipContainer.isClipHeader(head.copyOf(read))
    }
}.getOrDefault(false)

/** True when [uri] holds an Inkloom package, whatever it is called. */
private fun isInkloomPackage(context: android.content.Context, uri: Uri): Boolean = runCatching {
    requireNotNull(context.contentResolver.openInputStream(uri)).use(app.inkloom.document.InkloomPackageSniffer::isPackage)
}.getOrDefault(false)

/** True when [uri] is a zip holding a pixel canvas's project.json (豆豆速写's and 像素's hand-over format). */
private fun isPixelProjectZip(context: android.content.Context, uri: Uri): Boolean = runCatching {
    java.util.zip.ZipInputStream(requireNotNull(context.contentResolver.openInputStream(uri))).use { zip ->
        generateSequence { zip.nextEntry }.take(4096).any { it.name.substringAfterLast('/') == "project.json" }
    }
}.getOrDefault(false)

/** The page's shape on screen: its visible width over height, pixel art's wide or tall pixels included. */
internal fun pageDisplayAspect(page: app.inkloom.document.InkPage): Float =
    PageCropTransform.visibleWidth(page) / PageCropTransform.visibleHeight(page).coerceAtLeast(1f) *
        (if (page.pixelArt) page.pixelAspect.coerceIn(.5f, 2f) else 1f)

/** Shared types that are layered files rather than flat pictures. */
private val LAYERED_ARTWORK_TYPES = setOf("image/vnd.adobe.photoshop", "image/x-photoshop", "application/x-photoshop", "image/openraster")

/** A shared layered file's name with the extension its reader needs: the type's when the name has none. */
private fun layeredArtworkName(name: String, type: String): String = when {
    name.contains('.') -> name
    type == "image/openraster" -> "$name.ora"
    type in LAYERED_ARTWORK_TYPES -> "$name.psd"
    else -> "$name.zip"
}

/** How much darker than the paper the area outside a capped infinite page is. */
private const val OUTSIDE_PAGE_SHADE = .08f
/** How long the Library shows before unused brush files are looked for: the last strokes are saved by then. */
private const val BRUSH_CLEANUP_DELAY_MILLIS = 2_000L
/** A selection layer's paint and layer opacity: its painted area is the selection, shown see-through. */
private const val SELECTION_LAYER_COLOR = 0xFF4CAF7D.toInt()
