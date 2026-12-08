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
import com.example.model.BreakevenMode
import com.example.model.TradeStatus
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GoldEdgeUiBundle
import java.util.Locale

@Composable
fun StreakAnalysisScreen(
    bundle: GoldEdgeUiBundle,
    onChangeBreakevenMode: (BreakevenMode) -> Unit,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val report = bundle.analytics.streakAnalysis
    val currency = bundle.settings.defaultCurrency

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("streak_analysis_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Winning & Losing Streak Analysis",
            subtitle = "Chronological run lengths, profit/loss bursts & configurable breakeven rules",
        )

        // Configurable Breakeven Treatment Switcher
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Breakeven Streak Treatment", style = MaterialTheme.typography.titleSmall, color = tradingColors.gold)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BreakevenMode.entries.forEach { mode ->
                    FilterChip(
                        selected = report.breakevenMode == mode,
                        onClick = { onChangeBreakevenMode(mode) },
                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tradingColors.goldContainer,
                            selectedLabelColor = tradingColors.gold,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = report.breakevenMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (bundle.analytics.filteredTrades.isEmpty()) {
            EmptyJournalState(
                title = "No Streak Sequence Yet",
                subtitle = "Log chronological XAUUSD trades to analyze winning and losing runs.",
                onAddTrade = onAddTrade,
            )
            return@Column
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Longest Win Streak",
                value = "${report.longestWinningStreak}",
                subValue = "Consecutive wins",
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Longest Loss Streak",
                value = "${report.longestLosingStreak}",
                subValue = "Consecutive losses",
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Current Win Streak",
                value = "${report.currentWinningStreak}",
                subValue = "Active run",
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Current Loss Streak",
                value = "${report.currentLosingStreak}",
                subValue = "Active run",
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Avg Win Streak",
                value = String.format(Locale.US, "%.2f", report.averageWinningStreak),
                subValue = "${report.totalWinningStreaks} win streaks",
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Avg Loss Streak",
                value = String.format(Locale.US, "%.2f", report.averageLosingStreak),
                subValue = "${report.totalLosingStreaks} loss streaks",
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Max Win-Streak Profit",
                value = AnalyticsEngine.formatCurrency(report.maxProfitDuringWinStreak, currency, true),
                subValue = "Best single burst",
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Max Loss-Streak Loss",
                value = "-${AnalyticsEngine.formatCurrency(report.maxLossDuringLossStreak, currency)}",
                subValue = "Worst single slide",
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        KpiMetricCard(
            label = "Total Distinct Streaks",
            value = "${report.totalStreaks}",
            subValue = if (report.breakevenMode == BreakevenMode.SEPARATE) "Includes BE streaks (max BE: ${report.longestBreakevenStreak})" else "Win + Loss runs",
            valueColor = tradingColors.gold,
            modifier = Modifier.fillMaxWidth(),
        )

        // Chronological Streak History
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Recent Streak Sequence", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            report.history.reversed().take(20).forEachIndexed { idx, ev ->
                val color = when (ev.type) {
                    TradeStatus.WIN -> tradingColors.profit
                    TradeStatus.LOSS -> tradingColors.loss
                    TradeStatus.BREAKEVEN -> tradingColors.breakeven
                }
                val bg = when (ev.type) {
                    TradeStatus.WIN -> tradingColors.profitContainer
                    TradeStatus.LOSS -> tradingColors.lossContainer
                    TradeStatus.BREAKEVEN -> tradingColors.goldContainer
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill("${ev.length}× ${ev.type.label.uppercase()}", color, bg)
                        Text(
                            text = if (ev.startDateIst == ev.endDateIst) ev.startDateIst else "${ev.startDateIst} → ${ev.endDateIst}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = AnalyticsEngine.formatCurrency(ev.cumulativePnl, currency, true),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                        color = color,
                    )
                }
                if (idx < report.history.reversed().take(20).lastIndex) {
                    HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.4f))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
