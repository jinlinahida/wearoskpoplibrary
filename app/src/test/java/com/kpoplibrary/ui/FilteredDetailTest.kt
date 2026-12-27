package com.kpoplibrary.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.navigation.NavHostController
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.kpoplibrary.data.LibraryRoomTestApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34], qualifiers = "w192dp-h192dp-round-mdpi")
class FilteredDetailTest {
    @get:Rule val compose = createLibraryComposeRule()

    private val composedTargets = mutableListOf<String>()

    private fun show(visible: () -> Flow<Boolean>, label: () -> String = { "目标详情" }) {
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                CompositionLocalProvider(LocalAnimationsEnabled provides false, LocalHapticEnabled provides false) {
                    AppScaffold {
                        val nav = rememberSwipeDismissableNavController()
                        FilteredDetail(visible(), nav) {
                            val target = label()
                            SideEffect { composedTargets += target }
                            Text(target)
                        }
                    }
                }
            }
        }
    }

    private fun assertLoading() {
        compose.onNodeWithText("当前内容被筛选隐藏").assertDoesNotExist()
        compose.onNodeWithText("返回").assertDoesNotExist()
        compose.onNodeWithText("目标详情").assertDoesNotExist()
        compose.onNodeWithText("正在加载…").assertExists()
    }

    private fun emit(flow: MutableSharedFlow<Boolean>, value: Boolean) {
        compose.runOnIdle { check(flow.tryEmit(value)) }
        compose.waitForIdle()
    }

    @Test
    fun pendingResultShowsLoadingUntilAllowed() {
        val visibility = MutableSharedFlow<Boolean>(replay = 1)
        show({ visibility })

        assertLoading()
        assertTrue(composedTargets.isEmpty())
        emit(visibility, true)
        compose.onNodeWithText("目标详情").assertIsDisplayed()
        compose.onNodeWithText("正在加载…").assertDoesNotExist()
        compose.onNodeWithText("当前内容被筛选隐藏").assertDoesNotExist()
        compose.onNodeWithText("返回").assertDoesNotExist()
    }

    @Test
    fun hiddenResultNeverComposesContentAndReturnsToSource() {
        val visibility = MutableSharedFlow<Boolean>(replay = 1)
        lateinit var nav: NavHostController
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                CompositionLocalProvider(LocalAnimationsEnabled provides false, LocalHapticEnabled provides false) {
                    AppScaffold {
                        nav = rememberSwipeDismissableNavController()
                        SwipeDismissableNavHost(navController = nav, startDestination = "source") {
                            composable("source") { Text("来源页") }
                            composable("detail") {
                                FilteredDetail(visibility, nav) {
                                    SideEffect { composedTargets += "目标详情" }
                                    Text("目标详情")
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.runOnIdle { nav.navigate("detail") }
        assertLoading()
        emit(visibility, false)
        compose.onNodeWithText("当前内容被筛选隐藏").assertExists()
        compose.onNodeWithText("正在加载…").assertDoesNotExist()
        compose.onNodeWithText("目标详情").assertDoesNotExist()
        assertTrue(composedTargets.isEmpty())
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("返回"))
        compose.onNodeWithText("返回").assertIsDisplayed().performClick()
        compose.onNodeWithText("来源页").assertIsDisplayed()
        compose.runOnIdle { assertEquals("source", nav.currentDestination?.route) }
    }

    @Test
    fun updatesVisibilityOnTheSameFlow() {
        val visibility = MutableSharedFlow<Boolean>(replay = 1)
        show({ visibility })
        assertLoading()
        emit(visibility, true)
        compose.onNodeWithText("目标详情").assertIsDisplayed()
        compose.onNodeWithText("当前内容被筛选隐藏").assertDoesNotExist()
        emit(visibility, false)
        compose.onNodeWithText("当前内容被筛选隐藏").assertExists()
        compose.onNodeWithText("目标详情").assertDoesNotExist()
        emit(visibility, true)
        compose.onNodeWithText("目标详情").assertIsDisplayed()
        compose.onNodeWithText("当前内容被筛选隐藏").assertDoesNotExist()
        compose.onNodeWithText("正在加载…").assertDoesNotExist()
    }

    private fun switchTargets(initialA: Boolean) {
        val a = MutableSharedFlow<Boolean>(replay = 1)
        val b = MutableSharedFlow<Boolean>(replay = 1)
        var current: Flow<Boolean> by mutableStateOf(a)
        var label by mutableStateOf("目标 A")
        show({ current }, { label })
        emit(a, initialA)
        if (initialA) compose.onNodeWithText("目标 A").assertIsDisplayed()
        else compose.onNodeWithText("当前内容被筛选隐藏").assertExists()

        compose.runOnIdle { current = b; label = "目标 B" }
        assertLoading()
        compose.onNodeWithText("目标 A").assertDoesNotExist()
        compose.onNodeWithText("目标 B").assertDoesNotExist()
        emit(a, !initialA)
        assertLoading()
        emit(b, true)
        compose.onNodeWithText("目标 B").assertIsDisplayed()
        compose.onNodeWithText("当前内容被筛选隐藏").assertDoesNotExist()
        compose.onNodeWithText("正在加载…").assertDoesNotExist()
        assertEquals(if (initialA) listOf("目标 A", "目标 B") else listOf("目标 B"), composedTargets.distinct())
    }

    @Test fun switchingFromAllowedTargetResetsState() = switchTargets(initialA = true)
    @Test fun switchingFromHiddenTargetResetsState() = switchTargets(initialA = false)

    @Test
    fun ordinaryRecompositionKeepsTheCurrentResult() {
        val visibility = MutableSharedFlow<Boolean>(replay = 1)
        var label by mutableStateOf("目标 A")
        show({ visibility }, { label })
        emit(visibility, true)
        compose.onNodeWithText("目标 A").assertIsDisplayed()
        compose.runOnIdle { label = "目标 A 更新" }
        compose.onNodeWithText("目标 A 更新").assertIsDisplayed()
        compose.onNodeWithText("正在加载…").assertDoesNotExist()
        compose.onNodeWithText("当前内容被筛选隐藏").assertDoesNotExist()
    }
}
