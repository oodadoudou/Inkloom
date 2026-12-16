package app.inkloom

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.inkloom.document.*
import app.inkloom.importer.*
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettingsStore
import app.inkloom.settings.QuickAccessItem
import app.inkloom.settings.withViewSnap
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.InkloomViewModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NotebookFavoriteWindowTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun resumeSecondPageAndWriteWithOneImportedFavoriteAcrossBooks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "Ink Test " + System.nanoTime()
        val source = context.cacheDir.resolve("$name.sut")
        val brush = try {
            SutBrushWriter.write(ImportedBrush(name = name, format = BrushFormat.SUT,
                compatibility = Compatibility.HIGH, sizeBytes = 0, report = emptyList(), defaultSize = 23f), source)
            BrushImportRepository(context, ProductionBrushRenderProbe(context)::probe)
                .import(Uri.fromFile(source)).getOrThrow()
        } finally { source.delete() }
        assertEquals(BrushFormat.SUT, brush.format)
        assertTrue(brush.toolBinding.isSupported)
        val library = BrushMetadataStore(context)
        library.save(library.load() + brush)
        // An older schema-5 notebook without kind, infinite or newer page fields.
        val id = java.util.UUID.randomUUID().toString()
        val suffix = id.take(6)
        val timestamp = System.currentTimeMillis() - 1
        val body = """{"id":"$id","title":"Notes A $suffix","updatedAt":$timestamp,"pages":[{"id":"$id-1"},{"id":"$id-2"}]}"""
        val crc = java.util.zip.CRC32().apply { update(body.encodeToByteArray()) }.value.toString(16).padStart(8, '0')
        context.filesDir.resolve("documents/$id.json").writeText(
            """{"format":"inkloom-document-v5","schemaVersion":5,"engineVersion":5,"document":$body,"checksum":"$crc"}""")
        val store = FileDocumentStore(context.filesDir)
        val a = requireNotNull(store.get(id))
        val b = InkDocument(title = "Notes B $suffix")
        store.save(b)
        val resume = NotebookResumeStore(context)
        resume.remember(a.id, a.pages.last().id)
        resume.opened(a)
        assertEquals(b.id, resume.latest(listOf(a.copy(archivedAt = 1), b))?.id)
        val prefs = context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE)
        prefs.edit().putString("language", "ENGLISH").commit()
        val storeSettings = AppSettingsStore(context)
        val originalViewSnap = storeSettings.load().viewSnap
        val fit = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("fitToNavigator")
        if (fit != null) storeSettings.save(storeSettings.load().withViewSnap { it.copy(fitToNavigator = fit.toBoolean()) })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun click(matcher: SemanticsMatcher) {
                try {
                    compose.waitUntil(20000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
                } catch (failure: Throwable) {
                    throw AssertionError("Missing ${matcher.description}", failure)
                }
                compose.onAllNodes(matcher).onFirst().performClick()
            }
            fun openCard(note: InkDocument) {
                val shelf = hasContentDescription("Notebook grid") or hasContentDescription("Notebook list")
                compose.waitUntil(15000) { compose.onAllNodes(shelf).fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(shelf).performScrollToKey(note.id)
                click(hasContentDescription("Notebook ${note.title}. Long press to move."))
            }
            fun page(id: String) {
                compose.waitForIdle()
                scenario.onActivity { assertEquals(id, ViewModelProvider(it)[InkloomViewModel::class.java].currentPage()?.id) }
            }
            fun canvas(): InkCanvasView {
                var canvas: InkCanvasView? = null
                scenario.onActivity { activity ->
                    fun find(view: View) {
                        if (view is InkCanvasView && view.isShown) canvas = view
                        else if (view is ViewGroup) repeat(view.childCount) { find(view.getChildAt(it)) }
                    }
                    find(activity.window.decorView)
                }
                return requireNotNull(canvas)
            }
            fun write(): InkCanvasView {
                click(hasText(brush.name) and hasClickAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected))
                compose.waitForIdle()
                val view = canvas()
                scenario.onActivity {
                    val down = SystemClock.uptimeMillis()
                    val pointer = MotionEvent.PointerProperties().apply { this.id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
                    for (step in 0..20) {
                        val point = MotionEvent.PointerCoords().apply {
                            x = view.width * (.3f + .02f * step); y = view.height * .5f; pressure = .7f
                        }
                        val action = when (step) { 0 -> MotionEvent.ACTION_DOWN; 20 -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
                        val event = MotionEvent.obtain(down, down + step * 8L, action, 1, arrayOf(pointer), arrayOf(point),
                            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                        try { view.onTouchEvent(event) } finally { event.recycle() }
                    }
                }
                // The diagnostic fingerprint is hashed off the UI thread after publication.
                compose.waitUntil(15000) { view.lastBrushExecutionFingerprint != null &&
                    !view.hasPendingPaintPublicationForMerge() &&
                    view.activeRasterSnapshotForTest()?.tileInfo?.any { it.nonTransparentPixelCount > 0 } == true }
                assertEquals(brush.id, view.lastBrushExecutionFingerprint?.presetId)
                assertTrue(QuickAccessItem.brush(brush.id) in AppSettingsStore(context).load().quickAccess.shown.items)
                return view
            }
            fun switchAndCheck(view: InkCanvasView) {
                val layer = view.activeLayerId
                val initial = view.viewportScale
                scenario.onActivity {
                    view.onViewportScale(3f, view.width / 2f, view.height / 2f)
                    view.onViewportPan(63f, -41f)
                }
                compose.waitForIdle()
                val viewport = view.viewportState()
                assertTrue(viewport.scale > initial && viewport.panX != 0f && viewport.panY != 0f)
                val width = view.width
                val height = view.height
                val pixels = requireNotNull(view.activeRasterSnapshotForTest()).tileInfo
                for (target in listOf("professional", "simple")) {
                    click(hasContentDescription("Switch to $target"))
                    page(a.pages.last().id)
                    assertSame(view, canvas())
                    assertEquals(layer, view.activeLayerId)
                    assertEquals(viewport, view.viewportState())
                    assertEquals(width, view.width)
                    assertEquals(height, view.height)
                    assertEquals(pixels, view.activeRasterSnapshotForTest()?.tileInfo)
                    assertEquals(brush.id, AppSettingsStore(context).load().persistentBrushPresetId)
                    // The professional palette also displays the selected preset.
                    compose.onNode(hasText(brush.name) and isSelected() and
                        !hasContentDescription("Brush preset ${brush.name}")).assertExists()
                    assertEquals(target == "professional", !AppSettingsStore(context).load().showToolbar)
                }
                scenario.onActivity { view.undo() }
                compose.waitUntil(10000) { view.activeRasterSnapshotForTest()?.tileCount == 0 }
                scenario.onActivity { view.redo() }
                compose.waitUntil(10000) { view.activeRasterSnapshotForTest()?.tileCount == pixels.size &&
                    !view.hasPendingPaintPublicationForMerge() }
            }
            click(hasText("New Note"))
            compose.onNodeWithText("Create").assertExists()
            compose.onNode(hasText("Canvas") and hasAnyAncestor(isDialog())).assertDoesNotExist()
            click(hasText("Cancel") and hasAnyAncestor(isDialog()))
            click(hasText("Continue · Notes A $suffix"))
            click(hasText("Favorite brushes") or hasContentDescription("Favorite brushes"))
            compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput(brush.name)
            click(hasText(brush.name) and hasAnyAncestor(isDialog()) and !hasSetTextAction())
            compose.waitForIdle()
            assertTrue("Favorite saved", QuickAccessItem.brush(brush.id) in AppSettingsStore(context).load().quickAccess.shown.items)
            page(a.pages.last().id)
            if (compose.onAllNodesWithContentDescription("Switch to simple").fetchSemanticsNodes().isNotEmpty()) {
                click(hasContentDescription("Switch to simple"))
            }
            switchAndCheck(write())
            click(hasContentDescription("Gallery"))
            openCard(b)
            write()
            page(b.pages.first().id)
            click(hasContentDescription("Gallery"))
            compose.onNodeWithText("Continue · Notes B $suffix").assertExists()
            openCard(a)
            compose.waitUntil(20000) { compose.onAllNodesWithContentDescription("Favorite brushes").fetchSemanticsNodes().isNotEmpty() }
            page(a.pages.last().id)
            val reopened = canvas()
            compose.waitUntil(10000) {
                reopened.activeRasterSnapshotForTest()?.tileInfo?.any { it.nonTransparentPixelCount > 0 } == true
            }
            assertEquals(a.id, NotebookResumeStore(context).latest(listOf(a, b))?.id)
            click(hasContentDescription("Gallery"))
            click(hasText("Idea canvas", substring = true))
            compose.waitUntil(20000) { compose.onAllNodesWithContentDescription("Gallery").fetchSemanticsNodes().isNotEmpty() }
            scenario.onActivity { assertTrue(ViewModelProvider(it)[InkloomViewModel::class.java].currentPage()?.infinite == true) }
            click(hasContentDescription("Gallery"))
            compose.onNodeWithText("Continue · Notes A $suffix").assertExists()
            click(hasText("More creations") or hasContentDescription("More creations"))
            compose.onNode(hasText("Canvas") and hasAnyAncestor(isDialog())).assertExists()
            click(hasText("Cancel") and hasAnyAncestor(isDialog()))
            click(hasText("New Note"))
            click(hasText("Create") and hasAnyAncestor(isDialog()))
            write()
            scenario.onActivity {
                val note = requireNotNull(ViewModelProvider(it)[InkloomViewModel::class.java].currentDocument())
                assertEquals(DocumentKind.NOTEBOOK, note.kind)
                assertFalse(note.pages.first().infinite)
            }
        }
        if (fit != null) storeSettings.save(storeSettings.load().copy(viewSnap = originalViewSnap))
    }
}
