package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.analytics.AchievedRrStatus
import com.example.analytics.AnalyticsEngine
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.GoldEdgeUiBundle
import java.util.Locale

@Composable
fun AnalyticsScreen(
    bundle: GoldEdgeUiBundle,
    onAddTrade: () -> Unit,
    onOpenTradeDetails: (String) -> Unit = {},
) {
    val tradingColors = LocalTradingColors.current
    val d = bundle.analytics.dashboard
    val rr = bundle.analytics.riskRewardAnalytics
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
                subtitle = "Log backtest trades or import CSV records to compute statistical & R:R metrics.",
                onAddTrade = onAddTrade,
            )
            return@Column
        }

        val stats = listOf(
            StatRow("Win Rate", AnalyticsEngine.formatWinRate(d.winRate, d.resolvedDenominator), "Denom: ${d.resolvedDenominator}", if (!d.hasResolvedWinLoss) tradingColors.breakeven else if (d.winRate >= 50) tradingColors.profit else tradingColors.loss, "Win Rate = (Winning Trades / ${d.denominatorLabel}) × 100."),
            StatRow("Loss Rate", AnalyticsEngine.formatWinRate(d.lossRate, d.resolvedDenominator), "Denom: ${d.resolvedDenominator}", if (!d.hasResolvedWinLoss) tradingColors.breakeven else tradingColors.loss, "Loss Rate = (Losing Trades / ${d.denominatorLabel}) × 100."),
            StatRow("Profit Factor", AnalyticsEngine.formatProfitFactor(d.profitFactor, d.profitFactorInfinite), "GP / |GL|", if ((d.profitFactor ?: 2.0) >= 1.5) tradingColors.profit else tradingColors.gold, "Profit Factor = Gross Profit / Absolute Gross Loss. Displays ∞ when Gross Profit > 0 and Gross Loss = 0."),
            StatRow("Expectancy (R)", AnalyticsEngine.formatR(d.expectancyR), AnalyticsEngine.formatCurrency(d.expectancyDollar, currency, true) + "/trade", if (d.expectancyR >= 0) tradingColors.profit else tradingColors.loss, "Expectancy (R) = Sum of R-Multiples / ${d.denominatorLabel}."),
            StatRow("Average R-Multiple", AnalyticsEngine.formatR(d.averageRMultiple), "Across ${d.totalTrades} trades", if (d.averageRMultiple >= 0) tradingColors.profit else tradingColors.loss, "Average R = Sum(R-Multiples) / Total Trades."),
            StatRow("Average Winning R", AnalyticsEngine.formatR(d.averageWinningR), "${d.winningTrades} wins", tradingColors.profit, "Average Winning R = Sum(R of Winning Trades) / Winning Trades."),
            StatRow("Average Losing R", "-${AnalyticsEngine.formatR(d.averageLosingR, showSign = false)}", "${d.losingTrades} losses", tradingColors.loss, "Average Losing R = Sum(|R| of Losing Trades) / Losing Trades."),
            StatRow("Realized Risk-to-Reward", String.format(Locale.US, "1 : %.2f", d.realizedRiskReward), "Avg Win / Avg Loss", tradingColors.gold, "Realized R:R = Average Win ($) / Average Loss ($)."),
            StatRow("Gross Profit", AnalyticsEngine.formatCurrency(d.grossProfit, currency), "Sum of gains", tradingColors.profit, "Gross Profit = Sum of actualPnl for all trades where actualPnl > 0."),
            StatRow("Gross Loss", AnalyticsEngine.formatCurrency(d.grossLossAbs, currency), "Absolute loss", tradingColors.loss, "Gross Loss = Absolute sum of actualPnl for all trades where actualPnl < 0."),
            StatRow("Net Profit", AnalyticsEngine.formatCurrency(d.netProfit, currency, true), "GP − |GL|", if (d.netProfit >= 0) tradingColors.profit else tradingColors.loss, "Net Profit = Gross Profit − Absolute Gross Loss."),
            StatRow("Std Dev of Returns", AnalyticsEngine.formatCurrency(d.standardDeviationPnl, currency), "Sample σ (n−1)", tradingColors.info, "Sample standard deviation of trade P&L: sqrt(Σ(x − μ)² / (n − 1)). Zero when n ≤ 1."),
            StatRow("Median Trade Result", AnalyticsEngine.formatCurrency(d.medianTradePnl, currency, true), "50th percentile", if (d.medianTradePnl >= 0) tradingColors.profit else tradingColors.loss, "Middle value of all trade P&L sorted ascending."),
            StatRow("Best Trade", AnalyticsEngine.formatCurrency(d.bestTradePnl, currency, true), "Single max gain", tradingColors.profit, "Maximum realized P&L across filtered trades."),
            StatRow("Worst Trade", AnalyticsEngine.formatCurrency(d.worstTradePnl, currency, true), "Single max loss", tradingColors.loss, "Minimum realized P&L across filtered trades."),
            StatRow("Best Day (IST)", AnalyticsEngine.formatCurrency(d.bestDayPnl, currency, true), d.bestDayDateIst ?: "—", tradingColors.profit, "Highest net daily P&L grouped by Asia/Kolkata entry date."),
            StatRow("Worst Day (IST)", AnalyticsEngine.formatCurrency(d.worstDayPnl, currency, true), d.worstDayDateIst ?: "—", tradingColors.loss, "Lowest net daily P&L grouped by Asia/Kolkata entry date."),
            StatRow("Avg Trades / Day", String.format(Locale.US, "%.2f", d.averageTradesPerDay), "Active IST days", MaterialTheme.colorScheme.onSurface, "Total Trades / Distinct Active Trading Days (IST)."),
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

        // Achieved Risk-to-Reward Analytics Section
        SectionHeader(
            title = "Risk-to-Reward Intelligence (Achieved R:R)",
            subtitle = "Computed strictly from valid Achieved R:R entries · Missing/malformed entries never treated as 0",
        )

        val rrStats = listOf(
            StatRow(
                title = "Average Achieved R:R",
                value = AnalyticsEngine.formatRrRatio(rr.averageAchievedRR),
                sub = if (rr.validRrCount > 0) "From ${rr.validRrCount} valid trades" else "No valid achieved R:R",
                color = if (rr.averageAchievedRR != null) tradingColors.profit else tradingColors.breakeven,
                formula = "Mean of numeric Achieved R:R across trades with VALID R:R only. Missing/blank and malformed records are excluded.",
            ),
            StatRow(
                title = "Highest Achieved R:R",
                value = AnalyticsEngine.formatRrRatio(rr.highestAchievedRR),
                sub = if (rr.outlierTradesCount > 0) "${rr.outlierTradesCount} outlier (>1:20) flagged" else "Peak valid trade",
                color = tradingColors.gold,
                formula = "Maximum numeric Achieved R:R among validated trades.",
            ),
            StatRow(
                title = "Lowest Achieved R:R",
                value = AnalyticsEngine.formatRrRatio(rr.lowestAchievedRR),
                sub = "Minimum valid R:R",
                color = tradingColors.info,
                formula = "Minimum positive numeric Achieved R:R among validated trades (excludes missing and invalid rows).",
            ),
            StatRow(
                title = "Total Trades with Valid R:R",
                value = "${rr.validRrCount}",
                sub = "Out of ${rr.totalTradesCount} trades",
                color = tradingColors.profit,
                formula = "Count of trades whose Achieved R:R parsed cleanly as a positive numeric ratio.",
            ),
            StatRow(
                title = "Trades with Missing R:R",
                value = "${rr.missingRrCount}",
                sub = "Blank/absent · ${rr.invalidRrCount} Invalid",
                color = if (rr.missingRrCount > 0 || rr.invalidRrCount > 0) tradingColors.breakeven else tradingColors.profit,
                formula = "Missing = blank or absent R:R (${rr.missingRrCount}); Invalid = malformed non-numeric text (${rr.invalidRrCount}). Neither is counted as 0.",
            ),
            StatRow(
                title = "Valid R:R Percentage",
                value = AnalyticsEngine.formatPercent(rr.validRrPercentage, 1),
                sub = "${rr.validRrCount} / ${rr.totalTradesCount} valid",
                color = if (rr.validRrPercentage >= 50.0) tradingColors.profit else tradingColors.gold,
                formula = "(Valid R:R Trades / Total Filtered Trades) × 100.",
            ),
            StatRow(
                title = "Average Net R",
                value = if (rr.netRSufficientData && rr.averageNetR != null) {
                    AnalyticsEngine.formatR(rr.averageNetR)
                } else {
                    "Insufficient Data"
                },
                sub = if (rr.netRSufficientData) {
                    "Confirmed across ${rr.netRSampleCount} trades"
                } else {
                    "Needs confirmed Net R on all wins, losses & BEs"
                },
                color = if (!rr.netRSufficientData) tradingColors.breakeven
                else if ((rr.averageNetR ?: 0.0) >= 0.0) tradingColors.profit else tradingColors.loss,
                formula = "Displayed only when every resolved WIN, LOSS, and BREAKEVEN trade carries confirmed Net R (never fabricated as -1R or 0R).",
            ),
            StatRow(
                title = "Average Planned R:R",
                value = AnalyticsEngine.formatRrRatio(rr.averagePlannedRR),
                sub = "Separate from Achieved R:R",
                color = tradingColors.holographicBlue,
                formula = "Mean of Planned R:R across trades where Planned R:R > 0. Kept strictly separate from Achieved R:R.",
            ),
        )

        rrStats.chunked(2).forEach { rowPair ->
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

        if (rr.flaggedTrades.isNotEmpty()) {
            TerminalCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("flagged_rr_trades_card"),
                borderColor = tradingColors.breakeven.copy(alpha = 0.45f),
            ) {
                Text(
                    text = "Flagged R:R Records (${rr.flaggedTrades.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = tradingColors.gold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Malformed strings are preserved verbatim and excluded from averages; extreme outliers (> 1:20) are highlighted for inspection. Tap a row to inspect or edit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rr.flaggedTrades.forEach { item ->
                        val isInvalid = item.rrStatus == AchievedRrStatus.INVALID
                        val badgeColor = if (isInvalid) tradingColors.loss else tradingColors.breakeven
                        val badgeContainer = if (isInvalid) tradingColors.lossContainer else tradingColors.goldContainer
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, tradingColors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(enabled = item.tradeId.isNotBlank()) {
                                    onOpenTradeDetails(item.tradeId)
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${item.tradeCode} · ${item.dateIst} · ${item.statusLabel}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = item.reason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                StatusPill(
                                    text = if (isInvalid) "INVALID '${item.rawRrText}'" else "OUTLIER ${item.rawRrText}",
                                    color = badgeColor,
                                    containerColor = badgeContainer,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Calculation Integrity Note", style = MaterialTheme.typography.titleSmall, color = tradingColors.gold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "All metrics are computed dynamically from the centralized AnalyticsEngine using full double-precision intermediate values with zero NaN/Infinity leakage. Breakeven denominator policy can be switched in Settings.",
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

