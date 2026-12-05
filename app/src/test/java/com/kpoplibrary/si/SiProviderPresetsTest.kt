package com.kpoplibrary.si

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SiProviderPresetsTest {
    @Test
    fun `provider presets map to expected protocols`() {
        assertEquals(SiProtocol.DEEPSEEK_CHAT, SiProviderPresets.find(SiProviderId.DEEPSEEK).protocol)
        assertEquals(SiProtocol.ANTHROPIC_MESSAGES, SiProviderPresets.find(SiProviderId.CLAUDE).protocol)
        assertEquals(SiProtocol.OPENAI_RESPONSES, SiProviderPresets.find(SiProviderId.OPENAI).protocol)
        assertEquals(SiProtocol.GEMINI_INTERACTIONS, SiProviderPresets.find(SiProviderId.GEMINI).protocol)
        assertEquals(SiProtocol.OPENAI_CHAT, SiProviderPresets.find(SiProviderId.CUSTOM).protocol)
    }

    @Test
    fun `provider capabilities and defaults are declared centrally`() {
        listOf(SiProviderId.DEEPSEEK, SiProviderId.CLAUDE, SiProviderId.OPENAI, SiProviderId.GEMINI).forEach {
            val preset = SiProviderPresets.find(it)
            assertTrue(preset.supportsSearch)
            assertFalse(preset.defaultModel.isNullOrBlank())
        }
        assertTrue(SiProviderPresets.find(SiProviderId.CLAUDE).usesNativeState)
        assertTrue(SiProviderPresets.find(SiProviderId.OPENAI).usesNativeState)
        assertTrue(SiProviderPresets.find(SiProviderId.GEMINI).usesNativeState)
        assertFalse(SiProviderPresets.find(SiProviderId.DEEPSEEK).usesNativeState)
        assertFalse(SiProviderPresets.find(SiProviderId.CUSTOM).supportsSearch)
        assertFalse(SiProviderPresets.find(SiProviderId.CUSTOM).usesNativeState)
    }

    @Test
    fun `base url normalization requires https and strips trailing slash`() {
        assertEquals("https://example.com/v1", SiProviderPresets.normalizeBaseUrl(" https://example.com/v1/ "))
        assertNull(SiProviderPresets.normalizeBaseUrl("http://example.com"))
        assertNull(SiProviderPresets.normalizeBaseUrl("https://user@example.com"))
        assertNull(SiProviderPresets.normalizeBaseUrl("https://example.com?key=secret"))
        assertNull(SiProviderPresets.normalizeBaseUrl("not a url"))
    }

    @Test
    fun `known provider can use default base url and blank model`() {
        val draft = SiProviderPresets.draftFrom(
            SiPairingPayload(
                token = "token",
                providerId = "deepseek",
                apiKey = " secret-key ",
                baseUrl = "",
                model = "",
            )
        )
        assertEquals("https://api.deepseek.com", draft.baseUrl)
        assertEquals("secret-key", draft.apiKey)
        assertNull(draft.model)
    }

    @Test
    fun `custom provider requires model and non blank key`() {
        assertThrows(SiConfigurationException::class.java) {
            SiProviderPresets.draftFrom(
                SiPairingPayload("token", "custom", "key", "https://example.com", "")
            )
        }
        assertThrows(SiConfigurationException::class.java) {
            SiProviderPresets.draftFrom(
                SiPairingPayload("token", "custom", " ", "https://example.com", "model")
            )
        }
    }
}
