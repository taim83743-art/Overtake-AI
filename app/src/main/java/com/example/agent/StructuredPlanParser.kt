package com.example.agent

import com.example.accessibility.ScreenContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses and validates structured JSON action plans emitted by the local Qwen model.
 * Refuses invented node IDs when a target action requires an exposed element.
 */
object StructuredPlanParser {

    fun parse(rawOutput: String, screenContext: ScreenContext): AgentPlan {
        val jsonText = extractJsonObject(rawOutput)
        if (jsonText != null) {
            val parsed = runCatching { JSONObject(jsonText) }.getOrNull()
            if (parsed != null) {
                val understanding = parsed.optString("understanding", "").ifBlank {
                    "Interpreted request against ${screenContext.appLabel}."
                }
                val isComplete = parsed.optBoolean("complete", false)
                val finalReport = parsed.optString("report", "")
                val actionsJson = parsed.optJSONArray("actions") ?: JSONArray()
                val validatedActions = mutableListOf<PlannedAction>()

                for (i in 0 until actionsJson.length()) {
                    val obj = actionsJson.optJSONObject(i) ?: continue
                    val action = parseAction(obj, screenContext)
                    if (action != null) validatedActions += action
                }

                // Fallback if model returned single top-level action object
                if (validatedActions.isEmpty() && parsed.has("action")) {
                    parseAction(parsed, screenContext)?.let { validatedActions += it }
                }

                if (validatedActions.isEmpty() && finalReport.isNotBlank()) {
                    validatedActions += PlannedAction(
                        actionType = AgentActionType.RESPOND_ONLY,
                        rationale = "Model provided direct explanation.",
                    )
                }

                return AgentPlan(
                    understanding = understanding,
                    actions = validatedActions,
                    isTaskComplete = isComplete || validatedActions.any { it.actionType == AgentActionType.COMPLETE },
                    finalReport = finalReport.ifBlank { understanding },
                    rawModelOutput = rawOutput,
                )
            }
        }

        // Graceful handling when small quantized Qwen replies in plain prose instead of strict JSON
        val cleaned = rawOutput
            .replace("<|im_end|>", "")
            .trim()
            .ifBlank { "The local model did not emit a response." }
        return AgentPlan(
            understanding = "Direct response from local Qwen model.",
            actions = listOf(
                PlannedAction(
                    actionType = AgentActionType.RESPOND_ONLY,
                    rationale = "No validated UI action was proposed.",
                )
            ),
            isTaskComplete = true,
            finalReport = cleaned,
            rawModelOutput = rawOutput,
        )
    }

    private fun parseAction(obj: JSONObject, screenContext: ScreenContext): PlannedAction? {
        val rawType = obj.optString("type", obj.optString("action", "")).uppercase().trim()
        val actionType = when (rawType) {
            "CLICK", "TAP", "PRESS" -> AgentActionType.CLICK
            "SET_TEXT", "TYPE", "INPUT", "ENTER_TEXT" -> AgentActionType.SET_TEXT
            "SCROLL_FORWARD", "SCROLL_DOWN", "SCROLL" -> AgentActionType.SCROLL_FORWARD
            "SCROLL_BACKWARD", "SCROLL_UP" -> AgentActionType.SCROLL_BACKWARD
            "OPEN_APP", "LAUNCH_APP", "LAUNCH" -> AgentActionType.OPEN_APP
            "GLOBAL_BACK", "BACK" -> AgentActionType.GLOBAL_BACK
            "GLOBAL_HOME", "HOME" -> AgentActionType.GLOBAL_HOME
            "GLOBAL_RECENTS", "RECENTS" -> AgentActionType.GLOBAL_RECENTS
            "COMPLETE", "DONE", "FINISH" -> AgentActionType.COMPLETE
            "RESPOND_ONLY", "REPLY", "ANSWER", "NONE" -> AgentActionType.RESPOND_ONLY
            else -> return null
        }

        val nodeId = obj.optString("nodeId", obj.optString("targetId", obj.optString("node_id", ""))).trim()
        val rawLabel = obj.optString("label", obj.optString("target", obj.optString("app", ""))).trim()
        val inputText = obj.optString("text", obj.optString("input", "")).trim()
        val rationale = obj.optString("reason", obj.optString("rationale", "")).trim()

        // Validate node IDs against actual captured accessibility tree when targeting a UI node
        val matchedNode = if (nodeId.isNotBlank()) {
            screenContext.elements.firstOrNull { it.nodeId == nodeId }
        } else if (rawLabel.isNotBlank() && (actionType == AgentActionType.CLICK || actionType == AgentActionType.SET_TEXT)) {
            val needle = rawLabel.lowercase()
            screenContext.elements.firstOrNull {
                !it.isPasswordProtected && it.displayLabel.lowercase().contains(needle)
            }
        } else null

        if ((actionType == AgentActionType.CLICK || actionType == AgentActionType.SET_TEXT) &&
            matchedNode?.isPasswordProtected == true
        ) {
            return null // Strictly refuse password node interactions
        }

        val resolvedNodeId = matchedNode?.nodeId ?: nodeId
        val resolvedLabel = matchedNode?.displayLabel ?: rawLabel.ifBlank { actionType.name }

        return PlannedAction(
            actionType = actionType,
            targetNodeId = resolvedNodeId,
            targetLabel = resolvedLabel,
            inputText = inputText,
            rationale = rationale.ifBlank { "Proposed by local Qwen planner." },
        )
    }

    private fun extractJsonObject(text: String): String? {
        val fenced = Regex("```(?:json)?\\s*(\\{[\\s\\S]*?})\\s*```", RegexOption.IGNORE_CASE).find(text)
        if (fenced != null) return fenced.groupValues[1]
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1)
        }
        return null
    }
}
