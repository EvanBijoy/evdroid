package com.opendroid.ai.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.opendroid.ai.core.memory.graph.MemoryTier
import com.opendroid.ai.data.models.MemoryType
import com.opendroid.ai.ui.components.BadgeTone
import com.opendroid.ai.ui.components.HairlineCard
import com.opendroid.ai.ui.components.HairlineDivider
import com.opendroid.ai.ui.components.TelemetryBadge
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.MonoTelemetryStyle
import com.opendroid.ai.ui.viewmodel.MemoryViewModel

private enum class MemoryFilter(val label: String) {
    ALL("All"),
    WORKING("Working"),
    FACTS("Facts"),
    ROUTINES("Routines"),
    VAULT("Vault")
}

@Composable
fun MemoryScreen(
    viewModel: MemoryViewModel = hiltViewModel(),
    onReadAndRememberScreen: () -> Unit = {}
) {
    val colors = AppTheme.colors
    val memories by viewModel.memoriesList.collectAsState()
    val graph by viewModel.knowledgeGraph.collectAsState()
    val macros by viewModel.macrosList.collectAsState()

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(MemoryFilter.ALL) }

    val q = query.trim().lowercase()

    val filteredMemories = remember(memories, q, filter) {
        memories.filter { mem ->
            val matchesFilter = when (filter) {
                MemoryFilter.ALL -> true
                MemoryFilter.WORKING -> mem.type == MemoryType.WORKING
                MemoryFilter.FACTS -> mem.type == MemoryType.SEMANTIC || mem.type == MemoryType.EPISODIC
                MemoryFilter.ROUTINES -> mem.type == MemoryType.PROCEDURAL
                MemoryFilter.VAULT -> false
            }
            val matchesQuery = q.isEmpty() ||
                mem.key.lowercase().contains(q) ||
                mem.value.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    val filteredGraphNodes = remember(graph, q, filter) {
        graph.nodes.values.filter { node ->
            val matchesFilter = when (filter) {
                MemoryFilter.ALL -> true
                MemoryFilter.WORKING -> node.tier == MemoryTier.TEMPORARY
                MemoryFilter.FACTS -> node.tier == MemoryTier.LONG_TERM
                MemoryFilter.ROUTINES -> node.tier == MemoryTier.LEARNED_PATTERN
                MemoryFilter.VAULT -> node.tier == MemoryTier.SENSITIVE
            }
            val matchesQuery = q.isEmpty() ||
                node.label.lowercase().contains(q) ||
                node.summary.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "ENGRAM",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onReadAndRememberScreen,
                    shape = RoundedCornerShape(6.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.borderColor)
                ) {
                    Text(
                        text = "Read & Remember",
                        style = MonoTelemetryStyle,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                TelemetryBadge(text = "AES-GCM", tone = BadgeTone.NEUTRAL)
            }
        }
        HairlineDivider()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Search box
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderColor, RoundedCornerShape(9.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Search memory",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search 4-tier Room memory…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.accentCobalt),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Tier filter pills
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryFilter.entries.forEach { item ->
                        val selected = item == filter
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) colors.cardBackground else colors.surface)
                                .border(
                                    1.dp,
                                    if (selected) colors.textSecondary else colors.borderColor,
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable { filter = item }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) colors.textPrimary else colors.textSecondary
                            )
                        }
                    }
                }
            }

            // Knowledge Graph & Vault Entries
            if (filteredGraphNodes.isNotEmpty()) {
                item {
                    HairlineCard {
                        filteredGraphNodes.forEachIndexed { idx, node ->
                            val isVault = node.tier == MemoryTier.SENSITIVE
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = node.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = if (isVault) "Keystore AES-256-GCM · Encrypted" else node.summary,
                                        style = MonoTelemetryStyle,
                                        color = colors.textSecondary,
                                        maxLines = 2
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TelemetryBadge(
                                        text = when (node.tier) {
                                            MemoryTier.TEMPORARY -> "Working"
                                            MemoryTier.LONG_TERM -> "Fact"
                                            MemoryTier.LEARNED_PATTERN -> "Routine"
                                            MemoryTier.SENSITIVE -> "Vault"
                                        },
                                        tone = if (isVault) BadgeTone.GUARDRAIL else BadgeTone.NEUTRAL
                                    )
                                    IconButton(
                                        onClick = { viewModel.deleteKnowledgeNode(node.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete",
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                            if (idx < filteredGraphNodes.lastIndex) HairlineDivider()
                        }
                    }
                }
            }

            // Room Memories
            if (filteredMemories.isNotEmpty()) {
                item {
                    HairlineCard {
                        filteredMemories.forEachIndexed { idx, mem ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mem.key,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = mem.value,
                                        style = MonoTelemetryStyle,
                                        color = colors.textSecondary,
                                        maxLines = 2
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TelemetryBadge(text = mem.type.name.lowercase().replaceFirstChar { it.uppercase() })
                                    IconButton(
                                        onClick = { viewModel.deleteMemory(mem.key) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete",
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                            if (idx < filteredMemories.lastIndex) HairlineDivider()
                        }
                    }
                }
            }

            if (filteredMemories.isEmpty() && filteredGraphNodes.isEmpty() && macros.isEmpty()) {
                item {
                    HairlineCard {
                        Text(
                            text = "No entries in this memory tier yet. Use 'Read & Remember' or run commands to populate Room memory.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }
    }
}
