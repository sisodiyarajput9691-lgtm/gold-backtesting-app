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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.ui.components.BarDatum
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SignedBarChart
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun SessionAnalysisScreen(
    bundle: GoldEdgeUiBundle,
    onEditSessionBoundaries: () -> Unit,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val report = bundle.analytics.sessionAnalysis
    val currency = bundle.settings.defaultCurrency

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("session_analysis_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Trading Session Analysis",
            subtitle = "Asia, London, New York & Custom sessions configured in IST (DST-editable)",
        )

        OutlinedButton(
            onClick = onEditSessionBoundaries,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Edit IST Session Boundaries (DST Adjustment) in Settings")
        }

        if (bundle.analytics.filteredTrades.isEmpty()) {
            EmptyJournalState(
                title = "No Session Performance Yet",
                subtitle = "Log XAUUSD trades across Asia, London, and New York sessions to isolate your strongest liquidity window.",
                onAddTrade = onAddTrade,
            )
            return@Column
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Best Session",
                value = report.bestSession?.displayName ?: "—",
                subValue = report.bestSession?.let { "${AnalyticsEngine.formatCurrency(it.netPnl, currency, true)} · ${AnalyticsEngine.formatPercent(it.winRate)}" },
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Worst Session",
                value = report.worstSession?.displayName ?: "—",
                subValue = report.worstSession?.let { "${AnalyticsEngine.formatCurrency(it.netPnl, currency, true)} · ${AnalyticsEngine.formatPercent(it.winRate)}" },
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }

        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Net P&L by Session", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            SignedBarChart(
                data = report.sessions.map { BarDatum(it.sessionCode.take(6), it.netPnl, it.totalTrades) },
                currencyCode = currency,
            )
        }

        report.sessions.forEach { s ->
            val pnlColor = when {
                s.netPnl > 0 -> tradingColors.profit
                s.netPnl < 0 -> tradingColors.loss
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            TerminalCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(s.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(s.windowIstLabel, style = MaterialTheme.typography.labelSmall, color = tradingColors.gold)
                    }
                    Text(
                        text = AnalyticsEngine.formatCurrency(s.netPnl, currency, true),
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                        color = pnlColor,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetricMini("Trades", "${s.totalTrades} (${s.wins}W/${s.losses}L)")
                    MetricMini("Win Rate", AnalyticsEngine.formatPercent(s.winRate))
                    MetricMini("Avg R", AnalyticsEngine.formatR(s.averageR))
                }
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetricMini("Profit Factor", AnalyticsEngine.formatProfitFactor(s.profitFactor, s.profitFactorInfinite))
                    MetricMini("Avg Holding", IstTimeEngine.formatDuration(s.averageHoldingSeconds))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MetricMini(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}
