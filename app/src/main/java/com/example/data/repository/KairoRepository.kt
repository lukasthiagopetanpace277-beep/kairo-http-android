package com.example.data.repository

import com.example.data.local.FindingEntity
import com.example.data.local.HttpEntryEntity
import com.example.data.local.KairoDao
import com.example.data.local.LocalAccountEntity
import com.example.data.local.MatchReplaceRuleEntity
import com.example.data.local.ReplayTabEntity
import com.example.data.local.SavedFilterEntity
import com.example.data.local.ScopeRuleEntity
import com.example.data.local.WebSocketMessageEntity
import com.example.data.local.WebSocketSessionEntity
import com.example.data.local.WorkflowRuleEntity
import com.example.data.network.CaidoInstanceService
import com.example.data.network.CompanionCheckResult
import com.example.data.network.HttpClientService
import com.example.data.network.HttpRequestSpec
import com.example.data.network.RemoteSyncStateResult
import com.example.data.network.WebSocketEventCallback
import com.example.data.network.WebSocketService
import com.example.data.preferences.AccountVaultCrypto
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.AppSettings
import com.example.data.preferences.PasswordHasher
import com.example.data.preferences.ThemeMode
import com.example.data.preferences.TokenVault
import com.example.data.preferences.UserSession
import com.example.domain.MatchReplaceEngine
import com.example.domain.ParsedRulePack
import com.example.domain.WorkflowEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.Locale

data class ReplayExecutionSummary(
    val entry: HttpEntryEntity,
    val matchReplaceApplied: Int,
    val workflowsTriggered: Int,
    val findingsCreated: Int
)

data class RemoteSyncSummary(
    val projectNames: List<String>,
    val requestsAdded: Int,
    val scopesAdded: Int,
    val warnings: List<String>
)

data class AccountProtectionReport(
    val totalAccounts: Int = 0,
    val protectedAccounts: Int = 0,
    val migratedAccounts: Int = 0,
    val sessionMigrated: Boolean = false,
    val integrityWarnings: Int = 0,
    val hardwareBacked: Boolean = false,
    val hardwareLabel: String = "Android Keystore",
    val encryptionSuite: String = "AES-256-GCM + HMAC-SHA256",
    val kdfLabel: String = "PBKDF2-SHA256 (310.000 iterações)",
    val lastCheckedAt: Long = 0L
)

