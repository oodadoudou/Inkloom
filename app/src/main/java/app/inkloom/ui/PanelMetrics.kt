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
    /** The colour wheel opens as the HLS triangle unless the user chose otherwise. */
    val wheelTriangle: Boolean,
) {
    /** Sizes every palette shares in both sets. */
    companion object {
        /** A brush tile and a page tag. */
        val BrushTileHeight = 48.dp
        val BrushPageTagHeight = 26.dp
        /** The colour stack's palette toggles above the wheel. */
        val ColorToggleRowHeight = 26.dp
        val ColorToggleWidth = 32.dp
        val ColorToggleHeight = 24.dp
        /** A view bar button, and an edge step button's width. */
        val BarButton = 32.dp
        val EdgeStepWidth = 26.dp
        /** Below this width the colour wheel puts its values on their own line. */
        val NarrowWheelWidth = 250.dp

        val Roomy = PanelMetrics(
            compact = false, rowHeight = 32.dp, rowGap = 6.dp,
            sizeTile = 46.dp, sizeTileGap = 4.dp, sizeTilePadding = 6.dp, sizeDotArea = 24.dp, sizeLabel = 10.sp,
            layerThumbnailLimit = null, layerEyeWidth = 30.dp, layerIndent = 4.dp, layerIndentPerDepth = 16.dp, layerNameGap = 7.dp,
            layerMenuWidth = 32.dp, layerSelectColumn = true, wheelTriangle = true,
        )
        /** Five size tiles fit across a 190 dp column; a 160 dp layer column keeps room for the name. */
        val Dense = PanelMetrics(
            compact = true, rowHeight = 28.dp, rowGap = 2.dp,
            sizeTile = 34.dp, sizeTileGap = 2.dp, sizeTilePadding = 3.dp, sizeDotArea = 18.dp, sizeLabel = 9.sp,
            layerThumbnailLimit = 32.dp, layerEyeWidth = 24.dp, layerIndent = 2.dp, layerIndentPerDepth = 10.dp, layerNameGap = 4.dp,
            layerMenuWidth = 22.dp, layerSelectColumn = false, wheelTriangle = false,
        )
    }
}

/**
 * True inside the palettes of a compact workspace; it picks [PanelMetrics.Dense]. Dialogs keep
 * the roomy sizes.
 */
internal val LocalCompactPanels = staticCompositionLocalOf { false }

/** The sizes for the palette being drawn. */
internal val panelMetrics: PanelMetrics
    @Composable @ReadOnlyComposable get() = if (LocalCompactPanels.current) PanelMetrics.Dense else PanelMetrics.Roomy
