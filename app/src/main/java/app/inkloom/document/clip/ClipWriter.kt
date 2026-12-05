package app.inkloom.document.clip

import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerAdjustmentKind
import java.io.File
import java.io.OutputStream
import java.util.IdentityHashMap
import java.util.UUID

/** Pixels for the writer; every source is canvas-sized ([ClipPagePlan.width] × height). */
interface ClipExportSource {
    /** A raster layer's flattened pixels, without its mask, opacity or blend mode. */
    fun pixels(layer: ClipLayerPlan): ClipArgbSource
    /** The mask as displayed (already expressed); null when the layer has none after all. */
    fun mask(layer: ClipLayerPlan): ClipAlphaSource?
    /** The page composited at [width] × [height] without the paper colour, for CSP's preview. */
    fun preview(width: Int, height: Int): ClipArgbSource
}

/**
 * Writes a page as a Clip Studio Paint `.clip` (docs/clip-psd-format.md §4), starting from a file
 * CSP made ([template]: CSP PRO, root folder, paper, one raster layer). Every table, column and
 * schema row comes from the template; the writer replaces the layer tree and its surfaces
 * (Layer, Mipmap, MipmapInfo, Offscreen, LayerThumbnail, ExternalChunk), updates Canvas, Project,
 * ElemScheme and CanvasPreview, and keeps every other row as CSP wrote it.
 *
 * Measured in CSP PRO 1.5 files (§8 samples flags2, tags): `LayerLock` bits (1 lock, 16
 * transparency), `LayerFolder` 16 = closed, `ReferLayer` 1, `OutputAttribute` 1 for a draft
 * (these columns are added when needed), the six preset tag colours.
 *
 * Proven rules followed (§4.1): BLOB block ids and TEXT external ids, offsets recomputed, Adler-32
 * block checksums, MipmapCount equal to the chain, a chunk for every raster level, a refreshed
 * canvas preview, a live current layer, a new file id, MaxIndex updated, no orphan rows.
 *
 * Unverified against real CSP (the lead checks written files in CSP; see the report):
 * - folders are cloned from the root row with `LayerType` 0 and keep its `LayerMasking` 32;
 * - mask Offscreen geometry words and InitColor ([ClipAttributeWriter]);
 * - thumbnails are written without pixels and with every `Thumbnail…NeedRefresh` set to
 *   [THUMBNAIL_REFRESH] so CSP redraws them, as clipparse reports CSP does for new layers;
 * - correction layers ([correctionRow]) as measured in CSP's own files;
 * - `LayerUuid` follows the template's 10-4-4-4-10 digit grouping;
 * - lower mip levels are stored too (csp-format does; CSP itself sometimes omits them).
 */
class ClipWriter(private val template: File, private val directory: File) {

    fun write(plan: ClipPagePlan, source: ClipExportSource, destination: OutputStream) {
        val database = File.createTempFile("clip-write-", ".sqlite", directory)
        try {
            ClipContainer.open(template).extractDatabase(database)
            ClipContainerWriter(directory).use { container ->
                ClipDatabaseWriter.open(database).use { db ->
                    Session(plan, source, db, container).run()
                    db.finish()
                }
                container.finish(database, destination)
            }
        } finally {
            database.delete()
            File(database.path + "-journal").delete()
        }
    }

