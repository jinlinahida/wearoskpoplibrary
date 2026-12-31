package com.kpoplibrary.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.ViewModelProvider
import com.kpoplibrary.data.LibraryRoomTestApplication
import com.kpoplibrary.data.LibraryStartupState
import com.kpoplibrary.ui.home.HomeFeature
import com.kpoplibrary.ui.home.HomeLayout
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
@Config(application = LibraryRoomTestApplication::class, sdk = [34], qualifiers = "w192dp-h192dp-round-mdpi")
class SettingsNavigationTest {
    @get:Rule val compose = createLibraryComposeRule()

    private fun openMenu(): LibraryViewModel {
        AppPreferences(compose.activity).apply {
            persistAnimations(false)
            persistHapticEnabled(false)
            persistHomeGreeting(false)
        }
        // Robolectric 为每个用例新建 Application，避免默认工厂沿用上一轮的偏好设置。
        val factory = ViewModelProvider.AndroidViewModelFactory(compose.activity.application)
        val vm = ViewModelProvider(compose.activity, factory)[LibraryViewModel::class.java]
        compose.setContent { LibraryApp(vm, LibraryStartupState.Ready()) {} }
        click("设置")
        return vm
    }

    private fun find(label: String) = compose.run {
        waitForIdle()
        val vertical = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        onNode(hasScrollToIndexAction() and vertical).performScrollToNode(hasText(label))
        onNodeWithText(label).assertIsDisplayed()
    }

