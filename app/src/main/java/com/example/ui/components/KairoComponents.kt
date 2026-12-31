package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MethodDelete
import com.example.ui.theme.MethodGet
import com.example.ui.theme.MethodOther
import com.example.ui.theme.MethodPatch
import com.example.ui.theme.MethodPost
import com.example.ui.theme.MethodPut
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.SeverityCritical
import com.example.ui.theme.SeverityHigh
import com.example.ui.theme.SeverityInfo
import com.example.ui.theme.SeverityLow
import com.example.ui.theme.SeverityMedium
import com.example.ui.theme.Status2xx
import com.example.ui.theme.Status3xx
import com.example.ui.theme.Status4xx
import com.example.ui.theme.Status5xx
import com.example.ui.theme.StatusErr

fun methodColor(method: String): Color = when (method.uppercase()) {
    "GET" -> MethodGet
    "POST" -> MethodPost
    "PUT" -> MethodPut
    "PATCH" -> MethodPatch
    "DELETE" -> MethodDelete
    else -> MethodOther
}

fun statusColor(code: Int): Color = when (code) {
    in 200..299 -> Status2xx
    in 300..399 -> Status3xx
    in 400..499 -> Status4xx
    in 500..599 -> Status5xx
    else -> StatusErr
}

fun severityColor(severity: String): Color = when (severity.uppercase()) {
    "CRITICAL" -> SeverityCritical
    "HIGH" -> SeverityHigh
    "MEDIUM" -> SeverityMedium
    "LOW" -> SeverityLow
    else -> SeverityInfo
}

fun severityLabel(severity: String): String = when (severity.uppercase()) {
    "CRITICAL" -> "Crítico"
    "HIGH" -> "Alto"
    "MEDIUM" -> "Médio"
    "LOW" -> "Baixo"
    else -> "Info"
}

@Composable
fun MethodBadge(method: String, modifier: Modifier = Modifier) {
    val color = methodColor(method)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = method.uppercase(),
            style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1
        )
    }
}

@Composable
fun StatusBadge(code: Int, modifier: Modifier = Modifier, errorLabel: String = "ERR") {
    val color = statusColor(code)
    val label = if (code > 0) code.toString() else errorLabel
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1
        )
    }
}

@Composable
fun SeverityBadge(severity: String, modifier: Modifier = Modifier) {
    val color = severityColor(severity)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = severityLabel(severity),
            style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1
        )
    }
}

@Composable
fun CodeBlock(
    title: String,
    content: String,
    modifier: Modifier = Modifier,
    isJson: Boolean = false,
    onCopied: (() -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    val keyColor = MaterialTheme.colorScheme.secondary
    val stringColor = Status2xx
    val numberColor = Status4xx
    val keywordColor = MaterialTheme.colorScheme.primary
    val baseColor = MaterialTheme.colorScheme.onSurface

    val highlighted = remember(content, isJson, keyColor, stringColor, numberColor, keywordColor, baseColor) {
        if (isJson && content.length <= 20_000) {
            highlightJson(content, keyColor, stringColor, numberColor, keywordColor, baseColor)
        } else {
            AnnotatedString(content)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(content))
                        onCopied?.invoke()
                    },
                    modifier = Modifier.testTag("copy_code_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copiar conteúdo",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    Text(
                        text = highlighted,
                        style = MonoCodeStyle.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

private fun highlightJson(
    text: String,
    keyColor: Color,
    stringColor: Color,
    numberColor: Color,
    keywordColor: Color,
    baseColor: Color
): AnnotatedString = buildAnnotatedString {
    append(text)
    addStyle(SpanStyle(color = baseColor), 0, text.length)
    val keyRegex = Regex(""""(\\.|[^"\\])*"\s*:""")
    keyRegex.findAll(text).forEach { m ->
        val colonIdx = m.value.lastIndexOf(':')
        addStyle(SpanStyle(color = keyColor, fontWeight = FontWeight.Medium), m.range.first, m.range.first + colonIdx)
    }
    val strValRegex = Regex(""":\s*"(\\.|[^"\\])*"""")
    strValRegex.findAll(text).forEach { m ->
        val quoteIdx = m.value.indexOf('"')
        addStyle(SpanStyle(color = stringColor), m.range.first + quoteIdx, m.range.last + 1)
    }
    val numRegex = Regex("""(?<=[:\[,\s])-?\d+(\.\d+)?([eE][+-]?\d+)?(?=[,\]\}\s]|$)""")
    numRegex.findAll(text).forEach { m ->
        addStyle(SpanStyle(color = numberColor), m.range.first, m.range.last + 1)
    }
    val boolRegex = Regex("""\b(true|false|null)\b""")
    boolRegex.findAll(text).forEach { m ->
        addStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
    }
}

@Composable
fun WorkbenchEmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    showArtwork: Boolean = false,
    actions: @Composable () -> Unit = {}
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_workbench_1798724616537)
    } else {
        null
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (showArtwork) {
            AsyncImage(
                model = R.drawable.img_empty_workbench_1798724616537,
                contentDescription = "Ilustração de fluxo de requisições HTTP",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(16.dp))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                        RoundedCornerShape(16.dp)
                    )
            )
            Spacer(modifier = Modifier.height(20.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        actions()
    }
}

@Composable
fun KairoBrandHeader(
    title: String,
    subtitle: String? = null,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        trailing()
    }
}
