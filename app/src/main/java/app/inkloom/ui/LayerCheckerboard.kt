package app.inkloom.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Transparency is visible even before a thumbnail bitmap is available. */
internal fun Modifier.layerCheckerboard() = drawBehind {
    val cell = 5.dp.toPx()
    val light = Color(0xFFE2E2E2)
    val dark = Color(0xFFAAAAAA)
    drawRect(light)
    for (y in 0..(size.height / cell).toInt()) for (x in 0..(size.width / cell).toInt()) {
        if ((x + y) % 2 == 0) drawRect(dark, Offset(x * cell, y * cell),
            Size(minOf(cell, size.width - x * cell), minOf(cell, size.height - y * cell)))
    }
}
