package com.kpoplibrary.si.provider

import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClaudeSiProviderTest {
    private val transport = FakeSiTransport()
    private val provider = ClaudeSiProvider(transport)

    @Test
    fun `streams text search citations and usage`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"type":"message_start","message":{"usage":{"input_tokens":100,"cache_read_input_tokens":10,"cache_creation_input_tokens":5}}}

                data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hello"}}

                data: {"type":"content_block_start","index":1,"content_block":{"type":"server_tool_use","id":"srvtoolu_1","name":"web_search","input":{}}}

                data: {"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"query\":\"kpop\"}"}}

                data: {"type":"content_block_stop","index":1}

                data: {"type":"content_block_start","index":2,"content_block":{"type":"web_search_tool_result","tool_use_id":"srvtoolu_1","content":[{"type":"web_search_result","url":"https://example.com/a","title":"Example A"}]}}

                data: {"type":"content_block_start","index":3,"content_block":{"type":"text","text":""}}

                data: {"type":"content_block_delta","index":3,"delta":{"type":"text_delta","text":" world"}}

                data: {"type":"content_block_delta","index":3,"delta":{"type":"citations_delta","citation":{"type":"web_search_result_location","url":"https://example.com/a","title":"Example A"}}}

                data: {"type":"content_block_stop","index":3}

                data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":20,"server_tool_use":{"web_search_requests":1}}}

                data: {"type":"message_stop"}

            """.trimIndent()
        )

        val events = provider.stream(request()).toList()

        assertTrue(events.contains(SiEvent.Searching(null)))
        assertTrue(events.contains(SiEvent.Searching("kpop")))
        assertTrue(events.any { it is SiEvent.TextDelta && it.text == "Hello" })
        assertTrue(events.any { it is SiEvent.TextDelta && it.text == " world" })
        assertTrue(events.contains(SiEvent.Citation(SiCitation("https://example.com/a", "Example A"))))
        val completed = events.filterIsInstance<SiEvent.Completed>().single()
        assertEquals("Hello world", completed.text)
        assertEquals(SiFinishReason.STOP, completed.finishReason)
        assertEquals(100L, completed.usage?.inputTokens)
        assertEquals(20L, completed.usage?.outputTokens)
        assertEquals(10L, completed.usage?.cachedInputTokens)
        assertEquals(5L, completed.usage?.cacheWriteTokens)
        assertEquals(1L, completed.usage?.searchRequests)
        assertTrue(completed.nativeState?.payload?.contains("server_tool_use") == true)
        assertTrue(completed.nativeState?.payload?.contains("web_search_tool_result") == true)
    }

    @Test
    fun `sends anthropic headers and web search tool`() = runBlocking {
        transport.enqueue(body = simpleBody())
        provider.stream(request()).toList()

        val http = transport.requests.single()
        assertEquals("secret-key", http.headers["x-api-key"])
        assertEquals("2023-06-01", http.headers["anthropic-version"])
        assertTrue(http.body.contains("\"web_search_20250305\""))
        assertTrue(http.body.contains("\"max_uses\":5"))
        assertTrue(http.body.contains("\"max_tokens\":500"))
        assertFalse(http.body.contains("secret-key"))
    }

    @Test
    fun `pause turn continues and merges text`() = runBlocking {
        transport.enqueue(body = pauseBody("part1"))
        transport.enqueue(body = simpleBody("part2"))

        val completed = provider.stream(request()).toList()
            .filterIsInstance<SiEvent.Completed>()
            .single()

        assertEquals("part1part2", completed.text)
        assertEquals(2, transport.requestCount)
        assertTrue(transport.requests[1].body.contains("\"role\":\"assistant\""))
    }

    @Test
    fun `native blocks from history are sent back`() = runBlocking {
        transport.enqueue(body = simpleBody())
        val native = SiNativeState(
            protocol = SiProtocol.ANTHROPIC_MESSAGES,
            profileId = PROFILE_ID,
            payload = JSONArray().put(
                org.json.JSONObject().put("type", "text").put("text", "previous answer")
            ).toString(),
        )

        provider.stream(request(history = listOf(SiTurn("previous question", "previous answer", nativeState = native))))
            .toList()

        val body = transport.requests.single().body
        assertTrue(body.contains("previous question"))
        assertTrue(body.contains("previous answer"))
        assertEquals(1, countOccurrences(body, "\"role\":\"assistant\""))
    }

    @Test
    fun `maps unauthorized http response`() = runBlocking {
        transport.enqueue(status = 401, body = """{"type":"error","error":{"type":"authentication_error","message":"bad key"}}""")

        val event = provider.stream(request()).toList().single()

        assertEquals(SiErrorCode.UNAUTHORIZED, (event as SiEvent.Failed).error.code)
    }

    @Test
    fun `maps stream error event`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}

            """.trimIndent()
        )

        val event = provider.stream(request()).toList().single()

        assertEquals(SiErrorCode.SERVER_ERROR, (event as SiEvent.Failed).error.code)
    }

    @Test
    fun `maps max tokens to truncated completion`() = runBlocking {
        transport.enqueue(body = simpleBody("partial", stopReason = "max_tokens"))

        val completed = provider.stream(request()).toList()
            .filterIsInstance<SiEvent.Completed>()
            .single()

        assertEquals(SiFinishReason.LENGTH, completed.finishReason)
    }

    private fun request(history: List<SiTurn> = emptyList()) = SiRequest(
        profile = SiProfile(
            id = PROFILE_ID,
            providerId = SiProviderId.CLAUDE,
            protocol = SiProtocol.ANTHROPIC_MESSAGES,
            baseUrl = "https://api.anthropic.com",
            model = "claude-sonnet-5-5",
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

    private fun simpleBody(
        text: String = "OK",
        stopReason: String = "end_turn",
    ): String = """
        data: {"type":"message_start","message":{"usage":{"input_tokens":10}}}

        data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

        data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"$text"}}

        data: {"type":"content_block_stop","index":0}

        data: {"type":"message_delta","delta":{"stop_reason":"$stopReason"},"usage":{"output_tokens":2}}

        data: {"type":"message_stop"}

    """.trimIndent()

    private fun pauseBody(text: String): String = """
        data: {"type":"message_start","message":{"usage":{"input_tokens":10}}}

        data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

        data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"$text"}}

        data: {"type":"content_block_stop","index":0}

        data: {"type":"message_delta","delta":{"stop_reason":"pause_turn"},"usage":{"output_tokens":2}}

        data: {"type":"message_stop"}

    """.trimIndent()

    private fun countOccurrences(text: String, needle: String): Int =
        text.windowed(needle.length).count { it == needle }

    private companion object {
        val PROFILE_ID: UUID = UUID.randomUUID()
    }
}
