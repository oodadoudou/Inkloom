package app.inkloom.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import app.inkloom.document.AnimationClips
import app.inkloom.document.AnimationFolder
import app.inkloom.document.InkLayer

/** CSP's Edit track clip items in the Timeline pop-up menu: Create all corresponding cels, Merge clips, Split clip. */
@Composable
internal fun AnimationClipMenuItems(folder: InkLayer, frame: Int, tr: (String, String) -> String, onEdit: TimelineEdit, onClose: () -> Unit) {
    val animation = folder.animation ?: return
    val clips = AnimationClips.clips(animation)
    val clip = clips.firstOrNull { frame in it }
    @Composable fun item(en: String, zh: String, run: () -> Unit) = StudioMenuItem(text = { Text(tr(en, zh)) }, onClick = { onClose(); run() })
    if (clip != null && clips.any { it.first > clip.last }) item("Merge clips", "合并片段") { onEdit { AnimationClips.merge(it, folder.id, frame) } }
    if (clip != null && frame != clip.first) item("Split clip", "分割片段") { onEdit { AnimationClips.split(it, folder.id, frame) } }
    item("Create all corresponding cels", "创建支持的所有赛璐") { onEdit { AnimationClips.createCorrespondingCels(it, folder.id) } }
}

/** Each clip of the track as a bar along its foot, so where one clip ends and the next begins shows. */
internal fun Modifier.clipBars(folder: AnimationFolder, count: Int, color: Color): Modifier = drawBehind {
    val w = size.width / count
    val h = 3f * density
    AnimationClips.clips(folder).forEach { clip ->
        drawRoundRect(color, Offset(w * clip.first + 1f, size.height - h), Size(w * (clip.last - clip.first + 1) - 2f, h), CornerRadius(h / 2f))
    }
}
