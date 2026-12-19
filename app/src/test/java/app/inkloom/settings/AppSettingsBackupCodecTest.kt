package app.inkloom.settings

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.inkloom.document.PerspectiveGuideMode
import app.inkloom.document.SpecialRulerMode
import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientEdgeMode
import app.inkloom.document.GradientKind

class AppSettingsBackupCodecTest {
    @Test fun `library layout, draw and hold and selection display settings survive a backup`() {
        val settings = AppSettings(libraryLayout = LibraryLayout.LIST, drawAndHoldEnabled = false, drawAndHoldDelayMillis = 900L,
            selectionMaskVisibility = .6f, selectionInterpolation = app.inkloom.engine.v5.tools.SelectionInterpolation.BICUBIC)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        assertEquals(LibraryLayout.LIST, restored.libraryLayout)
        assertFalse(restored.drawAndHoldEnabled)
        assertEquals(900L, restored.drawAndHoldDelayMillis)
        assertEquals(.6f, restored.selectionMaskVisibility, .0001f)
        assertEquals(app.inkloom.engine.v5.tools.SelectionInterpolation.BICUBIC, restored.selectionInterpolation)
    }

    @Test fun `interface scheme round trips and old backups use the default`() {
        for (gray in UiGrayTheme.entries) {
            val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings(uiGrayTheme = gray))).getOrThrow()
            assertEquals(gray, restored.settings.uiGrayTheme)
        }
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{}}""".encodeToByteArray()
        assertEquals(UiGrayTheme.DEFAULT, AppSettingsBackupCodec.decode(old).getOrThrow().settings.uiGrayTheme)
        assertEquals(UiGrayTheme.DEFAULT, UiGrayTheme.decode("future-theme"))
        assertEquals("earlier soft gray reads as medium", UiGrayTheme.MEDIUM, UiGrayTheme.decode("SOFT"))
        assertEquals("earlier light gray reads as paper", UiGrayTheme.PAPER, UiGrayTheme.decode("LIGHT"))
    }

    @Test fun `procreate gesture controls round trip and old backups turn them on`() {
        val custom = AppSettings(touchHoldEyedropper = false, touchHoldEyedropperDelayMillis = 900L, fourFingerTapFullScreen = false,
            quickPinchToFit = false, threeFingerScrubClear = false, holdToRepeatUndo = false)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(custom)).getOrThrow().settings
        assertFalse(restored.touchHoldEyedropper); assertEquals(900L, restored.touchHoldEyedropperDelayMillis)
        assertFalse(restored.fourFingerTapFullScreen); assertFalse(restored.quickPinchToFit)
        assertFalse(restored.threeFingerScrubClear); assertFalse(restored.holdToRepeatUndo)
        val old = AppSettingsBackupCodec.decode("""{"format":"inkloom-app-settings","version":1,"settings":{}}""".encodeToByteArray()).getOrThrow().settings
        assertTrue(old.touchHoldEyedropper && old.fourFingerTapFullScreen && old.quickPinchToFit && old.threeFingerScrubClear && old.holdToRepeatUndo)
        assertEquals(400L, old.touchHoldEyedropperDelayMillis)
        // The hold opens the quick palette unless the eyedropper was chosen.
        assertTrue(old.touchHoldPalette)
        assertFalse(AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings(touchHoldPalette = false))).getOrThrow().settings.touchHoldPalette)
    }

    @Test fun `editor bars round trip and old backups show them on the right`() {
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings(showToolOptions = false,
            showPanelRail = false, panelRailLeft = true, contextBarXDp = -80f, contextBarYDp = -200f))).getOrThrow().settings
        assertFalse(restored.showToolOptions); assertFalse(restored.showPanelRail); assertTrue(restored.panelRailLeft)
        assertEquals(-80f, restored.contextBarXDp); assertEquals(-200f, restored.contextBarYDp)
        val defaults = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings())).getOrThrow().settings
        assertTrue(defaults.showToolOptions); assertTrue(defaults.showPanelRail); assertFalse(defaults.panelRailLeft)
    }

    @Test fun `magic wand contiguous option round trips and old backups stay contiguous`() {
        assertFalse(AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings(selectionContiguous = false))).getOrThrow().settings.selectionContiguous)
        assertTrue(AppSettingsBackupCodec.decode("""{"format":"inkloom-app-settings","version":1,"settings":{}}""".encodeToByteArray()).getOrThrow().settings.selectionContiguous)
    }

    @Test fun `draft reference exclusion can be disabled and old backups keep exclusion`() {
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(
            AppSettings(excludeDraftLayersFromReference = false))).getOrThrow().settings
        assertFalse(restored.excludeDraftLayersFromReference)
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{}}""".encodeToByteArray()
        assertTrue(AppSettingsBackupCodec.decode(old).getOrThrow().settings.excludeDraftLayersFromReference)
    }

    @Test fun `locked and editing layer reference exclusions survive backup and default off`() {
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(
            AppSettings(excludeLockedLayersFromReference = true, excludeActiveLayerFromReference = true))).getOrThrow().settings
        assertTrue(restored.excludeLockedLayersFromReference); assertTrue(restored.excludeActiveLayerFromReference)
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{}}""".encodeToByteArray()
        val defaults = AppSettingsBackupCodec.decode(old).getOrThrow().settings
        assertFalse(defaults.excludeLockedLayersFromReference); assertFalse(defaults.excludeActiveLayerFromReference)
    }

    @Test fun `paper imported background and text exclusions round trip and default off`() {
        val configured = AppSettings(excludePaperFromReference = true,
            excludeImportedBackgroundFromReference = true, excludeTextFromReference = true)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(configured)).getOrThrow().settings
        assertTrue(restored.excludePaperFromReference)
        assertTrue(restored.excludeImportedBackgroundFromReference)
        assertTrue(restored.excludeTextFromReference)
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{}}""".encodeToByteArray()
        val defaults = AppSettingsBackupCodec.decode(old).getOrThrow().settings
        assertFalse(defaults.excludePaperFromReference)
        assertFalse(defaults.excludeImportedBackgroundFromReference)
        assertFalse(defaults.excludeTextFromReference)
    }

    @Test fun `liquify parameters survive backup`() {
        val settings = AppSettings(liquifyStrengthScale = 1.4f,
            liquifyDistortion = .45f, liquifyMomentum = .7f)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        assertEquals(settings.liquifyStrengthScale, restored.liquifyStrengthScale)
        assertEquals(settings.liquifyDistortion, restored.liquifyDistortion)
        assertEquals(settings.liquifyMomentum, restored.liquifyMomentum)
    }

    @Test fun `backup retains independent fill target color`() {
        val original = AppSettings(fillTargetMode = FillTargetMode.SPECIFIED_COLOR, fillTargetColor = 0xFFCA7733.toInt(),
            fillExpansionShape = FillExpansionShape.DARKEST, fillAntiAlias = false, fillConnectedOnly = false, fillNarrowAreas = true)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(original)).getOrThrow().settings
        assertEquals(false, restored.fillConnectedOnly)
        assertEquals(true, restored.fillNarrowAreas)
        assertEquals(original.fillTargetMode, restored.fillTargetMode)
        assertEquals(original.fillTargetColor, restored.fillTargetColor)
        assertEquals(original.fillExpansionShape, restored.fillExpansionShape)
        assertEquals(original.fillAntiAlias, restored.fillAntiAlias)
    }

    @Test fun `backup preserves dock extents tabs lock named layouts and tool rail`() {
        val start = EditorPanelLayout(open = setOf(EditorPanel.PAGES, EditorPanel.LAYERS))
        val dock = EditorPanelLayouts.move(start, "layers", null, PanelDropTarget("canvas", PanelEdge.LEFT), start.floating[2].rect)
        val resized = PanelResizing.dock(dock, "layers", PanelGrip.BOTTOM, 0f, -220f, 1280f, 900f).copy(locked = true)
        val workspace = PanelWorkspaceBackup(resized, NamedPanelLayouts().save("Inking", resized, ToolRailLayout.capture(AppSettings())))
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings(), panelWorkspace = workspace)).getOrThrow()
        assertEquals(workspace, restored.panelWorkspace)
        assertNull(AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings())).getOrThrow().panelWorkspace)
    }

    @Test fun `invalid workspace backup is rejected before any restore`() {
        val workspace = PanelWorkspaceBackup(EditorPanelLayout(locked = true), NamedPanelLayouts())
        val text = AppSettingsBackupCodec.encode(AppSettings(), panelWorkspace = workspace).decodeToString()
        val malformed = text.replaceFirst("\"layout\": {", "\"layout\": {\"version\": 999,")
        org.junit.Assert.assertNotEquals(text, malformed)
        assertTrue(AppSettingsBackupCodec.decode(malformed.encodeToByteArray()).isFailure)
        val negativeSize = workspace.layout.copy(floating = workspace.layout.floating.map { it.copy(rect = it.rect.copy(width = -1f)) })
        assertFalse(EditorPanelLayouts.isValid(negativeSize))
        assertFalse(EditorPanelLayouts.isValid(workspace.layout.copy(floating = workspace.layout.floating +
            FloatingPanels(PanelNode.Space("orphan"), PanelRect(0f, 0f, 200f, 200f)))))
    }

    @Test fun `round trip preserves input tools workspace shortcuts quick slots and palette`() {
        val settings = AppSettings(
            language = UiLanguage.SIMPLIFIED_CHINESE,
            fingerDrawing = true,
            globalStrokeStabilization = .65f,
            globalMotionFiltering = .7f,
            globalMotionExpression = .3f,
            gradientKind = GradientKind.ELLIPSE,
            gradientEdgeMode = GradientEdgeMode.MIRROR,
            gradientReverse = true,
            gradientDither = false,
            gradientEllipseRatio = .42f,
            gradientAngleSnapEnabled = true,
            gradientAngleSnapDegrees = 15f,
            gradientStops = listOf(GradientColorStop(0f, 0xFF102030L), GradientColorStop(.4f, 0xFF405060L), GradientColorStop(1f, 0xFF708090L)),
            brushGridLayout = true,
            brushCategoryWidthDp = 218f,
            brushPopupWidthDp = 720f,
            brushPopupHeightDp = 480f,
            brushPopupSplit = .6f,
            layerPanelDualList = true,
            layerPanelSplitFraction = .63f,
            layerRowDensity = LayerRowDensity.COMPACT,
            layerShowThumbnails = false,
            layerShowDetails = false,
            vectorEraseUpToIntersection = true,
            vectorMagnet = true,
            vectorMagnetStrength = .8f,
            vectorMagnetWholeLine = true,
            fillVectorCenterLines = true,
            layerShowProperties = false,
            layerShowCommands = false,
            layerCommandsAtBottom = true,
            toolbarDock = ToolbarDock.LEFT,
            singleFingerDoubleTapUndo = true,
            twoFingerRotation = true,
            rulerEnabled = true,
            rulerCenterX = .37f,
            rulerCenterY = .62f,
            rulerAngleDegrees = 45f,
            rulerSnapDegrees = 5f,
            gridSnapEnabled = true,
            gridSpacing = 96f,
            alignmentGuidesEnabled = true,
            verticalGuideX = .27f,
            horizontalGuideY = .73f,
            perspectiveGuideMode = PerspectiveGuideMode.THREE_POINT,
            perspectiveGuideAssisted = false,
            perspectiveGuideEditing = true,
            perspectivePoint1X = -.2f,
            perspectivePoint1Y = .48f,
            perspectivePoint2X = 1.2f,
            perspectivePoint2Y = .51f,
            perspectivePoint3X = .52f,
            perspectivePoint3Y = .08f,
            specialRulerMode = SpecialRulerMode.ISOMETRIC,
            specialRulerAssisted = false,
            specialRulerEditing = true,
            specialRulerCenterX = .4f,
            specialRulerCenterY = .6f,
            specialRulerAngleDegrees = 18f,
            specialRulerSpacing = 88f,
            stylusPrimaryButton = StylusButtonAction.UNDO,
            stylusSecondaryButton = StylusButtonAction.HAND,
            stylusPrimaryTrigger = ShortcutTrigger.PRESS,
            stylusSecondaryTrigger = ShortcutTrigger.HOLD,
            stylusThirdButton = StylusButtonAction.UNDO,
            stylusThirdTrigger = ShortcutTrigger.PRESS,
            pressureSensitivity = 1.7f,
            pressureMinimumInput = .1f,
            pressureMaximumInput = .8f,
            pressureResponseCurve = app.inkloom.document.PressureResponseCurve.SOFT,
            penSize = 17f,
            eraserPreset = EraserPreset.SOFT_EDGE,
            selectionMode = SelectionMode.INTERSECT,
            referenceTarget = ReferenceTarget.REFERENCE_LAYERS,
            eyedropperReferenceTarget = ReferenceTarget.ACTIVE_LAYER,
            eyedropperIncludePaper = false,
            correctLineMode = app.inkloom.document.CorrectLineMode.ADJUST_WIDTH,
            correctLineAmount = .72f,
            shortcutBindings = listOf(ShortcutBinding(ShortcutAction.QUICK_SLOT_1, ShortcutChord(KeyEvent.KEYCODE_F12))),
            shortcutAxisBindings = listOf(AxisShortcutBinding(ToolboxAxis.ROTARY, ToolboxAxisMode.BRUSH_SIZE, sensitivity = 2f, deviceDescriptor = "dial")),
            shortcutButtonBindings = listOf(ButtonShortcutBinding(android.view.MotionEvent.BUTTON_BACK, ShortcutAction.HAND_TOOL, ShortcutTrigger.HOLD, deviceDescriptor = "dial")),
            shortcutBrushGroupTargets = ShortcutBrushGroupTargets("Pens", "Pencils", "Brushes"),
            toolboxQuickSlots = ToolboxQuickSlots.normalize(listOf(ToolboxQuickSlot(ToolboxQuickSlotKind.TOOL_PRESET, "Red pen", size = 12f, colorArgb = 0xFFAA0000.toInt()))),
        )
        val palette = listOf(0xFF112233.toInt(), 0xFF445566.toInt())

        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings, palette)).getOrThrow()

        assertEquals(settings, restored.settings)
        assertEquals(palette, restored.colorPalette)
        assertNull(restored.colorSetLibrary)
    }

    @Test fun `named sets backup preserves duplicate colors names active set selected tile and order`() {
        val red = 0xffcc2222.toInt()
        val library = ColorSetLibrary().createSet("肤色", "skin")
            .insertSwatch("skin", red, "亮部", id = "light")
            .insertSwatch("skin", red, "暗部", id = "dark")
            .createSet("背景", "background").insertSwatch("background", 0x772244aa, "天空", id = "sky")
            .selectSwatch("skin", "light").moveSet("skin", 1)
        val bytes = AppSettingsBackupCodec.encode(AppSettings(), colorPalette = listOf(1, 2), colorSetLibrary = library)
        val restored = AppSettingsBackupCodec.decode(bytes).getOrThrow()
        assertEquals(library, restored.colorSetLibrary)
        assertEquals(emptyList<Int>(), restored.colorPalette)
        assertFalse("New backups must not dual-write the obsolete quickpalette", bytes.toString(Charsets.UTF_8).contains("\"colorPalette\""))
    }

    @Test fun `legacy backup can migrate once without changing original swatch order`() {
        val colors = listOf(0xff112233.toInt(), 0xffaa4433.toInt())
        val legacy = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings(), colors)).getOrThrow()
        val migrated = legacy.colorSetLibrary ?: ColorSetLibrary.fromLegacy(legacy.colorPalette, "已存颜色")
        val newBackup = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(legacy.settings, colorSetLibrary = migrated)).getOrThrow()
        assertEquals(colors, newBackup.colorSetLibrary!!.activeSet!!.swatches.map { it.color })
        assertEquals("已存颜色", newBackup.colorSetLibrary!!.activeSet!!.name)
        assertEquals(migrated, newBackup.colorSetLibrary)
        assertTrue(newBackup.colorPalette.isEmpty())
    }

    @Test fun `named sets beyond the old half megabyte limit remain restorable`() {
        val swatches = List(4096) { ColorSetSwatch("swatch-$it", it, "颜色".repeat(60)) }
        val library = ColorSetLibrary(listOf(NamedColorSet("set", "大色组", swatches, "swatch-2048")), "set")
        val bytes = AppSettingsBackupCodec.encode(AppSettings(), colorSetLibrary = library)
        assertTrue(bytes.size > 512 * 1024)
        assertEquals(library, AppSettingsBackupCodec.decode(bytes).getOrThrow().colorSetLibrary)
    }

    @Test fun `invalid new color library fails backup restore instead of silently loading legacy colors`() {
        val source = AppSettingsBackupCodec.encode(AppSettings(), colorSetLibrary = ColorSetLibrary()).toString(Charsets.UTF_8)
        val invalid = source.replace("\"colorSetLibrary\": {", "\"colorSetLibrary\": {\"activeSetId\": \"missing\",")
            .replace("\"activeSetId\": null,", "")
        assertTrue(AppSettingsBackupCodec.decode(invalid.toByteArray()).isFailure)
    }

    @Test fun `decode rejects malformed oversized and unknown settings payloads`() {
        assertTrue(AppSettingsBackupCodec.decode("not json".toByteArray()).isFailure)
        assertTrue(AppSettingsBackupCodec.decode(ByteArray(AppSettingsBackupCodec.MAX_BYTES + 1)).isFailure)
        assertTrue(AppSettingsBackupCodec.decode("""{"format":"inkloom-app-settings","version":99,"settings":{}}""".toByteArray()).isFailure)
    }

    @Test fun `decode clamps hostile numeric settings`() {
        val original = AppSettingsBackupCodec.encode(AppSettings(), emptyList()).toString(Charsets.UTF_8)
        val hostile = original.replace("\"penSize\": 5.0", "\"penSize\": 99999.0").replace("\"pressureSensitivity\": 1.0", "\"pressureSensitivity\": -9.0")

        val restored = AppSettingsBackupCodec.decode(hostile.toByteArray()).getOrThrow().settings

        assertEquals(5000f, restored.penSize)
        assertEquals(.25f, restored.pressureSensitivity)
    }
}
