package app.inkloom.ui

import app.inkloom.document.FigureKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FigureToolControllerTest {
    private val tap = 6f
    private fun controller(kind: FigureKind) = FigureToolController().apply { this.kind = kind }

    private fun FigureToolController.contact(x: Float, y: Float, endX: Float = x, endY: Float = y, time: Long = 0L): FigureToolController.Step {
        down(x, y)
        if (endX != x || endY != y) move((x + endX) / 2f, (y + endY) / 2f)
        return up(endX, endY, time, tap)
    }

    @Test fun draggedLinePreviewsThenCommits() {
        val figure = controller(FigureKind.LINE)
        figure.down(10f, 10f)
        val preview = figure.move(50f, 10f) as FigureToolController.Step.Preview
        assertArrayEquals(floatArrayOf(10f, 10f, 50f, 10f), preview.outline, 0f)
        val commit = figure.up(90f, 10f, 0L, tap) as FigureToolController.Step.Commit
        assertArrayEquals(floatArrayOf(10f, 10f, 90f, 10f), commit.outline, 0f)
    }

    @Test fun aTapDrawsNothing() {
        assertSame(FigureToolController.Step.Idle, controller(FigureKind.RECTANGLE).contact(10f, 10f, 12f, 11f))
        assertSame(FigureToolController.Step.Idle, controller(FigureKind.ELLIPSE).contact(10f, 10f))
    }

    @Test fun rectangleAndPolygonCloseOnLift() {
        val rect = controller(FigureKind.RECTANGLE).contact(0f, 0f, 100f, 50f) as FigureToolController.Step.Commit
        assertEquals(10, rect.outline.size)
        val polygon = controller(FigureKind.POLYGON).apply { sides = 7 }.contact(0f, 0f, 100f, 100f) as FigureToolController.Step.Commit
        assertEquals(16, polygon.outline.size)
    }

    @Test fun curveIsDraggedThenBent() {
        val figure = controller(FigureKind.CURVE)
        assertSame(FigureToolController.Step.Idle, figure.contact(0f, 0f, 200f, 0f))
        assertArrayEquals(floatArrayOf(0f, 0f, 200f, 0f), figure.draft, 0f)
        figure.down(100f, 40f)
        assertTrue(figure.move(100f, 60f) is FigureToolController.Step.Preview)
        val commit = figure.up(100f, 80f, 0L, tap) as FigureToolController.Step.Commit
        val middle = commit.outline.size / 4 * 2
        assertEquals(80f, commit.outline[middle + 1], .5f)
        assertNull(figure.draft)
    }

    @Test fun polylineEndsOnDoubleTap() {
        val figure = controller(FigureKind.POLYLINE)
        assertSame(FigureToolController.Step.Idle, figure.contact(0f, 0f, time = 0L))
        assertSame(FigureToolController.Step.Idle, figure.contact(100f, 0f, time = 1_000L))
        figure.down(100f, 100f)
        val preview = figure.move(100f, 100f) as FigureToolController.Step.Preview
        assertEquals(6, preview.outline.size)
        assertSame(FigureToolController.Step.Idle, figure.up(100f, 100f, 2_000L, tap))
        assertEquals(6, figure.draftPoints.size)
        val commit = figure.contact(101f, 100f, time = 2_200L) as FigureToolController.Step.Commit
        assertArrayEquals(floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f), commit.outline, 0f)
        assertEquals(0, figure.draftPoints.size)
        assertArrayEquals("a line layer keeps the placed points as control points", floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f), commit.anchors, 0f)
        assertTrue("a polyline's points are corners", commit.cornered)
    }

    @Test fun polylineClosesOnItsFirstPoint() {
        val figure = controller(FigureKind.POLYLINE)
        figure.contact(0f, 0f, time = 0L); figure.contact(100f, 0f, time = 1_000L); figure.contact(100f, 100f, time = 2_000L)
        val commit = figure.contact(2f, 1f, time = 3_000L) as FigureToolController.Step.Commit
        assertArrayEquals(floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 0f), commit.outline, 0f)
        assertArrayEquals("a closed polyline ends at its first point", floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 0f), commit.anchors, 0f)
    }

    @Test fun splineIsSmoothThroughItsPoints() {
        val figure = controller(FigureKind.SPLINE)
        figure.contact(0f, 0f, time = 0L); figure.contact(100f, 60f, time = 1_000L); figure.contact(200f, 0f, time = 2_000L)
        val commit = figure.contact(200f, 0f, time = 2_100L) as FigureToolController.Step.Commit
        assertTrue(commit.outline.size > 20)
        assertArrayEquals(floatArrayOf(0f, 0f, 100f, 60f, 200f, 0f), commit.anchors, 0f)
        assertTrue("a curve's points are smooth", !commit.cornered)
    }

    @Test fun changingTheFigureForgetsTheDraft() {
        val figure = controller(FigureKind.POLYLINE)
        figure.contact(0f, 0f); figure.contact(50f, 0f, time = 1_000L)
        figure.kind = FigureKind.LINE
        assertEquals(0, figure.draftPoints.size)
    }
}
