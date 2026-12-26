package com.kpoplibrary.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.ViewModelProvider
import com.kpoplibrary.data.LibraryRoomTestApplication
import com.kpoplibrary.data.LibraryStartupState
import com.kpoplibrary.ui.AppPreferences
import com.kpoplibrary.ui.LibraryApp
import com.kpoplibrary.ui.LibraryViewModel
import com.kpoplibrary.ui.createLibraryComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34], qualifiers = "w192dp-h192dp-round-mdpi")
class HomeNavigationTest {
    @get:Rule val compose = createLibraryComposeRule()

    private fun launch(animations: Boolean = false): LibraryViewModel {
        AppPreferences(compose.activity).apply {
            persistAnimations(animations)
            persistHapticEnabled(false)
            persistHomeNames(false)
        }
        // Robolectric 为每个用例新建 Application，避免默认工厂沿用上一轮的偏好设置。
        val factory = ViewModelProvider.AndroidViewModelFactory(compose.activity.application)
        val vm = ViewModelProvider(compose.activity, factory)[LibraryViewModel::class.java]
        compose.setContent { LibraryApp(vm, LibraryStartupState.Ready()) {} }
        compose.waitForIdle()
        return vm
    }

    private fun hero() = compose.onNodeWithTag(HERO_KEY)
    private fun search() = compose.onNodeWithText("搜索")
    private fun back() {
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun partialFingerScrollKeepsBothRegionsOnScreenAndBackRestoresOffset() {
        val vm = launch()
        val visit = requireNotNull(vm.homeGreeting.visit)
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val start = hero().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(root.height, start.height, 2f)
        assertEquals(root.center.x, start.center.x, 1f)
        compose.onNodeWithTag("greeting-lines").assertIsDisplayed()
        compose.onNodeWithText("K-POP Library").assertDoesNotExist()
        search().assertIsNotDisplayed()
        // Pause before lifting so fling does not add any distance.
        hero().performTouchInput {
            down(Offset(center.x, height * .80f))
            repeat(8) { moveBy(Offset(0f, -height * .075f), 40L) }
            advanceEventTime(160)
            up()
        }
        val mid = hero().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("remaining hero=$mid, root=$root", mid.height / start.height in .25f..0.8f)
        val searchY = search().assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.y
        compose.mainClock.advanceTimeBy(1500L)
        assertEquals(searchY, search().fetchSemanticsNode().boundsInRoot.center.y, 1f)
        search().performClick()
        compose.onNodeWithText("搜索资料库").assertIsDisplayed()
        back()
        assertEquals(searchY, search().assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.y, 2f)
        assertSame(visit, vm.homeGreeting.visit)
        compose.onRoot().performTouchInput { swipe(Offset(center.x, top), Offset(center.x, bottom)) }
        assertEquals("returned ${hero().fetchSemanticsNode().boundsInRoot}", start.height,
            hero().fetchSemanticsNode().boundsInRoot.height, 2f)
        assertEquals(0L, visit.animation.millis)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun rotaryMovesTheSameListWithoutChangingTheGreeting() {
        val vm = launch()
        val initial = requireNotNull(vm.homeGreeting.visit)
        val height = hero().fetchSemanticsNode().boundsInRoot.height
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(86f) }
        compose.mainClock.advanceTimeBy(1200L)
        val remaining = hero().fetchSemanticsNode().boundsInRoot.height
        assertTrue("rotary moved from $height to $remaining", remaining in 1f..(height - 10f))
        search().assertIsDisplayed()
        assertSame(initial, vm.homeGreeting.visit)
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(-110f) }
        compose.mainClock.advanceTimeBy(1200L)
        assertEquals(height, hero().fetchSemanticsNode().boundsInRoot.height, 2f)
    }

    @Test
    fun onlyTheCenterPagePlaysAndBothSideTripsKeepTheVisit() {
        compose.mainClock.autoAdvance = false
        val vm = launch(animations = true)
        compose.runOnIdle { compose.activity.window.decorView.dispatchWindowFocusChanged(true) }
        fun settle() {
            repeat(3) {
                compose.mainClock.advanceTimeBy(400L)
                compose.waitForIdle()
            }
        }
        settle()
        val initial = requireNotNull(vm.homeGreeting.visit)
        val greeting = requireNotNull(initial.shownId)
        assertTrue(initial.animation.millis > 0L)
        fun move(right: Boolean) {
            compose.onRoot().performTouchInput {
                val leftSide = Offset(width * .18f, center.y)
                val rightSide = Offset(width * .87f, center.y)
                if (right) swipe(leftSide, rightSide, 300L) else swipe(rightSide, leftSide, 300L)
            }
            settle()
        }
        fun checkPaused(): Long {
            val elapsed = initial.animation.millis
            settle()
            assertEquals(elapsed, initial.animation.millis)
            return elapsed
        }
        move(true)
        compose.onNodeWithText("标签探索库").assertIsDisplayed()
        val left = checkPaused()
        move(false)
        hero().assertIsDisplayed()
        assertTrue(initial.animation.millis > left)
        move(false)
        compose.onNodeWithText("按世代浏览").assertIsDisplayed()
        val right = checkPaused()
        move(true)
        hero().assertIsDisplayed()
        assertTrue(initial.animation.millis > right)
        assertSame(initial, vm.homeGreeting.visit)
        assertEquals(greeting, initial.shownId)
    }

    @Test
    fun existingSettingsCanRemoveHeroAndRestoreTheOriginalList() {
        launch()
        fun open(label: String) {
            val vertical = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            compose.onNode(hasScrollToIndexAction() and vertical).performScrollToNode(hasText(label))
            compose.onNodeWithText(label).assertIsDisplayed().performClick()
        }
        open("设置")
        open("首页管理")
        open("首页问候")
        assertFalse(AppPreferences(compose.activity).homeGreeting)
        back()
        compose.onNodeWithText("首页管理").assertIsDisplayed()
        compose.onNodeWithText("首页问候已关闭").assertIsDisplayed()
        back()
        hero().assertDoesNotExist()
        compose.onNodeWithText("K-POP Library").assertIsDisplayed()
        search().assertIsDisplayed()
    }
}
