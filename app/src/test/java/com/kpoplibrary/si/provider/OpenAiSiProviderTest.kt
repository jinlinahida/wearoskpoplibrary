package com.kpoplibrary.si.provider

import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFeature
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiNativeState
import com.kpoplibrary.si.SiProfile
import com.kpoplibrary.si.SiProviderId
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiTurn
import java.util.UUID
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OpenAiSiProviderTest {
    private val transport = FakeSiTransport()
    private val provider = OpenAiSiProvider(transport)

    @Test
    fun `streams text search annotation and usage`() = runBlocking {
        transport.enqueue(body = responseBody())

        val events = provider.stream(request()).toList()

        assertTrue(events.contains(SiEvent.Searching("kpop")))
        assertTrue(events.any { it is SiEvent.TextDelta && it.text == "Hello" })
        assertTrue(events.contains(SiEvent.Citation(SiCitation("https://example.com/a", "Example A"))))
        val completed = events.filterIsInstance<SiEvent.Completed>().single()
        assertEquals("Hello", completed.text)
        assertEquals(SiFinishReason.STOP, completed.finishReason)
        assertEquals(10L, completed.usage?.inputTokens)
        assertEquals(2L, completed.usage?.outputTokens)
        assertEquals(3L, completed.usage?.cachedInputTokens)
        assertEquals(1L, completed.usage?.reasoningTokens)
        assertEquals(1L, completed.usage?.searchRequests)
        assertTrue(completed.nativeState?.payload?.contains("web_search_call") == true)
        assertTrue(completed.nativeState?.payload?.contains("\"message\"") == true)
    }

    @Test
    fun `sends responses payload with store false and web search`() = runBlocking {
        transport.enqueue(body = responseBody())
        provider.stream(request()).toList()

        val http = transport.requests.single()
        assertEquals("Bearer secret-key", http.headers["Authorization"])
        assertTrue(http.body.contains("\"store\":false"))
        assertTrue(http.body.contains("\"web_search\""))
        assertTrue(http.body.contains("\"max_output_tokens\":500"))
        assertFalse(http.body.contains("secret-key"))
    }

    @Test
    fun newsRequestsIncludeSearchSourcesAndOnlyUseCitedPages() = runBlocking {
        transport.enqueue(body = """
            data: {"type":"response.output_text.delta","delta":"Hello"}

            data: {"type":"response.output_text.annotation.added","annotation":{"type":"url_citation","url":"https://example.com/a","title":"A"}}

            data: {"type":"response.completed","response":{"output":[{"type":"web_search_call","status":"completed","action":{"sources":[{"url":"https://example.com/a","title":"Original","published_date":"2026-12-13","snippet":"Direct source text"},{"url":"https://example.com/unrelated","date":"2026-12-10"}]}}]}}

        """.trimIndent())
        val result = provider.stream(request().copy(feature = SiFeature.NEWS))
            .toList().filterIsInstance<SiEvent.Completed>().single()
        val body = JSONObject(transport.requests.single().body)
        assertEquals("web_search_call.action.sources", body.getJSONArray("include").getString(0))
        assertEquals(SiCitation("https://example.com/a", "Original", "2026-12-13", "Direct source text"),
            result.citations.single())
    }

    @Test
    fun `native output items from history are replayed`() = runBlocking {
        transport.enqueue(body = responseBody())
        val native = SiNativeState(
            protocol = SiProtocol.OPENAI_RESPONSES,
            profileId = PROFILE_ID,
            payload = JSONArray().put(
                JSONObject()
                    .put("id", "msg_1")
                    .put("type", "message")
                    .put("role", "assistant")
                    .put(
                        "content",
                        JSONArray().put(JSONObject().put("type", "output_text").put("text", "previous answer")),
                    )
            ).toString(),
        )

        provider.stream(request(history = listOf(SiTurn("previous question", "previous answer", nativeState = native))))
            .toList()

        val body = transport.requests.single().body
        assertTrue(body.contains("previous question"))
        assertTrue(body.contains("previous answer"))
        assertTrue(body.contains("\"reasoning.encrypted_content\""))
    }

    @Test
    fun `incomplete response maps max output tokens to length`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"type":"response.output_text.delta","delta":"partial"}

                data: {"type":"response.incomplete","response":{"output":[],"incomplete_details":{"reason":"max_output_tokens"},"usage":{"input_tokens":5,"output_tokens":1}}}

            """.trimIndent()
        )

        val completed = provider.stream(request()).toList()
            .filterIsInstance<SiEvent.Completed>()
            .single()

        assertEquals(SiFinishReason.LENGTH, completed.finishReason)
    }

    @Test
    fun `failed response is reported as error`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"type":"response.failed","response":{"error":{"code":"server_error","message":"boom"}}}

            """.trimIndent()
        )

        val event = provider.stream(request()).toList().single()

        assertEquals(SiErrorCode.SERVER_ERROR, (event as SiEvent.Failed).error.code)
    }

    @Test
    fun `maps unauthorized http response`() = runBlocking {
        transport.enqueue(status = 401, body = """{"error":{"message":"bad key"}}""")

        val event = provider.stream(request()).toList().single()

        assertEquals(SiErrorCode.UNAUTHORIZED, (event as SiEvent.Failed).error.code)
    }

    private fun request(history: List<SiTurn> = emptyList()) = SiRequest(
        profile = SiProfile(
            id = PROFILE_ID,
            providerId = SiProviderId.OPENAI,
            protocol = SiProtocol.OPENAI_RESPONSES,
            baseUrl = "https://api.openai.com",
            model = "gpt-5.5",
            encryptedApiKey = "enc:v1:iv:cipher",
            createdAt = 1L,
            updatedAt = 1L,
        ),
        apiKey = "secret-key",
        systemPrompt = "system",
        userPrompt = "user",
        enableSearch = true,
        maxOutputTokens = 500,
        timeoutMs = 10_000,
        history = history,
    )

    private fun responseBody(): String = """
        data: {"type":"response.created","response":{}}

        data: {"type":"response.output_item.added","item":{"id":"ws_1","type":"web_search_call","action":{"type":"search","query":"kpop"}}}

        data: {"type":"response.output_text.delta","delta":"Hello"}

        data: {"type":"response.output_text.annotation.added","annotation":{"type":"url_citation","url":"https://example.com/a","title":"Example A"}}

        data: {"type":"response.output_item.done","item":{"id":"ws_1","type":"web_search_call","action":{"type":"search","query":"kpop"}}}

        data: {"type":"response.output_item.done","item":{"id":"msg_1","type":"message","role":"assistant","content":[{"type":"output_text","text":"Hello"}]}}

        data: {"type":"response.completed","response":{"output":[{"id":"ws_1","type":"web_search_call","action":{"type":"search","query":"kpop"}},{"id":"msg_1","type":"message","role":"assistant","content":[{"type":"output_text","text":"Hello"}]}],"usage":{"input_tokens":10,"output_tokens":2,"total_tokens":12,"input_tokens_details":{"cached_tokens":3},"output_tokens_details":{"reasoning_tokens":1}}}}

    """.trimIndent()

    private companion object {
        val PROFILE_ID: UUID = UUID.randomUUID()
    }
}
