package com.kpoplibrary.si

import java.net.URI

data class SiProviderPreset(
    val providerId: SiProviderId,
    val displayName: String,
    val defaultBaseUrl: String,
    val protocol: SiProtocol,
    val defaultModel: String? = null,
)

object SiProviderPresets {
    val all: List<SiProviderPreset> = listOf(
        SiProviderPreset(SiProviderId.DEEPSEEK, "DeepSeek", "https://api.deepseek.com", SiProtocol.DEEPSEEK_CHAT, "deepseek-flash"),
        SiProviderPreset(SiProviderId.CLAUDE, "Claude", "https://api.anthropic.com", SiProtocol.ANTHROPIC_MESSAGES),
        SiProviderPreset(SiProviderId.OPENAI, "OpenAI", "https://api.openai.com", SiProtocol.OPENAI_RESPONSES),
        SiProviderPreset(SiProviderId.GEMINI, "Gemini", "https://generativelanguage.googleapis.com", SiProtocol.GEMINI_INTERACTIONS),
        SiProviderPreset(SiProviderId.CUSTOM, "自定义", "", SiProtocol.OPENAI_CHAT),
    )

    fun find(providerId: SiProviderId): SiProviderPreset = all.first { it.providerId == providerId }

    fun normalizeBaseUrl(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        return runCatching {
            val uri = URI(value)
            if (!uri.scheme.equals("https", ignoreCase = true)) return null
            if (uri.host.isNullOrBlank() || uri.userInfo != null) return null
            if (uri.query != null || uri.fragment != null) return null
            uri.normalize().toString().trimEnd('/')
        }.getOrNull()
    }

    fun draftFrom(payload: SiPairingPayload): SiProfileDraft {
        val providerId = SiProviderId.fromId(payload.providerId)
            ?: throw SiConfigurationException("未知服务商")
        val preset = find(providerId)
        val baseUrl = normalizeBaseUrl(payload.baseUrl.ifBlank { preset.defaultBaseUrl })
            ?: throw SiConfigurationException("Base URL 必须为有效的 HTTPS 地址")
        val apiKey = payload.apiKey.trim()
        if (apiKey.isEmpty() || apiKey.length > 4096) {
            throw SiConfigurationException("API Key 无效")
        }
        val model = payload.model.trim().takeIf { it.isNotEmpty() }
        if (providerId == SiProviderId.CUSTOM && model == null) {
            throw SiConfigurationException("自定义服务商必须填写模型")
        }
        return SiProfileDraft(providerId, preset.protocol, baseUrl, model, apiKey)
    }
}
