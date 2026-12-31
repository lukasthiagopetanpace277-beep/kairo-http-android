package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.bridge.LocalBridgeState
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.Status2xx
import com.example.ui.theme.StatusErr

@Composable
fun LocalBridgeCard(
    bridgeState: LocalBridgeState,
    configuredPort: Int,
    bridgeToken: String,
    onToggleBridge: (Boolean, Int) -> Unit,
    onRotateToken: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var portDraft by remember(configuredPort) { mutableStateOf(configuredPort.toString()) }
    var showToken by remember { mutableStateOf(false) }

    val parsedPort = portDraft.toIntOrNull()?.coerceIn(1024, 65535) ?: configuredPort
    val statusColor = when {
        bridgeState.isRunning -> Status2xx
        bridgeState.lastError != null -> StatusErr
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusLabel = when {
        bridgeState.isRunning -> "ATIVO • 127.0.0.1:${bridgeState.port}"
        bridgeState.lastError != null -> "ERRO"
        else -> "DESLIGADO"
    }
    val maskedToken = remember(bridgeToken, showToken) {
        if (showToken) bridgeToken
        else if (bridgeToken.length > 10) "${bridgeToken.take(6)}••••••••••••••••••••${bridgeToken.takeLast(4)}"
        else "••••••••••••"
    }
    val adbCmd = "adb forward tcp:$parsedPort tcp:$parsedPort"

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (bridgeState.isRunning) Status2xx.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Router,
                        contentDescription = null,
                        tint = if (bridgeState.isRunning) Status2xx else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Bridge local (MCP & Firefox)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor
                            )
                        }
                    }
                }
                Switch(
                    checked = bridgeState.isRunning,
                    enabled = bridgeState.isRunning || bridgeToken.isNotBlank(),
                    onCheckedChange = { enable -> onToggleBridge(enable, parsedPort) },
                    modifier = Modifier.testTag("bridge_toggle_switch")
                )
            }

            Text(
                text = "Escuta apenas em 127.0.0.1 (nunca exposto na rede Wi-Fi). Cada conta possui seu próprio token Bearer exclusivo, selado no cofre criptografado da conta (AES-256-GCM).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = portDraft,
                onValueChange = { if (it.length <= 5 && it.all(Char::isDigit)) portDraft = it },
                label = { Text("Porta local (padrão 8787)") },
                textStyle = MonoSmallStyle,
                singleLine = true,
                enabled = !bridgeState.isRunning,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bridge_port_input")
            )

            // Token display card
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = maskedToken,
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { showToken = !showToken },
                        enabled = bridgeToken.isNotBlank(),
                        modifier = Modifier.testTag("bridge_toggle_token_visibility")
                    ) {
                        Icon(
                            imageVector = if (showToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showToken) "Ocultar token" else "Mostrar token",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            if (bridgeToken.isNotBlank()) {
                                clipboard.setText(AnnotatedString(bridgeToken))
                                onShowMessage("Token exclusivo desta conta copiado")
                            }
                        },
                        enabled = bridgeToken.isNotBlank(),
                        modifier = Modifier.testTag("bridge_copy_token_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copiar token",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRotateToken,
                    enabled = bridgeToken.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("bridge_rotate_token_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Rotacionar token")
                }
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(adbCmd))
                        onShowMessage("Comando adb forward copiado")
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("bridge_copy_adb_button")
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copiar adb forward")
                }
            }

            if (bridgeState.isRunning || bridgeState.requestsHandled > 0 || bridgeState.entriesImported > 0) {
                Text(
                    text = "Requisições atendidas: ${bridgeState.requestsHandled} • Importadas para Histórico/Sitemap: ${bridgeState.entriesImported}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (bridgeState.lastError != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = bridgeState.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}
