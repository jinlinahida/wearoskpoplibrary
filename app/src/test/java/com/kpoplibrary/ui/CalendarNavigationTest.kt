package com.kpoplibrary.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.ViewModelProvider
import com.kpoplibrary.data.DatabaseSeedLoader
import com.kpoplibrary.data.LibraryDatabase
import com.kpoplibrary.data.LibraryRepository
import com.kpoplibrary.data.LibraryRoomTestApplication
import com.kpoplibrary.data.LibraryStartupState
import com.kpoplibrary.data.replaceAllDataWithSnapshot
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = LibraryRoomTestApplication::class, sdk = [33], qualifiers = "zh-rCN-w192dp-h192dp-round-xhdpi")
class CalendarNavigationTest {
    @get:Rule val compose = createLibraryComposeRule()

    private fun find(label: String) = compose.run {
        waitForIdle()
        val vertical = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        onNode(hasScrollToIndexAction() and vertical).performScrollToNode(hasText(label))
        onNodeWithText(label).assertIsDisplayed()
    }

    private fun awaitEvents(vm: LibraryViewModel, date: LocalDate): DaysMatterUiState {
        compose.waitUntil(15_000) {
            compose.waitForIdle()
            val events = vm.daysMatterState.value
            events.date == date && events.isLoaded
        }
        return vm.daysMatterState.value
    }

    @Test
    fun favoriteBirthdayOpensTodayAndStaysDismissedOnReturn() {
        val app = compose.activity.application
        val dao = LibraryDatabase.get(app).libraryDao()
        val repo = LibraryRepository(dao)
        val factory = ViewModelProvider.AndroidViewModelFactory(app)
        val vm = ViewModelProvider(compose.activity, factory)[LibraryViewModel::class.java]
        val today = vm.daysMatterClock.read().date
        val artist = DatabaseSeedLoader.loadSnapshot(app.assets).artists.first().copy(
            name = "今日测试艺人", birthday = today.minusYears(20).toString(),
        )
        runBlocking {
            dao.insertArtists(listOf(artist))
            repo.setFavorite(artist.id, "artist", true)
        }
        try {
            AppPreferences(app).apply {
                persistHomeGreeting(false)
                persistAnimations(false)
                persistHapticEnabled(false)
            }
            vm.selectDaysMatterDate(today.minusDays(1))
            compose.setContent { LibraryApp(vm, LibraryStartupState.Ready()) {} }
            compose.waitUntil(15_000) {
                compose.onAllNodes(hasText(artist.name)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(artist.name).assertIsDisplayed()
            compose.onNodeWithText("纪念日").assertDoesNotExist()
            compose.onNodeWithText("查看纪念日").assertDoesNotExist()
            compose.onRoot().performTouchInput { swipeDown() }
            compose.onNodeWithText("查看纪念日").performTouchInput { click(center) }
            find("今天 · 点击展开月历")
            assertEquals(today, vm.daysMatterCalendar.value.selected)
            assertTrue(awaitEvents(vm, today).favoriteBirthdays.any { it.id == artist.id })
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            find("纪念日")
            compose.onNodeWithText("查看纪念日").assertDoesNotExist()
            assertFalse(AppPreferences(app).shouldShowAnniversaryAlert(today.toString()))
            assertTrue(AppPreferences(app).shouldShowAnniversaryAlert(today.plusDays(1).toString()))
        } finally {
            runBlocking { repo.setFavorite(artist.id, "artist", false) }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun monthMarkersAndSelectionMatchTheBundledBirthdaysAndDebuts() {
        val app = compose.activity.application
        val db = LibraryDatabase.get(app)
        val seed = File("src/main/assets/kpop_data.json").inputStream().use(DatabaseSeedLoader::loadSnapshot)
        runBlocking { replaceAllDataWithSnapshot(db, seed) }
        AppPreferences(app).apply {
            persistHomeGreeting(false)
            persistAnimations(false)
            persistHapticEnabled(false)
        }
        val factory = ViewModelProvider.AndroidViewModelFactory(app)
        val vm = ViewModelProvider(compose.activity, factory)[LibraryViewModel::class.java]
        compose.setContent { LibraryApp(vm, LibraryStartupState.Ready()) {} }
        find("纪念日").performClick()
        compose.waitForIdle()

        // 2026 年 8 月的 1 日和 31 日分别在月历的第一行和第六行。
        val first = LocalDate.of(2026, 8, 1)
        val last = first.withDayOfMonth(31)
        compose.runOnIdle { vm.selectDaysMatterDate(first) }
        val initial = awaitEvents(vm, first)
        assertTrue(initial.birthdays.any { it.name == "Tiffany" })
        assertTrue(initial.debuts.any { it.name == "Red Velvet" })
        find(vm.daysMatterCalendar.value.dateLabel).performClick()
        compose.waitUntil(15_000) {
            compose.waitForIdle()
            vm.monthEventDays.value?.first == YearMonth.from(first)
        }
        assertTrue(vm.monthEventDays.value!!.second.containsAll(listOf(1, 31)))
        compose.onNodeWithText("1").assertIsSelected()
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(86f) }
        compose.onNodeWithText("2026年9月").assertIsDisplayed()
        compose.onNodeWithContentDescription("上个月").performTouchInput { click(center) }
        compose.onNodeWithText("31").performTouchInput { click(center) }
        val events = awaitEvents(vm, last)
        assertTrue(events.birthdays.any { it.name == "Wonyoung" && it.age == 22 })

        find(vm.daysMatterCalendar.value.dateLabel).performClick()
        compose.onNodeWithText("31").assertIsSelected()
        compose.onRoot().performTouchInput { swipeRight(startX = 2f, endX = width - 2f, durationMillis = 400) }
        find(vm.daysMatterCalendar.value.dateLabel)
        assertEquals(last, vm.daysMatterCalendar.value.selected)

        val leap = LocalDate.of(2028, 2, 29)
        compose.runOnIdle { vm.selectDaysMatterDate(leap) }
        assertTrue(awaitEvents(vm, leap).birthdays.any { it.name == "Yoojin" })
        find(vm.daysMatterCalendar.value.dateLabel).performClick()
        compose.onNodeWithText("29").assertIsSelected()
        compose.onNodeWithText("今天").performTouchInput { click(center) }
        find("今天 · 点击展开月历")
    }
}
