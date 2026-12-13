package app.inkloom.document

import app.inkloom.color.RgbOutputSpace

/** Use of work in the New dialog. */
enum class WorkUse { ILLUSTRATION, WEBTOON, COMIC, ANIMATION }

/**
 * Create animated illustration: [cels] cels, one frame each, played at [frameRate] over
 * [frames] frames. An animation work starts with one cel and its playback time.
 */
data class AnimatedIllustration(val cels: Int = 8, val frameRate: Int = 8, val frames: Int = cels) {
    init {
        require(cels in WorkSettings.CEL_RANGE) { "1 to 24 cels" }
        require(frameRate in WorkSettings.FRAME_RATE_RANGE) { "1 to 60 frames per second" }
        require(frames in 1..AnimationClock.MAX_FRAMES) { "Playback time out of range" }
    }
}

/** The New dialog's settings applied once the file exists. */
data class NewWorkOptions(
    val expression: LayerExpressionMode? = null,
    val frequency: Float = WorkSettings.DEFAULT_FREQUENCY,
    /** A template material's page: its layers are added to the work at the chosen size. */
    val template: InkPage? = null,
    /** Color profile: the working RGB profile; null leaves the default. */
    val colorProfile: RgbOutputSpace? = null,
    /** A working profile from Preferences: an RGB ICC asset (the output profile), or a CMYK one, which the canvas previews. */
    val rgbProfilePath: String? = null,
    val cmykProfilePath: String? = null,
    val timelapse: Boolean = false,
    val animation: AnimatedIllustration? = null,
    /** An infinite painting canvas; see [InfiniteCanvas]. */
    val infinite: Boolean = false,
)

object WorkSettings {
    const val DEFAULT_FREQUENCY = 60f
    val FREQUENCY_RANGE = 5f..85f
    val CEL_RANGE = 1..24
    val FRAME_RATE_RANGE = 1..60

    /** Comic resolutions: 600 or 1200 dpi for a monochrome work, 350 or 600 for colour or gray. */
    fun comicDpis(expression: LayerExpressionMode?): List<Int> = if (expression == LayerExpressionMode.MONOCHROME) listOf(600, 1200) else listOf(350, 600)

    /** [layer] in [expression]: drawing layers take it, folders and the paper keep their own. */
    fun expressed(layer: InkLayer, expression: LayerExpressionMode?): InkLayer =
        if (layer.role == LayerRole.FOLDER || layer.role == LayerRole.BACKGROUND || layer.role == LayerRole.ADJUSTMENT) layer
        else layer.copy(expressionColor = expression?.let { mode -> layer.expressionColor?.takeIf { it.mode == mode } ?: LayerExpressionColor(mode) })

    /** A just-made [document] with the New dialog's [options]. */
    fun applied(document: InkDocument, options: NewWorkOptions, names: AnimationNames = AnimationNames()): InkDocument {
        val first = document.pages.first()
        // Puts the template's layers into the size chosen in the dialog.
        val started = options.template?.let { withTemplate(first, it) } ?: first
        val colors = started.colorManagement.let { c ->
            var next = options.colorProfile?.let { c.copy(outputSpace = it) } ?: c
            options.rgbProfilePath?.let { next = next.copy(outputProfile = it) }
            // A CMYK working profile is previewed on the canvas and used for CMYK export.
            options.cmykProfilePath?.let { next = next.copy(cmykProfile = it, proofProfile = it, softProof = true) }
            next
        }
        val profiled = started.copy(colorManagement = colors)
        val expressed = if (options.expression == null) profiled else profiled.copy(layers = profiled.layers.map { expressed(it, options.expression) })
        val animated = options.animation?.let { animatedIllustration(expressed, it, names) } ?: expressed
        val shaped = if (options.infinite && options.animation == null && document.kind == DocumentKind.CANVAS && document.pages.size == 1 &&
            InfiniteCanvas.canBecomeInfinite(animated)) animated.copy(infinite = true) else animated
        return document.copy(pages = listOf(shaped) + document.pages.drop(1), expression = options.expression,
            toneFrequency = options.frequency.coerceIn(FREQUENCY_RANGE), timelapse = options.timelapse || document.timelapse)
    }

    /**
     * Canvas properties' Template: [template]'s layers and objects added on top of [page] under new
     * IDs. Pixel layers come only from a template of the same size, so they line up.
     */
    fun withTemplate(page: InkPage, template: InkPage, nextId: () -> String = { java.util.UUID.randomUUID().toString() }): InkPage {
        val sameSize = template.width == page.width && template.height == page.height
        val kept = template.layers.filter { it.role != LayerRole.BACKGROUND && (sameSize || it.rasterTileSurface == null && it.mask == null) }
        if (kept.isEmpty()) return page
        val ids = kept.associate { it.id to nextId() }
        val layers = kept.map { layer ->
            layer.copy(id = ids.getValue(layer.id), parentId = layer.parentId?.let(ids::get), frameBorderOf = layer.frameBorderOf?.let(ids::get),
                alphaLockBaseContentIds = emptyList(), animation = null)
        }
        val elements = template.elements.filter { it.layerId in ids }.map { MaterialStore.withLayer(it, ids.getValue(it.layerId)) }
        return page.copy(layers = page.layers + layers, elements = page.elements + elements)
    }

    /** An animation folder over the top layer with [animation]'s cels on frames 1, 2, …, its frame rate and length the page's. */
    fun animatedIllustration(page: InkPage, animation: AnimatedIllustration, names: AnimationNames): InkPage {
        val target = page.layers.lastOrNull { it.role != LayerRole.BACKGROUND }?.id ?: page.layers.lastOrNull()?.id.orEmpty()
        val (made, firstCel) = AnimationEdits.createFolder(page, target, names)
        val folderId = made.layers.first { it.id == firstCel }.parentId ?: return page
        val withCels = (2..animation.cels).fold(AnimationFrames.goTo(made, 0)) { current, _ ->
            AnimationEdits.addCel(current, folderId, names)?.first ?: current
        }
        val timed = withCels.copy(layers = withCels.layers.map { layer ->
            if (layer.id == folderId) layer.copy(animation = layer.animation?.copy(frameRate = animation.frameRate)) else layer
        }, timeline = PageTimeline(animation.frameRate, animation.frames))
        return AnimationFrames.goTo(timed, 0)
    }
}
