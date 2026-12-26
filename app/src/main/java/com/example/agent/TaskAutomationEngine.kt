package com.example.agent

import com.example.accessibility.AccessibilityBridge
import com.example.accessibility.ActionExecutionResult
import com.example.accessibility.ScreenContext
import com.example.ai.runtime.LocalInferenceEngine
import com.example.data.local.ActionLogEntity
import com.example.data.prefs.ExecutionMode
import com.example.data.prefs.UserSettings
import com.example.data.repository.OvertakeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TaskAutomationEngine(
    private val inferenceEngine: LocalInferenceEngine,
    private val repository: OvertakeRepository,
    private val onSpeak: (String) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeJob: Job? = null

    @Volatile
    private var approvalGate: CompletableDeferred<Boolean>? = null

    private val _taskState = MutableStateFlow(ActiveTaskState())
    val taskState: StateFlow<ActiveTaskState> = _taskState.asStateFlow()

    fun startTask(instruction: String, settings: UserSettings) {
        val cleanInput = instruction.trim()
        if (cleanInput.isEmpty()) return
        cancelTask(silent = true)

        activeJob = scope.launch {
            val modelId = inferenceEngine.loadedModelId
            val taskId = repository.createTask(cleanInput, modelId)
            repository.addMessage(role = "user", content = cleanInput, taskId = taskId)

            if (modelId == null) {
                val msg = "No local Qwen model loaded. Download and load a model in the Models tab first."
                repository.addMessage(role = "assistant", content = msg, taskId = taskId)
                repository.updateTaskProgress(taskId, "FAILED", AgentPhase.IDLE.name, summary = msg)
                _taskState.value = ActiveTaskState(
                    taskId = taskId,
                    instruction = cleanInput,
                    phase = AgentPhase.FAILED,
                    statusDetail = msg,
                    lastReport = msg,
                    isActive = false,
                )
                return@launch
            }

            val replyMsgId = repository.addMessage(
                role = "assistant",
                content = "",
                taskId = taskId,
                modelId = modelId,
            )

            try {
                executeWorkflow(taskId, replyMsgId, cleanInput, settings)
            } catch (_: CancellationException) {
                val stopped = "Stopped immediately by user."
                repository.updateTaskProgress(taskId, "CANCELLED", AgentPhase.CANCELLED.name, summary = stopped)
                repository.updateMessage(replyMsgId, stopped, null)
                _taskState.value = ActiveTaskState(
                    taskId = taskId,
                    instruction = cleanInput,
                    phase = AgentPhase.CANCELLED,
                    statusDetail = stopped,
                    lastReport = stopped,
                    isActive = false,
                )
            } catch (err: Exception) {
                val msg = "Error: ${err.localizedMessage ?: "Task execution failed."}"
                repository.updateTaskProgress(taskId, "FAILED", AgentPhase.FAILED.name, summary = msg)
                repository.updateMessage(replyMsgId, msg, null)
                _taskState.value = ActiveTaskState(
                    taskId = taskId,
                    instruction = cleanInput,
                    phase = AgentPhase.FAILED,
                    statusDetail = msg,
                    lastReport = msg,
                    isActive = false,
                )
            }
        }
    }

    fun respondToConfirmation(approved: Boolean) {
        approvalGate?.complete(approved)
    }

    fun cancelTask(silent: Boolean = false) {
        approvalGate?.complete(false)
        approvalGate = null
        inferenceEngine.cancelGeneration()
        activeJob?.cancel()
        activeJob = null
        if (!silent && _taskState.value.isActive) {
            _taskState.value = _taskState.value.copy(
                phase = AgentPhase.CANCELLED,
                statusDetail = "Stopped by user.",
                pendingConfirmation = null,
                isActive = false,
            )
        }
    }

    private suspend fun executeWorkflow(
        taskId: Long,
        replyMsgId: Long,
        instruction: String,
        settings: UserSettings,
    ) {
        val limit = settings.maxAgentSteps.coerceIn(1, 12)
        val stepLog = mutableListOf<String>()
        var lastTps: Float? = null
        var report = ""

        for (step in 1..limit) {
            pushPhase(taskId, instruction, AgentPhase.OBSERVE, step, limit, "Capturing active screen via Accessibility…")
            val before = if (settings.autoReadScreen) {
                AccessibilityBridge.refreshNow()
            } else {
                ScreenContext(isAccessible = false, inaccessibleReason = "Screen reading turned off in Settings.")
            }

            pushPhase(
                taskId,
                instruction,
                AgentPhase.UNDERSTAND,
                step,
                limit,
                if (before.isAccessible) "Reading ${before.elementCount} elements in ${before.appLabel}."
                else "Screen inaccessible — answering from instruction only.",
            )

            pushPhase(taskId, instruction, AgentPhase.PLAN, step, limit, "Qwen planning next step…")
            val buffer = StringBuilder()
            val sysPrompt = agentSystemPrompt(settings.executionMode)
            val usrPrompt = agentStepPrompt(instruction, before, stepLog, step, limit)

            inferenceEngine.generateStream(sysPrompt, usrPrompt, maxTokens = 320).collect { chunk ->
                buffer.clear()
                buffer.append(chunk.fullText)
                lastTps = chunk.tokensPerSecond
                _taskState.value = _taskState.value.copy(
                    streamingPreview = chunk.fullText,
                    statusDetail = "Generating (${chunk.tokensGenerated} tok, ${String.format("%.1f", chunk.tokensPerSecond)} t/s)",
                )
            }

            val plan = StructuredPlanParser.parse(buffer.toString(), before)
            _taskState.value = _taskState.value.copy(currentPlan = plan, streamingPreview = "")

            val candidate = plan.actions.firstOrNull()
            if (candidate == null ||
                candidate.actionType == AgentActionType.RESPOND_ONLY ||
                candidate.actionType == AgentActionType.COMPLETE
            ) {
                report = plan.finalReport.ifBlank { plan.understanding }
                break
            }

            val assessment = SafetyGuard.assess(candidate, instruction, before.packageName, settings)
            val action = candidate.copy(riskLevel = assessment.riskLevel, riskReason = assessment.reason)

            if (settings.executionMode == ExecutionMode.ASK_ONLY) {
                report = "Suggested action: ${action.actionType} on \"${action.targetLabel}\". ${plan.finalReport}"
                recordStepLog(taskId, step, AgentPhase.PLAN.name, action, approved = false, ok = true, note = "Ask-only mode")
                break
            }

            val mustConfirm = assessment.riskLevel == RiskLevel.HIGH_CONFIRM_REQUIRED ||
                settings.executionMode == ExecutionMode.STEP_BY_STEP ||
                (settings.executionMode == ExecutionMode.PLAN_PREVIEW && step == 1)

            var approved = true
            if (mustConfirm) {
                val req = ConfirmationRequest(
                    taskId = taskId,
                    stepIndex = step,
                    action = action,
                    categoryLabel = if (assessment.riskLevel == RiskLevel.HIGH_CONFIRM_REQUIRED) {
                        assessment.categoryLabel
                    } else {
                        "Confirm Step $step"
                    },
                    explanation = assessment.reason,
                )
                val gate = CompletableDeferred<Boolean>()
                approvalGate = gate
                repository.updateTaskProgress(taskId, "AWAITING_CONFIRM", AgentPhase.AWAITING_CONFIRMATION.name, limit, step - 1)
                _taskState.value = _taskState.value.copy(
                    phase = AgentPhase.AWAITING_CONFIRMATION,
                    statusDetail = "Approval needed: ${req.categoryLabel}",
                    pendingConfirmation = req,
                )
                approved = gate.await()
                approvalGate = null
                _taskState.value = _taskState.value.copy(pendingConfirmation = null)
                if (!approved) {
                    report = "Cancelled before interacting with \"${action.targetLabel}\"."
                    recordStepLog(taskId, step, AgentPhase.AWAITING_CONFIRMATION.name, action, approved = false, ok = false, note = "Declined")
                    break
                }
            }

            pushPhase(taskId, instruction, AgentPhase.EXECUTE, step, limit, "Performing ${action.actionType} on \"${action.targetLabel}\"…")
            val result = performAction(action)

            pushPhase(taskId, instruction, AgentPhase.VERIFY, step, limit, "Checking screen outcome…")
            delay(480L)
            val after = AccessibilityBridge.refreshNow()
            val changed = after.packageName != before.packageName ||
                after.elementCount != before.elementCount ||
                after.elements.take(6).map { it.displayLabel } != before.elements.take(6).map { it.displayLabel }
            val verifyText = if (result.success) {
                "${result.message} ${if (changed) "Screen updated (${after.appLabel})." else "Screen unchanged."}"
            } else {
                result.message
            }

            recordStepLog(taskId, step, AgentPhase.VERIFY.name, action, approved, result.success, verifyText)
            stepLog += "Step $step: ${action.actionType} \"${action.targetLabel}\" -> $verifyText"

            if (!result.success) {
                report = "Stopped on step $step: $verifyText"
                break
            }
            if (plan.isTaskComplete) {
                report = plan.finalReport.ifBlank { verifyText }
                break
            }
            if (step < limit) {
                pushPhase(taskId, instruction, AgentPhase.REPEAT, step, limit, "Continuing to next step…")
                delay(200L)
            } else {
                report = "Finished $limit steps. Latest: $verifyText"
            }
        }

        val finalText = report.ifBlank { stepLog.joinToString("\n").ifBlank { "Task finished." } }
        repository.updateMessage(replyMsgId, finalText, lastTps)
        repository.updateTaskProgress(taskId, "COMPLETED", AgentPhase.REPORT.name, limit, stepLog.size, finalText)
        _taskState.value = ActiveTaskState(
            taskId = taskId,
            instruction = instruction,
            phase = AgentPhase.REPORT,
            stepIndex = stepLog.size,
            maxSteps = limit,
            statusDetail = "Done",
            lastReport = finalText,
            isActive = false,
        )
        if (settings.ttsEnabled) onSpeak(finalText.take(260))
    }

    private fun performAction(action: PlannedAction): ActionExecutionResult {
        val svc = AccessibilityBridge.getService()
            ?: return ActionExecutionResult(false, "Enable Overtake AI Accessibility Service to run device actions.")
        return when (action.actionType) {
            AgentActionType.CLICK -> svc.executeClick(action.targetNodeId, action.targetLabel)
            AgentActionType.SET_TEXT -> svc.executeSetText(action.targetNodeId, action.inputText, action.targetLabel)
            AgentActionType.SCROLL_FORWARD -> svc.executeScroll(action.targetNodeId, forward = true)
            AgentActionType.SCROLL_BACKWARD -> svc.executeScroll(action.targetNodeId, forward = false)
            AgentActionType.OPEN_APP -> svc.launchApp(action.targetLabel.ifBlank { action.inputText })
            AgentActionType.GLOBAL_BACK -> svc.executeGlobalBack()
            AgentActionType.GLOBAL_HOME -> svc.executeGlobalHome()
            AgentActionType.GLOBAL_RECENTS -> svc.executeGlobalRecents()
            AgentActionType.RESPOND_ONLY, AgentActionType.COMPLETE -> ActionExecutionResult(true, "Done.")
        }
    }

    private suspend fun recordStepLog(
        taskId: Long,
        step: Int,
        phase: String,
        action: PlannedAction,
        approved: Boolean,
        ok: Boolean,
        note: String,
    ) {
        repository.logAction(
            ActionLogEntity(
                taskId = taskId,
                stepIndex = step,
                phase = phase,
                actionType = action.actionType.name,
                targetLabel = action.targetLabel,
                targetNodeId = action.targetNodeId,
                details = action.rationale,
                riskLevel = action.riskLevel.name,
                approvedByUser = approved,
                success = ok,
                verificationMessage = note,
            )
        )
    }

    private suspend fun pushPhase(
        taskId: Long,
        instruction: String,
        phase: AgentPhase,
        step: Int,
        limit: Int,
        detail: String,
    ) {
        repository.updateTaskProgress(taskId, "RUNNING", phase.name, limit, step - 1)
        _taskState.value = _taskState.value.copy(
            taskId = taskId,
            instruction = instruction,
            phase = phase,
            stepIndex = step,
            maxSteps = limit,
            statusDetail = detail,
            isActive = true,
        )
    }

    private fun agentSystemPrompt(mode: ExecutionMode): String = buildString {
        appendLine("You are Overtake AI, a local Android agent running Qwen on-device.")
        appendLine("Respond ONLY with JSON:")
        appendLine("{\"understanding\":\"...\",\"complete\":true,\"report\":\"...\",\"actions\":[{\"type\":\"CLICK|SET_TEXT|SCROLL_FORWARD|SCROLL_BACKWARD|OPEN_APP|GLOBAL_BACK|GLOBAL_HOME|GLOBAL_RECENTS|RESPOND_ONLY|COMPLETE\",\"nodeId\":\"n1\",\"label\":\"...\",\"text\":\"\",\"reason\":\"...\"}]}")
        appendLine("Use only visible node IDs. Never touch passwords. Mode: ${mode.name}.")
    }

    private fun agentStepPrompt(
        instruction: String,
        screen: ScreenContext,
        history: List<String>,
        step: Int,
        limit: Int,
    ): String = buildString {
        appendLine("GOAL: $instruction")
        appendLine("STEP: $step/$limit")
        if (history.isNotEmpty()) {
            appendLine("HISTORY:")
            history.takeLast(4).forEach { appendLine("- $it") }
        }
        appendLine(screen.toPromptContext())
    }
}
