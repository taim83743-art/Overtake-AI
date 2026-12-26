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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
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
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    var draft by remember { mutableStateOf("") }
    var modeMenuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val previewAvatar = if (LocalInspectionMode.current) painterResource(R.drawable.img_agent_avatar_1798303684775) else null

    LaunchedEffect(messages.size, taskState.streamingPreview) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            // Top Status + 7-Stage Workflow Pipeline
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AsyncImage(
                            model = R.drawable.img_agent_avatar_1798303684775,
                            contentDescription = stringResource(R.string.cd_agent_avatar),
                            placeholder = previewAvatar,
                            error = previewAvatar,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(MaterialShapes.Cookie9Sided.toShape()),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Overtake Agent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            val modelSub = when (runtimeState) {
                                is RuntimeState.Ready -> runtimeState.modelName
                                is RuntimeState.Generating -> "${runtimeState.modelName} · ${String.format("%.1f", runtimeState.tokensPerSecond)} tok/s"
                                is RuntimeState.Loading -> runtimeState.progressText
                                is RuntimeState.Error -> runtimeState.message
                                RuntimeState.Unloaded -> "No local model loaded"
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
                        } else if (runtimeState is RuntimeState.Unloaded) {
                            OutlinedButton(onClick = onOpenModels, shape = RoundedCornerShape(14.dp)) {
                                Text("Models")
                            }
                        }
                    }

                    // 7-Stage Pipeline Chips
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
                            val isPassed = taskState.phase.stepOrder > stage.stepOrder && taskState.phase != AgentPhase.IDLE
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
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = taskState.isActive) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ExpressiveWaveProgress(
                                progress = if (taskState.phase == AgentPhase.PLAN) null else taskState.phase.stepOrder / 7f,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = taskState.statusDetail,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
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

            // Conversation list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (messages.isEmpty()) {
                    item {
                        EmptyAgentWelcome(
                            hasModel = runtimeState is RuntimeState.Ready || runtimeState is RuntimeState.Generating,
                            onOpenModels = onOpenModels,
                            onQuickPrompt = { prompt -> draft = prompt },
                        )
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        ChatBubble(message = msg)
                    }
                }

                if (taskState.streamingPreview.isNotBlank()) {
                    item(key = "stream_preview") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ExpressiveBusyIndicator(modifier = Modifier.size(22.dp))
                                    Text("Structured Qwen output", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = taskState.streamingPreview,
                                    style = MonoCodeStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // Expressive Floating Toolbar for quick actions
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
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
                    shape = RoundedCornerShape(16.dp),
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

            // Bottom Composer with Official SplitButtonLayout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Tell Overtake AI what to do…") },
                    maxLines = 3,
                    shape = RoundedCornerShape(24.dp),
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
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.cd_send_task), modifier = Modifier.size(18.dp))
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
                                    ExecutionMode.PLAN_PREVIEW -> "Plan Preview (default)"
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
private fun ChatBubble(message: ChatMessageEntity) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 22.dp,
                topEnd = 22.dp,
                bottomStart = if (isUser) 22.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 22.dp,
            ),
            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 520.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = message.content.ifBlank { "…" },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!isUser && message.tokenSpeed != null && message.tokenSpeed > 0f) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${String.format("%.1f", message.tokenSpeed)} tok/s · Local Qwen",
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
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (hasModel) "Local Qwen is ready" else "Load a local Qwen model to begin",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "All reasoning runs on-device. Sensitive interactions always pause for your explicit approval.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!hasModel) {
            Button(onClick = onOpenModels, shape = RoundedCornerShape(20.dp)) {
                Text("Go to Model Manager")
            }
        } else {
            val suggestions = listOf(
                "Describe what is visible on this screen",
                "Open Settings and show me where Wi-Fi is",
                "Scroll down and summarize the visible buttons",
            )
            suggestions.forEach { suggestion ->
                Surface(
                    onClick = { onQuickPrompt(suggestion) },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = suggestion,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}
