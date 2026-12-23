package com.example.analytics

import com.example.model.AssetType
import com.example.model.BreakevenMode
import com.example.model.DateRangeFilter
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.TimeBucketMode
import com.example.model.Trade
import com.example.model.TradeClassification
import com.example.model.TradeDirection
import com.example.model.TradeSortOption
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.model.WinRateDenominatorMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Single centralized quantitative analytics engine for Gold Edge.
 * All UI screens consume outputs computed here — zero duplicate UI math.
 */
object AnalyticsEngine {

    data class FilterCriteria(
        val dateRange: DateRangeFilter = DateRangeFilter.ALL_TIME,
        val customStartDateIst: String = "",
        val customEndDateIst: String = "",
        val strategyId: String? = null,   // Strict strategyId isolation when specified
        val strategyName: String? = null, // null = All Strategies
        val direction: TradeDirection? = null, // null = All Directions
        val sessionFilter: String? = null,
        val statusFilter: TradeStatus? = null,
        val searchQuery: String = "",
        val assetFilter: AssetType = AssetType.ALL,
    )

    data class DashboardMetrics(
        val totalTrades: Int = 0,
        val winningTrades: Int = 0,
        val losingTrades: Int = 0,
        val breakevenTrades: Int = 0,          // Total BE including PARTIAL_PROFIT_BREAK_EVEN
        val partialProfitBeTrades: Int = 0,    // Subset of breakevenTrades that booked partial profit then hit BE SL
        val openTradesCount: Int = 0,
        val resolvedDenominator: Int = 0,
        val hasResolvedWinLoss: Boolean = false,
        val denominatorLabel: String = "Non-Breakeven Trades (W + L)",
        val winRate: Double = 0.0,
        val lossRate: Double = 0.0,
        val breakevenRate: Double = 0.0,
        val netProfit: Double = 0.0,
        val grossProfit: Double = 0.0,
        val grossLossAbs: Double = 0.0,
        val totalTradingCosts: Double = 0.0,
        val grossRealizedPnlTotal: Double = 0.0,
        val profitFactor: Double? = null, // null when 0 losses & >0 wins (infinite) or 0 trades
        val profitFactorInfinite: Boolean = false,
        val averageWin: Double = 0.0,
        val averageLoss: Double = 0.0,
        val totalRealizedR: Double = 0.0,
        val averageRMultiple: Double = 0.0,
        val averageWinningR: Double = 0.0,
        val averageLosingR: Double = 0.0,
        val averagePlannedRR: Double = 0.0,
        val realizedRiskReward: Double = 0.0,
        val expectancyR: Double = 0.0,
        val expectancyDollar: Double = 0.0,
        val standardDeviationPnl: Double = 0.0,
        val medianTradePnl: Double = 0.0,
        val bestTradePnl: Double = 0.0,
        val worstTradePnl: Double = 0.0,
        val bestDayDateIst: String? = null,
        val bestDayPnl: Double = 0.0,
        val worstDayDateIst: String? = null,
        val worstDayPnl: Double = 0.0,
        val highestProfitableDayDateIst: String? = null,
        val highestProfitableDayPnl: Double = 0.0,
        val averageTradesPerDay: Double = 0.0,
        val averageDailyPnl: Double = 0.0,
        val averageDailyR: Double = 0.0,
        val rulesFollowedPercent: Double = 0.0,
        val maxDrawdownDollar: Double = 0.0,
        val maxDrawdownPercent: Double = 0.0,
        val maxDrawdownR: Double = 0.0,
        val currentWinStreak: Int = 0,
        val currentLossStreak: Int = 0,
        val longestWinStreak: Int = 0,
        val longestLossStreak: Int = 0,
        val monetaryTradesCount: Int = 0,
    ) {
        val hasAnyMonetaryData: Boolean get() = monetaryTradesCount > 0
    }

    data class TimeBucketStats(
        val bucketIndex: Int,
        val label: String,      // e.g., "09:00 AM – 09:59 AM" or "09:00 AM – 09:29 AM"
        val shortLabel: String, // e.g., "09 AM" or "09:30 AM" for chart axes & compact cards
        val totalTrades: Int,
        val wins: Int,
        val losses: Int,
        val breakevens: Int,
        val winRate: Double,
        val netPnl: Double,
        val averageR: Double,
        val averageHoldingSeconds: Long,
    )

    data class HoldingStats(
        val overallAvgSeconds: Long = 0L,
        val winningAvgSeconds: Long = 0L,
        val losingAvgSeconds: Long = 0L,
        val buyAvgSeconds: Long = 0L,
        val sellAvgSeconds: Long = 0L,
        val longestSeconds: Long = 0L,
        val shortestSeconds: Long = 0L,
        val medianSeconds: Long = 0L,
        val validTimedTrades: Int = 0,
        val overnightTradesCount: Int = 0,
    )

    data class TimeAnalysisReport(
        val mode: TimeBucketMode,
        val intervalMinutes: Int,
        val entryBuckets: List<TimeBucketStats>,
        val exitHourlyBuckets: List<TimeBucketStats>,
        val mostProfitableEntry: TimeBucketStats?,
        val leastProfitableEntry: TimeBucketStats?,
        val highestWinRateEntry: TimeBucketStats?,
        val lowestWinRateEntry: TimeBucketStats?,
        val mostProfitableExit: TimeBucketStats?,
        val leastProfitableExit: TimeBucketStats?,
        val averageExitTimeIst: String,
        val holdingStats: HoldingStats,
        val holdingScatterPoints: List<Pair<Long, Double>>, // (durationSeconds, pnl)
    )

    data class WeekdayStats(
        val dayOfWeekMon1: Int,
        val dayName: String,
        val shortName: String,
        val totalTrades: Int,
        val wins: Int,
        val losses: Int,
        val breakevens: Int,
        val winRate: Double,
        val netProfit: Double,
        val averageProfit: Double,
        val averageR: Double,
        val profitFactor: Double?,
        val profitFactorInfinite: Boolean,
    )

    data class WeekdayAnalysisReport(
        val days: List<WeekdayStats>,
        val bestPerformingDay: WeekdayStats?,
        val worstPerformingDay: WeekdayStats?,
        val highestWinRateDay: WeekdayStats?,
        val lowestWinRateDay: WeekdayStats?,
    )

    data class SessionStats(
        val sessionCode: String,
        val displayName: String,
        val windowIstLabel: String,
        val totalTrades: Int,
        val wins: Int,
        val losses: Int,
        val breakevens: Int,
        val winRate: Double,
        val netPnl: Double,
        val averageR: Double,
        val profitFactor: Double?,
        val profitFactorInfinite: Boolean,
        val averageHoldingSeconds: Long,
    )

    data class SessionAnalysisReport(
        val sessions: List<SessionStats>,
        val bestSession: SessionStats?,
        val worstSession: SessionStats?,
    )

    data class StreakEvent(
        val type: TradeStatus,
        val length: Int,
        val cumulativePnl: Double,
        val startDateIst: String,
        val endDateIst: String,
    )

    data class StreakAnalysisReport(
        val breakevenMode: BreakevenMode,
        val longestWinningStreak: Int = 0,
        val longestLosingStreak: Int = 0,
        val longestBreakevenStreak: Int = 0,
        val currentWinningStreak: Int = 0,
        val currentLosingStreak: Int = 0,
        val currentBreakevenStreak: Int = 0,
        val averageWinningStreak: Double = 0.0,
        val averageLosingStreak: Double = 0.0,
        val totalWinningStreaks: Int = 0,
        val totalLosingStreaks: Int = 0,
        val totalStreaks: Int = 0,
        val maxProfitDuringWinStreak: Double = 0.0,
        val maxLossDuringLossStreak: Double = 0.0,
        val history: List<StreakEvent> = emptyList(),
    )

    data class EquityPoint(
        val index: Int,
        val label: String,
        val dateIst: String,
        val tradeCode: String,
        val cumulativePnlDollar: Double,
        val equityDollar: Double,
        val peakEquityDollar: Double,
        val drawdownDollar: Double,
        val drawdownPercent: Double,
        val cumulativeR: Double,
        val peakR: Double,
        val drawdownR: Double,
    )

