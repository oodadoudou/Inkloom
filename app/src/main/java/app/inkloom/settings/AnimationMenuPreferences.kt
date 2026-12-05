package app.inkloom.settings

import kotlinx.serialization.Serializable

/** CSP's Preferences > Animation > How to paste to cels. */
@Serializable
enum class CelPasteMethod { SELECTED_LAYER, NEW_LAYER }

/** CSP's Preferences > Animation > Camera path > Show these layers. */
@Serializable
enum class CameraPathTarget { EDITING_LAYERS, CAMERA }

/**
 * The Animation menu's switches that are not kept with a page (Playback settings, Graph editor snap,
 * Show all layer borders) and the Preferences > Animation rows Inkloom lacked, with CSP's defaults.
 */
@Serializable
data class AnimationMenuPreferences(
    /** Playback settings: Play all frames (every frame, slower) instead of Play in real time (frames may drop). */
    val playAllFrames: Boolean = false,
    val renderBeforePlayback: Boolean = false,
    /** Prioritize quality instead of Prioritize speed. */
    val prioritizeQuality: Boolean = false,
    val graphSnapX: Boolean = false,
    val graphSnapY: Boolean = false,
    val showAllLayerBorders: Boolean = false,
    val borderColor: Long = 0xFF2DB84CL,
    val borderOpacity: Float = .3f,
    val pasteToCel: CelPasteMethod = CelPasteMethod.SELECTED_LAYER,
    val pathTarget: CameraPathTarget = CameraPathTarget.CAMERA,
    /** Display in different colors: the first frame in [pathFirstColor], the last in [pathFinalColor], a gradient between. */
    val pathDifferentColors: Boolean = false,
    val pathFirstColor: Long = 0xFFE5484DL,
    val pathFinalColor: Long = 0xFF2F62E0L,
    /** Show lines: the field guides' corners joined frame to frame. */
    val pathLines: Boolean = true,
    /** CSP's Animation > Play audio when moving frames: moving to a frame plays that frame's sound. */
    val playAudioWhenMovingFrames: Boolean = false,
    /** CSP's Edit timeline tool, Click: Next (TimeLineNext) or Previous. */
    val editTimelineNext: Boolean = true,
    /** CSP's Edit timeline tool, Drag: Left for previous, right for next (TimeLineDragType, on). */
    val editTimelineDrag: Boolean = true,
)
