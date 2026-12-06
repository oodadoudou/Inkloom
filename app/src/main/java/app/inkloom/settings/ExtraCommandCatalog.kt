package app.inkloom.settings

/**
 * CSP's commands that have no menu item (its shortcut file's Options, Tool property and colour
 * ids), and the few small menu commands Inkloom lacked. Ids are "csp." and CSP's own id.
 */
object ExtraCommandCatalog {
    const val PREFIX = "cmd."
    fun id(commandKey: String): String = PREFIX + commandKey

    val SIZE_PREVIOUS = id("toolsizeprevious")
    val SIZE_NEXT = id("toolsizenext")
    val SUBTOOL_PREVIOUS = id("subtoolprevioussubtool")
    val SUBTOOL_NEXT = id("subtoolnextsubtool")
    val SUBTOOL_PREVIOUS_GROUP = id("subtoolpreviousgroup")
    val SUBTOOL_NEXT_GROUP = id("subtoolnextgroup")
    val SUBTOOL_LOCK = id("subtoollock")
    val SUBTOOL_RESET = id("subtoolreset")
    val SUBTOOL_SET_INITIAL = id("subtoolsettoinitial")
    val CHANGE_CURRENT_COLOR = id("applicationchangecurrentcolor")
    val CHANGE_COLOR_TRANSPARENT = id("applicationchangecolortransparent")
    val NEXT_COLOR = id("applicationchangenextcolor")
    val MAIN_COLOR = id("applicationchangemaincolor")
    val SUB_COLOR = id("applicationchangesubcolor")
    val MAIN_AND_TRANSPARENT = id("applicationchangemaincolorandtransparent")
    val SUB_AND_TRANSPARENT = id("applicationchangesubcolorandtransparent")
    val RESET_COLORS = id("applicationresetmainandsubcolor")
    val CUT_AND_PASTE = id("editcutandpaste")
    val COPY_AND_PASTE = id("editcopyandpaste")
    val FILL_ANTI_ALIAS = id("toolfillantialias")
    val FILL_CONTIGUOUS = id("toolfillcontinuouspixel")
    val FILL_CLOSE_GAP = id("toolfilluseclosegap")
    val FILL_AREA_SCALING = id("toolfilluseexpand")
    val LAYER_TO_FRONT = "layer.toFront"
    val LAYER_TO_BACK = "layer.toBack"
    val LAYER_FORWARD = "layer.forward"
    val PALETTE_COLOR_ON_FOLDER = "layer.paletteColorOnFolder"
    val PALETTE_COLOR_ON_CANVAS = "layer.paletteColorOnCanvas"
    val LAYER_BACKWARD = "layer.backward"
    val VIEW_ROTATE_90 = "view.rotate90"
    val VIEW_ROTATE_180 = "view.rotate180"
    val VIEW_ROTATE_270 = "view.rotate270"
    val VIEW_RESET_ROTATE_FLIP = "view.resetRotateFlip"
    val PREVIOUS_TIMELINE = "animation.previousTimeline"
    val NEXT_TIMELINE = "animation.nextTimeline"
    val DELETE_ALL_KEYFRAMES = "animation.deleteAllKeyframes"
    val VECTOR_ERASER = id("toolbrushusevectoreraser")
    val REFER_LAYER = id("toolbrushusereferlayer")
    val GESTURE_TOGGLE = id("applicationtogglegesture")
    val RULER_ROTATE_CENTER = id("canvasrulersetrotatecenter")
    val LAYER_PROPERTY_DEFAULT = id("layerpropertyregistdefault")

    /** CSP's Tablet and gesture / Tablet only / Gesture only. */
    val tabletModes: Map<String, TabletInputMode> = mapOf(
        id("applicationtabletandgesture") to TabletInputMode.TABLET_AND_GESTURE,
        id("applicationtabletonly") to TabletInputMode.TABLET_ONLY,
        id("applicationgestureonly") to TabletInputMode.GESTURE_ONLY,
    )

    /** CSP's Opacity 10% … 100%: the command id to the opacity it sets. */
    val opacities: Map<String, Float> = (10..100 step 10).associate { id("toolopacity$it") to it / 100f }

    /** CSP's anti-aliasing commands to the brush's mode (0 none … 3 strong). */
    val antiAliasModes: Map<String, Int> =
        listOf("toolantialiasno", "toolantialiasweak", "toolantialiasmiddle", "toolantialiasstrong").withIndex().associate { (i, it) -> id(it) to i }

    val selectionModes: Map<String, SelectionMode> = mapOf(
        id("toolselectcreatenew") to SelectionMode.REPLACE, id("toolselectcreateadd") to SelectionMode.ADD,
        id("toolselectcreatesubtract") to SelectionMode.SUBTRACT, id("toolselectcreatemultiply") to SelectionMode.INTERSECT,
    )

