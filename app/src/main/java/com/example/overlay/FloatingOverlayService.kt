package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.OvertakeApp
import com.example.R
import com.example.accessibility.AccessibilityBridge
import com.example.ai.runtime.RuntimeState
import com.example.data.prefs.UserSettings
import com.example.ui.components.EmergencyStopButton
import com.example.ui.components.ExpressiveBusyIndicator
import com.example.ui.components.ExpressiveWaveProgress
import com.example.ui.components.OvertakeSkyEmblem
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.OvertakeExpressiveTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Real Android Foreground Overlay Service using TYPE_APPLICATION_OVERLAY and Compose UI.
 * Hosts the movable floating assistant bubble and expandable M3 Expressive control sheet.
 */
class FloatingOverlayService : Service(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var windowManager: WindowManager
    private var composeView: ComposeView? = null
    private lateinit var layoutParams: WindowManager.LayoutParams

    private val expandedState = MutableStateFlow(false)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        createNotificationChannel()
        startForegroundCompat()

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        _isRunning.value = true
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        attachOverlayWindow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as OvertakeApp
        when (intent?.action) {
            ACTION_STOP_TASK -> app.container.taskEngine.cancelTask()
            ACTION_HIDE -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_EXPAND -> setExpanded(true)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        composeView?.let { runCatching { windowManager.removeView(it) } }
        composeView = null
        store.clear()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.overlay_notification_channel_desc)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopTaskIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingOverlayService::class.java).setAction(ACTION_STOP_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val hideIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingOverlayService::class.java).setAction(ACTION_HIDE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_overtake)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.overlay_action_stop), stopTaskIntent)
            .addAction(0, getString(R.string.overlay_action_hide), hideIntent)
            .build()
    }

    private fun attachOverlayWindow() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 260
        }

        val app = application as OvertakeApp
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingOverlayService)
            setViewTreeViewModelStoreOwner(this@FloatingOverlayService)
            setViewTreeSavedStateRegistryOwner(this@FloatingOverlayService)

            setContent {
                val expanded by expandedState.collectAsState()
                val runtimeState by app.container.inferenceEngine.state.collectAsState()
                val taskState by app.container.taskEngine.taskState.collectAsState()
                val voiceState by app.container.voiceController.state.collectAsState()
                val messages by app.container.repository.messages.collectAsState(initial = emptyList())
                val settings by app.container.repository.settings.collectAsState(initial = UserSettings())
                val latestScreen by AccessibilityBridge.latestScreen.collectAsState()

                OvertakeExpressiveTheme(darkTheme = true, dynamicColor = settings.dynamicColor) {
                    if (!expanded) {
                        FloatingBubble(
                            isBusy = taskState.isActive,
                            isModelLoaded = runtimeState is RuntimeState.Ready || runtimeState is RuntimeState.Generating,
                            onDrag = { dx, dy ->
                                val lp = this@FloatingOverlayService.layoutParams
                                lp.x += dx.roundToInt()
                                lp.y = (lp.y + dy.roundToInt()).coerceAtLeast(48)
                                if (this.isAttachedToWindow) {
                                    runCatching { windowManager.updateViewLayout(this, lp) }
                                }
                            },
                            onDragEnd = {
                                val lp = this@FloatingOverlayService.layoutParams
                                val screenW = resources.displayMetrics.widthPixels
                                val viewW = this.width.coerceAtLeast(140)
                                val snapRight = lp.x + viewW / 2 > screenW / 2
                                lp.x = if (snapRight) (screenW - viewW - 12).coerceAtLeast(0) else 12
                                if (this.isAttachedToWindow) {
                                    runCatching { windowManager.updateViewLayout(this, lp) }
                                }
                            },
                            onExpand = { setExpanded(true) },
                            onStop = { app.container.taskEngine.cancelTask() },
                        )
                    } else {
                        ExpandedOverlayPanel(
                            runtimeState = runtimeState,
                            activeScreenLabel = if (latestScreen.isAccessible) {
                                "${latestScreen.appLabel} (${latestScreen.elementCount})"
                            } else {
                                "No screen exposed"
                            },
                            taskPhaseLabel = taskState.phase.label,
                            taskDetail = taskState.statusDetail,
                            isTaskActive = taskState.isActive,
                            stepProgress = if (taskState.maxSteps > 0 && taskState.isActive) {
                                taskState.phase.stepOrder / 7f
                            } else null,
                            lastAssistantMessage = messages.lastOrNull { it.role == "assistant" }?.content.orEmpty(),
                            isListening = voiceState.isListening,
                            transcript = voiceState.partialTranscript,
                            pendingCategory = taskState.pendingConfirmation?.categoryLabel,
                            pendingReason = taskState.pendingConfirmation?.explanation,
                            onRun = { prompt ->
                                serviceScope.launch {
                                    val latest = app.container.repository.settings.first()
                                    app.container.taskEngine.startTask(prompt, latest)
                                }
                            },
                            onToggleVoice = {
                                if (voiceState.isListening) {
                                    app.container.voiceController.stopListening()
                                } else {
                                    app.container.voiceController.startListening()
                                }
                            },
                            onStop = { app.container.taskEngine.cancelTask() },
                            onConfirm = { approved -> app.container.taskEngine.respondToConfirmation(approved) },
                            onCollapse = { setExpanded(false) },
                            onOpenApp = {
                                startActivity(
                                    Intent(this@FloatingOverlayService, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                )
                                setExpanded(false)
                            },
                            onClose = { stopSelf() },
                        )
                    }
                }
            }
        }
        composeView = view
        runCatching {
            windowManager.addView(view, layoutParams)
        }.onFailure {
            composeView = null
            _isRunning.value = false
            stopSelf()
        }
    }

    private fun setExpanded(expand: Boolean) {
        expandedState.value = expand
        val flags = if (expand) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        layoutParams.flags = flags
        layoutParams.softInputMode = if (expand) {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        } else {
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        }
        composeView?.takeIf { it.isAttachedToWindow }?.let {
            runCatching { windowManager.updateViewLayout(it, layoutParams) }
        }
    }

    companion object {
        private const val CHANNEL_ID = "overtake_overlay_channel"
        private const val NOTIFICATION_ID = 7001
        const val ACTION_STOP_TASK = "com.example.overlay.STOP_TASK"
        const val ACTION_HIDE = "com.example.overlay.HIDE"
        const val ACTION_EXPAND = "com.example.overlay.EXPAND"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, FloatingOverlayService::class.java)
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingBubble(
    isBusy: Boolean,
    isModelLoaded: Boolean,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onExpand: () -> Unit,
    onStop: () -> Unit,
) {
    val semantic = LocalSemanticColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .padding(4.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                ) { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            },
    ) {
        Surface(
            onClick = onExpand,
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f),
            shadowElevation = 12.dp,
            border = BorderStroke(
                1.5.dp,
                if (isBusy) MaterialTheme.colorScheme.primary
                else if (isModelLoaded) semantic.accentCyan.copy(alpha = 0.8f)
                else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.size(58.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isBusy) {
                    ExpressiveBusyIndicator(contained = false, modifier = Modifier.size(30.dp))
                } else {
                    OvertakeSkyEmblem(size = 42.dp)
                }
            }
        }
        if (isBusy) {
            EmergencyStopButton(onStop = onStop, testTag = "overlay_bubble_stop_button")
        }
    }
}

