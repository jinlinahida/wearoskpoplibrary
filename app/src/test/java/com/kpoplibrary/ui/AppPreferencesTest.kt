package com.kpoplibrary.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kpoplibrary.ui.home.HomeFeature
import com.kpoplibrary.ui.home.HomeLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppPreferencesTest {

    private lateinit var context: Context
    private lateinit var prefs: AppPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("display_settings", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = AppPreferences(context)
    }

    @Test
    fun searchHistoryAddingDeduplicatingAndLimiting() {
        assertTrue(prefs.searchHistory.isEmpty())

        prefs.addSearchHistory("NewJeans")
        assertEquals(listOf("NewJeans"), prefs.searchHistory)

        // Adding second query puts it in front
        prefs.addSearchHistory("aespa")
        assertEquals(listOf("aespa", "NewJeans"), prefs.searchHistory)

        // Adding duplicate brings it to the front
        prefs.addSearchHistory("newjeans")
        assertEquals(listOf("newjeans", "aespa"), prefs.searchHistory)

        // Adding more than 8 items limits to 8
        for (i in 1..10) {
            prefs.addSearchHistory("Group $i")
        }
        assertEquals(8, prefs.searchHistory.size)
        assertEquals("Group 10", prefs.searchHistory.first())

        // Clear history
        prefs.clearSearchHistory()
        assertTrue(prefs.searchHistory.isEmpty())
    }

    @Test
    fun rotaryAndHapticSettingsPersistCorrectly() {
        // Defaults
        assertTrue(prefs.rotaryEnabled)
        assertTrue(prefs.hapticEnabled)

        // Toggle rotary
        prefs.persistRotaryEnabled(false)
        assertFalse(prefs.rotaryEnabled)

        // Toggle haptic
        prefs.persistHapticEnabled(false)
        assertFalse(prefs.hapticEnabled)

        // Reload from new preferences instance
        val reloaded = AppPreferences(context)
        assertFalse(reloaded.rotaryEnabled)
        assertFalse(reloaded.hapticEnabled)
    }

    @Test
    fun anniversaryAlertDateCheckingAndPersisting() {
        val today = "2026-11-07"
        assertTrue(prefs.shouldShowAnniversaryAlert(today))

        prefs.persistLastAnniversaryAlertDate(today)
        assertFalse(prefs.shouldShowAnniversaryAlert(today))
        assertTrue(prefs.shouldShowAnniversaryAlert("2026-11-08"))
    }

    @Test
    fun screenShapeDefaultsToTheDeviceAndKeepsLegacyOverrides() {
        assertEquals(ScreenMode.AUTO, prefs.screenMode)
        assertTrue(prefs.screenMode.isRound(deviceRound = true))
        assertFalse(prefs.screenMode.isRound(deviceRound = false))
        val settings = context.displaySettings()
        settings.edit().putBoolean("round", false).commit()
        assertEquals(ScreenMode.SQUARE, AppPreferences(context).screenMode)
        settings.edit().putBoolean("round", true).commit()
        val legacy = AppPreferences(context)
        assertEquals(ScreenMode.ROUND, legacy.screenMode)
        legacy.persistScreenMode(ScreenMode.AUTO)
        assertFalse(settings.contains("round"))
        assertEquals(ScreenMode.AUTO, AppPreferences(context).screenMode)
    }

    @Test
    fun homeOrderSurvivesDuplicatesAndUnknownIdsWithoutLosingNewFeatures() {
        val restored = HomeLayout.restore(
            "removed,home-daysmatter,home-daysmatter,home-search", setOf("home-search", "removed"),
        )
        assertEquals(HomeFeature.DATES, restored.order.first())
        assertEquals(HomeFeature.entries.size, restored.order.size)
        assertEquals(HomeFeature.entries.toSet(), restored.order.toSet())
        assertEquals(setOf(HomeFeature.SEARCH), restored.hidden)
        assertFalse(HomeFeature.SEARCH in restored.visible)
        val changed = restored.move(HomeFeature.FAVORITES, HomeFeature.DATES).toggle(HomeFeature.DATES)
        prefs.persistHomeLayout(changed)
        val saved = AppPreferences(context).homeLayout
        assertEquals(changed, saved)
        assertEquals(HomeFeature.FAVORITES, saved.visible.first())
        assertEquals(setOf(HomeFeature.SEARCH, HomeFeature.DATES), saved.hidden)
    }
}
