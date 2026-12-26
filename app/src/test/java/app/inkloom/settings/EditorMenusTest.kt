package app.inkloom.settings

import app.inkloom.document.DocumentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorMenusTest {
    private val notebook = EditorMenus.menus(EditorMenus.Context(DocumentKind.NOTEBOOK))
    private val canvas = EditorMenus.menus(EditorMenus.Context(DocumentKind.CANVAS))
    private val comic = EditorMenus.menus(EditorMenus.Context(DocumentKind.NOTEBOOK, comic = true))
    private val all = listOf(notebook, canvas, comic, EditorMenus.menus(EditorMenus.Context(DocumentKind.PIXEL)))

    private fun List<EditorMenu>.menu(chinese: String) = first { it.chinese == chinese }
    private fun List<EditorMenu>.commandIds() = flatMap { it.entries }.filterIsInstance<MenuEntry.Command>().map { it.id }

    @Test fun menusFollowTheReferenceOrder() {
        assertEquals(listOf("文件", "编辑", "图像", "图层", "选择", "尺子", "滤镜", "视图", "窗口", "其他"), notebook.map { it.chinese })
        assertEquals(listOf("文件", "编辑", "图像", "图层", "选择", "尺子", "滤镜", "视图", "动画", "窗口", "其他"), canvas.map { it.chinese })
    }

    @Test fun everyCommandIsARegisteredCatalogCommand() {
        all.forEach { menus -> menus.commandIds().forEach { assertNotNull("unknown command $it", CommandCatalog.find(it)) } }
    }

    @Test fun noMenuRepeatsAnItem() {
        all.flatten().forEach { menu ->
            val items = menu.entries.filter { it != MenuEntry.Separator }
            assertEquals("repeated item in ${menu.english}", items.size, items.toSet().size)
        }
    }

    @Test fun settingsAndSystemEntriesAreOneStepFromTheBar() {
        all.forEach { menus ->
            val other = menus.menu("其他").entries
            listOf(MenuHostAction.PREFERENCES, MenuHostAction.GESTURES, MenuHostAction.PEN_PRESSURE, MenuHostAction.BRUSH_PRESSURE,
                MenuHostAction.SHORTCUTS, MenuHostAction.BACKUP, MenuHostAction.ABOUT).forEach { assertTrue("$it", MenuEntry.Host(it) in other) }
            assertTrue(MenuEntry.Command(CommandCatalog.MODIFIER_KEY_SETTINGS) in other)
            val window = menus.menu("窗口").entries
            assertTrue(MenuEntry.Panel(EditorPanel.LAYERS) in window)
            assertTrue(MenuEntry.Workspace(BuiltInWorkspace.TWO_COLUMN) in window)
            assertTrue(MenuEntry.Host(MenuHostAction.SAVE_LAYOUT) in window)
            assertTrue(MenuEntry.Command(CommandCatalog.CANVAS_SIZE) in menus.menu("图像").entries)
            assertTrue(MenuEntry.Command(CommandCatalog.CANVAS_FRAME) in menus.menu("图像").entries)
            assertTrue(MenuEntry.Command(CommandCatalog.IMAGE_FILTER) in menus.menu("滤镜").entries)
            assertTrue(MenuEntry.Command(CommandCatalog.FEATHER_SELECTION) in menus.menu("选择").entries)
        }
    }

    @Test fun documentKindDecidesWhatShows() {
        assertTrue(MenuEntry.Panel(EditorPanel.PAGES) in notebook.menu("窗口").entries)
        assertFalse(MenuEntry.Panel(EditorPanel.PAGES) in canvas.menu("窗口").entries)
        assertTrue(CommandCatalog.EXPORT_PAGES in notebook.commandIds())
        assertFalse(CommandCatalog.EXPORT_PAGES in canvas.commandIds())
        assertTrue(CommandCatalog.CROP_MARKS in comic.commandIds())
        assertFalse(CommandCatalog.CROP_MARKS in notebook.commandIds())
        assertTrue(CommandCatalog.EDITING_CEL_ONLY in canvas.commandIds())
        assertFalse(CommandCatalog.EDITING_CEL_ONLY in notebook.commandIds())
    }
}
