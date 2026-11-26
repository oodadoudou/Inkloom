package app.inkloom

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.DocumentKind
import app.inkloom.document.DocumentKinds
import app.inkloom.document.FileDocumentStore
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.InkViewportTouchProxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/** A pixel file: its raster is its own size, strokes set whole opaque pixels, and the page shows them hard. */
class PixelModeWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val fixture = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("brush_preset_sizes", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false).commit()
            resetNotebookTestLibrary(context)
            FileDocumentStore(context.filesDir).save(DocumentKinds.picture("Sprite", DocumentKind.PIXEL, 32, 32, 0xFFFFFFFF)
                .copy(id = "pixel-fixture", updatedAt = 99_000))
            base.evaluate()
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture).around(compose)

    private fun canvas(): InkCanvasView {
        var found: InkCanvasView? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            fun walk(view: android.view.View) {
                if (view is InkViewportTouchProxy && view.isShown) view.target?.let { found = it }
                else if (view is InkCanvasView && view.isShown && found == null) found = view
                else if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
            walk(compose.activity.window.decorView)
        }
        return requireNotNull(found)
    }

    private fun stylus(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float, elapsed: Long) {
            val event = MotionEvent.obtain(downTime, downTime + elapsed, action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }),
                arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .7f; size = .04f }),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, fromX, fromY, 0)
        (1..8).forEach { step -> send(MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * step / 8f, fromY + (toY - fromY) * step / 8f, step * 12L) }
        send(MotionEvent.ACTION_UP, toX, toY, 120)
    }

    @Test fun strokesOnAPixelFileAreWholeOpaquePixels() {
        compose.onNodeWithContentDescription("Notebook Sprite. Long press to move.").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("px", substring = true).fetchSemanticsNodes().isNotEmpty() }
        SystemClock.sleep(600)
        val view = canvas()
        val location = IntArray(2)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.getLocationOnScreen(location) }
        // Across the middle row of the 32 × 32 picture.
        val y = location[1] + view.height * .5f
        stylus(location[0] + view.width * .2f, y, location[0] + view.width * .8f, y)
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        view.awaitV5StrokeWorkerIdleForTest()
        SystemClock.sleep(300)
        val snapshot = requireNotNull(view.activeRasterSnapshotForTest())
        assertEquals("The raster is the picture's own size", 32, snapshot.logicalWidth)
        val pixels = snapshot.copyPremultipliedPixels(PixelRect(0, 0, 32, 32))
        val alphas = pixels.map { it ushr 24 }.toSet()
        assertTrue("Only empty or opaque pixels, never soft ones: $alphas", alphas.all { it == 0 || it == 255 })
        assertTrue("The stroke painted pixels", 255 in alphas)
    }

    private fun sizeText(): String = compose.onNodeWithContentDescription("Size").fetchSemanticsNode()
        .config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current.toString()

    @Test fun pixelFilesKeepTheirOwnBrushSizes() {
        compose.onNodeWithContentDescription("Notebook Sprite. Long press to move.").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Size").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("A pixel file starts at one pixel", "1.0", sizeText())
        compose.onNodeWithContentDescription("Size 8 px").performClick()
        assertEquals("8.0", sizeText())
        compose.onNodeWithContentDescription("Gallery").performClick()
        compose.onNodeWithContentDescription("Notebook Distributed Systems. Long press to move.").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Size").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("The same brush in a drawing keeps its own size", sizeText() != "8.0")
        compose.onNodeWithContentDescription("Gallery").performClick()
        compose.onNodeWithContentDescription("Notebook Sprite. Long press to move.").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Size").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("And the pixel file remembers its own", "8.0", sizeText())
    }

    @Test fun theBucketFillsExactlyTheMatchingPixels() {
        compose.onNodeWithContentDescription("Notebook Sprite. Long press to move.").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Size").fetchSemanticsNodes().isNotEmpty() }
        SystemClock.sleep(600)
        val view = canvas()
        val location = IntArray(2)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.getLocationOnScreen(location) }
        // A one-pixel wall across the whole picture, through row 16.
        val y = location[1] + view.height * (16.5f / 32f)
        val cell = view.width / 32f
        stylus(location[0] + cell * .5f, y, location[0] + view.width - cell * .5f, y)
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        view.awaitV5StrokeWorkerIdleForTest()
        compose.onNodeWithContentDescription("Paint bucket").performClick()
        SystemClock.sleep(300)
        val topX = location[0] + view.width * .5f
        val topY = location[1] + view.height * .2f
        stylus(topX, topY, topX, topY)
        compose.waitUntil(10_000) {
            view.activeRasterSnapshotForTest()?.copyPremultipliedPixels(PixelRect(0, 0, 32, 32))?.get(4 * 32 + 16)?.ushr(24) != 0
        }
        SystemClock.sleep(300)
        val pixels = requireNotNull(view.activeRasterSnapshotForTest()).copyPremultipliedPixels(PixelRect(0, 0, 32, 32))
        val alphas = pixels.map { it ushr 24 }
        assertTrue("Only empty or opaque pixels: ${alphas.toSet()}", alphas.all { it == 0 || it == 255 })
        assertTrue("Every pixel above the wall is filled", (0 until 16 * 32).all { alphas[it] == 255 })
        assertTrue("Nothing below the wall", (17 * 32 until 32 * 32).all { alphas[it] == 0 })
    }
}
