package app.inkloom

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.settings.BrushUsageState
import app.inkloom.settings.BrushUsageStore
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

class BrushStudioWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val clean = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "SIMPLIFIED_CHINESE").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false).putBoolean("showPageRail", false).commit()
            context.getSharedPreferences("inkloom_brush_usage", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_brushes", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences(app.inkloom.settings.BrushStudioCategoryStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
            app.inkloom.settings.PreferenceBrushPropertyPinStore.of(context).clear()
            resetNotebookTestLibrary(context)
            placeStudioPalette(context)
            context.getSharedPreferences(app.inkloom.settings.BrushStudioPadStore.FILE, Context.MODE_PRIVATE).edit().putBoolean("shown", true).commit()
            base.evaluate()
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(clean).around(compose)

    @Test fun studioPaletteFollowsTheAppLanguageAndSavesWhileTheCanvasDraws() {
        tap("新建笔记"); tap("创建"); tap("铅笔"); tap("铅笔")
        tap("笔刷类别 铅笔")
        // A long press lifts a brush or offers its actions; the editor opens from the wrench in its settings.
        tap("笔刷预设 HB Pencil")
        tap("全部笔刷设置")
        // Only the palette and the page remain, so its labels are the only ones on screen: the brush
        // pop-up closes as the palette opens, and a docked Brushes panel is closed here.
        val brushesPanel = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("关闭笔刷面板"))
        if (brushesPanel.fetchSemanticsNodes().isNotEmpty())
            brushesPanel.onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue("The brush pop-up gives way to the palette", find("笔刷预设 HB Pencil").isEmpty())
        assertTrue("The Studio is a palette, not a dialog", compose.onAllNodes(androidx.compose.ui.test.isDialog()).fetchSemanticsNodes().isEmpty())
        // The header is the brush's name; the Studio opens on Properties with the canvas size.
        bounds("HB Pencil"); val pad = bounds("试笔板设置")
        assertTrue("No Studio title remains", find("笔刷工作室").isEmpty())
        bounds("大小")
        tap("试笔板设置")
        bounds("预览大小")
        tap("预览颜色 红色")
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        bounds("笔刷参数")
        val livePad = drawingPad()
        val drawingBounds = Rect()
        instrumentation.runOnMainSync { assertTrue(livePad.canvas.getGlobalVisibleRect(drawingBounds)) }
        val strokeTime = SystemClock.uptimeMillis()
        val x = drawingBounds.left + drawingBounds.width() * .2f
        val y = drawingBounds.top + drawingBounds.height() * .35f
        event(MotionEvent.ACTION_DOWN, x, y, strokeTime, stylus = true)
        repeat(20) { index ->
            SystemClock.sleep(8)
            event(MotionEvent.ACTION_MOVE, x + drawingBounds.width() * .5f * (index + 1) / 20f, y, strokeTime, stylus = true)
        }
        event(MotionEvent.ACTION_UP, x + drawingBounds.width() * .5f, y, strokeTime, stylus = true)
        compose.waitUntil(5_000) { livePad.retainedStrokeCount == 1 }
        livePad.canvas.awaitStudioPaintIdle()
        compose.waitForIdle()
        capture("studio-drawing-pad-red")
        tap("清空")
        compose.waitUntil(5_000) { drawingPad() !== livePad && drawingPad().retainedStrokeCount == 0 }
        capture("studio-properties")
        val selectedLabel = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNode(androidx.compose.ui.test.hasText("属性") and androidx.compose.ui.test.isSelected())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(selectedLabel) }
        assertTrue("Selected category text must contrast with its highlight", selectedLabel.isNotEmpty() &&
            androidx.core.graphics.ColorUtils.calculateContrast(selectedLabel.single().layoutInput.style.color.toArgb(),
                app.inkloom.ui.theme.Ink.toArgb()) >= 4.5)

        assertTrue("The studio must follow the app language on an English emulator", find("Brush Studio").isEmpty())
        val pressure = bounds("压力")
        assertTrue("In a palette this narrow the pad sits under the categories and rows", pad.top > pressure.bottom)
        // Shape and Grain show the brush's own tip and texture as tiles beside the categories.
        val studioPencil = app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(
            requireNotNull(app.inkloom.model.SystemBrushCatalog.byId("system-hb-pencil")))
        fun sourceTile(group: app.inkloom.brushpresetv5.BrushOptionGroup): Rect {
            val title = app.inkloom.ui.brushSourceCards(studioPencil, group, app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE).first().title
            var tile: Rect? = null
            compose.waitUntil(5_000) { tile = find(title).firstOrNull { it.left > pressure.right }; tile != null }
            return requireNotNull(tile)
        }
        category("形状")
        sourceTile(app.inkloom.brushpresetv5.BrushOptionGroup.TIP)
        capture("studio-shape-source")
        category("颗粒")
        sourceTile(app.inkloom.brushpresetv5.BrushOptionGroup.PAPER)
        capture("studio-grain-source")
        category("防抖修正")
        // An eye pins a setting into Tool Settings at once, without saving the brush.
        val pins = app.inkloom.settings.PreferenceBrushPropertyPinStore.of(context)
        val pencil = requireNotNull(app.inkloom.model.SystemBrushCatalog.byId("system-hb-pencil"))
        val pencilPreset = app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(pencil)
        assertFalse("motionFiltering" in pins.pinned(pencil, pencilPreset))
        tap("运动过滤 显示在工具属性")
        compose.waitUntil(5_000) { "motionFiltering" in pins.pinned(pencil, pencilPreset) }
        val store = app.inkloom.importer.BrushMetadataStore(context)
        assertTrue("Pinning never edits the brush", store.load().isEmpty())
        val stabilization = bounds("此笔刷防抖")
        val adjustment = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, stabilization.left + stabilization.width() * .15f, stabilization.exactCenterY(), adjustment)
        repeat(20) { index ->
            SystemClock.sleep(8)
            event(MotionEvent.ACTION_MOVE, stabilization.left + stabilization.width() * (.15f + .6f * (index + 1) / 20f), stabilization.exactCenterY(), adjustment)
        }
        event(MotionEvent.ACTION_UP, stabilization.left + stabilization.width() * .75f, stabilization.exactCenterY(), adjustment)
        compose.waitForIdle()
        // The drag saved in place as it ended: the factory pencil's own record, under its own name.
        compose.waitUntil(5_000) { store.load().any { it.derivedFromFactoryId == "system-hb-pencil" } }
        capture("studio-stabilization")
        category("压力")
        val curve = bounds("可编辑的笔刷压力曲线")
        capture("studio-pressure")
        val started = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, curve.exactCenterX(), curve.exactCenterY(), started)
        repeat(16) { index ->
            SystemClock.sleep(8)
            event(MotionEvent.ACTION_MOVE, curve.exactCenterX(),
                curve.exactCenterY() - curve.height() * .25f * (index + 1) / 16f, started)
        }
        event(MotionEvent.ACTION_UP, curve.exactCenterX(), curve.top + curve.height() * .25f, started)
        compose.waitForIdle()
        fun savedPreset() = app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(
            store.load().single { it.derivedFromFactoryId == "system-hb-pencil" })
        compose.waitUntil(5_000) { savedPreset().dynamics.pressure.widthCurve.any { it.x in .35f..0.65f && it.y > .65f } }
        assertTrue("Pencil stabilization must persist independently in its preset", (savedPreset().stroke?.smoothing ?: 0f) > 0f)
        assertEquals("No copy is made", 1, store.load().size)
        // With the palette still open, the page under it draws with the edited brush.
        val record = store.load().single()
        drawOnCanvas(.88f)
        assertEquals(record.id, canvas().lastBrushExecutionFingerprint?.presetId)
        assertEquals(savedPreset().identity.version, canvas().lastBrushExecutionFingerprint?.presetRevision)
        bounds("笔刷参数")
        // Closing the palette keeps everything.
        tap("关闭笔刷详细面板")
        compose.waitUntil(5_000) { find("笔刷参数").isEmpty() }
        assertEquals(record.v5PresetJson, store.load().single().v5PresetJson)
        assertTrue(find("笔刷工作室").isEmpty())
    }

    /** A stylus stroke across the page at [yFraction] of its height, below the placed palette. */
    private fun drawOnCanvas(yFraction: Float) {
        val canvas = canvas()
        val previous = canvas.lastBrushExecutionFingerprint?.strokeId
        val location = IntArray(2)
        instrumentation.runOnMainSync { canvas.getLocationOnScreen(location) }
        val x = location[0] + canvas.width * .2f
        val y = location[1] + canvas.height * yFraction
        val down = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, x, y, down, stylus = true)
        repeat(20) { index ->
            SystemClock.sleep(8)
            event(MotionEvent.ACTION_MOVE, x + canvas.width * .25f * (index + 1) / 20f, y, down, stylus = true)
        }
        event(MotionEvent.ACTION_UP, x + canvas.width * .25f, y, down, stylus = true)
        compose.waitUntil(10_000) { canvas.lastBrushExecutionFingerprint?.strokeId?.let { it != previous } == true }
    }

    private fun canvas(): app.inkloom.ui.InkCanvasView {
        var result: app.inkloom.ui.InkCanvasView? = null
        compose.waitUntil(5_000) {
            instrumentation.runOnMainSync {
                fun visit(view: android.view.View) {
                    if (view is app.inkloom.ui.InkCanvasView && view.isShown) result = view
                    else if (view is android.view.ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
                }
                visit(compose.activity.window.decorView)
            }
            result != null
        }
        return requireNotNull(result)
    }

    private fun find(label: String): List<Rect> {
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
        val result = mutableListOf<Rect>()
        fun visit(node: android.view.accessibility.AccessibilityNodeInfo?) {
            node ?: return
            if (node.text?.toString() == label || node.contentDescription?.toString() == label) {
                result += Rect().also(node::getBoundsInScreen)
            }
            repeat(node.childCount) { visit(node.getChild(it)) }
        }
        visit(instrumentation.uiAutomation.rootInActiveWindow)
        // The brush pop-up beside the tool is a window of its own that never takes focus, so the
        // active window does not hold it: find its nodes on screen through their semantics.
        if (result.isEmpty()) compose.onAllNodes(androidx.compose.ui.test.hasText(label) or androidx.compose.ui.test.hasContentDescription(label))
            .fetchSemanticsNodes().forEach { node ->
                val at = node.positionOnScreen
                result += Rect(at.x.toInt(), at.y.toInt(), (at.x + node.size.width).toInt(), (at.y + node.size.height).toInt())
            }
        return result.filterNot(Rect::isEmpty)
    }

    private fun capture(name: String) {
        val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val file = requireNotNull(context.getExternalFilesDir(null)).resolve("$name.png")
        try { file.outputStream().use { screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        finally { screenshot.recycle() }
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "cp ${file.absolutePath} /data/local/tmp/inkloom-$name.png")).use { it.readBytes() }
    }

    private fun bounds(label: String, row: Rect? = null): Rect {
        var result: Rect? = null
        compose.waitUntil(5_000) {
            result = find(label).firstOrNull { row == null || it.centerY() in row.top..row.bottom }
            result != null
        }
        return requireNotNull(result)
    }

    /**
     * A Studio category, in its own list: the list is lazy and, with the pad below, short, and the
     * tool rail has a "形状" of its own.
     */
    private fun category(name: String) {
        val list = compose.onNode(androidx.compose.ui.test.hasContentDescription("笔刷类别") and androidx.compose.ui.test.hasScrollToNodeAction())
        list.performScrollToNode(androidx.compose.ui.test.hasText(name))
        compose.waitForIdle()
        val node = list.fetchSemanticsNode()
        val at = node.positionOnScreen
        val column = Rect(at.x.toInt(), at.y.toInt(), (at.x + node.size.width).toInt(), (at.y + node.size.height).toInt())
        var target: Rect? = null
        compose.waitUntil(5_000) { target = find(name).firstOrNull { column.contains(it.centerX(), it.centerY()) }; target != null }
        val rect = requireNotNull(target); val down = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, rect.exactCenterX(), rect.exactCenterY(), down)
        event(MotionEvent.ACTION_UP, rect.exactCenterX(), rect.exactCenterY(), down)
        compose.waitForIdle()
    }

    private fun tap(label: String, row: Rect? = null) {
        revealBrushCategory(compose, label); compose.waitForIdle()
        val target = bounds(label, row); val down = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, target.exactCenterX(), target.exactCenterY(), down)
        event(MotionEvent.ACTION_UP, target.exactCenterX(), target.exactCenterY(), down)
        compose.waitForIdle()
    }

    private fun drawingPad(): app.inkloom.ui.BrushDrawingPadView {
        var result: app.inkloom.ui.BrushDrawingPadView? = null
        instrumentation.runOnMainSync {
            fun visit(view: android.view.View) {
                if (view is app.inkloom.ui.BrushDrawingPadView) result = view
                else if (view is android.view.ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
            }
            android.view.inspector.WindowInspector.getGlobalWindowViews().forEach(::visit)
        }
        return requireNotNull(result)
    }

    private fun event(action: Int, x: Float, y: Float, down: Long, stylus: Boolean = false) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1,
            arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = if (stylus) MotionEvent.TOOL_TYPE_STYLUS else MotionEvent.TOOL_TYPE_FINGER }),
            arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = if (action == MotionEvent.ACTION_UP) 0f else 1f }),
            0, 0, 1f, 1f, 0, 0, if (stylus) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
    }
}
