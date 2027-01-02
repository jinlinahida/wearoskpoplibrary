package com.kpoplibrary.si.provider

import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiProfile
import com.kpoplibrary.si.SiProviderId
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiTurn
import com.kpoplibrary.si.sseTextBody
import com.kpoplibrary.si.usageJson
import java.util.UUID
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CustomSiProviderTest {
    private val transport = FakeSiTransport()
    private val provider = CustomSiProvider(transport)

    @Test
    fun `streams text and usage without search tools`() = runBlocking {
        transport.enqueue(body = sseTextBody("OK", usage = usageJson(inputTokens = 10, outputTokens = 2)))

        val events = provider.stream(request()).toList()

        val completed = events.filterIsInstance<SiEvent.Completed>().single()
        assertEquals("OK", completed.text)
        assertEquals(SiFinishReason.STOP, completed.finishReason)
        assertEquals(10L, completed.usage?.inputTokens)
        assertEquals(2L, completed.usage?.outputTokens)
        val http = transport.requests.single()
        assertEquals("Bearer secret-key", http.headers["Authorization"])
        assertFalse(http.body.contains("\"tools\""))
        assertFalse(http.body.contains("web_search"))
    }

    @Test
    fun `history is included as chat messages`() = runBlocking {
        transport.enqueue(body = sseTextBody("OK"))

        provider.stream(
            request(history = listOf(SiTurn("previous question", "previous answer")))
        ).toList()

        val body = transport.requests.single().body
        assertTrue(body.contains("previous question"))
        assertTrue(body.contains("previous answer"))
        assertTrue(body.contains("\"role\":\"assistant\""))
    }

    @Test
    fun `Moonshot uses Kimi parameters and retains reasoning only in its chat history`() = runBlocking {
        transport.enqueue(body = """
            data: {"choices":[{"delta":{"reasoning_content":"before"}}]}

            data: {"choices":[{"delta":{"reasoning_content":" "}}]}

            data: {"choices":[{"delta":{"reasoning_content":"after"}}]}

            data: {"choices":[{"delta":{"content":"你好"},"finish_reason":"stop"}]}

            data: {"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":8,"completion_tokens_details":{"reasoning_tokens":6}}}

            data: [DONE]
        """.trimIndent())
        transport.enqueue(body = sseTextBody("OK"))
        val initial = request(model = null, providerId = SiProviderId.MOONSHOT)

        val events = provider.stream(initial).toList()
        val answer = events.filterIsInstance<SiEvent.Completed>().single()
        val first = transport.requests.first()
        val body = JSONObject(first.body)
        assertEquals("https://api.moonshot.cn/v1/chat/completions", first.url)
        assertEquals("kimi-k3.2-flash", body.getString("model"))
        assertEquals("low", body.getString("reasoning_effort"))
        assertTrue(body.getInt("max_completion_tokens") > initial.maxOutputTokens)
        assertTrue(body.getJSONObject("stream_options").getBoolean("include_usage"))
        assertFalse(body.has("temperature"))
        assertFalse(body.has("tools"))
        assertEquals(listOf("你好"), events.filterIsInstance<SiEvent.TextDelta>().map { it.text })
        assertEquals(6L, answer.usage?.reasoningTokens)

        val turn = SiTurn(initial.userPrompt, answer.text, nativeState = answer.nativeState)
        provider.stream(initial.copy(history = listOf(turn))).toList()
        val second = transport.requests.last()
        val assistant = JSONObject(second.body).getJSONArray("messages").getJSONObject(2)
        assertEquals("你好", assistant.getString("content"))
        assertEquals("before after", assistant.getString("reasoning_content"))
    }

    @Test
    fun `DashScope and OpenRouter connect with their preset model when left blank`() = runBlocking {
        val providers = listOf(
            Triple(SiProviderId.DASHSCOPE, "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
            Triple(SiProviderId.OPENROUTER, "https://openrouter.ai/api/v1", "openrouter/auto"),
        )
        for ((providerId, url, model) in providers) {
            transport.enqueue(body = sseTextBody("OK"))
            provider.stream(request(model = null, providerId = providerId)).toList()
            val http = transport.requests.last()
            assertEquals("$url/chat/completions", http.url)
            assertEquals(model, JSONObject(http.body).getString("model"))
            assertFalse(JSONObject(http.body).has("tools"))
        }
    }

    @Test
    fun `maps rate limit response`() = runBlocking {
        transport.enqueue(status = 429, body = """{"error":{"message":"slow down"}}""")

        val event = provider.stream(request()).toList().single()

        assertEquals(SiErrorCode.RATE_LIMITED, (event as SiEvent.Failed).error.code)
    }

    @Test
    fun `requires model`() = runBlocking {
        val event = provider.stream(request(model = null)).toList().single()

        assertEquals(SiErrorCode.INVALID_REQUEST, (event as SiEvent.Failed).error.code)
        assertEquals(0, transport.requestCount)
    }

    private fun request(
        history: List<SiTurn> = emptyList(),
        model: String? = "custom-model",
        providerId: SiProviderId = SiProviderId.CUSTOM,
    ) = SiRequest(
        profile = SiProfile(
            id = PROFILE_ID,
            providerId = providerId,
            protocol = SiProtocol.OPENAI_CHAT,
            baseUrl = SiProviderPresets.find(providerId).defaultBaseUrl.ifBlank { "https://example.com/v1" },
            model = model,
            encryptedApiKey = "enc:v1:iv:cipher",
            createdAt = 1L,
            updatedAt = 1L,
        ),
        apiKey = "secret-key",
        systemPrompt = "system",
        userPrompt = "user",
        enableSearch = false,
        maxOutputTokens = 500,
        timeoutMs = 10_000,
        history = history,
    )

    private companion object {
        val PROFILE_ID: UUID = UUID.randomUUID()
    }
}
