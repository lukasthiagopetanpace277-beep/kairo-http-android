package com.example.data.bridge

import com.example.data.local.FindingEntity
import com.example.data.local.HttpEntryEntity
import com.example.data.local.MatchReplaceRuleEntity
import com.example.data.local.ReplayTabEntity
import com.example.data.local.SavedFilterEntity
import com.example.data.local.ScopeRuleEntity
import com.example.data.local.WebSocketMessageEntity
import com.example.data.local.WebSocketSessionEntity
import com.example.data.local.WorkflowRuleEntity
import com.example.domain.SitemapNode
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

object BridgeJsonMapper {

    fun entryToJson(e: HttpEntryEntity): JSONObject = JSONObject()
        .put("id", e.id)
        .put("method", e.method)
        .put("url", e.url)
        .put("scheme", e.scheme)
        .put("host", e.host)
        .put("port", e.port)
        .put("path", e.path)
        .put("query", e.query)
        .put("requestHeaders", e.requestHeaders)
        .put("requestBody", e.requestBody)
        .put("statusCode", e.statusCode)
        .put("statusMessage", e.statusMessage)
        .put("responseHeaders", e.responseHeaders)
        .put("responseBody", e.responseBody)
        .put("contentType", e.contentType)
        .put("durationMs", e.durationMs)
        .put("responseSizeBytes", e.responseSizeBytes)
        .put("protocol", e.protocol)
        .put("isFavorite", e.isFavorite)
        .put("note", e.note)
        .put("source", e.source)
        .put("errorMessage", e.errorMessage ?: JSONObject.NULL)
        .put("timestamp", e.timestamp)

    fun parseImportedEntry(obj: JSONObject, defaultSource: String): HttpEntryEntity? {
        val rawUrl = obj.optString("url").trim()
        val parsed = rawUrl.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" && parsed.scheme != "https") return null

        val allowedMethods = setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS")
        val method = obj.optString("method", "GET").uppercase().let {
            if (it in allowedMethods) it else "GET"
        }

        val reqBody = obj.optString("requestBody", "").take(MAX_BODY_CHARS)
        val respBody = obj.optString("responseBody", "").take(MAX_BODY_CHARS)
        val source = obj.optString("source", defaultSource).ifBlank { defaultSource }.take(64)

        return HttpEntryEntity(
            method = method,
            url = parsed.toString(),
            scheme = obj.optString("scheme", parsed.scheme).ifBlank { parsed.scheme }.take(16),
            host = obj.optString("host", parsed.host).ifBlank { parsed.host }.take(255),
            port = obj.optInt("port", parsed.port).let { if (it in 1..65535) it else parsed.port },
            path = obj.optString("path", parsed.encodedPath.ifBlank { "/" }).ifBlank { "/" }.take(2048),
            query = obj.optString("query", parsed.encodedQuery ?: "").take(2048),
            requestHeaders = obj.optString("requestHeaders", "").take(MAX_HEADERS_CHARS),
            requestBody = reqBody,
            statusCode = obj.optInt("statusCode", 0).coerceIn(0, 599),
            statusMessage = obj.optString("statusMessage", "").take(128),
            responseHeaders = obj.optString("responseHeaders", "").take(MAX_HEADERS_CHARS),
            responseBody = respBody,
            contentType = obj.optString("contentType", "").take(255),
            durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
            responseSizeBytes = obj.optLong("responseSizeBytes", respBody.toByteArray(Charsets.UTF_8).size.toLong()).coerceAtLeast(0L),
            protocol = obj.optString("protocol", "HTTP/1.1").take(32),
            source = source,
            timestamp = obj.optLong("timestamp", System.currentTimeMillis()).takeIf { it > 0L } ?: System.currentTimeMillis()
        )
    }

    fun sitemapNodeToJson(n: SitemapNode): JSONObject {
        val methods = JSONArray()
        n.methods.forEach { methods.put(it) }
        val children = JSONArray()
        n.children.forEach { children.put(sitemapNodeToJson(it)) }
        return JSONObject()
            .put("id", n.id)
            .put("label", n.label)
            .put("fullPath", n.fullPath)
            .put("host", n.host)
            .put("isHost", n.isHost)
            .put("methods", methods)
            .put("latestStatus", n.latestStatus)
            .put("entryCount", n.entryCount)
            .put("children", children)
    }

    fun replayTabToJson(t: ReplayTabEntity): JSONObject = JSONObject()
        .put("id", t.id)
        .put("name", t.name)
        .put("method", t.method)
        .put("url", t.url)
        .put("headersText", t.headersText)
        .put("body", t.body)
        .put("bodyType", t.bodyType)
        .put("followRedirects", t.followRedirects)
        .put("timeoutSeconds", t.timeoutSeconds)
        .put("lastEntryId", t.lastEntryId ?: JSONObject.NULL)
        .put("updatedAt", t.updatedAt)

    fun findingToJson(f: FindingEntity): JSONObject = JSONObject()
        .put("id", f.id)
        .put("title", f.title)
        .put("severity", f.severity)
        .put("category", f.category)
        .put("status", f.status)
        .put("host", f.host)
        .put("path", f.path)
        .put("requestEntryId", f.requestEntryId ?: JSONObject.NULL)
        .put("description", f.description)
        .put("remediation", f.remediation)
        .put("createdAt", f.createdAt)

    fun scopeToJson(s: ScopeRuleEntity): JSONObject = JSONObject()
        .put("id", s.id)
        .put("name", s.name)
        .put("pattern", s.pattern)
        .put("isInScope", s.isInScope)
        .put("isEnabled", s.isEnabled)
        .put("createdAt", s.createdAt)

    fun filterToJson(f: SavedFilterEntity): JSONObject = JSONObject()
        .put("id", f.id)
        .put("name", f.name)
        .put("query", f.query)
        .put("createdAt", f.createdAt)

    fun mrToJson(r: MatchReplaceRuleEntity): JSONObject = JSONObject()
        .put("id", r.id)
        .put("name", r.name)
        .put("target", r.target)
        .put("matchPattern", r.matchPattern)
        .put("replacement", r.replacement)
        .put("isRegex", r.isRegex)
        .put("isEnabled", r.isEnabled)
        .put("priority", r.priority)

    fun workflowToJson(w: WorkflowRuleEntity): JSONObject = JSONObject()
        .put("id", w.id)
        .put("name", w.name)
        .put("conditionType", w.conditionType)
        .put("conditionValue", w.conditionValue)
        .put("actionType", w.actionType)
        .put("actionValue", w.actionValue)
        .put("findingSeverity", w.findingSeverity)
        .put("isEnabled", w.isEnabled)
        .put("runCount", w.runCount)

    fun wsSessionToJson(s: WebSocketSessionEntity): JSONObject = JSONObject()
        .put("id", s.id)
        .put("url", s.url)
        .put("status", s.status)
        .put("messageCount", s.messageCount)
        .put("lastActivityAt", s.lastActivityAt)

    fun wsMessageToJson(m: WebSocketMessageEntity): JSONObject = JSONObject()
        .put("id", m.id)
        .put("sessionId", m.sessionId)
        .put("direction", m.direction)
        .put("payload", m.payload)
        .put("sizeBytes", m.sizeBytes)
        .put("timestamp", m.timestamp)

    private const val MAX_BODY_CHARS = 262_144 // 256 KB
    private const val MAX_HEADERS_CHARS = 32_768 // 32 KB
}
