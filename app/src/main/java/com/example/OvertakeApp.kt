package com.example

import android.app.Application
import com.example.agent.TaskAutomationEngine
import com.example.ai.model.ModelDownloadManager
import com.example.ai.runtime.LlamaCppEngine
import com.example.ai.runtime.LocalInferenceEngine
import com.example.data.local.InstalledModelEntity
import com.example.data.local.OvertakeDatabase
import com.example.data.prefs.AppPreferences
import com.example.data.repository.OvertakeRepository
import com.example.voice.VoiceController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.io.File

class AppContainer(application: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: OvertakeDatabase = OvertakeDatabase.getInstance(application)
    val preferences: AppPreferences = AppPreferences(application)
    val repository: OvertakeRepository = OvertakeRepository(database.overtakeDao(), preferences)
    val inferenceEngine: LocalInferenceEngine = LlamaCppEngine(application)

    val downloadManager: ModelDownloadManager = ModelDownloadManager(
        context = application,
        repository = repository,
        onModelInstalled = { model ->
            appScope.launch {
                if (inferenceEngine.loadedModelId == null) {
                    autoLoadModel(model)
                }
            }
        },
    )

    lateinit var voiceController: VoiceController
        private set

    val taskEngine: TaskAutomationEngine = TaskAutomationEngine(
        inferenceEngine = inferenceEngine,
        repository = repository,
        onSpeak = { text ->
            if (::voiceController.isInitialized) {
                voiceController.speak(text)
            }
        },
    )

    init {
        voiceController = VoiceController(application) { spokenPrompt ->
            appScope.launch {
                val activeSettings = repository.settings.firstOrNull()
                if (activeSettings != null && spokenPrompt.isNotBlank()) {
                    taskEngine.startTask(spokenPrompt, activeSettings)
                }
            }
        }
        appScope.launch {
            downloadManager.seedCatalogIfNeeded()
            val s = repository.settings.firstOrNull() ?: return@launch
            val installed = repository.installedModels.firstOrNull().orEmpty()
            val candidate = installed.firstOrNull { it.id == s.activeModelId && File(it.localPath).exists() }
                ?: installed.firstOrNull { File(it.localPath).exists() }
            if (candidate != null && inferenceEngine.loadedModelId == null) {
                autoLoadModel(candidate)
            }
        }
    }

    private suspend fun autoLoadModel(model: InstalledModelEntity) {
        val file = File(model.localPath)
        if (!file.exists() || !ModelDownloadManager.isValidGgufHeader(file)) return
        val s = repository.settings.firstOrNull() ?: return
        val res = inferenceEngine.loadModel(
            modelId = model.id,
            modelName = model.displayName,
            filePath = model.localPath,
            ramRequiredMb = model.ramRequiredMb,
            contextSize = s.contextSize,
            threads = s.threadCount,
        )
        if (res.isSuccess) {
            repository.setActiveModelId(model.id)
            repository.markModelUsed(model.id)
        }
    }
}

class OvertakeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