    data class DrawdownAnalysisReport(
        val initialBalance: Double = 10000.0,
        val maxDrawdownDollar: Double = 0.0,
        val maxDrawdownPercent: Double = 0.0,
        val maxDrawdownR: Double = 0.0,
        val highestEquityPeakDollar: Double = 10000.0,
        val lowestEquityAfterPeakDollar: Double = 10000.0,
        val highestPeakR: Double = 0.0,
        val drawdownStartDateIst: String? = null,
        val drawdownTroughDateIst: String? = null,
        val drawdownRecoveryDateIst: String? = null,
        val recovered: Boolean = true,
        val currentDrawdownDollar: Double = 0.0,
        val currentDrawdownPercent: Double = 0.0,
        val currentDrawdownR: Double = 0.0,
        val recoveryDurationTrades: Int? = null,
        val longestDrawdownPeriodTrades: Int = 0,
        val drawdownDurationDays: Int = 0,
        val recoveryDurationDays: Int? = null,
        val recoveryFromPreviousPeakPercent: Double = 100.0,
        val recoveryFromPeakR: Double = 0.0,
        val tradeByTradePoints: List<EquityPoint> = emptyList(),
        val dailyPoints: List<EquityPoint> = emptyList(),
        val weeklyPoints: List<EquityPoint> = emptyList(),
        val monthlyPoints: List<EquityPoint> = emptyList(),
    )

    data class CalendarDaySummary(
        val dateIst: String,
        val dayOfMonth: Int,
        val netPnl: Double,
        val netR: Double = 0.0,
        val totalTrades: Int,
        val wins: Int,
        val losses: Int,
        val breakevens: Int,
        val winRate: Double,
        val trades: List<Trade>,
    )

    data class MonthlySummary(
        val yearMonth: String,
        val displayName: String,
        val netPnl: Double,
        val netR: Double = 0.0,
        val totalTrades: Int,
        val wins: Int,
        val losses: Int,
        val winRate: Double,
        val tradingDays: Int,
    )

    data class CalendarReport(
        val dayMap: Map<String, CalendarDaySummary>,
        val bestDay: CalendarDaySummary?,
        val worstDay: CalendarDaySummary?,
        val monthlySummaries: List<MonthlySummary>,
        val mostProfitableMonth: MonthlySummary?,
        val worstMonth: MonthlySummary?,
    )

    data class YearlySummary(
        val year: String,
        val totalTrades: Int,
        val wins: Int,
        val losses: Int,
        val breakevens: Int,
        val winRate: Double,
        val netPnl: Double,
        val netR: Double,
    )

    /**
     * Complete 25-metric strictly isolated strategy performance report (Part 8).
     */
    data class StrategyPerformance(
        val strategyId: String,
        val strategyName: String,
        val description: String,
        val setupRules: String,
        val exitRules: String = "",
        val riskParameters: String,
        val totalTrades: Int,
        val winningTrades: Int = 0,
        val losingTrades: Int = 0,
        val breakevenTrades: Int = 0,          // Includes both BREAK_EVEN and PARTIAL_PROFIT_BREAK_EVEN
        val partialProfitBeTrades: Int = 0,    // Count of PARTIAL_PROFIT_BREAK_EVEN trades
        val openTradesCount: Int = 0,
        val resolvedDenominator: Int = 0,
        val winRateDenominatorLabel: String = "Non-Breakeven Trades (W + L)",
        val winRate: Double,
        val lossRate: Double = 0.0,
        val breakevenRate: Double = 0.0,
        val grossProfit: Double = 0.0,
        val grossLossAbs: Double = 0.0,
        val netProfit: Double,
        val totalTradingCosts: Double = 0.0,
        val profitFactor: Double?,
        val profitFactorInfinite: Boolean,
        val averageRMultiple: Double = 0.0,
        val expectancyR: Double,
        val expectancyDollar: Double = 0.0,
        val maxDrawdownDollar: Double,
        val maxDrawdownPercent: Double,
        val maxDrawdownR: Double = 0.0,
        val maxWinningStreak: Int = 0,
        val maxLosingStreak: Int = 0,
        val bestTradingDay: String,
        val worstTradingDay: String = "—",
        val bestEntryHour: String,
        val bestSession: String,
        val worstSession: String = "—",
        val averageHoldingSeconds: Long = 0L,
        val averageRiskReward: Double = 0.0,
        val monthlyPerformance: List<MonthlySummary> = emptyList(),
        val yearlyPerformance: List<YearlySummary> = emptyList(),
        val assetType: String = AssetType.GOLD.code,
    )

    data class MalformedRrTradeInfo(
        val tradeId: String,
        val tradeCode: String,
        val dateIst: String,
        val statusLabel: String,
        val rawRrText: String,
        val rrStatus: AchievedRrStatus,
        val reason: String,
    )

    data class RiskRewardAnalyticsReport(
        val averageAchievedRR: Double? = null,
        val highestAchievedRR: Double? = null,
        val lowestAchievedRR: Double? = null,
        val validRrCount: Int = 0,
        val missingRrCount: Int = 0,
        val invalidRrCount: Int = 0,
        val totalTradesCount: Int = 0,
        val validRrPercentage: Double = 0.0,
        val averageNetR: Double? = null,
        val netRSufficientData: Boolean = false,
        val netRSampleCount: Int = 0,
        val averagePlannedRR: Double? = null,
        val outlierTradesCount: Int = 0,
        val flaggedTrades: List<MalformedRrTradeInfo> = emptyList(),
    )

    data class FullAnalyticsSnapshot(
        val filteredTrades: List<Trade>,
        val dashboard: DashboardMetrics,
        val timeAnalysis: TimeAnalysisReport,
        val weekdayAnalysis: WeekdayAnalysisReport,
        val sessionAnalysis: SessionAnalysisReport,
        val streakAnalysis: StreakAnalysisReport,
        val drawdownAnalysis: DrawdownAnalysisReport,
        val calendarReport: CalendarReport,
        val riskRewardAnalytics: RiskRewardAnalyticsReport = RiskRewardAnalyticsReport(),
    )

    fun filterTrades(
        allTrades: List<Trade>,
        criteria: FilterCriteria,
        nowEpochMillis: Long = IstTimeEngine.nowEpochMillis(),
    ): List<Trade> {
        val todayIst = IstTimeEngine.fromEpochMillis(nowEpochMillis).dateString
        val yesterdayIst = IstTimeEngine.addDaysToIstDate(todayIst, -1)
        val thisMonthStart = "${todayIst.take(7)}-01"
        val prevMonthBounds = previousMonthBoundsIst(todayIst)
        val startDateBound: String? = when (criteria.dateRange) {
            DateRangeFilter.ALL_TIME -> null
            DateRangeFilter.TODAY -> todayIst
            DateRangeFilter.YESTERDAY -> yesterdayIst
            DateRangeFilter.LAST_7_DAYS -> IstTimeEngine.addDaysToIstDate(todayIst, -6)
            DateRangeFilter.LAST_30_DAYS -> IstTimeEngine.addDaysToIstDate(todayIst, -29)
            DateRangeFilter.THIS_MONTH -> thisMonthStart
            DateRangeFilter.PREVIOUS_MONTH -> prevMonthBounds.first
            DateRangeFilter.LAST_90_DAYS -> IstTimeEngine.addDaysToIstDate(todayIst, -89)
            DateRangeFilter.CUSTOM -> criteria.customStartDateIst.takeIf { it.length == 10 }
        }
        val endDateBound: String? = when (criteria.dateRange) {
            DateRangeFilter.TODAY -> todayIst
            DateRangeFilter.YESTERDAY -> yesterdayIst
            DateRangeFilter.PREVIOUS_MONTH -> prevMonthBounds.second
            DateRangeFilter.CUSTOM -> criteria.customEndDateIst.takeIf { it.length == 10 }
            else -> null
        }

        val q = criteria.searchQuery.trim().lowercase(Locale.US)

        return allTrades.filter { trade ->
            if (criteria.assetFilter != AssetType.ALL && trade.assetTypeEnum() != criteria.assetFilter) {
                return@filter false
            }
            val tradeDate = effectiveEntryDateIst(trade)
            if (startDateBound != null && tradeDate < startDateBound) return@filter false
            if (endDateBound != null && tradeDate > endDateBound) return@filter false
            if (!criteria.strategyId.isNullOrBlank()) {
                if (trade.strategyId != criteria.strategyId) return@filter false
            } else if (!criteria.strategyName.isNullOrBlank() &&
                !trade.strategyName.equals(criteria.strategyName, ignoreCase = true)
            ) return@filter false
            if (criteria.direction != null && trade.directionEnum() != criteria.direction) return@filter false
            if (!criteria.sessionFilter.isNullOrBlank() &&
                !trade.sessionName.equals(criteria.sessionFilter, ignoreCase = true)
            ) return@filter false
            if (criteria.statusFilter != null && trade.statusEnum() != criteria.statusFilter) return@filter false
            if (q.isNotEmpty()) {
                val haystack = listOf(
                    trade.tradeCode,
                    trade.instrument,
                    trade.strategyName,
                    trade.setupName,
                    trade.sessionName,
                    trade.entryReason,
                    trade.exitReason,
                    trade.notes,
                    trade.entryDateIst,
                    trade.tags.joinToString(" "),
                ).joinToString(" ").lowercase(Locale.US)
                if (!haystack.contains(q)) return@filter false
            }
            true
        }
    }

