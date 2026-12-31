package com.kpoplibrary.ui.si

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.kpoplibrary.data.LibraryRoomTestApplication
import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiChatHistoryStore
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiHistoryTurn
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiUsageStore
import com.kpoplibrary.si.fakeSiClient
import com.kpoplibrary.si.saveTestProfile
import com.kpoplibrary.si.sseTextBody
import com.kpoplibrary.si.testHistoryCipher
import com.kpoplibrary.ui.KPopTheme
import com.kpoplibrary.ui.LocalAnimationsEnabled
import com.kpoplibrary.ui.LocalHapticEnabled
import com.kpoplibrary.ui.LocalRoundMode
import com.kpoplibrary.ui.ThemeColor
import com.kpoplibrary.ui.createLibraryComposeRule
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = LibraryRoomTestApplication::class, sdk = [33], qualifiers = "zh-rCN-w192dp-h192dp-round-xhdpi")
class SiHistoryScreenTest {
    @get:Rule val compose = createLibraryComposeRule()
    private val app get() = compose.activity.application
    private val transport = FakeSiTransport()
    private lateinit var store: SiChatHistoryStore
    private lateinit var settings: SiSettingsRepository
    private val list get() = compose.onNode(hasScrollToIndexAction())
    private val older = SiHistoryTurn(
        chatId = UUID.randomUUID(), turnId = 1, savedAt = 1798345800000L, artistId = null, artistName = null,
        question = "有哪些适合冬天的歌？", answer = "可以听听《Ditto》。", finishReason = SiFinishReason.STOP,
        citations = listOf(SiCitation("https://example.org/songs", "歌曲资料")),
    )

    @Before
    fun prepare() = runBlocking {
        store = SiChatHistoryStore(app, testHistoryCipher())
        store.clear(null)
        settings = SiSettingsRepository(app)
        settings.settings.first().profiles.forEach { settings.deleteProfile(it.id) }
    }

