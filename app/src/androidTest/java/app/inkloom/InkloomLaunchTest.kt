package app.inkloom

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.assertCountEquals
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import app.inkloom.importer.BrushGroupStore
import app.inkloom.document.PageTemplateStore
import app.inkloom.document.PageBackground
import app.inkloom.document.PaperColorCatalog
import app.inkloom.document.PaperPattern
import app.inkloom.document.PageElement
import app.inkloom.document.FileDocumentStore
import app.inkloom.document.SpecialRulerMode
import app.inkloom.engine.v5.diagnostics.ColorPickerInteractionTrace
import app.inkloom.settings.AppSettingsStore
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.ShortcutCategory
import app.inkloom.settings.ToolboxAxis
import app.inkloom.settings.ToolboxAxisMode
import app.inkloom.settings.ToolboxQuickSlotKind
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InkloomLaunchTest {
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val forceEnglishRule = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val context = ApplicationProvider.getApplicationContext<android.content.Context>()
                // Live masters now survive editor sessions; this fixture requires default brushes.
                context.getSharedPreferences("inkloom_color_palette", android.content.Context.MODE_PRIVATE).edit().remove("studioTab").putBoolean("wheelHlsTriangle", true).putBoolean("wheelRgbValues", false).commit()
                context.getSharedPreferences("brush_preset_sizes", android.content.Context.MODE_PRIVATE).edit().clear().commit()
                context.getSharedPreferences("inkloom_editor_panels", android.content.Context.MODE_PRIVATE).edit().clear().commit()
                java.io.File(context.filesDir, "page-templates.json").delete()
                java.io.File(context.filesDir, "library.json").delete()
                context
                    .getSharedPreferences("inkloom_settings", android.content.Context.MODE_PRIVATE)
                    .edit()
                    .putString("language", "ENGLISH")
                    .putInt("studioWorkspaceVersion", 2)
                    .putBoolean("showLayerPanel", false)
                    .putBoolean("showBrushPanel", false)
                    .putBoolean("showPageRail", true)
                    .putBoolean("showToolbar", true)
                    .putBoolean("verticalToolbar", true)
                    .putBoolean("rulerEnabled", false)
                    .putBoolean("gridSnapEnabled", false)
                    .putBoolean("alignmentGuidesEnabled", false)
                    .putString("persistentDrawingTool", "PEN")
                    .putString("persistentBrushPresetId", "system-g-pen")
                    .putString("pagePanelDock", "LEFT")
                    .putString("brushPanelDock", "FREE")
                    .putString("layerPanelDock", "RIGHT")
                    .putString("toolbarDock", "LEFT")
                    .putFloat("toolbarOffsetXDp", 16f)
                    .putFloat("toolbarOffsetYDp", 16f)
                    .putFloat("pagePanelXDp", 88f)
                    .putFloat("pagePanelYDp", 16f)
                    .putFloat("pagePanelWidthDp", 160f)
                    .putFloat("pagePanelHeightDp", 640f)
                    .putFloat("brushPanelXDp", 720f)
                    .putFloat("brushPanelYDp", 16f)
                    .putFloat("brushPanelWidthDp", 330f)
                    .putFloat("brushPanelHeightDp", 680f)
                    .putFloat("layerPanelXDp", 720f)
                    .putFloat("layerPanelYDp", 16f)
                    .putFloat("layerPanelWidthDp", 300f)
                    .putFloat("layerPanelHeightDp", 620f)
                    .remove("shortcutPenGroup")
                    .remove("shortcutPencilGroup")
                    .remove("shortcutBrushGroup")
                    .remove("toolboxQuickSlots")
                    .remove("workspaceLayouts")
                    .remove("pagePanelMode")
                    .remove("brushPanelMode")
                    .remove("layerPanelMode")
                    .remove("pagePanelLocked")
                    .remove("brushPanelLocked")
                    .remove("layerPanelLocked")
                    .remove("leftDockStacked")
                    .remove("rightDockStacked")
                    .remove("bottomDockStacked")
                    .remove("freeDockStacked")
                    .remove("leftDockActivePanel")
                    .remove("rightDockActivePanel")
                    .remove("bottomDockActivePanel")
                    .remove("freeDockActivePanel")
                    .remove("panelTabOrder")
                    .remove("gradientKind")
                    .remove("gradientEdgeMode")
                    .remove("gradientReverse")
                    .remove("gradientDither")
                    .remove("gradientEllipseRatio")
                    .remove("gradientAngleSnapEnabled")
                    .remove("gradientAngleSnapDegrees")
                    .remove("gradientStops")
                    .remove("libraryLayout")
                    .commit()
                BrushGroupStore(ApplicationProvider.getApplicationContext()).save(
                    listOf("Toolbox/Pens", "Toolbox/Pencils", "Toolbox/Brushes"),
                )
                try { base.evaluate() }
                finally { context.getSharedPreferences("brush_preset_sizes", android.content.Context.MODE_PRIVATE).edit().clear().commit() }
            }
        }
    }

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(forceEnglishRule).around(composeRule)

    private fun createNotebookAndOpenEditor() {
        composeRule.onNodeWithText("New Note").performClick()
        composeRule.onNodeWithText("Notebook").assertIsDisplayed()
        composeRule.onNodeWithText("Create").performClick()
    }

    private fun clickTemplateAction(description: String) {
        composeRule.onAllNodes(hasScrollAction() and hasAnyAncestor(isDialog())).onLast()
            .performScrollToNode(hasContentDescription(description))
        composeRule.onNodeWithContentDescription(description).performClick()
    }

    @Test fun quickZoomShowsPixelPercentAndFitsPage() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Quick zoom").performClick()
        composeRule.onNodeWithText("125%").performClick()
        composeRule.onNodeWithText("125%").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Quick zoom").performClick()
        composeRule.onNodeWithText("75%").performClick()
        composeRule.onNodeWithText("75%").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Quick zoom").performClick()
        composeRule.onNodeWithText("Fit page").performClick()
        composeRule.onNodeWithContentDescription("Quick zoom").assertIsDisplayed()
    }

    @Test fun libraryScreenLaunches() {
        composeRule.onNodeWithText("Inkloom").assertIsDisplayed()
    }

    @Test fun recentsIsAnIndependentLibraryFilterInsteadOfADuplicateShelf() {
        assertEquals(1, composeRule.onAllNodesWithText("Recents").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Recents").performClick()
        composeRule.onNodeWithText("All Notes").assertDoesNotExist()
        assertEquals(2, composeRule.onAllNodesWithText("Recents").fetchSemanticsNodes().size)
    }

    @Test fun libraryLayoutChoicePersistsLocally() {
        composeRule.onNodeWithContentDescription("List layout").performClick()
        assertEquals("LIST", AppSettingsStore(composeRule.activity).load().libraryLayout.name)
        composeRule.onNodeWithContentDescription("Compact grid").performClick()
        assertEquals("COMPACT_GRID", AppSettingsStore(composeRule.activity).load().libraryLayout.name)
    }

    @Test fun libraryFolderCanBeCreatedAndRenamedFromItsActionMenu() {
        composeRule.onNodeWithContentDescription("New folder").performClick()
        composeRule.onAllNodes(hasSetTextAction()).onLast().performTextInput("Reference")
        composeRule.onNodeWithText("Create").performClick()
        composeRule.onNodeWithText("Reference").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Folder actions").performClick()
        composeRule.onNodeWithText("Rename").performClick()
        composeRule.onAllNodes(hasSetTextAction()).onLast().performTextClearance()
        composeRule.onAllNodes(hasSetTextAction()).onLast().performTextInput("Studies")
        composeRule.onNodeWithText("Save").performClick()

        composeRule.onNodeWithText("Studies").assertIsDisplayed()
        composeRule.onNodeWithText("Reference").assertDoesNotExist()
    }

    @Test fun longPressDragMovesNotebookIntoFolderAtomically() {
        val title = "Dragged notebook"
        composeRule.onNodeWithText("New Note").performClick()
        composeRule.onAllNodes(hasSetTextAction()).onLast().performTextClearance()
        composeRule.onAllNodes(hasSetTextAction()).onLast().performTextInput(title)
        composeRule.onNodeWithText("Create").performClick()
        composeRule.onNodeWithContentDescription("Gallery").performClick()

        composeRule.onNodeWithContentDescription("New folder").performClick()
        composeRule.onAllNodes(hasSetTextAction()).onLast().performTextInput("Dragged target")
        composeRule.onNodeWithText("Create").performClick()

        val source = composeRule.onNodeWithContentDescription("Notebook $title. Long press to move.")
        val sourceBounds = source.fetchSemanticsNode().boundsInRoot
        val targetBounds = composeRule.onNodeWithContentDescription("Folder Dragged target. Drop notebook here.").fetchSemanticsNode().boundsInRoot
        source.performTouchInput {
            down(center)
            advanceEventTime(700)
            moveBy(targetBounds.center - sourceBounds.center, 300)
            up()
        }

        composeRule.waitUntil(5_000) {
            FileDocumentStore(composeRule.activity.filesDir).list().firstOrNull { it.title == title }?.folderId != null
        }
        val moved = FileDocumentStore(composeRule.activity.filesDir).list().first { it.title == title }
        assertTrue("Drop must update the existing notebook rather than duplicate it", moved.folderId != null)
        assertEquals(1, FileDocumentStore(composeRule.activity.filesDir).list().count { it.id == moved.id })
    }

    @Test fun creatingNotebookAppliesChosenPaperTemplateAndComfortColor() {
        val title = "Warm grid creation test"
        composeRule.onNodeWithText("New Note").performClick()
        composeRule.onAllNodes(hasSetTextAction()).onLast().performTextClearance()
        composeRule.onAllNodes(hasSetTextAction()).onLast().performTextInput(title)
        composeRule.onAllNodes(hasSetTextAction()).onLast().performImeAction()
        composeRule.onNodeWithText("Paper color").performScrollTo()
        composeRule.onNodeWithContentDescription("New note template Grid · Dense").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("New note paper color Warm ivory").performScrollTo().performClick()
        composeRule.onNodeWithText("Create").performClick()
        composeRule.waitForIdle()

        val created = FileDocumentStore(composeRule.activity.filesDir).list().first { it.title == title }
        assertEquals(
            PageBackground.Paper(PaperColorCatalog.WARM_IVORY, PaperPattern.GRID),
            created.pages.single().background,
        )
        assertEquals("builtin-grid", PageTemplateStore(composeRule.activity.filesDir).load().notebookDefaults[created.id])
        assertEquals(PaperColorCatalog.WARM_IVORY, PageTemplateStore(composeRule.activity.filesDir).load().notebookPaperColors[created.id])
    }

    @Test fun notebookCreationOffersPersonalCoverFamilies() {
        composeRule.onNodeWithText("New Note").performClick()
        listOf("Minimal", "Dark", "Paper", "Grid", "Solid").forEach { label ->
            composeRule.onAllNodesWithText(label).onFirst().assertIsDisplayed()
        }
        composeRule.onNodeWithText("Dark").performClick()
        composeRule.onNodeWithText("Create").performClick()
        composeRule.onNodeWithContentDescription("Gallery").performClick()
        composeRule.onAllNodesWithContentDescription("Document actions").onFirst().assertIsDisplayed()
    }

    @Test fun rulerIsReachableFromCompactToolbarAndPersists() {
        createNotebookAndOpenEditor()

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Guides").performClick()
        composeRule.onNodeWithText("Show ruler").assertIsDisplayed().performClick()
        composeRule.waitUntil(5_000) {
            AppSettingsStore(composeRule.activity).load().rulerEnabled
        }

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Guides").performClick()
        composeRule.onNodeWithText("Hide ruler").assertIsDisplayed()

        assertTrue(AppSettingsStore(composeRule.activity).load().rulerEnabled)
    }

    @Test fun snapGridAndAlignmentGuidesAreReachableFromCompactToolbar() {
        createNotebookAndOpenEditor()

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Guides").performClick()
        composeRule.onNodeWithText("Show snap grid").performClick()
        composeRule.waitUntil(5_000) { AppSettingsStore(composeRule.activity).load().gridSnapEnabled }

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Guides").performClick()
        composeRule.onNodeWithText("Show alignment guides").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { AppSettingsStore(composeRule.activity).load().alignmentGuidesEnabled }

        assertTrue(AppSettingsStore(composeRule.activity).load().gridSnapEnabled)
        assertTrue(AppSettingsStore(composeRule.activity).load().alignmentGuidesEnabled)
    }

    @Test fun specialRulersAreReachableAndPersistFromTheCanvasMenu() {
        createNotebookAndOpenEditor()

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Guides").performClick()
        composeRule.onNodeWithText("Isometric guide").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { AppSettingsStore(composeRule.activity).load().specialRulerMode == SpecialRulerMode.ISOMETRIC }

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Guides").performClick()
        composeRule.onNodeWithText("Drawing Assist").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Edit ruler").performScrollTo().assertIsDisplayed()

        val settings = AppSettingsStore(composeRule.activity).load()
        assertEquals(SpecialRulerMode.ISOMETRIC, settings.specialRulerMode)
        assertEquals(app.inkloom.document.PerspectiveGuideMode.NONE, settings.perspectiveGuideMode)
    }

    @Test fun rotationKeepsEditorAndRestoresOrientationSpecificWorkspace() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Toggle pages").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodes(hasContentDescription("Add page")).fetchSemanticsNodes().isEmpty())

        try {
            composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            composeRule.waitUntil(10_000) {
                composeRule.activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            }
            composeRule.waitUntil(10_000) { composeRule.onAllNodesWithContentDescription("Actions").fetchSemanticsNodes().any { it.boundsInRoot.width > 0f } }
            composeRule.onNodeWithContentDescription("Actions").assertIsDisplayed()
            assertEquals(false, (app.inkloom.settings.EditorPanel.PAGES in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))

            composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            composeRule.waitUntil(10_000) {
                composeRule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            composeRule.waitUntil(10_000) { composeRule.onAllNodesWithContentDescription("Actions").fetchSemanticsNodes().any { it.boundsInRoot.width > 0f } }
            composeRule.onNodeWithContentDescription("Actions").assertIsDisplayed()
            assertEquals(false, (app.inkloom.settings.EditorPanel.PAGES in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        } finally {
            composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }

    @Test fun pagesLayersAndBrushesCanRemainOpenTogether() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Layers").performClick()
        composeRule.onNodeWithContentDescription("Brushes").performClick()
        composeRule.onNodeWithContentDescription("Close pages panel").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Close layers panel").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Close brushes panel").assertIsDisplayed()
    }

    @Test fun otherAppLayoutsOpenTheirPanels() {
        createNotebookAndOpenEditor()
        val expected = mapOf(
            "SAI layout" to setOf(app.inkloom.settings.EditorPanel.NAVIGATOR, app.inkloom.settings.EditorPanel.LAYERS,
                app.inkloom.settings.EditorPanel.WHEEL, app.inkloom.settings.EditorPanel.BRUSHES, app.inkloom.settings.EditorPanel.PROPERTIES),
            "Photoshop layout" to setOf(app.inkloom.settings.EditorPanel.WHEEL, app.inkloom.settings.EditorPanel.PROPERTIES,
                app.inkloom.settings.EditorPanel.LAYERS),
            "Procreate layout" to emptySet(),
        )
        expected.forEach { (label, open) ->
            composeRule.onNodeWithContentDescription("Actions").performClick()
            composeRule.onNodeWithContentDescription("Actions Views").performClick()
            composeRule.onNodeWithText(label).performScrollTo().performClick()
            composeRule.waitForIdle()
            assertEquals(label, open, app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open)
            android.os.SystemClock.sleep(1500); composeRule.waitForIdle()
            val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.takeScreenshot()?.let { shot ->
                val name = label.substringBefore(' ').lowercase()
                val output = requireNotNull(composeRule.activity.getExternalFilesDir(null)).resolve("layout-$name.png")
                output.outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
                    "cp ${output.absolutePath} /data/local/tmp/inkloom-layout-$name.png")).use { it.readBytes() }
            }
        }
    }

    @Test fun drawingWorkspaceKeepsNotebookToolsAsPopovers() {
        createNotebookAndOpenEditor()

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Views").performClick()
        composeRule.onNodeWithText("Rails layout").performClick()
        var restored = AppSettingsStore(composeRule.activity).load()
        assertEquals(false, (app.inkloom.settings.EditorPanel.PAGES in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        assertEquals(false, (app.inkloom.settings.EditorPanel.BRUSHES in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        assertEquals(false, (app.inkloom.settings.EditorPanel.LAYERS in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        composeRule.onNodeWithContentDescription("Brushes").performClick()
        composeRule.onNodeWithContentDescription("Close brushes panel").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Layers").performClick()
        composeRule.onAllNodesWithText("Layers").onLast().assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Views").performClick()
        composeRule.onNodeWithText("Reading workspace").performClick()
        restored = AppSettingsStore(composeRule.activity).load()
        assertEquals(true, (app.inkloom.settings.EditorPanel.PAGES in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        assertEquals(false, (app.inkloom.settings.EditorPanel.BRUSHES in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        assertEquals(false, (app.inkloom.settings.EditorPanel.LAYERS in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        assertEquals(false, restored.showToolbar)

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Views").performClick()
        composeRule.onNodeWithText("Minimal workspace").assertDoesNotExist()
        composeRule.onNodeWithText("Rails layout").performClick()
        restored = AppSettingsStore(composeRule.activity).load()
        assertEquals(false, (app.inkloom.settings.EditorPanel.PAGES in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        assertEquals(false, (app.inkloom.settings.EditorPanel.BRUSHES in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        assertEquals(false, (app.inkloom.settings.EditorPanel.LAYERS in app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.open))
        assertEquals(true, restored.showToolbar)

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Views").performClick()
        assertEquals(0, composeRule.onAllNodesWithText("Save current workspace…").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Manage custom workspaces…").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Import workspace…").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Reset current workspace").fetchSemanticsNodes().size)
    }

    @Test fun workspacePanelsOnlyCloseOrOpenWithoutCompactModes() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Close pages panel").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Collapse panel").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Change pages panel docking").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Close pages panel").performClick()
        composeRule.onNodeWithContentDescription("Close pages panel").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Toggle pages").performClick()
        composeRule.onNodeWithContentDescription("Close pages panel").assertIsDisplayed()
    }

    @Test fun settingsExposeInputAndToolControls() {
        composeRule.onNode(hasText("Settings") and hasClickAction()).performClick()
        composeRule.onNodeWithText("Gestures").performClick()
        composeRule.onNodeWithText("Draw with finger").assertIsDisplayed()
        composeRule.onNodeWithText("Single-finger double tap to undo").assertIsDisplayed()
    }

    @Test fun settingsExposeConflictSafeFullLibraryBackup() {
        composeRule.onNode(hasText("Settings") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Backup").performClick()
        composeRule.onNodeWithText("Export full library backup").assertIsDisplayed()
        composeRule.onNodeWithText("Restore library backup").performScrollTo().assertIsDisplayed()
    }

    @Test fun shortcutEditorExposesPortableToolboxProfiles() {
        composeRule.onNode(hasText("Settings") and hasClickAction()).performClick()
        composeRule.onNodeWithText("Shortcuts").performClick()
        composeRule.onNodeWithText("Customize shortcuts").performClick()
        composeRule.onNodeWithText("Search actions or keys").assertIsDisplayed()
        composeRule.onNodeWithText("Brush groups").assertIsDisplayed()

        composeRule.onNodeWithText("Import profile").assertIsDisplayed()
        composeRule.onNodeWithText("Export profile").assertIsDisplayed()
    }

    @Test fun shortcutEditorMapsCspRolesToRealBrushGroups() {
        composeRule.onNode(hasText("Settings") and hasClickAction()).performClick()
        composeRule.onNodeWithText("Shortcuts").performClick()
        composeRule.onNodeWithText("Customize shortcuts").performClick()
        composeRule.onNode(hasScrollAction() and hasAnyDescendant(hasSetTextAction())).performScrollToIndex(13)
        composeRule.onNodeWithText("BRUSH GROUP TARGETS").assertIsDisplayed()
        composeRule.onAllNodesWithText("Automatic")[0].performClick()
        composeRule.onNodeWithText("Toolbox/Pens").performClick()

        assertEquals("Toolbox/Pens", AppSettingsStore(composeRule.activity).load().shortcutBrushGroupTargets.pen)
    }

    @Test fun shortcutEditorConfiguresAnArbitraryGroupQuickSlot() {
        composeRule.onNode(hasText("Settings") and hasClickAction()).performClick()
        composeRule.onNodeWithText("Shortcuts").performClick()
        composeRule.onNodeWithText("Customize shortcuts").performClick()
        composeRule.onNode(hasScrollAction() and hasAnyDescendant(hasSetTextAction())).performScrollToIndex(13)
        composeRule.onNodeWithText("Configure 8 quick slots").performClick()

        composeRule.onNodeWithText("Toolbox quick slots").assertIsDisplayed()
        composeRule.onNodeWithText("Group").performClick()
        composeRule.onNodeWithContentDescription("Brush group quick slot value").performClick()
        composeRule.onNodeWithText("Toolbox/Pens").performClick()

        val slot = AppSettingsStore(composeRule.activity).load().toolboxQuickSlots.first()
        assertEquals(ToolboxQuickSlotKind.BRUSH_GROUP, slot.kind)
        assertEquals("Toolbox/Pens", slot.groupPath)
    }

    @Test fun shortcutEditorConfiguresRotaryBrushSizeControl() {
        composeRule.onNode(hasText("Settings") and hasClickAction()).performClick()
        composeRule.onNodeWithText("Shortcuts").performClick()
        composeRule.onNodeWithText("Customize shortcuts").performClick()
        composeRule.onNode(hasScrollAction() and hasAnyDescendant(hasSetTextAction())).performScrollToIndex(4)
        composeRule.onNodeWithContentDescription("Rotary / touch ring quick slot value").performClick()
        composeRule.onNodeWithText("Brush size").performClick()

        val binding = AppSettingsStore(composeRule.activity).load().shortcutAxisBindings.single { it.axis == ToolboxAxis.ROTARY }
        assertEquals(ToolboxAxisMode.BRUSH_SIZE, binding.mode)
    }

    @Test fun stickyNoteDoubleTapOpensTheUnifiedObjectEditor() {
        val noteText = "Sticky canvas test"
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Tools").performClick()
        composeRule.onNodeWithText("Note").performClick()
        composeRule.onNodeWithText("New sticky note").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextInput(noteText)
        composeRule.onNodeWithText("Insert").performClick()

        composeRule.onNodeWithText(noteText).performTouchInput { doubleClick() }

        composeRule.onNodeWithText("Object properties").assertIsDisplayed()
        composeRule.onAllNodesWithText(noteText).onLast().assertIsDisplayed()
    }

    @Test fun editorExposesUnifiedPageAndPdfSearch() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Notebook").performClick()
        composeRule.onNodeWithText("Search this notebook").performClick()

        composeRule.onNode(androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).assertIsDisplayed()
        composeRule.onNodeWithText("Recognize ink").assertDoesNotExist()
        composeRule.onNodeWithText("OCR current page").assertIsDisplayed()
        composeRule.onNodeWithText("Index the whole notebook").assertIsDisplayed()
    }

    @Test fun readingActionsExposeAppendSearchAndPageBookmarks() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Notebook").performClick()
        composeRule.onNodeWithText("Add PDF or image pages").assertIsDisplayed()
        composeRule.onNodeWithText("Search this notebook").assertIsDisplayed()
        composeRule.onNodeWithText("Bookmark this page").performClick()

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Notebook").performClick()
        composeRule.onNodeWithText("Bookmarks").performClick()
        composeRule.onNodeWithContentDescription("Remove bookmark").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("No bookmarked pages yet.").assertIsDisplayed()
    }

    @Test fun editorCreatesAnInternalNotebookPageLink() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Tools").performClick()
        composeRule.onNodeWithText("Link").performClick()
        composeRule.onNodeWithText("Notebook page").assertIsDisplayed()
        composeRule.onNodeWithText("Notebook page").performClick()

        composeRule.onNodeWithText("Notebook").assertIsDisplayed()
        composeRule.onNodeWithText("Insert").performClick()
        composeRule.onNodeWithText("Insert link").assertDoesNotExist()
    }

    @Test fun pageOutlineExposesEditingActions() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Notebook").performClick()
        composeRule.onNodeWithText("Page outline").performClick()
        composeRule.onNodeWithContentDescription("Edit outline item").performClick()

        composeRule.onNodeWithText("Rename").assertIsDisplayed()
        composeRule.onNodeWithText("Move down").assertIsDisplayed()
        composeRule.onNodeWithText("Demote level").assertIsDisplayed()
    }

    @Test fun customPageSizeCreatesPersistentNotebookAndInheritedPage() {
        composeRule.onNodeWithText("New Note").performClick()
        composeRule.onNodeWithText("Custom paper").performClick()
        composeRule.onNodeWithText("Template name").performTextInput("Landscape test")
        composeRule.onNodeWithText("Width (px)").performTextClearance()
        composeRule.onNodeWithText("Width (px)").performTextInput("6400")
        composeRule.onNodeWithText("Height (px)").performTextClearance()
        composeRule.onNodeWithText("Height (px)").performTextInput("1600")
        composeRule.onNodeWithContentDescription("Swap width and height").performClick()
        composeRule.onNodeWithContentDescription("Swap width and height").performClick()
        composeRule.onNodeWithText("Save template").performClick()
        composeRule.onNodeWithText("Create").performClick()
        composeRule.onNodeWithContentDescription("Add page using current template").performClick()
        composeRule.waitForIdle()
        val document = FileDocumentStore(composeRule.activity.filesDir).list().maxBy { it.createdAt }
        assertEquals(2, document.pages.size)
        document.pages.forEach { assertEquals(6400f, it.width); assertEquals(1600f, it.height) }
        val canvas = requireNotNull(findInkCanvasView())
        assertEquals("Wide custom page keeps its aspect ratio", 4f, canvas.width.toFloat() / canvas.height, .02f)
        val library = PageTemplateStore(composeRule.activity.filesDir).load()
        assertEquals(6400f, library.defaultFor(document.id).width)
    }

    @Test fun newPageChooserSupportsFavoritesAndNotebookDefaults() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Add page").performClick()

        composeRule.onNodeWithText("From template…").performClick()

        composeRule.onNodeWithText("Choose template for new page").assertIsDisplayed()
        composeRule.onNodeWithText("Import image/PDF").assertIsDisplayed()
        clickTemplateAction("Favorite Grid · Dense template")
        clickTemplateAction("Set Grid · Dense as notebook default")

        val library = PageTemplateStore(composeRule.activity.filesDir).load()
        assertTrue("builtin-grid" in library.favoriteIds)
        assertTrue(library.notebookDefaults.values.any { it == "builtin-grid" })

        clickTemplateAction("Use Grid · Dense template")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasContentDescription("Open layers for this page")).fetchSemanticsNodes().size == 2
        }
        composeRule.onNodeWithText("2/2").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Previous page").performClick()
        composeRule.onNodeWithText("1/2").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Next page").performClick()
        composeRule.onNodeWithText("2/2").assertIsDisplayed()
    }

    @Test fun addPageButtonRemainsVisibleAfterScrollingPages() {
        createNotebookAndOpenEditor()
        repeat(8) {
            composeRule.onNodeWithContentDescription("Add page using current template").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithContentDescription("Page list").performScrollToIndex(7)
        composeRule.onNodeWithContentDescription("Add page").assertIsDisplayed().performClick()

        composeRule.onNodeWithText("From template…").performClick()
        composeRule.onNodeWithText("Choose template for new page").assertIsDisplayed()
    }

    @Test fun pagesPanelReopensAtCurrentPageAndInsertsOnEitherSide() {
        createNotebookAndOpenEditor()
        repeat(7) {
            composeRule.onNodeWithContentDescription("Add page using current template").performClick()
            composeRule.waitForIdle()
        }
        val store = FileDocumentStore(composeRule.activity.filesDir)
        val original = store.list().maxBy { it.createdAt }
        val currentId = original.pages.last().id
        composeRule.onNodeWithContentDescription("Page list").performScrollToIndex(0)
        composeRule.onNodeWithContentDescription("Toggle pages").performClick()
        composeRule.onNodeWithContentDescription("Toggle pages").performClick()

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription("Page 8. Long press to manage.")
                .fetchSemanticsNodes().any { it.boundsInRoot.height > 0f }
        }
        composeRule.onNodeWithContentDescription("Page 8. Long press to manage.")
            .assertIsDisplayed().assertIsSelected()

        composeRule.onNodeWithContentDescription("Add page").performClick()
        composeRule.onNodeWithText("Insert page before current").performClick()
        composeRule.waitForIdle()
        val withBefore = store.get(original.id)!!
        assertEquals(9, withBefore.pages.size)
        assertEquals(currentId, withBefore.pages[8].id)
        val insertedBeforeId = withBefore.pages[7].id
        assertTrue(insertedBeforeId != currentId)
        assertEquals(original.pages.last().width, withBefore.pages[7].width)

        composeRule.onNodeWithContentDescription("Add page").performClick()
        composeRule.onNodeWithText("Insert page after current").performClick()
        composeRule.waitForIdle()
        val withAfter = store.get(original.id)!!
        assertEquals(10, withAfter.pages.size)
        assertEquals(insertedBeforeId, withAfter.pages[7].id)
        assertEquals(currentId, withAfter.pages[9].id)
        assertTrue(withAfter.pages[8].id !in original.pages.map { it.id })
    }

    @Test fun longPressPagesEntersMultiSelectManagement() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Add page").performClick()

        composeRule.onNodeWithText("From template…").performClick()
        clickTemplateAction("Use Grid · Dense template")
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasContentDescription("Open layers for this page")).fetchSemanticsNodes().size == 2 }

        composeRule.onNodeWithContentDescription("Page 1. Long press to manage.").performTouchInput {
            longClick()
        }
        assertEquals(1, composeRule.onAllNodesWithContentDescription("Page 1. Selected for management.").fetchSemanticsNodes().size)
        composeRule.onNodeWithContentDescription("Page 2. Long press to manage.")
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, composeRule.onAllNodesWithContentDescription("Page 2. Selected for management.").fetchSemanticsNodes().size)
        composeRule.onNodeWithContentDescription("Duplicate selected pages").performClick()

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("/4", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun pageManagementBatchReplacesTemplatesAndPaperColor() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Add page").performClick()

        composeRule.onNodeWithText("From template…").performClick()
        clickTemplateAction("Use Grid · Dense template")
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasContentDescription("Open layers for this page")).fetchSemanticsNodes().size == 2 }

        composeRule.onNodeWithContentDescription("Page 1. Long press to manage.").performTouchInput { longClick() }
        composeRule.onNodeWithText("All").performClick()
        composeRule.onNodeWithContentDescription("Replace selected page templates").performClick()
        composeRule.onNodeWithText("Replace template on 2 pages").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Paper color Soft green").performClick()
        clickTemplateAction("Use Ruled · Dense template")
        composeRule.waitForIdle()

        val document = FileDocumentStore(composeRule.activity.filesDir).list().maxBy { it.createdAt }
        assertEquals(2, document.pages.size)
        assertTrue(document.pages.all {
            it.background == PageBackground.Paper(PaperColorCatalog.SOFT_GREEN, PaperPattern.RULED)
        })
    }

    @Test fun pagePreviewUsesMostOfTheNarrowPagesPanelWidth() {
        createNotebookAndOpenEditor()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasContentDescription("Full page preview")).fetchSemanticsNodes().isNotEmpty()
        }
        val previewWidth = composeRule.onNodeWithContentDescription("Full page preview").fetchSemanticsNode().boundsInRoot.width
        assertTrue("Page preview should be readable inside the 160dp navigator ($previewWidth px)", previewWidth > 120f * composeRule.activity.resources.displayMetrics.density)
    }

    @Test fun longPressDragOnPageThumbnailReordersPages() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Add page").performClick()

        composeRule.onNodeWithText("From template…").performClick()
        clickTemplateAction("Use Grid · Dense template")
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasContentDescription("Open layers for this page")).fetchSemanticsNodes().size == 2 }
        composeRule.onNodeWithContentDescription("Page 1. Long press to manage.").performClick()
        composeRule.onNodeWithText("1/2").assertIsDisplayed()

        val firstPageBounds = composeRule.onNodeWithContentDescription("Page 1. Long press to manage.").fetchSemanticsNode().boundsInRoot
        val secondPageBounds = composeRule.onNodeWithContentDescription("Page 2. Long press to manage.").fetchSemanticsNode().boundsInRoot
        val dropDistance = secondPageBounds.center.y - firstPageBounds.center.y + 24f
        composeRule.onNodeWithContentDescription("Page 1. Long press to manage.").performTouchInput {
            down(center)
            advanceEventTime(700)
            moveBy(Offset(0f, dropDistance / 2))
            advanceEventTime(50)
            moveBy(Offset(0f, dropDistance / 2))
            advanceEventTime(50)
            up()
        }

        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("2/2").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("2/2").assertIsDisplayed()
    }

    @Test fun pageDragHandleReordersWithoutOpeningThePageMenu() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Add page").performClick()

        composeRule.onNodeWithText("From template…").performClick()
        clickTemplateAction("Use Grid · Dense template")
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasContentDescription("Drag to reorder page")).fetchSemanticsNodes().size == 2 }
        composeRule.onNodeWithContentDescription("Page 1. Long press to manage.").performClick()

        val handles = composeRule.onAllNodes(hasContentDescription("Drag to reorder page")).fetchSemanticsNodes()
        val dropDistance = handles.last().boundsInRoot.center.y - handles.first().boundsInRoot.center.y + 24f
        composeRule.onAllNodes(hasContentDescription("Drag to reorder page")).onFirst().performTouchInput {
            down(center)
            moveBy(Offset(0f, dropDistance))
            advanceEventTime(50)
            up()
        }

        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("2/2").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("2/2").assertIsDisplayed()
    }

    @Test fun editorInsertsAValidatedLinkCard() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Tools").performClick()
        composeRule.onNodeWithText("Link").performClick()
        composeRule.onNodeWithText("Insert link").assertIsDisplayed()

        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Inkloom docs")
        composeRule.onAllNodes(hasSetTextAction()).onLast().performTextInput("example.com/inkloom")
        composeRule.onNodeWithText("Insert").performClick()

        composeRule.onNodeWithText("Inkloom docs").assertIsDisplayed()
        composeRule.onNodeWithText("example.com/inkloom").assertIsDisplayed()
    }

    @Test fun floatingToolbarDragPersistsItsFreeCanvasPosition() {
        createNotebookAndOpenEditor()
        val store=app.inkloom.settings.EditorWorkspaceStore(composeRule.activity)
        val before=requireNotNull(store.load().toolRail)

        composeRule.onAllNodesWithContentDescription("Drag toolbar").onFirst().performTouchInput {
            swipe(center, center + Offset(180f, 140f), durationMillis = 600)
        }
        composeRule.waitForIdle()

        val after=requireNotNull(store.load().toolRail)
        assertTrue("Toolbar drag should persist a new free position", after.xDp!=before.xDp || after.yDp!=before.yDp)
        assertEquals("FREE",after.dock)
    }

    /** As in Clip Studio Paint, the pen floats no bar over the page: a second tap on it brings size and opacity. */
    @Test fun thePensSizeAndOpacityAreOneTapAwayInItsPopup() {
        createNotebookAndOpenEditor()
        composeRule.waitUntil(5_000) { findInkCanvasView() != null }
        composeRule.onAllNodesWithContentDescription("Move tool options").assertCountEquals(0)
        composeRule.openBrushPopup()
        composeRule.onNode(inBrushPopup(hasContentDescription("Size"))).assertExists()
        composeRule.onNode(inBrushPopup(hasContentDescription("Opacity"))).assertExists()
        composeRule.onNodeWithContentDescription("Brush size").assertDoesNotExist()
        composeRule.onAllNodesWithContentDescription("Drag toolbar").onFirst().assertIsDisplayed()
    }

    @Test fun thePopupPublishesOpacityToTheCanvasImmediately() {
        createNotebookAndOpenEditor()
        composeRule.waitUntil(5_000) { findInkCanvasView() != null }
        val canvas = requireNotNull(findInkCanvasView())
        composeRule.openBrushPopup()

        composeRule.onNode(inBrushPopup(hasContentDescription("Opacity"))).performScrollTo().performTouchInput {
            down(Offset(width * .9f, height / 2f)); moveBy(Offset(-width * .5f, 0f)); moveBy(Offset(-width * .5f, 0f)); up()
        }

        assertTrue("The canvas must not wait for another panel or tool event: opacity=${canvas.inkOpacity}", canvas.inkOpacity < .12f)
    }

    @Test fun brushPopoverNeverChangesTheUsableCanvasInPortrait() {
        createNotebookAndOpenEditor()
        composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        composeRule.waitForIdle()

        val before = composeRule.onNodeWithContentDescription("Ink canvas").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithContentDescription("Brushes").performClick()
        val after = composeRule.onNodeWithContentDescription("Ink canvas").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals("A brush popover must not resize the canvas", before, after)
    }

    @Test fun factoryBrushGroupsExposeProfessionalPenPencilAndPs19Presets() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Brushes").performClick()
        // Categories and their brushes are lazy lists: scroll each into view in the library itself.
        fun category(name: String) {
            revealBrushCategory(composeRule, "Brush category $name"); composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription("Brush category $name").performClick()
            composeRule.waitForIdle()
        }
        fun shows(name: String) {
            composeRule.onNodeWithContentDescription("Brush presets")
                .performScrollToNode(hasContentDescription("Brush preset $name"))
            composeRule.onNodeWithContentDescription("Brush preset $name").assertIsDisplayed()
        }

        category("Pen")
        shows("G Pen")
        category("Pencil")
        shows("6B Pencil")
        category("Brush")
        shows("Classic PS No. 19")
        category("Pen")
        shows("Clean Liner")
        shows("Ink G Pen")
        category("Pencil")
        shows("Cream Pencil")
        shows("Lineart Pencil")
        category("Crayon")
        shows("Wax Crayon")
        shows("Soft Pastel")
        category("Watercolor")
        listOf("Wet Wash", "Watercolor Edge", "Triangle Watercolor", "Square Watercolor").forEach(::shows)
        category("Brush")
        shows("Gouache")
        shows("Flat Gouache")
        category("Blend")
        shows("Textured Blender")
        category("Clothing")
        shows("Lace")
        category("Pattern")
        shows("Scallop Border")
    }

    @Test fun brushPanelCanFloatMoveResizeAndReopenInPlace() {
        createNotebookAndOpenEditor()
        fun brushRect(): app.inkloom.settings.PanelRect {
            val layout = app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout
            return layout.floating.first { app.inkloom.settings.EditorPanel.BRUSHES in app.inkloom.settings.EditorPanelLayouts.members(it.node) }.rect
        }
        composeRule.onNodeWithContentDescription("Brushes").performClick()
        val before = brushRect()
        composeRule.onNode(androidx.compose.ui.test.hasContentDescription("Move panel group") and
            androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("editor-panel-${app.inkloom.settings.BrushPanelPairing.LIST_ID}")))
            .assertIsDisplayed().performTouchInput {
                swipe(center, center + Offset(-120f, 90f), durationMillis = 500)
            }
        composeRule.waitForIdle()
        val floated = brushRect()
        assertTrue("Group drag must preserve the hidden Subtools tab", app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout.floating.any {
            app.inkloom.settings.EditorPanel.BRUSHES in app.inkloom.settings.EditorPanelLayouts.members(it.node) &&
                app.inkloom.settings.EditorPanel.SUBTOOLS in app.inkloom.settings.EditorPanelLayouts.members(it.node)
        })
        composeRule.onNodeWithContentDescription("Resize brushes panel · left edge").assertIsDisplayed().performTouchInput {
            swipe(center, center + Offset(-36f, 0f), durationMillis = 350)
        }
        composeRule.onNodeWithContentDescription("Resize brushes panel · top edge").assertIsDisplayed()
        composeRule.waitForIdle()
        val adjusted = brushRect()
        assertTrue(adjusted.x != before.x)
        assertTrue(adjusted.width > floated.width)
        composeRule.onNodeWithContentDescription("Close brushes panel").performClick()
        composeRule.onNodeWithContentDescription("Brushes").performClick()
        composeRule.onNodeWithContentDescription("Resize brushes panel · left edge").assertIsDisplayed()
        assertEquals(adjusted, brushRect())
    }

    @Test fun aNarrowBrushPanelShowsItsGroupsAsTabsOverThePresetList() {
        createNotebookAndOpenEditor()
        val preferences = composeRule.activity.getSharedPreferences("inkloom_editor_panels", android.content.Context.MODE_PRIVATE)
        fun width(): Float {
            val layout = app.inkloom.settings.EditorWorkspaceStore(composeRule.activity).load().layout
            return layout.floating.first { app.inkloom.settings.EditorPanel.BRUSHES in app.inkloom.settings.EditorPanelLayouts.members(it.node) }.rect.width
        }
        composeRule.onNodeWithContentDescription("Brushes").performClick()
        val distance = (width() - 205f) * composeRule.activity.resources.displayMetrics.density
        composeRule.onNodeWithContentDescription("Resize brushes panel · left edge").performTouchInput {
            swipe(center, center + Offset(distance, 0f), durationMillis = 500)
        }
        composeRule.waitForIdle()
        assertTrue("The window should accept a usable narrow width", width() in 195f..215f)
        composeRule.onNodeWithContentDescription("Brush group tabs").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Brush presets").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Resize brush categories").assertDoesNotExist()
    }

    @Test fun openingLayersKeepsTheIndependentBrushPalette() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Brushes").performClick()
        composeRule.onNodeWithContentDescription("Close brushes panel").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Layers").performClick()

        composeRule.onNodeWithContentDescription("Close brushes panel").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Close layers panel").assertIsDisplayed()
    }

    @Test fun selectionControlsExposeLassoRectangleEllipseAndBrushModes() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Selection").performClick()
        composeRule.onNodeWithContentDescription("Selection studio").assertIsDisplayed()
        composeRule.openToolPopup()
        listOf("Magic wand selection", "Lasso selection", "Rectangle selection", "Ellipse selection", "Selection pen", "Smart border selection").forEach {
            composeRule.revealSubtool(it)
            composeRule.onNodeWithContentDescription(it).assertExists()
        }
        composeRule.closeToolPopup()
        composeRule.pickSubtool("Selection pen")
        composeRule.waitForIdle()
        assertEquals(app.inkloom.settings.SelectionShape.BRUSH, findInkCanvasView()!!.selectionShape)
        // The pen's size sits in the context bar, not in a settings dialog.
        composeRule.onNodeWithText("42 px").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Exit selection tool").performClick()
        composeRule.waitUntil(5_000) { findInkCanvasView()?.tool == app.inkloom.model.EditorTool.PEN }
    }

    @Test fun selectionStudioCanMoveAndRestoresItsSavedPosition() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Selection").performClick()
        val before=composeRule.onNodeWithContentDescription("Selection studio").fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithContentDescription("Move selection studio").performTouchInput {
            swipe(center,center+Offset(-160f,-100f),durationMillis=450)
        }
        composeRule.waitForIdle()
        val moved=composeRule.onNodeWithContentDescription("Selection studio").fetchSemanticsNode().boundsInRoot
        assertTrue("Selection studio should move: $before -> $moved",moved.left<before.left-20f && moved.top<before.top-20f)
        composeRule.onNodeWithContentDescription("Exit selection tool").performClick()
        composeRule.onNodeWithContentDescription("Selection").performClick()
        composeRule.waitForIdle()
        val restored=composeRule.onNodeWithContentDescription("Selection studio").fetchSemanticsNode().boundsInRoot
        assertEquals(moved.left,restored.left,3f)
        assertEquals(moved.top,restored.top,3f)
    }

    @Test fun selectionStudioCommitsRealSelectionAndDeselectRemovesIt() {
        createNotebookAndOpenEditor()
        assertTrue(composeRule.onAllNodesWithContentDescription("Selection studio").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithContentDescription("Selection").performClick()
        composeRule.pickSubtool("Lasso selection")
        composeRule.waitForIdle()

        val view = requireNotNull(findInkCanvasView())
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val downTime = SystemClock.uptimeMillis()
            val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
            fun event(action: Int, x: Float, y: Float, elapsed: Long): MotionEvent = MotionEvent.obtain(
                downTime,
                downTime + elapsed,
                action,
                1,
                properties,
                arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .7f; size = .04f }),
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_STYLUS,
                0,
            )
            listOf(
                event(MotionEvent.ACTION_DOWN, view.width * .25f, view.height * .25f, 0),
                event(MotionEvent.ACTION_MOVE, view.width * .75f, view.height * .25f, 8),
                event(MotionEvent.ACTION_MOVE, view.width * .75f, view.height * .75f, 16),
                event(MotionEvent.ACTION_MOVE, view.width * .25f, view.height * .75f, 24),
                event(MotionEvent.ACTION_UP, view.width * .25f, view.height * .25f, 32),
            ).forEach { motion -> try { view.dispatchTouchEvent(motion) } finally { motion.recycle() } }
        }

        composeRule.onNodeWithContentDescription("Selection studio").assertIsDisplayed()
        val transformCenter = composeRule.onNodeWithContentDescription("Transform selection")
            .fetchSemanticsNode().boundsInRoot.center
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val now = SystemClock.uptimeMillis()
            val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
            val coordinates = arrayOf(MotionEvent.PointerCoords().apply {
                x = transformCenter.x
                y = transformCenter.y
                pressure = 0f
                setAxisValue(MotionEvent.AXIS_DISTANCE, .2f)
            })
            listOf(MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE).forEachIndexed { index, action ->
                MotionEvent.obtain(
                    now, now + index * 8L, action, 1, properties, coordinates,
                    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
                ).let { event ->
                    try { composeRule.activity.window.decorView.dispatchGenericMotionEvent(event) }
                    finally { event.recycle() }
                }
            }
        }
        composeRule.waitUntil(3_000) {
            composeRule.onAllNodesWithContentDescription("Transform selection").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Deselect and exit").performClick()
        assertTrue(composeRule.onAllNodesWithContentDescription("Selection studio").fetchSemanticsNodes().isEmpty())
        composeRule.waitUntil(5_000) {
            findInkCanvasView()?.let { it.tool == app.inkloom.model.EditorTool.PEN && !it.hasActiveSelection() } == true
        }
    }

    @Test fun layerPanelDuplicatesAndMergesAContentLayer() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Layers").performClick()
        composeRule.onNodeWithContentDescription("Add layer").performClick()
        composeRule.onAllNodes(hasContentDescription("Layer actions")).onFirst().performClick()
        composeRule.onNodeWithText("Duplicate").performClick()

        composeRule.onNodeWithText("Layer 2 Copy").assertIsDisplayed()
        composeRule.onAllNodes(hasContentDescription("Layer actions")).onFirst().performClick()
        composeRule.onNodeWithText("Merge down").performScrollTo().performClick()

        composeRule.waitUntil(15_000) { composeRule.onAllNodes(hasText("Layer 2 Copy")).fetchSemanticsNodes().isEmpty() }
        composeRule.onNodeWithText("Layer 2").assertIsDisplayed()
    }

    @Test fun procreateTopBarOpensColorsAndThePageLayerStack() {
        createNotebookAndOpenEditor()

        composeRule.onNodeWithContentDescription("Colors").performClick()
        composeRule.onNodeWithText("Wheel").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Use HSV square").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Use HLS triangle").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Color channel values").performClick()
        composeRule.onNodeWithText("R").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Color channel values").performClick()
        composeRule.onNodeWithContentDescription("Colors").performClick()
        composeRule.onNodeWithContentDescription("Open layers for this page").performClick()
        composeRule.onAllNodesWithText("Layers").onLast().assertIsDisplayed()
    }

    @Test fun dockedBrushSelectionKeepsColorAndRapidPenContactsWritable() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Colors").performClick()
        composeRule.onNodeWithContentDescription("Saturation and brightness field").performTouchInput {
            swipe(ColorWheelTestCoordinates.triangle(width.toFloat(), height.toFloat(), .2f, .8f), ColorWheelTestCoordinates.triangle(width.toFloat(), height.toFloat(), .78f, .78f), durationMillis = 250)
        }
        composeRule.waitForIdle()
        val view = findInkCanvasView()!!
        val selectedColor = view.inkColor
        assertTrue("The test must select a non-default color", selectedColor != AndroidColor.rgb(17, 17, 17))
        val selectedHsv = FloatArray(3).also { AndroidColor.colorToHSV(selectedColor, it) }
        assertEquals("SV cursor X must match actual saturation", .78f, selectedHsv[1], .06f)
        assertEquals("SV cursor Y must match actual brightness", .78f, selectedHsv[2], .06f)

        composeRule.onNodeWithContentDescription("Colors").performClick()
        composeRule.onNodeWithContentDescription("Brushes").performClick()
        // The category and brush lists are lazy: scroll each to what is tapped.
        listOf("Brush category Pencil", "Brush preset Technical Pencil").forEach { label ->
            revealBrushCategory(composeRule, label); composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription(label).performClick()
        }
        composeRule.waitUntil(5_000) { view.brushId == "system-technical-pencil" }
        assertEquals("Changing a docked brush must retain the shared foreground color", selectedColor, view.inkColor)

        var elapsedMs = Long.MAX_VALUE
        val v5GesturesBefore = view.v5DryGestureCount
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val started = SystemClock.elapsedRealtime()
            repeat(6) { index -> dispatchStylusStroke(view, index) }
            elapsedMs = SystemClock.elapsedRealtime() - started
        }
        assertTrue(
            "Every rapid contact must enter the V5 sparse-tile production path",
            view.v5DryGestureCount - v5GesturesBefore >= 6,
        )
        assertTrue("Six short strokes must not block the input thread ($elapsedMs ms)", elapsedMs < 1_500L)
    }

    @Test fun colorWheelFirstHueContactRespondsWithoutChangingTheDrawingTool() {
        createNotebookAndOpenEditor()
        composeRule.waitUntil(5_000) { findInkCanvasView() != null }
        val view = requireNotNull(findInkCanvasView())
        val brushBefore = view.brushId
        val toolBefore = view.tool

        // Seed a saturated color, close the panel, then verify that the hue ring is the first
        // target touched in the newly opened picker. A neutral seed would hide a hue-only change.
        composeRule.onNodeWithContentDescription("Colors").performClick()
        composeRule.onNodeWithContentDescription("Saturation and brightness field").performTouchInput {
            click(ColorWheelTestCoordinates.triangle(width.toFloat(), height.toFloat(), .82f, .8f))
        }
        composeRule.onNodeWithContentDescription("Colors").performClick()
        val seededColor = view.inkColor

        composeRule.onNodeWithContentDescription("Colors").performClick()
        // The chip closed the wheel and opened it again; let the new wheel settle before measuring a drag.
        composeRule.waitForIdle()
        ColorPickerInteractionTrace.reset()
        ColorPickerInteractionTrace.enabled = true
        try {
            val started = SystemClock.elapsedRealtime()
            composeRule.onNodeWithContentDescription("Hue ring").performTouchInput {
                down(Offset(width * .5f, height * .04f))
                moveTo(Offset(width * .04f, height * .5f), delayMillis = 120)
                up()
            }
            composeRule.waitUntil(2_000) { view.inkColor != seededColor }
            composeRule.waitForIdle()
            val elapsedMs = SystemClock.elapsedRealtime() - started
            val trace = ColorPickerInteractionTrace.snapshot()

            assertEquals("Color interaction must not replace the active brush", brushBefore, view.brushId)
            assertEquals("Color interaction must not replace the active tool", toolBefore, view.tool)
            assertTrue("A direct hue-ring contact must update promptly ($elapsedMs ms)", elapsedMs < 1_000L)
            assertTrue("The drag must publish transient samples", trace.pointerSamples > 1)
            assertEquals("A drag must commit workspace state exactly once", 1L, trace.workspaceCommits)
            assertEquals("The immutable hue ring must not be reallocated during a drag", 0L, trace.hueRingAllocations)
            assertTrue("Picker recomposition must not exceed preview writes by an unbounded amount", trace.panelCompositions <= trace.previewWrites + 3)
        } finally {
            ColorPickerInteractionTrace.enabled = false
            ColorPickerInteractionTrace.reset()
        }
    }

    @Test fun gradientToolControlsExposeProfessionalOptionsAndPersist() {
        createNotebookAndOpenEditor()

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Tools").performClick()
        composeRule.onAllNodesWithText("Gradient").onLast().performClick()
        composeRule.waitForIdle()
        // This fixture starts with Pages open on the left, over the narrow tool dock.
        // Close the panel so the gradient control has an unobstructed touch target.
        composeRule.onNodeWithContentDescription("Toggle pages").performClick()

        composeRule.openToolPopup()

        composeRule.onNodeWithTag(app.inkloom.ui.ToolSubtoolTagPrefix + "DIAMOND").performClick()
        composeRule.onNodeWithContentDescription("Edge process").performScrollTo().performClick()
        composeRule.onAllNodesWithText("Repeat").onLast().performClick()
        composeRule.onNodeWithTag(app.inkloom.ui.ToolSettingsMoreTag).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Add color stop").performScrollTo().performClick()
        composeRule.waitForIdle()

        val settings = AppSettingsStore(composeRule.activity).load()
        assertEquals(app.inkloom.document.GradientKind.DIAMOND, settings.gradientKind)
        assertEquals(app.inkloom.document.GradientEdgeMode.REPEAT, settings.gradientEdgeMode)
        assertEquals(3, settings.gradientStops.size)
    }

    @Test fun gradientHandlesRemainEditableAfterCommit() {
        createNotebookAndOpenEditor()

        composeRule.onNodeWithContentDescription("Actions").performClick()
        composeRule.onNodeWithContentDescription("Actions Tools").performClick()
        composeRule.onAllNodesWithText("Gradient").onLast().performClick()
        composeRule.waitForIdle()

        val view = findInkCanvasView()!!
        val store = app.inkloom.document.FileDocumentStore(composeRule.activity.filesDir)
        val activeDocument = requireNotNull(store.list().firstOrNull())
        val documentId = activeDocument.id
        val pageId = activeDocument.pages.first().id
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val downTime = SystemClock.uptimeMillis()
            val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
            fun event(action: Int, x: Float, y: Float, elapsed: Long): MotionEvent = MotionEvent.obtain(
                downTime, downTime + elapsed, action, 1, properties,
                arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .7f; size = .05f }),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
            )
            listOf(
                event(MotionEvent.ACTION_DOWN, view.width * .2f, view.height * .3f, 0),
                event(MotionEvent.ACTION_MOVE, view.width * .8f, view.height * .7f, 8),
                event(MotionEvent.ACTION_MOVE, view.width * .82f, view.height * .72f, 16),
                event(MotionEvent.ACTION_UP, view.width * .82f, view.height * .72f, 20),
            ).forEach { motion -> try { view.dispatchTouchEvent(motion) } finally { motion.recycle() } }
        }
        composeRule.waitUntil(15_000) {
            store.get(documentId)?.pages?.firstOrNull { it.id == pageId }?.elements?.filterIsInstance<PageElement.Shape>()?.any { it.gradientEndArgb != null } == true
        }

        composeRule.onNodeWithContentDescription("Selection").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Ink canvas").performTouchInput { click(center) }
        composeRule.waitForIdle()

        val before = store.get(documentId)!!.pages.first { it.id == pageId }.elements.filterIsInstance<PageElement.Shape>().single { it.gradientEndArgb != null }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            org.junit.Assert.assertEquals(app.inkloom.model.EditorTool.SELECT, view.tool)
            val editable = view.javaClass.getDeclaredField("editableGradient").apply { isAccessible = true }.get(view)
            org.junit.Assert.assertNotNull("editableGradient must be set when a gradient is selected", editable)
            val downTime = SystemClock.uptimeMillis()
            val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
            fun event(action: Int, x: Float, y: Float, elapsed: Long): MotionEvent = MotionEvent.obtain(
                downTime, downTime + elapsed, action, 1, properties,
                arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .7f; size = .05f }),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
            )
            val startX = view.width * before.gradientStartX
            val startY = view.height * before.gradientStartY
            listOf(
                event(MotionEvent.ACTION_DOWN, startX, startY, 0),
                event(MotionEvent.ACTION_MOVE, startX + view.width * .2f, startY - view.height * .15f, 10),
                event(MotionEvent.ACTION_MOVE, startX + view.width * .22f, startY - view.height * .18f, 20),
                event(MotionEvent.ACTION_UP, startX + view.width * .22f, startY - view.height * .18f, 24),
            ).forEach { motion -> try { view.dispatchTouchEvent(motion) } finally { motion.recycle() } }
        }
        composeRule.waitUntil(15_000) {
            val current = store.get(documentId)!!.pages.first { it.id == pageId }.elements.filterIsInstance<PageElement.Shape>().single { it.id == before.id }
            current.gradientStartX != before.gradientStartX || current.gradientStartY != before.gradientStartY
        }

        val after = store.get(documentId)!!.pages.first { it.id == pageId }.elements.filterIsInstance<PageElement.Shape>().single { it.id == before.id }
        assertTrue(after.gradientStartX != before.gradientStartX || after.gradientStartY != before.gradientStartY)
        org.junit.Assert.assertEquals("The end handle must stay anchored while dragging start", before.gradientEndX, after.gradientEndX, .001f)
    }

    @Test fun layerPanelCreatesFoldersMovesLayersAndCollapsesChildren() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Layers").performClick()
        composeRule.onNodeWithContentDescription("Add layer group").performClick()
        composeRule.onNodeWithContentDescription("Select layer Layer 1").performClick()
        composeRule.onNodeWithContentDescription("Add layer").performClick()

        composeRule.onNodeWithText("Folder 1").assertIsDisplayed()
        composeRule.onNodeWithText("Layer 2").assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Layer actions") and hasAnyAncestor(hasContentDescription("Layer actions Layer 2")), useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("Move into Folder 1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Toggle folder Folder 1").performClick()
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodes(hasText("Layer 2")).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Folder 1").assertIsDisplayed()
    }

    @Test fun layerPanelCreatesTheSingleV5PaintLayerKind() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Layers").performClick()
        composeRule.onNodeWithContentDescription("Add layer").performClick()

        composeRule.onNodeWithText("Layer 2").assertIsDisplayed()
        val view = requireNotNull(findInkCanvasView())
        composeRule.runOnIdle {
            val store = FileDocumentStore(composeRule.activity.filesDir)
            val layer = store.list().flatMap { it.pages }.flatMap { it.layers }.single { it.id == view.activeLayerId }
            assertEquals(app.inkloom.document.LayerRole.CUSTOM, layer.role)
            assertEquals("Layer 2", layer.name)
        }
    }

    @Test fun layerPanelKeepsPropertiesFixedAndSupportsSwipeAndLongPressReorder() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Layers").performClick()
        composeRule.onNodeWithContentDescription("Layer opacity").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Add layer").performClick()
        composeRule.onNodeWithContentDescription("Layer opacity").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Add layer").performClick()
        val source = composeRule.onNodeWithContentDescription("Reorder layer Layer 3")
        val target = composeRule.onNodeWithContentDescription("Reorder layer Layer 2")
        val delta = target.fetchSemanticsNode().boundsInRoot.center.y - source.fetchSemanticsNode().boundsInRoot.center.y
        source.performTouchInput {
            down(center)
            advanceEventTime(700)
            moveBy(Offset(0f, delta / 2))
            advanceEventTime(50)
            moveBy(Offset(0f, delta / 2))
            up()
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onNodeWithText("Layer 3").fetchSemanticsNode().boundsInRoot.top >
            composeRule.onNodeWithText("Layer 2").fetchSemanticsNode().boundsInRoot.top)
        composeRule.onNodeWithContentDescription("Select layer Layer 3").performTouchInput {
            swipe(Offset(width * .7f, height * .5f), Offset(width * .2f, height * .5f), 250)
        }
        composeRule.onNodeWithText("Duplicate").assertIsDisplayed()
        composeRule.onNodeWithText("Duplicate").performClick()
        composeRule.onNodeWithText("Layer 3 Copy").assertIsDisplayed()
    }

    @Test fun layerBlendDropdownClosesAfterChoiceAndRightSwipeAddsSecondarySelection() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Layers").performClick()
        composeRule.onNodeWithContentDescription("Add layer").performClick()
        composeRule.onNodeWithContentDescription("Layer blend mode").performClick()
        composeRule.onNodeWithText("Multiply").performClick()
        assertTrue(composeRule.onAllNodesWithContentDescription("Layer blend modes").fetchSemanticsNodes().isEmpty())
        val blendLayerId = requireNotNull(findInkCanvasView()).activeLayerId
        composeRule.runOnIdle {
            assertEquals(app.inkloom.document.LayerBlendMode.MULTIPLY,
                FileDocumentStore(composeRule.activity.filesDir).list().flatMap { it.pages }.flatMap { it.layers }.single { it.id == blendLayerId }.blendMode)
        }
        composeRule.onNodeWithContentDescription("Add layer").performClick()
        val active = FileDocumentStore(composeRule.activity.filesDir).list().flatMap { it.pages }
            .single { page -> page.layers.any { it.id == blendLayerId } }.layers.single { it.name == "Layer 3" }.id
        composeRule.waitUntil(5_000) { requireNotNull(findInkCanvasView()).activeLayerId == active }
        composeRule.onNodeWithContentDescription("Select layer Layer 2").performTouchInput {
            swipe(Offset(width * .35f, height * .5f), Offset(width * .75f, height * .5f), 250)
        }
        composeRule.onNodeWithContentDescription("Exit layer selection").assertIsDisplayed()
        assertEquals("Secondary selection must not change the drawing target", active, requireNotNull(findInkCanvasView()).activeLayerId)
        composeRule.onNodeWithContentDescription("Select layer Layer 2").performTouchInput {
            swipe(Offset(width * .35f, height * .5f), Offset(width * .75f, height * .5f), 250)
        }
        assertTrue(composeRule.onAllNodesWithContentDescription("Exit layer selection").fetchSemanticsNodes().isEmpty())
    }

    @Test fun longPressLayerDropIntoFolderCommitsHierarchyOnce() {
        createNotebookAndOpenEditor()
        composeRule.onNodeWithContentDescription("Layers").performClick()
        composeRule.onNodeWithContentDescription("Add layer group").performClick()
        composeRule.onNodeWithContentDescription("Select layer Layer 1").performClick()
        composeRule.onNodeWithContentDescription("Add layer").performClick()
        val source = composeRule.onNodeWithContentDescription("Reorder layer Layer 2")
        val target = composeRule.onNodeWithContentDescription("Reorder layer Folder 1")
        val distance = target.fetchSemanticsNode().boundsInRoot.center.y - source.fetchSemanticsNode().boundsInRoot.center.y
        source.performTouchInput {
            down(center); advanceEventTime(700); moveBy(Offset(0f, distance)); advanceEventTime(100); up()
        }
        val activeLayer = requireNotNull(findInkCanvasView()).activeLayerId
        composeRule.runOnIdle {
            val layers = FileDocumentStore(composeRule.activity.filesDir).list().flatMap { it.pages }.single { page -> page.layers.any { it.id == activeLayer } }.layers
            assertEquals(layers.single { it.name == "Folder 1" }.id, layers.single { it.name == "Layer 2" }.parentId)
        }
    }

    private fun findInkCanvasView(): InkCanvasView? {
        var found: InkCanvasView? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            fun walk(view: android.view.View) {
                if (view is InkCanvasView) found = view
                else if (view is ViewGroup) for (index in 0 until view.childCount) walk(view.getChildAt(index))
            }
            walk(composeRule.activity.window.decorView)
        }
        return found
    }

    private fun dispatchStylusStroke(view: InkCanvasView, index: Int) {
        val downTime = SystemClock.uptimeMillis()
        val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        fun event(action: Int, x: Float, y: Float, elapsed: Long): MotionEvent = MotionEvent.obtain(
            downTime,
            downTime + elapsed,
            action,
            1,
            properties,
            arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .7f; size = .05f }),
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_STYLUS,
            0,
        )
        val y = view.height * (.18f + index * .1f)
        listOf(
            event(MotionEvent.ACTION_DOWN, view.width * .25f, y, 0),
            event(MotionEvent.ACTION_MOVE, view.width * .55f, y + 8f, 4),
            event(MotionEvent.ACTION_UP, view.width * .7f, y + 12f, 8),
        ).forEach { motion -> try { view.dispatchTouchEvent(motion) } finally { motion.recycle() } }
    }

    private fun reflectedField(target: Any, name: String): Any? {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            runCatching { type.getDeclaredField(name) }.getOrNull()?.let { field ->
                field.isAccessible = true
                return field.get(target)
            }
            type = type.superclass
        }
        return null
    }
}
