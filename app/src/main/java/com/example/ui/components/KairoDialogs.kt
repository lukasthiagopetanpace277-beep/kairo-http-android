package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.FindingEntity
import com.example.data.local.ScopeRuleEntity
import com.example.ui.theme.MonoSmallStyle

@Composable
fun ImportCurlDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var curlInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importar comando cURL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Cole um comando curl com URL, -X, -H ou -d para abrir diretamente no Replay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = curlInput,
                    onValueChange = {
                        curlInput = it
                        errorMsg = null
                    },
                    textStyle = MonoSmallStyle,
                    placeholder = { Text("curl -X GET 'https://httpbin.org/get'") },
                    minLines = 5,
                    maxLines = 10,
                    isError = errorMsg != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_curl_input")
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (curlInput.isBlank()) {
                        errorMsg = "Cole um comando cURL válido."
                    } else {
                        onImport(curlInput)
                    }
                },
                modifier = Modifier.testTag("import_curl_confirm")
            ) {
                Text("Importar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindingEditorDialog(
    initial: FindingEntity? = null,
    prefillHost: String = "",
    prefillPath: String = "",
    prefillEntryId: Long? = null,
    onDismiss: () -> Unit,
    onSave: (FindingEntity) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var severity by remember { mutableStateOf(initial?.severity ?: "MEDIUM") }
    var status by remember { mutableStateOf(initial?.status ?: "OPEN") }
    var category by remember { mutableStateOf(initial?.category ?: "API") }
    var host by remember { mutableStateOf(initial?.host ?: prefillHost) }
    var path by remember { mutableStateOf(initial?.path ?: prefillPath) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var remediation by remember { mutableStateOf(initial?.remediation.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    val severities = listOf("CRITICAL", "HIGH", "MEDIUM", "LOW", "INFO")
    val statuses = listOf("OPEN" to "Aberto", "VERIFIED" to "Verificado", "RESOLVED" to "Resolvido")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Registrar achado" else "Editar achado") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        error = null
                    },
                    label = { Text("Título") },
                    isError = error != null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("finding_title_input")
                )
                if (error != null) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Text("Severidade", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    severities.forEach { sev ->
                        FilterChip(
                            selected = severity == sev,
                            onClick = { severity = sev },
                            label = { Text(severityLabel(sev), maxLines = 1) }
                        )
                    }
                }
                Text("Status", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    statuses.forEach { (code, label) ->
                        FilterChip(
                            selected = status == code,
                            onClick = { status = code },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Categoria (ex: Cabeçalhos, Auth, API)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Host") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("Rota / Path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descrição técnica") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = remediation,
                    onValueChange = { remediation = it },
                    label = { Text("Recomendação / Correção") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isBlank()) {
                        error = "Informe um título."
                    } else {
                        onSave(
                            FindingEntity(
                                id = initial?.id ?: 0,
                                title = title.trim(),
                                severity = severity,
                                category = category.trim().ifBlank { "API" },
                                status = status,
                                host = host.trim(),
                                path = path.trim(),
                                requestEntryId = initial?.requestEntryId ?: prefillEntryId,
                                description = description.trim(),
                                remediation = remediation.trim(),
                                createdAt = initial?.createdAt ?: System.currentTimeMillis()
                            )
                        )
                    }
                },
                modifier = Modifier.testTag("finding_save_button")
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun ScopeRuleDialog(
    initial: ScopeRuleEntity? = null,
    onDismiss: () -> Unit,
    onSave: (ScopeRuleEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var pattern by remember { mutableStateOf(initial?.pattern.orEmpty()) }
    var isInScope by remember { mutableStateOf(initial?.isInScope ?: true) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nova regra de escopo" else "Editar regra") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pattern,
                    onValueChange = {
                        pattern = it
                        error = null
                    },
                    label = { Text("Padrão de host (ex: *.minhaapi.com)") },
                    isError = error != null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scope_pattern_input")
                )
                if (error != null) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isInScope) "Incluir no escopo" else "Excluir do escopo",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (isInScope) "Permitido nas visualizações filtradas" else "Sempre ignorado quando ativo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isInScope, onCheckedChange = { isInScope = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pattern.isBlank()) {
                        error = "Informe um padrão de host."
                    } else {
                        onSave(
                            ScopeRuleEntity(
                                id = initial?.id ?: 0,
                                name = name.trim().ifBlank { pattern.trim() },
                                pattern = pattern.trim(),
                                isInScope = isInScope,
                                isEnabled = initial?.isEnabled ?: true,
                                createdAt = initial?.createdAt ?: System.currentTimeMillis()
                            )
                        )
                    }
                },
                modifier = Modifier.testTag("scope_save_button")
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun SaveFilterDialog(
    query: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Salvar filtro HTTPQL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = query,
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do filtro") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_filter_name_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onSave(name.trim()) },
                enabled = name.isNotBlank()
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
