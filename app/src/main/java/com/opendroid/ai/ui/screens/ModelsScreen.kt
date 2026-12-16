package com.opendroid.ai.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.opendroid.ai.core.llm.ProviderCatalog
import com.opendroid.ai.core.llm.providers.GenieXComputeTarget
import com.opendroid.ai.core.llm.providers.GenieXRuntime
import com.opendroid.ai.data.models.selectedModelFor
import com.opendroid.ai.ui.components.BadgeTone
import com.opendroid.ai.ui.components.HairlineCard
import com.opendroid.ai.ui.components.HairlineDivider
import com.opendroid.ai.ui.components.TelemetryBadge
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.MonoTelemetryStyle
import com.opendroid.ai.ui.viewmodel.ModelsViewModel

@Composable
fun ModelsScreen(
    viewModel: ModelsViewModel = hiltViewModel()
) {
    val colors = AppTheme.colors
    val config by viewModel.llmConfig.collectAsState()
    val telemetry by viewModel.telemetry.collectAsState()
    val localModels by viewModel.localModels.collectAsState()
    val importStatus by viewModel.importStatus.collectAsState()

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importLocalModel(uri)
    }

    val activeModelId = telemetry.activeModelId
        ?: config.selectedModelFor(ProviderCatalog.GENIEX).ifBlank {
            localModels.firstOrNull()?.name ?: "Qwen3-4B-Q4_0.gguf"
        }
    val activeSettings = viewModel.getSettingsFor(activeModelId)
    val chain = viewModel.effectiveFallbackChain(config)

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
                text = "SHARD",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            Surface(
                onClick = { picker.launch(arrayOf("*/*")) },
                shape = RoundedCornerShape(6.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.borderColor)
            ) {
                Text(
                    text = "+ Import .gguf / .litertlm",
                    style = MonoTelemetryStyle,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }
        HairlineDivider()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            importStatus?.let { status ->
                item {
                    TelemetryBadge(text = status, tone = BadgeTone.ACTIVE)
                }
            }

            // Active Runtime & Telemetry
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Active NPU Runtime",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        Text(
                            text = "nCtx ${activeSettings.nCtx} · ${telemetry.chipset}",
                            style = MonoTelemetryStyle,
                            color = colors.textSecondary
                        )
                    }
                    HairlineCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeModelId,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "GenieX · ${activeSettings.runtime.label} · ${telemetry.ramMb} MB RAM",
                                    style = MonoTelemetryStyle,
                                    color = colors.textSecondary
                                )
                            }
                            TelemetryBadge(
                                text = if (telemetry.tokensPerSec > 0.0) {
                                    String.format("%.1f t/s", telemetry.tokensPerSec)
                                } else {
                                    "Ready"
                                },
                                tone = BadgeTone.ACTIVE
                            )
                        }
                        HairlineDivider()
                        // Compute target selector (NPU / GPU / CPU)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Compute Target",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                            SegmentedOptions(
                                options = GenieXComputeTarget.entries.map { it.label },
                                selected = activeSettings.computeTarget.label,
                                onSelect = { label ->
                                    val target = GenieXComputeTarget.entries.first { it.label == label }
                                    viewModel.setComputeTarget(activeModelId, target)
                                }
                            )
                        }
                        HairlineDivider()
                        // Runtime selector (llama_cpp / qairt)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Runtime",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                            SegmentedOptions(
                                options = GenieXRuntime.entries.map { it.label },
                                selected = activeSettings.runtime.label,
                                onSelect = { label ->
                                    val runtime = GenieXRuntime.entries.first { it.label == label }
                                    viewModel.setRuntime(activeModelId, runtime)
                                }
                            )
                        }
                    }
                }
            }

            // Local GGUF / QAIRT files discovered on device
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Local Models (${localModels.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                    HairlineCard {
                        if (localModels.isEmpty()) {
                            Text(
                                text = "No .gguf or qairt bundles found in /sdcard/Download or app storage. Tap '+ Import' above.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(12.dp)
                            )
                        } else {
                            localModels.forEachIndexed { idx, file ->
                                val sizeMb = if (file.isFile) "${file.length() / (1024 * 1024)} MB" else "QAIRT"
                                val isSelected = file.name == activeModelId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.selectModelForProvider(ProviderCatalog.GENIEX, file.name)
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "$sizeMb · ${file.parentFile?.name ?: ""}",
                                            style = MonoTelemetryStyle,
                                            color = colors.textSecondary
                                        )
                                    }
                                    TelemetryBadge(
                                        text = if (isSelected) "Active" else "Use",
                                        tone = if (isSelected) BadgeTone.ACTIVE else BadgeTone.NEUTRAL
                                    )
                                }
                                if (idx < localModels.lastIndex) HairlineDivider()
                            }
                        }
                    }
                }
            }

            // Reorderable Fallback Chain
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Fallback Chain (order of execution)",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                    HairlineCard {
                        chain.forEachIndexed { index, provider ->
                            val isPrimary = index == 0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.selectActiveProvider(provider) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${index + 1}. $provider",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.textPrimary
                                    )
                                    val sub = when (provider) {
                                        ProviderCatalog.CUSTOM_OPENAI ->
                                            config.customEndpoints[provider]?.ifBlank { "No endpoint set" } ?: "Localhost / Tailscale"
                                        ProviderCatalog.GENIEX -> "HTP NPU · GGUF / QAIRT"
                                        ProviderCatalog.ON_DEVICE -> "LiteRT / AICore fallback"
                                        else -> "Emergency cloud fallback"
                                    }
                                    Text(
                                        text = sub,
                                        style = MonoTelemetryStyle,
                                        color = colors.textSecondary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TelemetryBadge(
                                        text = if (isPrimary) "Primary" else "Fallback",
                                        tone = if (isPrimary) BadgeTone.ACTIVE else BadgeTone.NEUTRAL
                                    )
                                    IconButton(
                                        onClick = { viewModel.moveFallback(index, -1) },
                                        enabled = index > 0,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ArrowUpward,
                                            contentDescription = "Move up",
                                            tint = if (index > 0) colors.textSecondary else colors.borderColor,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.moveFallback(index, 1) },
                                        enabled = index < chain.lastIndex,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ArrowDownward,
                                            contentDescription = "Move down",
                                            tint = if (index < chain.lastIndex) colors.textSecondary else colors.borderColor,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                            if (index < chain.lastIndex) HairlineDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedOptions(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(colors.background)
            .border(1.dp, colors.borderColor, RoundedCornerShape(7.dp))
    ) {
        options.forEachIndexed { idx, opt ->
            val isOn = opt == selected
            Box(
                modifier = Modifier
                    .clickable { onSelect(opt) }
                    .background(if (isOn) colors.accentCobalt.copy(alpha = 0.14f) else colors.background)
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text(
                    text = opt,
                    style = MonoTelemetryStyle,
                    color = if (isOn) colors.accentCobalt else colors.textSecondary
                )
            }
            if (idx < options.lastIndex) {
                Box(
                    modifier = Modifier
                        .size(width = 1.dp, height = 24.dp)
                        .background(colors.borderColor)
                )
            }
        }
    }
}
