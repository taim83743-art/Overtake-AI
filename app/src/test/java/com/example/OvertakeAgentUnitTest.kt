package com.example

import com.example.accessibility.ScreenContext
import com.example.accessibility.UiNodeSnapshot
import com.example.agent.AgentActionType
import com.example.agent.PlannedAction
import com.example.agent.RiskLevel
import com.example.agent.SafetyGuard
import com.example.agent.StructuredPlanParser
import com.example.ai.model.CompatibilityLevel
import com.example.ai.model.DeviceHardwareInfo
import com.example.ai.model.HardwareInspector
import com.example.ai.model.QwenModelCatalog
import com.example.data.prefs.UserSettings
import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OvertakeAgentUnitTest {

    @Test
    fun safetyGuardRequiresConfirmationForPaymentsDeletesMessagesAndSettings() {
        val settings = UserSettings()
        val pay = PlannedAction(AgentActionType.CLICK, "n1", "Pay $49.00 Now")
        assertEquals(
            RiskLevel.HIGH_CONFIRM_REQUIRED,
            SafetyGuard.assess(pay, "buy item", "com.shop.app", settings).riskLevel,
        )

        val del = PlannedAction(AgentActionType.CLICK, "n2", "Delete All Files")
        assertEquals(
            RiskLevel.HIGH_CONFIRM_REQUIRED,
            SafetyGuard.assess(del, "clean up", "com.files.app", settings).riskLevel,
        )

        val send = PlannedAction(AgentActionType.CLICK, "n3", "Send Message")
        assertEquals(
            RiskLevel.HIGH_CONFIRM_REQUIRED,
            SafetyGuard.assess(send, "reply to Alex", "com.chat.app", settings).riskLevel,
        )

        val wifi = PlannedAction(AgentActionType.CLICK, "n4", "Wi-Fi Toggle")
        assertEquals(
            RiskLevel.HIGH_CONFIRM_REQUIRED,
            SafetyGuard.assess(wifi, "turn off wifi", "com.android.settings", settings).riskLevel,
        )

        val scroll = PlannedAction(AgentActionType.SCROLL_FORWARD, "n5", "List")
        assertEquals(
            RiskLevel.SAFE,
            SafetyGuard.assess(scroll, "scroll down", "com.notes.app", settings).riskLevel,
        )
    }

    @Test
    fun structuredPlanParserExtractsValidActionsAndBlocksPasswords() {
        val screen = ScreenContext(
            packageName = "com.example.demo",
            appLabel = "Demo App",
            isAccessible = true,
            elementCount = 2,
            elements = listOf(
                UiNodeSnapshot("n1", "android.widget.Button", "Button", "Search", "", "", Rect(0, 0, 100, 48), true, false, false, false, false, true, false, false),
                UiNodeSnapshot("n2", "android.widget.EditText", "Password", "", "", "", Rect(0, 60, 200, 108), true, true, false, false, false, true, false, true),
            ),
        )
        val raw = """
            ```json
            {
              "understanding": "User wants to tap Search",
              "complete": false,
              "report": "",
              "actions": [
                {"type": "CLICK", "nodeId": "n1", "label": "Search", "reason": "Open search"},
                {"type": "SET_TEXT", "nodeId": "n2", "text": "secret", "reason": "Try password"}
              ]
            }
            ```
        """.trimIndent()
        val plan = StructuredPlanParser.parse(raw, screen)
        assertEquals(1, plan.actions.size)
        assertEquals("n1", plan.actions.first().targetNodeId)
        assertEquals(AgentActionType.CLICK, plan.actions.first().actionType)
    }

    @Test
    fun hardwareCompatibilityChecksStorageAndAbi() {
        val lowStorageDevice = DeviceHardwareInfo(
            totalRamMb = 6144,
            availableRamMb = 3000,
            isLowMemory = false,
            totalStorageMb = 64000,
            availableStorageMb = 300,
            cpuCores = 8,
            primaryAbi = "arm64-v8a",
            supportedAbis = listOf("arm64-v8a"),
            androidVersion = "Android 15 (API 35)",
            deviceModel = "Test Phone",
        )
        val smallest = QwenModelCatalog.entries.first()
        val result = HardwareInspector.evaluateCompatibility(lowStorageDevice, smallest.sizeBytes, smallest.ramRequiredMb)
        assertEquals(CompatibilityLevel.INSUFFICIENT_STORAGE, result.level)
        assertFalse(result.canDownload)

        val goodDevice = lowStorageDevice.copy(availableStorageMb = 20000)
        val ok = HardwareInspector.evaluateCompatibility(goodDevice, smallest.sizeBytes, smallest.ramRequiredMb)
        assertTrue(ok.canDownload)
    }

    @Test
    fun structuredPlanParserHandlesFencedJsonNestedBracesAndShorthandWithoutRegex() {
        val screen = ScreenContext(
            packageName = "com.android.launcher",
            appLabel = "Home",
            isAccessible = true,
            elementCount = 0,
            elements = emptyList(),
        )
        val nestedRaw = """
            Here is the plan:
            ```json
            {"understanding":"Open YouTube {video}","complete":false,"report":"","actions":[{"type":"OPEN_APP","label":"YouTube","text":"","reason":"Launch app"}]}
            ```
        """.trimIndent()
        val plan = StructuredPlanParser.parse(nestedRaw, screen)
        assertEquals(1, plan.actions.size)
        assertEquals(AgentActionType.OPEN_APP, plan.actions.first().actionType)
        assertEquals("YouTube", plan.actions.first().targetLabel)

        val shorthand = StructuredPlanParser.parse("""{"open_app": "YouTube"}""", screen)
        assertEquals(AgentActionType.OPEN_APP, shorthand.actions.first().actionType)
        assertEquals("YouTube", shorthand.actions.first().targetLabel)

        val enterAction = StructuredPlanParser.parse("""{"type":"PRESS_ENTER","reason":"Submit"}""", screen)
        assertEquals(AgentActionType.PRESS_ENTER, enterAction.actions.first().actionType)
    }

    @Test
    fun explicitAppAndSearchIntentParserExtractsTargetAndQuery() {
        val parsed = com.example.agent.TaskAutomationEngine.parseExplicitAppSearchIntent("enter youtube and search for chatgpt")
        assertEquals("youtube", parsed?.appName)
        assertEquals("chatgpt", parsed?.searchQuery)

        val openOnly = com.example.agent.TaskAutomationEngine.parseExplicitAppSearchIntent("Open Settings")
        assertEquals("Settings", openOnly?.appName)
        assertEquals("", openOnly?.searchQuery)
    }

    @Test
    fun safetyGuardAllowsSafeOpenAppAndPressEnter() {
        val settings = UserSettings()
        val openYt = PlannedAction(AgentActionType.OPEN_APP, "", "YouTube", "", "Launch YouTube")
        assertEquals(
            RiskLevel.SAFE,
            SafetyGuard.assess(openYt, "enter youtube and search for chatgpt", "com.android.launcher", settings).riskLevel,
        )
        val submit = PlannedAction(AgentActionType.PRESS_ENTER, "n1", "Search")
        assertEquals(
            RiskLevel.SAFE,
            SafetyGuard.assess(submit, "search for chatgpt", "com.google.android.youtube", settings).riskLevel,
        )
    }
}
