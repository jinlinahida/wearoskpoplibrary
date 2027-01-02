package com.kpoplibrary.ui.si

import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiChatHistoryStore
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiClient
import com.kpoplibrary.si.SiConversation
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiPromptBuilder
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiProviderAdapter
import com.kpoplibrary.si.SiProviderId
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiTextCipher
import com.kpoplibrary.si.SiTransport
import com.kpoplibrary.si.SiUsageStatus
import com.kpoplibrary.si.SiUsageStore
import com.kpoplibrary.si.fakeAllSiClient
import com.kpoplibrary.si.fakeSiClient
import com.kpoplibrary.si.saveTestProfile
import com.kpoplibrary.si.sseTextBody
import com.kpoplibrary.si.testHistoryCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SiAskViewModelTest {
    private lateinit var app: Application
    private lateinit var settings: SiSettingsRepository
    private lateinit var usageStore: SiUsageStore
    private lateinit var archive: SiChatHistoryStore

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        settings = SiSettingsRepository(app)
        usageStore = SiUsageStore(app)
        archive = SiChatHistoryStore(app, testHistoryCipher())
        archive.clear(null)
        settings.settings.first().profiles.forEach { settings.deleteProfile(it.id) }
    }

    @After
    fun tearDown() = runBlocking {
        settings.settings.first().profiles.forEach { settings.deleteProfile(it.id) }
        Dispatchers.resetMain()
    }

    @Test
    fun `global and artist questions keep their own context`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("ANSWER-ONE"))
            enqueue(body = sseTextBody("ANSWER-TWO"))
        }
        val runner = runner(transport)
        val globalVm = SiAskViewModel(app, null, runner, historyStore = archive) { null }
        val artistVm = SiAskViewModel(app, 7L, runner, historyStore = archive) {
            SiAskArtist("Artist", "ARTIST-CONTEXT")
        }

        globalVm.updateQuestion("GLOBAL-QUESTION")
        globalVm.submit()
        awaitState(globalVm.state) { it is SiAskUiState.Completed }
        artistVm.updateQuestion("ARTIST-QUESTION")
        artistVm.submit()
        awaitState(artistVm.state) { it is SiAskUiState.Completed }

        val bodies = transport.requests.map { it.body }
        assertEquals(2, bodies.size)
        assertTrue(bodies[0].contains("GLOBAL-QUESTION"))
        assertFalse(bodies[0].contains("ARTIST-CONTEXT"))
        assertFalse(bodies[0].contains("ARTIST-QUESTION"))
        assertTrue(bodies[1].contains("ARTIST-QUESTION"))
        assertTrue(bodies[1].contains("ARTIST-CONTEXT"))
        assertFalse(bodies[1].contains("GLOBAL-QUESTION"))
        assertEquals("", globalVm.question.value)
        assertEquals("ARTIST-QUESTION", artistVm.question.value)
        assertTrue(artistVm.chatTurns.value.isEmpty())
        val artistTurn = archive.chats(7).first().single().turns.single()
        assertEquals("Artist", artistTurn.artistName)
        assertEquals("ARTIST-QUESTION", artistTurn.question)
        assertEquals("ANSWER-TWO", artistTurn.answer)
        assertEquals(2, archive.chats(null).first().size)
        assertTrue(archive.chats(8).first().isEmpty())
    }

    @Test
    fun `follow up includes the previous turn`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("ANSWER-ONE"))
            enqueue(body = sseTextBody("ANSWER-TWO"))
        }
        val vm = SiAskViewModel(app, null, runner(transport)) { null }

        vm.updateQuestion("FIRST-QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        vm.updateQuestion("SECOND-QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }

        val second = transport.requests[1].body
        assertTrue(second.contains("SECOND-QUESTION"))
        assertTrue(second.contains("FIRST-QUESTION"))
        assertTrue(second.contains("ANSWER-ONE"))
        assertEquals(2, vm.history.value.turns)
        assertEquals(listOf("FIRST-QUESTION", "SECOND-QUESTION"), vm.chatTurns.value.map { it.question })
        assertEquals(listOf("ANSWER-ONE", "ANSWER-TWO"), vm.chatTurns.value.map {
            (it.reply as SiAskUiState.Completed).text
        })
    }

    @Test
    fun `search is opt in for one message and retry keeps the original mode`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            repeat(4) { enqueue(body = sseTextBody("ANSWER")) }
        }
        val vm = SiAskViewModel(app, null, runner(transport), historyStore = archive) { null }

        vm.updateQuestion("你好，聊聊天吧")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertFalse(JSONObject(transport.requests[0].body).has("tools"))

        vm.updateQuestion("最近有什么新歌？")
        vm.toggleSearch()
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertTrue(JSONObject(transport.requests[1].body).has("tools"))
        assertFalse(vm.searchEnabled.value)

        vm.updateQuestion("谢谢")
        vm.retry()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertTrue(JSONObject(transport.requests[2].body).has("tools"))
        assertEquals("谢谢", vm.question.value)

        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertFalse(JSONObject(transport.requests[3].body).has("tools"))
    }

    @Test
    fun `regenerating restores the original bounded context and keeps the next draft`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            for (index in 1..6) enqueue(body = sseTextBody("A$index"))
            enqueue(body = sseTextBody("REPLACEMENT"))
            enqueue(body = sseTextBody("NEXT-ANSWER"))
        }
        val vm = SiAskViewModel(app, null, runner(transport), historyStore = archive) { null }

        for (index in 1..6) {
            vm.updateQuestion(" Q$index ")
            vm.submit()
            awaitState(vm.state) { it is SiAskUiState.Completed }
        }
        assertEquals(SiConversation.MAX_TURNS, vm.history.value.turns)
        assertEquals(6, vm.chatTurns.value.size)
        vm.updateQuestion("NEXT")
        vm.retry()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertEquals("NEXT", vm.question.value)
        assertEquals(6, vm.chatTurns.value.size)
        assertEquals("REPLACEMENT", (vm.chatTurns.value.last().reply as SiAskUiState.Completed).text)
        val saved = archive.chats(null).first().single().turns
        assertEquals(listOf("A1", "A2", "A3", "A4", "A5", "REPLACEMENT"), saved.map { it.answer })
        assertEquals(transport.requests[5].body, transport.requests[6].body)

        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        val messages = JSONObject(transport.requests.last().body).getJSONArray("messages")
        val context = (1 until messages.length()).map { messages.getJSONObject(it).getString("content") }
        assertEquals(listOf("Q2", "A2", "Q3", "A3", "Q4", "A4", "Q5", "A5", "Q6", "REPLACEMENT", "NEXT"), context)
    }

    @Test
    fun `failed send can be retried in place without resending the draft`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("A1"))
            enqueue(status = 503, body = "")
            enqueue(body = sseTextBody("A2"))
        }
        val vm = SiAskViewModel(app, null, runner(transport), historyStore = archive) { null }
        vm.updateQuestion("Q1")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        vm.updateQuestion("Q2")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Failed }
        assertEquals(1, vm.history.value.turns)
        assertTrue(vm.chatTurns.value.last().reply is SiAskUiState.Failed)
        assertEquals("Q1", archive.chats(null).first().single().turns.single().question)
        vm.updateQuestion("DRAFT")
        vm.retry()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertEquals(transport.requests[1].body, transport.requests[2].body)
        assertEquals("DRAFT", vm.question.value)
        assertEquals(listOf("Q1", "Q2"), vm.chatTurns.value.map { it.question })
        assertEquals(listOf("Q1", "Q2"), archive.chats(null).first().single().turns.map { it.question })
        assertEquals(2, vm.history.value.turns)
    }

    @Test
    fun `a filtered reply remains visible but is skipped in the next request`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("A1"))
            enqueue(body = sseTextBody("FILTERED-TEXT", finishReason = "content_filter"))
            enqueue(body = sseTextBody("A3"))
        }
        val vm = SiAskViewModel(app, null, runner(transport), historyStore = archive) { null }
        listOf("Q1", "FILTERED-QUESTION", "Q3").forEach { text ->
            vm.updateQuestion(text)
            vm.submit()
            awaitState(vm.state) { it is SiAskUiState.Completed }
        }

        assertTrue((vm.chatTurns.value[1].reply as SiAskUiState.Completed).filtered)
        assertEquals(2, vm.history.value.turns)
        assertTrue(transport.requests.last().body.contains("A1"))
        assertFalse(transport.requests.last().body.contains("FILTERED"))
        assertEquals(listOf("Q1", "Q3"), archive.chats(null).first().single().turns.map { it.question })
    }

    @Test
    fun `switching provider clears history and shows notice`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply { enqueue(body = sseTextBody("ANSWER")) }
        val vm = SiAskViewModel(app, null, allRunner(transport), historyStore = archive) { null }

        vm.updateQuestion("QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertEquals(1, vm.history.value.turns)
        vm.updateQuestion("private draft")

        settings.saveTestProfile(
            providerId = SiProviderId.CLAUDE,
            protocol = SiProtocol.ANTHROPIC_MESSAGES,
            baseUrl = "https://api.anthropic.com",
        )

        withTimeout(10_000) { vm.providerChanged.first { it } }
        assertEquals(0, vm.history.value.turns)
        assertTrue(vm.chatTurns.value.isEmpty())
        assertEquals("", vm.question.value)
        vm.retry()
        assertEquals(SiAskUiState.Idle, vm.state.value)
        assertEquals(1, transport.requestCount)
        assertEquals("QUESTION", archive.chats(null).first().single().turns.single().question)
    }

    @Test
    fun `changing the endpoint of the same profile cannot forward an old question`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("PRIVATE-ANSWER"))
            enqueue(body = sseTextBody("NEW-ANSWER"))
        }
        val vm = SiAskViewModel(app, null, runner(transport)) { null }
        vm.updateQuestion("PRIVATE-QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }

        val profile = checkNotNull(settings.activeProfile())
        settings.saveProfile(profile.copy(baseUrl = "https://example.com/v1", updatedAt = 3L))
        awaitState(vm.providerChanged) { it }
        vm.retry()
        assertTrue(vm.chatTurns.value.isEmpty())
        vm.updateQuestion("NEW-QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertEquals(2, transport.requestCount)
        assertFalse(transport.requests.last().body.contains("PRIVATE"))
        assertFalse(vm.providerChanged.value)
    }

    @Test
    fun `custom provider disables search`() = runBlocking {
        settings.saveTestProfile(
            providerId = SiProviderId.CUSTOM,
            protocol = SiProtocol.OPENAI_CHAT,
            baseUrl = "https://example.com/v1",
            model = "custom-model",
        )
        val transport = FakeSiTransport().apply { enqueue(body = sseTextBody("OK")) }
        val vm = SiAskViewModel(app, null, allRunner(transport)) { null }

        withTimeout(10_000) { vm.capabilities.first { !it.searchSupported } }
        vm.updateQuestion("QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }

        assertFalse(transport.requests.single().body.contains("\"tools\""))
    }

    @Test
    fun `question length is capped`() = runBlocking {
        settings.saveTestProfile()
        val vm = SiAskViewModel(app, null, runner(FakeSiTransport())) { null }

        vm.updateQuestion("x".repeat(500))

        assertEquals(SiPromptBuilder.MAX_QUESTION_LENGTH, vm.question.value.length)
    }

    @Test
    fun `stopping cancels the request and records cancelled`() = runBlocking {
        val model = settings.saveTestProfile()
        val citation = SiCitation("https://example.com/", "source")
        val adapter = object : SiProviderAdapter {
            override val protocol: SiProtocol = SiProtocol.DEEPSEEK_CHAT
            override fun stream(request: SiRequest): Flow<SiEvent> = flow {
                emit(SiEvent.TextDelta("partial"))
                emit(SiEvent.Citation(citation))
                awaitCancellation()
            }
        }
        val vm = SiAskViewModel(
            app,
            null,
            SiRequestRunner(
                settings = settings,
                usageStore = usageStore,
                client = SiClient(mapOf(SiProtocol.DEEPSEEK_CHAT to adapter)),
                decryptKey = { "secret-key" },
            ),
            historyStore = archive,
        ) { null }

        vm.updateQuestion("QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Streaming && it.citations.isNotEmpty() }
        vm.updateQuestion("NEXT")
        vm.submit()
        vm.retry()
        assertEquals(1, vm.chatTurns.value.size)
        vm.stop()

        assertEquals(SiAskUiState.Cancelled, vm.state.value)
        assertEquals("partial", vm.chatTurns.value.single().interrupted?.text)
        assertEquals(listOf(citation), vm.chatTurns.value.single().interrupted?.citations)
        assertEquals("NEXT", vm.question.value)
        assertEquals(0, vm.history.value.turns)
        val records = withTimeout(10_000) {
            // 停止按钮会立即更新界面。等取消任务完成用量写入，再读取最终记录。
            vm.viewModelScope.coroutineContext.job.children.filter { it.isCancelled }.forEach { it.join() }
            usageStore.records.first()
        }
        assertEquals(SiUsageStatus.CANCELLED, records.single { it.model == model }.status)
        assertTrue(archive.chats(null).first().isEmpty())
    }

    @Test
    fun `invalid context discards history and asks to retry`() = runBlocking {
        settings.saveTestProfile()
        var callCount = 0
        val adapter = object : SiProviderAdapter {
            override val protocol: SiProtocol = SiProtocol.DEEPSEEK_CHAT

            override fun stream(request: SiRequest): Flow<SiEvent> {
                callCount++
                return if (callCount != 2) {
                    assertTrue(request.history.isEmpty())
                    flowOf(
                        SiEvent.Completed(
                            text = "ANSWER",
                            citations = emptyList(),
                            usage = null,
                            finishReason = com.kpoplibrary.si.SiFinishReason.STOP,
                        )
                    )
                } else {
                    flowOf(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "bad context")))
                }
            }
        }
        val vm = SiAskViewModel(
            app,
            null,
            SiRequestRunner(
                settings = settings,
                usageStore = usageStore,
                client = SiClient(mapOf(SiProtocol.DEEPSEEK_CHAT to adapter)),
                decryptKey = { "secret-key" },
            ),
        ) { null }

        vm.updateQuestion("FIRST")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertEquals(1, vm.history.value.turns)

        vm.updateQuestion("SECOND")
        vm.submit()
        val state = awaitState(vm.state) { it is SiAskUiState.Failed }

        assertEquals(0, vm.history.value.turns)
        assertEquals("上下文已失效，请重试", (state as SiAskUiState.Failed).error.message)
        assertEquals(2, vm.chatTurns.value.size)
        vm.retry()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertEquals(3, callCount)
        assertEquals(listOf("FIRST", "SECOND"), vm.chatTurns.value.map { it.question })
        assertEquals(1, vm.history.value.turns)
    }

    @Test
    fun `new chat clears question and answer`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply { enqueue(body = sseTextBody("ANSWER")) }
        val vm = SiAskViewModel(app, null, runner(transport)) { null }

        vm.updateQuestion("QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        vm.newChat()

        assertEquals(SiAskUiState.Idle, vm.state.value)
        assertEquals("", vm.question.value)
        assertTrue(vm.chatTurns.value.isEmpty())
        vm.retry()
        assertEquals(1, transport.requestCount)
    }

    @Test
    fun `a new conversation or view model keeps the archive separate from requests`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("PREVIOUS-ANSWER"))
            enqueue(body = sseTextBody("SECOND-ANSWER"))
            enqueue(body = sseTextBody("NEW-ANSWER"))
        }
        fun create() = SiAskViewModel(app, null, runner(transport), historyStore = archive) { null }
        val vm = create()
        vm.updateQuestion("PREVIOUS-QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        vm.newChat()
        vm.updateQuestion("SECOND-QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        val reopened = create()
        reopened.updateQuestion("NEW-QUESTION")
        reopened.submit()
        awaitState(reopened.state) { it is SiAskUiState.Completed }
        assertTrue("PREVIOUS" !in transport.requests[1].body)
        assertTrue("PREVIOUS" !in transport.requests[2].body && "SECOND" !in transport.requests[2].body)
        assertEquals(
            listOf("NEW-ANSWER", "SECOND-ANSWER", "PREVIOUS-ANSWER"),
            archive.chats(null).first().map { it.turns.single().answer },
        )
    }

    @Test
    fun `an unavailable keystore reports unsaved history without retrying or losing the answer`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply { enqueue(body = sseTextBody("ANSWER")) }
        val failed = SiChatHistoryStore(app, SiTextCipher { error("Unavailable") })
        val vm = SiAskViewModel(app, null, runner(transport), historyStore = failed) { null }
        vm.updateQuestion("QUESTION")
        vm.submit()
        val reply = awaitState(vm.state) { it is SiAskUiState.Completed } as SiAskUiState.Completed
        assertEquals("ANSWER", reply.text)
        assertTrue(reply.historySaveFailed)
        assertTrue(archive.chats(null).first().isEmpty())
        assertEquals(1, transport.requestCount)
    }

    @Test
    fun `missing profile shows the guide state without sending a request`() = runBlocking {
        val transport = FakeSiTransport()

        val vm = SiAskViewModel(app, null, runner(transport)) { null }
        val state = awaitState(vm.state) { it != SiAskUiState.Idle }

        assertEquals(SiAskUiState.NoProfile, state)
        vm.updateQuestion("DRAFT")
        vm.submit()
        assertEquals("DRAFT", vm.question.value)
        assertTrue(vm.chatTurns.value.isEmpty())
        assertEquals(SiAskUiState.NoProfile, vm.state.value)
        assertEquals(0, transport.requestCount)
    }

    @Test
    fun `missing artist context fails without sending a request`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport()

        val vm = SiAskViewModel(app, 7L, runner(transport)) { null }
        vm.updateQuestion("QUESTION")
        vm.submit()
        val state = awaitState(vm.state) { it is SiAskUiState.Failed }

        assertEquals(SiErrorCode.INVALID_REQUEST, (state as SiAskUiState.Failed).error.code)
        assertEquals(0, transport.requestCount)
    }

    private fun runner(transport: SiTransport) = SiRequestRunner(
        settings = settings,
        usageStore = usageStore,
        client = fakeSiClient(transport),
        decryptKey = { "secret-key" },
    )

    private fun allRunner(transport: SiTransport) = SiRequestRunner(
        settings = settings,
        usageStore = usageStore,
        client = fakeAllSiClient(transport),
        decryptKey = { "secret-key" },
    )

    private suspend fun <T> awaitState(flow: StateFlow<T>, predicate: (T) -> Boolean): T =
        withTimeout(10_000) { flow.first(predicate) }
}
