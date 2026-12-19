package app.inkloom.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import app.inkloom.document.PressureResponseCurve

data class AppPreferencesBackup(
    val settings: AppSettings,
    val colorPalette: List<Int>,
    val colorSetLibrary: ColorSetLibrary? = null,
    val panelWorkspace: PanelWorkspaceBackup? = null,
)

object AppSettingsBackupCodec {
    // Named sets can contain 16,384 named swatches; retain an explicit file-size bound.
    const val MAX_BYTES = 32 * 1024 * 1024
    private const val FORMAT = "inkloom-app-settings"
    private const val VERSION = 1
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun encode(settings: AppSettings, colorPalette: List<Int> = emptyList(), colorSetLibrary: ColorSetLibrary? = null, panelWorkspace: PanelWorkspaceBackup? = null): ByteArray {
        panelWorkspace?.validate()
        val value = buildJsonObject {
            put("format", FORMAT)
            put("version", VERSION)
            put("settings", settings.toJson())
            panelWorkspace?.let { put("panelWorkspace", json.encodeToJsonElement(PanelWorkspaceBackup.serializer(), it)) }
            put("shortcutProfile", json.parseToJsonElement(ShortcutProfileCodec.encode(ShortcutProfile(settings.shortcutBindings, settings.shortcutBrushGroupTargets, settings.toolboxQuickSlots, settings.shortcutAxisBindings, settings.shortcutButtonBindings)).toString(Charsets.UTF_8)))
            if (colorSetLibrary != null) {
                put("colorSetLibrary", json.parseToJsonElement(ColorSetLibraryCodec.encode(colorSetLibrary)))
            } else {
                put("colorPalette", buildJsonArray { colorPalette.distinct().take(32).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            }
        }
        return json.encodeToString(JsonObject.serializer(), value).encodeToByteArray().also {
            require(it.size <= MAX_BYTES) { "App settings backup is too large" }
        }
    }

    fun decode(bytes: ByteArray): Result<AppPreferencesBackup> = runCatching {
        require(bytes.isNotEmpty() && bytes.size <= MAX_BYTES) { "App settings backup has an invalid size" }
        val root = json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
        require(root.text("format") == FORMAT && root.int("version", 0) == VERSION) { "Unsupported app settings backup" }
        val base = root.getValue("settings").jsonObject.toSettings()
        val profile = root["shortcutProfile"]?.toString()?.encodeToByteArray()?.let { ShortcutProfileCodec.decodeProfile(it).getOrThrow() }
            ?: ShortcutProfile(base.shortcutBindings)
        val palette = root["colorPalette"]?.jsonArray?.mapNotNull { runCatching { it.jsonPrimitive.int }.getOrNull() }?.distinct()?.take(32).orEmpty()
        val colorSets = root["colorSetLibrary"]?.let { ColorSetLibraryCodec.decode(it.toString()) }
        val workspace = root["panelWorkspace"]?.let {
            json.decodeFromJsonElement(PanelWorkspaceBackup.serializer(), it).withAllPanels().also(PanelWorkspaceBackup::validate)
        } ?: root.getValue("settings").jsonObject.takeIf { settings -> settings.keys.any { it in LegacyWorkspaceImport.panelKeys } }
            ?.let(LegacyWorkspaceImport::fromSettings)
        AppPreferencesBackup(
            base.copy(
                shortcutBindings = profile.bindings,
                shortcutAxisBindings = profile.axisBindings,
                shortcutButtonBindings = profile.buttonBindings,
                shortcutBrushGroupTargets = profile.brushGroupTargets,
                toolboxQuickSlots = profile.quickSlots,
            ),
            palette,
            colorSets,
            workspace,
        )
    }

    private fun AppSettings.toJson() = buildJsonObject {
        put("uiGrayTheme", uiGrayTheme.name); put("interfaceScale", interfaceScale); put("language", language.name); put("fingerDrawing", fingerDrawing); put("showToolbar", showToolbar)
        put("fillSensitivity", fillSensitivity); put("fillCloseGapPixels", fillCloseGapPixels); put("fillAreaScalingPixels", fillAreaScalingPixels); put("fillTargetMode", fillTargetMode.name); put("fillTargetColor", fillTargetColor); put("fillExpansionShape", fillExpansionShape.name); put("fillAntiAlias", fillAntiAlias); put("fillConnectedOnly", fillConnectedOnly); put("fillEnclosedTransparent", fillEnclosedTransparent); put("fillTransparencyTolerance", fillTransparencyTolerance); put("fillNarrowAreas", fillNarrowAreas); put("fillSubTool", fillSubTool.name); put("fillBlendMode", fillBlendMode.name)
        put("gradientCreatesLayer", gradientCreatesLayer); put("gradientStartFromCenter", gradientStartFromCenter); put("gradientContourPaint", gradientContourPaint); put("gradientKind", gradientKind.name); put("gradientEdgeMode", gradientEdgeMode.name); put("gradientReverse", gradientReverse); put("gradientDither", gradientDither); put("gradientBlendMode", gradientBlendMode.name)
        put("gradientEllipseRatio", gradientEllipseRatio); put("gradientAngleSnapEnabled", gradientAngleSnapEnabled); put("gradientAngleSnapDegrees", gradientAngleSnapDegrees); put("gradientStops", app.inkloom.document.GradientStopCodec.encode(gradientStops))
        put("gradientPresets", json.parseToJsonElement(GradientPresetLibraryCodec.encode(gradientPresets).toString(Charsets.UTF_8)))
        put("liquifyStrengthScale", liquifyStrengthScale); put("liquifyDistortion", liquifyDistortion); put("liquifyMomentum", liquifyMomentum); put("cloneAligned", cloneAligned)
        put("toolPropertyPins", ToolPropertyPins.encode(toolPropertyPins)); put("textTool", TextToolSettings.encode(textTool))
        put("exportPresets", ExportPresets.encode(exportPresets))
        put("balloonTool", BalloonToolSettings.encode(balloonTool))
        put("brushGridLayout", brushGridLayout); put("brushPages", brushPages); put("brushTree", brushTree); put("brushCategoryWidthDp",brushCategoryWidthDp); brushSizeScale?.let { put("brushSizeScale", it.name) };
        put("brushPopupWidthDp", brushPopupWidthDp); put("brushPopupHeightDp", brushPopupHeightDp); put("brushPopupSplit", brushPopupSplit)
        put("layerPanelDualList", layerPanelDualList); put("layerPanelSplitFraction", layerPanelSplitFraction); put("layerRowDensity", layerRowDensity.name)
        put("layerShowThumbnails", layerShowThumbnails); put("layerShowDetails", layerShowDetails); put("vectorEraseWholeLine", vectorEraseWholeLine)
        put("vectorEraseUpToIntersection", vectorEraseUpToIntersection)
        put("vectorMagnet", vectorMagnet); put("vectorMagnetStrength", vectorMagnetStrength); put("vectorMagnetWholeLine", vectorMagnetWholeLine)
        put("fillVectorCenterLines", fillVectorCenterLines)
        put("layerShowProperties", layerShowProperties); put("layerShowCommands", layerShowCommands); put("layerCommandsAtBottom", layerCommandsAtBottom)
        put("toolbarOffsetXDp", toolbarOffsetXDp); put("toolbarOffsetYDp", toolbarOffsetYDp); put("selectionLauncherItems", selectionLauncherItems); put("selectionStudioXDp",selectionStudioXDp); put("selectionStudioYDp",selectionStudioYDp); put("verticalToolbar", verticalToolbar); put("toolbarDock", toolbarDock.name); put("contextBar", contextBar); put("contextBarXDp", contextBarXDp); put("contextBarYDp", contextBarYDp); put("showToolOptions", showToolOptions); put("showPanelRail", showPanelRail); put("panelRailLeft", panelRailLeft)
        put("toolPaletteLayout", ToolPaletteLayout.encode(ToolPaletteLayout.decode(toolPaletteLayout)))
        put("brushGroupKinds", BrushToolKinds.encodeGroupKinds(brushGroupKinds)); put("brushKindBrushes", BrushToolKinds.encodeKindBrushes(brushKindBrushes))
        put("singleFingerDoubleTapUndo", singleFingerDoubleTapUndo); put("twoFingerDoubleTapUndo", twoFingerDoubleTapUndo); put("threeFingerTapRedo", threeFingerTapRedo); put("touchHoldEyedropper", touchHoldEyedropper); put("touchHoldPalette", touchHoldPalette); put("pixelGrid", pixelGrid); put("pixelWrap", pixelWrap); put("pixelGuideGrid", pixelGuideGrid.name); put("pixelLinkedTiles", pixelLinkedTiles); put("touchHoldEyedropperDelayMillis", touchHoldEyedropperDelayMillis.toFloat()); put("fourFingerTapFullScreen", fourFingerTapFullScreen); put("quickPinchToFit", quickPinchToFit); put("threeFingerScrubClear", threeFingerScrubClear); put("holdToRepeatUndo", holdToRepeatUndo); put("twoFingerRotation", twoFingerRotation); put("swipeToTurnPages", swipeToTurnPages); put("continuousPages", continuousPages)
        put("autoBackup", autoBackup); put("autoBackupMinutes", autoBackupMinutes); put("autoBackupKeep", autoBackupKeep); put("undoSteps", undoSteps)
        put("modifierKey", modifierKey); put("modifierKeyAssignment", modifierKeyAssignment.name); put("modifierKeyX", modifierKeyX); put("modifierKeyY", modifierKeyY)
        put("symmetryMode", symmetryMode.name); put("symmetryCenterX", symmetryCenterX); put("symmetryCenterY", symmetryCenterY); put("symmetryAngleDegrees", symmetryAngleDegrees)
        put("symmetryLines", symmetryLines); put("symmetryRotationOnly", symmetryRotationOnly)
        put("rulerEnabled", rulerEnabled); put("rulerCenterX", rulerCenterX); put("rulerCenterY", rulerCenterY); put("rulerAngleDegrees", rulerAngleDegrees); put("rulerSnapDegrees", rulerSnapDegrees)
        put("gridSnapEnabled", gridSnapEnabled); put("gridSpacing", gridSpacing); put("alignmentGuidesEnabled", alignmentGuidesEnabled); put("verticalGuideX", verticalGuideX); put("horizontalGuideY", horizontalGuideY)
        put("perspectiveGuideMode", perspectiveGuideMode.name); put("perspectiveGuideAssisted", perspectiveGuideAssisted); put("perspectiveGuideEditing", perspectiveGuideEditing)
        put("perspectivePoint1X", perspectivePoint1X); put("perspectivePoint1Y", perspectivePoint1Y); put("perspectivePoint2X", perspectivePoint2X); put("perspectivePoint2Y", perspectivePoint2Y); put("perspectivePoint3X", perspectivePoint3X); put("perspectivePoint3Y", perspectivePoint3Y)
        put("specialRulerMode", specialRulerMode.name); put("specialRulerAssisted", specialRulerAssisted); put("specialRulerEditing", specialRulerEditing)
        put("specialRulerCenterX", specialRulerCenterX); put("specialRulerCenterY", specialRulerCenterY); put("specialRulerAngleDegrees", specialRulerAngleDegrees); put("specialRulerSpacing", specialRulerSpacing)
        put("specialRulerCurve", buildJsonArray { specialRulerCurve.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        put("stylusPrimaryButton", stylusPrimaryButton.name); put("stylusSecondaryButton", stylusSecondaryButton.name)
        put("stylusPrimaryTrigger", stylusPrimaryTrigger.name); put("stylusSecondaryTrigger", stylusSecondaryTrigger.name)
        put("stylusThirdButton", stylusThirdButton.name); put("stylusThirdTrigger", stylusThirdTrigger.name)
        put("globalMotionFiltering", globalMotionFiltering)
        put("globalMotionExpression", globalMotionExpression)
        put("globalStrokeStabilization", globalStrokeStabilization)
        put("stabilizerLevel", stabilizerLevel)
        put("fluidPainting", fluidPainting)
        put("pressureSensitivity", pressureSensitivity); put("pressureMinimumInput", pressureMinimumInput); put("pressureMaximumInput", pressureMaximumInput)
        put("pressureResponseCurve", buildJsonArray { PressureResponseCurve.normalize(pressureResponseCurve).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        put("contextBarSizePresets", buildJsonArray { BrushSizePresets.normalize(contextBarSizePresets, pixel = false).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        put("contextBarPixelSizePresets", buildJsonArray { BrushSizePresets.normalize(contextBarPixelSizePresets, pixel = true).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        put("showInputDiagnostics", showInputDiagnostics); put("showStrokeTraceOverlay", showStrokeTraceOverlay)
        put("penSize", penSize); put("penOpacity", penOpacity); put("highlighterSize", highlighterSize); put("highlighterOpacity", highlighterOpacity)
        put("eraserSize", eraserSize); put("eraserPreset", eraserPreset.name)
        put("selectionShape", selectionShape.name); put("selectionBrushSize", selectionBrushSize); put("selectionPenHardness", selectionPenHardness); put("selectionPenPressureSize", selectionPenPressureSize); put("selectionPenMinSize", selectionPenMinSize); put("selectionPenDensity", selectionPenDensity); put("selectionPenPressureDensity", selectionPenPressureDensity); put("selectionPenMinDensity", selectionPenMinDensity); put("selectionThreshold", selectionThreshold); put("selectionContiguous", selectionContiguous); put("selectionEnclosedTransparent", selectionEnclosedTransparent); put("selectionTransparencyTolerance", selectionTransparencyTolerance); put("selectionCloseGapLevel", selectionCloseGapLevel); put("lassoMultipleInput", lassoMultipleInput); put("selectionMode", selectionMode.name); put("selectionFilter", selectionFilter.name); put("referenceTarget", referenceTarget.name); put("referenceMultipleTarget", referenceMultipleTarget.name); put("autoSelectReferenceTarget", autoSelectReferenceTarget.name); put("excludeDraftLayersFromReference", excludeDraftLayersFromReference); put("excludeLockedLayersFromReference", excludeLockedLayersFromReference); put("excludeActiveLayerFromReference", excludeActiveLayerFromReference); put("excludePaperFromReference", excludePaperFromReference); put("excludeImportedBackgroundFromReference", excludeImportedBackgroundFromReference); put("excludeTextFromReference", excludeTextFromReference); put("eyedropperReferenceTarget", eyedropperReferenceTarget.name); put("eyedropperIncludePaper", eyedropperIncludePaper)
        put("correctLineMode", correctLineMode.name); put("correctLineAmount", correctLineAmount); put("vectorEditOptions", vectorEditOptions)
        put("toolRulerSnapping", toolRulerSnapping); put("canvasPreferences", canvasPreferences); put("rulerToolMode", rulerToolMode.name); put("rulerPolygonSides", rulerPolygonSides); put("perspectiveProcess", perspectiveProcess.name); put("snapToRulers", snapToRulers); put("viewSnap", viewSnap); put("canvasPresets", canvasPresets); put("modifierKeySettings", modifierKeySettings); put("colorIntent", colorIntent)
        put("notebookShapeOutput", notebookShapeOutput.name); put("pictureShapeOutput", pictureShapeOutput.name)
        put("figureKind", figureKind.name); put("figurePolygonSides", figurePolygonSides); put("figureOptions", FigureOptionsCodec.encode(figureOptions))
        put("alignToTextPixels", alignToTextPixels); put("alignToVectorPaths", alignToVectorPaths)
        put("frameToolMode", frameToolMode.name); put("frameDivision", frameDivision.name); put("frameGutterKeep", frameGutterKeep.name)
        put("frameHorizontalGutter", frameHorizontalGutter); put("frameVerticalGutter", frameVerticalGutter)
        put("rasterFilterPresets",json.parseToJsonElement(RasterFilterPresetsCodec.encode(rasterFilterPresets)))
        put("quickPaletteCommands", buildJsonArray { QuickPaletteCommands.normalize(quickPaletteCommands).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        put("autoActions", AutoActionCodec.toJson(autoActions))
        put("autoActionSets", AutoActionCodec.setsToJson(autoActionSets))
        put("quickAccess", QuickAccessCodec.toJson(quickAccess))
        put("libraryLayout", libraryLayout.name); put("drawAndHoldEnabled", drawAndHoldEnabled); put("drawAndHoldDelayMillis", drawAndHoldDelayMillis.toFloat())
        put("selectionMaskVisibility", selectionMaskVisibility); put("selectionInterpolation", selectionInterpolation.name)
        put("transformDragResampling", transformDragResampling.name); put("transformPreviewResampling", transformPreviewResampling.name)
    }

    private fun JsonObject.toSettings(): AppSettings {
        val defaults = AppSettings()
        val minimum = float("pressureMinimumInput", defaults.pressureMinimumInput).coerceIn(0f, .95f)
        val maximum = float("pressureMaximumInput", defaults.pressureMaximumInput).coerceIn(minimum + .05f, 1f)
        return defaults.copy(
            fillSensitivity = float("fillSensitivity", defaults.fillSensitivity).coerceIn(0f, 1f), fillCloseGapPixels = float("fillCloseGapPixels", defaults.fillCloseGapPixels).coerceIn(0f, 100f), fillAreaScalingPixels = float("fillAreaScalingPixels", defaults.fillAreaScalingPixels).coerceIn(-64f, 64f), fillTargetMode = enum("fillTargetMode", defaults.fillTargetMode), fillTargetColor = int("fillTargetColor", defaults.fillTargetColor), fillExpansionShape = enum("fillExpansionShape", defaults.fillExpansionShape), fillAntiAlias = boolean("fillAntiAlias", defaults.fillAntiAlias), fillConnectedOnly = boolean("fillConnectedOnly", defaults.fillConnectedOnly), fillEnclosedTransparent = boolean("fillEnclosedTransparent", if (containsKey("fillConnectedOnly")) false else defaults.fillEnclosedTransparent), fillTransparencyTolerance = int("fillTransparencyTolerance", defaults.fillTransparencyTolerance).coerceIn(0, 255), fillNarrowAreas = boolean("fillNarrowAreas", defaults.fillNarrowAreas), fillSubTool = enum("fillSubTool", defaults.fillSubTool), fillBlendMode = enum("fillBlendMode", defaults.fillBlendMode),
            gradientCreatesLayer = boolean("gradientCreatesLayer", defaults.gradientCreatesLayer), gradientStartFromCenter = boolean("gradientStartFromCenter", defaults.gradientStartFromCenter), gradientContourPaint = boolean("gradientContourPaint", defaults.gradientContourPaint), gradientKind = enum("gradientKind", defaults.gradientKind), gradientEdgeMode = enum("gradientEdgeMode", defaults.gradientEdgeMode), gradientReverse = boolean("gradientReverse", defaults.gradientReverse), gradientDither = boolean("gradientDither", defaults.gradientDither), gradientBlendMode = enum("gradientBlendMode", defaults.gradientBlendMode),
            gradientEllipseRatio = float("gradientEllipseRatio", defaults.gradientEllipseRatio).coerceIn(.1f, 1f), gradientAngleSnapEnabled = boolean("gradientAngleSnapEnabled", defaults.gradientAngleSnapEnabled), gradientAngleSnapDegrees = float("gradientAngleSnapDegrees", defaults.gradientAngleSnapDegrees).coerceIn(1f, 90f), gradientStops = app.inkloom.document.GradientStopCodec.decode(text("gradientStops")),
            gradientPresets = this["gradientPresets"]?.let { GradientPresetLibraryCodec.decode(it.toString().encodeToByteArray()).getOrThrow() } ?: GradientPresetLibrary(),
            liquifyStrengthScale = float("liquifyStrengthScale", defaults.liquifyStrengthScale).coerceIn(0f, 2f),
            liquifyDistortion = float("liquifyDistortion", defaults.liquifyDistortion).coerceIn(0f, 1f),
            liquifyMomentum = float("liquifyMomentum", defaults.liquifyMomentum).coerceIn(0f, 1f),
            cloneAligned = boolean("cloneAligned", defaults.cloneAligned),
            toolPropertyPins = ToolPropertyPins.decode(text("toolPropertyPins")),
            textTool = TextToolSettings.decode(text("textTool")),
            exportPresets = ExportPresets.decode(text("exportPresets")),
            balloonTool = BalloonToolSettings.decode(text("balloonTool")),
            uiGrayTheme = UiGrayTheme.decode(text("uiGrayTheme")),
            interfaceScale = InterfaceScale.stored(float("interfaceScale", defaults.interfaceScale)),
            language = enum("language", defaults.language), fingerDrawing = boolean("fingerDrawing", defaults.fingerDrawing),

            showToolbar = boolean("showToolbar", defaults.showToolbar),
            brushGridLayout = boolean("brushGridLayout", defaults.brushGridLayout),
            brushPages = text("brushPages"),
            brushTree = text("brushTree"),
            brushCategoryWidthDp = float("brushCategoryWidthDp",defaults.brushCategoryWidthDp).coerceIn(56f,360f),
            brushSizeScale = BrushSizeScale.decode(text("brushSizeScale").ifEmpty { null }),
            brushPopupWidthDp = BrushPopupSettings.width(float("brushPopupWidthDp", defaults.brushPopupWidthDp)),
            brushPopupHeightDp = BrushPopupSettings.height(float("brushPopupHeightDp", defaults.brushPopupHeightDp)),
            brushPopupSplit = BrushPopupSettings.split(float("brushPopupSplit", defaults.brushPopupSplit)),
            layerPanelDualList = boolean("layerPanelDualList", defaults.layerPanelDualList), layerPanelSplitFraction = float("layerPanelSplitFraction", defaults.layerPanelSplitFraction).coerceIn(.2f, .8f),
            layerRowDensity = enum("layerRowDensity", defaults.layerRowDensity), layerShowThumbnails = boolean("layerShowThumbnails", defaults.layerShowThumbnails), layerShowDetails = boolean("layerShowDetails", defaults.layerShowDetails),
            vectorEraseWholeLine = boolean("vectorEraseWholeLine", defaults.vectorEraseWholeLine),
            vectorEraseUpToIntersection = boolean("vectorEraseUpToIntersection", defaults.vectorEraseUpToIntersection),
            vectorMagnet = boolean("vectorMagnet", defaults.vectorMagnet),
            vectorMagnetStrength = float("vectorMagnetStrength", defaults.vectorMagnetStrength).coerceIn(0f, 1f),
            vectorMagnetWholeLine = boolean("vectorMagnetWholeLine", defaults.vectorMagnetWholeLine),
            fillVectorCenterLines = boolean("fillVectorCenterLines", defaults.fillVectorCenterLines),
            layerShowProperties = boolean("layerShowProperties", defaults.layerShowProperties), layerShowCommands = boolean("layerShowCommands", defaults.layerShowCommands), layerCommandsAtBottom = boolean("layerCommandsAtBottom", defaults.layerCommandsAtBottom),
            toolbarOffsetXDp = float("toolbarOffsetXDp", defaults.toolbarOffsetXDp).coerceIn(-1200f, 1200f), toolbarOffsetYDp = float("toolbarOffsetYDp", defaults.toolbarOffsetYDp).coerceIn(-1200f, 1200f),
            selectionLauncherItems = text("selectionLauncherItems"), selectionStudioXDp = float("selectionStudioXDp",defaults.selectionStudioXDp).coerceIn(-1f,2400f), selectionStudioYDp = float("selectionStudioYDp",defaults.selectionStudioYDp).coerceIn(-1f,2400f),
            verticalToolbar = boolean("verticalToolbar", defaults.verticalToolbar), toolbarDock = enum("toolbarDock", defaults.toolbarDock),
            contextBar = boolean("contextBar", defaults.contextBar),
            showToolOptions = boolean("showToolOptions", defaults.showToolOptions), showPanelRail = boolean("showPanelRail", defaults.showPanelRail),
            panelRailLeft = boolean("panelRailLeft", defaults.panelRailLeft),
            contextBarXDp = float("contextBarXDp", defaults.contextBarXDp).coerceIn(-4000f, 4000f), contextBarYDp = float("contextBarYDp", defaults.contextBarYDp).coerceIn(-4000f, 4000f),
            toolPaletteLayout = ToolPaletteLayout.encode(ToolPaletteLayout.decode(text("toolPaletteLayout").ifBlank { defaults.toolPaletteLayout })),
            brushGroupKinds = BrushToolKinds.decodeGroupKinds(text("brushGroupKinds")),
            brushKindBrushes = BrushToolKinds.decodeKindBrushes(text("brushKindBrushes")),
            singleFingerDoubleTapUndo = boolean("singleFingerDoubleTapUndo", defaults.singleFingerDoubleTapUndo), twoFingerDoubleTapUndo = boolean("twoFingerDoubleTapUndo", defaults.twoFingerDoubleTapUndo), threeFingerTapRedo = boolean("threeFingerTapRedo", defaults.threeFingerTapRedo),
            touchHoldEyedropper = boolean("touchHoldEyedropper", defaults.touchHoldEyedropper),
            touchHoldPalette = boolean("touchHoldPalette", defaults.touchHoldPalette),
            pixelGrid = boolean("pixelGrid", defaults.pixelGrid),
            pixelWrap = boolean("pixelWrap", defaults.pixelWrap),
            pixelGuideGrid = app.inkloom.pixel.PixelGuideGrid.decode(text("pixelGuideGrid").ifBlank { null }),
            pixelLinkedTiles = boolean("pixelLinkedTiles", defaults.pixelLinkedTiles),
            touchHoldEyedropperDelayMillis = float("touchHoldEyedropperDelayMillis", defaults.touchHoldEyedropperDelayMillis.toFloat()).toLong().coerceIn(100L, 1500L),
            fourFingerTapFullScreen = boolean("fourFingerTapFullScreen", defaults.fourFingerTapFullScreen), quickPinchToFit = boolean("quickPinchToFit", defaults.quickPinchToFit),
            threeFingerScrubClear = boolean("threeFingerScrubClear", defaults.threeFingerScrubClear), holdToRepeatUndo = boolean("holdToRepeatUndo", defaults.holdToRepeatUndo),
            twoFingerRotation = boolean("twoFingerRotation", defaults.twoFingerRotation), swipeToTurnPages = boolean("swipeToTurnPages", defaults.swipeToTurnPages), continuousPages = boolean("continuousPages", defaults.continuousPages),
            autoBackup = boolean("autoBackup", defaults.autoBackup),
            autoBackupMinutes = int("autoBackupMinutes", defaults.autoBackupMinutes).takeIf { it in app.inkloom.document.AutoBackupService.INTERVALS } ?: defaults.autoBackupMinutes,
            undoSteps = int("undoSteps", defaults.undoSteps).coerceIn(app.inkloom.engine.v5.history.EngineTransactionJournal.MINIMUM_CAPACITY, app.inkloom.engine.v5.history.EngineTransactionJournal.MAXIMUM_CAPACITY),
            autoBackupKeep = int("autoBackupKeep", defaults.autoBackupKeep).takeIf { it in app.inkloom.document.AutoBackupService.GENERATIONS } ?: defaults.autoBackupKeep,
            modifierKey = boolean("modifierKey", defaults.modifierKey), modifierKeyAssignment = enum("modifierKeyAssignment", defaults.modifierKeyAssignment),
            modifierKeyX = ModifierKeyPlacement.clamp(float("modifierKeyX", defaults.modifierKeyX), defaults.modifierKeyX),
            modifierKeyY = ModifierKeyPlacement.clamp(float("modifierKeyY", defaults.modifierKeyY), defaults.modifierKeyY),
            symmetryMode = enum("symmetryMode", defaults.symmetryMode), symmetryCenterX = float("symmetryCenterX", defaults.symmetryCenterX).coerceIn(0f, 1f), symmetryCenterY = float("symmetryCenterY", defaults.symmetryCenterY).coerceIn(0f, 1f),
            symmetryAngleDegrees = app.inkloom.document.SymmetryGuideState.normalizeAngle(float("symmetryAngleDegrees", defaults.symmetryAngleDegrees)),
            symmetryLines = app.inkloom.document.SymmetryLines.clamp(int("symmetryLines", defaults.symmetryLines)), symmetryRotationOnly = boolean("symmetryRotationOnly", defaults.symmetryRotationOnly),
            rulerEnabled = boolean("rulerEnabled", defaults.rulerEnabled),
            rulerCenterX = float("rulerCenterX", defaults.rulerCenterX).coerceIn(0f, 1f), rulerCenterY = float("rulerCenterY", defaults.rulerCenterY).coerceIn(0f, 1f),
            rulerAngleDegrees = app.inkloom.document.RulerGuideState.normalizeAngle(float("rulerAngleDegrees", defaults.rulerAngleDegrees)), rulerSnapDegrees = float("rulerSnapDegrees", defaults.rulerSnapDegrees).coerceIn(1f, 90f),
            gridSnapEnabled = boolean("gridSnapEnabled", defaults.gridSnapEnabled), gridSpacing = float("gridSpacing", defaults.gridSpacing).coerceIn(app.inkloom.document.CanvasGuideState.MIN_GAP, app.inkloom.document.CanvasGuideState.MAX_GAP),
            alignmentGuidesEnabled = boolean("alignmentGuidesEnabled", defaults.alignmentGuidesEnabled), verticalGuideX = float("verticalGuideX", defaults.verticalGuideX).coerceIn(0f, 1f), horizontalGuideY = float("horizontalGuideY", defaults.horizontalGuideY).coerceIn(0f, 1f),
            perspectiveGuideMode = enum("perspectiveGuideMode", defaults.perspectiveGuideMode), perspectiveGuideAssisted = boolean("perspectiveGuideAssisted", defaults.perspectiveGuideAssisted), perspectiveGuideEditing = boolean("perspectiveGuideEditing", defaults.perspectiveGuideEditing),
            perspectivePoint1X = float("perspectivePoint1X", defaults.perspectivePoint1X).coerceIn(-4f, 5f), perspectivePoint1Y = float("perspectivePoint1Y", defaults.perspectivePoint1Y).coerceIn(-4f, 5f),
            perspectivePoint2X = float("perspectivePoint2X", defaults.perspectivePoint2X).coerceIn(-4f, 5f), perspectivePoint2Y = float("perspectivePoint2Y", defaults.perspectivePoint2Y).coerceIn(-4f, 5f),
            perspectivePoint3X = float("perspectivePoint3X", defaults.perspectivePoint3X).coerceIn(-4f, 5f), perspectivePoint3Y = float("perspectivePoint3Y", defaults.perspectivePoint3Y).coerceIn(-4f, 5f),
            specialRulerMode = enum("specialRulerMode", defaults.specialRulerMode), specialRulerAssisted = boolean("specialRulerAssisted", defaults.specialRulerAssisted), specialRulerEditing = boolean("specialRulerEditing", defaults.specialRulerEditing),
            specialRulerCenterX = float("specialRulerCenterX", defaults.specialRulerCenterX).coerceIn(-2f, 3f), specialRulerCenterY = float("specialRulerCenterY", defaults.specialRulerCenterY).coerceIn(-2f, 3f),
            specialRulerAngleDegrees = app.inkloom.document.RulerGuideState.normalizeAngle(float("specialRulerAngleDegrees", defaults.specialRulerAngleDegrees)), specialRulerSpacing = float("specialRulerSpacing", defaults.specialRulerSpacing).coerceIn(16f, 400f),
            specialRulerCurve = floatList("specialRulerCurve", defaults.specialRulerCurve).takeIf { it.size == 6 && it.all(Float::isFinite) } ?: defaults.specialRulerCurve,
            stylusPrimaryButton = enum("stylusPrimaryButton", defaults.stylusPrimaryButton), stylusSecondaryButton = enum("stylusSecondaryButton", defaults.stylusSecondaryButton),
            stylusPrimaryTrigger = enum("stylusPrimaryTrigger", defaults.stylusPrimaryTrigger), stylusSecondaryTrigger = enum("stylusSecondaryTrigger", defaults.stylusSecondaryTrigger),
            stylusThirdButton = enum("stylusThirdButton", defaults.stylusThirdButton), stylusThirdTrigger = enum("stylusThirdTrigger", defaults.stylusThirdTrigger),
            globalMotionFiltering = float("globalMotionFiltering", defaults.globalMotionFiltering).coerceIn(0f, 1f),
            globalMotionExpression = float("globalMotionExpression", defaults.globalMotionExpression).coerceIn(0f, 1f),
            globalStrokeStabilization = float("globalStrokeStabilization", defaults.globalStrokeStabilization).coerceIn(0f, 1f),
            stabilizerLevel = app.inkloom.engine.v5.stroke.StabilizerLevel.normalize(int("stabilizerLevel", defaults.stabilizerLevel)),
            fluidPainting = boolean("fluidPainting", defaults.fluidPainting),
            pressureSensitivity = float("pressureSensitivity", defaults.pressureSensitivity).coerceIn(.25f, 2.5f), pressureMinimumInput = minimum, pressureMaximumInput = maximum,
            pressureResponseCurve = PressureResponseCurve.normalize(floatList("pressureResponseCurve", defaults.pressureResponseCurve)),
            contextBarSizePresets = BrushSizePresets.normalize(floatList("contextBarSizePresets", defaults.contextBarSizePresets), pixel = false),
            contextBarPixelSizePresets = BrushSizePresets.normalize(floatList("contextBarPixelSizePresets", defaults.contextBarPixelSizePresets), pixel = true),
            showInputDiagnostics = boolean("showInputDiagnostics", defaults.showInputDiagnostics), showStrokeTraceOverlay = boolean("showStrokeTraceOverlay", defaults.showStrokeTraceOverlay),
            penSize = app.inkloom.document.BrushSizeLimits.clamp(float("penSize", defaults.penSize)), penOpacity = float("penOpacity", defaults.penOpacity).coerceIn(.05f, 1f),
            highlighterSize = app.inkloom.document.BrushSizeLimits.clamp(float("highlighterSize", defaults.highlighterSize)), highlighterOpacity = float("highlighterOpacity", defaults.highlighterOpacity).coerceIn(.05f, 1f),
            eraserSize = app.inkloom.document.BrushSizeLimits.clamp(float("eraserSize", defaults.eraserSize)), eraserPreset = enum("eraserPreset", defaults.eraserPreset),
            selectionShape = enum("selectionShape", defaults.selectionShape), selectionBrushSize = float("selectionBrushSize", defaults.selectionBrushSize).coerceIn(4f, 300f), selectionPenHardness = int("selectionPenHardness", defaults.selectionPenHardness).coerceIn(0, 4), selectionPenPressureSize = boolean("selectionPenPressureSize", defaults.selectionPenPressureSize), selectionPenMinSize = float("selectionPenMinSize", defaults.selectionPenMinSize).coerceIn(0f, 1f), selectionPenDensity = float("selectionPenDensity", defaults.selectionPenDensity).coerceIn(0f, 1f), selectionPenPressureDensity = boolean("selectionPenPressureDensity", defaults.selectionPenPressureDensity), selectionPenMinDensity = float("selectionPenMinDensity", defaults.selectionPenMinDensity).coerceIn(0f, 1f), selectionThreshold = float("selectionThreshold", defaults.selectionThreshold).coerceIn(0f, 1f), selectionContiguous = boolean("selectionContiguous", defaults.selectionContiguous), selectionEnclosedTransparent = boolean("selectionEnclosedTransparent", if (containsKey("selectionContiguous")) false else defaults.selectionEnclosedTransparent), selectionTransparencyTolerance = int("selectionTransparencyTolerance", defaults.selectionTransparencyTolerance).coerceIn(0, 255), selectionCloseGapLevel = float("selectionCloseGapLevel", defaults.selectionCloseGapLevel.toFloat()).toInt().coerceIn(0, 3), lassoMultipleInput = boolean("lassoMultipleInput", defaults.lassoMultipleInput), selectionMode = enum("selectionMode", defaults.selectionMode), selectionFilter = enum("selectionFilter", defaults.selectionFilter), referenceTarget = enum("referenceTarget", defaults.referenceTarget), referenceMultipleTarget = enum("referenceMultipleTarget", defaults.referenceMultipleTarget), autoSelectReferenceTarget = enum("autoSelectReferenceTarget", enum("referenceTarget", defaults.referenceTarget)), excludeDraftLayersFromReference = boolean("excludeDraftLayersFromReference", defaults.excludeDraftLayersFromReference), excludeLockedLayersFromReference = boolean("excludeLockedLayersFromReference", defaults.excludeLockedLayersFromReference), excludeActiveLayerFromReference = boolean("excludeActiveLayerFromReference", defaults.excludeActiveLayerFromReference), excludePaperFromReference = boolean("excludePaperFromReference", defaults.excludePaperFromReference), excludeImportedBackgroundFromReference = boolean("excludeImportedBackgroundFromReference", defaults.excludeImportedBackgroundFromReference), excludeTextFromReference = boolean("excludeTextFromReference", defaults.excludeTextFromReference), eyedropperReferenceTarget = enum("eyedropperReferenceTarget", defaults.eyedropperReferenceTarget), eyedropperIncludePaper = boolean("eyedropperIncludePaper", defaults.eyedropperIncludePaper),
            rulerToolMode = enum("rulerToolMode", defaults.rulerToolMode), rulerPolygonSides = int("rulerPolygonSides", defaults.rulerPolygonSides).coerceIn(3, 32),
            perspectiveProcess = enum("perspectiveProcess", defaults.perspectiveProcess),
            snapToRulers = boolean("snapToRulers", defaults.snapToRulers),
            toolRulerSnapping = text("toolRulerSnapping"),
            viewSnap = text("viewSnap"),
            canvasPresets = text("canvasPresets"),
            modifierKeySettings = text("modifierKeySettings"),
            colorIntent = text("colorIntent").ifBlank { "RELATIVE" },
            canvasPreferences = text("canvasPreferences"),
            notebookShapeOutput = enum("notebookShapeOutput", defaults.notebookShapeOutput), pictureShapeOutput = enum("pictureShapeOutput", defaults.pictureShapeOutput),
            figureKind = enum("figureKind", defaults.figureKind), figurePolygonSides = int("figurePolygonSides", defaults.figurePolygonSides).coerceIn(3, 32),
            figureOptions = FigureOptionsCodec.decode(text("figureOptions")),
            alignToTextPixels = boolean("alignToTextPixels", defaults.alignToTextPixels), alignToVectorPaths = boolean("alignToVectorPaths", defaults.alignToVectorPaths),
            frameToolMode = enum("frameToolMode", defaults.frameToolMode), frameDivision = enum("frameDivision", defaults.frameDivision),
            frameGutterKeep = enum("frameGutterKeep", defaults.frameGutterKeep),
            frameHorizontalGutter = float("frameHorizontalGutter", defaults.frameHorizontalGutter).coerceIn(0f, 500f),
            frameVerticalGutter = float("frameVerticalGutter", defaults.frameVerticalGutter).coerceIn(0f, 500f),
            correctLineMode = enum("correctLineMode", defaults.correctLineMode), correctLineAmount = float("correctLineAmount", defaults.correctLineAmount).coerceIn(0f, 1f), vectorEditOptions = text("vectorEditOptions"),
            rasterFilterPresets = RasterFilterPresetsCodec.decode(get("rasterFilterPresets")?.toString()),
            quickPaletteCommands = runCatching { get("quickPaletteCommands")?.jsonArray?.map { app.inkloom.document.LegacyKeys.command(it.jsonPrimitive.content) } }.getOrNull()
                ?.let(QuickPaletteCommands::normalize) ?: defaults.quickPaletteCommands,
            autoActions = AutoActionCodec.decode(get("autoActions")?.toString()),
            autoActionSets = AutoActionCodec.decodeSets(get("autoActionSets")?.toString()),
            quickAccess = get("quickAccess")?.let { runCatching { QuickAccessCodec.fromJson(it) }.getOrNull() } ?: defaults.quickAccess,
            libraryLayout = enum("libraryLayout", defaults.libraryLayout),
            drawAndHoldEnabled = boolean("drawAndHoldEnabled", defaults.drawAndHoldEnabled),
            drawAndHoldDelayMillis = float("drawAndHoldDelayMillis", defaults.drawAndHoldDelayMillis.toFloat()).toLong().coerceIn(300L, 1500L),
            selectionMaskVisibility = float("selectionMaskVisibility", defaults.selectionMaskVisibility).coerceIn(0f, 1f),
            selectionInterpolation = enum("selectionInterpolation", defaults.selectionInterpolation),
            transformDragResampling = enum("transformDragResampling", defaults.transformDragResampling),
            transformPreviewResampling = enum("transformPreviewResampling", defaults.transformPreviewResampling),
        )
    }

    private fun JsonObject.text(key: String): String = get(key)?.jsonPrimitive?.content.orEmpty()
    private fun JsonObject.float(key: String, fallback: Float): Float = runCatching { get(key)?.jsonPrimitive?.float }.getOrNull() ?: fallback
    private fun JsonObject.int(key: String, fallback: Int): Int = runCatching { get(key)?.jsonPrimitive?.int }.getOrNull() ?: fallback
    private fun JsonObject.boolean(key: String, fallback: Boolean): Boolean = runCatching { get(key)?.jsonPrimitive?.boolean }.getOrNull() ?: fallback
    private fun JsonObject.floatList(key: String, fallback: List<Float>): List<Float> =
        runCatching { get(key)?.jsonArray?.map { it.jsonPrimitive.float } }.getOrNull() ?: fallback
    private inline fun <reified T : Enum<T>> JsonObject.enum(key: String, fallback: T): T = runCatching { enumValueOf<T>(text(key)) }.getOrDefault(fallback)
}
