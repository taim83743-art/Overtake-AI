package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.prefs.ThemeMode
import com.example.ui.MainViewModel
import com.example.ui.screens.AgentChatScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ModelManagerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.OvertakeExpressiveTheme

private const val ROUTE_DASHBOARD = "dashboard"
private const val ROUTE_AGENT = "agent"
private const val ROUTE_MODELS = "models"
private const val ROUTE_SETTINGS = "settings"

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val destinations = listOf(
    NavDestination(ROUTE_DASHBOARD, "Home", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    NavDestination(ROUTE_AGENT, "Agent", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_agent"),
    NavDestination(ROUTE_MODELS, "Models", Icons.Rounded.CloudDownload, Icons.Outlined.CloudDownload, "nav_models"),
    NavDestination(ROUTE_SETTINGS, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings"),
)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            OvertakeExpressiveTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
            ) {
                OvertakeRootScaffold(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun OvertakeRootScaffold(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val hardware by viewModel.hardware.collectAsStateWithLifecycle()
    val systemStatus by viewModel.systemStatus.collectAsStateWithLifecycle()
    val runtimeState by viewModel.runtimeState.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val progressMap by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val recentLogs by viewModel.recentLogs.collectAsStateWithLifecycle()
    val taskState by viewModel.taskState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val latestScreen by viewModel.latestScreen.collectAsStateWithLifecycle()
    val screenSheetOpen by viewModel.screenSheetOpen.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val accessibilityConnected by viewModel.accessibilityConnected.collectAsStateWithLifecycle()

    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var notificationsGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsGranted = granted
    }
    val importGgufLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importLocalGguf(uri)
    }

    DisposableEffect(lifecycleOwner, settings.autoBubbleOnExit) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDiagnostics()
                micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationsGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                }
            } else if (event == Lifecycle.Event.ON_STOP) {
                val activity = context as? ComponentActivity
                val changingConfig = activity?.isChangingConfigurations == true
                if (!changingConfig && settings.autoBubbleOnExit && Settings.canDrawOverlays(context)) {
                    viewModel.startOverlayIfPermitted()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(accessibilityConnected) {
        viewModel.refreshDiagnostics()
    }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    val openOverlaySettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        Unit
    }

    val openAccessibilitySettings: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        Unit
    }

    val popOutToBubble: () -> Unit = {
        if (Settings.canDrawOverlays(context)) {
            if (viewModel.startOverlayIfPermitted()) {
                (context as? ComponentActivity)?.moveTaskToBack(true)
            }
        } else {
            openOverlaySettings()
        }
    }

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DASHBOARD,
                    ) {
                        composable(ROUTE_DASHBOARD) {
                            DashboardScreen(
                                hardware = hardware,
                                systemStatus = systemStatus,
                                runtimeState = runtimeState,
                                installedModels = models.filter { it.status == "INSTALLED" },
                                recentTasks = tasks,
                                micGranted = micGranted,
                                notificationsGranted = notificationsGranted,
                                onOpenModels = { navigateTo(ROUTE_MODELS) },
                                onOpenAgent = { navigateTo(ROUTE_AGENT) },
                                onToggleOverlay = {
                                    if (systemStatus.overlayRunning) {
                                        viewModel.toggleOverlay()
                                    } else {
                                        popOutToBubble()
                                    }
                                },
                                onOpenOverlaySettings = openOverlaySettings,
                                onOpenAccessibilitySettings = openAccessibilitySettings,
                                onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onInspectScreen = {
                                    viewModel.inspectCurrentScreen()
                                    navigateTo(ROUTE_AGENT)
                                },
                            )
                        }

                        composable(ROUTE_AGENT) {
                            AgentChatScreen(
                                messages = messages,
                                taskState = taskState,
                                runtimeState = runtimeState,
                                voiceState = voiceState,
                                executionMode = settings.executionMode,
                                ttsEnabled = settings.ttsEnabled,
                                screenContext = latestScreen,
                                screenSheetOpen = screenSheetOpen,
                                micGranted = micGranted,
                                onSubmitInstruction = viewModel::submitInstruction,
                                onStopTask = viewModel::stopActiveTask,
                                onRespondConfirmation = viewModel::respondConfirmation,
                                onToggleVoice = viewModel::toggleVoiceInput,
                                onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                onToggleTts = { viewModel.setTtsEnabled(!settings.ttsEnabled) },
                                onStopSpeaking = viewModel::stopSpeaking,
                                onChangeExecutionMode = viewModel::setExecutionMode,
                                onInspectScreen = viewModel::inspectCurrentScreen,
                                onCloseScreenSheet = viewModel::closeScreenSheet,
                                onClearChat = viewModel::clearConversation,
                                onOpenModels = { navigateTo(ROUTE_MODELS) },
                                onPopOutBubble = popOutToBubble,
                            )
                        }

                        composable(ROUTE_MODELS) {
                            ModelManagerScreen(
                                hardware = hardware,
                                models = models,
                                progressMap = progressMap,
                                runtimeState = runtimeState,
                                onDownloadOrResume = viewModel::startOrResumeDownloadById,
                                onPause = viewModel::pauseDownload,
                                onCancel = viewModel::cancelDownload,
                                onVerify = viewModel::verifyModel,
                                onLoad = viewModel::loadModel,
                                onUnload = viewModel::unloadModel,
                                onDelete = viewModel::deleteModel,
                                onImportLocalGguf = {
                                    runCatching { importGgufLauncher.launch(arrayOf("*/*")) }
                                },
                            )
                        }

                        composable(ROUTE_SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                hardware = hardware,
                                recentLogs = recentLogs,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetDynamicColor = viewModel::setDynamicColor,
                                onSetTtsEnabled = viewModel::setTtsEnabled,
                                onSetAutoReadScreen = viewModel::setAutoReadScreen,
                                onSetAutoBubbleOnExit = viewModel::setAutoBubbleOnExit,
                                onSetContextSize = viewModel::setContextSize,
                                onSetThreadCount = viewModel::setThreadCount,
                                onSetMaxSteps = viewModel::setMaxAgentSteps,
                                onSetExecutionMode = viewModel::setExecutionMode,
                                onSetSafetyToggle = viewModel::setSafetyToggle,
                                onClearAllHistory = viewModel::clearAllHistory,
                            )
                        }
                    }
                }
            }
        }
    }
}
