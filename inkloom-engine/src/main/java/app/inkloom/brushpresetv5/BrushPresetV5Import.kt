package app.inkloom.brushpresetv5

import app.inkloom.model.BlendToolMode
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import app.inkloom.model.BrushToolBinding
import app.inkloom.model.BrushToolRole
import app.inkloom.model.ImportedBrushGraphite
import app.inkloom.model.SemanticExecutionDisposition
import app.inkloom.document.BrushGap
import app.inkloom.document.ProcreateRenderingMode
import app.inkloom.importer.BrushSemanticMapper

/**
 * Import-boundary conversion from decoded third-party brush semantics into Brush Preset V5.
 *
 * This object is never used by the contact/render path. A source file is parsed once, converted
 * once, and persisted with [ImportedBrush.v5PresetJson]. Existing Inkloom presets without a V5
 * payload remain unsupported instead of being silently migrated at runtime.
 */
object BrushPresetV5Import {
    fun convertOrReject(source: ImportedBrush): ImportedBrush {
        val audited = BrushSemanticMapper.apply(source)
        return runCatching {
            require(audited.compatibility != Compatibility.FAILED) {
                // The reader's own words say why (a package rejected safely, a parser that failed).
                audited.report.firstOrNull { it.contains("failed", ignoreCase = true) || it.contains("rejected", ignoreCase = true) }
                    ?: "SOURCE_DECODE_OR_ASSET_VALIDATION_FAILED"
            }
            requireNoBlockingSemanticGaps(audited)
            val converted = convertDecodedSource(audited)
            when (val capability = BrushExecutionCapabilityResolver.resolve(
                CompiledBrushProgramV5.compile(requirePreset(converted)),
            )) {
                BrushExecutionCapabilityResolution.Supported -> converted
                is BrushExecutionCapabilityResolution.Unsupported -> error(
                    capability.reasons.joinToString(",") { it.name },
                )
            }
        }.getOrElse { failure ->
            audited.copy(
                compatibility = Compatibility.FAILED,
                report = (audited.report + BrushSemanticMapper.compatibilityReport(audited) +
                    "UNSUPPORTED_WITH_EXPLICIT_REASON:${failure.message ?: "Brush Preset Format V5 conversion failed"}")
                    .distinct(),
                v5PresetJson = null,
            )
        }
    }

    /**
     * External formats are admitted only when every decoded semantic has an explicit outcome and
     * no semantic marked as fatal is left without a production implementation. Source-only
     * semantics remain visible in the compatibility report; they are not silently claimed as
     * executed, but they also do not erase an otherwise executable primary tip/grain program.
     *
     * This is deliberately different from requiring byte-for-byte feature parity. The latter
     * made every real Procreate brush fail when even one optional source control (for example
     * color jitter) had no V5 consumer, despite the primary shape, grain and pressure program
     * being executable. Fatal mappings are the single admission boundary.
     */
    private fun requireNoBlockingSemanticGaps(source: ImportedBrush) {
        if (source.format in setOf(BrushFormat.SYSTEM, BrushFormat.INKLOOM)) return
        val gaps = source.semanticMappings
            .filter { it.executionDisposition == SemanticExecutionDisposition.UNSUPPORTED_WITH_EXPLICIT_REASON }
            .map { it.sourceSemantic }
            .distinct()
            .sorted()
        require(gaps.isEmpty()) {
            "BLOCKING_UNSUPPORTED_SEMANTICS:${gaps.joinToString(",")}"
        }
    }

    fun convertDecodedSource(source: ImportedBrush): ImportedBrush {
        val audited = BrushSemanticMapper.apply(source)
        require(audited.toolBinding.isSupported) { audited.toolBinding.unsupportedReason ?: "Unsupported brush tool" }
        require(audited.format != BrushFormat.INKLOOM || audited.v5PresetJson != null) {
            "This brush was created by an unsupported legacy Inkloom engine."
        }
        require(audited.format != BrushFormat.UNKNOWN) {
            "The brush container was recognized, but no executable source semantics were decoded."
        }
        audited.v5PresetJson?.let { encoded ->
            require(BrushPresetV5Codec.decodeOrNull(encoded) != null) { "Invalid Brush Preset Format V5 payload" }
            return ImportedColorJitter.repair(ImportedInkComposite.repair(ImportedStrokeShaping.repair(repairTipSequence(repairImportedMotionSettings(withCurrentCapabilities(audited))))))
        }
        val auditedSource = audited.copy(
            report = (audited.report + BrushSemanticMapper.compatibilityReport(audited)).distinct(),
        )
        return writePreset(auditedSource, ImportedInkComposite.apply(audited, fromDecodedSource(audited)), audited.format)
    }

    /**
     * The import report's capability lines as the mapper sees the brush now: a brush imported before
     * anti-aliasing, texture mode, per plot, spray pressure or tip flips ran no longer calls them source-only.
     */
    fun withCurrentCapabilities(brush: ImportedBrush): ImportedBrush = brush.copy(report =
        (brush.report.filterNot { it.startsWith(CAPABILITY_PREFIX) } + BrushSemanticMapper.compatibilityReport(brush)).distinct())

