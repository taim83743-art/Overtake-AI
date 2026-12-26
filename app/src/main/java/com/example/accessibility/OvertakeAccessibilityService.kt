package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe reactive bridge connecting OvertakeAccessibilityService to ViewModel and Overlay UI.
 */
object AccessibilityBridge {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _latestScreen = MutableStateFlow(
        ScreenContext(
            isAccessible = false,
            inaccessibleReason = "Accessibility Service is not enabled yet.",
        )
    )
    val latestScreen: StateFlow<ScreenContext> = _latestScreen.asStateFlow()

    @Volatile
    private var serviceRef: WeakReference<OvertakeAccessibilityService>? = null

    internal fun attach(service: OvertakeAccessibilityService) {
        serviceRef = WeakReference(service)
        _isConnected.value = true
    }

    internal fun detach() {
        serviceRef = null
        _isConnected.value = false
        _latestScreen.value = ScreenContext(
            isAccessible = false,
            inaccessibleReason = "Accessibility Service was disconnected.",
        )
    }

    internal fun publishScreen(context: ScreenContext) {
        _latestScreen.value = context
    }

    fun getService(): OvertakeAccessibilityService? = serviceRef?.get()

    fun refreshNow(): ScreenContext {
        val service = serviceRef?.get()
            ?: return ScreenContext(
                isAccessible = false,
                inaccessibleReason = "Enable Overtake AI in Android Accessibility Settings to observe screens.",
            )
        return service.captureScreenSnapshot()
    }
}

data class ActionExecutionResult(
    val success: Boolean,
    val message: String,
    val afterScreen: ScreenContext? = null,
)

/**
 * Real Android Accessibility Service that reads exposed UI trees (never collecting password values),
 * detects inaccessible/secure screens gracefully, and executes only user-approved actions.
 */
class OvertakeAccessibilityService : AccessibilityService() {

