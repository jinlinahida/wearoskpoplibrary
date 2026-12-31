package com.kpoplibrary.si

import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.json.JSONObject
import kotlinx.coroutines.flow.Flow

interface SiProviderAdapter {
    val protocol: SiProtocol

    fun stream(request: SiRequest): Flow<SiEvent>
}

internal fun errorFromHttpResponse(status: Int, body: InputStream, apiKey: String): SiError {
    val raw = runCatching {
        body.bufferedReader(Charsets.UTF_8).use { reader ->
            val buffer = CharArray(4096)
            val count = reader.read(buffer)
            if (count > 0) String(buffer, 0, count) else ""
        }
    }.getOrDefault("")
    val message = runCatching {
        val json = JSONObject(raw)
        json.optJSONObject("error")?.optString("message")
            ?: json.optString("message")
    }.getOrNull()?.takeIf { it.isNotBlank() }
    val code = when (status) {
        400 -> SiErrorCode.INVALID_REQUEST
        401 -> SiErrorCode.UNAUTHORIZED
        403 -> SiErrorCode.FORBIDDEN
        404 -> SiErrorCode.MODEL_NOT_FOUND
        429 -> SiErrorCode.RATE_LIMITED
        in 500..599 -> SiErrorCode.SERVER_ERROR
        else -> SiErrorCode.INVALID_RESPONSE
    }
    return SiError(code, sanitizeProviderMessage(message ?: "SI 请求失败（HTTP $status）", apiKey))
}

internal fun mapProviderIOException(error: IOException): SiError = when (error) {
    is SocketTimeoutException -> SiError(SiErrorCode.TIMEOUT, "SI 请求超时", error)
    is UnknownHostException,
    is ConnectException,
    -> SiError(SiErrorCode.NETWORK_UNAVAILABLE, "无法连接 SI 服务", error)
    else -> SiError(SiErrorCode.NETWORK_UNAVAILABLE, "SI 网络请求失败", error)
}

internal fun sanitizeProviderMessage(message: String, apiKey: String): String {
    val trimmed = message.take(300)
    return if (apiKey.isNotBlank()) trimmed.replace(apiKey, "••••") else trimmed
}

internal fun JSONObject.optLongOrNull(key: String): Long? =
    if (has(key) && !isNull(key)) optLong(key) else null

internal fun JSONObject.optStringOrNull(key: String): String? =
    if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null

