package com.kpoplibrary.ui.si

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.wear.compose.material3.AppScaffold
import com.kpoplibrary.data.LibraryRoomTestApplication
import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiChatHistoryStore
import com.kpoplibrary.si.SiClient
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiProviderAdapter
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiTurn
import com.kpoplibrary.si.SiUsageStore
import com.kpoplibrary.si.fakeSiClient
import com.kpoplibrary.si.saveTestProfile
import com.kpoplibrary.si.sseTextBody
import com.kpoplibrary.si.testHistoryCipher
import com.kpoplibrary.si.urlCitation
import com.kpoplibrary.ui.KPopTheme
import com.kpoplibrary.ui.LocalHapticEnabled
import com.kpoplibrary.ui.LocalRoundMode
import com.kpoplibrary.ui.ThemeColor
import com.kpoplibrary.ui.createLibraryComposeRule
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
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
class SiChatScreenTest {
    @get:Rule val compose = createLibraryComposeRule()

    private val list get() = compose.onNode(hasScrollToIndexAction())

    private fun find(text: String, substring: Boolean = false) = compose.run {
        list.performScrollToNode(hasText(text, substring = substring))
        onNodeWithText(text, substring = substring).assertIsDisplayed()
    }

    private fun toggleSources() {
        list.performScrollToNode(hasContentDescription("1 个来源"))
        compose.onNodeWithContentDescription("1 个来源").assertIsDisplayed().performClick()
    }

