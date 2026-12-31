package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.HttpEntryEntity
import com.example.data.local.ReplayTabEntity
import com.example.domain.CurlCodec
import com.example.domain.FormatUtils
import com.example.domain.JsonFormatter
import com.example.ui.components.CodeBlock
import com.example.ui.components.KairoBrandHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.methodColor
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MonoSmallStyle

@Composable
fun ReplayScreen(
    tabs: List<ReplayTabEntity>,
    activeTabId: Long?,
    entries: List<HttpEntryEntity>,
    isSending: Boolean,
    onSelectTab: (Long) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (ReplayTabEntity) -> Unit,
    onUpdateTab: (ReplayTabEntity) -> Unit,
    onSend: (ReplayTabEntity) -> Unit,
    onImportCurl: () -> Unit,
    onAddFinding: (HttpEntryEntity) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        KairoBrandHeader(
            title = "Replay",
            subtitle = "Editor e executor HTTP",
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onImportCurl,
                        modifier = Modifier.testTag("replay_import_curl_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Code,
                            contentDescription = "Importar cURL",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onNewTab,
                        modifier = Modifier.testTag("replay_new_tab_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Nova aba Replay",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        )

        // Multi-tab bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = tab.id == activeTab?.id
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
                        .clickable { onSelectTab(tab.id) }
                        .testTag("replay_tab_${tab.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tab.method,
                            style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
                            color = methodColor(tab.method),
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        if (tabs.size > 1) {
                            IconButton(
                                onClick = { onCloseTab(tab) },
                                modifier = Modifier.testTag("replay_close_tab_${tab.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Fechar aba",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (activeTab == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Button(onClick = onNewTab) { Text("Criar primeira aba") }
            }
            return@Column
        }

        // Editable local state synced to active tab ID
        var method by remember(activeTab.id) { mutableStateOf(activeTab.method) }
        var url by remember(activeTab.id) { mutableStateOf(activeTab.url) }
        var headersText by remember(activeTab.id) { mutableStateOf(activeTab.headersText) }
        var body by remember(activeTab.id) { mutableStateOf(activeTab.body) }
        var bodyType by remember(activeTab.id) { mutableStateOf(activeTab.bodyType) }
        var followRedirects by remember(activeTab.id) { mutableStateOf(activeTab.followRedirects) }
        var timeoutSeconds by remember(activeTab.id) { mutableStateOf(activeTab.timeoutSeconds) }

        var methodMenuOpen by remember { mutableStateOf(false) }
        var reqSubTab by remember { mutableIntStateOf(0) }
        var respSubTab by remember { mutableIntStateOf(0) }

        val lastEntry = remember(activeTab.lastEntryId, entries) {
            activeTab.lastEntryId?.let { id -> entries.firstOrNull { it.id == id } }
        }

        fun currentDraft() = activeTab.copy(
            method = method,
            url = url,
            headersText = headersText,
            body = body,
            bodyType = bodyType,
            followRedirects = followRedirects,
            timeoutSeconds = timeoutSeconds
        )

        LaunchedEffect(activeTab.id, method, url, headersText, body, bodyType, followRedirects, timeoutSeconds) {
            val draft = currentDraft()
            if (draft != activeTab) {
                kotlinx.coroutines.delay(300)
                onUpdateTab(draft)
            }
        }

        val methods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Method + URL row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = methodColor(method).copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, methodColor(method).copy(alpha = 0.45f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { methodMenuOpen = true }
                            .testTag("replay_method_selector")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = method,
                                style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
                                color = methodColor(method),
                                maxLines = 1
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = methodMenuOpen,
                        onDismissRequest = { methodMenuOpen = false }
                    ) {
                        methods.forEach { m ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = m,
                                        style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
                                        color = methodColor(m)
                                    )
                                },
                                onClick = {
                                    method = m
                                    methodMenuOpen = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    textStyle = MonoSmallStyle,
                    placeholder = { Text("https://httpbin.org/get", style = MonoSmallStyle) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("replay_url_input")
                )
            }

            // Action row: Send + Copy cURL
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onSend(currentDraft()) },
                    enabled = !isSending && url.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("replay_send_button")
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enviando…")
                    } else {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enviar")
                    }
                }
                OutlinedButton(
                    onClick = {
                        val curl = CurlCodec.toCurl(method, url, headersText, body)
                        clipboard.setText(AnnotatedString(curl))
                        onShowMessage("cURL copiado")
                    },
                    enabled = url.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("replay_copy_curl_button")
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar cURL", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("cURL")
                }
            }

            // Request Editor Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    SecondaryTabRow(
                        selectedTabIndex = reqSubTab,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        listOf("Cabeçalhos", "Corpo", "Opções").forEachIndexed { idx, label ->
                            Tab(
                                selected = reqSubTab == idx,
                                onClick = { reqSubTab = idx },
                                text = { Text(label, maxLines = 1) }
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (reqSubTab) {
                            0 -> {
                                OutlinedTextField(
                                    value = headersText,
                                    onValueChange = { headersText = it },
                                    textStyle = MonoCodeStyle,
                                    placeholder = { Text("Authorization: Bearer ...\nContent-Type: application/json", style = MonoSmallStyle) },
                                    minLines = 4,
                                    maxLines = 10,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("replay_headers_input")
                                )
                            }
                            1 -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("JSON", "FORM", "TEXT").forEach { t ->
                                        FilterChip(
                                            selected = bodyType == t,
                                            onClick = { bodyType = t },
                                            label = { Text(t, maxLines = 1) }
                                        )
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    if (bodyType == "JSON" && body.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = { body = JsonFormatter.prettyPrint(body) },
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Formatar", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = body,
                                    onValueChange = { body = it },
                                    textStyle = MonoCodeStyle,
                                    placeholder = { Text("{\n  \"chave\": \"valor\"\n}", style = MonoSmallStyle) },
                                    minLines = 5,
                                    maxLines = 12,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("replay_body_input")
                                )
                            }
                            2 -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Seguir redirecionamentos", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Segue automaticamente respostas 301/302/307",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(checked = followRedirects, onCheckedChange = { followRedirects = it })
                                }
                                Column {
                                    Text(
                                        "Timeout: ${timeoutSeconds}s",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Slider(
                                        value = timeoutSeconds.toFloat(),
                                        onValueChange = { timeoutSeconds = it.toInt() },
                                        valueRange = 5f..60f
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Response Section
            if (lastEntry != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusBadge(lastEntry.statusCode)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${lastEntry.statusMessage} • ${FormatUtils.formatDuration(lastEntry.durationMs)} • ${FormatUtils.formatBytes(lastEntry.responseSizeBytes)}",
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${lastEntry.method} ${lastEntry.url}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onAddFinding(lastEntry) },
                                modifier = Modifier.testTag("replay_add_finding_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BugReport,
                                    contentDescription = "Registrar achado",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        SecondaryTabRow(
                            selectedTabIndex = respSubTab,
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            listOf("Formatado", "Bruto", "Cabeçalhos").forEachIndexed { idx, label ->
                                Tab(
                                    selected = respSubTab == idx,
                                    onClick = { respSubTab = idx },
                                    text = { Text(label, maxLines = 1) }
                                )
                            }
                        }

                        Column(modifier = Modifier.padding(12.dp)) {
                            if (!lastEntry.errorMessage.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = lastEntry.errorMessage,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                val isJson = JsonFormatter.looksLikeJson(lastEntry.contentType, lastEntry.responseBody)
                                when (respSubTab) {
                                    0 -> CodeBlock(
                                        title = if (isJson) "JSON Formatado" else "Corpo da Resposta",
                                        content = if (isJson) JsonFormatter.prettyPrint(lastEntry.responseBody) else lastEntry.responseBody.ifBlank { "(corpo vazio)" },
                                        isJson = isJson,
                                        onCopied = { onShowMessage("Resposta copiada") }
                                    )
                                    1 -> {
                                        val raw = buildString {
                                            appendLine("${lastEntry.protocol} ${lastEntry.statusCode} ${lastEntry.statusMessage}")
                                            if (lastEntry.responseHeaders.isNotBlank()) appendLine(lastEntry.responseHeaders)
                                            if (lastEntry.responseBody.isNotBlank()) {
                                                appendLine()
                                                append(lastEntry.responseBody)
                                            }
                                        }
                                        CodeBlock(
                                            title = "Resposta HTTP Bruta",
                                            content = raw,
                                            onCopied = { onShowMessage("Resposta bruta copiada") }
                                        )
                                    }
                                    2 -> CodeBlock(
                                        title = "Cabeçalhos da Resposta",
                                        content = lastEntry.responseHeaders.ifBlank { "(sem cabeçalhos)" },
                                        onCopied = { onShowMessage("Cabeçalhos copiados") }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
