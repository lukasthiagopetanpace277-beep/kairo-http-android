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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.WebSocketMessageEntity
import com.example.data.local.WebSocketSessionEntity
import com.example.domain.FormatUtils
import com.example.ui.components.WorkbenchEmptyState
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.Status2xx
import com.example.ui.theme.Status3xx
import com.example.ui.theme.Status4xx
import com.example.ui.theme.StatusErr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WebSocketsTab(
    sessions: List<WebSocketSessionEntity>,
    activeSessionId: Long?,
    messages: List<WebSocketMessageEntity>,
    onSelectSession: (Long?) -> Unit,
    onConnectNew: (String, String) -> Unit,
    onReconnect: (WebSocketSessionEntity) -> Unit,
    onDisconnect: (Long) -> Unit,
    onSendMessage: (Long, String) -> Unit,
    onDeleteSession: (WebSocketSessionEntity) -> Unit
) {
    val activeSession = sessions.firstOrNull { it.id == activeSessionId }
    var urlInput by remember { mutableStateOf("") }
    var headersInput by remember { mutableStateOf("") }
    var messageDraft by remember { mutableStateOf("") }
    var showHeaders by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Connection form
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = { Text("Endpoint WebSocket") },
                placeholder = { Text("wss://echo.websocket.events", style = MonoSmallStyle) },
                textStyle = MonoSmallStyle,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ws_url_input")
            )
            if (showHeaders) {
                OutlinedTextField(
                    value = headersInput,
                    onValueChange = { headersInput = it },
                    label = { Text("Cabeçalhos opcionais") },
                    placeholder = { Text("Origin: https://exemplo.com", style = MonoSmallStyle) },
                    textStyle = MonoSmallStyle,
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onConnectNew(urlInput, headersInput) },
                    enabled = urlInput.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ws_connect_button")
                ) {
                    Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Conectar")
                }
                OutlinedButton(
                    onClick = { showHeaders = !showHeaders },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (showHeaders) "Ocultar headers" else "Headers")
                }
            }
        }

        // Session pills
        if (sessions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sessions.forEach { s ->
                    val selected = s.id == activeSession?.id
                    val dotColor = wsStatusColor(s.status)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectSession(s.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = s.url.removePrefix("wss://").removePrefix("ws://").take(22),
                                style = MonoSmallStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "(${s.messageCount})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (activeSession == null) {
            WorkbenchEmptyState(
                title = "Histórico de WebSockets",
                subtitle = "Conecte-se a um endpoint wss:// para enviar/receber frames em tempo real e manter todo o histórico salvo localmente."
            )
        } else {
            // Active session status bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(wsStatusColor(activeSession.status))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeSession.url,
                        style = MonoSmallStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = wsStatusLabel(activeSession.status),
                        style = MaterialTheme.typography.labelSmall,
                        color = wsStatusColor(activeSession.status)
                    )
                }
                if (activeSession.status == "CONNECTED") {
                    IconButton(onClick = { onDisconnect(activeSession.id) }) {
                        Icon(Icons.Outlined.LinkOff, contentDescription = "Desconectar", tint = StatusErr)
                    }
                } else {
                    IconButton(onClick = { onReconnect(activeSession) }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Reconectar", tint = Status2xx)
                    }
                }
                IconButton(onClick = { onDeleteSession(activeSession) }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Excluir sessão", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Messages timeline
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    WebSocketMessageCard(msg)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Message composer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = messageDraft,
                    onValueChange = { messageDraft = it },
                    textStyle = MonoCodeStyle,
                    placeholder = { Text("Mensagem ou JSON...", style = MonoSmallStyle) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ws_message_input")
                )
                Button(
                    onClick = {
                        onSendMessage(activeSession.id, messageDraft)
                        messageDraft = ""
                    },
                    enabled = activeSession.status == "CONNECTED" && messageDraft.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("ws_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Enviar mensagem", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun WebSocketMessageCard(msg: WebSocketMessageEntity) {
    val timeStr = remember(msg.timestamp) {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(msg.timestamp))
    }
    val accent = when (msg.direction) {
        "SENT" -> Status3xx
        "RECEIVED" -> Status2xx
        else -> Status4xx
    }
    val icon = when (msg.direction) {
        "SENT" -> Icons.Outlined.ArrowUpward
        "RECEIVED" -> Icons.Outlined.ArrowDownward
        else -> null
    }
    val label = when (msg.direction) {
        "SENT" -> "ENVIADO"
        "RECEIVED" -> "RECEBIDO"
        else -> "SISTEMA"
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (icon != null) {
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                    }
                    Text(label, style = MonoSmallStyle, color = accent)
                    if (msg.sizeBytes > 0) {
                        Text(
                            text = "• ${FormatUtils.formatBytes(msg.sizeBytes.toLong())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(timeStr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = msg.payload,
                style = MonoCodeStyle,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun wsStatusColor(status: String) = when (status) {
    "CONNECTED" -> Status2xx
    "CONNECTING" -> Status4xx
    "ERROR" -> StatusErr
    else -> Status3xx
}

private fun wsStatusLabel(status: String) = when (status) {
    "CONNECTED" -> "Conectado"
    "CONNECTING" -> "Conectando…"
    "ERROR" -> "Erro"
    else -> "Desconectado"
}
