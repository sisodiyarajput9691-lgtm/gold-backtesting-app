package com.example.analytics

import com.example.model.Trade
import com.example.model.TradeClassification
import com.example.model.TradeDirection
import com.example.model.TradeExit
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeStatus
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * Pure, deterministic Partial Exit & 9-Category Break Even Classification Engine for XAUUSD backtesting.
 *
 * Implements:
 * - Single full exit and multi-leg partial exits
 * - User's Partial Profit + Break Even rule:
 *   When an earlier partial closes in profit AND the remaining position closes at Break Even SL (Entry Price),
 *   TradeClassification = PARTIAL_PROFIT_BREAK_EVEN and strategy bucket = TradeStatus.BREAKEVEN,
 *   while preserving exact Gross Realized R, Gross P&L, and Net P&L (after commission/swap/other costs).
 * - Never classifies a trade as Break Even merely because SL was moved to entry while remaining volume is still open.
 * - Rejects exit sequences whose sum exceeds initialPositionSize.
 */
object PartialExitEngine {

    const val BREAKEVEN_R_TOLERANCE = 0.02
    const val BREAKEVEN_PRICE_TOLERANCE = 0.05 // $0.05 on XAUUSD
    const val VOLUME_EPSILON = 1e-6

    data class ExitInput(
        val id: String = "",
        val closedVolume: Double,
        val exitPrice: Double,
        val exitEpochMillis: Long = 0L,
        val exitDateIst: String = "",
        val exitTimeIst: String = "00:00:00",
        val explicitIndividualR: Double? = null,
        val explicitRealizedPnl: Double? = null,
        val exitReason: String = "",
        val auditNote: String = "",
        val isBreakEvenExit: Boolean = false,
        val exitType: String = "",
    )

    data class PartialExitSummary(
        val initialPositionSize: Double,
        val totalClosedVolume: Double,
        val remainingVolume: Double,
        val closedPercentage: Double,
        val remainingPercentage: Double,
        val weightedAverageExitPrice: Double?,
        val totalRealizedR: Double,          // Gross realized R-multiple
        val netRealizedR: Double,            // Net realized R-multiple after trading costs
        val totalRealizedPnl: Double,        // Net realized P&L (Gross - Commission - Swap - Other)
        val grossRealizedPnl: Double,        // Gross realized P&L before costs
        val totalTradingCosts: Double,       // Commission + Swap + Other Costs
        val partialProfitR: Double,          // Weighted R from profitable partial exit legs
        val remainingBeExitR: Double,        // Weighted R from final Break Even leg (typically 0.0)
        val lifecycleStatus: TradeLifecycleStatus,
        val finalOutcome: TradeStatus,
        val classification: TradeClassification,
        val computedExits: List<TradeExit>,
        val isValid: Boolean,
        val validationError: String? = null,
    )

    /**
     * Computes individual exit R-multiple relative to the original initial Stop Loss distance.
     * BUY:  (exitPrice - entryPrice) / (entryPrice - stopLoss)
     * SELL: (entryPrice - exitPrice) / (stopLoss - entryPrice)
     */
    fun computeIndividualExitR(
        direction: TradeDirection,
        entryPrice: Double,
        stopLoss: Double?,
        exitPrice: Double,
    ): Double? {
        if (stopLoss == null || entryPrice <= 0.0 || exitPrice <= 0.0) return null
        val riskDistance = when (direction) {
            TradeDirection.BUY -> entryPrice - stopLoss
            TradeDirection.SELL -> stopLoss - entryPrice
        }
        if (riskDistance <= VOLUME_EPSILON) return null
        val signedMove = when (direction) {
            TradeDirection.BUY -> exitPrice - entryPrice
            TradeDirection.SELL -> entryPrice - exitPrice
        }
        return signedMove / riskDistance
    }

