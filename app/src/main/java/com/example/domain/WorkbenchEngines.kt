package com.example.domain

import com.example.data.local.FindingEntity
import com.example.data.local.HttpEntryEntity
import com.example.data.local.MatchReplaceRuleEntity
import com.example.data.local.SavedFilterEntity
import com.example.data.local.ScopeRuleEntity
import com.example.data.local.WorkflowRuleEntity
import com.example.data.network.HttpRequestSpec
import org.json.JSONArray
import org.json.JSONObject

data class MatchReplaceResult(
    val spec: HttpRequestSpec,
    val appliedCount: Int
)

/**
 * Applies user-defined Match & Replace rules exclusively to user-initiated Replay requests/responses.
 */
object MatchReplaceEngine {

    private const val MAX_REGEX_PATTERN_LEN = 200
    private const val MAX_REPLACEMENT_INPUT_LEN = 200_000

    fun applyToRequest(
        spec: HttpRequestSpec,
        rules: List<MatchReplaceRuleEntity>
    ): MatchReplaceResult {
        var url = spec.url
        var headers = spec.headersText
        var body = spec.body
        var applied = 0

        for (rule in rules.filter { it.isEnabled && it.matchPattern.isNotEmpty() }) {
            when (rule.target) {
                "REQ_URL" -> {
                    val (updated, changed) = applySingle(url, rule)
                    if (changed) {
                        url = updated
                        applied++
                    }
                }
                "REQ_HEADER" -> {
                    val (updated, changed) = applySingle(headers, rule)
                    if (changed) {
                        headers = updated
                        applied++
                    }
                }
                "REQ_BODY" -> {
                    val (updated, changed) = applySingle(body, rule)
                    if (changed) {
                        body = updated
                        applied++
                    }
                }
            }
        }

        return MatchReplaceResult(
            spec = spec.copy(url = url, headersText = headers, body = body),
            appliedCount = applied
        )
    }

    fun applyToResponseBody(
        body: String,
        rules: List<MatchReplaceRuleEntity>
    ): Pair<String, Int> {
        var current = body
        var applied = 0
        for (rule in rules.filter { it.isEnabled && it.target == "RESP_BODY" && it.matchPattern.isNotEmpty() }) {
            val (updated, changed) = applySingle(current, rule)
            if (changed) {
                current = updated
                applied++
            }
        }
        return current to applied
    }

    fun preview(text: String, pattern: String, replacement: String, isRegex: Boolean): Result<String> {
        if (pattern.isEmpty()) return Result.success(text)
        val rule = MatchReplaceRuleEntity(
            name = "preview",
            matchPattern = pattern,
            replacement = replacement,
            isRegex = isRegex
        )
        return if (isRegex) {
            if (pattern.length > MAX_REGEX_PATTERN_LEN) {
                Result.failure(IllegalArgumentException("Expressão regular muito longa (máx. $MAX_REGEX_PATTERN_LEN caracteres)."))
            } else {
                runCatching { Regex(pattern).replace(text.take(MAX_REPLACEMENT_INPUT_LEN), replacement) }
            }
        } else {
            Result.success(applySingle(text, rule).first)
        }
    }

    private fun applySingle(input: String, rule: MatchReplaceRuleEntity): Pair<String, Boolean> {
        if (input.isEmpty() || input.length > MAX_REPLACEMENT_INPUT_LEN) return input to false
        return if (rule.isRegex) {
            if (rule.matchPattern.length > MAX_REGEX_PATTERN_LEN) return input to false
            runCatching {
                val regex = Regex(rule.matchPattern)
                val out = regex.replace(input, rule.replacement)
                out to (out != input)
            }.getOrDefault(input to false)
        } else {
            val out = input.replace(rule.matchPattern, rule.replacement)
            out to (out != input)
        }
    }

    val targets = listOf(
        "REQ_HEADER" to "Cabeçalhos Req",
        "REQ_URL" to "URL Req",
        "REQ_BODY" to "Corpo Req",
        "RESP_BODY" to "Corpo Resp"
    )
}

