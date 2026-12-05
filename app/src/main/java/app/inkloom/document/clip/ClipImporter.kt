package app.inkloom.document.clip

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerColorReplacement
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerMask
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerRole
import app.inkloom.document.MaskTileSurfaceRef
import app.inkloom.document.PageBackground
import app.inkloom.document.PageElement
import app.inkloom.document.RasterTileSurfaceRef
import app.inkloom.document.canHavePropertyEffects
import app.inkloom.document.defaultInkLayers
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/** The imported page and what could not be carried over, one short line each (for the log). */
data class ClipImportResult(val page: InkPage, val notes: List<String>)

/**
 * Maps a `.clip` file onto one Inkloom page (docs/clip-psd-format.md §3.4–3.8 and §6).
 *
 * Carried over as Inkloom structure: canvas size and dpi, paper colour, the layer tree in CSP's
 * bottom-to-top order, names, opacity, visibility, all 28 blend modes, pass-through folders,
 * open/closed folders, clipping, edit and transparency locks, layer masks (enabled state), draft
 * and reference flags, colour tags, layer colour, grey/monochrome expression colour, and all nine
 * correction layer kinds with their values ([ClipCorrection]).
 *
 * Text layers become editable Inkloom text when every setting maps ([ClipText]); the rest keep
 * CSP's rendered text image.
 *
 * Rasterised from CSP's stored full-size render (no live re-editing in Inkloom): other text, vector,
 * gradient and fill, 3D, image material and any other kind that carries pixels. Vector layers
 * usually store no pixels, so they arrive empty. A correction layer of an unknown kind or with
 * damaged settings becomes an empty raster layer (no effect, flags kept). Skipped with a note: layer property effects, story-info and camera layers, animation
 * timing (folders stay plain folders), and masks CSP rebuilds on open (frame border folders).
 */
