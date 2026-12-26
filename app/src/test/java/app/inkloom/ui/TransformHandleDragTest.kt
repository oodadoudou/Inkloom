package app.inkloom.ui

import android.view.MotionEvent
import app.inkloom.engine.v5.tools.SelectionInterpolation
import app.inkloom.engine.v5.tools.SelectionMeshSurface
import app.inkloom.engine.v5.tools.SelectionTransformMode
import app.inkloom.engine.v5.tools.SelectionTransformPose
import app.inkloom.settings.AppSettings
import app.inkloom.settings.UiLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Each transform panel mode's result for given handle drags, as the matrix that maps the box's
 * old points to their new places; and the panel's rows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class TransformHandleDragTest {
    /** A 40 × 20 box centred on (50, 50) of a 100 px page shown 100 px wide: page and view pixels agree. */
    private val box = SelectionTransformPose(50f, 50f, 40f, 20f)

    private fun dragged(mode: SelectionTransformMode, from: Pair<Float, Float>, to: Pair<Float, Float>): SelectionCanvasTransform =
        SelectionCanvasTransform(box, 100, 100, 1f, changed = {}).also { transform ->
            transform.mode = mode
            fun send(action: Int, point: Pair<Float, Float>) {
                MotionEvent.obtain(0L, 0L, action, point.first, point.second, 0).also {
                    try { transform.touch(it, point.first, point.second, 100, 100, 1f) } finally { it.recycle() }
                }
            }
            send(MotionEvent.ACTION_DOWN, from)
            send(MotionEvent.ACTION_MOVE, (from.first + to.first) / 2f to (from.second + to.second) / 2f)
            send(MotionEvent.ACTION_MOVE, to)
            send(MotionEvent.ACTION_UP, to)
        }

    private fun assertMaps(transform: SelectionCanvasTransform, vararg pairs: Pair<Pair<Float, Float>, Pair<Float, Float>>) {
        val mapping = transform.pose.rasterMappingFrom(box)
        pairs.forEach { (from, to) ->
            val (x, y) = mapping.forward(from.first, from.second)
            assertEquals("$from x", to.first, x, .05f)
            assertEquals("$from y", to.second, y, .05f)
        }
    }

    @Test fun freeTransformCornerScalesFreelyAboutTheOppositeCorner() =
        assertMaps(dragged(SelectionTransformMode.FREEFORM, 70f to 60f, 100f to 65f),
            (30f to 40f) to (30f to 40f), (70f to 60f) to (100f to 65f), (30f to 60f) to (30f to 65f), (50f to 50f) to (65f to 52.5f))

    @Test fun freeTransformEdgeStretchesOneWayAndIgnoresTheOther() =
        assertMaps(dragged(SelectionTransformMode.FREEFORM, 70f to 50f, 80f to 60f),
            (30f to 40f) to (30f to 40f), (70f to 40f) to (80f to 40f), (70f to 60f) to (80f to 60f))

    @Test fun freeTransformTurnsWhenDraggedOutsideTheBox() =
        assertMaps(dragged(SelectionTransformMode.FREEFORM, 90f to 50f, 50f to 90f),
            (50f to 50f) to (50f to 50f), (70f to 50f) to (50f to 70f), (50f to 40f) to (60f to 50f))

    @Test fun freeTransformMovesWhenDraggedInside() =
        assertMaps(dragged(SelectionTransformMode.FREEFORM, 40f to 45f, 52f to 50f),
            (30f to 40f) to (42f to 45f), (70f to 60f) to (82f to 65f))

    @Test fun scaleCornerScalesLikeFreeTransform() =
        assertMaps(dragged(SelectionTransformMode.SCALE, 70f to 60f, 100f to 65f),
            (30f to 40f) to (30f to 40f), (70f to 60f) to (100f to 65f))

    @Test fun scaleDoesNothingWhenDraggedOutsideTheBox() {
        val transform = dragged(SelectionTransformMode.SCALE, 90f to 50f, 50f to 90f)
        assertTrue(transform.pose.rasterMappingFrom(box).isIdentity)
    }

    @Test fun distortCornerMovesThatCornerAlone() =
        assertMaps(dragged(SelectionTransformMode.DISTORT, 30f to 40f, 22f to 31f),
            (30f to 40f) to (22f to 31f), (70f to 40f) to (70f to 40f), (70f to 60f) to (70f to 60f), (30f to 60f) to (30f to 60f))

    @Test fun distortEdgeMovesItsWholeEdge() =
        assertMaps(dragged(SelectionTransformMode.DISTORT, 30f to 50f, 20f to 55f),
            (30f to 40f) to (20f to 45f), (30f to 60f) to (20f to 65f), (70f to 40f) to (70f to 40f), (70f to 60f) to (70f to 60f))

    @Test fun rotateCornerTurnsAboutTheCentre() =
        assertMaps(dragged(SelectionTransformMode.ROTATE, 70f to 60f, 40f to 70f),
            (50f to 50f) to (50f to 50f), (70f to 50f) to (50f to 70f))

    @Test fun rotateTurnsWhenDraggedOutsideAndMovesWhenDraggedInside() {
        assertMaps(dragged(SelectionTransformMode.ROTATE, 90f to 50f, 50f to 90f), (70f to 50f) to (50f to 70f))
        assertMaps(dragged(SelectionTransformMode.ROTATE, 45f to 50f, 55f to 60f), (30f to 40f) to (40f to 50f))
    }

    @Test fun turningAfterADistortCarriesTheDistortedCorners() {
        val transform = dragged(SelectionTransformMode.DISTORT, 70f to 60f, 80f to 65f)
        val before = transform.pose.rasterMappingFrom(box)
        val points = listOf(30f to 40f, 70f to 40f, 70f to 60f, 30f to 60f, 50f to 50f)
        val distorted = points.map { before.forward(it.first, it.second) }
        // A quarter turn about the box's centre (50, 50), dragged outside the box in Rotate.
        transform.mode = SelectionTransformMode.ROTATE
        fun send(action: Int, point: Pair<Float, Float>) = MotionEvent.obtain(0L, 0L, action, point.first, point.second, 0).also {
            try { transform.touch(it, point.first, point.second, 100, 100, 1f) } finally { it.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, 95f to 50f)
        send(MotionEvent.ACTION_MOVE, 82f to 82f)
        send(MotionEvent.ACTION_MOVE, 50f to 95f)
        send(MotionEvent.ACTION_UP, 50f to 95f)
        val after = transform.pose.rasterMappingFrom(box)
        points.zip(distorted).forEach { (point, was) ->
            val (x, y) = after.forward(point.first, point.second)
            assertEquals("$point x", 50f - (was.second - 50f), x, .05f)
            assertEquals("$point y", 50f + (was.first - 50f), y, .05f)
        }
    }

    private fun SelectionCanvasTransform.drag(vararg points: Pair<Float, Float>) = points.forEachIndexed { index, point ->
        val action = when (index) { 0 -> MotionEvent.ACTION_DOWN; points.lastIndex -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
        MotionEvent.obtain(0L, 0L, action, point.first, point.second, 0).also {
            try { touch(it, point.first, point.second, 100, 100, 1f) } finally { it.recycle() }
        }
    }

    @Test fun turningTheFrameAloneLeavesThePictureAndTurnsTheBox() {
        val transform = SelectionCanvasTransform(box, 100, 100, 1f, changed = {})
        transform.frameOnly = true
        transform.drag(90f to 50f, 78.28f to 78.28f, 78.28f to 78.28f)
        assertEquals(45f, transform.pose.angle, .1f)
        assertMaps(transform, (30f to 40f) to (30f to 40f), (70f to 40f) to (70f to 40f), (70f to 60f) to (70f to 60f), (30f to 60f) to (30f to 60f))
        // The scale read out stays 100 %, though the turned box round the picture has another size.
        assertEquals(100f, 100f * transform.pose.width / transform.scaleOriginal.width, .01f)
        assertEquals(100f, 100f * transform.pose.height / transform.scaleOriginal.height, .01f)
    }

    @Test fun scalingAfterAFrameTurnGoesAlongTheFramesSides() {
        val transform = SelectionCanvasTransform(box, 100, 100, 1f, changed = {})
        transform.frameOnly = true
        transform.drag(90f to 50f, 78.28f to 78.28f, 78.28f to 78.28f)
        val pose = transform.pose
        val along = Math.toRadians(pose.angle.toDouble()).let { kotlin.math.cos(it).toFloat() to kotlin.math.sin(it).toFloat() }
        val edge = 50f + along.first * pose.width / 2f to 50f + along.second * pose.width / 2f
        val to = edge.first + along.first * 10f to edge.second + along.second * 10f
        transform.drag(edge, to, to)
        // Distances along the frame's side grow by one factor; across it nothing moves.
        val factor = (pose.width + 10f) / pose.width
        val mapping = transform.pose.rasterMappingFrom(box)
        val (ax, ay) = mapping.forward(50f, 50f); val (bx, by) = mapping.forward(50f + along.first * 5f, 50f + along.second * 5f)
        assertEquals(5f * factor, kotlin.math.hypot(bx - ax, by - ay), .05f)
        val (cx, cy) = mapping.forward(50f - along.second * 5f, 50f + along.first * 5f)
        assertEquals(5f, kotlin.math.hypot(cx - ax, cy - ay), .05f)
    }

    @Test fun movingAfterAFrameTurnOnlyMovesThePicture() {
        val transform = SelectionCanvasTransform(box, 100, 100, 1f, changed = {})
        transform.frameOnly = true
        transform.drag(90f to 50f, 78.28f to 78.28f, 78.28f to 78.28f)
        transform.drag(50f to 44f, 56f to 48f, 62f to 52f)
        val mapping = transform.pose.rasterMappingFrom(box)
        assertTrue("$mapping", mapping is app.inkloom.engine.v5.tools.SelectionAffineTransform)
        val (x, y) = mapping.forward(30f, 40f); val (x2, y2) = mapping.forward(70f, 60f)
        assertEquals(40f, x2 - x, 1e-3f); assertEquals(20f, y2 - y, 1e-3f)
        assertTrue("moved right", x > 38f)
    }

    @Test fun rotate90AndFlipTurnTheBoxAboutItsCentre() {
        val transform = SelectionCanvasTransform(box, 100, 100, 1f, changed = {})
        transform.rotate90(clockwise = true)
        // 40 × 20 about (50, 50): an even difference, so no half pixel to drop.
        assertMaps(transform, (30f to 40f) to (60f to 30f), (70f to 60f) to (40f to 70f))
        transform.flip(horizontal = true)
        transform.rotate90(clockwise = true)
        transform.flip(horizontal = true)
        assertMaps(transform, (30f to 40f) to (30f to 40f), (70f to 60f) to (70f to 60f))
    }

    // The panel's rows.

    private fun panel(pixelSizes: Boolean = false, calls: MutableList<String> = mutableListOf()) = toolSettings(app.inkloom.model.EditorTool.SELECT,
        ToolSettingsInput(AppSettings(language = UiLanguage.SIMPLIFIED_CHINESE), {}, pixelSizes = pixelSizes,
            transform = TransformSettingsInput(SelectionTransformMode.FREEFORM, onMode = { calls += "mode $it" },
                onFinish = { calls += "finish $it" }, onFlip = { calls += "flip $it" }, onRotate90 = { calls += "turn $it" })))

    @Test fun anOpenTransformReplacesTheToolsSettingsWithItsPanelAlwaysShown() {
        val rows = panel()
        assertEquals(listOf("transform.mode", "transform.finish", "transform.frameOnly", "transform.keepLineWidth", "transform.mesh", "transform.overlap", "moveSnap.canvas", "moveSnap.layers",
            "transform.flip", "transform.rotate90", "transform.resampling",
            "transform.resampling.drag", "transform.resampling.preview", "transform.resampling.result"), rows.map { it.id })
                assertEquals("确定 · 中止", rows[1].label)
        assertEquals(listOf("只转框，不转内容", "维持图形的线宽", "分割数", "重叠区域"), rows.subList(2, 6).map { it.label })
        assertEquals(listOf("吸附画布中线和边缘", "吸附其他图层"), rows.subList(6, 8).map { it.label })
        assertEquals("水平翻转 · 垂直翻转", rows[8].label)
        assertEquals("逆时针 90° · 顺时针 90°", rows[9].label)
        assertEquals(listOf("自由变换", "缩放", "扭曲", "旋转", "透视", "晶格变形", "网格变形"), TransformPanelModes.map { transformPanelModeLabel(it, UiLanguage.SIMPLIFIED_CHINESE) })
        assertEquals(listOf("拖动时", "预览", "确定时"), rows.takeLast(3).map { it.label })
    }

    @Test fun theMarqueeShowsTheTransformsRowsBeforeOneIsOpen() {
        val picked = mutableListOf<SelectionTransformMode>()
        val idle = TransformSettingsInput(null, onMode = { picked += it }, onFinish = {}, onFlip = {}, onRotate90 = {}, open = false)
        fun rows(shape: app.inkloom.settings.SelectionShape) = toolSettings(app.inkloom.model.EditorTool.SELECT, ToolSettingsInput(
            AppSettings(language = UiLanguage.SIMPLIFIED_CHINESE, selectionShape = shape), {}, idleTransform = idle)).map { it.id }
        val open = panel().map { it.id }
        assertTrue(rows(app.inkloom.settings.SelectionShape.RECTANGLE).containsAll(open))
        assertTrue(rows(app.inkloom.settings.SelectionShape.ELLIPSE).containsAll(open))
        assertTrue("the lasso has its own rows", rows(app.inkloom.settings.SelectionShape.FREEFORM).none { it == "transform.mode" })
    }

    @Test fun aMeshAndALatticeOpenWithTheChosenDivisions() {
        val transform = SelectionCanvasTransform(SelectionTransformPose(50f, 50f, 20f, 20f), 100, 100, 1f, changed = {})
        transform.changeMode(SelectionTransformMode.LATTICE, divisions = 4)
        assertEquals(25, transform.pose.mesh?.size)
        assertEquals(SelectionMeshSurface.PULLED, transform.pose.meshSurface)
        // Turning to the mesh keeps the points there are; a mode without points leaves the picture as it is.
        transform.changeMode(SelectionTransformMode.WARP, divisions = 2)
        assertEquals(25, transform.pose.mesh?.size)
        assertEquals(SelectionMeshSurface.THROUGH, transform.pose.meshSurface)
        val before = transform.pose
        transform.changeMode(SelectionTransformMode.SCALE, divisions = 2)
        assertEquals(before, transform.pose)
    }

    @Test fun aDragTakenOverFromTheMarqueeMovesTheBox() {
        val transform = SelectionCanvasTransform(SelectionTransformPose(50f, 50f, 20f, 20f), 100, 100, 1f, changed = {})
        // The view shows the 100 px page at twice its size.
        transform.beginMove(100f, 100f, 120f, 110f, 200, 200)
        assertEquals(60f, transform.pose.centerX, .01f)
        assertEquals(55f, transform.pose.centerY, .01f)
        assertEquals(20f, transform.pose.width, .01f)
    }

    @Test fun pixelArtHasNoResamplingToChoose() =
        assertEquals(listOf("transform.mode", "transform.finish", "transform.frameOnly", "transform.keepLineWidth", "transform.mesh", "transform.overlap", "moveSnap.canvas", "moveSnap.layers",
            "transform.flip", "transform.rotate90"), panel(pixelSizes = true).map { it.id })

    @Test fun resamplingChoicesReadAsTheirQuality() {
        val zh = UiLanguage.SIMPLIFIED_CHINESE
        assertEquals(listOf("最近邻（硬边缘）", "双线性（较平滑）", "双三次（较锐利）", "Lanczos 2（良品质）", "Lanczos 3（高品质）"),
            SelectionInterpolation.entries.map { resamplingLabel(it, zh) })
        assertEquals(listOf("最近邻（简易）", "双线性（简易）"), DragResamplingMethods.map { resamplingLabel(it, zh, whileDragging = true) })
        val defaults = AppSettings()
        assertEquals(SelectionInterpolation.BILINEAR, defaults.transformDragResampling)
        assertEquals(SelectionInterpolation.BILINEAR, defaults.transformPreviewResampling)
        assertEquals(SelectionInterpolation.BICUBIC, defaults.selectionInterpolation)
    }
}