    /**
     * Computes raw monetary P&L from configurable broker contract specification:
     * priceMovement * lotSize * contractMultiplier (e.g., XAUUSD standard = 100 oz/lot).
     */
    fun computeMonetaryPnlFromContractSpec(
        direction: TradeDirection,
        entryPrice: Double,
        exitPrice: Double,
        lotSize: Double,
        contractMultiplier: Double,
    ): Double {
        if (lotSize <= 0.0 || contractMultiplier <= 0.0) return 0.0
        val signedMove = when (direction) {
            TradeDirection.BUY -> exitPrice - entryPrice
            TradeDirection.SELL -> entryPrice - exitPrice
        }
        return signedMove * lotSize * contractMultiplier
    }

    /**
     * Computes initial monetary risk from entry, stop loss, lot size, and configurable contract multiplier.
     */
    fun computeInitialRiskAmount(
        entryPrice: Double,
        stopLoss: Double?,
        lotSize: Double,
        contractMultiplier: Double,
    ): Double? {
        if (stopLoss == null || lotSize <= 0.0 || contractMultiplier <= 0.0) return null
        val riskDistance = abs(entryPrice - stopLoss)
        if (riskDistance <= VOLUME_EPSILON) return null
        return riskDistance * lotSize * contractMultiplier
    }

    /**
     * Determines whether an individual exit leg closed at Break Even (Entry Price or explicit BE SL).
     */
    fun isLegBreakEvenExit(
        exit: ExitInput,
        entryPrice: Double,
        individualR: Double,
        breakEvenSlPrice: Double? = null,
    ): Boolean {
        if (exit.isBreakEvenExit) return true
        val reasonUpper = exit.exitReason.uppercase(Locale.US)
        val typeUpper = exit.exitType.uppercase(Locale.US)
        if (typeUpper == "BREAK_EVEN_SL" ||
            reasonUpper.contains("BE SL") ||
            reasonUpper.contains("BREAK EVEN") ||
            reasonUpper.contains("BREAKEVEN") ||
            reasonUpper == "BE"
        ) {
            // Confirm exit price is near entry/BE SL or individual R is near 0
            val refPrice = breakEvenSlPrice ?: entryPrice
            if (refPrice <= 0.0 || abs(exit.exitPrice - refPrice) <= BREAKEVEN_PRICE_TOLERANCE || abs(individualR) <= BREAKEVEN_R_TOLERANCE) {
                return true
            }
        }
        if (entryPrice > 0.0 && exit.exitPrice > 0.0 && abs(exit.exitPrice - entryPrice) <= BREAKEVEN_PRICE_TOLERANCE) {
            return true
        }
        if (breakEvenSlPrice != null && breakEvenSlPrice > 0.0 && abs(exit.exitPrice - breakEvenSlPrice) <= BREAKEVEN_PRICE_TOLERANCE) {
            return true
        }
        return abs(individualR) <= BREAKEVEN_R_TOLERANCE
    }

