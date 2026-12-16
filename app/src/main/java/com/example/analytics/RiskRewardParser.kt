package com.example.analytics

import com.example.model.Trade
import com.example.model.TradeStatus

/**
 * Classification state of a trade's Achieved Risk-to-Reward record.
 * Never mutates malformed raw values or guesses missing values.
 */
enum class AchievedRrStatus(val label: String) {
    VALID("Valid"),
    MISSING("Missing"),
    INVALID("Invalid");

    companion object {
        fun fromString(raw: String?): AchievedRrStatus? = when (raw?.trim()?.uppercase()) {
            "VALID" -> VALID
            "MISSING" -> MISSING
            "INVALID" -> INVALID
            else -> null
        }
    }
}

data class ParsedRrResult(
    val rawText: String,
    val status: AchievedRrStatus,
    val value: Double?,
    val isOutlier: Boolean = false,
    val warningNote: String? = null,
)

data class ResolvedTradeRr(
    val status: AchievedRrStatus,
    val value: Double?,
    val rawText: String,
    val isOutlier: Boolean = false,
    val warningNote: String? = null,
)

object RiskRewardParser {

    private val ratioRegex = Regex("^(\\d+(?:\\.\\d+)?)\\s*:\\s*(\\d+(?:\\.\\d+)?)$")
    private val plainPositiveRrRegex = Regex("^\\+?(\\d+(?:\\.\\d+)?)\\s*[Rr]?$")
    private val missingTokens = setOf("", "-", "--", "—", "n/a", "na", "none", "null")

    /**
     * Strictly parses achieved R:R inputs such as:
     * - Ratio strings: "1:2", "1:2.5", "1:3", "1:4", "1:2.64", "1:25.5"
     * - Explicit positive R values: "2.5", "2.5R", "+2.5R"
     *
     * Malformed strings like "1.:2.85", "1:2.", "1.3.8", "1.4.75", "1:0", "abc"
     * are strictly flagged as AchievedRrStatus.INVALID with value = null and never auto-repaired.
     * Blank or placeholder cells are strictly marked as AchievedRrStatus.MISSING with value = null.
     */
    fun parseAchievedRr(raw: String?): ParsedRrResult {
        val rawTrimmed = raw?.trim().orEmpty()
        if (rawTrimmed.lowercase() in missingTokens) {
            return ParsedRrResult(
                rawText = rawTrimmed,
                status = AchievedRrStatus.MISSING,
                value = null,
            )
        }

        val ratioMatch = ratioRegex.matchEntire(rawTrimmed)
        if (ratioMatch != null) {
            val risk = ratioMatch.groupValues[1].toDoubleOrNull()
            val reward = ratioMatch.groupValues[2].toDoubleOrNull()
            if (risk == null || reward == null || !risk.isFinite() || !reward.isFinite() || risk <= 0.0 || reward <= 0.0) {
                return ParsedRrResult(
                    rawText = rawTrimmed,
                    status = AchievedRrStatus.INVALID,
                    value = null,
                    warningNote = "Invalid ratio '$rawTrimmed' (risk and reward must be > 0)",
                )
            }
            val computed = reward / risk
            if (!computed.isFinite() || computed <= 0.0) {
                return ParsedRrResult(
                    rawText = rawTrimmed,
                    status = AchievedRrStatus.INVALID,
                    value = null,
                    warningNote = "Non-finite ratio '$rawTrimmed'",
                )
            }
            val outlier = computed > 20.0
            return ParsedRrResult(
                rawText = rawTrimmed,
                status = AchievedRrStatus.VALID,
                value = computed,
                isOutlier = outlier,
                warningNote = if (outlier) "Extreme R:R outlier (${String.format(java.util.Locale.US, "1:%.2f", computed)}) — flagged for review" else null,
            )
        }

        val plainMatch = plainPositiveRrRegex.matchEntire(rawTrimmed)
        if (plainMatch != null) {
            val num = plainMatch.groupValues[1].toDoubleOrNull()
            if (num != null && num.isFinite() && num > 0.0) {
                val outlier = num > 20.0
                return ParsedRrResult(
                    rawText = rawTrimmed,
                    status = AchievedRrStatus.VALID,
                    value = num,
                    isOutlier = outlier,
                    warningNote = if (outlier) "Extreme R:R outlier (${String.format(java.util.Locale.US, "1:%.2f", num)}) — flagged for review" else null,
                )
            }
        }

        return ParsedRrResult(
            rawText = rawTrimmed,
            status = AchievedRrStatus.INVALID,
            value = null,
            warningNote = "Malformed R:R format '$rawTrimmed' (expected format e.g. 1:2.5)",
        )
    }

