package app.inkloom

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.inkloom.document.ImageTiling
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerGenerator
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LineToneSettings
import app.inkloom.document.Material
import app.inkloom.document.MaterialKind
import app.inkloom.settings.RasterFilterPreset
import app.inkloom.settings.UiLanguage
import app.inkloom.engine.v5.tools.RasterImageFilter
import app.inkloom.ui.GeneratedLayerDialog
import app.inkloom.ui.LayerPropertyDialog
import app.inkloom.ui.LineToneDialog
import app.inkloom.document.MaterialShelf
import app.inkloom.ui.MaterialFolderActions
import app.inkloom.ui.MaterialItemActions
import app.inkloom.ui.MaterialLibraryActions
import app.inkloom.ui.MaterialRegistration
import app.inkloom.ui.MaterialsDialog
import app.inkloom.ui.RasterFilterDialog
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** LT conversion, image material layers, texture overlay and Extract lines in their windows. */
class LineToneAndMaterialWindowTest {
    @get:Rule val compose = createComposeRule()

    private fun choose(field: String, option: String) {
        compose.onNodeWithContentDescription(field).performScrollTo().performClick()
        compose.onNodeWithText(option).performClick()
        compose.waitForIdle()
    }

    @Test fun ltConversionReturnsTheChosenSourceAndToneLevels() {
        var applied: LineToneSettings? = null
        compose.setContent { LineToneDialog(busy = false, onDismiss = {}, onApply = { applied = it }) }
        compose.onNodeWithText("LT conversion").assertIsDisplayed()
        compose.onNodeWithContentDescription("Edge").assertExists()
        compose.onNodeWithContentDescription("Frequency").assertExists()
        choose("Source", "Visible image")
        choose("Tones", "3")
        compose.onNodeWithText("Convert").performClick()
        compose.waitForIdle()
        assertEquals(true, applied?.visibleImage)
        assertEquals(3, applied?.toneLevels)
    }

    @Test fun turningTonesOffHidesTheScreenSettings() {
        compose.setContent { LineToneDialog(busy = false, onDismiss = {}, onApply = {}) }
        choose("Tones", "Off")
        compose.onNodeWithContentDescription("Frequency").assertDoesNotExist()
    }

    @Test fun imageMaterialSettingsShowTilingOptionsOnlyWhenTiled() {
        var applied: LayerGenerator? = null
        val initial = LayerGenerator.ImageMaterial("/a.png", 100, 50)
        compose.setContent { GeneratedLayerDialog(initial, editing = true, UiLanguage.ENGLISH, busy = false, onDismiss = {}) { applied = it } }
        compose.onNodeWithText("Image material").assertIsDisplayed()
        compose.onNodeWithText("Mirror").assertDoesNotExist()
        choose("Tiling", "Both")
        compose.onNodeWithText("Mirror").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Offset X").assertExists()
        compose.onNodeWithText("Apply").performClick()
        compose.waitForIdle()
        val material = applied as LayerGenerator.ImageMaterial
        assertEquals(ImageTiling.BOTH, material.tiling)
        assertTrue(material.mirror)
    }

    @Test fun textureOverlayAndMonochromeSettingsAreLayerProperties() {
        var applied: LayerPropertyEffects? = null
        compose.setContent { LayerPropertyDialog(LayerPropertyEffects(), null, 0, 0, onDismiss = {}) { effects, _ -> applied = effects } }
        compose.onNodeWithText("Texture overlay").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Strength").assertExists()
        // The first Mono is Expression color; Display decrease color has its own below.
        compose.onAllNodesWithText("Mono")[0].performScrollTo().performClick()
        compose.onNodeWithText("White").performScrollTo().performClick()
        compose.onNodeWithText("Apply").performClick()
        compose.waitForIdle()
        assertEquals(1f, applied?.texture?.strength)
        assertEquals(LayerExpressionMode.MONOCHROME, applied?.expression?.mode)
        assertEquals(false, applied?.expression?.showWhite)
    }

    @Test fun foldersGetNoTextureOverlay() {
        compose.setContent { LayerPropertyDialog(LayerPropertyEffects(), null, 0, 0, onDismiss = {}, allowTexture = false) { _, _ -> } }
        compose.onNodeWithText("Texture overlay").assertDoesNotExist()
    }

    @Test fun imageMaterialsCanBePlacedAsMaterialLayers() {
        var placed: Material? = null
        val material = Material(name = "Fabric", kind = MaterialKind.IMAGE, imageAssetPath = "/missing.png", imageWidth = 10, imageHeight = 10)
        compose.setContent {
            MaterialsDialog(MaterialShelf(listOf(material), emptyList()), UiLanguage.ENGLISH, busy = false, message = null,
                MaterialRegistration(onLayer = {}, onPage = {}),
                MaterialLibraryActions(MaterialItemActions(onPlace = {}, onUpdate = {}, onExport = {}, onDelete = {}, onPlaceLayer = { placed = it }),
                    MaterialFolderActions({ _, _ -> }, { _, _ -> }, {}), onImport = { _, _ -> }, onExportAll = { _, _ -> }), onDismiss = {})
        }
        compose.onNodeWithContentDescription("Fabric").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Material layer").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Material layer").performClick()
        compose.waitForIdle()
        assertEquals(material, placed)
    }

    @Test fun extractLinesIsAFilterWithLineSettings() {
        var applied: RasterImageFilter.Effect? = null
        compose.setContent {
            RasterFilterDialog(drawingColor = 0xFF000000.toInt(), presets = emptyList(), onPresets = {}, compositePreview = null,
                copyBusy = false, onPreview = { _, _ -> }, onApply = { effect, _ -> applied = effect }, onCancel = {},
                initialKind = RasterFilterPreset.EXTRACT_LINES_KIND)
        }
        compose.onNodeWithText("Extract lines").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove noise").assertExists()
        compose.onNodeWithText("Apply").performClick()
        compose.waitForIdle()
        assertTrue(applied is RasterImageFilter.Effect.ExtractLines)
    }
}
