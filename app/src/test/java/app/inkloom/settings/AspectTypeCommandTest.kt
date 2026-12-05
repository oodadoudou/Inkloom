package app.inkloom.settings

import app.inkloom.model.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Test

class AspectTypeCommandTest {
    @Test fun aspectTypeTurnsBackOnAsSizeWhenItWasSize() {
        val sized = AppSettings(figureOptions = FigureOptions(aspect = FigureAspect.SIZE, aspectWidth = 40f, aspectHeight = 20f))
        val off = FigureInputCommands.toggled(FigureInputCommands.USE_ASPECT, sized, EditorTool.SHAPE)!!
        assertEquals(FigureAspect.FREE, off.figureOptions.aspect)
        val on = FigureInputCommands.toggled(FigureInputCommands.USE_ASPECT, off, EditorTool.SHAPE)!!
        assertEquals(FigureAspect.SIZE, on.figureOptions.aspect)
        assertEquals(40f, on.figureOptions.aspectWidth, 0f)
    }
}
