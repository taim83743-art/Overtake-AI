package com.example.agent

import com.example.accessibility.ScreenContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses and validates structured JSON action plans emitted by the local Qwen model.
 * Uses pure string scanning (zero regex braces) so Android ICU regex engines can never crash,
 * handles flexible keys produced by small quantized models (0.5B–3B), and strictly blocks
 * interactions with protected password nodes.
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
                val actionsJson = parsed.optJSONArray("actions")
                    ?: parsed.optJSONArray("steps")
                    ?: JSONArray()
                val validatedActions = mutableListOf<PlannedAction>()

                for (i in 0 until actionsJson.length()) {
                    val obj = actionsJson.optJSONObject(i) ?: continue
                    val action = parseAction(obj, screenContext)
                    if (action != null) validatedActions += action
                }

                // Fallback if small model returned a single top-level action object
                if (validatedActions.isEmpty()) {
                    parseAction(parsed, screenContext)?.let { validatedActions += it }
                }

                // Fallback if model returned shorthand {"open_app": "YouTube"}
                if (validatedActions.isEmpty()) {
                    val shorthandApp = parsed.optString("open_app", parsed.optString("launch_app", "")).trim()
                    if (shorthandApp.isNotBlank()) {
                        validatedActions += PlannedAction(
                            actionType = AgentActionType.OPEN_APP,
                            targetLabel = shorthandApp,
                            rationale = "Open $shorthandApp as requested.",
                        )
                    }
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
            .replace("<|endoftext|>", "")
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
            "SET_TEXT", "TYPE", "INPUT", "ENTER_TEXT", "SEARCH" -> AgentActionType.SET_TEXT
            "PRESS_ENTER", "SUBMIT", "IME_ENTER", "ENTER" -> AgentActionType.PRESS_ENTER
            "SCROLL_FORWARD", "SCROLL_DOWN", "SCROLL" -> AgentActionType.SCROLL_FORWARD
            "SCROLL_BACKWARD", "SCROLL_UP" -> AgentActionType.SCROLL_BACKWARD
            "OPEN_APP", "LAUNCH_APP", "LAUNCH", "OPEN" -> AgentActionType.OPEN_APP
            "GLOBAL_BACK", "BACK" -> AgentActionType.GLOBAL_BACK
            "GLOBAL_HOME", "HOME" -> AgentActionType.GLOBAL_HOME
            "GLOBAL_RECENTS", "RECENTS" -> AgentActionType.GLOBAL_RECENTS
            "COMPLETE", "DONE", "FINISH" -> AgentActionType.COMPLETE
            "RESPOND_ONLY", "REPLY", "ANSWER", "NONE" -> AgentActionType.RESPOND_ONLY
            else -> return null
        }

        val nodeId = obj.optString("nodeId", obj.optString("targetId", obj.optString("node_id", ""))).trim()
        val rawLabel = obj.optString(
            "label",
            obj.optString("target", obj.optString("app", obj.optString("name", "")))
        ).trim()
        val inputText = obj.optString("text", obj.optString("input", obj.optString("query", ""))).trim()
        val rationale = obj.optString("reason", obj.optString("rationale", "")).trim()
        val submitAfter = obj.optBoolean("submit", rawType == "SEARCH")

        // Validate node IDs against actual captured accessibility tree when targeting a UI node
        val matchedNode = if (nodeId.isNotBlank()) {
            screenContext.elements.firstOrNull { it.nodeId == nodeId }
        } else if (rawLabel.isNotBlank() && (actionType == AgentActionType.CLICK || actionType == AgentActionType.SET_TEXT)) {
            val needle = rawLabel.lowercase()
            screenContext.elements.firstOrNull {
                !it.isPasswordProtected && it.displayLabel.lowercase().contains(needle)
            }
        } else if (actionType == AgentActionType.SET_TEXT) {
            screenContext.elements.firstOrNull {
                !it.isPasswordProtected && it.isEditable
            }
        } else null

        if ((actionType == AgentActionType.CLICK || actionType == AgentActionType.SET_TEXT || actionType == AgentActionType.PRESS_ENTER) &&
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
            submitAfter = submitAfter,
        )
    }

    /**
     * Extracts the first valid JSON object from raw LLM output using character scanning.
     * Avoids Regex braces completely so Android ART/ICU PatternSyntaxException is impossible.
     */
    internal fun extractJsonObject(text: String): String? {
        val cleaned = text
            .replace("<|im_end|>", "")
            .replace("<|endoftext|>", "")

        // Prefer content inside ```json ... ``` or ``` ... ``` markdown fences
        var searchFrom = 0
        while (true) {
            val fenceStart = cleaned.indexOf("```", searchFrom)
            if (fenceStart < 0) break
            val afterOpen = cleaned.indexOf('\n', fenceStart + 3)
            val blockStart = if (afterOpen >= 0) afterOpen + 1 else fenceStart + 3
            val fenceEnd = cleaned.indexOf("```", blockStart)
            if (fenceEnd < 0) break
            val block = cleaned.substring(blockStart, fenceEnd).trim()
            val insideObj = findBalancedJsonObject(block)
            if (insideObj != null) return insideObj
            searchFrom = fenceEnd + 3
        }

        return findBalancedJsonObject(cleaned)
    }

    private fun findBalancedJsonObject(text: String): String? {
        var start = -1
        var depth = 0
        var inString = false
        var escaped = false

        for (i in text.indices) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (inString) continue

            if (ch == '{') {
                if (depth == 0) start = i
                depth++
            } else if (ch == '}' && depth > 0) {
                depth--
                if (depth == 0 && start >= 0) {
                    return text.substring(start, i + 1)
                }
            }
        }

        // Fallback if model truncated trailing text after the last brace
        val firstBrace = text.indexOf('{')
        val lastBrace = text.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return text.substring(firstBrace, lastBrace + 1)
        }
        return null
    }
}
