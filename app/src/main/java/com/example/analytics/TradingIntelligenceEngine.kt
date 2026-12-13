package com.example.analytics

import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeClassification
import com.example.model.TradeDirection
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.model.WinRateDenominatorMode
import java.util.Locale
import kotlin.math.abs

enum class CoachLanguage(val label: String) {
    BILINGUAL("EN + हिन्दी"),
    ENGLISH("English"),
    HINDI("हिन्दी"),
}

enum class CoachInsightTone {
    POSITIVE,
    CAUTION,
    NEGATIVE,
    NEUTRAL,
}

data class CoachInsightCard(
    val id: String,
    val category: String,
    val titleEn: String,
    val titleHi: String,
    val summaryEn: String,
    val summaryHi: String,
    val metricHighlight: String,
    val sampleSize: Int,
    val tone: CoachInsightTone,
)

data class AiCoachSnapshot(
    val sampleSize: Int,
    val resolvedCount: Int,
    val dateRangeStartIst: String?,
    val dateRangeEndIst: String?,
    val hasSufficientData: Boolean,
    val minRecommendedTrades: Int = MIN_RECOMMENDED_TRADES,
    val insufficiencyNoticeEn: String?,
    val insufficiencyNoticeHi: String?,
    val insights: List<CoachInsightCard>,
    val groundingJson: String,
) {
    companion object {
        const val MIN_RECOMMENDED_TRADES = 5
    }
}

enum class HeatmapDimension(val label: String) {
    WEEKDAY("Weekday"),
    SESSION("Session"),
    STRATEGY("Strategy"),
    DIRECTION("BUY / SELL"),
    MONTHLY("Monthly"),
}

data class HeatmapCell(
    val key: String,
    val title: String,
    val subtitle: String,
    val tradeCount: Int,
    val wins: Int,
    val losses: Int,
    val breakevens: Int,
    val winRate: Double,
    val netPnl: Double,
    val averageR: Double,
    val intensity: Float, // -1f (strong red) .. 0f (neutral/empty) .. +1f (strong green)
    val trades: List<Trade>,
)

/**
 * Institutional Real-Data-Only Intelligence Engine powering:
 * 1. AI Strategy Coach (all 10 analytical pillars in English + Hindi, zero fabricated stats).
 * 2. Interactive Performance Heatmap (Weekday, Session, Strategy, BUY/SELL, Monthly).
 */
object TradingIntelligenceEngine {

