package app.inkloom.brushpresetv5

import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Test

/** CSP's brush shape presets: Apply brush shape takes the shape and keeps the rest of the sub tool. */
class BrushShapesTest {
    private fun preset(id: String) = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == id })

    @Test fun applyingAShapeKeepsTheSubToolsSizeAndOpacity() {
        val pencil = preset("system-hb-pencil")
        val pen = preset("system-g-pen")
        val shape = BrushShapes.capture("Pencil shape", pencil)
        val result = requireNotNull(BrushShapes.apply(shape, pen))
        assertEquals(pencil.tip.copy(size = pen.tip.size), result.tip)
        assertEquals(pencil.spacing, result.spacing)
        assertEquals(pencil.paperGrain, result.paperGrain)
        assertEquals(pen.tip.size, result.tip.size)
        assertEquals(pen.deposition, result.deposition)
        assertEquals(pen.identity, result.identity)
    }

    @Test fun savedShapesComeBack() {
        val shapes = BrushShapes.added(emptyList(), BrushShapes.capture("Dry\tpencil", preset("system-hb-pencil")))
        val back = BrushShapes.decode(BrushShapes.encode(shapes))
        assertEquals(listOf("Dry pencil"), back.map { it.name })
        assertEquals(preset("system-hb-pencil").tip, BrushPresetV5Codec.decodeOrNull(back.single().encoded)?.tip)
    }
}
