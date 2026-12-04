package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vector layers to SVG and back, and SVG files from other apps. */
class VectorSvgTest {
    @Test fun exportedLinesComeBackWhereTheyWere() {
        val line = VectorStroke(points = listOf(.1f, .2f, 1f, .5f, .5f, 1f, .9f, .3f, 1f), colorArgb = 0xFF2266AA.toInt(), diameter = 6f)
        val svg = VectorSvg.export(VectorLayerContent(listOf(line)), 1000f, 800f)
        val back = VectorSvg.import(svg, 1000f, 800f).single()
        assertEquals(0xFF2266AA.toInt(), back.colorArgb)
        assertEquals(6f, back.diameter, .01f)
        assertEquals(3, back.pointCount)
        (0 until 3).forEach { i -> assertEquals(line.x(i), back.x(i), .001f); assertEquals(line.y(i), back.y(i), .001f) }
    }

    @Test fun anotherAppsDrawingFitsThePageByItsViewBox() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 50">
            <path d="M10 10 C 20 0, 40 0, 50 10 Z" style="stroke:#ff0000;stroke-width:2;fill:none"/>
            <rect x="0" y="0" width="100" height="50" fill="#00ff00"/>
            <line x1="0" y1="25" x2="100" y2="25" stroke="black"/>
            <circle cx="50" cy="25" r="10" stroke="none" fill="none"/>
        </svg>"""
        val strokes = VectorSvg.import(svg, 2000f, 1000f)
        assertEquals(3, strokes.size)
        val curve = strokes[0]
        assertEquals(0xFFFF0000.toInt(), curve.colorArgb)
        assertEquals(40f, curve.diameter, .01f)
        assertTrue("the curve is flattened", curve.pointCount > 10)
        assertEquals(.1f, curve.x(0), .001f); assertEquals(.2f, curve.y(0), .001f)
        assertEquals(1f, strokes[1].x(1), .001f)
        assertEquals(.5f, strokes[2].y(0), .001f)
    }

    @Test fun groupTransformsAndArcsLandWhereTheyAreDrawn() {
        val svg = """<svg viewBox="0 0 100 100">
            <g transform="translate(50 0)"><g transform="scale(2)">
              <line x1="0" y1="10" x2="10" y2="10" stroke="black" stroke-width="1"/>
            </g></g>
            <line x1="0" y1="90" x2="10" y2="90" stroke="black" transform="rotate(90 0 90)"/>
            <path d="M 10 50 A 20 20 0 0 1 50 50" stroke="black" fill="none"/>
        </svg>"""
        val (scaled, turned, arc) = VectorSvg.import(svg, 100f, 100f)
        assertEquals(.5f, scaled.x(0), .001f); assertEquals(.7f, scaled.x(1), .001f); assertEquals(.2f, scaled.y(1), .001f)
        assertEquals(2f, scaled.diameter, .01f)
        assertEquals(0f, turned.x(1), .001f); assertEquals(1f, turned.y(1), .001f)
        // A half circle over the top from (10, 50) to (50, 50): its middle is at (30, 30).
        val top = (0 until arc.pointCount).minByOrNull { arc.y(it) }!!
        assertEquals(.3f, arc.x(top), .01f); assertEquals(.3f, arc.y(top), .01f)
        assertEquals(.5f, arc.x(arc.pointCount - 1), .001f)
    }
}
