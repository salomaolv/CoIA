package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.coiaDataStore: DataStore<Preferences> by preferencesDataStore(name = "coia_preferences")

enum class ThemeMode(val labelPt: String) {
    SYSTEM("Seguir sistema"),
    DARK("Modo escuro"),
    LIGHT("Modo claro")
}

enum class BtConnectionPreference(val labelPt: String) {
    AUTO("Automático (Classic + BLE)"),
    CLASSIC("Bluetooth Classic (SPP/ELM327)"),
    BLE("Bluetooth Low Energy (BLE)")
}

enum class PlanTier(
    val labelPt: String,
    val dailyCopilotLimit: Int,
    val dailyTokenBudget: Int,
    val maxOutputTokens: Int,
    val maxHistoryTurns: Int,
    val allowWebGrounding: Boolean,
    val minCooldownMs: Long,
    val maxRequestsPerMinute: Int
) {
    FREE(
        labelPt = "Plano Gratuito (MVP)",
        dailyCopilotLimit = 25,
        dailyTokenBudget = 35_000,
        maxOutputTokens = 650,
        maxHistoryTurns = 6,
        allowWebGrounding = true,
        minCooldownMs = 1_500L,
        maxRequestsPerMinute = 6
    ),
    PRO_PREVIEW(
        labelPt = "CoIA Plus (Estrutura Futura)",
        dailyCopilotLimit = 150,
        dailyTokenBudget = 250_000,
        maxOutputTokens = 1_200,
        maxHistoryTurns = 10,
        allowWebGrounding = true,
        minCooldownMs = 800L,
        maxRequestsPerMinute = 15
    )
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val isAdvancedMode: Boolean = false,
    val btPreference: BtConnectionPreference = BtConnectionPreference.AUTO,
    val activeVehicleId: Long = 0L,
    val shareTelemetryWithAi: Boolean = true,
    val saveTripHistory: Boolean = true,
    val cloudSyncOptIn: Boolean = false,
    val planTier: PlanTier = PlanTier.FREE,
    val dailyAiCallsUsed: Int = 0,
    val dailyAiCallsDate: String = "",
    val dailyInputTokens: Int = 0,
    val dailyOutputTokens: Int = 0,
    val dailyThoughtTokens: Int = 0,
    val lastAiRequestMs: Long = 0L,
    val minuteWindowStartMs: Long = 0L,
    val minuteWindowCount: Int = 0,
    val lastUpdateCheckMs: Long = 0L,
    val dismissedUpdateVersionCode: Int = 0,
    val dismissedUpdateAtMs: Long = 0L
) {
    val dailyTotalTokens: Int
        get() = dailyInputTokens + dailyOutputTokens + dailyThoughtTokens
}

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ADVANCED_MODE = booleanPreferencesKey("advanced_mode")
        val BT_PREFERENCE = stringPreferencesKey("bt_preference")
        val ACTIVE_VEHICLE_ID = longPreferencesKey("active_vehicle_id")
        val SHARE_TELEMETRY_AI = booleanPreferencesKey("share_telemetry_ai")
        val SAVE_TRIP_HISTORY = booleanPreferencesKey("save_trip_history")
        val CLOUD_SYNC_OPT_IN = booleanPreferencesKey("cloud_sync_opt_in")
        val PLAN_TIER = stringPreferencesKey("plan_tier")
        val DAILY_AI_CALLS_USED = intPreferencesKey("daily_ai_calls_used")
        val DAILY_AI_CALLS_DATE = stringPreferencesKey("daily_ai_calls_date")
        val DAILY_INPUT_TOKENS = intPreferencesKey("daily_input_tokens")
        val DAILY_OUTPUT_TOKENS = intPreferencesKey("daily_output_tokens")
        val DAILY_THOUGHT_TOKENS = intPreferencesKey("daily_thought_tokens")
        val LAST_AI_REQUEST_MS = longPreferencesKey("last_ai_request_ms")
        val MINUTE_WINDOW_START_MS = longPreferencesKey("minute_window_start_ms")
        val MINUTE_WINDOW_COUNT = intPreferencesKey("minute_window_count")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val DISMISSED_UPDATE_VERSION_CODE = intPreferencesKey("dismissed_update_version_code")
        val DISMISSED_UPDATE_AT_MS = longPreferencesKey("dismissed_update_at_ms")
    }

    val preferencesFlow: Flow<UserPreferences> = context.coiaDataStore.data.map { prefs ->
        val today = currentDayKey()
        val storedDate = prefs[Keys.DAILY_AI_CALLS_DATE].orEmpty()
        val isSameDay = storedDate == today

        UserPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            isAdvancedMode = prefs[Keys.ADVANCED_MODE] ?: false,
            btPreference = prefs[Keys.BT_PREFERENCE]?.let {
                runCatching { BtConnectionPreference.valueOf(it) }.getOrNull()
            } ?: BtConnectionPreference.AUTO,
            activeVehicleId = prefs[Keys.ACTIVE_VEHICLE_ID] ?: 0L,
            shareTelemetryWithAi = prefs[Keys.SHARE_TELEMETRY_AI] ?: true,
            saveTripHistory = prefs[Keys.SAVE_TRIP_HISTORY] ?: true,
            cloudSyncOptIn = prefs[Keys.CLOUD_SYNC_OPT_IN] ?: false,
            planTier = prefs[Keys.PLAN_TIER]?.let { runCatching { PlanTier.valueOf(it) }.getOrNull() }
                ?: PlanTier.FREE,
            dailyAiCallsUsed = if (isSameDay) prefs[Keys.DAILY_AI_CALLS_USED] ?: 0 else 0,
            dailyAiCallsDate = today,
            dailyInputTokens = if (isSameDay) prefs[Keys.DAILY_INPUT_TOKENS] ?: 0 else 0,
            dailyOutputTokens = if (isSameDay) prefs[Keys.DAILY_OUTPUT_TOKENS] ?: 0 else 0,
            dailyThoughtTokens = if (isSameDay) prefs[Keys.DAILY_THOUGHT_TOKENS] ?: 0 else 0,
            lastAiRequestMs = prefs[Keys.LAST_AI_REQUEST_MS] ?: 0L,
            minuteWindowStartMs = prefs[Keys.MINUTE_WINDOW_START_MS] ?: 0L,
            minuteWindowCount = prefs[Keys.MINUTE_WINDOW_COUNT] ?: 0,
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            dismissedUpdateVersionCode = prefs[Keys.DISMISSED_UPDATE_VERSION_CODE] ?: 0,
            dismissedUpdateAtMs = prefs[Keys.DISMISSED_UPDATE_AT_MS] ?: 0L
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.coiaDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAdvancedMode(enabled: Boolean) {
        context.coiaDataStore.edit { it[Keys.ADVANCED_MODE] = enabled }
    }

    suspend fun setBtPreference(preference: BtConnectionPreference) {
        context.coiaDataStore.edit { it[Keys.BT_PREFERENCE] = preference.name }
    }

    suspend fun setActiveVehicleId(vehicleId: Long) {
        context.coiaDataStore.edit { it[Keys.ACTIVE_VEHICLE_ID] = vehicleId }
    }

    suspend fun setShareTelemetryWithAi(enabled: Boolean) {
        context.coiaDataStore.edit { it[Keys.SHARE_TELEMETRY_AI] = enabled }
    }

    suspend fun setSaveTripHistory(enabled: Boolean) {
        context.coiaDataStore.edit { it[Keys.SAVE_TRIP_HISTORY] = enabled }
    }

    suspend fun setCloudSyncOptIn(enabled: Boolean) {
        context.coiaDataStore.edit { it[Keys.CLOUD_SYNC_OPT_IN] = enabled }
    }

    suspend fun recordAiUsage(
        inputTokens: Int,
        outputTokens: Int,
        thoughtTokens: Int,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val today = currentDayKey()
        context.coiaDataStore.edit { prefs ->
            val currentDate = prefs[Keys.DAILY_AI_CALLS_DATE].orEmpty()
            val isSameDay = currentDate == today
            val calls = if (isSameDay) (prefs[Keys.DAILY_AI_CALLS_USED] ?: 0) else 0
            val inTok = if (isSameDay) (prefs[Keys.DAILY_INPUT_TOKENS] ?: 0) else 0
            val outTok = if (isSameDay) (prefs[Keys.DAILY_OUTPUT_TOKENS] ?: 0) else 0
            val thTok = if (isSameDay) (prefs[Keys.DAILY_THOUGHT_TOKENS] ?: 0) else 0

            val windowStart = prefs[Keys.MINUTE_WINDOW_START_MS] ?: 0L
            val inSameMinute = (nowMs - windowStart) < 60_000L
            val minuteCount = if (inSameMinute) (prefs[Keys.MINUTE_WINDOW_COUNT] ?: 0) + 1 else 1

            prefs[Keys.DAILY_AI_CALLS_DATE] = today
            prefs[Keys.DAILY_AI_CALLS_USED] = calls + 1
            prefs[Keys.DAILY_INPUT_TOKENS] = inTok + inputTokens.coerceAtLeast(0)
            prefs[Keys.DAILY_OUTPUT_TOKENS] = outTok + outputTokens.coerceAtLeast(0)
            prefs[Keys.DAILY_THOUGHT_TOKENS] = thTok + thoughtTokens.coerceAtLeast(0)
            prefs[Keys.LAST_AI_REQUEST_MS] = nowMs
            prefs[Keys.MINUTE_WINDOW_START_MS] = if (inSameMinute) windowStart else nowMs
            prefs[Keys.MINUTE_WINDOW_COUNT] = minuteCount
        }
    }

    suspend fun recordUpdateCheck(nowMs: Long = System.currentTimeMillis()) {
        context.coiaDataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = nowMs }
    }

    suspend fun dismissFlexibleUpdate(
        versionCode: Int,
        nowMs: Long = System.currentTimeMillis()
    ) {
        context.coiaDataStore.edit { prefs ->
            prefs[Keys.DISMISSED_UPDATE_VERSION_CODE] = versionCode
            prefs[Keys.DISMISSED_UPDATE_AT_MS] = nowMs
        }
    }

    private fun currentDayKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
}
