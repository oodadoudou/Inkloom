package app.inkloom.ui

import app.inkloom.document.DocumentKind
import app.inkloom.document.DocumentKinds
import app.inkloom.settings.UiLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

/** CSP names a new canvas's first layer "Layer 1"; Inkloom's numbered names show in the interface language. */
class LayerDisplayNameTest {
    @Test
    fun layerNamesShowInTheInterfaceLanguage() {
        assertEquals("图层 1", LayerDisplayName.of("Layer 1", UiLanguage.SIMPLIFIED_CHINESE))
        assertEquals("文件夹 12", LayerDisplayName.of("Folder 12", UiLanguage.SIMPLIFIED_CHINESE))
        assertEquals("Layer 1", LayerDisplayName.of("Layer 1", UiLanguage.ENGLISH))
        assertEquals("Layer one", LayerDisplayName.of("Layer one", UiLanguage.SIMPLIFIED_CHINESE))
        assertEquals("Notes", LayerDisplayName.of("Notes", UiLanguage.SIMPLIFIED_CHINESE))
    }

    @Test
    fun aNewPageStartsOnLayer1() {
        assertEquals("Layer 1", DocumentKinds.picture("A", DocumentKind.CANVAS, 64, 64, 0xFFFFFFFF).pages.single().layers.last().name)
    }
}
