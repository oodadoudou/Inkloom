package app.inkloom.settings

/** CSP's audio and movie commands: File > Import, File > New from video, Export animation > Audio and the Animation menu's audio items. */
object MediaCommands {
    const val IMPORT_AUDIO = "file.importAudio"
    const val NEW_AUDIO_LAYER = "animation.newAudioLayer"
    const val IMPORT_MOVIE = "file.importMovie"
    const val NEW_FROM_VIDEO = "file.newFromVideo"
    const val EXPORT_AUDIO = "file.exportAudio"
    const val PLAY_AUDIO_WHEN_MOVING = "animation.playAudioWhenMovingFrames"

    val specs: List<CommandSpec> = listOf(
        CommandSpec(IMPORT_AUDIO, ShortcutCategory.FILE, "Import audio", "导入音频"),
        CommandSpec(NEW_AUDIO_LAYER, ShortcutCategory.LAYERS, "New audio layer", "新建音频图层"),
        CommandSpec(IMPORT_MOVIE, ShortcutCategory.FILE, "Import movie", "导入影片"),
        CommandSpec(NEW_FROM_VIDEO, ShortcutCategory.FILE, "New from video", "从视频新建"),
        CommandSpec(EXPORT_AUDIO, ShortcutCategory.FILE, "Export audio", "导出音频"),
        CommandSpec(PLAY_AUDIO_WHEN_MOVING, ShortcutCategory.PANELS, "Play audio when moving frames", "移动帧时播放音频"),
    )
}
