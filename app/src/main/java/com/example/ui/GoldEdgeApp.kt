package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ai.FirebaseAppCheckTokenManager
import com.example.analytics.TradingIntelligenceEngine
import com.example.data.GoldEdgeRepository
import com.example.data.local.GoldEdgeDatabase
import com.example.data.local.GoldEdgePreferencesStore
import com.example.data.local.ScreenshotStorageManager
import com.example.ui.screens.AddTradeScreen
import com.example.ui.screens.AiCoachScreen
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.AutoBacktestScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DayAnalysisScreen
import com.example.ui.screens.DrawdownAnalysisScreen
import com.example.ui.screens.EquityCurveScreen
import com.example.ui.screens.ImportExportScreen
import com.example.ui.screens.MoreHubScreen
import com.example.ui.screens.PendingReviewScreen
import com.example.ui.screens.PerformanceHeatmapScreen
import com.example.ui.screens.ScreenshotAnalyzerScreen
import com.example.ui.screens.ScreenshotReviewScreen
import com.example.ui.screens.SessionAnalysisScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StrategyManagementScreen
import com.example.ui.screens.StreakAnalysisScreen
import com.example.ui.screens.TimeAnalysisScreen
import com.example.ui.screens.TradeDetailsScreen
import com.example.ui.screens.TradeHistoryScreen
import com.example.ui.screens.TradingCalendarScreen
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.GoldEdgeTheme
import com.example.ui.theme.LocalTradingColors
import com.example.update.UpdateManager
import com.example.viewmodel.GoldEdgeDestination
import com.example.viewmodel.GoldEdgeViewModel
import kotlinx.coroutines.launch

