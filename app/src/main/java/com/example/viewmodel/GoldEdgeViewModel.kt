package com.example.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAnalysisPhase
import com.example.ai.AiCoachBriefing
import com.example.ai.AiErrorCategory
import com.example.ai.AiStrategyCoachService
import com.example.ai.AppCheckDiagnostics
import com.example.ai.AppCheckStatusHolder
import com.example.ai.AppCheckTokenManager
import com.example.ai.AppCheckVerificationResult
import com.example.ai.AppCheckVerificationState
import com.example.ai.FirebaseGeminiConnectionService
import com.example.ai.GeminiConnectionProbe
import com.example.ai.GeminiConnectionResult
import com.example.ai.GeminiVisionScreenshotAnalyzer
import com.example.ai.LocalAssistedScreenshotAnalyzer
import com.example.ai.ScreenshotAnalysisResult
import com.example.ai.ScreenshotAnalyzerService
import com.example.ai.ScreenshotReviewDraft
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.analytics.TradingIntelligenceEngine
import com.example.data.CsvBackupManager
import com.example.data.GoldEdgeRepository
import com.example.data.local.AppPreferences
import com.example.data.local.GoldEdgePreferencesStore
import com.example.data.local.ScreenshotStorageManager
import com.example.model.AssetType
import com.example.model.CsvImportHistory
import com.example.model.DateRangeFilter
import com.example.model.PendingReviewTrade
import com.example.model.ScreenshotStage
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.TimeBucketMode
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeScreenshot
import com.example.model.TradeSortOption
import com.example.model.TradeStatus
import com.example.model.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class GoldEdgeDestination(val label: String, val shortLabel: String) {
    DASHBOARD("Command Center", "Home"),
    SCREENSHOT_ANALYZER("Screenshot Analyzer", "Scan"),
    SCREENSHOT_REVIEW("Review Extraction", "Review"),
    ADD_TRADE("Add Trade", "Add"),
    TRADE_HISTORY("Trade History", "Trades"),
    TRADE_DETAILS("Trade Details", "Detail"),
    AI_COACH("AI Strategy Coach", "AI Coach"),
    PERFORMANCE_HEATMAP("Performance Heatmap", "Heatmap"),
    ANALYTICS("Analytics", "Analytics"),
    MORE_HUB("More Modules", "More"),
    TIME_ANALYSIS("Time Analysis", "Time"),
    DAY_ANALYSIS("Day Analysis", "Days"),
    SESSION_ANALYSIS("Session Analysis", "Sessions"),
    STREAK_ANALYSIS("Streak Analysis", "Streaks"),
    DRAWDOWN_ANALYSIS("Drawdown Analysis", "Drawdown"),
    TRADING_CALENDAR("Trading Calendar", "Calendar"),
    EQUITY_CURVE("Equity & Drawdown", "Equity"),
    AI_AUTO_BACKTEST("AI Auto Backtesting", "Auto AI"),
    PENDING_REVIEW("Pending Review Queue", "Review Q"),
    STRATEGY_MANAGEMENT("Strategy Management", "Strategies"),
    IMPORT_EXPORT("Import / Export", "CSV / JSON"),
    SETTINGS("Settings", "Settings"),
}

data class CsvImportUiState(
    val isParsing: Boolean = false,
    val progressPercent: Float = 0f,
    val fileName: String = "",
    val rawContent: String? = null,
    val preview: CsvBackupManager.CsvImportPreview? = null,
    val error: String? = null,
)

data class GoldEdgeUiBundle(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val demoModeActive: Boolean = false,
    val allTrades: List<Trade> = emptyList(),
    val sortedFilteredTrades: List<Trade> = emptyList(),
    val sortOption: TradeSortOption = TradeSortOption.NEWEST,
    val strategies: List<Strategy> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val appPreferences: AppPreferences = AppPreferences(),
    val filter: AnalyticsEngine.FilterCriteria = AnalyticsEngine.FilterCriteria(),
    val timeBucketModeOverride: TimeBucketMode? = null,
    val customIntervalOverride: Int? = null,
    val analytics: AnalyticsEngine.FullAnalyticsSnapshot = AnalyticsEngine.computeFullAnalytics(
        emptyList(),
        UserSettings(),
    ),
    val strategyPerformances: List<AnalyticsEngine.StrategyPerformance> = emptyList(),
    val importHistory: List<CsvImportHistory> = emptyList(),
    val pendingReviews: List<PendingReviewTrade> = emptyList(),
)

