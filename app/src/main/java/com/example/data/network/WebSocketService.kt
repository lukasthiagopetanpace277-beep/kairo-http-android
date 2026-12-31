package com.example.data.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

interface WebSocketEventCallback {
    fun onOpened(sessionId: Long, responseCode: Int)
    fun onMessage(sessionId: Long, text: String, sizeBytes: Int)
    fun onClosed(sessionId: Long, code: Int, reason: String)
    fun onFailure(sessionId: Long, message: String)
}

/**
 * Real OkHttp WebSocket client for user-initiated wss:// / ws:// sessions inside Kairo.
 */
class WebSocketService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Keep open for streaming frames
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private val activeSockets = mutableMapOf<Long, WebSocket>()

    fun connect(
        sessionId: Long,
        rawUrl: String,
        headersText: String,
        callback: WebSocketEventCallback
    ): Result<Unit> {
        val trimmed = rawUrl.trim()
        val normalizedHttp = when {
            trimmed.startsWith("wss://", ignoreCase = true) -> "https://" + trimmed.substring(6)
            trimmed.startsWith("ws://", ignoreCase = true) -> "http://" + trimmed.substring(5)
            else -> return Result.failure(IllegalArgumentException("Use uma URL começando com wss:// ou ws://."))
        }
        val parsed = normalizedHttp.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("URL WebSocket inválida."))

        disconnect(sessionId)

        val reqBuilder = Request.Builder().url(parsed)
        HttpClientService.parseHeaders(headersText).forEach { (name, value) ->
            if (name.isNotBlank() && !name.contains("\n") && !name.contains("\r")) {
                runCatching { reqBuilder.addHeader(name, value) }
            }
        }

        val socket = client.newWebSocket(reqBuilder.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                callback.onOpened(sessionId, response.code)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val safeText = if (text.length > MAX_WS_MESSAGE_CHARS) {
                    text.take(MAX_WS_MESSAGE_CHARS) + "\n... [truncado]"
                } else {
                    text
                }
                callback.onMessage(sessionId, safeText, text.toByteArray(Charsets.UTF_8).size)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                synchronized(activeSockets) { activeSockets.remove(sessionId) }
                callback.onClosed(sessionId, code, reason)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                synchronized(activeSockets) { activeSockets.remove(sessionId) }
                val raw = t.message ?: "Falha na conexão WebSocket"
                val friendly = if (raw.contains("Cleartext", ignoreCase = true)) {
                    "Tráfego ws:// sem criptografia bloqueado pelo Android. Use wss://."
                } else {
                    raw
                }
                callback.onFailure(sessionId, friendly)
            }
        })

        synchronized(activeSockets) { activeSockets[sessionId] = socket }
        return Result.success(Unit)
    }

    fun send(sessionId: Long, message: String): Boolean {
        val socket = synchronized(activeSockets) { activeSockets[sessionId] } ?: return false
        return socket.send(message)
    }

    fun disconnect(sessionId: Long) {
        val socket = synchronized(activeSockets) { activeSockets.remove(sessionId) }
        socket?.close(1000, "Desconectado pelo usuário")
    }

    fun disconnectAll() {
        val copy = synchronized(activeSockets) {
            val list = activeSockets.values.toList()
            activeSockets.clear()
            list
        }
        copy.forEach { it.close(1000, "Sessão encerrada") }
    }

    private companion object {
        const val MAX_WS_MESSAGE_CHARS = 100_000
    }
}
