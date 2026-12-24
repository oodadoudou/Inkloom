package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DiamondGradientTest {
    private val size = 900
    private val middle = 450.5f

    private fun draw(stops: List<GradientColorStop>, endX: Float, endY: Float, edge: GradientEdgeMode = GradientEdgeMode.CLAMP): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawPaint(Paint().apply {
                shader = GradientShaderFactory.create(GradientDefinition(kind = GradientKind.DIAMOND, edgeMode = edge, stops = stops), middle, middle, endX, endY)
            })
        }

    @Test fun everyPointHasTheColourOfItsDistanceWhicheverWayItIsDragged() {
        val stops = listOf(GradientColorStop(0f, 0xff000000), GradientColorStop(1f, 0xffffffff))
        for ((dx, dy) in listOf(400f to 0f, 240f to 320f, -320f to 240f)) {
            val bitmap = draw(stops, middle + dx, middle + dy)
            for (y in 0 until size step 7) for (x in 0 until size step 7) {
                val px = x + .5f - middle; val py = y + .5f - middle
                val away = (abs(px * dx + py * dy) + abs(py * dx - px * dy)) / 400f / 400f
                val expected = (away.coerceAtMost(1f) * 255f)
                val shown = Color.red(bitmap.getPixel(x, y))
                assertTrue("drag $dx, $dy at $x, $y: $shown for $expected", abs(shown - expected) <= 2f && Color.alpha(bitmap.getPixel(x, y)) == 255)
            }
            bitmap.recycle()
        }
    }

    @Test fun aHardEdgeBetweenColoursStaysSharpAtAnySize() {
        val stops = listOf(GradientColorStop(0f, 0xffff0000), GradientColorStop(.5f, 0xffff0000), GradientColorStop(.501f, 0xff0000ff), GradientColorStop(1f, 0xff0000ff))
        val bitmap = draw(stops, middle + 400f, middle)
        val between = (0 until size).count { x -> bitmap.getPixel(x, 450).let { Color.red(it) in 20..235 } }
        assertTrue("$between blurred pixels", between <= 4)
        bitmap.recycle()
    }

    @Test fun seeThroughColoursAreNotCountedTwiceWhereTheQuartersMeet() {
        val stops = listOf(GradientColorStop(0f, 0x80000000), GradientColorStop(1f, 0x80000000))
        val bitmap = draw(stops, middle + 240f, middle + 320f)
        for (y in 0 until size) for (x in 0 until size) assertTrue(Color.alpha(bitmap.getPixel(x, y)) in 127..129)
        bitmap.recycle()
    }
}
