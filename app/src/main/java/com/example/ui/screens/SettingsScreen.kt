package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.model.DeviceHardwareInfo
import com.example.data.local.ActionLogEntity
import com.example.data.prefs.ExecutionMode
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UserSettings
import com.example.ui.components.ExpressiveShapeIconBadge
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoCodeStyle

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    hardware: DeviceHardwareInfo,
    recentLogs: List<ActionLogEntity>,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetTtsEnabled: (Boolean) -> Unit,
    onSetAutoReadScreen: (Boolean) -> Unit,
    onSetAutoBubbleOnExit: (Boolean) -> Unit,
    onSetContextSize: (Int) -> Unit,
    onSetThreadCount: (Int) -> Unit,
    onSetMaxSteps: (Int) -> Unit,
    onSetExecutionMode: (ExecutionMode) -> Unit,
    onSetSafetyToggle: (String, Boolean) -> Unit,
    onClearAllHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text("Settings & Safety", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }

            // Appearance (M3 Expressive ToggleButton group)
            item {
                SettingsSectionCard(
                    icon = Icons.Rounded.Palette,
                    title = "Appearance",
                ) {
                    Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    ) {
                        val options = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark")
                        options.forEachIndexed { index, (mode, label) ->
                            ToggleButton(
                                checked = settings.themeMode == mode,
                                onCheckedChange = { onSetThemeMode(mode) },
                                shapes = when (index) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("theme_mode_${mode.name.lowercase()}"),
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }

                    SwitchRow(
                        title = "Dynamic Color (Material You)",
                        subtitle = "Match wallpaper palette on Android 12+",
                        checked = settings.dynamicColor,
                        onCheckedChange = onSetDynamicColor,
                        testTag = "switch_dynamic_color",
                    )
                }
            }

            // Safety & User Control
            item {
                SettingsSectionCard(
                    icon = Icons.Rounded.Shield,
                    title = "Safety & Confirmation Gates",
                    badgeShape = MaterialShapes.SoftBurst.toShape(),
                ) {
                    Text(
                        "Explicitly pause for your approval before sensitive Android interactions:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SwitchRow("Sending messages & posts", "SMS, emails, replies, calls, social shares", settings.confirmMessaging, { onSetSafetyToggle("messaging", it) }, "guard_messaging")
                    SwitchRow("Purchases & payments", "Checkout, orders, transfers, subscriptions", settings.confirmPayments, { onSetSafetyToggle("payments", it) }, "guard_payments")
                    SwitchRow("Deleting files or data", "Remove, erase, uninstall, clear storage", settings.confirmDeletes, { onSetSafetyToggle("deletes", it) }, "guard_deletes")
                    SwitchRow("Installing applications", "APKs, Play updates, package installer", settings.confirmInstalls, { onSetSafetyToggle("installs", it) }, "guard_installs")
                    SwitchRow("Important device settings", "Wi-Fi, Bluetooth, Security, Accessibility", settings.confirmSettings, { onSetSafetyToggle("settings", it) }, "guard_settings")
                }
            }

            // Runtime & Planning Tuning
            item {
                SettingsSectionCard(
                    icon = Icons.Rounded.Memory,
                    title = "Local Qwen Runtime",
                ) {
                    Text("Context Window: ${settings.contextSize} tokens", style = MaterialTheme.typography.labelLarge)
                    val ctxChoices = listOf(1024, 2048, 3072, 4096)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    ) {
                        ctxChoices.forEachIndexed { index, size ->
                            ToggleButton(
                                checked = settings.contextSize == size,
                                onCheckedChange = { onSetContextSize(size) },
                                shapes = when (index) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    ctxChoices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("${size / 1024}K", maxLines = 1)
                            }
                        }
                    }

                    Text(
                        "CPU Threads: ${settings.threadCount} (device has ${hardware.cpuCores} cores)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Slider(
                        value = settings.threadCount.toFloat(),
                        onValueChange = { onSetThreadCount(it.toInt()) },
                        valueRange = 1f..hardware.cpuCores.coerceIn(2, 8).toFloat(),
                        steps = (hardware.cpuCores.coerceIn(2, 8) - 2).coerceAtLeast(0),
                    )

                    Text("Max Multi-Step Actions: ${settings.maxAgentSteps}", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = settings.maxAgentSteps.toFloat(),
                        onValueChange = { onSetMaxSteps(it.toInt()) },
                        valueRange = 1f..12f,
                        steps = 10,
                    )

                    Text("Default Execution Mode", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    ) {
                        val modes = listOf(
                            ExecutionMode.PLAN_PREVIEW to "Preview",
                            ExecutionMode.STEP_BY_STEP to "Each Step",
                            ExecutionMode.ASK_ONLY to "Ask Only",
                        )
                        modes.forEachIndexed { idx, (mode, label) ->
                            ToggleButton(
                                checked = settings.executionMode == mode,
                                onCheckedChange = { onSetExecutionMode(mode) },
                                shapes = when (idx) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Floating Bubble, Voice & Screen Reading
            item {
                SettingsSectionCard(
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = "Floating Bubble & Voice",
                ) {
                    SwitchRow(
                        title = "Auto-bubble when leaving app",
                        subtitle = "Shows the movable Overtake AI bubble everywhere when you exit",
                        checked = settings.autoBubbleOnExit,
                        onCheckedChange = onSetAutoBubbleOnExit,
                        testTag = "switch_auto_bubble",
                    )
                    SwitchRow(
                        title = "Speak responses aloud (TTS)",
                        subtitle = "Uses Android TextToSpeech after reporting results",
                        checked = settings.ttsEnabled,
                        onCheckedChange = onSetTtsEnabled,
                        testTag = "switch_tts",
                    )
                    SwitchRow(
                        title = "Auto-read active screen",
                        subtitle = "Passes exposed Accessibility tree to Qwen before planning",
                        checked = settings.autoReadScreen,
                        onCheckedChange = onSetAutoReadScreen,
                        testTag = "switch_auto_screen",
                    )
                }
            }

            // Action Audit Log
            item {
                SettingsSectionCard(
                    icon = Icons.Rounded.Code,
                    title = "Recent Action Audit Log (${recentLogs.size})",
                ) {
                    if (recentLogs.isEmpty()) {
                        Text(
                            "No executed device actions logged yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        recentLogs.take(8).forEach { log ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Step ${log.stepIndex} · ${log.actionType} (${log.targetLabel})",
                                    style = MonoCodeStyle,
                                    color = if (log.success) semantic.success else semantic.danger,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${log.verificationMessage} · Approved: ${log.approvedByUser}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = onClearAllHistory,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.danger),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clear_all_history_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear Messages, Tasks & Logs")
                    }
                }
            }

            // Toolchain & Build Info
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Overtake AI · Runtime Stack", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "MaterialExpressiveTheme + MotionScheme.expressive() · llama.cpp (io.github.ljcamargo:llamacpp-kotlin:0.5.3) · Android AccessibilityService · TYPE_APPLICATION_OVERLAY",
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    badgeShape: androidx.compose.ui.graphics.Shape = MaterialShapes.Cookie9Sided.toShape(),
    content: @Composable () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveShapeIconBadge(
                    icon = icon,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 40.dp,
                    shape = badgeShape,
                )
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
