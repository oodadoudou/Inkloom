package app.inkloom.ui

import app.inkloom.document.DocumentAssetService
import app.inkloom.document.FrameBorder
import app.inkloom.document.FrameBorderEdits
import app.inkloom.document.FrameDivision
import app.inkloom.document.FrameNames
import app.inkloom.document.FrameToolMode
import app.inkloom.document.InkPage
import app.inkloom.document.PreparedPageGeometry
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.FrameCutShape
import app.inkloom.settings.FrameInsert
import app.inkloom.settings.text

/** The frame border tools' Create frame and Cut border settings, applied to the canvas tool and the edits it asks for. */
internal class FrameCreation(private val settings: AppSettings) {
    private val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    val extras = preferences.frameTool.normalized()

    /** The Dividing method of the sub tool in use: Divide frame folder has its own. */
    val division: FrameDivision get() = if (settings.frameToolMode == FrameToolMode.CUT) extras.folderDivision else settings.frameDivision

    /** The settings whose gutters divisions use: the tool's own, or Preferences > Layer/Frame's (Space of frame border in Preferences). */
    val gutters: AppSettings get() = if (!extras.usePreferenceGap) settings
        else settings.copy(frameHorizontalGutter = preferences.display.frameGutterLeftRight, frameVerticalGutter = preferences.display.frameGutterTopBottom)

    fun bind(tool: FrameToolController) {
        tool.newFolders = extras.insert == FrameInsert.NEW_FOLDER
        tool.snapFrames = preferences.objectTool.frameSnap
        tool.cutShape = extras.cutShape
        tool.cutStep = extras.cutAngleStep.takeIf { extras.cutSnapAngle }
        tool.cutGap = extras.cutGap.takeIf { extras.cutShape != FrameCutShape.STRAIGHT && !extras.usePreferenceGap }
    }

    /** A new frame border folder holding the frame [request] draws, as Create frame sets it up. */
    fun newFolder(assets: DocumentAssetService, page: InkPage, targetId: String, request: FrameEditRequest, drawingColor: Int, names: FrameNames): PreparedPageGeometry {
        val empty = FrameBorder(emptyList(), drawBorder = extras.drawBorder, lineWidth = extras.borderWidth, colorArgb = drawingColor)
        // Drawn on the visible (cropped) page; frames are kept in whole-page fractions.
        val border = framesAfter(empty, request, gutters, app.inkloom.document.PageCropTransform.visibleWidth(page), app.inkloom.document.PageCropTransform.visibleHeight(page))
            .let { it.copy(frames = app.inkloom.document.FrameCrop.unproject(it.frames, page.crop)) }
        return FrameBorderEdits.create(assets, page, targetId, border, names, raster = extras.rasterLayer, expression = extras.rasterColor.mode,
            fillName = settings.language.text("Paper", "纸张").takeIf { extras.fillLayer })
    }

    /** The layer to draw on after a new folder: its raster layer, else the folder itself. */
    fun selectMade(before: InkPage, after: InkPage): String? {
        val made = after.layers.filter { layer -> before.layers.none { it.id == layer.id } }
        return made.firstOrNull { it.parentId != null && it.frameBorderOf == null && it.generator == null && it.frame == null }?.id
            ?: made.firstOrNull { it.frame != null }?.id
    }
}