    private fun openChat(
        client: SiClient,
        fontScale: Float = 1f,
        openSettings: () -> Unit = {},
        openHistory: () -> Unit = {},
    ): SiAskViewModel {
        val app = compose.activity.application
        val settings = SiSettingsRepository(app)
        runBlocking { settings.saveTestProfile() }
        val runner = SiRequestRunner(
            settings, SiUsageStore(app), client = client, decryptKey = { "test" },
        )
        val store = SiChatHistoryStore(app, testHistoryCipher())
        runBlocking { store.clear(null) }
        val vm = SiAskViewModel(app, null, runner, historyStore = store) { null }
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalHapticEnabled provides false,
                LocalRoundMode provides app.resources.configuration.isScreenRound,
            ) {
                KPopTheme(ThemeColor.PURPLE) { AppScaffold { SiAskScreen(vm, openSettings, openHistory) } }
            }
        }
        compose.waitForIdle()
        return vm
    }

    private fun send(question: String) {
        val field = compose.onNode(hasSetTextAction())
        field.performClick()
        field.performTextReplacement(question)
        field.performImeAction()
        compose.onNodeWithContentDescription("发送").assertIsDisplayed().performClick()
    }

    private fun awaitReply(vm: SiAskViewModel) {
        compose.waitUntil(10_000) { compose.runOnIdle { vm.state.value is SiAskUiState.Completed } }
        compose.waitForIdle()
    }

    private fun assertBubbles(question: String, reply: String) {
        val center = compose.onRoot().fetchSemanticsNode().boundsInRoot.center.x
        val outgoing = compose.onNodeWithText(question, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val incoming = compose.onNodeWithText(reply, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val input = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("user bubble on the right: $outgoing", outgoing.center.x > center)
        assertTrue("reply on the left: $incoming", incoming.center.x < center)
        assertTrue("messages and editor do not overlap", outgoing.bottom < incoming.top && incoming.bottom < input.top)
        compose.onAllNodesWithText("SI", useUnmergedTree = true).assertCountEquals(0)

        // 在文字左侧内边距取样，避免退回到只有用户有气泡、回复直接排在黑底上的样式。
        val frame = render()
        fun fill(bounds: Rect) = frame.getPixel(bounds.left.toInt() - 5, bounds.center.y.toInt())
        val userColor = fill(outgoing)
        val replyColor = fill(incoming)
        assertTrue("visible reply bubble", Color.red(replyColor) in 20..90)
        assertTrue("distinct user bubble", Color.red(userColor) > Color.red(replyColor) + 80)
    }

    private fun assertRoundActions(welcome: Boolean = false) {
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val leftAction = if (welcome) "SI 设置" else "对话选项"
        val left = compose.onNodeWithContentDescription(leftAction).fetchSemanticsNode().boundsInRoot
        val middle = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val rightAction = if (welcome) compose.onNodeWithContentDescription("历史记录").assertIsEnabled()
            else compose.onNodeWithContentDescription("发送").assertIsNotEnabled()
        val right = rightAction.fetchSemanticsNode().boundsInRoot
        val radius = (middle.center - screen.center).getDistance()
        assertEquals(screen.center.x, middle.center.x, 1f)
        assertEquals(left.center.y, right.center.y, 1f)
        assertTrue("middle key lower than both side keys", middle.center.y > left.center.y + middle.height * .25f)
        assertTrue("buttons do not overlap", left.right <= middle.left && middle.right <= right.left)
        listOf(left, middle, right).forEach { button ->
            assertEquals(radius, (button.center - screen.center).getDistance(), 1.5f)
            assertTrue("touch circle inside the bezel", radius + button.height / 2 <= screen.height / 2)
        }
    }

    private fun render(): Bitmap {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle {
            val canvas = Canvas(image)
            if (view.resources.configuration.isScreenRound) {
                canvas.clipPath(android.graphics.Path().apply {
                    addCircle(view.width / 2f, view.height / 2f, view.width / 2f, android.graphics.Path.Direction.CW)
                })
            }
            view.draw(canvas)
        }
        return image
    }

    @Test
    fun roundWelcomeOpensSettingsAndBlankInputNeverSends() {
        val transport = FakeSiTransport()
        var opened = false
        openChat(fakeSiClient(transport), openSettings = { opened = true })
        assertRoundActions(welcome = true)
        compose.onNodeWithContentDescription("SI 设置").performClick()
        assertTrue(opened)
        compose.onNode(hasSetTextAction()).performTextReplacement("   ")
        compose.onNodeWithContentDescription("发送").assertIsNotEnabled()
        assertEquals(0, transport.requestCount)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun roundChatShowsPerMessageSearchBesideTheDraft() {
        val transport = FakeSiTransport().apply { enqueue(body = sseTextBody("可以。")) }
        val vm = openChat(fakeSiClient(transport))
        val search = compose.onNodeWithContentDescription("联网搜索")
        val input = compose.onNode(hasSetTextAction())
        search.assertDoesNotExist()

        input.performTextReplacement("最近有什么新歌？")
        search.assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "关闭"))
        search.performClick()
        search.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "开启"))
        compose.onNodeWithContentDescription("发送").performClick()
        awaitReply(vm)

        input.performTextReplacement("谢谢")
        search.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "关闭"))
        compose.onNodeWithContentDescription("对话选项").assertIsDisplayed()
    }

    @Test
    fun welcomeUsesOneRightKeyForHistoryAndSending() {
        val transport = FakeSiTransport()
        var opened = 0
        openChat(fakeSiClient(transport), openHistory = { opened++ })
        val history = compose.onNodeWithContentDescription("历史记录")
        val send = compose.onNodeWithContentDescription("发送")
        val input = compose.onNode(hasSetTextAction())
        compose.onNodeWithText("历史记录").assertDoesNotExist()
        val key = history.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        send.assertDoesNotExist()
        input.performTextReplacement("推荐一首歌")
        history.assertDoesNotExist()
        assertEquals(key, send.assertIsEnabled().fetchSemanticsNode().boundsInRoot)
        input.performTextReplacement("")
        send.assertDoesNotExist()
        history.assertIsDisplayed().performClick()
        assertEquals(1, opened)
        assertEquals(0, transport.requestCount)
    }

    @Test
    fun followUpKeepsPreviousRepliesAndExpandableSourcesAndCanStartOver() {
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("有《Ditto》和《OMG》。", annotations = JSONArray()
                .put(urlCitation("https://example.com/music", "歌曲资料"))))
            enqueue(body = sseTextBody("前一首更舒缓。"))
            enqueue(body = sseTextBody("《Ditto》更舒缓。"))
            enqueue(body = sseTextBody("新回答"))
        }
        val vm = openChat(fakeSiClient(transport))
        send("推荐两首歌")
        awaitReply(vm)
        compose.onNodeWithText("有《Ditto》和《OMG》。", substring = true).assertIsDisplayed()
        toggleSources()
        compose.onNodeWithText("歌曲资料").assertIsDisplayed()
        toggleSources()
        compose.onNodeWithContentDescription("继续提问").assertIsDisplayed()
        send("哪首更舒缓？")
        awaitReply(vm)
        compose.onNodeWithText("前一首更舒缓。").assertIsDisplayed()
        assertBubbles("哪首更舒缓？", "前一首更舒缓。")
        assertRoundActions()
        compose.onAllNodesWithText("最近问题").assertCountEquals(0)
        find("推荐两首歌")
        find("有《Ditto》和《OMG》。", substring = true)
        toggleSources()
        compose.onNodeWithText("歌曲资料").assertIsDisplayed()
        compose.onNodeWithText("example.com").assertIsDisplayed()
        toggleSources()
        find("哪首更舒缓？")
        compose.onNodeWithContentDescription("对话选项").performClick()
        compose.onNodeWithText("重新生成").performClick()
        awaitReply(vm)
        compose.onNodeWithText("《Ditto》更舒缓。").assertIsDisplayed()
        assertEquals(2, vm.chatTurns.value.size)
        assertEquals(transport.requests[1].body, transport.requests[2].body)
        compose.onNodeWithContentDescription("对话选项").performClick()
        compose.onNodeWithText("新对话").performClick()
        compose.onNodeWithContentDescription("输入你的问题").assertIsDisplayed()
        assertTrue(vm.chatTurns.value.isEmpty())
        send("新问题")
        awaitReply(vm)
        assertTrue("Ditto" !in transport.requests.last().body)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun longResponseStartsAtTheBeginningAndComposerRemainsReachableOnSmallWatch() {
        val longReply = "先听第一首。" + "然后再试试第二首。".repeat(14)
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody(longReply))
            enqueue(body = sseTextBody("可以。"))
        }
        val vm = openChat(fakeSiClient(transport), fontScale = 1.2f)
        send("推荐适合晚上听的歌。".repeat(8))
        awaitReply(vm)
        val start = compose.onNodeWithText(longReply).assertIsDisplayed().fetchSemanticsNode().positionInRoot.y
        assertTrue("answer starts at y=$start", start > 0)
        compose.onNodeWithContentDescription("继续提问").assertIsDisplayed()
        compose.onNodeWithContentDescription("对话选项").performClick()
        compose.onNodeWithText("重新生成").assertIsDisplayed()
        compose.onNodeWithText("新对话").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        send("还有吗？")
        awaitReply(vm)
        compose.onNodeWithText("可以。").assertIsDisplayed()
        assertBubbles("还有吗？", "可以。")
        assertRoundActions()
        assertEquals(2, transport.requestCount)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w184dp-h224dp-notround-xhdpi")
    fun squareConversationKeepsKeyboardAndOptionsSideBySide() {
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("有《Ditto》和《OMG》。"))
            enqueue(body = sseTextBody("前一首更舒缓。"))
        }
        val vm = openChat(fakeSiClient(transport))
        send("推荐两首歌")
        awaitReply(vm)
        send("哪首更舒缓")
        awaitReply(vm)
        assertBubbles("哪首更舒缓", "前一首更舒缓。")
        val keyboard = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val options = compose.onNodeWithContentDescription("对话选项").fetchSemanticsNode().boundsInRoot
        assertEquals(keyboard.center.y, options.center.y, 1f)
        assertTrue(keyboard.right < options.left)
        compose.onNodeWithContentDescription("发送").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w184dp-h224dp-notround-xhdpi")
    fun emptyReplyCanBeRetriedOnSquareWatchWithoutLosingTheNewDraft() {
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody(""))
            enqueue(body = sseTextBody("这首歌的副歌很轻快。", finishReason = "length"))
        }
        val vm = openChat(fakeSiClient(transport))
        send("听感怎么样？")
        compose.waitUntil(10_000) { compose.runOnIdle { vm.state.value is SiAskUiState.Failed } }
        compose.onNodeWithText("未收到回答，请重试").assertIsDisplayed()
        assertEquals(0, vm.history.value.turns)
        val input = compose.onNode(hasSetTextAction())
        input.performTextReplacement("谁作曲的？")
        input.performImeAction()
        find("重试").performClick()
        awaitReply(vm)
        assertEquals(transport.requests.first().body, transport.requests.last().body)
        assertEquals("谁作曲的？", vm.question.value)
        assertEquals(1, vm.chatTurns.value.size)
        find("回答被截断")
        compose.onNodeWithText("谁作曲的？").assertIsDisplayed()
        val send = compose.onNodeWithContentDescription("发送").fetchSemanticsNode().boundsInRoot
        val field = input.fetchSemanticsNode().boundsInRoot
        assertEquals("square watch keeps a single row", field.center.y, send.center.y, 1f)
        assertTrue(field.right < send.left)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun readingAnEarlierTurnIsNotInterruptedByStreamingAndStopKeepsPartialText() {
        val events = Channel<SiEvent>(Channel.UNLIMITED)
        var lastContext: List<SiTurn>? = null
        val adapter = object : SiProviderAdapter {
            override val protocol = SiProtocol.DEEPSEEK_CHAT
            override fun stream(request: SiRequest) = when (request.userPrompt) {
                "第一问" -> flowOf(SiEvent.Completed("第一条回答", emptyList(), null, SiFinishReason.STOP))
                "下一问" -> {
                    lastContext = request.history
                    flowOf(SiEvent.Completed("新的回答", emptyList(), null, SiFinishReason.STOP))
                }
                else -> events.receiveAsFlow()
            }
        }
        val vm = openChat(SiClient(mapOf(adapter.protocol to adapter)))
        send("第一问")
        awaitReply(vm)
        send("继续")
        events.trySend(SiEvent.Searching(null))
        compose.waitUntil(10_000) { compose.runOnIdle { (vm.state.value as? SiAskUiState.Streaming)?.searching == true } }
        compose.onNodeWithContentDescription("停止").assertIsDisplayed()
        events.trySend(SiEvent.TextDelta("正在写"))
        events.trySend(SiEvent.Citation(SiCitation("https://example.com", null)))
        compose.waitUntil(10_000) { compose.runOnIdle { (vm.state.value as? SiAskUiState.Streaming)?.text == "正在写" } }
        compose.onNodeWithText("正在写", substring = true).assertIsDisplayed()

        val before = compose.onNodeWithText("继续").fetchSemanticsNode().positionInRoot.y
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(-80f) }
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()
        val after = compose.onNodeWithText("继续").fetchSemanticsNode().positionInRoot.y
        assertTrue("rotary position $before -> $after", after > before)
        val earlier = find("第一条回答")
        val position = earlier.fetchSemanticsNode().positionInRoot.y
        events.trySend(SiEvent.TextDelta("的内容"))
        events.trySend(SiEvent.Searching(null))
        compose.waitUntil(10_000) { compose.runOnIdle {
            (vm.state.value as? SiAskUiState.Streaming)?.text == "正在写的内容"
        } }
        assertEquals(position, earlier.fetchSemanticsNode().positionInRoot.y, 1f)
        val draft = compose.onNode(hasSetTextAction())
        draft.performTextReplacement("下一问")
        draft.performImeAction()
        compose.onNodeWithContentDescription("发送").assertDoesNotExist()
        compose.onNodeWithContentDescription("停止").performClick()
        assertEquals("下一问", vm.question.value)
        find("正在写的内容", substring = true)
        find("已停止")
        find("重试")
        assertEquals(1, vm.history.value.turns)
        compose.onNodeWithContentDescription("发送").performClick()
        awaitReply(vm)
        assertEquals(listOf("第一问"), lastContext?.map { it.question })
        assertEquals(listOf("第一条回答"), lastContext?.map { it.answer })
        events.close()
    }
}
