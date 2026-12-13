package com.example.analytics

import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeExit
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeStatus
import kotlin.math.abs

/**
 * Authoritative Partial Exit & Realized R Engine for Gold Edge.
 *
 * Core formula:
 *   Realized R = Sum(Closed Position Fraction × Individual Exit R)
 *
 * All exits are weighted by their actual closed volume against the original initialPositionSize
 * and referenced against the original initial risk (entryPrice -> initialStopLoss or initialRiskAmount).
 * One complete trade lifecycle with N partial exits ALWAYS counts as 1 trade.
 */
object PartialExitEngine {

    private const val VOLUME_EPSILON = 1e-6
    private const val BREAKEVEN_R_EPSILON = 0.005
    private const val BREAKEVEN_PNL_EPSILON = 0.01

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
    )

    data class PartialExitSummary(
        val initialPositionSize: Double,
        val totalClosedVolume: Double,
        val remainingVolume: Double,
        val closedPercentage: Double,
        val remainingPercentage: Double,
        val weightedAverageExitPrice: Double?,
        val totalRealizedR: Double,
        val totalRealizedPnl: Double,
        val finalOutcome: TradeStatus,
        val lifecycleStatus: TradeLifecycleStatus,
        val computedExits: List<TradeExit>,
        val validationError: String? = null,
    ) {
        val isValid: Boolean get() = validationError == null
    }

    /**
     * Computes individual R multiple for an exit price relative to entry price and initial stop loss.
     * Validates both BUY and SELL directions.
     *
     * BUY:  (exitPrice - entryPrice) / |entryPrice - stopLoss|
     * SELL: (entryPrice - exitPrice) / |entryPrice - stopLoss|
     */
    fun computeIndividualExitR(
        direction: TradeDirection,
        entryPrice: Double,
        stopLoss: Double?,
        exitPrice: Double,
    ): Double? {
        if (stopLoss == null) return null
        val riskDistance = abs(entryPrice - stopLoss)
        if (riskDistance <= VOLUME_EPSILON) return null
        val priceMove = when (direction) {
            TradeDirection.BUY -> exitPrice - entryPrice
            TradeDirection.SELL -> entryPrice - exitPrice
        }
        return priceMove / riskDistance
    }

    /**
     * Evaluates a list of exit transactions against a trade's original entry, direction, stop loss,
     * initial position size, and initial monetary risk.
     */
    fun evaluateExits(
        tradeId: String,
        direction: TradeDirection,
        entryPrice: Double,
        stopLoss: Double?,
        initialPositionSize: Double,
        initialRiskAmount: Double,
        exits: List<ExitInput>,
    ): PartialExitSummary {
        if (initialPositionSize <= VOLUME_EPSILON) {
            return PartialExitSummary(
                initialPositionSize = initialPositionSize,
                totalClosedVolume = 0.0,
                remainingVolume = 0.0,
                closedPercentage = 0.0,
                remainingPercentage = 0.0,
                weightedAverageExitPrice = null,
                totalRealizedR = 0.0,
                totalRealizedPnl = 0.0,
                finalOutcome = TradeStatus.BREAKEVEN,
                lifecycleStatus = TradeLifecycleStatus.OPEN,
                computedExits = emptyList(),
                validationError = "Initial position size must be greater than zero.",
            )
        }

        if (exits.isEmpty()) {
            return PartialExitSummary(
                initialPositionSize = initialPositionSize,
                totalClosedVolume = 0.0,
                remainingVolume = initialPositionSize,
                closedPercentage = 0.0,
                remainingPercentage = 100.0,
                weightedAverageExitPrice = null,
                totalRealizedR = 0.0,
                totalRealizedPnl = 0.0,
                finalOutcome = TradeStatus.BREAKEVEN,
                lifecycleStatus = TradeLifecycleStatus.OPEN,
                computedExits = emptyList(),
            )
        }

        var cumulativeVolume = 0.0
        var weightedPriceNumerator = 0.0
        var totalRealizedR = 0.0
        var totalRealizedPnl = 0.0
        val computed = mutableListOf<TradeExit>()

        exits.forEachIndexed { idx, input ->
            if (input.closedVolume <= VOLUME_EPSILON) {
                return invalidSummary(
                    initialPositionSize = initialPositionSize,
                    error = "Exit #${idx + 1} closed volume must be greater than zero.",
                )
            }
            cumulativeVolume += input.closedVolume
            if (cumulativeVolume > initialPositionSize + VOLUME_EPSILON) {
                return invalidSummary(
                    initialPositionSize = initialPositionSize,
                    error = "Total closed volume (${formatTrimmed(cumulativeVolume)}) exceeds initial position size (${formatTrimmed(initialPositionSize)}).",
                )
            }

            val fraction = (input.closedVolume / initialPositionSize).coerceIn(0.0, 1.0)
            val derivedRFromPrices = computeIndividualExitR(
                direction = direction,
                entryPrice = entryPrice,
                stopLoss = stopLoss,
                exitPrice = input.exitPrice,
            )
            val individualR = input.explicitIndividualR
                ?: derivedRFromPrices
                ?: if (input.explicitRealizedPnl != null && initialRiskAmount > VOLUME_EPSILON && fraction > VOLUME_EPSILON) {
                    input.explicitRealizedPnl / (initialRiskAmount * fraction)
                } else {
                    0.0
                }

            val weightedR = fraction * individualR
            val legPnl = input.explicitRealizedPnl ?: (weightedR * initialRiskAmount)

            weightedPriceNumerator += input.exitPrice * input.closedVolume
            totalRealizedR += weightedR
            totalRealizedPnl += legPnl

            computed.add(
                TradeExit(
                    id = input.id,
                    tradeId = tradeId,
                    sequenceOrder = idx + 1,
                    closedVolume = input.closedVolume,
                    closedFraction = fraction,
                    exitPrice = input.exitPrice,
                    exitEpochMillis = input.exitEpochMillis,
                    exitDateIst = input.exitDateIst,
                    exitTimeIst = input.exitTimeIst,
                    individualExitR = individualR,
                    weightedRContribution = weightedR,
                    realizedPnl = legPnl,
                    exitReason = input.exitReason,
                    auditNote = input.auditNote,
                )
            )
        }

        val remainingVol = (initialPositionSize - cumulativeVolume).coerceAtLeast(0.0)
        val isFullyClosed = remainingVol <= VOLUME_EPSILON
        val closedPct = ((cumulativeVolume / initialPositionSize) * 100.0).coerceIn(0.0, 100.0)
        val remainingPct = (100.0 - closedPct).coerceIn(0.0, 100.0)
        val avgExitPrice = if (cumulativeVolume > VOLUME_EPSILON) weightedPriceNumerator / cumulativeVolume else null

        val isBreakEven = abs(totalRealizedR) < BREAKEVEN_R_EPSILON &&
            (initialRiskAmount <= VOLUME_EPSILON || abs(totalRealizedPnl) < BREAKEVEN_PNL_EPSILON)

        val outcome = when {
            isBreakEven -> TradeStatus.BREAKEVEN
            totalRealizedR > BREAKEVEN_R_EPSILON -> TradeStatus.WIN
            totalRealizedR < -BREAKEVEN_R_EPSILON -> TradeStatus.LOSS
            totalRealizedPnl > BREAKEVEN_PNL_EPSILON -> TradeStatus.WIN
            totalRealizedPnl < -BREAKEVEN_PNL_EPSILON -> TradeStatus.LOSS
            else -> TradeStatus.BREAKEVEN
        }

        val lifecycle = when {
            !isFullyClosed -> TradeLifecycleStatus.PARTIALLY_CLOSED
            outcome == TradeStatus.BREAKEVEN -> TradeLifecycleStatus.BREAK_EVEN
            else -> TradeLifecycleStatus.CLOSED
        }

        return PartialExitSummary(
            initialPositionSize = initialPositionSize,
            totalClosedVolume = cumulativeVolume,
            remainingVolume = if (isFullyClosed) 0.0 else remainingVol,
            closedPercentage = if (isFullyClosed) 100.0 else closedPct,
            remainingPercentage = if (isFullyClosed) 0.0 else remainingPct,
            weightedAverageExitPrice = avgExitPrice,
            totalRealizedR = if (abs(totalRealizedR) < 1e-9) 0.0 else totalRealizedR,
            totalRealizedPnl = if (abs(totalRealizedPnl) < 1e-9) 0.0 else totalRealizedPnl,
            finalOutcome = outcome,
            lifecycleStatus = lifecycle,
            computedExits = computed,
        )
    }

    /**
     * Convenience helper: converts a Trade's existing exits into ExitInputs and evaluates them.
     */
    fun summarizeTrade(trade: Trade): PartialExitSummary {
        if (trade.exits.isEmpty()) {
            val initVol = trade.initialPositionSize.coerceAtLeast(0.0001)
            val isOpen = trade.lifecycleStatusEnum() == TradeLifecycleStatus.OPEN
            return PartialExitSummary(
                initialPositionSize = initVol,
                totalClosedVolume = if (isOpen) 0.0 else initVol,
                remainingVolume = if (isOpen) initVol else 0.0,
                closedPercentage = if (isOpen) 0.0 else 100.0,
                remainingPercentage = if (isOpen) 100.0 else 0.0,
                weightedAverageExitPrice = if (isOpen) null else trade.exitPrice.takeIf { it > 0.0 },
                totalRealizedR = trade.rMultiple,
                totalRealizedPnl = trade.actualPnl,
                finalOutcome = trade.statusEnum(),
                lifecycleStatus = trade.lifecycleStatusEnum(),
                computedExits = emptyList(),
            )
        }
        val inputs = trade.exits.sortedBy { it.sequenceOrder }.map { ex ->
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
            )
        }
        return evaluateExits(
            tradeId = trade.id,
            direction = trade.directionEnum(),
            entryPrice = trade.entryPrice,
            stopLoss = trade.stopLoss,
            initialPositionSize = trade.initialPositionSize.coerceAtLeast(0.0001),
            initialRiskAmount = trade.riskAmount,
            exits = inputs,
        )
    }

    /**
     * Applies validated exit transactions to a Trade, recalculating weighted average exit price,
     * total realized R, total realized P&L, final outcome, lifecycle status, and holding duration.
     */
    fun applyExitsToTrade(trade: Trade, exitInputs: List<ExitInput>): Result<Trade> {
        val summary = evaluateExits(
            tradeId = trade.id,
            direction = trade.directionEnum(),
            entryPrice = trade.entryPrice,
            stopLoss = trade.stopLoss,
            initialPositionSize = trade.initialPositionSize.coerceAtLeast(0.0001),
            initialRiskAmount = trade.riskAmount,
            exits = exitInputs,
        )
        if (!summary.isValid) {
            return Result.failure(IllegalArgumentException(summary.validationError ?: "Invalid partial exits"))
        }

        val latestExit = summary.computedExits.maxByOrNull { it.exitEpochMillis }
        val resolvedExitEpoch = latestExit?.exitEpochMillis?.takeIf { it >= trade.entryEpochMillis }
            ?: trade.exitEpochMillis.coerceAtLeast(trade.entryEpochMillis)
        val resolvedExitComp = if (resolvedExitEpoch > 0L) IstTimeEngine.fromEpochMillis(resolvedExitEpoch) else null
        val durationSec = if (resolvedExitEpoch >= trade.entryEpochMillis && trade.entryEpochMillis > 0L) {
            IstTimeEngine.calculateHoldingDurationSeconds(trade.entryEpochMillis, resolvedExitEpoch)
        } else {
            trade.holdingDurationSeconds
        }
        val overnight = if (resolvedExitEpoch > 0L && trade.entryEpochMillis > 0L) {
            IstTimeEngine.isOvernightIst(trade.entryEpochMillis, resolvedExitEpoch)
        } else {
            trade.overnightTrade
        }

        return Result.success(
            trade.copy(
                exits = summary.computedExits,
                exitPrice = summary.weightedAverageExitPrice ?: trade.exitPrice,
                exitEpochMillis = resolvedExitEpoch,
                exitDateIst = resolvedExitComp?.dateString ?: trade.exitDateIst,
                exitTimeIst = resolvedExitComp?.timeString ?: trade.exitTimeIst,
                holdingDurationSeconds = durationSec,
                overnightTrade = overnight,
                actualPnl = summary.totalRealizedPnl,
                rMultiple = summary.totalRealizedR,
                realizedRR = summary.totalRealizedR,
                status = summary.finalOutcome.name,
                lifecycleStatus = summary.lifecycleStatus.name,
            )
        )
    }

    /**
     * Checks whether a candidate exit duplicates an already recorded exit transaction.
     */
    fun isDuplicateExit(existing: List<TradeExit>, candidate: ExitInput): Boolean {
        return existing.any { ex ->
            abs(ex.closedVolume - candidate.closedVolume) < VOLUME_EPSILON &&
                abs(ex.exitPrice - candidate.exitPrice) < 0.001 &&
                ex.exitEpochMillis > 0L &&
                ex.exitEpochMillis == candidate.exitEpochMillis
        }
    }

    private fun invalidSummary(initialPositionSize: Double, error: String) = PartialExitSummary(
        initialPositionSize = initialPositionSize,
        totalClosedVolume = 0.0,
        remainingVolume = initialPositionSize,
        closedPercentage = 0.0,
        remainingPercentage = 100.0,
        weightedAverageExitPrice = null,
        totalRealizedR = 0.0,
        totalRealizedPnl = 0.0,
        finalOutcome = TradeStatus.BREAKEVEN,
        lifecycleStatus = TradeLifecycleStatus.OPEN,
        computedExits = emptyList(),
        validationError = error,
    )

    private fun formatTrimmed(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString()
        else String.format(java.util.Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
}
