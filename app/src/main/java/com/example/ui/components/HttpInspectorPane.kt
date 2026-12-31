package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.HttpEntryEntity
import com.example.domain.CurlCodec
import com.example.domain.FormatUtils
import com.example.domain.JsonFormatter
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.Status4xx
import com.example.ui.theme.StatusErr

@Composable
fun HttpInspectorPane(
    entry: HttpEntryEntity,
    onSendToReplay: (HttpEntryEntity) -> Unit,
    onAddFinding: (HttpEntryEntity) -> Unit,
    onToggleFavorite: (HttpEntryEntity) -> Unit,
    onSaveNote: (HttpEntryEntity, String) -> Unit,
    onDelete: (HttpEntryEntity) -> Unit,
    onShowMessage: (String) -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var selectedTab by remember(entry.id) { mutableIntStateOf(0) }
    var noteDraft by remember(entry.id, entry.note) { mutableStateOf(entry.note) }
    val tabs = listOf("Resposta", "Requisição", "Bruto", "Nota")

    val isJsonResp = remember(entry.contentType, entry.responseBody) {
        JsonFormatter.looksLikeJson(entry.contentType, entry.responseBody)
    }
    val formattedRespBody = remember(entry.responseBody, isJsonResp) {
        if (isJsonResp) JsonFormatter.prettyPrint(entry.responseBody) else entry.responseBody
    }
    val isJsonReq = remember(entry.requestBody) {
        JsonFormatter.looksLikeJson("", entry.requestBody)
    }
    val formattedReqBody = remember(entry.requestBody, isJsonReq) {
        if (isJsonReq) JsonFormatter.prettyPrint(entry.requestBody) else entry.requestBody
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MethodBadge(entry.method)
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusBadge(entry.statusCode)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${FormatUtils.formatDuration(entry.durationMs)} • ${FormatUtils.formatBytes(entry.responseSizeBytes)}",
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onToggleFavorite(entry) },
                        modifier = Modifier.testTag("inspector_favorite_button")
                    ) {
                        Icon(
                            imageVector = if (entry.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Favoritar requisição",
                            tint = if (entry.isFavorite) Status4xx else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (onClose != null) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("inspector_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Fechar inspetor",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = entry.url,
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onSendToReplay(entry) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("inspector_replay_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Replay", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onAddFinding(entry) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("inspector_finding_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BugReport,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Achado", maxLines = 1)
                    }
                    IconButton(
                        onClick = {
                            val curl = CurlCodec.toCurl(
                                entry.method,
                                entry.url,
                                entry.requestHeaders,
                                entry.requestBody
                            )
                            clipboard.setText(AnnotatedString(curl))
                            onShowMessage("Comando cURL copiado")
                        },
                        modifier = Modifier.testTag("inspector_copy_curl_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Code,
                            contentDescription = "Copiar como cURL",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { onDelete(entry) },
                        modifier = Modifier.testTag("inspector_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Excluir requisição",
                            tint = StatusErr
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        SecondaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.testTag("inspector_tab_$index")
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    if (!entry.errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = entry.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    if (entry.responseHeaders.isNotBlank()) {
                        CodeBlock(
                            title = "Cabeçalhos da Resposta (${entry.protocol})",
                            content = entry.responseHeaders,
                            onCopied = { onShowMessage("Cabeçalhos copiados") }
                        )
                    }
                    if (entry.responseBody.isNotBlank()) {
                        CodeBlock(
                            title = if (isJsonResp) "Corpo (JSON formatado)" else "Corpo da Resposta",
                            content = formattedRespBody,
                            isJson = isJsonResp,
                            onCopied = { onShowMessage("Corpo copiado") }
                        )
                    } else if (entry.errorMessage.isNullOrBlank()) {
                        Text(
                            text = "Resposta sem corpo.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                1 -> {
                    CodeBlock(
                        title = "Linha de Requisição",
                        content = "${entry.method} ${entry.path}${if (entry.query.isNotEmpty()) "?${entry.query}" else ""} ${entry.protocol}\nHost: ${entry.host}",
                        onCopied = { onShowMessage("Copiado") }
                    )
                    if (entry.requestHeaders.isNotBlank()) {
                        CodeBlock(
                            title = "Cabeçalhos da Requisição",
                            content = entry.requestHeaders,
                            onCopied = { onShowMessage("Cabeçalhos copiados") }
                        )
                    }
                    if (entry.requestBody.isNotBlank()) {
                        CodeBlock(
                            title = if (isJsonReq) "Corpo (JSON)" else "Corpo da Requisição",
                            content = formattedReqBody,
                            isJson = isJsonReq,
                            onCopied = { onShowMessage("Corpo copiado") }
                        )
                    }
                }
                2 -> {
                    val rawReq = buildString {
                        appendLine("${entry.method} ${entry.path}${if (entry.query.isNotEmpty()) "?${entry.query}" else ""} ${entry.protocol}")
                        appendLine("Host: ${entry.host}")
                        if (entry.requestHeaders.isNotBlank()) appendLine(entry.requestHeaders)
                        if (entry.requestBody.isNotBlank()) {
                            appendLine()
                            append(entry.requestBody)
                        }
                    }
                    val rawResp = buildString {
                        appendLine("${entry.protocol} ${entry.statusCode} ${entry.statusMessage}")
                        if (entry.responseHeaders.isNotBlank()) appendLine(entry.responseHeaders)
                        if (entry.responseBody.isNotBlank()) {
                            appendLine()
                            append(entry.responseBody)
                        }
                    }
                    CodeBlock(
                        title = "Requisição HTTP Bruta",
                        content = rawReq,
                        onCopied = { onShowMessage("Requisição bruta copiada") }
                    )
                    CodeBlock(
                        title = "Resposta HTTP Bruta",
                        content = rawResp,
                        onCopied = { onShowMessage("Resposta bruta copiada") }
                    )
                }
                3 -> {
                    Text(
                        text = "Anotação local vinculada a esta requisição",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        placeholder = { Text("Ex: Verificar cabeçalho Cache-Control e expiração de token…") },
                        minLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inspector_note_input")
                    )
                    Button(
                        onClick = {
                            onSaveNote(entry, noteDraft)
                            onShowMessage("Nota salva")
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("inspector_save_note_button")
                    ) {
                        Text("Salvar nota")
                    }
                }
            }
        }
    }
}
