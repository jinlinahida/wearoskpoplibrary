package com.kpoplibrary.si.pairing

import com.kpoplibrary.si.SiPairingPayload
import com.kpoplibrary.si.SiPairingSaveResult
import java.net.HttpURLConnection
import java.net.InetAddress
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

    private fun validBody(token: String): String = JSONObject().apply {
        put("token", token)
        put("providerId", "deepseek")
        put("apiKey", "secret-key")
        put("baseUrl", "https://api.deepseek.com")
        put("model", "")
    }.toString()
}
