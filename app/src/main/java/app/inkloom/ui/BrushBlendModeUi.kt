package app.inkloom.ui

import android.graphics.BlendMode
import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** Localized name of a brush, fill or gradient blending mode. */
internal fun BrushBlendMode.localizedLabel(language: UiLanguage): String {
    val (english, chinese) = when (this) {
        BrushBlendMode.NORMAL -> "Normal" to "正常"
        BrushBlendMode.DARKEN -> "Darken" to "变暗"
        BrushBlendMode.MULTIPLY -> "Multiply" to "正片叠底"
        BrushBlendMode.COLOR_BURN -> "Color Burn" to "颜色加深"
        BrushBlendMode.LINEAR_BURN -> "Linear Burn" to "线性加深"
        BrushBlendMode.SUBTRACT -> "Subtract" to "减去"
        BrushBlendMode.LIGHTEN -> "Lighten" to "变亮"
        BrushBlendMode.SCREEN -> "Screen" to "滤色"
        BrushBlendMode.COLOR_DODGE -> "Color Dodge" to "颜色减淡"
        BrushBlendMode.GLOW_DODGE -> "Glow Dodge" to "发光减淡"
        BrushBlendMode.ADD -> "Add" to "添加"
        BrushBlendMode.ADD_GLOW -> "Add (Glow)" to "添加（发光）"
        BrushBlendMode.OVERLAY -> "Overlay" to "叠加"
        BrushBlendMode.SOFT_LIGHT -> "Soft Light" to "柔光"
        BrushBlendMode.HARD_LIGHT -> "Hard Light" to "强光"
        BrushBlendMode.DIFFERENCE -> "Difference" to "差值"
        BrushBlendMode.HUE -> "Hue" to "色相"
        BrushBlendMode.SATURATION -> "Saturation" to "饱和度"
        BrushBlendMode.COLOR -> "Color" to "颜色"
        BrushBlendMode.BRIGHTNESS -> "Brightness" to "亮度"
        BrushBlendMode.BEHIND -> "Behind" to "背后"
        BrushBlendMode.ERASE -> "Erase" to "擦除"
    }
    return language.text(english, chinese)
}

/** Closest Android canvas blend for on-screen previews; null for Normal. */
internal fun BrushBlendMode.androidBlendMode(): BlendMode? = when (this) {
    BrushBlendMode.NORMAL -> null
    BrushBlendMode.DARKEN -> BlendMode.DARKEN
    BrushBlendMode.MULTIPLY, BrushBlendMode.LINEAR_BURN -> BlendMode.MULTIPLY
    BrushBlendMode.COLOR_BURN -> BlendMode.COLOR_BURN
    BrushBlendMode.SUBTRACT, BrushBlendMode.DIFFERENCE -> BlendMode.DIFFERENCE
    BrushBlendMode.LIGHTEN -> BlendMode.LIGHTEN
    BrushBlendMode.SCREEN -> BlendMode.SCREEN
    BrushBlendMode.COLOR_DODGE, BrushBlendMode.GLOW_DODGE -> BlendMode.COLOR_DODGE
    BrushBlendMode.ADD, BrushBlendMode.ADD_GLOW -> BlendMode.PLUS
    BrushBlendMode.OVERLAY -> BlendMode.OVERLAY
    BrushBlendMode.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
    BrushBlendMode.HARD_LIGHT -> BlendMode.HARD_LIGHT
    BrushBlendMode.HUE -> BlendMode.HUE
    BrushBlendMode.SATURATION -> BlendMode.SATURATION
    BrushBlendMode.COLOR -> BlendMode.COLOR
    BrushBlendMode.BRIGHTNESS -> BlendMode.LUMINOSITY
    BrushBlendMode.BEHIND -> BlendMode.DST_OVER
    BrushBlendMode.ERASE -> BlendMode.DST_OUT
}
