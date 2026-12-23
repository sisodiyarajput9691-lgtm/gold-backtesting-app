package com.example.autobacktest

import com.example.analytics.IstTimeEngine
import com.example.analytics.RiskRewardParser
import com.example.model.AssetType
import com.example.model.FieldProvenance
import com.example.model.PendingReviewTrade
import com.example.model.Trade
import com.example.model.TradeClassification
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeStatus
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

sealed interface TradeValidationDecision {
    data object IgnoreNonTrade : TradeValidationDecision
    data object IgnoreOpenTrade : TradeValidationDecision
    data class DuplicateSkipped(val fingerprint: String, val reason: String) : TradeValidationDecision
    data class VerifiedReadyToSave(val trade: Trade, val fingerprint: String) : TradeValidationDecision
    data class NeedsPendingReview(val pending: PendingReviewTrade, val reason: String) : TradeValidationDecision
}

/**
 * Strict anti-hallucination validator & idempotent duplicate fingerprint engine for AI Auto Backtesting.
 *
 * Enforces:
 * - Never saves unfinished/open trades
 * - Never saves candle-movement-only guesses without explicit closed-position/result evidence
 * - Enforces BTC fixed strategy ratio "1:2" (never "1:2:2", never confuses with achieved R-multiple)
 * - Routes uncertain, missing, or conflicting trades to Pending Review Queue with field provenance
 * - Deterministic idempotent fingerprinting across asset + symbol + direction + entry + time + strategy
 */
object AutoBacktestValidator {

    const val BTC_FIXED_RISK_REWARD = "1:2"
    private const val MIN_AUTO_SAVE_CONFIDENCE = 0.78

    /**
     * Generates a stable idempotent fingerprint so the exact same trade detected across
     * multiple frames or retries is never saved twice.
     */
    fun buildUniqueFingerprint(
        assetType: AssetType,
        symbol: String,
        direction: String,
        entryPrice: Double?,
        entryDateIst: String,
        entryTimeIst: String,
        strategyName: String,
    ): String {
        val normAsset = if (assetType == AssetType.ALL) AssetType.GOLD.code else assetType.code
        val normSymbol = symbol.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9]"), "")
            .ifBlank { if (assetType == AssetType.BTC) "BTCUSDT" else "XAUUSD" }
        val normDir = direction.trim().uppercase(Locale.US).ifBlank { "UNKNOWN" }
        val normEntry = if (entryPrice != null && entryPrice.isFinite() && entryPrice > 0.0) {
            if (assetType == AssetType.BTC) String.format(Locale.US, "%.1f", entryPrice)
            else String.format(Locale.US, "%.2f", entryPrice)
        } else {
            "NO_ENTRY"
        }
        val normTime = entryTimeIst.trim().take(5).ifBlank { "NO_TIME" } // HH:mm stability
        val normDate = entryDateIst.trim().ifBlank { "NO_DATE" }
        val normStrat = strategyName.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_")
            .ifBlank { "default" }

