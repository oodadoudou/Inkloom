package app.inkloom.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.FrameBorder
import app.inkloom.document.FrameBorderEdits
import app.inkloom.document.FrameDivision
import app.inkloom.document.FrameFolderCombine
import app.inkloom.document.FrameFolderCombining
import app.inkloom.document.FrameGeometry
import app.inkloom.document.FrameNames
import app.inkloom.document.FrameShapes
import app.inkloom.document.PageGeometryEdit
import app.inkloom.document.InkPage
import app.inkloom.document.PreparedPageGeometry
import app.inkloom.settings.AppSettings
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** CSP's frame border commands. */
internal enum class FrameAction { CREATE, DIVIDE_EQUALLY, COMBINE, DELETE_SELECTED, SETTINGS, REMOVE_BORDER, TOGGLE_OUTSIDE }

/**
 * Binds the frame tool to the active frame border folder and runs frame commands. [runEdit]
 * prepares and applies an undoable page edit, then calls back with the page after it.
 */
@Composable
internal fun FrameBorderHost(view: InkCanvasView, page: InkPage, activeLayerId: String, settings: AppSettings, assets: DocumentAssetService,
                             drawingColor: Int, action: FrameAction?, onActionDone: () -> Unit,
                             runEdit: ((InkPage) -> PreparedPageGeometry, (InkPage) -> Unit) -> Unit, selectLayer: (String) -> Unit,
                             selectedLayerIds: Set<String> = emptySet(), snapLines: Pair<List<Float>, List<Float>> = emptyList<Float>() to emptyList()) {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    val context = LocalContext.current
    val names = FrameNames(tr("Frame", "分格"), tr("Layer 1", "图层 1"), tr("Frame border", "分格框线"))
    val folder = activeFrameFolder(page.layers, activeLayerId)
    // The frame tools work on the visible (cropped) page; frames are kept in whole-page fractions.
    val crop = page.crop
    val visibleWidth = app.inkloom.document.PageCropTransform.visibleWidth(page)
    val visibleHeight = app.inkloom.document.PageCropTransform.visibleHeight(page)
    fun edit(folderId: String, division: FrameDivision = FrameDivision.BORDER_ONLY, change: (FrameBorder) -> FrameBorder) =
        runEdit({ current -> FrameBorderEdits.update(assets, current, folderId, change(requireNotNull(current.layers.first { it.id == folderId }.frame)), names, division) }) {}
    SideEffect {
        view.frameTool.mode = settings.frameToolMode
        view.frameTool.folderId = folder?.id
        view.frameTool.frames = app.inkloom.document.FrameCrop.project(folder?.frame?.frames.orEmpty(), crop)
        view.frameTool.pageWidth = visibleWidth
        view.frameTool.pageHeight = visibleHeight
        view.frameTool.follow = frameFollowDistance(settings)
        view.frameTool.keep = settings.frameGutterKeep
        view.frameTool.snapXs = snapLines.first.map { app.inkloom.document.FrameCrop.projectX(it, crop) }
        view.frameTool.snapYs = snapLines.second.map { app.inkloom.document.FrameCrop.projectY(it, crop) }
        val creation = FrameCreation(settings)
        creation.bind(view.frameTool)
        view.onFrameEdit = { folderId, request ->
            if (folderId == FrameToolController.NEW_FOLDER) runEdit({ current -> creation.newFolder(assets, current, activeLayerId, request, drawingColor, names) }) { after ->
                creation.selectMade(page, after)?.let(selectLayer)
            } else {
                val division = if (request is FrameEditRequest.Divide || request is FrameEditRequest.Cut) creation.division else FrameDivision.BORDER_ONLY
                edit(folderId, division) { border ->
                    val visible = border.copy(frames = app.inkloom.document.FrameCrop.project(border.frames, crop))
                    framesAfter(visible, request, creation.gutters, visibleWidth, visibleHeight).let { it.copy(frames = app.inkloom.document.FrameCrop.unproject(it.frames, crop)) }
                }
            }
        }
    }
    BalloonToolBinding(view, page, activeLayerId, settings, drawingColor)
    EffectLineToolBinding(view, page, activeLayerId, settings, drawingColor)
    val target = folder
    // Two or more frame border folders chosen in the layer palette combine as folders.
    val combinedFolders = (selectedLayerIds + activeLayerId).filter { id -> page.layers.any { it.id == id && it.frame != null } }
    if (action == FrameAction.COMBINE && combinedFolders.size >= 2) {
            var how by remember { mutableStateOf(FrameFolderCombine.BORDER) }
            StudioDialog(onDismissRequest = onActionDone, title = { Text(tr("Combine frames", "合并分格")) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FrameFolderCombine.entries.forEach { option ->
                        StudioFilterChip(how == option, { how = option }, label = { Text(when (option) {
                            FrameFolderCombine.BORDER -> tr("Combine border", "合并框线")
                            FrameFolderCombine.FOLDER_ONLY -> tr("Combine only folder", "仅合并文件夹")
                            FrameFolderCombine.COMMON_FOLDER -> tr("Create common folder", "创建共同文件夹")
                        }) })
                    }
                }
            }, confirmButton = { TextButton({
                runEdit({ current -> FrameFolderCombining.combine(assets, current, combinedFolders, how, names, tr("Folder", "文件夹"),
                    maxOf(settings.frameHorizontalGutter, settings.frameVerticalGutter)) }) {}
                onActionDone()
            }) { Text(tr("OK", "确定")) } }, dismissButton = { TextButton(onActionDone) { Text(tr("Cancel", "取消")) } })
    } else when (action) {
        null -> Unit
        FrameAction.CREATE -> {
            var lineWidth by remember { mutableFloatStateOf(6f) }
            var margin by remember { mutableFloatStateOf((minOf(page.width, page.height) * .06f).roundToInt().toFloat()) }
            var drawBorder by remember { mutableStateOf(true) }
            StudioDialog(onDismissRequest = onActionDone, title = { Text(tr("New frame border folder", "新建分格文件夹")) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioCheckRow(tr("Draw border", "描绘框线"), drawBorder, { drawBorder = it })
                    StudioSliderRow(tr("Line width", "线宽"), lineWidth, .5f..60f, { lineWidth = it }, unit = "px")
                    StudioSliderRow(tr("Margin", "页边距"), margin, 0f..minOf(page.width, page.height) / 3f, { margin = it }, unit = "px")
                }
            }, confirmButton = { TextButton({
                var after: InkPage? = null
                runEdit({ current ->
                    FrameBorderEdits.create(assets, current, activeLayerId, FrameBorder(listOf(FrameGeometry.pageFrame(current.width, current.height, margin)),
                        drawBorder = drawBorder, lineWidth = lineWidth, colorArgb = drawingColor), names).also { after = it.edit.after }
                }) { _ -> after?.let { updated ->
                    // Draw on the new folder's content layer straight away.
                    updated.layers.firstOrNull { layer -> page.layers.none { it.id == layer.id } && layer.parentId != null && layer.frameBorderOf == null }?.id?.let(selectLayer)
                } }
                onActionDone()
            }) { Text(tr("OK", "确定")) } }, dismissButton = { TextButton(onActionDone) { Text(tr("Cancel", "取消")) } })
        }
        else -> if (target == null) {
            SideEffect { Toast.makeText(context, tr("Select a frame border folder first", "请先选择分格文件夹"), Toast.LENGTH_SHORT).show(); onActionDone() }
        } else when (action) {
            FrameAction.DIVIDE_EQUALLY -> {
                var columns by remember { mutableFloatStateOf(2f) }
                var rows by remember { mutableFloatStateOf(2f) }
                var fitted by remember { mutableStateOf(true) }
                StudioDialog(onDismissRequest = onActionDone, title = { Text(tr("Divide frame border equally", "等分分格")) }, text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StudioSliderRow(tr("Columns", "列数"), columns, 1f..10f, { columns = it.roundToInt().toFloat() }, decimals = 0)
                        StudioSliderRow(tr("Rows", "行数"), rows, 1f..10f, { rows = it.roundToInt().toFloat() }, decimals = 0)
                        StudioCheckRow(tr("Fit to side direction of frame", "匹配分格边的方向"), fitted, { fitted = it })
                        StudioNote(if (view.frameTool.selected.isEmpty()) tr("Divides every frame in the folder.", "等分文件夹中的所有分格。")
                            else tr("Divides the selected frames.", "等分选中的分格。"))
                    }
                }, confirmButton = { TextButton({
                    val chosen = view.frameTool.selected.toSet()
                    edit(target.id, settings.frameDivision) { border ->
                        border.copy(frames = border.frames.flatMap { frame ->
                            if (chosen.isNotEmpty() && frame.id !in chosen) listOf(frame)
                            else if (fitted) FrameGeometry.divideFitted(frame, columns.roundToInt(), rows.roundToInt(), settings.frameHorizontalGutter,
                                settings.frameVerticalGutter, page.width, page.height)
                            else FrameGeometry.divideEqually(frame, columns.roundToInt(), rows.roundToInt(), settings.frameHorizontalGutter,
                                settings.frameVerticalGutter, page.width, page.height)
                        })
                    }
                    onActionDone()
                }) { Text(tr("OK", "确定")) } }, dismissButton = { TextButton(onActionDone) { Text(tr("Cancel", "取消")) } })
            }
            FrameAction.COMBINE, FrameAction.DELETE_SELECTED -> SideEffect {
                val chosen = view.frameTool.selected.toSet()
                val frames = target.frame?.frames.orEmpty()
                when {
                    action == FrameAction.COMBINE && chosen.size < 2 ->
                        Toast.makeText(context, tr("Select two or more frames with the frame tool", "请用分格工具选择两个以上分格"), Toast.LENGTH_SHORT).show()
                    action == FrameAction.DELETE_SELECTED && (chosen.isEmpty() || chosen.size >= frames.size) ->
                        Toast.makeText(context, tr("Select the frames to delete; one must remain", "请选择要删除的分格，至少保留一个"), Toast.LENGTH_SHORT).show()
                    action == FrameAction.COMBINE -> edit(target.id) { border ->
                        val combined = FrameShapes.combine(border.frames.filter { it.id in chosen }, page.width, page.height,
                            maxOf(settings.frameHorizontalGutter, settings.frameVerticalGutter))
                        val first = border.frames.indexOfFirst { it.id in chosen }
                        border.copy(frames = border.frames.filterIndexed { i, f -> f.id !in chosen || i == first }.map { if (it.id == combined.id) combined else it })
                    }
                    else -> edit(target.id) { border -> border.copy(frames = border.frames.filterNot { it.id in chosen }) }
                }
                view.frameTool.selected.clear()
                onActionDone()
            }
            FrameAction.SETTINGS -> {
                val border = requireNotNull(target.frame)
                var lineWidth by remember { mutableFloatStateOf(border.lineWidth) }
                var drawBorder by remember { mutableStateOf(border.drawBorder) }
                var useAsRuler by remember { mutableStateOf(border.useAsRuler) }
                var recolour by remember { mutableStateOf(false) }
                StudioDialog(onDismissRequest = onActionDone, title = { Text(tr("Frame border settings", "分格框线设置")) }, text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StudioCheckRow(tr("Draw border", "描绘框线"), drawBorder, { drawBorder = it })
                        StudioSliderRow(tr("Line width", "线宽"), lineWidth, .5f..60f, { lineWidth = it }, unit = "px")
                        StudioCheckRow(tr("Use the drawing color", "使用描绘色"), recolour, { recolour = it })
                        StudioCheckRow(tr("Snap to frames (use as ruler)", "吸附分格（用作尺规）"), useAsRuler, { useAsRuler = it })
                    }
                }, confirmButton = { TextButton({
                    edit(target.id) { it.copy(lineWidth = lineWidth, drawBorder = drawBorder, useAsRuler = useAsRuler, colorArgb = if (recolour) drawingColor else it.colorArgb) }
                    onActionDone()
                }) { Text(tr("OK", "确定")) } }, dismissButton = { TextButton(onActionDone) { Text(tr("Cancel", "取消")) } })
            }
            FrameAction.TOGGLE_OUTSIDE -> SideEffect {
                // Only the folder's own layers can show outside its frames; the border layer stays inside.
                if (page.layers.any { it.id == activeLayerId && it.parentId == target.id && it.frameBorderOf == null }) runEdit({ current ->
                    PreparedPageGeometry(PageGeometryEdit(current, current.copy(layers = current.layers.map {
                        if (it.id == activeLayerId) it.copy(outsideFrame = !it.outsideFrame) else it
                    }))) {}
                }) {}
                onActionDone()
            }
            FrameAction.REMOVE_BORDER -> SideEffect {
                // The folder and its layers stay; only the frames, mask and border layer go.
                runEdit({ current -> PreparedPageGeometry(FrameBorderEdits.removeBorder(current, target.id)) {} }) {}
                onActionDone()
            }
            else -> SideEffect(onActionDone)
        }
    }
}
