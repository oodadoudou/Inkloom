package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.WetMixSettings
import app.inkloom.document.ColorMixMode
import app.inkloom.document.PaintMixMode
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Paint blend strokes against strokes of the reference app, sample by sample. Each reference stroke
 * is a 50 px watercolour stroke (Persistence 50%) drawn down from y 50 to 550 over a white layer
 * with a colour band on y 120..480; the colour on the stroke's centre line is read on white at
 * y 55 (the start, on white), 150 and 200 (entering the band), 300 and 400 (the band's middle),
 * 470 and 500 (leaving it). Pairs: amber over violet, red over blue, yellow over blue, white over
 * green, black over magenta and light over dark grey; Blending / Water 10/30, 30/30, 60/30, 90/30,
 * 30/0 and 30/70. The water strokes are drawn at Blending 30% over an empty layer with a
 * half-opaque band on y 220..400, and read on white and on black at y 100 and 150 (over nothing)
 * and 310 (over the band).
 *
 * Where the model does not reach the reference the tolerance says how far off it is. Over the
 * band's middle Normal is within 7.5/255. The band's edges differ more (up to 15): the reference
 * strokes were drawn with a mouse in 20 px steps. Over half-opaque paint with much water the colour
 * is off by up to 48, because the reference replaces the layer's paint there while here a stroke
 * is laid over the layer.
 */
class PaintBlendReferenceTableTest {
    private val pairs = listOf(
        intArrayOf(224, 163, 20) to intArrayOf(130, 75, 241), intArrayOf(230, 30, 30) to intArrayOf(30, 60, 220),
        intArrayOf(250, 220, 30) to intArrayOf(30, 60, 220), intArrayOf(255, 255, 255) to intArrayOf(30, 170, 70),
        intArrayOf(0, 0, 0) to intArrayOf(220, 30, 140), intArrayOf(200, 200, 200) to intArrayOf(70, 70, 70))
    private val settings = listOf(.1f to .3f, .3f to .3f, .6f to .3f, .9f to .3f, .3f to 0f, .3f to .7f)
    private val reads = listOf(55, 150, 200, 300, 400, 470, 500)
    private val waterReads = listOf(100, 150, 310)

    /** Normal: per pair, the six settings; per setting, r,g,b on white at each read. */
    private val normal = listOf(
            "228,174,49 215,155,43 214,154,43 214,154,43 214,153,44 223,167,46 225,170,46",
            "237,203,123 198,143,103 193,136,103 190,131,102 189,131,103 215,167,104 224,180,105",
            "249,237,209 184,141,190 170,121,188 158,104,186 155,100,185 195,157,189 211,180,191",
            "254,253,250 179,145,239 160,117,237 143,92,235 137,83,234 181,147,239 199,173,241",
            "238,203,123 199,144,102 193,136,101 190,132,101 190,131,102 215,167,105 223,179,105",
            "238,203,123 199,144,102 193,136,101 190,131,102 189,130,102 215,167,105 223,179,105",
            "233,58,58 211,35,50 209,34,50 209,33,50 208,33,51 225,48,53 229,51,54",
            "241,128,128 172,55,103 162,47,102 157,42,101 156,42,101 202,81,108 216,93,109",
            "250,211,211 135,101,182 109,78,177 89,60,174 83,55,173 154,116,184 182,140,187",
            "254,250,250 120,131,227 85,101,222 53,73,217 42,64,215 123,134,227 157,163,233",
            "241,128,128 173,55,102 162,47,101 157,42,101 156,41,101 202,82,108 217,94,110",
            "241,128,128 173,55,102 162,47,101 157,42,101 156,41,101 202,82,108 217,94,110",
            "251,224,59 228,205,51 227,203,51 226,203,51 227,203,50 243,217,53 247,221,53",
            "252,235,128 186,175,103 175,166,102 169,161,101 168,161,101 214,200,108 229,213,109",
            "254,248,211 140,148,182 114,125,177 94,108,174 89,103,172 162,166,184 187,189,188",
            "255,254,250 120,137,227 86,107,222 54,79,217 43,70,215 124,140,227 159,171,233",
            "252,235,128 185,175,102 175,166,101 169,161,101 169,161,100 215,201,107 231,215,109",
            "252,235,128 185,175,102 175,166,101 169,161,101 168,160,101 215,201,108 230,214,110",
            "255,255,255 233,247,237 232,246,236 231,246,235 231,246,235 247,252,249 252,254,252",
            "255,255,255 188,230,200 178,226,192 172,224,187 172,224,187 217,241,224 232,246,236",
            "254,255,254 141,212,161 115,202,140 95,194,123 91,193,120 160,219,177 189,230,201",
            "255,255,255 120,204,144 86,191,116 55,179,90 45,175,82 124,205,147 157,218,174",
            "255,255,255 189,230,200 179,226,192 173,224,187 171,223,186 217,241,223 230,246,235",
            "255,255,255 189,230,200 178,226,192 172,224,187 173,224,187 219,242,226 234,247,238",
            "33,32,32 24,5,16 24,4,15 24,3,15 24,4,15 26,20,23 27,24,25",
            "116,115,115 88,30,63 87,20,59 85,13,55 84,13,54 90,57,76 91,71,82",
            "206,206,206 174,79,134 170,52,120 166,31,109 164,25,106 176,98,143 181,127,158",
            "249,249,249 226,113,178 221,78,160 216,47,145 214,36,139 226,116,180 231,149,197",
            "112,112,112 83,27,60 83,18,55 82,12,53 82,11,52 89,58,76 91,72,83",
            "112,112,112 84,28,60 83,18,55 82,12,53 82,12,53 89,58,76 91,72,83",
            "207,207,207 188,188,188 186,186,186 186,186,186 186,186,186 200,200,200 203,203,203",
            "224,224,224 166,166,166 158,158,158 153,153,153 152,152,152 190,190,190 202,202,202",
            "244,244,244 148,148,148 126,126,126 110,110,110 105,105,105 165,165,165 188,188,188",
            "254,254,254 143,143,143 114,114,114 89,89,89 79,79,79 146,146,146 173,173,173",
            "224,224,224 166,166,166 157,157,157 152,152,152 152,152,152 190,190,190 202,202,202",
            "224,224,224 166,166,166 158,158,158 153,153,153 153,153,153 190,190,190 202,202,202"
    )

    /** Normal over an empty layer: per pair, Water 0, 30 and 70; per read, r,g,b on white then on black. */
    private val normalWater = listOf(
            "224,163,20,224,163,20 224,163,21,224,163,20 203,144,68,203,144,68",
            "231,184,73,174,126,15 231,183,73,174,126,16 208,156,93,178,125,63",
            "246,228,187,65,47,6 245,227,184,68,49,7 221,185,152,118,82,49",
            "230,30,30,230,30,30 229,30,31,229,30,31 186,37,71,186,37,71",
            "236,80,80,179,23,23 235,80,80,178,23,24 192,63,96,162,33,65",
            "248,190,190,67,9,9 247,187,187,69,9,10 207,126,153,104,23,50"
    )

    private fun argb(c: IntArray, a: Int = 255) = (a shl 24) or (c[0] * a / 255 shl 16) or (c[1] * a / 255 shl 8) or (c[2] * a / 255)

    /** Straight r, g, b (0..255) and opacity of the 5 x 5 average on the stroke's centre line at each of [ys]. */
    private fun stroke(layer: (Int) -> Int, paint: IntArray, blending: Float, water: Float, mode: Int, ys: List<Int>,
                       keepOpacity: Boolean = false): List<DoubleArray> {
        val surface = PixelTileSurface(120, 600)
        val fill = surface.beginWrite("layer")
        for (y in 0 until 600) { val c = layer(y); if (c != 0) for (x in 0 until 120) fill.setPixel(x, y, c) }
        surface.commit(fill).close()
        val op = WetPaintOp(surface, WetPaintDefinition(diameterPixels = 50f, colorArgb = argb(paint), hardness = 1f, charge = 1f, attack = 1f,
            spacingRatio = .1f, mixSettings = WetMixSettings(mixMode = ColorMixMode.PAINT_BLEND, blending = blending, water = water,
                persistence = .5f, paintMode = mode, keepOpacity = keepOpacity)))
        val session = op.begin(PaintOpContext(2L, surface.revision, "reference")) as PublishablePaintOpSession
        val samples = (0..250).map { i -> StrokeSample(i.toLong(), DocumentPoint(60f, 50f + 2f * i), i * 4_000_000L, 1f, 0f, 0f) }
        session.apply(PaintBatch(2L, 0L, samples, null, false))
        session.finish(PaintBatch.empty(2L, 1L, true))
        session.publish().record.close()
        return ys.map { y ->
            val sum = DoubleArray(4)
            for (dy in -2..2) for (dx in -2..2) {
                val p = surface.pixelAt(60 + dx, y + dy)
                sum[0] += ((p ushr 16) and 255).toDouble(); sum[1] += ((p ushr 8) and 255).toDouble()
                sum[2] += (p and 255).toDouble(); sum[3] += (p ushr 24).toDouble()
            }
            val a = sum[3] / 25 / 255
            DoubleArray(4) { if (it == 3) a else if (a > 0) sum[it] / 25 / a else 0.0 }
        }
    }

    private fun onWhite(c: DoubleArray) = DoubleArray(3) { c[it] * c[3] + 255 * (1 - c[3]) }
    private fun onBlack(c: DoubleArray) = DoubleArray(3) { c[it] * c[3] }
    private fun parse(row: String) = row.split(' ').map { read -> read.split(',').map { it.toDouble() } }
    private fun worst(got: DoubleArray, want: List<Double>) = got.indices.maxOf { kotlin.math.abs(got[it] - want[it]) }
    private fun Double.f1() = String.format(java.util.Locale.ROOT, "%.1f", this)

    /** Checks each stroke over an opaque layer read by read; [tolerance] is per read. */
    fun checkOpaque(table: List<String>, mode: Int, tolerance: List<Double>): Double {
        val failures = mutableListOf<String>()
        var worstError = 0.0
        pairs.forEachIndexed { i, (paint, base) ->
            settings.forEachIndexed { k, (blending, water) ->
                val got = stroke({ y -> if (y in 120 until 480) argb(base) else argb(intArrayOf(255, 255, 255)) }, paint, blending, water, mode, reads)
                parse(table[i * 6 + k]).forEachIndexed { r, want ->
                    val error = worst(onWhite(got[r]), want)
                    worstError = maxOf(worstError, error)
                    if (error > tolerance[r]) failures += "pair $i, blending $blending, water $water, y ${reads[r]}: " +
                        "${onWhite(got[r]).map { Math.round(it) }} vs $want (${error.f1()})"
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
        return worstError
    }

    /** Checks the water strokes over an empty layer and a half-opaque band; [tolerance] per water setting and read. */
    fun checkWater(table: List<String>, mode: Int, tolerance: List<List<Double>>) {
        val failures = mutableListOf<String>()
        pairs.take(2).forEachIndexed { i, (paint, base) ->
            listOf(0f, .3f, .7f).forEachIndexed { k, water ->
                val got = stroke({ y -> if (y in 220 until 400) argb(base, 128) else 0 }, paint, .3f, water, mode, waterReads)
                parse(table[i * 3 + k]).forEachIndexed { r, want ->
                    val error = maxOf(worst(onWhite(got[r]), want.take(3)), worst(onBlack(got[r]), want.drop(3)))
                    if (error > tolerance[k][r]) failures += "pair $i, water $water, y ${waterReads[r]}: opacity ${got[r][3].f1()}, off by ${error.f1()}"
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun `normal strokes over opaque paint follow the reference`() {
        checkOpaque(normal, PaintMixMode.NORMAL, listOf(9.0, 8.0, 8.0, 7.5, 7.5, 15.0, 15.0))
    }

    @Test fun `normal water thins the paint over nothing as the reference does, and over half-opaque paint as near as a laid stroke can`() =
        checkWater(normalWater, PaintMixMode.NORMAL, listOf(listOf(2.0, 2.0, 5.0), listOf(2.0, 2.0, 13.0), listOf(2.0, 2.0, 48.0)))

    @Test fun `water settles at the reference opacity over nothing, and keep opacity builds it up`() {
        // Reference strokes over an empty layer at Blending 30%: opacity 100 px into the stroke.
        listOf(.15f to .902, .5f to .56, .85f to .11).forEach { (water, opacity) ->
            val got = stroke({ 0 }, pairs[0].first, .3f, water, PaintMixMode.NORMAL, listOf(150))[0][3]
            assertTrue("water $water: $got vs $opacity", kotlin.math.abs(got - opacity) < .01)
        }
        // Keep opacity, red at Blending 30%, 50 and 100 px into the stroke.
        listOf(.3f to listOf(.90, .941), .7f to listOf(.398, .474)).forEach { (water, opacities) ->
            val got = stroke({ 0 }, pairs[1].first, .3f, water, PaintMixMode.NORMAL, listOf(100, 150), keepOpacity = true)
            got.zip(opacities).forEach { (c, opacity) -> assertTrue("keep, water $water: ${c[3]} vs $opacity", kotlin.math.abs(c[3] - opacity) < .03) }
        }
    }
}