    fun computeFullAnalytics(
        trades: List<Trade>,
        settings: UserSettings,
        overrideBucketMode: TimeBucketMode? = null,
        overrideCustomIntervalMinutes: Int? = null,
    ): FullAnalyticsSnapshot {
        val chronological = sortChronologically(trades)
        val streaks = computeStreakAnalysis(chronological, settings.breakevenModeEnum())
        val drawdown = computeDrawdownAndEquity(chronological, settings.initialBalance)
        val calendar = computeCalendarReport(chronological, settings.winRateDenominatorEnum())
        val dashboard = computeDashboardMetrics(chronological, settings, streaks, drawdown, calendar)
        val bucketMode = overrideBucketMode ?: settings.timeBucketModeEnum()
        val intervalMin = (overrideCustomIntervalMinutes ?: settings.customIntervalMinutes.toInt()).coerceIn(15, 240)
        val timeReport = computeTimeAnalysis(chronological, settings, bucketMode, intervalMin)
        val weekdayReport = computeWeekdayAnalysis(chronological, settings)
        val sessionReport = computeSessionAnalysis(chronological, settings)
        val rrReport = computeRiskRewardAnalytics(chronological)

        return FullAnalyticsSnapshot(
            filteredTrades = chronological,
            dashboard = dashboard,
            timeAnalysis = timeReport,
            weekdayAnalysis = weekdayReport,
            sessionAnalysis = sessionReport,
            streakAnalysis = streaks,
            drawdownAnalysis = drawdown,
            calendarReport = calendar,
            riskRewardAnalytics = rrReport,
        )
    }

    fun computeRiskRewardAnalytics(chronological: List<Trade>): RiskRewardAnalyticsReport {
        if (chronological.isEmpty()) return RiskRewardAnalyticsReport()

        val validValues = mutableListOf<Double>()
        var missingCount = 0
        var invalidCount = 0
        var outlierCount = 0
        val flagged = mutableListOf<MalformedRrTradeInfo>()

        val resolvedClosed = mutableListOf<Trade>()
        val confirmedNetRs = mutableListOf<Double>()
        var unconfirmedNetRCount = 0

        for (trade in chronological) {
            val resolvedRr = RiskRewardParser.resolveTradeAchievedRr(trade)
            val displayDate = IstTimeEngine.formatDateDdMmYyyy(effectiveEntryDateIst(trade))
            when (resolvedRr.status) {
                AchievedRrStatus.VALID -> {
                    val v = resolvedRr.value
                    if (v != null && v.isFinite() && v > 0.0) {
                        validValues.add(v)
                        if (resolvedRr.isOutlier) {
                            outlierCount++
                            flagged.add(
                                MalformedRrTradeInfo(
                                    tradeId = trade.id,
                                    tradeCode = trade.tradeCode,
                                    dateIst = displayDate,
                                    statusLabel = trade.status,
                                    rawRrText = resolvedRr.rawText,
                                    rrStatus = AchievedRrStatus.VALID,
                                    reason = resolvedRr.warningNote ?: "High R:R outlier (${formatRrRatio(v)})",
                                )
                            )
                        }
                    } else {
                        missingCount++
                    }
                }
                AchievedRrStatus.MISSING -> {
                    missingCount++
                }
                AchievedRrStatus.INVALID -> {
                    invalidCount++
                    flagged.add(
                        MalformedRrTradeInfo(
                            tradeId = trade.id,
                            tradeCode = trade.tradeCode,
                            dateIst = displayDate,
                            statusLabel = trade.status,
                            rawRrText = resolvedRr.rawText,
                            rrStatus = AchievedRrStatus.INVALID,
                            reason = resolvedRr.warningNote ?: "Malformed R:R '${resolvedRr.rawText}'",
                        )
                    )
                }
            }

            if (!trade.isOpenOrUnknown()) {
                resolvedClosed.add(trade)
                val netR = RiskRewardParser.resolveConfirmedNetR(trade)
                if (netR != null) {
                    confirmedNetRs.add(netR)
                } else {
                    unconfirmedNetRCount++
                }
            }
        }

        val totalCount = chronological.size
        val validCount = validValues.size
        val validPct = if (totalCount > 0) (validCount.toDouble() / totalCount.toDouble()) * 100.0 else 0.0

        val netRSufficient = resolvedClosed.isNotEmpty() &&
            unconfirmedNetRCount == 0 &&
            confirmedNetRs.isNotEmpty()
        val avgNetR = if (netRSufficient) confirmedNetRs.average() else null

        val plannedValues = chronological.map { it.plannedRR }.filter { it.isFinite() && it > 0.0 }
        val avgPlanned = if (plannedValues.isNotEmpty()) plannedValues.average() else null

        return RiskRewardAnalyticsReport(
            averageAchievedRR = if (validValues.isNotEmpty()) validValues.average() else null,
            highestAchievedRR = validValues.maxOrNull(),
            lowestAchievedRR = validValues.minOrNull(),
            validRrCount = validCount,
            missingRrCount = missingCount,
            invalidRrCount = invalidCount,
            totalTradesCount = totalCount,
            validRrPercentage = validPct,
            averageNetR = avgNetR,
            netRSufficientData = netRSufficient,
            netRSampleCount = if (netRSufficient) confirmedNetRs.size else 0,
            averagePlannedRR = avgPlanned,
            outlierTradesCount = outlierCount,
            flaggedTrades = flagged,
        )
    }

    fun sortChronologically(trades: List<Trade>): List<Trade> =
        trades.sortedWith(
            compareBy<Trade> { it.entryEpochMillis }
                .thenBy { it.exitEpochMillis }
                .thenBy { it.tradeCode }
        )

    fun sortTrades(trades: List<Trade>, option: TradeSortOption): List<Trade> = when (option) {
        TradeSortOption.NEWEST -> trades.sortedWith(
            compareByDescending<Trade> { it.entryEpochMillis }.thenByDescending { it.tradeCode }
        )
        TradeSortOption.OLDEST -> sortChronologically(trades)
        TradeSortOption.HIGHEST_PNL -> trades.sortedWith(
            compareByDescending<Trade> { it.actualPnl }.thenByDescending { it.entryEpochMillis }
        )
        TradeSortOption.LOWEST_PNL -> trades.sortedWith(
            compareBy<Trade> { it.actualPnl }.thenByDescending { it.entryEpochMillis }
        )
        TradeSortOption.HIGHEST_R -> trades.sortedWith(
            compareByDescending<Trade> { it.rMultiple }.thenByDescending { it.entryEpochMillis }
        )
    }

    private fun previousMonthBoundsIst(todayIst: String): Pair<String, String> {
        val parts = todayIst.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: 2026
        val month = parts.getOrNull(1)?.toIntOrNull() ?: 1
        val prevYear = if (month == 1) year - 1 else year
        val prevMonth = if (month == 1) 12 else month - 1
        val daysInPrevMonth = IstTimeEngine.daysInMonth(prevYear, prevMonth)
        val start = String.format(Locale.US, "%04d-%02d-01", prevYear, prevMonth)
        val end = String.format(Locale.US, "%04d-%02d-%02d", prevYear, prevMonth, daysInPrevMonth)
        return start to end
    }

    private fun effectiveEntryDateIst(trade: Trade): String =
        if (trade.entryEpochMillis > 0L) {
            IstTimeEngine.fromEpochMillis(trade.entryEpochMillis).dateString
        } else {
            trade.entryDateIst
        }

    private fun effectiveDenominator(
        wins: Int,
        losses: Int,
        breakevens: Int,
        mode: WinRateDenominatorMode,
    ): Int = when (mode) {
        WinRateDenominatorMode.ALL_TRADES -> wins + losses + breakevens
        WinRateDenominatorMode.EXCLUDE_BREAKEVEN -> wins + losses
    }

