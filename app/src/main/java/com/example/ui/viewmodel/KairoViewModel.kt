package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.bridge.LocalBridgeServer
import com.example.data.bridge.LocalBridgeState
import com.example.data.cloud.CloudAccountRepository
import com.example.data.cloud.CloudAuditLog
import com.example.data.cloud.CloudUserProfile
import com.example.data.cloud.FirebaseConfigStatus
import com.example.data.cloud.FirebaseRuntime
import com.example.data.local.FindingEntity
import com.example.data.local.HttpEntryEntity
import com.example.data.local.KairoDatabase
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
import com.example.data.network.WebSocketEventCallback
import com.example.data.network.WebSocketService
import com.example.data.preferences.AccountVaultCrypto
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.AppSettings
import com.example.data.preferences.ThemeMode
import com.example.data.preferences.TokenVault
import com.example.data.repository.AccountProtectionReport
import com.example.data.repository.KairoRepository
import com.example.data.repository.RemoteSyncSummary
import com.example.domain.CurlCodec
import com.example.domain.HttpqlParser
import com.example.domain.RulePackCodec
import com.example.domain.ScopeMatcher
import com.example.domain.SitemapBuilder
import com.example.domain.SitemapNode
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class KairoTab(val label: String) {
    HISTORY("Histórico"),
    REPLAY("Replay"),
    SITEMAP("Sitemap"),
    CONVERT("Converter"),
    MORE("Mais")
}

enum class HistoryQuickFilter(val label: String) {
    ALL("Todas"),
    IN_SCOPE("No escopo"),
    STARRED("Favoritas")
}

sealed class CompanionUiState {
    data object Idle : CompanionUiState()
    data object Checking : CompanionUiState()
    data class Result(val result: CompanionCheckResult) : CompanionUiState()
}

sealed class RemoteSyncUiState {
    data object Idle : RemoteSyncUiState()
    data object Syncing : RemoteSyncUiState()
    data class Success(val summary: RemoteSyncSummary) : RemoteSyncUiState()
    data class Error(val message: String) : RemoteSyncUiState()
}

sealed class CloudProfileUiState {
    data object Loading : CloudProfileUiState()
    data class Success(val profile: CloudUserProfile) : CloudProfileUiState()
    data class Error(val message: String) : CloudProfileUiState()
    data class Unavailable(val reason: String) : CloudProfileUiState()
}

