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
                cleaned == "BREAKEVEN" || cleaned == "BE" || cleaned == "BREAK_EVEN" -> BREAKEVEN
                else -> entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: BREAKEVEN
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
    ALL_TRADES("All Resolved Trades", "Denominator = Wins + Losses + Breakevens"),
    EXCLUDE_BREAKEVEN("Exclude Breakevens", "Denominator = Wins + Losses only");

    companion object {
        fun fromString(raw: String?): WinRateDenominatorMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ALL_TRADES
    }
}

enum class DateRangeFilter(val label: String) {
    ALL_TIME("All Time"),
    TODAY("Today"),
    LAST_7_DAYS("Last 7 Days"),
    LAST_30_DAYS("Last 30 Days"),
    LAST_90_DAYS("Last 90 Days"),
    CUSTOM("Custom"),
}

data class Trade(
    val id: String = "",
    val tradeCode: String = "",
    val instrument: String = "XAUUSD",
    val strategyId: String = "",
    val strategyName: String = "Default Gold Strategy",
    val setupName: String = "",
    val direction: String = TradeDirection.BUY.name,
    val status: String = TradeStatus.WIN.name,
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
    val ruleFollowed: Boolean = true,
    val screenshotUri: String? = null,
    val tags: List<String> = emptyList(),
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    fun directionEnum(): TradeDirection = TradeDirection.fromString(direction)
    fun statusEnum(): TradeStatus = TradeStatus.fromString(status)
}

data class Strategy(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val setupRules: String = "",
    val riskParameters: String = "",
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
    val winRateDenominatorMode: String = WinRateDenominatorMode.ALL_TRADES.name,
    val darkThemeEnabled: Boolean = true,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    fun timeBucketModeEnum(): TimeBucketMode = TimeBucketMode.fromString(timeBucketMode)
    fun breakevenModeEnum(): BreakevenMode = BreakevenMode.fromString(breakevenMode)
    fun winRateDenominatorEnum(): WinRateDenominatorMode =
        WinRateDenominatorMode.fromString(winRateDenominatorMode)
}
