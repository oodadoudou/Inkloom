package app.inkloom.document.clip

/** The canvas row (docs/clip-psd-format.md §3.3). */
data class ClipCanvas(val width: Int, val height: Int, val dpi: Float, val rootFolder: Long)

/** The `Layer` columns the importer uses; column meanings and confidence in §3.5–3.6. */
data class ClipLayerRow(
    val id: Long,
    val name: String,
    val type: Long,
    val lock: Long,
    val clip: Long,
    val folder: Long,
    val visibility: Long,
    val opacity: Long,
    val composite: Int,
    val next: Long,
    val firstChild: Long,
    val offsetX: Int,
    val offsetY: Int,
    val renderOffscreenOffsetX: Int,
    val renderOffscreenOffsetY: Int,
    val maskOffsetX: Int,
    val maskOffsetY: Int,
    val maskOffscreenOffsetX: Int,
    val maskOffscreenOffsetY: Int,
    val renderMipmap: Long,
    val maskMipmap: Long,
    val drawColorEnable: Boolean,
    /** Layer colour (paper colour for the paper layer), opaque ARGB. */
    val drawColorMain: Int,
    val drawColorSub: Int,
    val usePaletteColor: Boolean,
    val paletteRgb: Int,
    val colorTypeIndex: Int,
    val draft: Boolean,
    val reference: Boolean,
    val text: Boolean,
    /** UTF-8 text of a text layer, lines split by CRLF. */
    val textString: ByteArray?,
    val textAttributes: ByteArray?,
    /** More than one text frame on the layer (balloons): `TextLayerStringArray` is set. */
    val textGroups: Boolean,
    val gradientFill: Boolean,
    val filterInfo: ByteArray?,
    val threeD: Boolean,
    val imageMaterial: Boolean,
    /** `LayerEffectInfo`, read by [ClipLayerEffects]. */
    val effectInfo: ByteArray?,
    val effectAttached: Boolean,
    val animationFolder: Boolean,
    val frameBorder: Boolean,
)

data class ClipOffscreen(val id: Long, val attribute: ByteArray?, val externalId: String?)

