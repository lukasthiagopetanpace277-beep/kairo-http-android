package com.example.data.bridge

import com.example.data.local.FindingEntity
import com.example.data.local.MatchReplaceRuleEntity
import com.example.data.local.ScopeRuleEntity
import com.example.data.local.WorkflowRuleEntity
import com.example.data.network.HttpRequestSpec
import com.example.data.repository.KairoRepository
import com.example.domain.HttpqlParser
import com.example.domain.RulePackCodec
import com.example.domain.ScopeMatcher
import com.example.domain.SitemapBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest

data class LocalBridgeState(
    val isRunning: Boolean = false,
    val port: Int = 8787,
    val requestsHandled: Int = 0,
    val entriesImported: Int = 0,
    val lastActivityAt: Long? = null,
    val lastError: String? = null
)

private data class HttpReq(
    val method: String,
    val path: String,
    val queryParams: Map<String, String>,
    val headers: Map<String, String>,
    val body: String
)

private data class HttpResp(
    val status: Int,
    val reason: String,
    val body: String
)

/**
 * Loopback-only (127.0.0.1) HTTP/1.1 bridge server enabling:
 *  - Kairo MCP Server over `adb forward tcp:8787 tcp:8787`
 *  - Kairo Companion Firefox Extension (`POST /api/v1/history/import`)
 *
 * Security:
 *  - Strictly bound to 127.0.0.1 (never LAN/Wi-Fi).
 *  - OFF by default; started only by explicit user toggle.
 *  - Every request requires constant-time verified `Authorization: Bearer <token>`.
 *  - No wildcard CORS headers, strict header/body/batch limits, parameterized Room persistence.
 */