class ClipImporter(
    private val project: ClipProject,
    private val pixels: ClipPixelLoader,
    private val saveRaster: (PixelTileSurface) -> RasterTileSurfaceRef,
    private val saveMask: (MaskTileSurfaceSnapshot) -> MaskTileSurfaceRef,
) {
    private val notes = mutableListOf<String>()
    private val layers = mutableListOf<InkLayer>()
    private val elements = mutableListOf<PageElement>()
    private var paper: ClipLayerRow? = null

    fun read(): ClipImportResult {
        val root = project.layers[project.canvas.rootFolder]
            ?: clipFailure("The Clip Studio file has no layers.", "Clip Studio 文件没有图层。")
        emitChildren(root, parentId = null, depth = 0, visited = HashSet<Long>().apply { add(root.id) })
        val canvas = project.canvas
        val paperRow = paper
        val background = paperRow?.let { row ->
            defaultInkLayers().first { it.role == LayerRole.BACKGROUND }.copy(name = row.name.ifBlank { "Paper" }, visible = (row.visibility and 1L) != 0L)
        }
        val page = InkPage(
            width = canvas.width.toFloat(), height = canvas.height.toFloat(), dpi = canvas.dpi,
            background = PageBackground.Paper(colorArgb = paperRow?.let(::paperColor) ?: 0xFFFFFFFFL),
            layers = listOfNotNull(background) + layers,
            elements = elements.toList(),
        )
        return ClipImportResult(page, notes.toList())
    }

    private fun emitChildren(folder: ClipLayerRow, parentId: String?, depth: Int, visited: MutableSet<Long>) {
        if (depth > MAX_DEPTH) clipFailure("The Clip Studio file's folders are nested too deeply.", "Clip Studio 文件的文件夹嵌套过深。")
        var id = folder.firstChild
        while (id != 0L) {
            if (!visited.add(id)) clipFailure("The Clip Studio file's layer list is damaged.", "Clip Studio 文件的图层列表已损坏。")
            val row = project.layers[id] ?: clipFailure("The Clip Studio file's layer list is damaged.", "Clip Studio 文件的图层列表已损坏。")
            emit(row, parentId, depth, visited)
            id = row.next
        }
    }

    private fun emit(row: ClipLayerRow, parentId: String?, depth: Int, visited: MutableSet<Long>) {
        val kind = row.type and MASK_BIT.inv()
        val name = row.name
        when {
            row.type == TYPE_PAPER -> {
                if (paper == null && parentId == null) paper = row
                else paperLayer(row, parentId)
            }
            row.type == TYPE_STORY_INFO -> note("$name: story info layer skipped")
            (row.folder and 1L) != 0L -> {
                // A 2D camera folder keeps its drawings; only the camera path is lost.
                if (kind == TYPE_CAMERA) note("$name: 2D camera folder imported as a plain folder")
                folder(row, parentId, depth, visited)
            }
            kind == TYPE_CAMERA -> note("$name: 2D camera layer skipped")
            row.filterInfo != null || (row.type and TYPE_CORRECTION) != 0L -> correction(row, parentId)
            else -> pixelLayer(row, parentId)
        }
    }

    /** A paper layer above the first: Inkloom's paper layer (New layer > Paper) of the same colour. */
    private fun paperLayer(row: ClipLayerRow, parentId: String?) {
        val generator = app.inkloom.document.LayerGenerator.Fill(paperColor(row), paper = true)
        val canvas = project.canvas
        val surface = app.inkloom.document.GeneratedLayerRenderer.render(generator, canvas.width, canvas.height, canvas.dpi,
            app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_SRGB_8888)
        layers += common(row, InkLayer(name = row.name.ifBlank { "Paper" }, parentId = parentId, generator = generator,
            rasterTileSurface = saveRaster(surface)), blend(row))
    }

    private fun folder(row: ClipLayerRow, parentId: String?, depth: Int, visited: MutableSet<Long>) {
        val id = UUID.randomUUID().toString()
        if (row.animationFolder) note("${row.name}: animation folder imported as a plain folder")
        emitChildren(row, id, depth + 1, visited)
        val passThrough = row.composite == COMPOSITE_PASS_THROUGH
        layers += common(row, InkLayer(id = id, name = row.name.ifBlank { "Folder" }, role = LayerRole.FOLDER, parentId = parentId,
            passThrough = passThrough,
            // Bit 4 of LayerFolder marks a closed folder (CSP PRO 1.5 sample flags2).
            collapsed = (row.folder and FOLDER_CLOSED) != 0L),
            blend = if (passThrough) LayerBlendMode.NORMAL else blend(row))
    }

    /** A correction layer; one Inkloom cannot model stays as an empty, neutral raster layer with its flags. */
    private fun correction(row: ClipLayerRow, parentId: String?) {
        val adjustment = ClipCorrection.decode(row.filterInfo)
        if (adjustment == null) {
            note("${row.name}: correction layer with unknown settings kept as an empty layer")
            layers += common(row, InkLayer(name = row.name.ifBlank { "Correction" }, parentId = parentId), blend(row))
            return
        }
        layers += common(row, InkLayer(name = row.name.ifBlank { "Correction" }, role = LayerRole.ADJUSTMENT, parentId = parentId,
            adjustment = adjustment), blend(row))
    }

    private fun pixelLayer(row: ClipLayerRow, parentId: String?) {
        if (row.text && editableText(row, parentId)) return
        val full = project.fullOffscreen(row.renderMipmap)
        // Classified in csp-format's order (§3.5); only plain raster layers are not rasterised copies.
        val described = when {
            row.text -> "text"
            row.gradientFill -> "gradient or fill"
            row.threeD -> "3D"
            row.imageMaterial -> "image material"
            row.id in project.vectorLayerIds -> "vector"
            (row.type and 1L) != 0L -> null
            row.type == 0L -> "vector"
            else -> "type ${row.type}"
        }
        var surface: PixelTileSurface? = null
        if (pixels.hasPixels(full)) {
            surface = pixels.raster(requireNotNull(full), row.offsetX + row.renderOffscreenOffsetX, row.offsetY + row.renderOffscreenOffsetY)
            if (described != null) note("${row.name}: $described layer rasterised")
        } else if (row.text) {
            surface = textImage(row)
            note(if (surface != null) "${row.name}: text layer rasterised" else "${row.name}: text layer has no stored image; imported empty")
        } else if (described != null) {
            note("${row.name}: $described layer has no stored pixels; imported empty")
        }
        val ref = surface?.let(saveRaster)
        val expression = when (row.colorTypeIndex) {
            1 -> LayerExpressionColor(LayerExpressionMode.GRAY)
            2 -> LayerExpressionColor(LayerExpressionMode.MONOCHROME)
            else -> null
        }
        layers += common(row, InkLayer(name = row.name.ifBlank { "Layer" }, parentId = parentId, rasterTileSurface = ref,
            expressionColor = expression,
            colorReplacement = if (row.drawColorEnable) LayerColorReplacement(row.drawColorMain.toLong() and 0xFFFFFFFFL,
                row.drawColorSub.toLong() and 0xFFFFFFFFL) else null), blend(row))
    }

    /** Attributes shared by every kind: opacity, visibility, clipping, locks, flags, tag and mask. */
    private fun common(row: ClipLayerRow, layer: InkLayer, blend: LayerBlendMode): InkLayer {
        // Edge, Watercolor edge and Tone stay live layer properties; the rest is noted.
        val effects = ClipLayerEffects.read(row.effectInfo, row.effectAttached)
        effects?.kept?.forEach { note("${row.name}: $it") }
        val result = attributes(row, layer, blend)
        if (effects != null && (effects.border != null || effects.tone != null) && !result.canHavePropertyEffects()) note("${row.name}: layer effects not imported")
        return if (result.canHavePropertyEffects()) result.copy(borderEffect = effects?.border, toneEffect = effects?.tone) else result
    }

    private fun attributes(row: ClipLayerRow, layer: InkLayer, blend: LayerBlendMode): InkLayer = layer.copy(
        visible = (row.visibility and 1L) != 0L,
        opacity = (row.opacity.coerceIn(0L, 256L) / 256f),
        blendMode = blend,
        clippedToBelow = row.clip != 0L,
        // LayerLock bit 0 locks the layer, bit 4 its transparent pixels (sample flags2).
        locked = (row.lock and 1L) != 0L,
        alphaLock = (row.lock and LOCK_ALPHA) != 0L,
        // Draft: OutputAttribute bit 0 (or the older DraftLayer); reference: ReferLayer (sample flags2).
        draft = row.draft,
        reference = row.reference,
        paletteColor = if (row.usePaletteColor) nearestTag(row.paletteRgb) else LayerPaletteColor.NONE,
        mask = mask(row),
    )

    private fun mask(row: ClipLayerRow): LayerMask? {
        if (row.maskMipmap == 0L) return null
        val offscreen = project.fullOffscreen(row.maskMipmap)
        if (!pixels.hasPixels(offscreen)) {
            note(if (row.frameBorder) "${row.name}: frame border mask not imported (CSP rebuilds it)" else "${row.name}: mask has no stored pixels; skipped")
            return null
        }
        val surface = pixels.mask(requireNotNull(offscreen),
            row.offsetX + row.maskOffsetX + row.maskOffscreenOffsetX, row.offsetY + row.maskOffsetY + row.maskOffscreenOffsetY) ?: return null
        return LayerMask(surface = saveMask(surface.snapshot()), enabled = (row.visibility and MASK_ENABLED) != 0L)
    }

    /**
     * A text layer as an editable Inkloom text on its own layer, when every setting maps
     * ([ClipText]); otherwise false, and the layer keeps CSP's rendered image.
     */
    private fun editableText(row: ClipLayerRow, parentId: String?): Boolean {
        val layerId = UUID.randomUUID().toString()
        val canvas = project.canvas
        val read = ClipText.read(row.textString, row.textAttributes, row.textGroups, row.offsetX, row.offsetY,
            canvas.width, canvas.height, canvas.dpi, layerId)
        if (read is ClipText.Read.Kept) { note("${row.name}: text kept as an image (${read.reason})"); return false }
        elements += (read as ClipText.Read.Text).text
        layers += common(row, InkLayer(id = layerId, name = row.name.ifBlank { "Text" }, parentId = parentId), blend(row))
        return true
    }

    /** CSP's rendered text image: Offscreen from text attribute 50, placed at the bbox (attribute 42) plus the layer offset. */
    private fun textImage(row: ClipLayerRow): PixelTileSurface? {
        val attributes = row.textAttributes ?: return null
        var offscreenId = 0L; var x0 = 0; var y0 = 0
        val data = ByteBuffer.wrap(attributes).order(ByteOrder.LITTLE_ENDIAN)
        var p = 0
        var count = 0
        while (p + 8 <= attributes.size && count++ < 4096) {
            val id = data.getInt(p); val length = data.getInt(p + 4)
            if (length < 0 || length > attributes.size - p - 8) break
            if (id == TEXT_IMAGE && length >= 4) offscreenId = data.getInt(p + 8).toLong() and 0xFFFFFFFFL
            if (id == TEXT_BOUNDS && length >= 16) { x0 = data.getInt(p + 8); y0 = data.getInt(p + 12) }
            p += 8 + length
        }
        val offscreen = project.offscreens[offscreenId]?.takeIf(pixels::hasPixels) ?: return null
        return pixels.raster(offscreen, row.offsetX + x0, row.offsetY + y0)
    }

    private fun blend(row: ClipLayerRow): LayerBlendMode = BLEND_MODES[row.composite] ?: run {
        note("${row.name}: blend mode ${row.composite} shown as normal"); LayerBlendMode.NORMAL
    }

    /** The paper colour: the layer colour CSP shows for the paper, else the Offscreen's init colour. */
    private fun paperColor(row: ClipLayerRow): Long {
        if (row.drawColorEnable) return row.drawColorMain.toLong() and 0xFFFFFFFFL
        val attribute = project.fullOffscreen(row.renderMipmap)?.attribute?.let { runCatching { ClipOffscreenAttribute.parse(it) }.getOrNull() }
        return if (attribute != null && attribute.initialize) (attribute.initArgb.toLong() and 0xFFFFFFL) or 0xFF000000L else 0xFFFFFFFFL
    }

    private fun note(text: String) { if (notes.size < 200) notes += text }

    companion object {
        private const val MAX_DEPTH = 64
        private const val TYPE_PAPER = 1584L
        private const val TYPE_STORY_INFO = 800L
        private const val TYPE_CAMERA = 512L
        private const val TYPE_CORRECTION = 4096L
        private const val MASK_BIT = 2L
        private const val MASK_ENABLED = 2L
        private const val FOLDER_CLOSED = 16L
        private const val LOCK_ALPHA = 16L
        private const val COMPOSITE_PASS_THROUGH = 30
        private const val TEXT_BOUNDS = 42
        private const val TEXT_IMAGE = 50

        /** `LayerComposite` ids (§3.7); every Inkloom mode has a CSP id. */
        val BLEND_MODES: Map<Int, LayerBlendMode> = mapOf(
            0 to LayerBlendMode.NORMAL, 1 to LayerBlendMode.DARKEN, 2 to LayerBlendMode.MULTIPLY, 3 to LayerBlendMode.COLOR_BURN,
            4 to LayerBlendMode.LINEAR_BURN, 5 to LayerBlendMode.SUBTRACT, 6 to LayerBlendMode.DARKER_COLOR, 7 to LayerBlendMode.LIGHTEN,
            8 to LayerBlendMode.SCREEN, 9 to LayerBlendMode.COLOR_DODGE, 10 to LayerBlendMode.GLOW_DODGE, 11 to LayerBlendMode.ADD,
            12 to LayerBlendMode.ADD_GLOW, 13 to LayerBlendMode.LIGHTER_COLOR, 14 to LayerBlendMode.OVERLAY, 15 to LayerBlendMode.SOFT_LIGHT,
            16 to LayerBlendMode.HARD_LIGHT, 17 to LayerBlendMode.VIVID_LIGHT, 18 to LayerBlendMode.LINEAR_LIGHT, 19 to LayerBlendMode.PIN_LIGHT,
            20 to LayerBlendMode.HARD_MIX, 21 to LayerBlendMode.DIFFERENCE, 22 to LayerBlendMode.EXCLUSION, 23 to LayerBlendMode.HUE,
            24 to LayerBlendMode.SATURATION, 25 to LayerBlendMode.COLOR, 26 to LayerBlendMode.LUMINOSITY, 36 to LayerBlendMode.DIVIDE,
        )

        /**
         * Tag colours as read and written: CSP's six preset layer colours (CSP PRO 1.5 sample tags);
         * CSP has no grey preset, so grey is written as a custom colour.
         */
        internal val TAGS = listOf(
            LayerPaletteColor.RED to 0xFF5A5A, LayerPaletteColor.ORANGE to 0xFFAA82, LayerPaletteColor.YELLOW to 0xFFFF82,
            LayerPaletteColor.GREEN to 0x96FF96, LayerPaletteColor.BLUE to 0x7878FF, LayerPaletteColor.VIOLET to 0xC878FF,
            LayerPaletteColor.GRAY to 0x909090,
        )

        /** CSP tags take any colour; Inkloom has seven, so the nearest one is used. */
        fun nearestTag(argb: Int): LayerPaletteColor = TAGS.minBy { (_, rgb) ->
            val dr = (argb ushr 16 and 255) - (rgb ushr 16 and 255)
            val dg = (argb ushr 8 and 255) - (rgb ushr 8 and 255)
            val db = (argb and 255) - (rgb and 255)
            dr * dr + dg * dg + db * db
        }.first

        /**
         * Reads [file] into one page. The database is copied to [cacheDir] and opened read-only by
         * [openTables]; the copy is deleted afterwards.
         */
        fun import(
            file: File,
            cacheDir: File,
            saveRaster: (PixelTileSurface) -> RasterTileSurfaceRef,
            saveMask: (MaskTileSurfaceSnapshot) -> MaskTileSurfaceRef,
            openTables: (File) -> ClipTables,
        ): ClipImportResult {
            val container = ClipContainer.open(file)
            val database = File.createTempFile("clip-db-", ".sqlite", cacheDir)
            try {
                container.extractDatabase(database)
                val tables = openTables(database)
                val project = try { ClipProject.read(tables) } finally { (tables as? AutoCloseable)?.close() }
                return ClipPixelLoader(container, project).use { loader -> ClipImporter(project, loader, saveRaster, saveMask).read() }
            } catch (failure: ClipImportException) {
                throw failure
            } catch (failure: OutOfMemoryError) {
                throw ClipImportException("Not enough memory to import this Clip Studio file.", "内存不足，无法导入此 Clip Studio 文件。", failure)
            } catch (failure: Exception) {
                throw ClipImportException("This Clip Studio file could not be read.", "无法读取此 Clip Studio 文件。", failure)
            } finally {
                database.delete()
                File(database.path + "-journal").delete()
            }
        }
    }
}
