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
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GeminiSiProviderTest {
    private val transport = FakeSiTransport()
    private val provider = GeminiSiProvider(transport)

    @Test
    fun `streams text grounding citations and usage`() = runBlocking {
        transport.enqueue(body = responseBody())

        val events = provider.stream(request()).toList()

        assertTrue(events.contains(SiEvent.Searching("kpop")))
        assertTrue(events.any { it is SiEvent.TextDelta && it.text == "Hello" })
        assertTrue(events.any { it is SiEvent.TextDelta && it.text == " world" })
        assertTrue(events.contains(SiEvent.Citation(SiCitation("https://example.com/a", "Example A"))))
        val completed = events.filterIsInstance<SiEvent.Completed>().single()
        assertEquals("Hello world", completed.text)
        assertEquals(SiFinishReason.STOP, completed.finishReason)
        assertEquals(10L, completed.usage?.inputTokens)
        assertEquals(2L, completed.usage?.outputTokens)
        assertEquals(3L, completed.usage?.cachedInputTokens)
        assertEquals(1L, completed.usage?.reasoningTokens)
        assertEquals(1L, completed.usage?.searchRequests)
        assertTrue(completed.nativeState?.payload?.contains("Hello world") == true)
    }

    @Test
    fun `uses header api key and streamGenerateContent endpoint`() = runBlocking {
        transport.enqueue(body = responseBody())
        provider.stream(request()).toList()

        val http = transport.requests.single()
        assertEquals("secret-key", http.headers["x-goog-api-key"])
        assertTrue(http.url.contains(":streamGenerateContent?alt=sse"))
        assertFalse(http.url.contains("secret-key"))
        assertTrue(http.body.contains("\"google_search\""))
        assertTrue(http.body.contains("\"systemInstruction\""))
        assertTrue(http.body.contains("\"maxOutputTokens\":500"))
    }

    @Test
    fun `skips thought parts`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"candidates":[{"content":{"parts":[{"text":"thinking","thought":true},{"text":"answer"}]},"finishReason":"STOP"}]}

            """.trimIndent()
        )

        val completed = provider.stream(request()).toList()
            .filterIsInstance<SiEvent.Completed>()
            .single()

        assertEquals("answer", completed.text)
    }

    @Test
    fun `native parts from history are replayed`() = runBlocking {
        transport.enqueue(body = responseBody())
        val native = SiNativeState(
            protocol = SiProtocol.GEMINI_INTERACTIONS,
            profileId = PROFILE_ID,
            payload = JSONObject()
                .put("parts", JSONArray().put(JSONObject().put("text", "previous answer")))
                .toString(),
        )

        provider.stream(request(history = listOf(SiTurn("previous question", "previous answer", nativeState = native))))
            .toList()

        val body = transport.requests.single().body
        assertTrue(body.contains("previous question"))
        assertTrue(body.contains("previous answer"))
        assertTrue(body.contains("\"role\":\"model\""))
    }

    @Test
    fun `maps max tokens to truncated completion`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"candidates":[{"content":{"parts":[{"text":"partial"}]},"finishReason":"MAX_TOKENS"}]}

            """.trimIndent()
        )

        val completed = provider.stream(request()).toList()
            .filterIsInstance<SiEvent.Completed>()
            .single()

        assertEquals(SiFinishReason.LENGTH, completed.finishReason)
    }

    @Test
    fun `maps blocked prompt to content filtered`() = runBlocking {
        transport.enqueue(
            body = """
                data: {"promptFeedback":{"blockReason":"SAFETY"}}

            """.trimIndent()
        )

        val event = provider.stream(request()).toList().single()

        assertEquals(SiErrorCode.CONTENT_FILTERED, (event as SiEvent.Failed).error.code)
    }

    @Test
    fun `maps unauthorized http response`() = runBlocking {
        transport.enqueue(status = 401, body = """{"error":{"code":401,"message":"bad key"}}""")

        val event = provider.stream(request()).toList().single()

        assertEquals(SiErrorCode.UNAUTHORIZED, (event as SiEvent.Failed).error.code)
    }

    private fun request(history: List<SiTurn> = emptyList()) = SiRequest(
        profile = SiProfile(
            id = PROFILE_ID,
            providerId = SiProviderId.GEMINI,
            protocol = SiProtocol.GEMINI_INTERACTIONS,
            baseUrl = "https://generativelanguage.googleapis.com",
            model = "gemini-3.6-flash",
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
        data: {"candidates":[{"content":{"parts":[{"text":"Hello"}]},"groundingMetadata":{"webSearchQueries":["kpop"],"groundingChunks":[{"web":{"uri":"https://example.com/a","title":"Example A"}}]}}]}

        data: {"candidates":[{"content":{"parts":[{"text":" world"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":2,"totalTokenCount":12,"cachedContentTokenCount":3,"thoughtsTokenCount":1}}

    """.trimIndent()

    private companion object {
        val PROFILE_ID: UUID = UUID.randomUUID()
    }
}
