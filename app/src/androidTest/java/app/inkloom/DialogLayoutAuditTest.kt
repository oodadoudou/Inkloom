package app.inkloom

import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.LayerRole
import app.inkloom.document.PageBackground
import app.inkloom.document.PageTemplate
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/**
 * Every visible dialog control must stay reachable on a phone-sized window with the largest
 * common system font scale and Simplified Chinese: text, inputs and both dialog buttons.
 */
class DialogLayoutAuditTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val compact = TestRule { base, description -> object : Statement() {
        override fun evaluate() {
            fun shell(command: String) = InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand(command).close()
            val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            context.getSharedPreferences("inkloom_editor_panels", android.content.Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", android.content.Context.MODE_PRIVATE).edit().clear()
                .putString("language", "SIMPLIFIED_CHINESE").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false).putBoolean("showPageRail", false).commit()
            resetNotebookTestLibrary(context)
            shell(if (description.methodName.contains("ShortLandscape")) "wm size 1280x720" else "wm size 720x1280"); shell("wm density 320"); shell("settings put system font_scale 2.0")
            SystemClock.sleep(1500)
            try { base.evaluate() } finally {
                shell("settings put system font_scale 1.0"); shell("wm density reset"); shell("wm size reset")
                SystemClock.sleep(1500)
            }
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(compact).around(compose)

    private val page = InkPage(width = 1600f, height = 2200f, background = PageBackground.Paper(0xFFFFFFFF))

    @Test fun commonDialogsKeepEveryControlReachableAtLargeFontInChinese() {
        assertTrue("phone-sized test window", compose.activity.resources.configuration.screenWidthDp <= 400)
        assertEquals(2f, compose.activity.resources.configuration.fontScale, .01f)
        audit("页面信息", "保存", "取消") { PageMetadataDialog(page, UiLanguage.SIMPLIFIED_CHINESE, { _, _ -> }, {}) }
        audit("选择颜色", "应用", "取消") { StandardColorPickerDialog(0xFF336699.toInt(), UiLanguage.SIMPLIFIED_CHINESE, {}, {}) }
        audit(null, "应用描边", "取消描边") { SelectionStrokeDialog(0xFF000000.toInt(), 1f, UiLanguage.SIMPLIFIED_CHINESE, { _, _, _, _ -> }, {}) }
        audit(null, "保存模板", "取消") {
            CustomPageTemplateDialog(PageTemplate(name = "A4", background = PageBackground.Paper(0xFFFFFFFF)),
                UiLanguage.SIMPLIFIED_CHINESE, {}, { _, _, _, _ -> null }, {})
        }
        audit(null, "应用", "取消") {
            AdjustmentLayerDialog(InkLayer("adjust", "Adjust", role = LayerRole.ADJUSTMENT,
                adjustment = LayerAdjustment(LayerAdjustmentKind.COLOR_BALANCE)), {}, {}, {})
        }
        audit("图像滤镜", "应用", "取消") {
            RasterFilterDialog(0xFF000000.toInt(), emptyList(), {}, null, false, { _, _ -> }, { _, _ -> }, {})
        }
        audit(null, null, "取消") { ColorManagementDialog(page, UiLanguage.SIMPLIFIED_CHINESE, false, {}, {}) }
        audit("导出页面", "导出", "取消") {
            PageRasterExportDialog(page.copy(layers = listOf(InkLayer("sketch", "Sketch", draft = true))), UiLanguage.SIMPLIFIED_CHINESE, {}, {})
        }
        compose.onNodeWithText("包含草稿图层").assertIsDisplayed()
        audit(null, null, "取消") {
            PageTemplatePickerDialog(app.inkloom.document.PageTemplateLibrary(), "doc", "添加页面", page.background,
                {}, { _, _ -> }, {}, {}, { _, _ -> }, {}, { _, _, _, _ -> null }, onSaveCurrent = {})
        }
    }

    @Test fun keyboardOpenOverATextFieldKeepsTheDialogButtonsReachable() {
        audit("页面信息", "保存", "取消", focus = "标签") { PageMetadataDialog(page, UiLanguage.SIMPLIFIED_CHINESE, { _, _ -> }, {}) }
        audit("选择颜色", "应用", "取消", focus = "十六进制颜色") {
            StandardColorPickerDialog(0xFF336699.toInt(), UiLanguage.SIMPLIFIED_CHINESE, {}, {})
        }
    }


    @Test fun editorNotebookDialogsKeepEveryControlReachableAtLargeFontInChinese() {
        // The library title is readable instead of being squeezed beside its actions.
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNode(androidx.compose.ui.test.isHeading() and androidx.compose.ui.test.hasText("资料库")).assertIsDisplayed()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
        // Ellipsis is the truncation signal; CJK fallback glyphs at 2x can report vertical overflow.
        assertTrue("library title is not ellipsized", layouts.isNotEmpty() && !layouts.first().isLineEllipsized(layouts.first().lineCount - 1))
        compose.onNode(androidx.compose.ui.test.hasText("新建笔记") or androidx.compose.ui.test.hasContentDescription("新建笔记")).performClick()
        open("创建")
        compose.waitForIdle()
        // The vertical tool rail scrolls, so its last tool stays reachable in a short window.
        compose.onNode(androidx.compose.ui.test.hasContentDescription("激光笔")).performScrollTo().assertIsDisplayed()
        fun actions() = compose.onNode(androidx.compose.ui.test.hasContentDescription("操作")).performClick()
        actions(); check("操作", null, "完成")
        open("搜索当前笔记"); check("搜索此笔记", null, "完成", focus = "搜索")
        compose.onNodeWithText("完成").performClick(); compose.waitForIdle()
        actions(); open("书签"); check("书签", null, "完成")
        compose.onNodeWithText("完成").performClick(); compose.waitForIdle()
        actions(); open("页面大纲"); check("页面大纲", null, "完成")
    }

    @Test fun editorCanvasViewAndShareDialogsKeepEveryControlReachableAtLargeFontInChinese() {
        compose.onNode(androidx.compose.ui.test.hasText("新建笔记") or androidx.compose.ui.test.hasContentDescription("新建笔记")).performClick()
        open("创建")
        fun section(name: String) {
            compose.onNode(androidx.compose.ui.test.hasContentDescription("操作")).performClick()
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Actions $name")).performClick()
            compose.waitForIdle()
        }
        fun close(label: String) {
            compose.onAllNodes(hasAnyAncestor(isDialog()) and androidx.compose.ui.test.hasText(label)).let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
            compose.waitForIdle()
        }
        section("Canvas"); open("色彩管理"); check("色彩管理", null, "取消"); close("取消")
        section("Canvas"); open("画布与分辨率"); check("画布与分辨率", "应用", "取消"); close("取消")
        section("Canvas"); open("图像滤镜…"); check("图像滤镜", "应用", "取消"); close("取消")
        section("Views"); open("视图…"); check("视图", null, "完成"); close("完成")
        section("Views"); open("保存面板布局…"); check("保存面板布局", "保存", "取消", focus = "名称"); close("取消")
        // The layout manager is offered once a named layout exists.
        section("Views"); open("保存面板布局…")
        compose.onNode(hasAnyAncestor(isDialog()) and androidx.compose.ui.test.hasSetTextAction()).performTextReplacement("审计布局")
        close("保存")
        section("Views"); open("管理面板布局…"); check("面板布局", null, "完成"); close("完成")
        section("Share"); open("导出当前页"); check("导出页面", "导出", "取消"); close("取消")
        // Dialogs without their own scroll container that the static scan flagged.
        compose.onNode(androidx.compose.ui.test.hasContentDescription("形状")).performScrollTo().performClick()
        check("绘制形状", "绘制", "取消"); close("取消")
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("选择"))[0].performClick(); compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("选区操作")).performClick(); compose.waitForIdle()
        open("色域选择…"); check("色域选择", "选择", "取消"); close("取消")
    }

