package com.kpoplibrary.si

import java.util.UUID
import java.net.URI
import java.time.ZoneId
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class SiRunSpec(
    val feature: SiFeature,
    val systemPrompt: String,
    val userPrompt: String,
    val enableSearch: Boolean,
    val maxOutputTokens: Int,
    val timeoutMs: Long,
    val history: List<SiTurn> = emptyList(),
    val expectedProfile: SiProfile? = null,
)

data class SiCapabilities(
    val providerId: SiProviderId,
    val protocol: SiProtocol,
    val model: String,
    val supportsSearch: Boolean,
)

sealed interface SiRunOutcome {
    data class Completed(
        val profileId: UUID,
        val providerId: SiProviderId,
        val protocol: SiProtocol,
        val model: String,
        val latencyMs: Long,
        val text: String,
        val citations: List<SiCitation>,
        val usage: SiUsage?,
        val finishReason: SiFinishReason,
        val nativeState: SiNativeState?,
    ) : SiRunOutcome

    data class Failed(val error: SiError) : SiRunOutcome
}

/**
 * 唯一发起 SI 请求的组件：解析当前配置、解密 Key、记账、转发事件并收尾。
 *
 * [onEvent] 收到 [SiEvent.Completed] 时可以抛出 [SiError] 拒绝该结果，
 * 此时本次请求按失败记账并返回 [SiRunOutcome.Failed]。
 */
