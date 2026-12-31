package com.kpoplibrary.si

import com.kpoplibrary.si.provider.DeepSeekSiProvider
import java.io.ByteArrayInputStream
import java.util.ArrayDeque
import java.util.UUID
import javax.crypto.KeyGenerator
import org.json.JSONArray
import org.json.JSONObject

internal fun testHistoryCipher(): SiTextCipher {
    val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    return SiTextCipher { key }
}

internal class FakeSiTransport : SiTransport {
    private val responses = ArrayDeque<Pair<Int, String>>()
    val requests = mutableListOf<SiHttpRequest>()
    val requestCount: Int get() = requests.size

    fun enqueue(status: Int = 200, body: String) {
        responses.add(status to body)
    }

    override fun newCall(request: SiHttpRequest): SiHttpCall {
        requests.add(request)
        val (status, body) = responses.removeFirst()
        return object : SiHttpCall {
            override fun execute(): SiHttpResponse = SiHttpResponse(
                status = status,
                contentType = "text/event-stream",
                body = ByteArrayInputStream(body.toByteArray(Charsets.UTF_8)),
                closeAction = {},
            )

            override fun cancel() = Unit
        }
    }
}

internal fun fakeSiClient(transport: SiTransport): SiClient =
    SiClient(mapOf(SiProtocol.DEEPSEEK_CHAT to DeepSeekSiProvider(transport)))

internal fun fakeAllSiClient(transport: SiTransport): SiClient =
    SiClient(SiClient.defaultAdapters(transport))

internal suspend fun SiSettingsRepository.saveTestProfile(
    providerId: SiProviderId = SiProviderId.DEEPSEEK,
    protocol: SiProtocol = SiProtocol.DEEPSEEK_CHAT,
    baseUrl: String = "https://api.deepseek.com",
    model: String = "test-${UUID.randomUUID()}",
): String {
    saveProfile(
        SiProfile(
            id = UUID.randomUUID(),
            providerId = providerId,
            protocol = protocol,
            baseUrl = baseUrl,
            model = model,
            encryptedApiKey = "enc:v1:iv:cipher",
            createdAt = 1L,
            updatedAt = 2L,
        ),
        makeActive = true,
    )
    return model
}

internal fun sseTextBody(
    content: String,
    finishReason: String = "stop",
    usage: JSONObject? = null,
    annotations: JSONArray? = null,
): String {
    val first = JSONObject().put(
        "choices",
        JSONArray().put(
            JSONObject()
                .put("delta", JSONObject().put("content", content))
                .put("finish_reason", JSONObject.NULL)
        )
    )
    val finalDelta = JSONObject()
    if (annotations != null) finalDelta.put("annotations", annotations)
    val last = JSONObject().put(
        "choices",
        JSONArray().put(JSONObject().put("delta", finalDelta).put("finish_reason", finishReason))
    )
    if (usage != null) last.put("usage", usage)
    return buildString {
        append("data: ").append(first).append("\n\n")
        append("data: ").append(last).append("\n\n")
        append("data: [DONE]\n\n")
    }
}

internal fun urlCitation(url: String, title: String? = null): JSONObject {
    val citation = JSONObject().put("url", url)
    if (title != null) citation.put("title", title)
    return JSONObject().put("type", "url_citation").put("url_citation", citation)
}

internal fun usageJson(
    inputTokens: Long = 10,
    outputTokens: Long = 20,
    searchRequests: Long? = null,
): JSONObject = JSONObject().apply {
    put("input_tokens", inputTokens)
    put("output_tokens", outputTokens)
    put("total_tokens", inputTokens + outputTokens)
    if (searchRequests != null) {
        put("server_tool_use", JSONObject().put("tool_search", searchRequests))
    }
}
