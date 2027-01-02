package com.kpoplibrary.si

import java.net.URI

data class SiProviderPreset(
    val providerId: SiProviderId,
    val displayName: String,
    val defaultBaseUrl: String,
    val protocol: SiProtocol,
    val defaultModel: String? = null,
    val supportsSearch: Boolean = true,
    val usesNativeState: Boolean = false,
)

object SiProviderPresets {
    val all: List<SiProviderPreset> = listOf(
        SiProviderPreset(
            providerId = SiProviderId.DEEPSEEK,
            displayName = "DeepSeek",
            defaultBaseUrl = "https://api.deepseek.com",
            protocol = SiProtocol.DEEPSEEK_CHAT,
            defaultModel = "deepseek-flash",
            supportsSearch = true,
            usesNativeState = false,
        ),
        SiProviderPreset(
            providerId = SiProviderId.MOONSHOT,
            displayName = "Kimi（Moonshot）",
            defaultBaseUrl = "https://api.moonshot.cn/v1",
            protocol = SiProtocol.OPENAI_CHAT,
            defaultModel = "kimi-k3.2-flash",
            supportsSearch = false,
            usesNativeState = true,
        ),
        SiProviderPreset(
            providerId = SiProviderId.CLAUDE,
            displayName = "Claude",
            defaultBaseUrl = "https://api.anthropic.com",
            protocol = SiProtocol.ANTHROPIC_MESSAGES,
            defaultModel = "claude-sonnet-5-5",
            supportsSearch = true,
            usesNativeState = true,
        ),
        SiProviderPreset(
            providerId = SiProviderId.OPENAI,
            displayName = "OpenAI",
            defaultBaseUrl = "https://api.openai.com",
            protocol = SiProtocol.OPENAI_RESPONSES,
            defaultModel = "gpt-5.5",
            supportsSearch = true,
            usesNativeState = true,
        ),
        SiProviderPreset(
            providerId = SiProviderId.GEMINI,
            displayName = "Gemini",
            defaultBaseUrl = "https://generativelanguage.googleapis.com",
            protocol = SiProtocol.GEMINI_INTERACTIONS,
            defaultModel = "gemini-3.6-flash",
            supportsSearch = true,
            usesNativeState = true,
        ),
        SiProviderPreset(
            providerId = SiProviderId.DASHSCOPE,
            displayName = "阿里云百炼（Qwen）",
            defaultBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            protocol = SiProtocol.OPENAI_CHAT,
            defaultModel = "qwen-plus",
            supportsSearch = false,
        ),
        SiProviderPreset(
            providerId = SiProviderId.OPENROUTER,
            displayName = "OpenRouter",
            defaultBaseUrl = "https://openrouter.ai/api/v1",
            protocol = SiProtocol.OPENAI_CHAT,
            defaultModel = "openrouter/auto",
            supportsSearch = false,
        ),
        SiProviderPreset(
            providerId = SiProviderId.CUSTOM,
            displayName = "自定义",
            defaultBaseUrl = "",
            protocol = SiProtocol.OPENAI_CHAT,
            defaultModel = null,
            supportsSearch = false,
            usesNativeState = false,
        ),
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