@Composable
private fun ExpandedOverlayPanel(
    runtimeState: RuntimeState,
    activeScreenLabel: String,
    taskPhaseLabel: String,
    taskDetail: String,
    isTaskActive: Boolean,
    stepProgress: Float?,
    lastAssistantMessage: String,
    isListening: Boolean,
    transcript: String,
    pendingCategory: String?,
    pendingReason: String?,
    onRun: (String) -> Unit,
    onToggleVoice: () -> Unit,
    onStop: () -> Unit,
    onConfirm: (Boolean) -> Unit,
    onCollapse: () -> Unit,
    onOpenApp: () -> Unit,
    onClose: () -> Unit,
) {
    val semantic = LocalSemanticColors.current
    var input by remember { mutableStateOf("") }

    Surface(
        modifier = Modifier
            .widthIn(min = 312.dp, max = 360.dp)
            .padding(8.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        shadowElevation = 18.dp,
        tonalElevation = 8.dp,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OvertakeSkyEmblem(size = 30.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Overtake AI",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Screen: $activeScreenLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.accentCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onOpenApp) {
                    Icon(Icons.Rounded.OpenInFull, contentDescription = "Open full app", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCollapse) {
                    Icon(Icons.Rounded.UnfoldLess, contentDescription = stringResource(R.string.cd_collapse_overlay), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close_overlay), modifier = Modifier.size(20.dp))
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            val modelLabel = when (runtimeState) {
                is RuntimeState.Ready -> "Qwen Ready"
                is RuntimeState.Generating -> "${String.format("%.1f", runtimeState.tokensPerSecond)} tok/s"
                is RuntimeState.Loading -> "Loading…"
                is RuntimeState.Error -> "Model Error"
                RuntimeState.Unloaded -> "No Model"
            }
            val modelColor = when (runtimeState) {
                is RuntimeState.Ready, is RuntimeState.Generating -> semantic.success
                is RuntimeState.Loading -> semantic.warning
                is RuntimeState.Error -> semantic.danger
                RuntimeState.Unloaded -> MaterialTheme.colorScheme.outline
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPill(
                    label = modelLabel,
                    dotColor = modelColor,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                if (isTaskActive) {
                    StatusPill(
                        label = taskPhaseLabel,
                        dotColor = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            if (isTaskActive || taskDetail.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = taskDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isTaskActive) {
                    Spacer(modifier = Modifier.height(6.dp))
                    ExpressiveWaveProgress(progress = stepProgress, modifier = Modifier.fillMaxWidth())
                }
            }

            if (pendingCategory != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = semantic.warningContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(pendingCategory, style = MaterialTheme.typography.labelLarge, color = semantic.warning)
                        }
                        if (!pendingReason.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(pendingReason, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onConfirm(false) }, modifier = Modifier.weight(1f)) {
                                Text("Deny")
                            }
                            Button(
                                onClick = { onConfirm(true) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = semantic.warning, contentColor = Color.Black),
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Approve")
                            }
                        }
                    }
                }
            } else if (lastAssistantMessage.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = lastAssistantMessage,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = if (isListening && transcript.isNotBlank()) transcript else input,
                onValueChange = { input = it },
                placeholder = { Text(if (isListening) "Listening…" else "Ask Overtake AI…") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = onToggleVoice,
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isListening) semantic.danger else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (isListening) Color.White else MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = stringResource(R.string.cd_voice_input),
                    )
                }
                if (isTaskActive) {
                    EmergencyStopButton(
                        onStop = onStop,
                        label = "Stop Task",
                        modifier = Modifier.weight(1f),
                        testTag = "overlay_panel_stop_button",
                    )
                } else {
                    Button(
                        onClick = {
                            if (input.isNotBlank()) {
                                onRun(input)
                                input = ""
                            }
                        },
                        enabled = input.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Run")
                    }
                }
            }
        }
    }
}
