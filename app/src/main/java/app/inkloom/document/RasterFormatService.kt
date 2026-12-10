package app.inkloom.document

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.util.Xml
import app.inkloom.engine.v5.surface.*
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import java.io.*
import java.util.zip.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.xmlpull.v1.XmlPullParser

/** File interchange lives outside document storage; imports are fully prepared before publication. */
internal class RasterFormatService(private val context: Context, private val assets: DocumentAssetService) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    companion object {
        /** Formats whose pixels follow [PageRasterExportOptions.colorMode]. */
        val COLOR_MODE_FORMATS = setOf(RasterFileFormat.PNG, RasterFileFormat.JPEG, RasterFileFormat.TIFF, RasterFileFormat.PSD, RasterFileFormat.PSB)
        /** Photoshop formats, which can also be 16 bits per channel. */
        val PSD_FORMATS = setOf(RasterFileFormat.PSD, RasterFileFormat.PSB)
        /**
         * Layered export (PSD, OpenRaster, layered PNG) renders and writes one layer at a time, so it
         * allows the whole canvas budget, 8192 px a side and 64 MP; A4 at 600 dpi is about 35 MP.
         */
        const val STACK_MAX_PIXELS = 67_108_864L
        /** Layered formats that keep draft layers as drafts instead of following the export option. */
        val DRAFT_KEEPING_FORMATS = setOf(RasterFileFormat.LAYERED_PNG, RasterFileFormat.CLIP)
        /** Formats with no transparency: the paper is always drawn. */
        val OPAQUE_FORMATS = setOf(RasterFileFormat.JPEG, RasterFileFormat.BMP)
        /** Formats that carry an ICC profile (Embed ICC profile). */
        val PROFILE_FORMATS = setOf(RasterFileFormat.PNG, RasterFileFormat.JPEG, RasterFileFormat.TIFF, RasterFileFormat.PSD, RasterFileFormat.PSB)
        /** Formats with a quality setting, whose file size the export dialog shows. */
        val QUALITY_FORMATS = setOf(RasterFileFormat.JPEG, RasterFileFormat.WEBP)

