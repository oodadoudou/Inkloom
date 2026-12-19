package app.inkloom.settings

import android.content.Context
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class StylusButtonMapTest {
    private val primary = MotionEvent.BUTTON_STYLUS_PRIMARY
    private val secondary = MotionEvent.BUTTON_STYLUS_SECONDARY
    private val third = MotionEvent.BUTTON_TERTIARY

    @Test fun theThirdButtonIsOneButtonHoweverThePenReportsIt() {
        assertEquals(third, StylusButtonMap.held(third))
        assertEquals("both side buttons at once are the third", third, StylusButtonMap.held(primary or secondary))
        assertEquals(third, StylusButtonMap.held(primary or secondary or third))
        assertEquals(primary, StylusButtonMap.held(primary))
        assertEquals(secondary, StylusButtonMap.held(secondary))
        assertEquals("the pen tip is no side button", 0, StylusButtonMap.held(MotionEvent.BUTTON_PRIMARY))
    }

    @Test fun buttonsEraseAndPickByDefault() {
        val buttons = AppSettings().stylusButtons
        assertEquals(StylusButtonMap(), buttons)
        assertEquals(StylusButtonAction.ERASER, buttons.action(third))
        assertEquals(StylusButtonAction.ERASER, buttons.action(primary))
        assertEquals(StylusButtonAction.EYEDROPPER, buttons.action(secondary))
        assertEquals(StylusButtonAction.NONE, buttons.action(0))
        assertEquals(StylusButtonAction.HAND, buttons.copy(third = StylusButtonBinding(StylusButtonAction.HAND)).action(primary or secondary))
    }

    @Test fun theOldLassoDefaultBecomesTheEyedropperOnceAndAChosenLassoStays() {
        val context: Context = RuntimeEnvironment.getApplication()
        val store = AppSettingsStore(context)
        store.save(AppSettings(stylusSecondaryButton = StylusButtonAction.LASSO, stylusThirdButton = StylusButtonAction.HAND))
        assertEquals("a lasso chosen now stays", StylusButtonAction.LASSO, store.load().stylusSecondaryButton)
        assertEquals(StylusButtonAction.HAND, store.load().stylusThirdButton)
        // Settings as saved before the third button was read.
        val file = java.io.File(context.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty()
            .map { it.nameWithoutExtension }.first { context.getSharedPreferences(it, Context.MODE_PRIVATE).contains("stylusThirdButton") }
        context.getSharedPreferences(file, Context.MODE_PRIVATE).edit().remove("stylusThirdButton").remove("stylusThirdTrigger").commit()
        assertEquals(StylusButtonAction.EYEDROPPER, store.load().stylusSecondaryButton)
        assertEquals(StylusButtonAction.ERASER, store.load().stylusThirdButton)
    }
}