data class WorkflowExecutionOutcome(
    val triggeredRuleIds: List<Long>,
    val shouldStar: Boolean,
    val appendedNote: String,
    val newFindings: List<FindingEntity>
)

/**
 * Evaluates declarative, non-executable Workflow rules against a completed Replay HTTP entry.
 */
object WorkflowEngine {

    fun evaluate(entry: HttpEntryEntity, rules: List<WorkflowRuleEntity>): WorkflowExecutionOutcome {
        val triggered = mutableListOf<Long>()
        var shouldStar = false
        val noteLines = mutableListOf<String>()
        val findings = mutableListOf<FindingEntity>()

        for (rule in rules.filter { it.isEnabled }) {
            if (!matches(entry, rule)) continue
            triggered.add(rule.id)

            val templated = renderTemplate(rule.actionValue, entry)
            when (rule.actionType) {
                "STAR" -> shouldStar = true
                "ADD_NOTE" -> {
                    val text = templated.ifBlank { "Workflow '${rule.name}' acionado (${entry.statusCode})." }
                    noteLines.add("[${rule.name}] $text")
                }
                "CREATE_FINDING" -> {
                    val title = templated.ifBlank { "${rule.name}: ${entry.method} ${entry.path}" }
                    findings.add(
                        FindingEntity(
                            title = title,
                            severity = rule.findingSeverity,
                            category = "Workflow",
                            status = "OPEN",
                            host = entry.host,
                            path = entry.path,
                            requestEntryId = entry.id.takeIf { it > 0L },
                            description = "Gerado automaticamente pelo workflow '${rule.name}' ao analisar ${entry.method} ${entry.url} (HTTP ${entry.statusCode}).",
                            remediation = "Revise a resposta e confirme se o comportamento é esperado."
                        )
                    )
                }
            }
        }

        val combinedNote = listOfNotNull(
            entry.note.takeIf { it.isNotBlank() },
            noteLines.takeIf { it.isNotEmpty() }?.joinToString("\n")
        ).joinToString("\n")

        return WorkflowExecutionOutcome(
            triggeredRuleIds = triggered,
            shouldStar = shouldStar,
            appendedNote = combinedNote,
            newFindings = findings
        )
    }

    private fun matches(entry: HttpEntryEntity, rule: WorkflowRuleEntity): Boolean {
        val v = rule.conditionValue.trim()
        return when (rule.conditionType) {
            "ALL" -> true
            "STATUS_GTE" -> v.toIntOrNull()?.let { entry.statusCode >= it } ?: false
            "STATUS_EQ" -> v.toIntOrNull()?.let { entry.statusCode == it } ?: false
            "HOST_CONTAINS" -> v.isNotEmpty() && entry.host.contains(v, ignoreCase = true)
            "PATH_CONTAINS" -> v.isNotEmpty() && entry.path.contains(v, ignoreCase = true)
            "BODY_CONTAINS" -> v.isNotEmpty() && entry.responseBody.contains(v, ignoreCase = true)
            "HEADER_MISSING" -> {
                if (v.isEmpty() || entry.statusCode == 0) false
                else !entry.responseHeaders.lineSequence().any {
                    it.substringBefore(":").trim().equals(v, ignoreCase = true)
                }
            }
            else -> false
        }
    }

    private fun renderTemplate(template: String, entry: HttpEntryEntity): String {
        return template
            .replace("{host}", entry.host)
            .replace("{path}", entry.path)
            .replace("{method}", entry.method)
            .replace("{status}", entry.statusCode.toString())
            .replace("{url}", entry.url)
            .trim()
    }

    val conditionTypes = listOf(
        "STATUS_GTE" to "Status >=",
        "STATUS_EQ" to "Status ==",
        "HEADER_MISSING" to "Header ausente",
        "HOST_CONTAINS" to "Host contém",
        "PATH_CONTAINS" to "Path contém",
        "BODY_CONTAINS" to "Corpo contém",
        "ALL" to "Sempre"
    )

