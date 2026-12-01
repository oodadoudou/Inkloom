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
}
