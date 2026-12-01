package app.inkloom.document

import androidx.compose.ui.input.key.Key
import app.inkloom.ui.CelMotionKeys
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationLightTableTest {
    private fun layers(table: LightTable, skin: OnionSkin? = null, folderVisible: Boolean = true, extra: List<InkLayer> = emptyList()): List<InkLayer> {
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER, visible = folderVisible)
        val cels = (0 until 4).map { InkLayer(id = "c$it", name = "Cel $it", parentId = "f", visible = it == 2, opacity = if (it == 0) .5f else 1f) }
        val animation = AnimationFolder(cels = cels.map { AnimationCel(it.id) }, current = "c2", onionSkin = skin, lightTable = table)
        return listOf(folder.copy(animation = animation)) + cels + extra
    }

    private fun shownIds(layers: List<InkLayer>) = AnimationLightTable.shown(layers).map { it.layer.layerId }

    @Test fun oldFilesKeepTheirPinsOnTheGeneralLightTableAndTheOnionColours() {
        val folder = Json.decodeFromString(AnimationFolder.serializer(),
            """{"frameRate":8,"cels":[{"layerId":"a"},{"layerId":"b"}],"current":"b","onionSkin":{"before":2,"after":1,"opacity":0.5},"lightTable":{"layerIds":["a"],"opacity":0.6}}""")
        assertEquals(listOf("a"), folder.lightTable.generalLayers.map { it.layerId })
        assertEquals(.6f, folder.lightTable.generalLayers.single().opacity, 0f)
        assertEquals(AnimationColorMode.MONOCHROME, folder.onionSkin!!.colorMode)
        assertEquals(AnimationOnionSkin.PREVIOUS_ARGB, folder.onionSkin!!.previousArgb)
        val saved = folder.copy(lightTable = folder.lightTable.normalized().copy(perCel = mapOf("b" to listOf(LightTableLayer(id = "x", layerId = "a", rotation = 30f)))))
        assertEquals(saved, Json.decodeFromString(AnimationFolder.serializer(), Json.encodeToString(AnimationFolder.serializer(), saved)))
    }

    @Test fun theCelsOwnLightTableShowsWhileItIsDrawnAndTheGeneralOneAlways() {
        val table = LightTable(general = listOf(LightTableLayer(id = "g", layerId = "c0")),
            perCel = mapOf("c2" to listOf(LightTableLayer(id = "own", layerId = "c3")), "c1" to listOf(LightTableLayer(id = "other", layerId = "c1"))))
        assertEquals(listOf("c3", "c0"), shownIds(layers(table)))
        assertEquals(listOf("c0"), shownIds(layers(table.copy(showCelSpecific = false))))
        assertEquals(listOf("c3"), shownIds(layers(table.copy(showGeneral = false))))
        assertTrue(shownIds(layers(table.copy(shown = false))).isEmpty())
        assertTrue(shownIds(layers(table, folderVisible = false)).isEmpty())
    }

    @Test fun registeringGoesToTheCelsOwnLightTableOrTheGeneralOneAndDeregisteringKeepsTheLayer() {
        val page = InkPage(id = "p", title = "P", width = 100f, height = 100f, layers = layers(LightTable()))
        val registered = AnimationLightTable.register(page, "f", "c2", listOf("c0", "c2"))
        val table = registered.layers.first { it.id == "f" }.animation!!.lightTable
        assertEquals(listOf("c0"), table.perCel.getValue("c2").map { it.layerId })
        val general = AnimationLightTable.register(page, "f", null, listOf("c1")).layers.first { it.id == "f" }.animation!!.lightTable
        assertEquals(listOf("c1"), general.general.map { it.layerId })
        val entry = table.perCel.getValue("c2").single()
        val cleared = AnimationLightTable.deregister(registered, "f", entry.id)
        assertTrue(cleared.layers.first { it.id == "f" }.animation!!.lightTable.perCel.isEmpty())
        assertTrue(cleared.layers.any { it.id == "c0" })
    }

    @Test fun otherLayersShowOnlyWhenHiddenInAShownFolder() {
        val extra = listOf(
            InkLayer(id = "layout", name = "Layout", visible = false),
            InkLayer(id = "shown", name = "Shown"),
            InkLayer(id = "box", name = "Box", role = LayerRole.FOLDER, visible = false),
            InkLayer(id = "boxed", name = "Boxed", parentId = "box", visible = false),
            InkLayer(id = "adjust", name = "Adjust", role = LayerRole.ADJUSTMENT, visible = false),
        )
        assertEquals(listOf("layout"), shownIds(layers(LightTable(listOf("layout", "shown", "boxed", "adjust", "box")), extra = extra)))
    }

    @Test fun aCelOnTheLightTableDoesNotShowAsOnionSkin() {
        val onion = AnimationOnionSkin.cels(layers(LightTable(listOf("c3")), skin = OnionSkin(before = 1, after = 1)))
        assertEquals(setOf("c1"), onion.keys)
    }

    @Test fun pinningTogglesAndPlacingAMaterialKeepsThePins() {
        val page = InkPage(id = "p", title = "P", width = 100f, height = 100f, layers = layers(LightTable()))
        val pinned = AnimationLightTable.toggle(page, "f", "c1")
        assertEquals(listOf("c1"), pinned.layers.first { it.id == "f" }.animation!!.lightTable.generalLayers.map { it.layerId })
        assertTrue(AnimationLightTable.toggle(pinned, "f", "c1").layers.first { it.id == "f" }.animation!!.lightTable.generalLayers.isEmpty())
        val placed = AnimationEdits.place(InkPage(id = "q", title = "Q", width = 100f, height = 100f), AnimationEdits.subtree(pinned, "f"))
        val pin = placed.layers.first { it.animation != null }.animation!!.lightTable.generalLayers.single().layerId
        assertEquals("Cel 1", placed.layers.first { it.id == pin }.name)
    }

    @Test fun onionSkinColourModesAndOpacitySteps() {
        val mono = AnimationOnionSkin.cels(layers(LightTable(), skin = OnionSkin(previousArgb = 0xffcc3344L, nextArgb = 0x00112233L)))
        assertEquals(LayerColorReplacement(0xffcc3344L, 0xffffffffL), mono.getValue("c1").tint)
        // A colour without alpha still tints fully.
        assertEquals(LayerColorReplacement(0xff112233L, 0xffffffffL), mono.getValue("c3").tint)
        val color = AnimationOnionSkin.cels(layers(LightTable(), skin = OnionSkin(colorMode = AnimationColorMode.COLOR)))
        assertNull(color.getValue("c1").tint)
        val half = AnimationOnionSkin.cels(layers(LightTable(), skin = OnionSkin(colorMode = AnimationColorMode.HALF_COLOR)))
        assertEquals(.5f, half.getValue("c1").tint!!.strength, 0f)
        // Specify opacity level: the nearest at Start, each further one Step less.
        val skin = OnionSkin(before = 3, opacity = .6f, specifyOpacity = true, step = .2f)
        assertEquals(listOf(.6f, .4f, .2f), (1..3).map { skin.opacityAt(it, 3) }.map { Math.round(it * 100) / 100f })
    }

    @Test fun halfColorKeepsHalfTheCelsOwnColour() {
        val red = 0xffff0000.toInt()
        val half = app.inkloom.engine.v5.composite.PixelLayerColor.replaceRgba8(red, AnimationOnionSkin.tint(0xff0000ffL).copy(strength = .5f))
        val mono = app.inkloom.engine.v5.composite.PixelLayerColor.replaceRgba8(red, AnimationOnionSkin.tint(0xff0000ffL))
        assertTrue("half keeps red", (half ushr 16 and 255) > 100)
        assertTrue("monochrome loses it", (mono ushr 16 and 255) < (half ushr 16 and 255))
    }

    @Test fun keysShowCelsFromTheBottomAndStepThroughThem() {
        val cels = listOf("a", "b", "c")
        assertEquals("b", CelMotionKeys.celFor(Key.Two, cels, "a"))
        assertEquals("c", CelMotionKeys.celFor(Key.F3, cels, "a"))
        assertEquals("b", CelMotionKeys.celFor(Key.DirectionUp, cels, "a"))
        assertEquals("c", CelMotionKeys.celFor(Key.DirectionDown, cels, "a"))
        assertNull(CelMotionKeys.celFor(Key.Nine, cels, "a"))
        assertTrue(CelMotionKeys.returnsOnRelease(Key.DirectionUp))
    }

    @Test fun lightTableLayersSitJustBelowTheCelBeingDrawn() {
        val table = LightTable(general = listOf(LightTableLayer(id = "g", layerId = "c0")))
        assertEquals(listOf("c2"), AnimationLightTable.shown(layers(table)).map { it.anchorId })
    }

    @Test fun aLockedCelKeepsItsLightTableWhateverCelShows() {
        val table = LightTable(perCel = mapOf("c2" to listOf(LightTableLayer(id = "own", layerId = "c3"))), lockedCel = "c2")
        val moved = layers(table).map { if (it.id == "f") it.copy(animation = it.animation!!.copy(current = "c1")) else it }
        assertEquals(listOf("c3"), shownIds(moved))
        val page = InkPage(id = "p", title = "P", width = 100f, height = 100f, layers = layers(LightTable()))
        assertEquals("c2", AnimationLightTable.toggleLock(page, "f").layers.first { it.id == "f" }.animation!!.lightTable.lockedCel)
    }

    @Test fun registeringOnionSkinImagesKeepsTheirColourAndStopsTheOnionSkin() {
        val page = InkPage(id = "p", title = "P", width = 100f, height = 100f,
            layers = layers(LightTable(), skin = OnionSkin(before = 1, after = 1, colorMode = AnimationColorMode.HALF_COLOR)))
        val registered = AnimationLightTable.registerOnionSkin(page, "f")
        val animation = registered.layers.first { it.id == "f" }.animation!!
        val own = animation.lightTable.perCel.getValue("c2")
        assertEquals(listOf("c1", "c3"), own.mapNotNull { it.layerId }.sorted())
        assertEquals(AnimationOnionSkin.PREVIOUS_ARGB, own.first { it.layerId == "c1" }.colorArgb)
        assertTrue(own.all { it.colorMode == AnimationColorMode.HALF_COLOR && it.opacity == LightTable.DEFAULT_OPACITY })
        assertTrue(AnimationOnionSkin.cels(registered.layers).isEmpty())
    }

    @Test fun theLightTableToolsFrameFindsPointsInsideATurnedLayer() {
        val frame = app.inkloom.ui.LightTableFrame(cx = 50f, cy = 50f, halfWidth = 40f, halfHeight = 10f, rotation = 90f)
        // Turned a quarter, the long side runs down the page.
        assertTrue(frame.contains(50f, 85f))
        assertTrue(!frame.contains(85f, 50f))
        val (x, y) = frame.point(40f, 0f)
        assertEquals(50f, x, .01f); assertEquals(90f, y, .01f)
    }
}