    val actionTypes = listOf(
        "ADD_NOTE" to "Adicionar nota",
        "STAR" to "Favoritar",
        "CREATE_FINDING" to "Criar achado"
    )
}

data class ParsedRulePack(
    val name: String,
    val matchReplaceRules: List<MatchReplaceRuleEntity>,
    val workflowRules: List<WorkflowRuleEntity>,
    val scopeRules: List<ScopeRuleEntity>,
    val savedFilters: List<SavedFilterEntity>
)

/**
 * Safe, declarative JSON extension/rule-pack codec (zero dynamic executable code loading).
 */
object RulePackCodec {

    fun exportJson(
        packName: String,
        matchReplace: List<MatchReplaceRuleEntity>,
        workflows: List<WorkflowRuleEntity>,
        scopes: List<ScopeRuleEntity>,
        filters: List<SavedFilterEntity>
    ): String {
        val root = JSONObject()
        root.put("format", "kairo-rule-pack")
        root.put("version", 1)
        root.put("name", packName.ifBlank { "Pacote Kairo" })

        val mrArr = JSONArray()
        matchReplace.forEach { r ->
            mrArr.put(
                JSONObject()
                    .put("name", r.name)
                    .put("target", r.target)
                    .put("matchPattern", r.matchPattern)
                    .put("replacement", r.replacement)
                    .put("isRegex", r.isRegex)
                    .put("isEnabled", r.isEnabled)
                    .put("priority", r.priority)
            )
        }
        root.put("matchReplace", mrArr)

        val wfArr = JSONArray()
        workflows.forEach { w ->
            wfArr.put(
                JSONObject()
                    .put("name", w.name)
                    .put("conditionType", w.conditionType)
                    .put("conditionValue", w.conditionValue)
                    .put("actionType", w.actionType)
                    .put("actionValue", w.actionValue)
                    .put("findingSeverity", w.findingSeverity)
                    .put("isEnabled", w.isEnabled)
            )
        }
        root.put("workflows", wfArr)

        val scArr = JSONArray()
        scopes.forEach { s ->
            scArr.put(
                JSONObject()
                    .put("name", s.name)
                    .put("pattern", s.pattern)
                    .put("isInScope", s.isInScope)
                    .put("isEnabled", s.isEnabled)
            )
        }
        root.put("scopes", scArr)

        val flArr = JSONArray()
        filters.forEach { f ->
            flArr.put(
                JSONObject()
                    .put("name", f.name)
                    .put("query", f.query)
            )
        }
        root.put("filters", flArr)

        return root.toString(2)
    }

