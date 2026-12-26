package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.accessibility.ScreenContext
import com.example.agent.ActiveTaskState
import com.example.agent.AgentPhase
import com.example.agent.ConfirmationRequest
import com.example.ai.runtime.RuntimeState
import com.example.data.local.ChatMessageEntity
import com.example.data.prefs.ExecutionMode
import com.example.ui.components.EmergencyStopButton
import com.example.ui.components.ExpressiveBusyIndicator
import com.example.ui.components.ExpressiveWaveProgress
import com.example.ui.components.OvertakeSkyEmblem
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoCodeStyle
import com.example.voice.VoiceUiState

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AgentChatScreen(
    messages: List<ChatMessageEntity>,
    taskState: ActiveTaskState,
    runtimeState: RuntimeState,
    voiceState: VoiceUiState,
    executionMode: ExecutionMode,
    ttsEnabled: Boolean,
    screenContext: ScreenContext,
    screenSheetOpen: Boolean,
    micGranted: Boolean,
    onSubmitInstruction: (String) -> Unit,
    onStopTask: () -> Unit,
    onRespondConfirmation: (Boolean) -> Unit,
    onToggleVoice: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onToggleTts: () -> Unit,
    onStopSpeaking: () -> Unit,
    onChangeExecutionMode: (ExecutionMode) -> Unit,
    onInspectScreen: () -> Unit,
    onCloseScreenSheet: () -> Unit,
    onClearChat: () -> Unit,
    onOpenModels: () -> Unit,
    onPopOutBubble: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    var draft by remember { mutableStateOf("") }
    var modeMenuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, taskState.streamingPreview) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
        ) {
            // Minimal Sky-Clean Top Bar (no bulky bordered card)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OvertakeSkyEmblem(size = 36.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Overtake AI",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        val dotColor = when (runtimeState) {
                            is RuntimeState.Ready, is RuntimeState.Generating -> semantic.success
                            is RuntimeState.Loading -> semantic.warning
                            is RuntimeState.Error -> semantic.danger
                            RuntimeState.Unloaded -> MaterialTheme.colorScheme.outline
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                    }
                    val modelSub = when (runtimeState) {
                        is RuntimeState.Ready -> "${runtimeState.modelName} · llama.cpp"
                        is RuntimeState.Generating -> "${String.format("%.1f", runtimeState.tokensPerSecond)} tok/s · Local Qwen"
                        is RuntimeState.Loading -> runtimeState.progressText
                        is RuntimeState.Error -> runtimeState.message
                        RuntimeState.Unloaded -> "No model loaded"
                    }
                    Text(
                        text = modelSub,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (runtimeState is RuntimeState.Error) semantic.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (taskState.isActive) {
                    EmergencyStopButton(onStop = onStopTask, testTag = "agent_header_stop_button")
                } else {
                    if (runtimeState is RuntimeState.Unloaded) {
                        OutlinedButton(onClick = onOpenModels, shape = RoundedCornerShape(50)) {
                            Text("Models")
                        }
                    } else {
                        Surface(
                            onClick = onPopOutBubble,
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.testTag("agent_pop_bubble_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = "Pop out floating bubble",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Bubble",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // Expand 7-stage progress strip cleanly ONLY while a task is active
            AnimatedVisibility(visible = taskState.isActive) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val stages = listOf(
                            AgentPhase.OBSERVE,
                            AgentPhase.UNDERSTAND,
                            AgentPhase.PLAN,
                            AgentPhase.EXECUTE,
                            AgentPhase.VERIFY,
                            AgentPhase.REPEAT,
                            AgentPhase.REPORT,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            stages.forEachIndexed { idx, stage ->
                                val isCurrent = taskState.phase == stage ||
                                    (taskState.phase == AgentPhase.AWAITING_CONFIRMATION && stage == AgentPhase.PLAN)
                                val isPassed = taskState.phase.stepOrder > stage.stepOrder
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = when {
                                        isCurrent -> MaterialTheme.colorScheme.primary
                                        isPassed -> semantic.successContainer
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = when {
                                        isCurrent -> MaterialTheme.colorScheme.onPrimary
                                        isPassed -> semantic.success
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${stage.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        ExpressiveWaveProgress(
                            progress = if (taskState.phase == AgentPhase.PLAN) null else taskState.phase.stepOrder / 7f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = taskState.statusDetail,
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.accentCyan,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Explicit Safety Confirmation Banner
            AnimatedVisibility(visible = taskState.pendingConfirmation != null) {
                taskState.pendingConfirmation?.let { req ->
                    SafetyConfirmationCard(
                        request = req,
                        onApprove = { onRespondConfirmation(true) },
                        onDeny = { onRespondConfirmation(false) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            // Airy, full-width conversation stream (modern minimal AI assistant layout)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (messages.isEmpty()) {
                    item {
                        EmptyAgentWelcome(
                            hasModel = runtimeState is RuntimeState.Ready || runtimeState is RuntimeState.Generating,
                            onOpenModels = onOpenModels,
                            onQuickPrompt = { prompt ->
                                onSubmitInstruction(prompt)
                            },
                        )
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        MinimalChatMessage(message = msg)
                    }
                }

                if (taskState.streamingPreview.isNotBlank()) {
                    item(key = "stream_preview") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            ExpressiveBusyIndicator(modifier = Modifier.size(24.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Thinking on-device…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.accentCyan,
                                )
                                Text(
                                    text = taskState.streamingPreview,
                                    style = MonoCodeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Compact Expressive Floating Toolbar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                HorizontalFloatingToolbar(
                    expanded = true,
                    content = {
                        IconButton(onClick = onInspectScreen, modifier = Modifier.testTag("toolbar_inspect_screen")) {
                            Icon(Icons.Rounded.Visibility, contentDescription = stringResource(R.string.cd_inspect_screen))
                        }
                        IconButton(
                            onClick = { if (voiceState.isSpeaking) onStopSpeaking() else onToggleTts() },
                            modifier = Modifier.testTag("toolbar_tts_toggle"),
                        ) {
                            Icon(
                                imageVector = if (ttsEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = "Toggle spoken responses",
                                tint = if (ttsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { if (micGranted) onToggleVoice() else onRequestMicPermission() },
                            modifier = Modifier.testTag("toolbar_voice_button"),
                        ) {
                            Icon(
                                imageVector = if (voiceState.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = stringResource(R.string.cd_voice_input),
                                tint = if (voiceState.isListening) semantic.danger else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = onClearChat, modifier = Modifier.testTag("toolbar_clear_chat")) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear conversation")
                        }
                    },
                )
            }

            // Voice recording indicator
            AnimatedVisibility(visible = voiceState.isListening || voiceState.error.isNotBlank()) {
                Surface(
                    color = if (voiceState.isListening) semantic.dangerContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (voiceState.isListening) semantic.danger else semantic.warning),
                        )
                        Text(
                            text = when {
                                voiceState.isListening && voiceState.partialTranscript.isNotBlank() -> voiceState.partialTranscript
                                voiceState.isListening -> "Listening… speak your task or tap stop."
                                else -> voiceState.error
                            },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (voiceState.isListening) {
                            FilledTonalIconButton(onClick = onToggleVoice) {
                                Icon(Icons.Rounded.Stop, contentDescription = "Stop listening")
                            }
                        }
                    }
                }
            }

            // Sleek Floating Pill Composer Bar + Official SplitButtonLayout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Ask Overtake AI to do something…") },
                    maxLines = 4,
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("agent_instruction_input"),
                )

                if (taskState.isActive) {
                    EmergencyStopButton(onStop = onStopTask, testTag = "agent_composer_stop_button")
                } else {
                    Box {
                        SplitButtonLayout(
                            leadingButton = {
                                SplitButtonDefaults.LeadingButton(
                                    onClick = {
                                        if (draft.isNotBlank()) {
                                            onSubmitInstruction(draft)
                                            draft = ""
                                        }
                                    },
                                    enabled = draft.isNotBlank(),
                                    modifier = Modifier.testTag("agent_send_split_button"),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = stringResource(R.string.cd_send_task),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            trailingButton = {
                                val rotation by animateFloatAsState(if (modeMenuOpen) 180f else 0f, label = "chevron")
                                SplitButtonDefaults.TrailingButton(
                                    checked = modeMenuOpen,
                                    onCheckedChange = { modeMenuOpen = it },
                                    modifier = Modifier.testTag("agent_mode_dropdown_button"),
                                ) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Select execution mode",
                                        modifier = Modifier
                                            .size(18.dp)
                                            .graphicsLayer { rotationZ = rotation },
                                    )
                                }
                            },
                        )

                        DropdownMenu(
                            expanded = modeMenuOpen,
                            onDismissRequest = { modeMenuOpen = false },
                        ) {
                            ExecutionMode.entries.forEach { mode ->
                                val label = when (mode) {
                                    ExecutionMode.PLAN_PREVIEW -> "Autonomous Safe (default)"
                                    ExecutionMode.STEP_BY_STEP -> "Confirm Every Step"
                                    ExecutionMode.ASK_ONLY -> "Ask Only (No Actions)"
                                }
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    leadingIcon = if (mode == executionMode) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        onChangeExecutionMode(mode)
                                        modeMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Live Screen Accessibility Inspector Sheet
    if (screenSheetOpen) {
        ModalBottomSheet(onDismissRequest = onCloseScreenSheet) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Live Accessibility Tree", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = if (screenContext.isAccessible) {
                        "${screenContext.appLabel} (${screenContext.elementCount} elements, ${screenContext.redactedPasswordCount} passwords redacted)"
                    } else {
                        screenContext.inaccessibleReason ?: "Current screen is inaccessible."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (screenContext.isAccessible) semantic.success else semantic.warning,
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                ) {
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (screenContext.elements.isEmpty()) {
                            item {
                                Text(
                                    text = "No accessible UI nodes captured. Enable Overtake AI in Android Accessibility Settings and switch to an accessible app.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            items(screenContext.elements, key = { it.nodeId }) { node ->
                                Text(
                                    text = node.toCompactPromptLine(),
                                    style = MonoCodeStyle,
                                    color = if (node.isPasswordProtected) semantic.warning else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SafetyConfirmationCard(
    request: ConfirmationRequest,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = semantic.warningContainer),
        border = BorderStroke(1.5.dp, semantic.warning),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = semantic.warning)
                Text(
                    text = "Approval Required · ${request.categoryLabel}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = semantic.warning,
                )
            }
            Text(
                text = "Action: ${request.action.actionType} on \"${request.action.targetLabel}\"",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (request.action.inputText.isNotBlank()) {
                Text("Text: \"${request.action.inputText}\"", style = MonoCodeStyle)
            }
            Text(request.explanation, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onDeny,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("confirm_deny_button"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Deny")
                }
                Button(
                    onClick = onApprove,
                    colors = ButtonDefaults.buttonColors(containerColor = semantic.warning, contentColor = Color.Black),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("confirm_approve_button"),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Approve")
                }
            }
        }
    }
}

@Composable
private fun MinimalChatMessage(message: ChatMessageEntity) {
    val isUser = message.role == "user"
    if (isUser) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.widthIn(max = 520.dp),
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                )
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            OvertakeSkyEmblem(size = 28.dp, modifier = Modifier.padding(top = 2.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = message.content.ifBlank { "…" },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (message.tokenSpeed != null && message.tokenSpeed > 0f) {
                    Text(
                        text = "${String.format("%.1f", message.tokenSpeed)} tok/s · Local Qwen via llama.cpp",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyAgentWelcome(
    hasModel: Boolean,
    onOpenModels: () -> Unit,
    onQuickPrompt: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        OvertakeSkyEmblem(size = 56.dp)
        Text(
            text = if (hasModel) "Where should we fly?" else "Load a local Qwen model",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Overtake AI runs Qwen locally via llama.cpp and controls Android safely through Accessibility.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
        if (!hasModel) {
            Button(onClick = onOpenModels, shape = RoundedCornerShape(50)) {
                Text("Open Model Hub")
            }
        } else {
            Spacer(modifier = Modifier.height(6.dp))
            val suggestions = listOf(
                "Open YouTube and search for AI news",
                "Describe what is visible on this screen",
                "Open Settings",
            )
            Column(
                modifier = Modifier.widthIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestions.forEach { suggestion ->
                    Surface(
                        onClick = { onQuickPrompt(suggestion) },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                        )
                    }
                }
            }
        }
    }
}