    /**
     * Evaluates a complete sequence of exits for a trade, enforcing volume bounds,
     * computing Gross/Net P&L and R, and determining the exact 9-category [TradeClassification].
     */
    fun evaluateExits(
        tradeId: String,
        direction: TradeDirection,
        entryPrice: Double,
        stopLoss: Double?,
        initialPositionSize: Double,
        initialRiskAmount: Double,
        exits: List<ExitInput>,
        commission: Double = 0.0,
        swap: Double = 0.0,
        otherCosts: Double = 0.0,
        contractMultiplier: Double = 0.0,
        stopLossMovedToBe: Boolean = false,
        breakEvenSlPrice: Double? = null,
        isKnownOpenTrade: Boolean = false,
    ): PartialExitSummary {
        val safeCosts = (commission + swap + otherCosts)
        val safeInitialSize = if (initialPositionSize > VOLUME_EPSILON) initialPositionSize else 1.0
        val effectiveRiskAmount = when {
            initialRiskAmount > VOLUME_EPSILON -> initialRiskAmount
            contractMultiplier > VOLUME_EPSILON ->
                computeInitialRiskAmount(entryPrice, stopLoss, safeInitialSize, contractMultiplier) ?: 0.0
            else -> 0.0
        }

        if (exits.isEmpty()) {
            val emptyClass = if (isKnownOpenTrade) TradeClassification.OPEN else TradeClassification.UNKNOWN
            return PartialExitSummary(
                initialPositionSize = safeInitialSize,
                totalClosedVolume = 0.0,
                remainingVolume = safeInitialSize,
                closedPercentage = 0.0,
                remainingPercentage = 100.0,
                weightedAverageExitPrice = null,
                totalRealizedR = 0.0,
                netRealizedR = if (effectiveRiskAmount > VOLUME_EPSILON && safeCosts != 0.0) -safeCosts / effectiveRiskAmount else 0.0,
                totalRealizedPnl = -safeCosts,
                grossRealizedPnl = 0.0,
                totalTradingCosts = safeCosts,
                partialProfitR = 0.0,
                remainingBeExitR = 0.0,
                lifecycleStatus = TradeLifecycleStatus.OPEN,
                finalOutcome = TradeStatus.BREAKEVEN,
                classification = emptyClass,
                computedExits = emptyList(),
                isValid = true,
            )
        }

        val badVolume = exits.firstOrNull { it.closedVolume <= 0.0 || !it.closedVolume.isFinite() }
        if (badVolume != null) {
            return invalidSummary(
                safeInitialSize,
                "Every partial exit must close a volume greater than zero.",
            )
        }

        val totalClosed = exits.sumOf { it.closedVolume }
        if (totalClosed > safeInitialSize + VOLUME_EPSILON) {
            return invalidSummary(
                safeInitialSize,
                "Total closed volume (${formatTrim(totalClosed)}) exceeds initial position size (${formatTrim(safeInitialSize)}).",
            )
        }

        var weightedPriceNumerator = 0.0
        var totalGrossR = 0.0
        var totalGrossPnl = 0.0
        var partialProfitR = 0.0
        var remainingBeExitR = 0.0
        val computed = mutableListOf<TradeExit>()
        val legIsBeList = mutableListOf<Boolean>()

        exits.forEachIndexed { idx, input ->
            val fraction = (input.closedVolume / safeInitialSize).coerceIn(0.0, 1.0)
            val derivedR = computeIndividualExitR(direction, entryPrice, stopLoss, input.exitPrice)
            val indivR = when {
                input.explicitIndividualR != null && input.explicitIndividualR.isFinite() -> input.explicitIndividualR
                derivedR != null -> derivedR
                input.explicitRealizedPnl != null && effectiveRiskAmount > VOLUME_EPSILON && fraction > VOLUME_EPSILON ->
                    input.explicitRealizedPnl / (effectiveRiskAmount * fraction)
                else -> 0.0
            }
            val weightedR = fraction * indivR
            val pnl = when {
                input.explicitRealizedPnl != null && input.explicitRealizedPnl.isFinite() -> input.explicitRealizedPnl
                effectiveRiskAmount > VOLUME_EPSILON -> weightedR * effectiveRiskAmount
                contractMultiplier > VOLUME_EPSILON ->
                    computeMonetaryPnlFromContractSpec(direction, entryPrice, input.exitPrice, input.closedVolume, contractMultiplier)
                else -> 0.0
            }

            val legIsBe = isLegBreakEvenExit(
                exit = input,
                entryPrice = entryPrice,
                individualR = indivR,
                breakEvenSlPrice = breakEvenSlPrice,
            )
            legIsBeList.add(legIsBe)

            val resolvedExitType = input.exitType.ifBlank {
                when {
                    legIsBe -> "BREAK_EVEN_SL"
                    indivR > BREAKEVEN_R_TOLERANCE -> if (exits.size > 1 && idx < exits.lastIndex) "PARTIAL_PROFIT" else "TAKE_PROFIT"
                    indivR < -BREAKEVEN_R_TOLERANCE -> "STOP_LOSS"
                    else -> "MANUAL"
                }
            }

            if (indivR > BREAKEVEN_R_TOLERANCE && !legIsBe) {
                partialProfitR += weightedR
            } else if (legIsBe) {
                remainingBeExitR += weightedR
            }

            weightedPriceNumerator += input.exitPrice * input.closedVolume
            totalGrossR += weightedR
            totalGrossPnl += pnl

            computed.add(
                TradeExit(
                    id = input.id.ifBlank { UUID.randomUUID().toString() },
                    tradeId = tradeId,
                    sequenceOrder = idx + 1,
                    closedVolume = input.closedVolume,
                    closedFraction = fraction,
                    exitPrice = input.exitPrice,
                    exitEpochMillis = input.exitEpochMillis,
                    exitDateIst = input.exitDateIst,
                    exitTimeIst = input.exitTimeIst,
                    individualExitR = indivR,
                    weightedRContribution = weightedR,
                    realizedPnl = pnl,
                    exitReason = input.exitReason,
                    auditNote = input.auditNote,
                    isBreakEvenExit = legIsBe,
                    exitType = resolvedExitType,
                    createdAtMillis = System.currentTimeMillis(),
                )
            )
        }

        // If Monetary Risk is known and Gross P&L was explicitly provided without stop-loss R derivation, sync R
        if (stopLoss == null && effectiveRiskAmount > VOLUME_EPSILON && abs(totalGrossR) <= VOLUME_EPSILON && abs(totalGrossPnl) > VOLUME_EPSILON) {
            totalGrossR = totalGrossPnl / effectiveRiskAmount
        }

        val netPnl = totalGrossPnl - safeCosts
        val netR = when {
            effectiveRiskAmount > VOLUME_EPSILON -> netPnl / effectiveRiskAmount
            safeCosts == 0.0 -> totalGrossR
            else -> totalGrossR
        }

        val remaining = (safeInitialSize - totalClosed).coerceAtLeast(0.0)
        val isFullyClosed = remaining <= VOLUME_EPSILON
        val closedPct = ((totalClosed / safeInitialSize) * 100.0).coerceIn(0.0, 100.0)
        val remainingPct = (100.0 - closedPct).coerceAtLeast(0.0)
        val avgExitPrice = if (totalClosed > VOLUME_EPSILON) weightedPriceNumerator / totalClosed else null

        val classification = classifyCompletedOrOpenTrade(
            computedExits = computed,
            legIsBeFlags = legIsBeList,
            isFullyClosed = isFullyClosed,
            totalGrossR = totalGrossR,
            stopLossMovedToBe = stopLossMovedToBe,
        )

        val finalOutcome = deriveStrategyStatus(
            classification = classification,
            totalGrossR = totalGrossR,
        )

        val lifecycle = when {
            !isFullyClosed && totalClosed > VOLUME_EPSILON -> TradeLifecycleStatus.PARTIALLY_CLOSED
            !isFullyClosed -> TradeLifecycleStatus.OPEN
            classification.isBreakEvenCategory() || finalOutcome == TradeStatus.BREAKEVEN -> TradeLifecycleStatus.BREAK_EVEN
            else -> TradeLifecycleStatus.CLOSED
        }

        return PartialExitSummary(
            initialPositionSize = safeInitialSize,
            totalClosedVolume = totalClosed,
            remainingVolume = if (isFullyClosed) 0.0 else remaining,
            closedPercentage = closedPct,
            remainingPercentage = if (isFullyClosed) 0.0 else remainingPct,
            weightedAverageExitPrice = avgExitPrice,
            totalRealizedR = totalGrossR,
            netRealizedR = netR,
            totalRealizedPnl = netPnl,
            grossRealizedPnl = totalGrossPnl,
            totalTradingCosts = safeCosts,
            partialProfitR = partialProfitR,
            remainingBeExitR = remainingBeExitR,
            lifecycleStatus = lifecycle,
            finalOutcome = finalOutcome,
            classification = classification,
            computedExits = computed,
            isValid = true,
        )
    }

