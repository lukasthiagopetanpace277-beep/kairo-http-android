package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "http_entries")
data class HttpEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val method: String,
    val url: String,
    val scheme: String,
    val host: String,
    val port: Int,
    val path: String,
    val query: String = "",
    val requestHeaders: String = "",
    val requestBody: String = "",
    val statusCode: Int = 0,
    val statusMessage: String = "",
    val responseHeaders: String = "",
    val responseBody: String = "",
    val contentType: String = "",
    val durationMs: Long = 0,
    val responseSizeBytes: Long = 0,
    val protocol: String = "HTTP/1.1",
    val isFavorite: Boolean = false,
    val note: String = "",
    val source: String = "REPLAY",
    val errorMessage: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "replay_tabs")
data class ReplayTabEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val method: String = "GET",
    val url: String = "",
    val headersText: String = "Accept: application/json\nUser-Agent: Kairo/1.0",
    val body: String = "",
    val bodyType: String = "JSON",
    val followRedirects: Boolean = true,
    val timeoutSeconds: Int = 20,
    val lastEntryId: Long? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "findings")
data class FindingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val severity: String = "INFO", // INFO, LOW, MEDIUM, HIGH, CRITICAL
    val category: String = "API",
    val status: String = "OPEN", // OPEN, VERIFIED, RESOLVED
    val host: String = "",
    val path: String = "",
    val requestEntryId: Long? = null,
    val description: String = "",
    val remediation: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "scope_rules")
data class ScopeRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val pattern: String,
    val isInScope: Boolean = true,
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_filters")
data class SavedFilterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val query: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "match_replace_rules")
data class MatchReplaceRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val target: String = "REQ_HEADER", // REQ_URL, REQ_HEADER, REQ_BODY, RESP_BODY
    val matchPattern: String,
    val replacement: String,
    val isRegex: Boolean = false,
    val isEnabled: Boolean = true,
    val priority: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "workflow_rules")
data class WorkflowRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val conditionType: String = "STATUS_GTE", // ALL, STATUS_GTE, STATUS_EQ, HOST_CONTAINS, PATH_CONTAINS, BODY_CONTAINS, HEADER_MISSING
    val conditionValue: String = "400",
    val actionType: String = "ADD_NOTE", // STAR, ADD_NOTE, CREATE_FINDING
    val actionValue: String = "",
    val findingSeverity: String = "INFO", // INFO, LOW, MEDIUM, HIGH, CRITICAL
    val isEnabled: Boolean = true,
    val runCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ws_sessions")
data class WebSocketSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val status: String = "DISCONNECTED", // CONNECTED, DISCONNECTED, ERROR
    val headersText: String = "",
    val messageCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val lastActivityAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ws_messages")
data class WebSocketMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val direction: String, // SENT, RECEIVED, SYSTEM
    val payload: String,
    val sizeBytes: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "local_accounts",
    indices = [androidx.room.Index(value = ["emailHash"], unique = true)]
)
data class LocalAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val emailHash: String,
    val encryptedName: String,
    val encryptedEmail: String,
    val encryptedBridgeToken: String = "",
    val legacyName: String = "",
    val legacyEmail: String = "",
    val passwordHash: String,
    val passwordSalt: String,
    val kdfIterations: Int = 310_000,
    val cryptoVersion: Int = 3,
    val integrityMac: String = "",
    val protectedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)


