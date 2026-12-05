package app.inkloom.document

import app.inkloom.settings.FillExpansionShape
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** Advanced fill and Enclose and fill on bit planes give the full arrays' result, pixel for pixel. */
class LeanAdvancedFillTest {
    private val width = 80
    private val height = 560

    /** Rings with soft edges (one with a gap), a black patch, a white patch, a half-transparent wash, over transparency. */
    private val reference = IntArray(width * height) { index ->
        val x = index % width; val y = index / width
        val ring = minOf(abs(hypot(x - 40.0, y - 60.0) - 25.0), abs(hypot(x - 40.0, y - 300.0) - 30.0))
        val gap = y in 296..303 && x > 60
        when {
            ring < 1.6 && !gap -> { val a = ((1.6 - ring) / 1.6 * 255).toInt().coerceIn(0, 255); (a shl 24) or 0x101010 }
            x in 10..30 && y in 400..440 -> 0xFF000000.toInt()
            x in 45..70 && y in 400..440 -> 0xFFFFFFFF.toInt()
            x in 20..60 && y in 470..520 -> 0x80406080.toInt()
            y == 200 && x in 5..75 -> 0xFF202020.toInt()
            else -> 0
        }
    }

    /** A soft-edged selection with a hole, so areas run out of it. */
    private val selection = ByteArray(width * height) { index ->
        val x = index % width; val y = index / width
        val edge = minOf(x - 2, width - 3 - x, y - 2, height - 3 - y).toDouble()
        val hole = hypot(x - 40.0, y - 300.0) < 6
        if (hole) 0 else (edge * 60).toInt().coerceIn(0, 255).toByte()
    }

    private fun lean(run: (LeanAdvancedFill.Rows, LeanAdvancedFill.Coverage, LeanAdvancedFill.Sink) -> Unit): ByteArray {
        val out = ByteArray(width * height)
        run({ top, count, into -> System.arraycopy(reference, top * width, into, 0, count * width) },
            { top, count, into -> System.arraycopy(selection, top * width, into, 0, count * width) },
            { top, count, coverage -> System.arraycopy(coverage, 0, out, top * width, count * width) })
        return out
    }

    @Test fun advancedFillMatchesTheFullArraysForEveryOption() {
        val random = java.util.Random(7)
        repeat(240) { case ->
            val closed = random.nextBoolean()
            val targets = AdvancedFillTarget.offered(closed)
            val options = AdvancedFillMask.Options(
                target = targets[random.nextInt(targets.size)],
                tolerance = listOf(0f, .3f, .6f)[random.nextInt(3)],
                closedArea = closed,
                closeGapPixels = listOf(0, 3, 8)[random.nextInt(3)],
                areaScalingPixels = listOf(0, 0, 3, -2, 6)[random.nextInt(5)],
                scalingMode = FillExpansionShape.entries[random.nextInt(FillExpansionShape.entries.size)],
                antiAlias = random.nextBoolean(),
                imageBorder = if (random.nextBoolean()) AdvancedFillMask.Edges.NONE else AdvancedFillMask.Edges(true, random.nextBoolean(), true, random.nextBoolean()),
                inkLines = random.nextBoolean(),
                underLinePixels = listOf(0, 2, 4)[random.nextInt(3)],
            )
            val expected = AdvancedFillMask.compute(reference, width, height, selection, options)
            val actual = lean { rows, coverage, sink -> LeanAdvancedFill.compute(width, height, rows, coverage, options, sink) }
            assertEquals("case $case: $options", expected.toList(), actual.toList())
        }
    }

    @Test fun encloseAndFillMatchesTheFullArraysForEveryTarget() {
        for (target in AdvancedFillTarget.entries) for (scanned in listOf(false, true)) for ((gap, under) in listOf(0 to 2, 5 to 0, 9 to 3)) {
            val expected = app.inkloom.ui.EncloseTargetFill.coverage(reference, width, height, selection, scanned, gap, under, .3f, target)
            val actual = lean { rows, coverage, sink -> LeanAdvancedFill.enclose(width, height, rows, coverage, scanned, gap, under, .3f, target, sink) }
            assertEquals("$target scanned $scanned gap $gap under $under", expected.toList(), actual.toList())
        }
    }
}