data class HistoryUiState(
    val entries: List<HttpEntryEntity> = emptyList(),
    val totalCount: Int = 0,
    val query: String = "",
    val queryError: String? = null,
    val quickFilter: HistoryQuickFilter = HistoryQuickFilter.ALL,
    val savedFilters: List<SavedFilterEntity> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class KairoViewModel(
    appContext: Context,
    val cloudUserId: String,
    private val cloudAccountRepository: CloudAccountRepository
) : ViewModel() {

    private val repository: KairoRepository
    private val localBridgeServer: LocalBridgeServer

    private val _accountProtection = MutableStateFlow(AccountProtectionReport())
    val accountProtection: StateFlow<AccountProtectionReport> = _accountProtection.asStateFlow()

    private val _currentTab = MutableStateFlow(KairoTab.HISTORY)
    val currentTab: StateFlow<KairoTab> = _currentTab.asStateFlow()

    private val _httpqlQuery = MutableStateFlow("")
    private val _quickFilter = MutableStateFlow(HistoryQuickFilter.ALL)

    private val _selectedEntry = MutableStateFlow<HttpEntryEntity?>(null)
    val selectedEntry: StateFlow<HttpEntryEntity?> = _selectedEntry.asStateFlow()

    private val _activeReplayTabId = MutableStateFlow<Long?>(null)
    val activeReplayTabId: StateFlow<Long?> = _activeReplayTabId.asStateFlow()

    private val _activeWsSessionId = MutableStateFlow<Long?>(null)
    val activeWsSessionId: StateFlow<Long?> = _activeWsSessionId.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _companionState = MutableStateFlow<CompanionUiState>(CompanionUiState.Idle)
    val companionState: StateFlow<CompanionUiState> = _companionState.asStateFlow()

    private val _remoteSyncState = MutableStateFlow<RemoteSyncUiState>(RemoteSyncUiState.Idle)
    val remoteSyncState: StateFlow<RemoteSyncUiState> = _remoteSyncState.asStateFlow()

    private val _hasSavedToken: MutableStateFlow<Boolean>
    val hasSavedToken: StateFlow<Boolean>

    private val _bridgeToken = MutableStateFlow("")
    val bridgeToken: StateFlow<String> = _bridgeToken.asStateFlow()

    val localBridgeState: StateFlow<LocalBridgeState> by lazy { localBridgeServer.state }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private val _cloudSyncError = MutableStateFlow<String?>(null)
    private val _isCloudBusy = MutableStateFlow(false)
    val isCloudBusy: StateFlow<Boolean> = _isCloudBusy.asStateFlow()

    val isCloudMode: Boolean =
        cloudUserId.isNotBlank() &&
            cloudUserId != CloudAccountRepository.LOCAL_SCOPE_UID &&
            cloudAccountRepository.isCloudAvailable

    private val unavailableReason: String =
        (FirebaseRuntime.getStatus() as? FirebaseConfigStatus.Unavailable)?.reason
            ?: "Configuração do Firebase (app/google-services.json) ausente ou incompleta."

    init {
        val db = KairoDatabase.getInstance(appContext)
        val accountVault = AccountVaultCrypto(appContext)
        repository = KairoRepository(
            dao = db.kairoDao(),
            httpClient = HttpClientService(),
            caidoInstanceService = CaidoInstanceService(),
            webSocketService = WebSocketService(),
            preferences = AppPreferences(appContext, accountVault),
            tokenVault = TokenVault(appContext),
            accountVault = accountVault
        )
        _hasSavedToken = MutableStateFlow(repository.hasCompanionToken())
        hasSavedToken = _hasSavedToken.asStateFlow()

        localBridgeServer = LocalBridgeServer(
            repository = repository,
            tokenProvider = { _bridgeToken.value }
        )

        viewModelScope.launch {
            repository.ensureInitialReplayTab()
        }
        viewModelScope.launch {
            // Preserve and upgrade any legacy local Room accounts automatically
            val report = repository.detectAndProtectAllAccounts()
            _accountProtection.value = report
        }
        viewModelScope.launch {
            val tokenScope = if (isCloudMode) cloudUserId else CloudAccountRepository.LOCAL_SCOPE_UID
            val localPair = runCatching {
                cloudAccountRepository.getOrCreateSealedBridgeToken(tokenScope)
            }.getOrNull()
            if (localPair != null) {
                _bridgeToken.value = localPair.first
            }

            if (isCloudMode) {
                val result = cloudAccountRepository.ensureCloudProfileAndRecordSignIn()
                result.onSuccess { token ->
                    _bridgeToken.value = token
                    _cloudSyncError.value = null
                }.onFailure { err ->
                    _cloudSyncError.value = err.localizedMessage
                        ?: "Não foi possível sincronizar o perfil na nuvem."
                    emitMessage("Falha ao sincronizar conta na nuvem: ${err.localizedMessage ?: "verifique sua conexão"}")
                }
            }
        }
    }

    val cloudProfileState: StateFlow<CloudProfileUiState> = if (!isCloudMode) {
        MutableStateFlow(CloudProfileUiState.Unavailable(unavailableReason)).asStateFlow()
    } else {
        cloudAccountRepository
            .observeProfile(cloudUserId)
            .map<CloudUserProfile?, CloudProfileUiState> { profile ->
                if (profile != null) {
                    CloudProfileUiState.Success(profile)
                } else {
                    val err = _cloudSyncError.value
                    if (err != null) CloudProfileUiState.Error(err) else CloudProfileUiState.Loading
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(
                    CloudProfileUiState.Error(
                        firestoreError?.localizedMessage
                            ?: error.localizedMessage
                            ?: "Erro ao carregar perfil da nuvem."
                    )
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudProfileUiState.Loading)
    }

    val cloudAuditLogs: StateFlow<List<CloudAuditLog>> = if (!isCloudMode) {
        MutableStateFlow(emptyList<CloudAuditLog>()).asStateFlow()
    } else {
        cloudAccountRepository
            .observeAuditLogs(cloudUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    private val wsCallback = object : WebSocketEventCallback {
        override fun onOpened(sessionId: Long, responseCode: Int) {
            viewModelScope.launch {
                repository.updateWebSocketStatus(sessionId, "CONNECTED")
                repository.appendWebSocketMessage(sessionId, "SYSTEM", "Conectado (HTTP $responseCode)", 0)
            }
        }

        override fun onMessage(sessionId: Long, text: String, sizeBytes: Int) {
            viewModelScope.launch {
                repository.appendWebSocketMessage(sessionId, "RECEIVED", text, sizeBytes)
            }
        }

        override fun onClosed(sessionId: Long, code: Int, reason: String) {
            viewModelScope.launch {
                repository.updateWebSocketStatus(sessionId, "DISCONNECTED")
                val msg = if (reason.isNotBlank()) "Encerrado ($code): $reason" else "Conexão encerrada ($code)"
                repository.appendWebSocketMessage(sessionId, "SYSTEM", msg, 0)
            }
        }

        override fun onFailure(sessionId: Long, message: String) {
            viewModelScope.launch {
                repository.updateWebSocketStatus(sessionId, "ERROR")
                repository.appendWebSocketMessage(sessionId, "SYSTEM", "Erro: $message", 0)
            }
        }
    }

    val entries: StateFlow<List<HttpEntryEntity>> = repository.entries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scopeRules: StateFlow<List<ScopeRuleEntity>> = repository.scopeRules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val findings: StateFlow<List<FindingEntity>> = repository.findings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val replayTabs: StateFlow<List<ReplayTabEntity>> = repository.replayTabs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedFilters: StateFlow<List<SavedFilterEntity>> = repository.savedFilters
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val matchReplaceRules: StateFlow<List<MatchReplaceRuleEntity>> = repository.matchReplaceRules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val workflowRules: StateFlow<List<WorkflowRuleEntity>> = repository.workflowRules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val wsSessions: StateFlow<List<WebSocketSessionEntity>> = repository.webSocketSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeWsMessages: StateFlow<List<WebSocketMessageEntity>> = _activeWsSessionId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeWebSocketMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val historyUiState: StateFlow<HistoryUiState> = combine(
        repository.entries,
        repository.scopeRules,
        _httpqlQuery,
        _quickFilter,
        repository.savedFilters
    ) { allEntries, rules, query, quick, saved ->
        val parseResult = HttpqlParser.parse(query)
        val filtered = allEntries.filter { entry ->
            val quickOk = when (quick) {
                HistoryQuickFilter.ALL -> true
                HistoryQuickFilter.IN_SCOPE -> ScopeMatcher.isInScope(entry.host, rules)
                HistoryQuickFilter.STARRED -> entry.isFavorite
            }
            quickOk && (!parseResult.isValid || parseResult.matcher(entry))
        }
        HistoryUiState(
            entries = filtered,
            totalCount = allEntries.size,
            query = query,
            queryError = parseResult.error,
            quickFilter = quick,
            savedFilters = saved
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HistoryUiState())

    val sitemapNodes: StateFlow<List<SitemapNode>> = repository.entries
        .combine(_httpqlQuery) { allEntries, _ ->
            SitemapBuilder.build(allEntries)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectTab(tab: KairoTab) {
        _currentTab.value = tab
    }

    // --- Cloud Account & Vault Protection ---
    fun verifyAccountProtection(showFeedback: Boolean = true) {
        viewModelScope.launch {
            val report = repository.detectAndProtectAllAccounts()
            _accountProtection.value = report
            val tokenScope = if (isCloudMode) cloudUserId else CloudAccountRepository.LOCAL_SCOPE_UID
            runCatching { cloudAccountRepository.getOrCreateSealedBridgeToken(tokenScope) }
                .onSuccess { (plain, _) -> _bridgeToken.value = plain }
            if (showFeedback) {
                val msg = when {
                    report.integrityWarnings > 0 ->
                        "Verificação concluída: ${report.integrityWarnings} alerta(s) em contas legadas."
                    report.migratedAccounts > 0 ->
                        "${report.migratedAccounts} conta(s) legada(s) protegida(s) + cofre íntegro."
                    else ->
                        "Cofre AES-256-GCM (${report.hardwareLabel}) e token exclusivo íntegros."
                }
                emitMessage(msg)
            }
        }
    }

    fun retryCloudSync() {
        if (!isCloudMode) {
            emitMessage("Firebase não configurado neste build.")
            return
        }
        viewModelScope.launch {
            _isCloudBusy.value = true
            try {
                cloudAccountRepository.ensureCloudProfileAndRecordSignIn()
                    .onSuccess { token ->
                        _bridgeToken.value = token
                        _cloudSyncError.value = null
                        emitMessage("Perfil na nuvem sincronizado")
                    }
                    .onFailure { err ->
                        _cloudSyncError.value = err.localizedMessage ?: "Falha ao sincronizar"
                        emitMessage("Erro ao sincronizar: ${err.localizedMessage ?: "tente novamente"}")
                    }
            } finally {
                _isCloudBusy.value = false
            }
        }
    }

    fun updateCloudDisplayName(newName: String) {
        if (!isCloudMode) {
            emitMessage("Edição de perfil disponível apenas com Firebase configurado.")
            return
        }
        viewModelScope.launch {
            _isCloudBusy.value = true
            try {
                cloudAccountRepository.updateDisplayName(newName)
                    .onSuccess { emitMessage("Nome atualizado na nuvem") }
                    .onFailure { err -> emitMessage(err.localizedMessage ?: "Não foi possível atualizar o nome") }
            } finally {
                _isCloudBusy.value = false
            }
        }
    }

    fun deleteCloudAccountData(onDeleted: () -> Unit) {
        if (!isCloudMode) {
            onDeleted()
            return
        }
        viewModelScope.launch {
            _isCloudBusy.value = true
            try {
                localBridgeServer.stop()
                _bridgeToken.value = ""
                cloudAccountRepository.deleteCloudAccountData()
                    .onSuccess {
                        emitMessage("Dados da conta na nuvem excluídos")
                        onDeleted()
                    }
                    .onFailure { err ->
                        emitMessage(err.localizedMessage ?: "Não foi possível excluir os dados na nuvem")
                    }
            } finally {
                _isCloudBusy.value = false
            }
        }
    }

    fun prepareForSignOut() {
        localBridgeServer.stop()
        _bridgeToken.value = ""
        repository.disconnectAllWebSockets()
        _selectedEntry.value = null
        _currentTab.value = KairoTab.HISTORY
    }

    fun updateHttpqlQuery(query: String) {
        _httpqlQuery.value = query
    }

    fun setQuickFilter(filter: HistoryQuickFilter) {
        _quickFilter.value = filter
    }

    fun selectEntry(entry: HttpEntryEntity?) {
        _selectedEntry.value = entry
    }

    fun toggleFavorite(entry: HttpEntryEntity) {
        viewModelScope.launch {
            val next = !entry.isFavorite
            repository.toggleFavorite(entry.id, next)
            if (_selectedEntry.value?.id == entry.id) {
                _selectedEntry.value = entry.copy(isFavorite = next)
            }
        }
    }

    fun saveEntryNote(entry: HttpEntryEntity, note: String) {
        viewModelScope.launch {
            repository.updateEntryNote(entry.id, note)
            if (_selectedEntry.value?.id == entry.id) {
                _selectedEntry.value = entry.copy(note = note)
            }
        }
    }

    fun deleteEntry(entry: HttpEntryEntity) {
        viewModelScope.launch {
            repository.deleteEntry(entry.id)
            if (_selectedEntry.value?.id == entry.id) {
                _selectedEntry.value = null
            }
            emitMessage("Requisição removida")
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _selectedEntry.value = null
            emitMessage("Histórico limpo")
        }
    }

    fun saveCurrentFilter(name: String, query: String) {
        viewModelScope.launch {
            repository.saveFilter(name, query)
            emitMessage("Filtro salvo")
        }
    }

    fun deleteSavedFilter(filter: SavedFilterEntity) {
        viewModelScope.launch { repository.deleteFilter(filter) }
    }

    // --- Replay Actions ---
    fun selectReplayTab(id: Long) {
        _activeReplayTabId.value = id
    }

    fun createNewReplayTab(
        prefillUrl: String = "",
        prefillMethod: String = "GET",
        prefillHeaders: String? = null,
        prefillBody: String = "",
        prefillBodyType: String = "JSON"
    ) {
        viewModelScope.launch {
            val currentSettings = settings.value
            val count = replayTabs.value.size + 1
            val defaultHeaders = prefillHeaders
                ?: "Accept: application/json\nUser-Agent: ${currentSettings.defaultUserAgent}"
            val id = repository.createReplayTab(
                ReplayTabEntity(
                    name = "Aba $count",
                    method = prefillMethod,
                    url = prefillUrl,
                    headersText = defaultHeaders,
                    body = prefillBody,
                    bodyType = prefillBodyType,
                    followRedirects = currentSettings.defaultFollowRedirects,
                    timeoutSeconds = currentSettings.defaultTimeoutSeconds
                )
            )
            _activeReplayTabId.value = id
            _currentTab.value = KairoTab.REPLAY
        }
    }

    fun sendEntryToReplay(entry: HttpEntryEntity) {
        val bodyType = if (entry.requestHeaders.contains("form-urlencoded", true)) "FORM" else "JSON"
        createNewReplayTab(
            prefillUrl = entry.url,
            prefillMethod = entry.method,
            prefillHeaders = entry.requestHeaders.ifBlank { null },
            prefillBody = entry.requestBody,
            prefillBodyType = bodyType
        )
        _selectedEntry.value = null
        emitMessage("Aberto em nova aba do Replay")
    }

    fun importCurlToReplay(rawCurl: String): Boolean {
        val parsed = CurlCodec.parseCurl(rawCurl)
        if (parsed == null) {
            emitMessage("Não foi possível interpretar o comando cURL")
            return false
        }
        createNewReplayTab(
            prefillUrl = parsed.url,
            prefillMethod = parsed.method,
            prefillHeaders = parsed.headersText.ifBlank { "Accept: application/json" },
            prefillBody = parsed.body,
            prefillBodyType = parsed.bodyType
        )
        emitMessage("cURL importado no Replay")
        return true
    }

    fun updateReplayTab(tab: ReplayTabEntity) {
        viewModelScope.launch {
            repository.updateReplayTab(tab.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    fun closeReplayTab(tab: ReplayTabEntity) {
        viewModelScope.launch {
            if (replayTabs.value.size <= 1) {
                emitMessage("Mantenha pelo menos uma aba aberta")
                return@launch
            }
            repository.deleteReplayTab(tab.id)
            if (_activeReplayTabId.value == tab.id) {
                _activeReplayTabId.value = replayTabs.value.firstOrNull { it.id != tab.id }?.id
            }
        }
    }

    fun executeReplayTab(tab: ReplayTabEntity) {
        if (tab.url.isBlank()) {
            emitMessage("Informe uma URL antes de enviar")
            return
        }
        if (_isSending.value) return
        _isSending.value = true
        viewModelScope.launch {
            try {
                val summary = repository.executeAndSaveRequest(
                    HttpRequestSpec(
                        method = tab.method,
                        url = tab.url,
                        headersText = tab.headersText,
                        body = tab.body,
                        bodyType = tab.bodyType,
                        followRedirects = tab.followRedirects,
                        timeoutSeconds = tab.timeoutSeconds,
                        source = "REPLAY"
                    )
                )
                repository.updateReplayTab(
                    tab.copy(lastEntryId = summary.entry.id, updatedAt = System.currentTimeMillis())
                )
                if (summary.entry.errorMessage != null) {
                    emitMessage(summary.entry.errorMessage)
                } else {
                    val extras = buildList {
                        if (summary.matchReplaceApplied > 0) add("${summary.matchReplaceApplied} M&R")
                        if (summary.workflowsTriggered > 0) add("${summary.workflowsTriggered} workflow(s)")
                        if (summary.findingsCreated > 0) add("${summary.findingsCreated} achado(s)")
                    }.joinToString(", ")
                    val suffix = if (extras.isNotEmpty()) " • $extras" else ""
                    emitMessage("HTTP ${summary.entry.statusCode} em ${summary.entry.durationMs} ms$suffix")
                }
            } finally {
                _isSending.value = false
            }
        }
    }

    // --- Findings ---
    fun saveFinding(finding: FindingEntity) {
        viewModelScope.launch {
            if (finding.id == 0L) {
                repository.saveFinding(finding)
                emitMessage("Achado registrado")
            } else {
                repository.updateFinding(finding)
                emitMessage("Achado atualizado")
            }
        }
    }

    fun deleteFinding(finding: FindingEntity) {
        viewModelScope.launch {
            repository.deleteFinding(finding)
            emitMessage("Achado excluído")
        }
    }

    fun buildFindingsMarkdown(items: List<FindingEntity>): String = buildString {
        appendLine("# Relatório de Achados — Kairo")
        appendLine()
        items.forEachIndexed { idx, f ->
            appendLine("## ${idx + 1}. [${f.severity}] ${f.title}")
            appendLine("- **Status:** ${f.status}")
            appendLine("- **Categoria:** ${f.category}")
            if (f.host.isNotBlank() || f.path.isNotBlank()) {
                appendLine("- **Endpoint:** `${f.host}${f.path}`")
            }
            if (f.description.isNotBlank()) {
                appendLine()
                appendLine(f.description)
            }
            if (f.remediation.isNotBlank()) {
                appendLine()
                appendLine("**Recomendação:** ${f.remediation}")
            }
            appendLine()
            appendLine("---")
            appendLine()
        }
    }

    // --- Scope Rules ---
    fun saveScopeRule(rule: ScopeRuleEntity) {
        viewModelScope.launch {
            if (rule.id == 0L) {
                repository.saveScopeRule(rule)
                emitMessage("Regra adicionada")
            } else {
                repository.updateScopeRule(rule)
                emitMessage("Regra atualizada")
            }
        }
    }

    fun toggleScopeRule(rule: ScopeRuleEntity) {
        viewModelScope.launch { repository.updateScopeRule(rule.copy(isEnabled = !rule.isEnabled)) }
    }

    fun deleteScopeRule(rule: ScopeRuleEntity) {
        viewModelScope.launch {
            repository.deleteScopeRule(rule)
            emitMessage("Regra removida")
        }
    }

    // --- Match & Replace ---
    fun saveMatchReplaceRule(rule: MatchReplaceRuleEntity) {
        viewModelScope.launch {
            if (rule.id == 0L) {
                repository.saveMatchReplaceRule(rule)
                emitMessage("Regra M&R adicionada")
            } else {
                repository.updateMatchReplaceRule(rule)
                emitMessage("Regra M&R atualizada")
            }
        }
    }

    fun toggleMatchReplaceRule(rule: MatchReplaceRuleEntity) {
        viewModelScope.launch { repository.updateMatchReplaceRule(rule.copy(isEnabled = !rule.isEnabled)) }
    }

    fun deleteMatchReplaceRule(rule: MatchReplaceRuleEntity) {
        viewModelScope.launch {
            repository.deleteMatchReplaceRule(rule)
            emitMessage("Regra M&R removida")
        }
    }

    // --- Workflows ---
    fun saveWorkflowRule(rule: WorkflowRuleEntity) {
        viewModelScope.launch {
            if (rule.id == 0L) {
                repository.saveWorkflowRule(rule)
                emitMessage("Workflow adicionado")
            } else {
                repository.updateWorkflowRule(rule)
                emitMessage("Workflow atualizado")
            }
        }
    }

    fun toggleWorkflowRule(rule: WorkflowRuleEntity) {
        viewModelScope.launch { repository.updateWorkflowRule(rule.copy(isEnabled = !rule.isEnabled)) }
    }

    fun deleteWorkflowRule(rule: WorkflowRuleEntity) {
        viewModelScope.launch {
            repository.deleteWorkflowRule(rule)
            emitMessage("Workflow removido")
        }
    }

    // --- Declarative Rule Packs ---
    fun exportCurrentRulePack(packName: String): String {
        return RulePackCodec.exportJson(
            packName = packName,
            matchReplace = matchReplaceRules.value,
            workflows = workflowRules.value,
            scopes = scopeRules.value,
            filters = savedFilters.value
        )
    }

    fun importRulePackJson(rawJson: String): Boolean {
        val parsed = RulePackCodec.importJson(rawJson)
        return parsed.fold(
            onSuccess = { pack ->
                viewModelScope.launch {
                    repository.importRulePack(pack)
                    val total = pack.matchReplaceRules.size + pack.workflowRules.size +
                        pack.scopeRules.size + pack.savedFilters.size
                    emitMessage("Pacote '${pack.name}' importado ($total itens)")
                }
                true
            },
            onFailure = { err ->
                emitMessage("Erro ao importar: ${err.message}")
                false
            }
        )
    }

    // --- WebSockets ---
    fun selectWsSession(id: Long?) {
        _activeWsSessionId.value = id
    }

    fun connectNewWebSocket(url: String, headersText: String) {
        viewModelScope.launch {
            val res = repository.createAndConnectWebSocket(url, headersText, wsCallback)
            res.onSuccess { sessionId ->
                _activeWsSessionId.value = sessionId
            }.onFailure { err ->
                emitMessage(err.message ?: "Erro ao conectar WebSocket")
            }
        }
    }

    fun reconnectWebSocket(session: WebSocketSessionEntity) {
        viewModelScope.launch {
            repository.reconnectWebSocket(session, wsCallback).onFailure { err ->
                emitMessage(err.message ?: "Falha ao reconectar")
            }
        }
    }

    fun sendWebSocketMessage(sessionId: Long, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val ok = repository.sendWebSocketMessage(sessionId, text)
            if (!ok) {
                emitMessage("WebSocket desconectado — reconecte para enviar")
            }
        }
    }

    fun disconnectWebSocket(sessionId: Long) {
        repository.disconnectWebSocket(sessionId)
    }

    fun deleteWebSocketSession(session: WebSocketSessionEntity) {
        viewModelScope.launch {
            repository.deleteWebSocketSession(session.id)
            if (_activeWsSessionId.value == session.id) {
                _activeWsSessionId.value = null
            }
            emitMessage("Sessão WebSocket removida")
        }
    }

    // --- Settings & Companion Sync ---
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setDefaultUserAgent(ua: String) {
        viewModelScope.launch {
            repository.setDefaultUserAgent(ua)
            emitMessage("User-Agent salvo")
        }
    }

    fun setDefaultTimeout(seconds: Int) {
        viewModelScope.launch { repository.setDefaultTimeout(seconds) }
    }

    fun setDefaultFollowRedirects(follow: Boolean) {
        viewModelScope.launch { repository.setDefaultFollowRedirects(follow) }
    }

    fun saveCompanionConfig(url: String, tokenInput: String) {
        viewModelScope.launch {
            repository.setCompanionUrl(url)
            if (tokenInput.isNotBlank()) {
                repository.saveCompanionToken(tokenInput)
                _hasSavedToken.value = true
            }
            emitMessage("Configuração salva localmente")
        }
    }

    fun clearCompanionToken() {
        repository.clearCompanionToken()
        _hasSavedToken.value = false
        _companionState.value = CompanionUiState.Idle
        _remoteSyncState.value = RemoteSyncUiState.Idle
        emitMessage("Token removido")
    }

    fun testCompanionConnection(url: String, tokenInput: String) {
        _companionState.value = CompanionUiState.Checking
        viewModelScope.launch {
            val res = repository.testCompanionConnection(url, tokenInput.ifBlank { null })
            _companionState.value = CompanionUiState.Result(res)
        }
    }

    fun syncRemoteWorkspace(url: String, tokenInput: String, httpqlFilter: String) {
        _remoteSyncState.value = RemoteSyncUiState.Syncing
        viewModelScope.launch {
            val res = repository.syncRemoteWorkspace(url, tokenInput.ifBlank { null }, httpqlFilter)
            res.onSuccess { summary ->
                _remoteSyncState.value = RemoteSyncUiState.Success(summary)
                emitMessage("Sincronizado: ${summary.requestsAdded} req, ${summary.scopesAdded} escopos")
            }.onFailure { err ->
                _remoteSyncState.value = RemoteSyncUiState.Error(err.message ?: "Falha ao sincronizar")
            }
        }
    }

    // --- Local Loopback Bridge (MCP & Firefox Extension) ---
    fun toggleLocalBridge(enable: Boolean, port: Int) {
        val safePort = port.coerceIn(1024, 65535)
        viewModelScope.launch { repository.setBridgePort(safePort) }
        if (enable) {
            val tokenScope = if (isCloudMode) cloudUserId else CloudAccountRepository.LOCAL_SCOPE_UID
            viewModelScope.launch {
                val activeToken = _bridgeToken.value.ifBlank {
                    runCatching {
                        cloudAccountRepository.getOrCreateSealedBridgeToken(tokenScope).first
                    }.getOrDefault("").also {
                        _bridgeToken.value = it
                    }
                }
                if (activeToken.isBlank()) {
                    emitMessage("Token exclusivo indisponível. Verifique o cofre.")
                    return@launch
                }
                localBridgeServer.start(safePort)
                if (localBridgeServer.state.value.isRunning) {
                    emitMessage("Bridge ativo em 127.0.0.1:$safePort com o token selado")
                } else {
                    emitMessage(localBridgeServer.state.value.lastError ?: "Falha ao iniciar bridge")
                }
            }
        } else {
            localBridgeServer.stop()
            emitMessage("Bridge local desligado")
        }
    }

    fun rotateBridgeToken() {
        viewModelScope.launch {
            if (isCloudMode) {
                val res = cloudAccountRepository.rotateCloudBridgeToken()
                res.onSuccess { newToken ->
                    _bridgeToken.value = newToken
                    emitMessage("Novo token exclusivo gerado, selado e sincronizado")
                }.onFailure { err ->
                    emitMessage(err.localizedMessage ?: "Não foi possível rotacionar o token")
                }
            } else {
                val fresh = cloudAccountRepository.rotateLocalBridgeToken()
                _bridgeToken.value = fresh
                emitMessage("Novo token local exclusivo gerado e selado")
            }
        }
    }

    fun emitMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    override fun onCleared() {
        super.onCleared()
        localBridgeServer.stop()
        repository.disconnectAllWebSockets()
    }

    companion object {
        fun provideFactory(context: Context, userId: String): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(KairoViewModel::class.java)) {
                        val accountVault = AccountVaultCrypto(appContext)
                        val cloudRepo = CloudAccountRepository(appContext, accountVault)
                        return KairoViewModel(
                            appContext = appContext,
                            cloudUserId = userId,
                            cloudAccountRepository = cloudRepo
                        ) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
    }
}
