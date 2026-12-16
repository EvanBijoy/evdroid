package com.opendroid.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.opendroid.ai.core.agent.AgentState
import com.opendroid.ai.core.llm.providers.GenieXTelemetry
import com.opendroid.ai.data.models.ChatMessage
import com.opendroid.ai.data.models.resolvedAutoMode
import com.opendroid.ai.ui.components.BadgeTone
import com.opendroid.ai.ui.components.CapriPerchSprite
import com.opendroid.ai.ui.components.CapriSpriteState
import com.opendroid.ai.ui.components.HairlineCard
import com.opendroid.ai.ui.components.HairlineDivider
import com.opendroid.ai.ui.components.TelemetryBadge
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.MonoTelemetryStyle
import com.opendroid.ai.ui.viewmodel.ChatViewModel

@Composable
fun CommandScreen(
    viewModel: ChatViewModel,
    telemetry: GenieXTelemetry,
    isListening: Boolean,
    onToggleVoice: () -> Unit
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val messages by viewModel.conversationHistory.collectAsState()
    val agentState by viewModel.visibleAgentState.collectAsState()
    val llmConfig by viewModel.llmConfig.collectAsState()
    val chatError by viewModel.chatError.collectAsState()

    var input by remember { mutableStateOf("") }
    var timelineExpanded by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, agentState) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .imePadding()
    ) {
        // Minimal editorial top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "CAPRI // LINK",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val autoMode = llmConfig.resolvedAutoMode()
                Surface(
                    onClick = { viewModel.cycleAutoMode() },
                    shape = RoundedCornerShape(5.dp),
                    color = if (autoMode == com.opendroid.ai.data.models.AutoMode.YOLO) {
                        colors.accentAmber.copy(alpha = 0.12f)
                    } else {
                        colors.surface
                    },
                    border = BorderStroke(
                        1.dp,
                        if (autoMode == com.opendroid.ai.data.models.AutoMode.YOLO) {
                            colors.accentAmber.copy(alpha = 0.45f)
                        } else {
                            colors.borderColor
                        }
                    )
                ) {
                    Text(
                        text = autoMode.name,
                        style = MonoTelemetryStyle,
                        color = if (autoMode == com.opendroid.ai.data.models.AutoMode.YOLO) {
                            colors.accentAmber
                        } else {
                            colors.textSecondary
                        },
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                val activeLabel = buildString {
                    append(llmConfig.activeProvider.substringBefore(" ("))
                    if (telemetry.computeTarget.label.isNotBlank()) {
                        append(" · ").append(telemetry.computeTarget.label)
                    }
                }
                TelemetryBadge(
                    text = activeLabel,
                    tone = if (agentState is AgentState.Thinking || agentState is AgentState.ExecutingPlan) {
                        BadgeTone.ACTIVE
                    } else {
                        BadgeTone.NEUTRAL
                    }
                )
                IconButton(
                    onClick = { viewModel.newChat() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "New session",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        HairlineDivider()

        // Pinned Relic status card with perched Capri sprite
        var pokeLine by remember { mutableStateOf<String?>(null) }
        val spriteState = when {
            chatError != null || agentState is AgentState.Error || agentState is AgentState.PlanProposed -> CapriSpriteState.ALERT
            agentState is AgentState.Speaking -> CapriSpriteState.SPEAKING
            agentState is AgentState.Thinking || agentState is AgentState.ExecutingPlan || agentState is AgentState.Listening -> CapriSpriteState.THINKING
            else -> CapriSpriteState.IDLE
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp)
                .zIndex(1f)
                .graphicsLayer(clip = false)
        ) {
            HairlineCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (spriteState) {
                                CapriSpriteState.SPEAKING -> "HOLOCALL // SPEAKING"
                                CapriSpriteState.THINKING -> "ENGRAM // ACTIVE"
                                CapriSpriteState.ALERT -> "GUARDRAIL // PAUSED"
                                CapriSpriteState.PEEK, CapriSpriteState.NAP -> "RELIC // DOCKED"
                                CapriSpriteState.IDLE -> "RELIC // STANDBY"
                            },
                            style = MonoTelemetryStyle,
                            color = when (spriteState) {
                                CapriSpriteState.SPEAKING -> colors.accentMaskGreen
                                CapriSpriteState.THINKING -> colors.accentCyan
                                CapriSpriteState.ALERT -> colors.accentCrimson
                                else -> colors.textSecondary
                            }
                        )
                        Text(
                            text = pokeLine ?: if (telemetry.tokensPerSec > 0.0) {
                                String.format("%.1f t/s · %dms · %d MB", telemetry.tokensPerSec, telemetry.ttftMs.toInt(), telemetry.ramMb)
                            } else {
                                "Snapdragon NPU · Ready for input, runner."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(72.dp))
                }
            }
            CapriPerchSprite(
                state = spriteState,
                size = 72.dp,
                onPoke = { pokeLine = it },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-6).dp, y = (-34).dp)
            )
        }

        // Prompt stream + collapsible execution timeline
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (messages.isEmpty() && agentState is AgentState.Idle) {
                item {
                    EmptyCommandPrompt(
                        onSelectSuggestion = { suggestion ->
                            viewModel.sendMessage(suggestion, context)
                        }
                    )
                }
            }

            items(messages, key = { it.id }) { msg ->
                CommandMessageRow(message = msg, telemetry = telemetry)
            }

            if (agentState !is AgentState.Idle && agentState !is AgentState.Speaking) {
                item(key = "agent-status-timeline") {
                    ExecutionTimelineCard(
                        agentState = agentState,
                        expanded = timelineExpanded,
                        onToggleExpand = { timelineExpanded = !timelineExpanded },
                        onApprove = { planId -> viewModel.approvePlan(context, planId) },
                        onReject = { viewModel.rejectPlan() }
                    )
                }
            }

            chatError?.let { err ->
                item(key = "chat-error") {
                    HairlineCard {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${err.provider} · ${err.category::class.simpleName ?: "Error"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accentRed
                            )
                            Text(
                                text = err.redactedDetail?.toString() ?: err.model,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    onClick = { viewModel.retryAfterChatError(context) },
                                    shape = RoundedCornerShape(6.dp),
                                    color = colors.cardBackground,
                                    border = BorderStroke(1.dp, colors.borderColor)
                                ) {
                                    Text(
                                        text = "Retry",
                                        style = MonoTelemetryStyle,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                                Surface(
                                    onClick = { viewModel.dismissChatError() },
                                    shape = RoundedCornerShape(6.dp),
                                    color = colors.surface,
                                    border = BorderStroke(1.dp, colors.borderColor)
                                ) {
                                    Text(
                                        text = "Dismiss",
                                        style = MonoTelemetryStyle,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        HairlineDivider()

        // Tactile composer with push-to-talk trigger
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.background)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (input.isEmpty()) {
                    Text(
                        text = "Link command or ask screen, runner…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accentCobalt),
                    singleLine = false,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            val trimmed = input.trim()
                            if (trimmed.isNotEmpty()) {
                                input = ""
                                viewModel.sendMessage(trimmed, context)
                            }
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Push-to-talk voice trigger
            Surface(
                onClick = onToggleVoice,
                shape = RoundedCornerShape(10.dp),
                color = if (isListening) colors.accentCobalt.copy(alpha = 0.14f) else colors.surface,
                border = BorderStroke(
                    1.dp,
                    if (isListening) colors.accentCobalt else colors.borderColor
                ),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                        contentDescription = if (isListening) "Stop voice" else "Push to talk",
                        tint = if (isListening) colors.accentCobalt else colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (input.isNotBlank()) {
                Surface(
                    onClick = {
                        val trimmed = input.trim()
                        if (trimmed.isNotEmpty()) {
                            input = ""
                            viewModel.sendMessage(trimmed, context)
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = colors.accentCobalt.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, colors.accentCobalt.copy(alpha = 0.45f)),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = "Send command",
                            tint = colors.accentCobalt,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCommandPrompt(onSelectSuggestion: (String) -> Unit) {
    val colors = AppTheme.colors
    val suggestions = listOf(
        "Read what is on my screen and summarize",
        "Toggle Bluetooth and Do Not Disturb",
        "Search my memory for saved routines"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Local NPU ready",
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary
        )
        Text(
            text = "Issue a natural-language device command or ask about the current screen.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary
        )
        Spacer(modifier = Modifier.height(6.dp))
        HairlineCard {
            suggestions.forEachIndexed { idx, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSuggestion(item) }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = item,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary
                    )
                }
                if (idx < suggestions.lastIndex) {
                    HairlineDivider()
                }
            }
        }
    }
}

@Composable
private fun CommandMessageRow(
    message: ChatMessage,
    telemetry: GenieXTelemetry
) {
    val colors = AppTheme.colors
    if (message.sender == ChatMessage.Sender.USER) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 290.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.cardBackground)
                    .border(1.dp, colors.borderColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textPrimary
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                message.modelBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                    TelemetryBadge(text = badge)
                }
                if (telemetry.tokensPerSec > 0.0) {
                    TelemetryBadge(text = String.format("%.1f t/s", telemetry.tokensPerSec))
                }
                if (telemetry.ttftMs > 0.0) {
                    TelemetryBadge(text = "${telemetry.ttftMs.toInt()}ms")
                }
                if (telemetry.ramMb > 0L) {
                    TelemetryBadge(text = "${telemetry.ramMb} MB")
                }
            }
        }
    }
}

@Composable
private fun ExecutionTimelineCard(
    agentState: AgentState,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onApprove: (String) -> Unit,
    onReject: () -> Unit
) {
    val colors = AppTheme.colors
    HairlineCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleExpand() }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val dotColor = when (agentState) {
                    is AgentState.Error -> colors.accentRed
                    is AgentState.PlanProposed -> colors.accentAmber
                    else -> colors.accentCobalt
                }
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                val title = when (agentState) {
                    is AgentState.Thinking -> "Planning on NPU…"
                    is AgentState.Listening -> "Listening…"
                    is AgentState.ExecutingPlan -> "Executing Accessibility Steps"
                    is AgentState.PlanProposed -> "Confirmation Required"
                    is AgentState.Speaking -> "Speaking response"
                    is AgentState.Error -> "Execution halted"
                    AgentState.Idle -> "Idle"
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = "Toggle timeline",
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column {
                HairlineDivider()
                when (agentState) {
                    is AgentState.ExecutingPlan -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = agentState.currentStepDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            TelemetryBadge(text = "Active", tone = BadgeTone.ACTIVE)
                        }
                    }
                    is AgentState.PlanProposed -> {
                        agentState.plan.steps.forEachIndexed { idx, step ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${idx + 1}. ${step.description}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = step.action,
                                    style = MonoTelemetryStyle,
                                    color = colors.textSecondary
                                )
                            }
                            HairlineDivider()
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                onClick = { onApprove(agentState.plan.planId) },
                                shape = RoundedCornerShape(8.dp),
                                color = colors.accentCobalt.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, colors.accentCobalt.copy(alpha = 0.45f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Confirm & Run",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.accentCobalt
                                    )
                                }
                            }
                            Surface(
                                onClick = onReject,
                                shape = RoundedCornerShape(8.dp),
                                color = colors.cardBackground,
                                border = BorderStroke(1.dp, colors.borderColor),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Cancel",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                    is AgentState.Error -> {
                        Text(
                            text = agentState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.accentRed,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    else -> {
                        Text(
                            text = "Processing request…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}
