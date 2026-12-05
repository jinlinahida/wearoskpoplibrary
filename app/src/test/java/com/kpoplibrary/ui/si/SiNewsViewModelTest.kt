package com.kpoplibrary.ui.si

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiClient
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiNewsCacheStore
import com.kpoplibrary.si.SiNewsDigest
import com.kpoplibrary.si.SiNewsItem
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
import com.kpoplibrary.si.usageJson
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiNewsViewModelTest {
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
    fun `cached digest is shown without sending a request`() = runBlocking {
        settings.saveTestProfile()
        SiNewsCacheStore(app).save(digest(LocalDate.now().toString()))
        val transport = FakeSiTransport()

        val vm = SiNewsViewModel(app, runner(transport), SiNewsCacheStore(app))
        val state = awaitState(vm.state) { it !is SiNewsUiState.Loading }

        val ready = state as SiNewsUiState.Ready
        assertTrue(ready.fromCache)
        assertEquals("缓存标题", ready.digest.items.single().title)
        assertEquals(0, transport.requestCount)
    }

    @Test
    fun `refresh sends one search request and caches the digest`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(
                body = sseTextBody(
                    content = "## 回归/发行\n- 回归标题：回归详情（2026-12-01）",
                    usage = usageJson(searchRequests = 1),
                )
            )
        }
        val cache = SiNewsCacheStore(app)
        val vm = SiNewsViewModel(app, runner(transport), cache)
        awaitState(vm.state) { it !is SiNewsUiState.Loading }

        vm.refresh()
        val ready = awaitState(vm.state) { it is SiNewsUiState.Ready } as SiNewsUiState.Ready

        assertFalse(ready.fromCache)
        assertEquals("回归/发行", ready.digest.items.single().category)
        assertEquals(1, transport.requestCount)
        assertNotNull(cache.loadToday())
    }

    @Test
    fun `missing profile shows the guide state without sending a request`() = runBlocking {
        val transport = FakeSiTransport()

        val vm = SiNewsViewModel(app, runner(transport), SiNewsCacheStore(app))
        val state = awaitState(vm.state) { it !is SiNewsUiState.Loading }

        assertEquals(SiNewsUiState.NoProfile, state)
        assertEquals(0, transport.requestCount)
    }

    @Test
    fun `failed refresh is shown as an error`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(status = 429, body = """{"error":{"message":"slow down"}}""")
        }
        val vm = SiNewsViewModel(app, runner(transport), SiNewsCacheStore(app))
        awaitState(vm.state) { it !is SiNewsUiState.Loading }

        vm.refresh()
        val state = awaitState(vm.state) { it !is SiNewsUiState.Refreshing }

        assertEquals(SiErrorCode.RATE_LIMITED, (state as SiNewsUiState.Error).error.code)
        assertEquals(1, transport.requestCount)
    }

    @Test
    fun `leaving the page cancels the refresh and records cancelled`() = runBlocking {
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
        val vm = SiNewsViewModel(
            app,
            SiRequestRunner(
                settings = settings,
                usageStore = usageStore,
                client = SiClient(mapOf(SiProtocol.DEEPSEEK_CHAT to adapter)),
                decryptKey = { "secret-key" },
            ),
            SiNewsCacheStore(app),
        )
        awaitState(vm.state) { it !is SiNewsUiState.Loading }

        vm.refresh()
        withTimeout(10_000) { started.await() }
        vm.cancel()

        val records = withTimeout(10_000) {
            usageStore.records.first { list ->
                list.any { it.model == model && it.status == SiUsageStatus.CANCELLED }
            }
        }
        assertTrue(records.any { it.model == model && it.status == SiUsageStatus.CANCELLED })
    }

    @Test
    fun `provider without search shows the unsupported state`() = runBlocking {
        settings.saveTestProfile(
            providerId = SiProviderId.CUSTOM,
            protocol = SiProtocol.OPENAI_CHAT,
            baseUrl = "https://example.com/v1",
            model = "custom-model",
        )
        val transport = FakeSiTransport()

        val vm = SiNewsViewModel(app, allRunner(transport), SiNewsCacheStore(app))
        val state = awaitState(vm.state) { it !is SiNewsUiState.Loading }

        assertEquals(SiNewsUiState.SearchUnsupported, state)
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

    private fun digest(dateKey: String) = SiNewsDigest(
        generatedAt = 1_700_000_000_000L,
        dateKey = dateKey,
        items = listOf(SiNewsItem("热点", "缓存标题", "缓存详情", "2026-12-01", false)),
        rawText = "## 热点\n- 缓存标题：缓存详情（2026-12-01）",
        citations = listOf(SiCitation("https://example.com/a", "来源 A")),
        providerId = SiProviderId.DEEPSEEK,
        model = "deepseek-flash",
    )

    private suspend fun <T> awaitState(flow: StateFlow<T>, predicate: (T) -> Boolean): T =
        withTimeout(10_000) { flow.first(predicate) }
}
