package app.inkloom

import android.graphics.BitmapFactory
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.inkloom.brushpresetv5.*
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.BrushSourceEditor
import app.inkloom.ui.BrushSourceRole
import app.inkloom.ui.BrushSourceWorkspace
import app.inkloom.ui.localizedLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** B11 and WP10: the thumbnail picker for tips and textures, with built-in originals, generated tips and icon edits. */
class BrushSourceLibraryWindowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val preset = BrushPresetV5(identity = PresetIdentity("source", "Source", family = BrushFamily.INK, renderBrushId = "source"), renderSeed = 1,
        tip = TipSettings(18f), deposition = DepositionSettings(), dynamics = DynamicsSettings(PressureMappings(), TiltMappings()))
    private val workspace by lazy { BrushSourceWorkspace(compose.activity) }

    private fun open(role: BrushSourceRole, start: BrushPresetV5 = preset, onApply: (BrushPresetV5) -> Unit) {
        compose.runOnUiThread { compose.activity.setContent { MaterialTheme {
            BrushSourceEditor(start, role, workspace, UiLanguage.ENGLISH, onDismiss = {}, onApply = { onApply(it); workspace.retain(it) })
        } } }
        compose.waitForIdle()
    }

    private fun edit(role: BrushSourceRole, start: BrushPresetV5 = preset, steps: () -> Unit): BrushPresetV5 {
        var applied: BrushPresetV5? = null
        open(role, start) { applied = it }
        steps()
        compose.onNodeWithText("Apply").performClick()
        compose.waitForIdle()
        workspace.close()
        return requireNotNull(applied)
    }

    /** Paper grain needs an image tip (the stamp renderer); start that case from a built-in tip. */
    private fun withImageTip() = BrushSourceWorkspace.replace(preset, BrushSourceRole.SHAPE, workspace.builtIn(BuiltInBrushSource.CHALK))

    private val busy = androidx.compose.ui.test.hasProgressBarRangeInfo(androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate)

    /** Taps a thumbnail or icon, waits for its background work to finish and fails with the editor's own message if it was refused. */
    private fun choose(label: String) {
        compose.onNodeWithContentDescription(label).performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(10_000) { compose.onAllNodes(busy).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        val refusal = compose.onAllNodes(hasText("Unsupported", substring = true) or hasText("Could not", substring = true)
            or hasText("empty", substring = true, ignoreCase = true)).fetchSemanticsNodes()
        assertTrue("$label was refused: ${refusal.map { node -> node.config.getOrElseNullable(SemanticsProperties.Text) { null } }}", refusal.isEmpty())
    }

    /** The built-in thumbnail matching the stored file is found off the main thread. */
    private fun awaitSelected(label: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes()
                .any { it.config.getOrElseNullable(SemanticsProperties.Selected) { null } == true }
        }
        compose.onNodeWithContentDescription(label).assertIsSelected()
    }

    @Test fun aBuiltInPaperTextureIsAppliedWithATilingCheck() {
        val start = withImageTip()
        val result = edit(BrushSourceRole.GRAIN, start) {
            choose("Canvas weave")
            awaitSelected("Canvas weave")
            compose.onNodeWithContentDescription("Tiling check").performScrollTo().assertExists()
            choose("Trim to content")
        }
        val path = requireNotNull(result.textureGrain).assetPath
        BitmapFactory.decodeFile(path).also { assertEquals(512, it.width); assertEquals(512, it.height); it.recycle() }
        File(path).delete(); result.tipTexture?.assetPath?.let { File(it).delete() }
    }

    @Test fun thePaperPickerListsOnlyGrainsAsThumbnailsNotChips() {
        open(BrushSourceRole.GRAIN, withImageTip()) {}
        BuiltInBrushSource.entries.forEach { source ->
            compose.onAllNodesWithContentDescription(source.english).assertCountEquals(if (source.grain) 1 else 0)
            compose.onAllNodesWithText(source.english).assertCountEquals(0)
        }
        BrushSourceEdits.generatedTips.forEach { compose.onAllNodesWithContentDescription(it.localizedLabel(UiLanguage.ENGLISH)).assertCountEquals(0) }
        compose.onNodeWithContentDescription("Blend repeating edges").assertExists()
        compose.onAllNodesWithContentDescription("Make square").assertCountEquals(0)
        workspace.close()
    }

    @Test fun aBuiltInTipCanBeTrimmedAndSquared() {
        val result = edit(BrushSourceRole.SHAPE) {
            compose.onNodeWithContentDescription("Round").assertIsSelected()
            choose("Bristles")
            awaitSelected("Bristles")
            compose.onNodeWithContentDescription("Round").assertIsNotSelected()
            choose("Trim to content")
            choose("Make square")
        }
        val path = result.tipTexture!!.assetPath!!
        BitmapFactory.decodeFile(path).also {
            assertEquals(it.width, it.height)
            assertTrue("trimmed below the 256 px original: ${it.width}", it.width < 256)
            it.recycle()
        }
        assertTrue(result.tipTexture!!.procedural.not())
        File(path).delete()
    }

    @Test fun aGeneratedTipReplacesAnImageTip() {
        val start = withImageTip()
        val image = start.tipTexture!!.assetPath!!
        val result = edit(BrushSourceRole.SHAPE, start) {
            choose("Flat square")
            compose.onNodeWithContentDescription("Flat square").assertIsSelected()
        }
        assertTrue(result.tipTexture!!.procedural)
        assertEquals(ProceduralTipKind.SQUARE, result.tipTexture!!.proceduralKind)
        assertTrue(result.tipTexture!!.assetPaths.isEmpty())
        File(image).delete()
    }

    @Test fun tipsAreAddedAsTilesAndReorderedInPlace() {
        val start = withImageTip()
        val chalk = start.tipTexture!!.assetPath!!
        val result = edit(BrushSourceRole.SHAPE, start) {
            choose("Add · Shape")
            choose("Splatter")
            compose.onNodeWithContentDescription("Shape 2").assertIsSelected()
            val actions = compose.onNodeWithContentDescription("Shape 2").fetchSemanticsNode().config[SemanticsActions.CustomActions]
            compose.runOnUiThread { actions.single { it.label == "Move left" }.action() }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Shape 1").assertIsSelected()
        }
        val paths = result.tipTexture!!.assetPaths
        assertEquals(2, paths.size)
        assertEquals("the moved tile leads", chalk, paths[1])
        assertEquals(paths.first(), result.tipTexture!!.assetPath)
        paths.forEach { File(it).delete() }
    }
}
