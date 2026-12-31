package com.example.domain

import com.example.data.local.HttpEntryEntity

data class HttpqlParseResult(
    val isValid: Boolean,
    val error: String? = null,
    val matcher: (HttpEntryEntity) -> Boolean
)

/**
 * Lightweight HTTPQL-inspired query parser and evaluator matching Caido's familiar dot notation:
 * Examples:
 *  - req.method.eq:"POST"
 *  - resp.code.gte:400
 *  - req.host.cont:"api" AND resp.code.lt:500
 *  - !req.path.ew:".png"
 *  - plain text searches across method, URL, headers, and bodies
 */
object HttpqlParser {

    private val clauseRegex = Regex(
        """^(!|-)?([a-z]+\.[a-z]+)\.([a-z]+):("([^"\\]|\\.)*"|\S+)$""",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawQuery: String): HttpqlParseResult {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            return HttpqlParseResult(isValid = true, matcher = { true })
        }

        // Split top-level OR groups (case-insensitive keyword)
        val orParts = splitByOperator(trimmed, "OR")
        val orPredicates = mutableListOf<(HttpEntryEntity) -> Boolean>()

        for (orPart in orParts) {
            val andParts = splitByOperator(orPart.trim(), "AND")
            val andPredicates = mutableListOf<(HttpEntryEntity) -> Boolean>()

            for (token in andParts) {
                val cleaned = token.trim().removeSurrounding("(", ")").trim()
                if (cleaned.isEmpty()) continue
                val parsed = parseSingleClause(cleaned)
                if (!parsed.isValid) return parsed
                andPredicates.add(parsed.matcher)
            }

            if (andPredicates.isNotEmpty()) {
                orPredicates.add { entry -> andPredicates.all { it(entry) } }
            }
        }

        return HttpqlParseResult(
            isValid = true,
            matcher = { entry -> orPredicates.isEmpty() || orPredicates.any { it(entry) } }
        )
    }

    private fun parseSingleClause(clause: String): HttpqlParseResult {
        val match = clauseRegex.matchEntire(clause)
        if (match == null) {
            // Check if user started typing dot-notation with invalid syntax
            if (clause.contains(".") && clause.contains(":")) {
                return HttpqlParseResult(
                    isValid = false,
                    error = "Sintaxe inválida: $clause",
                    matcher = { false }
                )
            }
            // Free-text fallback
            val term = clause.removePrefix("!").removePrefix("-").trim('"').lowercase()
            val negated = clause.startsWith("!") || clause.startsWith("-")
            return HttpqlParseResult(
                isValid = true,
                matcher = { entry ->
                    val hit = entry.url.lowercase().contains(term) ||
                        entry.method.lowercase().contains(term) ||
                        entry.host.lowercase().contains(term) ||
                        entry.statusCode.toString().contains(term) ||
                        entry.requestHeaders.lowercase().contains(term) ||
                        entry.responseHeaders.lowercase().contains(term) ||
                        entry.requestBody.lowercase().contains(term) ||
                        entry.responseBody.lowercase().contains(term)
                    if (negated) !hit else hit
                }
            )
        }

        val negated = match.groupValues[1].isNotEmpty()
        val field = match.groupValues[2].lowercase()
        val op = match.groupValues[3].lowercase()
        val rawVal = match.groupValues[4].let {
            if (it.startsWith("\"") && it.endsWith("\"") && it.length >= 2) {
                it.substring(1, it.length - 1).replace("\\\"", "\"")
            } else {
                it
            }
        }

        val allowedFields = setOf(
            "req.method", "req.host", "req.path", "req.query", "req.ext", "req.raw", "req.scheme",
            "resp.code", "resp.len", "resp.time", "resp.ctype", "resp.raw", "resp.body"
        )
        if (field !in allowedFields) {
            return HttpqlParseResult(
                isValid = false,
                error = "Campo desconhecido: $field",
                matcher = { false }
            )
        }

        val predicate: (HttpEntryEntity) -> Boolean = when (field) {
            "resp.code", "resp.len", "resp.time" -> {
                val targetNum = rawVal.toLongOrNull()
                    ?: return HttpqlParseResult(false, "Valor numérico esperado em $field:$rawVal") { false }
                when (op) {
                    "eq" -> { e -> extractNumber(e, field) == targetNum }
                    "ne" -> { e -> extractNumber(e, field) != targetNum }
                    "gt" -> { e -> extractNumber(e, field) > targetNum }
                    "gte" -> { e -> extractNumber(e, field) >= targetNum }
                    "lt" -> { e -> extractNumber(e, field) < targetNum }
                    "lte" -> { e -> extractNumber(e, field) <= targetNum }
                    else -> return HttpqlParseResult(false, "Operador inválido '$op' para $field") { false }
                }
            }
            else -> {
                val target = rawVal.lowercase()
                when (op) {
                    "eq" -> { e -> extractText(e, field).lowercase() == target }
                    "ne" -> { e -> extractText(e, field).lowercase() != target }
                    "cont" -> { e -> extractText(e, field).lowercase().contains(target) }
                    "ncont" -> { e -> !extractText(e, field).lowercase().contains(target) }
                    "sw" -> { e -> extractText(e, field).lowercase().startsWith(target) }
                    "ew" -> { e -> extractText(e, field).lowercase().endsWith(target) }
                    else -> return HttpqlParseResult(false, "Operador inválido '$op' para $field") { false }
                }
            }
        }

        return HttpqlParseResult(
            isValid = true,
            matcher = { e -> if (negated) !predicate(e) else predicate(e) }
        )
    }

    private fun extractNumber(e: HttpEntryEntity, field: String): Long = when (field) {
        "resp.code" -> e.statusCode.toLong()
        "resp.len" -> e.responseSizeBytes
        "resp.time" -> e.durationMs
        else -> 0L
    }

    private fun extractText(e: HttpEntryEntity, field: String): String = when (field) {
        "req.method" -> e.method
        "req.host" -> e.host
        "req.path" -> e.path
        "req.query" -> e.query
        "req.scheme" -> e.scheme
        "req.ext" -> {
            val lastSeg = e.path.substringAfterLast("/")
            val dot = lastSeg.lastIndexOf(".")
            if (dot >= 0) lastSeg.substring(dot) else ""
        }
        "req.raw" -> "${e.method} ${e.url}\n${e.requestHeaders}\n\n${e.requestBody}"
        "resp.ctype" -> e.contentType
        "resp.body" -> e.responseBody
        "resp.raw" -> "HTTP ${e.statusCode} ${e.statusMessage}\n${e.responseHeaders}\n\n${e.responseBody}"
        else -> ""
    }

    private fun splitByOperator(input: String, operator: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var depth = 0
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '"' && (i == 0 || input[i - 1] != '\\')) {
                inQuotes = !inQuotes
                current.append(c)
                i++
                continue
            }
            if (!inQuotes) {
                if (c == '(') depth++
                if (c == ')' && depth > 0) depth--
                if (depth == 0) {
                    val rem = input.substring(i)
                    val opPattern = " $operator "
                    if (rem.startsWith(opPattern, ignoreCase = true)) {
                        result.add(current.toString())
                        current.clear()
                        i += opPattern.length
                        continue
                    }
                }
            }
            current.append(c)
            i++
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }

    val quickChips = listOf(
        "resp.code.gte:400",
        "resp.code.eq:200",
        "req.method.eq:\"POST\"",
        "req.method.eq:\"GET\"",
        "resp.ctype.cont:\"json\"",
        "resp.time.gt:500"
    )
}
