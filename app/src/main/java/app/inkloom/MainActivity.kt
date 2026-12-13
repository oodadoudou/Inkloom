package app.inkloom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import app.inkloom.ui.InkloomApp
import app.inkloom.ui.theme.InkloomTheme
import app.inkloom.engine.v5.android.PixelMemoryPressureCoordinator

class MainActivity : ComponentActivity() {
    // The chosen interface size applies to every window of this activity.
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(app.inkloom.ui.theme.InterfaceScaling.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Layer tiles beyond this share of the heap wait on disk until they are used again.
        app.inkloom.engine.v5.surface.TileResidency.configure(
            java.io.File(cacheDir, "tile-swap"), Runtime.getRuntime().maxMemory() * 45 / 100,
        )
        // Native code the canvas needs is loaded here, away from the screen, not when a canvas first
        // opens: the painting engine's, and the low-latency pen layer's (androidx graphics-core).
        Thread({
            app.inkloom.engine.v5.composite.NativeCompositeOps.isAvailable
            runCatching { System.loadLibrary("graphics-core") }
        }, "native-load").apply { isDaemon = true }.start()
        val gray = app.inkloom.settings.UiGrayTheme.decode(getSharedPreferences("inkloom_settings", MODE_PRIVATE).getString("uiGrayTheme", null))
        window.decorView.setBackgroundColor(gray.argb(gray.workspace))
        window.statusBarColor = gray.argb(gray.workspace)
        window.navigationBarColor = window.statusBarColor
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = gray.light
            isAppearanceLightNavigationBars = isAppearanceLightStatusBars
        }
        setContent {
            InkloomTheme {
                InkloomApp(initialIntent = intent)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        PixelMemoryPressureCoordinator.onTrimMemory(level)
        app.inkloom.engine.v5.surface.TileResidency.onTrimMemory(level)
        super.onTrimMemory(level)
    }
}
