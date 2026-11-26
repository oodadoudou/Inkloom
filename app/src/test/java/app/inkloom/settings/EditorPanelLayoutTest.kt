package app.inkloom.settings

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class EditorPanelLayoutTest {
    private val rect = PanelRect(200f,100f,360f,400f)
    private val initial = EditorPanelLayout(open=EditorPanel.entries.toSet())
    private fun valid(layout: EditorPanelLayout) {
        val all=EditorPanelLayouts.members(layout.dock)+layout.floating.flatMap { EditorPanelLayouts.members(it.node) }
        assertEquals(EditorPanel.entries.toSet(),all.toSet()); assertEquals(EditorPanel.entries.size,all.size)
        assertTrue(EditorPanelLayouts.containsCanvas(layout.dock))
        assertFalse(layout.floating.any { EditorPanelLayouts.containsCanvas(it.node) })
    }
    @Test fun detachCombineCloseRestoreAndSerializePreserveEveryPanel() {
        val docked=EditorPanelLayouts.move(initial,"layers",null,PanelDropTarget("canvas",PanelEdge.RIGHT),rect)
        valid(docked)
        val combined=EditorPanelLayouts.move(docked,BrushPanelPairing.LIST_ID,EditorPanel.BRUSHES,PanelDropTarget("layers",PanelEdge.TAB),rect)
        valid(combined)
        assertEquals(listOf(EditorPanel.BRUSHES,EditorPanel.LAYERS),(EditorPanelLayouts.node(combined,"layers") as PanelNode.Tabs).panels)
        val hidden=combined.copy(open=combined.open-setOf(EditorPanel.LAYERS,EditorPanel.BRUSHES))
        assertEquals(1000f,EditorPanelLayouts.slots(hidden,1000f,800f).first { it.node is PanelNode.Canvas }.rect.width)
        val restored=Json.decodeFromString(EditorPanelLayout.serializer(),Json.encodeToString(EditorPanelLayout.serializer(),combined))
        assertEquals(combined,restored)
        val detached=EditorPanelLayouts.move(restored,"layers",EditorPanel.BRUSHES,null,rect)
        valid(detached); assertEquals(rect,detached.floating.last().rect)
    }
    @Test fun titleReorderAndFloatingStackCannotLoseOrDuplicatePanels() {
        val colorTabs=(EditorPanelLayouts.node(initial,"colors") as PanelNode.Tabs).panels.size
        val reordered=EditorPanelLayouts.move(initial,"colors",EditorPanel.WHEEL,PanelDropTarget("colors",PanelEdge.TAB,colorTabs-1),rect)
        assertEquals(EditorPanel.WHEEL,(EditorPanelLayouts.node(reordered,"colors") as PanelNode.Tabs).panels.last())
        val stacked=EditorPanelLayouts.move(reordered,"layers",null,PanelDropTarget("colors",PanelEdge.BOTTOM),rect)
        valid(stacked)
        val root=stacked.floating.first { EditorPanel.LAYERS in EditorPanelLayouts.members(it.node) }
        assertEquals(stacked,EditorPanelLayouts.move(stacked,root.node.id,null,PanelDropTarget("colors",PanelEdge.TAB),rect))
        valid(EditorPanelLayouts.move(stacked,root.node.id,null,null,rect.moved(30f,50f)))
    }
    @Test fun theFingerDocksNearTheWindowSidesAndFloatsInTheMiddle() {
        val slots=listOf(PanelSlot(PanelNode.Canvas(),PanelRect(0f,0f,1000f,800f),"canvas",false))
        assertNull("the middle of the canvas floats", EditorPanelLayouts.target(slots,emptySet(),500f,500f,rect,10f,10f,1000f,800f))
        assertEquals(PanelEdge.BOTTOM,EditorPanelLayouts.target(slots,emptySet(),500f,770f,rect,0f,10f,1000f,800f)?.edge)
        assertEquals(PanelEdge.LEFT,EditorPanelLayouts.target(slots,emptySet(),20f,300f,rect,-10f,0f,1000f,800f)?.edge)
        assertEquals(PanelEdge.RIGHT,EditorPanelLayouts.target(slots,emptySet(),980f,300f,rect,10f,0f,1000f,800f)?.edge)
        assertNull("there is no top dock, as in CSP", EditorPanelLayouts.target(slots,emptySet(),500f,10f,rect,0f,-10f,1000f,800f))
        val floating=PanelSlot(PanelNode.Tabs("target",listOf(EditorPanel.MIX)),rect,"target",true)
        assertEquals(PanelEdge.TAB,EditorPanelLayouts.target(slots+floating,emptySet(),rect.x+rect.width/2,rect.y+10f,rect,0f,1f,1000f,800f)?.edge)
        assertEquals("the middle of a palette stacks onto it", PanelEdge.TAB,
            EditorPanelLayouts.target(slots+floating,emptySet(),rect.x+rect.width/2,rect.y+rect.height/2+16f,rect,0f,1f,1000f,800f)?.edge)
    }
    @Test fun hiddenTabsRetainOrderAndActiveChoice() {
        val selected=EditorPanelLayouts.select(initial,EditorPanel.MIX)
        val hidden=selected.copy(open=selected.open-EditorPanel.MIX)
        assertEquals(EditorPanel.WHEEL,(EditorPanelLayouts.slots(hidden,1000f,800f).first { it.node.id=="colors" }.node as PanelNode.Tabs).active)
        assertEquals(EditorPanel.MIX,(EditorPanelLayouts.slots(selected,1000f,800f).first { it.node.id=="colors" }.node as PanelNode.Tabs).active)
    }    @Test fun keyboardShrinksContentsWithoutMovingTheTitleAndRestoresSavedSize() {
        val saved=PanelRect(300f,18f,288f,620f)
        val compact=saved.bounded(1280f,300f)
        assertEquals(18f,compact.y); assertEquals(282f,compact.height)
        assertEquals(saved,saved.bounded(1280f,900f))
    }
    @Test fun tabsShareTheTitleRowAndUseTheSameGeometryForHitTestingAndDropPreview() {
        val tabs = PanelNode.Tabs("tools", listOf(EditorPanel.BRUSHES, EditorPanel.SUBTOOLS, EditorPanel.PROPERTIES))
        val secondStart = EditorPanelLayouts.tabInsertionX(tabs, 1, 100f, 330f)
        val thirdStart = EditorPanelLayouts.tabInsertionX(tabs, 2, 100f, 330f)
        // 330 wide less the 30 dp group grip and 30 dp close button: three 90 dp tabs.
        assertEquals(220f, secondStart)
        assertEquals(310f, thirdStart)
        assertEquals(1, EditorPanelLayouts.tabInsertionIndex(tabs, secondStart + 20f, 100f, 330f))
        assertEquals(2, EditorPanelLayouts.tabInsertionIndex(tabs, thirdStart + 20f, 100f, 330f))
        assertEquals(3, EditorPanelLayouts.tabInsertionIndex(tabs, 360f, 100f, 330f))
    }

    @Test fun titleGripChoosesCompleteFloatingOrDockedGroupButTabGripKeepsItsLeaf() {
        val floatingStack = EditorPanelLayouts.move(initial, "layers", null,
            PanelDropTarget("brushes", PanelEdge.BOTTOM), rect)
        val floatingRoot = floatingStack.floating.first { EditorPanel.LAYERS in EditorPanelLayouts.members(it.node) }
        assertEquals(floatingRoot.node.id, EditorPanelLayouts.groupSourceId(floatingStack, "layers"))
        assertEquals(floatingRoot.node.id, EditorPanelLayouts.groupSourceId(floatingStack, "brushes"))
        val hiddenChild = floatingStack.copy(open = floatingStack.open - EditorPanel.LAYERS - EditorPanel.PROPERTIES)
        assertEquals(floatingRoot.node.id, EditorPanelLayouts.groupSourceId(hiddenChild, "brushes"))
        assertEquals(BrushPanelPairing.LIST_ID, EditorPanelLayouts.slots(hiddenChild, 1000f, 800f)
            .first { it.floating && it.rootId == floatingRoot.node.id }.node.id)
        val movedStack = EditorPanelLayouts.move(floatingStack, floatingRoot.node.id, null, null, rect.moved(40f, 50f))
        assertEquals(rect.moved(40f, 50f), movedStack.floating.last().rect)
        assertEquals(EditorPanelLayouts.members(floatingRoot.node), EditorPanelLayouts.members(movedStack.floating.last().node))
        valid(movedStack)

        val docked = EditorPanelLayouts.move(initial, "layers", null,
            PanelDropTarget("canvas", PanelEdge.RIGHT), rect)
        val dockedStack = EditorPanelLayouts.move(docked, "pages", null,
            PanelDropTarget("layers", PanelEdge.BOTTOM), rect)
        val dockedGroupId = EditorPanelLayouts.groupSourceId(dockedStack, "layers")
        assertNotNull(dockedGroupId)
        assertEquals(dockedGroupId, EditorPanelLayouts.groupSourceId(dockedStack, "pages"))
        assertEquals(setOf(EditorPanel.LAYERS, EditorPanel.PAGES),
            EditorPanelLayouts.members(EditorPanelLayouts.node(dockedStack, dockedGroupId!!)!!).toSet())
        assertFalse(EditorPanelLayouts.containsCanvas(EditorPanelLayouts.node(dockedStack, dockedGroupId)!!))
        assertEquals("colors", EditorPanelLayouts.groupSourceId(dockedStack, "colors"))
        assertNull(EditorPanelLayouts.groupSourceId(dockedStack, "missing"))
    }

    @Test fun slightGestureDoesNotCommitAGroupOrIndividualTabMove() {
        assertFalse(EditorPanelLayouts.intentionalDrag(null, 15f, 0f))
        assertTrue(EditorPanelLayouts.intentionalDrag(null, 16f, 0f))
        assertFalse(EditorPanelLayouts.intentionalDrag(EditorPanel.LAYERS, 20f, 8f))
        assertTrue(EditorPanelLayouts.intentionalDrag(EditorPanel.LAYERS, 22f, 0f))
    }

    @Test fun panelContentCollapsesBeforeItCanBlockAUserResize() {
        assertEquals(72f, EditorPanelLayouts.minimumWidth(PanelNode.Tabs("brush", listOf(EditorPanel.BRUSHES))))
        assertEquals(72f, EditorPanelLayouts.minimumHeight(PanelNode.Tabs("layers", listOf(EditorPanel.LAYERS))))
        assertTrue(EditorPanelLayouts.compactThreshold(EditorPanel.BRUSHES) > EditorPanelLayouts.minimumWidth(PanelNode.Tabs("brush", listOf(EditorPanel.BRUSHES))))
        assertTrue("Brush list should remain usable near 200 dp", EditorPanelLayouts.compactThreshold(EditorPanel.BRUSHES) <= 200f)
    }

    @Test fun everyVisibleBlockEdgeIsAFullSplitTargetAndTitleRemainsATabTarget() {
        val target = PanelSlot(PanelNode.Tabs("target", listOf(EditorPanel.LAYERS)), PanelRect(100f,100f,300f,400f), "target", true)
        val dragged = PanelRect(500f,100f,200f,200f)
        assertEquals(PanelEdge.LEFT, EditorPanelLayouts.target(listOf(target), emptySet(), 126f, 300f, dragged, -1f, 0f, 900f,700f)?.edge)
        assertEquals(PanelEdge.RIGHT, EditorPanelLayouts.target(listOf(target), emptySet(), 374f, 300f, dragged, 1f, 0f, 900f,700f)?.edge)
        assertEquals(PanelEdge.TOP, EditorPanelLayouts.target(listOf(target), emptySet(), 250f, 140f, dragged, 0f, -1f, 900f,700f)?.edge)
        assertEquals(PanelEdge.BOTTOM, EditorPanelLayouts.target(listOf(target), emptySet(), 250f, 460f, dragged, 0f, 1f, 900f,700f)?.edge)
        assertEquals(PanelEdge.TAB, EditorPanelLayouts.target(listOf(target), emptySet(), 250f, 112f, dragged, 0f, 1f, 900f,700f)?.edge)
    }

    @Test fun movingAFloatingPanelPastAnEdgeKeepsItsSizeAndOnlyClampsPosition() {
        val panel = PanelRect(250f, 20f, 280f, 300f)
        assertEquals(PanelRect(250f, 400f, 280f, 300f), panel.moved(0f, 2000f).placedWithin(900f, 700f))
        assertEquals(PanelRect(620f, 0f, 280f, 300f), panel.moved(5000f, -900f).placedWithin(900f, 700f))
        assertEquals(PanelRect(0f, 0f, 280f, 300f), panel.moved(-400f, 0f).placedWithin(900f, 200f))
        // Display may trim an oversized window, but moving must not persist that trim.
        assertEquals(200f, panel.placedWithin(900f, 200f).bounded(900f, 200f).height, 0f)
        assertEquals(300f, panel.placedWithin(900f, 200f).height, 0f)
    }
}
