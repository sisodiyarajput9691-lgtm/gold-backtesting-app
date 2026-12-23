package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.HeatmapDimension
import com.example.analytics.IstTimeEngine
import com.example.analytics.TradingIntelligenceEngine
import com.example.model.AssetType
import com.example.model.DateRangeFilter
import com.example.model.TradeDirection
import com.example.ui.components.DashboardUpdateBanner
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.EquityCurveChart
import com.example.ui.components.ErrorBanner
import com.example.ui.components.GlobalFilterBar
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.update.UpdateUiState
import com.example.viewmodel.GoldEdgeDestination
import com.example.viewmodel.GoldEdgeUiBundle
import kotlin.math.abs

@Composable
fun DashboardScreen(
    bundle: GoldEdgeUiBundle,
    onNavigate: (GoldEdgeDestination) -> Unit,
    onOpenTradeDetails: (String) -> Unit = {},
    onDateRangeChange: (DateRangeFilter, String, String) -> Unit,
    onStrategyChange: (String?) -> Unit,
    onDirectionChange: (TradeDirection?) -> Unit,
    onAssetFilterChange: (AssetType) -> Unit = {},
    onResetFilters: () -> Unit,
    onToggleDemo: (Boolean) -> Unit,
    updateState: UpdateUiState = UpdateUiState(),
    onOpenUpdates: () -> Unit = {},
    onDismissUpdateBanner: () -> Unit = {},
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

    val coachPreview = remember(bundle.analytics.filteredTrades, bundle.strategies, bundle.settings) {
        TradingIntelligenceEngine.computeCoachSnapshot(
            trades = bundle.analytics.filteredTrades,
            strategies = bundle.strategies,
            settings = bundle.settings,
        )
    }
    val weekdayHeatmap = remember(bundle.analytics.filteredTrades, bundle.settings) {
        TradingIntelligenceEngine.computeHeatmap(
            trades = bundle.analytics.filteredTrades,
            settings = bundle.settings,
            dimension = HeatmapDimension.WEEKDAY,
        )
    }
    val recentTrades = remember(bundle.sortedFilteredTrades) {
        bundle.sortedFilteredTrades.take(5)
    }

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

        if (updateState.shouldShowDashboardBanner) {
            DashboardUpdateBanner(
                updateState = updateState,
                onUpdateNow = onOpenUpdates,
                onDismiss = onDismissUpdateBanner,
            )
        }

        if (bundle.errorMessage != null) {
            ErrorBanner(message = bundle.errorMessage)
        }

        SectionHeader(
            title = "Quantum Command Center",
            subtitle = "${bundle.filter.assetFilter.label} · ${dash.denominatorLabel}",
            badge = "TITANIUM X",
        )

        // Asset Isolation Selector (All Assets / Gold / BTC)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssetType.entries.forEach { asset ->
                FilterChip(
                    selected = bundle.filter.assetFilter == asset,
                    onClick = { onAssetFilterChange(asset) },
                    label = { Text(asset.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("dashboard_asset_${asset.code.lowercase()}"),
                )
            }
        }

        // Prominent Quick Action Bar: Scan Chart + Manual Trade
        TerminalCard(
            glowAccent = tradingColors.gold,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Quick Journal Actions",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tradingColors.gold,
                    )
                    StatusPill(
                        text = "IST · ROOM v6",
                        color = tradingColors.holographicBlue,
                        containerColor = tradingColors.holographicBlue.copy(alpha = 0.14f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { onNavigate(GoldEdgeDestination.SCREENSHOT_ANALYZER) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tradingColors.gold,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dashboard_analyze_screenshot_button"),
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Analyze Screenshot")
                    }
                    OutlinedButton(
                        onClick = { onNavigate(GoldEdgeDestination.ADD_TRADE) },
                        modifier = Modifier
                            .weight(0.75f)
                            .height(48.dp)
                            .testTag("dashboard_add_trade_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Manual Entry")
                    }
                }
                OutlinedButton(
                    onClick = { onNavigate(GoldEdgeDestination.AI_AUTO_BACKTEST) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("dashboard_auto_backtest_button"),
                ) {
                    Icon(Icons.Filled.ScreenShare, contentDescription = null, tint = tradingColors.holographicBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (bundle.pendingReviews.isNotEmpty()) {
                            "AI Auto Backtesting (${bundle.pendingReviews.size} Pending Review)"
                        } else {
                            "AI Auto Backtesting (Live Screen)"
                        },
                    )
                }
            }
        }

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
                title = "Your Gold Edge Command Center is Ready",
                subtitle = "No real trades recorded yet. Upload a backtesting screenshot, log your first Trader Casa XAUUSD trade, or explore with isolated Demo Mode.",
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

        val winRateText = AnalyticsEngine.formatWinRate(dash.winRate, dash.resolvedDenominator)
        val lossRateText = AnalyticsEngine.formatWinRate(dash.lossRate, dash.resolvedDenominator)
        val currentEquity = dd.tradeByTradePoints.lastOrNull()?.equityDollar ?: dd.initialBalance
        val streakText = when {
            dash.currentWinStreak > 0 -> "${dash.currentWinStreak}W Streak"
            dash.currentLossStreak > 0 -> "${dash.currentLossStreak}L Streak"
            else -> "Flat (0)"
        }

        // Hero Quantum Titanium X Command Summary Card
        TerminalCard(
            glowAccent = if (dash.netProfit >= 0.0) tradingColors.profit else tradingColors.loss,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dashboard_hero_card"),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column {
                        Text(
                            text = "NET REALIZED P&L",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = AnalyticsEngine.formatCurrency(dash.netProfit, currency, showSign = true),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (dash.netProfit >= 0.0) tradingColors.profit else tradingColors.loss,
                        )
                        Text(
                            text = "Equity: ${AnalyticsEngine.formatCurrency(currentEquity, currency)} · Realized ${AnalyticsEngine.formatR(dash.totalRealizedR)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusPill(
                        text = streakText,
                        color = if (dash.currentWinStreak > 0) tradingColors.profit else if (dash.currentLossStreak > 0) tradingColors.loss else tradingColors.gold,
                        containerColor = if (dash.currentWinStreak > 0) tradingColors.profitContainer else if (dash.currentLossStreak > 0) tradingColors.lossContainer else tradingColors.goldContainer,
                    )
                }

                HorizontalDivider(color = tradingColors.cardBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    HeroMiniStat("Win Rate", winRateText, if (dash.winRate >= 50.0) tradingColors.profit else tradingColors.gold)
                    HeroMiniStat("Profit Factor", AnalyticsEngine.formatProfitFactor(dash.profitFactor, dash.profitFactorInfinite), tradingColors.gold)
                    HeroMiniStat("Avg R", AnalyticsEngine.formatR(dash.averageRMultiple), if (dash.averageRMultiple >= 0.0) tradingColors.profit else tradingColors.loss)
                    HeroMiniStat("Max DD", "-${AnalyticsEngine.formatPercent(dash.maxDrawdownPercent, 1)}", tradingColors.loss)
                    HeroMiniStat("Trades", "${dash.totalTrades}", tradingColors.holographicBlue)
                }
            }
        }

        // Live Animated Equity Curve Card
        TerminalCard(modifier = Modifier.fillMaxWidth(), glowAccent = tradingColors.holographicBlue) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Cumulative Equity Curve ($currency)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Peak ${AnalyticsEngine.formatCurrency(dd.highestEquityPeakDollar, currency)} · DD -${AnalyticsEngine.formatPercent(dd.maxDrawdownPercent, 2)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { onNavigate(GoldEdgeDestination.EQUITY_CURVE) }) {
                    Text("Analyzer")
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

        // AI Strategy Coach Preview Card (real verified trades only)
        TerminalCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigate(GoldEdgeDestination.AI_COACH) }
                .testTag("dashboard_ai_coach_preview"),
            glowAccent = tradingColors.holographicBlue,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Psychology, contentDescription = null, tint = tradingColors.holographicBlue, modifier = Modifier.size(18.dp))
                        Text("AI Strategy Coach", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    StatusPill("EN + हिन्दी · ${coachPreview.resolvedCount}T", tradingColors.holographicBlue, tradingColors.holographicBlue.copy(alpha = 0.14f))
                }
                val leadInsight = coachPreview.insights.firstOrNull { it.sampleSize > 0 } ?: coachPreview.insights.firstOrNull()
                if (leadInsight != null) {
                    Text(
                        text = leadInsight.summaryEn,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                    )
                    Text(
                        text = leadInsight.summaryHi,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
        }

        // Interactive Performance Heatmap Preview Card (Weekday mini-strip)
        TerminalCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigate(GoldEdgeDestination.PERFORMANCE_HEATMAP) }
                .testTag("dashboard_heatmap_preview"),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.GridView, contentDescription = null, tint = tradingColors.gold, modifier = Modifier.size(18.dp))
                        Text("Performance Heatmap", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { onNavigate(GoldEdgeDestination.PERFORMANCE_HEATMAP) }) {
                        Text("5 Views")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    weekdayHeatmap.take(5).forEach { cell ->
                        val absI = abs(cell.intensity).coerceIn(0f, 1f)
                        val bg = when {
                            cell.tradeCount == 0 || absI < 0.001f -> MaterialTheme.colorScheme.surfaceVariant
                            cell.intensity > 0f -> tradingColors.profit.copy(alpha = 0.18f + absI * 0.35f)
                            else -> tradingColors.loss.copy(alpha = 0.18f + absI * 0.35f)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(bg)
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(cell.title.take(3), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (cell.tradeCount == 0) "—" else AnalyticsEngine.formatR(cell.averageR),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Trades Quick Feed
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Recent Trades", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = { onNavigate(GoldEdgeDestination.TRADE_HISTORY) }) {
                    Text("All (${bundle.sortedFilteredTrades.size})")
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                recentTrades.forEach { trade ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, tradingColors.cardBorder.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTradeDetails(trade.id) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${trade.tradeCode} · ${trade.direction} · ${trade.strategyName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "${IstTimeEngine.formatDateDdMmYyyy(trade.entryDateIst)} ${IstTimeEngine.formatStoredTime12Hour(trade.entryTimeIst)} IST · ${trade.classificationEnum().shortBadge}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = AnalyticsEngine.formatCurrency(trade.actualPnl, currency, true),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                    color = if (trade.actualPnl >= 0.0) tradingColors.profit else tradingColors.loss,
                                )
                                Text(
                                    text = AnalyticsEngine.formatR(trade.rMultiple),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Complete 24 Quantitative Dashboard KPI Cards in Clean 2-Column Grid
        SectionHeader(
            title = "24 Quantitative KPIs",
            subtitle = "Complete verified backtesting metrics",
        )
        val kpis = listOf(
            KpiSpec("1. Total Trades", "${dash.totalTrades}", "Filtered set", MaterialTheme.colorScheme.onSurface, "Total trades in current filter (each trade lifecycle counts as 1 trade even with partial exits)."),
            KpiSpec("2. Winning Trades", "${dash.winningTrades}", "Status = Win", tradingColors.profit, "Count of trades with net outcome WIN."),
            KpiSpec("3. Losing Trades", "${dash.losingTrades}", "Status = Loss", tradingColors.loss, "Count of trades with net outcome LOSS."),
            KpiSpec("4. Breakeven Trades", "${dash.breakevenTrades}", "Incl. ${dash.partialProfitBeTrades} Partial+BE", tradingColors.breakeven, "Count of trades with BREAK_EVEN or PARTIAL_PROFIT_BREAK_EVEN classification."),
            KpiSpec("5. Win Rate (%)", winRateText, "Denom: ${dash.resolvedDenominator}", if (!dash.hasResolvedWinLoss) tradingColors.breakeven else if (dash.winRate >= 50.0) tradingColors.profit else tradingColors.loss, "Winning Trades / Resolved Trades (${dash.denominatorLabel}) × 100."),
            KpiSpec("6. Loss Rate (%)", lossRateText, "Denom: ${dash.resolvedDenominator}", if (!dash.hasResolvedWinLoss) tradingColors.breakeven else tradingColors.loss, "Losing Trades / Resolved Trades (${dash.denominatorLabel}) × 100."),
            KpiSpec("7. Net Profit ($)", AnalyticsEngine.formatCurrency(dash.netProfit, currency, true), "Realized", if (dash.netProfit >= 0.0) tradingColors.profit else tradingColors.loss, "Gross Profit − Absolute Gross Loss."),
            KpiSpec("8. Total Realized R", AnalyticsEngine.formatR(dash.totalRealizedR), "Cumulative R", if (dash.totalRealizedR >= 0.0) tradingColors.profit else tradingColors.loss, "Sum of weighted Realized R across all trades in filter."),
            KpiSpec("9. Gross Profit ($)", AnalyticsEngine.formatCurrency(dash.grossProfit, currency), "Winning sum", tradingColors.profit, "Sum of positive realized trade P&L (including preserved Partial+BE profit)."),
            KpiSpec("10. Gross Loss ($)", AnalyticsEngine.formatCurrency(dash.grossLossAbs, currency), "Absolute loss", tradingColors.loss, "Absolute sum of negative realized trade P&L."),
            KpiSpec("11. Profit Factor", AnalyticsEngine.formatProfitFactor(dash.profitFactor, dash.profitFactorInfinite), "GP / |GL|", if ((dash.profitFactor ?: 2.0) >= 1.5) tradingColors.profit else tradingColors.gold, "Gross Profit / Absolute Gross Loss."),
            KpiSpec("12. Expectancy (R/Trade)", AnalyticsEngine.formatR(dash.expectancyR), AnalyticsEngine.formatCurrency(dash.expectancyDollar, currency, true) + "/trade", if (dash.expectancyR >= 0) tradingColors.profit else tradingColors.loss, "Sum of Realized R / Resolved Trades (${dash.denominatorLabel})."),
            KpiSpec("13. Average Win ($)", AnalyticsEngine.formatCurrency(dash.averageWin, currency), "Avg Win R: ${AnalyticsEngine.formatR(dash.averageWinningR)}", tradingColors.profit, "Gross Profit / Winning Trades."),
            KpiSpec("14. Average Loss ($)", AnalyticsEngine.formatCurrency(dash.averageLoss, currency), "Avg Loss R: -${String.format(java.util.Locale.US, "%.2fR", dash.averageLosingR)}", tradingColors.loss, "Absolute Gross Loss / Losing Trades."),
            KpiSpec("15. Average R-Multiple", AnalyticsEngine.formatR(dash.averageRMultiple), "All trades", if (dash.averageRMultiple >= 0) tradingColors.profit else tradingColors.loss, "Sum of R-Multiples / Total Trades."),
            KpiSpec("16. Max Drawdown ($)", AnalyticsEngine.formatCurrency(dash.maxDrawdownDollar, currency), "DD %: ${AnalyticsEngine.formatPercent(dash.maxDrawdownPercent, 2)} · ${String.format(java.util.Locale.US, "%.2fR", dash.maxDrawdownR)}", tradingColors.loss, "Maximum peak-to-trough decline in $, %, and R."),
            KpiSpec("17. Best Trade", AnalyticsEngine.formatCurrency(dash.bestTradePnl, currency, true), "Single highest P&L", tradingColors.profit, "Largest realized profit from a single trade."),
            KpiSpec("18. Worst Trade", AnalyticsEngine.formatCurrency(dash.worstTradePnl, currency, true), "Single lowest P&L", tradingColors.loss, "Largest realized loss from a single trade."),
            KpiSpec("19. Best Trading Day", dash.bestDayDateIst ?: "—", AnalyticsEngine.formatCurrency(dash.bestDayPnl, currency, true), tradingColors.profit, "IST calendar day with highest cumulative P&L."),
            KpiSpec("20. Worst Trading Day", dash.worstDayDateIst ?: "—", AnalyticsEngine.formatCurrency(dash.worstDayPnl, currency, true), tradingColors.loss, "IST calendar day with lowest cumulative P&L."),
            KpiSpec("21. Highest Profitable Day", dash.highestProfitableDayDateIst ?: "—", if (dash.highestProfitableDayDateIst != null) AnalyticsEngine.formatCurrency(dash.highestProfitableDayPnl, currency, true) else "No green day yet", tradingColors.profit, "Highest net-positive IST trading day."),
            KpiSpec("22. Current Streak", if (dash.currentWinStreak > 0) "${dash.currentWinStreak}W" else if (dash.currentLossStreak > 0) "${dash.currentLossStreak}L" else "0", "Win: ${dash.currentWinStreak} · Loss: ${dash.currentLossStreak}", if (dash.currentWinStreak > 0) tradingColors.profit else if (dash.currentLossStreak > 0) tradingColors.loss else tradingColors.breakeven, "Active consecutive win or loss run."),
            KpiSpec("23. Longest Win Streak", "${dash.longestWinStreak}", "Historical max", tradingColors.profit, "Maximum consecutive winning trades."),
            KpiSpec("24. Longest Loss Streak", "${dash.longestLossStreak}", "Historical max", tradingColors.loss, "Maximum consecutive losing trades."),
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
            HighlightLine("Best Weekday", bundle.analytics.weekdayAnalysis.bestPerformingDay?.let { "${it.dayName} (${AnalyticsEngine.formatCurrency(it.netProfit, currency, true)})" } ?: "—")
            HighlightLine("Best Session", bundle.analytics.sessionAnalysis.bestSession?.let { "${it.displayName} (${AnalyticsEngine.formatPercent(it.winRate)} WR)" } ?: "—")
            HighlightLine("Avg Holding Duration", IstTimeEngine.formatDuration(time.holdingStats.overallAvgSeconds))
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun HeroMiniStat(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
            color = color,
        )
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
