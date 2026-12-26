package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String = "default",
    val role: String, // "user", "assistant", "system", "plan", "verification"
    val content: String,
    val taskId: Long? = null,
    val tokenSpeed: Float? = null,
    val modelId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "task_records")
data class TaskRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val instruction: String,
    val status: String, // "RUNNING", "AWAITING_CONFIRM", "COMPLETED", "CANCELLED", "FAILED"
    val currentPhase: String,
    val totalSteps: Int = 0,
    val completedSteps: Int = 0,
    val summary: String = "",
    val modelId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "action_logs")
data class ActionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val stepIndex: Int,
    val phase: String,
    val actionType: String,
    val targetLabel: String,
    val targetNodeId: String = "",
    val details: String = "",
    val riskLevel: String = "SAFE",
    val approvedByUser: Boolean = false,
    val success: Boolean = false,
    val verificationMessage: String = "",
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "installed_models")
data class InstalledModelEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val repoId: String,
    val fileName: String,
    val localPath: String,
    val sizeBytes: Long,
    val downloadedBytes: Long = 0L,
    val sha256Expected: String,
    val sha256Actual: String = "",
    val verified: Boolean = false,
    val quantization: String,
    val parameterCount: String,
    val ramRequiredMb: Int,
    val status: String, // "NOT_INSTALLED", "DOWNLOADING", "PAUSED", "VERIFYING", "INSTALLED", "FAILED"
    val downloadUrl: String,
    val lastError: String = "",
    val lastUsedAt: Long = 0L,
    val isImported: Boolean = false,
)