        val canonical = "$normAsset|$normSymbol|$normDir|$normEntry|$normDate|$normTime|$normStrat"
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return "fp_${digest.take(16).joinToString("") { "%02x".format(it) }}"
    }

    /**
     * Sanitizes any BTC risk-reward label so it strictly stays "1:2" and never outputs "1:2:2".
     */
    fun normalizeBtcFixedRiskReward(raw: String?): String {
        if (raw.isNullOrBlank()) return BTC_FIXED_RISK_REWARD
        val cleaned = raw.trim().replace(" ", "")
        return when {
            cleaned == "1:2:2" -> BTC_FIXED_RISK_REWARD
            cleaned.startsWith("1:2:") -> BTC_FIXED_RISK_REWARD
            cleaned.equals("1:2", ignoreCase = true) -> BTC_FIXED_RISK_REWARD
            cleaned.equals("2R", ignoreCase = true) -> BTC_FIXED_RISK_REWARD
            else -> BTC_FIXED_RISK_REWARD
        }
    }

    fun evaluate(
        result: LiveScreenAnalysisResult,
        selectedAsset: AssetType,
        strategyId: String,
        strategyName: String,
        existingFingerprints: Set<String>,
        screenshotPath: String?,
        nowEpochMillis: Long = IstTimeEngine.nowEpochMillis(),
    ): TradeValidationDecision {
        // 1. Ignore unrelated screens or static charts
        if (!result.isRelevantTradingScreen ||
            result.screenEventType == ScreenEventType.NO_CHANGE ||
            result.screenEventType == ScreenEventType.OTHER ||
            result.screenEventType == ScreenEventType.CHART_VIEW
        ) {
            return TradeValidationDecision.IgnoreNonTrade
        }

        // 2. Never save open/unfinished trades
        val normalizedStatusRaw = result.resultStatus?.trim()?.uppercase(Locale.US).orEmpty()
        if (result.screenEventType == ScreenEventType.POSSIBLE_ENTRY ||
            result.screenEventType == ScreenEventType.OPEN_POSITION ||
            normalizedStatusRaw == "OPEN"
        ) {
            return TradeValidationDecision.IgnoreOpenTrade
        }

        val resolvedAsset = resolveAsset(result, selectedAsset)
        val resolvedSymbol = result.symbol?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotBlank() }
            ?: if (resolvedAsset == AssetType.BTC) "BTCUSDT" else "XAUUSD"
        val resolvedStrategyName = strategyName.trim().ifBlank {
            if (resolvedAsset == AssetType.BTC) "BTC 1:2 Strategy" else "Trader Casa"
        }

        val nowIst = IstTimeEngine.fromEpochMillis(nowEpochMillis)
        val entryDateIst = parseDateOrBlank(result.entryDateText)
        val exitDateIst = parseDateOrBlank(result.exitDateText).ifBlank { entryDateIst }
        val entryTimeCanonical = parseTimeToCanonicalHmsOrBlank(result.entryTimeText)
        val exitTimeCanonical = parseTimeToCanonicalHmsOrBlank(result.exitTimeText)

        val resolvedDirection = parseDirectionOrNull(result.direction)
        val resolvedResultStatus = parseResultStatusOrNull(result.resultStatus)

        val missingFields = mutableListOf<String>()
        val conflicts = result.conflictNotes.toMutableList()
        val provenance = result.fieldProvenance.toMutableMap()

        // 3. Validate reliable closed-result evidence (never infer from candle movement alone!)
        if (!result.isClosedEvidenceConfirmed) {
            conflicts.add("Closed trade outcome is not clearly confirmed on screen (no candle-only guessing allowed)")
        }

        if (resolvedDirection == null) {
            missingFields.add("direction")
            provenance["direction"] = FieldProvenance.MISSING
        }
        if (result.entryPrice == null || !result.entryPrice.isFinite() || result.entryPrice <= 0.0) {
            missingFields.add("entryPrice")
            provenance["entryPrice"] = FieldProvenance.MISSING
        }
        if (resolvedResultStatus == null) {
            missingFields.add("resultStatus")
            provenance["resultStatus"] = FieldProvenance.MISSING
        }
        if (entryDateIst.isBlank()) {
            missingFields.add("entryDate")
            provenance["entryDate"] = FieldProvenance.MISSING
        }
        if (entryTimeCanonical.isBlank()) {
            missingFields.add("entryTime")
            provenance["entryTime"] = FieldProvenance.MISSING
        }
        if (exitTimeCanonical.isBlank()) {
            missingFields.add("exitTime")
            provenance["exitTime"] = FieldProvenance.MISSING
        }

        if (resolvedAsset == AssetType.BTC) {
            if (result.targetPrice == null || !result.targetPrice.isFinite() || result.targetPrice <= 0.0) {
                missingFields.add("targetPrice")
                provenance["targetPrice"] = FieldProvenance.MISSING
            }
            // Enforce directional sanity if both entry & target exist
            if (result.entryPrice != null && result.targetPrice != null && resolvedDirection != null) {
                if (resolvedDirection == TradeDirection.BUY && result.targetPrice <= result.entryPrice) {
                    conflicts.add("BUY targetPrice (${result.targetPrice}) must be above entryPrice (${result.entryPrice})")
                }
                if (resolvedDirection == TradeDirection.SELL && result.targetPrice >= result.entryPrice) {
                    conflicts.add("SELL targetPrice (${result.targetPrice}) must be below entryPrice (${result.entryPrice})")
                }
            }
        } else {
            // Gold preserves full numeric & stop/exit precision checks
            if (result.exitPrice == null || !result.exitPrice.isFinite() || result.exitPrice <= 0.0) {
                missingFields.add("exitPrice")
                provenance["exitPrice"] = FieldProvenance.MISSING
            }
            if (result.entryPrice != null && result.exitPrice != null && resolvedDirection != null && resolvedResultStatus != null) {
                val delta = result.exitPrice - result.entryPrice
                if (resolvedResultStatus == TradeStatus.WIN &&
                    !result.partialExitDetected &&
                    ((resolvedDirection == TradeDirection.BUY && delta < 0.0) ||
                        (resolvedDirection == TradeDirection.SELL && delta > 0.0))
                ) {
                    conflicts.add("Price movement contradicts WIN result for $resolvedDirection")
                }
                if (resolvedResultStatus == TradeStatus.LOSS &&
                    !result.partialExitDetected &&
                    ((resolvedDirection == TradeDirection.BUY && delta > 0.0) ||
                        (resolvedDirection == TradeDirection.SELL && delta < 0.0))
                ) {
                    conflicts.add("Price movement contradicts LOSS result for $resolvedDirection")
                }
            }
        }

        // Cross-check P&L vs status when monetary P&L is present
        if (result.actualPnl != null && resolvedResultStatus != null) {
            if (resolvedResultStatus == TradeStatus.WIN && result.actualPnl < -0.01 && !result.partialExitDetected) {
                conflicts.add("Negative P&L (${result.actualPnl}) conflicts with WIN status")
            }
            if (resolvedResultStatus == TradeStatus.LOSS && result.actualPnl > 0.01 && !result.partialExitDetected) {
                conflicts.add("Positive P&L (${result.actualPnl}) conflicts with LOSS status")
            }
        }

        // Check if entry/exit times produce valid non-negative duration
        val entryEpoch = if (entryDateIst.isNotBlank() && entryTimeCanonical.isNotBlank()) {
            IstTimeEngine.parseIstDateTime(entryDateIst, entryTimeCanonical)?.epochMillis
        } else null
        val exitEpoch = if (exitDateIst.isNotBlank() && exitTimeCanonical.isNotBlank()) {
            IstTimeEngine.parseIstDateTime(exitDateIst, exitTimeCanonical)?.epochMillis
        } else null

        val effectiveExitEpoch = when {
            entryEpoch != null && exitEpoch != null && exitEpoch >= entryEpoch -> exitEpoch
            entryEpoch != null && exitEpoch != null && exitEpoch < entryEpoch -> {
                // Handle overnight wrap if exit date wasn't explicitly printed on chart
                val nextDay = IstTimeEngine.addDaysToIstDate(exitDateIst, 1)
                val wrapped = IstTimeEngine.parseIstDateTime(nextDay, exitTimeCanonical)?.epochMillis
                if (wrapped != null && wrapped >= entryEpoch && (wrapped - entryEpoch) <= 24L * 3600_000L) {
                    wrapped
                } else {
                    conflicts.add("Exit time ($exitTimeCanonical) is before entry time ($entryTimeCanonical)")
                    null
                }
            }
            else -> null
        }

        val holdingSeconds = if (entryEpoch != null && effectiveExitEpoch != null) {
            IstTimeEngine.calculateHoldingDurationSeconds(entryEpoch, effectiveExitEpoch)
        } else 0L

        if (holdingSeconds > 0L) {
            provenance["holdingDuration"] = FieldProvenance.CALCULATED
        }

        val fingerprint = buildUniqueFingerprint(
            assetType = resolvedAsset,
            symbol = resolvedSymbol,
            direction = resolvedDirection?.name ?: "",
            entryPrice = result.entryPrice,
            entryDateIst = entryDateIst.ifBlank { nowIst.dateString },
            entryTimeIst = entryTimeCanonical,
            strategyName = resolvedStrategyName,
        )

        // 4. Duplicate check BEFORE saving OR adding to pending review
        if (fingerprint in existingFingerprints) {
            return TradeValidationDecision.DuplicateSkipped(
                fingerprint = fingerprint,
                reason = "Duplicate $resolvedSymbol trade already recorded ($fingerprint)",
            )
        }

        // Fixed BTC ratio vs achieved Gold R-multiple
        val rrDisplay = if (resolvedAsset == AssetType.BTC) {
            normalizeBtcFixedRiskReward(result.riskRewardText)
        } else {
            val parsed = RiskRewardParser.parseAchievedRr(result.riskRewardText)
            parsed.value?.let { String.format(Locale.US, "1:%.2f", it) } ?: ""
        }

        val hasUncertainField = provenance.values.any {
            it == FieldProvenance.UNCERTAIN || it == FieldProvenance.CONFLICT
        }
        val lowConfidence = result.confidence < MIN_AUTO_SAVE_CONFIDENCE

        if (missingFields.isNotEmpty() || conflicts.isNotEmpty() || hasUncertainField || lowConfidence) {
            val reasonParts = mutableListOf<String>()
            if (missingFields.isNotEmpty()) reasonParts.add("Missing: ${missingFields.joinToString(", ")}")
            if (conflicts.isNotEmpty()) reasonParts.add("Conflicts: ${conflicts.size}")
            if (lowConfidence) reasonParts.add("Low confidence (${(result.confidence * 100).toInt()}%)")
            val reason = reasonParts.joinToString(" · ").ifBlank { "Needs manual verification" }

            val pending = PendingReviewTrade(
                id = UUID.randomUUID().toString(),
                uniqueFingerprint = fingerprint,
                assetType = resolvedAsset.code,
                instrument = resolvedSymbol,
                strategyId = strategyId,
                strategyName = resolvedStrategyName,
                direction = resolvedDirection?.name.orEmpty(),
                status = resolvedResultStatus?.name.orEmpty(),
                entryPrice = result.entryPrice,
                exitPrice = result.exitPrice,
                targetPrice = result.targetPrice,
                stopLoss = result.stopLoss,
                entryDateIst = entryDateIst.ifBlank { nowIst.dateString },
                entryTimeIst = entryTimeCanonical,
                exitDateIst = exitDateIst.ifBlank { entryDateIst.ifBlank { nowIst.dateString } },
                exitTimeIst = exitTimeCanonical,
                holdingDurationSeconds = holdingSeconds,
                riskRewardDisplay = rrDisplay,
                actualPnl = result.actualPnl,
                achievedRrRaw = if (resolvedAsset == AssetType.BTC) "" else result.riskRewardText.orEmpty(),
                confidence = result.confidence,
                fieldProvenanceSummary = formatProvenanceSummary(provenance),
                missingFields = missingFields,
                conflictNotes = conflicts,
                rawAiPayload = result.rawJsonPayload,
                screenshotPath = screenshotPath,
                reviewReason = reason,
                reviewStatus = "PENDING",
                detectedAtMillis = nowEpochMillis,
                detectedDateIst = nowIst.dateString,
                detectedTimeIst = nowIst.timeString,
                sourceModel = result.modelUsed,
            )
            return TradeValidationDecision.NeedsPendingReview(pending, reason)
        }

        // 5. All strict validations passed -> build verified Trade entity
        val safeEntryEpoch = entryEpoch!!
        val safeExitEpoch = effectiveExitEpoch!!
        val safeDirection = resolvedDirection!!
        val safeStatus = resolvedResultStatus!!
        val safeEntryPrice = result.entryPrice!!
        val safeExitPrice = if (resolvedAsset == AssetType.BTC) {
            result.exitPrice ?: when (safeStatus) {
                TradeStatus.WIN -> result.targetPrice ?: safeEntryPrice
                TradeStatus.BREAKEVEN -> safeEntryPrice
                TradeStatus.LOSS -> result.stopLoss ?: safeEntryPrice
            }
        } else {
            result.exitPrice!!
        }

        val classification = when {
            result.partialExitDetected && result.breakEvenDetected -> TradeClassification.PARTIAL_PROFIT_BREAK_EVEN
            result.partialExitDetected && safeStatus == TradeStatus.WIN -> TradeClassification.PARTIAL_PROFIT_WIN
            result.partialExitDetected && safeStatus == TradeStatus.LOSS -> TradeClassification.PARTIAL_PROFIT_LOSS
            safeStatus == TradeStatus.WIN -> TradeClassification.WIN
            safeStatus == TradeStatus.LOSS -> TradeClassification.LOSS
            else -> TradeClassification.BREAK_EVEN
        }

        val parsedRr = if (resolvedAsset == AssetType.BTC) {
            null
        } else {
            RiskRewardParser.parseAchievedRr(result.riskRewardText)
        }
        val realizedR = when {
            resolvedAsset == AssetType.BTC -> when (safeStatus) {
                TradeStatus.WIN -> 2.0
                TradeStatus.LOSS -> -1.0
                TradeStatus.BREAKEVEN -> 0.0
            }
            parsedRr?.value != null -> parsedRr.value
            result.stopLoss != null && abs(safeEntryPrice - result.stopLoss) > 0.0 -> {
                val riskDist = abs(safeEntryPrice - result.stopLoss)
                val move = if (safeDirection == TradeDirection.BUY) safeExitPrice - safeEntryPrice else safeEntryPrice - safeExitPrice
                move / riskDist
            }
            else -> 0.0
        }

        val hasMonetary = result.actualPnl != null && result.actualPnl.isFinite()
        val entryIstComp = IstTimeEngine.fromEpochMillis(safeEntryEpoch)
        val exitIstComp = IstTimeEngine.fromEpochMillis(safeExitEpoch)

        val trade = Trade(
            id = UUID.randomUUID().toString(),
            tradeCode = "AB-${UUID.randomUUID().toString().take(6).uppercase(Locale.US)}",
            instrument = resolvedSymbol,
            strategyId = strategyId,
            strategyName = resolvedStrategyName,
            setupName = if (resolvedAsset == AssetType.BTC) "BTC 1:2 Auto" else "AI Auto Backtest",
            direction = safeDirection.name,
            status = safeStatus.name,
            lifecycleStatus = TradeLifecycleStatus.CLOSED.name,
            tradeClassification = classification.name,
            entryEpochMillis = safeEntryEpoch,
            exitEpochMillis = safeExitEpoch,
            entryDateIst = entryIstComp.dateString,
            entryTimeIst = entryIstComp.timeString,
            exitDateIst = exitIstComp.dateString,
            exitTimeIst = exitIstComp.timeString,
            holdingDurationSeconds = holdingSeconds,
            overnightTrade = IstTimeEngine.isOvernightIst(safeEntryEpoch, safeExitEpoch),
            entryPrice = safeEntryPrice,
            exitPrice = safeExitPrice,
            stopLoss = result.stopLoss,
            takeProfit = result.targetPrice,
            initialPositionSize = result.positionSize ?: 1.0,
            stopLossMovedToBe = result.breakEvenDetected,
            actualPnl = result.actualPnl ?: 0.0,
            rMultiple = realizedR,
            plannedRR = if (resolvedAsset == AssetType.BTC) 2.0 else (parsedRr?.value ?: 2.0),
            realizedRR = realizedR,
            achievedRrRaw = if (resolvedAsset == AssetType.BTC) "" else result.riskRewardText.orEmpty(),
            achievedRrValue = parsedRr?.value,
            achievedRrStatus = if (resolvedAsset == AssetType.BTC) "" else (parsedRr?.status?.name ?: ""),
            hasMonetaryPnl = hasMonetary,
            originalResultText = safeStatus.name,
            notes = result.notes.ifBlank { result.closedEvidenceReason },
            sessionName = "LONDON",
            ruleFollowed = true,
            screenshotUri = screenshotPath,
            tags = listOf("auto-backtest", resolvedAsset.code.lowercase(Locale.US)),
            assetType = resolvedAsset.code,
            targetPrice = result.targetPrice,
            riskRewardDisplay = rrDisplay,
            uniqueFingerprint = fingerprint,
            sourceType = "AUTO_BACKTEST",
            createdAtMillis = nowEpochMillis,
            updatedAtMillis = nowEpochMillis,
        )

        return TradeValidationDecision.VerifiedReadyToSave(trade, fingerprint)
    }

    fun resolveAsset(result: LiveScreenAnalysisResult, selectedAsset: AssetType): AssetType {
        if (selectedAsset == AssetType.BTC || selectedAsset == AssetType.GOLD) {
            // Respect user's explicit selection unless the symbol clearly contradicts it
            val symAsset = result.symbol?.takeIf { it.isNotBlank() }?.let { AssetType.inferFromInstrument(it) }
            if (symAsset != null && result.assetTypeDetected == symAsset) return symAsset
            return selectedAsset
        }
        return result.assetTypeDetected
            ?: result.symbol?.let { AssetType.inferFromInstrument(it) }
            ?: AssetType.GOLD
    }

    private fun parseDirectionOrNull(raw: String?): TradeDirection? {
        val cleaned = raw?.trim()?.uppercase(Locale.US) ?: return null
        return when {
            cleaned == "BUY" || cleaned == "LONG" -> TradeDirection.BUY
            cleaned == "SELL" || cleaned == "SHORT" -> TradeDirection.SELL
            else -> null
        }
    }

    private fun parseResultStatusOrNull(raw: String?): TradeStatus? {
        val cleaned = raw?.trim()?.uppercase(Locale.US) ?: return null
        return when {
            cleaned == "WIN" || cleaned == "PROFIT" || cleaned == "TP" || cleaned == "TP HIT" -> TradeStatus.WIN
            cleaned == "LOSS" || cleaned == "SL" || cleaned == "SL HIT" -> TradeStatus.LOSS
            cleaned == "BREAKEVEN" || cleaned == "BREAK EVEN" || cleaned == "BREAK_EVEN" || cleaned == "BE" -> TradeStatus.BREAKEVEN
            else -> null
        }
    }

    private fun parseDateOrBlank(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim()
        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) return trimmed
        return IstTimeEngine.normalizeDateString(trimmed) ?: ""
    }

    private fun parseTimeToCanonicalHmsOrBlank(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val parsed = IstTimeEngine.parseFlexibleCsvTimeToHms(raw.trim()) ?: return ""
        return String.format(Locale.US, "%02d:%02d:%02d", parsed.first, parsed.second, parsed.third)
    }

    private fun formatProvenanceSummary(map: Map<String, FieldProvenance>): String =
        map.entries.joinToString("; ") { "${it.key}=${it.value.name}" }
}
