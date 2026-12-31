package com.example.data.network

import com.example.data.local.HttpEntryEntity
import com.example.data.local.ScopeRuleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class CompanionCheckResult {
    data class Connected(val latencyMs: Long, val runtimeVersion: String) : CompanionCheckResult()
    data class Failed(val message: String) : CompanionCheckResult()
}

data class RemoteProject(
    val id: String,
    val name: String,
    val createdAt: String
)

data class RemoteSyncResult(
    val projects: List<RemoteProject>,
    val requests: List<HttpEntryEntity>,
    val scopes: List<ScopeRuleEntity>,
    val warnings: List<String> = emptyList()
)

sealed class RemoteSyncStateResult {
    data class Success(val data: RemoteSyncResult) : RemoteSyncStateResult()
    data class Failed(val message: String) : RemoteSyncStateResult()
}

/**
 * Real HTTPS GraphQL client for connecting to and syncing data from a user's authorized Caido instance.
 */
class CaidoInstanceService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun testConnection(baseUrl: String, token: String?): CompanionCheckResult =
        withContext(Dispatchers.IO) {
            val graphqlUrl = validateHttpsGraphqlUrl(baseUrl)
                ?: return@withContext CompanionCheckResult.Failed(
                    "Informe uma URL HTTPS válida para proteger o token de acesso."
                )

            val start = System.nanoTime()
            val response = executeGraphql(
                graphqlUrl = graphqlUrl,
                token = token,
                query = "query { runtime { version } }"
            )
            val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)

            response.fold(
                onSuccess = { json ->
                    val version = json.optJSONObject("data")
                        ?.optJSONObject("runtime")
                        ?.optString("version")
                        .orEmpty()
                        .ifBlank { "online" }
                    CompanionCheckResult.Connected(elapsedMs, version)
                },
                onFailure = { err ->
                    CompanionCheckResult.Failed(err.message ?: "Não foi possível conectar ao servidor.")
                }
            )
        }

    suspend fun syncWorkspace(
        baseUrl: String,
        token: String?,
        httpqlFilter: String = "",
        maxRequests: Int = 50
    ): RemoteSyncStateResult = withContext(Dispatchers.IO) {
        val graphqlUrl = validateHttpsGraphqlUrl(baseUrl)
            ?: return@withContext RemoteSyncStateResult.Failed(
                "Use uma URL HTTPS válida para sincronizar com sua instância Caido."
            )

        val warnings = mutableListOf<String>()

        // 1. Projects
        val projects = mutableListOf<RemoteProject>()
        val projectsResp = executeGraphql(
            graphqlUrl = graphqlUrl,
            token = token,
            query = "query GetProjects { projects { id name createdAt } }"
        )
        projectsResp.onSuccess { json ->
            val arr = json.optJSONObject("data")?.optJSONArray("projects")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    projects.add(
                        RemoteProject(
                            id = o.optString("id"),
                            name = o.optString("name", "Projeto ${i + 1}"),
                            createdAt = o.optString("createdAt", "")
                        )
                    )
                }
            }
        }.onFailure { err ->
            warnings.add("Projetos: ${err.message}")
        }

        // 2. Requests (HTTP History)
        val variables = JSONObject().put("first", maxRequests.coerceIn(1, 200))
        if (httpqlFilter.isNotBlank()) {
            variables.put("filter", httpqlFilter.trim())
        }
        val reqQuery = """
            query ListRequests(${'$'}first: Int, ${'$'}filter: String) {
              requests(first: ${'$'}first, filter: ${'$'}filter) {
                edges {
                  node {
                    id
                    request {
                      method
                      host
                      path
                      query
                    }
                    response {
                      statusCode
                      roundtrip
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val syncedEntries = mutableListOf<HttpEntryEntity>()
        val reqResp = executeGraphql(graphqlUrl, token, reqQuery, variables)
        reqResp.onSuccess { json ->
            val edges = json.optJSONObject("data")
                ?.optJSONObject("requests")
                ?.optJSONArray("edges")
                ?: JSONArray()
            for (i in 0 until edges.length()) {
                val node = edges.optJSONObject(i)?.optJSONObject("node") ?: continue
                val remoteId = node.optString("id").ifBlank { "$i" }
                val reqObj = node.optJSONObject("request") ?: continue
                val respObj = node.optJSONObject("response")
                val method = reqObj.optString("method", "GET")
                val host = reqObj.optString("host", "")
                val path = reqObj.optString("path", "/")
                val query = reqObj.optString("query", "")
                val url = "https://$host$path" + if (query.isNotBlank()) "?$query" else ""

                syncedEntries.add(
                    HttpEntryEntity(
                        method = method,
                        url = url,
                        scheme = "https",
                        host = host,
                        port = 443,
                        path = path,
                        query = query,
                        statusCode = respObj?.optInt("statusCode", 0) ?: 0,
                        statusMessage = if ((respObj?.optInt("statusCode", 0) ?: 0) > 0) "Synced" else "",
                        durationMs = respObj?.optLong("roundtrip", 0L) ?: 0L,
                        source = "REMOTE:$remoteId"
                    )
                )
            }
        }.onFailure { err ->
            // If primary query fails completely with auth or network error, surface directly
            if (projects.isEmpty() && warnings.isNotEmpty()) {
                return@withContext RemoteSyncStateResult.Failed(err.message ?: "Falha na sincronização GraphQL.")
            }
            warnings.add("Requisições: ${err.message}")
        }

        // 3. Scopes (best-effort; Caido schema versions may vary)
        val syncedScopes = mutableListOf<ScopeRuleEntity>()
        val scopeResp = executeGraphql(
            graphqlUrl = graphqlUrl,
            token = token,
            query = "query ListScopes { scopes { id name allowlist denylist } }"
        )
        scopeResp.onSuccess { json ->
            val arr = json.optJSONObject("data")?.optJSONArray("scopes")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val scopeName = o.optString("name", "Escopo ${i + 1}")
                    o.optJSONArray("allowlist")?.let { allow ->
                        for (j in 0 until allow.length()) {
                            val pat = allow.optString(j)
                            if (pat.isNotBlank()) {
                                syncedScopes.add(ScopeRuleEntity(name = "$scopeName (in)", pattern = pat, isInScope = true))
                            }
                        }
                    }
                    o.optJSONArray("denylist")?.let { deny ->
                        for (j in 0 until deny.length()) {
                            val pat = deny.optString(j)
                            if (pat.isNotBlank()) {
                                syncedScopes.add(ScopeRuleEntity(name = "$scopeName (out)", pattern = pat, isInScope = false))
                            }
                        }
                    }
                }
            }
        }.onFailure { err ->
            warnings.add("Escopos: ${err.message}")
        }

        if (projects.isEmpty() && syncedEntries.isEmpty() && syncedScopes.isEmpty() && warnings.size >= 3) {
            return@withContext RemoteSyncStateResult.Failed(warnings.joinToString("\n"))
        }

        RemoteSyncStateResult.Success(
            RemoteSyncResult(
                projects = projects,
                requests = syncedEntries,
                scopes = syncedScopes,
                warnings = warnings
            )
        )
    }

    private fun validateHttpsGraphqlUrl(baseUrl: String): String? {
        val cleaned = baseUrl.trim().trimEnd('/')
        val parsed = cleaned.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "https") return null
        return if (cleaned.endsWith("/graphql")) cleaned else "$cleaned/graphql"
    }

    private fun executeGraphql(
        graphqlUrl: String,
        token: String?,
        query: String,
        variables: JSONObject? = null
    ): Result<JSONObject> = runCatching {
        val payload = JSONObject().put("query", query)
        if (variables != null) payload.put("variables", variables)

        val reqBuilder = Request.Builder()
            .url(graphqlUrl)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer ${token.trim()}")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} ${resp.message}")
            }
            val json = JSONObject(bodyStr)
            val errors = json.optJSONArray("errors")
            if (errors != null && errors.length() > 0 && json.optJSONObject("data") == null) {
                val msg = errors.optJSONObject(0)?.optString("message") ?: "Erro GraphQL"
                throw IllegalStateException(msg)
            }
            json
        }
    }
}
