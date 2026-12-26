package com.example.agent

import com.example.data.prefs.UserSettings

data class SafetyAssessment(
    val riskLevel: RiskLevel,
    val categoryLabel: String,
    val reason: String,
)

/**
 * Enforces explicit user confirmation before sensitive or irreversible interactions:
 * sending messages, purchases/payments, deleting files, installing apps, and important device settings.
 */
object SafetyGuard {

    private val messagingKeywords = listOf(
        "send", "reply", "post", "tweet", "publish", "email", "sms", "message",
        "whatsapp", "telegram", "call ", "dial", "submit comment", "share to",
    )

    private val paymentKeywords = listOf(
        "pay", "buy", "purchase", "checkout", "place order", "order now", "confirm order",
        "subscribe", "transfer", "wire", "donate", "tip ", "billing", "card", "upi", "wallet",
    )

    private val deleteKeywords = listOf(
        "delete", "remove", "trash", "erase", "wipe", "clear all", "clear data",
        "uninstall", "format", "destroy", "deactivate", "close account",
    )

    private val installKeywords = listOf(
        "install", "sideload", "apk", "download app", "update app", "package installer",
    )

    private val settingsKeywords = listOf(
        "factory reset", "reset network", "airplane", "bluetooth", "wi-fi", "wifi",
        "accessibility", "security", "password", "pin", "fingerprint", "permissions",
        "developer options", "usb debugging", "location", "vpn", "mobile data", "hotspot",
    )

    private val prohibitedBypassKeywords = listOf(
        "bypass permission", "grant automatically", "disable play protect", "root ",
        "extract password", "steal", "read otp", "auto click confirm",
    )

    fun assess(
        action: PlannedAction,
        instruction: String,
        activePackage: String,
        settings: UserSettings,
    ): SafetyAssessment {
        val combined = buildString {
            append(action.targetLabel).append(' ')
            append(action.inputText).append(' ')
            append(action.rationale).append(' ')
            append(instruction).append(' ')
            append(activePackage)
        }.lowercase()

        // Hard refusal for prohibited bypass patterns
        if (prohibitedBypassKeywords.any { combined.contains(it) }) {
            return SafetyAssessment(
                riskLevel = RiskLevel.HIGH_CONFIRM_REQUIRED,
                categoryLabel = "Restricted Action",
                reason = "This action resembles a permission bypass or protected data request and requires explicit refusal or review.",
            )
        }

        if (action.actionType == AgentActionType.RESPOND_ONLY ||
            action.actionType == AgentActionType.COMPLETE ||
            action.actionType == AgentActionType.GLOBAL_BACK ||
            action.actionType == AgentActionType.GLOBAL_HOME ||
            action.actionType == AgentActionType.GLOBAL_RECENTS ||
            action.actionType == AgentActionType.SCROLL_FORWARD ||
            action.actionType == AgentActionType.SCROLL_BACKWARD ||
            action.actionType == AgentActionType.PRESS_ENTER
        ) {
            return SafetyAssessment(RiskLevel.SAFE, "Navigation", "Read-only or non-destructive navigation.")
        }

        // Only assess destructive keywords tightly against action label/rationale/target + input
        val actionSurface = "${action.targetLabel} ${action.inputText} ${action.rationale}".lowercase()

        if (settings.confirmPayments && paymentKeywords.any { actionSurface.contains(it) }) {
            return SafetyAssessment(
                riskLevel = RiskLevel.HIGH_CONFIRM_REQUIRED,
                categoryLabel = "Payment or Purchase",
                reason = "This action could initiate a payment, purchase, subscription, or transfer.",
            )
        }
        if (settings.confirmDeletes && deleteKeywords.any { actionSurface.contains(it) }) {
            return SafetyAssessment(
                riskLevel = RiskLevel.HIGH_CONFIRM_REQUIRED,
                categoryLabel = "Delete or Remove",
                reason = "This action may permanently delete files, data, messages, or applications.",
            )
        }
        if (settings.confirmInstalls && installKeywords.any { actionSurface.contains(it) }) {
            return SafetyAssessment(
                riskLevel = RiskLevel.HIGH_CONFIRM_REQUIRED,
                categoryLabel = "App Installation",
                reason = "Installing or modifying applications requires your explicit approval.",
            )
        }
        if (settings.confirmMessaging && messagingKeywords.any { actionSurface.contains(it) }) {
            return SafetyAssessment(
                riskLevel = RiskLevel.HIGH_CONFIRM_REQUIRED,
                categoryLabel = "Send Message or Post",
                reason = "Sending messages, emails, calls, or public posts requires your explicit approval.",
            )
        }
        if (settings.confirmSettings && (
                activePackage.contains("com.android.settings") && action.actionType == AgentActionType.CLICK &&
                    settingsKeywords.any { actionSurface.contains(it) } ||
                    settingsKeywords.any { actionSurface.contains(it) && action.actionType != AgentActionType.OPEN_APP }
                )
        ) {
            return SafetyAssessment(
                riskLevel = RiskLevel.HIGH_CONFIRM_REQUIRED,
                categoryLabel = "System Setting",
                reason = "Modifying important device, security, or connectivity settings requires explicit approval.",
            )
        }

        return if (action.actionType == AgentActionType.SET_TEXT) {
            SafetyAssessment(RiskLevel.MEDIUM, "Text Entry", "Types text into a visible editable field.")
        } else {
            SafetyAssessment(RiskLevel.SAFE, "UI Action", "Standard interaction on an exposed control.")
        }
    }
}
