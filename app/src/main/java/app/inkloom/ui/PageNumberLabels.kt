package app.inkloom.ui

import app.inkloom.document.CoverPage
import app.inkloom.document.InkDocument
import app.inkloom.document.PageNumberLookup

/** A cover page's name, as the Page manager shows it. */
internal fun coverName(cover: CoverPage, tr: (String, String) -> String): String = when (cover) {
    CoverPage.FRONT, CoverPage.SPREAD -> tr("Cover", "封面")
    CoverPage.INSIDE_FRONT -> tr("Inside cover", "封面内页")
    CoverPage.INSIDE_BACK -> tr("Inside back cover", "封底内页")
    CoverPage.BACK -> tr("Back cover", "封底")
}

/** The page lists' label for page [index]: a cover's name, a comic's page number, else the page's own number or place. */
internal fun pageNumberLabel(document: InkDocument, index: Int, tr: (String, String) -> String): String =
    PageNumberLookup.label(document, index) { coverName(it, tr) }
