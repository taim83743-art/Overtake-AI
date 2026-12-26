package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.OvertakeApp
import com.example.accessibility.AccessibilityBridge
import com.example.accessibility.ScreenContext
import com.example.agent.ActiveTaskState
import com.example.ai.model.DeviceHardwareInfo
import com.example.ai.model.DownloadProgress
import com.example.ai.model.HardwareInspector
import com.example.ai.model.QwenModelCatalog
import com.example.ai.model.QwenModelSpec
import com.example.ai.runtime.RuntimeState
import com.example.data.local.ActionLogEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.InstalledModelEntity
import com.example.data.local.TaskRecordEntity
import com.example.data.prefs.ExecutionMode
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UserSettings
import com.example.overlay.FloatingOverlayService
import com.example.voice.VoiceUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SystemStatusSnapshot(
    val overlayPermissionGranted: Boolean = false,
    val overlayRunning: Boolean = false,
    val accessibilityEnabled: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as OvertakeApp).container
    private val repo = container.repository
    private val downloadManager = container.downloadManager
    private val inferenceEngine = container.inferenceEngine
    private val taskEngine = container.taskEngine
    private val voice = container.voiceController

    val settings: StateFlow<UserSettings> = repo.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings(),
    )

    val messages: StateFlow<List<ChatMessageEntity>> = repo.messages.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val tasks: StateFlow<List<TaskRecordEntity>> = repo.tasks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val recentLogs: StateFlow<List<ActionLogEntity>> = repo.recentLogs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val models: StateFlow<List<InstalledModelEntity>> = repo.models.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val downloadProgress: StateFlow<Map<String, DownloadProgress>> = downloadManager.progressMap
    val runtimeState: StateFlow<RuntimeState> = inferenceEngine.state
    val taskState: StateFlow<ActiveTaskState> = taskEngine.taskState
    val voiceState: StateFlow<VoiceUiState> = voice.state
    val accessibilityConnected: StateFlow<Boolean> = AccessibilityBridge.isConnected
    val latestScreen: StateFlow<ScreenContext> = AccessibilityBridge.latestScreen
    val overlayRunning: StateFlow<Boolean> = FloatingOverlayService.isRunning

    private val _hardware = MutableStateFlow(HardwareInspector.inspect(application))
    val hardware: StateFlow<DeviceHardwareInfo> = _hardware.asStateFlow()

    private val _systemStatus = MutableStateFlow(readSystemStatus())
    val systemStatus: StateFlow<SystemStatusSnapshot> = _systemStatus.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _screenSheetOpen = MutableStateFlow(false)
    val screenSheetOpen: StateFlow<Boolean> = _screenSheetOpen.asStateFlow()

    fun refreshDiagnostics() {
        _hardware.value = HardwareInspector.inspect(getApplication())
        _systemStatus.value = readSystemStatus()
    }

    fun inspectCurrentScreen() {
        AccessibilityBridge.refreshNow()
        _screenSheetOpen.value = true
    }

    fun closeScreenSheet() {
        _screenSheetOpen.value = false
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    fun submitInstruction(instruction: String) {
        if (instruction.isBlank()) return
        taskEngine.startTask(instruction, settings.value)
    }

    fun stopActiveTask() {
        taskEngine.cancelTask()
        _bannerMessage.value = "Task stopped immediately."
    }

    fun respondConfirmation(approved: Boolean) {
        taskEngine.respondToConfirmation(approved)
    }

    fun toggleVoiceInput() {
        if (voiceState.value.isListening) {
            voice.stopListening()
        } else {
            voice.startListening()
        }
    }

    fun stopSpeaking() {
        voice.stopSpeaking()
    }

    fun clearConversation() {
        viewModelScope.launch {
            repo.clearConversation()
            _bannerMessage.value = "Conversation cleared."
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repo.clearHistory()
            _bannerMessage.value = "Tasks, logs, and messages cleared."
        }
    }

    // Floating overlay control
    fun toggleOverlay(): Boolean {
        val ctx = getApplication<Application>()
        return if (overlayRunning.value) {
            FloatingOverlayService.stop(ctx)
            refreshDiagnostics()
            true
        } else {
            val started = FloatingOverlayService.start(ctx)
            if (!started) {
                _bannerMessage.value = "Grant 'Display over other apps' permission to launch the floating bubble."
            }
            refreshDiagnostics()
            started
        }
    }

    fun startOverlayIfPermitted(): Boolean {
        val ctx = getApplication<Application>()
        if (!Settings.canDrawOverlays(ctx)) return false
        val started = if (overlayRunning.value) true else FloatingOverlayService.start(ctx)
        refreshDiagnostics()
        return started
    }

    // Model management
    fun startOrResumeDownload(spec: QwenModelSpec) {
        downloadManager.startOrResumeDownload(spec)
    }

    fun startOrResumeDownloadById(modelId: String) {
        val spec = QwenModelCatalog.findById(modelId) ?: return
        downloadManager.startOrResumeDownload(spec)
    }

    fun pauseDownload(modelId: String) {
        downloadManager.pauseDownload(modelId)
    }

    fun cancelDownload(modelId: String) {
        downloadManager.cancelAndResetDownload(modelId)
    }

    fun verifyModel(modelId: String) {
        viewModelScope.launch {
            val res = downloadManager.verifyInstalledModel(modelId)
            _bannerMessage.value = res.fold(
                onSuccess = { hash -> "Integrity verified (SHA-256: ${hash.take(12)}…)" },
                onFailure = { err -> err.localizedMessage ?: "Verification failed." },
            )
        }
    }

    fun loadModel(model: InstalledModelEntity) {
        viewModelScope.launch {
            val s = settings.value
            val res = inferenceEngine.loadModel(
                modelId = model.id,
                modelName = model.displayName,
                filePath = model.localPath,
                ramRequiredMb = model.ramRequiredMb,
                contextSize = s.contextSize,
                threads = s.threadCount,
            )
            res.fold(
                onSuccess = {
                    repo.setActiveModelId(model.id)
                    repo.markModelUsed(model.id)
                    _bannerMessage.value = "${model.displayName} loaded locally."
                },
                onFailure = { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Failed to load model."
                },
            )
        }
    }

    fun unloadModel() {
        viewModelScope.launch {
            inferenceEngine.unload()
            _bannerMessage.value = "Model unloaded and RAM released."
        }
    }

    fun deleteModel(modelId: String) {
        viewModelScope.launch {
            if (inferenceEngine.loadedModelId == modelId) {
                inferenceEngine.unload()
            }
            downloadManager.deleteModel(modelId)
            if (settings.value.activeModelId == modelId) {
                repo.setActiveModelId("")
            }
            refreshDiagnostics()
            _bannerMessage.value = "Model removed from device storage."
        }
    }

    fun importLocalGguf(uri: Uri) {
        viewModelScope.launch {
            val res = downloadManager.importLocalGguf(uri)
            _bannerMessage.value = res.fold(
                onSuccess = { entity ->
                    if (inferenceEngine.loadedModelId == null) {
                        "Imported ${entity.displayName}. Loading automatically…"
                    } else {
                        "Imported ${entity.displayName}. Ready to load."
                    }
                },
                onFailure = { err -> err.localizedMessage ?: "Could not import GGUF file." },
            )
            refreshDiagnostics()
        }
    }

    // Settings
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { repo.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { repo.setDynamicColor(enabled) }
    fun setTtsEnabled(enabled: Boolean) = viewModelScope.launch { repo.setTtsEnabled(enabled) }
    fun setAutoReadScreen(enabled: Boolean) = viewModelScope.launch { repo.setAutoReadScreen(enabled) }
    fun setAutoBubbleOnExit(enabled: Boolean) = viewModelScope.launch { repo.setAutoBubbleOnExit(enabled) }
    fun setContextSize(size: Int) = viewModelScope.launch { repo.setContextSize(size) }
    fun setThreadCount(count: Int) = viewModelScope.launch { repo.setThreadCount(count) }
    fun setMaxAgentSteps(steps: Int) = viewModelScope.launch { repo.setMaxAgentSteps(steps) }
    fun setExecutionMode(mode: ExecutionMode) = viewModelScope.launch { repo.setExecutionMode(mode) }
    fun setSafetyToggle(key: String, enabled: Boolean) = viewModelScope.launch { repo.updateSafetyToggle(key, enabled) }

    private fun readSystemStatus(): SystemStatusSnapshot {
        val ctx = getApplication<Application>()
        return SystemStatusSnapshot(
            overlayPermissionGranted = Settings.canDrawOverlays(ctx),
            overlayRunning = FloatingOverlayService.isRunning.value,
            accessibilityEnabled = AccessibilityBridge.isConnected.value,
        )
    }

    override fun onCleared() {
        super.onCleared()
        // Keep inference engine alive inside Application container for overlay usage
    }
}