    private fun open(
        artistId: Long? = null, configured: Boolean = true, fontScale: Float = 1f,
        theme: ThemeColor = ThemeColor.PURPLE,
    ): SiAskViewModel {
        if (configured) runBlocking { settings.saveTestProfile() }
        val runner = SiRequestRunner(settings, SiUsageStore(app), fakeSiClient(transport), decryptKey = { "test" })
        val vm = SiAskViewModel(app, artistId, runner, historyStore = store) { SiAskArtist("IU", "context") }
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalHapticEnabled provides false, LocalAnimationsEnabled provides false,
                LocalRoundMode provides app.resources.configuration.isScreenRound,
            ) {
                KPopTheme(theme) {
                    AppScaffold {
                        val nav = rememberSwipeDismissableNavController()
                        SwipeDismissableNavHost(navController = nav, startDestination = "ask") {
                            composable("ask") {
                                SiAskScreen(vm, openSiSettings = {}) {
                                    nav.navigate(artistId?.let { "si_history?artistId=$it" } ?: "si_history")
                                }
                            }
                            siHistoryRoutes(nav) { store }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        return vm
    }

    private fun find(text: String, substring: Boolean = false) = compose.run {
        waitForIdle()
        list.performScrollToNode(hasText(text, substring = substring))
        onNodeWithText(text, substring = substring).assertIsDisplayed()
    }

    private fun awaitText(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun roundWelcomeAndChatOptionsOpenReadOnlyHistoryWithoutLosingTheCurrentChat() {
        runBlocking {
            store.save(older)
            store.save(older.copy(turnId = 2, question = "谁唱的？", answer = "NewJeans。", citations = emptyList()))
        }
        val vm = open()
        compose.onNodeWithContentDescription("历史记录").assertIsDisplayed().performClick()
        awaitText(older.question)
        find(older.question).performClick()
        find(older.answer, substring = true)
        // 将句尾的来源按钮移到圆屏中间，避开底部弧形裁切。
        list.performTouchInput { swipeUp(startY = centerY * 1.5f, endY = centerY * .75f, durationMillis = 600) }
        val badge = compose.onNodeWithContentDescription("1 个来源").assertIsDisplayed()
        badge.performClick()
        find("歌曲资料")
        find("谁唱的？")
        find("NewJeans。")
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithContentDescription("发送").assertDoesNotExist()
        back()
        back()
        assertEquals(0, transport.requestCount)
        assertTrue(vm.chatTurns.value.isEmpty())
        transport.enqueue(body = sseTextBody("新回答"))
        compose.runOnIdle {
            vm.updateQuestion("新问题")
            vm.submit()
        }
        compose.waitUntil(10_000) { compose.runOnIdle { vm.state.value is SiAskUiState.Completed } }
        compose.runOnIdle { vm.updateQuestion("我的草稿") }
        compose.onNodeWithContentDescription("对话选项").performClick()
        compose.onNodeWithText("历史记录").performClick()
        awaitText("新问题")
        find(older.question).performClick()
        find("返回历史记录").performClick()
        find("返回问 SI").performClick()
        compose.onNodeWithText("我的草稿").assertIsDisplayed()
        assertEquals("新问题", vm.chatTurns.value.single().question)
        assertEquals(1, transport.requestCount)
        assertTrue(older.question !in transport.requests.single().body)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w184dp-h224dp-notround-xhdpi")
    fun squareWatchDeletionAndClearRequireConfirmationAndRefreshTheList() {
        runBlocking {
            store.save(older)
            store.save(older.copy(chatId = UUID.randomUUID(), question = "推荐一首歌", artistId = 7, artistName = "IU"))
        }
        open(theme = ThemeColor.BLUE)
        val history = compose.onNodeWithContentDescription("历史记录").assertIsDisplayed()
        val button = history.fetchSemanticsNode().boundsInRoot
        val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        assertTrue(field.right < button.left)
        assertEquals(field.center.y, button.center.y, 1f)
        history.performClick()
        awaitText("推荐一首歌")
        find("IU")
        find(older.question).performClick()
        find("删除对话").performClick()
        compose.onNodeWithText("取消").performClick()
        find("删除对话").performClick()
        compose.onNodeWithText("删除").performClick()
        awaitText("推荐一首歌")
        assertEquals(1, runBlocking { store.chats(null).first().size })
        find("清空历史记录").performClick()
        compose.onNodeWithText("取消").performClick()
        find("清空历史记录").performClick()
        compose.onNodeWithText("清空").performClick()
        awaitText("暂无历史记录")
        assertTrue(runBlocking { store.chats(null).first().isEmpty() })
        assertEquals(0, transport.requestCount)
    }

    @Test
    fun artistPageWithoutProfileCanStillReadAndClearOnlyThatArtist() {
        runBlocking {
            store.save(older)
            store.save(older.copy(chatId = UUID.randomUUID(), question = "推荐一首歌", artistId = 7, artistName = "IU"))
        }
        val vm = open(artistId = 7, configured = false)
        compose.waitUntil(10_000) { compose.runOnIdle { vm.state.value == SiAskUiState.NoProfile } }
        find("历史记录").performClick()
        awaitText("仅显示这位艺人的问答")
        find("推荐一首歌")
        compose.onNodeWithText(older.question).assertDoesNotExist()
        find("清空历史记录").performClick()
        compose.onNodeWithText("清空这位艺人的问答历史？").assertExists()
        compose.onNodeWithText("清空").performClick()
        awaitText("暂无历史记录")
        assertEquals(older, runBlocking { store.chats(null).first().single().turns.single() })
    }

    @Test
    fun unreadableArchiveCanBeRetriedOrExplicitlyClearedWithoutAProfile() {
        val original = SiChatHistoryStore(app, testHistoryCipher())
        runBlocking { original.save(older) }
        val vm = open(configured = false)
        compose.waitUntil(10_000) { compose.runOnIdle { vm.state.value == SiAskUiState.NoProfile } }
        find("历史记录").performClick()
        awaitText("无法读取历史记录，请重试。")
        find("重试").performClick()
        awaitText("无法读取历史记录，请重试。")
        assertEquals(older, runBlocking { original.chats(null).first().single().turns.single() })
        find("清空历史记录").performClick()
        compose.onNodeWithText("清空所有问答历史？").assertExists()
        compose.onNodeWithText("清空").performClick()
        awaitText("暂无历史记录")
        assertTrue(runBlocking { original.chats(null).first().isEmpty() })
        assertEquals(0, transport.requestCount)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun smallRoundWatchOffersHistoryBeforeTheFirstQuestion() {
        open(fontScale = 1.2f, theme = ThemeColor.PINK)
        val history = compose.onNodeWithContentDescription("历史记录").assertIsDisplayed()
        val button = history.fetchSemanticsNode().boundsInRoot
        val keyboard = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        assertTrue(button.left >= keyboard.right)
        assertTrue(button.center.y < keyboard.center.y)
        compose.onNodeWithText("历史记录").assertDoesNotExist()
        assertTrue(compose.onNodeWithText("问 SI").fetchSemanticsNode().boundsInRoot.bottom < button.top)
        history.performClick()
        awaitText("暂无历史记录")
        find("返回问 SI").performClick()
        compose.onNodeWithContentDescription("历史记录").assertIsDisplayed()
    }
}
