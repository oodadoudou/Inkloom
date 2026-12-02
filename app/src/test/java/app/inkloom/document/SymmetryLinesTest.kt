package app.inkloom.document

import app.inkloom.model.SymmetryMode
import app.inkloom.pixel.Mirror
import app.inkloom.pixel.PixelBrushes
import app.inkloom.pixel.Symmetry
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymmetryLinesTest {
    private fun image(copy: SymmetryCopy, x: Float, y: Float): Pair<Float, Float> = when (copy) {
        is SymmetryCopy.Turn -> (x * cos(copy.radians) - y * sin(copy.radians)) to (x * sin(copy.radians) + y * cos(copy.radians))
        is SymmetryCopy.Mirror -> {
            val c = cos(2 * copy.axisRadians); val s = sin(2 * copy.axisRadians)
            (x * c + y * s) to (x * s - y * c)
        }
    }

    private fun angles(copies: List<SymmetryCopy>): List<Int> = copies.map { copy ->
        val (x, y) = image(copy, cos(.2f), sin(.2f))
        Math.floorMod(Math.round(Math.toDegrees(atan2(y, x).toDouble()) * 10).toInt(), 3600)
    }.sorted()

    @Test fun rotationOnlyRepeatsOncePerLine() {
        for (lines in 2..32) {
            val copies = SymmetryLines.copies(lines, rotationOnly = true, baseRadians = .3f)
            assertEquals(lines, copies.size)
            assertTrue(copies.all { it is SymmetryCopy.Turn })
            assertEquals(lines, angles(copies).distinct().size)
        }
    }

    @Test fun lineSymmetryMirrorsAcrossEveryRay() {
        assertEquals(6, SymmetryLines.copies(6, false, 0f).size)
        assertEquals(10, SymmetryLines.copies(5, false, 0f).size)
        for (lines in listOf(2, 3, 5, 6, 12, 32)) {
            val base = .4f
            val copies = SymmetryLines.copies(lines, false, base)
            assertEquals(copies.size, angles(copies).distinct().size)
            // Mirroring a ray across any mirror line gives another ray.
            val rays = SymmetryLines.rays(lines, base)
            copies.filterIsInstance<SymmetryCopy.Mirror>().forEach { mirror ->
                val (x, y) = image(mirror, cos(rays[1]), sin(rays[1]))
                val angle = atan2(y, x)
                assertTrue(rays.any { kotlin.math.abs(Math.IEEEremainder((it - angle).toDouble(), 2 * PI)) < 1e-4 })
            }
        }
    }

    @Test fun twoAndFourMirroredLinesMatchTheFixedModes() {
        assertEquals(listOf(SymmetryCopy.Turn(0f), SymmetryCopy.Mirror(.5f)), SymmetryLines.copies(2, false, .5f))
        val quadrant = SymmetryLines.copies(4, false, 0f)
        assertEquals(2, quadrant.count { it is SymmetryCopy.Mirror })
        assertEquals(PI.toFloat(), (quadrant[1] as SymmetryCopy.Turn).radians, 1e-6f)
    }

    @Test fun lineCountIsClamped() {
        assertEquals(2, SymmetryLines.copies(1, true, 0f).size)
        assertEquals(32, SymmetryLines.copies(99, true, 0f).size)
        assertEquals(32, SymmetryGuideState(lines = 64).normalized().lines)
    }

    @Test fun pixelPencilKeepsOnlyWholePixelCounts() {
        fun mirror(lines: Int, rotationOnly: Boolean) = PixelBrushes.mirror(SymmetryMode.LINES, .5f, .5f, 10, 10, lines, rotationOnly)
        assertEquals(Symmetry.Y, mirror(2, false).mode)
        assertEquals(Symmetry.BOTH, mirror(4, false).mode)
        assertEquals(Symmetry.RADIAL_8, mirror(8, false).mode)
        assertEquals(Symmetry.RADIAL_4, mirror(4, true).mode)
        // Counts with no quarter-turn images are kept too, each image on the nearest pixel.
        listOf(3 to false, 6 to false, 6 to true, 8 to true, 2 to true).forEach { (lines, rotationOnly) ->
            assertTrue("$lines lines", mirror(lines, rotationOnly).angular?.isNotEmpty() == true)
        }
        assertTrue(PixelBrushes.mirror(SymmetryMode.RADIAL_6, .5f, .5f, 10, 10).angular?.size == 5 * 4)
    }

    @Test fun olderGuidesAndSettingsDecodeWithDefaults() {
        val guide = Json { ignoreUnknownKeys = true }.decodeFromString<LayerDrawingGuide>("""{"symmetryMode":"RADIAL_6","specialRulerMode":"PARALLEL"}""")
        assertEquals(6, guide.symmetryLines)
        assertFalse(guide.symmetryRotationOnly)
        assertEquals(emptyList<Float>(), guide.specialRulerCurve)
        assertEquals(SymmetryMode.RADIAL_6, SymmetryMode.valueOf(guide.symmetryMode))
    }
}
