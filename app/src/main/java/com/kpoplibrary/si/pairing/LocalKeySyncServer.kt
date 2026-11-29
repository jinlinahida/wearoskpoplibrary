package com.kpoplibrary.si.pairing

import com.kpoplibrary.si.SiConfigurationException
import com.kpoplibrary.si.SiPairingPayload
import com.kpoplibrary.si.SiPairingSaveResult
import com.kpoplibrary.si.SiProviderPresets
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

class LocalKeySyncServer(
    private val bindAddress: InetAddress,
    private val preferredPort: Int = 8899,
    private val timeoutMs: Long = 5 * 60 * 1000,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class PairingInfo(
        val ip: String,
        val port: Int,
        val token: String,
        val url: String,
        val expiresAt: Long,
    )

    private val running = AtomicBoolean(false)
    private val tokenRef = AtomicReference<String?>(null)
    private val tokenConsumed = AtomicBoolean(false)
    private val secureRandom = SecureRandom()

    @Volatile private var serverSocket: ServerSocket? = null
    private var timeoutScheduler: ScheduledExecutorService? = null
    private var workerThread: Thread? = null
    private var clientExecutor: java.util.concurrent.ExecutorService? = null

    @Synchronized
    fun start(
        onConfigReceived: suspend (SiPairingPayload) -> SiPairingSaveResult,
        onTimeout: () -> Unit = {},
    ): PairingInfo {
        if (running.get()) stop()

        val tokenBytes = ByteArray(32).also(secureRandom::nextBytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes)
        tokenRef.set(token)
        tokenConsumed.set(false)

        val socket = try {
            ServerSocket(preferredPort, MAX_CONNECTIONS, bindAddress)
        } catch (_: Exception) {
            ServerSocket(0, MAX_CONNECTIONS, bindAddress)
        }
        socket.soTimeout = 1000
        serverSocket = socket
        running.set(true)

        val executor = Executors.newFixedThreadPool(MAX_CONNECTIONS) { runnable ->
            Thread(runnable, "SiPairingClient").apply { isDaemon = true }
        }
        clientExecutor = executor

        val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "SiPairingTimeout").apply { isDaemon = true }
        }
        timeoutScheduler = scheduler
        scheduler.schedule({
            if (running.get()) {
                stop()
                onTimeout()
            }
        }, timeoutMs, TimeUnit.MILLISECONDS)

        val worker = Thread({
            while (running.get()) {
                val client = try {
                    socket.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    break
                }
                if (!running.get()) {
                    client.close()
                    break
                }
                try {
                    executor.execute { handleConnection(client, socket.localPort, onConfigReceived) }
                } catch (_: RejectedExecutionException) {
                    client.close()
                }
            }
        }, "SiPairingServer").apply { isDaemon = true }
        workerThread = worker
        worker.start()

        val host = bindAddress.hostAddress ?: throw IllegalArgumentException("无效绑定地址")
        return PairingInfo(
            ip = host,
            port = socket.localPort,
            token = token,
            url = "http://$host:${socket.localPort}/#$token",
            expiresAt = clock() + timeoutMs,
        )
    }

    @Synchronized
    fun stop() {
        running.set(false)
        tokenRef.set(null)
        tokenConsumed.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        timeoutScheduler?.shutdownNow()
        timeoutScheduler = null
        workerThread?.interrupt()
        workerThread = null
        clientExecutor?.shutdownNow()
        clientExecutor = null
    }

    private fun handleConnection(
        socket: Socket,
        port: Int,
        onConfigReceived: suspend (SiPairingPayload) -> SiPairingSaveResult,
    ) {
        try {
            socket.use {
            it.soTimeout = SOCKET_TIMEOUT_MS
            val reader = BufferedReader(InputStreamReader(it.getInputStream(), Charsets.UTF_8))
            val output = it.getOutputStream()
            val requestLine = try {
                readLineLimited(reader, REQUEST_LINE_LIMIT) ?: return
            } catch (_: RequestTooLargeException) {
                sendResponse(output, 414, "URI Too Long", "text/plain; charset=utf-8", "Request too large")
                return
            }
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                sendResponse(output, 400, "Bad Request", "text/plain; charset=utf-8", "Bad request")
                return
            }
            val method = parts[0].uppercase()
            val target = parts[1]
            val path = target.substringBefore('?')

            val headers = mutableMapOf<String, String>()
            var headerBytes = 0
            while (true) {
                val line = try {
                    readLineLimited(reader, HEADER_LINE_LIMIT) ?: break
                } catch (_: RequestTooLargeException) {
                    sendResponse(output, 431, "Request Header Fields Too Large", "text/plain; charset=utf-8", "Headers too large")
                    return
                }
                if (line.isEmpty()) break
                headerBytes += line.length + 2
                if (headerBytes > HEADER_LIMIT_BYTES) {
                    sendResponse(output, 431, "Request Header Fields Too Large", "text/plain; charset=utf-8", "Headers too large")
                    return
                }
                val separator = line.indexOf(':')
                if (separator <= 0) continue
                headers[line.substring(0, separator).trim().lowercase()] = line.substring(separator + 1).trim()
            }

            val expectedHost = "${bindAddress.hostAddress}:$port"
            if (!headers["host"].equals(expectedHost, ignoreCase = true)) {
                sendResponse(output, 400, "Bad Request", "text/plain; charset=utf-8", "Invalid host")
                return
            }
            headers["origin"]?.let { origin ->
                val valid = runCatching {
                    val uri = URI(origin)
                    uri.scheme.equals("http", ignoreCase = true) &&
                        uri.host.equals(bindAddress.hostAddress, ignoreCase = true) &&
                        uri.port == port
                }.getOrDefault(false)
                if (!valid) {
                    sendResponse(output, 403, "Forbidden", "text/plain; charset=utf-8", "Invalid origin")
                    return
                }
            }

            when (method) {
                "GET" -> if (path == "/" || path == "/index.html") {
                    sendResponse(output, 200, "OK", "text/html; charset=utf-8", generateHtmlPage(), html = true)
                } else {
                    sendResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not found")
                }

                "POST" -> if (path == "/api/config") {
                    handleConfigPost(reader, output, headers, onConfigReceived)
                } else {
                    sendResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not found")
                }

                else -> sendResponse(output, 405, "Method Not Allowed", "text/plain; charset=utf-8", "Method not allowed")
            }
            }
        } catch (_: Exception) {
            runCatching { socket.close() }
        }
    }

    private fun handleConfigPost(
        reader: BufferedReader,
        output: java.io.OutputStream,
        headers: Map<String, String>,
        onConfigReceived: suspend (SiPairingPayload) -> SiPairingSaveResult,
    ) {
        val contentLength = headers["content-length"]?.toIntOrNull()
        if (contentLength == null || contentLength <= 0) {
            sendJsonError(output, 400, "请求内容为空")
            return
        }
        if (contentLength > BODY_LIMIT_BYTES) {
            sendJsonError(output, 413, "请求内容过大")
            return
        }
        val body = CharArray(contentLength)
        var offset = 0
        while (offset < contentLength) {
            val count = reader.read(body, offset, contentLength - offset)
            if (count <= 0) break
            offset += count
        }
        if (offset != contentLength) {
            sendJsonError(output, 400, "请求内容不完整")
            return
        }

        val payload = try {
            val json = JSONObject(String(body, 0, offset))
            SiPairingPayload(
                token = json.optString("token"),
                providerId = json.optString("providerId"),
                apiKey = json.optString("apiKey"),
                baseUrl = json.optString("baseUrl"),
                model = json.optString("model"),
            )
        } catch (_: Exception) {
            sendJsonError(output, 400, "请求格式无效")
            return
        }

        try {
            SiProviderPresets.draftFrom(payload)
        } catch (_: SiConfigurationException) {
            sendJsonError(output, 400, "服务商配置无效")
            return
        }

        val expectedToken = tokenRef.get()
        if (expectedToken == null || !constantTimeEquals(expectedToken, payload.token)) {
            sendJsonError(output, 403, "配对凭证无效或已过期")
            return
        }
        if (!tokenConsumed.compareAndSet(false, true)) {
            sendJsonError(output, 403, "配对凭证已使用")
            return
        }
        tokenRef.set(null)

        val result = try {
            runBlocking { onConfigReceived(payload) }
        } catch (_: Exception) {
            SiPairingSaveResult.StorageFailure
        }
        when (result) {
            SiPairingSaveResult.Success -> {
                sendJson(output, 200, """{"status":"success","message":"配置已保存"}""")
                stopAfterResponse()
            }
            SiPairingSaveResult.SecureStorageFailure -> {
                sendJsonError(output, 500, "安全存储不可用")
                stopAfterResponse()
            }
            SiPairingSaveResult.StorageFailure -> {
                sendJsonError(output, 500, "配置保存失败")
                stopAfterResponse()
            }
        }
    }

    private fun stopAfterResponse() {
        Thread({
            Thread.sleep(200)
            stop()
        }, "SiPairingShutdown").apply { isDaemon = true }.start()
    }

    private fun constantTimeEquals(expected: String, actual: String): Boolean =
        MessageDigest.isEqual(expected.toByteArray(Charsets.UTF_8), actual.toByteArray(Charsets.UTF_8))

    private fun readLineLimited(reader: BufferedReader, maxLength: Int): String? {
        val builder = StringBuilder()
        while (true) {
            val value = reader.read()
            if (value < 0) return if (builder.isEmpty()) null else builder.toString()
            if (value == '\n'.code) return builder.toString().trimEnd('\r')
            if (builder.length >= maxLength) throw RequestTooLargeException()
            builder.append(value.toChar())
        }
    }

    private fun sendJsonError(output: java.io.OutputStream, status: Int, message: String) {
        val json = JSONObject().apply {
            put("status", "error")
            put("message", message)
        }.toString()
        sendJson(output, status, json)
    }

    private fun sendJson(output: java.io.OutputStream, status: Int, body: String) {
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            403 -> "Forbidden"
            413 -> "Payload Too Large"
            500 -> "Internal Server Error"
            else -> "Error"
        }
        sendResponse(output, status, reason, "application/json; charset=utf-8", body)
    }

    private fun sendResponse(
        output: java.io.OutputStream,
        status: Int,
        reason: String,
        contentType: String,
        body: String,
        html: Boolean = false,
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val securityHeaders = if (html) {
            "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'\r\n" +
                "X-Content-Type-Options: nosniff\r\n"
        } else {
            "X-Content-Type-Options: nosniff\r\n"
        }
        val header = "HTTP/1.1 $status $reason\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            securityHeaders +
            "Connection: close\r\n\r\n"
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.flush()
    }

    private fun generateHtmlPage(): String = """
        <!doctype html>
        <html lang="zh-CN">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <title>Wearfinder · SI 配对</title>
          <style>
            * { box-sizing: border-box; }
            body { margin: 0; background: #111; color: #fff; font: 16px system-ui, sans-serif; padding: 20px; }
            main { max-width: 420px; margin: 0 auto; }
            h1 { font-size: 22px; }
            p { color: #bbb; line-height: 1.5; }
            label { display: block; margin: 14px 0 6px; }
            input, select { width: 100%; padding: 12px; border-radius: 10px; border: 1px solid #444; background: #222; color: #fff; }
            button { width: 100%; margin-top: 18px; padding: 13px; border: 0; border-radius: 10px; background: #6750a4; color: #fff; font-weight: 600; }
            button:disabled { opacity: .6; }
            #result { min-height: 24px; margin-top: 14px; }
          </style>
        </head>
        <body>
          <main>
            <h1>SI 配对</h1>
            <p>配置将直接保存到手表。API Key 不会出现在二维码中。</p>
            <form id="form">
              <label for="provider">服务商</label>
              <select id="provider">
                <option value="deepseek">DeepSeek</option>
                <option value="claude">Claude</option>
                <option value="openai">OpenAI</option>
                <option value="gemini">Gemini</option>
                <option value="custom">自定义</option>
              </select>
              <label for="apiKey">API Key</label>
              <input id="apiKey" type="password" autocomplete="off" required>
              <label for="baseUrl">Base URL</label>
              <input id="baseUrl" type="url" required>
              <label for="model">模型（可留空）</label>
              <input id="model" type="text" autocomplete="off">
              <button id="submit" type="submit">保存到手表</button>
            </form>
            <p id="result" role="status"></p>
          </main>
          <script>
            const presets = {
              deepseek: { baseUrl: 'https://api.deepseek.com', model: '' },
              claude: { baseUrl: 'https://api.anthropic.com', model: '' },
              openai: { baseUrl: 'https://api.openai.com', model: '' },
              gemini: { baseUrl: 'https://generativelanguage.googleapis.com', model: '' },
              custom: { baseUrl: '', model: '' }
            };
            const provider = document.getElementById('provider');
            const baseUrl = document.getElementById('baseUrl');
            const model = document.getElementById('model');
            const form = document.getElementById('form');
            const submit = document.getElementById('submit');
            const result = document.getElementById('result');
            function applyPreset() {
              const preset = presets[provider.value];
              baseUrl.value = preset.baseUrl;
              model.value = preset.model;
            }
            provider.addEventListener('change', applyPreset);
            applyPreset();
            form.addEventListener('submit', async (event) => {
              event.preventDefault();
              const token = decodeURIComponent(location.hash.slice(1));
              if (!token) {
                result.textContent = '配对凭证缺失，请重新扫描二维码。';
                return;
              }
              submit.disabled = true;
              result.textContent = '正在保存…';
              try {
                const response = await fetch('/api/config', {
                  method: 'POST',
                  headers: { 'Content-Type': 'application/json' },
                  body: JSON.stringify({
                    token,
                    providerId: provider.value,
                    apiKey: document.getElementById('apiKey').value.trim(),
                    baseUrl: baseUrl.value.trim(),
                    model: model.value.trim()
                  })
                });
                const data = await response.json();
                result.textContent = data.message || (response.ok ? '配置已保存' : '保存失败');
                if (response.ok) form.style.display = 'none';
              } catch (_) {
                result.textContent = '连接失败，请确认手机与手表在同一 Wi-Fi。';
              } finally {
                submit.disabled = false;
              }
            });
          </script>
        </body>
        </html>
    """.trimIndent()

    private class RequestTooLargeException : Exception()

    private companion object {
        const val MAX_CONNECTIONS = 2
        const val SOCKET_TIMEOUT_MS = 8_000
        const val BODY_LIMIT_BYTES = 16 * 1024
        const val HEADER_LIMIT_BYTES = 8 * 1024
        const val HEADER_LINE_LIMIT = 4 * 1024
        const val REQUEST_LINE_LIMIT = 2 * 1024
    }
}
