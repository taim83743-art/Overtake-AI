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
                val msg = "No local Qwen model loaded. Open the Models tab to download or load one — once installed it auto-loads automatically."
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
        val parsedIntent = parseExplicitAppSearchIntent(instruction)

        for (step in 1..limit) {
            pushPhase(taskId, instruction, AgentPhase.OBSERVE, step, limit, "Reading active screen via Accessibility…")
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
                if (before.isAccessible) "Viewing ${before.appLabel} (${before.elementCount} controls)"
                else "No accessible screen exposed — reasoning from instruction.",
            )

            pushPhase(taskId, instruction, AgentPhase.PLAN, step, limit, "Local Qwen planning step $step…")
            val buffer = StringBuilder()
            val sysPrompt = agentSystemPrompt(settings.executionMode)
            val usrPrompt = agentStepPrompt(instruction, before, stepLog, step, limit)

            inferenceEngine.generateStream(sysPrompt, usrPrompt, maxTokens = 320).collect { chunk ->
                buffer.clear()
                buffer.append(chunk.fullText)
                lastTps = chunk.tokensPerSecond
                _taskState.value = _taskState.value.copy(
                    streamingPreview = chunk.fullText,
                    statusDetail = "Thinking (${chunk.tokensGenerated} tok · ${String.format("%.1f", chunk.tokensPerSecond)} t/s)",
                )
            }

            var plan = StructuredPlanParser.parse(buffer.toString(), before)
            var candidate = plan.actions.firstOrNull()
            var usedGrounding = false

            // Transparent real-device grounding when a tiny quantized model (e.g. 0.5B Q2_K)
            // fails to emit a JSON action for an explicit "open/enter <app> [and search <query>]" command.
            if (shouldUseGrounding(candidate, parsedIntent, before, stepLog, step)) {
                val grounded = buildGroundedAction(parsedIntent!!, before, stepLog)
                if (grounded != null) {
                    candidate = grounded
                    usedGrounding = true
                    plan = plan.copy(
                        actions = listOf(grounded),
                        isTaskComplete = grounded.submitAfter && parsedIntent.searchQuery.isNotBlank(),
                        finalReport = if (grounded.submitAfter && parsedIntent.searchQuery.isNotBlank()) {
                            "Opened ${parsedIntent.appName} and searched for \"${parsedIntent.searchQuery}\"."
                        } else {
                            grounded.rationale
                        },
                    )
                }
            }

            _taskState.value = _taskState.value.copy(currentPlan = plan, streamingPreview = "")

            if (candidate == null ||
                candidate.actionType == AgentActionType.RESPOND_ONLY ||
                candidate.actionType == AgentActionType.COMPLETE
            ) {
                report = buildFinalReport(stepLog, plan.finalReport.ifBlank { plan.understanding })
                break
            }

            val assessment = SafetyGuard.assess(candidate, instruction, before.packageName, settings)
            val action = candidate.copy(
                riskLevel = assessment.riskLevel,
                riskReason = assessment.reason,
                submitAfter = candidate.submitAfter ||
                    (candidate.actionType == AgentActionType.SET_TEXT &&
                        (instruction.lowercase().contains("search") || candidate.targetLabel.lowercase().contains("search"))),
            )

            if (settings.executionMode == ExecutionMode.ASK_ONLY) {
                report = "Suggested action: ${action.actionType} on \"${action.targetLabel}\". ${plan.finalReport}"
                recordStepLog(taskId, step, AgentPhase.PLAN.name, action, approved = false, ok = true, note = "Ask-only mode")
                break
            }

            // Keep strict confirmation for HIGH_CONFIRM_REQUIRED actions and STEP_BY_STEP mode.
            // In PLAN_PREVIEW, allow safe navigation actions (OPEN_APP, scroll, search/press enter)
            // to execute smoothly right when the user asks.
            val mustConfirm = assessment.riskLevel == RiskLevel.HIGH_CONFIRM_REQUIRED ||
                settings.executionMode == ExecutionMode.STEP_BY_STEP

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

            val prefix = if (usedGrounding) "Running" else "Executing"
            pushPhase(taskId, instruction, AgentPhase.EXECUTE, step, limit, "$prefix ${action.actionType} on \"${action.targetLabel}\"…")
            val result = performAction(action)

            pushPhase(taskId, instruction, AgentPhase.VERIFY, step, limit, "Verifying outcome…")
            delay(if (action.actionType == AgentActionType.OPEN_APP) 950L else 520L)
            val after = AccessibilityBridge.refreshNow()
            val changed = after.packageName != before.packageName ||
                after.elementCount != before.elementCount ||
                after.elements.take(6).map { it.displayLabel } != before.elements.take(6).map { it.displayLabel }
            val verifyText = if (result.success) {
                "${result.message}${if (changed) " Screen is now ${after.appLabel}." else ""}"
            } else {
                result.message
            }

            val sourceNote = if (usedGrounding) "$verifyText (grounded command)" else verifyText
            recordStepLog(taskId, step, AgentPhase.VERIFY.name, action, approved, result.success, sourceNote)
            stepLog += "Step $step: ${action.actionType} \"${action.targetLabel}\" -> $sourceNote"

            if (!result.success) {
                report = buildFinalReport(stepLog, "Stopped on step $step: $verifyText")
                break
            }

            // If we opened an app and the user still has a search query remaining, keep looping!
            val stillNeedsSearch = parsedIntent != null &&
                parsedIntent.searchQuery.isNotBlank() &&
                !stepLog.any { it.contains("SET_TEXT") && it.contains(parsedIntent.searchQuery, ignoreCase = true) }

            if (plan.isTaskComplete && !stillNeedsSearch) {
                report = buildFinalReport(stepLog, plan.finalReport.ifBlank { verifyText })
                break
            }
            if (step < limit) {
                pushPhase(taskId, instruction, AgentPhase.REPEAT, step, limit, "Moving to next step…")
                delay(220L)
            } else {
                report = buildFinalReport(stepLog, "Finished $limit steps. Latest: $verifyText")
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
            ?: return ActionExecutionResult(false, "Enable Overtake AI Accessibility Service to perform device actions.")
        return when (action.actionType) {
            AgentActionType.CLICK -> svc.executeClick(action.targetNodeId, action.targetLabel)
            AgentActionType.SET_TEXT -> svc.executeSetText(
                nodeId = action.targetNodeId,
                newText = action.inputText,
                fallbackLabel = action.targetLabel,
                submitAfter = action.submitAfter,
            )
            AgentActionType.PRESS_ENTER -> svc.executeImeEnter(action.targetNodeId, action.targetLabel)
            AgentActionType.SCROLL_FORWARD -> svc.executeScroll(action.targetNodeId, forward = true)
            AgentActionType.SCROLL_BACKWARD -> svc.executeScroll(action.targetNodeId, forward = false)
            AgentActionType.OPEN_APP -> svc.launchApp(action.targetLabel.ifBlank { action.inputText })
            AgentActionType.GLOBAL_BACK -> svc.executeGlobalBack()
            AgentActionType.GLOBAL_HOME -> svc.executeGlobalHome()
            AgentActionType.GLOBAL_RECENTS -> svc.executeGlobalRecents()
            AgentActionType.RESPOND_ONLY, AgentActionType.COMPLETE -> ActionExecutionResult(true, "Done.")
        }
    }

    private fun buildFinalReport(stepLog: List<String>, headline: String): String {
        if (stepLog.isEmpty()) return headline
        return buildString {
            appendLine(headline.trim())
            appendLine()
            stepLog.forEach { appendLine("• $it") }
        }.trim()
    }

    private fun shouldUseGrounding(
        candidate: PlannedAction?,
        parsedIntent: ExplicitIntent?,
        screen: ScreenContext,
        stepLog: List<String>,
        step: Int,
    ): Boolean {
        if (parsedIntent == null) return false
        if (step > 4) return false
        val qwenMissedAction = candidate == null ||
            candidate.actionType == AgentActionType.RESPOND_ONLY ||
            candidate.actionType == AgentActionType.COMPLETE
        if (!qwenMissedAction) return false
        val hasApp = parsedIntent.appName.isNotBlank() &&
            !screen.appLabel.contains(parsedIntent.appName, ignoreCase = true) &&
            !stepLog.any { it.contains("OPEN_APP") }
        val hasSearch = parsedIntent.searchQuery.isNotBlank() &&
            !stepLog.any { it.contains("SET_TEXT") }
        return hasApp || hasSearch
    }

    private fun buildGroundedAction(
        intent: ExplicitIntent,
        screen: ScreenContext,
        stepLog: List<String>,
    ): PlannedAction? {
        val openedAlready = stepLog.any { it.contains("OPEN_APP") } ||
            (intent.appName.isNotBlank() && screen.appLabel.contains(intent.appName, ignoreCase = true))

        if (intent.appName.isNotBlank() && !openedAlready) {
            return PlannedAction(
                actionType = AgentActionType.OPEN_APP,
                targetLabel = intent.appName,
                rationale = "Launch ${intent.appName} to complete your request.",
            )
        }

        if (intent.searchQuery.isNotBlank()) {
            // If an editable search field is visible, type and submit immediately
            val editable = screen.elements.firstOrNull {
                !it.isPasswordProtected && it.isEditable &&
                    (it.displayLabel.contains("search", ignoreCase = true) ||
                        it.viewIdResourceName.contains("search", ignoreCase = true))
            } ?: screen.elements.firstOrNull { !it.isPasswordProtected && it.isEditable }

            if (editable != null) {
                return PlannedAction(
                    actionType = AgentActionType.SET_TEXT,
                    targetNodeId = editable.nodeId,
                    targetLabel = editable.displayLabel,
                    inputText = intent.searchQuery,
                    rationale = "Search for \"${intent.searchQuery}\" in ${screen.appLabel}.",
                    submitAfter = true,
                )
            }

            // Otherwise tap the Search icon/button to open the input field
            val searchBtn = screen.elements.firstOrNull {
                !it.isPasswordProtected && it.isClickable &&
                    (it.contentDescription.contains("search", ignoreCase = true) ||
                        it.text.contains("search", ignoreCase = true) ||
                        it.viewIdResourceName.contains("search", ignoreCase = true))
            }
            if (searchBtn != null) {
                return PlannedAction(
                    actionType = AgentActionType.CLICK,
                    targetNodeId = searchBtn.nodeId,
                    targetLabel = searchBtn.displayLabel,
                    rationale = "Open search bar in ${screen.appLabel}.",
                )
            }
        }
        return null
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
        appendLine("You are Overtake AI, an autonomous local Android device agent powered by Qwen via llama.cpp.")
        appendLine("You HAVE real control over this Android phone through Android Accessibility APIs.")
        appendLine("When the user asks you to open an app, tap, search, type, or scroll, DO IT directly by outputting a JSON action.")
        appendLine("Available action types: OPEN_APP, CLICK, SET_TEXT, PRESS_ENTER, SCROLL_FORWARD, SCROLL_BACKWARD, GLOBAL_BACK, GLOBAL_HOME, GLOBAL_RECENTS, RESPOND_ONLY, COMPLETE.")
        appendLine("Respond with ONE valid JSON object only, no markdown commentary:")
        appendLine("""{"understanding":"Open YouTube to search","complete":false,"report":"","actions":[{"type":"OPEN_APP","nodeId":"","label":"YouTube","text":"","submit":false,"reason":"Open YouTube first"}]}""")
        appendLine("Rules:")
        appendLine("- If the requested app is not open yet, output OPEN_APP first with complete:false.")
        appendLine("- For typing in a search box, output SET_TEXT with text and submit:true.")
        appendLine("- Never touch password fields. Only use visible nodeIds from the screen list.")
        appendLine("- Mode: ${mode.name}.")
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
            appendLine("DONE SO FAR:")
            history.takeLast(4).forEach { appendLine("- $it") }
        }
        appendLine(screen.toPromptContext())
    }

    internal data class ExplicitIntent(
        val appName: String,
        val searchQuery: String,
    )

    companion object {
        internal fun parseExplicitAppSearchIntent(instruction: String): ExplicitIntent? {
            val trimmed = instruction.trim()
            val lower = trimmed.lowercase()
            val openPrefixes = listOf("enter ", "open ", "launch ", "go to ", "start ")
            val matchedPrefix = openPrefixes.firstOrNull { lower.startsWith(it) }

            if (matchedPrefix != null) {
                val rest = trimmed.substring(matchedPrefix.length).trim()
                val splitToken = listOf(" and search for ", " and search ", " then search for ", " then search ")
                    .firstOrNull { rest.lowercase().contains(it) }
                return if (splitToken != null) {
                    val idx = rest.lowercase().indexOf(splitToken)
                    ExplicitIntent(
                        appName = rest.substring(0, idx).trim(),
                        searchQuery = rest.substring(idx + splitToken.length).trim(),
                    )
                } else {
                    ExplicitIntent(appName = rest.trim(), searchQuery = "")
                }
            }

            if (lower.startsWith("search for ")) {
                return ExplicitIntent(appName = "", searchQuery = trimmed.substring(11).trim())
            }
            if (lower.startsWith("search ")) {
                return ExplicitIntent(appName = "", searchQuery = trimmed.substring(7).trim())
            }
            return null
        }
    }
}
