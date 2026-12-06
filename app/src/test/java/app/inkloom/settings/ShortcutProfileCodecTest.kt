package app.inkloom.settings

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ShortcutProfileCodecTest {
    @Test fun `portable profile preserves global and device specific bindings`() {
        val bindings = listOf(
            ShortcutBinding(ShortcutAction.BRUSH_GROUP, ShortcutChord(KeyEvent.KEYCODE_B)),
            ShortcutBinding(
                ShortcutAction.PEN_GROUP,
                ShortcutChord(KeyEvent.KEYCODE_F1, scanCode = 59, matchMode = ShortcutMatchMode.SCAN_CODE),
                ShortcutTrigger.HOLD,
                deviceDescriptor = "usb:056a:0397",
                deviceName = "Wacom Movink Toolbox",
            ),
        )

        assertEquals(bindings, ShortcutProfileCodec.decode(ShortcutProfileCodec.encode(bindings)).getOrThrow())
    }

    @Test fun `portable profile preserves semantic Toolbox brush group targets`() {
        val profile = ShortcutProfile(
            bindings = DefaultShortcutResolver.defaultBindings,
            brushGroupTargets = ShortcutBrushGroupTargets("Favorites/Pens", "Favorites/Pencils", "Paint/Brushes"),
            quickSlots = listOf(ToolboxQuickSlot(ToolboxQuickSlotKind.BRUSH, "Favorite ink", brushId = "brush-1")),
            axisBindings = listOf(AxisShortcutBinding(ToolboxAxis.ROTARY, ToolboxAxisMode.BRUSH_SIZE, sensitivity = 1.5f, deviceDescriptor = "dial-1")),
            buttonBindings = listOf(ButtonShortcutBinding(android.view.MotionEvent.BUTTON_BACK, ShortcutAction.TOGGLE_ERASER, ShortcutTrigger.HOLD, deviceDescriptor = "dial-1")),
        )

        val decoded = ShortcutProfileCodec.decodeProfile(ShortcutProfileCodec.encode(profile)).getOrThrow()
        assertEquals(profile.bindings, decoded.bindings)
        assertEquals(profile.brushGroupTargets, decoded.brushGroupTargets)
        assertEquals(ToolboxQuickSlots.normalize(profile.quickSlots), decoded.quickSlots)
        assertEquals(profile.axisBindings, decoded.axisBindings)
        assertEquals(profile.buttonBindings, decoded.buttonBindings)
    }

    @Test fun `profile is readable JSON with an explicit format version`() {
        val text = ShortcutProfileCodec.encode(DefaultShortcutResolver.defaultBindings).toString(Charsets.UTF_8)

        assertTrue(text.contains("\"format\": \"inkloom-shortcuts\""))
        assertTrue(text.contains("\"version\": 4"))
        assertTrue(text.contains("\"action\": \"PEN_OR_PENCIL_GROUP\""))
    }

    @Test fun `version one profiles remain compatible with automatic group targeting`() {
        val legacy = """{"format":"inkloom-shortcuts","version":1,"bindings":[{"action":"BRUSH_GROUP","keyCode":142,"ctrl":false,"alt":false,"shift":false,"scanCode":0,"matchMode":"KEY_CODE","trigger":"PRESS"}]}"""

        val decoded = ShortcutProfileCodec.decodeProfile(legacy.toByteArray()).getOrThrow()

        assertEquals(ShortcutBrushGroupTargets(), decoded.brushGroupTargets)
        assertEquals(true, decoded.quickSlots.all { it.kind == ToolboxQuickSlotKind.EMPTY })
        assertEquals("the file's own binding comes first; the default keys added since follow", ShortcutAction.BRUSH_GROUP, decoded.bindings.first().action)
        assertEquals(1, decoded.bindings.count { it.action == ShortcutAction.BRUSH_GROUP })
    }

    @Test fun `a binding for an action that no longer exists is dropped instead of rejecting the profile`() {
        val profile = """{"format":"inkloom-shortcuts","version":1,"bindings":[{"action":"RETIRED_ACTION","keyCode":31,"ctrl":false,"alt":false,"shift":false,"scanCode":0,"matchMode":"KEY_CODE","trigger":"PRESS"},{"action":"BRUSH_GROUP","keyCode":142,"ctrl":false,"alt":false,"shift":false,"scanCode":0,"matchMode":"KEY_CODE","trigger":"PRESS"}]}"""

        val actions = ShortcutProfileCodec.decode(profile.toByteArray()).getOrThrow().map { it.action }
        assertEquals(ShortcutAction.BRUSH_GROUP, actions.first())
        assertEquals("only default keys added since were joined to it", emptyList<ShortcutAction>(),
            actions.drop(1).filterNot { action -> DefaultShortcutResolver.defaultBindings.any { it.action == action } })
    }

    @Test fun `malformed oversized and unknown version profiles are rejected`() {
        assertTrue(ShortcutProfileCodec.decode("not json".toByteArray()).isFailure)
        assertTrue(ShortcutProfileCodec.decode(ByteArray(ShortcutProfileCodec.MAX_FILE_BYTES + 1)).isFailure)
        assertTrue(ShortcutProfileCodec.decode("""{"format":"inkloom-shortcuts","version":99,"bindings":[]}""".toByteArray()).isFailure)
    }

    @Test fun `stream decoding stops oversized input before accepting it`() {
        val oversized = ByteArrayInputStream(ByteArray(ShortcutProfileCodec.MAX_FILE_BYTES + 1))

        assertTrue(ShortcutProfileCodec.decode(oversized).isFailure)
    }
}
