package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.model.TimeBucketMode
import com.example.ui.components.BarDatum
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.HoldingDurationScatterChart
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SignedBarChart
import com.example.ui.components.TerminalCard
import com.example.ui.components.WinRateBarChart
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun TimeAnalysisScreen(
    bundle: GoldEdgeUiBundle,
    onSelectBucketMode: (TimeBucketMode, Int?) -> Unit,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val report = bundle.analytics.timeAnalysis
    val currency = bundle.settings.defaultCurrency
    var showOnlyActiveBuckets by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("time_analysis_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "IST Time & Holding Analysis",
            subtitle = "Discover your highest-edge Gold entry & exit windows in Asia/Kolkata",
        )

        if (bundle.analytics.filteredTrades.isEmpty()) {
            EmptyJournalState(
                title = "No Timed Trades Yet",
                subtitle = "Log XAUUSD trades with IST entry and exit timestamps to unlock hourly, 30-min, and holding-time analytics.",
                onAddTrade = onAddTrade,
            )
            return@Column
        }

        // Interval Mode Switcher: Hourly / 30-Min / Custom (15m, 45m, 120m)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = report.mode == TimeBucketMode.HOURLY,
                onClick = { onSelectBucketMode(TimeBucketMode.HOURLY, 60) },
                label = { Text("Hourly (60m)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tradingColors.goldContainer,
                    selectedLabelColor = tradingColors.gold,
                ),
            )
            FilterChip(
                selected = report.mode == TimeBucketMode.HALF_HOUR,
                onClick = { onSelectBucketMode(TimeBucketMode.HALF_HOUR, 30) },
                label = { Text("30-Minute") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tradingColors.goldContainer,
                    selectedLabelColor = tradingColors.gold,
                ),
            )
            listOf(15, 45, 120).forEach { customMin ->
                FilterChip(
                    selected = report.mode == TimeBucketMode.CUSTOM && report.intervalMinutes == customMin,
                    onClick = { onSelectBucketMode(TimeBucketMode.CUSTOM, customMin) },
                    label = { Text("Custom ${customMin}m") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tradingColors.goldContainer,
                        selectedLabelColor = tradingColors.gold,
                    ),
                )
            }
        }

        // Entry Time Key Highlights (4 cards)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Most Profitable Entry",
                value = report.mostProfitableEntry?.label ?: "—",
                subValue = report.mostProfitableEntry?.let { AnalyticsEngine.formatCurrency(it.netPnl, currency, true) },
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Least Profitable Entry",
                value = report.leastProfitableEntry?.label ?: "—",
                subValue = report.leastProfitableEntry?.let { AnalyticsEngine.formatCurrency(it.netPnl, currency, true) },
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Highest Win-Rate Entry",
                value = report.highestWinRateEntry?.label ?: "—",
                subValue = report.highestWinRateEntry?.let { "${AnalyticsEngine.formatPercent(it.winRate)} (${it.totalTrades}t)" },
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Lowest Win-Rate Entry",
                value = report.lowestWinRateEntry?.label ?: "—",
                subValue = report.lowestWinRateEntry?.let { "${AnalyticsEngine.formatPercent(it.winRate)} (${it.totalTrades}t)" },
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }

        // Chart 1: Entry Time vs Net Profit
        val entryActiveOrHourly = if (report.mode == TimeBucketMode.HOURLY) {
            report.entryBuckets
        } else {
            report.entryBuckets.filter { it.totalTrades > 0 }
        }
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Entry Window vs Net P&L (IST)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            SignedBarChart(
                data = entryActiveOrHourly.map { BarDatum(it.label.take(5), it.netPnl, it.totalTrades) },
                currencyCode = currency,
            )
        }

        // Chart 2: Entry Time vs Win Rate
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Entry Window vs Win Rate % (IST)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            WinRateBarChart(
                data = entryActiveOrHourly.map { BarDatum(it.label.take(5), it.winRate, it.totalTrades) },
            )
        }

        // Exit Time Analysis Highlights + Chart 3
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Exit Time Analysis (IST)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiMetricCard(
                    label = "Best Exit Hour",
                    value = report.mostProfitableExit?.label?.take(5) ?: "—",
                    subValue = report.mostProfitableExit?.let { AnalyticsEngine.formatCurrency(it.netPnl, currency, true) },
                    valueColor = tradingColors.profit,
                    modifier = Modifier.weight(1f),
                )
                KpiMetricCard(
                    label = "Worst Exit Hour",
                    value = report.leastProfitableExit?.label?.take(5) ?: "—",
                    subValue = report.leastProfitableExit?.let { AnalyticsEngine.formatCurrency(it.netPnl, currency, true) },
                    valueColor = tradingColors.loss,
                    modifier = Modifier.weight(1f),
                )
                KpiMetricCard(
                    label = "Avg Exit Time",
                    value = report.averageExitTimeIst.removeSuffix(" IST"),
                    subValue = "IST 24h",
                    valueColor = tradingColors.gold,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            SignedBarChart(
                data = report.exitHourlyBuckets.map { BarDatum(it.label.take(2), it.netPnl, it.totalTrades) },
                currencyCode = currency,
                height = 150.dp,
            )
        }

        // Average Holding Time (All 8 Required Metrics + Chart 4)
        val hold = report.holdingStats
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Holding Duration Intelligence", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Text(
                text = "Valid timed trades: ${hold.validTimedTrades} · Overnight holds: ${hold.overnightTradesCount}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            val holdMetrics = listOf(
                "Overall Avg" to IstTimeEngine.formatDuration(hold.overallAvgSeconds),
                "Median Hold" to IstTimeEngine.formatDuration(hold.medianSeconds),
                "Winning Avg" to IstTimeEngine.formatDuration(hold.winningAvgSeconds),
                "Losing Avg" to IstTimeEngine.formatDuration(hold.losingAvgSeconds),
                "BUY Avg" to IstTimeEngine.formatDuration(hold.buyAvgSeconds),
                "SELL Avg" to IstTimeEngine.formatDuration(hold.sellAvgSeconds),
                "Longest Trade" to IstTimeEngine.formatDuration(hold.longestSeconds),
                "Shortest Trade" to IstTimeEngine.formatDuration(hold.shortestSeconds),
            )
            holdMetrics.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { (k, v) ->
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(v, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Holding Duration vs Trade P&L", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            HoldingDurationScatterChart(
                points = report.holdingScatterPoints,
                currencyCode = currency,
            )
        }

        // Hourly / Interval Performance Table (00:00–00:59 through 23:00–23:59)
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Performance Table (${report.mode.label})", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
                FilterChip(
                    selected = showOnlyActiveBuckets,
                    onClick = { showOnlyActiveBuckets = !showOnlyActiveBuckets },
                    label = { Text("Active Only", style = MaterialTheme.typography.labelSmall) },
                )
            }
            Spacer(Modifier.height(8.dp))

            val displayedRows = if (showOnlyActiveBuckets) {
                report.entryBuckets.filter { it.totalTrades > 0 }
            } else {
                report.entryBuckets
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                // Header
                Row(modifier = Modifier.padding(vertical = 6.dp)) {
                    TableCell("Interval (IST)", 110.dp, isHeader = true)
                    TableCell("Total", 48.dp, isHeader = true)
                    TableCell("Wins", 48.dp, isHeader = true)
                    TableCell("Loss", 48.dp, isHeader = true)
                    TableCell("Win %", 64.dp, isHeader = true)
                    TableCell("Net P&L", 92.dp, isHeader = true)
                    TableCell("Avg R", 66.dp, isHeader = true)
                    TableCell("Avg Hold", 76.dp, isHeader = true)
                }
                HorizontalDivider(color = tradingColors.cardBorder)
                displayedRows.forEach { b ->
                    val pnlColor = when {
                        b.netPnl > 0 -> tradingColors.profit
                        b.netPnl < 0 -> tradingColors.loss
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(modifier = Modifier.padding(vertical = 6.dp)) {
                        TableCell(b.label, 110.dp)
                        TableCell("${b.totalTrades}", 48.dp)
                        TableCell("${b.wins}", 48.dp, color = if (b.wins > 0) tradingColors.profit else MaterialTheme.colorScheme.onSurfaceVariant)
                        TableCell("${b.losses}", 48.dp, color = if (b.losses > 0) tradingColors.loss else MaterialTheme.colorScheme.onSurfaceVariant)
                        TableCell(if (b.totalTrades > 0) AnalyticsEngine.formatPercent(b.winRate) else "—", 64.dp)
                        TableCell(if (b.totalTrades > 0) AnalyticsEngine.formatCurrency(b.netPnl, currency, true) else "—", 92.dp, color = pnlColor)
                        TableCell(if (b.totalTrades > 0) AnalyticsEngine.formatR(b.averageR) else "—", 66.dp, color = pnlColor)
                        TableCell(if (b.totalTrades > 0) IstTimeEngine.formatDuration(b.averageHoldingSeconds) else "—", 76.dp)
                    }
                    HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.35f))
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun TableCell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    isHeader: Boolean = false,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Text(
        text = text,
        style = if (isHeader) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
        fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
        color = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else color,
        modifier = Modifier
            .width(width)
            .padding(end = 6.dp),
    )
}
