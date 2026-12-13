package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.HeatmapCell
import com.example.analytics.HeatmapDimension
import com.example.analytics.IstTimeEngine
import com.example.analytics.TradingIntelligenceEngine
import com.example.model.Trade
import com.example.model.UserSettings
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import kotlin.math.abs

@Composable
fun PerformanceHeatmapScreen(
    trades: List<Trade>,
    settings: UserSettings,
    onOpenTradeDetails: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    var dimension by rememberSaveable { mutableStateOf(HeatmapDimension.WEEKDAY) }
    var inspectedCell by remember { mutableStateOf<HeatmapCell?>(null) }

    val cells = remember(trades, settings, dimension) {
        TradingIntelligenceEngine.computeHeatmap(trades, settings, dimension)
    }
    val currency = settings.defaultCurrency

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("performance_heatmap_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TerminalCard(glowAccent = tradingColors.gold) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Filled.GridView, contentDescription = null, tint = tradingColors.gold)
                            Text(
                                text = "Interactive Performance Heatmap",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        StatusPill(
                            text = "${trades.count { !it.isOpenOrUnknown() }} CLOSED",
                            color = tradingColors.holographicBlue,
                            containerColor = tradingColors.holographicBlue.copy(alpha = 0.14f),
                        )
                    }

                    // 5 View Switcher Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HeatmapDimension.entries.forEach { dim ->
                            FilterChip(
                                selected = dimension == dim,
                                onClick = { dimension = dim },
                                label = { Text(dim.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("heatmap_dim_${dim.name.lowercase()}"),
                            )
                        }
                    }

                    // Color Legend
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LegendDot(color = tradingColors.profit, label = "Positive P&L")
                        LegendDot(color = tradingColors.loss, label = "Negative P&L")
                        LegendDot(color = MaterialTheme.colorScheme.outline, label = "Zero / No Data")
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "${dimension.label} Matrix",
                subtitle = "Tap any cell to inspect trade count, win rate, average R, and individual trades",
            )
        }

        if (cells.isEmpty()) {
            item {
                TerminalCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("No Heatmap Data Yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Record or scan closed XAUUSD trades to populate the ${dimension.label} matrix.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            val rows = cells.chunked(2)
            items(rows) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { cell ->
                        HeatmapTileCard(
                            cell = cell,
                            currency = currency,
                            onClick = { inspectedCell = cell },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    inspectedCell?.let { cell ->
        HeatmapCellDetailDialog(
            cell = cell,
            currency = currency,
            onOpenTrade = { tradeId ->
                inspectedCell = null
                onOpenTradeDetails(tradeId)
            },
            onDismiss = { inspectedCell = null },
        )
    }
}

@Composable
private fun LegendDot(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HeatmapTileCard(
    cell: HeatmapCell,
    currency: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    val absIntensity = abs(cell.intensity).coerceIn(0f, 1f)
    val baseColor = when {
        cell.tradeCount == 0 || abs(cell.intensity) < 0.001f -> MaterialTheme.colorScheme.surfaceVariant
        cell.intensity > 0f -> tradingColors.profit.copy(alpha = 0.14f + absIntensity * 0.28f)
        else -> tradingColors.loss.copy(alpha = 0.14f + absIntensity * 0.28f)
    }
    val borderColor = when {
        cell.tradeCount == 0 || abs(cell.intensity) < 0.001f -> tradingColors.cardBorder
        cell.intensity > 0f -> tradingColors.profit.copy(alpha = 0.45f + absIntensity * 0.45f)
        else -> tradingColors.loss.copy(alpha = 0.45f + absIntensity * 0.45f)
    }
    val valueColor = when {
        cell.tradeCount == 0 || abs(cell.netPnl) < 1e-6 -> MaterialTheme.colorScheme.onSurfaceVariant
        cell.netPnl > 0.0 -> tradingColors.profit
        else -> tradingColors.loss
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = baseColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("heatmap_cell_${cell.key}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = cell.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${cell.tradeCount}T",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = if (cell.tradeCount == 0) "—" else AnalyticsEngine.formatCurrency(cell.netPnl, currency, true),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                ),
                color = valueColor,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (cell.tradeCount == 0) "No trades" else "WR ${AnalyticsEngine.formatPercent(cell.winRate)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (cell.tradeCount == 0) "" else AnalyticsEngine.formatR(cell.averageR),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = valueColor,
                )
            }
            Text(
                text = cell.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HeatmapCellDetailDialog(
    cell: HeatmapCell,
    currency: String,
    onOpenTrade: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(cell.title, fontWeight = FontWeight.Bold)
                Text(
                    text = "${cell.tradeCount} trade(s) · WR ${AnalyticsEngine.formatPercent(cell.winRate)} · Avg ${AnalyticsEngine.formatR(cell.averageR)}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = tradingColors.gold,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Net P&L: ${AnalyticsEngine.formatCurrency(cell.netPnl, currency, true)} (${cell.subtitle})",
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                    color = if (cell.netPnl >= 0.0) tradingColors.profit else tradingColors.loss,
                )
                HorizontalDivider(color = tradingColors.cardBorder)
                if (cell.trades.isEmpty()) {
                    Text(
                        text = "No closed trades recorded in this bucket yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    cell.trades.take(8).forEach { trade ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenTrade(trade.id) },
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
                                        text = "${IstTimeEngine.formatDateDdMmYyyy(trade.entryDateIst)} ${IstTimeEngine.formatStoredTime12Hour(trade.entryTimeIst)} IST",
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
                    if (cell.trades.size > 8) {
                        Text(
                            text = "+${cell.trades.size - 8} more trades in Trade History",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
