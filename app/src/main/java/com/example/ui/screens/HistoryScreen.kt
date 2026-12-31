package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.HttpEntryEntity
import com.example.domain.FormatUtils
import com.example.domain.HttpqlParser
import com.example.ui.components.KairoBrandHeader
import com.example.ui.components.MethodBadge
import com.example.ui.components.StatusBadge
import com.example.ui.components.WorkbenchEmptyState
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.Status2xx
import com.example.ui.theme.Status4xx
import com.example.ui.theme.StatusErr
import com.example.ui.viewmodel.HistoryQuickFilter
import com.example.ui.viewmodel.HistoryUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    uiState: HistoryUiState,
    selectedEntryId: Long?,
    onQueryChange: (String) -> Unit,
    onQuickFilterChange: (HistoryQuickFilter) -> Unit,
    onEntryClick: (HttpEntryEntity) -> Unit,
    onToggleFavorite: (HttpEntryEntity) -> Unit,
    onSaveFilter: (String, String) -> Unit,
    onDeleteSavedFilter: (com.example.data.local.SavedFilterEntity) -> Unit,
    onNewRequest: () -> Unit,
    onImportCurl: () -> Unit,
    onClearHistory: () -> Unit,
    onShowSaveFilterDialog: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showChips by remember { mutableStateOf(false) }
    var showSavedMenu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        KairoBrandHeader(
            title = "Histórico HTTP",
            subtitle = if (uiState.totalCount == 0) "Bancada pronta" else "${uiState.entries.size} de ${uiState.totalCount} requisições",
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onImportCurl,
                        modifier = Modifier.testTag("history_import_curl_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Code,
                            contentDescription = "Importar cURL",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (uiState.totalCount > 0) {
                        IconButton(
                            onClick = { confirmClear = true },
                            modifier = Modifier.testTag("history_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteSweep,
                                contentDescription = "Limpar histórico",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        )

        // HTTPQL Query Bar (Caido signature)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = uiState.query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MonoSmallStyle,
                isError = uiState.queryError != null,
                placeholder = {
                    Text(
                        text = "HTTPQL: resp.code.gte:400 AND req.host.cont:\"api\"",
                        style = MonoSmallStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (uiState.queryError != null) StatusErr else Status2xx)
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (uiState.query.isNotBlank()) {
                            IconButton(
                                onClick = { onShowSaveFilterDialog(uiState.query) },
                                modifier = Modifier.testTag("httpql_save_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BookmarkBorder,
                                    contentDescription = "Salvar filtro",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onQueryChange("") },
                                modifier = Modifier.testTag("httpql_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Clear,
                                    contentDescription = "Limpar filtro",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = {
                                    if (uiState.savedFilters.isNotEmpty()) {
                                        showSavedMenu = true
                                    } else {
                                        showChips = !showChips
                                    }
                                },
                                modifier = Modifier.testTag("httpql_toggle_chips_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FilterList,
                                    contentDescription = "Operadores HTTPQL",
                                    tint = if (showChips) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showSavedMenu,
                                onDismissRequest = { showSavedMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Operadores rápidos") },
                                    onClick = {
                                        showSavedMenu = false
                                        showChips = !showChips
                                    }
                                )
                                HorizontalDivider()
                                uiState.savedFilters.forEach { sf ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(sf.name, style = MaterialTheme.typography.titleSmall)
                                                Text(sf.query, style = MonoSmallStyle, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                                            }
                                        },
                                        onClick = {
                                            onQueryChange(sf.query)
                                            showSavedMenu = false
                                        },
                                        trailingIcon = {
                                            IconButton(onClick = { onDeleteSavedFilter(sf) }) {
                                                Icon(Icons.Outlined.Clear, contentDescription = "Remover filtro", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("httpql_input")
            )

            if (uiState.queryError != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = uiState.queryError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            AnimatedVisibility(visible = showChips) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HttpqlParser.quickChips.forEach { chip ->
                        AssistChip(
                            onClick = {
                                val next = if (uiState.query.isBlank()) chip else "${uiState.query.trim()} AND $chip"
                                onQueryChange(next)
                            },
                            label = { Text(chip, style = MonoSmallStyle, maxLines = 1) }
                        )
                    }
                }
            }

            // Quick scope / starred tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HistoryQuickFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = uiState.quickFilter == filter,
                        onClick = { onQuickFilterChange(filter) },
                        label = { Text(filter.label, maxLines = 1) },
                        modifier = Modifier.testTag("history_chip_${filter.name.lowercase()}")
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (uiState.totalCount == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    WorkbenchEmptyState(
                        title = "Nenhuma requisição registrada",
                        subtitle = "Envie requisições reais no Replay ou importe um comando cURL para inspecionar cabeçalhos, corpos JSON e latência.",
                        showArtwork = true,
                        actions = {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onNewRequest,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("history_empty_new_button")
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Nova requisição")
                                }
                                OutlinedButton(
                                    onClick = onImportCurl,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("history_empty_curl_button")
                                ) {
                                    Text("Importar cURL")
                                }
                            }
                        }
                    )
                }
            }
        } else if (uiState.entries.isEmpty()) {
            WorkbenchEmptyState(
                title = "Nenhum resultado",
                subtitle = "Nenhuma requisição corresponde ao filtro HTTPQL ou ao escopo selecionado.",
                showArtwork = false,
                actions = {
                    OutlinedButton(
                        onClick = {
                            onQueryChange("")
                            onQuickFilterChange(HistoryQuickFilter.ALL)
                        }
                    ) {
                        Text("Limpar filtros")
                    }
                }
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(uiState.entries, key = { it.id }) { entry ->
                    HistoryEntryCard(
                        entry = entry,
                        isSelected = entry.id == selectedEntryId,
                        onClick = { onEntryClick(entry) },
                        onToggleFavorite = { onToggleFavorite(entry) }
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Limpar histórico HTTP?") },
            text = { Text("Todas as requisições salvas localmente serão removidas.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClear = false
                        onClearHistory()
                    }
                ) {
                    Text("Limpar")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun HistoryEntryCard(
    entry: HttpEntryEntity,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val timeStr = remember(entry.timestamp) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestamp))
    }
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("history_entry_${entry.id}"),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MethodBadge(entry.method)
                    StatusBadge(entry.statusCode)
                    Text(
                        text = FormatUtils.formatDuration(entry.durationMs),
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = "• ${FormatUtils.formatBytes(entry.responseSizeBytes)}",
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Text(
                    text = "${entry.path}${if (entry.query.isNotEmpty()) "?${entry.query}" else ""}",
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = entry.host.ifBlank { entry.url },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = timeStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.testTag("history_fav_${entry.id}")
            ) {
                Icon(
                    imageVector = if (entry.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                    contentDescription = "Favoritar",
                    tint = if (entry.isFavorite) Status4xx else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
