package app.inkloom.document

import kotlinx.serialization.Serializable

/** The edge a comic is bound on: LEFT for left-to-right books, RIGHT for right-to-left (manga). */
@Serializable
enum class ComicBinding { LEFT, RIGHT }

/** Page number (nombre) at the top or the bottom of the page. */
@Serializable
enum class PageNumberEdge { TOP, BOTTOM }

/** Page number on the outer (fore-edge) side, centred, or on the inner (spine) side. */
@Serializable
enum class PageNumberSide { OUTER, CENTER, INNER }

/** Page number printed inside the trim (in the margin) or outside it (in the bleed). */
@Serializable
enum class PageNumberPlace { INSIDE, OUTSIDE }

/** Safe-area margins from the trim line, in millimetres; inner is the spine side. */
@Serializable
data class ComicMargins(val top: Float, val bottom: Float, val inner: Float, val outer: Float)

/**
 * CSP's inner border: a [width] × [height] mm box centred on the page, moved right by [offsetX] and
 * down by [offsetY] mm.
 */
@Serializable
data class ComicInnerBorder(val width: Float, val height: Float, val offsetX: Float = 0f, val offsetY: Float = 0f)

/** Which comic page marks show (each a View switch) or go into an export. */
data class ComicMarks(
    val cropMarks: Boolean = true,
    val bleed: Boolean = true,
    val innerBorder: Boolean = true,
    val safetyMargin: Boolean = true,
) {
    val any: Boolean get() = cropMarks || bleed || innerBorder || safetyMargin

    companion object {
        val NONE = ComicMarks(false, false, false, false)
    }
}

/** Page number (nombre) settings; [fontSize] is in points. */
@Serializable
data class PageNumbering(
    val show: Boolean = true,
    val edge: PageNumberEdge = PageNumberEdge.BOTTOM,
    val side: PageNumberSide = PageNumberSide.OUTER,
    val place: PageNumberPlace = PageNumberPlace.INSIDE,
    val startAt: Int = 1,
    val fontSize: Float = 9f,
    /** CSP's folio Format: text before and after the number. */
    val prefix: String = "",
    val suffix: String = "",
    /** The folio's font (`system:` or `font:` as text objects take it); null is the default font. */
    val fontFamily: String? = null,
    /** CSP's Blind folio: small hidden numbers low in the gutter instead; font and size do not apply. */
    val blind: Boolean = false,
)

/** CSP's Story information, printed outside the bleed's print area at the top of each page. */
@Serializable
data class StoryInformation(
    val show: Boolean = false,
    val storyName: String = "",
    /** Number of stories: the episode. */
    val episode: String = "",
    val subtitle: String = "",
    val author: String = "",
    /** The page number with the story information. */
    val pageNumber: Boolean = true,
) {
    /** The line as it prints: the filled fields in order, then the page number. */
    fun text(page: String): String = (listOf(storyName, episode, subtitle, author).map(String::trim).filter(String::isNotEmpty) +
        listOfNotNull(page.takeIf { pageNumber })).joinToString("  ")
}

/** CSP's cover page layout: front and back as one spread with the spine, or as separate pages. */
@Serializable
enum class CoverLayout { SPREAD, SEPARATE }

/**
 * CSP's Cover page: the layout, and the spine width in millimetres when [specifySpine]; otherwise it is
 * estimated from the number of body pages.
 */
@Serializable
data class ComicCover(val layout: CoverLayout = CoverLayout.SPREAD, val specifySpine: Boolean = false, val spineWidth: Float = 5f) {
    /** The spine width for [bodyPages] pages: as set, or a leaf of book paper (0.1 mm) per two pages. */
    fun spine(bodyPages: Int): Float = if (specifySpine) spineWidth.coerceIn(0f, MAX_SPINE) else (bodyPages / 2f * LEAF_MM).coerceIn(0f, MAX_SPINE)

    companion object {
        const val LEAF_MM = .1f
        const val MAX_SPINE = 200f
    }
}