    /**
     * Exact 9-category classification engine adhering to the User's Break Even Rule.
     *
     * Rules:
     * 1. If remaining volume > 0 -> OPEN (never classify as BE just because SL moved to entry!).
     * 2. If 0 exits -> UNKNOWN.
     * 3. Single full exit:
     *    - Closed at BE (Entry Price / ~0R) -> BREAK_EVEN
     *    - Closed in profit -> WIN
     *    - Closed in loss -> LOSS
     * 4. Multiple exits (partial + remaining):
     *    - Earlier partial(s) in profit AND final/remaining exit closed at Break Even SL -> PARTIAL_PROFIT_BREAK_EVEN
     *    - Earlier partial(s) in profit AND remaining closed in profit -> PARTIAL_PROFIT_WIN
     *    - Earlier partial(s) in profit AND remaining closed in loss (SL hit) -> PARTIAL_PROFIT_LOSS
     *    - Earlier partial(s) in loss (with or without remaining loss/BE) -> PARTIAL_LOSS (or BREAK_EVEN if exact 0R)
     */
    private fun classifyCompletedOrOpenTrade(
        computedExits: List<TradeExit>,
        legIsBeFlags: List<Boolean>,
        isFullyClosed: Boolean,
        totalGrossR: Double,
        @Suppress("UNUSED_PARAMETER") stopLossMovedToBe: Boolean,
    ): TradeClassification {
        if (!isFullyClosed) return TradeClassification.OPEN
        if (computedExits.isEmpty()) return TradeClassification.UNKNOWN

        if (computedExits.size == 1) {
            val leg = computedExits.first()
            val isBe = legIsBeFlags.firstOrNull() == true
            return when {
                isBe || abs(leg.individualExitR) <= BREAKEVEN_R_TOLERANCE -> TradeClassification.BREAK_EVEN
                leg.individualExitR > BREAKEVEN_R_TOLERANCE -> TradeClassification.WIN
                else -> TradeClassification.LOSS
            }
        }

        // Multiple exits (partial exits + final remaining closure)
        val earlierLegs = computedExits.dropLast(1)
        val finalLeg = computedExits.last()
        val finalLegIsBe = legIsBeFlags.lastOrNull() == true

        val hadPartialProfit = earlierLegs.any { it.individualExitR > BREAKEVEN_R_TOLERANCE }
        val hadPartialLoss = earlierLegs.any { it.individualExitR < -BREAKEVEN_R_TOLERANCE }

        return when {
            // CRITICAL USER RULE: Partial profit booked + remaining position hits BE Stop Loss
            hadPartialProfit && finalLegIsBe -> TradeClassification.PARTIAL_PROFIT_BREAK_EVEN

            // Partial profit booked + remaining position also closes in profit
            hadPartialProfit && finalLeg.individualExitR > BREAKEVEN_R_TOLERANCE ->
                TradeClassification.PARTIAL_PROFIT_WIN

            // Partial profit booked + remaining position hits original Stop Loss (or closes in loss)
            hadPartialProfit && finalLeg.individualExitR < -BREAKEVEN_R_TOLERANCE ->
                TradeClassification.PARTIAL_PROFIT_LOSS

            // Earlier partial(s) closed at a loss
            hadPartialLoss -> TradeClassification.PARTIAL_LOSS

            // Fallback when all legs are flat/BE
            abs(totalGrossR) <= BREAKEVEN_R_TOLERANCE -> TradeClassification.BREAK_EVEN
            totalGrossR > BREAKEVEN_R_TOLERANCE -> TradeClassification.WIN
            else -> TradeClassification.LOSS
        }
    }

