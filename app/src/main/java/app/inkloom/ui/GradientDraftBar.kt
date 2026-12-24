package app.inkloom.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.ui.theme.Chrome
import app.inkloom.ui.theme.OutlineSoft

/** Cancel and OK for the gradient still open on the canvas; Escape and Enter do the same. */
@Composable
internal fun GradientDraftBar(view: InkCanvasView, modifier: Modifier = Modifier) {
    if (!view.gradientDraftOpen) return
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = Chrome, border = BorderStroke(1.dp, OutlineSoft), shadowElevation = 6.dp) {
        Row(Modifier.height(44.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ProcreateTopButton(InkloomIcons.Close, tr("Cancel gradient", "取消渐变"), onClick = { view.finishGradientDraft(apply = false) })
            ProcreateTopButton(InkloomIcons.Check, tr("Apply gradient", "确定渐变"), onClick = { view.finishGradientDraft(apply = true) })
        }
    }
}