    @Test fun brushMoveAndBatchDialogsRemainReachableWithKeyboard() {
        val brush = app.inkloom.model.SystemBrushCatalog.brushes.first()
        audit("移动笔刷", "移动", "取消", focus = "分组") {
            BrushMoveToGroupDialog(brush, listOf("线稿"), {}, {})
        }
        audit("移动所选笔刷", "移动所选", "取消", focus = "目标分组") {
            BrushBatchGroupDialog(3, listOf("线稿"), BrushBatchGroupOperation.MOVE, {}, {})
        }
        audit("复制所选笔刷", "复制所选", "取消", focus = "目标分组") {
            BrushBatchGroupDialog(3, listOf("线稿"), BrushBatchGroupOperation.COPY, {}, {})
        }
    }

    @Test fun brushGroupManagerRemainsReachableWithKeyboard() {
        audit("管理分组", "重命名", "完成", focus = "重命名所选分组") {
            BrushGroupManagerDialog(listOf("线稿", "上色"), {}, { _, _ -> }, { _, _ -> }, {})
        }
    }

    @Test fun brushFailureAndHistoryListsKeepActionsReachable() {
        val brush = app.inkloom.model.SystemBrushCatalog.brushes.first()
        audit("笔刷导入问题", "完成", "全部清除") {
            BrushImportFailuresDialog(listOf(app.inkloom.importer.BrushImportFailure(
                "failure", "content://test/brush", "测试笔刷", "线稿", listOf("无法读取笔刷文件，请重新选择文件后重试。"),
                emptyList(), 0, 0, 1)), UiLanguage.SIMPLIFIED_CHINESE, {}, {}, {}, {})
        }
        audit("版本历史", "完成", "完成") {
            BrushVersionHistoryDialog(brush, listOf(app.inkloom.importer.BrushVersion("version", 0, brush)), {}, {}, {})
        }
    }

