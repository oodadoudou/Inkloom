package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.WetMixSettings
import app.inkloom.document.ColorMixMode
import app.inkloom.document.PaintMixMode
import app.inkloom.document.PaintTool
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
 *
 * Vivid takes Normal's share to the power .25, one curve for every pair. It fits grey and black
 * paint within 4/255 (at .2) but the reference takes up less of the band for coloured pairs and
 * for white over green: the worst, white over green and red or yellow over blue at Blending 30%,
 * are off by up to 39 over the band's middle. Over nothing the reference also darkens dry Vivid
 * paint a little (amber to 224, 149, 15), which is not modelled (up to 18).
 *
 * The reference brush tool takes up the band more slowly than its watercolour tool at the same
 * Blending (about .24, .47 and .86 of it at 30, 51 and 83%, and no more at 100%), so brushes set to
 * [PaintTool.BRUSH] have their own share curve. Its strokes (Persistence 1%) are within 6.5/255 over
 * the band's middle and its share at Blending 51% within .01; at the band's edges they are off by
 * up to 28, because the reference brush at that Persistence takes up and lets go of the band faster.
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

    /** Vivid, laid out as [normal]. */
    private val vivid = listOf(
            "245,224,179 188,122,147 178,100,141 173,86,136 172,83,135 207,139,142 222,165,145",
            "250,239,215 182,136,184 168,115,175 158,98,167 156,94,164 194,150,180 211,175,187",
            "253,250,243 179,142,224 162,116,218 147,94,213 142,87,210 185,149,219 203,174,223",
            "255,254,254 178,144,244 159,117,241 141,91,239 135,82,238 179,145,243 199,174,245",
            "250,239,215 183,137,184 168,115,175 158,98,167 155,94,165 194,150,181 210,175,187",
            "250,239,215 182,136,183 168,114,175 158,98,167 156,95,165 195,152,181 210,173,187",
            "247,182,182 154,62,121 143,44,109 139,36,104 138,36,103 190,93,130 214,118,139",
            "250,217,217 142,91,161 125,67,147 115,50,136 113,46,133 170,113,164 191,137,175",
            "253,243,243 126,120,207 98,90,197 76,65,187 71,57,183 141,124,200 171,154,209",
            "254,253,254 118,133,230 84,103,224 53,75,218 42,66,216 121,135,229 155,164,235",
            "250,217,217 142,91,161 125,67,147 115,50,136 113,46,133 168,110,161 193,138,174",
            "250,217,217 142,91,161 125,67,147 115,50,136 113,46,133 168,110,162 192,137,174",
            "253,242,181 163,160,125 151,150,113 147,147,107 147,147,107 199,192,131 223,212,140",
            "254,249,217 148,153,162 131,137,148 121,127,137 120,126,134 175,176,163 200,198,176",
            "255,253,243 128,142,207 100,117,197 79,98,187 75,93,183 145,155,200 176,182,210",
            "255,255,254 119,137,231 84,107,224 53,79,218 42,70,216 122,139,229 157,170,235",
            "254,249,217 148,153,162 131,137,148 121,127,137 119,125,134 174,175,163 198,196,175",
            "254,248,217 148,153,162 131,137,148 121,127,137 120,125,134 174,175,163 198,197,175",
            "255,255,255 176,231,192 171,230,188 170,230,187 169,230,186 209,243,219 227,249,233",
            "255,255,255 151,219,170 135,214,158 127,211,151 126,210,150 179,230,194 200,238,211",
            "255,255,255 129,208,151 100,198,128 79,190,111 74,188,106 144,215,164 175,226,189",
            "255,255,255 119,204,143 84,190,114 53,179,89 42,175,80 121,204,145 157,218,174",
            "255,255,255 151,219,170 135,213,157 127,211,151 126,210,150 179,230,194 201,238,211",
            "255,255,255 151,219,170 135,213,157 127,211,151 126,210,150 179,230,194 201,238,212",
            "174,174,174 130,49,96 125,29,84 122,18,78 121,17,77 131,79,109 135,106,123",
            "212,212,212 182,82,140 177,56,126 173,33,114 172,27,111 183,99,148 187,127,162",
            "242,242,242 217,106,171 212,73,153 207,44,138 205,34,133 218,112,173 222,144,190",
            "253,253,253 232,116,183 226,81,165 221,48,148 219,37,142 232,120,185 237,152,201",
            "212,212,212 182,82,140 177,56,126 173,33,114 172,27,111 183,99,148 187,128,162",
            "213,212,212 182,83,140 177,55,126 173,33,114 172,26,111 184,100,148 188,128,163",
            "238,238,238 152,152,152 137,137,137 130,130,130 128,128,128 180,180,180 202,202,202",
            "245,245,245 146,146,146 125,125,125 107,107,107 102,102,102 161,161,161 187,187,187",
            "252,252,252 143,143,143 116,116,116 92,92,92 85,85,85 149,149,149 175,175,175",
            "255,255,255 143,143,143 113,113,113 86,86,86 77,77,77 146,146,146 173,173,173",
            "246,246,246 147,147,147 125,125,125 107,107,107 101,101,101 161,161,161 186,186,186",
            "245,245,245 147,147,147 124,124,124 107,107,107 102,102,102 163,163,163 185,185,185"
    )

    /** Vivid over an empty layer, laid out as [normalWater]. */
    private val vividWater = listOf(
            "224,149,15,224,149,15 224,145,14,224,145,14 186,111,107,186,111,107",
            "231,179,70,174,122,14 231,178,70,174,121,14 193,133,128,163,102,97",
            "246,227,186,66,47,6 246,226,184,68,49,6 212,173,173,109,70,70",
            "230,23,23,230,23,23 229,21,22,229,21,22 149,36,103,149,36,103",
            "236,78,78,178,21,21 234,78,79,177,20,22 161,64,123,130,34,93",
            "248,189,189,68,8,8 247,186,186,70,9,9 194,127,163,91,24,60"
    )

    /**
     * The brush tool ([PaintTool.BRUSH]) against the reference brush tool at Persistence 1%, drawn and
     * read as above with water 0: per stroke, r,g,b on white at each read.
     */
    private val brushStrokes = listOf(
        Triple(0, .3f, "231,185,76 202,142,73 201,142,74 200,141,76 202,143,76 227,180,78 230,184,76"),
        Triple(0, .51f, "239,206,132 182,124,122 180,122,123 180,122,124 181,123,126 226,188,132 233,199,129"),
        Triple(0, .83f, "251,243,226 152,101,212 145,90,212 142,87,212 143,88,212 216,193,221 234,219,222"),
        Triple(0, 1f, "251,244,226 152,100,212 145,90,212 143,87,212 143,87,212 215,191,221 233,217,222"),
        Triple(1, .3f, "236,84,84 183,37,75 181,37,76 181,37,76 181,37,76 229,79,84 235,82,83"),
        Triple(1, .51f, "241,137,137 140,46,118 136,44,120 136,44,120 137,44,118 221,118,133 235,130,134"),
        Triple(1, .83f, "251,227,228 74,71,197 60,60,196 56,56,195 58,58,196 187,170,216 222,200,220"),
    )

    private fun brushStroke(pair: Int, blending: Float) = pairs[pair].let { (paint, base) ->
        stroke({ y -> if (y in 120 until 480) argb(base) else argb(intArrayOf(255, 255, 255)) }, paint, blending, 0f,
            PaintMixMode.NORMAL, reads, persistence = .01f, tool = PaintTool.BRUSH)
    }

    /** Share of the band's colour in [c], from its red and blue channels, for [pair]'s paint over its band. */
    private fun bandShare(pair: Int, c: List<Double>) = pairs[pair].let { (paint, base) ->
        listOf(0, 2).map { ch -> (paint[ch] - c[ch]) / (paint[ch] - base[ch]) }.average()
    }

    private fun argb(c: IntArray, a: Int = 255) = (a shl 24) or (c[0] * a / 255 shl 16) or (c[1] * a / 255 shl 8) or (c[2] * a / 255)

    /** Straight r, g, b (0..255) and opacity of the 5 x 5 average on the stroke's centre line at each of [ys]. */
    private fun stroke(layer: (Int) -> Int, paint: IntArray, blending: Float, water: Float, mode: Int, ys: List<Int>,
                       keepOpacity: Boolean = false, persistence: Float = .5f, tool: Int = PaintTool.WATERCOLOR): List<DoubleArray> {
        val surface = PixelTileSurface(120, 600)
        val fill = surface.beginWrite("layer")
        for (y in 0 until 600) { val c = layer(y); if (c != 0) for (x in 0 until 120) fill.setPixel(x, y, c) }
        surface.commit(fill).close()
        val op = WetPaintOp(surface, WetPaintDefinition(diameterPixels = 50f, colorArgb = argb(paint), hardness = 1f, charge = 1f, attack = 1f,
            spacingRatio = .1f, mixSettings = WetMixSettings(mixMode = ColorMixMode.PAINT_BLEND, blending = blending, water = water,
                persistence = persistence, paintMode = mode, keepOpacity = keepOpacity, paintTool = tool)))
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

    @Test fun `vivid strokes over opaque paint come as near the reference as one share curve can`() {
        checkOpaque(vivid, PaintMixMode.VIVID, listOf(20.0, 24.0, 31.5, 37.5, 39.5, 28.0, 17.0))
    }

    @Test fun `vivid water over nothing and over half-opaque paint`() =
        checkWater(vividWater, PaintMixMode.VIVID, listOf(listOf(14.5, 18.5, 19.0), listOf(5.0, 6.0, 32.0), listOf(3.0, 3.0, 67.0)))

    @Test fun `brush tool strokes follow the reference brush`() {
        val tolerance = listOf(22.5, 28.0, 17.5, 6.5, 3.5, 20.0, 21.5)
        val failures = mutableListOf<String>()
        brushStrokes.forEach { (pair, blending, row) ->
            val got = brushStroke(pair, blending)
            parse(row).forEachIndexed { r, want ->
                val error = worst(onWhite(got[r]), want)
                if (error > tolerance[r]) failures += "pair $pair, blending $blending, y ${reads[r]}: " +
                    "${onWhite(got[r]).map { Math.round(it) }} vs $want (${error.f1()})"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun `brush tool at blending 51 takes up the band as the reference brush does`() {
        brushStrokes.filter { it.second == .51f }.forEach { (pair, blending, row) ->
            val got = bandShare(pair, onWhite(brushStroke(pair, blending)[3]).toList())
            val want = bandShare(pair, parse(row)[3])
            assertTrue("pair $pair: share $got vs $want", kotlin.math.abs(got - want) < .01)
        }
    }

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
