package app.inkloom.engine.v5.composite

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerColorReplacement
import app.inkloom.engine.v5.surface.ActiveStrokeDeltaBlend
import app.inkloom.engine.v5.surface.ActiveStrokeDeltaTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.StrokeComposite
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/** The picture while a pen is down, on layers the compositor puts together itself. */
class LiveStrokeProjectionTest {
    private val all = PixelRect(0, 0, WIDTH, HEIGHT)

    @Test fun everyFrameOfAStrokeIsShown() {
        val layer = PixelTileSurface(WIDTH, HEIGHT, TILE)
        val stroke = ActiveStrokeDeltaTileSurface(layer, "stroke", ActiveStrokeDeltaBlend.SOURCE_OVER)
        val cache = PixelGroupProjectionCache(WIDTH, HEIGHT, TILE)
        fun frame(x: Int): Int {
            stroke.editTile(PixelTileKey(x / TILE, 0), PixelRect(x % TILE, 5, x % TILE + 1, 6)) { pixels, stride -> pixels[5 * stride + x % TILE] = 0xffff0000.toInt() }
            return cache.update(listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", stroke.backdropSnapshot, opacity = .5f,
                activeDelta = stroke.previewSnapshot())))).snapshot.pixelAt(x, 5) ushr 24
        }
        assertEquals("first", 128, frame(3))
        assertEquals("same tile", 128, frame(9))
        assertEquals("next tile", 128, frame(TILE + 9))
    }

    /** Whatever changes between two frames, the picture kept up to date is the one made from nothing. */
    @Test fun aPictureKeptUpToDateIsTheOneMadeFromNothing() = repeat(12) { seed ->
        val random = Random(seed)
        val surfaces = List(5) { PixelTileSurface(WIDTH, HEIGHT, TILE, "surface$it") }
        val masks = List(5) { MaskTileSurface(WIDTH, HEIGHT, TILE, "mask$it", initialDefaultAlpha = 255) }
        val opacity = FloatArray(5) { listOf(1f, .5f, .8f).random(random) }
        val mode = Array(5) { MODES.random(random) }
        val visible = BooleanArray(5) { true }
        val clipped = BooleanArray(5) { random.nextInt(3) == 0 }
        val masked = BooleanArray(5) { random.nextInt(3) == 0 }
        val tint = random.nextInt(5)
        var folderOpacity = 1f
        val through = random.nextBoolean()
        val corrected = random.nextInt(3) == 0
        var stroke: ActiveStrokeDeltaTileSurface? = null
        var strokeLayer = 0
        fun color() = randomInk(random)
        fun paint(index: Int) = PixelProjectionNode.Paint(PixelLayerProjectionInput("layer$index",
            stroke?.takeIf { strokeLayer == index }?.backdropSnapshot ?: surfaces[index].snapshot(),
            visible = visible[index], opacity = opacity[index], blendMode = mode[index],
            mask = if (masked[index]) masks[index].snapshot() else null, clipToBaseBelow = clipped[index],
            activeDelta = stroke?.takeIf { strokeLayer == index }?.previewSnapshot(),
            activeDeltaBlend = when (stroke?.takeIf { strokeLayer == index }?.blend) {
                ActiveStrokeDeltaBlend.DESTINATION_OUT -> PixelActiveDeltaBlend.DESTINATION_OUT
                ActiveStrokeDeltaBlend.SOURCE_ATOP -> PixelActiveDeltaBlend.SOURCE_ATOP
                else -> PixelActiveDeltaBlend.SOURCE_OVER
            },
            activeDeltaComposite = stroke?.takeIf { strokeLayer == index }?.composite ?: StrokeComposite.NORMAL,
            colorReplacement = if (tint == index) LayerColorReplacement(0xff204080L) else null))
        fun nodes() = listOfNotNull(paint(0), paint(1),
            PixelProjectionNode.Group("folder", listOf(paint(2), paint(3)), folderOpacity, mask = masks[4].snapshot(), passThrough = through),
            PixelProjectionNode.Adjustment("correction", LayerAdjustment(brightness = .3f), .5f, mask = masks[0].snapshot()).takeIf { corrected },
            paint(4))
        val kept = PixelGroupProjectionCache(WIDTH, HEIGHT, TILE)
        repeat(40) { step ->
            when (random.nextInt(9)) {
                0, 1, 2 -> {
                    val active = stroke ?: run {
                        strokeLayer = random.nextInt(5)
                        val blend = ActiveStrokeDeltaBlend.entries.random(random)
                        ActiveStrokeDeltaTileSurface(surfaces[strokeLayer], "stroke", blend,
                            if (random.nextInt(3) == 0) StrokeComposite(BrushBlendMode.MULTIPLY) else StrokeComposite.NORMAL).also { stroke = it }
                    }
                    val key = PixelTileKey(random.nextInt(COLUMNS), random.nextInt(ROWS)); val fill = color()
                    active.editTile(key, PixelRect(0, 0, TILE / 2, TILE)) { pixels, stride -> for (y in 0 until TILE) for (x in 0 until TILE / 2) pixels[y * stride + x] = fill }
                }
                3 -> { stroke?.publish()?.close(); stroke = null }
                4 -> if (stroke == null) surfaces.random(random).beginWrite("paint").run {
                    val fill = if (random.nextInt(3) == 0) 0 else color()
                    editTile(PixelTileKey(random.nextInt(COLUMNS), random.nextInt(ROWS))) { pixels, _ -> pixels.fill(fill) }
                    commit().close()
                }
                5 -> masks.random(random).beginWrite("mask").run {
                    val x = random.nextInt(WIDTH - 9); val y = random.nextInt(HEIGHT - 9); val alpha = random.nextInt(256)
                    for (dy in 0..8) for (dx in 0..8) setAlpha(x + dx, y + dy, alpha)
                    commit().close()
                }
                6 -> visible[random.nextInt(5)] = random.nextBoolean()
                7 -> opacity[random.nextInt(5)] = random.nextFloat()
                else -> folderOpacity = listOf(1f, .6f, 0f).random(random)
            }
            val shown = kept.update(nodes()).snapshot.copyPremultipliedPixels(all)
            val fresh = PixelGroupProjectionCache(WIDTH, HEIGHT, TILE).update(nodes()).snapshot.copyPremultipliedPixels(all)
            assertArrayEquals("seed $seed, step $step", fresh, shown)
        }
    }

    private fun randomInk(random: Random): Int {
        val alpha = listOf(255, 255, 128, 40).random(random)
        fun channel() = random.nextInt(alpha + 1)
        return (alpha shl 24) or (channel() shl 16) or (channel() shl 8) or channel()
    }

    private companion object {
        const val TILE = 64
        const val COLUMNS = 4
        const val ROWS = 3
        const val WIDTH = COLUMNS * TILE - 10
        const val HEIGHT = ROWS * TILE
        val MODES = listOf(PixelBlendMode.NORMAL, PixelBlendMode.MULTIPLY, PixelBlendMode.SCREEN, PixelBlendMode.LUMINOSITY, PixelBlendMode.NORMAL)
    }
}