    @Test fun layerPanelDialogsRemainReachableAtLargeFont() {
        compose.onNode(androidx.compose.ui.test.hasText("新建笔记") or androidx.compose.ui.test.hasContentDescription("新建笔记")).performClick()
        open("创建")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("图层")).assertIsDisplayed().performClick()
        fun menu() {
            val nodes = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("图层操作"))
            if (nodes.fetchSemanticsNodes().isEmpty()) {
                InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /data/local/tmp/layer-audit.png").close()
                throw AssertionError(compose.onRoot(useUnmergedTree = true).printToString())
            }
            nodes[0].performClick()
        }
        menu(); open("重命名"); check("重命名图层", "保存", "取消", focus = "图层名称")
        open("取消")
        menu(); open("图层着色"); check("图层着色", "应用", "取消")
        open("取消")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("输入图层不透明度")).performClick()
        check("图层不透明度", "确定", "取消", focus = "不透明度（%）")
        open("取消")
        menu(); open("蒙版"); open("蒙版选区")
        compose.waitForIdle()
        menu(); open("蒙版"); open("蒙版渐变与阈值")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("显示蒙版渐变开关")).performClick()
        check("蒙版表达", "应用", "取消")
        open("取消")
    }

    @Test fun pagePanelDialogsRemainReachableAtLargeFont() {
        compose.onNode(androidx.compose.ui.test.hasText("新建笔记") or androidx.compose.ui.test.hasContentDescription("新建笔记")).performClick()
        open("创建")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("显示或隐藏页面栏")).assertIsDisplayed().performClick()
        fun menu() {
            try { compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("页面菜单")).fetchSemanticsNodes().isNotEmpty() } }
            catch (failure: Throwable) { throw AssertionError(compose.onRoot(useUnmergedTree = true).printToString(), failure) }
            compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("页面菜单"))[0].performScrollTo().assertIsDisplayed().performClick()
        }
        menu(); open("页码与标签"); check("页面信息", "保存", "取消", focus = "标签")
        open("取消")
        menu(); open("裁剪页面"); check("裁剪页面", "应用", "取消")
        open("取消")
        menu(); open("页面模板"); check(null, null, "取消")
        open("取消")
    }

    @Test fun pageNavigatorCounterAndPopupTitleDoNotClipAtLargeFont() {
        compose.onNode(androidx.compose.ui.test.hasText("新建笔记") or androidx.compose.ui.test.hasContentDescription("新建笔记")).performClick()
        open("创建")
        val counter = compose.onNode(androidx.compose.ui.test.hasContentDescription("长按跳转页面"))
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        counter.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("Page count fits its navigator", layouts.isNotEmpty() && !layouts.single().didOverflowHeight)
        counter.performClick()
        compose.onNodeWithText("跳转页面").assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("跳转到第 1")).assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("关闭页面跳转")).performClick()
    }

    /** The Studio palette filling a phone-wide window, as it does when it is the only panel there. */
    private fun showStudioPalette(canvasSize: BrushStudioSize? = null) {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        context.getSharedPreferences(app.inkloom.settings.BrushStudioPadStore.FILE, android.content.Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(app.inkloom.settings.BrushStudioCategoryStore.FILE, android.content.Context.MODE_PRIVATE).edit().clear().commit()
        val brush = app.inkloom.model.SystemBrushCatalog.brushes.first()
        compose.runOnUiThread { compose.activity.setContent { MaterialTheme {
            BrushStudioPanel(brush, app.inkloom.settings.AppSettings(language = UiLanguage.SIMPLIFIED_CHINESE), onEdit = {},
                actions = BrushStudioActions(onReset = {}, onDuplicate = {}, onSaveAsInitial = {}, onHistory = {}, onDelete = {}),
                modifier = androidx.compose.ui.Modifier.fillMaxSize(), canvasSize = canvasSize)
        } } }
        compose.waitForIdle()
    }

    @Test fun brushStudioHeaderAndActionsFitAtLargeFont() {
        showStudioPalette()
        val name = app.inkloom.model.SystemBrushCatalog.brushes.first().name
        compose.onNodeWithText("笔刷工作室").assertDoesNotExist()
        assertTrue("The Studio is a palette, not a dialog", compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty())
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText(name).assertIsDisplayed().performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(results) }
        assertTrue("The brush name keeps to one line: " + results.map { "${it.size} lines=${it.lineCount}" },
            results.isNotEmpty() && results.single().lineCount == 1)
        val screenWidth = compose.activity.resources.displayMetrics.widthPixels
        listOf("重置", "复制", "试笔板", "更多").forEach { action ->
            val bounds = compose.onNodeWithContentDescription(action).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
            assertTrue("$action fits the phone-width header: $bounds", bounds.right <= screenWidth + 1f)
        }
        // Edits save as they are made: no Cancel or Done.
        listOf("取消", "完成").forEach { compose.onNodeWithContentDescription(it).assertDoesNotExist() }
        compose.onNodeWithContentDescription("更多").performClick(); compose.waitForIdle()
        listOf("设为初始设置", "版本历史", "删除").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.onNodeWithText("另存为").assertDoesNotExist()
    }

    @Test fun brushStudioParametersRemainReachableInShortLandscape() {
        showStudioPalette(BrushStudioSize(12f, pixels = false) {})
        compose.onNode(androidx.compose.ui.test.hasContentDescription("笔刷参数"))
            .performScrollToNode(androidx.compose.ui.test.hasText("大小"))
        compose.onNodeWithText("大小").assertIsDisplayed()
        // A phone-sized screen starts with the pad shown under the rows; hiding it gives them the room.
        compose.onNodeWithContentDescription("试笔板设置").assertIsDisplayed()
        compose.onNodeWithContentDescription("试笔板").assertIsOn().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("试笔板设置").assertDoesNotExist()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("笔刷参数"))
            .performScrollToNode(androidx.compose.ui.test.hasText("大小"))
        compose.onNodeWithText("大小").assertIsDisplayed()
    }

    @Test fun brushPressurePresetsRemainReachableAtLargeFont() {
        showStudioPalette()
        // A phone-wide palette offers its categories as a menu, so the rows keep the width.
        compose.onNodeWithContentDescription("笔刷类别").assertDoesNotExist()
        compose.onNodeWithContentDescription("类别").assertIsDisplayed().performClick()
        compose.waitForIdle()
        open("压力")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("笔刷参数"))
            .performScrollToNode(androidx.compose.ui.test.hasContentDescription("硬朗"))
        listOf("线性", "柔和", "硬朗").forEach { shape ->
            compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(shape))[0].performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("自定义").assertDoesNotExist()
    }

    @Test fun transformNumericDialogsRemainReachableWithKeyboard() {
        compose.runOnUiThread { compose.activity.setContent { MaterialTheme {
            SelectionTransformToolbar(
                state = SelectionTransformUiState(app.inkloom.engine.v5.tools.SelectionTransformPose(100f, 100f, 80f, 80f),
                    app.inkloom.engine.v5.tools.SelectionTransformMode.SKEW),
                language = UiLanguage.SIMPLIFIED_CHINESE, onMode = {},
                interpolation = app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR, onInterpolation = {},
                onDimensions = { _, _, _, _, _ -> }, onResetPivot = {}, onPivotEditing = {}, onSkewBy = { _, _ -> },
                onMeshDensity = { _, _ -> }, onClearPuppetPins = {}, onReference = {}, onAlign = {},
                onDistribute = { _, _ -> }, onFlip = {}, onReset = {}, onSnapping = { _, _, _ -> }, onNudge = { _, _ -> }, onFinish = {})
        } } }
        open("数值歪斜")
        check("数值歪斜", "应用", "取消", focus = "垂直（像素）")
        open("取消")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("变换尺寸")).performScrollTo().performClick()
        check("变换尺寸", "更新尺寸", "取消", focus = "位置 X（像素）")
    }

    @Test fun settingsTabsAndShortcutSearchRemainReachableWithKeyboard() {
        compose.onNode(androidx.compose.ui.test.hasContentDescription("设置")).performClick()
        check("设置", "完成", "完成")
        for ((tab, last) in listOf("通用" to "重置工具栏位置", "手势" to "显示 V5 落笔诊断", "压感" to "重置压感设置", "备份" to "恢复资料库备份")) {
            compose.onNode(hasAnyAncestor(isDialog()) and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
                .performScrollToNode(androidx.compose.ui.test.hasText(tab))
            open(tab)
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Settings content"))
                .performScrollToNode(androidx.compose.ui.test.hasText(last))
            compose.onNodeWithText(last).assertIsDisplayed()
            compose.onNodeWithText("完成").assertIsDisplayed()
        }
        compose.onNode(hasAnyAncestor(isDialog()) and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performScrollToNode(androidx.compose.ui.test.hasText("快捷键"))
        open("快捷键")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Settings content"))
            .performScrollToNode(androidx.compose.ui.test.hasText("自定义快捷键"))
        open("自定义快捷键")
        check("Toolbox 快捷键", "完成", "完成", focus = "搜索操作或按键")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        val dialogId = compose.onAllNodes(isDialog()).fetchSemanticsNodes().last().id
        val list = compose.onNode(hasAnyAncestor(SemanticsMatcher("shortcut dialog") { it.id == dialogId }) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        list.performScrollToNode(androidx.compose.ui.test.hasText("配置 8 个快速槽"))
        open("配置 8 个快速槽")
        compose.onNode(hasAnyAncestor(isDialog()) and androidx.compose.ui.test.hasText("快速槽名称")).performScrollTo()
        check("Toolbox 快速槽", "完成", "完成", focus = "快速槽名称")
    }

    @Test fun libraryAndSelectionSecondaryDialogsRemainReachable() {
        compose.onNode(androidx.compose.ui.test.hasText("新建笔记") or androidx.compose.ui.test.hasContentDescription("新建笔记")).performClick()
        check("新建", "创建", "取消", focus = "标题")
        open("创建")
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("选择"))[0].performClick()
        // The selection settings dialog became the tool pop-up's More (8208fb0d): it must stay reachable here too.
        val railSelect = androidx.compose.ui.test.hasContentDescription("选择") and androidx.compose.ui.test.hasClickAction() and
            androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("tool-dock"))
        compose.onNode(railSelect).performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag(app.inkloom.ui.ToolPopupTag)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(androidx.compose.ui.test.hasContentDescription("更多工具设置")).performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNode(railSelect).performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag(app.inkloom.ui.ToolPopupTag)).fetchSemanticsNodes().isEmpty() }
        compose.onNode(androidx.compose.ui.test.hasContentDescription("退出选区工具")).performClick()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("图库")).performClick(); compose.waitForIdle()
        fun noteMenu() = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("笔记操作"))[0].performClick()
        noteMenu(); open("重命名")
        compose.onNode(hasAnyAncestor(isDialog()) and androidx.compose.ui.test.hasSetTextAction()).performClick()
        check("重命名笔记", "保存", "取消"); open("取消")
        noteMenu(); open("编辑标签")
        compose.onNode(hasAnyAncestor(isDialog()) and androidx.compose.ui.test.hasSetTextAction()).performClick()
        check("笔记标签", "保存", "取消"); open("取消")
        noteMenu(); open("更换封面"); check("更换封面", "应用", "取消")
    }

    @Test fun insertDialogsRemainReachableWithKeyboard() {
        compose.onNode(androidx.compose.ui.test.hasText("新建笔记") or androidx.compose.ui.test.hasContentDescription("新建笔记")).performClick()
        open("创建")
        fun tool(name: String) = compose.onNode(androidx.compose.ui.test.hasContentDescription(name)).performScrollTo().performClick()
        tool("文字"); check("插入文本", "插入", "取消", focus = "文本"); open("取消")
        tool("便笺"); check("新建便签", "插入", "取消", focus = "便签"); open("取消")
        tool("链接"); check("插入链接", "插入", "取消", focus = "网页、邮箱或电话号码"); open("取消")
        tool("图片"); check("添加页面图片", "扫描页面", "取消")
    }

    @Test fun objectPropertiesRemainReachableWithKeyboard() {
        val file = imageFixture()
        try {
            val elements = listOf(
                app.inkloom.document.PageElement.Text(x = .1f, y = .1f, text = "测试文字"),
                app.inkloom.document.PageElement.Sticky(x = .1f, y = .1f, text = "测试便签"),
                app.inkloom.document.PageElement.Link(x = .1f, y = .1f, title = "示例", url = "https://example.com"),
                app.inkloom.document.PageElement.Shape(x = .1f, y = .1f, width = 100f, height = 100f),
                app.inkloom.document.PageElement.Image(x = .1f, y = .1f, width = 100f, height = 100f, assetPath = file.path))
            for (element in elements) {
                val focus = when (element) {
                    is app.inkloom.document.PageElement.Text -> "文本"
                    is app.inkloom.document.PageElement.Sticky -> "便签"
                    is app.inkloom.document.PageElement.Link -> "标题"
                    else -> null
                }
                audit(null, "保存", "取消", focus) { ElementEditorDialog(element, {}, {}) }
                compose.onNode(androidx.compose.ui.test.hasContentDescription("Object properties content"))
                    .performScrollToNode(androidx.compose.ui.test.hasText("不透明度", substring = true))
                compose.onNodeWithText("保存").assertIsDisplayed()
            }
        } finally { file.delete() }
    }

    @Test fun importProgressAndRecoveryKeepLongDetailsAndActionsReachable() {
        audit("正在导入笔刷", "停止导入", "停止导入") {
            BrushFolderImportProgressDialog("正在读取：" + "漫画线稿与插画笔刷目录／".repeat(30), UiLanguage.SIMPLIFIED_CHINESE, {})
        }
        audit("备份已损坏", "救回完好内容", "取消") {
            DamagedBackupRecoveryDialog(List(4) { "文件 ${it + 1}：" + "无法读取备份中的素材项目。".repeat(10) },
                UiLanguage.SIMPLIFIED_CHINESE, {}, {})
        }
    }

    @Test fun filterPresetNameRemainsReachableWithKeyboard() {
        audit("图像滤镜", "应用", "取消", focus = "预设名称") {
            RasterFilterDialog(0xff000000.toInt(), emptyList(), {}, null, false, { _, _ -> }, { _, _ -> }, {})
        }
    }

    private fun imageFixture(): java.io.File {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File(context.cacheDir, "window-audit.png")
        val bitmap = android.graphics.Bitmap.createBitmap(128, 160, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        android.graphics.Canvas(bitmap).drawCircle(64f, 80f, 40f, android.graphics.Paint().apply { color = android.graphics.Color.BLACK })
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file
    }

    @Test fun brushSourceTipSequenceRemainsReachable() {
        val file = imageFixture()
        val preset = app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(app.inkloom.model.SystemBrushCatalog.brushes.first())
            .copy(tipTexture = app.inkloom.brushpresetv5.TipTextureSettings(assetPaths = List(12) { file.path }))
        val workspace = BrushSourceWorkspace(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            audit("形状", "应用", "取消") {
                BrushSourceEditor(preset, BrushSourceRole.SHAPE, workspace, UiLanguage.SIMPLIFIED_CHINESE, {}, {})
            }
            compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("形状 12").fetchSemanticsNodes().isNotEmpty() }
            val last = compose.onNodeWithContentDescription("形状 12")
            last.performScrollTo().assertIsDisplayed().performClick()
            compose.waitForIdle()
            last.assertIsSelected()
        } finally { workspace.close(); file.delete() }
    }

    @Test fun imagePaperControlsRemainReachableWithKeyboard() {
        val file = imageFixture()
        try {
            audit("图片纸张", "保存模板", "取消", focus = "模板名称") {
                ImagePaperPreviewDialog(PageTemplate(name = "测试图片", background = PageBackground.Image(file.path)), onDismiss = {}, onSave = {})
            }
        } finally { file.delete() }
    }

    @Test fun coverCropRemainsReachableInShortLandscape() {
        val file = imageFixture()
        try {
            compose.runOnUiThread { compose.activity.setContent { MaterialTheme {
                NotebookCoverCropDialog(android.net.Uri.fromFile(file), UiLanguage.SIMPLIFIED_CHINESE, {}, {})
            } } }
            compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("缩放")).fetchSemanticsNodes().isNotEmpty() }
            check("裁剪封面", "使用封面", "取消")
        } finally { file.delete() }
    }

    @Test fun colorSetSecondaryDialogsRemainReachableWithKeyboard() {
        compose.runOnUiThread { compose.activity.setContent { MaterialTheme {
            ColorSetPanel(0xff336699.toInt(), UiLanguage.SIMPLIFIED_CHINESE, androidx.compose.ui.unit.Dp(450f), {}, {})
        } } }
        fun menu() = compose.onNode(androidx.compose.ui.test.hasContentDescription("色板菜单")).performClick()
        menu(); open("添加基础色板")
        check("Inkloom 基础色板", null, "取消")
        open("取消")
        menu(); open("新建色板")
        check("名称", "保存", "取消", focus = "名称")
        open("取消")
        menu(); open("从文件导入色板")
        check("导入到色板", "追加颜色", "取消")
    }

    @Test fun coverCropControlsRemainReachableAtLargeFont() {
        val file = imageFixture()
        try {
            audit("裁剪封面", "使用封面", "取消") {
                NotebookCoverCropDialog(android.net.Uri.fromFile(file), UiLanguage.SIMPLIFIED_CHINESE, {}, {})
            }
        } finally { file.delete() }
    }

    @Test fun savedSelectionsKeepNamesActionsAndRenameReachable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val assets = app.inkloom.document.DocumentAssetService(context)
        val mask = app.inkloom.engine.v5.surface.MaskTileSurface(64, 64)
        val reference = assets.saveMaskTileSurface(mask.snapshot())
        val entry = app.inkloom.document.SavedSelection(name = "漫画人物与背景的复杂选区", surface = reference)
        audit("选区", "完成", "完成") {
            SavedSelectionsPanel(listOf(entry), assets, UiLanguage.SIMPLIFIED_CHINESE, true, {}, { _, _ -> }, { _, _ -> }, {}, {})
        }
        compose.onNode(androidx.compose.ui.test.hasContentDescription("选区操作 " + entry.name)).performClick()
        open("重命名")
        check("重命名选区", "保存", "取消", focus = "名称")
    }

    private fun open(text: String) {
        val node = compose.onNodeWithText(text)
        runCatching { node.performScrollTo() }
        node.assertIsDisplayed().performClick()
        compose.waitForIdle()
    }

    private var auditGeneration = 0

    private fun audit(title: String?, confirm: String?, dismiss: String, focus: String? = null, dialog: @Composable () -> Unit) {
        val generation = ++auditGeneration
        compose.runOnUiThread {
            compose.activity.setContent { MaterialTheme {
                CompositionLocalProvider(LocalUiLanguage provides UiLanguage.SIMPLIFIED_CHINESE) { androidx.compose.runtime.key(generation) { dialog() } }
            } }
        }
        compose.waitForIdle()
        check(title, confirm, dismiss, focus)
    }

    private fun check(title: String?, confirm: String?, dismiss: String, focus: String? = null) {
        compose.waitForIdle()
        val dialogId = compose.onAllNodes(isDialog()).fetchSemanticsNodes().last().id
        val inDialog = hasAnyAncestor(SemanticsMatcher("front dialog") { it.id == dialogId })
        title?.let {
            try { compose.onNode(inDialog and androidx.compose.ui.test.hasText(it)).assertIsDisplayed() } catch (failure: AssertionError) {
                InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /data/local/tmp/dialog-audit.png").close()
                SystemClock.sleep(500); throw failure
            }
        }
        focus?.let { label ->
            val field = compose.onAllNodes(inDialog and androidx.compose.ui.test.hasSetTextAction() and (androidx.compose.ui.test.hasText(label, substring = true) or androidx.compose.ui.test.hasContentDescription(label)))[0]
            runCatching { field.performScrollTo() }
            field.assertIsDisplayed().performClick()
            SystemClock.sleep(800); compose.waitForIdle()
        }
        val texts = compose.onAllNodes(inDialog and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
        val initialTexts = texts.fetchSemanticsNodes()
        val lazyParents = initialTexts.flatMap { textNode ->
            val parent = generateSequence(textNode.parent) { it.parent }.firstOrNull {
                it.config.contains(SemanticsProperties.VerticalScrollAxisRange) &&
                    it.config.contains(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex)
            }
            textNode.config[SemanticsProperties.Text].map { it.text to parent?.id }
        }.toMap()
        val labels = initialTexts.flatMap { it.config[SemanticsProperties.Text].map { text -> text.text } }.distinct()
        assertTrue("$title has content", labels.isNotEmpty())
        for (label in labels) {
            lazyParents[label]?.let { id ->
                compose.onNode(SemanticsMatcher("lazy column $id") { it.id == id }, useUnmergedTree = true)
                    .performScrollToNode(androidx.compose.ui.test.hasText(label))
            }
            fun node() = compose.onAllNodes(inDialog and androidx.compose.ui.test.hasText(label))[0]
            // A chip in a horizontally scrolling row first needs its row revealed in the
            // outer vertical scroll area; scrolling only the chip cannot move that parent.
            generateSequence(node().fetchSemanticsNode().parent) { it.parent }
                .filter { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }
                .toList().asReversed().forEach { row ->
                    runCatching { compose.onNode(SemanticsMatcher("scroll row ${row.id}") { it.id == row.id },
                        useUnmergedTree = true).performScrollTo() }
                }
            generateSequence(node().fetchSemanticsNode().parent) { it.parent }
                .filter { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) &&
                    it.config.contains(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex) }
                .forEach { row ->
                    compose.onNode(SemanticsMatcher("lazy row ${row.id}") { it.id == row.id }, useUnmergedTree = true)
                        .performScrollToNode(androidx.compose.ui.test.hasText(label))
                }
            runCatching { node().performScrollTo() }
            // Nested horizontal lists may be taller than the vertical viewport (for example
            // cover cards above an IME). Reveal the target itself, not just the row's top edge.
            generateSequence(node().fetchSemanticsNode().parent) { it.parent }
                .filter { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                .forEach { parent ->
                    val scroll = compose.onNode(SemanticsMatcher("vertical container ${parent.id}") { it.id == parent.id }, useUnmergedTree = true)
                    val viewport = scroll.getUnclippedBoundsInRoot()
                    val target = node().getUnclippedBoundsInRoot()
                    val dy = when {
                        target.top < viewport.top -> target.top - viewport.top
                        target.bottom > viewport.bottom -> target.bottom - viewport.bottom
                        else -> androidx.compose.ui.unit.Dp(0f)
                    }
                    if (dy.value != 0f) scroll.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) {
                        it(0f, dy.value * compose.density.density)
                    }
                }
            try { node().assertIsDisplayed() } catch (failure: AssertionError) {
                InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /data/local/tmp/dialog-audit.png").close()
                SystemClock.sleep(500)
                throw AssertionError("[$title] '$label' is clipped or unreachable", failure)
            }
        }
        listOfNotNull(confirm, dismiss).forEach { button ->
            compose.onAllNodes(inDialog and androidx.compose.ui.test.hasText(button))
                .fetchSemanticsNodes().let { assertTrue("[$title] button $button exists", it.isNotEmpty()) }
            compose.onAllNodes(inDialog and androidx.compose.ui.test.hasText(button)).let { buttons ->
                buttons[buttons.fetchSemanticsNodes().size - 1].assertIsDisplayed()
            }
        }
    }
}