    private fun click(label: String) {
        find(label).performClick()
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun displayAndContentChoicesPersistAndUpdateTheMenu() {
        val vm = openMenu()
        click("外观与显示")
        click("屏幕形态")
        find("自动检测").assertIsSelected()
        click("方屏模式")
        find("方屏模式").assertIsSelected()
        click("返回外观与显示")
        click("显示大小")
        click("大")
        back()
        click("主题颜色")
        click("蓝色")
        find("蓝色").assertIsSelected()
        back()
        click("返回设置")
        compose.onNodeWithText("方屏 · 大 · 蓝色").assertIsDisplayed()
        click("内容筛选")
        click("仅女团")
        find("仅女团").assertIsSelected()
        assertEquals("GIRL", vm.contentGroupType.value)
        click("国际（五代）")
        back()
        compose.onNodeWithText("仅女团 · 国际五代").assertIsDisplayed()
        click("内容筛选")
        find("仅女团").assertIsSelected()
        find("国际（五代）").assertIsSelected()
        val saved = AppPreferences(compose.activity.application)
        assertEquals(ScreenMode.SQUARE, saved.screenMode)
        assertEquals("大", saved.scale)
        assertEquals(ThemeColor.BLUE, saved.themeColor)
        assertTrue(saved.generationInternational)
    }

    @Test
    @Config(qualifiers = "w200dp-h200dp-notround-mdpi")
    fun interactionOptionsAndEdgeSwipeReturnToTheMenu() {
        openMenu()
        click("交互与触感")
        find("触觉反馈").assertIsOff()
        click("触觉反馈")
        click("强劲")
        find("强劲").assertIsSelected()
        click("表冠滚动")
        val saved = AppPreferences(compose.activity)
        assertFalse(saved.rotaryEnabled)
        assertTrue(saved.hapticEnabled)
        assertEquals(HapticIntensity.STRONG, saved.hapticIntensity)
        compose.onRoot().performTouchInput {
            swipe(Offset(2f, center.y), Offset(width - 2f, center.y), durationMillis = 230)
        }
        compose.waitForIdle()
        compose.onNodeWithText("表冠滚动与振动反馈").assertIsDisplayed()
        click("交互与触感")
        find("表冠滚动").assertIsOff()
        click("触觉反馈")
        assertFalse(AppPreferences(compose.activity).hapticEnabled)
    }

    @Test
    fun existingToolsOpenDirectlyAndNestedBackKeepsTheMenuPosition() {
        openMenu()
        click("SI 设置")
        find("添加配置")
        click("SI 用量")
        // 既可从空的用量页返回，也可从已有本地请求记录的用量页返回。
        find("今日")
        click("近 7 天")
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("近 7 天") and isNotEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        find("本机统计，不是服务商账单")
        click("返回 SI 设置")
        find("添加配置")
        click("返回设置")
        compose.onNodeWithText("服务商、配对与用量").assertIsDisplayed()
        click("数据库管理")
        find("导出数据库")
        find("导入数据库")
        click("返回设置")
        compose.onNodeWithText("导入或导出资料").assertIsDisplayed()
        click("关于应用")
        find("关于应用")
        find("K-POP Library")
        find("当前版本")
        find(com.kpoplibrary.BuildConfig.VERSION_NAME)
        find("开发者")
        find("Glorious Aster")
        find("All for hearts2hearts")
        find("免责声明")
        find("数据与版权声明")
        find("应用代码采用 Apache 2.0 许可。")
        click("返回设置")
        compose.onNodeWithText("版本与开源许可").assertIsDisplayed()
        click("返回首页")
        compose.onNodeWithText("设置").assertIsDisplayed()
    }

    @Test
    fun displayTogglesPersistAcrossVisits() {
        openMenu()
        click("外观与显示")
        click("圆屏缩放")
        click("保持亮屏")
        click("返回设置")
        val saved = AppPreferences(compose.activity)
        assertFalse(saved.listScaling)
        assertTrue(saved.keepScreenOn)
        click("外观与显示")
        find("圆屏缩放").assertIsOff()
        click("保持亮屏")
        assertFalse(AppPreferences(compose.activity).keepScreenOn)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [33], qualifiers = "zh-rCN-w192dp-h192dp-round-xhdpi")
    fun dragHandleReordersTheHomeListWithoutTogglingVisibility() {
        openMenu()
        click("首页管理")
        click("功能排序与显隐")
        find("搜索")
        val handle = compose.onNodeWithContentDescription("移动搜索").assertIsDisplayed()
        val from = handle.fetchSemanticsNode().boundsInRoot.center
        val to = compose.onNodeWithContentDescription("移动SI 资讯").fetchSemanticsNode().boundsInRoot.center
        handle.performTouchInput {
            down(center)
            moveBy((to - from) * .28f, delayMillis = 50)
        }
        compose.mainClock.advanceTimeByFrame()
        handle.performTouchInput {
            repeat(5) { moveBy((to - from) * .15f, delayMillis = 40) }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        val saved = AppPreferences(compose.activity).homeLayout
        assertEquals("拖动 $from → $to", listOf(HomeFeature.NEWS, HomeFeature.SEARCH), saved.order.take(2))
        assertTrue(saved.hidden.isEmpty())
        click("返回首页管理")
        click("返回设置")
        click("返回首页")
        // 从设置回到首页保留了原来的滚动位置。滚动到首个可排序入口，再比较两张卡片的位置。
        val vertical = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        compose.onNode(hasScrollToIndexAction() and vertical).performScrollToIndex(2)
        compose.waitForIdle()
        val news = compose.onNodeWithText("SI 资讯").assertIsDisplayed().fetchSemanticsNode()
        val search = compose.onNodeWithText("搜索").assertIsDisplayed().fetchSemanticsNode()
        assertTrue(news.boundsInRoot.center.y < search.boundsInRoot.center.y)
    }

    @Test
    fun homeOrderAndVisibilityPersistAndCanBeRestoredEvenWhenEmpty() {
        openMenu()
        click("首页管理")
        click("功能排序与显隐")
        find("搜索")
        val move = compose.onNodeWithContentDescription("移动搜索")
            .fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "下移" }
        compose.runOnIdle { assertTrue(move.action()) }
        assertEquals(HomeFeature.NEWS, AppPreferences(compose.activity).homeLayout.order.first())
        for (feature in HomeFeature.entries) {
            click(compose.activity.getString(feature.title))
        }
        val layout = AppPreferences(compose.activity).homeLayout
        assertTrue(layout.visible.isEmpty())
        click("返回首页管理")
        find("已显示 0 / 5 个入口")
        click("返回设置")
        click("返回首页")
        compose.onNodeWithText("搜索").assertDoesNotExist()
        click("设置")
        click("首页管理")
        click("功能排序与显隐")
        click("恢复默认布局")
        assertEquals(HomeLayout(), AppPreferences(compose.activity).homeLayout)
        back()
        back()
        back()
        find("搜索")
    }

    @Test
    fun calendarCanCloseAndReopenWithoutChangingDateWhenRotaryIsOff() {
        AppPreferences(compose.activity).persistRotaryEnabled(false)
        val vm = openMenu()
        click("返回首页")
        click("纪念日")
        val year = vm.daysMatterCalendar.value.today.year + 1
        val selected = LocalDate.of(year, 8, 1)
        compose.runOnIdle { vm.selectDaysMatterDate(selected) }
        find("${year}年8月1日")
        click("点击展开月历")
        compose.onNodeWithContentDescription("下个月").performClick()
        compose.onNodeWithText("${year}年9月").assertIsDisplayed()
        compose.onNodeWithText("关闭").performClick()
        assertEquals(selected, vm.daysMatterCalendar.value.selected)
        click("点击展开月历")
        compose.onNodeWithText("${year}年8月").assertIsDisplayed()
        compose.onNodeWithText("31").performClick()
        find("${year}年8月31日")
        assertEquals(selected.plusDays(30), vm.daysMatterCalendar.value.selected)
        click("点击展开月历")
        compose.onNodeWithText("今天").performClick()
        find("今天 · 点击展开月历")
        val reset = vm.daysMatterCalendar.value
        assertTrue(reset.followsToday)
        assertEquals(reset.today, reset.selected)
        assertEquals(YearMonth.from(reset.today), reset.month)
        compose.runOnIdle { vm.selectDaysMatterDate(selected) }
        click("回到今天")
        find("今天 · 点击展开月历")
        assertTrue(vm.daysMatterCalendar.value.followsToday)
    }
}
