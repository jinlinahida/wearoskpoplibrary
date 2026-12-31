package com.kpoplibrary.si.provider

import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiHttpCall
import com.kpoplibrary.si.SiHttpRequest
import com.kpoplibrary.si.SiHttpResponse
import com.kpoplibrary.si.SiProfile
import com.kpoplibrary.si.SiProviderId
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiTransport
import com.kpoplibrary.si.SiUsage
import java.io.ByteArrayInputStream
import java.util.ArrayDeque
import java.util.UUID
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeepSeekSiProviderTest {
    private val transport = FakeTransport()
    private val provider = DeepSeekSiProvider(transport)

    @Test
    fun `streams text and final usage`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"choices":[{"delta":{"content":"OK"},"finish_reason":null}]}

                data: {"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"input_tokens":3,"output_tokens":1,"input_tokens_details":{"cached_tokens":2},"output_tokens_details":{"reasoning_tokens":0},"total_tokens":4}}

                data: [DONE]

            """.trimIndent()
        )

        val events = provider.stream(request(enableSearch = false)).toList()

        assertTrue(events.any { it == SiEvent.TextDelta("OK") })
        val completed = events.filterIsInstance<SiEvent.Completed>().single()
        assertEquals("OK", completed.text)
        assertEquals(SiFinishReason.STOP, completed.finishReason)
        assertEquals(
            SiUsage(
                inputTokens = 3,
                outputTokens = 1,
                cachedInputTokens = 2,
                reasoningTokens = 0,
                totalTokens = 4,
            ),
            completed.usage,
        )
        val recorded = transport.takeRequest()
        assertEquals("https://api.deepseek.com/chat/completions", recorded.url)
        assertEquals("Bearer secret-key", recorded.headers["Authorization"])
        assertTrue(!recorded.body.contains("deepseek_web_search"))
        assertTrue(recorded.body.contains("\"thinking\":{\"type\":\"disabled\"}"))
    }

    @Test
    fun `normalizes search events citations and search usage`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"choices":[{"delta":{"server_tool_event":{"type":"call_started","call":{"action":{"queries":["latest kpop"]}}}},"finish_reason":null}]}

                data: {"choices":[{"delta":{"content":"News"},"finish_reason":null}]}

                data: {"choices":[{"delta":{"annotations":[{"type":"url_citation","url_citation":{"url":"https://example.com/news","title":"Example"}}]},"finish_reason":"stop"}],"usage":{"server_tool_use":{"tool_search":1,"tool_fetch":0}}}

                data: [DONE]

            """.trimIndent()
        )

        val events = provider.stream(request(enableSearch = true)).toList()

        assertTrue(events.contains(SiEvent.Searching("latest kpop")))
        assertTrue(events.any { it is SiEvent.Citation && it.citation.url == "https://example.com/news" })
        val completed = events.filterIsInstance<SiEvent.Completed>().single()
        assertEquals(1L, completed.usage?.searchRequests)
        assertTrue(transport.takeRequest().body.contains("deepseek_web_search"))
    }

    @Test
    fun `reads official search event and only reports cited sources`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"choices":[{"delta":{},"server_tool_event":{"type":"call_started","call":{"action":{"queries":["recent kpop"]}}},"finish_reason":null}]}

                data: {"choices":[{"delta":{"content":"News","annotations":[{"type":"url_citation","url_citation":{"url":"https://example.com/cited","title":"Cited"}}],"server_tool_calls":[{"index":0,"calls":[{"status":"completed","sources":[{"url":"https://example.com/uncited","title":"Uncited"}]}]}]},"finish_reason":"stop"}]}

                data: [DONE]

            """.trimIndent()
        )
        val events = provider.stream(request(enableSearch = true)).toList()
        assertTrue(events.contains(SiEvent.Searching("recent kpop")))
        val completed = events.filterIsInstance<SiEvent.Completed>().single()
        assertEquals(listOf("https://example.com/cited"), completed.citations.map { it.url })
    }

    @Test
    fun `maps unauthorized response`() = runBlocking {
        transport.enqueue(status = 401, body = """{"error":{"message":"bad key"}}""")
        val event = provider.stream(request()).toList().single()
        assertEquals(SiErrorCode.UNAUTHORIZED, (event as SiEvent.Failed).error.code)
    }

    @Test
    fun `maps http 200 error chunk`() = runBlocking {
        transport.enqueue(body = "data: {\"error\":{\"message\":\"server failed\"}}\n\ndata: [DONE]\n\n")
        val event = provider.stream(request()).toList().single()
        assertEquals(SiErrorCode.SERVER_ERROR, (event as SiEvent.Failed).error.code)
    }

    @Test
    fun `marks truncated completion`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"choices":[{"delta":{"content":"partial"},"finish_reason":"length"}]}

                data: [DONE]

            """.trimIndent()
        )
        val completed = provider.stream(request()).toList().filterIsInstance<SiEvent.Completed>().single()
        assertEquals(SiFinishReason.LENGTH, completed.finishReason)
    }

    @Test
    fun joinsFinalSourcesToActualAnnotationsAcrossStepsAndDeduplicatesFailures() = runBlocking {
        transport.enqueue(body = """
            data: {"choices":[{"server_tool_event":{"type":"call_started","step":0,"call":{"id":"s0","action":{"queries":["query"]}}},"delta":{}}]}

            data: {"choices":[{"server_tool_event":{"type":"call_completed","step":0,"call":{"id":"s0","status":"failed","error":{"code":"failed"}}},"delta":{}}]}

            data: {"choices":[{"server_tool_event":{"type":"call_started","step":1,"call":{"id":"s1","action":{"queries":["second"]}}},"delta":{"content":"回答"}}]}

            data: {"choices":[{"server_tool_event":{"type":"call_completed","step":1,"call":{"id":"s1","status":"completed","sources":[{"url":"https://example.com/a","title":"原始标题","published_at":"2026-12-12T13:00:00Z"}]}},"delta":{}}]}

            data: {"choices":[{"delta":{"server_tool_calls":[{"index":0,"calls":[{"id":"s0","status":"failed","sources":[{"url":"https://example.com/bad","published_at":"2026-12-13"}]}]},{"index":1,"calls":[{"id":"s1","status":"completed","sources":[{"url":"https://example.com/a","title":"原始标题","published_at":"2026-12-12T13:00:00Z","snippet":"正文"},{"url":"https://example.com/uncited","title":"未引用"}]},{"id":"s2","status":"completed","page":{"url":"https://example.com/b","published_at":"2026-12-12","title":"另一页"}}]}],"annotations":[{"type":"url_citation","url_citation":{"url":"https://example.com/a","title":"A"}},{"type":"url_citation","url_citation":{"url":"https://example.com/b","title":"B"}}]},"finish_reason":"stop"}],"usage":{"prompt_tokens":9,"completion_tokens":6,"server_tool_use":{"tool_search":2}}}

            data: [DONE]

        """.trimIndent())
        val events = provider.stream(request(enableSearch = true)).toList()
        assertEquals(listOf("query", "second"), events.filterIsInstance<SiEvent.Searching>().map { it.query })
        val done = events.filterIsInstance<SiEvent.Completed>().single()
        assertEquals(listOf("原始标题", "另一页"), done.citations.map { it.title })
        assertEquals(listOf("2026-12-12T13:00:00Z", "2026-12-12"), done.citations.map { it.publishedAt })
        assertEquals("正文", done.citations.first().snippet)
        assertEquals(2, done.usage?.toolCallsStarted)
        assertEquals(1, done.usage?.toolCallsFailed)
        assertEquals(3, done.usage?.returnedSources)
        assertEquals(2, done.usage?.citedSources)
        assertEquals(2L, done.usage?.searchRequests)
        assertEquals(9L, done.usage?.inputTokens)
        assertEquals(6L, done.usage?.outputTokens)
    }

    private fun request(enableSearch: Boolean = false): SiRequest = SiRequest(
        profile = SiProfile(
            id = UUID.randomUUID(),
            providerId = SiProviderId.DEEPSEEK,
            protocol = SiProtocol.DEEPSEEK_CHAT,
            baseUrl = "https://api.deepseek.com",
            model = "deepseek-flash",
            encryptedApiKey = "enc:v1:iv:cipher",
            createdAt = 1L,
            updatedAt = 1L,
        ),
        apiKey = "secret-key",
        systemPrompt = "system",
        userPrompt = "user",
        enableSearch = enableSearch,
        maxOutputTokens = if (enableSearch) 400 else 8,
        timeoutMs = 10_000,
    )

    private data class ResponseSpec(
        val status: Int,
        val contentType: String,
        val body: String,
    )

    private class FakeTransport : SiTransport {
        private val responses = ArrayDeque<ResponseSpec>()
        private val requests = ArrayDeque<SiHttpRequest>()

        fun enqueue(
            status: Int = 200,
            contentType: String = "text/event-stream",
            body: String,
        ) {
            responses.add(ResponseSpec(status, contentType, body))
        }

        fun takeRequest(): SiHttpRequest = requests.removeFirst()

        override fun newCall(request: SiHttpRequest): SiHttpCall {
            requests.add(request)
            val response = responses.removeFirst()
            return object : SiHttpCall {
                override fun execute(): SiHttpResponse = SiHttpResponse(
                    status = response.status,
                    contentType = response.contentType,
                    body = ByteArrayInputStream(response.body.toByteArray(Charsets.UTF_8)),
                    closeAction = {},
                )

                override fun cancel() = Unit
            }
        }
    }
}
