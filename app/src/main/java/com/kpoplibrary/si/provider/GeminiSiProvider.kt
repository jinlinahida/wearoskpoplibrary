package com.kpoplibrary.si.provider

import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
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
 * Gemini GenerateContent 适配器（streamGenerateContent + alt=sse）。
 * Key 放在 x-goog-api-key 头，不进入 URL。
 */
class GeminiSiProvider(
    private val transport: SiTransport,
) : SiProviderAdapter {
    override val protocol: SiProtocol = SiProtocol.GEMINI_INTERACTIONS

    override fun stream(request: SiRequest): Flow<SiEvent> = flow {
        if (request.profile.protocol != protocol) {
            emit(SiEvent.Failed(SiError(SiErrorCode.UNSUPPORTED_PROVIDER, "当前配置不是 Gemini")))
            return@flow
        }
        val baseUrl = SiProviderPresets.normalizeBaseUrl(request.profile.baseUrl)
        if (baseUrl == null) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "Base URL 必须为 HTTPS")))
            return@flow
        }
        val model = (request.profile.model
            ?: SiProviderPresets.find(request.profile.providerId).defaultModel)
            ?.removePrefix("models/")
        if (model.isNullOrBlank()) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "未配置 Gemini 模型")))
            return@flow
        }
        val root = baseUrl
            .removeSuffix("/v1beta")
            .removeSuffix("/v1")
            .trimEnd('/')
        val endpoint = "$root/v1beta/models/$model:streamGenerateContent?alt=sse"
        val payload = buildPayload(request)

        val text = StringBuilder()
        val citations = LinkedHashMap<String, SiCitation>()
        val metadata = SiSearchMetadata()
        val citedUrls = mutableSetOf<String>()
        val searchQueries = LinkedHashSet<String>()
        var usage: SiUsage? = null
        var finishReason = SiFinishReason.UNKNOWN
        var sawChunk = false

        val call = transport.newCall(
            SiHttpRequest(
                url = endpoint,
                headers = mapOf(
                    "x-goog-api-key" to request.apiKey,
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
                    val blockReason = json.optJSONObject("promptFeedback")?.optStringOrNull("blockReason")
                    if (blockReason != null) {
                        throw SiError(
                            SiErrorCode.CONTENT_FILTERED,
                            sanitizeProviderMessage("内容被服务商过滤：$blockReason", request.apiKey),
                        )
                    }
                    sawChunk = true
                    usage = parseUsage(json.optJSONObject("usageMetadata")) ?: usage
                    val candidate = json.optJSONArray("candidates")?.optJSONObject(0) ?: return@collect
                    candidate.optJSONObject("content")?.optJSONArray("parts")?.let { parts ->
                        for (index in 0 until parts.length()) {
                            val part = parts.optJSONObject(index) ?: continue
                            if (part.optBoolean("thought", false)) continue
                            val partText = part.optStringOrNull("text") ?: continue
                            text.append(partText)
                            emit(SiEvent.TextDelta(partText))
                        }
                    }
                    val grounding = candidate.optJSONObject("groundingMetadata")
                    grounding?.optJSONArray("webSearchQueries")?.let { queries ->
                        for (index in 0 until queries.length()) {
                            val query = queries.optString(index).takeIf { it.isNotBlank() } ?: continue
                            if (searchQueries.add(query)) emit(SiEvent.Searching(query))
                        }
                    }
                    grounding?.optJSONArray("groundingChunks")?.let { chunks ->
                        val cited = mutableSetOf<Int>()
                        grounding.optJSONArray("groundingSupports")?.objects { _, support ->
                            support.optJSONArray("groundingChunkIndices")?.let { indices ->
                                for (i in 0 until indices.length()) cited.add(indices.optInt(i))
                            }
                        }
                        for (index in 0 until chunks.length()) {
                            val web = chunks.optJSONObject(index)?.optJSONObject("web") ?: continue
                            metadata.addPage(web)
                            if (index in cited) {
                                (web.optStringOrNull("uri") ?: web.optStringOrNull("url"))?.let(citedUrls::add)
                            }
                            captureCitation(
                                citations,
                                web.optStringOrNull("uri") ?: web.optStringOrNull("url"),
                                web.optStringOrNull("title"),
                            )?.let { emit(SiEvent.Citation(it)) }
                        }
                    }
                    candidate.optStringOrNull("finishReason")?.let { reason ->
                        finishReason = mapFinishReason(reason)
                    }
                }
            }
            if (!sawChunk || finishReason == SiFinishReason.UNKNOWN) {
                throw SiError(SiErrorCode.INVALID_RESPONSE, "SI 响应提前中断")
            }
            usage = if (request.enableSearch) {
                usage?.copy(searchRequests = searchQueries.size.toLong())
            } else {
                usage
            }
            val nativeState = if (text.isNotBlank()) {
                SiNativeState(
                    protocol = protocol,
                    profileId = request.profile.id,
                    payload = JSONObject()
                        .put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", text.toString()))
                        )
                        .toString(),
                )
            } else {
                null
            }
            emit(
                SiEvent.Completed(
                    text = text.toString(),
                    citations = citations.values.map { metadata.attach(it).copy(cited = it.url in citedUrls) },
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

    private fun buildPayload(request: SiRequest): JSONObject = JSONObject().apply {
        val contents = JSONArray()
        request.history.forEach { turn ->
            if (turn.question.isNotBlank()) {
                contents.put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", turn.question)))
                )
            }
            val native = turn.nativeState
            val nativeContent = if (native != null && native.protocol == protocol) {
                runCatching { JSONObject(native.payload) }.getOrNull()
            } else {
                null
            }
            val parts = nativeContent?.optJSONArray("parts")
            when {
                parts != null && parts.length() > 0 ->
                    contents.put(JSONObject().put("role", "model").put("parts", parts))

                turn.answer.isNotBlank() ->
                    contents.put(
                        JSONObject()
                            .put("role", "model")
                            .put("parts", JSONArray().put(JSONObject().put("text", turn.answer)))
                    )
            }
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", request.userPrompt)))
        )
        put("contents", contents)
        if (request.systemPrompt.isNotBlank()) {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", request.systemPrompt)))
            )
        }
        if (request.enableSearch) {
            put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        }
        put(
            "generationConfig",
            JSONObject()
                .put("maxOutputTokens", request.maxOutputTokens.coerceIn(1, 4096))
                .put("temperature", 0.2)
        )
    }

    private fun captureCitation(
        citations: LinkedHashMap<String, SiCitation>,
        url: String?,
        title: String?,
    ): SiCitation? {
        if (url.isNullOrBlank()) return null
        val citation = SiCitation(url, title)
        return if (citations.putIfAbsent(url, citation) == null) citation else null
    }

    private fun parseUsage(usage: JSONObject?): SiUsage? {
        if (usage == null) return null
        return SiUsage(
            inputTokens = usage.optLongOrNull("promptTokenCount"),
            outputTokens = usage.optLongOrNull("candidatesTokenCount"),
            cachedInputTokens = usage.optLongOrNull("cachedContentTokenCount"),
            reasoningTokens = usage.optLongOrNull("thoughtsTokenCount"),
            totalTokens = usage.optLongOrNull("totalTokenCount"),
        )
    }

    private fun mapFinishReason(value: String): SiFinishReason = when (value) {
        "STOP" -> SiFinishReason.STOP
        "MAX_TOKENS" -> SiFinishReason.LENGTH
        "SAFETY",
        "RECITATION",
        "BLOCKLIST",
        "PROHIBITED_CONTENT",
        "SPII",
        "IMAGE_SAFETY",
        -> SiFinishReason.CONTENT_FILTER

        else -> SiFinishReason.UNKNOWN
    }
}
