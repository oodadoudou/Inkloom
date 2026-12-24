package app.inkloom.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.settings.RasterFilterPreset
import kotlin.math.roundToInt

/** Filter names by preset kind index, which saved presets store. */
internal fun rasterFilterNames(tr: (String, String) -> String) = listOf(
    tr("Gaussian blur", "高斯模糊"), tr("Unsharp mask", "USM 锐化"), tr("Denoise", "降噪"), tr("Remove stray pixels", "清理杂点"),
    tr("Correct line width", "修正线宽"), tr("Wave distortion", "波形变形"), tr("Motion blur", "动感模糊"), tr("Radial blur", "径向模糊"),
    tr("Lens blur", "镜头模糊"), tr("Mosaic", "马赛克"), tr("Noise", "噪点"), tr("Chromatic aberration", "色差"),
    tr("Convert to drawing color", "换为绘画色"), tr("Brightness to opacity", "亮度转透明度"),
    tr("Sharpen", "锐化"), tr("Sharpen more", "强锐化"),
    tr("Blur", "模糊"), tr("Strong blur", "强模糊"), tr("Smoothing", "平滑"), tr("Perlin noise", "柏林噪声"),
    tr("Pinch", "捏合"), tr("Curved surface", "曲面投影"), tr("Wave", "波形"), tr("Twirl", "漩涡"),
    tr("Convert to panorama", "环视转换"), tr("Geometric distortion", "畸变补偿"), tr("Polar coordinates", "极坐标转换"),
    tr("ZigZag", "锯齿变形"), tr("Fish-eye lens", "鱼眼镜头"),
    tr("Brightness / Contrast", "亮度／对比度"), tr("Hue / Saturation / Luminosity", "色相／饱和度／明度"), tr("Levels", "色阶"),
    tr("Curves", "曲线"), tr("Color Balance", "色彩平衡"), tr("Invert", "反转"), tr("Posterize", "色调分离"),
    tr("Threshold", "二值化"), tr("Gradient Map", "渐变映射"),
    tr("Remove JPEG noise", "去除 JPEG 噪声"), tr("Crystallize", "水晶"), tr("Normal map", "法线贴图"),
    tr("Artistic", "插画风"), tr("Pencil drawing", "铅笔风"), tr("Film", "照片风（胶片）"),
    tr("Convert layer", "转换图层"), tr("Match color", "色彩参考匹配"),
    tr("Glow", "辉光"), tr("Inflate", "膨胀"), tr("Drop shadow", "投影"), tr("Glitch", "故障"),
    tr("Outline", "描边"), tr("Sel-out outline", "同色系描边"), tr("Remove lone pixels", "清除孤立像素"), tr("Thicken", "加粗"),
    tr("Thin", "变细"), tr("Clean jaggies", "清理锯齿"), tr("Hand anti-alias", "手工抗锯齿"), tr("Pixel mosaic", "像素马赛克"),
    tr("Rotate (RotSprite)", "旋转（RotSprite）"), tr("Remove dust", "消除尘埃"), tr("Extract lines", "提取线条"),
    tr("Quick Filters", "快速滤镜"), tr("Ripple", "波纹"),
    tr("Vibrance", "自然饱和度"))

/** Filter menu groups, each listing preset kind indices. Headers never repeat a filter name. */
internal fun rasterFilterGroups(tr: (String, String) -> String, pixelArt: Boolean = false) = listOfNotNull(
    tr("QUICK FILTERS", "快速滤镜") to listOf(RasterFilterPreset.QUICK_FILTER_KIND),
    tr("QUICK EFFECTS", "快速效果") to RasterFilterPreset.QUICK_EFFECT_KINDS,
    if (pixelArt) tr("PIXEL ART", "像素画") to (RasterFilterPreset.FIRST_PIXEL_KIND..RasterFilterPreset.LAST_PIXEL_KIND).toList() else null,
    tr("BLUR", "模糊类") to listOf(16, 17, 18, 0, 6, 7, 8),
    tr("SHARPEN", "锐化类") to listOf(14, 15, 1),
    tr("NOISE & RENDER", "噪点与绘制") to listOf(10, 19, 2, 9, 11),
    tr("DISTORT", "变形类") to listOf(20, 21, 22, 5, 23, 24, 25, 26, 27, 28, RasterFilterPreset.RIPPLE_KIND),
    tr("LINE ART", "线稿") to listOf(RasterFilterPreset.EXTRACT_LINES_KIND, RasterFilterPreset.REMOVE_DUST_KIND, 3, 4),
    tr("EFFECT", "效果") to (RasterFilterPreset.FIRST_EFFECT_KIND until RasterFilterPreset.CONVERT_LAYER_KIND).toList() +
        (RasterFilterPreset.GLOW_KIND..RasterFilterPreset.GLITCH_KIND),
    tr("TONAL CORRECTION", "色调补偿") to (RasterFilterPreset.FIRST_TONAL_KIND..RasterFilterPreset.LAST_TONAL_KIND).toList() + RasterFilterPreset.VIBRANCE_KIND,
    tr("COLOR", "颜色") to listOf(12, 13, RasterFilterPreset.MATCH_COLOR_KIND, RasterFilterPreset.CONVERT_LAYER_KIND))

