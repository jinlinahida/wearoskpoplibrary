package com.kpoplibrary.si

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiRequestRunnerTest {
    private lateinit var context: Context
    private lateinit var settings: SiSettingsRepository
    private lateinit var usageStore: SiUsageStore

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        settings = SiSettingsRepository(context)
        usageStore = SiUsageStore(context)
        settings.settings.first().profiles.forEach { settings.deleteProfile(it.id) }
    }

    @After
    fun tearDown() = runBlocking {
        settings.settings.first().profiles.forEach { settings.deleteProfile(it.id) }
    }

    @Test
    fun `missing active profile fails without sending a request`() = runBlocking {
        val transport = FakeSiTransport()
        val before = usageStore.records.first().size

        val outcome = runner(transport).run(newsSpec())

        assertEquals(SiErrorCode.NO_ACTIVE_PROFILE, (outcome as SiRunOutcome.Failed).error.code)
        assertEquals(0, transport.requestCount)
        assertEquals(before, usageStore.records.first().size)
    }

    @Test
    fun `keystore failure maps to secure storage error`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport()
        val before = usageStore.records.first().size

        val outcome = runner(transport, decryptKey = { throw SiSecureStorageException("keystore") })
            .run(newsSpec())

        assertEquals(SiErrorCode.SECURE_STORAGE, (outcome as SiRunOutcome.Failed).error.code)
        assertEquals(0, transport.requestCount)
        assertEquals(before, usageStore.records.first().size)
    }

    @Test
    fun `non deepseek profile is unsupported`() = runBlocking {
        settings.saveTestProfile(protocol = SiProtocol.OPENAI_RESPONSES)
        val transport = FakeSiTransport()

        val outcome = runner(transport).run(chatSpec())

        val error = (outcome as SiRunOutcome.Failed).error
        assertEquals(SiErrorCode.UNSUPPORTED_PROVIDER, error.code)
        assertEquals("该服务商将在后续阶段支持", error.message)
        assertEquals(0, transport.requestCount)
    }

    @Test
    fun `preflight reports configuration problems without sending requests`() = runBlocking {
        val transport = FakeSiTransport()
        assertEquals(
            SiErrorCode.NO_ACTIVE_PROFILE,
            runner(transport).preflight(SiFeature.CHAT)?.code,
        )

        settings.saveTestProfile()
        assertNull(runner(transport).preflight(SiFeature.CHAT))
        assertEquals(
            SiErrorCode.SECURE_STORAGE,
            runner(transport, decryptKey = { throw SiSecureStorageException("keystore") })
                .preflight(SiFeature.CHAT)
                ?.code,
        )
        assertEquals(0, transport.requestCount)
    }

    @Test
    fun `news request enables search caps tokens and keeps the key out of the body`() = runBlocking {
        val model = settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("## 热点\n- 标题：详情（2026-12-01）", usage = usageJson(searchRequests = 1)))
        }

        val outcome = runner(transport).run(newsSpec())

        assertTrue(outcome is SiRunOutcome.Completed)
        val request = transport.requests.single()
        assertTrue(request.body.contains("deepseek_web_search"))
        assertTrue(request.body.contains("\"max_tokens\":600"))
        assertFalse(request.body.contains("secret-key"))
        assertEquals("Bearer secret-key", request.headers["Authorization"])

        val record = usageStore.records.first().single { it.model == model }
        assertEquals(SiFeature.NEWS, record.feature)
        assertEquals(SiUsageStatus.SUCCEEDED, record.status)
        assertEquals(1L, record.usage?.searchRequests)
    }

    @Test
    fun `chat completion deduplicates citations and maps finish reasons`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(
                body = sseTextBody(
                    content = "答案",
                    finishReason = "length",
                    annotations = JSONArray()
                        .put(urlCitation("https://a.example/1", "A"))
                        .put(urlCitation("https://a.example/1", "A"))
                        .put(urlCitation("https://b.example/2", "B")),
                )
            )
            enqueue(body = sseTextBody(content = "答案", finishReason = "content_filter"))
        }
        val runner = runner(transport)

        val truncated = runner.run(chatSpec()) as SiRunOutcome.Completed
        assertEquals(SiFinishReason.LENGTH, truncated.finishReason)
        assertEquals(listOf("https://a.example/1", "https://b.example/2"), truncated.citations.map { it.url })

        val filtered = runner.run(chatSpec()) as SiRunOutcome.Completed
        assertEquals(SiFinishReason.CONTENT_FILTER, filtered.finishReason)
    }

    @Test
    fun `failed request is not retried`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(status = 429, body = """{"error":{"message":"slow down"}}""")
            enqueue(body = sseTextBody("不应被使用"))
        }

        val outcome = runner(transport).run(chatSpec())

        assertEquals(SiErrorCode.RATE_LIMITED, (outcome as SiRunOutcome.Failed).error.code)
        assertEquals(1, transport.requestCount)
    }

    @Test
    fun `rejecting a completed event records a failure with usage`() = runBlocking {
        val model = settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("OK", usage = usageJson(inputTokens = 3, outputTokens = 1)))
        }

        val outcome = runner(transport).run(testSpec()) { event ->
            if (event is SiEvent.Completed) {
                throw SiError(SiErrorCode.INVALID_RESPONSE, "SI 测试响应不完整")
            }
        }

        assertEquals(SiErrorCode.INVALID_RESPONSE, (outcome as SiRunOutcome.Failed).error.code)
        val record = usageStore.records.first().single { it.model == model }
        assertEquals(SiUsageStatus.FAILED, record.status)
        assertEquals(3L, record.usage?.inputTokens)
    }

    @Test
    fun `cancellation records cancelled and stops requesting`() = runBlocking {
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
        val cancellingRunner = SiRequestRunner(
            settings = settings,
            usageStore = usageStore,
            client = SiClient(mapOf(SiProtocol.DEEPSEEK_CHAT to adapter)),
            decryptKey = { "secret-key" },
        )

        var outcome: SiRunOutcome? = null
        val job = launch { outcome = cancellingRunner.run(chatSpec()) }
        withTimeout(5_000) { started.await() }
        job.cancel()
        job.join()

        assertNull(outcome)
        val record = usageStore.records.first().single { it.model == model }
        assertEquals(SiUsageStatus.CANCELLED, record.status)
    }

    @Test
    fun `usage ledger never stores prompts or answers`() = runBlocking {
        settings.saveTestProfile()
        val transport = FakeSiTransport().apply {
            enqueue(body = sseTextBody("SECRET-ANSWER"))
        }

        runner(transport).run(chatSpec("SECRET-QUESTION"))

        val encoded = SiUsageJsonCodec.encode(usageStore.records.first())
        assertFalse(encoded.contains("SECRET-ANSWER"))
        assertFalse(encoded.contains("SECRET-QUESTION"))
    }

    private fun runner(
        transport: SiTransport,
        decryptKey: (String) -> String = { "secret-key" },
    ) = SiRequestRunner(
        settings = settings,
        usageStore = usageStore,
        client = fakeSiClient(transport),
        decryptKey = decryptKey,
    )

    private fun newsSpec() = SiRunSpec(
        feature = SiFeature.NEWS,
        systemPrompt = SiPromptBuilder.NEWS_SYSTEM_PROMPT,
        userPrompt = SiPromptBuilder.NEWS_USER_PROMPT,
        enableSearch = true,
        maxOutputTokens = SiPromptBuilder.NEWS_MAX_OUTPUT_TOKENS,
        timeoutMs = SiPromptBuilder.REQUEST_TIMEOUT_MS,
    )

    private fun chatSpec(question: String = "QUESTION") = SiRunSpec(
        feature = SiFeature.CHAT,
        systemPrompt = SiPromptBuilder.CHAT_SYSTEM_PROMPT,
        userPrompt = question,
        enableSearch = true,
        maxOutputTokens = SiPromptBuilder.CHAT_MAX_OUTPUT_TOKENS,
        timeoutMs = SiPromptBuilder.REQUEST_TIMEOUT_MS,
    )

    private fun testSpec() = SiRunSpec(
        feature = SiFeature.TEST,
        systemPrompt = SiPromptBuilder.TEST_SYSTEM_PROMPT,
        userPrompt = SiPromptBuilder.TEST_USER_PROMPT,
        enableSearch = false,
        maxOutputTokens = SiPromptBuilder.TEST_MAX_OUTPUT_TOKENS,
        timeoutMs = SiPromptBuilder.REQUEST_TIMEOUT_MS,
    )
}