        /**
         * A layer as the layered PNG's Inkloom metadata keeps it beside its PNG: what the PNG already
         * shows (vector lines, the figure, Edge, Tone, Extract line, expression and reduced colour,
         * texture) is left out, so opening the file does not apply it a second time. Folders keep
         * theirs: a folder's properties act on its children, which are not drawn with them.
         */
        fun layeredPngLayer(layer: InkLayer): InkLayer {
            val stripped = layer.copy(rasterTileSurface = null, mask = layer.mask?.copy(surface = null))
            return if (layer.role == LayerRole.FOLDER) stripped else stripped.copy(vector = null, figure = null, borderEffect = null,
                toneEffect = null, lineExtract = null, expressionColor = null, decreaseColor = null, textureOverlay = null, paperTexture = null)
        }
    }
    private val oraModes = mapOf(LayerBlendMode.NORMAL to "svg:src-over", LayerBlendMode.MULTIPLY to "svg:multiply",
        LayerBlendMode.SCREEN to "svg:screen", LayerBlendMode.ADD to "svg:plus", LayerBlendMode.OVERLAY to "svg:overlay",
        LayerBlendMode.DARKEN to "svg:darken", LayerBlendMode.LIGHTEN to "svg:lighten", LayerBlendMode.COLOR_DODGE to "svg:color-dodge",
        LayerBlendMode.COLOR_BURN to "svg:color-burn", LayerBlendMode.HARD_LIGHT to "svg:hard-light", LayerBlendMode.SOFT_LIGHT to "svg:soft-light",
        LayerBlendMode.DIFFERENCE to "svg:difference", LayerBlendMode.HUE to "svg:hue", LayerBlendMode.SATURATION to "svg:saturation",
        LayerBlendMode.COLOR to "svg:color", LayerBlendMode.LUMINOSITY to "svg:luminosity")
    @Serializable private data class Stack(val version: Int = 1, val width: Int, val height: Int, val dpi: Float,
        val layers: List<InkLayer>, val files: Map<String, String>, val masks: Map<String, String>)

    fun export(source: InkPage, uri: Uri, requested: PageRasterExportOptions) {
        // Grey and black-and-white output applies to flat images and Photoshop files only; CMYK to JPEG, TIFF, PSD and PSB.
        val chosen = when {
            requested.format !in COLOR_MODE_FORMATS -> ExportColorMode.COLOR
            requested.colorMode == ExportColorMode.AUTO -> ExportColorMode.auto(source)
            requested.colorMode == ExportColorMode.CMYK && requested.format !in ExportColorMode.CMYK_FORMATS -> ExportColorMode.COLOR
            else -> requested.colorMode
        }
        val options = requested.copy(colorMode = chosen)
        // Inkloom's own layered package and .clip files keep drafts as drafts; other outputs follow the option.
        // Movie layers show the frame the canvas shows, not their first frame.
        val page = MovieFrames.shown(assets, source).let { source -> when {
            options.format in DRAFT_KEEPING_FORMATS -> source
            options.includeDraftLayers -> DraftLayerOutput.asOrdinaryLayers(source)
            else -> DraftLayerOutput.withoutDrafts(source)
        } }
        if(options.format == RasterFileFormat.PNG) { assets.exportPagePng(page, uri, options); return }
        // Pixel layer formats keep each layer's own numbers, as PSD does; the file says which profile they are in.
        val layerProfile = page.colorManagement.assignedProfile?.takeIf { options.embedProfile }?.let(app.inkloom.color.IccColorPipeline::profile)
        if(options.format == RasterFileFormat.ASEPRITE) { exportAseprite(page, uri, layerProfile); return }
        if(options.format == RasterFileFormat.TILED) { exportTiled(page, uri, options.tileSize, layerProfile); return }
        val width = options.width ?: PagePngExportSize.from(page).width
        val height = options.height ?: PagePngExportSize.from(page).height
        require(width in 1..8192 && height in 1..8192)
        if(options.format == RasterFileFormat.CLIP) {
            require(width.toLong()*height <= STACK_MAX_PIXELS) { "Layered export supports up to 64 megapixels; use PNG or TIFF for larger pages" }
            try { ClipPageExport(context, assets).export(page, uri, options, width, height) } catch(failure: OutOfMemoryError) {
                throw IllegalStateException("Not enough memory for $width × $height px layers; use PNG or TIFF, or a smaller size", failure)
            }; return
        }
        if(options.format in PSD_FORMATS + setOf(RasterFileFormat.OPEN_RASTER, RasterFileFormat.LAYERED_PNG)) {
            try { exportStack(page, uri, options, width, height) } catch(failure: OutOfMemoryError) {
                // One layer at a time still has to fit; the unwound layer is free again by now.
                throw IllegalStateException("Not enough memory for $width × $height px layers; use PNG or TIFF, or a smaller size", failure)
            }; return
        }
        if(options.format==RasterFileFormat.CMYK_TIFF || options.colorMode==ExportColorMode.CMYK) { exportCmyk(page, uri, options, width, height); return }
        // The composite is converted to the output profile; JPEG and TIFF carry it, other formats hold the converted colours.
        // The composite was converted with the saving defaults, so it carries the same profile.
        val profile = app.inkloom.color.OutputProfiles.rgb(app.inkloom.color.OutputProfiles.withDefaults(page.colorManagement))?.takeIf { options.embedProfile }
        val temporary = File.createTempFile("raster-composite-", ".png", context.cacheDir)
        try {
            assets.exportPagePng(page, Uri.fromFile(temporary), options.copy(format = RasterFileFormat.PNG,
                includeBackground = options.includeBackground || options.format in OPAQUE_FORMATS))
            context.contentResolver.openOutputStream(uri)?.use { output -> when(options.format) {
                RasterFileFormat.JPEG -> {
                    require(width.toLong()*height <= 16_777_216L) { "JPEG currently supports up to 16 megapixels; use PNG/TIFF for larger pages" }
                    val bitmap = BitmapFactory.decodeFile(temporary.path) ?: error("Could not decode export composite")
                    val jpeg = try { java.io.ByteArrayOutputStream().also { check(bitmap.compress(Bitmap.CompressFormat.JPEG, options.quality.coerceIn(1,100), it)) }.toByteArray() }
                        finally { bitmap.recycle() }
                    val rgb = options.colorMode == ExportColorMode.COLOR
                    output.write(if (profile != null && rgb) JpegIcc.embed(jpeg, profile) else jpeg)
                }
                RasterFileFormat.TIFF -> withPngRows(temporary) { row ->
                    val channels = ExportChannels.of(options.colorMode, options.includeBackground)
                    TiffRasterCodec.write(output, width, height, options.dpi ?: page.dpi, channels,
                        profile?.takeIf { channels == ExportChannels.RGBA }, row) }
                RasterFileFormat.WEBP -> {
                    require(width.toLong()*height <= 16_777_216L) { "WebP currently supports up to 16 megapixels; use PNG/TIFF for larger pages" }
                    val bitmap = BitmapFactory.decodeFile(temporary.path) ?: error("Could not decode export composite")
                    try { FlatImageWriters.writeWebp(bitmap, options.quality, output) } finally { bitmap.recycle() }
                }
                RasterFileFormat.BMP -> withPngRows(temporary) { row -> FlatImageWriters.writeBmp(output, width, height, options.dpi ?: page.dpi, row) }
                RasterFileFormat.TARGA -> withPngRows(temporary) { row -> FlatImageWriters.writeTarga(output, width, height, !options.includeBackground, row) }
                else -> error("Unsupported export format")
            } } ?: error("Could not open export destination")
        } finally { temporary.delete() }
    }

    /**
     * CMYK Color: the page over white through the page's CMYK profile (or Preferences'),
     * written as a CMYK TIFF, JPEG or a flat PSD/PSB with the profile embedded.
     */
    private fun exportCmyk(page: InkPage, uri: Uri, options: PageRasterExportOptions, width: Int, height: Int) {
        val profile=(page.colorManagement.cmykProfile?.let(app.inkloom.color.IccColorPipeline::profile) ?: app.inkloom.color.ColorDefaults.cmykBytes())
            ?: error("Select a CMYK profile in Color management or in Preferences before CMYK export")
        require(app.inkloom.color.NativeColorManagement.profileKind(profile)==2) { "CMYK output requires a CMYK ICC profile" }
        val embedded = profile.takeIf { options.embedProfile }
        val dpi = options.dpi ?: page.dpi
        app.inkloom.color.IccColorPipeline(page.colorManagement,cmykProfile=profile).use { pipeline ->
            assets.withPageLinearRows(page,width,height,true) { row ->
                fun inks(y: Int, bytes: ByteArray) {
                    val pixels=row(y)
                    for(x in 0 until width) { val a=pixels[x*4+3];for(c in 0..2)pixels[x*4+c]=pixels[x*4+c]*a+1-a;pixels[x*4+3]=1f }
                    pipeline.convert(pixels,cmyk=bytes)
                }
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    when (options.format) {
                        RasterFileFormat.JPEG -> CmykJpegWriter.write(output, width, height, options.quality, dpi, embedded, ::inks)
                        RasterFileFormat.PSD, RasterFileFormat.PSB ->
                            PsdCmykWriter.write(output, width, height, options.format == RasterFileFormat.PSB, dpi, embedded, context.cacheDir, ::inks)
                        else -> TiffRasterCodec.writeCmyk(output, width, height, dpi, embedded, ::inks)
                    }
                } ?: error("Could not open export destination")
            }
        }
    }

    /** The size in bytes [page] exports to with [options], written to a scratch file and measured. */
    fun exportedSize(page: InkPage, options: PageRasterExportOptions): Long {
        val file = File.createTempFile("export-size-", ".${options.format.extension}", context.cacheDir)
        try { export(page, Uri.fromFile(file), options); return file.length() } finally { file.delete() }
    }

    /** [onWarning] hears of a file that opened but not wholly as saved. */
    /** [checkCancelled] throws to stop; it is called while copying and before each layer is stored. */
    fun import(uri: Uri, name: String, onWarning: (ImportWarning) -> Unit = {}, checkCancelled: () -> Unit = {}): InkDocument {
        val extension = name.substringAfterLast('.').lowercase()
        val temporary = File.createTempFile("artwork-import-", ".$extension", context.cacheDir)
        val reservations = mutableListOf<RasterTileSurfaceRef>(); val masks = mutableListOf<String>()
        try {
            context.contentResolver.openInputStream(uri)?.use { input -> temporary.outputStream().use { output ->
                val buffer = ByteArray(64*1024); var count = 0L
                while(true) { checkCancelled(); val n = input.read(buffer); if(n < 0) break; count += n; require(count <= 1_073_741_824L) { "Artwork exceeds 1 GB import limit" }; output.write(buffer,0,n) }
            } } ?: error("Unreadable artwork")
            fun save(surface: PixelTileSurface): RasterTileSurfaceRef { checkCancelled(); return assets.saveRasterTileSurface(surface).also(reservations::add) }
            // .clip files are recognised by their CSFCHUNK magic, whatever the name says.
            val format = if (app.inkloom.document.clip.ClipContainer.isClip(temporary)) "clip" else extension
            val pages = when(format) {
                "tif", "tiff" -> TiffRasterCodec.read(temporary).map { image ->
                    // CMYK opens as RGB through its profile (or the default CMYK profile).
                    val pixels = image.cmyk?.let { inks -> app.inkloom.color.ColorDefaults.cmykToRgb(inks, image.profile)
                        ?.let { CmykInks.converted(image.pixels, inks) { _ -> it } } } ?: image.pixels
                    val ref = save(surface(image.width, image.height, pixels))
                    InkPage(width=image.width.toFloat(), height=image.height.toFloat(), dpi=image.dpi,
                        layers=listOf(InkLayer(name="Image", rasterTileSurface=ref)),
                        colorManagement=keptProfile(image.profile.takeIf { image.cmyk == null }))
                }
                "psd", "psb" -> listOf(PsdRasterCodec.read(temporary).let { read ->
                    read.warning?.let(onWarning)
                    // CMYK layers open as RGB through the file's profile (or the default CMYK profile), each from its own inks.
                    val cmyk = read.layers.any { it.inks != null }
                    val image = if (!cmyk) read else read.copy(layers = read.layers.map { layer ->
                        val inks = layer.inks?.takeIf { it.isNotEmpty() } ?: return@map layer
                        app.inkloom.color.ColorDefaults.cmykToRgb(inks, read.profile)
                            ?.let { rgb -> layer.copy(pixels = CmykInks.converted(layer.pixels, inks) { _ -> rgb }) } ?: layer
                    })
                    importPsd(image, ::save, masks).copy(colorManagement = keptProfile(read.profile.takeIf { !cmyk }))
                })
                "clip" -> listOf(importClip(temporary, ::save, masks))
                "ora", "zip" -> listOf(readingFile(if (extension == "ora") "OpenRaster" else "layered") {
                    if (extension == "zip" && isPixelProject(temporary)) importPixelProject(temporary, ::save) else importStack(temporary, ::save, masks)
                })
                "aseprite", "ase" -> listOf(importAseprite(app.inkloom.pixel.AsepriteReader.read(temporary.readBytes()), ::save))
                else -> error("Unsupported layered artwork extension")
            }
            checkCancelled()
            val pixel = pages.all { it.pixelArt }
            return InkDocument(title=name.substringBeforeLast('.'), pages=pages, kind=if (pixel) DocumentKind.PIXEL else DocumentKind.NOTEBOOK)
        } finally {
            temporary.delete(); reservations.forEach(assets::releaseRasterTileReservation); masks.forEach(assets::releaseAssetReservation)
        }
    }

    /**
     * An Aseprite file as one pixel-art page. A single frame keeps its layers and groups; an
     * animation becomes an animation folder with one flattened cel per frame, timed as in the file.
     */
    private fun importAseprite(file: app.inkloom.pixel.AsepriteReader.File, save: (PixelTileSurface) -> RasterTileSurfaceRef): InkPage {
        val w = file.width; val h = file.height
        val layers = mutableListOf<InkLayer>()
        if (file.frames.size == 1) {
            val frame = file.frames.single()
            // Rebuild the tree from levels, then list it bottom first with each group just above its children.
            class Node(val index: Int, val children: MutableList<Node> = mutableListOf())
            val roots = mutableListOf<Node>(); val open = mutableListOf<Node>()
            file.layers.forEachIndexed { index, layer ->
                val node = Node(index)
                while (open.size > layer.level) open.removeAt(open.lastIndex)
                (open.lastOrNull()?.children ?: roots) += node
                if (layer.group) open += node
            }
            fun emit(nodes: List<Node>, parent: String?) {
                nodes.forEach { node ->
                    val source = file.layers[node.index]
                    val id = java.util.UUID.randomUUID().toString()
                    if (source.group) {
                        emit(node.children, id)
                        layers += InkLayer(id = id, name = source.name.ifBlank { "Group" }, role = LayerRole.FOLDER, parentId = parent,
                            visible = source.visible, opacity = source.opacity / 255f)
                    } else {
                        val ref = frame.cels[node.index]?.let { save(surface(w, h, it)) }
                        layers += InkLayer(id = id, name = source.name.ifBlank { "Layer" }, parentId = parent, rasterTileSurface = ref,
                            visible = source.visible, opacity = source.opacity / 255f)
                    }
                }
            }
            emit(roots, null)
        } else {
            val shortest = file.frames.minOf { it.durationMs }.coerceAtLeast(10)
            val frameRate = Math.round(1000f / shortest).coerceIn(1, 60)
            val folderId = java.util.UUID.randomUUID().toString()
            // A frame identical to an earlier one (an Aseprite linked cel, or a held pose) links to that cel's drawing.
            val drawn = mutableListOf<Pair<IntArray, String>>()
            val cels = file.frames.mapIndexed { index, frame ->
                val pixels = file.flatten(index)
                val id = drawn.firstOrNull { it.first.contentEquals(pixels) }?.second ?: java.util.UUID.randomUUID().toString().also { id ->
                    layers += InkLayer(id = id, name = "Frame ${index + 1}", parentId = folderId, visible = index == 0,
                        rasterTileSurface = save(surface(w, h, pixels)))
                    drawn += pixels to id
                }
                AnimationCel(id, Math.round(frame.durationMs * frameRate / 1000f).coerceAtLeast(1))
            }
            val tags = file.tags.filter { it.from in cels.indices }.map { tag ->
                AnimationTag(tag.name.take(40), tag.from, tag.to.coerceIn(tag.from, cels.lastIndex), AnimationPlayOrder.entries[tag.direction.coerceIn(0, 2)])
            }
            layers += InkLayer(id = folderId, name = "Animation", role = LayerRole.FOLDER,
                animation = AnimationFolder(frameRate = frameRate, cels = cels, current = cels.first().layerId, tags = tags))
        }
        return InkPage(width = w.toFloat(), height = h.toFloat(), dpi = 72f, pixelArt = true, pixelAspect = file.pixelAspect,
            background = PageBackground.Paper(colorArgb = 0xFFFFFFFF),
            layers = defaultInkLayers().filter { it.role == LayerRole.BACKGROUND } + layers)
    }

    /**
     * A pixel-art page as an Aseprite file at its own size: an animation folder's frames with their
     * times on one layer, or each visible layer as an Aseprite layer.
     */
    private fun exportAseprite(page: InkPage, uri: Uri, profile: ByteArray?) {
        require(page.pixelArt) { "Aseprite export is for pixel art" }
        val size = PagePngExportSize.from(page); val w = size.width; val h = size.height
        fun straight(snapshot: PixelTileSurfaceSnapshot): IntArray = snapshot.copyPremultipliedPixels(PixelRect(0, 0, w, h)).let { pixels ->
            IntArray(pixels.size) { i -> val p = pixels[i]; val a = p ushr 24
                if (a == 0) 0 else if (a == 255) p else (a shl 24) or (((p ushr 16 and 255) * 255 / a).coerceAtMost(255) shl 16) or
                    (((p ushr 8 and 255) * 255 / a).coerceAtMost(255) shl 8) or ((p and 255) * 255 / a).coerceAtMost(255) }
        }
        val folder = page.layers.firstOrNull { it.animation != null && it.animation.cels.isNotEmpty() }
        val (names, frames) = if (folder != null) {
            listOf(folder.name.ifBlank { "Frames" }) to AnimationExport.frames(page, folder.id, all = true).map { frame ->
                // Each frame is its cel alone, on a transparent canvas.
                // A frame with no cel is an empty Aseprite cel.
                val cel = frame.page.layers.firstOrNull { it.id == frame.celId }
                app.inkloom.pixel.AsepriteWriter.Frame(frame.delayCentiseconds * 10, listOf(cel?.let { straight(assets.renderIsolatedLayer(frame.page, it, w, h)) }))
            }
        } else {
            val layers = page.layers.filter { it.visible && it.role != LayerRole.FOLDER && it.role != LayerRole.BACKGROUND && it.rasterTileSurface != null }
            require(layers.isNotEmpty()) { "Nothing to export" }
            layers.map { it.name } to listOf(app.inkloom.pixel.AsepriteWriter.Frame(100, layers.map { straight(assets.renderIsolatedLayer(page, it, w, h)) }))
        }
        // With a tileset, every still layer made wholly of its tiles is written as a tilemap layer.
        val tilemap = page.tileset?.takeIf { folder == null && it.tiles.isNotEmpty() }?.let { set ->
            val ids = frames.single().cels.withIndex().mapNotNull { (i, pixels) ->
                pixels?.let { app.inkloom.pixel.Tilesets.ids(set, it, w, h) }?.takeIf { cells -> cells.any { c -> c != 0 } }?.let { i to it }
            }.toMap()
            if (ids.isEmpty()) null else app.inkloom.pixel.AsepriteWriter.Tilemap(set.size, app.inkloom.pixel.Tilesets.tiles(set),
                (w + set.size - 1) / set.size, (h + set.size - 1) / set.size, ids)
        }
        // One Aseprite frame per cel, so tags keep their cel positions.
        val tags = folder?.animation?.tags.orEmpty().map { app.inkloom.pixel.AsepriteReader.Tag(it.name, it.from, it.to, it.playOrder.ordinal) }
        context.contentResolver.openOutputStream(uri)?.use { output -> app.inkloom.pixel.AsepriteWriter.write(output, w, h, names, frames, tags, page.pixelAspect, tilemap, profile) }
            ?: error("Could not open export destination")
    }

    /** A pixel-art page as a Tiled map: each visible layer a tile layer over one shared, deduplicated tileset. */
    private fun exportTiled(page: InkPage, uri: Uri, tileSize: Int, profile: ByteArray?) {
        require(page.pixelArt) { "Tiled export is for pixel art" }
        val size = PagePngExportSize.from(page); val w = size.width; val h = size.height
        val layers = page.layers.filter { it.visible && it.role != LayerRole.FOLDER && it.role != LayerRole.BACKGROUND && it.rasterTileSurface != null }
        require(layers.isNotEmpty()) { "Nothing to export" }
        val map = app.inkloom.pixel.TileMaps.build(layers.map { it.name to app.inkloom.pixel.PixelSurfaces.straight(assets.renderIsolatedLayer(page, it, w, h)) }, w, h, tileSize.coerceIn(1, 256))
        val (pixels, iw, ih) = app.inkloom.pixel.TileMaps.tilesetImage(map.tileset)
        val image = Bitmap.createBitmap(pixels, iw, ih, Bitmap.Config.ARGB_8888)
        try {
            context.contentResolver.openOutputStream(uri)?.use { output -> ZipOutputStream(output).use { zip ->
                val png = java.io.ByteArrayOutputStream().also { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }.toByteArray()
                zip.putNextEntry(ZipEntry("tiles.png")); zip.write(profile?.let { PngIcc.embed(png, it) } ?: png); zip.closeEntry()
                zip.putNextEntry(ZipEntry("map.tmj")); zip.write(app.inkloom.pixel.TileMaps.tmj(map, "tiles.png", iw, ih).toByteArray()); zip.closeEntry()
            } } ?: error("Could not open export destination")
        } finally { image.recycle() }
    }

    private fun isPixelProject(file: File): Boolean = runCatching { ZipFile(file).use(app.inkloom.pixel.PixelProjectZip::isProject) }.getOrDefault(false)

    /** 豆豆速写's or 像素's pixel canvas: its layers and groups, or for several frames an animation folder. */
    private fun importPixelProject(file: File, save: (PixelTileSurface) -> RasterTileSurfaceRef): InkPage = ZipFile(file).use { zip ->
        val project = requireNotNull(app.inkloom.pixel.PixelProjectZip.read(zip)) { "No pixel canvas in the zip" }
        val meta = project.meta; val w = meta.width; val h = meta.height
        fun pixels(layerId: Long, frame: Int): IntArray? = project.layerPng(layerId, frame)?.let { bytes ->
            val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)) { "Unreadable layer image" }
            try {
                IntArray(w * h).also { out ->
                    val pw = minOf(w, bitmap.width); val ph = minOf(h, bitmap.height)
                    bitmap.getPixels(out, 0, w, 0, 0, pw, ph)
                }
            } finally { bitmap.recycle() }
        }
        val layers = mutableListOf<InkLayer>()
        if (meta.frames == 1) {
            val ids = meta.layers.associate { it.id to java.util.UUID.randomUUID().toString() }
            meta.layers.forEach { source ->
                val parent = source.parent?.let(ids::get)
                layers += if (source.group) InkLayer(id = ids.getValue(source.id), name = source.name, role = LayerRole.FOLDER, parentId = parent,
                    visible = source.visible, opacity = source.opacity.coerceIn(0f, 1f))
                else InkLayer(id = ids.getValue(source.id), name = source.name, parentId = parent, visible = source.visible,
                    opacity = source.opacity.coerceIn(0f, 1f), rasterTileSurface = pixels(source.id, 0)?.let { save(surface(w, h, it)) })
            }
        } else {
            // Each frame flattened from its visible layers, bottom first.
            val shown = meta.layers.filter { !it.group && it.visible && generateSequence(it.parent) { id -> meta.layers.firstOrNull { l -> l.id == id }?.parent }
                .all { id -> meta.layers.firstOrNull { l -> l.id == id }?.visible != false } }
            val durations = (0 until meta.frames).map(project::durationMs)
            val frameRate = Math.round(1000f / durations.min().coerceAtLeast(10)).coerceIn(1, 60)
            val folderId = java.util.UUID.randomUUID().toString()
            val cels = (0 until meta.frames).map { frame ->
                val flat = IntArray(w * h)
                shown.forEach { layer -> pixels(layer.id, frame)?.forEachIndexed { i, p -> if (p ushr 24 != 0) flat[i] = app.inkloom.pixel.PixelOps.over(p, flat[i], layer.opacity) } }
                val id = java.util.UUID.randomUUID().toString()
                layers += InkLayer(id = id, name = "Frame ${frame + 1}", parentId = folderId, visible = frame == 0, rasterTileSurface = save(surface(w, h, flat)))
                AnimationCel(id, Math.round(durations[frame] * frameRate / 1000f).coerceAtLeast(1))
            }
            layers += InkLayer(id = folderId, name = "Animation", role = LayerRole.FOLDER,
                animation = AnimationFolder(frameRate = frameRate, cels = cels, current = cels.first().layerId))
        }
        InkPage(width = w.toFloat(), height = h.toFloat(), dpi = 72f, pixelArt = true, background = PageBackground.Paper(colorArgb = 0xFFFFFFFF),
            layers = defaultInkLayers().filter { it.role == LayerRole.BACKGROUND } + layers)
    }

    private fun exportStack(page: InkPage, uri: Uri, options: PageRasterExportOptions, width: Int, height: Int) {
        // PSD and PSB carry curves and levels adjustment layers; other kinds and formats refuse.
        val psd = options.format in PSD_FORMATS
        require(page.layers.none { (it.role == LayerRole.ADJUSTMENT && !(psd && it.adjustment?.let(PsdAdjustment::encode) != null)) ||
            it.colorReplacement != null || it.hasPropertyEffects() }) {
            "Interchange export requires raster layers without adjustment layers (PSD keeps curves and levels), layer color replacement or layer property effects; flatten a copy first" }
        require(width.toLong()*height <= STACK_MAX_PIXELS) { "Layered export supports up to 64 megapixels; use PNG or TIFF for larger pages" }
        if(options.format in PSD_FORMATS) { PsdPageExport(context, assets).export(page, uri, options, width, height); return }
        var selected = page.layers.filter { it.role != LayerRole.BACKGROUND }
        require(selected.isNotEmpty())
        if(options.format == RasterFileFormat.OPEN_RASTER) require(selected.all {
            it.blendMode in oraModes && !it.clippedToBelow && (it.role != LayerRole.FOLDER || it.mask == null) && !it.alphaLock }) {
            "ORA supports standard blend modes and unmasked groups; use PSD/layered PNG for clipping or group masks" }
        val paperFile = if(options.includeBackground) File.createTempFile("stack-paper-", ".png", context.cacheDir) else null
        val paperLayer = paperFile?.let { file ->
            assets.exportPagePng(page.copy(layers=page.layers.filter { it.role == LayerRole.BACKGROUND },elements=emptyList()), Uri.fromFile(file), options.copy(format=RasterFileFormat.PNG))
            InkLayer(name="Paper")
        }
        if(paperLayer != null) selected = listOf(paperLayer) + selected
        val composite = File.createTempFile("stack-preview-", ".png", context.cacheDir)
        try {
            assets.exportPagePng(page, Uri.fromFile(composite), options.copy(format=RasterFileFormat.PNG))
            context.contentResolver.openOutputStream(uri)?.use { output ->
                ZipOutputStream(output.buffered()).use { zip ->
                    val type = "image/openraster".toByteArray(); val crc = CRC32().also { it.update(type) }
                    zip.putNextEntry(ZipEntry("mimetype").apply { method=ZipEntry.STORED; size=type.size.toLong(); compressedSize=size; this.crc=crc.value }); zip.write(type); zip.closeEntry()
                    val files = mutableMapOf<String,String>(); val maskFiles = mutableMapOf<String,String>()
                    selected.filter { it.role != LayerRole.FOLDER }.forEachIndexed { index,layer ->
                        val path = "data/layer-$index.png"; files[layer.id]=path
                        zip.putNextEntry(ZipEntry(path))
                        // The paper is already a PNG of the canvas size; it is copied, not decoded.
                        if(layer.id==paperLayer?.id) requireNotNull(paperFile).inputStream().use { it.copyTo(zip) } else {
                            val source = if(options.format == RasterFileFormat.OPEN_RASTER) assets.renderPageCompositeSurface(page.copy(layers=listOf(layer.copy(parentId=null,visible=true,opacity=1f,blendMode=LayerBlendMode.NORMAL))),width,height) else assets.renderIsolatedLayer(page,layer,width,height)
                            png(zip,source,page.dpi)
                        }
                        zip.closeEntry()
                    }
                    if(options.format == RasterFileFormat.LAYERED_PNG) selected.forEachIndexed { index,layer -> layer.mask?.surface?.let { ref ->
                        val mask = assets.loadMaskTileSurface(ref).snapshot(); val path="data/mask-$index.png"; maskFiles[layer.id]=path
                        zip.putNextEntry(ZipEntry(path)); StreamingPng.write(zip,mask.logicalWidth,mask.logicalHeight,page.dpi) { y,row -> row.indices.forEach { x -> row[x]=(mask.alphaAt(x,y) shl 24) or 0xffffff } }; zip.closeEntry()
                    } }
                    val writer=StringWriter(); val xml=Xml.newSerializer(); xml.setOutput(writer); xml.startDocument("UTF-8",true)
                    xml.startTag(null,"image"); xml.attribute(null,"version","0.0.6"); xml.attribute(null,"w","$width"); xml.attribute(null,"h","$height"); xml.attribute(null,"xres","${page.dpi.toInt()}"); xml.attribute(null,"yres","${page.dpi.toInt()}")
                    xml.startTag(null,"stack")
                    fun append(parent:String?) { selected.filter { it.parentId==parent }.asReversed().forEach { layer ->
                        val tag=if(layer.role==LayerRole.FOLDER) "stack" else "layer"; xml.startTag(null,tag); xml.attribute(null,"name",layer.name)
                        // Other ORA readers have no draft concept; the Inkloom metadata keeps the flag.
                        xml.attribute(null,"opacity","${layer.opacity}"); xml.attribute(null,"visibility",if(layer.visible && !layer.draft) "visible" else "hidden")
                        xml.attribute(null,"composite-op",oraModes[layer.blendMode] ?: "svg:src-over")
                        if(tag=="stack") { xml.attribute(null,"isolation",if(layer.passThrough) "auto" else "isolate"); append(layer.id) }
                        else xml.attribute(null,"src",files.getValue(layer.id))
                        xml.endTag(null,tag)
                    } }; append(null); xml.endTag(null,"stack"); xml.endTag(null,"image"); xml.endDocument()
                    zip.putNextEntry(ZipEntry("stack.xml")); zip.write(writer.toString().toByteArray()); zip.closeEntry()
                    if(options.format == RasterFileFormat.LAYERED_PNG) {
                        val metadata=Stack(width=width,height=height,dpi=page.dpi,layers=selected.map(::layeredPngLayer),files=files,masks=maskFiles)
                        zip.putNextEntry(ZipEntry("inkloom-stack.json")); zip.write(json.encodeToString(metadata).toByteArray()); zip.closeEntry()
                    }
                    zip.putNextEntry(ZipEntry("mergedimage.png")); composite.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
                }
            } ?: error("Could not open artwork destination")
        } finally { composite.delete(); paperFile?.delete() }
    }

    /** A .clip canvas; what could not be carried over is logged, not shown. */
    private fun importClip(file: File, save: (PixelTileSurface) -> RasterTileSurfaceRef, reservations: MutableList<String>): InkPage {
        val result = app.inkloom.document.clip.ClipImporter.import(file, context.cacheDir, save,
            { mask -> assets.saveMaskTileSurface(mask).also { reservations += it.assetPath } },
            app.inkloom.document.clip.AndroidClipTables::open)
        result.notes.forEach { android.util.Log.w("Inkloom", ".clip import: $it") }
        return result.page
    }

    /** A PSD's group tree, bottom to top, as page layers: each folder after its children, as Inkloom stores them. */
    /** An imported RGB file's profile, saved as an asset and assigned to the page. */
    private fun keptProfile(profile: ByteArray?): app.inkloom.color.PageColorManagement {
        profile ?: return app.inkloom.color.PageColorManagement()
        val kind = runCatching { app.inkloom.color.NativeColorManagement.profileKind(profile) }.getOrDefault(0)
        if (kind != 1) return app.inkloom.color.PageColorManagement()
        val file = File.createTempFile("imported-profile-", ".icc", context.cacheDir)
        return try {
            file.writeBytes(profile)
            app.inkloom.color.PageColorManagement(assignedProfile = assets.importColorProfile(Uri.fromFile(file), rgbOnly = true))
        } finally { file.delete() }
    }

    private fun importPsd(image: PsdRasterCodec.Image, save:(PixelTileSurface)->RasterTileSurfaceRef, reservations:MutableList<String>): InkPage {
        val layers=mutableListOf<InkLayer>()
        fun emit(nodes: List<PsdLayerOrder.Node>, parent: String?) { nodes.forEach { node ->
            val source=node.layer
            val folder=node is PsdLayerOrder.Node.Group
            val ref=if(PsdLayerImport.hasPixels(source,folder)) save(surface(image.width,image.height,source.pixels,source.width,source.height,source.left,source.top)) else null
            val layer=PsdLayerImport.layer(source,folder,parent,ref,importPsdMask(image,source,reservations))
            if(node is PsdLayerOrder.Node.Group) emit(node.children, layer.id)
            layers+=layer
        } }
        emit(PsdLayerOrder.tree(image.layers), null)
        return InkPage(width=image.width.toFloat(),height=image.height.toFloat(),dpi=image.dpi.coerceIn(1f,2400f),layers=layers)
    }

    private fun importPsdMask(image: PsdRasterCodec.Image, source: PsdRasterCodec.Layer, reservations: MutableList<String>): LayerMask? {
        val alpha=source.mask ?: return null
        val mask=MaskTileSurface(image.width,image.height,initialDefaultAlpha=source.maskDefault)
        mask.beginWrite("import PSD mask").use { write ->
            for(y in 0 until source.maskHeight) for(x in 0 until source.maskWidth) {
                val dx=x+source.maskLeft; val dy=y+source.maskTop
                if(dx in 0 until image.width && dy in 0 until image.height) write.setAlpha(dx,dy,alpha[y*source.maskWidth+x].toInt().and(255))
            }; write.commit().close()
        }
        return LayerMask(surface=assets.saveMaskTileSurface(mask.snapshot()).also { reservations+=it.assetPath },enabled=source.maskEnabled)
    }

    private fun importStack(file:File,save:(PixelTileSurface)->RasterTileSurfaceRef,reservations:MutableList<String>):InkPage = ZipFile(file).use { zip ->
        require(zip.size() <= 2048); val names=zip.entries().asSequence().map { it.name }.toList()
        require(names.size==names.distinct().size && names.all { !it.startsWith('/') && '\\' !in it && it.split('/').none { part -> part==".." } }) { "Unsafe archive paths" }
        fun text(path:String):String {
            val entry=requireNotNull(zip.getEntry(path)) { "Missing $path" }; require(entry.size in 0..2_097_152L)
            return zip.getInputStream(entry).use { input -> val bytes=input.readBoundedBytes(2_097_152, "Archive metadata exceeds 2 MB"); bytes.toString(Charsets.UTF_8) }
        }
        fun image(path:String):Bitmap {
            val entry=requireNotNull(zip.getEntry(path)); require(entry.size in 0..268_435_456L)
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            zip.getInputStream(entry).use { BitmapFactory.decodeStream(it,null,bounds) }
            require(bounds.outWidth in 1..8192 && bounds.outHeight in 1..8192 && bounds.outWidth.toLong()*bounds.outHeight <= 16_777_216L) { "Layered image import currently supports 16 megapixels per source layer" }
            return zip.getInputStream(entry).use { BitmapFactory.decodeStream(it) } ?: error("Invalid layer PNG")
        }
        if(zip.getEntry("inkloom-stack.json") != null) {
            val stack=json.decodeFromString<Stack>(text("inkloom-stack.json")); require(stack.version==1 && stack.width in 1..8192 && stack.height in 1..8192) { "This layered file is from a newer version or damaged" }
            require(stack.layers.size<=PsdStreamWriter.MAX_LAYERS) { "The layered file has more than ${PsdStreamWriter.MAX_LAYERS} layers" }
            require(stack.layers.all { it.rasterTileSurface==null && it.mask?.surface==null && it.role !in setOf(LayerRole.ADJUSTMENT,LayerRole.BACKGROUND) })
            val layers=stack.layers.map { layer ->
                val ref=stack.files[layer.id]?.let { path -> val bitmap=image(path); try { save(PixelTileBitmapAdapter.import(bitmap)) } finally { bitmap.recycle() } }
                val mask=stack.masks[layer.id]?.let { path -> val bitmap=image(path); try {
                    val surface=MaskTileSurface(bitmap.width,bitmap.height)
                    surface.beginWrite("import mask").use { write ->
                        val row=IntArray(bitmap.width); for(y in 0 until bitmap.height) { bitmap.getPixels(row,0,row.size,0,y,row.size,1); write.replaceAlpha(PixelRect(0,y,row.size,y+1),ByteArray(row.size) { (row[it] ushr 24).toByte() }) }; write.commit().close()
                    }
                    requireNotNull(layer.mask).copy(surface=assets.saveMaskTileSurface(surface.snapshot()).also { reservations+=it.assetPath })
                } finally { bitmap.recycle() } } ?: layer.mask
                layer.copy(rasterTileSurface=ref,mask=mask)
            }
            require(layers.map(InkLayer::id).distinct().size==layers.size && layers.all { it.parentId==null || layers.any { parent -> parent.id==it.parentId && parent.role==LayerRole.FOLDER } })
            layers.forEach { layer -> val seen=hashSetOf(layer.id); var parent=layer.parentId
                while(parent!=null) { require(seen.add(parent)) { "Cyclic layer hierarchy" }; parent=layers.first { it.id==parent }.parentId }
            }
            return InkPage(width=stack.width.toFloat(),height=stack.height.toFloat(),dpi=stack.dpi,layers=layers)
        }
        val xml=text("stack.xml"); require(!xml.contains("<!DOCTYPE",true) && !xml.contains("<!ENTITY",true)) { "XML entities are not permitted" }
        val parser=Xml.newPullParser(); parser.setInput(StringReader(xml)); val layers=mutableListOf<InkLayer>(); val groups=mutableListOf<String?>()
        var width=0; var height=0; var dpi=72f
        while(parser.eventType!=XmlPullParser.END_DOCUMENT) {
            if(parser.eventType==XmlPullParser.START_TAG) {
                fun attr(name:String)=parser.getAttributeValue(null,name)
                when(parser.name) {
                    "image" -> { width=attr("w")!!.toInt(); height=attr("h")!!.toInt(); require(width in 1..8192 && height in 1..8192); dpi=attr("xres")?.toFloat() ?: 72f }
                    "stack" -> if(groups.isEmpty()) groups+=null else {
                        val mode=attr("composite-op") ?: "svg:src-over"
                        val blend=oraModes.entries.firstOrNull { it.value==mode }?.key ?: error("Unsupported ORA blend $mode")
                        val group=InkLayer(name=attr("name") ?: "Group",role=LayerRole.FOLDER,parentId=groups.last(),
                            visible=attr("visibility")!="hidden",opacity=(attr("opacity") ?: "1").toFloat().also { require(it in 0f..1f) },
                            blendMode=blend,passThrough=attr("isolation")=="auto")
                        require(layers.size<512); layers+=group; groups+=group.id
                    }
                    "layer" -> {
                        require(width>0 && groups.isNotEmpty() && layers.size<512)
                        val blend=oraModes.entries.firstOrNull { it.value==(attr("composite-op") ?: "svg:src-over") }?.key ?: error("Unsupported ORA blend")
                        val bitmap=image(requireNotNull(attr("src"))); val ref=try {
                            val pixels=IntArray(bitmap.width*bitmap.height); bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
                            save(surface(width,height,pixels,bitmap.width,bitmap.height,attr("x")?.toInt() ?: 0,attr("y")?.toInt() ?: 0))
                        } finally { bitmap.recycle() }
                        layers+=InkLayer(name=attr("name") ?: "Layer",parentId=groups.last(),rasterTileSurface=ref,blendMode=blend,
                            visible=attr("visibility")!="hidden",opacity=(attr("opacity") ?: "1").toFloat().also { require(it in 0f..1f) })
                    }
                    else -> error("Unsupported ORA structure ${parser.name}")
                }
            } else if(parser.eventType==XmlPullParser.END_TAG && parser.name=="stack") { require(groups.isNotEmpty()); groups.removeAt(groups.lastIndex) }
            parser.next()
        }
        require(width>0 && layers.isNotEmpty() && groups.isEmpty())
        InkPage(width=width.toFloat(),height=height.toFloat(),dpi=dpi,layers=layers.asReversed())
    }

    private fun surface(width:Int,height:Int,pixels:IntArray,sourceWidth:Int=width,sourceHeight:Int=height,left:Int=0,top:Int=0):PixelTileSurface {
        val surface=PixelTileSurface(width,height)
        surface.beginWrite("import artwork").use { write ->
            for(y in 0 until sourceHeight) for(x in 0 until sourceWidth) {
                val dx=x+left; val dy=y+top; val p=pixels[y*sourceWidth+x]
                if(dx in 0 until width && dy in 0 until height && p ushr 24 != 0) {
                    val a=p ushr 24; val premult=(a shl 24) or ((p ushr 16 and 255)*a/255 shl 16) or ((p ushr 8 and 255)*a/255 shl 8) or ((p and 255)*a/255)
                    write.setPixel(dx,dy,premult)
                }
            }; write.commit().close()
        }; return surface
    }
    private fun straight(p:Int):Int {
        val a=p ushr 24; if(a==0) return 0
        return (a shl 24) or ((p ushr 16 and 255)*255/a).coerceAtMost(255).shl(16) or ((p ushr 8 and 255)*255/a).coerceAtMost(255).shl(8) or ((p and 255)*255/a).coerceAtMost(255)
    }
    private fun png(output:OutputStream,source:PixelTileSurfaceSnapshot,dpi:Float) = StreamingPng.write(output,source.logicalWidth,source.logicalHeight,dpi) { y,row ->
        row.indices.forEach { x -> row[x]=straight(source.pixelAt(x,y)) }
    }
    private fun withPngRows(file:File,block:((Int,IntArray)->Unit)->Unit) {
        val decoder=BitmapRegionDecoder.newInstance(file.path,false); var strip:Bitmap?=null; var start=-1
        try { block { y,row ->
            if(strip==null || y<start || y>=start+requireNotNull(strip).height) {
                strip?.recycle(); start=y; strip=decoder.decodeRegion(Rect(0,y,decoder.width,minOf(y+128,decoder.height)),null)
            }
            requireNotNull(strip).getPixels(row,0,row.size,0,y-start,row.size,1)
        } } finally { strip?.recycle(); decoder.recycle() }
    }
}
