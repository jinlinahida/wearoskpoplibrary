package com.kpoplibrary.si

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class SiHttpRequest(
    val url: String,
    val headers: Map<String, String>,
    val body: String,
    val timeoutMs: Long,
)

class SiHttpResponse(
    val status: Int,
    val contentType: String?,
    val body: InputStream,
    private val closeAction: () -> Unit,
) : AutoCloseable {
    override fun close() = closeAction()
}

interface SiHttpCall {
    fun execute(): SiHttpResponse
    fun cancel()
}

interface SiTransport {
    fun newCall(request: SiHttpRequest): SiHttpCall
}

class OkHttpSiTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build(),
) : SiTransport {
    override fun newCall(request: SiHttpRequest): SiHttpCall {
        val httpRequest = Request.Builder()
            .url(request.url)
            .post(request.body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .apply { request.headers.forEach { (name, value) -> header(name, value) } }
            .build()
        val call = client.newBuilder()
            .callTimeout(request.timeoutMs.coerceAtLeast(1), TimeUnit.MILLISECONDS)
            .build()
            .newCall(httpRequest)
        return object : SiHttpCall {
            override fun execute(): SiHttpResponse {
                val response = call.execute()
                val stream = response.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))
                return SiHttpResponse(
                    status = response.code,
                    contentType = response.header("Content-Type"),
                    body = stream,
                    closeAction = { response.close() },
                )
            }

            override fun cancel() = call.cancel()
        }
    }
}
