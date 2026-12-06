package app.inkloom.document.clip

import app.inkloom.document.AdjustmentCurvePoint
import app.inkloom.document.GradientColorStop
import app.inkloom.document.InkLayer
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.InkPage
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerMask
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerRole
import app.inkloom.document.MaskTileSurfaceRef
import app.inkloom.document.PageBackground
import java.io.File

/**
 * A synthetic page for the writer tests and for sample files opened in a .clip editor: 600 × 530 px (not a
 * multiple of 256, so edge blocks and odd mip sizes are exercised), cream paper, a draft layer,
 * a masked folder (mask off) holding a base, a clipped multiply layer at 50 % and a soft-masked
 * layer, a closed pass-through folder with a locked, transparency-locked red-tagged layer, and a
 * hidden reference layer; names in Chinese and Japanese.
 *
 * Pixels are functions of (x, y), premultiplied ARGB; [source] serves them to the writer and
 * composites a preview with normal and multiply blending, clipping, opacity and masks.
 */
object ClipSamplePage {
    const val WIDTH = 600
    const val HEIGHT = 530
    const val PAPER = 0xFFF4EBDDL

    private fun ref(id: String) = MaskTileSurfaceRef("mask/$id", id, WIDTH, HEIGHT, 128, 1, 0, 1)

    val folderId = "folder"
    val passId = "pass"

    val page: InkPage = InkPage(width = WIDTH.toFloat(), height = HEIGHT.toFloat(), dpi = 350f,
        background = PageBackground.Paper(colorArgb = PAPER),
        layers = listOf(
            InkLayer(id = "paper", name = "紙張", role = LayerRole.BACKGROUND),
            InkLayer(id = "draft", name = "下書き 草稿", draft = true),
            InkLayer(id = "base", name = "base 底色", parentId = folderId),
            InkLayer(id = "shade", name = "影 multiply", parentId = folderId, blendMode = LayerBlendMode.MULTIPLY, opacity = .5f, clippedToBelow = true),
            InkLayer(id = "masked", name = "マスク 蒙版", parentId = folderId, mask = LayerMask(surface = ref("masked"))),
            InkLayer(id = folderId, name = "フォルダー 文件夹", role = LayerRole.FOLDER, mask = LayerMask(enabled = false, surface = ref("folder"))),
            InkLayer(id = "locked", name = "鎖 locked", parentId = passId, locked = true, alphaLock = true, paletteColor = LayerPaletteColor.RED),
            InkLayer(id = passId, name = "通過 pass", role = LayerRole.FOLDER, passThrough = true, collapsed = true),
            InkLayer(id = "reference", name = "参照 reference", reference = true, visible = false, opacity = .75f),
        ))

    private fun argb(a: Int, r: Int, g: Int, b: Int) = ClipPixels.premultiply(a, r, g, b)

    /** Each layer's pixels, premultiplied. */
    fun pixel(id: String, x: Int, y: Int): Int = when (id) {
        "draft" -> if (x in 20..140 && y in 20..90) argb(255, 120, 170, 230) else 0
        "base" -> { val dx = x - 300; val dy = y - 260; if (dx * dx + dy * dy < 200 * 200) argb(255, 220, 40, 40) else 0 }
        "shade" -> if ((x / 20) % 2 == 0) argb(255, 30, 60, 200) else 0
        "masked" -> if (x in 50..560 && y in 330..500) argb(255, 40, 180, 70) else 0
        "locked" -> if (y in 100..160) argb(128, 250, 220, 0) else 0
        "reference" -> if (x % 50 < 10 && y % 50 < 10) argb(255, 150, 60, 200) else 0
        else -> 0
    }

    /** Mask alpha: "masked" shows the left part with a soft 64 px edge; the folder hides its top. */
    fun mask(id: String, x: Int, y: Int): Int = when (id) {
        "masked" -> ((300 - x) * 4).coerceIn(0, 255)
        "folder" -> if (y < 60) 0 else 255
        else -> 255
    }

    fun plan(includeBackground: Boolean = true): ClipPagePlan =
        ClipExportPlanner.plan(page, WIDTH, HEIGHT, page.dpi, includeBackground)

    fun source(): ClipExportSource = object : ClipExportSource {
        override fun pixels(layer: ClipLayerPlan) = ClipArgbSource { top, rows, width, out ->
            for (y in 0 until rows) for (x in 0 until width) out[y * width + x] = pixel(layer.source.id, x, top + y)
        }
        override fun mask(layer: ClipLayerPlan): ClipAlphaSource? = if (layer.source.mask?.surface == null) null else
            ClipAlphaSource { top, rows, width, out -> for (y in 0 until rows) for (x in 0 until width) out[y * width + x] = mask(layer.source.id, x, top + y).toByte() }
        override fun preview(width: Int, height: Int) = ClipArgbSource { top, rows, w, out ->
            for (y in 0 until rows) for (x in 0 until w) out[y * w + x] = composite(x * WIDTH / width, (top + y) * HEIGHT / height)
        }
    }

    /** The visible page at (x, y) without paper; drafts and hidden layers left out. */
    fun composite(x: Int, y: Int): Int = group(null, x, y)

    private fun group(parent: String?, x: Int, y: Int): Int {
        var dst = 0; var base = 0
        page.layers.filter { it.parentId == parent && it.role != LayerRole.BACKGROUND }.forEach { layer ->
            var src = if (layer.role == LayerRole.FOLDER) group(layer.id, x, y) else pixel(layer.id, x, y)
            val mask = layer.mask
            if (mask != null && mask.enabled) src = scale(src, mask(layer.id, x, y))
            if (!layer.clippedToBelow) base = src else src = scale(src, base ushr 24)
            if (!layer.visible || layer.draft) return@forEach
            src = scale(src, Math.round(layer.opacity * 255))
            dst = if (layer.blendMode == LayerBlendMode.MULTIPLY) multiply(src, dst) else ClipPreview.over(src, dst)
        }
        return dst
    }

