package com.kpoplibrary.si.provider

import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiProfile
import com.kpoplibrary.si.SiProviderId
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiTurn
import com.kpoplibrary.si.sseTextBody
import com.kpoplibrary.si.usageJson
import java.util.UUID
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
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
    ) = SiRequest(
        profile = SiProfile(
            id = PROFILE_ID,
            providerId = SiProviderId.CUSTOM,
            protocol = SiProtocol.OPENAI_CHAT,
            baseUrl = "https://example.com/v1",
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
