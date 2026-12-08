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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.model.DateRangeFilter
import com.example.model.TradeDirection
import com.example.ui.components.DrawdownAreaChart
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.EquityCurveChart
import com.example.ui.components.GlobalFilterBar
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun EquityCurveScreen(
    bundle: GoldEdgeUiBundle,
    onDateRangeChange: (DateRangeFilter, String, String) -> Unit,
    onStrategyChange: (String?) -> Unit,
    onDirectionChange: (TradeDirection?) -> Unit,
    onResetFilters: () -> Unit,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val dd = bundle.analytics.drawdownAnalysis
    val currency = bundle.settings.defaultCurrency
    val strategyNames = (bundle.strategies.map { it.name } + bundle.allTrades.map { it.strategyName })
        .filter { it.isNotBlank() }.distinct().sorted()

    var showRMultiple by remember { mutableStateOf(false) }
    var useDailyPoints by remember { mutableStateOf(false) }
    var showPeakLine by remember { mutableStateOf(true) }

    val activePoints = if (useDailyPoints) dd.dailyPoints else dd.tradeByTradePoints
    val lastPoint = activePoints.lastOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("equity_curve_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Dynamic Equity Curve",
            subtitle = "Strictly separated Dollar Equity vs R-Multiple Equity · Starting balance ${AnalyticsEngine.formatCurrency(dd.initialBalance, currency)}",
        )

        GlobalFilterBar(
            filter = bundle.filter,
            strategyNames = strategyNames,
            onDateRangeChange = onDateRangeChange,
            onStrategyChange = onStrategyChange,
            onDirectionChange = onDirectionChange,
            onReset = onResetFilters,
        )

        if (bundle.analytics.filteredTrades.isEmpty()) {
            EmptyJournalState(
                title = "No Equity Curve Yet",
                subtitle = "Log XAUUSD trades to plot cumulative dollar and R-Multiple equity curves.",
                onAddTrade = onAddTrade,
            )
            return@Column
        }

        // Unit & Granularity Controls
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !showRMultiple,
                    onClick = { showRMultiple = false },
                    label = { Text("Dollar Equity ($currency)") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tradingColors.goldContainer,
                        selectedLabelColor = tradingColors.gold,
                    ),
                )
                FilterChip(
                    selected = showRMultiple,
                    onClick = { showRMultiple = true },
                    label = { Text("Cumulative R-Multiple") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tradingColors.goldContainer,
                        selectedLabelColor = tradingColors.gold,
                    ),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useDailyPoints,
                        onClick = { useDailyPoints = false },
                        label = { Text("Trade-by-Trade", style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = useDailyPoints,
                        onClick = { useDailyPoints = true },
                        label = { Text("Daily Equity", style = MaterialTheme.typography.labelSmall) },
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Peak", style = MaterialTheme.typography.labelSmall)
                    Switch(checked = showPeakLine, onCheckedChange = { showPeakLine = it })
                }
            }
        }

        // Summary Strip (strictly matching selected unit)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!showRMultiple) {
                KpiMetricCard(
                    label = "Current Equity",
                    value = AnalyticsEngine.formatCurrency(lastPoint?.equityDollar ?: dd.initialBalance, currency),
                    subValue = "Start: ${AnalyticsEngine.formatCurrency(dd.initialBalance, currency)}",
                    valueColor = if ((lastPoint?.cumulativePnlDollar ?: 0.0) >= 0) tradingColors.profit else tradingColors.loss,
                    modifier = Modifier.weight(1f),
                )
                KpiMetricCard(
                    label = "Cumulative P&L",
                    value = AnalyticsEngine.formatCurrency(lastPoint?.cumulativePnlDollar ?: 0.0, currency, true),
                    subValue = "Peak: ${AnalyticsEngine.formatCurrency(dd.highestEquityPeakDollar, currency)}",
                    valueColor = if ((lastPoint?.cumulativePnlDollar ?: 0.0) >= 0) tradingColors.profit else tradingColors.loss,
                    modifier = Modifier.weight(1f),
                )
            } else {
                KpiMetricCard(
                    label = "Cumulative R",
                    value = AnalyticsEngine.formatR(lastPoint?.cumulativeR ?: 0.0),
                    subValue = "Peak R: ${AnalyticsEngine.formatR(lastPoint?.peakR ?: 0.0)}",
                    valueColor = if ((lastPoint?.cumulativeR ?: 0.0) >= 0) tradingColors.profit else tradingColors.loss,
                    modifier = Modifier.weight(1f),
                )
                KpiMetricCard(
                    label = "Max R Drawdown",
                    value = "-${AnalyticsEngine.formatR(dd.maxDrawdownR, showSign = false)}",
                    subValue = "Current DD: -${AnalyticsEngine.formatR(dd.currentDrawdownR, showSign = false)}",
                    valueColor = tradingColors.loss,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (showRMultiple) "Cumulative R-Multiple Curve" else "Account Equity Curve ($currency)",
                style = MaterialTheme.typography.titleMedium,
                color = tradingColors.gold,
            )
            Spacer(Modifier.height(10.dp))
            EquityCurveChart(
                points = activePoints,
                showRMultiple = showRMultiple,
                showPeakLine = showPeakLine,
                currencyCode = currency,
                height = 240.dp,
            )
        }

        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (showRMultiple) "Drawdown Visualization (R)" else "Drawdown Visualization ($currency)",
                style = MaterialTheme.typography.titleMedium,
                color = tradingColors.loss,
            )
            Spacer(Modifier.height(8.dp))
            DrawdownAreaChart(
                points = activePoints,
                mode = if (showRMultiple) "R" else "DOLLAR",
                currencyCode = currency,
                height = 140.dp,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