@Composable
fun GoldEdgeRoot() {
    GoldEdgeShell()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoldEdgeShell() {
    val scope = rememberCoroutineScope()

    val vm: GoldEdgeViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val database = GoldEdgeDatabase.getInstance(app)
                GoldEdgeViewModel(
                    repository = GoldEdgeRepository(database),
                    screenshotStorage = ScreenshotStorageManager(app),
                    preferencesStore = GoldEdgePreferencesStore(app),
                    appCheckTokenManager = FirebaseAppCheckTokenManager(app.applicationContext),
                )
            }
        },
    )

    val bundle by vm.uiBundle.collectAsStateWithLifecycle()
    val editingTrade by vm.editingTrade.collectAsStateWithLifecycle()
    val selectedTradeId by vm.selectedTradeId.collectAsStateWithLifecycle()
    val analyzerDraft by vm.analyzerDraft.collectAsStateWithLifecycle()
    val isAnalyzing by vm.isAnalyzingScreenshots.collectAsStateWithLifecycle()
    val analysisPhase by vm.analysisPhase.collectAsStateWithLifecycle()
    val appCheckDiag by vm.appCheckDiagnostics.collectAsStateWithLifecycle()
    val hasPendingRetryShots by vm.hasPendingRetryScreenshots.collectAsStateWithLifecycle()
    val storageStats by vm.storageStats.collectAsStateWithLifecycle()
    val isSaving by vm.isSaving.collectAsStateWithLifecycle()
    val snackbarMsg by vm.snackbarMessage.collectAsStateWithLifecycle()
    val aiCoachBriefing by vm.aiCoachBriefing.collectAsStateWithLifecycle()
    val isGeneratingBriefing by vm.isGeneratingCoachBriefing.collectAsStateWithLifecycle()
    val aiCoachError by vm.aiCoachError.collectAsStateWithLifecycle()
    val isVerifyingGemini by vm.isVerifyingGeminiConnection.collectAsStateWithLifecycle()
    val geminiBusyLabel by vm.geminiConnectionBusyLabel.collectAsStateWithLifecycle()
    val csvImportState by vm.csvImportState.collectAsStateWithLifecycle()

    val appContext = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val updateManager = remember(appContext) { UpdateManager.getInstance(appContext) }
    val updateState by updateManager.state.collectAsStateWithLifecycle()

    LaunchedEffect(updateManager) {
        updateManager.autoCheckOncePerSession()
    }

    DisposableEffect(lifecycleOwner, updateManager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                updateManager.refreshInstallPermissionState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var currentDest by remember { mutableStateOf(GoldEdgeDestination.DASHBOARD) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    // System Back returns logically from sub-screens
    BackHandler(enabled = currentDest != GoldEdgeDestination.DASHBOARD) {
        when (currentDest) {
            GoldEdgeDestination.SCREENSHOT_REVIEW -> {
                currentDest = GoldEdgeDestination.SCREENSHOT_ANALYZER
            }
            GoldEdgeDestination.PENDING_REVIEW -> {
                currentDest = GoldEdgeDestination.AI_AUTO_BACKTEST
            }
            GoldEdgeDestination.TRADE_DETAILS -> {
                vm.selectTradeForDetails(null)
                currentDest = GoldEdgeDestination.TRADE_HISTORY
            }
            GoldEdgeDestination.ADD_TRADE -> {
                vm.startEditingTrade(null)
                currentDest = GoldEdgeDestination.DASHBOARD
            }
            else -> currentDest = GoldEdgeDestination.DASHBOARD
        }
    }

    fun navigateTo(dest: GoldEdgeDestination) {
        if (dest != GoldEdgeDestination.ADD_TRADE) {
            vm.startEditingTrade(null)
        }
        currentDest = dest
        scope.launch { drawerState.close() }
    }

    GoldEdgeTheme(
        darkTheme = bundle.settings.darkThemeEnabled,
        reducedMotionOverride = bundle.appPreferences.reducedMotionEnabled,
    ) {
        val tradingColors = LocalTradingColors.current

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 840.dp

            val contentSlot: @Composable () -> Unit = {
                when (currentDest) {
                    GoldEdgeDestination.DASHBOARD -> DashboardScreen(
                        bundle = bundle,
                        onNavigate = ::navigateTo,
                        onOpenTradeDetails = { tradeId ->
                            vm.selectTradeForDetails(tradeId)
                            currentDest = GoldEdgeDestination.TRADE_DETAILS
                        },
                        onDateRangeChange = vm::setDateRange,
                        onStrategyChange = vm::setStrategyFilter,
                        onDirectionChange = vm::setDirectionFilter,
                        onAssetFilterChange = vm::setAssetFilter,
                        onResetFilters = vm::resetFilters,
                        onToggleDemo = vm::setDemoMode,
                        updateState = updateState,
                        onOpenUpdates = { navigateTo(GoldEdgeDestination.SETTINGS) },
                        onDismissUpdateBanner = updateManager::dismissDashboardBanner,
                    )

                    GoldEdgeDestination.SCREENSHOT_ANALYZER -> ScreenshotAnalyzerScreen(
                        bundle = bundle,
                        isAnalyzing = isAnalyzing,
                        analysisPhase = analysisPhase,
                        appCheckDiag = appCheckDiag,
                        onAnalyzeScreenshots = { urisWithStages, targetId, forceRescan ->
                            vm.importScreenshotUrisForDraft(urisWithStages, targetId, forceRescan) {
                                currentDest = GoldEdgeDestination.SCREENSHOT_REVIEW
                            }
                        },
                        onRetryAnalysis = {
                            vm.retryLastScreenshotAnalysis(forceRescan = true) {
                                currentDest = GoldEdgeDestination.SCREENSHOT_REVIEW
                            }
                        },
                        onCancelAnalysis = vm::cancelScreenshotAnalysis,
                        onContinueManually = {
                            vm.continueManuallyWithCurrentScreenshots {
                                currentDest = GoldEdgeDestination.SCREENSHOT_REVIEW
                            }
                        },
                        onOpenAppCheckSettings = {
                            vm.refreshAppCheckDebugTokenSnapshot()
                            navigateTo(GoldEdgeDestination.SETTINGS)
                        },
                        onResetPhase = vm::resetAnalysisPhase,
                        onAttachOnlyToExisting = { tradeId, uris, stage ->
                            vm.attachScreenshotsToExistingTrade(tradeId, uris, stage) {
                                vm.selectTradeForDetails(tradeId)
                                currentDest = GoldEdgeDestination.TRADE_DETAILS
                            }
                        },
                        onCancel = {
                            vm.resetAnalysisPhase()
                            navigateTo(GoldEdgeDestination.DASHBOARD)
                        },
                    )

                    GoldEdgeDestination.SCREENSHOT_REVIEW -> ScreenshotReviewScreen(
                        draft = analyzerDraft,
                        nextTradeCode = vm.generateNextTradeCode(),
                        strategies = bundle.strategies,
                        settings = bundle.settings,
                        lastStrategyName = bundle.appPreferences.lastSelectedStrategyName,
                        isSaving = isSaving,
                        onAddMoreScreenshots = { uris -> vm.addScreenshotsToCurrentDraft(uris) },
                        onRemoveScreenshot = vm::removeScreenshotFromDraft,
                        onAttachToDuplicateTrade = { existingId, shots ->
                            val target = bundle.allTrades.firstOrNull { it.id == existingId }
                            if (target != null) {
                                val merged = target.copy(
                                    screenshots = (target.screenshots + shots).distinctBy { it.sha256Hash.ifBlank { it.localPath } },
                                    screenshotUri = target.screenshotUri ?: shots.firstOrNull()?.localPath,
                                )
                                vm.saveTrade(merged, isEdit = true) { savedId ->
                                    vm.selectTradeForDetails(savedId)
                                    currentDest = GoldEdgeDestination.TRADE_DETAILS
                                }
                            }
                        },
                        onConfirmSaveTrade = { trade ->
                            vm.saveTrade(trade, isEdit = false) { savedId ->
                                vm.selectTradeForDetails(savedId)
                                currentDest = GoldEdgeDestination.TRADE_DETAILS
                            }
                        },
                        onCancel = {
                            vm.clearAnalyzerDraft()
                            navigateTo(GoldEdgeDestination.SCREENSHOT_ANALYZER)
                        },
                    )

                    GoldEdgeDestination.ADD_TRADE -> AddTradeScreen(
                        editingTrade = editingTrade,
                        nextTradeCode = vm.generateNextTradeCode(),
                        strategies = bundle.strategies,
                        settings = bundle.settings,
                        isSaving = isSaving,
                        onSaveTrade = { trade, isEdit, addAnother ->
                            vm.saveTrade(trade, isEdit) {
                                if (!addAnother) {
                                    navigateTo(GoldEdgeDestination.DASHBOARD)
                                }
                            }
                        },
                        onCancel = {
                            vm.startEditingTrade(null)
                            navigateTo(GoldEdgeDestination.DASHBOARD)
                        },
                    )

                    GoldEdgeDestination.TRADE_HISTORY -> TradeHistoryScreen(
                        bundle = bundle,
                        onSearchChange = vm::setSearchQuery,
                        onDateRangeChange = vm::setDateRange,
                        onStrategyChange = vm::setStrategyFilter,
                        onDirectionChange = vm::setDirectionFilter,
                        onAssetFilterChange = vm::setAssetFilter,
                        onSessionChange = vm::setSessionFilter,
                        onStatusChange = vm::setStatusFilter,
                        onSortChange = vm::setSortOption,
                        onResetFilters = vm::resetFilters,
                        onOpenTradeDetails = { trade ->
                            vm.selectTradeForDetails(trade.id)
                            currentDest = GoldEdgeDestination.TRADE_DETAILS
                        },
                        onEditTrade = { trade ->
                            vm.startEditingTrade(trade)
                            currentDest = GoldEdgeDestination.ADD_TRADE
                        },
                        onDeleteTrade = { vm.deleteTrade(it) },
                        onAddTrade = { navigateTo(GoldEdgeDestination.ADD_TRADE) },
                    )

                    GoldEdgeDestination.TRADE_DETAILS -> TradeDetailsScreen(
                        trade = bundle.allTrades.firstOrNull { it.id == selectedTradeId },
                        settings = bundle.settings,
                        isDemoMode = bundle.demoModeActive,
                        onBack = {
                            vm.selectTradeForDetails(null)
                            currentDest = GoldEdgeDestination.TRADE_HISTORY
                        },
                        onEditTrade = { trade ->
                            vm.startEditingTrade(trade)
                            currentDest = GoldEdgeDestination.ADD_TRADE
                        },
                        onDeleteTrade = { trade ->
                            vm.deleteTrade(trade) {
                                currentDest = GoldEdgeDestination.TRADE_HISTORY
                            }
                        },
                        onSavePartialExits = { trade, inputs ->
                            vm.savePartialExits(trade, inputs)
                        },
                        onAttachScreenshots = { tradeId, uris, stage ->
                            vm.attachScreenshotsToExistingTrade(tradeId, uris, stage)
                        },
                        onDeleteScreenshot = vm::deleteScreenshotAttachment,
                    )

                    GoldEdgeDestination.AI_COACH -> {
                        val coachSnapshot = remember(bundle.analytics.filteredTrades, bundle.strategies, bundle.settings) {
                            TradingIntelligenceEngine.computeCoachSnapshot(
                                trades = bundle.analytics.filteredTrades,
                                strategies = bundle.strategies,
                                settings = bundle.settings,
                            )
                        }
                        AiCoachScreen(
                            snapshot = coachSnapshot,
                            briefing = aiCoachBriefing,
                            isGeneratingBriefing = isGeneratingBriefing,
                            briefingError = aiCoachError,
                            onGenerateBriefing = vm::generateAiCoachBriefing,
                            onOpenHeatmap = { navigateTo(GoldEdgeDestination.PERFORMANCE_HEATMAP) },
                        )
                    }

                    GoldEdgeDestination.PERFORMANCE_HEATMAP -> PerformanceHeatmapScreen(
                        trades = bundle.analytics.filteredTrades,
                        settings = bundle.settings,
                        onOpenTradeDetails = { tradeId ->
                            vm.selectTradeForDetails(tradeId)
                            currentDest = GoldEdgeDestination.TRADE_DETAILS
                        },
                    )

                    GoldEdgeDestination.MORE_HUB -> MoreHubScreen(
                        bundle = bundle,
                        onNavigate = ::navigateTo,
                    )

                    GoldEdgeDestination.ANALYTICS -> AnalyticsScreen(
                        bundle = bundle,
                        onAddTrade = { navigateTo(GoldEdgeDestination.ADD_TRADE) },
                        onOpenTradeDetails = { tradeId ->
                            vm.selectTradeForDetails(tradeId)
                            currentDest = GoldEdgeDestination.TRADE_DETAILS
                        },
                    )

                    GoldEdgeDestination.TIME_ANALYSIS -> TimeAnalysisScreen(
                        bundle = bundle,
                        onSelectBucketMode = vm::setTimeBucketMode,
                        onAddTrade = { navigateTo(GoldEdgeDestination.ADD_TRADE) },
                    )

                    GoldEdgeDestination.DAY_ANALYSIS -> DayAnalysisScreen(
                        bundle = bundle,
                        onAddTrade = { navigateTo(GoldEdgeDestination.ADD_TRADE) },
                    )

                    GoldEdgeDestination.SESSION_ANALYSIS -> SessionAnalysisScreen(
                        bundle = bundle,
                        onEditSessionBoundaries = { navigateTo(GoldEdgeDestination.SETTINGS) },
                        onAddTrade = { navigateTo(GoldEdgeDestination.ADD_TRADE) },
                    )

                    GoldEdgeDestination.STREAK_ANALYSIS -> StreakAnalysisScreen(
                        bundle = bundle,
                        onChangeBreakevenMode = { mode ->
                            vm.saveSettings(bundle.settings.copy(breakevenMode = mode.name), showToast = false)
                        },
                        onAddTrade = { navigateTo(GoldEdgeDestination.ADD_TRADE) },
                    )

                    GoldEdgeDestination.DRAWDOWN_ANALYSIS -> DrawdownAnalysisScreen(
                        bundle = bundle,
                        onAddTrade = { navigateTo(GoldEdgeDestination.ADD_TRADE) },
                    )

                    GoldEdgeDestination.TRADING_CALENDAR -> TradingCalendarScreen(
                        bundle = bundle,
                        onEditTrade = { trade ->
                            vm.selectTradeForDetails(trade.id)
                            currentDest = GoldEdgeDestination.TRADE_DETAILS
                        },
                        onAddTrade = { navigateTo(GoldEdgeDestination.ADD_TRADE) },
                    )

                    GoldEdgeDestination.EQUITY_CURVE -> EquityCurveScreen(
                        bundle = bundle,
                        onDateRangeChange = vm::setDateRange,
                        onStrategyChange = vm::setStrategyFilter,
                        onDirectionChange = vm::setDirectionFilter,
                        onSessionChange = vm::setSessionFilter,
                        onResetFilters = vm::resetFilters,
                        onAddTrade = { navigateTo(GoldEdgeDestination.ADD_TRADE) },
                    )

                    GoldEdgeDestination.AI_AUTO_BACKTEST -> AutoBacktestScreen(
                        bundle = bundle,
                        onOpenPendingReview = { navigateTo(GoldEdgeDestination.PENDING_REVIEW) },
                        onOpenAppCheckSettings = {
                            vm.refreshAppCheckDebugTokenSnapshot()
                            navigateTo(GoldEdgeDestination.SETTINGS)
                        },
                        onShowMessage = vm::showMessage,
                    )

                    GoldEdgeDestination.PENDING_REVIEW -> PendingReviewScreen(
                        pendingItems = bundle.pendingReviews,
                        onConfirmAndSave = { pending, trade ->
                            vm.confirmPendingReview(pending, trade)
                        },
                        onReject = vm::rejectPendingReview,
                        onBack = { navigateTo(GoldEdgeDestination.AI_AUTO_BACKTEST) },
                    )

                    GoldEdgeDestination.STRATEGY_MANAGEMENT -> StrategyManagementScreen(
                        bundle = bundle,
                        onSaveStrategy = { vm.saveStrategy(it) },
                        onDeleteStrategy = vm::deleteStrategy,
                        onFilterByStrategy = { stratId, stratName ->
                            vm.setStrategyIdFilter(stratId, stratName)
                            navigateTo(GoldEdgeDestination.DASHBOARD)
                        },
                    )

                    GoldEdgeDestination.IMPORT_EXPORT -> ImportExportScreen(
                        bundle = bundle,
                        csvImportState = csvImportState,
                        isSaving = isSaving,
                        onParseCsvFile = vm::parseCsvFilePreview,
                        onUpdateCsvMapping = vm::updateCsvColumnMapping,
                        onClearCsvPreview = vm::clearCsvImportPreview,
                        onConfirmCsvPreviewImport = { vm.confirmCsvImport() },
                        onConfirmBackupRestore = vm::restoreFullBackup,
                        onShowMessage = vm::showMessage,
                    )

                    GoldEdgeDestination.SETTINGS -> SettingsScreen(
                        bundle = bundle,
                        storageStats = storageStats,
                        appCheckDiag = appCheckDiag,
                        hasPendingRetryScreenshots = hasPendingRetryShots,
                        onSaveSettings = { vm.saveSettings(it) },
                        onToggleDemoMode = vm::setDemoMode,
                        onToggleAiStrictMode = vm::updateAiStrictNoGuessing,
                        onToggleAiDuplicateCheck = vm::updateAiAutoDuplicateCheck,
                        onToggleReducedMotion = vm::updateReducedMotion,
                        onClearExtractionCache = vm::clearScreenshotExtractionCache,
                        onCleanupOrphanScreenshots = vm::cleanupOrphanScreenshots,
                        onOpenBackupRestore = { navigateTo(GoldEdgeDestination.IMPORT_EXPORT) },
                        onVerifyAppCheck = { vm.verifyAppCheck() },
                        onVerifyAndRetryGemini = {
                            vm.verifyAppCheckAndRetryGemini {
                                currentDest = GoldEdgeDestination.SCREENSHOT_REVIEW
                            }
                        },
                        onRefreshDebugTokenSnapshot = vm::refreshAppCheckDebugTokenSnapshot,
                        updateState = updateState,
                        onCheckForUpdates = { updateManager.checkForUpdates(silent = false) },
                        onRequestUpdateDownload = updateManager::requestDownloadConfirmation,
                        onConfirmUpdateDownload = updateManager::confirmAndDownload,
                        onDismissUpdateDownloadConfirm = updateManager::dismissDownloadConfirmation,
                        onCancelUpdateDownload = updateManager::cancelDownload,
                        onRetryUpdateDownload = updateManager::retryDownload,
                        onInstallVerifiedUpdate = { updateManager.installVerifiedUpdate(appContext) },
                        onOpenInstallPermission = { updateManager.openUnknownSourcesSettings(appContext) },
                        firebaseProjectId = vm.geminiProjectId,
                        isVerifyingGeminiConnection = isVerifyingGemini,
                        geminiConnectionBusyLabel = geminiBusyLabel,
                        onConnectGemini = vm::connectGemini,
                        onTestGeminiConnection = vm::testGeminiConnection,
                        onReconnectGemini = vm::reconnectGemini,
                        onDisconnectGemini = vm::disconnectGemini,
                        onShowMessage = vm::showMessage,
                    )
                }
            }

            if (isExpanded) {
                // Desktop / Tablet: Permanent Institutional Sidebar + Main Canvas
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .width(250.dp)
                            .fillMaxHeight(),
                    ) {
                        NavigationSidebarContent(
                            currentDest = currentDest,
                            tradeCount = bundle.allTrades.size,
                            onSelect = ::navigateTo,
                        )
                    }
                    Scaffold(
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        containerColor = MaterialTheme.colorScheme.background,
                        modifier = Modifier.weight(1f),
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            contentSlot()
                        }
                    }
                }
            } else {
                // Mobile: Full 14-section Navigation Drawer + Sleek Bottom Navigation Bar
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.width(280.dp),
                        ) {
                            NavigationSidebarContent(
                                currentDest = currentDest,
                                tradeCount = bundle.allTrades.size,
                                onSelect = ::navigateTo,
                            )
                        }
                    },
                ) {
                    Scaffold(
                        contentWindowInsets = WindowInsets.safeDrawing,
                        containerColor = MaterialTheme.colorScheme.background,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            TopAppBar(
                                title = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "GOLD EDGE",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = tradingColors.gold,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "· ${currentDest.label}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                navigationIcon = {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("open_nav_drawer_button"),
                                    ) {
                                        Icon(Icons.Filled.Menu, contentDescription = "Open navigation menu")
                                    }
                                },
                                actions = {
                                    IconButton(
                                        onClick = { navigateTo(GoldEdgeDestination.SCREENSHOT_ANALYZER) },
                                        modifier = Modifier.testTag("top_screenshot_analyzer_button"),
                                    ) {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = "Screenshot Analyzer", tint = tradingColors.gold)
                                    }
                                    IconButton(
                                        onClick = { navigateTo(GoldEdgeDestination.SETTINGS) },
                                        modifier = Modifier.testTag("top_settings_button"),
                                    ) {
                                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                ),
                            )
                        },
                        bottomBar = {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.navigationBars,
                            ) {
                                val quickTabs = listOf(
                                    GoldEdgeDestination.DASHBOARD,
                                    GoldEdgeDestination.TRADE_HISTORY,
                                    GoldEdgeDestination.AI_COACH,
                                    GoldEdgeDestination.ANALYTICS,
                                    GoldEdgeDestination.MORE_HUB,
                                )
                                quickTabs.forEach { tab ->
                                    val selected = currentDest == tab ||
                                        (tab == GoldEdgeDestination.MORE_HUB && currentDest !in quickTabs)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTo(tab) },
                                        icon = {
                                            Icon(
                                                imageVector = destinationIcon(tab),
                                                contentDescription = tab.label,
                                            )
                                        },
                                        label = {
                                            Text(tab.shortLabel, style = MaterialTheme.typography.labelSmall)
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = tradingColors.gold,
                                            selectedTextColor = tradingColors.gold,
                                            indicatorColor = tradingColors.goldContainer,
                                        ),
                                        modifier = Modifier.testTag("bottom_tab_${tab.name.lowercase()}"),
                                    )
                                }
                            }
                        },
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            contentSlot()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationSidebarContent(
    currentDest: GoldEdgeDestination,
    tradeCount: Int,
    onSelect: (GoldEdgeDestination) -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp, horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(id = R.drawable.gold_edge_icon_1796707887350),
                contentDescription = "Gold Edge icon",
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(9.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text("GOLD EDGE", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold, fontWeight = FontWeight.Bold)
                Text("XAUUSD · $tradeCount trades · IST", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = tradingColors.cardBorder, modifier = Modifier.padding(vertical = 8.dp))

        val groups = listOf(
            "COMMAND & INTELLIGENCE" to listOf(
                GoldEdgeDestination.DASHBOARD,
                GoldEdgeDestination.AI_AUTO_BACKTEST,
                GoldEdgeDestination.PENDING_REVIEW,
                GoldEdgeDestination.AI_COACH,
                GoldEdgeDestination.PERFORMANCE_HEATMAP,
                GoldEdgeDestination.SCREENSHOT_ANALYZER,
                GoldEdgeDestination.ADD_TRADE,
                GoldEdgeDestination.TRADE_HISTORY,
                GoldEdgeDestination.ANALYTICS,
            ),
            "EDGE & TIMING (IST)" to listOf(
                GoldEdgeDestination.TIME_ANALYSIS,
                GoldEdgeDestination.DAY_ANALYSIS,
                GoldEdgeDestination.SESSION_ANALYSIS,
                GoldEdgeDestination.STREAK_ANALYSIS,
            ),
            "RISK & CURVES" to listOf(
                GoldEdgeDestination.EQUITY_CURVE,
                GoldEdgeDestination.DRAWDOWN_ANALYSIS,
                GoldEdgeDestination.TRADING_CALENDAR,
            ),
            "WORKSPACE" to listOf(
                GoldEdgeDestination.STRATEGY_MANAGEMENT,
                GoldEdgeDestination.IMPORT_EXPORT,
                GoldEdgeDestination.SETTINGS,
            ),
        )

        groups.forEach { (groupTitle, items) ->
            Text(
                text = groupTitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp),
            )
            items.forEach { dest ->
                NavigationDrawerItem(
                    label = { Text(dest.label, style = MaterialTheme.typography.bodyMedium) },
                    selected = currentDest == dest,
                    onClick = { onSelect(dest) },
                    icon = { Icon(destinationIcon(dest), contentDescription = null, modifier = Modifier.size(20.dp)) },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = tradingColors.goldContainer,
                        selectedIconColor = tradingColors.gold,
                        selectedTextColor = tradingColors.gold,
                    ),
                    modifier = Modifier
                        .height(46.dp)
                        .testTag("nav_item_${dest.name.lowercase()}"),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

private fun destinationIcon(dest: GoldEdgeDestination): ImageVector = when (dest) {
    GoldEdgeDestination.DASHBOARD -> Icons.Filled.Home
    GoldEdgeDestination.SCREENSHOT_ANALYZER -> Icons.Filled.AutoAwesome
    GoldEdgeDestination.SCREENSHOT_REVIEW -> Icons.Filled.FactCheck
    GoldEdgeDestination.ADD_TRADE -> Icons.Filled.AddCircle
    GoldEdgeDestination.TRADE_HISTORY -> Icons.Filled.History
    GoldEdgeDestination.TRADE_DETAILS -> Icons.Filled.ReceiptLong
    GoldEdgeDestination.AI_COACH -> Icons.Filled.Psychology
    GoldEdgeDestination.PERFORMANCE_HEATMAP -> Icons.Filled.GridView
    GoldEdgeDestination.ANALYTICS -> Icons.Filled.Analytics
    GoldEdgeDestination.MORE_HUB -> Icons.Filled.MoreHoriz
    GoldEdgeDestination.TIME_ANALYSIS -> Icons.Filled.Schedule
    GoldEdgeDestination.DAY_ANALYSIS -> Icons.Filled.DateRange
    GoldEdgeDestination.SESSION_ANALYSIS -> Icons.Filled.Public
    GoldEdgeDestination.STREAK_ANALYSIS -> Icons.Filled.LocalFireDepartment
    GoldEdgeDestination.DRAWDOWN_ANALYSIS -> Icons.Filled.TrendingDown
    GoldEdgeDestination.TRADING_CALENDAR -> Icons.Filled.CalendarMonth
    GoldEdgeDestination.EQUITY_CURVE -> Icons.Filled.ShowChart
    GoldEdgeDestination.AI_AUTO_BACKTEST -> Icons.Filled.ScreenShare
    GoldEdgeDestination.PENDING_REVIEW -> Icons.Filled.FactCheck
    GoldEdgeDestination.STRATEGY_MANAGEMENT -> Icons.Filled.Layers
    GoldEdgeDestination.IMPORT_EXPORT -> Icons.Filled.ImportExport
    GoldEdgeDestination.SETTINGS -> Icons.Filled.Settings
}
