package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun AnalyticsScreen(
    bundle: GoldEdgeUiBundle,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val d = bundle.analytics.dashboard
    val currency = bundle.settings.defaultCurrency

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("analytics_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            title = "Advanced Statistical Analytics",
            subtitle = "Tap any ⓘ icon for exact mathematical formula & denominator · ${d.denominatorLabel}",
        )

        if (bundle.analytics.filteredTrades.isEmpty()) {
            EmptyJournalState(
                title = "No Statistical Data Yet",
                subtitle = "Log backtest trades to compute all 21 institutional statistical metrics.",
                onAddTrade = onAddTrade,
            )
            return@Column
        }

        val stats = listOf(
            StatRow("Win Rate", AnalyticsEngine.formatPercent(d.winRate), "Denom: ${d.resolvedDenominator}", if (d.winRate >= 50) tradingColors.profit else tradingColors.loss, "Win Rate = (Winning Trades / ${d.denominatorLabel}) × 100."),
            StatRow("Loss Rate", AnalyticsEngine.formatPercent(d.lossRate), "Denom: ${d.resolvedDenominator}", tradingColors.loss, "Loss Rate = (Losing Trades / ${d.denominatorLabel}) × 100."),
            StatRow("Profit Factor", AnalyticsEngine.formatProfitFactor(d.profitFactor, d.profitFactorInfinite), "GP / |GL|", if ((d.profitFactor ?: 2.0) >= 1.5) tradingColors.profit else tradingColors.gold, "Profit Factor = Gross Profit / Absolute Gross Loss. Displays ∞ when Gross Profit > 0 and Gross Loss = 0."),
            StatRow("Expectancy (R)", AnalyticsEngine.formatR(d.expectancyR), AnalyticsEngine.formatCurrency(d.expectancyDollar, currency, true) + "/trade", if (d.expectancyR >= 0) tradingColors.profit else tradingColors.loss, "Expectancy (R) = Sum of R-Multiples / ${d.denominatorLabel}."),
            StatRow("Average R-Multiple", AnalyticsEngine.formatR(d.averageRMultiple), "Across ${d.totalTrades} trades", if (d.averageRMultiple >= 0) tradingColors.profit else tradingColors.loss, "Average R = Sum(R-Multiples) / Total Trades."),
            StatRow("Average Winning R", AnalyticsEngine.formatR(d.averageWinningR), "${d.winningTrades} wins", tradingColors.profit, "Average Winning R = Sum(R of Winning Trades) / Winning Trades."),
            StatRow("Average Losing R", "-${AnalyticsEngine.formatR(d.averageLosingR, showSign = false)}", "${d.losingTrades} losses", tradingColors.loss, "Average Losing R = Sum(|R| of Losing Trades) / Losing Trades."),
            StatRow("Realized Risk-to-Reward", String.format(java.util.Locale.US, "1 : %.2f", d.realizedRiskReward), "Avg Win / Avg Loss", tradingColors.gold, "Realized R:R = Average Win ($) / Average Loss ($)."),
            StatRow("Gross Profit", AnalyticsEngine.formatCurrency(d.grossProfit, currency), "Sum of gains", tradingColors.profit, "Gross Profit = Sum of actualPnl for all trades where actualPnl > 0."),
            StatRow("Gross Loss", AnalyticsEngine.formatCurrency(d.grossLossAbs, currency), "Absolute loss", tradingColors.loss, "Gross Loss = Absolute sum of actualPnl for all trades where actualPnl < 0."),
            StatRow("Net Profit", AnalyticsEngine.formatCurrency(d.netProfit, currency, true), "GP − |GL|", if (d.netProfit >= 0) tradingColors.profit else tradingColors.loss, "Net Profit = Gross Profit − Absolute Gross Loss."),
            StatRow("Std Dev of Returns", AnalyticsEngine.formatCurrency(d.standardDeviationPnl, currency), "Sample σ (n−1)", tradingColors.info, "Sample standard deviation of trade P&L: sqrt(Σ(x − μ)² / (n − 1)). Zero when n ≤ 1."),
            StatRow("Median Trade Result", AnalyticsEngine.formatCurrency(d.medianTradePnl, currency, true), "50th percentile", if (d.medianTradePnl >= 0) tradingColors.profit else tradingColors.loss, "Middle value of all trade P&L sorted ascending."),
            StatRow("Best Trade", AnalyticsEngine.formatCurrency(d.bestTradePnl, currency, true), "Single max gain", tradingColors.profit, "Maximum realized P&L across filtered trades."),
            StatRow("Worst Trade", AnalyticsEngine.formatCurrency(d.worstTradePnl, currency, true), "Single max loss", tradingColors.loss, "Minimum realized P&L across filtered trades."),
            StatRow("Best Day (IST)", AnalyticsEngine.formatCurrency(d.bestDayPnl, currency, true), d.bestDayDateIst ?: "—", tradingColors.profit, "Highest net daily P&L grouped by Asia/Kolkata entry date."),
            StatRow("Worst Day (IST)", AnalyticsEngine.formatCurrency(d.worstDayPnl, currency, true), d.worstDayDateIst ?: "—", tradingColors.loss, "Lowest net daily P&L grouped by Asia/Kolkata entry date."),
            StatRow("Avg Trades / Day", String.format(java.util.Locale.US, "%.2f", d.averageTradesPerDay), "Active IST days", MaterialTheme.colorScheme.onSurface, "Total Trades / Distinct Active Trading Days (IST)."),
            StatRow("Avg Daily P&L", AnalyticsEngine.formatCurrency(d.averageDailyPnl, currency, true), "Per active day", if (d.averageDailyPnl >= 0) tradingColors.profit else tradingColors.loss, "Net Profit / Distinct Active Trading Days (IST)."),
            StatRow("Max Consecutive Wins", "${d.longestWinStreak}", "Current: ${d.currentWinStreak}", tradingColors.profit, "Longest chronological sequence of consecutive winning trades."),
            StatRow("Max Consecutive Losses", "${d.longestLossStreak}", "Current: ${d.currentLossStreak}", tradingColors.loss, "Longest chronological sequence of consecutive losing trades."),
            StatRow("Plan Discipline", AnalyticsEngine.formatPercent(d.rulesFollowedPercent), "Rules followed", tradingColors.gold, "Percentage of trades marked Rule Followed = Yes."),
        )

        stats.chunked(2).forEach { rowPair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowPair.forEach { st ->
                    KpiMetricCard(
                        label = st.title,
                        value = st.value,
                        subValue = st.sub,
                        valueColor = st.color,
                        formulaHint = st.formula,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowPair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Calculation Integrity Note", style = MaterialTheme.typography.titleSmall, color = tradingColors.gold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "All 22 metrics are computed dynamically from the centralized AnalyticsEngine using full double-precision intermediate values with zero NaN/Infinity leakage. Breakeven denominator policy can be switched in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

private data class StatRow(
    val title: String,
    val value: String,
    val sub: String,
    val color: androidx.compose.ui.graphics.Color,
    val formula: String,
)
