package com.example.domain

import com.example.data.network.HttpClientService

data class ParsedCurlRequest(
    val method: String,
    val url: String,
    val headersText: String,
    val body: String,
    val bodyType: String
)

object CurlCodec {

    fun toCurl(
        method: String,
        url: String,
        headersText: String,
        body: String
    ): String {
        val sb = StringBuilder()
        sb.append("curl -i -X ").append(method.uppercase())
        sb.append(" ").append(shellQuote(url.trim()))

        HttpClientService.parseHeaders(headersText).forEach { (k, v) ->
            sb.append(" \\\n  -H ").append(shellQuote("$k: $v"))
        }

        if (body.isNotEmpty() && method.uppercase() !in setOf("GET", "HEAD")) {
            sb.append(" \\\n  --data-raw ").append(shellQuote(body))
        }
        return sb.toString()
    }

    fun parseCurl(rawCurl: String): ParsedCurlRequest? {
        val normalized = rawCurl
            .replace("\\\r\n", " ")
            .replace("\\\n", " ")
            .trim()
        if (normalized.isEmpty()) return null

        val tokens = tokenize(normalized)
        if (tokens.isEmpty()) return null

        var method: String? = null
        var url: String? = null
        val headers = mutableListOf<String>()
        var body = ""

        var i = if (tokens[0].equals("curl", ignoreCase = true)) 1 else 0
        while (i < tokens.size) {
            when (val tok = tokens[i]) {
                "-X", "--request" -> {
                    if (i + 1 < tokens.size) {
                        method = tokens[++i].uppercase()
                    }
                }
                "-H", "--header" -> {
                    if (i + 1 < tokens.size) {
                        headers.add(tokens[++i])
                    }
                }
                "-d", "--data", "--data-raw", "--data-binary" -> {
                    if (i + 1 < tokens.size) {
                        body = tokens[++i]
                    }
                }
                "--url" -> {
                    if (i + 1 < tokens.size) {
                        url = tokens[++i]
                    }
                }
                "-A", "--user-agent" -> {
                    if (i + 1 < tokens.size) {
                        headers.add("User-Agent: ${tokens[++i]}")
                    }
                }
                else -> {
                    if (!tok.startsWith("-") && (tok.startsWith("http://") || tok.startsWith("https://"))) {
                        url = tok
                    }
                }
            }
            i++
        }

        val finalUrl = url ?: return null
        val finalMethod = method ?: if (body.isNotEmpty()) "POST" else "GET"
        val ctHeader = headers.firstOrNull { it.lowercase().startsWith("content-type:") }?.lowercase().orEmpty()
        val bodyType = when {
            ctHeader.contains("form-urlencoded") -> "FORM"
            ctHeader.contains("text/plain") -> "TEXT"
            else -> "JSON"
        }

        return ParsedCurlRequest(
            method = finalMethod,
            url = finalUrl,
            headersText = headers.joinToString("\n"),
            body = body,
            bodyType = bodyType
        )
    }

    private fun shellQuote(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }

    private fun tokenize(input: String): List<String> {
        val tokens = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (quote != null) {
                if (c == quote) {
                    quote = null
                } else if (c == '\\' && quote == '"' && i + 1 < input.length) {
                    cur.append(input[++i])
                } else {
                    cur.append(c)
                }
            } else {
                when {
                    c == '\'' || c == '"' -> quote = c
                    c.isWhitespace() -> {
                        if (cur.isNotEmpty()) {
                            tokens.add(cur.toString())
                            cur.clear()
                        }
                    }
                    else -> cur.append(c)
                }
            }
            i++
        }
        if (cur.isNotEmpty()) tokens.add(cur.toString())
        return tokens
    }
}
