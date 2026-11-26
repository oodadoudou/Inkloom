package app.inkloom.pixel

import app.inkloom.settings.ColorSetImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelPalettesTest {
    @Test fun gimpJascPaintNetAndHexPalettesAreRead() {
        val gpl = "GIMP Palette\nName: Two\n#\n255 0 0 Red\n  0 0 255 Blue\n"
        assertEquals(listOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt()), PixelPalettes.parse(gpl))
        val jasc = "JASC-PAL\n0100\n2\n0 255 0\n255 255 255\n"
        assertEquals(listOf(0xFF00FF00.toInt(), 0xFFFFFFFF.toInt()), PixelPalettes.parse(jasc))
        assertEquals(listOf(0xFF112233.toInt()), PixelPalettes.parse("; Paint.NET\nFF112233\n"))
        assertEquals(listOf(0xFFABCDEF.toInt(), 0xFF000000.toInt()), PixelPalettes.parse("abcdef\n#000000\nabcdef\n"))
    }

    @Test fun colourSetImportTakesTheTextFormats() {
        val imported = ColorSetImport.decode("pico.hex", "000000\n1d2b53\n".toByteArray())
        assertEquals(2, imported.swatches.size)
        assertEquals(0xFF1D2B53.toInt(), imported.swatches[1].color)
    }

    @Test fun builtInPalettesAreOpaqueAndNamed() {
        assertTrue(PixelPalettes.BUILT_IN.any { it.name == "PICO-8" && it.colors.size == 16 })
        assertTrue(PixelPalettes.BUILT_IN.all { palette -> palette.author.isNotBlank() && palette.colors.all { it ushr 24 == 255 } })
    }

    @Test fun aRampDarkensTowardsCoolAndLightensTowardsWarm() {
        val base = 0xFF40A040.toInt()
        val ramp = PixelShading.ramp(base)
        assertEquals(5, ramp.size); assertEquals(base, ramp[2])
        fun value(c: Int) = PixelShading.toHsv(c)[2]
        assertTrue("dark to light", ramp.zipWithNext().all { (a, b) -> value(a) < value(b) })
        val hue = PixelShading.toHsv(base)[0]
        assertTrue("darker shades shift towards blue", PixelShading.toHsv(ramp[0])[0] > hue)
        assertTrue("lighter shades shift towards yellow", PixelShading.toHsv(ramp[4])[0] < hue)
    }
}
