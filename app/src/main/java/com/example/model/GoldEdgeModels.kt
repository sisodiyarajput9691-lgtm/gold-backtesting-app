package com.example.model

import kotlin.math.abs

enum class AssetType(val code: String, val label: String, val shortLabel: String) {
    ALL("ALL", "All Assets", "All"),
    GOLD("GOLD", "Gold / XAUUSD", "Gold"),
    BTC("BTC", "BTC / Bitcoin", "BTC");

    companion object {
        fun fromString(raw: String?): AssetType {
            val upper = raw?.trim()?.uppercase() ?: ""
            return when {
                upper == "BTC" || upper.contains("BTC") || upper.contains("BITCOIN") -> BTC
                upper == "ALL" || upper == "ALL_ASSETS" -> ALL
                else -> GOLD
            }
        }

        fun inferFromInstrument(instrument: String?): AssetType {
            val upper = instrument?.trim()?.uppercase() ?: ""
            return if (upper.contains("BTC") || upper.contains("XBT") || upper.contains("BITCOIN")) BTC else GOLD
        }
    }
}

enum class FieldProvenance(val label: String) {
    EXTRACTED("Extracted"),
    CALCULATED("Calculated"),
    UNCERTAIN("Uncertain"),
    CONFLICT("Conflict"),
    MISSING("Missing");

    companion object {
        fun fromString(raw: String?): FieldProvenance =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MISSING
    }
}

enum class TradeDirection(val label: String) {
    BUY("BUY"),
    SELL("SELL");

    companion object {
        fun fromString(raw: String?): TradeDirection =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: BUY
    }
}

enum class TradeStatus(val label: String) {
    WIN("Win"),
    LOSS("Loss"),
    BREAKEVEN("Breakeven");

    companion object {
        fun fromString(raw: String?): TradeStatus {
            val cleaned = raw?.trim()?.uppercase() ?: ""
            return when {
                cleaned == "WIN" || cleaned == "W" || cleaned == "PROFIT" || cleaned == "P" -> WIN
                cleaned == "LOSS" || cleaned == "L" -> LOSS
                cleaned == "BREAKEVEN" || cleaned == "BE" || cleaned == "BREAK_EVEN" || cleaned == "BREAK EVEN" -> BREAKEVEN
                else -> entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: BREAKEVEN
            }
        }
    }
}

/**
 * 9-category institutional trade classification supporting User's Partial Profit + Break Even rule,
 * multi-leg partial management, open positions, and honest unknown states.
 */
enum class TradeClassification(
    val label: String,
    val shortBadge: String,
) {
    WIN("Win", "WIN"),
    LOSS("Loss", "LOSS"),
    BREAK_EVEN("Break Even", "BREAK EVEN"),
    PARTIAL_PROFIT_BREAK_EVEN("Partial Profit + Break Even", "PARTIAL + BE"),
    PARTIAL_PROFIT_WIN("Partial Profit + Win", "PARTIAL + WIN"),
    PARTIAL_PROFIT_LOSS("Partial Profit + Loss", "PARTIAL + LOSS"),
    PARTIAL_LOSS("Partial Loss", "PARTIAL LOSS"),
    OPEN("Open", "OPEN"),
    UNKNOWN("Unknown", "UNKNOWN");

    fun isBreakEvenCategory(): Boolean =
        this == BREAK_EVEN || this == PARTIAL_PROFIT_BREAK_EVEN

    fun isResolvedClosed(): Boolean =
        this != OPEN && this != UNKNOWN

    fun strategyBucket(): TradeStatus? = when (this) {
        WIN, PARTIAL_PROFIT_WIN -> TradeStatus.WIN
        LOSS, PARTIAL_PROFIT_LOSS, PARTIAL_LOSS -> TradeStatus.LOSS
        BREAK_EVEN, PARTIAL_PROFIT_BREAK_EVEN -> TradeStatus.BREAKEVEN
        OPEN, UNKNOWN -> null
    }

    companion object {
        fun fromString(raw: String?): TradeClassification? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim().uppercase()
                .replace("+", "_")
                .replace(" ", "_")
                .replace("__", "_")
            return when (cleaned) {
                "WIN" -> WIN
                "LOSS" -> LOSS
                "BREAK_EVEN", "BREAKEVEN", "BE" -> BREAK_EVEN
                "PARTIAL_PROFIT_BREAK_EVEN", "PARTIAL_PROFIT_BE", "PARTIAL_BE" -> PARTIAL_PROFIT_BREAK_EVEN
                "PARTIAL_PROFIT_WIN" -> PARTIAL_PROFIT_WIN
                "PARTIAL_PROFIT_LOSS" -> PARTIAL_PROFIT_LOSS
                "PARTIAL_LOSS" -> PARTIAL_LOSS
                "OPEN" -> OPEN
                "UNKNOWN" -> UNKNOWN
                else -> entries.firstOrNull { it.name == cleaned }
            }
        }
    }
}