    private fun computeProfitFactor(grossProfit: Double, grossLossAbs: Double): Pair<Double?, Boolean> {
        return when {
            grossLossAbs > 0.0 -> Pair(grossProfit / grossLossAbs, false)
            grossProfit > 0.0 -> Pair(null, true) // Infinite PF (no losses, positive profit)
            else -> Pair(0.0, false)
        }
    }

    private fun computeDashboardMetrics(
        chronological: List<Trade>,
        settings: UserSettings,
        streaks: StreakAnalysisReport,
        drawdown: DrawdownAnalysisReport,
        calendar: CalendarReport,
    ): DashboardMetrics {
        val total = chronological.size
        val denomMode = settings.winRateDenominatorEnum()
        val denomLabel = if (denomMode == WinRateDenominatorMode.ALL_TRADES) {
            "All Resolved Trades (W + L + BE)"
        } else {
            "Non-Breakeven Trades (W + L)"
        }
        if (total == 0) {
            return DashboardMetrics(denominatorLabel = denomLabel)
        }

        val resolvedTrades = chronological.filter { !it.isOpenOrUnknown() }
        val openCount = chronological.size - resolvedTrades.size

        fun effectiveCategory(trade: Trade): TradeStatus = when {
            trade.classificationEnum().isBreakEvenCategory() -> TradeStatus.BREAKEVEN
            else -> trade.statusEnum()
        }

        val winsList = resolvedTrades.filter { effectiveCategory(it) == TradeStatus.WIN }
        val lossesList = resolvedTrades.filter { effectiveCategory(it) == TradeStatus.LOSS }
        val beList = resolvedTrades.filter { effectiveCategory(it) == TradeStatus.BREAKEVEN }
        val partialBeCount = resolvedTrades.count { it.classificationEnum() == TradeClassification.PARTIAL_PROFIT_BREAK_EVEN }

        val wins = winsList.size
        val losses = lossesList.size
        val breakevens = beList.size
        val resolvedTotal = resolvedTrades.size
        val denom = effectiveDenominator(wins, losses, breakevens, denomMode)

        val winRate = if (denom > 0) (wins.toDouble() / denom.toDouble()) * 100.0 else 0.0
        val lossRate = if (denom > 0) (losses.toDouble() / denom.toDouble()) * 100.0 else 0.0
        val breakevenRate = if (resolvedTotal > 0) (breakevens.toDouble() / resolvedTotal.toDouble()) * 100.0 else 0.0

        // Preserve realized financial profit & R from PARTIAL_PROFIT_BREAK_EVEN trades!
        val grossProfit = chronological.filter { it.actualPnl > 0.0 }.sumOf { it.actualPnl }
        val grossLossAbs = chronological.filter { it.actualPnl < 0.0 }.sumOf { abs(it.actualPnl) }
        val netProfit = grossProfit - grossLossAbs
        val totalTradingCosts = chronological.sumOf { it.totalTradingCosts() }
        val grossRealizedPnlTotal = chronological.sumOf { it.effectiveGrossPnl() }
        val (pf, pfInfinite) = computeProfitFactor(grossProfit, grossLossAbs)

        val avgWin = if (wins > 0) winsList.sumOf { it.actualPnl } / wins else 0.0
        val avgLoss = if (losses > 0) lossesList.sumOf { abs(it.actualPnl) } / losses else 0.0
        val realizedRR = if (avgLoss > 0.0) avgWin / avgLoss else 0.0
        val plannedRRs = chronological.map { it.plannedRR }.filter { it > 0.0 }
        val avgPlannedRR = if (plannedRRs.isNotEmpty()) plannedRRs.average() else 0.0

        val totalR = chronological.sumOf { it.rMultiple }
        val avgR = totalR / total.toDouble()
        val expectancyR = if (denom > 0) totalR / denom.toDouble() else if (total > 0) totalR / total.toDouble() else 0.0
        val expectancyDollar = netProfit / total.toDouble()

        val avgWinningR = if (wins > 0) winsList.sumOf { it.rMultiple } / wins else 0.0
        val avgLosingR = if (losses > 0) lossesList.sumOf { abs(it.rMultiple) } / losses else 0.0

        // Standard deviation (sample if n>1 else 0)
        val meanPnl = netProfit / total.toDouble()
        val stdDevPnl = if (total > 1) {
            val variance = chronological.sumOf { (it.actualPnl - meanPnl) * (it.actualPnl - meanPnl) } / (total - 1)
            sqrt(variance)
        } else 0.0

        val sortedPnls = chronological.map { it.actualPnl }.sorted()
        val medianPnl = if (sortedPnls.size % 2 == 1) {
            sortedPnls[sortedPnls.size / 2]
        } else {
            (sortedPnls[sortedPnls.size / 2 - 1] + sortedPnls[sortedPnls.size / 2]) / 2.0
        }

        val bestTradePnl = sortedPnls.lastOrNull() ?: 0.0
        val worstTradePnl = sortedPnls.firstOrNull() ?: 0.0

        val tradingDaysCount = calendar.dayMap.size
        val avgTradesPerDay = if (tradingDaysCount > 0) total.toDouble() / tradingDaysCount else 0.0
        val avgDailyPnl = if (tradingDaysCount > 0) netProfit / tradingDaysCount else 0.0
        val avgDailyR = if (tradingDaysCount > 0) totalR / tradingDaysCount else 0.0
        val rulesFollowedPct = (chronological.count { it.ruleFollowed }.toDouble() / total) * 100.0
        val highestProfitableDay = calendar.dayMap.values.filter { it.netPnl > 0.0 }.maxByOrNull { it.netPnl }

        return DashboardMetrics(
            totalTrades = total,
            winningTrades = wins,
            losingTrades = losses,
            breakevenTrades = breakevens,
            partialProfitBeTrades = partialBeCount,
            openTradesCount = openCount,
            resolvedDenominator = denom,
            hasResolvedWinLoss = denom > 0,
            denominatorLabel = denomLabel,
            winRate = winRate,
            lossRate = lossRate,
            breakevenRate = breakevenRate,
            netProfit = netProfit,
            grossProfit = grossProfit,
            grossLossAbs = grossLossAbs,
            totalTradingCosts = totalTradingCosts,
            grossRealizedPnlTotal = grossRealizedPnlTotal,
            profitFactor = pf,
            profitFactorInfinite = pfInfinite,
            averageWin = avgWin,
            averageLoss = avgLoss,
            totalRealizedR = totalR,
            averageRMultiple = avgR,
            averageWinningR = avgWinningR,
            averageLosingR = avgLosingR,
            averagePlannedRR = avgPlannedRR,
            realizedRiskReward = realizedRR,
            expectancyR = expectancyR,
            expectancyDollar = expectancyDollar,
            standardDeviationPnl = stdDevPnl,
            medianTradePnl = medianPnl,
            bestTradePnl = bestTradePnl,
            worstTradePnl = worstTradePnl,
            bestDayDateIst = calendar.bestDay?.dateIst,
            bestDayPnl = calendar.bestDay?.netPnl ?: 0.0,
            worstDayDateIst = calendar.worstDay?.dateIst,
            worstDayPnl = calendar.worstDay?.netPnl ?: 0.0,
            highestProfitableDayDateIst = highestProfitableDay?.dateIst,
            highestProfitableDayPnl = highestProfitableDay?.netPnl ?: 0.0,
            averageTradesPerDay = avgTradesPerDay,
            averageDailyPnl = avgDailyPnl,
            averageDailyR = avgDailyR,
            rulesFollowedPercent = rulesFollowedPct,
            maxDrawdownDollar = drawdown.maxDrawdownDollar,
            maxDrawdownPercent = drawdown.maxDrawdownPercent,
            maxDrawdownR = drawdown.maxDrawdownR,
            currentWinStreak = streaks.currentWinningStreak,
            currentLossStreak = streaks.currentLosingStreak,
            longestWinStreak = streaks.longestWinningStreak,
            longestLossStreak = streaks.longestLosingStreak,
            monetaryTradesCount = chronological.count { it.hasMonetaryPnl },
        )
    }