    fun computeCoachSnapshot(
        trades: List<Trade>,
        strategies: List<Strategy>,
        settings: UserSettings,
    ): AiCoachSnapshot {
        val sorted = trades.sortedBy { it.entryEpochMillis }
        val resolved = sorted.filter { !it.isOpenOrUnknown() }
        val totalCount = sorted.size
        val resolvedCount = resolved.size
        val currency = settings.defaultCurrency

        val dateStart = sorted.firstOrNull()?.entryDateIst?.takeIf { it.isNotBlank() }?.let { IstTimeEngine.formatDateDdMmYyyy(it) }
        val dateEnd = sorted.lastOrNull()?.entryDateIst?.takeIf { it.isNotBlank() }?.let { IstTimeEngine.formatDateDdMmYyyy(it) }
        val hasSufficient = resolvedCount >= AiCoachSnapshot.MIN_RECOMMENDED_TRADES

        val insuffEn = when {
            totalCount == 0 -> "No trades logged yet. Record or scan verified backtesting trades to unlock quantitative coaching."
            !hasSufficient -> "Limited sample size ($resolvedCount resolved trade${if (resolvedCount == 1) "" else "s"}). At least ${AiCoachSnapshot.MIN_RECOMMENDED_TRADES} resolved trades are recommended for reliable statistical conclusions."
            else -> null
        }
        val insuffHi = when {
            totalCount == 0 -> "अभी कोई ट्रेड दर्ज नहीं है। सटीक AI कोचिंग के लिए बैकटेस्टिंग ट्रेड सेव या स्कैन करें।"
            !hasSufficient -> "डेटा सैंपल कम है ($resolvedCount क्लोज़्ड ट्रेड)। भरोसेमंद निष्कर्ष के लिए कम से कम ${AiCoachSnapshot.MIN_RECOMMENDED_TRADES} ट्रेड ज़रूरी हैं।"
            else -> null
        }

        val full = AnalyticsEngine.computeFullAnalytics(sorted, settings)
        val strategyPerfs = AnalyticsEngine.computeStrategyPerformances(strategies, sorted, settings)
        val insights = mutableListOf<CoachInsightCard>()

        // 1. Strategy Comparison
        val activeStrats = strategyPerfs.filter { it.totalTrades > 0 }
        if (activeStrats.isEmpty()) {
            insights.add(
                emptyInsight(
                    id = "strategy_comparison",
                    category = "Strategy Comparison",
                    titleEn = "Strategy Comparison",
                    titleHi = "रणनीति तुलना (Strategy)",
                    msgEn = "No strategy trades recorded yet.",
                    msgHi = "अभी किसी भी रणनीति में ट्रेड दर्ज नहीं हैं।",
                )
            )
        } else {
            val best = activeStrats.maxBy { it.netProfit }
            val worst = activeStrats.minBy { it.netProfit }
            val cmpEn = if (activeStrats.size == 1) {
                "${best.strategyName} is your only active strategy (${best.totalTrades} trades, ${AnalyticsEngine.formatPercent(best.winRate)} WR, Net ${AnalyticsEngine.formatCurrency(best.netProfit, currency, true)}, Avg ${AnalyticsEngine.formatR(best.averageRMultiple)})."
            } else {
                "Top strategy: ${best.strategyName} (${AnalyticsEngine.formatCurrency(best.netProfit, currency, true)}, ${AnalyticsEngine.formatPercent(best.winRate)} WR across ${best.totalTrades} trades). Lagging: ${worst.strategyName} (${AnalyticsEngine.formatCurrency(worst.netProfit, currency, true)} across ${worst.totalTrades} trades)."
            }
            val cmpHi = if (activeStrats.size == 1) {
                "${best.strategyName} आपकी एकमात्र सक्रिय रणनीति है (${best.totalTrades} ट्रेड, विन रेट ${AnalyticsEngine.formatPercent(best.winRate)}, नेट ${AnalyticsEngine.formatCurrency(best.netProfit, currency, true)}, औसत ${AnalyticsEngine.formatR(best.averageRMultiple)})।"
            } else {
                "सर्वश्रेष्ठ रणनीति: ${best.strategyName} (${AnalyticsEngine.formatCurrency(best.netProfit, currency, true)}, ${best.totalTrades} ट्रेड)। कमज़ोर प्रदर्शन: ${worst.strategyName} (${AnalyticsEngine.formatCurrency(worst.netProfit, currency, true)}, ${worst.totalTrades} ट्रेड)।"
            }
            insights.add(
                CoachInsightCard(
                    id = "strategy_comparison",
                    category = "1. Strategy Comparison",
                    titleEn = "Strategy Edge",
                    titleHi = "रणनीति तुलना",
                    summaryEn = cmpEn,
                    summaryHi = cmpHi,
                    metricHighlight = "${best.strategyName} · ${AnalyticsEngine.formatCurrency(best.netProfit, currency, true)}",
                    sampleSize = activeStrats.sumOf { it.totalTrades },
                    tone = if (best.netProfit > 0.0) CoachInsightTone.POSITIVE else CoachInsightTone.CAUTION,
                )
            )
        }

        // 2. Best Trading Session
        val activeSessions = full.sessionAnalysis.sessions.filter { it.totalTrades > 0 }
        if (activeSessions.isEmpty()) {
            insights.add(
                emptyInsight(
                    id = "best_session",
                    category = "2. Trading Session",
                    titleEn = "Best Trading Session",
                    titleHi = "सर्वश्रेष्ठ ट्रेडिंग सेशन",
                    msgEn = "No session-tagged trades available yet.",
                    msgHi = "अभी किसी भी सेशन में ट्रेड उपलब्ध नहीं हैं।",
                )
            )
        } else {
            val bestSess = activeSessions.maxBy { it.netPnl }
            val worstSess = activeSessions.minBy { it.netPnl }
            val en = "Strongest IST session: ${bestSess.displayName} (${bestSess.totalTrades} trades, ${AnalyticsEngine.formatPercent(bestSess.winRate)} WR, Net ${AnalyticsEngine.formatCurrency(bestSess.netPnl, currency, true)}, Avg ${AnalyticsEngine.formatR(bestSess.averageR)})." +
                if (activeSessions.size > 1 && worstSess.sessionCode != bestSess.sessionCode) " Weakest: ${worstSess.displayName} (${AnalyticsEngine.formatCurrency(worstSess.netPnl, currency, true)})." else ""
            val hi = "सबसे मज़बूत IST सेशन: ${bestSess.displayName} (${bestSess.totalTrades} ट्रेड, विन रेट ${AnalyticsEngine.formatPercent(bestSess.winRate)}, नेट ${AnalyticsEngine.formatCurrency(bestSess.netPnl, currency, true)})।" +
                if (activeSessions.size > 1 && worstSess.sessionCode != bestSess.sessionCode) " सबसे कमज़ोर: ${worstSess.displayName} (${AnalyticsEngine.formatCurrency(worstSess.netPnl, currency, true)})।" else ""
            insights.add(
                CoachInsightCard(
                    id = "best_session",
                    category = "2. Best Session",
                    titleEn = "IST Session Performance",
                    titleHi = "IST सेशन प्रदर्शन",
                    summaryEn = en,
                    summaryHi = hi,
                    metricHighlight = "${bestSess.displayName} · ${AnalyticsEngine.formatR(bestSess.averageR)}",
                    sampleSize = activeSessions.sumOf { it.totalTrades },
                    tone = if (bestSess.netPnl > 0.0) CoachInsightTone.POSITIVE else CoachInsightTone.CAUTION,
                )
            )
        }

        // 3. Best Weekday
        val activeDays = full.weekdayAnalysis.days.filter { it.totalTrades > 0 }
        if (activeDays.isEmpty()) {
            insights.add(
                emptyInsight(
                    id = "best_weekday",
                    category = "3. Best Weekday",
                    titleEn = "Weekday Edge",
                    titleHi = "सप्ताह का सर्वश्रेष्ठ दिन",
                    msgEn = "No weekday trade distribution available yet.",
                    msgHi = "अभी सप्ताह के दिनों का डेटा उपलब्ध नहीं है।",
                )
            )
        } else {
            val bestDay = activeDays.maxBy { it.netProfit }
            val worstDay = activeDays.minBy { it.netProfit }
            val en = "${bestDay.dayName} leads with ${AnalyticsEngine.formatCurrency(bestDay.netProfit, currency, true)} (${bestDay.totalTrades} trades, ${AnalyticsEngine.formatPercent(bestDay.winRate)} WR)." +
                if (activeDays.size > 1 && worstDay.dayOfWeekMon1 != bestDay.dayOfWeekMon1) " ${worstDay.dayName} is lowest at ${AnalyticsEngine.formatCurrency(worstDay.netProfit, currency, true)}." else ""
            val hi = "${bestDay.dayName} सबसे बेहतर दिन रहा: ${AnalyticsEngine.formatCurrency(bestDay.netProfit, currency, true)} (${bestDay.totalTrades} ट्रेड, विन रेट ${AnalyticsEngine.formatPercent(bestDay.winRate)})।" +
                if (activeDays.size > 1 && worstDay.dayOfWeekMon1 != bestDay.dayOfWeekMon1) " ${worstDay.dayName} सबसे कमज़ोर रहा (${AnalyticsEngine.formatCurrency(worstDay.netProfit, currency, true)})।" else ""
            insights.add(
                CoachInsightCard(
                    id = "best_weekday",
                    category = "3. Best Weekday",
                    titleEn = "Weekday Edge",
                    titleHi = "सप्ताह के दिन का प्रदर्शन",
                    summaryEn = en,
                    summaryHi = hi,
                    metricHighlight = "${bestDay.dayName} · ${AnalyticsEngine.formatCurrency(bestDay.netProfit, currency, true)}",
                    sampleSize = activeDays.sumOf { it.totalTrades },
                    tone = if (bestDay.netProfit > 0.0) CoachInsightTone.POSITIVE else CoachInsightTone.CAUTION,
                )
            )
        }

        // 4. BUY vs SELL Direction
        val buys = resolved.filter { it.directionEnum() == TradeDirection.BUY }
        val sells = resolved.filter { it.directionEnum() == TradeDirection.SELL }
        if (buys.isEmpty() && sells.isEmpty()) {
            insights.add(
                emptyInsight(
                    id = "buy_vs_sell",
                    category = "4. Direction",
                    titleEn = "BUY vs SELL Bias",
                    titleHi = "BUY बनाम SELL प्रदर्शन",
                    msgEn = "No resolved BUY or SELL trades yet.",
                    msgHi = "अभी कोई क्लोज़्ड BUY या SELL ट्रेड नहीं है।",
                )
            )
        } else {
            val buyPnl = buys.sumOf { it.actualPnl }
            val sellPnl = sells.sumOf { it.actualPnl }
            val buyWr = computeWinRate(buys, settings)
            val sellWr = computeWinRate(sells, settings)
            val leader = if (buyPnl >= sellPnl) "BUY" else "SELL"
            val en = "BUY (${buys.size} trades): ${AnalyticsEngine.formatCurrency(buyPnl, currency, true)} (${AnalyticsEngine.formatPercent(buyWr)} WR). SELL (${sells.size} trades): ${AnalyticsEngine.formatCurrency(sellPnl, currency, true)} (${AnalyticsEngine.formatPercent(sellWr)} WR)."
            val hi = "BUY (${buys.size} ट्रेड): ${AnalyticsEngine.formatCurrency(buyPnl, currency, true)} (विन रेट ${AnalyticsEngine.formatPercent(buyWr)})। SELL (${sells.size} ट्रेड): ${AnalyticsEngine.formatCurrency(sellPnl, currency, true)} (विन रेट ${AnalyticsEngine.formatPercent(sellWr)})।"
            insights.add(
                CoachInsightCard(
                    id = "buy_vs_sell",
                    category = "4. BUY vs SELL",
                    titleEn = "Directional Edge",
                    titleHi = "दिशात्मक प्रदर्शन (BUY / SELL)",
                    summaryEn = en,
                    summaryHi = hi,
                    metricHighlight = "$leader Leads · Δ ${AnalyticsEngine.formatCurrency(abs(buyPnl - sellPnl), currency)}",
                    sampleSize = resolvedCount,
                    tone = if (maxOf(buyPnl, sellPnl) > 0.0) CoachInsightTone.POSITIVE else CoachInsightTone.NEUTRAL,
                )
            )
        }

        // 5. Timeframe Performance
        val tfGroups = resolved
            .groupBy { it.timeframe.trim().uppercase(Locale.US).ifBlank { "UNSPECIFIED" } }
            .map { (tf, list) ->
                Triple(tf, list.size, list.sumOf { it.actualPnl })
            }
            .sortedByDescending { it.third }
        if (tfGroups.isEmpty()) {
            insights.add(
                emptyInsight(
                    id = "timeframe_perf",
                    category = "5. Timeframe",
                    titleEn = "Timeframe Edge",
                    titleHi = "टाइमफ्रेम प्रदर्शन",
                    msgEn = "No timeframe-tagged resolved trades yet.",
                    msgHi = "अभी टाइमफ्रेम डेटा उपलब्ध नहीं है।",
                )
            )
        } else {
            val topTf = tfGroups.first()
            val tfList = resolved.filter { it.timeframe.trim().uppercase(Locale.US).ifBlank { "UNSPECIFIED" } == topTf.first }
            val topTfR = tfList.map { it.rMultiple }.average()
            val en = "Best timeframe: ${topTf.first} (${topTf.second} trades, Net ${AnalyticsEngine.formatCurrency(topTf.third, currency, true)}, Avg ${AnalyticsEngine.formatR(topTfR)}). Tracked across ${tfGroups.size} timeframe(s)."
            val hi = "सर्वश्रेष्ठ टाइमफ्रेम: ${topTf.first} (${topTf.second} ट्रेड, नेट ${AnalyticsEngine.formatCurrency(topTf.third, currency, true)}, औसत ${AnalyticsEngine.formatR(topTfR)})।"
            insights.add(
                CoachInsightCard(
                    id = "timeframe_perf",
                    category = "5. Timeframe",
                    titleEn = "Timeframe Performance",
                    titleHi = "टाइमफ्रेम विश्लेषण",
                    summaryEn = en,
                    summaryHi = hi,
                    metricHighlight = "${topTf.first} · ${AnalyticsEngine.formatR(topTfR)}",
                    sampleSize = resolvedCount,
                    tone = if (topTf.third > 0.0) CoachInsightTone.POSITIVE else CoachInsightTone.CAUTION,
                )
            )
        }

        // 6. Average Winning R
        val winningTrades = resolved.filter { it.statusEnum() == TradeStatus.WIN }
        if (winningTrades.isEmpty()) {
            insights.add(
                emptyInsight(
                    id = "avg_winning_r",
                    category = "6. Winning R",
                    titleEn = "Average Winning R",
                    titleHi = "औसत विनिंग R",
                    msgEn = "No winning trades logged yet to compute average winning R.",
                    msgHi = "औसत विनिंग R के लिए अभी कोई विनिंग ट्रेड दर्ज नहीं है।",
                )
            )
        } else {
            val avgWinR = winningTrades.map { it.rMultiple }.average()
            val maxWinR = winningTrades.maxOf { it.rMultiple }
            val en = "Across ${winningTrades.size} winning trade(s), average winning R is ${AnalyticsEngine.formatR(avgWinR)} (best single trade: ${AnalyticsEngine.formatR(maxWinR)})."
            val hi = "${winningTrades.size} विनिंग ट्रेड में औसत विनिंग R ${AnalyticsEngine.formatR(avgWinR)} है (सबसे बड़ा ट्रेड: ${AnalyticsEngine.formatR(maxWinR)})।"
            insights.add(
                CoachInsightCard(
                    id = "avg_winning_r",
                    category = "6. Avg Winning R",
                    titleEn = "Reward Capture",
                    titleHi = "औसत विनिंग R-मल्टीपल",
                    summaryEn = en,
                    summaryHi = hi,
                    metricHighlight = AnalyticsEngine.formatR(avgWinR),
                    sampleSize = winningTrades.size,
                    tone = if (avgWinR >= 1.5) CoachInsightTone.POSITIVE else CoachInsightTone.CAUTION,
                )
            )
        }

        // 7. Average Losing R
        val losingTrades = resolved.filter { it.statusEnum() == TradeStatus.LOSS }
        if (losingTrades.isEmpty()) {
            insights.add(
                emptyInsight(
                    id = "avg_losing_r",
                    category = "7. Losing R",
                    titleEn = "Average Losing R",
                    titleHi = "औसत लॉसिंग R",
                    msgEn = "No losing trades logged yet.",
                    msgHi = "अभी कोई लॉसिंग ट्रेड दर्ज नहीं है।",
                )
            )
        } else {
            val avgLossR = losingTrades.map { it.rMultiple }.average()
            val worstLossR = losingTrades.minOf { it.rMultiple }
            val disciplined = avgLossR >= -1.05
            val en = "Across ${losingTrades.size} losing trade(s), average losing R is ${AnalyticsEngine.formatR(avgLossR)} (worst: ${AnalyticsEngine.formatR(worstLossR)}). " +
                if (disciplined) "Risk stops stay tightly controlled near -1R." else "Losses exceed -1.05R on average — tighten stop-loss adherence."
            val hi = "${losingTrades.size} लॉसिंग ट्रेड में औसत लॉसिंग R ${AnalyticsEngine.formatR(avgLossR)} है (सबसे बड़ा लॉस: ${AnalyticsEngine.formatR(worstLossR)})। " +
                if (disciplined) "स्टॉप-लॉस अनुशासन -1R के भीतर नियंत्रण में है।" else "औसत लॉस -1R से अधिक है — स्टॉप-लॉस नियम सख्त करें।"
            insights.add(
                CoachInsightCard(
                    id = "avg_losing_r",
                    category = "7. Avg Losing R",
                    titleEn = "Risk Containment",
                    titleHi = "रिस्क और स्टॉप-लॉस नियंत्रण",
                    summaryEn = en,
                    summaryHi = hi,
                    metricHighlight = AnalyticsEngine.formatR(avgLossR),
                    sampleSize = losingTrades.size,
                    tone = if (disciplined) CoachInsightTone.POSITIVE else CoachInsightTone.NEGATIVE,
                )
            )
        }

        // 8. Repeated Mistakes & Rule Violations
        val ruleBreaks = sorted.filter { !it.ruleFollowed }
        val mistakeNotes = sorted
            .mapNotNull { it.mistakes.trim().takeIf { m -> m.isNotBlank() } }
            .groupingBy { it.lowercase(Locale.US) }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
        val topMistake = mistakeNotes.firstOrNull()
        val ruleBreakPnl = ruleBreaks.sumOf { it.actualPnl }
        val mistakesEn = when {
            totalCount == 0 -> "No trades logged to audit execution discipline."
            ruleBreaks.isEmpty() && topMistake == null -> "100% rule compliance logged across $totalCount trade(s) with zero repeated mistake tags."
            else -> buildString {
                if (ruleBreaks.isNotEmpty()) {
                    append("${ruleBreaks.size} rule-violation trade(s) impacted P&L by ${AnalyticsEngine.formatCurrency(ruleBreakPnl, currency, true)}. ")
                }
                if (topMistake != null) {
                    append("Most repeated mistake: \"${topMistake.key}\" (${topMistake.value}×).")
                }
            }
        }
        val mistakesHi = when {
            totalCount == 0 -> "अनुशासन जांचने के लिए अभी कोई ट्रेड दर्ज नहीं है।"
            ruleBreaks.isEmpty() && topMistake == null -> "$totalCount ट्रेड में 100% नियम पालन रहा और कोई दोहराई गई गलती दर्ज नहीं है।"
            else -> buildString {
                if (ruleBreaks.isNotEmpty()) {
                    append("${ruleBreaks.size} ट्रेड में नियम टूटे, जिनका असर ${AnalyticsEngine.formatCurrency(ruleBreakPnl, currency, true)} रहा। ")
                }
                if (topMistake != null) {
                    append("सबसे अधिक दोहराई गई गलती: \"${topMistake.key}\" (${topMistake.value} बार)।")
                }
            }
        }
        insights.add(
            CoachInsightCard(
                id = "repeated_mistakes",
                category = "8. Mistakes & Rules",
                titleEn = "Execution Discipline",
                titleHi = "दोहराई गई गलतियाँ और नियम पालन",
                summaryEn = mistakesEn,
                summaryHi = mistakesHi,
                metricHighlight = if (ruleBreaks.isEmpty()) "0 Rule Breaks" else "${ruleBreaks.size} Rule Break(s)",
                sampleSize = totalCount,
                tone = when {
                    totalCount == 0 -> CoachInsightTone.NEUTRAL
                    ruleBreaks.isEmpty() && topMistake == null -> CoachInsightTone.POSITIVE
                    ruleBreakPnl < 0.0 -> CoachInsightTone.NEGATIVE
                    else -> CoachInsightTone.CAUTION
                },
            )
        )

        // 9. Drawdown Patterns
        val dd = full.drawdownAnalysis
        val streak = full.streakAnalysis
        if (resolvedCount == 0) {
            insights.add(
                emptyInsight(
                    id = "drawdown_patterns",
                    category = "9. Drawdown",
                    titleEn = "Drawdown & Streak Risk",
                    titleHi = "ड्रॉडाउन और स्ट्रीक पैटर्न",
                    msgEn = "No closed trades yet to evaluate drawdown depth.",
                    msgHi = "ड्रॉडाउन मापने के लिए अभी कोई क्लोज़्ड ट्रेड नहीं है।",
                )
            )
        } else {
            val en = "Max Monetary DD: -${AnalyticsEngine.formatCurrency(dd.maxDrawdownDollar, currency)} (${AnalyticsEngine.formatPercent(dd.maxDrawdownPercent)}) · Max R DD: -${String.format(Locale.US, "%.2fR", dd.maxDrawdownR)}. Max losing streak: ${streak.longestLosingStreak} trade(s). Current DD: -${AnalyticsEngine.formatCurrency(dd.currentDrawdownDollar, currency)}."
            val hi = "अधिकतम ड्रॉडाउन: -${AnalyticsEngine.formatCurrency(dd.maxDrawdownDollar, currency)} (${AnalyticsEngine.formatPercent(dd.maxDrawdownPercent)}) · अधिकतम R ड्रॉडाउन: -${String.format(Locale.US, "%.2fR", dd.maxDrawdownR)}। सबसे लंबी लॉस स्ट्रीक: ${streak.longestLosingStreak} ट्रेड।"
            insights.add(
                CoachInsightCard(
                    id = "drawdown_patterns",
                    category = "9. Drawdown Pattern",
                    titleEn = "Drawdown & Recovery Profile",
                    titleHi = "ड्रॉडाउन और रिकवरी विश्लेषण",
                    summaryEn = en,
                    summaryHi = hi,
                    metricHighlight = "-${AnalyticsEngine.formatPercent(dd.maxDrawdownPercent)} · -${String.format(Locale.US, "%.2fR", dd.maxDrawdownR)}",
                    sampleSize = resolvedCount,
                    tone = when {
                        dd.maxDrawdownPercent <= 5.0 -> CoachInsightTone.POSITIVE
                        dd.maxDrawdownPercent <= 12.0 -> CoachInsightTone.CAUTION
                        else -> CoachInsightTone.NEGATIVE
                    },
                )
            )
        }

        // 10. Partial Profit & Break Even Rule Analysis
        val partialBeTrades = resolved.filter { it.classificationEnum() == TradeClassification.PARTIAL_PROFIT_BREAK_EVEN }
        val pureBeTrades = resolved.filter { it.classificationEnum() == TradeClassification.BREAK_EVEN }
        val partialWinTrades = resolved.filter { it.classificationEnum() == TradeClassification.PARTIAL_PROFIT_WIN }
        val partialTotalCount = partialBeTrades.size + pureBeTrades.size + partialWinTrades.size
        val partialBePnl = partialBeTrades.sumOf { it.actualPnl }
        val partialBeAvgR = if (partialBeTrades.isNotEmpty()) partialBeTrades.map { it.rMultiple }.average() else 0.0
        val pbeEn = if (partialTotalCount == 0) {
            "No partial-exit or Break Even trades recorded yet. Log partial bookings + BE SL exits to measure how well BE protection preserves capital."
        } else {
            "Partial+BE Rule: ${partialBeTrades.size} trade(s) booked partial profit before BE SL, contributing ${AnalyticsEngine.formatCurrency(partialBePnl, currency, true)} (avg ${AnalyticsEngine.formatR(partialBeAvgR)}) while counted in the BE bucket. Pure BE: ${pureBeTrades.size} · Partial Wins: ${partialWinTrades.size}."
        }
        val pbeHi = if (partialTotalCount == 0) {
            "अभी कोई पार्शियल प्रॉफ़िट या ब्रेक-ईवन ट्रेड दर्ज नहीं है। पार्शियल एग्ज़िट और BE SL रिकॉर्ड करने पर यह विश्लेषण दिखेगा।"
        } else {
            "पार्शियल प्रॉफ़िट + BE नियम: ${partialBeTrades.size} ट्रेड में पार्शियल मुनाफ़ा बुक हुआ (${AnalyticsEngine.formatCurrency(partialBePnl, currency, true)}, औसत ${AnalyticsEngine.formatR(partialBeAvgR)}) और इन्हें BE बकेट में गिना गया। प्योर BE: ${pureBeTrades.size} · पार्शियल विन: ${partialWinTrades.size}।"
        }
        insights.add(
            CoachInsightCard(
                id = "partial_be_analysis",
                category = "10. Partial Profit & BE",
                titleEn = "Partial Booking & BE Shield",
                titleHi = "पार्शियल प्रॉफ़िट और ब्रेक-ईवन विश्लेषण",
                summaryEn = pbeEn,
                summaryHi = pbeHi,
                metricHighlight = "${partialBeTrades.size} Partial+BE · ${AnalyticsEngine.formatCurrency(partialBePnl, currency, true)}",
                sampleSize = partialTotalCount,
                tone = if (partialBePnl > 0.0) CoachInsightTone.POSITIVE else CoachInsightTone.NEUTRAL,
            )
        )

        val groundingJson = buildGroundingJson(
            totalCount = totalCount,
            resolvedCount = resolvedCount,
            dateStart = dateStart,
            dateEnd = dateEnd,
            full = full,
            strategyPerfs = activeStrats,
            buys = buys,
            sells = sells,
            partialBeTrades = partialBeTrades,
            pureBeTrades = pureBeTrades,
            ruleBreaks = ruleBreaks,
            topMistake = topMistake?.let { "${it.key} (${it.value}x)" },
            currency = currency,
        )

        return AiCoachSnapshot(
            sampleSize = totalCount,
            resolvedCount = resolvedCount,
            dateRangeStartIst = dateStart,
            dateRangeEndIst = dateEnd,
            hasSufficientData = hasSufficient,
            insufficiencyNoticeEn = insuffEn,
            insufficiencyNoticeHi = insuffHi,
            insights = insights,
            groundingJson = groundingJson,
        )
    }