class KairoRepository(
    private val dao: KairoDao,
    private val httpClient: HttpClientService,
    private val caidoInstanceService: CaidoInstanceService,
    private val webSocketService: WebSocketService,
    private val preferences: AppPreferences,
    private val tokenVault: TokenVault,
    private val accountVault: AccountVaultCrypto
) {
    val entries: Flow<List<HttpEntryEntity>> = dao.observeEntries()
    val replayTabs: Flow<List<ReplayTabEntity>> = dao.observeReplayTabs()
    val findings: Flow<List<FindingEntity>> = dao.observeFindings()
    val scopeRules: Flow<List<ScopeRuleEntity>> = dao.observeScopeRules()
    val savedFilters: Flow<List<SavedFilterEntity>> = dao.observeSavedFilters()
    val matchReplaceRules: Flow<List<MatchReplaceRuleEntity>> = dao.observeMatchReplaceRules()
    val workflowRules: Flow<List<WorkflowRuleEntity>> = dao.observeWorkflowRules()
    val webSocketSessions: Flow<List<WebSocketSessionEntity>> = dao.observeWebSocketSessions()
    val settings: Flow<AppSettings> = preferences.settings
    val userSession: Flow<UserSession?> = preferences.userSession

    private val emailRegex = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")

    fun observeWebSocketMessages(sessionId: Long): Flow<List<WebSocketMessageEntity>> =
        dao.observeWebSocketMessages(sessionId)

    suspend fun ensureInitialReplayTab() {
        if (dao.countReplayTabs() == 0) {
            dao.insertReplayTab(
                ReplayTabEntity(
                    name = "Aba 1",
                    method = "GET",
                    url = "",
                    headersText = "Accept: application/json\nUser-Agent: Kairo/1.0 (Android)",
                    body = "",
                    bodyType = "JSON",
                    followRedirects = true,
                    timeoutSeconds = 20
                )
            )
        }
    }

    suspend fun executeAndSaveRequest(spec: HttpRequestSpec): ReplayExecutionSummary {
        // 1. Apply enabled Match & Replace rules to outgoing Replay request
        val mrRules = dao.getEnabledMatchReplaceRules()
        val mrReqResult = MatchReplaceEngine.applyToRequest(spec, mrRules)

        // 2. Execute real HTTP/HTTPS request via OkHttp
        val rawResult = httpClient.execute(mrReqResult.spec)

        // 3. Apply enabled Match & Replace rules to response body preview
        val (replacedBody, respMrCount) = MatchReplaceEngine.applyToResponseBody(
            rawResult.responseBody,
            mrRules
        )
        val finalResult = rawResult.copy(responseBody = replacedBody)
        val newId = dao.insertEntry(finalResult)
        val persistedEntry = finalResult.copy(id = newId)

        // 4. Evaluate declarative Workflow rules
        val workflows = dao.getEnabledWorkflowRules()
        val outcome = WorkflowEngine.evaluate(persistedEntry, workflows)

        if (outcome.shouldStar) {
            dao.setEntryFavorite(newId, true)
        }
        if (outcome.appendedNote != persistedEntry.note) {
            dao.setEntryNote(newId, outcome.appendedNote)
        }
        outcome.newFindings.forEach { finding ->
            dao.insertFinding(finding.copy(requestEntryId = newId))
        }
        outcome.triggeredRuleIds.forEach { wfId ->
            dao.incrementWorkflowRunCount(wfId)
        }

        val updatedEntry = persistedEntry.copy(
            isFavorite = persistedEntry.isFavorite || outcome.shouldStar,
            note = outcome.appendedNote
        )
        return ReplayExecutionSummary(
            entry = updatedEntry,
            matchReplaceApplied = mrReqResult.appliedCount + respMrCount,
            workflowsTriggered = outcome.triggeredRuleIds.size,
            findingsCreated = outcome.newFindings.size
        )
    }

    suspend fun getEntryById(id: Long): HttpEntryEntity? = dao.getEntryById(id)

    suspend fun importHistoryEntry(entry: HttpEntryEntity): Long = dao.insertEntry(entry)

    suspend fun toggleFavorite(id: Long, favorite: Boolean) = dao.setEntryFavorite(id, favorite)

    suspend fun updateEntryNote(id: Long, note: String) = dao.setEntryNote(id, note)

    suspend fun deleteEntry(id: Long) = dao.deleteEntryById(id)

    suspend fun clearHistory() = dao.clearEntries()

    suspend fun createReplayTab(tab: ReplayTabEntity): Long = dao.insertReplayTab(tab)

    suspend fun updateReplayTab(tab: ReplayTabEntity) = dao.updateReplayTab(tab)

    suspend fun deleteReplayTab(id: Long) = dao.deleteReplayTabById(id)

    suspend fun saveFinding(finding: FindingEntity): Long = dao.insertFinding(finding)

    suspend fun updateFinding(finding: FindingEntity) = dao.updateFinding(finding)

    suspend fun deleteFinding(finding: FindingEntity) = dao.deleteFinding(finding)

    suspend fun saveScopeRule(rule: ScopeRuleEntity): Long = dao.insertScopeRule(rule)

    suspend fun updateScopeRule(rule: ScopeRuleEntity) = dao.updateScopeRule(rule)

    suspend fun deleteScopeRule(rule: ScopeRuleEntity) = dao.deleteScopeRule(rule)

    suspend fun saveFilter(name: String, query: String): Long =
        dao.insertSavedFilter(SavedFilterEntity(name = name.trim(), query = query.trim()))

    suspend fun deleteFilter(filter: SavedFilterEntity) = dao.deleteSavedFilter(filter)

    // --- Match & Replace ---
    suspend fun saveMatchReplaceRule(rule: MatchReplaceRuleEntity): Long =
        dao.insertMatchReplaceRule(rule)

    suspend fun updateMatchReplaceRule(rule: MatchReplaceRuleEntity) =
        dao.updateMatchReplaceRule(rule)

    suspend fun deleteMatchReplaceRule(rule: MatchReplaceRuleEntity) =
        dao.deleteMatchReplaceRule(rule)

    // --- Workflows ---
    suspend fun saveWorkflowRule(rule: WorkflowRuleEntity): Long =
        dao.insertWorkflowRule(rule)

    suspend fun updateWorkflowRule(rule: WorkflowRuleEntity) =
        dao.updateWorkflowRule(rule)

    suspend fun deleteWorkflowRule(rule: WorkflowRuleEntity) =
        dao.deleteWorkflowRule(rule)

    // --- Declarative Rule Packs ---
    suspend fun importRulePack(pack: ParsedRulePack) {
        pack.matchReplaceRules.forEach { dao.insertMatchReplaceRule(it) }
        pack.workflowRules.forEach { dao.insertWorkflowRule(it) }
        pack.scopeRules.forEach { dao.insertScopeRule(it) }
        pack.savedFilters.forEach { dao.insertSavedFilter(it) }
    }

    // --- WebSockets ---
    suspend fun createAndConnectWebSocket(
        url: String,
        headersText: String,
        callback: WebSocketEventCallback
    ): Result<Long> {
        val sessionId = dao.insertWebSocketSession(
            WebSocketSessionEntity(
                url = url.trim(),
                status = "CONNECTING",
                headersText = headersText.trim()
            )
        )
        val res = webSocketService.connect(sessionId, url, headersText, callback)
        if (res.isFailure) {
            val errMsg = res.exceptionOrNull()?.message ?: "Erro ao conectar"
            dao.updateWebSocketSessionStatus(sessionId, "ERROR", System.currentTimeMillis())
            appendWebSocketMessage(sessionId, "SYSTEM", errMsg, errMsg.toByteArray(Charsets.UTF_8).size)
            return Result.failure(res.exceptionOrNull() ?: IllegalStateException(errMsg))
        }
        return Result.success(sessionId)
    }

    suspend fun reconnectWebSocket(
        session: WebSocketSessionEntity,
        callback: WebSocketEventCallback
    ): Result<Unit> {
        dao.updateWebSocketSessionStatus(session.id, "CONNECTING", System.currentTimeMillis())
        val res = webSocketService.connect(session.id, session.url, session.headersText, callback)
        if (res.isFailure) {
            val errMsg = res.exceptionOrNull()?.message ?: "Erro ao reconectar"
            dao.updateWebSocketSessionStatus(session.id, "ERROR", System.currentTimeMillis())
            appendWebSocketMessage(session.id, "SYSTEM", errMsg, errMsg.toByteArray(Charsets.UTF_8).size)
        }
        return res
    }

    suspend fun sendWebSocketMessage(sessionId: Long, text: String): Boolean {
        val ok = webSocketService.send(sessionId, text)
        if (ok) {
            appendWebSocketMessage(sessionId, "SENT", text, text.toByteArray(Charsets.UTF_8).size)
        }
        return ok
    }

    fun disconnectWebSocket(sessionId: Long) {
        webSocketService.disconnect(sessionId)
    }

    fun disconnectAllWebSockets() {
        webSocketService.disconnectAll()
    }

    suspend fun updateWebSocketStatus(sessionId: Long, status: String) {
        dao.updateWebSocketSessionStatus(sessionId, status, System.currentTimeMillis())
    }

    suspend fun appendWebSocketMessage(sessionId: Long, direction: String, payload: String, sizeBytes: Int) {
        val now = System.currentTimeMillis()
        dao.insertWebSocketMessage(
            WebSocketMessageEntity(
                sessionId = sessionId,
                direction = direction,
                payload = payload,
                sizeBytes = sizeBytes,
                timestamp = now
            )
        )
        if (direction != "SYSTEM") {
            dao.incrementWebSocketMessageCount(sessionId, now)
        }
    }

    suspend fun deleteWebSocketSession(sessionId: Long) {
        webSocketService.disconnect(sessionId)
        dao.deleteMessagesForSession(sessionId)
        dao.deleteWebSocketSessionById(sessionId)
    }

    // --- Preferences & Remote Instance Sync ---
    suspend fun setThemeMode(mode: ThemeMode) = preferences.setThemeMode(mode)

    suspend fun setDefaultUserAgent(ua: String) = preferences.setDefaultUserAgent(ua)

    suspend fun setDefaultTimeout(seconds: Int) = preferences.setDefaultTimeoutSeconds(seconds)

    suspend fun setDefaultFollowRedirects(follow: Boolean) =
        preferences.setDefaultFollowRedirects(follow)

    suspend fun setCompanionUrl(url: String) = preferences.setCompanionInstanceUrl(url)

    suspend fun setBridgePort(port: Int) = preferences.setBridgePort(port)

    fun saveCompanionToken(token: String) = tokenVault.saveToken(token)

    fun hasCompanionToken(): Boolean = tokenVault.hasToken()

    fun clearCompanionToken() = tokenVault.clearToken()

    suspend fun testCompanionConnection(url: String, overrideToken: String?): CompanionCheckResult {
        val tokenToUse = if (!overrideToken.isNullOrBlank()) overrideToken else tokenVault.loadToken()
        return caidoInstanceService.testConnection(url, tokenToUse)
    }

    suspend fun syncRemoteWorkspace(
        url: String,
        overrideToken: String?,
        httpqlFilter: String
    ): Result<RemoteSyncSummary> {
        val tokenToUse = if (!overrideToken.isNullOrBlank()) overrideToken else tokenVault.loadToken()
        return when (val res = caidoInstanceService.syncWorkspace(url, tokenToUse, httpqlFilter)) {
            is RemoteSyncStateResult.Failed -> Result.failure(IllegalStateException(res.message))
            is RemoteSyncStateResult.Success -> {
                var addedReq = 0
                for (entry in res.data.requests) {
                    if (dao.countEntriesBySource(entry.source) == 0) {
                        dao.insertEntry(entry)
                        addedReq++
                    }
                }
                res.data.scopes.forEach { scope ->
                    dao.insertScopeRule(scope)
                }
                Result.success(
                    RemoteSyncSummary(
                        projectNames = res.data.projects.map { it.name },
                        requestsAdded = addedReq,
                        scopesAdded = res.data.scopes.size,
                        warnings = res.data.warnings
                    )
                )
            }
        }
    }

    // --- Local Account Authentication & Automatic Protection Detector ---
    suspend fun countLocalAccounts(): Int = withContext(Dispatchers.IO) {
        dao.countAccounts()
    }

    /**
     * Scans all accounts in the Room database (both legacy pre-encryption accounts and
     * newly created accounts). Any account lacking full AES-256-GCM field sealing, HMAC-SHA256
     * blind email indexing, Keystore-wrapped password hash, or valid integrity MAC is
     * automatically upgraded in place and its legacy plaintext columns are wiped.
     */
    suspend fun detectAndProtectAllAccounts(): AccountProtectionReport = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        tokenVault.clearLegacyGlobalBridgeToken()
        val sessionMigrated = runCatching { preferences.migrateLegacySessionIfNeeded() }.getOrDefault(false)
        val accounts = dao.getAllAccounts()
        val usedTokenHashes = mutableSetOf<String>()
        var protectedCount = 0
        var migratedCount = 0
        var warningCount = 0

        for (account in accounts) {
            val isLegacyVersion = account.cryptoVersion < AccountVaultCrypto.CURRENT_CRYPTO_VERSION
            val hasLegacyPlaintext = account.legacyEmail.isNotBlank() || account.legacyName.isNotBlank()
            val hasUnsealedEmailHash = account.emailHash.isBlank() || account.emailHash.startsWith("legacy_")
            val hasUnsealedName = !accountVault.isSealed(account.encryptedName)
            val hasUnsealedEmail = !accountVault.isSealed(account.encryptedEmail)
            val hasUnsealedPwdHash = !accountVault.isSealed(account.passwordHash)
            val hasUnsealedBridgeToken = !accountVault.isSealed(account.encryptedBridgeToken)
            val hasValidMac = accountVault.verifyAccountIntegrityMac(account)

            val existingOpenToken = if (!hasUnsealedBridgeToken && !hasUnsealedEmailHash) {
                accountVault.openBridgeToken(account.encryptedBridgeToken, account.emailHash)
            } else null
            val hasDuplicateOrUnreadableToken =
                hasUnsealedBridgeToken || existingOpenToken.isNullOrBlank() || !usedTokenHashes.add(existingOpenToken)

            val needsUpgrade = isLegacyVersion ||
                hasLegacyPlaintext ||
                hasUnsealedEmailHash ||
                hasUnsealedName ||
                hasUnsealedEmail ||
                hasUnsealedPwdHash ||
                hasDuplicateOrUnreadableToken ||
                !hasValidMac

            if (!needsUpgrade) {
                protectedCount++
                continue
            }

            // Can only safely auto-upgrade legacy rows or missing-seal rows; do not blindly
            // re-sign an already v3 row that has a tampered MAC and no missing protection layers.
            if (!isLegacyVersion && !hasLegacyPlaintext && !hasUnsealedEmailHash &&
                !hasUnsealedName && !hasUnsealedEmail && !hasUnsealedPwdHash &&
                !hasUnsealedBridgeToken && !hasValidMac
            ) {
                warningCount++
                continue
            }

            val upgradeResult = runCatching {
                val resolvedEmailPlain = when {
                    account.legacyEmail.isNotBlank() -> account.legacyEmail.trim().lowercase(Locale.ROOT)
                    !hasUnsealedEmail -> accountVault.openEmail(account.encryptedEmail, account.emailHash)
                    else -> null
                } ?: return@runCatching false

                val newEmailHash = accountVault.computeEmailHash(resolvedEmailPlain)

                val resolvedNamePlain = when {
                    account.legacyName.isNotBlank() -> account.legacyName.trim()
                    !hasUnsealedName -> accountVault.openName(account.encryptedName, account.emailHash)
                        ?: accountVault.openName(account.encryptedName, newEmailHash)
                    else -> null
                } ?: ""

                val rawPwdHash = accountVault.unwrapPasswordHash(account.passwordHash, account.emailHash)
                    ?: accountVault.unwrapPasswordHash(account.passwordHash, newEmailHash)
                    ?: return@runCatching false

                // Account protection encryption comes FIRST, then bind a unique sealed bridge token
                val sealedName = accountVault.sealName(resolvedNamePlain, newEmailHash)
                val sealedEmail = accountVault.sealEmail(resolvedEmailPlain, newEmailHash)
                val wrappedPwd = accountVault.wrapPasswordHash(rawPwdHash, newEmailHash)

                val plainToken = if (!hasDuplicateOrUnreadableToken && !existingOpenToken.isNullOrBlank()) {
                    existingOpenToken
                } else {
                    var candidate = accountVault.generateBridgeToken()
                    while (!usedTokenHashes.add(candidate)) {
                        candidate = accountVault.generateBridgeToken()
                    }
                    candidate
                }
                val sealedBridgeToken = accountVault.sealBridgeToken(plainToken, newEmailHash)

                val upgraded = account.copy(
                    emailHash = newEmailHash,
                    encryptedName = sealedName,
                    encryptedEmail = sealedEmail,
                    encryptedBridgeToken = sealedBridgeToken,
                    legacyName = "",
                    legacyEmail = "",
                    passwordHash = wrappedPwd,
                    cryptoVersion = AccountVaultCrypto.CURRENT_CRYPTO_VERSION,
                    protectedAt = if (account.protectedAt > 0L) account.protectedAt else now
                )
                val mac = accountVault.computeAccountIntegrityMac(upgraded)
                dao.updateAccount(upgraded.copy(integrityMac = mac))
                true
            }

            if (upgradeResult.getOrDefault(false)) {
                migratedCount++
                protectedCount++
            } else {
                warningCount++
            }
        }

        val meta = accountVault.getProtectionMetadata()
        AccountProtectionReport(
            totalAccounts = accounts.size,
            protectedAccounts = protectedCount,
            migratedAccounts = migratedCount,
            sessionMigrated = sessionMigrated,
            integrityWarnings = warningCount,
            hardwareBacked = meta.hardwareBacked,
            hardwareLabel = meta.levelLabel,
            lastCheckedAt = now
        )
    }

    suspend fun registerLocalAccount(
        name: String,
        email: String,
        password: String
    ): Result<UserSession> = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        if (cleanName.length < 2) {
            return@withContext Result.failure(IllegalArgumentException("Informe seu nome (mínimo 2 caracteres)."))
        }
        if (!emailRegex.matches(cleanEmail)) {
            return@withContext Result.failure(IllegalArgumentException("Informe um e-mail válido."))
        }
        if (password.length < 6) {
            return@withContext Result.failure(IllegalArgumentException("A senha deve ter pelo menos 6 caracteres."))
        }
        if (password.length > 128) {
            return@withContext Result.failure(IllegalArgumentException("A senha deve ter no máximo 128 caracteres."))
        }

        // Ensure any pre-existing accounts have blind email indexes before duplicate check
        detectAndProtectAllAccounts()

        val emailHash = accountVault.computeEmailHash(cleanEmail)
        if (dao.getAccountByEmailHash(emailHash) != null) {
            return@withContext Result.failure(IllegalStateException("Já existe uma conta cadastrada com este e-mail."))
        }

        // 1. Account protection encryption comes FIRST
        val hashed = PasswordHasher.hash(password, PasswordHasher.CURRENT_ITERATIONS)
        val sealedName = accountVault.sealName(cleanName, emailHash)
        val sealedEmail = accountVault.sealEmail(cleanEmail, emailHash)
        val wrappedPwdHash = accountVault.wrapPasswordHash(hashed.hashBase64, emailHash)

        // 2. Generate and seal a unique per-account bridge token for MCP & Firefox
        val existingTokens = dao.getAllAccounts().mapNotNull { acc ->
            if (accountVault.isSealed(acc.encryptedBridgeToken) && acc.emailHash.isNotBlank()) {
                accountVault.openBridgeToken(acc.encryptedBridgeToken, acc.emailHash)
            } else null
        }.toSet()
        var uniqueToken = accountVault.generateBridgeToken()
        while (uniqueToken in existingTokens) {
            uniqueToken = accountVault.generateBridgeToken()
        }
        val sealedBridgeToken = accountVault.sealBridgeToken(uniqueToken, emailHash)
        val now = System.currentTimeMillis()

        val draft = LocalAccountEntity(
            emailHash = emailHash,
            encryptedName = sealedName,
            encryptedEmail = sealedEmail,
            encryptedBridgeToken = sealedBridgeToken,
            legacyName = "",
            legacyEmail = "",
            passwordHash = wrappedPwdHash,
            passwordSalt = hashed.saltBase64,
            kdfIterations = hashed.iterations,
            cryptoVersion = AccountVaultCrypto.CURRENT_CRYPTO_VERSION,
            integrityMac = "",
            protectedAt = now,
            createdAt = now
        )

        val inserted = runCatching {
            val newId = dao.insertAccount(draft)
            val withId = draft.copy(id = newId)
            val mac = accountVault.computeAccountIntegrityMac(withId)
            dao.updateAccount(withId.copy(integrityMac = mac))
            newId
        }
        if (inserted.isFailure) {
            return@withContext Result.failure(IllegalStateException("Já existe uma conta cadastrada com este e-mail."))
        }
        preferences.setUserSession(cleanName, cleanEmail)
        Result.success(UserSession(name = cleanName, email = cleanEmail))
    }

    suspend fun getActiveBridgeToken(email: String): String? = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        if (cleanEmail.isBlank()) return@withContext null
        val emailHash = accountVault.computeEmailHash(cleanEmail)
        val account = dao.getAccountByEmailHash(emailHash) ?: return@withContext null
        if (!accountVault.verifyAccountIntegrityMac(account)) return@withContext null
        if (!accountVault.isSealed(account.encryptedBridgeToken)) return@withContext null
        accountVault.openBridgeToken(account.encryptedBridgeToken, emailHash)
    }

    suspend fun rotateAccountBridgeToken(email: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        if (cleanEmail.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Nenhuma conta ativa."))
        }
        val emailHash = accountVault.computeEmailHash(cleanEmail)
        val account = dao.getAccountByEmailHash(emailHash)
            ?: return@withContext Result.failure(IllegalStateException("Conta não encontrada."))
        if (!accountVault.verifyAccountIntegrityMac(account)) {
            return@withContext Result.failure(IllegalStateException("Falha ao verificar a integridade da conta."))
        }
        val otherTokens = dao.getAllAccounts()
            .filter { it.id != account.id }
            .mapNotNull { acc ->
                if (accountVault.isSealed(acc.encryptedBridgeToken) && acc.emailHash.isNotBlank()) {
                    accountVault.openBridgeToken(acc.encryptedBridgeToken, acc.emailHash)
                } else null
            }.toSet()
        var newToken = accountVault.generateBridgeToken()
        while (newToken in otherTokens) {
            newToken = accountVault.generateBridgeToken()
        }
        val sealedToken = accountVault.sealBridgeToken(newToken, emailHash)
        val updated = account.copy(
            encryptedBridgeToken = sealedToken,
            cryptoVersion = AccountVaultCrypto.CURRENT_CRYPTO_VERSION,
            protectedAt = System.currentTimeMillis()
        )
        val mac = accountVault.computeAccountIntegrityMac(updated)
        dao.updateAccount(updated.copy(integrityMac = mac))
        Result.success(newToken)
    }

    suspend fun loginLocalAccount(
        email: String,
        password: String
    ): Result<UserSession> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        if (cleanEmail.isBlank() || password.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Preencha e-mail e senha."))
        }

        // Automatically detect and upgrade any legacy accounts before lookup
        detectAndProtectAllAccounts()

        val emailHash = accountVault.computeEmailHash(cleanEmail)
        val account = dao.getAccountByEmailHash(emailHash)
            ?: return@withContext Result.failure(IllegalStateException("E-mail ou senha inválidos."))

        if (!accountVault.verifyAccountIntegrityMac(account)) {
            return@withContext Result.failure(
                IllegalStateException("Não foi possível verificar a integridade criptográfica desta conta.")
            )
        }

        val rawStoredHash = accountVault.unwrapPasswordHash(account.passwordHash, emailHash)
            ?: return@withContext Result.failure(IllegalStateException("E-mail ou senha inválidos."))

        val valid = PasswordHasher.verify(
            password = password,
            expectedHashBase64 = rawStoredHash,
            saltBase64 = account.passwordSalt,
            iterations = account.kdfIterations
        )
        if (!valid) {
            return@withContext Result.failure(IllegalStateException("E-mail ou senha inválidos."))
        }

        // Transparently upgrade legacy 120k PBKDF2 hashes to 310k iterations on login
        if (account.kdfIterations < PasswordHasher.CURRENT_ITERATIONS) {
            val strongerHash = PasswordHasher.hash(password, PasswordHasher.CURRENT_ITERATIONS)
            val reWrappedPwd = accountVault.wrapPasswordHash(strongerHash.hashBase64, emailHash)
            val upgraded = account.copy(
                passwordHash = reWrappedPwd,
                passwordSalt = strongerHash.saltBase64,
                kdfIterations = strongerHash.iterations,
                cryptoVersion = AccountVaultCrypto.CURRENT_CRYPTO_VERSION,
                protectedAt = System.currentTimeMillis()
            )
            val newMac = accountVault.computeAccountIntegrityMac(upgraded)
            dao.updateAccount(upgraded.copy(integrityMac = newMac))
        }

        val resolvedName = accountVault.openName(account.encryptedName, emailHash).orEmpty()
        val resolvedEmail = accountVault.openEmail(account.encryptedEmail, emailHash) ?: cleanEmail

        preferences.setUserSession(resolvedName, resolvedEmail)
        Result.success(UserSession(name = resolvedName, email = resolvedEmail))
    }

    suspend fun logout() {
        preferences.clearUserSession()
    }
}
