package app.inkloom.settings

/** CSP's Animation menu items added with the clips: Edit track, Graph editor, Playback settings, Timeline and Show animation cels. */
object AnimationMenuCatalog {
    const val CREATE_CELS = "animation.createCorrespondingCels"
    const val MERGE_CLIPS = "animation.mergeClips"
    const val SPLIT_CLIP = "animation.splitClip"
    const val GRAPH_SNAP_X = "animation.graphSnapX"
    const val GRAPH_SNAP_Y = "animation.graphSnapY"
    const val SPLIT_CURVE = "animation.splitCurve"
    const val PLAY_REAL_TIME = "animation.playRealTime"
    const val PLAY_ALL_FRAMES = "animation.playAllFrames"
    const val RENDER_CAMERA = "animation.renderCamera"
    const val RENDER_BEFORE_PLAYBACK = "animation.renderBeforePlayback"
    const val PRIORITIZE_SPEED = "animation.prioritizeSpeed"
    const val PRIORITIZE_QUALITY = "animation.prioritizeQuality"
    const val ENABLE_TIMELINE = "animation.enableTimeline"
    const val SHOW_ALL_LAYER_BORDERS = "animation.showAllLayerBorders"
    const val CHECK_SURROUNDING_CELS = "animation.checkSurroundingCels"
    const val SHOW_CAMERA_PATH = "animation.showCameraPath"
    const val SET_FIRST_FRAME = "animation.setFirstDisplayedFrame"
    const val SET_LAST_FRAME = "animation.setLastDisplayedFrame"

    val commands: List<CommandSpec> = listOf(
        CommandSpec(CREATE_CELS, ShortcutCategory.ANIMATION, "Create all corresponding cels", "创建支持的所有赛璐"),
        CommandSpec(MERGE_CLIPS, ShortcutCategory.ANIMATION, "Merge clips", "合并片段"),
        CommandSpec(SPLIT_CLIP, ShortcutCategory.ANIMATION, "Split clip", "分割片段"),
        CommandSpec(GRAPH_SNAP_X, ShortcutCategory.ANIMATION, "Snap to X axis", "对齐到 X 轴"),
        CommandSpec(GRAPH_SNAP_Y, ShortcutCategory.ANIMATION, "Snap to Y axis", "对齐到 Y 轴"),
        CommandSpec(SPLIT_CURVE, ShortcutCategory.ANIMATION, "Split curve before and after keyframe", "在关键帧前后分割曲线"),
        CommandSpec(PLAY_REAL_TIME, ShortcutCategory.ANIMATION, "Play in real time", "实时播放"),
        CommandSpec(PLAY_ALL_FRAMES, ShortcutCategory.ANIMATION, "Play all frames", "播放所有帧"),
        CommandSpec(RENDER_CAMERA, ShortcutCategory.ANIMATION, "Render 2D camera", "渲染 2D 摄像机"),
        CommandSpec(RENDER_BEFORE_PLAYBACK, ShortcutCategory.ANIMATION, "Render before starting playback", "播放前渲染"),
        CommandSpec(PRIORITIZE_SPEED, ShortcutCategory.ANIMATION, "Prioritize speed", "速度优先"),
        CommandSpec(PRIORITIZE_QUALITY, ShortcutCategory.ANIMATION, "Prioritize quality", "画质优先"),
        CommandSpec(ENABLE_TIMELINE, ShortcutCategory.ANIMATION, "Enable timeline", "启用时间轴"),
        CommandSpec(SHOW_ALL_LAYER_BORDERS, ShortcutCategory.ANIMATION, "Show all layer borders", "显示所有图层的边框"),
        CommandSpec(SHOW_CAMERA_PATH, ShortcutCategory.ANIMATION, "Show camera path", "显示摄像机路径"),
        CommandSpec(SET_FIRST_FRAME, ShortcutCategory.ANIMATION, "Set as first displayed frame", "设为开始帧"),
        CommandSpec(SET_LAST_FRAME, ShortcutCategory.ANIMATION, "Set as last displayed frame", "设为结束帧"),
        CommandSpec(CHECK_SURROUNDING_CELS, ShortcutCategory.ANIMATION, "Check previous and next cels with keys", "通过按键确认前后赛璐"),
    )
}