    fun computeTimeAnalysis(
        chronological: List<Trade>,
        settings: UserSettings,
        mode: TimeBucketMode,
        customIntervalMinutes: Int,
    ): TimeAnalysisReport {
        val interval = when (mode) {
            TimeBucketMode.HOURLY -> 60
            TimeBucketMode.HALF_HOUR -> 30
            TimeBucketMode.CUSTOM -> customIntervalMinutes.coerceIn(15, 240)
        }
        val denomMode = settings.winRateDenominatorEnum()
        val totalBuckets = (1440 + interval - 1) / interval

        val entryGrouped = chronological.groupBy { trade ->
            val comp = IstTimeEngine.fromEpochMillis(trade.entryEpochMillis)
            (comp.minuteOfDay / interval).coerceIn(0, totalBuckets - 1)
        }

        val entryBuckets = (0 until totalBuckets).map { idx ->
            val startMin = idx * interval
            val endMin = ((idx + 1) * interval - 1).coerceAtMost(1439)
            val label = "${IstTimeEngine.formatMinuteOfDay(startMin.toLong())} – ${IstTimeEngine.formatMinuteOfDay(endMin.toLong())}"
            val shortLabel = IstTimeEngine.formatMinuteOfDayShort(
                minuteOfDay = startMin.toLong(),
                preferCompactHour = interval >= 60,
            )
            buildBucketStats(idx, label, shortLabel, entryGrouped[idx].orEmpty(), denomMode)
        }

        val exitGrouped = chronological.groupBy { trade ->
            IstTimeEngine.fromEpochMillis(trade.exitEpochMillis).hour.coerceIn(0, 23)
        }

        val exitHourlyBuckets = (0..23).map { hour ->
            val startMin = hour * 60L
            val endMin = startMin + 59L
            val label = "${IstTimeEngine.formatMinuteOfDay(startMin)} – ${IstTimeEngine.formatMinuteOfDay(endMin)}"
            val shortLabel = IstTimeEngine.formatCompactHour12(hour)
            buildBucketStats(hour, label, shortLabel, exitGrouped[hour].orEmpty(), denomMode)
        }

        val activeEntry = entryBuckets.filter { it.totalTrades > 0 }
        val activeExit = exitHourlyBuckets.filter { it.totalTrades > 0 }

        val avgExitMin = if (chronological.isNotEmpty()) {
            chronological.map { IstTimeEngine.fromEpochMillis(it.exitEpochMillis).minuteOfDay }.average().toLong()
        } else 0L
        val avgExitTime = if (chronological.isNotEmpty()) "${IstTimeEngine.formatMinuteOfDay(avgExitMin)} IST" else "—"

        val validTimed = chronological.filter { it.holdingDurationSeconds >= 0L && it.exitEpochMillis >= it.entryEpochMillis }
        val holdingStats = computeHoldingStats(validTimed)

        val scatter = validTimed.map { it.holdingDurationSeconds to it.actualPnl }

        return TimeAnalysisReport(
            mode = mode,
            intervalMinutes = interval,
            entryBuckets = entryBuckets,
            exitHourlyBuckets = exitHourlyBuckets,
            mostProfitableEntry = activeEntry.maxByOrNull { it.netPnl },
            leastProfitableEntry = activeEntry.minByOrNull { it.netPnl },
            highestWinRateEntry = activeEntry.maxByOrNull { it.winRate },
            lowestWinRateEntry = activeEntry.minByOrNull { it.winRate },
            mostProfitableExit = activeExit.maxByOrNull { it.netPnl },
            leastProfitableExit = activeExit.minByOrNull { it.netPnl },
            averageExitTimeIst = avgExitTime,
            holdingStats = holdingStats,
            holdingScatterPoints = scatter,
        )
    }

    private fun buildBucketStats(
        idx: Int,
        label: String,
        shortLabel: String,
        bucketTrades: List<Trade>,
        denomMode: WinRateDenominatorMode,
    ): TimeBucketStats {
        val total = bucketTrades.size
        val wins = bucketTrades.count { it.statusEnum() == TradeStatus.WIN }
        val losses = bucketTrades.count { it.statusEnum() == TradeStatus.LOSS }
        val bes = bucketTrades.count { it.statusEnum() == TradeStatus.BREAKEVEN }
        val denom = effectiveDenominator(wins, losses, bes, denomMode)
        val winRate = if (denom > 0) (wins.toDouble() / denom) * 100.0 else 0.0
        val netPnl = bucketTrades.sumOf { it.actualPnl }
        val avgR = if (total > 0) bucketTrades.sumOf { it.rMultiple } / total else 0.0
        val avgHold = if (total > 0) bucketTrades.sumOf { it.holdingDurationSeconds.coerceAtLeast(0L) } / total else 0L
        return TimeBucketStats(
            bucketIndex = idx,
            label = label,
            shortLabel = shortLabel,
            totalTrades = total,
            wins = wins,
            losses = losses,
            breakevens = bes,
            winRate = winRate,
            netPnl = netPnl,
            averageR = avgR,
            averageHoldingSeconds = avgHold,
        )
    }

    private fun computeHoldingStats(validTimed: List<Trade>): HoldingStats {
        if (validTimed.isEmpty()) return HoldingStats()
        fun avgSec(list: List<Trade>): Long =
            if (list.isEmpty()) 0L else list.sumOf { it.holdingDurationSeconds } / list.size

        val durations = validTimed.map { it.holdingDurationSeconds }.sorted()
        val median = if (durations.size % 2 == 1) {
            durations[durations.size / 2]
        } else {
            (durations[durations.size / 2 - 1] + durations[durations.size / 2]) / 2L
        }

        return HoldingStats(
            overallAvgSeconds = avgSec(validTimed),
            winningAvgSeconds = avgSec(validTimed.filter { it.statusEnum() == TradeStatus.WIN }),
            losingAvgSeconds = avgSec(validTimed.filter { it.statusEnum() == TradeStatus.LOSS }),
            buyAvgSeconds = avgSec(validTimed.filter { it.directionEnum() == TradeDirection.BUY }),
            sellAvgSeconds = avgSec(validTimed.filter { it.directionEnum() == TradeDirection.SELL }),
            longestSeconds = durations.last(),
            shortestSeconds = durations.first(),
            medianSeconds = median,
            validTimedTrades = validTimed.size,
            overnightTradesCount = validTimed.count { it.overnightTrade },
        )
    }

    fun computeWeekdayAnalysis(
        chronological: List<Trade>,
        settings: UserSettings,
    ): WeekdayAnalysisReport {
        val denomMode = settings.winRateDenominatorEnum()
        val grouped = chronological.groupBy { trade ->
            IstTimeEngine.fromEpochMillis(trade.entryEpochMillis).dayOfWeekMon1
        }
        val days = (1..7).map { dow ->
            val list = grouped[dow].orEmpty()
            val total = list.size
            val wins = list.count { it.statusEnum() == TradeStatus.WIN }
            val losses = list.count { it.statusEnum() == TradeStatus.LOSS }
            val bes = list.count { it.statusEnum() == TradeStatus.BREAKEVEN }
            val denom = effectiveDenominator(wins, losses, bes, denomMode)
            val winRate = if (denom > 0) (wins.toDouble() / denom) * 100.0 else 0.0
            val grossProfit = list.filter { it.actualPnl > 0.0 }.sumOf { it.actualPnl }
            val grossLossAbs = list.filter { it.actualPnl < 0.0 }.sumOf { abs(it.actualPnl) }
            val netProfit = grossProfit - grossLossAbs
            val avgProfit = if (total > 0) netProfit / total else 0.0
            val avgR = if (total > 0) list.sumOf { it.rMultiple } / total else 0.0
            val (pf, pfInf) = computeProfitFactor(grossProfit, grossLossAbs)

            WeekdayStats(
                dayOfWeekMon1 = dow,
                dayName = IstTimeEngine.weekdayName(dow),
                shortName = IstTimeEngine.weekdayShort(dow),
                totalTrades = total,
                wins = wins,
                losses = losses,
                breakevens = bes,
                winRate = winRate,
                netProfit = netProfit,
                averageProfit = avgProfit,
                averageR = avgR,
                profitFactor = pf,
                profitFactorInfinite = pfInf,
            )
        }
        val active = days.filter { it.totalTrades > 0 }
        return WeekdayAnalysisReport(
            days = days,
            bestPerformingDay = active.maxByOrNull { it.netProfit },
            worstPerformingDay = active.minByOrNull { it.netProfit },
            highestWinRateDay = active.maxByOrNull { it.winRate },
            lowestWinRateDay = active.minByOrNull { it.winRate },
        )
    }

