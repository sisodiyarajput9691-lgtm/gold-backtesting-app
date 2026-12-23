package com.example.autobacktest

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.analytics.IstTimeEngine
import com.example.data.GoldEdgeRepository
import com.example.data.local.GoldEdgeDatabase
import com.example.model.AssetType
import com.example.model.AutoBacktestRetryEvent
import com.example.model.PendingReviewTrade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Authoritative runtime coordinator for AI Auto Backtesting.
 *
 * Manages:
 * - Honest live state & real timestamped IST (12-hour AM/PM) activity log
 * - Visual change detection + SHA-256 deduplication before invoking Gemini
 * - Strict closed-evidence validation & BTC fixed 1:2 enforcement
 * - Idempotent Room saving & Pending Review persistence
 * - Persistent offline retry queue saved in app-private storage + Room v6
 */
object AutoBacktestEngine {

    private const val TAG = "AutoBacktestEngine"
    private const val MAX_LOG_ENTRIES = 120
    private const val MAX_RETRY_ATTEMPTS = 5

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val processingMutex = Mutex()

    private val _uiState = MutableStateFlow(AutoBacktestUiState())
    val uiState: StateFlow<AutoBacktestUiState> = _uiState.asStateFlow()

    private val changeDetector = FrameChangeDetector()
    private val frameAnalyzer = GeminiLiveFrameAnalyzer()
    private var repository: GoldEdgeRepository? = null
    private var appContext: Context? = null
    private var timerJob: Job? = null
    private var retryJob: Job? = null

