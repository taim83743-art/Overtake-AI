package com.example

import android.app.Application
import com.example.ai.model.ModelDownloadManager
import com.example.ai.runtime.LlamaCppEngine
import com.example.ai.runtime.LocalInferenceEngine
import com.example.agent.TaskAutomationEngine
import com.example.data.local.OvertakeDatabase
import com.example.data.prefs.AppPreferences
import com.example.data.repository.OvertakeRepository
import com.example.voice.VoiceController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: OvertakeDatabase = OvertakeDatabase.getInstance(application)
    val preferences: AppPreferences = AppPreferences(application)
    val repository: OvertakeRepository = OvertakeRepository(database.overtakeDao(), preferences)
    val downloadManager: ModelDownloadManager = ModelDownloadManager(application, repository)
    val inferenceEngine: LocalInferenceEngine = LlamaCppEngine(application)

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