    /**
     * Maps the 9-category [TradeClassification] into the 3-way [TradeStatus] bucket used by strategy counts.
     * Critically enforces User's Rule: PARTIAL_PROFIT_BREAK_EVEN -> TradeStatus.BREAKEVEN.
     */
    private fun deriveStrategyStatus(
        classification: TradeClassification,
        totalGrossR: Double,
    ): TradeStatus = when (classification) {
        TradeClassification.WIN,
        TradeClassification.PARTIAL_PROFIT_WIN -> TradeStatus.WIN

        TradeClassification.BREAK_EVEN,
        TradeClassification.PARTIAL_PROFIT_BREAK_EVEN -> TradeStatus.BREAKEVEN

        TradeClassification.LOSS,
        TradeClassification.PARTIAL_LOSS -> TradeStatus.LOSS

        TradeClassification.PARTIAL_PROFIT_LOSS -> when {
            abs(totalGrossR) <= BREAKEVEN_R_TOLERANCE -> TradeStatus.BREAKEVEN
            totalGrossR > BREAKEVEN_R_TOLERANCE -> TradeStatus.WIN
            else -> TradeStatus.LOSS
        }

        TradeClassification.OPEN,
        TradeClassification.UNKNOWN -> TradeStatus.BREAKEVEN
    }

