package app.inkloom.settings

import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientColors
import app.inkloom.document.GradientEdgeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GradientAndEyedropperExtrasTest {
    @Test
    fun theGradientToolsOpacityThinsEveryStop() {
        val half = GradientColors.withOpacity(GradientColorStop(0f, 0xFFFF0000), .5f)
        assertEquals(0x80, (half.colorArgb ushr 24).toInt())
        assertEquals(0xFF0000L, half.colorArgb and 0xFFFFFFL)
    }

    @Test
    fun stripeRepeatsTheDrawingColourInHardBands() {
        val stripe = BuiltInGradients.all(0xFF0000FF.toInt(), 0xFFFFFFFF.toInt()).first { it.id.endsWith(":stripe") }.definition
        assertEquals(GradientEdgeMode.REPEAT, stripe.edgeMode)
        assertEquals(0xFF0000FF.toInt(), GradientColors.sample(stripe.stops, 1.2f, stripe.edgeMode))
        assertEquals(0, GradientColors.sample(stripe.stops, 1.8f, stripe.edgeMode) ushr 24)
    }

    @Test
    fun theEyedropperLeavesOutDraftAndLockedLayersWhenAsked() {
        val all = setOf("ink", "draft", "locked")
        assertNull(EyedropperExtras().referenced(null, all, setOf("draft"), setOf("locked")))
        assertEquals(setOf("ink"), EyedropperExtras(excludeDraft = true, excludeLocked = true).referenced(null, all, setOf("draft"), setOf("locked")))
    }
}