    /**
     * Resolves Achieved R:R for any Trade without ever fabricating from plannedRR,
     * and without ever treating MISSING/INVALID values as 0 or -1R.
     */
    fun resolveTradeAchievedRr(trade: Trade): ResolvedTradeRr {
        val explicitStatus = AchievedRrStatus.fromString(trade.achievedRrStatus)
        if (explicitStatus != null) {
            return when (explicitStatus) {
                AchievedRrStatus.VALID -> {
                    val v = trade.achievedRrValue?.takeIf { it.isFinite() && it > 0.0 }
                        ?: parseAchievedRr(trade.achievedRrRaw).value
                        ?: trade.realizedRR.takeIf { it.isFinite() && it > 0.0 }
                    if (v != null) {
                        val outlier = v > 20.0
                        ResolvedTradeRr(
                            status = AchievedRrStatus.VALID,
                            value = v,
                            rawText = trade.achievedRrRaw.ifBlank { String.format(java.util.Locale.US, "1:%.2f", v) },
                            isOutlier = outlier,
                            warningNote = if (outlier) "High R:R outlier" else null,
                        )
                    } else {
                        ResolvedTradeRr(
                            status = AchievedRrStatus.MISSING,
                            value = null,
                            rawText = trade.achievedRrRaw,
                        )
                    }
                }
                AchievedRrStatus.MISSING -> ResolvedTradeRr(
                    status = AchievedRrStatus.MISSING,
                    value = null,
                    rawText = trade.achievedRrRaw,
                )
                AchievedRrStatus.INVALID -> ResolvedTradeRr(
                    status = AchievedRrStatus.INVALID,
                    value = null,
                    rawText = trade.achievedRrRaw,
                    warningNote = "Malformed raw R:R '${trade.achievedRrRaw}'",
                )
            }
        }

        if (trade.achievedRrRaw.isNotBlank()) {
            val parsed = parseAchievedRr(trade.achievedRrRaw)
            return ResolvedTradeRr(
                status = parsed.status,
                value = parsed.value,
                rawText = parsed.rawText,
                isOutlier = parsed.isOutlier,
                warningNote = parsed.warningNote,
            )
        }

        // Legacy manual / AI / partial-exit trades: use confirmed positive realizedRR ONLY (never plannedRR!)
        val realized = trade.realizedRR.takeIf { it.isFinite() && it > 0.0 }
            ?: trade.rMultiple.takeIf { trade.hasMonetaryPnl && trade.statusEnum() == TradeStatus.WIN && it.isFinite() && it > 0.0 }

        return if (realized != null) {
            val outlier = realized > 20.0
            ResolvedTradeRr(
                status = AchievedRrStatus.VALID,
                value = realized,
                rawText = String.format(java.util.Locale.US, "1:%.2f", realized),
                isOutlier = outlier,
            )
        } else {
            ResolvedTradeRr(
                status = AchievedRrStatus.MISSING,
                value = null,
                rawText = "",
            )
        }
    }

    /**
     * Resolves confirmed Net R for portfolio Net R calculations.
     * Never fabricates -1R on LOSS or 0R on BREAKEVEN for CSV rows without confirmed risk/net R.
     */
    fun resolveConfirmedNetR(trade: Trade): Double? {
        if (trade.isOpenOrUnknown()) return null
        trade.netRValue?.takeIf { it.isFinite() }?.let { return it }
        val explicitStatus = AchievedRrStatus.fromString(trade.achievedRrStatus)
        if (explicitStatus == AchievedRrStatus.MISSING || explicitStatus == AchievedRrStatus.INVALID) {
            return null
        }
        if (trade.hasMonetaryPnl) {
            val netR = trade.effectiveNetR()
            if (netR.isFinite()) return netR
        }
        return null
    }
}
