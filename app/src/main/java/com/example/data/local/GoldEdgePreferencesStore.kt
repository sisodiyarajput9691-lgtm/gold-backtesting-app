package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.TradeSortOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.goldEdgeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gold_edge_preferences"
)

/**
 * Local DataStore preference layer for lightweight app-wide UI preferences,
 * reduced-motion tuning (for Android 15 / Vivo T2x 5G), and AI analyzer/connection settings.
 * Works completely offline without any login or cloud dependency.
 */
data class AppPreferences(
    val darkThemeEnabled: Boolean = true,
    val preferredSortOption: TradeSortOption = TradeSortOption.NEWEST,
    val aiStrictNoGuessingMode: Boolean = true,
    val aiAutoDuplicateCheck: Boolean = true,
    val reducedMotionEnabled: Boolean = false,
    val lastSelectedStrategyName: String = "Trader Casa",
    val geminiConnectionEnabled: Boolean = true,
    val geminiConnected: Boolean = false,
    val geminiLastModelUsed: String = "",
    val geminiLastConnectedAtMs: Long = 0L,
    val geminiLastLatencyMs: Long = 0L,
    val geminiLastReplyPreview: String = "",
    val geminiLastError: String = "",
)

class GoldEdgePreferencesStore(private val context: Context) {

    val preferencesFlow: Flow<AppPreferences> = context.goldEdgeDataStore.data.map { prefs ->
        AppPreferences(
            darkThemeEnabled = prefs[KEY_DARK_THEME] ?: true,
            preferredSortOption = TradeSortOption.entries.firstOrNull {
                it.name == prefs[KEY_SORT_OPTION]
            } ?: TradeSortOption.NEWEST,
            aiStrictNoGuessingMode = prefs[KEY_AI_STRICT_MODE] ?: true,
            aiAutoDuplicateCheck = prefs[KEY_AI_DUP_CHECK] ?: true,
            reducedMotionEnabled = prefs[KEY_REDUCED_MOTION] ?: false,
            lastSelectedStrategyName = prefs[KEY_LAST_STRATEGY] ?: "Trader Casa",
            geminiConnectionEnabled = prefs[KEY_GEMINI_ENABLED] ?: true,
            geminiConnected = prefs[KEY_GEMINI_CONNECTED] ?: false,
            geminiLastModelUsed = prefs[KEY_GEMINI_LAST_MODEL] ?: "",
            geminiLastConnectedAtMs = prefs[KEY_GEMINI_LAST_CONNECTED_MS] ?: 0L,
            geminiLastLatencyMs = prefs[KEY_GEMINI_LAST_LATENCY_MS] ?: 0L,
            geminiLastReplyPreview = prefs[KEY_GEMINI_LAST_REPLY] ?: "",
            geminiLastError = prefs[KEY_GEMINI_LAST_ERROR] ?: "",
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.goldEdgeDataStore.edit { it[KEY_DARK_THEME] = enabled }
    }

    suspend fun setSortOption(option: TradeSortOption) {
        context.goldEdgeDataStore.edit { it[KEY_SORT_OPTION] = option.name }
    }

    suspend fun setAiStrictNoGuessingMode(enabled: Boolean) {
        context.goldEdgeDataStore.edit { it[KEY_AI_STRICT_MODE] = enabled }
    }

    suspend fun setAiAutoDuplicateCheck(enabled: Boolean) {
        context.goldEdgeDataStore.edit { it[KEY_AI_DUP_CHECK] = enabled }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.goldEdgeDataStore.edit { it[KEY_REDUCED_MOTION] = enabled }
    }

    suspend fun setLastSelectedStrategy(name: String) {
        context.goldEdgeDataStore.edit { it[KEY_LAST_STRATEGY] = name }
    }

    suspend fun saveGeminiConnected(
        modelUsed: String,
        verifiedAtMs: Long,
        latencyMs: Long,
        replyPreview: String,
    ) {
        context.goldEdgeDataStore.edit {
            it[KEY_GEMINI_ENABLED] = true
            it[KEY_GEMINI_CONNECTED] = true
            it[KEY_GEMINI_LAST_MODEL] = modelUsed
            it[KEY_GEMINI_LAST_CONNECTED_MS] = verifiedAtMs
            it[KEY_GEMINI_LAST_LATENCY_MS] = latencyMs
            it[KEY_GEMINI_LAST_REPLY] = replyPreview
            it[KEY_GEMINI_LAST_ERROR] = ""
        }
    }

    suspend fun saveGeminiConnectionError(errorMessage: String, modelAttempted: String) {
        context.goldEdgeDataStore.edit {
            it[KEY_GEMINI_CONNECTED] = false
            it[KEY_GEMINI_LAST_ERROR] = errorMessage
            if (modelAttempted.isNotBlank()) {
                it[KEY_GEMINI_LAST_MODEL] = modelAttempted
            }
        }
    }

    suspend fun disconnectGemini() {
        context.goldEdgeDataStore.edit {
            it[KEY_GEMINI_ENABLED] = false
            it[KEY_GEMINI_CONNECTED] = false
            it[KEY_GEMINI_LAST_ERROR] = ""
            it[KEY_GEMINI_LAST_REPLY] = ""
        }
    }

    companion object {
        private val KEY_DARK_THEME = booleanPreferencesKey("dark_theme_enabled")
        private val KEY_SORT_OPTION = stringPreferencesKey("trade_sort_option")
        private val KEY_AI_STRICT_MODE = booleanPreferencesKey("ai_strict_no_guessing")
        private val KEY_AI_DUP_CHECK = booleanPreferencesKey("ai_auto_duplicate_check")
        private val KEY_REDUCED_MOTION = booleanPreferencesKey("reduced_motion_enabled")
        private val KEY_LAST_STRATEGY = stringPreferencesKey("last_selected_strategy")
        private val KEY_GEMINI_ENABLED = booleanPreferencesKey("gemini_connection_enabled")
        private val KEY_GEMINI_CONNECTED = booleanPreferencesKey("gemini_connected")
        private val KEY_GEMINI_LAST_MODEL = stringPreferencesKey("gemini_last_model_used")
        private val KEY_GEMINI_LAST_CONNECTED_MS = longPreferencesKey("gemini_last_connected_at_ms")
        private val KEY_GEMINI_LAST_LATENCY_MS = longPreferencesKey("gemini_last_latency_ms")
        private val KEY_GEMINI_LAST_REPLY = stringPreferencesKey("gemini_last_reply_preview")
        private val KEY_GEMINI_LAST_ERROR = stringPreferencesKey("gemini_last_error")
    }
}
