package com.example.autobacktest

import com.example.model.AssetType
import com.example.model.FieldProvenance

enum class AutoBacktestStatus(val label: String) {
    IDLE("Idle"),
    REQUESTING_PERMISSION("Requesting Permission"),
    RUNNING("Monitoring Live"),
    PAUSED("Paused"),
    STOPPED("Stopped"),
    ERROR("Error"),
}

enum class ScreenEventType(val label: String) {
    NO_CHANGE("No Relevant Change"),
    CHART_VIEW("Chart View"),
    POSSIBLE_ENTRY("Possible Entry"),
    OPEN_POSITION("Open Position"),
    CLOSED_RESULT("Closed Trade Result"),
    OTHER("Non-Trading Screen"),
}

enum class ActivityLogLevel {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

data class ActivityLogEntry(
    val id: String,
    val timestampMillis: Long,
    val timeLabelIst: String,
    val message: String,
    val level: ActivityLogLevel = ActivityLogLevel.INFO,
)

data class LiveScreenAnalysisResult(
    val screenEventType: ScreenEventType = ScreenEventType.OTHER,
    val isRelevantTradingScreen: Boolean = false,
    val assetTypeDetected: AssetType? = null,
    val symbol: String? = null,
    val direction: String? = null,
    val resultStatus: String? = null, // WIN, LOSS, BREAKEVEN, OPEN, UNKNOWN
    val tradeClassification: String? = null,
    val entryPrice: Double? = null,
    val exitPrice: Double? = null,
    val targetPrice: Double? = null,
    val stopLoss: Double? = null,
    val entryDateText: String? = null,
    val entryTimeText: String? = null,
    val exitDateText: String? = null,
    val exitTimeText: String? = null,
    val riskRewardText: String? = null,
    val actualPnl: Double? = null,
    val positionSize: Double? = null,
    val isClosedEvidenceConfirmed: Boolean = false,
    val closedEvidenceReason: String = "",
    val partialExitDetected: Boolean = false,
    val breakEvenDetected: Boolean = false,
    val confidence: Double = 0.0,
    val notes: String = "",
    val fieldProvenance: Map<String, FieldProvenance> = emptyMap(),
    val conflictNotes: List<String> = emptyList(),
    val modelUsed: String = "",
    val rawJsonPayload: String = "",
)

data class AutoBacktestSessionStats(
    val detectedTrades: Int = 0,
    val verifiedTrades: Int = 0,
    val savedTrades: Int = 0,
    val pendingReviewTrades: Int = 0,
    val duplicatesSkipped: Int = 0,
    val framesCaptured: Int = 0,
    val framesSkippedStatic: Int = 0,
    val framesAnalyzedByGemini: Int = 0,
    val sessionStartedMillis: Long = 0L,
    val elapsedSeconds: Long = 0L,
)

data class AutoBacktestUiState(
    val status: AutoBacktestStatus = AutoBacktestStatus.IDLE,
    val selectedAsset: AssetType = AssetType.BTC,
    val selectedStrategyId: String = "",
    val selectedStrategyName: String = "",
    val screenCaptureActive: Boolean = false,
    val geminiConnectedLabel: String = "Idle",
    val geminiLastError: String? = null,
    val isOfflineQueued: Boolean = false,
    val retryQueueCount: Int = 0,
    val currentOpenContextSummary: String = "",
    val lastCapturedFrameTimeIst: String = "—",
    val lastAnalysisTimeIst: String = "—",
    val stats: AutoBacktestSessionStats = AutoBacktestSessionStats(),
    val activityLog: List<ActivityLogEntry> = emptyList(),
)