    private inner class Session(
        private val plan: ClipPagePlan,
        private val source: ClipExportSource,
        private val db: ClipDatabaseWriter,
        private val container: ClipContainerWriter,
    ) {
        private val ids = HashMap<String, Long>()
        private fun next(table: String): Long = (ids[table] ?: FIRST_ID).also { ids[table] = it + 1 }

        private val canvasId: Long
        private val rootProto: Map<String, Any?>
        private val paperProto: Map<String, Any?>
        private val rasterProto: Map<String, Any?>
        private val thumbnailProto: Map<Long, Map<String, Any?>>

        init {
            val layers = db.rows("Layer")
            fun proto(test: (Map<String, Any?>) -> Boolean, what: String) =
                layers.firstOrNull(test) ?: error("The Clip Studio template has no $what layer")
            rootProto = proto({ it["LayerType"] == TYPE_ROOT }, "root")
            paperProto = proto({ it["LayerType"] == TYPE_PAPER }, "paper")
            rasterProto = proto({ it["LayerType"] == TYPE_RASTER }, "raster")
            thumbnailProto = db.rows("LayerThumbnail").associateBy { it["LayerId"] as Long }
            canvasId = db.rows("Canvas").firstOrNull()?.get("MainId") as? Long ?: error("The Clip Studio template has no canvas")
        }

        fun run() {
            val layers = plan.flatten()
            val layerIds = IdentityHashMap<ClipLayerPlan, Long>()
            val rootId = next("Layer"); val paperId = next("Layer")
            layers.forEach { layerIds[it] = next("Layer") }
            val current = layers.lastOrNull { !it.folder }?.let(layerIds::get) ?: paperId
            // CSP adds these columns on first use, in this order; the template has none of them.
            if (layers.any { it.draft }) db.ensureColumn("Layer", "OutputAttribute")
            if (layers.any { it.reference }) db.ensureColumn("Layer", "ReferLayer")
            if (layers.any { it.adjustment != null }) db.ensureColumn("Layer", "FilterLayerInfo", "BLOB DEFAULT NULL")
            if (layers.any { it.layerColor != null }) listOf("DrawColorSubRed", "DrawColorSubGreen", "DrawColorSubBlue").forEach { db.ensureColumn("Layer", it) }
            if (layers.any { it.effects != null }) EFFECT_COLUMNS.forEach { (column, declaration) -> db.ensureColumn("Layer", column, declaration) }
            if (layers.any { it.text != null }) TEXT_COLUMNS.forEach { (column, declaration) -> db.ensureColumn("Layer", column, declaration) }
            // Pixels first: chunks are spooled while each layer's rows are collected.
            val rows = mutableListOf<Pair<String, Map<String, Any?>>>()
            fun firstOf(list: List<ClipLayerPlan>) = list.firstOrNull()?.let(layerIds::get) ?: 0L
            fun nextOf(list: List<ClipLayerPlan>, i: Int) = list.getOrNull(i + 1)?.let(layerIds::get) ?: 0L
            rows += "Layer" to folderRow(rootId, rootProto, firstChild = paperId, rows = rows)
            rows += "Layer" to paperRow(paperId, next = firstOf(plan.layers), rows = rows)
            fun emit(list: List<ClipLayerPlan>) {
                list.forEachIndexed { i, layer ->
                    if (layer.folder) emit(layer.children)
                    rows += "Layer" to layerRow(layer, requireNotNull(layerIds[layer]), nextOf(list, i), firstOf(layer.children), current, rows)
                }
            }
            emit(plan.layers)
            db.transaction {
                listOf("Layer", "Mipmap", "MipmapInfo", "Offscreen", "LayerThumbnail", "ExternalChunk").forEach(db::deleteAll)
                rows.forEach { (table, values) -> db.insert(table, values) }
                container.externalChunks.forEach { db.insert("ExternalChunk", mapOf("ExternalID" to it.id, "Offset" to it.offset)) }
                updateCanvas(rootId, current)
                ids.forEach { (table, nextId) -> db.update("ElemScheme", mapOf("MaxIndex" to nextId - 1), "TableName", table) }
                writePreview()
            }
        }

        private fun layerRow(layer: ClipLayerPlan, id: Long, next: Long, firstChild: Long, current: Long,
                             rows: MutableList<Pair<String, Map<String, Any?>>>): Map<String, Any?> {
            val correction = layer.adjustment
            val paperArgb = layer.paperArgb
            val values = when {
                layer.folder -> folderRow(id, rootProto, firstChild, rows)
                paperArgb != null -> paperSurface(id, paperArgb, rows)
                correction != null -> correctionRow(id, correction, rows)
                layer.text != null -> textRow(id, layer.text, rows)
                else -> rasterRow(id, layer, rows)
            }
            // Loaded after the pixels are written, so one surface is held at a time. A correction
            // layer always has a mask in CSP, stored with pixels (a chunkless mask reads as damaged):
            // a fully shown one when Inkloom has none.
            val maskSource = (if (layer.hasMask) source.mask(layer) else null)
                ?: if (correction != null) SHOWN_MASK else null
            val mask = maskSource?.let { surfaces(id, ClipPixelKind.ALPHA, rows, alpha = it, thumbnailKind = TYPE_RASTER) }
            val kind = when { layer.folder || layer.text != null -> 0L; correction != null -> TYPE_CORRECTION; paperArgb != null -> TYPE_PAPER; else -> TYPE_RASTER }
            val type = kind or (if (mask != null) MASK_BIT else 0L)
            return values + mapOf(
                "LayerName" to layer.name,
                "LayerType" to type,
                "LayerLock" to ((if (layer.locked) LOCK_EDIT else 0L) or (if (layer.alphaLock) LOCK_ALPHA else 0L)),
                "LayerClip" to if (layer.clipped) 1L else 0L,
                "LayerOpacity" to Math.round(layer.opacity * OPACITY_FULL).toLong(),
                "LayerComposite" to layer.composite.toLong(),
                "LayerFolder" to if (layer.folder) FOLDER_BIT or (if (layer.collapsed) FOLDER_CLOSED else 0L) else 0L,
                "LayerVisibility" to ((if (layer.visible) 1L else 0L) or (if (mask != null && layer.maskEnabled) MASK_ENABLED else 0L)),
                "LayerSelect" to if (id == current) 1L else 0L,
                "LayerNextIndex" to next,
                "LayerFirstChildIndex" to firstChild,
                "LayerLayerMaskMipmap" to (mask?.first ?: 0L),
                "LayerLayerMaskThumbnail" to (mask?.second ?: 0L),
            ) + palette(layer) + effects(layer) + (if (layer.reference) mapOf("ReferLayer" to 1L) else emptyMap()) +
                // CSP PRO 1.5 stores a draft as OutputAttribute 1 and leaves DraftLayer empty.
                (if (layer.draft) mapOf("OutputAttribute" to 1L) else emptyMap())
        }

        /** Layer property effects and layer colour as CSP stores them (sample fx, CSP PRO 1.5). */
        private fun effects(layer: ClipLayerPlan): Map<String, Any?> {
            val effects = layer.effects?.let { blob -> EFFECT_COLUMNS.dropLast(2).associate { it.first to EFFECT_TYPE as Any? } +
                mapOf("LayerEffectAttached" to 1L, "LayerEffectInfo" to blob) }.orEmpty()
            val color = layer.layerColor?.let { mapOf<String, Any?>("DrawColorEnable" to 1L) + color("DrawColorMain", it.darkArgb) +
                color("DrawColorSub", it.lightArgb) }.orEmpty()
            return effects + color
        }

        private fun palette(layer: ClipLayerPlan): Map<String, Any?> {
            val rgb = ClipImporter.TAGS.firstOrNull { it.first == layer.palette }?.second
            return mapOf("LayerUsePaletteColor" to if (rgb != null) 1L else 0L,
                "LayerPaletteRed" to channel(rgb?.ushr(16) ?: 0), "LayerPaletteGreen" to channel(rgb?.ushr(8) ?: 0),
                "LayerPaletteBlue" to channel(rgb ?: 0))
        }

        /**
         * A correction layer as CSP writes one (sample flags2): a white, chunkless render surface
         * like the paper's, `LayerMasking` 33, `SpecialRenderType` 13, thumbnail types 20, the
         * settings BLOB, and for a gradient map the two colour-mixing flags.
         */
        private fun correctionRow(id: Long, adjustment: LayerAdjustment, rows: MutableList<Pair<String, Map<String, Any?>>>): Map<String, Any?> {
            val init = ClipAttributeWriter.Init.Paper(ClipAttributeWriter.rgba(0xFFFFFFFFL))
            val (mipmap, thumbnail) = surfaces(id, ClipPixelKind.COLOR, rows, init = init, thumbnailKind = TYPE_RASTER)
            val gradient = if (adjustment.kind == LayerAdjustmentKind.GRADIENT_MAP) 1L else null
            return base(rasterProto, id) + mapOf("LayerRenderMipmap" to mipmap, "LayerRenderThumbnail" to thumbnail,
                "LayerMasking" to CORRECTION_MASKING, "SpecialRenderType" to CORRECTION_RENDER,
                "SetRenderThumbnailInfoType" to CORRECTION_THUMBNAIL, "DrawRenderThumbnailType" to CORRECTION_THUMBNAIL,
                "LayerColorTypeIndex" to null, "LayerColorTypeBlackChecked" to null, "LayerColorTypeWhiteChecked" to null,
                "FilterLayerInfo" to ClipCorrection.encode(adjustment),
                "FilterLayerV132" to gradient, "FilterLayerColorMixingInfo" to gradient)
        }

        /**
         * A text layer as CSP writes one (samples s4/text_*): `LayerType` 0, material content 110,
         * render types 40/40/50, a chunkless render surface, and the string and attributes with
         * no rendered image (attribute 50 is 0), so CSP lays the text out when it opens the file.
         */
        private fun textRow(id: Long, text: ClipTextPlan, rows: MutableList<Pair<String, Map<String, Any?>>>): Map<String, Any?> {
            val (mipmap, thumbnail) = surfaces(id, ClipPixelKind.COLOR, rows, thumbnailKind = TYPE_RASTER)
            return base(rasterProto, id) + mapOf("LayerRenderMipmap" to mipmap, "LayerRenderThumbnail" to thumbnail,
                "MaterialContentType" to TEXT_MATERIAL, "DrawToRenderOffscreenType" to TEXT_RENDER, "DrawToRenderMipmapType" to TEXT_RENDER,
                "MoveOffsetAndExpandType" to TEXT_MOVE, "TextLayerType" to 0L, "TextLayerString" to text.string,
                "TextLayerAttributes" to text.attributes, "TextLayerAttributesVersion" to 1L, "TextLayerNameAutoChangeEnabled" to 0L)
        }

        private fun rasterRow(id: Long, layer: ClipLayerPlan, rows: MutableList<Pair<String, Map<String, Any?>>>): Map<String, Any?> {
            val (mipmap, thumbnail) = surfaces(id, ClipPixelKind.COLOR, rows, argb = source.pixels(layer), thumbnailKind = TYPE_RASTER)
            return base(rasterProto, id) + mapOf("LayerRenderMipmap" to mipmap, "LayerRenderThumbnail" to thumbnail)
        }

        private fun folderRow(id: Long, proto: Map<String, Any?>, firstChild: Long, rows: MutableList<Pair<String, Map<String, Any?>>>): Map<String, Any?> {
            val (mipmap, thumbnail) = surfaces(id, ClipPixelKind.COLOR, rows, thumbnailKind = TYPE_ROOT)
            return base(proto, id) + mapOf("LayerRenderMipmap" to mipmap, "LayerRenderThumbnail" to thumbnail, "LayerFirstChildIndex" to firstChild)
        }

        private fun paperRow(id: Long, next: Long, rows: MutableList<Pair<String, Map<String, Any?>>>): Map<String, Any?> =
            paperSurface(id, plan.paperArgb, rows) + mapOf("LayerName" to plan.paperName, "LayerNextIndex" to next,
                "LayerVisibility" to if (plan.paperVisible) 1L else 0L)

        /** A paper layer as CSP writes one: a chunkless surface filled with [argb] and the colour as `DrawColorMain`. */
        private fun paperSurface(id: Long, argb: Long, rows: MutableList<Pair<String, Map<String, Any?>>>): Map<String, Any?> {
            val init = ClipAttributeWriter.Init.Paper(ClipAttributeWriter.rgba(argb))
            val (mipmap, thumbnail) = surfaces(id, ClipPixelKind.COLOR, rows, init = init, thumbnailKind = TYPE_PAPER, paperArgb = argb)
            return base(paperProto, id) + mapOf("LayerRenderMipmap" to mipmap, "LayerRenderThumbnail" to thumbnail) + color("DrawColorMain", argb)
        }

        private fun base(proto: Map<String, Any?>, id: Long): Map<String, Any?> =
            proto - ClipDatabaseWriter.PW_ID + mapOf("MainId" to id, "CanvasId" to canvasId, "LayerUuid" to uuid(),
                "LayerOffsetX" to 0L, "LayerOffsetY" to 0L, "LayerRenderOffscrOffsetX" to 0L, "LayerRenderOffscrOffsetY" to 0L,
                "LayerMaskOffsetX" to 0L, "LayerMaskOffsetY" to 0L, "LayerMaskOffscrOffsetX" to 0L, "LayerMaskOffscrOffsetY" to 0L,
                "LayerSelect" to 0L, "LayerNextIndex" to 0L, "LayerFirstChildIndex" to 0L,
                "LayerLayerMaskMipmap" to 0L, "LayerLayerMaskThumbnail" to 0L)

        /**
         * One surface's mip chain and thumbnail rows. With [argb] or [alpha] every level gets a
         * chunk; without, the Offscreens have none (root, folders and paper, as CSP stores them).
         * Returns the Mipmap and LayerThumbnail ids.
         */
        private fun surfaces(layerId: Long, kind: ClipPixelKind, rows: MutableList<Pair<String, Map<String, Any?>>>,
                             argb: ClipArgbSource? = null, alpha: ClipAlphaSource? = null,
                             init: ClipAttributeWriter.Init = if (kind == ClipPixelKind.ALPHA) ClipAttributeWriter.Init.MaskShown else ClipAttributeWriter.Init.None,
                             thumbnailKind: Long, paperArgb: Long = plan.paperArgb): Pair<Long, Long> {
            val pyramid = ClipPyramid(plan.width, plan.height, kind, directory)
            val encoded = when {
                argb != null -> pyramid.encodeArgb(argb)
                alpha != null -> pyramid.encodeAlpha(alpha)
                else -> null
            }
            try {
                val mipmapId = next("Mipmap")
                val infoIds = pyramid.levels.map { next("MipmapInfo") }
                pyramid.levels.forEachIndexed { level, (w, h) ->
                    val offscreenId = next("Offscreen")
                    val externalId = ClipContainerWriter.newExternalId()
                    val stored = encoded?.get(level)
                    if (stored != null) container.addChunk(externalId, stored.file)
                    rows += "Offscreen" to offscreen(offscreenId, layerId, ClipAttributeWriter.attribute(w, h, kind, init, stored?.blockSizes), externalId)
                    rows += "MipmapInfo" to mapOf("MainId" to infoIds[level], "CanvasId" to canvasId, "LayerId" to layerId,
                        "ThisScale" to 100.0 / (1 shl level), "Offscreen" to offscreenId, "NextIndex" to (infoIds.getOrNull(level + 1) ?: 0L))
                }
                rows += "Mipmap" to mapOf("MainId" to mipmapId, "CanvasId" to canvasId, "LayerId" to layerId,
                    "MipmapCount" to pyramid.levels.size.toLong(), "BaseMipmapInfo" to infoIds.first())
                return mipmapId to thumbnail(layerId, thumbnailKind, rows, paperArgb)
            } finally { encoded?.forEach { it.file.delete() } }
        }

        private fun thumbnail(layerId: Long, kind: Long, rows: MutableList<Pair<String, Map<String, Any?>>>, paperArgb: Long): Long {
            val protoLayer = when (kind) { TYPE_ROOT -> rootProto; TYPE_PAPER -> paperProto; else -> rasterProto }
            val proto = thumbnailProto[protoLayer["MainId"] as Long] ?: error("The Clip Studio template has no layer thumbnail")
            val id = next("LayerThumbnail"); val offscreenId = next("Offscreen")
            rows += "Offscreen" to offscreen(offscreenId, layerId, ClipAttributeWriter.attribute(THUMBNAIL, THUMBNAIL, ClipPixelKind.COLOR,
                ClipAttributeWriter.Init.None), ClipContainerWriter.newExternalId())
            val refresh = proto.keys.filter { it.startsWith("Thumbnail") && it.contains("NeedRefresh") }.associateWith { THUMBNAIL_REFRESH }
            val paper = if (kind == TYPE_PAPER) color("ThumbnailMainColor", paperArgb) else emptyMap()
            rows += "LayerThumbnail" to (proto - ClipDatabaseWriter.PW_ID + refresh + paper + mapOf("MainId" to id, "CanvasId" to canvasId,
                "LayerId" to layerId, "ThumbnailOffscreen" to offscreenId,
                "ThumbnailCanvasWidth" to plan.width.toLong(), "ThumbnailCanvasHeight" to plan.height.toLong()))
            return id
        }

        private fun offscreen(id: Long, layerId: Long, attribute: ByteArray, externalId: String) = mapOf(
            "MainId" to id, "CanvasId" to canvasId, "LayerId" to layerId, "Attribute" to attribute,
            // Stored as a BLOB: CSP shows a TEXT id as a fully transparent layer.
            "BlockData" to externalId.toByteArray(Charsets.US_ASCII))

        private fun updateCanvas(rootId: Long, current: Long) {
            val width = plan.width.toDouble(); val height = plan.height.toDouble(); val dpi = plan.dpi.toDouble()
            db.update("Canvas", mapOf("CanvasUnit" to 0L, "CanvasWidth" to width, "CanvasHeight" to height, "CanvasResolution" to dpi,
                "CanvasRootFolder" to rootId, "CanvasCurrentLayer" to current), "MainId", canvasId)
            db.update("Project", mapOf("DefaultPageUnit" to 0L, "DefaultPageWidth" to width, "DefaultPageHeight" to height,
                "DefaultPageResolution" to dpi) + color("DefaultPagePaper", plan.paperArgb))
        }

        private fun writePreview() {
            val (w, h) = ClipPreview.size(plan.width, plan.height)
            val png = ClipPreview.png(w, h, plan.dpi, source.preview(w, h), if (plan.paperVisible) plan.paperArgb.toInt() else 0)
            db.update("CanvasPreview", mapOf("ImageType" to 1L, "ImageWidth" to w.toLong(), "ImageHeight" to h.toLong(), "ImageData" to png))
        }

        private fun color(prefix: String, argb: Long): Map<String, Any?> = mapOf(
            "${prefix}Red" to channel((argb ushr 16).toInt()), "${prefix}Green" to channel((argb ushr 8).toInt()), "${prefix}Blue" to channel(argb.toInt()))
    }

