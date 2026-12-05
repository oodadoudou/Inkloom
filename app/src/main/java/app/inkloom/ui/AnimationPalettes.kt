package app.inkloom.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationCelNavigation
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.document.PreparedPageGeometry
import app.inkloom.settings.AppSettings
import app.inkloom.settings.AutoActions
import app.inkloom.settings.EditorPanel
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk

/** Set while a dialog's content is laid out in a docked palette, so [StudioDialog] draws no window. */
internal val LocalDialogInPalette = staticCompositionLocalOf { false }

/** A dialog's body filling its palette; dialogs opened from inside it are windows again. */
@Composable
internal fun PaletteDialogBody(text: (@Composable () -> Unit)?) {
    Box(Modifier.fillMaxSize().padding(8.dp)) {
        CompositionLocalProvider(LocalDialogInPalette provides false) { text?.invoke() }
    }
}

/** What the animation palettes need from the editor. */
internal class AnimationPaletteHost(
    val page: InkPage,
    val assets: DocumentAssetService,
    val activeLayerId: String,
    val commands: EditorCommandHost,
    val settings: AppSettings,
    val onSettingsChange: (AppSettings) -> Unit,
    val onEdit: TimelineEdit,
    val onSelectCel: (String) -> Unit,
    val onCameraFrame: (FloatArray?) -> Unit,
    val runPrepared: ((InkPage) -> PreparedPageGeometry) -> Unit,
)

/**
 * CSP's Timeline, Animation Cels and Auto Action palettes, dockable like the others: the timeline
 * and the light table of the animation folder being drawn in, and the auto action list.
 */
@Composable
internal fun AnimationPalette(panel: EditorPanel, host: AnimationPaletteHost) {
    val language = host.settings.language
    fun tr(en: String, zh: String) = language.text(en, zh)
    val folder = AnimationCelNavigation.target(host.page.layers, host.activeLayerId, null)
    when (panel) {
        EditorPanel.AUTO_ACTIONS -> CompositionLocalProvider(LocalDialogInPalette provides true) {
            val commands = host.commands
            AutoActionsDialog(host.settings, commands.autoActionSet, { commands.autoActionSet = it },
                { actions, sets -> host.onSettingsChange(host.settings.copy(autoActions = AutoActions.normalize(actions), autoActionSets = AutoActions.normalizeSets(sets))) },
                { id, from -> commands.play(id, from) }, { commands.startRecording() }, {})
        }
        EditorPanel.TIMELINE -> if (folder == null) {
            if (MediaTimeline.has(host.page)) MediaOnlyTimeline(host.page, host.onEdit, host.commands.animationPlay, ::tr) else NoAnimationFolder(::tr)
        } else CompositionLocalProvider(LocalDialogInPalette provides true) {
            AnimationTimelineDialog(host.page, folder.id, host.assets, language, onEdit = host.onEdit, onSelectCel = host.onSelectCel, onDismiss = {},
                runPrepared = host.runPrepared, selectedLayerId = host.activeLayerId, onCameraFrame = host.onCameraFrame, play = host.commands.animationPlay)
        }
        else -> {
            val animation = folder?.animation
            if (folder == null || animation == null) NoAnimationFolder(::tr)
            else Column(Modifier.fillMaxSize().padding(8.dp).verticalScroll(rememberScrollState())) {
                AnimationLightTableSection(host.page, folder.id, animation, host.activeLayerId, host.commands.animationPlay, ::tr, animationEdit(host.onEdit))
            }
        }
    }
}

@Composable
private fun NoAnimationFolder(tr: (String, String) -> String) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Text(tr("No animation folder", "没有动画文件夹"), color = MutedInk)
}