    private const val CAPABILITY_PREFIX = "SEMANTIC_CAPABILITY:"

    /** Creates a first-party V5 preset at catalog construction, not through legacy migration. */
    fun createFactoryRecord(source: ImportedBrush): ImportedBrush {
        require(source.format == BrushFormat.SYSTEM)
        return writePreset(source, fromDecodedSource(source), BrushFormat.SYSTEM)
    }

    /** Creates a native user preset authored inside Inkloom. */
    fun createUserRecord(source: ImportedBrush): ImportedBrush {
        require(source.format == BrushFormat.INKLOOM)
        return writePreset(source, fromDecodedSource(source), BrushFormat.INKLOOM)
    }

    /** Repair the old importer that flattened motion filtering into the ordinary smoothing value.
     * New JSON always writes motionFiltering, including an explicit user-authored zero. */
    fun repairImportedMotionSettings(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.PROCREATE || source.motionFiltering <= 0f ||
            source.v5PresetJson?.contains("\"motionFiltering\"") != false) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        val stroke = preset.stroke ?: StrokeSettings()
        val old = maxOf(source.stabilization, source.streamLine, source.procreateStabilization, source.motionFiltering).coerceIn(0f,1f)
        val smoothing = if (kotlin.math.abs(stroke.smoothing - old) < .000001f)
            maxOf(source.stabilization, source.streamLine, source.procreateStabilization).coerceIn(0f,1f) else stroke.smoothing
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(stroke=stroke.copy(
            smoothing=smoothing, motionFiltering=MotionFilteringSettings(source.motionFiltering.coerceIn(0f,1f),source.motionFilteringExpression.coerceIn(0f,1f))))))
    }

    /** Brushes imported before ribbon and the tip order executed carry them only in the source
     * fields; copy them into the stored preset once, when the library loads. */
    fun repairTipSequence(source: ImportedBrush): ImportedBrush =
        repairBlend(repairImages(repairColorMixing(ImportedStrokeShaping.repairDynamics(repairTextureAndTips(repairTipOrder(repairDualTips(repairTextureCodes(source))))))))

    /** A smudge or blur brush saved before those had settings of their own gets the usual ones. */
    private fun repairBlend(source: ImportedBrush): ImportedBrush {
        if (source.toolBinding.role != BrushToolRole.SMUDGE) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson)?.takeIf { it.blend == null } ?: return source
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(blend = blendSettings(source))))
    }

    private fun blendSettings(source: ImportedBrush): BlendBrushSettings? = source.toolBinding.takeIf { it.role == BrushToolRole.SMUDGE }
        ?.let { BlendBrushSettings(blurs = it.blendMode == BlendToolMode.BLUR) }

    /**
     * A .sut brush read again from its kept file (parser 43) has its images in full size and no tip
     * image where the brush does not use one. Its saved settings take the new images in place of the
     * ones the old reader made, and the texture its own size on the page; images and values the user
     * picked stay.
     */
    private fun repairImages(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT || source.parserVersion < app.inkloom.importer.SutBrushParser.FULL_IMAGES_VERSION) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        fun old(path: String?): Boolean = path != null && OLD_SUT_IMAGE.containsMatchIn(path)
        fun paper(saved: TextureGrainSettings?, read: TextureGrainSettings?): TextureGrainSettings? =
            if (saved == null || !old(saved.assetPath)) saved
            else if (read == null) saved.copy(movement = 1f, ownSize = true)
            else saved.copy(assetPath = read.assetPath, movement = read.movement, ownSize = read.ownSize)
        val tips = preset.tipTexture?.takeIf { tip -> !tip.procedural && (tip.assetPaths.ifEmpty { listOfNotNull(tip.assetPath) }).all(::old) }
        val dualTips = preset.dual?.tipAssetPaths.orEmpty()
        val paperOld = old(preset.textureGrain?.assetPath) || old(preset.dual?.textureGrain?.assetPath)
        if (tips == null && !paperOld && dualTips.none(::old)) return source
        val read = fromDecodedSource(source)
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(
            tipTexture = if (tips == null) preset.tipTexture else read.tipTexture?.takeIf { !it.procedural }
                ?.let { tips.copy(assetPath = it.assetPath, assetPaths = it.assetPaths) } ?: read.tipTexture,
            textureGrain = paper(preset.textureGrain, read.textureGrain),
            dual = preset.dual?.let { dual -> dual.copy(
                tipAssetPaths = if (dualTips.isNotEmpty() && dualTips.all(::old)) read.dual?.tipAssetPaths ?: dualTips else dualTips,
                textureGrain = paper(dual.textureGrain, read.dual?.textureGrain)) },
        )))
    }

    /** The names the .sut reader gave its images before they were read in full size. */
    private val OLD_SUT_IMAGE = Regex("-sut-v([0-9]|[1-3][0-9]|4[0-2])-[a-z0-9-]+\\.png$")

    /** Color mixing from a .sut brush record: mode, Amount and Density of paint, Color stretch, mixing mode, blur. */
    fun sutWetMix(source: ImportedBrush): WetMixSettings = WetMixSettings(
        dilution = 0f, charge = 1f, attack = 1f, pull = 0f,
        mixMode = app.inkloom.document.ColorMixMode.normalize(source.colorMixMode),
        amountOfPaint = source.colorMix.coerceIn(0f, 1f),
        densityOfPaint = source.paintMix.coerceIn(0f, 1f),
        colorStretch = source.colorStretch.coerceIn(0f, 1f),
        perceptual = source.pigmentMixingMode == app.inkloom.document.PigmentMixingMode.PERCEPTUAL,
        brightnessCorrection = app.inkloom.document.BrightnessCorrection.normalize(source.brightnessCorrection),
        blurAutomatic = source.colorMixBlurAutomatic,
        blurPixels = source.colorMixBlur.coerceIn(0f, 400f),
        amountPressureMinimum = source.colorMixPressureMinimum.coerceIn(0f, 1f).takeIf { source.colorMixPressureEnabled },
        densityPressureMinimum = source.paintMixPressureMinimum.coerceIn(0f, 1f).takeIf { source.paintMixPressureEnabled },
        amountPressureCurve = source.colorMixPressureCurve, densityPressureCurve = source.paintMixPressureCurve,
    )

    /**
     * .sut mixing brushes imported when their mixing ran as Procreate's four values get the .sut
     * Color mixing once; the marker keeps later Brush Studio edits.
     */
    private fun repairColorMixing(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT || !source.watercolor) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        val wet = preset.wetMix ?: return source
        if (app.inkloom.document.LegacyKeys.option(preset.engineOptions.values, COLOR_MIX_REPAIR_KEY) != null || wet.mixMode != null) return source
        val repaired = preset.copy(wetMix = sutWetMix(source),
            engineOptions = preset.engineOptions.copy(values = preset.engineOptions.values + (COLOR_MIX_REPAIR_KEY to "1")))
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(repaired))
    }

    private const val COLOR_MIX_REPAIR_KEY = "repair.colorMix"

    /**
     * Brushes imported before texture mode, Apply by each plot, tip flips and Darken were kept get
     * them from their .sut values once; the marker stops later edits from being put back.
     */
    private fun repairTextureAndTips(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        if (app.inkloom.document.LegacyKeys.option(preset.engineOptions.values, TEXTURE_REPAIR_KEY) != null) return source
        val repaired = preset.copy(
            textureGrain = preset.textureGrain?.copy(mode = textureMode(source.grainCompositeMode), perPlot = source.grainApplyPerPlot),
            tipTexture = preset.tipTexture?.takeIf { !it.procedural }?.copy(flipHorizontal = tipFlip(source.tipFlipHorizontalMode),
                flipVertical = tipFlip(source.tipFlipVerticalMode), darken = source.blendTipsWithDarken) ?: preset.tipTexture,
            engineOptions = preset.engineOptions.copy(values = preset.engineOptions.values + (TEXTURE_REPAIR_KEY to "1")),
        )
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(repaired))
    }

    private const val TEXTURE_REPAIR_KEY = "repair.textureAndTips"

    /** .sut dual brushes imported before the dual tip kept its flips, Darken and order get them once. */
    private fun repairDualTips(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT || !source.dualBrush) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        val dual = preset.dual ?: return source
        if (app.inkloom.document.LegacyKeys.option(preset.engineOptions.values, DUAL_TIPS_REPAIR_KEY) != null) return source
        val repaired = preset.copy(
            dual = dual.copy(flipHorizontal = tipFlip(source.dualTipFlipHorizontalMode), flipVertical = tipFlip(source.dualTipFlipVerticalMode),
                darken = source.dualBlendTipsWithDarken, tipOrder = TipOrder.fromSut(source.dualTipSequenceMode)),
            engineOptions = preset.engineOptions.copy(values = preset.engineOptions.values + (DUAL_TIPS_REPAIR_KEY to "1")),
        )
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(repaired))
    }

    private const val DUAL_TIPS_REPAIR_KEY = "repair.dualTips"

    private fun repairTipOrder(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT || (!source.ribbon && source.tipSequenceMode == 0)) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        val stamp = preset.stamp ?: return source
        val order = TipOrder.fromSut(source.tipSequenceMode)
        if (stamp.ribbon == source.ribbon && stamp.tipOrder == order) return source
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(stamp = stamp.copy(ribbon = source.ribbon, tipOrder = order))))
    }

    /** Tip flip codes: 0 off, 1 flip, 2 random, 3 on reversed strokes. */
    private fun tipFlip(code: Int): TipFlip = when (code) {
        0 -> TipFlip.OFF
        2 -> TipFlip.RANDOM
        3 -> TipFlip.REVERSED
        else -> TipFlip.ON
    }

    /** A .sut texture mode (the file's own code); codes .sut does not list keep Multiply. */
    private fun textureMode(code: Int): Int =
        if (app.inkloom.document.TextureComposite.isDocumented(code)) code else app.inkloom.document.TextureComposite.MULTIPLY

    /** What the importer saved for a .sut texture code before the .sut codes: 1–9 as read, else 2. */
    private fun oldImportedMode(code: Int): Int = if (code in 1..9) code else 2

    /**
     * A .sut brush saved before the .sut texture codes, whose mode is still what the importer put
     * there, takes the mode its stored code stands for (the pencils' Subtract was drawn as
     * Multiply). A mode changed in Brush Studio keeps its look.
     */
    private fun repairTextureCodes(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        fun fixed(grain: TextureGrainSettings?, code: Int, oldDefault: Boolean): TextureGrainSettings? =
            grain?.takeIf { it.legacyMode != null && it.legacyMode == (if (oldDefault) 2 else oldImportedMode(code)) }?.copy(mode = textureMode(code)) ?: grain
        val main = fixed(preset.textureGrain, source.grainCompositeMode, oldDefault = false)
        // The dual texture's mode was not read before: it was always Multiply.
        val dual = preset.dual?.let { it.copy(textureGrain = fixed(it.textureGrain, source.dualGrainCompositeMode, oldDefault = true)) }
        if (main == preset.textureGrain && dual == preset.dual) return source
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(textureGrain = main, dual = dual)))
    }

    fun requirePreset(record: ImportedBrush): BrushPresetV5 =
        BrushPresetV5Codec.decodeOrNull(record.v5PresetJson)
            ?: error("This brush was created by an unsupported legacy Inkloom engine.")

    /** Persists the V5 truth and updates library display fields; render code reads only the V5 payload. */
    fun writePreset(base: ImportedBrush, preset: BrushPresetV5, format: BrushFormat = base.format): ImportedBrush {
        require(preset.schemaVersion == 5)
        val family = preset.identity.family
        return base.copy(
            id = preset.identity.id,
            name = preset.identity.name,
            format = format,
            derivedFromFactoryId = base.derivedFromFactoryId
                ?: base.id.takeIf { base.format == BrushFormat.SYSTEM && preset.identity.id != base.id },
            toolBinding = when {
                preset.output == BrushOutput.ERASE -> BrushToolBinding(BrushToolRole.ERASE)
                base.toolBinding.role == BrushToolRole.ERASE -> BrushToolBinding()
                else -> base.toolBinding
            },
            compatibility = if (base.compatibility == Compatibility.FAILED) Compatibility.FAILED else base.compatibility,
            defaultSize = preset.tip.size,
            defaultOpacity = preset.deposition.opacity,
            flow = preset.deposition.flow,
            hardness = preset.tip.hardness,
            thickness = preset.tip.aspect,
            rotationDegrees = preset.tip.rotationDegrees,
            spacing = preset.spacing?.value ?: base.spacing,
            sizePressureEnabled = preset.dynamics.pressure.widthEnabled,
            sizePressureMinimum = preset.dynamics.pressure.widthMinimum,
            sizePressureCurve = preset.dynamics.pressure.widthCurve,
            opacityPressureEnabled = preset.dynamics.pressure.depositionEnabled,
            opacityPressureMinimum = preset.dynamics.pressure.depositionMinimum,
            opacityPressureCurve = preset.dynamics.pressure.depositionCurve,
            flowPressureEnabled = preset.dynamics.pressure.flowEnabled,
            flowPressureMinimum = preset.dynamics.pressure.flowMinimum,
            flowPressureCurve = preset.dynamics.pressure.flowCurve,
            graphite = if (family == BrushFamily.PENCIL) ImportedBrushGraphite(
                tiltWidth = preset.dynamics.tilt.widthMaximum.takeIf { preset.dynamics.tilt.widthEnabled } ?: 0f,
                tiltWidthStart = preset.dynamics.tilt.widthStart,
                tiltGrain = preset.dynamics.tilt.grainMaximum.takeIf { preset.dynamics.tilt.grainEnabled } ?: 0f,
                tiltGrainStart = preset.dynamics.tilt.grainStart,
                paperGrainEnabled = preset.paperGrain != null,
                paperGrainScale = preset.paperGrain?.scale ?: 100f,
                paperGrainDensity = preset.paperGrain?.density ?: .5f,
                paperGrainStrength = preset.paperGrain?.strength ?: 1f,
            ) else base.graphite,
            tipPreviewPath = preset.tipTexture?.assetPaths?.firstOrNull() ?: preset.tipTexture?.assetPath,
            tipPreviewPaths = preset.tipTexture?.let { it.assetPaths.ifEmpty { listOfNotNull(it.assetPath) } }.orEmpty(),
            grainPreviewPath = preset.textureGrain?.assetPath,
            dualTipPreviewPaths = preset.dual?.tipAssetPaths.orEmpty(),
            dualGrain = base.dualGrain.copy(previewPath = preset.dual?.textureGrain?.assetPath),
            renderBrushId = preset.identity.renderBrushId,
            renderSeed = preset.renderSeed,
            v5PresetJson = BrushPresetV5Codec.encode(preset),
        )
    }

    fun fromDecodedSource(source: ImportedBrush): BrushPresetV5 = withStampedRoundTip(decodedPreset(source)).copy(blend = blendSettings(source))

    /**
     * A round pen with no tip image runs as a ribbon, which has no dabs to texture, turn or
     * scatter. One whose source asks for those is stamped with a round tip of its own hardness.
     */
    private fun withStampedRoundTip(preset: BrushPresetV5): BrushPresetV5 {
        if (preset.tipTexture != null) return preset
        val program = runCatching { CompiledBrushProgramV5.compile(preset) }.getOrNull() ?: return preset
        val unsupported = BrushExecutionCapabilityResolver.resolve(program) as? BrushExecutionCapabilityResolution.Unsupported ?: return preset
        if (!ROUND_TIP_REASONS.containsAll(unsupported.reasons)) return preset
        return preset.copy(tipTexture = TipTextureSettings(procedural = true, proceduralKind = ProceduralTipKind.ROUND, toothStrength = preset.tip.hardness))
    }

    private val ROUND_TIP_REASONS = setOf(
        BrushExecutionCapabilityReason.TEXTURE_GRAIN_REQUIRES_STAMP_BACKEND,
        BrushExecutionCapabilityReason.STAMP_DYNAMICS_REQUIRE_STAMP_BACKEND,
    )

    private fun decodedPreset(source: ImportedBrush): BrushPresetV5 {
        val family = family(source)
        return BrushPresetV5(
            identity = PresetIdentity(
                id = source.id,
                name = source.name,
                version = source.parserVersion.coerceAtLeast(1),
                family = family,
                renderBrushId = source.renderBrushId ?: source.id,
            ),
            renderSeed = source.renderSeed ?: (source.renderBrushId ?: source.id).hashCode(),
            output = if (source.toolBinding.role == BrushToolRole.ERASE) BrushOutput.ERASE else BrushOutput.PAINT,
            // A .sut converted now already has its texture mode and tip flips; nothing to repair later.
            engineOptions = if (source.format == BrushFormat.SUT) EngineOptions(mapOf(TEXTURE_REPAIR_KEY to "1",
                ImportedStrokeShaping.DYNAMICS_REPAIR_KEY to ImportedStrokeShaping.DYNAMICS_CURRENT)) else EngineOptions(),
            tip = TipSettings(source.defaultSize, source.thickness, source.rotationDegrees, source.hardness,
                thicknessVertical = source.format != BrushFormat.SUT || source.thicknessVertical,
                sizeOnScreen = source.sizeSyncViewScale.takeIf { source.format == BrushFormat.SUT }),
            deposition = DepositionSettings(source.defaultOpacity, source.flow),
            // A .sut keeps its gap even for a round pen: the ribbon's density builds up by it.
            spacing = if (family in setOf(BrushFamily.PENCIL, BrushFamily.AIRBRUSH, BrushFamily.DECORATION) ||
                source.tipPreviewPath != null || source.tipPreviewPaths.isNotEmpty() || source.continuousPlot || source.format == BrushFormat.SUT
            ) {
                SpacingSettings(SpacingMode.RELATIVE, BrushGap.ratio(source.spacingMode, source.spacing, source.hardness),
                    gap = if (source.format == BrushFormat.SUT) BrushGap.normalize(source.spacingMode) else BrushGap.FIXED)
            } else null,
            dynamics = DynamicsSettings(
                pressure = PressureMappings(
                    source.sizePressureEnabled,
                    source.sizePressureMinimum,
                    source.sizePressureCurve,
                    source.opacityPressureEnabled,
                    source.opacityPressureMinimum,
                    source.opacityPressureCurve,
                    source.flowPressureEnabled,
                    source.flowPressureMinimum,
                    source.flowPressureCurve,
                ),
                velocity = ImportedStrokeShaping.velocity(source),
                random = ImportedStrokeShaping.random(source),
                tilt = TiltMappings(
                    source.sizeSecondaryDynamics.tiltEnabled || source.graphiteTiltWidth > .0001f,
                    if (source.sizeSecondaryDynamics.tiltEnabled && source.format == BrushFormat.PROCREATE) {
                        // Procreate's Tilt Size is an influence around the authored base footprint,
                        // not permission for an upright stylus to collapse the entire dab to zero.
                        // Keep a bounded upright footprint while preserving the imported curve.
                        source.sizeSecondaryDynamics.tiltMinimum.coerceAtLeast(.2f)
                    } else if (source.sizeSecondaryDynamics.tiltEnabled) source.sizeSecondaryDynamics.tiltMinimum else 1f,
                    if (source.sizeSecondaryDynamics.tiltEnabled) source.sizeSecondaryDynamics.tiltStart else source.graphiteTiltWidthStart,
                    source.sizeSecondaryDynamics.tiltCurve,
                    source.graphiteTiltWidth,
                    source.graphiteTiltGrain > .0001f,
                    source.graphiteTiltGrainStart,
                    source.graphiteTiltGrain,
                    opacityEnabled = source.opacitySecondaryDynamics.tiltEnabled,
                    opacityMinimum = source.opacitySecondaryDynamics.tiltMinimum.coerceIn(0f, 1f),
                    flowEnabled = source.flowSecondaryDynamics.tiltEnabled,
                    flowMinimum = source.flowSecondaryDynamics.tiltMinimum.coerceIn(0f, 1f),
                    opacityCurve = source.opacitySecondaryDynamics.tiltCurve, flowCurve = source.flowSecondaryDynamics.tiltCurve,
                    neutralWithoutTilt = source.format == BrushFormat.SUT,
                    sizeMaximum = if (source.format == BrushFormat.SUT && source.sizeSecondaryDynamics.tiltEnabled)
                        source.sizeSecondaryDynamics.tiltMaximum.coerceIn(1f, 10f) else 1f,
                ),
            ),
            paperGrain = source.takeIf { family == BrushFamily.PENCIL && it.proceduralPaperGrainEnabled }?.let {
                PaperGrainSettings(it.proceduralPaperGrainScale, it.proceduralPaperGrainDensity, it.proceduralPaperGrainStrength)
            },
            textureGrain = source.grainPreviewPath?.takeIf {
                source.grainDensity > .0001f
            }?.let { path ->
                TextureGrainSettings(
                    assetPath = path,
                    density = source.grainDensity.coerceIn(0f, 1f),
                    scale = source.grainScale.coerceIn(1f, 4000f),
                    movement = if (source.format == BrushFormat.SUT) 1f else source.grainMovement.coerceIn(0f, 1f),
                    zoom = source.grainZoom.coerceIn(0f, 1f),
                    rotationDegrees = source.grainRotationDegrees,
                    brightness = source.grainBrightness,
                    contrast = source.grainContrast,
                    reversed = source.grainReversed,
                    emphasized = source.grainEmphasized,
                    offsetJitter = source.grainOffsetJitter,
                    mode = textureMode(source.grainCompositeMode),
                    perPlot = source.grainApplyPerPlot,
                    ownSize = source.format == BrushFormat.SUT,
                )
            },
            tipTexture = when {
                source.tipPreviewPaths.isNotEmpty() || source.tipPreviewPath != null -> TipTextureSettings(
                    procedural = false,
                    assetPath = source.tipPreviewPath,
                    assetPaths = source.tipPreviewPaths.ifEmpty { listOfNotNull(source.tipPreviewPath) },
                    toothStrength = source.hardness,
                    alphaThreshold = source.alphaThreshold.takeIf { source.alphaThresholdEnabled },
                    flipHorizontal = tipFlip(source.tipFlipHorizontalMode),
                    flipVertical = tipFlip(source.tipFlipVerticalMode),
                    darken = source.blendTipsWithDarken,
                    subColorFromWhite = source.format == BrushFormat.SUT,
                )
                family == BrushFamily.PENCIL -> TipTextureSettings(
                    procedural = true,
                    proceduralKind = ProceduralTipKind.GRAPHITE,
                    toothStrength = source.hardness,
                )
                else -> null
            },
            stroke = ImportedStrokeShaping.apply(source, StrokeSettings(
                motionFiltering = MotionFilteringSettings(source.motionFiltering.coerceIn(0f,1f), source.motionFilteringExpression.coerceIn(0f,1f)),
                smoothing = maxOf(
                    source.stabilization,
                    source.streamLine,
                    source.procreateStabilization,
                ).coerceIn(0f, 1f),
            )),
            stamp = source.takeIf {
                family in setOf(BrushFamily.PENCIL, BrushFamily.AIRBRUSH, BrushFamily.DECORATION) ||
                    it.tipPreviewPath != null || it.tipPreviewPaths.isNotEmpty() || it.continuousPlot || it.spray
            }?.let {
                StampSettings(
                    followStrokeDirection = it.followStrokeDirection,
                    followStylusOrientation = it.followStylusOrientation,
                    randomRotationDegrees = kotlin.math.abs(it.randomRotationDegrees),
                    particlesPerPlot = it.stampCount.coerceIn(1, 32),
                    continuousPlot = it.continuousPlot,
                    transferMode = if (source.format == BrushFormat.PROCREATE) {
                        source.procreateRenderingMode.toV5TransferMode()
                    } else DabTransferMode.UNIFORM_GLAZE,
                    lateralPathJitter = it.strokePathJitter.coerceIn(0f, 4f),
                    longitudinalPathJitter = it.strokePathLongitudinalJitter.coerceIn(0f, 4f),
                    horizontalRoundnessJitter = it.shapeRoundnessHorizontalJitter.coerceIn(0f, 1f),
                    verticalRoundnessJitter = it.shapeRoundnessVerticalJitter.coerceIn(0f, 1f),
                    directionRotationFactor = it.shapeTouchRotation.coerceIn(-1f, 1f),
                    strokeRotationJitterDegrees = kotlin.math.abs(it.strokeRotationJitterDegrees).coerceIn(0f, 180f),
                    particlesPerPlotJitter = it.stampCountJitter.coerceIn(0f, 1f),
                    tipOrder = if (source.format == BrushFormat.SUT) TipOrder.fromSut(it.tipSequenceMode) else TipOrder.RANDOM,
                    ribbon = source.format == BrushFormat.SUT && it.ribbon,
                    colorJitter = ImportedColorJitter.of(it),
                    spray = it.takeIf(ImportedBrush::spray)?.let { spray ->
                        SpraySettings(
                            particleSize = spray.sprayParticleSize.coerceAtLeast(.01f),
                            particleSizeUnit = spray.sprayParticleSizeUnit,
                            particleSizeTracksBrush = spray.sprayParticleSizeSyncBrushSize,
                            density = spray.sprayDensity.coerceAtLeast(.01f),
                            densityIsCount = source.format == BrushFormat.SUT,
                            bias = spray.sprayBias.coerceIn(-100f, 100f),
                            spread = spray.spraySpread.coerceAtLeast(0f),
                            particleRotationDegrees = spray.sprayParticleRotationDegrees,
                            followStrokeDirection = spray.sprayParticleFollowStrokeDirection,
                            followStylusOrientation = spray.sprayParticleFollowStylusOrientation,
                            randomRotationDegrees = kotlin.math.abs(spray.sprayParticleRandomRotationDegrees),
                            particleSizePressureEnabled = spray.sprayParticleSizePressureEnabled,
                            particleSizePressureMinimum = spray.sprayParticleSizePressureMinimum.coerceIn(0f, 1f),
                            densityPressureEnabled = spray.sprayDensityPressureEnabled,
                            densityPressureMinimum = spray.sprayDensityPressureMinimum.coerceIn(0f, 1f),
                            particleSizePressureCurve = spray.sprayParticleSizePressureCurve,
                            densityPressureCurve = spray.sprayDensityPressureCurve,
                        )
                    },
                )
            },
            wetMix = source.takeIf { family == BrushFamily.WET_PAINT }?.let {
                val authored = it.procreateWetMix
                if (!authored.isDisabled()) {
                    // Some real Procreate paint presets encode only wet accumulation/pull while
                    // their proprietary rendering mode supplies color transfer. V5 does not
                    // execute that rendering mode, so a zero required coefficient would create a
                    // misleading supported brush that can never deposit a pixel. Preserve every
                    // authored non-zero value and independently supply each coefficient required
                    // by V5 deposition when the source leaves that coefficient at zero.
                    WetMixSettings(
                        authored.dilution,
                        authored.charge.takeIf { value -> value > .0001f } ?: .15f,
                        authored.attack.takeIf { value -> value > .0001f } ?: .7f,
                        authored.pull,
                    )
                } else if (source.format == BrushFormat.SUT) sutWetMix(it) else WetMixSettings(
                    dilution = it.colorMix,
                    charge = it.paintMix.coerceAtLeast(.15f),
                    attack = .7f,
                    pull = it.colorMix,
                )
            },
            dual = source.takeIf { family != BrushFamily.WET_PAINT && it.dualBrush }?.let {
                require(it.dualTipPreviewPaths.isNotEmpty()) {
                    "Dual brush is enabled but its secondary tip asset is missing"
                }
                require(!it.dualApplyRgb) {
                    "Dual brush RGB compositing is not supported by Paint Engine V5"
                }
                DualBrushSettings(
                    tipAssetPaths = it.dualTipPreviewPaths,
                    sizeScale = it.dualSizeScale.coerceIn(.01f, 8f),
                    spacing = SpacingSettings(
                        SpacingMode.RELATIVE,
                        BrushGap.ratio(it.dualSpacingMode, it.dualSpacing, it.dualHardness),
                    ),
                    flow = it.dualFlow.coerceIn(0f, 1f),
                    hardness = it.dualHardness.coerceIn(0f, 1f),
                    aspect = it.dualThickness.coerceIn(.01f, 1f),
                    rotationDegrees = it.dualRotationDegrees,
                    followStrokeDirection = it.dualFollowStrokeDirection,
                    followStylusOrientation = it.dualFollowStylusOrientation,
                    randomRotationDegrees = kotlin.math.abs(it.dualRandomRotationDegrees),
                    compositeMode = dualCompositeMode(it.dualCompositeMode),
                    flipHorizontal = if (source.format == BrushFormat.SUT) tipFlip(it.dualTipFlipHorizontalMode) else TipFlip.OFF,
                    flipVertical = if (source.format == BrushFormat.SUT) tipFlip(it.dualTipFlipVerticalMode) else TipFlip.OFF,
                    darken = source.format == BrushFormat.SUT && it.dualBlendTipsWithDarken,
                    tipOrder = if (source.format == BrushFormat.SUT) TipOrder.fromSut(it.dualTipSequenceMode) else TipOrder.RANDOM,
                    textureGrain = it.dualGrainPreviewPath?.takeIf { _ -> it.dualGrainDensity > .0001f }?.let { path ->
                        TextureGrainSettings(
                            assetPath = path,
                            density = it.dualGrainDensity.coerceIn(0f, 1f),
                            scale = it.dualGrainScale.coerceIn(1f, 4000f),
                            movement = if (source.format == BrushFormat.SUT) 1f else it.dualGrainMovement.coerceIn(0f, 1f),
                            zoom = it.dualGrainZoom.coerceIn(0f, 1f),
                            rotationDegrees = it.dualGrainRotationDegrees,
                            brightness = it.dualGrainBrightness,
                            contrast = it.dualGrainContrast,
                            reversed = it.dualGrainReversed,
                            emphasized = it.dualGrainEmphasized,
                            offsetJitter = it.dualGrainOffsetJitter,
                            mode = if (source.format == BrushFormat.SUT) textureMode(it.dualGrainCompositeMode) else app.inkloom.document.TextureComposite.MULTIPLY,
                            perPlot = it.dualGrainApplyPerPlot,
                            ownSize = source.format == BrushFormat.SUT,
                        )
                    },
                    spray = it.takeIf(ImportedBrush::dualSpray)?.let { dualSpray ->
                        SpraySettings(
                            particleSize = dualSpray.dualSprayParticleSize.coerceAtLeast(.01f),
                            particleSizeUnit = dualSpray.dualSprayParticleSizeUnit,
                            particleSizeTracksBrush = dualSpray.dualSprayParticleSizeSyncBrushSize,
                            density = dualSpray.dualSprayDensity.coerceAtLeast(.01f),
                            densityIsCount = source.format == BrushFormat.SUT,
                            bias = dualSpray.dualSprayBias.coerceIn(-100f, 100f),
                            spread = dualSpray.dualSpraySpread.coerceAtLeast(0f),
                            particleRotationDegrees = dualSpray.dualSprayParticleRotationDegrees,
                            followStrokeDirection = dualSpray.dualSprayParticleFollowStrokeDirection,
                            followStylusOrientation = dualSpray.dualSprayParticleFollowStylusOrientation,
                            randomRotationDegrees = kotlin.math.abs(dualSpray.dualSprayParticleRandomRotationDegrees),
                        )
                    },
                )
            },
        )
    }

    private fun family(source: ImportedBrush): BrushFamily = when {
        // SUT retains paint density even when its explicit Color mixing switch is off.
        source.watercolor || (source.format != BrushFormat.SUT && source.paintMix > .0001f) -> BrushFamily.WET_PAINT
        source.spray || source.id.contains("airbrush", true) -> BrushFamily.AIRBRUSH
        source.id.startsWith("system-decoration-") || source.groupName.contains("decoration", true) -> BrushFamily.DECORATION
        source.proceduralPaperGrainEnabled || source.graphiteTiltWidth > .0001f || source.id.contains("pencil", true) -> BrushFamily.PENCIL
        else -> BrushFamily.INK
    }

    private fun ProcreateRenderingMode.toV5TransferMode(): DabTransferMode = when (this) {
        ProcreateRenderingMode.LIGHT_GLAZE -> DabTransferMode.LIGHT_GLAZE
        ProcreateRenderingMode.UNIFORM_GLAZE -> DabTransferMode.UNIFORM_GLAZE
        ProcreateRenderingMode.INTENSE_GLAZE -> DabTransferMode.INTENSE_GLAZE
        ProcreateRenderingMode.HEAVY_GLAZE -> DabTransferMode.HEAVY_GLAZE
        ProcreateRenderingMode.UNIFORM_BLENDING -> DabTransferMode.UNIFORM_BLENDING
        ProcreateRenderingMode.INTENSE_BLENDING -> DabTransferMode.INTENSE_BLENDING
    }

    private fun dualCompositeMode(code: Int): DualCompositeMode = when (code) {
        0, 1 -> DualCompositeMode.NORMAL
        2 -> DualCompositeMode.MULTIPLY
        3 -> DualCompositeMode.ADD_GLOW
        4 -> DualCompositeMode.SUBTRACT
        5 -> DualCompositeMode.DARKEN
        6 -> DualCompositeMode.LIGHTEN
        7 -> DualCompositeMode.SCREEN
        8 -> DualCompositeMode.OVERLAY
        9 -> DualCompositeMode.COLOR_DODGE
        10 -> DualCompositeMode.COLOR_BURN
        11 -> DualCompositeMode.LINEAR_BURN
        12 -> DualCompositeMode.HARD_MIX
        13 -> DualCompositeMode.HEIGHT_LINEAR
        else -> error("Unsupported dual brush composite mode $code")
    }
}