    /**
     * Computes interactive Performance Heatmap cells across all 5 requested dimensions.
     * Color polarity strictly follows real net P&L:
     *   intensity > 0f  => Green (profitable)
     *   intensity < 0f  => Red (losing)
     *   intensity == 0f => Neutral (zero P&L or no trades)
     */
    fun computeHeatmap(
        trades: List<Trade>,
        settings: UserSettings,
        dimension: HeatmapDimension,
    ): List<HeatmapCell> {
        val resolved = trades.filter { !it.isOpenOrUnknown() }
        val rawGroups: List<Triple<String, String, List<Trade>>> = when (dimension) {
            HeatmapDimension.WEEKDAY -> {
                val labels = listOf(
                    1 to "Monday",
                    2 to "Tuesday",
                    3 to "Wednesday",
                    4 to "Thursday",
                    5 to "Friday",
                    6 to "Saturday",
                    7 to "Sunday",
                )
                val byDay = resolved.groupBy { trade ->
                    when {
                        trade.entryEpochMillis > 0L -> IstTimeEngine.fromEpochMillis(trade.entryEpochMillis).dayOfWeekMon1
                        trade.entryDateIst.isNotBlank() -> IstTimeEngine.parseIstDateTime(trade.entryDateIst, "12:00:00")?.dayOfWeekMon1 ?: 1
                        else -> 1
                    }
                }
                labels.map { (dayIdx, name) ->
                    Triple("day_$dayIdx", name, byDay[dayIdx].orEmpty())
                }
            }

            HeatmapDimension.SESSION -> {
                val bySession = resolved.groupBy { SessionKey.fromString(it.sessionName) }
                SessionKey.entries.map { sess ->
                    Triple(sess.code, sess.label, bySession[sess].orEmpty())
                }
            }

            HeatmapDimension.STRATEGY -> {
                val byStrat = resolved.groupBy { it.strategyName.trim().ifBlank { "Unassigned" } }
                byStrat.entries
                    .sortedByDescending { entry -> entry.value.sumOf { it.actualPnl } }
                    .map { (name, list) -> Triple("strat_$name", name, list) }
            }

            HeatmapDimension.DIRECTION -> {
                val byDir = resolved.groupBy { it.directionEnum() }
                listOf(
                    Triple("BUY", "BUY (Long)", byDir[TradeDirection.BUY].orEmpty()),
                    Triple("SELL", "SELL (Short)", byDir[TradeDirection.SELL].orEmpty()),
                )
            }

            HeatmapDimension.MONTHLY -> {
                val byMonth = resolved.groupBy { trade ->
                    trade.entryDateIst.take(7).ifBlank {
                        IstTimeEngine.fromEpochMillis(trade.entryEpochMillis).dateString.take(7)
                    }
                }
                byMonth.entries
                    .sortedBy { it.key }
                    .map { (monthKey, list) -> Triple("month_$monthKey", monthKey, list) }
            }
        }

        val maxAbsPnl = rawGroups.maxOfOrNull { abs(it.third.sumOf { t -> t.actualPnl }) }?.takeIf { it > 0.0 } ?: 1.0

        return rawGroups.map { (key, title, cellTrades) ->
            val wins = cellTrades.count { !it.classificationEnum().isBreakEvenCategory() && it.statusEnum() == TradeStatus.WIN }
            val losses = cellTrades.count { !it.classificationEnum().isBreakEvenCategory() && it.statusEnum() == TradeStatus.LOSS }
            val breakevens = cellTrades.count { it.classificationEnum().isBreakEvenCategory() || it.statusEnum() == TradeStatus.BREAKEVEN }
            val netPnl = cellTrades.sumOf { it.actualPnl }
            val avgR = if (cellTrades.isEmpty()) 0.0 else cellTrades.map { it.rMultiple }.average()
            val winRate = computeWinRate(cellTrades, settings)
            val intensity = when {
                cellTrades.isEmpty() || abs(netPnl) < 1e-6 -> 0f
                else -> (netPnl / maxAbsPnl).toFloat().coerceIn(-1f, 1f)
            }
            val subtitle = if (cellTrades.isEmpty()) {
                "No trades"
            } else {
                "${wins}W · ${losses}L · ${breakevens}BE"
            }
            HeatmapCell(
                key = key,
                title = title,
                subtitle = subtitle,
                tradeCount = cellTrades.size,
                wins = wins,
                losses = losses,
                breakevens = breakevens,
                winRate = winRate,
                netPnl = netPnl,
                averageR = avgR,
                intensity = intensity,
                trades = cellTrades.sortedByDescending { it.entryEpochMillis },
            )
        }
    }

