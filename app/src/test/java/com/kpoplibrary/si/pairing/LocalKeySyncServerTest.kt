package com.kpoplibrary.si.pairing

import com.kpoplibrary.si.SiPairingPayload
import com.kpoplibrary.si.SiPairingSaveResult
import com.kpoplibrary.si.SiProviderId
import com.kpoplibrary.si.SiProviderPresets
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocalKeySyncServerTest {
    private var server: LocalKeySyncServer? = null

    @After
    fun tearDown() {
        server?.stop()
    }

    @Test
    fun `valid pairing saves before returning success`() = runBlocking {
        val calls = AtomicInteger()
        val info = start { calls.incrementAndGet(); SiPairingSaveResult.Success }

        val page = get(info.port)
        assertEquals(200, page.status)
        assertTrue(page.contentSecurityPolicy?.contains("default-src 'none'") == true)
        assertFalse(page.body.contains("<script src="))

        val response = post(info.port, info.token, validBody(info.token))
        assertEquals(200, response.status)
        assertEquals(1, calls.get())
    }

    @Test
    fun `invalid token and malformed json do not consume valid token`() = runBlocking {
        val calls = AtomicInteger()
        val info = start { calls.incrementAndGet(); SiPairingSaveResult.Success }

        assertEquals(403, post(info.port, "wrong-token", validBody("wrong-token")).status)
        assertEquals(400, post(info.port, info.token, "{").status)
        assertEquals(200, post(info.port, info.token, validBody(info.token)).status)
        assertEquals(1, calls.get())
    }

    @Test
    fun `pairing page exposes the same presets used to save Moonshot configuration`() = runBlocking {
        val info = start { payload ->
            val draft = SiProviderPresets.draftFrom(payload)
            assertEquals(SiProviderId.MOONSHOT, draft.providerId)
            assertEquals("https://api.moonshot.ai/v1", draft.baseUrl)
            assertEquals("kimi-k3.1-pro", draft.model)
            SiPairingSaveResult.Success
        }
        val page = get(info.port).body
        SiProviderPresets.all.forEach { preset ->
            assertTrue(page.contains("""value="${preset.providerId.id}" data-url="${preset.defaultBaseUrl}" data-model="${preset.defaultModel.orEmpty()}""""))
        }

        val body = JSONObject(validBody(info.token))
            .put("providerId", "moonshot")
            .put("baseUrl", "https://api.moonshot.ai/v1")
            .put("model", "kimi-k3.1-pro")
        assertEquals(200, post(info.port, info.token, body.toString()).status)
    }

    @Test
    fun `oversized body is rejected`() = runBlocking {
        val info = start { SiPairingSaveResult.Success }
        val response = post(info.port, info.token, " ".repeat(17 * 1024))
        assertEquals(413, response.status)
    }

    @Test
    fun `save failure returns server error`() = runBlocking {
        val info = start { SiPairingSaveResult.StorageFailure }
        assertEquals(500, post(info.port, info.token, validBody(info.token)).status)
    }

    @Test
    fun `concurrent submissions consume token only once`() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val info = start {
            calls.incrementAndGet()
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
            SiPairingSaveResult.Success
        }

        val first = Thread { post(info.port, info.token, validBody(info.token)) }
        first.start()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        assertEquals(403, post(info.port, info.token, validBody(info.token)).status)
        release.countDown()
        first.join(5_000)
        assertEquals(1, calls.get())
    }

    @Test
    fun `cancel and timeout close the server`() = runBlocking {
        val cancelled = start { SiPairingSaveResult.Success }
        server?.stop()
        assertPortClosed(cancelled.port)

        val expiringServer = LocalKeySyncServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            preferredPort = 0,
            timeoutMs = 100,
        )
        server = expiringServer
        val expiring = expiringServer.start(onConfigReceived = { SiPairingSaveResult.Success })
        Thread.sleep(600)
        assertPortClosed(expiring.port)
    }

    @Test
    fun `invalid host is rejected`() = runBlocking {
        val info = start { SiPairingSaveResult.Success }

        val response = rawRequest(
            info.port,
            "GET / HTTP/1.1\r\nHost: evil.example\r\nConnection: close\r\n\r\n",
        )

        assertEquals(400, response.status)
    }

    @Test
    fun `invalid origin is rejected`() = runBlocking {
        val info = start { SiPairingSaveResult.Success }
        val body = validBody(info.token)

        val response = rawRequest(
            info.port,
            buildString {
                append("POST /api/config HTTP/1.1\r\n")
                append("Host: 127.0.0.1:${info.port}\r\n")
                append("Origin: http://evil.example\r\n")
                append("Content-Type: application/json\r\n")
                append("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n")
                append("Connection: close\r\n\r\n")
                append(body)
            },
        )

        assertEquals(403, response.status)
    }

    @Test
    fun `oversized request line is rejected`() = runBlocking {
        val info = start { SiPairingSaveResult.Success }

        val response = rawRequest(
            info.port,
            "GET /" + "a".repeat(3_000) + " HTTP/1.1\r\nHost: 127.0.0.1:${info.port}\r\n\r\n",
        )

        assertEquals(414, response.status)
    }

    @Test
    fun `oversized header is rejected`() = runBlocking {
        val info = start { SiPairingSaveResult.Success }

        val response = rawRequest(
            info.port,
            "GET / HTTP/1.1\r\nHost: 127.0.0.1:${info.port}\r\nX-Big: " +
                "a".repeat(5_000) + "\r\n\r\n",
        )

        assertEquals(431, response.status)
    }

    @Test
    fun `occupied preferred port falls back to a random port`() {
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { occupied ->
            val fallback = LocalKeySyncServer(
                bindAddress = InetAddress.getByName("127.0.0.1"),
                preferredPort = occupied.localPort,
                timeoutMs = 5_000,
            )
            server = fallback
            val info = fallback.start(onConfigReceived = { SiPairingSaveResult.Success })

            assertTrue(info.port != occupied.localPort)
        }
    }

    @Test
    fun `submitted values are not reflected in the response`() = runBlocking {
        val info = start { SiPairingSaveResult.Success }
        val body = validBody(info.token).replace(
            "\"model\":\"\"",
            "\"model\":\"<script>alert(1)</script>\"",
        )

        val response = post(info.port, info.token, body)

        assertEquals(200, response.status)
        assertFalse(response.body.contains("<script>alert"))
    }

    private fun start(
        onConfig: suspend (SiPairingPayload) -> SiPairingSaveResult,
    ): LocalKeySyncServer.PairingInfo {
        val value = LocalKeySyncServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            preferredPort = 0,
            timeoutMs = 10_000,
        )
        server = value
        return value.start(onConfig)
    }

    private fun get(port: Int): TestResponse = request(port, "GET", null, null)

    private fun post(port: Int, token: String, body: String): TestResponse = request(
        port = port,
        method = "POST",
        body = body,
        contentType = "application/json",
        token = token,
    )

    private fun request(
        port: Int,
        method: String,
        body: String?,
        contentType: String?,
        token: String? = null,
    ): TestResponse {
        val path = if (method == "POST") "/api/config?token=${token.orEmpty()}" else "/"
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 3_000
        connection.readTimeout = 5_000
        contentType?.let { connection.setRequestProperty("Content-Type", it) }
        body?.let {
            connection.doOutput = true
            connection.outputStream.use { output -> output.write(it.toByteArray(Charsets.UTF_8)) }
        }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val csp = connection.getHeaderField("Content-Security-Policy")
        connection.disconnect()
        return TestResponse(status, text, csp)
    }

    private data class TestResponse(
        val status: Int,
        val body: String,
        val contentSecurityPolicy: String?,
    )

    private fun assertPortClosed(port: Int) {
        val result = runCatching { get(port) }
        assertTrue("port $port should be closed", result.isFailure)
    }

    private fun rawRequest(port: Int, request: String): TestResponse {
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().apply {
                write(request.toByteArray(Charsets.UTF_8))
                flush()
            }
            val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
            val statusLine = reader.readLine().orEmpty()
            var contentSecurityPolicy: String? = null
            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Security-Policy:", ignoreCase = true)) {
                    contentSecurityPolicy = line.substringAfter(':').trim()
                }
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
            }
            val body = if (contentLength > 0) {
                val chars = CharArray(contentLength)
                var offset = 0
                while (offset < contentLength) {
                    val count = reader.read(chars, offset, contentLength - offset)
                    if (count <= 0) break
                    offset += count
                }
                String(chars, 0, offset)
            } else {
                ""
            }
            val status = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
            return TestResponse(status, body, contentSecurityPolicy)
        }
    }

    private fun validBody(token: String): String = JSONObject().apply {
        put("token", token)
        put("providerId", "deepseek")
        put("apiKey", "secret-key")
        put("baseUrl", "https://api.deepseek.com")
        put("model", "")
    }.toString()
}
