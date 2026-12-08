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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.model.DateRangeFilter
import com.example.model.TradeDirection
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.EquityCurveChart
import com.example.ui.components.ErrorBanner
import com.example.ui.components.GlobalFilterBar
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.GoldEdgeDestination
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun DashboardScreen(
    bundle: GoldEdgeUiBundle,
    onNavigate: (GoldEdgeDestination) -> Unit,
    onDateRangeChange: (DateRangeFilter, String, String) -> Unit,
    onStrategyChange: (String?) -> Unit,
    onDirectionChange: (TradeDirection?) -> Unit,
    onResetFilters: () -> Unit,
    onToggleDemo: (Boolean) -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val dash = bundle.analytics.dashboard
    val dd = bundle.analytics.drawdownAnalysis
    val time = bundle.analytics.timeAnalysis
    val currency = bundle.settings.defaultCurrency
    val strategyNames = (bundle.strategies.map { it.name } + bundle.allTrades.map { it.strategyName })
        .filter { it.isNotBlank() }
        .distinct()
        .sorted()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("dashboard_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (bundle.demoModeActive) {
            DemoModeBanner(onExitDemo = { onToggleDemo(false) })
        }

        if (bundle.errorMessage != null) {
            ErrorBanner(message = bundle.errorMessage)
        }

        SectionHeader(
            title = "Backtesting Command Deck",
            subtitle = "XAUUSD real-time analytics · Denominator: ${dash.denominatorLabel}",
        )

        GlobalFilterBar(
            filter = bundle.filter,
            strategyNames = strategyNames,
            onDateRangeChange = onDateRangeChange,
            onStrategyChange = onStrategyChange,
            onDirectionChange = onDirectionChange,
            onReset = onResetFilters,
        )

        if (bundle.isLoading) {
            TerminalCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(color = tradingColors.gold)
                }
            }
            return@Column
        }

        if (bundle.allTrades.isEmpty()) {
            EmptyJournalState(
                title = "Your Gold Edge Journal is Ready",
                subtitle = "No real trades recorded yet. Log your first Trader Casa XAUUSD backtest trade or explore with isolated Demo Mode.",
                onAddTrade = { onNavigate(GoldEdgeDestination.ADD_TRADE) },
                onEnableDemo = { onToggleDemo(true) },
            )
            return@Column
        }

        if (bundle.analytics.filteredTrades.isEmpty()) {
            TerminalCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "No trades match your active filters.",
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = onResetFilters) {
                    Text("Reset Filters")
                }
            }
            return@Column
        }

        // All 20 Required Dashboard KPI Cards in Clean 2-Column Grid
        val kpis = listOf(
            KpiSpec("1. Total Trades", "${dash.totalTrades}", "Filtered set", MaterialTheme.colorScheme.onSurface, "Total resolved trades in current filter."),
            KpiSpec("2. Winning Trades", "${dash.winningTrades}", "Status = Win", tradingColors.profit, "Count of trades with status WIN."),
            KpiSpec("3. Losing Trades", "${dash.losingTrades}", "Status = Loss", tradingColors.loss, "Count of trades with status LOSS."),
            KpiSpec("4. Breakeven Trades", "${dash.breakevenTrades}", "Status = BE", tradingColors.breakeven, "Count of trades with status BREAKEVEN."),
            KpiSpec("5. Win Rate (%)", AnalyticsEngine.formatPercent(dash.winRate), "Denom: ${dash.resolvedDenominator}", if (dash.winRate >= 50.0) tradingColors.profit else tradingColors.loss, "Winning Trades / Resolved Trades (${dash.denominatorLabel}) × 100."),
            KpiSpec("6. Loss Rate (%)", AnalyticsEngine.formatPercent(dash.lossRate), "Denom: ${dash.resolvedDenominator}", tradingColors.loss, "Losing Trades / Resolved Trades (${dash.denominatorLabel}) × 100."),
            KpiSpec("7. Net Profit ($)", AnalyticsEngine.formatCurrency(dash.netProfit, currency, true), "Realized", if (dash.netProfit >= 0.0) tradingColors.profit else tradingColors.loss, "Gross Profit − Absolute Gross Loss."),
            KpiSpec("8. Gross Profit ($)", AnalyticsEngine.formatCurrency(dash.grossProfit, currency), "Winning sum", tradingColors.profit, "Sum of positive realized trade P&L."),
            KpiSpec("9. Gross Loss ($)", AnalyticsEngine.formatCurrency(dash.grossLossAbs, currency), "Absolute loss", tradingColors.loss, "Absolute sum of negative realized trade P&L."),
            KpiSpec("10. Profit Factor", AnalyticsEngine.formatProfitFactor(dash.profitFactor, dash.profitFactorInfinite), "GP / |GL|", if ((dash.profitFactor ?: 2.0) >= 1.5) tradingColors.profit else tradingColors.gold, "Gross Profit / Absolute Gross Loss."),
            KpiSpec("11. Average Win ($)", AnalyticsEngine.formatCurrency(dash.averageWin, currency), "Per win", tradingColors.profit, "Gross Profit / Winning Trades."),
            KpiSpec("12. Average Loss ($)", AnalyticsEngine.formatCurrency(dash.averageLoss, currency), "Per loss", tradingColors.loss, "Absolute Gross Loss / Losing Trades."),
            KpiSpec("13. Average R-Multiple", AnalyticsEngine.formatR(dash.averageRMultiple), "All trades", if (dash.averageRMultiple >= 0) tradingColors.profit else tradingColors.loss, "Sum of R-Multiples / Total Trades."),
            KpiSpec("14. Expectancy (R/Trade)", AnalyticsEngine.formatR(dash.expectancyR), AnalyticsEngine.formatCurrency(dash.expectancyDollar, currency, true) + "/trade", if (dash.expectancyR >= 0) tradingColors.profit else tradingColors.loss, "Sum of R-Multiples / Resolved Trades (${dash.denominatorLabel})."),
            KpiSpec("15. Max Drawdown ($)", AnalyticsEngine.formatCurrency(dash.maxDrawdownDollar, currency), "Peak to trough", tradingColors.loss, "Maximum dollar decline from peak cumulative equity."),
            KpiSpec("16. Max Drawdown (%)", AnalyticsEngine.formatPercent(dash.maxDrawdownPercent, 2), "Bal: ${AnalyticsEngine.formatCurrency(dd.initialBalance, currency)}", tradingColors.loss, "Max Drawdown ($) / Peak Equity ($) × 100 using initial account balance."),
            KpiSpec("17. Current Win Streak", "${dash.currentWinStreak}", "Active wins", tradingColors.profit, "Consecutive winning trades at the end of chronological sequence."),
            KpiSpec("18. Current Loss Streak", "${dash.currentLossStreak}", "Active losses", tradingColors.loss, "Consecutive losing trades at the end of chronological sequence."),
            KpiSpec("19. Longest Win Streak", "${dash.longestWinStreak}", "Historical max", tradingColors.profit, "Maximum consecutive winning trades."),
            KpiSpec("20. Longest Loss Streak", "${dash.longestLossStreak}", "Historical max", tradingColors.loss, "Maximum consecutive losing trades."),
        )

        kpis.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { kpi ->
                    KpiMetricCard(
                        label = kpi.label,
                        value = kpi.value,
                        subValue = kpi.sub,
                        valueColor = kpi.color,
                        formulaHint = kpi.formula,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        // Live Equity Curve Preview Card
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Cumulative Equity Curve ($)", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { onNavigate(GoldEdgeDestination.EQUITY_CURVE) }) {
                    Text("Full View")
                }
            }
            Spacer(Modifier.height(6.dp))
            EquityCurveChart(
                points = dd.tradeByTradePoints,
                showRMultiple = false,
                currencyCode = currency,
                height = 185.dp,
            )
        }

        // Quick IST Time & Session Edge Snapshot
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Edge Highlights (IST)", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { onNavigate(GoldEdgeDestination.TIME_ANALYSIS) }) {
                    Text("Time Lab")
                }
            }
            Spacer(Modifier.height(8.dp))
            HighlightLine("Best Entry Window", time.mostProfitableEntry?.let { "${it.label} (${AnalyticsEngine.formatCurrency(it.netPnl, currency, true)})" } ?: "—")
            HighlightLine("Worst Entry Window", time.leastProfitableEntry?.let { "${it.label} (${AnalyticsEngine.formatCurrency(it.netPnl, currency, true)})" } ?: "—")
            HighlightLine("Best Trading Day", bundle.analytics.weekdayAnalysis.bestPerformingDay?.let { "${it.dayName} (${AnalyticsEngine.formatCurrency(it.netProfit, currency, true)})" } ?: "—")
            HighlightLine("Best Session", bundle.analytics.sessionAnalysis.bestSession?.let { "${it.displayName} (${AnalyticsEngine.formatPercent(it.winRate)} WR)" } ?: "—")
            HighlightLine("Avg Holding Duration", IstTimeEngine.formatDuration(time.holdingStats.overallAvgSeconds))
        }

        Spacer(Modifier.height(24.dp))
    }
}

private data class KpiSpec(
    val label: String,
    val value: String,
    val sub: String,
    val color: androidx.compose.ui.graphics.Color,
    val formula: String,
)

@Composable
private fun HighlightLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
