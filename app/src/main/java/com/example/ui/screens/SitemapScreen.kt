package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.HttpEntryEntity
import com.example.domain.SitemapNode
import com.example.ui.components.KairoBrandHeader
import com.example.ui.components.MethodBadge
import com.example.ui.components.WorkbenchEmptyState
import com.example.ui.components.statusColor
import com.example.ui.theme.MonoSmallStyle

@Composable
fun SitemapScreen(
    nodes: List<SitemapNode>,
    onInspectEntry: (HttpEntryEntity) -> Unit,
    onOpenInReplay: (HttpEntryEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val expandedMap = remember { mutableStateMapOf<String, Boolean>() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        KairoBrandHeader(
            title = "Sitemap",
            subtitle = if (nodes.isEmpty()) "Nenhum host descoberto" else "${nodes.size} host(s) mapeado(s)"
        )

        if (nodes.isEmpty()) {
            WorkbenchEmptyState(
                title = "Mapa de endpoints vazio",
                subtitle = "Conforme você executa requisições no Replay, o Kairo organiza automaticamente hosts, rotas e métodos nesta árvore.",
                showArtwork = true
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                nodes.forEach { hostNode ->
                    item(key = hostNode.id) {
                        SitemapNodeTree(
                            node = hostNode,
                            depth = 0,
                            expandedMap = expandedMap,
                            onInspectEntry = onInspectEntry,
                            onOpenInReplay = onOpenInReplay
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SitemapNodeTree(
    node: SitemapNode,
    depth: Int,
    expandedMap: MutableMap<String, Boolean>,
    onInspectEntry: (HttpEntryEntity) -> Unit,
    onOpenInReplay: (HttpEntryEntity) -> Unit
) {
    val isExpanded = expandedMap[node.id] ?: (depth == 0)
    val indent = (depth * 14).dp

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = indent)
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                    if (node.children.isNotEmpty()) {
                        expandedMap[node.id] = !isExpanded
                    } else {
                        node.entries.firstOrNull()?.let(onInspectEntry)
                    }
                }
                .testTag("sitemap_node_${node.id}"),
            shape = RoundedCornerShape(10.dp),
            color = if (node.isHost) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (node.isHost) Icons.Outlined.Public else Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = if (node.isHost) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = node.label,
                        style = MonoSmallStyle.copy(
                            fontWeight = if (node.isHost) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusColor(node.latestStatus))
                        )
                        Text(
                            text = "${node.entryCount} req",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        node.methods.take(3).forEach { method ->
                            MethodBadge(method)
                        }
                    }
                }
                if (node.entries.isNotEmpty() && !node.isHost) {
                    IconButton(onClick = { onOpenInReplay(node.entries.first()) }) {
                        Icon(
                            imageVector = Icons.Outlined.Replay,
                            contentDescription = "Abrir no Replay",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (node.children.isNotEmpty()) {
                    IconButton(onClick = { expandedMap[node.id] = !isExpanded }) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (isExpanded) "Recolher" else "Expandir",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (isExpanded) {
            node.children.forEach { child ->
                SitemapNodeTree(
                    node = child,
                    depth = (depth + 1).coerceAtMost(5),
                    expandedMap = expandedMap,
                    onInspectEntry = onInspectEntry,
                    onOpenInReplay = onOpenInReplay
                )
            }
        }
    }
}
