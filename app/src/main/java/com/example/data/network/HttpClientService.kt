package com.example.data.network

import com.example.data.local.HttpEntryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class HttpRequestSpec(
    val method: String,
    val url: String,
    val headersText: String,
    val body: String,
    val bodyType: String,
    val followRedirects: Boolean,
    val timeoutSeconds: Int,
    val source: String = "REPLAY"
)

class HttpClientService {

    private val baseClient = OkHttpClient.Builder()
        .retryOnConnectionFailure(false)
        .build()

    suspend fun execute(spec: HttpRequestSpec): HttpEntryEntity = withContext(Dispatchers.IO) {
        val rawUrl = spec.url
            .replace("\u200B", "")
            .replace("\uFEFF", "")
            .replace("\u00A0", " ")
            .replace("\r", "")
            .replace("\n", "")
            .trim()
        val parsedUrl = rawUrl.toHttpUrlOrNull()
        if (parsedUrl == null || (parsedUrl.scheme != "http" && parsedUrl.scheme != "https")) {
            return@withContext HttpEntryEntity(
                method = spec.method.uppercase(),
                url = rawUrl,
                scheme = parsedUrl?.scheme ?: "",
                host = parsedUrl?.host ?: "",
                port = parsedUrl?.port ?: 0,
                path = parsedUrl?.encodedPath ?: "/",
                query = parsedUrl?.encodedQuery ?: "",
                requestHeaders = spec.headersText.trim(),
                requestBody = spec.body,
                statusCode = 0,
                statusMessage = "URL inválida",
                errorMessage = "Informe uma URL completa começando com https:// ou http://.",
                source = spec.source
            )
        }

        val method = spec.method.uppercase().ifBlank { "GET" }
        val headers = parseHeaders(spec.headersText)

        val requestBuilder = Request.Builder().url(parsedUrl)
        var hasContentType = false
        headers.forEach { (name, value) ->
            if (name.equals("content-type", ignoreCase = true)) {
                hasContentType = true
            }
            if (name.isNotBlank() && !name.contains("\n") && !name.contains("\r")) {
                runCatching { requestBuilder.addHeader(name.trim(), value.trim()) }
            }
        }

        val methodsWithBody = setOf("POST", "PUT", "PATCH", "DELETE")
        val requestBody = if (method in methodsWithBody) {
            val mediaTypeStr = when {
                hasContentType -> headers.firstOrNull { it.first.equals("content-type", true) }?.second
                spec.bodyType == "JSON" -> "application/json; charset=utf-8"
                spec.bodyType == "FORM" -> "application/x-www-form-urlencoded; charset=utf-8"
                spec.bodyType == "TEXT" -> "text/plain; charset=utf-8"
                else -> "application/json; charset=utf-8"
            }
            if (method == "DELETE" && spec.body.isEmpty()) {
                null
            } else {
                spec.body.toRequestBody(mediaTypeStr?.toMediaTypeOrNull())
            }
        } else {
            null
        }

        val finalMethod = if (method == "HEAD" || method == "GET" || method == "OPTIONS") {
            method
        } else {
            method
        }

        if (requestBody == null && (finalMethod == "POST" || finalMethod == "PUT" || finalMethod == "PATCH")) {
            requestBuilder.method(finalMethod, "".toRequestBody(null))
        } else {
            requestBuilder.method(finalMethod, requestBody)
        }

        val req = requestBuilder.build()
        val serializedReqHeaders = req.headers.joinToString("\n") { "${it.first}: ${it.second}" }

        val timeout = spec.timeoutSeconds.coerceIn(5, 120).toLong()
        val client = baseClient.newBuilder()
            .connectTimeout(timeout, TimeUnit.SECONDS)
            .readTimeout(timeout, TimeUnit.SECONDS)
            .writeTimeout(timeout, TimeUnit.SECONDS)
            .followRedirects(spec.followRedirects)
            .followSslRedirects(spec.followRedirects)
            .build()

        val startNanos = System.nanoTime()
        try {
            client.newCall(req).execute().use { response ->
                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                val respHeaders = response.headers.joinToString("\n") { "${it.first}: ${it.second}" }
                val contentType = response.header("Content-Type") ?: ""

                val bodyBytes = response.body?.use { body ->
                    val source = body.source()
                    source.request(MAX_BODY_BYTES + 1L)
                    val buffer = source.buffer
                    val sizeToRead = minOf(buffer.size, MAX_BODY_BYTES.toLong()).toInt()
                    buffer.readByteArray(sizeToRead.toLong())
                } ?: ByteArray(0)

                val truncated = bodyBytes.size >= MAX_BODY_BYTES
                val totalSize = response.body?.contentLength()?.takeIf { it >= 0 } ?: bodyBytes.size.toLong()
                val textBody = decodeBodySafely(bodyBytes, contentType) +
                    if (truncated) "\n\n... [corpo truncado em 1 MB para visualização segura]" else ""

                HttpEntryEntity(
                    method = finalMethod,
                    url = parsedUrl.toString(),
                    scheme = parsedUrl.scheme,
                    host = parsedUrl.host,
                    port = parsedUrl.port,
                    path = parsedUrl.encodedPath.ifBlank { "/" },
                    query = parsedUrl.encodedQuery ?: "",
                    requestHeaders = serializedReqHeaders,
                    requestBody = spec.body,
                    statusCode = response.code,
                    statusMessage = response.message.ifBlank { defaultReasonPhrase(response.code) },
                    responseHeaders = respHeaders,
                    responseBody = textBody,
                    contentType = contentType,
                    durationMs = elapsedMs,
                    responseSizeBytes = totalSize,
                    protocol = response.protocol.toString().uppercase(),
                    source = spec.source
                )
            }
        } catch (e: Exception) {
            val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
            val friendlyMessage = when (e) {
                is UnknownHostException -> "Host não encontrado: ${parsedUrl.host}"
                is SocketTimeoutException -> "Tempo limite esgotado após ${timeout}s"
                is SSLException -> "Erro TLS/SSL: ${e.message ?: "certificado inválido ou falha de handshake"}"
                is IOException -> {
                    val msg = e.message ?: "Falha de conexão"
                    if (msg.contains("Cleartext", ignoreCase = true)) {
                        "Tráfego HTTP sem criptografia bloqueado pelo Android. Use https://."
                    } else {
                        msg
                    }
                }
                else -> e.message ?: "Erro inesperado ao enviar requisição"
            }

            HttpEntryEntity(
                method = finalMethod,
                url = parsedUrl.toString(),
                scheme = parsedUrl.scheme,
                host = parsedUrl.host,
                port = parsedUrl.port,
                path = parsedUrl.encodedPath.ifBlank { "/" },
                query = parsedUrl.encodedQuery ?: "",
                requestHeaders = serializedReqHeaders,
                requestBody = spec.body,
                statusCode = 0,
                statusMessage = "Erro de rede",
                durationMs = elapsedMs,
                errorMessage = friendlyMessage,
                source = spec.source
            )
        }
    }

    private fun decodeBodySafely(bytes: ByteArray, contentType: String): String {
        if (bytes.isEmpty()) return ""
        val lowerCt = contentType.lowercase()
        val isBinary = lowerCt.startsWith("image/") ||
            lowerCt.startsWith("audio/") ||
            lowerCt.startsWith("video/") ||
            lowerCt.contains("octet-stream") ||
            lowerCt.contains("application/pdf") ||
            lowerCt.contains("application/zip")
        return if (isBinary) {
            "[Conteúdo binário: ${bytes.size} bytes — $contentType]"
        } else {
            String(bytes, Charsets.UTF_8)
        }
    }

    private fun defaultReasonPhrase(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        204 -> "No Content"
        301 -> "Moved Permanently"
        302 -> "Found"
        304 -> "Not Modified"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        else -> ""
    }

    companion object {
        const val MAX_BODY_BYTES = 1_048_576 // 1 MB

        fun parseHeaders(headersText: String): List<Pair<String, String>> {
            return headersText.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains(":") }
                .map { line ->
                    val idx = line.indexOf(":")
                    line.substring(0, idx).trim() to line.substring(idx + 1).trim()
                }
                .filter { it.first.isNotEmpty() }
                .toList()
        }
    }
}
