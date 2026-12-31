package com.kpoplibrary.si

import com.kpoplibrary.si.provider.ClaudeSiProvider
import com.kpoplibrary.si.provider.CustomSiProvider
import com.kpoplibrary.si.provider.DeepSeekSiProvider
import com.kpoplibrary.si.provider.GeminiSiProvider
import com.kpoplibrary.si.provider.OpenAiSiProvider
import java.util.UUID
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SiHttpsEnforcementTest {
    @Test
    fun `deepseek rejects http base url without sending a request`() =
        assertRejected(SiProtocol.DEEPSEEK_CHAT) { DeepSeekSiProvider(it) }

    @Test
    fun `claude rejects http base url without sending a request`() =
        assertRejected(SiProtocol.ANTHROPIC_MESSAGES) { ClaudeSiProvider(it) }

    @Test
    fun `openai rejects http base url without sending a request`() =
        assertRejected(SiProtocol.OPENAI_RESPONSES) { OpenAiSiProvider(it) }

    @Test
    fun `gemini rejects http base url without sending a request`() =
        assertRejected(SiProtocol.GEMINI_INTERACTIONS) { GeminiSiProvider(it) }

    @Test
    fun `custom rejects http base url without sending a request`() =
        assertRejected(SiProtocol.OPENAI_CHAT) { CustomSiProvider(it) }

    private fun assertRejected(
        protocol: SiProtocol,
        providerFactory: (SiTransport) -> SiProviderAdapter,
    ) = runBlocking {
        val transport = FakeSiTransport()
        val events = providerFactory(transport).stream(
            SiRequest(
                profile = SiProfile(
                    id = UUID.randomUUID(),
                    providerId = SiProviderId.DEEPSEEK,
                    protocol = protocol,
                    baseUrl = "http://example.com",
                    model = "test-model",
                    encryptedApiKey = "enc:v1:iv:cipher",
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
                apiKey = "secret-key",
                systemPrompt = "system",
                userPrompt = "user",
                enableSearch = false,
                maxOutputTokens = 8,
                timeoutMs = 10_000,
            )
        ).toList()

        val failed = events.single() as SiEvent.Failed
        assertEquals(SiErrorCode.INVALID_REQUEST, failed.error.code)
        assertTrue(failed.error.message.contains("HTTPS"))
        assertEquals(0, transport.requestCount)
    }
}
