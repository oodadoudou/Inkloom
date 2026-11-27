package app.inkloom

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.model.EditorTool
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/** All gestures cross Android's window dispatcher. Canvas access below is read-only evidence. */
class SelectionWindowRegressionTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val clean = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false)
                .putBoolean("showPageRail", false)
                .putString("persistentDrawingTool", "PEN")
                .putString("persistentBrushPresetId", "system-g-pen").commit()
            context.getSharedPreferences("inkloom_brushes", Context.MODE_PRIVATE).edit().clear().commit()
            resetNotebookTestLibrary(context)
            base.evaluate()
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(clean).around(compose)

    @Test fun pasteToShownPositionMenuCentersPayloadAndUndoRestoresOriginalSelectionAndSavedPixels() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .25f, .3f), pagePoint(view, .35f, .3f))
        compose.waitUntil(15_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 && !view.hasPendingPaintPublicationForMerge() }
        val source = view.activeRasterSnapshotForTest()!!
        val bounds = PixelRect(0, 0, source.logicalWidth, source.logicalHeight)
        val original = source.copyPremultipliedPixels(bounds)
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .2f), pagePoint(view, .4f, .4f))
        val mask = view.selectionMaskSurfaceSnapshot()!!
        val maskBounds = PixelRect(0, 0, mask.logicalWidth, mask.logicalHeight)
        val originalMask = mask.copyAlpha(maskBounds)
        tap("Selection actions"); tap("Copy to clipboard")
        tap("Selection actions"); tap("Paste to shown position")
        compose.waitUntil(15_000) { view.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(original) == false }
        val pasted = view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds)
        val pastedBounds = view.selectionMaskSurfaceSnapshot()!!.nonZeroBounds()!!
        assertEquals(mask.logicalWidth / 2f, (pastedBounds.left + pastedBounds.right) / 2f, 2f)
        assertEquals(mask.logicalHeight / 2f, (pastedBounds.top + pastedBounds.bottom) / 2f, 2f)
        tapAt(toolbarCenter("Undo"))
        compose.waitUntil(15_000) { view.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(original) == true }
        org.junit.Assert.assertArrayEquals(originalMask, view.selectionMaskSurfaceSnapshot()!!.copyAlpha(maskBounds))
        tapAt(toolbarCenter("Redo"))
        compose.waitUntil(15_000) { view.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(pasted) == true }
        tap("Exit selection tool"); tap("Gallery"); tap("Untitled Note")
        val reopened = canvas()
        compose.waitUntil(15_000) { reopened.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(pasted) == true }
    }

    /** GoodNotes-style lasso > Convert to text: recognised on the device, editable, then it replaces the ink. */
    @Test fun lassoedHandwritingBecomesATextObjectThatReplacesTheInk() {
        tap("New Note"); tap("Create")
        val view = canvas()
        lateinit var model: app.inkloom.ui.InkloomViewModel
        instrumentation.runOnMainSync { model = androidx.lifecycle.ViewModelProvider(compose.activity)[app.inkloom.ui.InkloomViewModel::class.java] }
        // Block capitals "HI".
        stroke(pagePoint(view, .20f, .20f), pagePoint(view, .20f, .30f))
        stroke(pagePoint(view, .27f, .20f), pagePoint(view, .27f, .30f))
        stroke(pagePoint(view, .20f, .25f), pagePoint(view, .27f, .25f))
        stroke(pagePoint(view, .32f, .20f), pagePoint(view, .32f, .30f))
        compose.waitUntil(15_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 && !view.hasPendingPaintPublicationForMerge() }
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .16f, .16f), pagePoint(view, .38f, .34f))
        tap("Selection actions"); tap("Convert to text…")
        // The dialog's own field, once reading is done (the first recognition loads its model).
        val field = hasSetTextAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())
        compose.waitUntil(30_000) { compose.onAllNodes(field).fetchSemanticsNodes().isNotEmpty() }
        val recognized = compose.onAllNodes(field).fetchSemanticsNodes().first()
            .config.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text.orEmpty()
        android.util.Log.i("HandwritingToText", "recognized '$recognized'")
        compose.onNode(field).performTextReplacement("Hi there")
        tap("Replace handwriting")
        compose.waitUntil(15_000) { model.currentPage()?.elements?.any { it is app.inkloom.document.PageElement.Text && it.text == "Hi there" } == true }
        val text = model.currentPage()!!.elements.filterIsInstance<app.inkloom.document.PageElement.Text>().first { it.text == "Hi there" }
        assertEquals(.2f, text.x, .03f); assertEquals(.2f, text.y, .03f)
        compose.waitUntil(15_000) { view.activeRasterSnapshotForTest()?.tileCount == 0 }
    }

    /** GoodNotes-style search: handwriting is read on the device once the ink settles, with no manual step. */
    @Test fun handwritingBecomesSearchableOnceTheInkSettles() {
        tap("New Note"); tap("Create")
        val view = canvas()
        lateinit var model: app.inkloom.ui.InkloomViewModel
        instrumentation.runOnMainSync { model = androidx.lifecycle.ViewModelProvider(compose.activity)[app.inkloom.ui.InkloomViewModel::class.java] }
        stroke(pagePoint(view, .20f, .20f), pagePoint(view, .20f, .26f))
        stroke(pagePoint(view, .25f, .20f), pagePoint(view, .25f, .26f))
        stroke(pagePoint(view, .20f, .23f), pagePoint(view, .25f, .23f))
        stroke(pagePoint(view, .29f, .20f), pagePoint(view, .29f, .26f))
        compose.waitUntil(30_000) {
            model.currentPage()?.recognizedTextBlocks?.any { it.source == app.inkloom.document.RecognizedTextSource.HANDWRITING } == true
        }
        val page = model.currentPage()!!
        assertEquals(app.inkloom.document.HandwritingIndex.fingerprint(page), page.handwritingIndexFingerprint)
        val found = page.recognizedTextBlocks.filter { it.source == app.inkloom.document.RecognizedTextSource.HANDWRITING }
        android.util.Log.i("HandwritingToText", "indexed ${found.map { it.text }}")
        assertTrue(found.any { it.bounds.left < .3f && it.bounds.top < .3f })
    }

    /** Photoshop/CSP magic wand: New replaces, Contiguous off selects the colour everywhere. */
    @Test fun magicWandFromTheRailReplacesInNewModeAndCanSelectAColourEverywhere() {
        tap("New Note"); tap("Create")
        val view = canvas()
        fun square(left: Float, top: Float, right: Float, bottom: Float) {
            stroke(pagePoint(view, left, top), pagePoint(view, right, top)); stroke(pagePoint(view, right, top), pagePoint(view, right, bottom))
            stroke(pagePoint(view, right, bottom), pagePoint(view, left, bottom)); stroke(pagePoint(view, left, bottom), pagePoint(view, left, top))
        }
        square(.15f, .2f, .4f, .4f); square(.55f, .2f, .8f, .4f)
        compose.waitUntil(15_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 && !view.hasPendingPaintPublicationForMerge() }
        tap("Magic wand")
        assertEquals(EditorTool.SELECT, view.tool)
        assertEquals(app.inkloom.settings.SelectionShape.MAGIC_WAND, app.inkloom.settings.AppSettingsStore(compose.activity).load().selectionShape)
        fun alphaAt(x: Float, y: Float): Int {
            val mask = view.selectionMaskSurfaceSnapshot() ?: return 0
            return mask.alphaAt((mask.logicalWidth * x).toInt(), (mask.logicalHeight * y).toInt())
        }
        tapAt(pagePoint(view, .27f, .3f)); compose.waitForIdle()
        assertTrue(alphaAt(.27f, .3f) > 0); assertEquals(0, alphaAt(.67f, .3f)); assertEquals(0, alphaAt(.5f, .7f))
        tapAt(pagePoint(view, .67f, .3f)); compose.waitForIdle()
        assertEquals("New selection replaces the first area", 0, alphaAt(.27f, .3f)); assertTrue(alphaAt(.67f, .3f) > 0)
        openMoreSelectionSettings(); compose.onNodeWithText("Contiguous").performClick(); compose.closeToolPopup()
        compose.waitUntil(5_000) { !app.inkloom.settings.AppSettingsStore(compose.activity).load().selectionContiguous }
        tapAt(pagePoint(view, .27f, .3f)); compose.waitForIdle()
        assertTrue("every area of the touched colour", alphaAt(.27f, .3f) > 0 && alphaAt(.67f, .3f) > 0 && alphaAt(.5f, .7f) > 0)
    }

    /** CSP's Close gap: a line drawing with a small break still selects only its inside. */
    @Test fun magicWandCloseGapKeepsTheSelectionInsideABrokenOutline() {
        tap("New Note"); tap("Create")
        val view = canvas()
        // A square whose top edge stops short of the right corner.
        stroke(pagePoint(view, .2f, .2f), pagePoint(view, .49f, .2f)); stroke(pagePoint(view, .5f, .2f + .008f), pagePoint(view, .5f, .45f))
        stroke(pagePoint(view, .5f, .45f), pagePoint(view, .2f, .45f)); stroke(pagePoint(view, .2f, .45f), pagePoint(view, .2f, .2f))
        compose.waitUntil(15_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 && !view.hasPendingPaintPublicationForMerge() }
        tap("Magic wand")
        fun alphaAt(x: Float, y: Float): Int {
            val mask = view.selectionMaskSurfaceSnapshot() ?: return 0
            return mask.alphaAt((mask.logicalWidth * x).toInt(), (mask.logicalHeight * y).toInt())
        }
        tapAt(pagePoint(view, .35f, .32f)); compose.waitForIdle()
        assertTrue("without Close gap the fill leaks out", alphaAt(.35f, .32f) > 0 && alphaAt(.7f, .7f) > 0)
        // Close gap is a choice in the tool pop-up now, no longer a toggle cycled in the selection bar.
        openMoreSelectionSettings()
        compose.onNodeWithContentDescription("Close gap").performScrollTo().performClick()
        compose.onNodeWithText("Large").performClick()
        compose.closeToolPopup()
        compose.waitUntil(5_000) { app.inkloom.settings.AppSettingsStore(compose.activity).load().selectionCloseGapLevel == 3 }
        tapAt(pagePoint(view, .35f, .32f)); compose.waitForIdle()
        assertTrue("with Close gap only the inside", alphaAt(.35f, .32f) > 0 && alphaAt(.7f, .7f) == 0)
    }

    @Test fun strokeDialogCancelApplyColorUndoAndReopenKeepSelectionAndPixels() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .3f, .3f), pagePoint(view, .4f, .3f))
        compose.waitUntil(15_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 && !view.hasPendingPaintPublicationForMerge() }
        val source = view.activeRasterSnapshotForTest()!!
        val bounds = PixelRect(0, 0, source.logicalWidth, source.logicalHeight)
        val original = source.copyPremultipliedPixels(bounds)
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .2f), pagePoint(view, .5f, .5f))
        val selection = requireNotNull(view.selectionMaskSurfaceSnapshot())
        val maskBounds = PixelRect(0, 0, selection.logicalWidth, selection.logicalHeight)
        val originalMask = selection.copyAlpha(maskBounds)
        tap("Selection actions"); tap("Stroke selection…")
        compose.onNodeWithContentDescription("Stroke width").performTextReplacement("8")
        compose.onNodeWithContentDescription("Stroke width").performImeAction()
        SystemClock.sleep(350); compose.waitForIdle()
        tap("Stroke outside"); tap("Cancel stroke")
        org.junit.Assert.assertArrayEquals(original, view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds))
        org.junit.Assert.assertArrayEquals(originalMask, view.selectionMaskSurfaceSnapshot()!!.copyAlpha(maskBounds))
        tap("Selection actions"); tap("Stroke selection…")
        compose.onNodeWithContentDescription("Stroke width").performTextReplacement("8")
        compose.onNodeWithContentDescription("Stroke width").performImeAction()
        SystemClock.sleep(350); compose.waitForIdle()
        tap("Stroke outside"); tap("Stroke color")
        compose.onNodeWithContentDescription("Hex color").performScrollTo()
        compose.onNodeWithContentDescription("Hex color").performTextReplacement("#FF0000")
        compose.onNodeWithContentDescription("Hex color").performImeAction()
        SystemClock.sleep(350); compose.waitForIdle()
        tap("Apply color"); tap("Apply stroke")
        compose.waitUntil(20_000) {
            !view.selectionLayerTransferPending && !view.hasPendingPaintPublicationForMerge() &&
                view.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(original) == false
        }
        val outlined = view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds)
        assertTrue(outlined.any { it ushr 24 > 0 && (it ushr 16 and 255) > 0 && (it and 255) == 0 })
        org.junit.Assert.assertArrayEquals(originalMask, view.selectionMaskSurfaceSnapshot()!!.copyAlpha(maskBounds))
        tapAt(toolbarCenter("Undo"))
        compose.waitUntil(15_000) { view.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(original) == true }
        tapAt(toolbarCenter("Redo"))
        compose.waitUntil(15_000) { view.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(outlined) == true }
        tap("Exit selection tool"); tap("Gallery"); tap("Untitled Note")
        val reopened = canvas()
        compose.waitUntil(15_000) { reopened.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(outlined) == true }
    }

    @Test fun confirmingAStrokeColorDoesNotRefocusTheWidthFieldOrRaiseTheKeyboard() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .3f, .3f), pagePoint(view, .4f, .3f))
        compose.waitUntil(15_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 && !view.hasPendingPaintPublicationForMerge() }
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .2f), pagePoint(view, .5f, .5f))
        tap("Selection actions"); tap("Stroke selection…")
        fun keyboardShown() = instrumentation.uiAutomation.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        compose.onNodeWithContentDescription("Stroke width").performTextReplacement("8")
        compose.onNodeWithContentDescription("Stroke width").performImeAction()
        compose.waitUntil(5_000) { !keyboardShown() }; SystemClock.sleep(400); compose.waitForIdle()
        tap("Stroke color")
        compose.onNodeWithContentDescription("Hex color").performScrollTo()
        compose.onNodeWithContentDescription("Hex color").performTextReplacement("#FF0000")
        compose.onNodeWithContentDescription("Hex color").performImeAction()
        compose.waitUntil(5_000) { !keyboardShown() }; SystemClock.sleep(400); compose.waitForIdle()
        tap("Apply color")
        // The stroke dialog regains window focus here; it must not move focus into its text field,
        // which would raise the keyboard and move the dialog's buttons under the user's finger.
        SystemClock.sleep(1_000); compose.waitForIdle()
        compose.onNodeWithContentDescription("Stroke width").assert(SemanticsMatcher.expectValue(SemanticsProperties.Focused, false))
        assertFalse("closing the color picker must not raise the keyboard under the stroke dialog", keyboardShown())
        tap("Apply stroke")
        compose.waitUntil(20_000) { !view.selectionLayerTransferPending && compose.onAllNodesWithText("Apply stroke").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun outsideDeleteUsesActualMenuAndUndoAndReopenPreserveKeptContent() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .25f, .3f), pagePoint(view, .35f, .3f))
        stroke(pagePoint(view, .7f, .7f), pagePoint(view, .8f, .7f))
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .2f), pagePoint(view, .4f, .4f))
        compose.waitForIdle()
        compose.waitUntil(15_000) { !view.hasPendingPaintPublicationForMerge() }
        val before = requireNotNull(view.activeRasterSnapshotForTest())
        val bounds = PixelRect(0, 0, before.logicalWidth, before.logicalHeight)
        val beforePixels = before.copyPremultipliedPixels(bounds)
        val selection = requireNotNull(view.selectionMaskSurfaceSnapshot())
        var keptIndex = -1
        for (index in beforePixels.indices) {
            if (beforePixels[index] ushr 24 > (beforePixels.getOrNull(keptIndex) ?: 0) ushr 24 &&
                selection.alphaAt((index % before.logicalWidth) * selection.logicalWidth / before.logicalWidth,
                    (index / before.logicalWidth) * selection.logicalHeight / before.logicalHeight) == 255) keptIndex = index
        }
        assertTrue("The authored stroke has content inside the selection", keptIndex >= 0)
        val keptX = keptIndex % before.logicalWidth; val keptY = keptIndex / before.logicalWidth
        val kept = beforePixels[keptIndex]
        assertTrue("The authored stroke has opaque content inside the selection", kept ushr 24 > 0)
        val x = (before.logicalWidth * .75f).toInt(); val y = (before.logicalHeight * .7f).toInt()
        val outside = before.pixelAt(x, y)
        assertTrue(outside ushr 24 > 0)
        tap("Selection actions"); tap("Clear outside selection")
        compose.waitUntil(10_000) { view.activeRasterSnapshotForTest()?.pixelAt(x, y) == 0 }
        assertTrue(view.hasActiveSelection())
        tapAt(toolbarCenter("Undo")); compose.waitForIdle()
        compose.waitUntil(10_000) { view.activeRasterSnapshotForTest()?.pixelAt(x, y) == outside }
        tapAt(toolbarCenter("Redo")); compose.waitForIdle()
        compose.waitUntil(10_000) { view.activeRasterSnapshotForTest()?.pixelAt(x, y) == 0 }
        assertEquals("Clearing outside must preserve selected pixels", kept,
            view.activeRasterSnapshotForTest()!!.pixelAt(keptX, keptY))
        compose.waitUntil(15_000) { !view.hasPendingPaintPublicationForMerge() }
        val expected = view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds)
        tap("Exit selection tool")
        tap("Gallery")
        tap("Untitled Note")
        val reopened = canvas()
        // A newly bound canvas has a non-null empty placeholder before persisted tiles arrive.
        // Wait for the full pixel payload, rather than treating that placeholder as loaded content.
        try { compose.waitUntil(15_000) {
            reopened.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(expected) == true
        } } catch (failure: Throwable) {
            val actual = reopened.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)
            val differences = expected.indices.filter { actual?.getOrNull(it) != expected[it] }
            throw AssertionError("Reload differs at ${differences.size} pixels: " + differences.take(8).joinToString { "$it:${expected[it].toUInt().toString(16)}->${actual?.getOrNull(it)?.toUInt()?.toString(16)}" }, failure)
        }
        val saved = reopened.activeRasterSnapshotForTest()!!
        assertEquals(0, saved.pixelAt(x, y))
        assertEquals(kept, saved.pixelAt(keptX, keptY))
    }

    @Test fun lightFingerAndPenTapsKeepSelectionModesAndHighlightsInSync() {
        tap("New Note"); tap("Create"); tap("Selection")
        val view = canvas()
        val modes = listOf("New selection" to app.inkloom.settings.SelectionMode.REPLACE,
            "Intersect with selection" to app.inkloom.settings.SelectionMode.INTERSECT,
            "Add to selection" to app.inkloom.settings.SelectionMode.ADD)
        for (type in listOf(MotionEvent.TOOL_TYPE_FINGER, MotionEvent.TOOL_TYPE_STYLUS)) {
            repeat(3) {
                modes.forEach { (label, mode) ->
                    val point = center(label)
                    val time = SystemClock.uptimeMillis()
                    event(MotionEvent.ACTION_DOWN, point, time, type)
                    event(MotionEvent.ACTION_MOVE, point + Offset(3f, 2f), time, type)
                    event(MotionEvent.ACTION_UP, point + Offset(3f, 2f), time, type)
                    compose.waitForIdle()
                    assertEquals(mode, view.selectionMode)
                    compose.onNodeWithContentDescription(label).assertIsSelected()
                    modes.filter { it.first != label }.forEach { (other, _) ->
                        compose.onNodeWithContentDescription(other).assertIsNotSelected()
                    }
                }
                for ((label, mode) in listOf("Subtract from selection" to app.inkloom.settings.SelectionMode.SUBTRACT,
                    "Add to selection" to app.inkloom.settings.SelectionMode.ADD)) {
                    val point = center(label)
                    val time = SystemClock.uptimeMillis()
                    event(MotionEvent.ACTION_DOWN, point, time, type)
                    event(MotionEvent.ACTION_UP, point, time, type)
                    compose.waitForIdle()
                    assertEquals(mode, view.selectionMode)
                    compose.onNodeWithContentDescription(label).assertIsSelected()
                }
            }
        }
    }

    @Test fun changingModeCommitsUnclosedPolygonUsingItsPreviousOperation() {
        tap("New Note"); tap("Create"); tap("Selection"); tap("Rectangle selection")
        val view = canvas()
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .6f))
        tap("Lasso selection")
        useMultipleInputLasso()
        tap("Subtract from selection")
        listOf(.3f to .35f, .5f to .35f, .4f to .5f).forEach { (x, y) ->
            tapAt(pagePoint(view, x, y)); SystemClock.sleep(120)
        }
        tap("Add to selection")
        val mask = requireNotNull(view.selectionMaskSurfaceSnapshot())
        assertEquals("The previous Remove contour must cut a hole", 0,
            mask.alphaAt((mask.logicalWidth * .4f).toInt(), (mask.logicalHeight * .4f).toInt()))
        assertTrue("Existing selection outside the hole is preserved",
            mask.alphaAt((mask.logicalWidth * .25f).toInt(), (mask.logicalHeight * .4f).toInt()) > 0)
        assertEquals(app.inkloom.settings.SelectionMode.ADD, view.selectionMode)
        compose.onNodeWithContentDescription("Add to selection").assertIsSelected()
    }

    @Test fun stylusHoverThenLauncherXActuallyDeselects() = checkDeselect("Selection")

    @Test fun stylusHoverThenBottomXActuallyDeselects() = checkDeselect("Deselect and exit")

    private fun checkDeselect(button: String) {
        tap("New Note"); tap("Create")
        val view = canvas()
        assertEquals(app.inkloom.model.EditorTool.PEN, view.tool)
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .6f))
        compose.waitForIdle()
        assertTrue("Window drag must create a selection", view.hasActiveSelection())
        val target = center(button)
        hoverThenTap(target)
        compose.waitForIdle()
        org.junit.Assert.assertFalse("$button must cancel after pen hover", view.hasActiveSelection())
        val before = view.activeRasterSnapshotForTest()?.revision
        stroke(pagePoint(view, .2f, .8f), pagePoint(view, .6f, .8f))
        compose.waitUntil(10_000) { view.activeRasterSnapshotForTest()?.revision != before }
    }

    @Test fun selectionExitControlsStayFixedWhileModesScrollAndToolbarSelectionTogglesOff() {
        tap("New Note"); tap("Create")
        val view = canvas()
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .6f))
        compose.waitForIdle()
        assertTrue(view.hasActiveSelection())
        val confirm = center("Exit selection tool")
        val dismiss = center("Deselect and exit")
        // Scroll only the launcher's actions, leaving exit controls stationary.
        val mode = center("Invert")
        stroke(mode, Offset(mode.x - 180f, mode.y))
        compose.waitForIdle()
        assertEquals(confirm, center("Exit selection tool"))
        assertEquals(dismiss, center("Deselect and exit"))
        tap("Exit selection tool")
        assertEquals(EditorTool.PEN, view.tool)
        assertTrue("Commit and exit retains the selection for painting", view.hasActiveSelection())
        tapAt(toolbarCenter("Selection")); compose.waitForIdle()
        org.junit.Assert.assertFalse(view.hasActiveSelection())
        tap("Select"); assertEquals(EditorTool.SELECT, view.tool)
        // As in CSP, tapping the current tool again opens its pop-up; the launcher's check leaves the tool.
        tap("Select"); compose.openToolPopup(); assertEquals(EditorTool.SELECT, view.tool)
        compose.closeToolPopup(); tap("Exit selection tool"); assertEquals(EditorTool.PEN, view.tool)
    }

    @Test fun exitingQuickMaskRestoresDrawingToolAndRemovesItsEditingOverlay() {
        tap("New Note"); tap("Create")
        val view = canvas()
        tap("Selection"); tap("Selection actions"); tap("Quick mask")
        assertTrue(view.quickMaskActive)
        assertEquals(EditorTool.SELECT, view.tool)
        tap("Exit selection tool")
        assertEquals(EditorTool.PEN, view.tool)
        org.junit.Assert.assertFalse(view.quickMaskActive)
        tap("Selection"); tap("Selection actions"); tap("Quick mask")
        assertTrue(view.quickMaskActive)
        tap("Brushes")
        compose.waitForIdle()
        assertEquals(EditorTool.PEN, view.tool)
        org.junit.Assert.assertFalse(view.quickMaskActive)
    }

    @Test fun featherPreviewCancelApplyUndoAndDeselectUndoAreReversible() {
        tap("New Note"); tap("Create")
        val view = canvas()
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .5f))
        compose.waitForIdle()
        fun alpha(): ByteArray {
            val mask = requireNotNull(view.selectionMaskSurfaceSnapshot())
            return mask.copyAlpha(app.inkloom.engine.v5.surface.PixelRect(0, 0, mask.logicalWidth, mask.logicalHeight))
        }
        val original = alpha()
        fun preview() {
            tap("Feather")
            // The feather bar is a CSP value bar: a drag changes it, a tap types a value.
            val slider = center("Selection feather radius")
            fingerDrag(slider, slider + Offset(160f, 0f)); compose.waitForIdle()
            assertTrue(view.selectionFeatherPixels > 0f)
            assertTrue(!original.contentEquals(alpha()))
        }
        preview(); tap("Cancel feather")
        org.junit.Assert.assertArrayEquals(original, alpha())
        assertEquals(0f, view.selectionFeatherPixels, 0f)
        preview(); tap("Apply feather")
        val feathered = alpha()
        hoverThenTap(toolbarCenter("Undo")); compose.waitForIdle()
        org.junit.Assert.assertArrayEquals(original, alpha())
        hoverThenTap(toolbarCenter("Redo")); compose.waitForIdle()
        org.junit.Assert.assertArrayEquals(feathered, alpha())
        tap("Deselect and exit")
        org.junit.Assert.assertFalse(view.hasActiveSelection())
        hoverThenTap(toolbarCenter("Undo")); compose.waitForIdle()
        org.junit.Assert.assertArrayEquals(feathered, alpha())
    }

    @Test fun interpolationChoiceReachesCanvasAndSurvivesRestart() {
        tap("New Note"); tap("Create")
        val view = canvas()
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .6f))
        compose.waitForIdle()
        assertEquals(app.inkloom.engine.v5.tools.SelectionInterpolation.BILINEAR, view.selectionInterpolation)
        openMoreSelectionSettings()
        compose.onNodeWithContentDescription("Interpolation").performScrollTo().performClick()
        compose.onNodeWithText("Bicubic").performClick()
        compose.waitUntil(5_000) { view.selectionInterpolation == app.inkloom.engine.v5.tools.SelectionInterpolation.BICUBIC }
        compose.closeToolPopup()
        compose.activityRule.scenario.recreate(); compose.waitForIdle()
        assertEquals(app.inkloom.engine.v5.tools.SelectionInterpolation.BICUBIC, canvas().selectionInterpolation)
    }

    @Test fun selectedLayerContentMovesThroughWindowTransformControl() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .3f, .4f), pagePoint(view, .5f, .4f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .5f))
        compose.waitForIdle()
        val before = requireNotNull(view.selectionMaskSurfaceSnapshot()).nonZeroBounds()!!
        hoverThenTap(center("Transform selection"))
        val dragStarted = SystemClock.uptimeMillis()
        stroke(pagePoint(view, .4f, .4f), pagePoint(view, .4f, .6f))
        val dragMillis = SystemClock.uptimeMillis() - dragStarted
        println("Selection window: 24 move packets took $dragMillis ms")
        assertTrue("Selection drag blocked input for $dragMillis ms", dragMillis < 5_000L)
        compose.waitForIdle()
        val after = requireNotNull(view.selectionMaskSurfaceSnapshot()).nonZeroBounds()!!
        assertTrue("Selected content must follow a downward drag: $before -> $after", after.top > before.top + before.height / 2)
        val pixels = requireNotNull(view.activeRasterSnapshotForTest())
        val old = app.inkloom.engine.v5.surface.PixelRect((pixels.logicalWidth * .3f).toInt(), (pixels.logicalHeight * .38f).toInt(), (pixels.logicalWidth * .5f).toInt(), (pixels.logicalHeight * .42f).toInt())
        org.junit.Assert.assertTrue("The original ink must move away", pixels.copyPremultipliedPixels(old).all { it == 0 })
        val moved = app.inkloom.engine.v5.surface.PixelRect((pixels.logicalWidth * .3f).toInt(), (pixels.logicalHeight * .58f).toInt(), (pixels.logicalWidth * .5f).toInt(), (pixels.logicalHeight * .62f).toInt())
        org.junit.Assert.assertTrue("Moved ink must arrive in the destination", pixels.copyPremultipliedPixels(moved).any { it != 0 })
        val rendered = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        instrumentation.runOnMainSync { view.draw(android.graphics.Canvas(rendered)) }
        fun darkPixels(top: Float, bottom: Float): Int {
            var count = 0
            for (y in (view.height * top).toInt() until (view.height * bottom).toInt()) {
                for (x in (view.width * .3f).toInt() until (view.width * .5f).toInt()) {
                    if (android.graphics.Color.red(rendered.getPixel(x, y)) < 128) count++
                }
            }
            return count
        }
        try {
            assertEquals("Presented canvas must remove the original ink", 0, darkPixels(.38f, .42f))
            assertTrue("Presented canvas must show the moved ink", darkPixels(.58f, .62f) > 0)
        } finally { rendered.recycle() }

    }

    @Test fun oppositeCornerCancelAndWholeSessionUndoWorkThroughWindowControls() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .3f, .4f), pagePoint(view, .5f, .4f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        val initial = requireNotNull(view.activeRasterSnapshotForTest())
        val all = app.inkloom.engine.v5.surface.PixelRect(0, 0, initial.logicalWidth, initial.logicalHeight)
        val originalPixels = initial.copyPremultipliedPixels(all)
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .5f)); compose.waitForIdle()
        tap("Transform selection"); tap("Transform mode"); tap("Uniform")
        val start = requireNotNull(view.selectionTransformUiState).pose
        val corner = start.point(0f, 0f)
        val resizedAt = SystemClock.uptimeMillis()
        stroke(pagePoint(view, corner.first / initial.logicalWidth, corner.second / initial.logicalHeight), pagePoint(view, .1f, .2f))
        val resizeMillis = SystemClock.uptimeMillis() - resizedAt
        println("Selection resize: 24 move packets took $resizeMillis ms")
        assertTrue("Corner resize blocked input for $resizeMillis ms", resizeMillis < 5_000L)
        compose.waitForIdle()
        val resized = requireNotNull(view.selectionTransformUiState).pose
        assertEquals(start.width / start.height, resized.width / resized.height, .001f)
        assertEquals(start.point(1f, 1f).first, resized.point(1f, 1f).first, 1f)
        assertEquals(start.point(1f, 1f).second, resized.point(1f, 1f).second, 1f)
        assertTrue(resized.width > start.width + 20f)
        tap("Cancel transform")
        org.junit.Assert.assertArrayEquals(originalPixels, requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all))
        tap("Transform selection")
        // Outside the bounds still moves this selection; it cannot replace it with a new lasso.
        stroke(pagePoint(view, .75f, .4f), pagePoint(view, .8f, .4f))
        stroke(pagePoint(view, .8f, .6f), pagePoint(view, .8f, .7f))
        compose.waitForIdle()
        val moved = requireNotNull(view.selectionTransformUiState).pose
        assertEquals(start.width, moved.width, 1f)
        assertEquals(start.centerX + initial.logicalWidth * .05f, moved.centerX, 2f)
        assertEquals(start.centerY + initial.logicalHeight * .1f, moved.centerY, 2f)
        // Scale ratio and angle are typed in the Transform bar's fields, as CSP's Tool property.
        fun type(field: String, value: String) {
            compose.onNode(androidx.compose.ui.test.hasContentDescription(field) and hasSetTextAction()).performTextReplacement(value)
            compose.onNode(androidx.compose.ui.test.hasContentDescription(field) and hasSetTextAction()).performImeAction()
            compose.waitForIdle()
        }
        val unscaled = requireNotNull(view.selectionTransformUiState).original
        type("Width scale", String.format(java.util.Locale.ROOT, "%.4f", 480f / unscaled.width * 100f))
        type("Height scale", String.format(java.util.Locale.ROOT, "%.4f", 320f / unscaled.height * 100f))
        type("Rotation angle", "30")
        compose.waitUntil(5_000) { kotlin.math.abs((view.selectionTransformUiState?.pose?.angle ?: 0f) - 30f) < .01f }
        val numeric = requireNotNull(view.selectionTransformUiState).pose
        assertEquals(480f, numeric.width, .01f); assertEquals(320f, numeric.height, .01f)
        assertEquals(30f, numeric.angle, .01f)
        tap("Apply transform")
        val applied = requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all)
        org.junit.Assert.assertFalse(originalPixels.contentEquals(applied))
        hoverThenTap(toolbarCenter("Undo")); compose.waitForIdle()
        org.junit.Assert.assertArrayEquals(originalPixels, requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all))
        hoverThenTap(toolbarCenter("Redo")); compose.waitForIdle()
        org.junit.Assert.assertArrayEquals(applied, requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all))
        tap("Deselect and exit")
        org.junit.Assert.assertFalse(view.hasActiveSelection())
    }

    @Test fun perspectiveCornerThenAffineMoveCancelAndApplyUseTheSameOriginal() {
        tap("New Note"); tap("Create")
        val view=canvas()
        stroke(pagePoint(view,.3f,.4f),pagePoint(view,.5f,.4f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        val source=requireNotNull(view.activeRasterSnapshotForTest())
        val all=app.inkloom.engine.v5.surface.PixelRect(0,0,source.logicalWidth,source.logicalHeight)
        val pixels=source.copyPremultipliedPixels(all)
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view,.2f,.3f),pagePoint(view,.6f,.5f)); compose.waitForIdle()
        tap("Transform selection"); tap("Transform mode"); tap("Distort")
        val original=requireNotNull(view.selectionTransformUiState).pose
        val q=original.sourceCorners()
        stroke(pagePoint(view,q[0].first/source.logicalWidth,q[0].second/source.logicalHeight),pagePoint(view,.3f,.33f))
        compose.waitForIdle()
        val distorted=requireNotNull(view.selectionTransformUiState).pose
        assertTrue(distorted.corners != null)
        assertEquals(q.drop(1),distorted.corners!!.drop(1))
        assertTrue(!pixels.contentEquals(requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all)))
        tap("Transform mode"); tap("Uniform")
        stroke(pagePoint(view,.75f,.4f),pagePoint(view,.8f,.4f))
        compose.waitForIdle()
        val moved=requireNotNull(view.selectionTransformUiState).pose
        assertTrue(moved.corners != null)
        distorted.corners.zip(moved.corners!!).forEach { (a,b) -> assertEquals(a.first+source.logicalWidth*.05f,b.first,2f) }
        tap("Cancel transform")
        org.junit.Assert.assertArrayEquals(pixels,requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all))
        tap("Transform selection"); tap("Transform mode"); tap("Distort")
        stroke(pagePoint(view,q[0].first/source.logicalWidth,q[0].second/source.logicalHeight),pagePoint(view,.3f,.33f))
        tap("Transform selection")
        val after=requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all)
        assertTrue(!pixels.contentEquals(after))
        hoverThenTap(toolbarCenter("Undo")); compose.waitForIdle()
        org.junit.Assert.assertArrayEquals(pixels,requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all))
        hoverThenTap(toolbarCenter("Redo")); compose.waitForIdle()
        org.junit.Assert.assertArrayEquals(after,requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all))
    }

    @Test fun topTransformEntryStaysAvailableWhenDraftMovesOutsidePaper() {
        tap("New Note"); tap("Create")
        val view=canvas()
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view,.2f,.3f),pagePoint(view,.6f,.5f)); compose.waitForIdle()
        val original=requireNotNull(view.selectionMaskSurfaceSnapshot()).nonZeroBounds()
        tap("Transform selection")
        stroke(pagePoint(view,.75f,.1f),pagePoint(view,.75f,.95f)); compose.waitForIdle()
        org.junit.Assert.assertFalse(view.hasActiveSelection())
        assertTrue(view.selectionTransformUiState != null)
        assertTrue(center("Transform selection").x > 0f)
        tap("Cancel transform")
        assertEquals(original,requireNotNull(view.selectionMaskSurfaceSnapshot()).nonZeroBounds())
    }

    @Test fun pinchDuringTransformKeepsDraftAndBackCancelsBeforeDrawingAgain() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .3f, .4f), pagePoint(view, .5f, .4f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        val initial = requireNotNull(view.activeRasterSnapshotForTest())
        val all = app.inkloom.engine.v5.surface.PixelRect(0, 0, initial.logicalWidth, initial.logicalHeight)
        val before = initial.copyPremultipliedPixels(all)
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .5f)); compose.waitForIdle()
        tap("Transform selection")
        stroke(pagePoint(view, .4f, .4f), pagePoint(view, .4f, .5f))
        val draft = requireNotNull(view.selectionTransformUiState).pose
        val time = SystemClock.uptimeMillis()
        fun packet(action: Int, points: List<Offset>) {
            val motion = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, points.size,
                Array(points.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } },
                Array(points.size) { i -> MotionEvent.PointerCoords().apply { x = points[i].x; y = points[i].y; pressure = 1f; touchMajor = 8f } },
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(motion, true)) } finally { motion.recycle() }
            SystemClock.sleep(20)
        }
        val a = pagePoint(view, .35f, .6f); val b = pagePoint(view, .65f, .6f)
        val c = pagePoint(view, .2f, .6f); val d = pagePoint(view, .8f, .6f)
        packet(MotionEvent.ACTION_DOWN, listOf(a))
        packet(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(a, b))
        repeat(8) { i -> val t = (i + 1) / 8f; packet(MotionEvent.ACTION_MOVE, listOf(a + (c - a) * t, b + (d - b) * t)) }
        packet(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(c, d))
        packet(MotionEvent.ACTION_UP, listOf(c))
        compose.waitForIdle()
        assertTrue("Pinch must navigate", view.viewportScale > 1.1f)
        assertEquals(draft, requireNotNull(view.selectionTransformUiState).pose)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); compose.waitForIdle()
        org.junit.Assert.assertNull(view.selectionTransformUiState)
        org.junit.Assert.assertArrayEquals(before, requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(all))
        tap("Deselect and exit")
        val revision = requireNotNull(view.activeRasterSnapshotForTest()).revision
        stroke(pagePoint(view, .3f, .7f), pagePoint(view, .5f, .7f))
        compose.waitUntil(10_000) { view.activeRasterSnapshotForTest()?.revision != revision }
    }

    @Test fun transformDragAndKeyboardNudgeAfterZoomMoveExactPageDistances() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .3f, .4f), pagePoint(view, .5f, .4f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .5f)); compose.waitForIdle()
        tap("Transform selection")
        // Zoom in with a real pinch while the transform is open.
        val time = SystemClock.uptimeMillis()
        fun packet(action: Int, points: List<Offset>) {
            val motion = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, points.size,
                Array(points.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } },
                Array(points.size) { i -> MotionEvent.PointerCoords().apply { x = points[i].x; y = points[i].y; pressure = 1f; touchMajor = 8f } },
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(motion, true)) } finally { motion.recycle() }
            SystemClock.sleep(20)
        }
        val a = pagePoint(view, .4f, .75f); val b = pagePoint(view, .6f, .75f)
        val c = pagePoint(view, .3f, .75f); val d = pagePoint(view, .7f, .75f)
        packet(MotionEvent.ACTION_DOWN, listOf(a))
        packet(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(a, b))
        repeat(8) { i -> val t = (i + 1) / 8f; packet(MotionEvent.ACTION_MOVE, listOf(a + (c - a) * t, b + (d - b) * t)) }
        packet(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(c, d))
        packet(MotionEvent.ACTION_UP, listOf(c))
        compose.waitForIdle()
        assertTrue("pinch zoomed in", view.viewportScale > 1.2f)
        val raster = requireNotNull(view.activeRasterSnapshotForTest())
        val before = requireNotNull(view.selectionTransformUiState).pose
        // The viewport zoom is a Compose layer on the canvas host; map page points through it.
        fun zoomed(x: Float, y: Float): Offset {
            val point = pagePoint(view, x, y); val center = pagePoint(view, .5f, .5f); val scale = view.viewportScale
            return Offset(center.x + (point.x - center.x) * scale + view.viewportPanX, center.y + (point.y - center.y) * scale + view.viewportPanY)
        }
        stroke(zoomed(.4f, .4f), zoomed(.4f, .45f))
        compose.waitForIdle()
        val dragged = requireNotNull(view.selectionTransformUiState).pose
        assertEquals("a drag between page positions moves that page distance at any zoom",
            .05f * raster.logicalHeight, dragged.centerY - before.centerY, 3f)
        assertEquals(before.centerX, dragged.centerX, 3f)
        assertEquals("the drag does not resize", before.width, dragged.width, .5f)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT); compose.waitForIdle()
        assertEquals("arrow nudges 1 page pixel after zoom", dragged.centerX + 1f, view.selectionTransformUiState!!.pose.centerX, .001f)
        val shift = SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(shift, shift, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0, KeyEvent.META_SHIFT_ON))
        instrumentation.sendKeySync(KeyEvent(shift, shift + 1, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, 0, KeyEvent.META_SHIFT_ON))
        compose.waitForIdle()
        assertEquals("Shift+arrow nudges 10 page pixels", dragged.centerX + 11f, view.selectionTransformUiState!!.pose.centerX, .001f)
        tap("Apply transform")
        compose.waitUntil(10_000) { view.selectionTransformUiState == null }
    }

    private fun toolbarCenter(label: String): Offset {
        compose.waitForIdle()
        val bounds = mutableListOf<android.graphics.Rect>()
        fun visit(node: android.view.accessibility.AccessibilityNodeInfo?) {
            if (node == null) return
            if (node.contentDescription?.toString() == label) {
                bounds += android.graphics.Rect().also(node::getBoundsInScreen)
            }
            repeat(node.childCount) { visit(node.getChild(it)) }
        }
        visit(instrumentation.uiAutomation.rootInActiveWindow)
        val rect = bounds.minBy { it.top }
        return Offset(rect.exactCenterX(), rect.exactCenterY())
    }

    @Test fun mixedFreehandSegmentsCloseOnlyOnOriginOrAdd() {
        tap("New Note"); tap("Create")
        val view = canvas()
        tap("Selection"); tap("Lasso selection")
        // One pen-up closes a single-stroke lasso; segments that wait for the origin are Multiple input.
        useMultipleInputLasso()
        tapAt(pagePoint(view, .2f, .3f)); tapAt(pagePoint(view, .6f, .3f))
        stroke(pagePoint(view, .6f, .3f), pagePoint(view, .6f, .6f))
        compose.waitForIdle()
        org.junit.Assert.assertFalse(view.hasActiveSelection())
        tapAt(pagePoint(view, .2f, .6f)); tapAt(pagePoint(view, .2f, .3f))
        compose.waitForIdle()
        assertTrue(view.hasActiveSelection())
        tap("Deselect")
        org.junit.Assert.assertFalse(view.hasActiveSelection())
        tapAt(pagePoint(view, .3f, .3f)); tapAt(pagePoint(view, .7f, .3f)); tapAt(pagePoint(view, .5f, .5f))
        tap("Add to selection")
        assertTrue(view.hasActiveSelection())
        tap("Exit selection tool")
        assertNotEquals(EditorTool.SELECT, view.tool)
        assertTrue(view.hasActiveSelection())
        tap("Selection")
        org.junit.Assert.assertFalse(view.hasActiveSelection())
    }

    @Test fun savedSelectionReloadsAfterActivityRecreationAndClearIsUndoable() {
        tap("New Note"); tap("Create")
        var view = canvas()
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .6f))
        val original = view.selectionMaskSurfaceSnapshot()!!.nonZeroBounds()
        tap("Selection actions"); tap("Save & Load")
        val doneBeforeSave = center("Done")
        tap("Save current selection")
        center("Selection 1") // Wait for the new row, including its popup layout, to be visible.
        val doneAfterSave = center("Done")
        assertEquals("Saving must not move the footer under the user's finger", doneBeforeSave.y, doneAfterSave.y, 1f)
        tap("Done")
        tap("Deselect")
        org.junit.Assert.assertFalse(view.hasActiveSelection())
        tapAt(toolbarCenter("Undo")); compose.waitForIdle()
        assertEquals(original, view.selectionMaskSurfaceSnapshot()!!.nonZeroBounds())
        tap("Deselect")
        compose.activityRule.scenario.recreate(); compose.waitForIdle()
        view = canvas()
        if (view.tool != EditorTool.SELECT) tap("Selection")
        tap("Selection actions"); tap("Save & Load"); tap("Selection 1")
        compose.waitForIdle()
        assertEquals(original, view.selectionMaskSurfaceSnapshot()!!.nonZeroBounds())
    }

    @Test fun layerMenuSelectsPaintedContentAndTopButtonClearsIt() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .3f, .4f), pagePoint(view, .5f, .4f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        tap("Layers")
        tap("Layer actions Layer 1")
        tap("Select contents"); tap("Create selection")
        compose.waitUntil(5_000) { view.hasActiveSelection() }
        val mask = view.selectionMaskSurfaceSnapshot()!!
        assertTrue(mask.nonZeroBounds()!!.width < mask.logicalWidth * .3f)
        tap("Selection")
        org.junit.Assert.assertFalse(view.hasActiveSelection())
    }

    @Test fun layerContentsMenuCombinesDisjointLayersAndEmptyIntersectionUndoes() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .25f, .3f), pagePoint(view, .4f, .3f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        tap("Layers"); tap("Add layer"); tap("Close layers panel")
        stroke(pagePoint(view, .65f, .7f), pagePoint(view, .8f, .7f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        fun select(name: String, command: String) {
            tap("Layers"); tap("Layer actions $name"); tap("Select contents"); tap(command)
            compose.waitForIdle()
        }
        select("Layer 2", "Create selection")
        val second = view.selectionMaskSurfaceSnapshot()!!
        select("Layer 1", "Create selection")
        val first = view.selectionMaskSurfaceSnapshot()!!
        val area = app.inkloom.engine.v5.surface.PixelRect(0, 0, first.logicalWidth, first.logicalHeight)
        fun assertMask(expected: app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot) {
            org.junit.Assert.assertArrayEquals(expected.copyAlpha(area), view.selectionMaskSurfaceSnapshot()!!.copyAlpha(area))
        }
        select("Layer 2", "Add to selection")
        val both = app.inkloom.engine.v5.selection.SavedSelectionComposition.apply(first, second, app.inkloom.engine.v5.surface.MaskComposeMode.ADD)
        assertMask(both)
        select("Layer 2", "Subtract from selection")
        // Antialiased edges remain partially selected after subtracting their soft alpha.
        val subtracted = app.inkloom.engine.v5.selection.SavedSelectionComposition.apply(both, second, app.inkloom.engine.v5.surface.MaskComposeMode.SUBTRACT)
        assertMask(subtracted)
        select("Layer 2", "Intersect selection")
        val intersected = app.inkloom.engine.v5.selection.SavedSelectionComposition.apply(subtracted, second, app.inkloom.engine.v5.surface.MaskComposeMode.INTERSECT)
        assertMask(intersected)
        tap("Layers"); tap("Add layer"); tap("Close layers panel")
        select("Layer 3", "Intersect selection")
        org.junit.Assert.assertFalse(view.hasActiveSelection())
        tapAt(toolbarCenter("Undo")); compose.waitForIdle(); assertMask(intersected)
        tapAt(toolbarCenter("Redo")); compose.waitForIdle()
        org.junit.Assert.assertFalse(view.hasActiveSelection())
    }

    @Test fun folderAndMultipleLayerSelectionsIncludeAllChildrenAndExcludePaper() {
        tap("New Note"); tap("Create")
        val view = canvas()
        fun ink(y: Float) {
            stroke(pagePoint(view, .3f, y), pagePoint(view, .5f, y))
            compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        }
        ink(.25f)
        tap("Layers"); tap("Add layer group"); tap("Add layer"); tap("Close layers panel")
        ink(.5f)
        tap("Layers"); tap("Add layer"); tap("Close layers panel")
        ink(.75f)
        fun create(name: String) {
            tap("Layers"); tap("Layer actions $name"); tap("Select contents"); tap("Create selection")
            compose.waitForIdle()
        }
        create("Layer 2"); val first = view.selectionMaskSurfaceSnapshot()!!
        create("Layer 3"); val second = view.selectionMaskSurfaceSnapshot()!!
        create("Layer 1"); val outside = view.selectionMaskSurfaceSnapshot()!!
        create("Folder 1")
        val grouped = app.inkloom.engine.v5.selection.SavedSelectionComposition.apply(first, second, app.inkloom.engine.v5.surface.MaskComposeMode.ADD)
        val area = app.inkloom.engine.v5.surface.PixelRect(0, 0, first.logicalWidth, first.logicalHeight)
        org.junit.Assert.assertArrayEquals(grouped.copyAlpha(area), view.selectionMaskSurfaceSnapshot()!!.copyAlpha(area))
        tap("Layers"); tap("Secondary selection Layer 1")
        tap("Layer actions Folder 1"); tap("Select contents"); tap("Create selection"); compose.waitForIdle()
        val all = app.inkloom.engine.v5.selection.SavedSelectionComposition.apply(grouped, outside, app.inkloom.engine.v5.surface.MaskComposeMode.ADD)
        org.junit.Assert.assertArrayEquals(all.copyAlpha(area), view.selectionMaskSurfaceSnapshot()!!.copyAlpha(area))
        assertEquals(0, view.selectionMaskSurfaceSnapshot()!!.alphaAt(0, 0))
        tap("Layers"); tap("Select layer Layer 1"); tap("Add layer group")
        val previous = view.selectionMaskSurfaceSnapshot()!!
        tap("Layer actions Folder 2"); tap("Select contents"); tap("Create selection"); compose.waitForIdle()
        org.junit.Assert.assertFalse(view.hasActiveSelection())
        tapAt(toolbarCenter("Undo")); compose.waitForIdle()
        org.junit.Assert.assertArrayEquals(previous.copyAlpha(area), view.selectionMaskSurfaceSnapshot()!!.copyAlpha(area))
    }

    @Test fun copyAndCutPasteCreateNewLayersAtTheOriginalPositionAndUndoTogether() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view, .3f, .4f), pagePoint(view, .5f, .4f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        val sourceId = view.activeLayerId
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view, .2f, .3f), pagePoint(view, .6f, .5f))
        val source = view.activeRasterSnapshotForTest()!!
        fun pixels() = view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(
            app.inkloom.engine.v5.surface.PixelRect(0, 0, source.logicalWidth, source.logicalHeight))
        val original = pixels()
        tap("Copy to layer")
        compose.waitUntil(15_000) { !view.selectionLayerTransferPending && view.activeLayerId != sourceId }
        val targetId = view.activeLayerId
        org.junit.Assert.assertArrayEquals(original, pixels())
        tapAt(toolbarCenter("Undo")); compose.waitForIdle()
        assertEquals(sourceId, view.activeLayerId)
        org.junit.Assert.assertArrayEquals(original, pixels())
        tapAt(toolbarCenter("Redo")); compose.waitForIdle()
        assertEquals(targetId, view.activeLayerId)
        org.junit.Assert.assertArrayEquals(original, pixels())
        tapAt(toolbarCenter("Undo")); compose.waitForIdle()
        tap("Cut to layer")
        compose.waitUntil(15_000) { !view.selectionLayerTransferPending && view.activeLayerId != sourceId }
        assertNotEquals(targetId, view.activeLayerId)
        org.junit.Assert.assertArrayEquals(original, pixels())
        tapAt(toolbarCenter("Undo")); compose.waitForIdle()
        assertEquals(sourceId, view.activeLayerId)
        org.junit.Assert.assertArrayEquals(original, pixels())
    }

    @Test fun warpHandleDragNudgeSnappingCancelAndApplyCrossWindowDispatcher() {
        tap("New Note"); tap("Create")
        val view=canvas()
        stroke(pagePoint(view,.25f,.4f),pagePoint(view,.55f,.5f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0)>0 }
        val snapshot=view.activeRasterSnapshotForTest()!!
        val bounds=app.inkloom.engine.v5.surface.PixelRect(0,0,snapshot.logicalWidth,snapshot.logicalHeight)
        val original=snapshot.copyPremultipliedPixels(bounds)
        tap("Selection");tap("Rectangle selection")
        stroke(pagePoint(view,.2f,.3f),pagePoint(view,.6f,.6f))
        tap("Transform selection");tap("Transform mode"); tap("Warp")
        stroke(pagePoint(view,.2f+.4f/3,.4f),pagePoint(view,.2f+.4f/3+.035f,.43f))
        compose.waitForIdle()
        assertTrue(view.selectionTransformUiState!!.pose.mesh != null)
        assertTrue(!original.contentEquals(view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds)))
        tap("Cancel transform")
        org.junit.Assert.assertArrayEquals(original,view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds))
        tap("Transform selection")
        val start=view.selectionTransformUiState!!.pose.centerX
        instrumentation.runOnMainSync { view.nudgeSelection(1f, 0f) }
        assertEquals(start+1,view.selectionTransformUiState!!.pose.centerX,.001f)
        tap("Transform settings");tap("Snapping");tap("Magnetics")
        assertTrue(view.selectionTransformUiState!!.magnetics)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);compose.waitForIdle()
        tap("Apply transform")
        tapAt(toolbarCenter("Undo"));compose.waitForIdle()
        org.junit.Assert.assertArrayEquals(original,view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds))
    }

    @Test fun mixedImageAndPaintApplyUndoRedoAndReopenKeepEditableObjectAndPixels() {
        tap("New Note"); tap("Create")
        val view = canvas()
        stroke(pagePoint(view,.25f,.45f),pagePoint(view,.5f,.5f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0)>0 }
        lateinit var model: app.inkloom.ui.InkloomViewModel
        instrumentation.runOnMainSync { model=androidx.lifecycle.ViewModelProvider(compose.activity)[app.inkloom.ui.InkloomViewModel::class.java] }
        val documentId=model.state.value.selectedDocumentId!!
        val pageId=model.state.value.selectedPageId!!
        fun page()=model.state.value.documents.first { it.id==documentId }.pages.first { it.id==pageId }
        val png=compose.activity.cacheDir.resolve("mixed-window-image.png")
        android.graphics.Bitmap.createBitmap(80,40,android.graphics.Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.eraseColor(android.graphics.Color.BLUE)
            png.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle()
        }
        val image=model.assets.importPageImage(android.net.Uri.fromFile(png)).copy(x=.15f,y=.3f,width=.6f,height=.1f,layerId=view.activeLayerId)
        instrumentation.runOnMainSync { model.addElement(documentId,pageId,image) }
        compose.waitForIdle()
        val snapshot=view.activeRasterSnapshotForTest()!!
        val bounds=app.inkloom.engine.v5.surface.PixelRect(0,0,snapshot.logicalWidth,snapshot.logicalHeight)
        val original=snapshot.copyPremultipliedPixels(bounds)
        tap("Selection"); tap("Rectangle selection")
        stroke(pagePoint(view,.1f,.25f),pagePoint(view,.55f,.55f))
        tap("Transform selection")
        assertTrue(view.selectionTransformUiState!!.mixed)
        instrumentation.runOnMainSync { view.nudgeSelection(1f, 0f) }; tap("Cancel transform")
        assertEquals(listOf(image),page().elements)
        org.junit.Assert.assertArrayEquals(original,view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds))
        tap("Transform selection"); instrumentation.runOnMainSync { view.nudgeSelection(1f, 0f) }; tap("Apply transform")
        compose.waitUntil(20_000) { page().elements.any { it.id==image.id && it.x>image.x } }
        val movedImage=page().elements.single { it.id==image.id } as app.inkloom.document.PageElement.Image
        val applied=view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds)
        assertTrue(!original.contentEquals(applied))
        assertTrue(java.io.File(image.assetPath).isFile)
        tapAt(toolbarCenter("Undo")); compose.waitUntil(20_000) { page().elements.singleOrNull { it.id==image.id }==image }
        org.junit.Assert.assertArrayEquals(original,view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds))
        tapAt(toolbarCenter("Redo")); compose.waitUntil(20_000) { page().elements.singleOrNull { it.id==image.id }==movedImage }
        org.junit.Assert.assertArrayEquals(applied,view.activeRasterSnapshotForTest()!!.copyPremultipliedPixels(bounds))
        compose.activityRule.scenario.recreate(); compose.waitForIdle()
        val reopened=canvas()
        compose.waitUntil(20_000) { reopened.activeRasterSnapshotForTest()?.copyPremultipliedPixels(bounds)?.contentEquals(applied)==true }
        assertEquals(movedImage, page().elements.single { it.id==image.id })
        if(reopened.hasActiveSelection()) tapAt(toolbarCenter("Selection"))
        val beforeDraw=reopened.activeRasterSnapshotForTest()!!.revision
        stroke(pagePoint(reopened,.65f,.75f),pagePoint(reopened,.8f,.8f))
        compose.waitUntil(10_000) { reopened.activeRasterSnapshotForTest()!!.revision!=beforeDraw }
        png.delete()
    }

    private fun pagePoint(view: InkCanvasView, x: Float, y: Float): Offset {
        val point = floatArrayOf(x * view.width, y * view.height)
        instrumentation.runOnMainSync {
            android.graphics.Matrix().also { view.transformMatrixToGlobal(it); it.mapPoints(point) }
        }
        return Offset(point[0], point[1])
    }

    private fun hoverThenTap(point: Offset) {
        val time = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_HOVER_ENTER, point, time, MotionEvent.TOOL_TYPE_STYLUS)
        event(MotionEvent.ACTION_HOVER_MOVE, point, time, MotionEvent.TOOL_TYPE_STYLUS)
        SystemClock.sleep(180)
        event(MotionEvent.ACTION_DOWN, point, time, MotionEvent.TOOL_TYPE_STYLUS)
        event(MotionEvent.ACTION_UP, point, time, MotionEvent.TOOL_TYPE_STYLUS)
    }

    /** The selection tool's pop-up with every setting listed. */
    private fun openMoreSelectionSettings() {
        compose.openToolPopup()
        compose.onNodeWithTag(app.inkloom.ui.ToolSettingsMoreTag).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun useMultipleInputLasso() {
        openMoreSelectionSettings()
        compose.onNodeWithContentDescription("Lasso").performScrollTo().performClick()
        compose.onNodeWithText("Multiple input").performClick()
        compose.closeToolPopup()
        compose.waitUntil(5_000) { app.inkloom.settings.AppSettingsStore(compose.activity).load().lassoMultipleInput }
    }

    private fun fingerDrag(start: Offset, end: Offset) {
        val time = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, start, time, MotionEvent.TOOL_TYPE_FINGER)
        repeat(16) { index ->
            SystemClock.sleep(8)
            event(MotionEvent.ACTION_MOVE, start + (end - start) * ((index + 1) / 16f), time, MotionEvent.TOOL_TYPE_FINGER)
        }
        event(MotionEvent.ACTION_UP, end, time, MotionEvent.TOOL_TYPE_FINGER)
    }

    private fun tap(node: String) {
        if (node in SelectionSubtoolNames) { compose.pickSubtool(node); return }
        tapAt(center(node))
        compose.waitForIdle()
    }

    private fun center(label: String): Offset {
        compose.waitForIdle()
        var result: Offset? = null
        try { compose.waitUntil(5_000) {
            if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
            fun visit(node: android.view.accessibility.AccessibilityNodeInfo?) {
                if (node == null) return
                if (node.text?.toString() == label || node.contentDescription?.toString() == label) {
                    val rect = android.graphics.Rect()
                    node.getBoundsInScreen(rect)
                    result = Offset(rect.exactCenterX(), rect.exactCenterY())
                } else repeat(node.childCount) { visit(node.getChild(it)) }
            }
            visit(instrumentation.uiAutomation.rootInActiveWindow)
            result != null
        } } catch (failure: Throwable) {
            val labels = mutableListOf<String>()
            fun summarize(node: android.view.accessibility.AccessibilityNodeInfo?) {
                if (node == null) return
                (node.text ?: node.contentDescription)?.let { labels += it.toString() }
                repeat(node.childCount) { summarize(node.getChild(it)) }
            }
            summarize(instrumentation.uiAutomation.rootInActiveWindow)
            throw AssertionError("Missing $label. Active window: $labels", failure)
        }
        return requireNotNull(result)
    }

    private fun tapAt(point: Offset) {
        val time = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, point, time, MotionEvent.TOOL_TYPE_FINGER)
        event(MotionEvent.ACTION_UP, point, time, MotionEvent.TOOL_TYPE_FINGER)
    }

    private fun stroke(start: Offset, end: Offset) {
        val time = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, start, time, MotionEvent.TOOL_TYPE_STYLUS)
        repeat(24) { index ->
            SystemClock.sleep(8)
            val fraction = (index + 1) / 24f
            event(MotionEvent.ACTION_MOVE, start + (end - start) * fraction, time, MotionEvent.TOOL_TYPE_STYLUS)
        }
        event(MotionEvent.ACTION_UP, end, time, MotionEvent.TOOL_TYPE_STYLUS)
    }

    private fun event(action: Int, point: Offset, down: Long, type: Int) {
        val motion = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1,
            arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = type }),
            arrayOf(MotionEvent.PointerCoords().apply { x = point.x; y = point.y; pressure = if (action == MotionEvent.ACTION_UP) 0f else .7f; size = .01f }),
            0, 0, 1f, 1f, 0, 0,
            if (type == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { assertTrue("Window rejected input", instrumentation.uiAutomation.injectInputEvent(motion, true)) }
        finally { motion.recycle() }
    }

    private fun canvas(): InkCanvasView {
        var result: InkCanvasView? = null
        compose.waitUntil(5_000) {
            instrumentation.runOnMainSync {
                fun visit(view: View) {
                    if (view is InkCanvasView && view.isShown) result = view
                    else if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
                }
                visit(compose.activity.window.decorView)
            }
            result != null
        }
        return requireNotNull(result)
    }
}
