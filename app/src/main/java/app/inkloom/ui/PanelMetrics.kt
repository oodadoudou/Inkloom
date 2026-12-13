package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The sizes of the painting palettes, in one place: the roomy set, and the dense set a compact
 * workspace uses so its narrow columns show a brush's everyday settings without scrolling. Every
 * palette reads its sizes here ([panelMetrics]); the same palette serves every kind of document.
 */
@Immutable
internal data class PanelMetrics(
    /** Whether these are the dense sizes; palettes that also change what they show read it. */
    val compact: Boolean,
    /** One setting row, and the gap between rows. */
    val rowHeight: Dp,
    val rowGap: Dp,
    /** The brush settings' header (stroke preview, name, lock, reset, all settings). */
    val settingsHeader: Dp,
    /** The padding around a palette's rows, across and down. */
    val panelPadding: Dp,
    val panelPaddingVertical: Dp,
    /** A toolbox button, and the gap that ends a group of tools. */
    val toolButton: Dp,
    val toolGroupGap: Dp,
    /** Brush size palette: a tile, the gap and padding around tiles, the dot's area and the label. */
    val sizeTile: Dp,
    val sizeTileGap: Dp,
    val sizeTilePadding: Dp,
    val sizeDotArea: Dp,
    val sizeLabel: TextUnit,
    /** Layer rows: the largest thumbnail (null: the density decides), the eye column, indent, gaps and menu button. */
    val layerThumbnailLimit: Dp?,
    val layerEyeWidth: Dp,
    val layerIndent: Dp,
    val layerIndentPerDepth: Dp,
    val layerNameGap: Dp,
    val layerMenuWidth: Dp,
    /** The selection checkbox column; a compact row selects by swiping instead. */
    val layerSelectColumn: Boolean,
    /** The tallest layer row (null: the row density decides). */
    val layerRowLimit: Dp?,
    /** The layer palette's blend mode and opacity row. */
    val layerBarRow: Dp,
    /**
     * The layer switches as labelled rows (clip, lock transparent pixels, selection source) and
     * the commands on two rows, as a narrow column needs; otherwise one row of icons each.
     */
    val layerSwitchRows: Boolean,
    /** The colour wheel opens as the HLS triangle unless the user chose otherwise. */
    val wheelTriangle: Boolean,
) {
    /** Sizes every palette shares in both sets. */
    companion object {
        /** A brush tile and a page tag. */
        val BrushTileHeight = 48.dp
        /** The narrowest a brush tile gets: a wider panel fits more tiles in a row. */
        val BrushTileMinWidth = 64.dp
        val BrushPageTagHeight = 26.dp
        /** The colour stack's palette toggles above the wheel. */
        val ColorToggleRowHeight = 26.dp
        val ColorToggleWidth = 32.dp
        val ColorToggleHeight = 24.dp
        /** The colour palette's padding, its colour chip row under the wheel, and its colour history row. */
        val ColorPanelPadding = 6.dp
        val ColorChipRowHeight = 38.dp
        val ColorHistoryRowHeight = 32.dp
        /** A compact colour palette with its wheel folded: switches, chips and history only. */
        val FoldedColorPanelHeight = ColorToggleRowHeight + ColorPanelPadding * 2 + ColorChipRowHeight + ColorHistoryRowHeight
        /** The intermediate colour bar and the end colour swatch at each side: as tall as its palette, within these. */
        val IntermediateBarHeight = 28.dp
        val IntermediateBarMaxHeight = 56.dp
        /** The colour scratch pad's row of tools under it, and one tool in the row. */
        val ScratchToolRowHeight = 30.dp
        val ScratchToolSize = 28.dp
        /** A view bar button, and an edge step button's width. */
        val BarButton = 32.dp
        /** The editor's menu bar: thin like the reference bar, tall enough for a pen tip to land on a title. */
        val MenuBarHeight = 30.dp
        /** The size bar's multiplier button (×0.1 … ×50) in the compact brush settings. */
        val SizeScaleButton = 30.dp
        val EdgeStepWidth = 22.dp
        /**
         * A compact layer row: the 32 dp thumbnail with 6 dp above and below, room for the name over
         * the blend mode and opacity. On a MovinkPad (2880 × 1800 at 320 dpi) that is 88 px, about
         * 9 mm, so a pen lands on a row without touching its neighbours.
         */
        val CompactLayerRow = 44.dp
        /** One labelled layer switch (clip, lock transparent pixels, selection source). */
        val LayerSwitchRowHeight = 24.dp
        /** Below this width the colour wheel puts its values on their own line. */
        val NarrowWheelWidth = 250.dp

        val Roomy = PanelMetrics(
            compact = false, rowHeight = 32.dp, rowGap = 6.dp, settingsHeader = 40.dp, panelPadding = 12.dp, panelPaddingVertical = 8.dp,
            toolButton = 32.dp, toolGroupGap = 2.dp,
            sizeTile = 46.dp, sizeTileGap = 4.dp, sizeTilePadding = 6.dp, sizeDotArea = 24.dp, sizeLabel = 10.sp,
            layerThumbnailLimit = null, layerEyeWidth = 30.dp, layerIndent = 4.dp, layerIndentPerDepth = 16.dp, layerNameGap = 7.dp,
            layerMenuWidth = 32.dp, layerSelectColumn = true, layerRowLimit = null, layerBarRow = 44.dp, layerSwitchRows = false,
            wheelTriangle = true,
        )
        /**
         * Five size tiles fit across a 190 dp column; a 160 dp layer column keeps room for the name.
         * The brush settings' everyday rows ([BrushSettingsRows]) fit the two-column layout's
         * settings on a 14" pen display.
         */
        val Dense = PanelMetrics(
            compact = true, rowHeight = 24.dp, rowGap = 2.dp, settingsHeader = 30.dp, panelPadding = 4.dp, panelPaddingVertical = 2.dp,
            toolButton = 28.dp, toolGroupGap = .5.dp,
            sizeTile = 34.dp, sizeTileGap = 2.dp, sizeTilePadding = 3.dp, sizeDotArea = 18.dp, sizeLabel = 9.sp,
            layerThumbnailLimit = 32.dp, layerEyeWidth = 24.dp, layerIndent = 2.dp, layerIndentPerDepth = 10.dp, layerNameGap = 4.dp,
            layerMenuWidth = 22.dp, layerSelectColumn = false, layerRowLimit = CompactLayerRow, layerBarRow = 30.dp, layerSwitchRows = true,
            wheelTriangle = false,
        )
    }

    /**
     * The height the brush settings need to show [rows] rows without scrolling, dp: the palette's
     * grip, its padding, the header and the rows.
     */
    fun settingsHeight(rows: Int, grip: Float): Float =
        grip + 1f + panelPaddingVertical.value * 2f + settingsHeader.value + rows * (rowHeight.value + rowGap.value)
}

/**
 * The rows a compact column shows for a paint-blend brush, in order: the mode and edge, size,
 * minimum size, opacity, minimum opacity, anti-aliasing, blending, water, colour stretch, keep
 * opacity and blur pressure. The two-column layout leaves room for all of them.
 */
internal const val BrushSettingsRows = 11

/**
 * True inside the palettes of a compact workspace; it picks [PanelMetrics.Dense]. Dialogs keep
 * the roomy sizes.
 */
internal val LocalCompactPanels = staticCompositionLocalOf { false }

/** The sizes for the palette being drawn. */
internal val panelMetrics: PanelMetrics
    @Composable @ReadOnlyComposable get() = if (LocalCompactPanels.current) PanelMetrics.Dense else PanelMetrics.Roomy