@Composable
internal fun RasterFilterKindMenuItems(tr: (String, String) -> String, pixelArt: Boolean = false, onKind: (Int) -> Unit) {
    val names = rasterFilterNames(tr)
    rasterFilterGroups(tr, pixelArt).forEach { (group, kinds) ->
        Text(group, Modifier.padding(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 2.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        kinds.forEach { kind -> StudioMenuItem(text = { Text(names[kind]) }, onClick = { onKind(kind) }) }
    }
}

/** Settings for the fixed blurs, Perlin noise and the Distort family (kinds 16 and later), as property rows. */
@Composable
internal fun RasterFilterExtraControls(state: RasterFilterPreset, onState: (RasterFilterPreset) -> Unit, tr: (String, String) -> String) {
    @Composable fun center() {
        StudioSliderRow(tr("Center X", "中心 X"), state.centerX * 100f, 0f..100f, { onState(state.copy(centerX = it / 100f)) }, unit = "%")
        StudioSliderRow(tr("Center Y", "中心 Y"), state.centerY * 100f, 0f..100f, { onState(state.copy(centerY = it / 100f)) }, unit = "%")
    }
    @Composable fun area() {
        StudioSegmented(listOf(tr("Entire selection", "整个选区"), tr("Specify size", "指定范围")), if (state.radius == 0f) 0 else 1,
            { onState(state.copy(radius = if (it == 0) 0f else .5f)) }, label = tr("Area", "范围"))
        if (state.radius > 0f) {
            StudioSliderRow(tr("Radius", "半径"), state.radius * 100f, 5f..100f, { onState(state.copy(radius = it / 100f)) }, unit = "%")
            StudioSliderRow(tr("Shape", "形状"), state.shape, -100f..100f, { onState(state.copy(shape = it)) })
        }
    }
    @Composable fun distortion(label: String = tr("Strength", "强度"), range: ClosedFloatingPointRange<Float> = -100f..100f) =
        StudioSliderRow(label, state.distortion, range, { onState(state.copy(distortion = it.roundToInt().toFloat())) })
    @Composable fun waves() = StudioSliderRow(tr("Number of waves", "波数"), state.count.toFloat(), 1f..20f, { onState(state.copy(count = it.roundToInt())) })
    Column {
        when (state.kind) {
            16, 17, 18 -> Unit
            19 -> {
                StudioSliderRow(tr("Scale", "缩放"), state.noiseScale, 2f..500f, { onState(state.copy(noiseScale = it)) }, unit = "px")
                StudioSliderRow(tr("Amplitude", "振幅"), state.noiseAmplitude * 100f, 0f..100f, { onState(state.copy(noiseAmplitude = it / 100f)) }, unit = "%")
                StudioSliderRow(tr("Attenuation", "衰减"), state.attenuation * 100f, 0f..100f, { onState(state.copy(attenuation = it / 100f)) }, unit = "%")
                StudioSliderRow(tr("Octaves", "八度"), state.octaves.toFloat(), 1f..8f, { onState(state.copy(octaves = it.roundToInt())) })
                StudioButton(tr("New noise", "重新生成噪点"), { onState(state.copy(seed = state.seed + 1)) })
            }
            20 -> { distortion(); area(); center() }
            21 -> {
                StudioSegmented(listOf(tr("Cylinder", "圆柱"), tr("Sphere", "球面")), state.mode.coerceAtMost(1), { onState(state.copy(mode = it)) }, label = tr("Surface", "曲面"))
                distortion(); area(); center()
            }
            22 -> {
                StudioSegmented(listOf(tr("Sine", "正弦"), tr("Triangle", "三角"), tr("Rectangular", "矩形")), state.mode, { onState(state.copy(mode = it)) }, label = tr("Shape", "形状"))
                waves()
                StudioSliderRow(tr("Wavelength min.", "最小波长"), state.wavelengthMin, 2f..1000f, { onState(state.copy(wavelengthMin = it, wavelengthMax = maxOf(it, state.wavelengthMax))) }, unit = "px")
                StudioSliderRow(tr("Wavelength max.", "最大波长"), state.wavelengthMax, 2f..1000f, { onState(state.copy(wavelengthMax = it, wavelengthMin = minOf(it, state.wavelengthMin))) }, unit = "px")
                StudioSliderRow(tr("Amplitude min.", "最小振幅"), state.amplitudeMin, 0f..500f, { onState(state.copy(amplitudeMin = it, amplitudeMax = maxOf(it, state.amplitudeMax))) }, unit = "px")
                StudioSliderRow(tr("Amplitude max.", "最大振幅"), state.amplitudeMax, 0f..500f, { onState(state.copy(amplitudeMax = it, amplitudeMin = minOf(it, state.amplitudeMin))) }, unit = "px")
                StudioSliderRow(tr("Horizontal ratio", "水平比例"), state.horizontalRatio, 0f..100f, { onState(state.copy(horizontalRatio = it)) }, unit = "%")
                StudioSliderRow(tr("Vertical ratio", "垂直比例"), state.verticalRatio, 0f..100f, { onState(state.copy(verticalRatio = it)) }, unit = "%")
                StudioSegmented(listOf(tr("Repeat edge", "重复边缘"), tr("Wrap around", "折回")), if (state.wrap) 1 else 0, { onState(state.copy(wrap = it == 1)) }, label = tr("Undefined areas", "未定义区域"))
                StudioButton(tr("Regenerate", "重新生成"), { onState(state.copy(seed = state.seed + 1)) })
            }
            23 -> {
                StudioSliderRow(tr("Twist", "扭转"), state.distortion * 3.6f, -360f..360f, { onState(state.copy(distortion = (it / 3.6f).roundToInt().toFloat().coerceIn(-100f, 100f))) }, unit = "°")
                StudioSliderRow(tr("Tension", "张力"), state.tension, 0f..100f, { onState(state.copy(tension = it)) })
                area(); center()
            }
            24 -> { StudioSliderRow(tr("Angle", "角度"), state.angle, -180f..180f, { onState(state.copy(angle = it)) }, unit = "°"); center() }
            25 -> {
                distortion(tr("Distortion", "畸变"))
                StudioSliderRow(tr("Scale ratio", "缩放比例"), state.scale, 10f..400f, { onState(state.copy(scale = it)) }, unit = "%")
                center()
            }
            26 -> StudioSegmented(listOf(tr("Rect. to polar", "直角→极坐标"), tr("Polar to rect.", "极坐标→直角"), tr("Sphere", "球面反射")),
                state.mode, { onState(state.copy(mode = it)) }, label = tr("Method", "方式"))
            27 -> {
                StudioSliderRow(tr("Angle", "角度"), state.angle, -180f..180f, { onState(state.copy(angle = it)) }, unit = "°")
                StudioSliderRow(tr("Wave height", "波高"), state.amplitudeMax, 0f..500f, { onState(state.copy(amplitudeMax = it, amplitudeMin = minOf(it, state.amplitudeMin))) }, unit = "px")
                waves()
            }
            28 -> {
                distortion(tr("Distortion", "畸变"), 0f..100f); area(); center()
            }
        }
    }
}

/** Settings for the Effect filters: Remove JPEG noise, Crystallize, Normal map, Artistic, Pencil drawing, Film, Glow, Inflate, Drop shadow and Glitch. */
@Composable
internal fun RasterFilterEffectControls(state: RasterFilterPreset, onState: (RasterFilterPreset) -> Unit, tr: (String, String) -> String,
    pageDpi: Float = 300f, onPickColor: () -> Unit = {}) {
    @Composable fun percent(label: String, value: Float, onValue: (Float) -> Unit) = StudioSliderRow(label, value, 0f..100f, onValue)
    Column {
        when (state.kind - RasterFilterPreset.FIRST_EFFECT_KIND) {
            0 -> Unit
            1 -> {
                StudioSliderRow(tr("Cell size", "单元大小"), state.cellSize, 2f..200f, { onState(state.copy(cellSize = it)) }, unit = "px")
                percent(tr("Randomness", "随机性"), state.randomness) { onState(state.copy(randomness = it)) }
                StudioCheckRow(tr("Tiling", "无缝平铺"), state.tiling, { onState(state.copy(tiling = it)) })
                StudioButton(tr("New pattern", "重新生成"), { onState(state.copy(seed = state.seed + 1)) })
            }
            2 -> {
                StudioSliderRow(tr("Strength", "强度"), state.normalStrength, 1f..100f, { onState(state.copy(normalStrength = it)) })
                StudioSegmented(listOf(tr("Y up (OpenGL)", "Y 向上（OpenGL）"), tr("Y down (DirectX)", "Y 向下（DirectX）")), state.mode.coerceAtMost(1),
                    { onState(state.copy(mode = it)) }, label = tr("Y orientation", "Y 方向"))
            }
            3 -> {
                StudioSegmented(listOf(tr("Color and lines", "颜色和线条"), tr("Color only", "仅颜色"), tr("Lines only", "仅线条")), state.artProcess,
                    { onState(state.copy(artProcess = it)) }, label = tr("Process", "处理"))
                if (state.artProcess != 1) {
                    StudioSliderRow(tr("Line width", "线宽"), state.lineWidth, .5f..10f, { onState(state.copy(lineWidth = it)) }, unit = "px")
                    percent(tr("Line simplicity", "线条简化"), state.lineSimplicity) { onState(state.copy(lineSimplicity = it)) }
                    percent(tr("Line density", "线条密度"), state.lineDensity) { onState(state.copy(lineDensity = it)) }
                    percent(tr("Line opacity", "线条不透明度"), state.lineOpacity) { onState(state.copy(lineOpacity = it)) }
                    percent(tr("Line anti-aliasing", "线条抗锯齿"), state.lineAntiAliasing) { onState(state.copy(lineAntiAliasing = it)) }
                }
                if (state.artProcess != 2) {
                    percent(tr("Color blending", "颜色融合"), state.colorBlending) { onState(state.copy(colorBlending = it)) }
                    percent(tr("Color blur", "颜色模糊"), state.colorBlur) { onState(state.copy(colorBlur = it)) }
                    StudioSliderRow(tr("Brightness steps", "明暗级数"), state.colorCount.toFloat(), 2f..64f, { onState(state.copy(colorCount = it.roundToInt())) })
                }
            }
            4 -> {
                StudioCheckRow(tr("Show outline", "显示轮廓"), state.pencilOutline, { onState(state.copy(pencilOutline = it)) })
                StudioCheckRow(tr("Show hatching", "显示排线"), state.pencilHatching, { onState(state.copy(pencilHatching = it)) })
                if (state.pencilHatching) {
                    StudioSliderRow(tr("Hatching size", "排线粗细"), state.hatchSize, 1f..10f, { onState(state.copy(hatchSize = it)) })
                    percent(tr("Hatching roughness", "排线粗糙度"), state.hatchRoughness) { onState(state.copy(hatchRoughness = it)) }
                    StudioSliderRow(tr("Hatching angle", "排线角度"), state.angle, -180f..180f, { onState(state.copy(angle = it)) }, unit = "°")
                }
                StudioCheckRow(tr("Greyscale output", "灰度输出"), state.grayscale, { onState(state.copy(grayscale = it)) })
            }
            5 -> {
                StudioSegmented(listOf(tr("Vintage", "复古"), tr("Modern", "现代"), tr("Warm", "暖色")), state.mode.coerceAtMost(2),
                    { onState(state.copy(mode = it)) }, label = tr("Look", "风格"))
                percent(tr("Intensity", "强度"), state.filmIntensity) { onState(state.copy(filmIntensity = it)) }
                percent(tr("Chromatic aberration", "色差"), state.filmAberration) { onState(state.copy(filmAberration = it)) }
                percent(tr("Noise", "噪点"), state.filmNoise) { onState(state.copy(filmNoise = it)) }
                StudioButton(tr("New grain", "重新生成颗粒"), { onState(state.copy(seed = state.seed + 1)) })
            }
            6 -> {
                StudioSegmented(listOf(tr("Color", "彩色"), tr("Gray", "灰色"), tr("Monochrome", "黑白")), state.expression,
                    { onState(state.copy(expression = it)) }, label = tr("Expression color", "表现色"))
                if (state.expression == 2 && state.tonePitch < 2f) {
                    percent(tr("Threshold", "阈值"), state.monoThreshold * 100f) { onState(state.copy(monoThreshold = it / 100f)) }
                    StudioCheckRow(tr("White becomes transparent", "白色转为透明"), state.whiteTransparent, { onState(state.copy(whiteTransparent = it)) })
                }
                // Resolution and tone screen are shown in the page's units.
                StudioSliderRow(tr("Resolution", "分辨率"), state.layerResolution * pageDpi, (pageDpi * .02f).coerceAtLeast(1f)..pageDpi,
                    { onState(state.copy(layerResolution = (it / pageDpi).coerceIn(.02f, 1f))) }, unit = "dpi")
                StudioCheckRow(tr("Convert shades to tone", "将灰度转换为网点"), state.tonePitch >= 2f,
                    { onState(state.copy(tonePitch = if (it) (pageDpi / 60f).coerceIn(2f, 200f) else 0f)) })
                if (state.tonePitch >= 2f) {
                    StudioSliderRow(tr("Lines per inch", "网线数"), pageDpi / state.tonePitch, (pageDpi / 200f).coerceAtLeast(5f)..(pageDpi / 2f).coerceAtMost(150f),
                        { onState(state.copy(tonePitch = (pageDpi / it).coerceIn(2f, 200f))) }, unit = "lpi")
                    StudioSliderRow(tr("Screen angle", "网屏角度"), state.angle, -90f..90f, { onState(state.copy(angle = it)) }, unit = "°")
                }
            }
            8 -> {
                StudioSliderRow(tr("Strength", "强度"), state.glowStrength, 0f..400f, { onState(state.copy(glowStrength = it)) }, unit = "%")
                percent(tr("Effect area", "效果范围"), state.glowArea) { onState(state.copy(glowArea = it)) }
                StudioSliderRow(tr("Effect blur range", "效果模糊范围"), state.glowBlur, 1f..100f, { onState(state.copy(glowBlur = it)) }, unit = "px")
            }
            9 -> {
                percent(tr("Shadow intensity", "阴影强度"), state.inflateShadow) { onState(state.copy(inflateShadow = it)) }
                percent(tr("Shine", "光泽"), state.inflateShine) { onState(state.copy(inflateShine = it)) }
                percent(tr("Height", "高度"), state.inflateHeight) { onState(state.copy(inflateHeight = it)) }
                StudioSliderRow(tr("Smoothness", "平滑度"), state.inflateSmoothness, 0f..10f, { onState(state.copy(inflateSmoothness = it)) }, unit = "px")
                StudioSliderRow(tr("Light source", "光源方向"), state.angle, -180f..180f, { onState(state.copy(angle = it)) }, unit = "°")
            }
            10 -> {
                StudioSliderRow(tr("Blur", "模糊"), state.shadowBlur, 0f..100f, { onState(state.copy(shadowBlur = it)) }, unit = "px")
                StudioSliderRow(tr("Angle", "角度"), state.angle, -180f..180f, { onState(state.copy(angle = it)) }, unit = "°")
                StudioSliderRow(tr("Distance", "距离"), state.shadowDistance, 0f..500f, { onState(state.copy(shadowDistance = it)) }, unit = "px")
                percent(tr("Opacity", "不透明度"), state.shadowOpacity) { onState(state.copy(shadowOpacity = it)) }
                StudioButton(tr("Shadow color…", "阴影颜色…"), onPickColor)
            }
            11 -> {
                StudioSliderRow(tr("Shift", "偏移"), state.glitchShift, 0f..400f, { onState(state.copy(glitchShift = it)) }, unit = "px")
                StudioSliderRow(tr("Band height", "条带高度"), state.glitchBand, 2f..400f, { onState(state.copy(glitchBand = it)) }, unit = "px")
                percent(tr("Shifted bands", "偏移条带比例"), state.glitchDensity) { onState(state.copy(glitchDensity = it)) }
                StudioSliderRow(tr("Color split", "色彩分离"), state.glitchSplit, 0f..100f, { onState(state.copy(glitchSplit = it)) }, unit = "px")
                StudioButton(tr("New pattern", "重新生成"), { onState(state.copy(seed = state.seed + 1)) })
            }
        }
    }
}

/** Remove dust: Dust size and Mode (the drawing colour for the last mode). */
@Composable
internal fun RasterDustControls(state: RasterFilterPreset, onState: (RasterFilterPreset) -> Unit, tr: (String, String) -> String, onPickColor: () -> Unit = {}) {
    Column {
        StudioSliderRow(tr("Dust size", "尘埃大小"), state.dustSize, 1f..app.inkloom.engine.v5.tools.RasterDustFilter.MAX_SIZE.toFloat(),
            { onState(state.copy(dustSize = it.roundToInt().toFloat())) }, unit = "px", decimals = 0)
        PropertyChoice(tr("Mode", "模式"), listOf(tr("Remove dust from transparency", "从透明中消除尘埃"),
            tr("Remove dust from white background", "从白色背景中消除尘埃"), tr("Fill transparent gaps with surrounding color", "用周围颜色填充透明间隙"),
            tr("Fill transparent gaps with foreground color", "用描绘色填充透明间隙")), state.mode.coerceIn(0, 3), { onState(state.copy(mode = it)) })
        if (state.mode == 3) StudioButton(tr("Drawing color…", "描绘色…"), onPickColor) {
            androidx.compose.foundation.layout.Box(Modifier.size(14.dp).background(androidx.compose.ui.graphics.Color(state.colorArgb or 0xFF000000.toInt())))
        }
    }
}

/** Distort > Ripple: Rotation, Number of waves, Area and the centre. */
@Composable
internal fun RasterRippleControls(state: RasterFilterPreset, onState: (RasterFilterPreset) -> Unit, tr: (String, String) -> String) {
    Column {
        StudioSliderRow(tr("Rotation", "旋转"), state.angle, -180f..180f, { onState(state.copy(angle = it.roundToInt().toFloat())) }, unit = "°")
        StudioSliderRow(tr("Number of waves", "波数"), state.count.toFloat(), 1f..20f, { onState(state.copy(count = it.roundToInt())) })
        StudioSegmented(listOf(tr("Entire selection", "整个选区"), tr("Specify area", "指定范围")), if (state.radius == 0f) 0 else 1,
            { onState(state.copy(radius = if (it == 0) 0f else .5f)) }, label = tr("Area", "范围"))
        if (state.radius > 0f) {
            StudioSliderRow(tr("Radius", "半径"), state.radius * 100f, 5f..100f, { onState(state.copy(radius = it / 100f)) }, unit = "%")
            StudioSliderRow(tr("Shape", "形状"), state.shape, -100f..100f, { onState(state.copy(shape = it)) })
        }
        StudioSliderRow(tr("Center X", "中心 X"), state.centerX * 100f, 0f..100f, { onState(state.copy(centerX = it / 100f)) }, unit = "%")
        StudioSliderRow(tr("Center Y", "中心 Y"), state.centerY * 100f, 0f..100f, { onState(state.copy(centerY = it / 100f)) }, unit = "%")
    }
}

/** Quick Filters gallery: each look as a swatch strip, and its Strength. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun QuickFilterGallery(state: RasterFilterPreset, onState: (RasterFilterPreset) -> Unit, tr: (String, String) -> String) {
    val names = listOf(tr("Vivid", "鲜艳"), tr("Warm", "暖色"), tr("Cool", "冷色"), tr("Lemonade", "柠檬水"), tr("Cobalt Blue", "钴蓝"),
        tr("Aquamarine", "海蓝"), tr("Aurora", "极光"), tr("Sepia", "棕褐"), tr("Monotone", "单色调"))
    val sample = listOf(0xFFE05A47, 0xFFF2C14E, 0xFF5DA271, 0xFF3D7DCA, 0xFF8E6BBF, 0xFF7A7A7A)
    Column {
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            app.inkloom.engine.v5.tools.QuickLook.entries.forEachIndexed { index, look ->
                val chosen = state.quickLook == index
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                Column(Modifier.width(76.dp).clickable { onState(state.copy(quickLook = index)) }
                    .border(if (chosen) 2.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, shape)
                    .padding(4.dp)) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(28.dp)) {
                        val step = size.width / sample.size
                        sample.forEachIndexed { i, argb ->
                            val c = argb.toInt()
                            val out = app.inkloom.engine.v5.tools.QuickLooks.apply(look, (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f)
                            drawRect(androidx.compose.ui.graphics.Color(out[0], out[1], out[2]), topLeft = androidx.compose.ui.geometry.Offset(i * step, 0f),
                                size = androidx.compose.ui.geometry.Size(step + 1f, size.height))
                        }
                    }
                    Text(names[index], style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        StudioSliderRow(tr("Strength", "强度"), state.quickStrength, 0f..100f, { onState(state.copy(quickStrength = it.roundToInt().toFloat())) }, unit = "%")
    }
}
