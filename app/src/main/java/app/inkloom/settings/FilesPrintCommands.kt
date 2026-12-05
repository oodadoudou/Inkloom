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

    val specs: List<CommandSpec> = listOf(
        CommandSpec(PASTE_FILE_OBJECT, ShortcutCategory.LAYERS, "Paste as file object", "作为文件对象粘贴"),
        CommandSpec(PATTERN_FROM_IMAGE, ShortcutCategory.FILE, "Import pattern from image", "从图像导入图案"),
        CommandSpec(PRINT_SETTINGS, ShortcutCategory.FILE, "Print settings", "打印设置"),
        CommandSpec(PRINT, ShortcutCategory.FILE, "Print", "打印"),
        CommandSpec(REGISTER_WORKSPACE_MATERIAL, ShortcutCategory.PANELS, "Register workspace as material", "将工作区登录为素材"),
        CommandSpec(ITEM_BANK, ShortcutCategory.PANELS, "Item Bank", "物品库"),
        CommandSpec(HELP_MANUAL, ShortcutCategory.PANELS, "Instruction manual", "使用说明书"),
        CommandSpec(HELP_GETTING_STARTED, ShortcutCategory.PANELS, "Getting started", "入门"),
        CommandSpec(HELP_SUPPORT, ShortcutCategory.PANELS, "Support", "支持"),
        CommandSpec(HELP_WHATS_NEW, ShortcutCategory.PANELS, "What's new", "新功能"),
    )
}