/**
 * A comic or book page setup (CSP's New > Comic): finish (trim) size, bleed and safe area in
 * millimetres, binding, and page numbers. Page pixels follow from each page's dpi.
 */
@Serializable
data class ComicSetup(
    val trimWidth: Float,
    val trimHeight: Float,
    val bleed: Float = 3f,
    val safe: ComicMargins,
    val binding: ComicBinding = ComicBinding.LEFT,
    /** The first page is a left-hand page; by default true for right binding. */
    val firstPageLeft: Boolean = binding == ComicBinding.RIGHT,
    val numbers: PageNumbering = PageNumbering(),
    /** Trim, bleed and safe-area guides show on the canvas. */
    val showGuides: Boolean = true,
    /** The inner border; null is one the size of the safe area, centred. */
    val innerBorder: ComicInnerBorder? = null,
    val story: StoryInformation = StoryInformation(),
    /** Cover pages; null is none. */
    val cover: ComicCover? = null,
) {
    /** The inner border as set, or the safe area's size centred on the page. */
    val innerBorderOrDefault: ComicInnerBorder
        get() = innerBorder ?: ComicInnerBorder(trimWidth - safe.inner - safe.outer, trimHeight - safe.top - safe.bottom)

    /** Why this setup cannot be used, or null when it is valid. */
    fun problem(): ComicSetupProblem? = when {
        trimWidth !in TRIM_RANGE || trimHeight !in TRIM_RANGE -> ComicSetupProblem.TRIM
        bleed !in BLEED_RANGE -> ComicSetupProblem.BLEED
        listOf(safe.top, safe.bottom, safe.inner, safe.outer).any { it < 0f || !it.isFinite() } ||
            safe.inner + safe.outer >= trimWidth || safe.top + safe.bottom >= trimHeight -> ComicSetupProblem.MARGINS
        innerBorder != null && (innerBorder.width !in 1f..trimWidth + 2 * bleed || innerBorder.height !in 1f..trimHeight + 2 * bleed ||
            !innerBorder.offsetX.isFinite() || !innerBorder.offsetY.isFinite()) -> ComicSetupProblem.INNER_BORDER
        numbers.startAt !in START_RANGE -> ComicSetupProblem.START
        numbers.fontSize !in FONT_RANGE -> ComicSetupProblem.FONT
        else -> null
    }

    companion object {
        val TRIM_RANGE = 20f..1000f
        val BLEED_RANGE = 0f..20f
        val START_RANGE = 0..9999
        val FONT_RANGE = 4f..72f
    }
}

/** A new file started as a comic: its setup and the resolution its pages are made at. */
data class ComicStart(val setup: ComicSetup, val dpi: Float)

/** What is wrong with a [ComicSetup]; the dialog names the field. */
enum class ComicSetupProblem { TRIM, BLEED, MARGINS, INNER_BORDER, START, FONT }

/** Common finish sizes with print-shop bleed and margins. */
object ComicPresets {
    data class Preset(val key: String, val label: String, val setup: ComicSetup)

    val all = listOf(
        Preset("b5", "B5", ComicSetup(182f, 257f, 3f, ComicMargins(top = 18f, bottom = 18f, inner = 18f, outer = 14f))),
        Preset("a4", "A4", ComicSetup(210f, 297f, 3f, ComicMargins(top = 20f, bottom = 20f, inner = 20f, outer = 15f))),
        Preset("a5", "A5", ComicSetup(148f, 210f, 3f, ComicMargins(top = 15f, bottom = 15f, inner = 15f, outer = 12f))),
    )

    /** Resolutions offered for new comic files: colour print and monochrome print. */
    val dpis = listOf(350, 600)

    fun byKey(key: String): Preset? = all.firstOrNull { it.key == key }

    /** The preset with the same finish size and bleed as [setup], if any. */
    fun matching(setup: ComicSetup): Preset? = all.firstOrNull {
        it.setup.trimWidth == setup.trimWidth && it.setup.trimHeight == setup.trimHeight && it.setup.bleed == setup.bleed
    }
}