/** Everything the importer reads from the database, in plain values. */
data class ClipProject(
    val canvas: ClipCanvas,
    val layers: Map<Long, ClipLayerRow>,
    /** Mipmap.MainId to its first MipmapInfo (the 100 % level). */
    val mipmapBase: Map<Long, Long>,
    /** MipmapInfo.MainId to its Offscreen.MainId. */
    val mipmapOffscreen: Map<Long, Long>,
    val offscreens: Map<Long, ClipOffscreen>,
    /** ExternalChunk.ExternalID to the absolute chunk offset. */
    val externalOffsets: Map<String, Long>,
    val vectorLayerIds: Set<Long>,
) {
    /** The Offscreen of the 100 % level of [mipmap], or null. */
    fun fullOffscreen(mipmap: Long): ClipOffscreen? =
        mipmapBase[mipmap]?.let(mipmapOffscreen::get)?.let(offscreens::get)

    companion object {
        const val MAX_CANVAS_SIDE = 8192
        const val MAX_CANVAS_PIXELS = 67_108_864L
        const val MAX_LAYERS = 4096

        private val LAYER_COLUMNS = listOf(
            "MainId", "LayerName", "LayerType", "LayerLock", "LayerClip", "LayerFolder", "LayerVisibility", "LayerOpacity",
            "LayerComposite", "LayerNextIndex", "LayerFirstChildIndex", "LayerOffsetX", "LayerOffsetY",
            "LayerRenderOffscrOffsetX", "LayerRenderOffscrOffsetY", "LayerMaskOffsetX", "LayerMaskOffsetY",
            "LayerMaskOffscrOffsetX", "LayerMaskOffscrOffsetY", "LayerRenderMipmap", "LayerLayerMaskMipmap",
            "DrawColorEnable", "DrawColorMainRed", "DrawColorMainGreen", "DrawColorMainBlue",
            "DrawColorSubRed", "DrawColorSubGreen", "DrawColorSubBlue", "LayerUsePaletteColor",
            "LayerPaletteRed", "LayerPaletteGreen", "LayerPaletteBlue", "LayerColorTypeIndex", "DraftLayer", "OutputAttribute", "ReferLayer",
            "TextLayerString", "TextLayerAttributes", "TextLayerStringArray", "GradationFillInfo", "FilterLayerInfo", "FirstLayerObject",
            "ResizableImageInfo", "LayerEffectInfo", "LayerEffectAttached", "AnimationFolder", "ComicFrameLineMipmap",
        )

        fun read(tables: ClipTables): ClipProject {
            val canvas = tables.rows("Canvas", listOf("MainId", "CanvasUnit", "CanvasWidth", "CanvasHeight", "CanvasResolution", "CanvasRootFolder"))
                .firstOrNull() ?: clipFailure("The Clip Studio file has no canvas.", "Clip Studio 文件没有画布。")
            val layers = tables.rows("Layer", LAYER_COLUMNS).map(::layer).associateBy { it.id }
            if (layers.size > MAX_LAYERS) clipFailure("The Clip Studio file has more than $MAX_LAYERS layers.", "Clip Studio 文件的图层超过 $MAX_LAYERS 个。")
            val mipmaps = tables.rows("Mipmap", listOf("MainId", "BaseMipmapInfo")).associate { it.long("MainId") to it.long("BaseMipmapInfo") }
            val infos = tables.rows("MipmapInfo", listOf("MainId", "Offscreen")).associate { it.long("MainId") to it.long("Offscreen") }
            val offscreens = tables.rows("Offscreen", listOf("MainId", "Attribute", "BlockData")).associate { row ->
                row.long("MainId") to ClipOffscreen(row.long("MainId"), row.blob("Attribute"), row.string("BlockData")?.trim { it <= ' ' })
            }
            val external = tables.rows("ExternalChunk", listOf("ExternalID", "Offset")).mapNotNull { row ->
                row.string("ExternalID")?.trim { it <= ' ' }?.let { it to row.long("Offset") }
            }.toMap()
            val vectors = tables.rows("VectorObjectList", listOf("LayerId"), maxBlobBytes = 0).map { it.long("LayerId") }.toSet()
            val project = ClipProject(ClipCanvas(0, 0, 0f, canvas.long("CanvasRootFolder")), layers, mipmaps, infos, offscreens, external, vectors)
            return project.copy(canvas = canvasSize(canvas, project))
        }

        /**
         * Canvas pixels from `CanvasWidth/Height` in `CanvasUnit` at `CanvasResolution` dpi; unit
         * 0 (px) and 2 (mm) are confirmed by public sources, the others are assumed. An unknown
         * unit falls back to the root folder's full-size Offscreen, which is canvas-sized.
         */
        private fun canvasSize(row: ClipRow, project: ClipProject): ClipCanvas {
            val dpi = row.double("CanvasResolution").takeIf { it in 1.0..10_000.0 } ?: 72.0
            val perInch = when (row.long("CanvasUnit")) { 0L -> 0.0; 1L -> 2.54; 2L -> 25.4; 3L -> 1.0; 5L -> 72.0; else -> -1.0 }
            fun px(value: Double): Long = if (perInch == 0.0) Math.rint(value).toLong() else Math.rint(value * dpi / perInch).toLong()
            var width = if (perInch >= 0) px(row.double("CanvasWidth")) else 0L
            var height = if (perInch >= 0) px(row.double("CanvasHeight")) else 0L
            if (width <= 0 || height <= 0) {
                val root = project.layers[project.canvas.rootFolder]
                val attribute = root?.renderMipmap?.let(project::fullOffscreen)?.attribute?.let(ClipOffscreenAttribute::parse)
                width = attribute?.width?.toLong() ?: 0L; height = attribute?.height?.toLong() ?: 0L
            }
            if (width !in 1..MAX_CANVAS_SIDE || height !in 1..MAX_CANVAS_SIDE || width * height > MAX_CANVAS_PIXELS) {
                clipFailure("Clip Studio canvases up to $MAX_CANVAS_SIDE px a side and 64 megapixels can be imported; this one is $width × $height px.",
                    "可导入每边不超过 $MAX_CANVAS_SIDE 像素、总计 6400 万像素以内的 Clip Studio 画布；此画布为 $width × $height 像素。")
            }
            return ClipCanvas(width.toInt(), height.toInt(), dpi.toFloat(), row.long("CanvasRootFolder"))
        }

        /** CSP colour channels are u32 with the 8-bit value in the top byte (white = 0xFFFFFFFF). */
        private fun channel(row: ClipRow, column: String): Int {
            val v = row.long(column) and 0xFFFFFFFFL
            return (if (v > 255) v ushr 24 else v).toInt() and 255
        }

        private fun rgb(row: ClipRow, prefix: String): Int =
            (0xFF shl 24) or (channel(row, "${prefix}Red") shl 16) or (channel(row, "${prefix}Green") shl 8) or channel(row, "${prefix}Blue")

        private fun layer(row: ClipRow) = ClipLayerRow(
            id = row.long("MainId"),
            name = row.string("LayerName").orEmpty().take(256),
            type = row.long("LayerType"),
            lock = row.long("LayerLock"),
            clip = row.long("LayerClip"),
            folder = row.long("LayerFolder"),
            visibility = row.long("LayerVisibility"),
            opacity = row.long("LayerOpacity"),
            composite = row.int("LayerComposite"),
            next = row.long("LayerNextIndex"),
            firstChild = row.long("LayerFirstChildIndex"),
            offsetX = row.int("LayerOffsetX"), offsetY = row.int("LayerOffsetY"),
            renderOffscreenOffsetX = row.int("LayerRenderOffscrOffsetX"), renderOffscreenOffsetY = row.int("LayerRenderOffscrOffsetY"),
            maskOffsetX = row.int("LayerMaskOffsetX"), maskOffsetY = row.int("LayerMaskOffsetY"),
            maskOffscreenOffsetX = row.int("LayerMaskOffscrOffsetX"), maskOffscreenOffsetY = row.int("LayerMaskOffscrOffsetY"),
            renderMipmap = row.long("LayerRenderMipmap"),
            maskMipmap = row.long("LayerLayerMaskMipmap"),
            drawColorEnable = row.long("DrawColorEnable") != 0L,
            drawColorMain = rgb(row, "DrawColorMain"),
            drawColorSub = rgb(row, "DrawColorSub"),
            usePaletteColor = row.long("LayerUsePaletteColor") != 0L,
            paletteRgb = rgb(row, "LayerPalette"),
            colorTypeIndex = row.int("LayerColorTypeIndex"),
            // CSP PRO 1.5 writes drafts as OutputAttribute bit 0 and still reads the older DraftLayer = 1.
            draft = row.long("DraftLayer") != 0L || (row.long("OutputAttribute") and 1L) != 0L,
            reference = row.long("ReferLayer") != 0L,
            text = row.has("TextLayerString"),
            textString = row.blob("TextLayerString") ?: row.string("TextLayerString")?.toByteArray(Charsets.UTF_8),
            textAttributes = row.blob("TextLayerAttributes"),
            textGroups = row.has("TextLayerStringArray"),
            gradientFill = row.has("GradationFillInfo"),
            filterInfo = row.blob("FilterLayerInfo"),
            threeD = row.has("FirstLayerObject"),
            imageMaterial = row.has("ResizableImageInfo"),
            effectInfo = row.blob("LayerEffectInfo"),
            effectAttached = row.long("LayerEffectAttached") != 0L,
            animationFolder = row.long("AnimationFolder") != 0L,
            frameBorder = row.has("ComicFrameLineMipmap") && row.long("ComicFrameLineMipmap") != 0L,
        )
    }
}