class GoldEdgeViewModel(
    private val repository: GoldEdgeRepository,
    private val screenshotStorage: ScreenshotStorageManager? = null,
    private val preferencesStore: GoldEdgePreferencesStore? = null,
    private val screenshotAnalyzer: ScreenshotAnalyzerService = GeminiVisionScreenshotAnalyzer(repository.asExtractionCacheStore()),
    private val manualFallbackAnalyzer: ScreenshotAnalyzerService = LocalAssistedScreenshotAnalyzer(),
    private val appCheckTokenManager: AppCheckTokenManager? = null,
    private val aiCoachService: AiStrategyCoachService = AiStrategyCoachService(),
    private val geminiConnectionService: GeminiConnectionProbe = FirebaseGeminiConnectionService(),
) : ViewModel() {

    private val _filter = MutableStateFlow(AnalyticsEngine.FilterCriteria())
    val filter: StateFlow<AnalyticsEngine.FilterCriteria> = _filter.asStateFlow()

    private val _sortOption = MutableStateFlow(TradeSortOption.NEWEST)
    val sortOption: StateFlow<TradeSortOption> = _sortOption.asStateFlow()

    private val _demoMode = MutableStateFlow(false)
    val demoMode: StateFlow<Boolean> = _demoMode.asStateFlow()

    private val _timeBucketOverride = MutableStateFlow<TimeBucketMode?>(null)
    private val _customIntervalOverride = MutableStateFlow<Int?>(null)

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _editingTrade = MutableStateFlow<Trade?>(null)
    val editingTrade: StateFlow<Trade?> = _editingTrade.asStateFlow()

    private val _selectedTradeId = MutableStateFlow<String?>(null)
    val selectedTradeId: StateFlow<String?> = _selectedTradeId.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _isAnalyzingScreenshots = MutableStateFlow(false)
    val isAnalyzingScreenshots: StateFlow<Boolean> = _isAnalyzingScreenshots.asStateFlow()

    private val _analysisPhase = MutableStateFlow<AiAnalysisPhase>(AiAnalysisPhase.Ready)
    val analysisPhase: StateFlow<AiAnalysisPhase> = _analysisPhase.asStateFlow()

    private val _analyzerDraft = MutableStateFlow<ScreenshotReviewDraft?>(null)
    val analyzerDraft: StateFlow<ScreenshotReviewDraft?> = _analyzerDraft.asStateFlow()

    val appCheckDiagnostics: StateFlow<AppCheckDiagnostics> = AppCheckStatusHolder.diagnosticsFlow

    private val _hasPendingRetryScreenshots = MutableStateFlow(false)
    val hasPendingRetryScreenshots: StateFlow<Boolean> = _hasPendingRetryScreenshots.asStateFlow()

    private var lastPreparedScreenshots: List<TradeScreenshot> = emptyList()
    private var lastTargetTradeId: String? = null
    private var activeAnalysisJob: Job? = null

    private val _aiCoachBriefing = MutableStateFlow<AiCoachBriefing?>(null)
    val aiCoachBriefing: StateFlow<AiCoachBriefing?> = _aiCoachBriefing.asStateFlow()

    private val _isGeneratingCoachBriefing = MutableStateFlow(false)
    val isGeneratingCoachBriefing: StateFlow<Boolean> = _isGeneratingCoachBriefing.asStateFlow()

    private val _aiCoachError = MutableStateFlow<String?>(null)
    val aiCoachError: StateFlow<String?> = _aiCoachError.asStateFlow()

    private val _isVerifyingGeminiConnection = MutableStateFlow(false)
    val isVerifyingGeminiConnection: StateFlow<Boolean> = _isVerifyingGeminiConnection.asStateFlow()

    private val _geminiConnectionBusyLabel = MutableStateFlow<String?>(null)
    val geminiConnectionBusyLabel: StateFlow<String?> = _geminiConnectionBusyLabel.asStateFlow()

    private val _localGeminiFallbackPrefs = MutableStateFlow<AppPreferences?>(null)
    val geminiProjectId: String
        get() = geminiConnectionService.activeProjectId

    private val _storageStats = MutableStateFlow(ScreenshotStorageManager.StorageStats())
    val storageStats: StateFlow<ScreenshotStorageManager.StorageStats> = _storageStats.asStateFlow()

    private val _csvImportState = MutableStateFlow(CsvImportUiState())
    val csvImportState: StateFlow<CsvImportUiState> = _csvImportState.asStateFlow()
    private var csvParseJob: Job? = null

    private val appPrefsFlow: StateFlow<AppPreferences> = combine(
        (preferencesStore?.preferencesFlow ?: flowOf(AppPreferences())).catch { emit(AppPreferences()) },
        _localGeminiFallbackPrefs,
    ) { persisted, fallback ->
        if (preferencesStore == null && fallback != null) fallback else persisted
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppPreferences())

    private val importHistoryStream: StateFlow<List<CsvImportHistory>> = repository.observeImportHistory()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val pendingReviewsStream: StateFlow<List<PendingReviewTrade>> = repository.observePendingReviews()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // Reactive local Room Database flows (no login or network required)
    private val tradesStream: StateFlow<UiState<List<Trade>>> = repository.observeTrades()
        .map<List<Trade>, UiState<List<Trade>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing local trades", error)
            emit(UiState.Error(error.message ?: "Failed to load trades from local database"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val strategiesStream: StateFlow<UiState<List<Strategy>>> = repository.observeStrategies()
        .map<List<Strategy>, UiState<List<Strategy>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing local strategies", error)
            emit(UiState.Error(error.message ?: "Failed to load strategies"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val settingsStream: StateFlow<UiState<UserSettings>> = repository.observeSettings()
        .map<UserSettings, UiState<UserSettings>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing local settings", error)
            emit(UiState.Error(error.message ?: "Failed to load settings"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        viewModelScope.launch {
            preferencesStore?.preferencesFlow?.collect { prefs ->
                _sortOption.value = prefs.preferredSortOption
            }
        }
        refreshStorageStats()
    }

    // Combined authoritative UI state powered by centralized AnalyticsEngine
    val uiBundle: StateFlow<GoldEdgeUiBundle> = combine(
        tradesStream,
        strategiesStream,
        settingsStream,
        combine(appPrefsFlow, importHistoryStream, pendingReviewsStream) { p, h, pr -> Triple(p, h, pr) },
        combine(_filter, _demoMode, _timeBucketOverride, _customIntervalOverride, _sortOption) { f, d, tbm, ci, sort ->
            FilterAndMode(f, d, tbm, ci, sort)
        },
    ) { tradesState, strategiesState, settingsState, prefsHistoryPending, fm ->
        val (prefs, importHistory, pendingReviews) = prefsHistoryPending
        val isLoading = !fm.demoMode && (tradesState is UiState.Loading || settingsState is UiState.Loading)
        val err = when {
            fm.demoMode -> null
            tradesState is UiState.Error -> tradesState.message
            strategiesState is UiState.Error -> strategiesState.message
            settingsState is UiState.Error -> settingsState.message
            else -> null
        }
        val settings = (settingsState as? UiState.Success)?.data ?: UserSettings()
        val realTrades = (tradesState as? UiState.Success)?.data.orEmpty()
        val realStrategies = (strategiesState as? UiState.Success)?.data.orEmpty()

        // Strictly isolate Demo Mode trades from real user trades — never mix them!
        val activeTrades = if (fm.demoMode) DemoSampleData.buildDemoTrades() else realTrades
        val activeStrategies = if (fm.demoMode) DemoSampleData.buildDemoStrategies() else realStrategies

        val filtered = AnalyticsEngine.filterTrades(activeTrades, fm.filter)
        val sortedFiltered = AnalyticsEngine.sortTrades(filtered, fm.sortOption)
        val snapshot = AnalyticsEngine.computeFullAnalytics(
            trades = filtered,
            settings = settings,
            overrideBucketMode = fm.timeBucketOverride,
            overrideCustomIntervalMinutes = fm.customIntervalOverride,
        )
        val assetScopedStrats = if (fm.filter.assetFilter == AssetType.ALL) activeStrategies
        else activeStrategies.filter { it.assetTypeEnum() == fm.filter.assetFilter }
        val stratPerfs = AnalyticsEngine.computeStrategyPerformances(
            strategies = assetScopedStrats.ifEmpty { activeStrategies },
            allTrades = if (fm.filter.assetFilter == AssetType.ALL) activeTrades
            else activeTrades.filter { it.assetTypeEnum() == fm.filter.assetFilter },
            settings = settings,
        )

        GoldEdgeUiBundle(
            isLoading = isLoading,
            errorMessage = err,
            demoModeActive = fm.demoMode,
            allTrades = activeTrades,
            sortedFilteredTrades = sortedFiltered,
            sortOption = fm.sortOption,
            strategies = activeStrategies,
            settings = settings,
            appPreferences = prefs,
            filter = fm.filter,
            timeBucketModeOverride = fm.timeBucketOverride,
            customIntervalOverride = fm.customIntervalOverride,
            analytics = snapshot,
            strategyPerformances = stratPerfs,
            importHistory = if (fm.demoMode) emptyList() else importHistory,
            pendingReviews = if (fm.demoMode) emptyList() else pendingReviews,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), GoldEdgeUiBundle())

    private data class FilterAndMode(
        val filter: AnalyticsEngine.FilterCriteria,
        val demoMode: Boolean,
        val timeBucketOverride: TimeBucketMode?,
        val customIntervalOverride: Int?,
        val sortOption: TradeSortOption,
    )

    // --- Filters, Sorting & Navigation Context ---

    fun setDateRange(range: DateRangeFilter, customStart: String = "", customEnd: String = "") {
        _filter.value = _filter.value.copy(
            dateRange = range,
            customStartDateIst = customStart,
            customEndDateIst = customEnd,
        )
    }

    fun setStrategyFilter(strategyName: String?) {
        _filter.value = _filter.value.copy(strategyId = null, strategyName = strategyName)
    }

    fun setStrategyIdFilter(strategyId: String?, strategyName: String?) {
        _filter.value = _filter.value.copy(strategyId = strategyId, strategyName = strategyName)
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

    fun setAssetFilter(asset: AssetType) {
        _filter.value = _filter.value.copy(assetFilter = asset, strategyId = null, strategyName = null)
    }

    fun confirmPendingReview(
        pending: PendingReviewTrade,
        finalTrade: Trade,
        onDone: () -> Unit = {},
    ) {
        if (_demoMode.value) {
            showMessage("Disable Demo Mode before confirming reviewed trades.")
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.saveValidatedAutoTrade(finalTrade)
            if (result.isSuccess) {
                repository.markPendingReviewStatus(pending.id, "SAVED")
                val savedId = result.getOrNull()
                if (savedId != null) {
                    showMessage("Verified & saved ${finalTrade.instrument} ${finalTrade.direction} trade")
                } else {
                    showMessage("Duplicate trade skipped (already exists in journal)")
                }
                onDone()
            } else {
                showMessage("Failed to save reviewed trade: ${result.exceptionOrNull()?.localizedMessage ?: "Error"}")
            }
            _isSaving.value = false
        }
    }

    fun rejectPendingReview(pending: PendingReviewTrade) {
        viewModelScope.launch {
            repository.markPendingReviewStatus(pending.id, "REJECTED")
            showMessage("Rejected pending trade (${pending.instrument})")
        }
    }

    fun setSortOption(option: TradeSortOption) {
        _sortOption.value = option
        viewModelScope.launch { preferencesStore?.setSortOption(option) }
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

    fun selectTradeForDetails(tradeId: String?) {
        _selectedTradeId.value = tradeId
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

    // --- Screenshot Storage & Analyzer Flow ---

    fun cancelScreenshotAnalysis() {
        activeAnalysisJob?.cancel()
        activeAnalysisJob = null
        _isAnalyzingScreenshots.value = false
        _analysisPhase.value = AiAnalysisPhase.Ready
        showMessage("Screenshot analysis cancelled")
    }

    fun importScreenshotUrisForDraft(
        urisWithStages: List<Pair<Uri, ScreenshotStage>>,
        targetExistingTradeId: String? = null,
        forceRescan: Boolean = false,
        onReady: () -> Unit = {},
    ) {
        if (urisWithStages.isEmpty()) {
            showMessage("Select at least one screenshot to analyze.")
            return
        }
        val storage = screenshotStorage
        activeAnalysisJob?.cancel()
        activeAnalysisJob = viewModelScope.launch {
            _isAnalyzingScreenshots.value = true
            try {
                val total = urisWithStages.size
                val storedScreenshots = mutableListOf<TradeScreenshot>()
                urisWithStages.forEachIndexed { idx, (uri, stage) ->
                    _analysisPhase.value = AiAnalysisPhase.PreparingScreenshots(current = idx + 1, total = total)
                    if (storage != null) {
                        storage.importFromUri(uri = uri, stage = stage).onSuccess { shot ->
                            storedScreenshots.add(shot)
                        }.onFailure { err ->
                            Log.w(TAG, "Screenshot copy failed for $uri", err)
                        }
                    } else {
                        storedScreenshots.add(
                            TradeScreenshot(
                                localPath = uri.toString(),
                                stage = stage.name,
                                createdAtMillis = System.currentTimeMillis(),
                            )
                        )
                    }
                }
                if (storedScreenshots.isEmpty()) {
                    _analysisPhase.value = AiAnalysisPhase.Error(
                        category = AiErrorCategory.INVALID_IMAGE,
                        title = "Could Not Read Screenshot File(s)",
                        message = "Please select valid PNG, JPG, or WebP screenshots under 15 MB.",
                        technicalDetail = "Zero images were successfully copied into private storage.",
                        canRetry = false,
                        canContinueManually = false,
                    )
                    return@launch
                }
                lastPreparedScreenshots = storedScreenshots
                lastTargetTradeId = targetExistingTradeId
                _hasPendingRetryScreenshots.value = true
                runGeminiAnalysisInternal(
                    screenshots = storedScreenshots,
                    targetExistingTradeId = targetExistingTradeId,
                    forceRescan = forceRescan,
                    onReady = onReady,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = com.example.ai.ScreenshotExtractionEngine.classifyThrowable(e)
                _analysisPhase.value = AiAnalysisPhase.Error(
                    category = err.category,
                    title = err.title,
                    message = err.message,
                    technicalDetail = err.technicalDetail,
                    canRetry = err.canRetry,
                    canContinueManually = true,
                )
            } finally {
                _isAnalyzingScreenshots.value = false
            }
        }
    }

    fun refreshAppCheckDebugTokenSnapshot() {
        appCheckTokenManager?.refreshDebugSecretSnapshot()
    }

    fun verifyAppCheck(onVerified: () -> Unit = {}) {
        val manager = appCheckTokenManager
        if (manager == null) {
            showMessage("App Check verification is unavailable in this environment.")
            return
        }
        viewModelScope.launch {
            when (val result = manager.verifyAndRefreshToken(forceRefresh = true)) {
                is AppCheckVerificationResult.Verified -> {
                    showMessage("App Check verified! Gemini Vision is authorized.")
                    onVerified()
                }
                is AppCheckVerificationResult.Failed -> {
                    showMessage(
                        if (result.isAuthorizationError) {
                            "App Check still unauthorized (HTTP 403). Register the debug token in Firebase Console, then tap Verify again."
                        } else {
                            "App Check check failed: ${result.technicalDetail}"
                        }
                    )
                }
            }
        }
    }

    fun verifyAppCheckAndRetryGemini(onReady: () -> Unit = {}) {
        val manager = appCheckTokenManager
        if (manager == null) {
            retryLastScreenshotAnalysis(forceRescan = true, onReady = onReady)
            return
        }
        activeAnalysisJob?.cancel()
        activeAnalysisJob = viewModelScope.launch {
            val shots = lastPreparedScreenshots
            if (shots.isNotEmpty()) {
                _isAnalyzingScreenshots.value = true
            }
            try {
                when (val result = manager.verifyAndRefreshToken(forceRefresh = true)) {
                    is AppCheckVerificationResult.Verified -> {
                        if (shots.isNotEmpty()) {
                            showMessage("App Check verified! Retrying Gemini Vision…")
                            runGeminiAnalysisInternal(
                                screenshots = shots,
                                targetExistingTradeId = lastTargetTradeId,
                                forceRescan = true,
                                onReady = onReady,
                            )
                        } else {
                            showMessage("App Check verified! Gemini Vision is ready to scan screenshots.")
                        }
                    }
                    is AppCheckVerificationResult.Failed -> {
                        if (shots.isNotEmpty()) {
                            _analysisPhase.value = AiAnalysisPhase.Error(
                                category = AiErrorCategory.APP_CHECK_FAILED,
                                title = "App Check Authorization Required",
                                message = result.message,
                                technicalDetail = result.technicalDetail,
                                canRetry = true,
                                canContinueManually = true,
                            )
                        }
                        showMessage(
                            if (result.isAuthorizationError) {
                                "App Check still unauthorized (HTTP 403). Register the debug token in Firebase Console first."
                            } else {
                                "App Check refresh failed: ${result.technicalDetail}"
                            }
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAnalyzingScreenshots.value = false
            }
        }
    }

    fun retryLastScreenshotAnalysis(
        forceRescan: Boolean = true,
        onReady: () -> Unit = {},
    ) {
        val shots = lastPreparedScreenshots
        if (shots.isEmpty()) {
            _analysisPhase.value = AiAnalysisPhase.Ready
            showMessage("Select screenshots first to run Gemini Vision.")
            return
        }
        activeAnalysisJob?.cancel()
        activeAnalysisJob = viewModelScope.launch {
            _isAnalyzingScreenshots.value = true
            try {
                val wasAppCheckError = (_analysisPhase.value as? AiAnalysisPhase.Error)?.category == AiErrorCategory.APP_CHECK_FAILED
                val manager = appCheckTokenManager
                if (manager != null && (wasAppCheckError || AppCheckStatusHolder.diagnostics.verificationState != AppCheckVerificationState.VERIFIED)) {
                    val refreshResult = manager.verifyAndRefreshToken(forceRefresh = true)
                    if (refreshResult is AppCheckVerificationResult.Failed && refreshResult.isAuthorizationError) {
                        _analysisPhase.value = AiAnalysisPhase.Error(
                            category = AiErrorCategory.APP_CHECK_FAILED,
                            title = "App Check Authorization Required",
                            message = refreshResult.message,
                            technicalDetail = refreshResult.technicalDetail,
                            canRetry = true,
                            canContinueManually = true,
                        )
                        return@launch
                    }
                }
                runGeminiAnalysisInternal(
                    screenshots = shots,
                    targetExistingTradeId = lastTargetTradeId,
                    forceRescan = forceRescan,
                    onReady = onReady,
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAnalyzingScreenshots.value = false
            }
        }
    }

    fun continueManuallyWithCurrentScreenshots(onReady: () -> Unit = {}) {
        val shots = lastPreparedScreenshots
        if (shots.isEmpty()) {
            showMessage("No screenshots available for manual entry.")
            return
        }
        activeAnalysisJob?.cancel()
        activeAnalysisJob = viewModelScope.launch {
            _isAnalyzingScreenshots.value = true
            try {
                val bundleNow = uiBundle.value
                val result = manualFallbackAnalyzer.analyzeScreenshots(
                    screenshots = shots,
                    existingTrades = bundleNow.allTrades,
                    settings = bundleNow.settings,
                    targetExistingTradeId = lastTargetTradeId,
                    strictNoGuessing = bundleNow.appPreferences.aiStrictNoGuessingMode,
                    autoDuplicateCheck = bundleNow.appPreferences.aiAutoDuplicateCheck,
                )
                if (result is ScreenshotAnalysisResult.Success) {
                    _analyzerDraft.value = result.draft
                    _analysisPhase.value = AiAnalysisPhase.Completed(
                        draft = result.draft,
                        isPartialExtraction = true,
                        hasConflicts = false,
                    )
                    refreshStorageStats()
                    onReady()
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAnalyzingScreenshots.value = false
            }
        }
    }

    private suspend fun runGeminiAnalysisInternal(
        screenshots: List<TradeScreenshot>,
        targetExistingTradeId: String?,
        forceRescan: Boolean,
        onReady: () -> Unit,
    ) {
        val bundleNow = uiBundle.value
        val result = screenshotAnalyzer.analyzeScreenshots(
            screenshots = screenshots,
            existingTrades = bundleNow.allTrades,
            settings = bundleNow.settings,
            targetExistingTradeId = targetExistingTradeId,
            strictNoGuessing = bundleNow.appPreferences.aiStrictNoGuessingMode,
            autoDuplicateCheck = bundleNow.appPreferences.aiAutoDuplicateCheck,
            forceRescan = forceRescan,
            onProgress = { phase -> _analysisPhase.value = phase },
        )
        refreshStorageStats()

        when (result) {
            is ScreenshotAnalysisResult.Success -> {
                val draft = result.draft
                _analyzerDraft.value = draft
                _hasPendingRetryScreenshots.value = false
                _analysisPhase.value = AiAnalysisPhase.Completed(
                    draft = draft,
                    isPartialExtraction = draft.missingFields.isNotEmpty(),
                    hasConflicts = draft.conflicts.isNotEmpty(),
                )
                AppCheckStatusHolder.updateDiagnostics { current ->
                    current.copy(
                        verificationState = AppCheckVerificationState.VERIFIED,
                        lastVerifiedAtMillis = System.currentTimeMillis(),
                        lastVerificationMessage = "Gemini Vision request authorized via Firebase App Check.",
                        lastError = null,
                    )
                }
                onReady()
            }
            is ScreenshotAnalysisResult.Failure -> {
                val err = result.error
                if (err.category == AiErrorCategory.APP_CHECK_FAILED) {
                    appCheckTokenManager?.refreshDebugSecretSnapshot()
                    AppCheckStatusHolder.updateDiagnostics { current ->
                        current.copy(
                            verificationState = AppCheckVerificationState.FAILED,
                            lastVerificationMessage = err.message,
                            lastError = err.technicalDetail,
                        )
                    }
                }
                _analysisPhase.value = AiAnalysisPhase.Error(
                    category = err.category,
                    title = err.title,
                    message = err.message,
                    technicalDetail = err.technicalDetail,
                    canRetry = err.canRetry,
                    canContinueManually = true,
                )
            }
        }
    }

    fun addScreenshotsToCurrentDraft(
        uris: List<Uri>,
        stage: ScreenshotStage = ScreenshotStage.RESULT,
    ) {
        val current = _analyzerDraft.value ?: return
        if (uris.isEmpty()) return
        val storage = screenshotStorage
        activeAnalysisJob?.cancel()
        activeAnalysisJob = viewModelScope.launch {
            _isAnalyzingScreenshots.value = true
            try {
                val added = mutableListOf<TradeScreenshot>()
                uris.forEach { uri ->
                    if (storage != null) {
                        storage.importFromUri(uri = uri, stage = stage).onSuccess { added.add(it) }
                    } else {
                        added.add(TradeScreenshot(localPath = uri.toString(), stage = stage.name))
                    }
                }
                val combined = current.screenshots + added
                lastPreparedScreenshots = combined
                val bundleNow = uiBundle.value
                val result = screenshotAnalyzer.analyzeScreenshots(
                    screenshots = combined,
                    existingTrades = bundleNow.allTrades,
                    settings = bundleNow.settings,
                    targetExistingTradeId = current.targetExistingTradeId,
                    strictNoGuessing = bundleNow.appPreferences.aiStrictNoGuessingMode,
                    autoDuplicateCheck = bundleNow.appPreferences.aiAutoDuplicateCheck,
                    onProgress = { phase -> _analysisPhase.value = phase },
                )
                refreshStorageStats()
                when (result) {
                    is ScreenshotAnalysisResult.Success -> {
                        _analyzerDraft.value = result.draft
                        if (added.isNotEmpty()) {
                            showMessage("Re-analyzed ${combined.size} screenshot(s) with Gemini Vision")
                        }
                    }
                    is ScreenshotAnalysisResult.Failure -> {
                        _analyzerDraft.value = current.copy(screenshots = combined)
                        showMessage("Added ${added.size} screenshot(s), but Gemini re-analysis failed: ${result.error.title}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAnalyzingScreenshots.value = false
            }
        }
    }

    fun removeScreenshotFromDraft(screenshotId: String) {
        val current = _analyzerDraft.value ?: return
        val removed = current.screenshots.firstOrNull { it.id == screenshotId }
        val remaining = current.screenshots.filterNot { it.id == screenshotId }
        _analyzerDraft.value = current.copy(screenshots = remaining)
        if (removed != null) {
            viewModelScope.launch {
                screenshotStorage?.deleteFileIfPrivate(removed.localPath)
                refreshStorageStats()
            }
        }
    }

    fun clearAnalyzerDraft() {
        _analyzerDraft.value = null
        _analysisPhase.value = AiAnalysisPhase.Ready
    }

    fun resetAnalysisPhase() {
        _analysisPhase.value = AiAnalysisPhase.Ready
    }

    suspend fun copyScreenshotsToPrivateStorage(
        uris: List<Uri>,
        stage: ScreenshotStage = ScreenshotStage.SETUP,
    ): List<TradeScreenshot> {
        val storage = screenshotStorage ?: return uris.map {
            TradeScreenshot(localPath = it.toString(), stage = stage.name)
        }
        val list = mutableListOf<TradeScreenshot>()
        uris.forEach { uri ->
            storage.importFromUri(uri = uri, stage = stage).onSuccess { list.add(it) }
        }
        refreshStorageStats()
        return list
    }

    fun attachScreenshotsToExistingTrade(
        tradeId: String,
        uris: List<Uri>,
        stage: ScreenshotStage,
        onComplete: () -> Unit = {},
    ) {
        if (_demoMode.value) {
            showMessage("Disable Demo Mode to attach screenshots to real trades.")
            return
        }
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isSaving.value = true
            val copied = copyScreenshotsToPrivateStorage(uris, stage)
            val result = repository.attachScreenshotsToTrade(tradeId, copied)
            _isSaving.value = false
            result.fold(
                onSuccess = { count ->
                    showMessage(
                        if (count > 0) "Attached $count screenshot(s) to trade"
                        else "Screenshot(s) already attached to this trade"
                    )
                    onComplete()
                },
                onFailure = { e -> showMessage("Attach failed: ${e.localizedMessage ?: "Unknown error"}") },
            )
        }
    }

    fun deleteScreenshotAttachment(screenshot: TradeScreenshot) {
        if (_demoMode.value) {
            showMessage("Demo trades are read-only preview samples.")
            return
        }
        viewModelScope.launch {
            val result = repository.removeScreenshot(screenshot.id)
            result.fold(
                onSuccess = {
                    screenshotStorage?.deleteFileIfPrivate(screenshot.localPath)
                    refreshStorageStats()
                    showMessage("Screenshot removed")
                },
                onFailure = { e -> showMessage("Remove failed: ${e.localizedMessage ?: "Unknown error"}") },
            )
        }
    }

    fun refreshStorageStats() {
        val storage = screenshotStorage ?: return
        viewModelScope.launch {
            _storageStats.value = storage.getStorageStats()
        }
    }

    fun cleanupOrphanScreenshots() {
        val storage = screenshotStorage ?: return
        viewModelScope.launch {
            val referenced = uiBundle.value.allTrades
                .flatMap { it.allScreenshotPaths() }
                .toSet()
            val deleted = storage.cleanupOrphanFiles(referenced)
            _storageStats.value = storage.getStorageStats()
            showMessage(
                if (deleted > 0) "Cleaned up $deleted unreferenced screenshot file(s)"
                else "Storage is clean — no orphan screenshot files found"
            )
        }
    }

    // --- Preferences (DataStore) ---

    fun updateAiStrictNoGuessing(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore?.setAiStrictNoGuessingMode(enabled)
        }
    }

    fun updateAiAutoDuplicateCheck(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore?.setAiAutoDuplicateCheck(enabled)
        }
    }

    fun updateReducedMotion(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore?.setReducedMotion(enabled)
        }
    }

    // --- Live Gemini Connection (Firebase AI Logic) ---

    fun connectGemini() = runGeminiConnectionVerification(
        actionLabel = "Connecting to Gemini via Firebase AI Logic…",
        forceAppCheckRefresh = false,
        successToastPrefix = "Connected to Gemini",
    )

    fun testGeminiConnection() = runGeminiConnectionVerification(
        actionLabel = "Sending live test prompt to Gemini…",
        forceAppCheckRefresh = false,
        successToastPrefix = "Gemini test passed",
    )

    fun reconnectGemini() = runGeminiConnectionVerification(
        actionLabel = "Refreshing App Check & reconnecting to Gemini…",
        forceAppCheckRefresh = true,
        successToastPrefix = "Reconnected to Gemini",
    )

    fun disconnectGemini() {
        viewModelScope.launch {
            if (preferencesStore != null) {
                preferencesStore.disconnectGemini()
            } else {
                _localGeminiFallbackPrefs.value = appPrefsFlow.value.copy(
                    geminiConnectionEnabled = false,
                    geminiConnected = false,
                    geminiLastError = "",
                    geminiLastReplyPreview = "",
                )
            }
            showMessage("Gemini disconnected. Your local Room trades and analytics continue working offline.")
        }
    }

    private fun runGeminiConnectionVerification(
        actionLabel: String,
        forceAppCheckRefresh: Boolean,
        successToastPrefix: String,
    ) {
        if (_isVerifyingGeminiConnection.value) return
        viewModelScope.launch {
            _isVerifyingGeminiConnection.value = true
            _geminiConnectionBusyLabel.value = actionLabel
            try {
                if (forceAppCheckRefresh && appCheckTokenManager != null) {
                    appCheckTokenManager.verifyAndRefreshToken(forceRefresh = true)
                }
                when (val result = geminiConnectionService.verifyLiveConnection()) {
                    is GeminiConnectionResult.Connected -> {
                        if (preferencesStore != null) {
                            preferencesStore.saveGeminiConnected(
                                modelUsed = result.modelUsed,
                                verifiedAtMs = result.verifiedAtMs,
                                latencyMs = result.latencyMs,
                                replyPreview = result.replyPreview,
                            )
                        } else {
                            _localGeminiFallbackPrefs.value = appPrefsFlow.value.copy(
                                geminiConnectionEnabled = true,
                                geminiConnected = true,
                                geminiLastModelUsed = result.modelUsed,
                                geminiLastConnectedAtMs = result.verifiedAtMs,
                                geminiLastLatencyMs = result.latencyMs,
                                geminiLastReplyPreview = result.replyPreview,
                                geminiLastError = "",
                            )
                        }
                        showMessage("$successToastPrefix (${result.modelUsed} · ${result.latencyMs} ms)")
                    }
                    is GeminiConnectionResult.Failed -> {
                        if (preferencesStore != null) {
                            preferencesStore.saveGeminiConnectionError(
                                errorMessage = result.message,
                                modelAttempted = result.modelAttempted,
                            )
                        } else {
                            _localGeminiFallbackPrefs.value = appPrefsFlow.value.copy(
                                geminiConnected = false,
                                geminiLastModelUsed = result.modelAttempted,
                                geminiLastError = result.message,
                            )
                        }
                        showMessage(result.message)
                    }
                }
            } finally {
                _isVerifyingGeminiConnection.value = false
                _geminiConnectionBusyLabel.value = null
            }
        }
    }

    fun clearScreenshotExtractionCache() {
        viewModelScope.launch {
            repository.clearScreenshotExtractionCache().fold(
                onSuccess = { showMessage("Cleared verified Gemini extraction cache") },
                onFailure = { e -> showMessage("Cache clear failed: ${e.localizedMessage ?: "Unknown error"}") },
            )
        }
    }

    fun generateAiCoachBriefing() {
        val bundleNow = uiBundle.value
        val snapshot = TradingIntelligenceEngine.computeCoachSnapshot(
            trades = bundleNow.analytics.filteredTrades,
            strategies = bundleNow.strategies,
            settings = bundleNow.settings,
        )
        viewModelScope.launch {
            _isGeneratingCoachBriefing.value = true
            _aiCoachError.value = null
            try {
                aiCoachService.generateBriefing(snapshot).fold(
                    onSuccess = { briefing ->
                        _aiCoachBriefing.value = briefing
                        showMessage("AI Strategy Coach briefing ready (${briefing.groundedSampleSize} verified trades)")
                    },
                    onFailure = { err ->
                        val classified = com.example.ai.ScreenshotExtractionEngine.classifyThrowable(err)
                        _aiCoachError.value = "${classified.title}: ${classified.message}"
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isGeneratingCoachBriefing.value = false
            }
        }
    }

    // --- Local Room Database Mutations ---

    fun saveTrade(trade: Trade, isEdit: Boolean, onSuccess: (String) -> Unit = {}) {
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
                onSuccess = { savedId ->
                    _editingTrade.value = null
                    _analyzerDraft.value = null
                    preferencesStore?.setLastSelectedStrategy(trade.strategyName)
                    refreshStorageStats()
                    showMessage(if (isEdit) "Trade ${trade.tradeCode} updated" else "Trade ${trade.tradeCode} saved")
                    onSuccess(savedId)
                },
                onFailure = { e ->
                    showMessage("Save failed: ${e.localizedMessage ?: "Unknown error"}")
                },
            )
        }
    }

    fun savePartialExits(
        trade: Trade,
        exitInputs: List<PartialExitEngine.ExitInput>,
        onSuccess: () -> Unit = {},
    ) {
        if (_demoMode.value) {
            showMessage("Disable Demo Mode to record partial exits on real trades.")
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.replaceTradeExits(trade, exitInputs)
            _isSaving.value = false
            result.fold(
                onSuccess = { updated ->
                    showMessage(
                        "Exits updated · ${updated.classificationEnum().shortBadge} · Realized ${AnalyticsEngine.formatR(updated.rMultiple)}"
                    )
                    onSuccess()
                },
                onFailure = { e ->
                    showMessage(e.message ?: "Failed to update partial exits")
                },
            )
        }
    }

    fun deleteTrade(trade: Trade, onSuccess: () -> Unit = {}) {
        if (_demoMode.value) {
            showMessage("Demo trades are read-only preview samples.")
            return
        }
        viewModelScope.launch {
            val result = repository.deleteTrade(trade.id)
            result.fold(
                onSuccess = {
                    trade.allScreenshotPaths().forEach { path ->
                        screenshotStorage?.deleteFileIfPrivate(path)
                    }
                    if (_selectedTradeId.value == trade.id) {
                        _selectedTradeId.value = null
                    }
                    refreshStorageStats()
                    showMessage("Deleted ${trade.tradeCode}")
                    onSuccess()
                },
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
                    showMessage("Imported $count trade(s) into local database")
                    onComplete(count)
                },
                onFailure = { e ->
                    showMessage("Import failed: ${e.localizedMessage ?: "Unknown error"}")
                },
            )
        }
    }

    fun parseCsvFilePreview(fileName: String, content: String) {
        csvParseJob?.cancel()
        csvParseJob = viewModelScope.launch {
            val cleanName = fileName.ifBlank { "backtest_import.csv" }
            val currentTrades = uiBundle.value.allTrades
            val currentSettings = uiBundle.value.settings
            _csvImportState.value = CsvImportUiState(
                isParsing = true,
                progressPercent = 0.05f,
                fileName = cleanName,
                rawContent = content,
                preview = null,
                error = null,
            )
            try {
                if (content.removePrefix("\uFEFF").isBlank()) {
                    _csvImportState.value = CsvImportUiState(
                        isParsing = false,
                        fileName = cleanName,
                        rawContent = content,
                        error = "Selected CSV file is empty.",
                    )
                    return@launch
                }
                val preview = withContext(Dispatchers.Default) {
                    CsvBackupManager.parseCsvForPreview(
                        csvContent = content,
                        existingTrades = currentTrades,
                        settings = currentSettings,
                        customMapping = null,
                        fileName = cleanName,
                        progressCallback = { p ->
                            _csvImportState.value = _csvImportState.value.copy(progressPercent = p)
                        },
                    )
                }
                val emptyDataError = if (preview.detectedColumns.isEmpty() || preview.totalRecordsFound == 0) {
                    "No trade rows found in '$cleanName'. Ensure the CSV includes a header row and at least one trade row."
                } else null
                _csvImportState.value = CsvImportUiState(
                    isParsing = false,
                    progressPercent = 1f,
                    fileName = cleanName,
                    rawContent = content,
                    preview = preview,
                    error = emptyDataError,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _csvImportState.value = CsvImportUiState(
                    isParsing = false,
                    fileName = cleanName,
                    rawContent = content,
                    error = "Failed to parse CSV: ${e.localizedMessage ?: "Malformed file"}",
                )
            }
        }
    }

    fun updateCsvColumnMapping(field: CsvBackupManager.CsvTargetField, columnIndex: Int?) {
        val current = _csvImportState.value
        val raw = current.rawContent ?: return
        val existingAssignments = current.preview?.columnMapping?.assignments?.toMutableMap() ?: mutableMapOf()
        existingAssignments[field] = columnIndex

        csvParseJob?.cancel()
        csvParseJob = viewModelScope.launch {
            val currentTrades = uiBundle.value.allTrades
            val currentSettings = uiBundle.value.settings
            _csvImportState.value = current.copy(isParsing = true, progressPercent = 0.1f, error = null)
            try {
                val preview = withContext(Dispatchers.Default) {
                    CsvBackupManager.parseCsvForPreview(
                        csvContent = raw,
                        existingTrades = currentTrades,
                        settings = currentSettings,
                        customMapping = existingAssignments,
                        fileName = current.fileName,
                        progressCallback = { p ->
                            _csvImportState.value = _csvImportState.value.copy(progressPercent = p)
                        },
                    )
                }
                _csvImportState.value = _csvImportState.value.copy(
                    isParsing = false,
                    progressPercent = 1f,
                    preview = preview,
                    error = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _csvImportState.value = _csvImportState.value.copy(
                    isParsing = false,
                    error = "Failed to re-parse mapping: ${e.localizedMessage ?: "Unknown error"}",
                )
            }
        }
    }

    fun clearCsvImportPreview() {
        csvParseJob?.cancel()
        _csvImportState.value = CsvImportUiState()
    }

    fun confirmCsvImport(onComplete: (Int) -> Unit = {}) {
        if (_demoMode.value) {
            showMessage("Disable Demo Mode before importing trades into your real journal.")
            return
        }
        val state = _csvImportState.value
        val preview = state.preview ?: return
        if (preview.validNonDuplicateTrades.isEmpty()) {
            showMessage("No new non-duplicate trades ready to import.")
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val batchId = UUID.randomUUID().toString()
            val tradesWithBatch = preview.validNonDuplicateTrades.map { it.copy(importBatchId = batchId) }
            val nowIst = IstTimeEngine.nowIst()
            val history = CsvImportHistory(
                id = batchId,
                fileName = state.fileName.ifBlank { preview.fileName.ifBlank { "backtest.csv" } },
                importedAtEpochMillis = nowIst.epochMillis,
                importedDateIst = nowIst.dateString,
                importedTimeIst = nowIst.timeString,
                totalRowsFound = preview.totalRecordsFound,
                importedCount = tradesWithBatch.size,
                skippedDuplicatesCount = preview.duplicateCount,
                invalidCount = preview.invalidCount,
                status = if (preview.invalidCount > 0 || preview.invalidRrCount > 0) {
                    "IMPORTED WITH WARNINGS"
                } else {
                    "COMPLETED"
                },
                notes = if (preview.invalidRrCount > 0) {
                    "${preview.invalidRrCount} invalid R:R value(s) flagged"
                } else {
                    ""
                },
            )
            val result = repository.importCsvBatchWithHistory(tradesWithBatch, history)
            _isSaving.value = false
            result.fold(
                onSuccess = { count ->
                    _csvImportState.value = CsvImportUiState()
                    val dupNote = if (preview.duplicateCount > 0) " (${preview.duplicateCount} duplicate(s) skipped)" else ""
                    showMessage("Imported $count trade(s) into local database$dupNote")
                    onComplete(count)
                },
                onFailure = { e ->
                    showMessage("CSV import failed: ${e.localizedMessage ?: "Unknown error"}")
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
            preferencesStore?.setDarkTheme(settings.darkThemeEnabled)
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
 * Isolated opt-in Demo Mode dataset — never stored in the local database and never mixed with real trades.
 */
object DemoSampleData {
    fun buildDemoStrategies(): List<Strategy> = listOf(
        Strategy(
            id = "demo_s1",
            name = "London Liquidity Sweep",
            description = "Fades Asian high/low sweeps during London open (12:30 PM – 04:00 PM IST).",
            setupRules = "1. Mark Asia H/L\n2. Wait for sweep + M5 displacement\n3. Enter FVG retest",
            riskParameters = "1% fixed risk, minimum 2.0R target",
            defaultRiskPercent = 1.0,
            defaultPlannedRR = 2.5,
        ),
        Strategy(
            id = "demo_s2",
            name = "NY Killzone Momentum",
            description = "Continuation entries during London–NY overlap (05:30 PM – 09:00 PM IST).",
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