    val vectorEraseModes: Map<String, app.inkloom.document.VectorEraseMode> = mapOf(
        id("toolbrushvectoreraserpart") to app.inkloom.document.VectorEraseMode.TOUCHED_AREA,
        id("toolbrushvectorerasertrim") to app.inkloom.document.VectorEraseMode.UP_TO_INTERSECTION,
        id("toolbrushvectoreraserwhole") to app.inkloom.document.VectorEraseMode.WHOLE_LINE,
    )

    /** Canvas scroll: the command id to the screen direction (x, y) it moves the view. */
    val scrolls: Map<String, Pair<Int, Int>> = mapOf(
        id("canvasscrollleft") to (-1 to 0), id("canvasscrollright") to (1 to 0),
        id("canvasscrollup") to (0 to -1), id("canvasscrolldown") to (0 to 1),
    )

    val rulerSteps: Map<String, app.inkloom.document.RulerNudge.Step> = app.inkloom.document.RulerNudge.Step.entries.associateBy { step ->
        id(when (step) {
            app.inkloom.document.RulerNudge.Step.LEFT -> "canvasrulermoveleft"
            app.inkloom.document.RulerNudge.Step.RIGHT -> "canvasrulermoveright"
            app.inkloom.document.RulerNudge.Step.UP -> "canvasrulermoveup"
            app.inkloom.document.RulerNudge.Step.DOWN -> "canvasrulermovedown"
            app.inkloom.document.RulerNudge.Step.CLOCKWISE -> "canvasrulerrotateclockwise"
            app.inkloom.document.RulerNudge.Step.COUNTERCLOCKWISE -> "canvasrulerrotatecounterclockwise"
            app.inkloom.document.RulerNudge.Step.EXPAND -> "canvasrulerexpand"
            app.inkloom.document.RulerNudge.Step.SHRINK -> "canvasrulershrink"
        })
    }

    /** Vanishing point snap: the command id to (point index, exclusive); index -1 is all. */
    val vanishingSnaps: Map<String, Pair<Int, Boolean>> = buildMap {
        for (n in 1..3) {
            put(id("canvasvanishtogglesnap$n"), n - 1 to false)
            put(id("canvasvanishexclusivesnap$n"), n - 1 to true)
        }
        put(id("canvasvanishtogglesnapall"), -1 to false)
    }

    /** Layer property effects: border, tone, reduce colours, texture. */
    val layerProperties: Map<String, String> = mapOf(
        id("layerpropuseedge") to "border", id("layerpropusetone") to "tone",
        id("layerpropusereducecolor") to "decrease", id("layerpropusetexturemap") to "texture",
        id("layerpropuseline") to "line",
    )

    val viewRotations: Map<String, Float> = mapOf(VIEW_ROTATE_90 to 90f, VIEW_ROTATE_180 to 180f, VIEW_ROTATE_270 to 270f)

    private fun spec(id: String, category: ShortcutCategory, en: String, zh: String) = CommandSpec(id, category, en, zh)

    private val brushOptionNames: Map<String, Pair<String, String>> = mapOf(
        "toolpressuretosize" to ("Size pressure" to "尺寸笔压"),
        "toolpressuretoflow" to ("Density pressure" to "浓度笔压"),
        "toolbrushhardnessminus" to ("Hardness −" to "硬度 −"), "toolbrushhardnessplus" to ("Hardness +" to "硬度 +"),
        "toolbrushflowminus" to ("Brush density −" to "笔刷浓度 −"), "toolbrushflowplus" to ("Brush density +" to "笔刷浓度 +"),
        "toolbrushthicknessminus" to ("Thickness −" to "厚度 −"), "toolbrushthicknessplus" to ("Thickness +" to "厚度 +"),
        "toolbrushrotationcounterclockwise" to ("Rotate brush left" to "笔刷向左旋转"),
        "toolbrushrotationclockwise" to ("Rotate brush right" to "笔刷向右旋转"),
        "toolbrushspraysizeminus" to ("Particle size −" to "粒子尺寸 −"), "toolbrushspraysizeplus" to ("Particle size +" to "粒子尺寸 +"),
        "toolbrushusewatercolor" to ("Color mixing" to "混色"),
        "toolbrushmixcolorminus" to ("Amount of paint −" to "颜料量 −"), "toolbrushmixcolorplus" to ("Amount of paint +" to "颜料量 +"),
        "toolbrushmixalphaminus" to ("Density of paint −" to "颜料浓度 −"), "toolbrushmixalphaplus" to ("Density of paint +" to "颜料浓度 +"),
        "toolbrushmixcolorextensionminus" to ("Color stretch −" to "色延伸 −"), "toolbrushmixcolorextensionplus" to ("Color stretch +" to "色延伸 +"),
        "toolbrushusewateredge" to ("Watercolor edge" to "水彩边界"),
        "toolflickerreductionminus" to ("Stabilization −" to "防抖 −"), "toolflickerreductionplus" to ("Stabilization +" to "防抖 +"),
        "toolbrushuserevision" to ("Post correction" to "后期修正"),
        "toolbrushrevisionminus" to ("Post correction −" to "后期修正 −"), "toolbrushrevisionplus" to ("Post correction +" to "后期修正 +"),
        "toolbrushusevectormagnet" to ("Vector magnet" to "矢量吸附"),
        "toolbrushvectormagnetminus" to ("Vector magnet −" to "矢量吸附 −"), "toolbrushvectormagnetplus" to ("Vector magnet +" to "矢量吸附 +"),
        "toolinouttosize" to ("Taper: brush size" to "入峰和出峰：笔刷尺寸"),
        "toolinouttoflow" to ("Taper: brush density" to "入峰和出峰：笔刷浓度"),
        "toolusein" to ("Starting" to "入峰"), "tooluseout" to ("Ending" to "出峰"),
    ) + (10..100 step 10).associate { "toolbrushflow$it" to ("Brush density $it%" to "笔刷浓度 $it%") }

