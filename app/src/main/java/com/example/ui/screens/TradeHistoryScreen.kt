package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.analytics.AchievedRrStatus
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.analytics.RiskRewardParser
import com.example.model.AssetType
import com.example.model.DateRangeFilter
import com.example.model.SessionKey
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeSortOption
import com.example.model.TradeStatus
import com.example.ui.components.BtcTradeHistoryTable
import com.example.ui.components.EmptyJournalState
import com.example.ui.components.GlobalFilterBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily

@Composable
fun TradeHistoryScreen(
    bundle: com.example.viewmodel.GoldEdgeUiBundle,
    onSearchChange: (String) -> Unit,
    onDateRangeChange: (DateRangeFilter, String, String) -> Unit,
    onStrategyChange: (String?) -> Unit,
    onDirectionChange: (TradeDirection?) -> Unit,
    onAssetFilterChange: (AssetType) -> Unit = {},
    onSessionChange: (String?) -> Unit,
    onStatusChange: (TradeStatus?) -> Unit,
    onSortChange: (TradeSortOption) -> Unit,
    onResetFilters: () -> Unit,
    onOpenTradeDetails: (Trade) -> Unit,
    onEditTrade: (Trade) -> Unit,
    onDeleteTrade: (Trade) -> Unit,
    onAddTrade: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val currency = bundle.settings.defaultCurrency
    var currentPage by remember { mutableIntStateOf(0) }
    val pageSize = 15
    var selectedDetailTrade by remember { mutableStateOf<Trade?>(null) }
    var tradePendingDelete by remember { mutableStateOf<Trade?>(null) }

    val strategyNames = (bundle.strategies.map { it.name } + bundle.allTrades.map { it.strategyName })
        .filter { it.isNotBlank() }.distinct().sorted()

    val sortedTrades = bundle.sortedFilteredTrades

    val totalPages = ((sortedTrades.size + pageSize - 1) / pageSize).coerceAtLeast(1)
    val safePage = currentPage.coerceIn(0, totalPages - 1)
    val pageTrades = sortedTrades.drop(safePage * pageSize).take(pageSize)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("trade_history_screen"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(12.dp))
            SectionHeader(
                title = if (bundle.filter.assetFilter == AssetType.BTC) "BTC Backtesting History" else "Trade History Ledger",
                subtitle = "${sortedTrades.size} trade(s) · ${bundle.filter.assetFilter.label} · Page ${safePage + 1} of $totalPages",
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssetType.entries.forEach { asset ->
                    FilterChip(
                        selected = bundle.filter.assetFilter == asset,
                        onClick = { currentPage = 0; onAssetFilterChange(asset) },
                        label = { Text(asset.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("history_asset_${asset.code.lowercase()}"),
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = bundle.filter.searchQuery,
                onValueChange = {
                    currentPage = 0
                    onSearchChange(it)
                },
                label = { Text("Search Trade ID, strategy, setup, notes, tags...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("trade_history_search"),
            )
        }

        item {
            GlobalFilterBar(
                filter = bundle.filter,
                strategyNames = strategyNames,
                onDateRangeChange = { r, s, e -> currentPage = 0; onDateRangeChange(r, s, e) },
                onStrategyChange = { currentPage = 0; onStrategyChange(it) },
                onDirectionChange = { currentPage = 0; onDirectionChange(it) },
                onReset = { currentPage = 0; onResetFilters() },
            )
        }

        // Session, Status & Sort chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SessionKey.entries.forEach { sk ->
                    val selected = bundle.filter.sessionFilter == sk.code
                    FilterChip(
                        selected = selected,
                        onClick = { currentPage = 0; onSessionChange(if (selected) null else sk.code) },
                        label = { Text(sk.code, style = MaterialTheme.typography.labelSmall) },
                    )
                }
                TradeStatus.entries.forEach { st ->
                    val selected = bundle.filter.statusFilter == st
                    FilterChip(
                        selected = selected,
                        onClick = { currentPage = 0; onStatusChange(if (selected) null else st) },
                        label = { Text(st.label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Sort, contentDescription = null, tint = tradingColors.gold, modifier = Modifier.size(16.dp))
                TradeSortOption.entries.forEach { sf ->
                    FilterChip(
                        selected = bundle.sortOption == sf,
                        onClick = {
                            currentPage = 0
                            onSortChange(sf)
                        },
                        label = { Text(sf.label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }

        if (sortedTrades.isEmpty()) {
            item {
                EmptyJournalState(
                    title = "No Trades Found",
                    subtitle = if (bundle.allTrades.isEmpty()) "Log your first XAUUSD backtest trade to populate your ledger."
                    else "Try adjusting your search or filter criteria.",
                    onAddTrade = onAddTrade,
                )
            }
        } else if (bundle.filter.assetFilter == AssetType.BTC) {
            item {
                BtcTradeHistoryTable(
                    trades = pageTrades,
                    onOpenTrade = onOpenTradeDetails,
                    onEditTrade = onEditTrade,
                    onDeleteTrade = { tradePendingDelete = it },
                )
            }
        } else {
            items(pageTrades, key = { it.id.ifBlank { "${it.tradeCode}_${it.entryEpochMillis}" } }) { trade ->
                TradeLedgerCard(
                    trade = trade,
                    currencyCode = currency,
                    onClick = { onOpenTradeDetails(trade) },
                    onEdit = { onEditTrade(trade) },
                    onDelete = { tradePendingDelete = trade },
                )
            }

            // Pagination Bar
            if (totalPages > 1) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { if (safePage > 0) currentPage = safePage - 1 },
                            enabled = safePage > 0,
                        ) {
                            Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous page")
                            Text("Prev")
                        }
                        Text(
                            "Page ${safePage + 1} / $totalPages",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        OutlinedButton(
                            onClick = { if (safePage < totalPages - 1) currentPage = safePage + 1 },
                            enabled = safePage < totalPages - 1,
                        ) {
                            Text("Next")
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Next page")
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    // Trade Detail Dialog
    selectedDetailTrade?.let { t ->
        AlertDialog(
            onDismissRequest = { selectedDetailTrade = null },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${t.tradeCode} · ${t.instrument}")
                    StatusPill(
                        text = t.statusEnum().label.uppercase(),
                        color = when (t.statusEnum()) {
                            TradeStatus.WIN -> tradingColors.profit
                            TradeStatus.LOSS -> tradingColors.loss
                            TradeStatus.BREAKEVEN -> tradingColors.breakeven
                        },
                        containerColor = when (t.statusEnum()) {
                            TradeStatus.WIN -> tradingColors.profitContainer
                            TradeStatus.LOSS -> tradingColors.lossContainer
                            TradeStatus.BREAKEVEN -> tradingColors.goldContainer
                        },
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DetailKV("Strategy", "${t.strategyName} (${t.setupName.ifBlank { "—" }})")
                    DetailKV("Direction / Session", "${t.direction} · ${t.sessionName}")
                    val entry12h = IstTimeEngine.formatStoredTime12Hour(t.entryTimeIst, t.entryEpochMillis)
                    val exit12h = IstTimeEngine.formatStoredTime12Hour(t.exitTimeIst, t.exitEpochMillis)
                    DetailKV("Entry (IST)", "${t.entryDateIst} $entry12h")
                    DetailKV("Exit (IST)", "${t.exitDateIst} $exit12h")
                    DetailKV("Holding Duration", IstTimeEngine.formatDuration(t.holdingDurationSeconds) + if (t.overnightTrade) " (Overnight)" else "")
                    DetailKV("Entry / Exit Price", "${t.entryPrice} → ${t.exitPrice}")
                    DetailKV("SL / TP", "${t.stopLoss ?: "—"} / ${t.takeProfit ?: "—"}")
                    DetailKV("MFE / MAE", "${t.mfe ?: "—"} / ${t.mae ?: "—"}")
                    val dlgRr = RiskRewardParser.resolveTradeAchievedRr(t)
                    DetailKV(
                        "Actual P&L / R",
                        if (t.hasMonetaryPnl) {
                            "${AnalyticsEngine.formatCurrency(t.actualPnl, currency, true)} (${AnalyticsEngine.formatR(t.rMultiple)})"
                        } else {
                            "Non-monetary P&L (R:R Only)"
                        },
                    )
                    DetailKV(
                        "Planned / Achieved R:R",
                        "${if (t.plannedRR > 0.0) AnalyticsEngine.formatRrRatio(t.plannedRR) else "—"} / ${
                            when (dlgRr.status) {
                                AchievedRrStatus.VALID -> AnalyticsEngine.formatRrRatio(dlgRr.value)
                                AchievedRrStatus.INVALID -> "Invalid ('${dlgRr.rawText}')"
                                AchievedRrStatus.MISSING -> "Missing"
                            }
                        }",
                    )
                    DetailKV("Rule Followed", if (t.ruleFollowed) "Yes" else "No")
                    if (t.entryReason.isNotBlank()) DetailKV("Entry Reason", t.entryReason)
                    if (t.exitReason.isNotBlank()) DetailKV("Exit Reason", t.exitReason)
                    if (t.notes.isNotBlank()) DetailKV("Notes", t.notes)
                    if (t.tags.isNotEmpty()) DetailKV("Tags", t.tags.joinToString(", "))
                    if (!t.screenshotUri.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        AsyncImage(
                            model = t.screenshotUri,
                            contentDescription = "Trade screenshot",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    selectedDetailTrade = null
                    onEditTrade(t)
                }) { Text("Edit Trade") }
            },
            dismissButton = {
                TextButton(onClick = { selectedDetailTrade = null }) { Text("Close") }
            },
        )
    }

    // Safe Deletion Confirmation Dialog
    tradePendingDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { tradePendingDelete = null },
            title = { Text("Delete Trade ${t.tradeCode}?") },
            text = {
                val entry12h = IstTimeEngine.formatStoredTime12Hour(t.entryTimeIst, t.entryEpochMillis)
                val summaryTag = if (t.hasMonetaryPnl) AnalyticsEngine.formatCurrency(t.actualPnl, currency, true) else t.statusEnum().label
                Text("This permanently removes ${t.tradeCode} (${t.entryDateIst} $entry12h IST, $summaryTag) and immediately updates all analytics.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTrade(t)
                        tradePendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tradingColors.loss),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { tradePendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun TradeLedgerCard(
    trade: Trade,
    currencyCode: String,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val classification = trade.classificationEnum()
    val (statusColor, statusContainer) = classificationColors(classification, tradingColors)
    val resolvedRr = remember(trade) { RiskRewardParser.resolveTradeAchievedRr(trade) }
    val pnlColor = when {
        !trade.hasMonetaryPnl -> statusColor
        trade.actualPnl > 0.0 -> tradingColors.profit
        trade.actualPnl < 0.0 -> tradingColors.loss
        else -> statusColor
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, tradingColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = trade.tradeCode,
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                        color = tradingColors.gold,
                    )
                    StatusPill(
                        text = trade.direction,
                        color = if (trade.directionEnum() == TradeDirection.BUY) tradingColors.profit else tradingColors.loss,
                        containerColor = if (trade.directionEnum() == TradeDirection.BUY) tradingColors.profitContainer else tradingColors.lossContainer,
                    )
                    StatusPill(
                        text = classification.shortBadge,
                        color = statusColor,
                        containerColor = statusContainer,
                    )
                    if (trade.overnightTrade) {
                        Icon(
                            Icons.Filled.NightsStay,
                            contentDescription = "Overnight trade",
                            tint = tradingColors.info,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (trade.hasMonetaryPnl) {
                        Text(
                            text = AnalyticsEngine.formatCurrency(trade.actualPnl, currencyCode, true),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = pnlColor,
                        )
                        Text(
                            text = AnalyticsEngine.formatR(trade.rMultiple),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = when (resolvedRr.status) {
                                AchievedRrStatus.VALID -> AnalyticsEngine.formatRrRatio(resolvedRr.value)
                                AchievedRrStatus.INVALID -> "Invalid R:R"
                                AchievedRrStatus.MISSING -> "R:R Missing"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = when (resolvedRr.status) {
                                AchievedRrStatus.VALID -> if (resolvedRr.isOutlier) tradingColors.breakeven else tradingColors.profit
                                AchievedRrStatus.INVALID -> tradingColors.loss
                                AchievedRrStatus.MISSING -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = if (resolvedRr.status == AchievedRrStatus.INVALID && resolvedRr.rawText.isNotBlank()) {
                                "'${resolvedRr.rawText}' · R:R Only"
                            } else {
                                "R:R Only"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.6f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val entryDateFmt = IstTimeEngine.formatDateDdMmYyyy(trade.entryDateIst)
                    val entry24h = IstTimeEngine.formatTime24Hour(trade.entryTimeIst, trade.entryEpochMillis)
                    val exit24h = if (trade.exitEpochMillis > 0L) IstTimeEngine.formatTime24Hour(trade.exitTimeIst, trade.exitEpochMillis) else "OPEN"
                    Text(
                        text = "$entryDateFmt  $entry24h → $exit24h IST",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = "${trade.strategyName} · ${trade.sessionName} · Hold ${IstTimeEngine.formatDuration(trade.holdingDurationSeconds)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Entry ${trade.entryPrice} → Exit ${if (trade.exitPrice > 0.0) trade.exitPrice else "—"} · SL ${trade.stopLoss ?: "—"} · TP ${trade.takeProfit ?: "—"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val shotCount = trade.allScreenshotPaths().size
                    val costsTotal = trade.totalTradingCosts()
                    if (trade.exits.isNotEmpty() || shotCount > 0 || trade.stopLossMovedToBe || costsTotal > 0.0) {
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (trade.exits.isNotEmpty()) {
                                StatusPill(
                                    text = "${trade.exits.size} EXIT(S) · ${trade.lifecycleStatusEnum().label.uppercase()}",
                                    color = tradingColors.info,
                                    containerColor = tradingColors.info.copy(alpha = 0.14f),
                                )
                            }
                            if (trade.stopLossMovedToBe) {
                                StatusPill(
                                    text = "SL @ BE",
                                    color = tradingColors.breakeven,
                                    containerColor = tradingColors.goldContainer,
                                )
                            }
                            if (costsTotal > 0.0) {
                                StatusPill(
                                    text = "COSTS -${AnalyticsEngine.formatCurrency(costsTotal, currencyCode)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }
                            if (shotCount > 0) {
                                StatusPill(
                                    text = "$shotCount SHOT(S)",
                                    color = tradingColors.gold,
                                    containerColor = tradingColors.goldContainer,
                                )
                            }
                        }
                    }
                }
                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit ${trade.tradeCode}", tint = tradingColors.gold, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete ${trade.tradeCode}", tint = tradingColors.loss, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailKV(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}