    companion object {
        private const val FIRST_ID = 2L
        const val TYPE_ROOT = 256L
        const val TYPE_PAPER = 1584L
        const val TYPE_RASTER = 1L
        const val TYPE_CORRECTION = 4096L
        const val CORRECTION_MASKING = 33L
        const val CORRECTION_RENDER = 13L
        const val CORRECTION_THUMBNAIL = 20L
        const val MASK_BIT = 2L
        const val MASK_ENABLED = 2L
        const val FOLDER_BIT = 1L
        const val FOLDER_CLOSED = 16L
        const val LOCK_EDIT = 1L
        const val LOCK_ALPHA = 16L
        const val OPACITY_FULL = 256
        const val THUMBNAIL = 512
        const val THUMBNAIL_REFRESH = 50L
        const val TEXT_MATERIAL = 110L
        const val TEXT_RENDER = 40L
        const val TEXT_MOVE = 50L

        /** The text columns CSP adds to `Layer`, with CSP's declarations (sample s4/text_right). */
        private val TEXT_COLUMNS = listOf("MaterialContentType" to "INTEGER DEFAULT NULL", "TextLayerType" to "INTEGER DEFAULT NULL",
            "TextLayerString" to "BLOB DEFAULT NULL", "TextLayerAttributes" to "BLOB DEFAULT NULL",
            "TextLayerStringArray" to "NULL DEFAULT NULL", "TextLayerAttributesArray" to "NULL DEFAULT NULL",
            "TextLayerAddAttributesV01" to "BLOB DEFAULT NULL", "TextLayerAttributesVersion" to "INTEGER DEFAULT NULL",
            "TextLayerVersion" to "NULL DEFAULT NULL", "TextLayerNameAutoChangeEnabled" to "INTEGER DEFAULT NULL")

        /** Added by CSP, in this order, when a layer first gets an effect; the six render types are 10 on such a layer. */
        private val EFFECT_COLUMNS = listOf("EffectLayerRenderType", "EffectRenderType", "EffectReferAreaType", "EffectSetUpdateRectType",
            "EffectOffscreenFixType", "EffectOffscreenMoveType", "LayerEffectAttached").map { it to "INTEGER DEFAULT NULL" } +
            ("LayerEffectInfo" to "BLOB DEFAULT NULL")
        private const val EFFECT_TYPE = 10L

        /** A mask that shows everything. */
        private val SHOWN_MASK = ClipAlphaSource { _, rows, width, out -> out.fill(-1, 0, rows * width) }

        /** CSP colour channels: the 8-bit value repeated through a u32 (255 → 0xFFFFFFFF). */
        fun channel(value: Int): Long = (value and 255).toLong() * 0x01010101L

        /** A random id in the template's grouping of 32 hex digits: 10-4-4-4-10. */
        fun uuid(): String {
            val hex = UUID.randomUUID().toString().replace("-", "")
            return listOf(hex.substring(0, 10), hex.substring(10, 14), hex.substring(14, 18), hex.substring(18, 22), hex.substring(22)).joinToString("-")
        }
    }
}