enum class TradeLifecycleStatus(val label: String) {
    OPEN("Open"),
    PARTIALLY_CLOSED("Partially Closed"),
    CLOSED("Closed"),
    BREAK_EVEN("Break Even");

    companion object {
        fun fromString(raw: String?): TradeLifecycleStatus {
            val cleaned = raw?.trim()?.uppercase()?.replace(" ", "_") ?: ""
            return entries.firstOrNull { it.name == cleaned } ?: CLOSED
        }
    }
}

enum class ScreenshotStage(val label: String) {
    SETUP("Setup Screenshot"),
    ENTRY("Entry Screenshot"),
    MANAGEMENT("Management Screenshot"),
    PARTIAL_EXIT("Partial Exit Screenshot"),
    FINAL_EXIT("Final Exit Screenshot"),
    RESULT("Result Screenshot"),
    UNKNOWN("Unclassified");

    companion object {
        fun fromString(raw: String?): ScreenshotStage {
            val cleaned = raw?.trim()?.uppercase()?.replace(" ", "_") ?: ""
            return when {
                cleaned == "SETUP" || cleaned.contains("SETUP") -> SETUP
                cleaned == "ENTRY" || cleaned.contains("ENTRY") -> ENTRY
                cleaned == "MANAGEMENT" || cleaned.contains("MANAGE") -> MANAGEMENT
                cleaned == "PARTIAL_EXIT" || cleaned.contains("PARTIAL") -> PARTIAL_EXIT
                cleaned == "FINAL_EXIT" || cleaned.contains("FINAL_EXIT") -> FINAL_EXIT
                cleaned == "RESULT" || cleaned.contains("RESULT") -> RESULT
                else -> entries.firstOrNull { it.name == cleaned } ?: SETUP
            }
        }
    }
}

enum class SessionKey(val code: String, val label: String) {
    ASIA("ASIA", "Asian Session"),
    LONDON("LONDON", "London Session"),
    NEW_YORK("NEW_YORK", "New York Session"),
    CUSTOM("CUSTOM", "Custom Session");

    companion object {
        fun fromString(raw: String?): SessionKey {
            val upper = raw?.trim()?.uppercase() ?: ""
            return when {
                upper.contains("ASIA") -> ASIA
                upper.contains("LONDON") -> LONDON
                upper.contains("NEW") || upper == "NY" -> NEW_YORK
                else -> CUSTOM
            }
        }
    }
}

enum class TimeBucketMode(val label: String) {
    HOURLY("Hourly (60m)"),
    HALF_HOUR("30-Minute"),
    CUSTOM("Custom");

    companion object {
        fun fromString(raw: String?): TimeBucketMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: HOURLY
    }
}

enum class BreakevenMode(val label: String, val description: String) {
    BREAK_STREAK("Break Streak", "Breakeven resets both winning and losing streaks"),
    IGNORE("Ignore Breakeven", "Streaks continue uninterrupted across breakeven trades"),
    SEPARATE("Separate Result", "Track breakeven runs independently while breaking W/L streaks");

    companion object {
        fun fromString(raw: String?): BreakevenMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: IGNORE
    }
}

enum class WinRateDenominatorMode(val label: String, val description: String) {
    EXCLUDE_BREAKEVEN("Exclude Breakevens", "Win Rate = Wins / (Wins + Losses) × 100"),
    ALL_TRADES("All Resolved Trades", "Denominator = Wins + Losses + Breakevens");

    companion object {
        fun fromString(raw: String?): WinRateDenominatorMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: EXCLUDE_BREAKEVEN
    }
}

enum class DateRangeFilter(val label: String) {
    ALL_TIME("All Time"),
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    LAST_7_DAYS("Last 7 Days"),
    LAST_30_DAYS("Last 30 Days"),
    THIS_MONTH("This Month"),
    PREVIOUS_MONTH("Prev Month"),
    LAST_90_DAYS("Last 90 Days"),
    CUSTOM("Custom"),
}