    /**
     * Recomputes a [Trade] aggregate summary from its attached [TradeExit] records without altering
     * unrelated fields.
     */
    fun applyExitsToTrade(
        trade: Trade,
        exitInputs: List<ExitInput>,
        contractMultiplier: Double = 0.0,
    ): Result<Trade> {
        val summary = evaluateExits(
            tradeId = trade.id,
            direction = trade.directionEnum(),
            entryPrice = trade.entryPrice,
            stopLoss = trade.stopLoss,
            initialPositionSize = trade.initialPositionSize,
            initialRiskAmount = trade.riskAmount,
            exits = exitInputs,
            commission = trade.commission,
            swap = trade.swap,
            otherCosts = trade.otherCosts,
            contractMultiplier = contractMultiplier,
            stopLossMovedToBe = trade.stopLossMovedToBe,
            breakEvenSlPrice = trade.breakEvenSlPrice,
            isKnownOpenTrade = trade.lifecycleStatusEnum() == TradeLifecycleStatus.OPEN,
        )
        if (!summary.isValid) {
            return Result.failure(IllegalArgumentException(summary.validationError ?: "Invalid partial exits"))
        }

        val lastExit = summary.computedExits.maxByOrNull { it.exitEpochMillis.takeIf { ts -> ts > 0L } ?: it.sequenceOrder.toLong() }
        val resolvedExitEpoch = lastExit?.exitEpochMillis?.takeIf { it > 0L } ?: trade.exitEpochMillis
        val resolvedExitDate = lastExit?.exitDateIst?.takeIf { it.isNotBlank() } ?: trade.exitDateIst
        val resolvedExitTime = lastExit?.exitTimeIst?.takeIf { it.isNotBlank() } ?: trade.exitTimeIst

        val duration = if (trade.entryEpochMillis > 0L && resolvedExitEpoch >= trade.entryEpochMillis) {
            IstTimeEngine.calculateHoldingDurationSeconds(trade.entryEpochMillis, resolvedExitEpoch)
        } else {
            trade.holdingDurationSeconds
        }
        val overnight = if (trade.entryEpochMillis > 0L && resolvedExitEpoch > 0L) {
            IstTimeEngine.isOvernightIst(trade.entryEpochMillis, resolvedExitEpoch)
        } else {
            trade.overnightTrade
        }

        return Result.success(
            trade.copy(
                exitPrice = summary.weightedAverageExitPrice ?: trade.exitPrice,
                exitEpochMillis = resolvedExitEpoch,
                exitDateIst = resolvedExitDate,
                exitTimeIst = resolvedExitTime,
                holdingDurationSeconds = duration,
                overnightTrade = overnight,
                rMultiple = summary.totalRealizedR,
                netRMultiple = summary.netRealizedR,
                realizedRR = summary.totalRealizedR,
                grossRealizedPnl = summary.grossRealizedPnl,
                netRealizedPnl = summary.totalRealizedPnl,
                actualPnl = summary.totalRealizedPnl,
                status = summary.finalOutcome.name,
                lifecycleStatus = summary.lifecycleStatus.name,
                tradeClassification = summary.classification.name,
                exits = summary.computedExits,
                updatedAtMillis = System.currentTimeMillis(),
            )
        )
    }