    val commands: List<CommandSpec> = buildList {
        val b = ShortcutCategory.BRUSH_ADJUSTMENTS
        add(spec(SIZE_PREVIOUS, b, "Previous brush size", "上一个笔刷尺寸"))
        add(spec(SIZE_NEXT, b, "Next brush size", "下一个笔刷尺寸"))
        opacities.forEach { (id, v) -> add(spec(id, b, "Opacity ${(v * 100).toInt()}%", "不透明度 ${(v * 100).toInt()}%")) }
        brushOptionNames.forEach { (key, names) -> add(spec(id(key), b, names.first, names.second)) }
        listOf("None" to "无", "Weak" to "弱", "Medium" to "中", "Strong" to "强").zip(antiAliasModes.keys).forEach { (names, id) ->
            add(spec(id, b, "Anti-aliasing: ${names.first}", "抗锯齿：${names.second}"))
        }
        listOf("Pinch level −" to "收束程度 −", "Pinch level +" to "收束程度 +", "Pinch range −" to "收束范围 −", "Pinch range +" to "收束范围 +")
            .zip(listOf("toolvectorpinchlevelminus", "toolvectorpinchlevelplus", "toolvectorpinchareaminus", "toolvectorpinchareaplus"))
            .forEach { (names, key) -> add(spec(id(key), b, names.first, names.second)) }
        listOf("Touched area" to "接触部分", "Up to intersection" to "到交点", "Whole line" to "整条线").zip(vectorEraseModes.keys).forEach { (names, id) ->
            add(spec(id, b, "Vector eraser: ${names.first}", "矢量橡皮擦：${names.second}"))
        }
        add(spec(VECTOR_ERASER, b, "Vector eraser", "矢量橡皮擦"))
        add(spec(REFER_LAYER, b, "Refer other layers", "参照其他图层"))
        val e = ShortcutCategory.EDITING
        add(spec(FILL_ANTI_ALIAS, e, "Fill anti-aliasing", "填充抗锯齿"))
        add(spec(FILL_CONTIGUOUS, e, "Contiguous pixels", "仅参照连续像素"))
        add(spec(FILL_CLOSE_GAP, e, "Close gap", "封闭间隙"))
        add(spec(FILL_AREA_SCALING, e, "Area scaling", "区域扩缩"))
        listOf("New selection" to "新建选区", "Add to selection" to "添加到选区", "Delete selection" to "从选区删除", "Select within selection" to "在选区内选择")
            .zip(selectionModes.keys).forEach { (names, id) -> add(spec(id, e, names.first, names.second)) }
        add(spec(CHANGE_CURRENT_COLOR, e, "Switch main/sub color", "切换主色/辅色"))
        add(spec(CHANGE_COLOR_TRANSPARENT, e, "Switch drawing color/transparent", "切换绘画色/透明色"))
        add(spec(NEXT_COLOR, e, "Next drawing color", "下一个绘画色"))
        add(spec(MAIN_COLOR, e, "Main color", "主色"))
        add(spec(SUB_COLOR, e, "Sub color", "辅色"))
        add(spec(MAIN_AND_TRANSPARENT, e, "Switch main color/transparent", "切换主色/透明色"))
        add(spec(SUB_AND_TRANSPARENT, e, "Switch sub color/transparent", "切换辅色/透明色"))
        add(spec(RESET_COLORS, e, "Reset main and sub colors", "重置主色和辅色"))
        add(spec(CUT_AND_PASTE, e, "Cut and paste", "剪切并粘贴"))
        add(spec(COPY_AND_PASTE, e, "Copy and paste", "复制并粘贴"))
        val t = ShortcutCategory.TOOLS
        add(spec(SUBTOOL_PREVIOUS, t, "Previous sub tool", "上一个辅助工具"))
        add(spec(SUBTOOL_NEXT, t, "Next sub tool", "下一个辅助工具"))
        add(spec(SUBTOOL_PREVIOUS_GROUP, t, "Previous sub tool group", "上一个辅助工具组"))
        add(spec(SUBTOOL_NEXT_GROUP, t, "Next sub tool group", "下一个辅助工具组"))
        add(spec(SUBTOOL_LOCK, t, "Lock sub tool", "锁定辅助工具"))
        add(spec(SUBTOOL_RESET, t, "Reset sub tool", "复位辅助工具"))
        add(spec(SUBTOOL_SET_INITIAL, t, "Register as initial setting", "登录为初始设置"))
        val c = ShortcutCategory.CANVAS
        listOf("Scroll left" to "向左滚动", "Scroll right" to "向右滚动", "Scroll up" to "向上滚动", "Scroll down" to "向下滚动")
            .zip(scrolls.keys).forEach { (names, id) -> add(spec(id, c, names.first, names.second)) }
        listOf("Move ruler left" to "尺规向左移动", "Move ruler right" to "尺规向右移动", "Move ruler up" to "尺规向上移动",
            "Move ruler down" to "尺规向下移动", "Rotate ruler right" to "尺规向右旋转", "Rotate ruler left" to "尺规向左旋转",
            "Enlarge ruler" to "放大尺规", "Reduce ruler" to "缩小尺规").zip(rulerSteps.keys).forEach { (names, id) -> add(spec(id, c, names.first, names.second)) }
        vanishingSnaps.forEach { (id, target) ->
            val (index, exclusive) = target
            val (en, zh) = when {
                index < 0 -> "Snap to all vanishing points" to "吸附到所有消失点"
                exclusive -> "Snap to vanishing point ${index + 1} only" to "仅吸附到消失点 ${index + 1}"
                else -> "Snap to vanishing point ${index + 1}" to "吸附到消失点 ${index + 1}"
            }
            add(spec(id, c, en, zh))
        }
        add(spec(VIEW_ROTATE_90, c, "Rotate view 90°", "视图旋转 90°"))
        add(spec(VIEW_ROTATE_180, c, "Rotate view 180°", "视图旋转 180°"))
        add(spec(VIEW_ROTATE_270, c, "Rotate view 270°", "视图旋转 270°"))
        add(spec(VIEW_RESET_ROTATE_FLIP, c, "Reset rotate/flip", "复位旋转/翻转"))
        add(spec(RULER_ROTATE_CENTER, c, "Set rotation center of ruler", "设置尺规的旋转中心"))
        listOf("Tablet and gesture" to "数位板和手势", "Tablet only" to "仅数位板", "Gesture only" to "仅手势")
            .zip(tabletModes.keys).forEach { (names, id) -> add(spec(id, c, names.first, names.second)) }
        add(spec(GESTURE_TOGGLE, c, "Touch gesture", "触控手势"))
        val l = ShortcutCategory.LAYERS
        listOf("Border effect" to "边缘效果", "Tone" to "网点", "Reduce colors" to "减色", "Texture" to "纹理", "Extract line" to "提取线条")
            .zip(layerProperties.keys).forEach { (names, id) -> add(spec(id, l, "Layer property: ${names.first}", "图层属性：${names.second}")) }
        add(spec(LAYER_TO_FRONT, l, "Bring to front", "移到最前面"))
        add(spec(LAYER_TO_BACK, l, "Send to back", "移到最后面"))
        add(spec(LAYER_FORWARD, l, "Bring forward", "上移一层"))
        add(spec(LAYER_BACKWARD, l, "Send backward", "下移一层"))
        add(spec(PALETTE_COLOR_ON_FOLDER, l, "Display palette color in parent folder", "在父文件夹中显示图层颜色标签"))
        add(spec(PALETTE_COLOR_ON_CANVAS, l, "Display palette color on canvas", "在画布上显示图层颜色标签"))
        add(spec(LAYER_PROPERTY_DEFAULT, l, "Register layer property as default", "将图层属性登录为默认设置"))
        val a = ShortcutCategory.ANIMATION
        add(spec(PREVIOUS_TIMELINE, a, "Previous timeline", "上一个时间轴"))
        add(spec(NEXT_TIMELINE, a, "Next timeline", "下一个时间轴"))
        add(spec(DELETE_ALL_KEYFRAMES, a, "Delete all keyframes", "删除所有关键帧"))
    }

    /** CSP's brush option commands, by Inkloom id. */
    fun isBrushOption(id: String): Boolean = app.inkloom.brushpresetv5.BrushOptionCommands.change(id) != null
}