    private fun scale(p: Int, k: Int): Int {
        if (k >= 255) return p
        fun c(shift: Int) = ((p ushr shift and 255) * k + 127) / 255
        return (c(24) shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    private fun multiply(s: Int, d: Int): Int {
        val sa = s ushr 24; val da = d ushr 24
        fun c(shift: Int): Int {
            val sc = s ushr shift and 255; val dc = d ushr shift and 255
            return minOf(255, (sc * dc + sc * (255 - da) + dc * (255 - sa) + 127) / 255)
        }
        return (minOf(255, sa + da - (sa * da + 127) / 255) shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    /** One adjustment of every kind; written after the sample's layers by [writeAdjusted]. */
    val adjustments = listOf(
        LayerAdjustment(kind = LayerAdjustmentKind.BRIGHTNESS_CONTRAST, brightness = .2f, contrast = -.1f),
        LayerAdjustment(kind = LayerAdjustmentKind.HUE_SATURATION, hueDegrees = 40f, saturation = -.3f, luminosity = .05f),
        LayerAdjustment(kind = LayerAdjustmentKind.LEVELS, inputBlack = .1f, inputGamma = 1.5f, outputWhite = .9f),
        LayerAdjustment(kind = LayerAdjustmentKind.CURVES, curve = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(.5f, .65f), AdjustmentCurvePoint(1f, 1f))),
        LayerAdjustment(kind = LayerAdjustmentKind.COLOR_BALANCE, midtonesRed = .15f, shadowsBlue = -.1f),
        LayerAdjustment(kind = LayerAdjustmentKind.GRADIENT_MAP, gradient = listOf(GradientColorStop(0f, 0xFF203040L), GradientColorStop(1f, 0xFFF0E0A0L))),
        LayerAdjustment(kind = LayerAdjustmentKind.POSTERIZE, posterizeLevels = 4),
        LayerAdjustment(kind = LayerAdjustmentKind.INVERT),
        LayerAdjustment(kind = LayerAdjustmentKind.THRESHOLD, threshold = 100 / 255f),
    )

    /**
     * The sample plus [adjustments] as layers named "補正 KIND" on top: the second (hue/saturation)
     * hidden, the third (levels) clipped, the fourth (curves) inside the folder.
     */
    val adjustedPage: InkPage = page.copy(layers = page.layers + adjustments.mapIndexed { i, adjustment ->
        InkLayer(id = "adjust$i", name = "補正 ${adjustment.kind}", role = LayerRole.ADJUSTMENT, adjustment = adjustment,
            visible = i != 1, clippedToBelow = i == 2, parentId = if (i == 3) folderId else null)
    })

    /** Writes [adjustedPage] with the app's template to [target]. */
    fun writeAdjusted(template: File, directory: File, target: File) {
        val plan = ClipExportPlanner.plan(adjustedPage, WIDTH, HEIGHT, page.dpi, true)
        target.outputStream().use { ClipWriter(template, directory).write(plan, source(), it) }
    }

    /** Text layers: a horizontal, bold, centred one with a background; a vertical one with ratios; one .clip cannot model. */
    val texts = listOf(
        app.inkloom.document.PageElement.Text(id = "t1", x = 60f / WIDTH, y = 40f / HEIGHT, width = 420f, height = 150f, layerId = "text1",
            text = "Inkloom 文字\nsecond line", colorArgb = 0xFF2050A0L, textSize = 48f, bold = true, underline = true,
            alignment = app.inkloom.document.InkTextAlignment.CENTER, lineSpacing = 1.5f, backgroundArgb = 0x80FFEE00L),
        app.inkloom.document.PageElement.Text(id = "t2", x = 470f / WIDTH, y = 120f / HEIGHT, width = 70f, height = 380f, layerId = "text2",
            text = "縦書き12AB", colorArgb = 0xFF111111L, textSize = 54f, italic = true, vertical = true,
            horizontalRatio = .8f, verticalRatio = 1.2f, lineSpacing = 1.25f),
        app.inkloom.document.PageElement.Text(id = "t3", x = .1f, y = .8f, layerId = "text3", text = "spaced", letterSpacing = .2f),
    )

    val textPage: InkPage = page.copy(layers = page.layers + listOf(InkLayer(id = "text1", name = "文字 横"),
        InkLayer(id = "text2", name = "文字 縦"), InkLayer(id = "text3", name = "文字 spaced")), elements = texts)

    /** Writes [textPage] with the app's template to [target]. */
    fun writeText(template: File, directory: File, target: File) {
        val plan = ClipExportPlanner.plan(textPage, WIDTH, HEIGHT, page.dpi, true)
        target.outputStream().use { ClipWriter(template, directory).write(plan, source(), it) }
    }

    /** Writes the sample with the app's template to [target]. */
    fun write(template: File, directory: File, target: File, includeBackground: Boolean = true) {
        target.outputStream().use { ClipWriter(template, directory).write(plan(includeBackground), source(), it) }
    }

    /** The .clip template the app ships (the module directory is the test working directory). */
    val template: File get() = File("src/main/assets/clip/blank_template.clip").also { require(it.isFile) { "Template asset missing at ${it.absolutePath}" } }
}