class LocalBridgeServer(
    private val repository: KairoRepository,
    private val tokenProvider: () -> String
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _state = MutableStateFlow(LocalBridgeState())
    val state: StateFlow<LocalBridgeState> = _state.asStateFlow()

    @Synchronized
    fun start(port: Int) {
        val safePort = port.coerceIn(1024, 65535)
        if (_state.value.isRunning && _state.value.port == safePort) return
        stop()

        try {
            val loopback = InetAddress.getByName("127.0.0.1")
            val socket = ServerSocket(safePort, 16, loopback)
            serverSocket = socket
            _state.value = LocalBridgeState(
                isRunning = true,
                port = safePort,
                requestsHandled = _state.value.requestsHandled,
                entriesImported = _state.value.entriesImported,
                lastActivityAt = _state.value.lastActivityAt,
                lastError = null
            )

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleClient(client) }
                }
            }
        } catch (e: Exception) {
            serverSocket = null
            _state.update {
                it.copy(
                    isRunning = false,
                    port = safePort,
                    lastError = "Não foi possível abrir 127.0.0.1:$safePort (${e.message ?: "porta em uso"})."
                )
            }
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _state.update { it.copy(isRunning = false) }
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = SOCKET_TIMEOUT_MS
            val input = BufferedInputStream(s.getInputStream())
            val output = s.getOutputStream()

            val req = try {
                readHttpRequest(input)
            } catch (e: IllegalArgumentException) {
                writeResponse(output, jsonError(413, e.message ?: "Requisição excede o limite"))
                return
            } catch (_: Exception) {
                return
            } ?: return

            if (!isAuthorized(req.headers["authorization"])) {
                writeResponse(output, jsonError(401, "Token Bearer ausente ou inválido"))
                return
            }

            val resp = try {
                route(req)
            } catch (e: Exception) {
                jsonError(500, e.message ?: "Erro interno no bridge")
            }

            _state.update {
                it.copy(
                    requestsHandled = it.requestsHandled + 1,
                    lastActivityAt = System.currentTimeMillis(),
                    lastError = null
                )
            }
            writeResponse(output, resp)
        }
    }

    private fun isAuthorized(authHeader: String?): Boolean {
        if (authHeader.isNullOrBlank()) return false
        if (!authHeader.startsWith("Bearer ", ignoreCase = true)) return false
        val presented = authHeader.substring(7).trim().toByteArray(Charsets.UTF_8)
        val expected = tokenProvider().trim().toByteArray(Charsets.UTF_8)
        if (presented.isEmpty() || expected.isEmpty()) return false
        return MessageDigest.isEqual(presented, expected)
    }

    private suspend fun route(req: HttpReq): HttpResp {
        val segments = req.path.trimEnd('/').split('/').filter { it.isNotEmpty() }
        if (segments.size < 3 || segments[0] != "api" || segments[1] != "v1") {
            return jsonError(404, "Endpoint não encontrado")
        }

        val resource = segments[2]
        val sub = segments.getOrNull(3)
        val sub2 = segments.getOrNull(4)

        return when (resource) {
            "health" -> if (req.method == "GET") {
                jsonOk(
                    JSONObject()
                        .put("ok", true)
                        .put("service", "kairo-local-bridge")
                        .put("bind", "127.0.0.1:${_state.value.port}")
                        .put("entriesImported", _state.value.entriesImported)
                )
            } else jsonError(405, "Método não permitido")

            "history" -> handleHistory(req, sub)
            "sitemap" -> if (req.method == "GET") {
                val entries = repository.entries.first()
                val tree = JSONArray()
                SitemapBuilder.build(entries).forEach { tree.put(BridgeJsonMapper.sitemapNodeToJson(it)) }
                jsonOk(JSONObject().put("hosts", tree))
            } else jsonError(405, "Método não permitido")

            "replay" -> handleReplay(req, sub)
            "findings" -> handleFindings(req, sub)
            "scopes" -> handleScopes(req, sub)
            "filters" -> handleFilters(req, sub)
            "mr" -> handleMatchReplace(req, sub)
            "workflows" -> handleWorkflows(req, sub)
            "rulepack" -> handleRulePack(req, sub)
            "ws" -> handleWebSockets(req, sub, sub2)
            else -> jsonError(404, "Recurso desconhecido: $resource")
        }
    }

    private suspend fun handleHistory(req: HttpReq, sub: String?): HttpResp {
        if (sub == null) {
            if (req.method != "GET") return jsonError(405, "Método não permitido")
            val entries = repository.entries.first()
            val rules = repository.scopeRules.first()
            val httpql = req.queryParams["httpql"].orEmpty()
            val filter = req.queryParams["filter"]?.uppercase() ?: "ALL"
            val limit = (req.queryParams["limit"]?.toIntOrNull() ?: 100).coerceIn(1, 500)
            val parsed = HttpqlParser.parse(httpql)
            if (!parsed.isValid) return jsonError(400, parsed.error ?: "HTTPQL inválido")

            val filtered = entries.asSequence()
                .filter { e ->
                    when (filter) {
                        "IN_SCOPE" -> ScopeMatcher.isInScope(e.host, rules)
                        "STARRED" -> e.isFavorite
                        else -> true
                    } && parsed.matcher(e)
                }
                .take(limit)
                .toList()

            val arr = JSONArray()
            filtered.forEach { arr.put(BridgeJsonMapper.entryToJson(it)) }
            return jsonOk(JSONObject().put("count", filtered.size).put("entries", arr))
        }

        if (sub == "import") {
            if (req.method != "POST") return jsonError(405, "Método não permitido")
            val root = runCatching { JSONObject(req.body) }.getOrNull()
                ?: return jsonError(400, "JSON inválido")
            val defaultSource = root.optString("source", "FIREFOX_EXT").ifBlank { "FIREFOX_EXT" }
            val entriesArr = root.optJSONArray("entries")
                ?: return jsonError(400, "Campo 'entries' (array) obrigatório")
            if (entriesArr.length() > MAX_IMPORT_BATCH) {
                return jsonError(413, "Lote excede o máximo de $MAX_IMPORT_BATCH entradas")
            }

            var imported = 0
            for (i in 0 until entriesArr.length()) {
                val item = entriesArr.optJSONObject(i) ?: continue
                val parsedEntry = BridgeJsonMapper.parseImportedEntry(item, defaultSource) ?: continue
                repository.importHistoryEntry(parsedEntry)
                imported++
            }
            _state.update { it.copy(entriesImported = it.entriesImported + imported) }
            return jsonOk(JSONObject().put("ok", true).put("imported", imported), 201)
        }

        val id = sub.toLongOrNull() ?: return jsonError(400, "ID inválido")
        return when (req.method) {
            "GET" -> {
                val entry = repository.getEntryById(id) ?: return jsonError(404, "Entrada não encontrada")
                jsonOk(BridgeJsonMapper.entryToJson(entry))
            }
            "PATCH" -> {
                val body = runCatching { JSONObject(req.body) }.getOrNull()
                    ?: return jsonError(400, "JSON inválido")
                if (body.has("isFavorite")) {
                    repository.toggleFavorite(id, body.optBoolean("isFavorite"))
                }
                if (body.has("note")) {
                    repository.updateEntryNote(id, body.optString("note", "").take(10_000))
                }
                val updated = repository.getEntryById(id) ?: return jsonError(404, "Entrada não encontrada")
                jsonOk(BridgeJsonMapper.entryToJson(updated))
            }
            "DELETE" -> {
                repository.deleteEntry(id)
                jsonOk(JSONObject().put("ok", true).put("deletedId", id))
            }
            else -> jsonError(405, "Método não permitido")
        }
    }

    private suspend fun handleReplay(req: HttpReq, sub: String?): HttpResp {
        return when (sub) {
            "tabs" -> if (req.method == "GET") {
                val arr = JSONArray()
                repository.replayTabs.first().forEach { arr.put(BridgeJsonMapper.replayTabToJson(it)) }
                jsonOk(JSONObject().put("tabs", arr))
            } else jsonError(405, "Método não permitido")

            "send" -> if (req.method == "POST") {
                val body = runCatching { JSONObject(req.body) }.getOrNull()
                    ?: return jsonError(400, "JSON inválido")
                val url = body.optString("url").trim()
                if (url.isBlank()) return jsonError(400, "Campo 'url' obrigatório")
                val summary = repository.executeAndSaveRequest(
                    HttpRequestSpec(
                        method = body.optString("method", "GET"),
                        url = url,
                        headersText = body.optString("headersText", ""),
                        body = body.optString("body", ""),
                        bodyType = body.optString("bodyType", "JSON"),
                        followRedirects = body.optBoolean("followRedirects", true),
                        timeoutSeconds = body.optInt("timeoutSeconds", 20).coerceIn(5, 120),
                        source = "MCP_REPLAY"
                    )
                )
                jsonOk(
                    JSONObject()
                        .put("entry", BridgeJsonMapper.entryToJson(summary.entry))
                        .put("matchReplaceApplied", summary.matchReplaceApplied)
                        .put("workflowsTriggered", summary.workflowsTriggered)
                        .put("findingsCreated", summary.findingsCreated)
                )
            } else jsonError(405, "Método não permitido")

            else -> jsonError(404, "Endpoint replay desconhecido")
        }
    }

    private suspend fun handleFindings(req: HttpReq, sub: String?): HttpResp {
        return when {
            sub == null && req.method == "GET" -> {
                val arr = JSONArray()
                repository.findings.first().forEach { arr.put(BridgeJsonMapper.findingToJson(it)) }
                jsonOk(JSONObject().put("findings", arr))
            }
            sub == null && req.method == "POST" -> {
                val o = runCatching { JSONObject(req.body) }.getOrNull() ?: return jsonError(400, "JSON inválido")
                val title = o.optString("title").trim()
                if (title.isBlank()) return jsonError(400, "Campo 'title' obrigatório")
                val entity = FindingEntity(
                    id = o.optLong("id", 0L),
                    title = title.take(200),
                    severity = o.optString("severity", "INFO").uppercase(),
                    category = o.optString("category", "API").take(80),
                    status = o.optString("status", "OPEN").uppercase(),
                    host = o.optString("host", "").take(255),
                    path = o.optString("path", "").take(1024),
                    requestEntryId = if (o.isNull("requestEntryId")) null else o.optLong("requestEntryId"),
                    description = o.optString("description", "").take(10_000),
                    remediation = o.optString("remediation", "").take(10_000)
                )
                val id = repository.saveFinding(entity)
                jsonOk(BridgeJsonMapper.findingToJson(entity.copy(id = id)), 201)
            }
            sub != null && req.method == "DELETE" -> {
                val id = sub.toLongOrNull() ?: return jsonError(400, "ID inválido")
                val target = repository.findings.first().firstOrNull { it.id == id }
                    ?: return jsonError(404, "Achado não encontrado")
                repository.deleteFinding(target)
                jsonOk(JSONObject().put("ok", true))
            }
            else -> jsonError(405, "Método não permitido")
        }
    }

    private suspend fun handleScopes(req: HttpReq, sub: String?): HttpResp {
        return when {
            sub == null && req.method == "GET" -> {
                val arr = JSONArray()
                repository.scopeRules.first().forEach { arr.put(BridgeJsonMapper.scopeToJson(it)) }
                jsonOk(JSONObject().put("scopes", arr))
            }
            sub == null && req.method == "POST" -> {
                val o = runCatching { JSONObject(req.body) }.getOrNull() ?: return jsonError(400, "JSON inválido")
                val pattern = o.optString("pattern").trim()
                if (pattern.isBlank()) return jsonError(400, "Campo 'pattern' obrigatório")
                val entity = ScopeRuleEntity(
                    id = o.optLong("id", 0L),
                    name = o.optString("name", pattern).take(80),
                    pattern = pattern.take(120),
                    isInScope = o.optBoolean("isInScope", true),
                    isEnabled = o.optBoolean("isEnabled", true)
                )
                val id = repository.saveScopeRule(entity)
                jsonOk(BridgeJsonMapper.scopeToJson(entity.copy(id = id)), 201)
            }
            sub != null && req.method == "DELETE" -> {
                val id = sub.toLongOrNull() ?: return jsonError(400, "ID inválido")
                val target = repository.scopeRules.first().firstOrNull { it.id == id }
                    ?: return jsonError(404, "Regra não encontrada")
                repository.deleteScopeRule(target)
                jsonOk(JSONObject().put("ok", true))
            }
            else -> jsonError(405, "Método não permitido")
        }
    }

    private suspend fun handleFilters(req: HttpReq, sub: String?): HttpResp {
        return when {
            sub == null && req.method == "GET" -> {
                val arr = JSONArray()
                repository.savedFilters.first().forEach { arr.put(BridgeJsonMapper.filterToJson(it)) }
                jsonOk(JSONObject().put("filters", arr))
            }
            sub == null && req.method == "POST" -> {
                val o = runCatching { JSONObject(req.body) }.getOrNull() ?: return jsonError(400, "JSON inválido")
                val name = o.optString("name").trim()
                val query = o.optString("query").trim()
                if (name.isBlank() || query.isBlank()) return jsonError(400, "Campos 'name' e 'query' obrigatórios")
                val id = repository.saveFilter(name, query)
                jsonOk(JSONObject().put("id", id).put("name", name).put("query", query), 201)
            }
            sub != null && req.method == "DELETE" -> {
                val id = sub.toLongOrNull() ?: return jsonError(400, "ID inválido")
                val target = repository.savedFilters.first().firstOrNull { it.id == id }
                    ?: return jsonError(404, "Filtro não encontrado")
                repository.deleteFilter(target)
                jsonOk(JSONObject().put("ok", true))
            }
            else -> jsonError(405, "Método não permitido")
        }
    }

    private suspend fun handleMatchReplace(req: HttpReq, sub: String?): HttpResp {
        return when {
            sub == null && req.method == "GET" -> {
                val arr = JSONArray()
                repository.matchReplaceRules.first().forEach { arr.put(BridgeJsonMapper.mrToJson(it)) }
                jsonOk(JSONObject().put("rules", arr))
            }
            sub == null && req.method == "POST" -> {
                val o = runCatching { JSONObject(req.body) }.getOrNull() ?: return jsonError(400, "JSON inválido")
                val pattern = o.optString("matchPattern")
                if (pattern.isEmpty() || pattern.length > 200) return jsonError(400, "matchPattern inválido")
                val entity = MatchReplaceRuleEntity(
                    id = o.optLong("id", 0L),
                    name = o.optString("name", "Regra M&R").take(80),
                    target = o.optString("target", "REQ_HEADER"),
                    matchPattern = pattern,
                    replacement = o.optString("replacement", ""),
                    isRegex = o.optBoolean("isRegex", false),
                    isEnabled = o.optBoolean("isEnabled", true),
                    priority = o.optInt("priority", 0)
                )
                val id = repository.saveMatchReplaceRule(entity)
                jsonOk(BridgeJsonMapper.mrToJson(entity.copy(id = id)), 201)
            }
            sub != null && req.method == "DELETE" -> {
                val id = sub.toLongOrNull() ?: return jsonError(400, "ID inválido")
                val target = repository.matchReplaceRules.first().firstOrNull { it.id == id }
                    ?: return jsonError(404, "Regra M&R não encontrada")
                repository.deleteMatchReplaceRule(target)
                jsonOk(JSONObject().put("ok", true))
            }
            else -> jsonError(405, "Método não permitido")
        }
    }

    private suspend fun handleWorkflows(req: HttpReq, sub: String?): HttpResp {
        return when {
            sub == null && req.method == "GET" -> {
                val arr = JSONArray()
                repository.workflowRules.first().forEach { arr.put(BridgeJsonMapper.workflowToJson(it)) }
                jsonOk(JSONObject().put("workflows", arr))
            }
            sub == null && req.method == "POST" -> {
                val o = runCatching { JSONObject(req.body) }.getOrNull() ?: return jsonError(400, "JSON inválido")
                val entity = WorkflowRuleEntity(
                    id = o.optLong("id", 0L),
                    name = o.optString("name", "Workflow").take(80),
                    conditionType = o.optString("conditionType", "STATUS_GTE"),
                    conditionValue = o.optString("conditionValue", ""),
                    actionType = o.optString("actionType", "ADD_NOTE"),
                    actionValue = o.optString("actionValue", ""),
                    findingSeverity = o.optString("findingSeverity", "INFO"),
                    isEnabled = o.optBoolean("isEnabled", true)
                )
                val id = repository.saveWorkflowRule(entity)
                jsonOk(BridgeJsonMapper.workflowToJson(entity.copy(id = id)), 201)
            }
            sub != null && req.method == "DELETE" -> {
                val id = sub.toLongOrNull() ?: return jsonError(400, "ID inválido")
                val target = repository.workflowRules.first().firstOrNull { it.id == id }
                    ?: return jsonError(404, "Workflow não encontrado")
                repository.deleteWorkflowRule(target)
                jsonOk(JSONObject().put("ok", true))
            }
            else -> jsonError(405, "Método não permitido")
        }
    }

    private suspend fun handleRulePack(req: HttpReq, sub: String?): HttpResp {
        return when (sub) {
            "export" -> if (req.method == "GET") {
                val json = RulePackCodec.exportJson(
                    packName = req.queryParams["name"] ?: "Kairo Export",
                    matchReplace = repository.matchReplaceRules.first(),
                    workflows = repository.workflowRules.first(),
                    scopes = repository.scopeRules.first(),
                    filters = repository.savedFilters.first()
                )
                HttpResp(200, "OK", json)
            } else jsonError(405, "Método não permitido")

            "import" -> if (req.method == "POST") {
                val parsed = RulePackCodec.importJson(req.body)
                parsed.fold(
                    onSuccess = { pack ->
                        repository.importRulePack(pack)
                        jsonOk(
                            JSONObject()
                                .put("ok", true)
                                .put("name", pack.name)
                                .put("matchReplace", pack.matchReplaceRules.size)
                                .put("workflows", pack.workflowRules.size)
                                .put("scopes", pack.scopeRules.size)
                                .put("filters", pack.savedFilters.size)
                        )
                    },
                    onFailure = { err -> jsonError(400, err.message ?: "Pacote inválido") }
                )
            } else jsonError(405, "Método não permitido")

            else -> jsonError(404, "Endpoint rulepack desconhecido")
        }
    }

    private suspend fun handleWebSockets(req: HttpReq, sub: String?, sub2: String?): HttpResp {
        if (sub != "sessions" || req.method != "GET") return jsonError(404, "Endpoint WS desconhecido")
        return if (sub2 == null) {
            val arr = JSONArray()
            repository.webSocketSessions.first().forEach { arr.put(BridgeJsonMapper.wsSessionToJson(it)) }
            jsonOk(JSONObject().put("sessions", arr))
        } else {
            val id = sub2.toLongOrNull() ?: return jsonError(400, "ID inválido")
            val arr = JSONArray()
            repository.observeWebSocketMessages(id).first().forEach { arr.put(BridgeJsonMapper.wsMessageToJson(it)) }
            jsonOk(JSONObject().put("messages", arr))
        }
    }

    private fun readHttpRequest(input: BufferedInputStream): HttpReq? {
        val headerBuf = ByteArrayOutputStream()
        var matched = 0
        while (headerBuf.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            headerBuf.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        if (matched != 4) throw IllegalArgumentException("Cabeçalhos excedem o limite")

        val headerText = headerBuf.toString(Charsets.ISO_8859_1.name())
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty() || lines.size > MAX_HEADER_LINES) {
            throw IllegalArgumentException("Requisição HTTP inválida")
        }

        val reqLine = lines[0].split(" ")
        if (reqLine.size < 2) return null
        val method = reqLine[0].uppercase()
        val rawTarget = reqLine[1]
        val path = rawTarget.substringBefore("?")
        val queryStr = if (rawTarget.contains("?")) rawTarget.substringAfter("?") else ""
        val queryParams = parseQuery(queryStr)

        val headers = mutableMapOf<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val colon = line.indexOf(":")
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
        }

        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        if (contentLength < 0 || contentLength > MAX_REQUEST_BODY_BYTES) {
            throw IllegalArgumentException("Corpo excede o limite de 2 MB")
        }

        val bodyBytes = ByteArray(contentLength)
        var readTotal = 0
        while (readTotal < contentLength) {
            val n = input.read(bodyBytes, readTotal, contentLength - readTotal)
            if (n == -1) break
            readTotal += n
        }
        val body = String(bodyBytes, 0, readTotal, Charsets.UTF_8)

        return HttpReq(method, path, queryParams, headers, body)
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&")
            .mapNotNull { pair ->
                val idx = pair.indexOf("=")
                if (idx <= 0) null
                else {
                    val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault("")
                    val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
                    if (k.isBlank()) null else k to v
                }
            }
            .toMap()
    }

    private fun writeResponse(output: OutputStream, resp: HttpResp) {
        val bytes = resp.body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 ").append(resp.status).append(" ").append(resp.reason).append("\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.ISO_8859_1)
        output.write(header)
        output.write(bytes)
        output.flush()
    }

    private fun jsonOk(obj: JSONObject, code: Int = 200): HttpResp =
        HttpResp(code, if (code == 201) "Created" else "OK", obj.toString())

    private fun jsonError(code: Int, message: String): HttpResp = HttpResp(
        code,
        when (code) {
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            413 -> "Payload Too Large"
            else -> "Internal Server Error"
        },
        JSONObject().put("error", message).toString()
    )

    private companion object {
        const val SOCKET_TIMEOUT_MS = 10_000
        const val MAX_HEADER_BYTES = 16_384
        const val MAX_HEADER_LINES = 64
        const val MAX_REQUEST_BODY_BYTES = 2 * 1024 * 1024 // 2 MB
        const val MAX_IMPORT_BATCH = 100
    }
}
