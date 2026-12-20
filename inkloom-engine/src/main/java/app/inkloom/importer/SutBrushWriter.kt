package app.inkloom.importer

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import app.inkloom.model.ImportedBrush
import java.io.File
import kotlin.math.roundToInt

/**
 * Writes a sub tool as a .sut file: the SQLite Node and Variant rows a .sut keeps a sub tool in,
 * with the brush's settings in its columns and units, its pressure, tilt, speed and random
 * curves as effector records, its starting and ending, and its tip and texture images as
 * material files ([SutBrushParser] reads them all back). Settings changed in the brush studio
 * (the V5 preset) take the place of the imported ones.
 */
object SutBrushWriter {
    /** Writes [brush] to [target], replacing it. */
    fun write(brush: ImportedBrush, target: File) {
        target.delete()
        val brush = studioSettings(brush)
        val database = SQLiteDatabase.openOrCreateDatabase(target, null)
        database.use { db ->
            db.beginTransaction()
            try {
                db.execSQL("CREATE TABLE Node (NodeName TEXT, NodeVariantID INTEGER)")
                val values = variant(brush)
                val blobs = blobs(brush)
                db.execSQL("CREATE TABLE Variant (VariantID INTEGER PRIMARY KEY, ${(values.keys.map { "$it REAL" } + blobs.keys.map { "$it BLOB" }).joinToString()})")
                db.insertOrThrow("Variant", null, ContentValues().apply {
                    put("VariantID", 1)
                    values.forEach { (column, value) -> put(column, value) }
                    blobs.forEach { (column, value) -> put(column, value) }
                })
                // Tip and texture images: each a material file, named in its Variant reference column.
                db.execSQL("CREATE TABLE MaterialFile (OriginalPath TEXT, FileData BLOB)")
                materials(brush).forEach { (path, png) ->
                    db.insertOrThrow("MaterialFile", null, ContentValues().apply { put("OriginalPath", path); put("FileData", tar("thumbnail/thumbnail.png", png)) })
                }
                db.insertOrThrow("Node", null, ContentValues().apply { put("NodeName", brush.name); put("NodeVariantID", 1) })
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }

    private fun flag(on: Boolean) = if (on) 1.0 else 0.0

    /** [brush] with the brush studio's own settings (its V5 preset) where it has them. */
    fun studioSettings(brush: ImportedBrush): ImportedBrush {
        val preset = app.inkloom.brushpresetv5.BrushPresetV5Codec.decodeOrNull(brush.v5PresetJson) ?: return brush
        val stroke = preset.stroke
        val pressure = preset.dynamics.pressure
        return brush.copy(
            defaultSize = preset.tip.size, defaultOpacity = preset.deposition.opacity.coerceIn(.01f, 1f), flow = preset.deposition.flow,
            hardness = preset.tip.hardness, thickness = preset.tip.aspect.coerceIn(.05f, 2f), rotationDegrees = preset.tip.rotationDegrees,
            spacing = preset.spacing?.value ?: brush.spacing, spacingMode = preset.spacing?.gap ?: brush.spacingMode,
            grainCompositeMode = preset.textureGrain?.mode ?: brush.grainCompositeMode,
            sizePressureEnabled = pressure.widthEnabled, sizePressureMinimum = pressure.widthMinimum, sizePressureCurve = pressure.widthCurve,
            opacityPressureEnabled = pressure.depositionEnabled, opacityPressureMinimum = pressure.depositionMinimum, opacityPressureCurve = pressure.depositionCurve,
            flowPressureEnabled = pressure.flowEnabled, flowPressureMinimum = pressure.flowMinimum, flowPressureCurve = pressure.flowCurve,
            sizeSecondaryDynamics = preset.dynamics.tilt.let { tilt -> brush.sizeSecondaryDynamics.copy(tiltEnabled = tilt.widthEnabled,
                tiltMinimum = tilt.widthMinimum, tiltCurve = tilt.widthCurve, tiltMaximum = tilt.sizeMaximum) },
            stabilization = stroke?.smoothing ?: brush.stabilization, stabilizationBySpeed = stroke?.smoothingBySpeed ?: brush.stabilizationBySpeed,
            stabilizationBySpeedMode = stroke?.let { if (it.smoothingSpeedMode == app.inkloom.brushpresetv5.SpeedStabilizationMode.MORE_WHEN_SLOW) 0 else 1 } ?: brush.stabilizationBySpeedMode,
            // The switch is the file's own (BrushUseRevision), apart from the level.
            postCorrectionEnabled = stroke?.postCorrectionEnabled ?: brush.postCorrectionEnabled,
            postCorrectionBezier = stroke?.postCorrectionBezier ?: brush.postCorrectionBezier,
            postCorrection = stroke?.postCorrection ?: brush.postCorrection,
            postCorrectionAdjustBySpeed = stroke?.postCorrectionBySpeed ?: brush.postCorrectionAdjustBySpeed,
            postCorrectionAdjustByScale = stroke?.postCorrectionByScale ?: brush.postCorrectionAdjustByScale,
            correctionSharpAngles = stroke?.postCorrectionSharpAngles ?: brush.correctionSharpAngles,
            taperStartEnabled = stroke?.taperStartEnabled ?: brush.taperStartEnabled, taperEndEnabled = stroke?.taperEndEnabled ?: brush.taperEndEnabled,
            waterEdgeEnabled = preset.watercolorEdge != null,
            waterEdgeRadius = preset.watercolorEdge?.range ?: brush.waterEdgeRadius, waterEdgeOpacity = preset.watercolorEdge?.opacity ?: brush.waterEdgeOpacity,
            waterEdgeDarkness = preset.watercolorEdge?.darkness ?: brush.waterEdgeDarkness, waterEdgeBlur = preset.watercolorEdge?.blur ?: brush.waterEdgeBlur,
        )
    }

    /** Effector records and the starting and ending targets, as .sut stores them. */
    fun blobs(brush: ImportedBrush): Map<String, ByteArray> = linkedMapOf(
        "BrushSizeEffector" to effector(brush.sizePressureEnabled, brush.sizePressureMinimum, brush.sizePressureCurve, brush.sizeSecondaryDynamics),
        "BrushOpacityEffector" to effector(brush.opacityPressureEnabled, brush.opacityPressureMinimum, brush.opacityPressureCurve, brush.opacitySecondaryDynamics),
        "BrushFlowEffector" to effector(brush.flowPressureEnabled, brush.flowPressureMinimum, brush.flowPressureCurve, brush.flowSecondaryDynamics),
        "BrushIntervalEffector" to effector(brush.spacingPressureEnabled, brush.spacingPressureMinimum, brush.spacingPressureCurve, brush.spacingSecondaryDynamics),
        "BrushThicknessEffector" to effector(brush.thicknessPressureEnabled, brush.thicknessPressureMinimum, brush.thicknessPressureCurve, brush.thicknessSecondaryDynamics),
        "BrushInOutTarget" to inOutTarget(brush),
    ) + materialReferences(brush)

    /** The .sut effector record: a header (sources and minimums), then the pressure and tilt curves, and the speed curve when it is the brush's own. */
    fun effector(pressure: Boolean, pressureMinimum: Float, pressureCurve: List<app.inkloom.document.BrushCurvePoint>,
        secondary: app.inkloom.document.BrushSecondaryDynamics): ByteArray {
        fun curve(points: List<app.inkloom.document.BrushCurvePoint>): ByteArray {
            val used = SutEffector.controls(points.ifEmpty { listOf(app.inkloom.document.BrushCurvePoint(0f, 0f), app.inkloom.document.BrushCurvePoint(1f, 1f)) }).take(64)
            return java.nio.ByteBuffer.allocate(12 + used.size * 16).order(java.nio.ByteOrder.BIG_ENDIAN).apply {
                putInt(12); putInt(used.size); putInt(16)
                used.forEach { putDouble(it.x.toDouble()); putDouble(it.y.toDouble()) }
            }.array()
        }
        // .sut keeps the tilt graph from laid flat to upright; Inkloom's runs upright to flat.
        val pressureChunk = curve(pressureCurve)
        val tiltChunk = curve(SutEffector.flipTilt(secondary.tiltCurve.ifEmpty {
            listOf(app.inkloom.document.BrushCurvePoint(0f, 0f), app.inkloom.document.BrushCurvePoint(1f, 1f)) }))
        val speedCurve = secondary.velocityCurve.ifEmpty { listOf(app.inkloom.document.BrushCurvePoint(0f, 0f), app.inkloom.document.BrushCurvePoint(1f, 1f)) }
        val speedChunk = if (secondary.velocityEnabled && speedCurve != SutEffector.LESS_WHEN_FAST) curve(speedCurve) else null
        val headerBytes = if (speedChunk == null) 44 else SutEffectorDecoder.SPEED_HEADER_BYTES
        var sources = 0
        if (pressure) sources = sources or SutEffector.PRESSURE
        if (secondary.tiltEnabled) sources = sources or SutEffector.TILT
        if (secondary.velocityEnabled) sources = sources or SutEffector.VELOCITY
        if (secondary.randomEnabled) sources = sources or SutEffector.RANDOM
        fun percent(v: Float) = (v * 100f).roundToInt()
        return java.nio.ByteBuffer.allocate(headerBytes + pressureChunk.size + tiltChunk.size + (speedChunk?.size ?: 0)).order(java.nio.ByteOrder.BIG_ENDIAN).apply {
            putInt(headerBytes); putInt(0); putInt(sources)
            putInt(percent(pressureMinimum)); putInt(percent(secondary.tiltMinimum)); putInt(percent(secondary.velocityMinimum))
            putInt(percent(secondary.randomMinimum)); putInt(0); putInt(pressureChunk.size); putInt(tiltChunk.size)
            putInt(percent(maxOf(secondary.tiltMaximum, secondary.tiltMinimum)))
            speedChunk?.let { putInt(it.size) }
            put(pressureChunk); put(tiltChunk)
            speedChunk?.let { put(it) }
        }.array()
    }

    /** Starting and ending's targets: brush size, on while either end tapers, with its minimum. */
    private fun inOutTarget(brush: ImportedBrush): ByteArray = java.nio.ByteBuffer.allocate(24).order(java.nio.ByteOrder.BIG_ENDIAN).apply {
        putInt(12); putInt(1); putInt(0)
        putInt(SutStartingEndingTargetDecoder.BRUSH_SIZE_PARAMETER_ID)
        putInt(if (brush.taperStartEnabled || brush.taperEndEnabled) 1 else 0)
        putInt((brush.taperStartMinimum * 100f).roundToInt())
    }.array()

    private fun tipPaths(brush: ImportedBrush) = (brush.tipPreviewPaths.ifEmpty { listOfNotNull(brush.tipPreviewPath) }).filter { File(it).isFile }
    private fun materialName(kind: String, index: Int) = "inkloom/$kind-${index + 1}.png"

    /** The reference columns naming the material files, in their order. */
    private fun materialReferences(brush: ImportedBrush): Map<String, ByteArray> = buildMap {
        val tips = tipPaths(brush)
        if (tips.isNotEmpty()) put("BrushPatternImageArray", tips.indices.joinToString("\u0000") { materialName("tip", it) }.encodeToByteArray())
        if (brush.grainPreviewPath?.let { File(it).isFile } == true) put("TextureImage", materialName("texture", 0).encodeToByteArray())
    }

    private fun materials(brush: ImportedBrush): List<Pair<String, ByteArray>> =
        tipPaths(brush).mapIndexed { i, path -> materialName("tip", i) to File(path).readBytes() } +
            listOfNotNull(brush.grainPreviewPath?.takeIf { File(it).isFile }?.let { materialName("texture", 0) to File(it).readBytes() })

    /** One file in a TAR archive, as .sut keeps a material's pieces. */
    private fun tar(name: String, data: ByteArray): ByteArray {
        val header = ByteArray(512)
        name.encodeToByteArray().copyInto(header, 0)
        "0000644\u0000".encodeToByteArray().copyInto(header, 100)
        String.format(java.util.Locale.ROOT, "%011o\u0000", data.size).encodeToByteArray().copyInto(header, 124)
        "        ".encodeToByteArray().copyInto(header, 148)
        header[156] = '0'.code.toByte()
        "ustar\u0000".encodeToByteArray().copyInto(header, 257)
        val sum = header.sumOf { it.toInt() and 255 }
        String.format(java.util.Locale.ROOT, "%06o\u0000 ", sum).encodeToByteArray().copyInto(header, 148)
        val padded = ByteArray((data.size + 511) / 512 * 512); data.copyInto(padded)
        return header + padded + ByteArray(1024)
    }

    /** The Variant columns for [brush], as .sut stores them (percentages 0–100, sizes in pixels). */
    fun variant(brush: ImportedBrush): Map<String, Double> = linkedMapOf(
        "Opacity" to brush.defaultOpacity * 100.0,
        "BrushSize" to brush.defaultSize.toDouble(),
        "BrushSizeUnit" to 0.0,
        "BrushSizeSyncViewScale" to flag(brush.sizeSyncViewScale),
        "FlickerReduction" to brush.stabilization * 100.0,
        "FlickerReductionBySpeed" to flag(brush.stabilizationBySpeed),
        "FlickerReductionBySpeedType" to brush.stabilizationBySpeedMode.toDouble(),
        "BrushUseRevision" to flag(brush.postCorrectionEnabled),
        "BrushRevision" to brush.postCorrection * 100.0,
        "BrushRevisionBySpeed" to flag(brush.postCorrectionAdjustBySpeed),
        "BrushRevisionByViewScale" to flag(brush.postCorrectionAdjustByScale),
        "BrushRevisionBezier" to flag(brush.postCorrectionBezier),
        "BrushSharpenCorner" to flag(brush.correctionSharpAngles),
        "BrushFlow" to brush.flow * 100.0,
        "BrushHardness" to brush.hardness * 100.0,
        "BrushInterval" to brush.spacing * 100.0,
        "BrushAutoIntervalType" to brush.spacingMode.toDouble(),
        "AntiAlias" to brush.antiAliasMode.toDouble(),
        "BrushThickness" to brush.thickness * 100.0,
        "BrushVerticalThicknes" to flag(brush.thicknessVertical),
        "BrushRotation" to brush.rotationDegrees.toDouble(),
        "BrushContinuousPlot" to flag(brush.continuousPlot),
        "BrushHueChange" to brush.colorJitterHueDegrees.toDouble(),
        "BrushSaturationChange" to brush.colorJitterSaturation.toDouble(),
        "BrushValueChange" to brush.colorJitterValue.toDouble(),
        "BrushChangePatternColor" to flag(brush.colorJitterPerTipEnabled),
        "BrushUseWaterEdge" to flag(brush.waterEdgeEnabled),
        "BrushWaterEdgeRadius" to brush.waterEdgeRadius.toDouble(),
        "BrushWaterEdgeRadiusUnit" to brush.waterEdgeRadiusUnit.toDouble(),
        "BrushWaterEdgeAlphaPower" to brush.waterEdgeOpacity * 100.0,
        "BrushWaterEdgeValuePower" to brush.waterEdgeDarkness * 100.0,
        "BrushWaterEdgeBlur" to brush.waterEdgeBlur.toDouble(),
        "BrushWaterEdgeBlurUnit" to brush.waterEdgeBlurUnit.toDouble(),
        "BrushUseSpray" to flag(brush.spray),
        // A particle size that follows the brush is kept as the size it has at the saved brush size.
        "BrushSpraySize" to (if (brush.sprayParticleSizeSyncBrushSize) brush.sprayParticleSize / 100f * brush.defaultSize else brush.sprayParticleSize).toDouble(),
        "BrushSpraySizeUnit" to (if (brush.sprayParticleSizeSyncBrushSize) 0 else brush.sprayParticleSizeUnit).toDouble(),
        "BrushSpraySizeSyncBrushSize" to flag(brush.sprayParticleSizeSyncBrushSize),
        "BrushSprayDensity" to brush.sprayDensity.toDouble(),
        "BrushSprayBias" to brush.sprayBias.toDouble(),
        "CompositeMode" to brush.procreateBrushBlendMode.toDouble(),
        // Starting and ending.
        "BrushInOutType" to when (brush.taperMode) { app.inkloom.document.BrushTaperMode.DISTANCE -> 0.0; app.inkloom.document.BrushTaperMode.PERCENTAGE -> 1.0; else -> 2.0 },
        "BrushUseIn" to flag(brush.taperStartEnabled),
        "BrushInLength" to brush.taperStartLength.toDouble(), "BrushInRatio" to brush.taperStartLength * 100.0,
        "BrushInLengthUnit" to brush.taperStartLengthUnit.toDouble(),
        "BrushUseOut" to flag(brush.taperEndEnabled),
        "BrushOutLength" to brush.taperEndLength.toDouble(), "BrushOutRatio" to brush.taperEndLength * 100.0,
        "BrushOutLengthUnit" to brush.taperEndLengthUnit.toDouble(),
        // Paper texture.
        "TextureDensity" to brush.grainDensity * 100.0, "TextureScale2" to brush.grainScale.toDouble(),
        "TextureRotate" to brush.grainRotationDegrees.toDouble(), "TextureBrightness" to brush.grainBrightness.toDouble(),
        "TextureContrast" to brush.grainContrast.toDouble(), "TextureReverseDensity" to flag(brush.grainReversed),
        "TextureCompositeMode" to brush.grainCompositeMode.toDouble(), "TextureForPlot" to flag(brush.grainApplyPerPlot),
    ).apply { putAll(references(brush)) }

    /**
     * Anti-overflow and Erase as .sut stores them ([SutReferenceDecoder] reads them back), from the
     * brush's V5 preset; none when it has neither. Refer all layers has no column Inkloom has seen, so it is not written.
     */
    private fun references(brush: ImportedBrush): Map<String, Double> {
        val preset = app.inkloom.brushpresetv5.BrushPresetV5Codec.decodeOrNull(brush.v5PresetJson) ?: return emptyMap()
        val out = linkedMapOf<String, Double>()
        preset.antiOverflow?.let { a ->
            out["BrushUseReferLayer"] = flag(a.enabled)
            out["FillReferVectorCenter"] = flag(a.vectorPath)
            out["FillColorMargin"] = a.colorMargin * 100.0
            out["FillUseExpand"] = flag(a.areaScaling)
            out["FillExpandLength"] = a.areaScalingPixels.toDouble()
            out["FillExpandLengthUnit"] = 0.0
            out["FillExpandType"] = when (a.scalingMode) {
                app.inkloom.brushpresetv5.AntiOverflowScaling.RECTANGLE -> 1.0
                app.inkloom.brushpresetv5.AntiOverflowScaling.DARKEST -> 2.0
                else -> 0.0
            }
        }
        preset.erase?.let { e ->
            out["BrushEraseAllLayer"] = flag(e.allLayers)
            out["BrushUseVectorEraser"] = flag(e.vector != null)
            out["BrushVectorEraserType"] = when (e.vector) {
                app.inkloom.brushpresetv5.VectorEraseKind.UP_TO_INTERSECTION -> 1.0
                app.inkloom.brushpresetv5.VectorEraseKind.WHOLE_LINE -> 2.0
                else -> 0.0
            }
        }
        return out
    }
}