    fun computeSessionAnalysis(
        chronological: List<Trade>,
        settings: UserSettings,
    ): SessionAnalysisReport {
        val denomMode = settings.winRateDenominatorEnum()
        val sessionDefs = listOf(
            Triple(
                SessionKey.ASIA.code,
                "Asian Session",
                "${IstTimeEngine.formatMinuteOfDay(settings.asiaStartMinute)} – ${IstTimeEngine.formatMinuteOfDay(settings.asiaEndMinute)} IST",
            ),
            Triple(
                SessionKey.LONDON.code,
                "London Session",
                "${IstTimeEngine.formatMinuteOfDay(settings.londonStartMinute)} – ${IstTimeEngine.formatMinuteOfDay(settings.londonEndMinute)} IST",
            ),
            Triple(
                SessionKey.NEW_YORK.code,
                "New York Session",
                "${IstTimeEngine.formatMinuteOfDay(settings.newYorkStartMinute)} – ${IstTimeEngine.formatMinuteOfDay(settings.newYorkEndMinute)} IST",
            ),
            Triple(
                SessionKey.CUSTOM.code,
                settings.customSessionName.ifBlank { "Custom Session" },
                "${IstTimeEngine.formatMinuteOfDay(settings.customStartMinute)} – ${IstTimeEngine.formatMinuteOfDay(settings.customEndMinute)} IST",
            ),
        )

        val grouped = chronological.groupBy { trade ->
            SessionKey.fromString(trade.sessionName).code
        }

        val stats = sessionDefs.map { (code, name, windowLabel) ->
            val list = grouped[code].orEmpty()
            val total = list.size
            val wins = list.count { it.statusEnum() == TradeStatus.WIN }
            val losses = list.count { it.statusEnum() == TradeStatus.LOSS }
            val bes = list.count { it.statusEnum() == TradeStatus.BREAKEVEN }
            val denom = effectiveDenominator(wins, losses, bes, denomMode)
            val winRate = if (denom > 0) (wins.toDouble() / denom) * 100.0 else 0.0
            val grossProfit = list.filter { it.actualPnl > 0.0 }.sumOf { it.actualPnl }
            val grossLossAbs = list.filter { it.actualPnl < 0.0 }.sumOf { abs(it.actualPnl) }
            val netPnl = grossProfit - grossLossAbs
            val avgR = if (total > 0) list.sumOf { it.rMultiple } / total else 0.0
            val (pf, pfInf) = computeProfitFactor(grossProfit, grossLossAbs)
            val avgHold = if (total > 0) list.sumOf { it.holdingDurationSeconds.coerceAtLeast(0L) } / total else 0L

            SessionStats(
                sessionCode = code,
                displayName = name,
                windowIstLabel = windowLabel,
                totalTrades = total,
                wins = wins,
                losses = losses,
                breakevens = bes,
                winRate = winRate,
                netPnl = netPnl,
                averageR = avgR,
                profitFactor = pf,
                profitFactorInfinite = pfInf,
                averageHoldingSeconds = avgHold,
            )
        }

        val active = stats.filter { it.totalTrades > 0 }
        return SessionAnalysisReport(
            sessions = stats,
            bestSession = active.maxByOrNull { it.netPnl },
            worstSession = active.minByOrNull { it.netPnl },
        )
    }

    fun computeStreakAnalysis(
        chronological: List<Trade>,
        breakevenMode: BreakevenMode,
    ): StreakAnalysisReport {
        if (chronological.isEmpty()) {
            return StreakAnalysisReport(breakevenMode = breakevenMode)
        }

        val events = mutableListOf<StreakEvent>()
        var currentType: TradeStatus? = null
        var currentLen = 0
        var currentPnl = 0.0
        var currentStart = ""
        var currentEnd = ""

        fun flush() {
            val t = currentType
            if (t != null && currentLen > 0) {
                events.add(StreakEvent(t, currentLen, currentPnl, currentStart, currentEnd))
            }
            currentType = null
            currentLen = 0
            currentPnl = 0.0
            currentStart = ""
            currentEnd = ""
        }

        for (trade in chronological) {
            val st = trade.statusEnum()
            val date = effectiveEntryDateIst(trade)
            if (st == TradeStatus.BREAKEVEN) {
                when (breakevenMode) {
                    BreakevenMode.IGNORE -> continue
                    BreakevenMode.BREAK_STREAK -> {
                        flush()
                        continue
                    }
                    BreakevenMode.SEPARATE -> {
                        if (currentType == TradeStatus.BREAKEVEN) {
                            currentLen++
                            currentPnl += trade.actualPnl
                            currentEnd = date
                        } else {
                            flush()
                            currentType = TradeStatus.BREAKEVEN
                            currentLen = 1
                            currentPnl = trade.actualPnl
                            currentStart = date
                            currentEnd = date
                        }
                    }
                }
            } else {
                if (currentType == st) {
                    currentLen++
                    currentPnl += trade.actualPnl
                    currentEnd = date
                } else {
                    flush()
                    currentType = st
                    currentLen = 1
                    currentPnl = trade.actualPnl
                    currentStart = date
                    currentEnd = date
                }
            }
        }
        flush()

        val winEvents = events.filter { it.type == TradeStatus.WIN }
        val lossEvents = events.filter { it.type == TradeStatus.LOSS }
        val beEvents = events.filter { it.type == TradeStatus.BREAKEVEN }

        val lastEvent = events.lastOrNull()
        val lastTrade = chronological.last()
        val lastWasBreakBe = breakevenMode == BreakevenMode.BREAK_STREAK && lastTrade.statusEnum() == TradeStatus.BREAKEVEN

        val currentWin = if (!lastWasBreakBe && lastEvent?.type == TradeStatus.WIN) lastEvent.length else 0
        val currentLoss = if (!lastWasBreakBe && lastEvent?.type == TradeStatus.LOSS) lastEvent.length else 0
        val currentBe = if (!lastWasBreakBe && lastEvent?.type == TradeStatus.BREAKEVEN) lastEvent.length else 0

        return StreakAnalysisReport(
            breakevenMode = breakevenMode,
            longestWinningStreak = winEvents.maxOfOrNull { it.length } ?: 0,
            longestLosingStreak = lossEvents.maxOfOrNull { it.length } ?: 0,
            longestBreakevenStreak = beEvents.maxOfOrNull { it.length } ?: 0,
            currentWinningStreak = currentWin,
            currentLosingStreak = currentLoss,
            currentBreakevenStreak = currentBe,
            averageWinningStreak = if (winEvents.isNotEmpty()) winEvents.map { it.length }.average() else 0.0,
            averageLosingStreak = if (lossEvents.isNotEmpty()) lossEvents.map { it.length }.average() else 0.0,
            totalWinningStreaks = winEvents.size,
            totalLosingStreaks = lossEvents.size,
            totalStreaks = events.size,
            maxProfitDuringWinStreak = winEvents.maxOfOrNull { it.cumulativePnl } ?: 0.0,
            maxLossDuringLossStreak = lossEvents.minOfOrNull { it.cumulativePnl }?.let { abs(it) } ?: 0.0,
            history = events,
        )
    }

