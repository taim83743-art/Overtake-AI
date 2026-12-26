package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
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
import com.example.ai.model.CompatibilityLevel
import com.example.ai.model.DeviceHardwareInfo
import com.example.ai.model.DownloadProgress
import com.example.ai.model.HardwareInspector
import com.example.ai.model.QwenModelCatalog
import com.example.ai.runtime.RuntimeState
import com.example.data.local.InstalledModelEntity
import com.example.ui.components.ExpressiveBusyIndicator
import com.example.ui.components.ExpressiveWaveProgress
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoCodeStyle

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModelManagerScreen(
    hardware: DeviceHardwareInfo,
    models: List<InstalledModelEntity>,
    progressMap: Map<String, DownloadProgress>,
    runtimeState: RuntimeState,
    onDownloadOrResume: (String) -> Unit,
    onPause: (String) -> Unit,
    onCancel: (String) -> Unit,
    onVerify: (String) -> Unit,
    onLoad: (InstalledModelEntity) -> Unit,
    onUnload: () -> Unit,
    onDelete: (String) -> Unit,
    onImportLocalGguf: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    val installed = models.filter { it.status == "INSTALLED" }
    val previewSetup = if (LocalInspectionMode.current) painterResource(R.drawable.img_model_setup_1798303683501) else null
    val loadedModelId = when (runtimeState) {
        is RuntimeState.Ready -> runtimeState.modelId
        is RuntimeState.Generating -> runtimeState.modelId
        is RuntimeState.Loading -> runtimeState.modelId
        else -> null
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Qwen Model Hub", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Real on-device llama.cpp (GGUF) · Auto-loads after download or import",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onImportLocalGguf,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("import_gguf_button"),
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import")
                    }
                }
            }

            // Onboarding illustration when no models are installed
            if (installed.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(28.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            AsyncImage(
                                model = R.drawable.img_model_setup_1798303683501,
                                contentDescription = stringResource(R.string.cd_model_setup),
                                placeholder = previewSetup,
                                error = previewSetup,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 8.5f),
                            )
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Set up your local Qwen brain", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "Your phone has ${hardware.formatRam()} RAM and ${String.format("%.1f", hardware.availableStorageMb / 1024f)} GB free storage (${hardware.primaryAbi}). Start with Qwen2.5 0.5B Q4_K_M for fast local inference.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Active Runtime Banner
            if (runtimeState !is RuntimeState.Unloaded) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = when (runtimeState) {
                            is RuntimeState.Error -> semantic.dangerContainer
                            is RuntimeState.Loading -> MaterialTheme.colorScheme.secondaryContainer
                            else -> semantic.successContainer
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            when (runtimeState) {
                                is RuntimeState.Loading -> ExpressiveBusyIndicator(modifier = Modifier.size(30.dp))
                                is RuntimeState.Error -> Icon(Icons.Rounded.Warning, contentDescription = null, tint = semantic.danger)
                                else -> Icon(Icons.Rounded.Memory, contentDescription = null, tint = semantic.success)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (runtimeState) {
                                        is RuntimeState.Loading -> "Loading ${runtimeState.modelName}"
                                        is RuntimeState.Ready -> "Loaded: ${runtimeState.modelName}"
                                        is RuntimeState.Generating -> "Generating (${String.format("%.1f", runtimeState.tokensPerSecond)} tok/s)"
                                        is RuntimeState.Error -> "Runtime error"
                                        RuntimeState.Unloaded -> ""
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = when (runtimeState) {
                                        is RuntimeState.Loading -> runtimeState.progressText
                                        is RuntimeState.Ready -> "Context: ${runtimeState.contextSize} tokens · Ready offline"
                                        is RuntimeState.Generating -> "${runtimeState.tokensGenerated} tokens emitted"
                                        is RuntimeState.Error -> runtimeState.message
                                        RuntimeState.Unloaded -> ""
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (runtimeState is RuntimeState.Ready || runtimeState is RuntimeState.Generating) {
                                FilledTonalButton(onClick = onUnload) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Unload")
                                }
                            }
                        }
                    }
                }
            }

            // Catalog Cards
            item {
                Text(
                    text = "Available & Installed Models",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
            }

            items(models, key = { it.id }) { model ->
                val spec = QwenModelCatalog.findById(model.id)
                val progress = progressMap[model.id]
                val compat = HardwareInspector.evaluateCompatibility(
                    hardware = hardware,
                    sizeBytes = model.sizeBytes,
                    ramRequiredMb = model.ramRequiredMb,
                    alreadyInstalledBytes = model.downloadedBytes,
                )
                val isLoaded = loadedModelId == model.id && runtimeState is RuntimeState.Ready
                val isLoadingThis = loadedModelId == model.id && runtimeState is RuntimeState.Loading

                ModelCard(
                    model = model,
                    summary = spec?.summary ?: "Imported local GGUF model file.",
                    tag = spec?.recommendedTag ?: "Local Import",
                    progress = progress,
                    compatibilityLabel = compat.headline,
                    compatibilityLevel = compat.level,
                    canDownload = compat.canDownload,
                    isLoaded = isLoaded,
                    isLoading = isLoadingThis,
                    onDownloadOrResume = { onDownloadOrResume(model.id) },
                    onPause = { onPause(model.id) },
                    onCancel = { onCancel(model.id) },
                    onVerify = { onVerify(model.id) },
                    onLoad = { onLoad(model) },
                    onUnload = onUnload,
                    onDelete = { onDelete(model.id) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModelCard(
    model: InstalledModelEntity,
    summary: String,
    tag: String,
    progress: DownloadProgress?,
    compatibilityLabel: String,
    compatibilityLevel: CompatibilityLevel,
    canDownload: Boolean,
    isLoaded: Boolean,
    isLoading: Boolean,
    onDownloadOrResume: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onVerify: () -> Unit,
    onLoad: () -> Unit,
    onUnload: () -> Unit,
    onDelete: () -> Unit,
) {
    val semantic = LocalSemanticColors.current
    val rawStatus = progress?.phase ?: model.status
    val effectiveStatus = if (rawStatus == "COMPLETED") "INSTALLED" else rawStatus
    val totalMb = (model.sizeBytes / (1024f * 1024f)).coerceAtLeast(1f)
    val downloadedMb = (progress?.downloadedBytes ?: model.downloadedBytes) / (1024f * 1024f)
    val fraction = progress?.fraction ?: if (model.sizeBytes > 0L) model.downloadedBytes.toFloat() / model.sizeBytes.toFloat() else 0f
    val compatColor = when (compatibilityLevel) {
        CompatibilityLevel.RECOMMENDED -> semantic.success
        CompatibilityLevel.COMPATIBLE -> semantic.accentCyan
        CompatibilityLevel.LOW_RAM_WARNING -> semantic.warning
        CompatibilityLevel.INSUFFICIENT_STORAGE, CompatibilityLevel.UNSUPPORTED_ABI -> semantic.danger
    }

    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            width = if (isLoaded) 1.5.dp else 1.dp,
            color = if (isLoaded) semantic.success else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = MaterialShapes.Pill.toShape(),
                    color = if (isLoaded) semantic.successContainer else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (isLoaded) semantic.success else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(model.parameterCount, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(model.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${model.quantization} · ${formatBytes(model.sizeBytes)} · RAM ${String.format("%.1f", model.ramRequiredMb / 1024f)} GB+",
                        style = MonoCodeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill(
                    label = if (isLoaded) "Active" else tag,
                    dotColor = if (isLoaded) semantic.success else compatColor,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val installedNote = model.status == "INSTALLED" && model.lastError.isNotBlank() && !model.verified
                Icon(
                    imageVector = when {
                        model.verified -> Icons.Rounded.VerifiedUser
                        installedNote -> Icons.Rounded.Warning
                        else -> Icons.Rounded.CheckCircle
                    },
                    contentDescription = null,
                    tint = when {
                        model.verified -> semantic.success
                        installedNote -> semantic.warning
                        else -> compatColor
                    },
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = when {
                        model.verified -> "SHA-256 verified · $compatibilityLabel"
                        installedNote -> "${model.lastError} · Ready to run"
                        else -> compatibilityLabel
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        model.verified -> semantic.success
                        installedNote -> semantic.warning
                        else -> compatColor
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (effectiveStatus == "DOWNLOADING" || effectiveStatus == "PAUSED" || effectiveStatus == "VERIFYING") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExpressiveWaveProgress(
                        progress = if (effectiveStatus == "VERIFYING") null else fraction,
                        modifier = Modifier.fillMaxWidth(),
                        color = if (effectiveStatus == "VERIFYING") semantic.accentCyan else MaterialTheme.colorScheme.primary,
                    )
                    val speedMb = (progress?.bytesPerSecond ?: 0L) / (1024f * 1024f)
                    val statusText = when (effectiveStatus) {
                        "VERIFYING" -> "Verifying GGUF header & SHA-256 checksum…"
                        "PAUSED" -> "Paused · ${String.format("%.0f", downloadedMb)} / ${String.format("%.0f", totalMb)} MB"
                        else -> "${String.format("%.0f", downloadedMb)} / ${String.format("%.0f", totalMb)} MB · ${String.format("%.1f", speedMb)} MB/s"
                    }
                    Text(statusText, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            val errMsg = progress?.error?.takeIf { it.isNotBlank() } ?: model.lastError
            if (errMsg.isNotBlank() && effectiveStatus == "FAILED") {
                Text(errMsg, style = MaterialTheme.typography.bodySmall, color = semantic.danger)
            }

            // Action Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (effectiveStatus) {
                    "INSTALLED" -> {
                        if (isLoading) {
                            ExpressiveBusyIndicator(modifier = Modifier.size(28.dp))
                            Text("Loading…", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        } else if (isLoaded) {
                            OutlinedButton(onClick = onUnload, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Unload")
                            }
                        } else {
                            Button(
                                onClick = onLoad,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("load_model_${model.id}"),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Load Local")
                            }
                        }
                        FilledTonalButton(onClick = onVerify) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Verify")
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_model_${model.id}")) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete model", tint = semantic.danger)
                        }
                    }

                    "DOWNLOADING" -> {
                        FilledTonalButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pause")
                        }
                        OutlinedButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cancel")
                        }
                    }

                    "VERIFYING" -> {
                        Text("Checking integrity…", style = MaterialTheme.typography.labelMedium, color = semantic.accentCyan)
                    }

                    "PAUSED" -> {
                        Button(onClick = onDownloadOrResume, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Resume")
                        }
                        OutlinedButton(onClick = onCancel) {
                            Text("Cancel")
                        }
                    }

                    else -> {
                        Button(
                            onClick = onDownloadOrResume,
                            enabled = canDownload,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("download_model_${model.id}"),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (effectiveStatus == "FAILED") "Retry Download" else "Download (${formatBytes(model.sizeBytes)})")
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1000.0) {
        "${String.format("%.2f", bytes / (1024.0 * 1024.0 * 1024.0))} GB"
    } else {
        "${mb.toInt()} MB"
    }
}
