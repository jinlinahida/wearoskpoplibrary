package com.kpoplibrary.si.provider

import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFeature
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiHttpRequest
import com.kpoplibrary.si.SiNativeState
import com.kpoplibrary.si.SiProviderAdapter
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiSseParser
import com.kpoplibrary.si.SiTransport
import com.kpoplibrary.si.SiUsage
import com.kpoplibrary.si.errorFromHttpResponse
import com.kpoplibrary.si.mapProviderIOException
import com.kpoplibrary.si.optLongOrNull
import com.kpoplibrary.si.optStringOrNull
import com.kpoplibrary.si.sanitizeProviderMessage
import java.io.IOException
import java.util.LinkedHashMap
import java.util.LinkedHashSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import com.kpoplibrary.si.cancelWithParent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject

/**
 * OpenAI Responses API 适配器。
 * 使用 store=false，多轮通过回传上一轮 output items 维持上下文。
 */
class OpenAiSiProvider(
    private val transport: SiTransport,
) : SiProviderAdapter {
    override val protocol: SiProtocol = SiProtocol.OPENAI_RESPONSES

    override fun stream(request: SiRequest): Flow<SiEvent> = flow {
        if (request.profile.protocol != protocol) {
            emit(SiEvent.Failed(SiError(SiErrorCode.UNSUPPORTED_PROVIDER, "当前配置不是 OpenAI")))
            return@flow
        }
        val baseUrl = SiProviderPresets.normalizeBaseUrl(request.profile.baseUrl)
        if (baseUrl == null) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "Base URL 必须为 HTTPS")))
            return@flow
        }
        val model = request.profile.model ?: SiProviderPresets.find(request.profile.providerId).defaultModel
        if (model.isNullOrBlank()) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "未配置 OpenAI 模型")))
            return@flow
        }
        val endpoint = when {
            baseUrl.endsWith("/v1/responses") -> baseUrl
            baseUrl.endsWith("/v1") -> "$baseUrl/responses"
            else -> "$baseUrl/v1/responses"
        }
        val payload = buildPayload(request, model)

        val text = StringBuilder()
        val citations = LinkedHashMap<String, SiCitation>()
        val metadata = SiSearchMetadata()
        val outputItems = mutableListOf<JSONObject>()
        val searchIds = LinkedHashSet<String>()
        var usage: SiUsage? = null
        var finishReason = SiFinishReason.UNKNOWN
        var terminal = false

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
        val cancellationHandle = call.cancelWithParent()

        try {
            call.execute().use { response ->
                if (response.status !in 200..299) {
                    throw errorFromHttpResponse(response.status, response.body, request.apiKey)
                }
                SiSseParser.parse(response.body).collect { data ->
                    val json = JSONObject(data)
                    val type = json.optString("type")
                    when (type) {
                        "response.output_text.delta" -> {
                            val delta = json.optString("delta")
                            if (delta.isNotEmpty()) {
                                text.append(delta)
                                emit(SiEvent.TextDelta(delta))
                            }
                        }

                        "response.output_text.annotation.added" -> {
                            val annotation = json.optJSONObject("annotation")
                            captureCitation(annotation, citations)?.let { emit(SiEvent.Citation(it)) }
                        }

                        "response.output_item.added", "response.output_item.done" -> {
                            val item = json.optJSONObject("item") ?: return@collect
                            if (item.optString("type") == "web_search_call") {
                                searchIds.add(item.optString("id").ifBlank { "search-${searchIds.size}" })
                                searchQuery(item)?.let { emit(SiEvent.Searching(it)) }
                            }
                            if (type == "response.output_item.done") {
                                outputItems.add(JSONObject(item.toString()))
                            }
                        }

                        "response.completed", "response.incomplete" -> {
                            terminal = true
                            val responseObject = json.optJSONObject("response")
                            usage = parseUsage(responseObject?.optJSONObject("usage")) ?: usage
                            val finalItems = finishedOutputItems(responseObject, outputItems)
                            if (finalItems.isNotEmpty()) {
                                outputItems.clear()
                                outputItems.addAll(finalItems)
                            }
                            finalItems.forEach { item ->
                                if (item.optString("type") == "web_search_call") {
                                    searchIds.add(item.optString("id").ifBlank { "search-${searchIds.size}" })
                                }
                            }
                            finishReason = if (type == "response.incomplete") {
                                mapIncompleteReason(
                                    responseObject
                                        ?.optJSONObject("incomplete_details")
                                        ?.optStringOrNull("reason")
                                )
                            } else {
                                SiFinishReason.STOP
                            }
                        }

                        "response.failed" -> {
                            val responseObject = json.optJSONObject("response")
                            val error = responseObject?.optJSONObject("error") ?: json.optJSONObject("error")
                            throw SiError(
                                SiErrorCode.SERVER_ERROR,
                                sanitizeProviderMessage(
                                    error?.optString("message")?.takeIf { it.isNotBlank() }
                                        ?: "SI 服务返回错误",
                                    request.apiKey,
                                ),
                            )
                        }

                        "error" -> {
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
                    }
                }
            }
            if (!terminal) {
                throw SiError(SiErrorCode.INVALID_RESPONSE, "SI 响应提前中断")
            }
            outputItems.forEach { item ->
                if (item.optString("type") == "web_search_call" && item.optString("status") == "completed") {
                    item.optJSONObject("action")?.optJSONArray("sources")?.objects { _, page -> metadata.addPage(page) }
                    metadata.addPage(item.optJSONObject("page"))
                }
                item.optJSONArray("content")?.objects { _, part ->
                    part.optJSONArray("annotations")?.objects { _, annotation -> captureCitation(annotation, citations) }
                }
            }
            val nativeState = if (outputItems.isNotEmpty()) {
                SiNativeState(
                    protocol = protocol,
                    profileId = request.profile.id,
                    payload = JSONArray(outputItems).toString(),
                )
            } else {
                null
            }
            usage = if (request.enableSearch) {
                usage?.copy(searchRequests = searchIds.size.toLong())
            } else {
                usage
            }
            emit(
                SiEvent.Completed(
                    text = text.toString(),
                    citations = citations.values.map(metadata::attach),
                    usage = usage,
                    finishReason = finishReason,
                    nativeState = nativeState,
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
            cancellationHandle.complete()
        }
    }.flowOn(Dispatchers.IO)

    private fun buildPayload(request: SiRequest, model: String): JSONObject = JSONObject().apply {
        put("model", model)
        put("instructions", request.systemPrompt)
        put("input", buildInput(request))
        put("stream", true)
        put("store", false)
        put("temperature", 0.2)
        put("max_output_tokens", request.maxOutputTokens.coerceIn(1, 4096))
        if (request.enableSearch) {
            put("tools", JSONArray().put(JSONObject().put("type", "web_search")))
        }
        val include = JSONArray()
        if (request.history.isNotEmpty()) include.put("reasoning.encrypted_content")
        if (request.enableSearch && request.feature == SiFeature.NEWS) include.put("web_search_call.action.sources")
        if (include.length() > 0) put("include", include)
    }

    private fun buildInput(request: SiRequest): JSONArray = JSONArray().apply {
        request.history.forEach { turn ->
            if (turn.question.isNotBlank()) put(userMessage(turn.question))
            val native = turn.nativeState
            val nativeItems = if (native != null && native.protocol == protocol) {
                runCatching { JSONArray(native.payload) }.getOrNull()
            } else {
                null
            }
            if (nativeItems != null && nativeItems.length() > 0) {
                for (i in 0 until nativeItems.length()) put(nativeItems.get(i))
            } else if (turn.answer.isNotBlank()) {
                put(assistantMessage(turn.answer))
            }
        }
        put(userMessage(request.userPrompt))
    }

    private fun userMessage(text: String): JSONObject = JSONObject()
        .put("type", "message")
        .put("role", "user")
        .put(
            "content",
            JSONArray().put(JSONObject().put("type", "input_text").put("text", text))
        )

    private fun assistantMessage(text: String): JSONObject = JSONObject()
        .put("type", "message")
        .put("role", "assistant")
        .put(
            "content",
            JSONArray().put(JSONObject().put("type", "output_text").put("text", text))
        )

    private fun finishedOutputItems(
        responseObject: JSONObject?,
        accumulated: List<JSONObject>,
    ): List<JSONObject> {
        val output = responseObject?.optJSONArray("output")
        if (output != null && output.length() > 0) {
            return List(output.length()) { output.getJSONObject(it) }
        }
        return accumulated
    }

    private fun searchQuery(item: JSONObject): String? {
        val action = item.optJSONObject("action") ?: return null
        action.optStringOrNull("query")?.let { return it }
        val queries = action.optJSONArray("queries") ?: return null
        return if (queries.length() > 0) queries.optString(0).takeIf { it.isNotBlank() } else null
    }

    private fun captureCitation(
        annotation: JSONObject?,
        citations: LinkedHashMap<String, SiCitation>,
    ): SiCitation? {
        if (annotation == null) return null
        if (annotation.optString("type") != "url_citation") return null
        val nested = annotation.optJSONObject("url_citation")
        val url = annotation.optStringOrNull("url") ?: nested?.optStringOrNull("url") ?: return null
        val previous = citations[url]
        val citation = annotation.searchCitation(url, nested?.searchCitation(url, previous) ?: previous)
        citations[url] = citation
        return citation.takeIf { previous == null }
    }

    private fun parseUsage(usage: JSONObject?): SiUsage? {
        if (usage == null) return null
        return SiUsage(
            inputTokens = usage.optLongOrNull("input_tokens"),
            outputTokens = usage.optLongOrNull("output_tokens"),
            cachedInputTokens = usage.optJSONObject("input_tokens_details")?.optLongOrNull("cached_tokens"),
            reasoningTokens = usage.optJSONObject("output_tokens_details")?.optLongOrNull("reasoning_tokens"),
            totalTokens = usage.optLongOrNull("total_tokens"),
        )
    }

    private fun mapIncompleteReason(value: String?): SiFinishReason = when (value) {
        "max_output_tokens" -> SiFinishReason.LENGTH
        "content_filter" -> SiFinishReason.CONTENT_FILTER
        else -> SiFinishReason.UNKNOWN
    }
}
