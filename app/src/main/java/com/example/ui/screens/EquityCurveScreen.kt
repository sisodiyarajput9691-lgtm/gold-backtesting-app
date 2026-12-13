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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.model.DateRangeFilter
import com.example.model.SessionKey
import com.example.model.TradeDirection
import com.example.ui.components.DrawdownAreaChart
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.EquityCurveChart
import com.example.ui.components.GlobalFilterBar
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GoldEdgeUiBundle
import java.util.Locale

private enum class EquityGranularity(val label: String) {
    TRADE("Trade-by-Trade"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
}

@Composable
fun EquityCurveScreen(
    bundle: GoldEdgeUiBundle,
    onDateRangeChange: (DateRangeFilter, String, String) -> Unit,
    onStrategyChange: (String?) -> Unit,
    onDirectionChange: (TradeDirection?) -> Unit,
    onSessionChange: (String?) -> Unit = {},
    onResetFilters: () -> Unit,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val dd = bundle.analytics.drawdownAnalysis
    val currency = bundle.settings.defaultCurrency
    val strategyNames = (bundle.strategies.map { it.name } + bundle.allTrades.map { it.strategyName })
        .filter { it.isNotBlank() }.distinct().sorted()

    var showRMultiple by rememberSaveable { mutableStateOf(false) }
    var granularity by rememberSaveable { mutableStateOf(EquityGranularity.TRADE) }
    var showPeakLine by remember { mutableStateOf(true) }

    val activePoints = remember(dd, granularity) {
        when (granularity) {
            EquityGranularity.TRADE -> dd.tradeByTradePoints
            EquityGranularity.DAILY -> dd.dailyPoints
            EquityGranularity.WEEKLY -> dd.weeklyPoints
            EquityGranularity.MONTHLY -> dd.monthlyPoints
        }
    }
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
            title = "Equity & Drawdown Analyzer",
            subtitle = "Strictly separated Monetary Equity ($currency) vs. Cumulative R-Multiple · Starting balance ${AnalyticsEngine.formatCurrency(dd.initialBalance, currency)}",
            badge = "QUANT CURVE",
        )

        GlobalFilterBar(
            filter = bundle.filter,
            strategyNames = strategyNames,
            onDateRangeChange = onDateRangeChange,
            onStrategyChange = onStrategyChange,
            onDirectionChange = onDirectionChange,
            onReset = onResetFilters,
        )

        // Session Filter Row (Asia, London, New York, Custom)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = bundle.filter.sessionFilter.isNullOrBlank(),
                onClick = { onSessionChange(null) },
                label = { Text("All Sessions", style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tradingColors.goldContainer,
                    selectedLabelColor = tradingColors.gold,
                ),
            )
            SessionKey.entries.forEach { sess ->
                FilterChip(
                    selected = bundle.filter.sessionFilter.equals(sess.code, ignoreCase = true),
                    onClick = { onSessionChange(if (bundle.filter.sessionFilter == sess.code) null else sess.code) },
                    label = { Text(sess.label, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tradingColors.goldContainer,
                        selectedLabelColor = tradingColors.gold,
                    ),
                )
            }
        }

