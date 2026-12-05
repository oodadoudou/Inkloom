package app.inkloom.ui

import app.inkloom.document.FrameCrop
import app.inkloom.document.PageCrop

/** An effect line gesture drawn on the visible (cropped) page, in the whole-page fractions effect lines layers keep. */
internal fun EffectLineGesture.uncropped(crop: PageCrop): EffectLineGesture {
    fun points(values: List<Float>) = values.mapIndexed { i, v -> if (i % 2 == 0) FrameCrop.unprojectX(v, crop) else FrameCrop.unprojectY(v, crop) }
    val c = app.inkloom.document.PageCropTransform.normalized(crop)
    return when (this) {
        is EffectLineGesture.Ellipse -> EffectLineGesture.Ellipse(FrameCrop.unprojectX(centerX, crop), FrameCrop.unprojectY(centerY, crop),
            halfWidth * (c.right - c.left), halfHeight * (c.bottom - c.top))
        is EffectLineGesture.Curve -> EffectLineGesture.Curve(points(points))
        is EffectLineGesture.Spline -> EffectLineGesture.Spline(points(points))
        is EffectLineGesture.Line -> EffectLineGesture.Line(FrameCrop.unprojectX(x0, crop), FrameCrop.unprojectY(y0, crop),
            FrameCrop.unprojectX(x1, crop), FrameCrop.unprojectY(y1, crop))
    }
}
