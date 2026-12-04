package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import app.inkloom.engine.v5.tools.ShadingSettings
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A point on the page in fractions of its width and height. */
internal data class LightPoint(val x: Float, val y: Float)

/**
 * A smart tool's result on the page while its dialog is open (CSP's Preview): [image] covers the page,
 * multiplied for Shading Assist's shadows. [light] is Shading Assist's light source on the page (page
 * fractions), drawn from [lightFrom] for a directional light; dragging it calls [onLight].
 */
internal class AssistOverlay(val image: Bitmap?, val multiply: Boolean, val light: LightPoint? = null, val lightFrom: LightPoint? = null,
                             val onLight: ((Float, Float) -> Unit)? = null)

/** Draws an [AssistOverlay] over the page and drags its light handle. [unit] is one dp at the page's scale. */
internal class AssistOverlayPainter {
    private val plain = Paint(Paint.FILTER_BITMAP_FLAG)
    private val multiplied = Paint(Paint.FILTER_BITMAP_FLAG).apply { blendMode = BlendMode.MULTIPLY }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF1F1F1F.toInt() }
    private var dragging = false

    fun draw(canvas: Canvas, overlay: AssistOverlay?, width: Float, height: Float, unit: Float) {
        overlay ?: return
        overlay.image?.takeUnless { it.isRecycled }?.let { canvas.drawBitmap(it, null, RectF(0f, 0f, width, height), if (overlay.multiply) multiplied else plain) }
        val light = overlay.light ?: return
        val x = light.x * width; val y = light.y * height
        ring.strokeWidth = 1.5f * unit
        overlay.lightFrom?.let { from -> canvas.drawLine(from.x * width, from.y * height, x, y, ring) }
        canvas.drawCircle(x, y, HANDLE_DP * unit, fill)
        canvas.drawCircle(x, y, HANDLE_DP * unit, ring)
        canvas.drawCircle(x, y, HANDLE_DP * .4f * unit, ring)
    }

    /** True for a contact that started on the light handle, which follows it. */
    fun touch(event: MotionEvent, overlay: AssistOverlay?, width: Float, height: Float, unit: Float): Boolean {
        val light = overlay?.light; val move = overlay?.onLight
        if (light == null || move == null || width <= 0f || height <= 0f) { dragging = false; return false }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> dragging = hypot(event.x - light.x * width, event.y - light.y * height) <= HANDLE_DP * 2.5f * unit
            MotionEvent.ACTION_CANCEL -> { val was = dragging; dragging = false; return was }
        }
        if (!dragging) return false
        move((event.x / width).coerceIn(0f, 1f), (event.y / height).coerceIn(0f, 1f))
        if (event.actionMasked == MotionEvent.ACTION_UP) dragging = false
        return true
    }

    private companion object { const val HANDLE_DP = 10f }
}

/**
 * Shading Assist's light handle on the page: a ball light where it is; a directional light round the
 * page's centre, towards the side the light comes from, nearer the centre the higher it stands.
 */
internal object ShadingLightHandle {
    private const val REACH = .4f

    /** The handle in page fractions; [aspect] is the page's width over its height. */
    fun position(settings: ShadingSettings, aspect: Float): LightPoint {
        if (settings.ballLight) return LightPoint(settings.lightX, settings.lightY)
        val radians = Math.toRadians(settings.angleDegrees.toDouble())
        val reach = 1f - settings.elevation
        return LightPoint(.5f + cos(radians).toFloat() * reach * reachX(aspect), .5f + sin(radians).toFloat() * reach * reachY(aspect))
    }

    /** [settings] with the light where the handle was dragged to ([x], [y] page fractions). */
    fun moved(settings: ShadingSettings, x: Float, y: Float, aspect: Float): ShadingSettings {
        if (settings.ballLight) return settings.copy(lightX = x.coerceIn(0f, 1f), lightY = y.coerceIn(0f, 1f))
        val dx = (x - .5f) / reachX(aspect); val dy = (y - .5f) / reachY(aspect)
        val reach = hypot(dx, dy).coerceAtMost(1f)
        val angle = if (reach < 1e-3f) settings.angleDegrees else ((Math.toDegrees(atan2(dy, dx).toDouble()).toFloat() % 360f) + 360f) % 360f
        return settings.copy(angleDegrees = angle, elevation = (1f - reach).coerceIn(0f, 1f))
    }

    private fun reachX(aspect: Float) = REACH * minOf(1f, 1f / aspect.coerceAtLeast(.01f))
    private fun reachY(aspect: Float) = REACH * minOf(1f, aspect)
}
