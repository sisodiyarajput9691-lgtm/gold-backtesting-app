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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.ui.components.DrawdownAreaChart
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.EquityCurveChart
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun DrawdownAnalysisScreen(
    bundle: GoldEdgeUiBundle,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val dd = bundle.analytics.drawdownAnalysis
    val currency = bundle.settings.defaultCurrency
    var ddChartUnit by remember { mutableStateOf("PERCENT") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("drawdown_analysis_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Maximum Drawdown Analysis",
            subtitle = "Initial balance: ${AnalyticsEngine.formatCurrency(dd.initialBalance, currency)} · Absolute ($) vs Percentage (%) strictly separated",
        )

        if (bundle.analytics.filteredTrades.isEmpty()) {
            EmptyJournalState(
                title = "No Drawdown History Yet",
                subtitle = "Log chronological trades to compute peak-to-trough dollar, percentage, and R drawdowns.",
                onAddTrade = onAddTrade,
            )
            return@Column
        }

        // Core Drawdown Metrics
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Max Drawdown ($)",
                value = "-${AnalyticsEngine.formatCurrency(dd.maxDrawdownDollar, currency)}",
                subValue = "Absolute P&L drop",
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Max Drawdown (%)",
                value = "-${AnalyticsEngine.formatPercent(dd.maxDrawdownPercent, 2)}",
                subValue = "Of peak equity",
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Max Drawdown (R)",
                value = "-${AnalyticsEngine.formatR(dd.maxDrawdownR, showSign = false)}",
                subValue = "Peak-to-trough R",
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Current Drawdown",
                value = if (dd.currentDrawdownDollar > 0) "-${AnalyticsEngine.formatPercent(dd.currentDrawdownPercent, 2)}" else "At Equity Peak",
                subValue = if (dd.currentDrawdownDollar > 0) "-${AnalyticsEngine.formatCurrency(dd.currentDrawdownDollar, currency)}" else "0.00%",
                valueColor = if (dd.currentDrawdownDollar > 0) tradingColors.loss else tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Highest Equity Peak",
                value = AnalyticsEngine.formatCurrency(dd.highestEquityPeakDollar, currency),
                subValue = "High-water mark",
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Lowest After Peak",
                value = AnalyticsEngine.formatCurrency(dd.lowestEquityAfterPeakDollar, currency),
                subValue = dd.drawdownTroughDateIst?.let { "Trough: $it" } ?: "—",
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Drawdown Start Date",
                value = dd.drawdownStartDateIst ?: "—",
                subValue = "Peak before max DD",
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Recovery Date",
                value = when {
                    dd.maxDrawdownDollar <= 0.0 -> "No Drawdown"
                    dd.recovered -> dd.drawdownRecoveryDateIst ?: "Recovered"
                    else -> "Not Recovered"
                },
                subValue = dd.recoveryDurationTrades?.let { "Recovered in $it trades" } ?: "Underwater",
                valueColor = if (dd.recovered) tradingColors.profit else tradingColors.breakeven,
                modifier = Modifier.weight(1f),
            )
        }
        KpiMetricCard(
            label = "Longest Drawdown Period",
            value = "${dd.longestDrawdownPeriodTrades} trades",
            subValue = "Max consecutive trades below high-water mark",
            valueColor = tradingColors.gold,
            modifier = Modifier.fillMaxWidth(),
        )

        // Equity Curve + Peak Line
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Equity Curve vs High-Water Peak ($)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            EquityCurveChart(
                points = dd.tradeByTradePoints,
                showRMultiple = false,
                showPeakLine = true,
                currencyCode = currency,
            )
        }

        // Dedicated Underwater Drawdown Chart
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Underwater Drawdown Curve", style = MaterialTheme.typography.titleMedium, color = tradingColors.loss)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("PERCENT" to "% Drawdown", "DOLLAR" to "$ Drawdown", "R" to "R Drawdown").forEach { (code, label) ->
                    FilterChip(
                        selected = ddChartUnit == code,
                        onClick = { ddChartUnit = code },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tradingColors.lossContainer,
                            selectedLabelColor = tradingColors.loss,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            DrawdownAreaChart(
                points = dd.tradeByTradePoints,
                mode = ddChartUnit,
                currencyCode = currency,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
