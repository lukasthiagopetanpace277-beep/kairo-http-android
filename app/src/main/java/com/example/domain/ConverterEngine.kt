package com.example.domain

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ConvertTool(val label: String, val category: String) {
    BASE64_ENCODE("Base64 Codificar", "Codificação"),
    BASE64_DECODE("Base64 Decodificar", "Codificação"),
    BASE64URL_ENCODE("Base64URL Cod.", "Codificação"),
    BASE64URL_DECODE("Base64URL Dec.", "Codificação"),
    URL_ENCODE("URL Codificar", "Codificação"),
    URL_DECODE("URL Decodificar", "Codificação"),
    HEX_ENCODE("Hex Codificar", "Codificação"),
    HEX_DECODE("Hex Decodificar", "Codificação"),
    HTML_ENCODE("HTML Escapar", "Codificação"),
    HTML_DECODE("HTML Reverter", "Codificação"),
    JWT_DECODE("JWT Inspecionar", "Análise"),
    JSON_FORMAT("JSON Formatar", "Análise"),
    JSON_MINIFY("JSON Minificar", "Análise"),
    TIMESTAMP("Unix ↔ ISO-8601", "Análise"),
    HASH_SHA256("SHA-256", "Hash"),
    HASH_SHA512("SHA-512", "Hash"),
    HASH_SHA1("SHA-1", "Hash"),
    HASH_MD5("MD5", "Hash")
}

data class ConvertResult(
    val output: String,
    val isError: Boolean = false,
    val badge: String? = null
)

object ConverterEngine {

    fun transform(input: String, tool: ConvertTool): ConvertResult {
        if (input.isEmpty()) return ConvertResult("")
        return try {
            when (tool) {
                ConvertTool.BASE64_ENCODE -> ConvertResult(
                    Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                )
                ConvertTool.BASE64_DECODE -> {
                    val clean = input.trim()
                    val bytes = Base64.decode(clean, Base64.DEFAULT)
                    ConvertResult(String(bytes, Charsets.UTF_8))
                }
                ConvertTool.BASE64URL_ENCODE -> ConvertResult(
                    Base64.encodeToString(
                        input.toByteArray(Charsets.UTF_8),
                        Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
                    )
                )
                ConvertTool.BASE64URL_DECODE -> {
                    val clean = input.trim()
                    val bytes = Base64.decode(clean, Base64.URL_SAFE or Base64.NO_PADDING)
                    ConvertResult(String(bytes, Charsets.UTF_8))
                }
                ConvertTool.URL_ENCODE -> ConvertResult(URLEncoder.encode(input, "UTF-8"))
                ConvertTool.URL_DECODE -> ConvertResult(URLDecoder.decode(input, "UTF-8"))
                ConvertTool.HEX_ENCODE -> ConvertResult(
                    input.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }
                )
                ConvertTool.HEX_DECODE -> {
                    val clean = input.replace("\\s+".toRegex(), "").removePrefix("0x")
                    require(clean.length % 2 == 0) { "Comprimento hexadecimal ímpar." }
                    val bytes = ByteArray(clean.length / 2) { idx ->
                        clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
                    }
                    ConvertResult(String(bytes, Charsets.UTF_8))
                }
                ConvertTool.HTML_ENCODE -> ConvertResult(
                    input
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                        .replace("\"", "&quot;")
                        .replace("'", "&#39;")
                )
                ConvertTool.HTML_DECODE -> ConvertResult(
                    input
                        .replace("&quot;", "\"")
                        .replace("&#39;", "'")
                        .replace("&lt;", "<")
                        .replace("&gt;", ">")
                        .replace("&amp;", "&")
                )
                ConvertTool.JWT_DECODE -> decodeJwt(input.trim())
                ConvertTool.JSON_FORMAT -> ConvertResult(JsonFormatter.prettyPrint(input))
                ConvertTool.JSON_MINIFY -> ConvertResult(JsonFormatter.minify(input))
                ConvertTool.TIMESTAMP -> convertTimestamp(input.trim())
                ConvertTool.HASH_SHA256 -> ConvertResult(hash(input, "SHA-256"))
                ConvertTool.HASH_SHA512 -> ConvertResult(hash(input, "SHA-512"))
                ConvertTool.HASH_SHA1 -> ConvertResult(hash(input, "SHA-1"))
                ConvertTool.HASH_MD5 -> ConvertResult(hash(input, "MD5"))
            }
        } catch (e: Exception) {
            ConvertResult("Erro: ${e.message ?: "entrada inválida"}", isError = true)
        }
    }

    private fun decodeJwt(token: String): ConvertResult {
        val parts = token.split(".")
        if (parts.size < 2) {
            return ConvertResult("Token JWT inválido (esperado header.payload.signature).", isError = true)
        }
        val headerRaw = String(
            Base64.decode(parts[0], Base64.URL_SAFE or Base64.NO_PADDING),
            Charsets.UTF_8
        )
        val payloadRaw = String(
            Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING),
            Charsets.UTF_8
        )
        val headerPretty = JsonFormatter.prettyPrint(headerRaw)
        val payloadPretty = JsonFormatter.prettyPrint(payloadRaw)

        val expBadge = runCatching {
            val payloadObj = JSONObject(payloadRaw)
            if (payloadObj.has("exp")) {
                val expSec = payloadObj.getLong("exp")
                val nowSec = System.currentTimeMillis() / 1000L
                if (expSec < nowSec) "EXPIRADO" else "VÁLIDO (assinatura não verificada)"
            } else {
                "SEM CLAIM exp"
            }
        }.getOrDefault("ASSINATURA NÃO VERIFICADA")

        val output = buildString {
            appendLine("// HEADER")
            appendLine(headerPretty)
            appendLine()
            appendLine("// PAYLOAD")
            appendLine(payloadPretty)
            if (parts.size >= 3) {
                appendLine()
                appendLine("// SIGNATURE (Base64URL — não verificada offline)")
                append(parts[2])
            }
        }
        return ConvertResult(output = output, badge = expBadge)
    }

    private fun convertTimestamp(raw: String): ConvertResult {
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val num = raw.toLongOrNull()
        return if (num != null) {
            val millis = if (raw.length <= 10) num * 1000L else num
            val date = Date(millis)
            val localFmt = SimpleDateFormat("dd/MM/yyyy HH:mm:ss z", Locale("pt", "BR"))
            ConvertResult(
                "UTC:   ${isoFormat.format(date)}\nLocal: ${localFmt.format(date)}\nEpoch: ${millis / 1000L}s ($millis ms)"
            )
        } else {
            val parsed = isoFormat.parse(raw)
                ?: return ConvertResult("Informe um epoch Unix (segundos/ms) ou ISO-8601 UTC.", isError = true)
            ConvertResult("Segundos: ${parsed.time / 1000L}\nMilissegundos: ${parsed.time}")
        }
    }

    private fun hash(input: String, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

object JsonFormatter {
    fun prettyPrint(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("{") -> runCatching { JSONObject(trimmed).toString(2) }.getOrDefault(raw)
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed).toString(2) }.getOrDefault(raw)
            else -> raw
        }
    }

    fun minify(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("{") -> runCatching { JSONObject(trimmed).toString() }.getOrDefault(raw)
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed).toString() }.getOrDefault(raw)
            else -> raw
        }
    }

    fun looksLikeJson(contentType: String, body: String): Boolean {
        val trimmed = body.trimStart()
        return contentType.contains("json", ignoreCase = true) ||
            trimmed.startsWith("{") ||
            trimmed.startsWith("[")
    }
}
