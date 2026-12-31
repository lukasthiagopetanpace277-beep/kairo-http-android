package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.bridge.LocalBridgeState
import com.example.data.cloud.AuditAction
import com.example.data.cloud.CloudAuditLog
import com.example.data.local.FindingEntity
import com.example.data.local.MatchReplaceRuleEntity
import com.example.data.local.ScopeRuleEntity
import com.example.data.local.WebSocketMessageEntity
import com.example.data.local.WebSocketSessionEntity
import com.example.data.local.WorkflowRuleEntity
import com.example.data.network.CompanionCheckResult
import com.example.data.preferences.AppSettings
import com.example.data.preferences.ThemeMode
import com.example.data.repository.AccountProtectionReport
import com.example.domain.ScopeMatcher
import com.example.ui.components.KairoBrandHeader
import com.example.ui.components.SeverityBadge
import com.example.ui.components.WorkbenchEmptyState
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.Status2xx
import com.example.ui.theme.Status4xx
import com.example.ui.theme.StatusErr
import com.example.ui.viewmodel.CloudProfileUiState
import com.example.ui.viewmodel.CompanionUiState
import com.example.ui.viewmodel.RemoteSyncUiState
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun MoreScreen(
    findings: List<FindingEntity>,
    scopeRules: List<ScopeRuleEntity>,
    matchReplaceRules: List<MatchReplaceRuleEntity>,
    workflowRules: List<WorkflowRuleEntity>,
    wsSessions: List<WebSocketSessionEntity>,
    activeWsSessionId: Long?,
    activeWsMessages: List<WebSocketMessageEntity>,
    settings: AppSettings,
    companionState: CompanionUiState,
    remoteSyncState: RemoteSyncUiState,
    hasSavedToken: Boolean,
    cloudProfileState: CloudProfileUiState,
    cloudAuditLogs: List<CloudAuditLog>,
    isCloudBusy: Boolean,
    accountProtection: AccountProtectionReport,
    onVerifyProtection: () -> Unit,
    onRetryCloudSync: () -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onDeleteCloudAccount: () -> Unit,
    onLogout: () -> Unit,
    localBridgeState: LocalBridgeState,
    bridgeToken: String,
    onToggleLocalBridge: (Boolean, Int) -> Unit,
    onRotateBridgeToken: () -> Unit,
    onNewFinding: () -> Unit,
    onEditFinding: (FindingEntity) -> Unit,
    onDeleteFinding: (FindingEntity) -> Unit,
    onBuildMarkdown: (List<FindingEntity>) -> String,
    onNewScopeRule: () -> Unit,
    onEditScopeRule: (ScopeRuleEntity) -> Unit,
    onToggleScopeRule: (ScopeRuleEntity) -> Unit,
    onDeleteScopeRule: (ScopeRuleEntity) -> Unit,
    onSaveMatchReplace: (MatchReplaceRuleEntity) -> Unit,
    onToggleMatchReplace: (MatchReplaceRuleEntity) -> Unit,
    onDeleteMatchReplace: (MatchReplaceRuleEntity) -> Unit,
    onSaveWorkflow: (WorkflowRuleEntity) -> Unit,
    onToggleWorkflow: (WorkflowRuleEntity) -> Unit,
    onDeleteWorkflow: (WorkflowRuleEntity) -> Unit,
    onExportRulePack: (String) -> String,
    onImportRulePack: (String) -> Boolean,
    onSelectWsSession: (Long?) -> Unit,
    onConnectWs: (String, String) -> Unit,
    onReconnectWs: (WebSocketSessionEntity) -> Unit,
    onDisconnectWs: (Long) -> Unit,
    onSendWsMessage: (Long, String) -> Unit,
    onDeleteWsSession: (WebSocketSessionEntity) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDefaultUserAgent: (String) -> Unit,
    onSetDefaultTimeout: (Int) -> Unit,
    onSetDefaultFollowRedirects: (Boolean) -> Unit,
    onSaveCompanionConfig: (String, String) -> Unit,
    onClearCompanionToken: () -> Unit,
    onTestCompanion: (String, String) -> Unit,
    onSyncRemote: (String, String, String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSubTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Achados", "Escopo", "M&R", "Workflows", "WebSockets", "Pacotes", "Ajustes")

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        KairoBrandHeader(
            title = "Bancada",
            subtitle = "Regras, WebSockets e sincronização"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                FilterChip(
                    selected = selectedSubTab == idx,
                    onClick = { selectedSubTab = idx },
                    label = { Text(label, maxLines = 1) },
                    modifier = Modifier.testTag("more_tab_$idx")
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        when (selectedSubTab) {
            0 -> FindingsTab(
                findings = findings,
                onNewFinding = onNewFinding,
                onEditFinding = onEditFinding,
                onDeleteFinding = onDeleteFinding,
                onBuildMarkdown = onBuildMarkdown,
                onShowMessage = onShowMessage
            )
            1 -> ScopeTab(
                rules = scopeRules,
                onNewRule = onNewScopeRule,
                onEditRule = onEditScopeRule,
                onToggleRule = onToggleScopeRule,
                onDeleteRule = onDeleteScopeRule
            )
            2 -> MatchReplaceTab(
                rules = matchReplaceRules,
                onSave = onSaveMatchReplace,
                onToggle = onToggleMatchReplace,
                onDelete = onDeleteMatchReplace
            )
            3 -> WorkflowsTab(
                workflows = workflowRules,
                onSave = onSaveWorkflow,
                onToggle = onToggleWorkflow,
                onDelete = onDeleteWorkflow
            )
            4 -> WebSocketsTab(
                sessions = wsSessions,
                activeSessionId = activeWsSessionId,
                messages = activeWsMessages,
                onSelectSession = onSelectWsSession,
                onConnectNew = onConnectWs,
                onReconnect = onReconnectWs,
                onDisconnect = onDisconnectWs,
                onSendMessage = onSendWsMessage,
                onDeleteSession = onDeleteWsSession
            )
            5 -> RulePacksTab(
                onExportJson = onExportRulePack,
                onImportJson = onImportRulePack,
                onShowMessage = onShowMessage
            )
            6 -> SettingsTab(
                settings = settings,
                companionState = companionState,
                remoteSyncState = remoteSyncState,
                hasSavedToken = hasSavedToken,
                cloudProfileState = cloudProfileState,
                cloudAuditLogs = cloudAuditLogs,
                isCloudBusy = isCloudBusy,
                accountProtection = accountProtection,
                onVerifyProtection = onVerifyProtection,
                onRetryCloudSync = onRetryCloudSync,
                onUpdateDisplayName = onUpdateDisplayName,
                onDeleteCloudAccount = onDeleteCloudAccount,
                onLogout = onLogout,
                localBridgeState = localBridgeState,
                bridgeToken = bridgeToken,
                onToggleLocalBridge = onToggleLocalBridge,
                onRotateBridgeToken = onRotateBridgeToken,
                onSetThemeMode = onSetThemeMode,
                onSetDefaultUserAgent = onSetDefaultUserAgent,
                onSetDefaultTimeout = onSetDefaultTimeout,
                onSetDefaultFollowRedirects = onSetDefaultFollowRedirects,
                onSaveCompanionConfig = onSaveCompanionConfig,
                onClearCompanionToken = onClearCompanionToken,
                onTestCompanion = onTestCompanion,
                onSyncRemote = onSyncRemote,
                onShowMessage = onShowMessage
            )
        }
    }
}

@Composable
private fun FindingsTab(
    findings: List<FindingEntity>,
    onNewFinding: () -> Unit,
    onEditFinding: (FindingEntity) -> Unit,
    onDeleteFinding: (FindingEntity) -> Unit,
    onBuildMarkdown: (List<FindingEntity>) -> String,
    onShowMessage: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var filterSev by remember { mutableStateOf("ALL") }
    val filtered = remember(findings, filterSev) {
        if (filterSev == "ALL") findings else findings.filter { it.severity == filterSev }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onNewFinding,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("findings_new_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Novo achado")
            }
            if (findings.isNotEmpty()) {
                OutlinedButton(
                    onClick = {
                        val md = onBuildMarkdown(filtered)
                        clipboard.setText(AnnotatedString(md))
                        onShowMessage("Relatório Markdown copiado")
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("findings_export_button")
                ) {
                    Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Exportar MD")
                }
            }
        }

        if (findings.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ALL" to "Todos", "CRITICAL" to "Crítico", "HIGH" to "Alto", "MEDIUM" to "Médio", "LOW" to "Baixo", "INFO" to "Info").forEach { (code, label) ->
                    FilterChip(
                        selected = filterSev == code,
                        onClick = { filterSev = code },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
        }

        if (findings.isEmpty()) {
            WorkbenchEmptyState(
                title = "Nenhum achado registrado",
                subtitle = "Documente observações de segurança, cabeçalhos ausentes ou comportamentos de API diretamente do Replay ou do Histórico."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { finding ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onEditFinding(finding) }
                            .testTag("finding_item_${finding.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SeverityBadge(finding.severity)
                                    Text(
                                        text = finding.category,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = finding.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (finding.host.isNotBlank() || finding.path.isNotBlank()) {
                                    Text(
                                        text = "${finding.host}${finding.path}",
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (finding.description.isNotBlank()) {
                                    Text(
                                        text = finding.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(onClick = { onDeleteFinding(finding) }) {
                                Icon(
                                    imageVector = Icons.Outlined.Delete,
                                    contentDescription = "Excluir achado",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeTab(
    rules: List<ScopeRuleEntity>,
    onNewRule: () -> Unit,
    onEditRule: (ScopeRuleEntity) -> Unit,
    onToggleRule: (ScopeRuleEntity) -> Unit,
    onDeleteRule: (ScopeRuleEntity) -> Unit
) {
    var testHost by remember { mutableStateOf("") }
    val testResult = remember(testHost, rules) {
        if (testHost.isBlank()) null else ScopeMatcher.isInScope(testHost.trim(), rules)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Regras de escopo", style = MaterialTheme.typography.titleMedium)
                Button(
                    onClick = onNewRule,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("scope_new_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Adicionar")
                }
            }

            OutlinedTextField(
                value = testHost,
                onValueChange = { testHost = it },
                label = { Text("Testar host contra o escopo") },
                placeholder = { Text("api.exemplo.com", style = MonoSmallStyle) },
                textStyle = MonoSmallStyle,
                singleLine = true,
                trailingIcon = {
                    if (testResult != null) {
                        Icon(
                            imageVector = if (testResult) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                            contentDescription = if (testResult) "No escopo" else "Fora do escopo",
                            tint = if (testResult) Status2xx else StatusErr
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scope_tester_input")
            )
            if (testResult != null) {
                Text(
                    text = if (testResult) "✓ $testHost está NO escopo" else "✕ $testHost está FORA do escopo",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (testResult) Status2xx else StatusErr
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (rules.isEmpty()) {
            WorkbenchEmptyState(
                title = "Sem regras de escopo",
                subtitle = "Sem regras ativas, todos os hosts aparecem no escopo. Adicione padrões como *.minhaapi.com ou staging.exemplo.org."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(rules, key = { it.id }) { rule ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onEditRule(rule) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (rule.isInScope) Status2xx else StatusErr,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(
                                    text = "${if (rule.isInScope) "INCLUIR" else "EXCLUIR"} • ${rule.pattern}",
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(checked = rule.isEnabled, onCheckedChange = { onToggleRule(rule) })
                            IconButton(onClick = { onDeleteRule(rule) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Remover regra", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    settings: AppSettings,
    companionState: CompanionUiState,
    remoteSyncState: RemoteSyncUiState,
    hasSavedToken: Boolean,
    cloudProfileState: CloudProfileUiState,
    cloudAuditLogs: List<CloudAuditLog>,
    isCloudBusy: Boolean,
    accountProtection: AccountProtectionReport,
    onVerifyProtection: () -> Unit,
    onRetryCloudSync: () -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onDeleteCloudAccount: () -> Unit,
    onLogout: () -> Unit,
    localBridgeState: LocalBridgeState,
    bridgeToken: String,
    onToggleLocalBridge: (Boolean, Int) -> Unit,
    onRotateBridgeToken: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDefaultUserAgent: (String) -> Unit,
    onSetDefaultTimeout: (Int) -> Unit,
    onSetDefaultFollowRedirects: (Boolean) -> Unit,
    onSaveCompanionConfig: (String, String) -> Unit,
    onClearCompanionToken: () -> Unit,
    onTestCompanion: (String, String) -> Unit,
    onSyncRemote: (String, String, String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    var uaDraft by remember(settings.defaultUserAgent) { mutableStateOf(settings.defaultUserAgent) }
    var instanceUrl by remember(settings.companionInstanceUrl) { mutableStateOf(settings.companionInstanceUrl) }
    var tokenInput by remember { mutableStateOf("") }
    var syncFilter by remember { mutableStateOf("") }
    var showEditNameDialog by remember { mutableStateOf(false) }
    var editNameDraft by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val dateFormatter = remember { SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Active Cloud Firestore Account Card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (cloudProfileState) {
                    is CloudProfileUiState.Unavailable -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Status4xx.copy(alpha = 0.12f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_firebase_unavailable_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Modo local (Firebase não configurado)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Status4xx
                                )
                                Text(
                                    text = cloudProfileState.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Adicione o arquivo app/google-services.json e compile novamente para ativar login e sincronização na nuvem.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    is CloudProfileUiState.Loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Sincronizando conta na nuvem…",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Conectando ao Cloud Firestore",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    is CloudProfileUiState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Não foi possível carregar o perfil na nuvem",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = cloudProfileState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                OutlinedButton(
                                    onClick = onRetryCloudSync,
                                    enabled = !isCloudBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_retry_cloud_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Tentar novamente")
                                }
                            }
                        }
                    }
                    is CloudProfileUiState.Success -> {
                        val profile = cloudProfileState.profile
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!profile.photoUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = profile.photoUrl,
                                        contentDescription = "Foto da conta Google",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Person,
                                        contentDescription = "Conta na nuvem",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.displayName.ifBlank { "Usuário Kairo" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = profile.email,
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CloudDone,
                                        contentDescription = null,
                                        tint = Status2xx,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Firebase + Firestore • UID ${profile.userId.take(8)}…",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Status2xx
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    editNameDraft = profile.displayName
                                    showEditNameDialog = true
                                },
                                enabled = !isCloudBusy,
                                modifier = Modifier.testTag("settings_edit_name_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Editar nome de exibição",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Hardware vault badge
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (accountProtection.integrityWarnings == 0) {
                        Status2xx.copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (accountProtection.integrityWarnings == 0) {
                                    Status2xx
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Cofre ativo • Token exclusivo vinculado à conta",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (accountProtection.integrityWarnings == 0) {
                                    Status2xx
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                }
                            )
                        }
                        Text(
                            text = "${accountProtection.encryptionSuite} • ${accountProtection.hardwareLabel}",
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "O token kr_... é selado no hardware do aparelho antes de salvar apenas o envelope cifrado no Firestore.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Immutable Cloud Audit Logs
                if (cloudAuditLogs.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Atividade recente na nuvem",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        cloudAuditLogs.take(5).forEach { log ->
                            val action = AuditAction.fromRaw(log.action)
                            val whenText = log.createdAt?.toDate()?.let { dateFormatter.format(it) } ?: "Agora"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = action.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (log.detail.isNotBlank()) {
                                        Text(
                                            text = log.detail,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = whenText,
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onVerifyProtection,
                        enabled = !isCloudBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_verify_protection_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Verificar", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onLogout,
                        enabled = !isCloudBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_logout_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sair", maxLines = 1)
                    }
                }

                if (cloudProfileState !is CloudProfileUiState.Unavailable) {
                    TextButton(
                        onClick = { showDeleteConfirm = true },
                        enabled = !isCloudBusy,
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 48.dp)
                            .testTag("settings_delete_cloud_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Excluir dados da nuvem",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (showEditNameDialog) {
            AlertDialog(
                onDismissRequest = { showEditNameDialog = false },
                title = { Text("Editar nome de exibição") },
                text = {
                    OutlinedTextField(
                        value = editNameDraft,
                        onValueChange = { editNameDraft = it.take(100) },
                        label = { Text("Nome") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_display_name_input")
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onUpdateDisplayName(editNameDraft)
                            showEditNameDialog = false
                        },
                        enabled = editNameDraft.trim().length >= 2,
                        modifier = Modifier.testTag("edit_display_name_save_button")
                    ) {
                        Text("Salvar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showEditNameDialog = false }) {
                        Text("Cancelar")
                    }
                }
            )
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("Excluir dados da nuvem?") },
                text = {
                    Text("Seu perfil, o envelope cifrado do token e o histórico de acessos no Cloud Firestore serão removidos e você será desconectado.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showDeleteConfirm = false
                            onDeleteCloudAccount()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.testTag("confirm_delete_cloud_button")
                    ) {
                        Text("Excluir e sair")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text("Cancelar")
                    }
                }
            )
        }

        // Local loopback bridge (127.0.0.1:8787) for MCP & Firefox Companion
        LocalBridgeCard(
            bridgeState = localBridgeState,
            configuredPort = settings.bridgePort,
            bridgeToken = bridgeToken,
            onToggleBridge = onToggleLocalBridge,
            onRotateToken = onRotateBridgeToken,
            onShowMessage = onShowMessage
        )

        // Appearance card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Aparência", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeMode.DARK to "Escuro",
                        ThemeMode.LIGHT to "Claro",
                        ThemeMode.SYSTEM to "Sistema"
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.testTag("settings_theme_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // HTTP client defaults
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Cliente HTTP padrão", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = uaDraft,
                    onValueChange = { uaDraft = it },
                    label = { Text("User-Agent padrão") },
                    textStyle = MonoSmallStyle,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { onSetDefaultUserAgent(uaDraft) },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Salvar User-Agent")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Seguir redirecionamentos", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.defaultFollowRedirects,
                        onCheckedChange = onSetDefaultFollowRedirects
                    )
                }
                Column {
                    Text("Timeout padrão: ${settings.defaultTimeoutSeconds}s", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = settings.defaultTimeoutSeconds.toFloat(),
                        onValueChange = { onSetDefaultTimeout(it.toInt()) },
                        valueRange = 5f..60f
                    )
                }
            }
        }

        // Optional Caido remote instance companion check
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.CloudSync,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Instância Caido remota (opcional)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Verifique a conectividade HTTPS/GraphQL com uma instância Caido própria. O token pessoal é salvo criptografado via Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = instanceUrl,
                    onValueChange = { instanceUrl = it },
                    label = { Text("URL HTTPS da instância") },
                    placeholder = { Text("https://caido.seudominio.com", style = MonoSmallStyle) },
                    textStyle = MonoSmallStyle,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("companion_url_input")
                )
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = { Text(if (hasSavedToken) "Novo token (já há um salvo)" else "Token de acesso (opcional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("companion_token_input")
                )
                OutlinedTextField(
                    value = syncFilter,
                    onValueChange = { syncFilter = it },
                    label = { Text("Filtro HTTPQL para sync (opcional)") },
                    placeholder = { Text("resp.code.gte:400", style = MonoSmallStyle) },
                    textStyle = MonoSmallStyle,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onSaveCompanionConfig(instanceUrl, tokenInput) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("companion_save_button")
                    ) {
                        Text("Salvar")
                    }
                    OutlinedButton(
                        onClick = { onTestCompanion(instanceUrl, tokenInput) },
                        enabled = instanceUrl.isNotBlank() && companionState !is CompanionUiState.Checking,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("companion_test_button")
                    ) {
                        if (companionState is CompanionUiState.Checking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Testar")
                    }
                    Button(
                        onClick = { onSyncRemote(instanceUrl, tokenInput, syncFilter) },
                        enabled = instanceUrl.isNotBlank() && remoteSyncState !is RemoteSyncUiState.Syncing,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("companion_sync_button")
                    ) {
                        if (remoteSyncState is RemoteSyncUiState.Syncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Sincronizar")
                    }
                    if (hasSavedToken) {
                        TextButton(onClick = onClearCompanionToken) {
                            Text("Limpar token")
                        }
                    }
                }

                when (remoteSyncState) {
                    is RemoteSyncUiState.Success -> Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Status2xx.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val s = remoteSyncState.summary
                            Text(
                                text = "Sync concluído: ${s.requestsAdded} req • ${s.scopesAdded} escopos • ${s.projectNames.size} projeto(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = Status2xx
                            )
                            if (s.projectNames.isNotEmpty()) {
                                Text(
                                    text = "Projetos: ${s.projectNames.joinToString(", ")}",
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (s.warnings.isNotEmpty()) {
                                Text(
                                    text = s.warnings.joinToString(" | "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Status4xx
                                )
                            }
                        }
                    }
                    is RemoteSyncUiState.Error -> Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = remoteSyncState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    else -> Unit
                }

                when (companionState) {
                    is CompanionUiState.Result -> {
                        when (val r = companionState.result) {
                            is CompanionCheckResult.Connected -> Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Status2xx.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Conectado (${r.runtimeVersion}) em ${r.latencyMs} ms",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Status2xx,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            is CompanionCheckResult.Failed -> Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = r.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }

        // Transparent note about Android local workbench architecture
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Sobre o Kairo", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Kairo é uma bancada HTTP inspirada no fluxo do Caido. Sua conta Firebase (e-mail/senha ou Google) e histórico de acessos ficam no Cloud Firestore, enquanto requisições, Replay, regras de escopo e achados ficam protegidos localmente no dispositivo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(modifier = Modifier.height(2.dp))
                Text(
                    text = "Nota: no Android, a inspeção de requisições ocorre via Replay/cURL ou instância remota autorizada, sem interceptação oculta de tráfego do sistema.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
