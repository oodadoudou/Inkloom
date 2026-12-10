package app.inkloom.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import app.inkloom.color.MixingBoard

/** One color workspace across popup hosts and configuration changes; never retains an Activity. */
internal class ColorStudioState(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("inkloom_color_palette", Context.MODE_PRIVATE)
    private val mixingSession = lazy { ColorMixingSession(application) }
    val mixing by mixingSession
    var tab by mutableIntStateOf(preferences.getInt("studioTab", 0).coerceIn(0, 4))
        private set
    var mixingTool by mutableStateOf(MixingBoard.Tool.entries.getOrElse(preferences.getInt("mixTool", 0)) { MixingBoard.Tool.PAINT })
        private set
    var mixingRadius by mutableFloatStateOf(preferences.getFloat("mixRadius", 12f).coerceIn(2f, 48f))
        private set

    private val channelDrafts = mutableMapOf<Boolean, MutableState<ColorPickerDraft>>()
    fun draftState(secondary: Boolean, color: Int): MutableState<ColorPickerDraft> =
        channelDrafts.getOrPut(secondary) { mutableStateOf(ColorPickerDraft.fromColor(color)) }

    fun selectTab(value: Int) { tab = value.coerceIn(0, 4); preferences.edit { putInt("studioTab", tab) } }
    fun selectTool(value: MixingBoard.Tool) { mixingTool = value; preferences.edit { putInt("mixTool", value.ordinal) } }
    fun setRadius(value: Float) { mixingRadius = value.coerceIn(2f, 48f); preferences.edit { putFloat("mixRadius", mixingRadius) } }
    private var scratchSession: Pair<String, ColorMixingSession>? = null
    /**
     * The colour scratch pad of [documentId], kept by [store]. Opening another file's pad closes this
     * one; strokes it was still writing are saved to its own file.
     */
    fun scratch(documentId: String, store: () -> MixingBoardStore): ColorMixingSession {
        scratchSession?.takeIf { it.first == documentId }?.let { return it.second }
        scratchSession?.second?.close()
        return ColorMixingSession(store(), MixingBoard(SCRATCH_WIDTH, SCRATCH_HEIGHT)).also { scratchSession = documentId to it }
    }
    override fun onCleared() {
        scratchSession?.second?.close()
        if (mixingSession.isInitialized()) mixing.close()
        super.onCleared()
    }
}

/** The colour scratch pad: wide and low, as the part of a palette column it is shown in. */
internal const val SCRATCH_WIDTH = 384
internal const val SCRATCH_HEIGHT = 192

internal val LocalColorStudioState = staticCompositionLocalOf<ColorStudioState> {
    error("Color palettes require the owning color workspace")
}
