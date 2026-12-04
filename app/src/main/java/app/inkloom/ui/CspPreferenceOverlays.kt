package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke

/** Preferences > Tool: the brush size shape at the canvas centre while the size changes. */
@androidx.compose.runtime.Composable
internal fun BrushSizeShape(diameter: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val radius = (diameter / 2f).coerceAtLeast(1.5f)
        drawCircle(Color.White, radius, center, style = Stroke(4f))
        drawCircle(Color.Black, radius, center, style = Stroke(2f))
    }
}
