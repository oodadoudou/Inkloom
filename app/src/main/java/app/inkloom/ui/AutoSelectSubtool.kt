package app.inkloom.ui

import androidx.compose.ui.graphics.vector.ImageVector
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** CSP's Auto select sub tools: the magic wand referring to the editing layer, to other layers, or to the reference layers. */
internal enum class AutoSelectSubtool(val key: String, val target: ReferenceTarget, val icon: ImageVector) {
    EDITING_LAYER("MAGIC_WAND", ReferenceTarget.ACTIVE_LAYER, InkloomIcons.MagicWand),
    OTHER_LAYERS("AUTO_SELECT_OTHER_LAYERS", ReferenceTarget.ALL_VISIBLE, InkloomIcons.Layers),
    REFERENCE_LAYER("AUTO_SELECT_REFERENCE_LAYER", ReferenceTarget.REFERENCE_LAYERS, InkloomIcons.Bulb);

    fun label(language: UiLanguage): String = when (this) {
        EDITING_LAYER -> language.text("Refer editing layer only", "仅参照编辑图层")
        OTHER_LAYERS -> language.text("Refer other layers", "参照其他图层")
        REFERENCE_LAYER -> language.text("For reference layer", "参照图层用")
    }

    companion object {
        /** The sub tool a Refer to choice belongs to: selected or folder layers count as other layers. */
        fun of(target: ReferenceTarget): AutoSelectSubtool = when (target) {
            ReferenceTarget.ACTIVE_LAYER -> EDITING_LAYER
            ReferenceTarget.REFERENCE_LAYERS -> REFERENCE_LAYER
            else -> OTHER_LAYERS
        }
    }
}