    fun ensureInitialized(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            repository = GoldEdgeRepository(GoldEdgeDatabase.getInstance(context.applicationContext))
            scope.launch {
                val queued = repository?.getRetryEvents().orEmpty()
                _uiState.update { it.copy(retryQueueCount = queued.size) }
            }
        }
    }

    fun selectAssetAndStrategy(asset: AssetType, strategyId: String, strategyName: String) {
        val safeAsset = if (asset == AssetType.ALL) AssetType.BTC else asset
        _uiState.update {
            it.copy(
                selectedAsset = safeAsset,
                selectedStrategyId = strategyId,
                selectedStrategyName = strategyName,
            )
        }
    }

    fun onPermissionRequestStarted() {
        _uiState.update {
            it.copy(status = AutoBacktestStatus.REQUESTING_PERMISSION)
        }
        appendLog("Requesting Android screen capture permission...", ActivityLogLevel.INFO)
    }

    fun onPermissionDenied() {
        _uiState.update {
            it.copy(
                status = AutoBacktestStatus.IDLE,
                screenCaptureActive = false,
            )
        }
        appendLog("Screen capture permission was denied by user.", ActivityLogLevel.WARNING)
    }

    fun onSessionStarted(context: Context) {
        ensureInitialized(context)
        changeDetector.reset()
        val now = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                status = AutoBacktestStatus.RUNNING,
                screenCaptureActive = true,
                geminiConnectedLabel = "Ready (Firebase AI)",
                geminiLastError = null,
                currentOpenContextSummary = "",
                stats = AutoBacktestSessionStats(sessionStartedMillis = now),
            )
        }
        appendLog(
            "Screen monitoring started (${_uiState.value.selectedAsset.shortLabel} · ${_uiState.value.selectedStrategyName.ifBlank { "Auto Strategy" }})",
            ActivityLogLevel.SUCCESS,
        )
        startSessionTimer()
        startRetryLoop()
    }

    fun onSessionPaused() {
        if (_uiState.value.status != AutoBacktestStatus.RUNNING) return
        _uiState.update { it.copy(status = AutoBacktestStatus.PAUSED) }
        appendLog("Monitoring paused — screen frames ignored until resumed.", ActivityLogLevel.WARNING)
    }

    fun onSessionResumed() {
        if (_uiState.value.status != AutoBacktestStatus.PAUSED) return
        _uiState.update { it.copy(status = AutoBacktestStatus.RUNNING) }
        appendLog("Monitoring resumed.", ActivityLogLevel.SUCCESS)
    }

    fun onSessionStopped(reason: String = "Stopped by user") {
        timerJob?.cancel()
        timerJob = null
        retryJob?.cancel()
        retryJob = null
        _uiState.update {
            it.copy(
                status = AutoBacktestStatus.STOPPED,
                screenCaptureActive = false,
            )
        }
        appendLog("Auto backtesting stopped: $reason", ActivityLogLevel.INFO)
    }

    fun onCaptureError(message: String) {
        timerJob?.cancel()
        timerJob = null
        _uiState.update {
            it.copy(
                status = AutoBacktestStatus.ERROR,
                screenCaptureActive = false,
                geminiLastError = message,
            )
        }
        appendLog("Capture error: $message", ActivityLogLevel.ERROR)
    }

    /**
     * Evaluates a captured frame asynchronously. Skips static/duplicate frames locally
     * before calling Gemini AI Logic.
     */
    fun submitCapturedFrame(bitmap: Bitmap) {
        val current = _uiState.value
        if (current.status != AutoBacktestStatus.RUNNING) {
            if (!bitmap.isRecycled) bitmap.recycle()
            return
        }

        val now = System.currentTimeMillis()
        val nowTimeIst = IstTimeEngine.formatStoredTime12Hour(IstTimeEngine.fromEpochMillis(now).timeString)

        val luminanceGrid = try {
            changeDetector.extractLuminanceGrid(bitmap)
        } catch (e: Exception) {
            if (!bitmap.isRecycled) bitmap.recycle()
            return
        }

        val decision = changeDetector.evaluateFrame(luminanceGrid, now)
        if (!decision.shouldAnalyze) {
            _uiState.update {
                it.copy(
                    lastCapturedFrameTimeIst = nowTimeIst,
                    stats = it.stats.copy(
                        framesCaptured = it.stats.framesCaptured + 1,
                        framesSkippedStatic = it.stats.framesSkippedStatic + 1,
                    ),
                )
            }
            if (!bitmap.isRecycled) bitmap.recycle()
            return
        }

        _uiState.update {
            it.copy(
                lastCapturedFrameTimeIst = nowTimeIst,
                stats = it.stats.copy(framesCaptured = it.stats.framesCaptured + 1),
            )
        }

        if (!processingMutex.tryLock()) {
            // Avoid piling up concurrent Gemini calls
            if (!bitmap.isRecycled) bitmap.recycle()
            return
        }

        scope.launch {
            try {
                analyzeAndProcessBitmap(bitmap, decision.signatureHash, now)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
                processingMutex.unlock()
            }
        }
    }

    private suspend fun analyzeAndProcessBitmap(
        bitmap: Bitmap,
        frameSha: String,
        capturedAtMillis: Long,
        existingRetryId: String? = null,
    ) {
        val state = _uiState.value
        val repo = repository ?: return
        val savedShotPath = persistFrameSnapshot(bitmap, frameSha)

        _uiState.update {
            it.copy(geminiConnectedLabel = "Analyzing frame...")
        }

        try {
            val result = frameAnalyzer.analyzeFrame(
                bitmap = bitmap,
                selectedAsset = state.selectedAsset,
                strategyName = state.selectedStrategyName,
                sessionContextSummary = state.currentOpenContextSummary,
            )

            val doneTimeIst = IstTimeEngine.formatStoredTime12Hour(
                IstTimeEngine.fromEpochMillis(System.currentTimeMillis()).timeString
            )

            _uiState.update {
                it.copy(
                    geminiConnectedLabel = "Connected (${result.modelUsed})",
                    geminiLastError = null,
                    isOfflineQueued = false,
                    lastAnalysisTimeIst = doneTimeIst,
                    stats = it.stats.copy(framesAnalyzedByGemini = it.stats.framesAnalyzedByGemini + 1),
                )
            }

            if (existingRetryId != null) {
                repo.deleteRetryEvent(existingRetryId)
                refreshRetryQueueCount()
            }

            handleAnalysisResult(result, savedShotPath, capturedAtMillis)
        } catch (e: GeminiLiveAnalysisException) {
            _uiState.update {
                it.copy(
                    geminiConnectedLabel = if (e.isAuthOrAppCheckError) "Auth Error (403)" else "Disconnected / Retrying",
                    geminiLastError = e.message,
                    isOfflineQueued = e.isTransientNetworkOrRateLimit,
                )
            }
            if (e.isTransientNetworkOrRateLimit && savedShotPath != null && existingRetryId == null) {
                repo.enqueueRetryEvent(
                    AutoBacktestRetryEvent(
                        id = UUID.randomUUID().toString(),
                        frameSha256 = frameSha,
                        assetType = state.selectedAsset.code,
                        strategyId = state.selectedStrategyId,
                        strategyName = state.selectedStrategyName,
                        screenshotLocalPath = savedShotPath,
                        sessionContextSummary = state.currentOpenContextSummary,
                        attemptCount = 0,
                        lastError = e.message.orEmpty(),
                        createdAtMillis = capturedAtMillis,
                    )
                )
                refreshRetryQueueCount()
                appendLog("Offline/network issue — frame queued for retry.", ActivityLogLevel.WARNING)
            } else {
                appendLog(e.message ?: "Gemini frame analysis failed", ActivityLogLevel.ERROR)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unexpected live analysis failure", e)
            appendLog("Analysis failed: ${e.message?.take(90) ?: "Unknown"}", ActivityLogLevel.ERROR)
        }
    }

    private suspend fun handleAnalysisResult(
        result: LiveScreenAnalysisResult,
        screenshotPath: String?,
        capturedAtMillis: Long,
    ) {
        val state = _uiState.value
        val repo = repository ?: return

        val existingTrades = repo.observeTrades().first()
        val existingPending = repo.observePendingReviews().first()
        val knownFingerprints = buildSet {
            existingTrades.forEach { if (it.uniqueFingerprint.isNotBlank()) add(it.uniqueFingerprint) }
            existingPending.forEach { if (it.uniqueFingerprint.isNotBlank()) add(it.uniqueFingerprint) }
        }

        val decision = AutoBacktestValidator.evaluate(
            result = result,
            selectedAsset = state.selectedAsset,
            strategyId = state.selectedStrategyId,
            strategyName = state.selectedStrategyName,
            existingFingerprints = knownFingerprints,
            screenshotPath = screenshotPath,
            nowEpochMillis = capturedAtMillis,
        )

        when (decision) {
            TradeValidationDecision.IgnoreNonTrade -> {
                if (result.screenEventType == ScreenEventType.CHART_VIEW) {
                    appendLog("Chart view scanned (${result.symbol ?: state.selectedAsset.shortLabel}) — no closed trade event.", ActivityLogLevel.INFO)
                }
            }
            TradeValidationDecision.IgnoreOpenTrade -> {
                val contextNote = "${result.symbol ?: state.selectedAsset.shortLabel} ${result.direction ?: ""} open @ ${result.entryPrice ?: "—"}"
                _uiState.update { it.copy(currentOpenContextSummary = contextNote.trim()) }
                appendLog("Open trade tracked: $contextNote (waiting for closed result)", ActivityLogLevel.INFO)
            }
            is TradeValidationDecision.DuplicateSkipped -> {
                _uiState.update {
                    it.copy(stats = it.stats.copy(duplicatesSkipped = it.stats.duplicatesSkipped + 1))
                }
                appendLog("Duplicate trade skipped (${result.symbol ?: state.selectedAsset.shortLabel})", ActivityLogLevel.WARNING)
            }
            is TradeValidationDecision.NeedsPendingReview -> {
                val savedId = repo.savePendingReview(decision.pending).getOrNull()
                if (savedId != null) {
                    _uiState.update {
                        it.copy(
                            stats = it.stats.copy(
                                detectedTrades = it.stats.detectedTrades + 1,
                                pendingReviewTrades = it.stats.pendingReviewTrades + 1,
                            )
                        )
                    }
                    appendLog("Queued for review: ${decision.pending.instrument} — ${decision.reason}", ActivityLogLevel.WARNING)
                } else {
                    _uiState.update {
                        it.copy(stats = it.stats.copy(duplicatesSkipped = it.stats.duplicatesSkipped + 1))
                    }
                }
            }
            is TradeValidationDecision.VerifiedReadyToSave -> {
                val savedId = repo.saveValidatedAutoTrade(decision.trade).getOrNull()
                if (savedId != null) {
                    _uiState.update {
                        it.copy(
                            currentOpenContextSummary = "",
                            stats = it.stats.copy(
                                detectedTrades = it.stats.detectedTrades + 1,
                                verifiedTrades = it.stats.verifiedTrades + 1,
                                savedTrades = it.stats.savedTrades + 1,
                            ),
                        )
                    }
                    val t = decision.trade
                    val rrTag = if (t.assetTypeEnum() == AssetType.BTC) " (${t.riskRewardDisplay})" else ""
                    appendLog("Saved trade: ${t.instrument} ${t.direction} ${t.status}$rrTag", ActivityLogLevel.SUCCESS)
                } else {
                    _uiState.update {
                        it.copy(stats = it.stats.copy(duplicatesSkipped = it.stats.duplicatesSkipped + 1))
                    }
                    appendLog("Duplicate trade prevented atomically (${decision.trade.instrument})", ActivityLogLevel.WARNING)
                }
            }
        }
    }

    fun triggerManualRetryQueueFlush() {
        scope.launch {
            flushRetryQueueOnce()
        }
    }

    private fun startRetryLoop() {
        retryJob?.cancel()
        retryJob = scope.launch {
            while (isActive) {
                delay(20_000L)
                if (_uiState.value.status == AutoBacktestStatus.RUNNING) {
                    flushRetryQueueOnce()
                }
            }
        }
    }

    private suspend fun flushRetryQueueOnce() {
        val repo = repository ?: return
        val queued = repo.getRetryEvents()
        if (queued.isEmpty()) {
            _uiState.update { it.copy(retryQueueCount = 0) }
            return
        }
        val item = queued.first()
        if (item.attemptCount >= MAX_RETRY_ATTEMPTS) {
            repo.deleteRetryEvent(item.id)
            refreshRetryQueueCount()
            appendLog("Dropped retry frame after $MAX_RETRY_ATTEMPTS failed attempts.", ActivityLogLevel.ERROR)
            return
        }
        val file = File(item.screenshotLocalPath)
        if (!file.exists()) {
            repo.deleteRetryEvent(item.id)
            refreshRetryQueueCount()
            return
        }
        if (!processingMutex.tryLock()) return
        try {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return
            try {
                repo.updateRetryEvent(item.copy(attemptCount = item.attemptCount + 1))
                analyzeAndProcessBitmap(bitmap, item.frameSha256, item.createdAtMillis, existingRetryId = item.id)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        } finally {
            processingMutex.unlock()
        }
    }

    private suspend fun refreshRetryQueueCount() {
        val count = repository?.getRetryEvents()?.size ?: 0
        _uiState.update { it.copy(retryQueueCount = count) }
    }

    private fun startSessionTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val st = _uiState.value
                if (st.status == AutoBacktestStatus.RUNNING && st.stats.sessionStartedMillis > 0L) {
                    val elapsed = ((System.currentTimeMillis() - st.stats.sessionStartedMillis) / 1000L).coerceAtLeast(0L)
                    _uiState.update { it.copy(stats = it.stats.copy(elapsedSeconds = elapsed)) }
                }
            }
        }
    }

    private fun persistFrameSnapshot(bitmap: Bitmap, sha: String): String? {
        val ctx = appContext ?: return null
        return try {
            val dir = File(ctx.filesDir, "autobacktest_frames").apply { mkdirs() }
            val file = File(dir, "frame_${sha.take(12)}.jpg")
            if (!file.exists()) {
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
            }
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun appendLog(message: String, level: ActivityLogLevel) {
        val now = System.currentTimeMillis()
        val timeIst = IstTimeEngine.formatStoredTime12Hour(IstTimeEngine.fromEpochMillis(now).timeString)
        val entry = ActivityLogEntry(
            id = UUID.randomUUID().toString(),
            timestampMillis = now,
            timeLabelIst = timeIst,
            message = message,
            level = level,
        )
        _uiState.update { current ->
            val updated = (listOf(entry) + current.activityLog).take(MAX_LOG_ENTRIES)
            current.copy(activityLog = updated)
        }
    }

    fun clearLogs() {
        _uiState.update { it.copy(activityLog = emptyList()) }
    }
}
