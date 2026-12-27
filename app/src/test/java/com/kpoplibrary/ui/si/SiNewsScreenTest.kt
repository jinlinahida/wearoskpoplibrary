package com.kpoplibrary.ui.si

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiNewsFeed
import com.kpoplibrary.si.SiNewsFeedResult
import com.kpoplibrary.si.SiNewsStage
import com.kpoplibrary.si.verifiedDigest
import com.kpoplibrary.ui.KPopTheme
import com.kpoplibrary.ui.ThemeColor
import com.kpoplibrary.ui.createLibraryComposeRule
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
@Config(sdk = [34])
class SiNewsScreenTest {
    @get:Rule val compose = createLibraryComposeRule()

    private fun scrollTo(label: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).assertIsDisplayed()
    }

    @Test
    fun viewsAndDetailBackAreLocalAndOnlyPreviewTitlesAreOnList() {
        val result = verifiedDigest()
        var calls = 0
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                val nav = rememberSwipeDismissableNavController()
                SwipeDismissableNavHost(navController = nav, startDestination = "si_news") {
                    composable("si_news") {
                        SiNewsList(SiNewsUiState.Ready(result, false), "GIRL", true, { calls++ }, {}, {}) {
                            nav.navigate("detail/$it")
                        }
                    }
                    composable("detail/{id}") {
                        SiNewsDetail(result, it.arguments!!.getString("id")!!) { nav.popBackStack() }
                    }
                }
            }
        }
        compose.onNodeWithText("全部").assertIsSelected()
        compose.onNodeWithText("资讯").performClick()
        compose.onNodeWithText("资讯").assertIsSelected()
        scrollTo("星屿团官宣春季巡演")
        compose.onAllNodesWithText("星屿团否认演出阵容变化").assertCountEquals(0)
        scrollTo("吃瓜")
        compose.onNodeWithText("吃瓜").performClick()
        compose.onNodeWithText("吃瓜").assertIsSelected()
        scrollTo("星屿团否认演出阵容变化")
        compose.onAllNodesWithText("全员照常出席。", substring = true).assertCountEquals(0)
        compose.onNodeWithText("星屿团否认演出阵容变化").performClick()
        compose.waitForIdle()
        scrollTo("全员照常出席。[1]")
        scrollTo("最新回应")
        scrollTo("[1] 星屿团否认演出阵容变化")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("星屿团否认演出阵容变化").assertIsDisplayed()
        scrollTo("吃瓜")
        compose.onNodeWithText("吃瓜").assertIsSelected()
        assertEquals(0, calls)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [33], qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun longHeadlinesAndCitedParagraphsWrapCompletelyOnSmallScreens() {
        val initial = verifiedDigest()
        val item = initial.sorted(SiNewsFeed.NEWS).single()
        val title = "星屿团官宣春季巡演首站和开票时间，公布特别舞台安排"
        val body = "本次巡演从一月开始，首演将带来全新编排。主办方同步公布了售票日期和各场次时间。"
        val story = item.copy(title = title, latest = item.latest.copy(text = body))
        val digest = initial.copy(items = listOf(story))
        compose.setContent {
            var key by remember { mutableStateOf<String?>(null) }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.2f)) {
                KPopTheme(ThemeColor.PURPLE) {
                    if (key == null) SiNewsList(SiNewsUiState.Ready(digest, false), null, true, {}, {}, {}) { key = it }
                    else SiNewsDetail(digest, key!!) { key = null }
                }
            }
        }
        fun checkComplete(text: String) {
            scrollTo(text)
            val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts) }
            val layout = layouts.single()
            assertFalse(text, layout.hasVisualOverflow)
            assertTrue(layout.lineCount > 2)
            assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1))
            assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
        }
        checkComplete(title)
        compose.onNodeWithText(title).performClick()
        compose.waitForIdle()
        checkComplete(title)
        checkComplete("${body}[1]")
        scrollTo("来源")
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun smallRoundWatchAllowsAllViewsAndRefresh() = checkWatchLayout()

    @Test
    @Config(qualifiers = "w227dp-h227dp-round-xhdpi")
    fun largeRoundWatchAllowsAllViewsAndRefresh() = checkWatchLayout()

    @Test
    @Config(qualifiers = "w200dp-h200dp-notround-mdpi")
    fun squareWatchAllowsAllViewsAndRefresh() = checkWatchLayout()

    private fun checkWatchLayout() {
        var attempts = 0
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                SiNewsList(SiNewsUiState.Empty, "BOY", true, { attempts++ }, {}, {}, {})
            }
        }
        compose.onNodeWithText("全部").assertIsSelected()
        compose.onNodeWithText("资讯").assertIsDisplayed()
        compose.onNodeWithText("吃瓜").assertIsDisplayed().performClick()
        compose.onNodeWithText("吃瓜").assertIsSelected()
        scrollTo("仅男团 · 尚未更新")
        scrollTo("每次最多 2 次独立搜索和 1 次摘要生成，按服务商规则计费")
        scrollTo("刷新全部")
        assertEquals(0, attempts)
        compose.onNodeWithText("刷新全部").performClick()
        assertEquals(1, attempts)
    }

    @Test
    fun compactLargeTextSelectorAllowsSwitching() {
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                var current by remember { mutableStateOf<SiNewsFeed?>(null) }
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.8f)) {
                    Box(Modifier.width(140.dp)) { FeedTabs(current) { current = it } }
                }
            }
        }
        compose.onNodeWithText("全部 ▾").performClick()
        compose.onNodeWithText("资讯").assertIsDisplayed()
        compose.onNodeWithText("吃瓜").performClick()
        compose.onNodeWithText("吃瓜 ▾").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-xhdpi")
    fun refreshFromBottomShowsTheFirstResultAndKeepsTheSelectedTab() {
        var state by mutableStateOf<SiNewsUiState>(SiNewsUiState.Empty)
        var requests = 0
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                SiNewsList(state, null, true, {
                    requests++
                    state = SiNewsUiState.Refreshing(SiNewsStage.SEARCHING)
                }, {}, {}, {})
            }
        }
        compose.onNodeWithText("资讯").performClick()
        scrollTo("刷新全部")
        compose.onNodeWithText("刷新全部").performClick()
        compose.onNodeWithText("查找近期资讯").assertIsDisplayed()
        compose.runOnIdle { state = SiNewsUiState.Ready(verifiedDigest(), false) }
        compose.onNodeWithText("资讯").assertIsSelected()
        compose.onNodeWithText("星屿团官宣春季巡演").assertIsDisplayed()
        assertEquals(1, requests)
    }

    @Test
    fun retryAndCancelDisplayOnlyActiveStageAndRestoreFailure() {
        val failed = SiNewsUiState.Error(SiError(SiErrorCode.TIMEOUT, "刷新超时，请重试"))
        var requests = 0
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                var state by remember { mutableStateOf<SiNewsUiState>(failed) }
                SiNewsList(state, null, true, {
                    requests++
                    state = SiNewsUiState.Refreshing(SiNewsStage.SEARCHING)
                }, { state = failed }, {}, {})
            }
        }
        scrollTo("刷新超时，请重试")
        scrollTo("重试")
        compose.onNodeWithText("重试").performClick()
        scrollTo("查找近期资讯")
        compose.onAllNodesWithText("整理动态").assertCountEquals(0)
        scrollTo("取消")
        compose.onNodeWithText("取消").performClick()
        scrollTo("刷新超时，请重试")
        assertEquals(1, requests)
    }

    @Test
    fun showsRetainedTimeAndSeparateEmptyAndFailureStates() {
        val digest = verifiedDigest()
        val news = SiNewsFeed.NEWS
        val discussion = SiNewsFeed.DISCUSSION
        val newsState = digest.groups.getValue(news).copy(result = SiNewsFeedResult.NO_NEW_ITEMS)
        val discussionState = digest.groups.getValue(discussion).copy(
            result = SiNewsFeedResult.UNVERIFIED, failure = "来源缺少日期",
        )
        var state by mutableStateOf<SiNewsUiState>(SiNewsUiState.Ready(
            digest.copy(groups = mapOf(news to newsState, discussion to discussionState)), false,
        ))
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) { SiNewsList(state, null, true, {}, {}, {}, {}) }
        }
        scrollTo("全部 · 上次刷新 14:00")
        scrollTo("资讯 · 本次暂无新增，沿用 14:00")
        scrollTo("吃瓜无法核实 · 来源缺少日期")
        compose.runOnIdle {
            state = SiNewsUiState.Ready(digest.copy(
                items = digest.sorted(discussion),
                groups = mapOf(news to newsState, discussion to discussionState),
            ), false)
        }
        scrollTo("近 7 天暂无可核实资讯")
        compose.onAllNodesWithText("资讯 · 本次暂无新增，沿用 14:00").assertCountEquals(0)
    }

    @Test
    fun expiredDetailHasReturnActionAndNoStaleBody() {
        var returned = false
        compose.setContent { KPopTheme(ThemeColor.PURPLE) { SiNewsDetail(null, "expired") { returned = true } } }
        compose.onNodeWithText("这条动态已失效，请返回列表").assertIsDisplayed()
        compose.onNodeWithText("返回列表").performClick()
        assertEquals(true, returned)
    }
}