class SiRequestRunner(
    private val settings: SiSettingsRepository,
    private val usageStore: SiUsageStore,
    private val client: SiClient = SiClient(),
    private val decryptKey: (String) -> String = SiKeyStoreCrypto::decrypt,
    private val onUsageStorageError: (Throwable) -> Unit = {},
    newsTransport: SiTransport = OkHttpSiTransport(),
) {
    private val newsSearch = DeepSeekNewsSearch(newsTransport)

    /** 只检查当前配置是否可用，不发请求、不产生用量记录。 */
    suspend fun preflight(feature: SiFeature): SiError? = try {
        resolve(feature)
        null
    } catch (error: CancellationException) {
        throw error
    } catch (error: SiSecureStorageException) {
        SiError(SiErrorCode.SECURE_STORAGE, "无法读取 API Key，请重新配对", error)
    } catch (error: SiError) {
        error
    } catch (error: SiConfigurationException) {
        SiError(SiErrorCode.INVALID_REQUEST, "SI 配置无效", error)
    } catch (error: Exception) {
        SiError(SiErrorCode.UNKNOWN, "SI 配置检查失败", error)
    }

    /** 当前配置的能力；无当前配置时返回 null。 */
    suspend fun capabilities(): SiCapabilities? {
        val profile = settings.activeProfile() ?: return null
        val preset = SiProviderPresets.find(profile.providerId)
        return SiCapabilities(
            providerId = profile.providerId,
            protocol = profile.protocol,
            model = profile.model ?: preset.defaultModel ?: "未知",
            supportsSearch = preset.supportsSearch,
        )
    }

    suspend fun supportsSearch(): Boolean = capabilities()?.supportsSearch == true

    internal val activeProfiles = settings.settings.map { snapshot ->
        snapshot.profiles.firstOrNull { it.id == snapshot.activeProfileId }
    }.distinctUntilChanged()

    internal suspend fun isActive(profile: SiProfile): Boolean = settings.activeProfile() == profile

    internal suspend fun searchOfficialDeepSeekNews(
        profile: SiProfile,
        queries: Map<SiNewsFeed, String>,
        zone: ZoneId,
    ): Map<SiNewsFeed, SiNewsSearchResult> = coroutineScope {
        val resolved = resolve(SiFeature.NEWS)
        if (resolved.profile != profile || !profile.isOfficialDeepSeek()) {
            throw SiError(SiErrorCode.UNSUPPORTED_PROVIDER, "当前配置不支持 DeepSeek 官方资讯搜索")
        }
        val pending = queries.mapValues { (_, query) -> async { searchOnce(resolved, query, zone) } }
        pending.mapValues { it.value.await() }
    }

    private suspend fun searchOnce(resolved: Resolved, query: String, zone: ZoneId): SiNewsSearchResult {
        val id = UUID.randomUUID()
        val started = System.currentTimeMillis()
        var status = SiUsageStatus.FAILED
        var usage: SiUsage? = null
        try {
            recordStarted(id, started, SiFeature.NEWS, resolved.profile.providerId, resolved.model)
            usage = SiUsage(independentSearchRequests = 1)
            val result = withTimeoutOrNull(20_000) { newsSearch.search(resolved.apiKey, query, zone) }
                ?: throw SiError(SiErrorCode.TIMEOUT, "搜索超时")
            status = SiUsageStatus.SUCCEEDED
            usage = usage.copy(returnedSources = result.sources.size)
            return result
        } catch (error: CancellationException) {
            status = SiUsageStatus.CANCELLED
            throw error
        } catch (error: SiError) {
            return SiNewsSearchResult(error = error)
        } catch (_: Exception) {
            return SiNewsSearchResult(error = SiError(SiErrorCode.UNKNOWN, "搜索失败"))
        } finally {
            withContext(NonCancellable) { recordFinished(id, status, started, usage) }
        }
    }

    suspend fun run(spec: SiRunSpec, onEvent: (SiEvent) -> Unit = {}): SiRunOutcome {
        var recordId: UUID? = null
        var startedAt = 0L
        var model = "未知"
        var status = SiUsageStatus.FAILED
        var usage: SiUsage? = null
        var outcome: SiRunOutcome? = null
        try {
            val resolved = resolve(spec.feature)
            if (spec.expectedProfile != null && spec.expectedProfile != resolved.profile) {
                throw SiError(SiErrorCode.INVALID_REQUEST, "SI 配置已变更，请重新刷新")
            }
            model = resolved.model
            startedAt = System.currentTimeMillis()
            val id = UUID.randomUUID()
            recordId = id
            recordStarted(id, startedAt, spec.feature, resolved.profile.providerId, model)

            var terminal: SiEvent? = null
            client.stream(
                SiRequest(
                    profile = resolved.profile,
                    apiKey = resolved.apiKey,
                    systemPrompt = spec.systemPrompt,
                    userPrompt = spec.userPrompt,
                    enableSearch = spec.enableSearch,
                    maxOutputTokens = spec.maxOutputTokens,
                    timeoutMs = spec.timeoutMs,
                    history = spec.history,
                    feature = spec.feature,
                )
            ).collect { event ->
                if (event is SiEvent.Completed) {
                    usage = if (spec.feature == SiFeature.NEWS && !spec.enableSearch) {
                        (event.usage ?: SiUsage()).copy(searchRequests = 0)
                    } else event.usage
                }
                if (event is SiEvent.Completed || event is SiEvent.Failed) terminal = event
                onEvent(event)
            }

            outcome = when (val end = terminal) {
                is SiEvent.Completed -> {
                    status = SiUsageStatus.SUCCEEDED
                    SiRunOutcome.Completed(
                        profileId = resolved.profile.id,
                        providerId = resolved.profile.providerId,
                        protocol = resolved.profile.protocol,
                        model = model,
                        latencyMs = System.currentTimeMillis() - startedAt,
                        text = end.text,
                        citations = end.citations,
                        usage = usage,
                        finishReason = end.finishReason,
                        nativeState = end.nativeState,
                    )
                }

                is SiEvent.Failed -> SiRunOutcome.Failed(end.error)
                else -> SiRunOutcome.Failed(
                    SiError(SiErrorCode.INVALID_RESPONSE, incompleteMessage(spec.feature))
                )
            }
        } catch (error: CancellationException) {
            status = SiUsageStatus.CANCELLED
            throw error
        } catch (error: SiSecureStorageException) {
            outcome = SiRunOutcome.Failed(
                SiError(SiErrorCode.SECURE_STORAGE, "无法读取 API Key，请重新配对", error)
            )
        } catch (error: SiError) {
            outcome = SiRunOutcome.Failed(error)
        } catch (error: SiConfigurationException) {
            outcome = SiRunOutcome.Failed(SiError(SiErrorCode.INVALID_REQUEST, "SI 配置无效", error))
        } catch (error: Exception) {
            outcome = SiRunOutcome.Failed(SiError(SiErrorCode.UNKNOWN, "SI 请求失败", error))
        } finally {
            val id = recordId
            if (id != null) {
                withContext(NonCancellable) { recordFinished(id, status, startedAt, usage) }
            }
        }
        return outcome ?: SiRunOutcome.Failed(SiError(SiErrorCode.UNKNOWN, "SI 请求失败"))
    }

    private data class Resolved(val profile: SiProfile, val apiKey: String, val model: String)

    private suspend fun resolve(feature: SiFeature): Resolved {
        val profile = settings.activeProfile()
            ?: throw SiError(SiErrorCode.NO_ACTIVE_PROFILE, "请先配置并选择 SI 服务商")
        if (!client.supports(profile.protocol)) {
            throw SiError(SiErrorCode.UNSUPPORTED_PROVIDER, unsupportedMessage(feature))
        }
        val apiKey = decryptKey(profile.encryptedApiKey)
        val model = profile.model
            ?: SiProviderPresets.find(profile.providerId).defaultModel
            ?: "未知"
        return Resolved(profile, apiKey, model)
    }

    private suspend fun recordStarted(
        id: UUID,
        startedAt: Long,
        feature: SiFeature,
        providerId: SiProviderId,
        model: String,
    ) {
        try {
            usageStore.recordStarted(
                SiUsageRecord(
                    id = id,
                    startedAt = startedAt,
                    finishedAt = null,
                    feature = feature,
                    providerId = providerId,
                    model = model,
                    status = SiUsageStatus.STARTED,
                    latencyMs = null,
                    usage = null,
                )
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            onUsageStorageError(error)
        }
    }

    private suspend fun recordFinished(
        id: UUID,
        status: SiUsageStatus,
        startedAt: Long,
        usage: SiUsage?,
    ) {
        try {
            val finishedAt = System.currentTimeMillis()
            usageStore.recordFinished(id, status, finishedAt, finishedAt - startedAt, usage)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            onUsageStorageError(error)
        }
    }

    private fun unsupportedMessage(feature: SiFeature): String = when (feature) {
        SiFeature.TEST -> "当前服务商尚未支持测试连接"
        else -> "当前服务商尚未支持"
    }

    private fun incompleteMessage(feature: SiFeature): String = when (feature) {
        SiFeature.TEST -> "SI 测试未返回完整响应"
        else -> "SI 未返回完整响应"
    }
}

internal fun SiProfile.isOfficialDeepSeek(): Boolean {
    if (providerId != SiProviderId.DEEPSEEK || protocol != SiProtocol.DEEPSEEK_CHAT) return false
    val uri = runCatching { URI(baseUrl) }.getOrNull() ?: return false
    return uri.scheme.equals("https", true) && uri.host.equals("api.deepseek.com", true) &&
        uri.port in listOf(-1, 443) && uri.userInfo == null && uri.query == null && uri.fragment == null &&
        uri.rawPath.orEmpty().trimEnd('/') in listOf("", "/v1", "/chat/completions", "/v1/chat/completions")
}
