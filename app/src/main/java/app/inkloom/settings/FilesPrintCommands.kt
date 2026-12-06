package app.inkloom.settings

/** CSP's File, Layer > File object, Window and Help commands of the files-and-print package. */
object FilesPrintCommands {
    const val PASTE_FILE_OBJECT = "layer.pasteFileObject"
    const val PATTERN_FROM_IMAGE = "file.importPattern"
    const val PRINT_SETTINGS = "file.printSettings"
    const val PRINT = "file.print"
    const val REGISTER_WORKSPACE_MATERIAL = "window.registerWorkspaceMaterial"
    const val ITEM_BANK = "window.itemBank"
    const val HELP_MANUAL = "help.manual"
    const val HELP_GETTING_STARTED = "help.gettingStarted"
    const val HELP_SUPPORT = "help.support"
    const val HELP_WHATS_NEW = "help.whatsNew"
    const val HELP_TUTORIALS = "help.tutorials"
    const val NEXT_CANVAS = "window.nextCanvas"
    const val PREVIOUS_CANVAS = "window.previousCanvas"
    /** CSP's about and version: About Clip Studio Paint and Version information. */
    const val HELP_ABOUT = ExtraCommandCatalog.PREFIX + "about"
    const val HELP_VERSION = ExtraCommandCatalog.PREFIX + "version"

    /** The Help menu, in CSP's order: the command id, English and Chinese names. */
    val helpMenu: List<Triple<String, String, String>> = listOf(
        Triple(HELP_MANUAL, "Instruction manual", "使用说明书"),
        Triple(HELP_GETTING_STARTED, "Getting started", "入门"),
        Triple(HELP_TUTORIALS, "Tutorials", "教程"),
        Triple(HELP_SUPPORT, "Support", "支持"),
        Triple(HELP_WHATS_NEW, "What's new", "新功能"),
        Triple(HELP_VERSION, "Version information", "版本信息"),
        Triple(HELP_ABOUT, "About Inkloom", "关于 Inkloom"),
    )

    val specs: List<CommandSpec> = listOf(
        CommandSpec(PASTE_FILE_OBJECT, ShortcutCategory.LAYERS, "Paste as file object", "作为文件对象粘贴"),
        CommandSpec(PATTERN_FROM_IMAGE, ShortcutCategory.FILE, "Import pattern from image", "从图像导入图案"),
        CommandSpec(PRINT_SETTINGS, ShortcutCategory.FILE, "Print settings", "打印设置"),
        CommandSpec(PRINT, ShortcutCategory.FILE, "Print", "打印"),
        CommandSpec(REGISTER_WORKSPACE_MATERIAL, ShortcutCategory.PANELS, "Register workspace as material", "将工作区登录为素材"),
        CommandSpec(ITEM_BANK, ShortcutCategory.PANELS, "Item Bank", "物品库"),
        CommandSpec(NEXT_CANVAS, ShortcutCategory.PANELS, "Next canvas", "下一个画布"),
        CommandSpec(PREVIOUS_CANVAS, ShortcutCategory.PANELS, "Previous canvas", "上一个画布"),
    ) + helpMenu.map { (id, en, zh) -> CommandSpec(id, ShortcutCategory.PANELS, en, zh) }
}
