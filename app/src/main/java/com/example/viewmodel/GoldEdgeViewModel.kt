package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.data.GoldEdgeRepository
import com.example.model.DateRangeFilter
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.TimeBucketMode
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class GoldEdgeDestination(val label: String, val shortLabel: String) {
    DASHBOARD("Dashboard", "Dash"),
    ADD_TRADE("Add Trade", "Add"),
    TRADE_HISTORY("Trade History", "History"),
    ANALYTICS("Analytics", "Stats"),
    TIME_ANALYSIS("Time Analysis", "Time"),
    DAY_ANALYSIS("Day Analysis", "Days"),
    SESSION_ANALYSIS("Session Analysis", "Sessions"),
    STREAK_ANALYSIS("Streak Analysis", "Streaks"),
    DRAWDOWN_ANALYSIS("Drawdown Analysis", "Drawdown"),
    TRADING_CALENDAR("Trading Calendar", "Calendar"),
    EQUITY_CURVE("Equity Curve", "Equity"),
    STRATEGY_MANAGEMENT("Strategy Management", "Strategies"),
    IMPORT_EXPORT("Import / Export", "CSV / JSON"),
    SETTINGS("Settings", "Settings"),
}

data class GoldEdgeUiBundle(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val demoModeActive: Boolean = false,
    val allTrades: List<Trade> = emptyList(),
    val strategies: List<Strategy> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val filter: AnalyticsEngine.FilterCriteria = AnalyticsEngine.FilterCriteria(),
    val timeBucketModeOverride: TimeBucketMode? = null,
    val customIntervalOverride: Int? = null,
    val analytics: AnalyticsEngine.FullAnalyticsSnapshot = AnalyticsEngine.computeFullAnalytics(
        emptyList(),
        UserSettings(),
    ),
    val strategyPerformances: List<AnalyticsEngine.StrategyPerformance> = emptyList(),
)