    private fun computeWinRate(trades: List<Trade>, settings: UserSettings): Double {
        if (trades.isEmpty()) return 0.0
        val wins = trades.count { !it.classificationEnum().isBreakEvenCategory() && it.statusEnum() == TradeStatus.WIN }
        val losses = trades.count { !it.classificationEnum().isBreakEvenCategory() && it.statusEnum() == TradeStatus.LOSS }
        val bes = trades.count { it.classificationEnum().isBreakEvenCategory() || it.statusEnum() == TradeStatus.BREAKEVEN }
        val denom = when (settings.winRateDenominatorEnum()) {
            WinRateDenominatorMode.EXCLUDE_BREAKEVEN -> wins + losses
            WinRateDenominatorMode.ALL_TRADES -> wins + losses + bes
        }
        return if (denom > 0) (wins.toDouble() / denom.toDouble()) * 100.0 else 0.0
    }

    private fun emptyInsight(
        id: String,
        category: String,
        titleEn: String,
        titleHi: String,
        msgEn: String,
        msgHi: String,
    ) = CoachInsightCard(
        id = id,
        category = category,
        titleEn = titleEn,
        titleHi = titleHi,
        summaryEn = msgEn,
        summaryHi = msgHi,
        metricHighlight = "No Data",
        sampleSize = 0,
        tone = CoachInsightTone.NEUTRAL,
    )

