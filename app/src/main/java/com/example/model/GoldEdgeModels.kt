package com.example.model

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
                cleaned == "WIN" || cleaned == "W" -> WIN
                cleaned == "LOSS" || cleaned == "L" -> LOSS
                cleaned == "BREAKEVEN" || cleaned == "BE" || cleaned == "BREAK_EVEN" || cleaned == "BREAK EVEN" -> BREAKEVEN
                else -> entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: BREAKEVEN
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
    SETUP("Setup"),
    ENTRY("Entry Confirmation"),
    PARTIAL_EXIT("Partial Exit"),
    RESULT("Final Result"),
    UNKNOWN("Unclassified");

    companion object {
        fun fromString(raw: String?): ScreenshotStage {
            val cleaned = raw?.trim()?.uppercase()?.replace(" ", "_") ?: ""
            return entries.firstOrNull { it.name == cleaned } ?: SETUP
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
 * Supports multiple partial exits with independent exit prices, closed volumes, and R contributions.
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
    val exitReason: String = "",          // e.g., "1:1 Partial", "TP Hit", "SL Hit", "Moved to BE", "Manual Close"
    val auditNote: String = "",           // Audit trail for manual adjustments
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
    val mfe: Double? = null,
    val mae: Double? = null,
    val riskAmount: Double = 0.0,
    val riskPercent: Double = 1.0,
    val rewardAmount: Double = 0.0,
    val actualPnl: Double = 0.0,
    val rMultiple: Double = 0.0,
    val plannedRR: Double = 0.0,
    val realizedRR: Double = 0.0,
    val sessionName: String = SessionKey.LONDON.code,
    val entryReason: String = "",
    val exitReason: String = "",
    val notes: String = "",
    val mistakes: String = "",
    val tradeQuality: String = "A",       // A+, A, B, C
    val emotionalState: String = "Calm",  // Calm, Focused, FOMO, Fearful, Overconfident, Tilted
    val ruleFollowed: Boolean = true,
    val screenshotUri: String? = null,    // Primary screenshot backward-compatible reference
    val tags: List<String> = emptyList(),
    val exits: List<TradeExit> = emptyList(),
    val screenshots: List<TradeScreenshot> = emptyList(),
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    fun directionEnum(): TradeDirection = TradeDirection.fromString(direction)
    fun statusEnum(): TradeStatus = TradeStatus.fromString(status)
    fun lifecycleStatusEnum(): TradeLifecycleStatus = TradeLifecycleStatus.fromString(lifecycleStatus)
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
)

data class UserSettings(
    val id: String = "preferences",
    val initialBalance: Double = 10000.0,
    val defaultInstrument: String = "XAUUSD",
    val defaultCurrency: String = "USD",
    val timezone: String = "Asia/Kolkata",
    val defaultRiskPercent: Double = 1.0,
    val contractMultiplier: Double = 1.0,
    val asiaStartMinute: Long = 210L,     // 03:30 AM IST
    val asiaEndMinute: Long = 750L,       // 12:30 PM IST
    val londonStartMinute: Long = 750L,   // 12:30 PM IST
    val londonEndMinute: Long = 1110L,    // 06:30 PM IST
    val newYorkStartMinute: Long = 1050L, // 05:30 PM IST
    val newYorkEndMinute: Long = 180L,    // 03:00 AM IST (overnight wrap)
    val customSessionName: String = "London-NY Overlap",
    val customStartMinute: Long = 1050L,  // 05:30 PM IST
    val customEndMinute: Long = 1290L,    // 09:30 PM IST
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