class GoldEdgeViewModel(
    private val repository: GoldEdgeRepository,
    val currentUserId: String,
) : ViewModel() {

    private val _filter = MutableStateFlow(AnalyticsEngine.FilterCriteria())
    val filter: StateFlow<AnalyticsEngine.FilterCriteria> = _filter.asStateFlow()

    private val _demoMode = MutableStateFlow(false)
    val demoMode: StateFlow<Boolean> = _demoMode.asStateFlow()

    private val _timeBucketOverride = MutableStateFlow<TimeBucketMode?>(null)
    private val _customIntervalOverride = MutableStateFlow<Int?>(null)

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _editingTrade = MutableStateFlow<Trade?>(null)
    val editingTrade: StateFlow<Trade?> = _editingTrade.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    // Real-time Firestore flows with strict two-tier CancellationException / Firestore error unwrapping
    private val tradesStream: StateFlow<UiState<List<Trade>>> = repository.observeTrades(currentUserId)
        .map<List<Trade>, UiState<List<Trade>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing trades", root)
            emit(UiState.Error(root.message ?: "Failed to load trades from Firestore"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val strategiesStream: StateFlow<UiState<List<Strategy>>> = repository.observeStrategies(currentUserId)
        .map<List<Strategy>, UiState<List<Strategy>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing strategies", root)
            emit(UiState.Error(root.message ?: "Failed to load strategies"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val settingsStream: StateFlow<UiState<UserSettings>> = repository.observeSettings(currentUserId)
        .map<UserSettings, UiState<UserSettings>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing settings", root)
            emit(UiState.Error(root.message ?: "Failed to load settings"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    // Combined authoritative UI state powered by centralized AnalyticsEngine
    val uiBundle: StateFlow<GoldEdgeUiBundle> = combine(
        tradesStream,
        strategiesStream,
        settingsStream,
        combine(_filter, _demoMode, _timeBucketOverride, _customIntervalOverride) { f, d, tbm, ci ->
            FilterAndMode(f, d, tbm, ci)
        },
    ) { tradesState, strategiesState, settingsState, fm ->
        val isLoading = !fm.demoMode && (tradesState is UiState.Loading || settingsState is UiState.Loading)
        val err = when {
            fm.demoMode -> null
            tradesState is UiState.Error -> tradesState.message
            strategiesState is UiState.Error -> strategiesState.message
            settingsState is UiState.Error -> settingsState.message
            else -> null
        }
        val settings = (settingsState as? UiState.Success)?.data ?: UserSettings(userId = currentUserId)
        val realTrades = (tradesState as? UiState.Success)?.data.orEmpty()
        val realStrategies = (strategiesState as? UiState.Success)?.data.orEmpty()

        // Strictly isolate Demo Mode trades from real user trades — never mix them!
        val activeTrades = if (fm.demoMode) DemoSampleData.buildDemoTrades() else realTrades
        val activeStrategies = if (fm.demoMode) DemoSampleData.buildDemoStrategies() else realStrategies

        val filtered = AnalyticsEngine.filterTrades(activeTrades, fm.filter)
        val snapshot = AnalyticsEngine.computeFullAnalytics(
            trades = filtered,
            settings = settings,
            overrideBucketMode = fm.timeBucketOverride,
            overrideCustomIntervalMinutes = fm.customIntervalOverride,
        )
        val stratPerfs = AnalyticsEngine.computeStrategyPerformances(activeStrategies, activeTrades, settings)

        GoldEdgeUiBundle(
            isLoading = isLoading,
            errorMessage = err,
            demoModeActive = fm.demoMode,
            allTrades = activeTrades,
            strategies = activeStrategies,
            settings = settings,
            filter = fm.filter,
            timeBucketModeOverride = fm.timeBucketOverride,
            customIntervalOverride = fm.customIntervalOverride,
            analytics = snapshot,
            strategyPerformances = stratPerfs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), GoldEdgeUiBundle())

    private data class FilterAndMode(
        val filter: AnalyticsEngine.FilterCriteria,
        val demoMode: Boolean,
        val timeBucketOverride: TimeBucketMode?,
        val customIntervalOverride: Int?,
    )

    // --- Filters & View Controls ---

    fun setDateRange(range: DateRangeFilter, customStart: String = "", customEnd: String = "") {
        _filter.value = _filter.value.copy(
            dateRange = range,
            customStartDateIst = customStart,
            customEndDateIst = customEnd,
        )
    }

    fun setStrategyFilter(strategyName: String?) {
        _filter.value = _filter.value.copy(strategyName = strategyName)
    }

    fun setDirectionFilter(direction: TradeDirection?) {
        _filter.value = _filter.value.copy(direction = direction)
    }

    fun setSessionFilter(sessionCode: String?) {
        _filter.value = _filter.value.copy(sessionFilter = sessionCode)
    }

    fun setStatusFilter(status: TradeStatus?) {
        _filter.value = _filter.value.copy(statusFilter = status)
    }

    fun setSearchQuery(query: String) {
        _filter.value = _filter.value.copy(searchQuery = query)
    }

    fun resetFilters() {
        _filter.value = AnalyticsEngine.FilterCriteria()
    }

    fun setTimeBucketMode(mode: TimeBucketMode, customMinutes: Int? = null) {
        _timeBucketOverride.value = mode
        if (customMinutes != null) {
            _customIntervalOverride.value = customMinutes.coerceIn(15, 240)
        }
    }

    fun setDemoMode(enabled: Boolean) {
        _demoMode.value = enabled
        showMessage(
            if (enabled) "Demo Preview enabled (isolated sample XAUUSD data — your real journal is untouched)"
            else "Returned to your Real Backtesting Journal"
        )
    }

    fun startEditingTrade(trade: Trade?) {
        _editingTrade.value = trade
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun generateNextTradeCode(): String {
        val count = uiBundle.value.allTrades.size + 1
        return String.format(Locale.US, "GE-%04d", count)
    }

    // --- Real Firestore Mutations ---

    fun saveTrade(trade: Trade, isEdit: Boolean, onSuccess: () -> Unit = {}) {
        if (_demoMode.value) {
            showMessage("Disable Demo Mode in Settings or the top banner to save real trades.")
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (isEdit && trade.id.isNotBlank()) {
                repository.updateTrade(trade.id, trade).map { trade.id }
            } else {
                repository.addTrade(trade)
            }
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    _editingTrade.value = null
                    showMessage(if (isEdit) "Trade ${trade.tradeCode} updated" else "Trade ${trade.tradeCode} saved")
                    onSuccess()
                },
                onFailure = { e ->
                    showMessage("Save failed: ${e.localizedMessage ?: "Unknown error"}")
                },
            )
        }
    }

    fun deleteTrade(trade: Trade) {
        if (_demoMode.value) {
            showMessage("Demo trades are read-only preview samples.")
            return
        }
        viewModelScope.launch {
            val result = repository.deleteTrade(trade.id)
            result.fold(
                onSuccess = { showMessage("Deleted ${trade.tradeCode}") },
                onFailure = { e -> showMessage("Delete failed: ${e.localizedMessage ?: "Unknown error"}") },
            )
        }
    }

    fun importTrades(trades: List<Trade>, onComplete: (Int) -> Unit = {}) {
        if (_demoMode.value) {
            showMessage("Disable Demo Mode before importing trades into your real journal.")
            return
        }
        if (trades.isEmpty()) {
            showMessage("No new non-duplicate trades to import.")
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.batchImportTrades(trades)
            _isSaving.value = false
            result.fold(
                onSuccess = { count ->
                    showMessage("Imported $count trade(s) into Cloud Firestore")
                    onComplete(count)
                },
                onFailure = { e ->
                    showMessage("Import failed: ${e.localizedMessage ?: "Unknown error"}")
                },
            )
        }
    }

    fun saveStrategy(strategy: Strategy, onSuccess: () -> Unit = {}) {
        if (_demoMode.value) {
            showMessage("Disable Demo Mode to create or edit strategies.")
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (strategy.id.isNotBlank() && !strategy.id.startsWith("implicit_")) {
                repository.updateStrategy(strategy.id, strategy).map { strategy.id }
            } else {
                repository.addStrategy(strategy)
            }
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    showMessage("Strategy '${strategy.name}' saved")
                    onSuccess()
                },
                onFailure = { e ->
                    showMessage("Strategy save failed: ${e.localizedMessage ?: "Unknown error"}")
                },
            )
        }
    }

    fun deleteStrategy(strategy: Strategy) {
        if (_demoMode.value || strategy.id.isBlank() || strategy.id.startsWith("implicit_")) return
        viewModelScope.launch {
            val result = repository.deleteStrategy(strategy.id)
            result.fold(
                onSuccess = { showMessage("Strategy '${strategy.name}' removed") },
                onFailure = { e -> showMessage("Delete failed: ${e.localizedMessage ?: "Unknown error"}") },
            )
        }
    }

    fun saveSettings(settings: UserSettings, showToast: Boolean = true) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.saveSettings(settings)
            _isSaving.value = false
            result.fold(
                onSuccess = { if (showToast) showMessage("Settings saved") },
                onFailure = { e -> showMessage("Settings save failed: ${e.localizedMessage ?: "Unknown error"}") },
            )
        }
    }

    fun restoreFullBackup(
        newTrades: List<Trade>,
        strategies: List<Strategy>,
        settings: UserSettings?,
    ) {
        if (_demoMode.value) {
            showMessage("Disable Demo Mode before restoring a backup.")
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            var addedTrades = 0
            var addedStrats = 0
            if (settings != null) {
                repository.saveSettings(settings)
            }
            val existingStratNames = uiBundle.value.strategies.map { it.name.lowercase(Locale.US) }.toSet()
            strategies.forEach { s ->
                if (s.name.lowercase(Locale.US) !in existingStratNames) {
                    repository.addStrategy(s).onSuccess { addedStrats++ }
                }
            }
            if (newTrades.isNotEmpty()) {
                repository.batchImportTrades(newTrades).onSuccess { addedTrades = it }
            }
            _isSaving.value = false
            showMessage("Backup restored: $addedTrades trades, $addedStrats strategies")
        }
    }

    private companion object {
        const val TAG = "GoldEdgeVM"
    }
}

/**
 * Isolated opt-in Demo Mode dataset — never stored in Firestore and never mixed with real trades.
 */
object DemoSampleData {
    fun buildDemoStrategies(): List<Strategy> = listOf(
        Strategy(
            id = "demo_s1",
            name = "London Liquidity Sweep",
            description = "Fades Asian high/low sweeps during London open (12:30–16:00 IST).",
            setupRules = "1. Mark Asia H/L\n2. Wait for sweep + M5 displacement\n3. Enter FVG retest",
            riskParameters = "1% fixed risk, minimum 2.0R target",
            defaultRiskPercent = 1.0,
            defaultPlannedRR = 2.5,
        ),
        Strategy(
            id = "demo_s2",
            name = "NY Killzone Momentum",
            description = "Continuation entries during London–NY overlap (17:30–21:00 IST).",
            setupRules = "1. H1 trend alignment\n2. NY open pullback to VWAP/OB\n3. Trail stop after 1.5R",
            riskParameters = "0.75% risk per trade, 2.0R–3.0R target",
            defaultRiskPercent = 0.75,
            defaultPlannedRR = 2.0,
        ),
    )

    fun buildDemoTrades(): List<Trade> {
        data class Seed(
            val code: String,
            val stratId: String,
            val stratName: String,
            val setup: String,
            val dir: TradeDirection,
            val status: TradeStatus,
            val eDate: String,
            val eTime: String,
            val xDate: String,
            val xTime: String,
            val entry: Double,
            val exit: Double,
            val sl: Double,
            val tp: Double,
            val risk: Double,
            val pnl: Double,
            val r: Double,
            val session: SessionKey,
            val rule: Boolean,
        )

        val seeds = listOf(
            Seed("DEMO-01", "demo_s1", "London Liquidity Sweep", "Asia High Sweep", TradeDirection.SELL, TradeStatus.WIN, "2026-11-02", "13:15:00", "2026-11-02", "15:40:00", 2742.5, 2727.5, 2748.5, 2727.5, 100.0, 250.0, 2.5, SessionKey.LONDON, true),
            Seed("DEMO-02", "demo_s2", "NY Killzone Momentum", "NY Open Pullback", TradeDirection.BUY, TradeStatus.WIN, "2026-11-03", "18:10:00", "2026-11-03", "20:05:00", 2731.0, 2745.0, 2724.0, 2745.0, 100.0, 200.0, 2.0, SessionKey.NEW_YORK, true),
            Seed("DEMO-03", "demo_s1", "London Liquidity Sweep", "FVG Retest", TradeDirection.BUY, TradeStatus.LOSS, "2026-11-04", "13:45:00", "2026-11-04", "14:20:00", 2748.0, 2742.0, 2742.0, 2760.0, 100.0, -100.0, -1.0, SessionKey.LONDON, true),
            Seed("DEMO-04", "demo_s2", "NY Killzone Momentum", "Overlap Breakout", TradeDirection.BUY, TradeStatus.BREAKEVEN, "2026-11-05", "19:00:00", "2026-11-05", "20:30:00", 2736.0, 2736.0, 2729.0, 2750.0, 100.0, 0.0, 0.0, SessionKey.CUSTOM, true),
            Seed("DEMO-05", "demo_s2", "NY Killzone Momentum", "Overnight Hold", TradeDirection.BUY, TradeStatus.WIN, "2026-11-06", "22:30:00", "2026-11-07", "01:15:00", 2720.0, 2739.5, 2713.5, 2739.5, 100.0, 300.0, 3.0, SessionKey.NEW_YORK, true),
            Seed("DEMO-06", "demo_s1", "London Liquidity Sweep", "Early Asia Fakeout", TradeDirection.SELL, TradeStatus.LOSS, "2026-11-09", "08:20:00", "2026-11-09", "09:45:00", 2755.0, 2762.0, 2762.0, 2740.0, 100.0, -100.0, -1.0, SessionKey.ASIA, false),
            Seed("DEMO-07", "demo_s1", "London Liquidity Sweep", "Asia Low Sweep", TradeDirection.BUY, TradeStatus.WIN, "2026-11-10", "13:05:00", "2026-11-10", "16:10:00", 2740.0, 2756.5, 2734.5, 2756.5, 100.0, 280.0, 2.8, SessionKey.LONDON, true),
            Seed("DEMO-08", "demo_s2", "NY Killzone Momentum", "CPI Volatility", TradeDirection.SELL, TradeStatus.LOSS, "2026-11-12", "19:15:00", "2026-11-12", "19:40:00", 2760.0, 2767.0, 2767.0, 2745.0, 100.0, -100.0, -1.0, SessionKey.NEW_YORK, false),
            Seed("DEMO-09", "demo_s1", "London Liquidity Sweep", "BOS Retest", TradeDirection.BUY, TradeStatus.WIN, "2026-11-13", "14:10:00", "2026-11-13", "17:00:00", 2744.0, 2760.0, 2736.0, 2760.0, 100.0, 200.0, 2.0, SessionKey.LONDON, true),
            Seed("DEMO-10", "demo_s2", "NY Killzone Momentum", "Trend Continuation", TradeDirection.BUY, TradeStatus.WIN, "2026-11-18", "18:30:00", "2026-11-18", "21:15:00", 2762.0, 2781.0, 2754.0, 2781.0, 100.0, 240.0, 2.4, SessionKey.CUSTOM, true),
            Seed("DEMO-11", "demo_s1", "London Liquidity Sweep", "Asia High Sweep", TradeDirection.SELL, TradeStatus.WIN, "2026-12-01", "13:20:00", "2026-12-01", "15:10:00", 2790.0, 2774.0, 2798.0, 2774.0, 100.0, 200.0, 2.0, SessionKey.LONDON, true),
            Seed("DEMO-12", "demo_s2", "NY Killzone Momentum", "Late NY Fade", TradeDirection.SELL, TradeStatus.LOSS, "2026-12-04", "21:40:00", "2026-12-04", "22:55:00", 2778.0, 2785.0, 2785.0, 2764.0, 100.0, -100.0, -1.0, SessionKey.NEW_YORK, true),
        )

        return seeds.map { s ->
            val eIst = IstTimeEngine.parseIstDateTime(s.eDate, s.eTime)!!
            val xIst = IstTimeEngine.parseIstDateTime(s.xDate, s.xTime)!!
            Trade(
                id = s.code.lowercase(Locale.US),
                tradeCode = s.code,
                instrument = "XAUUSD",
                strategyId = s.stratId,
                strategyName = s.stratName,
                setupName = s.setup,
                direction = s.dir.name,
                status = s.status.name,
                entryEpochMillis = eIst.epochMillis,
                exitEpochMillis = xIst.epochMillis,
                entryDateIst = eIst.dateString,
                entryTimeIst = eIst.timeString,
                exitDateIst = xIst.dateString,
                exitTimeIst = xIst.timeString,
                holdingDurationSeconds = IstTimeEngine.calculateHoldingDurationSeconds(eIst.epochMillis, xIst.epochMillis),
                overnightTrade = IstTimeEngine.isOvernightIst(eIst.epochMillis, xIst.epochMillis),
                entryPrice = s.entry,
                exitPrice = s.exit,
                stopLoss = s.sl,
                takeProfit = s.tp,
                riskAmount = s.risk,
                riskPercent = 1.0,
                rewardAmount = s.risk * 2.0,
                actualPnl = s.pnl,
                rMultiple = s.r,
                plannedRR = 2.0,
                realizedRR = s.r,
                sessionName = s.session.code,
                entryReason = "Demo sample setup (${s.setup})",
                exitReason = if (s.status == TradeStatus.WIN) "Target hit" else if (s.status == TradeStatus.LOSS) "Stop hit" else "Moved stop to BE",
                notes = "Sample trade for Demo Mode visualization.",
                ruleFollowed = s.rule,
                tags = listOf("demo", s.session.code.lowercase(Locale.US)),
            )
        }
    }
}