        if (bundle.analytics.filteredTrades.isEmpty()) {
            EmptyJournalState(
                title = "No Equity Curve Yet",
                subtitle = "Log or scan XAUUSD trades to plot Trade-by-Trade, Daily, Weekly, and Monthly equity and underwater drawdown curves.",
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
                    label = { Text("Monetary Equity ($currency)") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tradingColors.goldContainer,
                        selectedLabelColor = tradingColors.gold,
                    ),
                    modifier = Modifier.testTag("equity_mode_monetary"),
                )
                FilterChip(
                    selected = showRMultiple,
                    onClick = { showRMultiple = true },
                    label = { Text("Cumulative R-Multiple") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tradingColors.goldContainer,
                        selectedLabelColor = tradingColors.gold,
                    ),
                    modifier = Modifier.testTag("equity_mode_rmultiple"),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EquityGranularity.entries.forEach { mode ->
                    FilterChip(
                        selected = granularity == mode,
                        onClick = { granularity = mode },
                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("equity_granularity_${mode.name.lowercase(Locale.US)}"),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Points Plotted: ${activePoints.size} (${granularity.label})",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("High-Water Peak", style = MaterialTheme.typography.labelSmall)
                    Switch(checked = showPeakLine, onCheckedChange = { showPeakLine = it })
                }
            }
        }

        // Primary Equity Curve Canvas
        TerminalCard(
            modifier = Modifier.fillMaxWidth(),
            glowAccent = if (showRMultiple) tradingColors.holographicBlue else tradingColors.gold,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (showRMultiple) "Cumulative R-Multiple Curve" else "Cumulative Net Equity ($currency)",
                    style = MaterialTheme.typography.titleMedium,
                    color = tradingColors.gold,
                )
                StatusPill(
                    text = granularity.label.uppercase(Locale.US),
                    color = tradingColors.holographicBlue,
                    containerColor = tradingColors.holographicBlue.copy(alpha = 0.14f),
                )
            }
            Spacer(Modifier.height(10.dp))
            EquityCurveChart(
                points = activePoints,
                showRMultiple = showRMultiple,
                showPeakLine = showPeakLine,
                currencyCode = currency,
                height = 240.dp,
            )
        }

        // Underwater Drawdown Curve Canvas
        TerminalCard(modifier = Modifier.fillMaxWidth(), borderColor = tradingColors.loss.copy(alpha = 0.45f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (showRMultiple) "Underwater Drawdown (R-Multiple)" else "Underwater Drawdown ($currency)",
                    style = MaterialTheme.typography.titleMedium,
                    color = tradingColors.loss,
                )
                StatusPill(
                    text = if (dd.recovered) "RECOVERED" else "IN DRAWDOWN",
                    color = if (dd.recovered) tradingColors.profit else tradingColors.loss,
                    containerColor = if (dd.recovered) tradingColors.profitContainer else tradingColors.lossContainer,
                )
            }
            Spacer(Modifier.height(8.dp))
            DrawdownAreaChart(
                points = activePoints,
                mode = if (showRMultiple) "R" else "DOLLAR",
                currencyCode = currency,
                height = 145.dp,
            )
        }

        // Strictly Separated Monetary Drawdown vs. R-Multiple Drawdown Cards
        SectionHeader(
            title = "Monetary vs. R-Multiple Drawdown",
            subtitle = "Capital risk ($currency / %) separated cleanly from R-unit risk",
        )

        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Monetary Equity & Drawdown ($currency)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tradingColors.gold,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        label = "Highest Peak Equity",
                        value = AnalyticsEngine.formatCurrency(dd.highestEquityPeakDollar, currency),
                        subValue = "Current: ${AnalyticsEngine.formatCurrency(lastPoint?.equityDollar ?: dd.initialBalance, currency)}",
                        valueColor = tradingColors.profit,
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetricCard(
                        label = "Max Monetary DD",
                        value = "-${AnalyticsEngine.formatCurrency(dd.maxDrawdownDollar, currency)}",
                        subValue = "-${AnalyticsEngine.formatPercent(dd.maxDrawdownPercent, 2)} from peak",
                        valueColor = tradingColors.loss,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        label = "Current Drawdown",
                        value = "-${AnalyticsEngine.formatCurrency(dd.currentDrawdownDollar, currency)}",
                        subValue = "-${AnalyticsEngine.formatPercent(dd.currentDrawdownPercent, 2)}",
                        valueColor = if (dd.currentDrawdownDollar <= 1e-6) tradingColors.profit else tradingColors.loss,
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetricCard(
                        label = "Recovery from Peak",
                        value = AnalyticsEngine.formatPercent(dd.recoveryFromPreviousPeakPercent, 1),
                        subValue = if (dd.recovered) "At / above peak" else "Recovering",
                        valueColor = if (dd.recoveryFromPreviousPeakPercent >= 99.9) tradingColors.profit else tradingColors.gold,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "R-Multiple Equity & Drawdown (R)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tradingColors.holographicBlue,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        label = "Highest Peak R",
                        value = AnalyticsEngine.formatR(dd.highestPeakR),
                        subValue = "Current: ${AnalyticsEngine.formatR(lastPoint?.cumulativeR ?: 0.0)}",
                        valueColor = tradingColors.holographicBlue,
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetricCard(
                        label = "Max R Drawdown",
                        value = "-${String.format(Locale.US, "%.2fR", dd.maxDrawdownR)}",
                        subValue = "Current DD: -${String.format(Locale.US, "%.2fR", dd.currentDrawdownR)}",
                        valueColor = tradingColors.loss,
                        modifier = Modifier.weight(1f),
                    )
                }
                HorizontalDivider(color = tradingColors.cardBorder)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Longest Drawdown Span", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "${dd.longestDrawdownPeriodTrades} trades · ${dd.drawdownDurationDays} day(s)",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Max DD Recovery Time", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = if (dd.recovered) {
                            "${dd.recoveryDurationTrades ?: 0} trades · ${dd.recoveryDurationDays ?: 0} day(s)"
                        } else {
                            "Not yet recovered"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        color = if (dd.recovered) tradingColors.profit else tradingColors.loss,
                    )
                }
                if (dd.drawdownStartDateIst != null && dd.drawdownTroughDateIst != null) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Peak → Trough (IST)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${IstTimeEngine.formatDateDdMmYyyy(dd.drawdownStartDateIst)} → ${IstTimeEngine.formatDateDdMmYyyy(dd.drawdownTroughDateIst)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}
