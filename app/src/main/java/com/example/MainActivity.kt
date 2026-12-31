package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.cloud.CloudAccountRepository
import com.example.data.cloud.FirebaseConfigStatus
import com.example.data.cloud.FirebaseRuntime
import com.example.data.cloud.signOutFromCloud
import com.example.data.local.FindingEntity
import com.example.data.local.HttpEntryEntity
import com.example.data.local.ScopeRuleEntity
import com.example.data.preferences.ThemeMode
import com.example.ui.components.FindingEditorDialog
import com.example.ui.components.HttpInspectorPane
import com.example.ui.components.ImportCurlDialog
import com.example.ui.components.SaveFilterDialog
import com.example.ui.components.ScopeRuleDialog
import com.example.ui.screens.CloudAuthScreen
import com.example.ui.screens.ConvertScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MoreScreen
import com.example.ui.screens.ReplayScreen
import com.example.ui.screens.SitemapScreen
import com.example.ui.theme.KairoTheme
import com.example.ui.viewmodel.KairoTab
import com.example.ui.viewmodel.KairoViewModel
import com.google.firebase.auth.FirebaseAuth

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val firebaseStatus = remember(context) {
                FirebaseRuntime.initialize(context.applicationContext)
            }
            var currentUser by remember(firebaseStatus) {
                mutableStateOf(
                    if (firebaseStatus is FirebaseConfigStatus.Ready) {
                        FirebaseRuntime.getCurrentUserOrNull(context.applicationContext)
                    } else {
                        null
                    }
                )
            }
            var useLocalMode by remember { mutableStateOf(false) }

            DisposableEffect(firebaseStatus) {
                val auth = if (firebaseStatus is FirebaseConfigStatus.Ready) {
                    FirebaseRuntime.getAuthOrNull(context.applicationContext)
                } else {
                    null
                }
                if (auth == null) {
                    onDispose {}
                } else {
                    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                        currentUser = firebaseAuth.currentUser
                        if (firebaseAuth.currentUser != null) {
                            useLocalMode = false
                        }
                    }
                    auth.addAuthStateListener(listener)
                    onDispose { auth.removeAuthStateListener(listener) }
                }
            }

            val user = currentUser
            if (user == null && !useLocalMode) {
                DisposableEffect(Unit) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    )
                    onDispose {}
                }
                KairoTheme(themeMode = ThemeMode.DARK) {
                    CloudAuthScreen(
                        firebaseStatus = firebaseStatus,
                        onAuthSuccess = {
                            currentUser = FirebaseRuntime.getCurrentUserOrNull(context.applicationContext)
                        },
                        onContinueWithoutCloud = {
                            useLocalMode = true
                        }
                    )
                }
            } else {
                val scopeKey = user?.uid ?: CloudAccountRepository.LOCAL_SCOPE_UID
                key(scopeKey) {
                    val viewModel: KairoViewModel = viewModel(
                        key = scopeKey,
                        factory = KairoViewModel.provideFactory(context, scopeKey)
                    )
                    val settings by viewModel.settings.collectAsStateWithLifecycle()
                    val isDark = when (settings.themeMode) {
                        ThemeMode.DARK -> true
                        ThemeMode.LIGHT -> false
                        ThemeMode.SYSTEM -> isSystemInDarkTheme()
                    }
                    DisposableEffect(isDark) {
                        enableEdgeToEdge(
                            statusBarStyle = if (isDark) {
                                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                            } else {
                                SystemBarStyle.light(
                                    android.graphics.Color.TRANSPARENT,
                                    android.graphics.Color.TRANSPARENT
                                )
                            },
                            navigationBarStyle = if (isDark) {
                                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                            } else {
                                SystemBarStyle.light(
                                    android.graphics.Color.TRANSPARENT,
                                    android.graphics.Color.TRANSPARENT
                                )
                            }
                        )
                        onDispose {}
                    }

                    val scope = rememberCoroutineScope()
                    val credentialManager = remember(context) {
                        runCatching { CredentialManager.create(context) }.getOrNull()
                    }

                    KairoTheme(themeMode = settings.themeMode) {
                        KairoApp(
                            viewModel = viewModel,
                            onCloudSignOut = {
                                if (user != null && credentialManager != null) {
                                    signOutFromCloud(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onBeforeSignOut = viewModel::prepareForSignOut,
                                        onSignOutComplete = {
                                            currentUser = null
                                            useLocalMode = false
                                        }
                                    )
                                } else {
                                    viewModel.prepareForSignOut()
                                    if (user != null) {
                                        runCatching { FirebaseRuntime.getAuthOrNull()?.signOut() }
                                    }
                                    currentUser = null
                                    useLocalMode = false
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

private data class NavMeta(
    val tab: KairoTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val kairoNavItems = listOf(
    NavMeta(KairoTab.HISTORY, Icons.Filled.History, Icons.Outlined.History),
    NavMeta(KairoTab.REPLAY, Icons.Filled.Replay, Icons.Outlined.Replay),
    NavMeta(KairoTab.SITEMAP, Icons.Filled.AccountTree, Icons.Outlined.AccountTree),
    NavMeta(KairoTab.CONVERT, Icons.Filled.SwapHoriz, Icons.Outlined.SwapHoriz),
    NavMeta(KairoTab.MORE, Icons.Filled.Tune, Icons.Outlined.Tune)
)

@Composable
fun KairoApp(
    viewModel: KairoViewModel,
    onCloudSignOut: () -> Unit
) {
    val cloudProfileState by viewModel.cloudProfileState.collectAsStateWithLifecycle()
    val cloudAuditLogs by viewModel.cloudAuditLogs.collectAsStateWithLifecycle()
    val isCloudBusy by viewModel.isCloudBusy.collectAsStateWithLifecycle()
    val accountProtection by viewModel.accountProtection.collectAsStateWithLifecycle()

    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val historyState by viewModel.historyUiState.collectAsStateWithLifecycle()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val replayTabs by viewModel.replayTabs.collectAsStateWithLifecycle()
    val activeReplayTabId by viewModel.activeReplayTabId.collectAsStateWithLifecycle()
    val isSending by viewModel.isSending.collectAsStateWithLifecycle()
    val sitemapNodes by viewModel.sitemapNodes.collectAsStateWithLifecycle()
    val findings by viewModel.findings.collectAsStateWithLifecycle()
    val scopeRules by viewModel.scopeRules.collectAsStateWithLifecycle()
    val matchReplaceRules by viewModel.matchReplaceRules.collectAsStateWithLifecycle()
    val workflowRules by viewModel.workflowRules.collectAsStateWithLifecycle()
    val wsSessions by viewModel.wsSessions.collectAsStateWithLifecycle()
    val activeWsSessionId by viewModel.activeWsSessionId.collectAsStateWithLifecycle()
    val activeWsMessages by viewModel.activeWsMessages.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val selectedEntry by viewModel.selectedEntry.collectAsStateWithLifecycle()
    val companionState by viewModel.companionState.collectAsStateWithLifecycle()
    val remoteSyncState by viewModel.remoteSyncState.collectAsStateWithLifecycle()
    val hasSavedToken by viewModel.hasSavedToken.collectAsStateWithLifecycle()
    val localBridgeState by viewModel.localBridgeState.collectAsStateWithLifecycle()
    val bridgeToken by viewModel.bridgeToken.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Dialog states
    var showImportCurl by remember { mutableStateOf(false) }
    var saveFilterQuery by remember { mutableStateOf<String?>(null) }
    var editingFinding by remember { mutableStateOf<FindingEntity?>(null) }
    var findingPrefillEntry by remember { mutableStateOf<HttpEntryEntity?>(null) }
    var showFindingDialog by remember { mutableStateOf(false) }
    var editingScopeRule by remember { mutableStateOf<ScopeRuleEntity?>(null) }
    var showScopeDialog by remember { mutableStateOf(false) }

    // Back handler for compact inspector overlay or secondary tabs
    BackHandler(enabled = selectedEntry != null) {
        viewModel.selectEntry(null)
    }
    BackHandler(enabled = selectedEntry == null && currentTab != KairoTab.HISTORY) {
        viewModel.selectTab(KairoTab.HISTORY)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 720.dp

        val mainContent: @Composable (Modifier) -> Unit = { contentMod ->
            when (currentTab) {
                KairoTab.HISTORY -> {
                    if (isWide) {
                        Row(modifier = contentMod.fillMaxSize()) {
                            HistoryScreen(
                                uiState = historyState,
                                selectedEntryId = selectedEntry?.id,
                                onQueryChange = viewModel::updateHttpqlQuery,
                                onQuickFilterChange = viewModel::setQuickFilter,
                                onEntryClick = viewModel::selectEntry,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onSaveFilter = viewModel::saveCurrentFilter,
                                onDeleteSavedFilter = viewModel::deleteSavedFilter,
                                onNewRequest = { viewModel.createNewReplayTab() },
                                onImportCurl = { showImportCurl = true },
                                onClearHistory = viewModel::clearHistory,
                                onShowSaveFilterDialog = { saveFilterQuery = it },
                                modifier = Modifier.weight(0.46f)
                            )
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Box(modifier = Modifier.weight(0.54f).fillMaxHeight()) {
                                val entry = selectedEntry
                                if (entry != null) {
                                    HttpInspectorPane(
                                        entry = entry,
                                        onSendToReplay = viewModel::sendEntryToReplay,
                                        onAddFinding = { e ->
                                            findingPrefillEntry = e
                                            editingFinding = null
                                            showFindingDialog = true
                                        },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onSaveNote = viewModel::saveEntryNote,
                                        onDelete = viewModel::deleteEntry,
                                        onShowMessage = viewModel::emitMessage
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(MaterialTheme.colorScheme.background),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Selecione uma requisição para inspecionar",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        if (selectedEntry != null) {
                            HttpInspectorPane(
                                entry = selectedEntry!!,
                                onSendToReplay = viewModel::sendEntryToReplay,
                                onAddFinding = { e ->
                                    findingPrefillEntry = e
                                    editingFinding = null
                                    showFindingDialog = true
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onSaveNote = viewModel::saveEntryNote,
                                onDelete = viewModel::deleteEntry,
                                onShowMessage = viewModel::emitMessage,
                                onClose = { viewModel.selectEntry(null) },
                                modifier = contentMod
                            )
                        } else {
                            HistoryScreen(
                                uiState = historyState,
                                selectedEntryId = null,
                                onQueryChange = viewModel::updateHttpqlQuery,
                                onQuickFilterChange = viewModel::setQuickFilter,
                                onEntryClick = viewModel::selectEntry,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onSaveFilter = viewModel::saveCurrentFilter,
                                onDeleteSavedFilter = viewModel::deleteSavedFilter,
                                onNewRequest = { viewModel.createNewReplayTab() },
                                onImportCurl = { showImportCurl = true },
                                onClearHistory = viewModel::clearHistory,
                                onShowSaveFilterDialog = { saveFilterQuery = it },
                                modifier = contentMod
                            )
                        }
                    }
                }
                KairoTab.REPLAY -> ReplayScreen(
                    tabs = replayTabs,
                    activeTabId = activeReplayTabId,
                    entries = entries,
                    isSending = isSending,
                    onSelectTab = viewModel::selectReplayTab,
                    onNewTab = { viewModel.createNewReplayTab() },
                    onCloseTab = viewModel::closeReplayTab,
                    onUpdateTab = viewModel::updateReplayTab,
                    onSend = viewModel::executeReplayTab,
                    onImportCurl = { showImportCurl = true },
                    onAddFinding = { e ->
                        findingPrefillEntry = e
                        editingFinding = null
                        showFindingDialog = true
                    },
                    onShowMessage = viewModel::emitMessage,
                    modifier = contentMod
                )
                KairoTab.SITEMAP -> {
                    if (selectedEntry != null && !isWide) {
                        HttpInspectorPane(
                            entry = selectedEntry!!,
                            onSendToReplay = viewModel::sendEntryToReplay,
                            onAddFinding = { e ->
                                findingPrefillEntry = e
                                editingFinding = null
                                showFindingDialog = true
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onSaveNote = viewModel::saveEntryNote,
                            onDelete = viewModel::deleteEntry,
                            onShowMessage = viewModel::emitMessage,
                            onClose = { viewModel.selectEntry(null) },
                            modifier = contentMod
                        )
                    } else {
                        SitemapScreen(
                            nodes = sitemapNodes,
                            onInspectEntry = { entry ->
                                viewModel.selectEntry(entry)
                                if (isWide) viewModel.selectTab(KairoTab.HISTORY)
                            },
                            onOpenInReplay = viewModel::sendEntryToReplay,
                            modifier = contentMod
                        )
                    }
                }
                KairoTab.CONVERT -> ConvertScreen(
                    onShowMessage = viewModel::emitMessage,
                    modifier = contentMod
                )
                KairoTab.MORE -> MoreScreen(
                    findings = findings,
                    scopeRules = scopeRules,
                    matchReplaceRules = matchReplaceRules,
                    workflowRules = workflowRules,
                    wsSessions = wsSessions,
                    activeWsSessionId = activeWsSessionId,
                    activeWsMessages = activeWsMessages,
                    settings = settings,
                    companionState = companionState,
                    remoteSyncState = remoteSyncState,
                    hasSavedToken = hasSavedToken,
                    cloudProfileState = cloudProfileState,
                    cloudAuditLogs = cloudAuditLogs,
                    isCloudBusy = isCloudBusy,
                    accountProtection = accountProtection,
                    onVerifyProtection = { viewModel.verifyAccountProtection(showFeedback = true) },
                    onRetryCloudSync = viewModel::retryCloudSync,
                    onUpdateDisplayName = viewModel::updateCloudDisplayName,
                    onDeleteCloudAccount = {
                        viewModel.deleteCloudAccountData(onDeleted = onCloudSignOut)
                    },
                    onLogout = onCloudSignOut,
                    localBridgeState = localBridgeState,
                    bridgeToken = bridgeToken,
                    onToggleLocalBridge = viewModel::toggleLocalBridge,
                    onRotateBridgeToken = viewModel::rotateBridgeToken,
                    onNewFinding = {
                        findingPrefillEntry = null
                        editingFinding = null
                        showFindingDialog = true
                    },
                    onEditFinding = { f ->
                        findingPrefillEntry = null
                        editingFinding = f
                        showFindingDialog = true
                    },
                    onDeleteFinding = viewModel::deleteFinding,
                    onBuildMarkdown = viewModel::buildFindingsMarkdown,
                    onNewScopeRule = {
                        editingScopeRule = null
                        showScopeDialog = true
                    },
                    onEditScopeRule = { r ->
                        editingScopeRule = r
                        showScopeDialog = true
                    },
                    onToggleScopeRule = viewModel::toggleScopeRule,
                    onDeleteScopeRule = viewModel::deleteScopeRule,
                    onSaveMatchReplace = viewModel::saveMatchReplaceRule,
                    onToggleMatchReplace = viewModel::toggleMatchReplaceRule,
                    onDeleteMatchReplace = viewModel::deleteMatchReplaceRule,
                    onSaveWorkflow = viewModel::saveWorkflowRule,
                    onToggleWorkflow = viewModel::toggleWorkflowRule,
                    onDeleteWorkflow = viewModel::deleteWorkflowRule,
                    onExportRulePack = viewModel::exportCurrentRulePack,
                    onImportRulePack = viewModel::importRulePackJson,
                    onSelectWsSession = viewModel::selectWsSession,
                    onConnectWs = viewModel::connectNewWebSocket,
                    onReconnectWs = viewModel::reconnectWebSocket,
                    onDisconnectWs = viewModel::disconnectWebSocket,
                    onSendWsMessage = viewModel::sendWebSocketMessage,
                    onDeleteWsSession = viewModel::deleteWebSocketSession,
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetDefaultUserAgent = viewModel::setDefaultUserAgent,
                    onSetDefaultTimeout = viewModel::setDefaultTimeout,
                    onSetDefaultFollowRedirects = viewModel::setDefaultFollowRedirects,
                    onSaveCompanionConfig = viewModel::saveCompanionConfig,
                    onClearCompanionToken = viewModel::clearCompanionToken,
                    onTestCompanion = viewModel::testCompanionConnection,
                    onSyncRemote = viewModel::syncRemoteWorkspace,
                    onShowMessage = viewModel::emitMessage,
                    modifier = contentMod
                )
            }
        }

        if (isWide) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = MaterialTheme.colorScheme.background
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.width(80.dp)
                    ) {
                        kairoNavItems.forEach { item ->
                            val selected = currentTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    viewModel.selectTab(item.tab)
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.tab.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = item.tab.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    mainContent(Modifier.weight(1f))
                }
            }
        } else {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        NavigationBar(
                            containerColor = Color.Transparent,
                            windowInsets = androidx.compose.material3.NavigationBarDefaults.windowInsets
                        ) {
                            kairoNavItems.forEach { item ->
                                val selected = currentTab == item.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        if (item.tab != KairoTab.HISTORY && selectedEntry != null) {
                                            viewModel.selectEntry(null)
                                        }
                                        viewModel.selectTab(item.tab)
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.tab.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = item.tab.label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                mainContent(Modifier.padding(innerPadding))
            }
        }
    }

    if (showImportCurl) {
        ImportCurlDialog(
            onDismiss = { showImportCurl = false },
            onImport = { raw ->
                if (viewModel.importCurlToReplay(raw)) {
                    showImportCurl = false
                }
            }
        )
    }

    saveFilterQuery?.let { q ->
        SaveFilterDialog(
            query = q,
            onDismiss = { saveFilterQuery = null },
            onSave = { name ->
                viewModel.saveCurrentFilter(name, q)
                saveFilterQuery = null
            }
        )
    }

    if (showFindingDialog) {
        FindingEditorDialog(
            initial = editingFinding,
            prefillHost = findingPrefillEntry?.host.orEmpty(),
            prefillPath = findingPrefillEntry?.path.orEmpty(),
            prefillEntryId = findingPrefillEntry?.id,
            onDismiss = {
                showFindingDialog = false
                editingFinding = null
                findingPrefillEntry = null
            },
            onSave = { f ->
                viewModel.saveFinding(f)
                showFindingDialog = false
                editingFinding = null
                findingPrefillEntry = null
            }
        )
    }

    if (showScopeDialog) {
        ScopeRuleDialog(
            initial = editingScopeRule,
            onDismiss = {
                showScopeDialog = false
                editingScopeRule = null
            },
            onSave = { r ->
                viewModel.saveScopeRule(r)
                showScopeDialog = false
                editingScopeRule = null
            }
        )
    }
}
