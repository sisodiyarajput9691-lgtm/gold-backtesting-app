package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
 * reduced-motion tuning (for Android 15 / Vivo T2x 5G), and AI analyzer settings.
 * Works completely offline without any login or cloud dependency.
 */
data class AppPreferences(
    val darkThemeEnabled: Boolean = true,
    val preferredSortOption: TradeSortOption = TradeSortOption.NEWEST,
    val aiStrictNoGuessingMode: Boolean = true,
    val aiAutoDuplicateCheck: Boolean = true,
    val reducedMotionEnabled: Boolean = false,
    val lastSelectedStrategyName: String = "Trader Casa",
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

    companion object {
        private val KEY_DARK_THEME = booleanPreferencesKey("dark_theme_enabled")
        private val KEY_SORT_OPTION = stringPreferencesKey("trade_sort_option")
        private val KEY_AI_STRICT_MODE = booleanPreferencesKey("ai_strict_no_guessing")
        private val KEY_AI_DUP_CHECK = booleanPreferencesKey("ai_auto_duplicate_check")
        private val KEY_REDUCED_MOTION = booleanPreferencesKey("reduced_motion_enabled")
        private val KEY_LAST_STRATEGY = stringPreferencesKey("last_selected_strategy")
    }
}
