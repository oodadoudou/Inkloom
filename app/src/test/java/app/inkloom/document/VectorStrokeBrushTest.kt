package app.inkloom.document

import app.inkloom.document.VectorBrushFixtures.line
import app.inkloom.document.VectorBrushFixtures.pencil
import app.inkloom.document.VectorBrushFixtures.spray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorStrokeBrushTest {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    private fun layer(content: VectorLayerContent) = InkLayer(id = "vector", name = "Vector", vector = content)
    private fun roundTrip(content: VectorLayerContent): VectorLayerContent =
        requireNotNull(json.decodeFromString(InkLayer.serializer(), json.encodeToString(InkLayer.serializer(), layer(content))).vector)

    @Test fun linesKeepTheirBrushThroughSaveAndEachSnapshotIsStoredOnce() {
        val brush = VectorStrokeBrush.of(pencil(), seed = 41L, subColorArgb = 0xFF00FF00.toInt())
        val other = VectorStrokeBrush.of(spray(), seed = 42L)
        val content = VectorLayerContent(listOf(line(.2f, brush), line(.4f, brush.copy(seed = 43L)), line(.6f, other), line(.8f)))
        val text = json.encodeToString(InkLayer.serializer(), layer(content))
        assertEquals("one table entry per distinct brush", 2, Regex("\"renderBrushId\"").findAll(text).count())
        val read = roundTrip(content)
        assertEquals(content, read)
        assertSame("lines sharing a snapshot share one preset in memory", read.strokes[0].brush?.preset, read.strokes[1].brush?.preset)
        assertEquals(pencil(), read.strokes[0].brush?.preset)
        assertEquals(43L, read.strokes[1].brush?.seed)
        assertEquals(0xFF00FF00.toInt(), read.strokes[0].brush?.subColorArgb)
    }

    @Test fun layersWithoutBrushesAreStoredAsBefore() {
        val old = """{"strokes":[{"id":"a","points":[0.1,0.2,1.0,0.5,0.6,0.5],"colorArgb":-16777216,"diameter":3.0}]}"""
        val content = Json.decodeFromString(VectorLayerContent.serializer(), old)
        assertNull(content.strokes.single().brush)
        assertEquals(old, Json.encodeToString(VectorLayerContent.serializer(), content))
        assertFalse(json.encodeToString(InkLayer.serializer(), layer(VectorLayerContent(listOf(line(.5f))))).contains("brushes"))
    }

    @Test fun anUnreadableSnapshotLeavesTheLineOnTheRoundPen() {
        val brush = VectorStrokeBrush.of(pencil(), seed = 7L)
        val text = Json.encodeToString(VectorLayerContent.serializer(), VectorLayerContent(listOf(line(.5f, brush))))
        val broken = text.replace("\"schemaVersion\":5", "\"schemaVersion\":4")
        val read = Json.decodeFromString(VectorLayerContent.serializer(), broken).strokes.single()
        assertEquals(brush.presetId, read.brush?.presetId)
        assertNull(read.brush?.preset)
        val missing = Json.decodeFromString(VectorLayerContent.serializer(),
            Json.parseToJsonElement(text).jsonObject.let { kotlinx.serialization.json.JsonObject(it - "brushes") }.toString())
        assertNull(missing.strokes.single().brush?.preset)
    }

    @Test fun snapshotKeysFollowTheBrushSettings() {
        assertEquals(VectorStrokeBrush.key(pencil()), VectorStrokeBrush.key(pencil()))
        assertNotEquals(VectorStrokeBrush.key(pencil()), VectorStrokeBrush.key(pencil(seed = 99)))
        assertNotEquals(VectorStrokeBrush.key(pencil()), VectorStrokeBrush.key(spray()))
    }

    @Test fun seedsArePositiveAndDependOnlyOnTheLine() {
        assertEquals(VectorStrokeBrush.seedFor("line-a"), VectorStrokeBrush.seedFor("line-a"))
        assertNotEquals(VectorStrokeBrush.seedFor("line-a"), VectorStrokeBrush.seedFor("line-b"))
        listOf("", "a", "line-a", "x".repeat(200)).forEach { assertTrue(VectorStrokeBrush.seedFor(it) > 0L) }
    }

    @Test fun givingPickedLinesTheCurrentBrushKeepsTheirSeed() {
        val seeded = line(.3f, VectorStrokeBrush.of(spray(), seed = 5L), id = "seeded")
        val plain = line(.6f, id = "plain")
        val content = VectorLayerContent(listOf(seeded, plain))
        val style = VectorPenStyle(.5f, .2f, 1f, VectorStrokeBrush.of(pencil(), seed = 1L))
        val restyled = VectorLinePick.restyled(content, setOf("seeded", "plain"), style)
        assertEquals(5L, restyled.strokes[0].brush?.seed)
        assertEquals(VectorStrokeBrush.seedFor("plain"), restyled.strokes[1].brush?.seed)
        assertEquals(pencil(), restyled.strokes[1].brush?.preset)
        assertEquals(.5f, restyled.strokes[1].opacity, 0f)
        val roundPen = VectorLinePick.restyled(restyled, setOf("seeded"), VectorPenStyle(.5f, .2f, 1f))
        assertNull("a style without a brush returns the line to the round pen", roundPen.strokes[0].brush)
    }

    @Test fun editsKeepTheBrush() {
        val frame = VectorFrame(400, 400, 4f)
        val brush = VectorStrokeBrush.of(pencil(), seed = 9L)
        val content = VectorLayerContent(listOf(line(.5f, brush)))
        val cut = VectorGeometry.erase(content, listOf(200f, 0f, 200f, 400f), 6f, VectorEraseMode.TOUCHED_AREA, frame)
        assertTrue(cut.strokes.size >= 2)
        cut.strokes.forEach { assertEquals(brush, it.brush) }
        VectorGeometry.flipped(content, CanvasFlip.HORIZONTAL).strokes.forEach { assertEquals(brush, it.brush) }
        assertEquals(brush, VectorLinePick.resized(content, setOf(content.strokes[0].id), 2f).strokes[0].brush)
    }
}
