package com.kpoplibrary.si.provider

import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiHttpRequest
import com.kpoplibrary.si.SiProviderAdapter
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiSseParser
import com.kpoplibrary.si.SiTransport
import com.kpoplibrary.si.SiUsage
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.LinkedHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject

class DeepSeekSiProvider(
    private val transport: SiTransport,
) : SiProviderAdapter {
    override val protocol: SiProtocol = SiProtocol.DEEPSEEK_CHAT

    override fun stream(request: SiRequest): Flow<SiEvent> = flow {
        if (request.profile.protocol != protocol) {
            emit(SiEvent.Failed(SiError(SiErrorCode.UNSUPPORTED_PROVIDER, "当前配置不是 DeepSeek")))
            return@flow
        }
        val baseUrl = SiProviderPresets.normalizeBaseUrl(request.profile.baseUrl)
        if (baseUrl == null) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "Base URL 必须为 HTTPS")))
            return@flow
        }
        val model = request.profile.model ?: SiProviderPresets.find(request.profile.providerId).defaultModel
        if (model.isNullOrBlank()) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "未配置 DeepSeek 模型")))
            return@flow
        }

        val endpoint = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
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
                            put(JSONObject().put("role", "assistant").put("content", turn.answer))
                        }
                    }
                    put(JSONObject().put("role", "user").put("content", request.userPrompt))
                },
            )
            put("stream", true)
            put("temperature", 0.2)
            put("max_tokens", request.maxOutputTokens.coerceIn(1, 4096))
            if (request.enableSearch) {
                put("tools", JSONArray().put(JSONObject().put("type", "deepseek_web_search")))
            }
            if (request.maxOutputTokens <= 8) {
                put("thinking", JSONObject().put("type", "disabled"))
            }
        }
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
                    emit(SiEvent.Failed(errorFromResponse(response.status, response.body, request.apiKey)))
                    return@use
                }
                val text = StringBuilder()
                val citations = LinkedHashMap<String, SiCitation>()
                var usage: SiUsage? = null
                var finishReason = SiFinishReason.UNKNOWN
                var receivedDone = false

                SiSseParser.parse(response.body).collect { data ->
                    if (data == "[DONE]") {
                        receivedDone = true
                        return@collect
                    }
                    val json = try {
                        JSONObject(data)
                    } catch (_: Exception) {
                        throw SiError(SiErrorCode.INVALID_RESPONSE, "SI 响应格式无效")
                    }
                    if (json.has("error")) {
                        throw SiError(SiErrorCode.SERVER_ERROR, safeMessage(json.optJSONObject("error"), request.apiKey))
                    }
                    usage = parseUsage(json.optJSONObject("usage")) ?: usage
                    val choices = json.optJSONArray("choices")
                    if (choices != null && choices.length() > 0) {
                        val choice = choices.getJSONObject(0)
                        val delta = choice.optJSONObject("delta")
                        if (delta != null) {
                            val query = searchQuery(delta.optJSONObject("server_tool_event"))
                            if (query != null) emit(SiEvent.Searching(query))

                            if (!delta.isNull("content")) {
                                val part = delta.optString("content")
                                if (part.isNotEmpty()) {
                                    text.append(part)
                                    emit(SiEvent.TextDelta(part))
                                }
                            }
                            extractCitations(delta.optJSONArray("annotations")).forEach { citation ->
                                if (citations.putIfAbsent(citation.url, citation) == null) {
                                    emit(SiEvent.Citation(citation))
                                }
                            }
                            extractServerToolCitations(delta.optJSONArray("server_tool_calls")).forEach { citation ->
                                if (citations.putIfAbsent(citation.url, citation) == null) {
                                    emit(SiEvent.Citation(citation))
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
                        citations = citations.values.toList(),
                        usage = usage,
                        finishReason = finishReason,
                    )
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: SiError) {
            emit(SiEvent.Failed(error))
        } catch (error: IOException) {
            emit(SiEvent.Failed(mapIOException(error)))
        } catch (error: Exception) {
            emit(SiEvent.Failed(SiError(SiErrorCode.UNKNOWN, "SI 请求失败", error)))
        } finally {
            cancellationHandle?.dispose()
        }
    }.flowOn(Dispatchers.IO)

    private fun parseUsage(usage: JSONObject?): SiUsage? {
        if (usage == null) return null
        val inputDetails = usage.optJSONObject("input_tokens_details")
        val outputDetails = usage.optJSONObject("output_tokens_details")
        val serverToolUse = usage.optJSONObject("server_tool_use")
        return SiUsage(
            inputTokens = usage.longOrNull("input_tokens"),
            outputTokens = usage.longOrNull("output_tokens"),
            cachedInputTokens = inputDetails?.longOrNull("cached_tokens"),
            reasoningTokens = outputDetails?.longOrNull("reasoning_tokens"),
            searchRequests = serverToolUse?.longOrNull("tool_search"),
            fetchRequests = serverToolUse?.longOrNull("tool_fetch"),
            totalTokens = usage.longOrNull("total_tokens"),
        )
    }

    private fun searchQuery(event: JSONObject?): String? {
        if (event == null || event.optString("type") != "call_started") return null
        val action = event.optJSONObject("call")?.optJSONObject("action") ?: return null
        val queries = action.optJSONArray("queries") ?: return null
        return if (queries.length() > 0) queries.optString(0) else null
    }

    private fun extractCitations(annotations: JSONArray?): List<SiCitation> {
        if (annotations == null) return emptyList()
        return buildList {
            for (index in 0 until annotations.length()) {
                val annotation = annotations.optJSONObject(index) ?: continue
                if (annotation.optString("type") != "url_citation") continue
                val citation = annotation.optJSONObject("url_citation") ?: continue
                val url = citation.optString("url")
                if (url.isNotBlank()) add(SiCitation(url, citation.optString("title").takeIf { it.isNotBlank() }))
            }
        }
    }

    private fun extractServerToolCitations(calls: JSONArray?): List<SiCitation> {
        if (calls == null) return emptyList()
        return buildList {
            for (index in 0 until calls.length()) {
                val action = calls.optJSONObject(index)?.optJSONObject("action") ?: continue
                val sources = action.optJSONArray("sources") ?: continue
                for (sourceIndex in 0 until sources.length()) {
                    val source = sources.optJSONObject(sourceIndex) ?: continue
                    val url = source.optString("url")
                    if (url.isNotBlank()) {
                        add(SiCitation(url, source.optString("title").takeIf { it.isNotBlank() }))
                    }
                }
            }
        }
    }

    private fun errorFromResponse(status: Int, body: java.io.InputStream, apiKey: String): SiError {
        val raw = runCatching {
            body.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(4096)
                val count = reader.read(buffer)
                if (count > 0) String(buffer, 0, count) else ""
            }
        }.getOrDefault("")
        val message = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        val code = when (status) {
            400 -> SiErrorCode.INVALID_REQUEST
            401 -> SiErrorCode.UNAUTHORIZED
            403 -> SiErrorCode.FORBIDDEN
            404 -> SiErrorCode.MODEL_NOT_FOUND
            429 -> SiErrorCode.RATE_LIMITED
            in 500..599 -> SiErrorCode.SERVER_ERROR
            else -> SiErrorCode.INVALID_RESPONSE
        }
        return SiError(code, sanitize(message ?: "SI 请求失败（HTTP $status）", apiKey))
    }

    private fun safeMessage(error: JSONObject?, apiKey: String): String =
        sanitize(error?.optString("message")?.takeIf { it.isNotBlank() }?.take(200) ?: "SI 服务返回错误", apiKey)

    private fun sanitize(message: String, apiKey: String): String =
        if (apiKey.isNotBlank()) message.replace(apiKey, "••••") else message

    private fun mapFinishReason(value: String): SiFinishReason = when (value) {
        "stop" -> SiFinishReason.STOP
        "length" -> SiFinishReason.LENGTH
        "content_filter" -> SiFinishReason.CONTENT_FILTER
        else -> SiFinishReason.UNKNOWN
    }

    private fun mapIOException(error: IOException): SiError = when (error) {
        is SocketTimeoutException -> SiError(SiErrorCode.TIMEOUT, "SI 请求超时", error)
        is UnknownHostException,
        is ConnectException,
        -> SiError(SiErrorCode.NETWORK_UNAVAILABLE, "无法连接 SI 服务", error)
        else -> SiError(SiErrorCode.NETWORK_UNAVAILABLE, "SI 网络请求失败", error)
    }

    private fun JSONObject.longOrNull(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null
}
