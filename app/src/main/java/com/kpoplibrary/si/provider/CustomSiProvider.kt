package com.kpoplibrary.si.provider

import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiHttpRequest
import com.kpoplibrary.si.SiNativeState
import com.kpoplibrary.si.SiProviderAdapter
import com.kpoplibrary.si.SiProviderId
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiSseParser
import com.kpoplibrary.si.SiTransport
import com.kpoplibrary.si.SiUsage
import com.kpoplibrary.si.errorFromHttpResponse
import com.kpoplibrary.si.mapProviderIOException
import com.kpoplibrary.si.optLongOrNull
import com.kpoplibrary.si.sanitizeProviderMessage
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject

/**
 * 预设和自定义服务商共用的 OpenAI 兼容 Chat Completions 适配器。
 */
class CustomSiProvider(
    private val transport: SiTransport,
) : SiProviderAdapter {
    override val protocol: SiProtocol = SiProtocol.OPENAI_CHAT

    override fun stream(request: SiRequest): Flow<SiEvent> = flow {
        if (request.profile.protocol != protocol) {
            emit(SiEvent.Failed(SiError(SiErrorCode.UNSUPPORTED_PROVIDER, "当前配置不使用 Chat Completions")))
            return@flow
        }
        val baseUrl = SiProviderPresets.normalizeBaseUrl(request.profile.baseUrl)
        if (baseUrl == null) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "Base URL 必须为 HTTPS")))
            return@flow
        }
        val model = request.profile.model ?: SiProviderPresets.find(request.profile.providerId).defaultModel
        if (model.isNullOrBlank()) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "未配置服务商模型")))
            return@flow
        }
        val moonshot = request.profile.providerId == SiProviderId.MOONSHOT
        val kimiK3 = moonshot && model.startsWith("kimi-k3")
        val endpoint = if (baseUrl.endsWith("/chat/completions")) {
            baseUrl
        } else {
            "$baseUrl/chat/completions"
        }
        val payload = JSONObject().apply {
            put("model", model)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", request.systemPrompt))
                    request.history.forEach { turn ->
                        if (turn.question.isNotBlank()) {
                            put(JSONObject().put("role", "user").put("content", turn.question))
                        }
                        if (turn.answer.isNotBlank()) {
                            val message = JSONObject().put("role", "assistant").put("content", turn.answer)
                            val native = turn.nativeState
                            if (kimiK3 && native?.profileId == request.profile.id && native.protocol == protocol) {
                                message.put("reasoning_content", native.payload)
                            }
                            put(message)
                        }
                    }
                    put(JSONObject().put("role", "user").put("content", request.userPrompt))
                },
            )
            put("stream", true)
            if (moonshot) {
                put("stream_options", JSONObject().put("include_usage", true))
                if (kimiK3) {
                    put("reasoning_effort", "low")
                    // K3 的上限同时包含思考与回答，预留空间给思考。
                    put("max_completion_tokens", request.maxOutputTokens.coerceIn(1, 4096) + 2048)
                } else {
                    put("max_tokens", request.maxOutputTokens.coerceIn(1, 4096))
                }
            } else {
                put("temperature", 0.2)
                put("max_tokens", request.maxOutputTokens.coerceIn(1, 4096))
            }
        }

        val text = StringBuilder()
        val reasoning = StringBuilder()
        var usage: SiUsage? = null
        var finishReason = SiFinishReason.UNKNOWN
        var receivedDone = false

        val call = transport.newCall(
            SiHttpRequest(
                url = endpoint,
                headers = mapOf(
                    "Authorization" to "Bearer ${request.apiKey}",
                    "Content-Type" to "application/json; charset=utf-8",
                    "Accept" to "text/event-stream",
                ),
                body = payload.toString(),
                timeoutMs = request.timeoutMs,
            )
        )
        val cancellationHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }

        try {
            call.execute().use { response ->
                if (response.status !in 200..299) {
                    throw errorFromHttpResponse(response.status, response.body, request.apiKey)
                }
                SiSseParser.parse(response.body).collect { data ->
                    if (data == "[DONE]") {
                        receivedDone = true
                        return@collect
                    }
                    val json = JSONObject(data)
                    if (json.has("error")) {
                        val error = json.optJSONObject("error")
                        throw SiError(
                            SiErrorCode.SERVER_ERROR,
                            sanitizeProviderMessage(
                                error?.optString("message")?.takeIf { it.isNotBlank() }
                                    ?: "SI 服务返回错误",
                                request.apiKey,
                            ),
                        )
                    }
                    usage = parseUsage(json.optJSONObject("usage")) ?: usage
                    val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: return@collect
                    choice.optJSONObject("delta")?.let { delta ->
                        if (kimiK3 && !delta.isNull("reasoning_content")) {
                            reasoning.append(delta.optString("reasoning_content"))
                        }
                        if (!delta.isNull("content")) {
                            val part = delta.optString("content")
                            if (part.isNotEmpty()) {
                                text.append(part)
                                emit(SiEvent.TextDelta(part))
                            }
                        }
                    }
                    if (!choice.isNull("finish_reason")) {
                        finishReason = mapFinishReason(choice.optString("finish_reason"))
                    }
                }
            }
            if (!receivedDone && finishReason == SiFinishReason.UNKNOWN) {
                throw SiError(SiErrorCode.INVALID_RESPONSE, "SI 响应提前中断")
            }
            emit(
                SiEvent.Completed(
                    text = text.toString(),
                    citations = emptyList(),
                    usage = usage,
                    finishReason = finishReason,
                    nativeState = if (reasoning.isEmpty()) null
                    else SiNativeState(protocol, request.profile.id, reasoning.toString()),
                )
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: SiError) {
            emit(SiEvent.Failed(error))
        } catch (error: IOException) {
            emit(SiEvent.Failed(mapProviderIOException(error)))
        } catch (error: Exception) {
            emit(SiEvent.Failed(SiError(SiErrorCode.UNKNOWN, "SI 请求失败", error)))
        } finally {
            cancellationHandle?.dispose()
        }
    }.flowOn(Dispatchers.IO)

    private fun parseUsage(usage: JSONObject?): SiUsage? {
        if (usage == null) return null
        return SiUsage(
            inputTokens = usage.optLongOrNull("prompt_tokens") ?: usage.optLongOrNull("input_tokens"),
            outputTokens = usage.optLongOrNull("completion_tokens") ?: usage.optLongOrNull("output_tokens"),
            cachedInputTokens = usage.optJSONObject("prompt_tokens_details")?.optLongOrNull("cached_tokens")
                ?: usage.optJSONObject("input_tokens_details")?.optLongOrNull("cached_tokens"),
            cacheWriteTokens = usage.optJSONObject("prompt_tokens_details")?.optLongOrNull("cache_write_tokens"),
            reasoningTokens = usage.optJSONObject("completion_tokens_details")?.optLongOrNull("reasoning_tokens")
                ?: usage.optJSONObject("output_tokens_details")?.optLongOrNull("reasoning_tokens"),
            totalTokens = usage.optLongOrNull("total_tokens"),
        )
    }

    private fun mapFinishReason(value: String): SiFinishReason = when (value) {
        "stop" -> SiFinishReason.STOP
        "length" -> SiFinishReason.LENGTH
        "content_filter" -> SiFinishReason.CONTENT_FILTER
        else -> SiFinishReason.UNKNOWN
    }
}