    private val liveNodeMap = ConcurrentHashMap<String, AccessibilityNodeInfo>()
    private var lastCaptureTime = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityBridge.attach(this)
        captureScreenSnapshot()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val now = System.currentTimeMillis()
        if (now - lastCaptureTime < 220L) return
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg == "com.android.systemui" && event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return
        }
        // Skip noisy self content updates while overlay bubble/panel is active
        if (pkg == packageName && event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return
        }
        captureScreenSnapshot()
    }

    override fun onInterrupt() {
        // Respect system interruption immediately
    }

    override fun onDestroy() {
        clearLiveNodeMap()
        AccessibilityBridge.detach()
        super.onDestroy()
    }

    fun captureScreenSnapshot(): ScreenContext {
        lastCaptureTime = System.currentTimeMillis()
        val root = selectTargetWindowRoot()
        if (root == null) {
            val inaccessible = ScreenContext(
                isAccessible = false,
                inaccessibleReason = "Active screen did not expose accessibility content (it may be protected with FLAG_SECURE, a system dialog, or transitioning).",
                timestamp = lastCaptureTime,
            )
            AccessibilityBridge.publishScreen(inaccessible)
            return inaccessible
        }

        val packageName = root.packageName?.toString().orEmpty()
        val appLabel = resolveAppLabel(packageName)
        val windowTitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { root.window?.title?.toString().orEmpty() }.getOrDefault("")
        } else {
            ""
        }

        clearLiveNodeMap()
        val snapshots = mutableListOf<UiNodeSnapshot>()
        var redactedPasswords = 0
        var counter = 1
        val maxNodes = 90
        val maxDepth = 16

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > maxDepth || snapshots.size >= maxNodes) return

            val isPassword = node.isPassword
            if (isPassword) redactedPasswords++

            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val text = if (isPassword) "" else node.text?.toString().orEmpty().trim()
            val desc = if (isPassword) "" else node.contentDescription?.toString().orEmpty().trim()
            val viewId = node.viewIdResourceName?.toString().orEmpty()
            val isInteractive = node.isClickable || node.isEditable || node.isScrollable || node.isCheckable
            val hasInfo = text.isNotEmpty() || desc.isNotEmpty() || isPassword

            if ((isInteractive || hasInfo) && node.isVisibleToUser && bounds.width() > 0 && bounds.height() > 0) {
                val id = "n$counter"
                counter++
                val className = node.className?.toString().orEmpty()
                snapshots += UiNodeSnapshot(
                    nodeId = id,
                    className = className,
                    simpleType = classifyNodeType(className, node),
                    text = text.take(120),
                    contentDescription = desc.take(120),
                    viewIdResourceName = viewId,
                    bounds = bounds,
                    isClickable = node.isClickable,
                    isEditable = node.isEditable,
                    isScrollable = node.isScrollable,
                    isCheckable = node.isCheckable,
                    isChecked = node.isChecked,
                    isEnabled = node.isEnabled,
                    isFocused = node.isFocused,
                    isPasswordProtected = isPassword,
                )
                liveNodeMap[id] = node
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (snapshots.size >= maxNodes) break
                val child = runCatching { node.getChild(i) }.getOrNull()
                traverse(child, depth + 1)
            }
        }

        traverse(root, 0)

        val ctx = if (snapshots.isEmpty()) {
            ScreenContext(
                packageName = packageName,
                appLabel = appLabel,
                windowTitle = windowTitle,
                isAccessible = false,
                inaccessibleReason = "$appLabel is open, but no accessible text or interactive nodes are exposed on this screen.",
                elementCount = 0,
                redactedPasswordCount = redactedPasswords,
                elements = emptyList(),
                timestamp = lastCaptureTime,
            )
        } else {
            ScreenContext(
                packageName = packageName,
                appLabel = appLabel,
                windowTitle = windowTitle,
                isAccessible = true,
                inaccessibleReason = null,
                elementCount = snapshots.size,
                redactedPasswordCount = redactedPasswords,
                elements = snapshots,
                timestamp = lastCaptureTime,
            )
        }
        AccessibilityBridge.publishScreen(ctx)
        return ctx
    }

    fun executeClick(nodeId: String, fallbackLabel: String = ""): ActionExecutionResult {
        val node = findLiveNode(nodeId, fallbackLabel)
            ?: return ActionExecutionResult(false, "Target element '$nodeId' is no longer visible on screen.")

        // Never interact with password fields silently
        if (node.isPassword) {
            return ActionExecutionResult(false, "Refused: cannot interact automatically with password fields.")
        }

        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 5) {
            val isClickEnabled = runCatching { current.isClickable && current.isEnabled }.getOrDefault(false)
            if (isClickEnabled) {
                val ok = runCatching { current.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                val label = runCatching {
                    current.text?.toString() ?: current.contentDescription?.toString()
                }.getOrNull() ?: nodeId
                return ActionExecutionResult(
                    success = ok,
                    message = if (ok) "Clicked \"$label\"." else "Android declined click on \"$label\".",
                )
            }
            current = runCatching { current.parent }.getOrNull()
            depth++
        }
        val ok = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        return ActionExecutionResult(ok, if (ok) "Clicked element $nodeId." else "Element $nodeId is not clickable.")
    }

    fun executeSetText(
        nodeId: String,
        newText: String,
        fallbackLabel: String = "",
        submitAfter: Boolean = false,
    ): ActionExecutionResult {
        val node = findLiveNode(nodeId, fallbackLabel)
            ?: liveNodeMap.values.firstOrNull {
                !runCatching { it.isPassword }.getOrDefault(true) &&
                    runCatching { it.isEditable && it.isVisibleToUser }.getOrDefault(false)
            }
            ?: return ActionExecutionResult(false, "Text field '$nodeId' is no longer visible on screen.")
        if (runCatching { node.isPassword }.getOrDefault(true)) {
            return ActionExecutionResult(false, "Refused: cannot type into protected password fields.")
        }
        if (!runCatching { node.isEditable }.getOrDefault(false)) {
            return ActionExecutionResult(false, "Target '$nodeId' is not an editable text field.")
        }
        runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }
        val ok = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) }.getOrDefault(false)
        if (!ok) {
            return ActionExecutionResult(false, "Android declined text entry on $nodeId.")
        }
        if (submitAfter) {
            val submitted = performImeEnterOnNode(node) || clickLikelySubmitButton()
            return ActionExecutionResult(
                success = true,
                message = if (submitted) {
                    "Entered \"$newText\" and submitted."
                } else {
                    "Entered \"$newText\" (submit control not exposed)."
                },
            )
        }
        return ActionExecutionResult(
            success = true,
            message = "Entered \"$newText\" into field $nodeId.",
        )
    }

    fun executeImeEnter(nodeId: String = "", fallbackLabel: String = ""): ActionExecutionResult {
        val candidate = findLiveNode(nodeId, fallbackLabel)
            ?: liveNodeMap.values.firstOrNull {
                !runCatching { it.isPassword }.getOrDefault(true) &&
                    runCatching { it.isFocused && it.isEditable }.getOrDefault(false)
            }
            ?: liveNodeMap.values.firstOrNull {
                !runCatching { it.isPassword }.getOrDefault(true) &&
                    runCatching { it.isEditable }.getOrDefault(false)
            }
        val ok = (candidate != null && performImeEnterOnNode(candidate)) || clickLikelySubmitButton()
        return ActionExecutionResult(
            success = ok,
            message = if (ok) "Submitted search/enter action." else "No active search/enter action available on this screen.",
        )
    }

    private fun performImeEnterOnNode(node: AccessibilityNodeInfo): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }.getOrDefault(false)
        } else {
            false
        }
    }

    private fun clickLikelySubmitButton(): Boolean {
        val submitLabels = listOf("search", "submit", "go", "done")
        val target = liveNodeMap.values.firstOrNull { node ->
            val clickable = runCatching { node.isClickable && node.isEnabled && !node.isPassword }.getOrDefault(false)
            if (!clickable) return@firstOrNull false
            val text = runCatching { node.text?.toString().orEmpty() }.getOrDefault("").lowercase()
            val desc = runCatching { node.contentDescription?.toString().orEmpty() }.getOrDefault("").lowercase()
            submitLabels.any { text == it || desc == it || desc.contains("search") }
        }
        return target != null && runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
    }

    fun executeScroll(nodeId: String, forward: Boolean): ActionExecutionResult {
        val target = liveNodeMap[nodeId]?.takeIf { runCatching { it.isScrollable }.getOrDefault(false) }
            ?: liveNodeMap.values.firstOrNull { runCatching { it.isScrollable }.getOrDefault(false) }
            ?: return ActionExecutionResult(false, "No scrollable container detected on this screen.")
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        val ok = runCatching { target.performAction(action) }.getOrDefault(false)
        return ActionExecutionResult(
            success = ok,
            message = if (ok) {
                if (forward) "Scrolled down." else "Scrolled up."
            } else {
                "Reached end of scrollable view."
            },
        )
    }

    fun executeGlobalBack(): ActionExecutionResult {
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        return ActionExecutionResult(ok, if (ok) "Navigated Back." else "Global Back action failed.")
    }

    fun executeGlobalHome(): ActionExecutionResult {
        val ok = performGlobalAction(GLOBAL_ACTION_HOME)
        return ActionExecutionResult(ok, if (ok) "Returned to Home screen." else "Global Home action failed.")
    }

    fun executeGlobalRecents(): ActionExecutionResult {
        val ok = performGlobalAction(GLOBAL_ACTION_RECENTS)
        return ActionExecutionResult(ok, if (ok) "Opened Recent Apps." else "Global Recents action failed.")
    }

    fun launchApp(appNameOrPackage: String): ActionExecutionResult {
        val pm = packageManager
        val raw = appNameOrPackage.trim()
        val aliasPkg = COMMON_APP_PACKAGES[raw.lowercase()]
        val directCandidates = listOfNotNull(raw, aliasPkg)
        for (pkg in directCandidates) {
            val directIntent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (directIntent != null) {
                directIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                val launched = runCatching { startActivity(directIntent) }.isSuccess
                if (launched) {
                    return ActionExecutionResult(true, "Launched ${resolveAppLabel(pkg)}.")
                }
            }
        }

        val query = raw.lowercase()
        val normQuery = query.filter { it.isLetterOrDigit() }
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrDefault(emptyList())
        val matched = apps.firstOrNull {
            it.loadLabel(pm).toString().equals(raw, ignoreCase = true)
        } ?: apps.firstOrNull {
            val lbl = it.loadLabel(pm).toString().lowercase().filter { ch -> ch.isLetterOrDigit() }
            normQuery.isNotEmpty() && lbl == normQuery
        } ?: apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase().contains(query) ||
                it.activityInfo.packageName.lowercase().contains(query)
        }

        return if (matched != null) {
            val intent = runCatching { pm.getLaunchIntentForPackage(matched.activityInfo.packageName) }.getOrNull()
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                val launched = runCatching { startActivity(intent) }.isSuccess
                ActionExecutionResult(
                    launched,
                    if (launched) "Launched ${matched.loadLabel(pm)}." else "Failed to launch ${matched.loadLabel(pm)}.",
                )
            } else {
                ActionExecutionResult(false, "Found ${matched.loadLabel(pm)} but could not resolve launch intent.")
            }
        } else {
            ActionExecutionResult(false, "No installed launchable app matched \"$appNameOrPackage\".")
        }
    }

    /**
     * Picks the real foreground app window while skipping Overtake AI's own floating overlay window
     * so the agent always sees the app behind the bubble.
     */
    private fun selectTargetWindowRoot(): AccessibilityNodeInfo? {
        val allWindows = runCatching { windows }.getOrDefault(emptyList())
        if (allWindows.isNotEmpty()) {
            val candidate = allWindows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.layer }
                .mapNotNull { win -> runCatching { win.root }.getOrNull() }
                .firstOrNull { root ->
                    val pkg = root.packageName?.toString().orEmpty()
                    pkg.isNotBlank() && pkg != packageName && pkg != "com.android.systemui"
                }
            if (candidate != null) return candidate
        }
        return runCatching { rootInActiveWindow }.getOrNull()
    }

    companion object {
        private val COMMON_APP_PACKAGES = mapOf(
            "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "browser" to "com.android.chrome",
            "settings" to "com.android.settings",
            "camera" to "com.android.camera",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "gmail" to "com.google.android.gm",
            "messages" to "com.google.android.apps.messaging",
            "calendar" to "com.google.android.calendar",
            "clock" to "com.google.android.deskclock",
            "photos" to "com.google.android.apps.photos",
            "play store" to "com.android.vending",
            "calculator" to "com.google.android.calculator",
            "spotify" to "com.spotify.music",
            "whatsapp" to "com.whatsapp",
            "telegram" to "org.telegram.messenger",
            "instagram" to "com.instagram.android",
        )
    }

    private fun findLiveNode(nodeId: String, fallbackLabel: String): AccessibilityNodeInfo? {
        liveNodeMap[nodeId]?.let { return it }
        if (fallbackLabel.isBlank()) return null
        val needle = fallbackLabel.lowercase()
        return liveNodeMap.values.firstOrNull { node ->
            !node.isPassword && (
                node.text?.toString()?.lowercase()?.contains(needle) == true ||
                    node.contentDescription?.toString()?.lowercase()?.contains(needle) == true
                )
        }
    }

    private fun classifyNodeType(className: String, node: AccessibilityNodeInfo): String {
        val lower = className.lowercase()
        return when {
            node.isPassword -> "Password"
            node.isEditable || lower.contains("edittext") -> "TextField"
            lower.contains("switch") || lower.contains("toggle") || node.isCheckable -> "Switch"
            lower.contains("button") || node.isClickable -> "Button"
            lower.contains("recyclerview") || lower.contains("scrollview") || node.isScrollable -> "Scroll"
            lower.contains("imageview") -> "Icon"
            lower.contains("textview") -> "Text"
            else -> "View"
        }
    }

    private fun resolveAppLabel(packageName: String): String {
        if (packageName.isBlank()) return "Unknown app"
        return runCatching {
            val info = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    private fun clearLiveNodeMap() {
        liveNodeMap.clear()
    }
}
