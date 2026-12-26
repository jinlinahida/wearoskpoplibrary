package com.kpoplibrary.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.kpoplibrary.data.LibraryRoomTestApplication
import java.time.LocalDate
import java.time.YearMonth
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
@Config(application = LibraryRoomTestApplication::class, sdk = [33], qualifiers = "w192dp-h192dp-round-xhdpi")
class WearMiniCalendarTest {
    @get:Rule val compose = createLibraryComposeRule()

    private val today = LocalDate.of(2026, 8, 2)
    private var month by mutableStateOf(YearMonth.from(today))
    private var selection by mutableStateOf(today)
    private var closed = 0

    private fun open(scale: Float = 1f, round: Boolean = true, rotary: Boolean = false) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density * scale, density.fontScale * scale),
                LocalRoundMode provides round,
                LocalRotaryEnabled provides rotary,
                LocalHapticEnabled provides false,
                LocalAnimationsEnabled provides false,
            ) {
                KPopTheme(ThemeColor.PURPLE) {
                    WearMiniCalendar(
                        viewingMonth = month, selectedDate = selection, today = today,
                        eventDays = setOf(1, 2, 29, 31),
                        onSelectDate = { selection = it },
                        onPreviousMonth = { month = month.minusMonths(1) },
                        onNextMonth = { month = month.plusMonths(1) },
                        onResetToday = { selection = today },
                        onDismiss = { closed++ },
                    )
                }
            }
        }
    }

    // 同时校验实际字形的布局结果和圆形表盘裁切范围，不能只检查控件已经进入组合。
    private fun checkLayout(round: Boolean) {
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val radius = minOf(screen.width, screen.height) / 2
        val labels = listOf("${month.year}年${month.monthValue}月", "日", "一", "二", "三", "四", "五", "六", "今天", "关闭")
        val texts = labels + (1..month.lengthOfMonth()).map(Int::toString)
        val bounds = texts.associateWith { text ->
            val node = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
            val result = mutableListOf<TextLayoutResult>()
            compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!(result) }
            val layout = result.single()
            assertFalse("$text 实际排版 ${layout.multiParagraph.width} × ${layout.multiParagraph.height}，可用区域 ${layout.size}", layout.hasVisualOverflow)
            val box = node.boundsInRoot
            if (round) {
                listOf(box.topLeft, box.topRight, box.bottomLeft, box.bottomRight).forEach { corner ->
                    assertTrue("$text 在表盘边缘 $box", (corner - screen.center).getDistance() <= radius)
                }
            }
            box
        }
        val arrows = listOf("上个月", "下个月").map {
            val box = compose.onNodeWithContentDescription(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            if (round) {
                assertTrue("$it 被圆屏裁切", (box.center - screen.center).getDistance() + box.width / 2 <= radius)
            }
            box
        }
        val widgets = bounds.values + arrows
        widgets.forEachIndexed { index, a ->
            for (b in widgets.drop(index + 1)) assertFalse("月历元素重叠 $a $b", a.overlaps(b))
        }
        val dates = (1..month.lengthOfMonth()).map {
            compose.onNodeWithText(it.toString()).fetchSemanticsNode().boundsInRoot
        }
        val buttons = listOf("今天", "关闭").map { compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot }
        dates.forEachIndexed { index, box ->
            assertTrue("日期点击区过小", box.width > 0 && box.height > 0)
            for (other in dates.drop(index + 1) + buttons + arrows) assertFalse(box.overlaps(other))
        }
    }

    @Test
    fun sixWeekMonthFitsRoundScreenAtLargeScaleEvenWithSquareLayoutSelected() {
        open(scale = 1.1f, round = false)
        checkLayout(round = true)
        compose.onNodeWithContentDescription("2026年8月2日，今天，有纪念日").assertIsSelected()
        for (day in listOf(1, 2, 8, 23, 29, 30, 31)) {
            compose.onNodeWithText(day.toString()).performTouchInput { click(center) }
            compose.onNodeWithText(day.toString()).assertIsSelected()
            assertEquals(today.withDayOfMonth(day), selection)
        }
        compose.onNodeWithText("今天").performTouchInput { click(center) }
        compose.onNodeWithText("关闭").performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals(today, selection)
        assertEquals(1, closed)
    }

    @Test
    @Config(qualifiers = "w160dp-h160dp-round-xhdpi")
    fun yearBoundaryAndLeapDayFitSmallRoundScreen() {
        month = YearMonth.of(2027, 12)
        open()
        checkLayout(round = true)
        compose.onNodeWithContentDescription("下个月").performTouchInput { click(center) }
        compose.onNodeWithText("2028年1月").assertIsDisplayed()
        compose.onNodeWithContentDescription("下个月").performClick()
        compose.onNodeWithText("29").performClick()
        compose.waitForIdle()
        assertEquals(LocalDate.of(2028, 2, 29), selection)
        checkLayout(round = true)
        compose.onNodeWithContentDescription("上个月").performTouchInput { click(center) }
        compose.onNodeWithText("2028年1月").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w200dp-h216dp-notround-mdpi")
    @OptIn(ExperimentalTestApi::class)
    fun fourWeekMonthAndRotaryNavigationFitRectangularWatch() {
        month = YearMonth.of(2026, 2)
        open(round = false, rotary = true)
        checkLayout(round = false)
        compose.onNodeWithText("29").assertDoesNotExist()
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(42f) }
        compose.onNodeWithText("2026年3月").assertIsDisplayed()
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(-42f) }
        compose.onNodeWithText("2026年2月").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w160dp-h160dp-round-xhdpi")
    fun dateCardFitsWholeDateAndHintWithLargeTextAndNoMarquee() {
        val date = LocalDate.of(2026, 12, 25)
        var state by mutableStateOf(DaysMatterCalendar(date))
        var clicked = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(2.2f, 1.1f),
                LocalAnimationsEnabled provides false,
                LocalHapticEnabled provides false,
            ) {
                KPopTheme(ThemeColor.PURPLE) {
                    Box(
                        Modifier.fillMaxSize().padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        DaysDateCard(state) { clicked++ }
                    }
                }
            }
        }
        for (selected in listOf(date, date.plusYears(1))) {
            compose.runOnIdle { state = state.select(selected) }
            val hint = if (selected == date) "今天 · 点击展开月历" else "点击展开月历"
            val label = state.dateLabel
            for (text in listOf(label, hint)) {
                val node = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                val result = mutableListOf<TextLayoutResult>()
                compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!(result) }
                assertFalse("$text 日期卡片溢出", result.single().hasVisualOverflow)
                assertEquals(1, result.single().lineCount)
            }
            compose.onNodeWithText(label).performClick()
        }
        compose.waitForIdle()
        assertEquals(2, clicked)
    }
}
