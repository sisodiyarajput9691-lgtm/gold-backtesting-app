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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.ui.components.BarDatum
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SignedBarChart
import com.example.ui.components.TerminalCard
import com.example.ui.components.WinRateBarChart
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun DayAnalysisScreen(
    bundle: GoldEdgeUiBundle,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val report = bundle.analytics.weekdayAnalysis
    val currency = bundle.settings.defaultCurrency

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("day_analysis_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Day-of-Week Analysis",
            subtitle = "Monday–Sunday performance grouped by IST entry date (includes weekend trades if present)",
        )

        if (bundle.analytics.filteredTrades.isEmpty()) {
            EmptyJournalState(
                title = "No Weekday Data Yet",
                subtitle = "Log XAUUSD trades to compare Monday through Sunday profitability and win rates.",
                onAddTrade = onAddTrade,
            )
            return@Column
        }

        // 6 Summary Identification Cards (Weekday + Calendar Day + Avg Daily R)
        val cal = bundle.analytics.calendarReport
        val dash = bundle.analytics.dashboard
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Best Weekday",
                value = report.bestPerformingDay?.dayName ?: "—",
                subValue = report.bestPerformingDay?.let { AnalyticsEngine.formatCurrency(it.netProfit, currency, true) },
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Worst Weekday",
                value = report.worstPerformingDay?.dayName ?: "—",
                subValue = report.worstPerformingDay?.let { AnalyticsEngine.formatCurrency(it.netProfit, currency, true) },
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Best Calendar Day",
                value = cal.bestDay?.dateIst ?: "—",
                subValue = cal.bestDay?.let { "${AnalyticsEngine.formatCurrency(it.netPnl, currency, true)} · ${AnalyticsEngine.formatR(it.netR)}" },
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Worst Calendar Day",
                value = cal.worstDay?.dateIst ?: "—",
                subValue = cal.worstDay?.let { "${AnalyticsEngine.formatCurrency(it.netPnl, currency, true)} · ${AnalyticsEngine.formatR(it.netR)}" },
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Avg Daily R",
                value = AnalyticsEngine.formatR(dash.averageDailyR),
                subValue = "Avg Daily P&L: ${AnalyticsEngine.formatCurrency(dash.averageDailyPnl, currency, true)}",
                valueColor = if (dash.averageDailyR >= 0.0) tradingColors.profit else tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Highest Win-Rate Day",
                value = report.highestWinRateDay?.dayName ?: "—",
                subValue = report.highestWinRateDay?.let { "${AnalyticsEngine.formatPercent(it.winRate)} (${it.totalTrades}t)" },
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
        }

        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Net Profit by Weekday (IST)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            SignedBarChart(
                data = report.days.map { BarDatum(it.shortName, it.netProfit, it.totalTrades) },
                currencyCode = currency,
            )
        }

        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Win Rate % by Weekday", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            WinRateBarChart(
                data = report.days.map { BarDatum(it.shortName, it.winRate, it.totalTrades) },
            )
        }

        // Complete Monday..Sunday Cards
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Full 7-Day Breakdown", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            report.days.forEachIndexed { idx, day ->
                val netColor = when {
                    day.netProfit > 0 -> tradingColors.profit
                    day.netProfit < 0 -> tradingColors.loss
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${day.dayName} (${day.totalTrades} trades · ${day.wins}W / ${day.losses}L)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = AnalyticsEngine.formatCurrency(day.netProfit, currency, true),
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                            color = netColor,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("WR: ${AnalyticsEngine.formatPercent(day.winRate)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Avg P&L: ${AnalyticsEngine.formatCurrency(day.averageProfit, currency, true)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Avg R: ${AnalyticsEngine.formatR(day.averageR)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("PF: ${AnalyticsEngine.formatProfitFactor(day.profitFactor, day.profitFactorInfinite)}", style = MaterialTheme.typography.labelSmall, color = tradingColors.gold)
                    }
                }
                if (idx < report.days.lastIndex) {
                    HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.45f))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
