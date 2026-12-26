package com.kpoplibrary.ui.si

import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiClient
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
import com.kpoplibrary.si.SiTransport
import com.kpoplibrary.si.SiUsageStatus
import com.kpoplibrary.si.SiUsageStore
import com.kpoplibrary.si.fakeAllSiClient
import com.kpoplibrary.si.fakeSiClient
import com.kpoplibrary.si.saveTestProfile
import com.kpoplibrary.si.sseTextBody
import kotlinx.coroutines.CompletableDeferred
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

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        settings = SiSettingsRepository(app)
        usageStore = SiUsageStore(app)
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
        val globalVm = SiAskViewModel(app, null, runner) { null }
        val artistVm = SiAskViewModel(app, 7L, runner) { "ARTIST-CONTEXT" }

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
    }

    @Test
    fun `switching provider clears history and shows notice`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply { enqueue(body = sseTextBody("ANSWER")) }
        val vm = SiAskViewModel(app, null, runner(transport)) { null }

        vm.updateQuestion("QUESTION")
        vm.submit()
        awaitState(vm.state) { it is SiAskUiState.Completed }
        assertEquals(1, vm.history.value.turns)

        settings.saveTestProfile(
            providerId = SiProviderId.CLAUDE,
            protocol = SiProtocol.ANTHROPIC_MESSAGES,
            baseUrl = "https://api.anthropic.com",
        )

        withTimeout(10_000) { vm.providerChanged.first { it } }
        assertEquals(0, vm.history.value.turns)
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
        val started = CompletableDeferred<Unit>()
        val adapter = object : SiProviderAdapter {
            override val protocol: SiProtocol = SiProtocol.DEEPSEEK_CHAT
            override fun stream(request: SiRequest): Flow<SiEvent> = flow {
                started.complete(Unit)
                emit(SiEvent.TextDelta("partial"))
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
        ) { null }

        vm.updateQuestion("QUESTION")
        vm.submit()
        withTimeout(10_000) { started.await() }
        vm.stop()

        assertEquals(SiAskUiState.Cancelled, vm.state.value)
        val records = withTimeout(10_000) {
            // 停止按钮会立即更新界面。等取消任务完成用量写入，再读取最终记录。
            vm.viewModelScope.coroutineContext.job.children.filter { it.isCancelled }.forEach { it.join() }
            usageStore.records.first()
        }
        assertEquals(SiUsageStatus.CANCELLED, records.single { it.model == model }.status)
    }

    @Test
    fun `invalid context discards history and asks to retry`() = runBlocking {
        settings.saveTestProfile()
        var callCount = 0
        val adapter = object : SiProviderAdapter {
            override val protocol: SiProtocol = SiProtocol.DEEPSEEK_CHAT

            override fun stream(request: SiRequest): Flow<SiEvent> {
                callCount++
                return if (callCount == 1) {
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
    }

    @Test
    fun `missing profile shows the guide state without sending a request`() = runBlocking {
        val transport = FakeSiTransport()

        val vm = SiAskViewModel(app, null, runner(transport)) { null }
        val state = awaitState(vm.state) { it != SiAskUiState.Idle }

        assertEquals(SiAskUiState.NoProfile, state)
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