enum class TradeSortOption(val label: String) {
    NEWEST("Newest First"),
    OLDEST("Oldest First"),
    HIGHEST_PNL("Highest P&L"),
    LOWEST_PNL("Lowest P&L"),
    HIGHEST_R("Highest R"),
}

/**
 * Individual exit transaction belonging to a single Trade lifecycle.
 * Supports multiple partial exits with independent exit prices, closed volumes, BE flags, and R contributions.
 */
data class TradeExit(
    val id: String = "",
    val tradeId: String = "",
    val sequenceOrder: Int = 1,
    val closedVolume: Double = 0.0,       // Volume closed in this exit (in same units as initialPositionSize)
    val closedFraction: Double = 0.0,     // closedVolume / initialPositionSize (0.0 .. 1.0)
    val exitPrice: Double = 0.0,
    val exitEpochMillis: Long = 0L,
    val exitDateIst: String = "",
    val exitTimeIst: String = "00:00:00", // Canonical HH:mm:ss stored in IST
    val individualExitR: Double = 0.0,    // R multiple of this leg relative to original initial risk
    val weightedRContribution: Double = 0.0, // closedFraction * individualExitR
    val realizedPnl: Double = 0.0,
    val exitReason: String = "",          // e.g., "1:1 Partial", "TP Hit", "SL Hit", "BE SL Hit", "Manual Close"
    val auditNote: String = "",           // Audit trail for manual adjustments
    val isBreakEvenExit: Boolean = false, // True when this leg closed at Break Even Stop Loss
    val exitType: String = "",            // PARTIAL_PROFIT, BREAK_EVEN_SL, TAKE_PROFIT, STOP_LOSS, TRAILING_SL, MANUAL
    val createdAtMillis: Long = 0L,
)

/**
 * App-private screenshot attachment linked to a single Trade lifecycle.
 */
data class TradeScreenshot(
    val id: String = "",
    val tradeId: String = "",
    val localPath: String = "",           // App-private file path or URI
    val stage: String = ScreenshotStage.SETUP.name,
    val sha256Hash: String = "",          // Content hash for duplicate detection
    val mimeType: String = "image/png",
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val fileSizeBytes: Long = 0L,
    val caption: String = "",
    val createdAtMillis: Long = 0L,
) {
    fun stageEnum(): ScreenshotStage = ScreenshotStage.fromString(stage)
}

/**
 * Immutable audit record preserving the original raw AI extraction payload for a trade.
 */
data class ExtractionRecord(
    val id: String = "",
    val tradeId: String = "",
    val screenshotId: String = "",
    val modelUsed: String = "",
    val passCount: Int = 1,
    val rawJsonPayload: String = "",
    val extractedFieldsCount: Int = 0,
    val calculatedFieldsCount: Int = 0,
    val missingFieldsCount: Int = 0,
    val conflictCount: Int = 0,
    val createdAtMillis: Long = 0L,
)

/**
 * Structured trade note entry (entry analysis, management note, post-trade review).
 */
data class TradeNoteItem(
    val id: String = "",
    val tradeId: String = "",
    val category: String = "GENERAL", // GENERAL, ENTRY, MANAGEMENT, EXIT, PSYCHOLOGY
    val content: String = "",
    val createdAtMillis: Long = 0L,
)