    private fun buildGroundingJson(
        totalCount: Int,
        resolvedCount: Int,
        dateStart: String?,
        dateEnd: String?,
        full: AnalyticsEngine.FullAnalyticsSnapshot,
        strategyPerfs: List<AnalyticsEngine.StrategyPerformance>,
        buys: List<Trade>,
        sells: List<Trade>,
        partialBeTrades: List<Trade>,
        pureBeTrades: List<Trade>,
        ruleBreaks: List<Trade>,
        topMistake: String?,
        currency: String,
    ): String {
        fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
        fun f2(v: Double): String = String.format(Locale.US, "%.2f", v)

        val stratJson = strategyPerfs.joinToString(",") { sp ->
            """{"name":"${esc(sp.strategyName)}","trades":${sp.totalTrades},"winRate":${f2(sp.winRate)},"netPnl":${f2(sp.netProfit)},"avgR":${f2(sp.averageRMultiple)},"partialBe":${sp.partialProfitBeTrades}}"""
        }
        val sessJson = full.sessionAnalysis.sessions.filter { it.totalTrades > 0 }.joinToString(",") { s ->
            """{"session":"${esc(s.displayName)}","trades":${s.totalTrades},"winRate":${f2(s.winRate)},"netPnl":${f2(s.netPnl)},"avgR":${f2(s.averageR)}}"""
        }
        val dayJson = full.weekdayAnalysis.days.filter { it.totalTrades > 0 }.joinToString(",") { d ->
            """{"day":"${esc(d.dayName)}","trades":${d.totalTrades},"winRate":${f2(d.winRate)},"netPnl":${f2(d.netProfit)}}"""
        }

        return """
        {
          "currency": "${esc(currency)}",
          "totalTrades": $totalCount,
          "resolvedTrades": $resolvedCount,
          "dateRangeIst": "${esc(dateStart ?: "N/A")} to ${esc(dateEnd ?: "N/A")}",
          "netProfit": ${f2(full.dashboard.netProfit)},
          "winRatePercent": ${f2(full.dashboard.winRate)},
          "profitFactor": ${full.dashboard.profitFactor?.let { f2(it) } ?: "null"},
          "expectancyR": ${f2(full.dashboard.expectancyR)},
          "avgWinR": ${f2(full.dashboard.averageWinningR)},
          "avgLossR": ${f2(full.dashboard.averageLosingR)},
          "maxDrawdownDollar": ${f2(full.drawdownAnalysis.maxDrawdownDollar)},
          "maxDrawdownPercent": ${f2(full.drawdownAnalysis.maxDrawdownPercent)},
          "maxDrawdownR": ${f2(full.drawdownAnalysis.maxDrawdownR)},
          "maxLosingStreak": ${full.streakAnalysis.longestLosingStreak},
          "buyTrades": ${buys.size},
          "buyNetPnl": ${f2(buys.sumOf { it.actualPnl })},
          "sellTrades": ${sells.size},
          "sellNetPnl": ${f2(sells.sumOf { it.actualPnl })},
          "partialProfitBeTrades": ${partialBeTrades.size},
          "partialProfitBeNetPnl": ${f2(partialBeTrades.sumOf { it.actualPnl })},
          "pureBeTrades": ${pureBeTrades.size},
          "ruleViolations": ${ruleBreaks.size},
          "topMistake": ${topMistake?.let { "\"${esc(it)}\"" } ?: "null"},
          "strategies": [$stratJson],
          "sessions": [$sessJson],
          "weekdays": [$dayJson]
        }
        """.trimIndent()
    }
}
