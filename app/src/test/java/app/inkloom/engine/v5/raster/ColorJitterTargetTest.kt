package app.inkloom.engine.v5.raster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's Color jitter > Change target: which colour the hue, saturation and value jitter moves. */
class ColorJitterTargetTest {
    private val red = 0xffff0000.toInt()
    private val blue = 0xff0000ff.toInt()

    private fun colours(target: Int, subColor: Float) = (0L until 40L).map { key ->
        DabColorJitter.shift(red, blue, ColorJitterAmounts(hueDegrees = 90f, subColor = subColor), key, 7, target = target)
    }.toSet()

    @Test fun `the main colour target jitters the main colour, the sub colour target only the sub colour it is mixed with`() {
        assertTrue(colours(DabColorJitter.TARGET_MAIN, 0f).size > 10)
        assertEquals("with no sub colour blend there is nothing for the sub target to change", setOf(red), colours(DabColorJitter.TARGET_SUB, 0f))
        val sub = colours(DabColorJitter.TARGET_SUB, .5f)
        assertTrue("blended toward a jittered sub colour", sub.size > 10 && sub.all { (it ushr 16 and 255) >= 120 })
    }
}
