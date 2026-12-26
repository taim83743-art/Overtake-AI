package com.example.agent

enum class AgentPhase(val label: String, val stepOrder: Int) {
    IDLE("Ready", 0),
    OBSERVE("Observe", 1),
    UNDERSTAND("Understand", 2),
    PLAN("Plan", 3),
    AWAITING_CONFIRMATION("Confirm", 3),
    EXECUTE("Execute", 4),
    VERIFY("Verify", 5),
    REPEAT("Repeat", 6),
    REPORT("Report", 7),
    CANCELLED("Stopped", 0),
    FAILED("Failed", 0),
}

enum class RiskLevel {
    SAFE,
    MEDIUM,
    HIGH_CONFIRM_REQUIRED,
}

enum class AgentActionType {
    CLICK,
    SET_TEXT,
    PRESS_ENTER,
    SCROLL_FORWARD,
    SCROLL_BACKWARD,
    OPEN_APP,
    GLOBAL_BACK,
    GLOBAL_HOME,
    GLOBAL_RECENTS,
    RESPOND_ONLY,
    COMPLETE,
}

data class PlannedAction(
    val actionType: AgentActionType,
    val targetNodeId: String = "",
    val targetLabel: String = "",
    val inputText: String = "",
    val rationale: String = "",
    val riskLevel: RiskLevel = RiskLevel.SAFE,
    val riskReason: String = "",
    val submitAfter: Boolean = false,
)

data class AgentPlan(
    val understanding: String,
    val actions: List<PlannedAction>,
    val isTaskComplete: Boolean,
    val finalReport: String,
    val rawModelOutput: String,
)

data class ConfirmationRequest(
    val taskId: Long,
    val stepIndex: Int,
    val action: PlannedAction,
    val categoryLabel: String,
    val explanation: String,
)

data class ActiveTaskState(
    val taskId: Long = 0L,
    val instruction: String = "",
    val phase: AgentPhase = AgentPhase.IDLE,
    val stepIndex: Int = 0,
    val maxSteps: Int = 6,
    val statusDetail: String = "",
    val streamingPreview: String = "",
    val currentPlan: AgentPlan? = null,
    val pendingConfirmation: ConfirmationRequest? = null,
    val lastReport: String = "",
    val isActive: Boolean = false,
)
