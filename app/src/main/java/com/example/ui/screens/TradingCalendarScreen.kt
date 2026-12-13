package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.model.Trade
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GoldEdgeUiBundle
import java.util.Locale

@Composable
fun TradingCalendarScreen(
    bundle: GoldEdgeUiBundle,
    onEditTrade: (Trade) -> Unit,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val calReport = bundle.analytics.calendarReport
    val currency = bundle.settings.defaultCurrency

    // Initialize month to latest trade month or current IST month
    val defaultYm = remember(bundle.analytics.filteredTrades) {
        val latest = bundle.analytics.filteredTrades.maxByOrNull { it.entryEpochMillis }
        if (latest != null) latest.entryDateIst.take(7) else IstTimeEngine.nowIst().yearMonth
    }
    var viewYear by remember(defaultYm) { mutableIntStateOf(defaultYm.substringBefore("-").toIntOrNull() ?: 2026) }
    var viewMonth by remember(defaultYm) { mutableIntStateOf(defaultYm.substringAfter("-").toIntOrNull() ?: 12) }
    var selectedDateIst by remember { mutableStateOf<String?>(null) }

    val currentYearMonth = String.format(Locale.US, "%04d-%02d", viewYear, viewMonth)
    val currentMonthSummary = calReport.monthlySummaries.firstOrNull { it.yearMonth == currentYearMonth }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("trading_calendar_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "IST Trading Calendar",
            subtitle = "Tap any highlighted date to inspect all trades taken on that day",
        )

        if (bundle.analytics.filteredTrades.isEmpty()) {
            EmptyJournalState(
                title = "No Calendar Activity Yet",
                subtitle = "Log XAUUSD trades to populate your monthly profit/loss calendar.",
                onAddTrade = onAddTrade,
            )
            return@Column
        }

        // Best/Worst Day & Month Highlights
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Best Day",
                value = calReport.bestDay?.let { AnalyticsEngine.formatCurrency(it.netPnl, currency, true) } ?: "—",
                subValue = calReport.bestDay?.dateIst,
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Worst Day",
                value = calReport.worstDay?.let { AnalyticsEngine.formatCurrency(it.netPnl, currency, true) } ?: "—",
                subValue = calReport.worstDay?.dateIst,
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Best Month",
                value = calReport.mostProfitableMonth?.displayName ?: "—",
                subValue = calReport.mostProfitableMonth?.let { AnalyticsEngine.formatCurrency(it.netPnl, currency, true) },
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Worst Month",
                value = calReport.worstMonth?.displayName ?: "—",
                subValue = calReport.worstMonth?.let { AnalyticsEngine.formatCurrency(it.netPnl, currency, true) },
                valueColor = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
        }

        // Month Navigator & Grid
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    if (viewMonth == 1) { viewMonth = 12; viewYear-- } else viewMonth--
                }) {
                    Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous month")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = IstTimeEngine.monthDisplayName(currentYearMonth),
                        style = MaterialTheme.typography.titleLarge,
                        color = tradingColors.gold,
                    )
                    if (currentMonthSummary != null) {
                        Text(
                            text = "${AnalyticsEngine.formatCurrency(currentMonthSummary.netPnl, currency, true)} · ${currentMonthSummary.totalTrades}t · ${AnalyticsEngine.formatPercent(currentMonthSummary.winRate)} WR",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (currentMonthSummary.netPnl >= 0) tradingColors.profit else tradingColors.loss,
                        )
                    } else {
                        Text("No trades this month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = {
                    if (viewMonth == 12) { viewMonth = 1; viewYear++ } else viewMonth++
                }) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = "Next month")
                }
            }

            Spacer(Modifier.height(10.dp))

            // Weekday Header (Mon..Sun)
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach { d ->
                    Text(
                        text = d,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            val daysInMonth = IstTimeEngine.daysInMonth(viewYear, viewMonth)
            val startOffset = IstTimeEngine.firstDayOfWeekMon1(viewYear, viewMonth) - 1 // 0..6
            val totalCells = startOffset + daysInMonth
            val rows = (totalCells + 6) / 7

            for (row in 0 until rows) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    for (col in 0..6) {
                        val cellIndex = row * 7 + col
                        val dayNum = cellIndex - startOffset + 1
                        if (dayNum !in 1..daysInMonth) {
                            Box(modifier = Modifier.weight(1f).height(58.dp))
                        } else {
                            val dateKey = String.format(Locale.US, "%04d-%02d-%02d", viewYear, viewMonth, dayNum)
                            val daySummary = calReport.dayMap[dateKey]
                            val isSelected = selectedDateIst == dateKey

                            val bgColor = when {
                                daySummary == null -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                daySummary.netPnl > 0.0 -> tradingColors.profitContainer
                                daySummary.netPnl < 0.0 -> tradingColors.lossContainer
                                else -> tradingColors.goldContainer
                            }
                            val textColor = when {
                                daySummary == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                daySummary.netPnl > 0.0 -> tradingColors.profit
                                daySummary.netPnl < 0.0 -> tradingColors.loss
                                else -> tradingColors.breakeven
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = bgColor,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 0.5.dp,
                                    color = if (isSelected) tradingColors.gold else tradingColors.cardBorder,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .clickable { selectedDateIst = dateKey },
                            ) {
                                Column(
                                    modifier = Modifier.padding(3.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = "$dayNum",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (daySummary != null) {
                                        Text(
                                            text = formatCompactPnl(daySummary.netPnl),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                            color = textColor,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = "${daySummary.wins}W/${daySummary.losses}L",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Selected Date Drill-Down
        selectedDateIst?.let { dateKey ->
            val dayData = calReport.dayMap[dateKey]
            TerminalCard(modifier = Modifier.fillMaxWidth()) {
                Text("Trades on $dateKey (IST)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
                Spacer(Modifier.height(6.dp))
                if (dayData == null) {
                    Text("No trades recorded on this date.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(
                        text = "Daily P&L: ${AnalyticsEngine.formatCurrency(dayData.netPnl, currency, true)} (${AnalyticsEngine.formatR(dayData.netR)}) · ${dayData.totalTrades} trades (${dayData.wins}W / ${dayData.losses}L / ${dayData.breakevens}BE) · WR ${AnalyticsEngine.formatWinRate(dayData.winRate, dayData.wins + dayData.losses)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (dayData.netPnl >= 0) tradingColors.profit else tradingColors.loss,
                    )
                    Spacer(Modifier.height(8.dp))
                    dayData.trades.forEachIndexed { i, t ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onEditTrade(t) }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                val entry12h = IstTimeEngine.formatStoredTime12Hour(t.entryTimeIst, t.entryEpochMillis)
                                val exit12h = IstTimeEngine.formatStoredTime12Hour(t.exitTimeIst, t.exitEpochMillis)
                                Text("${t.tradeCode} · ${t.direction} · ${t.strategyName}", style = MaterialTheme.typography.titleSmall)
                                Text("$entry12h → $exit12h IST (${t.sessionName}) · ${AnalyticsEngine.formatR(t.rMultiple)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = AnalyticsEngine.formatCurrency(t.actualPnl, currency, true),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                color = if (t.actualPnl > 0) tradingColors.profit else if (t.actualPnl < 0) tradingColors.loss else tradingColors.breakeven,
                            )
                        }
                        if (i < dayData.trades.lastIndex) HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.4f))
                    }
                }
            }
        }

        // Monthly Performance Summary Table
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Monthly Performance Summary", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            calReport.monthlySummaries.reversed().forEachIndexed { idx, m ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(m.displayName, style = MaterialTheme.typography.titleSmall)
                        Text("${m.totalTrades} trades · ${m.tradingDays} active days · ${AnalyticsEngine.formatR(m.netR)} · ${AnalyticsEngine.formatWinRate(m.winRate, m.wins + m.losses)} WR", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = AnalyticsEngine.formatCurrency(m.netPnl, currency, true),
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                        color = if (m.netPnl >= 0) tradingColors.profit else tradingColors.loss,
                    )
                }
                if (idx < calReport.monthlySummaries.lastIndex) HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.4f))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun formatCompactPnl(pnl: Double): String {
    val abs = kotlin.math.abs(pnl)
    val sign = if (pnl >= 0) "+" else "-"
    return when {
        abs >= 1000.0 -> String.format(Locale.US, "%s%.1fk", sign, abs / 1000.0)
        else -> String.format(Locale.US, "%s%.0f", sign, abs)
    }
}
