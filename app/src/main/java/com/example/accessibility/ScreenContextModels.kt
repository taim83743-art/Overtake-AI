package com.example.accessibility

import android.graphics.Rect

data class UiNodeSnapshot(
    val nodeId: String,
    val className: String,
    val simpleType: String, // "Button", "TextField", "Text", "Switch", "Scroll", "Item", "Icon"
    val text: String,
    val contentDescription: String,
    val viewIdResourceName: String,
    val bounds: Rect,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val isCheckable: Boolean,
    val isChecked: Boolean,
    val isEnabled: Boolean,
    val isFocused: Boolean,
    val isPasswordProtected: Boolean,
) {
    val displayLabel: String
        get() = when {
            isPasswordProtected -> "[Protected Password Field]"
            text.isNotBlank() -> text
            contentDescription.isNotBlank() -> contentDescription
            viewIdResourceName.isNotBlank() -> viewIdResourceName.substringAfterLast('/')
            else -> simpleType
        }

    val supportedActions: List<String>
        get() = buildList {
            if (isClickable) add("CLICK")
            if (isEditable && !isPasswordProtected) add("SET_TEXT")
            if (isScrollable) {
                add("SCROLL_FORWARD")
                add("SCROLL_BACKWARD")
            }
            if (isCheckable) add("TOGGLE")
        }

    fun toCompactPromptLine(): String {
        val actions = if (supportedActions.isEmpty()) "READ_ONLY" else supportedActions.joinToString(",")
        val flags = buildList {
            if (isCheckable) add(if (isChecked) "CHECKED" else "UNCHECKED")
            if (!isEnabled) add("DISABLED")
            if (isFocused) add("FOCUSED")
        }.joinToString(" ")
        val labelSafe = displayLabel.replace("\n", " ").take(64)
        return "[$nodeId] $simpleType \"$labelSafe\" actions=[$actions]${if (flags.isNotEmpty()) " ($flags)" else ""}"
    }
}

data class ScreenContext(
    val packageName: String = "",
    val appLabel: String = "No active window",
    val windowTitle: String = "",
    val isAccessible: Boolean = false,
    val inaccessibleReason: String? = null,
    val elementCount: Int = 0,
    val redactedPasswordCount: Int = 0,
    val elements: List<UiNodeSnapshot> = emptyList(),
    val timestamp: Long = System.currentTimeMillis(),
) {
    fun toPromptContext(maxNodes: Int = 36): String {
        if (!isAccessible) {
            return "SCREEN_STATUS: INACCESSIBLE\nREASON: ${inaccessibleReason ?: "Window content not exposed by Android."}"
        }
        val header = buildString {
            appendLine("APP: $appLabel ($packageName)")
            if (windowTitle.isNotBlank()) appendLine("WINDOW: $windowTitle")
            appendLine("VISIBLE_ELEMENTS: ${elements.size} (passwords redacted: $redactedPasswordCount)")
        }
        val interactiveFirst = elements
            .sortedByDescending { (it.isClickable || it.isEditable || it.isScrollable) }
            .take(maxNodes)
        val lines = interactiveFirst.joinToString("\n") { it.toCompactPromptLine() }
        return header + lines
    }
}
