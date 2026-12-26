package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "overtake_prefs")

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class ExecutionMode { PLAN_PREVIEW, STEP_BY_STEP, ASK_ONLY }

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val activeModelId: String = "",
    val ttsEnabled: Boolean = true,
    val autoReadScreen: Boolean = true,
    val autoBubbleOnExit: Boolean = true,
    val contextSize: Int = 2048,
    val threadCount: Int = 4,
    val maxAgentSteps: Int = 6,
    val executionMode: ExecutionMode = ExecutionMode.PLAN_PREVIEW,
    val confirmMessaging: Boolean = true,
    val confirmPayments: Boolean = true,
    val confirmDeletes: Boolean = true,
    val confirmInstalls: Boolean = true,
    val confirmSettings: Boolean = true,
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val AUTO_READ_SCREEN = booleanPreferencesKey("auto_read_screen")
        val AUTO_BUBBLE_ON_EXIT = booleanPreferencesKey("auto_bubble_on_exit")
        val CONTEXT_SIZE = intPreferencesKey("context_size")
        val THREAD_COUNT = intPreferencesKey("thread_count")
        val MAX_AGENT_STEPS = intPreferencesKey("max_agent_steps")
        val EXECUTION_MODE = stringPreferencesKey("execution_mode")
        val CONFIRM_MESSAGING = booleanPreferencesKey("confirm_messaging")
        val CONFIRM_PAYMENTS = booleanPreferencesKey("confirm_payments")
        val CONFIRM_DELETES = booleanPreferencesKey("confirm_deletes")
        val CONFIRM_INSTALLS = booleanPreferencesKey("confirm_installs")
        val CONFIRM_SETTINGS = booleanPreferencesKey("confirm_settings")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            activeModelId = prefs[Keys.ACTIVE_MODEL_ID] ?: "",
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            autoReadScreen = prefs[Keys.AUTO_READ_SCREEN] ?: true,
            autoBubbleOnExit = prefs[Keys.AUTO_BUBBLE_ON_EXIT] ?: true,
            contextSize = prefs[Keys.CONTEXT_SIZE] ?: 2048,
            threadCount = prefs[Keys.THREAD_COUNT] ?: 4,
            maxAgentSteps = prefs[Keys.MAX_AGENT_STEPS] ?: 6,
            executionMode = runCatching {
                ExecutionMode.valueOf(prefs[Keys.EXECUTION_MODE] ?: ExecutionMode.PLAN_PREVIEW.name)
            }.getOrDefault(ExecutionMode.PLAN_PREVIEW),
            confirmMessaging = prefs[Keys.CONFIRM_MESSAGING] ?: true,
            confirmPayments = prefs[Keys.CONFIRM_PAYMENTS] ?: true,
            confirmDeletes = prefs[Keys.CONFIRM_DELETES] ?: true,
            confirmInstalls = prefs[Keys.CONFIRM_INSTALLS] ?: true,
            confirmSettings = prefs[Keys.CONFIRM_SETTINGS] ?: true,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setActiveModelId(modelId: String) {
        context.dataStore.edit { it[Keys.ACTIVE_MODEL_ID] = modelId }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setAutoReadScreen(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_READ_SCREEN] = enabled }
    }

    suspend fun setAutoBubbleOnExit(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BUBBLE_ON_EXIT] = enabled }
    }

    suspend fun setContextSize(size: Int) {
        context.dataStore.edit { it[Keys.CONTEXT_SIZE] = size.coerceIn(512, 4096) }
    }

    suspend fun setThreadCount(count: Int) {
        context.dataStore.edit { it[Keys.THREAD_COUNT] = count.coerceIn(1, 8) }
    }

    suspend fun setMaxAgentSteps(steps: Int) {
        context.dataStore.edit { it[Keys.MAX_AGENT_STEPS] = steps.coerceIn(1, 12) }
    }

    suspend fun setExecutionMode(mode: ExecutionMode) {
        context.dataStore.edit { it[Keys.EXECUTION_MODE] = mode.name }
    }

    suspend fun updateSafetyToggle(key: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            when (key) {
                "messaging" -> prefs[Keys.CONFIRM_MESSAGING] = enabled
                "payments" -> prefs[Keys.CONFIRM_PAYMENTS] = enabled
                "deletes" -> prefs[Keys.CONFIRM_DELETES] = enabled
                "installs" -> prefs[Keys.CONFIRM_INSTALLS] = enabled
                "settings" -> prefs[Keys.CONFIRM_SETTINGS] = enabled
            }
        }
    }
}
