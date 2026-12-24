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
    fun theGradientsOfTheDrawingColoursFollowThem() {
        val red = 0xFFFF0000.toInt(); val blue = 0xFF0000FF.toInt(); val green = 0xFF00FF00.toInt()
        fun chosen(key: String) = GradientExtras.withPreset(AppSettings(), BuiltInGradients.all(red, blue).first { it.id.endsWith(":$key") })
        assertEquals(listOf(0xFF00FF00L, 0xFF0000FFL), GradientExtras.stops(chosen("main-to-secondary"), green, blue).map { it.colorArgb })
        assertEquals(listOf(0xFF00FF00L, 0x0000FF00L), GradientExtras.stops(chosen("main-to-transparent"), green, blue).map { it.colorArgb })
        val own = GradientExtras.withStops(chosen("main-to-secondary"), listOf(GradientColorStop(0f, 0xFF000000), GradientColorStop(1f, 0xFFFFFFFF)))
        assertEquals(0xFFFFFFFFL, GradientExtras.stops(own, green, blue).last().colorArgb)
    }

    @Test
    fun theSCurveEasesInAndOutBetweenTheSameEnds() {
        val eased = GradientColors.eased(listOf(GradientColorStop(0f, 0xFF000000), GradientColorStop(1f, 0xFFFFFFFF)))
        fun at(position: Float) = GradientColors.sample(eased, position, GradientEdgeMode.CLAMP) and 0xFF
        assertEquals(listOf(0, 39, 127, 215, 255), listOf(0f, .25f, .5f, .75f, 1f).map(::at))
    }

    @Test
    fun theEyedropperLeavesOutDraftAndLockedLayersWhenAsked() {
        val all = setOf("ink", "draft", "locked")
        assertNull(EyedropperExtras().referenced(null, all, setOf("draft"), setOf("locked")))
        assertEquals(setOf("ink"), EyedropperExtras(excludeDraft = true, excludeLocked = true).referenced(null, all, setOf("draft"), setOf("locked")))
    }
}
