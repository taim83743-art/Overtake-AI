package com.example.data.repository

import com.example.data.local.ActionLogEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.InstalledModelEntity
import com.example.data.local.OvertakeDao
import com.example.data.local.TaskRecordEntity
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.ExecutionMode
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UserSettings
import kotlinx.coroutines.flow.Flow

class OvertakeRepository(
    private val dao: OvertakeDao,
    val preferences: AppPreferences,
) {
    val messages: Flow<List<ChatMessageEntity>> = dao.observeMessages()
    val tasks: Flow<List<TaskRecordEntity>> = dao.observeTasks()
    val recentLogs: Flow<List<ActionLogEntity>> = dao.observeRecentActionLogs()
    val models: Flow<List<InstalledModelEntity>> = dao.observeModels()
    val installedModels: Flow<List<InstalledModelEntity>> = dao.observeInstalledModels()
    val settings: Flow<UserSettings> = preferences.settingsFlow

    suspend fun addMessage(
        role: String,
        content: String,
        taskId: Long? = null,
        tokenSpeed: Float? = null,
        modelId: String? = null,
    ): Long = dao.insertMessage(
        ChatMessageEntity(
            role = role,
            content = content,
            taskId = taskId,
            tokenSpeed = tokenSpeed,
            modelId = modelId,
        )
    )

    suspend fun updateMessage(id: Long, content: String, tokenSpeed: Float?) {
        dao.updateMessageContent(id, content, tokenSpeed)
    }

    suspend fun clearConversation() {
        dao.clearMessages()
    }

    suspend fun createTask(instruction: String, modelId: String?): Long =
        dao.insertTask(
            TaskRecordEntity(
                instruction = instruction,
                status = "RUNNING",
                currentPhase = "OBSERVE",
                modelId = modelId,
            )
        )

    suspend fun updateTaskProgress(
        taskId: Long,
        status: String,
        phase: String,
        totalSteps: Int = 0,
        completedSteps: Int = 0,
        summary: String = "",
    ) {
        val existing = dao.getTaskById(taskId) ?: return
        dao.updateTask(
            existing.copy(
                status = status,
                currentPhase = phase,
                totalSteps = if (totalSteps > 0) totalSteps else existing.totalSteps,
                completedSteps = completedSteps,
                summary = summary.ifEmpty { existing.summary },
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun logAction(log: ActionLogEntity): Long = dao.insertActionLog(log)

    suspend fun clearHistory() {
        dao.clearMessages()
        dao.clearActionLogs()
        dao.clearTasks()
    }

    suspend fun getModel(id: String): InstalledModelEntity? = dao.getModelById(id)

    suspend fun upsertModel(model: InstalledModelEntity) = dao.upsertModel(model)

    suspend fun updateModelState(
        id: String,
        status: String,
        downloadedBytes: Long,
        lastError: String = "",
        verified: Boolean = false,
        sha256Actual: String = "",
    ) = dao.updateModelState(id, status, downloadedBytes, lastError, verified, sha256Actual)

    suspend fun markModelUsed(id: String) = dao.touchModelUsed(id)

    suspend fun deleteModel(id: String) = dao.deleteModelById(id)

    suspend fun setThemeMode(mode: ThemeMode) = preferences.setThemeMode(mode)
    suspend fun setDynamicColor(enabled: Boolean) = preferences.setDynamicColor(enabled)
    suspend fun setActiveModelId(modelId: String) = preferences.setActiveModelId(modelId)
    suspend fun setTtsEnabled(enabled: Boolean) = preferences.setTtsEnabled(enabled)
    suspend fun setAutoReadScreen(enabled: Boolean) = preferences.setAutoReadScreen(enabled)
    suspend fun setAutoBubbleOnExit(enabled: Boolean) = preferences.setAutoBubbleOnExit(enabled)
    suspend fun setContextSize(size: Int) = preferences.setContextSize(size)
    suspend fun setThreadCount(count: Int) = preferences.setThreadCount(count)
    suspend fun setMaxAgentSteps(steps: Int) = preferences.setMaxAgentSteps(steps)
    suspend fun setExecutionMode(mode: ExecutionMode) = preferences.setExecutionMode(mode)
    suspend fun updateSafetyToggle(key: String, enabled: Boolean) =
        preferences.updateSafetyToggle(key, enabled)
}
