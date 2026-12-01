package app.inkloom.importer

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import app.inkloom.model.ImportedBrush
import java.io.File

/**
 * Writes a sub tool as a CSP .sut file: the SQLite Node and Variant rows CSP keeps a sub tool in,
 * with the brush's size, opacity, density, hardness, gap, anti-aliasing, thickness, angle,
 * stabilization, post correction, colour jitter, watercolor edge and blending mode in CSP's
 * columns and units ([SutBrushParser] reads them back). Tip and texture images and the pressure
 * curves are not written.
 */
object SutBrushWriter {
    /** Writes [brush] to [target], replacing it. */
    fun write(brush: ImportedBrush, target: File) {
        target.delete()
        val database = SQLiteDatabase.openOrCreateDatabase(target, null)
        database.use { db ->
            db.beginTransaction()
            try {
                db.execSQL("CREATE TABLE Node (NodeName TEXT, NodeVariantID INTEGER)")
                val values = variant(brush)
                db.execSQL("CREATE TABLE Variant (VariantID INTEGER PRIMARY KEY, ${values.keys.joinToString { "$it REAL" }})")
                db.insertOrThrow("Variant", null, ContentValues().apply {
                    put("VariantID", 1)
                    values.forEach { (column, value) -> put(column, value) }
                })
                db.insertOrThrow("Node", null, ContentValues().apply { put("NodeName", brush.name); put("NodeVariantID", 1) })
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }

    private fun flag(on: Boolean) = if (on) 1.0 else 0.0

    /** The Variant columns for [brush], as CSP stores them (percentages 0–100, sizes in pixels). */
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
        "BrushSprayDensity" to brush.sprayDensity.toDouble(),
        "BrushSprayBias" to brush.sprayBias.toDouble(),
        "CompositeMode" to brush.procreateBrushBlendMode.toDouble(),
    )
}