data class Trade(
    val id: String = "",
    val tradeCode: String = "",
    val instrument: String = "XAUUSD",
    val strategyId: String = "",
    val strategyName: String = "Trader Casa",
    val setupName: String = "",
    val timeframe: String = "M15",
    val direction: String = TradeDirection.BUY.name,
    val status: String = TradeStatus.WIN.name,
    val lifecycleStatus: String = TradeLifecycleStatus.CLOSED.name,
    val tradeClassification: String = "",
    val entryEpochMillis: Long = 0L,
    val exitEpochMillis: Long = 0L,
    val entryDateIst: String = "",
    val entryTimeIst: String = "00:00:00",
    val exitDateIst: String = "",
    val exitTimeIst: String = "00:00:00",
    val holdingDurationSeconds: Long = 0L,
    val overnightTrade: Boolean = false,
    val entryPrice: Double = 0.0,
    val exitPrice: Double = 0.0,
    val stopLoss: Double? = null,
    val takeProfit: Double? = null,
    val initialPositionSize: Double = 1.0,
    val stopLossMovedToBe: Boolean = false,
    val breakEvenSlPrice: Double? = null,
    val trailingStopLoss: Double? = null,
    val mfe: Double? = null,
    val mae: Double? = null,
    val riskAmount: Double = 0.0,
    val riskPercent: Double = 1.0,
    val rewardAmount: Double = 0.0,
    val actualPnl: Double = 0.0,          // Net realized P&L (kept for backwards compatibility)
    val grossRealizedPnl: Double? = null, // Sum of leg P&Ls before commission/swap/other costs
    val commission: Double = 0.0,
    val swap: Double = 0.0,
    val otherCosts: Double = 0.0,
    val netRealizedPnl: Double? = null,   // grossRealizedPnl - commission - swap - otherCosts
    val rMultiple: Double = 0.0,          // Gross realized R-multiple
    val netRMultiple: Double? = null,     // Net realized R-multiple after trading costs
    val plannedRR: Double = 0.0,
    val realizedRR: Double = 0.0,
    val sessionName: String = SessionKey.LONDON.code,
    val entryReason: String = "",
    val exitReason: String = "",
    val marketConditions: String = "",
    val screenshotTimezoneConfirmed: Boolean = true,
    val notes: String = "",
    val mistakes: String = "",
    val tradeQuality: String = "A",       // A+, A, B, C
    val emotionalState: String = "Calm",  // Calm, Focused, FOMO, Fearful, Overconfident, Tilted
    val ruleFollowed: Boolean = true,
    val screenshotUri: String? = null,    // Primary screenshot backward-compatible reference
    val tags: List<String> = emptyList(),
    val exits: List<TradeExit> = emptyList(),
    val screenshots: List<TradeScreenshot> = emptyList(),
    val extractionRecords: List<ExtractionRecord> = emptyList(),
    val tradeNoteItems: List<TradeNoteItem> = emptyList(),
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val achievedRrRaw: String = "",
    val achievedRrValue: Double? = null,
    val achievedRrStatus: String = "", // VALID, MISSING, INVALID, or "" (legacy)
    val netRValue: Double? = null,
    val hasMonetaryPnl: Boolean = true,
    val originalResultText: String = "",
    val importBatchId: String = "",
    val assetType: String = AssetType.GOLD.code,
    val targetPrice: Double? = null,
    val riskRewardDisplay: String = "",
    val uniqueFingerprint: String = "",
    val sourceType: String = "MANUAL", // MANUAL, CSV_IMPORT, SCREENSHOT_AI, AUTO_BACKTEST
) {
    fun assetTypeEnum(): AssetType {
        val explicit = assetType.trim().uppercase()
        if (explicit == AssetType.BTC.code) return AssetType.BTC
        if (explicit == AssetType.GOLD.code && AssetType.inferFromInstrument(instrument) == AssetType.BTC) {
            return AssetType.BTC
        }
        return AssetType.fromString(explicit)
    }

    fun directionEnum(): TradeDirection = TradeDirection.fromString(direction)
    fun statusEnum(): TradeStatus = TradeStatus.fromString(status)
    fun lifecycleStatusEnum(): TradeLifecycleStatus = TradeLifecycleStatus.fromString(lifecycleStatus)

    fun classificationEnum(): TradeClassification {
        TradeClassification.fromString(tradeClassification)?.let { return it }
        if (lifecycleStatusEnum() == TradeLifecycleStatus.OPEN ||
            lifecycleStatusEnum() == TradeLifecycleStatus.PARTIALLY_CLOSED
        ) {
            return TradeClassification.OPEN
        }
        return when (statusEnum()) {
            TradeStatus.WIN -> TradeClassification.WIN
            TradeStatus.LOSS -> TradeClassification.LOSS
            TradeStatus.BREAKEVEN -> TradeClassification.BREAK_EVEN
        }
    }

    fun isOpenOrUnknown(): Boolean = !classificationEnum().isResolvedClosed()

    fun totalTradingCosts(): Double = commission + swap + otherCosts

    fun effectiveGrossPnl(): Double = grossRealizedPnl ?: (actualPnl + totalTradingCosts())

    fun effectiveNetPnl(): Double = netRealizedPnl ?: actualPnl

    fun effectiveNetR(): Double = netRMultiple ?: rMultiple

    fun effectiveInitialRiskDistance(): Double? =
        stopLoss?.let { abs(entryPrice - it) }?.takeIf { it > 0.0 }

    fun hasPartialExits(): Boolean = exits.size > 1 || lifecycleStatusEnum() == TradeLifecycleStatus.PARTIALLY_CLOSED

    fun allScreenshotPaths(): List<String> {
        val fromList = screenshots.mapNotNull { it.localPath.takeIf { p -> p.isNotBlank() } }
        return if (fromList.isNotEmpty()) fromList
        else listOfNotNull(screenshotUri?.takeIf { it.isNotBlank() })
    }
}

