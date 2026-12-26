package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.ai.model.DeviceHardwareInfo
import com.example.ai.runtime.RuntimeState
import com.example.data.local.InstalledModelEntity
import com.example.data.local.TaskRecordEntity
import com.example.ui.SystemStatusSnapshot
import com.example.ui.components.ExpressiveShapeIconBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DashboardScreen(
    hardware: DeviceHardwareInfo,
    systemStatus: SystemStatusSnapshot,
    runtimeState: RuntimeState,
    installedModels: List<InstalledModelEntity>,
    recentTasks: List<TaskRecordEntity>,
    micGranted: Boolean,
    notificationsGranted: Boolean,
    onOpenModels: () -> Unit,
    onOpenAgent: () -> Unit,
    onToggleOverlay: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onInspectScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    val previewHero = if (LocalInspectionMode.current) painterResource(R.drawable.img_hero_banner_1798303681662) else null

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Hero Banner Card
            item {
                Card(
                    shape = RoundedCornerShape(30.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9.2f),
                    ) {
                        AsyncImage(
                            model = R.drawable.img_hero_banner_1798303681662,
                            contentDescription = stringResource(R.string.cd_hero_banner),
                            placeholder = previewHero,
                            error = previewHero,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color(0xE6080E1D),
                                            Color(0xB3080E1D),
                                            Color(0x22080E1D),
                                        )
                                    )
                                ),
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val (statusText, statusColor) = when (runtimeState) {
                                    is RuntimeState.Ready -> "Qwen Active" to semantic.success
                                    is RuntimeState.Generating -> "Running ${String.format("%.1f", runtimeState.tokensPerSecond)} t/s" to semantic.accentCyan
                                    is RuntimeState.Loading -> "Loading Model…" to semantic.warning
                                    is RuntimeState.Error -> "Engine Alert" to semantic.danger
                                    RuntimeState.Unloaded -> (if (installedModels.isEmpty()) "Setup Required" else "Model Idle") to semantic.warning
                                }
                                StatusPill(
                                    label = statusText,
                                    dotColor = statusColor,
                                    containerColor = Color(0xCC0F172A),
                                    contentColor = Color.White,
                                )
                                StatusPill(
                                    label = "llama.cpp Local",
                                    dotColor = semantic.accentCyan,
                                    containerColor = Color(0xAA0F172A),
                                    contentColor = Color(0xFFE0F2FE),
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    com.example.ui.components.OvertakeSkyEmblem(size = 38.dp)
                                    Text(
                                        text = "Overtake AI",
                                        style = MaterialTheme.typography.displaySmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Text(
                                    text = "Autonomous local Qwen agent with always-on floating bubble, live Accessibility sight, and safety gates.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFE2E8F0),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Primary Action CTA when no model is installed
            if (installedModels.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            ExpressiveShapeIconBadge(
                                icon = Icons.Rounded.CloudDownload,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                size = 50.dp,
                                shape = MaterialShapes.SoftBurst.toShape(),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "No Qwen model installed yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Download a quantized Qwen2.5 GGUF model (from ~491 MB) to run offline with zero API keys.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            FilledTonalButton(
                                onClick = onOpenModels,
                                modifier = Modifier.testTag("dashboard_setup_model_button"),
                            ) {
                                Text("Setup")
                            }
                        }
                    }
                }
            }

            // Expressive quick action ButtonGroup
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            if (systemStatus.overlayPermissionGranted) onToggleOverlay() else onOpenOverlaySettings()
                        },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("dashboard_overlay_toggle_button"),
                    ) {
                        Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                !systemStatus.overlayPermissionGranted -> "Enable Bubble"
                                systemStatus.overlayRunning -> "Hide Bubble"
                                else -> "Enter Bubble"
                            },
                            maxLines = 1,
                        )
                    }
                    FilledTonalButton(
                        onClick = onOpenAgent,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("dashboard_open_agent_button"),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Agent", maxLines = 1)
                    }
                }
            }

            // Hardware Readiness Card
            item {
                Card(
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ExpressiveShapeIconBadge(
                                icon = Icons.Rounded.Memory,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = MaterialShapes.Cookie9Sided.toShape(),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Device Readiness", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "${hardware.deviceModel} · ${hardware.primaryAbi} · ${hardware.cpuCores} cores",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        val ramUsedFraction = if (hardware.totalRamMb > 0) {
                            ((hardware.totalRamMb - hardware.availableRamMb).toFloat() / hardware.totalRamMb.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Memory (Free / Total)", style = MaterialTheme.typography.labelMedium)
                                Text(hardware.formatRam(), style = MaterialTheme.typography.labelSmall, color = semantic.accentCyan)
                            }
                            LinearWavyProgressIndicator(
                                progress = { ramUsedFraction },
                                modifier = Modifier.fillMaxWidth(),
                                color = if (hardware.isLowMemory) semantic.danger else MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                        }

                        val storageUsedFraction = if (hardware.totalStorageMb > 0) {
                            ((hardware.totalStorageMb - hardware.availableStorageMb).toFloat() / hardware.totalStorageMb.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Storage (Free / Total)", style = MaterialTheme.typography.labelMedium)
                                Text(hardware.formatStorage(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            LinearWavyProgressIndicator(
                                progress = { storageUsedFraction },
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                        }
                    }
                }
            }

            // Permissions & System Bridges
            item {
                Text(
                    text = "Android Bridges & Permissions",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PermissionRowCard(
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "Accessibility Service",
                        subtitle = if (systemStatus.accessibilityEnabled) {
                            "Connected · Observing exposed UI elements (passwords redacted)"
                        } else {
                            "Required to read screen content & run approved actions"
                        },
                        granted = systemStatus.accessibilityEnabled,
                        actionLabel = if (systemStatus.accessibilityEnabled) "Inspect" else "Enable",
                        onClick = if (systemStatus.accessibilityEnabled) onInspectScreen else onOpenAccessibilitySettings,
                        testTag = "perm_accessibility_button",
                    )
                    PermissionRowCard(
                        icon = Icons.Rounded.Layers,
                        title = "Floating Overlay",
                        subtitle = if (systemStatus.overlayPermissionGranted) {
                            if (systemStatus.overlayRunning) "Overlay active above other apps" else "Permission granted · Ready to launch"
                        } else {
                            "Display over other apps for the movable assistant bubble"
                        },
                        granted = systemStatus.overlayPermissionGranted,
                        actionLabel = if (systemStatus.overlayPermissionGranted) {
                            if (systemStatus.overlayRunning) "Stop" else "Start"
                        } else "Grant",
                        onClick = if (systemStatus.overlayPermissionGranted) onToggleOverlay else onOpenOverlaySettings,
                        testTag = "perm_overlay_button",
                    )
                    PermissionRowCard(
                        icon = Icons.Rounded.Mic,
                        title = "Voice Input (Microphone)",
                        subtitle = if (micGranted) "Ready for Speech-to-Text commands" else "Optional · Speak tasks hands-free",
                        granted = micGranted,
                        actionLabel = if (micGranted) "Ready" else "Allow",
                        onClick = onRequestMicPermission,
                        enabled = !micGranted,
                        testTag = "perm_mic_button",
                    )
                    PermissionRowCard(
                        icon = Icons.Rounded.Notifications,
                        title = "Notifications",
                        subtitle = if (notificationsGranted) "Shows persistent stop controls while overlay runs" else "Recommended for foreground overlay & downloads",
                        granted = notificationsGranted,
                        actionLabel = if (notificationsGranted) "Ready" else "Allow",
                        onClick = onRequestNotificationPermission,
                        enabled = !notificationsGranted,
                        testTag = "perm_notif_button",
                    )
                }
            }

            // Recent Task Audit
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Recent Agent Tasks", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                }
            }

            if (recentTasks.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "No tasks run yet. Every task records its phase, approvals, and verification outcomes locally.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(recentTasks.take(5), key = { it.id }) { task ->
                    val statusColor = when (task.status) {
                        "COMPLETED" -> semantic.success
                        "CANCELLED" -> semantic.warning
                        "FAILED" -> semantic.danger
                        else -> semantic.accentCyan
                    }
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = task.instruction,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPill(
                                    label = task.status.lowercase().replaceFirstChar { it.uppercase() },
                                    dotColor = statusColor,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (task.summary.isNotBlank()) {
                                Text(
                                    text = task.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "${formatTime(task.createdAt)} · Phase: ${task.currentPhase}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PermissionRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
) {
    val semantic = LocalSemanticColors.current
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            1.dp,
            if (granted) semantic.success.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveShapeIconBadge(
                icon = if (granted) Icons.Rounded.CheckCircle else icon,
                containerColor = if (granted) semantic.successContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (granted) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                size = 42.dp,
                shape = if (granted) MaterialShapes.Clover4Leaf.toShape() else MaterialShapes.Pill.toShape(),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (granted && !enabled) {
                Text("OK", style = MaterialTheme.typography.labelMedium, color = semantic.success, modifier = Modifier.padding(end = 8.dp))
            } else {
                OutlinedButton(
                    onClick = onClick,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag(testTag),
                ) {
                    Text(actionLabel, maxLines = 1)
                }
            }
        }
    }
}

private fun formatTime(timestamp: Long): String {
    return runCatching {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timestamp))
    }.getOrDefault("")
}