    /**
     * Summarizes an existing [Trade] (handles both legacy single-exit trades and multi-exit trades).
     */
    fun summarizeTrade(trade: Trade, contractMultiplier: Double = 0.0): PartialExitSummary {
        if (trade.exits.isEmpty()) {
            val isOpen = trade.lifecycleStatusEnum() == TradeLifecycleStatus.OPEN
            val isClosed = !isOpen && trade.classificationEnum() != TradeClassification.UNKNOWN
            val grossPnl = trade.effectiveGrossPnl()
            val netPnl = trade.effectiveNetPnl()
            val costs = trade.totalTradingCosts()
            return PartialExitSummary(
                initialPositionSize = trade.initialPositionSize.coerceAtLeast(VOLUME_EPSILON),
                totalClosedVolume = if (isClosed) trade.initialPositionSize else 0.0,
                remainingVolume = if (isClosed) 0.0 else trade.initialPositionSize,
                closedPercentage = if (isClosed) 100.0 else 0.0,
                remainingPercentage = if (isClosed) 0.0 else 100.0,
                weightedAverageExitPrice = trade.exitPrice.takeIf { it > 0.0 },
                totalRealizedR = trade.rMultiple,
                netRealizedR = trade.effectiveNetR(),
                totalRealizedPnl = netPnl,
                grossRealizedPnl = grossPnl,
                totalTradingCosts = costs,
                partialProfitR = if (trade.rMultiple > 0.0) trade.rMultiple else 0.0,
                remainingBeExitR = 0.0,
                lifecycleStatus = trade.lifecycleStatusEnum(),
                finalOutcome = trade.statusEnum(),
                classification = trade.classificationEnum(),
                computedExits = emptyList(),
                isValid = true,
            )
        }
        return evaluateExits(
            tradeId = trade.id,
            direction = trade.directionEnum(),
            entryPrice = trade.entryPrice,
            stopLoss = trade.stopLoss,
            initialPositionSize = trade.initialPositionSize,
            initialRiskAmount = trade.riskAmount,
            exits = trade.exits.sortedBy { it.sequenceOrder }.map { ex ->
                ExitInput(
                    id = ex.id,
                    closedVolume = ex.closedVolume,
                    exitPrice = ex.exitPrice,
                    exitEpochMillis = ex.exitEpochMillis,
                    exitDateIst = ex.exitDateIst,
                    exitTimeIst = ex.exitTimeIst,
                    explicitIndividualR = ex.individualExitR,
                    explicitRealizedPnl = ex.realizedPnl,
                    exitReason = ex.exitReason,
                    auditNote = ex.auditNote,
                    isBreakEvenExit = ex.isBreakEvenExit,
                    exitType = ex.exitType,
                )
            },
            commission = trade.commission,
            swap = trade.swap,
            otherCosts = trade.otherCosts,
            contractMultiplier = contractMultiplier,
            stopLossMovedToBe = trade.stopLossMovedToBe,
            breakEvenSlPrice = trade.breakEvenSlPrice,
        )
    }

    /**
     * Checks if a proposed exit duplicates an existing exit leg (same timestamp, price, and volume).
     */
    fun isDuplicateExit(existing: List<TradeExit>, candidate: ExitInput): Boolean =
        existing.any { ex ->
            abs(ex.closedVolume - candidate.closedVolume) < 1e-4 &&
                abs(ex.exitPrice - candidate.exitPrice) < 0.01 &&
                (candidate.exitEpochMillis == 0L || ex.exitEpochMillis == candidate.exitEpochMillis)
        }

    private fun invalidSummary(initialSize: Double, error: String) = PartialExitSummary(
        initialPositionSize = initialSize,
        totalClosedVolume = 0.0,
        remainingVolume = initialSize,
        closedPercentage = 0.0,
        remainingPercentage = 100.0,
        weightedAverageExitPrice = null,
        totalRealizedR = 0.0,
        netRealizedR = 0.0,
        totalRealizedPnl = 0.0,
        grossRealizedPnl = 0.0,
        totalTradingCosts = 0.0,
        partialProfitR = 0.0,
        remainingBeExitR = 0.0,
        lifecycleStatus = TradeLifecycleStatus.OPEN,
        finalOutcome = TradeStatus.BREAKEVEN,
        classification = TradeClassification.UNKNOWN,
        computedExits = emptyList(),
        isValid = false,
        validationError = error,
    )

    private fun formatTrim(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString()
        else String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
}
