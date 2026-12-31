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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import com.kpoplibrary.si.cancelWithParent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject

/**
 * Claude Messages API 适配器。
 * 搜索工具使用 web_search_20250305，多轮优先回传原生 content blocks。
 */
class ClaudeSiProvider(
    private val transport: SiTransport,
) : SiProviderAdapter {
    override val protocol: SiProtocol = SiProtocol.ANTHROPIC_MESSAGES

    override fun stream(request: SiRequest): Flow<SiEvent> = flow {
        if (request.profile.protocol != protocol) {
            emit(SiEvent.Failed(SiError(SiErrorCode.UNSUPPORTED_PROVIDER, "当前配置不是 Claude")))
            return@flow
        }
        val baseUrl = SiProviderPresets.normalizeBaseUrl(request.profile.baseUrl)
        if (baseUrl == null) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "Base URL 必须为 HTTPS")))
            return@flow
        }
        val model = request.profile.model ?: SiProviderPresets.find(request.profile.providerId).defaultModel
        if (model.isNullOrBlank()) {
            emit(SiEvent.Failed(SiError(SiErrorCode.INVALID_REQUEST, "未配置 Claude 模型")))
            return@flow
        }
        val endpoint = when {
            baseUrl.endsWith("/v1/messages") -> baseUrl
            baseUrl.endsWith("/v1") -> "$baseUrl/messages"
            else -> "$baseUrl/v1/messages"
        }
        val messages = buildMessages(request)
        val allBlocks = JSONArray()
        val text = StringBuilder()
        val citations = LinkedHashMap<String, SiCitation>()
        val metadata = SiSearchMetadata()
        val citedUrls = mutableSetOf<String>()
        var usage: SiUsage? = null
        var finishReason = SiFinishReason.UNKNOWN
        var continuations = 0

        try {
            loop@ while (true) {
                val payload = buildPayload(request, model, messages)
                val call = transport.newCall(
                    SiHttpRequest(
                        url = endpoint,
                        headers = mapOf(
                            "x-api-key" to request.apiKey,
                            "anthropic-version" to ANTHROPIC_VERSION,
                            "Content-Type" to "application/json; charset=utf-8",
                            "Accept" to "text/event-stream",
                        ),
                        body = payload.toString(),
                        timeoutMs = request.timeoutMs,
                    )
                )
                val cancellationHandle = call.cancelWithParent()
                var accumulator: ClaudeBlockAccumulator? = null
                val callText = StringBuilder()
                var callFinish = SiFinishReason.UNKNOWN
                var callDone = false
                var callPause = false
                var inputTokens: Long? = null
                var outputTokens: Long? = null
                var cacheReadTokens: Long? = null
                var cacheWriteTokens: Long? = null
                var searchRequests: Long? = null

                try {
                    call.execute().use { response ->
                        if (response.status !in 200..299) {
                            throw errorFromHttpResponse(response.status, response.body, request.apiKey)
                        }
                        val blocks = ClaudeBlockAccumulator()
                        accumulator = blocks
                        SiSseParser.parse(response.body).collect { data ->
                            val json = JSONObject(data)
                            when (json.optString("type")) {
                                "message_start" -> {
                                    val callUsage = json.optJSONObject("message")?.optJSONObject("usage")
                                    inputTokens = callUsage?.optLongOrNull("input_tokens") ?: inputTokens
                                    outputTokens = callUsage?.optLongOrNull("output_tokens") ?: outputTokens
                                    cacheReadTokens = callUsage?.optLongOrNull("cache_read_input_tokens")
                                    cacheWriteTokens = callUsage?.optLongOrNull("cache_creation_input_tokens")
                                    searchRequests = callUsage
                                        ?.optJSONObject("server_tool_use")
                                        ?.optLongOrNull("web_search_requests")
                                        ?: searchRequests
                                }

                                "content_block_start" -> {
                                    val index = json.optInt("index")
                                    val block = json.optJSONObject("content_block") ?: return@collect
                                    blocks.start(index, block)
                                    when (block.optString("type")) {
                                        "server_tool_use" -> emit(SiEvent.Searching(null))
                                        "web_search_tool_result" -> {
                                            val content = block.optJSONArray("content")
                                            if (content != null) {
                                                for (i in 0 until content.length()) {
                                                    val result = content.optJSONObject(i) ?: continue
                                                    metadata.addPage(result)
                                                    captureCitation(
                                                        citations,
                                                        result.optStringOrNull("url"),
                                                        result.optStringOrNull("title"),
                                                    )?.let { emit(SiEvent.Citation(it)) }
                                                }
                                            }
                                        }
                                    }
                                }

                                "content_block_delta" -> {
                                    val index = json.optInt("index")
                                    val delta = json.optJSONObject("delta") ?: return@collect
                                    when (delta.optString("type")) {
                                        "text_delta" -> {
                                            val part = delta.optString("text")
                                            if (part.isNotEmpty()) {
                                                callText.append(part)
                                                emit(SiEvent.TextDelta(part))
                                            }
                                        }

                                        "citations_delta" -> {
                                            val citation = delta.optJSONObject("citation")
                                            metadata.addPage(citation)
                                            citation?.optStringOrNull("url")?.let(citedUrls::add)
                                            captureCitation(
                                                citations,
                                                citation?.optStringOrNull("url"),
                                                citation?.optStringOrNull("title"),
                                            )?.let { emit(SiEvent.Citation(it)) }
                                        }
                                    }
                                    blocks.delta(index, delta)
                                }

                                "content_block_stop" -> {
                                    blocks.finish(json.optInt("index"))?.let { query ->
                                        emit(SiEvent.Searching(query))
                                    }
                                }

                                "message_delta" -> {
                                    val stopReason = json.optJSONObject("delta")?.optStringOrNull("stop_reason")
                                    if (stopReason != null) {
                                        callFinish = mapStopReason(stopReason)
                                        callPause = stopReason == "pause_turn"
                                    }
                                    val callUsage = json.optJSONObject("usage")
                                    if (callUsage != null) {
                                        outputTokens = callUsage.optLongOrNull("output_tokens") ?: outputTokens
                                        searchRequests = callUsage
                                            .optJSONObject("server_tool_use")
                                            ?.optLongOrNull("web_search_requests")
                                            ?: searchRequests
                                    }
                                }

                                "message_stop" -> callDone = true
                                "error" -> {
                                    val error = json.optJSONObject("error")
                                    throw SiError(
                                        mapErrorType(error?.optString("type")),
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
                } finally {
                    cancellationHandle.complete()
                }

                val callBlocks = accumulator?.toJson() ?: JSONArray()
                for (i in 0 until callBlocks.length()) allBlocks.put(callBlocks.get(i))
                text.append(callText)
                usage = sumUsage(
                    base = usage,
                    inputTokens = inputTokens,
                    outputTokens = outputTokens,
                    cacheReadTokens = cacheReadTokens,
                    cacheWriteTokens = cacheWriteTokens,
                    searchRequests = searchRequests,
                )
                finishReason = callFinish

                if (callPause && continuations < MAX_PAUSE_CONTINUATIONS) {
                    if (allBlocks.length() > 0) {
                        messages.put(
                            JSONObject()
                                .put("role", "assistant")
                                .put("content", JSONArray(allBlocks.toString()))
                        )
                    }
                    continuations++
                    continue@loop
                }
                if (!callDone && callFinish == SiFinishReason.UNKNOWN) {
                    throw SiError(SiErrorCode.INVALID_RESPONSE, "SI 响应提前中断")
                }
                break@loop
            }

            val nativeState = if (allBlocks.length() > 0) {
                SiNativeState(
                    protocol = protocol,
                    profileId = request.profile.id,
                    payload = allBlocks.toString(),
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
        }
    }.flowOn(Dispatchers.IO)

    private fun buildMessages(request: SiRequest): JSONArray = JSONArray().apply {
        request.history.forEach { turn ->
            if (turn.question.isNotBlank()) {
                put(JSONObject().put("role", "user").put("content", turn.question))
            }
            val native = turn.nativeState
            val nativeContent = if (native != null && native.protocol == protocol) {
                runCatching { JSONArray(native.payload) }.getOrNull()
            } else {
                null
            }
            when {
                nativeContent != null && nativeContent.length() > 0 ->
                    put(JSONObject().put("role", "assistant").put("content", nativeContent))

                turn.answer.isNotBlank() ->
                    put(JSONObject().put("role", "assistant").put("content", turn.answer))
            }
        }
        put(JSONObject().put("role", "user").put("content", request.userPrompt))
    }

    private fun buildPayload(
        request: SiRequest,
        model: String,
        messages: JSONArray,
    ): JSONObject = JSONObject().apply {
        put("model", model)
        put("max_tokens", request.maxOutputTokens.coerceIn(1, 4096))
        put("system", request.systemPrompt)
        put("messages", messages)
        put("stream", true)
        put("temperature", 0.2)
        if (request.enableSearch) {
            put(
                "tools",
                JSONArray().put(
                    JSONObject()
                        .put("type", "web_search_20250305")
                        .put("name", "web_search")
                        .put("max_uses", 5)
                )
            )
        }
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

    private fun mapStopReason(value: String): SiFinishReason = when (value) {
        "end_turn", "stop_sequence" -> SiFinishReason.STOP
        "max_tokens" -> SiFinishReason.LENGTH
        "refusal" -> SiFinishReason.CONTENT_FILTER
        else -> SiFinishReason.UNKNOWN
    }

    private fun mapErrorType(value: String?): SiErrorCode = when (value) {
        "authentication_error" -> SiErrorCode.UNAUTHORIZED
        "permission_error" -> SiErrorCode.FORBIDDEN
        "rate_limit_error" -> SiErrorCode.RATE_LIMITED
        "invalid_request_error" -> SiErrorCode.INVALID_REQUEST
        else -> SiErrorCode.SERVER_ERROR
    }

    private fun sumUsage(
        base: SiUsage?,
        inputTokens: Long?,
        outputTokens: Long?,
        cacheReadTokens: Long?,
        cacheWriteTokens: Long?,
        searchRequests: Long?,
    ): SiUsage? {
        val input = sumNullable(base?.inputTokens, inputTokens)
        val output = sumNullable(base?.outputTokens, outputTokens)
        val cacheRead = sumNullable(base?.cachedInputTokens, cacheReadTokens)
        val cacheWrite = sumNullable(base?.cacheWriteTokens, cacheWriteTokens)
        val search = sumNullable(base?.searchRequests, searchRequests)
        if (input == null && output == null && cacheRead == null && cacheWrite == null && search == null) {
            return base
        }
        return SiUsage(
            inputTokens = input,
            outputTokens = output,
            cachedInputTokens = cacheRead,
            searchRequests = search,
            totalTokens = if (input != null && output != null) input + output else null,
            cacheWriteTokens = cacheWrite,
        )
    }

    private fun sumNullable(left: Long?, right: Long?): Long? = when {
        left == null -> right
        right == null -> left
        else -> left + right
    }

    private class ClaudeBlockAccumulator {
        private val blocks = LinkedHashMap<Int, JSONObject>()
        private val inputJson = mutableMapOf<Int, StringBuilder>()

        fun start(index: Int, block: JSONObject) {
            blocks[index] = JSONObject(block.toString())
        }

        fun delta(index: Int, delta: JSONObject) {
            val block = blocks.getOrPut(index) { JSONObject() }
            when (delta.optString("type")) {
                "text_delta" -> block.put("text", block.optString("text") + delta.optString("text"))
                "thinking_delta" -> block.put("thinking", block.optString("thinking") + delta.optString("thinking"))
                "signature_delta" -> block.put("signature", delta.optString("signature"))
                "input_json_delta" ->
                    inputJson.getOrPut(index) { StringBuilder() }.append(delta.optString("partial_json"))

                "citations_delta" -> {
                    val citation = delta.optJSONObject("citation") ?: return
                    val list = block.optJSONArray("citations") ?: JSONArray().also { block.put("citations", it) }
                    list.put(citation)
                }
            }
        }

        fun finish(index: Int): String? {
            val block = blocks[index] ?: return null
            val raw = inputJson.remove(index)?.toString()
            if (raw.isNullOrBlank()) return null
            val parsed = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            block.put("input", parsed)
            return parsed.optString("query").takeIf { it.isNotBlank() }
        }

        fun toJson(): JSONArray = JSONArray().apply {
            blocks.toSortedMap().values.forEach { put(it) }
        }
    }

    private companion object {
        const val ANTHROPIC_VERSION = "2023-06-01"
        const val MAX_PAUSE_CONTINUATIONS = 2
    }
}
