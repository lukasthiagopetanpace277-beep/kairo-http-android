package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.MatchReplaceRuleEntity
import com.example.data.local.WorkflowRuleEntity
import com.example.domain.MatchReplaceEngine
import com.example.domain.RulePackCodec
import com.example.domain.WorkflowEngine
import com.example.ui.components.CodeBlock
import com.example.ui.components.SeverityBadge
import com.example.ui.components.WorkbenchEmptyState
import com.example.ui.components.severityLabel
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.Status2xx

@Composable
fun MatchReplaceTab(
    rules: List<MatchReplaceRuleEntity>,
    onSave: (MatchReplaceRuleEntity) -> Unit,
    onToggle: (MatchReplaceRuleEntity) -> Unit,
    onDelete: (MatchReplaceRuleEntity) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MatchReplaceRuleEntity?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Match & Replace", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Aplicado automaticamente nas requisições do Replay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    editing = null
                    showDialog = true
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("mr_new_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Regra")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (rules.isEmpty()) {
            WorkbenchEmptyState(
                title = "Nenhuma regra Match & Replace",
                subtitle = "Substitua cabeçalhos, URLs ou trechos do corpo em requisições e respostas do Replay automaticamente."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(rules, key = { it.id }) { rule ->
                    val targetLabel = MatchReplaceEngine.targets.firstOrNull { it.first == rule.target }?.second ?: rule.target
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                editing = rule
                                showDialog = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FindReplace,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(rule.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(
                                    text = "$targetLabel${if (rule.isRegex) " • REGEX" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = "${rule.matchPattern}  →  ${rule.replacement.ifEmpty { "(vazio)" }}",
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(checked = rule.isEnabled, onCheckedChange = { onToggle(rule) })
                            IconButton(onClick = { onDelete(rule) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Remover regra", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        MatchReplaceEditorDialog(
            initial = editing,
            onDismiss = { showDialog = false },
            onSave = {
                onSave(it)
                showDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MatchReplaceEditorDialog(
    initial: MatchReplaceRuleEntity?,
    onDismiss: () -> Unit,
    onSave: (MatchReplaceRuleEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var target by remember { mutableStateOf(initial?.target ?: "REQ_HEADER") }
    var pattern by remember { mutableStateOf(initial?.matchPattern.orEmpty()) }
    var replacement by remember { mutableStateOf(initial?.replacement.orEmpty()) }
    var isRegex by remember { mutableStateOf(initial?.isRegex ?: false) }
    var sample by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val previewResult = remember(sample, pattern, replacement, isRegex) {
        if (sample.isEmpty() || pattern.isEmpty()) null
        else MatchReplaceEngine.preview(sample, pattern, replacement, isRegex)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nova regra M&R" else "Editar regra M&R") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome da regra") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Alvo", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MatchReplaceEngine.targets.forEach { (code, label) ->
                        FilterChip(
                            selected = target == code,
                            onClick = { target = code },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
                OutlinedTextField(
                    value = pattern,
                    onValueChange = {
                        pattern = it
                        error = null
                    },
                    label = { Text(if (isRegex) "Regex de busca" else "Texto de busca") },
                    textStyle = MonoSmallStyle,
                    isError = error != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mr_pattern_input")
                )
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    label = { Text("Substituir por") },
                    textStyle = MonoSmallStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mr_replacement_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Usar Regex", style = MaterialTheme.typography.titleSmall)
                    Switch(checked = isRegex, onCheckedChange = { isRegex = it })
                }
                OutlinedTextField(
                    value = sample,
                    onValueChange = { sample = it },
                    label = { Text("Prévia rápida (opcional)") },
                    textStyle = MonoSmallStyle,
                    modifier = Modifier.fillMaxWidth()
                )
                previewResult?.let { res ->
                    res.fold(
                        onSuccess = {
                            Text(
                                text = "Resultado: $it",
                                style = MonoSmallStyle,
                                color = Status2xx
                            )
                        },
                        onFailure = {
                            Text(
                                text = it.message ?: "Regex inválida",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    )
                }
                if (error != null) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pattern.isEmpty()) {
                        error = "Informe o texto ou padrão de busca."
                    } else if (isRegex && runCatching { Regex(pattern) }.isFailure) {
                        error = "Expressão regular inválida."
                    } else {
                        onSave(
                            MatchReplaceRuleEntity(
                                id = initial?.id ?: 0,
                                name = name.trim().ifBlank { "Regra M&R" },
                                target = target,
                                matchPattern = pattern,
                                replacement = replacement,
                                isRegex = isRegex,
                                isEnabled = initial?.isEnabled ?: true,
                                priority = initial?.priority ?: 0,
                                createdAt = initial?.createdAt ?: System.currentTimeMillis()
                            )
                        )
                    }
                },
                modifier = Modifier.testTag("mr_save_button")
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
fun WorkflowsTab(
    workflows: List<WorkflowRuleEntity>,
    onSave: (WorkflowRuleEntity) -> Unit,
    onToggle: (WorkflowRuleEntity) -> Unit,
    onDelete: (WorkflowRuleEntity) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<WorkflowRuleEntity?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Workflows declarativos", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Regras sem código executadas após cada resposta do Replay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    editing = null
                    showDialog = true
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("wf_new_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Novo")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (workflows.isEmpty()) {
            WorkbenchEmptyState(
                title = "Nenhum workflow configurado",
                subtitle = "Automatize notas, favoritos e criação de achados quando uma resposta atender a uma condição (ex: header ausente ou status >= 500)."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(workflows, key = { it.id }) { wf ->
                    val condLabel = WorkflowEngine.conditionTypes.firstOrNull { it.first == wf.conditionType }?.second ?: wf.conditionType
                    val actLabel = WorkflowEngine.actionTypes.firstOrNull { it.first == wf.actionType }?.second ?: wf.actionType
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                editing = wf
                                showDialog = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoFixHigh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(wf.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                                    if (wf.actionType == "CREATE_FINDING") {
                                        SeverityBadge(wf.findingSeverity)
                                    }
                                }
                                Text(
                                    text = "SE $condLabel ${wf.conditionValue} → $actLabel",
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Execuções: ${wf.runCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Switch(checked = wf.isEnabled, onCheckedChange = { onToggle(wf) })
                            IconButton(onClick = { onDelete(wf) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Remover workflow", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        WorkflowEditorDialog(
            initial = editing,
            onDismiss = { showDialog = false },
            onSave = {
                onSave(it)
                showDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkflowEditorDialog(
    initial: WorkflowRuleEntity?,
    onDismiss: () -> Unit,
    onSave: (WorkflowRuleEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var condType by remember { mutableStateOf(initial?.conditionType ?: "STATUS_GTE") }
    var condVal by remember { mutableStateOf(initial?.conditionValue ?: "400") }
    var actType by remember { mutableStateOf(initial?.actionType ?: "ADD_NOTE") }
    var actVal by remember { mutableStateOf(initial?.actionValue.orEmpty()) }
    var severity by remember { mutableStateOf(initial?.findingSeverity ?: "MEDIUM") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Novo workflow" else "Editar workflow") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Condição", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WorkflowEngine.conditionTypes.forEach { (code, label) ->
                        FilterChip(
                            selected = condType == code,
                            onClick = { condType = code },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
                if (condType != "ALL") {
                    OutlinedTextField(
                        value = condVal,
                        onValueChange = { condVal = it },
                        label = {
                            Text(
                                when (condType) {
                                    "HEADER_MISSING" -> "Nome do cabeçalho (ex: Content-Security-Policy)"
                                    "STATUS_GTE", "STATUS_EQ" -> "Código HTTP (ex: 500)"
                                    else -> "Valor"
                                }
                            )
                        },
                        textStyle = MonoSmallStyle,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text("Ação", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WorkflowEngine.actionTypes.forEach { (code, label) ->
                        FilterChip(
                            selected = actType == code,
                            onClick = { actType = code },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
                if (actType != "STAR") {
                    OutlinedTextField(
                        value = actVal,
                        onValueChange = { actVal = it },
                        label = { Text("Texto/Título ({host}, {path}, {status})") },
                        textStyle = MonoSmallStyle,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (actType == "CREATE_FINDING") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("CRITICAL", "HIGH", "MEDIUM", "LOW", "INFO").forEach { sev ->
                            FilterChip(
                                selected = severity == sev,
                                onClick = { severity = sev },
                                label = { Text(severityLabel(sev), maxLines = 1) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        WorkflowRuleEntity(
                            id = initial?.id ?: 0,
                            name = name.trim().ifBlank { "Workflow" },
                            conditionType = condType,
                            conditionValue = condVal.trim(),
                            actionType = actType,
                            actionValue = actVal.trim(),
                            findingSeverity = severity,
                            isEnabled = initial?.isEnabled ?: true,
                            runCount = initial?.runCount ?: 0,
                            createdAt = initial?.createdAt ?: System.currentTimeMillis()
                        )
                    )
                }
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
fun RulePacksTab(
    onExportJson: (String) -> String,
    onImportJson: (String) -> Boolean,
    onShowMessage: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var packName by remember { mutableStateOf("Meu Pacote Kairo") }
    var importText by remember { mutableStateOf("") }
    var exportedPreview by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pacotes de regras (Extensões seguras)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Compartilhe e importe extensões declarativas em JSON (Match & Replace, Workflows, Escopos e filtros HTTPQL) sem carregar código executável externo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Export current rules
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
                Text("Exportar regras atuais", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = packName,
                    onValueChange = { packName = it },
                    label = { Text("Nome do pacote") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val json = onExportJson(packName)
                            exportedPreview = json
                            clipboard.setText(AnnotatedString(json))
                            onShowMessage("Pacote JSON copiado")
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Gerar e copiar")
                    }
                    OutlinedButton(
                        onClick = {
                            val tpl = RulePackCodec.starterTemplateJson
                            importText = tpl
                            onShowMessage("Modelo carregado abaixo")
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Carregar modelo")
                    }
                }
                if (exportedPreview.isNotBlank()) {
                    CodeBlock(
                        title = "JSON Exportado",
                        content = exportedPreview,
                        isJson = true,
                        onCopied = { onShowMessage("JSON copiado") }
                    )
                }
            }
        }

        // Import JSON pack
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
                Text("Importar pacote JSON", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    textStyle = MonoCodeStyle,
                    placeholder = { Text("{\"format\": \"kairo-rule-pack\", ...}", style = MonoSmallStyle) },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pack_import_input")
                )
                Button(
                    onClick = {
                        if (onImportJson(importText)) {
                            importText = ""
                        }
                    },
                    enabled = importText.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("pack_import_button")
                ) {
                    Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Validar e importar")
                }
            }
        }
    }
}
