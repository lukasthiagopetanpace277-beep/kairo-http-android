package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.domain.ConvertTool
import com.example.domain.ConverterEngine
import com.example.ui.components.CodeBlock
import com.example.ui.components.KairoBrandHeader
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.Status2xx
import com.example.ui.theme.Status4xx
import com.example.ui.theme.StatusErr

@Composable
fun ConvertScreen(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val categories = remember { ConvertTool.entries.map { it.category }.distinct() }
    var selectedCategory by remember { mutableStateOf(categories.first()) }
    var selectedTool by remember { mutableStateOf(ConvertTool.BASE64_ENCODE) }
    var input by remember { mutableStateOf("") }

    val toolsInCategory = remember(selectedCategory) {
        ConvertTool.entries.filter { it.category == selectedCategory }
    }
    val result = remember(input, selectedTool) {
        ConverterEngine.transform(input, selectedTool)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        KairoBrandHeader(
            title = "Conversor",
            subtitle = "Codificação, Hash, JSON e JWT offline"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Category pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = {
                            selectedCategory = cat
                            val first = ConvertTool.entries.first { it.category == cat }
                            selectedTool = first
                        },
                        label = { Text(cat, maxLines = 1) },
                        modifier = Modifier.testTag("convert_cat_$cat")
                    )
                }
            }

            // Tool pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                toolsInCategory.forEach { tool ->
                    FilterChip(
                        selected = selectedTool == tool,
                        onClick = { selectedTool = tool },
                        label = { Text(tool.label, maxLines = 1) },
                        modifier = Modifier.testTag("convert_tool_${tool.name.lowercase()}")
                    )
                }
            }

            // Input
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                textStyle = MonoCodeStyle,
                label = { Text("Entrada") },
                placeholder = {
                    Text(
                        when (selectedTool) {
                            ConvertTool.JWT_DECODE -> "Cole um token JWT (eyJhbGci...)"
                            ConvertTool.TIMESTAMP -> "Ex: 1735689600 ou 2025-01-01T00:00:00Z"
                            ConvertTool.JSON_FORMAT, ConvertTool.JSON_MINIFY -> "{\"status\":\"ok\"}"
                            else -> "Digite ou cole o conteúdo para transformar"
                        },
                        style = MonoSmallStyle
                    )
                },
                trailingIcon = {
                    if (input.isNotEmpty()) {
                        IconButton(onClick = { input = "" }) {
                            Icon(Icons.Outlined.Clear, contentDescription = "Limpar entrada")
                        }
                    }
                },
                minLines = 5,
                maxLines = 10,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("convert_input")
            )

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        if (!result.isError && result.output.isNotEmpty()) {
                            input = result.output
                        }
                    },
                    enabled = !result.isError && result.output.isNotEmpty(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("convert_swap_button")
                ) {
                    Icon(Icons.Outlined.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Usar saída")
                }
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(result.output))
                        onShowMessage("Saída copiada")
                    },
                    enabled = result.output.isNotEmpty(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("convert_copy_button")
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copiar")
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "${input.length} chars",
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Optional JWT status badge
            if (result.badge != null) {
                val badgeColor = when {
                    result.badge.contains("EXPIRADO") -> StatusErr
                    result.badge.contains("VÁLIDO") -> Status2xx
                    else -> Status4xx
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.14f)
                ) {
                    Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(
                            text = result.badge,
                            style = MonoSmallStyle,
                            color = badgeColor
                        )
                    }
                }
            }

            // Output
            if (result.isError) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = result.output,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                CodeBlock(
                    title = "Saída — ${selectedTool.label}",
                    content = result.output.ifEmpty { "O resultado aparecerá aqui instantaneamente." },
                    isJson = selectedTool == ConvertTool.JSON_FORMAT || selectedTool == ConvertTool.JWT_DECODE,
                    onCopied = { onShowMessage("Saída copiada") }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
