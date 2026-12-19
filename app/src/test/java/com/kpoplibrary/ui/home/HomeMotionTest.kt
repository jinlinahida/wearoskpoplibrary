package com.kpoplibrary.ui.home

import android.content.Context
import android.os.PowerManager
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Text
import com.kpoplibrary.data.LibraryRoomTestApplication
import com.kpoplibrary.ui.KPopTheme
import com.kpoplibrary.ui.LocalAnimationsEnabled
import com.kpoplibrary.ui.ThemeColor
import com.kpoplibrary.ui.WearList
import com.kpoplibrary.ui.home.animation.LinePlayer
import com.kpoplibrary.ui.home.animation.LineProgram
import com.kpoplibrary.ui.home.greeting.GreetingContext
import java.time.LocalDateTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34], qualifiers = "w192dp-h192dp-round-mdpi")
class HomeMotionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun onlyVisibleInteractiveHomeTicksAndResumesWithoutResetting() {
        val player = LinePlayer(LineProgram.create(Random(43)))
        val now = LocalDateTime.of(2026, 12, 19, 11, 45)
        val visit = HomeVisit(player, 27, now, null, GreetingOptions(false, false, null))
        visit.words = GreetingContext(now, null, emoji = false)
        val power = compose.activity.getSystemService(Context.POWER_SERVICE) as PowerManager
        lateinit var list: ScalingLazyListState
        var active by mutableStateOf(true)
        var global by mutableStateOf(true)
        var local by mutableStateOf(true)
        var reduce by mutableStateOf(false)
        val shown = mutableListOf<String>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                CompositionLocalProvider(LocalAnimationsEnabled provides global, LocalReduceMotion provides reduce) {
                    AppScaffold {
                        list = rememberScalingLazyListState(initialCenterItemIndex = 0)
                        WearList(state = list, fullHeightHeader = true) {
                            item(key = HERO_KEY) {
                                GreetingHero(visit, { _, id -> shown += id }, list, active, local,
                                    Modifier.fillMaxWidth().fillParentMaxHeight())
                            }
                            repeat(3) { item { Text("更多", Modifier.fillParentMaxHeight(.5f)) } }
                        }
                    }
                }
            }
        }
        fun tick() {
            // Deliver pending layout and broadcast changes before advancing virtual frames.
            compose.waitForIdle()
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(350)
            compose.waitForIdle()
        }
        fun frozen() {
            tick()
            val paused = player.millis
            tick()
            assertEquals(paused, player.millis)
        }
        fun running() {
            tick()
            val at = player.millis
            tick()
            assertTrue("expected playback after $at, got ${player.millis}", player.millis - at in 200L..400L)
        }

        tick()
        compose.runOnIdle { compose.activity.window.decorView.dispatchWindowFocusChanged(true) }
        tick()
        compose.onNodeWithTag("greeting-lines").assertIsDisplayed()
        running()
        active = false
        frozen()
        active = true
        running()
        global = false
        frozen()
        global = true
        reduce = true
        frozen()
        reduce = false
        local = false
        frozen()
        compose.onNodeWithTag("greeting-lines").assertIsDisplayed()
        local = true
        running()
        compose.runOnIdle { shadowOf(power).turnScreenOn(false) }
        frozen()
        compose.runOnIdle { shadowOf(power).turnScreenOn(true) }
        running()
        val display = compose.activity.window.decorView.display
        compose.runOnIdle { shadowOf(display).setState(Display.STATE_DOZE) }
        frozen()
        compose.runOnIdle { shadowOf(display).setState(Display.STATE_DOZE_SUSPEND) }
        frozen()
        compose.runOnIdle { shadowOf(display).setState(Display.STATE_ON) }
        running()
        compose.runOnIdle { compose.activity.window.decorView.dispatchWindowFocusChanged(false) }
        frozen()
        compose.runOnIdle { compose.activity.window.decorView.dispatchWindowFocusChanged(true) }
        running()
        // The text may still be visible after the lines have scrolled away.
        compose.runOnIdle { list.dispatchRawDelta(110f) }
        frozen()
        compose.runOnIdle { list.dispatchRawDelta(130f) }
        frozen()
        compose.runOnIdle { list.dispatchRawDelta(-240f) }
        running()
        assertEquals(1, shown.toSet().size)
    }
}