    fun computeDrawdownAndEquity(
        chronological: List<Trade>,
        initialBalance: Double,
    ): DrawdownAnalysisReport {
        val safeInit = if (initialBalance > 0.0) initialBalance else 10000.0
        if (chronological.isEmpty()) {
            return DrawdownAnalysisReport(initialBalance = safeInit, highestEquityPeakDollar = safeInit, lowestEquityAfterPeakDollar = safeInit)
        }

        var cumPnl = 0.0
        var cumR = 0.0
        var peakEquity = safeInit
        var peakR = 0.0
        var peakDateIst = effectiveEntryDateIst(chronological.first())
        var peakIndex = 0

        var maxDdDollar = 0.0
        var maxDdPercent = 0.0
        var maxDdR = 0.0
        var maxDdPeakDollar = safeInit
        var maxDdTroughDollar = safeInit
        var maxDdStartDate: String? = null
        var maxDdTroughDate: String? = null
        var maxDdPeakIdx = 0
        var maxDdTroughIdx = 0

        var currentDdPeriodTrades = 0
        var longestDdPeriodTrades = 0

        val tradePoints = mutableListOf<EquityPoint>()
        // Initial starting point (trade 0)
        tradePoints.add(
            EquityPoint(
                index = 0,
                label = "Start",
                dateIst = effectiveEntryDateIst(chronological.first()),
                tradeCode = "START",
                cumulativePnlDollar = 0.0,
                equityDollar = safeInit,
                peakEquityDollar = safeInit,
                drawdownDollar = 0.0,
                drawdownPercent = 0.0,
                cumulativeR = 0.0,
                peakR = 0.0,
                drawdownR = 0.0,
            )
        )

        chronological.forEachIndexed { i, trade ->
            val idx = i + 1
            val dateIst = effectiveEntryDateIst(trade)
            cumPnl += trade.actualPnl
            cumR += trade.rMultiple
            val equity = safeInit + cumPnl

            if (equity >= peakEquity) {
                peakEquity = equity
                peakDateIst = dateIst
                peakIndex = idx
                currentDdPeriodTrades = 0
            } else {
                currentDdPeriodTrades++
                if (currentDdPeriodTrades > longestDdPeriodTrades) {
                    longestDdPeriodTrades = currentDdPeriodTrades
                }
            }

            if (cumR > peakR) {
                peakR = cumR
            }

            val ddDollar = (peakEquity - equity).coerceAtLeast(0.0)
            val ddPercent = if (peakEquity > 0.0) (ddDollar / peakEquity) * 100.0 else 0.0
            val ddR = (peakR - cumR).coerceAtLeast(0.0)

            if (ddDollar > maxDdDollar) {
                maxDdDollar = ddDollar
                maxDdPeakDollar = peakEquity
                maxDdTroughDollar = equity
                maxDdStartDate = peakDateIst
                maxDdTroughDate = dateIst
                maxDdPeakIdx = peakIndex
                maxDdTroughIdx = idx
            }
            if (ddPercent > maxDdPercent) {
                maxDdPercent = ddPercent
            }
            if (ddR > maxDdR) {
                maxDdR = ddR
            }

            tradePoints.add(
                EquityPoint(
                    index = idx,
                    label = "#$idx",
                    dateIst = dateIst,
                    tradeCode = trade.tradeCode,
                    cumulativePnlDollar = cumPnl,
                    equityDollar = equity,
                    peakEquityDollar = peakEquity,
                    drawdownDollar = ddDollar,
                    drawdownPercent = ddPercent,
                    cumulativeR = cumR,
                    peakR = peakR,
                    drawdownR = ddR,
                )
            )
        }

        // Determine recovery date for the maximum drawdown event
        var recoveryDateIst: String? = null
        var recoveryDurationTrades: Int? = null
        var recovered = true
        if (maxDdDollar > 0.0) {
            val recoveryPoint = tradePoints.firstOrNull {
                it.index > maxDdTroughIdx && it.equityDollar >= maxDdPeakDollar
            }
            if (recoveryPoint != null) {
                recoveryDateIst = recoveryPoint.dateIst
                recoveryDurationTrades = recoveryPoint.index - maxDdPeakIdx
                recovered = true
            } else {
                recovered = false
            }
        }

        // Daily aggregated equity points
        val dailyPoints = mutableListOf<EquityPoint>()
        val byDay = tradePoints.drop(1).groupBy { it.dateIst }.toSortedMap()
        var dayIdx = 0
        dailyPoints.add(tradePoints.first())
        for ((dateIst, points) in byDay) {
            dayIdx++
            val last = points.last()
            dailyPoints.add(last.copy(index = dayIdx, label = dateIst.takeLast(5)))
        }

        // Weekly aggregated equity points (ISO week in IST)
        val weeklyPoints = mutableListOf<EquityPoint>()
        val byWeek = tradePoints.drop(1).groupBy { pt ->
            val cal = java.util.Calendar.getInstance(IstTimeEngine.IST_TIME_ZONE, Locale.US)
            IstTimeEngine.parseIstDateTime(pt.dateIst, "12:00:00")?.let {
                cal.timeInMillis = it.epochMillis
            }
            cal.firstDayOfWeek = java.util.Calendar.MONDAY
            val yr = cal.get(java.util.Calendar.YEAR)
            val wk = cal.get(java.util.Calendar.WEEK_OF_YEAR)
            String.format(Locale.US, "%04d-W%02d", yr, wk)
        }.toSortedMap()
        var weekIdx = 0
        weeklyPoints.add(tradePoints.first())
        for ((weekKey, points) in byWeek) {
            weekIdx++
            val last = points.last()
            weeklyPoints.add(last.copy(index = weekIdx, label = weekKey.takeLast(3)))
        }

        // Monthly aggregated equity points (YYYY-MM in IST)
        val monthlyPoints = mutableListOf<EquityPoint>()
        val byMonth = tradePoints.drop(1).groupBy { it.dateIst.take(7) }.toSortedMap()
        var monthIdx = 0
        monthlyPoints.add(tradePoints.first())
        for ((monthKey, points) in byMonth) {
            monthIdx++
            val last = points.last()
            monthlyPoints.add(last.copy(index = monthIdx, label = monthKey))
        }

        fun daysBetweenIst(startDate: String?, endDate: String?): Int? {
            if (startDate.isNullOrBlank() || endDate.isNullOrBlank()) return null
            val s = IstTimeEngine.parseIstDateTime(startDate, "12:00:00")?.epochMillis ?: return null
            val e = IstTimeEngine.parseIstDateTime(endDate, "12:00:00")?.epochMillis ?: return null
            return (((e - s) / 86_400_000L).toInt()).coerceAtLeast(0)
        }

        val lastPt = tradePoints.last()
        val ddDurationDays = daysBetweenIst(maxDdStartDate, maxDdTroughDate) ?: 0
        val recDurationDays = if (recovered) daysBetweenIst(maxDdStartDate, recoveryDateIst) else null
        val recoveryPct = when {
            maxDdDollar <= 1e-6 -> 100.0
            lastPt.drawdownDollar <= 1e-6 -> 100.0
            else -> (((maxDdDollar - lastPt.drawdownDollar) / maxDdDollar) * 100.0).coerceIn(0.0, 100.0)
        }

        return DrawdownAnalysisReport(
            initialBalance = safeInit,
            maxDrawdownDollar = maxDdDollar,
            maxDrawdownPercent = maxDdPercent,
            maxDrawdownR = maxDdR,
            highestEquityPeakDollar = tradePoints.maxOf { it.peakEquityDollar },
            lowestEquityAfterPeakDollar = maxDdTroughDollar,
            highestPeakR = tradePoints.maxOf { it.peakR },
            drawdownStartDateIst = maxDdStartDate,
            drawdownTroughDateIst = maxDdTroughDate,
            drawdownRecoveryDateIst = recoveryDateIst,
            recovered = recovered,
            currentDrawdownDollar = lastPt.drawdownDollar,
            currentDrawdownPercent = lastPt.drawdownPercent,
            currentDrawdownR = lastPt.drawdownR,
            recoveryDurationTrades = recoveryDurationTrades,
            longestDrawdownPeriodTrades = longestDdPeriodTrades,
            drawdownDurationDays = ddDurationDays,
            recoveryDurationDays = recDurationDays,
            recoveryFromPreviousPeakPercent = recoveryPct,
            recoveryFromPeakR = (lastPt.cumulativeR - tradePoints.maxOf { it.peakR }),
            tradeByTradePoints = tradePoints,
            dailyPoints = dailyPoints,
            weeklyPoints = weeklyPoints,
            monthlyPoints = monthlyPoints,
        )
    }

    fun computeCalendarReport(
        chronological: List<Trade>,
        denomMode: WinRateDenominatorMode,
    ): CalendarReport {
        val groupedByDay = chronological.groupBy { effectiveEntryDateIst(it) }
        val dayMap = groupedByDay.mapValues { (dateIst, list) ->
            val wins = list.count { it.statusEnum() == TradeStatus.WIN }
            val losses = list.count { it.statusEnum() == TradeStatus.LOSS }
            val bes = list.count { it.statusEnum() == TradeStatus.BREAKEVEN }
            val denom = effectiveDenominator(wins, losses, bes, denomMode)
            val wr = if (denom > 0) (wins.toDouble() / denom) * 100.0 else 0.0
            val dom = dateIst.takeLast(2).toIntOrNull() ?: 1
            CalendarDaySummary(
                dateIst = dateIst,
                dayOfMonth = dom,
                netPnl = list.sumOf { it.actualPnl },
                netR = list.sumOf { it.rMultiple },
                totalTrades = list.size,
                wins = wins,
                losses = losses,
                breakevens = bes,
                winRate = wr,
                trades = list,
            )
        }

        val groupedByMonth = chronological.groupBy { effectiveEntryDateIst(it).take(7) }.toSortedMap()
        val monthlySummaries = groupedByMonth.map { (ym, list) ->
            val wins = list.count { it.statusEnum() == TradeStatus.WIN }
            val losses = list.count { it.statusEnum() == TradeStatus.LOSS }
            val bes = list.count { it.statusEnum() == TradeStatus.BREAKEVEN }
            val denom = effectiveDenominator(wins, losses, bes, denomMode)
            val wr = if (denom > 0) (wins.toDouble() / denom) * 100.0 else 0.0
            val daysCount = list.map { effectiveEntryDateIst(it) }.distinct().size
            MonthlySummary(
                yearMonth = ym,
                displayName = IstTimeEngine.monthDisplayName(ym),
                netPnl = list.sumOf { it.actualPnl },
                netR = list.sumOf { it.rMultiple },
                totalTrades = list.size,
                wins = wins,
                losses = losses,
                winRate = wr,
                tradingDays = daysCount,
            )
        }

        return CalendarReport(
            dayMap = dayMap,
            bestDay = dayMap.values.maxByOrNull { it.netPnl },
            worstDay = dayMap.values.minByOrNull { it.netPnl },
            monthlySummaries = monthlySummaries,
            mostProfitableMonth = monthlySummaries.maxByOrNull { it.netPnl },
            worstMonth = monthlySummaries.minByOrNull { it.netPnl },
        )
    }

