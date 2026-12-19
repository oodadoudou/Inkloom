package app.inkloom.ui

import app.inkloom.settings.UiLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

/** A failure with no message still shows a dialog that says what went wrong. */
class ImportFailureTest {
    @Test fun aFailureWithoutAMessageStillSaysTheFileCouldNotBeOpened() {
        assertEquals("This file could not be opened.", ImportFailure.opening(OutOfMemoryError(), UiLanguage.ENGLISH))
        assertEquals("This file could not be opened.", ImportFailure.opening(IllegalStateException(" "), UiLanguage.ENGLISH))
        assertEquals("The file could not be saved.", ImportFailure.saving(java.io.IOException(), UiLanguage.ENGLISH))
        assertEquals("Bad layer", ImportFailure.opening(IllegalStateException("Bad layer"), UiLanguage.ENGLISH))
    }

    @Test fun aBrushThatPaintsNothingIsExplainedInWords() {
        assertEquals("按它的设置画不出颜色", ImportFailure.brush(setOf("UNSUPPORTED_WITH_EXPLICIT_REASON: EMPTY_RENDER_RESULT"), UiLanguage.SIMPLIFIED_CHINESE))
        assertEquals("MISSING_TIP", ImportFailure.brush(setOf("MISSING_TIP"), UiLanguage.ENGLISH))
    }
}
