package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import app.inkloom.importer.BrushRoleClassifier
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.BrushToolKinds
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.SageContainer

/** What a drawing tool's button selects: an engine tool with its own memory (eraser, blend), or a brush. */
internal sealed interface BrushKindPick {
    data class Tool(val tool: EditorTool) : BrushKindPick
    data class Brush(val brush: ImportedBrush) : BrushKindPick
}

/**
 * The pick for [kind]'s button. The eraser and blend tools keep their own memory; leaving the copy
 * stamp, Blend goes back to a blend brush. A drawing kind returns to the brush it last drew with.
 */
internal fun brushKindPick(kind: BrushToolKind, activeBrush: ImportedBrush?, settings: AppSettings, brushes: List<ImportedBrush>): BrushKindPick {
    val assignments = settings.brushGroupKinds
    return when (kind) {
        BrushToolKind.ERASER -> BrushKindPick.Tool(EditorTool.ERASER)
        BrushToolKind.BLEND -> if (!BrushRoleClassifier.isClone(activeBrush)) BrushKindPick.Tool(EditorTool.SMUDGE)
            else brushes.firstOrNull { !it.hidden && BrushRoleClassifier.isBlend(it) && !BrushRoleClassifier.isClone(it) }
                ?.let(BrushKindPick::Brush) ?: BrushKindPick.Tool(EditorTool.SMUDGE)
        else -> BrushToolKinds.rememberedBrush(kind, settings.brushKindBrushes, brushes, assignments)
            ?.let(BrushKindPick::Brush) ?: BrushKindPick.Tool(EditorTool.PEN)
    }
}

/** The drawing tool lit on the rail, and what a tap on another one does. */
internal class BrushKindRail(val current: BrushToolKind?, val choose: (BrushToolKind) -> Unit)

/** Provided by the editor; the rail's drawing-tool buttons read it. */
internal val LocalBrushKindRail = staticCompositionLocalOf { BrushKindRail(null) {} }

/** Test tag of a drawing tool's rail button. */
internal fun brushKindTag(kind: BrushToolKind) = "brush-kind-${kind.name.lowercase()}"

internal fun brushKindLabel(kind: BrushToolKind, language: UiLanguage): String = when (kind) {
    BrushToolKind.PEN -> language.text("Pen", "钢笔")
    BrushToolKind.PENCIL -> language.text("Pencil", "铅笔")
    BrushToolKind.BRUSH -> language.text("Brush", "画笔")
    BrushToolKind.AIRBRUSH -> language.text("Airbrush", "喷枪")
    BrushToolKind.DECORATION -> language.text("Decoration", "装饰")
    BrushToolKind.ERASER -> language.text("Eraser", "橡皮")
    BrushToolKind.BLEND -> language.text("Blend", "混色")
}

internal fun brushKindIcon(kind: BrushToolKind): ImageVector = when (kind) {
    BrushToolKind.PEN -> InkloomIcons.Nib
    BrushToolKind.PENCIL -> InkloomIcons.Pencil
    BrushToolKind.BRUSH -> InkloomIcons.Brush
    BrushToolKind.AIRBRUSH -> InkloomIcons.Airbrush
    BrushToolKind.DECORATION -> InkloomIcons.Decoration
    BrushToolKind.ERASER -> InkloomIcons.Eraser
    BrushToolKind.BLEND -> InkloomIcons.Smudge
}

/**
 * A drawing tool on the rail, as in Clip Studio Paint: a tap picks the tool with the brush it last
 * drew with; a tap while it is the current tool opens its brushes and settings beside it.
 */
@Composable
internal fun BrushKindButton(kind: BrushToolKind, side: BrushPopupSide, lit: Boolean = true) {
    val rail = LocalBrushKindRail.current
    val openBrushPopup = LocalOpenBrushPopup.current
    val bounds = remember { arrayOf(IntRect.Zero) }
    val selected = lit && rail.current == kind && ViewToolSelection.current == null
    val label = brushKindLabel(kind, LocalUiLanguage.current)
    // A brush group carried here from its tab becomes this tool's.
    DisposableEffect(kind) { onDispose { BrushGroupToolDrag.unregister(kind) } }
    val receiving = BrushGroupToolDrag.group != null && BrushGroupToolDrag.hovered == kind
    HoverTooltip(label, longPressShows = false) {
        Box(Modifier.size(32.dp).testTag(brushKindTag(kind)).semantics { this.selected = selected }
            .onGloballyPositioned { bounds[0] = it.boundsInWindow().roundToIntRect()
                BrushGroupToolDrag.register(kind, androidx.compose.ui.geometry.Rect(it.positionOnScreen(), it.size.toSize())) }
            .background(if (selected || receiving) SageContainer else Color.Transparent)
            .then(if (receiving) Modifier.border(1.dp, Accent, RoundedCornerShape(8.dp)) else Modifier)
            .clickable { if (selected) openBrushPopup(kind.engineTool, bounds[0], side) else rail.choose(kind) },
            contentAlignment = Alignment.Center) {
            Icon(brushKindIcon(kind), label, Modifier.size(20.dp), tint = Ink)
        }
    }
}
