package app.inkloom.ui

import app.inkloom.document.ComicBinding
import app.inkloom.document.ComicInnerBorder
import app.inkloom.document.ComicMargins
import app.inkloom.document.ComicPageLayout
import app.inkloom.document.ComicPresets
import app.inkloom.document.ComicSetup
import app.inkloom.document.InkPage
import app.inkloom.document.PageCropTransform
import app.inkloom.document.PageNumbering
import java.util.Locale

/** The page setup dialog's fields as typed: numbers stay text until applied. */
internal data class ComicSetupDraft(
    val trimWidth: String, val trimHeight: String, val bleed: String,
    val top: String, val bottom: String, val inner: String, val outer: String,
    val binding: ComicBinding, val firstPageLeft: Boolean,
    val numbers: PageNumbering, val startAt: String, val fontSize: String,
    val showGuides: Boolean,
    /** The inner border: width, height and its offset from the page centre. */
    val innerWidth: String = "", val innerHeight: String = "", val innerX: String = "0", val innerY: String = "0",
    val story: app.inkloom.document.StoryInformation = app.inkloom.document.StoryInformation(),
    val cover: app.inkloom.document.ComicCover? = null,
) {
    /** The setup these fields describe, or null while a number is missing or unreadable. */
    fun toSetup(base: ComicSetup): ComicSetup? {
        fun mm(text: String) = text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }
        val typed = ComicInnerBorder(mm(innerWidth) ?: return null, mm(innerHeight) ?: return null, mm(innerX) ?: return null, mm(innerY) ?: return null)
        val setup = base.copy(
            trimWidth = mm(trimWidth) ?: return null,
            trimHeight = mm(trimHeight) ?: return null,
            bleed = mm(bleed) ?: return null,
            safe = ComicMargins(mm(top) ?: return null, mm(bottom) ?: return null, mm(inner) ?: return null, mm(outer) ?: return null),
            binding = binding,
            firstPageLeft = firstPageLeft,
            numbers = numbers.copy(startAt = startAt.trim().toIntOrNull() ?: return null, fontSize = mm(fontSize) ?: return null),
            showGuides = showGuides,
            innerBorder = null,
            story = story,
            cover = cover,
        )
        // Left as the default, the inner border keeps following the margins.
        return setup.copy(innerBorder = typed.takeUnless { it == setup.innerBorderOrDefault })
    }

    /** These fields with a preset's size, bleed and margins; binding and page numbers stay. */
    fun withPreset(preset: ComicSetup): ComicSetupDraft = copy(
        trimWidth = format(preset.trimWidth), trimHeight = format(preset.trimHeight), bleed = format(preset.bleed),
        top = format(preset.safe.top), bottom = format(preset.safe.bottom), inner = format(preset.safe.inner), outer = format(preset.safe.outer),
        innerWidth = format(preset.innerBorderOrDefault.width), innerHeight = format(preset.innerBorderOrDefault.height),
        innerX = format(preset.innerBorderOrDefault.offsetX), innerY = format(preset.innerBorderOrDefault.offsetY),
    )

    companion object {
        private const val DEFAULT_BLEED = 3f
        /** Margins of a page with no setup yet, as a share of its finish width. */
        private const val DEFAULT_MARGIN_SHARE = .08f

        fun of(setup: ComicSetup) = ComicSetupDraft(
            format(setup.trimWidth), format(setup.trimHeight), format(setup.bleed),
            format(setup.safe.top), format(setup.safe.bottom), format(setup.safe.inner), format(setup.safe.outer),
            setup.binding, setup.firstPageLeft, setup.numbers, setup.numbers.startAt.toString(), format(setup.numbers.fontSize),
            setup.showGuides,
            format(setup.innerBorderOrDefault.width), format(setup.innerBorderOrDefault.height),
            format(setup.innerBorderOrDefault.offsetX), format(setup.innerBorderOrDefault.offsetY),
            setup.story, setup.cover,
        )

        /**
         * A starting setup for a page without one: the preset whose page (with bleed) is this page's
         * size, else this page's own size less a 3 mm bleed, so the guides fit the page.
         */
        fun forPage(page: InkPage): ComicSetup {
            val width = PageCropTransform.visibleWidth(page)
            val height = PageCropTransform.visibleHeight(page)
            ComicPresets.all.firstOrNull { preset ->
                val (w, h) = ComicPageLayout.pageSize(preset.setup, page.dpi)
                kotlin.math.abs(w - width) <= 2f && kotlin.math.abs(h - height) <= 2f
            }?.let { return it.setup }
            val mmPerPixel = 1f / ComicPageLayout.mmToPx(1f, page.dpi.coerceAtLeast(1f))
            val trimWidth = round(width * mmPerPixel - 2 * DEFAULT_BLEED)
            val trimHeight = round(height * mmPerPixel - 2 * DEFAULT_BLEED)
            if (trimWidth !in ComicSetup.TRIM_RANGE || trimHeight !in ComicSetup.TRIM_RANGE) return ComicPresets.all.first().setup
            val margin = round(trimWidth * DEFAULT_MARGIN_SHARE)
            return ComicSetup(trimWidth, trimHeight, DEFAULT_BLEED, ComicMargins(margin, margin, margin, margin))
        }

        private fun round(value: Float): Float = kotlin.math.round(value * 10f) / 10f

        /** Whole numbers without a decimal point; otherwise one decimal. */
        fun format(value: Float): String =
            if (value == kotlin.math.round(value)) value.toInt().toString() else String.format(Locale.ROOT, "%.1f", value)
    }
}