data class Strategy(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val setupRules: String = "",          // Entry Rules
    val exitRules: String = "",           // Exit / Partial Management Rules
    val riskParameters: String = "",      // Risk Rules
    val notes: String = "",
    val defaultRiskPercent: Double = 1.0,
    val defaultPlannedRR: Double = 2.0,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val assetType: String = AssetType.GOLD.code,
) {
    fun assetTypeEnum(): AssetType = AssetType.fromString(assetType)
}

data class UserSettings(
    val id: String = "preferences",
    val initialBalance: Double = 10000.0,
    val defaultInstrument: String = "XAUUSD",
    val defaultCurrency: String = "USD",
    val timezone: String = "Asia/Kolkata",
    val defaultRiskPercent: Double = 1.0,
    val contractMultiplier: Double = 100.0, // Standard XAUUSD 100 oz per 1.00 lot (configurable per broker)
    val asiaStartMinute: Long = 210L,     // 03:30 IST
    val asiaEndMinute: Long = 750L,       // 12:30 IST
    val londonStartMinute: Long = 750L,   // 12:30 IST
    val londonEndMinute: Long = 1110L,    // 18:30 IST
    val newYorkStartMinute: Long = 1050L, // 17:30 IST
    val newYorkEndMinute: Long = 180L,    // 03:00 IST (overnight wrap)
    val customSessionName: String = "London-NY Overlap",
    val customStartMinute: Long = 1050L,  // 17:30 IST
    val customEndMinute: Long = 1290L,    // 21:30 IST
    val timeBucketMode: String = TimeBucketMode.HOURLY.name,
    val customIntervalMinutes: Long = 60L,
    val breakevenMode: String = BreakevenMode.IGNORE.name,
    val winRateDenominatorMode: String = WinRateDenominatorMode.EXCLUDE_BREAKEVEN.name,
    val darkThemeEnabled: Boolean = true,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    fun timeBucketModeEnum(): TimeBucketMode = TimeBucketMode.fromString(timeBucketMode)
    fun breakevenModeEnum(): BreakevenMode = BreakevenMode.fromString(breakevenMode)
    fun winRateDenominatorEnum(): WinRateDenominatorMode =
        WinRateDenominatorMode.fromString(winRateDenominatorMode)
}

data class CsvImportHistory(
    val id: String = "",
    val fileName: String = "",
    val importedAtEpochMillis: Long = 0L,
    val importedDateIst: String = "",
    val importedTimeIst: String = "",
    val totalRowsFound: Int = 0,
    val importedCount: Int = 0,
    val skippedDuplicatesCount: Int = 0,
    val invalidCount: Int = 0,
    val status: String = "COMPLETED",
    val notes: String = "",
)

data class PendingReviewTrade(
    val id: String = "",
    val uniqueFingerprint: String = "",
    val assetType: String = AssetType.GOLD.code,
    val instrument: String = "XAUUSD",
    val strategyId: String = "",
    val strategyName: String = "",
    val direction: String = "",
    val status: String = "",
    val entryPrice: Double? = null,
    val exitPrice: Double? = null,
    val targetPrice: Double? = null,
    val stopLoss: Double? = null,
    val entryDateIst: String = "",
    val entryTimeIst: String = "",
    val exitDateIst: String = "",
    val exitTimeIst: String = "",
    val holdingDurationSeconds: Long = 0L,
    val riskRewardDisplay: String = "",
    val actualPnl: Double? = null,
    val achievedRrRaw: String = "",
    val confidence: Double = 0.0,
    val fieldProvenanceSummary: String = "",
    val missingFields: List<String> = emptyList(),
    val conflictNotes: List<String> = emptyList(),
    val rawAiPayload: String = "",
    val screenshotPath: String? = null,
    val reviewReason: String = "",
    val reviewStatus: String = "PENDING", // PENDING, SAVED, REJECTED
    val detectedAtMillis: Long = 0L,
    val detectedDateIst: String = "",
    val detectedTimeIst: String = "",
    val sourceModel: String = "",
) {
    fun assetTypeEnum(): AssetType = AssetType.fromString(assetType)
}

data class AutoBacktestRetryEvent(
    val id: String = "",
    val frameSha256: String = "",
    val assetType: String = AssetType.GOLD.code,
    val strategyId: String = "",
    val strategyName: String = "",
    val screenshotLocalPath: String = "",
    val sessionContextSummary: String = "",
    val attemptCount: Int = 0,
    val lastError: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
)
