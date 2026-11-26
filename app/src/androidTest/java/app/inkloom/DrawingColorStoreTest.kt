package app.inkloom

import android.content.Context
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.settings.DrawingColors
import app.inkloom.settings.DrawingColorStore
import app.inkloom.settings.DrawingColorHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawingColorStoreTest {
    @Test fun recentColorsAreArgbPreservingBoundedAndNotebookLocal() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val firstId = "color-history-first"
        val secondId = "color-history-second"
        val store = DrawingColorStore(context)
        store.remove(firstId)
        store.remove(secondId)
        try {
            val values = (0..DrawingColorHistory.LIMIT).map { index ->
                ((index * 17) shl 24) or (index * 0x010101)
            }
            values.forEach { store.recordColor(firstId, it) }
            assertEquals(values.reversed().take(DrawingColorHistory.LIMIT), store.loadHistory(firstId))
            assertEquals(emptyList<Int>(), store.loadHistory(secondId))
            assertEquals(values[3], store.recordColor(firstId, values[3]).first())
            assertEquals(DrawingColorHistory.LIMIT, DrawingColorStore(context).loadHistory(firstId).size)
            store.recordColor(secondId, 0x8044aaff.toInt())
            store.clearHistory(firstId)
            assertEquals(emptyList<Int>(), store.loadHistory(firstId))
            assertEquals(listOf(0x8044aaff.toInt()), store.loadHistory(secondId))
            store.remove(secondId)
            assertEquals(emptyList<Int>(), store.loadHistory(secondId))
        } finally {
            store.remove(firstId)
            store.remove(secondId)
        }
    }

    @Test fun appWideHistoryGathersEveryDocumentAndKeepsTheChosenScope() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = DrawingColorStore(context)
        val wasAppWide = store.appWideHistory
        store.clearAppHistory()
        try {
            store.recordColor("color-app-first", 0xff112233.toInt())
            store.recordColor("color-app-second", 0xff445566.toInt())
            assertEquals(listOf(0xff445566.toInt(), 0xff112233.toInt()), DrawingColorStore(context).loadAppHistory())
            assertEquals(listOf(0xff112233.toInt()), store.loadHistory("color-app-first"))
            store.clearHistory("color-app-first")
            assertEquals("clearing one document keeps the app-wide list", 2, store.loadAppHistory().size)
            store.appWideHistory = true
            assertTrue(DrawingColorStore(context).appWideHistory)
            (0 until DrawingColorHistory.LIMIT + 5).forEach { store.recordColor("color-app-first", 0xff000000.toInt() or it) }
            assertEquals(DrawingColorHistory.LIMIT, store.loadAppHistory().size)
            store.clearAppHistory()
            assertEquals(emptyList<Int>(), store.loadAppHistory())
        } finally {
            store.appWideHistory = wasAppWide
            store.clearAppHistory()
            store.remove("color-app-first")
            store.remove("color-app-second")
        }
    }

    @Test fun notebookColorPairsPreserveAlphaAcrossReadersAndDeletion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val firstId = "color-store-first"
        val secondId = "color-store-second"
        val store = DrawingColorStore(context)
        store.remove(firstId)
        store.remove(secondId)
        try {
            assertEquals(DrawingColors(), store.load(firstId))
            val first = DrawingColors(0x803355aa.toInt(), 0x00fedcba)
            val second = DrawingColors(0xffffffff.toInt(), 0xff000000.toInt())
            store.save(firstId, first)
            store.save(secondId, second)
            val reader = DrawingColorStore(context)
            assertEquals(first, reader.load(firstId))
            assertEquals(second, reader.load(secondId))
            store.remove(firstId)
            assertEquals(DrawingColors(), reader.load(firstId))
            assertEquals(second, reader.load(secondId))
            assertFalse(context.getSharedPreferences("inkloom_drawing_colors", Context.MODE_PRIVATE).contains(firstId))
        } finally {
            store.remove(firstId)
            store.remove(secondId)
        }
    }

    @Test fun swapPublishesOneCompletePairAndIdenticalColorDoesNotWrite() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val id = "color-store-swap"
        val store = DrawingColorStore(context)
        val preferences = context.getSharedPreferences("inkloom_drawing_colors", Context.MODE_PRIVATE)
        val original = DrawingColors(0x80663399.toInt(), 0xccee9911.toInt())
        store.save(id, original)
        instrumentation.waitForIdleSync()
        val observed = mutableListOf<DrawingColors>()
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == id) observed += store.load(id)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        try {
            val swapped = DrawingColors(original.background, original.foreground)
            instrumentation.runOnMainSync {
                store.save(id, swapped)
                store.save(id, swapped)
            }
            instrumentation.waitForIdleSync()
            assertEquals(listOf(swapped), observed)
        } finally {
            preferences.unregisterOnSharedPreferenceChangeListener(listener)
            store.remove(id)
        }
    }
}