    fun importJson(rawJson: String): Result<ParsedRulePack> = runCatching {
        val root = JSONObject(rawJson.trim())
        val format = root.optString("format")
        require(format == "kairo-rule-pack") {
            "Formato inválido. Esperado \"format\": \"kairo-rule-pack\"."
        }
        val name = root.optString("name", "Pacote importado").take(80)

        val mrList = mutableListOf<MatchReplaceRuleEntity>()
        root.optJSONArray("matchReplace")?.let { arr ->
            val allowedTargets = setOf("REQ_URL", "REQ_HEADER", "REQ_BODY", "RESP_BODY")
            for (i in 0 until minOf(arr.length(), 100)) {
                val o = arr.optJSONObject(i) ?: continue
                val pattern = o.optString("matchPattern")
                if (pattern.isEmpty() || pattern.length > 200) continue
                val target = o.optString("target", "REQ_HEADER").let { if (it in allowedTargets) it else "REQ_HEADER" }
                mrList.add(
                    MatchReplaceRuleEntity(
                        name = o.optString("name", "Regra ${i + 1}").take(80),
                        target = target,
                        matchPattern = pattern,
                        replacement = o.optString("replacement", ""),
                        isRegex = o.optBoolean("isRegex", false),
                        isEnabled = o.optBoolean("isEnabled", true),
                        priority = o.optInt("priority", i)
                    )
                )
            }
        }

        val wfList = mutableListOf<WorkflowRuleEntity>()
        root.optJSONArray("workflows")?.let { arr ->
            val allowedCond = setOf("ALL", "STATUS_GTE", "STATUS_EQ", "HOST_CONTAINS", "PATH_CONTAINS", "BODY_CONTAINS", "HEADER_MISSING")
            val allowedAct = setOf("STAR", "ADD_NOTE", "CREATE_FINDING")
            val allowedSev = setOf("INFO", "LOW", "MEDIUM", "HIGH", "CRITICAL")
            for (i in 0 until minOf(arr.length(), 100)) {
                val o = arr.optJSONObject(i) ?: continue
                val cond = o.optString("conditionType", "STATUS_GTE").let { if (it in allowedCond) it else "STATUS_GTE" }
                val act = o.optString("actionType", "ADD_NOTE").let { if (it in allowedAct) it else "ADD_NOTE" }
                val sev = o.optString("findingSeverity", "INFO").let { if (it in allowedSev) it else "INFO" }
                wfList.add(
                    WorkflowRuleEntity(
                        name = o.optString("name", "Workflow ${i + 1}").take(80),
                        conditionType = cond,
                        conditionValue = o.optString("conditionValue", ""),
                        actionType = act,
                        actionValue = o.optString("actionValue", ""),
                        findingSeverity = sev,
                        isEnabled = o.optBoolean("isEnabled", true)
                    )
                )
            }
        }

        val scList = mutableListOf<ScopeRuleEntity>()
        root.optJSONArray("scopes")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 100)) {
                val o = arr.optJSONObject(i) ?: continue
                val pat = o.optString("pattern")
                if (pat.isBlank()) continue
                scList.add(
                    ScopeRuleEntity(
                        name = o.optString("name", pat).take(80),
                        pattern = pat.take(120),
                        isInScope = o.optBoolean("isInScope", true),
                        isEnabled = o.optBoolean("isEnabled", true)
                    )
                )
            }
        }

        val flList = mutableListOf<SavedFilterEntity>()
        root.optJSONArray("filters")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 100)) {
                val o = arr.optJSONObject(i) ?: continue
                val q = o.optString("query")
                if (q.isBlank()) continue
                flList.add(
                    SavedFilterEntity(
                        name = o.optString("name", "Filtro ${i + 1}").take(80),
                        query = q.take(300)
                    )
                )
            }
        }

        ParsedRulePack(
            name = name,
            matchReplaceRules = mrList,
            workflowRules = wfList,
            scopeRules = scList,
            savedFilters = flList
        )
    }

    val starterTemplateJson: String
        get() = exportJson(
            packName = "Cabeçalhos & Auditoria Básica",
            matchReplace = listOf(
                MatchReplaceRuleEntity(
                    name = "Identificar requisições Kairo",
                    target = "REQ_HEADER",
                    matchPattern = "User-Agent: Kairo/1.0 (Android)",
                    replacement = "User-Agent: Kairo-Audit/1.0",
                    isRegex = false,
                    isEnabled = true,
                    priority = 0
                )
            ),
            workflows = listOf(
                WorkflowRuleEntity(
                    name = "Marcar respostas 5xx",
                    conditionType = "STATUS_GTE",
                    conditionValue = "500",
                    actionType = "CREATE_FINDING",
                    actionValue = "Erro de servidor {status} em {path}",
                    findingSeverity = "MEDIUM",
                    isEnabled = true
                ),
                WorkflowRuleEntity(
                    name = "Verificar HSTS ausente",
                    conditionType = "HEADER_MISSING",
                    conditionValue = "Strict-Transport-Security",
                    actionType = "ADD_NOTE",
                    actionValue = "Resposta sem cabeçalho HSTS em {host}",
                    findingSeverity = "LOW",
                    isEnabled = true
                )
            ),
            scopes = emptyList(),
            filters = listOf(
                SavedFilterEntity(name = "Erros de API", query = "resp.code.gte:400 AND resp.ctype.cont:\"json\"")
            )
        )
}
