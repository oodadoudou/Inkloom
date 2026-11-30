package app.inkloom.document

/**
 * Before special rulers lived on layers there was one special ruler and one perspective guide,
 * held app-wide or in a layer's drawing guide. They move onto layers as rulers once.
 */
object LegacyRulerMigration {
    /** Every layer's drawing-guide special ruler and perspective guide moved into its rulers. */
    fun document(document: InkDocument): InkDocument {
        if (document.pages.none { page -> page.layers.any { it.drawingGuide?.hasLegacyRulers() == true } }) return document
        return document.copy(pages = document.pages.map { page -> page.copy(layers = page.layers.map(::layer)) })
    }

    fun layer(layer: InkLayer): InkLayer {
        val guide = layer.drawingGuide?.takeIf { it.hasLegacyRulers() } ?: return layer
        val special = SpecialRulerState(
            mode = SpecialRulerMode.entries.firstOrNull { it.name == guide.specialRulerMode } ?: SpecialRulerMode.NONE,
            assisted = guide.specialRulerAssisted, centerX = guide.specialRulerCenterX, centerY = guide.specialRulerCenterY,
            angleDegrees = guide.specialRulerAngleDegrees, spacing = guide.specialRulerSpacing, curve = SpecialCurveRulers.unflatten(guide.specialRulerCurve),
        )
        val perspective = PerspectiveGuideState(
            mode = PerspectiveGuideMode.entries.firstOrNull { it.name == guide.perspectiveMode } ?: PerspectiveGuideMode.NONE,
            assisted = guide.perspectiveAssisted,
            points = listOf(PerspectiveGuidePoint(guide.perspectivePoint1X, guide.perspectivePoint1Y), PerspectiveGuidePoint(guide.perspectivePoint2X, guide.perspectivePoint2Y),
                PerspectiveGuidePoint(guide.perspectivePoint3X, guide.perspectivePoint3Y)),
        )
        return layer.copy(rulers = moved(layer.rulers, special, perspective),
            drawingGuide = guide.copy(specialRulerMode = SpecialRulerMode.NONE.name, specialRulerEditing = false,
                perspectiveMode = PerspectiveGuideMode.NONE.name, perspectiveEditing = false))
    }

    /**
     * [rulers] with the old [special] ruler and [perspective] guide added: the special ruler as one
     * more special ruler (snapping only if it was the only one), the guide as the perspective ruler
     * unless the layer already has one.
     */
    fun moved(rulers: LayerRulers?, special: SpecialRulerState, perspective: PerspectiveGuideState): LayerRulers? {
        var next = rulers ?: LayerRulers()
        if (special.mode != SpecialRulerMode.NONE) {
            val snaps = special.assisted && next.specials.none { it.snap }
            next = next.copy(specials = next.specials + SpecialRuler(mode = special.mode, snap = snaps).placed(special.normalized()), visible = true)
        }
        val points = perspective.normalized().activePoints()
        if (points.isNotEmpty() && next.perspective == null) next = next.copy(visible = true, perspective = PerspectiveRuler(
            points.flatMap { listOf(it.x, it.y) }, snap = List(points.size) { perspective.assisted }))
        return next.takeUnless { it.isEmpty } ?: rulers
    }

    private fun LayerDrawingGuide.hasLegacyRulers() =
        specialRulerMode != SpecialRulerMode.NONE.name || perspectiveMode != PerspectiveGuideMode.NONE.name
}
