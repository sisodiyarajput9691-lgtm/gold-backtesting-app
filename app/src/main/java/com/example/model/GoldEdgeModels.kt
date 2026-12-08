package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties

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

@Keep
@IgnoreExtraProperties
data class Trade(
    @DocumentId val id: String = "",
    val userId: String = "",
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
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
) {
    fun directionEnum(): TradeDirection = TradeDirection.fromString(direction)
    fun statusEnum(): TradeStatus = TradeStatus.fromString(status)

    fun toCreateMap(uid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "tradeCode" to tradeCode.trim().take(40).ifBlank { "GE-0001" },
            "instrument" to instrument.trim().take(20).ifBlank { "XAUUSD" },
            "strategyId" to strategyId.trim().take(128),
            "strategyName" to strategyName.trim().take(80).ifBlank { "Default Gold Strategy" },
            "setupName" to setupName.trim().take(100),
            "direction" to directionEnum().name,
            "status" to statusEnum().name,
            "entryEpochMillis" to entryEpochMillis.coerceAtLeast(0L),
            "exitEpochMillis" to exitEpochMillis.coerceAtLeast(entryEpochMillis.coerceAtLeast(0L)),
            "entryDateIst" to entryDateIst,
            "entryTimeIst" to entryTimeIst,
            "exitDateIst" to exitDateIst,
            "exitTimeIst" to exitTimeIst,
            "holdingDurationSeconds" to holdingDurationSeconds.coerceAtLeast(0L),
            "overnightTrade" to overnightTrade,
            "entryPrice" to entryPrice.coerceAtLeast(0.0),
            "exitPrice" to exitPrice.coerceAtLeast(0.0),
            "stopLoss" to stopLoss?.coerceAtLeast(0.0),
            "takeProfit" to takeProfit?.coerceAtLeast(0.0),
            "mfe" to mfe,
            "mae" to mae,
            "riskAmount" to riskAmount.coerceAtLeast(0.0),
            "riskPercent" to riskPercent.coerceIn(0.0, 100.0),
            "rewardAmount" to rewardAmount.coerceAtLeast(0.0),
            "actualPnl" to actualPnl,
            "rMultiple" to rMultiple,
            "plannedRR" to plannedRR.coerceAtLeast(0.0),
            "realizedRR" to realizedRR,
            "sessionName" to sessionName.trim().take(40).ifBlank { SessionKey.CUSTOM.code },
            "entryReason" to entryReason.trim().take(500),
            "exitReason" to exitReason.trim().take(500),
            "notes" to notes.trim().take(2000),
            "ruleFollowed" to ruleFollowed,
            "screenshotUri" to screenshotUri?.trim()?.take(1000)?.takeIf { it.isNotBlank() },
            "tags" to tags.map { it.trim() }.filter { it.isNotBlank() }.take(15),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    fun toUpdateMap(): Map<String, Any?> {
        return mapOf(
            "tradeCode" to tradeCode.trim().take(40).ifBlank { "GE-0001" },
            "instrument" to instrument.trim().take(20).ifBlank { "XAUUSD" },
            "strategyId" to strategyId.trim().take(128),
            "strategyName" to strategyName.trim().take(80).ifBlank { "Default Gold Strategy" },
            "setupName" to setupName.trim().take(100),
            "direction" to directionEnum().name,
            "status" to statusEnum().name,
            "entryEpochMillis" to entryEpochMillis.coerceAtLeast(0L),
            "exitEpochMillis" to exitEpochMillis.coerceAtLeast(entryEpochMillis.coerceAtLeast(0L)),
            "entryDateIst" to entryDateIst,
            "entryTimeIst" to entryTimeIst,
            "exitDateIst" to exitDateIst,
            "exitTimeIst" to exitTimeIst,
            "holdingDurationSeconds" to holdingDurationSeconds.coerceAtLeast(0L),
            "overnightTrade" to overnightTrade,
            "entryPrice" to entryPrice.coerceAtLeast(0.0),
            "exitPrice" to exitPrice.coerceAtLeast(0.0),
            "stopLoss" to (stopLoss?.coerceAtLeast(0.0) ?: FieldValue.delete()),
            "takeProfit" to (takeProfit?.coerceAtLeast(0.0) ?: FieldValue.delete()),
            "mfe" to (mfe ?: FieldValue.delete()),
            "mae" to (mae ?: FieldValue.delete()),
            "riskAmount" to riskAmount.coerceAtLeast(0.0),
            "riskPercent" to riskPercent.coerceIn(0.0, 100.0),
            "rewardAmount" to rewardAmount.coerceAtLeast(0.0),
            "actualPnl" to actualPnl,
            "rMultiple" to rMultiple,
            "plannedRR" to plannedRR.coerceAtLeast(0.0),
            "realizedRR" to realizedRR,
            "sessionName" to sessionName.trim().take(40).ifBlank { SessionKey.CUSTOM.code },
            "entryReason" to entryReason.trim().take(500),
            "exitReason" to exitReason.trim().take(500),
            "notes" to notes.trim().take(2000),
            "ruleFollowed" to ruleFollowed,
            "screenshotUri" to (screenshotUri?.trim()?.take(1000)?.takeIf { it.isNotBlank() } ?: FieldValue.delete()),
            "tags" to tags.map { it.trim() }.filter { it.isNotBlank() }.take(15),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }
}

@Keep
@IgnoreExtraProperties
data class Strategy(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val setupRules: String = "",
    val riskParameters: String = "",
    val defaultRiskPercent: Double = 1.0,
    val defaultPlannedRR: Double = 2.0,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(80).ifBlank { "Untitled Strategy" },
        "description" to description.trim().take(1000),
        "setupRules" to setupRules.trim().take(2000),
        "riskParameters" to riskParameters.trim().take(500),
        "defaultRiskPercent" to defaultRiskPercent.coerceIn(0.0, 100.0),
        "defaultPlannedRR" to defaultPlannedRR.coerceIn(0.0, 100.0),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(80).ifBlank { "Untitled Strategy" },
        "description" to description.trim().take(1000),
        "setupRules" to setupRules.trim().take(2000),
        "riskParameters" to riskParameters.trim().take(500),
        "defaultRiskPercent" to defaultRiskPercent.coerceIn(0.0, 100.0),
        "defaultPlannedRR" to defaultPlannedRR.coerceIn(0.0, 100.0),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "preferences",
    val userId: String = "",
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
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
) {
    fun timeBucketModeEnum(): TimeBucketMode = TimeBucketMode.fromString(timeBucketMode)
    fun breakevenModeEnum(): BreakevenMode = BreakevenMode.fromString(breakevenMode)
    fun winRateDenominatorEnum(): WinRateDenominatorMode =
        WinRateDenominatorMode.fromString(winRateDenominatorMode)

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "initialBalance" to initialBalance.coerceAtLeast(1.0),
        "defaultInstrument" to defaultInstrument.trim().take(20).ifBlank { "XAUUSD" },
        "defaultCurrency" to defaultCurrency.trim().take(10).ifBlank { "USD" },
        "timezone" to "Asia/Kolkata",
        "defaultRiskPercent" to defaultRiskPercent.coerceIn(0.0, 100.0),
        "contractMultiplier" to contractMultiplier.coerceAtLeast(0.0001),
        "asiaStartMinute" to asiaStartMinute.coerceIn(0L, 1439L),
        "asiaEndMinute" to asiaEndMinute.coerceIn(0L, 1439L),
        "londonStartMinute" to londonStartMinute.coerceIn(0L, 1439L),
        "londonEndMinute" to londonEndMinute.coerceIn(0L, 1439L),
        "newYorkStartMinute" to newYorkStartMinute.coerceIn(0L, 1439L),
        "newYorkEndMinute" to newYorkEndMinute.coerceIn(0L, 1439L),
        "customSessionName" to customSessionName.trim().take(40).ifBlank { "Custom" },
        "customStartMinute" to customStartMinute.coerceIn(0L, 1439L),
        "customEndMinute" to customEndMinute.coerceIn(0L, 1439L),
        "timeBucketMode" to timeBucketModeEnum().name,
        "customIntervalMinutes" to customIntervalMinutes.coerceIn(15L, 240L),
        "breakevenMode" to breakevenModeEnum().name,
        "winRateDenominatorMode" to winRateDenominatorEnum().name,
        "darkThemeEnabled" to darkThemeEnabled,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "initialBalance" to initialBalance.coerceAtLeast(1.0),
        "defaultInstrument" to defaultInstrument.trim().take(20).ifBlank { "XAUUSD" },
        "defaultCurrency" to defaultCurrency.trim().take(10).ifBlank { "USD" },
        "timezone" to "Asia/Kolkata",
        "defaultRiskPercent" to defaultRiskPercent.coerceIn(0.0, 100.0),
        "contractMultiplier" to contractMultiplier.coerceAtLeast(0.0001),
        "asiaStartMinute" to asiaStartMinute.coerceIn(0L, 1439L),
        "asiaEndMinute" to asiaEndMinute.coerceIn(0L, 1439L),
        "londonStartMinute" to londonStartMinute.coerceIn(0L, 1439L),
        "londonEndMinute" to londonEndMinute.coerceIn(0L, 1439L),
        "newYorkStartMinute" to newYorkStartMinute.coerceIn(0L, 1439L),
        "newYorkEndMinute" to newYorkEndMinute.coerceIn(0L, 1439L),
        "customSessionName" to customSessionName.trim().take(40).ifBlank { "Custom" },
        "customStartMinute" to customStartMinute.coerceIn(0L, 1439L),
        "customEndMinute" to customEndMinute.coerceIn(0L, 1439L),
        "timeBucketMode" to timeBucketModeEnum().name,
        "customIntervalMinutes" to customIntervalMinutes.coerceIn(15L, 240L),
        "breakevenMode" to breakevenModeEnum().name,
        "winRateDenominatorMode" to winRateDenominatorEnum().name,
        "darkThemeEnabled" to darkThemeEnabled,
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}