    fun computeStrategyPerformances(
        strategies: List<Strategy>,
        allTrades: List<Trade>,
        settings: UserSettings,
    ): List<StrategyPerformance> {
        val knownIds = strategies.map { it.id }.filter { it.isNotBlank() }.toSet()
        val knownNames = strategies.map { it.name.lowercase(Locale.US) }.toSet()

        // Discover implicit strategies ONLY for trades not linked to any known strategyId or name
        val orphanPairs = allTrades
            .filter { trade ->
                val matchedById = trade.strategyId.isNotBlank() && trade.strategyId in knownIds
                val matchedByLegacyName = trade.strategyId.isBlank() && trade.strategyName.lowercase(Locale.US) in knownNames
                !matchedById && !matchedByLegacyName && (trade.strategyId.isNotBlank() || trade.strategyName.isNotBlank())
            }
            .map { trade ->
                val resolvedId = trade.strategyId.ifBlank {
                    "implicit_${trade.strategyName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_")}"
                }
                resolvedId to trade.strategyName.ifBlank { trade.strategyId }
            }
            .distinctBy { it.first }

        val combinedStrategies = strategies + orphanPairs.map { (id, name) ->
            Strategy(
                id = id,
                name = name,
                description = "Derived from logged trades",
            )
        }

        val denomMode = settings.winRateDenominatorEnum()

        return combinedStrategies.map { strat ->
            // STRICT STRATEGY ISOLATION:
            // If a trade has a strategyId, match ONLY by exact strategyId (never leak across strategies with similar names).
            // Only fall back to strategyName for legacy trades whose strategyId is blank.
            val stratTrades = allTrades.filter { trade ->
                if (trade.strategyId.isNotBlank() && strat.id.isNotBlank()) {
                    trade.strategyId == strat.id
                } else if (trade.strategyId.isBlank()) {
                    trade.strategyName.equals(strat.name, ignoreCase = true)
                } else {
                    false
                }
            }
            val snap = computeFullAnalytics(stratTrades, settings, TimeBucketMode.HOURLY, 60)
            val d = snap.dashboard

            val yearlySummaries = snap.filteredTrades
                .groupBy { effectiveEntryDateIst(it).take(4) }
                .filterKeys { it.length == 4 }
                .toSortedMap()
                .map { (year, list) ->
                    val resolved = list.filter { !it.isOpenOrUnknown() }
                    val w = resolved.count {
                        !it.classificationEnum().isBreakEvenCategory() && it.statusEnum() == TradeStatus.WIN
                    }
                    val l = resolved.count {
                        !it.classificationEnum().isBreakEvenCategory() && it.statusEnum() == TradeStatus.LOSS
                    }
                    val be = resolved.count {
                        it.classificationEnum().isBreakEvenCategory() || it.statusEnum() == TradeStatus.BREAKEVEN
                    }
                    val den = effectiveDenominator(w, l, be, denomMode)
                    val wr = if (den > 0) (w.toDouble() / den) * 100.0 else 0.0
                    YearlySummary(
                        year = year,
                        totalTrades = list.size,
                        wins = w,
                        losses = l,
                        breakevens = be,
                        winRate = wr,
                        netPnl = list.sumOf { it.actualPnl },
                        netR = list.sumOf { it.rMultiple },
                    )
                }

            val avgRR = if (d.averagePlannedRR > 0.0) d.averagePlannedRR else d.realizedRiskReward

            StrategyPerformance(
                strategyId = strat.id,
                strategyName = strat.name,
                description = strat.description,
                setupRules = strat.setupRules,
                exitRules = strat.exitRules,
                riskParameters = strat.riskParameters,
                totalTrades = d.totalTrades,
                winningTrades = d.winningTrades,
                losingTrades = d.losingTrades,
                breakevenTrades = d.breakevenTrades,
                partialProfitBeTrades = d.partialProfitBeTrades,
                openTradesCount = d.openTradesCount,
                resolvedDenominator = d.resolvedDenominator,
                winRateDenominatorLabel = d.denominatorLabel,
                winRate = d.winRate,
                lossRate = d.lossRate,
                breakevenRate = d.breakevenRate,
                grossProfit = d.grossProfit,
                grossLossAbs = d.grossLossAbs,
                netProfit = d.netProfit,
                totalTradingCosts = d.totalTradingCosts,
                profitFactor = d.profitFactor,
                profitFactorInfinite = d.profitFactorInfinite,
                averageRMultiple = d.averageRMultiple,
                expectancyR = d.expectancyR,
                expectancyDollar = d.expectancyDollar,
                maxDrawdownDollar = d.maxDrawdownDollar,
                maxDrawdownPercent = d.maxDrawdownPercent,
                maxDrawdownR = d.maxDrawdownR,
                maxWinningStreak = snap.streakAnalysis.longestWinningStreak,
                maxLosingStreak = snap.streakAnalysis.longestLosingStreak,
                bestTradingDay = snap.weekdayAnalysis.bestPerformingDay?.dayName ?: "—",
                worstTradingDay = snap.weekdayAnalysis.worstPerformingDay?.dayName ?: "—",
                bestEntryHour = snap.timeAnalysis.mostProfitableEntry?.label ?: "—",
                bestSession = snap.sessionAnalysis.bestSession?.displayName ?: "—",
                worstSession = snap.sessionAnalysis.worstSession?.displayName ?: "—",
                averageHoldingSeconds = snap.timeAnalysis.holdingStats.overallAvgSeconds,
                averageRiskReward = avgRR,
                monthlyPerformance = snap.calendarReport.monthlySummaries,
                yearlyPerformance = yearlySummaries,
                assetType = strat.assetTypeEnum().code,
            )
        }
    }

    fun formatCurrency(amount: Double, currencyCode: String = "USD", showSign: Boolean = false): String {
        val symbol = when (currencyCode.uppercase(Locale.US)) {
            "USD" -> "$"
            "INR" -> "₹"
            "EUR" -> "€"
            "GBP" -> "£"
            else -> "$currencyCode "
        }
        val safe = if (amount.isNaN() || amount.isInfinite()) 0.0 else amount
        val absVal = abs(safe)
        val sign = when {
            safe < 0.0 -> "-"
            showSign && safe > 0.0 -> "+"
            else -> ""
        }
        return String.format(Locale.US, "%s%s%,.2f", sign, symbol, absVal)
    }

    fun formatPercent(value: Double, decimals: Int = 1): String {
        val safe = if (value.isNaN() || value.isInfinite()) 0.0 else value
        return String.format(Locale.US, "%.${decimals}f%%", safe)
    }

    fun formatWinRate(value: Double, resolvedDenominator: Int, decimals: Int = 1): String =
        if (resolvedDenominator <= 0) "N/A" else formatPercent(value, decimals)

    fun formatR(value: Double, showSign: Boolean = true): String {
        val safe = if (value.isNaN() || value.isInfinite()) 0.0 else value
        val prefix = if (showSign && safe > 0.0) "+" else ""
        return String.format(Locale.US, "%s%.2fR", prefix, safe)
    }

    fun formatProfitFactor(pf: Double?, infinite: Boolean): String = when {
        infinite -> "∞ (No Loss)"
        pf == null || pf.isNaN() || pf.isInfinite() -> "0.00"
        else -> String.format(Locale.US, "%.2f", pf)
    }

    fun formatRrRatio(value: Double?): String =
        if (value == null || !value.isFinite() || value <= 0.0) "N/A"
        else String.format(Locale.US, "1 : %.2f", value)
}
