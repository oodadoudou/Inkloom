package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.brushpresetv5.EdgeSoftness
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

internal const val EdgeSoftnessButtonsTag = "edge-softness-buttons"

/**
 * The tip's outline in five steps, softest first ([EdgeSoftness]): each button draws a dot as soft
 * as its step. [selected] is the brush's step, or null when its hardness and flow are its own.
 */
@Composable
internal fun EdgeSoftnessButtons(selected: Int?, onStep: (Int) -> Unit, modifier: Modifier = Modifier) {
    val label = tr("Edge softness", "边缘柔和度")
    val shape = RoundedCornerShape(8.dp)
    Row(modifier.clip(shape).border(1.dp, OutlineSoft, shape).testTag(EdgeSoftnessButtonsTag)) {
        EdgeSoftness.steps.indices.forEach { step ->
            val on = step == selected
            Box(
                Modifier.size(PanelMetrics.EdgeStepWidth, PropertyRowHeight).background(if (on) SageContainer else Color.Transparent)
                    .clickable(role = Role.RadioButton) { if (!on) onStep(step) }
                    .semantics { contentDescription = "$label ${step + 1}"; this.selected = on },
                contentAlignment = Alignment.Center,
            ) {
                // The solid share of the dot grows with each step, as the outline hardens.
                val solid = SOLID_SHARE[step]
                Canvas(Modifier.size(14.dp)) {
                    drawCircle(Brush.radialGradient(0f to Ink, solid to Ink, 1f to Ink.copy(alpha = 0f),
                        center = center, radius = size.minDimension / 2f))
                }
            }
        }
    }
}

private val SOLID_SHARE = listOf(.05f, .4f, .6f, .78f, .94f)
