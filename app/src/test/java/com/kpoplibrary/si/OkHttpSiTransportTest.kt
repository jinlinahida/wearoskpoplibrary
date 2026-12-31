package com.kpoplibrary.si

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class OkHttpSiTransportTest {
    @get:Rule
    val server = MockWebServer()

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `executes request and exposes response stream`() = runBlocking {
        server.enqueue(MockResponse().setBody("ok"))
        val transport = OkHttpSiTransport()
        val call = transport.newCall(
            SiHttpRequest(
                url = server.url("/test").toString(),
                headers = mapOf("X-Test" to "value"),
                body = "{}",
                timeoutMs = 5_000,
            )
        )

        call.execute().use { response ->
            assertEquals(200, response.status)
            assertEquals("ok", response.body.bufferedReader().use { it.readText() })
        }
        val recorded = server.takeRequest()
        assertEquals("/test", recorded.path)
        assertEquals("value", recorded.getHeader("X-Test"))
        assertEquals("{}", recorded.body.readUtf8())
    }
}
