package com.kpoplibrary.si

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiProfileJsonCodecTest {
    @Test
    fun `profile round trip preserves fields`() {
        val profile = SiProfile(
            id = UUID.randomUUID(),
            providerId = SiProviderId.OPENAI,
            protocol = SiProtocol.OPENAI_RESPONSES,
            baseUrl = "https://api.openai.com",
            model = null,
            encryptedApiKey = "enc:v1:iv:cipher",
            createdAt = 10L,
            updatedAt = 20L,
        )
        val decoded = SiProfileJsonCodec.decode(SiProfileJsonCodec.encode(listOf(profile)))
        assertEquals(listOf(profile), decoded)
    }

    @Test
    fun `profile string representation redacts encrypted key`() {
        val profile = SiProfile(
            id = UUID.randomUUID(),
            providerId = SiProviderId.DEEPSEEK,
            protocol = SiProtocol.DEEPSEEK_CHAT,
            baseUrl = "https://api.deepseek.com",
            model = "model",
            encryptedApiKey = "enc:v1:super-secret-cipher",
            createdAt = 1L,
            updatedAt = 2L,
        )
        assertFalse(profile.toString().contains("super-secret-cipher"))
    }

    @Test
    fun `plaintext key is rejected`() {
        val raw = """
            [{
              "id": "00000000-0000-0000-0000-000000000001",
              "providerId": "deepseek",
              "protocol": "deepseek_chat",
              "baseUrl": "https://api.deepseek.com",
              "model": null,
              "encryptedApiKey": "plaintext-secret",
              "createdAt": 1,
              "updatedAt": 2
            }]
        """.trimIndent()
        assertThrows(SiConfigurationException::class.java) { SiProfileJsonCodec.decode(raw) }
    }
}
