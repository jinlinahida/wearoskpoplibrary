package com.kpoplibrary.si

import java.util.UUID

enum class SiProviderId(val id: String) {
    DEEPSEEK("deepseek"),
    CLAUDE("claude"),
    OPENAI("openai"),
    GEMINI("gemini"),
    MOONSHOT("moonshot"),
    DASHSCOPE("dashscope"),
    OPENROUTER("openrouter"),
    CUSTOM("custom");

    companion object {
        fun fromId(value: String): SiProviderId? = entries.firstOrNull { it.id.equals(value, ignoreCase = true) }
    }
}

enum class SiProtocol(val id: String) {
    DEEPSEEK_CHAT("deepseek_chat"),
    ANTHROPIC_MESSAGES("anthropic_messages"),
    OPENAI_RESPONSES("openai_responses"),
    GEMINI_INTERACTIONS("gemini_interactions"),
    OPENAI_CHAT("openai_chat");

    companion object {
        fun fromId(value: String): SiProtocol? = entries.firstOrNull { it.id.equals(value, ignoreCase = true) }
    }
}

data class SiProfile(
    val id: UUID,
    val providerId: SiProviderId,
    val protocol: SiProtocol,
    val baseUrl: String,
    val model: String?,
    val encryptedApiKey: String,
    val createdAt: Long,
    val updatedAt: Long,
) {
    override fun toString(): String = "SiProfile(id=$id, provider=$providerId, model=$model, key=••••)"
}

data class SiSettings(
    val schemaVersion: Int,
    val profiles: List<SiProfile>,
    val activeProfileId: UUID?,
)

data class SiPairingPayload(
    val token: String,
    val providerId: String,
    val apiKey: String,
    val baseUrl: String,
    val model: String,
) {
    override fun toString(): String = "SiPairingPayload(provider=$providerId, key=••••)"
}

data class SiProfileDraft(
    val providerId: SiProviderId,
    val protocol: SiProtocol,
    val baseUrl: String,
    val model: String?,
    val apiKey: String,
)

sealed interface SiPairingSaveResult {
    data object Success : SiPairingSaveResult
    data object StorageFailure : SiPairingSaveResult
    data object SecureStorageFailure : SiPairingSaveResult
}

class SiSecureStorageException(message: String, cause: Throwable? = null) : Exception(message, cause)

class SiConfigurationException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class SiRequest(
    val profile: SiProfile,
    val apiKey: String,
    val systemPrompt: String,
    val userPrompt: String,
    val enableSearch: Boolean,
    val maxOutputTokens: Int,
    val timeoutMs: Long,
    val history: List<SiTurn> = emptyList(),
    val feature: SiFeature = SiFeature.CHAT,
) {
    override fun toString(): String = "SiRequest(profile=$profile, search=$enableSearch, history=${history.size})"
}

data class SiCitation(
    val url: String,
    val title: String?,
    val publishedAt: String? = null,
    val snippet: String? = null,
    val site: String? = null,
    val cited: Boolean = true,
)

data class SiUsage(
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    val cachedInputTokens: Long? = null,
    val reasoningTokens: Long? = null,
    val searchRequests: Long? = null,
    val fetchRequests: Long? = null,
    val totalTokens: Long? = null,
    val cacheWriteTokens: Long? = null,
    val independentSearchRequests: Long? = null,
    val toolCallsStarted: Int? = null,
    val toolCallsFailed: Int? = null,
    val returnedSources: Int? = null,
    val citedSources: Int? = null,
)

enum class SiFinishReason {
    STOP,
    LENGTH,
    CONTENT_FILTER,
    UNKNOWN,
}

sealed interface SiEvent {
    data class Searching(val query: String?) : SiEvent
    data class TextDelta(val text: String) : SiEvent
    data class Citation(val citation: SiCitation) : SiEvent
    data class Completed(
        val text: String,
        val citations: List<SiCitation>,
        val usage: SiUsage?,
        val finishReason: SiFinishReason,
        val nativeState: SiNativeState? = null,
    ) : SiEvent

    data class Failed(val error: SiError) : SiEvent
}

enum class SiErrorCode {
    NETWORK_UNAVAILABLE,
    TIMEOUT,
    UNAUTHORIZED,
    FORBIDDEN,
    RATE_LIMITED,
    INVALID_REQUEST,
    MODEL_NOT_FOUND,
    SERVER_ERROR,
    INVALID_RESPONSE,
    CONTENT_FILTERED,
    CANCELLED,
    NO_ACTIVE_PROFILE,
    UNSUPPORTED_PROVIDER,
    SECURE_STORAGE,
    UNKNOWN,
}

data class SiError(
    val code: SiErrorCode,
    override val message: String,
    override val cause: Throwable? = null,
) : Exception(message, cause)

enum class SiFeature {
    TEST,
    CHAT,
    NEWS,
}

enum class SiUsageStatus {
    STARTED,
    SUCCEEDED,
    FAILED,
    CANCELLED,
}

data class SiUsageRecord(
    val id: UUID,
    val startedAt: Long,
    val finishedAt: Long?,
    val feature: SiFeature,
    val providerId: SiProviderId,
    val model: String,
    val status: SiUsageStatus,
    val latencyMs: Long?,
    val usage: SiUsage?,
)

data class SiUsageSummary(
    val totalRequests: Int,
    val succeeded: Int,
    val failed: Int,
    val cancelled: Int,
    val unfinished: Int,
    val recordsWithUsage: Int,
    val inputTokens: Long,
    val outputTokens: Long,
    val cachedInputTokens: Long,
    val cacheWriteTokens: Long,
    val reasoningTokens: Long,
    val searchRequests: Long,
    val unknownSearchRequests: Int,
    val byProvider: Map<SiProviderId, Int>,
    val byModel: Map<String, Int>,
    val byFeature: Map<SiFeature, Int>,
    val independentSearchRequests: Long,
    val availableTokenCounts: Set<String>,
)
